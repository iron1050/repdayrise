package com.repdayrise.app.data.hevy

import com.repdayrise.app.data.db.EntryEntity
import com.repdayrise.app.data.db.HevyWorkoutEntity
import com.repdayrise.app.domain.HabitLogic
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The highest weekly goal: more than one a day is possible, since every workout counts. */
const val MAX_WEEKLY_WORKOUTS = 14

/** What a sync learned: workouts to add or replace, ids to forget, and the latest change Hevy reported. */
internal data class HevyChanges(val changed: List<HevyWorkoutEntity>, val deleted: Set<String>, val latest: Instant?)

/** What to write so a habit's entries match Hevy. */
internal data class EntryPlan(val write: Map<Long, Double>, val remove: Set<Long>) {
    val isEmpty: Boolean get() = write.isEmpty() && remove.isEmpty()
}

/** The counting rules, kept free of Android, the network and the database. */
internal object HevyCounting {

    fun changesFrom(workouts: List<HevyWorkout>): HevyChanges = HevyApi.readingDates {
        HevyChanges(workouts.map { it.toEntity() }, emptySet(), workouts.mapNotNull { it.updatedAt?.let(::hevyTime) }.maxOrNull())
    }

    /** Events come newest first, so the first one about a workout is the one that stands. */
    @JvmName("changesFromEvents")
    fun changesFrom(events: List<HevyEvent>): HevyChanges = HevyApi.readingDates {
        val changed = LinkedHashMap<String, HevyWorkoutEntity>()
        val deleted = LinkedHashSet<String>()
        var latest: Instant? = null
        for (e in events) {
            val at = (if (e.type == "deleted") e.deletedAt else e.workout?.updatedAt)?.let(::hevyTime)
            if (at != null && (latest == null || at > latest)) latest = at
            val id = e.workout?.id ?: e.id ?: continue
            if (id in changed || id in deleted) continue
            when (e.type) {
                "updated" -> e.workout?.let { changed[id] = it.toEntity() }
                "deleted" -> deleted += id
            }
        }
        HevyChanges(changed.values.toList(), deleted, latest)
    }

    private fun HevyWorkout.toEntity() = HevyWorkoutEntity(id, hevyTime(startTime).toEpochMilli())

    /** Epoch day -> workouts that started on it, by the clock in [zone]. */
    fun perDay(workouts: List<HevyWorkoutEntity>, zone: ZoneId): Map<Long, Int> =
        workouts.groupingBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate().toEpochDay() }.eachCount()

    fun inWeekOf(today: LocalDate, workouts: List<HevyWorkoutEntity>, zone: ZoneId, logic: HabitLogic): Int {
        val week = logic.weekStartOf(today).toEpochDay()..logic.weekEndOf(today).toEpochDay()
        return perDay(workouts, zone).filterKeys { it in week }.values.sum()
    }

    /**
     * Compares a habit's [entries] with Hevy's [perDay] counts from [start] to [today]. Days logged by hand are left
     * alone whatever Hevy says. Days Hevy filled in follow it: a changed count is rewritten and a vanished one removed.
     */
    fun plan(entries: List<EntryEntity>, perDay: Map<Long, Int>, start: LocalDate, today: LocalDate): EntryPlan {
        val range = start.toEpochDay()..today.toEpochDay()
        val existing = entries.associateBy { it.date }
        val write = perDay.filter { (day, count) ->
            val entry = existing[day]
            day in range && (entry == null || entry.fromHevy && entry.value != count.toDouble())
        }.mapValues { it.value.toDouble() }
        val remove = entries.filter { it.fromHevy && it.date in range && it.date !in perDay }.map { it.date }.toSet()
        return EntryPlan(write, remove)
    }
}
