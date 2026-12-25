package com.bolbuddy.ui.poems

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemStore
import com.bolbuddy.core.domain.PoemLineStatus
import com.bolbuddy.core.domain.PoemMatcher
import com.bolbuddy.core.domain.PoemSessionState
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the poem page shows: the lines, whether they are hidden, and the microphone. */
data class PoemPracticeUiState(
    val isLoadingPoem: Boolean = true,
    /** The poem was deleted, or it has no lines. */
    val isMissing: Boolean = false,
    val poem: PoemItemEntity? = null,
    val session: PoemSessionState? = null,
    val areLinesShown: Boolean = false,
    /** The child looked at the lines after starting to say them. */
    val hasPeeked: Boolean = false,
    /** The microphone was asked for but is not open yet: the first time this takes a moment. */
    val isStarting: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val hasMicProblem: Boolean = false,
    val isSavedToHistory: Boolean = false,
    val activeModelDirPath: String? = null,
    val requiresHindiDownload: Boolean = false,
    val hindiPackStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiPackError: String? = null,
) {
    val hasStarted: Boolean get() = session?.lines.orEmpty().any { it.status != PoemLineStatus.PENDING }
}

/**
 * A poem said by heart: [PoemMatcher] follows the lines in English or Hindi, and the round is saved at the end.
 */
class PoemPracticeViewModel(
    private val poemId: Long,
    private val waitOnMistake: Boolean,
    private val profileId: Long,
    private val asrEngine: AsrEngine,
    private val poemStore: PoemStore,
    private val voicePackStateFlow: StateFlow<VoicePackState>,
    private val noisyRoomFilter: Boolean = false,
    private val onRequestHindiDownload: () -> Unit = {},
    private val onCancelHindiDownload: () -> Unit = {},
) : ViewModel() {

    private var matcher: PoemMatcher? = null

    private val _uiState = MutableStateFlow(PoemPracticeUiState())
    val uiState: StateFlow<PoemPracticeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = runCatching { poemStore.getPoemById(poemId) }.getOrNull()
            if (loaded == null) {
                _uiState.value = _uiState.value.copy(isLoadingPoem = false, isMissing = true)
                return@launch
            }
            val createdMatcher = runCatching { newMatcher(loaded) }.getOrElse {
                _uiState.value = _uiState.value.copy(isLoadingPoem = false, isMissing = true)
                return@launch
            }
            matcher = createdMatcher
            val packState = voicePackStateFlow.value
            val dir = packState.modelDirForLanguage(loaded.languageTag)
            _uiState.value = _uiState.value.copy(
                isLoadingPoem = false,
                poem = loaded,
                session = createdMatcher.currentState(),
                activeModelDirPath = dir,
                requiresHindiDownload = loaded.languageTag == PoemTextNormalizer.LANG_HINDI && dir == null,
                hindiPackStatus = packState.hindiStatus,
                hindiPackError = packState.hindiError,
            )
            if (dir != null) {
                launch { asrEngine.preloadModel(dir) }
            }
        }

        viewModelScope.launch {
            voicePackStateFlow.collect { packState ->
                val poem = _uiState.value.poem ?: return@collect
                val dir = packState.modelDirForLanguage(poem.languageTag)
                _uiState.value = _uiState.value.copy(
                    activeModelDirPath = dir,
                    requiresHindiDownload = poem.languageTag == PoemTextNormalizer.LANG_HINDI && dir == null,
                    hindiPackStatus = packState.hindiStatus,
                    hindiPackError = packState.hindiError,
                )
            }
        }

        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.value = _uiState.value.copy(
                            isStarting = false,
                            isListening = true,
                            hasMicProblem = false,
                        )
                    }
                    AsrEvent.SpeechActivity -> Unit
                    is AsrEvent.Amplitude -> {
                        _uiState.value = _uiState.value.copy(micAmplitude = event.level)
                    }
                    is AsrEvent.PartialText -> hear(event.text, isFinal = false)
                    is AsrEvent.FinalText -> hear(event.text, isFinal = true)
                    AsrEvent.UnrecognizedSpeech -> Unit
                    is AsrEvent.Error -> {
                        _uiState.value = _uiState.value.copy(
                            isStarting = false,
                            isListening = false,
                            hasMicProblem = true,
                        )
                    }
                    AsrEvent.Stopped -> {
                        _uiState.value = _uiState.value.copy(
                            isListening = false,
                            micAmplitude = 0f,
                        )
                    }
                }
            }
        }
    }

    private fun newMatcher(poem: PoemItemEntity) = PoemMatcher(
        poemTitle = poem.title,
        bodyText = poem.bodyText,
        languageTag = poem.languageTag,
        waitOnMistake = waitOnMistake,
    )

    private fun hear(words: String, isFinal: Boolean) {
        if (_uiState.value.session?.isFinished != false) return
        val updated = matcher?.onTranscript(words, isFinal) ?: return
        _uiState.value = _uiState.value.copy(session = updated, liveTranscript = words)
        if (updated.currentLineIndex > updated.lines.lastIndex) finishSession()
    }

    /** Opens the microphone. The first time in a round this hides the lines: the poem is said by heart. */
    fun startListening() {
        val current = _uiState.value
        val poem = current.poem ?: return
        if (current.isStarting || current.isListening || current.session?.isFinished == true) return
        val modelDir = current.activeModelDirPath
        if (modelDir == null) {
            val isHindi = poem.languageTag == PoemTextNormalizer.LANG_HINDI
            _uiState.value = current.copy(requiresHindiDownload = isHindi, hasMicProblem = !isHindi)
            return
        }
        _uiState.value = current.copy(
            isStarting = true,
            hasMicProblem = false,
            areLinesShown = current.areLinesShown && current.hasStarted,
        )
        viewModelScope.launch {
            asrEngine.startListening(
                AsrConfig(
                    modelDirPath = modelDir,
                    languageCode = poem.languageTag,
                    enableAec = false,
                    noisyRoomFilter = noisyRoomFilter,
                ),
            )
        }
    }

    fun stopListening() {
        _uiState.value = _uiState.value.copy(isStarting = false)
        viewModelScope.launch {
            asrEngine.stopListening()
        }
    }

    fun toggleLines() {
        val current = _uiState.value
        val willShow = !current.areLinesShown
        _uiState.value = current.copy(
            areLinesShown = willShow,
            hasPeeked = current.hasPeeked || willShow && (current.hasStarted || current.isListening),
        )
    }

    fun downloadHindiPack() {
        onRequestHindiDownload()
    }

    fun cancelHindiDownload() {
        onCancelHindiDownload()
    }

    fun finishSession() {
        val currentMatcher = matcher ?: return
        val current = _uiState.value
        if (current.session?.isFinished == true) return
        val finishedState = currentMatcher.finish()
        _uiState.value = current.copy(
            session = finishedState,
            isStarting = false,
            isListening = false,
            micAmplitude = 0f,
        )
        viewModelScope.launch {
            asrEngine.stopListening()
            val summary = finishedState.summary
            val poem = _uiState.value.poem
            if (summary != null && current.hasStarted && !_uiState.value.isSavedToHistory) {
                runCatching { poemStore.savePoemSummary(profileId, summary, poem?.topicId) }
                _uiState.value = _uiState.value.copy(isSavedToHistory = true)
            }
        }
    }

    fun resetAndRestart() {
        val poem = _uiState.value.poem ?: return
        viewModelScope.launch {
            asrEngine.stopListening()
            val freshMatcher = newMatcher(poem)
            matcher = freshMatcher
            _uiState.value = _uiState.value.copy(
                session = freshMatcher.currentState(),
                areLinesShown = false,
                hasPeeked = false,
                isStarting = false,
                isListening = false,
                isSavedToHistory = false,
                liveTranscript = "",
            )
            startListening()
        }
    }

    override fun onCleared() {
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val poemId: Long,
        private val waitOnMistake: Boolean,
        private val profileId: Long,
        private val asrEngine: AsrEngine,
        private val poemStore: PoemStore,
        private val voicePackStateFlow: StateFlow<VoicePackState>,
        private val noisyRoomFilter: Boolean = false,
        private val onRequestHindiDownload: () -> Unit,
        private val onCancelHindiDownload: () -> Unit,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PoemPracticeViewModel(
            poemId = poemId,
            waitOnMistake = waitOnMistake,
            profileId = profileId,
            asrEngine = asrEngine,
            poemStore = poemStore,
            voicePackStateFlow = voicePackStateFlow,
            noisyRoomFilter = noisyRoomFilter,
            onRequestHindiDownload = onRequestHindiDownload,
            onCancelHindiDownload = onCancelHindiDownload,
        ) as T
    }
}
