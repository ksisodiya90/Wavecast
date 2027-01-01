@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlin.math.*
import kotlinx.coroutines.*

class Nav : androidx.lifecycle.ViewModel() {
    var web by mutableStateOf("")
    var settings by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    var show by mutableStateOf<Show?>(null)
    var full by mutableStateOf(false)
    var sheet by mutableStateOf("")
    var detail by mutableStateOf<Episode?>(null)
    var query by mutableStateOf("")
    var library by mutableStateOf("Shows")
    var hits by mutableStateOf<List<Show>?>(null)

    fun go(i: Int) {
        settings = false
        web = ""
        tab = i
        show = null
        full = false
        sheet = ""
    }

    fun open(s: Show) {
        show = s
        full = false
        sheet = ""
    }

    fun info(e: Episode) {
        detail = e
        sheet = "Episode"
    }
}

val nav = staticCompositionLocalOf<Nav> { error("No navigation") }

class MainActivity : ComponentActivity() {
    private val route by viewModels<Nav>()
    private val controller by lazy {
        MediaController.Builder(this, SessionToken(this, ComponentName(this, Radio::class.java)))
            .buildAsync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as Wave
        controller
        if (savedInstanceState == null) incoming(intent)
        setContent {
            val theme = remember { Appearance(app) }
            val night =
                when (theme.mode) {
                    "Light" -> false
                    "Dark" -> true
                    else -> isSystemInDarkTheme()
                }
            CompositionLocalProvider(
                wave provides app,
                nav provides route,
                appearance provides theme,
                dark provides night,
            ) {
                MaterialExpressiveTheme(colorScheme = waveScheme(night, theme)) {
                    if (route.web.isNotEmpty()) {
                        SideEffect {
                            val bars = WindowCompat.getInsetsController(window, window.decorView)
                            bars.isAppearanceLightStatusBars = !night
                            bars.isAppearanceLightNavigationBars = !night
                        }
                        VideoPage(route.web)
                        return@MaterialExpressiveTheme
                    }
                    val darkPage = route.full || route.show != null
                    val current = app.current
                    val panel = remember { PanelMotion() }
                    SideEffect {
                        val bars = WindowCompat.getInsetsController(window, window.decorView)
                        bars.isAppearanceLightStatusBars =
                            !night && route.show == null && panel.progress < .95f
                        bars.isAppearanceLightNavigationBars =
                            !night && current == null && !darkPage
                    }
                    BackHandler(
                        route.settings || route.full || route.show != null || route.tab != 0
                    ) {
                        if (route.full) route.full = false
                        else if (route.settings) route.settings = false
                        else if (route.show != null) route.show = null else route.go(0)
                    }
                    val holder = rememberSaveableStateHolder()
                    val density = LocalDensity.current
                    val miniHeight =
                        if (current == null) 0
                        else
                            with(density) { 66.dp.roundToPx() } +
                                WindowInsets.navigationBars.getBottom(density)
                    LaunchedEffect(route.full, current != null) {
                        panel.settle(route.full && current != null)
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .background(if (current == null) paper else Color.Black)
                            .imePadding()
                            .followPlayer(panel, route, miniHeight),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(Modifier.widthIn(max = 660.dp).fillMaxSize()) {
                            Box(
                                Modifier.weight(1f)
                                    .fillMaxWidth()
                                    .clip(
                                        if (current == null) RectangleShape
                                        else
                                            RoundedCornerShape(
                                                bottomStart = 32.dp,
                                                bottomEnd = 32.dp,
                                            )
                                    )
                                    .background(paper)
                            ) {
                                val show = route.show
                                if (route.settings) SettingsPage()
                                else if (show != null) ShowPage(show)
                                else {
                                    AnimatedContent(
                                        route.tab,
                                        transitionSpec = {
                                            val dir = if (targetState > initialState) 1 else -1
                                            if (!app.motion)
                                                EnterTransition.None togetherWith
                                                    ExitTransition.None
                                            else
                                                (slideInHorizontally(tween(320)) { dir * it / 5 } +
                                                    fadeIn(tween(230))) togetherWith
                                                    (slideOutHorizontally(tween(210)) {
                                                        -dir * it / 5
                                                    } + fadeOut(tween(145)))
                                        },
                                        label = "Navigate",
                                    ) { page ->
                                        holder.SaveableStateProvider(page) {
                                            when (page) {
                                                0 -> Home()
                                                1 -> QueuePage()
                                                2 -> LibraryPage()
                                                else -> SearchPage()
                                            }
                                        }
                                    }
                                    Dock(
                                        Modifier.align(Alignment.BottomCenter)
                                            .then(
                                                if (current == null)
                                                    Modifier.navigationBarsPadding()
                                                else Modifier
                                            )
                                    )
                                }
                            }
                            if (current != null)
                                Spacer(Modifier.height(with(density) { miniHeight.toDp() }))
                        }
                        if (current != null) PlayerSurface(current, panel, miniHeight)
                        if (route.sheet != "") Sheets()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming(intent)
    }

    private var pendingStream = 0

    private fun incoming(i: Intent) {
        val requestNumber = ++pendingStream
        if (i.action == Intent.ACTION_VIEW) {
            val app = application as Wave
            val url = i.dataString.orEmpty()
            if (!validAudioIntent(url, i.type)) return app.say("Choose an HTTPS audio stream.")
            val title =
                (i.getStringExtra(Intent.EXTRA_TITLE) ?: i.getStringExtra("title"))
                    .orEmpty()
                    .trim()
                    .take(240)
                    .ifBlank { "Live audio" }
            val artist =
                i.getStringExtra("artist").orEmpty().trim().take(120).ifBlank { "External audio" }
            controller.addListener(
                {
                    if (requestNumber == pendingStream && !isDestroyed && !isFinishing) {
                        val ep =
                            Episode(
                                Show(artist, feed = "wavecast:stream"),
                                title,
                                "wavecast:temporary",
                                desc =
                                    "Temporary audio stream. Reopen it in the source app if the link expires.",
                                guid =
                                    artist + "|" + title + "|" + url.substringBefore('?').digest(),
                            )
                        app.streamUrl = ep.id to url
                        app.play(ep, 0L)
                        route.go(0)
                        route.full = true
                    }
                },
                androidx.core.content.ContextCompat.getMainExecutor(this),
            )
            return
        }
        if (i.action == "player") {
            route.web = ""
            route.full = true
        }
        if (i.action == Intent.ACTION_SEND) {
            val raw = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            route.go(3)
            route.query = Regex("""https://\S+""").find(raw)?.value ?: raw
            route.hits = null
            if (youtube(route.query)) route.web = route.query
        }
    }

    override fun onDestroy() {
        MediaController.releaseFuture(controller)
        super.onDestroy()
    }
}

@Composable
fun Dock(mod: Modifier) {
    val route = nav.current
    Row(
        mod.padding(bottom = 9.dp)
            .widthIn(max = 344.dp)
            .fillMaxWidth(.88f)
            .shadow(10.dp, pill)
            .background(surfaceTile, pill)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(I.Home, A.QueueMusic, I.LibraryMusic, I.Search).forEachIndexed { i, icon ->
            val bg by
                animateColorAsState(
                    if (i == route.tab) lerp(lavender, purple, .19f) else Color.Transparent
                )
            Box(
                Modifier.weight(1f).height(48.dp).bounce(bg, pill) { route.go(i) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    listOf("Home", "Up next", "Library", "Search")[i],
                    Modifier.size(24.dp)
                        .scale(
                            animateFloatAsState(
                                    if (i == route.tab && wave.current.motion) 1.14f else 1f,
                                    spring(.46f, 500f),
                                    label = "Selected tab",
                                )
                                .value
                        ),
                    tint = ink,
                )
            }
        }
    }
}

// The drag lives on a stationary parent. Neither the sliding artwork nor a
// recomposition at the mini-player boundary can change its coordinate frame.
private class PanelMotion {
    var progress by mutableFloatStateOf(0f)
    var animation: Job? = null

    suspend fun settle(open: Boolean) {
        animation?.cancel()
        coroutineScope {
            animation = launch {
                val end = if (open) 1f else 0f
                if (progress != end)
                    animate(
                        progress,
                        end,
                        animationSpec =
                            spring(
                                dampingRatio = 1f,
                                stiffness = 510f,
                                visibilityThreshold = .0005f,
                            ),
                    ) { value, _ ->
                        progress = value.coerceIn(0f, 1f)
                    }
                progress = end
            }
        }
    }
}

private fun Modifier.followPlayer(panel: PanelMotion, route: Nav, miniHeight: Int) =
    if (miniHeight == 0) this
    else
        pointerInput(panel, miniHeight) {
            val scope = CoroutineScope(currentCoroutineContext())
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val travel = (size.height - miniHeight).coerceAtLeast(1)
                val top = travel * (1f - panel.progress)
                if (route.sheet.isNotEmpty() || down.position.y < top) return@awaitEachGesture
                val initial = panel.progress
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var dragging = false
                var cancelled = true
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (!change.pressed) {
                        cancelled = false
                        break
                    }
                    val delta = change.position - down.position
                    if (!dragging) {
                        if (
                            abs(delta.x) > viewConfiguration.touchSlop &&
                                abs(delta.x) > abs(delta.y)
                        )
                            return@awaitEachGesture
                        if (abs(delta.y) <= viewConfiguration.touchSlop) continue
                        if (
                            initial >= 1f &&
                                (delta.y < 0 ||
                                    down.position.y > max(240.dp.toPx(), size.height * .56f))
                        )
                            return@awaitEachGesture
                        if (initial <= 0f && delta.y > 0) return@awaitEachGesture
                        panel.animation?.cancel()
                        dragging = true
                    }
                    change.consume()
                    panel.progress = (initial - delta.y / travel).coerceIn(0f, 1f)
                }
                if (dragging) {
                    val velocity = tracker.calculateVelocity().y
                    val target =
                        when {
                            cancelled -> route.full
                            abs(velocity) > 550.dp.toPx() -> velocity < 0
                            route.full -> panel.progress > .72f
                            else -> panel.progress > .28f
                        }
                    if (route.full != target) route.full = target
                    else scope.launch { panel.settle(target) }
                }
            }
        }

@Composable
private fun PlayerSurface(e: Episode, panel: PanelMotion, miniHeight: Int) {
    val fraction = panel.progress
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val travel = (constraints.maxHeight - miniHeight).coerceAtLeast(0)
        val radius = 32.dp * (1f - fraction)
        Box(
            Modifier.fillMaxSize()
                .offset { IntOffset(0, ((1f - fraction) * travel).roundToInt()) }
                .clip(RoundedCornerShape(topStart = radius, topEnd = radius))
                .background(Color.Black)
        ) {
            if (fraction > 0f) PlayerPage(e, fraction)
            if (fraction < .23f)
                Box(Modifier.graphicsLayer { alpha = 1f - fraction / .23f }) { MiniPlayer(e) }
        }
    }
}

@Composable
fun MiniPlayer(e: Episode) {
    val app = wave.current
    val route = nav.current
    val dim = Color(0xff414143)
    Box(
        Modifier.fillMaxWidth()
            .background(Color.Black)
            .navigationBarsPadding()
            .height(66.dp)
            .clickable { route.full = true }
            .padding(horizontal = 17.dp)
    ) {
        Cover(
            e.art,
            Modifier.align(Alignment.CenterStart).size(43.dp).semantics {
                contentDescription = "Open player for " + e.title
            },
            9,
        )
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Round(I.Replay30, "Back 30 seconds", dim, Color.White, 48, joined(-1), 24) {
                app.seek(app.position - 30000)
            }
            Box(
                Modifier.size(54.dp, 48.dp).bounce(Color(0xff4e6383), rnd(8)) { app.toggle(e) },
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { app.position.toFloat() / app.duration.coerceAtLeast(1) },
                    modifier = Modifier.size(39.dp),
                    strokeWidth = 1.5.dp,
                    color = Color.White,
                    trackColor = Color(0x668fa8cc),
                    gapSize = 0.dp,
                )
                if (app.buffering)
                    CircularProgressIndicator(Modifier.size(25.dp), Color.White, strokeWidth = 2.dp)
                else
                    Icon(
                        if (app.playing) I.Pause else I.PlayArrow,
                        if (app.playing) "Pause" else "Play",
                        tint = Color.White,
                    )
            }
            Round(I.Forward30, "Forward 30 seconds", dim, Color.White, 48, joined(1), 24) {
                app.seek(app.position + 30000)
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            Round(
                if (app.sleepTime == 0L) I.BedtimeOff else I.Bedtime,
                "Sleep timer",
                if (app.sleepTime == 0L) dim else lavender,
                if (app.sleepTime == 0L) Color.White else ink,
                46,
                iconSize = 21,
            ) {
                route.sheet = "Sleep timer"
            }
        }
    }
}
