package com.keepsake.wear

import org.junit.Assert.assertEquals
import org.junit.Test

class SlotMapTest {

    @Test
    fun firstPositionIsFiveHundred() {
        assertEquals(500, SlotMap.idFor(0))
    }

    @Test
    fun lastPositionIsFiveHundredAndSix() {
        assertEquals(506, SlotMap.idFor(SlotMap.SLOT_COUNT - 1))
    }

    @Test
    fun idRoundTripsToItsPosition() {
        for (index in 0 until SlotMap.SLOT_COUNT) {
            assertEquals(index, SlotMap.indexOf(SlotMap.idFor(index)))
        }
    }

    @Test
    fun idBelowTheRangeHasNoPosition() {
        assertEquals(-1, SlotMap.indexOf(499))
        assertEquals(-1, SlotMap.indexOf(0))
    }

    @Test
    fun idAboveTheRangeWrapsToTheSameDialPosition() {
        // A face saved with more slots than this build draws still lands its
        // seventh value on the first position rather than nowhere.
        assertEquals(0, SlotMap.indexOf(SlotMap.idFor(SlotMap.SLOT_COUNT)))
    }
}
