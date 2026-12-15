package com.keepsake.wear

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Receives the flattened photo and the face settings the phone pushes, and keeps
 * them in app storage so the watch face renders offline. It also answers the
 * phone's question about which photo this watch holds, so a reinstall that wiped
 * the cache cannot leave a settings-only push with no picture.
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
                complications = map.getStringArrayList("complications")
                    // Taken as it arrives, blanks and all: the list is positional,
                    // so a blank is a lane the phone leaves empty. Only a push that
                    // carried no list at all falls back to the single old name.
                    ?: listOfNotNull(map.getString("complication")).ifEmpty {
                        FaceConfig.DEFAULT_COMPLICATIONS
                    },
                // One character per position, '1' for pinned: a DataMap has no
                // boolean array, and positional keeps a pin with its lane. A push
                // with no pins leaves every lane unpinned, which is the wrist's
                // own choice to keep.
                pins = map.getString("lanePins")
                    ?.take(FaceConfig.SLOT_COUNT)
                    ?.map { it == '1' }
                    .orEmpty(),
                dimAmbient = map.getBoolean("dimAmbient", true),
                minuteResolution = map.getBoolean("minuteResolution", true),
                layout = map.getString("layout") ?: FaceConfig.LAYOUT_FULL_BLEED,
                flatAmbient = map.getBoolean("flatAmbient", false),
                updatedAt = map.getLong("updatedAt", System.currentTimeMillis()),
                photoHash = map.getString("photoHash").orEmpty(),
                secondsStyle = map.getString("secondsStyle") ?: FaceConfig.SECONDS_RING,
            )
            val asset = map.getAsset("photo")

            // A queued event can land after onDestroy shuts the executor down.
            if (io.isShutdown) return@forEach
            runCatching {
                io.execute {
                    runCatching {
                        val previous = FaceCache.readConfig(applicationContext)
                        val lanesChanged = previous.complications != config.complications
                        // Pins only take effect when the face rebuilds its slots,
                        // so they are logged apart from the lane names.
                        val pinsChanged = previous.pins != config.pins
                        FaceCache.writeConfig(applicationContext, config)
                        if (asset != null) {
                            copyAsset(asset)
                        }
                        // No restart, ever: ending this process is what dropped the
                        // wallpaper and left the dial frozen on its last frame until
                        // the screen was cycled. The running face re-reads the config
                        // on the next frame and sets its own draw rate, so a move
                        // between minute and second resolution — or between a ring and
                        // a hand — lands in place.
                        FaceRefresh.notifyChanged()
                        Log.i(
                            TAG,
                            "Face updated: ${config.name}, " +
                                "${FaceCache.photoFile(applicationContext).length()} bytes, " +
                                "photo ${if (asset != null) "received" else "unchanged"}, " +
                                "lanes ${if (lanesChanged) "changed" else "same"}, " +
                                "pins ${if (pinsChanged) "changed" else "same"}, " +
                                "ticks=${if (config.minuteResolution) "minute" else "second"}, " +
                                "seconds=${config.secondsStyle}",
                        )
                    }
                }
            }
        }
    }

    /**
     * The phone asks what photo this watch holds before deciding whether to send
     * one. A fresh install has neither face.png nor face.json, so it answers
     * empty and the phone sends the frame.
     */
    override fun onMessageReceived(event: MessageEvent) {
        if (io.isShutdown) return
        when (event.path) {
            PHOTO_QUERY -> runCatching { io.execute { answerPhotoQuery(event.sourceNodeId) } }
            REPORT_QUERY -> runCatching { io.execute { answerReport(event.sourceNodeId) } }
        }
    }

    private fun answerPhotoQuery(phoneNodeId: String) {
        val context = applicationContext
        val held = if (FaceCache.photoFile(context).length() > 0L) {
            FaceCache.readConfig(context).photoHash
        } else {
            ""
        }
        Tasks.await(
            Wearable.getMessageClient(context)
                .sendMessage(phoneNodeId, PHOTO_QUERY, held.toByteArray(Charsets.UTF_8)),
            10,
            TimeUnit.SECONDS,
        )
        Log.i(TAG, "Photo query answered: ${if (held.isEmpty()) "none held" else "held"}")
    }

    /**
     * The phone asks what the dial is actually showing. The answer is the file the
     * running face wrote on its last draw, so a lane whose provider has nothing to
     * say reads as empty instead of leaving the phone to guess.
     */
    private fun answerReport(phoneNodeId: String) {
        val context = applicationContext
        val report = FaceCache.reportFile(context)
        val body = if (report.exists()) {
            runCatching { report.readText() }.getOrDefault("{}")
        } else {
            "{}"
        }
        Tasks.await(
            Wearable.getMessageClient(context)
                .sendMessage(phoneNodeId, REPORT_QUERY, body.toByteArray(Charsets.UTF_8)),
            10,
            TimeUnit.SECONDS,
        )
        Log.i(TAG, "Face report answered: ${body.length} bytes")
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

    private companion object {
        const val TAG = "KeepsakeSync"

        /** Asked by the phone before a push; answered with the held photo hash. */
        const val PHOTO_QUERY = "/keepsake/photo-hash"

        /** Asked after a push; answered with what the dial is showing. */
        const val REPORT_QUERY = "/keepsake/report"


    }
}
