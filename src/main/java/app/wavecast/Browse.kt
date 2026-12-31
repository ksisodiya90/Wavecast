@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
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
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun EpisodeCard(e: Episode, i: Int = 0) {
    val app = wave.current
    val route = nav.current
    val hue = i % tones.size
    val fg = accents[hue]
    val active = app.current?.id == e.id
    val queued = app.queue.any { it.id == e.id }
    val playing = active && app.playing
    val progress = if (active) app.position else app.resume(e)
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(rnd(26))
            .background(tones[hue])
            .clickable { route.info(e) }
            .padding(15.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Cover(e.art, Modifier.size(56.dp).clickable { route.open(e.show) }, 13)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(e.show.title, 12, color = fg, lines = 1)
                Label(e.title, 17, true, lines = 2)
            }
            Round(
                I.MoreVert,
                "Episode options",
                fg.copy(.10f),
                size = 37,
                shape = flower(8, .09f),
                iconSize = 20,
            ) {
                route.info(e)
            }
        }
        Gap(11)
        Label(
            listOf(e.date, length(e.duration)).filter { it.isNotBlank() }.joinToString("  ·  "),
            12,
            true,
            fg,
            lines = 1,
        )
        if (e.desc.isNotBlank()) {
            Gap(6)
            Label(e.desc, 14, color = ink.copy(.84f), lines = 3)
        }
        Gap(13)
        if (progress > 0 && e.duration > 0) {
            LinearProgressIndicator(
                progress = { progress.toFloat() / e.duration },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = fg,
                trackColor = fg.copy(.18f),
            )
            Gap(10)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(
                if (playing) "Pause" else if (progress > 0) "Resume" else "Play",
                if (playing) I.Pause else I.PlayArrow,
                fg,
                Color.White,
                Modifier.weight(1f).height(49.dp),
                joined(-1),
            ) {
                app.toggle(e)
            }
            Round(
                if (queued) A.PlaylistAddCheck else A.PlaylistAdd,
                if (queued) "Remove from queue" else "Add to queue",
                fg.copy(.14f),
                ink,
                49,
                joined(if (e == intro) 1 else 0),
            ) {
                app.enqueue(e)
            }
            if (e != intro) DownloadButton(e, fg.copy(.14f), ink, joined(1))
        }
    }
}

@Composable
fun DownloadButton(e: Episode, bg: Color = lavender, fg: Color = ink, shape: Shape = pill) {
    val app = wave.current
    val saved = app.saved.any { it.id == e.id }
    var confirm by remember { mutableStateOf(false) }
    val value = app.downloads[e.id]
    if (value != null)
        Box(
            Modifier.size(49.dp).clip(shape).background(bg).clickable { app.download(e) },
            contentAlignment = Alignment.Center,
        ) {
            if (value == 0)
                CircularProgressIndicator(Modifier.size(34.dp), color = fg, strokeWidth = 2.dp)
            else
                CircularProgressIndicator(
                    progress = { value / 100f },
                    modifier = Modifier.size(34.dp),
                    color = fg,
                    strokeWidth = 2.dp,
                )
            Icon(I.Close, "Cancel download", Modifier.size(17.dp), tint = fg)
        }
    else
        Round(
            if (saved) I.DownloadDone else I.Download,
            if (saved) "Remove download" else "Download",
            bg,
            fg,
            49,
            shape,
        ) {
            if (saved) confirm = true else app.download(e)
        }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Label("Remove download?", 21, true) },
            text = { Label(e.title) },
            confirmButton = {
                TextButton({
                    app.remove(e)
                    confirm = false
                }) {
                    Text("Remove")
                }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        )
}

@Composable
fun ShowRow(s: Show) {
    val route = nav.current
    val app = wave.current
    val following = app.followed.any { it.feed == s.feed }
    Row(
        Modifier.fillMaxWidth()
            .clickable { route.open(s) }
            .padding(horizontal = 19.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(s.art, Modifier.size(69.dp))
        Column(Modifier.weight(1f)) {
            Label(s.title, 17, true, lines = 2)
            Gap(3)
            Label(s.author, 13, color = muted, lines = 1)
        }
        Round(
            if (following) I.Check else I.Add,
            if (following) "Unfollow" else "Follow",
            if (following) purple else lavender,
            if (following) Color.White else ink,
        ) {
            app.follow(s)
        }
    }
}

@Composable
fun PageTitle(title: String) {
    Label(title, 34, true, mod = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 14.dp))
}

@Composable
fun Home() {
    val route = nav.current
    val app = wave.current
    val selection = app.followed.toList().ifEmpty { listOf(2, 0, 3, 1).map { app.catalog[it] } }
    LaunchedEffect(selection) { selection.take(15).forEach { app.refresh(it) } }
    val e = app.current ?: intro
    val playing = app.playing
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 116.dp),
    ) {
        item {
            Row(
                Modifier.padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Logo(Modifier.size(43.dp))
                Label("Wavecast", 29, true, mod = Modifier.weight(1f))
                Round(I.History, "Listening history", Color(0xffefebf6)) {
                    route.go(2)
                    route.library = "History"
                }
            }
        }
        item {
            Box(
                Modifier.padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    .height(224.dp)
                    .clip(rnd(33))
                    .background(Color(0xff302443))
                    .clickable { route.info(e) }
            ) {
                if (e == intro)
                    Box(Modifier.fillMaxHeight().aspectRatio(1f).align(Alignment.CenterEnd)) {
                        Sunset(Modifier.fillMaxSize())
                    }
                else Cover(e.art, Modifier.align(Alignment.CenterEnd).size(224.dp), 0)
                Box(
                    Modifier.matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to Color(0xff241835),
                                .422f to Color(0xff291a43),
                                .72f to Color(0x30291944),
                                1f to Color.Transparent,
                            )
                        )
                )
                Column(
                    Modifier.fillMaxHeight()
                        .fillMaxWidth(.68f)
                        .padding(start = 20.dp, top = 19.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            if (playing) I.GraphicEq else I.Headphones,
                            null,
                            Modifier.size(17.dp),
                            tint = Color(0xffffcfad),
                        )
                        Label(
                            if (playing) "NOW PLAYING"
                            else if (app.current == null) "FEATURED"
                            else if (app.position > 0) "CONTINUE LISTENING" else "LISTEN AGAIN",
                            11,
                            true,
                            Color(0xffffcfad),
                        )
                    }
                    Column {
                        Label(
                            e.title,
                            if (e.title.length > 44) 21 else 24,
                            true,
                            Color.White,
                            lines = 3,
                        )
                        Gap(6)
                        Label(
                            listOf(e.show.title, length(e.duration))
                                .filter { it.isNotBlank() }
                                .joinToString("  ·  "),
                            13,
                            color = Color(0xffe3d8f4),
                            lines = 1,
                        )
                    }
                    Chip(
                        if (playing) "Open player"
                        else if (app.position > 0) "Resume" else "Play now",
                        if (playing) I.GraphicEq else I.PlayArrow,
                        Color(0xffe4d7ff),
                    ) {
                        if (!playing) app.toggle(e)
                        route.full = true
                    }
                }
            }
        }
        item {
            Heading(if (app.followed.isEmpty()) "Popular shows" else "Your shows & picks") {
                route.go(if (app.followed.isEmpty()) 3 else 2)
                route.library = "Shows"
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items((app.followed.toList() + app.catalog).distinctBy { it.feed }) { s ->
                    Column(Modifier.width(110.dp).clickable { route.open(s) }) {
                        Cover(s.art, Modifier.size(110.dp), 21)
                        Gap(7)
                        Label(s.title, 13, true, lines = 1)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 20.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("Latest episodes", 23, true, mod = Modifier.weight(1f))
                Round(I.Refresh, "Refresh episodes", Color(0xffeeebf5), size = 34, iconSize = 19) {
                    selection.take(15).forEach { app.refresh(it, true) }
                    app.say("Refreshing feeds")
                }
            }
        }
        val recent =
            (0..2).flatMap { index ->
                selection.mapNotNull { app.feeds[it.feed]?.getOrNull(index) }
            }
        if (recent.isEmpty())
            item {
                if (selection.any { app.busy[it.feed] == true })
                    Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                else
                    Empty(
                        I.CloudOff,
                        "Feeds unavailable",
                        "Tap the arrow to refresh or open Downloads in your library.",
                    )
            }
        itemsIndexed(recent) { i, item -> EpisodeCard(item, (i + 2) % 6) }
    }
}

@Composable
fun ShowPage(s: Show) {
    val app = wave.current
    val route = nav.current
    val eps = app.feeds[s.feed].orEmpty()
    val show = eps.firstOrNull()?.show ?: s
    val following = app.followed.any { it.feed == s.feed }
    var color by remember(s) { mutableStateOf(Color(0xff312252)) }
    var filter by remember(s) { mutableStateOf("All episodes") }
    LaunchedEffect(s) { app.refresh(s) }
    val filtered =
        eps.filter { e ->
            when (filter) {
                "Liked" -> app.likes.any { it.id == e.id }
                "Started" -> app.resume(e) > 0
                "Offline" -> app.saved.any { it.id == e.id } || e == intro
                else -> true
            }
        }
    Box(Modifier.fillMaxSize().background(color)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 60.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        Cover(show.art, Modifier.fillMaxSize(), 0) { color = it }
                        Box(
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(.28f),
                                        .27f to Color.Transparent,
                                        .69f to Color.Transparent,
                                        1f to color,
                                    )
                                )
                        )
                    }
                    Label(
                        show.title.ifBlank { "Podcast" },
                        28,
                        true,
                        Color.White,
                        Modifier.padding(horizontal = 21.dp),
                        3,
                        true,
                    )
                    Gap(6)
                    Label(show.author, 14, color = Color.White.copy(.82f), lines = 2, center = true)
                    Gap(17)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Chip(
                            if (following) "Following" else "Follow",
                            if (following) I.Check else I.Add,
                            Color.White,
                            color,
                            Modifier.height(46.dp),
                            joined(-1),
                        ) {
                            app.follow(show)
                        }
                        Round(
                            I.Refresh,
                            "Refresh",
                            Color.White.copy(.21f),
                            Color.White,
                            46,
                            joined(0),
                        ) {
                            app.refresh(s, true)
                        }
                        Round(
                            I.PlayArrow,
                            "Play latest",
                            Color.White.copy(.21f),
                            Color.White,
                            46,
                            joined(1),
                        ) {
                            eps.firstOrNull()?.let {
                                app.play(it)
                                route.full = true
                            }
                        }
                    }
                    Gap(18)
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    items(listOf("All episodes", "Started", "Liked", "Offline")) { t ->
                        Chip(
                            t,
                            bg = if (filter == t) Color.White else Color.White.copy(.16f),
                            fg = if (filter == t) color else Color.White,
                        ) {
                            filter = t
                        }
                    }
                }
                Gap(12)
                if (app.busy[s.feed] == true) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (app.errors[s.feed] != null)
                    Label(app.errors[s.feed]!!, color = Color.White, mod = Modifier.padding(20.dp))
                else if (filtered.isEmpty())
                    Label(
                        "No episodes here yet",
                        color = Color.White,
                        mod = Modifier.padding(20.dp),
                    )
            }
            itemsIndexed(filtered) { index, e ->
                Row(
                    Modifier.fillMaxWidth().clickable { route.info(e) }.padding(16.dp, 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(e.art, Modifier.size(51.dp), 10)
                    Column(Modifier.weight(1f)) {
                        Label(e.title, 16, true, Color.White, lines = 2)
                        Gap(4)
                        Label(
                            listOf(length(e.duration), e.date)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            12,
                            color = Color.White.copy(.79f),
                            lines = 1,
                        )
                    }
                    Round(
                        if (app.current?.id == e.id && app.playing) I.Pause else I.PlayArrow,
                        "Play or pause",
                        Color.White.copy(.19f),
                        Color.White,
                    ) {
                        app.toggle(e)
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding().padding(14.dp)) {
            Round(A.ArrowBack, "Back", Color.White.copy(.9f)) { route.show = null }
        }
    }
}

@Composable
fun QueuePage() {
    val app = wave.current
    val route = nav.current
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 122.dp),
    ) {
        item { PageTitle("Up next") }
        app.current?.let { now ->
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .clip(rnd(24))
                        .background(ink)
                        .clickable { route.full = true }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(now.art, Modifier.size(60.dp))
                    Column(Modifier.weight(1f)) {
                        Label(if (app.playing) "Playing" else "Paused", 12, true, lavender)
                        Label(now.title, 17, true, Color.White, lines = 2)
                    }
                    Icon(I.GraphicEq, null, tint = lavender)
                }
                Gap(12)
            }
        }
        if (app.queue.isEmpty())
            item {
                Empty(
                    A.QueueMusic,
                    "Your queue is empty",
                    "Use the queue button beside Play to line up episodes.",
                )
            }
        itemsIndexed(app.queue, key = { _, e -> e.id }) { i, e ->
            Row(
                Modifier.padding(horizontal = 19.dp).padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("No. " + (i + 1), 15, true, mod = Modifier.weight(1f))
                if (i > 0)
                    TextButton(
                        onClick = {
                            app.queue.removeAt(i)
                            app.queue.add(i - 1, e)
                            app.save("queue", app.queue)
                        }
                    ) {
                        Text("Move up")
                    }
                TextButton(onClick = { app.enqueue(e) }) { Text("Remove") }
            }
            EpisodeCard(e, i)
        }
    }
}

@Composable
fun LibraryPage() {
    val app = wave.current
    val route = nav.current
    val tab = route.library
    val options = listOf("Shows", "Downloads", "Liked", "Bookmarks", "History", "YouTube")
    val lists = listOf(emptyList(), app.saved, app.likes, app.bookmarked, app.history, emptyList())
    val icons = listOf(I.Podcasts, I.Download, I.Favorite, I.Bookmark, I.History, I.SmartDisplay)
    val idx = options.indexOf(tab).coerceAtLeast(0)
    val rows = lists[idx]
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 121.dp),
    ) {
        item {
            PageTitle("Library")
            for (j in 0..1) Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (i in j * 3..j * 3 + 2) Column(
                    Modifier.weight(1f)
                        .clip(rnd(22))
                        .background(if (i == idx) ink else tones[i])
                        .clickable { route.library = options[i] }
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        icons[i],
                        null,
                        Modifier.size(25.dp),
                        tint = if (i == idx) Color.White else accents[i],
                    )
                    Gap(7)
                    Label(options[i], 13, true, if (i == idx) Color.White else ink, lines = 1)
                }
            }
            Heading(tab)
        }
        when (tab) {
            "Shows" -> {
                items(app.followed) { ShowRow(it) }
                if (app.followed.isEmpty())
                    item {
                        Empty(
                            I.Podcasts,
                            "Follow your favorites",
                            "Shows you follow appear here and in your home feed.",
                        )
                    }
            }
            "YouTube" -> {
                items(app.links) { url -> LinkRow(url, true) }
                if (app.links.isEmpty())
                    item {
                        Empty(
                            I.SmartDisplay,
                            "Save a YouTube link",
                            "Share a YouTube or YouTube Music link to Wavecast, or paste it into Search.",
                        )
                    }
            }
            else -> {
                if (rows.isEmpty() && idx != 1)
                    item {
                        Empty(
                            icons[idx],
                            "Nothing here yet",
                            "Your " + tab.lowercase() + " will appear here.",
                        )
                    }
                itemsIndexed(rows) { i, e ->
                    EpisodeCard(e, i)
                    if (tab == "Bookmarks")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 17.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(app.stamps(e)) { at ->
                                Chip(clock(at), I.Bookmark) {
                                    app.play(e, at)
                                    route.full = true
                                }
                            }
                        }
                }
                if (idx == 1)
                    item {
                        Heading("Included offline")
                        EpisodeCard(intro, 0)
                    }
            }
        }
    }
}
