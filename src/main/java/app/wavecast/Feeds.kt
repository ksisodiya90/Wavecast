package app.wavecast

import android.text.Html
import android.util.Xml
import com.google.gson.Gson
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser as XML

data class Show(
    val title: String = "",
    val author: String = "",
    val feed: String = "",
    val art: String = "",
)

data class Cue(val at: Long, val text: String)

data class Episode(
    val show: Show,
    val title: String,
    val url: String,
    val desc: String = "",
    val art: String = show.art,
    val date: String = "",
    val duration: Long = 0,
    val chapters: String = "",
    val transcript: String = "",
    val transcriptType: String = "",
    val marks: List<Cue> = emptyList(),
    val link: String = "",
    val guid: String = "",
) {
    @Transient private var computedId: String? = null
    val id
        get() =
            computedId ?: (show.feed + "|" + guid.ifBlank { url }).digest().also { computedId = it }
}

fun String.digest() =
    java.security.MessageDigest.getInstance("SHA-256").digest(toByteArray()).joinToString("") {
        "%02x".format(it)
    }

val gson = Gson()
val http =
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

fun request(url: String) =
    http
        .newCall(Request.Builder().url(url).header("User-Agent", "Wavecast/1.0 Android").build())
        .execute()
        .also {
            if (!it.isSuccessful) {
                it.close()
                error("Server returned " + it.code)
            }
        }

fun fetch(url: String) =
    request(url).use { r ->
        val body = r.body ?: error("Empty response")
        require(body.contentLength() <= 12_000_000)
        body.charStream().use { reader ->
            val buf = CharArray(8192)
            buildString {
                while (true) {
                    val count = reader.read(buf)
                    if (count < 0) break
                    require(length + count <= 12_000_000)
                    append(buf, 0, count)
                }
            }
        }
    }

fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

fun searchShows(term: String): List<Show> {
    val data =
        JSONObject(
                fetch(
                    "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=36&term=" +
                        encode(term)
                )
            )
            .getJSONArray("results")
    return (0 until data.length())
        .map { data.getJSONObject(it) }
        .map {
            Show(
                it.optString("collectionName"),
                it.optString("artistName"),
                it.optString("feedUrl"),
                it.optString("artworkUrl600"),
            )
        }
        .filter { it.feed.startsWith("https://") }
        .distinctBy { it.feed }
}

fun timeMs(value: String): Long {
    val parts = value.trim().replace(',', '.').split(':').map { it.toDoubleOrNull() ?: return 0 }
    return (parts.fold(0.0) { t, d -> t * 60 + d } * 1000).toLong().coerceAtLeast(0)
}

fun clean(text: String) =
    Html.fromHtml(text, Html.FROM_HTML_MODE_COMPACT)
        .toString()
        .trim()
        .replace(Regex("\n{3,}"), "\n\n")

fun String.https() =
    trim()
        .replaceFirst(Regex("^http://"), "https://")
        .takeIf { it.startsWith("https://") }
        .orEmpty()

fun readFeed(source: Show): List<Episode> =
    request(source.feed).use { response ->
        val xml = Xml.newPullParser()
        xml.setFeature(XML.FEATURE_PROCESS_NAMESPACES, false)
        xml.setInput(response.body!!.byteStream(), null)
        var show = source
        val list = mutableListOf<Episode>()
        var item = false
        val fields = mutableMapOf<String, String>()
        val marks = mutableListOf<Cue>()
        var node = ""
        val buf = StringBuilder()
        var steps = 0
        while (xml.eventType != XML.END_DOCUMENT && list.size < 250 && steps++ < 350000) {
            when (xml.eventType) {
                XML.START_TAG -> {
                    node = xml.name.lowercase()
                    buf.setLength(0)
                    fun attr(s: String) = xml.getAttributeValue(null, s).orEmpty()
                    val url = attr("url").https()
                    val resource =
                        attr("url")
                            .ifBlank { attr("href") }
                            .let { ref ->
                                if (ref.isBlank()) ""
                                else
                                    response.request.url.resolve(ref)?.toString()?.https().orEmpty()
                            }
                    when (node) {
                        "item",
                        "entry" -> {
                            item = true
                            fields.clear()
                            marks.clear()
                        }
                        "itunes:image",
                        "media:thumbnail" -> {
                            val img = attr("href").https().ifBlank { url }
                            if (img.isNotBlank())
                                if (item) fields["art"] = img
                                else if (show.art.isBlank()) show = show.copy(art = img)
                        }
                        "enclosure",
                        "media:content" ->
                            if (item && url.isNotBlank() && !attr("type").startsWith("image"))
                                fields.putIfAbsent("audio", url)
                        "link" ->
                            if (item && attr("rel") == "enclosure")
                                fields["audio"] = attr("href").https()
                        "podcast:chapters",
                        "podcast2:chapters" ->
                            if (resource.isNotBlank()) fields["chapters"] = resource
                        "psc:chapter",
                        "podlove:chapter",
                        "chapter" ->
                            if (item && attr("start").isNotBlank())
                                marks += Cue(timeMs(attr("start")), attr("title"))
                        "podcast:transcript" ->
                            if ("transcript" !in fields || attr("type").contains("vtt")) {
                                fields["transcript"] = resource
                                fields["type"] = attr("type")
                            }
                    }
                }
                XML.TEXT -> if (buf.length < 100000) buf.append(xml.text)
                XML.END_TAG -> {
                    val key = xml.name.lowercase()
                    val v = buf.toString().trim()
                    if (node == key && v.isNotBlank()) {
                        if (
                            item &&
                                key in
                                    setOf(
                                        "title",
                                        "description",
                                        "content:encoded",
                                        "summary",
                                        "itunes:summary",
                                        "pubdate",
                                        "published",
                                        "itunes:duration",
                                        "guid",
                                        "id",
                                        "link",
                                    )
                        )
                            fields.putIfAbsent(key, v)
                        if (!item)
                            show =
                                when (key) {
                                    "title" ->
                                        if (show.title.isBlank()) show.copy(title = v) else show
                                    "itunes:author" -> show.copy(author = v)
                                    "url" ->
                                        if (show.art.isBlank()) show.copy(art = v.https()) else show
                                    else -> show
                                }
                    }
                    if (key == "item" || key == "entry") {
                        item = false
                        fun get(vararg keys: String) =
                            keys.firstNotNullOfOrNull { fields[it] }.orEmpty()
                        if (get("audio").isNotBlank()) {
                            val desc =
                                clean(
                                        get(
                                            "description",
                                            "summary",
                                            "itunes:summary",
                                            "content:encoded",
                                        )
                                    )
                                    .take(15000)
                            list +=
                                Episode(
                                    show,
                                    get("title").ifBlank { "Untitled episode" },
                                    get("audio"),
                                    desc,
                                    get("art").ifBlank { show.art },
                                    get("pubdate", "published")
                                        .substringBefore(" 00:")
                                        .replace(Regex("""\s+\d\d:\d\d.*"""), "")
                                        .take(22),
                                    timeMs(get("itunes:duration")),
                                    get("chapters"),
                                    get("transcript"),
                                    get("type"),
                                    marks.toList().ifEmpty {
                                        listOf(
                                                "description",
                                                "content:encoded",
                                                "summary",
                                                "itunes:summary",
                                            )
                                            .mapNotNull { fields[it] }
                                            .distinct()
                                            .map { noteChapters(clean(it)) }
                                            .maxByOrNull { it.size }
                                            .orEmpty()
                                    },
                                    get("link").https(),
                                    get("guid", "id"),
                                )
                        }
                    }
                    node = ""
                }
            }
            xml.next()
        }
        list.distinctBy { it.id }.also { check(it.isNotEmpty()) { "No playable episodes found" } }
    }

private val timestamp = Regex("""(?<![\d:])(?:\d{1,3}:)?\d{1,3}:\d{2}(?:[.,]\d{1,3})?(?![\d:])""")

fun noteChapters(text: String): List<Cue> {
    val result = mutableListOf<Cue>()
    val lines = text.replace('\u00a0', ' ').lines().map { it.trim() }.filter { it.isNotEmpty() }
    for ((i, line) in lines.withIndex()) {
        val stamps = timestamp.findAll(line).toList()
        if (stamps.isEmpty()) continue
        fun tidy(t: String) =
            t.trim()
                .trim(
                    ' ',
                    '•',
                    '-',
                    '–',
                    '—',
                    '|',
                    ':',
                    '[',
                    ']',
                    '(',
                    ')',
                    '*',
                    '·',
                    '#',
                    '▶',
                    '→',
                    '⏱',
                    '️',
                    '.',
                )
        for ((k, match) in stamps.withIndex()) {
            val before = line.take(match.range.first)
            if (before.endsWith("://") || before.contains("http") || before.endsWith("/")) continue
            val after =
                line.substring(
                    match.range.last + 1,
                    stamps.getOrNull(k + 1)?.range?.first ?: line.length,
                )
            val prefix = tidy(before)
            if (k == 0 && prefix.length > 16 && tidy(after).isNotEmpty()) continue
            var title =
                if (after.trim().any { it.isLetterOrDigit() })
                    after.trimStart { it.isWhitespace() || it in "•-–—|:])*·#▶→⏱️." }.trimEnd()
                else tidy(after)
            if (title.isEmpty() && k == 0) title = prefix
            if (title.isEmpty() && i + 1 < lines.size && !timestamp.containsMatchIn(lines[i + 1]))
                title = tidy(lines[i + 1])
            if (title.length in 1..180) result.add(Cue(timeMs(match.value), title))
        }
    }
    return result.distinctBy { it.at }.sortedBy { it.at }
}

fun chapterJson(s: String): List<Cue> {
    val raw = s.trim().removePrefix("\uFEFF")
    val a = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).getJSONArray("chapters")
    return (0 until a.length())
        .mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            if (!o.optBoolean("toc", true)) return@mapNotNull null
            val value = o.optString("startTime", o.optString("start")).trim()
            if (value.toDoubleOrNull() == null && !timestamp.matches(value)) return@mapNotNull null
            Cue(timeMs(value), o.optString("title").ifBlank { "Chapter " + (i + 1) })
        }
        .distinctBy { it.at }
        .sortedBy { it.at }
}

fun timeJumps(duration: Long): List<Cue> {
    if (duration <= 0L) return emptyList()
    val step =
        when {
            duration <= 60000 -> 10000L
            duration <= 180000 -> 30000L
            duration <= 900000 -> 60000L
            duration <= 3600000 -> 300000L
            else -> 600000L
        }
    return (0L until duration step step).take(300).map {
        Cue(it, if (it == 0L) "Beginning" else "Jump to " + clock(it))
    }
}

fun parseTranscript(raw: String, type: String): List<Cue> {
    val s = raw.replace("\r", "").trim()
    if (s.startsWith("{") || s.startsWith("[")) {
        val a = if (s.startsWith("[")) JSONArray(s) else JSONObject(s).getJSONArray("segments")
        return (0 until a.length())
            .map { a.getJSONObject(it) }
            .map {
                Cue(
                    (1000 * it.optDouble("startTime", it.optDouble("start", 0.0))).toLong(),
                    it.optString("body", it.optString("text")),
                )
            }
            .filter { it.text.isNotBlank() }
    }
    if (s.contains("-->"))
        return s.split(Regex("\n\\s*\n"))
            .mapNotNull { block ->
                val lines = block.lines()
                val i = lines.indexOfFirst { it.contains("-->") }
                if (i < 0) null
                else
                    Cue(
                        timeMs(lines[i].substringBefore("-->")),
                        clean(lines.drop(i + 1).joinToString(" ")),
                    )
            }
            .filter { it.text.isNotBlank() }
    val plain = if (type.contains("html")) clean(s) else s
    return plain.lines().filter { it.isNotBlank() }.map { Cue(-1, it) }
}

val original = Show("Sound Check", "Wavecast Originals", "original", "original")
val intro =
    Episode(
        original,
        "Why does my voice sound different?",
        "android.resource://app.wavecast/raw/voice",
        "What does a microphone miss when it picks up your voice? Try a quick listening experiment in this short Wavecast original.",
        date = "Offline exclusive",
        duration = 32000,
        marks =
            listOf(
                Cue(0, "Is that really me?"),
                Cue(5850, "Two paths to your ears"),
                Cue(18600, "The humming experiment"),
            ),
    )
val introText =
    listOf(
        Cue(
            0,
            "Ever heard a recording of yourself and thought, wait, do I really sound like that?",
        ),
        Cue(5850, "When you talk, your voice takes two routes to your ears."),
        Cue(
            11100,
            "One goes through the air. The other goes right through the bones of your head, adding a little bass.",
        ),
        Cue(18600, "Try this. Hum a note, then gently cover your ears with your hands."),
        Cue(24700, "Hear how the low end fills up? That’s the part your microphone misses."),
    )
