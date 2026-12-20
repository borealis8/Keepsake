package com.keepsake.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File

/**
 * The latest edit waiting for the watch. Only one is kept: a newer edit
 * replaces the older one, so two quick edits end on the newest revision.
 */
data class PendingTransfer(
    val watchName: String,
    val faceId: String,
    val faceName: String,
    val revision: Long,
    val payloadJson: String,
) {
    fun payload(): FacePayload? = runCatching { FacePayload.fromJson(JSONObject(payloadJson)) }.getOrNull()
}

/** The last transfer the watch confirmed, for the connection line on screen. */
data class TransferReceipt(
    val watchName: String,
    val faceId: String,
    val faceName: String,
    val revision: Long,
    val savedAt: Long,
    val active: Boolean? = null,
    val deletedAt: Long? = null,
)

/**
 * Transfer state that has to survive the app closing: one pending edit (with the
 * encoded photo, so the source folder is not needed again) and the last confirmed
 * receipt. The phone sends to one selected watch, so one slot for each is enough.
 * Stored beside keepsake.json in app storage.
 */
class TransferStore(
    context: Context,
    private val fileName: String = "keepsake-transfer.json",
) {
    private val appContext = context.applicationContext

    var pending by mutableStateOf<PendingTransfer?>(null)
        private set

    var receipt by mutableStateOf<TransferReceipt?>(null)
        private set

    init {
        load()
    }

    fun pendingFor(faceId: String): PendingTransfer? =
        pending?.takeIf { it.faceId == faceId }

    /** Queues the newest edit, replacing any older pending edit. */
    fun queuePayload(
        faceId: String,
        faceName: String,
        watchName: String,
        payload: FacePayload,
    ): PendingTransfer {
        val entry = PendingTransfer(
            watchName = watchName,
            faceId = faceId,
            faceName = faceName,
            revision = payload.revision,
            payloadJson = payload.toJson().toString(),
        )
        pending = entry
        persist()
        return entry
    }

    /** Drops a pending edit the watch rejected as stale. */
    fun removePending(revision: Long) {
        if (pending?.revision == revision) {
            pending = null
            persist()
        }
    }

    fun cancel() {
        if (pending != null) {
            pending = null
            persist()
        }
    }

    fun recordSaved(
        watchName: String,
        faceId: String,
        faceName: String,
        revision: Long,
        active: Boolean?,
    ) {
        receipt = TransferReceipt(
            watchName = watchName,
            faceId = faceId,
            faceName = faceName,
            revision = revision,
            savedAt = System.currentTimeMillis(),
            active = active,
        )
        // A save clears the pending edit it answers, but never a newer one.
        if (pending != null && pending!!.revision <= revision) pending = null
        persist()
    }

    /** Marks the saved revision as drawn once the dial's own report catches up. */
    fun markDrawn(revision: Long) {
        val old = receipt ?: return
        if (old.revision == revision && old.deletedAt == null && old.active != true) {
            receipt = old.copy(active = true)
            persist()
        }
    }

    fun recordDeleted(watchName: String, revision: Long) {
        val old = receipt
        receipt = TransferReceipt(
            watchName = watchName,
            faceId = old?.faceId.orEmpty(),
            faceName = old?.faceName.orEmpty(),
            revision = revision,
            savedAt = System.currentTimeMillis(),
            active = false,
            deletedAt = System.currentTimeMillis(),
        )
        // A confirmed delete drops any queued edit, so Retry cannot put the photo back.
        pending = null
        persist()
    }

    private fun file(): File = File(appContext.filesDir, fileName)

    private fun encodePending(entry: PendingTransfer): JSONObject = JSONObject()
        .put("watchName", entry.watchName)
        .put("faceId", entry.faceId)
        .put("faceName", entry.faceName)
        .put("revision", entry.revision)
        .put("payload", entry.payloadJson)

    private fun decodePending(item: JSONObject): PendingTransfer? = runCatching {
        PendingTransfer(
            watchName = item.optString("watchName").ifBlank { "your watch" },
            faceId = item.getString("faceId"),
            faceName = item.getString("faceName"),
            revision = item.getLong("revision"),
            payloadJson = item.getString("payload"),
        )
    }.getOrNull()

    private fun encodeReceipt(entry: TransferReceipt): JSONObject = JSONObject()
        .put("watchName", entry.watchName)
        .put("faceId", entry.faceId)
        .put("faceName", entry.faceName)
        .put("revision", entry.revision)
        .put("savedAt", entry.savedAt)
        .put("active", entry.active ?: JSONObject.NULL)
        .put("deletedAt", entry.deletedAt ?: JSONObject.NULL)

    private fun decodeReceipt(item: JSONObject): TransferReceipt? = runCatching {
        TransferReceipt(
            watchName = item.optString("watchName").ifBlank { "your watch" },
            faceId = item.optString("faceId"),
            faceName = item.optString("faceName"),
            revision = item.getLong("revision"),
            savedAt = item.getLong("savedAt"),
            active = if (item.isNull("active")) null else item.optBoolean("active"),
            deletedAt = if (item.isNull("deletedAt")) null else item.optLong("deletedAt"),
        )
    }.getOrNull()

    private fun persist() {
        runCatching {
            val root = JSONObject()
            root.put("pending", pending?.let(::encodePending) ?: JSONObject.NULL)
            root.put("receipt", receipt?.let(::encodeReceipt) ?: JSONObject.NULL)
            file().writeText(root.toString())
        }
    }

    private fun load() {
        runCatching {
            val source = file().takeIf { it.exists() } ?: return
            val root = JSONObject(source.readText())
            // Reads the one-slot layout, and the interim 1.0.0 array layout: last
            // pending edit and newest receipt win.
            pending = root.optJSONObject("pending")?.let(::decodePending)
                ?: root.optJSONArray("pending")?.let { array ->
                    (0 until array.length())
                        .mapNotNull { index -> array.optJSONObject(index)?.let(::decodePending) }
                        .lastOrNull()
                }
            receipt = root.optJSONObject("receipt")?.let(::decodeReceipt)
                ?: root.optJSONArray("receipts")?.let { array ->
                    (0 until array.length())
                        .mapNotNull { index -> array.optJSONObject(index)?.let(::decodeReceipt) }
                        .maxByOrNull { it.savedAt }
                }
        }
    }
}
