package com.bolbuddy.ui.study

import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bolbuddy.R
import com.bolbuddy.core.domain.ACCURACY_GREEN_THRESHOLD
import com.bolbuddy.core.domain.MistakeSpeechFormatter
import com.bolbuddy.core.domain.QuizQuestionStatus
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StudyAnswerWordState
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.slate
import com.bolbuddy.ui.practice.AnswerButtons
import com.bolbuddy.ui.practice.HindiVoiceNeeded
import com.bolbuddy.ui.practice.MicRow
import com.bolbuddy.ui.practice.MicrophoneNeeded
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.practice.PracticePage
import com.bolbuddy.ui.practice.ResultLine
import com.bolbuddy.ui.practice.ResultPage
import com.bolbuddy.ui.practice.RightOrWrong
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.practice.keptInSight
import com.bolbuddy.ui.practice.rememberMicrophoneAccess
import com.bolbuddy.ui.theme.BolBuddyColors

private const val HALF_RIGHT = 50
private const val ALL_WORDS = 100
/** The empty gap of a blank, drawn underlined, on practice and on Learn. */
internal const val GAP = "\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0"
private val PaperShape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 4.dp)
private val PaperMargin = 33.dp
private val AnswerLine = 40.sp
private val GapLine = 44.sp

/** Questions and answers, blanks, word meanings and tables in any order: Mithu asks, the child answers aloud. */
@Composable
fun StudyQuizRouteScreen(
    uiState: StudyQuizUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartOrResume: () -> Unit,
    onPauseAudio: () -> Unit,
    onRepeatPrompt: () -> Unit,
    onMicTap: () -> Unit,
    onSkipQuestion: () -> Unit,
    onSayAgain: () -> Unit,
    onNextQuestion: () -> Unit,
    onToggleAnswerHint: () -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiDownload: () -> Unit,
    onFinish: () -> Unit,
    onRetryMissedOnly: () -> Unit,
    onPracticeAgain: () -> Unit,
    onLeave: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val quiz = uiState.quiz
    val summary = quiz?.summary
    if (summary != null) {
        ResultPage(
            lines = resultLines(summary),
            stars = summary.starsEarned,
            onPractiseMissed = onRetryMissedOnly,
            onSayAll = onPracticeAgain,
            onDone = onLeave,
            ttsEngine = ttsEngine,
        )
        return
    }
    if (quiz == null) {
        PracticePage(title = "", progress = 0f, background = BolBuddyColors.PageBackground, onStop = onLeave, onRepeat = null) {
            if (uiState.isEmpty) {
                NoticeCard(stringResource(R.string.practice_empty_title), stringResource(R.string.practice_empty_text)) {
                    PlainButton(stringResource(R.string.page_back), onLeave, Modifier.fillMaxWidth())
                }
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
        }
        return
    }

    val microphone = rememberMicrophoneAccess(autoRequestPermission, initialPermissionGrantedOverride, onPauseAudio)
    val canListen = microphone.isAllowed && !uiState.requiresHindiDownload
    LaunchedEffect(canListen) { if (canListen && uiState.turnPhase == OralQuizTurnPhase.IDLE) onStartOrResume() }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(uiState.hasResult) {
        if (hapticsEnabled && uiState.hasResult) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val item = uiState.displayedItem ?: quiz.activeItem ?: return
    val done = item.index + if (uiState.hasResult) 1 else 0
    PracticePage(
        title = stringResource(titleOf(item), item.index + 1, quiz.items.size),
        progress = done.toFloat() / quiz.items.size,
        background = pageColor(uiState, item),
        onStop = if (quiz.attemptedCount > 0) onFinish else onLeave,
        onRepeat = onRepeatPrompt.takeIf { canListen },
        contentAlignment = if (item.type == StudyQuestionType.QA) Alignment.Top else Alignment.CenterVertically,
        words = item.spokenPrompt.takeIf { uiState.turnPhase == OralQuizTurnPhase.SPEAKING_PROMPT },
        bottom = {
            if (uiState.hasResult) {
                AnswerButtons(
                    nextText = stringResource(
                        when {
                            item.index == quiz.items.lastIndex -> R.string.practice_see_result
                            item.type == StudyQuestionType.WORD_MEANING -> R.string.practice_next_word
                            else -> R.string.practice_next
                        },
                    ),
                    onSayAgain = onSayAgain,
                    onNext = onNextQuestion,
                )
            } else if (canListen) {
                MicRow(uiState.isListening, uiState.micAmplitude, stringResource(tipFor(uiState, item)), onMicTap)
            }
        },
    ) {
        when {
            !microphone.isAllowed -> MicrophoneNeeded(microphone.ask)
            uiState.requiresHindiDownload -> HindiVoiceNeeded(
                status = uiState.voicePackState.hindiStatus,
                hasFailed = uiState.voicePackState.hindiError != null,
                onDownload = onDownloadHindiPack,
                onCancel = onCancelHindiDownload,
            )
            else -> {
                if (item.type == StudyQuestionType.QA) LongAnswer(uiState, item) else GapSentence(uiState, item)
                if (!uiState.hasResult) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        if (item.tableStep == null) {
                            TextLink(
                                text = stringResource(if (uiState.showAnswerHint) R.string.practice_hide_answer else R.string.practice_show_answer),
                                onClick = onToggleAnswerHint,
                                modifier = Modifier.testTag("show_answer_button"),
                                icon = R.drawable.ic_eye,
                            )
                        } else {
                            Spacer(Modifier)
                        }
                        TextLink(stringResource(R.string.practice_skip), onSkipQuestion, Modifier.testTag("skip_button"))
                    }
                    if (showDebugTranscript && uiState.liveTranscript.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.practice_heard, uiState.liveTranscript),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("study_heard_text"),
                        )
                    }
                }
            }
        }
    }
}

@StringRes
private fun titleOf(item: StudyQuizItem): Int = when (item.type) {
    StudyQuestionType.QA, StudyQuestionType.DICTATION -> R.string.practice_question_of
    StudyQuestionType.FILL_BLANK -> if (item.tableStep == null) R.string.practice_blank_of else R.string.practice_any_order_of
    StudyQuestionType.WORD_MEANING -> R.string.practice_meaning_of
}

@StringRes
private fun tipFor(uiState: StudyQuizUiState, item: StudyQuizItem): Int = when {
    uiState.hasMicProblem -> R.string.practice_tip_mic_problem
    uiState.turnPhase == OralQuizTurnPhase.SPEAKING_PROMPT -> R.string.practice_tip_listen
    uiState.hint == QuizHint.NOT_HEARD ->
        if (uiState.isListening) R.string.practice_tip_louder else R.string.practice_tip_not_heard
    uiState.hint == QuizHint.KEEP_GOING -> R.string.practice_tip_keep_going
    uiState.isListening -> R.string.practice_tip_listening
    uiState.turnPhase == OralQuizTurnPhase.LISTENING -> R.string.practice_tip_wait
    item.tableStep != null -> R.string.practice_tip_number
    item.type == StudyQuestionType.QA -> R.string.practice_tip_answer
    item.type == StudyQuestionType.FILL_BLANK -> R.string.practice_tip_word
    else -> R.string.practice_tip_meaning
}

/** The whole page tells how it went: green for right, yellow for a long answer that is nearly there, red for wrong. */
private fun pageColor(uiState: StudyQuizUiState, item: StudyQuizItem): Color = when {
    uiState.turnPhase == OralQuizTurnPhase.CORRECT_FEEDBACK ->
        if (item.tableStep == null) BolBuddyColors.GreenBg else BolBuddyColors.SlateGreen
    uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK -> when {
        item.tableStep != null -> BolBuddyColors.SlateRed
        item.type == StudyQuestionType.QA -> BolBuddyColors.AmberBg
        else -> BolBuddyColors.RedBg
    }
    item.tableStep != null -> BolBuddyColors.SlateWall
    uiState.isListening -> BolBuddyColors.SoftBlueBg
    else -> BolBuddyColors.PageBackground
}

/** Ruled paper with a red margin; every line of text sits on its own rule. */
@Composable
private fun Modifier.ruledPaper(line: TextUnit): Modifier {
    val step = with(LocalDensity.current) { line.toPx() }
    return raised(PaperShape, BolBuddyColors.CardSurface, BolBuddyColors.CoverEdge, depth = 5.dp)
        .clip(PaperShape)
        .drawBehind {
            val width = 2.dp.toPx()
            var y = PaperPadding.toPx() + step
            while (y < size.height) {
                drawLine(BolBuddyColors.LabelRule, Offset(0f, y), Offset(size.width, y), width)
                y += step
            }
            drawLine(BolBuddyColors.LabelMargin, Offset(PaperMargin.toPx(), 0f), Offset(PaperMargin.toPx(), size.height), width)
        }
        .padding(start = PaperMargin + 12.dp, end = 14.dp, top = PaperPadding, bottom = PaperPadding)
}

private val PaperPadding = 10.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LongAnswer(uiState: StudyQuizUiState, item: StudyQuizItem) {
    Text(
        text = item.promptText,
        style = MaterialTheme.typography.headlineMedium,
        color = BolBuddyColors.NeutralInk,
        modifier = Modifier.semantics { heading() }.testTag("study_prompt_text"),
    )
    val spoken = if (uiState.hasResult || uiState.showAnswerHint) item.expectedAnswer else stringResource(R.string.practice_hidden_answer)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("study_answer")
            .clearAndSetSemantics { contentDescription = spoken }
            .ruledPaper(AnswerLine),
    ) {
        uiState.displayedWordStates.forEach { AnswerWord(it, uiState.hasResult, uiState.showAnswerHint) }
    }
    if (uiState.hasResult) MatchResult(item)
}

/** A word of the answer: hidden under a bar until it is said, underlined in red when it was left out. */
@Composable
private fun AnswerWord(word: StudyAnswerWordState, hasResult: Boolean, isPeeking: Boolean) {
    val isShown = word.matched || hasResult || isPeeking
    val wasMissed = hasResult && !word.matched
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier.height(with(LocalDensity.current) { AnswerLine.toDp() }),
    ) {
        if (!isShown) Box(Modifier.matchParentSize().padding(vertical = 11.dp).background(BolBuddyColors.SoftBlueBg, RoundedCornerShape(4.dp)))
        Text(
            text = word.displayWord,
            style = MaterialTheme.typography.bodyLarge,
            fontSize = 20.sp,
            fontWeight = if (wasMissed) FontWeight.Bold else FontWeight.Normal,
            textDecoration = if (wasMissed) TextDecoration.Underline else null,
            color = when {
                !isShown -> Color.Transparent
                wasMissed -> BolBuddyColors.RedInk
                word.matched || hasResult -> BolBuddyColors.NeutralInk
                else -> BolBuddyColors.MutedText
            },
        )
    }
}

@Composable
private fun MatchResult(item: StudyQuizItem) {
    val percent = item.lastAccuracyPercent
    val isGood = percent >= ACCURACY_GREEN_THRESHOLD
    val missed = item.missedPhrases
    ResultRow(
        isGood = isGood,
        verdict = stringResource(
            when {
                percent == ALL_WORDS -> R.string.practice_every_word
                isGood -> R.string.practice_close
                item.status == QuizQuestionStatus.SKIPPED -> R.string.practice_here_is
                percent >= HALF_RIGHT -> R.string.practice_half
                else -> R.string.practice_learn_it
            },
        ),
        detail = if (missed.isEmpty() || item.status == QuizQuestionStatus.SKIPPED) "" else stringResource(R.string.practice_left_out, spokenList(missed)),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                drawCircle(BolBuddyColors.CardSurface)
                drawCircle(BolBuddyColors.CoverEdge, style = Stroke(11.dp.toPx()))
                drawArc(
                    color = if (isGood) BolBuddyColors.GreenInk else BolBuddyColors.GoldEdge,
                    startAngle = -90f,
                    sweepAngle = 360f * percent / ALL_WORDS,
                    useCenter = false,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                    style = Stroke(11.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.home_last_score, percent),
                    style = MaterialTheme.typography.headlineSmall,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.testTag("match_percent"),
                )
                Text(stringResource(R.string.practice_match), style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.NeutralInk)
            }
        }
    }
}

/** A table sum in chalk on the slate, or a sentence with a gap on paper. The right answer is written in afterwards. */
@Composable
private fun GapSentence(uiState: StudyQuizUiState, item: StudyQuizItem) {
    val (before, after) = item.textAroundGap
    val isShown = uiState.hasResult || uiState.showAnswerHint
    val spoken = if (isShown) item.spokenCorrection else item.spokenPrompt
    if (item.tableStep != null) Text(
        text = buildAnnotatedString {
            append(before)
            withStyle(SpanStyle(color = BolBuddyColors.StarGold)) { append(if (isShown) item.expectedAnswer else "?") }
        },
        style = MaterialTheme.typography.displayLarge,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .slate(frame = 14.dp)
            .padding(horizontal = 14.dp, vertical = 44.dp)
            .semantics {
                heading()
                contentDescription = spoken
            }
            .testTag("study_prompt_text"),
    ) else Text(
        text = buildAnnotatedString {
            append(before)
            if (isShown) {
                withStyle(SpanStyle(color = BolBuddyColors.GreenInk)) { append(item.expectedAnswer) }
            } else {
                withStyle(SpanStyle(color = BolBuddyColors.GoldEdge, textDecoration = TextDecoration.Underline)) { append(GAP) }
            }
            append(after)
        },
        style = MaterialTheme.typography.headlineMedium,
        lineHeight = GapLine,
        color = BolBuddyColors.NeutralInk,
        modifier = Modifier
            .fillMaxWidth()
            .ruledPaper(GapLine)
            .heightIn(min = 88.dp)
            .semantics {
                heading()
                contentDescription = spoken
            }
            .testTag("study_prompt_text"),
    )
    if (uiState.hasResult) {
        val isRight = item.status == QuizQuestionStatus.CORRECT
        ResultRow(
            isGood = isRight,
            verdict = stringResource(
                when {
                    isRight -> R.string.practice_right
                    item.status == QuizQuestionStatus.SKIPPED -> R.string.practice_here_is
                    else -> R.string.practice_wrong
                },
            ),
            detail = if (isRight || item.heardText.isBlank()) "" else stringResource(R.string.practice_heard, item.heardText),
        ) {
            val ring = if (item.tableStep == null) Modifier else Modifier.background(Color.White, CircleShape).padding(3.dp)
            RightOrWrong(isRight, size = 68, modifier = ring)
        }
    }
}

/** How an answer went, in a mark, words and Mithu's mood. */
@Composable
internal fun ResultRow(isGood: Boolean, verdict: String, detail: String, mark: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().keptInSight(true).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("answer_result"),
    ) {
        mark()
        Column(modifier = Modifier.weight(1f)) {
            Text(verdict, style = MaterialTheme.typography.titleLarge)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyLarge)
        }
        Image(
            painter = painterResource(if (isGood) R.drawable.mithu_joy else R.drawable.mithu_sit),
            contentDescription = null,
            modifier = Modifier.size(width = 66.dp, height = 79.dp),
        )
    }
}

@Composable
private fun spokenList(phrases: List<String>): String =
    ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(phrases.map { "“$it”" })

@Composable
private fun resultLines(summary: StudyQuizSummary): List<ResultLine> = summary.answeredItems.map { item ->
    val isRight = item.status == QuizQuestionStatus.CORRECT
    val missed = item.missedPhrases
    ResultLine(
        question = item.promptText,
        detail = when {
            item.status == QuizQuestionStatus.SKIPPED -> stringResource(R.string.result_answer, item.expectedAnswer)
            item.type != StudyQuestionType.QA ->
                if (isRight) item.expectedAnswer else stringResource(R.string.result_answer, item.expectedAnswer)
            missed.isEmpty() -> stringResource(R.string.result_every_word)
            else -> stringResource(R.string.result_missed, missed.joinToString(", "))
        },
        isRight = isRight,
        percent = item.lastAccuracyPercent.takeIf { item.type == StudyQuestionType.QA },
        spoken = if (item.type == StudyQuestionType.QA) {
            MistakeSpeechFormatter.formatAnswer(item.promptText, item.expectedAnswer, item.languageTag)
        } else {
            SpokenMistakeCue(item.spokenCorrection, item.languageTag)
        },
    )
}
