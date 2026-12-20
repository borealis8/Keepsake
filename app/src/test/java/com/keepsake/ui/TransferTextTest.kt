package com.keepsake.ui

import com.keepsake.data.SyncResult
import com.keepsake.data.WatchReport
import org.junit.Assert.assertEquals
import org.junit.Test

class TransferTextTest {

    private val saved = SyncResult.Saved(
        watchName = "Google Pixel Watch",
        revision = 100L,
        bytes = 43890,
        photoSent = true,
        active = false,
    )

    @Test
    fun laterReportForRevisionReplacesStaleNotDrawnStatus() {
        val report = WatchReport(at = 1L, configAt = 100L, lanes = emptyList())
        assertEquals(
            "Saved on watch · Google Pixel Watch · 42 KB photo · face active on your watch",
            confirmedText(saved, report),
        )
    }

    @Test
    fun olderReportKeepsNotDrawnStatus() {
        val report = WatchReport(at = 1L, configAt = 99L, lanes = emptyList())
        assertEquals(
            "Saved on watch · Google Pixel Watch · 42 KB photo · saved; the watch has not drawn it yet",
            confirmedText(saved, report),
        )
    }
}
