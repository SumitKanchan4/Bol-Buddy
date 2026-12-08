package com.bolbuddy

import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.speech.AndroidOfflineTtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class TtsDeviceTest {

    @Test
    fun androidOfflineTtsListsVoicesAndSpeaksPromptCleanly() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val deferred = CompletableDeferred<TextToSpeech>()
        withContext(Dispatchers.Main.immediate) {
            lateinit var rawTts: TextToSpeech
            rawTts = TextToSpeech(context) { status ->
                Log.d("TtsDeviceTest", "Raw TTS init status=$status")
                deferred.complete(rawTts)
            }
        }
        val raw = deferred.await()
        try {
            val voices = raw.voices.orEmpty().filter {
                it.locale.language == "en" || it.locale.language == "hi"
            }
            voices.forEach { v ->
                Log.d(
                    "TtsDeviceTest",
                    "Voice name=${v.name} locale=${v.locale} q=${v.quality} net=${v.isNetworkConnectionRequired} feat=${v.features}",
                )
            }
            Log.d("TtsDeviceTest", "en-IN avail=${raw.isLanguageAvailable(Locale("en", "IN"))}, hi-IN avail=${raw.isLanguageAvailable(Locale("hi", "IN"))}")
        } finally {
            raw.shutdown()
        }

        val engine = AndroidOfflineTtsEngine(context)
        try {
            val avail = engine.checkAvailability("en")
            Log.d("TtsDeviceTest", "checkAvailability(en)=$avail")
            assertEquals(TtsVoiceAvailability.READY, avail)

            val t0 = System.currentTimeMillis()
            engine.speak("What is 7 times 6?", "en")
            val coldElapsed = System.currentTimeMillis() - t0
            Log.d("TtsDeviceTest", "cold speak('What is 7 times 6?') elapsedMs=$coldElapsed")
            assertTrue("Expected cold speak to finish in < 8000ms, took $coldElapsed", coldElapsed in 200L..8000L)

            val t1 = System.currentTimeMillis()
            engine.speak("7 times 6 is 42", "en")
            val warmElapsed = System.currentTimeMillis() - t1
            Log.d("TtsDeviceTest", "warm speak('7 times 6 is 42') elapsedMs=$warmElapsed")
            assertTrue("Expected warm speak to finish in < 5000ms, took $warmElapsed", warmElapsed in 200L..5000L)
        } finally {
            engine.release()
        }
    }
}
