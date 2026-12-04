package com.noir.lynx.feature.cpu.ui

import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*

import java.util.Locale
import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.ui.*

const val PERFORMA_LABEL = "Performa"

/**
 * CpuTabRow — High-performance Segmented Tab Pill Row for CPU Subscreen.
 * Redesigned to be 100% visually consistent with ProfilesCategoryTabRow in Kernel Performance Profiles.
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
//  2. CPU DASHBOARD HERO CARD (ZEN REASSURANCE & BENTO ARCHITECTURE)
// ============================================================

/**
 * CpuDashboardHeroCard — Zen Bento Hero status overview.
 * Harmonized with Profile Kernel Performa (tab0_hero_active_card) design language.
 */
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

    val profileLabel = when (currentProfile) {
        "battery" -> "Hemat Daya (Powersave)"
        "performance", "gaming" -> "Performa Tinggi (Performance)"
        "extreme" -> "Ekstrem (Extreme)"
        else -> "Seimbang (Balance)"
    }
    val profileSubtitle = when (currentProfile) {
        "battery" -> "Prioritas efisiensi daya & suhu dingin"
        "performance", "gaming" -> "Clock responsif & batas bawah ditingkatkan"
        "extreme" -> "Plafon termal dibuka penuh • wajib pendingin"
        else -> "Seimbang adaptif untuk harian & multitasking"
    }
    val primaryAccent = MaterialTheme.colorScheme.primary
    val profileAccent = when (currentProfile) {
        "battery" -> AccentGreen
        "performance", "gaming" -> AccentOrange
        "extreme" -> AccentRed
        else -> primaryAccent
    }
    val profileIcon = when (currentProfile) {
        "battery" -> Icons.Default.BatteryChargingFull
        "performance", "gaming" -> Icons.Default.Bolt
        "extreme" -> Icons.Default.LocalFireDepartment
        else -> Icons.Default.Tune
    }

    val sched = uiState.schedulerInfo
    val isGuardActive = sched.antiThrottlingGuardEnabled || sched.ppmDlptBypassEnabled || !sched.ppmThermalThrottlingEnabled
    val isThrottled = uiState.isCpuThermalThrottled
    val healthQuality = uiState.cpuHealthQuality
    val healthAccent = when {
        isThrottled -> AccentRed
        isGuardActive && healthQuality == CpuHealthQuality.WARM -> primaryAccent
        healthQuality == CpuHealthQuality.WARM -> AccentOrange
        else -> AccentGreen
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BgHeroSurface,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    profileAccent.copy(alpha = 0.28f),
                    BorderSubtle
                )
            )
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top Row: Zen Reassurance Status Bar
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
                            color = profileAccent.copy(alpha = 0.18f),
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
                        shape = RoundedCornerShape(6.dp),
                        color = BgCard,
                        border = BorderStroke(0.5.dp, BorderSubtle)
                    ) {
                        Text(
                            text = socName,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = healthAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, healthAccent.copy(alpha = 0.35f))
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
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(13.dp))

            // Main Row: Icon + Title & Concise Subtitle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = profileAccent.copy(alpha = 0.10f),
                    border = BorderStroke(0.6.dp, profileAccent.copy(alpha = 0.25f)),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 2x2 Responsive Telemetry Grid
            Spacer(Modifier.height(13.dp))
            val peakStr = if (peakGhz > 0f) String.format(Locale.US, "%.2f GHz", peakGhz) else "--"
            val ceilingStr = if (isGuardActive) "Plafon 100%" else "OEM Plafon"
            val tempStr = if (tempC > 0) "$tempC°C" else "--"
            val tempColor = when {
                tempC <= 0 -> TextSecondary
                tempC >= 75 -> AccentRed
                tempC >= 60 -> AccentOrange
                else -> AccentGreen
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
                        label = "Guard Termal",
                        value = ceilingStr,
                        valueColor = if (isGuardActive) primaryAccent else TextPrimary,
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
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.5.dp, BorderSubtle),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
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
//  3. CPU SMART RECOMMENDATION BANNER (ZEN BENTO SLIM STRIP)
// ============================================================

/**
 * CpuSmartRecommendationBanner — Non-intrusive recommendation banner.
 * Styled with calm subtle borders and clean action buttons.
 */
@Composable
fun CpuSmartRecommendationBanner(
    recommendation: String,
    onApplyRecommendation: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgHeroSurface,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    AccentOrange.copy(alpha = 0.35f),
                    BorderSubtle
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
                    shape = RoundedCornerShape(8.dp),
                    color = AccentOrange.copy(alpha = 0.12f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = AccentOrange,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = recommendation,
                    fontSize = 11.5.sp,
                    color = TextPrimary,
                    lineHeight = 15.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    onClick = onApplyRecommendation,
                    shape = RoundedCornerShape(10.dp),
                    color = AccentOrange.copy(alpha = 0.18f),
                    border = BorderStroke(0.6.dp, AccentOrange.copy(alpha = 0.45f)),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Terapkan",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentOrange
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgCard)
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
