package com.bolbuddy.ui.practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PracticeHistoryStore
import com.bolbuddy.core.domain.StepStatus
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
 * UI snapshot for [TablePracticeRouteScreen] combining [TableSessionState] with microphone status.
 */
data class TablePracticeUiState(
    val session: TableSessionState,
    /** The microphone was asked for but is not open yet: the first time this takes a moment. */
    val isStarting: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val liveTranscript: String = "",
    val hasMicProblem: Boolean = false,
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

    fun startListening() {
        val state = _uiState.value
        if (state.isStarting || state.isListening || state.session.isFinished) return
        _uiState.value = state.copy(isStarting = true, hasMicProblem = false)
        viewModelScope.launch {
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
        _uiState.value = _uiState.value.copy(isStarting = false)
        viewModelScope.launch {
            asrEngine.stopListening()
        }
    }

    private fun hear(words: String, isFinal: Boolean) {
        if (_uiState.value.session.isFinished) return
        val updated = engine.onTranscript(words, isFinal)
        _uiState.value = _uiState.value.copy(session = updated, liveTranscript = words)
        if (updated.currentStepIndex > updated.steps.lastIndex) finishSession()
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
            val hasSaidSomething = finishedState.steps.any { it.status != StepStatus.PENDING }
            if (summary != null && hasSaidSomething && !_uiState.value.isSavedToHistory) {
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
            _uiState.value = TablePracticeUiState(session = engine.currentState())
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
