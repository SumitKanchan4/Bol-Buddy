package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingTest {

    /** What the shipped English recogniser really wrote for spelled words, recorded with several computer voices. */
    @Test
    fun `letters are read from recorded transcripts`() {
        val recorded = mapOf(
            "S H E L T E R" to "shelter",
            "N E C, E S S A R Y" to "necessary",
            "Q U E E N." to "queen",
            "K I TC H E N" to "kitchen",
            "Zed E B R A" to "zebra",
            "P Eo P L E" to "people",
            "F R I E and D." to "friend",
            "C eight L O R O P eight Y L L" to "chlorophyll",
            "J, U IC E" to "juice",
            "C a T" to "cat",
            "Okay I TC H E N" to "kitchen",
        )
        recorded.forEach { (heard, word) -> assertEquals(word, Spelling.fromSpeech(heard)) }
    }

    @Test
    fun `double letters are said the Indian way, and whole words are not letters`() {
        assertEquals("yellow", Spelling.fromSpeech("Y E double L O double U"))
        assertEquals("school", Spelling.fromSpeech("S C H double O L"))
        assertEquals("", Spelling.fromSpeech("branch"))
        assertEquals("", Spelling.fromSpeech(" ... "))
    }

    @Test
    fun `one swapped letter is named, and the other letters stay right`() {
        assertTrue(Spelling.check("January", "january").isRight)
        val check = Spelling.check("shelter", "sheltar")
        assertFalse(check.isRight)
        assertEquals(SwappedLetter("a", "e"), check.swapped)
        assertEquals("a", check.letters.single { !it.isRight }.text)
        assertEquals(85, check.matchPercent)
    }

    @Test
    fun `a missing or extra letter does not spoil the letters after it`() {
        val missing = Spelling.check("shelter", "sheter")
        assertTrue(missing.letters.all { it.isRight })
        assertFalse(missing.isRight)
        assertNull(missing.swapped)
        val extra = Spelling.check("yellow", "yelloww")
        assertEquals(1, extra.letters.count { !it.isRight })
        assertNull(extra.swapped)
        assertFalse(Spelling.check("cat", "").isRight)
    }

    @Test
    fun `a Hindi letter keeps its vowel sign`() {
        assertEquals(listOf("कि", "ता", "ब"), Spelling.letters("किताब"))
        assertEquals(SwappedLetter("की", "कि"), Spelling.check("किताब", "कीताब").swapped)
        // The same letter can be stored in two ways.
        assertTrue(Spelling.check("पहा\u095Cा", "पहा\u0921\u093Cा").isRight)
        assertTrue(Spelling.check("ice cream", "icecream").isRight)
    }

    @Test
    fun `a dictation word is graded by its letters in the shared quiz`() {
        val word = StudyQuizItem(id = 1, type = StudyQuestionType.DICTATION, promptText = "branch", expectedAnswer = "branch")
        val engine = StudyQuizEngine("English", "The Banyan Tree", items = listOf(word, word.copy(id = 2, promptText = "cat", expectedAnswer = "cat")))
        assertEquals("branch. branch.", engine.currentState().activeItem?.spokenPrompt)
        engine.onTranscript("branch", isFinal = true)
        val state = engine.onTranscript("kat", isFinal = true)
        assertEquals(66, state.items[1].lastAccuracyPercent)
        assertEquals("cat: C, A, T.", state.items[1].spokenCorrection)
        val summary = engine.finish().summary!!
        assertEquals(1, summary.correctCount)
        assertEquals("kat", summary.mistakes.single().heardText)
    }

    @Test
    fun `word lists are split`() {
        fun words(text: String) = StudyTextParser.parse(text, StudyQuestionType.DICTATION).also { drafts ->
            assertTrue(drafts.all { it.type == StudyQuestionType.DICTATION && it.answerText.isEmpty() })
        }.map { it.promptText }
        assertEquals(listOf("branch", "shelter", "friend"), words("1. branch\n2. shelter\n3. friend"))
        assertEquals(listOf("branch", "ice cream", "friend"), words("Dictation:\nbranch, ice cream, friend, Branch"))
        assertEquals(listOf("cat", "dog", "hen", "cow"), words("Spellings\ncat dog hen cow"))
        assertEquals(listOf("किताब", "नदी"), words("श्रुतलेख\nकिताब, नदी।"))
    }

    @Test
    fun `a draft is complete without an answer only for dictation`() {
        assertEquals("cat", StudyQuestionDraft(" cat ", "left over", StudyQuestionType.DICTATION).completed()?.promptText)
        assertEquals("", StudyQuestionDraft("cat", "left over", StudyQuestionType.DICTATION).completed()?.answerText)
        assertNull(StudyQuestionDraft("cat", " ", StudyQuestionType.WORD_MEANING).completed())
        assertNull(StudyQuestionDraft(" ", "", StudyQuestionType.DICTATION).completed())
    }
}
