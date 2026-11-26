package com.keepsake.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * All app state lives in one small JSON file in the app's private storage: the
 * faces the user built, which one is active, and the folder they granted.
 * Nothing leaves the device.
 */
class FaceStore(context: Context) {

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

    init {
        load()
    }

    fun upsert(face: Face) {
        faces = (listOf(face) + faces.filterNot { it.id == face.id }).take(40)
        if (activeId == null) activeId = face.id
        persist()
    }

    fun activate(id: String?) {
        activeId = id
        persist()
    }

    fun delete(id: String) {
        faces = faces.filterNot { it.id == id }
        if (activeId == id) activeId = faces.firstOrNull()?.id
        persist()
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

    private fun file(): File = File(appContext.filesDir, "keepsake.json")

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
        put("layout", face.layout.name)
        put("zoom", face.zoom.toDouble())
        put("focusX", face.focusX.toDouble())
        put("focusY", face.focusY.toDouble())
        put("handColor", face.handColor)
        put("complications", JSONArray(face.complications.map { it.name }))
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
        val complications = mutableListOf<Complication>()
        json.optJSONArray("complications")?.let { array ->
            for (index in 0 until array.length()) {
                val name = array.optString(index)
                Complication.entries.firstOrNull { it.name == name }?.let(complications::add)
            }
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
            layout = enumOrDefault(json.optString("layout"), FaceLayout.FullBleed),
            zoom = json.optDouble("zoom", 1.15).toFloat(),
            focusX = json.optDouble("focusX", 0.5).toFloat(),
            focusY = json.optDouble("focusY", 0.5).toFloat(),
            handColor = json.optLong("handColor", 0xFFE9B98A),
            complications = if (complications.isEmpty()) {
                listOf(Complication.Steps, Complication.Battery, Complication.Date)
            } else {
                complications
            },
            lean = lean,
            leanInstalled = json.optBoolean("leanInstalled", false),
            createdAt = json.optLong("createdAt", System.currentTimeMillis()),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
