package com.keepsake.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure readability advice; the UI only applies it when the wearer taps. */
class ReadabilityTest {

    private fun grid(fill: Float): LumaGrid = LumaGrid(40, 40, FloatArray(40 * 40) { fill })

    private fun brightTopDarkBottom(): LumaGrid {
        val values = FloatArray(40 * 40)
        for (y in 0 until 40) {
            for (x in 0 until 40) {
                values[y * 40 + x] = if (y < 16) 0.95f else 0.08f
            }
        }
        return LumaGrid(40, 40, values)
    }

    private fun face(clockY: Float = 0.36f, shade: Float = 0f): Face = Face(
        id = "f",
        name = "Face",
        photoUri = "content://photo/1",
        clockY = clockY,
        shade = shade,
    )

    @Test
    fun darkPhotoNeedsNoExtraShade() {
        val suggestion = ReadabilityAdvisor.analyze(grid(0.08f), face())
        assertEquals(0f, suggestion.shade, 0.001f)
        assertEquals(0.36f, suggestion.clockY, 0.001f)
        assertTrue(!suggestion.needsChange(face()))
    }

    @Test
    fun brightPhotoSuggestsShadeAndAvoidsTheBrightTop() {
        val suggestion = ReadabilityAdvisor.analyze(brightTopDarkBottom(), face(clockY = 0.20f))
        assertTrue("expected some shade", suggestion.shade >= 0.2f)
        assertTrue("expected clock to move low", suggestion.clockY >= 0.40f)
    }

    @Test
    fun manualShadeAlreadyEnoughIsNotLowered() {
        val manual = face(clockY = 0.48f, shade = 0.75f)
        val suggestion = ReadabilityAdvisor.analyze(grid(0.9f), manual)
        assertTrue(!suggestion.needsChange(manual))
    }

    @Test
    fun brightLaneRaisesTheSuggestedShade() {
        val values = FloatArray(40 * 40) { 0.08f }
        val lane = LANE_BOUNDS[0]
        for (y in (lane.top * 40).toInt() until (lane.bottom * 40).toInt()) {
            for (x in (lane.left * 40).toInt() until (lane.right * 40).toInt()) {
                values[y * 40 + x] = 0.95f
            }
        }
        val withLane = ReadabilityAdvisor.analyze(LumaGrid(40, 40, values), face())
        val withoutLane = ReadabilityAdvisor.analyze(grid(0.08f), face())
        assertTrue(withLane.shade > withoutLane.shade)
    }
}
