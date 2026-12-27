package com.bolbuddy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ocr.AndroidPdfReader
import com.bolbuddy.ocr.AndroidPhotoReader
import com.bolbuddy.ocr.BitmapLoader
import com.bolbuddy.ocr.MlKitOcrTextExtractor
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrLines
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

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

        try {
            val lines = MlKitOcrTextExtractor().findLines(decoded)
            assertTrue("Expected 'Good books' in $lines", lines.any { it.text.contains("Good books", ignoreCase = true) })
            assertTrue("Every line says where it stands", lines.all { it.box != null })
        } finally {
            decoded.recycle()
            outFile.delete()
        }
    }

    /** From the photo of a page to what is practised, as the app does it. */
    @Test
    fun aMixedPageBecomesQuestionsBlanksAndMeanings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val page = Bitmap.createBitmap(1200, 1500, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f }
        Canvas(page).apply {
            drawColor(AndroidColor.WHITE)
            listOf(
                "The Banyan Tree",
                "A. Answer these questions.",
                "1. Where do the birds live?",
                "Ans. They live in the banyan tree.",
                "2. Who sits in the shade?",
                "Ans. The old farmer sits there.",
                "B. Fill in the blanks.",
                "1. The tree gives us ________ . (shade)",
                "2. Birds build a ________ . (nest)",
                "C. Word meanings",
                "brave - not afraid",
                "shelter - a safe place",
            ).forEachIndexed { i, line -> drawText(line, 60f, 100f + i * 110f, paint) }
        }
        val file = File(context.cacheDir, "test_mixed_page.jpg")
        file.outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        try {
            val reader = AndroidPhotoReader(context, MlKitOcrTextExtractor())
            val lines = reader.findLines(reader.open(Uri.fromFile(file).toString(), turnedBy = 0))
            val area = OcrLines.area(lines)!!
            assertTrue("The frame holds the writing: $area", area.top < 0.07f && area.bottom in 0.85f..0.95f)

            val lesson = LessonSorter.sort(listOf(OcrLines.text(lines, area)))
            val found = lesson.groups.associate { it.kind to LessonSorter.items(it.kind, it.lines) }
            val asText = "$lesson"
            assertEquals(asText, listOf("They live in the banyan tree.", "The old farmer sits there."), found[StudyQuestionType.QA.name]?.map { it.answer })
            assertEquals(asText, listOf("shade", "nest"), found[StudyQuestionType.FILL_BLANK.name]?.map { it.answer })
            assertEquals(asText, listOf("brave", "shelter"), found[StudyQuestionType.WORD_MEANING.name]?.map { it.prompt })
        } finally {
            file.delete()
        }
    }

    /** Print of the usual size on A4, one page upright and one on its side. */
    @Test
    fun aPdfIsReadPageByPageLikePhotos() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f }
        val document = PdfDocument()
        fun page(number: Int, width: Int, height: Int, vararg lines: String) {
            val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
            lines.forEachIndexed { i, line -> page.canvas.drawText(line, 60f, 80f + i * 24f, ink) }
            document.finishPage(page)
        }
        page(1, 595, 842, "Word meanings", "brave - not afraid", "shelter - a safe place")
        page(2, 842, 595, "1. Where do the birds live?", "Ans. They live in the banyan tree.")
        val file = File(context.cacheDir, "test_notes.pdf")
        file.outputStream().use(document::writeTo)
        document.close()
        val damaged = File(context.cacheDir, "test_damaged.pdf").apply { writeText("%PDF-1.4 and then nothing") }
        val pdfs = AndroidPdfReader(context)
        try {
            val pages = pdfs.pages(Uri.fromFile(file).toString())
            assertEquals(2, pages.size)
            file.delete() // the pages come from a copy
            val small = pdfs.preview(pages[1])
            assertTrue("${small.width} x ${small.height}", small.width == 480 && small.height in 335..342)
            assertEquals("the paper is white, not see-through", AndroidColor.WHITE, small.getPixel(2, 2))

            val reader = AndroidPhotoReader(context, MlKitOcrTextExtractor())
            val texts = pages.map { OcrLines.text(reader.findLines(reader.open(it, turnedBy = 0)), NormalizedCropRect.FULL) }
            val found = LessonSorter.sort(texts).groups.associate { it.kind to LessonSorter.items(it.kind, it.lines) }
            assertEquals("$texts", listOf("brave", "shelter"), found[StudyQuestionType.WORD_MEANING.name]?.map { it.prompt })
            assertEquals("$texts", listOf("They live in the banyan tree."), found[StudyQuestionType.QA.name]?.map { it.answer })
            val turned = reader.open(pages[0], turnedBy = 90).bitmap!!
            assertTrue(turned.width > turned.height)

            assertTrue(runCatching { pdfs.pages(Uri.fromFile(damaged).toString()) }.isFailure)
            assertTrue(runCatching { pdfs.pages(Uri.fromFile(file).toString()) }.isFailure)
        } finally {
            file.delete()
            damaged.delete()
        }
    }

    /** What the reader said last, for the message when a test fails. */
    private var raw = ""

    /** ML Kit does not see the line to be filled in, and reads a table one column after the other. */
    @Test
    fun blanksTablesAndColumnsSurviveAPhoneHeldAtAnAngle() = runBlocking {
        val reader = MlKitOcrTextExtractor()
        suspend fun read(angle: Float, vararg rows: List<Pair<Float, String>>): Map<String, List<Pair<String, String>>> {
            val photo = Bitmap.createBitmap(1300, 1000, Bitmap.Config.ARGB_8888)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 38f }
            Canvas(photo).apply {
                drawColor(AndroidColor.WHITE)
                rotate(angle, 650f, 500f)
                rows.forEachIndexed { i, row -> row.forEach { (left, text) -> drawText(text, left, 250f + i * 80f, ink) } }
            }
            val pieces = reader.findLines(photo)
            raw = pieces.joinToString("\n")
            val lesson = LessonSorter.sort(listOf(OcrLines.text(pieces, NormalizedCropRect.FULL)))
            return lesson.groups.associate { group -> group.kind to LessonSorter.items(group.kind, group.lines).map { it.prompt to it.answer } }
        }
        fun line(text: String) = listOf(100f to text)
        for (angle in listOf(0f, 3f, -4f)) {
            val english = read(
                angle, line("Fill in the blanks."), line("1. The tree gives us ________ in winter."), line("2. ________ is the king of the jungle."), line("3. We ______ water every day. (drink)"),
                line("Word meanings"), listOf(100f to "brave", 500f to "not afraid of anything"), listOf(100f to "shelter", 500f to "the place to stay safe"),
            )
            assertSame(
                angle,
                listOf("The tree gives us ____ in winter." to "", "____ is the king of the jungle." to "", "We ____ water every day." to "drink"),
                english[StudyQuestionType.FILL_BLANK.name],
            )
            assertSame(angle, listOf("brave" to "not afraid of anything", "shelter" to "the place to stay safe"), english[StudyQuestionType.WORD_MEANING.name])
            val hindi = read(angle, line("रिक्त स्थान भरो"), line("1. पेड़ हमें ________ देता है।"), line("2. हम पानी ________ हैं। (पीते)"))
            assertSame(angle, listOf("पेड़ हमें ____ देता है।" to "", "हम पानी ____ हैं।" to "पीते"), hindi[StudyQuestionType.FILL_BLANK.name])
        }
    }

    /** ML Kit misreads a letter now and then ("givesS", "पार्नी"). These tests are about what belongs together, so one word may differ. */
    private fun assertSame(angle: Float, expected: List<Pair<String, String>>, actual: List<Pair<String, String>>?) {
        fun words(items: List<Pair<String, String>>) = items.map { (prompt, answer) -> prompt.split(' ') to answer }
        val isSame = actual?.size == expected.size && words(expected).zip(words(actual)).all { (one, other) ->
            one.second == other.second && one.first.size == other.first.size && one.first.zip(other.first).count { (a, b) -> a != b } <= 1 &&
                one.first.indexOf("____") == other.first.indexOf("____")
        }
        assertTrue("angle $angle: expected $expected but was $actual from\n$raw", isSame)
    }
}
