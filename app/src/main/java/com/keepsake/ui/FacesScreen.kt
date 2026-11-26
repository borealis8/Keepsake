package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.keepsake.data.Face
import com.keepsake.data.FaceStore
import com.keepsake.ui.theme.Ink

@Composable
fun FacesScreen(
    store: FaceStore,
    onNewFace: () -> Unit,
    onOpenFace: (String) -> Unit,
    onOpenLean: (String) -> Unit,
    onOpenFolders: () -> Unit,
) {
    val active = store.activeFace()
    val activePhoto = rememberPhoto(active?.photoUri, 640)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Eyebrow(if (store.folderUri == null) "Pixel Watch · no folder yet" else "Pixel Watch · connected", Ink.Accent)
                Spacer(Modifier.height(6.dp))
                Text("Faces", style = MaterialTheme.typography.headlineLarge, color = Ink.Text)
            }
            PrimaryButton("New face", onClick = onNewFace, icon = Icons.Filled.Add)
        }
        Spacer(Modifier.height(20.dp))

        if (active == null) {
            KeepsakeCard {
                Text("No faces yet", style = MaterialTheme.typography.titleLarge, color = Ink.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pick a folder of photos and Keepsake turns one of them into a dial you can wear.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Choose a folder", onClick = onOpenFolders, icon = KeepsakeIcons.Folder)
            }
        } else {
            KeepsakeCard(onClick = { onOpenFace(active.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(112.dp)) {
                        WatchPreview(
                            face = active,
                            photo = activePhoto,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Eyebrow("On your watch", Ink.Muted)
                        Spacer(Modifier.height(4.dp))
                        Text(active.name, style = MaterialTheme.typography.headlineSmall, color = Ink.Text)
                        Spacer(Modifier.height(2.dp))
                        Text(active.subtitle, style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
                        if (active.leanInstalled) {
                            Spacer(Modifier.height(6.dp))
                            Text("LEAN INSTALLED", style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SecondaryButton("Edit", onClick = { onOpenFace(active.id) })
                            GhostButton("Lean", onClick = { onOpenLean(active.id) }, color = Ink.Battery)
                        }
                    }
                }
            }
        }

        if (store.faces.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            SectionHeader("From your folders", "${store.faces.size} faces")
            Spacer(Modifier.height(12.dp))
            store.faces.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { face ->
                        FaceTile(
                            face = face,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFace(face.id) },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        Spacer(Modifier.height(6.dp))
        KeepsakeCard(background = Ink.Surface2, onClick = onOpenFolders) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = KeepsakeIcons.Folder,
                    contentDescription = null,
                    tint = Ink.Accent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = store.folderName ?: "No folder yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink.Text,
                    )
                    Text(
                        text = if (store.folderUri == null) {
                            "Tap to choose where photos come from"
                        } else {
                            "Tap to change the folder"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun FaceTile(face: Face, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val photo = rememberPhoto(face.photoUri, 360)
    Column(modifier = modifier.clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Ink.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            WatchPreview(
                face = face,
                photo = photo,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                showCase = false,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(face.name, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
        Text(
            "${face.treatment.label} · ${face.complications.size} complications",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
    }
}
