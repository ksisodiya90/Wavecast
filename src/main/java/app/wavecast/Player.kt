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
fun PlayerPage(e: Episode, expansion: Float) {
    val detailAlpha = ((expansion - .20f) / .36f).coerceIn(0f, 1f)
    val artFraction = (expansion / .65f).coerceIn(0f, 1f)
    val app = wave.current
    val route = nav.current
    var bg by
        remember(e.id) { mutableStateOf(if (e == intro) Color(0xff211738) else Color(0xff29203a)) }
    val light = lerp(bg, Color.White, .84f)
    val soft = lerp(bg, Color.White, .17f)
    var jump by remember(e.id) { mutableIntStateOf(0) }
    LaunchedEffect(jump) {
        if (jump != 0) {
            delay(650)
            jump = 0
        }
    }
    val liked = app.likes.any { it.id == e.id }
    BoxWithConstraints(Modifier.fillMaxSize().background(bg.copy(alpha = detailAlpha))) {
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
                        (height -
                                (if (compact) 374.dp else 417.dp) -
                                (if (app.activeChapters().isEmpty()) 0.dp else 39.dp))
                            .coerceAtLeast(240.dp)
                            .coerceAtMost(width * 1.12f)
                    )
            ) {
                Cover(
                    e.art,
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            val shrink = 1f - artFraction
                            scaleX = artFraction + shrink * 43.dp.toPx() / size.width
                            scaleY = artFraction + shrink * 43.dp.toPx() / size.height
                            translationX = shrink * 17.dp.toPx()
                            translationY = shrink * 11.5.dp.toPx()
                            shape = RoundedCornerShape((9.dp * shrink) / scaleX)
                            clip = shrink > 0f
                        }
                        .pointerInput(e.id) {
                            detectTapGestures(
                                onDoubleTap = { point ->
                                    jump =
                                        if (point.x < size.width / 2) -app.jumpSeconds
                                        else app.jumpSeconds
                                    app.seek(app.position + jump * 1000L)
                                }
                            )
                        },
                    0,
                ) {
                    bg = it
                }
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { alpha = detailAlpha }
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(.34f),
                                .28f to Color.Transparent,
                                .73f to Color.Transparent,
                                1f to bg,
                            )
                        )
                )
                if (jump != 0)
                    Box(
                        Modifier.align(if (jump < 0) Alignment.CenterStart else Alignment.CenterEnd)
                            .padding(28.dp)
                            .clip(pill)
                            .background(Color.Black.copy(.62f))
                            .padding(18.dp)
                    ) {
                        Label(if (jump < 0) "−${-jump} s" else "+$jump s", 20, true, Color.White)
                    }
                Row(
                    Modifier.graphicsLayer { alpha = detailAlpha }
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .padding(14.dp, 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Round(
                        I.KeyboardArrowDown,
                        "Minimize player",
                        light,
                        Color(0xff201d29),
                        45,
                        joined(-1),
                    ) {
                        route.full = false
                    }
                    Round(I.Info, "Episode information", light, Color(0xff201d29), 45, joined(0)) {
                        route.info(e)
                    }
                    Chip(
                        "Up next",
                        bg = light,
                        fg = Color(0xff201d29),
                        mod = Modifier.weight(1f).height(45.dp),
                        shape = joined(0),
                    ) {
                        route.go(1)
                    }
                    if (e != intro && !e.externalAudio)
                        DownloadButton(e, light, Color(0xff201d29), joined(0))
                    Round(I.MoreHoriz, "More", light, Color(0xff201d29), 45, joined(1)) {
                        route.sheet = "More"
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().graphicsLayer { alpha = detailAlpha },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label(
                    e.show.title,
                    14,
                    color = light,
                    mod =
                        Modifier.clickable(enabled = !e.externalAudio) { route.open(e.show) }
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
                            if (liked) Color(0xff201d29) else Color.White,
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
                val chapters = app.activeChapters()
                val current = chapters.indexOfLast { it.at <= app.position }
                if (chapters.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                val index =
                                    if (current >= 0 && app.position - chapters[current].at > 3000)
                                        current
                                    else current - 1
                                app.seek(chapters.getOrNull(index)?.at ?: 0L)
                            }
                        ) {
                            Icon(I.SkipPrevious, "Previous chapter", tint = light)
                        }
                        Label(
                            chapters.getOrNull(current)?.text ?: "Introduction",
                            14,
                            true,
                            light,
                            Modifier.weight(1f).clickable { route.sheet = "Chapters" },
                            1,
                            true,
                        )
                        IconButton(
                            enabled = current < chapters.lastIndex,
                            onClick = { chapters.getOrNull(current + 1)?.let { app.seek(it.at) } },
                        ) {
                            Icon(
                                I.SkipNext,
                                "Next chapter",
                                tint = if (current < chapters.lastIndex) light else light.copy(.35f),
                            )
                        }
                    }
                } else Gap(9)
                Scrub(light)
                Gap(if (compact) 10 else 18)
                Row(
                    Modifier.padding(horizontal = 29.dp).height(if (compact) 64.dp else 76.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(I.Replay30, if (app.playing) I.Pause else I.PlayArrow, I.Forward30)
                        .forEachIndexed { i, ic ->
                            Box(
                                Modifier.weight(if (i == 1) 1.39f else 1f).fillMaxHeight().bounce(
                                    if (i == 1) light else soft,
                                    joined(i - 1, 50, 9),
                                ) {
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
            app.activeChapters().forEach { cue ->
                if (cue.at > 0)
                    drawCircle(
                        light,
                        3.dp.toPx(),
                        Offset(size.width * (cue.at.toFloat() / duration), y),
                    )
            }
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
                                    Modifier.clickable(enabled = !e.externalAudio) {
                                        route.open(e.show)
                                    },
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
                            if (e != intro && !e.externalAudio)
                                DownloadButton(e, lavender, ink, joined(1))
                        }
                        Label(
                            e.desc.ifBlank { "No show notes provided." },
                            16,
                            mod =
                                Modifier.heightIn(max = 295.dp)
                                    .verticalScroll(rememberScrollState()),
                        )
                        if (e != intro && !e.externalAudio) External(e)
                    }
                "More" ->
                    if (e != null) {
                        Chip("Sleep timer", I.Bedtime) { route.sheet = "Sleep timer" }
                        Chip("View podcast", I.Podcasts) { route.open(e.show) }
                        Label(
                            "Double-tap the left or right side of the artwork to skip ${app.jumpSeconds} seconds. Drag the artwork down to minimize.",
                            14,
                            color = muted,
                        )
                        if (e != intro && !e.externalAudio) External(e)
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
                                fg = if (app.speed == v) onAccent else ink,
                            ) {
                                app.setRate(v)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("Remember speed for this show", 15, true, mod = Modifier.weight(1f))
                        Switch(app.showSpeed, { app.toggleShowRate() })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("Skip silence", 15, true, mod = Modifier.weight(1f))
                        Switch(app.silence, { app.toggleSilence() })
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
    val route = nav.current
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
        Chip("YouTube", I.SmartDisplay) { route.youtubeSearch(e.show.title + " " + e.title, false) }
        Chip("YouTube Music", I.Album) { route.youtubeSearch(e.show.title + " " + e.title, true) }
    }
}

@Composable
fun CueList(e: Episode, transcript: Boolean, close: () -> Unit) {
    val app = wave.current
    var query by remember(e.id, transcript) { mutableStateOf("") }
    var loading by remember(e.id, transcript) { mutableStateOf(transcript) }
    var failed by remember(e.id) { mutableStateOf(false) }
    var generated by remember(e.id) { mutableStateOf(false) }
    var supplied by remember(e.id) { mutableStateOf(emptyList<Cue>()) }
    val working = transcript && app.transcribing == e.id
    LaunchedEffect(e.id, transcript, app.transcriptRevision) {
        if (!transcript) return@LaunchedEffect
        generated = app.words(e).exists()
        failed = false
        supplied =
            withContext(Dispatchers.IO) {
                runCatching {
                        when {
                            generated ->
                                gson
                                    .fromJson(app.words(e).readText(), Array<Cue>::class.java)
                                    .toList()
                            e == intro -> introText
                            e.transcript.isNotEmpty() -> {
                                val cache = java.io.File(app.cacheDir, e.id + ".transcript")
                                if (cache.exists())
                                    gson.fromJson(cache.readText(), Array<Cue>::class.java).toList()
                                else
                                    parseTranscript(fetch(e.transcript), e.transcriptType).also {
                                        cues ->
                                        if (cues.isNotEmpty())
                                            runCatching { cache.writeText(gson.toJson(cues)) }
                                    }
                            }
                            else -> emptyList()
                        }
                    }
                    .getOrElse {
                        failed = true
                        emptyList()
                    }
            }
        loading = false
    }
    val chapters = app.activeChapters()
    val fallback = !transcript && chapters.isEmpty()
    val list =
        when {
            working -> app.partialLines
            transcript -> supplied
            fallback -> remember(app.duration) { timeJumps(app.duration) }
            else -> chapters
        }
    if (fallback) {
        if (app.checkingChapters) LinearProgressIndicator(Modifier.fillMaxWidth())
        Label(
            when {
                app.checkingChapters -> "Loading publisher chapters…"
                list.isEmpty() -> "Start playback to see time jumps."
                else -> "No publisher chapters found. Use these time jumps instead."
            },
            14,
            color = muted,
        )
        if (!app.checkingChapters && e.chapters.isNotEmpty())
            TextButton({ app.readChapters(e) }) { Text("Retry publisher chapters") }
    }
    if (working) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Transcribing · " + app.percent + "%", 15, true, purple, Modifier.weight(1f))
            TextButton(onClick = { app.transcriptJob?.cancel() }) { Text("Stop") }
        }
        LinearProgressIndicator(
            progress = { app.percent / 100f },
            modifier = Modifier.fillMaxWidth(),
        )
        if (app.draftLine.isNotBlank()) Label(app.draftLine, 16, color = muted, lines = 3)
        else if (list.isEmpty()) Label("Listening for the first words…", 14, color = muted)
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (transcript && !working && list.isEmpty()) {
        Label(
            if (failed) "Couldn’t load this transcript."
            else "The publisher hasn’t supplied a transcript.",
            color = muted,
        )
        Label(
            "English transcription runs on your phone. You can read and play each section as it’s ready. Keep Wavecast open while it works.",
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
    if (list.isNotEmpty()) {
        if (transcript) {
            if (!working)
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
        LaunchedEffect(e.id, query, fallback) {
            scroll.scrollToItem(if (query.isBlank()) index.coerceAtLeast(0) else 0)
        }
        if (matches.isEmpty()) Label("No matching lines.")
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 390.dp),
            state = scroll,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(matches) { cue ->
                val active = list.getOrNull(index) == cue
                Column(
                    Modifier.fillMaxWidth()
                        .clip(rnd(17))
                        .background(if (active) lavender else surfaceTile)
                        .clickable(enabled = cue.at >= 0) {
                            app.jumpToCue(cue.at)
                            close()
                        }
                        .padding(14.dp)
                ) {
                    if (cue.at >= 0 && !fallback) Label(clock(cue.at), 13, true, purple)
                    Label(cue.text, 16, active)
                }
            }
        }
    }
}
