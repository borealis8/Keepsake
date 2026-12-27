package com.keepsake.ui

import android.content.Context
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.keepsake.data.Face
import com.keepsake.data.LumaGrid
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.Photos
import com.keepsake.data.ReadabilityAdvisor
import com.keepsake.data.ReadabilitySuggestion
import com.keepsake.data.renderDialPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Measures the same cropped, treated dial the watch receives, on a small grid.
 * Only the photo, crop and treatment affect this step; clock height and shade
 * are applied afterwards in memory, so dragging the manual sliders does not
 * repeatedly decode the original.
 */
@Composable
fun rememberReadabilitySuggestion(face: Face): ReadabilitySuggestion? {
    val context = LocalContext.current
    val grid by produceState<LumaGrid?>(
        initialValue = null,
        face.photoUri,
        face.zoom,
        face.focusX,
        face.focusY,
        face.treatment,
        face.enhance,
        face.oledBlacks,
    ) {
        value = loadReadabilityGrid(context, face)
    }
    return remember(grid, face.clockY, face.shade, face.lanes) {
        grid?.let { ReadabilityAdvisor.analyze(it, face) }
    }
}

private suspend fun loadReadabilityGrid(context: Context, face: Face): LumaGrid? =
    withContext(Dispatchers.IO) {
        val source = Photos.decode(context, face.photoUri, PHOTO_PREVIEW_PX)
            ?: return@withContext null
        try {
            val size = 64
            val dial = renderDialPhoto(source, face, size) ?: return@withContext null
            try {
                val pixels = IntArray(size * size)
                dial.getPixels(pixels, 0, size, 0, 0, size, size)
                val values = FloatArray(size * size) { index ->
                    val pixel = pixels[index]
                    (0.2126f * Color.red(pixel) +
                        0.7152f * Color.green(pixel) +
                        0.0722f * Color.blue(pixel)) / 255f
                }
                LumaGrid(size, size, values)
            } finally {
                dial.recycle()
            }
        } finally {
            source.recycle()
        }
    }
