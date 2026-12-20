package com.repdayrise.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HabitEntity::class, EntryEntity::class, GroupEntity::class, ReminderEntity::class, TimerEntity::class,
        SyncChangeEntity::class, SyncFlagEntity::class, HevyWorkoutEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class DayriseDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun entryDao(): EntryDao
    abstract fun groupDao(): GroupDao
    abstract fun reminderDao(): ReminderDao
    abstract fun timerDao(): TimerDao
    abstract fun syncDao(): SyncDao
    abstract fun hevyDao(): HevyDao

    companion object {
        fun create(context: Context): DayriseDatabase =
            Room.databaseBuilder(context.applicationContext, DayriseDatabase::class.java, "dayrise.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) = SyncTriggers.install(db)
                })
                .build()

        /** Gives habits, groups and reminders a sync id, and adds the sync bookkeeping tables. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (table in listOf("habits", "groups", "reminders")) {
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("UPDATE `$table` SET `uid` = lower(hex(randomblob(16)))")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_${table}_uid` ON `$table` (`uid`)")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS `sync_changes` (`kind` TEXT NOT NULL, `uid` TEXT NOT NULL, `changedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`, `uid`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `sync_flags` (`name` TEXT NOT NULL, PRIMARY KEY(`name`))")
                // Nobody is signed in yet, so the triggers start switched off.
                db.execSQL("INSERT OR IGNORE INTO `sync_flags` (`name`) VALUES ('${SyncTriggers.SIGNED_OUT}')")
            }
        }

        /** Lets a sleep habit know when the user means to be up, so the app can suggest a bedtime. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `wakeMinutes` INTEGER DEFAULT NULL")
            }
        }

        /** Remembers Hevy workouts, and which entries came from them. Everything logged so far counts as logged by hand. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `entries` ADD COLUMN `fromHevy` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `hevy_workouts` (`id` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }
    }
}

/**
 * SQLite triggers that note every change to synced tables in sync_changes, timestamped in epoch milliseconds.
 * They are created (if missing) every time the database opens, which covers fresh installs and upgrades alike.
 */
object SyncTriggers {
    const val SIGNED_OUT = "signed_out"
    const val APPLYING = "applying"

    private const val NOW_MS = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
    private const val ACTIVE = "NOT EXISTS (SELECT 1 FROM sync_flags)"

    fun install(db: SupportSQLiteDatabase) {
        for ((table, kind) in listOf("habits" to "habit", "groups" to "group", "reminders" to "reminder")) {
            for ((event, row) in listOf("INSERT" to "NEW", "UPDATE" to "NEW", "DELETE" to "OLD")) {
                db.execSQL(
                    """CREATE TRIGGER IF NOT EXISTS sync_${kind}_${event.lowercase()} AFTER $event ON $table WHEN $ACTIVE
                       BEGIN INSERT OR REPLACE INTO sync_changes (kind, uid, changedAt) VALUES ('$kind', $row.uid, $NOW_MS); END"""
                )
            }
        }
        // An entry's sync id comes from its habit. When a habit is deleted its entries go with it, and by then the habit
        // row is gone, so nothing is recorded for them: other devices drop entries whose habit no longer exists.
        for ((event, row) in listOf("INSERT" to "NEW", "UPDATE" to "NEW", "DELETE" to "OLD")) {
            db.execSQL(
                """CREATE TRIGGER IF NOT EXISTS sync_entry_${event.lowercase()} AFTER $event ON entries WHEN $ACTIVE
                   BEGIN INSERT OR REPLACE INTO sync_changes (kind, uid, changedAt)
                     SELECT 'entry', uid || ':' || $row.date, $NOW_MS FROM habits WHERE id = $row.habitId; END"""
            )
        }
    }
}
