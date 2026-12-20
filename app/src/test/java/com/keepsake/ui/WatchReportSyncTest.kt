package com.keepsake.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchReportSyncTest {

    @Test
    fun reportPollBacksOffAndStops() {
        val delays = (0..20).mapNotNull(::reportPollDelayMs)

        assertEquals(listOf(2_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L, 30_000L, 30_000L), delays)
        assertEquals(121_000L, delays.sum())
    }
}
