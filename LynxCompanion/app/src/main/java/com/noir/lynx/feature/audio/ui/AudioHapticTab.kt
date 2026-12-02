package com.noir.lynx.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshHapticControl
import com.noir.lynx.ui.setHapticStrength
import com.noir.lynx.ui.setHapticVbatComp
import com.noir.lynx.ui.testHapticPulse
import kotlin.math.roundToInt

/**
 * Tab 3: Universal Haptic & Vibrator Strength Control
 * Auto-detects Sol-HapticControl, Qualcomm QTI vmax_mv / vtg_level, Awinic LRA gain,
 * Samsung intensity, and generic LED vibrator sysfs backends.
 */
@Composable
fun AudioHapticTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val hapticInfo = uiState.hapticControl
    val uiHaptic = LocalHapticFeedback.current

    var sliderPct by remember(hapticInfo.strengthPct, hapticInfo.maxStrengthPct) {
        mutableFloatStateOf(hapticInfo.strengthPct.coerceIn(0, hapticInfo.maxStrengthPct).toFloat())
    }

    val currentPct = sliderPct.roundToInt()
    val isBoosted = currentPct > 100
    val accent = when {
        currentPct == 0 -> TextSecondary
        isBoosted -> AccentOrange
        else -> AccentCyan
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1. Hardware Telemetry & Driver Hero Card
        LynxCard(
            title = "Universal Haptic & Vibrator",
            subtitle = if (hapticInfo.isSupported) hapticInfo.driverLabel else "Driver tidak terdeteksi",
            icon = Icons.Default.Vibration,
            accentColor = accent,
            action = {
                IconButton(
                    onClick = {
                        uiHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.refreshHapticControl()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Segarkan status haptic"),
                        tint = AccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hapticInfo.isSupported) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HapticTelemetryChip(
                            label = "KEKUATAN",
                            value = "$currentPct%",
                            valueColor = accent,
                            modifier = Modifier.weight(1f)
                        )
                        if (hapticInfo.vmaxMv > 0) {
                            HapticTelemetryChip(
                                label = "VMAX",
                                value = "${hapticInfo.vmaxMv} mV",
                                valueColor = AccentGreen,
                                modifier = Modifier.weight(1f)
                            )
                        } else if (hapticInfo.gainHex.isNotEmpty()) {
                            HapticTelemetryChip(
                                label = "GAIN REG",
                                value = hapticInfo.gainHex,
                                valueColor = AccentGreen,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (hapticInfo.resonantF0Label.isNotEmpty()) {
                            HapticTelemetryChip(
                                label = "LRA F0",
                                value = hapticInfo.resonantF0Label,
                                valueColor = AccentPurple,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF0C1018),
                        border = BorderStroke(0.5.dp, Color(0x18FFFFFF)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = hapticInfo.sysfsPath,
                                color = TextSecondary.copy(alpha = 0.8f),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (hapticInfo.gainHex.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = hapticInfo.gainHex,
                                    color = AccentCyan,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AccentOrange.copy(alpha = 0.10f),
                        border = BorderStroke(0.6.dp, AccentOrange.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = hapticInfo.unsupportedReason,
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        if (hapticInfo.isSupported) {
            // 2. Main Strength Slider & 1-Tap Presets Card
            LynxCard(
                title = "Intensitas Motor Getar",
                icon = Icons.Default.Tune,
                accentColor = accent
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hapticInfo.maxStrengthPct > 100)
                                    "0–100% standar pabrik • 101–${hapticInfo.maxStrengthPct}% boost aman LRA"
                                else
                                    "Skala linear 0–100% sesuai kapasitas driver kernel",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, accent.copy(alpha = 0.40f))
                        ) {
                            Text(
                                text = if (isBoosted) "$currentPct% BOOST" else "$currentPct%",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Slider(
                        value = sliderPct,
                        onValueChange = { sliderPct = it },
                        onValueChangeFinished = {
                            val target = sliderPct.roundToInt().coerceIn(0, hapticInfo.maxStrengthPct)
                            viewModel.setHapticStrength(target, hapticInfo.applyOnBoot, pulseFeedback = true)
                        },
                        valueRange = 0f..hapticInfo.maxStrengthPct.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color(0xFF252D3F)
                        )
                    )

                    // Quick 1-Tap Presets (>= 48dp touch height)
                    val presets = buildList {
                        add("Off" to 0)
                        add("Halus" to 40)
                        add("Normal" to 75)
                        add("Penuh" to 100)
                        if (hapticInfo.maxStrengthPct >= 130) {
                            add("Boost" to hapticInfo.maxStrengthPct)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { (label, pct) ->
                            val selected = currentPct == pct
                            val pillAccent = if (pct > 100) AccentOrange else AccentCyan
                            Surface(
                                onClick = {
                                    sliderPct = pct.toFloat()
                                    viewModel.setHapticStrength(pct, hapticInfo.applyOnBoot, pulseFeedback = pct > 0)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) pillAccent.copy(alpha = 0.18f) else Color(0xFF141926),
                                border = BorderStroke(
                                    width = if (selected) 1.dp else 0.6.dp,
                                    color = if (selected) pillAccent.copy(alpha = 0.65f) else Color(0x1CFFFFFF)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) TextPrimary else TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$pct%",
                                        color = if (selected) pillAccent else TextSecondary.copy(alpha = 0.65f),
                                        fontSize = 9.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    if (isBoosted) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AccentOrange.copy(alpha = 0.10f),
                            border = BorderStroke(0.5.dp, AccentOrange.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Mode Boost LRA aktif ($currentPct%). Tetap di bawah batas proteksi tegangan IC, namun penggunaan getar panjang terus-menerus sedikit meningkatkan konsumsi daya motor.",
                                color = AccentOrange,
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // 3. Live Pulse Tester Card (Dark Glass Buttons >= 48dp)
            LynxCard(
                title = "Uji Respons Getar",
                icon = Icons.Default.TouchApp,
                accentColor = AccentPurple
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Kirim pulsa langsung ke driver motor untuk merasakan hasil tuning saat ini secara instan.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { viewModel.testHapticPulse(25) },
                            shape = RoundedCornerShape(10.dp),
                            color = AccentCyan.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, AccentCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.TouchApp,
                                    contentDescription = null,
                                    tint = AccentCyan,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Klik Singkat (25ms)",
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = { viewModel.testHapticPulse(200) },
                            shape = RoundedCornerShape(10.dp),
                            color = AccentPurple.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, AccentPurple.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Vibration,
                                    contentDescription = null,
                                    tint = AccentPurple,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Pulsa Panjang (200ms)",
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 4. Advanced Hardware Options & Boot Persistence Card
            LynxCard(
                title = "Opsi Lanjutan & Persistensi",
                icon = Icons.Default.Settings,
                accentColor = AccentBlue
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LynxSwitch(
                        label = "Terapkan Otomatis saat Boot",
                        subLabel = "Simpan kekuatan getar pilihan agar tetap aktif setelah restart.",
                        checked = hapticInfo.applyOnBoot,
                        onCheckedChange = { enabled ->
                            viewModel.setHapticStrength(currentPct, enabled, pulseFeedback = false)
                        }
                    )
                    if (hapticInfo.vbatCompSupported) {
                        LynxSwitch(
                            label = "Kompensasi Tegangan Baterai (VBAT)",
                            subLabel = "Menjaga tenaga getar tetap konsisten saat baterai rendah.",
                            checked = hapticInfo.vbatCompEnabled,
                            onCheckedChange = { enabled -> viewModel.setHapticVbatComp(enabled) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HapticTelemetryChip(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = Color(0xFF101521),
        border = BorderStroke(0.6.dp, Color(0x1AFFFFFF)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = TextSecondary.copy(alpha = 0.7f),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
            Text(
                text = value,
                color = valueColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
