package com.keepsake.ui

import android.content.Context
import com.keepsake.data.Face
import com.keepsake.data.FacePayload
import com.keepsake.data.PendingTransfer
import com.keepsake.data.SyncResult
import com.keepsake.data.TransferStore
import com.keepsake.data.WearSync

/** The result of one attempt to move a face to the watch. */
sealed interface TransferOutcome {
    /** The watch confirmed the save; [active] says whether it is drawing it. */
    data class Confirmed(val saved: SyncResult.Saved) : TransferOutcome

    /** The edit is stored in the queue and can be retried or cancelled. */
    data class Queued(val message: String, val retryable: Boolean = true) : TransferOutcome

    /** The original photo could not be read, so nothing was built to send. */
    data object NoPhoto : TransferOutcome
}

private const val TAG_UNKNOWN = "watch"

/**
 * Builds the transfer and sends it. When the watch is away or does not confirm,
 * the payload is queued as the latest pending edit for that watch; nothing is
 * reported as saved without the watch's ack.
 */
suspend fun transferFace(
    context: Context,
    transfers: TransferStore,
    face: Face,
    revision: Long = WearSync.nextRevision(),
): TransferOutcome {
    val payload = WearSync.prepare(context, face, revision) ?: return TransferOutcome.NoPhoto
    return sendPrepared(context, transfers, face.id, face.name, payload)
}

/** Retries a queued edit without reading the photo folder again. */
suspend fun retryTransfer(
    context: Context,
    transfers: TransferStore,
    entry: PendingTransfer,
): TransferOutcome {
    val payload = entry.payload() ?: run {
        transfers.removePending(entry.watchId)
        return TransferOutcome.NoPhoto
    }
    return sendPrepared(context, transfers, entry.faceId, entry.faceName, payload)
}

private suspend fun sendPrepared(
    context: Context,
    transfers: TransferStore,
    faceId: String,
    faceName: String,
    payload: FacePayload,
): TransferOutcome {
    val existing = transfers.pending.firstOrNull()
    val result = WearSync.send(context, payload)
    return when (result) {
        is SyncResult.Saved -> {
            transfers.recordSaved(
                result.watchId, result.watchName, faceId, faceName, result.revision, result.active,
            )
            TransferOutcome.Confirmed(result)
        }

        is SyncResult.NoConfirmation -> {
            transfers.queuePayload(faceId, faceName, result.watchId, result.watchName, payload)
            TransferOutcome.Queued("Sent to ${result.watchName}, but no confirmation came back yet.")
        }

        SyncResult.NoWatch -> {
            val watchId = existing?.watchId ?: TAG_UNKNOWN
            val watchName = existing?.watchName ?: "your watch"
            transfers.queuePayload(faceId, faceName, watchId, watchName, payload)
            TransferOutcome.Queued("No watch connected. Your edit is queued and will send when it is reachable.")
        }

        SyncResult.NoPhoto -> TransferOutcome.NoPhoto

        is SyncResult.Failed -> {
            if (result.companionMissing) {
                val watchId = existing?.watchId ?: TAG_UNKNOWN
                val watchName = existing?.watchName ?: "your watch"
                transfers.queuePayload(faceId, faceName, watchId, watchName, payload)
                TransferOutcome.Queued(
                    "The watch app did not answer. Install or open Keepsake on the watch, " +
                        "then retry. Your edit is queued.",
                )
            } else {
                TransferOutcome.Queued("Not sent — ${result.message}")
            }
        }
    }
}

/** Plain-language result text for a confirmed transfer. */
fun confirmedText(saved: SyncResult.Saved): String = buildString {
    append("Saved on watch · ")
    append(saved.watchName)
    if (saved.photoSent) append(" · ${saved.bytes / 1024} KB photo") else append(" · photo reused, settings only")
    append(
        when (saved.active) {
            true -> " · face active on your watch"
            false -> " · saved; the watch has not drawn it yet"
            null -> " · active state not confirmed yet"
        },
    )
}
