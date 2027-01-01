package app.wavecast

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.session.*
import java.io.File
import kotlinx.coroutines.*

val Episode.externalAudio
    get() = url == "wavecast:temporary"

fun validAudioIntent(url: String, type: String?): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    return type?.startsWith("audio/") == true &&
        uri.scheme == "https" &&
        uri.host != null &&
        uri.userInfo == null
}

class Wave : Application() {
    var streamUrl: Pair<String, String>? = null
    val prefs by lazy { getSharedPreferences("library", 0) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val catalog by lazy {
        gson
            .fromJson(
                assets.open("shows.json").bufferedReader().use { it.readText() },
                Array<Show>::class.java,
            )
            .toList()
    }
    val followed = mutableStateListOf<Show>()
    val likes = mutableStateListOf<Episode>()
    val queue = mutableStateListOf<Episode>()
    val saved = mutableStateListOf<Episode>()
    val history = mutableStateListOf<Episode>()
    val bookmarked = mutableStateListOf<Episode>()
    val links = mutableStateListOf<String>()
    val downloads = mutableStateMapOf<String, Int>()
    val tasks = mutableMapOf<String, Job>()
    val feeds = mutableStateMapOf<String, List<Episode>>()
    val busy = mutableStateMapOf<String, Boolean>()
    val errors = mutableStateMapOf<String, String>()
    var current by mutableStateOf<Episode?>(null)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var motion by mutableStateOf(true)
    var autoplay by mutableStateOf(true)
    var hero by mutableStateOf(true)
    var layout by mutableStateOf("Grid")
    var jumpSeconds by mutableIntStateOf(15)

    fun layout(value: String) {
        layout = value
        prefs.edit().putString("layout", value).apply()
    }

    var silence by mutableStateOf(false)
    var showSpeed by mutableStateOf(false)
    var chapters by mutableStateOf<List<Cue>>(emptyList())
    var embedded by mutableStateOf<List<Cue>>(emptyList())
    var checkingChapters by mutableStateOf(false)
    private var chapterJob: Job? = null

    fun readChapters(ep: Episode) {
        chapterJob?.cancel()
        embedded = emptyList()
        chapters = ep.marks.ifEmpty { noteChapters(ep.desc) }
        checkingChapters = false
        if (ep.chapters.isBlank()) return
        checkingChapters = true
        chapterJob =
            scope.launch {
                try {
                    val result =
                        withContext(Dispatchers.IO) {
                            val file = File(filesDir, ep.id + ".chapters.json")
                            val known =
                                if (file.isFile)
                                    runCatching { chapterJson(file.readText()) }.getOrNull()
                                else null
                            known?.takeIf { it.isNotEmpty() }
                                ?: runCatching {
                                        val json = fetch(ep.chapters)
                                        chapterJson(json).also {
                                            if (it.isNotEmpty())
                                                runCatching { file.writeText(json) }
                                        }
                                    }
                                    .getOrNull()
                        }
                    if (!result.isNullOrEmpty()) chapters = result
                } finally {
                    if (current?.id == ep.id) checkingChapters = false
                }
            }
    }

    fun activeChapters() =
        chapters.ifEmpty { embedded }.filter { it.at >= 0 && (duration <= 0 || it.at < duration) }

    fun jumpToCue(at: Long) {
        val e = current ?: return
        val p = engine
        if (
            p == null ||
                p.currentMediaItem?.mediaId != e.id ||
                p.playbackState == Player.STATE_ENDED ||
                p.playbackState == Player.STATE_IDLE
        )
            play(e, at)
        else {
            seek(at)
            p.play()
        }
    }

    fun toggleSilence() {
        silence = !silence
        engine?.skipSilenceEnabled = silence
        prefs.edit().putBoolean("silence", silence).apply()
    }

    fun restoreSpeed(e: Episode) {
        val key = "rate-" + e.show.feed
        showSpeed = prefs.contains(key)
        speed = prefs.getFloat(key, prefs.getFloat("speed", 1f))
    }

    fun toggleShowRate() {
        val e = current ?: return
        val key = "rate-" + e.show.feed
        if (showSpeed) prefs.edit().remove(key).apply()
        else prefs.edit().putFloat(key, speed).apply()
        restoreSpeed(e)
        engine?.setPlaybackSpeed(speed)
    }

    var sleepTime by mutableLongStateOf(0)
    var remaining by mutableLongStateOf(0)
    var engine: ExoPlayer? = null
    var transcriptJob: Job? = null
    var transcribing by mutableStateOf("")
    var percent by mutableIntStateOf(0)
    var transcriptRevision by mutableIntStateOf(0)
    var partialLines by mutableStateOf<List<Cue>>(emptyList())
    var draftLine by mutableStateOf("")

    fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    fun save(key: String, data: Any) = prefs.edit().putString(key, gson.toJson(data)).apply()

    inline fun <reified T> load(key: String): List<T> =
        runCatching {
                com.google.gson.JsonParser.parseString(prefs.getString(key, "[]")).asJsonArray.map {
                    gson.fromJson(it, T::class.java)
                }
            }
            .getOrDefault(emptyList())

    fun audio(e: Episode) = File(filesDir, e.id + ".audio")

    fun words(e: Episode) = File(filesDir, e.id + ".txt")

    fun resume(e: Episode) = prefs.getLong(e.id, 0L)

    fun stamps(e: Episode) = load<Long>("marks" + e.id)

    fun mark(e: Episode, at: Long) {
        val times = stamps(e).toMutableList()
        if (!times.remove(at)) times.add(at)
        save("marks" + e.id, times.sorted())
        bookmarked.removeAll { it.id == e.id }
        if (times.isNotEmpty()) bookmarked.add(0, e)
        save("bookmarked", bookmarked)
    }

    override fun onCreate() {
        super.onCreate()
        motion = prefs.getBoolean("motion", true)
        autoplay = prefs.getBoolean("autoplay", true)
        hero = prefs.getBoolean("hero", true)
        layout = prefs.getString("layout", "Grid") ?: "Grid"
        jumpSeconds = prefs.getInt("jump", 15)
        followed.addAll(load<Show>("followed"))
        likes.addAll(load<Episode>("likes"))
        queue.addAll(load<Episode>("queue"))
        saved.addAll(load<Episode>("saved").filter { audio(it).exists() })
        history.addAll(load<Episode>("history"))
        bookmarked.addAll(load<Episode>("bookmarked"))
        links.addAll(load<String>("links"))
        current = history.firstOrNull()
        position = current?.let { resume(it) } ?: 0
        duration = current?.duration ?: 0
        speed = prefs.getFloat("speed", 1f)
        silence = prefs.getBoolean("silence", false)
        current?.let {
            restoreSpeed(it)
            readChapters(it)
        }
        feeds["original"] = listOf(intro)
    }

    fun follow(show: Show) {
        if (!followed.removeAll { it.feed == show.feed }) followed.add(0, show)
        save("followed", followed)
    }

    fun like(e: Episode) {
        if (!likes.removeAll { it.id == e.id }) likes.add(0, e)
        save("likes", likes)
    }

    fun enqueue(e: Episode) {
        if (!queue.removeAll { it.id == e.id }) {
            queue.add(e)
            say("Added to Up next")
        }
        save("queue", queue)
    }

    fun refresh(show: Show, force: Boolean = false) {
        val key = show.feed
        if (key == "original" || busy[key] == true || (!force && feeds.containsKey(key))) return
        busy[key] = true
        errors.remove(key)
        scope.launch {
            val cache = File(cacheDir, key.digest() + ".json")
            if (!feeds.containsKey(key))
                withContext(Dispatchers.IO) {
                        runCatching {
                                gson.fromJson(cache.readText(), Array<Episode>::class.java).toList()
                            }
                            .getOrNull()
                    }
                    ?.let { feeds[key] = it }
            try {
                val result = withContext(Dispatchers.IO) { readFeed(show) }
                feeds[key] = result
                withContext(Dispatchers.IO) { runCatching { cache.writeText(gson.toJson(result)) } }
            } catch (_: Exception) {
                errors[key] = "Couldn’t refresh this feed. Check the connection or RSS address."
            } finally {
                busy[key] = false
            }
        }
    }

    fun download(e: Episode) {
        if (e.externalAudio) return say("This stream is playback only.")
        if (e == intro) return
        tasks[e.id]?.let {
            it.cancel()
            return
        }
        downloads[e.id] = 0
        tasks[e.id] =
            scope.launch {
                val target = audio(e)
                val part = File(filesDir, e.id + ".part")
                try {
                    withContext(Dispatchers.IO) {
                        request(e.url).use { r ->
                            val body = r.body!!
                            check(body.contentType()?.type != "text")
                            val total = body.contentLength()
                            body.byteStream().use { input ->
                                part.outputStream().use { out ->
                                    val buf = ByteArray(65536)
                                    var n = 0L
                                    var previous = -1
                                    while (true) {
                                        ensureActive()
                                        val count = input.read(buf)
                                        if (count < 0) break
                                        out.write(buf, 0, count)
                                        n += count
                                        if (total > 0) {
                                            val step = (n * 100 / total).toInt()
                                            if (step != previous) {
                                                previous = step
                                                withContext(Dispatchers.Main) {
                                                    downloads[e.id] = step
                                                }
                                            }
                                        }
                                    }
                                    check(n > 0 && (total <= 0 || n == total))
                                }
                            }
                        }
                    }
                    check(part.renameTo(target))
                    saved.add(0, e)
                    save("saved", saved)
                    say("Saved for offline listening")
                } catch (_: CancellationException) {
                    say("Download cancelled")
                } catch (_: Exception) {
                    say("Download failed. Check your connection and storage.")
                } finally {
                    part.delete()
                    tasks.remove(e.id)
                    downloads.remove(e.id)
                }
            }
    }

    fun remove(e: Episode) {
        if (transcribing == e.id) {
            say("Stop transcription first")
            return
        }
        if (audio(e).delete() || !audio(e).exists()) {
            saved.removeAll { it.id == e.id }
            save("saved", saved)
        }
    }

    fun persist() {
        val ep = current ?: return
        val p = engine ?: return
        if (p.currentMediaItem?.mediaId != ep.id) return
        position =
            if (p.playbackState == Player.STATE_ENDED) 0 else p.currentPosition.coerceAtLeast(0)
        prefs.edit().putLong(ep.id, position).apply()
    }

    fun play(e: Episode, at: Long? = null) {
        val p = engine ?: return say("Audio is starting. Tap play again.")
        persist()
        val source =
            if (e.externalAudio)
                streamUrl?.takeIf { it.first == e.id }?.second
                    ?: return say("Reopen this stream from the source app.")
            else e.url
        val start = at ?: resume(e)
        current = e
        readChapters(e)
        restoreSpeed(e)
        position = start
        duration = e.duration
        if (!e.externalAudio) {
            history.removeAll { it.id == e.id }
            history.add(0, e)
            if (history.size > 80) history.removeAt(history.lastIndex)
            save("history", history)
        }
        if (queue.removeAll { it.id == e.id }) save("queue", queue)
        val metadata = MediaMetadata.Builder().setTitle(e.title).setArtist(e.show.title)
        if (e.art.startsWith("https:")) metadata.setArtworkUri(Uri.parse(e.art))
        val uri = if (audio(e).exists()) Uri.fromFile(audio(e)) else Uri.parse(source)
        p.setMediaItem(
            MediaItem.Builder()
                .setMediaId(e.id)
                .setUri(uri)
                .setMediaMetadata(metadata.build())
                .build(),
            start,
        )
        p.setPlaybackSpeed(speed)
        p.prepare()
        p.play()
    }

    fun toggle(e: Episode) {
        val p = engine
        if (
            p == null ||
                p.currentMediaItem?.mediaId != e.id ||
                p.playbackState == Player.STATE_IDLE ||
                p.playbackState == Player.STATE_ENDED
        )
            play(e)
        else if (p.playWhenReady) p.pause() else p.play()
    }

    fun seek(at: Long) {
        val t = at.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
        position = t
        if (engine?.currentMediaItem != null) engine?.seekTo(t)
        current?.let { prefs.edit().putLong(it.id, t).apply() }
    }

    fun setRate(rate: Float) {
        speed = rate
        engine?.setPlaybackSpeed(rate)
        prefs
            .edit()
            .putFloat(if (showSpeed) "rate-" + current?.show?.feed else "speed", rate)
            .apply()
    }

    fun timer(minutes: Int) {
        sleepTime =
            if (minutes <= 0) minutes.toLong() else SystemClock.elapsedRealtime() + minutes * 60000L
        remaining = minutes * 60000L
    }

    fun startText(e: Episode) {
        if (transcriptJob?.isActive == true) {
            say("One transcription is already running")
            return
        }
        if (e != intro && !audio(e).exists()) {
            say("Download this episode first")
            return
        }
        partialLines = emptyList()
        draftLine = ""
        transcribing = e.id
        percent = 0
        transcriptJob =
            scope.launch {
                try {
                    val cues =
                        withContext(Dispatchers.Default) {
                            recognize(
                                e,
                                onLines = { lines ->
                                    scope.launch {
                                        if (transcribing == e.id)
                                            partialLines = (partialLines + lines).sortedBy { it.at }
                                    }
                                },
                                onDraft = { line ->
                                    scope.launch { if (transcribing == e.id) draftLine = line }
                                },
                            ) { value ->
                                if (value > percent)
                                    scope.launch {
                                        if (transcribing == e.id) percent = maxOf(value, percent)
                                    }
                            }
                        }
                    check(cues.isNotEmpty())
                    withContext(Dispatchers.IO) {
                        val temp = File(filesDir, e.id + ".working")
                        temp.writeText(gson.toJson(cues))
                        check(temp.renameTo(words(e)))
                    }
                    transcriptRevision++
                    say("Transcript ready")
                } catch (_: CancellationException) {
                    say("Transcription stopped")
                } catch (_: Throwable) {
                    say("Couldn’t transcribe this audio. Try another English episode.")
                } finally {
                    transcribing = ""
                }
            }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Radio : MediaSessionService() {
    private lateinit var session: MediaSession
    private val app
        get() = application as Wave

    private var monitor: Job? = null

    override fun onCreate() {
        super.onCreate()
        val p =
            ExoPlayer.Builder(this)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
        app.engine = p
        p.skipSilenceEnabled = app.silence
        session =
            MediaSession.Builder(this, p)
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java).setAction("player"),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                )
                .build()
        p.addListener(
            object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    val chapters = mutableListOf<Cue>()
                    for (group in tracks.groups) for (i in 0 until group.length) {
                        val metadata = group.getTrackFormat(i).metadata ?: continue
                        for (index in 0 until metadata.length()) {
                            val frame = metadata[index] as? ChapterFrame ?: continue
                            val title =
                                (0 until frame.subFrameCount)
                                    .mapNotNull { frame.getSubFrame(it) as? TextInformationFrame }
                                    .firstOrNull { it.id == "TIT2" }
                                    ?.values
                                    ?.firstOrNull()
                            chapters +=
                                Cue(
                                    frame.startTimeMs.toLong(),
                                    title ?: "Chapter " + (chapters.size + 1),
                                )
                        }
                    }
                    app.embedded = chapters.distinctBy { it.at }.sortedBy { it.at }
                }

                override fun onPlayerError(error: PlaybackException) {
                    app.say("Can’t play this episode. Check the connection or try a different one.")
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    app.playing =
                        player.playWhenReady &&
                            player.playbackState in
                                listOf(Player.STATE_BUFFERING, Player.STATE_READY)
                    app.buffering = player.playbackState == Player.STATE_BUFFERING
                    if (player.duration > 0) app.duration = player.duration
                    app.persist()
                    if (
                        events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                            player.playbackState == Player.STATE_ENDED
                    ) {
                        if (app.sleepTime < 0) app.timer(0)
                        else if (app.autoplay) app.queue.firstOrNull()?.let { app.play(it) }
                    }
                }
            }
        )
        monitor =
            app.scope.launch {
                var ticks = 0
                while (isActive) {
                    if (p.isPlaying) {
                        app.position = p.currentPosition
                        if (ticks++ % 10 == 0) app.persist()
                    }
                    if (app.sleepTime > 0) {
                        app.remaining = app.sleepTime - SystemClock.elapsedRealtime()
                        if (app.remaining <= 0) {
                            p.pause()
                            app.timer(0)
                        }
                    }
                    delay(350)
                }
            }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        monitor?.cancel()
        app.persist()
        app.engine = null
        app.playing = false
        app.buffering = false
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
