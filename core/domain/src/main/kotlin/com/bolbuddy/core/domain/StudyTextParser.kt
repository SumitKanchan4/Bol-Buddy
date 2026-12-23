package com.bolbuddy.core.domain

/**
 * Parses textbook OCR output or pasted parent notes (English & Devanagari Hindi) into structured
 * [StudyQuestionDraft] items for Q&A, Fill in the Blanks, and Word Meanings.
 */
object StudyTextParser {

    private val leadingNumberPrefixRegex = Regex("""^\s*(?:Q\.?\s*\d+|\d+|[a-zA-Z])\s*[.):\-]\s+""")
    private val blankMarkerRegex = Regex("""_{2,}|\.{3,}|\[blank]|\(\s*\)""", RegexOption.IGNORE_CASE)
    private val inlineBracketAnswerRegex = Regex("""\[([^\[\]]+)]""")
    private val trailingParenAnswerRegex = Regex("""^(.*?(?:_{2,}|\.{3,}|\[blank]|\(\s*\))\S*(?:\s+\S+)*?)\s*\(([^()]{1,48})\)\s*[.।?!]*$""", RegexOption.IGNORE_CASE)
    private val inlineSeparatorRegex = Regex("""\s+(?:-|—|–|:|=|->|→)\s+|\t+""")
    private val trailingAnswerHintRegex = Regex("""^(.*?)\s+(?:->|→|\bAns\.?:|\bAnswer:|\bउत्तर:)\s*(.+)$""", RegexOption.IGNORE_CASE)

    private val qaQuestionPrefixRegex = Regex(
        """^\s*(?:Question\s*\d*\s*[:.)\-]?|Ques\.?\s*\d*\s*[:.)\-]?|Q\.?\s*\d+\s*[:.)\-]?|Q\s*[:.)\-]|प्रश्न\s*\d*\s*[:.)\-]?|प्र\.?\s*\d*\s*[:.)\-])\s*(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val qaAnswerPrefixRegex = Regex(
        """^\s*(?:Answer\s*\d*\s*[:.)\-]?|Ans\.?\s*\d*\s*[:.)\-]?|A\s*[:.)\-]|उत्तर\s*\d*\s*[:.)\-]?|उ\.?\s*\d*\s*[:.)\-])\s*(.*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val answerKeyHeaderRegex = Regex("""^\s*(?:answers?|answer\s+key|उत्तर(?:\s+कुंजी)?)\s*[:.\-—]*\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val indexedKeyItemRegex = Regex("""^\s*(?:\(?\d+\)?[.):]?)\s*(.+)$""")

    private val sectionHeaderIgnoreRegex = Regex(
        """^\s*(?:word\s+meanings?|words?\s*[-:/]\s*meanings?|fill\s+in\s+the\s+blanks?|questions?\s*(?:&|and)\s*answers?|vocabulary|शब्द\s*[-:/]?\s*अर्थ|प्रश्न\s*[-:/]?\s*उत्तर|रिक्त\s+स्थान)\s*[:\-]*\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Infers the best matching [StudyQuestionType] from raw multi-line text heuristics.
     */
    fun detectQuestionType(rawText: String): StudyQuestionType {
        val lines = nonBlankLines(rawText).filterNot { sectionHeaderIgnoreRegex.matches(it) }
        if (lines.isEmpty()) return StudyQuestionType.QA

        val blankCount = lines.count { blankMarkerRegex.containsMatchIn(it) || inlineBracketAnswerRegex.containsMatchIn(it) }
        if (blankCount > 0 && blankCount * 2 >= lines.size.coerceAtMost(4)) {
            return StudyQuestionType.FILL_BLANK
        }

        val qaCueCount = lines.count {
            qaQuestionPrefixRegex.matches(it) || qaAnswerPrefixRegex.matches(it) || it.trimEnd().endsWith('?')
        }
        if (qaCueCount > 0) return StudyQuestionType.QA

        val pairLines = lines.count { inlineSeparatorRegex.containsMatchIn(stripLeadingBullet(it)) }
        if (pairLines > 0 && pairLines * 2 >= lines.size) {
            return StudyQuestionType.WORD_MEANING
        }
        return StudyQuestionType.QA
    }

    /**
     * Parses [rawText] according to [targetType] (or auto-detects when `null`).
     */
    fun parse(
        rawText: String,
        targetType: StudyQuestionType? = null,
    ): List<StudyQuestionDraft> {
        val type = targetType ?: detectQuestionType(rawText)
        val lines = nonBlankLines(rawText).filterNot { sectionHeaderIgnoreRegex.matches(it) }
        if (lines.isEmpty()) return emptyList()

        return when (type) {
            StudyQuestionType.WORD_MEANING -> parseWordMeanings(lines)
            StudyQuestionType.FILL_BLANK -> parseFillBlanks(lines)
            StudyQuestionType.QA -> parseQa(lines)
        }
    }

    private fun parseWordMeanings(lines: List<String>): List<StudyQuestionDraft> {
        val drafts = mutableListOf<StudyQuestionDraft>()
        val unpaired = mutableListOf<String>()

        for (rawLine in lines) {
            val cleaned = stripLeadingBullet(rawLine)
            val splitMatch = inlineSeparatorRegex.find(cleaned)
            if (splitMatch != null) {
                val word = cleaned.substring(0, splitMatch.range.first).trim()
                val meaning = cleaned.substring(splitMatch.range.last + 1).trim()
                if (word.isNotEmpty() && meaning.isNotEmpty()) {
                    drafts += StudyQuestionDraft(
                        promptText = word,
                        answerText = meaning,
                        type = StudyQuestionType.WORD_MEANING,
                    )
                    continue
                }
            }
            unpaired += cleaned
        }

        // Only fall back to alternating line pairing when lines did not contain inline separators.
        if (drafts.isEmpty() && unpaired.size >= 2) {
            var idx = 0
            while (idx + 1 < unpaired.size) {
                drafts += StudyQuestionDraft(
                    promptText = unpaired[idx],
                    answerText = unpaired[idx + 1],
                    type = StudyQuestionType.WORD_MEANING,
                )
                idx += 2
            }
        }
        return drafts
    }

    private fun parseFillBlanks(lines: List<String>): List<StudyQuestionDraft> {
        val keyHeaderIdx = lines.indexOfFirst { answerKeyHeaderRegex.matches(it) }
        val bodyLines = if (keyHeaderIdx >= 0) lines.subList(0, keyHeaderIdx) else lines
        val answerKey = if (keyHeaderIdx >= 0) extractAnswerKey(lines.subList(keyHeaderIdx, lines.size)) else emptyList()

        val drafts = mutableListOf<StudyQuestionDraft>()
        var i = 0
        while (i < bodyLines.size) {
            val cleaned = stripLeadingBullet(bodyLines[i])

            // Inline bracket syntax: "Plants make food in their [leaves]."
            val bracketMatch = inlineBracketAnswerRegex.find(cleaned)
            if (bracketMatch != null && !cleaned.contains("____") && !bracketMatch.groupValues[1].equals("blank", ignoreCase = true)) {
                val answer = bracketMatch.groupValues[1].trim()
                val prompt = inlineBracketAnswerRegex.replaceFirst(cleaned, "____")
                drafts += StudyQuestionDraft(promptText = prompt, answerText = answer, type = StudyQuestionType.FILL_BLANK)
                i += 1
                continue
            }

            // Explicit arrow / Ans: hint on the same line: "Plants make food in ____ -> leaves"
            val hintMatch = trailingAnswerHintRegex.find(cleaned)
            if (hintMatch != null) {
                val prompt = normalizeBlankMarker(hintMatch.groupValues[1].trim())
                val answer = hintMatch.groupValues[2].trim()
                drafts += StudyQuestionDraft(promptText = prompt, answerText = answer, type = StudyQuestionType.FILL_BLANK)
                i += 1
                continue
            }

            // Parenthetical answer after a blank: "Plants make food in ____ (leaves)"
            val parenMatch = trailingParenAnswerRegex.find(cleaned)
            if (parenMatch != null) {
                val prompt = normalizeBlankMarker(parenMatch.groupValues[1].trim())
                val answer = parenMatch.groupValues[2].trim()
                drafts += StudyQuestionDraft(promptText = prompt, answerText = answer, type = StudyQuestionType.FILL_BLANK)
                i += 1
                continue
            }

            // Look ahead for a dedicated answer line ("Ans: leaves")
            val nextLine = bodyLines.getOrNull(i + 1)
            val nextAnsMatch = nextLine?.let { qaAnswerPrefixRegex.matchEntire(it) }
            if (nextAnsMatch != null && nextAnsMatch.groupValues[1].isNotBlank()) {
                drafts += StudyQuestionDraft(
                    promptText = normalizeBlankMarker(cleaned),
                    answerText = nextAnsMatch.groupValues[1].trim(),
                    type = StudyQuestionType.FILL_BLANK,
                )
                i += 2
                continue
            }

            // Otherwise check inline dash/colon after blank or attach answer key entry by index
            val blankMatch = blankMarkerRegex.find(cleaned)
            val splitAfterBlank = if (blankMatch != null) {
                inlineSeparatorRegex.find(cleaned, startIndex = blankMatch.range.last + 1)
            } else {
                null
            }
            if (splitAfterBlank != null) {
                val prompt = normalizeBlankMarker(cleaned.substring(0, splitAfterBlank.range.first).trim())
                val answer = cleaned.substring(splitAfterBlank.range.last + 1).trim()
                drafts += StudyQuestionDraft(promptText = prompt, answerText = answer, type = StudyQuestionType.FILL_BLANK)
            } else {
                val keyAnswer = answerKey.getOrNull(drafts.size).orEmpty()
                drafts += StudyQuestionDraft(
                    promptText = normalizeBlankMarker(cleaned),
                    answerText = keyAnswer,
                    type = StudyQuestionType.FILL_BLANK,
                )
            }
            i += 1
        }
        return drafts
    }

    private fun extractAnswerKey(keyLines: List<String>): List<String> {
        val answers = mutableListOf<String>()
        keyLines.forEachIndexed { idx, raw ->
            val payload = if (idx == 0) {
                answerKeyHeaderRegex.matchEntire(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            } else {
                raw.trim()
            }
            if (payload.isEmpty()) return@forEachIndexed
            // Handle comma-separated keys ("1. leaves, 2. roots") or one-per-line
            val segments = if (payload.contains(',')) payload.split(',') else listOf(payload)
            segments.forEach { seg ->
                val clean = indexedKeyItemRegex.matchEntire(seg.trim())?.groupValues?.getOrNull(1)?.trim()
                    ?: seg.trim()
                if (clean.isNotEmpty()) answers += clean
            }
        }
        return answers
    }

    private fun parseQa(lines: List<String>): List<StudyQuestionDraft> {
        val drafts = mutableListOf<StudyQuestionDraft>()
        var currentQuestion: String? = null
        val answerParts = mutableListOf<String>()

        fun flushPair() {
            val q = currentQuestion?.trim().orEmpty()
            if (q.isNotEmpty()) {
                drafts += StudyQuestionDraft(
                    promptText = q,
                    answerText = answerParts.joinToString(" ").trim(),
                    type = StudyQuestionType.QA,
                )
            }
            currentQuestion = null
            answerParts.clear()
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            // Inline single-line "Why is sky blue? Ans: Scattering"
            val inlineAns = Regex("""^(.*?\?)\s*(?:A(?:ns(?:wer)?)?\.?|उत्तर|उ\.?)\s*[:.)\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
                .matchEntire(trimmed)
            if (inlineAns != null) {
                flushPair()
                val qText = qaQuestionPrefixRegex.matchEntire(inlineAns.groupValues[1].trim())
                    ?.groupValues?.getOrNull(1)?.trim() ?: inlineAns.groupValues[1].trim()
                drafts += StudyQuestionDraft(
                    promptText = qText,
                    answerText = inlineAns.groupValues[2].trim(),
                    type = StudyQuestionType.QA,
                )
                continue
            }

            val normalizedLine = stripLeadingBullet(trimmed)
            val explicitQ = qaQuestionPrefixRegex.matchEntire(trimmed)
                ?: qaQuestionPrefixRegex.matchEntire(normalizedLine)
            val explicitA = qaAnswerPrefixRegex.matchEntire(trimmed)
                ?: qaAnswerPrefixRegex.matchEntire(normalizedLine)
            val looksLikeNewQuestion = explicitQ != null ||
                (trimmed.endsWith('?') && (currentQuestion == null || answerParts.isNotEmpty()))

            when {
                explicitQ != null -> {
                    flushPair()
                    currentQuestion = explicitQ.groupValues[1].trim()
                }
                explicitA != null -> {
                    val text = explicitA.groupValues[1].trim()
                    if (currentQuestion == null) {
                        currentQuestion = text
                    } else if (text.isNotEmpty()) {
                        answerParts += text
                    }
                }
                looksLikeNewQuestion -> {
                    flushPair()
                    currentQuestion = normalizedLine
                }
                currentQuestion == null -> {
                    currentQuestion = normalizedLine
                }
                else -> {
                    answerParts += trimmed
                }
            }
        }
        flushPair()
        return drafts
    }

    private fun nonBlankLines(rawText: String): List<String> =
        rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun stripLeadingBullet(line: String): String {
        val withoutNum = leadingNumberPrefixRegex.replaceFirst(line.trim(), "")
        return withoutNum.trimStart('•', '*', '-', '·', ' ')
    }

    private fun normalizeBlankMarker(text: String): String =
        blankMarkerRegex.replace(text, "____")
}
