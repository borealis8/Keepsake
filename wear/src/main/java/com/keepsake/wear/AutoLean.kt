package com.keepsake.wear

/** The watch's battery reading for the opt-in low-battery Lean switch. */
data class WatchBattery(
    val percent: Int?,
    val charging: Boolean,
)

/**
 * Opt-in low-battery Lean. It only builds an effective copy of the face for
 * drawing; the saved config and the phone's design are never rewritten. When
 * the charger connects, the wearer's chosen design is used again immediately.
 * A 5% gap between changing at 20% and restoring above 25% stops flapping.
 */
object AutoLean {
    const val LOW_PERCENT = 20
    const val RESTORE_PERCENT = 25

    fun nextActive(
        enabled: Boolean,
        active: Boolean,
        percent: Int?,
        charging: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (charging) return false
        if (percent == null) return active
        return if (active) percent <= RESTORE_PERCENT else percent <= LOW_PERCENT
    }

    fun apply(config: FaceConfig, active: Boolean): FaceConfig =
        if (!active) {
            config
        } else {
            config.copy(
                dimAmbient = true,
                minuteResolution = true,
                flatAmbient = true,
            )
        }
}
