package com.keepsake.wear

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
