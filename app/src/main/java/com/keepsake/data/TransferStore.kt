package com.keepsake.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The latest edit waiting for one watch. Only one is kept per watch: a newer
 * edit replaces the older one, so two quick edits end on the newest revision.
 */
data class PendingTransfer(
    val watchId: String,
    val watchName: String,
    val faceId: String,
    val faceName: String,
    val revision: Long,
    val payloadJson: String,
    val retries: Int = 0,
    val queuedAt: Long = System.currentTimeMillis(),
) {
    fun payload(): FacePayload? = runCatching { FacePayload.fromJson(JSONObject(payloadJson)) }.getOrNull()
}

/** The last transfer the watch confirmed, for the connection line on screen. */
data class TransferReceipt(
    val watchId: String,
    val watchName: String,
    val faceId: String,
    val faceName: String,
    val revision: Long,
    val savedAt: Long,
    val active: Boolean? = null,
    val deletedAt: Long? = null,
)

/**
 * Transfer state that has to survive the app closing: one pending edit per watch
 * (with the encoded photo, so the source folder is not needed again) and the
 * last confirmed receipt per watch. Stored beside keepsake.json in app storage.
 */
class TransferStore(
    context: Context,
    private val fileName: String = "keepsake-transfer.json",
) {
    private val appContext = context.applicationContext

    var pending by mutableStateOf<List<PendingTransfer>>(emptyList())
        private set

    var receipts by mutableStateOf<List<TransferReceipt>>(emptyList())
        private set

    init {
        load()
    }

    fun pendingFor(faceId: String): PendingTransfer? =
        pending.firstOrNull { it.faceId == faceId }

    fun latestReceipt(): TransferReceipt? =
        receipts.maxByOrNull { it.savedAt }

    fun receiptFor(faceId: String): TransferReceipt? =
        receipts.filter { it.faceId == faceId }.maxByOrNull { it.savedAt }

    /** Queues the newest edit for [watchId], replacing any older one there. */
    fun queue(face: Face, watchId: String, watchName: String, payload: FacePayload): PendingTransfer =
        queuePayload(face.id, face.name, watchId, watchName, payload)

    /** Queues the newest edit by id, for a retry whose face is already stored. */
    fun queuePayload(
        faceId: String,
        faceName: String,
        watchId: String,
        watchName: String,
        payload: FacePayload,
    ): PendingTransfer {
        val entry = PendingTransfer(
            watchId = watchId,
            watchName = watchName,
            faceId = faceId,
            faceName = faceName,
            revision = payload.revision,
            payloadJson = payload.toJson().toString(),
        )
        pending = pending.filterNot { it.watchId == watchId } + entry
        persist()
        return entry
    }

    fun update(entry: PendingTransfer) {
        pending = pending.map { if (it.watchId == entry.watchId) entry else it }
        persist()
    }

    fun removePending(watchId: String) {
        pending = pending.filterNot { it.watchId == watchId }
        persist()
    }

    fun cancel(watchId: String) {
        removePending(watchId)
    }

    fun recordSaved(
        watchId: String,
        watchName: String,
        face: Face,
        revision: Long,
        active: Boolean?,
    ) = recordSaved(watchId, watchName, face.id, face.name, revision, active)

    fun recordSaved(
        watchId: String,
        watchName: String,
        faceId: String,
        faceName: String,
        revision: Long,
        active: Boolean?,
    ) {
        val receipt = TransferReceipt(
            watchId = watchId,
            watchName = watchName,
            faceId = faceId,
            faceName = faceName,
            revision = revision,
            savedAt = System.currentTimeMillis(),
            active = active,
        )
        receipts = receipts.filterNot { it.watchId == watchId } + receipt
        pending = pending.filterNot { it.watchId == watchId }
        persist()
    }

    fun recordDeleted(watchId: String, watchName: String, revision: Long) {
        val old = receipts.firstOrNull { it.watchId == watchId }
        val receipt = TransferReceipt(
            watchId = watchId,
            watchName = watchName,
            faceId = old?.faceId.orEmpty(),
            faceName = old?.faceName.orEmpty(),
            revision = revision,
            savedAt = System.currentTimeMillis(),
            active = false,
            deletedAt = System.currentTimeMillis(),
        )
        receipts = receipts.filterNot { it.watchId == watchId } + receipt
        persist()
    }

    private fun file(): File = File(appContext.filesDir, fileName)

    private fun persist() {
        runCatching {
            val root = JSONObject()
            root.put("pending", JSONArray(pending.map { entry ->
                JSONObject()
                    .put("watchId", entry.watchId)
                    .put("watchName", entry.watchName)
                    .put("faceId", entry.faceId)
                    .put("faceName", entry.faceName)
                    .put("revision", entry.revision)
                    .put("payload", entry.payloadJson)
                    .put("retries", entry.retries)
                    .put("queuedAt", entry.queuedAt)
            }))
            root.put("receipts", JSONArray(receipts.map { entry ->
                JSONObject()
                    .put("watchId", entry.watchId)
                    .put("watchName", entry.watchName)
                    .put("faceId", entry.faceId)
                    .put("faceName", entry.faceName)
                    .put("revision", entry.revision)
                    .put("savedAt", entry.savedAt)
                    .put("active", entry.active ?: JSONObject.NULL)
                    .put("deletedAt", entry.deletedAt ?: JSONObject.NULL)
            }))
            file().writeText(root.toString())
        }
    }

    private fun load() {
        runCatching {
            val source = file().takeIf { it.exists() } ?: return
            val root = JSONObject(source.readText())
            pending = root.optJSONArray("pending")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    runCatching {
                        val item = array.getJSONObject(index)
                        PendingTransfer(
                            watchId = item.getString("watchId"),
                            watchName = item.getString("watchName"),
                            faceId = item.getString("faceId"),
                            faceName = item.getString("faceName"),
                            revision = item.getLong("revision"),
                            payloadJson = item.getString("payload"),
                            retries = item.optInt("retries", 0),
                            queuedAt = item.optLong("queuedAt", 0L),
                        )
                    }.getOrNull()
                }
            }.orEmpty()
            receipts = root.optJSONArray("receipts")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    runCatching {
                        val item = array.getJSONObject(index)
                        TransferReceipt(
                            watchId = item.getString("watchId"),
                            watchName = item.getString("watchName"),
                            faceId = item.optString("faceId"),
                            faceName = item.optString("faceName"),
                            revision = item.getLong("revision"),
                            savedAt = item.getLong("savedAt"),
                            active = if (item.isNull("active")) null else item.optBoolean("active"),
                            deletedAt = if (item.isNull("deletedAt")) null else item.optLong("deletedAt"),
                        )
                    }.getOrNull()
                }
            }.orEmpty()
        }
    }
}
