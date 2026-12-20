package com.keepsake.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keepsake.data.Complication
import com.keepsake.data.Face
import com.keepsake.data.FaceLayout
import com.keepsake.data.HandTone
import com.keepsake.data.LANES
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.PhotoRef
import com.keepsake.data.Treatment
import com.keepsake.ui.theme.Ink
import java.util.UUID

@Composable
fun ComposeScreen(
    photo: PhotoRef,
    photos: List<PhotoRef> = emptyList(),
    folderName: String? = null,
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
    val bitmap = rememberPhoto(draft.photoUri, PHOTO_PREVIEW_PX)
    val index = photos.indexOfFirst { it.uri == draft.photoUri }
    val draftPhotoName = photos.firstOrNull { it.uri == draft.photoUri }?.name ?: photo.name
    val heading = buildString {
        if (folderName != null) {
            append(folderName)
            append(", ")
        }
        if (photos.isNotEmpty() && index >= 0) {
            append("${index + 1} of ${photos.size} selected")
        } else {
            append(draft.name)
        }
    }

    Box(Modifier.fillMaxSize()) {
        EnlargerCone(height = 288.dp)

        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 20.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Ink.Text,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = heading,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp,
                    color = Ink.Text,
                )

                Spacer(Modifier.height(24.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CropDial(
                        face = draft,
                        bitmap = bitmap,
                        onFocus = { x, y ->
                            draft = draft.copy(focusX = x, focusY = y)
                        },
                        onDrag = { dx, dy ->
                            draft = draft.copy(
                                focusX = (draft.focusX - dx * 0.6f).coerceIn(0f, 1f),
                                focusY = (draft.focusY - dy * 0.6f).coerceIn(0f, 1f),
                            )
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = buildString {
                        append(draftPhotoName)
                        if (bitmap != null) append(", ${bitmap.width} x ${bitmap.height}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (photos.size > 1) {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        photos.take(12).forEach { candidate ->
                            PhotoThumb(
                                photo = candidate,
                                selected = candidate.uri == draft.photoUri,
                                onClick = { draft = draft.copy(photoUri = candidate.uri) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                FramingControls(face = draft, onUpdate = { draft = it })
                Spacer(Modifier.height(20.dp))
                OptionsCard(
                    draft = draft,
                    onLayout = { draft = draft.copy(layout = it) },
                    onTreatment = { draft = draft.copy(treatment = it) },
                    onHandColor = { draft = draft.copy(handColor = it) },
                    onToggleComplication = { draft = toggle(draft, it) },
                )
                Spacer(Modifier.height(24.dp))
            }

            Hairline()
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                PrimaryButton(
                    label = "Save face",
                    onClick = { onSave(draft) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CropDial(
    face: Face,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    onFocus: (Float, Float) -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(240.dp)
            .semantics {
                contentDescription =
                    "Circular photo preview. Tap to centre the photo, drag to pan, or use the framing controls below."
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    onFocus(
                        (offset.x / w).coerceIn(0f, 1f),
                        (offset.y / h).coerceIn(0f, 1f),
                    )
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    onDrag(dragAmount.x / w, dragAmount.y / h)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Ink.Surface2),
        ) {
            if (bitmap != null) {
                // The exact square the wrist render and the watch export cut, with
                // the same treatment: what this circle frames is what the watch frames.
                CroppedPhoto(face = face, photo = bitmap, modifier = Modifier.fillMaxSize())
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Ink.Accent.copy(alpha = 0.7f)),
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Ink.Accent.copy(alpha = 0.7f)),
            )
        }
        Box(Modifier.fillMaxSize().border(1.dp, Ink.Accent, CircleShape))
    }
}

@Composable
private fun OptionsCard(
    draft: Face,
    onLayout: (FaceLayout) -> Unit,
    onTreatment: (Treatment) -> Unit,
    onHandColor: (Long) -> Unit,
    onToggleComplication: (Complication) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Ink.Surface2)
            .border(1.dp, Ink.Border, RoundedCornerShape(16.dp)),
    ) {
        FaceLayout.entries.forEach { layout ->
            OptionRow(
                label = "Layout: ${layout.label}",
                selected = draft.layout == layout,
                onClick = { onLayout(layout) },
            )
        }
        Hairline()
        Treatment.entries.forEach { treatment ->
            OptionRow(
                label = "Photo: ${treatment.label}",
                selected = draft.treatment == treatment,
                onClick = { onTreatment(treatment) },
            )
        }
        Hairline()
        OptionRow(
            label = "Complications: ${draft.complications.size} slots",
            selected = false,
            onClick = {},
            trailing = "${draft.complications.size} of $LANES",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Fourteen choices do not fit on one line any more.
            Complication.entries.chunked(3).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { complication ->
                        Chip(
                            label = complication.label,
                            selected = draft.complications.contains(complication),
                            onClick = { onToggleComplication(complication) },
                            accent = Ink.Accent,
                        )
                    }
                }
            }
            // The pills stay three to a row, so the note for a lane that names
            // another app is listed under them: only for the lanes actually picked,
            // or the grid carries seven paragraphs nobody asked to read.
            draft.complications.distinct().filter { it.hint.isNotEmpty() }.forEach { complication ->
                Row {
                    Text(
                        text = "${complication.label} · ",
                        style = MaterialTheme.typography.labelSmall,
                        color = Ink.Accent,
                    )
                    LaneHint(
                        complication = complication,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Digits",
                style = MaterialTheme.typography.bodyLarge,
                color = Ink.Text,
            )
            // Two rows, so a wider palette still reads as one group of choices.
            Column(horizontalAlignment = Alignment.End) {
                HandTone.entries.chunked(5).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { tone ->
                            val selected = draft.handColor == tone.argb
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onHandColor(tone.argb) }
                                    .semantics {
                                        contentDescription = "Digits colour ${tone.label}" +
                                            if (selected) ", selected" else ""
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(tone.argb))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) Ink.Accent else Ink.Border,
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Box(
                                            Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(Ink.Background),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun PhotoThumb(photo: PhotoRef, selected: Boolean, onClick: () -> Unit) {
    val thumb = rememberPhoto(photo.uri, 200)
    Box(
        modifier = Modifier
            .size(70.dp)
            .border(
                width = 1.dp,
                color = if (selected) Ink.Accent else Color.Transparent,
                shape = RoundedCornerShape(9.dp),
            )
            .padding(3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Ink.Surface3)
            .pointerInput(photo.uri) { detectTapGestures { onClick() } },
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun toggle(face: Face, complication: Complication): Face {
    // Lanes are positions, so picking a complication fills the first free one and
    // unpicking clears the position it holds rather than pulling the rest up.
    val held = face.lanes.indexOf(complication)
    return if (held >= 0) face.withLane(held, null) else face.addLane(complication)
}

