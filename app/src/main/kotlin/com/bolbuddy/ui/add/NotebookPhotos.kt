package com.bolbuddy.ui.add

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ocr.PhotoReader
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.min
import kotlinx.coroutines.CancellationException

private const val MOST_ZOOM = 5f
private const val QUARTER_TURN = 90
private const val FULL_TURN = 360

/** The photos of a notebook, one at a time, to read from. [turnedBy] is how the first one was turned before. */
@Composable
fun NotebookPhotos(uris: List<String>, turnedBy: Int, reader: PhotoReader, modifier: Modifier = Modifier) {
    var number by rememberSaveable { mutableIntStateOf(0) }
    var turned by rememberSaveable { mutableIntStateOf(turnedBy) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var isBroken by remember { mutableStateOf(false) }
    LaunchedEffect(number, turned) {
        image = null
        isBroken = false
        try {
            image = reader.open(uris[number], turned).bitmap?.asImageBitmap()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            isBroken = true
        }
    }
    fun show(next: Int) {
        turned = 0
        number = next
    }
    Box(modifier.clip(CardShape).background(BolBuddyColors.NeutralInk), contentAlignment = Alignment.Center) {
        image?.let { ZoomablePhoto(it, Modifier.fillMaxSize()) }
        if (isBroken) {
            Text(
                text = stringResource(R.string.photo_cannot_open),
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.CardSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            if (number > 0) RoundButton(R.drawable.ic_back, stringResource(R.string.photo_before), { show(number - 1) }, Modifier.testTag("photo_before"))
            if (number < uris.lastIndex) RoundButton(R.drawable.ic_next, stringResource(R.string.photo_next), { show(number + 1) }, Modifier.testTag("photo_next"))
            if (image != null) RoundButton(R.drawable.ic_turn, stringResource(R.string.photo_turn), { turned = (turned + QUARTER_TURN) % FULL_TURN }, Modifier.testTag("photo_turn"))
        }
    }
}

/** Fills the width, because a whole page would be too small to read. One finger moves it, two make it bigger. */
@Composable
private fun ZoomablePhoto(image: ImageBitmap, modifier: Modifier) {
    var zoom by remember(image) { mutableFloatStateOf(1f) }
    var corner by remember(image) { mutableStateOf(Offset.Zero) }
    val description = stringResource(R.string.photo_description)
    Canvas(
        modifier.testTag("notebook_photo").semantics { contentDescription = description }.pointerInput(image) {
            detectTransformGestures { center, pan, change, _ ->
                val next = (zoom * change).coerceIn(1f, MOST_ZOOM)
                val moved = center - (center - corner) * (next / zoom) + pan
                val width = size.width * next
                val height = width * image.height / image.width
                zoom = next
                corner = Offset(moved.x.coerceIn(size.width - width, 0f), moved.y.coerceIn(min(size.height - height, 0f), 0f))
            }
        },
    ) {
        val width = size.width * zoom
        drawImage(
            image = image,
            dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()),
            dstSize = IntSize(width.toInt(), (width * image.height / image.width).toInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}
