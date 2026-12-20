package com.repdayrise.app

import com.repdayrise.app.data.db.EntryEntity
import com.repdayrise.app.data.db.HevyWorkoutEntity
import com.repdayrise.app.data.hevy.HevyApi
import com.repdayrise.app.data.hevy.HevyCounting
import com.repdayrise.app.data.hevy.HevyException
import com.repdayrise.app.data.hevy.HevyHttp
import com.repdayrise.app.data.hevy.HevyProblem
import com.repdayrise.app.data.hevy.HevyReply
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.data.sharing.toShared
import com.repdayrise.app.domain.HabitLogic
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HevyTest {
    private val hevy = FakeHevy()
    private val api = HevyApi(hevy)
    private val newYork = ZoneId.of("America/New_York")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun at(id: String, time: String) = HevyWorkoutEntity(id, Instant.parse(time).toEpochMilli())
    private fun day(text: String) = LocalDate.parse(text)

    private suspend fun problem(block: suspend () -> Unit): HevyProblem? = try { block(); null } catch (e: HevyException) { e.problem }

    // ---- Reading Hevy ----

    @Test
    fun readsEveryPageOfWorkouts() = runTest {
        repeat(23) { hevy.log("w$it", "2026-12-%02dT10:00:00Z".format(it + 1)) }
        assertEquals((0..22).map { "w$it" }.toSet(), api.workouts(FakeHevy.KEY).map { it.id }.toSet())
        assertEquals(3, hevy.requests.size)
        assertTrue(hevy.requests.all { "pageSize=10" in it })
    }

    @Test
    fun readsEveryPageOfEvents() = runTest {
        repeat(21) { hevy.log("w$it", "2026-12-%02dT10:00:00Z".format(it + 1)) }
        hevy.delete("w3", "2026-12-25T10:00:00Z")
        val events = api.events(FakeHevy.KEY, Instant.parse("2026-12-01T00:00:00Z"))
        assertEquals(21, events.size)
        assertEquals("deleted", events.first().type)
        assertEquals("w3", events.first().id)
    }

    @Test
    fun aListThatShrinksWhileReadingJustEnds() = runTest {
        repeat(11) { hevy.log("w$it", "2026-12-%02dT10:00:00Z".format(it + 1)) }
        hevy.onRequest = { if ("page=2" in it) hevy.delete("w0", "2026-12-20T00:00:00Z") }
        assertEquals(10, api.workouts(FakeHevy.KEY).size)
    }

    @Test
    fun anAccountWithNoWorkoutsIsNotAnError() = runTest {
        assertEquals(emptyList<Any>(), api.workouts(FakeHevy.KEY))
        // Should Hevy answer "not found" instead, the count settles it.
        val notFound = HevyHttp { path, _ -> if ("count" in path) HevyReply(200, """{"workout_count":0}""") else HevyReply(404, "") }
        assertEquals(emptyList<Any>(), HevyApi(notFound).workouts("k"))
        val broken = HevyHttp { path, _ -> if ("count" in path) HevyReply(200, """{"workout_count":7}""") else HevyReply(404, "") }
        assertEquals(HevyProblem.HEVY_DOWN, problem { HevyApi(broken).workouts("k") })
    }

    @Test
    fun readsTheUser() = runTest {
        val user = api.user(FakeHevy.KEY)
        assertEquals("Sam", user.name)
        assertEquals(true, user.isPro)
    }

    @Test
    fun everyFailureHasItsOwnMessage() = runTest {
        assertEquals(HevyProblem.INVALID_KEY, problem { api.user("wrong") })
        for ((status, expected) in mapOf(403 to HevyProblem.NO_PRO, 429 to HevyProblem.RATE_LIMITED, 500 to HevyProblem.HEVY_DOWN, 503 to HevyProblem.HEVY_DOWN, 302 to HevyProblem.HEVY_DOWN)) {
            hevy.failWith = status
            assertEquals(expected, problem { api.workouts(FakeHevy.KEY) })
        }
        hevy.offline = true
        assertEquals(HevyProblem.OFFLINE, problem { api.workouts(FakeHevy.KEY) })
        for (body in listOf("<html>", "{}", """{"page":1,"page_count":1,"workouts":[{"id":"a"}]}""")) {
            assertEquals(body, HevyProblem.UNREADABLE, problem { HevyApi { _, _ -> HevyReply(200, body) }.workouts("k") })
        }
    }

    @Test
    fun aStrangeDateIsAProblemNotACrash() = runTest {
        hevy.log("a", "yesterday")
        assertEquals(HevyProblem.UNREADABLE, problem { HevyCounting.changesFrom(api.workouts(FakeHevy.KEY)) })
    }

    @Test
    fun theNewestEventAboutAWorkoutWins() = runTest {
        val body = """{"page":1,"page_count":1,"events":[
            {"type":"deleted","id":"a","deleted_at":"2026-12-15T10:00:00Z"},
            {"type":"updated","workout":{"id":"b","start_time":"2026-12-14T09:00:00+00:00","updated_at":"2026-12-14T12:00:00Z"}},
            {"type":"updated","workout":{"id":"a","start_time":"2026-12-13T09:00:00Z","updated_at":"2026-12-13T12:00:00Z"}},
            {"type":"updated","workout":{"id":"b","start_time":"2026-12-01T09:00:00Z","updated_at":"2026-12-01T12:00:00Z"}},
            {"type":"something_new","id":"c"}]}"""
        val changes = HevyCounting.changesFrom(HevyApi { _, _ -> HevyReply(200, body) }.events("k", Instant.EPOCH))
        assertEquals(listOf(at("b", "2026-12-14T09:00:00Z")), changes.changed)
        assertEquals(setOf("a"), changes.deleted)
        assertEquals(Instant.parse("2026-12-15T10:00:00Z"), changes.latest)
    }

    // ---- Counting ----

    @Test
    fun aWorkoutCountsOnTheLocalDayItStarted() {
        // 02:30 UTC on Monday the 14th: still Sunday evening in New York, already Monday in Tokyo.
        val w = listOf(at("a", "2026-12-14T02:30:00Z"))
        assertEquals(mapOf(day("2026-12-13").toEpochDay() to 1), HevyCounting.perDay(w, newYork))
        assertEquals(mapOf(day("2026-12-14").toEpochDay() to 1), HevyCounting.perDay(w, tokyo))

        val monday = HabitLogic(DayOfWeek.MONDAY)
        assertEquals(0, HevyCounting.inWeekOf(day("2026-12-16"), w, newYork, monday))
        assertEquals(1, HevyCounting.inWeekOf(day("2026-12-16"), w, tokyo, monday))
    }

    @Test
    fun daylightSavingDoesNotShiftTheDay() {
        // Clocks go back in New York on 1 November 2026. 23:30 that evening is 04:30 UTC the next day.
        assertEquals(mapOf(day("2026-11-01").toEpochDay() to 1), HevyCounting.perDay(listOf(at("a", "2026-11-02T04:30:00Z")), newYork))
    }

    @Test
    fun theWeekStartsWhereTheSettingSays() {
        val w = listOf(at("sun", "2026-12-13T15:00:00Z"), at("mon", "2026-12-14T15:00:00Z"), at("sat", "2026-12-19T15:00:00Z"), at("nextSun", "2026-12-20T15:00:00Z"))
        val wednesday = day("2026-12-16")
        assertEquals(3, HevyCounting.inWeekOf(wednesday, w, newYork, HabitLogic(DayOfWeek.MONDAY))) // mon, sat, next sun
        assertEquals(3, HevyCounting.inWeekOf(wednesday, w, newYork, HabitLogic(DayOfWeek.SUNDAY))) // sun, mon, sat
        assertEquals(2, HevyCounting.inWeekOf(day("2026-12-13"), w.take(1) + w.last() + at("sun2", "2026-12-13T20:00:00Z"), newYork, HabitLogic(DayOfWeek.SUNDAY)))
    }

    @Test
    fun twoWorkoutsInADayAreTwoTowardsTheGoal() {
        val logic = HabitLogic(DayOfWeek.MONDAY)
        val habit = Habit(id = 1, name = "Workouts", type = HabitType.COUNT, unit = "workouts", scheduleType = ScheduleType.WEEKLY, timesPerPeriod = 3, startDate = day("2026-12-01"), healthSource = HealthSource.HEVY)
        val entries = mapOf(1L to mapOf(day("2026-12-14").toEpochDay() to 2.0, day("2026-12-16").toEpochDay() to 1.0))
        assertEquals(3, logic.completedCountInPeriod(habit, entries, day("2026-12-17")))
        assertFalse(logic.isDue(habit, entries, day("2026-12-17"))) // goal met, so it's off the list
        assertEquals(1, logic.stats(habit, entries, day("2026-12-17")).currentStreak)
        // Other weekly habits still count days.
        assertEquals(2, logic.completedCountInPeriod(habit.copy(healthSource = HealthSource.LIFTING), entries, day("2026-12-17")))
        // A partner sees the same number.
        assertEquals(3, logic.completedCountInPeriod(habit.toShared().toHabit(), entries, day("2026-12-17")))
    }

    @Test
    fun planFollowsHevyButLeavesHandLoggedDaysAlone() {
        val start = day("2026-12-07")
        val today = day("2026-12-16")
        fun d(n: Int) = day("2026-12-%02d".format(n)).toEpochDay()
        val entries = listOf(
            EntryEntity(1, d(8), 1.0, 0),                  // by hand, Hevy disagrees
            EntryEntity(1, d(9), 1.0, 0),                  // by hand, Hevy has nothing
            EntryEntity(1, d(10), 1.0, 0, fromHevy = true), // unchanged
            EntryEntity(1, d(11), 1.0, 0, fromHevy = true), // now two
            EntryEntity(1, d(12), 1.0, 0, fromHevy = true), // deleted in Hevy
        )
        val hevy = mapOf(d(6) to 1, d(8) to 2, d(10) to 1, d(11) to 2, d(13) to 1, d(17) to 1)
        val plan = HevyCounting.plan(entries, hevy, start, today)
        assertEquals(mapOf(d(11) to 2.0, d(13) to 1.0), plan.write) // not the 6th (before the habit) or the 17th (future)
        assertEquals(setOf(d(12)), plan.remove)
    }
}
