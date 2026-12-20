package com.repdayrise.app.data.hevy

import androidx.room.withTransaction
import com.repdayrise.app.data.db.DayriseDatabase
import com.repdayrise.app.data.db.EntryEntity
import com.repdayrise.app.data.db.HevyWorkoutEntity
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.sharing.SharingJson
import com.repdayrise.app.data.toModel
import com.repdayrise.app.domain.HabitLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class HevyState(
    /** The API key as [KeyVault] encrypted it. Blank means not connected. */
    val sealedKey: String = "",
    val account: String = "",
    /** The latest change Hevy has told us about, in epoch milliseconds. Null until the first full read is done. */
    val cursor: Long? = null,
    val lastSyncedAt: Long = 0,
    val problem: HevyProblem? = null,
    /** Hevy said to slow down: don't ask again before this. */
    val waitUntil: Long = 0,
) {
    val connected: Boolean get() = sealedKey.isNotBlank()
}

/** Turns background syncing on when Hevy is connected and off when it isn't. */
interface HevyBackground {
    fun start()
    fun stop()
}

/**
 * Counts the workouts in the person's Hevy account towards any habit whose source is [HealthSource.HEVY].
 *
 * The first sync reads every workout; later ones ask only for edits and deletes. Workouts are remembered by id in
 * hevy_workouts and the habit's entries are worked out from that table, so running a sync twice changes nothing.
 *
 * State lives in a private file outside Android's backup, because it holds the (encrypted) API key.
 */
class HevyRepository(
    dir: File,
    private val db: DayriseDatabase,
    private val vault: KeyVault,
    private val scope: CoroutineScope,
    private val onEntriesChanged: () -> Unit,
    private val background: HevyBackground,
    /** Knows which day weeks start on. */
    private val logic: suspend () -> HabitLogic,
    http: HevyHttp = HevyWeb,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val api = HevyApi(http)
    private val file = File(dir, "hevy.json")
    /** One sync at a time. Held across the network, so nothing the person waits for may need it. */
    private val syncLock = Mutex()
    /** Guards the state file and the Hevy rows. Never held across the network. */
    private val dataLock = Mutex()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<HevyState> = _state
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    val workouts: Flow<List<HevyWorkoutEntity>> = db.hevyDao().observeAll()

    private fun load(): HevyState =
        runCatching { SharingJson.decodeFromString<HevyState>(file.readText()) }.getOrDefault(HevyState())

    private suspend fun save(state: HevyState) {
        _state.value = state
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(SharingJson.encodeToString(state))
            if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
        }
    }

    /** Checks [rawKey] with Hevy and, if it works, keeps it and starts the first sync. Returns what went wrong, or null. */
    suspend fun connect(rawKey: String): HevyProblem? {
        val key = rawKey.trim()
        // Anything else can't be a key, and would make the HTTP client throw an error that quotes it.
        if (key.isEmpty() || key.length > 500 || key.any { it !in '!'..'~' }) return HevyProblem.INVALID_KEY
        val user = try {
            api.user(key)
        } catch (e: HevyException) {
            return e.problem
        }
        if (user.isPro == false) return HevyProblem.NO_PRO
        val sealed = runCatching { vault.seal(key) }.getOrNull() ?: return HevyProblem.KEY_LOST
        dataLock.withLock {
            save(HevyState(sealedKey = sealed, account = user.name?.ifBlank { null } ?: user.username.orEmpty()))
        }
        background.start()
        scope.launch { sync(force = true) }
        return null
    }

    /** Forgets the key and the workout list. Days already counted stay in the person's history. */
    suspend fun disconnect() {
        background.stop()
        dataLock.withLock {
            save(HevyState())
            vault.destroy()
            db.hevyDao().deleteAll()
        }
    }

    fun onForeground() {
        if (_state.value.connected) scope.launch { sync() }
    }

    /** Brings the workout list up to date. Skipped if it just ran, unless [force]. Returns what went wrong, or null. */
    suspend fun sync(force: Boolean = false): HevyProblem? = syncLock.withLock {
        val before = _state.value
        if (!before.connected) return null
        if (now() < before.waitUntil) return before.problem
        if (!force && before.problem == null && now() - before.lastSyncedAt in 0 until MIN_INTERVAL_MS) return null
        _syncing.value = true
        try {
            val key = vault.open(before.sealedKey) ?: throw HevyException(HevyProblem.KEY_LOST)
            val changes = if (before.cursor == null) HevyCounting.changesFrom(api.workouts(key))
            else HevyCounting.changesFrom(api.events(key, Instant.ofEpochMilli(before.cursor).minus(OVERLAP)))
            store(before, changes)
            null
        } catch (e: HevyException) {
            val wait = if (e.problem == HevyProblem.RATE_LIMITED) now() + RATE_WINDOW_MS else 0
            dataLock.withLock {
                if (_state.value.sealedKey == before.sealedKey) save(_state.value.copy(problem = e.problem, waitUntil = wait))
            }
            e.problem
        } finally {
            _syncing.value = false
        }
    }

    private suspend fun store(before: HevyState, changes: HevyChanges) {
        val entriesChanged = dataLock.withLock {
            if (_state.value.sealedKey != before.sealedKey) return // disconnected, or a new key, while we were reading
            val changed = db.withTransaction {
                val dao = db.hevyDao()
                if (before.cursor == null) dao.deleteAll()
                if (changes.changed.isNotEmpty()) dao.upsertAll(changes.changed)
                changes.deleted.forEach { dao.delete(it) }
                writeEntries()
            }
            // Saved after the rows: if the app dies in between, the same changes are simply read and applied again.
            val cursor = maxOf(before.cursor ?: 0, changes.latest?.toEpochMilli() ?: 0).takeIf { it > 0 }
            save(_state.value.copy(cursor = cursor, lastSyncedAt = now(), problem = null, waitUntil = 0))
            changed
        }
        if (entriesChanged) onEntriesChanged()
    }

    /** Re-applies the workouts already on this phone, for when a habit was just linked to Hevy or its start date moved. */
    suspend fun recount() {
        val changed = dataLock.withLock {
            // Before the first sync finishes the list is empty or stale, and would wipe days it simply doesn't know about.
            if (!_state.value.connected || _state.value.cursor == null) return
            db.withTransaction { writeEntries() }
        }
        if (changed) onEntriesChanged()
    }

    /** Makes every Hevy habit's entries match hevy_workouts. Writes only what differs. Returns whether anything did. */
    private suspend fun writeEntries(): Boolean {
        val habits = db.habitDao().getAll().filter { it.healthSource == HealthSource.HEVY && !it.archived }
        if (habits.isEmpty()) return false
        val at = now()
        val today = Instant.ofEpochMilli(at).atZone(zone()).toLocalDate()
        val perDay = HevyCounting.perDay(db.hevyDao().getAll(), zone())
        val logic = logic()
        var changed = false
        for (habit in habits) {
            // A habit added on Saturday still has the whole week's goal, so Wednesday's workout has to count too.
            val (from, _) = logic.periodRange(habit.toModel(emptyList()), LocalDate.ofEpochDay(habit.startDate))
            val plan = HevyCounting.plan(db.entryDao().getForHabit(habit.id), perDay, from, today)
            plan.write.forEach { (day, count) -> db.entryDao().upsert(EntryEntity(habit.id, day, count, at, fromHevy = true)) }
            plan.remove.forEach { db.entryDao().delete(habit.id, it) }
            if (!plan.isEmpty) changed = true
        }
        return changed
    }

    companion object {
        /** Switching apps back and forth shouldn't ask Hevy every time. */
        private const val MIN_INTERVAL_MS = 60_000L
        /** Hevy's limit is a fixed 5-minute window, and it doesn't say when the window ends. */
        private const val RATE_WINDOW_MS = 5 * 60_000L
        /** Asking again for the last day costs nothing (changes apply once by id) and catches a workout that reached Hevy late. */
        private val OVERLAP: Duration = Duration.ofDays(1)
    }
}
