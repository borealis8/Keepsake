package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.keepsake.data.Face
import com.keepsake.data.LeanConfig
import com.keepsake.data.TransferStore
import com.keepsake.data.WatchReport
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LeanScreen(
    face: Face,
    transfers: TransferStore,
    onBack: () -> Unit,
    onUpdate: (Face) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember(face.id) { mutableStateOf(face.leanInstalled) }
    val transferStatus = remember(face.id) { TransferStatusState() }
    var report by remember(face.id) { mutableStateOf<WatchReport?>(null) }
    var sending by remember(face.id) { mutableStateOf(false) }
    var confirmInstall by remember(face.id) { mutableStateOf(false) }
    val lean = face.lean
    val daily = lean.projectedDaily()
    val savingPct = ((lean.savings / LeanConfig.FULL_DAILY) * 100).roundToInt()
    val daysOfGain = if (daily > 0.01) 100.0 / daily else 0.0
    val pending = transfers.pendingFor(face.id)
    val receipt = transfers.receipt

    FollowWatchReport(context, face.id, receipt, transfers) { report = it }
    LaunchedEffect(face.id, pending?.revision, receipt?.faceId, receipt?.revision, receipt?.deletedAt) {
        transferStatus.syncQueue(face.id, pending?.revision, receipt)
    }

    fun send(next: Face, messageBefore: String? = null) {
        if (sending) return
        installed = next.leanInstalled
        onUpdate(next)
        sending = true
        transferStatus.showMessage(messageBefore ?: "Sending to watch…")
        scope.launch {
            when (val outcome = transferFace(context, transfers, next)) {
                is TransferOutcome.Confirmed -> {
                    transferStatus.showConfirmed(outcome.saved)
                    delay(1_200)
                    report = refreshReportAfterSave(context, transfers, outcome.saved, report)
                }
                is TransferOutcome.Queued -> transferStatus.showQueued(face.id, outcome.revision, outcome.message)
                is TransferOutcome.Failed -> transferStatus.showMessage(outcome.message)
                TransferOutcome.NoPhoto ->
                    transferStatus.showMessage("Could not read that photo — reconnect the folder if it moved.")
            }
            sending = false
        }
    }

    val statusText = transferStatus.text(report)

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 20.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink.Text)
            }
            Column(Modifier.weight(1f)) {
                Eyebrow("${face.name} · same photo, same layout", Ink.Battery)
                Text("Lean", style = MaterialTheme.typography.headlineLarge, color = Ink.Text)
            }
            Row(
                modifier = Modifier
                    .background(Ink.BatterySurface, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(6.dp).clip(RoundedCornerShape(999.dp)).background(Ink.Battery))
                Text(
                    if (installed) "LEAN" else "LIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Battery,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink.BatterySurface, RoundedCornerShape(24.dp))
                    .padding(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Eyebrow("Projected battery use", Ink.Muted)
                        Text(
                            text = format(daily) + "%",
                            style = MaterialTheme.typography.displaySmall,
                            color = Ink.Battery,
                        )
                        Text(
                            "per day, modelled from the switches — not measured on your watch",
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.Muted,
                        )
                    }
                    Text(
                        "−$savingPct%",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Ink.Battery,
                    )
                }
                Spacer(Modifier.height(14.dp))
                BatteryBar("FULL", LeanConfig.FULL_DAILY, LeanConfig.FULL_DAILY, Color(0xFF6F7D75), muted = true)
                Spacer(Modifier.height(8.dp))
                BatteryBar("LEAN", daily, LeanConfig.FULL_DAILY, Ink.Battery, muted = false)
                Spacer(Modifier.height(12.dp))
                Text(
                    "About ${daysOfGain.roundToInt()} hours of extra wear between charges.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }

            Spacer(Modifier.height(20.dp))
            SectionHeader("Lean moves", "${countOn(lean)} of 4 on")
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = "Dim ambient, no always-on",
                subtitle = "Screen stays off between glances",
                checked = lean.dimAmbient,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(dimAmbient = it))) },
                delta = "−0.7%",
                deltaMuted = !lean.dimAmbient,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Minute-resolution time",
                subtitle = "On: hands tick once a minute. Off: seconds ring or hand, as chosen in Design.",
                checked = lean.minuteHands,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(minuteHands = it))) },
                delta = "−0.5%",
                deltaMuted = !lean.minuteHands,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Reduced-colour photo",
                subtitle = "Stored at a lower colour depth, so less to draw",
                checked = lean.sixteenColour,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(sixteenColour = it))) },
                delta = "−0.4%",
                deltaMuted = !lean.sixteenColour,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Black ambient dial",
                subtitle = "No photo in ambient; only the time lights up",
                checked = lean.flatAmbient,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(flatAmbient = it))) },
                delta = "−0.4%",
                deltaMuted = !lean.flatAmbient,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Lean automatically at low battery",
                subtitle = "Optional. At 20% or lower, and not charging, the watch draws a temporary " +
                    "Lean copy. Your chosen design returns when charging starts; your saved face is never rewritten.",
                checked = face.autoLeanLowBattery,
                onCheckedChange = { enabled ->
                    val next = face.copy(autoLeanLowBattery = enabled)
                    onUpdate(next)
                    if (!sending) send(next, "Saving low-battery Lean setting…")
                },
                delta = "Opt-in",
                deltaMuted = true,
            )

            Spacer(Modifier.height(20.dp))
            SectionHeader("Iterations", "of this face")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IterationChip("Sunrise", LeanConfig.Sunrise, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Sunrise))
                }
                IterationChip("Quiet", LeanConfig.Quiet, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Quiet))
                }
                IterationChip("Sleep", LeanConfig.Lean, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Lean))
                }
            }
            Spacer(Modifier.height(20.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            PrimaryButton(
                label = when {
                    sending -> "Sending…"
                    installed -> "Send Lean to watch"
                    else -> "Install lean version"
                },
                onClick = {
                    if (sending) return@PrimaryButton
                    confirmInstall = true
                },
            )
            if (pending != null) {
                Spacer(Modifier.height(6.dp))
                PendingTransferCard(
                    pending = pending,
                    sending = sending,
                    onRetry = {
                        sending = true
                        transferStatus.showMessage("Retrying…")
                        scope.launch {
                            when (val outcome = retryTransfer(context, transfers, pending)) {
                                is TransferOutcome.Confirmed -> {
                                    transferStatus.showConfirmed(outcome.saved)
                                    report = refreshReportAfterSave(context, transfers, outcome.saved, report)
                                }
                                is TransferOutcome.Queued -> transferStatus.showQueued(face.id, outcome.revision, outcome.message)
                                is TransferOutcome.Failed -> transferStatus.showMessage(outcome.message)
                                TransferOutcome.NoPhoto -> transferStatus.showMessage(
                                    "The queued photo could not be read; the queued edit was removed. Install again.",
                                )
                            }
                            sending = false
                        }
                    },
                    onCancel = {
                        transfers.cancel(face.id)
                        transfers.log("cancel", "Canceled the queued edit for “${face.name}”", face.name)
                        transferStatus.showMessage(
                            "Canceled the queued edit. The watch keeps its previous face.",
                        )
                    },
                )
            }
            if (face.leanInstalled && face.fullLean != null) {
                Spacer(Modifier.height(4.dp))
                SecondaryButton(
                    label = "Restore full face",
                    onClick = {
                        if (!sending) {
                            val saved = face.fullLean
                            val next = face.copy(lean = saved, leanInstalled = false, fullLean = null)
                            send(next, "Restoring the full face on the watch…")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = statusText ?: if (installed) {
                    "Lean mode is selected for this face. Install sends it to the watch; " +
                        "your full design is kept for one-tap restore."
                } else {
                    "Lean sends the switches above to the watch. Your full design is kept for one-tap restore."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (statusText == null) Ink.Muted else Ink.Battery,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (confirmInstall) {
        AlertDialog(
            onDismissRequest = { confirmInstall = false },
            title = { Text("Replace the face on your watch?") },
            text = {
                Text(
                    "Keepsake will send “${face.name}” in Lean mode to the watch. The previous face and " +
                        "its photo copy on the watch are replaced. Your full design stays saved here.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstall = false
                    send(face.installLean())
                }) { Text("Replace with Lean", color = Ink.Battery) }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstall = false }) { Text("Cancel", color = Ink.Muted) }
            },
            containerColor = Ink.Surface,
            titleContentColor = Ink.Text,
            textContentColor = Ink.Muted,
        )
    }
}

@Composable
private fun IterationChip(
    label: String,
    config: LeanConfig,
    current: LeanConfig,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val selected = config == current
    val pct = ((config.savings / LeanConfig.FULL_DAILY) * 100).roundToInt()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Ink.BatterySurface else Ink.Surface)
            .padding(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = Ink.Text,
        )
        Text(
            text = "−$pct%",
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) Ink.Battery else Ink.Muted,
        )
        Spacer(Modifier.height(6.dp))
        GhostButton(
            label = if (selected) "Applied" else "Apply",
            onClick = onClick,
            color = if (selected) Ink.Battery else Ink.Primary,
        )
    }
}

@Composable
private fun BatteryBar(label: String, value: Double, max: Double, color: Color, muted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) Ink.Muted else color,
            modifier = Modifier.width(40.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF22302A)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((value / max).toFloat().coerceIn(0.02f, 1f))
                    .background(color),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = format(value) + "%",
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) Ink.Muted else color,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

private fun countOn(config: LeanConfig): Int =
    listOf(config.dimAmbient, config.minuteHands, config.sixteenColour, config.flatAmbient).count { it }

private fun format(value: Double): String = String.format(Locale.US, "%.1f", value)
