package com.bolbuddy

import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.study.OralQuizTurnPhase
import com.bolbuddy.ui.study.QuizHint
import com.bolbuddy.ui.study.StudyQuizViewModel
import com.bolbuddy.voice.VoicePackState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StudyPhase3bTests {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `study quiz enforces cooldown, guards flushed final transcripts, speaks blank correction, and retries missed only`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val items = listOf(
            StudyQuizItem(
                id = 1L,
                type = StudyQuestionType.QA,
                promptText = "Why do plants need sunlight?",
                expectedAnswer = "Plants make food using sunlight water",
                languageTag = "en",
            ),
            StudyQuizItem(
                id = 2L,
                type = StudyQuestionType.FILL_BLANK,
                promptText = "Plants make food in their ____.",
                expectedAnswer = "green leaves",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 5L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = items,
            initialSubjectName = "Science",
            initialChapterTitle = "Plants",
            correctFeedbackDelayMs = 100L,
            wrongFeedbackDelayMs = 100L,
            postTtsCooldownMs = 300L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Spoken prompt plays before cooldown & mic start
        assertEquals(listOf("Why do plants need sunlight?"), tts.spokenTexts.map { it.first })
        assertFalse(asr.isListening)
        advanceTimeBy(310L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)

        // Good enough (83%), but the child may still be talking: it closes after a short silence.
        // Stopping the microphone then flushes a last FinalText, which must not count for the next question.
        asr.flushFinalOnStop = "plants make food using sunlight"
        asr.emit(AsrEvent.PartialText("plants make food using sunlight"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        advanceTimeBy(510L)
        runCurrent()
        assertEquals(83, vm.uiState.value.displayedItem?.lastAccuracyPercent)
        assertEquals(listOf("water"), vm.uiState.value.displayedItem?.missedPhrases)
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals(1L, vm.uiState.value.displayedItem?.id)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Advance to Blank item -> cooldown -> listening
        advanceTimeBy(450L)
        runCurrent()
        assertEquals(2L, vm.uiState.value.displayedItem?.id)
        assertTrue(tts.spokenTexts.any { it.first == "Plants make food in their blank." })
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)

        // Partial "leaves" (50% < 100%) on Blank -> AMBER miss, speaks complete sentence correction
        asr.emit(AsrEvent.FinalText("leaves"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals(50, vm.uiState.value.displayedWordAccuracyPercent)
        assertTrue(tts.spokenTexts.any { it.first == "Plants make food in their green leaves." })
        // After a miss the page waits for the child
        advanceUntilIdle()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        vm.nextQuestion()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(50, vm.uiState.value.quiz?.summary?.accuracyPercent)
        assertEquals(1, store.savedSummaries.size)
        assertEquals(50, store.savedSummaries.single().accuracyPercent)

        // Retry Missed Only runs only Blank item #2
        tts.spokenTexts.clear()
        vm.retryMissedOnly()
        runCurrent()
        advanceTimeBy(310L)
        runCurrent()
        assertTrue(vm.uiState.value.isRetryMissedRun)
        assertEquals(listOf("Plants make food in their blank."), tts.spokenTexts.map { it.first })

        asr.emit(AsrEvent.FinalText("green leaves"))
        advanceTimeBy(150L)
        advanceUntilIdle()
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `hindi study item waits for offline hindi pack and resumes automatically once downloaded`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val hiItem = listOf(
            StudyQuizItem(
                id = 9L,
                type = StudyQuestionType.WORD_MEANING,
                promptText = "आश्चर्य",
                expectedAnswer = "हैरानी",
                languageTag = "hi",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 7L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = hiItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        assertTrue(vm.uiState.value.requiresHindiDownload)
        assertEquals(OralQuizTurnPhase.IDLE, vm.uiState.value.turnPhase)

        // Simulate Hindi pack download finishing
        voiceState.value = voiceState.value.copy(
            hindiPack = ModelPackInfo("hi", "IndicConformer", "hi", "v4", "url", "sha", 10L, "MIT", ""),
            hindiStatus = ModelPackStatus.Ready(File("/tmp/hi")),
        )
        runCurrent()
        assertFalse(vm.uiState.value.requiresHindiDownload)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("hi", asr.lastConfig?.languageCode)
        assertEquals("आश्चर्य का अर्थ क्या है?" to "hi", tts.spokenTexts.single())

        asr.emit(AsrEvent.FinalText("हैरानी"))
        advanceUntilIdle()
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `multi-pause QA answer accumulates chunks without premature answer spoiler readout`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val qaItem = listOf(
            StudyQuizItem(
                id = 21L,
                type = StudyQuestionType.QA,
                promptText = "How do plants make food?",
                expectedAnswer = "Plants make their food using sunlight water and air",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 8L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = qaItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 4_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue((asr.lastConfig?.silenceCommitShortSec ?: 0f) >= 1.5f)
        assertTrue((asr.lastConfig?.maxUtteranceSec ?: 0f) >= 10f)

        // Child speaks first chunk and pauses naturally -> must NOT mark wrong or spoil answer!
        asr.emit(AsrEvent.FinalText("plants make their"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals("plants make their", vm.uiState.value.liveTranscript)
        assertEquals(listOf("How do plants make food?"), tts.spokenTexts.map { it.first })

        // Brief breath / unrecognized noise between phrases preserves accumulated chunks cleanly
        advanceTimeBy(150L)
        asr.emit(AsrEvent.UnrecognizedSpeech)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("plants make their", vm.uiState.value.liveTranscript)

        // Child speaks second chunk and pauses again -> merges cleanly
        asr.emit(AsrEvent.FinalText("food using"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("plants make their food using", vm.uiState.value.liveTranscript)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Final trailing phrase lifts merged score >= 80% (8/9 = 88%) -> celebrates immediately
        asr.emit(AsrEvent.PartialText("sunlight and air"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `incomplete QA answer commits once after silence grace period and Done merges partial`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val items = listOf(
            StudyQuizItem(
                id = 31L,
                index = 0,
                type = StudyQuestionType.QA,
                promptText = "Why do leaves look green?",
                expectedAnswer = "Leaves contain green chlorophyll pigment to absorb sunlight",
                languageTag = "en",
            ),
            StudyQuizItem(
                id = 32L,
                index = 1,
                type = StudyQuestionType.QA,
                promptText = "Where do roots grow?",
                expectedAnswer = "Roots grow deep underground inside the soil",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 9L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = items,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 4_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Q1: Child says only 2 words and genuinely stops -> held open during grace period, then marked once
        asr.emit(AsrEvent.FinalText("leaves contain"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(1, tts.spokenTexts.size)
        advanceTimeBy(510L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertTrue(tts.spokenTexts.any { it.first.contains("chlorophyll") })

        vm.nextQuestion()
        runCurrent()
        assertEquals(32L, vm.uiState.value.displayedItem?.id)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)

        // Q2: Manual Done merges Final chunk + trailing PartialText immediately (even below auto-green 80%)
        asr.emit(AsrEvent.FinalText("roots grow"))
        runCurrent()
        asr.emit(AsrEvent.PartialText("inside soil"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        vm.submitManualDone()
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("roots grow inside soil", vm.uiState.value.liveTranscript)
        vm.nextQuestion()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(2, vm.uiState.value.quiz?.redFlashCount)
    }

    @Test
    fun `active SpeechActivity protects late starter and multi-chunk pause from mid-answer cutoff`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val qaItem = listOf(
            StudyQuizItem(
                id = 41L,
                type = StudyQuestionType.QA,
                promptText = "What will happen if satellites stop working?",
                expectedAnswer = "Long distance communication television radio and telephone services may stop",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 10L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = qaItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 1_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Child begins speaking softly right before 1000ms no-speech cutoff -> SpeechActivity extends deadline
        advanceTimeBy(900L)
        asr.emit(AsrEvent.SpeechActivity)
        runCurrent()
        advanceTimeBy(800L) // t=1700ms (past initial 1000ms timeout!)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Chunk 1 commits, then SpeechActivity fires at 400ms to protect ongoing speech past 500ms grace
        asr.emit(AsrEvent.FinalText("long distance communication"))
        runCurrent()
        advanceTimeBy(400L)
        asr.emit(AsrEvent.SpeechActivity)
        runCurrent()
        advanceTimeBy(400L) // t=800ms since Chunk 1 final (past 500ms grace!) -> STILL listening!
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(listOf("What will happen if satellites stop working?"), tts.spokenTexts.map { it.first })

        asr.emit(AsrEvent.PartialText("television radio telephone services stop"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    private fun readyEnVoiceState() = VoicePackState(
        isLoading = false,
        englishPack = ModelPackInfo("en", "Parakeet", "en", "v3", "url", "sha", 10L, "CC-BY-4.0", ""),
        englishStatus = ModelPackStatus.Ready(File("/tmp/en")),
    )

    private class FakeStudyAsrEngine : AsrEngine {
        private val flow = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        override val events: Flow<AsrEvent> = flow
        var isListening = false
        var lastConfig: AsrConfig? = null
        var flushFinalOnStop: String? = null

        override suspend fun startListening(config: AsrConfig) {
            isListening = true
            lastConfig = config
            flow.emit(AsrEvent.Ready)
        }

        override suspend fun stopListening() {
            val pending = flushFinalOnStop
            flushFinalOnStop = null
            if (isListening && pending != null) {
                flow.emit(AsrEvent.FinalText(pending))
            }
            isListening = false
            flow.emit(AsrEvent.Stopped)
        }

        override fun release() {
            isListening = false
        }

        suspend fun emit(event: AsrEvent) = flow.emit(event)
    }

    @Test
    fun `a mix asks from every chapter of the subject and is saved under the subject`() = runTest {
        val store = FakeStudyStore()
        for (title in listOf("The Kind Potter", "The Banyan Tree")) {
            val chapter = store.ensureChapter(subjectId = 1L, chapterTitle = title)
            store.saveStudyQuestions(chapter.id, listOf(StudyQuestionDraft("Ask $title", "answer", StudyQuestionType.QA)), "en", "MANUAL")
        }
        val vm = StudyQuizViewModel(
            topicId = -1L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = FakeStudyAsrEngine(),
            ttsEngine = FakeStudyTtsEngine(),
            studyStore = store,
            voicePackStateFlow = MutableStateFlow(readyEnVoiceState()),
            mixSubjectId = 1L,
            mixTitle = "Mixed questions",
        )
        advanceUntilIdle()
        val quiz = vm.uiState.value.quiz!!
        assertEquals("English", quiz.subjectName)
        assertEquals("Mixed questions", quiz.chapterTitle)
        assertEquals(2, quiz.items.size)

        vm.skipQuestion()
        vm.finishSession()
        advanceUntilIdle()
        assertEquals(null to 1L, store.savedUnder)
    }

    @Test
    fun `say it now asks only the one question that Reports opened`() = runTest {
        val store = FakeStudyStore()
        val chapter = store.ensureChapter(subjectId = 1L, chapterTitle = "The Banyan Tree")
        val drafts = listOf("Where do birds rest?", "Who sits in the shade?").map { StudyQuestionDraft(it, "answer", StudyQuestionType.QA) }
        store.saveStudyQuestions(chapter.id, drafts, "en", "MANUAL")
        val second = store.getStudyQuestionsForTopic(chapter.id, null)[1]
        val vm = StudyQuizViewModel(
            topicId = chapter.id,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = FakeStudyAsrEngine(),
            ttsEngine = FakeStudyTtsEngine(),
            studyStore = store,
            voicePackStateFlow = MutableStateFlow(readyEnVoiceState()),
            onlyQuestionId = second.id,
        )
        advanceUntilIdle()
        assertEquals(listOf("Who sits in the shade?"), vm.uiState.value.quiz!!.items.map { it.promptText })
    }

    private fun TestScope.startedQuiz(asr: FakeStudyAsrEngine, store: FakeStudyStore, tts: FakeStudyTtsEngine = FakeStudyTtsEngine()): StudyQuizViewModel {
        fun blank(id: Long, answer: String) =
            StudyQuizItem(id = id, type = StudyQuestionType.FILL_BLANK, promptText = "Fish live in ____ $id.", expectedAnswer = answer, languageTag = "en")
        val vm = StudyQuizViewModel(
            topicId = 5L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = MutableStateFlow(readyEnVoiceState()),
            initialItems = listOf(blank(1L, "water"), blank(2L, "rivers"), blank(3L, "ponds")),
            correctFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            noSpeechTimeoutMs = 2_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        return vm
    }

    @Test
    fun `silence is never marked wrong, the microphone rests until it is tapped`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val vm = startedQuiz(asr, store)

        advanceUntilIdle()
        assertEquals(OralQuizTurnPhase.IDLE, vm.uiState.value.turnPhase)
        assertEquals(QuizHint.NOT_HEARD, vm.uiState.value.hint)
        assertFalse(asr.isListening)
        assertEquals(0, vm.uiState.value.quiz?.attemptedCount)

        vm.onMicTapped()
        runCurrent()
        assertEquals(1L, vm.uiState.value.displayedItem?.id)
        assertTrue(asr.isListening)

        // Leaving without a single answer leaves no 0% behind in the reports
        vm.finishSession()
        advanceUntilIdle()
        assertTrue(store.savedSummaries.isEmpty())
    }

    @Test
    fun `tapping the microphone while Mithu asks starts listening at once`() = runTest {
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val vm = startedQuiz(asr, FakeStudyStore(), tts)
        tts.speakingMs = 5_000L
        vm.repeatPrompt()
        runCurrent()
        assertEquals(OralQuizTurnPhase.SPEAKING_PROMPT, vm.uiState.value.turnPhase)
        assertFalse(asr.isListening)

        vm.onMicTapped()
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)
    }

    @Test
    fun `say again replaces a wrong answer, and skipping the repeat keeps a right one`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val vm = startedQuiz(asr, store)

        asr.emit(AsrEvent.FinalText("sand"))
        advanceUntilIdle()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("sand", vm.uiState.value.displayedItem?.heardText)
        vm.sayAgain()
        runCurrent()
        assertEquals(1L, vm.uiState.value.displayedItem?.id)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        asr.emit(AsrEvent.FinalText("water"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)

        vm.sayAgain()
        runCurrent()
        vm.skipQuestion()
        runCurrent()
        assertEquals(2L, vm.uiState.value.displayedItem?.id)

        // Stopping here counts the one answered question, not the two never asked
        vm.finishSession()
        advanceUntilIdle()
        val saved = store.savedSummaries.single()
        assertEquals(100, saved.accuracyPercent)
        assertEquals(1, saved.attemptedCount)
        assertTrue(saved.mistakes.isEmpty())
        assertTrue(saved.missedItems.isEmpty())
        assertTrue("three stars need every question", saved.starsEarned < 3)
    }

    @Test
    fun `a skipped question shows its answer and comes back in the missed ones`() = runTest {
        val store = FakeStudyStore()
        val tts = FakeStudyTtsEngine()
        val vm = startedQuiz(FakeStudyAsrEngine(), store, tts)

        vm.skipQuestion()
        advanceUntilIdle()
        assertEquals(1L, vm.uiState.value.displayedItem?.id)
        assertEquals("Fish live in water 1.", tts.spokenTexts.last().first)

        vm.finishSession()
        advanceUntilIdle()
        assertEquals(listOf(1L), store.savedSummaries.single().missedItems.map { it.id })
    }

    private class FakeStudyTtsEngine : TtsEngine {
        val spokenTexts = mutableListOf<Pair<String, String>>()
        var speakingMs = 0L
        override suspend fun speak(text: String, languageTag: String) {
            spokenTexts += (text to languageTag)
            delay(speakingMs)
        }
        override fun stop() = Unit
        override fun release() = Unit
    }

    private class FakeStudyStore : StudyContentStore {
        private var seq = 10L
        private val subjects = MutableStateFlow(
            listOf(
                SubjectEntity(id = 1L, profileId = 1L, name = "English", languageTag = "en"),
                SubjectEntity(id = 2L, profileId = 1L, name = "Hindi", languageTag = "hi"),
            ),
        )
        private val chapters = mutableListOf<Chapter>()
        private val questions = MutableStateFlow<List<StudyQuestionEntity>>(emptyList())
        val savedSummaries = mutableListOf<StudyQuizSummary>()
        var savedUnder: Pair<Long?, Long?>? = null

        override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> =
            subjects.map { list -> list.filter { it.profileId == profileId } }

        override suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity> =
            subjects.value.filter { it.profileId == profileId }

        override suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity {
            val existing = subjects.value.firstOrNull { it.profileId == profileId && it.name.equals(name, ignoreCase = true) }
            if (existing != null) return existing
            val created = SubjectEntity(id = seq++, profileId = profileId, name = name, languageTag = languageTag)
            subjects.value = subjects.value + created
            return created
        }

        override suspend fun ensureChapter(subjectId: Long, chapterTitle: String, bookId: Long?): Chapter {
            val existing = chapters.firstOrNull { it.subjectId == subjectId && it.title.equals(chapterTitle, ignoreCase = true) }
            if (existing != null) return existing
            val created = Chapter(id = seq++, subjectId = subjectId, title = chapterTitle)
            chapters += created
            return created
        }

        override suspend fun getBooksOf(subjectId: Long): List<BookEntity> = emptyList()
        override suspend fun getChaptersOfKid(profileId: Long): List<Chapter> = chapters.toList()
        override suspend fun getChapter(topicId: Long): Chapter? = chapters.firstOrNull { it.id == topicId }

        override suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType?): List<StudyQuestionEntity> =
            questions.value.filter {
                it.topicId == topicId && (questionType == null || it.questionType == questionType.name)
            }

        override suspend fun getMixedQuestions(subjectId: Long, bookId: Long?, limit: Int): List<StudyQuestionEntity> {
            val inSubject = chapters.filter { it.subjectId == subjectId }.map { it.id }
            return questions.value.filter { it.topicId in inSubject }.take(limit)
        }

        override suspend fun saveStudyQuestions(
            topicId: Long,
            drafts: List<StudyQuestionDraft>,
            defaultLanguageTag: String,
            sourceType: String,
        ): Int {
            val inserted = drafts.map { d ->
                StudyQuestionEntity(
                    id = seq++,
                    topicId = topicId,
                    questionType = d.type.name,
                    promptText = d.promptText,
                    answerText = d.answerText,
                    languageTag = d.languageOverrideTag ?: defaultLanguageTag,
                    sourceType = sourceType,
                    updatedAtEpochMs = 100L,
                )
            }
            questions.value = questions.value + inserted
            return inserted.size
        }

        override suspend fun updateStudyQuestion(question: StudyQuestionEntity) {
            questions.value = questions.value.map { if (it.id == question.id) question else it }
        }

        override suspend fun deleteStudyQuestion(questionId: Long) {
            questions.value = questions.value.filterNot { it.id == questionId }
        }

        override suspend fun deleteChapter(topicId: Long) {
            chapters.removeAll { it.id == topicId }
            questions.value = questions.value.filterNot { it.topicId == topicId }
        }

        override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?, subjectId: Long?): Long {
            savedSummaries += summary
            savedUnder = topicId to subjectId
            return savedSummaries.size.toLong()
        }

        override suspend fun saveTimesTableSummary(profileId: Long, summary: StudyQuizSummary): Long = error("not for chapters")
    }
}
