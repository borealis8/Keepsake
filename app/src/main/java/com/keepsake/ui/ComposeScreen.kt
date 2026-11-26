package com.keepsake.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.keepsake.data.Complication
import com.keepsake.data.Face
import com.keepsake.data.FaceLayout
import com.keepsake.data.PhotoRef
import com.keepsake.data.Treatment
import com.keepsake.ui.theme.Ink
import java.util.Locale
import java.util.UUID

private val HAND_COLORS = listOf(
    "Sand" to Color(0xFFE9B98A),
    "Chalk" to Color(0xFFF6F1E9),
    "Sage" to Color(0xFF8FC1AE),
)

@Composable
fun ComposeScreen(
    photo: PhotoRef,
    onBack: () -> Unit,
    onSave: (Face) -> Unit,
) {
    val faceId = remember { UUID.randomUUID().toString() }
    val suggestedName = remember {
        photo.name.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .replaceFirstChar { it.uppercase() }
            .ifBlank { "New face" }
    }
    var draft by remember {
        mutableStateOf(Face(id = faceId, name = suggestedName, photoUri = photo.uri))
    }
    var ambient by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    val bitmap = rememberPhoto(photo.uri, 900)

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink.Text)
                }
                Text("New face", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
            }
            Row(
                modifier = Modifier.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = draft.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                    modifier = Modifier.width(96.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            StageBox(Modifier.height(292.dp)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(206.dp)
                        .pointerInput(draft.zoom) {
                            detectTapGestures { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                draft = draft.copy(
                                    focusX = (offset.x / w).coerceIn(0f, 1f),
                                    focusY = (offset.y / h).coerceIn(0f, 1f),
                                )
                            }
                        },
                ) {
                    WatchPreview(
                        face = draft,
                        photo = bitmap,
                        modifier = Modifier.fillMaxSize(),
                        ambient = ambient,
                    )
                }
                Badge(
                    text = if (ambient) "Ambient preview" else "Live preview",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                )
            }

            Spacer(Modifier.height(16.dp))
            SegmentedTabs(
                tabs = listOf("Layout", "Colour", "Type"),
                selected = tab,
                onSelect = { tab = it },
            )

            Spacer(Modifier.height(16.dp))
            when (tab) {
                0 -> LayoutTab(
                    draft = draft,
                    onLayout = { draft = draft.copy(layout = it) },
                    onZoom = { draft = draft.copy(zoom = it) },
                )
                1 -> TreatmentTab(
                    face = draft,
                    bitmap = bitmap,
                    onTreatment = { draft = draft.copy(treatment = it) },
                )
                else -> TypeTab(
                    draft = draft,
                    onHandColor = { draft = draft.copy(handColor = it) },
                    onToggleComplication = { complication -> draft = toggle(draft, complication) },
                )
            }
            Spacer(Modifier.height(20.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GhostButton(
                label = if (ambient) "Show active" else "Ambient",
                onClick = { ambient = !ambient },
            )
            Spacer(Modifier.weight(1f))
            PrimaryButton(label = "Save face", onClick = { onSave(draft) })
        }
    }
}

@Composable
private fun SegmentedTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Ink.Surface, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) Ink.Surface3 else Color.Transparent)
                    .let { if (isSelected) it else it }
                    .pointerInput(index) { detectTapGestures { onSelect(index) } }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) Ink.Text else Ink.Muted,
                )
            }
        }
    }
}

@Composable
private fun LayoutTab(
    draft: Face,
    onLayout: (FaceLayout) -> Unit,
    onZoom: (Float) -> Unit,
) {
    Column {
        SectionHeader("Layout")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FaceLayout.entries.forEach { layout ->
                Chip(
                    label = layout.label,
                    selected = draft.layout == layout,
                    onClick = { onLayout(layout) },
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Focus point", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Text("Tap the dial to reframe", style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Zoom", style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
            Slider(
                value = draft.zoom,
                onValueChange = onZoom,
                valueRange = 1f..2.5f,
                colors = SliderDefaults.colors(
                    thumbColor = Ink.Primary,
                    activeTrackColor = Ink.Primary,
                    inactiveTrackColor = Ink.Border,
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            Text(
                text = String.format(Locale.US, "%.1f×", draft.zoom),
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Text,
            )
        }
    }
}

@Composable
private fun TreatmentTab(face: Face, bitmap: androidx.compose.ui.graphics.ImageBitmap?, onTreatment: (Treatment) -> Unit) {
    Column {
        SectionHeader("Photo treatment", "Applied on the phone")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Treatment.entries.forEach { treatment ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(treatment) {
                            detectTapGestures { onTreatment(treatment) }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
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
        Spacer(Modifier.height(10.dp))
        Text(
            "Full keeps the photo as shot. Dim pulls it down for OLED. Bloom lifts the warm highlights. Mono strips the colour for ambient-friendly dials.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
    }
}

@Composable
private fun TypeTab(
    draft: Face,
    onHandColor: (Long) -> Unit,
    onToggleComplication: (Complication) -> Unit,
) {
    Column {
        SectionHeader("Hands and numerals")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HAND_COLORS.forEach { (label, color) ->
                val selected = draft.handColor == color.value.toLong()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(color)
                            .pointerInput(label) {
                                detectTapGestures { onHandColor(color.value.toLong()) }
                            },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) Ink.Text else Ink.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        SectionHeader("Complications", "${draft.complications.size} shown")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Complication.entries.forEach { complication ->
                Chip(
                    label = complication.label,
                    selected = draft.complications.contains(complication),
                    onClick = { onToggleComplication(complication) },
                    accent = Ink.Accent,
                )
            }
        }
    }
}

private fun toggle(face: Face, complication: Complication): Face {
    val next = if (face.complications.contains(complication)) {
        face.complications - complication
    } else {
        face.complications + complication
    }
    return face.copy(complications = next.take(3))
}
