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
import androidx.compose.material.icons.rounded.CleaningServices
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
 * Lazy items list scope for GPU & Display Category (3 Tabs: 0=GPU, 1=Layar, 2=Info).
 */
fun LazyListScope.tuningGpuCategoryItems(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    targetTab: Int = uiState.selectedGpuTab,
    onOpenUnlockerAddon: () -> Unit = {},
    onOpenMaintenance: () -> Unit = {}
) {
    val state = uiState.state
    val gpu = uiState.gpuInfo
    val graphics = uiState.graphicsHwui
    val gpuOverride = state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.GPU]
        ?: state.profileOverrides[com.noir.lynx.profiles.ProfileDomain.GRAPHICS]

    when (targetTab.coerceIn(0, 2)) {
        0 -> {
            item(key = "gpu_silicon_init") {
                LaunchedEffect(Unit) {
                    if (!uiState.isGpuHydrated) {
                        viewModel.refreshGpuSilicon()
                    }
                }
            }

            // ── 1. HERO CARD STATUS GPU ──
            item(key = "gpu_status_hero") {
                GpuStatusHeroCard(
                    gpu = gpu,
                    graphics = graphics,
                    caps = uiState.graphicsCapabilities
                )
            }

            // ── 2. PILIH MODE CEPAT ──
            item(key = "section_header_profiles_clock") {
                GpuSectionHeader(
                    title = "Pilih Mode Cepat",
                    subtitle = "Preset performa & kontrol frekuensi clock fisik",
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }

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
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            // ── 3. KONTROL CLOCK OPP & WAVEFORM ──
            item(key = "gpu_master_tuner") {
                val renderer = graphics.hwuiRenderer.replace("skia", "").uppercase()
                GpuMasterTunerCard(
                    gpu = gpu,
                    renderer = renderer,
                    onSetFreq = { minMhz, maxMhz -> viewModel.setGpuFreq(minMhz, maxMhz) },
                    onSetLock = { locked -> viewModel.setGpuLock(locked) }
                )
            }

            // ── 4. DRIVER HARDWARE KERNEL (ACCORDION) ──
            item(key = "gpu_accordion_kernel_hardware") {
                val kernelSub = when {
                    gpu.activeBackendName.isNotBlank() -> "${gpu.activeBackendName} • Preemption & Power Collapse"
                    gpu.platform == "adreno" -> "Qualcomm Adreno KGSL • Preemption & Power Collapse"
                    gpu.platform == "mali_ged" -> "MediaTek GED • DVFS & Frame Pacing"
                    else -> "Akselerasi silikon SoC, preemption & power collapse"
                }
                GpuCollapsibleSection(
                    title = "Driver Hardware Kernel",
                    subtitle = kernelSub,
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "KERNEL",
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

            // ── 5. COMPOSITOR & PIPELINE HWUI (ACCORDION) ──
            item(key = "gpu_accordion_compositor_pipeline") {
                GpuCollapsibleSection(
                    title = "Compositor & Pipeline HWUI",
                    subtitle = "Backend render Vulkan, buffer swapchain & shader cache",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "HWUI",
                    defaultExpanded = false
                ) {
                    GraphicsDriverHwuiCard(
                        graphics = graphics,
                        silicon = uiState.gpuSilicon,
                        onSetGameDriver = { mode -> viewModel.setUpdatableGameDriver(mode) },
                        onSetRenderer = { backend -> viewModel.setHwuiRenderer(backend) },
                        onSetLatch = { latch -> viewModel.setSurfaceFlingerLatch(latch) },
                        onSetDisableBackpressure = { viewModel.setSurfaceFlingerDisableBackpressure(it) },
                        onSetGlBackpressure = { viewModel.setGlBackpressure(it) },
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
                    com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                        title = "Cache shader GPU",
                        subtitle = "Bersihkan blob shader lama di Alat → Pemeliharaan sistem.",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = onOpenMaintenance
                    )
                }
            }

            // ── 6. DRIVER GRAFIS PER-APLIKASI (ACCORDION) ──
            item(key = "gpu_accordion_per_app_hub") {
                GpuCollapsibleSection(
                    title = "Driver Grafis Per-Aplikasi",
                    subtitle = "Driver game AOSP, ANGLE Vulkan & kunci refresh rate",
                    accentColor = MaterialTheme.colorScheme.primary,
                    badge = "PER-APP",
                    defaultExpanded = false
                ) {
                    PerAppGraphicsHubCard(
                        rules = uiState.perAppGraphicsRules,
                        installedApps = uiState.installedAppList,
                        supportedRates = uiState.supportedRefreshRates.ifEmpty { listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60) },
                        isAngleSupported = graphics.isAngleSupported,
                        isGameDriverSupported = graphics.isGameDriverSupported,
                        installedDriverPackages = graphics.installedDriverPackages,
                        onSaveRule = { rule -> viewModel.savePerAppGraphicsRule(rule, context) },
                        onDeleteRule = { pkg -> viewModel.deletePerAppGraphicsRule(pkg, context) },
                        onOpenUnlockerAddon = onOpenUnlockerAddon
                    )
                }
            }
        }
        1 -> {
            // ── TAB 1: LAYAR (REFRESH RATE & RENDER SCALE) ──
            item(key = "display_hero_card") {
                DisplayHeroCard(uiState = uiState)
            }

            item(key = "section_header_display_refresh") {
                GpuSectionHeader(
                    title = "Refresh Rate & Skala Render",
                    subtitle = "Mode HWC fisik, panel dinamis & skala resolusi",
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }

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
                    onSetRefreshRate = { hz, isAuto -> viewModel.setDisplayRefreshRate(hz, isAuto) },
                    onSetDcDimming = { viewModel.setDcDimming(it) },
                    onSetRenderScale = { preset -> viewModel.setDisplayRenderScale(preset) },
                    onSetForcedFpsUnlocker = null,
                    onLiveRateChanged = { hz -> viewModel.updateLiveRefreshRate(hz) }
                )
            }

            item(key = "section_header_touch_precision") {
                GpuSectionHeader(
                    title = "Touch Micro-Sense & Presisi",
                    subtitle = "Kalibrasi sensor Novatek, pelindung tepi, SPI & IRQ",
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }

            item(key = "gpu_touch_precision") {
                TouchPrecisionCalibrationCard(context = context)
            }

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
        else -> {
            // ── TAB 2: INFO (UNIFIED HARDWARE & COMPOSITOR DIAGNOSTICS - READ ONLY) ──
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

    // Auto refresh data on load only if not yet hydrated
    LaunchedEffect(Unit) {
        if (!uiState.isGpuHydrated) {
            viewModel.refreshGpuInfo(); viewModel.refreshGpuSilicon(); viewModel.refreshGraphicsHwui()
            viewModel.refreshDisplayRefreshRate(); viewModel.refreshDisplayCalibration()
            viewModel.refreshGraphicsCapabilities(); viewModel.refreshDisplayPipeline()
            viewModel.refreshSavedLabSessions(context)
            viewModel.loadPerAppGraphicsRules(context); viewModel.refreshInstalledApps()
        }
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
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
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
                    .background(accentColor.copy(alpha = 0.65f))
            )
            Column {
                Text(
                    text = title,
                    color = colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
            ) {
                Text(
                    text = badge,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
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
    val colorScheme = MaterialTheme.colorScheme
    var isExpanded by rememberSaveable { mutableStateOf(defaultExpanded) }
    val haptic = LocalHapticFeedback.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "accordion_chevron"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.8.dp,
            if (isExpanded) accentColor.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.85f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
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
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isExpanded) accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            color = colorScheme.onSurfaceVariant,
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
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = badge,
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Tutup" else "Buka",
                                tint = if (isExpanded) accentColor else colorScheme.onSurfaceVariant,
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
