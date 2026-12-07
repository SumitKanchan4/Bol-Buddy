package com.bolbuddy.ocr

import kotlin.math.roundToInt

/**
 * Normalized crop bounds expressed in `[0f, 1f]` relative to image width and height.
 */
data class NormalizedCropRect(
    val left: Float = 0.05f,
    val top: Float = 0.05f,
    val right: Float = 0.95f,
    val bottom: Float = 0.95f,
) {
    val width: Float get() = (right - left).coerceAtLeast(MIN_FRACTION)
    val height: Float get() = (bottom - top).coerceAtLeast(MIN_FRACTION)

    /** Ensures `0 <= left < right <= 1` and `0 <= top < bottom <= 1` with a minimum box size. */
    fun normalized(): NormalizedCropRect {
        var l = left.coerceIn(0f, 1f - MIN_FRACTION)
        var r = right.coerceIn(MIN_FRACTION, 1f)
        if (r - l < MIN_FRACTION) {
            if (l + MIN_FRACTION <= 1f) r = l + MIN_FRACTION else l = r - MIN_FRACTION
        }
        var t = top.coerceIn(0f, 1f - MIN_FRACTION)
        var b = bottom.coerceIn(MIN_FRACTION, 1f)
        if (b - t < MIN_FRACTION) {
            if (t + MIN_FRACTION <= 1f) b = t + MIN_FRACTION else t = b - MIN_FRACTION
        }
        return NormalizedCropRect(left = l, top = t, right = r, bottom = b)
    }

    /** Translates the rectangle while keeping its dimensions inside `[0f, 1f]`. */
    fun translated(dx: Float, dy: Float): NormalizedCropRect {
        val current = normalized()
        val w = current.right - current.left
        val h = current.bottom - current.top
        val nextLeft = (current.left + dx).coerceIn(0f, 1f - w)
        val nextTop = (current.top + dy).coerceIn(0f, 1f - h)
        return NormalizedCropRect(
            left = nextLeft,
            top = nextTop,
            right = nextLeft + w,
            bottom = nextTop + h,
        )
    }

    companion object {
        const val MIN_FRACTION = 0.10f
        val FULL = NormalizedCropRect(0f, 0f, 1f, 1f)
    }
}

/**
 * Pixel crop rectangle clamped cleanly to decoded [Bitmap] dimensions.
 */
data class PixelCropRect(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/**
 * Letterboxed image rectangle inside a fixed Compose Canvas/Box when rendered with aspect-fit scaling.
 */
data class DisplayImageBounds(
    val offsetX: Float,
    val offsetY: Float,
    val width: Float,
    val height: Float,
)

/**
 * Normalized bounding box in `[0f, 1f]` relative to an upright image width and height.
 */
data class NormalizedBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    /** Returns true when normalized point `([normX], [normY])` falls within this box plus [padding]. */
    fun contains(normX: Float, normY: Float, padding: Float = 0f): Boolean =
        normX in (left - padding)..(right + padding) &&
            normY in (top - padding)..(bottom + padding)
}

/**
 * Pure geometric mapping functions for crop box overlays, OCR line highlights, and bitmap pixel slicing.
 */
object ImageCropMath {

    /** Maps pixel coordinates from an image of size `[imageWidth] x [imageHeight]` into `[0f, 1f]` bounds. */
    fun toNormalizedBox(
        leftPx: Int,
        topPx: Int,
        rightPx: Int,
        bottomPx: Int,
        imageWidth: Int,
        imageHeight: Int,
    ): NormalizedBoundingBox? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        val l = (leftPx.toFloat() / imageWidth.toFloat()).coerceIn(0f, 1f)
        val t = (topPx.toFloat() / imageHeight.toFloat()).coerceIn(0f, 1f)
        val r = (rightPx.toFloat() / imageWidth.toFloat()).coerceIn(l, 1f)
        val b = (bottomPx.toFloat() / imageHeight.toFloat()).coerceIn(t, 1f)
        if (r <= l || b <= t) return null
        return NormalizedBoundingBox(left = l, top = t, right = r, bottom = b)
    }

    /** Remaps a [boxInCrop] (normalized within [cropRect]) back into full-page `[0f, 1f]` coordinates. */
    fun mapCropBoxToPageBox(
        boxInCrop: NormalizedBoundingBox,
        cropRect: NormalizedCropRect,
    ): NormalizedBoundingBox {
        val safeCrop = cropRect.normalized()
        val cropW = safeCrop.right - safeCrop.left
        val cropH = safeCrop.bottom - safeCrop.top
        return NormalizedBoundingBox(
            left = (safeCrop.left + boxInCrop.left * cropW).coerceIn(0f, 1f),
            top = (safeCrop.top + boxInCrop.top * cropH).coerceIn(0f, 1f),
            right = (safeCrop.left + boxInCrop.right * cropW).coerceIn(0f, 1f),
            bottom = (safeCrop.top + boxInCrop.bottom * cropH).coerceIn(0f, 1f),
        )
    }

    /** Maps a [NormalizedCropRect] into safe pixel coordinates inside an image of size `[bitmapWidth] x [bitmapHeight]`. */
    fun toPixelCropRect(
        rect: NormalizedCropRect,
        bitmapWidth: Int,
        bitmapHeight: Int,
    ): PixelCropRect {
        require(bitmapWidth > 0 && bitmapHeight > 0) { "Bitmap dimensions must be positive" }
        val safe = rect.normalized()
        val x = (safe.left * bitmapWidth).roundToInt().coerceIn(0, bitmapWidth - 1)
        val y = (safe.top * bitmapHeight).roundToInt().coerceIn(0, bitmapHeight - 1)
        val right = (safe.right * bitmapWidth).roundToInt().coerceIn(x + 1, bitmapWidth)
        val bottom = (safe.bottom * bitmapHeight).roundToInt().coerceIn(y + 1, bitmapHeight)
        return PixelCropRect(
            x = x,
            y = y,
            width = right - x,
            height = bottom - y,
        )
    }

    /** Computes exact fitted image bounds inside a container (`ContentScale.Fit`) for accurate overlay alignment. */
    fun computeFitBounds(
        imageWidth: Int,
        imageHeight: Int,
        containerWidth: Float,
        containerHeight: Float,
    ): DisplayImageBounds {
        if (imageWidth <= 0 || imageHeight <= 0 || containerWidth <= 0f || containerHeight <= 0f) {
            return DisplayImageBounds(0f, 0f, containerWidth.coerceAtLeast(1f), containerHeight.coerceAtLeast(1f))
        }
        val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
        val containerAspect = containerWidth / containerHeight
        val drawnWidth: Float
        val drawnHeight: Float
        if (imageAspect > containerAspect) {
            drawnWidth = containerWidth
            drawnHeight = containerWidth / imageAspect
        } else {
            drawnHeight = containerHeight
            drawnWidth = containerHeight * imageAspect
        }
        return DisplayImageBounds(
            offsetX = (containerWidth - drawnWidth) / 2f,
            offsetY = (containerHeight - drawnHeight) / 2f,
            width = drawnWidth,
            height = drawnHeight,
        )
    }
}
