package com.noir.lynx.feature.gpu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Smartphone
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
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.*

/**
 * DisplayHeroCard — Clean MD3 Reassurance Hero Card for Display Tab 1.
 * Flattened from 3 nested surface layers down to 2 primary stat tiles on BgSurfaceLowest
 * + inline metadata below a divider, matching CpuDashboardHeroCard and GpuStatusHeroCard.
 */
@Composable
fun DisplayHeroCard(
    uiState: LynxUiState,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val curHz = if (uiState.displayRefreshRate > 0) uiState.displayRefreshRate else 60
    val graphics = uiState.graphicsHwui
    val isAuto = uiState.isAutoRefreshRate
    val dcDimming = graphics.dcDimmingEnabled

    val heroAccent by animateColorAsState(
        targetValue = colorScheme.primary,
        animationSpec = tween(durationMillis = 200),
        label = "display_hero_accent"
    )

    val minSupportedHz = uiState.supportedRefreshRates.minOrNull() ?: curHz
    val maxSupportedHz = uiState.supportedRefreshRates.maxOrNull() ?: curHz.coerceAtLeast(60)
    val isSingleHzPanel = maxSupportedHz <= minSupportedHz
    val profileTitle = when {
        isSingleHzPanel -> "Panel Tetap ${curHz} Hz"
        isAuto -> "Dinamis Auto"
        else -> "${curHz} Hz Terkunci"
    }
    val displaySubtitle = when {
        isSingleHzPanel -> "Panel Frekuensi Tunggal • ${curHz} Hz"
        isAuto -> "Dinamis Otomatis (${minSupportedHz}–${maxSupportedHz} Hz) • Adaptif Sentuh"
        else -> "Refresh Rate Terkunci • ${curHz} Hz Konsisten"
    }

    val resolutionLabel = when {
        graphics.activeResolution.isNotBlank() -> graphics.activeResolution
        graphics.nativeResolution.isNotBlank() -> graphics.nativeResolution
        else -> "Tidak Terdeteksi"
    }
    val resShort = if (resolutionLabel.contains("x", ignoreCase = true) || resolutionLabel.contains("×")) {
        resolutionLabel.substringBefore(" ")
    } else {
        "--"
    }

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
                        text = "Panel Display & Output Layar",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.8f))
                ) {
                    Text(
                        text = profileTitle,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(0.6.dp, heroAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Smartphone,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = resolutionLabel,
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = displaySubtitle,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2 Primary Stat Cells (No nested sub-cards)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DisplayStatCell(
                    label = "Refresh Aktif",
                    value = "${curHz}Hz",
                    valueColor = heroAccent,
                    modifier = Modifier.weight(1f)
                )
                DisplayStatCell(
                    label = "Resolusi Output",
                    value = resShort,
                    valueColor = colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mode Panel", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            isSingleHzPanel -> "Tetap (${curHz} Hz)"
                            isAuto -> "Otomatis Adaptif"
                            else -> "Terkunci Tetap"
                        },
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
                    Text("DC Dimming", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (dcDimming) Icons.Default.CheckCircle else Icons.Default.RemoveCircleOutline,
                            contentDescription = null,
                            tint = if (dcDimming) SemanticSafe else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (dcDimming) "Aktif" else "Nonaktif",
                            color = if (dcDimming) SemanticSafe else colorScheme.onSurface,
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
}

@Composable
private fun DisplayStatCell(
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
