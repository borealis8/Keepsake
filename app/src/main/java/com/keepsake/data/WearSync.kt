package com.keepsake.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64

/** What happened when a face was sent to the watch. */
sealed interface SyncResult {
    /**
     * The watch confirmed it validated and saved [revision]. [active] is true
     * when the dial's report is already built from that revision, false when it
     * is saved but not yet drawing, and null when no report came back.
     */
    data class Saved(
        val watchName: String,
        val revision: Long,
        val bytes: Int,
        val photoSent: Boolean,
        val active: Boolean?,
        /** Additive fields from the watch's ack; older watches send none. */
        val watchProtocol: Int = 0,
        val watchVersion: String = "",
    ) : SyncResult

    /** The item reached the data layer but the watch did not confirm in time. */
    data class NoConfirmation(
        val watchName: String,
        val revision: Long,
        val bytes: Int,
        val photoSent: Boolean,
    ) : SyncResult

    data object NoWatch : SyncResult
    data object NoPhoto : SyncResult

    /** [stale] is true when the watch rejected the revision as older than its stored one. */
    data class Failed(
        val message: String,
        val companionMissing: Boolean = false,
        val stale: Boolean = false,
    ) : SyncResult
}

/** What happened when the wearer asked to delete the watch's copy of the photo. */
sealed interface DeleteResult {
    data class Deleted(val watchName: String, val revision: Long) : DeleteResult
    data class NoConfirmation(val watchName: String, val revision: Long) : DeleteResult
    data object NoWatch : DeleteResult
    data class Failed(val message: String) : DeleteResult
}

/** Features the watch app answers on the versioned capability path. */
data class WatchCapabilities(
    val protocol: Int = 0,
    val autoLean: Boolean = false,
    val canvasFace: Boolean = false,
    val version: String = "",
    val sdk: Int = 0,
)

/**
 * The frame a push would send: the flattened bitmap that was encoded and the
 * encoded asset itself. [bytes] is plain data and stays valid after [recycle];
 * the bitmap does not.
 */
class OutgoingFrame(val bitmap: Bitmap, val bytes: ByteArray) {
    fun recycle() {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

/**
 * One transfer, fully built and safe to store. The settings travel as JSON and
 * the encoded WebP is kept beside them, so a queued edit can be sent after the
 * app restarts without reading the folder again.
 */
class FacePayload(
    val revision: Long,
    val photoHash: String,
    val photoBytes: ByteArray,
    val settings: JSONObject,
    val profile: TransferProfile = TransferProfile.Standard,
) {
    fun toJson(): JSONObject = JSONObject(settings.toString())
        .put("revision", revision)
        .put("photoHash", photoHash)
        .put("profile", profile.name)
        .put("photoB64", Base64.getEncoder().encodeToString(photoBytes))

    companion object {
        /** Returns null when the stored payload is incomplete or its photo is corrupt. */
        fun fromJson(json: JSONObject): FacePayload? {
            val settings = JSONObject(json.toString())
            val photo = json.optString("photoB64")
            settings.remove("photoB64")
            settings.remove("profile")
            val revision = json.optLong("revision", json.optLong("updatedAt", 0L))
            val hash = json.optString("photoHash")
            val bytes = runCatching { Base64.getDecoder().decode(photo) }.getOrNull()
            if (revision <= 0L || hash.isBlank() || bytes == null || bytes.isEmpty()) return null
            val profile = TransferProfile.entries.firstOrNull { it.name == json.optString("profile") }
                ?: TransferProfile.Standard
            return FacePayload(revision, hash, bytes, settings, profile)
        }
    }
}

/**
 * Sends a face to the watch over the Wearable Data Layer, the same route Facer
 * uses: the photo is cropped, treated and scaled here so the watch only has to
 * draw one bitmap, and the settings travel beside it as a small data map.
 *
 * Every transfer carries a revision and the photo digest. The watch stages and
 * validates the image before it replaces the old one, keeps the previous copy
 * for rollback, ignores an older revision and confirms a save with an ack. The
 * phone reports "Saved on watch" only after that ack, then asks separately
 * whether the dial is drawing the new revision.
 */
object WearSync {
    const val PATH = "/keepsake/face"

    /** The watch publishes its save confirmation here. */
    const val PATH_ACK = "/keepsake/ack"

    /** The phone asks the watch to delete its stored copies here. */
    const val PATH_DELETE = "/keepsake/delete"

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

    /** Versioned feature query; older watches simply do not answer it. */
    private const val PATH_CAPS = "/keepsake/v2/caps"

    /** A watch that does not answer within this is treated as holding no photo. */
    private const val QUERY_WAIT_MS = 1_500L

    /** How long the phone waits for the watch's save ack before offering retry. */
    private const val ACK_WAIT_MS = 9_000L

    /** Long enough for a face that restarted itself to draw once and report. */
    private const val REPORT_WAIT_MS = 6_000L

    /** Reading a data item is a local replica check, not a watch wake-up. */
    private const val READ_WAIT_MS = 2_000L

    @Volatile
    private var lastRevision = 0L

    /** A strictly increasing revision for the next edit. */
    @Synchronized
    fun nextRevision(): Long {
        val now = System.currentTimeMillis()
        lastRevision = if (now > lastRevision) now else lastRevision + 1
        return lastRevision
    }

    /** The display name of the watch the phone would send to, or null. */
    suspend fun selectedWatchName(context: Context): String? = withContext(Dispatchers.IO) {
        runCatching { watchNode(context)?.displayName?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    /**
     * Builds a transfer for [face] at [revision] without contacting the watch.
     * [profile] picks the adaptive photo size/quality ladder; Standard is the
     * same 384 px ladder 1.0 uses.
     */
    suspend fun prepare(
        context: Context,
        face: Face,
        revision: Long,
        profile: TransferProfile = TransferProfile.Standard,
    ): FacePayload? =
        withContext(Dispatchers.IO) {
            val frame = outgoingFrame(context, face, profile) ?: return@withContext null
            val bytes = frame.bytes
            frame.recycle()
            val hash = sha256(bytes)
            val lanes = face.lanes.take(LANES).map { it?.name ?: "" }
            val pins = String(CharArray(LANES) { index -> if (face.isPinned(index)) '1' else '0' })
            val settings = JSONObject().apply {
                put("name", face.name)
                put("handColor", face.handColor)
                put("complications", JSONArray(lanes))
                put("lanePins", pins)
                face.complications.firstOrNull()?.let { put("complication", it.name) }
                put("dimAmbient", face.lean.dimAmbient)
                put("minuteResolution", face.lean.minuteHands)
                put("flatAmbient", face.lean.flatAmbient)
                put("layout", face.layout.name)
                put("updatedAt", revision)
                put("secondsStyle", face.secondsStyle.name)
                put("shade", face.shade.toDouble())
                put("clockY", face.clockY.toDouble())
                put("autoLeanLowBattery", face.autoLeanLowBattery)
            }
            FacePayload(revision, hash, bytes, settings, profile)
        }

    /** Sends an already-built payload and waits for the watch to confirm the save. */
    suspend fun send(context: Context, payload: FacePayload): SyncResult = withContext(Dispatchers.IO) {
        if (!playServicesReady(context)) {
            return@withContext SyncResult.Failed(noServices(), companionMissing = true)
        }
        val node = try {
            watchNode(context)
        } catch (error: Exception) {
            Log.w(TAG, "Could not list watch nodes", error)
            return@withContext SyncResult.Failed(
                "Open the Wear OS app on this phone, then try again",
                companionMissing = true,
            )
        } ?: return@withContext SyncResult.NoWatch
        val watchName = node.displayName.takeIf { it.isNotBlank() } ?: "your watch"

        // Ask the watch what it actually holds: a reinstalled watch app has no
        // photo and no face.json, so the phone's memory of what it sent cannot
        // decide this.
        val heldHash = ask(context, node.id, PATH_PHOTO_QUERY, QUERY_WAIT_MS).orEmpty()
        val sendPhoto = heldHash != payload.photoHash

        val request = requestFor(payload, sendPhoto)
        val put = try {
            boundedWatchCall(IN_FLIGHT_WAIT_MS) {
                Wearable.getDataClient(context)
                    .putDataItem(request.asPutDataRequest().setUrgent())
                    .await()
            }
        } catch (error: Exception) {
            return@withContext SyncResult.Failed(error.message ?: "Could not reach the watch")
        }
        if (put == null) return@withContext SyncResult.Failed(WATCH_TIMEOUT_MESSAGE)

        val ack = awaitAck(context, payload.revision)
            ?: return@withContext SyncResult.NoConfirmation(
                watchName, payload.revision, payload.photoBytes.size, sendPhoto,
            )
        if (!ack.saved) {
            return@withContext SyncResult.Failed(
                "The watch did not save it" + if (ack.error.isNotBlank()) " — ${ack.error}" else "",
                stale = ack.error == "stale revision",
            )
        }
        // Saved is confirmed by the ack; whether the dial is drawing it is a
        // separate question, answered by the face's own report.
        val active = awaitActive(context, payload.revision)
        SyncResult.Saved(
            watchName = watchName,
            revision = payload.revision,
            bytes = payload.photoBytes.size,
            photoSent = sendPhoto,
            active = active,
            watchProtocol = ack.protocol,
            watchVersion = ack.watchVersion,
        )
    }

    /**
     * Asks the versioned capability path what this watch app supports. Null
     * means an older watch app or no answer, so callers fall back to the legacy
     * paths and the additive default fields.
     */
    suspend fun capabilities(context: Context, timeoutMs: Long = QUERY_WAIT_MS): WatchCapabilities? =
        withContext(Dispatchers.IO) {
            if (!playServicesReady(context)) return@withContext null
            val node = runCatching { watchNode(context) }.getOrNull() ?: return@withContext null
            val answer = ask(context, node.id, PATH_CAPS, timeoutMs) ?: return@withContext null
            runCatching {
                val json = JSONObject(answer)
                WatchCapabilities(
                    protocol = json.optInt("protocol", 0),
                    autoLean = json.optBoolean("autoLean", false),
                    canvasFace = json.optBoolean("canvasFace", false),
                    version = json.optString("version", ""),
                    sdk = json.optInt("sdk", 0),
                )
            }.getOrNull()
        }

    /**
     * Waits for the dial's own report to reach [revision]. Returns true when it
     * has, false when a report exists but is older, and null when no report came.
     */
    private suspend fun awaitActive(context: Context, revision: Long, timeoutMs: Long = 3_000L): Boolean? {
        val deadline = System.currentTimeMillis() + timeoutMs
        var seen: WatchReport? = null
        while (true) {
            publishedReport(context)?.let { seen = it }
            if ((seen?.configAt ?: Long.MIN_VALUE) >= revision) return true
            if (System.currentTimeMillis() >= deadline) break
            delay(300)
        }
        return if (seen == null) null else false
    }

    /** Asks the watch to delete its current and previous photo copies. */
    suspend fun deleteWatchCopy(context: Context, revision: Long = nextRevision()): DeleteResult =
        withContext(Dispatchers.IO) {
            if (!playServicesReady(context)) {
                return@withContext DeleteResult.Failed(noServices())
            }
            val node = runCatching { watchNode(context) }.getOrNull() ?: return@withContext DeleteResult.NoWatch
            val watchName = node.displayName.takeIf { it.isNotBlank() } ?: "your watch"
            val request = PutDataMapRequest.create(PATH_DELETE).apply {
                setUrgent()
                dataMap.putLong("revision", revision)
            }
            val deleted = try {
                boundedWatchCall(IN_FLIGHT_WAIT_MS) {
                    Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent()).await()
                }
            } catch (error: Exception) {
                return@withContext DeleteResult.Failed(error.message ?: "Could not reach the watch")
            }
            if (deleted == null) return@withContext DeleteResult.Failed(WATCH_TIMEOUT_MESSAGE)
            val ack = awaitAck(context, revision)
                ?: return@withContext DeleteResult.NoConfirmation(watchName, revision)
            if (!ack.deleted) {
                return@withContext DeleteResult.Failed(
                    "The watch did not confirm the delete" +
                        if (ack.error.isNotBlank()) " — ${ack.error}" else "",
                )
            }
            DeleteResult.Deleted(watchName, revision)
        }

    private fun requestFor(payload: FacePayload, includePhoto: Boolean): PutDataMapRequest {
        val json = payload.settings
        val request = PutDataMapRequest.create(PATH).apply {
            setUrgent()
            dataMap.putString("name", json.optString("name", "Keepsake"))
            dataMap.putInt("handColor", json.optInt("handColor", 0xFFE9B98A.toInt()))
            val lanes = json.optJSONArray("complications") ?: JSONArray()
            dataMap.putStringArrayList(
                "complications",
                ArrayList((0 until lanes.length()).map { lanes.optString(it) }),
            )
            dataMap.putString("lanePins", json.optString("lanePins", "0000000"))
            json.optString("complication").takeIf { it.isNotBlank() }?.let {
                dataMap.putString("complication", it)
            }
            dataMap.putBoolean("dimAmbient", json.optBoolean("dimAmbient", true))
            dataMap.putBoolean("minuteResolution", json.optBoolean("minuteResolution", true))
            dataMap.putBoolean("flatAmbient", json.optBoolean("flatAmbient", false))
            dataMap.putString("layout", json.optString("layout", FaceLayout.FullBleed.name))
            dataMap.putLong("updatedAt", payload.revision)
            dataMap.putLong("revision", payload.revision)
            dataMap.putString("photoHash", payload.photoHash)
            dataMap.putString("secondsStyle", json.optString("secondsStyle", SecondsStyle.Ring.name))
            dataMap.putFloat("shade", json.optDouble("shade", 0.0).toFloat())
            dataMap.putFloat("clockY", json.optDouble("clockY", 0.36).toFloat())
            dataMap.putBoolean("autoLeanLowBattery", json.optBoolean("autoLeanLowBattery", false))
            if (includePhoto) dataMap.putAsset("photo", Asset.createFromBytes(payload.photoBytes))
        }
        return request
    }

    private data class WatchAck(
        val revision: Long,
        val saved: Boolean,
        val deleted: Boolean,
        val error: String,
        val protocol: Int = 0,
        val watchVersion: String = "",
    )

    /** Reads the ack item and returns it only when it answers [revision]. */
    private suspend fun awaitAck(context: Context, revision: Long, timeoutMs: Long = ACK_WAIT_MS): WatchAck? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val ack = readAck(context)
            if (ack != null && ack.revision == revision) return ack
            delay(400)
        }
        return null
    }

    private suspend fun readAck(context: Context): WatchAck? {
        val items = runCatching {
            boundedWatchCall(READ_WAIT_MS) { Wearable.getDataClient(context).dataItems.await() }
        }.getOrNull() ?: return null
        try {
            val item = items.firstOrNull { it.uri.path == PATH_ACK } ?: return null
            val map = DataMapItem.fromDataItem(item).dataMap
            return WatchAck(
                revision = map.getLong("revision", 0L),
                saved = map.getBoolean("saved", false),
                deleted = map.getBoolean("deleted", false),
                error = map.getString("error").orEmpty(),
                protocol = map.getInt("protocol", 0),
                watchVersion = map.getString("watchVersion").orEmpty(),
            )
        } finally {
            items.release()
        }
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

    /** The last report the face published, without a message query to the watch. */
    suspend fun latestReport(context: Context): WatchReport? = publishedReport(context)

    /** The last report the face published, or null if it has never published one. */
    private suspend fun publishedReport(context: Context): WatchReport? {
        val items = runCatching {
            boundedWatchCall(READ_WAIT_MS) { Wearable.getDataClient(context).dataItems.await() }
        }.getOrNull() ?: return null
        try {
            val item = items.firstOrNull { it.uri.path == PATH_REPORT }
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
        val nodes = boundedWatchCall(QUERY_WAIT_MS) {
            Wearable.getNodeClient(context).connectedNodes.await()
        } ?: return null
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
            boundedWatchCall(timeoutMs) {
                messages.sendMessage(nodeId, path, ByteArray(0)).await()
            } ?: return null
            boundedWatchCall(timeoutMs) { answer.await() }
        } catch (error: Exception) {
            Log.w(TAG, "No answer to $path", error)
            null
        } finally {
            messages.removeListener(listener)
        }
    }

    /**
     * The exact frame a push would send, without contacting the watch: the same
     * decode, crop, matrix, pixel size and encoder a push uses. The debug build
     * exports it, so the photo on the wrist can be diffed against the preview
     * with no watch in the loop.
     */
    suspend fun outgoingFrame(
        context: Context,
        face: Face,
        profile: TransferProfile = TransferProfile.Standard,
    ): OutgoingFrame? =
        withContext(Dispatchers.IO) {
            val base = minOf(DIAL_SIZE, profile.baseSize)
            val dial = dialPhoto(context, face, base) ?: return@withContext null
            val pushed = if (face.lean.sixteenColour) posterise(dial) else dial
            val bytes = encode(pushed, base, profile.qualities)
            if (pushed !== dial) dial.recycle()
            OutgoingFrame(pushed, bytes)
        }

    /**
     * The dial photo a push encodes, before the posteriser: the push's own decode
     * at the dial's own size, cropped and matrixed once. Internal so the debug
     * exporter can show that exact photo with the posteriser skipped, instead of
     * rebuilding the pipeline beside it and hoping the two agree.
     */
    internal suspend fun dialPhoto(
        context: Context,
        face: Face,
        size: Int = DIAL_SIZE,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            val source = Photos.decode(context, face.photoUri, DIAL_SIZE)
                ?: return@withContext null
            renderDialPhoto(source, face, size).also { source.recycle() }
        }

    /**
     * Encodes the dial photo under a byte ceiling, not at a fixed quality: a busy
     * frame steps down in quality first, then in size, until the asset fits with
     * the data map beside it. WebP carries the same picture in roughly half a
     * JPEG's bytes at this resolution, which is what makes the ceiling reachable
     * without sending a visibly softer photo.
     */
    private fun encode(bitmap: Bitmap, base: Int, qualities: IntArray): ByteArray {
        var smallest = ByteArray(0)
        val sizes = intArrayOf(base, base * 3 / 4, base / 2, base * 3 / 8)
            .map { it.coerceAtLeast(1) }
            .distinct()
        for (size in sizes) {
            val frame = if (size == bitmap.width) bitmap
            else Bitmap.createScaledBitmap(bitmap, size, size, true)
            try {
                for (quality in qualities) {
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

    /**
     * Re-encodes an already queued payload at [profile] without reading the
     * photo folder again. Used when adaptive quality lowers a queued retry; the
     * settings and revision stay the same, only the cropped photo digest changes.
     */
    suspend fun reencode(payload: FacePayload, profile: TransferProfile): FacePayload? =
        withContext(Dispatchers.IO) {
            if (payload.profile == profile) return@withContext payload
            val decoded = runCatching {
                BitmapFactory.decodeByteArray(payload.photoBytes, 0, payload.photoBytes.size)
            }.getOrNull() ?: return@withContext null
            try {
                val base = minOf(DIAL_SIZE, profile.baseSize)
                val target = if (decoded.width > base) {
                    Bitmap.createScaledBitmap(decoded, base, base, true)
                } else {
                    decoded
                }
                try {
                    val bytes = encode(target, base, profile.qualities)
                    FacePayload(
                        revision = payload.revision,
                        photoHash = sha256(bytes),
                        photoBytes = bytes,
                        settings = JSONObject(payload.settings.toString()),
                        profile = profile,
                    )
                } finally {
                    if (target !== decoded) target.recycle()
                }
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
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
