package com.repdayrise.app.ui.habit

import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.data.model.amountLabel
import com.repdayrise.app.data.model.countLabel
import com.repdayrise.app.data.model.formatDuration
import com.repdayrise.app.data.model.formatValue
import com.repdayrise.app.domain.EntryMap
import com.repdayrise.app.domain.HabitLogic
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One bar per day of the month, for the strip under the progress ring. */
sealed interface DayBar {
    /** A day that counts: how far it got towards the goal, 0..1. */
    data class Counted(val fraction: Float, val done: Boolean) : DayBar
    /** Not scheduled, before the habit started, or today still in progress. */
    data object Off : DayBar
    data object Upcoming : DayBar
}

/** A bold value with a muted label after it, e.g. "3 of 19" + "nights at goal". */
data class FootStat(val value: String, val label: String)

/**
 * The card under the stat row. For a measured daily habit it leads with how close you get on average, so 7h 50m of
 * an 8h goal reads as nearly there rather than as a miss. A check-off habit leads with days done.
 */
data class ProgressSummary(
    val ring: Float = 0f,
    val ringLabel: String = "",
    val ringCaption: String = "",
    val headline: String = "",
    val detail: String = "",
    val trend: String? = null,
    val trendPositive: Boolean = true,
    val bars: List<DayBar> = emptyList(),
    val foot: List<FootStat> = emptyList(),
    val empty: Boolean = true,
)

object ProgressSummaries {

    fun build(habit: Habit, entries: EntryMap, logic: HabitLogic, month: YearMonth, today: LocalDate): ProgressSummary {
        val start = maxOf(month.atDay(1), habit.startDate)
        val end = minOf(month.atEndOfMonth(), today)
        val measured = habit.isMeasurable && !habit.countsSessions && habit.scheduleType == ScheduleType.DAILY
        val bars = (1..month.lengthOfMonth()).map { d ->
            val date = month.atDay(d)
            val v = logic.value(entries, habit.id, date)
            when {
                date.isAfter(today) -> DayBar.Upcoming
                !logic.isScheduledDay(habit, date) -> DayBar.Off
                date == today && !logic.isCompleted(habit, v) && (!measured || v <= 0.0) -> DayBar.Off
                else -> DayBar.Counted(if (measured) logic.fraction(habit, v) else if (logic.isCompleted(habit, v)) 1f else 0f, logic.isCompleted(habit, v))
            }
        }
        if (end.isBefore(start)) return ProgressSummary(bars = bars)
        // Today only counts once something is logged, so a morning check doesn't drag the numbers down.
        val days = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }
            .filter { logic.isScheduledDay(habit, it) }
            .filter { it != today || logic.value(entries, habit.id, it) > 0.0 }
            .toList()
        if (days.isEmpty()) return ProgressSummary(bars = bars)
        val current = month == YearMonth.from(today)
        return if (measured) measuredSummary(habit, entries, logic, days, bars, current, month, today)
        else checkSummary(habit, entries, logic, days, bars, current, month, today)
    }

    private fun measuredSummary(
        habit: Habit, entries: EntryMap, logic: HabitLogic, days: List<LocalDate>, bars: List<DayBar>,
        current: Boolean, month: YearMonth, today: LocalDate,
    ): ProgressSummary {
        val goal = habit.effectiveGoal
        val values = days.map { logic.value(entries, habit.id, it) }
        val avg = values.average()
        val ratio = avg / goal
        val per = if (habit.isSleep) "night" else "day"
        val diff = goal - avg
        val detail = when {
            abs(diff) < goal * 0.01 -> "Right on your goal"
            diff > 0 -> "${fmt(habit, diff)} short a $per"
            else -> "${fmt(habit, -diff)} over a $per"
        }
        val hits = values.count { logic.isCompleted(habit, it) }
        val threshold = goal * 0.125
        val near = values.count { it > 0.0 && !logic.isCompleted(habit, it) && goal - it <= threshold + 1e-9 }

        // Trend: the last 7 days against the 7 before, or this month against the one before for a past month.
        val (now, before, against) = if (current) {
            val recent = (0L..6L).map { today.minusDays(it) }.filter { it != today || logic.value(entries, habit.id, it) > 0.0 }
            val prior = (7L..13L).map { today.minusDays(it) }
            Triple(averageOf(habit, entries, logic, recent), averageOf(habit, entries, logic, prior), "last week")
        } else {
            val pm = month.minusMonths(1)
            val prior = generateSequence(pm.atDay(1)) { it.plusDays(1) }.takeWhile { !it.isAfter(pm.atEndOfMonth()) }.toList()
            Triple(avg, averageOf(habit, entries, logic, prior), pm.month.getDisplayName(TextStyle.FULL, Locale.getDefault()))
        }
        val trend = if (now != null && before != null) {
            val delta = now - before
            if (abs(delta) < goal * 0.005) "Same as $against" else "${if (delta >= 0) "+" else "−"}${fmt(habit, abs(delta))} vs $against"
        } else null

        return ProgressSummary(
            ring = ratio.toFloat().coerceIn(0f, 1f),
            ringLabel = "${(ratio * 100).roundToInt()}%",
            ringCaption = "of goal",
            headline = "Averaging ${fmt(habit, avg)}",
            detail = detail,
            trend = trend,
            trendPositive = (now ?: 0.0) >= (before ?: 0.0),
            bars = bars,
            foot = listOf(
                FootStat("$hits of ${days.size}", "${per}s at goal"),
                // Near misses are the encouraging fact when there are some; otherwise show the best day.
                if (near > 0) FootStat("$near", "within ${fmt(habit, threshold)}")
                else FootStat(fmt(habit, values.max()), "best $per"),
            ),
            empty = false,
        )
    }

    private fun checkSummary(
        habit: Habit, entries: EntryMap, logic: HabitLogic, days: List<LocalDate>, bars: List<DayBar>,
        current: Boolean, month: YearMonth, today: LocalDate,
    ): ProgressSummary {
        val doneDates = days.filter { logic.isCompleted(habit, entries, it) }
        val done = doneDates.size
        val monthName = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        // Days done, or workouts for a habit that counts each one.
        fun countOn(date: LocalDate): Int = when {
            !logic.isCompleted(habit, entries, date) -> 0
            habit.countsEveryWorkout -> logic.value(entries, habit.id, date).toInt()
            else -> 1
        }
        val recent = (0L..6L).sumOf { countOn(today.minusDays(it)) }
        val prior = (7L..13L).sumOf { countOn(today.minusDays(it)) }
        val trend = if (!current) null else when {
            recent == prior -> "Same as last week"
            else -> "${if (recent > prior) "+" else "−"}${abs(recent - prior)} vs last week"
        }
        return if (habit.scheduleType == ScheduleType.DAILY) {
            val expected = days.size
            var run = 0; var best = 0
            days.forEach { if (logic.isCompleted(habit, entries, it)) { run++; best = maxOf(best, run) } else run = 0 }
            val ratio = done.toFloat() / expected
            ProgressSummary(
                ring = ratio,
                ringLabel = "${(ratio * 100).roundToInt()}%",
                ringCaption = "of days",
                headline = "$done of $expected days",
                detail = if (current) "Done so far this month" else "Done in $monthName",
                trend = trend,
                trendPositive = recent >= prior,
                bars = bars,
                foot = listOf(FootStat("$best", if (best == 1) "day best run" else "days best run"), FootStat("${expected - done}", "missed")),
                empty = false,
            )
        } else {
            val ratio = logic.monthCompletion(habit, entries, month, today)
            val periodWord = if (habit.scheduleType == ScheduleType.WEEKLY) "week" else "month"
            val anchor = if (current) today else month.atEndOfMonth()
            val inPeriod = logic.completedCountInPeriod(habit, entries, anchor)
            ProgressSummary(
                ring = ratio,
                ringLabel = "${(ratio * 100).roundToInt()}%",
                ringCaption = "on target",
                headline = "${if (habit.countsEveryWorkout) inPeriod else minOf(inPeriod, habit.timesPerPeriod)} of ${habit.timesPerPeriod} this $periodWord",
                detail = if (inPeriod >= habit.timesPerPeriod) "Target met" else "${habit.timesPerPeriod - inPeriod} to go",
                trend = trend,
                trendPositive = recent >= prior,
                bars = bars,
                foot = listOf(
                    if (habit.countsEveryWorkout) doneDates.sumOf(::countOn).let { n ->
                        FootStat("$n", countLabel(n, habit.unit).substringAfter(' ') + if (current) " this month" else " in $monthName")
                    } else FootStat("$done", if (current) "days done this month" else "days done in $monthName"),
                ),
                empty = false,
            )
        }
    }

    private fun averageOf(habit: Habit, entries: EntryMap, logic: HabitLogic, dates: List<LocalDate>): Double? {
        val counted = dates.filter { logic.isScheduledDay(habit, it) }
        if (counted.isEmpty()) return null
        return counted.sumOf { logic.value(entries, habit.id, it) } / counted.size
    }

    /** A value in the habit's own terms: "7h 36m" for sleep and timers, "1,800 ml" for counts. */
    fun fmt(habit: Habit, v: Double): String = when {
        habit.type == HabitType.TIMER -> formatDuration(v.roundToInt().toDouble())
        habit.unit.equals("hours", ignoreCase = true) || habit.unit.equals("h", ignoreCase = true) ->
            formatDuration((v * 60).roundToInt().toDouble()).ifBlank { "0m" }
        habit.type == HabitType.CHECK -> formatValue(v)
        else -> amountLabel(if (v >= 10) v.roundToInt().toDouble() else (v * 10).roundToInt() / 10.0, habit.unit)
    }
}
