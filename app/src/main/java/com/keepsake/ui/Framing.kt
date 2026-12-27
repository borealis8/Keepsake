package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.keepsake.data.Face
import com.keepsake.data.ReadabilitySuggestion
import com.keepsake.ui.theme.Ink
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The framing controls: pan, zoom, background shade and clock placement inside
 * the circular preview. Every control is a slider or a named button, so a
 * TalkBack user has the same edits without dragging a photo.
 */
@Composable
fun FramingControls(
    face: Face,
    onUpdate: (Face) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader("Framing", "Drag the dial or use the controls")
        Spacer(Modifier.height(10.dp))
        KeepsakeCard(background = Ink.Surface2) {
            SliderRow(
                label = "Zoom",
                valueText = String.format(Locale.US, "%.2f×", face.zoom),
                value = face.zoom.coerceIn(1f, 3f),
                range = 1f..3f,
                onChange = { value ->
                    onUpdate(face.copy(zoom = value.coerceIn(1f, 3f)))
                },
                stateDescription = "Zoom ${String.format(Locale.US, "%.2f", face.zoom)} times",
            )
            SliderRow(
                label = "Darken background",
                valueText = "${(face.shade.coerceIn(0f, 0.85f) * 100).roundToInt()}%",
                value = face.shade.coerceIn(0f, 0.85f),
                range = 0f..0.85f,
                onChange = { value -> onUpdate(face.copy(shade = value.coerceIn(0f, 0.85f))) },
                stateDescription = "Background darkening ${(face.shade * 100).roundToInt()} percent",
            )
            SliderRow(
                label = "Clock height",
                valueText = clockLabel(face.clockY),
                value = face.clockY.coerceIn(0.20f, 0.50f),
                range = 0.20f..0.50f,
                onChange = { value -> onUpdate(face.copy(clockY = value.coerceIn(0.20f, 0.50f))) },
                stateDescription = "Clock height ${clockLabel(face.clockY)}",
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Move the photo",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NudgeButton("←", "Move photo left", Modifier.weight(1f)) {
                    onUpdate(face.copy(focusX = (face.focusX - 0.08f).coerceIn(0f, 1f)))
                }
                NudgeButton("→", "Move photo right", Modifier.weight(1f)) {
                    onUpdate(face.copy(focusX = (face.focusX + 0.08f).coerceIn(0f, 1f)))
                }
                NudgeButton("↑", "Move photo up", Modifier.weight(1f)) {
                    onUpdate(face.copy(focusY = (face.focusY - 0.08f).coerceIn(0f, 1f)))
                }
                NudgeButton("↓", "Move photo down", Modifier.weight(1f)) {
                    onUpdate(face.copy(focusY = (face.focusY + 0.08f).coerceIn(0f, 1f)))
                }
                NudgeButton("−", "Zoom out", Modifier.weight(1f)) {
                    onUpdate(face.copy(zoom = (face.zoom - 0.15f).coerceIn(1f, 3f)))
                }
                NudgeButton("+", "Zoom in", Modifier.weight(1f)) {
                    onUpdate(face.copy(zoom = (face.zoom + 0.15f).coerceIn(1f, 3f)))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "The crop is sent to the watch, never the original photo.",
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
        }
    }
}

private fun clockLabel(value: Float): String = when {
    value < 0.30f -> "High"
    value < 0.42f -> "Centre"
    else -> "Low"
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    stateDescription: String,
) {
    Column(Modifier.padding(bottom = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
            Text(valueText, style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Ink.Accent,
                activeTrackColor = Ink.Accent,
                inactiveTrackColor = Ink.Border,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("slider-$label")
                .semantics { contentDescription = stateDescription },
        )
    }
}

@Composable
private fun NudgeButton(
    glyph: String,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .background(Ink.Surface3, RoundedCornerShape(12.dp))
            .border(1.dp, Ink.Border, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleMedium,
            color = Ink.Text,
            textAlign = TextAlign.Center,
        )
    }
}

/** Optional on-device advice; applying it is one tap and the sliders still work. */
@Composable
fun ReadabilityCard(
    face: Face,
    suggestion: ReadabilitySuggestion,
    onUpdate: (Face) -> Unit,
    modifier: Modifier = Modifier,
) {
    val change = suggestion.needsChange(face)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Ink.Surface, RoundedCornerShape(16.dp))
            .border(1.dp, Ink.Border, RoundedCornerShape(16.dp))
            .padding(12.dp),
    ) {
        Text(
            "Readability suggestion",
            style = MaterialTheme.typography.titleMedium,
            color = Ink.Text,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            suggestion.note(face),
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Optional and on this phone. Nothing changes until you tap Apply; the sliders stay yours.",
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
        if (change) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                label = "Apply suggestion",
                onClick = {
                    onUpdate(face.copy(clockY = suggestion.clockY, shade = suggestion.shade))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Marks the values drawn in a preview as samples, not readings from the wrist. */
@Composable
fun SampleValuesNote(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Ink.Surface3, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "SAMPLE VALUES",
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Preview lanes show sample data.",
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Muted,
        )
    }
}
