package com.keepsake.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.keepsake.data.Complication
import com.keepsake.data.Face
import com.keepsake.data.FaceLayout
import com.keepsake.data.Treatment
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The wrist preview: a round Pixel Watch case with the photo, the time and up
 * to three complications drawn on top. Everything here is the same geometry the
 * exported face uses, so what you see is what the phone would flatten.
 */
@Composable
fun WatchPreview(
    face: Face,
    photo: ImageBitmap?,
    modifier: Modifier = Modifier,
    ambient: Boolean = false,
    showCase: Boolean = true,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000)
        }
    }
    Canvas(modifier) {
        drawWatchFace(face, photo, ambient, showCase, now)
    }
}

private fun DrawScope.drawWatchFace(
    face: Face,
    photo: ImageBitmap?,
    ambient: Boolean,
    showCase: Boolean,
    now: LocalDateTime,
) {
    val d = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val caseRadius = d / 2f * 0.97f
    val dialRadius = if (showCase) caseRadius * 0.86f else caseRadius

    if (showCase) {
        drawCircle(Ink.Case, radius = caseRadius, center = center)
        drawCircle(
            color = Ink.CaseRing,
            radius = caseRadius - 1.dp.toPx(),
            center = center,
            style = Stroke(width = 1.4.dp.toPx()),
        )
        drawRoundRect(
            color = Ink.Crown,
            topLeft = Offset(size.width - 3.dp.toPx(), center.y - d * 0.06f),
            size = Size(2.5.dp.toPx(), d * 0.12f),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
    }

    val dial = Rect(
        center.x - dialRadius,
        center.y - dialRadius,
        center.x + dialRadius,
        center.y + dialRadius,
    )

    when (face.layout) {
        FaceLayout.FullBleed -> {
            drawCircle(Color(0xFF12100E), dialRadius, center)
            clipPath(Path().apply { addOval(dial) }) {
                drawPhoto(face, photo, dial, ambient)
            }
        }

        FaceLayout.Window -> {
            drawCircle(Color(0xFF0F0D0C), dialRadius, center)
            val innerRadius = dialRadius * 0.66f
            val inner = Rect(
                center.x - innerRadius,
                center.y - innerRadius,
                center.x + innerRadius,
                center.y + innerRadius,
            )
            clipPath(Path().apply { addOval(inner) }) {
                drawPhoto(face, photo, inner, ambient)
            }
            drawCircle(
                color = Color(0x33F6F1E9),
                radius = innerRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        FaceLayout.Dial -> {
            clipPath(Path().apply { addOval(dial) }) {
                drawPhoto(face, photo, dial, ambient)
                drawRect(
                    color = if (ambient) Color(0xCC0B0A09) else Color(0x990B0A09),
                    topLeft = dial.topLeft,
                    size = dial.size,
                )
            }
            for (tick in 0 until 60 step 5) {
                val angle = Math.toRadians(tick * 6.0 - 90.0)
                val radius = dialRadius * 0.93f
                drawCircle(
                    color = Color(0x55F6F1E9),
                    radius = 1.3.dp.toPx(),
                    center = Offset(
                        center.x + (radius * cos(angle)).toFloat(),
                        center.y + (radius * sin(angle)).toFloat(),
                    ),
                )
            }
        }
    }

    drawCircle(
        color = Color(0x22F6F1E9),
        radius = dialRadius,
        center = center,
        style = Stroke(width = 0.8.dp.toPx()),
    )

    val timeColor = when {
        ambient -> Color(0xFF9A948D)
        else -> Color(face.handColor)
    }
    val timePaint = android.graphics.Paint().apply {
        isAntiAlias = true
        color = timeColor.toArgb()
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = dialRadius * 0.58f
        letterSpacing = -0.03f
    }
    val time = now.format(DateTimeFormatter.ofPattern("H:mm", Locale.getDefault()))
    drawContext.canvas.nativeCanvas.drawText(
        time,
        center.x,
        center.y + dialRadius * 0.19f,
        timePaint,
    )

    val metaPaint = android.graphics.Paint().apply {
        isAntiAlias = true
        color = (if (ambient) Color(0xFF8A857E) else Color(0xFFF6F1E9)).toArgb()
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = dialRadius * 0.115f
        letterSpacing = 0.1f
    }
    val date = now.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault()))
        .uppercase(Locale.getDefault())
    drawContext.canvas.nativeCanvas.drawText(date, center.x, center.y - dialRadius * 0.32f, metaPaint)

    if (face.complications.isNotEmpty()) {
        val values = face.complications.take(3).joinToString("   ") { valueOf(it) }
        val complicationPaint = android.graphics.Paint(metaPaint).apply {
            color = (if (ambient) Color(0xFF7E7A74) else Color(0xFFE9E3D9)).toArgb()
            textSize = dialRadius * 0.10f
            letterSpacing = 0.04f
        }
        drawContext.canvas.nativeCanvas.drawText(
            values,
            center.x,
            center.y + dialRadius * 0.58f,
            complicationPaint,
        )
    }
}

private fun valueOf(complication: Complication): String = complication.previewValue

private fun DrawScope.drawPhoto(
    face: Face,
    photo: ImageBitmap?,
    target: Rect,
    ambient: Boolean,
) {
    if (photo == null || photo.width <= 0 || photo.height <= 0) {
        drawRect(Ink.Surface2, topLeft = target.topLeft, size = target.size)
        return
    }
    val width = photo.width.toFloat()
    val height = photo.height.toFloat()
    val zoom = face.zoom.coerceIn(1f, 3f)
    val side = (minOf(width, height) / zoom).coerceAtLeast(1f)
    // A 1-pixel-wide photo would round the source rect to zero and throw inside drawImage.
    val srcW = side.roundToInt().coerceIn(1, photo.width)
    val srcH = side.roundToInt().coerceIn(1, photo.height)
    val left = ((width - srcW).coerceAtLeast(0f) * face.focusX.coerceIn(0f, 1f)).roundToInt()
    val top = ((height - srcH).coerceAtLeast(0f) * face.focusY.coerceIn(0f, 1f)).roundToInt()
    drawImage(
        image = photo,
        srcOffset = IntOffset(left, top),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(target.left.roundToInt(), target.top.roundToInt()),
        dstSize = IntSize(target.width.roundToInt(), target.height.roundToInt()),
        alpha = if (ambient) 0.4f else 1f,
        colorFilter = if (ambient) greyscale() else treatmentFilter(face.treatment),
        filterQuality = FilterQuality.Medium,
    )
}

private fun greyscale(): ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

fun treatmentFilter(treatment: Treatment): ColorFilter? = when (treatment) {
    Treatment.Full -> null
    Treatment.Dim -> ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToScale(0.62f, 0.63f, 0.68f, 1f)
        },
    )
    Treatment.Bloom -> ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToScale(1.16f, 1.10f, 1.0f, 1f)
            this[0, 4] = 16f
            this[1, 4] = 8f
        },
    )
    Treatment.Mono -> ColorFilter.colorMatrix(
        ColorMatrix().apply {
            setToSaturation(0f)
            setToScale(1.06f, 1.06f, 1.06f, 1f)
        },
    )
}
