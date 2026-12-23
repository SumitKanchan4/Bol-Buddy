package com.bolbuddy.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bolbuddy.ui.theme.BolBuddyColors

val CardShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(16.dp)
private val ButtonMinHeight = 52.dp
private val DashWidth = 2.5.dp
private val DashLength = 8.dp

/** A flat card standing on a solid lower edge. The edge is drawn below the bounds, so leave [depth] free under it. */
fun Modifier.raised(shape: Shape, color: Color, edge: Color, depth: Dp = 4.dp): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind {
        translate(top = depth.toPx()) { drawOutline(outline, edge) }
        drawOutline(outline, color)
    }
}

/** A school slate in its wooden frame: the look of everything about tables. */
fun Modifier.slate(frame: Dp = 6.dp): Modifier =
    clip(CardShape)
        .background(BolBuddyColors.Slate)
        .border(frame, BolBuddyColors.SlateFrame, CardShape)
        .padding(frame)

/** An empty place that is waiting for something to be added. */
fun Modifier.dashedOutline(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val dash = DashLength.toPx()
    val stroke = Stroke(DashWidth.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
    onDrawBehind { drawOutline(outline, BolBuddyColors.DashedLine, style = stroke) }
}

/** The one main action on a page: big, gold and easy to hit. */
@Composable
fun GoldButton(
    text: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .raised(ButtonShape, BolBuddyColors.StarGold, BolBuddyColors.GoldEdge)
            .clip(ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = ButtonMinHeight)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = BolBuddyColors.NeutralInk)
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
        )
    }
}
