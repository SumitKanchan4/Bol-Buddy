package com.bolbuddy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.toQuizItem
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.QuizQuestionStatus
import com.bolbuddy.core.domain.StudyAnswerWordState
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizState
import com.bolbuddy.core.domain.TimesTableQuestions
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whose turn it is while questions are asked and answered aloud. */
enum class OralQuizTurnPhase {
    IDLE,
    SPEAKING_PROMPT,
    LISTENING,
    CORRECT_FEEDBACK,
    WRONG_FEEDBACK,
    FINISHED,
}

/** What the child should know while a question is open. */
enum class QuizHint { KEEP_GOING, NOT_HEARD, RECONNECTING }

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
    val hint: QuizHint? = null,
    val showAnswerHint: Boolean = false,
    val hasMicProblem: Boolean = false,
    val isEmpty: Boolean = false,
    val requiresHindiDownload: Boolean = false,
    val voicePackState: VoicePackState = VoicePackState(),
    val isSavedToHistory: Boolean = false,
    val isRetryMissedRun: Boolean = false,
) {
    /** The answer to [displayedItem] is known and stays on the page. */
    val hasResult: Boolean
        get() = turnPhase == OralQuizTurnPhase.CORRECT_FEEDBACK || turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK
}

/**
 * Coordinates [TtsEngine] spoken prompts (EN/HI), offline [AsrEngine] routing (`Parakeet` vs
 * `IndicConformer`), word-by-word `%` live grading, Wait-on-Mistake, `Retry Missed Only`,
 * and Room persistence for Q&A, blanks, word meanings and tables in any order.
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
    /** Asks only this question of the chapter. */
    private val onlyQuestionId: Long? = null,
    /** Asks questions from every chapter of this subject, in place of one chapter. */
    private val mixSubjectId: Long? = null,
    /** Only from this book of the subject. */
    private val mixBookId: Long? = null,
    private val mixTitle: String = "",
    /** Asks sums from these tables in any order, in place of a chapter. */
    private val tables: IntRange? = null,
    /** Ends the practice when the planned time is over. Practising again after that has no end. */
    private var lessonTime: LessonTime? = null,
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
                            hasMicProblem = false,
                            hint = it.hint.takeIf { hint -> hint != QuizHint.RECONNECTING },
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
        if (tables != null) chapterTitle = TimesTableQuestions.label(tables)
        val items = initialItems ?: tables?.let { TimesTableQuestions.shuffled(it, MIXED_QUESTION_COUNT) } ?: run {
            val topic = if (mixSubjectId == null) studyStore.getChapter(topicId) else null
            val subjectId = mixSubjectId ?: topic?.subjectId
            subjectName = studyStore.getSubjectsForProfile(profileId).firstOrNull { it.id == subjectId }?.name ?: "Study"
            chapterTitle = topic?.title ?: mixTitle.ifEmpty { "Chapter" }
            val questions = if (mixSubjectId == null) {
                val inChapter = if (lessonTime == null) {
                    studyStore.getStudyQuestionsForTopic(topicId, filterType)
                } else {
                    studyStore.getWeakestQuestionsFirst(topicId, filterType)
                }
                inChapter.filter { onlyQuestionId == null || it.id == onlyQuestionId }
            } else {
                studyStore.getMixedQuestions(mixSubjectId, mixBookId, MIXED_QUESTION_COUNT)
            }
            questions.filter { it.questionType != StudyQuestionType.DICTATION.name }.mapIndexed { idx, entity -> entity.toQuizItem(idx) }
        }

        if (items.isEmpty()) {
            _uiState.update { it.copy(isLoading = false, isEmpty = true) }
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
            )
        }
    }

    /** Starts or resumes the quiz loop once microphone permission is granted. */
    fun startOrResumeQuiz() {
        val current = _uiState.value
        if (current.isLoading || current.isEmpty) return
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
                    turnPhase = if (it.hasResult) it.turnPhase else OralQuizTurnPhase.IDLE,
                    isListening = false,
                    micAmplitude = 0f,
                    hint = null,
                )
            }
        }
        viewModelScope.launch { asrEngine.stopListening() }
    }

    /** Says the question once more, or the right answer when it is already on the page. */
    fun repeatPrompt() {
        val current = _uiState.value
        if (current.quiz?.isFinished == true) return
        val item = current.displayedItem
        if (current.hasResult && item != null) {
            turnJob?.cancel()
            ttsEngine.stop()
            turnJob = viewModelScope.launch { ttsEngine.speak(item.spokenCorrection, item.languageTag) }
        } else {
            launchTurnForActiveItem()
        }
    }

    /** The big microphone: ends an answer that is going on, or starts listening at once. */
    fun onMicTapped() {
        when (_uiState.value.turnPhase) {
            OralQuizTurnPhase.LISTENING -> submitManualDone()
            OralQuizTurnPhase.SPEAKING_PROMPT, OralQuizTurnPhase.IDLE -> {
                ttsEngine.stop()
                launchTurnForActiveItem(speakPrompt = false)
            }
            else -> Unit
        }
    }

    /** Lets the child answer the question on the page once more. */
    fun sayAgain() {
        val item = _uiState.value.displayedItem
        if (!_uiState.value.hasResult || item == null) return
        engine?.askAgain(item.index)
        ttsEngine.stop()
        launchTurnForActiveItem(speakPrompt = false)
    }

    fun nextQuestion() {
        if (!_uiState.value.hasResult) return
        turnJob?.cancel()
        ttsEngine.stop()
        viewModelScope.launch { advanceOrFinish() }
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

        ttsEngine.stop()
        val updated = activeEngine.skipCurrentItem()
        if (active.status == QuizQuestionStatus.PENDING) {
            showResult(active.index, updated)
        } else {
            turnJob?.cancel()
            viewModelScope.launch { advanceOrFinish() }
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
        val items = tables?.let { TimesTableQuestions.shuffled(it, MIXED_QUESTION_COUNT) } ?: allChapterItems
        restartWithItems(items = items, isRetryMissed = false)
    }

    fun downloadHindiPack() = onRequestHindiDownload()
    fun cancelHindiDownload() = onCancelHindiDownload()

    fun submitTranscriptForTest(transcript: String, isFinal: Boolean = true) {
        if (isFinal) handleFinalTranscript(transcript) else handlePartialTranscript(transcript)
    }

    private fun restartWithItems(items: List<StudyQuizItem>, isRetryMissed: Boolean) {
        lessonTime = null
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

    private fun launchTurnForActiveItem(isRetrySameQuestion: Boolean = false, speakPrompt: Boolean = true) {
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
                    hasMicProblem = !isHindi,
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
                turnPhase = if (speakPrompt) OralQuizTurnPhase.SPEAKING_PROMPT else OralQuizTurnPhase.IDLE,
                isListening = false,
                liveTranscript = "",
                hint = null,
                showAnswerHint = false,
                hasMicProblem = false,
                requiresHindiDownload = false,
            )
        }

        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            if (speakPrompt) {
                ensureTtsAvailability(active.languageTag)
                ttsEngine.speak(if (isRetrySameQuestion) active.spokenRetryPrompt else active.spokenPrompt, active.languageTag)
                if (postTtsCooldownMs > 0L) delay(postTtsCooldownMs)
            }

            if (activeEngine.currentState().isFinished || activeEngine.currentState().activeItem?.index != active.index) {
                return@launch
            }
            listeningQuestionIndex = active.index
            _uiState.update {
                it.copy(
                    displayedItem = active,
                    turnPhase = OralQuizTurnPhase.LISTENING,
                    liveTranscript = "",
                    hint = null,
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
                displayedWordStates = updated.activeAnswerWords,
                displayedWordAccuracyPercent = updated.currentWordAccuracyPercent,
                liveTranscript = candidateText,
                hint = QuizHint.KEEP_GOING.takeIf {
                    active.type == StudyQuestionType.QA && accumulatedQaChunks.isNotEmpty() && text.isBlank()
                },
            )
        }

        if (updated.currentIndex > beforeState.currentIndex && updated.feedbackSignal == FeedbackSignal.GREEN) {
            showResult(active.index, updated)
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
                displayedWordStates = updated.activeAnswerWords,
                displayedWordAccuracyPercent = updated.currentWordAccuracyPercent,
                liveTranscript = combined,
                hint = QuizHint.KEEP_GOING,
            )
        }

        if (updated.currentIndex > beforeState.currentIndex && updated.feedbackSignal == FeedbackSignal.GREEN) {
            showResult(active.index, updated)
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
                hint = null,
            )
        }

        if (updated.currentIndex > beforeState.currentIndex || updated.redFlashCount > beforeState.redFlashCount) {
            showResult(active.index, updated)
        } else {
            scheduleNoSpeechTimeout(active.index)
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
            _uiState.update { it.copy(isListening = false, hint = QuizHint.RECONNECTING) }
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
        logStudy("Microphone problem: $message")
        cancelTimers()
        listeningQuestionIndex = null
        _uiState.update {
            it.copy(
                turnPhase = if (it.turnPhase == OralQuizTurnPhase.LISTENING) OralQuizTurnPhase.IDLE else it.turnPhase,
                isListening = false,
                hasMicProblem = true,
            )
        }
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
                        hint = QuizHint.KEEP_GOING,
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
                    hint = QuizHint.NOT_HEARD,
                )
            }
            turnJob = viewModelScope.launch {
                asrEngine.stopListening()
                ttsEngine.speak(active.spokenNotHeard, active.languageTag)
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
            _uiState.update { it.copy(hint = QuizHint.NOT_HEARD) }
            scheduleNoSpeechTimeout(active.index)
        }
    }

    /** Shows how question [index] went. A right answer goes on by itself; after a miss the child decides when. */
    private fun showResult(index: Int, updated: StudyQuizState) {
        cancelTimers()
        listeningQuestionIndex = null
        turnJob?.cancel()
        val item = updated.items[index]
        val isRight = item.status == QuizQuestionStatus.CORRECT
        _uiState.update {
            it.copy(
                quiz = updated,
                displayedItem = item,
                displayedWordStates = item.answerWords,
                displayedWordAccuracyPercent = item.lastAccuracyPercent,
                turnPhase = if (isRight) OralQuizTurnPhase.CORRECT_FEEDBACK else OralQuizTurnPhase.WRONG_FEEDBACK,
                isListening = false,
                hint = null,
            )
        }
        turnJob = viewModelScope.launch {
            asrEngine.stopListening()
            when {
                isRight -> {
                    val isLongAnswer = item.type == StudyQuestionType.QA && correctFeedbackDelayMs == DEFAULT_CORRECT_DELAY_MS
                    delay(if (isLongAnswer) DEFAULT_QA_CORRECT_DELAY_MS else correctFeedbackDelayMs)
                    advanceOrFinish()
                }
                waitOnMistake && item.status == QuizQuestionStatus.WRONG -> {
                    delay(wrongFeedbackDelayMs)
                    turnJob = null
                    launchTurnForActiveItem(isRetrySameQuestion = true)
                }
                else -> ttsEngine.speak(item.spokenCorrection, item.languageTag)
            }
        }
    }

    private suspend fun advanceOrFinish() {
        // Detach completed turnJob reference before starting next turn so launchTurnForActiveItem
        // never cancels the coroutine executing this transition.
        turnJob = null
        if (engine?.currentState()?.activeItem == null || lessonTime?.isOver == true) {
            finishSessionInternal()
        } else {
            launchTurnForActiveItem()
        }
    }

    /** Silence is not a wrong answer: the microphone rests until the child taps it. */
    private fun restMicrophone() {
        listeningQuestionIndex = null
        _uiState.update {
            it.copy(turnPhase = OralQuizTurnPhase.IDLE, isListening = false, micAmplitude = 0f, hint = QuizHint.NOT_HEARD)
        }
        viewModelScope.launch { asrEngine.stopListening() }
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
                hint = null,
            )
        }
        val summary = finished.summary
        if (summary != null && summary.attemptedCount > 0 && !_uiState.value.isSavedToHistory) {
            runCatching {
                if (tables != null) {
                    studyStore.saveTimesTableSummary(profileId, summary)
                } else {
                    studyStore.saveStudySummary(
                        profileId = profileId,
                        summary = summary,
                        topicId = topicId.takeIf { it > 0L },
                        subjectId = mixSubjectId,
                    )
                }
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
                    val candidate = mergeQaTranscript(lastPartialText)
                    if (active.type == StudyQuestionType.QA && candidate.isNotEmpty()) {
                        // Do not discard partial spoken words if overall turn timer expires; score them normally.
                        val scored = activeEngine.onTranscript(candidate, isFinal = true)
                        if (scored.items[active.index].status != QuizQuestionStatus.PENDING) {
                            showResult(active.index, scored)
                            return@launch
                        }
                    }
                    restMicrophone()
                }
            } catch (_: CancellationException) {
                // Cancelled when speech or transition occurred.
            }
        }
    }

    private fun resolvePostSpeechSilenceDelayMs(item: StudyQuizItem, fromPartial: Boolean): Long {
        if (item.type != StudyQuestionType.QA) return postSpeechSilenceMs
        val isGoodEnough = _uiState.value.displayedWordAccuracyPercent >= StudyQuizEngine.requiredPassPercent(item.type)
        if (isGoodEnough || postSpeechSilenceMs != DEFAULT_POST_SPEECH_SILENCE_MS) return postSpeechSilenceMs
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
        private val onlyQuestionId: Long? = null,
        private val mixSubjectId: Long? = null,
        private val mixBookId: Long? = null,
        private val mixTitle: String = "",
        private val tables: IntRange? = null,
        private val lessonTime: LessonTime? = null,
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
            onlyQuestionId = onlyQuestionId,
            mixSubjectId = mixSubjectId,
            mixBookId = mixBookId,
            mixTitle = mixTitle,
            tables = tables,
            lessonTime = lessonTime,
        ) as T
    }

    private companion object {
        const val TAG = "BolBuddyStudy"
        const val MIXED_QUESTION_COUNT = 10
        /** Long enough to see how the answer went, without having to tap after every right one. */
        const val DEFAULT_CORRECT_DELAY_MS = 1_200L
        /** A long answer also shows which words were left out. */
        const val DEFAULT_QA_CORRECT_DELAY_MS = 2_500L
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
    }
}
