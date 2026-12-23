package com.bolbuddy.core.domain

/**
 * Natural spoken correction entry fed to [TtsEngine] from end-of-session mistake reviews.
 */
data class SpokenMistakeCue(
    val speechText: String,
    val languageTag: String = PoemTextNormalizer.LANG_ENGLISH,
)

/**
 * Converts table equations, poem lines, and study Q&A mistakes into clear, natural spoken sentences
 * without awkward symbols (`×`, `→`, `____`).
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

    fun formatPoemMistake(expectedLine: String, languageTag: String): SpokenMistakeCue {
        val normalizedLang = if (languageTag.equals(PoemTextNormalizer.LANG_HINDI, ignoreCase = true)) {
            PoemTextNormalizer.LANG_HINDI
        } else {
            PoemTextNormalizer.LANG_ENGLISH
        }
        return SpokenMistakeCue(speechText = expectedLine.trim(), languageTag = normalizedLang)
    }

    fun formatStudyMistake(
        promptText: String,
        expectedAnswer: String,
        questionType: StudyQuestionType,
        languageTag: String,
    ): SpokenMistakeCue {
        val isHindi = languageTag.equals(PoemTextNormalizer.LANG_HINDI, ignoreCase = true)
        val normalizedLang = if (isHindi) PoemTextNormalizer.LANG_HINDI else PoemTextNormalizer.LANG_ENGLISH
        val cleanPrompt = promptText
            .replace(Regex("_{2,}"), if (isHindi) " खाली स्थान " else " blank ")
            .replace("→", " ")
            .replace("->", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val cleanAnswer = expectedAnswer.trim()

        val text = when {
            cleanPrompt.isEmpty() -> cleanAnswer
            questionType == StudyQuestionType.FILL_BLANK && promptText.contains(Regex("_{2,}")) -> {
                promptText.replace(Regex("_{2,}"), cleanAnswer).replace(Regex("\\s+"), " ").trim()
            }
            isHindi -> {
                val sep = if (cleanPrompt.endsWith("?") || cleanPrompt.endsWith("।") || cleanPrompt.endsWith(".")) " " else "। "
                "${cleanPrompt}${sep}सही उत्तर: $cleanAnswer"
            }
            else -> {
                val sep = if (cleanPrompt.endsWith("?") || cleanPrompt.endsWith("!") || cleanPrompt.endsWith(".")) " " else ". "
                "${cleanPrompt}${sep}Correct answer: $cleanAnswer"
            }
        }
        return SpokenMistakeCue(speechText = text, languageTag = normalizedLang)
    }
}
