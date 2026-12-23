package com.bolbuddy.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PracticeHistoryStore
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.domain.TableSessionState
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI snapshot for [TablePracticeScreen] combining [TableSessionState] with microphone status.
 */
data class TablePracticeUiState(
    val session: TableSessionState,
    val isEngineReady: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val asrError: String? = null,
    val isSavedToHistory: Boolean = false,
)

/**
 * Coordinates continuous offline ASR streaming with [TableSessionEngine] and saves completed runs.
 */
class TablePracticeViewModel(
    tableNumber: Int,
    waitOnMistake: Boolean,
    private val profileId: Long,
    private val modelDirPath: String,
    private val asrEngine: AsrEngine,
    private val dataRepository: PracticeHistoryStore,
    private val noisyRoomFilter: Boolean = false,
) : ViewModel() {

    private var engine = TableSessionEngine(
        tableNumber = tableNumber,
        waitOnMistake = waitOnMistake,
    )

    private val _uiState = MutableStateFlow(TablePracticeUiState(session = engine.currentState()))
    val uiState: StateFlow<TablePracticeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            asrEngine.events.collect { event ->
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
                        val updatedSession = engine.onTranscript(event.text, isFinal = false)
                        _uiState.value = _uiState.value.copy(
                            session = updatedSession,
                            liveTranscript = event.text,
                        )
                    }
                    is AsrEvent.FinalText -> {
                        val updatedSession = engine.onTranscript(event.text, isFinal = true)
                        _uiState.value = _uiState.value.copy(
                            session = updatedSession,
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
        if (_uiState.value.isListening || _uiState.value.session.isFinished) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(asrError = null)
            asrEngine.startListening(
                AsrConfig(
                    modelDirPath = modelDirPath,
                    languageCode = "en",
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

    /**
     * Allows manual transcript injection during testing or silent accessibility fallback.
     */
    fun submitTranscriptForTest(transcript: String, isFinal: Boolean = true) {
        val updated = engine.onTranscript(transcript, isFinal = isFinal)
        _uiState.value = _uiState.value.copy(session = updated, liveTranscript = transcript)
    }

    /**
     * Finishes the current table session, stops offline ASR, and persists the summary to Room.
     */
    fun finishSession() {
        if (_uiState.value.session.isFinished) return
        val finishedState = engine.finish()
        _uiState.value = _uiState.value.copy(
            session = finishedState,
            isListening = false,
            micAmplitude = 0f,
        )
        viewModelScope.launch {
            asrEngine.stopListening()
            val summary = finishedState.summary
            if (summary != null && !_uiState.value.isSavedToHistory) {
                runCatching { dataRepository.saveTableSummary(profileId, summary) }
                _uiState.value = _uiState.value.copy(isSavedToHistory = true)
            }
        }
    }

    /**
     * Resets the current table session for another attempt without reloading the offline speech model.
     */
    fun resetAndRestart() {
        viewModelScope.launch {
            asrEngine.stopListening()
            engine = TableSessionEngine(
                tableNumber = engine.tableNumber,
                waitOnMistake = engine.waitOnMistake,
            )
            _uiState.value = TablePracticeUiState(
                session = engine.currentState(),
                isEngineReady = _uiState.value.isEngineReady,
            )
            startListening()
        }
    }

    override fun onCleared() {
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val tableNumber: Int,
        private val waitOnMistake: Boolean,
        private val profileId: Long,
        private val modelDirPath: String,
        private val asrEngine: AsrEngine,
        private val dataRepository: PracticeHistoryStore,
        private val noisyRoomFilter: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TablePracticeViewModel(
            tableNumber = tableNumber,
            waitOnMistake = waitOnMistake,
            profileId = profileId,
            modelDirPath = modelDirPath,
            asrEngine = asrEngine,
            dataRepository = dataRepository,
            noisyRoomFilter = noisyRoomFilter,
        ) as T
    }
}

/**
 * Helper determining visual background highlight given current [FeedbackSignal] and active red pulse.
 */
fun resolveVisualFeedback(signal: FeedbackSignal, isRedPulseActive: Boolean): FeedbackSignal {
    return if (isRedPulseActive) FeedbackSignal.RED else signal
}
