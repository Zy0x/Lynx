package com.noir.lynx.ui

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.battery.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.battery.ui.dialogs.CustomCurrentLimitDialog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import android.graphics.Canvas
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.DeepTunable
import com.noir.lynx.data.TunableType
import com.noir.lynx.data.TunableOption
import com.noir.lynx.data.AppProfileRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.noir.lynx.feature.cpu.ui.*
import com.noir.lynx.feature.gpu.ui.*
import com.noir.lynx.feature.thermal.ui.*
import com.noir.lynx.feature.telemetry.ui.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.memory.ui.*
import com.noir.lynx.feature.network.ui.*
import com.noir.lynx.feature.system.ui.*
import com.noir.lynx.feature.system.model.LogCategoryTab
import com.noir.lynx.feature.system.model.KernelPanicDetails
import com.noir.lynx.feature.navigation.model.TuningCategory


/**
 * MainActivity — Lynx Kernel Manager Native App.
 *
 * Full-screen Compose UI with Luxury Cyberpunk OLED Material 3 Expressive theme.
 * Dual-Mode Root support: operates standalone on any rooted device,
 * and unlocks enhanced background features when the Lynx root module is present.
 *
 * 4-Tab Luxury Navigation:
 *   1. Dashboard (Hardware Gauges, CPU Clusters Matrix, Bento Telemetry, Quick Profiles)
 *   2. SoC Tuner (Dynamic CPU Clusters, Min/Max Frequency Sliders, Governors, Thermal Limits)
 *   3. Lynx Engine (ZRAM, Charging Bypass, Audio MMAP, Network BBR, OEM Neutralizer)
 *   4. Tools & Flasher (AnyKernel3 Flasher, Boot Backup/Restore, Storage TRIM, CCleaner)
 */

private val DASHBOARD_CPU_PREFIX_REGEX = Regex("(?i)cpu[-_]?")
private val DASHBOARD_GPU_PREFIX_REGEX = Regex("(?i)gpu[-_]?")

@Composable
fun DashboardTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    currentAccent: Color,
    dashboardLazyState: androidx.compose.foundation.lazy.LazyListState,
    dashboardFling: FlingBehavior,
    onExtremeConfirmRequired: () -> Unit,
    onNavigateToProfilesCatalog: () -> Unit = {},
    onNavigateToAutomationRules: () -> Unit = {},
    onNavigateToTuningCategory: (String) -> Unit = {},
    onNavigateToDiagnostics: () -> Unit = {}
) {
    val state = uiState.state
    val context = LocalContext.current
    val onOpenBattery = remember(onNavigateToTuningCategory) { { onNavigateToTuningCategory("charging") } }
    val onOpenGpu = remember(onNavigateToTuningCategory) { { onNavigateToTuningCategory("gpu") } }
    val onOpenCpu = remember(onNavigateToTuningCategory) { { onNavigateToTuningCategory("cpu") } }
    val onOpenMemory = remember(onNavigateToTuningCategory) { { onNavigateToTuningCategory("memory") } }
    val onOpenThermal = remember(onNavigateToTuningCategory) { { onNavigateToTuningCategory("thermal") } }
    val isDashboardScrollingProvider = remember(dashboardLazyState) {
        { dashboardLazyState.isScrollInProgress }
    }
    val scope = rememberCoroutineScope()
    var isRefreshingDashboard by remember { mutableStateOf(false) }

    LynxPullToRefreshBox(
        isRefreshing = isRefreshingDashboard,
        onRefresh = {
            if (isRefreshingDashboard) return@LynxPullToRefreshBox
            isRefreshingDashboard = true
            scope.launch {
                try {
                    viewModel.refreshState()
                    viewModel.refreshBatteryDetails(forceDeepStats = false)
                    viewModel.refreshClusters()
                    viewModel.refreshThermalZones()
                    viewModel.refreshGpuInfo()
                    delay(480L)
                } finally {
                    isRefreshingDashboard = false
                }
            }
        },
        enabled = !uiState.isCustomCurrentDialogOpen && !uiState.isCleaningRam && !uiState.isFlushingZram,
        modifier = Modifier.fillMaxSize()
    ) {
    LazyColumn(
                    state = dashboardLazyState,
                    flingBehavior = dashboardFling,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    dashboardHeaderItem(
                        uiState = uiState,
                        viewModel = viewModel,
                        currentAccent = currentAccent,
                        onExtremeConfirmRequired = onExtremeConfirmRequired,
                        onNavigateToProfilesCatalog = onNavigateToProfilesCatalog,
                        onNavigateToAutomationRules = onNavigateToAutomationRules
                    )

                    // ── Smart Crash Alert Banner (Kernel Panic / Watchdog Detection) ──
                    val panic = uiState.diagnosticHubState.kernelPanic
                    if (uiState.diagnosticHubState.hasUnreadCrashAlert && panic.isAbnormalReboot) {
                        item(key = "smart_crash_alert_banner") {
                            SmartCrashAlertCard(
                                panic = panic,
                                onDismiss = { viewModel.dismissCrashAlert() },
                                onNavigateToDiagnostics = {
                                    viewModel.selectDiagnosticTab(LogCategoryTab.KERNEL_PANIC)
                                    onNavigateToDiagnostics()
                                }
                            )
                        }
                    }

                    item(key = "charging_hero_display") {
                        val onSelectCharging = remember(viewModel) {
                            { mode: String ->
                                when (mode) {
                                    "custom" -> viewModel.openCustomCurrentDialog()
                                    "bypass" -> viewModel.setBypassCharging(true)
                                    else -> viewModel.setChargingMode(mode)
                                }
                            }
                        }
                        ChargingHeroDisplayCard(
                            battery = uiState.batteryDetails,
                            telemetry = uiState.telemetry,
                            chargingConfig = state.charging,
                            accentColor = currentAccent,
                            onSelectChargingMode = onSelectCharging,
                            onOpenBatterySettings = onOpenBattery,
                            isScrollingProvider = isDashboardScrollingProvider
                        )
                    }
                    item(key = "telemetry_gauges") {
                        val archLabel = formatDashboardGpuLabel(
                            gpuModel = uiState.graphicsCapabilities.gpuModel,
                            groundTruthGpu = uiState.graphicsCapabilities.groundTruthGpu,
                            isSpoofed = uiState.graphicsCapabilities.isSpoofed,
                            platform = uiState.gpuInfo.platform
                        )
                        TelemetryGaugesCard(
                            telemetry = uiState.telemetry,
                            cpuLoad = uiState.totalCpuLoadPercent,
                            gpuLoad = if (uiState.gpuInfo.gpuLoadPercent > 0) uiState.gpuInfo.gpuLoadPercent else uiState.telemetry?.gpuBusy ?: 0,
                            fallbackGpuFreqMhz = uiState.gpuInfo.curFreqMhz,
                            gpuArchLabel = archLabel,
                            clusters = uiState.clusters,
                            cpuCores = uiState.cpuCores,
                            onOpenGpu = onOpenGpu,
                            onOpenCpu = onOpenCpu
                        )
                    }

                    item(key = "telemetry_memory") {
                        val onClean = remember(viewModel) { { viewModel.cleanRam() } }
                        val onFlushZram = remember(viewModel) { { viewModel.flushZramToRam() } }
                        val onStopFlushZram = remember(viewModel) { { viewModel.stopFlushZramToRam() } }
                        TelemetryMemoryCard(
                            telemetry = uiState.telemetry,
                            zramAlgo = uiState.zramCompAlgorithm,
                            onCleanRam = onClean,
                            isCleaningRam = uiState.isCleaningRam,
                            onFlushZram = onFlushZram,
                            onStopFlushZram = onStopFlushZram,
                            isFlushingZram = uiState.isFlushingZram,
                            zramFlushProgress = uiState.zramFlushProgress,
                            onOpenMemory = onOpenMemory
                        )
                    }

                    // ── Live Hardware Thermal Zones Matrix ─────────────────
                    item(key = "thermal_zones") {
                        TelemetryThermalCard(
                            thermalZones = uiState.thermalZones,
                            fallbackBatteryTempC = uiState.batteryDetails?.tempC,
                            onOpenThermal = onOpenThermal
                        )
                    }

                    item(key = "dashboard_bottom_spacer") {
                        Spacer(modifier = Modifier.height(130.dp).navigationBarsPadding())
                    }
                }
    }

                if (uiState.isCustomCurrentDialogOpen) {
                    CustomCurrentLimitDialog(
                        currentLimitMa = state.charging.limitCurrentMa,
                        onConfirm = { viewModel.setCustomCurrentLimit(it) },
                        onDismiss = { viewModel.closeCustomCurrentDialog() }
                    )
                }
}

@Composable
private fun SmartCrashAlertCard(
    panic: KernelPanicDetails,
    onDismiss: () -> Unit,
    onNavigateToDiagnostics: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AccentRed.copy(alpha = 0.2f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = AccentRed,
                            modifier = Modifier.size(6.dp)
                        ) {}
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "BOOT ULANG TIDAK WAJAR",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentRed,
                            letterSpacing = 0.5.sp
                        )
                    }
                    Text(
                        text = panic.bootReason.ifBlank { "Reboot Abnormal" },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup Peringatan"),
                        tint = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (panic.panicSignature.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, AccentRed.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = panic.panicSignature,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Kernel mencatat kejadian crash/panic sebelum boot ulang. Log forensik telah diarsipkan untuk analisis.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                lineHeight = 15.sp
            )

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onNavigateToDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentRed.copy(alpha = 0.25f),
                    contentColor = AccentRed
                ),
                border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.6f))
            ) {
                Icon(
                    imageVector = Icons.Default.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Buka Forensik & Analisis Crash",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private val ADRENO_COMPACT_REGEX = Regex("(?i)Adreno\\s*(\\d{3,4})(?:v\\d+)?")
private val WHITESPACE_REGEX = Regex("\\s+")

private fun normalizeDashboardGpuName(raw: String): String {
    val stripped = raw
        .replace("(TM)", "", ignoreCase = true)
        .replace("(R)", "", ignoreCase = true)
        .replace("™", "")
        .replace("®", "")
        .replace(WHITESPACE_REGEX, " ")
        .trim()
        .removePrefix("Qualcomm ")
        .removePrefix("ARM ")
        .trim()
    val noSuffix = if (stripped.endsWith(" GPU", ignoreCase = true)) {
        stripped.dropLast(4).trim()
    } else {
        stripped
    }
    return ADRENO_COMPACT_REGEX.replace(noSuffix) { "Adreno ${it.groupValues[1]}" }
        .replace(WHITESPACE_REGEX, " ")
        .trim()
}

private fun isSpecificGpuName(name: String): Boolean {
    val norm = name.trim().lowercase()
    return norm.isNotEmpty() &&
        norm != "generic gpu" &&
        norm != "unknown" &&
        norm != "arm mali gpu" &&
        norm != "qualcomm adreno gpu"
}

internal fun formatDashboardGpuLabel(
    gpuModel: String,
    groundTruthGpu: String,
    isSpoofed: Boolean,
    platform: String
): String {
    if (!isSpoofed && isSpecificGpuName(gpuModel)) {
        return normalizeDashboardGpuName(gpuModel)
    }
    if (isSpecificGpuName(groundTruthGpu)) {
        return normalizeDashboardGpuName(groundTruthGpu)
    }
    return when (platform) {
        "adreno" -> "Adreno"
        "mali_ged", "mali_kbase" -> "Mali"
        else -> if (platform.isNotBlank()) platform.uppercase() else ""
    }
}
