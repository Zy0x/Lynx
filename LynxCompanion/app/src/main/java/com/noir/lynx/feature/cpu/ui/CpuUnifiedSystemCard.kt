package com.noir.lynx.feature.cpu.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.SafeSlider
import com.noir.lynx.designsystem.theme.*

/**
 * CpuUnifiedSystemCard — Redesigned Master System & Core Scheduler Experience.
 *
 * Architecture & Design Standards:
 * 1. Unified Master Hero: Status alignment with baseline profile & 1-click harmonized system presets.
 * 2. Integrated Accordions: Consistent with Tab Performa's Cluster and Advanced sections.
 * 3. Anti-AI-Slop & Anti-Cognitive Load: Sentence-case headers, calibrated dark palette, human-friendly explanations.
 * 4. Touch-First: 48dp target sizes, clear visual feedback, smooth spring accordions.
 */
@Composable
fun CpuUnifiedSystemCard(
    context: Context,
    uiState: LynxUiState,
    onApplySystemPreset: (String) -> Unit,
    onApplyCpuSetPreset: (String) -> Unit,
    onToggleCpuSetCore: (String, Int) -> Unit,
    onSetCpuSetApplyOnBoot: (Boolean) -> Unit,
    onApplyCpuIdlePreset: (String) -> Unit,
    onSetCoreParkingMode: (String) -> Unit,
    onToggleCStateDisabled: (Int, Boolean) -> Unit,
    onArmPllModeChange: (Boolean) -> Unit,
    onSetIdleApplyOnBoot: (Boolean) -> Unit,
    onUclampChange: (Float, Float) -> Unit,
    onMigrationChange: (Float, Float) -> Unit,
    onArchitectureModeChange: (String) -> Unit = {},
    onTopAppPreferIdleChange: (Boolean) -> Unit = {},
    onWorkqueuePowerEfficientChange: (Boolean) -> Unit = {},
    onBigTaskRotationChange: (Boolean) -> Unit = {},
    onCstateAwareChange: (Boolean) -> Unit = {},
    onEnergyAwareChange: (Boolean) -> Unit = {},
    onIowaitBoostChange: (Boolean) -> Unit = {},
    onResetSection: (Pair<String, String>) -> Unit,
    onResetToStandardProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val schedInfo = uiState.schedulerInfo
    val cpuIdle = uiState.cpuIdle
    val cpuSets = uiState.cpuSets
    val clusters = uiState.clusters

    var expandedScheduler by rememberSaveable { mutableStateOf(true) }
    var expandedIdle by rememberSaveable { mutableStateOf(false) }
    var expandedCpuSets by rememberSaveable { mutableStateOf(false) }

    var showCStateSheet by remember { mutableStateOf(false) }
    var showCpuSetSheet by remember { mutableStateOf(false) }
    var activeTooltip by remember { mutableStateOf<String?>(null) }

    // Uclamp calculation & state
    val resolveBoostPct: (SchedulerInfo) -> Float = { info ->
        when {
            info.isUclampSupported && info.uclampMin > 100 ->
                ((info.uclampMin * 100f) / 1024f).coerceIn(0f, 100f)
            info.uclampMin in 0..100 -> info.uclampMin.toFloat()
            info.topAppSchedtuneBoost in 0..100 -> info.topAppSchedtuneBoost.toFloat()
            else -> 0f
        }
    }
    var uclampMin by remember { mutableFloatStateOf(resolveBoostPct(schedInfo)) }
    var uclampMax by remember { mutableFloatStateOf(schedInfo.uclampMax.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var lastInteractionTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(schedInfo) {
        val now = System.currentTimeMillis()
        if (!isDragging && (now - lastInteractionTime > 3500L)) {
            uclampMin = resolveBoostPct(schedInfo)
            uclampMax = schedInfo.uclampMax.toFloat()
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val primaryAccent = MaterialTheme.colorScheme.primary
        // ── 1. Master System Header & Harmonized Presets ──────────
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = BgHeroSurface,
            border = BorderStroke(0.8.dp, Brush.verticalGradient(listOf(BorderGlass, BorderSubtle))),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val masterProfile = uiState.cpuComprehensiveProfile.lowercase()
                val masterLabel = when (masterProfile) {
                    "battery" -> "Mode Hemat Daya"
                    "performance", "gaming" -> "Mode Performa Gaming"
                    "extreme" -> "Mode Ekstrem Unrestricted"
                    else -> "Mode Seimbang Optimal"
                }
                val masterAccent = when (masterProfile) {
                    "battery" -> AccentGreen
                    "performance", "gaming" -> AccentOrange
                    "extreme" -> AccentRed
                    else -> primaryAccent
                }
                val isModified = uiState.isCpuModified

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isModified) AccentOrange.copy(alpha = 0.14f) else masterAccent.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, if (isModified) AccentOrange.copy(alpha = 0.35f) else masterAccent.copy(alpha = 0.35f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SettingsSuggest,
                                    contentDescription = null,
                                    tint = if (isModified) AccentOrange else masterAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Sistem & Penjadwal Inti",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (isModified) "Parameter disesuaikan manual" else "Selaras dengan $masterLabel",
                                fontSize = 11.sp,
                                color = if (isModified) AccentOrange else TextSecondary
                            )
                        }
                    }

                    if (isModified) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onResetToStandardProfile()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = AccentOrange.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, AccentOrange.copy(alpha = 0.45f)),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = AccentOrange, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset Baseline", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AccentOrange)
                            }
                        }
                    }
                }

                // 2x2 Harmonized System Presets Grid (>= 48dp touch targets)
                val systemPresets = listOf(
                    Triple("battery", "Hemat Daya", AccentGreen),
                    Triple("balanced", "Seimbang", primaryAccent),
                    Triple("gaming", "Responsif", AccentOrange),
                    Triple("extreme", "Maksimal", AccentRed)
                )
                val activeSysKey = when {
                    schedInfo.activePreset.isNotBlank() -> schedInfo.activePreset.lowercase()
                    masterProfile in listOf("battery", "balanced", "performance", "gaming", "extreme") ->
                        if (masterProfile == "performance") "gaming" else masterProfile
                    else -> "balanced"
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    systemPresets.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { (presetKey, presetLabel, presetColor) ->
                                val isSelected = activeSysKey == presetKey || (presetKey == "gaming" && activeSysKey == "performance")
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onApplySystemPreset(presetKey)
                                        onApplyCpuIdlePreset(if (presetKey == "extreme") "gaming" else presetKey)
                                        onApplyCpuSetPreset(if (presetKey == "extreme") "gaming" else presetKey)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) presetColor.copy(alpha = 0.18f) else BgSurfaceLowest,
                                    border = BorderStroke(if (isSelected) 1.2.dp else 0.6.dp, if (isSelected) presetColor else BorderSubtle),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                                        Text(
                                            text = presetLabel,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) presetColor else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 2. Accordion 1: Penjadwal Tugas & EAS Boost ──────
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
                onUclampChange(min, max)
            },
            onArchitectureModeChange = onArchitectureModeChange,
            onTopAppPreferIdleChange = onTopAppPreferIdleChange,
            onWorkqueuePowerEfficientChange = onWorkqueuePowerEfficientChange,
            onBigTaskRotationChange = onBigTaskRotationChange,
            onCstateAwareChange = onCstateAwareChange,
            onEnergyAwareChange = onEnergyAwareChange,
            onIowaitBoostChange = onIowaitBoostChange,
            onShowTooltip = { activeTooltip = it },
            onResetSection = { onResetSection("scheduler" to "Penjadwal Tugas") }
        )

        // ── 3. Accordion 2: Efisiensi Daya & C-States ────────
        CpuIdleEfficiencyAccordion(
            expanded = expandedIdle,
            onToggleExpanded = { expandedIdle = !expandedIdle },
            cpuIdle = cpuIdle,
            onApplyIdlePreset = onApplyCpuIdlePreset,
            onSetCoreParkingMode = onSetCoreParkingMode,
            onOpenCStateSheet = { showCStateSheet = true },
            onArmPllModeChange = onArmPllModeChange,
            onSetIdleApplyOnBoot = onSetIdleApplyOnBoot,
            onResetSection = { onResetSection("cpuidle" to "Efisiensi Daya & C-States") }
        )

        // ── 4. Accordion 3: Isolasi Tugas & CPU Sets ─────────
        CpuSetsIsolationAccordion(
            expanded = expandedCpuSets,
            onToggleExpanded = { expandedCpuSets = !expandedCpuSets },
            cpuSets = cpuSets,
            onApplyCpuSetPreset = onApplyCpuSetPreset,
            onOpenCpuSetSheet = { showCpuSetSheet = true },
            onSetCpuSetApplyOnBoot = onSetCpuSetApplyOnBoot,
            onResetSection = { onResetSection("cpuset" to "Isolasi Tugas & CPU Sets") }
        )
    }

    // Technical Tooltip Dialog
    if (activeTooltip != null) {
        AlertDialog(
            onDismissRequest = { activeTooltip = null },
            containerColor = BgModalSheet,
            title = { Text("Informasi Kernel Hardware", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(activeTooltip!!, fontSize = 12.5.sp, color = TextSecondary, lineHeight = 18.sp) },
            confirmButton = {
                TextButton(
                    onClick = { activeTooltip = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    // Granular C-States Bottom Sheet
    if (showCStateSheet) {
        CpuIdleCStatesGranularSheet(
            cpuIdle = cpuIdle,
            onToggleCStateDisabled = { idx, dis -> onToggleCStateDisabled(idx, dis) },
            onArmPllModeChange = onArmPllModeChange,
            onDismiss = { showCStateSheet = false }
        )
    }

    // Manual CPU Sets Matrix Bottom Sheet
    if (showCpuSetSheet) {
        CpuSetsManualMatrixSheet(
            cpuSets = cpuSets,
            clusters = clusters,
            onToggleCore = onToggleCpuSetCore,
            onDismiss = { showCpuSetSheet = false }
        )
    }
}
