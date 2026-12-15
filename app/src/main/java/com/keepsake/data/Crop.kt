package com.keepsake.data

import kotlin.math.min
import kotlin.math.roundToInt

/** The square of the source photo a face shows, in source-pixel coordinates. */
data class CropSquare(val left: Int, val top: Int, val side: Int)

/**
 * The only crop in the app. The wrist preview, the watch export and the
 * on-screen preview all cut this square, so none of them can drift apart.
 *
 * At zoom 1 [side] is the photo's short edge, which still leaves the whole long
 * edge to pan across, so focus matters even without zooming in.
 */
fun cropSquare(face: Face, width: Int, height: Int): CropSquare {
    if (width <= 0 || height <= 0) return CropSquare(0, 0, 0)
    val shortest = min(width, height)
    val zoom = face.zoom.coerceIn(1f, 3f)
    val side = (shortest / zoom).roundToInt().coerceIn(1, shortest)
    val left = ((width - side) * face.focusX.coerceIn(0f, 1f))
        .roundToInt()
        .coerceIn(0, width - side)
    val top = ((height - side) * face.focusY.coerceIn(0f, 1f))
        .roundToInt()
        .coerceIn(0, height - side)
    return CropSquare(left, top, side)
}
