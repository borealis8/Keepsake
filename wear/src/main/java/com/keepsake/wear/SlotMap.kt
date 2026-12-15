package com.keepsake.wear

/**
 * The dial position a slot id stands for. The id is the position, always:
 * `500 + index`. Wear OS stores one data source against an id and watchface
 * 1.2.1 has no API to rewrite it, so the binding a position has is the one it
 * keeps; ids keyed to the lane name were tried, and a lane the phone added had
 * no slot at all.
 *
 * Kept without Android next to [FaceConfig] so the arithmetic can be tested on
 * the JVM: an off-by-one here puts a lane's value in its neighbour's slot.
 */
object SlotMap {
    /** The first position's id; the ids run on from here. */
    const val POSITION_ID = 500

    /** How many lanes the face builds. Keep in step with Face.LANES on the phone. */
    const val SLOT_COUNT = 7

    fun idFor(index: Int): Int = POSITION_ID + index

    /** The position an id fills, or -1 when the id is below this face's range. */
    fun indexOf(id: Int): Int {
        val offset = id - POSITION_ID
        if (offset < 0) return -1
        return offset % SLOT_COUNT
    }
}
