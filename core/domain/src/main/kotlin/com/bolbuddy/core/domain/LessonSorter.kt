package com.bolbuddy.core.domain

/** One thing to practise. For a poem [prompt] is the whole poem and [answer] its title. */
data class LessonItem(val prompt: String, val answer: String)

/** Lines that are practised the same way. [kind] is a [StudyQuestionType] name or [PlanTarget.POEM]. */
data class LessonGroup(
    val kind: String,
    val lines: List<String>,
    /** The lines could be something else too, so a person has to look. */
    val isUnsure: Boolean = false,
)

/** What was found on one or more pages. [leftOut] are headings, page numbers and lines that fit nothing. */
data class SortedLesson(val groups: List<LessonGroup>, val leftOut: List<String>)

/**
 * Works out what a scanned, shared, pasted or spoken text is made of. One page of a school book often holds questions,
 * blanks and word meanings together, so every line is looked at by itself.
 */
object LessonSorter {
    /** Stands in a line where a photo has a wide gap: a blank to fill, or the space between two columns. */
    const val HOLE = '\t'

    /** The gap of a blank to fill, as it is saved and shown. */
    const val GAP = "____"

    private val qa = StudyQuestionType.QA.name
    private val blanks = StudyQuestionType.FILL_BLANK.name
    private val meanings = StudyQuestionType.WORD_MEANING.name
    private val dictation = StudyQuestionType.DICTATION.name

    /** "A. Answer these questions", "Fill in the blanks with the right word", "शब्दार्थ". What it says about the lines below. */
    private val headings = listOf(
        qa to Regex("""(?:answer|write the answers?)\b.*\b(?:questions?|following)\b.*|questions?\s*(?:(?:&|and|/|-)\s*answers?)?|q\s*(?:&|and|/)\s*a|.*प्रश्नों के उत्तर.*|प्रश्न\s*[-/]?\s*उत्तर|प्रश्न अभ्यास"""),
        blanks to Regex("""fill\s*(?:in|up)?\s*(?:the)?\s*blanks?\b.*|.*(?:रिक्त\s*स्थान|खाली\s*(?:स्थान|जगह)).*"""),
        meanings to Regex("""(?:new|hard|difficult)?\s*words?\s*[-:/&]?\s*(?:and\s*)?(?:their\s*)?meanings?|vocabulary|glossary|(?:कठिन\s*)?शब्द\s*[-:/]?\s*अर्थ|शब्दार्थ"""),
        dictation to Regex("""(?:dictation|spellings?|hard words|difficult words|new words)(?:\s+words?)?|श्रुतलेख|कठिन शब्द"""),
        PlanTarget.POEM to Regex("""poem|कविता"""),
    ).map { (kind, words) -> kind to Regex("""^(?:\(?(?:[a-z]|[ivx]+|\d+|[क-ह])[.):]\s*)?(?:$words)\s*[:.\-।]*$""", RegexOption.IGNORE_CASE) }

    private val numbered = Regex("""^\(?(?:\d+|[a-z]|[ivx]+|[क-ह])\s*[.):]\s*\S.*""", RegexOption.IGNORE_CASE)
    /** "2. Describe the tree." asks something too, when it stands below "Answer these questions". */
    private val task = Regex("""^\d{1,2}\s*[.):]\s*\S.*""")
    private val questionMark = Regex("""^(?:q(?:uestion|ues)?\s*\.?\s*\d+|q\s*[.:)]|question\s*[.:)]|प्रश्न\s*\d*\s*[.:)\-]|प्र\s*\.?\s*\d*\s*[.:)]).*""", RegexOption.IGNORE_CASE)
    private val answerMark = Regex("""^(?:ans(?:wer)?|a|उत्तर|उ)\s*\d*\s*[.:)\-].*""", RegexOption.IGNORE_CASE)
    private val answerKey = Regex("""^(?:answers?(?:\s+key)?|उत्तर\s*(?:कुंजी|माला)?)\s*[:.\-]*(?:\s*\(?1\s*[.):].*)?$""", RegexOption.IGNORE_CASE)
    private val gap = Regex("""_\s*_|\.{4,}|\s\.{3}(?:\s|$)|\[[^\[\]]+]|\(\s*\)""")
    private val questionThenAnswer = Regex(""".*[?？]\s+\S.*""")
    private val wordAndMeaning = Regex("""^(\p{L}[^=→:]{0,30}?)(?:\s+(?:-|—|–|=|->|→|:)|:)\s+\S.*|^(\p{L}[^=→:]{0,30}?)\s+[-—–]\p{L}.*""")
    private val pageNumber = Regex("""^(?:page\s*)?\d{1,3}$|^\D{3,50}\s\d{1,3}$|^\d{1,3}\s\D{3,50}$""", RegexOption.IGNORE_CASE)
    private val sentenceEnd = Regex(""".*[.?!।॥？)\]"”’]$""")

    private const val MIN_WORDS = 3
    private const val MAX_WORDS_IN_ITEM = 2
    private const val MAX_WORDS_BEFORE_MEANING = 4
    private const val MAX_WORDS_IN_KEY_LINE = 5
    private const val MIN_POEM_LINES = 4
    private const val MAX_WORDS_IN_POEM_LINE = 10
    private const val POEM_LINES_WITH_CAPITAL = 0.7

    /** Sorts the text of each page. A question that goes over to the next page stays whole. */
    fun sort(pages: List<String>): SortedLesson {
        val sorting = Sorting()
        pages.forEach { page ->
            val lines = page.lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.forEachIndexed { index, line ->
                val isEdge = index == 0 || index == lines.lastIndex
                if (isEdge && lines.size > 1 && pageNumber.matches(line)) sorting.leaveOut(line) else sorting.take(line)
            }
        }
        return sorting.finish()
    }

    /** The things to practise in [lines], read as one [kind]. */
    fun items(kind: String, lines: List<String>): List<LessonItem> {
        val hole = when (kind) {
            blanks -> " ____ "
            meanings -> " - "
            dictation -> ", "
            else -> " "
        }
        val text = lines.joinToString("\n") { it.replace("$HOLE", hole).trim() }
        if (kind == PlanTarget.POEM) return listOf(LessonItem(text, "")).filter { it.prompt.isNotBlank() }
        return StudyTextParser.parse(text, StudyQuestionType.fromStorage(kind)).map {
            LessonItem(if (kind == blanks) withGap(it.promptText, it.answerText) else it.promptText, it.answerText)
        }
    }

    /**
     * [sentence] with [GAP] where [missing] stands in it, so that the child does not read the answer.
     * Only when it stands there exactly once: the gap is never guessed, and a sentence that has one keeps it.
     */
    fun withGap(sentence: String, missing: String): String {
        val words = missing.trim(*wordEdges).split(spaces).filter { it.isNotEmpty() }
        if (GAP in sentence || words.isEmpty()) return sentence
        val word = Regex("""(?<![\p{L}\p{M}\d])${words.joinToString("""\s+""") { Regex.escape(it) }}(?![\p{L}\p{M}\d])""", RegexOption.IGNORE_CASE)
        return word.findAll(sentence).singleOrNull()?.let { sentence.replaceRange(it.range, GAP) } ?: sentence
    }

    /** Each word of [sentence] a person can tap as its missing word: the sentence with that word as the [GAP], and the word. */
    fun gapChoices(sentence: String): List<LessonItem> {
        val words = sentence.split(' ')
        return words.indices.mapNotNull { index ->
            val word = words[index].trim(*wordEdges)
            if (word.none(Char::isLetterOrDigit)) return@mapNotNull null
            LessonItem(words.mapIndexed { i, it -> if (i == index) it.replaceFirst(word, GAP) else it }.joinToString(" "), word)
        }
    }

    private val wordEdges = charArrayOf(' ', ',', '.', ':', ';', '!', '?', '-', '।', '"', '“', '”')
    private val spaces = Regex("""\s+""")

    /** What a line with a [HOLE] is, or `null` when the hole says nothing. A heading above knows better than the line. */
    private fun kindOfHole(line: String, heading: String?): String? {
        if (HOLE !in line) return null
        if (heading == blanks || heading == meanings || heading == dictation) return heading
        val pieces = line.split(HOLE)
        return when {
            line.endsWith('?') || heading == qa || heading == PlanTarget.POEM -> null
            pieces.size >= MIN_WORDS && pieces.all { wordsIn(it) <= MAX_WORDS_IN_ITEM } -> dictation
            numbered.matches(line) && sentenceEnd.matches(line) || wordsIn(pieces[0]) > MAX_WORDS_BEFORE_MEANING -> blanks
            else -> meanings
        }
    }

    private fun wordsIn(line: String) = line.split(' ', HOLE).count { word -> word.any(Char::isLetterOrDigit) }

    private class Group(val kind: String, val lines: MutableList<String>, var isUnsure: Boolean = false) {
        /** Puts a line that was too long for the page back together. */
        fun continueLast(line: String) {
            lines[lines.lastIndex] = "${lines.last()} $line"
        }
    }

    /** The state while going down the lines. */
    private class Sorting {
        private val groups = mutableListOf<Group>()
        private val leftOut = mutableListOf<String>()

        /** Lines that show no sign of what they are. Together they may be a poem or a list of words. */
        private val plain = mutableListOf<String>()
        private var heading: String? = null
        private var isInAnswerKey = false

        fun leaveOut(line: String) {
            leftOut += line
        }

        fun take(line: String) {
            val last = groups.lastOrNull().takeIf { plain.isEmpty() }
            val under = headings.firstOrNull { (_, words) -> words.matches(line) }?.first
            val holeKind = kindOfHole(line, heading)
            val isAnswer = answerMark.matches(line)
            when {
                answerKey.matches(line) && last?.kind == blanks -> {
                    isInAnswerKey = true
                    last.lines += line
                }
                under != null -> {
                    sortPlainLines()
                    heading = under
                    isInAnswerKey = false
                    leaveOut(line)
                }
                isInAnswerKey && !line.endsWith('?') && !gap.containsMatchIn(line) && wordsIn(line) <= MAX_WORDS_IN_KEY_LINE -> last!!.lines += line
                holeKind == dictation -> plain += line // sorted together with the lines around it
                gap.containsMatchIn(line) || holeKind == blanks ->
                    if (last?.kind == blanks && goesOn(last, line)) last.continueLast(line) else add(blanks, line)
                holeKind != null -> add(holeKind, line)
                endsQuestionAbove(line) -> Unit
                line.endsWith('?') || line.endsWith('？') || questionMark.matches(line) || questionThenAnswer.matches(line) -> add(qa, line)
                isAnswer && (last?.kind == qa || last?.kind == blanks) -> last!!.lines += line
                last != null && goesOn(last, line) -> if (last.kind == qa) last.lines += line else last.continueLast(line)
                isWordWithMeaning(line) -> add(meanings, line)
                // "is the king of the jungle.": the gap and the number before it were not seen.
                heading == blanks && !isInAnswerKey && line.first().isLowerCase() && sentenceEnd.matches(line) -> add(blanks, "$HOLE$line")
                last?.kind == blanks && heading == null && task.matches(line) && !sentenceEnd.matches(line) -> add(blanks, line)
                (heading == qa || heading == blanks) && task.matches(line) -> add(heading!!, line)
                last?.kind == qa && !numbered.matches(line) && (heading == qa || needsAnswer(last)) -> last.lines += line
                else -> plain += line
            }
        }

        fun finish(): SortedLesson {
            sortPlainLines()
            val merged = mutableListOf<Group>()
            groups.forEach { group ->
                val same = merged.firstOrNull { it.kind == group.kind && group.kind != PlanTarget.POEM && it.isUnsure == group.isUnsure }
                if (same != null) same.lines += group.lines else merged += group
            }
            merged.filter { it.kind == blanks }.forEach { openEnds(it.lines) }
            return SortedLesson(merged.map { LessonGroup(it.kind, it.lines, it.isUnsure) }, leftOut.map { it.replace(HOLE, ' ') })
        }

        /** "2. Birds build a": on a photo nothing stands after the last gap, so the sentence just stops. */
        private fun openEnds(lines: MutableList<String>) {
            for (index in lines.indices) {
                val line = lines[index]
                if (answerKey.matches(line)) return
                if (task.matches(line) && HOLE !in line && !gap.containsMatchIn(line) && !sentenceEnd.matches(line)) lines[index] = "$line$HOLE"
            }
        }

        private fun add(kind: String, line: String) {
            sortPlainLines()
            isInAnswerKey = false
            val last = groups.lastOrNull()
            if (last?.kind == kind) last.lines += line else groups += Group(kind, mutableListOf(line))
        }

        /** "1. Why do birds love the" / "banyan tree?": the first half waits among the plain lines or as an open question. */
        private fun endsQuestionAbove(line: String): Boolean {
            if (!line.endsWith('?') || numbered.matches(line) || questionMark.matches(line)) return false
            val waiting = plain.lastOrNull()
            if (waiting != null) {
                if (!numbered.matches(waiting) || sentenceEnd.matches(waiting)) return false
                plain.removeAt(plain.lastIndex)
                add(qa, "$waiting $line")
                return true
            }
            val last = groups.lastOrNull()?.takeIf { it.kind == qa } ?: return false
            val above = last.lines.last()
            if (answerMark.matches(above) || sentenceEnd.matches(above) || !(numbered.matches(above) || questionMark.matches(above))) return false
            last.continueLast(line)
            return true
        }

        /** The second line of an answer, a blank or a meaning. In English it begins with a small letter. */
        private fun goesOn(last: Group, line: String): Boolean {
            val above = last.lines.last()
            if (sentenceEnd.matches(above) || numbered.matches(line)) return false
            val isSmall = line.first().isLowerCase()
            val isHindi = PoemTextNormalizer.detectLanguageTag(line) == PoemTextNormalizer.LANG_HINDI
            return when (last.kind) {
                qa -> (isSmall || isHindi) && !line.endsWith('?')
                blanks, meanings -> isSmall && !isWordWithMeaning(line)
                else -> false
            }
        }

        private fun needsAnswer(group: Group) = items(qa, group.lines).lastOrNull()?.answer?.isEmpty() == true

        private fun isWordWithMeaning(line: String): Boolean {
            val word = wordAndMeaning.matchEntire(line.replaceFirst(Regex("""^\(?\d+\s*[.)]\s*|^[•*·\-]\s*"""), ""))?.groupValues?.drop(1)?.first { it.isNotEmpty() } ?: return false
            return wordsIn(word) <= MAX_WORDS_BEFORE_MEANING
        }

        private fun sortPlainLines() {
            if (plain.isEmpty()) return
            val lines = plain.toList()
            plain.clear()
            val words = lines.flatMap { it.split(',', ';', '،', HOLE) }.map { it.trim() }.filter { it.isNotEmpty() }
            val isWordList = words.size >= MIN_WORDS && words.all { wordsIn(it) <= MAX_WORDS_IN_ITEM }
            val isPoem = lines.size >= MIN_POEM_LINES && lines.all { wordsIn(it) <= MAX_WORDS_IN_POEM_LINE }
            when {
                heading == dictation && words.all { wordsIn(it) <= MAX_WORDS_IN_ITEM } -> groups += Group(dictation, lines.toMutableList())
                heading == PlanTarget.POEM && lines.size > 1 -> groups += Group(PlanTarget.POEM, lines.toMutableList())
                isWordList -> groups += Group(dictation, lines.toMutableList(), isUnsure = true)
                // A line of a story ends where the page ends. A line of a poem begins anew, in English with a capital.
                isPoem -> groups += Group(PlanTarget.POEM, lines.toMutableList(), isUnsure = lines.count { !it.first().isLowerCase() } < lines.size * POEM_LINES_WITH_CAPITAL)
                else -> leftOut += lines
            }
        }
    }
}
