package com.noir.lynx.feature.memory.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.cleanRam

/**
 * MemoryHeroCard — Unified MD3 Hero Card for RAM & ZRAM Tab 0.
 * Matches CpuDashboardHeroCard, GpuStatusHeroCard, ThermalHeroCard & ChargingLiveTelemetryHeroCard:
 * - Calm surfaceContainerLow + 0.8dp outlineVariant border
 * - 2 side-by-side BgSurfaceLowest stat tiles (Physical RAM in MB + ZRAM Swap in GB)
 * - Clean inline metadata + safe RAM cache cleanup action
 */
@Composable
internal fun MemoryHeroCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val telemetry = uiState.telemetry
    val primary = colorScheme.primary

    // Physical RAM (MB)
    val ramTotalMb = telemetry?.ramTotalMb?.takeIf { it > 0 } ?: 4096
    val ramUsedMb = (telemetry?.ramUsedMb ?: 0).coerceIn(0, ramTotalMb)
    val ramAvailMb = (ramTotalMb - ramUsedMb).coerceAtLeast(0)
    val ramRatio = if (ramTotalMb > 0) (ramUsedMb.toFloat() / ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val ramPercent = (ramRatio * 100f).toInt()
    val ramHealthColor = when {
        ramPercent >= 85 -> SemanticWarn
        ramPercent >= 70 -> primary
        else -> SemanticSafe
    }

    // ZRAM Swap (GB)
    val zramTotalMb = (telemetry?.zramTotalMb ?: uiState.state.memory.zramSizeMb).coerceAtLeast(0)
    val zramUsedMb = if (zramTotalMb > 0) {
        (telemetry?.zramUsedMb?.takeIf { it >= 0 } ?: telemetry?.swapUsedMb ?: 0).coerceIn(0, zramTotalMb)
    } else 0
    val zramAvailMb = (zramTotalMb - zramUsedMb).coerceAtLeast(0)
    val zramRatio = if (zramTotalMb > 0) (zramUsedMb.toFloat() / zramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val zramPercent = (zramRatio * 100f).toInt()
    val activeAlgo = uiState.zramCompAlgorithm.ifBlank {
        if (uiState.isMemoryHydrated) "off" else "..."
    }
    val swappiness = if (uiState.isMemoryHydrated) uiState.vmAdvanced.swappiness else uiState.state.memory.swappiness
    val zramColor = when {
        zramTotalMb <= 0 -> TextSecondary
        zramPercent >= 85 -> SemanticWarn
        else -> primary
    }

    val zramBadgeText = when {
        zramTotalMb <= 0 && uiState.isMemoryHydrated -> "ZRAM Off"
        uiState.zramCompAlgorithm.isBlank() -> "Memindai..."
        else -> "${activeAlgo.uppercase()} • $zramPercent%"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Status Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ramHealthColor,
                        modifier = Modifier.size(6.dp)
                    ) {}
                    Text(
                        text = "Memori Fisik & Swap Virtual",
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
                            text = zramBadgeText,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = ramHealthColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, ramHealthColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "$ramPercent% RAM",
                            color = ramHealthColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 2 Equal-Height Stat Tiles on BgSurfaceLowest
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MemoryMetricTile(
                    icon = Icons.Default.Memory,
                    label = "RAM Fisik",
                    value = if (ramUsedMb > 0) "$ramUsedMb / $ramTotalMb MB" else "$ramTotalMb MB",
                    subText = if (ramUsedMb > 0) "Tersedia ~$ramAvailMb MB" else "Memantau RAM",
                    ratio = ramRatio,
                    barGradient = listOf(primary.copy(alpha = 0.75f), ramHealthColor),
                    accentColor = ramHealthColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )

                MemoryMetricTile(
                    icon = Icons.Default.Storage,
                    label = "ZRAM Swap",
                    value = if (zramTotalMb > 0) "${formatZramGb(zramUsedMb, includeUnit = false)} / ${formatZramGb(zramTotalMb)}" else "Nonaktif",
                    subText = if (zramTotalMb > 0) "Sisa ${formatZramGb(zramAvailMb)} • Swap $swappiness" else "Swappiness $swappiness",
                    ratio = if (zramTotalMb > 0) zramRatio else 0f,
                    barGradient = listOf(primary.copy(alpha = 0.72f), zramColor),
                    accentColor = zramColor,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            // Safe Background RAM Cleanup Button
            LynxActionButton(
                text = if (uiState.isCleaningRam) "Membersihkan Cache Latar..." else "Bersihkan Cache & Buffer RAM",
                icon = Icons.Default.CleaningServices,
                isLoading = uiState.isCleaningRam,
                accentColor = primary,
                onClick = { viewModel.cleanRam() }
            )
        }
    }
}

@Composable
private fun MemoryMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    subText: String,
    ratio: Float,
    barGradient: List<Color>,
    accentColor: Color,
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
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = label,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = value,
                    color = colorScheme.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subText,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colorScheme.surfaceContainerLow)
            ) {
                if (ratio > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(Brush.horizontalGradient(barGradient))
                    )
                }
            }
        }
    }
}
