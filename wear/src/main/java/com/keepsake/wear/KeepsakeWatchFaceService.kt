package com.keepsake.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.SurfaceHolder
import androidx.wear.watchface.CanvasComplicationFactory
import androidx.wear.watchface.CanvasType
import androidx.wear.watchface.ComplicationSlot
import androidx.wear.watchface.ComplicationSlotsManager
import androidx.wear.watchface.DrawMode
import androidx.wear.watchface.Renderer
import androidx.wear.watchface.WatchFace
import androidx.wear.watchface.WatchFaceService
import androidx.wear.watchface.WatchFaceType
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.complications.ComplicationSlotBounds
import androidx.wear.watchface.complications.DefaultComplicationDataSourcePolicy
import androidx.wear.watchface.complications.SystemDataSources
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.rendering.CanvasComplicationDrawable
import androidx.wear.watchface.complications.rendering.ComplicationDrawable
import androidx.wear.watchface.style.CurrentUserStyleRepository
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * The face Wear OS draws: the phone's photo inside the dial, the time, and two
 * complication slots the wearer fills from the system complication picker.
 */
@Suppress("DEPRECATION")
class KeepsakeWatchFaceService : WatchFaceService() {

    override fun createComplicationSlotsManager(
        currentUserStyleRepository: CurrentUserStyleRepository,
    ): ComplicationSlotsManager {
        val config = FaceCache.readConfig(this)
        val factory = CanvasComplicationFactory { watchState, listener ->
            CanvasComplicationDrawable(ComplicationDrawable(this), watchState, listener)
        }
        val types = listOf(
            ComplicationType.SHORT_TEXT,
            ComplicationType.RANGED_VALUE,
            ComplicationType.EMPTY,
        )

        val chosen = ComplicationSlot.createRoundRectComplicationSlotBuilder(
            /* id = */ 100,
            factory,
            types,
            DefaultComplicationDataSourcePolicy(
                dataSourceFor(config.complication),
                ComplicationType.SHORT_TEXT,
            ),
            ComplicationSlotBounds(RectF(0.24f, 0.10f, 0.76f, 0.23f)),
        ).build()

        val secondary = ComplicationSlot.createRoundRectComplicationSlotBuilder(
            /* id = */ 101,
            factory,
            types,
            DefaultComplicationDataSourcePolicy(
                SystemDataSources.DATA_SOURCE_DAY_OF_WEEK,
                ComplicationType.SHORT_TEXT,
            ),
            ComplicationSlotBounds(RectF(0.18f, 0.71f, 0.82f, 0.83f)),
        ).build()

        return ComplicationSlotsManager(listOf(chosen, secondary), currentUserStyleRepository)
    }

    override suspend fun createWatchFace(
        surfaceHolder: SurfaceHolder,
        watchState: WatchState,
        complicationSlotsManager: ComplicationSlotsManager,
        currentUserStyleRepository: CurrentUserStyleRepository,
    ): WatchFace {
        val config = FaceCache.readConfig(this)
        val renderer = PhotoFaceRenderer(
            surfaceHolder,
            currentUserStyleRepository,
            watchState,
            config,
            complicationSlotsManager,
            FaceCache.photoFile(this),
        )
        return WatchFace(WatchFaceType.DIGITAL, renderer)
    }

    private fun dataSourceFor(choice: String): Int = when (choice) {
        "Steps" -> SystemDataSources.DATA_SOURCE_STEP_COUNT
        "Battery" -> SystemDataSources.DATA_SOURCE_WATCH_BATTERY
        else -> SystemDataSources.DATA_SOURCE_DAY_OF_WEEK
    }
}

@Suppress("DEPRECATION")
private class PhotoFaceRenderer(
    surfaceHolder: SurfaceHolder,
    currentUserStyleRepository: CurrentUserStyleRepository,
    watchState: WatchState,
    private val config: FaceConfig,
    private val slots: ComplicationSlotsManager,
    private val photoFile: java.io.File,
) : Renderer.CanvasRenderer2<Renderer.SharedAssets>(
    surfaceHolder,
    currentUserStyleRepository,
    watchState,
    CanvasType.HARDWARE,
    // Minute-only faces are told to redraw once a minute and a bit; this is the
    // real battery lever behind the Lean tab's "minute-resolution time".
    if (config.minuteResolution) 15_000L else 1_000L,
    clearWithBackgroundTintBeforeRenderingHighlightLayer = false,
) {

    private var photo: Bitmap? = null
    private var photoStamp = -1L

    private val timePaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private val datePaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.18f
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint()

    private fun photo(): Bitmap? {
        val stamp = photoFile.lastModified()
        if (stamp != photoStamp) {
            photoStamp = stamp
            photo = if (stamp > 0L) BitmapFactory.decodeFile(photoFile.absolutePath) else null
        }
        return photo
    }

    override fun render(
        canvas: Canvas,
        bounds: Rect,
        zonedDateTime: ZonedDateTime,
        sharedAssets: Renderer.SharedAssets,
    ) {
        val ambient = renderParameters.drawMode == DrawMode.AMBIENT
        drawDial(canvas, bounds, zonedDateTime, ambient)
        slots.complicationSlots.values.forEach { slot ->
            slot.render(canvas, zonedDateTime, renderParameters)
        }
    }

    override fun renderHighlightLayer(
        canvas: Canvas,
        bounds: Rect,
        zonedDateTime: ZonedDateTime,
        sharedAssets: Renderer.SharedAssets,
    ) {
        // The dial stays legible on its own; no separate highlight pass.
    }

    override suspend fun createSharedAssets(): Renderer.SharedAssets = object : Renderer.SharedAssets {
        override fun onDestroy() = Unit
    }

    private fun drawDial(canvas: Canvas, bounds: Rect, time: ZonedDateTime, ambient: Boolean) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f * 0.98f

        canvas.drawColor(Color.BLACK)

        canvas.save()
        val dial = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        canvas.clipPath(dial)

        val bitmap = photo()
        if (ambient && config.flatAmbient) {
            canvas.drawColor(Color.BLACK)
        } else if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
            val scale = max(w / bitmap.width, h / bitmap.height)
            val dw = bitmap.width * scale
            val dh = bitmap.height * scale
            val dst = RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
            bitmapPaint.alpha = if (ambient) 34 else 255
            canvas.drawBitmap(bitmap, null, dst, bitmapPaint)
        } else {
            canvas.drawColor(Color.rgb(22, 30, 28))
        }

        if (ambient && config.flatAmbient) {
            // Already black: nothing to dim.
        } else if (ambient && config.dimAmbient) {
            scrimPaint.color = Color.argb(196, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        } else if (ambient) {
            scrimPaint.color = Color.argb(70, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
        canvas.restore()

        datePaint.textSize = radius * 0.10f
        datePaint.color = if (ambient) Color.rgb(126, 122, 116) else Color.rgb(246, 241, 233)
        canvas.drawText(
            time.format(DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())).uppercase(Locale.getDefault()),
            cx,
            cy - radius * 0.22f,
            datePaint,
        )

        timePaint.textSize = radius * 0.50f
        timePaint.color = if (ambient) Color.rgb(150, 145, 138) else config.handColor
        val label = time.format(DateTimeFormatter.ofPattern(if (config.minuteResolution) "H:mm" else "H:mm:ss"))
        canvas.drawText(label, cx, cy + radius * 0.36f, timePaint)
    }
}
