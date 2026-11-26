package com.keepsake.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/** What happened when a face was sent to the watch. */
sealed interface SyncResult {
    /** The face reached the paired watch. [watchName] is the node's display name. */
    data class Sent(val watchName: String) : SyncResult

    data object NoWatch : SyncResult
    data object NoPhoto : SyncResult
    data class Failed(val message: String) : SyncResult
}

/**
 * Sends a face to the watch over the Wearable Data Layer, the same route Facer
 * uses: the photo is cropped, treated and scaled here so the watch only has to
 * draw one bitmap, and the settings travel beside it as a small data map.
 */
object WearSync {
    const val PATH = "/keepsake/face"

    private const val TAG = "KeepsakeSync"
    private const val SIZE = 400

    suspend fun push(context: Context, face: Face): SyncResult = withContext(Dispatchers.IO) {
        val availability = GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context)
        if (availability != ConnectionResult.SUCCESS) {
            return@withContext SyncResult.Failed("Google Play services isn't available on this phone")
        }

        val nodes = try {
            Wearable.getNodeClient(context).connectedNodes.await()
        } catch (error: Exception) {
            // The Wearable API needs the Wear OS app's background services.
            Log.w(TAG, "Could not list watch nodes", error)
            return@withContext SyncResult.Failed("Open the Wear OS app on this phone, then try again")
        }
        if (nodes.isEmpty()) return@withContext SyncResult.NoWatch

        val source = Photos.decode(context, face.photoUri, SIZE)
            ?: return@withContext SyncResult.NoPhoto
        val flattened = flatten(source, face)
        // JPEG, not PNG: the data layer is a Bluetooth channel and a 400 px photo
        // encoded as PNG runs to hundreds of kilobytes, which can fail or crawl.
        val bytes = ByteArrayOutputStream().use { out ->
            flattened.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
        flattened.recycle()

        val request = PutDataMapRequest.create(PATH).apply {
            setUrgent()
            dataMap.putString("name", face.name)
            dataMap.putInt("handColor", face.handColor.toInt())
            dataMap.putString("complication", face.complications.firstOrNull()?.name ?: "Date")
            dataMap.putBoolean("dimAmbient", face.lean.dimAmbient)
            dataMap.putBoolean("minuteResolution", face.lean.minuteHands)
            dataMap.putBoolean("flatAmbient", face.lean.flatAmbient)
            dataMap.putLong("updatedAt", System.currentTimeMillis())
            dataMap.putAsset("photo", Asset.createFromBytes(bytes))
        }

        runCatching {
            Wearable.getDataClient(context)
                .putDataItem(request.asPutDataRequest().setUrgent())
                .await()
        }.fold(
            onSuccess = {
                val name = nodes.firstOrNull()?.displayName?.takeIf { it.isNotBlank() } ?: "your watch"
                SyncResult.Sent(name)
            },
            onFailure = { SyncResult.Failed(it.message ?: "Could not reach the watch") },
        )
    }

    /** Crop to the dial circle, apply the treatment, scale for the watch. */
    private fun flatten(source: Bitmap, face: Face): Bitmap {
        val width = source.width
        val height = source.height
        val shortest = min(width, height)
        val zoom = face.zoom.coerceIn(1f, 3f)
        val side = (shortest / zoom).roundToInt().coerceIn(1, shortest)
        val left = ((width - side) * face.focusX.coerceIn(0f, 1f)).roundToInt()
            .coerceIn(0, width - side)
        val top = ((height - side) * face.focusY.coerceIn(0f, 1f)).roundToInt()
            .coerceIn(0, height - side)

        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = androidTreatment(face.treatment)
        canvas.drawBitmap(
            source,
            Rect(left, top, left + side, top + side),
            Rect(0, 0, SIZE, SIZE),
            paint,
        )
        return if (face.lean.sixteenColour) posterise(out) else out
    }

    private fun androidTreatment(treatment: Treatment): ColorFilter? = when (treatment) {
        Treatment.Full -> null
        Treatment.Dim -> ColorMatrixColorFilter(
            ColorMatrix().apply { setScale(0.62f, 0.63f, 0.68f, 1f) },
        )
        Treatment.Bloom -> ColorMatrixColorFilter(
            ColorMatrix().apply {
                set(
                    floatArrayOf(
                        1.16f, 0f, 0f, 0f, 16f,
                        0f, 1.10f, 0f, 0f, 8f,
                        0f, 0f, 1.0f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
            },
        )
        Treatment.Mono -> ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(0f) },
        )
    }

    /**
     * Drops the photo to two bits per channel. Fewer distinct pixels means less
     * work for the watch GPU on every redraw.
     */
    private fun posterise(source: Bitmap): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val pixels = IntArray(out.width * out.height)
        out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val a = pixel ushr 24 and 0xFF
            val r = quantise(pixel shr 16 and 0xFF)
            val g = quantise(pixel shr 8 and 0xFF)
            val b = quantise(pixel and 0xFF)
            pixels[index] = a shl 24 or (r shl 16) or (g shl 8) or b
        }
        out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    private fun quantise(value: Int): Int {
        val step = 255 / 3
        return ((value + step / 2) / step * step).coerceIn(0, 255)
    }
}
