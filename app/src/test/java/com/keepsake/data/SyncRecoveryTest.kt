package com.keepsake.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules behind automatic resume, revision safety and adaptive photo quality. */
class SyncRecoveryTest {

    @Test
    fun inFlightCallTimesOutInsteadOfHanging() = runBlocking {
        val started = System.currentTimeMillis()
        val result = boundedWatchCall(80L) {
            delay(5_000L)
            "late"
        }
        assertNull(result)
        assertTrue(System.currentTimeMillis() - started < 2_000L)
    }

    @Test
    fun timedOutSendBecomesFailureThatCanQueue() = runBlocking {
        val result = sendWithDeadline(80L) {
            delay(5_000L)
            sent()
        }
        assertTrue(result is SyncResult.Failed)
    }

    @Test
    fun fastSendStillReturnsSaved() = runBlocking {
        assertEquals(sent(), sendWithDeadline(1_000L) { sent() })
    }

    private fun sent() = SyncResult.Saved(
        watchName = "Google Pixel Watch",
        revision = 100L,
        bytes = 42_000,
        photoSent = true,
        active = true,
    )

    @Test
    fun autoResumeBacksOffThenStops() {
        assertEquals(0L, autoResumeDelayMs(0))
        assertEquals(3_000L, autoResumeDelayMs(1))
        assertEquals(12_000L, autoResumeDelayMs(2))
        assertEquals(30_000L, autoResumeDelayMs(3))
        assertNull(autoResumeDelayMs(4))
        assertNull(autoResumeDelayMs(99))
    }

    @Test
    fun staleRevisionIsRejectedAndDuplicateIsAnswered() {
        assertEquals(
            RevisionDecision.Stale,
            revisionDecision(
                storedRevision = 10,
                incomingRevision = 9,
                hasConfig = true,
                hasPhoto = true,
                photoMatches = true,
            ),
        )
        assertEquals(
            RevisionDecision.Duplicate,
            revisionDecision(
                storedRevision = 10,
                incomingRevision = 10,
                hasConfig = true,
                hasPhoto = true,
                photoMatches = true,
            ),
        )
        assertEquals(
            RevisionDecision.Accept,
            revisionDecision(
                storedRevision = 10,
                incomingRevision = 11,
                hasConfig = true,
                hasPhoto = true,
                photoMatches = false,
            ),
        )
    }

    @Test
    fun sameRevisionWithMissingPhotoIsAcceptedAgain() {
        assertEquals(
            RevisionDecision.Accept,
            revisionDecision(
                storedRevision = 10,
                incomingRevision = 10,
                hasConfig = true,
                hasPhoto = false,
                photoMatches = true,
            ),
        )
    }

    @Test
    fun photoIsReusedOnlyWhenTheWatchConfirmsTheDigest() {
        assertTrue(photoTransferNeeded("", "abc"))
        assertTrue(photoTransferNeeded("old", "abc"))
        assertFalse(photoTransferNeeded("abc", "abc"))
    }

    @Test
    fun repeatedLeftoverTimeoutsDowngradePhotoQuality() {
        var state = AdaptiveTransferState()
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 1_000L)
        assertEquals(TransferProfile.Standard, state.profile)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 2_000L)
        assertEquals(TransferProfile.Balanced, state.profile)
        assertEquals(0, state.pressure)

        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 20_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 21_000L)
        assertEquals(TransferProfile.Compact, state.profile)

        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 40_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 41_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 42_000L)
        assertEquals(TransferProfile.Compact, state.profile)
    }

    @Test
    fun changesWaitForTheCooldown() {
        var state = AdaptiveTransferState()
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 1_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 2_000L)
        assertEquals(TransferProfile.Balanced, state.profile)

        // Two more failures inside the cooldown must not drop quality again.
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 3_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 4_000L)
        assertEquals(TransferProfile.Balanced, state.profile)
    }

    @Test
    fun healthyWindowRestoresOneQualityStep() {
        var state = observeTransfer(AdaptiveTransferState(), TransferSignal.Pressure, 9_000L, now = 1_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 2_000L)
        assertEquals(TransferProfile.Balanced, state.profile)

        state = observeTransfer(state, TransferSignal.Healthy, 900L, now = 20_000L)
        state = observeTransfer(state, TransferSignal.Healthy, 900L, now = 21_000L)
        assertEquals(TransferProfile.Balanced, state.profile)
        state = observeTransfer(state, TransferSignal.Healthy, 900L, now = 33_000L)
        assertEquals(TransferProfile.Standard, state.profile)
        assertNotNull(state.lastRecoveryMs)
    }

    @Test
    fun slowerHealthyTransfersDoNotPromoteQuality() {
        var state = observeTransfer(AdaptiveTransferState(), TransferSignal.Pressure, 9_000L, now = 1_000L)
        state = observeTransfer(state, TransferSignal.Pressure, 9_000L, now = 2_000L)
        state = observeTransfer(state, TransferSignal.SlowConfirm, 6_000L, now = 20_000L)
        state = observeTransfer(state, TransferSignal.SlowConfirm, 6_000L, now = 21_000L)
        state = observeTransfer(state, TransferSignal.SlowConfirm, 6_000L, now = 22_000L)
        assertEquals(TransferProfile.Balanced, state.profile)
        assertEquals(0, state.healthy)
    }

    private fun pending(watch: String, face: String, revision: Long, payload: String = "{}") =
        PendingTransfer(watch, face, "Face $face", revision, payload)

    @Test
    fun offlineEditsKeepOnlyTheNewestForEachWatch() {
        val queue = PendingQueue()
        queue.queue(pending("Pixel Watch", "a", 1))
        queue.queue(pending("Pixel Watch", "b", 2))
        queue.queue(pending("Pixel Watch", "c", 3))
        // A late failure for B cannot replace the queued C.
        queue.queue(pending("Pixel Watch", "b", 2))
        assertEquals(listOf(3L), queue.entries().map { it.revision })

        // A second watch keeps its own pending edit.
        queue.queue(pending("Second Watch", "d", 4))
        assertEquals(listOf(4L, 3L), queue.entries().map { it.revision })
    }

    @Test
    fun queuedEditSurvivesRestartAndLateReceiptDoesNotClearNewerEdit() {
        val first = PendingQueue()
        first.queue(pending("Pixel Watch", "b", 20))
        first.queue(pending("Pixel Watch", "c", 30))

        // App restart: the persisted entries rebuild the queue.
        val restarted = PendingQueue(first.entries())
        assertEquals(30L, restarted.entries().single().revision)

        // A late receipt for B is late and clears nothing; C stays queued.
        assertTrue(isLateReceipt(receiptRevision = 30, incomingRevision = 20))
        assertTrue(!restarted.clearUpTo(20))
        assertEquals(listOf(30L), restarted.entries().map { it.revision })

        // C's own save clears C, and a newer D would survive a late receipt for C.
        assertTrue(restarted.clearUpTo(30))
        assertTrue(restarted.entries().isEmpty())
    }

    @Test
    fun sameRevisionRetryCanReplaceStoredPhotoWithoutChangingQueueOrder() {
        val queue = PendingQueue()
        queue.queue(pending("Pixel Watch", "a", 10, payload = "large"))
        queue.queue(pending("Pixel Watch", "a", 10, payload = "small"))
        assertEquals("small", queue.entries().single().payloadJson)
    }

    @Test
    fun unavailableWatchDoesNotLowerQuality() {
        val start = AdaptiveTransferState()
        var state = start
        repeat(4) { index ->
            state = observeTransfer(state, TransferSignal.Neutral, 50L, now = 10_000L + index * 20_000L)
        }
        assertEquals(start, state)
    }
}
