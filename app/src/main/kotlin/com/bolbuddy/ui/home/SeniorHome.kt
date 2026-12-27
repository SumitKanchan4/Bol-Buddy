package com.bolbuddy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.ComingExam
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.ReadAloudButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.plan.daysLeft
import com.bolbuddy.ui.plan.examDaysLeft
import com.bolbuddy.ui.plan.title
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate

private val PageSide = 16.dp
private val RowMinHeight = 60.dp
private val BarHeight = 7.dp
private val TimeWidth = 62.dp

/** One small box for each chapter gets too narrow to see above this many. */
private const val MOST_BOXES = 30

/** Home of the board exam years: the next exam, today's lessons by the clock, and the weakest chapters. */
@Composable
internal fun SeniorHomeContent(
    uiState: HomeUiState,
    /** What to do today, or `null` until it is known. */
    today: List<PileBook>?,
    reader: PageReader,
    onChangeKid: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenExam: (ComingExam?) -> Unit,
    onOpenChapter: (topicId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = PageSide, vertical = 12.dp),
        ) {
            Row(Modifier.weight(1f)) { KidSwitcher(uiState.profile, onChangeKid, color = BolBuddyColors.CardSurface) }
            RoundButton(R.drawable.ic_settings, stringResource(R.string.kid_parents), onOpenSettings, Modifier.testTag("open_settings"))
            ReadAloudButton(reader, if (today == null) null else pageText(uiState, today))
        }
        MithuSays(reader.words, Modifier.padding(horizontal = PageSide))
        if (today == null) return@Column
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = PageSide, end = PageSide, top = 6.dp, bottom = PageSide),
        ) {
            ExamCard(uiState.nextExam, uiState.today, onOpenExam)
            Today(today, onOpenPlan, onAnyStart = reader::stop)
            if (uiState.weakestChapters.isNotEmpty()) {
                Column {
                    SectionTitle(stringResource(R.string.senior_weakest))
                    uiState.weakestChapters.forEach { chapter ->
                        val subjectId = uiState.chapters.firstOrNull { it.id == chapter.topicId }?.subjectId
                        val subjectName = uiState.allSubjects.firstOrNull { it.id == subjectId }?.name.orEmpty()
                        WeakChapter(chapter, chapter.bookTitle.ifEmpty { subjectTitle(subjectName) }) { onOpenChapter(chapter.topicId) }
                    }
                }
            }
        }
    }
}

@Composable
private fun pageText(uiState: HomeUiState, today: List<PileBook>): String {
    val exam = uiState.nextExam
    val left = today.filter { !it.isDone }.map { it.spokenName }.distinct()
    val lessons = when {
        left.isNotEmpty() -> stringResource(R.string.home_read_books_plain, uiState.kidName, spokenList(left))
        today.isEmpty() -> stringResource(R.string.home_read_empty, uiState.kidName)
        else -> stringResource(R.string.home_read_done, uiState.kidName)
    }
    return listOfNotNull(
        lessons,
        exam?.let {
            val days = it.daysLeft(uiState.today)
            val paper = it.paper
            when {
                paper == null -> stringResource(R.string.exam_read_round, it.round!!.name, examDaysLeft(days))
                days == 0 -> stringResource(R.string.senior_read_exam_today, subjectSpokenName(paper.subjectName))
                else -> pluralStringResource(R.plurals.senior_read_exam, days, subjectSpokenName(paper.subjectName), days)
            }
        },
        uiState.weakestChapters.firstOrNull()?.let { stringResource(R.string.senior_read_weakest, it.title) },
    ).joinToString(" ")
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.titleLarge,
    color = BolBuddyColors.NeutralInk,
    modifier = modifier.padding(bottom = 6.dp).semantics { heading() },
)

/** The days to the next exam, and how much of what it asks is learnt. Tapping it changes the exam, or adds the first one. */
@Composable
private fun ExamCard(next: ComingExam?, today: LocalDate, onOpen: (ComingExam?) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BolBuddyColors.NeutralInk)
            .clickable { onOpen(next) }
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("senior_exam"),
    ) {
        if (next == null) {
            Text(stringResource(R.string.senior_no_exam), style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(stringResource(R.string.senior_no_exam_text), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            return@Column
        }
        val days = next.daysLeft(today)
        val exam = next.paper
        val examName = exam?.title() ?: next.round!!.name
        if (days == 0) {
            Text(stringResource(R.string.senior_exam_today, examName), style = MaterialTheme.typography.headlineMedium, color = Color.White)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("$days", style = MaterialTheme.typography.displayLarge, color = Color.White, modifier = Modifier.alignByBaseline())
                Text(
                    text = pluralStringResource(R.plurals.senior_exam_days, days, examName),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
            }
        }
        if (exam == null) {
            Text(stringResource(R.string.exam_no_papers), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            return@Column
        }
        exam.roundName?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Color.White) }
        if (exam.chapterCount == 0) {
            Text(stringResource(if (exam.hasChapters) R.string.senior_exam_no_chapters else R.string.exam_no_chapters), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            return@Column
        }
        val learnt = exam.learntChapterCount
        if (exam.chapterCount <= MOST_BOXES) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(exam.chapterCount) { place ->
                    val color = if (place < learnt) BolBuddyColors.StarGold else Color.White.copy(alpha = 0.22f)
                    Box(Modifier.weight(1f).height(12.dp).background(color, RoundedCornerShape(2.dp)))
                }
            }
        }
        val left = exam.chapterCount - learnt
        val perDay = (left + days - 1) / days.coerceAtLeast(1)
        Text(
            text = listOfNotNull(
                pluralStringResource(R.plurals.senior_exam_learnt, exam.chapterCount, learnt, exam.chapterCount),
                pluralStringResource(R.plurals.senior_exam_per_day, perDay, perDay).takeIf { left > 0 && days > 0 },
            ).joinToString(" "),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}

@Composable
private fun Today(lessons: List<PileBook>, onOpenPlan: () -> Unit, onAnyStart: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.senior_today), Modifier.weight(1f))
            TextLink(stringResource(R.string.senior_timetable), onOpenPlan, Modifier.testTag("senior_timetable"))
        }
        if (lessons.isEmpty()) {
            Text(stringResource(R.string.senior_nothing), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText)
        }
        lessons.forEachIndexed { index, lesson ->
            LessonRow(lesson, isNext = index == lessons.indexOfFirst { !it.isDone }, Modifier.testTag("senior_lesson_$index")) {
                onAnyStart()
                lesson.onStart()
            }
        }
    }
}

/** A thin line above each row, as in a printed timetable. */
private fun Modifier.ruledAbove(): Modifier = drawBehind { drawLine(BolBuddyColors.LabelRule, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }

@Composable
private fun LessonRow(lesson: PileBook, isNext: Boolean, modifier: Modifier, onStart: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().ruledAbove().clickable(onClick = onStart).heightIn(min = RowMinHeight).padding(vertical = 6.dp),
    ) {
        if (lesson.time != null) {
            Text(lesson.time, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.widthIn(min = TimeWidth))
        }
        Box(Modifier.size(width = 12.dp, height = 34.dp).background(subjectVisualStyle(lesson.subjectName).cover, RoundedCornerShape(3.dp)))
        Column(modifier = Modifier.weight(1f)) {
            Text(lesson.title, style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk)
            Text(lesson.detail, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
        }
        when {
            isNext -> Text(
                text = stringResource(R.string.home_start),
                style = MaterialTheme.typography.titleSmall,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.background(BolBuddyColors.StarGold, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            )
            lesson.isDone -> Text(stringResource(R.string.plan_done), style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.GreenInk)
        }
    }
}

@Composable
private fun WeakChapter(chapter: ChapterSummary, bookName: String, onOpen: () -> Unit) {
    val percent = chapter.learntPercent ?: 0
    val spoken = stringResource(R.string.subject_learnt_spoken, percent)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().ruledAbove().clickable(onClick = onOpen).heightIn(min = RowMinHeight).padding(vertical = 6.dp)
            .testTag("weak_${chapter.topicId}"),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(chapter.title, style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk)
            Text(bookName, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
        }
        LearntBar(percent, Modifier.width(74.dp).height(BarHeight))
        Text(
            text = stringResource(R.string.home_last_score, percent),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { contentDescription = spoken },
        )
    }
}
