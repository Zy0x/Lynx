package com.noir.lynx.feature.cpu.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*

internal fun resolveUclampPercent(info: SchedulerInfo): Float = when {
    info.isUclampSupported && info.uclampMin > 100 ->
        ((info.uclampMin * 100f) / 1024f).coerceIn(0f, 100f)
    info.uclampMin in 0..100 -> info.uclampMin.toFloat()
    info.topAppSchedtuneBoost in 0..100 -> info.topAppSchedtuneBoost.toFloat()
    else -> 0f
}

/**
 * Strip status tenang untuk Tab Sistem (menggantikan grid preset duplikat).
 * Menghindari kebingungan antara profil utama di Tab Performa vs pengaturan sistem mendalam.
 */
@Composable
fun CpuSystemMasterHeaderCard(
    uiState: LynxUiState,
    @Suppress("UNUSED_PARAMETER") onApplyUnifiedPreset: (String) -> Unit = {},
    onResetToStandardProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val masterProfile = uiState.cpuComprehensiveProfile.lowercase()
    val masterLabel = when (masterProfile) {
        "battery" -> "Hemat Daya"
        "performance", "gaming" -> "Performa"
        "extreme" -> "Ekstrem"
        else -> "Seimbang"
    }
    val isModified = uiState.isCpuModified
    val tileBg = when {
        isModified -> MaterialTheme.colorScheme.secondaryContainer
        masterProfile == "extreme" -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val tileFg = when {
        isModified -> MaterialTheme.colorScheme.onSecondaryContainer
        masterProfile == "extreme" -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tileBg,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.SettingsSuggest,
                            contentDescription = null,
                            tint = tileFg,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (isModified) "Penyetelan Sistem Lokal Aktif" else "Selaras dengan Profil $masterLabel",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Penjadwal tugas, istirahat inti, dan alokasi aplikasi tanpa mengubah profil utama.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary
                    )
                }
            }

            if (isModified) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResetToStandardProfile()
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Selaraskan", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

/**
 * Backward-compatibility non-virtualized container (delegates to the modular cards).
 */
@Composable
fun CpuUnifiedSystemCard(
    @Suppress("UNUSED_PARAMETER") context: Context,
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
    @Suppress("UNUSED_PARAMETER") onMigrationChange: (Float, Float) -> Unit,
    onArchitectureModeChange: (String) -> Unit = {},
    onTopAppPreferIdleChange: (Boolean) -> Unit = {},
    onWorkqueuePowerEfficientChange: (Boolean) -> Unit = {},
    onBigTaskRotationChange: (Boolean) -> Unit = {},
    onCstateAwareChange: (Boolean) -> Unit = {},
    onEnergyAwareChange: (Boolean) -> Unit = {},
    onIowaitBoostChange: (Boolean) -> Unit = {},
    onSetSchedLoadBoost: (Int, Int) -> Unit = { _, _ -> },
    onResetSection: (Pair<String, String>) -> Unit,
    onResetToStandardProfile: () -> Unit = {},
    onApplyUnifiedPreset: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val schedInfo = uiState.schedulerInfo
    val cpuIdle = uiState.cpuIdle
    val cpuSets = uiState.cpuSets
    val clusters = uiState.clusters

    var expandedScheduler by rememberSaveable { mutableStateOf(false) }
    var expandedIdle by rememberSaveable { mutableStateOf(false) }
    var expandedCpuSets by rememberSaveable { mutableStateOf(false) }

    var showCStateSheet by remember { mutableStateOf(false) }
    var showCpuSetSheet by remember { mutableStateOf(false) }
    var activeTooltip by remember { mutableStateOf<String?>(null) }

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

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CpuSystemMasterHeaderCard(
            uiState = uiState,
            onApplyUnifiedPreset = onApplyUnifiedPreset ?: { presetKey ->
                onApplySystemPreset(presetKey)
                onApplyCpuIdlePreset(if (presetKey == "extreme") "gaming" else presetKey)
                onApplyCpuSetPreset(if (presetKey == "extreme") "gaming" else presetKey)
            },
            onResetToStandardProfile = onResetToStandardProfile
        )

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
            onSetSchedLoadBoost = onSetSchedLoadBoost,
            onShowTooltip = { activeTooltip = it },
            onResetSection = { onResetSection("scheduler" to "Penjadwal Tugas") }
        )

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

    activeTooltip?.let { tooltip ->
        com.noir.lynx.designsystem.controls.LynxModalBottomSheet(
            title = "Informasi Penjadwal Kernel",
            subtitle = "Node aktif dan penjelasan fungsi",
            onDismiss = { activeTooltip = null },
            scrollableBody = true
        ) {
            Text(tooltip, fontSize = 12.5.sp, color = TextSecondary, lineHeight = 18.sp)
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

    if (showCStateSheet) {
        CpuIdleCStatesGranularSheet(
            cpuIdle = cpuIdle,
            onToggleCStateDisabled = { idx, dis -> onToggleCStateDisabled(idx, dis) },
            onArmPllModeChange = onArmPllModeChange,
            onDismiss = { showCStateSheet = false }
        )
    }

    if (showCpuSetSheet) {
        CpuSetsManualMatrixSheet(
            cpuSets = cpuSets,
            clusters = clusters,
            onToggleCore = onToggleCpuSetCore,
            onDismiss = { showCpuSetSheet = false }
        )
    }
}
