package com.keepsake.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manual crop export, for a compatible system photo watch face where one is
 * available. This is the fallback when the canvas face cannot be used: it writes
 * only the 384 x 384 background, with the clock and lanes left to the watch face
 * renderer. The JPEG is rebuilt from pixels, so it carries no EXIF and no
 * location metadata, and the original in the source folder is never touched.
 */
object ManualExport {
    const val FOLDER = "Pictures/Keepsake"

    suspend fun save(context: Context, face: Face): String? = withContext(Dispatchers.IO) {
        val dial = WearSync.dialPhoto(context, face) ?: return@withContext null
        try {
            // The dial's own shade, so a system photo face with light digits
            // starts from the same darkened background the preview shows.
            if (face.shade > 0f) {
                val veil = Canvas(dial)
                veil.drawColor(Color.argb((face.shade.coerceIn(0f, 0.85f) * 255f).toInt(), 0, 0, 0))
            }
            val safeName = face.name.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .ifBlank { "face" }
            val fileName = "keepsake-$safeName.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            // Compress to memory first, then strip every metadata segment so
            // the file that reaches the gallery carries no EXIF or location
            // data even if an encoder added any.
            val buffer = java.io.ByteArrayOutputStream()
            if (!dial.compress(Bitmap.CompressFormat.JPEG, 92, buffer)) {
                return@withContext null
            }
            val raw = stripJpegMetadata(buffer.toByteArray())
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null
            val written = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(raw)
                    out.flush()
                    true
                } ?: false
            }.getOrDefault(false)
            if (!written) {
                runCatching { resolver.delete(uri, null, null) }
                return@withContext null
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "$FOLDER/$fileName"
        } finally {
            if (!dial.isRecycled) dial.recycle()
        }
    }
}
