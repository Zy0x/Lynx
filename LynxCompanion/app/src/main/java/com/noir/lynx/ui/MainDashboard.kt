package com.noir.lynx.ui

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.battery.*
import com.noir.lynx.feature.battery.ui.*

import android.os.Bundle
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import kotlin.math.abs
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.noir.lynx.feature.cpu.ui.*
import com.noir.lynx.feature.gpu.ui.*
import com.noir.lynx.feature.thermal.ui.*
import com.noir.lynx.feature.telemetry.ui.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.memory.ui.*
import com.noir.lynx.feature.network.ui.*
import com.noir.lynx.feature.system.ui.*
import com.noir.lynx.feature.deviceinfo.ui.DeviceInfoHubScreen
import com.noir.lynx.feature.navigation.model.TuningCategory
import com.noir.lynx.designsystem.profile.AddAppRuleDialog
import com.noir.lynx.designsystem.profile.EditAppRuleDialog

@Composable
fun MainDashboard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onExtremeConfirmRequired: () -> Unit,
) {
    val state = uiState.state
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val dashboardFling = rememberFluidFlingBehavior()
    val tuningHubFling = rememberFluidFlingBehavior()
    val subscreenFling = rememberFluidFlingBehavior()

    var selectedToolsCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingMaintOverlay by remember { mutableStateOf<String?>(null) }
    var pendingMaintOverlayRequestKey by remember { mutableIntStateOf(0) }
    var pendingHardwareTest by remember { mutableStateOf<com.noir.lynx.feature.deviceinfo.ui.HardwareTestType?>(null) }
    var pendingHardwareTestRequestKey by remember { mutableIntStateOf(0) }
    var pendingScriptsTab by remember { mutableIntStateOf(0) }
    var pendingScriptsTabRequestKey by remember { mutableIntStateOf(0) }
    var deviceInfoInitialTab by remember { mutableStateOf<com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab?>(null) }
    var deviceInfoInitialTabRequestKey by remember { mutableIntStateOf(0) }
    val toolsHubFling = rememberFluidFlingBehavior()
    val toolsSubscreenFling = rememberFluidFlingBehavior()

    val openTool: (String, String?) -> Unit = { toolId, maintOverlay ->
        if (maintOverlay != null) {
            pendingMaintOverlay = maintOverlay
            pendingMaintOverlayRequestKey += 1
        }
        selectedToolsCategory = toolId
        viewModel.switchTab(3)
    }

    val isSubscreenOpen = (uiState.currentTab == 1 && uiState.selectedTuningCategory != null) ||
        (uiState.currentTab == 3 && selectedToolsCategory != null)
    val outerSwipeGuard = rememberLynxPagerSwipeGuard()
    val mainPagerState = rememberPagerState(
        initialPage = uiState.currentTab.coerceIn(0, 4),
        pageCount = { 5 },
    )
    var programmaticTargetTab by remember { mutableStateOf<Int?>(null) }
    val latestTab by rememberUpdatedState(uiState.currentTab)

    LaunchedEffect(uiState.currentTab) {
        viewModel.isUserScrolling = false
    }

    LaunchedEffect(mainPagerState) {
        snapshotFlow { mainPagerState.isScrollInProgress }
            .collect { scrolling ->
                viewModel.isUserScrolling = scrolling
            }
    }

    LaunchedEffect(uiState.currentTab, isSubscreenOpen) {
        val target = uiState.currentTab.coerceIn(0, 4)
        if (target != mainPagerState.currentPage) {
            programmaticTargetTab = target
            try {
                if (isSubscreenOpen || abs(target - mainPagerState.currentPage) > 1) {
                    mainPagerState.scrollToPage(target)
                } else {
                    mainPagerState.animateScrollToPage(
                        page = target,
                        animationSpec = tween(durationMillis = 220),
                    )
                }
            } finally {
                programmaticTargetTab = null
            }
        }
    }

    LaunchedEffect(mainPagerState.settledPage, mainPagerState.isScrollInProgress) {
        val settled = mainPagerState.settledPage.coerceIn(0, 4)
        if (!mainPagerState.isScrollInProgress &&
            programmaticTargetTab == null &&
            settled != uiState.currentTab
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.switchTab(settled)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.syncHudPrefs(context)
    }
    BackHandler(enabled = uiState.currentTab == 1 && uiState.selectedTuningCategory != null) {
        android.util.Log.i("LynxNavigation", "system-back category=${uiState.selectedTuningCategory}")
        viewModel.setSelectedTuningCategory(null)
    }
    BackHandler(enabled = (uiState.currentTab == 3) && selectedToolsCategory != null) {
        android.util.Log.i("LynxNavigation", "system-back toolsCategory=$selectedToolsCategory")
        selectedToolsCategory = null
    }
    BackHandler(
        enabled = uiState.currentTab in 1..4 &&
            uiState.selectedTuningCategory == null &&
            selectedToolsCategory == null
    ) {
        viewModel.switchTab(0)
    }
    LaunchedEffect(uiState.selectedTuningCategory) {
        if (uiState.selectedTuningCategory == "gpu") {
            viewModel.refreshGpuInfo()
            viewModel.refreshGraphicsCapabilities()
            viewModel.refreshDisplayRefreshRate()
        }
    }
    var showAddAppDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AppProfileRule?>(null) }
    var selectedTargetProfile by remember { mutableStateOf("performance") }

    val currentAccent = MaterialTheme.colorScheme.primary
    val showBottomDock = !isSubscreenOpen
    val snackbarHostState = LocalLynxSnackbar.current
    val ruleSnackScope = rememberCoroutineScope()

    // ── Edit App Profile Rule Sheet (M3 Unified) ────────────
    editingRule?.let { rule ->
        val isExistingRule = remember(rule, uiState.appProfileRules) {
            uiState.appProfileRules.any { it.packageName == rule.packageName }
        }
        val availableProfiles = remember(uiState.kernelProfileCatalog.profiles) {
            uiState.kernelProfileCatalog.profiles
                .filterNot { it.id.equals("auto", ignoreCase = true) }
                .map { it.id to it.name }
        }
        val hasGfxHzConflict = remember(rule.packageName, uiState.perAppGraphicsRules) {
            uiState.perAppGraphicsRules.any {
                it.packageName.equals(rule.packageName, ignoreCase = true) && it.targetRefreshRate > 0
            }
        }
        EditAppRuleDialog(
            rule = rule,
            isExistingRule = isExistingRule,
            supportedRefreshRates = uiState.supportedRefreshRates,
            availableProfiles = availableProfiles,
            hasGfxRefreshRateConflict = hasGfxHzConflict,
            onDismiss = { editingRule = null },
            onSave = { updatedRule ->
                viewModel.addOrUpdateAppProfileRule(context, updatedRule)
                editingRule = null
            },
            onDelete = { pkg ->
                val deletedSnapshot = uiState.appProfileRules.firstOrNull { it.packageName == pkg }
                viewModel.deleteAppProfileRule(context, pkg)
                viewModel.removeAppFromPerf(pkg)
                editingRule = null
                if (deletedSnapshot != null && snackbarHostState != null) {
                    ruleSnackScope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = "Aturan ${deletedSnapshot.appName} dihapus",
                            actionLabel = "Urungkan",
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            viewModel.addOrUpdateAppProfileRule(context, deletedSnapshot)
                        }
                    }
                }
            }
        )
    }

    // ── Add App Profile Rule Dialog (Modular Zen) ───────────
    if (showAddAppDialog) {
        AddAppRuleDialog(
            installedApps = uiState.installedAppList,
            configuredRules = uiState.appProfileRules,
            defaultTargetProfile = selectedTargetProfile,
            onDismiss = { showAddAppDialog = false },
            onSelectApp = { newRule ->
                editingRule = newRule
                showAddAppDialog = false
            }
        )
    }

    CompositionLocalProvider(LocalLynxPagerSwipeGuard provides outerSwipeGuard) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeepOled)
    ) {
        // ── 1. Full Edge-to-Edge Swipeable Top-Level Tabs (Glides behind Navbar) ────
        // Disable outer swipe on subscreens, Device Info (owns inner 10-tab pager), or guarded horizontal strips
        HorizontalPager(
            state = mainPagerState,
            beyondViewportPageCount = 0,
            userScrollEnabled = !isSubscreenOpen && uiState.currentTab != 2 && !outerSwipeGuard.isLocked,
            key = { page -> page },
            flingBehavior = PagerDefaults.flingBehavior(
                state = mainPagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
            ),
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
            // ── TAB 0: DASHBOARD ────────────────────────────────────────
            0 -> {
                val dashboardLazyState = rememberLazyListState()
                LaunchedEffect(dashboardLazyState) {
                    snapshotFlow { dashboardLazyState.isScrollInProgress }
                        .collect { scrolling ->
                            if (latestTab == 0) {
                                viewModel.isUserScrolling = scrolling || mainPagerState.isScrollInProgress
                            }
                        }
                }
                DashboardTabContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    currentAccent = currentAccent,
                    dashboardLazyState = dashboardLazyState,
                    dashboardFling = dashboardFling,
                    onExtremeConfirmRequired = onExtremeConfirmRequired,
                    onNavigateToProfilesCatalog = {
                        android.util.Log.i("LynxNavigation", "navigating to profiles catalog (tab 0)")
                        viewModel.setSelectedProfileTab(0)
                        viewModel.setSelectedTuningCategory("profiles")
                        viewModel.switchTab(1)
                    },
                    onNavigateToAutomationRules = {
                        android.util.Log.i("LynxNavigation", "navigating to automation rules (tab 1)")
                        viewModel.setSelectedProfileTab(1)
                        viewModel.setSelectedTuningCategory("profiles")
                        viewModel.switchTab(1)
                    },
                    onNavigateToTuningCategory = { categoryId ->
                        android.util.Log.i("LynxNavigation", "navigating from dashboard to tuning=$categoryId")
                        viewModel.setSelectedTuningCategory(categoryId)
                        viewModel.switchTab(1)
                    },
                    onNavigateToDiagnostics = {
                        android.util.Log.i("LynxNavigation", "navigating to diagnostics log hub")
                        selectedToolsCategory = com.noir.lynx.feature.navigation.model.ToolsCategory.LOG_CENTER.id
                        viewModel.switchTab(3)
                    }
                )
            }
            // ── TAB 1: TUNING HUB ────────────────────────────────────────
            1 -> {
                val tuningHubLazyState = rememberLazyListState()
                LaunchedEffect(tuningHubLazyState) {
                    snapshotFlow { tuningHubLazyState.isScrollInProgress }
                        .collect { scrolling ->
                            if (latestTab == 1) {
                                viewModel.isUserScrolling = scrolling || mainPagerState.isScrollInProgress
                            }
                        }
                }
                TuningTabContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    selectedCategory = uiState.selectedTuningCategory,
                    onSelectedCategoryChange = {
                        android.util.Log.i("LynxNavigation", "onSelectedCategoryChange: $it")
                        viewModel.setSelectedTuningCategory(it)
                    },
                    tuningHubLazyState = tuningHubLazyState,
                    tuningHubFling = tuningHubFling,
                    subscreenFling = subscreenFling,
                    onAddAppClick = { showAddAppDialog = true },
                    onEditRuleClick = { editingRule = it },
                    onExtremeConfirmRequired = onExtremeConfirmRequired,
                    onNavigateToTool = openTool,
                    onOpenScriptsTab = { tab ->
                        pendingScriptsTab = tab
                        pendingScriptsTabRequestKey += 1
                        selectedToolsCategory = com.noir.lynx.feature.navigation.model.ToolsCategory.SCRIPTS_PROCESSES.id
                        viewModel.switchTab(3)
                    }
                )
            }

            // ── TAB 2: DEVICE INFO HUB (FULL-DEPTH READ-ONLY INSPECTOR) ─
            2 -> DeviceInfoHubScreen(
                initialTab = deviceInfoInitialTab,
                initialTabRequestKey = deviceInfoInitialTabRequestKey,
                onOpenTool = { toolId -> openTool(toolId, null) },
                onOpenTuning = { categoryId ->
                    viewModel.setSelectedTuningCategory(categoryId)
                    viewModel.switchTab(1)
                },
                onOpenHardwareTest = { testType ->
                    pendingHardwareTest = testType
                    pendingHardwareTestRequestKey += 1
                    selectedToolsCategory = com.noir.lynx.feature.navigation.model.ToolsCategory.HARDWARE_TESTS.id
                    viewModel.switchTab(3)
                }
            )

            // ── TAB 3: TOOLS (CATEGORIZED TOOLS & LAB HUB) ─
            3 -> {
                val toolsHubLazyState = rememberLazyListState()
                LaunchedEffect(toolsHubLazyState) {
                    snapshotFlow { toolsHubLazyState.isScrollInProgress }
                        .collect { scrolling ->
                            if (latestTab == 3) {
                                viewModel.isUserScrolling = scrolling || mainPagerState.isScrollInProgress
                            }
                        }
                }
                ToolsTabContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    selectedCategory = selectedToolsCategory,
                    onSelectedCategoryChange = {
                        android.util.Log.i("LynxNavigation", "onSelectedToolsCategoryChange: $it")
                        selectedToolsCategory = it
                    },
                    toolsHubLazyState = toolsHubLazyState,
                    toolsHubFling = toolsHubFling,
                    toolsSubscreenFling = toolsSubscreenFling,
                    initialMaintOverlay = pendingMaintOverlay,
                    initialMaintOverlayRequestKey = pendingMaintOverlayRequestKey,
                    initialHardwareTest = pendingHardwareTest,
                    initialHardwareTestRequestKey = pendingHardwareTestRequestKey,
                    onInitialHardwareTestConsumed = { pendingHardwareTest = null },
                    initialScriptsTab = pendingScriptsTab,
                    initialScriptsTabRequestKey = pendingScriptsTabRequestKey,
                    onNavigateToTuning = { targetCategory ->
                        viewModel.setSelectedTuningCategory(targetCategory)
                        viewModel.switchTab(1)
                    },
                    onNavigateToAppInspector = {
                        deviceInfoInitialTab = com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab.APPS
                        deviceInfoInitialTabRequestKey += 1
                        viewModel.switchTab(2)
                    }
                )
            }

            // ── TAB 4: SETTINGS & PREFERENCES (DEDICATED APP SETTINGS) ─
            4 -> SettingsTabContent(
                uiState = uiState,
                viewModel = viewModel,
                currentAccent = currentAccent
            )
            }
        }

        // ── 2. Bottom Vignette & Capsule Dock ONLY on Top-Level Hub Tabs ──────
        if (showBottomDock) {
            val scrimBg = MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(115.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                scrimBg.copy(alpha = 0.55f),
                                scrimBg.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
            MainDashboardDockHost(
                mainPagerState = mainPagerState,
                currentTab = uiState.currentTab,
                currentAccent = currentAccent,
                onSelectTab = { index -> viewModel.switchTab(index) },
            )
        }

        // ── 3. Material Design 3 SnackbarHost ──────────────────────────
        if (snackbarHostState != null) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = if (showBottomDock) 88.dp else 16.dp)
            ) { data ->
                Snackbar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = TextPrimary,
                    shape = RoundedCornerShape(14.dp),
                    action = data.visuals.actionLabel?.let { label ->
                        {
                            TextButton(onClick = { data.performAction() }) {
                                Text(label, color = currentAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                ) {
                    Text(
                        text = data.visuals.message,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun BoxScope.MainDashboardDockHost(
    mainPagerState: androidx.compose.foundation.pager.PagerState,
    currentTab: Int,
    currentAccent: Color,
    onSelectTab: (Int) -> Unit,
) {
    val dockTab by remember(mainPagerState, currentTab) {
        derivedStateOf {
            if (mainPagerState.isScrollInProgress) {
                mainPagerState.currentPage.coerceIn(0, 4)
            } else {
                currentTab
            }
        }
    }
    LynxBottomNavigationDock(dockTab, currentAccent, onSelectTab)
}
