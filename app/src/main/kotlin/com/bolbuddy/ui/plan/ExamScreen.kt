package com.bolbuddy.ui.plan

import android.app.DatePickerDialog
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.DownButton
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.home.nameInBook
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** One exam: which subject, on which day, and which chapters will be asked. A whole exam timetable can be entered in one go. */
@Composable
internal fun ExamScreen(
    subjects: List<SubjectEntity>,
    /** Of all the [subjects]. */
    chapters: List<Chapter>,
    today: LocalDate,
    onSave: (subjectId: Long, day: LocalDate, topicIds: Set<Long>) -> Unit,
    /** After the last exam was saved, or to go back without saving. */
    onLeave: () -> Unit,
    /** The exam to change, with the chapters chosen for it, or `null` for a new one. */
    exam: PlannedExam? = null,
    examTopicIds: Set<Long> = emptySet(),
    onRemove: () -> Unit = {},
    planned: List<PlannedExam> = emptyList(),
    startSubjectId: Long? = null,
    startDay: LocalDate? = null,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    var subjectId by rememberSaveable { mutableStateOf(exam?.subjectId ?: startSubjectId ?: subjects.withoutExam(planned, today)?.id) }
    var epochDay by rememberSaveable { mutableStateOf((exam?.day ?: startDay)?.toEpochDay()) }
    var picked by rememberSaveable { mutableStateOf(examTopicIds.toList()) }
    var isRemoving by remember { mutableStateOf(false) }
    var savedName by rememberSaveable { mutableStateOf<String?>(null) }

    val subject = subjects.firstOrNull { it.id == subjectId } ?: subjects.firstOrNull()
    val ownChapters = chapters.filter { it.subjectId == subject?.id }
    val pickedHere = ownChapters.map { it.id }.filter { it in picked }.toSet()
    val day = epochDay?.let(LocalDate::ofEpochDay)

    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = stringResource(if (exam == null) R.string.exam_add else R.string.exam_change),
            subtitle = null,
            pageText = stringResource(R.string.exam_read),
            reader = reader,
            onBack = onLeave,
            color = BolBuddyColors.NeutralInk,
        )
        if (subject == null) return@Column
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(R.string.plan_subject) { label ->
                    Dropdown(label, subject, subjects, { subjectTitle(it.name) }, { subjectId = it.id }, Modifier.testTag("exam_subject"))
                }
                Choice(R.string.exam_day) { label ->
                    ExamDay(label, day, earliest = exam?.day?.takeIf { it < today } ?: today) {
                        epochDay = it.toEpochDay()
                        savedName = null
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.exam_which_chapters),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.semantics { heading() },
                )
                Column(Modifier.fillMaxWidth().clip(CardShape).background(BolBuddyColors.CardSurface)) {
                    ChapterCheck(stringResource(R.string.exam_whole), isPicked = pickedHere.isEmpty(), "exam_whole") { picked = emptyList() }
                    ownChapters.forEach { chapter ->
                        HorizontalDivider(color = BolBuddyColors.CardEdge)
                        ChapterCheck(nameInBook(chapter.bookTitle, chapter.title), isPicked = chapter.id in pickedHere, "exam_chapter_${chapter.id}") { isPicked ->
                            picked = if (isPicked) picked + chapter.id else picked - chapter.id
                        }
                    }
                }
            }
        }

        val name = stringResource(R.string.plan_exam, subjectTitle(subject.name))
        val summary = when {
            day != null -> stringResource(R.string.exam_sum, name, day.written(DAY_AND_MONTH_PATTERN), examDaysLeft(ChronoUnit.DAYS.between(today, day).toInt()), examScope(pickedHere.size))
            savedName != null -> stringResource(R.string.exam_saved, savedName.orEmpty())
            else -> stringResource(R.string.exam_pick_day)
        }

        if (isRemoving) RemoveExam(name, onDismiss = { isRemoving = false }, onRemove)

        fun save(andThen: () -> Unit) {
            if (day == null) {
                reader.toggle(summary) // says what is missing
            } else {
                onSave(subject.id, day, pickedHere)
                andThen()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().background(BolBuddyColors.SoftBlueBg, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Image(painterResource(R.drawable.mithu_talk), contentDescription = null, modifier = Modifier.size(width = 46.dp, height = 56.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyLarge,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("exam_summary"),
                )
            }
            GoldButton(stringResource(R.string.exam_save), onClick = { save(onLeave) }, Modifier.fillMaxWidth().testTag("exam_save"))
            if (exam != null) {
                PlainButton(stringResource(R.string.exam_remove), onClick = { isRemoving = true }, Modifier.fillMaxWidth().testTag("exam_remove"))
            } else if (subjects.size > 1) {
                PlainButton(
                    text = stringResource(R.string.exam_save_next),
                    onClick = {
                        save {
                            savedName = name
                            subjectId = (subjects - subject).withoutExam(planned, today)?.id ?: subject.id
                            epochDay = null
                            picked = emptyList()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("exam_save_next"),
                )
            }
        }
    }
}

@Composable
private fun RemoveExam(name: String, onDismiss: () -> Unit, onRemove: () -> Unit) = ConfirmDelete(
    title = stringResource(R.string.plan_remove_title, name),
    consequence = stringResource(R.string.exam_remove_text),
    yes = stringResource(R.string.plan_remove_yes),
    onDismiss = onDismiss,
    onDelete = onRemove,
)

/** The first subject without a coming exam, else the first one. */
private fun List<SubjectEntity>.withoutExam(planned: List<PlannedExam>, today: LocalDate): SubjectEntity? =
    firstOrNull { subject -> planned.none { it.subjectId == subject.id && it.day >= today } } ?: firstOrNull()

/** The phone's own calendar, which every family already knows. */
@Composable
private fun ExamDay(label: String, day: LocalDate?, earliest: LocalDate, onChoose: (LocalDate) -> Unit) {
    val context = LocalContext.current
    DownButton(
        text = day?.written(DAY_AND_MONTH_PATTERN) ?: stringResource(R.string.exam_pick),
        label = label,
        modifier = Modifier.testTag("exam_day"),
        onClick = {
            val shown = day ?: earliest
            DatePickerDialog(
                context,
                { _, year, month, dayOfMonth -> onChoose(LocalDate.of(year, month + 1, dayOfMonth)) }, // the calendar counts months from 0
                shown.year,
                shown.monthValue - 1,
                shown.dayOfMonth,
            ).apply { datePicker.minDate = earliest.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.show()
        },
    )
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
