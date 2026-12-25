package com.bolbuddy.core.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** How far back a report looks. Today always belongs to it. */
enum class ReportPeriod(val days: Int?) {
    TODAY(1),
    SEVEN_DAYS(7),
    THIRTY_DAYS(30),
    NINETY_DAYS(90),
    ALL(null),
    ;

    /** `null` when it goes back to the very first practice. */
    fun firstDay(today: LocalDate): LocalDate? = days?.let { today.minusDays(it - 1L) }
}

/** Everything practised on one day in one book, added up by the database. */
data class PracticeDay(
    val epochDay: Long,
    /** `null` for the tables, which belong to no book. */
    val subjectId: Long?,
    val lessons: Int,
    val answers: Int,
    /** The percentage of each lesson times its answers, so a long lesson counts for more than a short one. */
    val points: Int,
) {
    val day: LocalDate get() = LocalDate.ofEpochDay(epochDay)
}

/** What a score is compared with. */
enum class ScoreBefore {
    YESTERDAY,

    /** The last day with practice, when that was not yesterday. */
    LAST_TIME,

    /** As many days as the period has, just before it. */
    SAME_DAYS_BEFORE,

    /** The beginning, when there is nothing before the period to compare with. */
    FIRST_MONTH,
    FIRST_DAY,
}

/** How much was right, and how much it was [before]. */
data class Score(val percent: Int, val before: Int? = null, val comparedWith: ScoreBefore? = null) {
    val change: Int? get() = before?.let { percent - it }
}

/** How much time one bar of the chart stands for. */
enum class BarLength { DAY, WEEK, MONTH, YEAR }

/** `null` [percent] means no practice in that time. */
data class TrendBar(val firstDay: LocalDate, val percent: Int?)

/**
 * How one child did in one period, with the change that came with it. Nothing of this is stored.
 */
data class StudyReport(
    /** `null` when nothing was practised in the period. */
    val score: Score?,
    val lessons: Int,
    val daysPractised: Int,
    val barLength: BarLength,
    val bars: List<TrendBar>,
    /** Only what was practised in the period. The key is the subject, or `null` for the tables. */
    val books: Map<Long?, Score>,
) {
    companion object {
        private const val MAX_DAY_BARS = 7
        private const val MAX_WEEK_BARS = 6
        private const val MAX_MONTH_BARS = 12

        fun of(practice: List<PracticeDay>, period: ReportPeriod, today: LocalDate): StudyReport {
            val firstDay = period.firstDay(today)
            val now = practice.filter { firstDay == null || it.day >= firstDay }
            val from = firstDay ?: now.minOfOrNull { it.day } ?: today
            val barLength = when {
                ChronoUnit.DAYS.between(from, today) < MAX_DAY_BARS -> BarLength.DAY
                ChronoUnit.WEEKS.between(BarLength.WEEK.startOf(from), today) < MAX_WEEK_BARS -> BarLength.WEEK
                ChronoUnit.MONTHS.between(BarLength.MONTH.startOf(from), today) < MAX_MONTH_BARS -> BarLength.MONTH
                else -> BarLength.YEAR
            }
            val byBar = now.groupBy { barLength.startOf(it.day) }
            return StudyReport(
                score = scoreOf(practice, period, today),
                lessons = now.sumOf { it.lessons },
                daysPractised = now.distinctBy { it.epochDay }.size,
                barLength = barLength,
                bars = generateSequence(barLength.startOf(from)) { barLength.next(it) }.takeWhile { it <= today }
                    .map { start -> TrendBar(maxOf(start, from), byBar[start]?.percent()) }.toList(),
                books = practice.groupBy { it.subjectId }
                    .mapNotNull { (subjectId, days) -> scoreOf(days, period, today)?.let { subjectId to it } }.toMap(),
            )
        }

        private fun scoreOf(practice: List<PracticeDay>, period: ReportPeriod, today: LocalDate): Score? {
            val firstDay = period.firstDay(today)
            val (now, earlier) = practice.partition { firstDay == null || it.day >= firstDay }
            val percent = now.percent() ?: return null
            val (comparedWith, before) = when {
                period == ReportPeriod.TODAY -> {
                    val lastTime = earlier.maxOfOrNull { it.day }
                    val isYesterday = lastTime == today.minusDays(1)
                    (if (isYesterday) ScoreBefore.YESTERDAY else ScoreBefore.LAST_TIME) to earlier.filter { it.day == lastTime }
                }
                else -> sameDaysBefore(earlier, period, firstDay) ?: beginning(now, period)
            }
            return before.percent()?.let { Score(percent, it, comparedWith) } ?: Score(percent)
        }

        private fun sameDaysBefore(earlier: List<PracticeDay>, period: ReportPeriod, firstDay: LocalDate?) =
            earlier.filter { firstDay != null && it.day >= firstDay.minusDays(period.days!!.toLong()) }
                .takeIf { it.isNotEmpty() }?.let { ScoreBefore.SAME_DAYS_BEFORE to it }

        /** The first month for a long history, else the first day. A single day has nothing to compare it with. */
        private fun beginning(now: List<PracticeDay>, period: ReportPeriod): Pair<ScoreBefore, List<PracticeDay>> {
            val first = now.minOf { it.day }
            val firstMonth = now.filter { YearMonth.from(it.day) == YearMonth.from(first) }
            return if (period == ReportPeriod.ALL && firstMonth.size < now.size) {
                ScoreBefore.FIRST_MONTH to firstMonth
            } else {
                ScoreBefore.FIRST_DAY to now.filter { it.day == first }.takeIf { it.size < now.size }.orEmpty()
            }
        }

        private fun List<PracticeDay>.percent(): Int? =
            sumOf { it.answers }.takeIf { it > 0 }?.let { answers -> Math.round(sumOf { it.points }.toFloat() / answers) }

        private fun BarLength.startOf(day: LocalDate): LocalDate = when (this) {
            BarLength.DAY -> day
            BarLength.WEEK -> day.with(DayOfWeek.MONDAY)
            BarLength.MONTH -> day.withDayOfMonth(1)
            BarLength.YEAR -> day.withDayOfYear(1)
        }

        private fun BarLength.next(start: LocalDate): LocalDate = when (this) {
            BarLength.DAY -> start.plusDays(1)
            BarLength.WEEK -> start.plusWeeks(1)
            BarLength.MONTH -> start.plusMonths(1)
            BarLength.YEAR -> start.plusYears(1)
        }
    }
}

/** A part of an answer, a line or a sum that was missed, and how often. */
data class MissedPart(val text: String, val times: Int)

/**
 * The parts of this answer that were left out most often in [heardTexts], one text for each try.
 * Words next to each other that were missed equally often are one part, so the child reads "safe nests" and not "safe", "nests".
 */
fun StudyQuizItem.mostMissed(heardTexts: List<String>): List<MissedPart> {
    val tries = heardTexts.map { copy(heardText = it).answerWords }
    val words = tries.firstOrNull() ?: return emptyList()
    val parts = mutableListOf<Pair<MutableList<String>, Int>>()
    var timesBefore = 0
    words.forEachIndexed { index, word ->
        val times = tries.count { !it[index].matched }
        if (times > 0) {
            if (times != timesBefore) parts += mutableListOf<String>() to times
            parts.last().first += word.displayWord
        }
        timesBefore = times
    }
    return parts.map { (part, times) -> MissedPart(part.asPhrase(), times) }
        .filter { it.text.isNotEmpty() }
        .sortedWith(compareByDescending<MissedPart> { it.times }.thenByDescending { it.text.length }) // a longer part says more
}
