package com.noir.lynx.feature.thermal.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.thermal.model.ThermalZoneClassifier
import java.util.Locale

/**
 * ThermalHeroCard — Unified MD3 Reassurance Hero Card for Thermal Management.
 * Mirrors CpuDashboardHeroCard & GpuStatusHeroCard hierarchy:
 * 2 primary stat tiles (Peak Temp & Trip Limit) on BgSurfaceLowest
 * and crisp inline hardware metadata beneath a subtle divider.
 */
@Composable
internal fun ThermalHeroCard(uiState: LynxUiState) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val validZones = remember(uiState.thermalZones) {
        uiState.thermalZones.filter { it.tempC in 15f..115f }
    }
    val peakZone = remember(validZones) { validZones.maxByOrNull { it.tempC } }
    val maxTemp = peakZone?.tempC ?: (uiState.telemetry?.temp?.toFloat() ?: 0f)
    val peakDomainLabel = remember(peakZone) {
        peakZone?.let { ThermalZoneClassifier.classifyDomain(it.type).compactLabel } ?: "Sensor"
    }

    val mode = resolveThermalEngineMode(state.thermal)
    val isDominant = mode == ThermalEngineMode.HARDWARE_SAFETY_DOMINANT
    val tripLimitC = state.thermal.customTempLimitC

    val (modeTitle, modeSub, heroIcon) = when (mode) {
        ThermalEngineMode.HARDWARE_SAFETY_DOMINANT -> Triple(
            "Bypass Termal (Batas Darurat)",
            "Software throttling dinonaktifkan; proteksi darurat silikon & baterai tetap aktif.",
            Icons.Default.LocalFireDepartment
        )
        ThermalEngineMode.THERMAL_STABLE -> Triple(
            "Thermal Stabil",
            "Menahan kurva frekuensi agar FPS stabil dan suhu tetap terkendali (Trip 52°C).",
            Icons.Default.Shield
        )
        ThermalEngineMode.PERFORMANCE -> Triple(
            "Performa Kompetitif",
            "Toleransi panas lebih longgar untuk menjaga puncak performa saat bermain game (58°C).",
            Icons.Default.Bolt
        )
        ThermalEngineMode.DEFAULT_OEM -> Triple(
            "Default OEM",
            "Mengikuti pembatasan suhu bawaan pabrik demi keamanan harian maksimal (45°C).",
            Icons.Default.Tune
        )
        ThermalEngineMode.CUSTOM -> Triple(
            "Mode Kustom (${tripLimitC}°C)",
            "Batas mitigasi termal disesuaikan manual ke ${tripLimitC}°C oleh pengguna.",
            Icons.Default.Tune
        )
    }

    val heroAccent = when {
        isDominant -> SemanticDanger
        mode == ThermalEngineMode.PERFORMANCE -> SemanticWarn
        else -> colorScheme.primary
    }

    val caps = uiState.thermalCapabilities
    val socRaw = caps?.socVendor?.lowercase().orEmpty()
    val socBadge = when {
        socRaw.contains("mediatek") || socRaw.contains("mtk") ||
            socRaw.contains("helio") || socRaw.contains("dimensity") ||
            Regex("\\bmt\\d").containsMatchIn(socRaw) -> "MediaTek"
        socRaw.contains("qcom") || socRaw.contains("qualcomm") ||
            socRaw.contains("snapdragon") || socRaw.contains("sdm") ||
            socRaw.contains("msm") || socRaw.contains("kona") ||
            socRaw.contains("taro") || socRaw.contains("lahaina") ||
            socRaw.contains("kalama") || socRaw.contains("pineapple") ||
            Regex("\\bsm\\d").containsMatchIn(socRaw) -> "Snapdragon"
        socRaw.contains("exynos") -> "Exynos"
        socRaw.contains("tensor") || Regex("\\bgs\\d").containsMatchIn(socRaw) -> "Tensor"
        socRaw.contains("unisoc") || socRaw.contains("spreadtrum") || socRaw.contains("ums") -> "Unisoc"
        else -> "Generic"
    }

    val statusText = when {
        isDominant -> "Bypass"
        maxTemp >= 60f -> "Panas"
        maxTemp >= 45f -> "Hangat"
        else -> "Optimal"
    }
    val statusColor by animateColorAsState(
        targetValue = when {
            isDominant || maxTemp >= 60f -> SemanticDanger
            maxTemp >= 45f -> SemanticWarn
            else -> SemanticSafe
        },
        animationSpec = tween(durationMillis = 200),
        label = "thermal_status_color"
    )

    val oemMitigationValue = when {
        mode == ThermalEngineMode.DEFAULT_OEM -> "Pabrik Aktif"
        caps?.hasJoyose == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-Joyose"
        caps?.hasGos == true && state.oemNeutralizer.gosNeutralize -> "Anti-GOS"
        caps?.hasPpm == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-PPM"
        (caps?.hasMsmThermal == true || caps?.hasBcl == true) && state.oemNeutralizer.joyoseNeutralize -> "Anti-Throttle"
        state.oemNeutralizer.joyoseNeutralize -> "Anti-Throttle"
        else -> "Standar Sistem"
    }

    val writableCount = caps?.writableZonesCount ?: validZones.count { it.isWritable }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = heroAccent,
                        modifier = Modifier.size(6.dp)
                    ) {}
                    Text(
                        text = "Manajemen Termal Hardware",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                            text = socBadge,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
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
                    color = if (isDominant) colorScheme.errorContainer else colorScheme.primaryContainer,
                    border = BorderStroke(0.6.dp, heroAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = heroIcon,
                            contentDescription = null,
                            tint = if (isDominant) colorScheme.onErrorContainer else colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = modeTitle,
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = modeSub,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2 Primary Stat Cells
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val peakColor = when {
                    maxTemp >= 60f -> SemanticDanger
                    maxTemp >= 45f -> SemanticWarn
                    else -> SemanticSafe
                }
                ThermalHeroStatCell(
                    label = "Suhu Puncak ($peakDomainLabel)",
                    value = if (maxTemp > 0f) String.format(Locale.US, "%.1f°C", maxTemp) else "--",
                    valueColor = if (maxTemp > 0f) peakColor else colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ThermalHeroStatCell(
                    label = "Batas Trip Point",
                    value = "${tripLimitC}°C",
                    valueColor = heroAccent,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            // Inline Hardware Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mitigasi OEM", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = oemMitigationValue,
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
                    Text("Zona Sensor", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${validZones.size} Aktif • $writableCount RW",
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
private fun ThermalHeroStatCell(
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
