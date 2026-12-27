package com.keepsake.data

import android.content.ComponentName
import org.json.JSONArray
import org.json.JSONObject

/** One lane as the watch reports it: what filled it, and whether it has value. */
data class LaneReport(
    val lane: Int,
    val intended: String,
    /**
     * Why it is empty, as the face saw it: a lane with no source at all, one whose
     * source needs a permission on the watch, and one whose source is bound but
     * has no value need three different fixes. Older watch builds send no state,
     * so the parser derives one from their "empty" flag.
     */
    val state: String,
    /**
     * False when a different app is answering the slot than the one the lane
     * names — a pinned slot still holding the binding it had before the phone
     * changed the lane, or an unpinned one the wearer pointed elsewhere. A system
     * lane, and one with nothing bound, reads as a match: the state already says
     * whether it has anything. Older watch builds send no field, which reads as a
     * match.
     */
    val matchesRoute: Boolean = true,
    /** Whether the wearer pinned this lane to the app its name promises. */
    val pinned: Boolean = false,
    /**
     * The component answering the slot, or blank when nothing is bound. On a
     * mismatched lane it names the app that has to be replaced, and on a pinned
     * lane with a blank source it says the pin never took.
     */
    val source: String = "",
    /**
     * The answering app as the watch names it ("Weather", "Clock"), or blank for
     * a report from an older watch build. Only the watch can resolve a package to
     * an app name, because the phone has none of the watch's apps installed.
     */
    val app: String = "",
) {
    /**
     * Not confirmed live: empty, answering with the wrong app, or holding a value
     * no app will claim. The last case used to read as live, which told a wearer a
     * lane was fine while nothing could say what filled it.
     */
    val empty: Boolean get() = state != "live"

    /** The answering app's package, for a sentence; blank when nothing is bound. */
    val sourceApp: String
        get() = ComponentName.unflattenFromString(source)?.packageName.orEmpty()

    /**
     * Who fills this lane, in one line for the Watch tab. Never blank: a lane with
     * nothing bound says so rather than leaving the row to be guessed at.
     */
    val answering: String
        get() = when {
            // A value with no source is not an empty lane: the system is drawing
            // something, it just will not say whose it is. Saying nothing answers
            // the lane here would contradict the value on the dial.
            source.isBlank() && state == "unknown-app" -> "A value, from an app the watch cannot name"
            // A system lane's default data has no provider to name, so the watch
            // itself is the answer; the app name is the only thing to show.
            app.isNotBlank() -> "Answered by $app"
            source.isBlank() -> "No app answering"
            else -> "Answered by ${sourceApp.ifBlank { source }}"
        }

    /** The lane's saved name, or a stand-in for a report that arrived without one. */
    private val label: String get() = intended.ifBlank { "this lane" }

    /** The answering app in a sentence: its name when the watch sent one. */
    private val appName: String get() = app.ifBlank { sourceApp }

    /**
     * What the wearer has to do, in the phone's words; never blank.
     *
     * A different app in an unpinned lane is stated, not blamed: the wearer may
     * have picked it on the wrist, so the line names what is answering and leaves
     * the choice with them instead of calling the lane broken.
     */
    val advice: String
        get() = when {
            // The dial leaves this one blank on purpose: the app answering it is
            // already drawn by the lane that names it, and a second copy reads as
            // a wrong value under the right label.
            state == "other-app" ->
                "The watch leaves this lane blank rather than draw ${appName.ifBlank { "another app" }} " +
                    "twice — another lane already names it. Open this lane in the watch's editor " +
                    "and choose $label to fill it."
            // A value with no source: the slot is filled, but by an app the system
            // will not name. It cannot be checked against the lane's name, and it
            // is exactly what a stale binding looks like, so it is not called live.
            state == "unknown-app" ->
                "The watch draws a value here, but no app claims it — the system is filling " +
                    "the slot as a default. A pick in the watch's editor binds it to $label, and " +
                    "this line can then name what answers it."
            // No "apply the face again" here: measured on a Pixel Watch, picking
            // the face does not replace a binding a position already has. Unpinning
            // is what gives the wrist the choice back.
            !matchesRoute && pinned ->
                "Pinned to $label, but ${appName.ifBlank { "another app" }} is answering " +
                    "the slot. Unpin the lane, choose $label in the watch's editor, then pin it again."
            !matchesRoute ->
                "Shows ${appName.ifBlank { "another app" }} in place of $label. That is fine " +
                    "if you picked it on the wrist; otherwise open the lane in the watch's editor " +
                    "to choose $label."
            // No "apply the face again" and no blame on the pin: after an update
            // every slot answers nothing for a few seconds, and that looks exactly
            // like this. Say what it would be if it persists.
            pinned && source.isBlank() ->
                "Nothing is answering this slot yet. Straight after an update the face takes a " +
                    "few seconds to pick its sources up, so check again. If it stays empty, unpin " +
                    "the lane and choose a source in the watch's editor."
            else -> when (state) {
                // Measured on a Pixel Watch: this state also comes from Keepsake
                // itself missing its complication-data grant, so blaming only the
                // lane's app sends the wearer to a screen that looks fine. A slot
                // with nothing bound reports needs-source instead, so the pick on
                // the wrist is the second thing to try, not the first.
                "needs-permission" ->
                    "The watch reports a denied grant for this lane — the lane's app, or Keepsake " +
                        "itself. If both are already allowed, nothing is bound to the slot: edit the " +
                        "lane on the wrist and choose a source (unpin the lane first if you pinned it)."
                "needs-source" -> "No source picked on the wrist yet — edit the lane on the watch and choose one."
                "no-data" -> "Its source has no value right now; it fills in when the app has one."
                else -> "No value on the watch yet — edit the lane on the wrist and pick a source."
            }
        }
}

/**
 * What the dial on the wrist says it is showing. The phone used to be able to
 * tell a wearer nothing after a push except "sent", which left the interesting
 * question — did the lanes arrive with values — unanswerable from the phone.
 * Wear OS builds a complication's binding on the watch, so only the face itself
 * knows; this is its answer.
 */
data class WatchReport(
    /** The watch's own clock at the last draw, for display only. */
    val at: Long,
    /**
     * The push time the face was built from, stamped by this phone. Comparing it
     * against a push is a comparison of two readings of one clock, so a watch
     * running a few seconds off cannot make a fresh report look stale.
     */
    val configAt: Long,
    val lanes: List<LaneReport>,
    /** Additive watch diagnostics; false/null on older watch builds. */
    val autoLean: Boolean = false,
    val batteryPercent: Int? = null,
) {
    val live: Int get() = lanes.count { !it.empty }

    companion object {
        /** Null for an empty (no face has drawn yet) or unreadable answer. */
        fun parse(text: String?): WatchReport? {
            if (text.isNullOrBlank()) return null
            return runCatching {
                val json = JSONObject(text)
                val array = json.optJSONArray("lanes") ?: JSONArray()
                val lanes = (0 until array.length()).mapNotNull { index ->
                    val lane = runCatching { array.getJSONObject(index) }.getOrNull()
                        ?: return@mapNotNull null
                    LaneReport(
                        lane = lane.optInt("lane", index),
                        intended = lane.optString("intended"),
                        state = lane.optString("state").ifBlank {
                            if (lane.optBoolean("empty", true)) "no-data" else "live"
                        },
                        matchesRoute = lane.optBoolean("match", true),
                        pinned = lane.optBoolean("pinned", false),
                        source = lane.optString("source"),
                        app = lane.optString("app"),
                    )
                }
                if (lanes.isEmpty() && !json.has("at")) return null
                WatchReport(
                    at = json.optLong("at", 0L),
                    configAt = json.optLong("config", 0L),
                    lanes = lanes.sortedBy { it.lane },
                    autoLean = json.optBoolean("autoLean", false),
                    batteryPercent = if (json.has("battery") && !json.isNull("battery")) {
                        json.optInt("battery", -1).takeIf { it in 0..100 }
                    } else {
                        null
                    },
                )
            }.getOrNull()
        }
    }
}
