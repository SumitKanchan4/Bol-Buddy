package com.bolbuddy.ui.components

import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.bolbuddy.R
import com.bolbuddy.ui.theme.BolBuddyColors

val CardShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(16.dp)
private val ButtonMinHeight = 52.dp
private val TileShape = RoundedCornerShape(14.dp)
private val TileMinHeight = 48.dp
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

/** The empty place of a book that can be added. */
@Composable
fun AddPlace(text: String, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .dashedOutline(NotebookShape)
            .clip(NotebookShape)
            .clickable(role = Role.Button, onClick = onAdd)
            .heightIn(min = 58.dp),
    ) {
        Icon(painterResource(R.drawable.ic_plus), contentDescription = null, tint = BolBuddyColors.PrimaryBlue)
        Text(text, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.PrimaryBlue)
    }
}

/** Leave this much free under a page with an [AddButton], so that it never hides the last line. */
val AddButtonSpace = 96.dp

/** Adds something to this page. It floats at the bottom right, in the same place everywhere. */
@Composable
fun BoxScope.AddButton(text: String, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    // The form with separate text and icon slots hides the text from TalkBack.
    ExtendedFloatingActionButton(
        onClick = onAdd,
        shape = ButtonShape,
        containerColor = BolBuddyColors.StarGold,
        contentColor = BolBuddyColors.NeutralInk,
        modifier = modifier.align(Alignment.BottomEnd).padding(16.dp),
    ) {
        Icon(painterResource(R.drawable.ic_plus), contentDescription = null, modifier = Modifier.padding(end = 12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** The one main action on a page: big, gold and easy to hit. */
@Composable
fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) =
    BigButton(text, icon, onClick, modifier.raised(ButtonShape, BolBuddyColors.StarGold, BolBuddyColors.GoldEdge))

/** Any other action on a page. */
@Composable
fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) =
    BigButton(
        text = text,
        icon = icon,
        onClick = onClick,
        modifier = modifier
            .raised(ButtonShape, BolBuddyColors.CardSurface, BolBuddyColors.ButtonEdge)
            .border(2.dp, BolBuddyColors.ButtonEdge, ButtonShape),
    )

@Composable
private fun BigButton(text: String, @DrawableRes icon: Int?, onClick: () -> Unit, modifier: Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = ButtonMinHeight)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = BolBuddyColors.NeutralInk)
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
        )
    }
}

/** One answer in a row of choices. [role] is a checkbox where more than one can be picked. */
@Composable
fun PickTile(
    text: String,
    isPicked: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = BolBuddyColors.CardSurface,
    pickedColor: Color = BolBuddyColors.StarGold,
    role: Role = Role.RadioButton,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(TileShape)
            .background(if (isPicked) pickedColor else color)
            .selectable(selected = isPicked, role = role, onClick = onPick)
            .heightIn(min = TileMinHeight)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = if (isPicked && pickedColor == BolBuddyColors.NeutralInk) Color.White else BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
        )
    }
}

/** Asks before something is taken away. */
@Composable
fun ConfirmDelete(
    title: String,
    consequence: String,
    onDismiss: () -> Unit,
    yes: String = stringResource(R.string.delete_yes),
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(consequence, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onDelete()
                },
                modifier = Modifier.testTag("confirm_delete"),
            ) {
                Text(yes, style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.RedInk)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_no), style = MaterialTheme.typography.titleSmall) }
        },
    )
}

/** A round white button at the top of a page. */
@Composable
fun RoundButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = BolBuddyColors.CardSurface,
        contentColor = BolBuddyColors.NeutralInk,
        modifier = modifier,
    ) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.padding(12.dp))
    }
}

/** White clock and battery over a dark page. [MainActivity][com.bolbuddy.MainActivity] makes them dark again on every page change. */
@Composable
fun StatusBarIcons(isLight: Boolean) {
    val window = LocalActivity.current?.window ?: return
    LaunchedEffect(window, isLight) {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isLight
    }
}
