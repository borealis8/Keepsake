package com.keepsake.ui

import android.content.Context
import com.keepsake.data.Face
import com.keepsake.data.FacePayload
import com.keepsake.data.PendingTransfer
import com.keepsake.data.SyncResult
import com.keepsake.data.TransferStore
import com.keepsake.data.WatchReport
import com.keepsake.data.WearSync

/** The result of one attempt to move a face to the watch. */
sealed interface TransferOutcome {
    /** The watch confirmed the save; [saved] says whether it is drawing it. */
    data class Confirmed(val saved: SyncResult.Saved) : TransferOutcome

    /** The edit is stored in the pending slot and can be retried or cancelled. */
    data class Queued(val message: String) : TransferOutcome

    /** The send failed and nothing is queued. */
    data class Failed(val message: String) : TransferOutcome

    /** The original photo could not be read, so nothing was built to send. */
    data object NoPhoto : TransferOutcome
}

/**
 * The next revision, kept above any revision already stored or confirmed, so a
 * phone clock that moves backwards cannot make a new edit look stale to the watch.
 */
fun nextRevision(transfers: TransferStore): Long = maxOf(
    WearSync.nextRevision(),
    (transfers.pending?.revision ?: 0L) + 1,
    (transfers.receipt?.revision ?: 0L) + 1,
)

/**
 * Builds the transfer and sends it. When the watch is away, does not answer, or
 * rejects a transport, the payload is queued as the pending edit; nothing is
 * reported as saved without the watch's ack.
 */
suspend fun transferFace(
    context: Context,
    transfers: TransferStore,
    face: Face,
    revision: Long = nextRevision(transfers),
): TransferOutcome {
    val payload = WearSync.prepare(context, face, revision) ?: return TransferOutcome.NoPhoto
    return sendPrepared(context, transfers, face.id, face.name, payload)
}

/** Retries the pending edit without reading the photo folder again. */
suspend fun retryTransfer(
    context: Context,
    transfers: TransferStore,
    entry: PendingTransfer,
): TransferOutcome {
    val payload = entry.payload()
    if (payload == null) {
        transfers.removePending(entry.revision)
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
    val watchName = transfers.pending?.watchName ?: "your watch"
    val result = WearSync.send(context, payload)
    return when (result) {
        is SyncResult.Saved -> {
            transfers.recordSaved(result.watchName, faceId, faceName, result.revision, result.active)
            TransferOutcome.Confirmed(result)
        }

        is SyncResult.NoConfirmation -> {
            transfers.queuePayload(faceId, faceName, result.watchName, payload)
            TransferOutcome.Queued(
                "Sent to ${result.watchName}, but no confirmation came back yet. Tap Retry to send it again.",
            )
        }

        SyncResult.NoWatch -> {
            transfers.queuePayload(faceId, faceName, watchName, payload)
            TransferOutcome.Queued(
                "No watch connected. Your edit is queued; tap Retry when the watch is reachable.",
            )
        }

        SyncResult.NoPhoto -> TransferOutcome.NoPhoto

        is SyncResult.Failed -> when {
            // The watch already holds a newer edit; keeping this one would retry forever.
            result.stale -> {
                transfers.removePending(payload.revision)
                TransferOutcome.Failed(
                    "Not sent — the watch already holds a newer edit. The queued edit was removed.",
                )
            }

            result.companionMissing -> {
                transfers.queuePayload(faceId, faceName, watchName, payload)
                TransferOutcome.Queued(
                    "The watch app did not answer. Install or open Keepsake on the watch, " +
                        "then tap Retry. Your edit is queued.",
                )
            }

            else -> {
                transfers.queuePayload(faceId, faceName, watchName, payload)
                TransferOutcome.Queued(
                    "Not sent — ${result.message}. Your edit is queued; tap Retry or Cancel.",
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
            false -> " · saved; the watch has not drawn it yet"
            null -> " · active state not confirmed yet"
        },
    )
}
