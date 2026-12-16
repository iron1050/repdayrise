package com.repdayrise.app.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Saves each snapshot the phone pushes, whether or not the app is open, and refreshes the tile. */
class DataListenerService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.type != DataEvent.TYPE_CHANGED || event.dataItem.uri.path != WearPaths.TODAY) continue
            val json = DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WearPaths.SNAPSHOT_KEY) ?: continue
            TodayStore.save(applicationContext, json)
        }
    }
}
