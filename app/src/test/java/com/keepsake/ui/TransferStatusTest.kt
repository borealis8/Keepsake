package com.keepsake.ui

import com.keepsake.data.SyncResult
import com.keepsake.data.TransferReceipt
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

    private fun receipt(revision: Long) = TransferReceipt(
        watchName = "Google Pixel Watch",
        faceId = "face-1",
        faceName = "Bright",
        revision = revision,
        savedAt = 1_000L,
        active = true,
    )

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
    fun automaticRetrySuccessClearsQueuedMessage() {
        val status = TransferStatusState()
        status.showQueued("face-1", 100L, "Not sent — queued")

        status.syncQueue(
            faceId = "face-1",
            pendingRevision = null,
            receipt = receipt(revision = 100L),
        )

        assertNull(status.message)
        assertNull(status.text(report))
    }

    @Test
    fun queuedMessageStaysUntilItsRevisionIsSaved() {
        val status = TransferStatusState()
        status.showQueued("face-1", 200L, "Queued for face-1")

        status.syncQueue(
            faceId = "face-1",
            pendingRevision = null,
            receipt = receipt(revision = 100L),
        )

        assertEquals("Queued for face-1", status.text(report))
    }

    @Test
    fun newerPendingEditKeepsQueuedMessageWhenOlderReceiptArrives() {
        val status = TransferStatusState()
        status.showQueued("face-1", 200L, "Queued for face-1")

        status.syncQueue(
            faceId = "face-1",
            pendingRevision = 300L,
            receipt = receipt(revision = 200L),
        )

        assertEquals("Queued for face-1", status.text(report))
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
