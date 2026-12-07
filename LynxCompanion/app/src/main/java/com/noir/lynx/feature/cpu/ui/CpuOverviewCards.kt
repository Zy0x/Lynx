package com.noir.lynx.feature.cpu.ui

import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.ui.*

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
//  2. CPU DASHBOARD HERO CARD (MATERIAL 3 CLEAN TELEMETRY)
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
        isGlobalAuto -> "Otomatis (AI)"
        currentProfile == "battery" -> "Hemat Daya"
        currentProfile == "performance" || currentProfile == "gaming" -> "Performa Tinggi"
        currentProfile == "extreme" -> "Mode Ekstrem"
        else -> "Seimbang"
    }
    val profileSubtitle = when {
        isGlobalAuto -> "Menyesuaikan profil CPU secara dinamis mengikuti aplikasi aktif"
        currentProfile == "battery" -> "Memprioritaskan efisiensi baterai dan suhu tetap rendah"
        currentProfile == "performance" || currentProfile == "gaming" -> "Frekuensi minimal lebih tinggi untuk stabilitas frame"
        currentProfile == "extreme" -> "Seluruh batas daya dibuka penuh — disarankan memakai pendingin"
        else -> "Keseimbangan adaptif untuk penggunaan harian dan multitasking"
    }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val profileAccent = if (currentProfile == "extreme" && !isGlobalAuto) SemanticDanger else primaryAccent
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
    val healthAccent = when {
        isThrottled -> SemanticDanger
        healthQuality == CpuHealthQuality.WARM -> SemanticWarn
        else -> SemanticSafe
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    profileAccent.copy(alpha = 0.28f),
                    MaterialTheme.colorScheme.outlineVariant
                )
            )
        ),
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
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = profileAccent.copy(alpha = 0.20f),
                            modifier = Modifier.size(12.dp)
                        ) {}
                        Surface(
                            shape = CircleShape,
                            color = profileAccent,
                            modifier = Modifier.size(6.dp)
                        ) {}
                    }
                    Text(
                        text = "Status Frekuensi CPU",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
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
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        border = BorderStroke(0.6.dp, healthAccent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = when {
                                isThrottled -> "Throttled"
                                isGuardActive -> "Guard Aktif"
                                else -> "Optimal"
                            },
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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = profileAccent.copy(alpha = 0.12f),
                    border = BorderStroke(0.6.dp, profileAccent.copy(alpha = 0.28f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = profileIcon,
                            contentDescription = null,
                            tint = profileAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profileLabel,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = profileSubtitle,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            val peakStr = if (peakGhz > 0f) String.format(Locale.US, "%.2f GHz", peakGhz) else "--"
            val ceilingStr = when {
                isThrottled -> "Dibatasi Suhu"
                isGuardActive -> "Plafon Dibuka"
                else -> "Bawaan OEM"
            }
            val tempStr = if (tempC > 0) "$tempC°C" else "--"
            val tempColor = when {
                tempC <= 0 -> TextSecondary
                tempC >= 60 -> SemanticDanger
                tempC >= 45 -> SemanticWarn
                else -> SemanticSafe
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CpuHeroMetricCell(
                        label = "Clock Puncak",
                        value = peakStr,
                        valueColor = TextPrimary,
                        monospace = true,
                        modifier = Modifier.weight(1f)
                    )
                    CpuHeroMetricCell(
                        label = "Suhu CPU",
                        value = tempStr,
                        valueColor = tempColor,
                        monospace = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CpuHeroMetricCell(
                        label = "Beban Total",
                        value = "$totalLoad%",
                        valueColor = TextPrimary,
                        monospace = true,
                        modifier = Modifier.weight(1f)
                    )
                    CpuHeroMetricCell(
                        label = "Batas Plafon",
                        value = ceilingStr,
                        valueColor = when {
                            isThrottled -> SemanticDanger
                            isGuardActive -> SemanticWarn
                            else -> TextPrimary
                        },
                        monospace = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CpuHeroMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    monospace: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
    val primaryAccent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    primaryAccent.copy(alpha = 0.34f),
                    MaterialTheme.colorScheme.outlineVariant
                )
            )
        ),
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
                    color = primaryAccent.copy(alpha = 0.14f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = recommendation,
                    fontSize = 11.5.sp,
                    color = TextPrimary,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = onApplyRecommendation,
                    shape = CircleShape,
                    color = primaryAccent.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.38f)),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Terapkan",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(44.dp)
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
