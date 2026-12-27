package com.keepsake

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.keepsake.data.FaceStore
import com.keepsake.data.PhotoRef
import com.keepsake.data.Photos
import com.keepsake.data.TransferStore
import com.keepsake.ui.AutoResumeTransfers
import com.keepsake.ui.ComposeScreen
import com.keepsake.ui.DetailScreen
import com.keepsake.ui.FacesScreen
import com.keepsake.ui.FoldersScreen
import com.keepsake.ui.KeepsakeNav
import com.keepsake.ui.LeanScreen
import com.keepsake.ui.SettingsScreen
import com.keepsake.ui.theme.Ink
import com.keepsake.ui.theme.KeepsakeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KeepsakeTheme {
                val store = remember { FaceStore(applicationContext) }
                KeepsakeApp(store)
            }
        }
    }
}

sealed interface Route {
    data object Faces : Route
    data object Folders : Route
    data class Compose(val photo: PhotoRef) : Route
    data class Detail(val faceId: String) : Route
    data class Lean(val faceId: String) : Route
    data object Settings : Route
}

@Composable
fun KeepsakeApp(store: FaceStore) {
    val context = LocalContext.current
    val transfers = remember { TransferStore(context) }
    AutoResumeTransfers(context, transfers)
    var route by remember { mutableStateOf<Route>(Route.Faces) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            store.setFolder(uri.toString(), Photos.folderLabel(context, uri))
            route = Route.Folders
        }
    }

    val onRoot = route is Route.Faces || route is Route.Folders || route is Route.Settings

    BackHandler(enabled = !onRoot) {
        route = when (route) {
            is Route.Compose -> Route.Folders
            is Route.Detail -> Route.Faces
            is Route.Lean -> Route.Faces
            else -> Route.Faces
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink.Background)
            .safeDrawingPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (val current = route) {
                    Route.Faces -> FacesScreen(
                        store = store,
                        onNewFace = { route = Route.Folders },
                        onOpenFace = { route = Route.Detail(it) },
                    )

                    Route.Folders -> FoldersScreen(
                        store = store,
                        onPickFolder = { folderPicker.launch(null) },
                        onOpenPhoto = { route = Route.Compose(it) },
                    )

                    is Route.Compose -> ComposeScreen(
                        photo = current.photo,
                        photos = remember(store.folderUri) {
                            store.folderUri?.let { tree ->
                                runCatching { Photos.list(context, Uri.parse(tree)) }
                                    .getOrDefault(emptyList())
                            } ?: emptyList()
                        },
                        folderName = store.folderName,
                        onBack = { route = Route.Folders },
                        onSave = { face ->
                            store.upsert(face)
                            store.activate(face.id)
                            route = Route.Detail(face.id)
                        },
                    )

                    is Route.Detail -> {
                        val face = store.face(current.faceId)
                        if (face == null) {
                            LaunchedEffect(current.faceId) { route = Route.Faces }
                        } else {
                            DetailScreen(
                                face = face,
                                transfers = transfers,
                                onBack = { route = Route.Faces },
                                onLean = { route = Route.Lean(face.id) },
                                onUpdate = { store.upsert(it) },
                                onSetActive = { store.activate(face.id) },
                                onDelete = {
                                    store.delete(face.id)
                                    route = Route.Faces
                                },
                                onDuplicate = {
                                    store.duplicate(face.id)?.let { route = Route.Detail(it.id) }
                                },
                            )
                        }
                    }

                    is Route.Lean -> {
                        val face = store.face(current.faceId)
                        if (face == null) {
                            LaunchedEffect(current.faceId) { route = Route.Faces }
                        } else {
                            LeanScreen(
                                face = face,
                                transfers = transfers,
                                onBack = { route = Route.Detail(face.id) },
                                onUpdate = {
                                    store.upsert(it)
                                    store.activate(it.id)
                                },
                            )
                        }
                    }

                    Route.Settings -> SettingsScreen(
                        store = store,
                        onPickFolder = { folderPicker.launch(null) },
                    )
                }
            }

            if (route is Route.Faces || route is Route.Folders || route is Route.Settings || route is Route.Lean) {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    KeepsakeNav(
                        current = when (route) {
                            is Route.Lean -> "lean"
                            Route.Folders -> "folders"
                            Route.Settings -> "settings"
                            else -> "faces"
                        },
                        hasFace = store.faces.isNotEmpty(),
                        onFaces = { route = Route.Faces },
                        onFolders = { route = Route.Folders },
                        onLean = {
                            val id = store.activeFace()?.id
                            route = if (id != null) Route.Lean(id) else Route.Folders
                        },
                        onSettings = { route = Route.Settings },
                    )
                }
            }
        }
    }
}
