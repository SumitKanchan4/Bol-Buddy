package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyQuizEngineTest {

    @Test
    fun `qa allows 80 percent word match pass and highlights words incrementally`() {
        val item = StudyQuizItem(
            id = 1L,
            type = StudyQuestionType.QA,
            promptText = "Why do plants need sunlight?",
            expectedAnswer = "Plants make food using sunlight water",
            languageTag = PoemTextNormalizer.LANG_ENGLISH,
        )
        val engine = StudyQuizEngine(
            subjectName = "Science",
            chapterTitle = "Plants",
            waitOnMistake = false,
            items = listOf(item),
        )

        // 3 of 6 words -> 50% -> AMBER live badge, does not pass yet
        val halfState = engine.onTranscript("plants make food", isFinal = false)
        assertEquals(FeedbackSignal.AMBER, halfState.feedbackSignal)
        assertEquals(50, halfState.currentWordAccuracyPercent)
        assertEquals(0, halfState.currentIndex)
        assertTrue(halfState.activeAnswerWords.take(3).all { it.matched })
        assertFalse(halfState.activeAnswerWords[3].matched)

        // 5 of 6 words -> 83% >= 80% -> passes QA threshold with GREEN and advances
        val passState = engine.onTranscript("plants make food using sunlight", isFinal = false)
        assertEquals(FeedbackSignal.GREEN, passState.feedbackSignal)
        assertEquals(83, passState.currentWordAccuracyPercent)
        assertEquals(1, passState.currentIndex)

        val summary = engine.finish().summary!!
        assertEquals(100, summary.accuracyPercent)
        assertTrue(summary.isCleanRun)
        assertTrue(summary.mistakes.isEmpty())
    }

    @Test
    fun `blanks and word meanings enforce strict 100 percent match and log amber or red mistakes`() {
        val blank = StudyQuizItem(
            id = 1L,
            type = StudyQuestionType.FILL_BLANK,
            promptText = "Plants make food in their ____.",
            expectedAnswer = "green leaves",
            languageTag = PoemTextNormalizer.LANG_ENGLISH,
        )
        val meaning = StudyQuizItem(
            id = 2L,
            type = StudyQuestionType.WORD_MEANING,
            promptText = "आश्चर्य",
            expectedAnswer = "हैरानी",
            languageTag = PoemTextNormalizer.LANG_HINDI,
        )
        assertEquals("Plants make food in their blank.", blank.spokenPrompt)
        assertEquals("Plants make food in their green leaves.", blank.spokenCorrection)
        assertEquals("आश्चर्य का अर्थ क्या है?", meaning.spokenPrompt)
        assertEquals("आश्चर्य का अर्थ है हैरानी", meaning.spokenCorrection)

        val engine = StudyQuizEngine(
            subjectName = "Science",
            chapterTitle = "Ch 1",
            waitOnMistake = false,
            items = listOf(blank, meaning),
        )

        // Saying only "leaves" (1/2 = 50%) is AMBER and FAILS strict 100% Blank rule on final
        val partialBlankFinal = engine.onTranscript("leaves", isFinal = true)
        assertEquals(FeedbackSignal.AMBER, partialBlankFinal.feedbackSignal)
        assertEquals(1, partialBlankFinal.redFlashCount)
        assertEquals(1, partialBlankFinal.currentIndex)

        // Exact Hindi word meaning match passes cleanly (even with nukta/candrabindu variations handled)
        val hindiPass = engine.onTranscript("हैरानी", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, hindiPass.feedbackSignal)
        assertEquals(2, hindiPass.currentIndex)

        val summary = engine.finish().summary!!
        assertEquals(50, summary.accuracyPercent)
        assertEquals(1, summary.missedItems.size)
        assertEquals(50, summary.mistakes.single().accuracyPercent)
    }

    @Test
    fun `wait on mistake stays on failed qa item until corrected and skip records missed`() {
        val q1 = StudyQuizItem(
            id = 10L,
            type = StudyQuestionType.QA,
            promptText = "What is the capital of India?",
            expectedAnswer = "New Delhi is the capital",
            languageTag = PoemTextNormalizer.LANG_ENGLISH,
        )
        val q2 = StudyQuizItem(
            id = 11L,
            type = StudyQuestionType.WORD_MEANING,
            promptText = "Brave",
            expectedAnswer = "fearless",
            languageTag = PoemTextNormalizer.LANG_ENGLISH,
        )
        val engine = StudyQuizEngine(
            subjectName = "SST",
            chapterTitle = "India",
            waitOnMistake = true,
            items = listOf(q1, q2),
        )

        // Low match <50% on final -> RED, stays on q1 in Wait mode
        val red = engine.onTranscript("Mumbai", isFinal = true)
        assertEquals(FeedbackSignal.RED, red.feedbackSignal)
        assertEquals(0, red.currentIndex)
        assertEquals(1, red.redFlashCount)

        // Child corrects with full answer -> advances to q2
        val recovered = engine.onTranscript("New Delhi is the capital", isFinal = true)
        assertEquals(FeedbackSignal.GREEN, recovered.feedbackSignal)
        assertEquals(1, recovered.currentIndex)

        // Skip q2 -> marks missed and completes
        val skipped = engine.skipCurrentItem("(no answer)")
        assertEquals(FeedbackSignal.RED, skipped.feedbackSignal)
        val summary = engine.finish().summary!!
        assertEquals(50, summary.accuracyPercent)
        assertEquals(listOf(q2.id), summary.missedItems.map { it.id })
    }
}
