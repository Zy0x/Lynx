package com.noir.lynx.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import kotlin.math.roundToInt

/**
 * AutomationGamingPowerGuardCard — Konfigurasi Pengaman Daya Gaming 2-Lapis di Otomasi Aplikasi.
 * - Lapis 1: Auto-Bypass Charging (langsung motherboard 5V sejuk, 0 mA baterai) bila hardware mendukung.
 * - Lapis 2: Auto-Limit Arus Gaming (Auto Adaptif 1500–1700 mA real-time atau Kustom Flat mA)
 *   mengambil alih otomatis saat Lapis 1 nonaktif atau tidak didukung hardware.
 */
@Composable
fun AutomationGamingPowerGuardCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val chg = uiState.state.charging
    val caps = uiState.chargingCapabilities

    LaunchedEffect(caps == null) {
        if (caps == null) {
            viewModel.refreshChargingCapabilities(forceRefresh = false)
        }
    }

    val hasHwBypass = caps?.hasDedicatedHwBypass == true
    val capsScanned = caps != null
    val autoBypassOn = chg.gameAutoBypassEnabled && (!capsScanned || hasHwBypass)
    val autoLimitOn = chg.gameAutoLimitEnabled
    val customMa = chg.gameLimitCurrentMa.coerceIn(0, 3000)
    val isManualFlat = customMa > 0

    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)
    val primaryAccent = colorScheme.primary
    val tertiaryAccent = colorScheme.tertiary

    val (pillLabel, pillColor) = when {
        autoBypassOn -> "Lapis 1: Bypass" to bypassAccent
        autoLimitOn && !isManualFlat -> "Lapis 2: Adaptif 1.5–1.7A" to SemanticSafe
        autoLimitOn && isManualFlat -> "Lapis 2: Flat ${customMa} mA" to tertiaryAccent
        else -> "Nonaktif" to colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row + Active Layer Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pillColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, pillColor.copy(alpha = 0.38f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (autoBypassOn) Icons.Default.Shield else Icons.Default.BatteryChargingFull,
                                contentDescription = null,
                                tint = pillColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Proteksi Daya Gaming (2 Lapis)",
                            color = colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Otomatis aktif saat game berjalan & charger terhubung",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = pillColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, pillColor.copy(alpha = 0.42f))
                ) {
                    Text(
                        text = pillLabel,
                        color = pillColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(4.dp))

            // Layer 1: Auto-Bypass Charging
            LynxSwitch(
                label = "Lapis 1: Auto-Bypass Charging",
                checked = chg.gameAutoBypassEnabled && (!capsScanned || hasHwBypass),
                enabled = !capsScanned || hasHwBypass,
                optimistic = false,
                subLabel = when {
                    !capsScanned -> "Memeriksa dukungan bypass perangkat keras..."
                    hasHwBypass -> "Alihkan daya langsung ke mesin (5V sejuk, 0 mA sel baterai) saat main game."
                    else -> "Perangkat ini tidak memiliki jalur Bypass hardware — Lapis 2 (Auto-Limit) otomatis mengambil alih."
                },
                onCheckedChange = { checked ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setGameAutoBypassEnabled(checked)
                }
            )

            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(vertical = 4.dp)
            )

            // Layer 2: Auto-Limit Arus Gaming
            LynxSwitch(
                label = "Lapis 2: Auto-Limit Arus Gaming",
                checked = autoLimitOn,
                optimistic = false,
                subLabel = if (autoBypassOn) {
                    "Cadangan otomatis bila Auto-Bypass dimatikan atau ditolak pengaman baterai sangat rendah."
                } else {
                    "Pengaman utama saat gaming — tahan pengisian sejuk & cegah baterai berkurang."
                },
                onCheckedChange = { checked ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setGameAutoLimitEnabled(checked)
                }
            )

            AnimatedVisibility(
                visible = autoLimitOn,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180))
            ) {
                var sliderMa by remember(customMa) {
                    mutableFloatStateOf(if (customMa > 0) customMa.toFloat() else 1600f)
                }
                var isSliding by remember { mutableStateOf(false) }

                LaunchedEffect(customMa) {
                    if (!isSliding && customMa > 0) {
                        sliderMa = customMa.toFloat()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Two-mode selector: Auto Adaptive (1500-1700mA) vs Custom Flat
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val adaptiveSelected = !isManualFlat
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (adaptiveSelected) SemanticSafe.copy(alpha = 0.16f) else BgSurfaceLowest,
                            border = BorderStroke(
                                if (adaptiveSelected) 1.dp else 0.7.dp,
                                if (adaptiveSelected) SemanticSafe.copy(alpha = 0.55f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setGameLimitCurrentMa(0)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    tint = if (adaptiveSelected) SemanticSafe else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = "Auto Adaptif",
                                        color = if (adaptiveSelected) SemanticSafe else colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "1500–1700 mA",
                                        color = colorScheme.onSurfaceVariant,
                                        fontSize = 10.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isManualFlat) tertiaryAccent.copy(alpha = 0.16f) else BgSurfaceLowest,
                            border = BorderStroke(
                                if (isManualFlat) 1.dp else 0.7.dp,
                                if (isManualFlat) tertiaryAccent.copy(alpha = 0.55f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val target = if (customMa > 0) customMa else 1600
                                    viewModel.setGameLimitCurrentMa(target)
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "Kustom Flat",
                                    color = if (isManualFlat) tertiaryAccent else colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (isManualFlat) "${customMa} mA Tetap" else "Atur Manual",
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 10.5.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (!isManualFlat) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Baseline 1600 mA (1.5–1.7A): naik bertahap jika baterai mulai terpakai (-mA) dan turun sejuk jika beban ringan atau suhu hangat.",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        LynxSlider(
                            label = "Batas Arus Flat Saat Gaming",
                            value = sliderMa,
                            enabled = true,
                            onValueChange = { raw ->
                                isSliding = true
                                sliderMa = ((raw / 100f).roundToInt() * 100).coerceIn(800, 3000).toFloat()
                            },
                            onValueChangeFinished = {
                                isSliding = false
                                val rounded = ((sliderMa / 100f).roundToInt() * 100).coerceIn(800, 3000)
                                viewModel.setGameLimitCurrentMa(rounded)
                            },
                            valueRange = 800f..3000f,
                            steps = 21,
                            displayValue = "${sliderMa.roundToInt()} mA",
                            formatDisplay = { v -> "${((v / 100f).roundToInt() * 100)} mA" },
                            accentColor = tertiaryAccent
                        )

                        val quickPresets = listOf(1200, 1500, 1700, 2000)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickPresets.forEach { preset ->
                                val selected = customMa == preset
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) tertiaryAccent.copy(alpha = 0.16f) else BgSurfaceLowest,
                                    border = BorderStroke(
                                        if (selected) 1.dp else 0.7.dp,
                                        if (selected) tertiaryAccent.copy(alpha = 0.55f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            sliderMa = preset.toFloat()
                                            viewModel.setGameLimitCurrentMa(preset)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text(
                                            text = "${preset} mA",
                                            color = if (selected) tertiaryAccent else colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
