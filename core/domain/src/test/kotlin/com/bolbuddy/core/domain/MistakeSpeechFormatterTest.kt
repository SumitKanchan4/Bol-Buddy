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
    fun formatsPoemAndBilingualStudyMistakesCleanly() {
        val hiPoem = MistakeSpeechFormatter.formatPoemMistake("मछली जल की रानी है", "hi")
        assertEquals("hi", hiPoem.languageTag)
        assertEquals("मछली जल की रानी है", hiPoem.speechText)

        val blank = MistakeSpeechFormatter.formatStudyMistake(
            promptText = "Plants make food in their ____.",
            expectedAnswer = "leaves",
            questionType = StudyQuestionType.FILL_BLANK,
            languageTag = "en",
        )
        assertEquals("Plants make food in their leaves.", blank.speechText)

        val qaEn = MistakeSpeechFormatter.formatStudyMistake(
            promptText = "Why do leaves look green?",
            expectedAnswer = "Chlorophyll",
            questionType = StudyQuestionType.QA,
            languageTag = "en",
        )
        assertEquals("Why do leaves look green? Correct answer: Chlorophyll", qaEn.speechText)
    }
}
