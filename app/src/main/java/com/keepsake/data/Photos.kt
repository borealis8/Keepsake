package com.keepsake.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Reads photos from a folder the user picked with the system folder picker
 * (Storage Access Framework). No storage permission is requested or needed.
 */
object Photos {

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

    fun decode(context: Context, uri: String, target: Int): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val smallest = minOf(info.size.width, info.size.height).coerceAtLeast(1)
            val sample = (smallest / target).coerceAtLeast(1)
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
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
