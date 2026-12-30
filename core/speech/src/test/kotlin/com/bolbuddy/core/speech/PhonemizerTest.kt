package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonemizerTest {

    // A few real entries from Kokoro's US English dictionary.
    private val lex = listOf(
            "minute m ˈ ɪ n ə t", "degree d ə ɡ ɹ ˈ i", "cat k ˈ æ t", "box b ˈ ɑ k s", "walk w ˈ ɔ k",
            "want w ˈ ɑ n t", "play p l ˈ A", "make m ˈ A k", "stop s t ˈ ɑ p", "city s ˈ ɪ ɾ i",
            "mom m ˈ ɑ m", "desk d ˈ ɛ s k", "buddy b ˈ ʌ d i", "wall w ˈ ɔ l", "here h ˈ ɪ ɹ",
            "good ɡ ˈ ʊ d", "morning m ˈ ɔ ɹ n ɪ ŋ", "it's ɪ t s", "quick k w ˈ ɪ k", "nasa n ˈ æ s ə",
            "bad b ˈ æ d", "the ð i", "am ˈ æ m",
    ).associate { it.substringBefore(' ') to it.substringAfter(' ').replace(" ", "") }
    private val p = Phonemizer(lex::get)

    @Test
    fun numbers() {
        assertEquals("zero", numberToWords(0))
        assertEquals("thirteen", numberToWords(13))
        assertEquals("twenty one", numberToWords(21))
        assertEquals("one hundred", numberToWords(100))
        assertEquals("one hundred five", numberToWords(105))
        assertEquals("two thousand twenty six", numberToWords(2026))
        assertEquals("one million two hundred thousand", numberToWords(1_200_000))
        assertEquals("minus four", numberToWords(-4))
        assertEquals("first", ordinalToWords(1))
        assertEquals("twenty second", ordinalToWords(22))
        assertEquals("fortieth", ordinalToWords(40))
        assertEquals("one hundred eleventh", ordinalToWords(111))
    }

    @Test
    fun normalizeText() {
        assertEquals("It's eighteen degrees Celsius in Pune.", normalizeForSpeech("It's 18°C in Pune.", hindi = false))
        assertEquals("starts in ten minutes", normalizeForSpeech("starts in 10 minutes", hindi = false))
        assertEquals("at ten thirty AM", normalizeForSpeech("at 10:30 am", hindi = false))
        assertEquals("at nine oh five PM.", normalizeForSpeech("at 9:05 p.m.", hindi = false))
        assertEquals("at four thirty PM. Then rest.", normalizeForSpeech("at 4:30 pm. Then rest.", hindi = false))
        assertEquals("at nine PM today", normalizeForSpeech("at 9:00 p.m. today", hindi = false))
        assertEquals("by six o'clock", normalizeForSpeech("by 6:00", hindi = false))
        assertEquals("fifty percent", normalizeForSpeech("50%", hindi = false))
        assertEquals("five hundred rupees and one dollar", normalizeForSpeech("₹500 & $1", hindi = false))
        assertEquals("seven times eight equals fifty six", normalizeForSpeech("7 × 8 = 56", hindi = false))
        assertEquals("three point five", normalizeForSpeech("3.5", hindi = false))
        assertEquals("one thousand two hundred", normalizeForSpeech("1,200", hindi = false))
        assertEquals("the twenty first", normalizeForSpeech("the 21st", hindi = false))
        assertEquals("minus three degrees", normalizeForSpeech("-3°", hindi = false))
    }

    @Test
    fun dictionaryWordsAndEndings() {
        assertEquals("mˈɪnəts", p.word("minutes")) // voiceless t: s
        assertEquals("dəɡɹˈiz", p.word("degrees")) // vowel: z
        assertEquals("bˈɑksᵻz", p.word("boxes")) // sibilant: ᵻz
        assertEquals("sˈɪɾiz", p.word("cities"))
        assertEquals("mˈɑmz", p.word("Mom's"))
        assertEquals("wˈɔkt", p.word("walked"))
        assertEquals("wˈɑntᵻd", p.word("wanted"))
        assertEquals("plˈAd", p.word("played"))
        assertEquals("stˈɑpt", p.word("stopped"))
        assertEquals("mˈAkɪŋ", p.word("making"))
        assertEquals("kwˈɪkli", p.word("quickly"))
        assertEquals("ɪts", p.word("it's"))
    }

    @Test
    fun initialsCompoundsAndNames() {
        assertEquals("ˈA ˈɛm", p.word("AM")) // not the verb "am"
        assertEquals("tˈi vˈi", p.word("TV"))
        assertEquals("nˈæsə", p.word("NASA"))
        assertEquals("dˈɛskbˌʌdi", p.word("DeskBuddy"))
        assertEquals("ˈɑɹɑv", p.word("Aarav"))
        assertEquals("mˈiɹɑ", p.word("Meera"))
        assertTrue(p.word("Xyzzy").isNotEmpty())
    }

    @Test
    fun sentencesSplitAndKeepPunctuation() {
        assertEquals(
            listOf("ɡˈʊd mˈɔɹnɪŋ!", "bˈʌdi hˈɪɹ."),
            p.sentences("Good morning! Buddy here.", hindi = false),
        )
        // Quotes and symbols are dropped, "..." becomes one pause, hyphens become a comma.
        assertEquals(listOf("dˈɛsk, ɡˈʊd…"), p.sentences("\"Desk\" - good...", hindi = false))
        assertEquals(listOf("tˈɛn mˈɪnəts."), Phonemizer((lex + ("ten" to "tˈɛn"))::get).sentences("10 minutes.", hindi = false))
        assertTrue(p.sentences("  ...  ", hindi = false).isEmpty())
    }

    @Test
    fun shortSentencesAreBundled() {
        assertEquals(listOf("wˈO! ˈizi ðɛɹ!"), bundle(listOf("wˈO!", "ˈizi ðɛɹ!")))
        assertEquals(listOf("aaaa bbbb", "cccc"), bundle(listOf("aaaa", "bbbb", "cccc"), max = 9))
        assertEquals(listOf("aaaaaaaaaaaa", "b"), bundle(listOf("aaaaaaaaaaaa", "b"), max = 9))
        assertTrue(bundle(emptyList()).isEmpty())
    }

    @Test
    fun shortWordsFollowWhatComesNext() {
        val q = Phonemizer((lex + mapOf("a" to "A", "to" to "tu", "i" to "ˈI", "apple" to "ˈæpəl", "go" to "ɡˈO"))::get)
        assertEquals(listOf("ðə kˈæt ænd ði ˈæpəl."), Phonemizer((lex + mapOf("and" to "ænd", "apple" to "ˈæpəl"))::get).sentences("the cat and the apple.", hindi = false))
        assertEquals(listOf("ɐ kˈæt, ɐn ˈæpəl."), q.sentences("A cat, an apple.", hindi = false))
        assertEquals(listOf("ˌI wˈɑnt tə ɡˈO tʊ ˈæpəl, tu."), q.sentences("I want to go to apple, to.", hindi = false))
    }

    @Test
    fun unknownSymbolsAreDropped() {
        val only = "dˈɛskɪɹ ".toSet() // no "h"
        assertEquals(listOf("dˈɛsk ˈɪɹ"), Phonemizer(lex::get, only).sentences("Desk here", hindi = false))
    }

    @Test
    fun hindiNumbersAndSymbols() {
        assertEquals("तीन का पहाड़ा", normalizeForSpeech("3 का पहाड़ा", hindi = true))
        assertEquals("पिछली बार बहत्तर प्रतिशत", normalizeForSpeech("पिछली बार 72%", hindi = true))
        assertEquals("सात गुणा आठ बराबर छप्पन", normalizeForSpeech("७ × ८ = ५६", hindi = true))
        assertEquals("तीन दशमलव पाँच।", normalizeForSpeech("3.5।", hindi = true))
        assertEquals("पाँच सौ रुपये", normalizeForSpeech("₹500", hindi = true))
        assertEquals("एक लाख पच्चीस हज़ार", normalizeForSpeech("1,25,000", hindi = true))
        assertEquals("शून्य", numberToHindiWords(0))
        assertEquals("निन्यानवे", numberToHindiWords(99))
        assertEquals("एक हज़ार नौ सौ सैंतालीस", numberToHindiWords(1947))
        assertEquals("the year seven", normalizeForSpeech("the year ७", hindi = false))
    }

    @Test
    fun longSentencesAreCutAtCommasAndShortOnesJoined() {
        val clause = "a".repeat(25)
        assertEquals(listOf("$clause,", "$clause."), speechPieces(listOf("$clause, $clause.")))
        assertEquals(listOf("aaa, bbb."), speechPieces(listOf("aaa, bbb.")))
        assertEquals(listOf("ha! $clause."), speechPieces(listOf("ha!", "$clause.")))
        assertEquals(listOf("$clause. ha!"), speechPieces(listOf("$clause.", "ha!")))
        assertTrue(speechPieces(emptyList()).isEmpty())
    }

    @Test
    fun aSentenceEndsWithABreathAndACommaWithAShortPause() {
        assertEquals(550, pauseMillisAfter("ðə sˈʌn ɹˈIzᵻz ɪn ðə ˈist."))
        assertEquals(550, pauseMillisAfter("wʌt kʊd ɪt bi? "))
        assertEquals(550, pauseMillisAfter("hɑ!"))
        assertEquals(250, pauseMillisAfter("ðə sˈʌn ɹˈIzᵻz,"))
        assertEquals(250, pauseMillisAfter("nu ɹuts"))
    }
}
