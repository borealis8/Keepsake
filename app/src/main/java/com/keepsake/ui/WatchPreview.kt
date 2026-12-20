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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.keepsake.data.Face
import com.keepsake.data.FaceLayout
import com.keepsake.data.LANE_BOUNDS
import com.keepsake.data.LANES
import com.keepsake.data.SecondsStyle
import com.keepsake.data.cropSquare
import com.keepsake.data.PhotoTone
import com.keepsake.data.photoMatrix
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
 * to the chosen complications drawn on top. Everything here is the same geometry the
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
    // The preview turns at the rate the wrist does: a sweeping hand needs the
    // same 30 frames a second the watch uses for it.
    LaunchedEffect(face.lean.minuteHands, face.secondsStyle) {
        val tick = when {
            face.lean.minuteHands -> 60_000L
            face.secondsStyle == SecondsStyle.Hand -> 33L
            else -> 1_000L
        }
        while (true) {
            now = LocalDateTime.now()
            delay(tick)
        }
    }
    val filter = rememberPhotoFilter(face, photo)
    Canvas(modifier) {
        drawWatchFace(face, photo, filter, ambient, showCase, now)
    }
}

private fun DrawScope.drawWatchFace(
    face: Face,
    photo: ImageBitmap?,
    filter: ColorFilter?,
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
                if (ambient && face.lean.flatAmbient) {
                    drawRect(Color.Black, topLeft = dial.topLeft, size = dial.size)
                } else {
                    drawPhoto(face, photo, filter, dial, ambient)
                }
                if (ambient && !face.lean.flatAmbient) {
                    drawRect(ambientVeil(face), topLeft = dial.topLeft, size = dial.size)
                }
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
                if (ambient && face.lean.flatAmbient) {
                    drawRect(Color(0xFF0F0D0C), topLeft = inner.topLeft, size = inner.size)
                } else {
                    drawPhoto(face, photo, filter, inner, ambient)
                }
            }
            drawCircle(
                color = Color(0x33F6F1E9),
                radius = innerRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            if (ambient && !face.lean.flatAmbient) {
                drawRect(ambientVeil(face), topLeft = dial.topLeft, size = dial.size)
            }
        }

        FaceLayout.Dial -> {
            clipPath(Path().apply { addOval(dial) }) {
                if (ambient && face.lean.flatAmbient) {
                    drawRect(Color.Black, topLeft = dial.topLeft, size = dial.size)
                } else {
                    drawPhoto(face, photo, filter, dial, ambient)
                    drawRect(
                        color = if (ambient) Color(0xCC0B0A09) else Color(0x990B0A09),
                        topLeft = dial.topLeft,
                        size = dial.size,
                    )
                }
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
            if (ambient && !face.lean.flatAmbient) {
                drawRect(ambientVeil(face), topLeft = dial.topLeft, size = dial.size)
            }
        }
    }

    drawCircle(
        color = Color(0x22F6F1E9),
        radius = dialRadius,
        center = center,
        style = Stroke(width = 0.8.dp.toPx()),
    )

    // The photo shade the phone chose, over the photo and under the type,
    // exactly where the watch lays it.
    if (face.shade > 0f && !(ambient && face.lean.flatAmbient)) {
        clipPath(Path().apply { addOval(dial) }) {
            drawRect(
                color = Color.Black.copy(alpha = face.shade.coerceIn(0f, 0.85f)),
                topLeft = dial.topLeft,
                size = dial.size,
            )
        }
    }

    // The seconds read the watch draws in second-resolution mode, in whichever
    // shape the face chose and in the numerals' own ink, so the preview cannot
    // promise a different dial.
    if (!face.lean.minuteHands) {
        val ink = if (ambient) Color(0xFF8A857E) else Color(face.handColor)
        if (face.secondsStyle == SecondsStyle.Hand) {
            drawSecondsHand(center, dialRadius, now.second + now.nano / 1_000_000_000.0, ink)
        } else {
            val ring = dialRadius * 0.93f
            val ringWidth = dialRadius * 0.02f
            drawCircle(
                color = Color(0x4DFFFFFF),
                radius = ring,
                center = center,
                style = Stroke(width = ringWidth),
            )
            drawArc(
                color = ink,
                startAngle = -90f,
                sweepAngle = 360f * now.second / 60f,
                useCenter = false,
                topLeft = Offset(center.x - ring, center.y - ring),
                size = Size(ring * 2f, ring * 2f),
                style = Stroke(width = ringWidth, cap = StrokeCap.Round),
            )
        }
    }

    // Type geometry is the watch's, to the fraction of the dial: the same size,
    // the same baseline, the same ink in the same mode. A preview that sets type
    // differently is a design the wrist will not honour.
    val timePaint = android.graphics.Paint().apply {
        isAntiAlias = true
        color = (if (ambient) Color(0xFF96918A) else Color(face.handColor)).toArgb()
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = dialRadius * 0.50f
    }
    val clockY = face.clockY.coerceIn(0.15f, 0.5f)
    val time = now.format(DateTimeFormatter.ofPattern("H:mm", Locale.getDefault()))
    drawContext.canvas.nativeCanvas.drawText(
        time,
        center.x,
        center.y + dialRadius * clockY,
        timePaint,
    )

    val datePaint = android.graphics.Paint().apply {
        isAntiAlias = true
        color = (if (ambient) Color(0xFF7E7A74) else Color(0xFFF6F1E9)).toArgb()
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = dialRadius * 0.10f
        letterSpacing = 0.18f
    }
    val date = now.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault()))
    drawContext.canvas.nativeCanvas.drawText(
        date,
        center.x,
        center.y + dialRadius * (clockY - 0.58f),
        datePaint,
    )

    // Every lane in the rectangle the watch gives it, rather than one line of
    // placeholders across the bottom: seven picks used to preview as six values
    // in a row, which promised a dial nobody could ever see.
    val lanePaint = android.graphics.Paint(datePaint).apply {
        color = (if (ambient) AMBIENT_INK else Color(face.handColor)).toArgb()
        textSize = dialRadius * 0.13f
        letterSpacing = 0.02f
    }
    face.lanes.take(LANES).forEachIndexed { index, complication ->
        if (complication == null) return@forEachIndexed
        val lane = LANE_BOUNDS.getOrNull(index) ?: return@forEachIndexed
        val surface = dial
        val x = surface.left + lane.centerX * surface.width
        val y = surface.top + lane.centerY * surface.height
        // The lane is a couple of characters wide at this size; the watch clips a
        // complication to its bounds, so the preview does too instead of drawing
        // a value across the photo.
        val widest = lane.right.minus(lane.left) * surface.width * 1.02f
        val measured = lanePaint.measureText(complication.previewValue)
        val size = if (measured > widest) {
            lanePaint.textSize * (widest / measured)
        } else {
            lanePaint.textSize
        }
        lanePaint.textSize = size
        // Baselines sit on the lane's middle, as the complication drawable centres
        // its text: half the cap height below the centre line.
        drawContext.canvas.nativeCanvas.drawText(
            complication.previewValue,
            x,
            y + size * 0.35f,
            lanePaint,
        )
    }
}

/**
 * The watch's seconds hand: centre to just inside the rim, with a hub at the
 * pivot, drawn before the readout so the digits stay whole behind it.
 */
private fun DrawScope.drawSecondsHand(center: Offset, radius: Float, seconds: Double, ink: Color) {
    val angle = Math.toRadians(seconds * 6.0 - 90.0)
    val dx = cos(angle).toFloat()
    val dy = sin(angle).toFloat()
    val tail = Offset(center.x - dx * radius * 0.10f, center.y - dy * radius * 0.10f)
    val tip = Offset(center.x + dx * radius * 0.88f, center.y + dy * radius * 0.88f)
    drawLine(ink, tail, tip, strokeWidth = radius * 0.018f, cap = StrokeCap.Round)
    drawCircle(ink, radius = radius * 0.03f, center = center)
}

private fun DrawScope.drawPhoto(
    face: Face,
    photo: ImageBitmap?,
    filter: ColorFilter?,
    target: Rect,
    ambient: Boolean,
) {
    if (photo == null || photo.width <= 0 || photo.height <= 0) {
        drawRect(Ink.Surface2, topLeft = target.topLeft, size = target.size)
        return
    }
    val crop = cropSquare(face, photo.width, photo.height)
    drawImage(
        image = photo,
        srcOffset = IntOffset(crop.left, crop.top),
        srcSize = IntSize(crop.side, crop.side),
        dstOffset = IntOffset(target.left.roundToInt(), target.top.roundToInt()),
        dstSize = IntSize(target.width.roundToInt(), target.height.roundToInt()),
        // Ambient keeps the photo as a ghost under a dim wash, exactly as the
        // watch draws it: 34 of 255, colour intact, then the wash on top.
        alpha = if (ambient) 34f / 255f else 1f,
        colorFilter = filter,
        filterQuality = FilterQuality.Medium,
    )
}

/** The dim the watch lays over an ambient dial, at its default strength. */
private val AMBIENT_SCRIM = Color(0xC4000000)

/** The same wash with the face's dim-ambient switch off: lighter, as the watch draws it. */
private val AMBIENT_SCRIM_SOFT = Color(0x46000000)

/** The wash the dial gets in ambient: the switch decides, exactly as on the wrist. */
private fun ambientVeil(face: Face): Color =
    if (face.lean.dimAmbient) AMBIENT_SCRIM else AMBIENT_SCRIM_SOFT

/** Ink the watch uses for ambient type and lanes. */
private val AMBIENT_INK = Color(0xFF96918A)

/** The photo's measurements, taken once per decode rather than per frame. */
@Composable
fun rememberPhotoTone(photo: ImageBitmap?): PhotoTone? =
    remember(photo) {
        photo?.let { image -> runCatching { PhotoTone.of(image.asAndroidBitmap()) }.getOrNull() }
    }

/** The matrix to draw [photo] with for [face]: its treatment, plus Enhance when on. */
@Composable
fun rememberPhotoFilter(face: Face, photo: ImageBitmap?): ColorFilter? {
    val tone = rememberPhotoTone(photo)
    return remember(face.treatment, face.enhance, face.oledBlacks, tone) {
        photoMatrix(face.treatment, if (face.enhance) tone else null, face.oledBlacks)
            ?.let { ColorFilter.colorMatrix(ColorMatrix(it.copyOf())) }
    }
}
