package com.keepsake.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.FileOutputStream

/**
 * Receives the flattened photo and the face settings the phone pushes, and keeps
 * them in app storage so the watch face renders offline.
 */
class KeepsakeDataListener : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            val item = event.dataItem ?: return@forEach
            if (item.uri.path != FaceCache.PATH) return@forEach

            val map = DataMapItem.fromDataItem(item).dataMap
            FaceCache.writeConfig(
                this,
                FaceConfig(
                    name = map.getString("name") ?: "Keepsake",
                    handColor = map.getInt("handColor", FaceConfig.DEFAULT_HAND_COLOR),
                    complication = map.getString("complication") ?: "Date",
                    dimAmbient = map.getBoolean("dimAmbient", true),
                    minuteResolution = map.getBoolean("minuteResolution", true),
                    flatAmbient = map.getBoolean("flatAmbient", false),
                    updatedAt = map.getLong("updatedAt", System.currentTimeMillis()),
                ),
            )

            val asset = map.getAsset("photo") ?: return@forEach
            Wearable.getDataClient(this).getFdForAsset(asset)
                .addOnSuccessListener { response ->
                    val stream = response.inputStream ?: return@addOnSuccessListener
                    stream.use { input ->
                        FileOutputStream(FaceCache.photoFile(this)).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
        }
    }
}
