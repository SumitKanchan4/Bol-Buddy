package com.bolbuddy.ui.practice

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.ReadWhenOpened
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.theme.BolBuddyColors

private val HeaderCurve = 34.dp
private val ListShape = RoundedCornerShape(16.dp)

/** One answer on the result page. */
data class ResultLine(
    val question: String,
    val detail: String,
    val isRight: Boolean,
    /** Shown only where an answer can be partly right. */
    val percent: Int? = null,
    /** What Mithu says about a missed one. */
    val spoken: SpokenMistakeCue? = null,
)

/** The end of a practice: what went well, what to say again, and one tap to do so. */
@Composable
fun ResultPage(
    lines: List<ResultLine>,
    stars: Int,
    onPractiseMissed: () -> Unit,
    onSayAll: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    ttsEngine: TtsEngine? = null,
) {
    StatusBarIcons(isLight = true)
    val (well, again) = lines.partition { it.isRight }
    val reader = rememberPageReader(ttsEngine)
    val title = stringResource(R.string.result_title, well.size, lines.size)
    val subtitle = if (again.isEmpty()) {
        stringResource(R.string.result_all_right)
    } else {
        pluralStringResource(R.plurals.result_try_again, again.size, again.size)
    }
    val spoken = listOf(SpokenMistakeCue("$title. $subtitle", stringResource(R.string.speech_language))) + again.mapNotNull { it.spoken }
    ReadWhenOpened(reader, spoken)

    Column(modifier = modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(BolBuddyColors.PrimaryBlue, RoundedCornerShape(bottomStart = HeaderCurve, bottomEnd = HeaderCurve))
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        modifier = Modifier.semantics { heading() }.testTag("result_title"),
                    )
                    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                }
                Image(
                    painter = painterResource(if (again.size > well.size) R.drawable.mithu_sit else R.drawable.mithu_joy),
                    contentDescription = null,
                    modifier = Modifier.size(width = 104.dp, height = 125.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                StarRow(stars, stringResource(R.string.result_stars, stars))
                RoundButton(
                    icon = R.drawable.ic_speak,
                    description = stringResource(if (reader.words == null) R.string.result_read else R.string.read_aloud_stop),
                    onClick = { reader.toggle(spoken) },
                    modifier = Modifier.testTag("hear_mistakes_button"),
                )
            }
            MithuSays(reader.words)
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            if (again.isNotEmpty()) ResultList(stringResource(R.string.result_again), again)
            if (well.isNotEmpty()) ResultList(stringResource(R.string.result_well), well)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        ) {
            PlainButton(stringResource(R.string.result_done), onDone, Modifier.weight(1f).testTag("result_done_button"))
            if (again.isEmpty()) {
                GoldButton(
                    text = stringResource(R.string.practice_say_again),
                    onClick = onSayAll,
                    modifier = Modifier.weight(1.5f).testTag("practice_again_button"),
                    icon = R.drawable.ic_again,
                )
            } else {
                GoldButton(
                    text = pluralStringResource(R.plurals.result_practise, again.size, again.size),
                    onClick = onPractiseMissed,
                    modifier = Modifier.weight(1.5f).testTag("retry_missed_button"),
                    icon = R.drawable.ic_mic,
                )
            }
        }
    }
}

@Composable
private fun ResultList(title: String, lines: List<ResultLine>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .raised(ListShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = BolBuddyColors.NeutralInk,
            modifier = Modifier.padding(vertical = 4.dp).semantics { heading() },
        )
        lines.forEachIndexed { index, line ->
            if (index > 0) HorizontalDivider(thickness = 1.5.dp, color = BolBuddyColors.CardEdge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp).semantics(mergeDescendants = true) {},
            ) {
                RightOrWrong(line.isRight, size = 32)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = line.question,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = BolBuddyColors.NeutralInk,
                    )
                    Text(line.detail, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
                }
                if (line.percent != null) {
                    Text(
                        text = stringResource(R.string.home_last_score, line.percent),
                        style = MaterialTheme.typography.titleMedium,
                        color = BolBuddyColors.NeutralInk,
                    )
                }
            }
        }
    }
}

/** A tick or a cross in a disc: told by shape and by words, not only by colour. */
@Composable
fun RightOrWrong(isRight: Boolean, size: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size.dp).background(if (isRight) BolBuddyColors.GreenInk else BolBuddyColors.RedInk, CircleShape),
    ) {
        Icon(
            painter = painterResource(if (isRight) R.drawable.ic_tick else R.drawable.ic_close),
            contentDescription = stringResource(if (isRight) R.string.practice_right else R.string.practice_wrong),
            tint = Color.White,
            modifier = Modifier.size((size * 0.62f).dp),
        )
    }
}
