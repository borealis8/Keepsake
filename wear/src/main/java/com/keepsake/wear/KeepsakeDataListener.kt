package com.keepsake.wear

import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Receives the flattened photo and the face settings the phone pushes, and keeps
 * them in app storage so the watch face renders offline.
 */
class KeepsakeDataListener : WearableListenerService() {

    // Copying the photo off the main thread: an incoming asset can be large enough
    // that blocking the main thread here would get the service killed.
    private val io = Executors.newSingleThreadExecutor()

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            val item = event.dataItem
            if (item.uri.path != FaceCache.PATH) return@forEach

            val map = DataMapItem.fromDataItem(item).dataMap
            val config = FaceConfig(
                name = map.getString("name") ?: "Keepsake",
                handColor = map.getInt("handColor", FaceConfig.DEFAULT_HAND_COLOR),
                complication = map.getString("complication") ?: "Date",
                dimAmbient = map.getBoolean("dimAmbient", true),
                minuteResolution = map.getBoolean("minuteResolution", true),
                flatAmbient = map.getBoolean("flatAmbient", false),
                updatedAt = map.getLong("updatedAt", System.currentTimeMillis()),
            )
            val asset = map.getAsset("photo")

            // A queued event can land after onDestroy shuts the executor down.
            if (io.isShutdown) return@forEach
            runCatching {
                io.execute {
                    runCatching {
                        FaceCache.writeConfig(applicationContext, config)
                        if (asset != null) {
                            copyAsset(asset)
                        }
                    }
                }
            }
        }
    }

    private fun copyAsset(asset: com.google.android.gms.wearable.Asset) {
        val response = Tasks.await(
            Wearable.getDataClient(applicationContext).getFdForAsset(asset),
            30,
            TimeUnit.SECONDS,
        )
        response.inputStream.use { input ->
            FileOutputStream(FaceCache.photoFile(applicationContext)).use { output ->
                input.copyTo(output)
            }
        }
    }
}
