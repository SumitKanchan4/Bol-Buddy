package com.bolbuddy.ui.little

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.LittleStore
import com.bolbuddy.core.domain.LittleCard
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.LittleLessons
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.domain.PoemTextNormalizer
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

/** What the KG picture page shows. */
data class LittlePracticeState(
    val languageTag: String,
    /** `null` while loading and when the round is over. */
    val card: LittleCard? = null,
    val stars: Int = 0,
    /** The child said this card. */
    val isHeard: Boolean = false,
    /** Shown after some tries, so that no child gets stuck on a word the app cannot hear. */
    val canGoOn: Boolean = false,
    val isRoundDone: Boolean = false,
    val isMithuSpeaking: Boolean = false,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val hasMicProblem: Boolean = false,
    /** The phone has no voice for this language. */
    val hasNoVoice: Boolean = false,
    /** The app cannot understand this language before a download. */
    val needsPack: Boolean = false,
)

/**
 * The KG picture page: Mithu says a word, the child repeats it, three cards make a round.
 * Nothing is ever marked wrong. What was not understood is said once more.
 */
class LittlePracticeViewModel(
    private val kind: LittleKind,
    private val profileId: Long,
    startLanguage: String,
    private val asrEngine: AsrEngine,
    private val ttsEngine: TtsEngine,
    private val store: LittleStore,
    private val voicePackStateFlow: StateFlow<VoicePackState>,
    private val noisyRoomFilter: Boolean = false,
    /** The pictures to say, only for [LittleKind.WORDS]. */
    private val topic: LittleTopic? = null,
) : ViewModel() {
    private var cards: List<LittleCard> = emptyList()
    private var roundNumber = 0
    private var place = 0
    private val heardPlaces = mutableSetOf<Int>()
    private var isSaved = false
    private var tries = 0
    private var isMicAllowed = false
    private var isOnScreen = true
    private var turn: Job? = null
    private var rest: Job? = null

    private val _uiState = MutableStateFlow(LittlePracticeState(startLanguage))
    val uiState: StateFlow<LittlePracticeState> = _uiState.asStateFlow()

    init {
        startRound(startLanguage)
        viewModelScope.launch {
            asrEngine.events.collect { event ->
                when (event) {
                    AsrEvent.Ready -> {
                        _uiState.update { it.copy(isListening = true, hasMicProblem = false) }
                        restAfterSilence()
                    }
                    is AsrEvent.Amplitude -> _uiState.update { it.copy(micAmplitude = event.level) }
                    AsrEvent.SpeechActivity -> if (_uiState.value.isListening) restAfterSilence()
                    is AsrEvent.FinalText -> hear(event.text)
                    AsrEvent.UnrecognizedSpeech -> hear("")
                    is AsrEvent.Error -> {
                        rest?.cancel()
                        _uiState.update { it.copy(isListening = false, hasMicProblem = true, canGoOn = true) }
                    }
                    AsrEvent.Stopped -> _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
                    is AsrEvent.PartialText -> Unit
                }
            }
        }
        viewModelScope.launch {
            voicePackStateFlow.collect {
                val wasMissing = _uiState.value.needsPack
                val isMissing = modelDir() == null
                _uiState.update { it.copy(needsPack = isMissing) }
                if (wasMissing && !isMissing) sayCard()
            }
        }
    }

    private fun modelDir(): String? = voicePackStateFlow.value.modelDirForLanguage(_uiState.value.languageTag)

    /** Begins with the first round not finished yet. In one visit it always goes on, also when nothing was heard. */
    private fun startRound(languageTag: String, atLeast: Int = 0) {
        stopAudio()
        _uiState.value = LittlePracticeState(languageTag)
        _uiState.update { it.copy(needsPack = modelDir() == null) }
        heardPlaces.clear()
        isSaved = false
        place = 0
        turn = viewModelScope.launch {
            roundNumber = maxOf(atLeast, store.countLittleRounds(profileId, kind, languageTag, topic?.id))
            cards = LittleLessons.round(kind, languageTag, roundNumber, topic)
            showCard()
        }
    }

    /** The same picture in the other language. Letters differ between languages, so for them it is a new round. */
    fun changeLanguage(languageTag: String) {
        if (_uiState.value.card == null || kind == LittleKind.LETTERS) {
            startRound(languageTag)
            return
        }
        stopAudio()
        _uiState.update { it.copy(languageTag = languageTag) }
        _uiState.update { it.copy(needsPack = modelDir() == null) }
        cards = LittleLessons.round(kind, languageTag, roundNumber, topic)
        showCard()
    }

    /** The next three pictures. */
    fun nextRound() = startRound(_uiState.value.languageTag, atLeast = roundNumber + 1)

    private fun showCard() {
        tries = 0
        _uiState.update { it.copy(card = cards[place], isHeard = false, canGoOn = false) }
        sayCard()
    }

    /** Mithu says the word, and then it is the child's turn. */
    fun sayCard() {
        val card = _uiState.value.card ?: return
        speak(card.spoken) { if (!_uiState.value.isHeard) listen() }
    }

    private fun speak(text: String, then: () -> Unit = {}) {
        if (!isOnScreen) return
        stopAudio()
        val languageTag = _uiState.value.languageTag
        turn = viewModelScope.launch {
            val hasVoice = ttsEngine.checkAvailability(languageTag) == TtsVoiceAvailability.READY
            _uiState.update { it.copy(hasNoVoice = !hasVoice, isMithuSpeaking = hasVoice) }
            if (hasVoice) {
                ttsEngine.speak(text, languageTag)
                _uiState.update { it.copy(isMithuSpeaking = false) }
            }
            then()
        }
    }

    fun setMicAllowed(isAllowed: Boolean) {
        val isNew = isAllowed && !isMicAllowed
        isMicAllowed = isAllowed
        val state = _uiState.value
        if (isNew && state.card != null && !state.isHeard && !state.isMithuSpeaking) listen()
    }

    fun onMicTapped() {
        if (_uiState.value.isListening) stopListening() else listen()
    }

    private fun listen() {
        val modelDir = modelDir() ?: return
        if (!isMicAllowed || !isOnScreen) return
        turn?.cancel()
        ttsEngine.stop()
        _uiState.update { it.copy(isMithuSpeaking = false) }
        viewModelScope.launch {
            asrEngine.startListening(
                AsrConfig(
                    modelDirPath = modelDir,
                    languageCode = _uiState.value.languageTag,
                    noisyRoomFilter = noisyRoomFilter,
                    maxUtteranceSec = LONGEST_ANSWER_SEC,
                ),
            )
        }
    }

    private fun hear(text: String) {
        val state = _uiState.value
        val card = state.card ?: return
        if (!state.isListening || state.isHeard) return
        stopListening()
        if (card.isHeardIn(text)) {
            heardPlaces += place
            _uiState.update { it.copy(isHeard = true, stars = heardPlaces.size) }
            if (place == cards.lastIndex) saveRound()
            speak(LittleLessons.praise(state.languageTag))
        } else {
            tries++
            _uiState.update { it.copy(canGoOn = it.canGoOn || tries >= TRIES_BEFORE_GOING_ON) }
            if (tries < TRIES) sayCard()
        }
    }

    /** A child who says nothing is not asked over and over. The microphone rests until it is tapped, and the arrow is there. */
    private fun restAfterSilence() {
        rest?.cancel()
        rest = viewModelScope.launch {
            delay(NOTHING_HEARD_MS)
            rest = null
            stopListening()
            tries++
            _uiState.update { it.copy(canGoOn = true) }
        }
    }

    /** The next picture, or the end of the round. */
    fun next() {
        if (_uiState.value.card == null) return
        if (place < cards.lastIndex) {
            place++
            showCard()
        } else {
            saveRound()
            stopAudio()
            _uiState.update { it.copy(card = null, isRoundDone = true) }
        }
    }

    private fun saveRound() {
        val state = _uiState.value
        if (isSaved || state.stars == 0) return
        isSaved = true
        viewModelScope.launch { runCatching { store.saveLittleRound(profileId, kind, state.languageTag, state.stars, topic?.id) } }
    }

    private fun stopListening() {
        rest?.cancel()
        _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
        viewModelScope.launch { asrEngine.stopListening() }
    }

    private fun stopAudio() {
        turn?.cancel()
        ttsEngine.stop()
        if (_uiState.value.isListening) stopListening()
        _uiState.update { it.copy(isMithuSpeaking = false) }
    }

    /** The page is hidden or left. */
    fun pauseAudio() {
        isOnScreen = false
        stopAudio()
    }

    fun resume() {
        if (isOnScreen) return
        isOnScreen = true
        if (!_uiState.value.isHeard) sayCard()
    }

    override fun onCleared() {
        ttsEngine.stop()
        asrEngine.release()
        super.onCleared()
    }

    class Factory(
        private val kind: LittleKind,
        private val profileId: Long,
        private val startLanguage: String,
        private val asrEngine: AsrEngine,
        private val ttsEngine: TtsEngine,
        private val store: LittleStore,
        private val voicePackStateFlow: StateFlow<VoicePackState>,
        private val noisyRoomFilter: Boolean,
        private val topic: LittleTopic?,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LittlePracticeViewModel(kind, profileId, startLanguage, asrEngine, ttsEngine, store, voicePackStateFlow, noisyRoomFilter, topic) as T
    }

    companion object {
        /** Mithu asks this often by himself. After that the child taps the microphone. */
        const val TRIES = 3
        const val TRIES_BEFORE_GOING_ON = 2
        const val NOTHING_HEARD_MS = 8_000L
        private const val LONGEST_ANSWER_SEC = 4.0f

        fun otherLanguage(languageTag: String): String =
            if (languageTag == PoemTextNormalizer.LANG_HINDI) PoemTextNormalizer.LANG_ENGLISH else PoemTextNormalizer.LANG_HINDI
    }
}
