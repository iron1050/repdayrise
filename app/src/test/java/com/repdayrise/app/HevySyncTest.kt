package com.repdayrise.app

import android.app.Application
import androidx.room.Room
import com.repdayrise.app.data.DataBackup
import com.repdayrise.app.data.HabitRepository
import com.repdayrise.app.data.db.DayriseDatabase
import com.repdayrise.app.data.hevy.HevyBackground
import com.repdayrise.app.data.hevy.HevyProblem
import com.repdayrise.app.data.hevy.HevyRepository
import com.repdayrise.app.data.hevy.KeyVault
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.domain.HabitLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The whole sync against a pretend Hevy and a real (in-memory) database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HevySyncTest {
    @get:Rule val dir = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private val hevy = FakeHevy()
    private lateinit var db: DayriseDatabase
    private lateinit var habits: HabitRepository
    private lateinit var repo: HevyRepository
    private var habitId = 0L
    private var clock = Instant.parse("2026-12-16T18:00:00Z").toEpochMilli() // a Wednesday
    private var weekStart = DayOfWeek.MONDAY
    private var changes = 0
    private var scheduled = false

    /** Not encryption, just enough to show the plain key never reaches the file. */
    private val vault = object : KeyVault {
        var locked = false
        override fun seal(secret: String) = "sealed:" + secret.reversed()
        override fun open(sealed: String) = if (locked) null else sealed.removePrefix("sealed:").reversed()
        override fun destroy() {}
    }

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(app, DayriseDatabase::class.java).build()
        habits = HabitRepository(db, scope)
        repo = newRepo()
        habitId = habits.saveHabit(
            Habit(name = "Workouts", type = HabitType.COUNT, unit = "workouts", scheduleType = ScheduleType.WEEKLY, timesPerPeriod = 3, startDate = day("2026-12-07"), healthSource = HealthSource.HEVY),
        )
        hevy.log("old", "2026-11-02T12:00:00Z")
        hevy.log("mon1", "2026-12-14T12:00:00Z")
        hevy.log("mon2", "2026-12-14T22:00:00Z")
        hevy.log("tue", "2026-12-15T12:00:00Z")
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun newRepo() = HevyRepository(
        dir.root, db, vault, scope, onEntriesChanged = { changes++ },
        background = object : HevyBackground {
            override fun start() { scheduled = true }
            override fun stop() { scheduled = false }
        },
        logic = { HabitLogic(weekStart) }, http = hevy, now = { clock }, zone = { ZoneId.of("America/New_York") },
    )

    private fun day(text: String) = LocalDate.parse(text)

    private suspend fun connect() {
        assertNull(repo.connect("  ${FakeHevy.KEY}\n"))
        repo.state.first { it.lastSyncedAt > 0 }
        assertNull(repo.sync(force = true)) // also waits for the first one to finish
    }

    private suspend fun entries() = db.entryDao().getForHabit(habitId).associate { LocalDate.ofEpochDay(it.date).toString().drop(5) to it.value }

    @Test
    fun theFirstSyncCountsThisWeekAndSyncingAgainChangesNothing() = runBlocking {
        connect()
        assertTrue(scheduled)
        assertEquals("Sam", repo.state.value.account)
        assertEquals(mapOf("12-14" to 2.0, "12-15" to 1.0), entries())
        val before = db.entryDao().getAll()
        changes = 0
        repeat(3) { clock += 120_000; assertNull(repo.sync()) }
        assertEquals(before, db.entryDao().getAll())
        assertEquals(0, changes)
        assertEquals(4, db.hevyDao().getAll().size)
    }

    @Test
    fun laterSyncsAskOnlyForChanges() = runBlocking {
        connect()
        hevy.requests.clear()
        clock += 120_000
        repo.sync()
        assertEquals(listOf("/v1/workouts/events?page=1&pageSize=10&since=2026-12-14T12:00:00Z"), hevy.requests)
        // And not at all if it only just synced.
        repo.sync()
        assertEquals(1, hevy.requests.size)
    }

    @Test
    fun newEditedAndDeletedWorkoutsAreFollowed() = runBlocking {
        connect()
        hevy.log("wed", "2026-12-16T12:00:00Z")
        hevy.log("tue", "2026-12-13T12:00:00Z", updated = "2026-12-16T13:00:00Z") // moved from Tuesday to Sunday
        hevy.delete("mon2", "2026-12-16T14:00:00Z")
        repo.sync(force = true)
        assertEquals(mapOf("12-13" to 1.0, "12-14" to 1.0, "12-16" to 1.0), entries())
        hevy.delete("mon1", "2026-12-16T15:00:00Z")
        repo.sync(force = true)
        assertEquals(mapOf("12-13" to 1.0, "12-16" to 1.0), entries())
    }

    @Test
    fun handLoggedDaysAreNeverTouched() = runBlocking {
        habits.setValue(habitId, day("2026-12-15"), 4.0) // before connecting
        connect()
        assertEquals(4.0, entries()["12-15"])
        habits.increment(habits.getHabit(habitId)!!, day("2026-12-14"), 1.0) // Hevy's 2, corrected to 3 by hand
        hevy.delete("mon1", "2026-12-16T14:00:00Z")
        hevy.delete("tue", "2026-12-16T14:00:00Z")
        repo.sync(force = true)
        assertEquals(mapOf("12-14" to 3.0, "12-15" to 4.0), entries())
        // Clearing the day hands it back to Hevy.
        habits.setValue(habitId, day("2026-12-14"), 0.0)
        repo.recount()
        assertEquals(1.0, entries()["12-14"])
    }

    @Test
    fun aHabitAddedAfterConnectingIsFilledInWithoutAskingHevy() = runBlocking {
        habits.deleteHabit(habitId)
        connect()
        hevy.requests.clear()
        habitId = habits.saveHabit(Habit(name = "Gym", type = HabitType.COUNT, scheduleType = ScheduleType.WEEKLY, startDate = day("2026-10-01"), healthSource = HealthSource.HEVY))
        repo.recount()
        assertEquals(mapOf("11-02" to 1.0, "12-14" to 2.0, "12-15" to 1.0), entries())
        assertEquals(emptyList<String>(), hevy.requests)
    }

    @Test
    fun aHabitStartedMidWeekCountsItsWholeFirstWeek() = runBlocking {
        habits.deleteHabit(habitId)
        hevy.log("sun", "2026-12-13T17:00:00Z")
        connect()
        // What the new-habit form makes: it starts today, a Wednesday.
        habitId = habits.saveHabit(Habit(name = "Gym", type = HabitType.COUNT, scheduleType = ScheduleType.WEEKLY, startDate = day("2026-12-16"), healthSource = HealthSource.HEVY))
        repo.recount()
        assertEquals(mapOf("12-14" to 2.0, "12-15" to 1.0), entries())
        weekStart = DayOfWeek.SUNDAY
        repo.recount()
        assertEquals(mapOf("12-13" to 1.0, "12-14" to 2.0, "12-15" to 1.0), entries())
    }

    @Test
    fun badKeysAreRefusedAndNotKept() = runBlocking {
        assertEquals(HevyProblem.INVALID_KEY, repo.connect("wrong"))
        assertEquals(HevyProblem.INVALID_KEY, repo.connect("two\nlines"))
        assertEquals(HevyProblem.INVALID_KEY, repo.connect(" "))
        hevy.pro = false
        assertEquals(HevyProblem.NO_PRO, repo.connect(FakeHevy.KEY))
        hevy.offline = true
        assertEquals(HevyProblem.OFFLINE, repo.connect(FakeHevy.KEY))
        assertFalse(repo.state.value.connected)
        assertFalse(scheduled)
    }

    @Test
    fun aFailedSyncKeepsTheCountsAndRecovers() = runBlocking {
        connect()
        hevy.offline = true
        assertEquals(HevyProblem.OFFLINE, repo.sync(force = true))
        assertEquals(HevyProblem.OFFLINE, repo.state.value.problem)
        assertEquals(mapOf("12-14" to 2.0, "12-15" to 1.0), entries())
        hevy.offline = false
        assertNull(repo.sync())
        assertNull(repo.state.value.problem)
    }

    @Test
    fun rateLimitingIsWaitedOut() = runBlocking {
        connect()
        hevy.failWith = 429
        assertEquals(HevyProblem.RATE_LIMITED, repo.sync(force = true))
        hevy.failWith = null
        hevy.requests.clear()
        assertEquals(HevyProblem.RATE_LIMITED, repo.sync(force = true))
        assertEquals(emptyList<String>(), hevy.requests)
        clock += 5 * 60_000
        assertNull(repo.sync())
    }

    @Test
    fun anInterruptedFirstReadStartsOver() = runBlocking {
        repeat(15) { hevy.log("x$it", "2026-12-09T%02d:00:00Z".format(it + 6)) }
        hevy.failWith = 500
        hevy.failOn = "page=2"
        assertNull(repo.connect(FakeHevy.KEY))
        assertEquals(HevyProblem.HEVY_DOWN, repo.sync(force = true))
        assertEquals(emptyMap<String, Double>(), entries()) // nothing half-counted
        hevy.failWith = null
        assertNull(repo.sync())
        assertEquals(15.0, entries()["12-09"])
    }

    @Test
    fun theKeyIsOnlyStoredSealedAndGoesAwayOnDisconnect() = runBlocking {
        connect()
        val file = dir.root.resolve("hevy.json")
        assertFalse(FakeHevy.KEY in file.readText())
        assertFalse(FakeHevy.KEY in repo.state.value.toString())
        assertTrue(newRepo().state.value.connected) // survives a restart
        val export = DataBackup(app, db, habits).export()
        assertFalse("sealed:" in export || FakeHevy.KEY in export)

        repo.disconnect()
        assertFalse(scheduled)
        assertFalse("sealed:" in file.readText())
        assertEquals(0, db.hevyDao().getAll().size)
        assertEquals(mapOf("12-14" to 2.0, "12-15" to 1.0), entries()) // history stays
        assertFalse(newRepo().state.value.connected)
    }

    @Test
    fun disconnectingDuringASyncWins() = runBlocking {
        connect()
        hevy.log("wed", "2026-12-16T12:00:00Z")
        hevy.onRequest = { repo.disconnect() }
        repo.sync(force = true)
        assertFalse(repo.state.value.connected)
        assertEquals(0, db.hevyDao().getAll().size)
        assertNull(entries()["12-16"])
    }

    @Test
    fun aKeyThePhoneCannotUnlockAsksForItAgain() = runBlocking {
        connect()
        vault.locked = true
        hevy.requests.clear()
        assertEquals(HevyProblem.KEY_LOST, repo.sync(force = true))
        assertEquals(emptyList<String>(), hevy.requests)
    }

    @Test
    fun aRestoredExportStillKnowsWhatCameFromHevy() = runBlocking {
        connect()
        habits.setValue(habitId, day("2026-12-16"), 1.0)
        val backup = DataBackup(app, db, habits)
        backup.import(backup.export())
        habitId = db.habitDao().getAll().single().id
        hevy.delete("tue", "2026-12-16T14:00:00Z")
        repo.sync(force = true)
        assertEquals(mapOf("12-14" to 2.0, "12-16" to 1.0), entries())
        assertNotNull(repo.state.value.cursor)
    }
}
