package com.keepsake.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.keepsake.data.BatteryEstimate
import com.keepsake.data.Complication
import com.keepsake.data.DiagnosticEvent
import com.keepsake.data.Face
import com.keepsake.data.HandTone
import com.keepsake.data.LANES
import com.keepsake.data.LANE_SLOTS
import com.keepsake.data.ManualExport
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.ReadabilitySuggestion
import com.keepsake.data.SecondsStyle
import com.keepsake.data.TransferReceipt
import com.keepsake.data.TransferStore
import com.keepsake.data.enhanceStrength
import com.keepsake.data.DeleteResult
import com.keepsake.data.Treatment
import com.keepsake.data.WatchCapabilities
import com.keepsake.data.WatchReport
import com.keepsake.data.WearSync
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DetailScreen(
    face: Face,
    transfers: TransferStore,
    onBack: () -> Unit,
    onLean: () -> Unit,
    onUpdate: (Face) -> Unit,
    onSetActive: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
) {
    val bitmap = rememberPhoto(face.photoUri, PHOTO_PREVIEW_PX)
    val readability = rememberReadabilitySuggestion(face)
    var tab by remember { mutableStateOf("Design") }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember(face.id) { mutableStateOf(false) }
    var nameDraft by remember(face.id) { mutableStateOf(TextFieldValue(face.name)) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    val transferStatus = remember(face.id) { TransferStatusState() }
    // What the dial reports it is showing. Kept beside the send button rather
    // than in a store: it describes the watch right now, not the face.
    var report by remember(face.id) { mutableStateOf<WatchReport?>(null) }
    var checking by remember(face.id) { mutableStateOf(false) }
    var confirmInstall by remember { mutableStateOf(false) }
    var confirmDeleteWatch by remember { mutableStateOf(false) }
    var exportStatus by remember(face.id) { mutableStateOf<String?>(null) }
    var watchName by remember(face.id) { mutableStateOf<String?>(null) }
    var capabilities by remember(face.id) { mutableStateOf<WatchCapabilities?>(null) }
    val pending = transfers.pendingFor(face.id)
    val receipt = transfers.receipt

    LaunchedEffect(face.id) {
        watchName = WearSync.selectedWatchName(context)
        val caps = WearSync.capabilities(context)
        capabilities = caps
        transfers.log(
            "caps",
            if (caps != null) {
                "Watch app ${caps.version.ifBlank { "unknown" }} · protocol ${caps.protocol} · " +
                    "auto-Lean ${if (caps.autoLean) "supported" else "not supported"}"
            } else if (watchName != null) {
                "Watch app did not answer the versioned capability check; legacy paths in use"
            } else {
                "No watch available for the capability check"
            },
        )
    }

    FollowWatchReport(context, face.id, receipt, transfers) { report = it }
    LaunchedEffect(face.id, pending?.revision, receipt?.faceId, receipt?.revision, receipt?.deletedAt) {
        transferStatus.syncQueue(face.id, pending?.revision, receipt)
    }

    fun install() {
        if (sending) return
        onSetActive()
        sending = true
        transferStatus.showMessage("Sending to watch…")
        scope.launch {
            when (val outcome = transferFace(context, transfers, face)) {
                is TransferOutcome.Confirmed -> {
                    transferStatus.showConfirmed(outcome.saved)
                    // Saved is the watch's ack; whether the dial is drawing it is
                    // checked from its own report, separately.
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
                .padding(start = 12.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink.Text)
            }
            // The name is seeded from the photo's filename, so two faces cut from one
            // photo arrive with the same name: tap the title to give this one its own.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        nameDraft = TextFieldValue(face.name, TextRange(0, face.name.length))
                        renaming = true
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = face.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Rename",
                    tint = Ink.Muted,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (face.leanInstalled) {
                Text("LEAN", style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
                Spacer(Modifier.width(8.dp))
            }
            // Delete used to sit one tap behind this icon. A copy is the other
            // thing wanted here — change a face without losing the first — so both
            // live in one small menu instead of the icon guessing which one.
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = Ink.Muted)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Make a copy", color = Ink.Text) },
                        onClick = {
                            menu = false
                            onDuplicate()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete face", color = Ink.Primary) },
                        onClick = {
                            menu = false
                            confirmDelete = true
                        },
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            TabRow(
                tabs = listOf("Design", "Watch"),
                selected = tab,
                onSelect = { tab = it },
                onLean = onLean,
            )
            Spacer(Modifier.height(14.dp))

            StageBox(Modifier.height(238.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(190.dp),
                ) {
                    WatchPreview(face = face, photo = bitmap, modifier = Modifier.fillMaxSize())
                }
                Badge(
                    text = if (face.leanInstalled) {
                        "Lean mode"
                    } else {
                        "${face.complications.size} lanes · ${face.layout.label}"
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            SampleValuesNote()

            Spacer(Modifier.height(16.dp))
            if (tab == "Design") {
                DesignTab(
                    face = face,
                    bitmap = bitmap,
                    readability = readability,
                    onUpdate = onUpdate,
                    exportStatus = exportStatus,
                    onExport = {
                        exportStatus = "Exporting…"
                        scope.launch {
                            val path = ManualExport.save(context, face)
                            exportStatus = if (path != null) {
                                "Exported to $path (manual export)"
                            } else {
                                "Export failed — reconnect the folder if it moved."
                            }
                        }
                    },
                )
            } else {
                WatchTab(
                    face = face,
                    bitmap = bitmap,
                    report = report,
                    checking = checking,
                    watchName = watchName,
                    receipt = receipt,
                    capabilities = capabilities,
                    diagnostics = transfers.diagnostics,
                    onShareDiagnostics = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Keepsake transfer diagnostics")
                            putExtra(Intent.EXTRA_TEXT, transfers.exportDiagnostics())
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(share, "Share Keepsake diagnostics"),
                            )
                        }
                    },
                    onClearDiagnostics = { transfers.clearDiagnostics() },
                    onDeleteWatchCopy = { confirmDeleteWatch = true },
                    onCheck = {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                val latest = WearSync.report(context)
                                if (latest != null) {
                                    report = latest
                                    val latestReceipt = transfers.receipt
                                    if (
                                        latestReceipt != null &&
                                        latestReceipt.faceId == face.id &&
                                        latestReceipt.deletedAt == null &&
                                        latest.confirms(latestReceipt.revision)
                                    ) {
                                        transfers.markDrawn(latestReceipt.revision)
                                    }
                                } else if (report == null) {
                                    transferStatus.showMessage(
                                        "The watch did not answer — open Keepsake on it once",
                                    )
                                }
                                checking = false
                            }
                        }
                    },
                )
            }
            Spacer(Modifier.height(20.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostButton(label = "Lean", onClick = onLean, color = Ink.Battery)
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    label = if (sending) "Sending…" else "Install on watch",
                    onClick = {
                        if (sending) return@PrimaryButton
                        // Ask before replacing whatever the watch shows now; the
                        // wearer's saved designs on the phone are never touched.
                        confirmInstall = true
                    },
                )
            }
            if (pending != null) {
                Spacer(Modifier.height(8.dp))
                PendingTransferCard(
                    pending = pending,
                    sending = sending,
                    onRetry = {
                        sending = true
                        transferStatus.showMessage("Retrying queued edit…")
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
            if (statusText != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (transferStatus.ok) Ink.Battery else Ink.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (renaming) {
        val trimmed = nameDraft.text.trim()
        val nameFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { nameFocus.requestFocus() }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Name this face") },
            text = {
                Column {
                    Text(
                        "Shown on the Faces row and on your watch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { value ->
                            nameDraft = if (value.text.length > MAX_NAME_LENGTH) {
                                value.copy(
                                    text = value.text.take(MAX_NAME_LENGTH),
                                    selection = TextRange(MAX_NAME_LENGTH),
                                )
                            } else {
                                value
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Ink.Text,
                            unfocusedTextColor = Ink.Text,
                            focusedContainerColor = Ink.Surface2,
                            unfocusedContainerColor = Ink.Surface2,
                            focusedBorderColor = Ink.Accent,
                            unfocusedBorderColor = Ink.Border,
                            cursorColor = Ink.Accent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (trimmed.isNotEmpty()) onUpdate(face.copy(name = trimmed))
                                renaming = false
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(nameFocus),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (trimmed.isNotEmpty()) onUpdate(face.copy(name = trimmed))
                        renaming = false
                    },
                    enabled = trimmed.isNotEmpty(),
                ) {
                    Text("Save", color = if (trimmed.isEmpty()) Ink.Muted else Ink.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) { Text("Cancel", color = Ink.Muted) }
            },
            containerColor = Ink.Surface,
            titleContentColor = Ink.Text,
            textContentColor = Ink.Muted,
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this face?") },
            text = { Text("The photo stays in your folder. Only the face is removed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Delete", color = Ink.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep", color = Ink.Muted) }
            },
            containerColor = Ink.Surface,
            titleContentColor = Ink.Text,
            textContentColor = Ink.Muted,
        )
    }

    if (confirmInstall) {
        AlertDialog(
            onDismissRequest = { confirmInstall = false },
            title = { Text("Replace the face on your watch?") },
            text = {
                Text(
                    "Send “${face.name}” to ${watchName ?: "your watch"}? The face on the watch now is " +
                        "replaced. Your saved designs stay on this phone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstall = false
                    install()
                }) { Text(if (face.leanInstalled) "Replace with Lean" else "Replace", color = Ink.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstall = false }) { Text("Cancel", color = Ink.Muted) }
            },
            containerColor = Ink.Surface,
            titleContentColor = Ink.Text,
            textContentColor = Ink.Muted,
        )
    }

    if (confirmDeleteWatch) {
        AlertDialog(
            onDismissRequest = { confirmDeleteWatch = false },
            title = { Text("Delete the watch copy?") },
            text = {
                Text(
                    "Removes the photo Keepsake keeps on ${watchName ?: "your watch"}, including the " +
                        "previous copy kept on the watch. Your original photo and saved faces on this phone " +
                        "are not touched. The watch confirms the delete.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteWatch = false
                    scope.launch {
                        transferStatus.showMessage("Deleting the watch copy…")
                        val result = WearSync.deleteWatchCopy(context, nextRevision(transfers))
                        val message = when (result) {
                            is DeleteResult.Deleted -> {
                                transfers.recordDeleted(result.watchName, result.revision)
                                "Watch copy deleted · ${result.watchName} confirmed it"
                            }
                            is DeleteResult.NoConfirmation ->
                                "Delete sent to ${result.watchName}, but no confirmation came back yet"
                            DeleteResult.NoWatch -> "No watch connected — nothing was deleted"
                            is DeleteResult.Failed -> "Not deleted — ${result.message}"
                        }
                        transfers.log("delete", message)
                        transferStatus.showMessage(message, ok = result is DeleteResult.Deleted)
                    }
                }) { Text("Delete watch copy", color = Ink.Primary) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteWatch = false }) { Text("Keep", color = Ink.Muted) }
            },
            containerColor = Ink.Surface,
            titleContentColor = Ink.Text,
            textContentColor = Ink.Muted,
        )
    }
}

/**
 * What Enhance will do to this photo, said in the row that switches it on: the
 * pass measures the shot, so a dim photo gets a gentler treatment than a bright
 * one and the wearer can see that before pushing.
 */
@Composable
private fun enhanceNote(bitmap: androidx.compose.ui.graphics.ImageBitmap?, on: Boolean): String {
    val tone = rememberPhotoTone(bitmap)
    if (!on || tone == null) return "Measures the photo, then lifts colour and contrast"
    val verdict = when {
        enhanceStrength(tone) > 0.75f -> "full push"
        enhanceStrength(tone) > 0.40f -> "half push"
        else -> "easing off, the shot is already dim"
    }
    return "${(tone.mean * 100).toInt()}% bright — $verdict"
}

/** Long enough for a descriptive name, short enough to read on the wrist. */
private const val MAX_NAME_LENGTH = 40

/**
 * The one picture setting that is about the panel rather than the photo. An
 * OLED pixel at #000000 draws nothing, so the lit fraction of the dial is the
 * number that predicts ambient drain; crushing the shadows is how a bright
 * outdoor frame gives some of that back without dimming the subject.
 */
@Composable
private fun OledBlacksRow(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    onUpdate: (Face) -> Unit,
) {
    val tone = rememberPhotoTone(bitmap)
    val lit = tone?.let { (it.lit * 100).toInt() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Ink.Surface)
            .clickable { onUpdate(face.copy(oledBlacks = !face.oledBlacks)) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("OLED blacks", style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
                Text(
                    text = when {
                        lit == null -> "Crushes shadows to true black, so those pixels switch off"
                        face.oledBlacks -> "$lit% of the dial is lit; shadows under 12/255 draw no power"
                        else -> "$lit% of the dial is lit — on, the darkest pixels stop drawing power"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
            Text(
                text = if (face.oledBlacks) "On" else "Off",
                style = MaterialTheme.typography.bodySmall,
                color = if (face.oledBlacks) Ink.Accent else Ink.Muted,
            )
        }
        // Reduced-colour photo drops the pushed frame to four steps per channel,
        // so most of this crush is already done before anyone looks at it: the
        // watch receives 0 for everything under 43 either way, and the crush only
        // moves the three step boundaries. Saying so beats a switch that looks
        // like it does more on the wrist than it can.
        if (face.lean.sixteenColour) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Reduced-colour photo is on, so the watch gets four steps per channel: " +
                    "here the crush only moves their edges, and most of it shows in this preview.",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
        }
    }
}

@Composable
private fun DesignTab(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    readability: ReadabilitySuggestion?,
    onUpdate: (Face) -> Unit,
    exportStatus: String?,
    onExport: () -> Unit,
) {
    Column {
        FramingControls(face = face, onUpdate = onUpdate)
        if (readability != null) {
            Spacer(Modifier.height(10.dp))
            ReadabilityCard(face = face, suggestion = readability, onUpdate = onUpdate)
        }
        Spacer(Modifier.height(20.dp))
        SectionHeader("Photo treatment", "From your folder")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Treatment.entries.forEach { treatment ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(treatment) { detectTapGestures { onUpdate(face.copy(treatment = treatment)) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink.Surface2),
                    ) {
                        WatchPreview(
                            face = face.copy(treatment = treatment),
                            photo = bitmap,
                            modifier = Modifier.fillMaxSize(),
                            showCase = false,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = treatment.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (face.treatment == treatment) Ink.Primary else Ink.Muted,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Ink.Surface)
                .clickable { onUpdate(face.copy(enhance = !face.enhance)) }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Enhance", style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
                Text(
                    enhanceNote(bitmap, face.enhance),
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
            Text(
                text = if (face.enhance) "On" else "Off",
                style = MaterialTheme.typography.bodySmall,
                color = if (face.enhance) Ink.Accent else Ink.Muted,
            )
        }

        Spacer(Modifier.height(10.dp))
        OledBlacksRow(face = face, bitmap = bitmap, onUpdate = onUpdate)

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Hands", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                Text(
                    "Colour of the numerals",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
            // Two rows, so a wider palette still reads as one group of choices.
            Column(horizontalAlignment = Alignment.End) {
                HandTone.entries.chunked(5).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { tone ->
                            val selected = face.handColor == tone.argb
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onUpdate(face.copy(handColor = tone.argb)) }
                                    .semantics {
                                        contentDescription = "Digits colour ${tone.label}" +
                                            if (selected) ", selected" else ""
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) Ink.Text else Color.Transparent)
                                        .padding(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(tone.argb)),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Seconds", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                Text(
                    text = if (face.lean.minuteHands) {
                        "Appears once minute-resolution time is off in Lean"
                    } else {
                        "Ring or hand, both in the numerals' colour"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondsStyle.entries.forEach { style ->
                    Chip(
                        label = style.label,
                        selected = face.secondsStyle == style,
                        onClick = { onUpdate(face.copy(secondsStyle = style)) },
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Complications", "${face.complications.size} of $LANES lanes")
        Spacer(Modifier.height(4.dp))
        Text(
            "Pin an app lane and the phone's lane name decides the app; the wrist cannot " +
                "repoint it. Left unpinned, the name only seeds the slot and you can change " +
                "it on the watch. Move a lane with the arrows to swap it with its neighbour.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.height(10.dp))
        // Each row is a fixed position on the dial, not a slot in a list. Wear OS
        // keeps one binding per position and never rewrites it from a push, so the
        // order the phone lists lanes in cannot be applied to the wrist: reordering
        // here used to leave the old value under the new name. Clearing a lane
        // leaves the rest where the watch has them. Entries repeat, which is how
        // two World clocks for two cities sit on one face.
        face.lanes.forEachIndexed { index, held ->
            val complication = held ?: return@forEachIndexed
            val pinned = face.isPinned(index)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.Surface)
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Accent,
                    modifier = Modifier.width(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = complication.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.Text,
                    )
                    Text(
                        text = LANE_SLOTS.getOrElse(index) { "Lane ${index + 1}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Muted,
                    )
                    LaneHint(complication)
                }
                // Only an app lane can be pinned: there is no app behind a system
                // feed to fix the slot to. The pin is off until the wearer taps it.
                if (complication.pinnable) {
                    Chip(
                        label = if (pinned) "Pinned" else "Pin",
                        selected = pinned,
                        onClick = { onUpdate(face.withPin(index, !pinned)) },
                    )
                    Spacer(Modifier.width(4.dp))
                }
                // Positions are fixed on the dial, so a lane moves by swapping with
                // a neighbour: both positions get a new slot id, and the watch seeds
                // each from the name now in it. Each control is a 48 dp target.
                listOf(-1 to "↑", 1 to "↓").forEach { (step, glyph) ->
                    val target = index + step
                    val free = target in face.lanes.indices
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = free) {
                                onUpdate(face.withLaneMoved(index, target))
                            }
                            .semantics {
                                contentDescription = if (step < 0) "Move ${complication.label} up" else "Move ${complication.label} down"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = glyph,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (free) Ink.Text else Ink.Muted.copy(alpha = 0.35f),
                        )
                    }
                }
                // The lane sits where the design puts it, so the only other edit
                // left is clearing this position.
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onUpdate(face.withLane(index, null)) }
                        .semantics { contentDescription = "Remove ${complication.label}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.Text,
                    )
                }
            }
        }
        if (face.complications.isEmpty()) {
            Text(
                "No lanes: the dial shows the photo, the date and the time alone.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Add a lane", style = MaterialTheme.typography.titleSmall, color = Ink.Text)
        Text(
            text = if (face.lanes.none { it == null }) {
                "All $LANES lanes are filled — remove one first."
            } else {
                "Tap to add. A lane can appear more than once."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.height(8.dp))
        Complication.entries.chunked(2).forEach { pair ->
            // Intrinsic height so a chip with a note and one without still form a
            // straight row instead of a ragged one.
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val room = face.lanes.any { it == null }
                pair.forEach { complication ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Ink.Surface2)
                            .clickable(enabled = room) {
                                onUpdate(face.addLane(complication))
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = complication.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (room) Ink.Text else Ink.Muted,
                        )
                        // The lanes that name another app are the ones that arrive
                        // empty, so the chip says what the lane falls back to before
                        // the pick, not after the disappointment.
                        LaneHint(
                            complication = complication,
                            modifier = Modifier.padding(top = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 3,
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.height(20.dp))
        KeepsakeCard(background = Ink.Surface2) {
            Text(
                "Manual crop export",
                style = MaterialTheme.typography.titleMedium,
                color = Ink.Text,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "For a compatible system photo watch face where one is available. The label is " +
                    "manual export on purpose: this writes only the 384 × 384 JPEG background, " +
                    "with no clock and no lanes. It is not the Keepsake watch face. EXIF and other " +
                    "metadata segments are stripped from the JPEG, and your original stays in its folder.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                label = "Export 384 px JPEG (manual export)",
                onClick = onExport,
                modifier = Modifier.fillMaxWidth(),
            )
            exportStatus?.let { line ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
        }
    }
}

@Composable
private fun KeepsakeDiagnosticsCard(
    capabilities: WatchCapabilities?,
    diagnostics: List<DiagnosticEvent>,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    val recent = diagnostics.takeLast(4)
    KeepsakeCard {
        Text("Transfer diagnostics", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                capabilities == null ->
                    "Watch capabilities: no answer from the versioned check; legacy paths remain in use."
                else ->
                    "Watch capabilities: protocol ${capabilities.protocol} · " +
                        "auto-Lean ${if (capabilities.autoLean) "ready" else "not available"} · " +
                        "watch app ${capabilities.version.ifBlank { "unknown" }}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Text,
        )
        Spacer(Modifier.height(8.dp))
        if (recent.isEmpty()) {
            Text(
                "No transfer events yet.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        } else {
            recent.forEach { event ->
                Text(
                    event.line(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(3.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SecondaryButton(
                label = "Share diagnostics",
                onClick = onShare,
                modifier = Modifier.weight(1f),
            )
            if (diagnostics.isNotEmpty()) {
                GhostButton(
                    label = "Clear",
                    onClick = onClear,
                    color = Ink.Muted,
                    modifier = Modifier.width(72.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Kept on this phone. Shared text has revision numbers and status events, never photos or folder paths.",
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
    }
}

@Composable
private fun WatchTab(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    report: WatchReport?,
    checking: Boolean,
    watchName: String?,
    receipt: TransferReceipt?,
    capabilities: WatchCapabilities?,
    diagnostics: List<DiagnosticEvent>,
    onShareDiagnostics: () -> Unit,
    onClearDiagnostics: () -> Unit,
    onDeleteWatchCopy: () -> Unit,
    onCheck: () -> Unit,
) {
    Column {
        KeepsakeCard(background = Ink.Surface2) {
            Text("Connection", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(6.dp))
            Text(
                "Selected watch: ${watchName ?: "no watch found yet"}",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    capabilities == null ->
                        "Watch app capability check: no answer, so the original transfer paths stay in use."
                    capabilities.autoLean ->
                        "Watch app ${capabilities.version.ifBlank { "newer" }} · protocol ${capabilities.protocol} · automatic Lean ready"
                    else ->
                        "Watch app ${capabilities.version.ifBlank { "older" }} · protocol ${capabilities.protocol} · automatic Lean not offered by this watch app"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    receipt == null ->
                        "No confirmed transfer yet. A transfer counts as saved only after the watch confirms it."
                    receipt.deletedAt != null ->
                        "Last confirmed: watch copy deleted at " +
                            SimpleDateFormat("d MMM H:mm", Locale.US).format(Date(receipt.savedAt)) +
                            " on ${receipt.watchName}."
                    else ->
                        "Last confirmed transfer: “${receipt.faceName}” at " +
                            SimpleDateFormat("d MMM H:mm", Locale.US).format(Date(receipt.savedAt)) +
                            " on ${receipt.watchName} · " +
                            when (receipt.active) {
                                true -> "active on the watch"
                                false -> "saved, not yet drawn"
                                null -> "active state not confirmed"
                            }
                },
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
            if (receipt != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(
                        label = "Delete watch copy",
                        onClick = onDeleteWatchCopy,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Deletes the photo copy and the previous copy on the watch, and waits for the watch to confirm. The original and your saved faces stay.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Muted,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Edits queue while the watch is away. Keepsake retries automatically a few times with a short " +
                    "backoff when the app reopens or the network changes, and you can tap Retry at any time. " +
                    "Wear OS can route a Data Layer transfer through Google Cloud when Bluetooth is unavailable; " +
                    "transfers are encrypted.",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchState(face.copy(), bitmap, "Active", "Full colour, sample lanes", Modifier.weight(1f))
            WatchState(face.copy(), bitmap, "Ambient", "Photo ghost, dim wash, minute ticks", Modifier.weight(1f), ambient = true)
        }
        Spacer(Modifier.height(8.dp))
        // The previews draw each lane's fixed sample value, not the watch's. Left
        // unsaid, a sample 18° beside a lane the wrist reports empty reads as a
        // contradiction, and the wearer goes back to permissions that are fine.
        Text(
            "Both previews draw the face with each lane's sample value — 18° for Weather, Ask " +
                "for Gemini — because the phone cannot read the watch's complications. Only the " +
                "list below reports what the wrist has.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.height(18.dp))
        LaneCheckCard(face = face, report = report, checking = checking, onCheck = onCheck)
        Spacer(Modifier.height(18.dp))
        KeepsakeDiagnosticsCard(
            capabilities = capabilities,
            diagnostics = diagnostics,
            onShare = onShareDiagnostics,
            onClear = onClearDiagnostics,
        )
        Spacer(Modifier.height(18.dp))
        val drain = BatteryEstimate.drainPerHour(face)
        KeepsakeCard {
            Text("Watch battery", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            report?.batteryPercent?.let { pct ->
                Spacer(Modifier.height(6.dp))
                Text(
                    "Watch report: $pct% battery" +
                        if (report.autoLean) " · low-battery Lean active" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Battery,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                String.format(
                    Locale.US,
                    "≈ %.1f%% an hour on this face: about %.0f h from full, %.0f h from 30%%.",
                    drain,
                    BatteryEstimate.hoursFromFull(face),
                    BatteryEstimate.hoursAt(face, 30),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Projected from this face's own settings — second hand, lane count, ambient style. " +
                    "Tilt-to-wake and app use drain the watch on top of that.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(18.dp))
        KeepsakeCard {
            Text("Getting back to Keepsake", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            Spacer(Modifier.height(8.dp))
            Text(
                "Wear OS gives no app the right to set the active face on its own. The watch's app list now " +
                    "has a Keepsake entry: tap it and the picker opens with this face already selected, so " +
                    "returning from a stock face is one confirmation instead of a hunt.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "The other route is the watch carousel: hold the face and swipe to Keepsake, which also keeps " +
                    "it one swipe away.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(18.dp))
        KeepsakeCard {
            Text("Watch compatibility", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            Spacer(Modifier.height(8.dp))
            Text(
                "The Keepsake watch face is a Wear OS canvas face for Wear OS 5 and below. Watch Face " +
                    "Format v4 (the built-in photo picker) and Watch Face Push need Wear OS 6, so neither is " +
                    "available on this watch generation. Keepsake keeps the photo on the phone and pushes " +
                    "the flattened copy to its own face; a manual crop export is offered for a compatible " +
                    "system photo face where one is available.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Install crops and treats this photo, then pushes it over the Wearable Data Layer to the " +
                    "Keepsake watch face. The seven complication lanes there are filled from the watch's own picker. " +
                    "Live keeps the full design; Lean sends the switches chosen on the Lean tab.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }
    }
}

/**
 * What the dial reports it is showing, lane by lane. The watch builds a
 * complication's binding itself, so it is the only place that knows whether a
 * lane has a value; the phone used to be able to say nothing more than "sent"
 * while four of seven lanes sat empty on the wrist.
 */
@Composable
private fun LaneCheckCard(
    face: Face,
    report: WatchReport?,
    checking: Boolean,
    onCheck: () -> Unit,
) {
    KeepsakeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("What your watch shows", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        report == null ->
                            "Ask the watch which of these ${face.complications.size} lanes have a value on it. " +
                                "A lane with no data needs its source picked on the wrist."
                        report.lanes.isEmpty() ->
                            "The watch has drawn this face but reports no lanes."
                        else ->
                            "Answered at " + SimpleDateFormat("H:mm", Locale.US).format(Date(report.at)) +
                                " · ${report.live} of ${report.lanes.size} lanes live"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            GhostButton(
                label = if (checking) "Checking…" else "Check",
                onClick = { if (!checking) onCheck() },
                color = Ink.Primary,
            )
        }

        // A rule under the header, nothing else: the lane list explains itself and
        // the note beneath it says how a position keeps its app. A second paragraph
        // here used to promise that applying the face again re-seeds a lane, which
        // the wrist proved untrue.
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Ink.Border),
        )
        Spacer(Modifier.height(4.dp))

        if (report != null && report.lanes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            report.lanes.forEach { lane ->
                val complication = Complication.entries.firstOrNull { it.name == lane.intended }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = "${lane.lane + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Accent,
                        modifier = Modifier.width(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = complication?.label ?: lane.intended.ifBlank { "Lane ${lane.lane + 1}" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Ink.Text,
                        )
                        // The one fact that explains a lane disagreeing with the
                        // name the wearer saved. Only the watch can name the app.
                        Text(
                            text = lane.answering,
                            style = MaterialTheme.typography.labelSmall,
                            color = Ink.Muted,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                        // A lane answering with another app is live, so the note
                        // cannot hang off "empty": the wearer needs to know which
                        // app is actually there before the dial disagrees with the
                        // name they saved.
                        if (lane.empty || !lane.matchesRoute) {
                            Text(
                                // What to fix, not just that something is wrong: a
                                // weather lane waiting for a permission and a lane
                                // with no source at all are fixed in different places.
                                text = lane.advice,
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink.Muted,
                            )
                        }
                    }
                    Text(
                        text = when {
                            lane.state == "unknown-app" -> "app unknown"
                            !lane.matchesRoute -> "other app"
                            lane.empty -> "empty"
                            else -> "live"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (lane.empty || !lane.matchesRoute) Ink.Muted else Ink.Battery,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "A lane keeps the app it was given: Wear OS stores one app per position and " +
                    "gives a watch face no way to replace it. This list decides the names and the " +
                    "order; where the wrist still answers with another app, the lane above says so " +
                    "and opening that lane in the watch's editor lets you pick the app the name asks for.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }
    }
}

@Composable
private fun WatchState(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    title: String,
    caption: String,
    modifier: Modifier = Modifier,
    ambient: Boolean = false,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Ink.Surface, RoundedCornerShape(18.dp))
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            WatchPreview(
                face = face,
                photo = bitmap,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
                ambient = ambient,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (ambient) Ink.Muted else Ink.Primary)
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
    }
}
