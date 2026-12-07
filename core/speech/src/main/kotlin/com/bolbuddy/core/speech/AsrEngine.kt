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
)

/**
 * Events emitted by an [AsrEngine] during continuous offline listening.
 */
sealed interface AsrEvent {
    data object Ready : AsrEvent
    data class PartialText(val text: String) : AsrEvent
    data class FinalText(val text: String) : AsrEvent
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
 * Pluggable offline text-to-speech abstraction for Phase 3 spoken feedback and Q&A prompts.
 */
interface TtsEngine {
    suspend fun speak(text: String, languageTag: String)
    fun stop()
    fun release()
}
