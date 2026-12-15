package com.keepsake.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Faces taken off the list, with the seats they held, so Undo can put them back
 * where they were instead of at the end.
 */
data class Removal(
    val faces: List<Face>,
    val indices: List<Int>,
    val activeId: String?,
    /** When the undo window closes, on the store's clock. */
    val expiresAt: Long,
)

/**
 * All app state lives in one small JSON file in the app's private storage: the
 * faces the user built, which one is active, and the folder they granted.
 * Nothing leaves the device.
 *
 * [fileName] exists for tests: two stores in one process can then hold separate
 * files instead of overwriting the app's own state.
 */
class FaceStore(
    context: Context,
    private val fileName: String = "keepsake.json",
    /** Injectable so the undo window can be tested without waiting for it. */
    private val clock: () -> Long = System::currentTimeMillis,
    private val undoWindowMs: Long = UNDO_WINDOW_MS,
) {

    private val appContext = context.applicationContext

    var faces by mutableStateOf<List<Face>>(emptyList())
        private set

    var activeId by mutableStateOf<String?>(null)
        private set

    var folderUri by mutableStateOf<String?>(null)
        private set

    var folderName by mutableStateOf<String?>(null)
        private set

    var autoFace by mutableStateOf(true)
        private set

    /**
     * The last delete, kept until it is undone or dismissed. One delete is
     * recoverable; the bar says which, and a second delete replaces it.
     */
    var lastRemoval by mutableStateOf<Removal?>(null)
        private set

    init {
        load()
    }

    fun upsert(face: Face) {
        // An edit rewrites the face where it already sits; only a new face
        // lands on top, so renaming or retinting never reshuffles the row.
        faces = if (faces.any { it.id == face.id }) {
            faces.map { if (it.id == face.id) face else it }
        } else {
            (listOf(face) + faces).take(40)
        }
        if (activeId == null) activeId = face.id
        persist()
    }

    fun activate(id: String?) {
        activeId = id
        persist()
    }

    fun delete(id: String) {
        val index = faces.indexOfFirst { it.id == id }
        if (index < 0) return
        lastRemoval = Removal(
            faces = listOf(faces[index]),
            indices = listOf(index),
            activeId = activeId,
            expiresAt = clock() + undoWindowMs,
        )
        faces = faces.filterNot { it.id == id }
        if (activeId == id) activeId = faces.firstOrNull()?.id
        persist()
    }

    /** Removes every face, recorded as one removal so Undo brings them all back. */
    fun clearFaces() {
        if (faces.isEmpty()) return
        lastRemoval = Removal(
            faces = faces.toList(),
            indices = faces.indices.toList(),
            activeId = activeId,
            expiresAt = clock() + undoWindowMs,
        )
        faces = emptyList()
        activeId = null
        persist()
    }

    /** Puts the last removal back in its seats, with the face that was active. */
    fun undo() {
        val removal = lastRemoval ?: return
        val rebuilt = faces.toMutableList()
        removal.faces.zip(removal.indices)
            .sortedBy { it.second }
            .forEach { (face, index) -> rebuilt.add(index.coerceIn(0, rebuilt.size), face) }
        faces = rebuilt.take(40)
        activeId = removal.activeId?.takeIf { id -> faces.any { it.id == id } } ?: activeId
        lastRemoval = null
        persist()
    }

    fun dismissRemoval() {
        lastRemoval = null
    }

    /**
     * Drops the removal once its window has passed. The screen calls this when
     * the window runs out, so the bar cannot sit on the list forever and hide
     * whatever moves into its place.
     */
    fun expireRemoval() {
        val removal = lastRemoval ?: return
        if (clock() >= removal.expiresAt) lastRemoval = null
    }

    /**
     * A new face from [id]'s settings, sitting next to it in the list. The photo
     * and every choice carry over; the id is new, so the copy is its own face and
     * pushing it leaves the original alone.
     */
    fun duplicate(id: String): Face? {
        val source = face(id) ?: return null
        val at = faces.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it + 1 }
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = copyName(source.name),
            createdAt = System.currentTimeMillis(),
        )
        faces = faces.toMutableList().apply { add(at.coerceIn(0, size), copy) }.take(40)
        persist()
        return copy
    }

    /** "Harbour copy", then "Harbour copy 2", so two copies never share a name. */
    private fun copyName(base: String): String {
        val taken = faces.mapTo(mutableSetOf()) { it.name }
        var candidate = "$base copy"
        var n = 2
        while (candidate in taken) {
            candidate = "$base copy $n"
            n++
        }
        return candidate
    }

    fun setFolder(uri: String?, name: String?) {
        folderUri = uri
        folderName = name
        persist()
    }

    fun updateAutoFace(value: Boolean) {
        autoFace = value
        persist()
    }

    fun activeFace(): Face? = faces.firstOrNull { it.id == activeId } ?: faces.firstOrNull()

    fun face(id: String?): Face? = faces.firstOrNull { it.id == id }

    private fun file(): File = File(appContext.filesDir, fileName)

    private fun persist() {
        runCatching {
            val root = JSONObject()
            root.put("faces", JSONArray(faces.map(::encodeFace)))
            root.put("activeId", activeId ?: JSONObject.NULL)
            root.put("folderUri", folderUri ?: JSONObject.NULL)
            root.put("folderName", folderName ?: JSONObject.NULL)
            root.put("autoFace", autoFace)
            file().writeText(root.toString())
        }
    }

    private fun load() {
        runCatching {
            val source = file().takeIf { it.exists() } ?: return
            val root = JSONObject(source.readText())
            val array = root.optJSONArray("faces") ?: JSONArray()
            faces = (0 until array.length()).mapNotNull { index ->
                runCatching { decodeFace(array.getJSONObject(index)) }.getOrNull()
            }
            activeId = root.optString("activeId").takeIf { it.isNotEmpty() && it != "null" }
            folderUri = root.optString("folderUri").takeIf { it.isNotEmpty() && it != "null" }
            folderName = root.optString("folderName").takeIf { it.isNotEmpty() && it != "null" }
            autoFace = root.optBoolean("autoFace", true)
        }
    }

    private fun encodeFace(face: Face): JSONObject = JSONObject().apply {
        put("id", face.id)
        put("name", face.name)
        put("photo", face.photoUri)
        put("treatment", face.treatment.name)
        put("enhance", face.enhance)
        put("oledBlacks", face.oledBlacks)
        put("secondsStyle", face.secondsStyle.name)
        put("layout", face.layout.name)
        put("zoom", face.zoom.toDouble())
        put("focusX", face.focusX.toDouble())
        put("focusY", face.focusY.toDouble())
        put("handColor", face.handColor)
        // Positional, with an empty name for a lane this face leaves empty: the
        // rows are slot positions, so a stored face must remember which ones are
        // blank rather than packing the filled lanes to the front.
        put("lanes", JSONArray(face.lanes.map { it?.name ?: "" }))
        // Positional with the lanes above: a pin belongs to a position, so it
        // travels with the name in that position and nowhere else.
        put("lanePins", JSONArray(face.pins))
        put(
            "lean",
            JSONObject().apply {
                put("dimAmbient", face.lean.dimAmbient)
                put("minuteHands", face.lean.minuteHands)
                put("sixteenColour", face.lean.sixteenColour)
                put("flatAmbient", face.lean.flatAmbient)
            },
        )
        put("leanInstalled", face.leanInstalled)
        put("createdAt", face.createdAt)
    }

    private fun decodeFace(json: JSONObject): Face {
        val lanes = json.optJSONArray("lanes")?.let { array ->
            (0 until minOf(array.length(), LANES)).map { index ->
                Complication.entries.firstOrNull { it.name == array.optString(index) }
            }
        }
        // Faces saved before the lanes were positional stored the filled lanes
        // only; those still load, packed to the front as they always were.
        val packed = mutableListOf<Complication>()
        json.optJSONArray("complications")?.let { array ->
            for (index in 0 until array.length()) {
                val name = array.optString(index)
                Complication.entries.firstOrNull { it.name == name }?.let(packed::add)
            }
        }
        // The key's presence decides, not whether any lane is filled: a face saved
        // with every lane cleared must come back empty instead of reloading the
        // defaults it was saved without.
        val savedPins = json.optJSONArray("lanePins")?.let { array ->
            (0 until minOf(array.length(), LANES)).map { array.optBoolean(it, false) }
        }.orEmpty()
        val positions = when {
            json.has("lanes") -> ((lanes ?: emptyList()) + List(LANES) { null }).take(LANES)
            packed.isNotEmpty() -> (packed + List(LANES) { null }).take(LANES)
            else -> Face.DEFAULT_LANES
        }
        val leanJson = json.optJSONObject("lean")
        val lean = LeanConfig(
            dimAmbient = leanJson?.optBoolean("dimAmbient", true) ?: true,
            minuteHands = leanJson?.optBoolean("minuteHands", true) ?: true,
            sixteenColour = leanJson?.optBoolean("sixteenColour", true) ?: true,
            flatAmbient = leanJson?.optBoolean("flatAmbient", leanJson.optBoolean("noTiltFade", false))
                ?: false,
        )
        return Face(
            id = json.getString("id"),
            name = json.getString("name"),
            photoUri = json.getString("photo"),
            treatment = enumOrDefault(json.optString("treatment"), Treatment.Full),
            enhance = json.optBoolean("enhance", false),
            oledBlacks = json.optBoolean("oledBlacks", false),
            secondsStyle = enumOrDefault(json.optString("secondsStyle"), SecondsStyle.Ring),
            layout = enumOrDefault(json.optString("layout"), FaceLayout.FullBleed),
            zoom = json.optDouble("zoom", 1.0).toFloat(),
            focusX = json.optDouble("focusX", 0.5).toFloat(),
            focusY = json.optDouble("focusY", 0.5).toFloat(),
            handColor = HandTone.canonical(json.optLong("handColor", HandTone.Amber.argb)),
            lanes = positions,
            // A pin needs a lane to hold it: a stale flag on an empty position,
            // or on one whose source is a system feed, loads as unpinned.
            pins = List(LANES) { index ->
                savedPins.getOrElse(index) { false } &&
                    positions[index]?.pinnable == true
            },
            lean = lean,
            leanInstalled = json.optBoolean("leanInstalled", false),
            createdAt = json.optLong("createdAt", System.currentTimeMillis()),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    companion object {
        /** Long enough to notice a mis-tap, short enough not to linger. */
        const val UNDO_WINDOW_MS = 8_000L
    }
}
