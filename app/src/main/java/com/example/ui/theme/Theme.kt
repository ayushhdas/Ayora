package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AppThemeMode

@Immutable
data class AyoraThemeTokens(
    val themeMode: AppThemeMode = AppThemeMode.FROSTED_GLASS,
    val isDark: Boolean = true,
    val isFrostedGlass: Boolean = true,
    val accent: Color = AyoraCyan,
    val glassSurface: Color = Color(0xBF151A25),
    val glassBorder: Color = StudioHairlineBorder
)

val LocalAyoraThemeTokens = staticCompositionLocalOf { AyoraThemeTokens() }

val DualSyncShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private fun buildDarkSchemeWithAccent(
    accent: Color,
    secondary: Color,
    bg: Color,
    surface: Color,
    containerLow: Color,
    container: Color,
    containerHigh: Color,
    containerHighest: Color,
    outline: Color,
    onBg: Color,
    onVar: Color
): ColorScheme {
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF06131D) else Color.White
    val primaryContainer = lerp(bg, accent, 0.28f)
    val onPrimaryContainer = lerp(accent, Color.White, 0.72f)
    return darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = Color(0xFF281100),
        secondaryContainer = lerp(bg, secondary, 0.28f),
        onSecondaryContainer = lerp(secondary, Color.White, 0.72f),
        tertiary = AyoraMagenta,
        onTertiary = Color.White,
        background = bg,
        onBackground = onBg,
        surface = surface,
        onSurface = onBg,
        surfaceVariant = container,
        onSurfaceVariant = onVar,
        surfaceContainerLowest = bg,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
        outline = outline,
        outlineVariant = lerp(bg, outline, 0.55f)
    )
}

private fun buildLightSchemeWithAccent(accent: Color): ColorScheme {
    // Deepen bright neon accents slightly on light surfaces for crisp WCAG contrast
    val readableAccent = if (accent.luminance() > 0.42f) lerp(accent, Color(0xFF0B1320), 0.32f) else accent
    val onAccent = if (readableAccent.luminance() > 0.52f) Color(0xFF081018) else Color.White
    val primaryContainer = lerp(Color.White, accent, 0.22f)
    val onPrimaryContainer = lerp(readableAccent, Color.Black, 0.45f)
    return lightColorScheme(
        primary = readableAccent,
        onPrimary = onAccent,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = LightAmberSecondary,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE5D0),
        onSecondaryContainer = Color(0xFF331400),
        tertiary = Color(0xFFDB2777),
        onTertiary = Color.White,
        background = LightBg,
        onBackground = LightOnBg,
        surface = LightSurface,
        onSurface = LightOnBg,
        surfaceVariant = LightSurfaceContainer,
        onSurfaceVariant = LightOnSurfaceVar,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = LightSurface,
        surfaceContainer = LightSurfaceContainer,
        surfaceContainerHigh = LightSurfaceHigh,
        surfaceContainerHighest = Color(0xFFCFD9E8),
        outline = Color(0xFF94A3B8),
        outlineVariant = Color(0xFFCBD5E1)
    )
}

@Composable
fun DualSyncTheme(
    themeMode: AppThemeMode = AppThemeMode.FROSTED_GLASS,
    customAccentHex: Long = 0xFF38BDF8L,
    content: @Composable () -> Unit
) {
    val accent = Color(customAccentHex.toULong() shl 32)
    val resolvedAccent = if (accent.alpha < 0.5f) AyoraCyan else Color(customAccentHex.toInt())

    val scheme = when (themeMode) {
        AppThemeMode.FROSTED_GLASS -> buildDarkSchemeWithAccent(
            accent = resolvedAccent,
            secondary = AmberSoundbar,
            bg = GraphiteBg,
            surface = GraphiteSurface,
            containerLow = Color(0xE0111622),
            container = Color(0xCC161C2B),
            containerHigh = Color(0xD91F273B),
            containerHighest = GraphiteSurfaceHighest,
            outline = GraphiteOutline,
            onBg = GraphiteOnBg,
            onVar = GraphiteOnSurfaceVar
        )
        AppThemeMode.AMOLED -> buildDarkSchemeWithAccent(
            accent = resolvedAccent,
            secondary = AmberSoundbar,
            bg = AmoledBg,
            surface = AmoledSurface,
            containerLow = AmoledSurface,
            container = AmoledSurfaceContainer,
            containerHigh = AmoledSurfaceHigh,
            containerHighest = Color(0xFF202432),
            outline = Color(0xFF2B3040),
            onBg = GraphiteOnBg,
            onVar = GraphiteOnSurfaceVar
        )
        AppThemeMode.STUDIO_LIGHT -> buildLightSchemeWithAccent(resolvedAccent)
        AppThemeMode.WARM_VINYL -> buildDarkSchemeWithAccent(
            accent = resolvedAccent,
            secondary = Color(0xFFF59E0B),
            bg = WarmVinylBg,
            surface = WarmVinylSurface,
            containerLow = WarmVinylSurface,
            container = WarmVinylContainer,
            containerHigh = WarmVinylHigh,
            containerHighest = WarmVinylHighest,
            outline = WarmVinylOutline,
            onBg = WarmVinylOnBg,
            onVar = WarmVinylOnSurfaceVar
        )
    }

    val tokens = AyoraThemeTokens(
        themeMode = themeMode,
        isDark = themeMode != AppThemeMode.STUDIO_LIGHT,
        isFrostedGlass = themeMode == AppThemeMode.FROSTED_GLASS,
        accent = scheme.primary,
        glassSurface = when (themeMode) {
            AppThemeMode.FROSTED_GLASS -> Color(0xB8141A27)
            AppThemeMode.AMOLED -> Color(0xE60B0D12)
            AppThemeMode.STUDIO_LIGHT -> Color(0xE6FFFFFF)
            AppThemeMode.WARM_VINYL -> Color(0xD9211812)
        },
        glassBorder = if (themeMode == AppThemeMode.STUDIO_LIGHT) {
            Color(0x1F0F172A)
        } else {
            StudioHairlineBorder
        }
    )

    CompositionLocalProvider(LocalAyoraThemeTokens provides tokens) {
        MaterialTheme(
            colorScheme = scheme,
            typography = DualSyncTypography,
            shapes = DualSyncShapes,
            content = content
        )
    }
}
