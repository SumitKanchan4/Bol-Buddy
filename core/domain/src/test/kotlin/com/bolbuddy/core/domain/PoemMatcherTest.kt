package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoemMatcherTest {

    @Test(expected = IllegalArgumentException::class)
    fun `rejects empty poem body`() {
        PoemMatcher(poemTitle = "Empty", bodyText = "   \n \n ")
    }

    @Test
    fun `detects English and Hindi scripts and normalizes Devanagari variants`() {
        assertEquals("en", PoemTextNormalizer.detectLanguageTag("Twinkle twinkle little star"))
        assertEquals("hi", PoemTextNormalizer.detectLanguageTag("मछली जल की रानी है।"))

        // Nukta & chandrabindu normalization
        assertEquals(
            PoemTextNormalizer.tokenize("चाँद ज़मीन पर है।", "hi"),
            PoemTextNormalizer.tokenize("चांद जमीन पर है", "hi"),
        )
    }

    @Test
    fun `happy path English poem with streaming partials earns 3 stars`() {
        val poem = """
            Twinkle twinkle little star
            How I wonder what you are
            Up above the world so high
            Like a diamond in the sky
        """.trimIndent()

        val matcher = PoemMatcher(poemTitle = "Twinkle Star", bodyText = poem)
        matcher.onTranscript("Twinkle twinkle", isFinal = false)
        assertEquals(FeedbackSignal.GREEN, matcher.currentState().feedbackSignal)
        assertEquals(0, matcher.currentState().currentLineIndex)

        val s1 = matcher.onTranscript("Twinkle twinkle little star", isFinal = true)
        assertEquals(1, s1.currentLineIndex)
        assertEquals(FeedbackSignal.GREEN, s1.feedbackSignal)

        matcher.onTranscript("How I wonder what you are", isFinal = true)
        matcher.onTranscript("Up above the world so high", isFinal = true)
        val s4 = matcher.onTranscript("Like a diamond in the sky", isFinal = true)
        assertEquals(4, s4.currentLineIndex)

        val summary = matcher.finish().summary!!
        assertEquals(0, summary.redCount)
        assertEquals(3, summary.starsEarned)
        assertTrue(summary.isCleanRun)
    }

    @Test
    fun `happy path Hindi poem matches Devanagari lines cleanly`() {
        val poem = """
            मछली जल की रानी है
            जीवन उसका पानी है
            हाथ लगाओ तो डर जाएगी
            बाहर निकालो तो मर जाएगी
        """.trimIndent()

        val matcher = PoemMatcher(poemTitle = "मछली जल की रानी", bodyText = poem)
        matcher.onTranscript("मछली जल की रानी है", isFinal = true)
        matcher.onTranscript("जीवन उसका पानी है", isFinal = true)
        matcher.onTranscript("हाथ लगाओ तो डर जाएगी", isFinal = true)
        val done = matcher.onTranscript("बाहर निकालो तो मर जाएगी", isFinal = true)

        assertEquals(4, done.currentLineIndex)
        assertEquals(0, done.redFlashCount)
        assertEquals(3, matcher.finish().summary!!.starsEarned)
    }

    @Test
    fun `tolerates mid-line breath pause across two finals without false red`() {
        val poem = """
            Twinkle twinkle little star
            How I wonder what you are
        """.trimIndent()
        val matcher = PoemMatcher(poemTitle = "Pause Test", bodyText = poem)

        val mid = matcher.onTranscript("Twinkle twinkle", isFinal = true)
        assertEquals(0, mid.redFlashCount)
        assertEquals(0, mid.currentLineIndex)
        assertEquals(FeedbackSignal.GREEN, mid.feedbackSignal)

        val endLine = matcher.onTranscript("little star", isFinal = true)
        assertEquals(0, endLine.redFlashCount)
        assertEquals(1, endLine.currentLineIndex)
        assertEquals(PoemLineStatus.CORRECT, endLine.lines[0].status)
    }

    @Test
    fun `flow mode skips missing line via lookahead and logs mistake`() {
        val poem = """
            Twinkle twinkle little star
            How I wonder what you are
            Up above the world so high
        """.trimIndent()
        val matcher = PoemMatcher(poemTitle = "Skip Test", bodyText = poem)
        matcher.onTranscript("Twinkle twinkle little star", isFinal = true)

        // Child skips line 2 and jumps straight to line 3
        val afterSkip = matcher.onTranscript("Up above the world so high", isFinal = true)
        assertEquals(3, afterSkip.currentLineIndex)
        assertEquals(1, afterSkip.redFlashCount)
        assertEquals(PoemLineStatus.MISSED, afterSkip.lines[1].status)
        assertEquals(PoemLineStatus.CORRECT, afterSkip.lines[2].status)
        assertEquals(MistakeType.MISSED_STEP, afterSkip.mistakes.single().type)
        assertEquals("How I wonder what you are", afterSkip.mistakes.single().expectedLine)
    }

    @Test
    fun `wait on mistake holds current line in RED until child recites correctly`() {
        val poem = """
            Twinkle twinkle little star
            How I wonder what you are
        """.trimIndent()
        val matcher = PoemMatcher(poemTitle = "Wait Mode", bodyText = poem, waitOnMistake = true)
        matcher.onTranscript("Twinkle twinkle little star", isFinal = true)

        val wrong = matcher.onTranscript("Baa baa black sheep", isFinal = true)
        assertEquals(FeedbackSignal.RED, wrong.feedbackSignal)
        assertEquals(1, wrong.currentLineIndex)
        assertEquals(1, wrong.redFlashCount)

        val fixed = matcher.onTranscript("How I wonder what you are", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, fixed.feedbackSignal)
        assertEquals(2, fixed.currentLineIndex)
        assertEquals(PoemLineStatus.CORRECT, fixed.lines[1].status)
    }

    @Test
    fun `noisy mismatch logs at most one wrong advance in flow mode`() {
        val poem = """
            Line one alpha beta gamma
            Line two delta epsilon zeta
            Line three theta iota kappa
        """.trimIndent()
        val matcher = PoemMatcher(poemTitle = "Burst Guard", bodyText = poem)

        val afterWrong = matcher.onTranscript("completely unrelated banana apple orange mango", isFinal = true)
        assertEquals(FeedbackSignal.RED, afterWrong.feedbackSignal)
        assertEquals(1, afterWrong.redFlashCount)
        assertEquals(1, afterWrong.currentLineIndex) // Moves at most 1 line

        val finish = matcher.finish().summary
        assertNotNull(finish)
        assertFalse(finish!!.isCleanRun)
    }

    @Test
    fun `matches continuous two-line Hindi breath without pause into sequential green lines`() {
        val poem = """
            मछली जल की रानी है
            जीवन उसका पानी है
        """.trimIndent()
        val matcher = PoemMatcher(poemTitle = "Continuous Hindi", bodyText = poem)

        val res = matcher.onTranscript("मछली जल की रानी है जीवन उसका पानी है", isFinal = true)
        assertEquals(2, res.currentLineIndex)
        assertEquals(0, res.redFlashCount)
        assertEquals(PoemLineStatus.CORRECT, res.lines[0].status)
        assertEquals(PoemLineStatus.CORRECT, res.lines[1].status)
    }
}
