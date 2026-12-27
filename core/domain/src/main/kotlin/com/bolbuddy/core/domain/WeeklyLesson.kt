package com.bolbuddy.core.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** The days on which a lesson that repeats every week began, at or after [from] and before [until]. Monday is 1. */
fun daysOfWeeklyLesson(weekday: Int, minuteOfDay: Int, from: LocalDateTime, until: LocalDateTime): List<LocalDate> {
    val first = from.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(weekday)))
    return generateSequence(first) { it.plusWeeks(1) }
        .map { it.atStartOfDay().plusMinutes(minuteOfDay.toLong()) }
        .dropWhile { it < from }
        .takeWhile { it < until }
        .map { it.toLocalDate() }
        .toList()
}
