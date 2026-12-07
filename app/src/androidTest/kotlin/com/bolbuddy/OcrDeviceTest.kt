package com.bolbuddy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.ocr.BitmapLoader
import com.bolbuddy.ocr.MlKitOcrTextExtractor
import com.bolbuddy.ocr.NormalizedCropRect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OcrDeviceTest {

    @Test
    fun bitmapLoaderAndMlKitExtractRealPoemLinesWithExifAndCrop() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val upright = Bitmap.createBitmap(900, 500, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(AndroidColor.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.BLACK
                textSize = 46f
            }
            canvas.drawText("Good books are friendly things to own.", 40f, 120f, paint)
            canvas.drawText("If you are busy they will wait.", 40f, 220f, paint)
            canvas.drawText("They will not call you on the phone,", 40f, 320f, paint)
        }
        // Save rotated 270 deg + EXIF ROTATE_90 so BitmapLoader must read bounds + rotate upright
        val rotated = BitmapLoader.rotateBitmap(upright, 270)
        val outFile = File(context.cacheDir, "test_poem_ocr.jpg")
        outFile.outputStream().use { rotated.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        rotated.recycle()

        ExifInterface(outFile.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val decoded = BitmapLoader.decodeBitmapForOcr(context, Uri.fromFile(outFile))
        assertTrue("Expected upright landscape bitmap after EXIF", decoded.width > decoded.height)

        val extractor = MlKitOcrTextExtractor()
        try {
            val result = extractor.extractText(decoded)
            assertTrue("Expected non-empty OCR text, got: ${result.cleanedBody}", result.cleanedBody.isNotBlank())
            assertTrue("Expected 'Good books' in OCR lines: ${result.lines}", result.cleanedBody.contains("Good books", ignoreCase = true))
            assertTrue("Expected line candidates with bounding boxes", result.lines.any { it.boundingBox != null })

            // Verify crop slices cleanly to top part
            val topCrop = BitmapLoader.cropBitmap(decoded, NormalizedCropRect(0f, 0f, 1f, 0.55f))
            val cropResult = extractor.extractText(topCrop)
            topCrop.recycle()
            assertTrue(cropResult.cleanedBody.contains("Good books", ignoreCase = true))
        } finally {
            decoded.recycle()
            extractor.close()
            outFile.delete()
        }
    }
}
