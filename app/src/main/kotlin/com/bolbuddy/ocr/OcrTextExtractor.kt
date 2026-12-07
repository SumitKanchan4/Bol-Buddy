package com.bolbuddy.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Abstraction for offline text extraction from cropped poem or textbook page images.
 */
interface OcrTextExtractor {
    suspend fun extractText(bitmap: Bitmap): OcrExtractionResult
    fun close() {}
}

/**
 * Offline OCR backed by bundled Google ML Kit Text Recognition v2 (Latin + Devanagari).
 */
class MlKitOcrTextExtractor(
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : OcrTextExtractor {

    private val latinRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    override suspend fun extractText(bitmap: Bitmap): OcrExtractionResult = withContext(defaultDispatcher) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val latinAttempt = runCatching { latinRecognizer.process(image).awaitResult() }
        val devanagariAttempt = runCatching { devanagariRecognizer.process(image).awaitResult() }

        if (latinAttempt.isFailure && devanagariAttempt.isFailure) {
            throw (latinAttempt.exceptionOrNull()
                ?: devanagariAttempt.exceptionOrNull()
                ?: IllegalStateException("Offline OCR failed to read text from image"))
        }

        val latinResult = latinAttempt.getOrNull()
        val devanagariResult = devanagariAttempt.getOrNull()
        PoemOcrTextCleaner.chooseBestOcrResult(
            latinText = latinResult?.text.orEmpty(),
            devanagariText = devanagariResult?.text.orEmpty(),
            latinLines = latinResult?.toRawOcrLines().orEmpty(),
            devanagariLines = devanagariResult?.toRawOcrLines().orEmpty(),
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
        )
    }

    private fun Text.toRawOcrLines(): List<RawOcrLine> =
        textBlocks.flatMap { block ->
            block.lines.map { line ->
                val box = line.boundingBox
                RawOcrLine(
                    text = line.text,
                    leftPx = box?.left ?: 0,
                    topPx = box?.top ?: 0,
                    rightPx = box?.right ?: 0,
                    bottomPx = box?.bottom ?: 0,
                )
            }
        }

    override fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { devanagariRecognizer.close() }
    }

    private suspend fun Task<Text>.awaitResult(): Text = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
