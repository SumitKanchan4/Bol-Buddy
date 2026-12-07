package com.bolbuddy.ocr

import com.bolbuddy.core.domain.PoemTextNormalizer

/**
 * Single recognized line from a scanned page with optional normalized full-page bounding box and selection flag.
 */
data class OcrLineCandidate(
    val id: String,
    val text: String,
    val boundingBox: NormalizedBoundingBox? = null,
    val isSelected: Boolean = true,
)

/**
 * Raw pixel-space line observation produced by an OCR engine before cleanup and normalization.
 */
data class RawOcrLine(
    val text: String,
    val leftPx: Int = 0,
    val topPx: Int = 0,
    val rightPx: Int = 0,
    val bottomPx: Int = 0,
)

/**
 * Combined poem text and auto-detected metadata built from user-selected lines across one or more pages.
 */
data class MergedOcrSelection(
    val bodyText: String,
    val suggestedTitle: String,
    val detectedLanguageTag: String,
    val selectedLineCount: Int,
)

/**
 * Result of running offline OCR across Latin and Devanagari recognizers and normalizing lines for poem review.
 */
data class OcrExtractionResult(
    val rawText: String,
    val cleanedBody: String,
    val detectedLanguageTag: String,
    val suggestedTitle: String,
    val lines: List<OcrLineCandidate> = emptyList(),
)

/**
 * Pure text selection and cleanup helpers for scanned poem pages.
 */
object PoemOcrTextCleaner {

    private val devanagariCharRegex = Regex("""[\u0900-\u097F]""")
    private val whitespaceCollapseRegex = Regex("""[ \t]+""")
    private val trailingPunctRegex = Regex("""[.,!?;:"'()\[\]\-—–।॥]+$""")

    /**
     * Picks the cleaner script output between ML Kit Latin and Devanagari recognizers
     * and formats lines for the Poem Review editor.
     */
    fun chooseBestOcrResult(latinText: String, devanagariText: String): OcrExtractionResult =
        chooseBestOcrResult(
            latinText = latinText,
            devanagariText = devanagariText,
            latinLines = emptyList(),
            devanagariLines = emptyList(),
            imageWidth = 0,
            imageHeight = 0,
        )

    /**
     * Picks the cleaner script output between ML Kit Latin and Devanagari recognizers,
     * preserving normalized bounding boxes per line when provided.
     */
    fun chooseBestOcrResult(
        latinText: String,
        devanagariText: String,
        latinLines: List<RawOcrLine>,
        devanagariLines: List<RawOcrLine>,
        imageWidth: Int,
        imageHeight: Int,
    ): OcrExtractionResult {
        val devanagariChars = devanagariCharRegex.findAll(devanagariText).count()
        val cleanLatin = normalizeOcrLines(latinText)
        val cleanDevanagari = normalizeOcrLines(devanagariText)

        val chosenRaw: String
        val chosenRawLines: List<RawOcrLine>
        val detectedLang: String
        if (devanagariChars >= MIN_DEVANAGARI_CHARS && cleanDevanagari.isNotBlank()) {
            chosenRaw = devanagariText
            chosenRawLines = devanagariLines
            detectedLang = PoemTextNormalizer.LANG_HINDI
        } else if (cleanLatin.isNotBlank()) {
            chosenRaw = latinText
            chosenRawLines = latinLines
            detectedLang = PoemTextNormalizer.detectLanguageTag(cleanLatin)
        } else {
            chosenRaw = devanagariText
            chosenRawLines = devanagariLines
            detectedLang = PoemTextNormalizer.detectLanguageTag(cleanDevanagari)
        }

        val candidates = buildLineCandidates(
            rawLines = chosenRawLines,
            fallbackText = chosenRaw,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
        )
        val cleanedBody = if (candidates.isNotEmpty()) {
            candidates.joinToString("\n") { it.text }
        } else {
            normalizeOcrLines(chosenRaw)
        }
        return OcrExtractionResult(
            rawText = chosenRaw.trim(),
            cleanedBody = cleanedBody,
            detectedLanguageTag = detectedLang,
            suggestedTitle = suggestPoemTitle(cleanedBody),
            lines = candidates,
        )
    }

    /** Remaps line bounding boxes produced inside [cropRect] back into full-page `[0f, 1f]` coordinates. */
    fun remapLinesToPage(
        lines: List<OcrLineCandidate>,
        cropRect: NormalizedCropRect,
        pageIdPrefix: String,
    ): List<OcrLineCandidate> = lines.mapIndexed { idx, line ->
        line.copy(
            id = "${pageIdPrefix}_line_$idx",
            boundingBox = line.boundingBox?.let { box ->
                ImageCropMath.mapCropBoxToPageBox(box, cropRect)
            },
        )
    }

    /** Combines only selected lines across ordered pages and re-detects language from the kept text. */
    fun mergeSelectedPageLines(pagesLines: List<List<OcrLineCandidate>>): MergedOcrSelection {
        val selectedLines = pagesLines
            .flatten()
            .filter { it.isSelected }
            .map { normalizeSingleLine(it.text) }
            .filter { it.isNotEmpty() }
        val body = selectedLines.joinToString("\n")
        return MergedOcrSelection(
            bodyText = body,
            suggestedTitle = suggestPoemTitle(body),
            detectedLanguageTag = PoemTextNormalizer.detectLanguageTag(body),
            selectedLineCount = selectedLines.size,
        )
    }

    /**
     * Finds the best matching [OcrLineCandidate] for a normalized tap point `([normX], [normY])`
     * on the page image, prioritizing the box whose center is closest when boxes slightly overlap.
     */
    fun findLineAtNormalizedPoint(
        lines: List<OcrLineCandidate>,
        normX: Float,
        normY: Float,
        hitPadding: Float = 0.012f,
    ): OcrLineCandidate? {
        return lines
            .mapNotNull { candidate ->
                val box = candidate.boundingBox ?: return@mapNotNull null
                if (!box.contains(normX, normY, padding = hitPadding)) return@mapNotNull null
                val cx = (box.left + box.right) * 0.5f
                val cy = (box.top + box.bottom) * 0.5f
                val dx = normX - cx
                val dy = normY - cy
                candidate to (dx * dx + dy * dy)
            }
            .minByOrNull { it.second }
            ?.first
    }

    private fun buildLineCandidates(
        rawLines: List<RawOcrLine>,
        fallbackText: String,
        imageWidth: Int,
        imageHeight: Int,
    ): List<OcrLineCandidate> {
        if (rawLines.isNotEmpty()) {
            val mapped = rawLines.mapNotNull { raw ->
                val clean = normalizeSingleLine(raw.text)
                if (clean.isEmpty()) return@mapNotNull null
                val box = ImageCropMath.toNormalizedBox(
                    leftPx = raw.leftPx,
                    topPx = raw.topPx,
                    rightPx = raw.rightPx,
                    bottomPx = raw.bottomPx,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight,
                )
                clean to box
            }
            if (mapped.isNotEmpty()) {
                return mapped.mapIndexed { idx, (text, box) ->
                    OcrLineCandidate(
                        id = "line_$idx",
                        text = text,
                        boundingBox = box,
                        isSelected = true,
                    )
                }
            }
        }
        val cleanFallback = normalizeOcrLines(fallbackText)
        if (cleanFallback.isEmpty()) return emptyList()
        return cleanFallback.lines().mapIndexed { idx, line ->
            OcrLineCandidate(
                id = "line_$idx",
                text = line,
                boundingBox = null,
                isSelected = true,
            )
        }
    }

    /** Normalizes spaces and trims a single recognized OCR line. */
    fun normalizeSingleLine(rawLine: String): String =
        rawLine.replace(whitespaceCollapseRegex, " ").trim()

    /** Trims each recognized line, collapses extra spaces, and drops empty lines cleanly. */
    fun normalizeOcrLines(rawText: String): String {
        if (rawText.isBlank()) return ""
        return rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map(::normalizeSingleLine)
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /** Suggests a concise default poem title from the opening line when none was provided. */
    fun suggestPoemTitle(cleanedBody: String): String {
        val firstLine = cleanedBody
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return ""
        val trimmed = firstLine.replace(trailingPunctRegex, "").trim()
        if (trimmed.length <= MAX_SUGGESTED_TITLE_CHARS) return trimmed
        val cut = trimmed.take(MAX_SUGGESTED_TITLE_CHARS)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= 12) cut.substring(0, lastSpace).trim() else cut.trim()
    }

    private const val MIN_DEVANAGARI_CHARS = 3
    private const val MAX_SUGGESTED_TITLE_CHARS = 40
}
