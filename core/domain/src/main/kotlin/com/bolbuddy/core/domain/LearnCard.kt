package com.bolbuddy.core.domain

/** One thing of a chapter that Mithu reads out before it is practised. It is never marked. */
data class LearnCard(
    /** `null` for a poem. */
    val kind: StudyQuestionType?,
    val lines: List<LearnLine>,
    val languageTag: String,
    /** The name of a poem. */
    val title: String? = null,
) {
    companion object {
        /** A question with its answer sentence by sentence, or the whole sentence of a gap or a meaning. */
        fun ofQuestion(type: StudyQuestionType, prompt: String, answer: String, languageTag: String): LearnCard {
            val item = StudyQuizItem(type = type, promptText = prompt.trim(), expectedAnswer = answer.trim(), languageTag = languageTag)
            val lines = when (type) {
                StudyQuestionType.QA -> listOf(LearnLine(item.promptText)) + sentences(item.expectedAnswer).map { LearnLine(it) }
                StudyQuestionType.DICTATION -> item.copy(expectedAnswer = item.promptText).let { listOf(LearnLine(it.promptText, it.spokenCorrection)) }
                StudyQuestionType.FILL_BLANK, StudyQuestionType.WORD_MEANING -> {
                    val (before, after) = item.textAroundGap
                    val text = before + item.expectedAnswer + after
                    listOf(LearnLine(text, answerAt = before.length until before.length + item.expectedAnswer.length))
                }
            }
            return LearnCard(type, lines, languageTag)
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
    }
}

/** What is lit up while Mithu says it. */
data class LearnLine(
    val text: String,
    val spoken: String = text,
    /** Where the answer stands in a sentence that had a gap. */
    val answerAt: IntRange? = null,
)
