package com.bolbuddy.core.domain

/**
 * What can be practised in a chapter, besides its poems.
 */
enum class StudyQuestionType(
    val label: String,
    val shortLabel: String,
    /** A dictation word is its own answer, so it is saved once, as the prompt. */
    val hasAnswer: Boolean = true,
) {
    QA(label = "Question & Answer", shortLabel = "Q&A"),
    FILL_BLANK(label = "Fill in the Blanks", shortLabel = "Blanks"),
    WORD_MEANING(label = "Word Meanings", shortLabel = "Meanings"),
    DICTATION(label = "Dictation", shortLabel = "Dictation", hasAnswer = false),
    ;

    companion object {
        fun fromStorage(raw: String): StudyQuestionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QA
    }
}

/**
 * Editable draft pair parsed from OCR, shared text, or manual input before persisting to Room.
 */
data class StudyQuestionDraft(
    val promptText: String,
    val answerText: String,
    val type: StudyQuestionType,
    val languageOverrideTag: String? = null,
) {
    /** Trimmed and ready to save, or `null` while something is missing. */
    fun completed(): StudyQuestionDraft? {
        val draft = copy(promptText = promptText.trim(), answerText = if (type.hasAnswer) answerText.trim() else "")
        return draft.takeIf { it.promptText.isNotEmpty() && (it.answerText.isNotEmpty() || !type.hasAnswer) }
    }
}

/**
 * Shared 3-tier accuracy badge color rule (`>=80%` Green, `50–79%` Amber, `<50%` Red).
 */
fun resolveAccuracySignal(percent: Int): FeedbackSignal = when {
    percent >= ACCURACY_GREEN_THRESHOLD -> FeedbackSignal.GREEN
    percent >= ACCURACY_AMBER_THRESHOLD -> FeedbackSignal.AMBER
    else -> FeedbackSignal.RED
}

/** From this score up, work counts as good: it shows green and its chapter counts as learnt. */
const val ACCURACY_GREEN_THRESHOLD = 80
private const val ACCURACY_AMBER_THRESHOLD = 50
