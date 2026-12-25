package com.bolbuddy.core.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyReportTest {
    private val wednesday = LocalDate.of(2026, 1, 14)

    private fun day(daysAgo: Long, percent: Int, book: Long? = ENGLISH, answers: Int = 10, lessons: Int = 1) =
        PracticeDay(wednesday.minusDays(daysAgo).toEpochDay(), book, lessons, answers, percent * answers)

    private fun report(period: ReportPeriod, vararg days: PracticeDay) = StudyReport.of(days.toList(), period, wednesday)

    @Test
    fun `nothing practised gives an empty report`() {
        for (period in ReportPeriod.entries) {
            val report = report(period)
            assertNull(report.score)
            assertEquals(0 to 0, report.lessons to report.daysPractised)
            assertTrue(report.books.isEmpty())
            assertTrue(report.bars.all { it.percent == null })
        }
    }

    @Test
    fun `seven days are compared with the seven days before, and days without practice stay empty`() {
        val report = report(
            ReportPeriod.SEVEN_DAYS,
            day(0, 80), day(0, 60, HINDI, lessons = 2), day(6, 90), day(7, 50), day(13, 40, HINDI), day(14, 0),
        )
        assertEquals(Score(77, 45, ScoreBefore.SAME_DAYS_BEFORE), report.score)
        assertEquals(32, report.score?.change)
        assertEquals(4 to 2, report.lessons to report.daysPractised)
        assertEquals(BarLength.DAY, report.barLength)
        assertEquals(listOf(90, null, null, null, null, null, 70), report.bars.map { it.percent })
        assertEquals(wednesday.minusDays(6), report.bars.first().firstDay)
        assertEquals(mapOf(ENGLISH to Score(85, 50, ScoreBefore.SAME_DAYS_BEFORE), HINDI to Score(60, 40, ScoreBefore.SAME_DAYS_BEFORE)), report.books)
    }

    @Test
    fun `a long lesson counts for more than a short one`() {
        assertEquals(95, report(ReportPeriod.TODAY, day(0, 0, answers = 1), day(0, 100, HINDI, answers = 19)).score?.percent)
    }

    @Test
    fun `today is compared with yesterday, or with the last time`() {
        assertEquals(Score(80, 60, ScoreBefore.YESTERDAY), report(ReportPeriod.TODAY, day(0, 80), day(1, 60), day(2, 10)).score)
        assertEquals(Score(80, 10, ScoreBefore.LAST_TIME), report(ReportPeriod.TODAY, day(0, 80), day(5, 10), day(9, 90)).score)
        assertEquals(Score(80), report(ReportPeriod.TODAY, day(0, 80)).score)
        assertNull(report(ReportPeriod.TODAY, day(1, 60)).score)
    }

    @Test
    fun `without anything before the period the beginning is the comparison`() {
        assertEquals(Score(70, 60, ScoreBefore.FIRST_DAY), report(ReportPeriod.THIRTY_DAYS, day(0, 80), day(3, 60)).score)
        assertEquals(Score(80), report(ReportPeriod.THIRTY_DAYS, day(0, 80)).score)
        // Practice from long before the period is not "just before".
        assertEquals(Score(70, 60, ScoreBefore.FIRST_DAY), report(ReportPeriod.SEVEN_DAYS, day(0, 80), day(3, 60), day(60, 0)).score)
        assertEquals(Score(55, 40, ScoreBefore.FIRST_MONTH), report(ReportPeriod.ALL, day(0, 70), day(100, 40)).score)
        // A book started later has its own beginning.
        val books = report(ReportPeriod.ALL, day(0, 70), day(100, 40), day(0, 90, null), day(2, 50, null)).books
        assertEquals(Score(70, 50, ScoreBefore.FIRST_DAY), books[null])
    }

    @Test
    fun `bars grow from days to years with the length of the period`() {
        fun bars(period: ReportPeriod, vararg days: PracticeDay) = report(period, *days).let { it.barLength to it.bars.size }
        assertEquals(BarLength.WEEK to 5, bars(ReportPeriod.THIRTY_DAYS, day(0, 80)))
        assertEquals(BarLength.MONTH to 4, bars(ReportPeriod.NINETY_DAYS, day(0, 80)))
        assertEquals(BarLength.DAY to 4, bars(ReportPeriod.ALL, day(0, 80), day(3, 80)))
        assertEquals(BarLength.WEEK to 3, bars(ReportPeriod.ALL, day(0, 80), day(16, 80)))
        assertEquals(BarLength.MONTH to 12, bars(ReportPeriod.ALL, day(0, 80), day(340, 80)))
        assertEquals(BarLength.YEAR to 2, bars(ReportPeriod.ALL, day(0, 80), day(350, 80)))
    }

    @Test
    fun `the first bar starts with the period and holds only its days`() {
        val bars = report(ReportPeriod.THIRTY_DAYS, day(0, 80), day(29, 40), day(30, 0)).bars
        assertEquals(wednesday.minusDays(29), bars.first().firstDay)
        assertEquals(listOf(40, null, null, null, 80), bars.map { it.percent })
    }

    @Test
    fun `missed parts are whole phrases, the most often missed first`() {
        val question = StudyQuizItem(
            type = StudyQuestionType.QA,
            promptText = "Why do birds love the banyan tree?",
            expectedAnswer = "They eat its red fruits, and make safe nests.",
        )
        val missed = question.mostMissed(
            listOf(
                "they eat its red fruits and make",
                "they its red fruits and make",
                "they eat its red fruits and make safe nests",
                "they its red fruits and make",
            ),
        )
        assertEquals(listOf(MissedPart("safe nests", 3), MissedPart("eat", 2)), missed)
        assertTrue(question.mostMissed(emptyList()).isEmpty())
        assertEquals(listOf(MissedPart("They eat its red fruits, and make safe nests", 1)), question.mostMissed(listOf("")))
    }

    private companion object {
        const val ENGLISH = 2L
        const val HINDI = 3L
    }
}
