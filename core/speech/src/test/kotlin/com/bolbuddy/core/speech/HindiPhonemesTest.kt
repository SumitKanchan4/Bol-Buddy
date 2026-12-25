package com.bolbuddy.core.speech

import org.junit.Assert.assertEquals
import org.junit.Test

/** Expected sounds are espeak-ng's, which Kokoro's Hindi voices learned from, unless noted. */
class HindiPhonemesTest {

    @Test
    fun builtInVowelGoesSilentWhereHindiDropsIt() {
        assertEquals("kˈʌməl", HindiPhonemes.word("कमल"))
        assertEquals("kˈʌmlaː", HindiPhonemes.word("कमला"))
        assertEquals("nəmˈʌsteː", HindiPhonemes.word("नमस्ते"))
        assertEquals("bˈʌhən", HindiPhonemes.word("बहन"))
        assertEquals("ɾˈʌhənaː", HindiPhonemes.word("रहना")) // kept next to h
        assertEquals("dʰənjəʋˈaːd", HindiPhonemes.word("धन्यवाद"))
        assertEquals("xˈʌtəm", HindiPhonemes.word("ख़त्म")) // said with a short a before the final m, not "xatm"
    }

    @Test
    fun lettersAndMarks() {
        assertEquals("kɪtˈaːb", HindiPhonemes.word("किताब"))
        assertEquals("ɟʰˈʌɳɖaː", HindiPhonemes.word("झंडा")) // nasal before a stop takes its place
        assertEquals("səŋɡˈiːt", HindiPhonemes.word("संगीत"))
        assertEquals("hˈa\u0303", HindiPhonemes.word("हाँ")) // nasal vowel
        assertEquals("dˈʊhkʰ", HindiPhonemes.word("दुःख"))
        assertEquals("kʃˈʌmaː", HindiPhonemes.word("क्षमा"))
        assertEquals("ɡjˈaːn", HindiPhonemes.word("ज्ञान"))
        assertEquals("ɾˈɪʂɪ", HindiPhonemes.word("ऋषि"))
        assertEquals("pəcːˈiːs", HindiPhonemes.word("पच्चीस")) // doubled consonant
        assertEquals("ʋɪdjˈaːlɛj", HindiPhonemes.word("विद्यालय"))
        assertEquals("ʌŋɡɾˈeːzi", HindiPhonemes.word("अंग्रेज़ी"))
    }

    @Test
    fun nuktaLettersEitherWay() {
        // One character (U+095B) or ज plus the nukta sign (U+091C U+093C).
        assertEquals("zəɾˈuːɾ", HindiPhonemes.word("ज़रूर"))
        assertEquals("zəɾˈuːɾ", HindiPhonemes.word("ज़रूर"))
    }

    /** With the usual sign ɽ the voice said पहादा and पसना; this is how it learned these letters (ADR-016). */
    @Test
    fun flapLettersAreWrittenTheWayTheVoiceLearnedThem() {
        assertEquals("pəhˈaːr.aː", HindiPhonemes.word("पहाड़ा"))
        assertEquals("sˈʌr.ək", HindiPhonemes.word("सड़क"))
        assertEquals("pˈʌr.ʰnaː", HindiPhonemes.word("पढ़ना"))
        assertEquals("bˈʌr.aː", HindiPhonemes.word("ब\u095Cा")) // ड़ as one character
    }

    @Test
    fun shortWordsAreUnstressed() {
        assertEquals("hɛ̃", HindiPhonemes.word("हैं"))
        assertEquals("me\u0303ː", HindiPhonemes.word("में"))
        assertEquals("ʋˈɔli", HindiPhonemes.word("वॉली"))
    }

    @Test
    fun mixedSentences() {
        val p = Phonemizer(mapOf("break" to "bɹˈAk", "time" to "tˈIm")::get)
        assertEquals(listOf("sʊpɾəbʰˈaːt!", "mɛ̃ mˈɪʈʈʰuː hu\u0303."), p.sentences("सुप्रभात! मैं मिट्ठू हूँ।", hindi = true))
        assertEquals(listOf("bɹˈAk tˈIm!", "tʰˈoːr.aː pˈaːni pˈiː lˈoː."), p.sentences("Break time! थोड़ा पानी पी लो।", hindi = true))
    }
}
