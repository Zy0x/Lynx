package com.noir.lynx.feature.audio.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshHapticControl
import com.noir.lynx.ui.setHapticStrength
import com.noir.lynx.ui.setHapticVbatComp
import com.noir.lynx.ui.testHapticPulse
import kotlin.math.roundToInt

/**
 * Tab 3: Kontrol Kekuatan Haptic & Vibrator Universal (MD3)
 */
@Composable
fun AudioHapticTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val hapticInfo = uiState.hapticControl
    val uiHaptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    var sliderPct by remember(hapticInfo.strengthPct, hapticInfo.maxStrengthPct) {
        mutableFloatStateOf(hapticInfo.strengthPct.coerceIn(0, hapticInfo.maxStrengthPct).toFloat())
    }

    val currentPct = sliderPct.roundToInt()
    val isBoosted = currentPct > 100
    val accent = when {
        currentPct == 0 -> TextSecondary
        isBoosted -> SemanticWarn
        else -> primary
    }

    val hasSystemVibrator = remember(context) {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.hasVibrator() == true
        }.getOrDefault(false)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── 1. Telemetri Driver & Status Motor Getar ──
        LynxCard(
            title = "Motor Getar & Haptic",
            subtitle = if (hapticInfo.isSupported) hapticInfo.driverLabel else "Kontrol sysfs kernel tidak diekspos",
            icon = Icons.Default.Vibration,
            accentColor = primary,
            action = {
                AudioStatusPill(
                    text = if (hapticInfo.isSupported) {
                        if (isBoosted) "$currentPct% Boost" else "$currentPct%"
                    } else if (hasSystemVibrator) {
                        "AIDL HAL"
                    } else {
                        "Tidak Ada Motor"
                    },
                    accentColor = if (hapticInfo.isSupported) accent else null
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hapticInfo.isSupported) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AudioTelemetryTile(
                            label = "Kekuatan",
                            value = "$currentPct%",
                            valueColor = accent,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        if (hapticInfo.vmaxMv > 0) {
                            AudioTelemetryTile(
                                label = "Tegangan Maks",
                                value = "${hapticInfo.vmaxMv} mV",
                                valueColor = primary,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        } else if (hapticInfo.gainHex.isNotEmpty()) {
                            AudioTelemetryTile(
                                label = "Register Gain",
                                value = hapticInfo.gainHex,
                                valueColor = primary,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                        if (hapticInfo.resonantF0Label.isNotEmpty()) {
                            AudioTelemetryTile(
                                label = "Frekuensi LRA F0",
                                value = hapticInfo.resonantF0Label,
                                valueColor = colorScheme.onSurface,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Node Driver Kernel",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = hapticInfo.sysfsPath,
                                color = colorScheme.onSurface,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp,
                                maxLines = 2
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (hasSystemVibrator) {
                                    "Vibrator Dikelola Android AIDL HAL"
                                } else {
                                    "Perangkat Keras Vibrator Tidak Terdeteksi"
                                },
                                color = colorScheme.onSurface,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = hapticInfo.unsupportedReason.ifBlank {
                                    "Node intensitas getar (vmax_mv, gain, intensity) dikunci atau dikelola oleh HAL sistem."
                                },
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasSystemVibrator) {
                            Surface(
                                onClick = {
                                    triggerSystemVibratorTest(context, 45L)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = primary.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.TouchApp, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Uji Getar Sistem", color = primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                uiHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.refreshHapticControl()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pindai Ulang Driver", color = colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        if (hapticInfo.isSupported) {
            // ── 2. Slider Kekuatan & Preset 1-Ketuk ──────────
            var presetEpoch by remember { mutableIntStateOf(0) }
            LynxCard(
                title = "Intensitas Motor Getar",
                subtitle = if (hapticInfo.maxStrengthPct > 100) {
                    "0–100% standar pabrik • 101–${hapticInfo.maxStrengthPct}% boost aman LRA"
                } else {
                    "Skala linear 0–100% sesuai kapasitas driver kernel"
                },
                icon = Icons.Default.Tune,
                accentColor = primary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    key(presetEpoch) {
                        LynxSlider(
                            label = "Kekuatan Getar",
                            value = sliderPct,
                            onValueChange = { sliderPct = it },
                            onValueChangeFinished = {
                                val target = sliderPct.roundToInt().coerceIn(0, hapticInfo.maxStrengthPct)
                                viewModel.setHapticStrength(target, hapticInfo.applyOnBoot, pulseFeedback = true)
                            },
                            valueRange = 0f..hapticInfo.maxStrengthPct.toFloat(),
                            displayValue = if (isBoosted) "$currentPct% Boost" else "$currentPct%",
                            formatDisplay = { v ->
                                val pct = v.roundToInt()
                                if (pct > 100) "$pct% Boost" else "$pct%"
                            },
                            accentColor = accent
                        )
                    }

                    val presets = buildList {
                        add("Mati" to 0)
                        add("Halus" to 40)
                        add("Normal" to 75)
                        add("Penuh" to 100)
                        if (hapticInfo.maxStrengthPct >= 130) {
                            add("Boost" to hapticInfo.maxStrengthPct)
                        }
                    }

                    // 2-per-row + full-width odd tail (zero awkward empty holes)
                    val pairCount = if (presets.size % 2 == 1) presets.size - 1 else presets.size
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.take(pairCount).chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { (label, pct) ->
                                    HapticPresetChip(
                                        label = label,
                                        pct = pct,
                                        selected = currentPct == pct,
                                        pillAccent = if (pct > 100) SemanticWarn else primary,
                                        onClick = {
                                            sliderPct = pct.toFloat()
                                            presetEpoch++
                                            viewModel.setHapticStrength(pct, hapticInfo.applyOnBoot, pulseFeedback = pct > 0)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        if (pairCount < presets.size) {
                            val (label, pct) = presets.last()
                            HapticPresetChip(
                                label = label,
                                pct = pct,
                                selected = currentPct == pct,
                                pillAccent = if (pct > 100) SemanticWarn else primary,
                                onClick = {
                                    sliderPct = pct.toFloat()
                                    presetEpoch++
                                    viewModel.setHapticStrength(pct, hapticInfo.applyOnBoot, pulseFeedback = pct > 0)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (isBoosted) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SemanticWarn.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Mode Boost LRA aktif ($currentPct%). Tetap di bawah batas proteksi IC, namun getaran panjang terus-menerus meningkatkan konsumsi daya motor.",
                                color = SemanticWarn,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // ── 3. Uji Respons Pulsa Langsung ──────────
            LynxCard(
                title = "Uji Respons Getar",
                subtitle = "Kirim pulsa langsung ke driver motor untuk merasakan hasil tuning saat ini",
                icon = Icons.Default.TouchApp,
                accentColor = primary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { viewModel.testHapticPulse(25) },
                        shape = RoundedCornerShape(12.dp),
                        color = primary.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Klik (25 ms)",
                                color = primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = { viewModel.testHapticPulse(200) },
                        shape = RoundedCornerShape(12.dp),
                        color = primary.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Vibration,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Panjang (200 ms)",
                                color = primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // ── 4. Opsi Lanjutan & Persistensi Boot ──────────
            LynxCard(
                title = "Opsi Lanjutan & Persistensi",
                subtitle = "Penyimpanan setelan getar & kompensasi tegangan baterai",
                icon = Icons.Default.Settings,
                accentColor = primary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LynxSwitch(
                        label = "Terapkan Otomatis saat Boot",
                        subLabel = "Simpan kekuatan getar pilihan agar tetap aktif setelah restart.",
                        checked = hapticInfo.applyOnBoot,
                        onCheckedChange = { enabled ->
                            viewModel.setHapticStrength(currentPct, enabled, pulseFeedback = false)
                        }
                    )
                    if (hapticInfo.vbatCompSupported) {
                        HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)
                        LynxSwitch(
                            label = "Kompensasi Tegangan Baterai (VBAT)",
                            subLabel = "Menjaga tenaga getar tetap konsisten saat persentase baterai rendah.",
                            checked = hapticInfo.vbatCompEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setHapticVbatComp(enabled)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HapticPresetChip(
    label: String,
    pct: Int,
    selected: Boolean,
    pillAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) pillAccent.copy(alpha = 0.14f) else BgSurfaceLowest,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.7.dp,
            color = if (selected) pillAccent.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier.defaultMinSize(minHeight = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = if (selected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = "$pct%",
                color = if (selected) pillAccent else colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End
            )
        }
    }
}

private fun triggerSystemVibratorTest(context: Context, durationMs: Long) {
    runCatching {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(durationMs)
        }
    }
}
