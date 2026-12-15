package com.keepsake.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** What happened when a face was sent to the watch. */
sealed interface SyncResult {
    /**
     * The face reached the paired watch. [watchName] is the node's display name,
     * [bytes] the photo frame's size when one was encoded, and [photoSent] false
     * when the watch already held this exact photo and only settings travelled.
     */
    data class Sent(val watchName: String, val bytes: Int, val photoSent: Boolean) : SyncResult

    data object NoWatch : SyncResult
    data object NoPhoto : SyncResult
    data class Failed(val message: String) : SyncResult
}

/**
 * The frame [WearSync.push] sends: the flattened bitmap that was encoded, and
 * the encoded asset itself. [bytes] is plain data and stays valid after
 * [recycle]; the bitmap does not.
 */
class OutgoingFrame(val bitmap: Bitmap, val bytes: ByteArray) {
    fun recycle() {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

/**
 * Sends a face to the watch over the Wearable Data Layer, the same route Facer
 * uses: the photo is cropped, treated and scaled here so the watch only has to
 * draw one bitmap, and the settings travel beside it as a small data map.
 *
 * Three things keep the channel from stalling. The photo is encoded to a byte
 * ceiling rather than a fixed quality, so a busy frame cannot arrive as a
 * 300 KB asset on a Bluetooth link — and the ceiling is the Data Layer's own
 * 100 KB limit, because an item over it is rejected rather than sent slowly.
 * The frame is hashed: when the watch already holds this exact photo, a re-push
 * carries the settings alone. And the watch is asked what it is showing
 * afterwards, so "sent" is not mistaken for "arrived with values".
 */
object WearSync {
    const val PATH = "/keepsake/face"

    private const val TAG = "KeepsakeSync"

    /**
     * The Pixel Watch dial is 384 px across; anything larger is bytes not shown.
     * Public because the debug exporter renders the preview at the same size: a
     * preview frame at a different resolution could not be diffed against this.
     */
    const val DIAL_SIZE = 384

    /**
     * A data item, asset included, is capped at 100 KB by the Data Layer and an
     * item over the cap fails outright. This leaves room for the DataMap beside
     * the asset, so a busy photo degrades to a smaller one instead of a push
     * that never lands.
     */
    private const val MAX_BYTES = 92 * 1024

    /** The watch answers this with the hash of the photo it holds, or nothing. */
    private const val PATH_PHOTO_QUERY = "/keepsake/photo-hash"

    /** The watch answers this with what its dial is showing. */
    private const val PATH_REPORT = "/keepsake/report"

    /** A watch that does not answer within this is treated as holding no photo. */
    private const val QUERY_WAIT_MS = 1_500L

    /** Long enough for a face that restarted itself to draw once and report. */
    private const val REPORT_WAIT_MS = 6_000L

    suspend fun push(context: Context, face: Face): SyncResult = withContext(Dispatchers.IO) {
        if (!playServicesReady(context)) return@withContext SyncResult.Failed(noServices())

        val node = try {
            watchNode(context)
        } catch (error: Exception) {
            // The Wearable API needs the Wear OS app's background services.
            Log.w(TAG, "Could not list watch nodes", error)
            return@withContext SyncResult.Failed("Open the Wear OS app on this phone, then try again")
        } ?: return@withContext SyncResult.NoWatch

        val frame = outgoingFrame(context, face)
            ?: return@withContext SyncResult.NoPhoto
        val bytes = frame.bytes
        frame.recycle()

        val hash = sha256(bytes)
        // A reinstalled watch app comes back with no photo and no face.json, so
        // the phone's own memory of what it sent cannot decide this: ask the
        // watch what it actually holds, and send the frame when it holds nothing
        // or something else.
        val heldHash = ask(context, node.id, PATH_PHOTO_QUERY, QUERY_WAIT_MS).orEmpty()
        val sendPhoto = heldHash != hash

        val request = PutDataMapRequest.create(PATH).apply {
            setUrgent()
            dataMap.putString("name", face.name)
            dataMap.putInt("handColor", face.handColor.toInt())
            dataMap.putStringArrayList(
                "complications",
                // Positional, blank where the face leaves a lane empty: the watch
                // creates one slot per position, so removing a lane must not slide
                // the lanes below it into a slot bound to something else.
                ArrayList(face.lanes.take(LANES).map { it?.name ?: "" }),
            )
            // One character per position alongside the names, because a DataMap
            // carries no boolean array: '1' is a lane the wearer pinned here.
            dataMap.putString(
                "lanePins",
                String(CharArray(LANES) { index -> if (face.isPinned(index)) '1' else '0' }),
            )
            // Kept so a watch still on the older build fills its first lane. A face
            // with no lanes sends none, rather than a "Date" it never showed.
            face.complications.firstOrNull()?.let { dataMap.putString("complication", it.name) }
            dataMap.putBoolean("dimAmbient", face.lean.dimAmbient)
            dataMap.putBoolean("minuteResolution", face.lean.minuteHands)
            dataMap.putBoolean("flatAmbient", face.lean.flatAmbient)
            dataMap.putString("layout", face.layout.name)
            dataMap.putLong("updatedAt", System.currentTimeMillis())
            dataMap.putString("photoHash", hash)
            dataMap.putString("secondsStyle", face.secondsStyle.name)
            if (sendPhoto) dataMap.putAsset("photo", Asset.createFromBytes(bytes))
        }

        runCatching {
            Wearable.getDataClient(context)
                .putDataItem(request.asPutDataRequest().setUrgent())
                .await()
        }.fold(
            onSuccess = {
                SyncResult.Sent(
                    watchName = node.displayName.takeIf { it.isNotBlank() } ?: "your watch",
                    bytes = bytes.size,
                    photoSent = sendPhoto,
                )
            },
            onFailure = { SyncResult.Failed(it.message ?: "Could not reach the watch") },
        )
    }

    /**
     * What the dial says it is showing, or null when the watch has never said.
     *
     * The report travels as a data item, the route the face itself takes: the face
     * writes it whenever its lanes change, the data layer syncs it, and the phone
     * reads its own replica. Asking the watch by message needed the face awake and
     * listening at that instant, which a wrist on a desk is not, so the phone used
     * to report "the watch did not answer" about a dial that had drawn perfectly.
     * The message query stays as a fallback for a watch still on the older build.
     */
    suspend fun report(context: Context, timeoutMs: Long = REPORT_WAIT_MS): WatchReport? =
        withContext(Dispatchers.IO) {
            publishedReport(context)?.let { return@withContext it }
            val node = runCatching { watchNode(context) }.getOrNull() ?: return@withContext null
            WatchReport.parse(ask(context, node.id, PATH_REPORT, timeoutMs))
        }

    /** The last report the face published, or null if it has never published one. */
    private suspend fun publishedReport(context: Context): WatchReport? {
        val items = runCatching {
            Wearable.getDataClient(context).dataItems.await()
        }.getOrNull() ?: return null
        try {
            val item = items.firstOrNull { it.uri.path == PATH_REPORT }
            Log.i(
                TAG,
                "Data layer: ${items.count} items, report ${if (item == null) "absent" else "present"}",
            )
            // A data item's bytes are the serialised DataMap, not the string that
            // went into it; reading them raw gets a protobuf, not the report.
            val body = item?.let {
                DataMapItem.fromDataItem(it).dataMap.getString("report")
            } ?: return null
            return WatchReport.parse(body)
        } finally {
            // The buffer holds a binder reference; leaking one per check is a
            // leak per push on a phone that checks after every one.
            items.release()
        }
    }

    private fun playServicesReady(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) ==
            ConnectionResult.SUCCESS

    private fun noServices() = "Google Play services isn't available on this phone"

    /**
     * The watch, in preference to any other paired node. A phone can have a
     * tablet or a second watch on the same data layer; pushing the face to a
     * node that cannot draw it wasted the transfer and reported success.
     */
    private suspend fun watchNode(context: Context): Node? {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        return nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
    }

    /**
     * Send a message and wait for its answer. Both directions carry a path the
     * other side answers, so a listener that outlives the call cannot be mistaken
     * for a stale reply: every answer is matched on the path it came back on.
     */
    private suspend fun ask(
        context: Context,
        nodeId: String,
        path: String,
        timeoutMs: Long,
    ): String? {
        val messages = Wearable.getMessageClient(context)
        val answer = CompletableDeferred<String>()
        val listener = MessageClient.OnMessageReceivedListener { event ->
            if (event.path == path) answer.complete(String(event.data, Charsets.UTF_8))
        }
        messages.addListener(listener)
        return try {
            messages.sendMessage(nodeId, path, ByteArray(0)).await()
            withTimeoutOrNull(timeoutMs) { answer.await() }
        } catch (error: Exception) {
            Log.w(TAG, "No answer to $path", error)
            null
        } finally {
            messages.removeListener(listener)
        }
    }

    /**
     * The exact frame a push would send, without contacting the watch: the same
     * decode, crop, matrix, pixel size and encoder [push] uses. The debug build
     * exports it, so the photo on the wrist can be diffed against the preview
     * with no watch in the loop.
     */
    suspend fun outgoingFrame(context: Context, face: Face): OutgoingFrame? =
        withContext(Dispatchers.IO) {
            val dial = dialPhoto(context, face) ?: return@withContext null
            val pushed = if (face.lean.sixteenColour) posterise(dial) else dial
            val bytes = encode(pushed)
            if (pushed !== dial) dial.recycle()
            OutgoingFrame(pushed, bytes)
        }

    /**
     * The dial photo a push encodes, before the posteriser: the push's own decode
     * at the dial's own size, cropped and matrixed once. Internal so the debug
     * exporter can show that exact photo with the posteriser skipped, instead of
     * rebuilding the pipeline beside it and hoping the two agree.
     */
    internal suspend fun dialPhoto(context: Context, face: Face): Bitmap? =
        withContext(Dispatchers.IO) {
            val source = Photos.decode(context, face.photoUri, DIAL_SIZE)
                ?: return@withContext null
            renderDialPhoto(source, face, DIAL_SIZE).also { source.recycle() }
        }

    /**
     * Encodes the dial photo under a byte ceiling, not at a fixed quality: a busy
     * frame steps down in quality first, then in size, until the asset fits with
     * the data map beside it. WebP carries the same picture in roughly half a
     * JPEG's bytes at this resolution, which is what makes the ceiling reachable
     * without sending a visibly softer photo.
     */
    private fun encode(bitmap: Bitmap): ByteArray {
        var smallest = ByteArray(0)
        for (size in intArrayOf(DIAL_SIZE, DIAL_SIZE * 3 / 4, DIAL_SIZE / 2, DIAL_SIZE * 3 / 8)) {
            val frame = if (size == bitmap.width) bitmap
            else Bitmap.createScaledBitmap(bitmap, size, size, true)
            try {
                for (quality in intArrayOf(85, 70, 55, 40)) {
                    val bytes = compress(frame, quality)
                    if (smallest.isEmpty() || bytes.size < smallest.size) smallest = bytes
                    if (bytes.size <= MAX_BYTES) return bytes
                }
            } finally {
                if (frame !== bitmap) frame.recycle()
            }
        }
        // Only a pathological frame gets here; the smallest attempt still goes,
        // because the watch can refuse it but cannot draw what was never sent.
        Log.w(TAG, "Photo stayed above ${MAX_BYTES / 1024} KB; sending ${smallest.size} bytes")
        return smallest
    }

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
            out.toByteArray()
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * Drops the photo to two bits per channel. Fewer distinct pixels means less
     * work for the watch GPU on every redraw.
     *
     * Internal rather than private so the debug exporter can posterise its own
     * copy of the pre-posterised frame and check it lands on the pushed bytes
     * exactly; a second implementation there could disagree with this one and
     * make the frames it compares unrelated.
     */
    internal fun posterise(source: Bitmap): Bitmap {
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
