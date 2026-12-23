package com.bolbuddy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.StudyAnswerWordState
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizState
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.practice.OralQuizTurnPhase
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI snapshot for hands-free oral Q&A, Fill in the Blanks, and Word Meanings sessions.
 */
data class StudyQuizUiState(
    val isLoading: Boolean = true,
    val quiz: StudyQuizState? = null,
    val displayedItem: StudyQuizItem? = null,
    val displayedWordStates: List<StudyAnswerWordState> = emptyList(),
    val displayedWordAccuracyPercent: Int = 0,
    val turnPhase: OralQuizTurnPhase = OralQuizTurnPhase.IDLE,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val statusHint: String? = null,
    val correctionBanner: String? = null,
    val showAnswerHint: Boolean = false,
    val asrError: String? = null,
    val loadError: String? = null,
    val requiresHindiDownload: Boolean = false,
    val voicePackState: VoicePackState = VoicePackState(),
    val isSavedToHistory: Boolean = false,
    val isRetryMissedRun: Boolean = false,
)

/**
 * Coordinates [TtsEngine] spoken prompts (EN/HI), offline [AsrEngine] routing (`Parakeet` vs
 * `IndicConformer`), word-by-word `%` live grading, Wait-on-Mistake, `Retry Missed Only`,
 * and Room persistence for Study Q&A / Blanks / Word Meanings sessions.
 */
class StudyQuizViewModel(
    private val topicId: Long,
    private val filterType: StudyQuestionType? = null,
    private val waitOnMistake: Boolean,
    private val profileId: Long,
    private val asrEngine: AsrEngine,
    private val ttsEngine: TtsEngine,
    private val studyStore: StudyContentStore,
    private val voicePackStateFlow: StateFlow<VoicePackState>,
    private val noisyRoomFilter: Boolean = false,
    private val onRequestHindiDownload: () -> Unit = {},
    private val onCancelHindiDownload: () -> Unit = {},
    private val initialItems: List<StudyQuizItem>? = null,
    private val initialSubjectName: String = "Study",
    private val initialChapterTitle: String = "Chapter",
    private val correctFeedbackDelayMs: Long = DEFAULT_CORRECT_DELAY_MS,
    private val wrongFeedbackDelayMs: Long = DEFAULT_WRONG_DELAY_MS,
    private val postTtsCooldownMs: Long = DEFAULT_POST_TTS_COOLDOWN_MS,
    private val postSpeechSilenceMs: Long = DEFAULT_POST_SPEECH_SILENCE_MS,
    private val noSpeechTimeoutMs: Long = DEFAULT_NO_SPEECH_TIMEOUT_MS,
) : ViewModel() {

    private var subjectName: String = initialSubjectName
    private var chapterTitle: String = initialChapterTitle
    private var allChapterItems: List<StudyQuizItem> = emptyList()
    private var engine: StudyQuizEngine? = null

    private var startJob: Job? = null
    private var turnJob: Job? = null
    private var silenceTimerJob: Job? = null
    private var lastPartialText: String = ""
    private val accumulatedQaChunks = mutableListOf<String>()
    private var listeningQuestionIndex: Int? = null
    private var emptySpeechRetries: Int = 0
    private var asrErrorRetryUsedForTurn: Boolean = false
    private var speechTimeoutExtensionsUsed: Int = 0
    private val checkedLanguages = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(StudyQuizUiState(voicePackState = voicePackStateFlow.value))
    val uiState: StateFlow<StudyQuizUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            loadSessionItems()
        }
        viewModelScope.launch {
            voicePackStateFlow.collect { packState ->
                val wasBlockedForHindi = _uiState.value.requiresHindiDownload
                val currentItem = _uiState.value.displayedItem ?: engine?.currentState()?.activeItem
                val needsHindiNow = currentItem?.languageTag == PoemTextNormalizer.LANG_HINDI &&
                    packState.modelDirForLanguage(PoemTextNormalizer.LANG_HINDI) == null
                _uiState.update {
                    it.copy(
                        voicePackState = packState,
                        requiresHindiDownload = needsHindiNow,
                    )
                }
                if (wasBlockedForHindi && !needsHindiNow && _uiState.value.turnPhase == OralQuizTurnPhase.IDLE) {
                    launchTurnForActiveItem()
                }
            }
        }
        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> _uiState.update {
                        it.copy(
                            isListening = true,
                            asrError = null,
                            statusHint = if (it.statusHint == RECONNECTING_MIC_HINT) null else it.statusHint,
                        )
                    }
                    AsrEvent.SpeechActivity -> handleSpeechActivity()
                    is AsrEvent.Amplitude -> _uiState.update { it.copy(micAmplitude = event.level) }
                    is AsrEvent.PartialText -> handlePartialTranscript(event.text)
                    is AsrEvent.FinalText -> handleFinalTranscript(event.text)
                    AsrEvent.UnrecognizedSpeech -> handleUnrecognizedSpeech()
                    is AsrEvent.Error -> handleAsrError(event.message)
                    AsrEvent.Stopped -> _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
                }
            }
        }
    }

    private suspend fun loadSessionItems() {
        val items = initialItems ?: run {
            val topic = studyStore.getTopicById(topicId)
            val subjects = studyStore.getSubjectsForProfile(profileId)
            val subject = topic?.let { t -> subjects.firstOrNull { it.id == t.subjectId } }
            subjectName = subject?.name ?: "Study"
            chapterTitle = topic?.title ?: "Chapter"
            studyStore.getStudyQuestionsForTopic(topicId, filterType).mapIndexed { idx, entity ->
                StudyQuizItem(
                    id = entity.id,
                    index = idx,
                    type = StudyQuestionType.fromStorage(entity.questionType),
                    promptText = entity.promptText,
                    expectedAnswer = entity.answerText,
                    languageTag = entity.languageTag,
                )
            }
        }

        if (items.isEmpty()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    loadError = "No questions saved in this chapter yet.",
                )
            }
            return
        }

        allChapterItems = items
        val created = StudyQuizEngine(
            subjectName = subjectName,
            chapterTitle = chapterTitle,
            waitOnMistake = waitOnMistake,
            items = items,
        )
        engine = created
        val state = created.currentState()
        val firstItem = state.activeItem
        val needsHindi = firstItem?.languageTag == PoemTextNormalizer.LANG_HINDI &&
            voicePackStateFlow.value.modelDirForLanguage(PoemTextNormalizer.LANG_HINDI) == null
        _uiState.update {
            it.copy(
                isLoading = false,
                quiz = state,
                displayedItem = firstItem,
                displayedWordStates = state.activeAnswerWords,
                displayedWordAccuracyPercent = 0,
                requiresHindiDownload = needsHindi,
                loadError = null,
            )
        }
    }

    /** Starts or resumes the quiz loop once microphone permission is granted. */
    fun startOrResumeQuiz() {
        val current = _uiState.value
        if (current.isLoading || current.loadError != null) return
        if (current.quiz?.isFinished == true) return
        if (current.turnPhase != OralQuizTurnPhase.IDLE) return
        if (startJob?.isActive == true) return

        startJob = viewModelScope.launch {
            val activeEngine = engine ?: return@launch
            val active = activeEngine.currentState().activeItem ?: return@launch
            ensureTtsAvailability(active.languageTag)
            if (_uiState.value.turnPhase == OralQuizTurnPhase.IDLE && !_uiState.value.requiresHindiDownload) {
                launchTurnForActiveItem()
            }
        }
    }

    /** Pauses active speech/audio cleanly on lifecycle backgrounding. */
    fun pauseAudio() {
        cancelTimers()
        listeningQuestionIndex = null
        startJob?.cancel()
        startJob = null
        turnJob?.cancel()
        turnJob = null
        ttsEngine.stop()
        if (_uiState.value.quiz?.isFinished != true) {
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

    fun repeatPrompt() {
        if (_uiState.value.quiz?.isFinished == true) return
        cancelTimers()
        listeningQuestionIndex = null
        launchTurnForActiveItem()
    }

    fun toggleAnswerHint() {
        _uiState.update { it.copy(showAnswerHint = !it.showAnswerHint) }
    }

    fun submitManualDone() {
        val active = engine?.currentState()?.activeItem ?: return
        if (!canAcceptSpeechFor(active)) return
        val candidate = if (active.type == StudyQuestionType.QA) {
            mergeQaTranscript(lastPartialText)
        } else {
            lastPartialText.ifBlank { _uiState.value.liveTranscript }.trim()
        }
        if (candidate.isNotEmpty()) {
            finalizeAttempt(candidate)
        }
    }

    fun skipQuestion() {
        val activeEngine = engine ?: return
        val active = activeEngine.currentState().activeItem ?: return
        if (_uiState.value.quiz?.isFinished == true) return

        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        ttsEngine.stop()
        val updated = activeEngine.skipCurrentItem("(skipped)")
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedItem = active,
                displayedWordStates = it.displayedWordStates,
                displayedWordAccuracyPercent = it.displayedWordAccuracyPercent,
                turnPhase = OralQuizTurnPhase.WRONG_FEEDBACK,
                isListening = false,
                liveTranscript = "(skipped)",
                statusHint = null,
                correctionBanner = active.correctionDisplay,
            )
        }
        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            ttsEngine.speak(active.spokenCorrection, active.languageTag)
            delay(wrongFeedbackDelayMs)
            advanceOrFinish(updated)
        }
    }

    fun finishSession() {
        if (_uiState.value.quiz?.isFinished == true) return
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

    fun retryMissedOnly() {
        val missed = _uiState.value.quiz?.summary?.missedItems.orEmpty()
        if (missed.isEmpty()) {
            practiceAgain()
            return
        }
        restartWithItems(items = missed, isRetryMissed = true)
    }

    fun practiceAgain() {
        if (allChapterItems.isEmpty()) return
        restartWithItems(items = allChapterItems, isRetryMissed = false)
    }

    fun downloadHindiPack() = onRequestHindiDownload()
    fun cancelHindiDownload() = onCancelHindiDownload()

    fun submitTranscriptForTest(transcript: String, isFinal: Boolean = true) {
        if (isFinal) handleFinalTranscript(transcript) else handlePartialTranscript(transcript)
    }

    private fun restartWithItems(items: List<StudyQuizItem>, isRetryMissed: Boolean) {
        cancelTimers()
        listeningQuestionIndex = null
        startJob?.cancel()
        startJob = null
        turnJob?.cancel()
        turnJob = null
        ttsEngine.stop()
        viewModelScope.launch {
            asrEngine.stopListening()
            val freshEngine = StudyQuizEngine(
                subjectName = subjectName,
                chapterTitle = chapterTitle,
                waitOnMistake = waitOnMistake,
                items = items,
            )
            engine = freshEngine
            clearAccumulatedSpeechState()
            emptySpeechRetries = 0
            asrErrorRetryUsedForTurn = false
            speechTimeoutExtensionsUsed = 0
            val state = freshEngine.currentState()
            val firstItem = state.activeItem
            val needsHindi = firstItem?.languageTag == PoemTextNormalizer.LANG_HINDI &&
                voicePackStateFlow.value.modelDirForLanguage(PoemTextNormalizer.LANG_HINDI) == null
            _uiState.update {
                StudyQuizUiState(
                    isLoading = false,
                    quiz = state,
                    displayedItem = firstItem,
                    displayedWordStates = state.activeAnswerWords,
                    requiresHindiDownload = needsHindi,
                    voicePackState = voicePackStateFlow.value,
                    isRetryMissedRun = isRetryMissed,
                )
            }
            if (!needsHindi) {
                launchTurnForActiveItem()
            }
        }
    }

    private fun launchTurnForActiveItem(isRetrySameQuestion: Boolean = false) {
        val activeEngine = engine ?: return
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val active = activeEngine.currentState().activeItem
        if (active == null) {
            turnJob = viewModelScope.launch { finishSessionInternal() }
            return
        }

        val modelDir = voicePackStateFlow.value.modelDirForLanguage(active.languageTag)
        if (modelDir == null) {
            val isHindi = active.languageTag == PoemTextNormalizer.LANG_HINDI
            _uiState.update {
                it.copy(
                    displayedItem = active,
                    turnPhase = OralQuizTurnPhase.IDLE,
                    isListening = false,
                    requiresHindiDownload = isHindi,
                    asrError = if (!isHindi) "Offline speech model missing. Please complete setup." else null,
                )
            }
            return
        }

        if (!isRetrySameQuestion) {
            emptySpeechRetries = 0
        }
        clearAccumulatedSpeechState()
        asrErrorRetryUsedForTurn = false
        speechTimeoutExtensionsUsed = 0
        val currentState = activeEngine.currentState()
        _uiState.update {
            it.copy(
                quiz = currentState,
                displayedItem = active,
                displayedWordStates = currentState.activeAnswerWords,
                displayedWordAccuracyPercent = 0,
                turnPhase = OralQuizTurnPhase.SPEAKING_PROMPT,
                isListening = false,
                liveTranscript = "",
                statusHint = null,
                correctionBanner = if (isRetrySameQuestion) it.correctionBanner else null,
                showAnswerHint = false,
                asrError = null,
                requiresHindiDownload = false,
            )
        }

        turnJob = viewModelScope.launch {
            ensureTtsAvailability(active.languageTag)
            asrEngine.stopListening()

            val promptText = if (isRetrySameQuestion) {
                if (active.languageTag == PoemTextNormalizer.LANG_HINDI) {
                    "फिर से कोशिश करें। ${active.spokenPrompt}"
                } else {
                    "Not quite, try again. ${active.spokenPrompt}"
                }
            } else {
                active.spokenPrompt
            }
            ttsEngine.speak(promptText, active.languageTag)

            if (postTtsCooldownMs > 0L) delay(postTtsCooldownMs)

            if (activeEngine.currentState().isFinished || activeEngine.currentState().activeItem?.index != active.index) {
                return@launch
            }
            listeningQuestionIndex = active.index
            _uiState.update {
                it.copy(
                    displayedItem = active,
                    turnPhase = OralQuizTurnPhase.LISTENING,
                    liveTranscript = "",
                    statusHint = null,
                )
            }
            logStudy("Listening Q${active.index + 1} (${active.type.name}): ${active.promptText}")
            asrEngine.startListening(buildAsrConfig(active, modelDir))
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun buildAsrConfig(active: StudyQuizItem, modelDir: String): AsrConfig {
        return if (active.type == StudyQuestionType.QA) {
            AsrConfig(
                modelDirPath = modelDir,
                languageCode = active.languageTag,
                enableAec = false,
                noisyRoomFilter = noisyRoomFilter,
                silenceCommitShortSec = QA_SILENCE_COMMIT_SHORT_SEC,
                silenceCommitLongSec = QA_SILENCE_COMMIT_LONG_SEC,
                maxUtteranceSec = QA_MAX_UTTERANCE_SEC,
            )
        } else {
            AsrConfig(
                modelDirPath = modelDir,
                languageCode = active.languageTag,
                enableAec = false,
                noisyRoomFilter = noisyRoomFilter,
            )
        }
    }

    private fun clearAccumulatedSpeechState() {
        lastPartialText = ""
        accumulatedQaChunks.clear()
    }

    private fun mergeQaTranscript(vararg parts: String): String =
        (accumulatedQaChunks + parts.toList())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private suspend fun ensureTtsAvailability(languageTag: String) {
        if (checkedLanguages.add(languageTag)) {
            runCatching { ttsEngine.checkAvailability(languageTag) }.getOrDefault(TtsVoiceAvailability.READY)
        }
    }

    private fun canAcceptSpeechFor(item: StudyQuizItem): Boolean {
        val current = _uiState.value
        return current.turnPhase == OralQuizTurnPhase.LISTENING &&
            current.quiz?.isFinished != true &&
            listeningQuestionIndex == item.index
    }

    private fun handlePartialTranscript(text: String) {
        val activeEngine = engine ?: return
        val beforeState = activeEngine.currentState()
        val active = beforeState.activeItem ?: return
        if (!canAcceptSpeechFor(active)) return

        lastPartialText = text
        val candidateText = if (active.type == StudyQuestionType.QA) {
            mergeQaTranscript(text)
        } else {
            text
        }
        val updated = activeEngine.onTranscript(candidateText, isFinal = false)
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedWordStates = if (updated.currentIndex > beforeState.currentIndex) {
                    active.expectedAnswer.trim().split(Regex("""\s+""")).filter { w -> w.isNotEmpty() }
                        .mapIndexed { idx, w -> StudyAnswerWordState(idx, w, matched = true) }
                } else {
                    updated.activeAnswerWords
                },
                displayedWordAccuracyPercent = updated.currentWordAccuracyPercent,
                liveTranscript = candidateText,
                statusHint = if (active.type == StudyQuestionType.QA && accumulatedQaChunks.isNotEmpty() && text.isBlank()) {
                    KEEP_GOING_HINT
                } else {
                    null
                },
            )
        }

        if (updated.currentIndex > beforeState.currentIndex && updated.feedbackSignal == FeedbackSignal.GREEN) {
            onQuestionMatched(active, updated)
        } else if (candidateText.isNotBlank()) {
            schedulePostSpeechSilenceCommit(active, candidateText, fromPartial = true)
        }
    }

    private fun handleFinalTranscript(text: String) {
        val activeEngine = engine ?: return
        val beforeState = activeEngine.currentState()
        val active = beforeState.activeItem ?: return
        if (!canAcceptSpeechFor(active)) return

        if (active.type != StudyQuestionType.QA) {
            finalizeAttempt(text)
            return
        }

        // Q&A sentences frequently contain thinking/breathing pauses that cause ASR to emit
        // intermediate FinalText chunks; accumulate them across pauses instead of marking wrong early.
        cancelTimers()
        val trimmedChunk = text.trim()
        if (trimmedChunk.isNotEmpty()) {
            accumulatedQaChunks.add(trimmedChunk)
        }
        lastPartialText = ""
        val combined = mergeQaTranscript()
        if (combined.isBlank()) {
            scheduleNoSpeechTimeout(active.index)
            return
        }

        val updated = activeEngine.onTranscript(combined, isFinal = false)
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedWordStates = if (updated.currentIndex > beforeState.currentIndex) {
                    active.expectedAnswer.trim().split(Regex("""\s+""")).filter { w -> w.isNotEmpty() }
                        .mapIndexed { idx, w -> StudyAnswerWordState(idx, w, matched = true) }
                } else {
                    updated.activeAnswerWords
                },
                displayedWordAccuracyPercent = updated.currentWordAccuracyPercent,
                liveTranscript = combined,
                statusHint = KEEP_GOING_HINT,
            )
        }

        if (updated.currentIndex > beforeState.currentIndex && updated.feedbackSignal == FeedbackSignal.GREEN) {
            onQuestionMatched(active, updated)
        } else {
            schedulePostSpeechSilenceCommit(active, combined, fromPartial = false)
        }
    }

    private fun finalizeAttempt(text: String) {
        val activeEngine = engine ?: return
        val beforeState = activeEngine.currentState()
        val active = beforeState.activeItem ?: return
        if (!canAcceptSpeechFor(active)) return

        cancelTimers()
        val updated = activeEngine.onTranscript(text, isFinal = true)
        _uiState.update {
            it.copy(
                quiz = updated,
                liveTranscript = text,
                statusHint = null,
            )
        }

        when {
            updated.currentIndex > beforeState.currentIndex && updated.feedbackSignal == FeedbackSignal.GREEN -> {
                onQuestionMatched(active, updated)
            }
            updated.redFlashCount > beforeState.redFlashCount -> {
                onQuestionWrong(active, updated)
            }
            else -> {
                scheduleNoSpeechTimeout(active.index)
            }
        }
    }

    private fun handleAsrError(message: String) {
        val current = _uiState.value
        val active = engine?.currentState()?.activeItem
        val modelDir = active?.let { voicePackStateFlow.value.modelDirForLanguage(it.languageTag) }
        if (current.turnPhase == OralQuizTurnPhase.LISTENING &&
            active != null &&
            modelDir != null &&
            canAcceptSpeechFor(active) &&
            !asrErrorRetryUsedForTurn
        ) {
            asrErrorRetryUsedForTurn = true
            _uiState.update { it.copy(isListening = false, statusHint = RECONNECTING_MIC_HINT) }
            turnJob?.cancel()
            turnJob = viewModelScope.launch {
                asrEngine.stopListening()
                delay(ASR_ERROR_RETRY_DELAY_MS)
                val latestActive = engine?.currentState()?.activeItem
                if (latestActive?.index == active.index && canAcceptSpeechFor(latestActive)) {
                    asrEngine.startListening(buildAsrConfig(latestActive, modelDir))
                    scheduleNoSpeechTimeout(latestActive.index)
                }
            }
            return
        }
        _uiState.update { it.copy(isListening = false, asrError = message) }
    }

    private fun handleUnrecognizedSpeech() {
        val activeEngine = engine ?: return
        val active = activeEngine.currentState().activeItem ?: return
        if (!canAcceptSpeechFor(active)) return

        // Never discard an in-progress multi-chunk Q&A answer on a brief unrecognized breath burst.
        if (active.type == StudyQuestionType.QA && accumulatedQaChunks.isNotEmpty()) {
            val combined = mergeQaTranscript(lastPartialText)
            if (combined.isNotBlank()) {
                _uiState.update {
                    it.copy(
                        liveTranscript = combined,
                        statusHint = KEEP_GOING_HINT,
                    )
                }
                schedulePostSpeechSilenceCommit(active, combined, fromPartial = false)
                return
            }
        }

        cancelTimers()
        emptySpeechRetries += 1
        if (emptySpeechRetries == 2) {
            listeningQuestionIndex = null
            turnJob?.cancel()
            val modelDir = voicePackStateFlow.value.modelDirForLanguage(active.languageTag) ?: return
            _uiState.update {
                it.copy(
                    displayedItem = active,
                    turnPhase = OralQuizTurnPhase.SPEAKING_PROMPT,
                    isListening = false,
                    statusHint = "Didn't catch that — say your answer clearly",
                )
            }
            turnJob = viewModelScope.launch {
                asrEngine.stopListening()
                val retrySpeak = if (active.languageTag == PoemTextNormalizer.LANG_HINDI) {
                    "आवाज़ साफ नहीं आई। फिर से बोलें।"
                } else {
                    "Didn't catch that. Try again."
                }
                ttsEngine.speak(retrySpeak, active.languageTag)
                if (postTtsCooldownMs > 0L) delay(postTtsCooldownMs)
                if (activeEngine.currentState().isFinished || activeEngine.currentState().activeItem?.index != active.index) {
                    return@launch
                }
                listeningQuestionIndex = active.index
                _uiState.update {
                    it.copy(
                        displayedItem = active,
                        turnPhase = OralQuizTurnPhase.LISTENING,
                        liveTranscript = "",
                    )
                }
                logStudy("Listening Q${active.index + 1} (${active.type.name}): ${active.promptText}")
            asrEngine.startListening(buildAsrConfig(active, modelDir))
                scheduleNoSpeechTimeout(active.index)
            }
        } else {
            _uiState.update {
                it.copy(statusHint = "Didn't catch that — speak a bit louder")
            }
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun onQuestionMatched(matchedItem: StudyQuizItem, updated: StudyQuizState) {
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val fullWords = matchedItem.expectedAnswer.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            .mapIndexed { idx, w -> StudyAnswerWordState(idx, w, matched = true) }
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedItem = matchedItem,
                displayedWordStates = fullWords,
                displayedWordAccuracyPercent = updated.currentWordAccuracyPercent,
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

    private fun onQuestionWrong(failedItem: StudyQuizItem, updated: StudyQuizState) {
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val score = updated.items.getOrNull(failedItem.index)?.lastAccuracyPercent ?: updated.currentWordAccuracyPercent
        val banner = if (waitOnMistake) {
            "Score: $score% — Try again!"
        } else {
            failedItem.correctionDisplay
        }
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedItem = failedItem,
                displayedWordAccuracyPercent = score,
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
                launchTurnForActiveItem(isRetrySameQuestion = true)
            } else {
                ttsEngine.speak(failedItem.spokenCorrection, failedItem.languageTag)
                delay(wrongFeedbackDelayMs)
                advanceOrFinish(updated)
            }
        }
    }

    private suspend fun advanceOrFinish(updated: StudyQuizState) {
        // Detach completed turnJob reference before starting next turn so launchTurnForActiveItem
        // never cancels the coroutine executing this transition.
        turnJob = null
        if (updated.activeItem == null) {
            finishSessionInternal()
        } else {
            launchTurnForActiveItem()
        }
    }

    private suspend fun finishSessionInternal() {
        listeningQuestionIndex = null
        val activeEngine = engine ?: return
        val finished = activeEngine.finish()
        _uiState.update {
            it.copy(
                quiz = finished,
                displayedItem = null,
                turnPhase = OralQuizTurnPhase.FINISHED,
                isListening = false,
                micAmplitude = 0f,
                statusHint = null,
                correctionBanner = null,
            )
        }
        val summary = finished.summary
        if (summary != null && !_uiState.value.isSavedToHistory) {
            runCatching {
                studyStore.saveStudySummary(
                    profileId = profileId,
                    summary = summary,
                    topicId = topicId.takeIf { it > 0L },
                )
            }
            _uiState.update { it.copy(isSavedToHistory = true) }
        }
    }

    private fun handleSpeechActivity() {
        val active = engine?.currentState()?.activeItem ?: return
        if (!canAcceptSpeechFor(active)) return
        val activeSnapshot = if (active.type == StudyQuestionType.QA) {
            mergeQaTranscript(lastPartialText)
        } else {
            lastPartialText.trim()
        }
        if (activeSnapshot.isNotBlank()) {
            schedulePostSpeechSilenceCommit(
                item = active,
                snapshotText = activeSnapshot,
                fromPartial = lastPartialText.isNotBlank(),
            )
        } else if (speechTimeoutExtensionsUsed < MAX_SPEECH_TIMEOUT_EXTENSIONS) {
            speechTimeoutExtensionsUsed++
            scheduleNoSpeechTimeout(active.index)
        }
    }

    private fun scheduleNoSpeechTimeout(questionIndex: Int) {
        val currentItem = engine?.currentState()?.activeItem ?: return
        val effectiveTimeoutMs = if (
            currentItem.type == StudyQuestionType.QA &&
            noSpeechTimeoutMs == DEFAULT_NO_SPEECH_TIMEOUT_MS
        ) {
            DEFAULT_QA_NO_SPEECH_TIMEOUT_MS
        } else {
            noSpeechTimeoutMs
        }
        silenceTimerJob?.cancel()
        silenceTimerJob = viewModelScope.launch {
            try {
                delay(effectiveTimeoutMs)
                val activeEngine = engine ?: return@launch
                val active = activeEngine.currentState().activeItem ?: return@launch
                if (active.index == questionIndex && canAcceptSpeechFor(active)) {
                    logStudy("No-speech timeout on Q${active.index + 1} (${active.promptText})")
                    silenceTimerJob = null
                    listeningQuestionIndex = null
                    val candidate = mergeQaTranscript(lastPartialText)
                    if (active.type == StudyQuestionType.QA && candidate.isNotEmpty()) {
                        // Do not discard partial spoken words if overall turn timer expires; score them normally.
                        val scored = activeEngine.onTranscript(candidate, isFinal = true)
                        if (scored.currentIndex > questionIndex && scored.feedbackSignal == FeedbackSignal.GREEN) {
                            onQuestionMatched(active, scored)
                        } else {
                            onQuestionWrong(active, scored)
                        }
                        return@launch
                    }
                    val updated = activeEngine.skipCurrentItem("(no answer)")
                    _uiState.update {
                        it.copy(
                            quiz = updated,
                            displayedItem = active,
                            turnPhase = OralQuizTurnPhase.WRONG_FEEDBACK,
                            isListening = false,
                            liveTranscript = "(no answer)",
                            statusHint = null,
                            correctionBanner = active.correctionDisplay,
                        )
                    }
                    turnJob?.cancel()
                    turnJob = viewModelScope.launch {
                        asrEngine.stopListening()
                        ttsEngine.speak(active.spokenCorrection, active.languageTag)
                        delay(wrongFeedbackDelayMs)
                        advanceOrFinish(updated)
                    }
                }
            } catch (_: CancellationException) {
                // Cancelled when speech or transition occurred.
            }
        }
    }

    private fun resolvePostSpeechSilenceDelayMs(item: StudyQuizItem, fromPartial: Boolean): Long {
        if (item.type != StudyQuestionType.QA) return postSpeechSilenceMs
        if (postSpeechSilenceMs != DEFAULT_POST_SPEECH_SILENCE_MS) return postSpeechSilenceMs
        return if (fromPartial) DEFAULT_QA_PARTIAL_SILENCE_MS else DEFAULT_QA_CHUNK_PAUSE_MS
    }

    private fun schedulePostSpeechSilenceCommit(
        item: StudyQuizItem,
        snapshotText: String,
        fromPartial: Boolean,
    ) {
        val delayMs = resolvePostSpeechSilenceDelayMs(item, fromPartial)
        silenceTimerJob?.cancel()
        silenceTimerJob = viewModelScope.launch {
            try {
                delay(delayMs)
                val active = engine?.currentState()?.activeItem ?: return@launch
                if (active.index == item.index && canAcceptSpeechFor(active)) {
                    silenceTimerJob = null
                    finalizeAttempt(snapshotText)
                }
            } catch (_: CancellationException) {
                // Cancelled on FinalText or newer PartialText.
            }
        }
    }

    private fun cancelTimers() {
        silenceTimerJob?.cancel()
        silenceTimerJob = null
    }

    private fun logStudy(message: String) {
        runCatching { android.util.Log.d(TAG, message) }
    }

    override fun onCleared() {
        cancelTimers()
        startJob?.cancel()
        turnJob?.cancel()
        ttsEngine.stop()
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val topicId: Long,
        private val filterType: StudyQuestionType?,
        private val waitOnMistake: Boolean,
        private val profileId: Long,
        private val asrEngine: AsrEngine,
        private val ttsEngine: TtsEngine,
        private val studyStore: StudyContentStore,
        private val voicePackStateFlow: StateFlow<VoicePackState>,
        private val noisyRoomFilter: Boolean = false,
        private val onRequestHindiDownload: () -> Unit = {},
        private val onCancelHindiDownload: () -> Unit = {},
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StudyQuizViewModel(
            topicId = topicId,
            filterType = filterType,
            waitOnMistake = waitOnMistake,
            profileId = profileId,
            asrEngine = asrEngine,
            ttsEngine = ttsEngine,
            studyStore = studyStore,
            voicePackStateFlow = voicePackStateFlow,
            noisyRoomFilter = noisyRoomFilter,
            onRequestHindiDownload = onRequestHindiDownload,
            onCancelHindiDownload = onCancelHindiDownload,
        ) as T
    }

    private companion object {
        const val TAG = "BolBuddyStudy"
        const val DEFAULT_CORRECT_DELAY_MS = 650L
        const val DEFAULT_WRONG_DELAY_MS = 450L
        const val DEFAULT_POST_TTS_COOLDOWN_MS = 550L
        const val DEFAULT_POST_SPEECH_SILENCE_MS = 2_000L
        const val DEFAULT_QA_PARTIAL_SILENCE_MS = 4_500L
        const val DEFAULT_QA_CHUNK_PAUSE_MS = 4_000L
        const val DEFAULT_NO_SPEECH_TIMEOUT_MS = 12_000L
        const val DEFAULT_QA_NO_SPEECH_TIMEOUT_MS = 18_000L
        const val MAX_SPEECH_TIMEOUT_EXTENSIONS = 2
        const val ASR_ERROR_RETRY_DELAY_MS = 200L
        const val QA_SILENCE_COMMIT_SHORT_SEC = 1.6f
        const val QA_SILENCE_COMMIT_LONG_SEC = 1.1f
        const val QA_MAX_UTTERANCE_SEC = 12.0f
        const val KEEP_GOING_HINT = "Keep going… or tap Done"
        const val RECONNECTING_MIC_HINT = "Reconnecting microphone…"
    }
}
