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

fun Nav.youtubeSearch(term: String, music: Boolean) {
    sheet = ""
    web =
        (if (music) "https://music.youtube.com/search?q="
        else "https://m.youtube.com/results?search_query=") + encode(term.ifBlank { "podcasts" })
}

@Composable
fun LinkRow(url: String, inLibrary: Boolean) {
    val app = wave.current
    val route = nav.current
    val isSaved = url in app.links
    Row(
        Modifier.fillMaxWidth()
            .clickable { route.web = url }
            .padding(horizontal = 19.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(I.SmartDisplay, null, tint = accents[2])
        Column(Modifier.weight(1f)) {
            Label(if (url.contains("music.youtube")) "YouTube Music" else "YouTube", 16, true)
            Label(
                if (inLibrary) app.prefs.getString("videoTitle:" + url, url) ?: url else url,
                13,
                color = muted,
                lines = 2,
            )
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
    var source by remember { mutableStateOf(app.prefs.getString("directory", null) ?: "Apple") }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    fun resetResults() {
        searchJob?.cancel()
        searching = false
        route.hits = null
        error = false
    }
    fun lookup(term: String) {
        resetResults()
        keyboard?.hide()
        if (term.isBlank()) return
        val directory = source
        searchJob = scope.launch {
            searching = true
            try {
                val result = withContext(Dispatchers.IO) { directoryShows(term, directory) }
                if (route.query.trim() == term && source == directory) route.hits = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isActive) error = true
            } finally {
                if (isActive) searching = false
            }
        }
    }
    fun submit() {
        keyboard?.hide()
        if (q.isEmpty()) return
        when {
            youtube(q) -> route.web = q
            q.startsWith("https://") -> route.open(Show(feed = q))
            else -> lookup(q)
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
                    resetResults()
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
                            resetResults()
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
                    Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    podcastDirectories.forEach { directory ->
                        val active = source == directory
                        Chip(
                            directory,
                            icon = if (active) I.Check else null,
                            bg = if (active) purple else surfaceTile,
                            fg = if (active) Color.White else ink,
                        ) {
                            source = directory
                            app.prefs.edit().putString("directory", directory).apply()
                            lookup(q)
                        }
                    }
                }
                Gap(10)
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
                        route.youtubeSearch(q, false)
                    }
                    Chip(
                        "YouTube Music",
                        I.Album,
                        tones[5],
                        ink,
                        Modifier.weight(1.15f),
                        joined(1),
                    ) {
                        route.youtubeSearch(q, true)
                    }
                }
                Label(
                    "Browse here or paste a YouTube episode or playlist link.",
                    12,
                    color = muted,
                    mod = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error)
                Label(
                    "$source is unavailable. Try another directory or add an HTTPS feed.",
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
                            Chip(genre, bg = surfaceTile) {
                                route.query = genre
                                lookup(genre)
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
