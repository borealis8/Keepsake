package com.keepsake.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The latest edit waiting for one watch. A newer edit replaces the older one for
 * that watch, so two quick edits end on the newest revision while each watch
 * keeps its own queued edit across app restarts.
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

/** One plain-language event in the on-device transfer log, safe to share. */
data class DiagnosticEvent(
    val at: Long,
    val kind: String,
    val message: String,
    val faceName: String = "",
    val revision: Long = 0L,
) {
    fun line(): String = buildString {
        append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(at)))
        append(" [").append(kind).append("] ").append(message)
        if (revision > 0L) append(" (rev ").append(revision).append(')')
    }
}

/**
 * Transfer state that has to survive the app closing: the latest pending edit
 * per watch (with the encoded photo, so the source folder is not needed again),
 * the last confirmed receipt, adaptive photo-quality state and a small on-device
 * diagnostic log. Stored beside keepsake.json in app storage.
 */
class TransferStore(
    context: Context,
    private val fileName: String = "keepsake-transfer.json",
) {
    private val appContext = context.applicationContext
    private val queue = PendingQueue()

    /** The newest queued edit across watches, kept for the single-card screens. */
    var pending by mutableStateOf<PendingTransfer?>(null)
        private set

    /** All queued edits, newest revision first; one per watch. */
    var pendingQueue by mutableStateOf<List<PendingTransfer>>(emptyList())
        private set

    var receipt by mutableStateOf<TransferReceipt?>(null)
        private set

    var adaptive by mutableStateOf(AdaptiveTransferState())
        private set

    var diagnostics by mutableStateOf<List<DiagnosticEvent>>(emptyList())
        private set

    init {
        load()
    }

    fun pendingFor(faceId: String): PendingTransfer? =
        pendingQueue.filter { it.faceId == faceId }.maxByOrNull { it.revision }

    /**
     * Queues the newest edit for a watch, replacing an older pending edit for
     * that watch. An older revision can never replace a newer queued edit, and
     * re-queuing an identical entry is a no-op so automatic retries do not churn
     * state.
     */
    fun queuePayload(
        faceId: String,
        faceName: String,
        watchName: String,
        payload: FacePayload,
    ): PendingTransfer {
        val entry = PendingTransfer(
            watchName = watchName.ifBlank { "your watch" },
            faceId = faceId,
            faceName = faceName,
            revision = payload.revision,
            payloadJson = payload.toJson().toString(),
        )
        val before = queue.entries()
        val stored = queue.queue(entry)
        if (queue.entries() != before) {
            syncPending()
            persist()
        }
        return stored
    }

    /** Drops a pending edit the watch rejected as stale or the app removed. */
    fun removePending(revision: Long) {
        if (queue.remove(revision)) {
            syncPending()
            persist()
        }
    }

    /** Cancels one face's queued edit, or every queued edit when [faceId] is null. */
    fun cancel(faceId: String? = null) {
        if (queue.clear(faceId)) {
            syncPending()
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
        // A late receipt for an older revision must never replace the newer
        // confirmed design, and must never mark a newer queued edit as active.
        val previous = receipt
        if (isLateReceipt(previous?.revision, revision)) return
        receipt = TransferReceipt(
            watchName = watchName,
            faceId = faceId,
            faceName = faceName,
            revision = revision,
            savedAt = System.currentTimeMillis(),
            active = active,
        )
        // A save clears every queued edit it answers, but never a newer one.
        if (queue.clearUpTo(revision)) syncPending()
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
        // A confirmed delete drops queued edits, so Retry cannot put the photo back.
        queue.clearAll()
        syncPending()
        persist()
    }

    /** Stores adaptive photo-quality state and logs any change of profile. */
    fun updateAdaptive(next: AdaptiveTransferState) {
        val previous = adaptive
        adaptive = next
        persist()
        if (next.profileIndex != previous.profileIndex || next.lastDecision != previous.lastDecision) {
            log("adaptive", next.lastDecision)
        }
    }

    /** Adds one line to the bounded on-device diagnostic log. */
    fun log(
        kind: String,
        message: String,
        faceName: String = "",
        revision: Long = 0L,
    ) {
        val event = DiagnosticEvent(
            at = System.currentTimeMillis(),
            kind = kind,
            message = message.take(240),
            faceName = faceName.take(80),
            revision = revision,
        )
        diagnostics = (diagnostics + event).takeLast(MAX_DIAGNOSTICS)
        persist()
    }

    fun clearDiagnostics() {
        if (diagnostics.isEmpty()) return
        diagnostics = emptyList()
        persist()
    }

    /** Plain-text diagnostic report for sharing; carries no photos or folder paths. */
    fun exportDiagnostics(): String = buildString {
        appendLine("Keepsake transfer diagnostics")
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("Adaptive profile: ${adaptive.profile.label}")
        appendLine("Adaptive decision: ${adaptive.lastDecision}")
        appendLine(
            "Adaptive counters: pressure=${adaptive.pressure} healthy=${adaptive.healthy} " +
                "lastRecoveryMs=${adaptive.lastRecoveryMs ?: "none"}",
        )
        appendLine("Queued edits: ${pendingQueue.size}")
        pendingQueue.forEach { entry ->
            appendLine("  - ${entry.faceName} rev=${entry.revision} for ${entry.watchName}")
        }
        val confirmed = receipt
        if (confirmed == null) {
            appendLine("Last receipt: none")
        } else {
            val verb = if (confirmed.deletedAt != null) "deleted" else "saved"
            appendLine(
                "Last receipt: $verb rev=${confirmed.revision} face=${confirmed.faceName} " +
                    "watch=${confirmed.watchName} active=${confirmed.active}",
            )
        }
        appendLine("Events (newest last):")
        diagnostics.takeLast(MAX_DIAGNOSTICS).forEach { event ->
            append("  ").appendLine(event.line())
        }
    }

    private fun syncPending() {
        pendingQueue = queue.entries()
        pending = pendingQueue.firstOrNull()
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

    private fun encodeAdaptive(state: AdaptiveTransferState): JSONObject = JSONObject()
        .put("profileIndex", state.profileIndex)
        .put("pressure", state.pressure)
        .put("healthy", state.healthy)
        .put("lastChangeAt", state.lastChangeAt)
        .put("lastDegradedAt", state.lastDegradedAt)
        .put("lastRecoveryMs", state.lastRecoveryMs ?: JSONObject.NULL)
        .put("lastDecision", state.lastDecision)

    private fun decodeAdaptive(item: JSONObject): AdaptiveTransferState = AdaptiveTransferState(
        profileIndex = item.optInt("profileIndex", 0)
            .coerceIn(0, TransferProfile.entries.lastIndex),
        pressure = item.optInt("pressure", 0).coerceAtLeast(0),
        healthy = item.optInt("healthy", 0).coerceAtLeast(0),
        lastChangeAt = item.optLong("lastChangeAt", 0L),
        lastDegradedAt = item.optLong("lastDegradedAt", 0L),
        lastRecoveryMs = if (item.isNull("lastRecoveryMs")) null else item.optLong("lastRecoveryMs"),
        lastDecision = item.optString("lastDecision", "Standard photo quality"),
    )

    private fun encodeDiagnostic(event: DiagnosticEvent): JSONObject = JSONObject()
        .put("at", event.at)
        .put("kind", event.kind)
        .put("message", event.message)
        .put("faceName", event.faceName)
        .put("revision", event.revision)

    private fun decodeDiagnostic(item: JSONObject): DiagnosticEvent? = runCatching {
        DiagnosticEvent(
            at = item.getLong("at"),
            kind = item.optString("kind", "event"),
            message = item.optString("message"),
            faceName = item.optString("faceName"),
            revision = item.optLong("revision", 0L),
        )
    }.getOrNull()

    private fun persist() {
        runCatching {
            val root = JSONObject()
            // Keep the single "pending" key for older builds and write the
            // per-watch queue beside it for this version.
            root.put("pending", pending?.let(::encodePending) ?: JSONObject.NULL)
            root.put("pendings", JSONArray(pendingQueue.map(::encodePending)))
            root.put("receipt", receipt?.let(::encodeReceipt) ?: JSONObject.NULL)
            root.put("adaptive", encodeAdaptive(adaptive))
            root.put("diagnostics", JSONArray(diagnostics.takeLast(MAX_DIAGNOSTICS).map(::encodeDiagnostic)))
            file().writeText(root.toString())
        }
    }

    private fun load() {
        runCatching {
            val source = file().takeIf { it.exists() } ?: return
            val root = JSONObject(source.readText())
            val loaded = root.optJSONArray("pendings")?.let { array ->
                (0 until array.length())
                    .mapNotNull { index -> array.optJSONObject(index)?.let(::decodePending) }
            } ?: (
                root.optJSONObject("pending")?.let(::decodePending)?.let(::listOf)
                    ?: root.optJSONArray("pending")?.let { array ->
                        (0 until array.length())
                            .mapNotNull { index -> array.optJSONObject(index)?.let(::decodePending) }
                            .lastOrNull()
                            ?.let(::listOf)
                    }
                    ?: emptyList()
                )
            queue.restore(loaded)
            syncPending()
            receipt = root.optJSONObject("receipt")?.let(::decodeReceipt)
                ?: root.optJSONArray("receipts")?.let { array ->
                    (0 until array.length())
                        .mapNotNull { index -> array.optJSONObject(index)?.let(::decodeReceipt) }
                        .maxByOrNull { it.savedAt }
                }
            adaptive = root.optJSONObject("adaptive")?.let(::decodeAdaptive) ?: AdaptiveTransferState()
            diagnostics = root.optJSONArray("diagnostics")?.let { array ->
                (0 until array.length())
                    .mapNotNull { index -> array.optJSONObject(index)?.let(::decodeDiagnostic) }
                    .takeLast(MAX_DIAGNOSTICS)
            } ?: emptyList()
        }
    }

    companion object {
        const val MAX_DIAGNOSTICS = 40
    }
}
