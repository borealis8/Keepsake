package com.keepsake.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.keepsake.ui.theme.Ink

@Composable
fun Eyebrow(text: String, color: Color = Ink.Muted, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier,
    )
}

@Composable
fun SectionHeader(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = if (onTrailing != null) Ink.Primary else Ink.Muted,
                modifier = if (onTrailing != null) {
                    Modifier
                        .clickable { onTrailing() }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
fun KeepsakeCard(
    modifier: Modifier = Modifier,
    background: Color = Ink.Surface,
    border: Color = Ink.Border,
    radius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(background, shape)
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Surface(
        color = Ink.Primary,
        contentColor = Ink.OnPrimary,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Ink.Surface3,
        contentColor = Ink.Text,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun GhostButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Ink.Text,
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Ink.Primary,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .background(if (selected) Ink.Surface3 else Ink.Surface2, shape)
            .border(1.dp, if (selected) accent else Ink.Border, shape)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) Ink.Text else Ink.Muted,
        )
    }
}

/** The small Lean tab: a compact pill rather than a full nav destination. */
@Composable
fun LeanPill(selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .background(if (selected) Ink.BatterySurface else Ink.Surface3, shape)
            .border(1.dp, if (selected) Ink.BatteryBorder else Ink.BorderWarm, shape)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ZapIcon(size = 13.dp, color = Ink.Battery)
        Text("LEAN", style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
    }
}

@Composable
fun ZapIcon(size: Dp, color: Color = Ink.Battery) {
    Canvas(modifier = Modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.58f, 0f)
            lineTo(this@Canvas.size.width * 0.16f, this@Canvas.size.height * 0.56f)
            lineTo(this@Canvas.size.width * 0.46f, this@Canvas.size.height * 0.56f)
            lineTo(this@Canvas.size.width * 0.42f, this@Canvas.size.height)
            lineTo(this@Canvas.size.width * 0.86f, this@Canvas.size.height * 0.4f)
            lineTo(this@Canvas.size.width * 0.54f, this@Canvas.size.height * 0.4f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    delta: String,
    deltaMuted: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Ink.Surface, RoundedCornerShape(16.dp))
            .border(1.dp, Ink.Border, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Ink.Muted)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Ink.OnPrimary,
                    checkedTrackColor = Ink.Primary,
                    uncheckedThumbColor = Ink.Muted,
                    uncheckedTrackColor = Ink.Surface2,
                    uncheckedBorderColor = Ink.Border,
                ),
            )
            Text(
                text = delta,
                style = MaterialTheme.typography.labelSmall,
                color = if (deltaMuted) Ink.Muted else Ink.Battery,
            )
        }
    }
}

/** The soft gradient pedestal the watch sits on in every preview. */
@Composable
fun StageBox(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF241C15), Color(0xFF100D0B))),
                RoundedCornerShape(26.dp),
            ),
        content = content,
    )
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier, color: Color = Ink.Text) {
    Box(
        modifier = modifier
            .background(Color(0xCC0B0A09), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color)
    }
}
