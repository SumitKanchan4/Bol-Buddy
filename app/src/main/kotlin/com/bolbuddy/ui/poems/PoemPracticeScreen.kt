package com.bolbuddy.ui.poems

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.Image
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.PoemLineStatus
import com.bolbuddy.core.domain.PoemLineStep
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.ReadWhenOpened
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.practice.AnswerButtons
import com.bolbuddy.ui.practice.HindiVoiceNeeded
import com.bolbuddy.ui.practice.LineMark
import com.bolbuddy.ui.practice.MicRow
import com.bolbuddy.ui.practice.MicrophoneNeeded
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.practice.PracticePage
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.practice.keptInSight
import com.bolbuddy.ui.practice.rememberJustMissed
import com.bolbuddy.ui.practice.rememberMicrophoneAccess
import com.bolbuddy.ui.theme.BolBuddyColors

private val LineShape = RoundedCornerShape(16.dp)
private val HiddenBlur = 6.dp
private const val WAITING_ALPHA = 0.6f
private const val DOT = "•"
private val notSpace = Regex("\\S")

/** Older phones cannot blur; there the letters become dots. */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
private val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** A poem said by heart: the lines are hidden, and each one appears as the child says it. */
@Composable
fun PoemPracticeRouteScreen(
    uiState: PoemPracticeUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onToggleLines: () -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiDownload: () -> Unit,
    onFinish: () -> Unit,
    onSayAgain: () -> Unit,
    onLeave: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val session = uiState.session
    val lines = session?.lines.orEmpty()
    val isFinished = session?.isFinished == true
    val microphone = rememberMicrophoneAccess(autoRequestPermission, initialPermissionGrantedOverride, onStopListening)
    val hasJustMissed = rememberJustMissed(session?.redFlashCount ?: 0, hapticsEnabled)

    val rightCount = lines.count { it.status == PoemLineStatus.CORRECT }
    val missed = lines.filter { it.status != PoemLineStatus.CORRECT }
    val title = uiState.poem?.title.orEmpty()
    val language = stringResource(R.string.speech_language)
    val result = when {
        missed.isNotEmpty() -> stringResource(R.string.result_title, rightCount, lines.size)
        uiState.hasPeeked -> pluralStringResource(R.plurals.poem_all_right, lines.size, lines.size)
        else -> pluralStringResource(R.plurals.poem_by_heart, lines.size, lines.size)
    }
    val advice = stringResource(
        when {
            missed.isNotEmpty() -> R.string.poem_read_marked
            uiState.hasPeeked -> R.string.poem_try_hidden
            else -> R.string.poem_never_looked
        },
    )
    val task = stringResource(R.string.poem_task, title)
    val reader = rememberPageReader(ttsEngine)
    fun List<PoemLineStep>.spoken() = map { SpokenMistakeCue(it.expectedText, session?.languageTag ?: language) }
    val spoken = when {
        isFinished -> listOf(SpokenMistakeCue("$result $advice", language)) + missed.spoken()
        uiState.areLinesShown -> lines.spoken()
        else -> listOf(SpokenMistakeCue(task, language))
    }
    ReadWhenOpened(reader, spoken, isReady = isFinished)

    PracticePage(
        title = stringResource(R.string.poem_by_heart_title),
        progress = if (lines.isEmpty()) 0f else lines.count { it.status != PoemLineStatus.PENDING }.toFloat() / lines.size,
        background = when {
            isFinished -> if (missed.isEmpty()) BolBuddyColors.GreenBg else BolBuddyColors.AmberBg
            hasJustMissed -> BolBuddyColors.RedBg
            uiState.isListening -> BolBuddyColors.SoftBlueBg
            else -> BolBuddyColors.PageBackground
        },
        onStop = if (isFinished || !uiState.hasStarted) onLeave else onFinish,
        // Mithu keeps quiet while the child speaks: the microphone would hear him.
        onRepeat = if (session == null || uiState.isListening || uiState.isStarting) null else ({ reader.toggle(spoken) }),
        words = reader.words,
        bottom = {
            if (isFinished) {
                AnswerButtons(
                    nextText = stringResource(R.string.practice_finish),
                    onSayAgain = {
                        reader.stop()
                        onSayAgain()
                    },
                    onNext = onLeave,
                )
            } else if (session != null && microphone.isAllowed && !uiState.requiresHindiDownload) {
                MicRow(
                    isListening = uiState.isListening,
                    loudness = uiState.micAmplitude,
                    tip = stringResource(
                        when {
                            uiState.hasMicProblem -> R.string.practice_tip_mic_problem
                            uiState.isListening -> R.string.practice_tip_listening
                            uiState.isStarting -> R.string.practice_tip_wait
                            else -> R.string.poem_tip_start
                        },
                    ),
                    onTap = {
                        reader.stop()
                        if (uiState.isListening) onStopListening() else onStartListening()
                    },
                )
            }
        },
    ) {
        when {
            uiState.isMissing -> NoticeCard(stringResource(R.string.poem_missing_title), stringResource(R.string.poem_missing_text)) {
                GoldButton(stringResource(R.string.page_back), onLeave, Modifier.fillMaxWidth())
            }
            session == null -> Unit
            uiState.requiresHindiDownload -> HindiVoiceNeeded(
                status = uiState.hindiPackStatus,
                hasFailed = uiState.hindiPackError != null,
                onDownload = onDownloadHindiPack,
                onCancel = onCancelHindiDownload,
            )
            !microphone.isAllowed -> MicrophoneNeeded(microphone.ask)
            else -> {
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    lines.forEach { line ->
                        PoemLine(
                            line = line,
                            isCurrent = !isFinished && line.index == session.currentLineIndex,
                            isHidden = !isFinished && !uiState.areLinesShown && line.status == PoemLineStatus.PENDING,
                            isFinished = isFinished,
                        )
                    }
                }
                if (isFinished) {
                    PoemResult(result, advice, isAllRight = missed.isEmpty())
                } else {
                    TextLink(
                        text = stringResource(if (uiState.areLinesShown) R.string.poem_hide_lines else R.string.poem_show_lines),
                        onClick = onToggleLines,
                        modifier = Modifier.testTag("show_lines_button"),
                        icon = R.drawable.ic_eye,
                    )
                }
                if (showDebugTranscript && uiState.liveTranscript.isNotBlank()) {
                    Text(stringResource(R.string.practice_heard, uiState.liveTranscript), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun PoemLine(line: PoemLineStep, isCurrent: Boolean, isHidden: Boolean, isFinished: Boolean) {
    val isSaid = isFinished || line.status != PoemLineStatus.PENDING
    val hiddenText = stringResource(R.string.poem_hidden_line, line.index + 1)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .keptInSight(isCurrent)
            .background(
                when {
                    isCurrent -> BolBuddyColors.CurrentLine
                    isSaid -> BolBuddyColors.CardSurface
                    else -> BolBuddyColors.CardSurface.copy(alpha = WAITING_ALPHA)
                },
                LineShape,
            )
            .heightIn(min = 74.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("poem_line_${line.index}")
            .then(if (isHidden) Modifier.clearAndSetSemantics { contentDescription = hiddenText } else Modifier.semantics(mergeDescendants = true) {}),
    ) {
        Text(
            text = if (isHidden && !canBlur) line.expectedText.replace(notSpace, DOT) else line.expectedText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).then(if (isHidden && canBlur) Modifier.blur(HiddenBlur) else Modifier),
        )
        if (isSaid) LineMark(isRight = line.status == PoemLineStatus.CORRECT)
    }
}

@Composable
private fun PoemResult(result: String, advice: String, isAllRight: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().keptInSight(true).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("poem_result"),
    ) {
        Image(
            painter = painterResource(if (isAllRight) R.drawable.mithu_joy else R.drawable.mithu_sit),
            contentDescription = null,
            modifier = Modifier.size(width = 80.dp, height = 96.dp),
        )
        Column {
            Text(result, style = MaterialTheme.typography.headlineSmall)
            Text(advice, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
