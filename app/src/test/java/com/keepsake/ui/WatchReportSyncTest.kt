package com.keepsake.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchReportSyncTest {

    @Test
    fun reportPollBacksOffAndStops() {
        val delays = (0..20).mapNotNull(::reportPollDelayMs)

        assertEquals(listOf(2_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L, 30_000L, 30_000L), delays)
        assertTrue(delays.zipWithNext().all { (first, second) -> second >= first })
        assertTrue(delays.sum() in 60_000L..180_000L)
        assertNull(reportPollDelayMs(delays.size))
    }
}
