package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.keepsake.data.Face
import com.keepsake.data.LeanConfig
import com.keepsake.data.SyncResult
import com.keepsake.data.WearSync
import com.keepsake.ui.theme.Ink
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LeanScreen(
    face: Face,
    onBack: () -> Unit,
    onUpdate: (Face) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember(face.id) { mutableStateOf(face.leanInstalled) }
    var status by remember(face.id) { mutableStateOf<String?>(null) }
    val lean = face.lean
    val daily = lean.projectedDaily()
    val savingPct = ((lean.savings / LeanConfig.FULL_DAILY) * 100).roundToInt()
    val daysOfGain = if (daily > 0.01) 100.0 / daily else 0.0

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 20.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink.Text)
            }
            Column(Modifier.weight(1f)) {
                Eyebrow("${face.name} · same photo, same layout", Ink.Battery)
                Text("Lean", style = MaterialTheme.typography.headlineLarge, color = Ink.Text)
            }
            Row(
                modifier = Modifier
                    .background(Ink.BatterySurface, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(6.dp).clip(RoundedCornerShape(999.dp)).background(Ink.Battery))
                Text("LIVE", style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink.BatterySurface, RoundedCornerShape(24.dp))
                    .padding(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Eyebrow("Projected battery use", Ink.Muted)
                        Text(
                            text = format(daily) + "%",
                            style = MaterialTheme.typography.displaySmall,
                            color = Ink.Battery,
                        )
                        Text(
                            "per day, from your last 7 days",
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.Muted,
                        )
                    }
                    Text(
                        "−$savingPct%",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Ink.Battery,
                    )
                }
                Spacer(Modifier.height(14.dp))
                BatteryBar("FULL", LeanConfig.FULL_DAILY, LeanConfig.FULL_DAILY, Color(0xFF6F7D75), muted = true)
                Spacer(Modifier.height(8.dp))
                BatteryBar("LEAN", daily, LeanConfig.FULL_DAILY, Ink.Battery, muted = false)
                Spacer(Modifier.height(12.dp))
                Text(
                    "About ${daysOfGain.roundToInt()} hours of extra wear between charges.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.Muted,
                )
            }

            Spacer(Modifier.height(20.dp))
            SectionHeader("Lean moves", "${countOn(lean)} of 4 on")
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = "Dim ambient, no always-on",
                subtitle = "Screen stays off between glances",
                checked = lean.dimAmbient,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(dimAmbient = it))) },
                delta = "−0.7%",
                deltaMuted = !lean.dimAmbient,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Minute-resolution time",
                subtitle = "On: hands tick once a minute. Off: a seconds ring around the dial",
                checked = lean.minuteHands,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(minuteHands = it))) },
                delta = "−0.5%",
                deltaMuted = !lean.minuteHands,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Reduced-colour photo",
                subtitle = "Stored at a lower colour depth, so less to draw",
                checked = lean.sixteenColour,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(sixteenColour = it))) },
                delta = "−0.4%",
                deltaMuted = !lean.sixteenColour,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                title = "Black ambient dial",
                subtitle = "No photo in ambient; only the time lights up",
                checked = lean.flatAmbient,
                onCheckedChange = { onUpdate(face.copy(lean = lean.copy(flatAmbient = it))) },
                delta = "−0.4%",
                deltaMuted = !lean.flatAmbient,
            )

            Spacer(Modifier.height(20.dp))
            SectionHeader("Iterations", "of this face")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IterationChip("Sunrise", LeanConfig.Sunrise, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Sunrise))
                }
                IterationChip("Quiet", LeanConfig.Quiet, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Quiet))
                }
                IterationChip("Sleep", LeanConfig.Sleep, lean, Modifier.weight(1f)) {
                    onUpdate(face.copy(lean = LeanConfig.Sleep))
                }
            }
            Spacer(Modifier.height(20.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            PrimaryButton(
                label = if (installed) "Lean installed" else "Install lean version",
                onClick = {
                    val next = face.copy(leanInstalled = true)
                    installed = true
                    onUpdate(next)
                    status = "Sending to watch…"
                    scope.launch {
                        status = when (val result = WearSync.push(context, next)) {
                            is SyncResult.Sent -> "On your watch: ${result.watchName}"
                            SyncResult.NoWatch -> "No watch connected yet"
                            SyncResult.NoPhoto -> "Could not read that photo"
                            is SyncResult.Failed -> "Not sent — ${result.message}"
                        }
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = status ?: "Swaps in place. Your full face stays one tap away.",
                style = MaterialTheme.typography.bodySmall,
                color = if (status == null) Ink.Muted else Ink.Battery,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IterationChip(
    label: String,
    config: LeanConfig,
    current: LeanConfig,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val selected = config == current
    val pct = ((config.savings / LeanConfig.FULL_DAILY) * 100).roundToInt()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Ink.BatterySurface else Ink.Surface)
            .padding(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = Ink.Text,
        )
        Text(
            text = "−$pct%",
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) Ink.Battery else Ink.Muted,
        )
        Spacer(Modifier.height(6.dp))
        GhostButton(
            label = if (selected) "Applied" else "Apply",
            onClick = onClick,
            color = if (selected) Ink.Battery else Ink.Primary,
        )
    }
}

@Composable
private fun BatteryBar(label: String, value: Double, max: Double, color: Color, muted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) Ink.Muted else color,
            modifier = Modifier.width(40.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF22302A)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((value / max).toFloat().coerceIn(0.02f, 1f))
                    .background(color),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = format(value) + "%",
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) Ink.Muted else color,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

private fun countOn(config: LeanConfig): Int =
    listOf(config.dimAmbient, config.minuteHands, config.sixteenColour, config.flatAmbient).count { it }

private fun format(value: Double): String = String.format(Locale.US, "%.1f", value)
