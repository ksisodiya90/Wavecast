@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.wavecast

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.*

fun youtube(link: String): Boolean {
    val uri = Uri.parse(link)
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" &&
        (host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be")
}

fun Wave.launchUrl(url: String) {
    if (!url.startsWith("https://")) return
    runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        .onFailure { say("Install a browser or YouTube to open this link.") }
}

fun Wave.youtubeSearch(term: String, music: Boolean) {
    launchUrl(
        (if (music) "https://music.youtube.com/search?q="
        else "https://www.youtube.com/results?search_query=") + encode(term.ifBlank { "podcasts" })
    )
}

@Composable
fun LinkRow(url: String, inLibrary: Boolean) {
    val app = wave.current
    val isSaved = url in app.links
    Row(
        Modifier.fillMaxWidth()
            .clickable { app.launchUrl(url) }
            .padding(horizontal = 19.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(I.SmartDisplay, null, tint = Color(0xffba1727))
        Column(Modifier.weight(1f)) {
            Label(if (url.contains("music.youtube")) "YouTube Music" else "YouTube", 16, true)
            Label(url, 13, color = muted, lines = 2)
        }
        Chip(if (isSaved) "Remove" else "Save") {
            if (isSaved) app.links.remove(url) else app.links.add(0, url)
            app.save("links", app.links)
            if (!isSaved) app.say("Saved in Library")
        }
    }
}

@Composable
fun SearchPage() {
    val app = wave.current
    val route = nav.current
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val q = route.query.trim()
    val keyboard = LocalSoftwareKeyboardController.current
    fun submit() {
        keyboard?.hide()
        if (q.isEmpty()) return
        when {
            youtube(q) -> app.launchUrl(q)
            q.startsWith("https://") -> route.open(Show(feed = q))
            else ->
                scope.launch {
                    searching = true
                    error = false
                    try {
                        val result = withContext(Dispatchers.IO) { searchShows(q) }
                        if (route.query.trim() == q) route.hits = result
                    } catch (_: Exception) {
                        error = true
                    } finally {
                        searching = false
                    }
                }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 115.dp),
    ) {
        item {
            PageTitle("Search")
            OutlinedTextField(
                route.query,
                {
                    route.query = it
                    route.hits = null
                    error = false
                },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Podcast, RSS or YouTube link", fontSize = 14.sp) },
                singleLine = true,
                shape = pill,
                trailingIcon = {
                    Round(A.ArrowForward, "Search now", purple, Color.White) { submit() }
                },
                leadingIcon = {
                    if (q.isBlank()) Icon(I.Search, null)
                    else
                        IconButton({
                            route.query = ""
                            route.hits = null
                            error = false
                        }) {
                            Icon(I.Close, "Clear")
                        }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )
            Gap(12)
            if (youtube(q)) LinkRow(q, false)
            else if (q.startsWith("https://")) {
                Chip("Open RSS feed", I.RssFeed, mod = Modifier.padding(horizontal = 18.dp)) {
                    submit()
                }
            } else {
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Chip(
                        "YouTube",
                        I.SmartDisplay,
                        tones[2],
                        ink,
                        Modifier.weight(.85f),
                        joined(-1),
                    ) {
                        app.youtubeSearch(q, false)
                    }
                    Chip(
                        "YouTube Music",
                        I.Album,
                        tones[5],
                        ink,
                        Modifier.weight(1.15f),
                        joined(1),
                    ) {
                        app.youtubeSearch(q, true)
                    }
                }
                Label(
                    "Searches open in the YouTube apps or your browser.",
                    12,
                    color = muted,
                    mod = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error)
                Label(
                    "Search unavailable. Try again or add an HTTPS feed.",
                    color = muted,
                    mod = Modifier.padding(18.dp),
                )
        }
        if (!q.startsWith("https://")) {
            if (route.hits == null)
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        items(
                            listOf(
                                "Science",
                                "Comedy",
                                "Hindi",
                                "Technology",
                                "History",
                                "Business",
                                "Health",
                                "News",
                            )
                        ) { genre ->
                            Chip(genre, bg = Color(0xffeeeaf7)) {
                                route.query = genre
                                error = false
                                keyboard?.hide()
                                scope.launch {
                                    searching = true
                                    try {
                                        val result =
                                            withContext(Dispatchers.IO) { searchShows(genre) }
                                        if (route.query == genre) route.hits = result
                                    } catch (_: Exception) {
                                        error = true
                                    } finally {
                                        searching = false
                                    }
                                }
                            }
                        }
                    }
                }
            val matches =
                (app.followed + app.catalog + original)
                    .distinctBy { it.feed }
                    .filter { it.title.contains(q, true) || it.author.contains(q, true) }
            item { Heading(if (route.hits == null) "Explore shows" else "Results") }
            val results = route.hits ?: matches
            if (results.isEmpty() && !searching)
                item {
                    Label(
                        if (route.hits == null) "Tap the arrow to search the podcast directory."
                        else "No matching podcasts.",
                        color = muted,
                        mod = Modifier.padding(20.dp),
                    )
                }
            items(results) { s -> ShowRow(s) }
        }
    }
}
