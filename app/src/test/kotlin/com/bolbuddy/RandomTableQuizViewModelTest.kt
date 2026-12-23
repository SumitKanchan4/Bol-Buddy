package com.bolbuddy

import com.bolbuddy.core.data.PracticeHistoryStore
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.RandomTableQuestion
import com.bolbuddy.core.domain.RandomTableQuizSummary
import com.bolbuddy.core.domain.TableSessionSummary
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.practice.OralQuizTurnPhase
import com.bolbuddy.ui.practice.RandomTableQuizViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RandomTableQuizViewModelTest {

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
    fun `quiz speaks prompt before opening mic, grades answers, saves summary, and retries missed only`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        asr.bindTts(tts)
        val store = FakeQuizHistoryStore()
        val questions = listOf(
            RandomTableQuestion(index = 0, tableNumber = 7, multiplier = 6),
            RandomTableQuestion(index = 1, tableNumber = 8, multiplier = 9),
        )

        val vm = RandomTableQuizViewModel(
            minTable = 7,
            maxTable = 8,
            questionCount = 2,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = store,
            initialQuestions = questions,
            correctFeedbackDelayMs = 100L,
            wrongFeedbackDelayMs = 100L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )

        vm.startOrResumeQuiz()
        runCurrent()

        // First question spoken then mic opened (without triggering 2s timeout)
        assertEquals(listOf("What is 7 times 6?"), tts.spokenTexts)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)
        assertEquals("stop->speak:What is 7 times 6?->start", asr.eventLog.take(3).joinToString("->"))

        // Partial correct answer "42" matches immediately -> Green -> advances after 100ms delay to Q2
        asr.emit(AsrEvent.PartialText("42"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.displayedQuestion?.index)
        advanceTimeBy(120L)
        runCurrent()

        assertEquals(1, vm.uiState.value.session.correctCount)
        assertEquals("What is 7 times 6?, What is 8 times 9?", tts.spokenTexts.joinToString(", "))
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)

        // Wrong answer "70" on Q2 -> speaks correction "8 times 9 is 72" -> finishes quiz
        asr.emit(AsrEvent.FinalText("70"))
        runCurrent()
        advanceTimeBy(120L)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(OralQuizTurnPhase.FINISHED, vm.uiState.value.turnPhase)
        assertTrue(tts.spokenTexts.contains("8 times 9 is 72"))
        assertEquals(1, store.randomSummaries.size)
        assertEquals(50, store.randomSummaries.single().accuracyPercent)
        assertEquals(1, store.randomSummaries.single().missedQuestions.size)

        // Retry Missed Only launches ONLY Q2 (8 x 9)
        tts.spokenTexts.clear()
        vm.retryMissedOnly()
        runCurrent()
        assertTrue(vm.uiState.value.isRetryMissedRun)
        assertEquals(1, vm.uiState.value.session.questions.size)
        assertEquals(listOf("What is 8 times 9?"), tts.spokenTexts)

        asr.emit(AsrEvent.FinalText("72"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(100, vm.uiState.value.session.summary?.accuracyPercent)
    }

    @Test
    fun `wait on mistake stays on wrong question and post-speech silence commits answer`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        val store = FakeQuizHistoryStore()
        val questions = listOf(RandomTableQuestion(index = 0, tableNumber = 6, multiplier = 4))

        val vm = RandomTableQuizViewModel(
            minTable = 6,
            maxTable = 6,
            questionCount = 1,
            waitOnMistake = true,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = store,
            initialQuestions = questions,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 3_000L,
        )

        vm.startOrResumeQuiz()
        runCurrent()

        // Partial wrong answer followed by 500ms silence commits as wrong and prompts retry
        asr.emit(AsrEvent.PartialText("twenty eight"))
        runCurrent()
        advanceTimeBy(550L)
        runCurrent()
        advanceTimeBy(60L)
        runCurrent()

        assertEquals(1, vm.uiState.value.session.redFlashCount)
        assertTrue(tts.spokenTexts.any { it.contains("Not quite, try again") })
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.session.currentIndex)

        // Child corrects with "24"
        asr.emit(AsrEvent.FinalText("24"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(FeedbackSignal.GREEN, vm.uiState.value.session.feedbackSignal)
    }

    @Test
    fun `tts never speaks while mic is active and silence timeout advances cleanly`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        asr.bindTts(tts)
        val vm = RandomTableQuizViewModel(
            minTable = 2,
            maxTable = 3,
            questionCount = 2,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = FakeQuizHistoryStore(),
            initialQuestions = listOf(
                RandomTableQuestion(0, 2, 3),
                RandomTableQuestion(1, 3, 4),
            ),
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 1_500L,
        )

        vm.startOrResumeQuiz()
        runCurrent()
        assertEquals(listOf("stop", "speak:What is 2 times 3?", "start"), asr.eventLog)

        // Skip Q1 manually -> keeps Q1 visible on card during RED feedback before Q2 starts
        vm.skipQuestion()
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("2 × 3 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
        assertEquals("2 × 3 = 6", vm.uiState.value.correctionBanner)
        advanceTimeBy(60L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("3 × 4 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)

        // Let Q2 time out on silence -> logs missed and finishes quiz
        advanceTimeBy(1_600L)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(2, vm.uiState.value.session.summary?.missedQuestions?.size)

        // Verify EVERY speak event happened strictly after a stop event (never while listening)
        val speakIndices = asr.eventLog.withIndex().filter { it.value.startsWith("speak:") }.map { it.index }
        assertTrue(speakIndices.isNotEmpty())
        assertTrue(speakIndices.all { idx -> idx > 0 && asr.eventLog[idx - 1] == "stop" })
    }

    @Test
    fun `unrecognized speech retries without red penalty and cooldown protects mic after tts`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        asr.bindTts(tts)
        val vm = RandomTableQuizViewModel(
            minTable = 7,
            maxTable = 8,
            questionCount = 2,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = FakeQuizHistoryStore(),
            initialQuestions = listOf(
                RandomTableQuestion(0, 7, 6),
                RandomTableQuestion(1, 8, 4),
            ),
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 300L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )

        // Guard duplicate start calls while initializing
        vm.startOrResumeQuiz()
        vm.startOrResumeQuiz()
        runCurrent()

        // Immediately after TTS finishes, cooldown holds the mic closed until 300ms elapses
        assertEquals(listOf("stop", "speak:What is 7 times 6?"), asr.eventLog)
        assertEquals(OralQuizTurnPhase.SPEAKING_PROMPT, vm.uiState.value.turnPhase)
        advanceTimeBy(310L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)

        // 1st unrecognized speech -> shows hint, resets timeout, NO red flash
        advanceTimeBy(1_500L)
        asr.emit(AsrEvent.UnrecognizedSpeech)
        runCurrent()
        assertEquals(0, vm.uiState.value.session.redFlashCount)
        assertEquals("Didn't catch that — say the number louder", vm.uiState.value.statusHint)
        // Fresh 2000ms timer: at +1500ms more, still listening on Q1 (would have timed out if timer wasn't reset)
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.session.redFlashCount)

        // 2nd unrecognized speech -> speaks gentle retry prompt while mic stopped, then reopens after cooldown
        asr.emit(AsrEvent.UnrecognizedSpeech)
        runCurrent()
        assertTrue(tts.spokenTexts.contains("Didn't catch that. Try again."))
        advanceTimeBy(310L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.session.redFlashCount)

        // Child finally answers "42" -> succeeds cleanly and stays on Q1 during GREEN feedback before Q2!
        asr.emit(AsrEvent.FinalText("42"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("7 × 6 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
        advanceTimeBy(400L)
        runCurrent()
        assertEquals(1, vm.uiState.value.session.correctCount)
        assertEquals(0, vm.uiState.value.session.redFlashCount)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("8 × 4 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
    }

    @Test
    fun `flushed final transcript during stopListening after partial match does not fail next question`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        val store = FakeQuizHistoryStore()
        val questions = listOf(
            RandomTableQuestion(index = 0, tableNumber = 4, multiplier = 6),
            RandomTableQuestion(index = 1, tableNumber = 5, multiplier = 6),
        )

        val vm = RandomTableQuizViewModel(
            minTable = 4,
            maxTable = 6,
            questionCount = 2,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = store,
            initialQuestions = questions,
            correctFeedbackDelayMs = 100L,
            wrongFeedbackDelayMs = 100L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )

        vm.startOrResumeQuiz()
        runCurrent()
        assertEquals("4 × 6 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)

        // Simulate SherpaParakeetAsrEngine flushing FinalText("twenty four") inside stopListening()
        // right after PartialText("twenty four.") already matched Q1.
        asr.flushFinalOnStop = "twenty four"
        asr.emit(AsrEvent.PartialText("twenty four."))
        runCurrent()

        // Q1 stays in CORRECT_FEEDBACK on 4 x 6; flushed "twenty four" MUST NOT bleed onto Q2 (5 x 6).
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("4 × 6 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
        assertEquals(0, vm.uiState.value.session.redFlashCount)

        // After feedback delay, quiz moves cleanly to Q2 and asks 5 x 6
        advanceTimeBy(120L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("5 × 6 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
        assertEquals(listOf("What is 4 times 6?", "What is 5 times 6?"), tts.spokenTexts)

        asr.flushFinalOnStop = "thirty"
        asr.emit(AsrEvent.PartialText("thirty"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(2, vm.uiState.value.session.correctCount)
        assertEquals(0, vm.uiState.value.session.redFlashCount)
        assertEquals(100, vm.uiState.value.session.summary?.accuracyPercent)
    }

    @Test
    fun `active SpeechActivity prevents premature cutoff when child speaks late on a turn`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        asr.bindTts(tts)
        val store = FakeQuizHistoryStore()
        val questions = listOf(RandomTableQuestion(index = 0, tableNumber = 7, multiplier = 6))

        val vm = RandomTableQuizViewModel(
            minTable = 7,
            maxTable = 7,
            questionCount = 1,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = store,
            initialQuestions = questions,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 1_000L,
        )

        vm.startOrResumeQuiz()
        runCurrent()
        advanceTimeBy(900L)
        asr.emit(AsrEvent.SpeechActivity)
        runCurrent()
        advanceTimeBy(800L) // Past initial 1000ms timeout
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.session.redFlashCount)

        asr.emit(AsrEvent.FinalText("42"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(1, vm.uiState.value.session.correctCount)
        assertEquals(0, vm.uiState.value.session.redFlashCount)
    }

    @Test
    fun `sustains 6 consecutive turns and auto-recovers from transient asr error on turn 4`() = runTest {
        val asr = FakeQuizAsrEngine()
        val tts = FakeQuizTtsEngine()
        asr.bindTts(tts)
        val store = FakeQuizHistoryStore()
        val questions = listOf(
            RandomTableQuestion(index = 0, tableNumber = 2, multiplier = 2),
            RandomTableQuestion(index = 1, tableNumber = 3, multiplier = 3),
            RandomTableQuestion(index = 2, tableNumber = 4, multiplier = 4),
            RandomTableQuestion(index = 3, tableNumber = 5, multiplier = 5),
            RandomTableQuestion(index = 4, tableNumber = 6, multiplier = 6),
            RandomTableQuestion(index = 5, tableNumber = 7, multiplier = 7),
        )

        val vm = RandomTableQuizViewModel(
            minTable = 2,
            maxTable = 7,
            questionCount = 6,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/en",
            asrEngine = asr,
            ttsEngine = tts,
            dataRepository = store,
            initialQuestions = questions,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 3_000L,
        )

        vm.startOrResumeQuiz()
        runCurrent()

        listOf("4", "9", "16").forEach { answer ->
            assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
            asr.emit(AsrEvent.FinalText(answer))
            runCurrent()
            advanceTimeBy(60L)
            runCurrent()
        }

        // Turn 4: simulate transient AudioRecord error mid-session and ensure mic restarts automatically
        assertEquals("5 × 5 = ?", vm.uiState.value.displayedQuestion?.displayPrompt)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        asr.emit(AsrEvent.Error("transient AudioRecord error"))
        runCurrent()
        advanceTimeBy(250L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)
        assertEquals(null, vm.uiState.value.asrError)

        listOf("25", "36", "49").forEach { answer ->
            assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
            asr.emit(AsrEvent.FinalText(answer))
            runCurrent()
            advanceTimeBy(60L)
            runCurrent()
        }

        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(6, vm.uiState.value.session.correctCount)
        assertEquals(0, vm.uiState.value.session.redFlashCount)
        assertEquals(100, vm.uiState.value.session.summary?.accuracyPercent)
    }

    private class FakeQuizAsrEngine : AsrEngine {
        private val flow = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        override val events: Flow<AsrEvent> = flow
        val eventLog = mutableListOf<String>()
        var isListening = false
        var flushFinalOnStop: String? = null

        override suspend fun startListening(config: AsrConfig) {
            isListening = true
            eventLog += "start"
            flow.emit(AsrEvent.Ready)
        }

        override suspend fun stopListening() {
            val pending = flushFinalOnStop
            flushFinalOnStop = null
            if (isListening && pending != null) {
                flow.emit(AsrEvent.FinalText(pending))
            }
            isListening = false
            eventLog += "stop"
            flow.emit(AsrEvent.Stopped)
        }

        override fun release() {
            isListening = false
        }

        suspend fun emit(event: AsrEvent) = flow.emit(event)

        fun noteSpeak(text: String) {
            eventLog += "speak:$text"
        }
    }

    private class FakeQuizTtsEngine : TtsEngine {
        val spokenTexts = mutableListOf<String>()
        var onSpeakHook: ((String) -> Unit)? = null

        override suspend fun speak(text: String, languageTag: String) {
            onSpeakHook?.invoke(text)
            spokenTexts += text
        }

        override fun stop() = Unit
        override fun release() = Unit
    }

    private fun FakeQuizAsrEngine.bindTts(tts: FakeQuizTtsEngine) {
        tts.onSpeakHook = { noteSpeak(it) }
    }

    private class FakeQuizHistoryStore : PracticeHistoryStore {
        val randomSummaries = mutableListOf<RandomTableQuizSummary>()
        override suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long = 1L
        override suspend fun saveRandomTableSummary(profileId: Long, summary: RandomTableQuizSummary): Long {
            randomSummaries += summary
            return randomSummaries.size.toLong()
        }
    }
}
