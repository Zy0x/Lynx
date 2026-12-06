package com.noir.lynx.service

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

// Core HUD Dark OLED Tactical Palette
internal val BgHud = Color(0xE60B0F17)
internal val BgHudSurface = Color(0x16FFFFFF)
internal val BorderHud = Color(0x4738BDF8)
internal val NeonCyan = Color(0xFF38BDF8)
internal val NeonMagenta = Color(0xFFC084FC)
internal val NeonGreen = Color(0xFF22E58A)
internal val NeonGold = Color(0xFFFBBF24)
internal val NeonOrange = Color(0xFFFB923C)
internal val NeonRed = Color(0xFFF87171)
internal val TextSlate = Color(0xFF94A3B8)
internal val TextMuted = Color(0x99FFFFFF)

internal val HudTabularMono = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

// Lynx Game Matrix Zen Palette (Calm OLED Dark & Cyber-Tactical Accents)
internal val MatrixBg = Color(0xF6090D15)
internal val MatrixCard = Color(0x55111924)
internal val MatrixCardBorder = Color(0x2838BDF8)
internal val MatrixAccent = Color(0xFF38BDF8)
internal val MatrixTextPrimary = Color(0xFFF1F5F9)
internal val MatrixTextSecondary = Color(0xFF94A3B8)
internal val MatrixTextMuted = Color(0xFF64748B)

// Backward compatibility tokens
internal val InfinixBg = MatrixBg
internal val InfinixCard = MatrixCard
internal val InfinixCardBorder = MatrixCardBorder
internal val InfinixAccent = MatrixAccent
internal val InfinixTextPrimary = MatrixTextPrimary
internal val InfinixTextSecondary = MatrixTextSecondary
internal val InfinixTextMuted = MatrixTextMuted
