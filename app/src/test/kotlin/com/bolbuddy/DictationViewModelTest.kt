package com.bolbuddy

import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.study.DictationViewModel
import com.bolbuddy.ui.study.LessonTime
import com.bolbuddy.voice.VoicePackState
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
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
class DictationViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private val ear = Ear()
    private val voice = Voice()
    private val store = Store()

    private fun TestScope.dictation(vararg words: String, language: String = "en", lessonTime: LessonTime? = null): DictationViewModel {
        store.words = words.mapIndexed { i, word -> StudyQuestionEntity(i + 1L, 5L, "DICTATION", word, "", language, "MANUAL", 1L) }
        val packs = MutableStateFlow(VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en"))))
        return DictationViewModel(5L, 1L, ear, voice, store, packs, lessonTime = lessonTime).also { advanceUntilIdle() }
    }

    @Test
    fun `a word is said, spelled aloud in parts, checked by the child, and saved`() = runTest {
        val vm = dictation("shelter", "cat")
        assertEquals(listOf("shelter. shelter."), voice.spoken)

        vm.onMicTapped()
        runCurrent()
        assertTrue(vm.uiState.value.isListening)
        ear.events.emit(AsrEvent.PartialText("S H"))
        runCurrent()
        assertEquals("sh", vm.uiState.value.spelled)
        ear.events.emit(AsrEvent.FinalText("S H E L"))
        ear.events.emit(AsrEvent.PartialText("T A R"))
        runCurrent()
        assertEquals("sheltar", vm.uiState.value.spelled)
        assertNull(vm.uiState.value.check) // nothing is marked before the child says so
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isListening)

        vm.checkSpelling()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.check!!.isRight)
        assertEquals("shelter: S, H, E, L, T, E, R.", voice.spoken.last())

        vm.nextWord()
        advanceUntilIdle()
        assertEquals("cat. cat.", voice.spoken.last())
        vm.toggleTapping()
        "catt".forEach { vm.typeLetter(it.toString()) }
        vm.rubOut()
        vm.checkSpelling()
        assertTrue(vm.uiState.value.check!!.isRight)
        vm.nextWord()
        advanceUntilIdle()
        val summary = store.saved.single()
        assertEquals(1, summary.correctCount)
        assertEquals("sheltar", summary.missedItems.single().heardText)

        vm.retryMissed()
        advanceUntilIdle()
        assertEquals(listOf("shelter"), vm.uiState.value.quiz!!.items.map { it.expectedAnswer })
    }

    @Test
    fun `silence is not a wrong answer, and an empty paper is not checked`() = runTest {
        val vm = dictation("cat")
        vm.onMicTapped()
        runCurrent()
        advanceTimeBy(12_500L)
        runCurrent()
        assertTrue(vm.uiState.value.wasNotHeard)
        assertFalse(vm.uiState.value.isListening)
        ear.events.emit(AsrEvent.FinalText("C A T")) // comes after the microphone was closed
        runCurrent()
        assertEquals("", vm.uiState.value.spelled)

        vm.checkSpelling()
        assertTrue(vm.uiState.value.needsLetters)
        assertNull(vm.uiState.value.check)
        vm.finishSession()
        advanceUntilIdle()
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `Hindi words are tapped, a phone without the voice says so, and a chapter without words is empty`() = runTest {
        val hindi = dictation("नदी", language = "hi")
        assertTrue(hindi.uiState.value.isTapping)
        assertFalse(hindi.uiState.value.canSayLetters)
        listOf("न", "द", "ी").forEach(hindi::typeLetter)
        hindi.checkSpelling()
        assertTrue(hindi.uiState.value.check!!.isRight)

        voice.availability = TtsVoiceAvailability.MISSING_VOICE_DATA
        assertTrue(dictation("cat").uiState.value.hasNoVoice)

        val empty = dictation()
        assertFalse(empty.uiState.value.isLoading)
        assertNull(empty.uiState.value.quiz)
    }

    @Test
    fun `a planned lesson ends after the word being spelled, and practising again has no end`() = runTest {
        var clock = 0L
        val vm = dictation("cat", "dog", "sun", lessonTime = LessonTime(minutes = 5) { clock })
        fun spell(word: String) {
            word.forEach { vm.typeLetter(it.toString()) }
            vm.checkSpelling()
            vm.nextWord()
            advanceUntilIdle()
        }
        clock = 4 * 60_000L
        spell("cat")
        assertEquals("dog", vm.uiState.value.item!!.expectedAnswer)
        clock = 6 * 60_000L // the time is over in the middle of a word
        assertEquals("dog", vm.uiState.value.item!!.expectedAnswer)
        spell("dog")
        assertNull(vm.uiState.value.item)
        assertEquals(2, store.saved.single().correctCount)

        vm.practiseAgain()
        advanceUntilIdle()
        spell("cat")
        assertEquals("dog", vm.uiState.value.item!!.expectedAnswer)
    }

    @Test
    fun `a broken microphone leaves the letters to tap`() = runTest {
        val vm = dictation("cat")
        vm.onMicTapped()
        runCurrent()
        ear.events.emit(AsrEvent.Error("busy"))
        runCurrent()
        assertTrue(vm.uiState.value.hasMicProblem)
        vm.toggleTapping()
        assertFalse(vm.uiState.value.hasMicProblem)
        assertTrue(vm.uiState.value.isTapping)
    }

    private class Ear : AsrEngine {
        override val events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 16)
        override suspend fun startListening(config: AsrConfig) = events.emit(AsrEvent.Ready)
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

    private class Store(
        unused: StudyContentStore = Proxy.newProxyInstance(StudyContentStore::class.java.classLoader, arrayOf(StudyContentStore::class.java)) { _, method, _ ->
            error("${method.name} is not for dictation")
        } as StudyContentStore,
    ) : StudyContentStore by unused {
        var words = emptyList<StudyQuestionEntity>()
        val saved = mutableListOf<StudyQuizSummary>()
        override suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType?) = words
        override suspend fun getWeakestQuestionsFirst(topicId: Long, questionType: StudyQuestionType?) = words
        override suspend fun getChapter(topicId: Long) = Chapter(id = topicId, subjectId = 2L, title = "The Banyan Tree")
        override suspend fun getSubjectsForProfile(profileId: Long) = emptyList<SubjectEntity>()
        override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?, subjectId: Long?): Long {
            saved += summary
            return 1L
        }
    }
}
