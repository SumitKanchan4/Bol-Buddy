package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineTtsVoiceSelectorTest {

    @Test
    fun `selects highest quality installed offline Indian English voice over network or uninstalled`() {
        val candidates = listOf(
            TtsVoiceCandidate("en-in-net", "en", "IN", quality = 500, isNetworkRequired = true, isInstalled = true),
            TtsVoiceCandidate("en-in-missing", "en", "IN", quality = 500, isNetworkRequired = false, isInstalled = false),
            TtsVoiceCandidate("en-us-high", "en", "US", quality = 500, isNetworkRequired = false, isInstalled = true),
            TtsVoiceCandidate("en-in-normal", "en", "IN", quality = 300, isNetworkRequired = false, isInstalled = true),
            TtsVoiceCandidate("en-in-high", "en", "IN", quality = 400, isNetworkRequired = false, isInstalled = true),
        )

        val picked = OfflineTtsVoiceSelector.selectBestVoice(candidates, targetLanguage = "en-IN")
        assertEquals("en-in-high", picked?.name)
    }

    @Test
    fun `Mithu speaks with a female Indian voice in both languages when the phone has one`() {
        fun voice(name: String) = TtsVoiceCandidate(name, name.take(2), "IN", 400, isNetworkRequired = false, isInstalled = true)
        val google = listOf("en-in-x-ena-local", "en-in-x-end-local", "en-in-x-ene-local", "hi-in-x-hia-local", "hi-in-x-hie-local").map(::voice)

        assertEquals("en-in-x-ena-local", OfflineTtsVoiceSelector.selectBestVoice(google, "en")?.name)
        assertEquals("hi-in-x-hia-local", OfflineTtsVoiceSelector.selectBestVoice(google, "hi")?.name)
        // A male Indian voice is still better than no voice, or than an American one.
        val onlyMale = listOf(voice("hi-in-x-hie-local"))
        assertEquals("hi-in-x-hie-local", OfflineTtsVoiceSelector.selectBestVoice(onlyMale, "hi")?.name)
    }

    @Test
    fun `falls back to another installed offline voice in same language and selects Hindi cleanly`() {
        val candidates = listOf(
            TtsVoiceCandidate("en-gb-high", "en", "GB", quality = 400, isNetworkRequired = false, isInstalled = true),
            TtsVoiceCandidate("hi-in-net", "hi", "IN", quality = 500, isNetworkRequired = true, isInstalled = true),
            TtsVoiceCandidate("hi-in-local", "hi", "IN", quality = 400, isNetworkRequired = false, isInstalled = true),
        )

        assertEquals("en-gb-high", OfflineTtsVoiceSelector.selectBestVoice(candidates, targetLanguage = "en")?.name)
        assertEquals("hi-in-local", OfflineTtsVoiceSelector.selectBestVoice(candidates, targetLanguage = "hi")?.name)
        assertNull(OfflineTtsVoiceSelector.selectBestVoice(candidates, targetLanguage = "fr"))
    }
}
