package com.bolbuddy.ui.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.ocr.BitmapLoader
import com.bolbuddy.ocr.MergedOcrSelection
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrExtractionResult
import com.bolbuddy.ocr.OcrLineCandidate
import com.bolbuddy.ocr.OcrTextExtractor
import com.bolbuddy.ocr.PoemOcrTextCleaner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Decoded upright image wrapper decoupling [PoemScanViewModel] from Android [Bitmap] factories in JVM tests.
 */
data class LoadedPageImage(
    val width: Int,
    val height: Int,
    val bitmap: Bitmap? = null,
)

/**
 * Abstraction for decoding, cropping, and running offline OCR on a scanned page image.
 */
interface PageImageProcessor {
    suspend fun decodePage(uriString: String, rotationDegrees: Int): LoadedPageImage
    fun cropForOcr(image: LoadedPageImage, cropRect: NormalizedCropRect): LoadedPageImage
    suspend fun extractText(image: LoadedPageImage): OcrExtractionResult
    fun releaseTemp(image: LoadedPageImage) {}
}

/**
 * Production [PageImageProcessor] backed by [BitmapLoader] and [OcrTextExtractor].
 */
class AndroidPageImageProcessor(
    context: Context,
    private val ocrExtractor: OcrTextExtractor,
) : PageImageProcessor {
    private val appContext = context.applicationContext

    override suspend fun decodePage(uriString: String, rotationDegrees: Int): LoadedPageImage {
        val uri = Uri.parse(uriString)
        val bitmap = BitmapLoader.decodeBitmapForOcr(
            context = appContext,
            uri = uri,
            extraRotationDegrees = rotationDegrees,
        )
        return LoadedPageImage(width = bitmap.width, height = bitmap.height, bitmap = bitmap)
    }

    override fun cropForOcr(image: LoadedPageImage, cropRect: NormalizedCropRect): LoadedPageImage {
        val source = image.bitmap ?: error("Missing decoded bitmap")
        if (cropRect == NormalizedCropRect.FULL) return image
        val cropped = BitmapLoader.cropBitmap(source, cropRect)
        return LoadedPageImage(width = cropped.width, height = cropped.height, bitmap = cropped)
    }

    override suspend fun extractText(image: LoadedPageImage): OcrExtractionResult {
        val bitmap = image.bitmap ?: error("Missing decoded bitmap")
        return ocrExtractor.extractText(bitmap)
    }

    override fun releaseTemp(image: LoadedPageImage) {
        image.bitmap?.let { bmp ->
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }
}

/**
 * Per-page state in a multi-page poem scan session.
 */
data class ScannedPageState(
    val pageId: String,
    val imageUriString: String,
    val sourceType: String,
    val cropRect: NormalizedCropRect = NormalizedCropRect.FULL,
    val rotationDegrees: Int = 0,
    val isCropMode: Boolean = false,
    val isScanning: Boolean = false,
    val hasScanned: Boolean = false,
    val loadError: String? = null,
    val ocrError: String? = null,
    val lines: List<OcrLineCandidate> = emptyList(),
) {
    val selectedLineCount: Int get() = lines.count { it.isSelected }
}

/**
 * Display state for the currently focused page's decoded bitmap so inactive pages don't hold full bitmaps in RAM.
 */
data class ActivePagePreviewState(
    val pageId: String? = null,
    val rotationDegrees: Int = 0,
    val isLoading: Boolean = false,
    val image: LoadedPageImage? = null,
    val loadError: String? = null,
)

/**
 * Complete UI state for the multi-page crop and line-selection poem scanner.
 */
data class PoemScanUiState(
    val pages: List<ScannedPageState> = emptyList(),
    val activePageIndex: Int = 0,
) {
    val activePage: ScannedPageState? get() = pages.getOrNull(activePageIndex)
    val mergedSelection: MergedOcrSelection
        get() = PoemOcrTextCleaner.mergeSelectedPageLines(pages.map { it.lines })
    val totalSelectedLines: Int get() = mergedSelection.selectedLineCount
    val isAnyPageScanning: Boolean get() = pages.any { it.isScanning }
}

/**
 * Coordinates multi-page poem scanning, crop/rotation adjustments, and interactive line selection.
 */
class PoemScanViewModel(
    private val imageProcessor: PageImageProcessor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PoemScanUiState())
    val uiState: StateFlow<PoemScanUiState> = _uiState.asStateFlow()

    private val _previewState = MutableStateFlow(ActivePagePreviewState())
    val previewState: StateFlow<ActivePagePreviewState> = _previewState.asStateFlow()

    private var pageCounter = 0L
    private var previewJob: Job? = null
    private val scanJobs = mutableMapOf<String, Job>()

    /** Replaces any previous scan session with a fresh batch of captured/picked/shared page URIs and scans them. */
    fun startSessionWithPages(uriStrings: List<String>, sourceType: String) {
        cancelAllWork()
        _previewState.value = ActivePagePreviewState()
        _uiState.value = PoemScanUiState()
        if (uriStrings.isEmpty()) return
        appendPagesInternal(uriStrings, sourceType, selectFirstAdded = true)
    }

    /** Appends one or more page URIs to the current scan session and focuses the first newly added page. */
    fun appendPages(uriStrings: List<String>, sourceType: String) {
        if (uriStrings.isEmpty()) return
        appendPagesInternal(uriStrings, sourceType, selectFirstAdded = true)
    }

    /** Clears all pages and cancels active background decode/OCR jobs. */
    fun clearSession() {
        cancelAllWork()
        _previewState.value = ActivePagePreviewState()
        _uiState.value = PoemScanUiState()
    }

    /** Switches the active page tab and loads its preview bitmap (preserving any existing line selections). */
    fun selectPage(index: Int) {
        val pages = _uiState.value.pages
        if (index !in pages.indices || index == _uiState.value.activePageIndex) return
        _uiState.update { it.copy(activePageIndex = index) }
        val target = _uiState.value.pages[index]
        ensureActivePreviewLoaded(target, triggerScanIfPending = !target.hasScanned && !target.isScanning)
    }

    /** Removes a page from the session and keeps [activePageIndex] valid. */
    fun removePage(pageId: String) {
        scanJobs.remove(pageId)?.cancel()
        val oldPages = _uiState.value.pages
        val idx = oldPages.indexOfFirst { it.pageId == pageId }
        if (idx < 0) return
        val updated = oldPages.filterNot { it.pageId == pageId }
        val nextIndex = if (updated.isEmpty()) 0 else _uiState.value.activePageIndex.coerceIn(0, updated.lastIndex)
        _uiState.value = PoemScanUiState(pages = updated, activePageIndex = nextIndex)
        val active = updated.getOrNull(nextIndex)
        if (active != null) {
            ensureActivePreviewLoaded(active, triggerScanIfPending = !active.hasScanned && !active.isScanning)
        } else {
            previewJob?.cancel()
            _previewState.value = ActivePagePreviewState()
        }
    }

    /** Moves the currently active page one slot earlier (`delta = -1`) or later (`delta = +1`). */
    fun moveActivePage(delta: Int) {
        val current = _uiState.value
        val fromIdx = current.activePageIndex
        val toIdx = fromIdx + delta
        if (fromIdx !in current.pages.indices || toIdx !in current.pages.indices) return
        val mutable = current.pages.toMutableList()
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        _uiState.value = current.copy(pages = mutable, activePageIndex = toIdx)
    }

    /** Toggles between interactive line-selection overlay mode and draggable rectangle crop mode. */
    fun toggleCropMode() {
        val active = _uiState.value.activePage ?: return
        val enteringCrop = !active.isCropMode
        val nextRect = if (enteringCrop && active.cropRect == NormalizedCropRect.FULL) {
            NormalizedCropRect()
        } else {
            active.cropRect
        }
        updatePage(active.pageId) {
            it.copy(isCropMode = enteringCrop, cropRect = nextRect)
        }
    }

    /** Updates the active page's normalized crop rectangle while dragging handles. */
    fun updateActiveCropRect(rect: NormalizedCropRect) {
        val active = _uiState.value.activePage ?: return
        updatePage(active.pageId) { it.copy(cropRect = rect.normalized()) }
    }

    /** Rotates the active page 90 degrees clockwise, resets its crop rect, and re-runs OCR. */
    fun rotateActivePage90() {
        val active = _uiState.value.activePage ?: return
        val nextRotation = (active.rotationDegrees + 90) % 360
        scanJobs.remove(active.pageId)?.cancel()
        updatePage(active.pageId) {
            it.copy(
                rotationDegrees = nextRotation,
                cropRect = NormalizedCropRect.FULL,
                isCropMode = false,
                hasScanned = false,
                isScanning = false,
                loadError = null,
                ocrError = null,
            )
        }
        val refreshed = _uiState.value.pages.firstOrNull { it.pageId == active.pageId } ?: return
        ensureActivePreviewLoaded(refreshed, triggerScanIfPending = true)
    }

    /** Scans the active page using either [cropRectOverride] or its current [ScannedPageState.cropRect]. */
    fun rescanActivePage(cropRectOverride: NormalizedCropRect? = null) {
        val active = _uiState.value.activePage ?: return
        val targetRect = (cropRectOverride ?: active.cropRect).normalized()
        updatePage(active.pageId) {
            it.copy(
                cropRect = targetRect,
                isCropMode = false,
                loadError = null,
                ocrError = null,
            )
        }
        val currentPreview = _previewState.value
        val activeBitmap = if (
            currentPreview.pageId == active.pageId &&
            currentPreview.rotationDegrees == active.rotationDegrees &&
            currentPreview.image != null
        ) {
            currentPreview.image
        } else {
            null
        }
        if (activeBitmap != null) {
            launchOcrForPage(active.pageId, activeBitmap, targetRect)
        } else {
            val refreshed = _uiState.value.pages.firstOrNull { it.pageId == active.pageId } ?: return
            ensureActivePreviewLoaded(refreshed, triggerScanIfPending = true)
        }
    }

    /** Toggles whether a specific recognized line on the active page is included. */
    fun toggleLineSelection(lineId: String) {
        val active = _uiState.value.activePage ?: return
        updatePage(active.pageId) { page ->
            page.copy(
                lines = page.lines.map { line ->
                    if (line.id == lineId) line.copy(isSelected = !line.isSelected) else line
                },
            )
        }
    }

    /** Toggles the recognized line matching normalized image tap point `([normX], [normY])`. */
    fun toggleLineAtPoint(normX: Float, normY: Float): Boolean {
        val active = _uiState.value.activePage ?: return false
        val hit = PoemOcrTextCleaner.findLineAtNormalizedPoint(active.lines, normX, normY) ?: return false
        toggleLineSelection(hit.id)
        return true
    }

    /** Selects or unselects every detected line on the active page. */
    fun setAllLinesSelectedOnActivePage(selected: Boolean) {
        val active = _uiState.value.activePage ?: return
        updatePage(active.pageId) { page ->
            page.copy(lines = page.lines.map { it.copy(isSelected = selected) })
        }
    }

    private fun appendPagesInternal(
        uriStrings: List<String>,
        sourceType: String,
        selectFirstAdded: Boolean,
    ) {
        val startInsertIndex = _uiState.value.pages.size
        val addedPages = uriStrings.map { uri ->
            pageCounter += 1
            ScannedPageState(
                pageId = "page_$pageCounter",
                imageUriString = uri,
                sourceType = sourceType,
                isScanning = true,
            )
        }
        _uiState.update { current ->
            val combined = current.pages + addedPages
            val nextIdx = if (selectFirstAdded) startInsertIndex else current.activePageIndex
            current.copy(
                pages = combined,
                activePageIndex = nextIdx.coerceIn(0, combined.lastIndex),
            )
        }

        val activePageId = _uiState.value.activePage?.pageId
        addedPages.forEach { page ->
            if (page.pageId == activePageId) {
                ensureActivePreviewLoaded(page, triggerScanIfPending = true)
            } else {
                launchHeadlessBackgroundScan(page)
            }
        }
    }

    private fun ensureActivePreviewLoaded(
        page: ScannedPageState,
        triggerScanIfPending: Boolean,
    ) {
        val currentPreview = _previewState.value
        val alreadyLoaded = currentPreview.pageId == page.pageId &&
            currentPreview.rotationDegrees == page.rotationDegrees &&
            currentPreview.image != null
        if (alreadyLoaded) {
            if (triggerScanIfPending) {
                launchOcrForPage(page.pageId, currentPreview.image!!, page.cropRect)
            }
            return
        }

        previewJob?.cancel()
        _previewState.value = ActivePagePreviewState(
            pageId = page.pageId,
            rotationDegrees = page.rotationDegrees,
            isLoading = true,
            image = null,
            loadError = null,
        )
        previewJob = viewModelScope.launch {
            runCatching {
                imageProcessor.decodePage(page.imageUriString, page.rotationDegrees)
            }.onSuccess { loadedImage ->
                if (_uiState.value.activePage?.pageId != page.pageId) return@onSuccess
                _previewState.value = ActivePagePreviewState(
                    pageId = page.pageId,
                    rotationDegrees = page.rotationDegrees,
                    isLoading = false,
                    image = loadedImage,
                    loadError = null,
                )
                updatePage(page.pageId) { it.copy(loadError = null) }
                if (triggerScanIfPending) {
                    val latestPage = _uiState.value.pages.firstOrNull { it.pageId == page.pageId }
                        ?: return@onSuccess
                    launchOcrForPage(page.pageId, loadedImage, latestPage.cropRect)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val message = err.message ?: "Could not open the selected photo."
                if (_uiState.value.activePage?.pageId == page.pageId) {
                    _previewState.value = ActivePagePreviewState(
                        pageId = page.pageId,
                        rotationDegrees = page.rotationDegrees,
                        isLoading = false,
                        image = null,
                        loadError = message,
                    )
                }
                updatePage(page.pageId) {
                    it.copy(
                        isScanning = false,
                        hasScanned = true,
                        loadError = message,
                    )
                }
            }
        }
    }

    private fun launchHeadlessBackgroundScan(page: ScannedPageState) {
        scanJobs.remove(page.pageId)?.cancel()
        updatePage(page.pageId) { it.copy(isScanning = true, loadError = null, ocrError = null) }
        scanJobs[page.pageId] = viewModelScope.launch {
            var decoded: LoadedPageImage? = null
            var cropped: LoadedPageImage? = null
            try {
                decoded = imageProcessor.decodePage(page.imageUriString, page.rotationDegrees)
                val latest = _uiState.value.pages.firstOrNull { it.pageId == page.pageId } ?: return@launch
                cropped = if (latest.cropRect == NormalizedCropRect.FULL) {
                    decoded
                } else {
                    imageProcessor.cropForOcr(decoded, latest.cropRect)
                }
                val result = imageProcessor.extractText(cropped)
                applyOcrResult(page.pageId, latest.cropRect, result)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                val message = err.message ?: "Text scan failed. Please try again or enter manually."
                updatePage(page.pageId) {
                    it.copy(
                        isScanning = false,
                        hasScanned = true,
                        ocrError = message,
                    )
                }
            } finally {
                if (cropped != null && cropped !== decoded) {
                    imageProcessor.releaseTemp(cropped)
                }
                if (decoded != null) {
                    imageProcessor.releaseTemp(decoded)
                }
            }
        }
    }

    private fun launchOcrForPage(
        pageId: String,
        fullImage: LoadedPageImage,
        cropRect: NormalizedCropRect,
    ) {
        scanJobs.remove(pageId)?.cancel()
        updatePage(pageId) { it.copy(isScanning = true, ocrError = null) }
        scanJobs[pageId] = viewModelScope.launch {
            var cropped: LoadedPageImage? = null
            try {
                cropped = if (cropRect == NormalizedCropRect.FULL) {
                    fullImage
                } else {
                    imageProcessor.cropForOcr(fullImage, cropRect)
                }
                val result = imageProcessor.extractText(cropped)
                applyOcrResult(pageId, cropRect, result)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                val message = err.message ?: "Text scan failed. Please try again or enter manually."
                updatePage(pageId) {
                    it.copy(
                        isScanning = false,
                        hasScanned = true,
                        ocrError = message,
                    )
                }
            } finally {
                if (cropped != null && cropped !== fullImage) {
                    imageProcessor.releaseTemp(cropped)
                }
            }
        }
    }

    private fun applyOcrResult(
        pageId: String,
        cropRect: NormalizedCropRect,
        result: OcrExtractionResult,
    ) {
        val remappedLines = PoemOcrTextCleaner.remapLinesToPage(
            lines = result.lines,
            cropRect = cropRect,
            pageIdPrefix = pageId,
        )
        val emptyMsg = if (remappedLines.isEmpty()) {
            "No poem text detected here. Try rotating, adjusting Crop Area, or enter manually."
        } else {
            null
        }
        updatePage(pageId) { page ->
            page.copy(
                isScanning = false,
                hasScanned = true,
                loadError = null,
                ocrError = emptyMsg,
                lines = remappedLines,
            )
        }
    }

    private inline fun updatePage(pageId: String, transform: (ScannedPageState) -> ScannedPageState) {
        _uiState.update { state ->
            state.copy(
                pages = state.pages.map { page ->
                    if (page.pageId == pageId) transform(page) else page
                },
            )
        }
    }

    private fun cancelAllWork() {
        previewJob?.cancel()
        previewJob = null
        scanJobs.values.forEach { it.cancel() }
        scanJobs.clear()
    }

    override fun onCleared() {
        cancelAllWork()
        super.onCleared()
    }

    class Factory(
        private val imageProcessor: PageImageProcessor,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PoemScanViewModel(imageProcessor = imageProcessor) as T
    }
}
