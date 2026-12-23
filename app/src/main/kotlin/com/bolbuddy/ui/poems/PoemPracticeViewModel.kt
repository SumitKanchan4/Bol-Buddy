package com.bolbuddy.ui.poems

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemStore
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

/**
 * UI state for live poem recitation covering Blur/Peek visibility, ASR status, and on-demand Hindi pack readiness.
 */
data class PoemPracticeUiState(
    val isLoadingPoem: Boolean = true,
    val loadError: String? = null,
    val poem: PoemItemEntity? = null,
    val session: PoemSessionState? = null,
    val isBlurred: Boolean = false,
    val isPeeking: Boolean = false,
    val isEngineReady: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val asrError: String? = null,
    val isSavedToHistory: Boolean = false,
    val activeModelDirPath: String? = null,
    val requiresHindiDownload: Boolean = false,
    val hindiPackStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiPackError: String? = null,
) {
    val linesVisible: Boolean get() = !isBlurred || isPeeking
}

/**
 * Drives live poem recitation via [PoemMatcher], bilingual `en`/`hi` ASR switching, Blur/Peek, and Room logging.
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
                _uiState.value = _uiState.value.copy(
                    isLoadingPoem = false,
                    loadError = "Poem could not be loaded.",
                )
                return@launch
            }
            val createdMatcher = runCatching {
                PoemMatcher(
                    poemTitle = loaded.title,
                    bodyText = loaded.bodyText,
                    languageTag = loaded.languageTag,
                    waitOnMistake = waitOnMistake,
                )
            }.getOrElse { err ->
                _uiState.value = _uiState.value.copy(
                    isLoadingPoem = false,
                    loadError = err.message ?: "Poem has no lines.",
                )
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
                val activeMatcher = matcher
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.value = _uiState.value.copy(
                            isEngineReady = true,
                            isListening = true,
                            asrError = null,
                        )
                    }
                    AsrEvent.SpeechActivity -> Unit
                    is AsrEvent.Amplitude -> {
                        _uiState.value = _uiState.value.copy(micAmplitude = event.level)
                    }
                    is AsrEvent.PartialText -> {
                        val nextSession = activeMatcher?.onTranscript(event.text, isFinal = false)
                        _uiState.value = _uiState.value.copy(
                            session = nextSession ?: _uiState.value.session,
                            liveTranscript = event.text,
                        )
                    }
                    is AsrEvent.FinalText -> {
                        val nextSession = activeMatcher?.onTranscript(event.text, isFinal = true)
                        _uiState.value = _uiState.value.copy(
                            session = nextSession ?: _uiState.value.session,
                            liveTranscript = event.text,
                        )
                    }
                    AsrEvent.UnrecognizedSpeech -> Unit
                    is AsrEvent.Error -> {
                        _uiState.value = _uiState.value.copy(
                            isListening = false,
                            asrError = event.message,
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

    fun startListening() {
        val current = _uiState.value
        val poem = current.poem ?: return
        if (current.isListening || current.session?.isFinished == true) return
        val modelDir = current.activeModelDirPath
        if (modelDir == null) {
            _uiState.value = current.copy(
                requiresHindiDownload = poem.languageTag == PoemTextNormalizer.LANG_HINDI,
                asrError = if (poem.languageTag == PoemTextNormalizer.LANG_HINDI) null else "Offline voice model is missing.",
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(asrError = null)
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
        viewModelScope.launch {
            asrEngine.stopListening()
        }
    }

    fun toggleBlurMode() {
        _uiState.value = _uiState.value.copy(
            isBlurred = !_uiState.value.isBlurred,
            isPeeking = false,
        )
    }

    fun setPeeking(peeking: Boolean) {
        _uiState.value = _uiState.value.copy(isPeeking = peeking)
    }

    fun downloadHindiPack() {
        onRequestHindiDownload()
    }

    fun cancelHindiDownload() {
        onCancelHindiDownload()
    }

    /** Test/accessibility helper to inject an ASR transcript directly into [PoemMatcher]. */
    fun submitTranscriptForTest(transcript: String, isFinal: Boolean = true) {
        val updated = matcher?.onTranscript(transcript, isFinal = isFinal) ?: return
        _uiState.value = _uiState.value.copy(session = updated, liveTranscript = transcript)
    }

    fun finishSession() {
        val currentMatcher = matcher ?: return
        val current = _uiState.value
        if (current.session?.isFinished == true) return
        val finishedState = currentMatcher.finish()
        _uiState.value = current.copy(
            session = finishedState,
            isListening = false,
            micAmplitude = 0f,
            isPeeking = false,
        )
        viewModelScope.launch {
            asrEngine.stopListening()
            val summary = finishedState.summary
            val poem = _uiState.value.poem
            if (summary != null && !_uiState.value.isSavedToHistory) {
                runCatching { poemStore.savePoemSummary(profileId, summary, poem?.topicId) }
                _uiState.value = _uiState.value.copy(isSavedToHistory = true)
            }
        }
    }

    fun resetAndRestart() {
        val poem = _uiState.value.poem ?: return
        viewModelScope.launch {
            asrEngine.stopListening()
            val freshMatcher = PoemMatcher(
                poemTitle = poem.title,
                bodyText = poem.bodyText,
                languageTag = poem.languageTag,
                waitOnMistake = waitOnMistake,
            )
            matcher = freshMatcher
            _uiState.value = _uiState.value.copy(
                session = freshMatcher.currentState(),
                isPeeking = false,
                isSavedToHistory = false,
                liveTranscript = "",
                asrError = null,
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
