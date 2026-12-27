package com.bolbuddy.ui.plan

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.data.ComingExam
import com.bolbuddy.core.data.ExamRoundEntity
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.components.currentLocale
import com.bolbuddy.ui.home.subjectSpokenName
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.home.titleRes
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private const val SECONDS_IN_A_MINUTE = 60L

/** `Friday 22`, and with the month for a day that may be far away. */
internal const val DAY_PATTERN = "EEEE d"
/** `Thu 22 Jan` */
internal const val SHORT_DAY_PATTERN = "EEE d MMM"
internal const val DAY_AND_MONTH_PATTERN = "EEEE d MMMM"

@Composable
internal fun LocalDate.written(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, currentLocale()))

/** The time as this phone shows it: `5:00 pm` or `17:00`. */
@Composable
internal fun clockTime(minuteOfDay: Int): String {
    currentLocale() // written anew when the language changes
    return clockTime(LocalContext.current, minuteOfDay)
}

internal fun clockTime(context: Context, minuteOfDay: Int): String {
    val locale = context.resources.configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
    return LocalTime.ofSecondOfDay(minuteOfDay * SECONDS_IN_A_MINUTE)
        .format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}

@Composable
internal fun tableTitle(table: Int): String = stringResource(R.string.home_table_title, table)

/** The chapter or the table, as the child knows it. */
@Composable
internal fun PlannedLesson.shownTitle(): String = target.tableNumber?.let { tableTitle(it) } ?: title.orEmpty()

/** The book it is in. A table is its own book. */
@Composable
internal fun PlannedLesson.bookTitle(): String = subjectName?.let { subjectTitle(it) } ?: shownTitle()

@Composable
internal fun PlannedLesson.spokenName(): String =
    target.tableNumber?.let { stringResource(R.string.home_table_spoken, it) } ?: subjectSpokenName(subjectName.orEmpty())

internal val PlannedLesson.color: Color
    get() = subjectName?.let { subjectVisualStyle(it).cover } ?: BolBuddyColors.Slate

/** Everything a lesson can hold, in the order of the chapter page. A new kind only has to join this list. */
internal val LessonKinds: List<String> = StudyQuestionType.entries.map { it.name } + PlanTarget.POEM

/** The name of one [PlanTarget.kind]. */
@Composable
internal fun kindTitle(kind: String): String =
    stringResource(if (kind == PlanTarget.POEM) R.string.plan_poem else StudyQuestionType.fromStorage(kind).titleRes)

internal fun PlannedExam.daysLeft(today: LocalDate): Int = ChronoUnit.DAYS.between(today, day).toInt()

internal fun ComingExam.daysLeft(today: LocalDate): Int = ChronoUnit.DAYS.between(today, day).toInt()

/** `8 days left`, `today` or `over`. */
@Composable
internal fun examDaysLeft(daysLeft: Int): String = when {
    daysLeft < 0 -> stringResource(R.string.plan_exam_over)
    daysLeft == 0 -> stringResource(R.string.plan_exam_today)
    else -> pluralStringResource(R.plurals.plan_exam_days, daysLeft, daysLeft)
}

/** `Maths exam`, or `Maths test` for a class test. */
@Composable
internal fun PlannedExam.title(): String = examTitle(subjectName, isClassTest = roundId == null)

@Composable
internal fun examTitle(subjectName: String, isClassTest: Boolean): String =
    stringResource(if (isClassTest) R.string.exam_test else R.string.plan_exam, subjectTitle(subjectName))

/** `From Mon 11 Jan to Fri 15 Jan, 15 days left`, or `null` while no day is known. */
@Composable
internal fun roundDays(plan: StudyPlan, round: ExamRoundEntity, today: LocalDate): String? {
    val days = plan.daysOf(round) ?: return null
    val first = days.start.written(SHORT_DAY_PATTERN)
    val dates = if (days.start == days.endInclusive) first else stringResource(R.string.exam_range, first, days.endInclusive.written(SHORT_DAY_PATTERN))
    val daysLeft = when {
        days.endInclusive < today -> -1
        else -> ChronoUnit.DAYS.between(today, days.start).toInt().coerceAtLeast(0)
    }
    return stringResource(R.string.plan_exam_line, dates, examDaysLeft(daysLeft))
}

/** `Chapters not added yet`, `Whole subject` or `3 chapters`. */
@Composable
internal fun examScope(pickedCount: Int, isWholeSubject: Boolean): String = when {
    isWholeSubject -> stringResource(R.string.exam_whole)
    pickedCount == 0 -> stringResource(R.string.exam_no_chapters)
    else -> pluralStringResource(R.plurals.exam_picked, pickedCount, pickedCount)
}

/** How ready the child is: `3 chapters, 45% learnt`. */
@Composable
internal fun PlannedExam.status(): String {
    val scope = examScope(pickedCount, isWholeSubject)
    return when {
        !hasChapters -> scope
        else -> learntPercent?.let { stringResource(R.string.exam_learnt, scope, it) } ?: stringResource(R.string.exam_empty, scope)
    }
}
