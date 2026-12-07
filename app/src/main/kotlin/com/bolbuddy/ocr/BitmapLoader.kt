package com.bolbuddy.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max

/**
 * Decodes, EXIF-orients, downsamples, and crops user-selected or camera-captured images for OCR.
 */
object BitmapLoader {

    private const val OCR_CAPTURES_DIR = "ocr_captures"
    private const val STALE_CAPTURE_AGE_MS = 24 * 60 * 60 * 1000L

    /** Creates a temporary cache file for CameraX image capture and prunes stale captures. */
    fun createCaptureOutputFile(context: Context): File {
        val dir = File(context.cacheDir, OCR_CAPTURES_DIR).apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - STALE_CAPTURE_AGE_MS
        dir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.lastModified() < cutoff) {
                existing.delete()
            }
        }
        return File(dir, "poem_capture_${System.currentTimeMillis()}.jpg")
    }

    /**
     * Loads a display/OCR-sized upright [Bitmap] from [uri] with EXIF orientation and optional [extraRotationDegrees] applied.
     */
    suspend fun decodeBitmapForOcr(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1800,
        extraRotationDegrees: Int = 0,
    ): Bitmap = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // inJustDecodeBounds=true makes decodeStream return null intentionally while populating outWidth/outHeight.
        val boundsOpened = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false
        if (!boundsOpened) {
            throw IOException("Unable to read selected image")
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Image appears empty or corrupted")
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IOException("Failed to decode image")

        val upright = applyExifOrientation(decoded, orientation)
        rotateBitmap(upright, extraRotationDegrees)
    }

    /** Rotates [bitmap] clockwise by [degrees] (normalized to multiples of 90) when non-zero. */
    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    /** Crops [source] strictly within [cropRect] normalized bounds. */
    fun cropBitmap(source: Bitmap, cropRect: NormalizedCropRect): Bitmap {
        val px = ImageCropMath.toPixelCropRect(
            rect = cropRect,
            bitmapWidth = source.width,
            bitmapHeight = source.height,
        )
        return Bitmap.createBitmap(source, px.x, px.y, px.width, px.height)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(width, height)
        while (largest / sample > maxDim * 2) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }
}
