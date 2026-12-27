package com.keepsake.wear

import android.content.Context
import android.graphics.BitmapFactory
import androidx.wear.watchface.Renderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The face as the watch draws it. The photo itself lives beside this config as a
 * flattened PNG, so the watch never has to decode or crop the original.
 */
data class FaceConfig(
    val name: String = "Keepsake",
    val handColor: Int = DEFAULT_HAND_COLOR,
    /** One name per lane, in reading order; the watch has [SLOT_COUNT] lanes. */
    val complications: List<String> = DEFAULT_COMPLICATIONS,
    /**
     * One flag per lane: true when the phone pinned that position to the app its
     * name promises. Empty for a push from a build that had no per-lane pins, and
     * read as unpinned, which is the choice the wearer never gave up.
     */
    val pins: List<Boolean> = emptyList(),
    val dimAmbient: Boolean = true,
    val minuteResolution: Boolean = true,
    /** [LAYOUT_FULL_BLEED], [LAYOUT_WINDOW] or [LAYOUT_DIAL]: the phone's layout pick. */
    val layout: String = LAYOUT_FULL_BLEED,
    val flatAmbient: Boolean = false,
    val updatedAt: Long = 0L,
    /** Hash of the photo the phone last sent, so a settings-only push is known. */
    val photoHash: String = "",
    /** [SECONDS_RING] or [SECONDS_HAND]; only drawn when ticking every second. */
    val secondsStyle: String = SECONDS_RING,
    /** The phone's transfer revision this config came from. */
    val revision: Long = 0L,
    /** Black veil over the photo, 0..0.85, so the dial data stays readable. */
    val shade: Float = 0f,
    /** Clock baseline as a fraction of the dial radius below centre. */
    val clockY: Float = 0.36f,
    /** Wearer opt-in: use a temporary Lean copy at 20% battery or lower. */
    val autoLeanLowBattery: Boolean = false,
) {
    /** Whether the lane at [index] was pinned on the phone; false when unknown. */
    fun pinned(index: Int): Boolean = pins.getOrElse(index) { false }

    /** Whether the lane at [index] is a filled app lane pinned to its app. */
    fun pinnedLane(index: Int): Boolean {
        val name = complications.getOrNull(index)?.takeIf { it.isNotBlank() } ?: return false
        return LaneRouting.route(name).provider != null && pinned(index)
    }

    /**
     * The slot id for a dial position.
     *
     * The id is the position, always: 500 + index. Wear OS stores one data source
     * against an id and 1.2.1 has no API to write it, so the binding a position
     * has is the one it keeps. Ids used to be keyed to the lane name, which meant a
     * lane the phone added had no slot at all; they are positional for that reason.
     * Giving a renamed position a fresh id was tried on hardware and only loses the
     * app: a slot the system has not seen is never seeded from the default source,
     * even when the face is picked again, so the position came up empty.
     */
    fun slotId(index: Int): Int = SlotMap.idFor(index)

    /** The position a slot id fills, or -1 when the id is not this face's. */
    fun laneIndex(id: Int): Int = SlotMap.indexOf(id)

    companion object {
        const val DEFAULT_HAND_COLOR = 0xFFE9B98A.toInt()
        const val SLOT_COUNT = SlotMap.SLOT_COUNT

        /** The first position's id; the ids run on from here. */
        const val POSITION_ID = SlotMap.POSITION_ID
        const val SECONDS_RING = "Ring"
        const val SECONDS_HAND = "Hand"
        const val LAYOUT_FULL_BLEED = "FullBleed"
        const val LAYOUT_WINDOW = "Window"
        const val LAYOUT_DIAL = "Dial"
        val DEFAULT_COMPLICATIONS = listOf("Steps", "Battery", "Date")
    }
}

/**
 * Wakes the live face when a pushed photo or config lands, so the dial swaps to
 * the new one straight away instead of waiting for the next minute tick.
 *
 * The weak reference points at the renderer itself, which the watch face engine
 * holds for as long as the face is running, so it stays reachable after the
 * watch face is gone without keeping it alive. It must not point at a lambda:
 * nothing else would own that lambda, and the collector could take it, leaving
 * the face silently unable to redraw.
 */
object FaceRefresh {
    private var renderer: java.lang.ref.WeakReference<Renderer>? = null

    /**
     * Bumped on every push, so the renderer can tell a push it has already read
     * from a new one even when two writes land inside the same millisecond and
     * the file's timestamp does not move.
     */
    @Volatile
    private var generation = 0

    fun observe(target: Renderer) {
        renderer = java.lang.ref.WeakReference(target)
    }

    fun notifyChanged() {
        generation++
        renderer?.get()?.invalidate()
    }

    fun generation(): Int = generation
}

/** Config + photo cached on the watch, last written by the phone over the data layer. */
object FaceCache {
    const val PATH = "/keepsake/face"

    /** Where the face publishes what its lanes hold, for the phone to read. */
    const val REPORT_PATH = "/keepsake/report"

    /** Where the phone asks to delete the watch's copies of the photo. */
    const val DELETE_PATH = "/keepsake/delete"

    /** Where the watch confirms a save or a delete. */
    const val ACK_PATH = "/keepsake/ack"

    fun photoFile(context: Context): File = File(context.filesDir, "face.png")

    /** One previous photo, kept for rollback and removed with the copy on delete. */
    fun previousPhotoFile(context: Context): File = File(context.filesDir, "face-prev.png")

    /** The config that goes with the previous photo, restored after an interrupted save. */
    fun previousConfigFile(context: Context): File = File(context.filesDir, "face-prev.json")

    /** An incoming photo lands here and is decoded before it replaces the dial. */
    fun stagingPhotoFile(context: Context): File = File(context.filesDir, "face-staging.png")
    fun configFile(context: Context): File = File(context.filesDir, "face.json")

    /** What the running face says it is showing, answered to the phone on request. */
    fun reportFile(context: Context): File = File(context.filesDir, "face-report.json")

    fun files(context: Context): FaceFiles = FaceFiles(context.filesDir)

    /**
     * Serialises a file transaction against recovery. The listener holds this
     * across backup, replace and finish, so a watch face start or query cannot
     * roll back a save that is still in progress.
     */
    fun <T> withLock(block: () -> T): T = synchronized(this) { block() }

    /**
     * Repairs an interrupted write (journal present) or a corrupt current file
     * (fall back to the previous usable copy). Safe to call on every start and
     * before answering a phone query; a healthy watch returns [FaceRecovery.None].
     */
    @Synchronized
    fun recoverIfNeeded(context: Context): FaceRecovery {
        val files = files(context)
        var result = files.recover()
        if (result == FaceRecovery.None) {
            val current = parseConfig(configFile(context))
            val needsPrevious = (current == null && previousConfigFile(context).exists()) ||
                (current != null && current.photoHash.isNotBlank() && !validPhoto(photoFile(context)))
            if (needsPrevious) {
                val previous = parseConfig(previousConfigFile(context))
                val previousPhotoOk = previous == null ||
                    previous.photoHash.isBlank() ||
                    validPhoto(previousPhotoFile(context))
                if (previous != null && previousPhotoOk && files.restorePrevious()) {
                    result = FaceRecovery.Restored
                    FaceRefresh.notifyChanged()
                }
            }
        }
        return result
    }

    private fun validPhoto(file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, options)
            options.outWidth > 0 && options.outHeight > 0
        }.getOrDefault(false)
    }

    fun readConfig(context: Context): FaceConfig =
        parseConfig(configFile(context)) ?: FaceConfig()

    private fun parseConfig(file: File): FaceConfig? {
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText())
            FaceConfig(
                name = json.optString("name", "Keepsake"),
                handColor = json.optLong("handColor", FaceConfig.DEFAULT_HAND_COLOR.toLong()).toInt(),
                complications = readComplications(json),
                pins = readPins(json),
                dimAmbient = json.optBoolean("dimAmbient", true),
                minuteResolution = json.optBoolean("minuteResolution", true),
                layout = json.optString("layout", FaceConfig.LAYOUT_FULL_BLEED),
                flatAmbient = json.optBoolean("flatAmbient", false),
                updatedAt = json.optLong("updatedAt", 0L),
                photoHash = json.optString("photoHash", ""),
                secondsStyle = json.optString("secondsStyle", FaceConfig.SECONDS_RING),
                revision = json.optLong("revision", 0L),
                shade = json.optDouble("shade", 0.0).toFloat().coerceIn(0f, 0.85f),
                clockY = json.optDouble("clockY", 0.36).toFloat().coerceIn(0.15f, 0.5f),
                autoLeanLowBattery = json.optBoolean("autoLeanLowBattery", false),
            )
        }.getOrNull()
    }

    /**
     * The lane names are positional: a blank is a position this face leaves empty
     * and has to stay empty, or every lane below it would slide into a slot bound
     * to the lane that was cleared. The key's presence is what decides, so a face
     * with every lane cleared stays that way instead of reloading the defaults.
     * Configs written before the list was positional stored one name under
     * "complication"; those still load. [DEFAULT_COMPLICATIONS] fills in only a
     * config that carries neither.
     */
    private fun readComplications(json: JSONObject): List<String> {
        if (json.has("complications")) {
            val array = json.optJSONArray("complications") ?: JSONArray()
            return (0 until array.length()).map { array.optString(it) }.take(FaceConfig.SLOT_COUNT)
        }
        return json.optString("complication")
            .takeIf { it.isNotBlank() }
            ?.let(::listOf)
            ?: FaceConfig.DEFAULT_COMPLICATIONS
    }

    /**
     * The pins are positional beside the lane names, so a missing or short array
     * leaves the lanes it does not cover unpinned rather than shifting a pin onto
     * a lane that never asked for one.
     */
    private fun readPins(json: JSONObject): List<Boolean> =
        json.optJSONArray("lanePins")?.let { array ->
            (0 until minOf(array.length(), FaceConfig.SLOT_COUNT)).map {
                array.optBoolean(it, false)
            }
        }.orEmpty()

    fun encodeConfig(config: FaceConfig): String {
        val json = JSONObject()
            .put("name", config.name)
            .put("handColor", config.handColor.toLong() and 0xFFFFFFFFL)
            .put("complications", JSONArray(config.complications))
            .put("lanePins", JSONArray(config.pins))
            .put("dimAmbient", config.dimAmbient)
            .put("minuteResolution", config.minuteResolution)
            .put("layout", config.layout)
            .put("flatAmbient", config.flatAmbient)
            .put("updatedAt", config.updatedAt)
            .put("photoHash", config.photoHash)
            .put("secondsStyle", config.secondsStyle)
            .put("revision", config.revision)
            .put("shade", config.shade.toDouble())
            .put("clockY", config.clockY.toDouble())
            .put("autoLeanLowBattery", config.autoLeanLowBattery)
        return json.toString()
    }

    fun writeConfig(context: Context, config: FaceConfig) {
        files(context).writeConfig(encodeConfig(config))
    }
}
