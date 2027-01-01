@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

fun youtube(link: String): Boolean {
    val url = link.toHttpUrlOrNull() ?: return false
    return url.isHttps &&
        url.port == 443 &&
        url.username.isEmpty() &&
        url.password.isEmpty() &&
        url.host in
            setOf(
                "www.youtube.com",
                "youtube.com",
                "m.youtube.com",
                "music.youtube.com",
                "youtu.be",
                "www.youtube-nocookie.com",
            )
}

fun videoTarget(link: String): String? {
    if (!youtube(link)) return null
    val url = link.toHttpUrlOrNull() ?: return null
    val path = url.pathSegments
    val id =
        when {
            url.host == "youtu.be" -> path.first()
            path.first() in listOf("embed", "shorts", "live", "v") -> path.getOrNull(1)
            path.first() == "watch" -> url.queryParameter("v")
            else -> null
        }?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    val list = url.queryParameter("list")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{2,160}")) }
    if (id == null && list == null) return url.toString()
    val time =
        (url.queryParameter("t") ?: url.queryParameter("start"))?.removeSuffix("s")?.toIntOrNull()
    return "https://www.youtube.com/embed/" +
        (id ?: "videoseries") +
        "?playsinline=1&fs=0" +
        (list?.let { "&list=$it" } ?: "") +
        (time?.takeIf { it > 0 }?.let { "&start=$it" } ?: "")
}

fun watchPage(link: String): String? {
    val target = videoTarget(link) ?: return null
    if (!target.startsWith("https://www.youtube.com/embed/")) return target
    val parsed = target.toHttpUrlOrNull() ?: return null
    val id = parsed.pathSegments.last()
    val host =
        if (link.toHttpUrlOrNull()?.host == "music.youtube.com") "music.youtube.com"
        else "m.youtube.com"
    val builder = "https://$host/".toHttpUrlOrNull()!!.newBuilder()
    if (id == "videoseries") builder.addPathSegment("playlist")
    else builder.addPathSegment("watch").addQueryParameter("v", id)
    parsed.queryParameter("list")?.let { builder.addQueryParameter("list", it) }
    parsed.queryParameter("start")?.let { builder.addQueryParameter("t", it) }
    return builder.build().toString()
}

@Composable
private fun WatchVideo(link: String, findAudio: (String, String) -> Unit) {
    val route = nav.current
    val app = wave.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val embed = remember(link) { videoTarget(link) }
    var compact by remember(link) { mutableStateOf(false) }
    val start = remember(link, compact) { if (compact) embed else watchPage(link) }
    var browser by remember { mutableStateOf<WebView?>(null) }
    var failed by remember(link) { mutableStateOf(false) }
    var loading by remember(link) { mutableStateOf(true) }
    var visible by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var title by remember(link) { mutableStateOf("") }
    var address by remember(link) { mutableStateOf(link) }
    fun back() {
        val view = browser
        if (view != null && view.canGoBack()) view.goBack() else route.web = ""
    }
    BackHandler { back() }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) visible = false
            if (event == Lifecycle.Event.ON_START) visible = true
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(link) { app.engine?.pause() }
    Column(Modifier.fillMaxSize().background(paper).systemBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Round(A.ArrowBack, "Back") { back() }
            Label(
                if (link.contains("music.youtube.com")) "YouTube Music" else "YouTube",
                18,
                true,
                mod = Modifier.weight(1f),
            )
            if (embed?.startsWith("https://www.youtube.com/embed/") == true) {
                Round(
                    if (compact) I.OpenInBrowser else I.SmartDisplay,
                    if (compact) "Show episode page" else "Use embedded player",
                ) {
                    failed = false
                    compact = !compact
                }
            }
            val saved = address in app.links
            Round(
                if (saved) I.Bookmark else I.BookmarkBorder,
                if (saved) "Unsave" else "Save in Library",
            ) {
                val target = browser?.url?.takeIf { youtube(it) && it != start } ?: address
                address = target
                val removing = target in app.links
                if (removing) app.links.remove(target)
                else {
                    app.links.add(0, target)
                    if (title.isNotBlank())
                        app.prefs.edit().putString("videoTitle:" + target, title.take(180)).apply()
                }
                app.save("links", app.links)
                app.say(if (removing) "Removed from Library" else "Saved in Library")
            }
            Round(I.Refresh, "Retry") {
                failed = false
                browser?.reload()
            }
            Round(I.Close, "Close video") { route.web = "" }
        }
        if (videoId(address) != null)
            Chip("Find podcast audio", I.Headphones, mod = Modifier.fillMaxWidth().padding(8.dp)) {
                findAudio(address, title)
            }
        if (loading && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failed || start == null)
            Label(
                "Can’t load this page. Check your connection and tap Retry.",
                15,
                mod = Modifier.padding(12.dp),
            )
        if (start != null && visible)
            key(link, compact) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            browser = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.mediaPlaybackRequiresUserGesture = true
                            webChromeClient =
                                object : WebChromeClient() {
                                    override fun onReceivedTitle(view: WebView, text: String?) {
                                        title =
                                            text
                                                .orEmpty()
                                                .removeSuffix(" - YouTube Music")
                                                .removeSuffix(" - YouTube")
                                    }

                                    override fun onProgressChanged(view: WebView, progress: Int) {
                                        loading = progress < 100
                                        val url = view.url ?: return
                                        if (youtube(url)) address = if (url == start) link else url
                                    }
                                }
                            webViewClient =
                                object : WebViewClient() {
                                    override fun doUpdateVisitedHistory(
                                        view: WebView,
                                        url: String?,
                                        reload: Boolean,
                                    ) {
                                        if (url != null && youtube(url))
                                            address = if (url == start) link else url
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest,
                                    ): Boolean {
                                        if (!request.isForMainFrame) return false
                                        val next = request.url.toString()
                                        if (!youtube(next)) return true
                                        return false
                                    }

                                    override fun onReceivedError(
                                        v: WebView,
                                        r: WebResourceRequest,
                                        e: WebResourceError,
                                    ) {
                                        if (r.isForMainFrame) failed = true
                                    }
                                }
                            loadUrl(start, mapOf("Referer" to "https://${context.packageName}/"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    onRelease = {
                        it.stopLoading()
                        it.destroy()
                        if (browser === it) browser = null
                    },
                )
            }
    }
}

fun videoId(link: String): String? =
    watchPage(link)?.toHttpUrlOrNull()?.queryParameter("v")?.takeIf {
        it.matches(Regex("[a-zA-Z0-9_-]{11}"))
    }

fun audioResults(data: String): List<Episode> {
    val rows = JSONObject(data).getJSONArray("results")
    return (0 until rows.length())
        .mapNotNull { index ->
            val row = rows.getJSONObject(index)
            fun value(key: String) = row.optString(key, "")
            val feed = value("feedUrl")
            val file = value("episodeUrl")
            if (
                !feed.startsWith("https://") ||
                    !file.startsWith("https://") ||
                    value("episodeContentType") != "audio"
            )
                return@mapNotNull null
            Episode(
                Show(value("collectionName"), value("artistName"), feed, value("artworkUrl600")),
                value("trackName"),
                file,
                desc = value("description").take(6000),
                date = value("releaseDate").take(10),
                duration = row.optLong("trackTimeMillis"),
                guid = value("episodeGuid"),
                link = value("trackViewUrl"),
            )
        }
        .distinctBy { it.id }
}

@Composable
fun VideoPage(link: String) {
    val app = wave.current
    val route = nav.current
    var source by remember(link) { mutableStateOf(link) }
    var audio by remember(link) { mutableStateOf(videoId(link) != null) }
    var seed by remember(link) { mutableStateOf("") }
    if (!audio) {
        WatchVideo(source) { url, title ->
            source = url
            seed = title
            audio = true
        }
        return
    }
    val id = videoId(source) ?: return
    var query by remember(id) { mutableStateOf(seed) }
    var attempt by remember(id) { mutableIntStateOf(0) }
    var results by remember(id) { mutableStateOf<List<Episode>>(emptyList()) }
    var message by remember(id) { mutableStateOf("") }
    var busy by remember(id) { mutableStateOf(true) }
    val key = "edition-$id"
    var pinned by remember(id) { mutableStateOf(app.load<Episode>(key).firstOrNull()) }
    fun close() {
        route.web = ""
    }
    BackHandler { close() }
    LaunchedEffect(id, attempt) {
        busy = true
        message = ""
        results = emptyList()
        if (attempt == 0 && pinned != null) {
            busy = false
            return@LaunchedEffect
        }
        if (attempt == 0 && query.isBlank()) {
            val metadata =
                withContext(Dispatchers.IO) {
                    runCatching {
                            JSONObject(
                                fetch(
                                    "https://www.youtube.com/oembed?format=json&url=" +
                                        encode("https://www.youtube.com/watch?v=$id")
                                )
                            )
                        }
                        .getOrNull()
                }
            if (query.isNotBlank()) {
                busy = false
                return@LaunchedEffect
            }
            query = metadata?.optString("title").orEmpty().substringBefore("|").trim().take(100)
        }
        val term = query.trim()
        if (term.isNotEmpty()) {
            try {
                val found =
                    withContext(Dispatchers.IO) {
                        audioResults(
                            fetch(
                                "https://itunes.apple.com/search?entity=podcastEpisode&limit=20&term=" +
                                    encode(term)
                            )
                        )
                    }
                if (term == query.trim()) results = found
                if (found.isEmpty()) message = "No audio matches. Try fewer words or the show name."
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                message = "Audio search unavailable. Check your connection and try again."
            }
        } else message = "Enter the show or episode title to find its audio edition."
        busy = false
    }
    LazyColumn(
        Modifier.fillMaxSize().background(paper).systemBarsPadding().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Round(A.ArrowBack, "Close") { close() }
                Label("Podcast audio", 24, true, mod = Modifier.weight(1f).padding(start = 12.dp))
            }
            Gap(14)
            Label(
                "Choose the publisher’s audio edition for background listening and the mini-player. Check the show and date before playing.",
                14,
                color = muted,
            )
            Gap(12)
            Chip(
                "Watch on " + if (source.contains("music.youtube")) "YouTube Music" else "YouTube",
                I.SmartDisplay,
                mod = Modifier.fillMaxWidth(),
            ) {
                audio = false
            }
            Gap(6)
            Chip("Open in NewPipe", I.Headphones, mod = Modifier.fillMaxWidth()) {
                val intent =
                    android.content
                        .Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://www.youtube.com/watch?v=$id"),
                        )
                        .setPackage("org.schabi.newpipe")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { app.startActivity(intent) }
                    .onFailure { app.say("NewPipe is required for this option.") }
            }
            Label(
                "In NewPipe, use the external audio player option and choose Wavecast.",
                13,
                color = muted,
                mod = Modifier.padding(8.dp),
            )
            Gap(14)
            OutlinedTextField(
                query,
                {
                    query = it
                    results = emptyList()
                    message = ""
                },
                label = { Text("Episode or show") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = pill,
                trailingIcon = { Round(I.Search, "Search audio") { attempt++ } },
            )
            Gap(10)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) Label(message, 14, color = muted)
            if (pinned != null) Label("Saved audio edition", 16, true)
        }
        items(listOfNotNull(pinned) + results.filter { it.id != pinned?.id }) { e ->
            Column(Modifier.fillMaxWidth().background(surfaceTile, rnd(24)).padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Cover(e.art, Modifier.size(64.dp))
                    Column(Modifier.weight(1f)) {
                        Label(e.show.title, 13, true, muted, lines = 2)
                        Label(e.title, 16, true, lines = 3)
                        Label(
                            listOf(e.date, length(e.duration))
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            12,
                            color = muted,
                        )
                    }
                }
                Gap(10)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Play audio", I.PlayArrow, purple, onAccent, Modifier.weight(1f)) {
                        val episode =
                            (app.saved + app.feeds[e.show.feed].orEmpty() + app.history)
                                .firstOrNull { it.id == e.id } ?: e
                        if (app.engine == null) app.say("Player starting. Tap again.")
                        else {
                            app.play(episode)
                            route.go(0)
                            route.full = true
                        }
                    }
                    val selected = pinned?.id == e.id
                    Round(
                        if (selected) I.Bookmark else I.BookmarkBorder,
                        if (selected) "Forget match" else "Remember match",
                    ) {
                        pinned = if (selected) null else e
                        app.save(key, listOfNotNull(pinned))
                        if (!selected)
                            app.prefs.edit().putString("videoTitle:" + source, e.title).apply()
                        if (!selected && source !in app.links) {
                            app.links.add(0, source)
                            app.save("links", app.links)
                        }
                        app.say(if (selected) "Match cleared" else "Saved in Library → YouTube")
                    }
                }
            }
        }
    }
}
