package com.bolbuddy.ui.study

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.LearnCard
import com.bolbuddy.core.domain.LearnLine
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.practice.KeepScreenOn
import com.bolbuddy.ui.practice.NoticeCard
import com.bolbuddy.ui.practice.PracticePage
import com.bolbuddy.ui.practice.keptInSight
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.flow.first

private val LineShape = RoundedCornerShape(16.dp)

private fun LearnCard.cues() = lines.map { SpokenMistakeCue(it.spoken, languageTag) }

/**
 * "Learn it with Mithu": he reads one card at a time and lights up the line he is saying. Nothing is asked or marked.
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
    var startedAt by remember { mutableIntStateOf(0) }
    var pausedAt by remember(index) { mutableStateOf<Int?>(null) }
    val current = reader.place?.plus(startedAt)

    fun readFrom(line: Int) {
        reader.stop()
        pausedAt = null
        startedAt = line
        reader.toggle(card.cues().drop(line))
    }

    LaunchedEffect(index) {
        readFrom(0)
        val next = cards.getOrNull(index + 1) ?: return@LaunchedEffect
        // Made during the last line, so that the next card starts at once and this one is not held up.
        snapshotFlow { reader.place?.plus(startedAt) }.first { it == card.lines.lastIndex }
        reader.prepare(next.cues())
    }

    PracticePage(
        title = stringResource(R.string.learn_card_of, index + 1, cards.size),
        progress = (index + 1f) / cards.size,
        background = BolBuddyColors.PageBackground,
        onStop = onLeave,
        onRepeat = null,
        words = reader.words.takeIf { current == null }, // why he cannot speak
        contentAlignment = if (card.lines.size == 1) Alignment.CenterVertically else Alignment.Top,
        bottom = {
            val isReading = current != null
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(if (isReading) R.drawable.mithu_talk else R.drawable.mithu_sit),
                    contentDescription = null,
                    modifier = Modifier.size(width = 66.dp, height = 79.dp),
                )
                Text(
                    text = when {
                        isReading -> stringResource(R.string.practice_tip_listen)
                        pausedAt != null || reader.words != null -> ""
                        else -> stringResource(R.string.learn_your_turn)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("learn_tip"),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlainButton(
                    text = stringResource(
                        when {
                            isReading -> R.string.learn_pause
                            pausedAt != null -> R.string.learn_go_on
                            else -> R.string.learn_again
                        },
                    ),
                    onClick = {
                        if (isReading) {
                            pausedAt = current
                            reader.stop()
                        } else {
                            readFrom(pausedAt ?: 0)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("learn_read_button"),
                    icon = when {
                        isReading -> R.drawable.ic_pause
                        pausedAt != null -> R.drawable.ic_speak
                        else -> R.drawable.ic_again
                    },
                )
                val isLast = index == cards.lastIndex
                GoldButton(
                    text = stringResource(if (isLast) R.string.learn_practise else R.string.learn_next),
                    onClick = {
                        reader.stop()
                        if (isLast) onPractise() else index++
                    },
                    modifier = Modifier.weight(1f).testTag("learn_next_button"),
                )
            }
        },
    ) {
        card.title?.let { Text(it, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() }) }
        card.lines.forEachIndexed { number, line ->
            LineToHear(
                line = line,
                isBig = card.lines.size == 1 || (card.kind == StudyQuestionType.QA && number == 0),
                isCurrent = number == (current ?: pausedAt),
                onHear = { readFrom(number) },
                modifier = Modifier.testTag("learn_line_$number"),
            )
        }
    }
}

/** A tap on a line reads on from there. */
@Composable
private fun LineToHear(line: LearnLine, isBig: Boolean, isCurrent: Boolean, onHear: () -> Unit, modifier: Modifier) {
    Text(
        text = buildAnnotatedString {
            append(line.text)
            line.answerAt?.let { addStyle(SpanStyle(color = BolBuddyColors.GreenInk, fontWeight = FontWeight.Bold), it.first, it.last + 1) }
        },
        style = if (isBig) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
        color = BolBuddyColors.NeutralInk,
        modifier = modifier
            .fillMaxWidth()
            .keptInSight(isCurrent)
            .clip(LineShape)
            .background(if (isCurrent) BolBuddyColors.CurrentLine else BolBuddyColors.CardSurface)
            .clickable(onClickLabel = stringResource(R.string.learn_again), onClick = onHear)
            .semantics { selected = isCurrent }
            .heightIn(min = 56.dp)
            .wrapContentHeight()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
