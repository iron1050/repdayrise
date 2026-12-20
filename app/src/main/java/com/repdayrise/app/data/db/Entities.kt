package com.repdayrise.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.HealthSource
import com.repdayrise.app.data.model.ScheduleType
import java.util.UUID

@Entity(tableName = "habits", indices = [Index(value = ["uid"], unique = true)])
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val colorIndex: Int,
    val type: HabitType,
    val goal: Double,
    val unit: String,
    val scheduleType: ScheduleType,
    val daysMask: Int,
    val timesPerPeriod: Int,
    val groupId: Long?,
    val startDate: Long,
    val createdAt: Long,
    val archived: Boolean,
    val archivedAt: Long?,
    val sortOrder: Int,
    val healthSource: HealthSource,
    val note: String,
    /** Identifies the habit across devices for sync; [id] is only meaningful on this phone. */
    @ColumnInfo(defaultValue = "''") val uid: String = newUid(),
    /** Sleep habits only: the wake-up time in minutes after midnight, or null. */
    @ColumnInfo(defaultValue = "NULL") val wakeMinutes: Int? = null,
)

@Entity(
    tableName = "entries",
    primaryKeys = ["habitId", "date"],
    indices = [Index("date")],
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class EntryEntity(
    val habitId: Long,
    val date: Long,
    val value: Double,
    val updatedAt: Long,
    /** Written by the Hevy sync, which may change or remove it. Anything else that writes an entry leaves this off, so it counts as logged by hand. */
    @ColumnInfo(defaultValue = "0") val fromHevy: Boolean = false,
)

/** A workout in the connected Hevy account: just enough to count it on the right day and to act on an edit or a delete. */
@Entity(tableName = "hevy_workouts")
data class HevyWorkoutEntity(
    @PrimaryKey val id: String,
    /** Epoch milliseconds. */
    val startedAt: Long,
)

@Entity(tableName = "groups", indices = [Index(value = ["uid"], unique = true)])
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val collapsed: Boolean,
    @ColumnInfo(defaultValue = "''") val uid: String = newUid(),
)

@Entity(
    tableName = "reminders",
    indices = [Index("habitId"), Index(value = ["uid"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val hour: Int,
    val minute: Int,
    val daysMask: Int,
    val enabled: Boolean,
    @ColumnInfo(defaultValue = "''") val uid: String = newUid(),
)

@Entity(
    tableName = "timers",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class TimerEntity(
    @PrimaryKey val habitId: Long,
    val date: Long,
    val startedAt: Long,
    val accumulatedMs: Long,
    val running: Boolean,
)

/**
 * A record changed locally and not yet uploaded. Triggers (see SyncTriggers) write these on every insert, update and
 * delete of a habit, group, reminder or entry, so no code path can forget to. [uid] is the record's sync id; for an
 * entry it is "habitUid:epochDay".
 */
@Entity(tableName = "sync_changes", primaryKeys = ["kind", "uid"])
data class SyncChangeEntity(
    val kind: String,
    val uid: String,
    val changedAt: Long,
)

/** While any flag row exists the sync triggers record nothing: when signed out, and while applying downloaded changes. */
@Entity(tableName = "sync_flags")
data class SyncFlagEntity(@PrimaryKey val name: String)

fun newUid(): String = UUID.randomUUID().toString()

class Converters {
    @TypeConverter fun habitTypeToString(v: HabitType): String = v.name
    @TypeConverter fun stringToHabitType(v: String): HabitType = runCatching { HabitType.valueOf(v) }.getOrDefault(HabitType.CHECK)
    @TypeConverter fun scheduleTypeToString(v: ScheduleType): String = v.name
    @TypeConverter fun stringToScheduleType(v: String): ScheduleType = runCatching { ScheduleType.valueOf(v) }.getOrDefault(ScheduleType.DAILY)
    @TypeConverter fun healthToString(v: HealthSource): String = v.name
    @TypeConverter fun stringToHealth(v: String): HealthSource = runCatching { HealthSource.valueOf(v) }.getOrDefault(HealthSource.NONE)
}
