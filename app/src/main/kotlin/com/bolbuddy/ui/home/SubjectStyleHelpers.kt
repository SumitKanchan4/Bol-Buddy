package com.bolbuddy.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ui.components.NotebookRuling
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.roundToInt

/** Look of one subject: its emoji, and the colour and ruling of its notebook cover. */
internal data class SubjectVisualStyle(
    val iconText: String,
    val cover: Color,
    val ruling: NotebookRuling,
) {
    /** Pale tint of the cover, for cards on the pages that are not redesigned yet. */
    val containerColor: Color get() = lerp(BolBuddyColors.CardSurface, cover, 0.10f)
    val borderColor: Color get() = lerp(BolBuddyColors.CardSurface, cover, 0.35f)
}

internal fun subjectVisualStyle(subjectName: String): SubjectVisualStyle {
    val clean = subjectName.trim().lowercase()
    return when {
        ClassCatalog.isMathsSubject(clean) ->
            SubjectVisualStyle("\uD83D\uDCD0", BolBuddyColors.CoverMaths, NotebookRuling.SQUARES)
        clean == "english" ->
            SubjectVisualStyle("\uD83D\uDCD6", BolBuddyColors.CoverEnglish, NotebookRuling.FOUR_LINES)
        clean == "hindi" ->
            SubjectVisualStyle("\u0905", BolBuddyColors.CoverHindi, NotebookRuling.SINGLE_LINES)
        // "Social Science" is not a science book.
        clean == "evs" || (clean.contains("sci") && !clean.contains("social")) ->
            SubjectVisualStyle("\uD83C\uDF3F", BolBuddyColors.CoverScience, NotebookRuling.DOTS)
        else ->
            SubjectVisualStyle("\uD83C\uDF0D", BolBuddyColors.CoverOther, NotebookRuling.DIAGONAL)
    }
}

/** The subject as printed on the book itself: a Hindi book says it in Hindi. */
@Composable
internal fun subjectTitle(subjectName: String): String =
    if (subjectName.equals(PracticeDataRepository.SUBJECT_HINDI, ignoreCase = true)) {
        stringResource(R.string.subject_hindi)
    } else {
        subjectName
    }

/**
 * Returns a clean optional language subtitle ONLY for non-Hindi/non-English subjects configured
 * for Hindi speech (`हिंदी माध्यम`). Never emits `(EN)` or `(HI)` clutter on English/Hindi.
 */
internal fun optionalSubjectMediumLabel(subject: SubjectEntity): String? {
    if (ClassCatalog.isFixedLanguageSubject(subject.name)) return null
    return if (subject.languageTag.equals(PoemTextNormalizer.LANG_HINDI, ignoreCase = true)) {
        "\u0939\u093F\u0902\u0926\u0940 \u092E\u093E\u0927\u094D\u092F\u092E"
    } else {
        null
    }
}

internal fun computeSubjectAccuracyPercent(
    subject: SubjectEntity,
    sessions: List<PracticeSessionEntity>,
): Int? {
    val matched = if (ClassCatalog.isMathsSubject(subject.name)) {
        sessions.filter { it.subjectId == subject.id || it.mode == "TABLES" || it.mode == "RANDOM_TABLES" }
    } else {
        sessions.filter { it.subjectId == subject.id }
    }
    if (matched.isEmpty()) return null
    return matched.map { it.accuracyPercent }.average().roundToInt()
}

internal fun computeChapterAccuracyPercent(
    topic: TopicEntity,
    sessions: List<PracticeSessionEntity>,
): Int? {
    val matched = sessions.filter { it.topicId == topic.id }
    if (matched.isEmpty()) return null
    return matched.map { it.accuracyPercent }.average().roundToInt()
}

internal fun masteryPillColors(percent: Int): Pair<Color, Color> = when {
    percent >= 80 -> BolBuddyColors.GreenBg to BolBuddyColors.GreenInk
    percent >= 55 -> BolBuddyColors.AmberBg to BolBuddyColors.AmberInk
    else -> BolBuddyColors.RedBg to BolBuddyColors.RedInk
}
