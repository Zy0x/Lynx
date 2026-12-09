package com.noir.lynx.feature.gpu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.GpuInfo
import com.noir.lynx.data.GraphicsHwuiInfo
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.GraphicsCapabilities
import java.util.Locale

/**
 * GpuStatusHeroCard — Crisp MD3 Reassurance Hero Card for GPU Tab 0.
 * Mirrors CpuDashboardHeroCard hierarchy: 2 primary stat tiles on BgSurfaceLowest
 * and clean inline hardware metadata beneath a subtle horizontal divider.
 */
@Composable
fun GpuStatusHeroCard(
    gpu: GpuInfo,
    graphics: GraphicsHwuiInfo,
    caps: GraphicsCapabilities,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val profileKey = gpu.activeProfile.lowercase()
    val isExtreme = profileKey == "extreme"
    val heroAccent = if (isExtreme) SemanticDanger else colorScheme.primary

    val (profileLabel, profileDesc, profileIcon) = when (profileKey) {
        "battery" -> Triple(
            "Hemat Daya",
            "Membatasi puncak clock GPU agar suhu dingin dan baterai lebih awet",
            Icons.Default.BatteryChargingFull
        )
        "esports" -> Triple(
            "Esports",
            "Respons frekuensi cepat & latensi frame rendah untuk sesi kompetitif",
            Icons.Default.SportsEsports
        )
        "extreme" -> Triple(
            "Ekstrem",
            "Kinerja GPU penuh tanpa pembatasan agresif (disarankan pendingin)",
            Icons.Default.LocalFireDepartment
        )
        else -> Triple(
            "Seimbang",
            "Keseimbangan adaptif untuk aplikasi harian dan gaming ringan",
            Icons.Default.Tune
        )
    }

    val isHot = gpu.gpuTempC >= 60f
    val isWarm = gpu.gpuTempC >= 48f || gpu.gpuLoadPercent >= 85 || gpu.isThrottled
    val statusText = when {
        gpu.isThrottled -> "Throttled"
        isHot -> "Panas"
        isWarm -> if (gpu.gpuTempC >= 48f) "Hangat" else "Beban Padat"
        else -> "Optimal"
    }
    val statusColor by animateColorAsState(
        targetValue = when {
            gpu.isThrottled || isHot -> SemanticDanger
            isWarm -> SemanticWarn
            else -> SemanticSafe
        },
        animationSpec = tween(200),
        label = "gpu_status_color"
    )

    val chipPlatform = caps.groundTruthSoc.ifBlank {
        when (gpu.platform) {
            "adreno" -> "Adreno"
            "mali_ged" -> "Mali GED"
            else -> "Generic HAL"
        }
    }
    val isXoSleep = gpu.platform == "adreno" && gpu.curFreqMhz in 1..25
    val clockValue = when {
        gpu.curFreqMhz > 0 -> "${if (isXoSleep) "19.2" else gpu.curFreqMhz} MHz"
        else -> "Siap Tuning"
    }
    val tempMeta = if (gpu.gpuTempC > 0f) String.format(Locale.US, " • %.0f°C", gpu.gpuTempC) else ""
    val rendererRaw = graphics.hwuiRenderer.replace("skia", "").uppercase()
    val engineLabel = if (rendererRaw.isNotBlank() && rendererRaw != "AUTO") rendererRaw else "GL"
    val govLabel = formatGpuGovernorShort(gpu.currentGovernor, gpu.platform)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = heroAccent,
                        modifier = Modifier.size(6.dp)
                    ) {}
                    Text(
                        text = "Status GPU Saat Ini",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.8f))
                    ) {
                        Text(
                            text = chipPlatform,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, statusColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isExtreme) colorScheme.errorContainer else colorScheme.primaryContainer,
                    border = BorderStroke(0.6.dp, heroAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = profileIcon,
                            contentDescription = null,
                            tint = if (isExtreme) colorScheme.onErrorContainer else colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profileLabel,
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = profileDesc,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2 Primary Stat Cells with Crisp Borders on Lowest Surface
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GpuHeroStatCell(
                    label = if (gpu.gpuTempC > 0f) "Clock & Suhu" else "Clock GPU",
                    value = "$clockValue$tempMeta",
                    valueColor = colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                GpuHeroStatCell(
                    label = "Beban Komputasi",
                    value = "${gpu.gpuLoadPercent.coerceIn(0, 100)}%",
                    valueColor = if (isWarm) SemanticWarn else colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            // Inline Hardware Metadata Row (Zero extra boxes)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backend Render",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$engineLabel • ${caps.glesVersion}",
                        color = colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VerticalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .height(28.dp)
                        .padding(horizontal = 10.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Governor Aktif",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = govLabel.ifBlank { "Standar" },
                        color = colorScheme.primary,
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

@Composable
private fun GpuHeroStatCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * GpuTelemetryStrip — Compact 2x2 metric strip separated by crisp hairline dividers.
 */
@Composable
fun GpuTelemetryStrip(
    gpu: GpuInfo,
    renderer: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayEngine = if (renderer.isNotBlank() && renderer != "AUTO") renderer else "GL"
    val govShort = formatGpuGovernorShort(gpu.currentGovernor, gpu.platform)
    val wattage = gpu.dynamicWattage
    val wattText = String.format(Locale.US, "%.2f W", wattage)
    val vramText = if (gpu.vramUsageMb > 0) "${gpu.vramUsageMb} MB" else "Dinamis"

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GpuMetricItem(
                    label = "Engine",
                    value = displayEngine,
                    valueColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .height(22.dp)
                        .width(0.7.dp)
                )
                GpuMetricItem(
                    label = "Governor",
                    value = govShort,
                    valueColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GpuMetricItem(
                    label = "Daya",
                    value = wattText,
                    valueColor = if (wattage > 2.5f) SemanticWarn else SemanticSafe,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .height(22.dp)
                        .width(0.7.dp)
                )
                GpuMetricItem(
                    label = "VRAM",
                    value = vramText,
                    valueColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GpuMetricItem(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label.uppercase(),
            color = colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.1).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Modal Bottom Sheet for selecting Min or Max GPU frequency.
 */
@Composable
fun GpuFrequencyPickerSheet(
    targetIsMin: Boolean,
    gpu: GpuInfo,
    onDismiss: () -> Unit,
    onSetFreq: (minMhz: Int?, maxMhz: Int?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val freqs = gpu.availFreqsMhz.sorted()
    val curFreq = if (targetIsMin) gpu.minFreqMhz else gpu.maxFreqMhz
    val cardAccent = colorScheme.primary

    LynxModalBottomSheet(
        title = if (targetIsMin) "Pilih Frekuensi Minimum GPU" else "Pilih Frekuensi Maksimum GPU",
        subtitle = "Tersedia ${freqs.size} step frekuensi OPP • Saat ini: $curFreq MHz",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            freqs.forEach { f ->
                val isSelected = f == curFreq
                Surface(
                    onClick = {
                        if (targetIsMin) {
                            val newMax = if (f > gpu.maxFreqMhz) f else gpu.maxFreqMhz
                            onSetFreq(f, newMax)
                        } else {
                            val newMin = if (f < gpu.minFreqMhz) f else gpu.minFreqMhz
                            onSetFreq(newMin, f)
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        if (isSelected) 1.dp else 0.75.dp,
                        if (isSelected) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$f MHz",
                            color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = cardAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
