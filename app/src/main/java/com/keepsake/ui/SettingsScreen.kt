package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.keepsake.BuildConfig
import com.keepsake.data.FaceStore
import com.keepsake.data.FolderAccess
import com.keepsake.data.Photos
import com.keepsake.ui.theme.Ink

@Composable
fun SettingsScreen(
    store: FaceStore,
    onPickFolder: () -> Unit,
) {
    val context = LocalContext.current
    // The grant is not the app's to keep: Android can drop it, and the folder then
    // reads as empty with nothing on screen to say why.
    val access = remember(store.folderUri) { Photos.access(context, store.folderUri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(18.dp))
        Eyebrow("Keepsake ${BuildConfig.VERSION_NAME}")
        Spacer(Modifier.height(6.dp))
        Text("Settings", style = MaterialTheme.typography.headlineLarge, color = Ink.Text)
        Spacer(Modifier.height(20.dp))

        KeepsakeCard {
            Text("Photos", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(6.dp))
            Text(
                store.folderName ?: "No folder connected",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text,
            )
            Text(
                if (store.folderUri == null) "Tap to pick where photos come from" else "${store.faces.size} faces built from this folder",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
            if (access == FolderAccess.Lost) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Android no longer grants access to this folder. It can drop the grant after an update, a reboot or a cache clear, and the folder then reads as empty. Pick the folder again to restore it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (access == FolderAccess.Lost) {
                    PrimaryButton("Pick it again", onClick = onPickFolder)
                } else {
                    SecondaryButton("Change folder", onClick = onPickFolder)
                }
                if (store.folderUri != null && access != FolderAccess.Lost) {
                    GhostButton("Disconnect", onClick = { store.setFolder(null, null) })
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        KeepsakeCard {
            Text("Where your photos live", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(6.dp))
            Text(
                "Keepsake reads photos through Android's folder picker and never copies them off the phone. " +
                    "Faces are stored as small JSON records in the app's private storage; what you see in the preview " +
                    "is decoded from your folder each time it is shown.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(12.dp))
        KeepsakeCard(background = Ink.BatterySurface, border = Ink.BatteryBorder) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZapIcon(size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("Lean is a projection", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "The percentages on the Lean tab are modelled from the four switches you can see, not measured on your " +
                    "watch. A real Wear OS build would report battery use back nightly and replace the model with data.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
        }

        Spacer(Modifier.height(12.dp))
        KeepsakeCard {
            Text("What this version adds", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "Undo after a delete, back in its place in the list.",
                    "Make a copy of a face, then change the copy.",
                    "Search a folder by photo name.",
                    "A warning when Android has dropped the folder grant.",
                ).forEach { line ->
                    Row {
                        Text("·", style = MaterialTheme.typography.bodySmall, color = Ink.Primary)
                        Spacer(Modifier.width(8.dp))
                        Text(line, style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        KeepsakeCard {
            Text("This build", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(6.dp))
            Text(
                "Designer for Pixel Watch (Wear OS 5.1 and below). Install pushes the flattened photo and settings " +
                    "to the Keepsake watch face on a paired watch; the watch APK is built from the wear module.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.Muted,
            )
            if (store.faces.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Ink.Surface2, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Delete all faces", style = MaterialTheme.typography.bodyMedium, color = Ink.Muted)
                    // One removal, so Undo on the faces screen brings every face back.
                    GhostButton("Clear", onClick = { store.clearFaces() })
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
