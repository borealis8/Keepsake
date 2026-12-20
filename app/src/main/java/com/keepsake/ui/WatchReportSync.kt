package com.keepsake.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.keepsake.data.SyncResult
import com.keepsake.data.TransferReceipt
import com.keepsake.data.TransferStore
import com.keepsake.data.WatchReport
import com.keepsake.data.WearSync
import kotlinx.coroutines.delay

/** True when this report was built from [revision] or a newer one. */
fun WatchReport?.confirms(revision: Long): Boolean = this != null && configAt >= revision

/**
 * Follows the dial's published report while a saved face has not been drawn yet.
 * The report arrives as a data item after the face next draws. Polling stops when
 * the saved revision is confirmed, the receipt changes, or the screen leaves.
 */
@Composable
fun FollowWatchReport(
    context: Context,
    faceId: String,
    receipt: TransferReceipt?,
    transfers: TransferStore,
    onReport: (WatchReport) -> Unit,
) {
    val currentOnReport by rememberUpdatedState(onReport)
    LaunchedEffect(faceId, receipt?.faceId, receipt?.revision, receipt?.active, receipt?.deletedAt) {
        val tracking = receipt?.takeIf {
            it.faceId == faceId && it.deletedAt == null && it.active != true
        } ?: return@LaunchedEffect
        while (true) {
            val latest = WearSync.latestReport(context)
            if (latest != null) {
                currentOnReport(latest)
                if (latest.confirms(tracking.revision)) {
                    transfers.markDrawn(tracking.revision)
                    break
                }
            }
            delay(2_000)
        }
    }
}

/**
 * Reads the report once after a save. When it confirms [saved], marks the receipt
 * as drawn. [current] is kept when no published report is available.
 */
suspend fun refreshReportAfterSave(
    context: Context,
    transfers: TransferStore,
    saved: SyncResult.Saved,
    current: WatchReport?,
): WatchReport? {
    val latest = WearSync.latestReport(context) ?: current
    if (latest.confirms(saved.revision)) transfers.markDrawn(saved.revision)
    return latest
}
