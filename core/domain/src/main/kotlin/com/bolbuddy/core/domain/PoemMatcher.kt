package com.bolbuddy.core.domain

import java.text.Normalizer
import kotlin.math.ceil

/**
 * Completion status of an individual poem line during recitation.
 */
enum class PoemLineStatus {
    PENDING,
    CORRECT,
    WRONG,
    MISSED,
}

/**
 * Single expected recitation line inside a [PoemSessionState].
 */
data class PoemLineStep(
    val index: Int,
    val expectedText: String,
    val status: PoemLineStatus = PoemLineStatus.PENDING,
)

/**
 * Recorded wrong or skipped poem line for the Finish summary screen.
 */
data class PoemMistake(
    val lineIndex: Int,
    val expectedLine: String,
    val heardText: String,
    val type: MistakeType,
)

/**
 * End-of-session summary generated when the child taps Finish on a poem practice run.
 */
data class PoemSessionSummary(
    val poemTitle: String,
    val languageTag: String,
    val totalLines: Int,
    val linesCompletedCount: Int,
    /** Lines said right. [linesCompletedCount] also counts the ones said wrong. */
    val correctCount: Int,
    val redCount: Int,
    val mistakes: List<PoemMistake>,
    val starsEarned: Int,
) {
}

/**
 * Immutable UI snapshot for an active or finished poem recitation session.
 */
data class PoemSessionState(
    val poemTitle: String,
    val languageTag: String,
    val waitOnMistake: Boolean,
    val lines: List<PoemLineStep>,
    val currentLineIndex: Int,
    val currentLineProgressFraction: Float = 0f,
    val feedbackSignal: FeedbackSignal = FeedbackSignal.NEUTRAL,
    val redFlashCount: Int = 0,
    val mistakes: List<PoemMistake> = emptyList(),
    val isFinished: Boolean = false,
    val summary: PoemSessionSummary? = null,
) {
    val activeLine: PoemLineStep?
        get() = lines.getOrNull(currentLineIndex)
}

/**
 * Text normalization and script-detection utilities shared by OCR review and [PoemMatcher].
 */
object PoemTextNormalizer {

    private val devanagariRegex = Regex("""[\u0900-\u097F]""")
    private val stripPunctuationRegex = Regex("""[.,!?;:"'()\[\]{}\-—–/|।॥`~*]+""")
    private val whitespaceRegex = Regex("""\s+""")

    private val digitAliases = mapOf(
        "0" to "zero",
        "1" to "one",
        "2" to "two",
        "3" to "three",
        "4" to "four",
        "5" to "five",
        "6" to "six",
        "7" to "seven",
        "8" to "eight",
        "9" to "nine",
        "10" to "ten",
    )

    private val devanagariCanonicalChars = mapOf(
        '\u0958' to '\u0915', // क़ -> क
        '\u0959' to '\u0916', // ख़ -> ख
        '\u095A' to '\u0917', // ग़ -> ग
        '\u095B' to '\u091C', // ज़ -> ज
        '\u095C' to '\u0921', // ड़ -> ड
        '\u095D' to '\u0922', // ढ़ -> ढ
        '\u095E' to '\u092B', // फ़ -> फ
        '\u095F' to '\u092F', // य़ -> य
        '\u0901' to '\u0902', // चंद्रबिंदु ँ -> अनुस्वार ं
    )

    /** Splits raw poem text into clean non-blank recitation lines. */
    fun splitPoemLines(bodyText: String): List<String> =
        bodyText.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** Detects `"hi"` when Devanagari script is present, otherwise `"en"`. */
    fun detectLanguageTag(text: String): String =
        if (devanagariRegex.containsMatchIn(text)) LANG_HINDI else LANG_ENGLISH

    /** Normalizes a line or spoken transcript into comparable word tokens. */
    fun tokenize(text: String, languageTag: String): List<String> {
        if (text.isBlank()) return emptyList()
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val cleaned = if (languageTag == LANG_HINDI) {
            buildString(nfc.length) {
                for (ch in nfc) {
                    if (ch == '\u093C') continue // Strip combining nukta if decomposed
                    append(devanagariCanonicalChars[ch] ?: ch)
                }
            }
        } else {
            nfc.lowercase()
        }
        val withoutPunct = cleaned
            .replace(stripPunctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
        if (withoutPunct.isEmpty()) return emptyList()
        return withoutPunct.split(' ').mapNotNull { token ->
            val t = token.trim()
            if (t.isEmpty()) null else if (languageTag == LANG_ENGLISH) digitAliases[t] ?: t else t
        }
    }

    /** Fuzzy word equivalence resilient to minor CTC plural/vowel slips without passing unrelated short words. */
    fun wordsMatch(expected: String, spoken: String): Boolean {
        if (expected == spoken) return true
        if (expected.length >= 4 && (expected + "s" == spoken || spoken + "s" == expected)) return true
        val minLen = minOf(expected.length, spoken.length)
        val maxLen = maxOf(expected.length, spoken.length)
        val allowedEdits = when {
            minLen >= 7 -> 2
            minLen >= 4 && maxLen >= 5 -> 1
            else -> 0
        }
        if (allowedEdits == 0 || maxLen - minLen > allowedEdits) return false
        return editDistance(expected, spoken) <= allowedEdits
    }

    internal fun editDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    const val LANG_ENGLISH = "en"
    const val LANG_HINDI = "hi"
}

/**
 * Pure Kotlin state machine tracking English & Hindi poem recitation line-by-line across
 * streaming ASR partial and final updates.
 */
class PoemMatcher(
    poemTitle: String,
    bodyText: String,
    languageTag: String = PoemTextNormalizer.detectLanguageTag(bodyText),
    val waitOnMistake: Boolean = false,
) {
    private val normalizedLanguageTag =
        if (languageTag == PoemTextNormalizer.LANG_HINDI) PoemTextNormalizer.LANG_HINDI else PoemTextNormalizer.LANG_ENGLISH

    private val rawLines = PoemTextNormalizer.splitPoemLines(bodyText).also {
        require(it.isNotEmpty()) { "Poem must contain at least one non-blank line" }
    }

    private val expectedWordLists: List<List<String>> = rawLines.map { line ->
        PoemTextNormalizer.tokenize(line, normalizedLanguageTag).ifEmpty { listOf(line.lowercase()) }
    }

    private var state = PoemSessionState(
        poemTitle = poemTitle.ifBlank { "Untitled Poem" },
        languageTag = normalizedLanguageTag,
        waitOnMistake = waitOnMistake,
        lines = rawLines.mapIndexed { idx, line -> PoemLineStep(index = idx, expectedText = line) },
        currentLineIndex = 0,
    )

    private var currentLineWordCursor = 0
    private var currentLineMatchedCount = 0
    private var consumedUtteranceWords = 0

    /** Returns the current immutable [PoemSessionState]. */
    fun currentState(): PoemSessionState = state

    /**
     * Feeds live streaming (`isFinal = false`) or committed (`isFinal = true`) ASR text and updates line state.
     */
    fun onTranscript(transcript: String, isFinal: Boolean): PoemSessionState {
        if (state.isFinished || state.currentLineIndex >= state.lines.size) return state

        val spokenWords = PoemTextNormalizer.tokenize(transcript, normalizedLanguageTag)
        if (consumedUtteranceWords > spokenWords.size) {
            consumedUtteranceWords = spokenWords.size
        }

        val pendingWords = spokenWords.subList(consumedUtteranceWords, spokenWords.size)
        if (pendingWords.isNotEmpty()) {
            processPendingWords(pendingWords = pendingWords, rawTranscript = transcript, isFinal = isFinal)
        }

        if (isFinal) {
            consumedUtteranceWords = 0
        }
        return state
    }

    private fun processPendingWords(
        pendingWords: List<String>,
        rawTranscript: String,
        isFinal: Boolean,
    ) {
        var idx = 0
        var loggedWrongThisUtterance = false

        while (idx < pendingWords.size && state.currentLineIndex < state.lines.size && !state.isFinished) {
            val lineIdx = state.currentLineIndex
            val expectedWords = expectedWordLists[lineIdx]
            val cursorBefore = currentLineWordCursor
            val matchedBefore = currentLineMatchedCount

            // 1. Try matching pending words against the remaining words of the active line.
            val (nextIdx, newCursor, newMatched) = matchAgainstLine(
                expectedWords = expectedWords,
                startCursor = currentLineWordCursor,
                startMatched = currentLineMatchedCount,
                spokenWords = pendingWords,
                spokenStartIdx = idx,
            )

            currentLineWordCursor = newCursor
            currentLineMatchedCount = newMatched

            if (hasPassedLine(expectedWords.size, newCursor, newMatched)) {
                commitCurrentLineCorrect()
                val wordsAdvanced = nextIdx - idx
                idx = if (wordsAdvanced > 0) nextIdx else idx + 1
                consumedUtteranceWords += wordsAdvanced
                continue
            }

            // 2. If child skipped 1..2 lines ahead in Flow mode, check lookahead cleanly.
            if (!waitOnMistake) {
                val lookahead = findLookaheadMatch(
                    currentLineIdx = lineIdx,
                    spokenWords = pendingWords,
                    spokenStartIdx = idx,
                )
                if (lookahead != null) {
                    commitLookaheadSkip(
                        targetLineIdx = lookahead.targetLineIdx,
                        matchedEndIdx = lookahead.spokenEndIdx,
                    )
                    val wordsAdvanced = lookahead.spokenEndIdx - idx
                    idx = lookahead.spokenEndIdx
                    consumedUtteranceWords += wordsAdvanced
                    continue
                }
            }

            // 3. Partial progress inside current line (e.g., child paused mid-line) — don't fire false RED!
            if (newMatched > matchedBefore || newCursor > cursorBefore) {
                val progress = (newMatched.toFloat() / expectedWords.size.toFloat()).coerceIn(0f, 0.99f)
                state = state.copy(
                    currentLineProgressFraction = progress,
                    feedbackSignal = if (state.feedbackSignal == FeedbackSignal.RED && waitOnMistake) {
                        FeedbackSignal.RED
                    } else {
                        FeedbackSignal.GREEN
                    },
                )
                consumedUtteranceWords += (pendingWords.size - idx)
                break
            }

            // 4. On unstable partials, wait silently without false RED; on Final with clear mismatch, log once.
            if (!isFinal) {
                break
            }

            // On final, ignore isolated 1-word ambient coughs/noise when no word matched at all.
            if (!loggedWrongThisUtterance && pendingWords.size - idx >= MIN_WRONG_WORDS) {
                logWrongLine(heardText = rawTranscript.trim().ifEmpty { pendingWords.drop(idx).joinToString(" ") })
                loggedWrongThisUtterance = true
            }
            consumedUtteranceWords += (pendingWords.size - idx)
            break
        }
    }

    private data class LineScanResult(
        val nextSpokenIdx: Int,
        val newCursor: Int,
        val newMatched: Int,
    )

    private fun matchAgainstLine(
        expectedWords: List<String>,
        startCursor: Int,
        startMatched: Int,
        spokenWords: List<String>,
        spokenStartIdx: Int,
    ): LineScanResult {
        var cursor = startCursor
        var matched = startMatched
        var spokenIdx = spokenStartIdx
        var consecutiveMisses = 0

        while (spokenIdx < spokenWords.size && cursor < expectedWords.size) {
            val spoken = spokenWords[spokenIdx]
            var foundAt = -1
            val searchLimit = minOf(expectedWords.lastIndex, cursor + MAX_INTRA_LINE_SKIP)
            for (pos in cursor..searchLimit) {
                if (PoemTextNormalizer.wordsMatch(expectedWords[pos], spoken)) {
                    foundAt = pos
                    break
                }
            }

            if (foundAt >= 0) {
                matched++
                cursor = foundAt + 1
                consecutiveMisses = 0
                spokenIdx++
            } else if (hasPassedLine(expectedWords.size, cursor, matched)) {
                // Line already met the pass threshold; stop before consuming words that belong to the next line,
                // unless the immediately following spoken word clearly resumes the remaining tail of this line.
                val nextSpoken = spokenWords.getOrNull(spokenIdx + 1)
                val resumesCurrentLine = nextSpoken != null && (cursor..searchLimit).any { pos ->
                    PoemTextNormalizer.wordsMatch(expectedWords[pos], nextSpoken)
                }
                if (!resumesCurrentLine) {
                    break
                }
                consecutiveMisses++
                spokenIdx++
            } else {
                consecutiveMisses++
                spokenIdx++
                // Stop scanning current line if multiple unrelated words appear (likely next line or wrong line).
                if (consecutiveMisses > MAX_CONSECUTIVE_MISSES) {
                    return LineScanResult(spokenStartIdx, startCursor, startMatched)
                }
            }
        }
        return LineScanResult(spokenIdx, cursor, matched)
    }

    private data class LookaheadHit(
        val targetLineIdx: Int,
        val spokenEndIdx: Int,
    )

    private fun findLookaheadMatch(
        currentLineIdx: Int,
        spokenWords: List<String>,
        spokenStartIdx: Int,
    ): LookaheadHit? {
        val maxTarget = minOf(expectedWordLists.lastIndex, currentLineIdx + LOOKAHEAD_WINDOW)
        for (candidateIdx in (currentLineIdx + 1)..maxTarget) {
            val candidateExpected = expectedWordLists[candidateIdx]
            for (offset in spokenStartIdx until spokenWords.size) {
                val res = matchAgainstLine(
                    expectedWords = candidateExpected,
                    startCursor = 0,
                    startMatched = 0,
                    spokenWords = spokenWords,
                    spokenStartIdx = offset,
                )
                if (hasPassedLine(candidateExpected.size, res.newCursor, res.newMatched)) {
                    return LookaheadHit(targetLineIdx = candidateIdx, spokenEndIdx = res.nextSpokenIdx)
                }
            }
        }
        return null
    }

    private fun hasPassedLine(totalWords: Int, cursor: Int, matched: Int): Boolean {
        val required = when {
            totalWords <= 2 -> totalWords
            else -> ceil(totalWords * PASS_COVERAGE_RATIO).toInt().coerceAtLeast(2)
        }
        return matched >= required || (totalWords >= 4 && cursor >= totalWords && matched >= required - 1)
    }

    private fun commitCurrentLineCorrect() {
        val lineIdx = state.currentLineIndex
        val updatedLines = state.lines.toMutableList()
        updatedLines[lineIdx] = updatedLines[lineIdx].copy(status = PoemLineStatus.CORRECT)
        currentLineWordCursor = 0
        currentLineMatchedCount = 0
        state = state.copy(
            lines = updatedLines,
            currentLineIndex = lineIdx + 1,
            currentLineProgressFraction = 0f,
            feedbackSignal = FeedbackSignal.GREEN,
        )
    }

    private fun commitLookaheadSkip(targetLineIdx: Int, @Suppress("UNUSED_PARAMETER") matchedEndIdx: Int) {
        val currentIdx = state.currentLineIndex
        val updatedLines = state.lines.toMutableList()
        val newMistakes = mutableListOf<PoemMistake>()
        for (missedIdx in currentIdx until targetLineIdx) {
            val missedLine = updatedLines[missedIdx]
            updatedLines[missedIdx] = missedLine.copy(status = PoemLineStatus.MISSED)
            newMistakes += PoemMistake(
                lineIndex = missedIdx,
                expectedLine = missedLine.expectedText,
                heardText = "(skipped)",
                type = MistakeType.MISSED_STEP,
            )
        }
        updatedLines[targetLineIdx] = updatedLines[targetLineIdx].copy(status = PoemLineStatus.CORRECT)
        currentLineWordCursor = 0
        currentLineMatchedCount = 0
        state = state.copy(
            lines = updatedLines,
            currentLineIndex = targetLineIdx + 1,
            currentLineProgressFraction = 0f,
            feedbackSignal = FeedbackSignal.GREEN,
            redFlashCount = state.redFlashCount + newMistakes.size,
            mistakes = state.mistakes + newMistakes,
        )
    }

    private fun logWrongLine(heardText: String) {
        val lineIdx = state.currentLineIndex
        val updatedLines = state.lines.toMutableList()
        val target = updatedLines[lineIdx]
        updatedLines[lineIdx] = target.copy(status = PoemLineStatus.WRONG)
        val mistake = PoemMistake(
            lineIndex = lineIdx,
            expectedLine = target.expectedText,
            heardText = heardText,
            type = MistakeType.WRONG_ANSWER,
        )
        if (!waitOnMistake) {
            currentLineWordCursor = 0
            currentLineMatchedCount = 0
        }
        state = state.copy(
            lines = updatedLines,
            currentLineIndex = if (waitOnMistake) lineIdx else lineIdx + 1,
            currentLineProgressFraction = if (waitOnMistake) state.currentLineProgressFraction else 0f,
            feedbackSignal = FeedbackSignal.RED,
            redFlashCount = state.redFlashCount + 1,
            mistakes = state.mistakes + mistake,
        )
    }

    /** Manually finishes the recitation run and generates [PoemSessionSummary] + stars. */
    fun finish(): PoemSessionState {
        if (state.isFinished) return state
        val completed = state.lines.count { it.status == PoemLineStatus.CORRECT || it.status == PoemLineStatus.WRONG }
        val stars = calculateStars(totalLines = state.lines.size, completed = completed, redCount = state.redFlashCount)
        val summary = PoemSessionSummary(
            poemTitle = state.poemTitle,
            languageTag = state.languageTag,
            totalLines = state.lines.size,
            linesCompletedCount = completed,
            correctCount = state.lines.count { it.status == PoemLineStatus.CORRECT },
            redCount = state.redFlashCount,
            mistakes = state.mistakes,
            starsEarned = stars,
        )
        state = state.copy(isFinished = true, summary = summary)
        return state
    }

    private fun calculateStars(totalLines: Int, completed: Int, redCount: Int): Int {
        val minForThreeOrTwo = ceil(totalLines * 0.75).toInt().coerceAtLeast(1)
        val minForOne = ceil(totalLines * 0.5).toInt().coerceAtLeast(1)
        return when {
            completed >= minForThreeOrTwo && redCount == 0 -> 3
            completed >= minForThreeOrTwo && redCount <= 2 -> 2
            completed >= minForOne -> 1
            else -> 0
        }
    }

    private companion object {
        const val LOOKAHEAD_WINDOW = 2
        const val MAX_INTRA_LINE_SKIP = 2
        const val MAX_CONSECUTIVE_MISSES = 2
        const val PASS_COVERAGE_RATIO = 0.65
        const val MIN_WRONG_WORDS = 2
    }
}
