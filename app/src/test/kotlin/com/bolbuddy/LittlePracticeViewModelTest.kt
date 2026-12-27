package com.bolbuddy

import com.bolbuddy.core.data.LittleStore
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.domain.LittleWord
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.little.LittlePracticeViewModel
import com.bolbuddy.voice.VoicePackState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LittlePracticeViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private val ear = Ear()
    private val voice = Voice()
    private val store = Store()
    private val packs = MutableStateFlow(VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en"))))

    private val things = LittleTopic(
        "things", "Things", "चीज़ें",
        listOf(LittleWord("Mango", "आम", "a"), LittleWord("Moon", "चाँद", "b"), LittleWord("Fish", "मछली", "c"), LittleWord("Apple", "सेब", "d")),
    )

    private fun TestScope.page(kind: LittleKind = LittleKind.WORDS, language: String = "en", isMicAllowed: Boolean = true) =
        LittlePracticeViewModel(kind, 1L, language, ear, voice, store, packs, topic = things).also {
            it.setMicAllowed(isMicAllowed)
            runCurrent()
        }

    private fun TestScope.child(words: String) {
        ear.events.tryEmit(AsrEvent.FinalText(words))
        runCurrent()
    }

    @Test
    fun `Mithu says the word, listens, praises, and a round of three is saved once`() = runTest {
        val vm = page()
        assertEquals("Mango.", voice.spoken.single())
        assertTrue(vm.uiState.value.isListening)

        child("mango")
        assertTrue(vm.uiState.value.isHeard)
        assertEquals("Well done! Very good!", voice.spoken.last())
        assertFalse(vm.uiState.value.isListening)
        for (word in listOf("moon", "fish")) {
            vm.next()
            runCurrent()
            child(word)
        }
        assertEquals(3, vm.uiState.value.stars)
        assertEquals(listOf("WORDS en things 3"), store.saved)

        vm.next()
        runCurrent()
        assertTrue(vm.uiState.value.isRoundDone)
        assertNull(vm.uiState.value.card)
        assertEquals("saved only once", 1, store.saved.size)
        vm.nextRound()
        runCurrent()
        assertEquals("Apple", vm.uiState.value.card?.shown)
        assertEquals(0, vm.uiState.value.stars)
    }

    @Test
    fun `what was not understood is said again, never called wrong, and the arrow comes`() = runTest {
        val vm = page()
        child("")
        assertEquals(2, voice.spoken.size)
        assertFalse(vm.uiState.value.canGoOn)
        child("tractor")
        assertEquals(3, voice.spoken.size)
        assertTrue(vm.uiState.value.canGoOn)
        child("tractor")
        assertEquals("he stops asking by himself", 3, voice.spoken.size)
        assertFalse(vm.uiState.value.isListening)

        // The microphone can still be tapped, and a late right answer counts.
        vm.onMicTapped()
        runCurrent()
        child("mango")
        assertTrue(vm.uiState.value.isHeard)
        assertEquals(1, vm.uiState.value.stars)
    }

    @Test
    fun `a silent child is left in peace, and a round without a word is not saved but goes on`() = runTest {
        val vm = page()
        advanceTimeBy(LittlePracticeViewModel.NOTHING_HEARD_MS + 1)
        runCurrent()
        assertFalse(vm.uiState.value.isListening)
        assertEquals(1, voice.spoken.size)
        assertTrue(vm.uiState.value.canGoOn)

        repeat(3) {
            vm.next()
            runCurrent()
        }
        assertTrue(vm.uiState.value.isRoundDone)
        assertTrue(store.saved.isEmpty())
        vm.nextRound()
        runCurrent()
        assertEquals("Apple", vm.uiState.value.card?.shown)
    }

    @Test
    fun `the other language keeps the picture and the star, and Hindi waits for its download`() = runTest {
        val vm = page()
        child("mango")
        vm.changeLanguage("hi")
        runCurrent()
        assertEquals("आम", vm.uiState.value.card?.shown)
        assertEquals("आम.", voice.spoken.last())
        assertTrue(vm.uiState.value.needsPack)
        assertFalse(vm.uiState.value.isListening)

        packs.value = packs.value.copy(hindiStatus = ModelPackStatus.Ready(File("hi")))
        runCurrent()
        assertFalse(vm.uiState.value.needsPack)
        assertEquals("hi", ear.config?.languageCode)
        child("आम")
        assertEquals("one star for one picture", 1, vm.uiState.value.stars)
    }

    @Test
    fun `a refused microphone or a missing voice does not stop the pictures`() = runTest {
        voice.availability = TtsVoiceAvailability.MISSING_VOICE_DATA
        val vm = page(isMicAllowed = false)
        assertTrue(vm.uiState.value.hasNoVoice)
        assertFalse(vm.uiState.value.isListening)
        vm.next()
        runCurrent()
        assertEquals("Moon", vm.uiState.value.card?.shown)
        vm.setMicAllowed(true)
        runCurrent()
        assertTrue(vm.uiState.value.isListening)
        ear.events.tryEmit(AsrEvent.Error("broken"))
        runCurrent()
        assertTrue(vm.uiState.value.hasMicProblem && vm.uiState.value.canGoOn)
    }

    @Test
    fun `nothing is said or heard while the page is hidden, and it begins again after`() = runTest {
        val vm = page()
        vm.pauseAudio()
        runCurrent()
        assertFalse(vm.uiState.value.isListening)
        child("mango")
        assertFalse(vm.uiState.value.isHeard)
        vm.resume()
        runCurrent()
        assertEquals(2, voice.spoken.size)
        assertTrue(vm.uiState.value.isListening)
    }

    @Test
    fun `the next visit goes on after the finished rounds`() = runTest {
        store.finished = 1
        assertEquals("4", page(LittleKind.NUMBERS).uiState.value.card?.shown)
    }

    private class Ear : AsrEngine {
        var config: AsrConfig? = null
        override val events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 16)
        override suspend fun startListening(config: AsrConfig) {
            this.config = config
            events.emit(AsrEvent.Ready)
        }
        override suspend fun stopListening() = events.emit(AsrEvent.Stopped)
        override fun release() = Unit
    }

    private class Voice : TtsEngine {
        val spoken = mutableListOf<String>()
        var availability = TtsVoiceAvailability.READY
        override suspend fun checkAvailability(languageTag: String) = availability
        override suspend fun speak(text: String, languageTag: String) {
            spoken += text
        }
        override fun stop() = Unit
        override fun release() = Unit
    }

    private class Store : LittleStore {
        var finished = 0
        val saved = mutableListOf<String>()
        override suspend fun countLittleRounds(profileId: Long, kind: LittleKind, languageTag: String, topicId: String?) = finished
        override suspend fun saveLittleRound(profileId: Long, kind: LittleKind, languageTag: String, heardCount: Int, topicId: String?): Long {
            saved += "$kind $languageTag $topicId $heardCount"
            return 1L
        }
    }
}
