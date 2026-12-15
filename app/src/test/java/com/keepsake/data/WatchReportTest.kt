package com.keepsake.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchReportTest {

    @Test
    fun systemLaneWithWatchAsSourceNamesTheWatch() {
        val lane = LaneReport(
            lane = 0,
            intended = "Steps",
            state = "live",
            matchesRoute = true,
            pinned = false,
            source = "",
            app = "the watch",
        )
        assertEquals("Answered by the watch", lane.answering)
    }

    @Test
    fun laneWithNoSourceAndNoAppSaysNoApp() {
        val lane = LaneReport(
            lane = 0,
            intended = "Steps",
            state = "needs-source",
            matchesRoute = true,
            pinned = false,
            source = "",
            app = "",
        )
        assertEquals("No app answering", lane.answering)
    }

    @Test
    fun laneWithAppAndSourceNamesTheApp() {
        val lane = LaneReport(
            lane = 0,
            intended = "Weather",
            state = "live",
            matchesRoute = true,
            pinned = false,
            source = "com.google.android.wearable.weather/" +
                "com.google.android.wearable.weather.complications.WeatherProviderService",
            app = "Weather",
        )
        assertEquals("Answered by Weather", lane.answering)
    }
}
