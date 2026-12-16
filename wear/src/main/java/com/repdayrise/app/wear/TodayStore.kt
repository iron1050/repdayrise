package com.repdayrise.app.wear

import android.content.Context
import android.util.Log
import androidx.wear.tiles.TileService
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.repdayrise.app.tile.TodayTileService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

/**
 * The watch's copy of today's habits. The phone owns the data and pushes snapshots; this keeps the latest one on disk
 * so the app and tile still show something while the phone is out of reach.
 */
object TodayStore {
    private const val TAG = "TodayStore"
    private const val PREFS = "today"
    private const val KEY = "snapshot"

    private val state = MutableStateFlow<WearSnapshot?>(null)
    @Volatile private var loaded = false

    fun snapshot(context: Context): StateFlow<WearSnapshot?> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    fun current(context: Context): WearSnapshot? {
        ensureLoaded(context)
        return state.value
    }

    /** True when there's no snapshot or it's from an earlier day. */
    fun isStale(snapshot: WearSnapshot?): Boolean = snapshot == null || snapshot.epochDay != LocalDate.now().toEpochDay()

    fun save(context: Context, json: String) {
        val parsed = runCatching { WearJson.decodeFromString(WearSnapshot.serializer(), json) }
            .onFailure { Log.w(TAG, "Bad snapshot from phone", it) }
            .getOrNull() ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json).apply()
        state.value = parsed
        loaded = true
        TileService.getUpdater(context).requestUpdate(TodayTileService::class.java)
    }

    /** Reads whatever snapshot the Data Layer already holds (e.g. one that arrived while the app wasn't running). */
    suspend fun pull(context: Context) {
        try {
            val items = Wearable.getDataClient(context).dataItems.await()
            try {
                items.firstOrNull { it.uri.path == WearPaths.TODAY }?.let { item ->
                    DataMapItem.fromDataItem(item).dataMap.getString(WearPaths.SNAPSHOT_KEY)?.let { save(context, it) }
                }
            } finally {
                items.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't read the Data Layer", e)
        }
    }

    /** Asks the phone for a fresh snapshot. Returns false when no phone is reachable. */
    suspend fun requestRefresh(context: Context): Boolean = send(context, WearPaths.REFRESH, ByteArray(0))

    /**
     * Logs one tap on [habitId] on the phone. Checks and timers flip immediately here so the tap feels instant; the
     * phone's reply replaces the guess a moment later. Returns false when no phone is reachable.
     */
    suspend fun logHabit(context: Context, habitId: Long): Boolean {
        val before = state.value
        before?.let { s ->
            val habit = s.habits.firstOrNull { it.id == habitId }
            if (habit != null && habit.type != "COUNT") {
                val flipped = habit.copy(done = !habit.done, fraction = if (habit.done) 0f else 1f)
                val habits = s.habits.map { if (it.id == habitId) flipped else it }
                val done = habits.count { it.done }
                state.value = s.copy(habits = habits, done = done, progress = if (s.total == 0) 0f else done.toFloat() / s.total)
            }
        }
        val sent = send(context, WearPaths.LOG, habitId.toString().encodeToByteArray())
        if (!sent) state.value = before
        return sent
    }

    private suspend fun send(context: Context, path: String, payload: ByteArray): Boolean {
        return try {
            val nodes = Wearable.getCapabilityClient(context)
                .getCapability(WearPaths.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
            val phone = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull() ?: return false
            Wearable.getMessageClient(context).sendMessage(phone.id, path, payload).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't reach the phone", e)
            false
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val json = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            if (json != null) state.value = runCatching { WearJson.decodeFromString(WearSnapshot.serializer(), json) }.getOrNull()
            loaded = true
        }
    }
}
