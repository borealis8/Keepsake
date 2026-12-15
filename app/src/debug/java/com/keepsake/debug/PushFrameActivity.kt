package com.keepsake.debug

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.keepsake.data.Face
import com.keepsake.data.FaceLayout
import com.keepsake.data.FaceStore
import com.keepsake.data.OutgoingFrame
import com.keepsake.data.PHOTO_PREVIEW_PX
import com.keepsake.data.Photos
import com.keepsake.data.Treatment
import com.keepsake.data.WearSync
import com.keepsake.data.renderDialPhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Debug-only: renders the exact frame [WearSync.push] would send and writes it
 * out, so the photo the wrist draws can be diffed against the phone's preview
 * without a watch in the loop. Lives in src/debug, so the release APK has no
 * copy of it.
 *
 * The pushed bytes come from [WearSync.outgoingFrame] and the pre-posterised
 * photo from [WearSync.dialPhoto], the two functions `push` itself runs through,
 * so neither can drift from what a real push sends. Only the preview is built
 * here, from the screen's decode at the screen's size. The status line posterises
 * the pre-posterised photo and compares it with the pushed bitmap, so a drift
 * that ever appears reads as a mismatch instead of as interesting numbers.
 *
 * Launch: `adb shell am start -n com.keepsake/.debug.PushFrameActivity --es face <id>`
 * without the extra it exports the active face. `--es treatment Mono`,
 * `--es layout Window` and `--ez oled true` export a variant without editing the
 * saved face.
 */
/** An enum name from an intent extra, matched case-insensitively; null if absent. */
private inline fun <reified T : Enum<T>> Intent.enumExtra(key: String): T? =
    getStringExtra(key)?.let { name -> enumValues<T>().firstOrNull { it.name.equals(name, true) } }

class PushFrameActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var status: TextView
    private lateinit var frames: LinearLayout
    private var outgoing: OutgoingFrame? = null
    private var pushedPhoto: Bitmap? = null
    private var preview: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = FaceStore(applicationContext)
        val saved = store.face(intent.getStringExtra(EXTRA_FACE)) ?: store.activeFace()
        val face = saved?.copy(
            treatment = intent.enumExtra<Treatment>(EXTRA_TREATMENT) ?: saved.treatment,
            layout = intent.enumExtra<FaceLayout>(EXTRA_LAYOUT) ?: saved.layout,
            oledBlacks = if (intent.hasExtra(EXTRA_OLED)) {
                intent.getBooleanExtra(EXTRA_OLED, false)
            } else {
                saved.oledBlacks
            },
        )

        status = TextView(this).apply { text = "Preparing…" }
        frames = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val save = Button(this).apply {
            text = "Save frame"
            isEnabled = false
            setOnClickListener { save() }
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
            addView(TextView(this@PushFrameActivity).apply {
                text = "Push frame (debug)"
                textSize = 22f
            })
            addView(status)
            addView(save)
            addView(frames)
        }
        setContentView(ScrollView(this).apply { addView(column) })

        if (face == null) {
            status.text = "No face to export"
            return
        }
        render(face, save)
    }

    private fun render(face: Face, save: Button) {
                    status.text = "Rendering ${face.name} · ${face.treatment.label} · ${face.layout.label}…"
        scope.launch {
            val frame = withContext(Dispatchers.IO) {
                WearSync.outgoingFrame(applicationContext, face)
            }
            if (frame == null) {
                status.text = "Could not decode that photo"
                return@launch
            }
            outgoing = frame
            save.isEnabled = true

            // The pushed photo stopped one step earlier: the same function and the
            // same decode, with the posteriser left out. Posterising is what turns
            // the continuous photo into four levels, so the 43-54 / 128-139 /
            // 213-224 bands the OLED crush moves only exist in this frame; without
            // it they can only be inferred from which level a pixel landed on.
            pushedPhoto = withContext(Dispatchers.IO) { WearSync.dialPhoto(applicationContext, face) }

            // What the phone's own preview draws: the same crop and matrix, at the
            // same square, from the decode the face screen uses — without the
            // posterising or the encoding the push adds.
            preview = withContext(Dispatchers.IO) {
                Photos.decode(applicationContext, face.photoUri, PHOTO_PREVIEW_PX)?.let { source ->
                    renderDialPhoto(source, face, WearSync.DIAL_SIZE).also { source.recycle() }
                }
            }
            // The fourth frame is only worth measuring if it really is the push
            // with the posteriser skipped, so say whether it posterises back into
            // the pushed bytes rather than leaving that to the reader.
            val agrees = withContext(Dispatchers.IO) {
                pushedPhoto?.let { dial ->
                    val pushed = if (face.lean.sixteenColour) WearSync.posterise(dial) else dial
                    try {
                        pushed.sameAs(frame.bitmap)
                    } finally {
                        if (pushed !== dial) pushed.recycle()
                    }
                }
            }
            status.text = buildString {
                append("${frame.bytes.size} bytes · ${frame.bitmap.width}×${frame.bitmap.height} px")
                append("\nsha256 ${sha256(frame.bytes).take(16)}…")
                append("\n")
                append(
                    when (agrees) {
                        true -> "pre-posterised frame reproduces the push"
                        false -> "MISMATCH: pre-posterised frame is not the push"
                        null -> "no pre-posterised frame: photo did not decode"
                    },
                )
            }
            show("pushed frame, before encoding", frame.bitmap)
            show(
                if (face.lean.sixteenColour) "pushed photo, before posterising (384 px decode)"
                else "pushed photo (this face does not posterise)",
                pushedPhoto,
            )
            show("preview render", preview)
        }
    }

    private fun show(caption: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        frames.addView(TextView(this).apply {
            text = caption
            textSize = 13f
            setPadding(0, 24, 0, 8)
        })
        frames.addView(
            ImageView(this).apply {
                setImageBitmap(bitmap)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                adjustViewBounds = true
            },
        )
    }

    private fun save() {
        val frame = outgoing ?: return
        val dir = getExternalFilesDir(null) ?: filesDir
        val asset = File(dir, "push-frame.webp").apply { writeBytes(frame.bytes) }
        val flattened = png(File(dir, "push-frame.png"), frame.bitmap)
        val before = pushedPhoto?.let { png(File(dir, "push-frame-before-posterise.png"), it) }
        val drawn = preview?.let { png(File(dir, "preview-frame.png"), it) }
        status.text = buildString {
            append("Saved\n${asset.absolutePath} (${asset.length()} B)")
            append("\n${flattened.absolutePath} (${flattened.length()} B)")
            if (before != null) append("\n${before.absolutePath} (${before.length()} B)")
            if (drawn != null) append("\n${drawn.absolutePath} (${drawn.length()} B)")
        }
    }

    override fun onDestroy() {
        scope.cancel()
        pushedPhoto?.recycle()
        preview?.recycle()
        super.onDestroy()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun png(file: File, bitmap: Bitmap): File = file.apply {
        FileOutputStream(this).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val EXTRA_FACE = "face"
        const val EXTRA_TREATMENT = "treatment"
        const val EXTRA_LAYOUT = "layout"
        const val EXTRA_OLED = "oled"
    }
}
