package com.bolbuddy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.ceil

/** Room for a short word such as "Today". With less, only every second or third bar has its label. */
private val MinLabelWidth = 34.dp
private val PlotHeight = 118.dp
private val AxisWidth = 42.dp
private val BarGap = 6.dp
private val MaxBarWidth = 30.dp

/** A bar for 0 percent is still a bar: the child did practise. */
private val MinBarHeight = 4.dp
private val BarShape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)

/** `null` [percent] leaves an empty place. */
data class ChartBar(val label: String, val spoken: String, val percent: Int?)

/** Percentages side by side. The newest one shows its number, and a tap shows the number of any other. */
@Composable
fun BarChart(bars: List<ChartBar>, modifier: Modifier = Modifier) {
    var picked by remember(bars) { mutableIntStateOf(bars.indexOfLast { it.percent != null }) }
    val numberHeight = with(LocalDensity.current) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val axisStyle = MaterialTheme.typography.labelSmall
    val halfAxisLine = with(LocalDensity.current) { axisStyle.lineHeight.toDp() } / 2
    Column(modifier = modifier.fillMaxWidth()) {
        Row {
            Row(
                horizontalArrangement = Arrangement.spacedBy(BarGap),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .weight(1f)
                    .height(PlotHeight + numberHeight)
                    .drawBehind {
                        fun line(percent: Int, color: Color) {
                            val y = size.height - PlotHeight.toPx() * percent / 100
                            drawLine(color, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
                        }
                        line(100, BolBuddyColors.CardEdge)
                        line(50, BolBuddyColors.CardEdge)
                        line(0, BolBuddyColors.DashedLine)
                    }
                    .selectableGroup(),
            ) {
                bars.forEachIndexed { index, bar ->
                    Bar(bar, isPicked = index == picked, Modifier.weight(1f).testTag("bar_$index")) { picked = index }
                }
            }
            Box(modifier = Modifier.width(AxisWidth).height(PlotHeight + numberHeight).clearAndSetSemantics {}) {
                listOf(100, 50).forEach { percent ->
                    Text(
                        text = stringResource(R.string.home_last_score, percent),
                        style = axisStyle,
                        color = BolBuddyColors.MutedText,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.BottomEnd).offset(y = halfAxisLine - PlotHeight * percent / 100),
                    )
                }
            }
        }
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = AxisWidth).clearAndSetSemantics {}, // every bar says this itself
        ) {
            val barWidth = (maxWidth + BarGap) / bars.size
            val step = ceil(MinLabelWidth * LocalDensity.current.fontScale / barWidth).toInt()
            Row(horizontalArrangement = Arrangement.spacedBy(BarGap)) {
                bars.forEachIndexed { index, bar ->
                    Text(
                        text = if ((bars.lastIndex - index) % step == 0) bar.label else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).requiredWidth(barWidth * step),
                    )
                }
            }
        }
    }
}

@Composable
private fun Bar(bar: ChartBar, isPicked: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxHeight()
            .selectable(selected = isPicked, enabled = bar.percent != null, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = bar.spoken },
    ) {
        if (bar.percent == null) return@Box
        val height = maxOf(PlotHeight * bar.percent / 100, MinBarHeight)
        if (isPicked) {
            Text(
                text = stringResource(R.string.home_last_score, bar.percent),
                style = MaterialTheme.typography.titleSmall,
                color = BolBuddyColors.NeutralInk,
                softWrap = false,
                modifier = Modifier.padding(bottom = height).wrapContentSize(Alignment.BottomCenter, unbounded = true).clearAndSetSemantics {},
            )
        }
        Box(
            Modifier
                .widthIn(max = MaxBarWidth)
                .fillMaxWidth()
                .height(height)
                .background(if (isPicked) BolBuddyColors.PrimaryBlue else BolBuddyColors.ChartBar, BarShape),
        )
    }
}
