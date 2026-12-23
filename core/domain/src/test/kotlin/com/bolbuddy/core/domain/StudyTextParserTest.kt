package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyTextParserTest {

    @Test
    fun `parses English and Hindi Q and A formats including inline and multi-line answers`() {
        val raw = """
            Questions & Answers
            Q1. Why do leaves look green?
            Ans: Leaves contain a green pigment called chlorophyll
            that helps absorb sunlight.

            Q2. Why is the sky blue? A: Due to scattering of sunlight.

            3. प्र. सूर्य किस दिशा में उगता है?
            उत्तर: सूर्य पूर्व दिशा में उगता है।
        """.trimIndent()

        assertEquals(StudyQuestionType.QA, StudyTextParser.detectQuestionType(raw))
        val parsed = StudyTextParser.parse(raw, StudyQuestionType.QA)
        assertEquals(3, parsed.size)

        assertEquals("Why do leaves look green?", parsed[0].promptText)
        assertEquals(
            "Leaves contain a green pigment called chlorophyll that helps absorb sunlight.",
            parsed[0].answerText,
        )
        assertEquals("Why is the sky blue?", parsed[1].promptText)
        assertEquals("Due to scattering of sunlight.", parsed[1].answerText)
        assertEquals("सूर्य किस दिशा में उगता है?", parsed[2].promptText)
        assertEquals("सूर्य पूर्व दिशा में उगता है।", parsed[2].answerText)
    }

    @Test
    fun `parses fill in the blanks from inline brackets, arrows, and bottom answer keys`() {
        val inlineAndParen = """
            1. Plants make food in their [leaves].
            2. Water freezes at ____ degrees Celsius (zero)
            3. We breathe in ____ -> oxygen
        """.trimIndent()

        assertEquals(StudyQuestionType.FILL_BLANK, StudyTextParser.detectQuestionType(inlineAndParen))
        val firstPass = StudyTextParser.parse(inlineAndParen, StudyQuestionType.FILL_BLANK)
        assertEquals(3, firstPass.size)
        assertEquals("Plants make food in their ____.", firstPass[0].promptText)
        assertEquals("leaves", firstPass[0].answerText)
        assertEquals("Water freezes at ____ degrees Celsius", firstPass[1].promptText)
        assertEquals("zero", firstPass[1].answerText)
        assertEquals("We breathe in ____", firstPass[2].promptText)
        assertEquals("oxygen", firstPass[2].answerText)

        val withAnswerKey = """
            Fill in the Blanks
            1. The Earth revolves around the ____.
            2. पौधे ____ से सांस लेते हैं।
            Answers:
            1. Sun
            2. पत्तियों
        """.trimIndent()

        val keyParsed = StudyTextParser.parse(withAnswerKey, StudyQuestionType.FILL_BLANK)
        assertEquals(2, keyParsed.size)
        assertEquals("Sun", keyParsed[0].answerText)
        assertEquals("पत्तियों", keyParsed[1].answerText)
    }

    @Test
    fun `parses English and Hindi word meanings cleanly`() {
        val raw = """
            Word Meanings
            1. Enormous - very big
            2. Brave : fearless
            3. आश्चर्य — हैरानी
        """.trimIndent()

        assertEquals(StudyQuestionType.WORD_MEANING, StudyTextParser.detectQuestionType(raw))
        val parsed = StudyTextParser.parse(raw, StudyQuestionType.WORD_MEANING)
        assertEquals(3, parsed.size)
        assertEquals("Enormous", parsed[0].promptText)
        assertEquals("very big", parsed[0].answerText)
        assertEquals("Brave", parsed[1].promptText)
        assertEquals("fearless", parsed[1].answerText)
        assertEquals("आश्चर्य", parsed[2].promptText)
        assertEquals("हैरानी", parsed[2].answerText)
    }
}
