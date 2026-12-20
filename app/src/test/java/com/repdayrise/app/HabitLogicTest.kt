package com.repdayrise.app

import com.repdayrise.app.data.model.DaysMask
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.domain.HabitLogic
import com.repdayrise.app.domain.MoonPhase
import com.repdayrise.app.ui.components.contributionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class HabitLogicTest {
    private val logic = HabitLogic(DayOfWeek.MONDAY)
    private val today = LocalDate.of(2026, 9, 15) // Tuesday

    private fun entries(habitId: Long, vararg dates: LocalDate, value: Double = 1.0) =
        mapOf(habitId to dates.associate { it.toEpochDay() to value })

    @Test
    fun dailyStreakCountsConsecutiveDaysAndToleratesTodayUnfinished() {
        val habit = Habit(id = 1, name = "Read", startDate = today.minusDays(10))
        val e = entries(1, today.minusDays(1), today.minusDays(2), today.minusDays(3))
        val stats = logic.stats(habit, e, today)
        assertEquals(3, stats.currentStreak)
        assertEquals(3, stats.bestStreak)
        assertEquals(3, stats.totalDays)
    }

    @Test
    fun dailyStreakBreaksOnMissedScheduledDay() {
        val habit = Habit(id = 1, name = "Read", startDate = today.minusDays(10))
        val e = entries(1, today, today.minusDays(2), today.minusDays(3))
        assertEquals(1, logic.stats(habit, e, today).currentStreak)
        assertEquals(2, logic.stats(habit, e, today).bestStreak)
    }

    @Test
    fun weekdayOnlyHabitSkipsWeekends() {
        val habit = Habit(id = 1, name = "Gym", daysMask = DaysMask.WEEKDAYS, startDate = today.minusDays(20))
        // Mon 14, Fri 11, Thu 10 done; weekend 12-13 unscheduled
        val e = entries(1, today.minusDays(1), today.minusDays(4), today.minusDays(5))
        assertEquals(3, logic.stats(habit, e, today).currentStreak)
    }

    @Test
    fun measurableProgressIsFractional() {
        val habit = Habit(id = 1, name = "Water", type = HabitType.COUNT, goal = 8.0, unit = "glasses", startDate = today.minusDays(10))
        val e = entries(1, today, value = 4.0)
        assertEquals(0.5f, logic.dayProgress(listOf(habit), e, today), 0.001f)
        assertTrue(!logic.isCompleted(habit, e, today))
    }

    @Test
    fun weeklyHabitIsDueUntilGoalMet() {
        val habit = Habit(id = 1, name = "Swim", scheduleType = ScheduleType.WEEKLY, timesPerPeriod = 2, startDate = today.minusDays(30))
        val e = entries(1, today.minusDays(1)) // Monday done
        assertTrue(logic.isDue(habit, e, today))
        val e2 = entries(1, today.minusDays(1), today.minusDays(0))
        assertTrue(logic.isDue(habit, e2, today)) // done today, still shown
        val e3 = entries(1, today.minusDays(1), today.minusDays(7)) // wait, different week
        assertTrue(logic.isDue(habit, e3, today))
    }

    @Test
    fun weeklyAndMonthlyHabitsDoNotCountTowardsTheDay() {
        val read = Habit(id = 1, name = "Read", startDate = today.minusDays(30))
        val gym = Habit(id = 2, name = "Gym", scheduleType = ScheduleType.WEEKLY, timesPerPeriod = 3, startDate = today.minusDays(30))
        val clean = Habit(id = 3, name = "Clean", scheduleType = ScheduleType.MONTHLY, timesPerPeriod = 2, startDate = today.minusDays(30))
        val all = listOf(read, gym, clean)
        val readDone = entries(1, today)
        assertTrue(logic.isDue(gym, readDone, today)) // still on the list
        assertEquals(1f, logic.dayProgress(all, readDone, today), 0.001f)
        assertEquals(1 to 1, logic.dayCounts(all, readDone, today))
        // Nor does doing one make up for a missed daily habit.
        assertEquals(0 to 1, logic.dayCounts(all, entries(2, today), today))
        // With no daily habits, a day counts once something is done.
        assertEquals(1 to 1, logic.dayCounts(listOf(gym, clean), entries(2, today), today))
        assertEquals(0 to 0, logic.dayCounts(listOf(gym, clean), emptyMap(), today))
    }

    @Test
    fun liftingStyleWeeklyHabitCountsDaysWithASession() {
        val habit = Habit(id = 1, name = "Lifting", type = HabitType.COUNT, goal = 1.0, unit = "sessions", scheduleType = ScheduleType.WEEKLY, timesPerPeriod = 3, startDate = today.minusDays(30))
        val monday = logic.weekDays(today).first()
        val e = entries(1, monday, monday.plusDays(2), value = 2.0) // two sessions on one day still count as one day
        assertTrue(logic.isCompleted(habit, e, monday))
        assertTrue(logic.isDue(habit, e, today))
        val week = entries(1, monday, monday.plusDays(2), monday.plusDays(4))
        assertEquals(3, logic.completedInRange(habit, week, monday, monday.plusDays(6)))
    }

    @Test
    fun moonPhaseIsInRange() {
        val p = MoonPhase.phase(today)
        assertTrue(p >= 0.0 && p < 1.0)
        // 2026-09-26 is a near-full moon; phase should be around 0.5
        val full = MoonPhase.phase(LocalDate.of(2026, 9, 26))
        assertTrue(full > 0.4 && full < 0.6)
    }

    @Test
    fun graphStartIsAWeekStartFiftyTwoWeeksBack() {
        val start = logic.graphStart(today)
        assertEquals(DayOfWeek.MONDAY, start.dayOfWeek)
        assertEquals(LocalDate.of(2026, 9, 14).minusWeeks(52), start)
    }

    @Test
    fun habitHeatmapReportsFractionsInsideTheRangeOnly() {
        val habit = Habit(id = 1, name = "Water", type = HabitType.COUNT, goal = 8.0, startDate = today.minusDays(400))
        val e = mapOf(1L to mapOf(
            today.toEpochDay() to 4.0,
            today.minusDays(1).toEpochDay() to 12.0,
            today.minusDays(500).toEpochDay() to 8.0,
        ))
        val map = logic.habitHeatmap(habit, e, logic.graphStart(today), today)
        assertEquals(2, map.size)
        assertEquals(0.5f, map[today.toEpochDay()]!!, 0.001f)
        assertEquals(1f, map[today.minusDays(1).toEpochDay()]!!, 0.001f)
    }

    @Test
    fun overallHeatmapAveragesAcrossDueHabits() {
        val a = Habit(id = 1, name = "Read", startDate = today.minusDays(10))
        val b = Habit(id = 2, name = "Walk", startDate = today.minusDays(10))
        val retired = Habit(id = 3, name = "Old", startDate = today.minusDays(10), archived = true)
        val e = mapOf(
            1L to mapOf(today.toEpochDay() to 1.0, today.minusDays(1).toEpochDay() to 1.0),
            2L to mapOf(today.toEpochDay() to 1.0),
            3L to mapOf(today.minusDays(2).toEpochDay() to 1.0),
        )
        val map = logic.overallHeatmap(listOf(a, b, retired), e, logic.graphStart(today), today)
        assertEquals(1f, map[today.toEpochDay()]!!, 0.001f)
        assertEquals(0.5f, map[today.minusDays(1).toEpochDay()]!!, 0.001f)
        assertEquals(null, map[today.minusDays(2).toEpochDay()])
    }

    @Test
    fun contributionLevelsBucketLikeAGithubGraph() {
        assertEquals(0, contributionLevel(0f))
        assertEquals(1, contributionLevel(0.1f))
        assertEquals(2, contributionLevel(0.5f))
        assertEquals(3, contributionLevel(0.9f))
        assertEquals(4, contributionLevel(1f))
    }

    @Test
    fun monthProgressAveragesElapsedDaysAndIsNullForFutureOrEmptyMonths() {
        val habit = Habit(id = 1, name = "Read", startDate = LocalDate.of(2026, 8, 1))
        // Two elapsed days in September (1st and 2nd are due): one done, one missed -> 50%.
        val e = entries(1, LocalDate.of(2026, 9, 1))
        val sep = java.time.YearMonth.of(2026, 9)
        val p = logic.monthProgress(listOf(habit), e, sep, today = LocalDate.of(2026, 9, 2))
        assertEquals(0.5f, p!!, 0.001f)
        // A month that has not started yet has no progress to report.
        assertEquals(null, logic.monthProgress(listOf(habit), e, java.time.YearMonth.of(2026, 10), today = LocalDate.of(2026, 9, 2)))
        // No habits due before the start date -> nothing to average.
        assertEquals(null, logic.monthProgress(listOf(habit), e, java.time.YearMonth.of(2026, 7), today = LocalDate.of(2026, 9, 2)))
    }

    @Test
    fun unscheduledTodayDoesNotForgiveMissedPreviousScheduledDay() {
        // Mon/Wed/Fri habit viewed on Tuesday: Monday (yesterday) was missed, previous Friday was done.
        val mwf = DaysMask.with(DaysMask.with(DaysMask.with(0, DayOfWeek.MONDAY), DayOfWeek.WEDNESDAY), DayOfWeek.FRIDAY)
        val habit = Habit(id = 1, name = "Run", daysMask = mwf, startDate = today.minusDays(20))
        // today = Tue 2026-09-15; Mon 14 missed; Fri 11 & Wed 9 done.
        val e = entries(1, today.minusDays(4), today.minusDays(6))
        val stats = logic.stats(habit, e, today)
        assertEquals(0, stats.currentStreak)
        assertEquals(2, stats.bestStreak)
    }

    @Test
    fun ancientStartDateCompletesPromptly() {
        val habit = Habit(id = 1, name = "Old", startDate = LocalDate.of(1970, 1, 1))
        val e = entries(1, today, today.minusDays(1))
        val stats = logic.stats(habit, e, today)
        assertEquals(2, stats.currentStreak)
        assertEquals(2, stats.bestStreak)
    }
}
