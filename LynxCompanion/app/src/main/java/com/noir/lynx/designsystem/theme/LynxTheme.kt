package com.noir.lynx.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalLynxAccent = staticCompositionLocalOf { StaticAccentPurple }
val LocalLynxPalette = staticCompositionLocalOf { LynxMd3Palettes.first() }
val LocalLynxThemeDark = staticCompositionLocalOf { true }
val LocalLynxSnackbar = staticCompositionLocalOf<SnackbarHostState?> { null }

fun resolveAccentColor(
    accentKey: String,
    isDark: Boolean = true,
    customSeedHex: String = "#0061A4"
): Color {
    val palette = resolveMd3Palette(accentKey, customSeedHex)
    return if (isDark) palette.dark.primary else palette.light.primary
}

private const val NO_LIGATURE_FEATURES = "liga 0, dlig 0, calt 0"

val LynxTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = NO_LIGATURE_FEATURES
    )
)

val LynxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun LynxTheme(
    accentKey: String = "baseline-purple",
    isDark: Boolean = isSystemInDarkTheme(),
    customSeedHex: String = "#0061A4",
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable () -> Unit
) {
    val palette = resolveMd3Palette(accentKey, customSeedHex)
    val scheme = if (isDark) palette.dark else palette.light
    val semanticColors = if (isDark) LynxDarkSemanticColors else LynxLightSemanticColors
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            primaryContainer = scheme.primaryContainer,
            onPrimaryContainer = scheme.onPrimaryContainer,
            secondary = scheme.secondary,
            onSecondary = scheme.onSecondary,
            secondaryContainer = scheme.secondaryContainer,
            onSecondaryContainer = scheme.onSecondaryContainer,
            tertiary = scheme.tertiary,
            onTertiary = scheme.onTertiary,
            tertiaryContainer = scheme.tertiaryContainer,
            onTertiaryContainer = scheme.onTertiaryContainer,
            background = scheme.surface,
            onBackground = scheme.onSurface,
            surface = scheme.surface,
            onSurface = scheme.onSurface,
            surfaceVariant = scheme.surfaceContainerHigh,
            onSurfaceVariant = scheme.onSurfaceVariant,
            surfaceContainerLowest = scheme.surfaceContainerLowest,
            surfaceContainerLow = scheme.surfaceContainerLow,
            surfaceContainer = scheme.surfaceContainer,
            surfaceContainerHigh = scheme.surfaceContainerHigh,
            surfaceContainerHighest = scheme.surfaceContainerHighest,
            outline = scheme.outline,
            outlineVariant = scheme.outlineVariant,
            error = semanticColors.danger,
            onError = semanticColors.onDanger,
            errorContainer = semanticColors.dangerContainer,
            onErrorContainer = semanticColors.onDangerContainer
        )
    } else {
        lightColorScheme(
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            primaryContainer = scheme.primaryContainer,
            onPrimaryContainer = scheme.onPrimaryContainer,
            secondary = scheme.secondary,
            onSecondary = scheme.onSecondary,
            secondaryContainer = scheme.secondaryContainer,
            onSecondaryContainer = scheme.onSecondaryContainer,
            tertiary = scheme.tertiary,
            onTertiary = scheme.onTertiary,
            tertiaryContainer = scheme.tertiaryContainer,
            onTertiaryContainer = scheme.onTertiaryContainer,
            background = scheme.surface,
            onBackground = scheme.onSurface,
            surface = scheme.surface,
            onSurface = scheme.onSurface,
            surfaceVariant = scheme.surfaceContainerHigh,
            onSurfaceVariant = scheme.onSurfaceVariant,
            surfaceContainerLowest = scheme.surfaceContainerLowest,
            surfaceContainerLow = scheme.surfaceContainerLow,
            surfaceContainer = scheme.surfaceContainer,
            surfaceContainerHigh = scheme.surfaceContainerHigh,
            surfaceContainerHighest = scheme.surfaceContainerHighest,
            outline = scheme.outline,
            outlineVariant = scheme.outlineVariant,
            error = semanticColors.danger,
            onError = semanticColors.onDanger,
            errorContainer = semanticColors.dangerContainer,
            onErrorContainer = semanticColors.onDangerContainer
        )
    }

    val normalizedDensity = rememberLynxNormalizedDensity()

    CompositionLocalProvider(
        LocalDensity provides normalizedDensity,
        LocalLynxAccent provides scheme.primary,
        LocalLynxPalette provides palette,
        LocalLynxSemanticColors provides semanticColors,
        LocalLynxThemeDark provides isDark,
        LocalLynxSnackbar provides snackbarHostState
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LynxTypography,
            shapes = LynxShapes,
            content = content
        )
    }
}
