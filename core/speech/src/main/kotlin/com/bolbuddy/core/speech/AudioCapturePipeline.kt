package com.bolbuddy.core.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Single captured 16-bit PCM audio buffer with normalized RMS amplitude (`0f..1f`).
 */
data class AudioFrame(
    val samples: ShortArray,
    val length: Int,
    val normalizedRms: Float,
)

/**
 * Computes normalized speech loudness from 16-bit PCM buffers for visual feedback.
 */
object AudioLevelCalculator {
    private const val SPEECH_SCALE_DIVISOR = 6_000f

    fun computeNormalizedRms(samples: ShortArray, length: Int): Float {
        if (length <= 0 || samples.isEmpty()) return 0f
        val count = minOf(length, samples.size)
        var sumSquares = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSquares += s * s
        }
        val rms = sqrt(sumSquares / count).toFloat()
        return (rms / SPEECH_SCALE_DIVISOR).coerceIn(0f, 1f)
    }
}

/**
 * Captures 16 kHz mono 16-bit PCM microphone audio on a dedicated audio-priority loop
 * decoupled from downstream ASR decoding via a buffered channel so frames never stall or drop.
 */
class AudioCapturePipeline {

    @SuppressLint("MissingPermission")
    fun capture(sampleRateHz: Int = 16_000, enableAec: Boolean = false): Flow<AudioFrame> = channelFlow {
        val minBufferBytes = AudioRecord.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBufferBytes == AudioRecord.ERROR || minBufferBytes == AudioRecord.ERROR_BAD_VALUE) {
            throw IllegalStateException("AudioRecord buffer size unsupported for $sampleRateHz Hz")
        }

        val frameSamples = SILERO_WINDOW_SAMPLES // 512 samples = 32ms at 16kHz (1:1 Silero VAD window alignment)
        val recordBufferBytes = maxOf(minBufferBytes * 2, frameSamples * 16)

        val audioRecord = createAudioRecord(sampleRateHz, recordBufferBytes)
        var aec: AcousticEchoCanceler? = null

        try {
            if (enableAec && AcousticEchoCanceler.isAvailable()) {
                aec = runCatching {
                    AcousticEchoCanceler.create(audioRecord.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            }
            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("AudioRecord failed to initialize")
            }

            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            audioRecord.startRecording()
            val buffer = ShortArray(frameSamples)

            while (isActive) {
                val read = audioRecord.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val rms = AudioLevelCalculator.computeNormalizedRms(buffer, read)
                    trySend(AudioFrame(samples = buffer.copyOf(read), length = read, normalizedRms = rms))
                } else if (read < 0) {
                    throw IllegalStateException("AudioRecord read error: $read")
                }
            }
        } finally {
            runCatching { aec?.release() }
            runCatching {
                if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop()
                }
            }
            runCatching { audioRecord.release() }
        }
    }.buffer(capacity = CAPTURE_CHANNEL_CAPACITY).flowOn(Dispatchers.IO)

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(sampleRateHz: Int, bufferBytes: Int): AudioRecord {
        // Prefer raw MIC so hardware VOICE_RECOGNITION noise gates don't clip soft syllables ("za", "six").
        val primary = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes,
        )
        if (primary.state == AudioRecord.STATE_INITIALIZED) {
            return primary
        }
        primary.release()
        return AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes,
        )
    }

    private companion object {
        const val SILERO_WINDOW_SAMPLES = 512
        const val CAPTURE_CHANNEL_CAPACITY = 256
    }
}
