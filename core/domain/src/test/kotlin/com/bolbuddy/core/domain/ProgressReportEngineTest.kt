package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ProgressReportEngineTest {

    private val zone = ZoneId.of("UTC")
    private val nowMs = ZonedDateTime.of(2026, 12, 9, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val oneDayMs = 86_400_000L

    private val catalog = listOf(
        ReportSubjectCatalogEntry(id = 1L, name = "Maths", classLabel = "Class 3"),
        ReportSubjectCatalogEntry(id = 2L, name = "English", classLabel = "Class 3"),
        ReportSubjectCatalogEntry(id = 3L, name = "Science", classLabel = "Class 3"),
    )

    @Test
    fun emptyHistoryReturnsEmptySnapshot() {
        val report = ProgressReportEngine.buildReport(
            sessions = emptyList(),
            activeClassSubjects = catalog,
            period = ReportPeriod.SEVEN_DAYS,
            nowEpochMs = nowMs,
            zoneId = zone,
        )
        assertFalse(report.hasData)
        assertEquals(0, report.activeSessionCount)
        assertTrue(report.subjectDeltas.isEmpty())
        assertNull(report.biggestImprovement)
        assertNull(report.decliningSpot)
    }

    @Test
    fun singleSessionShowsBaselineWithoutFalseDelta() {
        val single = listOf(
            session(id = 1, subjectId = 2L, subjectName = "English", topicId = 20L, topicTitle = "Wake Up", mode = "POEMS", accuracy = 84, daysAgo = 1),
        )
        val report = ProgressReportEngine.buildReport(
            sessions = single,
            activeClassSubjects = catalog,
            period = ReportPeriod.SEVEN_DAYS,
            nowEpochMs = nowMs,
            zoneId = zone,
        )
        assertTrue(report.hasData)
        assertTrue(report.isBaselineOnly)
        assertEquals(84, report.currentAvgPercent)
        assertEquals(0, report.overallDeltaPercent)
        assertTrue(report.subjectDeltas.single().isBaselineOnly)
    }

    @Test
    fun sevenDayReportComputesImprovedAndDeclinedSubjectsAndWeakChapter() {
        val sessions = listOf(
            // Prior 7 days (daysAgo = 8..12)
            session(id = 1, subjectId = 1L, subjectName = "Maths", topicId = null, topicTitle = null, mode = "RANDOM_TABLES", accuracy = 78, daysAgo = 10),
            session(id = 2, subjectId = 3L, subjectName = "Science", topicId = 30L, topicTitle = "Ch. 1: Plants", mode = "STUDY_QA", accuracy = 80, daysAgo = 9),
            // Current 7 days (daysAgo = 0..4)
            session(id = 3, subjectId = 1L, subjectName = "Maths", topicId = null, topicTitle = null, mode = "TABLES", accuracy = 92, daysAgo = 2),
            session(id = 4, subjectId = 3L, subjectName = "Science", topicId = 30L, topicTitle = "Ch. 1: Plants", mode = "STUDY_QA", accuracy = 62, daysAgo = 0),
        )

        val report = ProgressReportEngine.buildReport(
            sessions = sessions,
            activeClassSubjects = catalog,
            period = ReportPeriod.SEVEN_DAYS,
            nowEpochMs = nowMs,
            zoneId = zone,
        )

        assertTrue(report.hasData)
        assertFalse(report.isBaselineOnly)
        assertEquals(77, report.currentAvgPercent) // (92 + 62) / 2
        assertEquals(79, report.previousAvgPercent) // (78 + 80) / 2
        assertEquals(-2, report.overallDeltaPercent)
        assertEquals(1, report.todaySessionsCount)
        assertEquals(2, report.trendPoints.size)

        val tablesDelta = report.subjectDeltas.first { it.displayName == "Maths Tables" }
        assertEquals(92, tablesDelta.currentPercent)
        assertEquals(78, tablesDelta.previousPercent)
        assertEquals(14, tablesDelta.deltaPercent)

        val scienceDelta = report.subjectDeltas.first { it.displayName == "Science" }
        assertEquals(62, scienceDelta.currentPercent)
        assertEquals(80, scienceDelta.previousPercent)
        assertEquals(-18, scienceDelta.deltaPercent)

        assertNotNull(report.biggestImprovement)
        assertEquals("Maths Tables", report.biggestImprovement?.title)

        assertNotNull(report.decliningSpot)
        assertEquals(30L, report.decliningSpot?.topicId)
        assertEquals(-18, report.decliningSpot?.deltaPercent)
    }

    @Test
    fun thirtyDayAndAllTimeReportsAggregateTrendBuckets() {
        val sessions = listOf(
            session(id = 1, subjectId = 2L, subjectName = "English", topicId = 20L, topicTitle = "Unit 1", mode = "STUDY_QA", accuracy = 60, daysAgo = 25),
            session(id = 2, subjectId = 2L, subjectName = "English", topicId = 20L, topicTitle = "Unit 1", mode = "STUDY_QA", accuracy = 70, daysAgo = 18),
            session(id = 3, subjectId = 2L, subjectName = "English", topicId = 20L, topicTitle = "Unit 1", mode = "STUDY_QA", accuracy = 82, daysAgo = 10),
            session(id = 4, subjectId = 2L, subjectName = "English", topicId = 20L, topicTitle = "Unit 1", mode = "STUDY_QA", accuracy = 90, daysAgo = 1),
        )

        val thirty = ProgressReportEngine.buildReport(
            sessions = sessions,
            activeClassSubjects = catalog,
            period = ReportPeriod.THIRTY_DAYS,
            nowEpochMs = nowMs,
            zoneId = zone,
        )
        assertEquals(4, thirty.activeSessionCount)
        assertEquals(4, thirty.trendPoints.size)
        assertEquals(86, thirty.currentAvgPercent) // recent half (82, 90)
        assertEquals(65, thirty.previousAvgPercent) // early half (60, 70)
        assertEquals(21, thirty.overallDeltaPercent)

        val all = ProgressReportEngine.buildReport(
            sessions = sessions,
            activeClassSubjects = catalog,
            period = ReportPeriod.ALL_TIME,
            nowEpochMs = nowMs,
            zoneId = zone,
        )
        assertEquals(4, all.activeSessionCount)
        assertEquals("Start", all.trendPoints.first().label)
        assertEquals("Now", all.trendPoints.last().label)
        assertEquals(21, all.overallDeltaPercent)
    }

    private fun session(
        id: Long,
        subjectId: Long?,
        subjectName: String?,
        topicId: Long?,
        topicTitle: String?,
        mode: String,
        accuracy: Int,
        daysAgo: Long,
    ): ReportSessionRecord = ReportSessionRecord(
        id = id,
        subjectId = subjectId,
        subjectName = subjectName,
        topicId = topicId,
        topicTitle = topicTitle,
        mode = mode,
        targetLabel = topicTitle ?: mode,
        accuracyPercent = accuracy,
        totalQuestions = 10,
        correctCount = (accuracy / 10).coerceIn(0, 10),
        starsEarned = if (accuracy == 100) 3 else 2,
        completedAtEpochMs = nowMs - daysAgo * oneDayMs,
    )
}
