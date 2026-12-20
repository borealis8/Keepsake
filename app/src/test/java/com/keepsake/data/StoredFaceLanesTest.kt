package com.keepsake.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Faces saved before 1.0 stored the old default rows (Steps, Battery, Date).
 * Those rows load as the new default (Steps and Battery only); every other
 * arrangement loads unchanged.
 */
class StoredFaceLanesTest {

    @Test
    fun oldDefaultRowsLoadWithStepsAndBatteryOnly() {
        val oldDefault = listOf(
            Complication.Steps,
            Complication.Battery,
            Complication.Date,
            null, null, null, null,
        )

        val loaded = migrateStoredLanes(oldDefault)

        assertEquals(7, loaded.size)
        assertEquals(listOf(Complication.Steps, Complication.Battery), loaded.filterNotNull())
        assertTrue(loaded.drop(2).all { it == null })
    }

    @Test
    fun oldPackedDefaultLoadsWithStepsAndBatteryOnly() {
        // Pre-positional records held only the filled lanes, packed to the front.
        val packed = listOf(Complication.Steps, Complication.Battery, Complication.Date)

        val loaded = migrateStoredLanes(packed)

        assertEquals(listOf(Complication.Steps, Complication.Battery), loaded.filterNotNull())
        assertTrue(loaded.drop(2).all { it == null })
    }

    @Test
    fun otherSavedLanesAreKeptAsTheyWere() {
        val custom = listOf(
            Complication.Weather,
            Complication.Steps,
            null,
            Complication.Battery,
            null, null, null,
        )

        assertEquals(custom, migrateStoredLanes(custom))
    }

    @Test
    fun emptyFaceStaysEmpty() {
        assertEquals(List(LANES) { null }, migrateStoredLanes(emptyList()))
    }

    @Test
    fun legacyConstantIsTheOldThreeLaneDefault() {
        assertEquals(
            listOf(Complication.Steps, Complication.Battery, Complication.Date),
            LEGACY_DEFAULT_LANES.filterNotNull(),
        )
        assertFalse(Face.DEFAULT_LANES.filterNotNull().contains(Complication.Date))
    }
}
