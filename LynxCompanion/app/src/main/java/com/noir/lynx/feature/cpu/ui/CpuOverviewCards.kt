package com.noir.lynx.feature.cpu.ui

import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.controls.*

import java.util.Locale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*

const val PERFORMA_LABEL = "Performa"

/**
 * Segmented Tab Row untuk Subscreen CPU: Performa, Sistem, Monitor.
 */
@Composable
fun CpuTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember {
        listOf(
            LynxTabItem(label = PERFORMA_LABEL, icon = Icons.Default.Bolt),
            LynxTabItem(label = "Sistem", icon = Icons.Default.SettingsSuggest),
            LynxTabItem(label = "Monitor", icon = Icons.Default.Analytics)
        )
    }
    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}

// ============================================================
//  2. CPU DASHBOARD HERO CARD (CALM TONAL HIERARCHY)
// ============================================================

@Composable
fun CpuDashboardHeroCard(
    uiState: LynxUiState,
    modifier: Modifier = Modifier
) {
    val cores = uiState.cpuCores
    val totalLoad = uiState.totalCpuLoadPercent.coerceIn(0, 100)
    val peakKhz = cores.filter { it.isOnline }.maxOfOrNull { it.curFreqKhz } ?: 0L
    val peakGhz = peakKhz / 1000000f
    val tempC: Int = uiState.resolveCpuTempC()
    val currentProfile = uiState.cpuComprehensiveProfile.lowercase()
    val isGlobalAuto = uiState.state.activeProfile.equals("auto", ignoreCase = true) && !uiState.isCpuModified

    val profileLabel = when {
        isGlobalAuto -> "Otomatis"
        currentProfile == "battery" -> "Hemat Daya"
        currentProfile == "performance" || currentProfile == "gaming" -> "Performa Tinggi"
        currentProfile == "extreme" -> "Mode Ekstrem"
        else -> "Seimbang"
    }
    val profileSubtitle = when {
        isGlobalAuto -> "Menyesuaikan kecepatan CPU otomatis sesuai aplikasi aktif"
        currentProfile == "battery" -> "Memprioritaskan daya tahan baterai dan suhu tetap rendah"
        currentProfile == "performance" || currentProfile == "gaming" -> "Menjaga responsivitas tinggi agar frame tetap stabil"
        currentProfile == "extreme" -> "Seluruh batas daya dibuka penuh — gunakan pendingin eksternal"
        else -> "Keseimbangan adaptif untuk pemakaian harian yang nyaman"
    }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val isExtremeActive = currentProfile == "extreme" && !isGlobalAuto
    val profileAccent = if (isExtremeActive) SemanticDanger else primaryAccent
    val profileIcon = when {
        isGlobalAuto -> Icons.Default.AutoAwesome
        currentProfile == "battery" -> Icons.Default.BatteryChargingFull
        currentProfile == "performance" || currentProfile == "gaming" -> Icons.Default.Bolt
        currentProfile == "extreme" -> Icons.Default.LocalFireDepartment
        else -> Icons.Default.Tune
    }

    val sched = uiState.schedulerInfo
    val isGuardActive = sched.antiThrottlingGuardEnabled || sched.ppmDlptBypassEnabled || !sched.ppmThermalThrottlingEnabled
    val isThrottled = uiState.isCpuThermalThrottled
    val healthQuality = uiState.cpuHealthQuality

    // Reserve warning/danger colors strictly for actual thermal throttling or Extreme unrestricted mode
    val healthAccent = when {
        isThrottled -> SemanticDanger
        isExtremeActive && isGuardActive -> SemanticWarn
        healthQuality == CpuHealthQuality.WARM -> SemanticWarn
        else -> SemanticSafe
    }
    val healthStatusText = when {
        isThrottled -> "Pembatasan Suhu"
        isExtremeActive && isGuardActive -> "Batas Dibuka"
        healthQuality == CpuHealthQuality.WARM -> if (tempC >= 65) "Hangat" else "Beban Padat"
        else -> "Optimal"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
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
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(profileAccent)
                    )
                    Text(
                        text = "Status CPU Saat Ini",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val socName = if (uiState.socPlatformName.isNotBlank()) uiState.socPlatformName else "ARMv8 SoC"
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = socName,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = healthAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, healthAccent.copy(alpha = 0.42f))
                    ) {
                        Text(
                            text = healthStatusText,
                            color = healthAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val iconTileBg = if (isExtremeActive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                val iconTileTint = if (isExtremeActive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = iconTileBg,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = profileIcon,
                            contentDescription = null,
                            tint = iconTileTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profileLabel,
                        color = TextPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = profileSubtitle,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            val peakStr = if (peakGhz > 0f) String.format(Locale.US, "%.2f GHz", peakGhz) else "--"
            val ceilingStr = when {
                isThrottled -> "Dibatasi Suhu"
                isExtremeActive -> "Penuh (Cooler)"
                isGuardActive -> "Stabil Penuh"
                else -> "Bawaan OEM"
            }
            val ceilingColor = when {
                isThrottled -> SemanticDanger
                isExtremeActive -> SemanticWarn
                isGuardActive -> primaryAccent
                else -> TextPrimary
            }
            val tempStr = if (tempC > 0) "$tempC°C" else "--"
            val tempColor = when {
                tempC <= 0 -> TextSecondary
                tempC >= 60 -> SemanticDanger
                tempC >= 45 -> SemanticWarn
                else -> SemanticSafe
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CpuHeroPrimaryStatCell(
                        label = "Suhu CPU",
                        value = tempStr,
                        valueColor = tempColor,
                        modifier = Modifier.weight(1f)
                    )
                    CpuHeroPrimaryStatCell(
                        label = "Beban Total",
                        value = "$totalLoad%",
                        valueColor = if (totalLoad >= 85) SemanticDanger else if (totalLoad >= 65) SemanticWarn else TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.6.dp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CpuHeroInlineMeta(
                        label = "Clock Puncak",
                        value = peakStr,
                        valueColor = TextPrimary,
                        monospace = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(0.6.dp)
                            .height(26.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    )
                    CpuHeroInlineMeta(
                        label = "Kontrol Daya",
                        value = ceilingStr,
                        valueColor = ceilingColor,
                        monospace = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CpuHeroPrimaryStatCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = valueColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CpuHeroInlineMeta(
    label: String,
    value: String,
    valueColor: Color,
    monospace: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================================================
//  3. CPU SMART RECOMMENDATION BANNER
// ============================================================

@Composable
fun CpuSmartRecommendationBanner(
    recommendation: String,
    onApplyRecommendation: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = recommendation,
                    fontSize = 12.sp,
                    color = TextPrimary,
                    lineHeight = 16.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = onApplyRecommendation,
                    shape = CircleShape,
                    color = primaryContainer,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Terapkan",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = onPrimaryContainer
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = localizedUiText("Tutup"),
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
