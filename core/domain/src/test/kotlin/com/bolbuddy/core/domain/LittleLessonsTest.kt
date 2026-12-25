package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LittleLessonsTest {
    private fun card(kind: LittleKind, language: String, shown: String) = LittleLessons.cards(kind, language).first { it.shown == shown }

    /** What the recognisers really wrote for these words, spoken by several voices. */
    @Test
    fun `a word counts when it sounds the same, whatever its spelling`() {
        val sun = card(LittleKind.WORDS, "en", "Sun")
        listOf("Sun", "a son son.").forEach { assertTrue(it, sun.isHeardIn(it)) }
        assertTrue(card(LittleKind.WORDS, "en", "Car").isHeardIn("Kar"))
        assertTrue(card(LittleKind.WORDS, "hi", "मछली").isHeardIn("मछली मछली"))
        // The recogniser writes ड़ as र.
        listOf("घरी", "घड़ी", "घड़ी").forEach { assertTrue(it, card(LittleKind.WORDS, "hi", "घड़ी").isHeardIn(it)) }
    }

    @Test
    fun `silence, noise and another word do not count`() {
        val sun = card(LittleKind.WORDS, "en", "Sun")
        listOf("", " ", ".", "Mango", "Fish", "I do not know").forEach { assertFalse(it, sun.isHeardIn(it)) }
        assertFalse(card(LittleKind.WORDS, "hi", "मछली").isHeardIn("बिल्ली"))
        assertFalse(card(LittleKind.WORDS, "hi", "घड़ी").isHeardIn("पानी"))
    }

    @Test
    fun `a letter counts with its word or alone, and a number as word or digits`() {
        val b = card(LittleKind.LETTERS, "en", "B")
        assertEquals("B. Ball. Ball.", b.spoken)
        listOf("B Ball", "ball", "B").forEach { assertTrue(it, b.isHeardIn(it)) }
        assertFalse(b.isHeardIn("Fish"))
        assertTrue(card(LittleKind.LETTERS, "hi", "क").isHeardIn("क कबूतर"))
        val twelve = card(LittleKind.NUMBERS, "en", "12")
        listOf("twelve", "12", "Twelve.").forEach { assertTrue(it, twelve.isHeardIn(it)) }
        assertFalse(twelve.isHeardIn("20"))
        assertTrue(card(LittleKind.NUMBERS, "hi", "7").isHeardIn("सात"))
    }

    @Test
    fun `every card can be said, and rounds go through all of them and begin again`() {
        for (kind in LittleKind.entries) for (language in listOf("en", "hi")) {
            val cards = LittleLessons.cards(kind, language)
            assertEquals("$kind $language", cards.size, cards.map { it.shown }.distinct().size)
            cards.forEach { assertTrue("$kind $language ${it.shown}", it.isHeardIn(it.word)) }
            val rounds = (cards.size + LittleLessons.CARDS_IN_ROUND - 1) / LittleLessons.CARDS_IN_ROUND
            assertEquals(cards, (0 until rounds).flatMap { LittleLessons.round(kind, language, it) })
            assertEquals(cards.take(LittleLessons.CARDS_IN_ROUND), LittleLessons.round(kind, language, rounds))
        }
    }

    /** The button with the other language must lead to the same picture. */
    @Test
    fun `words and numbers are in the same order in both languages`() {
        for (kind in listOf(LittleKind.WORDS, LittleKind.NUMBERS)) {
            LittleLessons.cards(kind, "en").zip(LittleLessons.cards(kind, "hi")).forEach { (english, hindi) ->
                assertEquals(english.picture, hindi.picture)
                assertEquals(english.otherLanguage, hindi.word)
                assertEquals(hindi.otherLanguage, english.word)
            }
        }
    }
}
