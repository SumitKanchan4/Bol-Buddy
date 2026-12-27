package com.bolbuddy.core.domain

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WeeklyLessonTest {
    private val monday = LocalDate.of(2026, 1, 12)
    private val five = 17 * 60

    private fun days(from: LocalDateTime, until: LocalDateTime) = daysOfWeeklyLesson(1, five, from, until)

    @Test
    fun aLessonCountsOnEveryWeekdayInBetween() {
        assertEquals(listOf(monday, monday.plusWeeks(1)), days(monday.atStartOfDay(), monday.plusDays(13).atStartOfDay()))
        assertEquals(listOf(monday.plusWeeks(1)), days(monday.plusDays(1).atStartOfDay(), monday.plusWeeks(1).atTime(17, 1)))
    }

    @Test
    fun onTheFirstAndTheLastDayTheTimeDecides() {
        assertEquals(listOf(monday), days(monday.atTime(17, 0), monday.atTime(17, 1)))
        assertEquals(emptyList<LocalDate>(), days(monday.atTime(17, 1), monday.plusDays(6).atTime(23, 59)))
        assertEquals(emptyList<LocalDate>(), days(monday.atStartOfDay(), monday.atTime(17, 0)))
    }

    @Test
    fun anEndBeforeTheStartHasNoDays() = assertEquals(emptyList<LocalDate>(), days(monday.plusWeeks(2).atStartOfDay(), monday.atStartOfDay()))
}
