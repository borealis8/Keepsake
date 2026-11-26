package com.keepsake.wear

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * The face as the watch draws it. The photo itself lives beside this config as a
 * flattened PNG, so the watch never has to decode or crop the original.
 */
data class FaceConfig(
    val name: String = "Keepsake",
    val handColor: Int = DEFAULT_HAND_COLOR,
    val complication: String = "Date",
    val dimAmbient: Boolean = true,
    val minuteResolution: Boolean = true,
    val flatAmbient: Boolean = false,
    val updatedAt: Long = 0L,
) {
    companion object {
        const val DEFAULT_HAND_COLOR = 0xFFE9B98A.toInt()
    }
}

/** Config + photo cached on the watch, last written by the phone over the data layer. */
object FaceCache {
    const val PATH = "/keepsake/face"

    fun photoFile(context: Context): File = File(context.filesDir, "face.png")
    fun configFile(context: Context): File = File(context.filesDir, "face.json")

    fun readConfig(context: Context): FaceConfig {
        val file = configFile(context)
        if (!file.exists()) return FaceConfig()
        return runCatching {
            val json = JSONObject(file.readText())
            FaceConfig(
                name = json.optString("name", "Keepsake"),
                handColor = json.optLong("handColor", FaceConfig.DEFAULT_HAND_COLOR.toLong()).toInt(),
                complication = json.optString("complication", "Date"),
                dimAmbient = json.optBoolean("dimAmbient", true),
                minuteResolution = json.optBoolean("minuteResolution", true),
                flatAmbient = json.optBoolean("flatAmbient", false),
                updatedAt = json.optLong("updatedAt", 0L),
            )
        }.getOrDefault(FaceConfig())
    }

    fun writeConfig(context: Context, config: FaceConfig) {
        val json = JSONObject()
            .put("name", config.name)
            .put("handColor", config.handColor.toLong() and 0xFFFFFFFFL)
            .put("complication", config.complication)
            .put("dimAmbient", config.dimAmbient)
            .put("minuteResolution", config.minuteResolution)
            .put("flatAmbient", config.flatAmbient)
            .put("updatedAt", config.updatedAt)
        configFile(context).writeText(json.toString())
    }
}
