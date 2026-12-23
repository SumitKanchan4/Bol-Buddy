package com.bolbuddy.ui.home

import androidx.compose.ui.graphics.Color
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.roundToInt

internal data class SubjectVisualStyle(
    val iconText: String,
    val containerColor: Color,
    val borderColor: Color,
    val accentColor: Color,
)

internal fun subjectVisualStyle(subjectName: String): SubjectVisualStyle {
    val clean = subjectName.trim().lowercase()
    return when {
        ClassCatalog.isMathsSubject(clean) -> SubjectVisualStyle(
            iconText = "\uD83D\uDCD0",
            containerColor = Color(0xFFEEF2FF),
            borderColor = Color(0xFFC7D2FE),
            accentColor = Color(0xFF4338CA),
        )
        clean == "english" -> SubjectVisualStyle(
            iconText = "\uD83D\uDCD6",
            containerColor = Color(0xFFE0F2FE),
            borderColor = Color(0xFFBAE6FD),
            accentColor = Color(0xFF0369A1),
        )
        clean == "hindi" -> SubjectVisualStyle(
            iconText = "\u0905",
            containerColor = Color(0xFFFEF3C7),
            borderColor = Color(0xFFFDE68A),
            accentColor = Color(0xFFB45309),
        )
        clean.contains("sci") || clean == "evs" -> SubjectVisualStyle(
            iconText = "\uD83C\uDF3F",
            containerColor = Color(0xFFDCFCE7),
            borderColor = Color(0xFFBBF7D0),
            accentColor = Color(0xFF15803D),
        )
        else -> SubjectVisualStyle(
            iconText = "\uD83C\uDF0D",
            containerColor = Color(0xFFF3E8FF),
            borderColor = Color(0xFFE9D5FF),
            accentColor = Color(0xFF7E22CE),
        )
    }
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
