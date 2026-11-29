package com.bolbuddy.core.domain

/**
 * Token types produced by [IndianCadenceNormalizer] from raw ASR transcripts.
 */
sealed interface SpokenToken {
    /** A parsed integer value (`0..999`) with the raw word span index it originated from. */
    data class Number(val value: Int, val rawEndIndex: Int) : SpokenToken

    /** An Indian table recitation connector word (`za`, `ja`, `are`, `the`, `into`, `times`, etc.). */
    data class Connector(val rawEndIndex: Int) : SpokenToken

    /** Any unrecognized or filler word (`[unk]`, `uh`, etc.) preserved to prevent accidental number merging. */
    data class Noise(val raw: String, val rawEndIndex: Int) : SpokenToken
}

/**
 * Normalizes noisy Indian English ASR transcripts (e.g., `"to tuza for"`, `"2 2 ja 4"`,
 * `"fifteen eight za one twenty"`) into structured [SpokenToken] sequences suitable for table matching.
 */
object IndianCadenceNormalizer {

    private val unitWords = mapOf(
        "zero" to 0,
        "oh" to 0,
        "one" to 1,
        "won" to 1,
        "two" to 2,
        "to" to 2,
        "too" to 2,
        "tu" to 2,
        "do" to 2,
        "three" to 3,
        "tree" to 3,
        "four" to 4,
        "for" to 4,
        "fore" to 4,
        "five" to 5,
        "fife" to 5,
        "six" to 6,
        "sicks" to 6,
        "sex" to 6,
        "seven" to 7,
        "eight" to 8,
        "ate" to 8,
        "ait" to 8,
        "nine" to 9,
        "nein" to 9,
    )

    private val teenWords = mapOf(
        "ten" to 10,
        "tin" to 10,
        "eleven" to 11,
        "twelve" to 12,
        "thirteen" to 13,
        "fourteen" to 14,
        "fifteen" to 15,
        "sixteen" to 16,
        "seventeen" to 17,
        "eighteen" to 18,
        "nineteen" to 19,
    )

    private val tensWords = mapOf(
        "twenty" to 20,
        "thirty" to 30,
        "forty" to 40,
        "fourty" to 40,
        "fifty" to 50,
        "sixty" to 60,
        "seventy" to 70,
        "eighty" to 80,
        "ninety" to 90,
    )

    /**
     * Fused single-token ASR outputs common when kids say `"one-za"`, `"two-za"`, `"twos"`, etc.
     * Maps directly to `(multiplier, includesConnector = true)`.
     */
    private val fusedMultiplierTokens = mapOf(
        "wanza" to 1,
        "oneza" to 1,
        "ones" to 1,
        "tuza" to 2,
        "twoza" to 2,
        "toza" to 2,
        "twos" to 2,
        "threeza" to 3,
        "threza" to 3,
        "treeza" to 3,
        "threes" to 3,
        "fourza" to 4,
        "forza" to 4,
        "fours" to 4,
        "fiveza" to 5,
        "fiza" to 5,
        "fives" to 5,
        "sixza" to 6,
        "sixa" to 6,
        "sixes" to 6,
        "sevenza" to 7,
        "sevens" to 7,
        "eightza" to 8,
        "ateza" to 8,
        "eights" to 8,
        "nineza" to 9,
        "nines" to 9,
        "tenza" to 10,
        "tens" to 10,
    )

    private val connectorWords = setOf(
        "za", "ja", "jha", "jar", "job", "sha", "sa", "ya", "cha", "da", "ta", "la", "ka", "ge", "ha",
        "ze", "zee", "ji", "jee", "the", "are", "is", "a", "so", "say",
        "into", "times", "multiply", "multiplied", "by", "equals", "equal",
    )

    private enum class AtomicKind { NUMBER, TENS, UNIT, HUNDRED, AND, CONNECTOR, NOISE }

    private data class AtomicToken(
        val kind: AtomicKind,
        val value: Int = 0,
        val raw: String = "",
        val rawIndex: Int,
        val attachedConnector: Boolean = false,
    )

    /**
     * Tokenizes [transcript] into normalized [SpokenToken]s, combining compound numbers
     * while preserving multiplier boundaries before cadence connectors (e.g., `"twenty four za eighty"` -> `20, 4, Connector, 80`).
     */
    fun normalize(transcript: String): List<SpokenToken> {
        if (transcript.isBlank()) return emptyList()

        val rawParts = splitRawWords(transcript)
        val atoms = expandAtomicTokens(rawParts)
        return combineCompoundNumbers(atoms)
    }

    private fun splitRawWords(transcript: String): List<String> {
        return transcript
            .lowercase()
            .replace("×", " x ")
            .replace("*", " x ")
            .replace("=", " equals ")
            // Whisper frequently transcribes Indian "two-za / threes-a" as possessives ("2's", "two's", "three's")
            .replace(Regex("\\b(\\d+)'s\\b"), "$1 are")
            .replace("'s", "s")
            .split(Regex("[\\s,;:.!?\"'()/]+"))
            .flatMap { token ->
                when {
                    token.isBlank() -> emptyList()
                    token == "[unk]" -> listOf("[unk]")
                    // Separate embedded hyphens/multiplication signs like "two-za" or "2x3"
                    token.contains('-') -> token.split('-').filter { it.isNotBlank() }
                    Regex("^\\d+x\\d+$").matches(token) -> {
                        val parts = token.split('x')
                        listOf(parts[0], "into", parts[1])
                    }
                    else -> listOf(token)
                }
            }
    }

    private fun expandAtomicTokens(words: List<String>): List<AtomicToken> {
        val out = ArrayList<AtomicToken>(words.size)
        words.forEachIndexed { idx, word ->
            val numeric = word.toIntOrNull()
            when {
                numeric != null -> {
                    val kind = when {
                        numeric in 1..9 -> AtomicKind.UNIT
                        numeric in listOf(20, 30, 40, 50, 60, 70, 80, 90) -> AtomicKind.TENS
                        else -> AtomicKind.NUMBER
                    }
                    out.add(AtomicToken(kind = kind, value = numeric, raw = word, rawIndex = idx))
                }
                word in unitWords -> {
                    val v = unitWords.getValue(word)
                    val kind = if (v in 1..9) AtomicKind.UNIT else AtomicKind.NUMBER
                    out.add(AtomicToken(kind = kind, value = v, raw = word, rawIndex = idx))
                }
                word in teenWords -> {
                    out.add(
                        AtomicToken(
                            kind = AtomicKind.NUMBER,
                            value = teenWords.getValue(word),
                            raw = word,
                            rawIndex = idx,
                        ),
                    )
                }
                word in tensWords -> {
                    out.add(
                        AtomicToken(
                            kind = AtomicKind.TENS,
                            value = tensWords.getValue(word),
                            raw = word,
                            rawIndex = idx,
                        ),
                    )
                }
                word == "hundred" -> {
                    out.add(AtomicToken(kind = AtomicKind.HUNDRED, value = 100, raw = word, rawIndex = idx))
                }
                word == "and" -> {
                    out.add(AtomicToken(kind = AtomicKind.AND, raw = word, rawIndex = idx))
                }
                word in fusedMultiplierTokens -> {
                    val v = fusedMultiplierTokens.getValue(word)
                    out.add(
                        AtomicToken(
                            kind = AtomicKind.UNIT,
                            value = v,
                            raw = word,
                            rawIndex = idx,
                            attachedConnector = true,
                        ),
                    )
                    out.add(AtomicToken(kind = AtomicKind.CONNECTOR, raw = word, rawIndex = idx))
                }
                word in connectorWords -> {
                    out.add(AtomicToken(kind = AtomicKind.CONNECTOR, raw = word, rawIndex = idx))
                }
                else -> {
                    out.add(AtomicToken(kind = AtomicKind.NOISE, raw = word, rawIndex = idx))
                }
            }
        }
        return out
    }

    private fun combineCompoundNumbers(atoms: List<AtomicToken>): List<SpokenToken> {
        val result = ArrayList<SpokenToken>(atoms.size)
        var i = 0
        while (i < atoms.size) {
            val cur = atoms[i]
            when (cur.kind) {
                AtomicKind.CONNECTOR -> {
                    result.add(SpokenToken.Connector(cur.rawIndex + 1))
                    i++
                }
                AtomicKind.NOISE, AtomicKind.AND -> {
                    result.add(SpokenToken.Noise(cur.raw, cur.rawIndex + 1))
                    i++
                }
                AtomicKind.HUNDRED -> {
                    val prev = atoms.getOrNull(i - 1)
                    if (prev != null &&
                        (prev.kind == AtomicKind.UNIT || prev.kind == AtomicKind.NUMBER) &&
                        prev.value in 3..9 &&
                        !prev.attachedConnector
                    ) {
                        result.add(SpokenToken.Noise(cur.raw, cur.rawIndex + 1))
                        i++
                    } else {
                        val (combinedValue, nextIdx) = parseHundredSuffix(100, atoms, i + 1)
                        result.add(SpokenToken.Number(combinedValue, atoms[nextIdx - 1].rawIndex + 1))
                        i = nextIdx
                    }
                }
                AtomicKind.UNIT, AtomicKind.NUMBER, AtomicKind.TENS -> {
                    val next = atoms.getOrNull(i + 1)
                    // Case 1: "<1 or 2> hundred ..." -> 100..200 (tables 2..20 max product is 200;
                    // avoids corrupting "2 9 hundred 18" -> [2, 918] when ASR mishears "ja" as "hundred").
                    if ((cur.kind == AtomicKind.UNIT || cur.kind == AtomicKind.NUMBER) &&
                        cur.value in 1..2 &&
                        !cur.attachedConnector &&
                        next?.kind == AtomicKind.HUNDRED
                    ) {
                        val (combinedValue, nextIdx) = parseHundredSuffix(cur.value * 100, atoms, i + 2)
                        result.add(SpokenToken.Number(combinedValue, atoms[nextIdx - 1].rawIndex + 1))
                        i = nextIdx
                        continue
                    }

                    // Case 2: Indian spoken "one twenty" / "one forty four" -> 120 / 144
                    // Safe because table numbers start at 2, unless "one" has an attached connector ("wanza").
                    if (cur.value == 1 &&
                        !cur.attachedConnector &&
                        next != null &&
                        (next.kind == AtomicKind.TENS || (next.kind == AtomicKind.NUMBER && next.value in 10..19))
                    ) {
                        val (tailValue, nextIdx) = parseBelowHundred(atoms, i + 1)
                        result.add(SpokenToken.Number(100 + tailValue, atoms[nextIdx - 1].rawIndex + 1))
                        i = nextIdx
                        continue
                    }

                    // Case 3: "<tens> <unit>" e.g., "twenty four" -> 24,
                    // EXCEPT when "<unit>" is immediately followed by a connector (e.g., "twenty four za eighty" = 20 x 4 = 80).
                    if (cur.kind == AtomicKind.TENS &&
                        next != null &&
                        next.kind == AtomicKind.UNIT &&
                        next.value in 1..9 &&
                        !next.attachedConnector &&
                        atoms.getOrNull(i + 2)?.kind != AtomicKind.CONNECTOR
                    ) {
                        result.add(SpokenToken.Number(cur.value + next.value, next.rawIndex + 1))
                        i += 2
                        continue
                    }

                    result.add(SpokenToken.Number(cur.value, cur.rawIndex + 1))
                    i++
                }
            }
        }
        return result
    }

    private fun parseHundredSuffix(
        baseHundreds: Int,
        atoms: List<AtomicToken>,
        startIndex: Int,
    ): Pair<Int, Int> {
        var idx = startIndex
        if (atoms.getOrNull(idx)?.kind == AtomicKind.AND) {
            idx++
        }
        val next = atoms.getOrNull(idx) ?: return baseHundreds to startIndex
        if (next.kind == AtomicKind.TENS || next.kind == AtomicKind.UNIT || next.kind == AtomicKind.NUMBER) {
            // Do not absorb next token if it starts a connector phrase ("one hundred two za ...")
            if (atoms.getOrNull(idx + 1)?.kind == AtomicKind.CONNECTOR || next.attachedConnector) {
                return baseHundreds to startIndex
            }
            val (belowHundred, afterIdx) = parseBelowHundred(atoms, idx)
            if (belowHundred in 1..99) {
                return (baseHundreds + belowHundred) to afterIdx
            }
        }
        return baseHundreds to startIndex
    }

    private fun parseBelowHundred(atoms: List<AtomicToken>, startIndex: Int): Pair<Int, Int> {
        val first = atoms[startIndex]
        if (first.kind == AtomicKind.TENS) {
            val second = atoms.getOrNull(startIndex + 1)
            if (second != null &&
                second.kind == AtomicKind.UNIT &&
                second.value in 1..9 &&
                !second.attachedConnector &&
                atoms.getOrNull(startIndex + 2)?.kind != AtomicKind.CONNECTOR
            ) {
                return (first.value + second.value) to (startIndex + 2)
            }
            return first.value to (startIndex + 1)
        }
        return first.value to (startIndex + 1)
    }
}
