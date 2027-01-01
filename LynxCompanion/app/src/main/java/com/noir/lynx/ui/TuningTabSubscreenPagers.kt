package com.noir.lynx.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.LynxToolsShortcutCard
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
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOfNotNull(
                                viewModel.loadMemorySubsystemData(forceRefresh = true),
                                viewModel.refreshKsmStats(),
                                viewModel.refreshIoDevices(forceRefresh = true)
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            enabled = !uiState.isCleaningRam && !uiState.isFlushingZram,
            modifier = Modifier.fillMaxSize()
        ) {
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
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOfNotNull(
                                viewModel.refreshClusters(),
                                viewModel.refreshCpuCores(),
                                viewModel.refreshSchedulerInfo(),
                                viewModel.loadCpuSetsInfo(),
                                viewModel.loadCpuIdleInfo()
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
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
}

@Composable
fun GpuSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    onOpenUnlockerAddon: () -> Unit = {},
    onOpenMaintenance: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOfNotNull(
                                viewModel.refreshGpuInfo(),
                                viewModel.refreshGpuSilicon(),
                                viewModel.refreshGraphicsHwui(),
                                viewModel.refreshDisplayRefreshRate(),
                                viewModel.refreshDisplayCalibration(),
                                viewModel.refreshGraphicsCapabilities(),
                                viewModel.refreshDisplayPipeline()
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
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
                onOpenUnlockerAddon = onOpenUnlockerAddon,
                onOpenMaintenance = onOpenMaintenance
            )
            item(key = "gpu_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
        }
    }
}

@Composable
fun BatterySwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    onOpenBatteryLab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOfNotNull(
                                viewModel.refreshBatteryDetails(forceDeepStats = page == 1),
                                viewModel.refreshChargingCapabilities(forceRefresh = true),
                                if (page == 1) viewModel.refreshBatteryHealth() else null
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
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
                item(key = "charging_lab_shortcut") {
                    LynxToolsShortcutCard(
                        title = "Lab Baterai, Doze & Kalibrasi",
                        subtitle = "Rekam pengisian, uji tidur dalam, dan reset statistik baterai terpusat di Alat.",
                        icon = Icons.Rounded.BatteryChargingFull,
                        onClick = onOpenBatteryLab,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            item(key = "charging_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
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
    onOpenCharging: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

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
            LynxPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    if (isRefreshing) return@LynxPullToRefreshBox
                    isRefreshing = true
                    scope.launch {
                        try {
                            withTimeoutOrNull(6_000L) {
                                listOfNotNull(
                                    viewModel.refreshState(),
                                    viewModel.refreshApplistPerf()
                                ).joinAll()
                            }
                        } finally {
                            isRefreshing = false
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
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
                onOpenCharging = onOpenCharging,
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
    onOpenNetworkTests: () -> Unit = {},
    onOpenHostsManager: () -> Unit = {},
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
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOfNotNull(
                                viewModel.refreshNetworkEngineAll(runPing = false),
                                viewModel.refreshWifiTelemetry(),
                                viewModel.refreshAdbConfig()
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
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
                    targetTab = page,
                    onOpenNetworkTests = onOpenNetworkTests,
                    onOpenHostsManager = onOpenHostsManager
                )
            }
            item(key = "net_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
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

    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()
    val page3State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    LynxTabPager(
        pageCount = 4,
        selectedPage = uiState.selectedAudioTab.coerceIn(0, 3),
        onPageSelected = { viewModel.selectAudioTab(it) },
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
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            viewModel.refreshAudioSubsystem().join()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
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
    onBack: (() -> Unit)? = null,
    categoryIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onOpenExtensions: (() -> Unit)? = null,
    onOpenAddon: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    com.noir.lynx.feature.hud.ui.HudOsdStudioScreen(
        uiState = uiState,
        viewModel = viewModel,
        context = context,
        subscreenFling = subscreenFling,
        onBack = onBack,
        categoryIcon = categoryIcon,
        onOpenExtensions = onOpenExtensions,
        onOpenAddon = onOpenAddon,
        modifier = modifier
    )
}

