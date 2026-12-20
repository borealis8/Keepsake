package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keepsake.data.Face
import com.keepsake.data.FaceStore
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.Removal
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.delay

@Composable
fun FacesScreen(
    store: FaceStore,
    onNewFace: () -> Unit,
    onOpenFace: (String) -> Unit,
) {
    val active = store.activeFace()
    val heroPhoto = rememberPhoto(active?.photoUri, PHOTO_PREVIEW_PX)

    Box(Modifier.fillMaxSize()) {
        EnlargerCone(height = 320.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Eyebrow("Faces", Ink.Muted)
            Spacer(Modifier.height(8.dp))
            Text(
                text = active?.name ?: "Faces",
                fontSize = 40.sp,
                lineHeight = 41.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.2).sp,
                color = Ink.Text,
            )

            // A delete made on the face screen lands here, because that is where
            // the wearer returns to. One removal stays reversible until the bar
            // is dismissed or replaced.
            store.lastRemoval?.let { removal ->
                // The window closes on its own: a bar that waits for a tap stays
                // on the list forever and sits where the next thing goes.
                LaunchedEffect(removal) {
                    val left = removal.expiresAt - System.currentTimeMillis()
                    if (left > 0) delay(left)
                    store.expireRemoval()
                }
                Spacer(Modifier.height(16.dp))
                UndoBar(
                    label = removalLabel(removal),
                    onUndo = { store.undo() },
                    onDismiss = { store.dismissRemoval() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                HeroDial(face = active, photo = heroPhoto)
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = if (active == null) "No face yet" else "Active: ${active.name}",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                color = Ink.Text,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pixel Watch · Live and Lean",
                style = MaterialTheme.typography.bodyLarge,
                color = Ink.Muted,
            )

            val previous = store.previousActiveId?.let { id -> store.face(id) }
            if (previous != null && previous.id != active?.id) {
                Spacer(Modifier.height(14.dp))
                SecondaryButton(
                    label = "Restore ${previous.name}",
                    onClick = { store.restorePrevious() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Brings back the face you had active before this one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }

            val ordered = store.faces.sortedByDescending { it.favorite }
            if (ordered.isNotEmpty()) {
                Spacer(Modifier.height(32.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Eyebrow("Faces", Ink.Muted)
                    Eyebrow(
                        "${store.faces.size} ${if (store.faces.size == 1) "face" else "faces"}",
                        Ink.Muted,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ordered.forEach { face ->
                        FaceCard(
                            face = face,
                            onClick = { onOpenFace(face.id) },
                            onFavorite = { store.toggleFavorite(face.id) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
            PrimaryButton(
                label = if (active == null) "Choose a folder" else "Build a face",
                onClick = onNewFace,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(96.dp))
        }
    }
}

private fun removalLabel(removal: Removal): String =
    if (removal.faces.size == 1) {
        "“${removal.faces.first().name}” deleted"
    } else {
        "${removal.faces.size} faces deleted"
    }

/**
 * The active face, drawn by the same renderer the wrist gets, inside the gold
 * crop ring. The hero used to set its own big clock over the photo: a face with
 * six complications, a teal hand and a hand-style second looked like a plain
 * photo until you opened it.
 */
@Composable
private fun HeroDial(
    face: Face?,
    photo: androidx.compose.ui.graphics.ImageBitmap?,
) {
    Box(
        modifier = Modifier
            .size(256.dp)
            .border(1.dp, Ink.Accent.copy(alpha = 0.4f), CircleShape)
            .padding(1.dp)
            .border(1.dp, Ink.Accent, CircleShape)
            .padding(1.dp)
            .clip(CircleShape)
            .background(Ink.Surface2),
        contentAlignment = Alignment.Center,
    ) {
        if (face != null) {
            WatchPreview(
                face = face,
                photo = photo,
                modifier = Modifier.fillMaxSize(),
                showCase = false,
            )
        } else {
            Text(
                text = "No face yet",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
            )
        }
    }
}

@Composable
private fun FaceCard(face: Face, onClick: () -> Unit, onFavorite: () -> Unit) {
    val photo = rememberPhoto(face.photoUri, 400)
    Column(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Ink.Surface2)
            .border(1.dp, Ink.Border, RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Open ${face.name}") { onClick() },
    ) {
        Box(
            modifier = Modifier
                .width(156.dp)
                .height(144.dp)
                .background(Ink.Surface3),
        ) {
            if (photo != null) {
                // Same crop and treatment as the hero and the wrist render, so a
                // Mono face's tile cannot look like a Full one.
                CroppedPhoto(face = face, photo = photo, modifier = Modifier.fillMaxSize())
            }
            IconButton(
                onClick = onFavorite,
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = if (face.favorite) {
                        "Remove ${face.name} from favourites"
                    } else {
                        "Mark ${face.name} as a favourite"
                    },
                    tint = if (face.favorite) Ink.Accent else Ink.Muted.copy(alpha = 0.55f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(
                text = face.name,
                fontSize = 16.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                color = Ink.Text,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${face.complications.size} " +
                    if (face.complications.size == 1) "complication" else "complications",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Muted,
                maxLines = 1,
            )
        }
    }
}

