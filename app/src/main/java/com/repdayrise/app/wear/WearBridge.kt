package com.repdayrise.app.wear

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.repdayrise.app.data.model.HabitType
import com.repdayrise.app.data.model.amountLabel
import com.repdayrise.app.data.model.formatDuration
import com.repdayrise.app.data.model.formatValue
import com.repdayrise.app.ui.theme.HabitColors
import com.repdayrise.app.widget.WidgetData
import com.repdayrise.app.widget.loadWidgetDataUncached
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Pushes today's habits to a paired watch running the Dayrise Wear OS app (see /wear). */
object WearBridge {
    private const val TAG = "WearBridge"

    suspend fun push(context: Context) {
        try {
            if (!hasWearApi(context)) return
            // Nothing to do without a paired watch; skips the database read on most phones.
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) return
            val snapshot = loadWidgetDataUncached(context).toWear()
            val request = PutDataMapRequest.create(WearPaths.TODAY).apply {
                dataMap.putString(WearPaths.SNAPSHOT_KEY, WearJson.encodeToString(WearSnapshot.serializer(), snapshot))
                // Identical payloads don't fire DATA_CHANGED, so a stamp makes "refresh" requests always answer.
                dataMap.putLong("at", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Couldn't push today to the watch", e)
        }
    }

    private fun hasWearApi(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
}

private fun WidgetData.toWear(): WearSnapshot = WearSnapshot(
    epochDay = today.toEpochDay(),
    done = done,
    total = total,
    progress = progress,
    perfectStreak = perfectStreak,
    habits = habits.map { row ->
        val h = row.habit
        WearHabit(
            id = h.id,
            name = h.name,
            icon = h.icon,
            color = HabitColors.of(h.colorIndex).toArgb(),
            type = h.type.name,
            done = row.done,
            fraction = row.fraction,
            amount = when (h.type) {
                HabitType.CHECK -> ""
                HabitType.COUNT -> "${formatValue(row.value)} / ${amountLabel(h.goal, h.unit.ifBlank { "times" })}"
                HabitType.TIMER -> "${formatDuration(row.value)} / ${formatDuration(h.goal)}"
            },
            streak = row.streak,
            streakUnit = row.streakUnit,
        )
    },
)
