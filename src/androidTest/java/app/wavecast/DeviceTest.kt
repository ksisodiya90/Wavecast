package app.wavecast

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Wave

    @Test
    fun transcribeBundledSpeech() {
        val cues = runBlocking { app.recognize(intro) {} }
        assertTrue(cues.size >= 2)
        assertTrue(cues.any { it.text.contains("voice") || it.text.contains("ears") })
        assertTrue(cues.last().at > 10000)
    }

    @Test
    fun persistence() {
        app.save("test", listOf(intro))
        val result = app.load<Episode>("test").first()
        assertEquals(intro.id, result.id)
        assertEquals(intro.title, result.title)
        app.prefs.edit().remove("test").apply()
    }

    @Test
    fun parseVtt() {
        val sample =
            "WEBVTT\n\n00:01.220 --> 00:03.500\nFirst line\n\n00:05.500 --> 00:08.000\nSecond line\n"
        assertEquals(
            listOf(Cue(1220, "First line"), Cue(5500, "Second line")),
            parseTranscript(sample, "text/vtt"),
        )
    }
}
