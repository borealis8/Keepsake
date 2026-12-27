package com.keepsake.ui

import android.content.Context
import com.keepsake.data.Face
import com.keepsake.data.FacePayload
import com.keepsake.data.PendingTransfer
import com.keepsake.data.SyncResult
import com.keepsake.data.TransferSignal
import com.keepsake.data.TransferStore
import com.keepsake.data.WatchReport
import com.keepsake.data.WearSync
import com.keepsake.data.observeTransfer
import com.keepsake.data.sendWithDeadline
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The result of one attempt to move a face to the watch. */
sealed interface TransferOutcome {
    /** The watch confirmed the save; [saved] says whether it is drawing it. */
    data class Confirmed(val saved: SyncResult.Saved) : TransferOutcome

    /** The edit is stored in the pending slot and can be retried or cancelled. */
    data class Queued(val revision: Long, val message: String) : TransferOutcome

    /** The send failed and nothing is queued. */
    data class Failed(val message: String) : TransferOutcome

    /** The original photo could not be read, so nothing was built to send. */
    data object NoPhoto : TransferOutcome
}

/** One send at a time: auto-resume and a tap on Install cannot overwrite each other. */
private val sendGate = Mutex()

/**
 * The next revision, kept above any revision already stored or confirmed, so a
 * phone clock that moves backwards cannot make a new edit look stale to the watch.
 */
fun nextRevision(transfers: TransferStore): Long = maxOf(
    WearSync.nextRevision(),
    (transfers.pendingQueue.maxOfOrNull { it.revision } ?: 0L) + 1,
    (transfers.receipt?.revision ?: 0L) + 1,
)

/**
 * Builds the transfer and sends it. When the watch is away, does not answer, or
 * rejects a transport, the payload is queued as the pending edit for the watch;
 * nothing is reported as saved without the watch's ack.
 */
suspend fun transferFace(
    context: Context,
    transfers: TransferStore,
    face: Face,
    revision: Long = nextRevision(transfers),
): TransferOutcome {
    val payload = WearSync.prepare(context, face, revision, transfers.adaptive.profile)
        ?: return TransferOutcome.NoPhoto
    return sendPrepared(context, transfers, face.id, face.name, payload)
}

/**
 * Retries the pending edit without reading the photo folder again. If adaptive
 * quality has stepped down since the payload was built, the stored crop is
 * re-encoded at the lighter profile first.
 */
suspend fun retryTransfer(
    context: Context,
    transfers: TransferStore,
    entry: PendingTransfer,
): TransferOutcome {
    var payload = entry.payload()
    if (payload == null) {
        transfers.removePending(entry.revision)
        transfers.log("error", "Queued photo could not be read; edit removed", entry.faceName, entry.revision)
        return TransferOutcome.NoPhoto
    }
    val wanted = transfers.adaptive.profile
    if (payload.profile != wanted) {
        val lighter = WearSync.reencode(payload, wanted)
        if (lighter != null && lighter !== payload) {
            payload = lighter
            transfers.log(
                "adaptive",
                "Re-encoded queued photo at ${wanted.label} for a lighter retry",
                entry.faceName,
                entry.revision,
            )
            transfers.queuePayload(entry.faceId, entry.faceName, entry.watchName, lighter)
        }
    }
    return sendPrepared(context, transfers, entry.faceId, entry.faceName, payload)
}

private suspend fun sendPrepared(
    context: Context,
    transfers: TransferStore,
    faceId: String,
    faceName: String,
    payload: FacePayload,
): TransferOutcome = sendGate.withLock {
    val knownWatch = transfers.pendingQueue.firstOrNull { it.revision == payload.revision }?.watchName
    val fallbackWatch = knownWatch ?: "your watch"
    transfers.log(
        "send",
        "Sending “$faceName” at ${payload.profile.label} photo quality",
        faceName,
        payload.revision,
    )
    val started = System.currentTimeMillis()
    val result = sendWithDeadline { WearSync.send(context, payload) }
    val elapsed = System.currentTimeMillis() - started
    val signal = when (result) {
        is SyncResult.Saved -> if (elapsed >= 5_000L) TransferSignal.SlowConfirm else TransferSignal.Healthy
        is SyncResult.NoConfirmation -> TransferSignal.Pressure
        is SyncResult.Failed -> if (result.stale || result.companionMissing) TransferSignal.Neutral else TransferSignal.Pressure
        SyncResult.NoWatch, SyncResult.NoPhoto -> TransferSignal.Neutral
    }
    val before = transfers.adaptive
    val updated = observeTransfer(before, signal, elapsed, System.currentTimeMillis())
    if (updated != before) transfers.updateAdaptive(updated)

    return when (result) {
        is SyncResult.Saved -> {
            transfers.recordSaved(result.watchName, faceId, faceName, result.revision, result.active)
            val watchApp = if (result.watchProtocol > 0) {
                " · watch app ${result.watchVersion.ifBlank { "protocol ${result.watchProtocol}" }}"
            } else {
                ""
            }
            transfers.log(
                "saved",
                "Saved on ${result.watchName} in $elapsed ms$watchApp · active=${result.active ?: "not confirmed"}",
                faceName,
                result.revision,
            )
            TransferOutcome.Confirmed(result)
        }

        is SyncResult.NoConfirmation -> {
            transfers.queuePayload(faceId, faceName, result.watchName, payload)
            transfers.log(
                "queued",
                "No confirmation after $elapsed ms; kept queued for the next automatic retry",
                faceName,
                payload.revision,
            )
            TransferOutcome.Queued(
                payload.revision,
                "Sent to ${result.watchName}, but no confirmation came back yet. " +
                    "Keepsake will retry when the watch is reachable; you can also tap Retry.",
            )
        }

        SyncResult.NoWatch -> {
            transfers.queuePayload(faceId, faceName, fallbackWatch, payload)
            transfers.log("queued", "No watch connected; kept queued for automatic retry", faceName, payload.revision)
            TransferOutcome.Queued(
                payload.revision,
                "No watch connected. Your edit is queued and Keepsake will retry automatically " +
                    "when the watch is reachable.",
            )
        }

        SyncResult.NoPhoto -> TransferOutcome.NoPhoto

        is SyncResult.Failed -> when {
            // The watch already holds a newer edit; keeping this one would retry forever.
            result.stale -> {
                transfers.removePending(payload.revision)
                transfers.log("stale", "Watch rejected revision as older than its saved face", faceName, payload.revision)
                TransferOutcome.Failed(
                    "Not sent — the watch already holds a newer edit. This queued edit was removed.",
                )
            }

            result.companionMissing -> {
                transfers.queuePayload(faceId, faceName, fallbackWatch, payload)
                transfers.log("queued", "Companion missing: ${result.message}", faceName, payload.revision)
                TransferOutcome.Queued(
                    payload.revision,
                    "The watch app did not answer. Install or open Keepsake on the watch; " +
                        "your edit is queued and Keepsake will retry when the watch is reachable.",
                )
            }

            else -> {
                transfers.queuePayload(faceId, faceName, fallbackWatch, payload)
                transfers.log("queued", "Send failed: ${result.message}", faceName, payload.revision)
                TransferOutcome.Queued(
                    payload.revision,
                    "Not sent — ${result.message}. Your edit is queued; Keepsake will retry, " +
                        "or tap Retry or Cancel.",
                )
            }
        }
    }
}

/** Plain-language result text for a confirmed transfer. */
fun confirmedText(saved: SyncResult.Saved, report: WatchReport? = null): String = buildString {
    append("Saved on watch · ")
    append(saved.watchName)
    if (saved.photoSent) append(" · ${saved.bytes / 1024} KB photo") else append(" · photo reused, settings only")
    val active = if (report.confirms(saved.revision)) true else saved.active
    append(
        when (active) {
            true -> " · face active on your watch"
            // Stored is not the same as active. Only the watch's own report is
            // evidence that it is drawing this revision; until then give the
            // supported steps instead of guessing.
            false, null -> " · open Watch face settings on your watch and choose Keepsake"
        },
    )
}
