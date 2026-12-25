package com.bolbuddy.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.domain.LessonGroup
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.SortedLesson
import com.bolbuddy.core.domain.SpokenLesson
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

data class SpeakUiState(
    /** What the speaker chose, or `null` to let Mithu work it out. */
    val kind: String? = null,
    val languageTag: String = PoemTextNormalizer.LANG_ENGLISH,
    /** Finished questions and answers, one after the other. Only used for questions. */
    val turns: List<String> = emptyList(),
    /** One entry for everything said between two pauses. */
    val said: List<String> = emptyList(),
    /** What is being said now. It may still change. */
    val saying: String = "",
    val isStarting: Boolean = false,
    val isListening: Boolean = false,
    val loudness: Float = 0f,
    val hasMicProblem: Boolean = false,
) {
    val everythingSaid: List<String> get() = if (saying.isBlank()) said else said + saying

    /** A question and its answer are said one at a time, so a pause while reading never tears them apart. */
    val isInTurns: Boolean get() = kind == StudyQuestionType.QA.name
    val isAnswerTurn: Boolean get() = turns.size % 2 == 1
    val hasAnything: Boolean get() = turns.isNotEmpty() || everythingSaid.isNotEmpty()
}

/** Writes down a lesson that is dictated. Only the words are kept, never the sound. */
class SpeakViewModel(
    languageTag: String,
    kind: String?,
    private val asrEngine: AsrEngine,
    private val voicePacks: StateFlow<VoicePackState>,
    private val noisyRoomFilter: Boolean,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SpeakUiState(kind = kind, languageTag = languageTag))
    val uiState: StateFlow<SpeakUiState> = _uiState.asStateFlow()
    private var restJob: Job? = null

    init {
        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.update { it.copy(isStarting = false, isListening = true, hasMicProblem = false) }
                        restWhenQuiet()
                    }
                    AsrEvent.SpeechActivity -> if (_uiState.value.isListening) restWhenQuiet()
                    is AsrEvent.Amplitude -> _uiState.update { it.copy(loudness = event.level) }
                    is AsrEvent.PartialText -> _uiState.update { it.copy(saying = event.text.trim()) }
                    // Words that were still being worked out when the microphone was closed count too.
                    is AsrEvent.FinalText -> _uiState.update { it.copy(said = it.said + listOf(event.text.trim()).filter(String::isNotEmpty), saying = "") }
                    is AsrEvent.Error -> _uiState.update { it.copy(isStarting = false, isListening = false, hasMicProblem = true) }
                    AsrEvent.Stopped -> _uiState.update { it.copy(isListening = false, loudness = 0f) }
                    AsrEvent.UnrecognizedSpeech -> Unit
                }
            }
        }
    }

    /** What was said stays, whatever it turns out to be. */
    fun chooseKind(kind: String?) = _uiState.update {
        if (kind == it.kind) it else it.copy(kind = kind, turns = emptyList(), said = it.turns.filter(String::isNotEmpty) + it.said)
    }

    fun chooseLanguage(languageTag: String) {
        stopListening()
        _uiState.update { it.copy(languageTag = languageTag, hasMicProblem = false) }
    }

    /** From the question to its answer, or on to the next question. The microphone stays as it was. */
    fun nextTurn() {
        val before = _uiState.value
        if (before.isStarting) return
        afterLastWords {
            _uiState.update { it.copy(turns = it.turns + it.everythingSaid.joinToString(" "), said = emptyList(), saying = "") }
            if (before.isListening) startListening()
        }
    }

    /** Forgets what was said last: this turn, or the one before when this one is still empty. */
    fun sayTurnAgain() = afterLastWords {
        _uiState.update {
            it.copy(turns = if (it.everythingSaid.isEmpty()) it.turns.dropLast(1) else it.turns, said = emptyList(), saying = "")
        }
    }

    /** Stopping the microphone may still bring the last words. [then] comes after them. */
    private fun afterLastWords(then: () -> Unit) {
        restJob?.cancel()
        _uiState.update { it.copy(isStarting = true) }
        viewModelScope.launch {
            asrEngine.stopListening()
            yield() // the last words may be waiting to be collected
            _uiState.update { it.copy(isStarting = false, isListening = false, loudness = 0f) }
            then()
        }
    }

    fun onMicTapped() {
        val state = _uiState.value
        if (state.isStarting || state.isListening) {
            stopListening()
        } else {
            startListening()
        }
    }

    private fun startListening() {
        val languageTag = _uiState.value.languageTag
        val modelDir = voicePacks.value.modelDirForLanguage(languageTag)
        if (modelDir == null) {
            _uiState.update { it.copy(hasMicProblem = true) }
            return
        }
        _uiState.update { it.copy(isStarting = true, hasMicProblem = false) }
        viewModelScope.launch {
            asrEngine.startListening(
                AsrConfig(
                    modelDirPath = modelDir,
                    languageCode = languageTag,
                    enableAec = false,
                    noisyRoomFilter = noisyRoomFilter,
                    silenceCommitShortSec = PAUSE_SEC,
                    silenceCommitLongSec = PAUSE_SEC,
                    maxUtteranceSec = LONGEST_PART_SEC,
                ),
            )
        }
    }

    private fun restWhenQuiet() {
        restJob?.cancel()
        restJob = viewModelScope.launch {
            delay(QUIET_MS)
            stopListening()
        }
    }

    fun stopListening() {
        restJob?.cancel()
        _uiState.update { it.copy(isStarting = false, isListening = false, loudness = 0f) }
        viewModelScope.launch { asrEngine.stopListening() }
    }

    fun startAgain() = afterLastWords { _uiState.update { SpeakUiState(kind = it.kind, languageTag = it.languageTag) } }

    /** What was said, sorted; or as one kind when the speaker chose it. */
    fun finish(onLesson: (SortedLesson) -> Unit) = afterLastWords { onLesson(lesson(_uiState.value)) }

    private fun lesson(state: SpeakUiState): SortedLesson {
        val lines = SpokenLesson.write(if (state.isInTurns) state.turns + state.everythingSaid.joinToString(" ") else state.everythingSaid, state.kind)
        return state.kind?.let { SortedLesson(listOf(LessonGroup(it, lines)), emptyList()) } ?: LessonSorter.sort(listOf(lines.joinToString("\n")))
    }

    override fun onCleared() {
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val languageTag: String,
        private val kind: String?,
        private val asrEngine: AsrEngine,
        private val voicePacks: StateFlow<VoicePackState>,
        private val noisyRoomFilter: Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SpeakViewModel(languageTag, kind, asrEngine, voicePacks, noisyRoomFilter) as T
    }

    private companion object {
        /** People stop to think between a question and its answer. */
        const val PAUSE_SEC = 1.4f
        const val LONGEST_PART_SEC = 15f
        const val QUIET_MS = 20_000L
    }
}
