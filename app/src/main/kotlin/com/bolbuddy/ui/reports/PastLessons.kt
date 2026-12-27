package com.bolbuddy.ui.reports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.PastLesson
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.plan.DAY_AND_MONTH_PATTERN
import com.bolbuddy.ui.plan.clockTime
import com.bolbuddy.ui.plan.color
import com.bolbuddy.ui.plan.kindTitle
import com.bolbuddy.ui.plan.shownTitle
import com.bolbuddy.ui.plan.written
import com.bolbuddy.ui.theme.BolBuddyColors

private val LessonRowMinHeight = 56.dp

/** `9 of 12 done` */
@Composable
internal fun List<PastLesson>.doneText(): String = stringResource(R.string.report_planned_done, count { it.isDone }, size)

/** How much of the plan was done. It leads to the lessons one by one. */
@Composable
internal fun PastLessonsCard(lessons: List<PastLesson>, onOpen: () -> Unit) =
    ReportCard(Modifier.clickable(onClick = onOpen).testTag("report_planned")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                CardTitle(stringResource(R.string.report_planned))
                Text(lessons.doneText(), style = MaterialTheme.typography.bodyLarge)
            }
            Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.MutedText, modifier = Modifier.size(18.dp))
        }
        ProgressLine(lessons.count { it.isDone } * 100 / lessons.size, height = 12.dp)
    }

/** Every planned lesson of the period, day by day, done or missed. */
@Composable
internal fun PastLessonsContent(
    period: ReportPeriod,
    /** `null` until they are read from the database. */
    lessons: List<PastLesson>?,
    reader: PageReader,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = remember(lessons) { lessons.orEmpty().groupBy { it.day }.toList() }
    val none = stringResource(R.string.report_planned_none)
    Column(modifier = modifier.fillMaxSize()) {
        PageHeader(
            title = stringResource(R.string.report_planned),
            subtitle = period.fullName(),
            pageText = lessons?.let { if (it.isEmpty()) none else stringResource(R.string.report_read_planned, it.doneText()) },
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        if (lessons == null) return@Column
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
            modifier = Modifier.fillMaxSize().testTag("report_planned_days"),
        ) {
            if (days.isEmpty()) item { Text(none, style = MaterialTheme.typography.bodyLarge) }
            items(days, key = { (day, _) -> day.toEpochDay() }) { (day, ofDay) ->
                ReportCard {
                    CardTitle(day.written(DAY_AND_MONTH_PATTERN))
                    Column {
                        // The first lesson of the day on top, as in the plan.
                        ofDay.asReversed().forEach {
                            CardLine()
                            PastLessonRow(it)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PastLessonRow(past: PastLesson) {
    val lesson = past.lesson
    val result = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(past.isDone)
            Text(
                text = stringResource(if (past.isDone) R.string.plan_done else R.string.report_planned_missed),
                style = MaterialTheme.typography.titleSmall,
                color = if (past.isDone) BolBuddyColors.GreenInk else BolBuddyColors.RedInk,
            )
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = LessonRowMinHeight)
            .padding(vertical = 6.dp)
            .testTag("report_planned_${past.day}_${lesson.id}"),
    ) {
        SmallBook(lesson.color)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(lesson.shownTitle(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = listOfNotNull(clockTime(lesson.minuteOfDay), lesson.target.kind?.let { kindTitle(it) }).joinToString(),
                style = MaterialTheme.typography.bodySmall,
                color = BolBuddyColors.MutedText,
            )
            if (isLargeText()) result()
        }
        if (!isLargeText()) result()
    }
}
