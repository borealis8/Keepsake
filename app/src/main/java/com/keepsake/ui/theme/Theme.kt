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
    val Background = Color(0xFF14090A)
    val Surface = Color(0xFF1B0E0F)
    val Surface2 = Color(0xFF231213)
    val Surface3 = Color(0xFF2C1718)
    val Text = Color(0xFFF4EDE6)
    val Muted = Color(0xFFA99288)
    val Border = Color(0xFF3A2826)
    val BorderWarm = Color(0xFF5A3A34)
    val Primary = Color(0xFFFF3B30)
    val OnPrimary = Color(0xFF14090A)
    val Accent = Color(0xFFE8C9A0)
    val Battery = Color(0xFFA9D9BE)
    val BatterySurface = Color(0xFF101A14)
    val BatteryBorder = Color(0xFF2A4438)
    val Case = Color(0xFF050505)
    val CaseRing = Color(0xFF3B342E)
    val Crown = Color(0xFF4A413A)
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
        fontWeight = FontWeight.ExtraBold,
        fontSize = 48.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 34.sp,
        lineHeight = 39.sp,
        letterSpacing = (-1).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.5).sp,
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
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.7.sp,
    ),
)

@Composable
fun KeepsakeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = KeepsakeType, content = content)
}
