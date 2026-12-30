package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonSorterTest {
    private val qa = "QA"
    private val blanks = "FILL_BLANK"
    private val meanings = "WORD_MEANING"
    private val dictation = "DICTATION"

    private fun sort(vararg pages: String) = LessonSorter.sort(pages.map { it.trimIndent() })
    private fun SortedLesson.kinds() = groups.map { it.kind }
    private fun SortedLesson.items(kind: String) = groups.filter { it.kind == kind }.flatMap { LessonSorter.items(it.kind, it.lines) }.map { it.prompt to it.answer }

    @Test
    fun `a page with questions, blanks and meanings is taken apart`() {
        val page = sort(
            """
            The Banyan Tree 47
            A. Answer these questions.
            1. Why do birds love the banyan tree?
            Ans. It gives them shade, safe nests and
            sweet fruit.
            2. How long can a banyan tree live?
            B. Fill in the blanks
            1. The banyan is the ______ tree of India. (national)
            2. Its hanging ______ grow into new trunks. (roots)
            C. Word meanings
            shade - a cool place out of the sun
            ancient: very, very old
            """,
        )
        assertEquals(listOf(qa, blanks, meanings), page.kinds())
        assertTrue(page.groups.none { it.isUnsure })
        assertEquals(
            listOf("Why do birds love the banyan tree?" to "It gives them shade, safe nests and sweet fruit.", "How long can a banyan tree live?" to ""),
            page.items(qa),
        )
        assertEquals(listOf("The banyan is the ____ tree of India." to "national", "Its hanging ____ grow into new trunks." to "roots"), page.items(blanks))
        assertEquals(listOf("shade" to "a cool place out of the sun", "ancient" to "very, very old"), page.items(meanings))
        assertEquals(listOf("The Banyan Tree 47", "A. Answer these questions.", "B. Fill in the blanks", "C. Word meanings"), page.leftOut)
    }

    @Test
    fun `the space after a dash may be lost by the scanner, but a hyphen inside a word divides nothing`() {
        val page = sort("brave - not afraid\nshelter -a safe place\nनभ -आकाश\nwell-known - famous")
        val expected = listOf("brave" to "not afraid", "shelter" to "a safe place", "नभ" to "आकाश", "well-known" to "famous")
        assertEquals(expected, page.items(meanings))
        assertTrue(sort("धीरे-धीरे चलो").items(meanings).isEmpty())
        assertTrue(sort("धीरे- धीरे चलो").items(meanings).isEmpty())
    }

    @Test
    fun `a Hindi page is taken apart the same way`() {
        val page = sort(
            """
            १. निम्नलिखित प्रश्नों के उत्तर दीजिए
            प्रश्न 1. सूर्य किस दिशा में उगता है?
            उत्तर: सूर्य पूर्व दिशा में उगता है।
            प्रश्न 2. नदी कहाँ से निकलती है?
            उत्तर: नदी पहाड़ों से
            निकलती है।
            रिक्त स्थान भरिए
            1. पौधे ____ से साँस लेते हैं। (पत्तियों)
            शब्दार्थ
            आश्चर्य - हैरानी
            नभ - आकाश
            """,
        )
        assertEquals(listOf(qa, blanks, meanings), page.kinds())
        assertEquals("नदी पहाड़ों से निकलती है।", page.items(qa)[1].second)
        assertEquals("पत्तियों", page.items(blanks).single().second)
        assertEquals(listOf("आश्चर्य" to "हैरानी", "नभ" to "आकाश"), page.items(meanings))
    }

    @Test
    fun `lines broken by the page are put back together`() {
        val page = sort(
            """
            1. Why do people sit under the
            banyan tree in summer?
            Its leaves give a deep shade
            2. The peacock is the ____ bird
            of India. (national)
            shelter - a safe place
            to stay
            """,
        )
        assertEquals(listOf("Why do people sit under the banyan tree in summer?" to "Its leaves give a deep shade"), page.items(qa))
        assertEquals(listOf("The peacock is the ____ bird of India." to "national"), page.items(blanks))
        assertEquals(listOf("shelter" to "a safe place to stay"), page.items(meanings))
        assertTrue(page.leftOut.isEmpty())
    }

    @Test
    fun `answers at the bottom belong to the blanks`() {
        val page = sort("1. The Earth goes round the ____.\n2. Fish breathe with ____.\nAnswers:\n1. Sun\n2. gills\nWhat is a gill?\nAns. A part of a fish.")
        assertEquals(listOf("Sun", "gills"), page.items(blanks).map { it.second })
        assertEquals(listOf("What is a gill?" to "A part of a fish."), page.items(qa))
    }

    @Test
    fun `a list of words may be dictation, and is certain only under its heading`() {
        val list = sort("river, mountain, valley, forest")
        assertEquals(listOf(dictation), list.kinds())
        assertTrue(list.groups.single().isUnsure)
        assertEquals(listOf("river", "mountain", "valley", "forest"), list.items(dictation).map { it.first })

        assertFalse(sort("Dictation words\nbranch\nice cream").groups.single().isUnsure)
        assertFalse(sort("श्रुतलेख\nकिताब\nनदी").groups.single().isUnsure)
    }

    @Test
    fun `a poem is known by its short lines, a story is not sure to be one`() {
        val poem = "Rain on the green grass,\nAnd rain on the tree,\nRain on the house top,\nBut not on me."
        val page = sort("$poem\nWhy is it not on me?\nAns. I have an umbrella.")
        assertEquals(listOf(PlanTarget.POEM, qa), page.kinds())
        assertFalse(page.groups.first().isUnsure)
        assertEquals(poem, page.items(PlanTarget.POEM).single().first)

        val hindi = sort("मछली जल की रानी है,\nजीवन उसका पानी है।\nहाथ लगाओ डर जाएगी,\nबाहर निकालो मर जाएगी।")
        assertEquals(listOf(PlanTarget.POEM), hindi.kinds())

        val story = sort("Once there was a king who\nlived in a big house near\nthe river with his son and\nhe loved to sing.")
        assertTrue(story.groups.isEmpty() || story.groups.single().isUnsure)
    }

    @Test
    fun `a question goes over to the next page, and page numbers stay out`() {
        val pages = sort("What do plants need?\n12", "Ans. Water and light.\nWho eats plants?\nAns. Cows.\n13")
        assertEquals(listOf("What do plants need?" to "Water and light.", "Who eats plants?" to "Cows."), pages.items(qa))
        assertEquals(listOf("12", "13"), pages.leftOut)
    }

    @Test
    fun `nothing is made up from text that is nothing to practise`() {
        assertTrue(sort("").groups.isEmpty())
        val page = sort("Chapter 5\nThe Banyan Tree")
        assertTrue(page.groups.isEmpty())
        assertEquals(listOf("Chapter 5", "The Banyan Tree"), page.leftOut)
    }

    @Test
    fun `every line of a page is used or shown as left out`() {
        val text = "Lesson 3\nWho made the pot?\nRamu made it.\nHe was kind.\nkind - good to others\nThe pot was ____. (red)\nThe end"
        val page = sort(text)
        val kept = page.groups.flatMap { it.lines }.joinToString(" ") + " " + page.leftOut.joinToString(" ")
        text.lines().forEach { assertTrue("lost: $it", it in kept) }
    }

    @Test
    fun `changing the kind reads the same lines anew`() {
        val lines = listOf("river", "a wide stream", "valley", "low land")
        assertEquals(4, LessonSorter.items(dictation, listOf("river", "stream", "valley", "land")).size)
        assertEquals(listOf(LessonItem("river", "a wide stream"), LessonItem("valley", "low land")), LessonSorter.items(meanings, lines))
        assertEquals(lines.joinToString("\n"), LessonSorter.items(PlanTarget.POEM, lines).single().prompt)
    }

    private fun spoken(vararg said: String, kind: String? = null) = SpokenLesson.write(said.toList(), kind)

    @Test
    fun `spoken lessons are understood from their words`() {
        val questions = spoken("Question. Why do we brush our teeth? Answer. To keep them clean.", "question who is a dentist", "answer a teeth doctor")
        assertEquals(listOf("Why do we brush our teeth?" to "To keep them clean.", "who is a dentist?" to "a teeth doctor"), questions.items(qa))
        assertEquals(listOf("सूरज कहाँ से उगता है?" to "पूरब से"), spoken("सवाल सूरज कहाँ से उगता है जवाब पूरब से").items(qa))

        assertEquals(listOf("Brave" to "not afraid", "Gentle" to "soft and kind"), spoken("Brave means not afraid. Gentle means soft and kind.").items(meanings))
        assertEquals(listOf("नभ" to "आकाश"), spoken("नभ का मतलब आकाश").items(meanings))
        assertEquals(listOf("The sun rises in the ____." to "East"), spoken("The sun rises in the blank.", "East.").items(blanks))
        assertEquals(listOf(dictation), spoken("river, mountain, valley, forest").kinds())
    }

    @Test
    fun `when the speaker chose questions or a poem no signal words are needed`() {
        assertEquals(listOf("Who made the pot?" to "Ramu made it."), spoken("Who made the pot", "Ramu made it.", kind = qa).items(qa))
        assertEquals(2, spoken("Rain on the grass", "Rain on the tree", kind = PlanTarget.POEM).items(PlanTarget.POEM).single().first.lines().size)
    }

    @Test
    fun `questions read in turns keep their words, and only the labels of the page go`() {
        fun turns(vararg said: String) = spoken(*said, kind = qa).items(qa)

        assertEquals(
            listOf("धनीराम पेशे से क्या था?" to "व्यापारी", "तराजू कौन खा गया?" to "चूहे"),
            turns("प्रश्न एक धनीराम पेशे से क्या था", "उत्तर व्यापारी", "प्रश्न 2 तराजू कौन खा गया", "चूहे"),
        )
        assertEquals(listOf("What was his wish? What kind of person was he?" to "He was kind."), turns("Question 4. What was his wish? What kind of person was he?", "Answer: He was kind."))
        // Signal words inside a sentence, and "उत्तर" for the north, belong to the text.
        assertEquals(listOf("सेठ ने क्या उत्तर दिया?" to "उत्तर दिशा में जाओ"), turns("सेठ ने क्या उत्तर दिया", "उत्तर दिशा में जाओ"))
        assertEquals(listOf("एकता क्या है?" to "एक शक्ति"), turns("प्रश्न एकता क्या है", "एक शक्ति"))
        assertEquals(listOf("Who sleeps?" to "", "Who runs?" to "The dog"), turns("Who sleeps", "", "Who runs", "The dog"))
        assertEquals(emptyList<Pair<String, String>>(), turns("", " "))
    }

    @Test
    fun `blanks are read one after the other, and the missing word may follow its sentence`() {
        fun blanksSaid(vararg said: String) = spoken(*said, kind = blanks).items(blanks)

        assertEquals(
            listOf("The sun rises in the ____." to "East", "Plants breathe out ____ at night." to "Carbon dioxide", "Water boils at 100 degrees." to ""),
            blanksSaid("The sun rises in the east.", "East.", "Plants breathe out carbon dioxide at night. Carbon dioxide.", "Water boils at 100 degrees."),
        )
        assertEquals(listOf("सूरज ____ से उगता है।" to "पूरब"), blanksSaid("सूरज पूरब से उगता है।", "पूरब"))
        // Saying the gap still works, with "blank", "blanks" or "dash", and the word after it may be left out.
        assertEquals(
            listOf("A cow gives us ____." to "milk", "We drink ____ every day." to "", "Fish live in ____." to "water"),
            blanksSaid("A cow gives us blank.", "Answer milk.", "We drink dash every day.", "Fish live in blanks.", "water"),
        )
        // Pairs are found by their words: a word that is not in the sentence, or there twice, is a sentence of its own.
        assertEquals(listOf("The sun rises in the east." to "", "Eat." to ""), blanksSaid("The sun rises in the east.", "Eat."))
        assertEquals(listOf("The cat sat on the cat mat." to "", "Cat." to ""), blanksSaid("The cat sat on the cat mat.", "Cat."))
        assertEquals(listOf("Birds fly." to "", "Fish swim." to ""), blanksSaid("Birds fly.", "Fish swim."))
    }

    @Test
    fun `a sentence without its gap offers every word to tap`() {
        assertEquals(
            listOf("____ sun rises." to "The", "The ____ rises." to "sun", "The sun ____." to "rises"),
            LessonSorter.gapChoices("The sun rises.").map { it.prompt to it.answer },
        )
        assertEquals("सूरज ____ से उगता है।" to "पूरब", LessonSorter.gapChoices("सूरज पूरब से उगता है।")[1].let { it.prompt to it.answer })
        assertEquals(listOf("100"), LessonSorter.gapChoices("— 100 —").map { it.answer })
    }

    @Test
    fun `word meanings are said all at once, and what is not a pair is left out, not guessed`() {
        fun meaningsSaid(vararg said: String) = spoken(*said, kind = meanings)

        assertEquals(
            listOf("Brave" to "not afraid", "Gentle" to "soft and kind", "नभ" to "आकाश", "river" to "a wide stream"),
            meaningsSaid("Brave means not afraid. Gentle means soft and kind.", "नभ का मतलब आकाश", "river means.", "a wide stream").items(meanings),
        )
        // "means" missed, or two pairs in one breath: a person decides.
        val unsure = meaningsSaid("valley low land", "brave means not afraid gentle means soft and kind", "Kind means good.")
        assertEquals(listOf("Kind" to "good"), unsure.items(meanings))
        assertEquals(listOf("valley low land", "brave means not afraid gentle means soft and kind"), unsure.leftOut)
    }

    @Test
    fun `the gap goes where the missing word stands, only when it stands there once`() {
        assertEquals("The sun rises in the ____.", LessonSorter.withGap("The sun rises in the East.", "east."))
        assertEquals("The sun rises in the ____.", LessonSorter.withGap("The sun rises in the ____.", "west"))
        assertEquals("The sun rises in the eastern sky.", LessonSorter.withGap("The sun rises in the eastern sky.", "east"))
        assertEquals("Two and two are four.", LessonSorter.withGap("Two and two are four.", "two"))
        assertEquals("Water boils.", LessonSorter.withGap("Water boils.", " "))
        // A page with its answer below reads the same.
        assertEquals(listOf("A cow gives us ____." to "milk"), LessonSorter.items(blanks, listOf("A cow gives us milk.", "Ans. milk")).map { it.prompt to it.answer })
    }

    @Test
    fun `questions without answers stay apart, and a numbered task is a question too`() {
        fun questions(text: String) = LessonSorter.sort(listOf(text)).groups.filter { it.kind == "QA" }
            .flatMap { LessonSorter.items(it.kind, it.lines) }.map { it.prompt to it.answer }

        assertEquals(listOf("Who sleeps?" to "", "Who runs?" to "The dog."), questions("1. Who sleeps?\n2. Who runs?\nAns. The dog."))
        assertEquals(
            listOf("Who sleeps?" to "The cat.", "Describe the tree." to "It is big.", "Name two birds." to ""),
            questions("Answer these questions\n1. Who sleeps?\nAns. The cat.\n2. Describe the tree.\nAns. It is big.\n3. Name two birds."),
        )
        // The points of a numbered answer are not questions.
        assertEquals(1, StudyTextParser.parse("1. What do plants need?\n1. water\n2. light", StudyQuestionType.QA).size)
    }

    @Test
    fun `a hole in a photographed line is a blank, or stands between a word and its meaning`() {
        fun found(vararg lines: String) = LessonSorter.sort(listOf(lines.joinToString("\n") { it.replace("|", "\t") })).groups
            .associate { group -> group.kind to LessonSorter.items(group.kind, group.lines).map { it.prompt to it.answer } }

        assertEquals(
            mapOf(
                "FILL_BLANK" to listOf("The tree gives us ____ in summer." to "", "Birds build a ____" to "", "____ is the king of the jungle." to "", "We ____ water every day." to "drink"),
                "WORD_MEANING" to listOf("brave" to "not afraid", "banyan tree" to "a big tree."),
            ),
            found("B. Fill in the blanks.", "1. The tree gives us|in summer.", "2. Birds build a", "3.|is the king of the jungle.", "4. We|water every day. (drink)", "Word meanings", "brave|not afraid", "banyan tree|a big tree."),
        )
        assertEquals(listOf("____ is the king." to "", "We ____ water." to ""), found("Fill in the blanks", "is the king.", "2. We|water.")["FILL_BLANK"])
        // The same without headings.
        assertEquals(setOf("FILL_BLANK"), found("1. The tree gives us|in summer.", "4. We|water every day.").keys)
        assertEquals(setOf("WORD_MEANING"), found("brave|not afraid", "shelter|a safe place").keys)
        assertEquals(mapOf("DICTATION" to listOf("branch", "farmer", "summer", "shade", "village", "morning").map { it to "" }), found("branch|farmer|summer", "shade|village|morning"))
        assertEquals(listOf("Who sleeps? (2 marks)"), found("Answer these questions", "1. Who sleeps?|(2 marks)")["QA"]?.map { it.first })
    }
}
