package com.bolbuddy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.LittleLessons
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.speech.RecordedWordsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.topics.TopicLibrary
import java.io.File
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The sounds of the KG cards that come with the app. */
@RunWith(AndroidJUnit4::class)
class RecordedWordsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val otherVoice = FakeVoice(TtsVoiceAvailability.MISSING_VOICE_DATA)
    private val starter = context.assets.open("${TopicLibrary.STARTER_FOLDER}/${TopicLibrary.TOPIC_LIST}").bufferedReader().use { LittleTopic.parse(it.readText()) }
    private val engine = RecordedWordsEngine(context, otherVoice)

    @Test
    fun everyCardAndThePraiseHaveASoundAndNoSoundIsLeftOver() {
        for (language in listOf("en", "hi")) {
            val cards = LittleKind.entries.flatMap { LittleLessons.cards(it, language) } +
                starter.flatMap { LittleLessons.cards(LittleKind.WORDS, language, it) }
            val needed = cards.flatMap { it.spoken.split(". ") } + LittleLessons.praise(language)
            val names = needed.map(RecordedWordsEngine::fileName).toSortedSet()
            assertEquals(names, context.assets.list("${RecordedWordsEngine.FOLDER}/$language")!!.toSortedSet())
        }
        val pictures = context.assets.list("${TopicLibrary.STARTER_FOLDER}/pictures")!!.toSortedSet()
        assertEquals(starter.flatMap { it.words }.map { "${it.picture}.webp" }.toSortedSet(), pictures)
    }

    @Test
    fun aDownloadedSoundIsUsedFirst() = runBlocking {
        val folder = File(context.cacheDir, "sounds").apply { resolve("en").mkdirs() }
        context.assets.open("${RecordedWordsEngine.FOLDER}/en/mango.ogg").use { sound -> folder.resolve("en/tractorx.ogg").outputStream().use(sound::copyTo) }
        try {
            withTimeout(LIMIT_MS) { RecordedWordsEngine(context, otherVoice) { folder }.speak("TractorX. Mango.", "en") }
            assertTrue(otherVoice.spoken.isEmpty())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun aLetterAndItsWordAreSaidToTheEndAndStopEndsThem() = runBlocking(Dispatchers.Default) {
        assertEquals(TtsVoiceAvailability.READY, engine.checkAvailability("hi")) // without any voice on the phone
        val whole = measureTimeMillis { withTimeout(LIMIT_MS) { engine.speak("B. Ball.", "en") } }
        assertTrue("took $whole ms", whole > 800)

        val stopped = async { measureTimeMillis { engine.speak("शाबाश! बहुत अच्छे!", "hi") } }
        delay(300)
        engine.stop()
        assertTrue(withTimeout(LIMIT_MS) { stopped.await() } < 1_000)
        assertTrue(otherVoice.spoken.isEmpty())
    }

    @Test
    fun aWordWithoutASoundIsLeftToTheOtherVoice() = runBlocking {
        val speaking = launch { engine.speak("Computer.", "en") }
        withTimeout(LIMIT_MS) { while (otherVoice.spoken.isEmpty()) delay(20) }
        assertEquals(listOf("Computer."), otherVoice.spoken)
        speaking.cancel()
    }

    private companion object {
        const val LIMIT_MS = 15_000L
    }
}
