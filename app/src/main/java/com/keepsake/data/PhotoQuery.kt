package com.keepsake.data

/**
 * Filename search over the photos a folder listed.
 *
 * Pure on purpose: the grid itself needs a folder grant, but the matching rule
 * is the part that can be wrong, so it lives where a JVM test can pin it down.
 * A blank query returns the folder untouched, and matching ignores case because
 * a camera roll mixes "IMG_2031.JPG" with "img_2031.jpg".
 */
object PhotoQuery {
    fun filter(photos: List<PhotoRef>, query: String): List<PhotoRef> {
        val needle = query.trim()
        if (needle.isEmpty()) return photos
        return photos.filter { it.name.contains(needle, ignoreCase = true) }
    }
}
