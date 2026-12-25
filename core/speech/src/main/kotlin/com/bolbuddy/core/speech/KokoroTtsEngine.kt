package com.bolbuddy.core.speech

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * Mithu's own voice: Kokoro, made on the phone and the same on every phone (ADR-016).
 *
 * [phoneVoice] speaks instead whenever this voice is not downloaded, not loaded yet, or more than the phone can
 * handle, so the app is never silent. [onTooSlow] is told when the phone turns out to be too weak for it.
 */
class KokoroTtsEngine(
    context: Context,
    private val phoneVoice: TtsEngine,
    private val onTooSlow: () -> Unit = {},
) : TtsEngine {

    private class Voice(val tts: OfflineTts, private val phonemizer: Phonemizer) {
        fun pieces(text: String, languageTag: String): List<String> =
            speechPieces(phonemizer.sentences(text, hindi = languageTag.startsWith(HINDI, ignoreCase = true)))
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = SpeechCache(File(appContext.cacheDir, CACHE_DIR))

    /** The model makes one sound at a time, and must not be released while it does. */
    private val modelLock = Mutex()
    private var loading: Job? = null

    @Volatile
    private var voice: Voice? = null

    /** The sounds of the line being spoken. Replacing it is what ends a line early. */
    private val speaking = AtomicReference<Channel<FloatArray>?>()

    /** Gets the voice in [modelDir] ready in the background, or lets go of it when [modelDir] is `null`. */
    fun use(modelDir: String?) {
        loading?.cancel()
        loading = scope.launch {
            modelLock.withLock {
                voice?.tts?.release()
                voice = null
                if (modelDir == null) return@withLock
                try {
                    voice = load(File(modelDir))
                } catch (e: IOException) {
                    Log.e(TAG, "the voice pack is damaged", e) // the phone's own voice goes on speaking
                }
            }
        }
    }

    override suspend fun checkAvailability(languageTag: String): TtsVoiceAvailability {
        if (voice != null) return TtsVoiceAvailability.READY
        val phone = phoneVoice.checkAvailability(languageTag)
        if (phone == TtsVoiceAvailability.READY) return phone
        loading?.join() // the phone cannot speak this language, so waiting for Mithu beats saying nothing
        return if (voice != null) TtsVoiceAvailability.READY else phone
    }

    override suspend fun prepare(text: String, languageTag: String) = withContext(Dispatchers.Default) {
        loading?.join()
        val voice = voice ?: return@withContext
        for (piece in voice.pieces(text, languageTag)) {
            ensureActive()
            if (!cache.has(cacheKey(piece))) make(voice, piece)
        }
    }

    override suspend fun speak(text: String, languageTag: String) {
        val voice = voice ?: return phoneVoice.speak(text, languageTag)
        stop()
        val sounds = Channel<FloatArray>(Channel.UNLIMITED)
        speaking.set(sounds)
        // Made ahead of the playing, so a line has no gaps, and outside this call, so that stopping never waits for it.
        val maker = scope.launch {
            try {
                for (piece in voice.pieces(text, languageTag)) {
                    sounds.send(cache.read(cacheKey(piece)) ?: make(voice, piece) ?: break)
                }
                sounds.close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "could not make the sound", e)
                sounds.close(e)
            }
        }
        try {
            withContext(Dispatchers.IO) { play(sounds) }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // otherwise only stop() was called, and the line simply ends
        } catch (e: Exception) {
            phoneVoice.speak(text, languageTag)
        } finally {
            maker.cancel()
            speaking.compareAndSet(sounds, null)
        }
    }

    override fun stop() {
        speaking.getAndSet(null)?.cancel()
        phoneVoice.stop()
    }

    override fun release() {
        stop()
        use(null)
        phoneVoice.release()
    }

    private suspend fun load(dir: File): Voice? {
        val model = File(dir, MODEL_FILE)
        // The speech library ends the whole app when a file is missing, so look first.
        for (file in listOf(MODEL_FILE, VOICES_FILE, TOKENS_FILE, LEXICON_FILE)) {
            if (File(dir, file).length() == 0L) throw IOException("$file is missing")
        }
        if (!hasRoomFor(model.length())) {
            Log.i(TAG, "not enough free memory for the voice now")
            return null
        }
        val started = SystemClock.elapsedRealtime()
        val tokens = File(dir, TOKENS_FILE)
        val known = tokens.readLines().mapNotNull { it.substringBeforeLast(' ', "").singleOrNull() }.toSet()
        val words = WordList(File(dir, LEXICON_FILE).readBytes())
        val tts = OfflineTts(
            config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = model.path,
                        voices = File(dir, VOICES_FILE).path,
                        tokens = tokens.path,
                    ),
                    numThreads = Runtime.getRuntime().availableProcessors().coerceAtMost(MAX_THREADS),
                ),
            ),
        )
        val loadedMs = SystemClock.elapsedRealtime() - started
        generate(tts, TRIAL_LINE) // the first run is always slow
        // The app has just started, so the phone may be busy with other things: one bad result proves nothing.
        var load = workPerSecond(tts)
        repeat(MAX_TRIALS - 1) {
            if (load > MAX_LOAD) {
                delay(TRIAL_PAUSE_MS)
                load = workPerSecond(tts)
            }
        }
        Log.i(TAG, "voice loaded in $loadedMs ms, one second of speech takes $load s")
        if (load > MAX_LOAD) {
            tts.release()
            onTooSlow()
            return null
        }
        return Voice(tts, Phonemizer(words::find, known))
    }

    /** Seconds this phone needs to make one second of speech. */
    private fun workPerSecond(tts: OfflineTts): Float {
        val started = SystemClock.elapsedRealtime()
        val seconds = generate(tts, TRIAL_LINE).size / SAMPLE_RATE.toFloat()
        return (SystemClock.elapsedRealtime() - started) / 1000f / seconds
    }

    private fun hasRoomFor(modelBytes: Long): Boolean {
        val memory = ActivityManager.MemoryInfo()
        appContext.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return memory.availMem - memory.threshold > modelBytes * MEMORY_PER_MODEL_BYTE
    }

    /** `null` when [voice] was let go in the meantime. */
    private suspend fun make(voice: Voice, piece: String): FloatArray? = modelLock.withLock {
        if (this.voice !== voice) return null
        generate(voice.tts, piece)
    }.also { cache.write(cacheKey(piece), it) }

    /** Holds all that shapes the sound, so a changed voice never plays old sounds. */
    private fun cacheKey(piece: String) = "$SPEAKER_HF_BETA|$SPEED|$GAIN|$piece"

    private fun generate(tts: OfflineTts, piece: String): FloatArray {
        val config = GenerationConfig(
            speed = SPEED,
            sid = SPEAKER_HF_BETA,
            phonemeCodepoints = arrayOf(piece.codePoints().toArray()),
        )
        val samples = tts.generateWithConfig(piece, config).samples
        for (i in samples.indices) samples[i] = (samples[i] * GAIN).coerceIn(-1f, 1f)
        return samples
    }

    private suspend fun play(sounds: Channel<FloatArray>) {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minBytes = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val bufferFrames = maxOf(minBytes / Float.SIZE_BYTES, STEP_FRAMES * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferFrames * Float.SIZE_BYTES)
            .build()
        try {
            track.play()
            var written = 0
            for (samples in sounds) {
                for (from in samples.indices step STEP_FRAMES) {
                    if (speaking.get() !== sounds) return
                    currentCoroutineContext().ensureActive()
                    written += track.write(samples, from, minOf(STEP_FRAMES, samples.size - from), AudioTrack.WRITE_BLOCKING)
                }
            }
            // Android starts a track only when its buffer is full, so silence pushes the last words out.
            track.write(FloatArray(bufferFrames), 0, bufferFrames, AudioTrack.WRITE_BLOCKING)
            withTimeoutOrNull(MAX_DRAIN_MS) {
                while (speaking.get() === sounds && track.playbackHeadPosition < written) delay(POLL_MS)
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
    }

    companion object {
        /** Files in the voice pack. */
        const val MODEL_FILE = "model.onnx"
        const val VOICES_FILE = "voices.bin"
        const val TOKENS_FILE = "tokens.txt"
        const val LEXICON_FILE = "lexicon-us-en.txt"

        /** Whether this phone has the memory for the voice at all. Its speed shows only once the voice is tried. */
        fun fitsOn(context: Context): Boolean {
            val manager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
            return !manager.isLowRamDevice && memory.totalMem >= MIN_TOTAL_MEMORY
        }

        private const val TAG = "MithuVoice"
        private const val CACHE_DIR = "mithu_voice"
        private const val HINDI = "hi"

        /** The Hindi voice the user chose by ear. It speaks English with an Indian accent. */
        private const val SPEAKER_HF_BETA = 32

        /** Slower than normal speech (1.0), so a child can follow every word. */
        private const val SPEED = 0.85f

        /** This voice is quieter than other sounds; its loudest moments reach about 0.75. */
        private const val GAIN = 1.25f
        private const val SAMPLE_RATE = 24_000

        /** A tenth of a second: how soon the voice falls silent after stop. */
        private const val STEP_FRAMES = SAMPLE_RATE / 10
        private const val MAX_THREADS = 4
        private const val MAX_DRAIN_MS = 1_000L
        private const val POLL_MS = 20L

        /** "नमस्ते, चलो पढ़ते हैं।" */
        private const val TRIAL_LINE = "nəmˈʌsteː, cˈʌloː pˈʌr.ʰteː hɛ̃."

        /** Seconds of work for one second of speech. Above this, lines would come late and break up. */
        private const val MAX_LOAD = 0.9f
        private const val MAX_TRIALS = 3
        private const val TRIAL_PAUSE_MS = 3_000L

        /** A "3 GB" phone reports about 2.7; the voice, the listening model and Android itself need that much. */
        private const val MIN_TOTAL_MEMORY = 2_600_000_000L

        /** Free memory needed, as a multiple of the model file. */
        private const val MEMORY_PER_MODEL_BYTE = 2
    }
}
