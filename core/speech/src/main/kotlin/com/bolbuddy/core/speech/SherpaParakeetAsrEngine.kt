package com.bolbuddy.core.speech

import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Resolved local file paths inside an unpacked Sherpa-ONNX Parakeet TDT-CTC 110M + Silero VAD pack.
 */
data class SherpaParakeetPaths(
    val modelPath: String,
    val tokensPath: String,
    val sileroVadPath: String,
) {
    companion object {
        fun resolveFromDirectory(dir: File): SherpaParakeetPaths? {
            if (!dir.isDirectory) return null
            val files = dir.listFiles().orEmpty()
            val model = files.firstOrNull { it.isFile && it.name == "model.int8.onnx" }
                ?: files.firstOrNull { it.isFile && it.name == "model.onnx" }
                ?: return null
            val tokens = files.firstOrNull { it.isFile && it.name == "tokens.txt" }
                ?: return null
            val vad = files.firstOrNull { it.isFile && it.name == "silero_vad.onnx" }
                ?: return null
            return SherpaParakeetPaths(
                modelPath = model.absolutePath,
                tokensPath = tokens.absolutePath,
                sileroVadPath = vad.absolutePath,
            )
        }
    }
}

/**
 * Thread-safe singleton cache holding the initialized Sherpa-ONNX [OfflineRecognizer]
 * (`Parakeet TDT-CTC 110M INT8`) and Silero [Vad] across practice sessions.
 */
class SherpaModelCache(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal data class LoadedEngines(
        val recognizer: OfflineRecognizer,
        val vadModelConfig: VadModelConfig,
    )

    private val mutex = Mutex()
    private var cachedKey: String? = null
    private var cachedEngines: LoadedEngines? = null

    /** Preloads Parakeet 110M + Silero VAD in background so practice startup is immediate. */
    suspend fun preload(modelDirPath: String) {
        getOrLoad(modelDirPath)
    }

    internal suspend fun getOrLoad(modelDirPath: String): LoadedEngines = mutex.withLock {
        val current = cachedEngines
        if (current != null && cachedKey == modelDirPath) {
            return@withLock current
        }

        withContext(ioDispatcher) {
            val startedMs = System.currentTimeMillis()
            val paths = SherpaParakeetPaths.resolveFromDirectory(File(modelDirPath))
                ?: throw IllegalStateException("Incomplete Sherpa Parakeet model directory: $modelDirPath")

            releaseLocked()

            val nemoConfig = OfflineNemoEncDecCtcModelConfig().apply {
                model = paths.modelPath
            }

            val modelConfig = OfflineModelConfig().apply {
                nemo = nemoConfig
                tokens = paths.tokensPath
                numThreads = 4
                debug = false
                provider = "cpu"
            }

            val recognizerConfig = OfflineRecognizerConfig().apply {
                this.modelConfig = modelConfig
                decodingMethod = "greedy_search"
            }

            val sileroConfig = SileroVadModelConfig().apply {
                model = paths.sileroVadPath
                threshold = VAD_THRESHOLD
                minSilenceDuration = 0.25f
                minSpeechDuration = 0.08f
                windowSize = 512
                // Keep VAD continuous; SherpaParakeetAsrEngine manages rolling utterance commits directly.
                maxSpeechDuration = 30.0f
            }

            val vadConfig = VadModelConfig().apply {
                sileroVadModelConfig = sileroConfig
                sampleRate = 16_000
                numThreads = 1
                provider = "cpu"
                debug = false
            }

            val recognizer = OfflineRecognizer(null, recognizerConfig)

            val loaded = LoadedEngines(recognizer = recognizer, vadModelConfig = vadConfig)
            cachedEngines = loaded
            cachedKey = modelDirPath
            Log.d(TAG, "Loaded NeMo CTC ASR + Silero VAD config in ${System.currentTimeMillis() - startedMs} ms")
            loaded
        }
    }

    /** Creates an isolated Silero [Vad] instance so consecutive quiz turns never inherit stale native LSTM state. */
    internal fun createFreshVad(loaded: LoadedEngines): Vad = Vad(null, loaded.vadModelConfig)

    fun release() {
        releaseLocked()
    }

    private fun releaseLocked() {
        runCatching { cachedEngines?.recognizer?.release() }
        cachedEngines = null
        cachedKey = null
    }

    private companion object {
        const val TAG = "BolBuddyASR"
        const val VAD_THRESHOLD = 0.16f
    }
}

/**
 * Offline neural [AsrEngine] powered by Sherpa-ONNX (`Apache 2.0`), Silero VAD (`MIT`),
 * and NVIDIA & Suno `Parakeet TDT-CTC 110M INT8` (`CC-BY-4.0`).
 *
 * Uses decoupled capture (`512`-sample frames) + a growing speech context window (`<= 12 s`)
 * with noise-gated AGC normalization so soft child recitations get live ~450 ms partial
 * updates without chopping words across short VAD boundaries.
 */
class SherpaParakeetAsrEngine(
    private val audioPipeline: AudioCapturePipeline = AudioCapturePipeline(),
    private val modelCache: SherpaModelCache = SherpaModelCache(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AsrEngine {

    private data class DecodeRequest(
        val samples: FloatArray,
        val epoch: Long,
        val estimatedNoiseRms: Float = 0f,
    )

    private sealed interface DecodePick {
        data class Final(val req: DecodeRequest) : DecodePick
        data class Partial(val req: DecodeRequest) : DecodePick
        data object FinalClosed : DecodePick
        data object PartialClosed : DecodePick
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val lifecycleMutex = Mutex()

    private val _events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 64)
    override val events: Flow<AsrEvent> = _events.asSharedFlow()

    private var captureJob: Job? = null
    private var decoderJob: Job? = null

    override suspend fun preloadModel(modelDirPath: String) {
        if (File(modelDirPath).isDirectory) {
            runCatching { modelCache.preload(modelDirPath) }
                .onFailure { Log.w(TAG, "ASR model preload failed: ${it.message}") }
        }
    }

    override suspend fun startListening(config: AsrConfig) {
        lifecycleMutex.withLock {
            stopActiveLocked()

            val (engines, turnVad) = try {
                val loaded = modelCache.getOrLoad(config.modelDirPath)
                val freshVad = withContext(ioDispatcher) {
                    modelCache.createFreshVad(loaded)
                }
                loaded to freshVad
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Failed to initialize NeMo CTC ASR (${config.languageCode})", t)
                _events.tryEmit(AsrEvent.Error("Failed to load offline speech model: ${t.message}", t))
                return
            }

            _events.tryEmit(AsrEvent.Ready)
            Log.d(TAG, "Offline ASR listening started (lang=${config.languageCode}, noisyFilter=${config.noisyRoomFilter})")

            val finalChannel = Channel<DecodeRequest>(capacity = Channel.UNLIMITED)
            val partialChannel = Channel<DecodeRequest>(capacity = Channel.CONFLATED)

            decoderJob = scope.launch {
                runDecoderLoop(engines, config.sampleRateHz, finalChannel, partialChannel)
            }

            val vadReleased = AtomicBoolean(false)
            fun releaseTurnVadOnce() {
                if (vadReleased.compareAndSet(false, true)) {
                    runCatching { turnVad.release() }
                }
            }

            val maxUtteranceFrames = ((config.maxUtteranceSec * config.sampleRateHz) / FRAME_SAMPLES)
                .toInt()
                .coerceAtLeast(MIN_UTTERANCE_FRAMES)

            captureJob = scope.launch {
                val highPassFilter = SpeechHighPassFilter(sampleRateHz = config.sampleRateHz)
                val vadGate = AdaptiveVadGate()
                val preRoll = ArrayDeque<FloatArray>(MAX_PRE_ROLL_CARRY)
                val utteranceFrames = ArrayList<FloatArray>(maxUtteranceFrames.coerceAtLeast(16))
                var inSpeech = false
                var silentFrames = 0
                var lastSpeechEndIdx = 0
                var framesSincePartial = 0
                var framesSinceActivityEmit = SPEECH_ACTIVITY_INTERVAL_FRAMES
                var currentEpoch = 0L
                var vadBuffer = FloatArray(FRAME_SAMPLES)
                var hbFrames = 0
                var hbSumRms = 0f
                var hbMaxRms = 0f
                var hbSileroHits = 0
                var hbGateHits = 0

                try {
                    audioPipeline.capture(
                        sampleRateHz = config.sampleRateHz,
                        enableAec = config.enableAec,
                        noisyRoomFilter = config.noisyRoomFilter,
                    ).collect { frame ->
                        _events.tryEmit(AsrEvent.Amplitude(frame.normalizedRms))
                        val floats = PcmFloatConverter.toNormalizedFloats(frame.samples, frame.length)
                        highPassFilter.processInPlace(floats)
                        val postHpfRms = SpeechAgcNormalizer.computeRms(floats)
                        if (vadBuffer.size != floats.size) {
                            vadBuffer = FloatArray(floats.size)
                        }
                        val vadInput = SpeechVadPreprocessor.prepareForVad(floats, vadBuffer)
                        turnVad.acceptWaveform(vadInput)
                        while (!turnVad.empty()) {
                            turnVad.pop()
                        }
                        val sileroSpeech = turnVad.isSpeechDetected()
                        val speechNow = vadGate.evaluate(
                            sileroSpeechDetected = sileroSpeech,
                            frameRms = postHpfRms,
                            currentlyInSpeech = inSpeech,
                        )

                        if (speechNow) {
                            if (framesSinceActivityEmit >= SPEECH_ACTIVITY_INTERVAL_FRAMES) {
                                framesSinceActivityEmit = 0
                                _events.tryEmit(AsrEvent.SpeechActivity)
                            } else {
                                framesSinceActivityEmit++
                            }
                        } else {
                            framesSinceActivityEmit = SPEECH_ACTIVITY_INTERVAL_FRAMES
                        }

                        hbFrames++
                        hbSumRms += postHpfRms
                        if (postHpfRms > hbMaxRms) hbMaxRms = postHpfRms
                        if (sileroSpeech) hbSileroHits++
                        if (speechNow) hbGateHits++
                        if (hbFrames >= HEARTBEAT_INTERVAL_FRAMES) {
                            Log.d(
                                TAG,
                                "Capture heartbeat: avgRms=${"%.4f".format(hbSumRms / hbFrames)}, " +
                                    "maxRms=${"%.4f".format(hbMaxRms)}, noise=${"%.4f".format(vadGate.estimatedNoiseRms)}, " +
                                    "silero=$hbSileroHits, gate=$hbGateHits, inSpeech=$inSpeech",
                            )
                            hbFrames = 0
                            hbSumRms = 0f
                            hbMaxRms = 0f
                            hbSileroHits = 0
                            hbGateHits = 0
                        }

                        if (!inSpeech) {
                            preRoll.addLast(floats)
                            if (preRoll.size > PRE_ROLL_FRAMES) preRoll.removeFirst()
                            if (speechNow) {
                                inSpeech = true
                                utteranceFrames.addAll(preRoll)
                                utteranceFrames.add(floats)
                                lastSpeechEndIdx = utteranceFrames.size
                                silentFrames = 0
                                framesSincePartial = 0
                            }
                        } else {
                            utteranceFrames.add(floats)
                            if (speechNow) {
                                silentFrames = 0
                                lastSpeechEndIdx = utteranceFrames.size
                            } else {
                                silentFrames++
                            }
                            framesSincePartial++

                            val uttSeconds = (utteranceFrames.size * FRAME_SAMPLES) / config.sampleRateHz.toFloat()
                            val silSeconds = (silentFrames * FRAME_SAMPLES) / config.sampleRateHz.toFloat()
                            val commitThreshold = if (uttSeconds >= LONG_UTTERANCE_SEC) {
                                config.silenceCommitLongSec
                            } else {
                                config.silenceCommitShortSec
                            }

                            val hitSilenceCommit = silSeconds >= commitThreshold && utteranceFrames.size >= MIN_UTTERANCE_FRAMES
                            val hitForcedCut = utteranceFrames.size >= maxUtteranceFrames

                            if (hitSilenceCommit || hitForcedCut) {
                                snapshotTrimmedAudio(utteranceFrames, lastSpeechEndIdx)?.let { finalAudio ->
                                    partialChannel.tryReceive() // Drop superseded partial before queuing final
                                    finalChannel.trySend(
                                        DecodeRequest(
                                            samples = finalAudio,
                                            epoch = currentEpoch,
                                            estimatedNoiseRms = vadGate.estimatedNoiseRms,
                                        ),
                                    )
                                }
                                preRoll.clear()
                                if (hitForcedCut) {
                                    // Preserve trailing frames into the next window so words across a forced 6s boundary are never split in half.
                                    val carryStart = (utteranceFrames.size - OVERLAP_CARRY_FRAMES).coerceAtLeast(0)
                                    for (idx in carryStart until utteranceFrames.size) {
                                        preRoll.addLast(utteranceFrames[idx])
                                    }
                                }
                                utteranceFrames.clear()
                                inSpeech = false
                                silentFrames = 0
                                lastSpeechEndIdx = 0
                                framesSincePartial = 0
                                currentEpoch++
                            } else if (speechNow &&
                                utteranceFrames.size >= MIN_UTTERANCE_FRAMES &&
                                framesSincePartial >= PARTIAL_INTERVAL_FRAMES
                            ) {
                                framesSincePartial = 0
                                snapshotTrimmedAudio(utteranceFrames, lastSpeechEndIdx)?.let { partialAudio ->
                                    partialChannel.trySend(
                                        DecodeRequest(
                                            samples = partialAudio,
                                            epoch = currentEpoch,
                                            estimatedNoiseRms = vadGate.estimatedNoiseRms,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    if (t !is CancellationException) {
                        Log.e(TAG, "Audio capture error", t)
                        _events.tryEmit(AsrEvent.Error("Microphone error: ${t.message}", t))
                    }
                } finally {
                    releaseTurnVadOnce()
                    if (utteranceFrames.isNotEmpty() && lastSpeechEndIdx > 0) {
                        snapshotTrimmedAudio(utteranceFrames, lastSpeechEndIdx)?.let { tail ->
                            finalChannel.trySend(
                                DecodeRequest(
                                    samples = tail,
                                    epoch = currentEpoch,
                                    estimatedNoiseRms = vadGate.estimatedNoiseRms,
                                ),
                            )
                        }
                    }
                    finalChannel.close()
                    partialChannel.close()
                }
            }.also { job ->
                job.invokeOnCompletion { cause ->
                    if (cause != null) {
                        releaseTurnVadOnce()
                    }
                }
            }
        }
    }

    override suspend fun stopListening() {
        lifecycleMutex.withLock {
            stopActiveLocked()
        }
    }

    override fun release() {
        captureJob?.cancel()
        decoderJob?.cancel()
        captureJob = null
        decoderJob = null
        scope.cancel()
    }

    private suspend fun stopActiveLocked() {
        captureJob?.cancelAndJoin()
        captureJob = null
        decoderJob?.join()
        decoderJob = null
    }

    private suspend fun runDecoderLoop(
        engines: SherpaModelCache.LoadedEngines,
        sampleRateHz: Int,
        finalChannel: Channel<DecodeRequest>,
        partialChannel: Channel<DecodeRequest>,
    ) {
        var finalClosed = false
        var partialClosed = false
        var lastPartialText = ""
        var highestFinalEpoch = -1L

        try {
            while (!finalClosed) {
                val picked = select {
                    finalChannel.onReceiveCatching { res ->
                        val value = res.getOrNull()
                        if (value != null) DecodePick.Final(value) else DecodePick.FinalClosed
                    }
                    if (!partialClosed) {
                        partialChannel.onReceiveCatching { res ->
                            val value = res.getOrNull()
                            if (value != null) DecodePick.Partial(value) else DecodePick.PartialClosed
                        }
                    }
                }

                when (picked) {
                    is DecodePick.Final -> {
                        highestFinalEpoch = maxOf(highestFinalEpoch, picked.req.epoch)
                        lastPartialText = ""
                        decodeAndEmit(
                            engines = engines,
                            rawSamples = picked.req.samples,
                            sampleRateHz = sampleRateHz,
                            ambientNoiseRms = picked.req.estimatedNoiseRms,
                            isFinal = true,
                        )
                    }
                    DecodePick.FinalClosed -> finalClosed = true
                    is DecodePick.Partial -> {
                        if (picked.req.epoch > highestFinalEpoch) {
                            val emitted = decodeAndEmit(
                                engines = engines,
                                rawSamples = picked.req.samples,
                                sampleRateHz = sampleRateHz,
                                ambientNoiseRms = picked.req.estimatedNoiseRms,
                                isFinal = false,
                                previousText = lastPartialText,
                            )
                            if (emitted != null) {
                                lastPartialText = emitted
                            }
                        }
                    }
                    DecodePick.PartialClosed -> partialClosed = true
                }
            }
        } finally {
            _events.tryEmit(AsrEvent.Stopped)
        }
    }

    private fun decodeAndEmit(
        engines: SherpaModelCache.LoadedEngines,
        rawSamples: FloatArray,
        sampleRateHz: Int,
        ambientNoiseRms: Float,
        isFinal: Boolean,
        previousText: String = "",
    ): String? {
        val rawRms = SpeechAgcNormalizer.computeRms(rawSamples)
        val normalized = SpeechAgcNormalizer.normalize(
            samples = rawSamples,
            ambientNoiseRms = ambientNoiseRms,
        )
        val startedMs = System.currentTimeMillis()
        val stream = engines.recognizer.createStream()
        return try {
            stream.acceptWaveform(normalized, sampleRateHz)
            engines.recognizer.decode(stream)
            val raw = engines.recognizer.getResult(stream).text
            val clean = TranscriptCleaner.clean(raw)
            val elapsedMs = System.currentTimeMillis() - startedMs
            val kind = if (isFinal) "FINAL" else "PARTIAL"
            Log.d(
                TAG,
                "ASR ($kind, ${elapsedMs}ms, ${rawSamples.size / 16}ms audio, rms=${"%.3f".format(rawRms)}, noise=${"%.3f".format(ambientNoiseRms)}): '$clean'",
            )
            if (isFinal) {
                if (clean.isNotEmpty()) {
                    _events.tryEmit(AsrEvent.FinalText(clean))
                } else {
                    _events.tryEmit(AsrEvent.UnrecognizedSpeech)
                }
                clean
            } else if (clean.isNotEmpty() && clean != previousText) {
                _events.tryEmit(AsrEvent.PartialText(clean))
                clean
            } else {
                null
            }
        } finally {
            stream.release()
        }
    }

    private fun snapshotTrimmedAudio(
        frames: List<FloatArray>,
        lastSpeechEndIdx: Int,
    ): FloatArray? {
        val frameCount = minOf(frames.size, lastSpeechEndIdx + TAIL_HANGOVER_FRAMES)
        if (frameCount <= 0) return null
        var totalSamples = 0
        for (i in 0 until frameCount) {
            totalSamples += frames[i].size
        }
        val out = FloatArray(totalSamples)
        var offset = 0
        for (i in 0 until frameCount) {
            val chunk = frames[i]
            chunk.copyInto(out, destinationOffset = offset)
            offset += chunk.size
        }
        return out
    }

    private companion object {
        const val TAG = "BolBuddyASR"
        const val FRAME_SAMPLES = 512
        const val PRE_ROLL_FRAMES = 10 // 320 ms
        const val OVERLAP_CARRY_FRAMES = 14 // 448 ms carry across forced boundaries
        const val MAX_PRE_ROLL_CARRY = 14
        const val TAIL_HANGOVER_FRAMES = 4 // 128 ms
        const val MIN_UTTERANCE_FRAMES = 14 // 448 ms
        const val PARTIAL_INTERVAL_FRAMES = 14 // ~448 ms
        const val SPEECH_ACTIVITY_INTERVAL_FRAMES = 12 // ~384 ms
        const val HEARTBEAT_INTERVAL_FRAMES = 32 // ~1.02 s diagnostic telemetry
        const val LONG_UTTERANCE_SEC = 4.0f
    }
}

/**
 * Phase 1 placeholder for [TtsEngine]; Phase 3 introduces Android offline TTS (`en-IN` / `hi-IN`).
 */
class NoOpTtsEngine : TtsEngine {
    override suspend fun speak(text: String, languageTag: String) = Unit
    override fun stop() = Unit
    override fun release() = Unit
}
