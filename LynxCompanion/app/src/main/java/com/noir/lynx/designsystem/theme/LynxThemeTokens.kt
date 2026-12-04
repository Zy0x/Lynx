package com.noir.lynx.designsystem.theme

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun rememberFluidFlingBehavior(): FlingBehavior = ScrollableDefaults.flingBehavior()

// ============================================================
//  Material Design 3 — Light & Dark Palette Tokens (Reference Aligned)
// ============================================================

@Immutable
data class LynxMd3Scheme(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val surface: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color
)

@Immutable
data class LynxMd3Palette(
    val id: String,
    val name: String,
    val category: String,
    val seedHex: String,
    val light: LynxMd3Scheme,
    val dark: LynxMd3Scheme
) {
    val seed: Color get() = parseHexColorOrNull(seedHex) ?: light.primary
}

@Immutable
data class LynxSemanticColors(
    val safe: Color,
    val onSafe: Color,
    val safeContainer: Color,
    val onSafeContainer: Color,
    val warn: Color,
    val onWarn: Color,
    val warnContainer: Color,
    val onWarnContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val isDark: Boolean
)

val LynxLightSemanticColors = LynxSemanticColors(
    safe = Color(0xFF146C2E),
    onSafe = Color(0xFFFFFFFF),
    safeContainer = Color(0xFFC4EED0),
    onSafeContainer = Color(0xFF072711),
    warn = Color(0xFF9A5B00),
    onWarn = Color(0xFFFFFFFF),
    warnContainer = Color(0xFFFFDEAD),
    onWarnContainer = Color(0xFF2E1A00),
    danger = Color(0xFFB3261E),
    onDanger = Color(0xFFFFFFFF),
    dangerContainer = Color(0xFFF9DEDC),
    onDangerContainer = Color(0xFF410E0B),
    isDark = false
)

val LynxDarkSemanticColors = LynxSemanticColors(
    safe = Color(0xFF7DDA9B),
    onSafe = Color(0xFF00391C),
    safeContainer = Color(0xFF00522B),
    onSafeContainer = Color(0xFF99F7B5),
    warn = Color(0xFFF9BD48),
    onWarn = Color(0xFF422C00),
    warnContainer = Color(0xFF5F4100),
    onWarnContainer = Color(0xFFFFDEAA),
    danger = Color(0xFFF2B8B5),
    onDanger = Color(0xFF601410),
    dangerContainer = Color(0xFF8C1D18),
    onDangerContainer = Color(0xFFF9DEDC),
    isDark = true
)

val LocalLynxSemanticColors = staticCompositionLocalOf { LynxDarkSemanticColors }

// ── 8 Popular Material Design 3 Palettes (Exact Light & Dark Values) ─────────

val LynxMd3Palettes: List<LynxMd3Palette> = listOf(
    LynxMd3Palette(
        id = "baseline-purple",
        name = "Baseline Purple",
        category = "Default Material 3",
        seedHex = "#6750A4",
        light = LynxMd3Scheme(
            primary = Color(0xFF6750A4), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF21005D),
            secondary = Color(0xFF625B71), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE8DEF8), onSecondaryContainer = Color(0xFF1D192B),
            tertiary = Color(0xFF7D5260), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFD8E4), onTertiaryContainer = Color(0xFF31111D),
            surface = Color(0xFFFEF7FF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F2FA),
            surfaceContainer = Color(0xFFF3EDF7),
            surfaceContainerHigh = Color(0xFFECE6F0),
            surfaceContainerHighest = Color(0xFFE6E0E9),
            onSurface = Color(0xFF1D1B20), onSurfaceVariant = Color(0xFF49454F),
            outline = Color(0xFF79747E), outlineVariant = Color(0xFFCAC4D0)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72),
            primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
            secondary = Color(0xFFCCC2DC), onSecondary = Color(0xFF332D41),
            secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
            tertiary = Color(0xFFEFB8C8), onTertiary = Color(0xFF492532),
            tertiaryContainer = Color(0xFF633B48), onTertiaryContainer = Color(0xFFFFD8E4),
            surface = Color(0xFF141218),
            surfaceContainerLowest = Color(0xFF0F0D13),
            surfaceContainerLow = Color(0xFF1D1B20),
            surfaceContainer = Color(0xFF211F26),
            surfaceContainerHigh = Color(0xFF2B2930),
            surfaceContainerHighest = Color(0xFF36343B),
            onSurface = Color(0xFFE6E0E9), onSurfaceVariant = Color(0xFFCAC4D0),
            outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F)
        )
    ),
    LynxMd3Palette(
        id = "ocean-blue",
        name = "Ocean Blue",
        category = "Enterprise & Fintech",
        seedHex = "#0061A4",
        light = LynxMd3Scheme(
            primary = Color(0xFF0061A4), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD1E4FF), onPrimaryContainer = Color(0xFF001D36),
            secondary = Color(0xFF535F70), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD7E3F7), onSecondaryContainer = Color(0xFF101C2B),
            tertiary = Color(0xFF6B5778), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFF2DAFF), onTertiaryContainer = Color(0xFF251431),
            surface = Color(0xFFFDFCFF),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF4F7FC),
            surfaceContainer = Color(0xFFF0F4FA),
            surfaceContainerHigh = Color(0xFFE6ECF5),
            surfaceContainerHighest = Color(0xFFDFE5EE),
            onSurface = Color(0xFF1A1C1E), onSurfaceVariant = Color(0xFF43474E),
            outline = Color(0xFF73777F), outlineVariant = Color(0xFFC3C7CF)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFF9ECAFF), onPrimary = Color(0xFF003258),
            primaryContainer = Color(0xFF00497D), onPrimaryContainer = Color(0xFFD1E4FF),
            secondary = Color(0xFFBBC7DB), onSecondary = Color(0xFF253140),
            secondaryContainer = Color(0xFF3B4858), onSecondaryContainer = Color(0xFFD7E3F7),
            tertiary = Color(0xFFD6BEE4), onTertiary = Color(0xFF3B2948),
            tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF2DAFF),
            surface = Color(0xFF111318),
            surfaceContainerLowest = Color(0xFF0C0E13),
            surfaceContainerLow = Color(0xFF181B20),
            surfaceContainer = Color(0xFF1D2024),
            surfaceContainerHigh = Color(0xFF282A2F),
            surfaceContainerHighest = Color(0xFF33353A),
            onSurface = Color(0xFFE2E2E9), onSurfaceVariant = Color(0xFFC3C7CF),
            outline = Color(0xFF8D9199), outlineVariant = Color(0xFF43474E)
        )
    ),
    LynxMd3Palette(
        id = "forest-emerald",
        name = "Forest Emerald",
        category = "Kesehatan & Finansial",
        seedHex = "#006D3B",
        light = LynxMd3Scheme(
            primary = Color(0xFF006D3B), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF99F7B5), onPrimaryContainer = Color(0xFF00210E),
            secondary = Color(0xFF4F6353), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD2E8D4), onSecondaryContainer = Color(0xFF0D1F13),
            tertiary = Color(0xFF3A646F), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFBEEAF6), onTertiaryContainer = Color(0xFF001F26),
            surface = Color(0xFFFBFDF8),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF3F8F2),
            surfaceContainer = Color(0xFFEFF5EE),
            surfaceContainerHigh = Color(0xFFE5ECE4),
            surfaceContainerHighest = Color(0xFFDDE5DC),
            onSurface = Color(0xFF191C19), onSurfaceVariant = Color(0xFF414941),
            outline = Color(0xFF717971), outlineVariant = Color(0xFFC1C9BF)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFF7DDA9B), onPrimary = Color(0xFF00391C),
            primaryContainer = Color(0xFF00522B), onPrimaryContainer = Color(0xFF99F7B5),
            secondary = Color(0xFFB6CCB8), onSecondary = Color(0xFF223526),
            secondaryContainer = Color(0xFF384B3C), onSecondaryContainer = Color(0xFFD2E8D4),
            tertiary = Color(0xFFA2CED9), onTertiary = Color(0xFF023640),
            tertiaryContainer = Color(0xFF214C57), onTertiaryContainer = Color(0xFFBEEAF6),
            surface = Color(0xFF101511),
            surfaceContainerLowest = Color(0xFF0B100C),
            surfaceContainerLow = Color(0xFF171C18),
            surfaceContainer = Color(0xFF1C211D),
            surfaceContainerHigh = Color(0xFF262B27),
            surfaceContainerHighest = Color(0xFF313632),
            onSurface = Color(0xFFE0E4DD), onSurfaceVariant = Color(0xFFC1C9BF),
            outline = Color(0xFF8B938A), outlineVariant = Color(0xFF414941)
        )
    ),
    LynxMd3Palette(
        id = "terracotta-sunset",
        name = "Terracotta Sunset",
        category = "Kuliner & E-Commerce",
        seedHex = "#9C4124",
        light = LynxMd3Scheme(
            primary = Color(0xFF9C4124), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFDBD0), onPrimaryContainer = Color(0xFF3A0B00),
            secondary = Color(0xFF77574D), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFFDBD0), onSecondaryContainer = Color(0xFF2C150E),
            tertiary = Color(0xFF6B5D2F), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFF5E1A7), onTertiaryContainer = Color(0xFF231B00),
            surface = Color(0xFFFFF8F6),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFDF2EE),
            surfaceContainer = Color(0xFFFCEEE9),
            surfaceContainerHigh = Color(0xFFF4E4DE),
            surfaceContainerHighest = Color(0xFFEDDCD6),
            onSurface = Color(0xFF231917), onSurfaceVariant = Color(0xFF53433F),
            outline = Color(0xFF85736E), outlineVariant = Color(0xFFD8C2BC)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFFFFB59E), onPrimary = Color(0xFF5C1903),
            primaryContainer = Color(0xFF7D2B10), onPrimaryContainer = Color(0xFFFFDBD0),
            secondary = Color(0xFFE7BDB1), onSecondary = Color(0xFF442A22),
            secondaryContainer = Color(0xFF5D4037), onSecondaryContainer = Color(0xFFFFDBD0),
            tertiary = Color(0xFFD8C58D), onTertiary = Color(0xFF3B2F05),
            tertiaryContainer = Color(0xFF524619), onTertiaryContainer = Color(0xFFF5E1A7),
            surface = Color(0xFF1A110F),
            surfaceContainerLowest = Color(0xFF140C0A),
            surfaceContainerLow = Color(0xFF221815),
            surfaceContainer = Color(0xFF271D1A),
            surfaceContainerHigh = Color(0xFF322825),
            surfaceContainerHighest = Color(0xFF3D322F),
            onSurface = Color(0xFFF1DFDA), onSurfaceVariant = Color(0xFFD8C2BC),
            outline = Color(0xFFA08C87), outlineVariant = Color(0xFF53433F)
        )
    ),
    LynxMd3Palette(
        id = "deep-teal",
        name = "Deep Teal",
        category = "Teknologi & Smart Home",
        seedHex = "#006A6A",
        light = LynxMd3Scheme(
            primary = Color(0xFF006A6A), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF6FF7F6), onPrimaryContainer = Color(0xFF002020),
            secondary = Color(0xFF4A6363), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFCCE8E7), onSecondaryContainer = Color(0xFF051F1F),
            tertiary = Color(0xFF4B607C), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFD3E4FF), onTertiaryContainer = Color(0xFF041C35),
            surface = Color(0xFFFAFDFC),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F8F7),
            surfaceContainer = Color(0xFFEEF5F4),
            surfaceContainerHigh = Color(0xFFE3ECEB),
            surfaceContainerHighest = Color(0xFFDCE5E4),
            onSurface = Color(0xFF191C1C), onSurfaceVariant = Color(0xFF3F4948),
            outline = Color(0xFF6F7979), outlineVariant = Color(0xFFBEC9C8)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFF4CDADA), onPrimary = Color(0xFF003737),
            primaryContainer = Color(0xFF004F4F), onPrimaryContainer = Color(0xFF6FF7F6),
            secondary = Color(0xFFB0CCCB), onSecondary = Color(0xFF1B3534),
            secondaryContainer = Color(0xFF324B4B), onSecondaryContainer = Color(0xFFCCE8E7),
            tertiary = Color(0xFFB3C8E8), onTertiary = Color(0xFF1C314B),
            tertiaryContainer = Color(0xFF334863), onTertiaryContainer = Color(0xFFD3E4FF),
            surface = Color(0xFF0E1515),
            surfaceContainerLowest = Color(0xFF091010),
            surfaceContainerLow = Color(0xFF161D1D),
            surfaceContainer = Color(0xFF1B2121),
            surfaceContainerHigh = Color(0xFF252B2B),
            surfaceContainerHighest = Color(0xFF303636),
            onSurface = Color(0xFFDDE4E3), onSurfaceVariant = Color(0xFFBEC9C8),
            outline = Color(0xFF899392), outlineVariant = Color(0xFF3F4948)
        )
    ),
    LynxMd3Palette(
        id = "rose-berry",
        name = "Rose Berry",
        category = "Lifestyle & Sosial Media",
        seedHex = "#984061",
        light = LynxMd3Scheme(
            primary = Color(0xFF984061), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFD9E2), onPrimaryContainer = Color(0xFF3E001D),
            secondary = Color(0xFF74565F), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFFD9E2), onSecondaryContainer = Color(0xFF2B151C),
            tertiary = Color(0xFF7C5635), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFDCC1), onTertiaryContainer = Color(0xFF2E1500),
            surface = Color(0xFFFFF8F8),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFDF2F4),
            surfaceContainer = Color(0xFFFBEFF1),
            surfaceContainerHigh = Color(0xFFF3E4E7),
            surfaceContainerHighest = Color(0xFFECDCE0),
            onSurface = Color(0xFF22191C), onSurfaceVariant = Color(0xFF514347),
            outline = Color(0xFF847377), outlineVariant = Color(0xFFD5C2C6)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFFFFB0C8), onPrimary = Color(0xFF5E1133),
            primaryContainer = Color(0xFF7B2949), onPrimaryContainer = Color(0xFFFFD9E2),
            secondary = Color(0xFFE3BDC6), onSecondary = Color(0xFF422931),
            secondaryContainer = Color(0xFF5B3F47), onSecondaryContainer = Color(0xFFFFD9E2),
            tertiary = Color(0xFFEFBD94), onTertiary = Color(0xFF48290C),
            tertiaryContainer = Color(0xFF623F20), onTertiaryContainer = Color(0xFFFFDCC1),
            surface = Color(0xFF191113),
            surfaceContainerLowest = Color(0xFF130C0E),
            surfaceContainerLow = Color(0xFF21181B),
            surfaceContainer = Color(0xFF261D20),
            surfaceContainerHigh = Color(0xFF31282B),
            surfaceContainerHighest = Color(0xFF3C3336),
            onSurface = Color(0xFFEFDFE2), onSurfaceVariant = Color(0xFFD5C2C6),
            outline = Color(0xFF9E8C90), outlineVariant = Color(0xFF514347)
        )
    ),
    LynxMd3Palette(
        id = "warm-amber",
        name = "Warm Amber",
        category = "Edukasi & Catatan",
        seedHex = "#7D5700",
        light = LynxMd3Scheme(
            primary = Color(0xFF7D5700), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFDEAA), onPrimaryContainer = Color(0xFF271900),
            secondary = Color(0xFF6D5C3F), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF7DFBB), onSecondaryContainer = Color(0xFF251A04),
            tertiary = Color(0xFF4E6543), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFD0EBC0), onTertiaryContainer = Color(0xFF0C2006),
            surface = Color(0xFFFFF8F3),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFBF3EA),
            surfaceContainer = Color(0xFFF9F0E6),
            surfaceContainerHigh = Color(0xFFF0E6DB),
            surfaceContainerHighest = Color(0xFFE8DED2),
            onSurface = Color(0xFF201B13), onSurfaceVariant = Color(0xFF4E4639),
            outline = Color(0xFF817567), outlineVariant = Color(0xFFD2C5B4)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFFF9BD48), onPrimary = Color(0xFF422C00),
            primaryContainer = Color(0xFF5F4100), onPrimaryContainer = Color(0xFFFFDEAA),
            secondary = Color(0xFFDAC3A0), onSecondary = Color(0xFF3C2E15),
            secondaryContainer = Color(0xFF54452A), onSecondaryContainer = Color(0xFFF7DFBB),
            tertiary = Color(0xFFB4CFA5), onTertiary = Color(0xFF213619),
            tertiaryContainer = Color(0xFF374D2E), onTertiaryContainer = Color(0xFFD0EBC0),
            surface = Color(0xFF17130C),
            surfaceContainerLowest = Color(0xFF110E08),
            surfaceContainerLow = Color(0xFF1F1A12),
            surfaceContainer = Color(0xFF241F17),
            surfaceContainerHigh = Color(0xFF2E2921),
            surfaceContainerHighest = Color(0xFF39342B),
            onSurface = Color(0xFFECE1D4), onSurfaceVariant = Color(0xFFD2C5B4),
            outline = Color(0xFF9B8F80), outlineVariant = Color(0xFF4E4639)
        )
    ),
    LynxMd3Palette(
        id = "monochrome-slate",
        name = "Monochrome Slate",
        category = "Minimalis & Editorial",
        seedHex = "#2F3133",
        light = LynxMd3Scheme(
            primary = Color(0xFF2F3133), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE2E2E5), onPrimaryContainer = Color(0xFF1A1C1E),
            secondary = Color(0xFF5D5E61), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE2E2E6), onSecondaryContainer = Color(0xFF1A1C1E),
            tertiary = Color(0xFF475D6E), onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFCAE6FA), onTertiaryContainer = Color(0xFF011E2D),
            surface = Color(0xFFFAFAFA),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF4F4F5),
            surfaceContainer = Color(0xFFEFEFEF),
            surfaceContainerHigh = Color(0xFFE6E6E8),
            surfaceContainerHighest = Color(0xFFDDDDDF),
            onSurface = Color(0xFF1B1B1D), onSurfaceVariant = Color(0xFF46474A),
            outline = Color(0xFF75777A), outlineVariant = Color(0xFFC6C6CA)
        ),
        dark = LynxMd3Scheme(
            primary = Color(0xFFE2E2E5), onPrimary = Color(0xFF1A1C1E),
            primaryContainer = Color(0xFF45474A), onPrimaryContainer = Color(0xFFE2E2E5),
            secondary = Color(0xFFC6C6CA), onSecondary = Color(0xFF2E3033),
            secondaryContainer = Color(0xFF45474A), onSecondaryContainer = Color(0xFFE2E2E6),
            tertiary = Color(0xFFAECADD), onTertiary = Color(0xFF173344),
            tertiaryContainer = Color(0xFF2F4555), onTertiaryContainer = Color(0xFFCAE6FA),
            surface = Color(0xFF121314),
            surfaceContainerLowest = Color(0xFF0D0E0F),
            surfaceContainerLow = Color(0xFF191B1D),
            surfaceContainer = Color(0xFF1E2022),
            surfaceContainerHigh = Color(0xFF282A2D),
            surfaceContainerHighest = Color(0xFF333538),
            onSurface = Color(0xFFE3E2E6), onSurfaceVariant = Color(0xFFC6C6CA),
            outline = Color(0xFF8F9194), outlineVariant = Color(0xFF46474A)
        )
    )
)

// ── Dynamic Custom Seed Palette Generator (Ported from Reference) ───────────

fun normalizeSeedHex(raw: String): String {
    val cleaned = raw.trim().removePrefix("#").uppercase()
    if (cleaned.length != 6 || !cleaned.all { it in '0'..'9' || it in 'A'..'F' }) {
        return "#0061A4"
    }
    return "#$cleaned"
}

fun parseHexColorOrNull(raw: String): Color? {
    val cleaned = raw.trim().removePrefix("#")
    if (cleaned.length != 6 || !cleaned.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) return null
    val rgb = cleaned.toLongOrNull(16) ?: return null
    return Color((0xFF000000L or rgb).toInt())
}

private fun colorLuminance(color: Color): Double {
    fun linear(v: Float): Double = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}

fun contrastRatio(a: Color, b: Color): Double {
    val la = colorLuminance(a)
    val lb = colorLuminance(b)
    val hi = max(la, lb)
    val lo = min(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

fun colorToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxVal = max(r, max(g, b))
    val minVal = min(r, min(g, b))
    val l = (maxVal + minVal) / 2f
    var h = 0f
    var s = 0f
    if (maxVal != minVal) {
        val d = maxVal - minVal
        s = if (l > 0.5f) d / (2f - maxVal - minVal) else d / (maxVal + minVal)
        h = when (maxVal) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h /= 6f
    }
    return floatArrayOf(
        (h * 360f).coerceIn(0f, 360f),
        (s * 100f).coerceIn(0f, 100f),
        (l * 100f).coerceIn(0f, 100f)
    )
}

fun hslToColor(hDeg: Float, sPct: Float, lPct: Float): Color {
    val sat = sPct.coerceIn(0f, 100f) / 100f
    val lig = lPct.coerceIn(0f, 100f) / 100f
    val hue = ((hDeg % 360f) + 360f) % 360f
    val c = (1f - abs(2f * lig - 1f)) * sat
    val x = c * (1f - abs(((hue / 60f) % 2f) - 1f))
    val m = lig - c / 2f
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r + m).coerceIn(0f, 1f),
        green = (g + m).coerceIn(0f, 1f),
        blue = (b + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}

fun colorToHex(color: Color): String {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    return String.format(java.util.Locale.US, "#%02X%02X%02X", r, g, b)
}

fun generateCustomM3Palette(rawSeedHex: String): LynxMd3Palette {
    val normalized = normalizeSeedHex(rawSeedHex)
    val seedColor = parseHexColorOrNull(normalized) ?: Color(0xFF0061A4)
    val hsl = colorToHsl(seedColor)
    val h = hsl[0]
    val s = hsl[1]

    val pSat = max(s, 35f)
    val secSat = s.times(0.32f).roundToInt().coerceIn(10, 28).toFloat()
    val terHue = (h + 55f) % 360f
    val terSat = s.times(0.45f).roundToInt().coerceIn(18, 42).toFloat()
    val neutSat = min((s * 0.10f).roundToInt().toFloat(), 8f)

    val lightPrimary = hslToColor(h, pSat, 36f)
    val darkPrimary = hslToColor(h, min(pSat + 10f, 92f), 78f)

    val lightSurface = hslToColor(h, neutSat, 99f)
    val darkSurface = hslToColor(h, neutSat + 2f, 8f)

    return LynxMd3Palette(
        id = "custom",
        name = "Custom ($normalized)",
        category = "Custom Seed Generator",
        seedHex = normalized,
        light = LynxMd3Scheme(
            primary = lightPrimary,
            onPrimary = if (contrastRatio(lightPrimary, Color.White) >= 4.5) Color.White else Color(0xFF121212),
            primaryContainer = hslToColor(h, min(pSat + 15f, 95f), 90f),
            onPrimaryContainer = hslToColor(h, min(pSat + 10f, 90f), 14f),
            secondary = hslToColor(h, secSat, 40f),
            onSecondary = Color.White,
            secondaryContainer = hslToColor(h, secSat + 8f, 90f),
            onSecondaryContainer = hslToColor(h, secSat + 10f, 14f),
            tertiary = hslToColor(terHue, terSat, 38f),
            onTertiary = Color.White,
            tertiaryContainer = hslToColor(terHue, terSat + 12f, 90f),
            onTertiaryContainer = hslToColor(terHue, terSat + 10f, 14f),
            surface = lightSurface,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hslToColor(h, neutSat + 2f, 96f),
            surfaceContainer = hslToColor(h, neutSat + 3f, 94f),
            surfaceContainerHigh = hslToColor(h, neutSat + 4f, 90f),
            surfaceContainerHighest = hslToColor(h, neutSat + 4f, 87f),
            onSurface = hslToColor(h, neutSat, 11f),
            onSurfaceVariant = hslToColor(h, neutSat + 2f, 30f),
            outline = hslToColor(h, neutSat + 2f, 48f),
            outlineVariant = hslToColor(h, neutSat + 3f, 79f)
        ),
        dark = LynxMd3Scheme(
            primary = darkPrimary,
            onPrimary = hslToColor(h, pSat, 18f),
            primaryContainer = hslToColor(h, pSat, 28f),
            onPrimaryContainer = hslToColor(h, min(pSat + 15f, 95f), 90f),
            secondary = hslToColor(h, secSat + 6f, 78f),
            onSecondary = hslToColor(h, secSat + 6f, 20f),
            secondaryContainer = hslToColor(h, secSat + 4f, 30f),
            onSecondaryContainer = hslToColor(h, secSat + 8f, 90f),
            tertiary = hslToColor(terHue, terSat + 10f, 78f),
            onTertiary = hslToColor(terHue, terSat + 5f, 20f),
            tertiaryContainer = hslToColor(terHue, terSat + 5f, 30f),
            onTertiaryContainer = hslToColor(terHue, terSat + 12f, 90f),
            surface = darkSurface,
            surfaceContainerLowest = lerp(Color.Black, darkSurface, 0.55f),
            surfaceContainerLow = hslToColor(h, neutSat + 2.5f, 11f),
            surfaceContainer = hslToColor(h, neutSat + 3f, 13f),
            surfaceContainerHigh = hslToColor(h, neutSat + 4f, 17f),
            surfaceContainerHighest = hslToColor(h, neutSat + 4f, 21f),
            onSurface = hslToColor(h, neutSat + 2f, 90f),
            onSurfaceVariant = hslToColor(h, neutSat + 3f, 78f),
            outline = hslToColor(h, neutSat + 2f, 58f),
            outlineVariant = hslToColor(h, neutSat + 3f, 30f)
        )
    )
}

fun normalizePaletteKey(rawKey: String?): String = when (rawKey?.trim()?.lowercase()) {
    "cyan", "deep-teal" -> "deep-teal"
    "blue", "ocean-blue" -> "ocean-blue"
    "purple", "baseline-purple" -> "baseline-purple"
    "orange", "terracotta-sunset" -> "terracotta-sunset"
    "red", "rose-berry" -> "rose-berry"
    "green", "forest-emerald" -> "forest-emerald"
    "warm-amber" -> "warm-amber"
    "monochrome-slate" -> "monochrome-slate"
    "custom" -> "custom"
    else -> "baseline-purple"
}

fun resolveMd3Palette(key: String, customSeedHex: String = "#0061A4"): LynxMd3Palette {
    val norm = normalizePaletteKey(key)
    if (norm == "custom") return generateCustomM3Palette(customSeedHex)
    return LynxMd3Palettes.firstOrNull { it.id == norm } ?: LynxMd3Palettes.first()
}

// ── Static Non-Composable Constants (for enums, HUD/service fallbacks) ───────

val StaticAccentCyan   = Color(0xFF4CDADA)
val StaticAccentBlue   = Color(0xFF9ECAFF)
val StaticAccentOrange = Color(0xFFF9BD48)
val StaticAccentRed    = Color(0xFFF2B8B5)
val StaticAccentPurple = Color(0xFFD0BCFF)
val StaticAccentGreen  = Color(0xFF7DDA9B)

val AccentCyan         = StaticAccentCyan
val AccentBlue         = StaticAccentBlue
val AccentPurple       = StaticAccentPurple

// ── Dynamic Theme-Aware Composable Token Aliases (Auto Light & Dark!) ──────

val BgDeepOled: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface

val BgSurfaceLowest: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLowest

val BgSurfaceLow: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow

val BgHeroSurface: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow

val BgCard: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer

val BgElevated: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh

val BgSurfaceHighest: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHighest

val BgModalSheet: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow

val BgHeaderSticky: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)

val BgGlassPill: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)

val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface

val TextSecondary: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant

val TextTertiary: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)

val BorderSubtle: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant

val BorderGlass: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

val SemanticSafe: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.safe

val SemanticWarn: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.warn

val SemanticDanger: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error

val AccentGreen: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.safe

val AccentGreenDim: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.safeContainer

val AccentOrange: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.warn

val AccentOrangeDim: Color
    @Composable @ReadOnlyComposable get() = LocalLynxSemanticColors.current.warnContainer

val AccentRed: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error

val AccentRedDim: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.errorContainer

data class LynxPresetOption(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)
