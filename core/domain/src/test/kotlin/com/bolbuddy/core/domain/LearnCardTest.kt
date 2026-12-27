package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LearnCardTest {
    private fun card(type: StudyQuestionType, prompt: String, answer: String, language: String = "en") =
        LearnCard.ofQuestion(type, prompt, answer, language)

    private fun LearnLine.answer() = answerAt?.let(text::substring)

    @Test
    fun `an answer is read sentence by sentence after its question`() {
        val card = card(StudyQuestionType.QA, " Why do leaves look green? ", "They have chlorophyll in them. It takes in sunlight to make food.\nPlants need it.")
        assertEquals(
            listOf("Why do leaves look green?", "They have chlorophyll in them.", "It takes in sunlight to make food. Plants need it."),
            card.lines.map { it.text },
        )
        assertEquals(card.lines.map { it.text }, card.lines.map { it.spoken })
    }

    @Test
    fun `short sentences, numbers and Hindi full stops`() {
        assertEquals(listOf("How long?", "Dr. Rao walked 3.5 km to the school."), card(StudyQuestionType.QA, "How long?", "Dr. Rao walked 3.5 km to the school.").lines.map { it.text })
        assertEquals(
            listOf("राजा कौन था?", "राजा का नाम हरिश्चंद्र था।", "वह हमेशा सच बोलता था।"),
            card(StudyQuestionType.QA, "राजा कौन था?", "राजा का नाम हरिश्चंद्र था। वह हमेशा सच बोलता था।", "hi").lines.map { it.text },
        )
    }

    @Test
    fun `a gap is filled in and its answer can be marked`() {
        val line = card(StudyQuestionType.FILL_BLANK, "The sun rises in the ____ every day.", "east").lines.single()
        assertEquals("The sun rises in the east every day.", line.spoken)
        assertEquals("east", line.answer())
        val withoutGap = card(StudyQuestionType.FILL_BLANK, "The sun rises in the", "east").lines.single()
        assertEquals("The sun rises in the east", withoutGap.text)
        assertEquals("east", withoutGap.answer())
    }

    @Test
    fun `a meaning is one sentence`() {
        assertEquals("brave means not afraid", card(StudyQuestionType.WORD_MEANING, "brave", "not afraid").lines.single().text)
        val hindi = card(StudyQuestionType.WORD_MEANING, "नभ", "आकाश", "hi").lines.single()
        assertEquals("नभ का अर्थ है आकाश", hindi.text)
        assertEquals("आकाश", hindi.answer())
    }

    @Test
    fun `a dictation word is said and spelled`() {
        val line = card(StudyQuestionType.DICTATION, "pot", "").lines.single()
        assertEquals("pot", line.text)
        assertEquals("pot: P, O, T.", line.spoken)
    }

    @Test
    fun `a poem keeps its lines and loses the empty ones`() {
        val card = LearnCard.ofPoem("Rain", "Rain on the grass\n\n  And rain on the tree ", "en")
        assertEquals(listOf("Rain on the grass", "And rain on the tree"), card.lines.map { it.text })
        assertEquals("Rain", card.title)
    }
}
