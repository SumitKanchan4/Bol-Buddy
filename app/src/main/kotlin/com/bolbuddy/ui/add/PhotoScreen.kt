package com.bolbuddy.ui.add

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ocr.DisplayImageBounds
import com.bolbuddy.ocr.ImageCropMath
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.theme.BolBuddyColors

private val CornerSize = 14.dp

/** A finger covers much more than the corner it wants to move. */
private val CornerReach = 40.dp
private const val SHADE = 0.6f

/** The photo as big as the page, with the writing already framed. Only a wrong frame needs a hand. */
@Composable
fun PhotoScreen(
    uiState: PhotoUiState,
    onChangeArea: (NormalizedCropRect) -> Unit,
    onTurn: () -> Unit,
    onRead: () -> Unit,
    onReadAloud: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    val title = stringResource(
        when (uiState.status) {
            PhotoStatus.LOOKING -> R.string.photo_looking
            PhotoStatus.FOUND -> R.string.photo_found
            PhotoStatus.NOTHING_FOUND -> R.string.photo_nothing
            PhotoStatus.CANNOT_OPEN -> R.string.photo_cannot_open
        },
    )
    val help = when (uiState.status) {
        PhotoStatus.LOOKING -> null
        PhotoStatus.FOUND -> stringResource(R.string.photo_found_help)
        PhotoStatus.NOTHING_FOUND -> stringResource(R.string.photo_nothing_help)
        PhotoStatus.CANNOT_OPEN -> stringResource(R.string.photo_cannot_open_help)
    }
    val which = if (uiState.count > 1) stringResource(R.string.photo_number, uiState.number + 1, uiState.count) else null
    StatusBarIcons(isLight = true)
    Column(Modifier.fillMaxSize().background(BolBuddyColors.NeutralInk).navigationBarsPadding()) {
        PageHeader(
            title = title,
            subtitle = listOfNotNull(which, help).joinToString(" ").ifEmpty { null },
            pageText = listOfNotNull(title, help).joinToString(". "),
            reader = rememberPageReader(ttsEngine),
            onBack = onBack,
            menu = {
                if (uiState.bitmap != null) RoundButton(R.drawable.ic_turn, stringResource(R.string.photo_turn), onTurn, Modifier.testTag("photo_turn"))
            },
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            val bitmap = uiState.bitmap
            if (bitmap == null) {
                Image(painterResource(R.drawable.mithu_sit), contentDescription = null, modifier = Modifier.size(150.dp, 180.dp))
                return@BoxWithConstraints
            }
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Image(image, contentDescription = stringResource(R.string.photo_description), modifier = Modifier.fillMaxSize())
            if (uiState.status == PhotoStatus.FOUND) {
                val bounds = with(LocalDensity.current) {
                    remember(bitmap, maxWidth, maxHeight) { ImageCropMath.computeFitBounds(bitmap.width, bitmap.height, maxWidth.toPx(), maxHeight.toPx()) }
                }
                Frame(uiState.area, bounds, onChangeArea)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            when (uiState.status) {
                PhotoStatus.FOUND -> GoldButton(stringResource(R.string.photo_read), onRead, Modifier.fillMaxWidth().testTag("photo_read"))
                PhotoStatus.LOOKING -> Unit
                // One page with only a picture must not hold up the others.
                else -> if (uiState.count > 1) GoldButton(stringResource(R.string.photo_leave_out), onRead, Modifier.fillMaxWidth().testTag("photo_leave_out")) else GoldButton(stringResource(R.string.photo_another), onBack, Modifier.fillMaxWidth().testTag("photo_another"))
            }
            // The scanner reads print. A hand is read by a person.
            if (uiState.bitmap != null) PlainButton(stringResource(R.string.photo_read_aloud), onReadAloud, Modifier.fillMaxWidth().testTag("photo_read_aloud"))
        }
    }
}

/** The frame around the writing. A corner makes it smaller or bigger; between the corners it moves as a whole. */
@Composable
private fun Frame(area: NormalizedCropRect, bounds: DisplayImageBounds, onChange: (NormalizedCropRect) -> Unit) {
    val now by rememberUpdatedState(area)
    val change by rememberUpdatedState(onChange)
    val description = stringResource(R.string.photo_frame)
    fun NormalizedCropRect.onScreen() = Rect(
        left = bounds.offsetX + left * bounds.width,
        top = bounds.offsetY + top * bounds.height,
        right = bounds.offsetX + right * bounds.width,
        bottom = bounds.offsetY + bottom * bounds.height,
    )
    Canvas(
        Modifier.fillMaxSize().testTag("photo_frame").semantics { contentDescription = description }.pointerInput(bounds) {
            var corner: Offset? = null
            var isMoving = false
            var dragged = now // several movements can come before the page is drawn again
            detectDragGestures(
                onDragStart = { finger ->
                    dragged = now
                    val frame = dragged.onScreen()
                    val nearest = listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight).minBy { (it - finger).getDistance() }
                    corner = nearest.takeIf { (it - finger).getDistance() <= CornerReach.toPx() }?.let {
                        Offset(if (it.x == frame.left) 0f else 1f, if (it.y == frame.top) 0f else 1f)
                    }
                    isMoving = corner == null && frame.contains(finger)
                },
                onDrag = { pointer, by ->
                    pointer.consume()
                    val x = by.x / bounds.width
                    val y = by.y / bounds.height
                    val least = NormalizedCropRect.MIN_FRACTION
                    dragged = corner?.let { (side, end) ->
                        NormalizedCropRect(
                            left = if (side == 0f) (dragged.left + x).coerceAtMost(dragged.right - least) else dragged.left,
                            top = if (end == 0f) (dragged.top + y).coerceAtMost(dragged.bottom - least) else dragged.top,
                            right = if (side == 1f) (dragged.right + x).coerceAtLeast(dragged.left + least) else dragged.right,
                            bottom = if (end == 1f) (dragged.bottom + y).coerceAtLeast(dragged.top + least) else dragged.bottom,
                        ).normalized()
                    } ?: if (isMoving) dragged.translated(x, y) else return@detectDragGestures
                    change(dragged)
                },
            )
        },
    ) {
        val frame = area.onScreen()
        clipRect(frame.left, frame.top, frame.right, frame.bottom, ClipOp.Difference) {
            drawRect(BolBuddyColors.NeutralInk.copy(alpha = SHADE))
        }
        drawRect(BolBuddyColors.StarGold, frame.topLeft, frame.size, style = Stroke(3.dp.toPx()))
        listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight).forEach {
            drawCircle(BolBuddyColors.NeutralInk, CornerSize.toPx(), it)
            drawCircle(BolBuddyColors.StarGold, CornerSize.toPx() - 3.dp.toPx(), it)
        }
    }
}
