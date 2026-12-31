package com.noir.lynx.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.ui.AppManagerSubscreen
import com.noir.lynx.feature.battery.lab.BatteryLabSessionManager
import com.noir.lynx.feature.battery.ui.lab.BatteryLabSubscreen
import com.noir.lynx.feature.benchmark.BenchmarkSessionManager
import com.noir.lynx.feature.benchmark.ui.BenchmarkLabSubscreen
import com.noir.lynx.feature.benchmark.ui.SystemMaintenanceSubscreen
import com.noir.lynx.feature.deviceinfo.ui.HardwareTestType
import com.noir.lynx.feature.flasher.ui.FlasherSubscreen
import com.noir.lynx.feature.hosts.ui.HostsManagerSubscreen
import com.noir.lynx.feature.hwtests.ui.HardwareTestsSubscreen
import com.noir.lynx.feature.navigation.model.ToolsCategory
import com.noir.lynx.feature.network.ui.NetworkTestsSubscreen
import com.noir.lynx.feature.rootmodules.ui.RootModulesSubscreen
import com.noir.lynx.feature.scripts.ui.ScriptsAndProcessesSubscreen
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.sysprops.ui.SystemPropsSubscreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

/**
 * ToolsTabContent — Calm M3 Grouped Tools & Lab Hub matching Settings v3.4.249.
 * Leaves Benchmark, Flasher, Log Center, and Media Codec subscreens intact.
 */
@Composable
fun ToolsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    selectedCategory: String?,
    onSelectedCategoryChange: (String?) -> Unit,
    toolsHubLazyState: androidx.compose.foundation.lazy.LazyListState,
    toolsHubFling: FlingBehavior,
    toolsSubscreenFling: FlingBehavior,
    initialMaintOverlay: String? = null,
    initialMaintOverlayRequestKey: Int = 0,
    initialHardwareTest: HardwareTestType? = null,
    initialHardwareTestRequestKey: Int = 0,
    onInitialHardwareTestConsumed: () -> Unit = {},
    initialScriptsTab: Int = 0,
    initialScriptsTabRequestKey: Int = 0,
    onNavigateToTuning: (String) -> Unit = {},
    onNavigateToAppInspector: () -> Unit = {}
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val isTonalIcons = uiState.iconStyle == "tonal"
    val scope = rememberCoroutineScope()
    var isRefreshingHub by remember { mutableStateOf(false) }
    var pendingMaintOverlay by remember { mutableStateOf<String?>(null) }
    val batSessionState by BatteryLabSessionManager.sessionState.collectAsState()
    val benchLiveState by BenchmarkSessionManager.liveState.collectAsState()
    val benchSavedSessions by BenchmarkSessionManager.savedSessions.collectAsState()

    LaunchedEffect(initialMaintOverlay, initialMaintOverlayRequestKey) {
        if (initialMaintOverlayRequestKey > 0) {
            pendingMaintOverlay = initialMaintOverlay
        }
    }

    LaunchedEffect(Unit) {
        BatteryLabSessionManager.loadSessions(context)
        BenchmarkSessionManager.loadSessions(context)
    }

    AnimatedContent(
        targetState = selectedCategory,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { -it / 3 } + fadeOut(animationSpec = tween(140)))
            } else {
                (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { it / 3 } + fadeOut(animationSpec = tween(140)))
            }
        },
        label = "ToolsHubTransition"
    ) { currentCategory ->
        if (currentCategory == null) {
            val isScrolled by remember {
                derivedStateOf {
                    toolsHubLazyState.firstVisibleItemIndex > 0 || toolsHubLazyState.firstVisibleItemScrollOffset > 4
                }
            }
            val dividerPad = if (isTonalIcons) 66.dp else 54.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
                    .statusBarsPadding()
            ) {
                // Pinned header matching Settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = stringResource(R.string.tools_hub_title),
                        color = cs.onBackground,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                }
                HorizontalDivider(
                    color = if (isScrolled) cs.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
                    thickness = 0.6.dp
                )

                LynxPullToRefreshBox(
                    isRefreshing = isRefreshingHub,
                    onRefresh = {
                        if (isRefreshingHub) return@LynxPullToRefreshBox
                        isRefreshingHub = true
                        scope.launch {
                            try {
                                BatteryLabSessionManager.loadSessions(context)
                                BenchmarkSessionManager.loadSessions(context)
                                viewModel.refreshBatteryDetails(forceDeepStats = false)
                                viewModel.refreshBackups()
                                delay(450L)
                            } finally {
                                isRefreshingHub = false
                            }
                        }
                    },
                    enabled = !batSessionState.isRunning && !(benchLiveState.isRunning || uiState.isLabRecording) && !uiState.isMaintenanceExecuting,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                LazyColumn(
                    state = toolsHubLazyState,
                    flingBehavior = toolsHubFling,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    val details = uiState.batteryDetails
                    val health = uiState.batteryHealthStats
                    val crashCount = uiState.diagnosticHubState.androidCrashes.incidents.size
                    val isPanic = uiState.diagnosticHubState.kernelPanic.isAbnormalReboot
                    val totalBenchSessions = benchSavedSessions.size + uiState.savedLabSessions.size
                    val isFrameRec = benchLiveState.isRunning || uiState.isLabRecording

                    // Contextual live banners
                    if (batSessionState.isRunning) {
                        item(key = "banner_bat_rec") {
                            ToolsContextBanner(
                                title = stringResource(R.string.tools_hub_rec_bat_title),
                                subtitle = "${batSessionState.currentLevel}% · ${String.format(Locale.US, "%.1f W", batSessionState.liveWatt)} · ${stringResource(R.string.tools_hub_rec_bat_sub)}",
                                cta = stringResource(R.string.tools_hub_cta_open),
                                containerColor = sem.safe.copy(alpha = if (isDark) 0.14f else 0.12f),
                                contentColor = sem.safe,
                                borderColor = sem.safe.copy(alpha = 0.34f),
                                pulseDot = true,
                                onClick = { onSelectedCategoryChange(ToolsCategory.BATTERY_LAB.id) }
                            )
                        }
                    }

                    if (isFrameRec) {
                        item(key = "banner_frame_rec") {
                            ToolsContextBanner(
                                title = stringResource(R.string.tools_hub_rec_frame_title),
                                subtitle = stringResource(R.string.tools_hub_rec_frame_sub),
                                cta = stringResource(R.string.tools_hub_cta_open),
                                containerColor = cs.errorContainer.copy(alpha = if (isDark) 0.80f else 0.90f),
                                contentColor = cs.onErrorContainer,
                                borderColor = cs.error.copy(alpha = 0.35f),
                                pulseDot = true,
                                dotColor = cs.error,
                                onClick = { onSelectedCategoryChange(ToolsCategory.BENCHMARK.id) }
                            )
                        }
                    }

                    if (isPanic) {
                        item(key = "banner_panic") {
                            ToolsContextBanner(
                                title = stringResource(R.string.tools_hub_panic_title),
                                subtitle = stringResource(R.string.tools_hub_panic_sub),
                                cta = stringResource(R.string.tools_hub_cta_inspect),
                                containerColor = cs.errorContainer.copy(alpha = if (isDark) 0.80f else 0.90f),
                                contentColor = cs.onErrorContainer,
                                borderColor = cs.error.copy(alpha = 0.35f),
                                icon = Icons.Rounded.WarningAmber,
                                onClick = { onSelectedCategoryChange(ToolsCategory.LOG_CENTER.id) }
                            )
                        }
                    } else if (crashCount > 0) {
                        item(key = "banner_crash") {
                            ToolsContextBanner(
                                title = pluralStringResource(R.plurals.tools_hub_pl_crash_title, crashCount, crashCount),
                                subtitle = stringResource(R.string.tools_hub_crash_sub),
                                cta = stringResource(R.string.tools_hub_cta_review),
                                containerColor = sem.warn.copy(alpha = if (isDark) 0.14f else 0.12f),
                                contentColor = sem.warn,
                                borderColor = sem.warn.copy(alpha = 0.28f),
                                icon = Icons.Rounded.WarningAmber,
                                onClick = { onSelectedCategoryChange(ToolsCategory.LOG_CENTER.id) }
                            )
                        }
                    }

                    // Group 1: Pengujian & lab
                    item(key = "grp_lab") {
                        val capSub = when {
                            health.actualCapacityMah > 0 && health.healthPct > 0 ->
                                "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(health.actualCapacityMah)} mAh · ${health.healthPct}%"
                            health.designedCapacityMah > 0 ->
                                "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(health.designedCapacityMah)} mAh"
                            else -> stringResource(R.string.tools_hub_bat_sub_fallback)
                        }
                        val batVal = when {
                            batSessionState.isRunning -> stringResource(R.string.tools_hub_val_recording)
                            details?.isCharging == true -> "${if (details.currentMa > 0) "+" else ""}${details.currentMa} mA"
                            details != null && details.level > 0 -> "${details.level}%"
                            else -> "—"
                        }
                        val batValColor = when {
                            batSessionState.isRunning -> sem.safe
                            else -> cs.onSurfaceVariant
                        }

                        SettingsGroupLabel(stringResource(R.string.tools_hub_group_lab))
                        SettingsGroupCard {
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_bat_title),
                                subtitle = capSub,
                                icon = Icons.Rounded.BatteryChargingFull,
                                trailingText = batVal,
                                trailingColor = batValColor,
                                trailingMono = !batSessionState.isRunning,
                                isTonal = isTonalIcons,
                                tone = if (batSessionState.isRunning) ToolsIconTone.OK else ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.BATTERY_LAB.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_bench_title),
                                subtitle = stringResource(R.string.tools_hub_bench_sub),
                                icon = Icons.AutoMirrored.Rounded.ShowChart,
                                trailingText = if (isFrameRec) {
                                    stringResource(R.string.tools_hub_val_recording)
                                } else {
                                    pluralStringResource(R.plurals.tools_hub_pl_sessions, totalBenchSessions, totalBenchSessions)
                                },
                                trailingColor = if (isFrameRec) cs.error else cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = if (isFrameRec) ToolsIconTone.ERR else ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.BENCHMARK.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_hw_tests_title),
                                subtitle = stringResource(R.string.tools_hub_hw_tests_sub),
                                icon = Icons.Rounded.GraphicEq,
                                trailingText = stringResource(R.string.tools_hub_val_8tests),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.HARDWARE_TESTS.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_net_tests_title),
                                subtitle = stringResource(R.string.tools_hub_net_tests_sub),
                                icon = Icons.Rounded.NetworkCheck,
                                trailingText = stringResource(R.string.tools_hub_val_ready),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.NETWORK_TESTS.id) }
                            )
                        }
                    }

                    // Group 2: Sistem & pemeliharaan
                    item(key = "grp_system") {
                        val diag = uiState.diagnosticHubState
                        val isDiagLoading = diag.kernelPanic.isLoading || diag.androidCrashes.isLoading
                        val hasDiagData = diag.kernelPanic.bootReason.isNotBlank() ||
                            diag.kernelPanic.logSource.isNotBlank() ||
                            diag.androidCrashes.incidents.isNotEmpty() ||
                            diag.lynxDaemon.logs.isNotEmpty()
                        val logVal = when {
                            isDiagLoading -> stringResource(R.string.tools_hub_val_scanning)
                            isPanic -> stringResource(R.string.tools_hub_val_panic)
                            crashCount > 0 -> pluralStringResource(R.plurals.tools_hub_pl_crashes, crashCount, crashCount)
                            hasDiagData -> stringResource(R.string.tools_hub_val_normal)
                            else -> stringResource(R.string.tools_hub_val_unscanned)
                        }
                        val logValColor = when {
                            isDiagLoading -> cs.onSurfaceVariant
                            isPanic -> cs.error
                            crashCount > 0 -> sem.warn
                            hasDiagData -> sem.safe
                            else -> cs.onSurfaceVariant
                        }
                        val logTone = when {
                            isDiagLoading -> ToolsIconTone.NORMAL
                            isPanic -> ToolsIconTone.ERR
                            crashCount > 0 -> ToolsIconTone.WARN
                            else -> ToolsIconTone.NORMAL
                        }
                        SettingsGroupLabel(stringResource(R.string.tools_hub_group_system))
                        SettingsGroupCard {
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_flasher_title),
                                subtitle = stringResource(R.string.tools_hub_flasher_sub),
                                icon = Icons.Rounded.InstallMobile,
                                trailingText = if (uiState.backups.isNotEmpty()) {
                                    pluralStringResource(R.plurals.tools_hub_pl_backups, uiState.backups.size, uiState.backups.size)
                                } else {
                                    stringResource(R.string.tools_hub_val_empty)
                                },
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.FLASHER.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_logs_title),
                                subtitle = stringResource(R.string.tools_hub_logs_sub),
                                icon = Icons.Rounded.Terminal,
                                trailingText = logVal,
                                trailingColor = logValColor,
                                isTonal = isTonalIcons,
                                tone = logTone,
                                onClick = { onSelectedCategoryChange(ToolsCategory.LOG_CENTER.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_maint_title),
                                subtitle = stringResource(R.string.tools_hub_maint_sub),
                                icon = Icons.Rounded.Build,
                                trailingText = if (uiState.isMaintenanceExecuting) {
                                    stringResource(R.string.tools_hub_val_busy)
                                } else {
                                    stringResource(R.string.tools_hub_val_ready)
                                },
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = {
                                    pendingMaintOverlay = null
                                    onSelectedCategoryChange(ToolsCategory.MAINTENANCE.id)
                                }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_app_mgr_title),
                                subtitle = stringResource(R.string.tools_hub_app_mgr_sub),
                                icon = Icons.Rounded.Apps,
                                trailingText = stringResource(R.string.tools_hub_val_ready),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.APP_MANAGER.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_props_title),
                                subtitle = stringResource(R.string.tools_hub_props_sub),
                                icon = Icons.Rounded.Tune,
                                trailingText = stringResource(R.string.tools_hub_val_readonly),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.SYSTEM_PROPS.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_modules_title),
                                subtitle = stringResource(R.string.tools_hub_modules_sub),
                                icon = Icons.Rounded.Layers,
                                trailingText = stringResource(R.string.tools_hub_val_manage),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.ROOT_MODULES.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_hosts_title),
                                subtitle = stringResource(R.string.tools_hub_hosts_sub),
                                icon = Icons.Rounded.Shield,
                                trailingText = stringResource(R.string.tools_hub_val_ready),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.HOSTS_MANAGER.id) }
                            )
                            SettingsInsetDivider(startPadding = dividerPad)
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_scripts_title),
                                subtitle = stringResource(R.string.tools_hub_scripts_sub),
                                icon = Icons.Rounded.Code,
                                trailingText = stringResource(R.string.tools_hub_val_ready),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.SCRIPTS_PROCESSES.id) }
                            )
                        }
                    }

                    // Group 3: Media
                    item(key = "grp_media") {
                        SettingsGroupLabel(stringResource(R.string.tools_hub_group_media))
                        SettingsGroupCard {
                            ToolsHubRow(
                                title = stringResource(R.string.tools_hub_codec_title),
                                subtitle = stringResource(R.string.tools_hub_codec_sub),
                                icon = Icons.Rounded.Movie,
                                trailingText = stringResource(R.string.tools_hub_val_hw),
                                trailingColor = cs.onSurfaceVariant,
                                isTonal = isTonalIcons,
                                tone = ToolsIconTone.NORMAL,
                                onClick = { onSelectedCategoryChange(ToolsCategory.MEDIA_CODEC.id) }
                            )
                        }
                    }

                    item(key = "hub_bottom_spacer") {
                        Spacer(modifier = Modifier.height(126.dp).navigationBarsPadding())
                    }
                }
                }
            }
        } else if (currentCategory == ToolsCategory.BATTERY_LAB.id) {
            // Redesigned human-first Battery Lab with integrated pinned header & Quick Guide button
            BatteryLabSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { onSelectedCategoryChange(null) },
                onNavigateToTuningBattery = { onNavigateToTuning("charging") }
            )
        } else if (currentCategory == ToolsCategory.BENCHMARK.id) {
            BenchmarkLabSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { onSelectedCategoryChange(null) },
                onNavigateToMaintenance = { onSelectedCategoryChange(ToolsCategory.MAINTENANCE.id) }
            )
        } else if (currentCategory == ToolsCategory.MAINTENANCE.id) {
            SystemMaintenanceSubscreen(
                viewModel = viewModel,
                initialOverlay = pendingMaintOverlay,
                onBack = {
                    pendingMaintOverlay = null
                    onSelectedCategoryChange(null)
                }
            )
        } else if (currentCategory == ToolsCategory.APP_MANAGER.id) {
            AppManagerSubscreen(
                iconStyle = uiState.iconStyle,
                onBack = { onSelectedCategoryChange(null) },
                onOpenTempCleaner = {
                    pendingMaintOverlay = "temp_cleaner"
                    onSelectedCategoryChange(ToolsCategory.MAINTENANCE.id)
                },
                onOpenArtManager = {
                    pendingMaintOverlay = "art_manager"
                    onSelectedCategoryChange(ToolsCategory.MAINTENANCE.id)
                },
                onOpenAppInspector = onNavigateToAppInspector
            )
        } else if (currentCategory == ToolsCategory.SYSTEM_PROPS.id) {
            SystemPropsSubscreen(
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.ROOT_MODULES.id) {
            RootModulesSubscreen(
                onBack = { onSelectedCategoryChange(null) },
                onOpenLogCenter = { onSelectedCategoryChange(ToolsCategory.LOG_CENTER.id) }
            )
        } else if (currentCategory == ToolsCategory.HOSTS_MANAGER.id) {
            HostsManagerSubscreen(
                onBack = { onSelectedCategoryChange(null) },
                onOpenRootModules = { onSelectedCategoryChange(ToolsCategory.ROOT_MODULES.id) }
            )
        } else if (currentCategory == ToolsCategory.HARDWARE_TESTS.id) {
            HardwareTestsSubscreen(
                iconStyle = uiState.iconStyle,
                initialTest = initialHardwareTest,
                initialTestRequestKey = initialHardwareTestRequestKey,
                onInitialTestConsumed = onInitialHardwareTestConsumed,
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.NETWORK_TESTS.id) {
            NetworkTestsSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                iconStyle = uiState.iconStyle,
                onBack = { onSelectedCategoryChange(null) },
                onOpenHostsManager = { onSelectedCategoryChange(ToolsCategory.HOSTS_MANAGER.id) },
                onOpenNetworkTuning = { onNavigateToTuning("network") }
            )
        } else if (currentCategory == ToolsCategory.SCRIPTS_PROCESSES.id) {
            ScriptsAndProcessesSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                initialTab = initialScriptsTab,
                initialTabRequestKey = initialScriptsTabRequestKey,
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.LOG_CENTER.id) {
            com.noir.lynx.feature.system.ui.LogDiagnosticsSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.MEDIA_CODEC.id) {
            com.noir.lynx.feature.media.ui.MediaCodecSubscreen(
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.FLASHER.id) {
            FlasherSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { onSelectedCategoryChange(null) },
                onOpenMaintenance = {
                    pendingMaintOverlay = null
                    onSelectedCategoryChange(ToolsCategory.MAINTENANCE.id)
                }
            )
        } else {
            LaunchedEffect(currentCategory) {
                onSelectedCategoryChange(null)
            }
        }
    }
}

private enum class ToolsIconTone { NORMAL, OK, WARN, ERR }

@Composable
private fun ToolsHubRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    trailingText: String,
    trailingColor: Color,
    trailingMono: Boolean = false,
    isTonal: Boolean,
    tone: ToolsIconTone,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current

    val fg = when (tone) {
        ToolsIconTone.OK -> sem.safe
        ToolsIconTone.WARN -> sem.warn
        ToolsIconTone.ERR -> cs.error
        ToolsIconTone.NORMAL -> if (isTonal) cs.primary else cs.onSurfaceVariant
    }
    val boxBg = when (tone) {
        ToolsIconTone.OK -> sem.safe.copy(alpha = 0.14f)
        ToolsIconTone.WARN -> sem.warn.copy(alpha = 0.14f)
        ToolsIconTone.ERR -> if (isDark) cs.errorContainer.copy(alpha = 0.72f) else cs.errorContainer
        ToolsIconTone.NORMAL -> cs.primary.copy(alpha = 0.13f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isTonal) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(boxBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(19.dp))
            }
        } else {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(21.dp))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = trailingText,
            color = trailingColor,
            fontSize = 12.sp,
            fontWeight = if (trailingColor == cs.onSurfaceVariant) FontWeight.Medium else FontWeight.SemiBold,
            fontFamily = if (trailingMono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ToolsContextBanner(
    title: String,
    subtitle: String,
    cta: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    icon: ImageVector? = null,
    pulseDot: Boolean = false,
    dotColor: Color = contentColor,
    onClick: () -> Unit
) {
    val alpha = if (pulseDot) {
        val tr = rememberInfiniteTransition(label = "tools_pulse")
        tr.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "tools_pulse_a"
        ).value
    } else 1f

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(0.7.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                pulseDot -> Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = alpha))
                )
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = contentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = contentColor.copy(alpha = 0.86f),
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = contentColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = cta,
                    color = contentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
