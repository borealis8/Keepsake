package com.keepsake.wear

import android.graphics.BitmapFactory
import android.os.Build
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
import org.json.JSONObject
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
                autoLeanLowBattery = map.getBoolean("autoLeanLowBattery", false),
            )
            val asset = map.getAsset("photo")

            // A queued event can land after onDestroy shuts the executor down.
            if (io.isShutdown) return@forEach
            runCatching { io.execute { handleFace(config, asset) } }
        }
    }

    private fun handleFace(config: FaceConfig, asset: Asset?) {
        val context = applicationContext
        // Finish any interrupted write first, so a retry starts from the last usable face.
        FaceCache.recoverIfNeeded(context)
        val files = FaceCache.files(context)
        val previous = FaceCache.readConfig(context)
        val storedRevision = if (previous.revision > 0L) previous.revision else previous.updatedAt
        val configExists = FaceCache.configFile(context).exists()
        val photo = FaceCache.photoFile(context)
        val revision = config.revision
        val photoMatches = asset == null || previous.photoHash == config.photoHash

        when (
            revisionDecision(
                storedRevision = storedRevision,
                incomingRevision = revision,
                hasConfig = configExists,
                hasPhoto = photo.length() > 0L,
                photoMatches = photoMatches,
            )
        ) {
            RevisionDecision.Stale -> {
                Log.i(TAG, "Ignored stale revision $revision (stored $storedRevision)")
                publishAck(revision, saved = false, deleted = false, error = "stale revision")
                return
            }
            RevisionDecision.Duplicate -> {
                Log.i(TAG, "Duplicate revision $revision; ack only")
                publishAck(revision, saved = true, deleted = false, error = "")
                return
            }
            RevisionDecision.Accept -> Unit
        }

        // Stage and decode the whole incoming image before it can touch the live
        // face. A truncated or corrupt transfer leaves the working dial alone.
        if (asset != null) {
            val staging = FaceCache.stagingPhotoFile(context)
            try {
                staging.delete()
                copyAsset(asset, staging)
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
        }

        val failure: String? = FaceCache.withLock {
            var transactionStarted = false
            try {
                if (!files.begin(revision, config.photoHash)) error("could not back up the current face")
                transactionStarted = true
                if (asset != null && !files.commitPhoto()) error("could not replace the photo")
                if (!files.writeConfig(FaceCache.encodeConfig(config))) error("could not write the face settings")
                files.finish()
                null
            } catch (error: Throwable) {
                // Roll back to the backup so the files cannot disagree; if the
                // process dies before this runs, the journal restores it next start.
                if (transactionStarted) files.recover()
                FaceCache.recoverIfNeeded(context)
                Log.w(TAG, "Face save failed: ${error.message}")
                error.message ?: "save failed"
            }
        }
        // No restart, ever: ending this process is what dropped the wallpaper and
        // left the dial frozen on its last frame until the screen was cycled. The
        // running face re-reads the config on the next frame and sets its own draw
        // rate.
        FaceRefresh.notifyChanged()
        if (failure == null) {
            val lanesChanged = previous.complications != config.complications
            val pinsChanged = previous.pins != config.pins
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
        } else {
            publishAck(revision, saved = false, deleted = false, error = failure)
        }
    }

    private fun handleDelete(revision: Long) {
        val context = applicationContext
        FaceCache.recoverIfNeeded(context)
        val files = FaceCache.files(context)
        val previous = FaceCache.readConfig(context)
        val storedRevision = if (previous.revision > 0L) previous.revision else previous.updatedAt
        // A delayed delete must not erase a newer save or lower the stored revision.
        if (FaceCache.configFile(context).exists() && revision < storedRevision) {
            Log.i(TAG, "Ignored stale delete revision $revision (stored $storedRevision)")
            publishAck(revision, saved = false, deleted = false, error = "stale revision")
            return
        }
        val failure: String? = FaceCache.withLock {
            var transactionStarted = false
            try {
                if (!files.begin(revision)) error("could not back up the current face")
                transactionStarted = true
                val config = previous.copy(
                    photoHash = "",
                    revision = revision,
                    updatedAt = revision,
                )
                if (!files.writeConfig(FaceCache.encodeConfig(config))) error("could not write the face settings")
                if (files.photo.exists() && !files.photo.delete()) error("could not delete the photo")
                // The previous copies are removed only after the delete is committed.
                files.removePrevious()
                files.finish()
                null
            } catch (error: Throwable) {
                if (transactionStarted) files.recover()
                FaceCache.recoverIfNeeded(context)
                Log.w(TAG, "Delete failed", error)
                error.message ?: "delete failed"
            }
        }
        FaceRefresh.notifyChanged()
        if (failure == null) {
            Log.i(TAG, "Watch copy deleted at rev=$revision")
            publishAck(revision, saved = false, deleted = true, error = "")
        } else {
            publishAck(revision, saved = false, deleted = false, error = failure)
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
            // Additive fields only: older phones ignore them and older watches omit
            // them, so the existing face, photo-hash, report and ack paths stay usable.
            dataMap.putInt("protocol", WATCH_PROTOCOL)
            dataMap.putBoolean("autoLean", true)
            dataMap.putString("watchVersion", versionName())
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
            CAPS_QUERY -> runCatching { io.execute { answerCapabilities(event.sourceNodeId) } }
        }
    }

    private fun answerPhotoQuery(phoneNodeId: String) {
        val context = applicationContext
        FaceCache.recoverIfNeeded(context)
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

    /** Versioned feature check; the old paths stay untouched for older installs. */
    private fun answerCapabilities(phoneNodeId: String) {
        val context = applicationContext
        val body = JSONObject()
            .put("protocol", WATCH_PROTOCOL)
            .put("autoLean", true)
            .put("canvasFace", true)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("version", versionName())
            .toString()
        Tasks.await(
            Wearable.getMessageClient(context)
                .sendMessage(phoneNodeId, CAPS_QUERY, body.toByteArray(Charsets.UTF_8)),
            10,
            TimeUnit.SECONDS,
        )
        Log.i(TAG, "Capabilities answered: protocol=$WATCH_PROTOCOL")
    }

    private fun versionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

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

        /** Versioned capability query, kept off the legacy paths. */
        const val CAPS_QUERY = "/keepsake/v2/caps"
        const val WATCH_PROTOCOL = 2
    }
}
