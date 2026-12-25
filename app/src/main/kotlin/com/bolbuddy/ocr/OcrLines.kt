package com.bolbuddy.ocr

import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.PoemTextNormalizer
import kotlin.math.abs

/** One piece of writing on a photo. The reader ends a piece at every wide gap, not only at the end of a line. */
data class OcrLine(
    val text: String,
    /** `null` when the reader did not say where it stands. */
    val box: NormalizedBoundingBox?,
    /** How far the writing goes down on its way across the photo, because the phone was held at an angle. */
    val tilt: Float = 0f,
)

/** Picks and tidies the lines that ML Kit read, once as English and once as Hindi. */
object OcrLines {
    private val spaces = Regex("""\s+""")
    private val lineToFill = Regex("""\s*_[\s_]*""")
    private val punctuationAtEnd = Regex("""[.,!?;:"'()\[\]\-—–।॥]+$""")
    private const val MIN_HINDI_LETTERS = 3
    private const val MAX_TITLE_LENGTH = 40
    private const val MIN_CUT_TITLE_LENGTH = 12

    /** The Hindi reader knows English letters too, so its lines are taken as soon as there is Hindi on the page. */
    fun choose(english: List<OcrLine>, hindi: List<OcrLine>): List<OcrLine> {
        val hindiLetters = hindi.sumOf { line -> line.text.count { PoemTextNormalizer.detectLanguageTag(it.toString()) == PoemTextNormalizer.LANG_HINDI } }
        val chosen = if (hindiLetters >= MIN_HINDI_LETTERS || english.all { it.text.isBlank() }) hindi else english
        return chosen.map { it.copy(text = it.text.replace(lineToFill, " ____ ").replace(spaces, " ").trim()) }.filter { it.text.isNotEmpty() }
    }

    /** The part of the photo with writing on it, with a little room around it. */
    fun area(lines: List<OcrLine>): NormalizedCropRect? {
        val boxes = lines.mapNotNull { it.box }.ifEmpty { return null }
        return NormalizedCropRect(
            left = boxes.minOf { it.left } - ROOM,
            top = boxes.minOf { it.top } - ROOM,
            right = boxes.maxOf { it.right } + ROOM,
            bottom = boxes.maxOf { it.bottom } + ROOM,
        ).normalized()
    }

    /**
     * The writing whose middle is inside [area], line by line. Pieces that stand side by side are put back into one line,
     * with [LessonSorter.HOLE] where the photo has a gap: the reader does not see the line that is to be filled in.
     */
    fun text(lines: List<OcrLine>, area: NormalizedCropRect): String {
        val inside = lines.filter { it.box == null || it.box.middleX in area.left..area.right && it.box.middleY in area.top..area.bottom }
        val (placed, unplaced) = inside.partition { it.box != null }
        val across = placed.sumOf { it.box!!.width.toDouble() }
        val tilt = if (across > 0) (placed.sumOf { (it.tilt * it.box!!.width).toDouble() } / across).toFloat() else 0f

        val rows = mutableListOf<List<OcrLine>>()
        val left = placed.toMutableList()
        placed.forEach { first ->
            if (first !in left) return@forEach
            val row = mutableListOf(first)
            left.remove(first)
            left.sortedBy { abs(it.box!!.middleX - first.box!!.middleX) }.forEach { piece ->
                val nearest = row.minBy { abs(it.box!!.middleX - piece.box!!.middleX) }
                if (isBeside(nearest.box!!, piece.box!!, tilt) && !areColumns(nearest, piece, placed)) row += piece
            }
            left.removeAll(row)
            rows += row.sortedBy { it.box!!.left }
        }
        // The reader does not always go from top to bottom, but it knows best how to go through columns of text.
        val hasColumns = placed.any { one -> placed.any { it !== one && isBeside(one.box!!, it.box!!, tilt) && areColumns(one, it, placed) } }
        val inOrder = if (hasColumns) rows else rows.sortedBy { row -> row.first().box!!.let { it.middleY - tilt * it.middleX } }
        return (inOrder.map(::join) + unplaced.map { it.text }).joinToString("\n")
    }

    private fun join(row: List<OcrLine>): String = row.map { it.text }.reduce { left, right ->
        val end = onlyNumber.matchEntire(left)?.let { "${it.groupValues[1]}." } ?: left.trimEnd(*strayMarks)
        "$end${LessonSorter.HOLE}${right.trimStart(*strayMarks)}"
    }

    private fun isBeside(one: NormalizedBoundingBox, other: NormalizedBoundingBox, tilt: Float): Boolean {
        val overlap = minOf(one.right, other.right) - maxOf(one.left, other.left)
        return abs(drop(one, other, tilt)) < minOf(lineHeight(one, tilt), lineHeight(other, tilt)) * SAME_ROW && overlap < minOf(one.width, other.width) * SMALL_OVERLAP
    }

    /** How much lower [other] stands than [one] when the page is held straight. */
    private fun drop(one: NormalizedBoundingBox, other: NormalizedBoundingBox, tilt: Float) =
        (other.middleY - tilt * other.middleX) - (one.middleY - tilt * one.middleX)

    /** The box around a tilted line is higher than the line. */
    private fun lineHeight(box: NormalizedBoundingBox, tilt: Float) = (box.height - abs(tilt) * box.width).coerceAtLeast(box.height / 3)

    /** Two pieces beside each other that belong to two columns of the page, not to one row. */
    private fun areColumns(one: OcrLine, other: OcrLine, lines: List<OcrLine>): Boolean {
        val right = if (one.box!!.left < other.box!!.left) other else one
        return right.text.contains(numberAtStart) || isRunningText(one, lines) && isRunningText(other, lines)
    }

    /** A line of a story has another one above or below. What stands beside a numbered line is the rest of it. */
    private fun isRunningText(line: OcrLine, lines: List<OcrLine>): Boolean = !line.text.contains(numberAtStart) && lines.any { other ->
        other !== line && other.text.split(' ').size >= MIN_COLUMN_WORDS && !other.text.contains(numberAtStart) &&
            abs(other.box!!.left - line.box!!.left) < COLUMN_EDGE && abs(drop(line.box, other.box, line.tilt)) < line.box.height * NEXT_LINE
    }

    /** Poems are known by their first line. */
    fun poemTitle(poem: String): String {
        val first = poem.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().replace(punctuationAtEnd, "").trim()
        if (first.length <= MAX_TITLE_LENGTH) return first
        val cut = first.take(MAX_TITLE_LENGTH)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= MIN_CUT_TITLE_LENGTH) cut.substring(0, lastSpace) else cut
    }

    private const val ROOM = 0.015f

    /** The line to be filled in is sometimes read as a comma or a dash beside the gap. */
    private val strayMarks = charArrayOf(' ', ',', '.', '-', '–', '—', '_', ':')
    private val onlyNumber = Regex("""^(\(?\d{1,2})[.)]?$""")
    private val numberAtStart = Regex("""^\(?\d{1,2}[.)]""")
    private const val SAME_ROW = 0.6f
    private const val SMALL_OVERLAP = 0.2f
    private const val MIN_COLUMN_WORDS = 4
    private const val COLUMN_EDGE = 0.02f
    private const val NEXT_LINE = 2.2f
}
