package com.bolbuddy.core.domain

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderTimesTest {
    private val five = LocalDateTime.of(2026, 1, 14, 17, 0)
    private fun before(minutes: Long) = five.minusMinutes(minutes)

    @Test
    fun `a lesson is announced 15, 10 and 5 minutes before and at its start`() {
        val times = generateSequence(before(600)) { ReminderTimes.next(listOf(five), it) }.drop(1).toList()
        assertEquals(listOf(before(15), before(10), before(5), five), times)
    }

    @Test
    fun `the nearest of several lessons comes first, also over midnight`() {
        val early = LocalDateTime.of(2026, 1, 15, 0, 5)
        assertEquals(LocalDateTime.of(2026, 1, 14, 23, 50), ReminderTimes.next(listOf(early.plusHours(9), early), five))
        assertNull(ReminderTimes.next(emptyList(), five))
    }

    @Test
    fun `only the lesson a reminder was meant for is announced`() {
        assertTrue(ReminderTimes.isDue(five, meantFor = before(15), now = before(15)))
        assertFalse(ReminderTimes.isDue(five.plusMinutes(8), meantFor = before(5), now = before(5)))
    }

    @Test
    fun `a late reminder still comes, but not long after the start`() {
        assertTrue(ReminderTimes.isDue(five, meantFor = before(15), now = before(6)))
        assertTrue(ReminderTimes.isDue(five, meantFor = before(5), now = five.plusMinutes(10)))
        assertFalse(ReminderTimes.isDue(five, meantFor = before(5), now = five.plusMinutes(11)))
    }

    @Test
    fun `steps come nearer until the reminder itself`() {
        assertEquals(before(30), ReminderTimes.stepTowards(five, now = before(60)))
        assertEquals(five, ReminderTimes.stepTowards(five, now = before(2)))
        // Not due by itself: a step before the reminder announces nothing, one that comes after it does.
        assertFalse(ReminderTimes.isDue(five, meantFor = before(30), now = before(20)))
        assertTrue(ReminderTimes.isDue(five, meantFor = before(30), now = before(14)))
    }
}
