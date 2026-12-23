package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SpeechSmokeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `asr config defaults to 16kHz PCM English with AEC and noisy room filter off`() {
        val config = AsrConfig(modelDirPath = "/tmp/model")
        assertEquals(16_000, config.sampleRateHz)
        assertEquals("en", config.languageCode)
        assertEquals(false, config.enableAec)
        assertEquals(false, config.noisyRoomFilter)
    }

    @Test
    fun `audio level calculator bounds silent and loud frames cleanly`() {
        val silent = ShortArray(160) { 0 }
        assertEquals(0f, AudioLevelCalculator.computeNormalizedRms(silent, silent.size))

        val loud = ShortArray(160) { 20_000 }
        assertEquals(1f, AudioLevelCalculator.computeNormalizedRms(loud, loud.size))

        val moderate = ShortArray(160) { 3_000 }
        val level = AudioLevelCalculator.computeNormalizedRms(moderate, moderate.size)
        assertTrue(abs(level - 0.5f) < 0.01f)
    }

    @Test
    fun `transcript cleaner strips noise markers and punctuation-only artifacts`() {
        assertEquals("two two za four", TranscriptCleaner.clean("  two   two za four "))
        assertEquals("nineteen eightza one fifty two", TranscriptCleaner.clean("[noise] nineteen eightza (sigh) one fifty two"))
        assertEquals("", TranscriptCleaner.clean("... !! "))
        assertEquals("", TranscriptCleaner.clean(null))
    }

    @Test
    fun `agc normalizer amplifies quiet voice without amplifying dead silence or clipping`() {
        val nearSilence = FloatArray(512) { 0.001f }
        assertEquals(0.001f, SpeechAgcNormalizer.normalize(nearSilence)[0], 0.0001f)

        val quietSpeech = FloatArray(512) { if (it % 2 == 0) 0.015f else -0.015f }
        val boosted = SpeechAgcNormalizer.normalize(quietSpeech)
        assertTrue(abs(SpeechAgcNormalizer.computeRms(boosted) - 0.08f) < 0.01f)

        val loudSpeech = FloatArray(512) { 0.25f }
        val untouched = SpeechAgcNormalizer.normalize(loudSpeech)
        assertEquals(0.25f, untouched[0], 0.0001f)
    }

    @Test
    fun `pcm float converter scales 16-bit PCM into normalized float bounds`() {
        val samples = shortArrayOf(0, Short.MAX_VALUE, Short.MIN_VALUE, 16_384)
        val floats = PcmFloatConverter.toNormalizedFloats(samples, length = 4)
        assertEquals(4, floats.size)
        assertEquals(0f, floats[0], 0.0001f)
        assertEquals(32767f / 32768f, floats[1], 0.0001f)
        assertEquals(-1.0f, floats[2], 0.0001f)
        assertEquals(0.5f, floats[3], 0.0001f)
    }

    @Test
    fun `sherpa parakeet paths resolves model tokens and silero vad from model dir`() {
        val modelDir = tempFolder.newFolder("parakeet-pack")
        assertNull(SherpaParakeetPaths.resolveFromDirectory(modelDir))

        modelDir.resolve("model.int8.onnx").writeText("nemo")
        modelDir.resolve("tokens.txt").writeText("tok")
        assertNull(SherpaParakeetPaths.resolveFromDirectory(modelDir))

        modelDir.resolve("silero_vad.onnx").writeText("vad")
        val resolved = SherpaParakeetPaths.resolveFromDirectory(modelDir)
        assertTrue(resolved != null)
        assertTrue(resolved!!.modelPath.endsWith("model.int8.onnx"))
        assertTrue(resolved.tokensPath.endsWith("tokens.txt"))
        assertTrue(resolved.sileroVadPath.endsWith("silero_vad.onnx"))
    }

    @Test
    fun `high pass filter attenuates 50Hz fan hum while preserving 350Hz child voice band`() {
        val sampleRate = 16_000
        val fan50Hz = FloatArray(sampleRate) { i ->
            0.20f * sin(2.0 * PI * 50.0 * i / sampleRate).toFloat()
        }
        val speech350Hz = FloatArray(sampleRate) { i ->
            0.20f * sin(2.0 * PI * 350.0 * i / sampleRate).toFloat()
        }

        val hpfFan = SpeechHighPassFilter().process(fan50Hz)
        val hpfSpeech = SpeechHighPassFilter().process(speech350Hz)

        // Compare steady-state tail after initial 100ms settle
        val fanInRms = SpeechAgcNormalizer.computeRms(fan50Hz, 2000, sampleRate)
        val fanOutRms = SpeechAgcNormalizer.computeRms(hpfFan, 2000, sampleRate)
        val speechInRms = SpeechAgcNormalizer.computeRms(speech350Hz, 2000, sampleRate)
        val speechOutRms = SpeechAgcNormalizer.computeRms(hpfSpeech, 2000, sampleRate)

        assertTrue("Expected 50Hz fan hum damped strongly, got ${fanOutRms / fanInRms}", fanOutRms < fanInRms * 0.35f)
        assertTrue("Expected 350Hz voice preserved, got ${speechOutRms / speechInRms}", speechOutRms > speechInRms * 0.92f)
    }

    @Test
    fun `adaptive vad gate prevents steady fan latching while keeping quiet whispers and loud voice`() {
        val quietGate = AdaptiveVadGate()
        repeat(20) {
            quietGate.evaluate(sileroSpeechDetected = false, frameRms = 0.004f, currentlyInSpeech = false)
        }
        assertTrue(quietGate.evaluate(sileroSpeechDetected = true, frameRms = 0.005f, currentlyInSpeech = false))

        val noisyGate = AdaptiveVadGate()
        // Steady 0.035 RMS ambient noise even if Silero falsely detects 0.16+ continuously
        var lastDecision = false
        repeat(32) {
            lastDecision = noisyGate.evaluate(sileroSpeechDetected = true, frameRms = 0.035f, currentlyInSpeech = lastDecision)
        }
        assertTrue("Expected room floor >= 0.025, got ${noisyGate.estimatedNoiseRms}", noisyGate.estimatedNoiseRms >= 0.025f)
        assertEquals(false, lastDecision)
        // Actual voice rising clearly above the noise floor still enters immediately
        assertTrue(noisyGate.evaluate(sileroSpeechDetected = true, frameRms = 0.085f, currentlyInSpeech = false))
    }

    @Test
    fun `adaptive vad gate ignores brief opening speaker tail and admits soft child speech`() {
        val gate = AdaptiveVadGate()
        // Simulate 4 opening frames (128ms) of speaker TTS tail reverberation before room settles
        repeat(4) {
            gate.evaluate(sileroSpeechDetected = true, frameRms = 0.15f, currentlyInSpeech = false)
        }
        repeat(10) {
            gate.evaluate(sileroSpeechDetected = false, frameRms = 0.004f, currentlyInSpeech = false)
        }
        assertTrue("Opening speaker tail must not poison noise floor: ${gate.estimatedNoiseRms}", gate.estimatedNoiseRms <= 0.009f)
        assertTrue("Soft 0.025 child speech must still enter after TTS tail", gate.evaluate(sileroSpeechDetected = true, frameRms = 0.025f, currentlyInSpeech = false))
    }

    @Test
    fun `windowed agc boosts trailing soft child speech after a loud utensil clang`() {
        val sampleRate = 16_000
        val total = 24_000 // 1.5s
        val buffer = FloatArray(total) { i ->
            if (i < 2048) {
                if (i % 2 == 0) 0.45f else -0.45f // Sharp clang in first 128ms window
            } else {
                if (i % 2 == 0) 0.015f else -0.015f // Soft child speech in trailing windows
            }
        }

        val normalized = SpeechAgcNormalizer.normalize(buffer, ambientNoiseRms = 0.006f)
        val trailingRms = SpeechAgcNormalizer.computeRms(normalized, 6144, total)

        assertTrue("Expected soft trailing voice boosted toward 0.08, got $trailingRms", trailingRms >= 0.06f)
        assertTrue("Expected loud clang peak safely below 0.96", normalized.maxOf { abs(it) } <= 0.951f)
    }

    @Test
    fun `speech vad preprocessor boosts soft 0_005 frames without clipping loud voice`() {
        val soft = FloatArray(512) { i -> if (i % 2 == 0) 0.005f else -0.005f }
        val softPrepared = SpeechVadPreprocessor.prepareForVad(soft)
        val softRms = SpeechAgcNormalizer.computeRms(softPrepared)
        assertTrue("Expected ~4x soft pre-VAD gain (got $softRms)", softRms in 0.018f..0.022f)

        val loud = FloatArray(512) { i -> if (i % 2 == 0) 0.60f else -0.60f }
        val loudPrepared = SpeechVadPreprocessor.prepareForVad(loud)
        assertTrue("Expected loud peak capped <= 0.851 without hard square clipping", loudPrepared.maxOf { abs(it) } <= 0.851f)
    }

    @Test
    fun `windowed agc boosts very soft 0_003 child voice while sparing quiet ambient noise`() {
        val sampleRate = 16_000
        val total = 16_000 // 1.0s
        val buffer = FloatArray(total) { i ->
            if (i < 8_000) {
                if (i % 2 == 0) 0.0015f else -0.0015f // Pure quiet noise floor below 0.002 * 1.12
            } else {
                if (i % 2 == 0) 0.003f else -0.003f // Very soft child voice
            }
        }

        val normalized = SpeechAgcNormalizer.normalize(buffer, ambientNoiseRms = 0.002f)
        val noiseRms = SpeechAgcNormalizer.computeRms(normalized, 0, 6144)
        val softVoiceRms = SpeechAgcNormalizer.computeRms(normalized, 10240, total)

        assertTrue("Noise floor must stay quiet (< 0.0022), got $noiseRms", noiseRms < 0.0022f)
        assertTrue("Very soft 0.003 child voice must boost >= 0.035, got $softVoiceRms", softVoiceRms >= 0.035f)
    }
}
