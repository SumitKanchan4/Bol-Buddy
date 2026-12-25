package com.bolbuddy.ui.plan

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.data.PlannedLesson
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

private const val SECONDS_IN_A_MINUTE = 60L

/** `Friday 22`, and with the month for a day that may be far away. */
internal const val DAY_PATTERN = "EEEE d"
internal const val DAY_AND_MONTH_PATTERN = "EEEE d MMMM"

@Composable
internal fun LocalDate.written(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, currentLocale()))

/** The time as this phone shows it: `5:00 pm` or `17:00`. */
@Composable
internal fun clockTime(minuteOfDay: Int): String {
    val locale = currentLocale()
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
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
