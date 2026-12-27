package com.bolbuddy.core.domain

import java.time.Duration
import java.time.LocalDateTime

/**
 * When a planned lesson is announced. The phone may deliver a reminder late, so what is due is worked out
 * from the time it was meant for up to the time it came, and one that comes too late is dropped.
 */
object ReminderTimes {
    /** At the first one a counter appears. At the others it comes back if it was swiped away, and at 0 the lesson begins. */
    val MINUTES_BEFORE = listOf(15L, 10L, 5L, 0L)

    /** So long after its start a lesson may still be announced. */
    const val LATE_MINUTES = 10L

    /** The next reminder later than [after] for lessons that begin at [starts], or `null`. */
    fun next(starts: List<LocalDateTime>, after: LocalDateTime): LocalDateTime? =
        starts.flatMap(::remindersFor).filter { it > after }.minOrNull()

    /** Whether a lesson that begins at [start] is announced now, by a reminder meant for [meantFor]. */
    fun isDue(start: LocalDateTime, meantFor: LocalDateTime, now: LocalDateTime): Boolean =
        now <= start.plusMinutes(LATE_MINUTES) && remindersFor(start).any { it in meantFor..now }

    /** Half of the way from [now] to [next], or [next] itself when it is near. */
    fun stepTowards(next: LocalDateTime, now: LocalDateTime): LocalDateTime {
        val left = Duration.between(now, next)
        return if (left > NEAR) now.plus(left.dividedBy(2)) else next
    }

    private val NEAR = Duration.ofMinutes(2)

    private fun remindersFor(start: LocalDateTime) = MINUTES_BEFORE.map(start::minusMinutes)
}
