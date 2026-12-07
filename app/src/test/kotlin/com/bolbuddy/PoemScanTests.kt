package com.bolbuddy

import com.bolbuddy.ocr.ImageCropMath
import com.bolbuddy.ocr.NormalizedBoundingBox
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrExtractionResult
import com.bolbuddy.ocr.OcrLineCandidate
import com.bolbuddy.ocr.PoemOcrTextCleaner
import com.bolbuddy.ocr.RawOcrLine
import com.bolbuddy.ui.ocr.LoadedPageImage
import com.bolbuddy.ui.ocr.PageImageProcessor
import com.bolbuddy.ui.ocr.PoemScanViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PoemScanTests {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `normalized bounding boxes map cleanly across crops and hit-test taps`() {
        val box = ImageCropMath.toNormalizedBox(
            leftPx = 100,
            topPx = 200,
            rightPx = 500,
            bottomPx = 300,
            imageWidth = 1000,
            imageHeight = 1000,
        )
        assertNotNull(box)
        assertEquals(0.1f, box!!.left, 0.001f)
        assertEquals(0.2f, box.top, 0.001f)
        assertEquals(0.5f, box.right, 0.001f)
        assertEquals(0.3f, box.bottom, 0.001f)

        assertNull(ImageCropMath.toNormalizedBox(0, 0, 10, 10, 0, 100))

        val crop = NormalizedCropRect(left = 0.2f, top = 0.2f, right = 0.8f, bottom = 0.8f)
        val mapped = ImageCropMath.mapCropBoxToPageBox(
            boxInCrop = NormalizedBoundingBox(0.5f, 0.5f, 1.0f, 1.0f),
            cropRect = crop,
        )
        assertEquals(0.5f, mapped.left, 0.001f)
        assertEquals(0.5f, mapped.top, 0.001f)
        assertEquals(0.8f, mapped.right, 0.001f)
        assertEquals(0.8f, mapped.bottom, 0.001f)

        val candidates = listOf(
            OcrLineCandidate("l0", "Line 1", NormalizedBoundingBox(0.1f, 0.1f, 0.8f, 0.2f)),
            OcrLineCandidate("l1", "Line 2", NormalizedBoundingBox(0.1f, 0.25f, 0.8f, 0.35f)),
        )
        assertEquals("l0", PoemOcrTextCleaner.findLineAtNormalizedPoint(candidates, 0.4f, 0.15f)?.id)
        assertEquals("l1", PoemOcrTextCleaner.findLineAtNormalizedPoint(candidates, 0.4f, 0.30f)?.id)
        assertNull(PoemOcrTextCleaner.findLineAtNormalizedPoint(candidates, 0.95f, 0.95f))
    }

    @Test
    fun `cleaner builds line candidates and merges multi-page selections with language re-detection`() {
        val result = PoemOcrTextCleaner.chooseBestOcrResult(
            latinText = "Unit 3\nGood books are friendly things",
            devanagariText = "Unit 3",
            latinLines = listOf(
                RawOcrLine("  Unit   3 ", 10, 10, 100, 40),
                RawOcrLine("Good books are friendly things", 10, 50, 400, 90),
            ),
            devanagariLines = emptyList(),
            imageWidth = 500,
            imageHeight = 500,
        )
        assertEquals(2, result.lines.size)
        assertEquals("Unit 3", result.lines[0].text)
        assertNotNull(result.lines[0].boundingBox)

        // Page 1 has an English header (unselected) + Hindi line; Page 2 has second Hindi line
        val page1 = listOf(
            OcrLineCandidate("p1_0", "Chapter 1", isSelected = false),
            OcrLineCandidate("p1_1", "मछली जल की रानी है", isSelected = true),
        )
        val page2 = listOf(
            OcrLineCandidate("p2_0", "जीवन उसका पानी है", isSelected = true),
            OcrLineCandidate("p2_1", "Page 14", isSelected = false),
        )
        val merged = PoemOcrTextCleaner.mergeSelectedPageLines(listOf(page1, page2))
        assertEquals(2, merged.selectedLineCount)
        assertEquals("मछली जल की रानी है\nजीवन उसका पानी है", merged.bodyText)
        assertEquals("मछली जल की रानी है", merged.suggestedTitle)
        assertEquals("hi", merged.detectedLanguageTag)
    }

    @Test
    fun `scan viewmodel handles multi-page flow, line toggling, crop rescan, rotation, and reorder`() = runTest {
        val processor = FakePageImageProcessor(
            resultsByKey = mapOf(
                "file:///p1.jpg|rot=0|full" to OcrExtractionResult(
                    rawText = "QR123\nGood books are friendly things to own.\nIf you are busy they will wait.",
                    cleanedBody = "QR123\nGood books are friendly things to own.\nIf you are busy they will wait.",
                    detectedLanguageTag = "en",
                    suggestedTitle = "QR123",
                    lines = listOf(
                        OcrLineCandidate("0", "QR123", NormalizedBoundingBox(0.8f, 0.1f, 0.95f, 0.2f)),
                        OcrLineCandidate("1", "Good books are friendly things to own.", NormalizedBoundingBox(0.1f, 0.2f, 0.7f, 0.3f)),
                        OcrLineCandidate("2", "If you are busy they will wait.", NormalizedBoundingBox(0.1f, 0.35f, 0.7f, 0.45f)),
                    ),
                ),
                "file:///p2.jpg|rot=0|full" to OcrExtractionResult(
                    rawText = "They stand together row by row.",
                    cleanedBody = "They stand together row by row.",
                    detectedLanguageTag = "en",
                    suggestedTitle = "They stand together row by row",
                    lines = listOf(
                        OcrLineCandidate("0", "They stand together row by row.", NormalizedBoundingBox(0.1f, 0.2f, 0.7f, 0.3f)),
                    ),
                ),
                "file:///p2.jpg|rot=90|full" to OcrExtractionResult(
                    rawText = "They stand together row by row.\nUpon the low shelf or the high.",
                    cleanedBody = "They stand together row by row.\nUpon the low shelf or the high.",
                    detectedLanguageTag = "en",
                    suggestedTitle = "They stand together row by row",
                    lines = listOf(
                        OcrLineCandidate("0", "They stand together row by row.", NormalizedBoundingBox(0.1f, 0.2f, 0.7f, 0.3f)),
                        OcrLineCandidate("1", "Upon the low shelf or the high.", NormalizedBoundingBox(0.1f, 0.35f, 0.7f, 0.45f)),
                    ),
                ),
                "file:///p1.jpg|rot=0|crop" to OcrExtractionResult(
                    rawText = "Good books are friendly things to own.",
                    cleanedBody = "Good books are friendly things to own.",
                    detectedLanguageTag = "en",
                    suggestedTitle = "Good books are friendly things to own",
                    lines = listOf(
                        OcrLineCandidate("0", "Good books are friendly things to own.", NormalizedBoundingBox(0.0f, 0.0f, 1.0f, 0.5f)),
                    ),
                ),
            ),
        )

        val vm = PoemScanViewModel(processor)
        vm.startSessionWithPages(listOf("file:///p1.jpg"), "CAMERA")
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.pages.size)
        assertEquals(3, vm.uiState.value.activePage?.lines?.size)

        // Tap QR123 bounding box on image to unselect it
        assertTrue(vm.toggleLineAtPoint(0.85f, 0.15f))
        assertEquals(2, vm.uiState.value.totalSelectedLines)
        assertEquals("Good books are friendly things to own", vm.uiState.value.mergedSelection.suggestedTitle)

        // Append Page 2 and switch back to Page 1 -> Page 1 unselection must persist
        vm.appendPages(listOf("file:///p2.jpg"), "CAMERA")
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.pages.size)
        assertEquals(1, vm.uiState.value.activePageIndex)
        assertEquals(3, vm.uiState.value.totalSelectedLines)

        // Rotate Page 2 -> rescans with rot=90
        vm.rotateActivePage90()
        advanceUntilIdle()
        assertEquals(90, vm.uiState.value.activePage?.rotationDegrees)
        assertEquals(4, vm.uiState.value.totalSelectedLines)

        // Move Page 2 before Page 1 -> merged order updates
        vm.moveActivePage(-1)
        assertEquals(0, vm.uiState.value.activePageIndex)
        assertTrue(vm.uiState.value.mergedSelection.bodyText.startsWith("They stand together"))

        // Select All / None on active page
        vm.setAllLinesSelectedOnActivePage(false)
        assertEquals(0, vm.uiState.value.activePage?.selectedLineCount)
        vm.setAllLinesSelectedOnActivePage(true)
        assertEquals(2, vm.uiState.value.activePage?.selectedLineCount)

        // Switch to Page 1 (now index 1), crop and rescan -> bounding box remaps inside crop
        vm.selectPage(1)
        advanceUntilIdle()
        vm.toggleCropMode()
        assertTrue(vm.uiState.value.activePage?.isCropMode == true)
        vm.rescanActivePage(NormalizedCropRect(0.1f, 0.2f, 0.8f, 0.6f))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.activePage?.isCropMode == true)
        val remappedBox = vm.uiState.value.activePage?.lines?.single()?.boundingBox
        assertNotNull(remappedBox)
        assertEquals(0.1f, remappedBox!!.left, 0.001f)
        assertEquals(0.2f, remappedBox.top, 0.001f)

        // Remove active page
        val removeId = vm.uiState.value.activePage!!.pageId
        vm.removePage(removeId)
        assertEquals(1, vm.uiState.value.pages.size)
    }

    @Test
    fun `scan viewmodel surfaces decode and ocr errors cleanly instead of silent failure`() = runTest {
        val decodeFailProcessor = FakePageImageProcessor(
            decodeError = IOException("Unable to read selected image"),
        )
        val vmDecodeFail = PoemScanViewModel(decodeFailProcessor)
        vmDecodeFail.startSessionWithPages(listOf("file:///bad.jpg"), "CAMERA")
        advanceUntilIdle()
        assertEquals("Unable to read selected image", vmDecodeFail.uiState.value.activePage?.loadError)
        assertFalse(vmDecodeFail.uiState.value.activePage?.isScanning == true)

        val ocrFailProcessor = FakePageImageProcessor(
            ocrError = IllegalStateException("ML Kit pipeline error"),
        )
        val vmOcrFail = PoemScanViewModel(ocrFailProcessor)
        vmOcrFail.startSessionWithPages(listOf("file:///good.jpg"), "CAMERA")
        advanceUntilIdle()
        assertEquals("ML Kit pipeline error", vmOcrFail.uiState.value.activePage?.ocrError)
        assertEquals(0, vmOcrFail.uiState.value.totalSelectedLines)

        val emptyOcrProcessor = FakePageImageProcessor(
            resultsByKey = mapOf(
                "file:///blank.jpg|rot=0|full" to OcrExtractionResult("", "", "en", "", emptyList()),
            ),
        )
        val vmEmpty = PoemScanViewModel(emptyOcrProcessor)
        vmEmpty.startSessionWithPages(listOf("file:///blank.jpg"), "CAMERA")
        advanceUntilIdle()
        assertTrue(vmEmpty.uiState.value.activePage?.ocrError?.contains("No poem text") == true)
    }

    private class FakePageImageProcessor(
        private val resultsByKey: Map<String, OcrExtractionResult> = emptyMap(),
        private val decodeError: Throwable? = null,
        private val ocrError: Throwable? = null,
    ) : PageImageProcessor {
        private data class FakeImageMeta(
            val uriString: String,
            val rotation: Int,
            val isCropped: Boolean,
        )

        private val metaByWidth = mutableMapOf<Int, FakeImageMeta>()
        private var nextKeyWidth = 1000

        override suspend fun decodePage(uriString: String, rotationDegrees: Int): LoadedPageImage {
            decodeError?.let { throw it }
            val key = nextKeyWidth++
            metaByWidth[key] = FakeImageMeta(uriString, rotationDegrees, isCropped = false)
            return LoadedPageImage(width = key, height = 1200, bitmap = null)
        }

        override fun cropForOcr(image: LoadedPageImage, cropRect: NormalizedCropRect): LoadedPageImage {
            val orig = metaByWidth[image.width]!!
            if (cropRect == NormalizedCropRect.FULL) return image
            val key = nextKeyWidth++
            metaByWidth[key] = orig.copy(isCropped = true)
            return LoadedPageImage(width = key, height = 600, bitmap = null)
        }

        override suspend fun extractText(image: LoadedPageImage): OcrExtractionResult {
            ocrError?.let { throw it }
            val meta = metaByWidth[image.width]!!
            val lookup = "${meta.uriString}|rot=${meta.rotation}|${if (meta.isCropped) "crop" else "full"}"
            return resultsByKey[lookup] ?: OcrExtractionResult("", "", "en", "", emptyList())
        }
    }
}
