package com.bolbuddy.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.BookReport
import com.bolbuddy.core.data.ItemReport
import com.bolbuddy.core.data.ItemTry
import com.bolbuddy.core.data.KindScore
import com.bolbuddy.core.data.PartReport
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.ACCURACY_GREEN_THRESHOLD
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.components.BarChart
import com.bolbuddy.ui.components.ChartBar
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.notebookHeader
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.home.color
import com.bolbuddy.ui.home.icon
import com.bolbuddy.ui.home.nameInBook
import com.bolbuddy.ui.home.subjectSpokenName
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.home.titleRes
import com.bolbuddy.ui.plan.DAY_AND_MONTH_PATTERN
import com.bolbuddy.ui.plan.tableTitle
import com.bolbuddy.ui.plan.written
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** After this many days a chapter is called forgotten rather than unfinished. */
private const val DAYS_TO_FORGET = 5
private const val MARKS_SHOWN = 4
private const val TRY_DATE_PATTERN = "d\nLLL"
private val RowMinHeight = 64.dp
private val MarkRowMinHeight = 48.dp

private fun Long.toDay(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

/** One book, or all tables: each chapter with what changed, and which kind of practice goes well. */
@Composable
internal fun BookReportContent(
    kidName: String,
    /** `null` for the tables. */
    subjectName: String?,
    period: ReportPeriod,
    report: BookReport?,
    today: LocalDate,
    reader: PageReader,
    onBack: () -> Unit,
    onOpen: (ReportPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = subjectName?.let { subjectVisualStyle(it) }
    val learntWell = report?.parts?.count { (it.percent ?: 0) >= ACCURACY_GREEN_THRESHOLD }
    val spokenName = subjectName?.let { subjectSpokenName(it) } ?: stringResource(R.string.home_tables)
    Column(modifier = modifier.fillMaxSize()) {
        PageHeader(
            title = subjectName?.let { subjectTitle(it) } ?: stringResource(R.string.home_tables),
            subtitle = period.fullName(),
            pageText = learntWell?.let { stringResource(R.string.report_read_book, spokenName, it, report.parts.size) },
            reader = reader,
            onBack = onBack,
            modifier = if (style != null) Modifier.notebookHeader(style.cover, style.ruling) else Modifier.background(BolBuddyColors.SlateWall),
        )
        if (report == null) return@Column
        ScrollingCards {
            ReportCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    CardTitle(stringResource(if (subjectName == null) R.string.home_tables else R.string.report_chapters), Modifier.weight(1f))
                    Text(stringResource(R.string.report_learnt), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
                }
                if (report.parts.isEmpty()) Text(stringResource(R.string.report_empty), style = MaterialTheme.typography.bodyLarge)
                Column {
                    report.parts.forEach { part ->
                        CardLine()
                        val page = part.target.tableNumber?.let { ReportPage.Table(it) } ?: ReportPage.Chapter(part.target.topicId!!)
                        PartRow(part, today) { onOpen(page) }
                    }
                }
            }
            if (report.kinds.isNotEmpty()) {
                ReportCard(Modifier.testTag("report_kinds")) {
                    CardTitle(stringResource(R.string.report_good_at, kidName))
                    report.kinds.sortedByDescending { it.percent }.forEach { KindRow(it) }
                }
            }
        }
    }
}

@Composable
private fun ScrollingCards(content: @Composable ColumnScope.() -> Unit) = Column(
    verticalArrangement = Arrangement.spacedBy(16.dp),
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
    content = content,
)

@Composable
private fun PartRow(part: PartReport, today: LocalDate, onOpen: () -> Unit) {
    val title = part.target.tableNumber?.let { tableTitle(it) } ?: nameInBook(part.bookTitle, part.title.orEmpty())
    val percent = part.percent
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .heightIn(min = RowMinHeight)
            .padding(vertical = 8.dp)
            .testTag("report_part_${part.target.tableNumber ?: part.target.topicId}"),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            part.note(today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText) }
        }
        if (percent != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.home_last_score, percent), style = MaterialTheme.typography.titleLarge)
                part.percentBefore?.let { Change(percent - it, MaterialTheme.typography.labelMedium) }
            }
        }
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.MutedText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PartReport.note(today: LocalDate): String? {
    val daysAgo = lastPractisedAtEpochMs?.let { ChronoUnit.DAYS.between(it.toDay(), today).toInt() }
    val left = leftToLearn ?: 0
    return when {
        percent == null -> stringResource(R.string.home_lesson_new)
        percent == 100 -> stringResource(R.string.report_learnt_well)
        daysAgo != null && daysAgo >= DAYS_TO_FORGET -> pluralStringResource(R.plurals.report_not_opened, daysAgo, daysAgo)
        left > 0 -> pluralStringResource(R.plurals.report_left, left, left)
        else -> null
    }
}

/** Long answers can be nearly right, so they show how closely they matched. */
private val KindScore.isMatched: Boolean get() = kind == StudyQuestionType.QA.name

private val KindScore.percent: Int
    get() = if (isMatched) averageMatchPercent ?: 0 else rightCount * 100 / answers.coerceAtLeast(1)

@Composable
private fun KindRow(score: KindScore) {
    val type = StudyQuestionType.entries.firstOrNull { it.name == score.kind }
    val (title, icon, color) = when (score.kind) {
        PracticeDataRepository.MODE_TABLES -> Triple(R.string.report_in_order, R.drawable.ic_mic, BolBuddyColors.CoverMaths)
        PracticeDataRepository.MODE_RANDOM_TABLES -> Triple(R.string.tables_any_order, R.drawable.ic_shuffle, BolBuddyColors.CoverOther)
        PracticeDataRepository.MODE_POEMS -> Triple(R.string.plan_poem, R.drawable.ic_poem, BolBuddyColors.CoverOther)
        else -> type?.let { Triple(it.titleRes, it.icon, it.color) } ?: return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 40.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(30.dp).background(color, RoundedCornerShape(9.dp))) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            ProgressLine(score.percent, height = 7.dp)
        }
        Text(
            text = when {
                score.rightCount == score.answers && score.percent == 100 -> stringResource(R.string.report_all_right)
                score.isMatched -> stringResource(R.string.chapter_match, score.percent)
                else -> stringResource(R.string.report_right_of, score.rightCount, score.answers)
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.4f), // every bar has the same length, so they can be compared
        )
    }
}

/** One chapter or one table, down to every single thing in it and every try. */
@Composable
internal fun ItemsReportContent(
    title: String,
    /** `null` until they are read from the database. */
    items: List<ItemReport>?,
    today: LocalDate,
    reader: PageReader,
    onBack: () -> Unit,
    onSay: (ItemReport) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (withPercent, rightOrWrong) = items.orEmpty().partition { it.kind in kindsWithPercent }
    val weakest = withPercent.filter { it.tries.isNotEmpty() }.minByOrNull { it.tries.last().percent } ?: withPercent.firstOrNull()
    var opened by rememberSaveable(items == null) { mutableStateOf(weakest?.key) }
    Column(modifier = modifier.fillMaxSize()) {
        PageHeader(
            title = title,
            subtitle = stringResource(R.string.report_every_try),
            pageText = items?.let { itemsText(withPercent.firstOrNull { it.key == opened } ?: weakest, rightOrWrong.isNotEmpty()) },
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        if (items == null) return@Column
        ScrollingCards {
            withPercent.forEach { item ->
                ItemCard(
                    item = item,
                    shownTitle = item.title.ifEmpty { title },
                    isOpen = item.key == opened || withPercent.size == 1,
                    today = today,
                    onToggle = { opened = item.key.takeIf { it != opened } }.takeIf { withPercent.size > 1 },
                    onSay = { onSay(item) },
                )
            }
            if (rightOrWrong.isNotEmpty()) MarksCard(rightOrWrong)
        }
    }
}

/** Only these can be nearly right. */
private val kindsWithPercent = setOf(StudyQuestionType.QA.name, PlanTarget.POEM, ItemReport.TABLE)

private val ItemReport.key: String get() = "$kind $id"

@Composable
private fun itemsText(open: ItemReport?, hasMarks: Boolean): String = listOfNotNull(
    open?.tries?.let { tries ->
        when (tries.size) {
            0 -> stringResource(R.string.report_not_tried)
            1 -> stringResource(R.string.report_read_try, tries.single().percent)
            else -> stringResource(R.string.report_read_tries, tries.first().percent, tries.last().percent)
        }
    },
    stringResource(R.string.report_read_marks).takeIf { hasMarks },
).joinToString(" ")

@Composable
private fun ItemCard(
    item: ItemReport,
    shownTitle: String,
    isOpen: Boolean,
    today: LocalDate,
    /** `null` when it is the only one, which stays open. */
    onToggle: (() -> Unit)?,
    onSay: () -> Unit,
) {
    val openOrClosed = stringResource(if (isOpen) R.string.report_open else R.string.report_closed)
    ReportCard(Modifier.testTag("report_item_${item.id}")) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (onToggle == null) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.fillMaxWidth().clickable(onClick = onToggle).semantics { stateDescription = openOrClosed }.heightIn(min = 48.dp)
            },
        ) {
            Text(shownTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            item.tries.lastOrNull()?.let { Text(stringResource(R.string.home_last_score, it.percent), style = MaterialTheme.typography.titleMedium) }
            if (onToggle != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_down),
                    contentDescription = null,
                    tint = BolBuddyColors.MutedText,
                    modifier = Modifier.size(20.dp).rotate(if (isOpen) 180f else 0f),
                )
            }
        }
        if (!isOpen) return@ReportCard
        if (item.tries.isEmpty()) {
            Text(stringResource(R.string.report_not_tried), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText)
        } else {
            BarChart(item.tries.map { it.toChartBar(today) })
        }
        if (item.missed.isNotEmpty()) {
            val parts = item.missed.map { pluralStringResource(R.plurals.report_missed_part, it.times, it.text, it.times) }
            Text(stringResource(R.string.report_missed, spokenList(parts)), style = MaterialTheme.typography.bodyLarge)
        }
        GoldButton(
            text = stringResource(R.string.report_say_now),
            onClick = onSay,
            icon = R.drawable.ic_mic,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("report_say_now"),
        )
    }
}

@Composable
private fun ItemTry.toChartBar(today: LocalDate): ChartBar {
    val day = completedAtEpochMs.toDay()
    val todayName = stringResource(R.string.report_today)
    return if (day == today) {
        ChartBar(todayName, spokenPercent(todayName, percent), percent)
    } else {
        ChartBar(day.written(TRY_DATE_PATTERN), spokenPercent(day.written(DAY_AND_MONTH_PATTERN), percent), percent)
    }
}

/** Words and blanks are right or wrong, so each of the last tries is one mark. */
@Composable
private fun MarksCard(items: List<ItemReport>) {
    val kinds = StudyQuestionType.entries.filter { type -> items.any { it.kind == type.name } }.map { stringResource(it.titleRes) }
    ReportCard(Modifier.testTag("report_marks")) {
        CardTitle(stringResource(R.string.report_last_tries, spokenList(kinds), MARKS_SHOWN))
        Column {
            items.forEach { item ->
                CardLine()
                MarkRow(item)
            }
        }
    }
}

@Composable
private fun MarkRow(item: ItemReport) {
    val isBlank = item.kind == StudyQuestionType.FILL_BLANK.name
    val tries = item.tries.takeLast(MARKS_SHOWN)
    val right = stringResource(R.string.report_mark_right)
    val wrong = stringResource(R.string.report_mark_wrong)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = MarkRowMinHeight)
            .padding(vertical = 6.dp)
            .testTag("report_item_${item.id}"),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(if (isBlank) item.answer else item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (isBlank) Text(item.title, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
        }
        if (tries.isEmpty()) {
            Text(stringResource(R.string.home_lesson_new), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clearAndSetSemantics { contentDescription = tries.joinToString { if (it.isRight) right else wrong } },
        ) {
            tries.forEach { Mark(it.isRight) }
        }
    }
}

@Composable
internal fun Mark(isRight: Boolean) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.size(26.dp).background(if (isRight) BolBuddyColors.GreenInk else BolBuddyColors.RedInk, CircleShape),
) {
    Icon(
        painter = painterResource(if (isRight) R.drawable.ic_tick else R.drawable.ic_close),
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(16.dp),
    )
}
