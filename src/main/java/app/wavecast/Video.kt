@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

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
fun VideoPage(link: String) {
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
