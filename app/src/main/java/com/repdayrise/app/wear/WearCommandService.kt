package com.repdayrise.app.wear

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.repdayrise.app.container
import com.repdayrise.app.widget.quickLog
import kotlinx.coroutines.launch

/** Handles taps and refresh requests sent from the watch app. */
class WearCommandService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val container = applicationContext.container
        when (event.path) {
            WearPaths.LOG -> {
                val id = event.data.decodeToString().toLongOrNull() ?: return
                // The repository listener pushes the new snapshot back to the watch.
                container.appScope.launch { quickLog(applicationContext, id) }
            }
            WearPaths.REFRESH -> container.appScope.launch { WearBridge.push(applicationContext) }
            else -> Log.w("WearCommand", "Unknown path ${event.path}")
        }
    }
}
