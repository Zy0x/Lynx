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
val AccentRed        = Color(0xFFEA7D8E) // Calm Rose Crimson
val AccentRedDim     = Color(0x1CEA7D8E)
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

data class LynxPresetOption(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
)
