package com.keepsake.ui

import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.keepsake.data.FaceStore
import com.keepsake.data.PhotoRef
import com.keepsake.data.Photos
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_TILES = 36

@Composable
fun FoldersScreen(
    store: FaceStore,
    onPickFolder: () -> Unit,
    onOpenPhoto: (PhotoRef) -> Unit,
) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<PhotoRef>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    // Retry changes this key because re-setting the same folder URI is a no-op.
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(store.folderUri, reload) {
        val uri = store.folderUri
        if (uri == null) {
            photos = emptyList()
            return@LaunchedEffect
        }
        loading = true
        photos = withContext(Dispatchers.IO) { Photos.list(context, Uri.parse(uri)) }
        loading = false
    }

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
                Eyebrow(
                    text = if (store.folderUri == null) "No folder connected" else "${photos.size} photos · read only",
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(6.dp))
                Text("Folders", style = MaterialTheme.typography.headlineLarge, color = Ink.Text)
            }
            PrimaryButton("Add", onClick = onPickFolder, icon = Icons.Filled.Add)
        }
        Spacer(Modifier.height(20.dp))

        KeepsakeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("New photos become faces", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                    Text(
                        "One face per shoot, one per day",
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Muted,
                    )
                }
                Switch(
                    checked = store.autoFace,
                    onCheckedChange = { store.updateAutoFace(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Ink.OnPrimary,
                        checkedTrackColor = Ink.Primary,
                        uncheckedThumbColor = Ink.Muted,
                        uncheckedTrackColor = Ink.Surface2,
                        uncheckedBorderColor = Ink.Border,
                    ),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Keepsake builds a face when a folder gets 8+ new photos, then leaves it alone until you ask for another. " +
                    "This build does the check when you open the folder.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(16.dp))

        if (store.folderUri == null) {
            KeepsakeCard(background = Ink.Surface2) {
                Text("Choose where photos come from", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Point Keepsake at a folder in Google Photos, Files or your camera roll. Access is read-only and stays on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Muted,
                )
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Pick a folder", onClick = onPickFolder)
            }
        } else {
            KeepsakeCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            store.folderName ?: "Folder",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink.Text,
                        )
                        Text(
                            if (loading) "Reading photos…" else "${photos.size} photos · ${if (photos.size > MAX_TILES) "showing $MAX_TILES" else "all shown"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.Muted,
                        )
                    }
                    GhostButton("Change", onClick = onPickFolder)
                }
                Spacer(Modifier.height(12.dp))

                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = Ink.Primary, strokeWidth = 2.dp)
                    }
                } else if (photos.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "No photos in this folder. Try the camera roll or a different album.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Ink.Muted,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton("Retry", onClick = { reload++ })
                    }
                } else {
                    photos.take(MAX_TILES).chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { photo ->
                                PhotoTile(
                                    photo = photo,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenPhoto(photo) },
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pick any photo to turn it into a face.",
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
private fun PhotoTile(photo: PhotoRef, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bitmap = rememberPhoto(photo.uri, 320)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Ink.Surface2)
            .clickable { onClick() },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
