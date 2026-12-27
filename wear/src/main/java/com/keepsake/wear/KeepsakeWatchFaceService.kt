package com.keepsake.wear

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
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
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.rendering.CanvasComplicationDrawable
import androidx.wear.watchface.complications.rendering.ComplicationDrawable
import androidx.wear.watchface.complications.rendering.ComplicationStyle
import androidx.wear.watchface.style.CurrentUserStyleRepository
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The face Wear OS draws: the phone's photo inside the dial, the time, and up to
 * seven complication lanes the wearer fills from the system complication picker.
 */
@Suppress("DEPRECATION")
class KeepsakeWatchFaceService : WatchFaceService() {

    override fun onCreate() {
        // A save interrupted by a restart leaves a journal; restore the last
        // usable face before Wear OS builds slots from the config.
        FaceCache.recoverIfNeeded(this)
        super.onCreate()
    }

    /**
     * One slot per lane in [slotBounds], so the face asks for as many as it draws.
     * Each lane's default source comes from the pushed config, with a system
     * source behind it for a watch that cannot provide the app's own, and a slot
     * is fixed to its app only where the phone pinned that lane.
     */
    override fun createComplicationSlotsManager(
        currentUserStyleRepository: CurrentUserStyleRepository,
    ): ComplicationSlotsManager {
        FaceCache.recoverIfNeeded(this)
        val config = FaceCache.readConfig(this)
        // Every dial position gets its slot here, whether or not the current face
        // names a lane for it. Wear OS enumerates a face's slots once, when the
        // face starts, and 1.2.1 has no API to add one later — so a position with
        // no slot can never draw anything, however the phone names it afterwards.
        // A lane the phone adds to a running face therefore has to land in a slot
        // that was already there, and a blank name simply leaves it without a
        // default source until the wearer picks one in the watch face editor.
        val slots = slotBounds.indices.mapNotNull { index ->
            slot(
                config.slotId(index),
                config.complications.getOrNull(index)?.takeIf { it.isNotBlank() },
                slotBounds[index],
                config.handColor,
                pinned = config.pinnedLane(index),
            )
        }
        return ComplicationSlotsManager(slots, currentUserStyleRepository)
    }

    /**
     * A default data source the watch cannot provide must not take the whole face
     * down on first run, so each slot is built on its own and skipped if it fails.
     */
    private fun slot(
        id: Int,
        choice: String?,
        bounds: RectF,
        handColor: Int,
        pinned: Boolean,
    ): ComplicationSlot? = runCatching {
        val route = choice?.let { LaneRouting.route(it) }
        val factory = CanvasComplicationFactory { watchState, listener ->
            CanvasComplicationDrawable(chromelessComplication(handColor), watchState, listener)
        }
        ComplicationSlot.createRoundRectComplicationSlotBuilder(
            id,
            factory,
            laneTypes,
            // A position the design does not fill gets no default source: the
            // system must not put a leftover value in a lane the dial never paints.
            route?.policy ?: DefaultComplicationDataSourcePolicy(),
            ComplicationSlotBounds(bounds),
        )
            // Fixed only where the phone pinned this lane. Unpinned, the slot is
            // the wrist's: the name seeded a default, and the wearer may replace
            // it. Pinning is the only way a lane name can stay true, because no
            // public API rebinds a slot — so a reorder only restates an app in a
            // pinned lane, never in one the wearer keeps control of.
            .setFixedComplicationDataSource(pinned)
            .build()
    }.getOrNull()

    override suspend fun createWatchFace(
        surfaceHolder: SurfaceHolder,
        watchState: WatchState,
        complicationSlotsManager: ComplicationSlotsManager,
        currentUserStyleRepository: CurrentUserStyleRepository,
    ): WatchFace {
        FaceCache.recoverIfNeeded(this)
        val config = FaceCache.readConfig(this)
        val renderer = PhotoFaceRenderer(
            surfaceHolder,
            currentUserStyleRepository,
            watchState,
            config,
            complicationSlotsManager,
            FaceCache.photoFile(this),
            FaceCache.configFile(this),
            applicationContext,
        )
        return WatchFace(WatchFaceType.DIGITAL, renderer)
    }

    /**
     * The stock drawable paints a filled, bordered box behind every complication,
     * which reads as a widget pasted onto the photo. Dropping the background and
     * the border, and hiding the ranged-value arc, leaves just the icon and the
     * value sitting on the dial like the date and the time do.
     */
    private fun chromelessComplication(handColor: Int): ComplicationDrawable =
        ComplicationDrawable(this).apply {
            isRangedValueProgressHidden = true
            activeStyle.stripChrome(handColor)
            ambientStyle.stripChrome(AMBIENT_INK)
        }

    private fun ComplicationStyle.stripChrome(ink: Int) {
        val density = resources.displayMetrics.density
        backgroundColor = Color.TRANSPARENT
        backgroundDrawable = null
        borderStyle = ComplicationStyle.BORDER_STYLE_NONE
        borderWidth = 0
        textColor = ink
        iconColor = ink
        // The source name above the value doubles the height and never fits a
        // lane this shallow; without a plate it only crowds the dial.
        titleColor = Color.TRANSPARENT
        textSize = (density * 15f).toInt()
        titleSize = (density * 10f).toInt()
    }

}

/**
 * Lane rectangles on the dial as fractions of its width and height, in reading
 * order: one over the date, a pair beside it, then four under the time.
 *
 * Measured on the 454 px dial: the digits end at y=307, so the gaps under the
 * time are 30 px into the first row (337-356), 32 px between the rows and 43 px
 * from the second row (388-406) to the rim at 449. The lower row is inset
 * sideways because the circle narrows with depth, and the pair beside the date
 * stops short of the date's own text at y=178.
 */
/** Ink for ambient mode, dim enough to leave the black dial alone. */
private val AMBIENT_INK = 0xFF96918A.toInt()

/** The lane a slot fills, or -1 for a position the design leaves empty. */
private fun laneOf(config: FaceConfig, id: Int): Int {
    val index = config.laneIndex(id)
    if (index !in slotBounds.indices) return -1
    return if (config.complications.getOrNull(index)?.isNotBlank() == true) index else -1
}

/** How often the engine should draw: the rate the face's settings ask for. */
private fun frameIntervalFor(config: FaceConfig): Long = when {
    config.minuteResolution -> 60_000L
    config.secondsStyle == FaceConfig.SECONDS_HAND -> 33L
    else -> 1_000L
}

/** What a provider writes when it has no value: a lane showing only this is empty. */
private val DASHES = setOf("—", "–", "-")

/** The lane states the report carries; the phone turns each into one sentence. */
private const val STATE_LIVE = "live"
private const val STATE_NO_DATA = "no-data"
private const val STATE_NEEDS_SOURCE = "needs-source"
private const val STATE_NEEDS_PERMISSION = "needs-permission"

/**
 * Every type a stock provider answers with and the drawable can paint. A type
 * left out of a slot is a provider that can never fill it, so the same list is
 * handed to the system's picker: a lane the wearer repoints — from the wrist or
 * from the phone — must be allowed to land on any of them.
 */
internal val laneTypes = listOf(
    ComplicationType.SHORT_TEXT,
    ComplicationType.LONG_TEXT,
    ComplicationType.RANGED_VALUE,
    ComplicationType.GOAL_PROGRESS,
    ComplicationType.MONOCHROMATIC_IMAGE,
    ComplicationType.SMALL_IMAGE,
    ComplicationType.PHOTO_IMAGE,
    ComplicationType.EMPTY,
)

/** How long after its first frame the face holds back an all-unbound report. */
private const val REPORT_GRACE_MS = 20_000L

private val slotBounds = listOf(
    RectF(0.24f, 0.09f, 0.76f, 0.22f),
    RectF(0.13f, 0.34f, 0.37f, 0.415f),
    RectF(0.63f, 0.34f, 0.87f, 0.415f),
    // The two rows under the time used to be 0.02 apart — nine pixels on a 454 px
    // dial — so their values touched and the lower row read as part of the upper
    // one. Each row is shorter and the gap is wider; the type still fits.
    RectF(0.21f, 0.72f, 0.47f, 0.79f),
    RectF(0.53f, 0.72f, 0.79f, 0.79f),
    RectF(0.24f, 0.84f, 0.47f, 0.91f),
    RectF(0.53f, 0.84f, 0.76f, 0.91f),
)

@Suppress("DEPRECATION")
private class PhotoFaceRenderer(
    surfaceHolder: SurfaceHolder,
    currentUserStyleRepository: CurrentUserStyleRepository,
    watchState: WatchState,
    initialConfig: FaceConfig,
    private val slots: ComplicationSlotsManager,
    private val photoFile: java.io.File,
    private val configFile: java.io.File,
    private val context: Context,
) : Renderer.CanvasRenderer2<Renderer.SharedAssets>(
    surfaceHolder,
    currentUserStyleRepository,
    watchState,
    CanvasType.HARDWARE,
    // Minute-only faces redraw on the system's minute tick; a ring needs one
    // frame a second; a sweeping hand needs a frame rate it can move at. This is
    // the starting rate only: the engine reads the delay again before it
    // schedules each frame, so a push can change it on a running face.
    frameIntervalFor(initialConfig),
    clearWithBackgroundTintBeforeRenderingHighlightLayer = false,
) {

    private var photo: Bitmap? = null
    private var photoStamp = -1L
    private var config: FaceConfig = initialConfig

    private var configStamp = configFile.lastModified()
    private var appliedInterval = frameIntervalFor(initialConfig)
    private var seenGeneration = FaceRefresh.generation()

    /** Opt-in low-battery Lean state for this drawing pass (never written to disk). */
    private var autoLeanActive = false
    private var lastBatteryCheck = 0L
    private var batteryPercent: Int? = null
    private var batteryCharging = false

    /** Cached brightness behind the clock/date, recomputed when clockY or the photo changes. */
    private var clockToneY = -1f
    private var clockToneValue = 0f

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
    private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    /** Hairlines: the window's rim, the dial's edge and its hour dots. */
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // The seconds ring: a faint full circle to show how much of the minute is
    // left, and the elapsed part drawn over it in the hand colour.
    private val secondsTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val secondsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    /**
     * The dim over the photo in interactive mode, sized to the ground under the
     * lanes rather than fixed. The values are drawn in the hand colour, which
     * holds about 2.6:1 while the pixels behind them stay under [valueGreyLimit];
     * a faint dim on a bright sky only walks the background towards the text and
     * loses contrast, so the lanes are dimmed down to exactly that line and no
     * further, and lanes already that dark are left alone.
     */
    private val valueGreyLimit = 107f

    /** The brightness of the ground under the lanes, 0-255 grey; 0 without a photo. */
    private var photoTone = 0f

    /**
     * The lane bindings last written to logcat. The first draw used to log them
     * once, and that draw happens before the system has bound anything: every
     * lane printed NO_DATA, which is worse than no log at all. Comparing the
     * bindings twice a second logs the moment a lane actually gets its source.
     */
    private var loggedLanes = ""

    /** True while a report upload is in flight, so writes cannot pile up. */
    private val reportPublishing = AtomicBoolean(false)

    /**
     * App names for the sources the report names, resolved once per package. The
     * report is rebuilt twice a second, and a package lookup each time would be
     * paid on the wrist's battery for a name that never changes.
     */
    private val appLabels = HashMap<String, String>()

    /**
     * The answering app's name for the phone, or blank when nothing is bound. The
     * watch is the only end that has the app installed, so it is the only end
     * that can say "Weather" rather than a package name.
     */
    private fun appLabel(source: ComponentName?): String {
        val packageName = source?.packageName ?: return ""
        return appLabels.getOrPut(packageName) {
            runCatching {
                val manager = context.packageManager
                manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
        }
    }

    /**
     * The last report published, without its timestamp. Wear OS binds most slots
     * after the first draw, so a report written only then tells the phone every
     * lane is empty; rewriting it whenever the answer changes is what makes it
     * worth asking at all.
     */
    private var lastReport = ""

    /** Earliest time the signature is compared again; twice a second is plenty. */
    private var nextReportCheck = 0L

    /** The first frame's clock, so an all-unbound start can be told from an empty face. */
    private var startedAt = 0L

    /**
     * A seconds hand from the dial's centre to just inside the rim, in the
     * numerals' ink, with a hub at the pivot. Drawn before the readout, so the
     * digits stay whole where the hand passes behind them. It sweeps rather than
     * ticks, so it reads the clock itself: the frame's whole second is too coarse
     * to place it, and every zone offset is a whole minute, which leaves the
     * remainder of the wall clock as the seconds past the minute.
     */
    private fun secondsHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        ink: Int,
    ) {
        val seconds = (System.currentTimeMillis() % 60_000L) / 1000.0
        val angle = Math.toRadians(seconds * 6.0 - 90.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val tailX = cx - dx * radius * 0.10f
        val tailY = cy - dy * radius * 0.10f
        val tipX = cx + dx * radius * 0.88f
        val tipY = cy + dy * radius * 0.88f
        secondsPaint.strokeWidth = radius * 0.018f
        secondsPaint.color = ink
        canvas.drawLine(tailX, tailY, tipX, tipY, secondsPaint)

        hubPaint.color = ink
        canvas.drawCircle(cx, cy, radius * 0.03f, hubPaint)
    }

    // Built once: this renderer runs up to once a second for the life of the face.
    init {
        // A push from the phone can land mid-wear; redraw as soon as it does.
        // The renderer registers itself, not a lambda, so it stays reachable.
        FaceRefresh.observe(this)
    }

    // Built once: this renderer runs up to once a second for the life of the face.
    private val timeFormat = DateTimeFormatter.ofPattern("H:mm", Locale.getDefault())
    private val dateFormat = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())

    private fun photo(): Bitmap? {
        val stamp = photoFile.lastModified()
        if (stamp != photoStamp) {
            photoStamp = stamp
            val previous = photo
            photo = if (stamp > 0L) {
                runCatching { BitmapFactory.decodeFile(photoFile.absolutePath) }.getOrNull()
            } else {
                null
            }
            if (previous !== photo) previous?.recycle()
            photoTone = photo?.let(::laneTone) ?: 0f
            clockToneY = -1f
            clockToneValue = 0f
        }
        return photo
    }

    /**
     * The brightness of the ground under the lanes, 0-255 grey. The dial is a
     * centred crop, so each rectangle maps onto the photo's own pixels; those
     * pixels go into a 256-bin histogram and the tone is the mean of the
     * brightest quarter of a percent. Read once per photo load.
     */
    private fun laneTone(bitmap: Bitmap): Float =
        regionTone(bitmap, slotBounds.map { floatArrayOf(it.left, it.top, it.right, it.bottom) })

    /** The same measurement for the ground behind the clock and date. */
    private fun clockTone(bitmap: Bitmap, clockY: Float): Float {
        if (clockToneY == clockY) return clockToneValue
        val baseline = 0.5f + 0.5f * clockY
        val dateCenter = 0.5f + 0.5f * (clockY - 0.58f)
        clockToneY = clockY
        clockToneValue = regionTone(
            bitmap,
            listOf(
                floatArrayOf(0.22f, baseline - 0.27f, 0.78f, baseline + 0.03f),
                floatArrayOf(0.30f, dateCenter - 0.04f, 0.70f, dateCenter + 0.04f),
            ),
        )
        return clockToneValue
    }

    private fun regionTone(bitmap: Bitmap, regions: List<FloatArray>): Float {
        val across = max(1f, bitmap.width / bitmap.height.toFloat())
        val down = max(1f, bitmap.height / bitmap.width.toFloat())
        var tone = 0f
        for (region in regions) {
            val left = (((region[0] - 0.5f) / across + 0.5f) * bitmap.width).toInt()
                .coerceIn(0, bitmap.width - 1)
            val right = (((region[2] - 0.5f) / across + 0.5f) * bitmap.width).toInt()
                .coerceIn(left + 1, bitmap.width)
            val top = (((region[1] - 0.5f) / down + 0.5f) * bitmap.height).toInt()
                .coerceIn(0, bitmap.height - 1)
            val bottom = (((region[3] - 0.5f) / down + 0.5f) * bitmap.height).toInt()
                .coerceIn(top + 1, bitmap.height)

            val width = right - left
            val height = bottom - top
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, left, top, width, height)
            val histogram = IntArray(256)
            var counted = 0
            for (y in 0 until height step 2) {
                for (x in 0 until width step 2) {
                    val pixel = pixels[y * width + x]
                    val grey = (0.2126f * Color.red(pixel) +
                        0.7152f * Color.green(pixel) + 0.0722f * Color.blue(pixel)).toInt()
                    histogram[grey.coerceIn(0, 255)]++
                    counted++
                }
            }

            var slice = max(4, counted / 400)
            var grey = 255
            var sum = 0L
            var taken = 0
            while (grey >= 0 && slice > 0) {
                val take = min(slice, histogram[grey])
                sum += take.toLong() * grey
                taken += take
                slice -= take
                grey--
            }
            if (taken > 0) tone = max(tone, sum.toFloat() / taken)
        }
        return tone
    }

    /**
     * Why a lane is empty, said in one word for the phone: a lane waiting for a
     * source, one whose source needs a permission, and one whose source is bound
     * but has nothing to say are three different things a wearer fixes three
     * different ways, and the phone used to print "pick a source" for all of them.
     */
    private fun ComplicationData.laneState(now: Instant): String = when {
        type == ComplicationType.NO_PERMISSION -> STATE_NEEDS_PERMISSION
        type == ComplicationType.NOT_CONFIGURED || type == ComplicationType.NO_DATA -> STATE_NEEDS_SOURCE
        showsNothing(now) -> STATE_NO_DATA
        else -> STATE_LIVE
    }

    /**
     * A lane the system has no data for: unbound, unconfigured, told to show
     * nothing — or a text lane whose provider answers with no text at all, which
     * is what a World clock does until it has a city. Without the last case the
     * lane draws an invisible widget and the dial looks broken.
     *
     * A lone dash counts as no text: the weather provider answers an unconfigured
     * lane with a warning icon and an em dash, which on the dial reads as a fault
     * rather than a lane the wearer can fill.
     */
    private fun ComplicationData.showsNothing(now: Instant): Boolean =
        type == ComplicationType.EMPTY ||
            type == ComplicationType.NO_DATA ||
            type == ComplicationType.NOT_CONFIGURED ||
            // A provider that needs a permission answers this way: the weather one
            // does while its app's location access is off. Drawing its warning glyph
            // and a dash looks like a broken lane; the empty mark at least says the
            // lane is waiting for something the wearer can turn on.
            type == ComplicationType.NO_PERMISSION ||
            (this is ShortTextComplicationData &&
                text.getTextAt(context.resources, now).trim().let { it.isBlank() || it in DASHES })

    /**
     * A lane with no source draws nothing, which reads as a hole in the design.
     * Wear OS gives a lane its default source only when the face is added, so a
     * lane the phone introduces later — or one whose provider has nothing to say
     * — arrives empty. A ringed cross marks it as a lane waiting for a source, so
     * the gap looks deliberate and the wearer knows to tap it and pick one. Drawn
     * from the dial's width rather than the lane's, in most of the numerals' ink:
     * the first version was a hairline two pixels long at 40% alpha, which read as
     * a scratch on the photo instead of a lane that wants filling.
     */
    private fun drawEmptyLane(
        canvas: Canvas,
        bounds: Rect,
        index: Int,
        ink: Int,
    ) {
        val lane = slotBounds.getOrNull(index) ?: return
        val cx = lane.centerX() * bounds.width()
        val cy = lane.centerY() * bounds.height()
        val ring = bounds.width() * 0.018f
        val arm = ring * 0.52f
        placeholderPaint.color = (ink and 0x00FFFFFF) or 0xB3000000.toInt()
        placeholderPaint.strokeWidth = bounds.width() * 0.0055f
        canvas.drawCircle(cx, cy, ring, placeholderPaint)
        canvas.drawLine(cx - arm, cy, cx + arm, cy, placeholderPaint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, placeholderPaint)
    }

    /** The photo, cover-scaled into a centred square: the crop the phone baked. */
    private fun drawPhoto(
        canvas: Canvas,
        bitmap: Bitmap?,
        cx: Float,
        cy: Float,
        radius: Float,
        ambient: Boolean,
    ) {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            canvas.drawColor(Color.rgb(22, 30, 28))
            return
        }
        val side = radius * 2f
        val scale = max(side / bitmap.width, side / bitmap.height)
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val dst = RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
        bitmapPaint.alpha = if (ambient) 34 else 255
        canvas.drawBitmap(bitmap, null, dst, bitmapPaint)
    }

    /** The five-minute dots the dial layout puts inside the rim. */
    private fun drawHourDots(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val dot = radius * 0.011f
        dotPaint.color = 0x55F6F1E9
        for (tick in 0 until 60 step 5) {
            val angle = Math.toRadians(tick * 6.0 - 90.0)
            canvas.drawCircle(
                cx + (radius * 0.93f * cos(angle)).toFloat(),
                cy + (radius * 0.93f * sin(angle)).toFloat(),
                dot,
                dotPaint,
            )
        }
    }

    /**
     * Extra scrim needed for the values and digits to read on the photo. The
     * wearer's own shade already darkens the frame, so only the remaining gap to
     * the contrast line is laid on top — adaptive readability never over-darkens
     * a photo the wearer already shaded.
     */
    private fun readableScrim(bright: Float, shade: Float): Int {
        val afterShade = bright * (1f - shade.coerceIn(0f, 0.85f))
        return if (afterShade <= valueGreyLimit) {
            0
        } else {
            ((1f - valueGreyLimit / afterShade) * 255f).toInt().coerceIn(0, 255)
        }
    }

    /** A new push from the phone can change colours and ambient behaviour mid-wear. */
    private fun currentConfig(): FaceConfig {
        val stamp = configFile.lastModified()
        // The push counter as well as the timestamp: two pushes can land inside
        // the same millisecond, and then the file looks unchanged.
        if ((stamp != 0L && stamp != configStamp) || FaceRefresh.generation() != seenGeneration) {
            configStamp = stamp
            seenGeneration = FaceRefresh.generation()
            config = FaceCache.readConfig(context)
        }
        return config
    }

    /**
     * Builds the drawing config for this pass. Opt-in low-battery Lean only
     * changes this copy: the saved config and the phone's face are untouched, and
     * the wearer's design returns as soon as charging starts.
     */
    private fun effectiveConfig(raw: FaceConfig): FaceConfig {
        val now = System.currentTimeMillis()
        if (lastBatteryCheck == 0L || now - lastBatteryCheck >= 30_000L) {
            lastBatteryCheck = now
            readBattery()
        }
        autoLeanActive = AutoLean.nextActive(
            enabled = raw.autoLeanLowBattery,
            active = autoLeanActive,
            percent = batteryPercent,
            charging = batteryCharging,
        )
        val effective = AutoLean.apply(raw, autoLeanActive)
        // The frame rate used to be fixed for the life of the face, so a move
        // between minute and second resolution, or between a ring and a hand,
        // needed a restart to take effect — and the restart is what froze the
        // dial until the screen was cycled. The engine reads this delay again
        // each time it schedules a frame, so setting it here is enough.
        val interval = frameIntervalFor(effective)
        if (interval != appliedInterval) {
            appliedInterval = interval
            interactiveDrawModeUpdateDelayMillis = interval
            android.util.Log.i("KeepsakeSync", "Frame interval: ${interval}ms autoLean=$autoLeanActive")
        }
        return effective
    }

    private fun readBattery() {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        batteryPercent = if (level >= 0 && scale > 0) {
            (level * 100 / scale).coerceIn(0, 100)
        } else {
            null
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0
    }

    override fun render(
        canvas: Canvas,
        bounds: Rect,
        zonedDateTime: ZonedDateTime,
        sharedAssets: Renderer.SharedAssets,
    ) {
        val ambient = renderParameters.drawMode == DrawMode.AMBIENT
        val config = effectiveConfig(currentConfig())
        drawDial(canvas, bounds, zonedDateTime, ambient, config)
        val now = zonedDateTime.toInstant()
        val lanes = orderedLanes(config)
        // The first draw happens before the system has bound most slots, so a
        // report written there is a report of a dial nobody ever saw. Compare what
        // the lanes say twice a second and rewrite only when it changes.
        val clock = System.currentTimeMillis()
        if (startedAt == 0L) startedAt = clock
        // Shared by the draw and the report, so the lane the dial blanks is the
        // same lane the phone is told about.
        val borrowed = borrowedLanes(lanes, config)
        if (clock >= nextReportCheck) {
            nextReportCheck = clock + 500L
            // What each lane is actually bound to, whenever that changes. The
            // phone can only see whether a lane has a value, not which provider
            // gave it, so this is the one place a wrist read can cite.
            val bindings = lanes.joinToString(";") { (_, slot) ->
                val data = slot.complicationData.value
                "${slot.id}:${data.type}:${data.dataSource}"
            }
            if (bindings != loggedLanes) {
                loggedLanes = bindings
                lanes.forEach { (lane, slot) ->
                    val data = slot.complicationData.value
                    android.util.Log.i(
                        "KeepsakeSlots",
                        "lane=$lane id=${slot.id} " +
                            "intended=${config.complications.getOrNull(lane)} " +
                            "type=${data.type} source=${data.dataSource}",
                    )
                }
            }
            // Every slot reads unbound for the first seconds after the face starts,
            // which is also every restart after the watch app updates. A report of
            // that moment says "0 of 5 live" about a dial that is about to be fine,
            // and the phone keeps whatever it last read, so it is not written: the
            // last real report stands until the system binds a source.
            val unbound = lanes.all { (lane, slot) ->
                lane < 0 || slot.complicationData.value.dataSource == null
            }
            if (!(unbound && clock - startedAt < REPORT_GRACE_MS)) {
                // The probe carries no timestamp, or every comparison would differ
                // and the file would be rewritten twice a second for nothing.
                val probe = buildReport(lanes, config, borrowed, now, at = 0L, autoLean = autoLeanActive, battery = batteryPercent)
                if (probe != lastReport) {
                    lastReport = probe
                    val body = buildReport(lanes, config, borrowed, now, clock, autoLean = autoLeanActive, battery = batteryPercent)
                    runCatching { FaceCache.reportFile(context).writeText(body) }
                    publishReport(body)
                }
            }
        }
        // The one repeat the dial will not draw: a lane holding an app that
        // another lane on this face already names. The weather app answering the
        // Steps slot used to put the temperature on the dial twice, one copy
        // labelled as steps; the lane is left as an empty mark instead, which is
        // what it is. Two lanes the wearer repeated on purpose are not this —
        // they name the same app themselves, so neither is borrowed.
        lanes.forEach { (laneIndex, slot) ->
            // A position the design leaves empty has no area and nothing to say;
            // its slot exists only so the lane list can change without a rebuild.
            if (laneIndex < 0) return@forEach
            val data = slot.complicationData.value
            // Nothing of the slot's own to show: unbound, waiting on a source, or
            // answering with an app that another lane already names.
            val blank = data.showsNothing(now) || laneIndex in borrowed
            if (!blank) {
                slot.render(canvas, zonedDateTime, renderParameters)
            } else if (!ambient) {
                // Ambient shows only what has data: a hint to go and pick a source
                // is worth nothing with the wrist down, and a faint glyph on a
                // burn-in-sensitive panel is worth less.
                drawEmptyLane(canvas, bounds, laneIndex, config.handColor)
            }
        }
    }

    /**
     * The face's slots in dial order, each with the lane it fills — -1 for a
     * position the design leaves empty. The log, the report and the draw all read
     * this one list, so they cannot disagree about which lane a slot is.
     */
    private fun orderedLanes(config: FaceConfig): List<Pair<Int, ComplicationSlot>> =
        slots.complicationSlots.values.map { laneOf(config, it.id) to it }.sortedBy { it.first }

    /**
     * Lanes whose slot is answering with an app that another lane on this face
     * names.
     *
     * A system lane (Steps, Battery, Sunrise) has no provider of its own to hold
     * its source against, so a slot bound to the weather app reads as live and
     * draws the weather a second time. The app belongs to the lane whose name
     * asks for it, so the other lane counts as answering with something it did
     * not ask for: the dial leaves it blank and the report says so.
     *
     * Only a lane's named provider can be borrowed. Two lanes landing on the same
     * system feed, or a lane the wearer repeated on purpose, name that source
     * themselves and are not flagged.
     */
    private fun borrowedLanes(
        lanes: List<Pair<Int, ComplicationSlot>>,
        config: FaceConfig,
    ): Set<Int> {
        // The sources a lane's named app is answering with. A lane tested below
        // names no provider, so it is never in this set itself and a plain
        // membership test is the whole comparison.
        val claimed = HashSet<String>()
        lanes.forEach { (index, slot) ->
            if (index < 0) return@forEach
            val provider = LaneRouting.route(config.complications.getOrNull(index).orEmpty()).provider
                ?: return@forEach
            val source = slot.complicationData.value.dataSource ?: return@forEach
            if (source == provider) claimed.add(source.flattenToString())
        }
        if (claimed.isEmpty()) return emptySet()
        return lanes.mapNotNull { (index, slot) ->
            if (index < 0) return@mapNotNull null
            val named = config.complications.getOrNull(index).orEmpty()
            if (LaneRouting.route(named).provider != null) return@mapNotNull null
            val key = slot.complicationData.value.dataSource?.flattenToString()
                ?: return@mapNotNull null
            if (key in claimed) index else null
        }.toSet()
    }

    /**
     * What the dial is showing, as text. The phone has no other way to tell a lane
     * that arrived and found no data from one that never arrived, and that
     * difference is the whole of "I picked seven and see three". The phone reads
     * only the timestamp and the lanes, so nothing else is written; the per-lane
     * type and source are in logcat for a wrist that needs diagnosing.
     *
     * [at] is stamped in as given, so a caller comparing two reports can pass 0.
     */
    private fun buildReport(
        lanes: List<Pair<Int, ComplicationSlot>>,
        config: FaceConfig,
        borrowed: Set<Int>,
        now: Instant,
        at: Long,
        autoLean: Boolean,
        battery: Int?,
    ): String {
        val reports = lanes.mapNotNull { (index, slot) ->
            if (index < 0) return@mapNotNull null
            val data = slot.complicationData.value
            val intended = config.complications.getOrNull(index).orEmpty()
            val route = LaneRouting.route(intended)
            val source = data.dataSource
            val isBorrowed = index in borrowed
            val empty = data.showsNothing(now)
            // The override is the one place a nameless value is judged: an app
            // lane's is suspicious, a system lane's is the system's own data.
            val state = reportOverride(
                hasProvider = route.provider != null,
                hasValue = !empty,
                hasSource = source != null,
                borrowed = isBorrowed,
            ) ?: data.laneState(now)
            // A system lane's default data has no provider to name; say the watch
            // answered it rather than leaving the phone to print "No app answering".
            val appName = reportAppLabel(
                app = appLabel(source),
                hasProvider = route.provider != null,
                hasValue = !empty,
            )
            JSONObject()
                .put("lane", index)
                .put("intended", intended)
                // Blank on the dial, borrowed or not: the lane has nothing of its
                // own to show.
                .put("empty", empty || isBorrowed)
                // The word the phone needs to tell a wearer what to fix. A lane
                // the dial leaves blank because another lane names its app is its
                // own case: the source is live, it is just somebody else's.
                .put("state", state)
                // Which app answered, and whether the lane is pinned to it.
                // Without this the phone can only see that a lane has a value,
                // never that the value came from a different app.
                .put("source", source?.flattenToString().orEmpty())
                // The app's name, which only the watch can look up; the phone has
                // none of these apps installed.
                .put("app", appName)
                .put("pinned", config.pinnedLane(index))
                // False when another app is answering than the one the lane names,
                // whether or not the lane is pinned. On a pinned lane that is a
                // fault; unpinned it may be the wearer's own pick on the wrist, so
                // the report states it and the phone leaves the judgement there.
                // A lane with nothing bound still matches: its state says so, and
                // an unknown-app lane is caught by its state, not by this flag.
                .put("match", route.matches(source) && !isBorrowed)
        }
        return JSONObject()
            .put("at", at)
            // The phone's clock, echoed: the push stamped it, so the phone can tell a
            // report written for this face from one written for the last. Both ends
            // of that comparison are then the phone's own clock, which no amount of
            // drift between the two devices can flip.
            .put("config", config.updatedAt)
            // Additive diagnostic fields for the phone: whether the watch chose
            // low-battery Lean for this draw, and the battery reading behind it.
            .put("autoLean", autoLean)
            .put("battery", battery ?: JSONObject.NULL)
            .put("lanes", JSONArray(reports))
            .toString()
    }

    /**
     * Hands the report to the data layer, the same route the face arrives on. A
     * message needs the watch awake and listening at that instant, which a sleeping
     * wrist is not, so the phone's question used to go unanswered; a data item is
     * stored and synced when the link allows, and the phone reads it from its own
     * copy. The face still writes the file, so a wrist read can be checked on device.
     */
    private fun publishReport(body: String) {
        // One upload in flight at a time: the probe cannot change faster than the
        // two-second check, and a stalled link must not queue up stale copies.
        if (!reportPublishing.compareAndSet(false, true)) return
        val request = PutDataMapRequest.create(FaceCache.REPORT_PATH).apply {
            dataMap.putString("report", body)
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    android.util.Log.i("KeepsakeSync", "Report published: ${body.length} bytes")
                } else {
                    android.util.Log.w("KeepsakeSync", "Report publish failed", task.exception)
                }
                reportPublishing.set(false)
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

    private fun drawDial(
        canvas: Canvas,
        bounds: Rect,
        time: ZonedDateTime,
        ambient: Boolean,
        config: FaceConfig,
    ) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f * 0.98f

        canvas.drawColor(Color.BLACK)
        val bitmap = photo()
        val groundTone = if (bitmap != null) {
            maxOf(photoTone, clockTone(bitmap, config.clockY))
        } else {
            0f
        }
        val adaptiveDim = if (!ambient && bitmap != null) {
            readableScrim(groundTone, config.shade)
        } else {
            0
        }
        // The Dial layout already lays a 60% wash under its type; only the gap
        // left above that wash is added, so it never over-darkens the photo.
        val dialDim = if (!ambient && bitmap != null && config.layout == FaceConfig.LAYOUT_DIAL) {
            readableScrim(groundTone, maxOf(config.shade, 0.60f))
        } else {
            0
        }

        // The layout the phone picked, drawn with the same geometry as the preview
        // so the dial on the wrist is the dial on the screen. A flat ambient dial
        // is already black, so it takes no further dim.
        if (config.layout == FaceConfig.LAYOUT_WINDOW) {
            canvas.drawColor(Color.rgb(15, 13, 12))
            val inner = radius * 0.66f
            canvas.save()
            canvas.clipPath(Path().apply { addCircle(cx, cy, inner, Path.Direction.CW) })
            // A flat ambient dial is black, window or not.
            if (!(ambient && config.flatAmbient)) {
                drawPhoto(canvas, bitmap, cx, cy, inner, ambient)
                if (!ambient && adaptiveDim > 0) {
                    scrimPaint.color = Color.argb(adaptiveDim, 0, 0, 0)
                    canvas.drawRect(0f, 0f, w, h, scrimPaint)
                }
            }
            canvas.restore()
            linePaint.color = 0x33F6F1E9
            linePaint.strokeWidth = context.resources.displayMetrics.density
            canvas.drawCircle(cx, cy, inner, linePaint)
            // The window takes the same ambient wash as the other layouts. Without
            // it the dim-ambient switch did nothing on a window face, and the
            // preview showed a wash the wrist never drew.
            if (ambient && !config.flatAmbient) {
                scrimPaint.color = if (config.dimAmbient) Color.argb(196, 0, 0, 0) else Color.argb(70, 0, 0, 0)
                canvas.drawRect(0f, 0f, w, h, scrimPaint)
            }
        } else {
            canvas.save()
            canvas.clipPath(Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) })
            if (ambient && config.flatAmbient) {
                canvas.drawColor(Color.BLACK)
            } else {
                drawPhoto(canvas, bitmap, cx, cy, radius, ambient)
                if (config.layout == FaceConfig.LAYOUT_DIAL) {
                    // The dial layout sits its type on a wash rather than on the
                    // photo, so it needs the same one the preview draws.
                    scrimPaint.color = if (ambient) 0xCC0B0A09.toInt() else 0x990B0A09.toInt()
                    canvas.drawRect(0f, 0f, w, h, scrimPaint)
                    if (!ambient && dialDim > 0) {
                        scrimPaint.color = Color.argb(dialDim, 0, 0, 0)
                        canvas.drawRect(0f, 0f, w, h, scrimPaint)
                    }
                } else if (!ambient) {
                    if (adaptiveDim > 0) {
                        scrimPaint.color = Color.argb(adaptiveDim, 0, 0, 0)
                        canvas.drawRect(0f, 0f, w, h, scrimPaint)
                    }
                }
            }
            if (ambient && !config.flatAmbient) {
                scrimPaint.color = if (config.dimAmbient) Color.argb(196, 0, 0, 0) else Color.argb(70, 0, 0, 0)
                canvas.drawRect(0f, 0f, w, h, scrimPaint)
            }
            canvas.restore()

            linePaint.color = 0x22F6F1E9
            linePaint.strokeWidth = context.resources.displayMetrics.density
            canvas.drawCircle(cx, cy, radius, linePaint)
            if (config.layout == FaceConfig.LAYOUT_DIAL) drawHourDots(canvas, cx, cy, radius)
        }

        // Seconds, only in second-resolution mode: on a minute tick either shape
        // would sit frozen at 12 o'clock and read as the wrong time. Drawn before
        // the readout, so the hand passes behind the numerals instead of cutting
        // through them.
        if (!config.minuteResolution) {
            val ink = if (ambient) AMBIENT_INK else config.handColor
            if (config.secondsStyle == FaceConfig.SECONDS_HAND) {
                secondsHand(canvas, cx, cy, radius, ink)
            } else {
                val ring = radius * 0.93f
                val ringWidth = radius * 0.02f
                secondsTrackPaint.strokeWidth = ringWidth
                secondsTrackPaint.color = if (ambient) 0x33FFFFFF else 0x4DFFFFFF
                canvas.drawCircle(cx, cy, ring, secondsTrackPaint)
                secondsPaint.strokeWidth = ringWidth
                secondsPaint.color = ink
                val arc = RectF(cx - ring, cy - ring, cx + ring, cy + ring)
                canvas.drawArc(arc, -90f, 360f * time.second / 60f, false, secondsPaint)
            }
        }

        // The photo shade the phone chose, over the photo and under the type.
        if (config.shade > 0f && !(ambient && config.flatAmbient)) {
            scrimPaint.color = Color.argb((config.shade.coerceIn(0f, 0.85f) * 255f).toInt(), 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }

        val clockY = config.clockY.coerceIn(0.15f, 0.5f)
        datePaint.textSize = radius * 0.10f
        datePaint.color = if (ambient) Color.rgb(126, 122, 116) else Color.rgb(246, 241, 233)
        // A soft dark halo, so the cream line survives a bright sky in the photo.
        if (ambient) {
            datePaint.clearShadowLayer()
        } else {
            datePaint.setShadowLayer(radius * 0.02f, 0f, radius * 0.01f, 0xCC000000.toInt())
        }
        canvas.drawText(time.format(dateFormat), cx, cy + radius * (clockY - 0.58f), datePaint)

        timePaint.textSize = radius * 0.50f
        timePaint.color = if (ambient) Color.rgb(150, 145, 138) else config.handColor
        val label = time.format(timeFormat)
        canvas.drawText(label, cx, cy + radius * clockY, timePaint)
    }
}
