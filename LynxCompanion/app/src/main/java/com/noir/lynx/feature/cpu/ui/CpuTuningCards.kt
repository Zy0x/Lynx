package com.noir.lynx.feature.cpu.ui

import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*

/**
 * CpuMasterProfileCard — Pemilih Profil Performa CPU dengan hierarki tonal tenang.
 */
@Composable
fun CpuMasterProfileCard(
    uiState: LynxUiState,
    onApplyProfile: (String) -> Unit,
    onResetOverride: (() -> Unit)? = null,
    showLocalBadge: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showExtremeConfirmDialog by remember { mutableStateOf(false) }
    val currentProfile = uiState.cpuComprehensiveProfile.lowercase()
    val isGlobalAuto = uiState.state.activeProfile.equals("auto", ignoreCase = true) && !uiState.isCpuModified
    val primaryAccent = MaterialTheme.colorScheme.primary

    val standardProfiles = listOf(
        Triple("battery", "Hemat", Icons.Default.BatteryChargingFull),
        Triple("balanced", "Seimbang", Icons.Default.Tune),
        Triple("performance", PERFORMA_LABEL, Icons.Default.Speed)
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Section Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pilih Mode Cepat",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp
                )
                if ((showLocalBadge && uiState.isCpuModified) || isGlobalAuto) {
                    Surface(
                        shape = CircleShape,
                        color = if (showLocalBadge && uiState.isCpuModified) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = if (showLocalBadge && uiState.isCpuModified) "Penyesuaian Lokal" else "Otomatis",
                            color = if (showLocalBadge && uiState.isCpuModified) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (uiState.isCpuModified && onResetOverride != null) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResetOverride()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Selaraskan",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // Master Profile Bento Card (defined pill borders prevent surface blending)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    standardProfiles.forEach { (key, label, icon) ->
                        val isSelected = currentProfile == key || (key == "performance" && currentProfile == "gaming")
                        val targetBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        val animatedBg by animateColorAsState(targetBg, animationSpec = tween(150), label = "cpu_pill_bg_$key")
                        val selectedFg = MaterialTheme.colorScheme.onPrimaryContainer

                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onApplyProfile(key)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 60.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = animatedBg,
                            border = if (isSelected) {
                                BorderStroke(1.2.dp, primaryAccent)
                            } else {
                                BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                            }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = localizedUiText(label),
                                    tint = if (isSelected) selectedFg else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) selectedFg else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // +1 Ekstrem Profile Pill (subtle thermal-risk cue before tapping)
                    val isExtremeSelected = currentProfile == "extreme"
                    val targetExtremeBg = if (isExtremeSelected) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    val animatedExtremeBg by animateColorAsState(targetExtremeBg, animationSpec = tween(150), label = "cpu_extreme_bg")
                    val extremeFg = MaterialTheme.colorScheme.onErrorContainer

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
                            .heightIn(min = 60.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = animatedExtremeBg,
                        border = if (isExtremeSelected) {
                            BorderStroke(1.2.dp, SemanticDanger)
                        } else {
                            BorderStroke(0.75.dp, SemanticDanger.copy(alpha = 0.45f))
                        }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = localizedUiText("Ekstrem"),
                                tint = if (isExtremeSelected) extremeFg else SemanticDanger.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "Ekstrem",
                                fontSize = 11.5.sp,
                                fontWeight = if (isExtremeSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isExtremeSelected) extremeFg else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.6.dp
                )

                // Clean Description Text separated clearly from buttons above
                val profileDesc = when (currentProfile) {
                    "battery" -> "Membatasi frekuensi puncak agar baterai lebih awet dan perangkat tetap sejuk."
                    "performance", "gaming" -> "Menaikkan responsivitas inti performa supaya frame rate tetap stabil saat bermain."
                    "extreme" -> "Mengunci seluruh inti pada clock tertinggi tanpa jeda siaga. Gunakan pendingin eksternal."
                    else -> "Menyeimbangkan penghematan daya dan kelancaran aplikasi harian secara otomatis."
                }
                Text(
                    text = profileDesc,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 16.5.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }

    if (showExtremeConfirmDialog) {
        LynxConfirmDialog(
            title = "Konfirmasi Mode Ekstrem",
            message = "Mode Ekstrem mengunci seluruh inti CPU pada frekuensi tertinggi dan menonaktifkan penghematan siaga. Gunakan pendingin eksternal agar suhu tetap terkendali.",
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
            .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Kluster Prosesor",
            color = TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = "$clusterCount Kluster · Lanjutan",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun CpuClustersEmptyCard(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Kontrol Kluster Tidak Tersedia", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pengaturan frekuensi per-kluster tidak diekspos atau dibatasi oleh kernel perangkat ini.",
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

    val hasOverrideBanner = uiState.state.profileOverrides.containsKey(com.noir.lynx.profiles.ProfileDomain.CPU)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CpuMasterProfileCard(
            uiState = uiState,
            onApplyProfile = onApplyProfile,
            showLocalBadge = !hasOverrideBanner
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Respons & Bus Platform",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = "Lanjutan",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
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
