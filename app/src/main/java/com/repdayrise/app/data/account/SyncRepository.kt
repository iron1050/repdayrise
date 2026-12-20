package com.repdayrise.app.data.account

import android.content.Context
import androidx.room.withTransaction
import com.repdayrise.app.data.HabitRepository
import com.repdayrise.app.data.db.DayriseDatabase
import com.repdayrise.app.data.db.EntryEntity
import com.repdayrise.app.data.db.GroupEntity
import com.repdayrise.app.data.db.HabitEntity
import com.repdayrise.app.data.db.ReminderEntity
import com.repdayrise.app.data.db.SyncChangeEntity
import com.repdayrise.app.data.db.SyncFlagEntity
import com.repdayrise.app.data.db.SyncTriggers
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.ScheduleType
import com.repdayrise.app.data.sharing.ApiException
import com.repdayrise.app.data.sharing.SharingJson
import com.repdayrise.app.notifications.TimerNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException

@Serializable
data class AccountState(
    val serverUrl: String = "",
    /** The session token. Blank means signed out. */
    val token: String = "",
    val email: String = "",
    val name: String = "",
    /** The server's sequence number this phone has pulled up to. */
    val cursor: Long = 0,
    val lastSyncedAt: Long = 0,
    val lastError: String? = null,
) {
    val signedIn: Boolean get() = token.isNotBlank()
}

/** What happens after Google says yes. */
sealed interface SignInResult {
    data object Done : SignInResult
    /** Both the account and this phone have habits: the person picks what to keep, then calls [SyncRepository.finishSignIn]. */
    data class NeedsChoice(val accountHabits: Int, val phoneHabits: Int) : SignInResult
}

/**
 * Keeps this phone and the person's account in step, record by record.
 *
 * Local changes are noted by SQLite triggers in sync_changes (see SyncTriggers). A sync uploads those, then downloads
 * whatever other devices changed since [AccountState.cursor] and applies it. When both sides changed a record, the
 * newer change wins: the server decides between uploads, and here a pending local change newer than a download is kept.
 *
 * State lives in a private file, like the cloud backup's, because the session token is a credential.
 */
class SyncRepository(
    private val context: Context,
    private val db: DayriseDatabase,
    private val repository: HabitRepository,
    private val serverUrl: () -> String,
    private val scope: CoroutineScope,
) {
    private val api = AccountApi()
    private val file = File(context.filesDir, "account.json")
    private val writeLock = Mutex()
    private val syncLock = Mutex()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val syncDao = db.syncDao()
    private var retryJob: Job? = null
    private var foregroundJob: Job? = null
    private var pendingSignIn: PendingSignIn? = null

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AccountState> = _state

    init {
        scope.launch { setTracking(_state.value.signedIn) }
        @OptIn(FlowPreview::class)
        scope.launch { requests.receiveAsFlow().debounce(DEBOUNCE_MS).collect { sync() } }
    }

    private fun load(): AccountState =
        runCatching { SharingJson.decodeFromString<AccountState>(file.readText()) }.getOrDefault(AccountState())

    private suspend fun edit(transform: (AccountState) -> AccountState) {
        _state.update(transform)
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(SharingJson.encodeToString(_state.value))
                if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
            }
        }
    }

    /** Ask for a sync soon. Safe to call on every data change. */
    fun requestSync() {
        if (_state.value.signedIn) requests.trySend(Unit)
    }

    /** While the app is on screen, pick up changes made on the web or another phone every minute. */
    fun onForeground() {
        foregroundJob?.cancel()
        foregroundJob = scope.launch {
            while (isActive) {
                if (_state.value.signedIn) sync()
                delay(FOREGROUND_INTERVAL_MS)
            }
        }
    }

    fun onBackground() {
        foregroundJob?.cancel()
        foregroundJob = null
        requestSync() // flush anything still waiting
    }

    /** Syncs now. Returns the sync's error, if any. */
    suspend fun syncNow(): Result<Unit> {
        sync()
        return _state.value.lastError?.let { Result.failure(Exception(it)) } ?: Result.success(Unit)
    }

    private suspend fun sync() = syncLock.withLock {
        val s = _state.value
        if (!s.signedIn) return@withLock
        try {
            push(s)
            pull(s)
            edit { it.copy(lastSyncedAt = System.currentTimeMillis(), lastError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            when (e.status) {
                401 -> {
                    stopSyncing()
                    edit { AccountState(lastError = "You were signed out. Sign in again to keep syncing.") }
                }
                429 -> {
                    edit { it.copy(lastError = e.message) }
                    retryLater((e.retryAfterSeconds ?: 60) * 1000)
                }
                else -> edit { it.copy(lastError = e.message) }
            }
        } catch (e: Exception) {
            edit { it.copy(lastError = describe(e)) }
        }
    }

    private fun retryLater(delayMs: Long) {
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMs + 1_000)
            requestSync()
        }
    }

    // ---- Upload ----

    private suspend fun push(s: AccountState) {
        repeat(MAX_PUSH_ROUNDS) {
            val batch = syncDao.pending(PUSH_BATCH)
            if (batch.isEmpty()) return
            api.push(s.serverUrl, s.token, batch.map { recordFor(it) })
            db.withTransaction { batch.forEach { syncDao.clear(it.kind, it.uid, it.changedAt) } }
            if (batch.size < PUSH_BATCH) return
        }
    }

    /** The current state of a changed record, or a deletion if it no longer exists here. */
    private suspend fun recordFor(change: SyncChangeEntity): SyncRecord {
        val data: JsonObject? = when (change.kind) {
            KIND_GROUP -> db.groupDao().getByUid(change.uid)?.let { encode(GroupRecord(it.name, it.sortOrder, it.collapsed)) }
            KIND_HABIT -> db.habitDao().getByUid(change.uid)?.let { h ->
                val groupUid = h.groupId?.let { db.groupDao().getById(it)?.uid }
                encode(h.toRecord(groupUid))
            }
            KIND_REMINDER -> db.reminderDao().getByUid(change.uid)?.let { r ->
                db.habitDao().uidOf(r.habitId)?.let { encode(ReminderRecord(it, r.hour, r.minute, r.daysMask, r.enabled)) }
            }
            KIND_ENTRY -> {
                val (habitUid, date) = splitEntryId(change.uid) ?: return SyncRecord(change.kind, change.uid, change.changedAt, deleted = true)
                val habit = db.habitDao().getByUid(habitUid)
                habit?.let { db.entryDao().get(it.id, date) }?.let { encode(EntryRecord(habitUid, date, it.value, it.fromHevy)) }
            }
            else -> null
        }
        return SyncRecord(change.kind, change.uid, change.changedAt, deleted = data == null, data = data)
    }

    // ---- Download ----

    private suspend fun pull(s: AccountState) {
        val (records, cursor) = try {
            pullAll(s.serverUrl, s.token, s.cursor)
        } catch (e: ApiException) {
            // The account was reset under us: start over from the beginning.
            if (e.status != 409) throw e
            pullAll(s.serverUrl, s.token, 0)
        }
        if (records.isNotEmpty()) apply(records)
        edit { it.copy(cursor = cursor) }
    }

    private suspend fun pullAll(base: String, token: String, since: Long): Pair<List<SyncRecord>, Long> {
        val records = mutableListOf<SyncRecord>()
        var cursor = since
        do {
            val page = api.pull(base, token, cursor)
            records += page.records
            cursor = page.cursor
        } while (page.more)
        return records to cursor
    }

    /**
     * Applies downloaded records in one transaction, with the triggers paused so they aren't uploaded straight back.
     * Groups go first and entries last, so the records they point at exist by the time they're applied.
     */
    private suspend fun apply(records: List<SyncRecord>, replaceLocal: Boolean = false) {
        val latest = records.associateBy { it.kind to it.id }.values
        val removedHabits = mutableListOf<Long>()
        db.withTransaction {
            syncDao.setFlag(SyncFlagEntity(SyncTriggers.APPLYING))
            if (replaceLocal) {
                removedHabits += db.habitDao().getAll().map { it.id }
                db.habitDao().deleteAll() // cascades to entries, reminders and timers
                db.groupDao().deleteAll()
                syncDao.dropAll()
            }
            for (kind in listOf(KIND_GROUP, KIND_HABIT, KIND_REMINDER, KIND_ENTRY)) {
                for (r in latest) {
                    if (r.kind != kind) continue
                    val pending = syncDao.get(r.kind, r.id)
                    if (pending != null) {
                        if (pending.changedAt > r.updatedAt) continue // ours is newer and will be uploaded
                        syncDao.drop(r.kind, r.id)
                    }
                    applyOne(r)?.let { removedHabits += it }
                }
            }
            syncDao.clearFlag(SyncTriggers.APPLYING)
        }
        removedHabits.forEach { TimerNotifier.dismiss(context, it) }
        repository.listener?.onHabitsChanged()
        repository.listener?.onEntriesChanged()
    }

    /** Applies one record. Returns the local id of a habit it deleted, so its timer notification can go too. */
    private suspend fun applyOne(r: SyncRecord): Long? {
        val data = r.data
        when (r.kind) {
            KIND_GROUP -> {
                val existing = db.groupDao().getByUid(r.id)
                if (r.deleted || data == null) {
                    if (existing != null) {
                        db.groupDao().detachHabits(existing.id)
                        db.groupDao().delete(existing.id)
                    }
                    return null
                }
                val g = decode<GroupRecord>(data)
                if (existing == null) db.groupDao().insert(GroupEntity(name = g.name, sortOrder = g.sortOrder, collapsed = g.collapsed, uid = r.id))
                else db.groupDao().update(existing.copy(name = g.name, sortOrder = g.sortOrder, collapsed = g.collapsed))
            }
            KIND_HABIT -> {
                val existing = db.habitDao().getByUid(r.id)
                if (r.deleted || data == null) {
                    if (existing != null) db.habitDao().delete(existing.id)
                    return existing?.id
                }
                val h = decode<HabitRecord>(data)
                val groupId = h.groupUid?.let { db.groupDao().getByUid(it)?.id }
                val entity = h.toEntity(id = existing?.id ?: 0, groupId = groupId, uid = r.id)
                if (existing == null) db.habitDao().insert(entity) else db.habitDao().update(entity)
            }
            KIND_REMINDER -> {
                val existing = db.reminderDao().getByUid(r.id)
                if (r.deleted || data == null) {
                    db.reminderDao().deleteByUid(r.id)
                    return null
                }
                val rem = decode<ReminderRecord>(data)
                val habitId = db.habitDao().getByUid(rem.habitUid)?.id ?: return null
                val entity = ReminderEntity(existing?.id ?: 0, habitId, rem.hour, rem.minute, rem.daysMask, rem.enabled, r.id)
                if (existing == null) db.reminderDao().insert(entity) else db.reminderDao().update(entity)
            }
            KIND_ENTRY -> {
                val (habitUid, date) = splitEntryId(r.id) ?: return null
                val habitId = db.habitDao().getByUid(habitUid)?.id ?: return null
                val entry = data?.let { decode<EntryRecord>(it) }
                val value = entry?.value
                if (r.deleted || value == null || !value.isFinite() || value <= 0.0) db.entryDao().delete(habitId, date)
                else db.entryDao().upsert(EntryEntity(habitId, date, value, r.updatedAt, entry.fromHevy))
            }
        }
        return null
    }

    // ---- Signing in and out ----

    private class PendingSignIn(val base: String, val response: SignInResponse, val records: List<SyncRecord>, val cursor: Long)

    /**
     * Signs in with a Google ID token and downloads the account. If the account and this phone both have habits, the
     * person has to choose before anything changes here; otherwise the two are merged straight away.
     */
    suspend fun signIn(idToken: String): Result<SignInResult> = attempt {
        val base = serverUrl().ifBlank { throw IllegalStateException("Add a server address first, under Partners.") }
        val response = api.signInWithGoogle(base, idToken)
        val (records, cursor) = pullAll(base, response.token, 0)
        pendingSignIn = PendingSignIn(base, response, records, cursor)
        val accountHabits = records.count { it.kind == KIND_HABIT && !it.deleted }
        val phoneHabits = db.habitDao().count()
        if (accountHabits > 0 && phoneHabits > 0) return@attempt SignInResult.NeedsChoice(accountHabits, phoneHabits)
        finish(keepPhoneData = true)
        SignInResult.Done
    }

    /** After [SignInResult.NeedsChoice]: [keepPhoneData] merges both; otherwise this phone takes the account's data. */
    suspend fun finishSignIn(keepPhoneData: Boolean): Result<Unit> = attempt { finish(keepPhoneData) }

    fun cancelSignIn() {
        val pending = pendingSignIn ?: return
        pendingSignIn = null
        scope.launch { runCatching { api.signOut(pending.base, pending.response.token) } }
    }

    private suspend fun finish(keepPhoneData: Boolean) = syncLock.withLock {
        val pending = pendingSignIn ?: throw IllegalStateException("Sign in again.")
        pendingSignIn = null
        val accountHasHabits = pending.records.any { it.kind == KIND_HABIT && !it.deleted }
        // Merging into an account that already has data: the account wins where both have the same record (a phone
        // restored from Android's backup, say). Into an empty account the phone's copy simply goes up as it is.
        if (keepPhoneData) syncDao.queueEverything(if (accountHasHabits) 1L else System.currentTimeMillis())
        setTracking(true)
        apply(pending.records, replaceLocal = !keepPhoneData)
        edit {
            AccountState(
                serverUrl = pending.base, token = pending.response.token, email = pending.response.user.email,
                name = pending.response.user.name, cursor = pending.cursor,
            )
        }
        scope.launch { sync() }
    }

    /** Ends this phone's session. Data on the phone stays; it just stops syncing. */
    suspend fun signOut(): Result<Unit> = attempt {
        val s = _state.value
        syncLock.withLock {
            runCatching { push(s) } // last chance to upload; signing out works offline too
            runCatching { api.signOut(s.serverUrl, s.token) }
            stopSyncing()
            edit { AccountState() }
        }
    }

    /** Deletes the account and everything stored with it on the server. This phone keeps its own data. */
    suspend fun deleteAccount(): Result<Unit> = attempt {
        val s = _state.value
        syncLock.withLock {
            api.deleteAccount(s.serverUrl, s.token)
            stopSyncing()
            edit { AccountState() }
        }
    }

    private suspend fun stopSyncing() {
        foregroundJob?.cancel()
        retryJob?.cancel()
        setTracking(false)
    }

    /** Switches the triggers on or off. Off also forgets pending changes: signing in again uploads everything anyway. */
    private suspend fun setTracking(on: Boolean) {
        if (on) syncDao.clearFlag(SyncTriggers.SIGNED_OUT)
        else db.withTransaction {
            syncDao.setFlag(SyncFlagEntity(SyncTriggers.SIGNED_OUT))
            syncDao.dropAll()
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception(describe(e)))
    }

    private fun describe(e: Exception): String = when (e) {
        is ApiException -> e.message
        is IOException -> "Couldn't reach the server. Check your connection and try again."
        else -> e.message ?: "Something went wrong."
    }

    private inline fun <reified T> encode(value: T): JsonObject = SharingJson.encodeToJsonElement(value).jsonObject
    private inline fun <reified T> decode(data: JsonObject): T = SharingJson.decodeFromJsonElement(data)

    companion object {
        const val KIND_GROUP = "group"
        const val KIND_HABIT = "habit"
        const val KIND_REMINDER = "reminder"
        const val KIND_ENTRY = "entry"
        /** Changes come in bursts (a few taps in a row); wait for them to settle before uploading. */
        private const val DEBOUNCE_MS = 5_000L
        private const val FOREGROUND_INTERVAL_MS = 60_000L
        /** The server's limit per upload. */
        private const val PUSH_BATCH = 200
        /** Enough for years of history on a first upload, without looping forever if something keeps changing. */
        private const val MAX_PUSH_ROUNDS = 1_000

        /** "habitUid:epochDay" back into its parts. */
        internal fun splitEntryId(id: String): Pair<String, Long>? {
            val at = id.lastIndexOf(':')
            if (at <= 0) return null
            return id.substring(at + 1).toLongOrNull()?.let { id.substring(0, at) to it }
        }
    }
}

private fun HabitEntity.toRecord(groupUid: String?) = HabitRecord(
    name = name, icon = icon, colorIndex = colorIndex, type = type.name, goal = goal, unit = unit,
    scheduleType = scheduleType.name, daysMask = daysMask, timesPerPeriod = timesPerPeriod, groupUid = groupUid,
    startDate = startDate, createdAt = createdAt, archived = archived, archivedAt = archivedAt, sortOrder = sortOrder,
    healthSource = healthSource.name, note = note, wakeMinutes = wakeMinutes,
)

private fun HabitRecord.toEntity(id: Long, groupId: Long?, uid: String) = HabitEntity(
    id = id, name = name, icon = icon, colorIndex = colorIndex,
    type = enumOr(type, HabitType.CHECK), goal = goal, unit = unit,
    scheduleType = enumOr(scheduleType, ScheduleType.DAILY), daysMask = daysMask, timesPerPeriod = timesPerPeriod,
    groupId = groupId, startDate = startDate, createdAt = createdAt, archived = archived, archivedAt = archivedAt,
    sortOrder = sortOrder, healthSource = enumOr(healthSource, HealthSource.NONE), note = note, uid = uid,
    wakeMinutes = wakeMinutes,
)

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: fallback
