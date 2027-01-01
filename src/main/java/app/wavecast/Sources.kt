package app.wavecast

import org.json.JSONArray
import org.json.JSONObject

val podcastDirectories = listOf("Apple", "Podverse", "fyyd")

fun directoryShows(term: String, directory: String): List<Show> {
    val query = encode(term)
    return when (directory) {
        "Podverse" ->
            parsePodverse(fetch("https://api.podverse.fm/api/v1/podcast?searchTitle=$query"))
        "fyyd" -> parseFyyd(fetch("https://api.fyyd.de/0.2/search/podcast?count=36&title=$query"))
        else -> searchShows(term)
    }
}

private fun JSONArray.shows(map: (JSONObject) -> Show?): List<Show> =
    (0 until length())
        .mapNotNull { optJSONObject(it)?.let(map) }
        .filter { it.feed.startsWith("https://") && it.title.isNotBlank() }
        .distinctBy { it.feed }
        .take(36)

private fun JSONObject.label(key: String) =
    optString(key).trim().takeUnless { it == "null" }.orEmpty()

fun parsePodverse(body: String): List<Show> =
    JSONArray(body).getJSONArray(0).shows { row ->
        if (row.optBoolean("credentialsRequired")) return@shows null
        val urls = row.optJSONArray("feedUrls") ?: return@shows null
        val feed =
            (0 until urls.length())
                .mapNotNull { urls.optJSONObject(it)?.label("url") }
                .firstOrNull { it.startsWith("https://") } ?: return@shows null
        Show(
            row.label("title"),
            row.label("author").ifBlank { "Podverse" },
            feed,
            row.label("shrunkImageUrl").ifBlank { row.label("imageUrl").replace("&amp;", "&") },
        )
    }

fun parseFyyd(body: String): List<Show> {
    val response = JSONObject(body)
    check(response.optInt("status") == 1)
    return response.getJSONArray("data").shows { row ->
        Show(
            row.label("title"),
            row.label("author").ifBlank { "fyyd" },
            row.label("xmlURL"),
            row.label("smallImageURL").ifBlank { row.label("imgURL") },
        )
    }
}
