package com.keepsake.data

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What a photo looks like before Enhance touches it: mean luminance, how far the
 * tones spread around it, and how much colour it already carries. All three are
 * 0..1 reads of the photo's own pixels.
 */
class PhotoTone(
    val mean: Float,
    val spread: Float,
    val colour: Float,
    /**
     * How much of the frame is lit at all, 0..1. On an OLED panel that is the
     * number that costs battery in ambient mode: a pixel at #000000 draws no
     * power, so the lit fraction is a better warning than mean brightness, which
     * a small sun in a dark frame inflates.
     */
    val lit: Float,
) {
    companion object {
        private const val SAMPLE = 96

        /**
         * Measured on a [SAMPLE]-wide thumbnail, so a 12 MP photo costs one scale
         * and one array read rather than millions of getPixel calls.
         */
        fun of(bitmap: Bitmap): PhotoTone {
            val scaled = if (bitmap.width > SAMPLE) {
                val height = (SAMPLE.toFloat() * bitmap.height / bitmap.width).toInt()
                    .coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, SAMPLE, height, true)
            } else {
                bitmap
            }
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            if (scaled !== bitmap) scaled.recycle()

            var sum = 0f
            var squares = 0f
            var colour = 0f
            var lit = 0
            for (pixel in pixels) {
                val r = (pixel shr 16 and 0xFF) / 255f
                val g = (pixel shr 8 and 0xFF) / 255f
                val b = (pixel and 0xFF) / 255f
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                sum += luma
                squares += luma * luma
                colour += max(r, max(g, b)) - min(r, min(g, b))
                if (luma > 0.04f) lit++
            }
            val count = pixels.size
            val mean = sum / count
            // Two standard deviations reads as the photo's tonal span, scaled so a
            // contrasty frame lands near 0.3 and a hazy one well under it.
            val variance = (squares / count - mean * mean).coerceAtLeast(0f)
            return PhotoTone(mean, sqrt(variance) * 2f, colour / count, lit.toFloat() / count)
        }
    }
}

/**
 * How hard Enhance pushes a photo, 0..1: 0.10 mean luminance is a night shot and
 * 0.42 is well lit. The floor keeps a little colour going into the darkest
 * frames rather than switching the pass off.
 */
fun enhanceStrength(tone: PhotoTone): Float =
    ((tone.mean - 0.10f) / 0.32f).coerceIn(0.2f, 1f)

/**
 * The Enhance pass, built from the photo's own measurements. Brightness sets how
 * hard it pushes; how flat the tones are sets the contrast, because a hazy frame
 * has the room for it and one that already spans black to white does not; the
 * colour the photo already carries sets the saturation. A dim shot trades that
 * contrast for a lift, since contrast on a dark photo only closes its shadows.
 */
fun enhanceMatrix(tone: PhotoTone): FloatArray {
    val strength = enhanceStrength(tone)
    val flatness = (1f - tone.spread / 0.30f).coerceIn(0f, 1f)
    val colourRoom = (1f - tone.colour).coerceIn(0.3f, 1f)
    // 1 at night, 0 from 0.42 mean up: how much this frame needs lifting rather
    // than punching. Contrast on a dim frame only closes its shadows, so it is
    // held back here and the lift grows with both dimness and strength.
    val dimness = (1f - tone.mean / 0.42f).coerceIn(0f, 1f)

    val saturation = 1f + 0.30f * strength * colourRoom
    val contrast = 1f + strength * (0.06f + 0.14f * flatness) * (1f - 0.75f * dimness)
    val lift = 30f * strength * dimness
    val offset = 128f * (1f - contrast) + lift

    val lr = 0.2126f
    val lg = 0.7152f
    val lb = 0.0722f
    val s = saturation
    return floatArrayOf(
        contrast * (lr + s * (1f - lr)), contrast * (lg - s * lg), contrast * (lb - s * lb), 0f, offset,
        contrast * (lr - s * lr), contrast * (lg + s * (1f - lg)), contrast * (lb - s * lb), 0f, offset,
        contrast * (lr - s * lr), contrast * (lg - s * lg), contrast * (lb + s * (1f - lb)), 0f, offset,
        0f, 0f, 0f, 1f, 0f,
    )
}

/**
 * The one matrix both the wrist preview and the pushed JPEG use, so a treatment
 * plus Enhance plus OLED blacks cannot render two different ways. [tone] is the
 * photo as measured, or null when Enhance is off.
 */
fun photoMatrix(treatment: Treatment, tone: PhotoTone?, oledBlacks: Boolean): FloatArray? {
    val base = treatmentMatrix(treatment)
    val enhance = tone?.let(::enhanceMatrix)
    val graded = when {
        base == null -> enhance
        enhance == null -> base
        else -> concat(enhance, base)
    }
    if (!oledBlacks) return graded
    return graded?.let { concat(OLED_BLACKS, it) } ?: OLED_BLACKS
}

/**
 * Crushes the near-black end of every channel to true black: a pixel under 12 of
 * 255 becomes 0, which on an OLED panel switches that pixel off instead of
 * leaving it drawing a dark grey nearly as expensively. Pixels above the cut
 * keep their relative order; the whole frame gives up 12/255 of its top end,
 * which is the price of the cut.
 */
private val OLED_BLACKS = floatArrayOf(
    1f, 0f, 0f, 0f, -12f,
    0f, 1f, 0f, 0f, -12f,
    0f, 0f, 1f, 0f, -12f,
    0f, 0f, 0f, 1f, 0f,
)

/** a ∘ b: the matrix that applies [b] and then [a], as 4x5 colour matrices. */
private fun concat(a: FloatArray, b: FloatArray): FloatArray {
    val out = FloatArray(20)
    for (row in 0 until 4) {
        for (col in 0 until 4) {
            var sum = 0f
            for (k in 0 until 4) sum += a[row * 5 + k] * b[k * 5 + col]
            out[row * 5 + col] = sum
        }
        var offset = a[row * 5 + 4]
        for (k in 0 until 4) offset += a[row * 5 + k] * b[k * 5 + 4]
        out[row * 5 + 4] = offset
    }
    return out
}

fun treatmentMatrix(treatment: Treatment): FloatArray? = when (treatment) {
    Treatment.Full -> null

    Treatment.Dim -> floatArrayOf(
        0.62f, 0f, 0f, 0f, 0f,
        0f, 0.63f, 0f, 0f, 0f,
        0f, 0f, 0.68f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    Treatment.Bloom -> floatArrayOf(
        1.16f, 0f, 0f, 0f, 16f,
        0f, 1.10f, 0f, 0f, 8f,
        0f, 0f, 1.00f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    // Luminance greyscale lifted 6%: a desaturating row, not a scale, because a
    // scale matrix would leave the colour in.
    Treatment.Mono -> {
        val r = 0.2126f * 1.06f
        val g = 0.7152f * 1.06f
        val b = 0.0722f * 1.06f
        floatArrayOf(
            r, g, b, 0f, 0f,
            r, g, b, 0f, 0f,
            r, g, b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }
}
