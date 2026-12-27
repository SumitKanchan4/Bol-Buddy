package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.ExamRoundEntity
import com.bolbuddy.core.data.ExamSlot
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.MenuButton
import com.bolbuddy.ui.components.MenuChoice
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

private val RowMinHeight = 56.dp
private val HintShape = RoundedCornerShape(18.dp)

/**
 * One big exam as the school's date sheet: the calendar stays open, one line is marked, and a tap on a day gives it that day
 * and marks the next line. Every tap is saved at once.
 */
@Composable
internal fun DateSheetScreen(
    round: ExamRoundEntity,
    plan: StudyPlan,
    subjects: List<SubjectEntity>,
    today: LocalDate,
    onSetDay: (ExamSlot, LocalDate) -> Unit,
    /** Opens the chapters of one paper. */
    onOpenPaper: (examId: Long) -> Unit,
    onRename: (String) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    val papers = plan.papersOf(round.id)
    val days = plan.daysOf(round)
    val slots = listOf(ExamSlot.FirstDay, ExamSlot.LastDay) + subjects.map { ExamSlot.Paper(it.id) }
    fun paperOf(slot: ExamSlot): PlannedExam? = (slot as? ExamSlot.Paper)?.let { papers.firstOrNull { paper -> paper.subjectId == it.subjectId } }
    fun dayOf(slot: ExamSlot): LocalDate? = when (slot) {
        ExamSlot.FirstDay -> round.firstEpochDay?.let(LocalDate::ofEpochDay)
        ExamSlot.LastDay -> round.lastEpochDay?.let(LocalDate::ofEpochDay)
        is ExamSlot.Paper -> paperOf(slot)?.day
    }
    var marked by remember(round.id) { mutableStateOf(slots.firstOrNull { dayOf(it) == null }) }
    // The next exam of the year is later than the ones that already have days.
    val startDay = days?.start ?: plan.rounds.mapNotNull { plan.daysOf(it)?.endInclusive }.maxOrNull() ?: today
    var month by remember(round.id) { mutableStateOf(YearMonth.from(startDay)) }

    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun mark(slot: ExamSlot) {
        marked = slot
        dayOf(slot)?.let { month = YearMonth.from(it) }
        scope.launch { scroll.animateScrollTo(0) } // back to the calendar, for the tap that comes next
    }

    fun setDay(day: LocalDate) {
        val slot = marked ?: return
        onSetDay(slot, day)
        val lastDay = dayOf(ExamSlot.LastDay)
        marked = if (slot == ExamSlot.FirstDay && (lastDay == null || lastDay < day)) {
            ExamSlot.LastDay
        } else {
            // First the lines below this one. The first and last day are optional once the subjects have theirs.
            val empty = slots.filter { it != slot && it is ExamSlot.Paper && dayOf(it) == null }
            empty.firstOrNull { slots.indexOf(it) > slots.indexOf(slot) } ?: empty.firstOrNull()
        }
    }

    val hint = when (val slot = marked) {
        null -> stringResource(R.string.exam_tap_none)
        ExamSlot.FirstDay -> stringResource(R.string.exam_tap_first)
        ExamSlot.LastDay -> stringResource(R.string.exam_tap_last)
        is ExamSlot.Paper -> stringResource(R.string.exam_tap_paper, subjectTitle(subjects.firstOrNull { it.id == slot.subjectId }?.name.orEmpty()))
    }

    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = round.name,
            subtitle = roundDays(plan, round, today),
            pageText = hint,
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
            menu = { RoundMenu(round.name, onRename, onRemove) },
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        ) {
            Text(
                text = hint,
                style = MaterialTheme.typography.titleMedium,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BolBuddyColors.AmberBg, HintShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("exam_hint"),
            )
            MonthSwitch(today, month) { month = it }
            MonthCard(month, picked = marked?.let(::dayOf), look = { dateSheetDay(it, today, papers, days) }, onPick = ::setDay)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                    val half = Modifier.weight(1f).fillMaxHeight()
                    EndDay(R.string.exam_first_day, dayOf(ExamSlot.FirstDay), marked == ExamSlot.FirstDay, half.testTag("exam_first_day")) { mark(ExamSlot.FirstDay) }
                    EndDay(R.string.exam_last_day, dayOf(ExamSlot.LastDay), marked == ExamSlot.LastDay, half.testTag("exam_last_day")) { mark(ExamSlot.LastDay) }
                }
                subjects.forEach { subject ->
                    val slot = ExamSlot.Paper(subject.id)
                    PaperRow(subject, paperOf(slot), marked == slot, onMark = { mark(slot) }, onOpenPaper)
                }
            }
        }
    }
}

@Composable
private fun dateSheetDay(day: LocalDate, today: LocalDate, papers: List<PlannedExam>, range: ClosedRange<LocalDate>?): DayLook {
    val onDay = papers.filter { it.day == day }
    val date = day.written(DAY_AND_MONTH_PATTERN)
    return DayLook(
        description = if (onDay.isEmpty()) date else stringResource(R.string.plan_exam_line, date, spokenList(onDay.map { subjectTitle(it.subjectName) })),
        background = when {
            onDay.isNotEmpty() -> BolBuddyColors.StarGold
            range != null && day in range -> BolBuddyColors.SoftBlueBg
            else -> BolBuddyColors.PageBackground
        },
        dots = onDay.map { subjectVisualStyle(it.subjectName).cover },
        isOpen = day >= today,
    )
}

@Composable
private fun Modifier.markable(isMarked: Boolean, onMark: () -> Unit): Modifier = this
    .clip(CardShape)
    .background(if (isMarked) BolBuddyColors.AmberBg else BolBuddyColors.CardSurface)
    .border(2.dp, if (isMarked) BolBuddyColors.PrimaryBlue else Color.Transparent, CardShape)
    .selectable(selected = isMarked, role = Role.RadioButton, onClick = onMark)

@Composable
private fun EndDay(label: Int, day: LocalDate?, isMarked: Boolean, modifier: Modifier, onMark: () -> Unit) = Column(
    verticalArrangement = Arrangement.Center,
    modifier = modifier.markable(isMarked, onMark).heightIn(min = RowMinHeight).padding(horizontal = 14.dp, vertical = 8.dp),
) {
    Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
    DayText(day)
}

@Composable
private fun DayText(day: LocalDate?) = Text(
    text = day?.written(SHORT_DAY_PATTERN) ?: stringResource(R.string.exam_no_day),
    style = MaterialTheme.typography.titleSmall,
    color = if (day == null) BolBuddyColors.MutedText else BolBuddyColors.NeutralInk,
)

/** One subject of the date sheet. What will be asked can be chosen as soon as it has a day. */
@Composable
private fun PaperRow(subject: SubjectEntity, paper: PlannedExam?, isMarked: Boolean, onMark: () -> Unit, onOpenPaper: (Long) -> Unit) = Column(
    modifier = Modifier
        .fillMaxWidth()
        .markable(isMarked, onMark)
        .testTag("exam_paper_${subject.id}")
        .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 36.dp)) {
        SubjectMark(subjectVisualStyle(subject.name).cover)
        Text(subjectTitle(subject.name), style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk, modifier = Modifier.weight(1f))
        DayText(paper?.day)
    }
    if (paper != null) {
        FilledTonalButton(
            onClick = { onOpenPaper(paper.id) },
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = BolBuddyColors.SoftBlueBg, contentColor = BolBuddyColors.PrimaryBlue),
            modifier = Modifier.padding(start = 38.dp).heightIn(min = 48.dp).testTag("exam_scope_${subject.id}"),
        ) {
            Text(examScope(paper.pickedCount, paper.isWholeSubject), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun RoundMenu(name: String, onRename: (String) -> Unit, onRemove: () -> Unit) {
    var isRenaming by remember { mutableStateOf(false) }
    var isRemoving by remember { mutableStateOf(false) }
    MenuButton(
        description = stringResource(R.string.exam_round_menu),
        tag = "exam_round_menu",
        choices = listOf(
            MenuChoice(stringResource(R.string.exam_round_rename), "exam_round_rename") { isRenaming = true },
            MenuChoice(stringResource(R.string.exam_remove), "exam_round_remove") { isRemoving = true },
        ),
    )
    if (isRenaming) {
        RoundNameDialog(stringResource(R.string.exam_round_rename), name, onDismiss = { isRenaming = false }) {
            isRenaming = false
            onRename(it)
        }
    }
    if (isRemoving) RemoveExam(name, R.string.exam_round_remove_text, onDismiss = { isRemoving = false }, onRemove)
}

@Composable
internal fun RemoveExam(name: String, consequence: Int, onDismiss: () -> Unit, onRemove: () -> Unit) = ConfirmDelete(
    title = stringResource(R.string.plan_remove_title, name),
    consequence = stringResource(consequence),
    yes = stringResource(R.string.plan_remove_yes),
    onDismiss = onDismiss,
    onDelete = onRemove,
)
