package com.keepsake.wear

import android.graphics.BitmapFactory
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Receives the flattened photo and the face settings the phone pushes, and keeps
 * them in app storage so the watch face renders offline.
 *
 * Reliable transfers live here: the photo is staged in temporary storage and
 * decoded before it replaces the dial, the previous photo is kept for rollback,
 * an older revision is ignored (save or delete), a duplicate delivery is
 * answered without a rewrite, and every save or delete is confirmed back to
 * the phone with an ack.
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
            val path = item.uri.path
            if (path != FaceCache.PATH && path != FaceCache.DELETE_PATH) return@forEach
            val map = DataMapItem.fromDataItem(item).dataMap

            if (path == FaceCache.DELETE_PATH) {
                val revision = map.getLong("revision", map.getLong("at", System.currentTimeMillis()))
                if (io.isShutdown) return@forEach
                runCatching { io.execute { handleDelete(revision) } }
                return@forEach
            }

            val revision = map.getLong("revision", map.getLong("updatedAt", System.currentTimeMillis()))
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
                pins = map.getString("lanePins")
                    ?.take(FaceConfig.SLOT_COUNT)
                    ?.map { it == '1' }
                    .orEmpty(),
                dimAmbient = map.getBoolean("dimAmbient", true),
                minuteResolution = map.getBoolean("minuteResolution", true),
                layout = map.getString("layout") ?: FaceConfig.LAYOUT_FULL_BLEED,
                flatAmbient = map.getBoolean("flatAmbient", false),
                updatedAt = revision,
                photoHash = map.getString("photoHash").orEmpty(),
                secondsStyle = map.getString("secondsStyle") ?: FaceConfig.SECONDS_RING,
                revision = revision,
                shade = map.getFloat("shade", 0f).coerceIn(0f, 0.85f),
                clockY = map.getFloat("clockY", 0.36f).coerceIn(0.15f, 0.5f),
            )
            val asset = map.getAsset("photo")

            // A queued event can land after onDestroy shuts the executor down.
            if (io.isShutdown) return@forEach
            runCatching { io.execute { handleFace(config, asset) } }
        }
    }

    private fun handleFace(config: FaceConfig, asset: Asset?) {
        val context = applicationContext
        val previous = FaceCache.readConfig(context)
        val storedRevision = if (previous.revision > 0L) previous.revision else previous.updatedAt
        val configExists = FaceCache.configFile(context).exists()
        val revision = config.revision

        // An older revision than the one already saved is a stale receipt: ignore
        // it and say so, without touching the dial or its photo.
        if (configExists && revision < storedRevision) {
            Log.i(TAG, "Ignored stale revision $revision (stored $storedRevision)")
            publishAck(revision, saved = false, deleted = false, error = "stale revision")
            return
        }

        val photo = FaceCache.photoFile(context)
        // The same revision arriving twice: answer as saved, change nothing.
        if (configExists && revision == storedRevision && photo.length() > 0L &&
            (asset == null || previous.photoHash == config.photoHash)
        ) {
            Log.i(TAG, "Duplicate revision $revision; ack only")
            publishAck(revision, saved = true, deleted = false, error = "")
            return
        }

        var replacedPhoto = false
        try {
            if (asset != null) {
                val staging = FaceCache.stagingPhotoFile(context)
                try {
                    staging.delete()
                    copyAsset(asset, staging)
                    // Decode the whole staged image before it can replace the dial:
                    // a truncated or corrupt transfer leaves the working face alone.
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(staging.absolutePath, bounds)
                    val decoded = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        BitmapFactory.decodeFile(staging.absolutePath)
                    } else {
                        null
                    }
                    if (decoded == null) error("bad image")
                    decoded.recycle()
                } catch (error: Throwable) {
                    staging.delete()
                    Log.w(TAG, "Incoming photo rejected: ${error.message}")
                    publishAck(revision, saved = false, deleted = false, error = "image could not be decoded")
                    return
                }
                if (photo.exists()) {
                    photo.copyTo(FaceCache.previousPhotoFile(context), overwrite = true)
                }
                if (!staging.renameTo(photo)) {
                    staging.copyTo(photo, overwrite = true)
                    staging.delete()
                }
                replacedPhoto = true
            }

            val lanesChanged = previous.complications != config.complications
            val pinsChanged = previous.pins != config.pins
            FaceCache.writeConfig(context, config)
            // No restart, ever: ending this process is what dropped the wallpaper and
            // left the dial frozen on its last frame until the screen was cycled. The
            // running face re-reads the config on the next frame and sets its own draw
            // rate.
            FaceRefresh.notifyChanged()
            Log.i(
                TAG,
                "Face updated: rev=$revision ${config.name}, " +
                    "${photo.length()} bytes, " +
                    "photo ${if (asset != null) "staged and validated" else "unchanged"}, " +
                    "lanes ${if (lanesChanged) "changed" else "same"}, " +
                    "pins ${if (pinsChanged) "changed" else "same"}, " +
                    "ticks=${if (config.minuteResolution) "minute" else "second"}",
            )
            publishAck(revision, saved = true, deleted = false, error = "")
        } catch (error: Throwable) {
            // Put the old photo back so the file and face.json cannot disagree.
            if (replacedPhoto) {
                runCatching {
                    val old = FaceCache.previousPhotoFile(context)
                    if (old.exists()) old.copyTo(photo, overwrite = true) else photo.delete()
                }
            }
            Log.w(TAG, "Face save failed: ${error.message}")
            publishAck(revision, saved = false, deleted = false, error = error.message ?: "save failed")
        }
    }

    private fun handleDelete(revision: Long) {
        val context = applicationContext
        val previous = FaceCache.readConfig(context)
        val storedRevision = if (previous.revision > 0L) previous.revision else previous.updatedAt
        // A delayed delete must not erase a newer save or lower the stored revision.
        if (FaceCache.configFile(context).exists() && revision < storedRevision) {
            Log.i(TAG, "Ignored stale delete revision $revision (stored $storedRevision)")
            publishAck(revision, saved = false, deleted = false, error = "stale revision")
            return
        }
        runCatching {
            FaceCache.photoFile(context).delete()
            FaceCache.previousPhotoFile(context).delete()
            FaceCache.stagingPhotoFile(context).delete()
            val config = FaceCache.readConfig(context).copy(
                photoHash = "",
                revision = revision,
                updatedAt = revision,
            )
            FaceCache.writeConfig(context, config)
            FaceRefresh.notifyChanged()
            Log.i(TAG, "Watch copy deleted at rev=$revision")
            publishAck(revision, saved = false, deleted = true, error = "")
        }.onFailure { error ->
            Log.w(TAG, "Delete failed", error)
            publishAck(revision, saved = false, deleted = false, error = error.message ?: "delete failed")
        }
    }

    /** Confirms a save or delete to the phone over the data layer. */
    private fun publishAck(revision: Long, saved: Boolean, deleted: Boolean, error: String) {
        val request = PutDataMapRequest.create(FaceCache.ACK_PATH).apply {
            setUrgent()
            dataMap.putLong("revision", revision)
            dataMap.putBoolean("saved", saved)
            dataMap.putBoolean("deleted", deleted)
            dataMap.putString("error", error)
            dataMap.putLong("at", System.currentTimeMillis())
        }
        runCatching {
            Tasks.await(
                Wearable.getDataClient(applicationContext)
                    .putDataItem(request.asPutDataRequest().setUrgent()),
                10,
                TimeUnit.SECONDS,
            )
            Log.i(TAG, "Ack published: rev=$revision saved=$saved deleted=$deleted")
        }.onFailure { Log.w(TAG, "Ack publish failed", it) }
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

    private fun copyAsset(asset: Asset, target: File) {
        val response = Tasks.await(
            Wearable.getDataClient(applicationContext).getFdForAsset(asset),
            30,
            TimeUnit.SECONDS,
        )
        response.inputStream.use { input ->
            FileOutputStream(target).use { output ->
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
