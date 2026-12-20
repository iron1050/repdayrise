package com.repdayrise.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAll(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun getById(id: Long): HabitEntity?

    @Query("SELECT * FROM habits WHERE uid = :uid")
    suspend fun getByUid(uid: String): HabitEntity?

    @Query("SELECT uid FROM habits WHERE id = :id")
    suspend fun uidOf(id: Long): String?

    @Query("SELECT COUNT(*) FROM habits")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM habits")
    suspend fun nextSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(habit: HabitEntity): Long

    @Update
    suspend fun update(habit: HabitEntity)

    @Query("UPDATE habits SET sortOrder = :order WHERE id = :id")
    suspend fun updateSortOrder(id: Long, order: Int)

    @Query("UPDATE habits SET archived = :archived, archivedAt = :archivedAt WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, archivedAt: Long?)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM habits")
    suspend fun deleteAll()
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries")
    fun observeAll(): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries")
    suspend fun getAll(): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE habitId = :habitId AND date = :date")
    suspend fun get(habitId: Long, date: Long): EntryEntity?

    @Query("SELECT * FROM entries WHERE habitId = :habitId")
    suspend fun getForHabit(habitId: Long): List<EntryEntity>

    @Query("SELECT * FROM entries WHERE date = :date")
    suspend fun getForDate(date: Long): List<EntryEntity>

    @Upsert
    suspend fun upsert(entry: EntryEntity)

    @Query("DELETE FROM entries WHERE habitId = :habitId AND date = :date")
    suspend fun delete(habitId: Long, date: Long)

    @Query("DELETE FROM entries WHERE habitId = :habitId")
    suspend fun deleteForHabit(habitId: Long)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<GroupEntity>

    @Query("SELECT * FROM groups WHERE uid = :uid")
    suspend fun getByUid(uid: String): GroupEntity?

    @Query("SELECT * FROM groups WHERE id = :id")
    suspend fun getById(id: Long): GroupEntity?

    @Insert
    suspend fun insert(group: GroupEntity): Long

    @Update
    suspend fun update(group: GroupEntity)

    @Query("DELETE FROM groups")
    suspend fun deleteAll()

    @Query("UPDATE groups SET collapsed = :collapsed WHERE id = :id")
    suspend fun setCollapsed(id: Long, collapsed: Boolean)

    @Query("DELETE FROM groups WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE habits SET groupId = NULL WHERE groupId = :groupId")
    suspend fun detachHabits(groupId: Long)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY hour, minute")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY hour, minute")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE habitId = :habitId ORDER BY hour, minute")
    suspend fun getForHabit(habitId: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE uid = :uid")
    suspend fun getByUid(uid: String): ReminderEntity?

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE uid = :uid")
    suspend fun deleteByUid(uid: String)

    @Insert
    suspend fun insertAll(reminders: List<ReminderEntity>)

    @Query("DELETE FROM reminders WHERE habitId = :habitId")
    suspend fun deleteForHabit(habitId: Long)

    @Transaction
    suspend fun replaceForHabit(habitId: Long, reminders: List<ReminderEntity>) {
        deleteForHabit(habitId)
        if (reminders.isNotEmpty()) insertAll(reminders.map { it.copy(id = 0, habitId = habitId) })
    }
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_changes ORDER BY changedAt LIMIT :limit")
    suspend fun pending(limit: Int): List<SyncChangeEntity>

    @Query("SELECT COUNT(*) FROM sync_changes")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM sync_changes WHERE kind = :kind AND uid = :uid")
    suspend fun get(kind: String, uid: String): SyncChangeEntity?

    /** Clears an uploaded change, unless it changed again while uploading. */
    @Query("DELETE FROM sync_changes WHERE kind = :kind AND uid = :uid AND changedAt = :changedAt")
    suspend fun clear(kind: String, uid: String, changedAt: Long)

    @Query("DELETE FROM sync_changes WHERE kind = :kind AND uid = :uid")
    suspend fun drop(kind: String, uid: String)

    @Query("DELETE FROM sync_changes")
    suspend fun dropAll()

    /** Marks everything on this phone as changed at [at], for the first upload after signing in. */
    @Query(
        """INSERT OR REPLACE INTO sync_changes (kind, uid, changedAt)
           SELECT 'group', uid, :at FROM groups
           UNION ALL SELECT 'habit', uid, :at FROM habits
           UNION ALL SELECT 'reminder', uid, :at FROM reminders
           UNION ALL SELECT 'entry', h.uid || ':' || e.date, :at FROM entries e JOIN habits h ON h.id = e.habitId"""
    )
    suspend fun queueEverything(at: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun setFlag(flag: SyncFlagEntity)

    @Query("DELETE FROM sync_flags WHERE name = :name")
    suspend fun clearFlag(name: String)
}

@Dao
interface HevyDao {
    @Query("SELECT * FROM hevy_workouts")
    fun observeAll(): Flow<List<HevyWorkoutEntity>>

    @Query("SELECT * FROM hevy_workouts")
    suspend fun getAll(): List<HevyWorkoutEntity>

    @Upsert
    suspend fun upsertAll(workouts: List<HevyWorkoutEntity>)

    @Query("DELETE FROM hevy_workouts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM hevy_workouts")
    suspend fun deleteAll()
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM timers")
    fun observeAll(): Flow<List<TimerEntity>>

    @Query("SELECT * FROM timers")
    suspend fun getAll(): List<TimerEntity>

    @Query("SELECT * FROM timers WHERE habitId = :habitId")
    suspend fun get(habitId: Long): TimerEntity?

    @Upsert
    suspend fun upsert(timer: TimerEntity)

    @Delete
    suspend fun delete(timer: TimerEntity)

    @Query("DELETE FROM timers WHERE habitId = :habitId")
    suspend fun delete(habitId: Long)
}
