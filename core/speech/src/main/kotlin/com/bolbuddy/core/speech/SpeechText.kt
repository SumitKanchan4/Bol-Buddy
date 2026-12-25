package com.bolbuddy.core.speech

/*
 * Written text to spoken words for Mithu's own voice (ADR-016): the voice reads words only, so digits and
 * symbols have to be written out first.
 */

/** Longer numbers, such as phone numbers, are read digit by digit. */
private const val MAX_NUMBER_DIGITS = 15

private val ONES = arrayOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
)
private val TENS = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
private val SCALES = listOf(
    1_000_000_000_000L to "trillion", 1_000_000_000L to "billion", 1_000_000L to "million", 1_000L to "thousand",
)

/** 21 -> "twenty one", 1905 -> "one thousand nine hundred five" (American style, no "and"). */
internal fun numberToWords(n: Long): String {
    if (n < 0) return "minus " + numberToWords(-n)
    if (n < 20) return ONES[n.toInt()]
    if (n < 100) return TENS[(n / 10).toInt()] + if (n % 10 != 0L) " " + ONES[(n % 10).toInt()] else ""
    if (n < 1000) return ONES[(n / 100).toInt()] + " hundred" + if (n % 100 != 0L) " " + numberToWords(n % 100) else ""
    for ((scale, name) in SCALES) {
        if (n >= scale) return numberToWords(n / scale) + " " + name + if (n % scale != 0L) " " + numberToWords(n % scale) else ""
    }
    error("unreachable")
}

/** 1 -> "first", 22 -> "twenty second", 40 -> "fortieth". */
internal fun ordinalToWords(n: Long): String {
    val words = numberToWords(n)
    val last = words.substringAfterLast(' ')
    val ord = when (last) {
        "one" -> "first"; "two" -> "second"; "three" -> "third"; "five" -> "fifth"
        "eight" -> "eighth"; "nine" -> "ninth"; "twelve" -> "twelfth"
        else -> if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th"
    }
    return words.dropLast(last.length) + ord
}

private fun digitsToWords(d: String) = d.map { ONES[it - '0'] }.joinToString(" ")

private fun intWords(d: String) = if (d.length <= MAX_NUMBER_DIGITS) numberToWords(d.toLong()) else digitsToWords(d)

private fun decimalWords(d: String): String {
    val parts = d.split('.')
    return if (parts.size == 2) intWords(parts[0]) + " point " + digitsToWords(parts[1]) else intWords(d)
}

private val NUM = "\\d+(?:\\.\\d+)?"

/** Rewrites digits, times, money, temperatures and symbols as English words. */
private fun englishWords(text: String): String {
    var t = text.replace('’', '\'').replace(Regex("(?<=\\d),(?=\\d{3})"), "")
    t = Regex("\\b(\\d{1,2}):(\\d{2})(?:\\s*([aApP])\\.?\\s?[mM]\\.?(?![a-zA-Z]))?").replace(t) { m ->
        val h = m.groupValues[1].toLong()
        val min = m.groupValues[2].toInt()
        val minutes = when {
            min == 0 -> if (m.groupValues[3].isEmpty()) " o'clock" else ""
            min < 10 -> " oh " + ONES[min]
            else -> " " + numberToWords(min.toLong())
        }
        val half = m.groupValues[3].lowercase()
        // "p.m." at the end of a sentence also ends the sentence.
        val after = t.substring(m.range.last + 1)
        val stop = if (m.value.endsWith(".") && (after.isBlank() || Regex("^\\s+[A-Z]").containsMatchIn(after))) "." else ""
        numberToWords(h) + minutes + (if (half.isEmpty()) "" else " ${half.uppercase()}M") + stop // AM/PM are spelled out
    }
    t = Regex("([₹$])\\s?($NUM)").replace(t) { m ->
        val amount = m.groupValues[2]
        val unit = if (m.groupValues[1] == "₹") "rupee" else "dollar"
        decimalWords(amount) + " " + unit + if (amount == "1") "" else "s"
    }
    t = Regex("(-?$NUM)\\s?°\\s?([CF](?![a-zA-Z]))?").replace(t) { m ->
        val scale = when (m.groupValues[2]) { "C" -> " Celsius"; "F" -> " Fahrenheit"; else -> "" }
        val v = m.groupValues[1]
        val words = if (v.startsWith("-")) "minus " + decimalWords(v.drop(1)) else decimalWords(v)
        words + (if (v == "1") " degree" else " degrees") + scale
    }
    t = Regex("($NUM)\\s?%").replace(t) { m -> decimalWords(m.groupValues[1]) + " percent" }
    t = Regex("\\b(\\d+)(st|nd|rd|th)\\b").replace(t) { m -> ordinalToWords(m.groupValues[1].toLong()) }
    t = Regex("(?<![\\w.])-(\\d)").replace(t) { m -> "minus " + m.groupValues[1] }
    t = Regex("\\d+\\.\\d+").replace(t) { m -> decimalWords(m.value) }
    t = Regex("\\d+").replace(t) { m -> " " + intWords(m.value) + " " }
    t = t.replace("&", " and ").replace("+", " plus ").replace("×", " times ").replace("÷", " divided by ").replace("=", " equals ")
    return t.replace(Regex("[ \\t]+"), " ").replace(Regex(" (?=[,.!?;:])"), "").trim()
}

private val HINDI_NUMBERS = (
    "शून्य एक दो तीन चार पाँच छह सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह सोलह सत्रह अठारह उन्नीस " +
        "बीस इक्कीस बाईस तेईस चौबीस पच्चीस छब्बीस सत्ताईस अट्ठाईस उनतीस तीस इकतीस बत्तीस तैंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस " +
        "चालीस इकतालीस बयालीस तैंतालीस चौवालीस पैंतालीस छियालीस सैंतालीस अड़तालीस उनचास पचास इक्यावन बावन तिरपन चौवन पचपन छप्पन सत्तावन अट्ठावन उनसठ " +
        "साठ इकसठ बासठ तिरसठ चौंसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर सत्तर इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर छिहत्तर सतहत्तर अठहत्तर उन्यासी " +
        "अस्सी इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी अट्ठासी नवासी नब्बे इक्यानवे बानवे तिरानवे चौरानवे पंचानवे छियानवे सत्तानवे अट्ठानवे निन्यानवे"
    ).split(' ')
private val HINDI_SCALES = listOf(10_000_000L to "करोड़", 100_000L to "लाख", 1_000L to "हज़ार", 100L to "सौ")

/** 72 -> "बहत्तर", 1905 -> "एक हज़ार नौ सौ पाँच". Every number below 100 has its own word in Hindi. */
internal fun numberToHindiWords(n: Long): String {
    if (n < HINDI_NUMBERS.size) return HINDI_NUMBERS[n.toInt()]
    val (scale, name) = HINDI_SCALES.first { n >= it.first }
    return numberToHindiWords(n / scale) + " " + name + if (n % scale != 0L) " " + numberToHindiWords(n % scale) else ""
}

private fun hindiDigits(d: String) = d.map { HINDI_NUMBERS[it - '0'] }.joinToString(" ")

private fun hindiWords(text: String): String {
    var t = text.replace(Regex("(?<=\\d),(?=\\d{2,3})"), "")
    t = Regex("₹\\s?($NUM)").replace(t) { m -> m.groupValues[1] + " रुपये" }
    t = Regex("(\\d+)\\.(\\d+)").replace(t) { m -> m.groupValues[1] + " दशमलव " + hindiDigits(m.groupValues[2]) }
    t = Regex("\\d+").replace(t) { m -> if (m.value.length <= MAX_NUMBER_DIGITS) " ${numberToHindiWords(m.value.toLong())} " else " ${hindiDigits(m.value)} " }
    for ((symbol, word) in HINDI_SYMBOLS) t = t.replace(symbol, " $word ")
    return t.replace(Regex("[ \\t]+"), " ").replace(Regex(" (?=[,.!?;:।])"), "").trim()
}

private val HINDI_SYMBOLS = listOf("%" to "प्रतिशत", "&" to "और", "+" to "जोड़", "×" to "गुणा", "÷" to "भाग", "=" to "बराबर")

/** [text] with every number and symbol written out in the language it is to be read in. */
internal fun normalizeForSpeech(text: String, hindi: Boolean): String {
    val digits = text.map { if (it in '०'..'९') '0' + (it - '०') else it }.joinToString("")
    return if (hindi) hindiWords(digits) else englishWords(digits)
}
