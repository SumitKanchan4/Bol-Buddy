package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RandomTableQuizEngineTest {

    @Test
    fun `generator covers full single table and avoids x1 in mixed table drills`() {
        val single = RandomTableQuizEngine.generateQuestions(minTable = 7, maxTable = 7, count = 10, random = Random(42))
        assertEquals(10, single.size)
        assertEquals((1..10).toSet(), single.map { it.multiplier }.toSet())

        val mixed = RandomTableQuizEngine.generateQuestions(minTable = 2, maxTable = 12, count = 15, random = Random(7))
        assertEquals(15, mixed.size)
        assertTrue(mixed.all { it.tableNumber in 2..12 && it.multiplier in 2..10 })
        assertEquals(15, mixed.map { it.tableNumber to it.multiplier }.toSet().size)
    }

    @Test
    fun `accepts direct product and Indian cadence equation while guarding x1 echo`() {
        val questions = listOf(
            RandomTableQuestion(index = 0, tableNumber = 7, multiplier = 6),
            RandomTableQuestion(index = 1, tableNumber = 7, multiplier = 1),
            RandomTableQuestion(index = 2, tableNumber = 8, multiplier = 4),
            RandomTableQuestion(index = 3, tableNumber = 9, multiplier = 3),
        )
        val engine = RandomTableQuizEngine(minTable = 7, maxTable = 9, waitOnMistake = false, questions = questions)

        // Direct product on partial triggers immediate match
        val s1 = engine.onTranscript("forty two", isFinal = false)
        assertEquals(FeedbackSignal.GREEN, s1.feedbackSignal)
        assertEquals(1, s1.currentIndex)

        // On 7 x 1, partial "seven" must wait in case child says "seven ones are eight"
        val partialEcho = engine.onTranscript("seven", isFinal = false)
        assertEquals(1, partialEcho.currentIndex)

        // Full wrong equation "seven ones are eight" logs RED
        val wrongX1 = engine.onTranscript("seven ones are eight", isFinal = true)
        assertEquals(FeedbackSignal.RED, wrongX1.feedbackSignal)
        assertEquals(2, wrongX1.currentIndex)

        // Merged Indian ASR cadence "84" + "32" ("eighty four thirty two") matches 8 x 4 = 32
        val mergedMatch = engine.onTranscript("eighty four thirty two", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, mergedMatch.feedbackSignal)
        assertEquals(3, mergedMatch.currentIndex)

        // Full Indian phrase "9 3 ja 27" matches 9 x 3 = 27
        val phraseMatch = engine.onTranscript("9 3 ja 27", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, phraseMatch.feedbackSignal)
        assertEquals(4, phraseMatch.currentIndex)

        val finished = engine.finish()
        val summary = finished.summary!!
        assertEquals(4, summary.totalQuestions)
        assertEquals(3, summary.correctCount)
        assertEquals(75, summary.accuracyPercent)
        assertEquals(1, summary.missedQuestions.size)
        assertEquals("7 × 1 = 7", summary.mistakes.single().expectedEquation)
        assertEquals(FeedbackSignal.AMBER, finished.overallAccuracySignal)
    }

    @Test
    fun `wait on mistake stays on question until corrected and skip logs missed question`() {
        val questions = listOf(
            RandomTableQuestion(index = 0, tableNumber = 6, multiplier = 7),
            RandomTableQuestion(index = 1, tableNumber = 12, multiplier = 4),
        )
        val engine = RandomTableQuizEngine(minTable = 6, maxTable = 12, waitOnMistake = true, questions = questions)

        // Unstable partial wrong number does not fire RED prematurely
        val partialWrong = engine.onTranscript("forty", isFinal = false)
        assertEquals(0, partialWrong.redFlashCount)

        // Final wrong number stays on index 0 in Wait mode
        val finalWrong = engine.onTranscript("forty eight", isFinal = true)
        assertEquals(FeedbackSignal.RED, finalWrong.feedbackSignal)
        assertEquals(0, finalWrong.currentIndex)
        assertEquals(1, finalWrong.redFlashCount)

        // Child corrects with 42 -> recovers to GREEN and moves to question 1
        val recovered = engine.onTranscript("42", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, recovered.feedbackSignal)
        assertEquals(1, recovered.currentIndex)

        // Skip question 1 -> logs missed and moves past end
        val skipped = engine.skipCurrentQuestion()
        assertEquals(FeedbackSignal.RED, skipped.feedbackSignal)
        assertEquals(2, skipped.currentIndex)

        val summary = engine.finish().summary!!
        assertEquals(50, summary.accuracyPercent)
        assertEquals(1, summary.missedQuestions.size)
        assertEquals(12, summary.missedQuestions.single().tableNumber)
        assertFalse(summary.isCleanRun)
    }

    @Test
    fun `overall accuracy signal follows 80 green 50 amber below 50 red thresholds`() {
        val qs = (2..6).mapIndexed { i, t -> RandomTableQuestion(i, t, 2) }
        val engine = RandomTableQuizEngine(minTable = 2, maxTable = 6, waitOnMistake = false, questions = qs)

        engine.onTranscript("4", isFinal = true) // 1/1 = 100% -> GREEN
        assertEquals(FeedbackSignal.GREEN, engine.currentState().overallAccuracySignal)

        engine.onTranscript("99", isFinal = true) // 1/2 = 50% -> AMBER
        assertEquals(FeedbackSignal.AMBER, engine.currentState().overallAccuracySignal)

        engine.onTranscript("99", isFinal = true) // 1/3 = 33% -> RED
        assertEquals(FeedbackSignal.RED, engine.currentState().overallAccuracySignal)

        engine.onTranscript("10", isFinal = true) // 2/4 = 50% -> AMBER
        assertEquals(FeedbackSignal.AMBER, engine.currentState().overallAccuracySignal)

        engine.onTranscript("12", isFinal = true) // 3/5 = 60% -> AMBER
        assertEquals(FeedbackSignal.AMBER, engine.currentState().overallAccuracySignal)
    }

    @Test
    fun `clear spoken prompts ignore hesitation words and repeated question setup`() {
        val q = RandomTableQuestion(index = 0, tableNumber = 7, multiplier = 6)
        assertEquals("What is 7 times 6?", q.spokenPrompt)
        assertEquals("7 times 6 is 42", q.spokenCorrection)

        val engine = RandomTableQuizEngine(minTable = 7, maxTable = 7, waitOnMistake = false, questions = listOf(q))

        // Hesitation words do not fail the question
        val hesitation = engine.onTranscript("um wait what", isFinal = true)
        assertEquals(0, hesitation.currentIndex)
        assertEquals(0, hesitation.redFlashCount)

        // Repeating prompt factors before saying the answer waits safely
        val repeatedSetup = engine.onTranscript("seven sixes are", isFinal = true)
        assertEquals(0, repeatedSetup.currentIndex)
        assertEquals(0, repeatedSetup.redFlashCount)

        // Saying the actual answer right after succeeds
        val answered = engine.onTranscript("42", isFinal = true)
        assertEquals(1, answered.currentIndex)
        assertEquals(FeedbackSignal.GREEN, answered.feedbackSignal)
    }
}
