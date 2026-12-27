package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.bolbuddy.ui.components.RoundButton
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
private const val MONTH_AND_YEAR_PATTERN = "LLLL yyyy"

/** More than this many lessons on one day would be too narrow to read. */
private const val BLOCKS_ON_A_DAY = 3
private const val DAYS_IN_A_WEEK = 7
private val ExamCardWidth = 230.dp
private val DayColumnWidth = 72.dp
private val RowMinHeight = 48.dp
private val DayCellMinHeight = 54.dp
private val BlockShape = RoundedCornerShape(9.dp)
private val DayCellShape = RoundedCornerShape(10.dp)

/** The timetable: this week as a school timetable, or a month with its exams. */
@Composable
internal fun PlanContent(
    today: LocalDate,
    /** `null` until it is read from the database. */
    plan: StudyPlan?,
    reader: PageReader,
    onOpenLesson: (PlannedLesson) -> Unit,
    onAdd: (weekday: Int) -> Unit,
    onRemoveLesson: (lessonId: Long) -> Unit,
    onAddExam: (day: LocalDate?) -> Unit,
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
                ComingExams(today, plan.exams.filter { it.day >= today }, onOpenExam, onAdd = { onAddExam(examDay) })
                if (isMonth) {
                    MonthSwitch(today, picked, ::pick)
                    MonthCard(today, plan, picked, ::pick)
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
                    onAdd(picked.dayOfWeek.value)
                },
                SheetChoice(stringResource(R.string.exam_add), R.drawable.ic_plan, "plan_add_exam") {
                    isAdding = false
                    onAddExam(examDay)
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
    val nextExam = plan.exams.firstOrNull { it.day >= today } ?: return lessonText
    return stringResource(R.string.plan_read_exam, lessonText, subjectSpokenName(nextExam.subjectName), nextExam.day.written(DAY_AND_MONTH_PATTERN))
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
    val exams = plan.examsOn(day)
    return if (exams.isEmpty()) lessons else stringResource(R.string.plan_day_exam_spoken, lessons, spokenList(exams.map { subjectTitle(it.subjectName) }))
}

/** Goes from this month to the later ones. A month that is over cannot be planned. */
@Composable
private fun MonthSwitch(today: LocalDate, picked: LocalDate, onPick: (LocalDate) -> Unit) {
    val firstDay = picked.withDayOfMonth(1)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (YearMonth.from(picked) > YearMonth.from(today)) {
            RoundButton(
                icon = R.drawable.ic_back,
                description = stringResource(R.string.plan_month_before),
                onClick = { onPick(maxOf(firstDay.minusMonths(1), today)) },
                modifier = Modifier.testTag("plan_month_before"),
            )
        } else {
            Spacer(Modifier.size(RowMinHeight))
        }
        Text(
            text = picked.written(MONTH_AND_YEAR_PATTERN),
            style = MaterialTheme.typography.titleLarge,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() }.testTag("plan_month_name"),
        )
        RoundButton(
            icon = R.drawable.ic_next,
            description = stringResource(R.string.plan_month_next),
            onClick = { onPick(firstDay.plusMonths(1)) },
            modifier = Modifier.testTag("plan_month_next"),
        )
    }
}

@Composable
private fun MonthCard(today: LocalDate, plan: StudyPlan, picked: LocalDate, onPick: (LocalDate) -> Unit) {
    val month = YearMonth.from(picked)
    val emptyBefore = month.atDay(1).dayOfWeek.value - 1
    val days = List(emptyBefore) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .selectableGroup(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.clearAndSetSemantics {}) {
            DayOfWeek.entries.forEach { weekday ->
                Text(
                    text = weekday.getDisplayName(TextStyle.NARROW, currentLocale()),
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        days.chunked(DAYS_IN_A_WEEK).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    if (day == null) Spacer(Modifier.weight(1f)) else DayCell(day, today, plan, day == picked, onPick, Modifier.weight(1f))
                }
                repeat(DAYS_IN_A_WEEK - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, today: LocalDate, plan: StudyPlan, isPicked: Boolean, onPick: (LocalDate) -> Unit, modifier: Modifier) {
    val hasExam = plan.examsOn(day).isNotEmpty()
    val description = dayDescription(day, plan)
    val background = when {
        hasExam -> BolBuddyColors.StarGold
        day == today -> BolBuddyColors.NeutralInk
        else -> BolBuddyColors.PageBackground
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(DayCellShape)
            .background(background)
            .border(3.dp, if (isPicked) BolBuddyColors.PrimaryBlue else Color.Transparent, DayCellShape)
            .selectable(selected = isPicked, role = Role.RadioButton, onClick = { onPick(day) })
            .testTag("plan_date_${day.dayOfMonth}")
            .clearAndSetSemantics { contentDescription = description }
            .heightIn(min = DayCellMinHeight)
            .padding(top = 6.dp, bottom = 5.dp),
    ) {
        Text(
            text = "${day.dayOfMonth}",
            style = MaterialTheme.typography.titleSmall,
            color = if (background == BolBuddyColors.NeutralInk) Color.White else BolBuddyColors.NeutralInk,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            plan.lessonsOn(day).take(BLOCKS_ON_A_DAY).forEach { lesson ->
                // On the dark cell of today, a dark subject colour would not show.
                val dot = if (background == BolBuddyColors.NeutralInk) BolBuddyColors.StarGold else lesson.color
                Box(Modifier.size(8.dp).background(dot, RoundedCornerShape(3.dp)))
            }
        }
    }
}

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
            val details = listOfNotNull(lesson.target.kind?.let { kindTitle(it) }, lesson.minutes?.let { stringResource(R.string.plan_minutes, it) })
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
    val title = stringResource(R.string.plan_exam, subjectTitle(exam.subjectName))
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

/** The exams still to come, side by side at the top, where the add button never covers them. Without any, the place to add the first one. */
@Composable
private fun ComingExams(today: LocalDate, exams: List<PlannedExam>, onOpen: (PlannedExam) -> Unit, onAdd: () -> Unit) {
    if (exams.isEmpty()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(BolBuddyColors.CardSurface)
                .clickable(role = Role.Button, onClick = onAdd)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("plan_no_exam"),
        ) {
            Icon(painterResource(R.drawable.ic_plan), contentDescription = null, tint = BolBuddyColors.NeutralInk)
            Column {
                Text(stringResource(R.string.senior_no_exam), style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
                Text(stringResource(R.string.senior_no_exam_text), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.PrimaryBlue)
            }
        }
        return
    }
    BoxWithConstraints {
        val cardWidth = if (exams.size == 1) maxWidth else ExamCardWidth
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max),
        ) {
            exams.forEach { exam ->
                val style = subjectVisualStyle(exam.subjectName)
                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .fillMaxHeight()
                        .notebookCover(style.cover, style.ruling)
                        .clickable(role = Role.Button) { onOpen(exam) }
                        .testTag("plan_exam_${exam.id}")
                        .padding(start = 26.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    ExamTexts(exam, today)
                }
            }
        }
    }
}

@Composable
private fun ExamTexts(exam: PlannedExam, today: LocalDate) {
    Text(stringResource(R.string.plan_exam, subjectTitle(exam.subjectName)), style = MaterialTheme.typography.titleMedium, color = Color.White)
    Text(
        text = stringResource(R.string.plan_exam_line, exam.day.written(SHORT_DAY_PATTERN), examDaysLeft(exam.daysLeft(today))),
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White,
    )
    Text(exam.status(), style = MaterialTheme.typography.bodyMedium, color = Color.White)
}
