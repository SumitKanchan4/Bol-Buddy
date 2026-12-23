package com.bolbuddy.core.speech

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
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
 * Stateful 2nd-order Butterworth high-pass filter (`~95 Hz`) attenuating ceiling-fan hum,
 * AC/vehicle rumble, DC offset, and breath thuds while leaving child speech (`200+ Hz`) lossless.
 */
class SpeechHighPassFilter(
    cutoffHz: Float = DEFAULT_CUTOFF_HZ,
    sampleRateHz: Int = 16_000,
) {
    private val b0: Float
    private val b1: Float
    private val b2: Float
    private val a1: Float
    private val a2: Float

    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    init {
        val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRateHz.toDouble()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val q = 0.7071067811865476 // Butterworth Q = 1 / sqrt(2)
        val alpha = sinW0 / (2.0 * q)
        val a0 = 1.0 + alpha

        b0 = (((1.0 + cosW0) / 2.0) / a0).toFloat()
        b1 = (-(1.0 + cosW0) / a0).toFloat()
        b2 = b0
        a1 = ((-2.0 * cosW0) / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
    }

    /** Clears filter delay line between capture restarts. */
    fun reset() {
        x1 = 0f
        x2 = 0f
        y1 = 0f
        y2 = 0f
    }

    /** Filters [samples] in place cleanly across continuous frames. */
    fun processInPlace(samples: FloatArray) {
        for (i in samples.indices) {
            val x0 = samples[i]
            val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
            samples[i] = y0
        }
    }

    /** Returns a filtered copy without mutating [samples]. */
    fun process(samples: FloatArray): FloatArray = samples.copyOf().also(::processInPlace)

    private companion object {
        const val DEFAULT_CUTOFF_HZ = 95f
    }
}

/**
 * Tracks ambient background noise RMS over a rolling 2-second percentile floor and prevents
 * steady household noise (fans, traffic, ambient chatter) from latching Silero VAD continuously.
 */
class AdaptiveVadGate {
    private val history = FloatArray(HISTORY_CAPACITY)
    private val scratch = FloatArray(HISTORY_CAPACITY)
    private var historyWriteIdx = 0
    private var historyCount = 0
    private var frameCounter = 0

    var estimatedNoiseRms: Float = 0.004f
        private set

    fun reset() {
        history.fill(0f)
        historyWriteIdx = 0
        historyCount = 0
        frameCounter = 0
        estimatedNoiseRms = 0.004f
    }

    /**
     * Combines Silero probability [sileroSpeechDetected] with post-HPF [frameRms] SNR hysteresis.
     */
    fun evaluate(
        sileroSpeechDetected: Boolean,
        frameRms: Float,
        currentlyInSpeech: Boolean,
    ): Boolean {
        history[historyWriteIdx] = frameRms
        historyWriteIdx = (historyWriteIdx + 1) % HISTORY_CAPACITY
        if (historyCount < HISTORY_CAPACITY) historyCount++
        frameCounter++

        // Wait until at least 10 frames (~320ms) accumulate before updating p20 noise floor so
        // 1-4 frames of speaker TTS reverb tail never spike estimatedNoiseRms during early turn startup.
        if (historyCount >= 10 && (historyCount <= 16 || frameCounter % 4 == 0)) {
            val p20 = computeLowerPercentile(historyCount)
            val alpha = if (historyCount <= 16) 0.35f else 0.14f
            estimatedNoiseRms = ((1f - alpha) * estimatedNoiseRms + alpha * p20)
                .coerceIn(MIN_TRACKED_NOISE_RMS, MAX_TRACKED_NOISE_RMS)
        }

        if (!sileroSpeechDetected) return false

        // Quiet room: preserve full whisper sensitivity as in Phase 1.
        if (estimatedNoiseRms <= QUIET_ROOM_NOISE_RMS) {
            return frameRms >= MIN_QUIET_SPEECH_RMS
        }

        // Noisy room: require speech to lift above the rolling room floor so steady fan/traffic does not latch.
        val snrMultiplier = if (currentlyInSpeech) HOLD_SNR_MULTIPLIER else ENTRY_SNR_MULTIPLIER
        return frameRms >= estimatedNoiseRms * snrMultiplier
    }

    private fun computeLowerPercentile(count: Int): Float {
        if (count <= 0) return 0f
        System.arraycopy(history, 0, scratch, 0, count)
        scratch.sort(0, count)
        val idx = ((count - 1) * NOISE_PERCENTILE).toInt().coerceIn(0, count - 1)
        return scratch[idx]
    }

    private companion object {
        const val HISTORY_CAPACITY = 64 // ~2.05 s at 32 ms/frame
        const val NOISE_PERCENTILE = 0.20f
        const val MIN_TRACKED_NOISE_RMS = 0.002f
        const val MAX_TRACKED_NOISE_RMS = 0.075f
        const val QUIET_ROOM_NOISE_RMS = 0.009f
        const val MIN_QUIET_SPEECH_RMS = 0.002f
        const val ENTRY_SNR_MULTIPLIER = 1.35f
        const val HOLD_SNR_MULTIPLIER = 1.12f
    }
}

/**
 * Scales ultra-quiet microphone frames (`~0.004..0.015` RMS) into Silero VAD's optimal
 * sensitivity range without hard-clipping loud close-talk speech.
 */
object SpeechVadPreprocessor {
    private const val PRE_VAD_GAIN = 4.0f
    private const val PEAK_SAFE_CEILING = 0.85f
    private const val MIN_ACTIVE_PEAK = 1e-5f

    fun prepareForVad(
        samples: FloatArray,
        out: FloatArray = FloatArray(samples.size),
    ): FloatArray {
        var maxAbs = 0f
        for (i in samples.indices) {
            val magnitude = abs(samples[i])
            if (magnitude > maxAbs) maxAbs = magnitude
        }
        val gain = if (maxAbs > MIN_ACTIVE_PEAK) {
            minOf(PRE_VAD_GAIN, PEAK_SAFE_CEILING / maxAbs)
        } else {
            1.0f
        }
        for (i in samples.indices) {
            out[i] = samples[i] * gain
        }
        return out
    }
}

/**
 * Transient-resistant windowed Automatic Gain Control (AGC) normalizing soft child voices
 * (~`0.005..0.04` RMS) toward `0.08` RMS per `~128 ms` sub-window so a single sudden horn
 * or utensil clang never crushes gain for softer words in the same utterance.
 */
object SpeechAgcNormalizer {
    private const val DEFAULT_TARGET_RMS = 0.08f
    private const val DEFAULT_MIN_VOICE_RMS = 0.0018f
    private const val DEFAULT_MAX_GAIN = 14.0f
    private const val WINDOW_SAMPLES = 2048 // 128 ms at 16 kHz
    private const val AMBIENT_FLOOR_MULTIPLIER = 1.12f
    private const val PEAK_CLAMP = 0.95f

    fun computeRms(samples: FloatArray, start: Int = 0, endExclusive: Int = samples.size): Float {
        val count = (endExclusive - start).coerceAtLeast(0)
        if (count == 0 || samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (i in start until endExclusive) {
            val sample = samples[i]
            sumSquares += sample * sample
        }
        return sqrt(sumSquares / count).toFloat()
    }

    fun normalize(
        samples: FloatArray,
        targetRms: Float = DEFAULT_TARGET_RMS,
        minVoiceRms: Float = DEFAULT_MIN_VOICE_RMS,
        maxGain: Float = DEFAULT_MAX_GAIN,
        ambientNoiseRms: Float = 0f,
    ): FloatArray {
        if (samples.isEmpty()) return samples
        val floor = maxOf(minVoiceRms, ambientNoiseRms * AMBIENT_FLOOR_MULTIPLIER)

        // Short frames (e.g., 512-sample smoke buffers) take single-window gain directly.
        if (samples.size <= WINDOW_SAMPLES) {
            val rms = computeRms(samples)
            if (rms < floor) return samples
            val gain = (targetRms / rms).coerceIn(1.0f, maxGain)
            if (gain <= 1.05f) return samples
            val out = FloatArray(samples.size)
            for (i in samples.indices) {
                out[i] = (samples[i] * gain).coerceIn(-PEAK_CLAMP, PEAK_CLAMP)
            }
            return out
        }

        val numWindows = (samples.size + WINDOW_SAMPLES - 1) / WINDOW_SAMPLES
        val windowGains = FloatArray(numWindows) { 1.0f }
        var anyBoost = false
        for (w in 0 until numWindows) {
            val s0 = w * WINDOW_SAMPLES
            val s1 = minOf(samples.size, s0 + WINDOW_SAMPLES)
            val wRms = computeRms(samples, s0, s1)
            if (wRms >= floor) {
                val g = (targetRms / wRms).coerceIn(1.0f, maxGain)
                if (g > 1.05f) {
                    windowGains[w] = g
                    anyBoost = true
                }
            }
        }
        if (!anyBoost) return samples

        val out = FloatArray(samples.size)
        for (w in 0 until numWindows) {
            val s0 = w * WINDOW_SAMPLES
            val s1 = minOf(samples.size, s0 + WINDOW_SAMPLES)
            val gPrev = if (w > 0) windowGains[w - 1] else windowGains[w]
            val gCurr = windowGains[w]
            val span = (s1 - s0).coerceAtLeast(1)
            for (i in s0 until s1) {
                val frac = (i - s0).toFloat() / span.toFloat()
                val gain = gPrev + (gCurr - gPrev) * frac
                out[i] = (samples[i] * gain).coerceIn(-PEAK_CLAMP, PEAK_CLAMP)
            }
        }
        return out
    }
}
