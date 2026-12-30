package com.bolbuddy.core.domain

/**
 * Writes down what a parent or child dictates the way it would stand in a notebook, so that [LessonSorter] can read it.
 * Without a chosen kind they say "question" and "answer", "brave means not afraid", or "blank" or "dash" for a gap.
 * Blanks and meanings are read one after the other; the missing word may follow its sentence, or a person taps it later.
 */
object SpokenLesson {
    private fun word(words: String) = """(?<![\p{L}\p{M}])(?:$words)(?![\p{L}\p{M}])"""
    private val ignoreCase = setOf(RegexOption.IGNORE_CASE)

    private val questionOrAnswer = Regex("""(${word("questions?|प्रश्न|सवाल")})|(${word("answers?|उत्तर|जवाब")})""", ignoreCase)
    private val gap = Regex(word("blanks?|dash|खाली जगह|रिक्त स्थान|डैश|ब्लैंक"), ignoreCase)
    private const val MEANS = "means|का मतलब|का अर्थ|मतलब|यानी"
    private val means = Regex("""^(.{1,40}?)\s+${word(MEANS)}[\s,:]*(.+)$""", ignoreCase)
    private val meansWord = Regex(word(MEANS), ignoreCase)
    private val endsWithMeans = Regex("""${word(MEANS)}[\s,:;.।-]*$""", ignoreCase)
    internal val betweenSentences = Regex("""(?<=[.?!।])\s+""")
    private val punctuation = charArrayOf(' ', ',', '.', ':', ';', '-', '।')
    private const val MAX_WORDS_IN_GAP = 3

    /** "प्रश्न 1" and "उत्तर" stand on the page, so they are read out too. */
    private const val NUMBER = """(?:\s*(?:number|नंबर))?(?:\s*(?:\d+|one|two|three|four|five|six|seven|eight|nine|ten|एक|दो|तीन|चार|पाँच|पांच|छह|छः|सात|आठ|नौ|दस)(?![\p{L}\p{M}]))?"""
    private val questionLabel = Regex("""^${word("question|प्रश्न|सवाल")}$NUMBER""", ignoreCase)

    /** "उत्तर" is also the north: "उत्तर दिशा में". */
    private val answerLabel = Regex("""^${word("answer|उत्तर|जवाब")}(?!\s+(?:दिशा|भारत|प्रदेश|की ओर|में|से|कोरिया|अमेरिका))$NUMBER""", ignoreCase)

    /**
     * What was said, as a lesson. [kind] is what the speaker chose, or `null` to work it out from the words.
     * Questions are said in turns, so [utterances] are a question, its answer, the next question and so on.
     */
    fun write(utterances: List<String>, kind: String? = null): SortedLesson {
        if (kind == StudyQuestionType.QA.name) return SortedLesson(listOf(LessonGroup(kind, inTurns(utterances))), emptyList())
        val said = utterances.map { it.trim() }.filter { it.isNotEmpty() }
        return when (kind) {
            null -> LessonSorter.sort(listOf((byCues(said) ?: withGaps(said, isChosen = false) ?: withMeanings(said) ?: said).joinToString("\n")))
            StudyQuestionType.FILL_BLANK.name -> SortedLesson(listOf(LessonGroup(kind, withGaps(said, isChosen = true) ?: said)), emptyList())
            StudyQuestionType.WORD_MEANING.name -> meanings(said)
            else -> SortedLesson(listOf(LessonGroup(kind, said)), emptyList())
        }
    }

    /** A question, its answer, the next question and so on. Nothing in them is searched for signal words, only the labels of the page go. A turn may be empty. */
    private fun inTurns(turns: List<String>): List<String> = turns.mapIndexedNotNull { index, said ->
        val isQuestion = index % 2 == 0
        val text = said.trim().replaceFirst(if (isQuestion) questionLabel else answerLabel, "")
        if (!hasWords(text)) null else if (isQuestion) question(text) else answer(text)
    }

    private fun hasWords(text: String) = text.any(Char::isLetterOrDigit)

    /**
     * "brave means not afraid", one after the other. A pause after "means" keeps the pair together. What is not one word
     * and its meaning, such as two pairs said in one breath, is left out for a person to look at: never lost, never guessed.
     */
    private fun meanings(said: List<String>): SortedLesson {
        val joined = said.fold(mutableListOf<String>()) { parts, part ->
            if (parts.isNotEmpty() && endsWithMeans.containsMatchIn(parts.last())) parts[parts.lastIndex] = "${parts.last().trimEnd(*punctuation)} $part" else parts += part
            parts
        }
        val lines = mutableListOf<String>()
        val leftOut = mutableListOf<String>()
        sentences(joined).forEach { sentence ->
            val pair = means.matchEntire(sentence)
            val meaning = pair?.groupValues?.get(2)?.trim(*punctuation).orEmpty()
            if (pair == null || !hasWords(meaning) || meansWord.containsMatchIn(meaning)) leftOut += sentence else lines += "${pair.groupValues[1].trim(*punctuation)} - $meaning"
        }
        return SortedLesson(listOf(LessonGroup(StudyQuestionType.WORD_MEANING.name, lines)), leftOut)
    }

    private fun question(text: String) = "Q. " + text.trim(*punctuation).let { if (it.endsWith('?')) it else "$it?" }

    private fun answer(text: String) = "Ans. " + text.trimStart(*punctuation)

    /** `null` unless both words were said, because either may simply be part of a sentence. */
    private fun byCues(said: List<String>): List<String>? {
        val text = said.joinToString(" ")
        val cues = questionOrAnswer.findAll(text).toList()
        if (cues.firstOrNull()?.groups?.get(1) == null || cues.none { it.groups[2] != null }) return null
        return cues.mapIndexedNotNull { index, cue ->
            val words = text.substring(cue.range.last + 1, cues.getOrNull(index + 1)?.range?.first ?: text.length).trim()
            if (words.none(Char::isLetterOrDigit)) null else if (cue.groups[1] != null) question(words) else answer(words)
        }
    }

    private fun sentences(said: List<String>) = said.flatMap { it.split(betweenSentences) }.filter { it.isNotBlank() }

    /**
     * One line per sentence, with "blank" or "dash" said for its gap. A few words after a sentence are its missing word.
     * When the speaker chose blanks ([isChosen]) no "blank" is needed: the missing word is found once in the sentence before it.
     * Pairs are found by their words, not by their order, so a pause never shifts the ones after it.
     */
    private fun withGaps(said: List<String>, isChosen: Boolean): List<String>? {
        val sentences = sentences(said)
        if (!isChosen && sentences.none { gap.containsMatchIn(it) }) return null
        val lines = mutableListOf<String>()
        var isWaiting = false
        sentences.forEach { sentence ->
            val missing = sentence.replaceFirst(questionOrAnswer, "").trim(*punctuation)
            val withGap = if (isWaiting && hasWords(missing) && missing.split(' ').size <= MAX_WORDS_IN_GAP) LessonSorter.withGap(lines.last(), missing) else null
            when {
                gap.containsMatchIn(sentence) -> lines += gap.replaceFirst(sentence, LessonSorter.GAP)
                withGap != null && LessonSorter.GAP in withGap -> lines[lines.lastIndex] = "$withGap ($missing)"
                else -> lines += sentence
            }
            isWaiting = gap.containsMatchIn(sentence) || (isChosen && lines.last() == sentence)
        }
        return lines
    }

    private fun withMeanings(said: List<String>): List<String>? {
        val lines = sentences(said).map { sentence ->
            means.matchEntire(sentence)?.let { "${it.groupValues[1].trim(*punctuation)} - ${it.groupValues[2].trim(*punctuation)}" to true } ?: (sentence to false)
        }
        return lines.map { it.first }.takeIf { lines.any { (_, isMeaning) -> isMeaning } }
    }
}
