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
