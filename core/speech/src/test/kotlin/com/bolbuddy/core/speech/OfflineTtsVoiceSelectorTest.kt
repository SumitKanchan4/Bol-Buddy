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
