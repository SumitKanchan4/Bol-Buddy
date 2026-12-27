package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.ui.add.AddSheet
import com.bolbuddy.ui.add.SheetChoice
import com.bolbuddy.ui.components.AddButton
import com.bolbuddy.ui.components.AddButtonSpace
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.PickTile
import com.bolbuddy.ui.components.NotebookRuling
import com.bolbuddy.ui.components.currentLocale
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.home.subjectSpokenName
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private const val MONTH_PATTERN = "LLLL"

/** More than this many lessons on one day would be too narrow to read. */
private const val BLOCKS_ON_A_DAY = 3

/** So many days before an exam its missing chapters are asked for. */
private const val DAYS_TO_ASK_FOR_CHAPTERS = 14
private val ExamCardWidth = 230.dp
private val DayColumnWidth = 72.dp
private val RowMinHeight = 48.dp
private val BlockShape = RoundedCornerShape(9.dp)

/** The timetable: this week as a school timetable, or a month with its exams. */
@Composable
internal fun PlanContent(
    today: LocalDate,
    /** `null` until it is read from the database. */
    plan: StudyPlan?,
    reader: PageReader,
    onOpenLesson: (PlannedLesson) -> Unit,
    /** A lesson on this day: only then, or every week. */
    onAdd: (day: LocalDate, isOnce: Boolean) -> Unit,
    onRemoveLesson: (lessonId: Long) -> Unit,
    onAddTest: (day: LocalDate?) -> Unit,
    /** Opens the exams of the year, or one of them. */
    onOpenExams: (roundId: Long?) -> Unit,
    onOpenExam: (PlannedExam) -> Unit,
    onRemoveExam: (examId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isMonth by rememberSaveable { mutableStateOf(false) }
    var pickedEpochDay by rememberSaveable(today.toEpochDay()) { mutableLongStateOf(today.toEpochDay()) }
    val picked = LocalDate.ofEpochDay(pickedEpochDay)
    var isAdding by remember { mutableStateOf(false) }
    fun pick(day: LocalDate) {
        pickedEpochDay = day.toEpochDay()
    }
    // In the week only the weekday is chosen, not the day of an exam.
    val examDay = picked.takeIf { isMonth && it > today }
    Column(modifier = modifier.fillMaxSize()) {
        PageHeader(
            title = stringResource(R.string.plan_title),
            subtitle = null,
            pageText = plan?.let { pageText(it, today) },
            reader = reader,
            onBack = null,
            color = BolBuddyColors.NeutralInk,
        )
        if (plan == null) return@Column
        Box(modifier = Modifier.weight(1f)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = AddButtonSpace),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup()) {
                    PickTile(
                        text = stringResource(R.string.plan_week),
                        isPicked = !isMonth,
                        onPick = {
                            isMonth = false
                            if (picked.with(DayOfWeek.MONDAY) != today.with(DayOfWeek.MONDAY)) pick(today)
                        },
                        pickedColor = BolBuddyColors.NeutralInk,
                        modifier = Modifier.weight(1f).testTag("plan_week"),
                    )
                    PickTile(
                        text = (if (isMonth) picked else today).written(MONTH_PATTERN),
                        isPicked = isMonth,
                        onPick = { isMonth = true },
                        pickedColor = BolBuddyColors.NeutralInk,
                        modifier = Modifier.weight(1f).testTag("plan_month"),
                    )
                }
                ComingExams(today, plan, onOpenExam, onOpenExams)
                if (isMonth) {
                    val month = YearMonth.from(picked)
                    MonthSwitch(today, month) { pick(maxOf(it.atDay(1), today)) }
                    MonthCard(month, picked, look = { dayLook(it, today, plan) }, ::pick)
                } else {
                    WeekCard(today, plan, picked, ::pick)
                }
                OneDay(today, plan, picked, onOpenLesson, onRemoveLesson, onOpenExam, onRemoveExam)
            }
            AddButton(stringResource(R.string.plan_add), { isAdding = true }, Modifier.testTag("plan_add_button"))
        }
    }
    if (isAdding) {
        AddSheet(
            title = stringResource(R.string.plan_add_which),
            text = null,
            choices = listOf(
                SheetChoice(stringResource(R.string.plan_add_lesson), R.drawable.ic_book, "plan_add_lesson") {
                    isAdding = false
                    onAdd(picked, isMonth) // the month shows dates, the week weekdays
                },
                SheetChoice(stringResource(R.string.exam_add), R.drawable.ic_plan, "plan_add_exam") {
                    isAdding = false
                    onAddTest(examDay)
                },
                SheetChoice(stringResource(R.string.exams_title), R.drawable.ic_chart, "plan_add_exams") {
                    isAdding = false
                    onOpenExams(null)
                },
            ),
            onDismiss = { isAdding = false },
        )
    }
}

@Composable
private fun pageText(plan: StudyPlan, today: LocalDate): String {
    val lessons = plan.lessonsOn(today)
    val todayName = today.written("EEEE")
    val lessonText = if (lessons.isEmpty()) {
        stringResource(R.string.plan_read_free, todayName)
    } else {
        stringResource(R.string.plan_read_lessons, todayName, spokenList(lessons.map { it.spokenName() }.distinct()))
    }
    val nextExam = plan.nextExam(today) ?: return lessonText
    val name = nextExam.round?.name ?: subjectSpokenName(nextExam.paper!!.subjectName)
    return stringResource(R.string.plan_read_exam, lessonText, name, nextExam.day.written(DAY_AND_MONTH_PATTERN))
}

@Composable
private fun WeekCard(today: LocalDate, plan: StudyPlan, picked: LocalDate, onPick: (LocalDate) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
            .clip(CardShape)
            .selectableGroup(),
    ) {
        DayOfWeek.entries.forEach { weekday ->
            WeekRow(today.with(weekday), plan, isPicked = today.with(weekday) == picked, onPick)
            if (weekday != DayOfWeek.SUNDAY) HorizontalDivider(thickness = 1.5.dp, color = BolBuddyColors.CardEdge)
        }
    }
}

@Composable
private fun WeekRow(day: LocalDate, plan: StudyPlan, isPicked: Boolean, onPick: (LocalDate) -> Unit) {
    val lessons = plan.lessonsOn(day)
    val description = dayDescription(day, plan)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isPicked) BolBuddyColors.AmberBg else Color.Transparent)
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = { onPick(day) })
            .testTag("plan_day_${day.dayOfWeek.value}")
            .clearAndSetSemantics { contentDescription = description }
            .heightIn(min = RowMinHeight)
            .height(IntrinsicSize.Min)
            .padding(end = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.width(DayColumnWidth).fillMaxHeight().drawBehind {
                drawLine(BolBuddyColors.LabelMargin, Offset(size.width, 0f), Offset(size.width, size.height), 2.dp.toPx())
            },
        ) {
            Text(
                text = "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, currentLocale())} ${day.dayOfMonth}",
                style = MaterialTheme.typography.titleSmall,
                color = BolBuddyColors.NeutralInk,
            )
        }
        lessons.take(BLOCKS_ON_A_DAY).forEach { lesson ->
            val isDone = plan.isDone(lesson, day)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 5.dp)
                    .background(if (isDone) BolBuddyColors.CardEdge else lesson.color, BlockShape)
                    .fillMaxHeight()
                    .padding(horizontal = 3.dp),
            ) {
                Text(
                    text = if (isDone) stringResource(R.string.plan_block_done, lesson.bookTitle()) else lesson.bookTitle(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isDone) BolBuddyColors.NeutralInk else Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (lessons.size > BLOCKS_ON_A_DAY) {
            Text("+${lessons.size - BLOCKS_ON_A_DAY}", style = MaterialTheme.typography.labelMedium, color = BolBuddyColors.NeutralInk)
        }
    }
}

/** What a day holds, for a child who cannot see the colours. */
@Composable
private fun dayDescription(day: LocalDate, plan: StudyPlan): String {
    val count = plan.lessonsOn(day).size
    val lessons = pluralStringResource(R.plurals.plan_day_spoken, count, count, day.written(DAY_AND_MONTH_PATTERN))
    val exams = plan.examsOn(day).map { subjectTitle(it.subjectName) } + plan.roundsWithoutPapersOn(day).map { it.name }
    return if (exams.isEmpty()) lessons else stringResource(R.string.plan_day_exam_spoken, lessons, spokenList(exams))
}

@Composable
private fun dayLook(day: LocalDate, today: LocalDate, plan: StudyPlan) = DayLook(
    description = dayDescription(day, plan),
    background = when {
        plan.examsOn(day).isNotEmpty() || plan.roundsWithoutPapersOn(day).isNotEmpty() -> BolBuddyColors.StarGold
        day == today -> BolBuddyColors.NeutralInk
        else -> BolBuddyColors.PageBackground
    },
    dots = plan.lessonsOn(day).map { it.color },
)

/** Everything on the picked day. */
@Composable
private fun OneDay(
    today: LocalDate,
    plan: StudyPlan,
    day: LocalDate,
    onOpenLesson: (PlannedLesson) -> Unit,
    onRemoveLesson: (Long) -> Unit,
    onOpenExam: (PlannedExam) -> Unit,
    onRemoveExam: (Long) -> Unit,
) {
    val name = day.written(DAY_PATTERN)
    val lessons = plan.lessonsOn(day)
    val exams = plan.examsOn(day)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(if (day == today) stringResource(R.string.plan_today, name) else name, Modifier.testTag("plan_picked_day"))
        exams.forEach { ExamRow(it, today, onOpenExam, onRemoveExam) }
        lessons.forEach { LessonRow(it, plan.isDone(it, day), onOpenLesson, onRemoveLesson) }
        if (lessons.isEmpty() && exams.isEmpty()) {
            Text(
                text = stringResource(R.string.plan_free),
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.fillMaxWidth().background(BolBuddyColors.CardSurface, CardShape).padding(16.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge, color = BolBuddyColors.NeutralInk, modifier = modifier.semantics { heading() })

@Composable
private fun LessonRow(lesson: PlannedLesson, isDone: Boolean, onOpen: (PlannedLesson) -> Unit, onRemove: (Long) -> Unit) {
    val title = lesson.shownTitle()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BolBuddyColors.CardSurface)
            .clickable { onOpen(lesson) }
            .testTag("plan_lesson_${lesson.id}")
            .heightIn(min = 56.dp)
            .padding(start = 8.dp),
    ) {
        Box(Modifier.size(width = 34.dp, height = 40.dp).notebookCover(lesson.color, subjectVisualStyle(lesson.subjectName.orEmpty()).ruling))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = BolBuddyColors.NeutralInk)
            val details = listOfNotNull(lesson.target.kind?.let { kindTitle(it) }, lesson.minutes?.let { stringResource(R.string.plan_minutes, it) }, lesson.onlyDay?.let { stringResource(R.string.plan_once) })
            if (details.isNotEmpty()) {
                Text(details.joinToString(), style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
            }
        }
        Text(
            text = if (isDone) stringResource(R.string.plan_done) else clockTime(lesson.minuteOfDay),
            style = MaterialTheme.typography.titleSmall,
            color = if (isDone) BolBuddyColors.GreenInk else BolBuddyColors.NeutralInk,
        )
        RemoveButton(title, BolBuddyColors.MutedText, Modifier.testTag("plan_remove_${lesson.id}")) { onRemove(lesson.id) }
    }
}

@Composable
private fun ExamRow(exam: PlannedExam, today: LocalDate, onOpen: (PlannedExam) -> Unit, onRemove: (Long) -> Unit) {
    val style = subjectVisualStyle(exam.subjectName)
    val title = exam.title()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .notebookCover(style.cover, style.ruling)
            .clickable { onOpen(exam) }
            .testTag("plan_exam_row_${exam.id}")
            .heightIn(min = 56.dp)
            .padding(start = 26.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            ExamTexts(exam, today)
        }
        RemoveButton(title, Color.White, Modifier.testTag("plan_remove_exam_${exam.id}")) { onRemove(exam.id) }
    }
}

@Composable
private fun RemoveButton(name: String, tint: Color, modifier: Modifier, onRemove: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    IconButton(onClick = { isAsking = true }, modifier = modifier) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.plan_remove, name), tint = tint, modifier = Modifier.size(20.dp))
    }
    if (isAsking) {
        ConfirmDelete(
            title = stringResource(R.string.plan_remove_title, name),
            consequence = stringResource(R.string.plan_remove_text),
            yes = stringResource(R.string.plan_remove_yes),
            onDismiss = { isAsking = false },
            onDelete = onRemove,
        )
    }
}

/**
 * The nearest exams, side by side at the top, where the add button never covers them, and the way to all exams of the year.
 * Without any, the place to add the first one.
 */
@Composable
private fun ComingExams(today: LocalDate, plan: StudyPlan, onOpen: (PlannedExam) -> Unit, onOpenExams: (roundId: Long?) -> Unit) {
    if (plan.nextExam(today) == null) {
        ExamLine(stringResource(R.string.senior_no_exam), stringResource(R.string.senior_no_exam_text), Modifier.testTag("plan_no_exam")) { onOpenExams(null) }
        return
    }
    val exams = plan.nearestExams(today)
    val roundWithoutPapers = plan.nearestRound(today)?.takeIf { plan.papersOf(it.id).isEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints {
            val card = Modifier.width(if (exams.size + listOfNotNull(roundWithoutPapers).size == 1) maxWidth else ExamCardWidth).fillMaxHeight()
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max),
            ) {
                exams.forEach { exam ->
                    val style = subjectVisualStyle(exam.subjectName)
                    ExamCard(style.cover, style.ruling, card.testTag("plan_exam_${exam.id}"), onOpen = { onOpen(exam) }) { ExamTexts(exam, today) }
                }
                roundWithoutPapers?.let { round ->
                    ExamCard(BolBuddyColors.NeutralInk, NotebookRuling.SINGLE_LINES, card.testTag("plan_round_${round.id}"), onOpen = { onOpenExams(round.id) }) {
                        Text(round.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(roundDays(plan, round, today).orEmpty(), style = MaterialTheme.typography.bodyLarge, color = Color.White)
                        Text(stringResource(R.string.exam_no_papers), style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    }
                }
            }
        }
        val withoutChapters = exams.filter { !it.hasChapters && it.daysLeft(today) <= DAYS_TO_ASK_FOR_CHAPTERS }
        if (withoutChapters.isNotEmpty()) {
            val names = spokenList(withoutChapters.map { subjectTitle(it.subjectName) }.distinct())
            ExamLine(stringResource(R.string.exam_ask_chapters, names), null, Modifier.testTag("plan_ask_chapters"), BolBuddyColors.AmberBg) { onOpen(withoutChapters.first()) }
        }
        ExamLine(stringResource(R.string.exams_title), null, Modifier.testTag("plan_exams")) { onOpenExams(null) }
    }
}

@Composable
private fun ExamCard(color: Color, ruling: NotebookRuling, modifier: Modifier, onOpen: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = modifier
        .notebookCover(color, ruling)
        .clickable(role = Role.Button, onClick = onOpen)
        .padding(start = 26.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    content = content,
)

/** One line that leads to an exam page. */
@Composable
private fun ExamLine(title: String, text: String?, modifier: Modifier, color: Color = BolBuddyColors.CardSurface, onOpen: () -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
        .fillMaxWidth()
        .clip(CardShape)
        .background(color)
        .clickable(role = Role.Button, onClick = onOpen)
        .heightIn(min = RowMinHeight)
        .padding(horizontal = 16.dp, vertical = if (text == null) 6.dp else 12.dp)
        .then(modifier),
) {
    Icon(painterResource(R.drawable.ic_plan), contentDescription = null, tint = BolBuddyColors.NeutralInk)
    Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.PrimaryBlue)
    }
    Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.MutedText, modifier = Modifier.size(18.dp))
}

@Composable
private fun ExamTexts(exam: PlannedExam, today: LocalDate) {
    Text(exam.title(), style = MaterialTheme.typography.titleMedium, color = Color.White)
    exam.roundName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White) }
    Text(
        text = stringResource(R.string.plan_exam_line, exam.day.written(SHORT_DAY_PATTERN), examDaysLeft(exam.daysLeft(today))),
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White,
    )
    Text(exam.status(), style = MaterialTheme.typography.bodyMedium, color = Color.White)
}
