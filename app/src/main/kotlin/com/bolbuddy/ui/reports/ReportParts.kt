package com.bolbuddy.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.abs

/** Texts so large that a row of them needs two lines. */
private const val LARGE_TEXT = 1.4f

@Composable
internal fun isLargeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT

@Composable
internal fun ReportCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    verticalArrangement = Arrangement.spacedBy(10.dp),
    modifier = modifier
        .fillMaxWidth()
        .raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
        .padding(horizontal = 16.dp, vertical = 14.dp),
    content = content,
)

@Composable
internal fun CardTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.titleLarge,
    color = BolBuddyColors.NeutralInk,
    modifier = modifier.semantics { heading() },
)

@Composable
internal fun CardLine() = HorizontalDivider(thickness = 1.5.dp, color = BolBuddyColors.CardEdge)

/** "Up 9" with an arrow: the colour never says it alone. */
@Composable
internal fun Change(points: Int, style: TextStyle, modifier: Modifier = Modifier) {
    val color = when {
        points > 0 -> BolBuddyColors.GreenInk
        points < 0 -> BolBuddyColors.RedInk
        else -> BolBuddyColors.MutedText
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = modifier) {
        if (points != 0) {
            Icon(
                painter = painterResource(R.drawable.ic_up),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp).rotate(if (points > 0) 0f else 180f),
            )
        }
        Text(changeText(points), style = style, color = color)
    }
}

@Composable
internal fun changeText(points: Int): String = when {
    points > 0 -> stringResource(R.string.report_up, points)
    points < 0 -> stringResource(R.string.report_down, abs(points))
    else -> stringResource(R.string.report_same)
}

/** How much of the way is done. [before] is a small mark where it was. */
@Composable
internal fun ProgressLine(percent: Int, height: Dp, modifier: Modifier = Modifier, before: Int? = null) {
    Box(contentAlignment = Alignment.CenterStart, modifier = modifier) {
        Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(BolBuddyColors.CardEdge)) {
            Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(BolBuddyColors.PrimaryBlue, CircleShape))
        }
        if (before != null) {
            Box(Modifier.fillMaxWidth(before / 100f), contentAlignment = Alignment.CenterEnd) { BeforeMark(height + 8.dp) }
        }
    }
}

@Composable
internal fun BeforeMark(height: Dp) = Box(Modifier.size(width = 3.dp, height = height).background(BolBuddyColors.NeutralInk, CircleShape))

/** "7 days" on its button. */
@Composable
internal fun ReportPeriod.shortName(): String = when (this) {
    ReportPeriod.TODAY -> stringResource(R.string.report_today)
    ReportPeriod.ALL -> stringResource(R.string.report_all)
    else -> stringResource(R.string.report_days, days!!)
}

/** "Last 7 days", in a sentence or under a title. */
@Composable
internal fun ReportPeriod.fullName(): String = when (this) {
    ReportPeriod.TODAY -> stringResource(R.string.report_today)
    ReportPeriod.ALL -> stringResource(R.string.report_from_beginning)
    else -> stringResource(R.string.report_last_days, days!!)
}
