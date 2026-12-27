package com.keepsake.data

import kotlin.math.abs
import kotlin.math.ceil

/** A square luminance map of the cropped, treated dial, each value 0..1. */
class LumaGrid(
    val width: Int,
    val height: Int,
    val values: FloatArray,
) {
    init {
        require(width > 0 && height > 0 && values.size == width * height)
    }

    fun at(x: Int, y: Int): Float =
        values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
}

/**
 * Optional on-device readability advice: where the clock and date sit over the
 * photo, which spot is darkest behind the type, and how much extra shade gives
 * the digits and lanes a readable background. It never changes a face by itself;
 * the wearer applies it or keeps their manual settings.
 */
data class ReadabilitySuggestion(
    val clockY: Float,
    val shade: Float,
    /** Brightest sampled ground behind the clock, date or filled lanes, 0..1. */
    val brightest: Float,
) {
    fun needsChange(face: Face): Boolean =
        abs(clockY - face.clockY) >= 0.035f || shade > face.shade + 0.045f

    /** Short plain-language reason for the suggestion card. */
    fun note(face: Face): String = when {
        !needsChange(face) -> "Contrast looks readable at your current settings."
        brightest >= TARGET_LUMA -> {
            val pct = (shade * 100).toInt()
            "Bright ground behind the type. Try clock height ${clockHeightLabel(clockY)} and $pct% shade."
        }
        else -> "The darkest spot for the clock is ${clockHeightLabel(clockY).lowercase()}."
    }

    companion object {
        const val TARGET_LUMA = 0.34f
    }
}

private fun clockHeightLabel(value: Float): String = when {
    value < 0.30f -> "High"
    value < 0.42f -> "Centre"
    else -> "Low"
}

object ReadabilityAdvisor {
    private val CLOCK_HEIGHTS = floatArrayOf(0.20f, 0.26f, 0.32f, 0.36f, 0.42f, 0.48f, 0.50f)

    fun analyze(grid: LumaGrid, face: Face): ReadabilitySuggestion {
        val current = face.clockY.coerceIn(0.20f, 0.50f)
        val laneTone = laneBrightness(grid, face)
        var bestY = current
        var bestScore = Float.MAX_VALUE
        var bestClockBrightness = 0f
        for (candidate in CLOCK_HEIGHTS) {
            // Position depends on the ground behind the clock and date. Lane
            // brightness is independent of clock height, so it only feeds shade.
            val brightness = maxOf(
                regionBrightness(grid, clockRect(candidate)),
                regionBrightness(grid, dateRect(candidate)),
            )
            // Keep the current spot when two candidates read equally well, so the
            // advice does not move the clock for a meaningless pixel of difference.
            val score = brightness + 0.02f * abs(candidate - current)
            if (score < bestScore) {
                bestScore = score
                bestY = candidate
                bestClockBrightness = brightness
            }
        }
        val bestBrightness = maxOf(bestClockBrightness, laneTone)
        val rawShade = if (bestBrightness > ReadabilitySuggestion.TARGET_LUMA) {
            1f - ReadabilitySuggestion.TARGET_LUMA / bestBrightness
        } else {
            0f
        }
        // Round up to 5% so the suggested shade actually reaches the target.
        val shade = (ceil(rawShade * 20f) / 20f).coerceIn(0f, 0.80f)
        return ReadabilitySuggestion(bestY, shade, bestBrightness)
    }

    private fun laneBrightness(grid: LumaGrid, face: Face): Float {
        var worst = 0f
        face.lanes.take(LANES).forEachIndexed { index, complication ->
            if (complication == null) return@forEachIndexed
            val bounds = LANE_BOUNDS.getOrNull(index) ?: return@forEachIndexed
            worst = maxOf(worst, regionBrightness(grid, brightnessRect(bounds)))
        }
        return worst
    }

    /** Digit box: the baseline moves down by clockY radius, the type rises 0.5 radius. */
    private fun clockRect(clockY: Float): FloatArray {
        val baseline = 0.5f + 0.5f * clockY
        return floatArrayOf(0.22f, baseline - 0.27f, 0.78f, baseline + 0.03f)
    }

    private fun dateRect(clockY: Float): FloatArray {
        val center = 0.5f + 0.5f * (clockY - 0.58f)
        return floatArrayOf(0.30f, center - 0.04f, 0.70f, center + 0.04f)
    }

    private fun brightnessRect(lane: LaneBounds): FloatArray =
        floatArrayOf(lane.left, lane.top, lane.right, lane.bottom)

    /**
     * The bright slice that decides contrast: the mean of the brightest 0.25% of
     * samples. A small sun behind one digit registers without letting a whole
     * bright sky be averaged away by dark clothing below it.
     */
    private fun regionBrightness(grid: LumaGrid, rect: FloatArray): Float {
        val left = (rect[0].coerceIn(0f, 1f) * grid.width).toInt().coerceIn(0, grid.width - 1)
        val top = (rect[1].coerceIn(0f, 1f) * grid.height).toInt().coerceIn(0, grid.height - 1)
        val right = (rect[2].coerceIn(0f, 1f) * grid.width).toInt().coerceIn(left + 1, grid.width)
        val bottom = (rect[3].coerceIn(0f, 1f) * grid.height).toInt().coerceIn(top + 1, grid.height)
        val samples = ArrayList<Float>((right - left) * (bottom - top))
        for (y in top until bottom step 2) {
            for (x in left until right step 2) samples.add(grid.at(x, y))
        }
        if (samples.isEmpty()) return 0f
        samples.sortDescending()
        val take = maxOf(1, samples.size / 400)
        var sum = 0f
        for (i in 0 until minOf(take, samples.size)) sum += samples[i]
        return (sum / minOf(take, samples.size)).coerceIn(0f, 1f)
    }
}
