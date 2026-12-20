package com.keepsake.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.keepsake.ui.theme.Ink

/** Floating pill navigation; the Lean tab is deliberately smaller than the rest. */
@Composable
fun KeepsakeNav(
    current: String,
    hasFace: Boolean,
    onFaces: () -> Unit,
    onFolders: () -> Unit,
    onLean: () -> Unit,
    onSettings: () -> Unit,
) {
    Surface(
        color = Ink.Surface,
        shape = RoundedCornerShape(32.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Ink.Border),
        shadowElevation = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            NavItem("FACES", KeepsakeIcons.Photo, current == "faces", onFaces)
            NavItem("FOLDERS", KeepsakeIcons.Folder, current == "folders", onFolders)
            Box(modifier = Modifier.padding(horizontal = 2.dp)) {
                LeanPill(selected = current == "lean" || hasFace.not()) { onLean() }
            }
            NavItem("SETTINGS", Icons.Filled.Settings, current == "settings", onSettings)
        }
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val color = if (selected) Ink.Primary else Ink.Muted
    Column(
        modifier = Modifier
            .width(62.dp)
            .heightIn(min = 48.dp)
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

/** Two-state tab row used by the face detail screen. */
@Composable
fun TabRow(
    tabs: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    leanLabel: String = "LEAN",
    onLean: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .background(
                        if (isSelected) Ink.Surface3 else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    )
                    .heightIn(min = 48.dp)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    tab,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) Ink.Text else Ink.Muted,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (onLean != null) {
            Row(
                modifier = Modifier
                    .border(1.dp, Ink.BorderWarm, RoundedCornerShape(10.dp))
                    .heightIn(min = 48.dp)
                    .clickable { onLean() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                ZapIcon(size = 12.dp)
                Text(leanLabel, style = MaterialTheme.typography.labelSmall, color = Ink.Battery)
            }
        }
    }
}
