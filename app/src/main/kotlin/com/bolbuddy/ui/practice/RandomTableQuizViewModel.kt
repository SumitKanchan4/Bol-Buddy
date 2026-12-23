package com.bolbuddy.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PracticeHistoryStore
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.RandomTableQuestion
import com.bolbuddy.core.domain.RandomTableQuizEngine
import com.bolbuddy.core.domain.RandomTableQuizState
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Turn-taking phase for hands-free oral quiz sessions (`TTS Prompt -> Mic Listening -> Feedback`).
 */
enum class OralQuizTurnPhase {
    IDLE,
    SPEAKING_PROMPT,
    LISTENING,
    CORRECT_FEEDBACK,
    WRONG_FEEDBACK,
    FINISHED,
}

/**
 * UI snapshot for [RandomTableQuizRouteScreen].
 */
data class RandomTableQuizUiState(
    val session: RandomTableQuizState,
    val displayedQuestion: RandomTableQuestion? = session.activeQuestion,
    val turnPhase: OralQuizTurnPhase = OralQuizTurnPhase.IDLE,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val statusHint: String? = null,
    val correctionBanner: String? = null,
    val asrError: String? = null,
    val ttsAvailability: TtsVoiceAvailability = TtsVoiceAvailability.READY,
    val isSavedToHistory: Boolean = false,
    val isRetryMissedRun: Boolean = false,
)

/**
 * Coordinates [TtsEngine] spoken prompts, [AsrEngine] offline listening, silence timeouts,
 * and [RandomTableQuizEngine] state updates without TTS-to-mic bleed.
 */
class RandomTableQuizViewModel(
    private val minTable: Int,
    private val maxTable: Int,
    private val questionCount: Int,
    private val waitOnMistake: Boolean,
    private val profileId: Long,
    private val modelDirPath: String,
    private val asrEngine: AsrEngine,
    private val ttsEngine: TtsEngine,
    private val dataRepository: PracticeHistoryStore,
    private val noisyRoomFilter: Boolean = false,
    initialQuestions: List<RandomTableQuestion> = RandomTableQuizEngine.generateQuestions(
        minTable = minTable,
        maxTable = maxTable,
        count = questionCount,
    ),
    private val correctFeedbackDelayMs: Long = DEFAULT_CORRECT_DELAY_MS,
    private val wrongFeedbackDelayMs: Long = DEFAULT_WRONG_DELAY_MS,
    private val postTtsCooldownMs: Long = DEFAULT_POST_TTS_COOLDOWN_MS,
    private val postSpeechSilenceMs: Long = DEFAULT_POST_SPEECH_SILENCE_MS,
    private val noSpeechTimeoutMs: Long = DEFAULT_NO_SPEECH_TIMEOUT_MS,
) : ViewModel() {

    private var engine = RandomTableQuizEngine(
        minTable = minTable,
        maxTable = maxTable,
        waitOnMistake = waitOnMistake,
        questions = initialQuestions,
    )

    private val _uiState = MutableStateFlow(RandomTableQuizUiState(session = engine.currentState()))
    val uiState: StateFlow<RandomTableQuizUiState> = _uiState.asStateFlow()

    private var startJob: Job? = null
    private var turnJob: Job? = null
    private var silenceTimerJob: Job? = null
    private var lastPartialText: String = ""
    private var listeningQuestionIndex: Int? = null
    private var availabilityChecked: Boolean = false
    private var emptySpeechRetries: Int = 0
    private var asrErrorRetryUsedForTurn: Boolean = false
    private var speechTimeoutExtensionsUsed: Int = 0

    init {
        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.update {
                            it.copy(
                                isListening = true,
                                asrError = null,
                                statusHint = if (it.statusHint == RECONNECTING_MIC_HINT) null else it.statusHint,
                            )
                        }
                    }
                    AsrEvent.SpeechActivity -> handleSpeechActivity()
                    is AsrEvent.Amplitude -> {
                        _uiState.update { it.copy(micAmplitude = event.level) }
                    }
                    is AsrEvent.PartialText -> handlePartialTranscript(event.text)
                    is AsrEvent.FinalText -> handleFinalTranscript(event.text)
                    AsrEvent.UnrecognizedSpeech -> handleUnrecognizedSpeech()
                    is AsrEvent.Error -> handleAsrError(event.message)
                    AsrEvent.Stopped -> {
                        _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
                    }
                }
            }
        }
    }

    /** Starts or resumes the active quiz turn loop once microphone permission is granted. */
    fun startOrResumeQuiz() {
        val current = _uiState.value
        if (current.session.isFinished) return
        if (current.turnPhase != OralQuizTurnPhase.IDLE) return
        if (startJob?.isActive == true) return

        startJob = viewModelScope.launch {
            if (!availabilityChecked) {
                availabilityChecked = true
                val availability = runCatching { ttsEngine.checkAvailability("en") }
                    .getOrDefault(TtsVoiceAvailability.READY)
                _uiState.update { it.copy(ttsAvailability = availability) }
            }
            if (_uiState.value.turnPhase == OralQuizTurnPhase.IDLE && !_uiState.value.session.isFinished) {
                launchTurnForActiveQuestion()
            }
        }
    }

    /** Stops TTS and microphone cleanly when the screen goes into the background. */
    fun pauseAudio() {
        cancelTimers()
        listeningQuestionIndex = null
        startJob?.cancel()
        startJob = null
        turnJob?.cancel()
        turnJob = null
        ttsEngine.stop()
        if (!_uiState.value.session.isFinished) {
            _uiState.update {
                it.copy(
                    turnPhase = OralQuizTurnPhase.IDLE,
                    isListening = false,
                    micAmplitude = 0f,
                    statusHint = null,
                )
            }
        }
        viewModelScope.launch { asrEngine.stopListening() }
    }

    /** Re-speaks the current question prompt via TTS and re-opens the microphone. */
    fun repeatPrompt() {
        if (_uiState.value.session.isFinished) return
        cancelTimers()
        listeningQuestionIndex = null
        launchTurnForActiveQuestion()
    }

    /** Immediately evaluates whatever speech was heard so far without waiting for VAD silence. */
    fun submitManualDone() {
        val current = _uiState.value
        val active = current.session.activeQuestion ?: return
        if (!canAcceptSpeechFor(active)) return
        val candidate = lastPartialText.ifBlank { current.liveTranscript }.trim()
        if (candidate.isNotEmpty()) {
            handleFinalTranscript(candidate)
        }
    }

    /** Marks the active question skipped, speaks the right answer briefly, and moves to the next question. */
    fun skipQuestion() {
        val active = engine.currentState().activeQuestion ?: return
        if (_uiState.value.session.isFinished) return
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        ttsEngine.stop()
        val updated = engine.skipCurrentQuestion("(skipped)")
        _uiState.update {
            it.copy(
                session = updated,
                displayedQuestion = active,
                turnPhase = OralQuizTurnPhase.WRONG_FEEDBACK,
                isListening = false,
                liveTranscript = "(skipped)",
                statusHint = null,
                correctionBanner = active.formattedEquation,
            )
        }
        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            logQuiz("Skip Q${active.index + 1} (${active.displayPrompt}) -> speak '${active.spokenCorrection}'")
            ttsEngine.speak(active.spokenCorrection, "en")
            delay(wrongFeedbackDelayMs)
            advanceOrFinish(updated)
        }
    }

    /** Ends the quiz early and persists the completed summary to Room. */
    fun finishSession() {
        if (_uiState.value.session.isFinished) return
        cancelTimers()
        listeningQuestionIndex = null
        startJob?.cancel()
        startJob = null
        turnJob?.cancel()
        turnJob = null
        ttsEngine.stop()
        viewModelScope.launch {
            asrEngine.stopListening()
            finishSessionInternal()
        }
    }

    /** Starts a targeted retry quiz containing only the missed/skipped questions from the previous run. */
    fun retryMissedOnly() {
        val missed = _uiState.value.session.summary?.missedQuestions.orEmpty()
        if (missed.isEmpty()) {
            startFreshQuiz()
            return
        }
        restartWithQuestions(questions = missed, isRetryMissed = true)
    }

    /** Generates a fresh randomized set of questions using the current configuration and starts again. */
    fun startFreshQuiz() {
        val fresh = RandomTableQuizEngine.generateQuestions(
            minTable = minTable,
            maxTable = maxTable,
            count = questionCount,
        )
        restartWithQuestions(questions = fresh, isRetryMissed = false)
    }

    /** Test/accessibility helper to inject an ASR transcript directly. */
    fun submitTranscriptForTest(transcript: String, isFinal: Boolean = true) {
        if (isFinal) {
            handleFinalTranscript(transcript)
        } else {
            handlePartialTranscript(transcript)
        }
    }

    private fun restartWithQuestions(
        questions: List<RandomTableQuestion>,
        isRetryMissed: Boolean,
    ) {
        cancelTimers()
        listeningQuestionIndex = null
        startJob?.cancel()
        startJob = null
        turnJob?.cancel()
        turnJob = null
        ttsEngine.stop()
        viewModelScope.launch {
            asrEngine.stopListening()
            engine = RandomTableQuizEngine(
                minTable = minTable,
                maxTable = maxTable,
                waitOnMistake = waitOnMistake,
                questions = questions,
            )
            lastPartialText = ""
            emptySpeechRetries = 0
            val initialSession = engine.currentState()
            _uiState.value = RandomTableQuizUiState(
                session = initialSession,
                displayedQuestion = initialSession.activeQuestion,
                turnPhase = OralQuizTurnPhase.IDLE,
                ttsAvailability = _uiState.value.ttsAvailability,
                isRetryMissedRun = isRetryMissed,
            )
            launchTurnForActiveQuestion()
        }
    }

    private fun launchTurnForActiveQuestion(isRetrySameQuestion: Boolean = false) {
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val active = engine.currentState().activeQuestion
        if (active == null) {
            turnJob = viewModelScope.launch { finishSessionInternal() }
            return
        }
        if (!isRetrySameQuestion) {
            emptySpeechRetries = 0
        }
        asrErrorRetryUsedForTurn = false
        speechTimeoutExtensionsUsed = 0
        lastPartialText = ""
        _uiState.update {
            it.copy(
                displayedQuestion = active,
                turnPhase = OralQuizTurnPhase.SPEAKING_PROMPT,
                isListening = false,
                liveTranscript = "",
                statusHint = null,
                correctionBanner = if (isRetrySameQuestion) it.correctionBanner else null,
                asrError = null,
            )
        }
        turnJob = viewModelScope.launch {
            // Stop mic strictly before TTS playback so TTS audio never triggers false ASR (ADR-004).
            asrEngine.stopListening()

            val promptText = if (isRetrySameQuestion) {
                "Not quite, try again. ${active.spokenPrompt}"
            } else {
                active.spokenPrompt
            }
            val speakStartedMs = System.currentTimeMillis()
            ttsEngine.speak(promptText, "en")
            logQuiz("TTS Q${active.index + 1} (${active.displayPrompt}) spoke '$promptText' in ${System.currentTimeMillis() - speakStartedMs}ms")

            // Allow hardware speaker playback tail / echo to settle before opening the microphone.
            if (postTtsCooldownMs > 0L) {
                delay(postTtsCooldownMs)
            }

            if (engine.currentState().isFinished || engine.currentState().activeQuestion?.index != active.index) {
                return@launch
            }
            listeningQuestionIndex = active.index
            _uiState.update {
                it.copy(
                    displayedQuestion = active,
                    turnPhase = OralQuizTurnPhase.LISTENING,
                    liveTranscript = "",
                    statusHint = null,
                )
            }
            asrEngine.startListening(buildAsrConfig())
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun buildAsrConfig(): AsrConfig = AsrConfig(
        modelDirPath = modelDirPath,
        languageCode = "en",
        enableAec = false,
        noisyRoomFilter = noisyRoomFilter,
    )

    private fun handleAsrError(message: String) {
        val current = _uiState.value
        val active = current.session.activeQuestion
        if (current.turnPhase == OralQuizTurnPhase.LISTENING &&
            active != null &&
            canAcceptSpeechFor(active) &&
            !asrErrorRetryUsedForTurn
        ) {
            asrErrorRetryUsedForTurn = true
            logQuiz("ASR error on Q${active.index + 1}, retrying mic once: $message")
            _uiState.update { it.copy(isListening = false, statusHint = RECONNECTING_MIC_HINT) }
            turnJob?.cancel()
            turnJob = viewModelScope.launch {
                asrEngine.stopListening()
                delay(ASR_ERROR_RETRY_DELAY_MS)
                val latestActive = engine.currentState().activeQuestion
                if (latestActive?.index == active.index && canAcceptSpeechFor(latestActive)) {
                    asrEngine.startListening(buildAsrConfig())
                    scheduleNoSpeechTimeout(latestActive.index)
                }
            }
            return
        }
        _uiState.update { it.copy(isListening = false, asrError = message) }
    }

    private fun canAcceptSpeechFor(question: RandomTableQuestion): Boolean {
        val current = _uiState.value
        return current.turnPhase == OralQuizTurnPhase.LISTENING &&
            !current.session.isFinished &&
            listeningQuestionIndex == question.index
    }

    private fun handlePartialTranscript(text: String) {
        val current = _uiState.value
        val active = current.session.activeQuestion ?: return
        if (!canAcceptSpeechFor(active)) return

        lastPartialText = text
        val beforeIdx = current.session.currentIndex
        val updated = engine.onTranscript(text, isFinal = false)
        _uiState.update { it.copy(session = updated, liveTranscript = text, statusHint = null) }

        if (updated.currentIndex > beforeIdx && updated.feedbackSignal == FeedbackSignal.GREEN) {
            logQuiz("Matched Q${active.index + 1} (${active.formattedEquation}) via partial='$text'")
            onQuestionMatched(active, updated)
        } else if (text.isNotBlank()) {
            schedulePostSpeechSilenceCommit(active.index, text)
        }
    }

    private fun handleFinalTranscript(text: String) {
        val current = _uiState.value
        val active = current.session.activeQuestion ?: return
        if (!canAcceptSpeechFor(active)) return

        cancelTimers()
        val beforeIdx = current.session.currentIndex
        val beforeRed = current.session.redFlashCount
        val updated = engine.onTranscript(text, isFinal = true)
        _uiState.update { it.copy(session = updated, liveTranscript = text, statusHint = null) }

        when {
            updated.currentIndex > beforeIdx && updated.feedbackSignal == FeedbackSignal.GREEN -> {
                logQuiz("Matched Q${active.index + 1} (${active.formattedEquation}) via final='$text'")
                onQuestionMatched(active, updated)
            }
            updated.redFlashCount > beforeRed -> {
                logQuiz("Wrong Q${active.index + 1} (${active.formattedEquation}) heard='$text'")
                onQuestionWrong(active, updated)
            }
            else -> {
                logQuiz("Ignored incomplete/non-number final='$text' on Q${active.index + 1}")
                scheduleNoSpeechTimeout(active.index)
            }
        }
    }

    private fun handleUnrecognizedSpeech() {
        val current = _uiState.value
        val active = current.session.activeQuestion ?: return
        if (!canAcceptSpeechFor(active)) return

        cancelTimers()
        emptySpeechRetries += 1
        logQuiz("Unrecognized speech #$emptySpeechRetries on Q${active.index + 1} (${active.displayPrompt})")
        if (emptySpeechRetries == 2) {
            // Leave LISTENING state synchronously before stopListening() so flushed events are ignored.
            listeningQuestionIndex = null
            turnJob?.cancel()
            _uiState.update {
                it.copy(
                    displayedQuestion = active,
                    turnPhase = OralQuizTurnPhase.SPEAKING_PROMPT,
                    isListening = false,
                    statusHint = "Didn't catch that — say the answer clearly",
                )
            }
            turnJob = viewModelScope.launch {
                asrEngine.stopListening()
                ttsEngine.speak("Didn't catch that. Try again.", "en")
                if (postTtsCooldownMs > 0L) delay(postTtsCooldownMs)
                if (engine.currentState().isFinished || engine.currentState().activeQuestion?.index != active.index) {
                    return@launch
                }
                listeningQuestionIndex = active.index
                _uiState.update {
                    it.copy(
                        displayedQuestion = active,
                        turnPhase = OralQuizTurnPhase.LISTENING,
                        liveTranscript = "",
                    )
                }
                asrEngine.startListening(buildAsrConfig())
                scheduleNoSpeechTimeout(active.index)
            }
        } else {
            _uiState.update {
                it.copy(
                    statusHint = "Didn't catch that — say the number louder",
                )
            }
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun onQuestionMatched(
        matchedQuestion: RandomTableQuestion,
        updated: RandomTableQuizState,
    ) {
        // Transition out of LISTENING synchronously BEFORE stopListening() so any flushed FinalText
        // for the same utterance cannot bleed onto the next question.
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        _uiState.update {
            it.copy(
                session = updated,
                displayedQuestion = matchedQuestion,
                turnPhase = OralQuizTurnPhase.CORRECT_FEEDBACK,
                isListening = false,
                statusHint = null,
                correctionBanner = null,
            )
        }
        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            delay(correctFeedbackDelayMs)
            advanceOrFinish(updated)
        }
    }

    private fun onQuestionWrong(
        failedQuestion: RandomTableQuestion,
        updated: RandomTableQuizState,
    ) {
        // Transition out of LISTENING synchronously BEFORE stopListening() to prevent flushed event bleed.
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val banner = if (waitOnMistake) {
            "Try again! (Heard: ${updated.lastWrongHeardText ?: "?"})"
        } else {
            failedQuestion.formattedEquation
        }
        _uiState.update {
            it.copy(
                session = updated,
                displayedQuestion = failedQuestion,
                turnPhase = OralQuizTurnPhase.WRONG_FEEDBACK,
                isListening = false,
                liveTranscript = updated.lastWrongHeardText ?: it.liveTranscript,
                statusHint = null,
                correctionBanner = banner,
            )
        }
        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            if (waitOnMistake) {
                delay(wrongFeedbackDelayMs)
                launchTurnForActiveQuestion(isRetrySameQuestion = true)
            } else {
                ttsEngine.speak(failedQuestion.spokenCorrection, "en")
                delay(wrongFeedbackDelayMs)
                advanceOrFinish(updated)
            }
        }
    }

    private suspend fun advanceOrFinish(updated: RandomTableQuizState) {
        // Detach completed turnJob reference before starting next turn so launchTurnForActiveQuestion
        // never cancels the coroutine executing this transition.
        turnJob = null
        if (updated.activeQuestion == null) {
            finishSessionInternal()
        } else {
            launchTurnForActiveQuestion()
        }
    }

    private suspend fun finishSessionInternal() {
        listeningQuestionIndex = null
        val finished = engine.finish()
        _uiState.update {
            it.copy(
                session = finished,
                displayedQuestion = null,
                turnPhase = OralQuizTurnPhase.FINISHED,
                isListening = false,
                micAmplitude = 0f,
                statusHint = null,
                correctionBanner = null,
            )
        }
        val summary = finished.summary
        if (summary != null && !_uiState.value.isSavedToHistory) {
            runCatching { dataRepository.saveRandomTableSummary(profileId, summary) }
            _uiState.update { it.copy(isSavedToHistory = true) }
        }
    }

    private fun handleSpeechActivity() {
        val active = engine.currentState().activeQuestion ?: return
        if (!canAcceptSpeechFor(active)) return
        val snapshot = lastPartialText.trim()
        if (snapshot.isNotEmpty()) {
            schedulePostSpeechSilenceCommit(active.index, snapshot)
        } else if (speechTimeoutExtensionsUsed < MAX_SPEECH_TIMEOUT_EXTENSIONS) {
            speechTimeoutExtensionsUsed++
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun scheduleNoSpeechTimeout(questionIndex: Int) {
        silenceTimerJob?.cancel()
        silenceTimerJob = viewModelScope.launch {
            try {
                delay(noSpeechTimeoutMs)
                val active = _uiState.value.session.activeQuestion ?: return@launch
                if (active.index == questionIndex && canAcceptSpeechFor(active)) {
                    logQuiz("No-speech timeout on Q${active.index + 1} (${active.displayPrompt})")
                    silenceTimerJob = null
                    listeningQuestionIndex = null
                    val updated = engine.skipCurrentQuestion("(no answer)")
                    _uiState.update {
                        it.copy(
                            session = updated,
                            displayedQuestion = active,
                            turnPhase = OralQuizTurnPhase.WRONG_FEEDBACK,
                            isListening = false,
                            liveTranscript = "(no answer)",
                            statusHint = null,
                            correctionBanner = active.formattedEquation,
                        )
                    }
                    turnJob?.cancel()
                    turnJob = viewModelScope.launch {
                        asrEngine.stopListening()
                        ttsEngine.speak(active.spokenCorrection, "en")
                        delay(wrongFeedbackDelayMs)
                        advanceOrFinish(updated)
                    }
                }
            } catch (_: CancellationException) {
                // Timer cancelled when speech arrived or turn ended.
            }
        }
    }

    private fun schedulePostSpeechSilenceCommit(questionIndex: Int, snapshotText: String) {
        silenceTimerJob?.cancel()
        silenceTimerJob = viewModelScope.launch {
            try {
                delay(postSpeechSilenceMs)
                val current = _uiState.value
                val active = current.session.activeQuestion
                if (active != null && active.index == questionIndex && canAcceptSpeechFor(active)) {
                    silenceTimerJob = null
                    handleFinalTranscript(snapshotText)
                }
            } catch (_: CancellationException) {
                // Cancelled when ASR emits FinalText or newer PartialText.
            }
        }
    }

    private fun cancelTimers() {
        silenceTimerJob?.cancel()
        silenceTimerJob = null
    }

    override fun onCleared() {
        cancelTimers()
        startJob?.cancel()
        turnJob?.cancel()
        ttsEngine.stop()
        asrEngine.release()
        super.onCleared()
    }

    private fun logQuiz(message: String) {
        runCatching { android.util.Log.d(TAG, message) }
    }

    class Factory(
        private val minTable: Int,
        private val maxTable: Int,
        private val questionCount: Int,
        private val waitOnMistake: Boolean,
        private val profileId: Long,
        private val modelDirPath: String,
        private val asrEngine: AsrEngine,
        private val ttsEngine: TtsEngine,
        private val dataRepository: PracticeHistoryStore,
        private val noisyRoomFilter: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = RandomTableQuizViewModel(
            minTable = minTable,
            maxTable = maxTable,
            questionCount = questionCount,
            waitOnMistake = waitOnMistake,
            profileId = profileId,
            modelDirPath = modelDirPath,
            asrEngine = asrEngine,
            ttsEngine = ttsEngine,
            dataRepository = dataRepository,
            noisyRoomFilter = noisyRoomFilter,
        ) as T
    }

    private companion object {
        const val TAG = "BolBuddyQuiz"
        const val MAX_EMPTY_SPEECH_RETRIES = 2
        const val DEFAULT_CORRECT_DELAY_MS = 650L
        const val DEFAULT_WRONG_DELAY_MS = 450L
        const val DEFAULT_POST_TTS_COOLDOWN_MS = 550L
        const val DEFAULT_POST_SPEECH_SILENCE_MS = 2_000L
        const val DEFAULT_NO_SPEECH_TIMEOUT_MS = 9_000L
        const val MAX_SPEECH_TIMEOUT_EXTENSIONS = 2
        const val ASR_ERROR_RETRY_DELAY_MS = 200L
        const val RECONNECTING_MIC_HINT = "Reconnecting microphone…"
    }
}
