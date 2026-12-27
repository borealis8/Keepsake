package com.keepsake.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.keepsake.data.SyncResult
import com.keepsake.data.TransferReceipt
import com.keepsake.data.WatchReport

/**
 * The one status line under a transfer button. A confirmed transfer is shown
 * until another message replaces it, so a delete or error result never hides
 * behind the earlier confirmation.
 */
class TransferStatusState {
    var confirmed by mutableStateOf<SyncResult.Saved?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var ok by mutableStateOf(false)
        private set
    private var queuedFaceId: String? = null
    private var queuedRevision: Long? = null

    fun showConfirmed(saved: SyncResult.Saved) {
        queuedFaceId = null
        queuedRevision = null
        confirmed = saved
        message = null
        ok = true
    }

    fun showMessage(text: String, ok: Boolean = false) {
        queuedFaceId = null
        queuedRevision = null
        confirmed = null
        message = text
        this.ok = ok
    }

    /** Shows the queued text and remembers which edit it belongs to. */
    fun showQueued(faceId: String, revision: Long, text: String) {
        queuedFaceId = faceId
        queuedRevision = revision
        confirmed = null
        message = text
        ok = false
    }

    /**
     * Clears the queued text after an automatic retry saves that exact edit.
     * A newer pending edit, another face's receipt, or a cancel message is kept.
     */
    fun syncQueue(faceId: String, pendingRevision: Long?, receipt: TransferReceipt?) {
        val queued = queuedRevision ?: return
        if (queuedFaceId != faceId) return
        if (pendingRevision != null) return
        if (receipt == null || receipt.faceId != faceId || receipt.deletedAt != null) return
        if (receipt.revision < queued) return
        queuedFaceId = null
        queuedRevision = null
        if (confirmed == null && !ok) message = null
    }

    fun text(report: WatchReport?): String? =
        confirmed?.let { confirmedText(it, report) } ?: message
}
