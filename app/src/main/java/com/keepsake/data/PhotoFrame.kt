package com.keepsake.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect

/**
 * The photo as the app draws it inside the dial: the one crop, the one colour
 * matrix, scaled to a square of [size]. This is the whole of the visual
 * pipeline; what a push adds on top is posterising and encoding, and what the
 * debug exporter adds on top is nothing at all — which is how the two can be
 * diffed against each other.
 *
 * Null only when the photo has no usable crop, which a decoded bitmap cannot
 * produce.
 */
fun renderDialPhoto(source: Bitmap, face: Face, size: Int): Bitmap? {
    val crop = cropSquare(face, source.width, source.height)
    if (crop.side <= 0) return null

    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    // Enhance is measured on the photo being drawn, not on a fixed setting, so
    // the same numbers reach the wrist and the preview.
    val tone = if (face.enhance) PhotoTone.of(source) else null
    paint.colorFilter = photoMatrix(face.treatment, tone, face.oledBlacks)
        ?.let { ColorMatrixColorFilter(ColorMatrix(it.copyOf())) }
    Canvas(out).drawBitmap(
        source,
        Rect(crop.left, crop.top, crop.left + crop.side, crop.top + crop.side),
        Rect(0, 0, size, size),
        paint,
    )
    return out
}
