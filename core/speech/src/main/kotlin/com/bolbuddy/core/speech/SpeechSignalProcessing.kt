package com.bolbuddy.core.speech

import kotlin.math.sqrt

/**
 * Cleans recognized transcript strings from Sherpa-ONNX offline CTC decoders.
 */
object TranscriptCleaner {

    private val bracketNoiseRegex = Regex("""(\[[^\]]*\]|\([^)]*\)|\*[^*]*\*)""")
    private val whitespaceRegex = Regex("""\s+""")

    /**
     * Strips stray non-speech markers and normalizes whitespace, returning `""` if no
     * alphanumeric speech content remains.
     */
    fun clean(rawText: String?): String {
        if (rawText.isNullOrBlank()) return ""
        val stripped = rawText
            .replace(bracketNoiseRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
        if (stripped.isEmpty() || stripped.all { !it.isLetterOrDigit() }) return ""
        return stripped
    }
}

/**
 * Converts 16-bit signed PCM arrays into normalized `[-1.0f, 1.0f]` float samples required by Sherpa-ONNX.
 */
object PcmFloatConverter {
    private const val PCM_SCALE = 32768.0f

    fun toNormalizedFloats(samples: ShortArray, length: Int): FloatArray {
        val count = minOf(length, samples.size).coerceAtLeast(0)
        val out = FloatArray(count)
        for (i in 0 until count) {
            out[i] = samples[i] / PCM_SCALE
        }
        return out
    }
}

/**
 * Noise-gated Automatic Gain Control (AGC) normalizing soft child voices (~`0.01..0.04` RMS)
 * toward a clean ASR operating range (~`0.08` RMS) without amplifying dead background silence.
 */
object SpeechAgcNormalizer {
    private const val DEFAULT_TARGET_RMS = 0.08f
    private const val DEFAULT_MIN_VOICE_RMS = 0.004f
    private const val DEFAULT_MAX_GAIN = 8.0f
    private const val PEAK_CLAMP = 0.95f

    fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (sample in samples) {
            sumSquares += sample * sample
        }
        return sqrt(sumSquares / samples.size).toFloat()
    }

    fun normalize(
        samples: FloatArray,
        targetRms: Float = DEFAULT_TARGET_RMS,
        minVoiceRms: Float = DEFAULT_MIN_VOICE_RMS,
        maxGain: Float = DEFAULT_MAX_GAIN,
    ): FloatArray {
        if (samples.isEmpty()) return samples
        val rms = computeRms(samples)
        if (rms < minVoiceRms) return samples
        val gain = (targetRms / rms).coerceIn(1.0f, maxGain)
        if (gain <= 1.05f) return samples
        val out = FloatArray(samples.size)
        for (i in samples.indices) {
            out[i] = (samples[i] * gain).coerceIn(-PEAK_CLAMP, PEAK_CLAMP)
        }
        return out
    }
}
