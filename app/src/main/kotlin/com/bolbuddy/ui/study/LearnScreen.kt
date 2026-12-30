package com.bolbuddy.ui.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bolbuddy.R
import com.bolbuddy.core.domain.LearnBeat
import com.bolbuddy.core.domain.LearnCard
import com.bolbuddy.core.domain.LearnLine
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.MithuBubble
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.practice.KeepScreenOn
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.practice.PracticePage
import com.bolbuddy.ui.practice.keptInSight
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** How long the child has to think before Mithu shows the answer. */
internal const val THINK_MILLIS = 3_000L

/** A breath between two things Mithu says, so that one does not run into the next. */
internal const val BREATH_MILLIS = 700L

/** The dots that fill while the child thinks, one by one. */
private const val THINK_DOTS = 3

private val LineShape = RoundedCornerShape(16.dp)

private fun LearnCard.cues() = beats.filterIsInstance<LearnBeat.Say>().map { SpokenMistakeCue(it.words, languageTag) }

/**
 * "Learn it with Mithu": he teaches one card at a time and lights up the line he is saying. A question, a gap or a meaning
 * he asks first, then he gives the child time to think, shows the answer and says it again (ADR-042). Nothing is checked.
 * After each card he waits, so that the child can say it too.
 */
@Composable
fun LearnScreen(
    /** `null` while they are read. */
    cards: List<LearnCard>?,
    onPractise: () -> Unit,
    onLeave: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val card = cards?.getOrNull(index)
    if (card == null) {
        PracticePage(title = "", progress = 0f, background = BolBuddyColors.PageBackground, onStop = onLeave, onRepeat = null) {
            if (cards == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else {
                NoticeCard(stringResource(R.string.practice_empty_title), stringResource(R.string.practice_empty_text)) {
                    PlainButton(stringResource(R.string.page_back), onLeave, Modifier.fillMaxWidth())
                }
            }
        }
        return
    }

    KeepScreenOn()
    val reader = rememberPageReader(ttsEngine)
    // Which of the card's beats Mithu is at; past the last one he waits for the child.
    var beat by remember(index) { mutableIntStateOf(0) }
    var isPlaying by remember(index) { mutableStateOf(true) }
    var starts by remember(index) { mutableIntStateOf(0) }
    var dots by remember(index) { mutableIntStateOf(0) }
    val step = card.beats.getOrNull(beat)
    val isShown = card.isShownAt(beat)
    val isDone = step == null

    fun playFrom(start: Int) {
        beat = start
        starts++
        isPlaying = true
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { isPlaying = false }
    LaunchedEffect(index, starts, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (beat < card.beats.size) {
            when (val now = card.beats[beat]) {
                LearnBeat.Think -> for (dot in 1..THINK_DOTS) {
                    dots = dot
                    delay(THINK_MILLIS / THINK_DOTS)
                }
                is LearnBeat.Say -> {
                    reader.say(SpokenMistakeCue(now.words, card.languageTag))
                    if (card.beats.getOrNull(beat + 1) is LearnBeat.Say) delay(BREATH_MILLIS)
                }
            }
            beat++
        }
        isPlaying = false
    }
    LaunchedEffect(index) {
        // The rest of the card is made while he asks, and the next card during the last beat, so that nothing waits for the voice.
        snapshotFlow { reader.place }.first { it != null }
        reader.prepare(card.cues().drop(1))
        val next = cards.getOrNull(index + 1) ?: return@LaunchedEffect
        snapshotFlow { beat }.first { it >= card.beats.lastIndex }
        reader.prepare(next.cues())
    }

    PracticePage(
        title = stringResource(R.string.learn_card_of, index + 1, cards.size),
        progress = (index + 1f) / cards.size,
        background = BolBuddyColors.PageBackground,
        onStop = onLeave,
        onRepeat = null,
        words = reader.words.takeIf { reader.place == null }, // why he cannot speak
        contentAlignment = if (card.lines.size == 1) Alignment.CenterVertically else Alignment.Top,
        bottom = {
            val face = when {
                isDone || !isPlaying -> R.drawable.mithu_sit
                step == LearnBeat.Think -> R.drawable.mithu_think
                beat == card.thinkAt + 1 && card.thinkAt >= 0 -> R.drawable.mithu_joy // the answer
                else -> R.drawable.mithu_talk
            }
            MithuBubble(face) {
                val isSaying = isPlaying && step is LearnBeat.Say
                Text(
                    text = when {
                        isDone -> stringResource(R.string.learn_your_turn)
                        !isPlaying -> stringResource(R.string.learn_waiting)
                        step is LearnBeat.Say -> step.words
                        else -> stringResource(R.string.learn_think)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = BolBuddyColors.NeutralInk,
                    // His words are heard already; only what he does not say is read out.
                    modifier = Modifier.semantics { if (!isSaying) liveRegion = LiveRegionMode.Polite }.testTag("learn_tip"),
                )
                if (isPlaying && step == LearnBeat.Think) ThinkingDots(dots)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlainButton(
                    text = stringResource(
                        when {
                            isDone -> R.string.learn_again
                            isPlaying -> R.string.learn_pause
                            else -> R.string.learn_go_on
                        },
                    ),
                    onClick = {
                        when {
                            isDone -> playFrom(0)
                            else -> isPlaying = !isPlaying
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("learn_read_button"),
                    icon = when {
                        isDone -> R.drawable.ic_again
                        isPlaying -> R.drawable.ic_pause
                        else -> R.drawable.ic_speak
                    },
                )
                if (!isShown) {
                    GoldButton(
                        text = stringResource(R.string.learn_show_me),
                        onClick = { playFrom(card.thinkAt + 1) },
                        modifier = Modifier.weight(1f).testTag("learn_show_button"),
                    )
                } else {
                    val isLast = index == cards.lastIndex
                    GoldButton(
                        text = stringResource(if (isLast) R.string.learn_practise else R.string.learn_next),
                        onClick = { if (isLast) onPractise() else index++ },
                        modifier = Modifier.weight(1f).testTag("learn_next_button"),
                    )
                }
            }
        },
    ) {
        card.title?.let { Text(it, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() }) }
        val current = (step as? LearnBeat.Say)?.line
        card.lines.forEachIndexed { number, line ->
            // The answer of a question waits in one empty box until the child has thought of it.
            if (!isShown && card.kind == StudyQuestionType.QA && number > 0) {
                if (number == 1) ThinkOfIt()
                return@forEachIndexed
            }
            LineToHear(
                line = line,
                isBig = card.lines.size == 1 || (card.kind == StudyQuestionType.QA && number == 0),
                isCurrent = number == current,
                isShown = isShown,
                onHear = { playFrom(card.beatFor(number, isShown)) },
                modifier = Modifier.testTag("learn_line_$number"),
            )
        }
    }
}

/** A tap on a line reads on from there. A hidden answer is a gap; a shown one is marked in gold. */
@Composable
private fun LineToHear(line: LearnLine, isBig: Boolean, isCurrent: Boolean, isShown: Boolean, onHear: () -> Unit, modifier: Modifier) {
    val gap = line.answerAt
    val blank = stringResource(R.string.learn_blank)
    Text(
        text = buildAnnotatedString {
            if (gap == null) {
                append(line.text)
            } else {
                append(line.text.substring(0, gap.first))
                if (isShown) {
                    withStyle(SpanStyle(background = BolBuddyColors.StarGold, fontWeight = FontWeight.Bold)) { append(line.text.substring(gap)) }
                } else {
                    withStyle(SpanStyle(color = BolBuddyColors.GoldEdge, textDecoration = TextDecoration.Underline)) { append(GAP) }
                }
                append(line.text.substring(gap.last + 1))
            }
        },
        style = if (isBig) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
        color = BolBuddyColors.NeutralInk,
        modifier = modifier
            .fillMaxWidth()
            .keptInSight(isCurrent)
            .clip(LineShape)
            .background(if (isCurrent) BolBuddyColors.CurrentLine else BolBuddyColors.CardSurface)
            .clickable(onClickLabel = stringResource(R.string.learn_again), onClick = onHear)
            .semantics {
                selected = isCurrent
                if (gap != null && !isShown) contentDescription = line.text.replaceRange(gap, blank)
            }
            .heightIn(min = 56.dp)
            .wrapContentHeight()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** Where the answer of a question will be. */
@Composable
private fun ThinkOfIt() {
    Text(
        text = stringResource(R.string.learn_think_of_it),
        style = MaterialTheme.typography.titleMedium,
        color = BolBuddyColors.MutedText,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, BolBuddyColors.CardEdge, LineShape)
            .heightIn(min = 96.dp)
            .wrapContentHeight()
            .padding(16.dp)
            .testTag("learn_think_of_it"),
    )
}

/** The time to think, filling up. Only colour changes, so nothing moves for those who turned motion off. */
@Composable
private fun ThinkingDots(filled: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.clearAndSetSemantics {}) {
        repeat(THINK_DOTS) {
            Box(
                Modifier.size(14.dp).background(
                    if (it < filled) BolBuddyColors.NeutralInk else BolBuddyColors.NeutralInk.copy(alpha = 0.22f),
                    CircleShape,
                ),
            )
        }
    }
}
