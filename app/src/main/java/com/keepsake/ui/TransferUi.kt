package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.keepsake.data.PendingTransfer
import com.keepsake.ui.theme.Ink

/** The pending edit card shared by the face and Lean screens. */
@Composable
fun PendingTransferCard(
    pending: PendingTransfer,
    sending: Boolean,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Ink.Surface2, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
    ) {
        Text(
            text = "Queued for ${pending.watchName}: “${pending.faceName}” — Keepsake retries automatically when the watch is reachable, or tap Retry now.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Text,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            GhostButton(
                label = if (sending) "Sending…" else "Retry",
                onClick = { if (!sending) onRetry() },
                color = Ink.Primary,
            )
            GhostButton(
                label = "Cancel",
                onClick = { if (!sending) onCancel() },
                color = Ink.Muted,
            )
        }
    }
}
