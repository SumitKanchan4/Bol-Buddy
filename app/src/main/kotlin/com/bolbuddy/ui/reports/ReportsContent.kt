package com.bolbuddy.ui.reports

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.PastLesson
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.WeakSpot
import com.bolbuddy.core.domain.BarLength
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.Score
import com.bolbuddy.core.domain.ScoreBefore
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyReport
import com.bolbuddy.core.domain.TrendBar
import com.bolbuddy.ui.components.BarChart
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ChartBar
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.PickTile
import com.bolbuddy.ui.home.countRes
import com.bolbuddy.ui.home.subjectSpokenName
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.plan.DAY_AND_MONTH_PATTERN
import com.bolbuddy.ui.plan.written
import com.bolbuddy.ui.theme.BolBuddyColors

private const val SHORT_DAY_PATTERN = "EEE"
private const val SHORT_DATE_PATTERN = "d\nLLL"
private const val SHORT_MONTH_PATTERN = "LLL"
private const val MONTH_AND_YEAR_PATTERN = "LLLL yyyy"
private const val YEAR_PATTERN = "yyyy"
private val BookRowMinHeight = 54.dp

/** How the child is doing: the score, how it changed, and each book. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportsContent(
    kidName: String,
    state: ReportsState,
    subjects: List<SubjectEntity>,
    reader: PageReader,
    onSelectPeriod: (ReportPeriod) -> Unit,
    onOpen: (ReportPage) -> Unit,
    onPractise: (topicId: Long, StudyQuestionType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = state.report
    val weakSubject = state.weakSpot?.let { stringResource(R.string.report_needs_help, subjectSpokenName(it.subjectName)) }
    Column(modifier = modifier.fillMaxSize()) {
        PageHeader(
            title = stringResource(R.string.report_title, kidName),
            subtitle = null,
            pageText = report?.let { pageText(kidName, it, state.period, weakSubject, state.pastLessons?.takeIf { past -> past.isNotEmpty() }) },
            reader = reader,
            onBack = null,
            color = BolBuddyColors.NeutralInk,
        )
        if (report == null) return@Column
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.selectableGroup(),
            ) {
                ReportPeriod.entries.forEach { period ->
                    PickTile(
                        text = period.shortName(),
                        isPicked = period == state.period,
                        onPick = { onSelectPeriod(period) },
                        pickedColor = BolBuddyColors.NeutralInk,
                        modifier = Modifier.weight(1f).fillMaxRowHeight().testTag("report_period_${period.name.lowercase()}"),
                    )
                }
            }
            val practised = (subjects + null).mapNotNull { subject -> report.books[subject?.id]?.let { subject to it } }
            ScoreCard(state.period, report, practised.map { (subject, score) -> ChartBar(bookTitle(subject), spokenScore(subject, score), score.percent) })
            state.pastLessons?.takeIf { it.isNotEmpty() }?.let { PastLessonsCard(it) { onOpen(ReportPage.Lessons) } }
            if (practised.isNotEmpty()) {
                ReportCard(Modifier.testTag("report_books")) {
                    CardTitle(stringResource(R.string.report_books))
                    Column {
                        practised.forEachIndexed { index, (subject, score) ->
                            if (index > 0) CardLine()
                            BookRow(subject, score) { onOpen(ReportPage.Book(subject?.id)) }
                        }
                    }
                    if (practised.any { (_, score) -> score.before != null }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            BeforeMark(16.dp)
                            Text(stringResource(R.string.report_was), style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
                        }
                    }
                }
            }
            state.weakSpot?.let { HelpCard(it, onPractise) }
        }
    }
}

@Composable
private fun pageText(kidName: String, report: StudyReport, period: ReportPeriod, weakSubject: String?, pastLessons: List<PastLesson>?): String {
    val score = report.score
    val text = if (score == null) {
        stringResource(R.string.report_read_empty, period.fullName())
    } else {
        stringResource(R.string.report_read, period.fullName(), kidName, score.percent)
    }
    val change = score?.change ?: 0
    return listOfNotNull(
        text,
        change.takeIf { it > 0 }?.let { stringResource(R.string.report_read_up, it) },
        change.takeIf { it < 0 }?.let { stringResource(R.string.report_read_down, -it) },
        pastLessons?.let { stringResource(R.string.report_read_planned, it.doneText()) },
        weakSubject?.let { stringResource(R.string.report_read_sentence, it) },
    ).joinToString(" ")
}

@Composable
private fun ScoreCard(period: ReportPeriod, report: StudyReport, bookBars: List<ChartBar>) {
    ReportCard(Modifier.testTag("report_score")) {
        val score = report.score
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (score != null) {
                Text(
                    text = stringResource(R.string.home_last_score, score.percent),
                    style = MaterialTheme.typography.displayLarge,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.testTag("report_percent"),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                val change = score?.change
                when {
                    score == null -> Text(stringResource(R.string.report_empty), style = MaterialTheme.typography.bodyLarge)
                    change == null -> Text(stringResource(R.string.report_first), style = MaterialTheme.typography.bodyLarge)
                    else -> {
                        Change(change, MaterialTheme.typography.titleMedium, Modifier.testTag("report_change"))
                        Text(comparedWith(score.comparedWith!!, period), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            val isHappy = score != null && (score.change ?: 0) >= 0
            Image(
                painter = painterResource(if (isHappy) R.drawable.mithu_joy else R.drawable.mithu_sit),
                contentDescription = null,
                modifier = Modifier.size(width = 50.dp, height = 60.dp),
            )
        }
        if (score != null) {
            BarChart(if (period == ReportPeriod.TODAY) bookBars else report.bars.map { it.toChartBar(report.barLength) })
            val lessons = pluralStringResource(R.plurals.report_lessons, report.lessons, report.lessons)
            Text(
                text = if (period == ReportPeriod.TODAY) {
                    lessons
                } else {
                    stringResource(R.string.report_did, lessons, pluralStringResource(R.plurals.report_on_days, report.daysPractised, report.daysPractised))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = BolBuddyColors.MutedText,
            )
        }
    }
}

@Composable
private fun comparedWith(before: ScoreBefore, period: ReportPeriod): String = when (before) {
    ScoreBefore.YESTERDAY -> stringResource(R.string.report_than_yesterday)
    ScoreBefore.LAST_TIME -> stringResource(R.string.report_than_last_time)
    ScoreBefore.SAME_DAYS_BEFORE -> stringResource(R.string.report_than_days_before, period.days!!)
    ScoreBefore.FIRST_MONTH -> stringResource(R.string.report_than_first_month)
    ScoreBefore.FIRST_DAY -> stringResource(R.string.report_than_first_day)
}

@Composable
private fun TrendBar.toChartBar(length: BarLength): ChartBar {
    val (label, spoken) = when (length) {
        BarLength.DAY -> SHORT_DAY_PATTERN to DAY_AND_MONTH_PATTERN
        BarLength.WEEK -> SHORT_DATE_PATTERN to DAY_AND_MONTH_PATTERN
        BarLength.MONTH -> SHORT_MONTH_PATTERN to MONTH_AND_YEAR_PATTERN
        BarLength.YEAR -> YEAR_PATTERN to YEAR_PATTERN
    }
    val time = firstDay.written(spoken).let { if (length == BarLength.WEEK) stringResource(R.string.report_week_from, it) else it }
    return ChartBar(firstDay.written(label), spokenPercent(time, percent), percent)
}

/** What a screen reader says for one bar. */
@Composable
internal fun spokenPercent(what: String, percent: Int?): String =
    percent?.let { stringResource(R.string.report_bar, what, it) } ?: stringResource(R.string.report_bar_empty, what)

/** `null` stands for the tables, which belong to no book. */
@Composable
private fun bookTitle(subject: SubjectEntity?): String = subject?.let { subjectTitle(it.name) } ?: stringResource(R.string.home_tables)

@Composable
private fun spokenScore(subject: SubjectEntity?, score: Score): String =
    spokenPercent(subject?.let { subjectSpokenName(it.name) } ?: stringResource(R.string.home_tables), score.percent)

@Composable
private fun BookRow(subject: SubjectEntity?, score: Score, onOpen: () -> Unit) {
    val spoken = listOfNotNull(spokenScore(subject, score), score.change?.let { changeText(it) }).joinToString()
    val line = @Composable { modifier: Modifier -> ProgressLine(score.percent, height = 12.dp, modifier = modifier, before = score.before) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .testTag("report_book_${subject?.id ?: "tables"}")
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .clearAndSetSemantics { contentDescription = spoken }
            .heightIn(min = BookRowMinHeight)
            .padding(vertical = 6.dp),
    ) {
        SmallBook(subject?.let { subjectVisualStyle(it.name).cover } ?: BolBuddyColors.Slate)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(0.8f)) {
            Text(bookTitle(subject), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (isLargeText()) line(Modifier)
        }
        if (!isLargeText()) line(Modifier.weight(1f))
        Text(
            text = stringResource(R.string.home_last_score, score.percent),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.MutedText, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SmallBook(color: Color) = Row(
    Modifier.size(width = 26.dp, height = 30.dp).background(color, RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 7.dp, bottomEnd = 7.dp)),
) {
    Box(Modifier.size(width = 5.dp, height = 30.dp).background(BolBuddyColors.CoverSpine, RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp)))
}

/** Where practice helps most, with the way to it. */
@Composable
private fun HelpCard(spot: WeakSpot, onPractise: (Long, StudyQuestionType) -> Unit) {
    val type = StudyQuestionType.fromStorage(spot.kind)
    val words = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(stringResource(R.string.report_needs_help, subjectTitle(spot.subjectName)), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.report_help_what, spot.title, pluralStringResource(type.countRes, spot.wrongCount, spot.wrongCount)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    val button = @Composable {
        GoldButton(
            text = stringResource(R.string.report_practise),
            onClick = { onPractise(spot.topicId, type) },
            modifier = Modifier.padding(bottom = 4.dp).testTag("report_practise"),
        )
    }
    val card = Modifier
        .fillMaxWidth()
        .background(BolBuddyColors.AmberBg, CardShape)
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .testTag("report_help")
    if (isLargeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = card) {
            words(Modifier)
            button()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = card) {
            words(Modifier.weight(1f))
            button()
        }
    }
}
