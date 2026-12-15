package com.keepsake.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportStateTest {

    @Test
    fun systemLaneWithValueAndNoSourceIsLive() {
        assertNull(
            reportOverride(
                hasProvider = false,
                hasValue = true,
                hasSource = false,
                borrowed = false,
            ),
        )
    }

    @Test
    fun appLaneWithValueAndNoSourceIsUnknown() {
        assertEquals(
            STATE_UNKNOWN_APP,
            reportOverride(
                hasProvider = true,
                hasValue = true,
                hasSource = false,
                borrowed = false,
            ),
        )
    }

    @Test
    fun borrowedLaneWithValueIsOtherApp() {
        assertEquals(
            STATE_OTHER_APP,
            reportOverride(
                hasProvider = false,
                hasValue = true,
                hasSource = true,
                borrowed = true,
            ),
        )
    }

    @Test
    fun emptyLaneKeepsItsOwnState() {
        assertNull(
            reportOverride(
                hasProvider = true,
                hasValue = false,
                hasSource = false,
                borrowed = false,
            ),
        )
    }

    @Test
    fun systemLaneNamesTheWatch() {
        assertEquals("the watch", reportAppLabel(app = "", hasProvider = false, hasValue = true))
    }

    @Test
    fun appLaneWithNoSourceStaysBlank() {
        assertEquals("", reportAppLabel(app = "", hasProvider = true, hasValue = true))
    }

    @Test
    fun systemLaneWithNoValueStaysBlank() {
        assertEquals("", reportAppLabel(app = "", hasProvider = false, hasValue = false))
    }

    @Test
    fun knownAppKeepsItsName() {
        assertEquals("Fitbit", reportAppLabel(app = "Fitbit", hasProvider = false, hasValue = true))
    }
}
