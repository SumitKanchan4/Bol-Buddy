package com.bolbuddy.core.speech

import kotlinx.coroutines.flow.Flow

/**
 * Configuration for an offline streaming speech recognition session.
 */
data class AsrConfig(
    val modelDirPath: String,
    val sampleRateHz: Int = 16_000,
    val languageCode: String = "en",
    val enableAec: Boolean = false,
    val noisyRoomFilter: Boolean = false,
    val silenceCommitShortSec: Float = 0.75f,
    val silenceCommitLongSec: Float = 0.35f,
    val maxUtteranceSec: Float = 6.0f,
)

/**
 * Events emitted by an [AsrEngine] during continuous offline listening.
 */
sealed interface AsrEvent {
    data object Ready : AsrEvent
    data class PartialText(val text: String) : AsrEvent
    data class FinalText(val text: String) : AsrEvent
    /** End-pointed speech audio was captured by VAD but decoded to empty text. */
    data object UnrecognizedSpeech : AsrEvent
    /** Throttled signal emitted (~380 ms) while VAD detects active speech audio. */
    data object SpeechActivity : AsrEvent
    data class Amplitude(val level: Float) : AsrEvent
    data class Error(val message: String, val cause: Throwable? = null) : AsrEvent
    data object Stopped : AsrEvent
}

/**
 * Pluggable offline speech-to-text abstraction (backed by Sherpa-ONNX Parakeet TDT-CTC 110M + Silero VAD;
 * swappable without touching domain or UI layers).
 */
interface AsrEngine {
    val events: Flow<AsrEvent>
    suspend fun preloadModel(modelDirPath: String) {}
    suspend fun startListening(config: AsrConfig)
    suspend fun stopListening()
    fun release()
}

/**
 * Availability status of an offline TTS voice for a target language.
 */
enum class TtsVoiceAvailability {
    READY,
    MISSING_VOICE_DATA,
    UNAVAILABLE,
}

/**
 * Pluggable offline text-to-speech abstraction for Phase 3 quiz prompts and Phase 4 mistake review.
 */
interface TtsEngine {
    suspend fun checkAvailability(languageTag: String): TtsVoiceAvailability = TtsVoiceAvailability.READY

    /** Gets [text] ready, so that [speak] can start at once. Only a head start: it may do nothing. */
    suspend fun prepare(text: String, languageTag: String) = Unit
    suspend fun speak(text: String, languageTag: String)
    fun stop()
    fun release()
}
