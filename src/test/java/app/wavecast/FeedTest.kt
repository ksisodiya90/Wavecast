package app.wavecast

import org.junit.Assert.*
import org.junit.Test

class FeedTest {
    @Test
    fun timestamps() {
        assertEquals(4215000L, timeMs("01:10:15"))
        assertEquals(60500L, timeMs("01:00,500"))
        assertEquals(2500L, timeMs("2.5"))
    }

    @Test
    fun chapters() {
        assertEquals(
            listOf(Cue(2500, "Start")),
            chapterJson("""{"chapters":[{"startTime":2.5,"title":"Start"}]}"""),
        )
        assertEquals(
            listOf(Cue(0, "Welcome"), Cue(124000, "The story")),
            noteChapters("00:00 Welcome\n(02:04) The story"),
        )
    }

    @Test
    fun chapterVariants() {
        assertEquals(
            listOf(Cue(12000, "Start"), Cue(62200, "A test"), Cue(123000, "More")),
            noteChapters("• [00:12] – Start\n01:02.200 A test\nMore (02:03)"),
        )
        assertEquals(
            listOf(Cue(31500, "Part one")),
            chapterJson(
                """{"chapters":[{"title":"Part one","startTime":"00:31.5"},{"startTime":44,"toc":false}]}"""
            ),
        )
        assertEquals(6, timeJumps(360000L).size)
        assertTrue(timeJumps(0).isEmpty())
    }

    @Test
    fun transcripts() {
        assertEquals(
            listOf(Cue(1000, "First")),
            parseTranscript("""{"segments":[{"startTime":1,"body":"First"}]}""", "application/json"),
        )
        assertEquals(listOf(Cue(-1, "Hello")), parseTranscript("Hello", "text/plain"))
    }

    @Test
    fun persistence() {
        val p = gson.fromJson(gson.toJson(intro), Episode::class.java)
        assertEquals(intro.id, p.id)
        assertEquals(intro, p)
    }
}

class VideoTest {
    @Test
    fun watchLinks() {
        assertEquals(
            "https://music.youtube.com/watch?v=abcdefghijk",
            watchPage("https://music.youtube.com/watch?v=abcdefghijk&si=ref"),
        )
        assertEquals(
            "https://m.youtube.com/watch?v=abcdefghijk&t=16",
            watchPage("https://youtu.be/abcdefghijk?t=16s"),
        )
        assertEquals(
            "https://m.youtube.com/playlist?list=PL123",
            watchPage("https://www.youtube.com/playlist?list=PL123"),
        )
    }

    @Test
    fun shareLinks() {
        val embed = "https://www.youtube.com/embed/abcdefghijk?playsinline=1&fs=0"
        assertEquals(embed, videoTarget("https://music.youtube.com/watch?v=abcdefghijk&si=ref"))
        assertEquals(embed + "&start=90", videoTarget("https://youtu.be/abcdefghijk?t=90s"))
        assertEquals(embed, videoTarget("https://www.youtube.com/live/abcdefghijk"))
        assertEquals(
            embed + "&list=PL123",
            videoTarget("https://youtube.com/watch?v=abcdefghijk&list=PL123"),
        )
        assertEquals(
            "https://www.youtube.com/embed/videoseries?playsinline=1&fs=0&list=PL123",
            videoTarget("https://music.youtube.com/playlist?list=PL123"),
        )
    }

    @Test
    fun rejectedLinks() {
        for (url in
            listOf(
                "https://youtube.com.example.org/watch?v=abcdefghijk",
                "http://youtube.com",
                "https://youtube.com@invalid.test",
                "javascript:alert(1)",
                "https://www.youtube.com:8080/",
            )) assertNull(videoTarget(url))
    }
}

class DirectoryTest {
    @Test
    fun sources() {
        assertEquals(
            "https://example.org/feed",
            parsePodverse(
                    """[[{"title":"Show","feedUrls":[{"url":"https://example.org/feed"}]}],1]"""
                )
                .single()
                .feed,
        )
        assertEquals(
            "Show",
            parseFyyd(
                    """{"status":1,"data":[{"title":"Show","xmlURL":"https://example.org/feed"}]}"""
                )
                .single()
                .title,
        )
        assertTrue(
            parseFyyd(
                    """{"status":1,"data":[{"title":"Show","xmlURL":"http://example.org/feed"}]}"""
                )
                .isEmpty()
        )
    }

    @Test
    fun edition() {
        val row =
            """{"episodeGuid":"guid","episodeUrl":"https://example.org/file.mp3","feedUrl":"https://example.org/feed","episodeContentType":"audio","trackName":"Show"}"""
        val e = audioResults("""{"results":[$row,$row,{"episodeContentType":"video"}]}""").single()
        assertEquals("guid", e.guid)
        assertEquals("abcdefghijk", videoId("https://music.youtube.com/watch?v=abcdefghijk"))
    }
}

class HandoffTest {
    @Test
    fun streamInputs() {
        assertTrue(validAudioIntent("https://example.org/file?session=1", "audio/webm"))
        assertFalse(validAudioIntent("file:///data/secret", "audio/*"))
        assertFalse(validAudioIntent("https://example.org/watch", "text/html"))
        assertFalse(validAudioIntent("https://user@example.org/watch", "audio/mp4"))
    }
}
