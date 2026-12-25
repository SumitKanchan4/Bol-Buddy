package com.bolbuddy.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Finds the lines of writing on a photo, without the internet. */
interface OcrTextExtractor {
    suspend fun findLines(bitmap: Bitmap): List<OcrLine>
}

/** Bundled Google ML Kit text recognition for English and Hindi letters. */
class MlKitOcrTextExtractor(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : OcrTextExtractor {
    private val english by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val hindi by lazy { TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()) }

    override suspend fun findLines(bitmap: Bitmap): List<OcrLine> = withContext(dispatcher) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val asEnglish = read(english, image, bitmap)
        val asHindi = read(hindi, image, bitmap)
        if (asEnglish.isFailure) asHindi.getOrThrow() // one of the two is enough
        OcrLines.choose(asEnglish.getOrDefault(emptyList()), asHindi.getOrDefault(emptyList()))
    }

    private suspend fun read(recognizer: TextRecognizer, image: InputImage, bitmap: Bitmap): Result<List<OcrLine>> = runCatching {
        recognizer.process(image).await().textBlocks.flatMap { it.lines }.map { line ->
            OcrLine(
                text = line.text,
                box = line.boundingBox?.let { ImageCropMath.toNormalizedBox(it.left, it.top, it.right, it.bottom, bitmap.width, bitmap.height) },
                tilt = line.cornerPoints?.let { (topLeft, topRight) ->
                    val across = (topRight.x - topLeft.x).toFloat() / bitmap.width
                    if (across > 0f) (topRight.y - topLeft.y).toFloat() / bitmap.height / across else 0f
                } ?: 0f,
            )
        }
    }

    private suspend fun Task<Text>.await(): Text = suspendCancellableCoroutine { waiting ->
        addOnSuccessListener { if (waiting.isActive) waiting.resume(it) }
        addOnFailureListener { if (waiting.isActive) waiting.resumeWithException(it) }
        addOnCanceledListener { waiting.cancel() }
    }
}
