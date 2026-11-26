package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.keepsake.data.Complication
import com.keepsake.data.Face
import com.keepsake.data.SyncResult
import com.keepsake.data.Treatment
import com.keepsake.data.WearSync
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.launch

private val HAND_TONES = listOf(
    Color(0xFFE9B98A),
    Color(0xFFF6F1E9),
    Color(0xFF8FC1AE),
)

@Composable
fun DetailScreen(
    face: Face,
    onBack: () -> Unit,
    onLean: () -> Unit,
    onUpdate: (Face) -> Unit,
    onSetActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val bitmap = rememberPhoto(face.photoUri, 900)
    var tab by remember { mutableStateOf("Design") }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var status by remember(face.id) { mutableStateOf<String?>(null) }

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
            Text(face.name, style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            Spacer(Modifier.weight(1f))
            if (face.leanInstalled) {
                Text("LEAN", style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
                Spacer(Modifier.width(8.dp))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Ink.Muted)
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

            StageBox(Modifier.height(214.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(164.dp),
                ) {
                    WatchPreview(face = face, photo = bitmap, modifier = Modifier.fillMaxSize())
                }
                Badge(
                    text = if (face.leanInstalled) "Lean installed" else "On watch · 3 layers",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
            if (tab == "Design") {
                DesignTab(face = face, bitmap = bitmap, onUpdate = onUpdate)
            } else {
                WatchTab(face = face, bitmap = bitmap)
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
                            status = when (val result = WearSync.push(context, face)) {
                                is SyncResult.Sent -> "On your watch: ${result.watchName}"
                                SyncResult.NoWatch -> "No watch connected yet"
                                SyncResult.NoPhoto -> "Could not read that photo"
                                is SyncResult.Failed -> "Not sent — ${result.message}"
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HAND_TONES.forEach { color ->
                    val selected = face.handColor == color.value.toLong()
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Ink.Text else Color.Transparent)
                            .clickable { onUpdate(face.copy(handColor = color.value.toLong())) }
                            .padding(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(color),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Complications", "${face.complications.size} shown")
        Spacer(Modifier.height(10.dp))
        Complication.entries.forEach { complication ->
            val shown = face.complications.contains(complication)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.Surface)
                    .clickable {
                        val next = if (shown) {
                            face.complications - complication
                        } else {
                            (face.complications + complication).take(3)
                        }
                        onUpdate(face.copy(complications = next))
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when (complication) {
                        Complication.Steps -> Icons.Filled.Star
                        Complication.Battery -> Icons.Filled.Info
                        Complication.Date -> Icons.Filled.DateRange
                    },
                    contentDescription = null,
                    tint = if (shown) Ink.Accent else Ink.Muted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = complication.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Text,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (shown) "Shown" else "Hidden",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (shown) Ink.Accent else Ink.Muted,
                )
            }
        }
    }
}

@Composable
private fun WatchTab(face: Face, bitmap: androidx.compose.ui.graphics.ImageBitmap?) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WatchState(face.copy(), bitmap, "Active", "Full colour, live complications", Modifier.weight(1f))
            WatchState(face.copy(), bitmap, "Ambient", "5% grey photo, minute ticks", Modifier.weight(1f), ambient = true)
        }
        Spacer(Modifier.height(20.dp))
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
                    "Keepsake watch face. The two complication slots there are filled from the watch's own picker.",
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
