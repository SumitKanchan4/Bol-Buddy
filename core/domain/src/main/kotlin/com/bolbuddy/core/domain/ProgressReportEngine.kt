package com.bolbuddy.core.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Selectable timeframe on the `Reports` tab.
 */
enum class ReportPeriod(val label: String) {
    SEVEN_DAYS("7D"),
    THIRTY_DAYS("30D"),
    ALL_TIME("All"),
}

/**
 * Lightweight domain projection of a completed session used for offline trend analytics.
 */
data class ReportSessionRecord(
    val id: Long,
    val subjectId: Long?,
    val subjectName: String?,
    val topicId: Long?,
    val topicTitle: String?,
    val mode: String,
    val targetLabel: String,
    val accuracyPercent: Int,
    val totalQuestions: Int,
    val correctCount: Int,
    val starsEarned: Int,
    val completedAtEpochMs: Long,
)

/**
 * Active-class subject reference passed into [ProgressReportEngine].
 */
data class ReportSubjectCatalogEntry(
    val id: Long,
    val name: String,
    val classLabel: String,
)

/**
 * Single point plotted on the `Accuracy Over Time` trend chart.
 */
data class TrendPoint(
    val label: String,
    val accuracyPercent: Int,
    val sessionCount: Int,
)

/**
 * Current vs previous accuracy metrics for a single subject or universal Maths Tables.
 */
data class SubjectReportDelta(
    val key: String,
    val subjectId: Long?,
    val displayName: String,
    val currentPercent: Int,
    val previousPercent: Int,
    val deltaPercent: Int,
    val isBaselineOnly: Boolean,
    val sessionCount: Int,
)

/**
 * Actionable gain or declining/weak chapter card shown on the `Reports` tab.
 */
data class ChapterShiftHighlight(
    val title: String,
    val detail: String,
    val deltaPercent: Int,
    val currentPercent: Int,
    val topicId: Long?,
    val isTablesTarget: Boolean,
)

/**
 * Complete snapshot driving the `Reports` screen across `7D`, `30D`, and `All`.
 */
data class ProgressReportSnapshot(
    val period: ReportPeriod,
    val currentAvgPercent: Int,
    val previousAvgPercent: Int,
    val overallDeltaPercent: Int,
    val isBaselineOnly: Boolean,
    val comparisonLabel: String,
    val activeSessionCount: Int,
    val activeDaysCount: Int,
    val todaySessionsCount: Int,
    val trendPoints: List<TrendPoint>,
    val subjectDeltas: List<SubjectReportDelta>,
    val biggestImprovement: ChapterShiftHighlight?,
    val decliningSpot: ChapterShiftHighlight?,
) {
    val hasData: Boolean get() = activeSessionCount > 0
}

/**
 * Pure Kotlin analytics engine computing Current vs Historical performance deltas (`Improved` vs `Declined`)
 * from local session records without needing external analytics or chart libraries.
 */
object ProgressReportEngine {

    private const val ONE_DAY_MS = 86_400_000L
    private const val GOOD_MASTERY_THRESHOLD = 80

    fun buildReport(
        sessions: List<ReportSessionRecord>,
        activeClassSubjects: List<ReportSubjectCatalogEntry>,
        period: ReportPeriod,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ProgressReportSnapshot {
        val sortedAll = sessions
            .filter { it.totalQuestions > 0 || it.accuracyPercent > 0 }
            .sortedBy { it.completedAtEpochMs }

        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val todaySessions = sessions.count {
            Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zoneId).toLocalDate() == today
        }

        val (currentWindow, previousWindow, defaultComparisonLabel) = slicePeriodWindows(
            sortedSessions = sortedAll,
            period = period,
            nowEpochMs = nowEpochMs,
        )

        if (currentWindow.isEmpty()) {
            return ProgressReportSnapshot(
                period = period,
                currentAvgPercent = 0,
                previousAvgPercent = 0,
                overallDeltaPercent = 0,
                isBaselineOnly = true,
                comparisonLabel = "No sessions in this window",
                activeSessionCount = 0,
                activeDaysCount = 0,
                todaySessionsCount = todaySessions,
                trendPoints = emptyList(),
                subjectDeltas = emptyList(),
                biggestImprovement = null,
                decliningSpot = null,
            )
        }

        val overallDelta = computeComparisonDelta(currentWindow, previousWindow)
        val comparisonLabel = when {
            overallDelta.isBaselineOnly -> "First session baseline"
            period == ReportPeriod.ALL_TIME -> "recent vs start"
            previousWindow.isEmpty() -> "vs earlier in period"
            else -> defaultComparisonLabel
        }

        val activeDays = currentWindow
            .map { Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zoneId).toLocalDate() }
            .distinct()
            .size

        val trendPoints = buildTrendPoints(currentWindow, period, nowEpochMs, zoneId)
        val subjectDeltas = buildSubjectDeltas(
            currentWindow = currentWindow,
            previousWindow = previousWindow,
            activeClassSubjects = activeClassSubjects,
        )

        val biggestImprovement = subjectDeltas
            .filter { !it.isBaselineOnly && it.deltaPercent > 0 }
            .maxByOrNull { it.deltaPercent }
            ?.let { s ->
                ChapterShiftHighlight(
                    title = s.displayName,
                    detail = "${s.previousPercent}% -> ${s.currentPercent}% (+${s.deltaPercent}%)",
                    deltaPercent = s.deltaPercent,
                    currentPercent = s.currentPercent,
                    topicId = null,
                    isTablesTarget = s.key == KEY_TABLES,
                )
            }

        val chapterOrSubjectWeak = findDecliningOrWeakHighlight(currentWindow, previousWindow, activeClassSubjects)

        return ProgressReportSnapshot(
            period = period,
            currentAvgPercent = overallDelta.current,
            previousAvgPercent = overallDelta.previous,
            overallDeltaPercent = overallDelta.delta,
            isBaselineOnly = overallDelta.isBaselineOnly,
            comparisonLabel = comparisonLabel,
            activeSessionCount = currentWindow.size,
            activeDaysCount = activeDays,
            todaySessionsCount = todaySessions,
            trendPoints = trendPoints,
            subjectDeltas = subjectDeltas,
            biggestImprovement = biggestImprovement,
            decliningSpot = chapterOrSubjectWeak,
        )
    }

    private fun slicePeriodWindows(
        sortedSessions: List<ReportSessionRecord>,
        period: ReportPeriod,
        nowEpochMs: Long,
    ): Triple<List<ReportSessionRecord>, List<ReportSessionRecord>, String> {
        return when (period) {
            ReportPeriod.SEVEN_DAYS -> {
                val startCurr = nowEpochMs - 7L * ONE_DAY_MS
                val startPrev = nowEpochMs - 14L * ONE_DAY_MS
                val curr = sortedSessions.filter { it.completedAtEpochMs in startCurr..nowEpochMs }
                val prev = sortedSessions.filter { it.completedAtEpochMs in startPrev until startCurr }
                Triple(curr, prev, "vs prev 7 days")
            }
            ReportPeriod.THIRTY_DAYS -> {
                val startCurr = nowEpochMs - 30L * ONE_DAY_MS
                val startPrev = nowEpochMs - 60L * ONE_DAY_MS
                val curr = sortedSessions.filter { it.completedAtEpochMs in startCurr..nowEpochMs }
                val prev = sortedSessions.filter { it.completedAtEpochMs in startPrev until startCurr }
                Triple(curr, prev, "vs prev 30 days")
            }
            ReportPeriod.ALL_TIME -> {
                // Plot full history in trendPoints/count, while computeComparisonDelta splits chronologically into early vs recent when previous is empty.
                Triple(sortedSessions, emptyList(), "recent vs start")
            }
        }
    }

    private data class DeltaCalcResult(
        val current: Int,
        val previous: Int,
        val delta: Int,
        val isBaselineOnly: Boolean,
    )

    private fun computeComparisonDelta(
        current: List<ReportSessionRecord>,
        previous: List<ReportSessionRecord>,
    ): DeltaCalcResult {
        if (current.isEmpty()) {
            return DeltaCalcResult(current = 0, previous = 0, delta = 0, isBaselineOnly = true)
        }
        return if (previous.isNotEmpty()) {
            val currAvg = current.map { it.accuracyPercent }.average().roundToInt()
            val prevAvg = previous.map { it.accuracyPercent }.average().roundToInt()
            DeltaCalcResult(
                current = currAvg,
                previous = prevAvg,
                delta = currAvg - prevAvg,
                isBaselineOnly = false,
            )
        } else if (current.size >= 2) {
            val mid = current.size / 2
            val early = current.take(mid).map { it.accuracyPercent }.average().roundToInt()
            val recent = current.drop(mid).map { it.accuracyPercent }.average().roundToInt()
            DeltaCalcResult(
                current = recent,
                previous = early,
                delta = recent - early,
                isBaselineOnly = false,
            )
        } else {
            val single = current.first().accuracyPercent
            DeltaCalcResult(current = single, previous = single, delta = 0, isBaselineOnly = true)
        }
    }

    private fun buildTrendPoints(
        sessions: List<ReportSessionRecord>,
        period: ReportPeriod,
        nowEpochMs: Long,
        zoneId: ZoneId,
    ): List<TrendPoint> {
        if (sessions.isEmpty()) return emptyList()
        return when (period) {
            ReportPeriod.SEVEN_DAYS -> {
                val groupedByDate = sessions.groupBy {
                    Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zoneId).toLocalDate()
                }
                val startDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate().minusDays(6)
                (0L..6L).mapNotNull { offset ->
                    val date = startDate.plusDays(offset)
                    val daySessions = groupedByDate[date] ?: return@mapNotNull null
                    val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    TrendPoint(
                        label = label,
                        accuracyPercent = daySessions.map { it.accuracyPercent }.average().roundToInt(),
                        sessionCount = daySessions.size,
                    )
                }
            }
            ReportPeriod.THIRTY_DAYS -> {
                val buckets = Array(4) { mutableListOf<ReportSessionRecord>() }
                val startMs = nowEpochMs - 30L * ONE_DAY_MS
                val weekMs = (30L * ONE_DAY_MS) / 4L
                sessions.forEach { s ->
                    val idx = (((s.completedAtEpochMs - startMs).coerceAtLeast(0L)) / weekMs).toInt().coerceIn(0, 3)
                    buckets[idx].add(s)
                }
                buckets.mapIndexedNotNull { idx, items ->
                    if (items.isEmpty()) null
                    else TrendPoint(
                        label = "W${idx + 1}",
                        accuracyPercent = items.map { it.accuracyPercent }.average().roundToInt(),
                        sessionCount = items.size,
                    )
                }
            }
            ReportPeriod.ALL_TIME -> {
                val chunkSize = ((sessions.size + 4) / 5).coerceAtLeast(1)
                sessions.chunked(chunkSize).mapIndexed { idx, chunk ->
                    val lbl = if (idx == 0) "Start" else if (idx == (sessions.size - 1) / chunkSize) "Now" else "P${idx + 1}"
                    TrendPoint(
                        label = lbl,
                        accuracyPercent = chunk.map { it.accuracyPercent }.average().roundToInt(),
                        sessionCount = chunk.size,
                    )
                }
            }
        }
    }

    private fun buildSubjectDeltas(
        currentWindow: List<ReportSessionRecord>,
        previousWindow: List<ReportSessionRecord>,
        activeClassSubjects: List<ReportSubjectCatalogEntry>,
    ): List<SubjectReportDelta> {
        val activeIds = activeClassSubjects.map { it.id }.toSet()
        val subjectNameById = activeClassSubjects.associate { it.id to it.name }

        fun bucketKey(record: ReportSessionRecord): Pair<String, String>? = when {
            record.mode == "TABLES" || record.mode == "RANDOM_TABLES" -> KEY_TABLES to "Maths Tables"
            record.subjectId != null && record.subjectId in activeIds -> {
                "subj_${record.subjectId}" to (subjectNameById[record.subjectId] ?: record.subjectName ?: "Study")
            }
            record.subjectId != null -> "subj_${record.subjectId}" to (record.subjectName ?: "Study")
            else -> null
        }

        val currGrouped = currentWindow.mapNotNull { r -> bucketKey(r)?.let { it to r } }.groupBy({ it.first }, { it.second })
        val prevGrouped = previousWindow.mapNotNull { r -> bucketKey(r)?.let { it to r } }.groupBy({ it.first }, { it.second })

        return currGrouped.entries.map { (keyPair, currList) ->
            val (key, displayName) = keyPair
            val prevList = prevGrouped[keyPair].orEmpty()
            val deltaCalc = computeComparisonDelta(currList, prevList)
            val subjId = if (key == KEY_TABLES) null else key.removePrefix("subj_").toLongOrNull()
            SubjectReportDelta(
                key = key,
                subjectId = subjId,
                displayName = displayName,
                currentPercent = deltaCalc.current,
                previousPercent = deltaCalc.previous,
                deltaPercent = deltaCalc.delta,
                isBaselineOnly = deltaCalc.isBaselineOnly,
                sessionCount = currList.size,
            )
        }.sortedWith(compareBy<SubjectReportDelta> { it.deltaPercent }.thenBy { it.currentPercent })
    }

    private fun findDecliningOrWeakHighlight(
        currentWindow: List<ReportSessionRecord>,
        previousWindow: List<ReportSessionRecord>,
        activeClassSubjects: List<ReportSubjectCatalogEntry>,
    ): ChapterShiftHighlight? {
        val activeIds = activeClassSubjects.map { it.id }.toSet()
        val topicCurr = currentWindow
            .filter { it.topicId != null && (it.subjectId == null || it.subjectId in activeIds) }
            .groupBy { it.topicId!! }
        val topicPrev = previousWindow
            .filter { it.topicId != null && (it.subjectId == null || it.subjectId in activeIds) }
            .groupBy { it.topicId!! }

        val chapterDeltas = topicCurr.entries.map { (topicId, items) ->
            val prevItems = topicPrev[topicId].orEmpty()
            val delta = computeComparisonDelta(items, prevItems)
            val sample = items.last()
            val prefix = sample.subjectName?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
            val title = prefix + (sample.topicTitle ?: sample.targetLabel)
            val detail = if (!delta.isBaselineOnly && delta.delta < 0) {
                "Dropped ${delta.previous}% -> ${delta.current}% (${delta.delta}%)"
            } else {
                "${delta.current}% accuracy (${items.size} session${if (items.size > 1) "s" else ""})"
            }
            ChapterShiftHighlight(
                title = title,
                detail = detail,
                deltaPercent = delta.delta,
                currentPercent = delta.current,
                topicId = topicId,
                isTablesTarget = false,
            )
        }

        val worstDecliningChapter = chapterDeltas
            .filter { it.deltaPercent < 0 }
            .minByOrNull { it.deltaPercent }
        if (worstDecliningChapter != null) return worstDecliningChapter

        val weakestChapter = chapterDeltas
            .filter { it.currentPercent < GOOD_MASTERY_THRESHOLD }
            .minByOrNull { it.currentPercent }
        if (weakestChapter != null) return weakestChapter

        // Fallback to any declining or low-scoring subject (including Maths Tables)
        val subjects = buildSubjectDeltas(currentWindow, previousWindow, activeClassSubjects)
        val weakSubject = subjects.firstOrNull { it.deltaPercent < 0 || it.currentPercent < GOOD_MASTERY_THRESHOLD }
            ?: return null

        val detail = if (!weakSubject.isBaselineOnly && weakSubject.deltaPercent < 0) {
            "Dropped ${weakSubject.previousPercent}% -> ${weakSubject.currentPercent}% (${weakSubject.deltaPercent}%)"
        } else {
            "${weakSubject.currentPercent}% accuracy — extra practice helps!"
        }
        return ChapterShiftHighlight(
            title = weakSubject.displayName,
            detail = detail,
            deltaPercent = weakSubject.deltaPercent,
            currentPercent = weakSubject.currentPercent,
            topicId = null,
            isTablesTarget = weakSubject.key == KEY_TABLES,
        )
    }

    private const val KEY_TABLES = "tables"
}
