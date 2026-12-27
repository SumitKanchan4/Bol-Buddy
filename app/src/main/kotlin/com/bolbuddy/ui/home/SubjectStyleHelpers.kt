package com.bolbuddy.ui.home

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.components.NotebookRuling
import com.bolbuddy.ui.theme.BolBuddyColors

/** Look of one subject: its emoji, and the colour and ruling of its notebook cover. */
internal data class SubjectVisualStyle(
    val iconText: String,
    val cover: Color,
    val ruling: NotebookRuling,
)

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

/** Usual school subjects. A name typed by the parent stays as typed. */
private val subjectNames = mapOf(
    PracticeDataRepository.SUBJECT_ENGLISH.lowercase() to R.string.subject_english,
    PracticeDataRepository.SUBJECT_HINDI.lowercase() to R.string.subject_hindi,
    PracticeDataRepository.SUBJECT_MATHS.lowercase() to R.string.subject_maths,
    "evs" to R.string.subject_evs,
    "science" to R.string.subject_science,
    "social science" to R.string.subject_social_science,
)

/** The subject as printed on the book itself: a Hindi book says it in Hindi. */
@Composable
internal fun subjectTitle(subjectName: String): String =
    subjectNames[subjectName.trim().lowercase()]?.let { stringResource(it) } ?: subjectName

/** The same outside a page, as in a reminder. */
internal fun subjectTitle(context: Context, subjectName: String): String =
    subjectNames[subjectName.trim().lowercase()]?.let(context::getString) ?: subjectName

/** A chapter or a subject, with the book in front when the subject has several: "Physics: Light". */
@Composable
internal fun nameInBook(bookTitle: String, name: String): String =
    if (bookTitle.isEmpty()) name else stringResource(R.string.name_in_book, bookTitle, name)

/** The covers of the books of one subject, beginning with the subject's own. */
internal fun bookCover(subjectName: String, place: Int): Color {
    val covers = listOf(BolBuddyColors.CoverScience, BolBuddyColors.CoverMaths, BolBuddyColors.CoverOther, BolBuddyColors.CoverEnglish, BolBuddyColors.CoverHindi)
    return covers[(covers.indexOf(subjectVisualStyle(subjectName).cover) + place) % covers.size]
}

/** The subject as said aloud, which the English voice can only do in English. */
@Composable
internal fun subjectSpokenName(subjectName: String): String =
    if (subjectName.equals(PracticeDataRepository.SUBJECT_HINDI, ignoreCase = true)) {
        stringResource(R.string.subject_hindi_spoken)
    } else {
        subjectTitle(subjectName)
    }

/** The class in the language of the app. The database keeps the English label. */
@Composable
internal fun classTitle(classLabel: String): String =
    when (val number = ClassCatalog.ALL_CLASSES.indexOf(classLabel)) {
        -1 -> classLabel
        0 -> stringResource(R.string.class_kg)
        else -> stringResource(R.string.class_number, number)
    }

/** The class as written on a notebook, after the word "Class": 4, or KG. */
@Composable
internal fun classNumber(classLabel: String): String =
    ClassCatalog.ALL_CLASSES.indexOf(classLabel).takeIf { it > 0 }?.toString() ?: classTitle(classLabel)

/** The kind of practice, as the chapter page and the timetable name it. */
internal val StudyQuestionType.titleRes: Int
    @StringRes get() = when (this) {
        StudyQuestionType.QA -> R.string.chapter_questions
        StudyQuestionType.FILL_BLANK -> R.string.chapter_blanks
        StudyQuestionType.WORD_MEANING -> R.string.chapter_meanings
        StudyQuestionType.DICTATION -> R.string.chapter_dictation
    }

internal val StudyQuestionType.icon: Int
    @DrawableRes get() = when (this) {
        StudyQuestionType.QA -> R.drawable.ic_question
        StudyQuestionType.FILL_BLANK -> R.drawable.ic_blank
        StudyQuestionType.WORD_MEANING -> R.drawable.ic_meaning
        StudyQuestionType.DICTATION -> R.drawable.ic_dictation
    }

/** The square behind [icon]. */
internal val StudyQuestionType.color: Color
    get() = when (this) {
        StudyQuestionType.QA -> BolBuddyColors.CoverEnglish
        StudyQuestionType.FILL_BLANK -> BolBuddyColors.CoverMaths
        StudyQuestionType.WORD_MEANING -> BolBuddyColors.CoverScience
        StudyQuestionType.DICTATION -> BolBuddyColors.CoverHindi
    }

/** "8 blanks to fill" */
internal val StudyQuestionType.countRes: Int
    @PluralsRes get() = when (this) {
        StudyQuestionType.QA -> R.plurals.home_questions
        StudyQuestionType.FILL_BLANK -> R.plurals.home_blanks
        StudyQuestionType.WORD_MEANING -> R.plurals.home_meanings
        StudyQuestionType.DICTATION -> R.plurals.home_dictation
    }
