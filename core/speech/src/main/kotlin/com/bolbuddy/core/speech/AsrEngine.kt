package com.bolbuddy.core.speech

import kotlinx.coroutines.flow.Flow

/**
 * Configuration for an offline streaming speech recognition session.
 */
data class AsrConfig(
    val modelDirPath: String,
    val sampleRateHz: Int = 16_000,
    val grammarWords: List<String>? = null,
)

/**
 * Events emitted by an [AsrEngine] during continuous offline listening.
 */
sealed interface AsrEvent {
    data object Ready : AsrEvent
    data class PartialText(val text: String) : AsrEvent
    data class FinalText(val text: String) : AsrEvent
    data class Error(val message: String, val cause: Throwable? = null) : AsrEvent
    data object Stopped : AsrEvent
}

/**
 * Pluggable offline speech-to-text abstraction (backed by Vosk in Phase 1;
 * swappable with Sherpa-ONNX without touching domain or UI layers).
 */
interface AsrEngine {
    val events: Flow<AsrEvent>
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
