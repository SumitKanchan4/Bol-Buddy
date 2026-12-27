package com.bolbuddy.ui.reports

import com.bolbuddy.core.data.BookReport
import com.bolbuddy.core.data.ItemReport
import com.bolbuddy.core.data.PastLesson
import com.bolbuddy.core.data.WeakSpot
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyReport

/** A page of Reports, from the whole child down to a single question. */
sealed interface ReportPage {
    data object Overview : ReportPage

    /** `null` for the tables, which belong to no book. */
    data class Book(val subjectId: Long?) : ReportPage
    data class Chapter(val topicId: Long) : ReportPage
    /** What was planned, day by day. */
    data object Lessons : ReportPage
    data class Table(val number: Int) : ReportPage
}

/** What Reports shows. The lists are `null` until they are read from the database. */
data class ReportsState(
    val period: ReportPeriod = ReportPeriod.SEVEN_DAYS,
    val page: ReportPage = ReportPage.Overview,
    val report: StudyReport? = null,
    val weakSpot: WeakSpot? = null,
    val book: BookReport? = null,
    val items: List<ItemReport>? = null,
    /** What was planned in the period, the newest first. */
    val pastLessons: List<PastLesson>? = null,
)
