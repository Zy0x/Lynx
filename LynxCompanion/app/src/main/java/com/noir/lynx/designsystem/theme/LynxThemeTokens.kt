package com.noir.lynx.designsystem.theme

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun rememberFluidFlingBehavior(): FlingBehavior = ScrollableDefaults.flingBehavior()

// ============================================================
//  Material 3 Tonal — Calm, Low-Glare Dark Obsidian Design Tokens
// ============================================================

val BgDeepOled       = Color(0xFF0A0C10) // Deep Calm Obsidian
val BgSurfaceLowest  = Color(0xFF0D1016) // Surface Container Lowest
val BgSurfaceLow     = Color(0xFF11141C) // Surface Container Low
val BgHeroSurface    = Color(0xFF141822) // Surface Hero Container
val BgCard           = Color(0xFF161A25) // Surface Container (Soft Charcoal Slate)
val BgElevated       = Color(0xFF1E2331) // Surface Container High
val BgSurfaceHighest = Color(0xFF262D3F) // Surface Container Highest
val BgModalSheet     = Color(0xFF12151E) // Modal BottomSheet & Dialog Surface
val BgHeaderSticky   = Color(0xF50B0E14) // Pinned Sticky TopAppBar Backdrop
val BgGlassPill      = Color(0x12FFFFFF) // Gentle Frosted Pill Background

// Soft MD3 Tone-80 Tonal Accents (Zero Neon Glare)
val AccentCyan       = Color(0xFF64D8B4) // Soft Cyber Sage-Mint
val AccentCyanDim    = Color(0x1C64D8B4)
val AccentBlue       = Color(0xFF79B8FF) // Soft Sky Sapphire
val AccentBlueDim    = Color(0x1C79B8FF)
val AccentOrange     = Color(0xFFEBB46A) // Warm Pastel Amber
val AccentOrangeDim  = Color(0x1CEBB46A)
val AccentRed        = Color(0xFFEC7586) // Calm Semantic Crimson
val AccentRedDim     = Color(0x1CEC7586)
val AccentPurple     = Color(0xFFC29EFF) // Soft Lavender Amethyst
val AccentGreen      = Color(0xFF68CE9E) // Soft Sage Emerald
val AccentGreenDim   = Color(0x1C68CE9E)

// Strict Semantic Physical Status Roles
val SemanticSafe     = AccentGreen       // Cool temps, Optimal, Healthy
val SemanticWarn     = AccentOrange      // Warm temps, Moderation, Bypass Active
val SemanticDanger   = AccentRed         // Hot/Critical temps, Extreme Mode, Destructive

val TextPrimary      = Color(0xFFECEFF4) // Warm Soft Off-White (~13:1 contrast, low eye glare)
val TextSecondary    = Color(0xFFA0ACBF) // Gentle Slate Grey
val TextTertiary     = Color(0xFF8896AC) // Readable Metallic Slate (WCAG AA compliant)
val BorderSubtle     = Color(0x14FFFFFF) // Hairline 8% Border
val BorderGlass      = Color(0x1CFFFFFF) // Soft 11% Border

/**
 * Curated Material Design 3 dark tonal theme palette.
 * Each theme supplies harmonious low-glare Tone-80 primary/secondary/tertiary roles
 * plus subtly seed-tinted obsidian surface containers so switching themes shifts the
 * entire app atmosphere without causing visual glare or monotony.
 */
data class LynxMd3ThemeSpec(
    val key: String,
    val label: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val background: Color,
    val surfaceLowest: Color,
    val surfaceLow: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfaceHighest: Color
)

val LynxMd3Themes: List<LynxMd3ThemeSpec> = listOf(
    LynxMd3ThemeSpec(
        key = "cyan",
        label = "Cyan Cyber",
        primary = AccentCyan,               // Soft Cyber Sage-Mint
        secondary = Color(0xFF7CC4FF),      // Cool Glacier Sky
        tertiary = Color(0xFFB8A9FF),       // Soft Periwinkle Lavender
        background = Color(0xFF080C0E),
        surfaceLowest = Color(0xFF0B1013),
        surfaceLow = Color(0xFF0F1519),
        surfaceCard = Color(0xFF131B20),
        surfaceElevated = Color(0xFF1A242B),
        surfaceHighest = Color(0xFF222F38)
    ),
    LynxMd3ThemeSpec(
        key = "blue",
        label = "Sapphire Blue",
        primary = AccentBlue,               // Soft Sky Sapphire
        secondary = Color(0xFF72D6D0),      // Calm Seafoam Aqua
        tertiary = Color(0xFFD0B2FF),       // Gentle Violet
        background = Color(0xFF090B10),
        surfaceLowest = Color(0xFF0C0F16),
        surfaceLow = Color(0xFF10141E),
        surfaceCard = Color(0xFF141A26),
        surfaceElevated = Color(0xFF1C2334),
        surfaceHighest = Color(0xFF242D42)
    ),
    LynxMd3ThemeSpec(
        key = "purple",
        label = "Amethyst",
        primary = AccentPurple,             // Soft Lavender Amethyst
        secondary = Color(0xFF8EC5FF),      // Soft Periwinkle Blue
        tertiary = Color(0xFFF0B2CC),       // Muted Orchid Rose
        background = Color(0xFF0B0910),
        surfaceLowest = Color(0xFF0F0C16),
        surfaceLow = Color(0xFF14101D),
        surfaceCard = Color(0xFF181524),
        surfaceElevated = Color(0xFF211C31),
        surfaceHighest = Color(0xFF2B243F)
    ),
    LynxMd3ThemeSpec(
        key = "orange",
        label = "Amber Flame",
        primary = AccentOrange,             // Warm Pastel Amber
        secondary = Color(0xFF82C9BC),      // Warm Sage Teal
        tertiary = Color(0xFFE69A8D),       // Soft Terracotta Coral
        background = Color(0xFF0D0B09),
        surfaceLowest = Color(0xFF120F0C),
        surfaceLow = Color(0xFF17130F),
        surfaceCard = Color(0xFF1C1814),
        surfaceElevated = Color(0xFF26201B),
        surfaceHighest = Color(0xFF312922)
    ),
    LynxMd3ThemeSpec(
        key = "red",
        label = "Rose Crimson",
        primary = Color(0xFFF0A3B2),        // Soft Dusty Mauve-Rose (distinct from SemanticDanger)
        secondary = Color(0xFFCBB8F0),      // Soft Lavender Mauve
        tertiary = Color(0xFFEFC094),       // Warm Pastel Peach
        background = Color(0xFF0E090B),
        surfaceLowest = Color(0xFF120C0E),
        surfaceLow = Color(0xFF171013),
        surfaceCard = Color(0xFF1D1418),
        surfaceElevated = Color(0xFF271C21),
        surfaceHighest = Color(0xFF32242A)
    ),
    LynxMd3ThemeSpec(
        key = "green",
        label = "Emerald",
        primary = AccentGreen,              // Soft Sage Emerald
        secondary = Color(0xFF7AC9D8),      // Fresh Mineral Teal
        tertiary = Color(0xFFBBD47A),       // Soft Olive Moss
        background = Color(0xFF080C0A),
        surfaceLowest = Color(0xFF0B100E),
        surfaceLow = Color(0xFF0F1512),
        surfaceCard = Color(0xFF131C17),
        surfaceElevated = Color(0xFF1A2520),
        surfaceHighest = Color(0xFF223029)
    )
)

fun resolveMd3ThemeSpec(accentKey: String): LynxMd3ThemeSpec =
    LynxMd3Themes.firstOrNull { it.key == accentKey } ?: LynxMd3Themes.first()

data class LynxPresetOption(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)
