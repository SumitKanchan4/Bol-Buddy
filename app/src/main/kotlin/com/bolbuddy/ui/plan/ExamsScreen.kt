package com.bolbuddy.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.AddPlace
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.NotebookRuling
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.home.NameDialog
import com.bolbuddy.ui.home.NameField
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate

private val RowMinHeight = 60.dp

/** The whole school year: the big exams, and the class tests. */
@Composable
internal fun ExamsScreen(
    plan: StudyPlan,
    subjectCount: Int,
    today: LocalDate,
    onAddRounds: (names: List<String>) -> Unit,
    onOpenRound: (roundId: Long) -> Unit,
    /** `null` adds a class test. */
    onOpenTest: (examId: Long?) -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    var isNaming by remember { mutableStateOf(false) }
    val usual = stringArrayResource(R.array.exam_usual).toList()
    // The next one on top, and what is over below.
    val (comingTests, pastTests) = plan.exams.filter { it.roundId == null }.partition { it.day >= today }
    val tests = comingTests + pastTests.asReversed()

    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = stringResource(R.string.exams_title),
            subtitle = null,
            pageText = stringResource(if (plan.rounds.isEmpty()) R.string.exams_read_empty else R.string.exams_read),
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            modifier = Modifier.weight(1f).testTag("exams_list"),
        ) {
            if (plan.rounds.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.exams_read_empty), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.NeutralInk)
                        GoldButton(stringResource(R.string.exams_add_usual), onClick = { onAddRounds(usual) }, Modifier.fillMaxWidth().testTag("exams_add_usual"))
                        Text(usual.joinToString(), style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
                    }
                }
            }
            items(plan.rounds, key = { "round ${it.id}" }) { round ->
                val papers = plan.papersOf(round.id).size
                ExamLineCard(
                    color = BolBuddyColors.NeutralInk,
                    title = round.name,
                    lines = listOfNotNull(
                        roundDays(plan, round, today) ?: stringResource(R.string.exam_no_days),
                        if (papers > 0) stringResource(R.string.exam_subjects_set, papers, subjectCount) else null,
                    ),
                    modifier = Modifier.testTag("exam_round_${round.id}"),
                ) { onOpenRound(round.id) }
            }
            item { AddPlace(stringResource(R.string.exam_round_add), onAdd = { isNaming = true }, Modifier.testTag("exam_round_add")) }
            item {
                Text(
                    text = stringResource(R.string.exam_class_tests),
                    style = MaterialTheme.typography.titleLarge,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.padding(top = 10.dp).semantics { heading() },
                )
            }
            item { AddPlace(stringResource(R.string.exam_add), onAdd = { onOpenTest(null) }, Modifier.testTag("exam_test_add")) }
            items(tests, key = { "test ${it.id}" }) { test ->
                ExamLineCard(
                    color = subjectVisualStyle(test.subjectName).cover,
                    title = test.title(),
                    lines = listOf(stringResource(R.string.plan_exam_line, test.day.written(SHORT_DAY_PATTERN), examDaysLeft(test.daysLeft(today))), test.status()),
                    modifier = Modifier.testTag("exam_test_${test.id}"),
                ) { onOpenTest(test.id) }
            }
        }
    }
    if (isNaming) {
        RoundNameDialog(stringResource(R.string.exam_round_add), name = "", onDismiss = { isNaming = false }) {
            isNaming = false
            onAddRounds(listOf(it))
        }
    }
}

@Composable
internal fun RoundNameDialog(title: String, name: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) = NameDialog(
    title = title,
    fields = listOf(NameField(stringResource(R.string.exam_round_name), "exam_round_name_input", name)),
    onDismiss = onDismiss,
    onConfirm = { (typed) -> onConfirm(typed) },
    yes = stringResource(R.string.kid_save),
)

@Composable
private fun ExamLineCard(color: Color, title: String, lines: List<String>, modifier: Modifier, onOpen: () -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
        .fillMaxWidth()
        .clip(CardShape)
        .background(BolBuddyColors.CardSurface)
        .clickable(role = Role.Button, onClick = onOpen)
        .heightIn(min = RowMinHeight)
        .padding(horizontal = 14.dp, vertical = 10.dp),
) {
    SubjectMark(color)
    Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText) }
    }
    Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.MutedText, modifier = Modifier.size(18.dp))
}

@Composable
internal fun SubjectMark(color: Color) =
    Box(Modifier.size(width = 26.dp, height = 32.dp).notebookCover(color, NotebookRuling.SINGLE_LINES))
