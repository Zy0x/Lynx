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

/**
 * CpuUnifiedPerformanceCard — Master Bento CPU Performance Tuner.
 * Harmonized with Profile Kernel Performa (TuningProfilesCategory) design language.
 */
@Composable
fun CpuMasterProfileCard(
    uiState: LynxUiState,
    onApplyProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showExtremeConfirmDialog by remember { mutableStateOf(false) }
    val currentProfile = uiState.cpuComprehensiveProfile.lowercase()
    val primaryAccent = MaterialTheme.colorScheme.primary

    val standardProfiles = listOf(
        Triple("battery", "Baterai", Icons.Default.BatteryChargingFull),
        Triple("balanced", "Seimbang", Icons.Default.Tune),
        Triple("performance", PERFORMA_LABEL, Icons.Default.Speed)
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Section Header: Profil Performa CPU
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Profil Performa CPU",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BgCard,
                    border = BorderStroke(0.5.dp, BorderSubtle)
                ) {
                    Text(
                        text = "4 Pilihan",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (uiState.isCpuModified) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(AccentOrange, CircleShape)
                    )
                    Text(
                        text = "Terkustomisasi",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentOrange
                    )
                }
            }
        }

        // Master Profile Bento Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = BgHeroSurface,
            border = BorderStroke(
                0.8.dp,
                Brush.verticalGradient(
                    listOf(
                        BorderGlass,
                        BorderSubtle
                    )
                )
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    standardProfiles.forEach { (key, label, icon) ->
                        val isSelected = currentProfile == key || (key == "performance" && currentProfile == "gaming")
                        val pillAccent = when (key) {
                            "battery" -> AccentGreen
                            "performance" -> AccentOrange
                            else -> primaryAccent
                        }
                        val targetBg = if (isSelected) pillAccent.copy(alpha = 0.16f) else BgCard
                        val targetBorder = if (isSelected) pillAccent.copy(alpha = 0.6f) else BorderSubtle
                        val animatedBg by animateColorAsState(targetBg, animationSpec = tween(150), label = "cpu_pill_bg_$key")
                        val animatedBorder by animateColorAsState(targetBorder, animationSpec = tween(150), label = "cpu_pill_border_$key")

                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onApplyProfile(key)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = animatedBg,
                            border = BorderStroke(0.8.dp, animatedBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = localizedUiText(label),
                                    tint = if (isSelected) pillAccent else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // +1 Ekstrem Profile Pill
                    val isExtremeSelected = currentProfile == "extreme"
                    val targetExtremeBg = if (isExtremeSelected) AccentRed.copy(alpha = 0.16f) else BgCard
                    val targetExtremeBorder = if (isExtremeSelected) AccentRed.copy(alpha = 0.6f) else BorderSubtle
                    val animatedExtremeBg by animateColorAsState(targetExtremeBg, animationSpec = tween(150), label = "cpu_extreme_bg")
                    val animatedExtremeBorder by animateColorAsState(targetExtremeBorder, animationSpec = tween(150), label = "cpu_extreme_border")

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isExtremeSelected) {
                                onApplyProfile("balanced")
                            } else {
                                showExtremeConfirmDialog = true
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = animatedExtremeBg,
                        border = BorderStroke(0.8.dp, animatedExtremeBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = localizedUiText("Ekstrem"),
                                tint = if (isExtremeSelected) AccentRed else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Ekstrem",
                                fontSize = 11.5.sp,
                                fontWeight = if (isExtremeSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isExtremeSelected) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Description Ribbon
                val profileDesc = when (currentProfile) {
                    "battery" -> "Mengoptimalkan frekuensi untuk daya tahan baterai maksimal dan suhu tetap dingin."
                    "performance", "gaming" -> "Menaikkan batas frekuensi bawah dan mempercepat responsivitas untuk gaming stabil."
                    "extreme" -> "Mode Ekstrem aktif: seluruh core terkunci pada clock puncak tanpa batas daya OEM."
                    else -> "Menyeimbangkan efisiensi daya harian dengan akselerasi cerdas saat aplikasi dibuka."
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.5.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = profileDesc,
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showExtremeConfirmDialog) {
        LynxConfirmDialog(
            title = "Konfirmasi Mode Ekstrem",
            message = "Mode Ekstrem akan mengunci seluruh core CPU pada frekuensi clock tertinggi dan menonaktifkan idle downclock. Disarankan memakai pendingin eksternal (phone cooler).",
            confirmLabel = "Tetap Aktifkan",
            onConfirm = {
                showExtremeConfirmDialog = false
                onApplyProfile("extreme")
            },
            onDismiss = { showExtremeConfirmDialog = false },
            icon = Icons.Default.Warning,
            isDestructive = true
        )
    }
}

@Composable
fun CpuClusterSectionHeader(
    clusterCount: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Kontrol Kluster CPU",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = BgCard,
                border = BorderStroke(0.5.dp, BorderSubtle)
            ) {
                Text(
                    text = "$clusterCount Kluster",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun CpuClustersEmptyCard(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BgHeroSurface,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Kontrol Hardware", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Override frekuensi kluster dibatasi oleh kernel OEM perangkat ini.",
                fontSize = 11.5.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
fun CpuUnifiedPerformanceCard(
    uiState: LynxUiState,
    clusters: List<CpuClusterInfo>,
    governorTunables: Map<Int, List<GovernorTunable>>,
    onApplyProfile: (String) -> Unit,
    onFreqChange: (policyId: Int, minFreq: Long?, maxFreq: Long?) -> Unit,
    onGovChange: (policyId: Int, gov: String) -> Unit,
    onLoadTunables: (policyId: Int, gov: String) -> Unit,
    onTunableChange: (policyId: Int, gov: String, key: String, value: String) -> Unit,
    onLockToggle: (policyId: Int, isLock: Boolean, minFreq: Long, maxFreq: Long) -> Unit,
    schedInfo: SchedulerInfo,
    onPpmPolicyChange: (Int, Boolean) -> Unit,
    onQcomTouchboostChange: (Boolean) -> Unit,
    onQcomInputBoostChange: (Long, Int) -> Unit,
    onMtkInterconnectBoostChange: (Boolean) -> Unit = {},
    onMtkCpuPowerModeChange: (Int) -> Unit = {},
    onMtkDlptBypassChange: (Boolean) -> Unit = {},
    onQcomDevfreqBusBoostChange: (Boolean) -> Unit = {},
    onUniversalBusProfileChange: (String) -> Unit = {},
    onUniversalTouchBoostChange: (Boolean) -> Unit = {},
    onUniversalAntiThrottlingGuardChange: (Boolean) -> Unit = {},
    onApplyGovernorPreset: ((policyId: Int, preset: String) -> Unit)? = null,
    onSetCustomRateLimits: ((policyId: Int, upUs: Long, downUs: Long) -> Unit)? = null,
    onSetSchedLoadBoost: (littleBoost: Int, bigBoost: Int) -> Unit = { _, _ -> },
    onShowSwitchInfo: ((SwitchTweakInfo) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showDeveloperDrawer by remember { mutableStateOf(false) }
    var localSwitchInfo by remember { mutableStateOf<SwitchTweakInfo?>(null) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CpuMasterProfileCard(
            uiState = uiState,
            onApplyProfile = onApplyProfile
        )

        CpuClusterSectionHeader(clusterCount = clusters.size)

        if (clusters.isEmpty()) {
            CpuClustersEmptyCard()
        } else {
            clusters.forEach { cluster ->
                CompactClusterRow(
                    cluster = cluster,
                    governorTunables = governorTunables,
                    cpuCores = uiState.cpuCores,
                    onFreqChange = onFreqChange,
                    onGovChange = onGovChange,
                    onLoadTunables = onLoadTunables,
                    onTunableChange = onTunableChange,
                    onLockToggle = onLockToggle,
                    onApplyGovernorPreset = onApplyGovernorPreset,
                    onSetCustomRateLimits = onSetCustomRateLimits
                )
            }
        }

        PlatformHardwareEngineCard(
            schedInfo = schedInfo,
            onPpmPolicyChange = onPpmPolicyChange,
            onQcomTouchboostChange = onQcomTouchboostChange,
            onQcomInputBoostChange = onQcomInputBoostChange,
            onMtkInterconnectBoostChange = onMtkInterconnectBoostChange,
            onMtkCpuPowerModeChange = onMtkCpuPowerModeChange,
            onMtkDlptBypassChange = onMtkDlptBypassChange,
            onQcomDevfreqBusBoostChange = onQcomDevfreqBusBoostChange,
            onUniversalBusProfileChange = onUniversalBusProfileChange,
            onUniversalTouchBoostChange = onUniversalTouchBoostChange,
            onUniversalAntiThrottlingGuardChange = onUniversalAntiThrottlingGuardChange,
            onSetSchedLoadBoost = onSetSchedLoadBoost,
            onShowSwitchInfo = onShowSwitchInfo ?: { localSwitchInfo = it },
            onOpenDeveloperVerification = { showDeveloperDrawer = true }
        )
    }

    localSwitchInfo?.let { info ->
        LynxSwitchInfoSheet(
            info = info,
            onDismiss = { localSwitchInfo = null }
        )
    }

    if (showDeveloperDrawer) {
        CpuDeveloperVerificationSheet(
            uiState = uiState,
            onDismiss = { showDeveloperDrawer = false }
        )
    }
}
