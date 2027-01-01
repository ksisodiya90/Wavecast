package app.wavecast

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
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

private data class AudioBlock(val samples: ShortArray, val offset: Long)

// Share one immutable model. Leave capacity for decoding, playback and UI work.
private fun Wave.workerCount(micros: Long): Int {
    val memory = getSystemService(android.app.ActivityManager::class.java) ?: return 1
    val cores = Runtime.getRuntime().availableProcessors()
    return when {
        memory.isLowRamDevice || cores < 4 || micros in 1L..45_000_000L -> 1
        micros >= 150_000_000L && cores >= 8 && memory.memoryClass >= 256 -> 4
        micros >= 90_000_000L && cores >= 6 && memory.memoryClass >= 192 -> 3
        else -> 2
    }
}

suspend fun Wave.recognize(
    ep: Episode,
    onLines: (List<Cue>) -> Unit = {},
    onDraft: (String) -> Unit = {},
    progress: (Int) -> Unit,
): List<Cue> =
    withContext(Dispatchers.Default) {
        val extractor = MediaExtractor()
        try {
            if (ep == intro) extractor.setDataSource(this@recognize, Uri.parse(ep.url), null)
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
                if (info.containsKey(MediaFormat.KEY_DURATION))
                    info.getLong(MediaFormat.KEY_DURATION)
                else ep.duration * 1000L
            val concurrency = workerCount(micros)
            Model(prepareModel().absolutePath).use { model ->
                coroutineScope {
                    val blocks = Channel<AudioBlock>(2)
                    val done = AtomicLong()
                    val workers =
                        List(concurrency) {
                            async {
                                val output = mutableListOf<Cue>()
                                val buf = ShortArray(8000)
                                for (block in blocks) {
                                    // Digital silence has no words. Keep every later cue aligned.
                                    if (block.samples.all { it.toInt() == 0 }) {
                                        done.addAndGet(block.samples.size.toLong())
                                        continue
                                    }
                                    Recognizer(model, 16000f).use { rec ->
                                        rec.setWords(true)
                                        fun publish(raw: String) {
                                            val obj = JSONObject(raw)
                                            val words = obj.optJSONArray("result")
                                            val lines = mutableListOf<Cue>()
                                            if (words == null || words.length() == 0) {
                                                val text = obj.optString("text").trim()
                                                if (text.isNotBlank())
                                                    lines += Cue(block.offset, text)
                                            } else {
                                                for (chunk in
                                                    (0 until words.length()).chunked(18)) {
                                                    val start =
                                                        words
                                                            .getJSONObject(chunk.first())
                                                            .optDouble("start", 0.0)
                                                    val line =
                                                        chunk.joinToString(" ") {
                                                            words
                                                                .getJSONObject(it)
                                                                .optString("word")
                                                        }
                                                    if (line.isNotBlank())
                                                        lines +=
                                                            Cue(
                                                                block.offset +
                                                                    (start * 1000).toLong(),
                                                                line,
                                                            )
                                                }
                                            }
                                            if (lines.isNotEmpty()) {
                                                output += lines
                                                onLines(lines)
                                                if (block.offset == 0L) onDraft("")
                                            }
                                        }
                                        var i = 0
                                        while (i < block.samples.size) {
                                            ensureActive()
                                            val count = minOf(buf.size, block.samples.size - i)
                                            block.samples.copyInto(buf, 0, i, i + count)
                                            if (rec.acceptWaveForm(buf, count)) publish(rec.result)
                                            else if (
                                                block.offset == 0L &&
                                                    output.isEmpty() &&
                                                    i % 16000 == 0
                                            )
                                                onDraft(
                                                    JSONObject(rec.partialResult)
                                                        .optString("partial")
                                                )
                                            i += count
                                            val samples = done.addAndGet(count.toLong())
                                            if (micros > 0)
                                                progress(
                                                    (samples * 100000000L / 16000L / micros)
                                                        .coerceIn(0, 99)
                                                        .toInt()
                                                )
                                        }
                                        publish(rec.finalResult)
                                    }
                                }
                                output
                            }
                        }
                    try {
                        decode(extractor, info, blocks)
                    } finally {
                        blocks.close()
                    }
                    workers.awaitAll().flatten().sortedBy { it.at }
                }
            }
        } finally {
            extractor.release()
        }
    }

private suspend fun decode(
    extractor: MediaExtractor,
    info: MediaFormat,
    blocks: Channel<AudioBlock>,
) {
    var rate = info.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    var channels = info.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    val codec = MediaCodec.createDecoderByType(info.getString(MediaFormat.KEY_MIME)!!)
    try {
        codec.configure(info, null, null, 0)
        codec.start()
        val meta = MediaCodec.BufferInfo()
        val buffer = ShortArray(16000 * 46)
        var used = 0
        var samples = 0L
        var quiet = 0
        var phase = 0
        var sum = 0
        var count = 0
        var eof = false
        suspend fun emit() {
            if (used == 0) return
            blocks.send(AudioBlock(buffer.copyOf(used), samples / 16L))
            samples += used
            used = 0
            quiet = 0
        }
        while (true) {
            currentCoroutineContext().ensureActive()
            var fed = false
            if (!eof) {
                val index = codec.dequeueInputBuffer(0)
                if (index >= 0) {
                    val length = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                    eof = length < 0
                    if (eof)
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else {
                        codec.queueInputBuffer(index, 0, length, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                    fed = true
                }
            }
            val index = codec.dequeueOutputBuffer(meta, if (fed) 0 else 2000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else if (index >= 0) {
                val data =
                    codec.getOutputBuffer(index)!!.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                while (data.remaining() >= channels) {
                    repeat(channels) {
                        sum += data.get().toInt()
                        count++
                    }
                    phase += 16000
                    while (phase >= rate) {
                        val sample = (sum / count).toShort()
                        buffer[used++] = sample
                        phase -= rate
                        quiet = if (kotlin.math.abs(sample.toInt()) < 520) quiet + 1 else 0
                        // Split preferentially on pauses and never discard a sample.
                        if (
                            used >= 16000 * 45 ||
                                (used >= 16000 * (if (samples == 0L) 4 else 24) && quiet > 2400)
                        )
                            emit()
                    }
                    if (phase < 16000) {
                        sum = 0
                        count = 0
                    }
                }
                codec.releaseOutputBuffer(index, false)
                if (meta.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        emit()
    } finally {
        codec.release()
    }
}
