package com.bolbuddy.core.domain

import java.text.Normalizer

/** One letter the child wrote, and whether it belongs in the word. */
data class SpelledLetter(val text: String, val isRight: Boolean)

/** A single wrong letter in a word that is otherwise right. */
data class SwappedLetter(val written: String, val expected: String)

/** How a spelled word compares with the right one. */
data class SpellingCheck(
    /** What the child wrote, letter by letter. */
    val letters: List<SpelledLetter>,
    val isRight: Boolean,
    val matchPercent: Int,
    /** Set when one swapped letter is the only mistake. */
    val swapped: SwappedLetter?,
)

/** Dictation: turns spoken letter names into letters, and compares them with the word. */
object Spelling {
    /** A Hindi letter keeps its vowel sign; a sign typed on its own still counts as written. */
    private val letter = Regex("""\p{L}\p{M}*|\p{M}+""")
    private val token = Regex("[A-Za-z0-9]+")
    private const val DOUBLE = "double"

    /**
     * Words the English recogniser writes for letter names. Taken from measured recordings: most letters arrive as
     * capitals ("S H E L T E R") and need no entry here.
     */
    private val soundsLike = mapOf(
        "be" to "b", "bee" to "b", "see" to "c", "sea" to "c", "dee" to "d", "ef" to "f", "eff" to "f", "gee" to "g",
        "eight" to "h", "8" to "h", "aitch" to "h", "haitch" to "h", "which" to "h", "each" to "h", "eye" to "i",
        "jay" to "j", "kay" to "k", "okay" to "k", "el" to "l", "ell" to "l", "em" to "m", "and" to "n", "en" to "n",
        "then" to "n", "nen" to "n", "oh" to "o", "pea" to "p", "pee" to "p", "queue" to "q", "cue" to "q", "are" to "r",
        "ess" to "s", "ness" to "s", "nes" to "s", "tea" to "t", "tee" to "t", "you" to "u", "we" to "v", "vee" to "v",
        "ex" to "x", "why" to "y", "zed" to "z", "zee" to "z",
    )

    /** The letters of [word] as a child sees them, small, without spaces or marks. */
    fun letters(word: String): List<String> =
        letter.findAll(Normalizer.normalize(word, Normalizer.Form.NFC).lowercase()).map { it.value }.toList()

    /**
     * The letters in what the English recogniser wrote. Whole words are left out: they are not letters, and the
     * child sees on the paper what is missing.
     */
    fun fromSpeech(transcript: String): String = buildString {
        var isDouble = false
        for (match in token.findAll(transcript)) {
            val word = match.value
            if (word.equals(DOUBLE, ignoreCase = true)) {
                isDouble = true
                continue
            }
            val heard = when {
                word.all { it.isUpperCase() } -> word.lowercase()
                else -> soundsLike[word.lowercase()] ?: word.lowercase().takeIf { it.length <= 2 && it.all(Char::isLetter) }.orEmpty()
            }
            when {
                !isDouble -> append(heard)
                heard == "u" -> append('w') // "double u"
                else -> append(heard.take(1)).append(heard)
            }
            isDouble = false
        }
    }

    /** Compares letter by letter, so that one missing letter does not make all the following ones wrong. */
    fun check(word: String, spelled: String): SpellingCheck {
        val expected = letters(word)
        val written = letters(spelled)
        // Fewest changes from the first i written to the first j expected letters.
        val changes = Array(written.size + 1) { i -> IntArray(expected.size + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..written.size) for (j in 1..expected.size) {
            val swap = if (written[i - 1] == expected[j - 1]) 0 else 1
            changes[i][j] = minOf(changes[i - 1][j - 1] + swap, changes[i - 1][j] + 1, changes[i][j - 1] + 1)
        }
        val isRight = BooleanArray(written.size)
        var swapped: SwappedLetter? = null
        var i = written.size
        var j = expected.size
        while (i > 0 && j > 0) {
            val swap = if (written[i - 1] == expected[j - 1]) 0 else 1
            when (changes[i][j]) {
                changes[i - 1][j - 1] + swap -> {
                    i--
                    j--
                    isRight[i] = swap == 0
                    if (swap == 1) swapped = SwappedLetter(written[i], expected[j])
                }
                changes[i - 1][j] + 1 -> i--
                else -> j--
            }
        }
        val mistakes = changes[written.size][expected.size]
        val longest = maxOf(written.size, expected.size, 1)
        return SpellingCheck(
            letters = written.mapIndexed { index, text -> SpelledLetter(text, isRight[index]) },
            isRight = mistakes == 0 && written.isNotEmpty(),
            matchPercent = (longest - mistakes) * 100 / longest,
            swapped = swapped.takeIf { mistakes == 1 },
        )
    }
}
