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

/**
 * The watch draws this many complication lanes: one over the date, a pair
 * beside it, and four under the time. Keep in step with FaceConfig.SLOT_COUNT
 * on the watch.
 */
const val LANES = 7

/**
 * Where each lane sits on the dial, indexed by the position a face stores it in.
 * A lane lives in the position its row is numbered, so this names the spot the
 * watch draws that position in.
 */
val LANE_SLOTS = listOf(
    "Above the date",
    "Left of the date",
    "Right of the date",
    "Under the time, left",
    "Under the time, right",
    "Bottom row, left",
    "Bottom row, right",
)

/** A lane's rectangle on the dial, as fractions of its width and height. */
data class LaneBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

/**
 * The seven lane rectangles, in the order [LANE_SLOTS] names them. Keep in step
 * with `slotBounds` in KeepsakeWatchFaceService: the preview draws a lane where
 * the watch draws it, or the preview is a promise the wrist breaks.
 */
val LANE_BOUNDS = listOf(
    LaneBounds(0.24f, 0.09f, 0.76f, 0.22f),
    LaneBounds(0.13f, 0.34f, 0.37f, 0.415f),
    LaneBounds(0.63f, 0.34f, 0.87f, 0.415f),
    LaneBounds(0.21f, 0.72f, 0.47f, 0.79f),
    LaneBounds(0.53f, 0.72f, 0.79f, 0.79f),
    LaneBounds(0.24f, 0.84f, 0.47f, 0.91f),
    LaneBounds(0.53f, 0.84f, 0.76f, 0.91f),
)

/**
 * How the seconds read on a face that ticks every second: a ring inside the rim
 * or a hand turning from the centre. Both draw in the numerals' own colour.
 */
enum class SecondsStyle(val label: String) {
    Ring("Ring"),
    Hand("Hand"),
}

/**
 * What a face can put beside the time. The entry name is the key the watch
 * matches against (it is saved in the face JSON and pushed over the data layer,
 * so a shipped name must never change); [label] is what the phone shows, and
 * [hint] says what the lane needs on the watch and what it shows without it,
 * which is what a lane with no value usually turns out to be. [pinnable] marks
 * the lanes an app fills, the only ones a pin can fix to that app.
 */
enum class Complication(
    val label: String,
    val previewValue: String,
    val hint: String = "",
    /**
     * True when an app's own complication provider fills this lane, which is the
     * only kind of lane a pin can hold: a pin fixes the slot to the app the name
     * promises, so a system lane has nothing to fix. Pinning stays the wearer's
     * choice per lane; it is off unless they turn it on.
     */
    val pinnable: Boolean = false,
) {
    Steps("Steps", "4.8k"),
    Battery("Battery", "82%"),
    Date("Date", "29"),
    Day("Day", "TUE"),
    Weather(
        label = "Weather",
        previewValue = "18°",
        hint = "The watch's weather app. Without it the lane waits empty.",
        pinnable = true,
    ),
    NextEvent("Next event", "10:30"),
    Sunrise("Sunrise", "7:12"),
    WorldClock("World clock", "NYC"),
    Alarm(
        label = "Alarm",
        previewValue = "6:30",
        hint = "The watch's clock app. Without it the lane shows the date.",
        pinnable = true,
    ),
    Timer(
        label = "Timer",
        previewValue = "0:42",
        hint = "The watch's clock app. Without it the lane shows the date.",
        pinnable = true,
    ),
    Notifications("Notifications", "3"),
    AppShortcut("App shortcut", "App"),
    Gemini(
        label = "Gemini",
        previewValue = "Ask",
        hint = "The watch's assistant. Without it the lane waits empty.",
        pinnable = true,
    ),
    MediaControls(
        label = "Media",
        previewValue = "Play",
        hint = "The watch's media session. Without it the lane waits empty.",
        pinnable = true,
    ),
    MoonPhase(
        label = "Moon phase",
        previewValue = "Waxing",
        hint = "The watch's clock app. Without it the lane shows the date.",
        pinnable = true,
    ),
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

        /**
         * The Lean look the 1.0 release uses: black ambient dial, minute
         * updates and no seconds hand or ring. The full-time switches stay as chosen.
         */
        val Lean = LeanConfig(dimAmbient = true, minuteHands = true, sixteenColour = true, flatAmbient = true)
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
    val zoom: Float = 1f,
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
    val handColor: Long = HandTone.Amber.argb,
    /** Lifts colour and contrast, for the flat light of an outdoor photo on OLED. */
    val enhance: Boolean = false,
    /**
     * Crushes shadows under 12/255 to true black so those pixels switch off on
     * an OLED panel instead of drawing a dark grey. Applied by the same matrix
     * in the preview and the pushed photo, so the dial cannot disagree.
     */
    val oledBlacks: Boolean = false,
    /** How the seconds read once the face ticks every second. */
    val secondsStyle: SecondsStyle = SecondsStyle.Ring,
    /**
     * One entry per lane position on the dial, in the fixed order the watch
     * draws them; null where this face leaves that position empty. The positions
     * are the watch's own complication slots, so clearing a lane leaves the
     * others exactly where the wrist has them: Wear OS keeps one binding per
     * slot and never rewrites it from a push, which is why a list that shifts
     * rows around leaves the old value under the new name.
     */
    val lanes: List<Complication?> = DEFAULT_LANES,
    /**
     * One flag per lane position: true when the wearer pinned that lane to the app
     * its name promises. Off unless turned on, per lane: a pinned lane gives up
     * the wrist's freedom to repoint it, so that is never decided for the wearer.
     * Only a [Complication.pinnable] lane in a filled position can be pinned.
     */
    val pins: List<Boolean> = DEFAULT_PINS,
    val lean: LeanConfig = LeanConfig(),
    val leanInstalled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Marked as a favourite on the Faces row. */
    val favorite: Boolean = false,
    /**
     * How dark the photo is behind the dial's data, 0..0.85. The preview and the
     * watch both lay a black veil over the photo by this share before drawing
     * the time and lanes, so light photos stay readable.
     */
    val shade: Float = 0f,
    /**
     * Where the clock sits, as a fraction of the dial radius below the centre.
     * The date follows half a radius higher, as it always has.
     */
    val clockY: Float = 0.36f,
    /**
     * The Live settings a face had before Lean was installed. Lean keeps the
     * full design here so one tap restores it without rebuilding the face.
     */
    val fullLean: LeanConfig? = null,
    /**
     * Opt-in low-battery Lean. The watch draws a temporary Lean copy at 20% or
     * lower and returns to this design when charging; this saved face is never
     * rewritten by the watch.
     */
    val autoLeanLowBattery: Boolean = false,
) {
    /** The filled lanes, in dial order. */
    val complications: List<Complication> get() = lanes.filterNotNull()

    /** Marks Lean installed without discarding the wearer's chosen switches. */
    fun installLean(): Face = copy(
        leanInstalled = true,
        fullLean = fullLean ?: lean,
    )

    val subtitle: String
        get() = "${layout.label} · ${complications.size} complications"

    /** Puts [complication] in [index], leaving every other lane where it is. */
    fun withLane(index: Int, complication: Complication?): Face =
        if (index !in lanes.indices) {
            this
        } else {
            copy(
                lanes = lanes.toMutableList().apply { set(index, complication) },
                // A pin dies with the lane it held: left on an empty position it
                // would return with the next lane added, and left on a position
                // refilled with a system feed it would stay set but invisible,
                // because only an app lane shows the chip that clears it.
                pins = if (complication?.pinnable != true) {
                    pins.mapIndexed { i, held -> if (i == index) false else held }
                } else {
                    pins
                },
            )
        }

    /** Whether [index] is pinned to the app its name promises. */
    fun isPinned(index: Int): Boolean = pins.getOrElse(index) { false }

    /**
     * Pins or unpins a lane. An empty position, and one whose source is a system
     * feed rather than an app, cannot be pinned: there would be no app to fix.
     */
    fun withPin(index: Int, pinned: Boolean): Face {
        val complication = lanes.getOrNull(index) ?: return this
        if (pinned && !complication.pinnable) return this
        return copy(
            pins = List(LANES) { i -> if (i == index) pinned else pins.getOrElse(i) { false } },
        )
    }

    /**
     * Swaps [from] with [to], so a lane can sit at any position on the dial. A pin
     * travels with its lane: it is a statement about that app, not the position.
     */
    fun withLaneMoved(from: Int, to: Int): Face {
        if (from !in lanes.indices || to !in lanes.indices || from == to) return this
        val moved = lanes.toMutableList().apply {
            val held = this[from]
            this[from] = this[to]
            this[to] = held
        }
        val movedPins = pins.toMutableList().apply {
            val held = this[from]
            this[from] = this[to]
            this[to] = held
        }
        return copy(lanes = moved, pins = movedPins)
    }

    /** Fills the first empty position; a face with every lane taken is unchanged. */
    fun addLane(complication: Complication): Face {
        val free = lanes.indexOfFirst { it == null }
        return if (free < 0) this else withLane(free, complication)
    }

    companion object {
        /** A new face starts with the two lanes the release asks for: steps and battery. */
        val DEFAULT_LANES: List<Complication?> = List(LANES) { index ->
            listOf(Complication.Steps, Complication.Battery).getOrNull(index)
        }

        /** No lane is pinned until the wearer pins it. */
        val DEFAULT_PINS: List<Boolean> = List(LANES) { false }
    }
}

/**
 * How long the watch is expected to last on a face. Built from the same
 * screen-on figures the Lean tab uses, plus a cost per lane and for a
 * per-second second hand: a projection from the design, not a reading of the
 * watch's own battery.
 */
object BatteryEstimate {
    private const val PER_LANE = 0.12
    private const val PER_SECOND = 1.2

    fun drainPerHour(face: Face): Double {
        val lanes = (face.complications.size - 3).coerceAtLeast(0) * PER_LANE
        val seconds = if (face.lean.minuteHands) 0.0 else PER_SECOND
        val ambient = if (face.lean.dimAmbient) 0.0 else 0.5
        return (LeanConfig.FULL_DAILY - face.lean.savings + lanes + seconds + ambient)
            .coerceAtLeast(0.8)
    }

    fun hoursFromFull(face: Face): Double = 100.0 / drainPerHour(face)

    fun hoursAt(face: Face, level: Int): Double = level / drainPerHour(face)
}

/** The lane rows a face saved before 1.0 got by default: Steps, Battery, Date. */
val LEGACY_DEFAULT_LANES: List<Complication?> = List(LANES) { index ->
    listOf(Complication.Steps, Complication.Battery, Complication.Date).getOrNull(index)
}

/**
 * Old records stored the lane rows explicitly, so an old default face carries
 * three lanes: Steps, Battery and Date. Those rows load as the current default
 * instead; every other arrangement is kept as the wearer saved it.
 */
fun migrateStoredLanes(positions: List<Complication?>): List<Complication?> {
    val padded = (positions + List(LANES) { null }).take(LANES)
    return if (padded == LEGACY_DEFAULT_LANES) Face.DEFAULT_LANES else padded
}

/** A photo found inside the folder the user granted access to. */
data class PhotoRef(
    val uri: String,
    val name: String,
)
