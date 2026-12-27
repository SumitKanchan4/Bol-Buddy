package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ExamEntity
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.home.nameInBook
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** A class test, or one paper of a big exam: what will be asked. The day of a paper is chosen on its date sheet. */
@Composable
internal fun ExamScreen(
    subjects: List<SubjectEntity>,
    /** Of all the [subjects]. */
    chapters: List<Chapter>,
    plan: StudyPlan,
    today: LocalDate,
    onSave: (exam: ExamEntity, topicIds: Set<Long>) -> Unit,
    onBack: () -> Unit,
    /** The exam to change, with the chapters chosen for it, or `null` for a new class test. */
    exam: PlannedExam? = null,
    examTopicIds: Set<Long> = emptySet(),
    onRemove: () -> Unit = {},
    startSubjectId: Long? = null,
    startDay: LocalDate? = null,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    var subjectId by rememberSaveable { mutableStateOf(exam?.subjectId ?: startSubjectId) }
    var roundId by rememberSaveable { mutableStateOf(exam?.roundId) }
    var epochDay by rememberSaveable { mutableStateOf((exam?.day ?: startDay)?.toEpochDay()) }
    var picked by rememberSaveable { mutableStateOf(examTopicIds.toList()) }
    var isWhole by rememberSaveable { mutableStateOf(exam?.isWholeSubject ?: false) }
    var isRemoving by remember { mutableStateOf(false) }

    val subject = subjects.firstOrNull { it.id == subjectId } ?: subjects.firstOrNull()
    val ownChapters = chapters.filter { it.subjectId == subject?.id }
    val pickedHere = ownChapters.map { it.id }.filter { it in picked }.toSet()
    val day = epochDay?.let(LocalDate::ofEpochDay)
    val round = plan.rounds.firstOrNull { it.id == roundId }
    var month by remember { mutableStateOf(YearMonth.from(day ?: today)) }
    val name = examTitle(subject?.name.orEmpty(), isClassTest = round == null)

    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = if (exam == null) stringResource(R.string.exam_add) else name,
            subtitle = round?.name,
            pageText = stringResource(if (round == null) R.string.exam_read else R.string.exam_read_paper),
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        if (subject == null) return@Column
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        ) {
            if (round == null) {
                Choice(R.string.plan_subject) { label ->
                    Dropdown(label, subject, subjects, { subjectTitle(it.name) }, { subjectId = it.id }, Modifier.testTag("exam_subject"))
                }
            }
            // Only the big exams in which this subject has no day yet: a paper never takes the place of another one unasked.
            val rounds = plan.rounds.filter { it.id == exam?.roundId || plan.papersOf(it.id).none { paper -> paper.subjectId == subject.id } }
            if (exam != null && rounds.isNotEmpty()) {
                Choice(R.string.exam_part_of) { label ->
                    Dropdown(label, round, listOf(null) + rounds, { it?.name ?: stringResource(R.string.exam_class_test) }, { roundId = it?.id }, Modifier.testTag("exam_part_of"))
                }
            }
            if (round == null) {
                MonthSwitch(today, month) { month = it }
                MonthCard(
                    month = month,
                    picked = day,
                    look = {
                        DayLook(
                            description = it.written(DAY_AND_MONTH_PATTERN),
                            background = if (it == day) BolBuddyColors.StarGold else BolBuddyColors.PageBackground,
                            isOpen = it >= today,
                        )
                    },
                    onPick = { epochDay = it.toEpochDay() },
                )
            }
            Text(
                text = stringResource(R.string.exam_which_chapters),
                style = MaterialTheme.typography.titleMedium,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.semantics { heading() },
            )
            Column(Modifier.fillMaxWidth().clip(CardShape).background(BolBuddyColors.CardSurface)) {
                ChapterCheck(stringResource(R.string.exam_whole), isPicked = isWhole, "exam_whole") {
                    isWhole = it
                    picked = emptyList()
                }
                ownChapters.forEach { chapter ->
                    HorizontalDivider(color = BolBuddyColors.CardEdge)
                    ChapterCheck(nameInBook(chapter.bookTitle, chapter.title), isPicked = chapter.id in pickedHere, "exam_chapter_${chapter.id}") { isPicked ->
                        isWhole = false
                        picked = if (isPicked) picked + chapter.id else picked - chapter.id
                    }
                }
            }
            if (exam != null) PlainButton(stringResource(R.string.exam_remove), onClick = { isRemoving = true }, Modifier.fillMaxWidth().testTag("exam_remove"))
        }

        if (isRemoving) RemoveExam(name, R.string.exam_remove_text, onDismiss = { isRemoving = false }, onRemove)
        val summary = if (day == null) {
            stringResource(R.string.exam_pick_day)
        } else {
            stringResource(R.string.exam_sum, name, day.written(DAY_AND_MONTH_PATTERN), examDaysLeft(ChronoUnit.DAYS.between(today, day).toInt()), examScope(pickedHere.size, isWhole))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("exam_summary"),
            )
            GoldButton(
                text = stringResource(R.string.exam_save),
                onClick = {
                    if (day == null) {
                        reader.toggle(summary) // says what is missing
                    } else {
                        onSave(ExamEntity(exam?.id ?: 0L, subject.id, day.toEpochDay(), round?.id, isWhole), pickedHere)
                        onBack()
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("exam_save"),
            )
        }
    }
}

@Composable
private fun ChapterCheck(name: String, isPicked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isPicked, role = Role.Checkbox, onValueChange = onChange)
            .testTag(tag)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Checkbox(isPicked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = BolBuddyColors.PrimaryBlue, uncheckedColor = BolBuddyColors.MutedText))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.NeutralInk, modifier = Modifier.weight(1f))
    }
}
