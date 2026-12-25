package com.bolbuddy.core.domain

/** What a KG child can say without any saved lesson. */
enum class LittleKind { WORDS, LETTERS, NUMBERS }

/** One picture card. [shown] is written large: a word, a letter or a number. */
data class LittleCard(
    val kind: LittleKind,
    val languageTag: String,
    val shown: String,
    /** The word for the picture, or how the number is said. */
    val word: String,
    /** An emoji, the name of an own drawing, or empty when there is no good picture. */
    val picture: String,
    /** How often the picture is shown, to count it. */
    val count: Int = 1,
    /** The same card in the other language, for a word or number. */
    val otherLanguage: String = "",
) {
    /** What Mithu says. The word comes twice, because his voice is unclear on a single short word. */
    val spoken: String get() = (if (kind == LittleKind.LETTERS) "$shown. " else "") + "$word. $word."

    /**
     * Whether the child said it. Single words are often written down as another word that sounds the same ("Son" for
     * "Sun"), so sounds are compared, not spelling. For a letter its word is enough: a letter alone is hard to hear.
     */
    fun isHeardIn(transcript: String): Boolean {
        val heard = PoemTextNormalizer.tokenize(transcript, languageTag)
        // "ice cream" can be written "icecream", and a short word in two pieces.
        val expected = listOf(word, flapped.replace(word, "र")).map { PoemTextNormalizer.tokenize(it, languageTag).joinToString("") }.distinct()
        val pieces = (1..LONGEST_IN_PIECES).flatMap { size -> heard.windowed(size) { it.joinToString("") } }.filter { it.isNotEmpty() }
        return expected.any { it.isSaidIn(pieces) } || when (kind) {
            LittleKind.WORDS -> false
            LittleKind.LETTERS -> isLetterIn(transcript, heard)
            LittleKind.NUMBERS ->
                languageTag == PoemTextNormalizer.LANG_ENGLISH &&
                    IndianCadenceNormalizer.normalize(transcript).any { it is SpokenToken.Number && it.value == shown.toInt() }
        }
    }

    private fun String.isSaidIn(pieces: List<String>) =
        pieces.any { PoemTextNormalizer.wordsMatch(this, it) || SoundsAlike.matches(this, it) }

    private fun isLetterIn(transcript: String, heard: List<String>): Boolean =
        if (languageTag == PoemTextNormalizer.LANG_ENGLISH) shown.lowercase() in Spelling.fromSpeech(transcript) else shown in heard

    private companion object {
        const val LONGEST_IN_PIECES = 3

        /** ड़ and ढ़, in both ways to store them. The recogniser writes them as र: "घरी" for "घड़ी". */
        val flapped = Regex("[\u095C\u095D]|[\u0921\u0922]\u093C")
    }
}

/**
 * Compares two words by their consonants, with those that are easily mixed up as one: "cat", "cut" and "gad" are the
 * same here. Far too generous for marking an answer, but right for a small child who repeats one word.
 */
internal object SoundsAlike {
    private const val VOWEL = 'a'
    private val HINDI_CONSONANTS = 'क'..'ह'
    private const val LONG_ENOUGH_FOR_A_SLIP = 4
    /** An English c is a k, except before e, i and y. */
    private val hardC = Regex("c(?![eiy])")

    /** Many do not say the r in "bird" or "car". */
    private val silentR = Regex("(?<=[a-z])r(?![aeiouy])")
    private val twoLetters = listOf("tch" to "c", "sh" to "s", "ch" to "c", "ph" to "f", "th" to "t", "gh" to "", "ck" to "k", "wh" to "w", "kn" to "n", "wr" to "r", "x" to "ks", "qu" to "k")
    private val groups = listOf(
        "kgqकखगघ" to 'k', "cjचछजझ" to 'c', "tdटठडढतथदध" to 't', "pbपफबभ" to 'p', "fv" to 'f', "szशषस" to 's',
        "nनणङञं" to 'n', "mम" to 'm', "lल" to 'l', "rर" to 'r',
    ).flatMap { (letters, sound) -> letters.map { it to sound } }.toMap()

    fun matches(expected: String, heard: String): Boolean {
        val wanted = sounds(expected)
        var said = sounds(heard)
        // The Hindi recogniser often puts a consonant before a word that begins with a vowel: "तून" for "ऊन".
        if (wanted.startsWith(VOWEL) && heard.first() in HINDI_CONSONANTS) said = VOWEL + said.drop(1)
        return wanted == said || wanted.length >= LONG_ENOUGH_FOR_A_SLIP && PoemTextNormalizer.editDistance(wanted, said) <= 1
    }

    fun sounds(word: String): String {
        var text = word.lowercase()
        twoLetters.forEach { (letters, sound) -> text = text.replace(letters, sound) }
        text = hardC.replace(text, "k")
        text = silentR.replace(text, "")
        return buildString {
            text.forEachIndexed { index, letter ->
                val sound = groups[letter] ?: if (index == 0) VOWEL else return@forEachIndexed
                if (lastOrNull() != sound) append(sound)
            }
        }
    }
}

/**
 * The picture cards of the KG pages. They are learning content in both languages, whatever language the app is in,
 * so they are not in strings.xml. Emoji are from version 5 or older, which Android 8 has.
 */
object LittleLessons {
    const val CARDS_IN_ROUND = 3
    const val PICTURE_MANGO = "mango"
    const val PICTURE_MOON = "moon"
    const val PICTURE_PARROT = "parrot"

    private const val HIGHEST_NUMBER = 20

    // picture, English, Hindi
    private val words = listOf(
        Triple(PICTURE_MANGO, "Mango", "आम"), Triple(PICTURE_MOON, "Moon", "चाँद"), Triple("🐟", "Fish", "मछली"),
        Triple("🍎", "Apple", "सेब"), Triple("🐱", "Cat", "बिल्ली"), Triple("⚽", "Ball", "गेंद"),
        Triple("🌞", "Sun", "सूरज"), Triple("🐶", "Dog", "कुत्ता"), Triple("🍌", "Banana", "केला"),
        Triple("🐘", "Elephant", "हाथी"), Triple("🏠", "House", "घर"), Triple("🌸", "Flower", "फूल"),
        Triple("🐄", "Cow", "गाय"), Triple("🌳", "Tree", "पेड़"), Triple("🚌", "Bus", "बस"),
        Triple(PICTURE_PARROT, "Parrot", "तोता"), Triple("🍊", "Orange", "संतरा"), Triple("⭐", "Star", "तारा"),
        Triple("🐒", "Monkey", "बंदर"), Triple("🥛", "Milk", "दूध"), Triple("🚗", "Car", "गाड़ी"),
        Triple("🐰", "Rabbit", "खरगोश"), Triple("🍇", "Grapes", "अंगूर"), Triple("✋", "Hand", "हाथ"),
        Triple("🦁", "Lion", "शेर"), Triple("💧", "Water", "पानी"), Triple("👟", "Shoe", "जूता"),
        Triple("🐎", "Horse", "घोड़ा"), Triple("🥚", "Egg", "अंडा"), Triple("👃", "Nose", "नाक"),
        Triple("🐦", "Bird", "चिड़िया"), Triple("🚂", "Train", "रेल"), Triple("👂", "Ear", "कान"),
        Triple("🦋", "Butterfly", "तितली"), Triple("📖", "Book", "किताब"), Triple("👁️", "Eye", "आँख"),
        Triple("🐸", "Frog", "मेंढक"), Triple("🌧️", "Rain", "बारिश"), Triple("⏰", "Clock", "घड़ी"),
        Triple("🦆", "Duck", "बत्तख"), Triple("⛵", "Boat", "नाव"), Triple("🔑", "Key", "चाबी"),
    )

    // letter, word, picture
    private val englishLetters = listOf(
        Triple("A", "Apple", "🍎"), Triple("B", "Ball", "⚽"), Triple("C", "Cat", "🐱"), Triple("D", "Dog", "🐶"),
        Triple("E", "Elephant", "🐘"), Triple("F", "Fish", "🐟"), Triple("G", "Grapes", "🍇"), Triple("H", "House", "🏠"),
        Triple("I", "Ice cream", "🍦"), Triple("J", "Juice", "🥤"), Triple("K", "Key", "🔑"), Triple("L", "Lion", "🦁"),
        Triple("M", "Monkey", "🐒"), Triple("N", "Nose", "👃"), Triple("O", "Orange", "🍊"), Triple("P", "Parrot", PICTURE_PARROT),
        Triple("Q", "Queen", "👸"), Triple("R", "Rabbit", "🐰"), Triple("S", "Sun", "🌞"), Triple("T", "Tree", "🌳"),
        Triple("U", "Umbrella", "☔"), Triple("V", "Violin", "🎻"), Triple("W", "Watch", "⌚"), Triple("X", "Fox", "🦊"),
        Triple("Y", "Yellow", "💛"), Triple("Z", "Zebra", "🦓"),
    )

    /** In the order of the first book. ङ, ञ and ण begin no word and are left out. */
    private val hindiLetters = listOf(
        Triple("अ", "अनार", ""), Triple("आ", "आम", PICTURE_MANGO), Triple("इ", "इमली", ""), Triple("ई", "ईख", ""),
        Triple("उ", "उल्लू", "🦉"), Triple("ऊ", "ऊन", ""), Triple("ऋ", "ऋषि", ""), Triple("ए", "एड़ी", ""),
        Triple("ऐ", "ऐनक", "👓"), Triple("ओ", "ओखली", ""), Triple("औ", "औरत", "👩"), Triple("अं", "अंगूर", "🍇"),
        Triple("क", "कबूतर", ""), Triple("ख", "खरगोश", "🐰"), Triple("ग", "गाय", "🐄"), Triple("घ", "घर", "🏠"),
        Triple("च", "चम्मच", "🥄"), Triple("छ", "छाता", "☔"), Triple("ज", "जहाज़", "🚢"), Triple("झ", "झंडा", "🚩"),
        Triple("ट", "टमाटर", "🍅"), Triple("ठ", "ठेला", ""), Triple("ड", "डिब्बा", "📦"), Triple("ढ", "ढोल", "🥁"),
        Triple("त", "तरबूज़", "🍉"), Triple("थ", "थाली", "🍽️"), Triple("द", "दरवाज़ा", "🚪"), Triple("ध", "धनुष", "🏹"),
        Triple("न", "नाक", "👃"), Triple("प", "पेड़", "🌳"), Triple("फ", "फूल", "🌸"), Triple("ब", "बकरी", "🐐"),
        Triple("भ", "भालू", "🐻"), Triple("म", "मछली", "🐟"), Triple("य", "योग", "🧘"), Triple("र", "रेल", "🚂"),
        Triple("ल", "लड़का", "👦"), Triple("व", "वन", "🌲"), Triple("श", "शेर", "🦁"), Triple("ष", "षट्कोण", ""),
        Triple("स", "सूरज", "🌞"), Triple("ह", "हाथी", "🐘"), Triple("क्ष", "क्षमा", ""), Triple("त्र", "त्रिशूल", "🔱"),
        Triple("ज्ञ", "ज्ञान", ""),
    )

    private val englishNumbers = (
        "One Two Three Four Five Six Seven Eight Nine Ten " +
            "Eleven Twelve Thirteen Fourteen Fifteen Sixteen Seventeen Eighteen Nineteen Twenty"
        ).split(' ')
    private val hindiNumbers = "एक दो तीन चार पाँच छह सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस बीस".split(' ')

    /** What is counted, a different thing for each number. */
    private val counted = listOf("🍎", "⭐", "🐟", "🌸", "⚽", "🐦", "🍌", "🚗", "🐰", "🍊")

    fun praise(languageTag: String): String = if (languageTag == PoemTextNormalizer.LANG_HINDI) "शाबाश! बहुत अच्छे!" else "Well done! Very good!"

    fun cards(kind: LittleKind, languageTag: String): List<LittleCard> {
        val isHindi = languageTag == PoemTextNormalizer.LANG_HINDI
        return when (kind) {
            LittleKind.WORDS -> words.map { (picture, english, hindi) ->
                val (word, other) = if (isHindi) hindi to english else english to hindi
                LittleCard(kind, languageTag, shown = word, word = word, picture = picture, otherLanguage = other)
            }
            LittleKind.LETTERS -> (if (isHindi) hindiLetters else englishLetters).map { (letter, word, picture) ->
                LittleCard(kind, languageTag, shown = letter, word = word, picture = picture)
            }
            LittleKind.NUMBERS -> (1..HIGHEST_NUMBER).map { number ->
                val names = listOf(englishNumbers[number - 1], hindiNumbers[number - 1])
                val (word, other) = if (isHindi) names.reversed() else names
                LittleCard(kind, languageTag, shown = "$number", word = word, picture = counted[number % counted.size], count = number, otherLanguage = other)
            }
        }
    }

    /** The cards of one round. After the last ones it begins again, so there is always a next round. */
    fun round(kind: LittleKind, languageTag: String, finishedRounds: Int): List<LittleCard> {
        val rounds = cards(kind, languageTag).chunked(CARDS_IN_ROUND)
        return rounds[finishedRounds % rounds.size]
    }
}
