package com.keepsake.wear

import org.junit.Assert.assertEquals
import org.junit.Test

/** The watch never lets an old save overwrite a newer one, and answers duplicates safely. */
class RevisionPolicyTest {

    @Test
    fun olderRevisionIsStale() {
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
    }

    @Test
    fun sameRevisionWithMatchingPhotoIsADuplicate() {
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
    }

    @Test
    fun sameRevisionWithMissingOrNewPhotoIsAccepted() {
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
        assertEquals(
            RevisionDecision.Accept,
            revisionDecision(
                storedRevision = 10,
                incomingRevision = 10,
                hasConfig = true,
                hasPhoto = true,
                photoMatches = false,
            ),
        )
    }

    @Test
    fun freshWatchAcceptsItsFirstSave() {
        assertEquals(
            RevisionDecision.Accept,
            revisionDecision(
                storedRevision = 0,
                incomingRevision = 1,
                hasConfig = false,
                hasPhoto = false,
                photoMatches = true,
            ),
        )
    }
}
