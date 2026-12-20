package com.repdayrise.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.repdayrise.app.data.db.DayriseDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Builds a database exactly as an old version left it (from app/schemas), opens it with today's code and checks the data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** An empty database at [version], made from the statements Room exported for it. */
    private fun createOld(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = JSONObject(File("schemas/com.repdayrise.app.data.db.DayriseDatabase/$version.json").readText()).getJSONObject("database")
        val file = app.getDatabasePath("dayrise.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", e.getString("tableName")))
                run(e.getString("createSql"))
                val indices = e.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) run(indices.getJSONObject(j).getString("createSql"))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            fill(db)
            db.version = version
        }
    }

    @Test
    fun version3KeepsEverythingAndCountsItAsLoggedByHand() = runBlocking {
        createOld(3) { db ->
            db.execSQL("INSERT INTO groups (id, name, sortOrder, collapsed, uid) VALUES (1, 'Body', 0, 0, 'g1')")
            db.execSQL(
                "INSERT INTO habits (id, name, icon, colorIndex, type, goal, unit, scheduleType, daysMask, timesPerPeriod, groupId, startDate, createdAt, archived, archivedAt, sortOrder, healthSource, note, uid, wakeMinutes) " +
                    "VALUES (7, 'Lifting', 'gym', 2, 'COUNT', 1.0, 'sessions', 'WEEKLY', 127, 4, 1, 20000, 5, 0, NULL, 0, 'LIFTING', 'legs', 'h7', NULL), " +
                    "(8, 'Sleep', 'sleep', 3, 'COUNT', 8.0, 'hours', 'DAILY', 127, 3, NULL, 20000, 6, 0, NULL, 1, 'SLEEP', '', 'h8', 420)",
            )
            db.execSQL("INSERT INTO entries (habitId, date, value, updatedAt) VALUES (7, 20400, 1.0, 11), (7, 20402, 2.0, 12), (8, 20400, 7.5, 13)")
            db.execSQL("INSERT INTO reminders (id, habitId, hour, minute, daysMask, enabled, uid) VALUES (3, 7, 18, 30, 127, 1, 'r3')")
            db.execSQL("INSERT INTO sync_changes (kind, uid, changedAt) VALUES ('habit', 'h7', 9)")
        }

        // Opening runs the migration, and Room throws if the result isn't exactly the current schema.
        val db = DayriseDatabase.create(app)
        try {
            val lifting = db.habitDao().getById(7)!!
            assertEquals(listOf("Lifting", 4, "legs", "h7", 1L), listOf(lifting.name, lifting.timesPerPeriod, lifting.note, lifting.uid, lifting.groupId))
            assertEquals(420, db.habitDao().getById(8)!!.wakeMinutes)
            val entries = db.entryDao().getAll().sortedBy { it.updatedAt }
            assertEquals(listOf(1.0, 2.0, 7.5), entries.map { it.value })
            assertEquals(listOf(20400L, 20402L, 20400L), entries.map { it.date })
            assertFalse(entries.any { it.fromHevy })
            assertEquals("r3", db.reminderDao().getAll().single().uid)
            assertEquals("Body", db.groupDao().getAll().single().name)
            assertEquals(1, db.syncDao().pending(10).size)
            assertEquals(0, db.hevyDao().getAll().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun theFirstVersionStillOpens() = runBlocking {
        createOld(1) { db ->
            db.execSQL(
                "INSERT INTO habits (id, name, icon, colorIndex, type, goal, unit, scheduleType, daysMask, timesPerPeriod, groupId, startDate, createdAt, archived, archivedAt, sortOrder, healthSource, note) " +
                    "VALUES (1, 'Read', 'book', 0, 'CHECK', 1.0, '', 'DAILY', 127, 3, NULL, 20000, 5, 0, NULL, 0, 'NONE', '')",
            )
            db.execSQL("INSERT INTO entries (habitId, date, value, updatedAt) VALUES (1, 20400, 1.0, 11)")
        }
        val db = Room.databaseBuilder(app, DayriseDatabase::class.java, "dayrise.db")
            .addMigrations(DayriseDatabase.MIGRATION_1_2, DayriseDatabase.MIGRATION_2_3, DayriseDatabase.MIGRATION_3_4).build()
        try {
            assertEquals("Read", db.habitDao().getAll().single().name)
            assertEquals(1.0, db.entryDao().getAll().single().value, 0.0)
        } finally {
            db.close()
        }
    }
}
