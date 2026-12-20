package com.aether.livewall.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AetherColors {
    val Obsidian = Color(0xFF05060C)
    val Glass = Color(0xCF0D1120)
    val GlassElevated = Color(0xEC101424)
    val GlassBorder = Color(0x28FFFFFF)
    val GlassBorderStrong = Color(0x45FFFFFF)
    val Cyan = Color(0xFF5CE1E6)
    val Violet = Color(0xFF9B7BFF)
    val Champagne = Color(0xFFF6D28B)
    val Mint = Color(0xFF3CE6B0)
    val Amber = Color(0xFFFFB454)
    val Rose = Color(0xFFFF6B8B)
    val TextPrimary = Color(0xFFF5F7FC)
    val TextSecondary = Color(0xFFA6B0C6)
    val TextTertiary = Color(0xFF6E778E)
}

private val DarkScheme = darkColorScheme(
    primary = AetherColors.Cyan,
    onPrimary = Color(0xFF041016),
    secondary = AetherColors.Violet,
    onSecondary = Color(0xFFFFFFFF),
    tertiary = AetherColors.Champagne,
    background = AetherColors.Obsidian,
    onBackground = AetherColors.TextPrimary,
    surface = Color(0xFF0D101D),
    onSurface = AetherColors.TextPrimary,
    surfaceVariant = Color(0xFF171C30),
    onSurfaceVariant = AetherColors.TextSecondary,
    outline = AetherColors.GlassBorder
)

private val AetherTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp
    )
)

@Composable
fun AetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = AetherTypography,
        content = content
    )
}
