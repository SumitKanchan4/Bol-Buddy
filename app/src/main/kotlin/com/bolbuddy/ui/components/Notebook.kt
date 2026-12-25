package com.bolbuddy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.ui.theme.BolBuddyColors

/** How the pages of a school notebook are ruled. Each subject has its own, as in an Indian school bag. */
enum class NotebookRuling { SQUARES, FOUR_LINES, SINGLE_LINES, DOTS, DIAGONAL }

/** Square at the spine, round at the open side. */
val NotebookShape = RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 5.dp)

private val SpineWidth = 11.dp
private val CoverThickness = 5.dp
private val RuleWidth = 1.dp
private val SquareSize = 16.dp
private val SingleLineGap = 22.dp
private val FourLineGap = 8.dp
private val FourLineBlock = 44.dp
private val DotGap = 14.dp
private val DotSize = 3.2.dp
private val DiagonalGap = 25.dp

/** Paints a covered notebook behind the content: colour, ruling, dark spine and a solid lower edge. */
fun Modifier.notebookCover(color: Color, ruling: NotebookRuling): Modifier =
    raised(NotebookShape, color, BolBuddyColors.CoverEdge, CoverThickness)
        .clip(NotebookShape)
        .drawBehind {
            drawRuling(ruling)
            drawRect(BolBuddyColors.CoverSpine, size = Size(SpineWidth.toPx(), size.height))
        }

/**
 * Paints the inside of an open notebook behind the top of a page: the same colour and ruling, without the spine.
 * [heightAbove] in pixels is for a second part right under the first, so that the ruling goes on without a jump.
 */
fun Modifier.notebookHeader(color: Color, ruling: NotebookRuling, heightAbove: Int = 0): Modifier =
    clipToBounds().drawBehind {
        drawRect(color)
        inset(left = 0f, top = -heightAbove.toFloat(), right = 0f, bottom = 0f) { drawRuling(ruling) }
    }

private fun DrawScope.drawRuling(ruling: NotebookRuling) {
    when (ruling) {
        NotebookRuling.SQUARES -> {
            horizontalRules(SquareSize.toPx())
            var x = 0f
            while (x < size.width) {
                rule(Offset(x, 0f), Offset(x, size.height))
                x += SquareSize.toPx()
            }
        }
        NotebookRuling.FOUR_LINES -> {
            var block = 0f
            while (block < size.height) {
                repeat(4) { line ->
                    val y = block + FourLineGap.toPx() * (line + 1)
                    rule(Offset(0f, y), Offset(size.width, y))
                }
                block += FourLineBlock.toPx()
            }
        }
        NotebookRuling.SINGLE_LINES -> horizontalRules(SingleLineGap.toPx())
        NotebookRuling.DOTS -> {
            val gap = DotGap.toPx()
            val dots = (0..(size.height / gap).toInt()).flatMap { row ->
                (0..(size.width / gap).toInt()).map { column -> Offset((column + 0.5f) * gap, (row + 0.5f) * gap) }
            }
            drawPoints(dots, PointMode.Points, BolBuddyColors.CoverRuling, DotSize.toPx(), StrokeCap.Round)
        }
        NotebookRuling.DIAGONAL -> {
            var x = 0f
            while (x < size.width + size.height) {
                rule(Offset(x, 0f), Offset(x - size.height, size.height))
                x += DiagonalGap.toPx()
            }
        }
    }
}

private fun DrawScope.horizontalRules(gap: Float) {
    var y = gap
    while (y < size.height) {
        rule(Offset(0f, y), Offset(size.width, y))
        y += gap
    }
}

private fun DrawScope.rule(start: Offset, end: Offset) =
    drawLine(BolBuddyColors.CoverRuling, start, end, RuleWidth.toPx())

/** The name sticker on a notebook. Each row is a printed heading and what the child wrote, such as `Subject` / `English`. */
@Composable
fun NotebookLabel(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .background(BolBuddyColors.CardSurface, RoundedCornerShape(6.dp))
            .padding(2.dp)
            .border(1.5.dp, BolBuddyColors.LabelMargin, RoundedCornerShape(4.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
    ) {
        rows.forEach { (heading, written) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .drawBehind {
                        val y = size.height
                        drawLine(BolBuddyColors.LabelRule, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
                    },
            ) {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = written,
                    style = MaterialTheme.typography.titleMedium,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
            }
        }
    }
}
