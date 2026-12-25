package com.bolbuddy.ui.study

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.QuizQuestionStatus
import com.bolbuddy.core.domain.SpelledLetter
import com.bolbuddy.core.domain.Spelling
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.OneLineText
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.practice.AnswerButtons
import com.bolbuddy.ui.practice.MicRow
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.practice.PracticePage
import com.bolbuddy.ui.practice.ResultLine
import com.bolbuddy.ui.practice.ResultPage
import com.bolbuddy.ui.practice.RightOrWrong
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.practice.rememberMicrophoneAccess
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.HandwritingStyle

private val PaperShape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp)
private val KeyShape = RoundedCornerShape(12.dp)
private val PaperHeight = 160.dp
private val PaperSide = 14.dp

/** Copybook lines from the top of the paper: red outside, blue inside. */
private val RedLines = listOf(26.dp, 134.dp)
private val BlueLines = listOf(62.dp, 98.dp)
private val KeySize = 48.dp
private val KeyGap = 6.dp

private const val ENGLISH_LETTERS = "a b c d e f g h i j k l m n o p q r s t u v w x y z"
private const val HINDI_LETTERS =
    "क ख ग घ ङ च छ ज झ ञ ट ठ ड ढ ण त थ द ध न प फ ब भ म य र ल व श ष स ह " +
        "ा ि ी ु ू ृ े ै ो ौ ं ँ ः ् ़ अ आ इ ई उ ऊ ऋ ए ऐ ओ औ"

/** Dictation: Mithu says a word, and the child spells it aloud or taps the letters. */
@Composable
fun DictationScreen(
    uiState: DictationUiState,
    onSayWord: () -> Unit,
    onMicTap: () -> Unit,
    onPauseAudio: () -> Unit,
    onToggleTapping: () -> Unit,
    onTypeLetter: (String) -> Unit,
    onRubOut: () -> Unit,
    onCheck: () -> Unit,
    onSpellAgain: () -> Unit,
    onNextWord: () -> Unit,
    onFinish: () -> Unit,
    onRetryMissed: () -> Unit,
    onPractiseAgain: () -> Unit,
    onLeave: () -> Unit,
    ttsEngine: TtsEngine? = null,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val quiz = uiState.quiz
    quiz?.summary?.let { summary ->
        ResultPage(
            lines = resultLines(summary),
            stars = summary.starsEarned,
            onPractiseMissed = onRetryMissed,
            onSayAll = onPractiseAgain,
            onDone = onLeave,
            ttsEngine = ttsEngine,
        )
        return
    }
    val item = uiState.item
    if (quiz == null || item == null) {
        PracticePage(title = "", progress = 0f, background = BolBuddyColors.PageBackground, onStop = onLeave, onRepeat = null) {
            if (!uiState.isLoading) {
                NoticeCard(stringResource(R.string.practice_empty_title), stringResource(R.string.practice_empty_text)) {
                    PlainButton(stringResource(R.string.page_back), onLeave, Modifier.fillMaxWidth())
                }
            }
        }
        return
    }

    // Letters can be tapped without the microphone, so it is asked for only when the child wants to speak.
    val microphone = rememberMicrophoneAccess(askAtOnce = false, allowedOverride = initialPermissionGrantedOverride, onPause = onPauseAudio)
    var wantsToSpeak by remember { mutableStateOf(false) }
    LaunchedEffect(microphone.isAllowed) {
        if (microphone.isAllowed && wantsToSpeak) onMicTap()
        wantsToSpeak = false
    }

    val check = uiState.check
    val isSpelling = uiState.isStarting || uiState.isListening
    val hasLettersToCheck = uiState.isTapping || uiState.spelled.isNotEmpty() && !isSpelling
    PracticePage(
        title = stringResource(R.string.dictation_word_of, item.index + 1, quiz.items.size),
        progress = (item.index + if (check == null) 0 else 1).toFloat() / quiz.items.size,
        background = when {
            check != null -> if (check.isRight) BolBuddyColors.GreenBg else BolBuddyColors.RedBg
            uiState.isListening -> BolBuddyColors.SoftBlueBg
            else -> BolBuddyColors.PageBackground
        },
        onStop = if (quiz.attemptedCount == 0) onLeave else onFinish,
        onRepeat = if (isSpelling) null else onSayWord,
        words = when {
            uiState.hasNoVoice -> stringResource(R.string.read_aloud_no_voice)
            uiState.isSayingWord -> if (check == null) stringResource(R.string.dictation_listen) else item.spokenCorrection
            else -> null
        },
        bottom = {
            when {
                check != null -> AnswerButtons(
                    nextText = stringResource(if (quiz.activeItem == null) R.string.practice_see_result else R.string.practice_next_word),
                    onSayAgain = onSpellAgain,
                    onNext = onNextWord,
                    againText = stringResource(R.string.dictation_spell_again),
                )
                hasLettersToCheck -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlainButton(stringResource(R.string.dictation_rub_out), onRubOut, Modifier.weight(1f).testTag("rub_out_button"))
                    GoldButton(stringResource(R.string.dictation_check), onCheck, Modifier.weight(1.5f).testTag("check_button"), icon = R.drawable.ic_tick)
                }
                else -> MicRow(
                    isListening = uiState.isListening,
                    loudness = uiState.micAmplitude,
                    tip = stringResource(
                        when {
                            uiState.hasMicProblem -> R.string.practice_tip_mic_problem
                            uiState.isListening -> R.string.practice_tip_listening
                            uiState.isStarting -> R.string.practice_tip_wait
                            uiState.wasNotHeard -> R.string.dictation_not_heard
                            else -> R.string.dictation_tip_say
                        },
                    ),
                    onTap = {
                        if (microphone.isAllowed) {
                            onMicTap()
                        } else {
                            wantsToSpeak = true
                            microphone.ask()
                        }
                    },
                )
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!uiState.isTapping) {
                Image(painterResource(R.drawable.mithu_talk), contentDescription = null, modifier = Modifier.size(width = 92.dp, height = 110.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!uiState.isTapping) {
                    Text(stringResource(R.string.dictation_task), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                }
                PlainButton(
                    text = stringResource(R.string.dictation_hear),
                    onClick = onSayWord,
                    modifier = Modifier.testTag("hear_word_button"),
                    icon = R.drawable.ic_speak,
                )
            }
        }
        val emptyText = stringResource(if (uiState.needsLetters) R.string.dictation_letters_first else R.string.dictation_letters_here)
        Copybook(letters = check?.letters ?: Spelling.letters(uiState.spelled).map { SpelledLetter(it, isRight = true) }, emptyText = emptyText)
        if (check != null) {
            val swapped = check.swapped
            ResultRow(
                isGood = check.isRight,
                verdict = if (check.isRight) stringResource(R.string.practice_right) else stringResource(R.string.dictation_it_is, item.expectedAnswer),
                detail = when {
                    check.isRight -> stringResource(R.string.dictation_every_letter)
                    swapped != null -> stringResource(R.string.dictation_swapped, swapped.written, swapped.expected)
                    else -> stringResource(R.string.dictation_look)
                },
            ) { RightOrWrong(check.isRight, size = 68) }
        } else {
            if (uiState.canSayLetters) {
                TextLink(
                    text = stringResource(
                        when {
                            uiState.isTapping -> R.string.dictation_say_instead
                            uiState.spelled.isNotEmpty() && !isSpelling -> R.string.dictation_fix
                            else -> R.string.dictation_tap_instead
                        },
                    ),
                    onClick = onToggleTapping,
                    modifier = Modifier.testTag("tap_letters_button"),
                )
            }
            if (uiState.isTapping) {
                LetterKeys(if (item.languageTag == PoemTextNormalizer.LANG_HINDI) HINDI_LETTERS else ENGLISH_LETTERS, onTypeLetter)
            }
        }
    }
}

/** The child's letters in a handwriting font on copybook lines, as large as the word allows. */
@Composable
private fun Copybook(letters: List<SpelledLetter>, emptyText: String) {
    val word = buildAnnotatedString {
        letters.forEach { letter ->
            val style = if (letter.isRight) {
                SpanStyle(color = BolBuddyColors.DeepBlue)
            } else {
                SpanStyle(color = BolBuddyColors.RedInk, textDecoration = TextDecoration.Underline)
            }
            withStyle(style) { append(letter.text) }
        }
    }
    val spokenLetters = letters.joinToString(", ") { it.text }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(PaperHeight)
            .raised(PaperShape, BolBuddyColors.CardSurface, BolBuddyColors.CoverEdge, depth = 5.dp)
            .clip(PaperShape)
            .drawBehind {
                fun line(y: Float, color: Color) = drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.6.dp.toPx())
                RedLines.forEach { line(it.toPx(), BolBuddyColors.LabelMargin) }
                BlueLines.forEach { line(it.toPx(), BolBuddyColors.CopybookLine) }
            }
            .testTag("copybook")
            .clearAndSetSemantics {
                contentDescription = spokenLetters.ifEmpty { emptyText }
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        if (letters.isEmpty()) {
            Text(emptyText, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.MutedText)
        } else {
            OneLineText(word, HandwritingStyle, Modifier.padding(horizontal = PaperSide))
        }
    }
}

/** As many letters in a row as fit at a size that small fingers can hit. */
@Composable
private fun LetterKeys(letters: String, onType: (String) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + KeyGap) / (KeySize + KeyGap)).toInt()
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap + 3.dp)) {
            letters.split(' ').chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                    row.forEach { letter ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = KeySize)
                                .raised(KeyShape, BolBuddyColors.CardSurface, BolBuddyColors.ButtonEdge, depth = 3.dp)
                                .clip(KeyShape)
                                .clickable(role = Role.Button) { onType(letter) }
                                .testTag("letter_$letter"),
                        ) {
                            Text(letter, style = MaterialTheme.typography.titleLarge, color = BolBuddyColors.NeutralInk)
                        }
                    }
                    repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun resultLines(summary: StudyQuizSummary): List<ResultLine> = summary.answeredItems.map { item ->
    val isRight = item.status == QuizQuestionStatus.CORRECT
    ResultLine(
        question = item.expectedAnswer,
        detail = if (isRight) stringResource(R.string.dictation_every_letter) else stringResource(R.string.dictation_you_wrote, item.heardText),
        isRight = isRight,
        spoken = SpokenMistakeCue(item.spokenCorrection, item.languageTag),
    )
}
