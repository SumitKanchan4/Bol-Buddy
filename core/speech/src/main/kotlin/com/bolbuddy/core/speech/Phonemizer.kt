package com.bolbuddy.core.speech

/** Phoneme symbols the voice model knows that count as vowels, for stress placement. */
private const val VOWELS = "aeiouæɑɐɒɔəɚɛɜɪʊʌᵻAIOWYQ"
private const val VOICELESS = "ptkfθ"
private const val SIBILANT = "szʃʒʧʤ"

private val LETTER_NAMES = mapOf(
    'a' to "ˈA", 'b' to "bˈi", 'c' to "sˈi", 'd' to "dˈi", 'e' to "ˈi", 'f' to "ˈɛf", 'g' to "ʤˈi",
    'h' to "ˈAʧ", 'i' to "ˈI", 'j' to "ʤˈA", 'k' to "kˈA", 'l' to "ˈɛl", 'm' to "ˈɛm", 'n' to "ˈɛn",
    'o' to "ˈO", 'p' to "pˈi", 'q' to "kjˈu", 'r' to "ˈɑɹ", 's' to "ˈɛs", 't' to "tˈi", 'u' to "jˈu",
    'v' to "vˈi", 'w' to "dˈʌbəljˌu", 'x' to "ˈɛks", 'y' to "wˈI", 'z' to "zˈi",
)

/** Spelling-to-sound rules for words not in the dictionary, mostly names. Longest match wins. */
private val GUESS_RULES = listOf(
    "tch" to "ʧ", "sch" to "sk", "chh" to "ʧ",
    "ch" to "ʧ", "sh" to "ʃ", "th" to "θ", "ph" to "f", "ck" to "k", "ng" to "ŋ", "qu" to "kw", "wh" to "w",
    "kh" to "k", "gh" to "ɡ", "bh" to "b", "dh" to "d", "jh" to "ʤ",
    "aa" to "ɑ", "ee" to "i", "ea" to "i", "iy" to "i", "oo" to "u", "ai" to "I", "ay" to "A", "ei" to "A", "ey" to "A", "oa" to "O",
    "ou" to "W", "ow" to "W", "au" to "ɔ", "aw" to "ɔ", "oi" to "Y", "oy" to "Y", "ie" to "i", "ue" to "u",
    "a" to "ɑ", "b" to "b", "c" to "k", "d" to "d", "e" to "ɛ", "f" to "f", "g" to "ɡ", "h" to "h", "i" to "ɪ",
    "j" to "ʤ", "k" to "k", "l" to "l", "m" to "m", "n" to "n", "o" to "O", "p" to "p", "q" to "k", "r" to "ɹ",
    "s" to "s", "t" to "t", "u" to "ʊ", "v" to "v", "w" to "w", "x" to "ks", "y" to "j", "z" to "z",
)

/**
 * Joins sentences into pieces of up to [max] symbols. The voice mumbles or rushes a very short piece
 * on its own ("Whoa!" is four symbols), so short sentences go along with their neighbours.
 */
internal fun bundle(sentences: List<String>, max: Int = 200): List<String> {
    val out = mutableListOf<String>()
    var cur = ""
    for (s in sentences) {
        cur = when {
            cur.isEmpty() -> s
            cur.length + 1 + s.length <= max -> "$cur $s"
            else -> { out += cur; s }
        }
    }
    if (cur.isNotEmpty()) out += cur
    return out
}

/**
 * Turns text into the sound symbols Kokoro was trained on, one string per sentence. Kokoro's own front end only
 * reads whole words from its dictionary and skips everything else, so words get endings by rule, compounds are
 * split and unknown names get a guess from their spelling.
 */
internal class Phonemizer(
    /** The sounds of a word in the dictionary, or `null`. */
    private val lexicon: (String) -> String?,
    /** Symbols the model knows; anything else is dropped. Null keeps everything (tests). */
    private val known: Set<Char>? = null,
) {

    fun sentences(text: String, hindi: Boolean): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        fun flush() {
            val s = sb.toString().trim()
            if (s.any { it.isLetter() }) out += s
            sb.clear()
        }
        val tokens = TOKEN.findAll(normalizeForSpeech(text, hindi)).map { it.value }.toList()
        val phones = tokens.map { tok ->
            if (tok[0].isLetter() || tok[0] == '\'' || HindiPhonemes.isHindi(tok)) {
                tok.split('-').filter { p -> p.any { it.isLetter() } }.joinToString(" ") { if (HindiPhonemes.isHindi(it)) HindiPhonemes.word(it) else word(it) }
            }
            else null
        }
        for ((i, tok) in tokens.withIndex()) {
            when {
                phones[i] != null -> {
                    // The next word, or null when a pause or the end comes first.
                    val next = (i + 1 until tokens.size).firstOrNull { !tokens[it].isBlank() }?.let { phones[it] }
                    val ph = inContext(tok, next) ?: phones[i]!!
                    if (ph.isNotEmpty()) {
                        if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(' ')
                        sb.append(ph)
                    }
                }
                tok.isBlank() -> if (sb.isNotEmpty()) sb.append(' ')
                tok == "..." || tok in PUNCT -> {
                    val p = when (tok) { "-", "–" -> ","; "..." -> "…"; "।", "॥" -> "."; else -> tok }
                    while (sb.endsWith(" ")) sb.setLength(sb.length - 1)
                    if (sb.isNotEmpty()) sb.append(p)
                    if (p in ".!?…") flush()
                }
                else -> Unit // quotes, brackets and symbols are not spoken
            }
        }
        flush()
        return if (known == null) out else out.map { s -> s.filter { it in known } }
    }

    /**
     * Short words that sound different depending on what follows, as the voice's own text system says them:
     * "the" is "thee" only before a vowel, "a" is "uh" rather than the letter name, "to" softens.
     */
    private fun inContext(tok: String, next: String?): String? {
        val nextVowel = next?.firstOrNull { it != 'ˈ' && it != 'ˌ' }?.let { it in VOWELS }
        return when (tok) {
            "a", "A" -> "ɐ"
            "an", "An" -> "ɐn"
            "I" -> "ˌI"
            "the", "The" -> if (nextVowel == true) "ði" else "ðə"
            "to", "To" -> when (nextVowel) { null -> "tu"; true -> "tʊ"; false -> "tə" }
            else -> null
        }
    }

    /** Phonemes for one word, never empty. */
    fun word(raw: String): String {
        val w = raw.trim('\'')
        val lower = w.lowercase()
        // Short all-caps words are initials: AM, TV, OK. Longer ones (NASA) are read as words when known.
        if (w.length in 2..3 && w.all { it.isUpperCase() }) return spell(lower)
        lexicon(lower)?.let { return it }
        if (w.length in 4..5 && w.all { it.isUpperCase() }) return spell(lower)
        return endings(lower) ?: compound(lower) ?: guess(lower)
    }

    private fun spell(w: String) = w.map { LETTER_NAMES[it] ?: "" }.joinToString(" ")

    /** Adds plural, possessive, past and -ing endings to a dictionary word. */
    private fun endings(w: String): String? {
        fun base(vararg candidates: String) = candidates.firstNotNullOfOrNull { lexicon(it) }
        if (w.endsWith("'s")) base(w.dropLast(2))?.let { return it + plural(it) }
        if (w.endsWith("s'")) base(w.dropLast(1))?.let { return it }
        if (w.endsWith("ies") && w.length > 4) base(w.dropLast(3) + "y")?.let { return it + "z" }
        if (w.endsWith("es") && w.length > 3) {
            val b = w.dropLast(2)
            if (b.endsWith("s") || b.endsWith("x") || b.endsWith("z") || b.endsWith("ch") || b.endsWith("sh")) {
                base(b)?.let { return it + "ᵻz" }
            }
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length > 2) base(w.dropLast(1))?.let { return it + plural(it) }
        if (w.endsWith("ied") && w.length > 4) base(w.dropLast(3) + "y")?.let { return it + "d" }
        if (w.endsWith("ed") && w.length > 3) {
            val b = w.dropLast(2)
            base(b, w.dropLast(1), undouble(b))?.let { return it + past(it) }
        }
        if (w.endsWith("ing") && w.length > 4) {
            val b = w.dropLast(3)
            base(b, b + "e", undouble(b))?.let { return it + "ɪŋ" }
        }
        if (w.endsWith("ly") && w.length > 4) base(w.dropLast(2))?.let { return it + "li" }
        return null
    }

    private fun undouble(b: String) = if (b.length > 2 && b[b.length - 1] == b[b.length - 2]) b.dropLast(1) else b

    private fun plural(ph: String): String {
        val last = ph.lastOrNull { it.isLetter() } ?: return "z"
        return when { last in SIBILANT -> "ᵻz"; last in VOICELESS -> "s"; else -> "z" }
    }

    private fun past(ph: String): String {
        val last = ph.lastOrNull { it.isLetter() } ?: return "d"
        return when { last == 't' || last == 'd' -> "ᵻd"; last in VOICELESS || last in "sʃʧ" -> "t"; else -> "d" }
    }

    /** "notebook" -> "note" + "book". */
    private fun compound(w: String): String? {
        for (i in 3..w.length - 3) {
            val a = lexicon(w.substring(0, i)) ?: continue
            val b = lexicon(w.substring(i)) ?: endings(w.substring(i)) ?: continue
            return a + b.replace('ˈ', 'ˌ')
        }
        return null
    }

    /** A spelling-based guess with stress on the first vowel, e.g. "aarav" -> "ˈɑɹɑv". */
    fun guess(w: String): String {
        val letters = w.filter { it in 'a'..'z' }
        val sb = StringBuilder()
        var i = 0
        while (i < letters.length) {
            // Doubled consonants sound once; a final silent e after a consonant is dropped.
            if (i > 0 && letters[i] == letters[i - 1] && letters[i] !in "aeiou") { i++; continue }
            if (i == letters.length - 1 && letters[i] == 'e' && letters.length > 3 && letters[i - 1] !in "aeiou") break
            val c = letters[i]
            val next = letters.getOrNull(i + 1)
            if (c == 'c' && next != null && next in "eiy") { sb.append('s'); i++; continue }
            if (c == 'y' && i > 0) { sb.append(if (i == letters.length - 1) "i" else "ɪ"); i++; continue }
            val (pattern, sound) = GUESS_RULES.first { letters.startsWith(it.first, i) }
            sb.append(sound)
            i += pattern.length
        }
        val v = sb.indexOfFirst { it in VOWELS }
        if (v >= 0) sb.insert(v, 'ˈ')
        return sb.toString()
    }

    companion object {
        private const val PUNCT = ",.!?;:…—–-।॥"
        // Words may carry Devanagari vowel signs, which are marks rather than letters.
        private val TOKEN = Regex("[\\p{L}\\p{M}'][\\p{L}\\p{M}'\\-]*|\\.\\.\\.|[,.!?;:…—–।॥-]|\\s+|.")
    }
}

/** About three seconds of speech: short enough to be heard soon, long enough to sound natural. */
private const val MAX_PIECE = 40

/** The voice mumbles or rushes anything shorter on its own, so it is said together with its neighbour. */
private const val MIN_PIECE = 12

/** [sentences] as the pieces the voice makes one after the other: long sentences are cut at their commas. */
internal fun speechPieces(sentences: List<String>): List<String> =
    sentences.flatMap { sentence ->
        if (sentence.length <= MAX_PIECE) listOf(sentence) else bundle(sentence.split(Regex("(?<=[,;:]) ")), MAX_PIECE)
    }.fold(emptyList()) { pieces, next ->
        val last = pieces.lastOrNull()
        if (last != null && (last.length < MIN_PIECE || next.length < MIN_PIECE)) pieces.dropLast(1) + "$last $next" else pieces + next
    }
