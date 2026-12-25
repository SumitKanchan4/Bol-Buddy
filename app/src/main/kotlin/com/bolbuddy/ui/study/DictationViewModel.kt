package com.bolbuddy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.toQuizItem
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.Spelling
import com.bolbuddy.core.domain.SpellingCheck
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizState
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the dictation page shows. */
data class DictationUiState(
    val isLoading: Boolean = true,
    /** `null` after loading means that the chapter has no dictation words. */
    val quiz: StudyQuizState? = null,
    /** The word on the page. It is never shown before it was checked. */
    val item: StudyQuizItem? = null,
    val spelled: String = "",
    /** The letters to tap are open. */
    val isTapping: Boolean = false,
    val isStarting: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val hasMicProblem: Boolean = false,
    val wasNotHeard: Boolean = false,
    val isSayingWord: Boolean = false,
    /** The phone has no voice for this language, so nobody can say the word. */
    val hasNoVoice: Boolean = false,
    /** "Check it" was pressed with nothing on the paper. */
    val needsLetters: Boolean = false,
    /** How the word was spelled, once it was checked. */
    val check: SpellingCheck? = null,
) {
    /** Only English letter names are understood; Hindi words are always tapped. */
    val canSayLetters: Boolean get() = item?.languageTag == PoemTextNormalizer.LANG_ENGLISH
}

/** Dictation: Mithu says a word, the child spells it aloud or taps the letters, and decides when it is checked. */
class DictationViewModel(
    private val topicId: Long,
    private val profileId: Long,
    private val asrEngine: AsrEngine,
    private val ttsEngine: TtsEngine,
    private val studyStore: StudyContentStore,
    private val voicePackStateFlow: StateFlow<VoicePackState>,
    private val noisyRoomFilter: Boolean = false,
    /** Ends the practice when the planned time is over. Practising again after that has no end. */
    private var lessonTime: LessonTime? = null,
) : ViewModel() {
    private var words: List<StudyQuizItem> = emptyList()
    private var subjectName = ""
    private var chapterTitle = ""
    private var engine: StudyQuizEngine? = null
    private var isSaved = false

    /** Letters of the finished parts; a part still being spoken comes after them. */
    private var heardBefore = ""
    private var pauseJob: Job? = null
    private var speakJob: Job? = null

    private val _uiState = MutableStateFlow(DictationUiState())
    val uiState: StateFlow<DictationUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = if (lessonTime == null) {
                studyStore.getStudyQuestionsForTopic(topicId, StudyQuestionType.DICTATION)
            } else {
                studyStore.getWeakestQuestionsFirst(topicId, StudyQuestionType.DICTATION)
            }
            words = saved.mapIndexed { index, entity -> entity.toQuizItem(index) }
            val chapter = studyStore.getChapter(topicId)
            chapterTitle = chapter?.title.orEmpty()
            subjectName = studyStore.getSubjectsForProfile(profileId).firstOrNull { it.id == chapter?.subjectId }?.name.orEmpty()
            if (words.isEmpty()) _uiState.update { it.copy(isLoading = false) } else start(words)
        }
        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.update { it.copy(isStarting = false, isListening = true, hasMicProblem = false) }
                        restAfter(NOTHING_HEARD_MS)
                    }
                    is AsrEvent.Amplitude -> _uiState.update { it.copy(micAmplitude = event.level) }
                    is AsrEvent.PartialText -> hear(event.text, isFinal = false)
                    is AsrEvent.FinalText -> hear(event.text, isFinal = true)
                    is AsrEvent.Error -> {
                        pauseJob?.cancel()
                        _uiState.update { it.copy(isStarting = false, isListening = false, hasMicProblem = true) }
                    }
                    AsrEvent.Stopped -> _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
                    AsrEvent.SpeechActivity -> if (_uiState.value.isListening) restAfter(if (_uiState.value.spelled.isEmpty()) NOTHING_HEARD_MS else PAUSE_MS)
                    AsrEvent.UnrecognizedSpeech -> Unit
                }
            }
        }
    }

    private fun start(items: List<StudyQuizItem>) {
        isSaved = false
        engine = StudyQuizEngine(subjectName = subjectName, chapterTitle = chapterTitle, items = items)
        askCurrentWord()
    }

    private fun askCurrentWord() {
        val quiz = engine?.currentState() ?: return
        heardBefore = ""
        _uiState.value = DictationUiState(
            isLoading = false,
            quiz = quiz,
            item = quiz.activeItem,
            isTapping = _uiState.value.isTapping || quiz.activeItem?.languageTag != PoemTextNormalizer.LANG_ENGLISH,
        )
        sayWord()
    }

    /** Says the word; after a wrong answer also its letters. */
    fun sayWord() {
        val state = _uiState.value
        val item = state.item ?: return
        stopListening()
        speakJob?.cancel()
        speakJob = viewModelScope.launch {
            if (ttsEngine.checkAvailability(item.languageTag) != TtsVoiceAvailability.READY) {
                _uiState.update { it.copy(hasNoVoice = true) }
                return@launch
            }
            _uiState.update { it.copy(hasNoVoice = false, isSayingWord = true) }
            try {
                ttsEngine.speak(if (state.check == null) item.spokenPrompt else item.spokenCorrection, item.languageTag)
            } finally {
                _uiState.update { it.copy(isSayingWord = false) }
            }
        }
    }

    /** Listens for letters from the start of the word, or stops listening. */
    fun onMicTapped() {
        val state = _uiState.value
        val item = state.item ?: return
        if (state.isStarting || state.isListening) {
            stopListening()
            return
        }
        val modelDir = voicePackStateFlow.value.modelDirForLanguage(item.languageTag)
        if (modelDir == null) {
            _uiState.update { it.copy(hasMicProblem = true) }
            return
        }
        stopSpeaking()
        heardBefore = ""
        _uiState.update { it.copy(spelled = "", isStarting = true, hasMicProblem = false, wasNotHeard = false, needsLetters = false) }
        viewModelScope.launch {
            asrEngine.startListening(
                AsrConfig(
                    modelDirPath = modelDir,
                    languageCode = item.languageTag,
                    enableAec = false,
                    noisyRoomFilter = noisyRoomFilter,
                    silenceCommitShortSec = LETTER_GAP_SEC,
                    silenceCommitLongSec = LETTER_GAP_SEC,
                    maxUtteranceSec = LONGEST_PART_SEC,
                ),
            )
        }
    }

    private fun hear(text: String, isFinal: Boolean) {
        if (!_uiState.value.isListening) return
        val spelled = (heardBefore + Spelling.fromSpeech(text)).take(MAX_LETTERS)
        if (isFinal) heardBefore = spelled
        _uiState.update { it.copy(spelled = spelled) }
        restAfter(if (spelled.isEmpty()) NOTHING_HEARD_MS else PAUSE_MS)
    }

    /** The microphone rests when nothing more comes, and the child looks at the letters. */
    private fun restAfter(pauseMs: Long) {
        pauseJob?.cancel()
        pauseJob = viewModelScope.launch {
            delay(pauseMs)
            pauseJob = null
            stopListening()
            _uiState.update { it.copy(wasNotHeard = it.spelled.isEmpty()) }
        }
    }

    fun stopListening() {
        pauseJob?.cancel()
        _uiState.update { it.copy(isStarting = false, isListening = false, micAmplitude = 0f) }
        viewModelScope.launch { asrEngine.stopListening() }
    }

    private fun stopSpeaking() {
        speakJob?.cancel()
        ttsEngine.stop()
    }

    /** The page is hidden or left. */
    fun pauseAudio() {
        stopSpeaking()
        stopListening()
    }

    /** Opens the letters to tap, or goes back to saying them, which starts the word again. */
    fun toggleTapping() {
        stopListening()
        _uiState.update {
            if (it.isTapping) it.copy(isTapping = false, spelled = "") else it.copy(isTapping = true, hasMicProblem = false, wasNotHeard = false)
        }
    }

    fun typeLetter(letter: String) = _uiState.update {
        if (it.spelled.length >= MAX_LETTERS) it else it.copy(spelled = it.spelled + letter, needsLetters = false)
    }

    fun rubOut() = _uiState.update { it.copy(spelled = it.spelled.dropLast(1)) }

    fun checkSpelling() {
        val state = _uiState.value
        val item = state.item ?: return
        if (state.check != null) return
        if (state.spelled.isEmpty()) {
            _uiState.update { it.copy(needsLetters = true) }
            return
        }
        stopListening()
        stopSpeaking()
        val check = Spelling.check(item.expectedAnswer, state.spelled)
        val quiz = engine?.onTranscript(state.spelled, isFinal = true)
        _uiState.update { it.copy(quiz = quiz, check = check) }
        if (!check.isRight) sayWord()
    }

    fun spellAgain() {
        val item = _uiState.value.item ?: return
        engine?.askAgain(item.index)
        askCurrentWord()
    }

    fun nextWord() {
        if (engine?.currentState()?.activeItem == null || lessonTime?.isOver == true) finishSession() else askCurrentWord()
    }

    fun finishSession() {
        pauseAudio()
        val quiz = engine?.finish() ?: return
        _uiState.update { it.copy(quiz = quiz, item = null) }
        val summary = quiz.summary ?: return
        if (summary.attemptedCount == 0 || isSaved) return
        isSaved = true
        viewModelScope.launch { runCatching { studyStore.saveStudySummary(profileId, summary, topicId) } }
    }

    fun retryMissed() = startAgain(_uiState.value.quiz?.summary?.missedItems?.ifEmpty { null } ?: words)

    fun practiseAgain() = startAgain(words)

    private fun startAgain(items: List<StudyQuizItem>) {
        lessonTime = null
        start(items)
    }

    override fun onCleared() {
        ttsEngine.stop()
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val topicId: Long,
        private val profileId: Long,
        private val asrEngine: AsrEngine,
        private val ttsEngine: TtsEngine,
        private val studyStore: StudyContentStore,
        private val voicePackStateFlow: StateFlow<VoicePackState>,
        private val noisyRoomFilter: Boolean,
        private val lessonTime: LessonTime? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DictationViewModel(topicId, profileId, asrEngine, ttsEngine, studyStore, voicePackStateFlow, noisyRoomFilter, lessonTime) as T
    }

    private companion object {
        /** Children think between letters: a part ends only after this much silence. */
        const val LETTER_GAP_SEC = 1.4f
        const val LONGEST_PART_SEC = 12.0f
        const val PAUSE_MS = 3_500L
        const val NOTHING_HEARD_MS = 12_000L
        const val MAX_LETTERS = 30
    }
}
