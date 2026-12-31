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

    // Auto refresh CPU data on screen launch only when not yet hydrated
    LaunchedEffect(Unit) {
        if (!uiState.isCpuHydrated) {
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
                    onSetCoreParkingMode = { mode -> viewModel.setCoreParkingMode(mode, uiState.cpuCores.size.takeIf { it > 0 } ?: 8, context) },
                    onToggleCStateDisabled = { stateIndex, disabled -> viewModel.setCpuIdleStateDisabled(stateIndex, disabled, context) },
                    onArmPllModeChange = { enabled -> viewModel.setArmPllMode(enabled) },
                    onSetIdleApplyOnBoot = { enabled -> viewModel.setCpuIdleApplyOnBoot(enabled, context) },
                    onSetSchedLoadBoost = { lit, big -> viewModel.setSchedLoadBoost(lit, big, context) },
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
                    onResetToStandardProfile = { viewModel.resetCpuToActiveProfile(context) },
                    onApplyUnifiedPreset = { preset -> viewModel.applyUnifiedSystemPreset(preset, context) }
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
                accentColor = MaterialTheme.colorScheme.primary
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
    val infoAccent = MaterialTheme.colorScheme.secondary
    val infoContainer = MaterialTheme.colorScheme.secondaryContainer
    val onInfoContainer = MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(infoAccent, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.profile_override_status, "CPU", overrideProfile.uppercase(), activeProfile.uppercase()),
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
            Surface(
                onClick = onResetToGlobal,
                shape = CircleShape,
                color = infoContainer,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        tint = onInfoContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Selaraskan",
                        color = onInfoContainer,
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
                val hasOverrideBanner = uiState.state.profileOverrides.containsKey(com.noir.lynx.profiles.ProfileDomain.CPU)
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuMasterProfileCard(
                        uiState = uiState,
                        onApplyProfile = { profile -> viewModel.applyComprehensiveCpuProfile(profile, context) },
                        onResetOverride = null,
                        showLocalBadge = !hasOverrideBanner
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

            item(key = "cpu_platform_section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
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
            item(key = "cpu_system_master_card") {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuSystemMasterHeaderCard(
                        uiState = uiState,
                        onApplyUnifiedPreset = { preset -> viewModel.applyUnifiedSystemPreset(preset, context) },
                        onResetToStandardProfile = { viewModel.resetCpuToActiveProfile(context) }
                    )
                }
            }

            item(key = "cpu_system_scheduler_card") {
                var expandedScheduler by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var activeTooltip by remember { mutableStateOf<String?>(null) }
                var pendingReset by remember { mutableStateOf(false) }

                var uclampMin by remember { mutableFloatStateOf(resolveUclampPercent(schedInfo)) }
                var uclampMax by remember { mutableFloatStateOf(schedInfo.uclampMax.toFloat()) }
                var isDragging by remember { mutableStateOf(false) }
                var lastInteractionTime by remember { mutableLongStateOf(0L) }

                LaunchedEffect(schedInfo) {
                    val now = System.currentTimeMillis()
                    if (!isDragging && (now - lastInteractionTime > 3500L)) {
                        uclampMin = resolveUclampPercent(schedInfo)
                        uclampMax = schedInfo.uclampMax.toFloat()
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuSchedulerAccordion(
                        expanded = expandedScheduler,
                        onToggleExpanded = { expandedScheduler = !expandedScheduler },
                        schedInfo = schedInfo,
                        uclampMin = uclampMin,
                        uclampMax = uclampMax,
                        onUclampMinChange = {
                            isDragging = true
                            lastInteractionTime = System.currentTimeMillis()
                            uclampMin = it
                        },
                        onUclampMinChangeFinished = { min, max ->
                            isDragging = false
                            lastInteractionTime = System.currentTimeMillis()
                            viewModel.setSchedulerTunable("uclamp_min", min.toLong(), context)
                            viewModel.setSchedulerTunable("uclamp_max", max.toLong(), context)
                        },
                        onArchitectureModeChange = { mode -> viewModel.setSchedulerArchitectureMode(mode, context) },
                        onTopAppPreferIdleChange = { en -> viewModel.setSchedtunePreferIdle("top-app", en, context) },
                        onWorkqueuePowerEfficientChange = { en -> viewModel.setWorkqueuePowerEfficient(en, context) },
                        onBigTaskRotationChange = { en -> viewModel.setSchedulerTunable("sched_big_task_rotation", if (en) 1L else 0L, context) },
                        onCstateAwareChange = { en -> viewModel.setSchedulerTunable("sched_cstate_aware", if (en) 1L else 0L, context) },
                        onEnergyAwareChange = { en -> viewModel.setSchedulerTunable("sched_energy_aware", if (en) 1L else 0L, context) },
                        onIowaitBoostChange = { en -> viewModel.setSchedulerTunable("iowait_boost_enable", if (en) 1L else 0L, context) },
                        onSetSchedLoadBoost = { lit, big -> viewModel.setSchedLoadBoost(lit, big, context) },
                        onShowTooltip = { activeTooltip = it },
                        onResetSection = { pendingReset = true }
                    )
                }

                activeTooltip?.let { tipText ->
                    com.noir.lynx.designsystem.controls.LynxModalBottomSheet(
                        title = "Informasi Penjadwal Kernel",
                        subtitle = "Node aktif dan penjelasan fungsi",
                        onDismiss = { activeTooltip = null },
                        scrollableBody = true
                    ) {
                        Text(tipText, fontSize = 12.5.sp, color = TextSecondary, lineHeight = 18.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { activeTooltip = null },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Mengerti", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (pendingReset) {
                    LynxConfirmDialog(
                        title = stringResource(R.string.reset_section_title, "Penjadwal Tugas"),
                        message = stringResource(R.string.reset_section_message, "Penjadwal Tugas"),
                        confirmLabel = "Reset ke Default",
                        onConfirm = {
                            viewModel.resetSchedulerTunablesToOem(context)
                            pendingReset = false
                        },
                        onDismiss = { pendingReset = false },
                        icon = Icons.Default.RestartAlt,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item(key = "cpu_system_idle_card") {
                var expandedIdle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var showCStateSheet by remember { mutableStateOf(false) }
                var pendingReset by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuIdleEfficiencyAccordion(
                        expanded = expandedIdle,
                        onToggleExpanded = { expandedIdle = !expandedIdle },
                        cpuIdle = uiState.cpuIdle,
                        onApplyIdlePreset = { preset -> viewModel.applyCpuIdlePreset(preset, context) },
                        onSetCoreParkingMode = { mode -> viewModel.setCoreParkingMode(mode, uiState.cpuCores.size.takeIf { it > 0 } ?: 8, context) },
                        onOpenCStateSheet = { showCStateSheet = true },
                        onArmPllModeChange = { enabled -> viewModel.setArmPllMode(enabled) },
                        onSetIdleApplyOnBoot = { enabled -> viewModel.setCpuIdleApplyOnBoot(enabled, context) },
                        onResetSection = { pendingReset = true }
                    )
                }

                if (showCStateSheet) {
                    CpuIdleCStatesGranularSheet(
                        cpuIdle = uiState.cpuIdle,
                        onToggleCStateDisabled = { idx, dis -> viewModel.setCpuIdleStateDisabled(idx, dis, context) },
                        onArmPllModeChange = { enabled -> viewModel.setArmPllMode(enabled) },
                        onDismiss = { showCStateSheet = false }
                    )
                }

                if (pendingReset) {
                    LynxConfirmDialog(
                        title = stringResource(R.string.reset_section_title, "Efisiensi Daya & C-States"),
                        message = stringResource(R.string.reset_section_message, "Efisiensi Daya & C-States"),
                        confirmLabel = "Reset ke Default",
                        onConfirm = {
                            viewModel.resetCpuIdleToOem(context)
                            pendingReset = false
                        },
                        onDismiss = { pendingReset = false },
                        icon = Icons.Default.RestartAlt,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item(key = "cpu_system_cpusets_card") {
                var expandedCpuSets by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var showCpuSetSheet by remember { mutableStateOf(false) }
                var pendingReset by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    CpuSetsIsolationAccordion(
                        expanded = expandedCpuSets,
                        onToggleExpanded = { expandedCpuSets = !expandedCpuSets },
                        cpuSets = uiState.cpuSets,
                        onApplyCpuSetPreset = { preset -> viewModel.applyCpuSetPreset(preset, context) },
                        onOpenCpuSetSheet = { showCpuSetSheet = true },
                        onSetCpuSetApplyOnBoot = { enabled -> viewModel.setCpuSetApplyOnBoot(enabled, context) },
                        onResetSection = { pendingReset = true }
                    )
                }

                if (showCpuSetSheet) {
                    CpuSetsManualMatrixSheet(
                        cpuSets = uiState.cpuSets,
                        clusters = clusters,
                        onToggleCore = { group, coreId -> viewModel.toggleCpuSetCore(group, coreId, context) },
                        onDismiss = { showCpuSetSheet = false }
                    )
                }

                if (pendingReset) {
                    LynxConfirmDialog(
                        title = stringResource(R.string.reset_section_title, "Isolasi Tugas & CPU Sets"),
                        message = stringResource(R.string.reset_section_message, "Isolasi Tugas & CPU Sets"),
                        confirmLabel = "Reset ke Default",
                        onConfirm = {
                            viewModel.resetCpuSetsToOem(context)
                            pendingReset = false
                        },
                        onDismiss = { pendingReset = false },
                        icon = Icons.Default.RestartAlt,
                        accentColor = MaterialTheme.colorScheme.primary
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
