package com.keepsake.data

/** How the photo is rendered inside the dial. */
enum class Treatment(val label: String) {
    Full("Full"),
    Dim("Dim"),
    Bloom("Bloom"),
    Mono("Mono"),
}

/** How the photo sits inside the watch case. */
enum class FaceLayout(val label: String) {
    FullBleed("Full bleed"),
    Window("Window"),
    Dial("Dial"),
}

/** The three slots a face can show besides the time. */
enum class Complication(val label: String, val previewValue: String) {
    Steps("Steps", "4.8k"),
    Battery("Battery", "82%"),
    Date("Date", "TUE"),
}

/**
 * The four battery levers on the Lean tab. Savings are per-day percentages of
 * battery use, as projected from the watch's own screen-on reporting.
 */
data class LeanConfig(
    val dimAmbient: Boolean = true,
    val minuteHands: Boolean = true,
    val sixteenColour: Boolean = true,
    val flatAmbient: Boolean = false,
) {
    val savings: Double
        get() = (if (dimAmbient) 0.7 else 0.0) +
            (if (minuteHands) 0.5 else 0.0) +
            (if (sixteenColour) 0.4 else 0.0) +
            (if (flatAmbient) 0.4 else 0.0)

    /** Projected daily battery use, never below 1% so the bar stays readable. */
    fun projectedDaily(): Double = (FULL_DAILY - savings).coerceAtLeast(1.0)

    fun with(config: LeanConfig): LeanConfig = config

    companion object {
        const val FULL_DAILY = 4.2

        val Sunrise = LeanConfig(dimAmbient = true, minuteHands = false, sixteenColour = false)
        val Quiet = LeanConfig(dimAmbient = true, minuteHands = true, sixteenColour = true)
        val Sleep = LeanConfig(dimAmbient = true, minuteHands = true, sixteenColour = true, flatAmbient = true)
    }
}

data class Face(
    val id: String,
    val name: String,
    val photoUri: String,
    val treatment: Treatment = Treatment.Full,
    val layout: FaceLayout = FaceLayout.FullBleed,
    val zoom: Float = 1.15f,
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
    val handColor: Long = 0xFFE9B98A,
    val complications: List<Complication> = listOf(
        Complication.Steps,
        Complication.Battery,
        Complication.Date,
    ),
    val lean: LeanConfig = LeanConfig(),
    val leanInstalled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val subtitle: String
        get() = "${layout.label} · ${complications.size} complications"
}

/** A photo found inside the folder the user granted access to. */
data class PhotoRef(
    val uri: String,
    val name: String,
)
