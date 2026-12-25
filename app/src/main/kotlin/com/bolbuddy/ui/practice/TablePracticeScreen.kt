package com.bolbuddy.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.MistakeSpeechFormatter
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StepStatus
import com.bolbuddy.core.domain.TableStep
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.ReadWhenOpened
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.components.slate
import com.bolbuddy.ui.theme.BolBuddyColors

/** One table said in order: every row of the slate is filled in as the child says it. */
@Composable
fun TablePracticeRouteScreen(
    uiState: TablePracticeUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onFinish: () -> Unit,
    onSayAgain: () -> Unit,
    onAnyOrder: () -> Unit,
    onLeave: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val session = uiState.session
    val microphone = rememberMicrophoneAccess(autoRequestPermission, initialPermissionGrantedOverride, onStopListening)
    LaunchedEffect(microphone.isAllowed) { if (microphone.isAllowed) onStartListening() }

    val hasJustMissed = rememberJustMissed(session.redFlashCount, hapticsEnabled)
    val rightCount = session.steps.count { it.status == StepStatus.CORRECT || it.status == StepStatus.SKIPPED_START }
    val saidCount = session.steps.count { it.status != StepStatus.PENDING }
    val missed = session.steps.filter { it.status == StepStatus.WRONG || it.status == StepStatus.MISSED }
    val result = stringResource(R.string.result_title, rightCount, session.steps.size)
    val reader = rememberPageReader(ttsEngine)
    val spoken = listOf(SpokenMistakeCue(result, stringResource(R.string.speech_language))) +
        missed.map { MistakeSpeechFormatter.formatTableMistake(it.formattedEquation) }
    ReadWhenOpened(reader, spoken, isReady = session.isFinished)

    PracticePage(
        title = stringResource(R.string.table_title_of, session.tableNumber, saidCount, session.steps.size),
        progress = saidCount.toFloat() / session.steps.size,
        background = when {
            hasJustMissed && !session.isFinished -> BolBuddyColors.SlateRed
            uiState.isListening || session.isFinished && missed.isEmpty() -> BolBuddyColors.SlateGreen
            else -> BolBuddyColors.SlateWall
        },
        onStop = if (session.isFinished || saidCount == 0) onLeave else onFinish,
        // Mithu keeps quiet while the child speaks: the microphone would hear him.
        onRepeat = if (session.isFinished) ({ reader.toggle(spoken) }) else null,
        words = reader.words,
        bottom = {
            if (session.isFinished) {
                Text(
                    text = missed.firstOrNull()?.let { "$result. ${stringResource(R.string.table_remember, it.formattedEquation)}" } ?: result,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("table_result"),
                )
                AnswerButtons(
                    nextText = stringResource(R.string.tables_any_order),
                    onSayAgain = {
                        reader.stop() // the microphone would hear him
                        onSayAgain()
                    },
                    onNext = onAnyOrder,
                )
            } else if (microphone.isAllowed) {
                MicRow(
                    isListening = uiState.isListening,
                    loudness = uiState.micAmplitude,
                    tip = when {
                        uiState.hasMicProblem -> stringResource(R.string.practice_tip_mic_problem)
                        uiState.isListening -> stringResource(R.string.table_tip_listening)
                        uiState.isStarting -> stringResource(R.string.practice_tip_wait)
                        else -> stringResource(R.string.table_tip_start, session.tableNumber)
                    },
                    onTap = if (uiState.isListening) onStopListening else onStartListening,
                )
            }
        },
    ) {
        if (!microphone.isAllowed) {
            MicrophoneNeeded(microphone.ask)
        } else {
            Column(modifier = Modifier.fillMaxWidth().slate(frame = 12.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                session.steps.forEach { step ->
                    SlateRow(
                        step = step,
                        isCurrent = !session.isFinished && step.index == session.currentStepIndex,
                        heard = session.mistakes.lastOrNull { it.stepIndex == step.index }?.heardText?.substringAfterLast('=')?.trim(),
                    )
                }
            }
            if (showDebugTranscript && uiState.liveTranscript.isNotBlank()) {
                Text(
                    text = stringResource(R.string.practice_heard, uiState.liveTranscript),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("table_heard_text"),
                )
            }
        }
    }
}

@Composable
private fun SlateRow(step: TableStep, isCurrent: Boolean, heard: String?) {
    val isPending = step.status == StepStatus.PENDING
    val color = when {
        isCurrent -> BolBuddyColors.NeutralInk
        isPending -> BolBuddyColors.ChalkFaint
        else -> Color.White
    }
    val style = if (isCurrent) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .keptInSight(isCurrent)
            .background(if (isCurrent) BolBuddyColors.StarGold else Color.Transparent, RoundedCornerShape(10.dp))
            .heightIn(min = 42.dp)
            .padding(horizontal = 10.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("table_row_${step.multiplier}"),
    ) {
        Text("${step.tableNumber} × ${step.multiplier}", style = style, color = color, modifier = Modifier.weight(1f))
        Text(
            text = if (isCurrent) "…" else if (isPending) "" else step.expectedProduct.toString(),
            style = style,
            color = color,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(0.8f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            when (step.status) {
                StepStatus.CORRECT -> LineMark(isRight = true)
                StepStatus.WRONG, StepStatus.MISSED -> if (!isCurrent) {
                    val note = if (step.status == StepStatus.MISSED || heard == null) {
                        stringResource(R.string.table_missed)
                    } else {
                        stringResource(R.string.table_heard, heard)
                    }
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.weight(1f, fill = false))
                    LineMark(isRight = false)
                }
                StepStatus.PENDING, StepStatus.SKIPPED_START -> Unit
            }
        }
    }
}
