package com.bolbuddy.core.speech

/**
 * Hindi pronunciation for the Kokoro voice. Its Hindi voices learned from espeak-ng's way of writing Hindi
 * sounds; espeak-ng itself can't ship here (GPL), so these rules write the same symbols.
 * Devanagari mostly spells what is said. The main exceptions are handled: the built-in "a" after each
 * consonant goes silent at the end of a word and between some consonants, nasal marks become nasal vowels
 * or a matching n/m sound, and one syllable per word is stressed.
 */
internal object HindiPhonemes {

    /** ड़ and ढ़. The voice learned them as "r." and not as the usual ɽ, which it says like ड (ADR-016). */
    private const val FLAP = "r."
    private const val BREATHY_FLAP = "r.ʰ"

    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kʰ", 'ग' to "ɡ", 'घ' to "ɡʰ", 'ङ' to "ŋ",
        'च' to "c", 'छ' to "cʰ", 'ज' to "ɟ", 'झ' to "ɟʰ", 'ञ' to "ɲ",
        'ट' to "ʈ", 'ठ' to "ʈʰ", 'ड' to "ɖ", 'ढ' to "ɖʰ", 'ण' to "ɳ",
        'त' to "t", 'थ' to "tʰ", 'द' to "d", 'ध' to "dʰ", 'न' to "n",
        'प' to "p", 'फ' to "pʰ", 'ब' to "b", 'भ' to "bʰ", 'म' to "m",
        'य' to "j", 'र' to "ɾ", 'ल' to "l", 'व' to "ʋ", 'श' to "ʃ", 'ष' to "ʂ", 'स' to "s", 'ह' to "h",
        // Letters with the nukta dot, written as one character: क़ ख़ ग़ ज़ ड़ ढ़ फ़ य़.
        '\u0958' to "q", '\u0959' to "x", '\u095A' to "ɣ", '\u095B' to "z", '\u095C' to FLAP, '\u095D' to BREATHY_FLAP, '\u095E' to "f", '\u095F' to "j",
    )

    /** The sound a consonant takes with the nukta dot, written as two characters. */
    private val NUKTA = mapOf("k" to "q", "kʰ" to "x", "ɡ" to "ɣ", "ɟ" to "z", "ɖ" to FLAP, "ɖʰ" to BREATHY_FLAP, "pʰ" to "f")

    private val VOWELS = mapOf(
        'अ' to "ʌ", 'आ' to "aː", 'इ' to "ɪ", 'ई' to "iː", 'उ' to "ʊ", 'ऊ' to "uː",
        'ए' to "eː", 'ऐ' to "ɛː", 'ओ' to "oː", 'औ' to "ɔː", 'ऑ' to "ɔ", 'ऍ' to "ɛ",
    )
    private val SIGNS = mapOf(
        'ा' to "aː", 'ि' to "ɪ", 'ी' to "iː", 'ु' to "ʊ", 'ू' to "uː",
        'े' to "eː", 'ै' to "ɛː", 'ो' to "oː", 'ौ' to "ɔː", 'ॉ' to "ɔ", 'ॅ' to "ɛ",
    )
    private const val RI = 'ऋ' // a vowel letter, said ɾɪ
    private const val RI_SIGN = 'ृ'
    private const val VIRAMA = '्'
    private const val ANUSVARA = 'ं'
    private const val CHANDRABINDU = 'ँ'
    private const val VISARGA = 'ः'
    private const val NUKTA_SIGN = '़'

    /** Short words said without stress, as espeak-ng says them. */
    private val UNSTRESSED = setOf(
        "है", "हैं", "हूँ", "हूं", "हो", "को", "का", "की", "के", "में", "से", "ने", "पर", "और", "मैं", "तो", "भी", "ही",
        "था", "थी", "थे", "कि", "जो", "वह", "यह", "न", "ना", "क्या", "तुम्हारा",
    )

    private class Unit(var sound: String, val vowel: Boolean, val inherent: Boolean = false, var nasal: Boolean = false) {
        /** Long vowels weigh more for stress, even after a nasal one is said short. */
        val long = 'ː' in sound
    }

    /** True for a word with Devanagari letters; the danda full stops (। ॥) are punctuation. */
    fun isHindi(word: String) = word.any { it in '\u0900'..'\u097F' && it != '।' && it != '॥' }

    /** Phonemes for one Devanagari word. */
    fun word(w: String): String {
        val units = parse(w)
        deleteSchwas(units)
        nasalize(units)
        // A final -अय is said ɛj, as in समय and विद्यालय.
        if (units.size >= 3 && units.last().sound == "j" && units[units.size - 2].inherent) units[units.size - 2].sound = "ɛ"
        return stress(units, stressed = w !in UNSTRESSED)
    }

    private fun parse(w: String): MutableList<Unit> {
        val units = mutableListOf<Unit>()
        var i = 0
        while (i < w.length) {
            val ch = w[i]
            val cons = CONSONANTS[ch]
            when {
                cons != null -> {
                    var sound = cons
                    var j = i + 1
                    if (w.getOrNull(j) == NUKTA_SIGN) { sound = NUKTA[sound] ?: sound; j++ }
                    units += Unit(sound, vowel = false)
                    val next = w.getOrNull(j)
                    when {
                        next == VIRAMA -> j++
                        next == RI_SIGN -> { units += Unit("ɾ", vowel = false); units += Unit("ɪ", vowel = true); j++ }
                        next != null && next in SIGNS -> { units += Unit(SIGNS.getValue(next), vowel = true); j++ }
                        else -> units += Unit("ə", vowel = true, inherent = true)
                    }
                    i = j
                    continue
                }
                ch == RI -> { units += Unit("ɾ", vowel = false); units += Unit("ɪ", vowel = true) }
                ch in VOWELS -> units += Unit(VOWELS.getValue(ch), vowel = true)
                ch == ANUSVARA || ch == CHANDRABINDU -> units.lastOrNull { it.vowel }?.nasal = true
                ch == VISARGA -> units += Unit("h", vowel = false)
                else -> Unit // other marks are not spoken
            }
            i++
        }
        // क्ष is said kʃ and ज्ञ ɡj, as most Hindi speakers say them.
        for (k in 1 until units.size) {
            val a = units[k - 1]
            val b = units[k]
            if (a.sound == "k" && !a.vowel && b.sound == "ʂ") b.sound = "ʃ"
            if (a.sound == "ɟ" && !a.vowel && b.sound == "ɲ") { a.sound = "ɡ"; b.sound = "j" }
        }
        return units
    }

    /**
     * The built-in "a" goes silent at the end of a word (कमल: kəməl) and, from the right, between
     * single consonants that have vowels on both sides (कमला: kəmlaː, समझना: səməɟʰnaː).
     */
    private fun deleteSchwas(u: MutableList<Unit>) {
        val last = u.lastIndex
        if (last >= 2 && u[last].inherent && !u[last].nasal) {
            // Kept after a cluster ending in r, y or v: मित्र, सत्य.
            val cluster = !u[last - 2].vowel && u[last - 1].sound in setOf("ɾ", "j", "ʋ")
            if (!cluster) u.removeAt(last)
        }
        // A final consonant plus m or n gets a short a between them in speech: ख़त्म is xətəm, जन्म ɟənəm.
        val end = u.lastIndex
        if (end >= 2 && !u[end].vowel && !u[end - 1].vowel && u[end].sound in setOf("m", "n") &&
            u[end - 1].sound !in setOf("m", "n", "ŋ", "ɲ", "ɳ")
        ) {
            u.add(end, Unit("ə", vowel = true))
        }
        var i = u.lastIndex - 2
        while (i >= 2) {
            val s = u[i]
            // Kept next to h, as in रहना and पहला, the way the voice learned Hindi.
            if (s.inherent && !s.nasal && !u[i - 1].vowel && u[i - 2].vowel && u[i - 1].sound != "h" &&
                !u[i + 1].vowel && u.getOrNull(i + 2)?.vowel == true
            ) {
                u.removeAt(i)
            }
            i--
        }
    }

    /**
     * A nasal mark before a stop becomes that stop's own nasal (संगीत: səŋɡiːt, हिंदी: hɪndi);
     * elsewhere it makes the vowel nasal, and long nasal vowels come out short, as in espeak-ng (हाँ: hã).
     */
    private fun nasalize(u: MutableList<Unit>) {
        var i = 0
        while (i < u.size) {
            val v = u[i]
            if (v.vowel && v.nasal) {
                val next = u.getOrNull(i + 1)
                val nasal = next?.takeIf { !it.vowel }?.let { homorganic(it.sound) }
                if (nasal != null) {
                    v.nasal = false
                    u.add(i + 1, Unit(nasal, vowel = false))
                } else {
                    val base = if (v.sound == "eː") "e" else v.sound.removeSuffix("ː")
                    v.sound = base + "̃" + if (v.sound == "eː") "ː" else ""
                }
            }
            i++
        }
    }

    private fun homorganic(c: String): String? = when (c.removeSuffix("ʰ")) {
        "k", "ɡ" -> "ŋ"
        "c", "ɟ" -> "ɲ"
        "ʈ", "ɖ" -> "ɳ"
        "t", "d" -> "n"
        "p", "b" -> "m"
        else -> null
    }

    /**
     * Stresses the heaviest syllable: a long vowel weighs more than a short one closed by a consonant.
     * The last syllable counts only when it is both long and closed (किताब: kɪtˈaːb).
     */
    private fun stress(u: MutableList<Unit>, stressed: Boolean): String {
        val nuclei = u.indices.filter { u[it].vowel }
        if (nuclei.isEmpty()) return u.joinToString("") { it.sound }
        var target = -1
        if (stressed) {
            val weights = nuclei.mapIndexed { n, v ->
                val between = (nuclei.getOrNull(n + 1) ?: u.size) - v - 1
                val coda = if (n == nuclei.lastIndex) between > 0 else between >= 2
                // Light 2, closed short 3, long 4, long and closed 5.
                (if (u[v].long) 4 else 2) + (if (coda) 1 else 0)
            }
            var best = -1
            for (n in nuclei.indices) {
                val final = n == nuclei.lastIndex
                if (final && nuclei.size > 1 && weights[n] < 5) continue
                // Ties go right, except between light syllables, which go left (रहना: ɾˈʌhənaː).
                if (best < 0 || weights[n] > weights[best] || weights[n] == weights[best] && weights[n] > 2) best = n
            }
            target = nuclei[best]
        }
        val sb = StringBuilder()
        for ((i, unit) in u.withIndex()) {
            if (i == target) {
                sb.append('ˈ')
                sb.append(if (unit.sound == "ə") "ʌ" else unit.sound)
            } else if (unit.vowel && i == u.lastIndex && unit.sound == "iː") {
                sb.append('i') // a final long i is said short
            } else if (!unit.vowel && i > 0 && !u[i - 1].vowel && u[i - 1].sound == unit.sound) {
                sb.append('ː') // a doubled consonant is one long one: पच्चीस -> pəcːiːs
            } else {
                sb.append(unit.sound)
            }
        }
        return sb.toString()
    }
}
