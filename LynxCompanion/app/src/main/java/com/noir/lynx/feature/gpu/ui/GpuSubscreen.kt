package com.noir.lynx.feature.gpu.ui

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.noir.lynx.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.BgElevated
import com.noir.lynx.designsystem.theme.BgHeroSurface
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextPrimary
import com.noir.lynx.designsystem.theme.TextSecondary
import com.noir.lynx.designsystem.theme.rememberFluidFlingBehavior
import com.noir.lynx.ui.*

/**
 * Lazy items list scope for GPU & Display Category.
 */
fun LazyListScope.tuningGpuCategoryItems(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    targetTab: Int = uiState.selectedGpuTab,
    onOpenStressTest: () -> Unit = {}
) {
    val state = uiState.state
    val gpu = uiState.gpuInfo
    val graphics = uiState.graphicsHwui
    val gpuOverride = state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.GPU]
        ?: state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.GRAPHICS]

    when (targetTab) {
        0 -> {
            item(key = "gpu_silicon_init") {
                LaunchedEffect(Unit) {
                    viewModel.refreshGpuSilicon()
                }
            }
            // ── TAB 0: TUNING ──
            // ── SECTION 1: PROFIL & CLOCK OPP ──
            item(key = "section_header_profiles_clock") {
                GpuSectionHeader(
                    title = "Profil & Clock OPP",
                    subtitle = "Harmoni preset performa & kontrol frekuensi clock fisik",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "PRESET & TUNER"
                )
            }

            // 1. One-Click GPU Quick Profiles (Harmonic Presets)
            item(key = "gpu_quick_profiles") {
                GpuQuickProfilesCard(
                    activeProfile = gpu.activeProfile,
                    onSelectProfile = { viewModel.applyGpuProfile(it, context) }
                )
            }

            gpuOverride?.let { overrideProfile ->
                item(key = "gpu_profile_override_status") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgHeroSurface,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.profile_override_status, "GPU", overrideProfile.uppercase(), state.activeProfile.uppercase()),
                                color = TextSecondary.copy(alpha = 0.85f),
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { viewModel.resetGpuProfileToMaster(context) },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text("Ikuti Global", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // 2. Master GPU Tuner & Telemetri Card (Dual-Pill Clock, Lock, Waveform, & Micro-Tiles)
            item(key = "gpu_master_tuner") {
                val renderer = graphics.hwuiRenderer.replace("skia", "").uppercase()
                GpuMasterTunerCard(
                    gpu = gpu,
                    renderer = renderer,
                    onSetFreq = { minMhz, maxMhz -> viewModel.setGpuFreq(minMhz, maxMhz) },
                    onSetLock = { locked -> viewModel.setGpuLock(locked) }
                )
            }

            // ── SECTION 2: DRIVER HARDWARE KERNEL (COLLAPSIBLE ACCORDION) ──
            item(key = "gpu_accordion_kernel_hardware") {
                val kernelSub = when {
                    gpu.activeBackendName.isNotBlank() -> "${gpu.activeBackendName} • Preemption & Power Collapse"
                    gpu.platform == "adreno" -> "Qualcomm Adreno KGSL • Preemption & Power Collapse"
                    gpu.platform == "mali_ged" -> "MediaTek GED • DVFS & Frame Pacing"
                    else -> "Akselerasi silikon SoC, preemption, power collapse & scheduling"
                }
                GpuCollapsibleSection(
                    title = "Driver Hardware Kernel",
                    subtitle = kernelSub,
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "KERNEL HAL",
                    defaultExpanded = false
                ) {
                    AdaptiveGpuHardwareCard(
                        gpu = gpu,
                        silicon = uiState.gpuSilicon,
                        wrapInCard = false,
                        onSetFeature = { feature, targetVal -> viewModel.setGpuFeature(feature, targetVal) },
                        onSetBusAlwaysOn = { viewModel.setGpuBusAlwaysOn(it) },
                        onSetIdleTimer = { viewModel.setGpuIdleTimer(it) },
                        onSetThermalBypass = { viewModel.setGpuThermalBypass(it) },
                        onSetAdrenoPwrLevel = { viewModel.setAdrenoPwrLevel(it) },
                        onSetAdrenoTzTargetLoad = { viewModel.setAdrenoTzTargetLoad(it) },
                        onSetAdrenoForceRail = { viewModel.setAdrenoForceRail(it) },
                        onSetFramePacing = { viewModel.setGpuFramePacing(it) },
                        onSetFpsgoUltraRescue = { viewModel.setFpsgoUltraRescue(it) },
                        onSetMaliDvfsMargin = { viewModel.setMaliDvfsMargin(it) },
                        onSetMaliCoreMask = { viewModel.setMaliCoreMask(it) },
                        onSetMaliPowerPolicy = { viewModel.setMaliPowerPolicy(it) },
                        onSetGovernor = { viewModel.setGpuGovernor(it) },
                        onSetSptpPc = { viewModel.setGpuSptpPc(it) },
                        onSetSkipSaveRestore = { viewModel.setGpuSkipSaveRestore(it) },
                        onSetPreemptLevel = { viewModel.setGpuPreemptLevel(it) },
                        onSetWakeNice = { viewModel.setGpuWakeNice(it) },
                        onSetMinPwrLevel = { viewModel.setGpuMinPwrLevel(it) },
                        onSetGpuLlcSlice = { viewModel.setGpuLlcSlice(it) }
                    )
                }
            }

            // ── SECTION 3: COMPOSITOR & PIPELINE HWUI (COLLAPSIBLE ACCORDION) ──
            item(key = "gpu_accordion_compositor_pipeline") {
                GpuCollapsibleSection(
                    title = "Compositor & Pipeline HWUI",
                    subtitle = "Backend render Vulkan, buffer swapchain & shader cache",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "RENDER ENGINE",
                    defaultExpanded = false
                ) {
                    GraphicsDriverHwuiCard(
                        graphics = graphics,
                        silicon = uiState.gpuSilicon,
                        onSetGameDriver = { mode -> viewModel.setUpdatableGameDriver(mode) },
                        onSetRenderer = { backend -> viewModel.setHwuiRenderer(backend) },
                        onSetLatch = { latch -> viewModel.setSurfaceFlingerLatch(latch) },
                        onSetDisableBackpressure = { viewModel.setSurfaceFlingerDisableBackpressure(it) },
                        onSetMsaa = { msaa -> viewModel.setForceMsaa(msaa) },
                        onSetOemShield = { shield -> viewModel.setOemThrottlerShield(shield) },
                        onRefreshShaderCache = { viewModel.refreshGraphicsHwui() },
                        onSetTextureCacheSize = { mb -> viewModel.setTextureCacheSize(mb) },
                        onSetAsyncShaderPipeline = { enabled -> viewModel.setAsyncShaderPipeline(enabled) },
                        onSetPureHwVsync = { enabled -> viewModel.setPureHwVsync(enabled) },
                        onSetEglMultifileCache = { enabled -> viewModel.setEglMultifileBlobCache(enabled) },
                        onSetHwuiHintManager = { enabled -> viewModel.setHwuiHintManager(enabled) },
                        onSetHwuiSkipEmptyDamage = { enabled -> viewModel.setHwuiSkipEmptyDamage(enabled) }
                    )
                    GpuShaderRebuilderCard(wrapInCard = false)
                }
            }

            // ── SECTION 4: PENGATURAN PER-APLIKASI (COLLAPSIBLE ACCORDION) ──
            item(key = "gpu_accordion_per_app_hub") {
                GpuCollapsibleSection(
                    title = "Pengaturan Per-Aplikasi",
                    subtitle = "Konfigurasi driver grafis & refresh rate spesifik per-paket",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "GAME & EMULATOR HUB",
                    defaultExpanded = false
                ) {
                    val isZygiskActive by produceState<Boolean?>(initialValue = null) {
                        value = com.noir.lynx.data.LynxGraphicsEngineRepository.detectZygiskActive()
                    }
                    PerAppGraphicsHubCard(
                        rules = uiState.perAppGraphicsRules,
                        installedApps = uiState.installedAppList,
                        supportedRates = uiState.supportedRefreshRates.ifEmpty { listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60) },
                        isAngleSupported = graphics.isAngleSupported,
                        isGameDriverSupported = graphics.isGameDriverSupported,
                        installedDriverPackages = graphics.installedDriverPackages,
                        onSaveRule = { rule -> viewModel.savePerAppGraphicsRule(rule, context) },
                        onDeleteRule = { pkg -> viewModel.deletePerAppGraphicsRule(pkg, context) },
                        isZygiskActive = isZygiskActive
                    )
                }
            }
        }
        1 -> {
            // ── TAB 1: LAYAR (REFRESH RATE & RENDER SCALE) ──
            item(key = "display_hero_card") {
                DisplayHeroCard(uiState = uiState)
            }

            // ── SECTION 1: REFRESH RATE & SKALA RENDER ──
            item(key = "section_header_display_refresh") {
                GpuSectionHeader(
                    title = "Refresh Rate & Skala Render",
                    subtitle = "Mode fisik panel HWC, Auto Dynamic, FPS Unlocker & Render Scale",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "DISPLAY HZ"
                )
            }

            // Display Refresh Rate & Scale Card
            item(key = "gpu_display_refresh") {
                DisplayRefreshRateTouchCard(
                    currentHz = if (uiState.displayRefreshRate > 0) uiState.displayRefreshRate else 60,
                    isAuto = uiState.isAutoRefreshRate,
                    supportedRates = uiState.supportedRefreshRates.ifEmpty { listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60) },
                    dcDimmingSupported = graphics.isDcDimmingSupported,
                    dcDimmingEnabled = graphics.dcDimmingEnabled,
                    isEsportsDownscaleActive = graphics.isEsportsDownscaleActive,
                    nativeResolution = graphics.nativeResolution,
                    activeResolution = graphics.activeResolution,
                    forcedFpsUnlockerHz = uiState.forcedFpsUnlockerHz,
                    onSetRefreshRate = { hz, isAuto -> viewModel.setDisplayRefreshRate(hz, isAuto) },
                    onSetDcDimming = { viewModel.setDcDimming(it) },
                    onSetRenderScale = { preset -> viewModel.setDisplayRenderScale(preset) },
                    onSetForcedFpsUnlocker = { fps -> viewModel.setForcedFpsUnlocker(fps) },
                    onLiveRateChanged = { hz -> viewModel.updateLiveRefreshRate(hz) }
                )
            }

            item(key = "section_header_touch_precision") {
                GpuSectionHeader(
                    title = "Touch Micro-Sense & Presisi",
                    subtitle = "Sensitivitas mikro Novatek, pelindung bezel, SPI clock & IRQ Big-Core",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "TOUCH HAL"
                )
            }

            item(key = "gpu_touch_precision") {
                TouchPrecisionCalibrationCard(context = context)
            }

            // Kernel KCAL Hardware Card (If supported by kernel)
            if (uiState.displayCalibration.isKcalSupported) {
                item(key = "gpu_kcal_hardware") {
                    KcalHardwareCard(
                        displayCalibration = uiState.displayCalibration,
                        onSetKcal = { en, r, g, b, sat, v, c, h ->
                            viewModel.setKcalParams(en, r, g, b, sat, v, c, h)
                        }
                    )
                }
            }
        }
        2 -> {
            // ── TAB 2: LAB (PERFORMANCE LAB & FRAME ANALYSIS) ──
            // ── SECTION: ANALISIS FRAME SURFACEFLINGER ──
            item(key = "section_header_blast_recorder") {
                GpuSectionHeader(
                    title = "Analisis Frame SurfaceFlinger",
                    subtitle = "Perekam frame BLAST, kalkulasi jank 1% low & log sesi",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "BLAST RECORDER"
                )
            }

            item(key = "gpu_lab_record") {
                LabRecordCard(
                    isRecording = uiState.isLabRecording,
                    onStartRecording = { viewModel.startLabRecording(it) },
                    onStopRecording = { viewModel.stopLabRecording(context) }
                )
            }

            if (uiState.lastLabReport != null) {
                item(key = "gpu_session_summary") {
                    SessionSummaryCard(
                        report = uiState.lastLabReport,
                        onExportCsv = { viewModel.exportLabReport(context, uiState.lastLabReport) }
                    )
                }
                item(key = "gpu_drop_analysis") {
                    DropAnalysisCard(report = uiState.lastLabReport)
                }
            }

            item(key = "gpu_session_history") {
                SessionHistoryList(
                    sessions = uiState.savedLabSessions,
                    onSelectSession = { session ->
                        viewModel.selectLabReport(session)
                    }
                )
            }
        }
        3 -> {
            // ── TAB 3: INFO (UNIFIED HARDWARE & COMPOSITOR DIAGNOSTICS) ──
            item(key = "gpu_info_silicon_identity") {
                GpuSiliconIdentityCard(
                    caps = uiState.graphicsCapabilities,
                    onRefresh = {
                        viewModel.refreshGraphicsCapabilities()
                        viewModel.refreshDisplayPipeline()
                        viewModel.refreshGpuInfo()
                    }
                )
            }
            item(key = "gpu_info_opp_table") {
                GpuOppTableCard(gpuInfo = uiState.gpuInfo)
            }
            item(key = "gpu_info_display_telemetry") {
                DisplayTelemetryCard(
                    caps = uiState.graphicsCapabilities,
                    currentHz = if (uiState.displayRefreshRate > 0) uiState.displayRefreshRate else 60
                )
            }
            item(key = "gpu_info_compositor_pipeline") {
                CompositorPipelineCard(pipeline = uiState.displayPipeline)
            }
            item(key = "gpu_info_kernel_nodes") {
                KernelNodesInspectorCard(caps = uiState.graphicsCapabilities)
            }
        }
    }
}

/**
 * Subscreen 2: GPU & Display Category Composable
 */
@Composable
fun GpuSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Auto refresh data on load
    LaunchedEffect(Unit) {
        viewModel.refreshGpuInfo(); viewModel.refreshGpuSilicon(); viewModel.refreshGraphicsHwui()
        viewModel.refreshDisplayRefreshRate(); viewModel.refreshDisplayCalibration()
        viewModel.refreshGraphicsCapabilities(); viewModel.refreshDisplayPipeline()
        viewModel.refreshSavedLabSessions(context)
        viewModel.loadPerAppGraphicsRules(context); viewModel.refreshInstalledApps()
    }

    val lazyState = rememberLazyListState()
    val fling = rememberFluidFlingBehavior()
    LazyColumn(
        state = lazyState,
        flingBehavior = fling,
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        tuningGpuCategoryItems(
            uiState = uiState,
            viewModel = viewModel,
            context = context
        )
        item(key = "gpu_standalone_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
        }
    }
}

/**
 * Backward compatibility alias for legacy call sites.
 */
@Composable
fun TuningGpuCategory(uiState: LynxUiState, viewModel: LynxViewModel, modifier: Modifier = Modifier) =
    GpuSubscreen(uiState = uiState, viewModel = viewModel, modifier = modifier)

/**
 * Clean Cyberpunk section header for GPU & Display architecture domains.
 * Typographic anchor with accent pillar and category badge.
 */
@Composable
fun GpuSectionHeader(
    title: String,
    subtitle: String,
    accentColor: Color,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TextSecondary.copy(alpha = 0.5f))
            )
            Column {
                Text(
                    text = title.uppercase(),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = subtitle,
                    color = TextSecondary.copy(alpha = 0.78f),
                    fontSize = 11.sp
                )
            }
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = BgElevated,
                border = BorderStroke(0.6.dp, BorderSubtle)
            ) {
                Text(
                    text = badge,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/**
 * Interactive Collapsible Accordion Section Card for GPU Architecture Domains.
 * Minimizes visual clutter & scroll fatigue with smooth vertical expand/collapse.
 */
@Composable
fun GpuCollapsibleSection(
    title: String,
    subtitle: String,
    accentColor: Color,
    badge: String? = null,
    defaultExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var isExpanded by rememberSaveable { mutableStateOf(defaultExpanded) }
    val haptic = LocalHapticFeedback.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "accordion_chevron"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BgHeroSurface,
        border = BorderStroke(
            0.8.dp,
            if (isExpanded) accentColor.copy(alpha = 0.35f) else BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isExpanded = !isExpanded
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 20.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isExpanded) accentColor else TextSecondary.copy(alpha = 0.5f))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title.uppercase(),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = if (isExpanded) subtitle else "Ketuk untuk membuka panel pengaturan",
                            color = TextSecondary.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BgElevated,
                            border = BorderStroke(0.6.dp, BorderSubtle)
                        ) {
                            Text(
                                text = badge,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = BgElevated,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Tutup" else "Buka",
                                tint = if (isExpanded) accentColor else TextSecondary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(chevronRotation)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 16.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(
                        color = BorderSubtle,
                        thickness = 0.6.dp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    content()
                }
            }
        }
    }
}
