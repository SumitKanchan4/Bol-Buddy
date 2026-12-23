package com.bolbuddy.ui.ocr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.bolbuddy.ocr.DisplayImageBounds
import com.bolbuddy.ocr.ImageCropMath
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrLineCandidate
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlin.math.hypot

private enum class DragMode {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE,
}

/**
 * Multi-page offline OCR scanner supporting draggable crop selection, 90-degree rotation,
 * synced bounding-box + checklist line selection, and adding extra pages from Camera or Gallery.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropOcrScreen(
    uiState: PoemScanUiState,
    previewState: ActivePagePreviewState,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (String) -> Unit,
    onMoveActivePage: (Int) -> Unit,
    onAddFromCamera: () -> Unit,
    onAddFromGallery: () -> Unit,
    onToggleCropMode: () -> Unit,
    onUpdateCropRect: (NormalizedCropRect) -> Unit,
    onRescanActivePage: (NormalizedCropRect?) -> Unit,
    onRotateActivePage: () -> Unit,
    onTapImagePoint: (Float, Float) -> Unit,
    onToggleLine: (String) -> Unit,
    onSelectAllLines: (Boolean) -> Unit,
    onProceedToReview: () -> Unit,
    onManualEntryFallback: () -> Unit,
    onBack: () -> Unit,
    isStudyScanMode: Boolean = false,
    onSelectScanMode: ((Boolean) -> Unit)? = null,
) {
    val activePage = uiState.activePage
    val totalSelected = uiState.totalSelectedLines

    BackHandler {
        if (activePage?.isCropMode == true) {
            onToggleCropMode()
        } else {
            onBack()
        }
    }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    val suffix = if (uiState.pages.size > 1) " (${uiState.pages.size} pages)" else ""
                    val prefix = if (isStudyScanMode) "Scan Study Page" else "Scan Poem"
                    Text("$prefix$suffix")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = onManualEntryFallback,
                        modifier = Modifier.testTag("scan_manual_fallback_btn"),
                    ) {
                        Text("Manual")
                    }
                },
            )
        },
        bottomBar = {
            if (activePage != null) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp,
                    color = Color.White,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (totalSelected > 0) {
                                "Selected $totalSelected line(s) across ${uiState.pages.size} page(s)"
                            } else {
                                "Select at least 1 line or add another page"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                        if (onSelectScanMode != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = !isStudyScanMode,
                                    onClick = { onSelectScanMode(false) },
                                    label = { Text("Poem") },
                                    modifier = Modifier.testTag("scan_mode_poem_chip"),
                                )
                                FilterChip(
                                    selected = isStudyScanMode,
                                    onClick = { onSelectScanMode(true) },
                                    label = { Text("Q&A / Blanks / Meanings") },
                                    modifier = Modifier.testTag("scan_mode_study_chip"),
                                )
                            }
                        }
                        Button(
                            onClick = onProceedToReview,
                            enabled = totalSelected > 0 && !uiState.isAnyPageScanning,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("proceed_to_review_btn"),
                        ) {
                            Text(
                                if (uiState.isAnyPageScanning) {
                                    "Scanning Pages..."
                                } else {
                                    val noun = if (totalSelected == 1) "Line" else "Lines"
                                    "Use $totalSelected $noun → Review"
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (activePage == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("No pages added yet.", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onAddFromCamera, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Take Photo")
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onAddFromGallery, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick from Gallery")
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onManualEntryFallback) {
                    Text("Enter / Paste Text Manually")
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            // Multi-page strip + Add Page actions
            PageStripRow(
                pages = uiState.pages,
                activeIndex = uiState.activePageIndex,
                onSelectPage = onSelectPage,
                onRemovePage = onRemovePage,
                onMoveActivePage = onMoveActivePage,
                onAddFromCamera = onAddFromCamera,
                onAddFromGallery = onAddFromGallery,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Image preview + either Crop box overlay OR interactive line highlight boxes
            BoxWithConstraints(
                modifier = Modifier
                    .weight(0.46f)
                    .fillMaxWidth()
                    .background(Color(0xFF111827), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val activeBitmap = if (previewState.pageId == activePage.pageId) {
                    previewState.image?.bitmap
                } else {
                    null
                }
                when {
                    previewState.isLoading && previewState.pageId == activePage.pageId -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                    activePage.loadError != null || (previewState.loadError != null && previewState.pageId == activePage.pageId) -> {
                        val errMsg = activePage.loadError ?: previewState.loadError ?: "Unable to open image"
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = errMsg,
                                color = Color(0xFFFCA5A5),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("scan_load_error"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onRescanActivePage(null) }) {
                                    Text("Retry", color = Color.White)
                                }
                                if (uiState.pages.size > 1) {
                                    OutlinedButton(onClick = { onRemovePage(activePage.pageId) }) {
                                        Text("Remove Page", color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    activeBitmap != null -> {
                        val containerWidthPx = constraints.maxWidth.toFloat()
                        val containerHeightPx = constraints.maxHeight.toFloat()
                        val fitBounds = ImageCropMath.computeFitBounds(
                            imageWidth = activeBitmap.width,
                            imageHeight = activeBitmap.height,
                            containerWidth = containerWidthPx,
                            containerHeight = containerHeightPx,
                        )
                        Box(modifier = Modifier.fillMaxSize()) {
                            Image(
                                bitmap = activeBitmap.asImageBitmap(),
                                contentDescription = "Scanned poem page ${uiState.activePageIndex + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (activePage.isCropMode) {
                                CropOverlayCanvas(
                                    pageKey = "${activePage.pageId}_${activePage.rotationDegrees}",
                                    cropRect = activePage.cropRect,
                                    fitBounds = fitBounds,
                                    onUpdateCropRect = onUpdateCropRect,
                                )
                            } else {
                                LineSelectionOverlayCanvas(
                                    pageKey = "${activePage.pageId}_${activePage.rotationDegrees}",
                                    lines = activePage.lines,
                                    fitBounds = fitBounds,
                                    onTapImagePoint = onTapImagePoint,
                                )
                            }
                        }
                    }
                    else -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Image action toolbar: Crop Area / Rotate / Rescan
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activePage.isCropMode) {
                    OutlinedButton(
                        onClick = onToggleCropMode,
                        modifier = Modifier.weight(0.9f).testTag("cancel_crop_mode_btn"),
                    ) {
                        Text("Cancel")
                    }
                    OutlinedButton(
                        onClick = { onRescanActivePage(NormalizedCropRect.FULL) },
                        enabled = !activePage.isScanning,
                        modifier = Modifier.weight(1f).testTag("scan_full_page_btn"),
                    ) {
                        Text("Full Page")
                    }
                    Button(
                        onClick = { onRescanActivePage(activePage.cropRect) },
                        enabled = !activePage.isScanning,
                        modifier = Modifier.weight(1.1f).testTag("scan_crop_area_btn"),
                    ) {
                        Text("Scan Area")
                    }
                } else {
                    OutlinedButton(
                        onClick = onToggleCropMode,
                        enabled = !activePage.isScanning && activePage.loadError == null,
                        modifier = Modifier.weight(1f).testTag("toggle_crop_mode_btn"),
                    ) {
                        Icon(Icons.Outlined.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Crop Area")
                    }
                    OutlinedButton(
                        onClick = onRotateActivePage,
                        enabled = !activePage.isScanning && activePage.loadError == null,
                        modifier = Modifier.weight(1f).testTag("rotate_page_btn"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rotate 90°")
                    }
                    if (activePage.cropRect != NormalizedCropRect.FULL) {
                        TextButton(
                            onClick = { onRescanActivePage(NormalizedCropRect.FULL) },
                            enabled = !activePage.isScanning,
                            modifier = Modifier.testTag("reset_full_scan_btn"),
                        ) {
                            Text("Full")
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Extracted lines checklist header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Page ${uiState.activePageIndex + 1} Lines (${activePage.selectedLineCount}/${activePage.lines.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (activePage.isCropMode) {
                            "Drag corners to frame the poem, then tap Scan Area."
                        } else {
                            "Uncheck lines or tap boxes on the image to exclude extra text."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
                if (activePage.lines.isNotEmpty()) {
                    Row {
                        TextButton(
                            onClick = { onSelectAllLines(true) },
                            modifier = Modifier.testTag("select_all_lines_btn"),
                        ) {
                            Text("All")
                        }
                        TextButton(
                            onClick = { onSelectAllLines(false) },
                            modifier = Modifier.testTag("unselect_all_lines_btn"),
                        ) {
                            Text("None")
                        }
                    }
                }
            }

            // Detected lines list / loading / error area
            Box(
                modifier = Modifier
                    .weight(0.54f)
                    .fillMaxWidth(),
            ) {
                when {
                    activePage.isScanning -> {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Text("Reading text from image...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    activePage.ocrError != null -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = activePage.ocrError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("scan_ocr_error"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onRescanActivePage(null) }) {
                                    Text("Re-scan")
                                }
                                OutlinedButton(onClick = onManualEntryFallback) {
                                    Text("Enter Manually")
                                }
                            }
                        }
                    }
                    activePage.lines.isEmpty() -> {
                        Text(
                            text = "No lines found yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("ocr_lines_list"),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(activePage.lines, key = { _, line -> line.id }) { idx, line ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (line.isSelected) Color.White else Color(0xFFF3F4F6),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleLine(line.id) }
                                        .testTag("ocr_line_row_$idx"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = line.isSelected,
                                            onCheckedChange = { onToggleLine(line.id) },
                                            modifier = Modifier.testTag("ocr_line_checkbox_$idx"),
                                        )
                                        Text(
                                            text = line.text,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                textDecoration = if (line.isSelected) TextDecoration.None else TextDecoration.LineThrough,
                                            ),
                                            color = if (line.isSelected) BolBuddyColors.NeutralInk else BolBuddyColors.MutedText,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageStripRow(
    pages: List<ScannedPageState>,
    activeIndex: Int,
    onSelectPage: (Int) -> Unit,
    onRemovePage: (String) -> Unit,
    onMoveActivePage: (Int) -> Unit,
    onAddFromCamera: () -> Unit,
    onAddFromGallery: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(pages, key = { _, page -> page.pageId }) { idx, page ->
                val isSelected = idx == activeIndex
                val statusSuffix = when {
                    page.isScanning -> "…"
                    page.loadError != null || page.ocrError != null -> "!"
                    else -> "(${page.selectedLineCount})"
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPage(idx) },
                    label = { Text("P${idx + 1} $statusSuffix") },
                    // Only on the open page: the small cross fills half the tab, so opening a page could delete it.
                    trailingIcon = if (pages.size > 1 && isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove page ${idx + 1}",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onRemovePage(page.pageId) }
                                    .testTag("remove_page_btn_$idx"),
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.testTag("scan_page_tab_$idx"),
                )
            }
            item(key = "add_camera") {
                AssistChip(
                    onClick = onAddFromCamera,
                    label = { Text("+ Camera") },
                    leadingIcon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("add_page_camera_chip"),
                )
            }
            item(key = "add_gallery") {
                AssistChip(
                    onClick = onAddFromGallery,
                    label = { Text("+ Gallery") },
                    leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("add_page_gallery_chip"),
                )
            }
        }
        if (pages.size > 1) {
            IconButton(
                onClick = { onMoveActivePage(-1) },
                enabled = activeIndex > 0,
                modifier = Modifier.size(32.dp).testTag("move_page_left_btn"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Move page earlier")
            }
            IconButton(
                onClick = { onMoveActivePage(+1) },
                enabled = activeIndex < pages.lastIndex,
                modifier = Modifier.size(32.dp).testTag("move_page_right_btn"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Move page later")
            }
        }
    }
}

@Composable
private fun LineSelectionOverlayCanvas(
    pageKey: String,
    lines: List<OcrLineCandidate>,
    fitBounds: DisplayImageBounds,
    onTapImagePoint: (Float, Float) -> Unit,
) {
    val latestOnTap by rememberUpdatedState(onTapImagePoint)
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(pageKey, fitBounds) {
                detectTapGestures { tap ->
                    if (fitBounds.width <= 0f || fitBounds.height <= 0f) return@detectTapGestures
                    val normX = (tap.x - fitBounds.offsetX) / fitBounds.width
                    val normY = (tap.y - fitBounds.offsetY) / fitBounds.height
                    if (normX in -0.05f..1.05f && normY in -0.05f..1.05f) {
                        latestOnTap(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
                    }
                }
            },
    ) {
        val selectedFill = Color(0xFF00C853).copy(alpha = 0.18f)
        val selectedBorder = Color(0xFF00E676)
        val unselectedFill = Color(0xFF1F2937).copy(alpha = 0.55f)
        val unselectedBorder = Color(0xFF9CA3AF).copy(alpha = 0.85f)

        lines.forEach { line ->
            val box = line.boundingBox ?: return@forEach
            val left = fitBounds.offsetX + box.left * fitBounds.width
            val top = fitBounds.offsetY + box.top * fitBounds.height
            val width = ((box.right - box.left) * fitBounds.width).coerceAtLeast(2f)
            val height = ((box.bottom - box.top) * fitBounds.height).coerceAtLeast(2f)
            drawRect(
                color = if (line.isSelected) selectedFill else unselectedFill,
                topLeft = Offset(left, top),
                size = Size(width, height),
            )
            drawRect(
                color = if (line.isSelected) selectedBorder else unselectedBorder,
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = 1.5.dp.toPx()),
            )
            if (!line.isSelected) {
                drawLine(
                    color = Color(0xFFEF4444).copy(alpha = 0.9f),
                    start = Offset(left, top + height * 0.5f),
                    end = Offset(left + width, top + height * 0.5f),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
    }
}

@Composable
private fun CropOverlayCanvas(
    pageKey: String,
    cropRect: NormalizedCropRect,
    fitBounds: DisplayImageBounds,
    onUpdateCropRect: (NormalizedCropRect) -> Unit,
) {
    val touchRadiusPx = with(LocalDensity.current) { 36.dp.toPx() }
    var activeDragMode by remember(pageKey) { mutableStateOf<DragMode?>(null) }
    val latestCropRect by rememberUpdatedState(cropRect)
    val latestOnUpdate by rememberUpdatedState(onUpdateCropRect)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(pageKey, fitBounds) {
                detectDragGestures(
                    onDragStart = { start ->
                        val rect = latestCropRect
                        val boxLeft = fitBounds.offsetX + rect.left * fitBounds.width
                        val boxTop = fitBounds.offsetY + rect.top * fitBounds.height
                        val boxRight = fitBounds.offsetX + rect.right * fitBounds.width
                        val boxBottom = fitBounds.offsetY + rect.bottom * fitBounds.height

                        val dTL = hypot(start.x - boxLeft, start.y - boxTop)
                        val dTR = hypot(start.x - boxRight, start.y - boxTop)
                        val dBL = hypot(start.x - boxLeft, start.y - boxBottom)
                        val dBR = hypot(start.x - boxRight, start.y - boxBottom)

                        activeDragMode = when {
                            dTL <= touchRadiusPx -> DragMode.TOP_LEFT
                            dTR <= touchRadiusPx -> DragMode.TOP_RIGHT
                            dBL <= touchRadiusPx -> DragMode.BOTTOM_LEFT
                            dBR <= touchRadiusPx -> DragMode.BOTTOM_RIGHT
                            start.x in boxLeft..boxRight && start.y in boxTop..boxBottom -> DragMode.MOVE
                            else -> null
                        }
                    },
                    onDragEnd = { activeDragMode = null },
                    onDragCancel = { activeDragMode = null },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val mode = activeDragMode ?: return@detectDragGestures
                        if (fitBounds.width <= 0f || fitBounds.height <= 0f) return@detectDragGestures
                        val current = latestCropRect
                        val dx = dragAmount.x / fitBounds.width
                        val dy = dragAmount.y / fitBounds.height
                        val next = when (mode) {
                            DragMode.TOP_LEFT -> current.copy(
                                left = (current.left + dx).coerceAtMost(current.right - NormalizedCropRect.MIN_FRACTION),
                                top = (current.top + dy).coerceAtMost(current.bottom - NormalizedCropRect.MIN_FRACTION),
                            ).normalized()
                            DragMode.TOP_RIGHT -> current.copy(
                                right = (current.right + dx).coerceAtLeast(current.left + NormalizedCropRect.MIN_FRACTION),
                                top = (current.top + dy).coerceAtMost(current.bottom - NormalizedCropRect.MIN_FRACTION),
                            ).normalized()
                            DragMode.BOTTOM_LEFT -> current.copy(
                                left = (current.left + dx).coerceAtMost(current.right - NormalizedCropRect.MIN_FRACTION),
                                bottom = (current.bottom + dy).coerceAtLeast(current.top + NormalizedCropRect.MIN_FRACTION),
                            ).normalized()
                            DragMode.BOTTOM_RIGHT -> current.copy(
                                right = (current.right + dx).coerceAtLeast(current.left + NormalizedCropRect.MIN_FRACTION),
                                bottom = (current.bottom + dy).coerceAtLeast(current.top + NormalizedCropRect.MIN_FRACTION),
                            ).normalized()
                            DragMode.MOVE -> current.translated(dx, dy)
                        }
                        latestOnUpdate(next)
                    },
                )
            },
    ) {
        val boxLeft = fitBounds.offsetX + cropRect.left * fitBounds.width
        val boxTop = fitBounds.offsetY + cropRect.top * fitBounds.height
        val boxW = (cropRect.right - cropRect.left) * fitBounds.width
        val boxH = (cropRect.bottom - cropRect.top) * fitBounds.height
        val boxRight = boxLeft + boxW
        val boxBottom = boxTop + boxH
        val shade = Color.Black.copy(alpha = 0.45f)

        drawRect(shade, topLeft = Offset(0f, 0f), size = Size(size.width, boxTop))
        drawRect(shade, topLeft = Offset(0f, boxBottom), size = Size(size.width, (size.height - boxBottom).coerceAtLeast(0f)))
        drawRect(shade, topLeft = Offset(0f, boxTop), size = Size(boxLeft, boxH))
        drawRect(shade, topLeft = Offset(boxRight, boxTop), size = Size((size.width - boxRight).coerceAtLeast(0f), boxH))

        val accent = Color(0xFF00C853)
        drawRect(
            color = accent,
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxW, boxH),
            style = Stroke(width = 3.dp.toPx()),
        )
        val handleR = 9.dp.toPx()
        listOf(
            Offset(boxLeft, boxTop),
            Offset(boxRight, boxTop),
            Offset(boxLeft, boxBottom),
            Offset(boxRight, boxBottom),
        ).forEach { corner ->
            drawCircle(color = accent, radius = handleR, center = corner)
            drawCircle(color = Color.White, radius = handleR * 0.55f, center = corner)
        }
    }
}
