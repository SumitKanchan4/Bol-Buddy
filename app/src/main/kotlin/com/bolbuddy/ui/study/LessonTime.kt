package com.bolbuddy.ui.study

import android.os.SystemClock

private const val MS_IN_A_MINUTE = 60_000L

/** The length of a planned lesson, from the moment it is opened. The question being asked is always finished. */
class LessonTime(minutes: Int, private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val endsAt = now() + minutes * MS_IN_A_MINUTE
    val isOver: Boolean get() = now() >= endsAt
}
