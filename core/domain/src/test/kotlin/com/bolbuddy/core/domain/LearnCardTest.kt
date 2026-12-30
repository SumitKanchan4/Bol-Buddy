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

    private fun LearnCard.said() = beats.map { (it as? LearnBeat.Say)?.words }

    @Test
    fun `a gap is read as blank, thought about, shown and said whole`() {
        val card = card(StudyQuestionType.FILL_BLANK, "The sun rises in the ____ every day.", "east.")
        assertEquals(
            listOf(
                "The sun rises in the blank every day.",
                "What could it be? Think!",
                null,
                "The missing word is east!",
                "The sun rises in the east. every day.",
                "Now you say it, out loud!",
            ),
            card.said(),
        )
        assertEquals(2, card.thinkAt)
        assertEquals(listOf(0, null, null, 0, 0, null), card.beats.map { (it as? LearnBeat.Say)?.line })
        assertEquals("The sun rises in the blank", card(StudyQuestionType.FILL_BLANK, "The sun rises in the", "east").said().first())
        assertEquals("राम खाली जगह गया।", card(StudyQuestionType.FILL_BLANK, "राम ____ गया।", "घर", "hi").said().first())
    }

    @Test
    fun `a meaning is asked as a question and its answer stands out`() {
        val card = card(StudyQuestionType.WORD_MEANING, "brave", "not afraid")
        assertEquals(listOf("Brave. What does brave mean?", "It means not afraid!", "brave means not afraid"), card.said().filterNotNull().let { listOf(it[0], it[2], it[3]) })
        val hindi = card(StudyQuestionType.WORD_MEANING, "नभ", "आकाश", "hi").said()
        assertEquals(listOf("नभ। नभ का अर्थ क्या है?", "क्या हो सकता है? सोचो!", null, "इसका अर्थ है आकाश!", "नभ का अर्थ है आकाश", "अब तुम ज़ोर से बोलो!"), hindi)
    }

    @Test
    fun `a question is asked, thought about, then answered sentence by sentence`() {
        val card = card(StudyQuestionType.QA, "Why do leaves look green?", "They have chlorophyll in them. It takes in sunlight to make food.")
        assertEquals(
            listOf("Why do leaves look green?", "What could it be? Think!", null, "They have chlorophyll in them.", "It takes in sunlight to make food.", "Now you say it, out loud!"),
            card.said(),
        )
        assertEquals(listOf(0, null, null, 1, 2, null), card.beats.map { (it as? LearnBeat.Say)?.line })
    }

    @Test
    fun `a tap on a line never gives the answer away`() {
        val gap = card(StudyQuestionType.FILL_BLANK, "The sun rises in the ____.", "east")
        assertEquals(false, gap.isShownAt(2))
        assertEquals(true, gap.isShownAt(3))
        assertEquals(0, gap.beatFor(0, isShown = false)) // asked again, still hidden
        assertEquals(4, gap.beatFor(0, isShown = true)) // the whole sentence
        val question = card(StudyQuestionType.QA, "Why do leaves look green?", "They have chlorophyll in them. It takes in sunlight to make food.")
        assertEquals(4, question.beatFor(2, isShown = true))
        assertEquals(0, question.beatFor(2, isShown = false))
        assertEquals(1, LearnCard.ofPoem("Rain", "Rain on the grass\nAnd rain on the tree", "en").beatFor(1, isShown = true))
    }

    @Test
    fun `the little phrases change from card to card`() {
        fun phrases(place: Int) = LearnCard.ofQuestion(StudyQuestionType.QA, "Who?", "A potter.", "en", place).said().let { it[1] to it.last() }
        assertEquals("Can you think of the answer?" to "Your turn! Say it out loud.", phrases(1))
        assertEquals(phrases(0), phrases(3))
    }

    @Test
    fun `a dictation word and a poem are only read`() {
        val word = card(StudyQuestionType.DICTATION, "pot", "")
        assertEquals(listOf(LearnBeat.Say("pot: P, O, T.", 0)), word.beats)
        assertEquals(-1, word.thinkAt)
        val poem = LearnCard.ofPoem("Rain", "Rain on the grass\nAnd rain on the tree", "en")
        assertEquals(listOf(LearnBeat.Say("Rain on the grass", 0), LearnBeat.Say("And rain on the tree", 1)), poem.beats)
        assertEquals(-1, poem.thinkAt)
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
