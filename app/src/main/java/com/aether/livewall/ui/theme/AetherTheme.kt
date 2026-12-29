package com.aether.livewall.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aether.livewall.model.PalettePreset

object AetherColors {
    val Obsidian = Color(0xFF04050B)
    val ObsidianDeep = Color(0xFF020307)
    val Glass = Color(0xCC0B1020)
    val GlassElevated = Color(0xEA0E1324)
    val GlassFrost = Color(0xD811172B)
    val GlassBorder = Color(0x28FFFFFF)
    val GlassBorderStrong = Color(0x48FFFFFF)
    val SpecularTop = Color(0x70FFFFFF)
    val Cyan = Color(0xFF5CE1E6)
    val Violet = Color(0xFF9B7BFF)
    val Champagne = Color(0xFFF6D28B)
    val Mint = Color(0xFF3CE6B0)
    val Amber = Color(0xFFFFB454)
    val Rose = Color(0xFFFF6B8B)
    val TextPrimary = Color(0xFFF6F8FE)
    val TextSecondary = Color(0xFFA9B4CC)
    val TextTertiary = Color(0xFF6E7891)
}

/**
 * Unified 120 Hz spring & motion specs for spatial transitions across Aether.
 */
object AetherMotion {
    fun <T> spatialGlide() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 340f
    )

    fun <T> spatialSnap() = spring<T>(
        dampingRatio = 0.76f,
        stiffness = 440f
    )

    fun <T> tactilePress() = spring<T>(
        dampingRatio = 0.62f,
        stiffness = 620f
    )

    fun <T> sheetSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = 380f
    )

    fun colorMorph() = tween<Color>(durationMillis = 480, easing = FastOutSlowInEasing)
}

/**
 * Colours of the app's chrome, taken from the palette of the selected wallpaper. They glide to their new
 * values over half a second.
 *
 * Read them while drawing, in a draw modifier or a ColorProducer, and not while composing. A new wallpaper then
 * redraws the chrome without rebuilding a single screen.
 */
@Stable
class AetherAccent(primary: State<Color>, secondary: State<Color>, highlight: State<Color>) {
    val primary by primary
    val secondary by secondary
    val highlight by highlight
}

val LocalAetherAccent = staticCompositionLocalOf {
    AetherAccent(
        mutableStateOf(AetherColors.Cyan),
        mutableStateOf(AetherColors.Violet),
        mutableStateOf(AetherColors.Champagne)
    )
}

private fun liftForUi(raw: Color, fallback: Color): Color {
    // Keep UI chrome luminous and legible even when a wallpaper uses a deep jewel palette.
    val lum = raw.luminance()
    val lifted = when {
        lum < 0.14f -> lerp(raw, Color.White, 0.42f)
        lum < 0.28f -> lerp(raw, Color.White, 0.18f)
        else -> raw
    }
    return lerp(lifted, fallback, 0.12f)
}

@Composable
fun ProvideAetherAccent(
    palette: PalettePreset,
    content: @Composable () -> Unit
) {
    val primary = animateColorAsState(
        targetValue = liftForUi(Color(palette.primaryHex), AetherColors.Cyan),
        animationSpec = AetherMotion.colorMorph(),
        label = "accentPrimary"
    )
    val secondary = animateColorAsState(
        targetValue = liftForUi(Color(palette.secondaryHex), AetherColors.Violet),
        animationSpec = AetherMotion.colorMorph(),
        label = "accentSecondary"
    )
    val highlight = animateColorAsState(
        targetValue = liftForUi(Color(palette.accentHex), AetherColors.Champagne),
        animationSpec = AetherMotion.colorMorph(),
        label = "accentHighlight"
    )
    val accent = remember { AetherAccent(primary, secondary, highlight) }
    CompositionLocalProvider(LocalAetherAccent provides accent, content = content)
}

private val DarkScheme = darkColorScheme(
    primary = AetherColors.Cyan,
    onPrimary = Color(0xFF041016),
    secondary = AetherColors.Violet,
    onSecondary = Color(0xFFFFFFFF),
    tertiary = AetherColors.Champagne,
    background = AetherColors.Obsidian,
    onBackground = AetherColors.TextPrimary,
    surface = Color(0xFF0C101E),
    onSurface = AetherColors.TextPrimary,
    surfaceVariant = Color(0xFF171D32),
    onSurfaceVariant = AetherColors.TextSecondary,
    outline = AetherColors.GlassBorder
)

private val AetherTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.9).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp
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
        letterSpacing = 0.8.sp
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
