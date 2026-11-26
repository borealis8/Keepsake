package com.keepsake.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.keepsake.data.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes a folder photo off the main thread and remembers it for this size. */
@Composable
fun rememberPhoto(uri: String?, target: Int = 720): ImageBitmap? {
    val context: Context = LocalContext.current
    val state = produceState<ImageBitmap?>(initialValue = null, uri, target) {
        value = withContext(Dispatchers.IO) {
            uri?.let { Photos.decode(context, it, target)?.asImageBitmap() }
        }
    }
    return state.value
}
