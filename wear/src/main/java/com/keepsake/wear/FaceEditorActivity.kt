package com.keepsake.wear

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.wear.watchface.editor.EditorSession
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * The wrist-side editor Wear OS opens from the watch face picker. Each lane the
 * phone named gets a row; tapping one opens the system complication chooser for
 * that slot while an [EditorSession] is active, which is what lets Wear OS save
 * the pick. The crown or Back closes the session and commits the picks.
 */
class FaceEditorActivity : ComponentActivity() {

    private lateinit var faceConfig: FaceConfig
    private var session: EditorSession? = null
    private val rows = HashMap<Int, Button>()
    private val pinnedLanes = HashSet<Int>()
    private var choosing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        faceConfig = FaceCache.readConfig(applicationContext)
        val laneNames = faceConfig.complications.take(FaceConfig.SLOT_COUNT)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.watch_face_editor)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        }
        root.addView(title)
        val hint = TextView(this).apply {
            text = "Tap a lane to choose its app"
            setTextColor(0xFFB0AAA2.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.CENTER
            setPadding(0, dp(1), 0, dp(4))
        }
        root.addView(hint)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        laneNames.forEachIndexed { index, name ->
            if (name.isBlank()) return@forEachIndexed
            val pinned = faceConfig.pinnedLane(index)
            if (pinned) pinnedLanes.add(index)
            val row = pillButton(
                label = if (pinned) "$name · pinned" else "$name · not chosen",
                ink = if (pinned) 0xFF8A8580.toInt() else Color.WHITE,
                fill = if (pinned) 0xFF202020.toInt() else 0xFF2C2926.toInt(),
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(4) }
                // Enabled once the editor session is ready.
                isEnabled = false
                setOnClickListener { choose(index) }
            }
            rows[index] = row
            list.addView(row)
        }
        val done = pillButton(
            label = "Done",
            ink = Color.BLACK,
            fill = 0xFFE9B98A.toInt(),
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
            setOnClickListener { finish() }
        }
        list.addView(done)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            addView(list)
        }
        root.addView(scroll)
        setContentView(root)

        if (laneNames.none { it.isNotBlank() }) {
            hint.text = "No lanes on this face yet. Send the face from your phone first."
        }

        lifecycleScope.launch {
            try {
                val active = EditorSession.createOnWatchEditorSession(this@FaceEditorActivity)
                active.commitChangesOnClose = true
                session = active
                setRowsEnabled(true)
                launch {
                    active.complicationsDataSourceInfo.collect { info ->
                        info.forEach { (slotId, source) ->
                            val index = faceConfig.laneIndex(slotId)
                            if (index !in rows || index in pinnedLanes) return@forEach
                            val name = laneNames.getOrNull(index)?.takeIf { it.isNotBlank() } ?: return@forEach
                            val app = source?.let { it.appName.ifBlank { it.name } }.orEmpty()
                            rows[index]?.text = if (app.isBlank()) "$name · not chosen" else "$name · $app"
                        }
                    }
                }
            } catch (error: TimeoutCancellationException) {
                hint.text = "Could not reach the watch face. Open this from the picker."
                Log.w("KeepsakeEditor", "Editor session timed out", error)
            } catch (error: Throwable) {
                hint.text = "Open this from the watch face picker."
                Log.w("KeepsakeEditor", "Editor session unavailable", error)
            }
        }
    }

    private fun choose(index: Int) {
        val active = session ?: return
        if (choosing) return
        choosing = true
        setRowsEnabled(false)
        lifecycleScope.launch {
            try {
                active.openComplicationDataSourceChooser(faceConfig.slotId(index))
            } catch (error: Throwable) {
                Log.w("KeepsakeEditor", "Could not open chooser for lane $index", error)
            } finally {
                choosing = false
                setRowsEnabled(true)
            }
        }
    }

    private fun setRowsEnabled(enabled: Boolean) {
        rows.forEach { (index, row) ->
            row.isEnabled = enabled && index !in pinnedLanes
        }
    }

    private fun pillButton(label: String, ink: Int, fill: Int): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = pill(fill)
            minimumHeight = dp(34)
            setPadding(dp(6), 0, dp(6), 0)
        }

    private fun pill(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = 18f * resources.displayMetrics.density
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
