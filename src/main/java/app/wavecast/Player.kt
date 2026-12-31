@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun PlayerPage(e: Episode) {
    val app = wave.current
    val route = nav.current
    var bg by
        remember(e.id) { mutableStateOf(if (e == intro) Color(0xff211738) else Color(0xff29203a)) }
    val light = lerp(bg, Color.White, .84f)
    val soft = lerp(bg, Color.White, .17f)
    val liked = app.likes.any { it.id == e.id }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(bg).verticalSwipe(false) { route.full = false }
    ) {
        val compact = maxHeight < 700.dp
        val width = maxWidth
        val height = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(
                        (height - (if (compact) 374.dp else 417.dp))
                            .coerceAtLeast(240.dp)
                            .coerceAtMost(width * 1.12f)
                    )
            ) {
                Cover(e.art, Modifier.fillMaxSize(), 0) { bg = it }
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(.34f),
                                .28f to Color.Transparent,
                                .73f to Color.Transparent,
                                1f to bg,
                            )
                        )
                )
                Row(
                    Modifier.statusBarsPadding().fillMaxWidth().padding(14.dp, 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Round(I.KeyboardArrowDown, "Minimize player", light, ink, 45, joined(-1)) {
                        route.full = false
                    }
                    Round(I.Info, "Episode information", light, ink, 45, joined(0)) {
                        route.info(e)
                    }
                    Chip(
                        "Up next",
                        bg = light,
                        mod = Modifier.weight(1f).height(45.dp),
                        shape = joined(0),
                    ) {
                        route.go(1)
                    }
                    if (e != intro) DownloadButton(e, light, ink, joined(0))
                    Round(I.MoreHoriz, "More", light, ink, 45, joined(1)) { route.sheet = "More" }
                }
            }
            Label(
                e.show.title,
                14,
                color = light,
                mod =
                    Modifier.clickable { route.open(e.show) }
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                lines = 1,
                center = true,
            )
            Label(
                e.title,
                if (compact) 20 else 22,
                true,
                Color.White,
                Modifier.padding(horizontal = 23.dp),
                3,
                true,
            )
            Gap(if (compact) 11 else 19)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Chip(
                        if (liked) "Liked" else "Like",
                        if (liked) I.Favorite else I.FavoriteBorder,
                        if (liked) light else soft,
                        if (liked) ink else Color.White,
                    ) {
                        app.like(e)
                    }
                }
                item {
                    Chip(app.speed.toString() + "×", I.Speed, soft, Color.White) {
                        route.sheet = "Speed"
                    }
                }
                item {
                    Chip("Bookmarks", I.BookmarkBorder, soft, Color.White) {
                        route.sheet = "Bookmarks"
                    }
                }
                item {
                    Chip(
                        if (app.sleepTime > 0) clock(app.remaining)
                        else if (app.sleepTime < 0) "End of episode" else "Sleep",
                        I.Bedtime,
                        soft,
                        Color.White,
                    ) {
                        route.sheet = "Sleep timer"
                    }
                }
            }
            Gap(9)
            Scrub(light)
            Gap(if (compact) 10 else 18)
            Row(
                Modifier.padding(horizontal = 29.dp).height(if (compact) 64.dp else 76.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(I.Replay30, if (app.playing) I.Pause else I.PlayArrow, I.Forward30)
                    .forEachIndexed { i, ic ->
                        Box(
                            Modifier.weight(if (i == 1) 1.39f else 1f)
                                .fillMaxHeight()
                                .clip(joined(i - 1, 50, 9))
                                .background(if (i == 1) light else soft)
                                .clickable {
                                    if (i == 1) app.toggle(e)
                                    else app.seek(app.position + (i - 1) * 30000)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (i == 1 && app.buffering) CircularProgressIndicator(color = bg)
                            else
                                Icon(
                                    ic,
                                    listOf(
                                        "Back 30 seconds",
                                        if (app.playing) "Pause" else "Play",
                                        "Forward 30 seconds",
                                    )[i],
                                    Modifier.size(if (i == 1) 42.dp else 32.dp),
                                    tint = if (i == 1) bg else Color.White,
                                )
                        }
                    }
            }
            Gap(9)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Chip("Chapters", I.FormatListNumbered, Color.Transparent, light) {
                    route.sheet = "Chapters"
                }
                Chip("Transcript", I.Subtitles, Color.Transparent, light) {
                    route.sheet = "Transcript"
                }
            }
            Gap(12)
        }
    }
}

@Composable
fun Scrub(light: Color) {
    val app = wave.current
    val duration = app.duration.coerceAtLeast(1)
    var temp by remember { mutableFloatStateOf(-1f) }
    val ratio = if (temp >= 0) temp else (app.position.toFloat() / duration).coerceIn(0f, 1f)
    val phase by
        rememberInfiniteTransition()
            .animateFloat(0f, 6.283f, infiniteRepeatable(tween(1100, easing = LinearEasing)))
    Column(Modifier.padding(horizontal = 21.dp)) {
        Canvas(
            Modifier.fillMaxWidth()
                .height(42.dp)
                .semantics {
                    contentDescription = "Playback position"
                    progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
                    setProgress {
                        app.seek((it * duration).toLong())
                        true
                    }
                }
                .pointerInput(duration) {
                    detectTapGestures { app.seek((duration * it.x / size.width).toLong()) }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (temp >= 0) app.seek((duration * temp).toLong())
                            temp = -1f
                        },
                        onDragCancel = { temp = -1f },
                    ) { change, _ ->
                        change.consume()
                        temp = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                }
        ) {
            val y = size.height / 2
            val x = size.width * ratio
            if (x < size.width - 7.dp.toPx())
                drawLine(
                    light.copy(.32f),
                    Offset(x + 7.dp.toPx(), y),
                    Offset(size.width, y),
                    4.dp.toPx(),
                    StrokeCap.Round,
                )
            val path = Path()
            for (i in 0..x.toInt() step 2) {
                val dy = if (app.playing) sin(i / 5.dp.toPx() - phase) * 3.dp.toPx() else 0f
                if (i == 0) path.moveTo(0f, y + dy) else path.lineTo(i.toFloat(), y + dy)
            }
            drawPath(
                path,
                light,
                style =
                    androidx.compose.ui.graphics.drawscope.Stroke(
                        4.dp.toPx(),
                        cap = StrokeCap.Round,
                    ),
            )
            drawLine(
                light,
                Offset(x, y - 14.dp.toPx()),
                Offset(x, y + 14.dp.toPx()),
                4.dp.toPx(),
                StrokeCap.Round,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label(clock((ratio * duration).toLong()), 13, true, light)
            Label("−" + clock(((1 - ratio) * duration).toLong()), 13, true, light)
        }
    }
}

@Composable
fun Sheets() {
    val app = wave.current
    val route = nav.current
    val page = route.sheet
    val e = if (page == "Episode") route.detail else app.current
    val close = { route.sheet = "" }
    ModalBottomSheet(
        onDismissRequest = close,
        containerColor = paper,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 19.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (page != "Episode") Label(page, 27, true)
            when (page) {
                "Episode" ->
                    if (e != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(e.art, Modifier.size(77.dp))
                            Column(Modifier.weight(1f)) {
                                Label(
                                    e.show.title,
                                    14,
                                    true,
                                    purple,
                                    Modifier.clickable { route.open(e.show) },
                                    2,
                                )
                                Label(e.title, 19, true, lines = 3)
                            }
                        }
                        Label(
                            listOf(e.date, length(e.duration))
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            13,
                            color = muted,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val same = app.current?.id == e.id
                            Chip(
                                if (same && app.playing) "Player" else "Play",
                                I.PlayArrow,
                                purple,
                                Color.White,
                                Modifier.weight(1f).height(49.dp),
                                joined(-1),
                            ) {
                                if (!same || !app.playing) app.toggle(e)
                                close()
                                route.full = true
                            }
                            Round(
                                if (app.likes.any { it.id == e.id }) I.Favorite
                                else I.FavoriteBorder,
                                "Like",
                                lavender,
                                ink,
                                49,
                                joined(0),
                            ) {
                                app.like(e)
                            }
                            Round(
                                if (app.queue.any { it.id == e.id }) A.PlaylistAddCheck
                                else A.PlaylistAdd,
                                "Queue",
                                lavender,
                                ink,
                                49,
                                joined(if (e == intro) 1 else 0),
                            ) {
                                app.enqueue(e)
                            }
                            if (e != intro) DownloadButton(e, lavender, ink, joined(1))
                        }
                        Label(
                            e.desc.ifBlank { "No show notes provided." },
                            16,
                            mod =
                                Modifier.heightIn(max = 295.dp)
                                    .verticalScroll(rememberScrollState()),
                        )
                        if (e != intro) External(e)
                    }
                "More" ->
                    if (e != null) {
                        Chip("Sleep timer", I.Bedtime) { route.sheet = "Sleep timer" }
                        Chip("View podcast", I.Podcasts) { route.open(e.show) }
                        if (e != intro) External(e)
                    }
                "Sleep timer" -> {
                    if (app.sleepTime != 0L)
                        Label(
                            if (app.sleepTime < 0) "Stops at the end of the episode"
                            else clock(app.remaining) + " left",
                            color = purple,
                        )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(5, 15, 30, 45, 60).forEach { n ->
                            Chip(n.toString(), mod = Modifier.weight(1f)) {
                                app.timer(n)
                                close()
                            }
                        }
                    }
                    Label("Minutes", 13, color = muted)
                    Chip("End of episode", I.Bedtime) {
                        app.timer(-1)
                        close()
                    }
                    if (app.sleepTime != 0L)
                        Chip("Turn off", I.Close) {
                            app.timer(0)
                            close()
                        }
                }
                "Speed" -> {
                    Label(app.speed.toString() + "×", 34, true, purple)
                    Slider(
                        value = app.speed,
                        onValueChange = { app.setRate((it * 20).roundToInt() / 20f) },
                        valueRange = .5f..3f,
                        steps = 49,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        listOf(.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { v ->
                            Chip(
                                v.toString() + "×",
                                bg = if (app.speed == v) purple else lavender,
                                fg = if (app.speed == v) Color.White else ink,
                            ) {
                                app.setRate(v)
                            }
                        }
                    }
                }
                "Bookmarks" ->
                    if (e != null) {
                        val marks =
                            remember(e, app.bookmarked.toList()) {
                                app.stamps(e).toMutableStateList()
                            }
                        Chip("Save at " + clock(app.position), I.BookmarkAdd, purple, Color.White) {
                            val t = app.position
                            if (t !in marks) {
                                app.mark(e, t)
                                marks.add(t)
                            }
                        }
                        LazyColumn(Modifier.heightIn(max = 350.dp)) {
                            items(marks.sorted()) { at ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            app.seek(at)
                                            close()
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label(clock(at), 18, true, mod = Modifier.weight(1f))
                                    Round(I.DeleteOutline, "Remove bookmark") {
                                        app.mark(e, at)
                                        marks.remove(at)
                                    }
                                }
                            }
                        }
                    }
                "Chapters",
                "Transcript" -> if (e != null) CueList(e, page == "Transcript", close)
            }
        }
    }
}

@Composable
fun External(e: Episode) {
    val app = wave.current
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Chip("Share", I.Share) {
            val send =
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, e.title + "\n" + e.link.ifBlank { e.url })
            app.startActivity(
                Intent.createChooser(send, "Share episode").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Chip("YouTube", I.SmartDisplay) { app.youtubeSearch(e.show.title + " " + e.title, false) }
        Chip("YouTube Music", I.Album) { app.youtubeSearch(e.show.title + " " + e.title, true) }
    }
}

@Composable
fun CueList(e: Episode, transcript: Boolean, close: () -> Unit) {
    val app = wave.current
    var list by remember(e, transcript) { mutableStateOf(emptyList<Cue>()) }
    var loading by remember(e, transcript) { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var generated by remember { mutableStateOf(false) }
    LaunchedEffect(e.id, transcript, app.transcriptRevision) {
        generated = transcript && app.words(e).exists()
        list =
            withContext(Dispatchers.IO) {
                runCatching {
                        when {
                            !transcript ->
                                if (e.chapters.isNotEmpty())
                                    chapterJson(fetch(e.chapters)).ifEmpty { e.marks }
                                else e.marks
                            generated ->
                                gson
                                    .fromJson(app.words(e).readText(), Array<Cue>::class.java)
                                    .toList()
                            e == intro -> introText
                            e.transcript.isNotEmpty() ->
                                parseTranscript(fetch(e.transcript), e.transcriptType)
                            else -> emptyList()
                        }
                    }
                    .getOrElse {
                        failed = true
                        if (!transcript) e.marks else emptyList()
                    }
            }
        loading = false
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (list.isEmpty()) {
        Label(
            when {
                failed ->
                    "Couldn’t load this " + (if (transcript) "transcript." else "chapter list.")
                transcript -> "The publisher hasn’t supplied a transcript."
                else ->
                    "No chapters in this feed or its show notes. Save your own timestamps in Bookmarks."
            },
            color = muted,
        )
    } else {
        if (transcript) {
            Label(
                if (generated) "Generated on this device · English" else "Episode transcript",
                13,
                color = muted,
            )
            OutlinedTextField(
                query,
                { query = it },
                Modifier.fillMaxWidth(),
                placeholder = { Text("Find in transcript") },
                singleLine = true,
                shape = pill,
                leadingIcon = { Icon(I.Search, null) },
            )
        }
        val matches = remember(query, list) { list.filter { it.text.contains(query, true) } }
        val index = list.indexOfLast { it.at >= 0 && it.at <= app.position }
        val scroll = rememberLazyListState()
        LaunchedEffect(list, query) {
            scroll.scrollToItem(if (query.isBlank()) index.coerceAtLeast(0) else 0)
        }
        if (matches.isEmpty()) Label("No matching lines.")
        LazyColumn(
            Modifier.heightIn(max = 390.dp),
            state = scroll,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(matches) { cue ->
                val active = list.getOrNull(index) == cue
                Column(
                    Modifier.fillMaxWidth()
                        .clip(rnd(17))
                        .background(if (active) lavender else Color(0xffefedf5))
                        .clickable(enabled = cue.at >= 0) {
                            app.seek(cue.at)
                            close()
                        }
                        .padding(14.dp)
                ) {
                    if (cue.at >= 0) Label(clock(cue.at), 13, true, purple)
                    Label(cue.text, 16, active)
                }
            }
        }
    }
    if (transcript && !loading) {
        if (app.transcribing == e.id) {
            LinearProgressIndicator(
                progress = { app.percent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Chip("Stop transcription · " + app.percent + "%", I.Stop) {
                app.transcriptJob?.cancel()
            }
        } else if (e != intro && list.isEmpty()) {
            Label(
                "English transcription runs on your phone. Keep Wavecast open while it works. Results may contain mistakes.",
                14,
                color = muted,
            )
            if (app.saved.any { it.id == e.id })
                Chip("Transcribe on device", I.RecordVoiceOver, purple, Color.White) {
                    app.startText(e)
                }
            else
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DownloadButton(e)
                    Label("Download to transcribe")
                }
        }
    }
}
