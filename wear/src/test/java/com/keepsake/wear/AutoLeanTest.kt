package com.keepsake.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Low-battery Lean is opt-in and never overwrites the wearer's saved design. */
class AutoLeanTest {

    private val full = FaceConfig(
        dimAmbient = false,
        minuteResolution = false,
        flatAmbient = false,
        autoLeanLowBattery = true,
    )

    @Test
    fun optedOutWatchNeverChanges() {
        var active = false
        active = AutoLean.nextActive(enabled = false, active = active, percent = 12, charging = false)
        assertFalse(active)
    }

    @Test
    fun lowBatteryTurnsLeanOnAndKeepsItUntilRecovered() {
        var active = false
        active = AutoLean.nextActive(enabled = true, active = active, percent = 20, charging = false)
        assertTrue(active)
        active = AutoLean.nextActive(enabled = true, active = active, percent = 23, charging = false)
        assertTrue(active)
        active = AutoLean.nextActive(enabled = true, active = active, percent = 26, charging = false)
        assertFalse(active)
    }

    @Test
    fun chargingRestoresTheChosenDesignRightAway() {
        var active = AutoLean.nextActive(enabled = true, active = false, percent = 8, charging = false)
        assertTrue(active)
        active = AutoLean.nextActive(enabled = true, active = active, percent = 8, charging = true)
        assertFalse(active)
    }

    @Test
    fun unknownBatteryDoesNotFlipTheMode() {
        assertFalse(AutoLean.nextActive(enabled = true, active = false, percent = null, charging = false))
        assertTrue(AutoLean.nextActive(enabled = true, active = true, percent = null, charging = false))
    }

    @Test
    fun activeLeanIsOnlyAnEffectiveCopy() {
        val effective = AutoLean.apply(full, active = true)
        assertTrue(effective.dimAmbient)
        assertTrue(effective.minuteResolution)
        assertTrue(effective.flatAmbient)
        assertTrue(effective.autoLeanLowBattery)
        // The saved design object stays untouched.
        assertFalse(full.dimAmbient)
        assertFalse(full.minuteResolution)
        assertFalse(full.flatAmbient)
    }

    @Test
    fun inactiveAutoLeanReturnsTheSameConfig() {
        assertEquals(full, AutoLean.apply(full, active = false))
    }
}
