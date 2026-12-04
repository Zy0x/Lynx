package com.noir.lynx.feature.cpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.noir.lynx.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.tweak.LynxSwitchInfoSheet
import com.noir.lynx.designsystem.tweak.SwitchTweakInfo
import com.noir.lynx.ui.*

/**
 * Subscreen 1: CPU performance, system, and hardware monitor.
 */
@Composable
fun CpuSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clusters = uiState.clusters
    val schedInfo = uiState.schedulerInfo
    var pendingResetSection by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeSwitchInfo by remember { mutableStateOf<SwitchTweakInfo?>(null) }

    // Auto refresh CPU data on screen launch
    LaunchedEffect(Unit) {
        if (uiState.clusters.isEmpty()) {
            viewModel.refreshClusters()
        }
        if (uiState.cpuCores.isEmpty()) {
            viewModel.refreshCpuCores()
        }
        viewModel.refreshSchedulerInfo(context)
        viewModel.loadCpuSetsInfo(context)
        viewModel.loadCpuIdleInfo(context)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        uiState.state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.CPU]?.let { overrideProfile ->
            CpuOverrideStatusBanner(
                overrideProfile = overrideProfile,
                activeProfile = uiState.state.activeProfile,
                onResetToGlobal = { viewModel.resetCpuToActiveProfile(context) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        when (uiState.selectedCpuTab) {
            0 -> {
                // TAB 0: PERFORMANCE (Consumer Level 1 & Level 2)
                CpuDashboardHeroCard(uiState = uiState)

                // Smart Recommendation Banner (Non-intrusive & Dismissible)
                val rec = uiState.cpuRecommendation
                if (rec != null && !uiState.isCpuRecommendationDismissed) {
                    CpuSmartRecommendationBanner(
                        recommendation = rec,
                        onApplyRecommendation = {
                            viewModel.applyComprehensiveCpuProfile("balanced", context)
                            viewModel.dismissCpuRecommendation()
                        },
                        onDismiss = { viewModel.dismissCpuRecommendation() }
                    )
                }

                // Unified Performance Card (1-Click Pills & Advanced Expansion)
                CpuUnifiedPerformanceCard(
                    uiState = uiState,
                    clusters = clusters,
                    governorTunables = uiState.governorTunables,
                    onApplyProfile = { profile -> viewModel.applyComprehensiveCpuProfile(profile, context) },
                    onFreqChange = { policyId, min, max -> viewModel.setClusterFrequency(policyId, min, max) },
                    onGovChange = { policyId, gov -> viewModel.setClusterGovernor(policyId, gov) },
                    onLoadTunables = { policyId, gov -> viewModel.loadGovernorTunables(policyId, gov) },
                    onTunableChange = { policyId, gov, k, v -> viewModel.setGovernorTunable(policyId, gov, k, v) },
                    onLockToggle = { policyId, lock, min, max -> viewModel.setClusterLock(policyId, lock, min, max) },
                    schedInfo = schedInfo,
                    onPpmPolicyChange = { idx, en -> viewModel.setPpmPolicy(idx, en, context) },
                    onQcomTouchboostChange = { en -> viewModel.setQcomTouchboost(en, context) },
                    onQcomInputBoostChange = { freq, ms -> viewModel.setQcomInputBoost(freq, ms, context) },
                    onMtkInterconnectBoostChange = { en -> viewModel.setMtkInterconnectBusBoost(en, context) },
                    onMtkCpuPowerModeChange = { mode -> viewModel.setMtkCpuPowerMode(mode, context) },
                    onMtkDlptBypassChange = { en -> viewModel.setMtkDlptImaxBypass(en, context) },
                    onQcomDevfreqBusBoostChange = { en -> viewModel.setQcomDevfreqBusBoost(en, context) },
                    onUniversalBusProfileChange = { prof -> viewModel.setUniversalBusBandwidthProfile(prof, context) },
                    onUniversalTouchBoostChange = { en -> viewModel.setUniversalTouchBoost(en, context) },
                    onUniversalAntiThrottlingGuardChange = { en -> viewModel.setUniversalAntiThrottlingGuard(en, context) },
                    onApplyGovernorPreset = { policyId, preset -> viewModel.applyGovernorPreset(preset, policyId) },
                    onSetCustomRateLimits = { policyId, upUs, downUs -> viewModel.setSchedutilRateLimits(policyId, upUs, downUs) },
                    onSetSchedLoadBoost = { lit, big -> viewModel.setSchedLoadBoost(lit, big, context) },
                    onShowSwitchInfo = { activeSwitchInfo = it }
                )
            }
            1 -> {
                // TAB 1: SYSTEM (Level 1 Presets & Level 2 Detailed Controls)
                CpuUnifiedSystemCard(
                    context = context,
                    uiState = uiState,
                    onApplySystemPreset = { preset -> viewModel.applySchedulerPreset(preset, context) },
                    onApplyCpuSetPreset = { preset -> viewModel.applyCpuSetPreset(preset, context) },
                    onToggleCpuSetCore = { group, coreId -> viewModel.toggleCpuSetCore(group, coreId, context) },
                    onSetCpuSetApplyOnBoot = { enabled -> viewModel.setCpuSetApplyOnBoot(enabled, context) },
                    onApplyCpuIdlePreset = { preset -> viewModel.applyCpuIdlePreset(preset, context) },
                    onSetCoreParkingMode = { mode -> viewModel.setCoreParkingMode(mode, uiState.cpuCores.size.coerceAtLeast(8), context) },
                    onToggleCStateDisabled = { stateIndex, disabled -> viewModel.setCpuIdleStateDisabled(stateIndex, disabled, context) },
                    onArmPllModeChange = { enabled -> viewModel.setArmPllMode(enabled) },
                    onSetIdleApplyOnBoot = { enabled -> viewModel.setCpuIdleApplyOnBoot(enabled, context) },
                    onUclampChange = { min, max ->
                        viewModel.setSchedulerTunable("uclamp_min", min.toLong(), context)
                        viewModel.setSchedulerTunable("uclamp_max", max.toLong(), context)
                    },
                    onMigrationChange = { up, down ->
                        viewModel.setSchedulerTunable("sched_upmigrate", up.toLong(), context)
                        viewModel.setSchedulerTunable("sched_downmigrate", down.toLong(), context)
                    },
                    onArchitectureModeChange = { mode -> viewModel.setSchedulerArchitectureMode(mode, context) },
                    onTopAppPreferIdleChange = { en -> viewModel.setSchedtunePreferIdle("top-app", en, context) },
                    onWorkqueuePowerEfficientChange = { en -> viewModel.setWorkqueuePowerEfficient(en, context) },
                    onBigTaskRotationChange = { en -> viewModel.setSchedulerTunable("sched_big_task_rotation", if (en) 1L else 0L, context) },
                    onCstateAwareChange = { en -> viewModel.setSchedulerTunable("sched_cstate_aware", if (en) 1L else 0L, context) },
                    onEnergyAwareChange = { en -> viewModel.setSchedulerTunable("sched_energy_aware", if (en) 1L else 0L, context) },
                    onIowaitBoostChange = { en -> viewModel.setSchedulerTunable("iowait_boost_enable", if (en) 1L else 0L, context) },
                    onResetSection = { pendingResetSection = it },
                    onResetToStandardProfile = { viewModel.resetCpuToActiveProfile(context) }
                )
            }
            2 -> {
                // TAB 2: MONITOR (Telemetry & Hardware Specs)
                CpuHardwareMonitorCard(
                    uiState = uiState,
                    onToggleCore = { core -> viewModel.setCpuCoreOnline(core.coreId, !core.isOnline) }
                )
            }
        }

        // Section Reset Confirmation Dialog
        pendingResetSection?.let { (sectionKey, sectionTitle) ->
            LynxConfirmDialog(
                title = stringResource(R.string.reset_section_title, sectionTitle),
                message = stringResource(R.string.reset_section_message, sectionTitle),
                confirmLabel = "Reset ke Default",
                onConfirm = {
                    when (sectionKey) {
                        "cpuset" -> viewModel.resetCpuSetsToOem(context)
                        "cpuidle" -> viewModel.resetCpuIdleToOem(context)
                        "scheduler" -> viewModel.resetSchedulerTunablesToOem(context)
                    }
                    pendingResetSection = null
                },
                onDismiss = { pendingResetSection = null },
                icon = Icons.Default.RestartAlt,
                accentColor = AccentOrange
            )
        }

        activeSwitchInfo?.let { info ->
            LynxSwitchInfoSheet(
                info = info,
                onDismiss = { activeSwitchInfo = null }
            )
        }
    }
}

@Composable
private fun CpuOverrideStatusBanner(
    overrideProfile: String,
    activeProfile: String,
    onResetToGlobal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgHeroSurface,
        border = BorderStroke(0.6.dp, BorderSubtle),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(AccentOrange, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.profile_override_status, "CPU", overrideProfile.uppercase(), activeProfile.uppercase()),
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp
                )
            }
            Surface(
                onClick = onResetToGlobal,
                shape = RoundedCornerShape(10.dp),
                color = AccentOrange.copy(alpha = 0.14f),
                border = BorderStroke(0.6.dp, AccentOrange.copy(alpha = 0.4f)),
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = AccentOrange,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Ikuti Global",
                        color = AccentOrange,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Backward compatibility alias for legacy call sites.
 */
@Composable
fun TuningCpuCategory(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    CpuSubscreen(uiState = uiState, viewModel = viewModel, modifier = modifier)
}

/**
 * High-performance virtualized LazyListScope items for CPU category.
 * Each card is measured and drawn independently by Compose rather than in a single monolithic layout.
 */
fun androidx.compose.foundation.lazy.LazyListScope.tuningCpuCategoryItems(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: android.content.Context,
    targetTab: Int = uiState.selectedCpuTab
) {
    val clusters = uiState.clusters
    val schedInfo = uiState.schedulerInfo

    if (targetTab in 0..1) {
        uiState.state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.CPU]?.let { overrideProfile ->
            item(key = "cpu_profile_override_status") {
                CpuOverrideStatusBanner(
                    overrideProfile = overrideProfile,
                    activeProfile = uiState.state.activeProfile,
                    onResetToGlobal = { viewModel.resetCpuToActiveProfile(context) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
        }
    }

    when (targetTab) {
        0 -> {
            item(key = "cpu_hero_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuDashboardHeroCard(uiState = uiState)
                }
            }

            val rec = uiState.cpuRecommendation
            if (rec != null && !uiState.isCpuRecommendationDismissed) {
                item(key = "cpu_recommendation_banner") {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        CpuSmartRecommendationBanner(
                            recommendation = rec,
                            onApplyRecommendation = {
                                viewModel.applyComprehensiveCpuProfile("balanced", context)
                                viewModel.dismissCpuRecommendation()
                            },
                            onDismiss = { viewModel.dismissCpuRecommendation() }
                        )
                    }
                }
            }

            item(key = "cpu_master_profile_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuMasterProfileCard(
                        uiState = uiState,
                        onApplyProfile = { profile -> viewModel.applyComprehensiveCpuProfile(profile, context) }
                    )
                }
            }

            item(key = "cpu_clusters_header") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                    CpuClusterSectionHeader(clusterCount = clusters.size)
                }
            }

            if (clusters.isEmpty()) {
                item(key = "cpu_clusters_empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        CpuClustersEmptyCard()
                    }
                }
            } else {
                items(
                    items = clusters,
                    key = { "cpu_cluster_${it.id}" },
                    contentType = { "cpu_cluster_card" }
                ) { cluster ->
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        CompactClusterRow(
                            cluster = cluster,
                            governorTunables = uiState.governorTunables,
                            cpuCores = uiState.cpuCores,
                            onFreqChange = { policyId, min, max -> viewModel.setClusterFrequency(policyId, min, max) },
                            onGovChange = { policyId, gov -> viewModel.setClusterGovernor(policyId, gov) },
                            onLoadTunables = { policyId, gov -> viewModel.loadGovernorTunables(policyId, gov) },
                            onTunableChange = { policyId, gov, k, v -> viewModel.setGovernorTunable(policyId, gov, k, v) },
                            onLockToggle = { policyId, lock, min, max -> viewModel.setClusterLock(policyId, lock, min, max) },
                            onApplyGovernorPreset = { policyId, preset -> viewModel.applyGovernorPreset(preset, policyId) },
                            onSetCustomRateLimits = { policyId, upUs, downUs -> viewModel.setSchedutilRateLimits(policyId, upUs, downUs) }
                        )
                    }
                }
            }

            item(key = "cpu_platform_hardware_card") {
                var activeSwitchInfo by remember { mutableStateOf<SwitchTweakInfo?>(null) }
                var showDeveloperDrawer by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    PlatformHardwareEngineCard(
                        schedInfo = schedInfo,
                        onPpmPolicyChange = { idx, en -> viewModel.setPpmPolicy(idx, en, context) },
                        onQcomTouchboostChange = { en -> viewModel.setQcomTouchboost(en, context) },
                        onQcomInputBoostChange = { freq, ms -> viewModel.setQcomInputBoost(freq, ms, context) },
                        onMtkInterconnectBoostChange = { en -> viewModel.setMtkInterconnectBusBoost(en, context) },
                        onMtkCpuPowerModeChange = { mode -> viewModel.setMtkCpuPowerMode(mode, context) },
                        onMtkDlptBypassChange = { en -> viewModel.setMtkDlptImaxBypass(en, context) },
                        onQcomDevfreqBusBoostChange = { en -> viewModel.setQcomDevfreqBusBoost(en, context) },
                        onUniversalBusProfileChange = { prof -> viewModel.setUniversalBusBandwidthProfile(prof, context) },
                        onUniversalTouchBoostChange = { en -> viewModel.setUniversalTouchBoost(en, context) },
                        onUniversalAntiThrottlingGuardChange = { en -> viewModel.setUniversalAntiThrottlingGuard(en, context) },
                        onSetSchedLoadBoost = { lit, big -> viewModel.setSchedLoadBoost(lit, big, context) },
                        onShowSwitchInfo = { activeSwitchInfo = it },
                        onOpenDeveloperVerification = { showDeveloperDrawer = true }
                    )
                }

                activeSwitchInfo?.let { info ->
                    LynxSwitchInfoSheet(
                        info = info,
                        onDismiss = { activeSwitchInfo = null }
                    )
                }

                if (showDeveloperDrawer) {
                    CpuDeveloperVerificationSheet(
                        uiState = uiState,
                        onDismiss = { showDeveloperDrawer = false }
                    )
                }
            }
        }
        1 -> {
            item(key = "cpu_unified_system_card") {
                var pendingResetSection by remember { mutableStateOf<Pair<String, String>?>(null) }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuUnifiedSystemCard(
                        context = context,
                        uiState = uiState,
                        onApplySystemPreset = { preset -> viewModel.applySchedulerPreset(preset, context) },
                        onApplyCpuSetPreset = { preset -> viewModel.applyCpuSetPreset(preset, context) },
                        onToggleCpuSetCore = { group, coreId -> viewModel.toggleCpuSetCore(group, coreId, context) },
                        onSetCpuSetApplyOnBoot = { enabled -> viewModel.setCpuSetApplyOnBoot(enabled, context) },
                        onApplyCpuIdlePreset = { preset -> viewModel.applyCpuIdlePreset(preset, context) },
                        onSetCoreParkingMode = { mode -> viewModel.setCoreParkingMode(mode, uiState.cpuCores.size.coerceAtLeast(8), context) },
                        onToggleCStateDisabled = { stateIndex, disabled -> viewModel.setCpuIdleStateDisabled(stateIndex, disabled, context) },
                        onArmPllModeChange = { enabled -> viewModel.setArmPllMode(enabled) },
                        onSetIdleApplyOnBoot = { enabled -> viewModel.setCpuIdleApplyOnBoot(enabled, context) },
                        onUclampChange = { min, max ->
                            viewModel.setSchedulerTunable("uclamp_min", min.toLong(), context)
                            viewModel.setSchedulerTunable("uclamp_max", max.toLong(), context)
                        },
                        onMigrationChange = { up, down ->
                            viewModel.setSchedulerTunable("sched_upmigrate", up.toLong(), context)
                            viewModel.setSchedulerTunable("sched_downmigrate", down.toLong(), context)
                        },
                        onArchitectureModeChange = { mode -> viewModel.setSchedulerArchitectureMode(mode, context) },
                        onTopAppPreferIdleChange = { en -> viewModel.setSchedtunePreferIdle("top-app", en, context) },
                        onWorkqueuePowerEfficientChange = { en -> viewModel.setWorkqueuePowerEfficient(en, context) },
                        onBigTaskRotationChange = { en -> viewModel.setSchedulerTunable("sched_big_task_rotation", if (en) 1L else 0L, context) },
                        onCstateAwareChange = { en -> viewModel.setSchedulerTunable("sched_cstate_aware", if (en) 1L else 0L, context) },
                        onEnergyAwareChange = { en -> viewModel.setSchedulerTunable("sched_energy_aware", if (en) 1L else 0L, context) },
                        onIowaitBoostChange = { en -> viewModel.setSchedulerTunable("iowait_boost_enable", if (en) 1L else 0L, context) },
                        onResetSection = { pendingResetSection = it },
                        onResetToStandardProfile = { viewModel.resetCpuToActiveProfile(context) }
                    )
                }

                pendingResetSection?.let { (sectionKey, sectionTitle) ->
                    LynxConfirmDialog(
                        title = stringResource(R.string.reset_section_title, sectionTitle),
                        message = stringResource(R.string.reset_section_message, sectionTitle),
                        confirmLabel = "Reset ke Default",
                        onConfirm = {
                            when (sectionKey) {
                                "cpuset" -> viewModel.resetCpuSetsToOem(context)
                                "cpuidle" -> viewModel.resetCpuIdleToOem(context)
                                "scheduler" -> viewModel.resetSchedulerTunablesToOem(context)
                            }
                            pendingResetSection = null
                        },
                        onDismiss = { pendingResetSection = null },
                        icon = Icons.Default.RestartAlt,
                        accentColor = AccentOrange
                    )
                }
            }
        }
        2 -> {
            item(key = "cpu_telemetry_hero_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuTelemetryHeroCard(
                        uiState = uiState,
                        onToggleCore = { core -> viewModel.setCpuCoreOnline(core.coreId, !core.isOnline) }
                    )
                }
            }

            item(key = "cpu_top_process_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    TopProcessListCard(
                        procs = uiState.topCpuProcesses,
                        clusters = uiState.clusters
                    )
                }
            }

            item(key = "cpu_topology_spec_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuTopologySpecCard(
                        socPlatform = uiState.socPlatformName,
                        socTopology = uiState.socTopology,
                        clusters = uiState.clusters,
                        siliconDetails = uiState.siliconTopologyDetails,
                        uiState = uiState
                    )
                }
            }
        }
    }
}
