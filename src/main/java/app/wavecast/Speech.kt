package app.wavecast

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

private fun Wave.prepareModel(): File {
    val dir = File(filesDir, "speech")
    val ready = File(dir, "ready")
    if (!ready.exists()) {
        ZipInputStream(assets.open("model.zip")).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val dest = File(dir, entry.name)
                require(dest.canonicalPath.startsWith(dir.canonicalPath + "/"))
                if (!entry.isDirectory) {
                    dest.parentFile!!.mkdirs()
                    dest.outputStream().use { zip.copyTo(it) }
                }
            }
        }
        ready.createNewFile()
    }
    return File(dir, "vosk-model-small-en-us-0.15")
}

// Decode locally, mix PCM channels and feed the recognizer 16 kHz mono samples.
suspend fun Wave.recognize(ep: Episode, progress: (Int) -> Unit): List<Cue> {
    val cues = mutableListOf<Cue>()
    val extractor = MediaExtractor()
    try {
        if (ep == intro) extractor.setDataSource(this, Uri.parse(ep.url), null)
        else extractor.setDataSource(audio(ep).absolutePath)
        val track =
            (0 until extractor.trackCount).first {
                extractor
                    .getTrackFormat(it)
                    .getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            }
        extractor.selectTrack(track)
        val info = extractor.getTrackFormat(track)
        val micros =
            if (info.containsKey(MediaFormat.KEY_DURATION)) info.getLong(MediaFormat.KEY_DURATION)
            else ep.duration * 1000L
        var rate = info.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = info.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        Model(prepareModel().absolutePath).use { model ->
            Recognizer(model, 16000f).use { rec ->
                rec.setWords(true)
                val codec = MediaCodec.createDecoderByType(info.getString(MediaFormat.KEY_MIME)!!)
                try {
                    codec.configure(info, null, null, 0)
                    codec.start()
                    val meta = MediaCodec.BufferInfo()
                    val pcm = ShortArray(4000)
                    var sampleCount = 0
                    var accumulator = 0
                    var sum = 0
                    var count = 0
                    var eof = false
                    var lastProgress = -1
                    fun segment(result: String) {
                        val obj = JSONObject(result)
                        val txt = obj.optString("text").trim()
                        val words = obj.optJSONArray("result")
                        if (words == null || words.length() == 0) {
                            if (txt.isNotBlank()) cues += Cue(0, txt)
                            return
                        }
                        for (chunk in (0 until words.length()).chunked(18)) {
                            val start = words.getJSONObject(chunk.first()).optDouble("start", 0.0)
                            val line =
                                chunk.joinToString(" ") {
                                    words.getJSONObject(it).optString("word")
                                }
                            if (line.isNotBlank()) cues += Cue((start * 1000).toLong(), line)
                        }
                    }
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (!eof) {
                            val i = codec.dequeueInputBuffer(3000)
                            if (i >= 0) {
                                val length = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                                eof = length < 0
                                if (eof)
                                    codec.queueInputBuffer(
                                        i,
                                        0,
                                        0,
                                        0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                    )
                                else {
                                    codec.queueInputBuffer(i, 0, length, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                        val i = codec.dequeueOutputBuffer(meta, 5000)
                        if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        } else if (i >= 0) {
                            val data =
                                codec
                                    .getOutputBuffer(i)!!
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .asShortBuffer()
                            while (data.remaining() >= channels) {
                                repeat(channels) {
                                    sum += data.get().toInt()
                                    count++
                                }
                                accumulator += 16000
                                if (accumulator >= rate) {
                                    pcm[sampleCount++] = (sum / count).toShort()
                                    sum = 0
                                    count = 0
                                    accumulator -= rate
                                    if (sampleCount == pcm.size) {
                                        if (rec.acceptWaveForm(pcm, pcm.size)) segment(rec.result)
                                        sampleCount = 0
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(i, false)
                            val pc =
                                if (micros > 0)
                                    (meta.presentationTimeUs * 100 / micros).coerceIn(0, 99).toInt()
                                else 0
                            if (pc > lastProgress) {
                                progress(pc)
                                lastProgress = pc
                            }
                            if (meta.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                    if (sampleCount > 0 && rec.acceptWaveForm(pcm, sampleCount)) segment(rec.result)
                    segment(rec.finalResult)
                } finally {
                    codec.release()
                }
            }
        }
    } finally {
        extractor.release()
    }
    return cues
}
