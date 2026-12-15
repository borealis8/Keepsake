package com.keepsake.ui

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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.keepsake.data.BatteryEstimate
import com.keepsake.data.Complication
import com.keepsake.data.Face
import com.keepsake.data.HandTone
import com.keepsake.data.LANES
import com.keepsake.data.LANE_SLOTS
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.SecondsStyle
import com.keepsake.data.enhanceStrength
import com.keepsake.data.SyncResult
import com.keepsake.data.Treatment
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
    onBack: () -> Unit,
    onLean: () -> Unit,
    onUpdate: (Face) -> Unit,
    onSetActive: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
) {
    val bitmap = rememberPhoto(face.photoUri, PHOTO_PREVIEW_PX)
    var tab by remember { mutableStateOf("Design") }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember(face.id) { mutableStateOf(false) }
    var nameDraft by remember(face.id) { mutableStateOf(TextFieldValue(face.name)) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var status by remember(face.id) { mutableStateOf<String?>(null) }
    // What the dial reports it is showing. Kept beside the send button rather
    // than in a store: it describes the watch right now, not the face.
    var report by remember(face.id) { mutableStateOf<WatchReport?>(null) }
    var checking by remember(face.id) { mutableStateOf(false) }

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
                        "Lean installed"
                    } else {
                        "${face.complications.size} lanes · ${face.layout.label}"
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            if (tab == "Design") {
                DesignTab(face = face, bitmap = bitmap, onUpdate = onUpdate)
            } else {
                WatchTab(
                    face = face,
                    bitmap = bitmap,
                    report = report,
                    checking = checking,
                    onCheck = {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                report = WearSync.report(context) ?: report
                                checking = false
                                if (report == null) {
                                    status = "The watch did not answer — open Keepsake on it once"
                                }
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
                        onSetActive()
                        sending = true
                        status = "Sending to watch…"
                        scope.launch {
                            // The watch may answer with the report it wrote before
                            // this push; anything older than the send describes a
                            // dial that no longer exists, so ask again.
                            val pushedAt = System.currentTimeMillis()
                            val result = WearSync.push(context, face)
                            status = when (result) {
                                is SyncResult.Sent -> "On your watch: ${result.watchName}" +
                                    if (result.photoSent) {
                                        " · ${result.bytes / 1024} KB photo"
                                    } else {
                                        " · photo already there, settings only"
                                    }
                                SyncResult.NoWatch -> "No watch connected yet"
                                SyncResult.NoPhoto -> "Could not read that photo"
                                is SyncResult.Failed -> "Not sent — ${result.message}"
                            }
                            if (result is SyncResult.Sent) {
                                // A changed lane list makes the face restart itself, so
                                // its report arrives a few seconds after the push, not
                                // with it. Asking once, after that gap, is what turns
                                // "sent" into "your watch is showing six lanes".
                                status = "$status · checking the watch…"
                                delay(1_500)
                                var checked = WearSync.report(context)
                                if (checked == null || checked.configAt < pushedAt) {
                                    delay(1_500)
                                    checked = WearSync.report(context) ?: checked
                                }
                                report = checked ?: report
                                status = when (val fresh = checked) {
                                    null -> "$status · it has not reported back yet"
                                    else -> "$status · ${fresh.live} of ${fresh.lanes.size} lanes live"
                                }
                            }
                            sending = false
                        }
                    },
                )
            }
            if (status != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = status ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status?.startsWith("Not") == true || status?.contains("No watch") == true) {
                        Ink.Muted
                    } else {
                        Ink.Battery
                    },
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
    onUpdate: (Face) -> Unit,
) {
    Column {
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
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Ink.Text else Color.Transparent)
                                    .clickable { onUpdate(face.copy(handColor = tone.argb)) }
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
                // each from the name now in it.
                listOf(-1 to "↑", 1 to "↓").forEach { (step, glyph) ->
                    val target = index + step
                    val free = target in face.lanes.indices
                    Text(
                        text = glyph,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (free) Ink.Text else Ink.Muted.copy(alpha = 0.35f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = free) {
                                onUpdate(face.withLaneMoved(index, target))
                            }
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
                // The lane sits where the design puts it, so the only other edit
                // left is clearing this position.
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Text,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onUpdate(face.withLane(index, null)) }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                )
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
    }
}

@Composable
private fun WatchTab(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    report: WatchReport?,
    checking: Boolean,
    onCheck: () -> Unit,
) {
    Column {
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
        val drain = BatteryEstimate.drainPerHour(face)
        KeepsakeCard {
            Text("Watch battery", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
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
            Text("Two lanes, one face", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            Spacer(Modifier.height(8.dp))
            Text(
                "Wear OS 5.1 ships Watch Face Format v3, and picking photos on the watch only arrives in v4. " +
                    "Keepsake keeps the photo on the phone: a live lane for editing, and the Lean lane that flattens " +
                    "this dial to one static, battery-first face.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Install crops and treats this photo, then pushes it over the Wearable Data Layer to the " +
                    "Keepsake watch face. The seven complication lanes there are filled from the watch's own picker.",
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
                    "and one tap on that lane on the watch picks the app the name asks for.",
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
