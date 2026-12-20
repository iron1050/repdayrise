package com.repdayrise.app.data

import androidx.room.withTransaction
import com.repdayrise.app.data.db.DayriseDatabase
import com.repdayrise.app.data.db.EntryEntity
import com.repdayrise.app.data.db.GroupEntity
import com.repdayrise.app.data.db.HabitEntity
import com.repdayrise.app.data.db.ReminderEntity
import com.repdayrise.app.data.db.TimerEntity
import com.repdayrise.app.data.model.ActiveTimer
import com.repdayrise.app.data.model.Habit
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.HabitGroup
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.Reminder
import com.repdayrise.app.domain.EntryMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Hooks the repository calls after data changes (widgets, reminders, cloud backup). */
interface DataChangeListener {
    fun onHabitsChanged()
    fun onEntriesChanged()
    /** Order and groups changed: nothing on screen outside the app depends on it, but the backup does. */
    fun onLayoutChanged() {}
}

class HabitRepository(
    private val db: DayriseDatabase,
    private val scope: CoroutineScope,
) {
    var listener: DataChangeListener? = null

    private val habitDao = db.habitDao()
    private val entryDao = db.entryDao()
    private val groupDao = db.groupDao()
    private val reminderDao = db.reminderDao()
    private val timerDao = db.timerDao()

    val habits: Flow<List<Habit>> = combine(habitDao.observeAll(), reminderDao.observeAll()) { habits, reminders ->
        val byHabit = reminders.groupBy { it.habitId }
        habits.map { it.toModel(byHabit[it.id].orEmpty().map(ReminderEntity::toModel)) }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val activeHabits: Flow<List<Habit>> = habits.map { list -> list.filter { !it.archived } }
    val archivedHabits: Flow<List<Habit>> = habits.map { list -> list.filter { it.archived } }

    val entries: Flow<EntryMap> = entryDao.observeAll().map { list ->
        val map = HashMap<Long, HashMap<Long, Double>>()
        for (e in list) map.getOrPut(e.habitId) { HashMap() }[e.date] = e.value
        map
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val groups: Flow<List<HabitGroup>> = groupDao.observeAll().map { list -> list.map(GroupEntity::toModel) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val timers: Flow<List<ActiveTimer>> = timerDao.observeAll().map { list -> list.map(TimerEntity::toModel) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun getHabit(id: Long): Habit? {
        val entity = habitDao.getById(id) ?: return null
        val reminders = reminderDao.getForHabit(id).map(ReminderEntity::toModel)
        return entity.toModel(reminders)
    }

    suspend fun getAllHabitsOnce(): List<Habit> {
        val reminders = reminderDao.getAll().groupBy { it.habitId }
        return habitDao.getAll().map { it.toModel(reminders[it.id].orEmpty().map(ReminderEntity::toModel)) }
    }

    suspend fun getEntriesOnce(): EntryMap {
        val map = HashMap<Long, HashMap<Long, Double>>()
        for (e in entryDao.getAll()) map.getOrPut(e.habitId) { HashMap() }[e.date] = e.value
        return map
    }

    suspend fun getReminder(id: Long): Reminder? = reminderDao.getById(id)?.toModel()

    suspend fun saveHabit(habit: Habit): Long {
        val entity = habit.toEntity()
        val id = db.withTransaction {
            val savedId = if (habit.id == 0L) {
                habitDao.insert(entity.copy(sortOrder = habitDao.nextSortOrder()))
            } else {
                // The model doesn't carry the sync id, so keep the stored one or other devices would see a new habit.
                habitDao.update(entity.copy(uid = habitDao.uidOf(habit.id) ?: entity.uid)); habit.id
            }
            reminderDao.replaceForHabit(savedId, habit.reminders.map { it.toEntity() })
            savedId
        }
        listener?.onHabitsChanged()
        return id
    }

    suspend fun setArchived(id: Long, archived: Boolean) {
        habitDao.setArchived(id, archived, if (archived) System.currentTimeMillis() else null)
        listener?.onHabitsChanged()
    }

    suspend fun deleteHabit(id: Long) {
        habitDao.delete(id)
        listener?.onHabitsChanged()
    }

    suspend fun reorder(ids: List<Long>) {
        db.withTransaction {
            ids.forEachIndexed { index, id -> habitDao.updateSortOrder(id, index) }
        }
        listener?.onLayoutChanged()
    }

    suspend fun setValue(habitId: Long, date: LocalDate, value: Double) {
        val epoch = date.toEpochDay()
        if (value <= 0.0) entryDao.delete(habitId, epoch)
        else entryDao.upsert(EntryEntity(habitId, epoch, value, System.currentTimeMillis()))
        listener?.onEntriesChanged()
    }

    suspend fun setValues(habitId: Long, dates: Collection<LocalDate>, value: Double) {
        if (dates.isEmpty()) return
        val now = System.currentTimeMillis()
        db.withTransaction {
            for (date in dates) {
                val epoch = date.toEpochDay()
                if (value <= 0.0) entryDao.delete(habitId, epoch)
                else entryDao.upsert(EntryEntity(habitId, epoch, value, now))
            }
        }
        listener?.onEntriesChanged()
    }

    suspend fun toggle(habit: Habit, date: LocalDate) {
        val epoch = date.toEpochDay()
        db.withTransaction {
            val current = entryDao.get(habit.id, epoch)?.value ?: 0.0
            val done = current + 1e-9 >= habit.effectiveGoal
            val next = if (done) 0.0 else habit.effectiveGoal
            if (next <= 0.0) entryDao.delete(habit.id, epoch)
            else entryDao.upsert(EntryEntity(habit.id, epoch, next, System.currentTimeMillis()))
        }
        listener?.onEntriesChanged()
    }

    suspend fun increment(habit: Habit, date: LocalDate, delta: Double) {
        val epoch = date.toEpochDay()
        db.withTransaction {
            val current = entryDao.get(habit.id, epoch)?.value ?: 0.0
            val next = (current + delta).coerceAtLeast(0.0)
            if (next <= 0.0) entryDao.delete(habit.id, epoch)
            else entryDao.upsert(EntryEntity(habit.id, epoch, next, System.currentTimeMillis()))
        }
        listener?.onEntriesChanged()
    }

    suspend fun currentValue(habitId: Long, date: LocalDate): Double =
        entryDao.get(habitId, date.toEpochDay())?.value ?: 0.0

    // Groups
    suspend fun createGroup(name: String): Long {
        val id = db.withTransaction {
            val next = (groupDao.getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1
            groupDao.insert(GroupEntity(name = name, sortOrder = next, collapsed = false))
        }
        listener?.onLayoutChanged()
        return id
    }

    suspend fun renameGroup(id: Long, name: String) {
        val g = groupDao.getAll().firstOrNull { it.id == id } ?: return
        groupDao.update(g.copy(name = name))
        listener?.onLayoutChanged()
    }

    suspend fun setGroupCollapsed(id: Long, collapsed: Boolean) {
        groupDao.setCollapsed(id, collapsed)
        listener?.onLayoutChanged()
    }

    suspend fun deleteGroup(id: Long) {
        db.withTransaction {
            groupDao.detachHabits(id)
            groupDao.delete(id)
        }
        listener?.onLayoutChanged()
    }

    // Timers
    suspend fun startTimer(habit: Habit, date: LocalDate) {
        db.withTransaction {
            val existing = timerDao.get(habit.id)
            val now = System.currentTimeMillis()
            val timer = if (existing != null && existing.date == date.toEpochDay()) {
                existing.copy(startedAt = now, running = true)
            } else {
                TimerEntity(habit.id, date.toEpochDay(), now, 0L, true)
            }
            timerDao.upsert(timer)
        }
    }

    suspend fun pauseTimer(habitId: Long) {
        db.withTransaction {
            val t = timerDao.get(habitId) ?: return@withTransaction
            if (!t.running) return@withTransaction
            val now = System.currentTimeMillis()
            timerDao.upsert(t.copy(accumulatedMs = t.accumulatedMs + (now - t.startedAt).coerceAtLeast(0), running = false))
        }
    }

    /** Stops the timer and commits elapsed minutes to the day's entry. */
    suspend fun finishTimer(habit: Habit) {
        val committed = db.withTransaction {
            val t = timerDao.get(habit.id) ?: return@withTransaction false
            val elapsed = t.toModel().elapsedMs()
            val minutes = elapsed / 60000.0
            timerDao.delete(habit.id)
            if (minutes > 0.05) {
                val current = entryDao.get(habit.id, t.date)?.value ?: 0.0
                val next = (current + minutes).coerceAtLeast(0.0)
                entryDao.upsert(EntryEntity(habit.id, t.date, next, System.currentTimeMillis()))
            }
            true
        }
        if (committed) listener?.onEntriesChanged()
    }

    suspend fun cancelTimer(habitId: Long) {
        timerDao.delete(habitId)
    }

    suspend fun getTimer(habitId: Long): ActiveTimer? = timerDao.get(habitId)?.toModel()

    fun launch(block: suspend () -> Unit) {
        scope.launch { block() }
    }
}

// Mapping helpers
fun HabitEntity.toModel(reminders: List<Reminder>): Habit = Habit(
    id = id, name = name, icon = icon, colorIndex = colorIndex, type = type,
    // A lifting or Hevy habit counts a day as soon as there is one session; the weekly target lives in timesPerPeriod.
    goal = if (healthSource == HealthSource.LIFTING || healthSource == HealthSource.HEVY) 1.0 else goal, unit = unit,
    scheduleType = scheduleType, daysMask = daysMask, timesPerPeriod = timesPerPeriod, groupId = groupId,
    startDate = LocalDate.ofEpochDay(startDate), createdAt = createdAt, archived = archived, archivedAt = archivedAt,
    sortOrder = sortOrder, healthSource = healthSource, note = note, reminders = reminders, wakeMinutes = wakeMinutes,
)

fun Habit.toEntity(): HabitEntity = HabitEntity(
    id = id, name = name.trim(), icon = icon, colorIndex = colorIndex, type = type,
    goal = if (type == HabitType.CHECK) 1.0 else goal, unit = unit.trim(),
    scheduleType = scheduleType, daysMask = daysMask, timesPerPeriod = timesPerPeriod.coerceAtLeast(1), groupId = groupId,
    startDate = startDate.toEpochDay(), createdAt = createdAt, archived = archived, archivedAt = archivedAt,
    sortOrder = sortOrder, healthSource = healthSource, note = note, wakeMinutes = wakeMinutes?.coerceIn(0, 24 * 60 - 1),
)

fun ReminderEntity.toModel() = Reminder(id, habitId, hour, minute, daysMask, enabled)
fun Reminder.toEntity() = ReminderEntity(id, habitId, hour, minute, daysMask, enabled)
fun GroupEntity.toModel() = HabitGroup(id, name, sortOrder, collapsed)
fun TimerEntity.toModel() = ActiveTimer(habitId, LocalDate.ofEpochDay(date), startedAt, accumulatedMs, running)
