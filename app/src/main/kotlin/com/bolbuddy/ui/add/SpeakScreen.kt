package com.bolbuddy.ui.add

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.Languages
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.languageName
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.plan.LessonKinds
import com.bolbuddy.ui.plan.kindTitle
import com.bolbuddy.ui.practice.HindiVoiceNeeded
import com.bolbuddy.ui.practice.MicButton
import com.bolbuddy.ui.practice.MicRow
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.practice.rememberMicrophoneAccess
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.voice.VoicePackState

/** The photo is what is read, so it gets more room than the text. */
private const val PHOTO_SHARE = 1.2f

/** The names of the kinds are longer than those of the languages. */
private const val KIND_SHARE = 1.4f

/** How to say each kind, so that Mithu understands it. */
@StringRes
private fun howToSay(kind: String?): Int = when (kind) {
    null -> R.string.speak_how_any
    PlanTarget.POEM -> R.string.speak_how_poem
    else -> when (StudyQuestionType.fromStorage(kind)) {
        StudyQuestionType.QA -> R.string.speak_how_any
        StudyQuestionType.FILL_BLANK -> R.string.speak_how_blanks
        StudyQuestionType.WORD_MEANING -> R.string.speak_how_meanings
        StudyQuestionType.DICTATION -> R.string.speak_how_dictation
    }
}

/** A grown-up or the child says the lesson, and Mithu writes it down. With a [photo] of a notebook they read it aloud from there. */
@Composable
fun SpeakScreen(
    uiState: SpeakUiState,
    voicePacks: VoicePackState,
    onChooseKind: (String?) -> Unit,
    onChooseLanguage: (String) -> Unit,
    onMicTap: () -> Unit,
    onStopListening: () -> Unit,
    onNextTurn: () -> Unit,
    onSayTurnAgain: () -> Unit,
    onStartAgain: () -> Unit,
    onDone: () -> Unit,
    onDownloadHindi: () -> Unit,
    onCancelHindi: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
    initialPermissionGrantedOverride: Boolean? = null,
    photo: (@Composable (Modifier) -> Unit)? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    val microphone = rememberMicrophoneAccess(askAtOnce = false, allowedOverride = initialPermissionGrantedOverride, onPause = onStopListening)
    var wantsToSpeak by remember { mutableStateOf(false) }
    var isLeaving by remember { mutableStateOf(false) }
    LaunchedEffect(microphone.isAllowed) {
        if (microphone.isAllowed && wantsToSpeak) onMicTap()
        wantsToSpeak = false
    }
    val leave = { if (uiState.hasAnything) isLeaving = true else onBack() }
    BackHandler(onBack = leave)
    val how = if (uiState.isInTurns) {
        stringResource(if (uiState.isAnswerTurn) R.string.speak_turn_answer else R.string.speak_turn_question, uiState.turns.size / 2 + 1)
    } else {
        stringResource(howToSay(uiState.kind))
    }
    val help = if (photo != null) stringResource(R.string.speak_photo_help) else null
    val canListen = uiState.languageTag != PoemTextNormalizer.LANG_HINDI || voicePacks.isHindiReady
    Column(Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = stringResource(if (photo != null) R.string.speak_photo_title else R.string.speak_title),
            subtitle = if (photo != null) how else null,
            pageText = listOfNotNull(how, help).joinToString(" "),
            reader = reader,
            onBack = leave,
            color = BolBuddyColors.NeutralInk,
        )
        photo?.invoke(Modifier.weight(PHOTO_SHARE).fillMaxWidth().padding(horizontal = 8.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            // Beside a photo there is little room, so the words come first once there are some.
            val isBusy = photo != null && canListen && (uiState.hasAnything || uiState.isListening)
            if (!isBusy) Choices(uiState, onChooseKind, onChooseLanguage)
            if (!canListen) {
                HindiVoiceNeeded(voicePacks.hindiStatus, voicePacks.hindiError != null, onDownloadHindi, onCancelHindi)
                return@Column
            }
            if (photo == null) MithuSays(how)
            Heard(uiState, whenEmpty = help ?: stringResource(R.string.speak_nothing_yet), isLow = photo != null)
            if (uiState.hasAnything) {
                if (uiState.isInTurns) {
                    TextLink(stringResource(R.string.speak_turn_again), onSayTurnAgain, Modifier.testTag("speak_turn_again"), icon = R.drawable.ic_again)
                } else {
                    TextLink(stringResource(R.string.speak_again), onStartAgain, Modifier.testTag("speak_again"), icon = R.drawable.ic_again)
                }
            }
            if (isBusy) Choices(uiState, onChooseKind, onChooseLanguage)
        }
        if (canListen) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                val onTap = {
                    reader.stop()
                    if (microphone.isAllowed) {
                        onMicTap()
                    } else {
                        wantsToSpeak = true
                        microphone.ask()
                    }
                }
                val tip = stringResource(
                    when {
                        uiState.hasMicProblem -> R.string.practice_tip_mic_problem
                        uiState.isListening -> R.string.speak_tip_listening
                        uiState.isStarting -> R.string.practice_tip_wait
                        else -> R.string.speak_tip_start
                    },
                )
                if (photo == null) {
                    MicRow(uiState.isListening, uiState.loudness, tip, onTap)
                    NextOrDone(uiState, onNextTurn, onDone)
                } else {
                    // Beside each other, so that more of the photo can be seen.
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        MicButton(uiState.isListening, uiState.loudness, onTap)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Text(
                                text = tip,
                                style = MaterialTheme.typography.bodyLarge,
                                color = BolBuddyColors.NeutralInk,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("mic_tip"),
                            )
                            NextOrDone(uiState, onNextTurn, onDone)
                        }
                    }
                }
            }
        }
    }
    if (isLeaving) {
        ConfirmDelete(
            title = stringResource(R.string.lesson_leave_title),
            consequence = stringResource(R.string.speak_leave_text),
            onDismiss = { isLeaving = false },
            yes = stringResource(R.string.lesson_leave_yes),
            onDelete = onBack,
        )
    }
}

/** What is said, and in which language. */
@Composable
private fun Choices(uiState: SpeakUiState, onChooseKind: (String?) -> Unit, onChooseLanguage: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dropdown(
            label = stringResource(R.string.speak_what),
            chosen = uiState.kind,
            options = listOf(null) + LessonKinds,
            name = { kind -> kind?.let { kindTitle(it) } ?: stringResource(R.string.speak_any) },
            onChoose = onChooseKind,
            modifier = Modifier.weight(KIND_SHARE).testTag("speak_kind"),
        )
        Dropdown(
            label = stringResource(R.string.speak_language),
            chosen = uiState.languageTag,
            options = Languages,
            name = { languageName(it) },
            onChoose = onChooseLanguage,
            modifier = Modifier.weight(1f).testTag("speak_language"),
        )
    }
}

/** What Mithu wrote so far. Of questions only the one being read, with its answer. */
@Composable
private fun Heard(uiState: SpeakUiState, whenEmpty: String, isLow: Boolean) {
    val now = uiState.everythingSaid
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().background(BolBuddyColors.CardSurface, CardShape).heightIn(min = if (isLow) 56.dp else 120.dp).padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }.testTag("speak_heard"),
    ) {
        if (uiState.isAnswerTurn) Text(uiState.turns.last(), style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk)
        Text(
            text = now.joinToString(if (uiState.isInTurns) " " else "\n").ifEmpty { whenEmpty },
            style = MaterialTheme.typography.bodyLarge,
            color = if (now.isEmpty()) BolBuddyColors.MutedText else BolBuddyColors.NeutralInk,
        )
    }
}

/** The one button: on to the answer or the next question, and the end when nothing new was said. */
@Composable
private fun NextOrDone(uiState: SpeakUiState, onNextTurn: () -> Unit, onDone: () -> Unit) {
    val hasNext = uiState.isInTurns && uiState.everythingSaid.isNotEmpty()
    if (hasNext) {
        GoldButton(
            text = stringResource(if (uiState.isAnswerTurn) R.string.speak_next_question else R.string.speak_next_answer),
            onClick = onNextTurn,
            modifier = Modifier.fillMaxWidth().testTag("speak_next"),
        )
    }
    if (uiState.hasAnything && (!hasNext || uiState.isAnswerTurn)) {
        if (hasNext) {
            TextLink(stringResource(R.string.speak_done), onDone, Modifier.testTag("speak_done"), icon = R.drawable.ic_tick)
        } else {
            GoldButton(stringResource(R.string.speak_done), onDone, Modifier.fillMaxWidth().testTag("speak_done"))
        }
    }
}
