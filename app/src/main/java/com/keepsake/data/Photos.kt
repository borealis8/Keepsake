package com.keepsake.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract

/**
 * The decode the face previews use. One constant because the debug exporter
 * renders its preview frame from the same decode: if the screens changed size
 * and the exporter did not, the two frames would differ for a reason that has
 * nothing to do with the push.
 */
const val PHOTO_PREVIEW_PX = 900

/**
 * Reads photos from a folder the user picked with the system folder picker
 * (Storage Access Framework). No storage permission is requested or needed.
 */
/**
 * Whether the folder the user picked is still readable. Android drops a
 * persisted grant after some updates, reboots and cache clears, and the app then
 * shows an empty folder with no reason; this names the reason.
 */
enum class FolderAccess {
    /** No folder picked yet. */
    None,

    /** The grant is held, so the folder can be read. */
    Granted,

    /** A folder is stored but Android no longer grants access to it. */
    Lost,
}

object Photos {

    /** The grant this app holds for [uri], read from the persisted permissions. */
    fun access(context: Context, uri: String?): FolderAccess {
        if (uri.isNullOrBlank()) return FolderAccess.None
        val held = runCatching { context.contentResolver.persistedUriPermissions }.getOrNull()
            ?: return FolderAccess.Lost
        val granted = held.any { it.isReadPermission && it.uri.toString() == uri }
        return if (granted) FolderAccess.Granted else FolderAccess.Lost
    }

    fun list(context: Context, tree: Uri): List<PhotoRef> {
        val result = mutableListOf<PhotoRef>()
        runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: "photo"
                    val mime = cursor.getString(2) ?: ""
                    val looksLikeImage = mime.startsWith("image/") || name.hasImageExtension()
                    if (!looksLikeImage) continue
                    val documentUri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
                    result += PhotoRef(documentUri.toString(), name)
                }
            }
        }
        return result
    }

    fun folderLabel(context: Context, tree: Uri): String {
        val raw = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull().orEmpty()
        val tail = raw.substringAfterLast(':').trim()
        if (tail.isNotEmpty()) return tail
        return "Folder"
    }

    /**
     * Decodes at most a small multiple of [target] pixels on the short edge, so a
     * 48 MP camera JPEG is never held whole in memory. ImageDecoder applies the
     * camera's EXIF orientation itself. From Android 12 the decode is converted
     * to sRGB, so a Display P3 photo is not drawn washed out beside the dial's
     * sRGB text.
     */
    fun decode(context: Context, uri: String, target: Int): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val smallest = minOf(info.size.width, info.size.height).coerceAtLeast(1)
            val sample = (smallest / target).coerceAtLeast(1)
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)) }
            }
        }
    }.getOrNull()

    private fun String.hasImageExtension(): Boolean {
        val lower = lowercase()
        return IMAGE_EXTENSIONS.any { lower.endsWith(it) }
    }

    private val IMAGE_EXTENSIONS = listOf(
        ".jpg", ".jpeg", ".png", ".webp", ".heic", ".heif", ".gif", ".bmp", ".avif",
    )
}
