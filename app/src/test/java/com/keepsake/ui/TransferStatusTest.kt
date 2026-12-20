package com.keepsake.ui

import com.keepsake.data.SyncResult
import com.keepsake.data.WatchReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferStatusTest {

    private val saved = SyncResult.Saved(
        watchName = "Google Pixel Watch",
        revision = 100L,
        bytes = 43890,
        photoSent = true,
        active = false,
    )
    private val report = WatchReport(at = 1L, configAt = 100L, lanes = emptyList())

    @Test
    fun deleteMessageReplacesConfirmedStatus() {
        val status = TransferStatusState()
        status.showConfirmed(saved)

        status.showMessage("Watch copy deleted · Google Pixel Watch confirmed it", ok = true)

        assertNull(status.confirmed)
        assertEquals(
            "Watch copy deleted · Google Pixel Watch confirmed it",
            status.text(report),
        )
        assertTrue(status.ok)
    }

    @Test
    fun errorMessageReplacesConfirmedStatusAndClearsOk() {
        val status = TransferStatusState()
        status.showConfirmed(saved)

        status.showMessage("The watch did not answer — open Keepsake on it once")

        assertNull(status.confirmed)
        assertEquals("The watch did not answer — open Keepsake on it once", status.text(report))
        assertFalse(status.ok)
    }
}
