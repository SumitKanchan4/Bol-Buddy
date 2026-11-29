package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndianCadenceNormalizerTest {

    private fun numbersOnly(text: String): List<Int> =
        IndianCadenceNormalizer.normalize(text).filterIsInstance<SpokenToken.Number>().map { it.value }

    @Test
    fun `normalizes classic Indian cadence and fused tokens`() {
        assertEquals(listOf(2, 2, 4), numbersOnly("to tuza for"))
        assertEquals(listOf(2, 1, 2), numbersOnly("two wanza two"))
        assertEquals(listOf(2, 3, 6), numbersOnly("two threeza sicks"))
        assertEquals(listOf(2, 4, 8), numbersOnly("two four za ate"))
        assertEquals(listOf(2, 5, 10), numbersOnly("two fiza tin"))
        assertEquals(listOf(2, 6, 12), numbersOnly("two sixa twelve"))
        assertEquals(listOf(2, 7, 14), numbersOnly("two sevenza fourteen"))
        assertEquals(listOf(2, 8, 16), numbersOnly("two ateza sixteen"))
        assertEquals(listOf(2, 9, 18), numbersOnly("two nineza eighteen"))
        assertEquals(listOf(2, 10, 20), numbersOnly("two tenza twenty"))
    }

    @Test
    fun `normalizes hyphenated digits and plural cadence forms`() {
        assertEquals(listOf(2, 2, 4), numbersOnly("2 two-za 4"))
        assertEquals(listOf(7, 6, 42), numbersOnly("seven sixes are forty two"))
        assertEquals(listOf(9, 8, 72), numbersOnly("nine into eight equals seventy two"))
        assertEquals(listOf(12, 5, 60), numbersOnly("12x5 = 60"))
        assertEquals(listOf(6, 6, 36), numbersOnly("six sex jar thirty six"))
    }

    @Test
    fun `normalizes whisper punctuation possessives and asterisk multiplication`() {
        assertEquals(listOf(2, 2, 4), numbersOnly("Two, two's are four."))
        assertEquals(listOf(2, 2, 4), numbersOnly("2 2's are 4"))
        assertEquals(listOf(2, 3, 6), numbersOnly("2 * 3 = 6"))
    }

    @Test
    fun `normalizes compound numbers up to 200 without breaking 20x4 cadence`() {
        assertEquals(listOf(12, 2, 24), numbersOnly("twelve two za twenty four"))
        assertEquals(listOf(15, 8, 120), numbersOnly("fifteen eight za one twenty"))
        assertEquals(listOf(16, 9, 144), numbersOnly("sixteen nine za one hundred and forty four"))
        assertEquals(listOf(20, 10, 200), numbersOnly("twenty ten za two hundred"))
        // Crucial: "twenty four za eighty" must stay 20, 4, 80 (not 24, 80)
        assertEquals(listOf(20, 4, 80), numbersOnly("twenty four za eighty"))
        assertEquals(listOf(20, 1, 20), numbersOnly("twenty one ja twenty"))
        assertEquals(listOf(2, 9, 18), numbersOnly("two nine hundred eighteen"))
    }

    @Test
    fun `preserves noise markers without corrupting adjacent numbers`() {
        val tokens = IndianCadenceNormalizer.normalize("twenty [unk] four")
        assertTrue(tokens.any { it is SpokenToken.Noise })
        assertEquals(listOf(20, 4), tokens.filterIsInstance<SpokenToken.Number>().map { it.value })
    }

    @Test
    fun `blank input returns empty token list`() {
        assertTrue(IndianCadenceNormalizer.normalize("   ").isEmpty())
    }
}
