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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.util.VelocityTrackerAddPointsFix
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
import androidx.compose.foundation.LocalOverscrollConfiguration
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
    onNavigateToTuningCategory: (String) -> Unit = {},
    onNavigateToDiagnostics: () -> Unit = {}
) {
    val state = uiState.state
    val context = LocalContext.current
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
                        onNavigateToProfilesCatalog = onNavigateToProfilesCatalog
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
                            onOpenBatterySettings = { onNavigateToTuningCategory("charging") }
                        )
                    }
                    item(key = "telemetry_gauges") {
                        val archLabel = when (uiState.gpuInfo.platform) {
                            "adreno" -> "Adreno"
                            "mali_ged", "mali_kbase" -> "Mali"
                            else -> if (uiState.gpuInfo.platform.isNotBlank()) uiState.gpuInfo.platform.uppercase() else ""
                        }
                        TelemetryGaugesCard(
                            telemetry = uiState.telemetry,
                            cpuLoad = uiState.totalCpuLoadPercent,
                            gpuLoad = if (uiState.gpuInfo.gpuLoadPercent > 0) uiState.gpuInfo.gpuLoadPercent else uiState.telemetry?.gpuBusy ?: 0,
                            gpuArchLabel = archLabel,
                            clusters = uiState.clusters,
                            cpuCores = uiState.cpuCores,
                            onOpenGpu = { onNavigateToTuningCategory("gpu") },
                            onOpenCpu = { onNavigateToTuningCategory("cpu") }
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
                            onOpenMemory = { onNavigateToTuningCategory("memory") }
                        )
                    }

                    // ── Live Hardware Thermal Zones Matrix ─────────────────
                    item(key = "thermal_zones") {
                        val zones = remember(uiState.thermalZones) {
                            uiState.thermalZones.filter { it.tempC in 15f..110f }
                        }
                        LynxCard(
                            title = "Sensor Suhu Perangkat",
                            icon = Icons.Default.Thermostat,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            compact = true,
                            onClick = { onNavigateToTuningCategory("thermal") },
                            action = {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                    ) {
                                        Text(
                                            text = "Detail",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        ) {
                            if (zones.isEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Thermostat,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Sinkronisasi sensor termal kernel...",
                                        color = TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                            } else {
                                val displayZones = remember(zones) {
                                    val picked = zones.sortedWith(compareByDescending<com.noir.lynx.data.ThermalZoneInfo> {
                                        when {
                                            it.type.contains("cpu", ignoreCase = true) -> 4
                                            it.type.contains("gpu", ignoreCase = true) -> 3
                                            it.type.contains("batt", ignoreCase = true) || it.type.contains("bms", ignoreCase = true) -> 2
                                            it.type.contains("pm", ignoreCase = true) || it.type.contains("soc", ignoreCase = true) -> 1
                                            else -> 0
                                        }
                                    }).take(6)
                                    val categoryCounts = mutableMapOf<String, Int>()
                                    picked.map { zone ->
                                        val baseLabel = when {
                                            zone.type.contains("cpu", ignoreCase = true) -> "CPU"
                                            zone.type.contains("gpu", ignoreCase = true) -> "GPU"
                                            zone.type.contains("batt", ignoreCase = true) || zone.type.contains("bms", ignoreCase = true) -> "Baterai"
                                            zone.type.contains("pm", ignoreCase = true) || zone.type.contains("soc", ignoreCase = true) -> "PMIC / SoC"
                                            else -> "Bodi / Papan"
                                        }
                                        val count = (categoryCounts[baseLabel] ?: 0) + 1
                                        categoryCounts[baseLabel] = count
                                        baseLabel to zone
                                    }.let { pairs ->
                                        val totals = pairs.groupingBy { it.first }.eachCount()
                                        val seen = mutableMapOf<String, Int>()
                                        pairs.map { (base, zone) ->
                                            val label = if ((totals[base] ?: 0) > 1) {
                                                val idx = (seen[base] ?: 0) + 1
                                                seen[base] = idx
                                                when (base) {
                                                    "CPU", "GPU" -> "$base $idx"
                                                    "Bodi / Papan" -> "Bodi $idx"
                                                    else -> "$base $idx"
                                                }
                                            } else {
                                                base
                                            }
                                            label to zone
                                        }
                                    }
                                }
                                displayZones.chunked(2).forEach { row ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(bottom = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        row.forEach { (friendlyLabel, zone) ->
                                            val tempColor = when {
                                                zone.tempC >= 60f -> SemanticDanger
                                                zone.tempC >= 45f -> SemanticWarn
                                                else -> SemanticSafe
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                border = BorderStroke(0.8.dp, BorderSubtle),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = friendlyLabel,
                                                        color = TextSecondary,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                                    )
                                                    Text(
                                                        text = String.format("%.1f°C", zone.tempC),
                                                        color = tempColor,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    item(key = "dashboard_bottom_spacer") {
                        Spacer(modifier = Modifier.height(130.dp).navigationBarsPadding())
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
