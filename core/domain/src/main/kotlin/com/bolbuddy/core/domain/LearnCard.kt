package com.bolbuddy.core.domain

/** One thing of a chapter that Mithu reads out before it is practised. It is never marked. */
data class LearnCard(
    /** `null` for a poem. */
    val kind: StudyQuestionType?,
    val lines: List<LearnLine>,
    val languageTag: String,
    /** The name of a poem. */
    val title: String? = null,
    /** What Mithu does, in order. A poem or a dictation word is only read. */
    val beats: List<LearnBeat> = lines.mapIndexed { place, line -> LearnBeat.Say(line.spoken, place) },
) {
    /** Where the child thinks, or -1 when nothing is hidden. Until then the answer is not shown. */
    val thinkAt: Int get() = beats.indexOf(LearnBeat.Think)

    /** Whether the answer shows when Mithu is at [beat]: once the child has had time to think. */
    fun isShownAt(beat: Int) = thinkAt < 0 || beat > thinkAt

    /** Where a tap on [line] reads from: where he last says it, but while the answer is hidden never past the thinking. */
    fun beatFor(line: Int, isShown: Boolean): Int {
        val reach = if (isShown || thinkAt < 0) beats.indices else 0 until thinkAt
        return reach.lastOrNull { (beats[it] as? LearnBeat.Say)?.line == line } ?: 0
    }

    companion object {
        /**
         * A question with its answer sentence by sentence, or the whole sentence of a gap or a meaning.
         * Mithu asks it, with "blank" in a gap, waits for the child to think, then says the answer and the whole of it again (ADR-042).
         * [place] in the chapter only varies his little phrases from card to card.
         */
        fun ofQuestion(type: StudyQuestionType, prompt: String, answer: String, languageTag: String, place: Int = 0): LearnCard {
            val item = StudyQuizItem(type = type, promptText = prompt.trim(), expectedAnswer = answer.trim(), languageTag = languageTag)
            val words = if (languageTag == PoemTextNormalizer.LANG_HINDI) LearnWords.HINDI else LearnWords.ENGLISH
            val thinking = listOf(LearnBeat.Say(words.think[place % words.think.size]), LearnBeat.Think)
            val yourTurn = LearnBeat.Say(words.yourTurn[place % words.yourTurn.size])
            return when (type) {
                StudyQuestionType.QA -> {
                    val lines = listOf(LearnLine(item.promptText)) + sentences(item.expectedAnswer).map { LearnLine(it) }
                    val answers = lines.drop(1).mapIndexed { number, line -> LearnBeat.Say(line.spoken, number + 1) }
                    LearnCard(type, lines, languageTag, beats = listOf(LearnBeat.Say(item.promptText, 0)) + thinking + answers + yourTurn)
                }
                StudyQuestionType.DICTATION -> item.copy(expectedAnswer = item.promptText)
                    .let { LearnCard(type, listOf(LearnLine(it.promptText, it.spokenCorrection)), languageTag) }
                StudyQuestionType.FILL_BLANK, StudyQuestionType.WORD_MEANING -> {
                    val (before, after) = item.textAroundGap
                    val text = before + item.expectedAnswer + after
                    val line = LearnLine(text, answerAt = before.length until before.length + item.expectedAnswer.length)
                    val said = item.expectedAnswer.trimEnd(*SENTENCE_ENDS) + "!"
                    val (asked, shown) = if (type == StudyQuestionType.FILL_BLANK) {
                        (before + words.gap + after).trim() to "${words.theWordIs} $said"
                    } else {
                        words.whatDoesItMean(item.promptText) to "${words.itMeans} $said"
                    }
                    val beats = listOf(LearnBeat.Say(asked, 0)) + thinking + LearnBeat.Say(shown, 0) + LearnBeat.Say(line.spoken, 0) + yourTurn
                    LearnCard(type, listOf(line), languageTag, beats = beats)
                }
            }
        }

        /** The whole poem, line by line. */
        fun ofPoem(title: String, body: String, languageTag: String) =
            LearnCard(kind = null, body.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { LearnLine(it) }, languageTag, title)

        /** A very short sentence stays with the one before it: alone it would be mumbled. */
        private fun sentences(text: String): List<String> = text.lines()
            .flatMap { it.split(SpokenLesson.betweenSentences) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .fold(emptyList()) { lines, next ->
                val last = lines.lastOrNull()
                if (last != null && minOf(last.length, next.length) < SHORTEST_SENTENCE) lines.dropLast(1) + "$last $next" else lines + next
            }

        private const val SHORTEST_SENTENCE = 20
        private val SENTENCE_ENDS = charArrayOf('.', '।', '!', '?', ',', ';', ':')
    }
}

/** One thing Mithu does on a card. */
sealed interface LearnBeat {
    /** He says [words], with line [line] lit up, if any. */
    data class Say(val words: String, val line: Int? = null) : LearnBeat

    /** He is quiet, so that the child can think of the answer before he shows it. */
    data object Think : LearnBeat
}

/** What is lit up while Mithu says it. */
data class LearnLine(
    val text: String,
    val spoken: String = text,
    /** Where the answer stands in a sentence that had a gap. */
    val answerAt: IntRange? = null,
)

/**
 * Mithu's little phrases in the language of the lesson, which his voice speaks; not that of the screen.
 * Each is long enough not to be mumbled. No line has a "…" inside: the voice trails off at it and mumbles the word after it,
 * as it did "what?" in a gap; and "hmm" is read as "hum". The pause before an answer is the time to think instead.
 */
private class LearnWords(
    /** Said in place of the missing word, in the flow of the sentence as a teacher reads it. */
    val gap: String,
    val theWordIs: String,
    val itMeans: String,
    val whatDoesItMean: (String) -> String,
    val think: List<String>,
    val yourTurn: List<String>,
) {
    companion object {
        val ENGLISH = LearnWords(
            gap = "blank",
            theWordIs = "The missing word is",
            itMeans = "It means",
            whatDoesItMean = { "${it.replaceFirstChar(Char::uppercaseChar)}. What does $it mean?" },
            think = listOf("What could it be? Think!", "Can you think of the answer?", "Think of your answer first."),
            yourTurn = listOf("Now you say it, out loud!", "Your turn! Say it out loud.", "Now you try it. Say it!"),
        )
        val HINDI = LearnWords(
            gap = "खाली जगह",
            theWordIs = "सही शब्द है",
            itMeans = "इसका अर्थ है",
            whatDoesItMean = { "$it। $it का अर्थ क्या है?" },
            think = listOf("क्या हो सकता है? सोचो!", "क्या तुम उत्तर सोच सकते हो?", "पहले अपना उत्तर सोचो।"),
            yourTurn = listOf("अब तुम ज़ोर से बोलो!", "तुम्हारी बारी! ज़ोर से बोलो।", "अब तुम कोशिश करो, बोलो!"),
        )
    }
}
