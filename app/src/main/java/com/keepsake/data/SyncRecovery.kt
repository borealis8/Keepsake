package com.keepsake.data

import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hard ceilings for one watch call and one whole send attempt. A data-layer
 * call can stay pending forever when Google Play services stops mid-call; the
 * edit must be queued instead of leaving the screen on "Sending…".
 */
const val IN_FLIGHT_WAIT_MS = 5_000L
const val SEND_ATTEMPT_TIMEOUT_MS = 15_000L
const val WATCH_TIMEOUT_MESSAGE = "Timed out sending to the watch"

/** Runs [block] with a hard ceiling; null means the call timed out. */
suspend fun <T> boundedWatchCall(timeoutMs: Long, block: suspend () -> T): T? =
    withTimeoutOrNull(timeoutMs) { block() }

/** One send attempt cannot hold the queue; a timeout returns a queueable failure. */
suspend fun sendWithDeadline(
    timeoutMs: Long = SEND_ATTEMPT_TIMEOUT_MS,
    block: suspend () -> SyncResult,
): SyncResult = boundedWatchCall(timeoutMs, block)
    ?: SyncResult.Failed(WATCH_TIMEOUT_MESSAGE)

/**
 * How long to wait before an automatic resume attempt. The phone tries once
 * straight away, then at 3 s, 12 s and 30 s, and stops. No continuous polling.
 * A connection change, a new edit or the app coming back to the foreground can
 * start the bounded sequence again. Manual Retry is always available.
 */
private val AUTO_RESUME_DELAYS_MS = longArrayOf(0L, 3_000L, 12_000L, 30_000L)

fun autoResumeDelayMs(attempt: Int): Long? = AUTO_RESUME_DELAYS_MS.getOrNull(attempt)

/** Whether the watch should accept, ignore or answer a transfer revision. */
enum class RevisionDecision {
    Accept,
    Duplicate,
    Stale,
}

/**
 * A stale revision must never overwrite the watch's current design. The same
 * revision is a safe duplicate only when the stored face and photo are still
 * there and the incoming photo does not contradict the stored digest.
 */
fun revisionDecision(
    storedRevision: Long,
    incomingRevision: Long,
    hasConfig: Boolean,
    hasPhoto: Boolean,
    photoMatches: Boolean,
): RevisionDecision = when {
    hasConfig && incomingRevision < storedRevision -> RevisionDecision.Stale
    hasConfig && incomingRevision == storedRevision && hasPhoto && photoMatches -> RevisionDecision.Duplicate
    else -> RevisionDecision.Accept
}

/**
 * A settings-only change reuses the photo when the watch confirms the same
 * digest. A missing answer or a different digest sends the cropped copy once.
 */
fun photoTransferNeeded(heldHash: String, expectedHash: String): Boolean =
    heldHash.isBlank() || heldHash != expectedHash

/** The photo sizes and quality ladder used for one outgoing transfer. */
enum class TransferProfile(
    val label: String,
    val baseSize: Int,
    val qualities: IntArray,
) {
    Standard("Standard", 384, intArrayOf(85, 70, 55, 40)),
    Balanced("Balanced", 384, intArrayOf(76, 62, 48, 36)),
    Compact("Compact", 320, intArrayOf(70, 54, 40, 30)),
}

/** What one transfer attempt says about the link. */
enum class TransferSignal {
    Healthy,
    SlowConfirm,
    Pressure,
    Neutral,
}

/**
 * Adaptive photo quality, in the same spirit as Halocast's auto-adjust: degrade
 * only from fresh failure evidence, wait out a cooldown, and climb back one step
 * after a sustained run of fast confirmations. A missing watch or a missing
 * companion app is not link pressure, and a slower confirmation never promotes.
 */
data class AdaptiveTransferState(
    val profileIndex: Int = 0,
    val pressure: Int = 0,
    val healthy: Int = 0,
    val lastChangeAt: Long = 0L,
    val lastDegradedAt: Long = 0L,
    val lastRecoveryMs: Long? = null,
    val lastDecision: String = "Standard photo quality",
) {
    val profile: TransferProfile
        get() = TransferProfile.entries[profileIndex.coerceIn(0, TransferProfile.entries.lastIndex)]
}

private const val PRESSURE_STREAK = 2
private const val HEALTHY_STREAK = 3
private const val CHANGE_COOLDOWN_MS = 15_000L
private const val RESTORE_COOLDOWN_MS = 30_000L
private const val SLOW_CONFIRM_MS = 5_000L

fun observeTransfer(
    state: AdaptiveTransferState,
    signal: TransferSignal,
    durationMs: Long,
    now: Long,
): AdaptiveTransferState {
    if (signal == TransferSignal.Neutral) return state

    if (signal == TransferSignal.Pressure) {
        val pressure = (state.pressure + 1).coerceAtMost(PRESSURE_STREAK)
        val cooldownPassed = state.lastChangeAt == 0L || now - state.lastChangeAt >= CHANGE_COOLDOWN_MS
        if (
            pressure >= PRESSURE_STREAK &&
            state.profileIndex < TransferProfile.entries.lastIndex &&
            cooldownPassed
        ) {
            val next = (state.profileIndex + 1).coerceAtMost(TransferProfile.entries.lastIndex)
            return state.copy(
                profileIndex = next,
                pressure = 0,
                healthy = 0,
                lastChangeAt = now,
                lastDegradedAt = if (state.lastDegradedAt == 0L) now else state.lastDegradedAt,
                lastDecision = "Reduced photo quality to ${TransferProfile.entries[next].label} after repeated transfer trouble",
            )
        }
        return state.copy(
            pressure = pressure,
            healthy = 0,
            lastDecision = if (pressure >= PRESSURE_STREAK) {
                "Transfer trouble noted; waiting for the quality cooldown"
            } else {
                state.lastDecision
            },
        )
    }

    // A slow confirmation is real evidence the transfer worked, but not evidence
    // the link has headroom to raise quality again.
    if (signal == TransferSignal.SlowConfirm || durationMs >= SLOW_CONFIRM_MS) {
        return if (state.pressure == 0 && state.healthy == 0) state
        else state.copy(pressure = 0, healthy = 0)
    }

    // Fast healthy confirmation.
    val healthy = state.healthy + 1
    val cooldownPassed = state.lastChangeAt == 0L || now - state.lastChangeAt >= RESTORE_COOLDOWN_MS
    if (state.profileIndex > 0 && healthy >= HEALTHY_STREAK && cooldownPassed) {
        val next = (state.profileIndex - 1).coerceAtLeast(0)
        val restored = if (next == 0 && state.lastDegradedAt > 0L) now - state.lastDegradedAt else state.lastRecoveryMs
        return state.copy(
            profileIndex = next,
            pressure = 0,
            healthy = 0,
            lastChangeAt = now,
            lastDegradedAt = if (next == 0) 0L else state.lastDegradedAt,
            lastRecoveryMs = restored,
            lastDecision = "Restored photo quality to ${TransferProfile.entries[next].label} after healthy transfers",
        )
    }
    return state.copy(pressure = 0, healthy = healthy)
}

/**
 * A late receipt for an older revision must never replace or activate a newer
 * edit. Older revisions are ignored; equal revisions may refine the same save.
 */
fun isLateReceipt(receiptRevision: Long?, incomingRevision: Long): Boolean =
    receiptRevision != null && receiptRevision > incomingRevision

/**
 * Pure offline queue: one pending edit per watch, newest revision wins, and an
 * older revision can never replace or clear a newer queued edit. Persistence
 * lives in TransferStore; restore() rebuilds the queue after an app restart.
 */
class PendingQueue(initial: List<PendingTransfer> = emptyList()) {
    private val byWatch = linkedMapOf<String, PendingTransfer>()

    init {
        restore(initial)
    }

    fun restore(entries: List<PendingTransfer>) {
        byWatch.clear()
        entries.forEach { raw ->
            val key = raw.watchName.ifBlank { "your watch" }
            val entry = if (raw.watchName == key) raw else raw.copy(watchName = key)
            val existing = byWatch[key]
            if (existing == null || entry.revision >= existing.revision) byWatch[key] = entry
        }
    }

    fun queue(entry: PendingTransfer): PendingTransfer {
        val key = entry.watchName.ifBlank { "your watch" }
        val normalized = if (entry.watchName == key) entry else entry.copy(watchName = key)
        val existing = byWatch[key]
        if (existing != null && existing.revision > normalized.revision) return existing
        if (
            existing != null &&
            existing.revision == normalized.revision &&
            existing.faceId == normalized.faceId &&
            existing.faceName == normalized.faceName &&
            existing.payloadJson == normalized.payloadJson
        ) {
            return existing
        }
        // The same revision may move from the placeholder watch name to the
        // watch's real name once a send reaches it; keep one entry per revision.
        byWatch.entries.removeAll { (watchKey, held) ->
            watchKey != key && held.revision == normalized.revision
        }
        byWatch[key] = normalized
        return normalized
    }

    /** Newest revision first. */
    fun entries(): List<PendingTransfer> = byWatch.values.sortedByDescending { it.revision }

    fun firstForRevision(revision: Long): PendingTransfer? =
        byWatch.values.firstOrNull { it.revision == revision }

    fun remove(revision: Long): Boolean =
        byWatch.entries.removeAll { it.value.revision == revision }

    /** Cancels one face's queued edit, or every queued edit when [faceId] is null. */
    fun clear(faceId: String? = null): Boolean = if (faceId == null) {
        if (byWatch.isEmpty()) {
            false
        } else {
            byWatch.clear()
            true
        }
    } else {
        byWatch.entries.removeAll { it.value.faceId == faceId }
    }

    /** Clears queued edits answered by a save, never a newer one. */
    fun clearUpTo(revision: Long): Boolean =
        byWatch.entries.removeAll { it.value.revision <= revision }

    fun clearAll(): Boolean = if (byWatch.isEmpty()) {
        false
    } else {
        byWatch.clear()
        true
    }
}
