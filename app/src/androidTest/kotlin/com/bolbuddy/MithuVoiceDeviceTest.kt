package com.bolbuddy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.speech.KokoroTtsEngine
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.system.measureTimeMillis

/** The tests of the voice itself run only on a device that has the voice pack and is fast enough for it. */
@RunWith(AndroidJUnit4::class)
class MithuVoiceDeviceTest {

    private class FakePhoneVoice(var available: TtsVoiceAvailability = TtsVoiceAvailability.READY) : TtsEngine {
        val said = mutableListOf<String>()
        override suspend fun checkAvailability(languageTag: String) = available
        override suspend fun speak(text: String, languageTag: String) { said += text }
        override fun stop() = Unit
        override fun release() = Unit
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val phoneVoice = FakePhoneVoice()
    private val engine = KokoroTtsEngine(context, phoneVoice)

    @After
    fun tearDown() = engine.release()

    @Test
    fun withoutTheVoicePackThePhoneSpeaks() = runBlocking {
        engine.prepare(LINE, "hi")
        engine.speak(LINE, "hi")
        assertEquals(listOf(LINE), phoneVoice.said)
    }

    @Test
    fun aDamagedVoicePackLeavesThePhoneSpeaking() = runBlocking {
        val folder = File(context.cacheDir, "damaged_voice").apply { mkdirs() }
        File(folder, KokoroTtsEngine.TOKENS_FILE).writeText("a 1")
        engine.use(folder.path)
        phoneVoice.available = TtsVoiceAvailability.MISSING_VOICE_DATA
        assertEquals(TtsVoiceAvailability.MISSING_VOICE_DATA, engine.checkAvailability("hi")) // waits for the loading
        engine.speak(LINE, "hi")
        assertEquals(listOf(LINE), phoneVoice.said)
        folder.deleteRecursively()
        Unit
    }

    @Test
    fun mithuSpeaksToTheEndAndStopsWhenAsked() = runBlocking(Dispatchers.Default) {
        val pack = File(context.filesDir, "models/tts-kokoro-v1")
        assumeTrue(pack.isDirectory)
        phoneVoice.available = TtsVoiceAvailability.UNAVAILABLE
        engine.use(pack.path)
        assumeTrue(engine.checkAvailability("hi") == TtsVoiceAvailability.READY)

        engine.prepare(LINE, "hi")
        val whole = measureTimeMillis { withTimeout(LIMIT_MS) { engine.speak(LINE, "hi") } }
        assertTrue("took $whole ms", whole in 2_000..8_000)

        val stopped = async { measureTimeMillis { engine.speak(LINE, "hi") } }
        delay(700)
        engine.stop()
        assertTrue(withTimeout(LIMIT_MS) { stopped.await() } < 1_300)

        // A new line ends the one before it, and the last one is still said in full.
        val first = async { measureTimeMillis { engine.speak(LINE, "hi") } }
        delay(700)
        val second = measureTimeMillis { engine.speak(LINE, "hi") }
        assertTrue(first.await() < 1_300)
        assertTrue("took $second ms", second > 2_000)
        assertTrue(phoneVoice.said.isEmpty())
    }

    private companion object {
        const val LINE = "किताब खोलने के लिए उस पर टैप करो।"
        const val LIMIT_MS = 15_000L
    }
}
