package com.noir.lynx.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalLynxAccent = staticCompositionLocalOf { AccentCyan }
val LocalLynxThemeSpec = staticCompositionLocalOf { LynxMd3Themes.first() }
val LocalLynxSnackbar = staticCompositionLocalOf<SnackbarHostState?> { null }

fun resolveAccentColor(accentKey: String): Color = resolveMd3ThemeSpec(accentKey).primary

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
    accentKey: String = "cyan",
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable () -> Unit
) {
    val themeSpec = resolveMd3ThemeSpec(accentKey)
    val primaryAccent = themeSpec.primary
    val darkColors = darkColorScheme(
        primary = themeSpec.primary,
        onPrimary = themeSpec.background,
        primaryContainer = themeSpec.primary.copy(alpha = 0.16f),
        onPrimaryContainer = themeSpec.primary,
        secondary = themeSpec.secondary,
        onSecondary = themeSpec.background,
        secondaryContainer = themeSpec.secondary.copy(alpha = 0.16f),
        onSecondaryContainer = themeSpec.secondary,
        tertiary = themeSpec.tertiary,
        onTertiary = themeSpec.background,
        tertiaryContainer = themeSpec.tertiary.copy(alpha = 0.16f),
        onTertiaryContainer = themeSpec.tertiary,
        background = themeSpec.background,
        onBackground = TextPrimary,
        surface = themeSpec.background,
        onSurface = TextPrimary,
        surfaceVariant = themeSpec.surfaceElevated,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = themeSpec.surfaceLowest,
        surfaceContainerLow = themeSpec.surfaceLow,
        surfaceContainer = themeSpec.surfaceCard,
        surfaceContainerHigh = themeSpec.surfaceElevated,
        surfaceContainerHighest = themeSpec.surfaceHighest,
        outline = BorderGlass,
        outlineVariant = BorderSubtle,
        error = SemanticDanger,
        onError = TextPrimary,
        errorContainer = SemanticDanger.copy(alpha = 0.16f),
        onErrorContainer = SemanticDanger
    )

    CompositionLocalProvider(
        LocalLynxAccent provides primaryAccent,
        LocalLynxThemeSpec provides themeSpec,
        LocalLynxSnackbar provides snackbarHostState
    ) {
        MaterialTheme(
            colorScheme = darkColors,
            typography = LynxTypography,
            shapes = LynxShapes,
            content = content
        )
    }
}
