package com.keepsake.data

/**
 * The digit colours, in one list so Build Face and Detail offer exactly the
 * same tones and a saved tone always has a swatch on both screens. A new face
 * starts on [Amber], which is one of the entries.
 */
enum class HandTone(val label: String, val argb: Long) {
    Amber("Amber", 0xFFE9B98A),
    Chalk("Chalk", 0xFFF6F1E9),
    Gold("Gold", 0xFFE8C9A0),
    Sage("Sage", 0xFFA9D9BE),
    Copper("Copper", 0xFFD98B5F),
    Rose("Rose", 0xFFE8A0B4),
    Coral("Coral", 0xFFF07A6A),
    Sky("Sky", 0xFF9CC7E8),
    Teal("Teal", 0xFF7FD1C8),
    Lilac("Lilac", 0xFFC3B0E8),
    Lime("Lime", 0xFFD7E883),
    White("White", 0xFFFFFFFF),
    ;

    companion object {
        /**
         * A stored tone folded onto this list: the two near-identical entries
         * the two old per-screen lists each had land on their surviving tone,
         * and anything unrecognised falls back to the new-face default.
         */
        fun canonical(argb: Long): Long = when (argb) {
            0xFFF4EDE6 -> Chalk.argb
            0xFF8FC1AE -> Sage.argb
            else -> entries.firstOrNull { it.argb == argb }?.argb ?: Amber.argb
        }
    }
}
