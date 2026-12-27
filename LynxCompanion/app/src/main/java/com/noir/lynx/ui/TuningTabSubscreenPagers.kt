package com.noir.lynx.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.feature.audio.ui.AudioSubscreen
import com.noir.lynx.feature.audio.ui.AudioTabRow
import com.noir.lynx.feature.battery.ChargingScreenLifecycle
import com.noir.lynx.feature.battery.ui.BatteryProtectionCard
import com.noir.lynx.feature.battery.ui.BatterySubscreenTabRow
import com.noir.lynx.feature.battery.ui.FastChargingControlCard
import com.noir.lynx.feature.battery.ui.batteryInformationItems
import com.noir.lynx.feature.cpu.ui.CpuTabRow
import com.noir.lynx.feature.cpu.ui.tuningCpuCategoryItems
import com.noir.lynx.feature.gpu.ui.GpuDisplayTabRow
import com.noir.lynx.feature.gpu.ui.tuningGpuCategoryItems
import com.noir.lynx.feature.hud.ui.hudFloatingSettingsItems
import com.noir.lynx.feature.hud.ui.rememberHudAppManagerState
import com.noir.lynx.feature.memory.ui.MemoryStorageTabRow
import com.noir.lynx.feature.memory.ui.MemorySubscreen
import com.noir.lynx.feature.network.ui.NetworkTabRow
import com.noir.lynx.feature.network.ui.NetworkSubscreen
import com.noir.lynx.feature.network.ui.TuningNetworkCategory

@Composable
fun MemoryStorageSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()

    // Only refresh if startup pre-hydration has not completed yet (prevents double-trigger flicker on entry)
    LaunchedEffect(Unit) {
        if (!uiState.isMemoryHydrated || !uiState.isStorageHydrated) {
            viewModel.loadMemorySubsystemData(forceRefresh = false)
        }
    }

    LynxTabPager(
        pageCount = 3,
        selectedPage = uiState.selectedMemoryTab,
        onPageSelected = { viewModel.setSelectedMemoryTab(it) },
        tabRow = { curPage, onSelect ->
            MemoryStorageTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            else -> page2State
        }
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "memory_spacer_$page") { Spacer(Modifier.height(4.dp)) }
            item(key = "memory_content_$page") {
                MemorySubscreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    targetTab = page
                )
            }
            item(key = "memory_bottom_spacer_$page") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun CpuSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (!uiState.isCpuHydrated) {
            if (uiState.clusters.isEmpty()) viewModel.refreshClusters()
            if (uiState.cpuCores.isEmpty()) viewModel.refreshCpuCores()
            viewModel.refreshSchedulerInfo()
            viewModel.loadCpuSetsInfo()
            viewModel.loadCpuIdleInfo()
        }
    }

    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()

    LynxTabPager(
        pageCount = 3,
        selectedPage = uiState.selectedCpuTab,
        onPageSelected = { viewModel.selectCpuTab(it) },
        tabRow = { curPage, onSelect ->
            CpuTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            else -> page2State
        }
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "cpu_p${page}_top") { Spacer(Modifier.height(8.dp)) }
            tuningCpuCategoryItems(uiState, viewModel, context, targetTab = page)
            item(key = "cpu_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun GpuSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    onOpenUnlockerAddon: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()

    LaunchedEffect(Unit) {
        if (!uiState.isGpuHydrated) {
            viewModel.refreshGpuInfo()
            viewModel.refreshGpuSilicon()
            viewModel.refreshGraphicsHwui()
            viewModel.refreshDisplayRefreshRate()
            viewModel.refreshDisplayCalibration()
            viewModel.refreshGraphicsCapabilities()
            viewModel.refreshDisplayPipeline()
            viewModel.loadPerAppGraphicsRules(context)
            viewModel.refreshInstalledApps()
        }
    }

    LynxTabPager(
        pageCount = 3,
        selectedPage = uiState.selectedGpuTab.coerceIn(0, 2),
        onPageSelected = { page ->
            viewModel.selectGpuTab(page)
            if (page == 1 && uiState.supportedRefreshRates.isEmpty()) {
                viewModel.refreshDisplayRefreshRate()
            }
        },
        tabRow = { curPage, onSelect ->
            GpuDisplayTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            else -> page2State
        }
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "gpu_p${page}_top") { Spacer(Modifier.height(8.dp)) }
            tuningGpuCategoryItems(
                uiState = uiState,
                viewModel = viewModel,
                context = context,
                targetTab = page,
                onOpenUnlockerAddon = onOpenUnlockerAddon
            )
            item(key = "gpu_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun BatterySwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()

    ChargingScreenLifecycle(uiState, viewModel)
    LynxTabPager(
        pageCount = 2,
        selectedPage = uiState.batterySubTab,
        onPageSelected = { viewModel.setBatterySubTab(it) },
        tabRow = { curPage, onSelect ->
            BatterySubscreenTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = if (page == 0) page0State else page1State
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "charging_p${page}_top") { Spacer(Modifier.height(4.dp)) }
            if (page == 0) {
                item(key = "charging_live_hero") {
                    com.noir.lynx.feature.battery.ui.ChargingLiveTelemetryHeroCard(uiState)
                }
                item(key = "charging_section_fast") {
                    com.noir.lynx.designsystem.card.LynxSectionHeader(
                        title = "Pilih Mode Pengisian",
                        subtitle = "Regulasi arus charger dari hemat suhu hingga kecepatan puncak",
                        accentColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        badgeText = null,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                item(key = "charging_fast_control") {
                    FastChargingControlCard(uiState, viewModel)
                }
                item(key = "charging_section_protection") {
                    com.noir.lynx.designsystem.card.LynxSectionHeader(
                        title = "Proteksi & Isolasi Pengisian",
                        subtitle = "Bypass motherboard, Auto-Cut persentase & penjaga suhu",
                        accentColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        badgeText = null,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                item(key = "charging_protection") {
                    BatteryProtectionCard(uiState, viewModel)
                }
            } else {
                batteryInformationItems(uiState, viewModel)
            }
            item(key = "charging_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun ProfilesSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    onAddAppClick: () -> Unit,
    onEditRuleClick: (AppProfileRule) -> Unit,
    onExtremeConfirmRequired: () -> Unit,
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()

    LynxTabPager(
        pageCount = 2,
        selectedPage = uiState.selectedProfileTab,
        onPageSelected = { viewModel.selectProfileTab(it) },
        tabRow = { curPage, onSelect ->
            ProfilesCategoryTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        if (page == 0) {
            LazyColumn(
                state = page0State,
                flingBehavior = subscreenFling,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "profiles_top") { Spacer(Modifier.height(8.dp)) }
                tuningProfilesCategoryItems(
                    uiState = uiState,
                    viewModel = viewModel,
                    context = context,
                    onAddAppClick = {
                        viewModel.refreshInstalledApps()
                        onAddAppClick()
                    },
                    onEditRuleClick = { onEditRuleClick(it) },
                    onExtremeConfirmRequired = onExtremeConfirmRequired
                )
                item(key = "profiles_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
            }
        } else {
            ProfilesAutomationScreen(
                uiState = uiState,
                viewModel = viewModel,
                context = context,
                onAddAppClick = {
                    viewModel.refreshInstalledApps()
                    onAddAppClick()
                },
                onEditRuleClick = { onEditRuleClick(it) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun NetworkSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (!uiState.isNetworkHydrated) {
            viewModel.refreshNetworkEngineAll(runPing = false)
        }
        if (uiState.adbStatus.isBlank()) {
            viewModel.refreshAdbConfig()
        }
    }

    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()

    LynxTabPager(
        pageCount = 3,
        selectedPage = uiState.selectedNetworkTab.coerceIn(0, 2),
        onPageSelected = { viewModel.selectNetworkTab(it) },
        tabRow = { curPage, onSelect ->
            NetworkTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            else -> page2State
        }
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "net_p${page}_top") { Spacer(Modifier.height(8.dp)) }
            item(key = "subscreen_network_tab_$page") {
                NetworkSubscreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    targetTab = page
                )
            }
            item(key = "net_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun AudioSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (!uiState.isAudioHydrated) {
            viewModel.refreshAudioSubsystem()
        }
    }

    var selectedAudioTab by rememberSaveable { mutableIntStateOf(0) }
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()
    val page3State = rememberLazyListState()

    LynxTabPager(
        pageCount = 4,
        selectedPage = selectedAudioTab.coerceIn(0, 3),
        onPageSelected = { selectedAudioTab = it },
        tabRow = { curPage, onSelect ->
            AudioTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            2 -> page2State
            else -> page3State
        }
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "audio_p${page}_top") { Spacer(Modifier.height(4.dp)) }
            item(key = "subscreen_audio_tab_$page") {
                AudioSubscreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    targetTab = page
                )
            }
            item(key = "audio_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

// ============================================================
//  Lynx Engine (HUD) Subscreen Pager (Swipeable Tab-Based)
// ============================================================

@Composable
fun HudSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    onOpenExtensions: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val store = remember(context) { com.noir.lynx.feature.hud.data.HudPreferencesStore(context) }
    val prefs by store.changes.collectAsState(initial = store.read())
    var selectedHudTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedScene by rememberSaveable { mutableStateOf(com.noir.lynx.feature.hud.ui.HudSceneBackdrop.TWILIGHT) }
    val deviceIsPortrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    var isPortrait by rememberSaveable { mutableStateOf(deviceIsPortrait) }
    LaunchedEffect(deviceIsPortrait) { isPortrait = deviceIsPortrait }
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val notifyUndo: (String, com.noir.lynx.feature.hud.data.HudPreferences) -> Unit = { msg, snap ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = "Urungkan",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                store.restoreOsdSnapshot(snap)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Hero Master Switch Card (Always visible at the top)
            val autoTriggerCount = remember(uiState.appProfileRules) {
                uiState.appProfileRules.count { it.autoFloatingHud }
            }
            com.noir.lynx.feature.hud.ui.EngineHeroMasterCard(
                isActive = uiState.isGameHudActive,
                hudMode = uiState.hudMode,
                autoTriggerCount = autoTriggerCount,
                onToggle = { viewModel.toggleGameHud(context, it) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            LynxTabPager(
                pageCount = 2,
                selectedPage = selectedHudTab.coerceIn(0, 1),
                onPageSelected = { selectedHudTab = it },
                tabRow = { curPage, onSelect ->
                    com.noir.lynx.feature.hud.ui.EngineTabRow(
                        selectedTab = curPage,
                        onSelectTab = onSelect,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                val listState = if (page == 0) page0State else page1State
                LazyColumn(
                    state = listState,
                    flingBehavior = subscreenFling,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "hud_p${page}_top") { Spacer(Modifier.height(4.dp)) }
                    when (page) {
                        0 -> item(key = "tab_engine_osd") {
                            com.noir.lynx.feature.hud.ui.HudMetricSelection(
                                prefs = prefs,
                                store = store,
                                showPin = true,
                                onOpenExtensions = onOpenExtensions,
                                selectedScene = selectedScene,
                                onSceneSelected = { selectedScene = it },
                                isPortrait = isPortrait,
                                onToggleOrientation = { isPortrait = !isPortrait },
                                onNotifyUndo = notifyUndo
                            )
                        }
                        else -> item(key = "tab_engine_edge") {
                            com.noir.lynx.feature.hud.ui.EngineSidebarEdgeCard(
                                prefs = prefs,
                                store = store,
                                isPortrait = isPortrait,
                                onToggleOrientation = { isPortrait = !isPortrait },
                                selectedScene = selectedScene,
                                onBeforeMutate = { msg -> notifyUndo(msg, store.read()) }
                            )
                        }
                    }
                    item(key = "hud_p${page}_bottom") {
                        Spacer(modifier = Modifier.height(72.dp).navigationBarsPadding())
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
        )
    }
}

