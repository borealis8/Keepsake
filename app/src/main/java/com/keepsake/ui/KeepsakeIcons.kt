package com.keepsake.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The two icons material-icons-core does not ship. Drawn here so the APK does
 * not carry the whole extended icon pack for two glyphs.
 */
object KeepsakeIcons {

    val Folder: ImageVector by lazy {
        ImageVector.Builder(
            name = "Folder",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 4f)
                lineTo(4f, 4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
                lineTo(2f, 18f)
                curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
                lineTo(20f, 20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
                lineTo(22f, 8f)
                curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f)
                lineTo(12f, 6f)
                close()
            }
        }.build()
    }

    val Photo: ImageVector by lazy {
        ImageVector.Builder(
            name = "Photo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f) {
                moveTo(4.5f, 4.5f)
                lineTo(19.5f, 4.5f)
                lineTo(19.5f, 19.5f)
                lineTo(4.5f, 19.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 17.5f)
                lineTo(10f, 10f)
                lineTo(14f, 15f)
                lineTo(16.5f, 11.5f)
                lineTo(19f, 17.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(16f, 6.6f)
                curveTo(17.1f, 6.6f, 18f, 7.5f, 18f, 8.6f)
                curveTo(18f, 9.7f, 17.1f, 10.6f, 16f, 10.6f)
                curveTo(14.9f, 10.6f, 14f, 9.7f, 14f, 8.6f)
                curveTo(14f, 7.5f, 14.9f, 6.6f, 16f, 6.6f)
                close()
            }
        }.build()
    }
}
