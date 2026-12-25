package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MistakeSpeechFormatterTest {

    @Test
    fun formatsTableEquationsNaturally() {
        val cue = MistakeSpeechFormatter.formatTableMistake("5 × 3 = 15")
        assertEquals("en", cue.languageTag)
        assertEquals("5 times 3 is 15", cue.speechText)
    }

    @Test
    fun saysTheAnswerAfterTheQuestionInItsOwnLanguage() {
        assertEquals(
            SpokenMistakeCue("Why do leaves look green? Correct answer: Chlorophyll", "en"),
            MistakeSpeechFormatter.formatAnswer("Why do  leaves look green?", "Chlorophyll ", "en"),
        )
        assertEquals(
            SpokenMistakeCue("मछली कहाँ रहती है। सही उत्तर: जल में", "hi"),
            MistakeSpeechFormatter.formatAnswer("मछली कहाँ रहती है", "जल में", "hi"),
        )
    }
}
