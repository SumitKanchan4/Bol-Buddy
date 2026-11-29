package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSmokeTest {
    @Test
    fun `asr config defaults to 16kHz PCM`() {
        val config = AsrConfig(modelDirPath = "/tmp/model")
        assertEquals(16_000, config.sampleRateHz)
    }
}
