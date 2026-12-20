package com.keepsake.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules a face carries, without Android: a lane's position, a pin's life,
 * and the two projections the Lean tab shows. These run on the JVM, before any
 * device or emulator is involved.
 */
class FaceRulesTest {

    /** A face always holds one entry per dial position, so the helper pads too. */
    private fun face(vararg lanes: Complication?): Face = Face(
        id = "f",
        name = "Face",
        photoUri = "content://photo/1",
        lanes = (lanes.toList() + List(LANES) { null }).take(LANES),
    )

    @Test
    fun withLaneKeepsEveryOtherPosition() {
        val start = face(Complication.Steps, null, Complication.Date)
        val next = start.withLane(1, Complication.Weather)
        assertEquals(Complication.Steps, next.lanes[0])
        assertEquals(Complication.Weather, next.lanes[1])
        assertEquals(Complication.Date, next.lanes[2])
    }

    @Test
    fun clearingALaneLeavesAnEmptyPositionNotAShorterList() {
        val next = face(Complication.Steps, Complication.Battery).withLane(0, null)
        assertEquals(LANES, next.lanes.size)
        assertNull(next.lanes[0])
        assertEquals(Complication.Battery, next.lanes[1])
    }

    @Test
    fun pinDiesWithTheLaneItHeld() {
        val pinned = face(Complication.Gemini).withPin(0, true)
        assertTrue(pinned.isPinned(0))
        val replaced = pinned.withLane(0, Complication.Steps)
        assertFalse(replaced.isPinned(0))
    }

    @Test
    fun systemLaneCannotBePinned() {
        val start = face(Complication.Steps)
        assertFalse(start.withPin(0, true).isPinned(0))
    }

    @Test
    fun movingALaneTakesItsPinAlong() {
        val start = face(Complication.Gemini, Complication.Steps).withPin(0, true)
        val moved = start.withLaneMoved(0, 1)
        assertEquals(Complication.Steps, moved.lanes[0])
        assertEquals(Complication.Gemini, moved.lanes[1])
        assertTrue(moved.isPinned(1))
        assertFalse(moved.isPinned(0))
    }

    @Test
    fun addLaneFillsTheFirstEmptyPosition() {
        val next = face(Complication.Steps, null, null).addLane(Complication.MediaControls)
        assertEquals(Complication.MediaControls, next.lanes[1])
        assertNull(next.lanes[2])
    }

    @Test
    fun fullFaceIgnoresAnotherLane() {
        val full = Face(
            id = "f",
            name = "Full",
            photoUri = "content://photo/1",
            lanes = List(LANES) { Complication.Steps },
        )
        assertEquals(full, full.addLane(Complication.MediaControls))
    }

    @Test
    fun perSecondSecondsCostMoreThanMinuteHands() {
        val everySecond = LeanConfig(minuteHands = false)
        val everyMinute = LeanConfig(minuteHands = true)
        val quick = BatteryEstimate.drainPerHour(face().copy(lean = everySecond))
        val slow = BatteryEstimate.drainPerHour(face().copy(lean = everyMinute))
        assertTrue("$quick should exceed $slow", quick > slow)
    }

    @Test
    fun projectionNeverExceedsAFullDay() {
        val light = Face(
            id = "f",
            name = "Light",
            photoUri = "content://photo/1",
            lean = LeanConfig(
                dimAmbient = true,
                minuteHands = true,
                sixteenColour = true,
                flatAmbient = true,
            ),
        )
        assertTrue(BatteryEstimate.drainPerHour(light) <= LeanConfig.FULL_DAILY + 0.01)
        assertTrue(LeanConfig().projectedDaily() >= 1.0)
    }

    @Test
    fun savingsSumTheSwitches() {
        assertEquals(0.0, LeanConfig(false, false, false, false).savings, 0.0001)
        assertEquals(2.0, LeanConfig(true, true, true, true).savings, 0.0001)
    }

    @Test
    fun installingLeanKeepsSecondsChoice() {
        val lean = LeanConfig(
            dimAmbient = false,
            minuteHands = false,
            sixteenColour = false,
            flatAmbient = false,
        )
        val before = Face(
            id = "f",
            name = "Seconds",
            photoUri = "content://photo/1",
            secondsStyle = SecondsStyle.Hand,
            lean = lean,
        )
        val next = before.installLean()
        assertTrue(next.leanInstalled)
        assertEquals(lean, next.lean)
        assertEquals(SecondsStyle.Hand, next.secondsStyle)
        assertEquals(lean, next.fullLean)
    }
}
