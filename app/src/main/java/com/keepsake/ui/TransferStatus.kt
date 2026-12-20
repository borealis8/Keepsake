package com.keepsake.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.keepsake.data.SyncResult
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

    fun showConfirmed(saved: SyncResult.Saved) {
        confirmed = saved
        message = null
        ok = true
    }

    fun showMessage(text: String, ok: Boolean = false) {
        confirmed = null
        message = text
        this.ok = ok
    }

    fun text(report: WatchReport?): String? =
        confirmed?.let { confirmedText(it, report) } ?: message
}
