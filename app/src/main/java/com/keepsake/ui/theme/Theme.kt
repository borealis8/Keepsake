package com.keepsake.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Keepsake's palette, straight from the design artifact: true-black OLED
 * surfaces, a warm sand primary and a sage "battery" accent.
 */
object Ink {
    val Background = Color(0xFF0B0A09)
    val Surface = Color(0xFF151311)
    val Surface2 = Color(0xFF1E1A17)
    val Surface3 = Color(0xFF241F1A)
    val Text = Color(0xFFF6F1E9)
    val Muted = Color(0xFFAA9F94)
    val Border = Color(0xFF2E2824)
    val BorderWarm = Color(0xFF4A3D31)
    val Primary = Color(0xFFE9B98A)
    val OnPrimary = Color(0xFF20160E)
    val Accent = Color(0xFF8FC1AE)
    val Battery = Color(0xFFB9E3C6)
    val BatterySurface = Color(0xFF121B16)
    val BatteryBorder = Color(0xFF2A4438)
    val Case = Color(0xFF050505)
    val CaseRing = Color(0xFF3B342E)
    val Crown = Color(0xFF4A413A)
    val Strap = Color(0xFF221D1A)
}

private val Scheme = darkColorScheme(
    primary = Ink.Primary,
    onPrimary = Ink.OnPrimary,
    secondary = Ink.Accent,
    onSecondary = Ink.Background,
    background = Ink.Background,
    onBackground = Ink.Text,
    surface = Ink.Surface,
    onSurface = Ink.Text,
    surfaceVariant = Ink.Surface2,
    onSurfaceVariant = Ink.Muted,
    outline = Ink.Border,
)

private val KeepsakeType = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 0.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 1.2.sp,
    ),
)

@Composable
fun KeepsakeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = KeepsakeType, content = content)
}
