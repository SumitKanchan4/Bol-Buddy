package com.bolbuddy.core.speech

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Pure voice metadata descriptor enabling deterministic unit testing of voice ranking without Android stubs.
 */
data class TtsVoiceCandidate(
    val name: String,
    val language: String,
    val country: String,
    val quality: Int,
    val isNetworkRequired: Boolean,
    val isInstalled: Boolean,
)

/**
 * Pure voice-selection helper picking the highest-quality installed offline voice matching [targetLanguage].
 */
object OfflineTtsVoiceSelector {
    /**
     * Google's Indian voices that sound like a woman, as Mithu should (ADR-016). Android does not say which they are,
     * so their pitch was measured in Dec 2026: these are 233 to 273 Hz, the others 134 to 169 Hz.
     */
    private val FEMALE_VOICES = setOf("en-in-x-ahp", "en-in-x-ena", "en-in-x-enc", "hi-in-x-hia", "hi-in-x-hic")

    fun selectBestVoice(
        candidates: List<TtsVoiceCandidate>,
        targetLanguage: String,
        preferredCountry: String = "IN",
    ): TtsVoiceCandidate? {
        val langPrefix = targetLanguage.lowercase(Locale.ROOT).substringBefore('-')
        val installedLocal = candidates.filter { candidate ->
            candidate.language.lowercase(Locale.ROOT) == langPrefix &&
                !candidate.isNetworkRequired &&
                candidate.isInstalled
        }
        if (installedLocal.isEmpty()) return null

        return installedLocal.maxWithOrNull(
            compareBy<TtsVoiceCandidate>(
                { it.country.equals(preferredCountry, ignoreCase = true) },
                { voice -> FEMALE_VOICES.any { voice.name.startsWith(it, ignoreCase = true) } },
                { it.quality },
                { it.name },
            ),
        )
    }
}

/**
 * Offline [TtsEngine] backed by Android's [TextToSpeech] service, selecting local high-quality
 * `en-IN` and `hi-IN` voices when available and awaiting utterance completion safely.
 */
class AndroidOfflineTtsEngine(
    context: Context,
) : TtsEngine {

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val stateLock = Any()
    private val utteranceCounter = AtomicLong(0L)

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var initResult: CompletableDeferred<Boolean>? = null

    private var activeUtteranceId: String? = null
    private var activeContinuation: CancellableContinuation<Unit>? = null

    override suspend fun checkAvailability(languageTag: String): TtsVoiceAvailability {
        val ready = ensureInitialized()
        if (!ready) return TtsVoiceAvailability.UNAVAILABLE
        val engine = tts ?: return TtsVoiceAvailability.UNAVAILABLE
        val locale = localeForTag(languageTag)
        val availability = runCatching { engine.isLanguageAvailable(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (availability == TextToSpeech.LANG_MISSING_DATA) {
            return TtsVoiceAvailability.MISSING_VOICE_DATA
        }
        if (availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Check language-only fallback (e.g. en-US when en-IN isn't installed)
            val langOnly = runCatching {
                engine.isLanguageAvailable(Locale(locale.language))
            }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            return when {
                langOnly == TextToSpeech.LANG_MISSING_DATA -> TtsVoiceAvailability.MISSING_VOICE_DATA
                langOnly >= TextToSpeech.LANG_AVAILABLE -> TtsVoiceAvailability.READY
                else -> TtsVoiceAvailability.UNAVAILABLE
            }
        }
        val bestOffline = findBestAndroidVoice(engine, locale)
        return if (bestOffline != null || availability >= TextToSpeech.LANG_AVAILABLE) {
            TtsVoiceAvailability.READY
        } else {
            TtsVoiceAvailability.MISSING_VOICE_DATA
        }
    }

    override suspend fun speak(text: String, languageTag: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        if (!ensureInitialized()) return
        val engine = tts ?: return

        val locale = localeForTag(languageTag)
        withContext(Dispatchers.Main.immediate) {
            val bestVoice = findBestAndroidVoice(engine, locale)
            if (bestVoice != null) {
                runCatching { engine.voice = bestVoice }
            } else {
                val res = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    runCatching { engine.setLanguage(Locale(locale.language)) }
                }
            }
            runCatching {
                engine.setSpeechRate(SPEECH_RATE)
                engine.setPitch(1.0f)
            }
        }

        val utteranceId = "bolbuddy_tts_${utteranceCounter.incrementAndGet()}"
        suspendCancellableCoroutine<Unit> { cont ->
            synchronized(stateLock) {
                activeContinuation?.let { prev ->
                    if (prev.isActive) prev.resume(Unit)
                }
                activeUtteranceId = utteranceId
                activeContinuation = cont
            }

            cont.invokeOnCancellation {
                synchronized(stateLock) {
                    if (activeUtteranceId == utteranceId) {
                        activeUtteranceId = null
                        activeContinuation = null
                    }
                }
                runCatching { engine.stop() }
            }

            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            Log.d(TAG, "speak id=$utteranceId lang=$languageTag")
            val result = runCatching {
                engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)

            if (result == TextToSpeech.ERROR) {
                Log.w(TAG, "TextToSpeech.speak failed for lang=$languageTag")
                completeUtterance(utteranceId)
            }
        }
    }

    override fun stop() {
        val pending: CancellableContinuation<Unit>?
        synchronized(stateLock) {
            pending = activeContinuation
            activeContinuation = null
            activeUtteranceId = null
        }
        if (pending != null && pending.isActive) {
            pending.resume(Unit)
        }
        runCatching { tts?.stop() }
    }

    override fun release() {
        stop()
        val instance = tts
        tts = null
        initResult = null
        runCatching { instance?.shutdown() }
    }

    private suspend fun ensureInitialized(): Boolean {
        val existing = initResult
        if (existing != null && tts != null) {
            return existing.await()
        }
        return initMutex.withLock {
            val current = initResult
            if (current != null && tts != null) {
                return@withLock current.await()
            }
            val deferred = CompletableDeferred<Boolean>()
            initResult = deferred
            withContext(Dispatchers.Main.immediate) {
                var instance: TextToSpeech? = null
                val onInit = TextToSpeech.OnInitListener { status ->
                    val ok = status == TextToSpeech.SUCCESS
                    if (!ok) {
                        Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                    }
                    if (!deferred.isCompleted) {
                        deferred.complete(ok)
                    }
                }
                instance = TextToSpeech(appContext, onInit, PREFERRED_ENGINE)
                instance.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId != null) completeUtterance(utteranceId)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId != null) completeUtterance(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            Log.w(TAG, "TTS utterance error=$errorCode for id=$utteranceId")
                            if (utteranceId != null) completeUtterance(utteranceId)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            if (utteranceId != null) completeUtterance(utteranceId)
                        }
                    },
                )
                tts = instance
            }
            deferred.await()
        }
    }

    private fun completeUtterance(utteranceId: String) {
        val cont = synchronized(stateLock) {
            if (activeUtteranceId == utteranceId) {
                val c = activeContinuation
                activeContinuation = null
                activeUtteranceId = null
                c
            } else {
                null
            }
        }
        if (cont != null && cont.isActive) {
            cont.resume(Unit)
        }
    }

    private fun findBestAndroidVoice(engine: TextToSpeech, locale: Locale): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        if (voices.isEmpty()) return null
        val candidates = voices.map { v ->
            val features = runCatching { v.features }.getOrNull().orEmpty()
            TtsVoiceCandidate(
                name = v.name,
                language = v.locale?.language.orEmpty(),
                country = v.locale?.country.orEmpty(),
                quality = v.quality,
                isNetworkRequired = v.isNetworkConnectionRequired,
                isInstalled = !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),
            )
        }
        val best = OfflineTtsVoiceSelector.selectBestVoice(
            candidates = candidates,
            targetLanguage = locale.language,
            preferredCountry = locale.country.ifEmpty { "IN" },
        ) ?: return null
        return voices.firstOrNull { it.name == best.name }
    }

    private fun localeForTag(languageTag: String): Locale =
        if (languageTag.equals("hi", ignoreCase = true) || languageTag.startsWith("hi-", ignoreCase = true)) {
            Locale("hi", "IN")
        } else {
            Locale("en", "IN")
        }

    private companion object {
        const val TAG = "BolBuddyTTS"

        /** The engine whose voices are known here. Android uses the phone's own engine where this one is missing. */
        const val PREFERRED_ENGINE = "com.google.android.tts"
        /** Slower than normal speech (1.0), so a child can follow every word. */
        const val SPEECH_RATE = 0.8f
    }
}
