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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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
    var tab by mutableIntStateOf(0)
    var show by mutableStateOf<Show?>(null)
    var full by mutableStateOf(false)
    var sheet by mutableStateOf("")
    var detail by mutableStateOf<Episode?>(null)
    var query by mutableStateOf("")
    var library by mutableStateOf("Shows")
    var hits by mutableStateOf<List<Show>?>(null)

    fun go(i: Int) {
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
            CompositionLocalProvider(wave provides app, nav provides route) {
                MaterialExpressiveTheme(
                    colorScheme =
                        lightColorScheme(
                            primary = purple,
                            onPrimary = Color.White,
                            surface = paper,
                            onSurface = ink,
                            primaryContainer = lavender,
                        )
                ) {
                    val darkPage = route.full || route.show != null
                    val current = app.current
                    SideEffect {
                        val bars = WindowCompat.getInsetsController(window, window.decorView)
                        bars.isAppearanceLightStatusBars = !darkPage
                        bars.isAppearanceLightNavigationBars = current == null && !darkPage
                    }
                    BackHandler(route.full || route.show != null || route.tab != 0) {
                        if (route.full) route.full = false
                        else if (route.show != null) route.show = null else route.go(0)
                    }
                    val holder = rememberSaveableStateHolder()
                    Box(
                        Modifier.fillMaxSize()
                            .background(if (current == null) paper else Color.Black)
                            .imePadding(),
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
                                if (show != null) ShowPage(show)
                                else {
                                    holder.SaveableStateProvider(route.tab) {
                                        when (route.tab) {
                                            0 -> Home()
                                            1 -> QueuePage()
                                            2 -> LibraryPage()
                                            else -> SearchPage()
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
                            if (current != null) MiniPlayer(current)
                        }
                        AnimatedVisibility(
                            route.full && current != null,
                            enter = slideInVertically { it },
                            exit = slideOutVertically { it },
                        ) {
                            current?.let { PlayerPage(it) }
                        }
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

    private fun incoming(i: Intent) {
        if (i.action == "player") route.full = true
        if (i.action == Intent.ACTION_SEND) {
            val raw = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            route.go(3)
            route.query = Regex("""https://\S+""").find(raw)?.value ?: raw
            route.hits = null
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
            .background(Color(0xfff4f1f8), pill)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        listOf(I.Inbox, A.QueueMusic, I.LibraryMusic, I.Search).forEachIndexed { i, icon ->
            val bg by
                animateColorAsState(if (i == route.tab) Color(0xffcbc1ff) else Color.Transparent)
            Box(
                Modifier.weight(1f).height(48.dp).clip(pill).background(bg).clickable {
                    route.go(i)
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    listOf("Home", "Up next", "Library", "Search")[i],
                    Modifier.size(24.dp),
                    tint = ink,
                )
            }
        }
    }
}

fun Modifier.verticalSwipe(up: Boolean, open: () -> Unit) =
    pointerInput(up) {
        var delta = 0f
        detectVerticalDragGestures(
            onDragStart = { delta = 0f },
            onDragEnd = { if ((if (up) -delta else delta) > 38.dp.toPx()) open() },
        ) { change, y ->
            change.consume()
            delta += y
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
            .verticalSwipe(true) { route.full = true }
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
                Modifier.size(54.dp, 48.dp).clip(rnd(8)).background(Color(0xff4e6383)).clickable {
                    app.toggle(e)
                },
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
