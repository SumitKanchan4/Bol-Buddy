package com.bolbuddy.core.domain

/**
 * Writes down what a parent or child dictates the way it would stand in a notebook, so that [LessonSorter] can read it.
 * They say "question" and "answer", "brave means not afraid", or "blank" for a gap followed by the missing word.
 */
object SpokenLesson {
    private fun word(words: String) = """(?<![\p{L}\p{M}])(?:$words)(?![\p{L}\p{M}])"""
    private val ignoreCase = setOf(RegexOption.IGNORE_CASE)

    private val questionOrAnswer = Regex("""(${word("questions?|प्रश्न|सवाल")})|(${word("answers?|उत्तर|जवाब")})""", ignoreCase)
    private val gap = Regex(word("blank|खाली जगह|रिक्त स्थान"), ignoreCase)
    private val means = Regex("""^(.{1,40}?)\s+${word("means|का मतलब|का अर्थ|मतलब|यानी")}[\s,:]*(.+)$""", ignoreCase)
    internal val betweenSentences = Regex("""(?<=[.?!।])\s+""")
    private val punctuation = charArrayOf(' ', ',', '.', ':', ';', '-', '।')
    private const val MAX_WORDS_IN_GAP = 3

    /** "प्रश्न 1" and "उत्तर" stand on the page, so they are read out too. */
    private const val NUMBER = """(?:\s*(?:number|नंबर))?(?:\s*(?:\d+|one|two|three|four|five|six|seven|eight|nine|ten|एक|दो|तीन|चार|पाँच|पांच|छह|छः|सात|आठ|नौ|दस)(?![\p{L}\p{M}]))?"""
    private val questionLabel = Regex("""^${word("question|प्रश्न|सवाल")}$NUMBER""", ignoreCase)

    /** "उत्तर" is also the north: "उत्तर दिशा में". */
    private val answerLabel = Regex("""^${word("answer|उत्तर|जवाब")}(?!\s+(?:दिशा|भारत|प्रदेश|की ओर|में|से|कोरिया|अमेरिका))$NUMBER""", ignoreCase)

    /** One line per thing said. [kind] is what the speaker chose, or `null` to work it out from the words. */
    fun write(utterances: List<String>, kind: String? = null): List<String> {
        if (kind == StudyQuestionType.QA.name) return inTurns(utterances)
        val said = utterances.map { it.trim() }.filter { it.isNotEmpty() }
        return when (kind) {
            StudyQuestionType.DICTATION.name, PlanTarget.POEM -> said
            StudyQuestionType.FILL_BLANK.name -> withGaps(said) ?: said
            StudyQuestionType.WORD_MEANING.name -> withMeanings(said) ?: said
            else -> byCues(said) ?: withGaps(said) ?: withMeanings(said) ?: said
        }
    }

    /** A question, its answer, the next question and so on. Nothing in them is searched for signal words. A turn may be empty. */
    fun inTurns(turns: List<String>): List<String> = turns.mapIndexedNotNull { index, said ->
        val isQuestion = index % 2 == 0
        val text = said.trim().replaceFirst(if (isQuestion) questionLabel else answerLabel, "")
        if (text.none(Char::isLetterOrDigit)) null else if (isQuestion) question(text) else answer(text)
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

    private fun withGaps(said: List<String>): List<String>? {
        val sentences = sentences(said)
        if (sentences.none { gap.containsMatchIn(it) }) return null
        val lines = mutableListOf<String>()
        var isWaiting = false
        sentences.forEach { sentence ->
            val missing = sentence.replaceFirst(questionOrAnswer, "").trim(*punctuation)
            if (gap.containsMatchIn(sentence)) {
                lines += gap.replaceFirst(sentence, "____")
                isWaiting = true
            } else if (isWaiting && missing.split(' ').size <= MAX_WORDS_IN_GAP) {
                lines[lines.lastIndex] = "${lines.last()} ($missing)"
                isWaiting = false
            } else {
                lines += sentence
                isWaiting = false
            }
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
