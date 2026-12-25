package com.bolbuddy.core.domain

/**
 * Natural spoken correction entry fed to [TtsEngine] from end-of-session mistake reviews.
 */
data class SpokenMistakeCue(
    val speechText: String,
    val languageTag: String = PoemTextNormalizer.LANG_ENGLISH,
)

/**
 * Turns table equations and questions with their answers into sentences that sound natural.
 */
object MistakeSpeechFormatter {

    fun formatTableMistake(expectedEquation: String): SpokenMistakeCue {
        val clean = expectedEquation
            .replace("×", " times ")
            .replace("*", " times ")
            .replace("=", " is ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return SpokenMistakeCue(speechText = clean, languageTag = PoemTextNormalizer.LANG_ENGLISH)
    }

    /** A question followed by its answer. */
    fun formatAnswer(question: String, answer: String, languageTag: String): SpokenMistakeCue {
        val isHindi = languageTag == PoemTextNormalizer.LANG_HINDI
        val cleanQuestion = question.replace(Regex("\\s+"), " ").trim()
        val separator = if (cleanQuestion.takeLast(1) in SENTENCE_ENDS) " " else if (isHindi) "। " else ". "
        val lead = if (isHindi) "सही उत्तर" else "Correct answer"
        return SpokenMistakeCue(speechText = "$cleanQuestion$separator$lead: ${answer.trim()}", languageTag = languageTag)
    }

    private const val SENTENCE_ENDS = "?!.।"
}
