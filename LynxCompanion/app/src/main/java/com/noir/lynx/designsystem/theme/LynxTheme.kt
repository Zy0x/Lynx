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
val LocalLynxSnackbar = staticCompositionLocalOf<SnackbarHostState?> { null }

fun resolveAccentColor(accentKey: String): Color = when (accentKey) {
    "blue" -> AccentBlue
    "purple" -> AccentPurple
    "orange" -> AccentOrange
    "red" -> AccentRed
    "green" -> AccentGreen
    else -> AccentCyan
}

val LynxTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium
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
    val primaryAccent = resolveAccentColor(accentKey)
    val darkColors = darkColorScheme(
        primary = primaryAccent,
        onPrimary = BgDeepOled,
        primaryContainer = primaryAccent.copy(alpha = 0.16f),
        onPrimaryContainer = primaryAccent,
        secondary = AccentBlue,
        onSecondary = BgDeepOled,
        secondaryContainer = AccentBlue.copy(alpha = 0.16f),
        onSecondaryContainer = AccentBlue,
        tertiary = AccentPurple,
        onTertiary = TextPrimary,
        tertiaryContainer = AccentPurple.copy(alpha = 0.16f),
        onTertiaryContainer = AccentPurple,
        background = BgDeepOled,
        onBackground = TextPrimary,
        surface = BgDeepOled,
        onSurface = TextPrimary,
        surfaceVariant = BgElevated,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = BgSurfaceLowest,
        surfaceContainerLow = BgSurfaceLow,
        surfaceContainer = BgCard,
        surfaceContainerHigh = BgElevated,
        surfaceContainerHighest = BgSurfaceHighest,
        outline = BorderGlass,
        outlineVariant = BorderSubtle,
        error = AccentRed,
        onError = TextPrimary,
        errorContainer = AccentRed.copy(alpha = 0.16f),
        onErrorContainer = AccentRed
    )

    CompositionLocalProvider(
        LocalLynxAccent provides primaryAccent,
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
