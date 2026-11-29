package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableSessionEngineTest {

    @Test(expected = IllegalArgumentException::class)
    fun `rejects out of range table below 2`() {
        TableSessionEngine(tableNumber = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects out of range table above 20`() {
        TableSessionEngine(tableNumber = 21)
    }

    @Test
    fun `happy path streaming Indian English table 2 earns 3 stars`() {
        val engine = TableSessionEngine(tableNumber = 2)
        val phrases = listOf(
            "two one za two",
            "to tuza for",
            "two three ja six",
            "two four ja eight",
            "two five ja ten",
            "two six ja twelve",
            "two seven ja fourteen",
            "two eight ja sixteen",
            "two nine ja eighteen",
            "two ten ja twenty",
        )

        phrases.forEach { phrase ->
            // Simulate partial growth before final
            val words = phrase.split(" ")
            for (i in 1 until words.size) {
                engine.onTranscript(words.take(i).joinToString(" "), isFinal = false)
            }
            val state = engine.onTranscript(phrase, isFinal = true)
            assertEquals(FeedbackSignal.GREEN, state.feedbackSignal)
        }

        val finalState = engine.finish()
        assertTrue(finalState.isFinished)
        val summary = finalState.summary
        assertNotNull(summary)
        assertEquals(0, summary!!.redCount)
        assertEquals(3, summary.starsEarned)
        assertTrue(summary.isCleanRun)
        assertTrue(summary.mistakes.isEmpty())
    }

    @Test
    fun `smart x1 auto-skip advances cleanly without red when child starts at 2 two-za 4`() {
        val engine = TableSessionEngine(tableNumber = 2)
        val afterStart = engine.onTranscript("2 2 ja 4", isFinal = true)

        assertEquals(FeedbackSignal.GREEN, afterStart.feedbackSignal)
        assertEquals(0, afterStart.redFlashCount)
        assertEquals(StepStatus.SKIPPED_START, afterStart.steps[0].status)
        assertEquals(StepStatus.CORRECT, afterStart.steps[1].status)
        assertEquals(2, afterStart.currentStepIndex)

        // Finish table from x3..x10 cleanly
        for (mult in 3..10) {
            engine.onTranscript("two $mult za ${2 * mult}", isFinal = true)
        }
        val summary = engine.finish().summary!!
        assertEquals(0, summary.redCount)
        assertEquals(3, summary.starsEarned)
        assertTrue(summary.isCleanRun)
    }

    @Test
    fun `counting mode works for tables 2, 3, and 5 without misreading equations`() {
        val engine5 = TableSessionEngine(tableNumber = 5)
        val state = engine5.onTranscript("5 10 15 20 25 30 35 40 45 50", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, state.feedbackSignal)
        assertEquals(0, state.redFlashCount)
        assertEquals(10, state.currentStepIndex)

        val engine3 = TableSessionEngine(tableNumber = 3)
        val state3 = engine3.onTranscript("3 6 9", isFinal = true)
        assertEquals(3, state3.currentStepIndex)
        assertEquals(0, state3.redFlashCount)
    }

    @Test
    fun `does not false-pass step 0 when child begins wrong equation two one za three`() {
        val engine = TableSessionEngine(tableNumber = 2)
        val partial1 = engine.onTranscript("two", isFinal = false)
        assertEquals(FeedbackSignal.NEUTRAL, partial1.feedbackSignal)
        assertEquals(0, partial1.currentStepIndex)

        val partial2 = engine.onTranscript("two one za", isFinal = false)
        assertEquals(FeedbackSignal.NEUTRAL, partial2.feedbackSignal)
        assertEquals(0, partial2.currentStepIndex)

        val finalState = engine.onTranscript("two one za three", isFinal = true)
        assertEquals(FeedbackSignal.RED, finalState.feedbackSignal)
        assertEquals(1, finalState.redFlashCount)
        assertEquals(1, finalState.currentStepIndex)
        assertEquals(StepStatus.WRONG, finalState.steps[0].status)
        assertEquals(MistakeType.WRONG_ANSWER, finalState.mistakes.single().type)
    }

    @Test
    fun `flow mode recovers via lookahead when step is skipped and logs missed step`() {
        val engine = TableSessionEngine(tableNumber = 7)
        engine.onTranscript("seven one za seven", isFinal = true)
        engine.onTranscript("seven two za fourteen", isFinal = true)
        // Skip 7x3=21 and go straight to 7x4=28
        val afterSkip = engine.onTranscript("seven four za twenty eight", isFinal = true)

        assertEquals(FeedbackSignal.GREEN, afterSkip.feedbackSignal)
        assertEquals(1, afterSkip.redFlashCount)
        assertEquals(StepStatus.MISSED, afterSkip.steps[2].status)
        assertEquals(StepStatus.CORRECT, afterSkip.steps[3].status)
        assertEquals(4, afterSkip.currentStepIndex)
        assertEquals(MistakeType.MISSED_STEP, afterSkip.mistakes.single().type)
        assertEquals("7 × 3 = 21", afterSkip.mistakes.single().expectedEquation)
    }

    @Test
    fun `flow mode allows immediate self-correction back to green while retaining red count`() {
        val engine = TableSessionEngine(tableNumber = 4)
        engine.onTranscript("four one za four", isFinal = true)
        val wrong = engine.onTranscript("four two za nine", isFinal = true)
        assertEquals(FeedbackSignal.RED, wrong.feedbackSignal)
        assertEquals(1, wrong.redFlashCount)

        val corrected = engine.onTranscript("four two za eight", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, corrected.feedbackSignal)
        assertEquals(StepStatus.CORRECT, corrected.steps[1].status)
        assertEquals(1, corrected.redFlashCount)
    }

    @Test
    fun `wait on mistake mode locks step in red until corrected`() {
        val engine = TableSessionEngine(tableNumber = 6, waitOnMistake = true)
        engine.onTranscript("six one za six", isFinal = true)

        val wrong = engine.onTranscript("six two za thirteen", isFinal = true)
        assertEquals(FeedbackSignal.RED, wrong.feedbackSignal)
        assertEquals(1, wrong.currentStepIndex)
        assertEquals(1, wrong.redFlashCount)

        // Skipping ahead while locked in wait-on-mistake should NOT advance
        val skipAttempt = engine.onTranscript("six three za eighteen", isFinal = true)
        assertEquals(FeedbackSignal.RED, skipAttempt.feedbackSignal)
        assertEquals(1, skipAttempt.currentStepIndex)

        val fixed = engine.onTranscript("six two za twelve", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, fixed.feedbackSignal)
        assertEquals(2, fixed.currentStepIndex)
        assertEquals(StepStatus.CORRECT, fixed.steps[1].status)
    }

    @Test
    fun `manual early finish gives 0 stars and preserves captured mistakes`() {
        val engine = TableSessionEngine(tableNumber = 12)
        engine.onTranscript("twelve one za twelve", isFinal = true)
        engine.onTranscript("twelve two za twenty five", isFinal = true)
        val finished = engine.finish()

        val summary = finished.summary!!
        assertEquals(1, summary.redCount)
        assertEquals(0, summary.starsEarned)
        assertFalse(summary.isCleanRun)
        assertEquals("12 × 2 = 24", summary.mistakes.single().expectedEquation)
    }

    @Test
    fun `handles high tables up to 20 with compound spoken products`() {
        val engine = TableSessionEngine(tableNumber = 20)
        engine.onTranscript("twenty one ja twenty", isFinal = true)
        engine.onTranscript("twenty four za eighty", isFinal = true)
        for (mult in 5..9) {
            engine.onTranscript("twenty $mult za ${20 * mult}", isFinal = true)
        }
        val state = engine.onTranscript("twenty ten za two hundred", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, state.feedbackSignal)
        assertEquals(10, state.currentStepIndex)
    }

    @Test
    fun `noise and unk tokens are ignored cleanly without false reds`() {
        val engine = TableSessionEngine(tableNumber = 3)
        val afterNoise = engine.onTranscript("[unk] umm ok [unk]", isFinal = true)
        assertEquals(FeedbackSignal.NEUTRAL, afterNoise.feedbackSignal)
        assertEquals(0, afterNoise.redFlashCount)
        assertEquals(0, afterNoise.currentStepIndex)
    }

    @Test
    fun `handles continuous flow with unknown syllables and clipped cadence`() {
        val engine = TableSessionEngine(tableNumber = 2)
        // Simulate Vosk streaming continuous partial text without pauses from 2x1 up to 2x5
        engine.onTranscript("do one blarg two", isFinal = false)
        engine.onTranscript("do one blarg two two za four", isFinal = false)
        engine.onTranscript("do one blarg two two za four two three ya six", isFinal = false)
        engine.onTranscript("do one blarg two two za four two three ya six two four cha eight", isFinal = false)
        val state = engine.onTranscript(
            "do one blarg two two za four two three ya six two four cha eight two five jar ten",
            isFinal = true,
        )

        assertEquals(FeedbackSignal.GREEN, state.feedbackSignal)
        assertEquals(0, state.redFlashCount)
        assertEquals(5, state.currentStepIndex)
    }

    @Test
    fun `matches real Pixel 7a Vosk transcripts with merged twenty-prefixed numbers`() {
        val engine = TableSessionEngine(tableNumber = 2)

        // Exact transcript sequence observed from Pixel 7a Vosk en-IN logs
        engine.onTranscript("twenty two", isFinal = false)
        val s1 = engine.onTranscript("twenty two", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s1.feedbackSignal)
        assertEquals(1, s1.currentStepIndex)

        engine.onTranscript("twenty four", isFinal = false)
        val s2 = engine.onTranscript("twenty four", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s2.feedbackSignal)
        assertEquals(2, s2.currentStepIndex)

        engine.onTranscript("twenty six", isFinal = false)
        val s3 = engine.onTranscript("twenty six", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s3.feedbackSignal)
        assertEquals(3, s3.currentStepIndex)

        // Noise partial revised into "eight" on final
        engine.onTranscript("it", isFinal = false)
        val s4 = engine.onTranscript("eight", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s4.feedbackSignal)
        assertEquals(4, s4.currentStepIndex)

        // "twenty five" partial must wait without red flash until "ten" arrives
        val p5 = engine.onTranscript("twenty five", isFinal = false)
        assertEquals(0, p5.redFlashCount)
        engine.onTranscript("to five job", isFinal = false)
        engine.onTranscript("twenty five", isFinal = false)
        engine.onTranscript("twenty five ten", isFinal = false)
        val s5 = engine.onTranscript("twenty five ten", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s5.feedbackSignal)
        assertEquals(0, s5.redFlashCount)
        assertEquals(5, s5.currentStepIndex)

        // Explicit step 6 & 7 before clipped "to a sixteen" at step 8
        engine.onTranscript("twelve", isFinal = true)
        engine.onTranscript("fourteen", isFinal = true)

        // Clipped "to a sixteen" followed by final revision "sixteen"
        engine.onTranscript("to a sixteen", isFinal = false)
        val s8 = engine.onTranscript("sixteen", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s8.feedbackSignal)
        assertEquals(8, s8.currentStepIndex)

        engine.onTranscript("eighteen", isFinal = true)
        engine.onTranscript("twenty", isFinal = false)
        val s10 = engine.onTranscript("twenty", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, s10.feedbackSignal)
        assertEquals(10, s10.currentStepIndex)
    }

    @Test
    fun `bare wrong answer 10 when asked 2x3 logs red and does not jump to 2x6`() {
        val engine = TableSessionEngine(tableNumber = 2)
        engine.onTranscript("two one ja two", isFinal = true)
        engine.onTranscript("two two ja four", isFinal = true)
        assertEquals(2, engine.currentState().currentStepIndex) // Asking 2 x 3 = ?

        val afterWrong = engine.onTranscript("ten", isFinal = true)
        assertEquals(FeedbackSignal.RED, afterWrong.feedbackSignal)
        assertEquals(1, afterWrong.redFlashCount)
        assertEquals(3, afterWrong.currentStepIndex) // Moves only to 2 x 4, NOT 2 x 6
        assertEquals("2 × 3 = 6", afterWrong.mistakes.single().expectedEquation)
        assertEquals("10", afterWrong.mistakes.single().heardText)
    }

    @Test
    fun `does not jump steps on noisy partial to-to-afford-to or trailing tableNumber`() {
        val engine = TableSessionEngine(tableNumber = 2)
        engine.onTranscript("two", isFinal = true) // 2x1=2

        // Breath/hesitation "two" on step 1 (2x2=4) must NOT log false red or jump to 2x3
        val afterBreath = engine.onTranscript("two", isFinal = true)
        assertEquals(1, afterBreath.currentStepIndex)
        assertEquals(0, afterBreath.redFlashCount)

        // Unstable partial "to to afford to" must NOT jump steps before final
        val unstablePartial = engine.onTranscript("to to afford to", isFinal = false)
        assertEquals(1, unstablePartial.currentStepIndex)
        assertEquals(0, unstablePartial.redFlashCount)

        // Far-ahead step (2x9 from 2x2, beyond LOOKAHEAD_WINDOW=2) must NOT teleport across 7 steps
        val farJumpBlocked = engine.onTranscript("two nine hundred eighteen", isFinal = true)
        assertEquals(2, farJumpBlocked.currentStepIndex)
        assertEquals(1, farJumpBlocked.redFlashCount)
        assertEquals(FeedbackSignal.RED, farJumpBlocked.feedbackSignal)
    }

    @Test
    fun `noisy repetition loop logs at most one wrong step instead of cascading across table`() {
        val engine = TableSessionEngine(tableNumber = 3)
        engine.onTranscript("three one ja three", isFinal = true)
        assertEquals(1, engine.currentState().currentStepIndex) // Asking 3 x 2 = 6

        val afterLoop = engine.onTranscript("3, 4, 4, 4, 4, 4, 4,", isFinal = true)
        assertEquals(FeedbackSignal.RED, afterLoop.feedbackSignal)
        assertEquals(1, afterLoop.redFlashCount)
        assertEquals(2, afterLoop.currentStepIndex) // Advances at most 1 step to 3 x 3, NOT 3 x 9!

        // Reach step 7 (3 x 8) and ensure within-window lookahead + compound "two nine hundred eighteen" style works
        val engine2 = TableSessionEngine(tableNumber = 2)
        for (mult in 1..7) {
            engine2.onTranscript("two $mult za ${2 * mult}", isFinal = true)
        }
        val lookaheadHit = engine2.onTranscript("two nine hundred eighteen", isFinal = true)
        assertEquals(9, lookaheadHit.currentStepIndex)
        assertEquals(FeedbackSignal.GREEN, lookaheadHit.feedbackSignal)
    }
}
