package com.keepsake.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.keepsake.data.TransferStore
import com.keepsake.data.autoResumeDelayMs
import kotlinx.coroutines.delay

/**
 * Automatic resume for queued edits, using Halocast's bounded retry idea: try
 * immediately, then after 3 s, 12 s and 30 s, and stop. No continuous polling.
 * Coming back to the app, a network change, or a new queued edit starts the
 * bounded sequence again; manual Retry is always available on the card.
 */
@Composable
fun AutoResumeTransfers(context: Context, transfers: TransferStore) {
    var trigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) trigger++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trigger++
            }
        }
        runCatching { manager?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { manager?.unregisterNetworkCallback(callback) } }
    }

    // Key on the revisions, not the whole entry list: updating a queued photo
    // at the same revision must not restart the bounded attempt sequence.
    val queuedRevisions = transfers.pendingQueue.map { it.revision }.sorted()
    LaunchedEffect(trigger, queuedRevisions) {
        // Wait for the first ON_RESUME so the queued edit is not sent twice as
        // the lifecycle observer catches up with an already-resumed activity.
        if (trigger == 0 || queuedRevisions.isEmpty()) return@LaunchedEffect
        for (revision in queuedRevisions) {
            var delivered = false
            for (attempt in 0..3) {
                val wait = autoResumeDelayMs(attempt) ?: break
                if (wait > 0L) delay(wait)
                val entry = transfers.pendingQueue.firstOrNull { it.revision == revision } ?: break
                if (attempt > 0) {
                    transfers.log(
                        "auto",
                        "Automatic retry ${attempt + 1} of 4 for “${entry.faceName}”",
                        entry.faceName,
                        entry.revision,
                    )
                }
                when (retryTransfer(context, transfers, entry)) {
                    is TransferOutcome.Confirmed -> {
                        delivered = true
                        break
                    }
                    is TransferOutcome.Queued -> Unit
                    is TransferOutcome.Failed -> break
                    TransferOutcome.NoPhoto -> break
                }
            }
            if (!delivered) {
                val stillQueued = transfers.pendingQueue.firstOrNull { it.revision == revision }
                if (stillQueued != null) {
                    transfers.log(
                        "auto",
                        "Automatic retry paused after 4 attempts; tap Retry, reconnect the watch, or reopen Keepsake",
                        stillQueued.faceName,
                        stillQueued.revision,
                    )
                }
            }
        }
    }
}
