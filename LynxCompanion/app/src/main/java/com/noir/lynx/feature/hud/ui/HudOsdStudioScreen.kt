package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudOsdOverrideStore
import com.noir.lynx.feature.hud.data.HudOsdUndoToken
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.toggleGameHud
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * OSD Studio v4 — Opsi 1 (Header-Free, Equal-Width Tabs, Full-Height Scope Overlay, Docked Live Strip):
 * - Unified `LynxSubscreenTopBar` houses clickable `Global [N] ⌄ · Aktif` scope selector + master HUD Switch.
 * - Eliminates the middle `[Global ⌄] [Pratinjau | Langsung]` bar (+56 dp vertical gain!).
 * - Portrait Side-by-Side (`128 dp` phone + `Live` button + `2×3` flush grid) & Landscape zero-gap 2 rows.
 * - Docked slim Live Mode strip replaces the old bottom floating pill so `‹ Pratinjau` is unmistakable.
 * - Full-height `HudOsdScopePopover` overlay (~95% screen height) mounted at root `Box`.
 * - 6 equal-width tabs (`Preset | Metrik | Gaya | Grafik | Posisi | Sidebar`) with zero right dead gap.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HudOsdStudioScreen(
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
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current

    val store = remember(context) { HudPreferencesStore(context) }
    val overrideStore = remember(context) { HudOsdOverrideStore(context) }
    val catalog = remember(context) { HudAppCatalog(context) }

    val prefs by store.changes.collectAsState(initial = store.read())
    val ovVersion by overrideStore.versionFlow.collectAsState(initial = 0)
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val installedApps by remember(catalog, refreshTrigger) { catalog.apps }.collectAsState(initial = emptyList())

    val manualApps = remember(ovVersion) { overrideStore.readManualPackages() }
    val overridePkgs = remember(ovVersion) { overrideStore.overridePackages() }
    val customPresets = remember(ovVersion) { overrideStore.readCustomPresets() }

    var selectedScope by rememberSaveable { mutableStateOf(HudOsdOverrideStore.GLOBAL_SCOPE) }
    var scopePopoverOpen by remember { mutableStateOf(false) }
    var zoomModalOpen by rememberSaveable { mutableStateOf(false) }
    var liveMode by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var subMetrikTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Metrik, 1 = Kolom
    var subSidebarTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Bilah & Gestur, 1 = Performa
    var activeCol by rememberSaveable { mutableIntStateOf(0) }
    var activeCustomPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedScene by rememberSaveable { mutableStateOf(HudSceneBackdrop.TWILIGHT) }
    var inlineZoom by rememberSaveable { mutableFloatStateOf(1f) }
    var previewIdle by rememberSaveable { mutableStateOf(false) }
    var spikeSignal by remember { mutableIntStateOf(0) }

    // Smart Auto-Slim preview state (persisted across rotation/recreation via rememberSaveable)
    var savedCollapseModeName by rememberSaveable { mutableStateOf(HudPreviewCollapseMode.EXPANDED.name) }
    var savedAutoSlimSuppressed by rememberSaveable { mutableStateOf(false) }
    val slimThresholdPx = with(density) { 42.dp.roundToPx() }
    val expandTopPx = with(density) { 4.dp.roundToPx() }
    val collapseController = remember(slimThresholdPx, expandTopPx) {
        HudPreviewCollapseController(
            initialMode = runCatching { HudPreviewCollapseMode.valueOf(savedCollapseModeName) }
                .getOrDefault(HudPreviewCollapseMode.EXPANDED),
            initialAutoSlimSuppressed = savedAutoSlimSuppressed,
            slimThresholdPx = slimThresholdPx,
            expandTopPx = expandTopPx
        )
    }
    var collapseMode by remember { mutableStateOf(collapseController.mode) }
    var autoSlimSuppressed by remember { mutableStateOf(collapseController.autoSlimSuppressed) }
    val syncCollapseState: () -> Unit = {
        collapseMode = collapseController.mode
        autoSlimSuppressed = collapseController.autoSlimSuppressed
        savedCollapseModeName = collapseController.mode.name
        savedAutoSlimSuppressed = collapseController.autoSlimSuppressed
    }

    // HorizontalPager swipe guard counter (sliders, steppers, popovers, modal)
    var pagerSwipeLocks by remember { mutableIntStateOf(0) }
    val swipeGuard = remember {
        object : OsdPagerSwipeGuard {
            override fun acquire(): () -> Unit {
                pagerSwipeLocks += 1
                var released = false
                return {
                    if (!released) {
                        released = true
                        pagerSwipeLocks = (pagerSwipeLocks - 1).coerceAtLeast(0)
                    }
                }
            }
        }
    }

    // Always open in Landscape live preview (games run in landscape); user can toggle to Potret manually.
    var isPortrait by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(liveMode, scopePopoverOpen, zoomModalOpen, store, lifecycleOwner) {
        val syncFlags: (Boolean) -> Unit = { resumed ->
            if (!resumed) {
                store.setOsdSuppressLive(false)
                store.setOsdLiveTestActive(false)
            } else {
                val suppress = !liveMode || scopePopoverOpen || zoomModalOpen
                store.setOsdSuppressLive(suppress)
                store.setOsdLiveTestActive(liveMode && !scopePopoverOpen && !zoomModalOpen)
            }
        }
        syncFlags(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> syncFlags(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> syncFlags(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            store.setOsdSuppressLive(false)
            store.setOsdLiveTestActive(false)
        }
    }

    if (zoomModalOpen) {
        BackHandler { zoomModalOpen = false }
    } else if (scopePopoverOpen) {
        BackHandler { scopePopoverOpen = false }
    } else if (liveMode) {
        BackHandler { liveMode = false }
    }

    val globalCfg = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }
    val isGlobalScope = selectedScope == HudOsdOverrideStore.GLOBAL_SCOPE
    val hasScopeOverride = remember(selectedScope, ovVersion) {
        !isGlobalScope && overrideStore.hasOverride(selectedScope)
    }
    val effectiveCfg = remember(selectedScope, globalCfg, ovVersion) {
        if (isGlobalScope) globalCfg
        else overrideStore.readOverride(selectedScope, globalCfg) ?: globalCfg
    }
    val selectedScopeLabel = remember(selectedScope, installedApps, manualApps) {
        if (isGlobalScope) "Global"
        else installedApps.firstOrNull { it.packageName.equals(selectedScope, true) }?.label
            ?: manualApps.firstOrNull { it.packageName.equals(selectedScope, true) }?.label
            ?: selectedScope.substringAfterLast('.')
    }

    val notifyUndo: (String, HudOsdUndoToken) -> Unit = { message, token ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Urungkan",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                if (token.scope == HudOsdOverrideStore.GLOBAL_SCOPE && token.globalPrefs != null) {
                    store.restoreOsdSnapshot(token.globalPrefs)
                } else {
                    overrideStore.saveOverrideRaw(token.scope, token.overrideRawJson)
                }
            }
        }
    }

    val captureUndoToken: (String) -> HudOsdUndoToken = { targetScope ->
        if (targetScope == HudOsdOverrideStore.GLOBAL_SCOPE) {
            HudOsdUndoToken(targetScope, store.read(), null)
        } else {
            HudOsdUndoToken(targetScope, null, overrideStore.readOverrideRaw(targetScope))
        }
    }

    val mutateConfig: ((HudOsdConfig) -> HudOsdConfig) -> Unit = { transform ->
        val next = transform(effectiveCfg)
        activeCustomPresetId = null
        if (isGlobalScope) store.applyOsdConfigGlobal(next)
        else overrideStore.saveOverride(selectedScope, next)
    }

    val metricGroups = remember {
        listOf(
            MetricGroupUi(
                title = "Frame Rate & Layar", icon = Icons.Rounded.Speed, accentColor = Color(0xFF00F5A0),
                items = listOf(
                    MetricUiItem(HudMetric.FPS, "FPS Game", "FPS", Icons.Rounded.Speed, "119"),
                    MetricUiItem(HudMetric.FPS_LOW, "1% Low FPS", "1%L", Icons.Rounded.Analytics, "96"),
                    MetricUiItem(HudMetric.FRAME_TIME, "Frame Time", "FT", Icons.Rounded.Timer, "8.4ms"),
                    MetricUiItem(HudMetric.FRAME_AVERAGE, "Rata-rata Frame", "AVG", Icons.Rounded.Timeline, "8.6ms"),
                    MetricUiItem(HudMetric.DISPLAY_HZ, "Refresh Layar", "HZ", Icons.Rounded.Smartphone, "120Hz")
                )
            ),
            MetricGroupUi(
                title = "Prosesor & Grafis", icon = Icons.Rounded.Memory, accentColor = Color(0xFF38BDF8),
                items = listOf(
                    MetricUiItem(HudMetric.CPU_LOAD, "Beban CPU", "CPU", Icons.Rounded.Memory, "42%"),
                    MetricUiItem(HudMetric.CPU_CLOCK, "Clock CPU", "C·CLK", Icons.Rounded.DeveloperBoard, "1958M"),
                    MetricUiItem(HudMetric.GPU_LOAD, "Beban GPU", "GPU", Icons.Rounded.SportsEsports, "68%"),
                    MetricUiItem(HudMetric.GPU_CLOCK, "Clock GPU", "CLK", Icons.Rounded.VideogameAsset, "912M")
                )
            ),
            MetricGroupUi(
                title = "Memori & Suhu", icon = Icons.Rounded.DeviceThermostat, accentColor = Color(0xFFFBBF24),
                items = listOf(
                    MetricUiItem(HudMetric.RAM_USED, "RAM Terpakai", "RAM", Icons.Rounded.Storage, "5.2G"),
                    MetricUiItem(HudMetric.SOC_TEMP, "Suhu SoC", "SoC", Icons.Rounded.DeviceThermostat, "42°C"),
                    MetricUiItem(HudMetric.CPU_TEMP, "Suhu CPU", "CPU°", Icons.Rounded.Thermostat, "43°C"),
                    MetricUiItem(HudMetric.GPU_TEMP, "Suhu GPU", "GPU°", Icons.Rounded.LocalFireDepartment, "43°C")
                )
            ),
            MetricGroupUi(
                title = "Daya & Baterai", icon = Icons.Rounded.BatteryChargingFull, accentColor = Color(0xFFFB923C),
                items = listOf(
                    MetricUiItem(HudMetric.BATTERY_TEMP, "Suhu Baterai", "BAT°", Icons.Rounded.Thermostat, "36°C"),
                    MetricUiItem(HudMetric.BATTERY_CURRENT, "Arus Baterai", "mA", Icons.Rounded.Bolt, "-1180mA"),
                    MetricUiItem(HudMetric.BATTERY_POWER, "Daya Baterai", "PWR", Icons.Rounded.PowerSettingsNew, "4.7W")
                )
            )
        )
    }

    val curPosX = if (isPortrait) prefs.osdPosXPort else prefs.osdPosXLand
    val curPosY = if (isPortrait) prefs.osdPosYPort else prefs.osdPosYLand
    val curHandleY = if (isPortrait) prefs.handleYPortraitFraction else prefs.handleYLandscapeFraction
    val curHandleX = if (isPortrait) prefs.handleFreeXPort else prefs.handleFreeXLand
    val effPreviewDockRight = HudOsdPolicy.resolveEffectiveDockRight(prefs.dockRight, effectiveCfg.handleDockSide)

    val tabLabels = remember { listOf("Preset", "Metrik", "Gaya", "Grafik", "Posisi", "Sidebar") }
    val pagerState = rememberPagerState(initialPage = selectedTab.coerceIn(0, tabLabels.lastIndex), pageCount = { tabLabels.size })
    val pageListStates: List<LazyListState> = List(tabLabels.size) { rememberLazyListState() }

    val activeTabIndex = pagerState.currentPage
    val highlightCol = if (
        activeTabIndex == 1 && subMetrikTab == 1 &&
        effectiveCfg.layout != HudOsdLayout.HORIZONTAL &&
        effectiveCfg.layout != HudOsdLayout.PILL &&
        effectiveCfg.columns > 1
    ) activeCol.coerceIn(0, effectiveCfg.columns - 1) else -1
    val highlightEdge = activeTabIndex == 5 && subSidebarTab == 0

    // Sync tab clicks <-> pager swipes + smart collapse state on tab switch
    LaunchedEffect(pagerState.settledPage) {
        val settled = pagerState.settledPage.coerceIn(0, tabLabels.lastIndex)
        if (settled != selectedTab) {
            selectedTab = settled
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            collapseController.onTabChanged(System.currentTimeMillis())
            syncCollapseState()
        }
    }

    val activeListState = pageListStates.getOrElse(activeTabIndex) { pageListStates[0] }
    val isLandscapeWide = LocalConfiguration.current.screenWidthDp >= 600

    // Smart Auto-Slim scroll observer (ONLY in portrait stack mode; never fights manual fold or user-pinned open)
    LaunchedEffect(activeListState, liveMode, isLandscapeWide, collapseController) {
        if (liveMode || isLandscapeWide) return@LaunchedEffect
        var prevIndex = activeListState.firstVisibleItemIndex
        var prevOffset = activeListState.firstVisibleItemScrollOffset
        snapshotFlow {
            Triple(
                activeListState.firstVisibleItemIndex,
                activeListState.firstVisibleItemScrollOffset,
                activeListState.canScrollForward || activeListState.canScrollBackward
            )
        }
            .distinctUntilChanged()
            .collect { (idx, off, hasOverflow) ->
                val scrollingForward = idx > prevIndex || (idx == prevIndex && off > prevOffset + 2)
                val scrollingBackward = idx < prevIndex || (idx == prevIndex && off < prevOffset - 2)
                prevIndex = idx
                prevOffset = off
                if (activeListState.isScrollInProgress &&
                    collapseController.onScroll(
                        firstVisibleIndex = idx,
                        firstVisibleOffsetPx = off,
                        isScrollingForward = scrollingForward,
                        isScrollingBackward = scrollingBackward,
                        hasOverflow = hasOverflow,
                        nowMs = System.currentTimeMillis()
                    )
                ) {
                    syncCollapseState()
                }
            }
    }

    val onUnfoldPreview: () -> Unit = {
        val newlySuppressed = collapseController.onUserExpand(System.currentTimeMillis())
        syncCollapseState()
        if (newlySuppressed) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val res = snackbarHostState.showSnackbar(
                    message = "Auto-lipat dimatikan agar pratinjau tetap terbuka",
                    actionLabel = "Aktifkan",
                    duration = SnackbarDuration.Short
                )
                if (res == SnackbarResult.ActionPerformed) {
                    collapseController.onReenableAutoSlim(System.currentTimeMillis())
                    syncCollapseState()
                }
            }
        }
    }
    val onFoldPreview: () -> Unit = {
        collapseController.onUserFold(System.currentTimeMillis())
        syncCollapseState()
    }
    val onReenableAutoSlim: () -> Unit = {
        collapseController.onReenableAutoSlim(System.currentTimeMillis())
        syncCollapseState()
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("Auto-lipat saat scroll aktif lagi", duration = SnackbarDuration.Short)
        }
    }

    val previewBlock: @Composable (Modifier) -> Unit = { m ->
        val isSlimNow = !isLandscapeWide && collapseMode != HudPreviewCollapseMode.EXPANDED
        Surface(
            color = colorScheme.surfaceContainerLowest,
            shadowElevation = 0.dp,
            modifier = m
        ) {
            HudLivePreviewStage(
                config = effectiveCfg,
                onToggleClickThrough = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    mutateConfig { it.copy(clickThrough = !it.clickThrough) }
                },
                compactControls = false,
                pinned = prefs.pinned,
                isHudActive = uiState.isGameHudActive,
                isPortrait = isPortrait,
                onToggleOrientation = { isPortrait = !isPortrait },
                selectedScene = selectedScene,
                onSceneSelected = { selectedScene = it },
                posXFrac = curPosX,
                posYFrac = curPosY,
                onPositionChanged = { x, y -> store.setOsdPositionFraction(!isPortrait, x, y) },
                highlightColumnIndex = highlightCol,
                dockRight = effPreviewDockRight,
                handleYFrac = curHandleY,
                handleFreeXFrac = curHandleX,
                onHandleYChanged = { y -> store.setHandleYFraction(!isPortrait, y) },
                highlightEdgeHandle = highlightEdge,
                slim = isSlimNow,
                autoSlimSuppressed = autoSlimSuppressed,
                onUnfoldFromSlim = onUnfoldPreview,
                onFoldPreview = onFoldPreview,
                onReenableAutoSlim = onReenableAutoSlim,
                onExpandModal = { zoomModalOpen = true },
                onEnterLiveMode = {
                    // Transient live preview ONLY: never flip persistent store.pin(true).
                    // osdLiveTestActive keeps the real overlay visible solely while inside Overlay Game (HUD)
                    // and automatically closes on exit/pause unless the user explicitly enables Pin OSD.
                    liveMode = true
                },
                zoom = inlineZoom,
                onZoomChanged = { inlineZoom = it },
                isIdleExternal = previewIdle,
                onIdleChanged = { previewIdle = it },
                spikeSignal = spikeSignal,
                onTriggerSpike = { previewIdle = false; spikeSignal += 1 },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = if (isSlimNow) 4.dp else 8.dp)
            )
        }
    }

    val scopeBanner: @Composable () -> Unit = {
        if (!isGlobalScope) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = if (hasScopeOverride) Color(0x1F7DDA9B) else colorScheme.surfaceContainer,
                border = BorderStroke(0.7.dp, if (hasScopeOverride) Color(0x557DDA9B) else Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hasScopeOverride) "Override khusus: $selectedScopeLabel"
                        else "$selectedScopeLabel mengikuti Global",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasScopeOverride) Color(0xFFA7F3D0) else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = {
                            if (hasScopeOverride) {
                                notifyUndo("Override $selectedScopeLabel dihapus", captureUndoToken(selectedScope))
                                overrideStore.deleteOverride(selectedScope)
                            } else {
                                overrideStore.saveOverride(selectedScope, globalCfg)
                            }
                        },
                        shape = RoundedCornerShape(9.dp),
                        color = if (hasScopeOverride) colorScheme.surfaceContainerHigh else colorScheme.primaryContainer,
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                            Text(
                                text = if (hasScopeOverride) "Ikut Global" else "Override",
                                fontSize = 10.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (hasScopeOverride) colorScheme.onSurface else colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }

    val controlsPane: @Composable (Modifier) -> Unit = { m ->
        Column(modifier = m.fillMaxSize()) {
            // Spacious 48 dp underline tab bar (auto-scrolls active tab into view on swipe)
            StudioUnderlineTabBar(
                labels = tabLabels,
                selectedIndex = pagerState.currentPage,
                onSelect = { target ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (target != pagerState.currentPage) {
                        collapseController.onTabChanged(System.currentTimeMillis())
                        syncCollapseState()
                        scope.launch { pagerState.animateScrollToPage(target, animationSpec = tween(240)) }
                    }
                }
            )

            // Swipeable 6-page HorizontalPager — protected against slider/stepper/popover/modal conflicts!
            CompositionLocalProvider(LocalOsdPagerSwipeGuard provides swipeGuard) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !scopePopoverOpen && !zoomModalOpen && pagerSwipeLocks == 0,
                    beyondViewportPageCount = 1,
                    key = { it },
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        pagerSnapDistance = PagerSnapDistance.atMost(1)
                    ),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { page ->
                    val listState = pageListStates[page]
                    LazyColumn(
                        state = listState,
                        flingBehavior = subscreenFling,
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = 80.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!isGlobalScope) {
                            item(key = "scope_banner_p$page") { scopeBanner() }
                        }
                        item(key = "studio_page_$page") {
                            when (page) {
                                0 -> StudioPresetTab(
                                    pinned = prefs.pinned,
                                    isHudActive = uiState.isGameHudActive,
                                    onActivateHud = { viewModel.toggleGameHud(context, true) },
                                    onTogglePin = { nextPin ->
                                        if (nextPin && !uiState.isGameHudActive) {
                                            store.pin(true)
                                            viewModel.toggleGameHud(context, true)
                                            scope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                val res = snackbarHostState.showSnackbar(
                                                    message = "Layanan HUD ikut diaktifkan agar Monitor FPS tampil.",
                                                    actionLabel = "Batalkan",
                                                    duration = SnackbarDuration.Short
                                                )
                                                if (res == SnackbarResult.ActionPerformed) {
                                                    store.pin(false)
                                                    viewModel.toggleGameHud(context, false)
                                                }
                                            }
                                        } else {
                                            store.pin(nextPin)
                                            if (!nextPin && uiState.isGameHudActive) {
                                                scope.launch {
                                                    snackbarHostState.currentSnackbarData?.dismiss()
                                                    snackbarHostState.showSnackbar(
                                                        message = "Monitor FPS disembunyikan · Sidebar tetap aktif.",
                                                        duration = SnackbarDuration.Short
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    config = effectiveCfg,
                                    customPresets = customPresets,
                                    activeCustomId = activeCustomPresetId,
                                    onApplyBuiltIn = { preset, title ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        notifyUndo("Preset $title diterapkan", captureUndoToken(selectedScope))
                                        val p = HudOsdPolicy.presetSpec(preset)
                                        activeCustomPresetId = null
                                        mutateConfig { cur ->
                                            cur.copy(
                                                layout = p.layout,
                                                colorScheme = p.colorScheme,
                                                graphMode = p.graphMode,
                                                clickThrough = p.clickThrough,
                                                tidyGrid = p.tidyGrid,
                                                zeroChrome = p.zeroChrome,
                                                showFps = p.showFps,
                                                scale = p.scale,
                                                bgOpacity = p.bgOpacity,
                                                textOpacity = p.textOpacity,
                                                selectedKeys = p.selectedKeys,
                                                columns = p.columns,
                                                columnAlign = p.columnAlign,
                                                labelMode = p.labelMode,
                                                columnDivider = p.columnDivider,
                                                rowDivider = p.rowDivider,
                                                columnGapDp = p.columnGapDp,
                                                rowGapDp = p.rowGapDp,
                                                columnPlanCsv = ""
                                            )
                                        }
                                        activeCol = 0
                                    },
                                    onApplyCustom = { cp ->
                                        runCatching {
                                            val parsed = HudOsdPolicy.fromJson(JSONObject(cp.configJson), effectiveCfg)
                                            notifyUndo("Preset ${cp.name} diterapkan", captureUndoToken(selectedScope))
                                            activeCustomPresetId = cp.id
                                            if (isGlobalScope) store.applyOsdConfigGlobal(parsed)
                                            else overrideStore.saveOverride(selectedScope, parsed)
                                        }
                                    },
                                    onSaveCustom = { name ->
                                        val saved = overrideStore.addCustomPreset(name, effectiveCfg)
                                        activeCustomPresetId = saved.id
                                    },
                                    onDeleteCustom = { id ->
                                        if (activeCustomPresetId == id) activeCustomPresetId = null
                                        overrideStore.deleteCustomPreset(id)
                                    },
                                    onImportJson = { imported ->
                                        notifyUndo("JSON diterapkan", captureUndoToken(selectedScope))
                                        activeCustomPresetId = null
                                        if (isGlobalScope) store.applyOsdConfigGlobal(imported)
                                        else overrideStore.saveOverride(selectedScope, imported)
                                    },
                                    onRestoreAllDefaults = {
                                        notifyUndo("Setelan dikembalikan ke awal", captureUndoToken(selectedScope))
                                        activeCustomPresetId = null
                                        if (isGlobalScope) {
                                            store.applyOsdConfigGlobal(HudOsdConfig())
                                            store.resetOsdPosition()
                                        } else {
                                            overrideStore.saveOverride(selectedScope, HudOsdConfig())
                                        }
                                        activeCol = 0
                                    },
                                    onOpenExtensions = onOpenExtensions,
                                    onOpenAddon = onOpenAddon
                                )
                                1 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StudioSubSegmentRow(
                                        leftLabel = "Metrik",
                                        rightLabel = "Kolom",
                                        selectedIndex = subMetrikTab,
                                        onSelect = { subMetrikTab = it }
                                    )
                                    if (subMetrikTab == 0) {
                                        OsdStudioMetricsTab(
                                            config = effectiveCfg,
                                            groups = metricGroups,
                                            onUpdate = mutateConfig,
                                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                                        )
                                    } else {
                                        OsdColumnCustomizationCard(
                                            config = effectiveCfg,
                                            store = store,
                                            activeCol = activeCol,
                                            onSelectCol = { activeCol = it },
                                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) },
                                            onMutateConfig = mutateConfig
                                        )
                                    }
                                }
                                2 -> OsdStudioStyleTab(
                                    config = effectiveCfg,
                                    onUpdate = mutateConfig,
                                    onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                                )
                                3 -> OsdStudioGraphTab(
                                    config = effectiveCfg,
                                    onUpdate = mutateConfig,
                                    onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                                )
                                4 -> OsdStudioPositionTab(
                                    config = effectiveCfg,
                                    curX = curPosX,
                                    curY = curPosY,
                                    isPortrait = isPortrait,
                                    onSetPos = { x, y -> store.setOsdPositionFraction(!isPortrait, x, y) },
                                    onResetPos = { store.resetOsdPosition() },
                                    onUpdate = mutateConfig,
                                    onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                                )
                                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StudioSubSegmentRow(
                                        leftLabel = "Bilah & Gestur",
                                        rightLabel = "Performa",
                                        selectedIndex = subSidebarTab,
                                        onSelect = { subSidebarTab = it }
                                    )
                                    if (subSidebarTab == 0) {
                                        OsdStudioEdgeTab(
                                            config = effectiveCfg,
                                            dockRight = prefs.dockRight,
                                            handleYLand = prefs.handleYLandscapeFraction,
                                            handleYPort = prefs.handleYPortraitFraction,
                                            handleXLand = prefs.handleFreeXLand,
                                            handleXPort = prefs.handleFreeXPort,
                                            isGlobalScope = isGlobalScope,
                                            isPortrait = isPortrait,
                                            onSetDockRight = { store.setDockRight(it) },
                                            onSetHandleY = { land, y -> store.setHandleYFraction(land, y) },
                                            onSetHandleX = { land, x -> store.setHandleFreeXFraction(land, x) },
                                            onUpdate = mutateConfig,
                                            onResetEdge = {
                                                store.resetSidebarEdge()
                                                if (!isGlobalScope) {
                                                    mutateConfig {
                                                        it.copy(
                                                            handleWidthDp = 5, handleLengthDp = 56, handleOpacityPct = 85,
                                                            handleColorHex = "#FFFFFF", handleFadeSec = 0,
                                                            handleSingleTapAction = "sidebar", handleDoubleTapAction = "none",
                                                            handleLongPressAction = "drag", handleSwipeInAction = "sidebar",
                                                            handleFreeFloat = false, handleLocked = false, handleHideOnIme = true,
                                                            handleDockSide = "global", drawerBgOpacityPct = 94, drawerHiddenTilesCsv = "",
                                                            bypassCutout = true, bypassStatusBar = true
                                                        )
                                                    }
                                                }
                                            },
                                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                                        )
                                    } else {
                                        OsdStudioPerfTab(
                                            config = effectiveCfg,
                                            onUpdate = mutateConfig
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val caretAngle by animateFloatAsState(
        targetValue = if (scopePopoverOpen) 180f else 0f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
        label = "scopeCaret"
    )
    val hudToggleDesc = com.noir.lynx.core.locale.localizedUiText(
        if (uiState.isGameHudActive) "Nonaktifkan Overlay Game" else "Aktifkan Overlay Game"
    )
    val scopeChipDesc = com.noir.lynx.core.locale.localizedUiText("Pilih preset aplikasi: $selectedScopeLabel")

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Unified MD3 TopBar: Scope selector embedded in subtitle (44dp hitbox) + master HUD Switch
            LynxSubscreenTopBar(
                title = "Overlay Game (HUD)",
                onBack = {
                    if (liveMode) liveMode = false else onBack?.invoke()
                },
                backContentDescription = if (liveMode) "Kembali ke mode Pratinjau" else "Kembali ke Pusat Tuning",
                categoryIcon = categoryIcon,
                categoryAccent = colorScheme.primary,
                subtitleContent = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { scopePopoverOpen = !scopePopoverOpen }
                            .semantics { contentDescription = scopeChipDesc },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Overlay Game (HUD)",
                            color = colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = selectedScopeLabel,
                                fontSize = 11.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (hasScopeOverride || (isGlobalScope && overridePkgs.isNotEmpty())) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.primary.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = if (hasScopeOverride) "Khusus" else "${overridePkgs.size}",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = caretAngle }
                            )
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.isGameHudActive) Color(0xFF7DDA9B)
                                        else colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    )
                            )
                            Text(
                                text = if (uiState.isGameHudActive) "Sidebar & OSD aktif" else "HUD mati",
                                fontSize = 10.6.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            ) {
                Switch(
                    checked = uiState.isGameHudActive,
                    onCheckedChange = { viewModel.toggleGameHud(context, it) },
                    modifier = Modifier.semantics { contentDescription = hudToggleDesc },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colorScheme.onPrimary,
                        checkedTrackColor = colorScheme.primary,
                        uncheckedThumbColor = colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                        uncheckedBorderColor = colorScheme.outline
                    )
                )
            }

            // 2. Workspace: Pinned Preview (or docked Live return strip) + Swipeable 6-Tab Studio
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val totalW = maxWidth
                val isWide = totalW >= 600.dp
                if (!liveMode && isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        previewBlock(Modifier.width(totalW * 0.41f).fillMaxHeight())
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.08f)))
                        controlsPane(Modifier.weight(1f))
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (liveMode) {
                            LiveModeDockedStrip(
                                isHudActive = uiState.isGameHudActive,
                                isPinned = prefs.pinned,
                                clickThrough = effectiveCfg.clickThrough,
                                onToggleClickThrough = { mutateConfig { it.copy(clickThrough = !it.clickThrough) } },
                                onActivateHud = { viewModel.toggleGameHud(context, true) },
                                onBackToPreview = { liveMode = false }
                            )
                        } else {
                            previewBlock(Modifier.fillMaxWidth())
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                        controlsPane(Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. Full-height spacious Preset App Picker Overlay (~95% screen height, NOT cramped half-sheet!)
        androidx.compose.animation.AnimatedVisibility(
            visible = scopePopoverOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB806050A))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { scopePopoverOpen = false }
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) { /* consume clicks inside overlay */ }
                ) {
                    HudOsdScopePopover(
                        selectedScope = selectedScope,
                        installedApps = installedApps,
                        manualApps = manualApps,
                        overridePackages = overridePkgs,
                        onSelectScope = { nextScope ->
                            selectedScope = nextScope
                            scopePopoverOpen = false
                        },
                        onResetOverride = { pkg ->
                            val label = installedApps.firstOrNull { it.packageName.equals(pkg, true) }?.label ?: pkg
                            notifyUndo("Override $label dihapus", captureUndoToken(pkg))
                            overrideStore.deleteOverride(pkg)
                        },
                        onAddManualPackage = { pkg, label ->
                            overrideStore.addManualPackage(pkg, label) != null
                        },
                        onRefreshApps = {
                            HudAppCatalog.invalidateCache()
                            refreshTrigger += 1
                        },
                        onDismiss = { scopePopoverOpen = false }
                    )
                }
            }
        }

        // Fullscreen Preview Inspect Modal (`⤢`)
        AnimatedVisibility(
            visible = zoomModalOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            HudPreviewZoomModal(
                config = effectiveCfg,
                pinned = prefs.pinned,
                isHudActive = uiState.isGameHudActive,
                isPortrait = isPortrait,
                selectedScene = selectedScene,
                posXFrac = curPosX,
                posYFrac = curPosY,
                dockRight = effPreviewDockRight,
                handleYFrac = curHandleY,
                handleFreeXFrac = curHandleX,
                highlightColumnIndex = highlightCol,
                highlightEdgeHandle = highlightEdge,
                onPositionChanged = { x, y -> store.setOsdPositionFraction(!isPortrait, x, y) },
                onHandleYChanged = { y -> store.setHandleYFraction(!isPortrait, y) },
                onToggleOrientation = { isPortrait = !isPortrait },
                onSelectScene = { selectedScene = it },
                onToggleClickThrough = { mutateConfig { it.copy(clickThrough = !it.clickThrough) } },
                onDismiss = { zoomModalOpen = false }
            )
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

@Composable
private fun LiveModeDockedStrip(
    isHudActive: Boolean,
    isPinned: Boolean,
    clickThrough: Boolean,
    onToggleClickThrough: () -> Unit,
    onActivateHud: () -> Unit,
    onBackToPreview: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isNarrow = LocalConfiguration.current.screenWidthDp < 380
    val stripBg = if (isHudActive) Color(0x7A1F2A23) else Color(0x6B2D2314)
    val stripBorder = if (isHudActive) Color(0x427DDA9B) else Color(0x47E9BB6A)
    val dotColor = if (isHudActive) Color(0xFF7DDA9B) else Color(0xFFE9BB6A)

    Column(modifier = Modifier.fillMaxWidth().background(stripBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !isHudActive -> "HUD belum aktif"
                            isPinned -> "Monitor FPS permanen aktif"
                            else -> "Uji sementara aktif"
                        },
                        fontSize = if (isNarrow) 11.sp else 11.6.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            !isHudActive -> "Aktifkan untuk uji nyata"
                            !isPinned && clickThrough -> "Tutup saat keluar · tembus sentuh"
                            !isPinned -> "Tutup saat keluar · siap digeser"
                            clickThrough -> "Tetap tampil · tembus sentuh"
                            else -> "Tetap tampil · siap digeser"
                        },
                        fontSize = 9.8.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isHudActive) {
                Surface(
                    onClick = onToggleClickThrough,
                    shape = RoundedCornerShape(11.dp),
                    color = if (!clickThrough) Color(0x2EE9BB6A) else colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.8.dp,
                        if (!clickThrough) Color(0x7AE9BB6A) else Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isNarrow) 8.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (clickThrough) Icons.Rounded.TouchApp else Icons.Rounded.OpenWith,
                            contentDescription = null,
                            tint = if (!clickThrough) Color(0xFFF6D8A2) else colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (clickThrough) "Tembus" else "Geser",
                            fontSize = if (isNarrow) 10.2.sp else 10.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!clickThrough) Color(0xFFF6D8A2) else colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Surface(
                    onClick = onActivateHud,
                    shape = RoundedCornerShape(11.dp),
                    color = Color(0x2EE9BB6A),
                    border = BorderStroke(0.8.dp, Color(0x7AE9BB6A)),
                    modifier = Modifier.height(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                            text = "Aktifkan",
                            fontSize = if (isNarrow) 10.2.sp else 10.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF6D8A2),
                            maxLines = 1
                        )
                    }
                }
            }

            Surface(
                onClick = onBackToPreview,
                shape = RoundedCornerShape(11.dp),
                color = colorScheme.primary,
                modifier = Modifier
                    .height(44.dp)
                    .semantics { contentDescription = "Kembali ke mode Pratinjau" }
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = if (isNarrow) 9.dp else 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Pratinjau",
                        fontSize = if (isNarrow) 10.2.sp else 10.8.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimary,
                        maxLines = 1
                    )
                }
            }
        }
        HorizontalDivider(color = stripBorder, thickness = 1.dp)
    }
}

@Composable
private fun StudioSubSegmentRow(
    leftLabel: String,
    rightLabel: String,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.06f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf(leftLabel, rightLabel).forEachIndexed { idx, label ->
                val sel = selectedIndex == idx
                Surface(
                    onClick = { onSelect(idx) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) colorScheme.surfaceContainerHighest else Color.Transparent,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                            text = label,
                            fontSize = 11.8.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (sel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioUnderlineTabBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isNarrow = LocalConfiguration.current.screenWidthDp < 380

    Column(modifier = Modifier.fillMaxWidth().background(colorScheme.surfaceContainerLowest)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEachIndexed { idx, label ->
                val isSel = idx == selectedIndex
                val indW by animateDpAsState(
                    targetValue = if (isSel) 32.dp else 0.dp,
                    animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
                    label = "studioTabInd"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = label,
                        fontSize = if (isNarrow) 10.5.sp else 11.4.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .height(2.5.dp)
                            .width(indW)
                            .clip(CircleShape)
                            .background(colorScheme.primary)
                    )
                }
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
private fun StudioPresetTab(
    pinned: Boolean,
    isHudActive: Boolean,
    onActivateHud: () -> Unit,
    onTogglePin: (Boolean) -> Unit,
    config: HudOsdConfig,
    customPresets: List<com.noir.lynx.feature.hud.data.HudOsdCustomPreset>,
    activeCustomId: String?,
    onApplyBuiltIn: (HudOsdPreset, String) -> Unit,
    onApplyCustom: (com.noir.lynx.feature.hud.data.HudOsdCustomPreset) -> Unit,
    onSaveCustom: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onImportJson: (HudOsdConfig) -> Unit,
    onRestoreAllDefaults: () -> Unit,
    onOpenExtensions: (() -> Unit)?,
    onOpenAddon: ((String) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val presets = remember {
        listOf(
            Triple(HudOsdPreset.RTSS_FULL, "Standar 2 kolom", "FPS, FT, suhu & daya"),
            Triple(HudOsdPreset.ESPORTS_MIN, "Ringkas", "FPS, 1% Low, FT"),
            Triple(HudOsdPreset.THERMAL_POWER, "Suhu & daya", "Tanpa FPS, warna kategori"),
            Triple(HudOsdPreset.GHOST, "Baris tipis", "1 baris transparan")
        )
    }
    val isDefault = matchesPreset(config, HudOsdPreset.RTSS_FULL) &&
        config.bypassCutout && config.bypassStatusBar &&
        config.metricOverridesJson.isBlank() && config.showUnits

    val fpsActiveVisual = pinned && isHudActive
    val fpsWaitingHud = pinned && !isHudActive

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(visible = !isHudActive) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0x1FF9BD48),
                border = BorderStroke(0.9.dp, Color(0x66F9BD48)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Layanan HUD sedang nonaktif",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF9BD48)
                        )
                        Text(
                            text = if (pinned) {
                                "Monitor FPS sudah ditandai aktif — ketuk Aktifkan HUD agar langsung tampil."
                            } else {
                                "Aktifkan sakelar kanan atas agar Monitor FPS dan Sidebar muncul di game."
                            },
                            fontSize = 10.8.sp,
                            color = colorScheme.onSurface.copy(alpha = 0.88f),
                            lineHeight = 14.sp
                        )
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onActivateHud()
                        },
                        shape = CircleShape,
                        color = Color(0xFFF9BD48),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Aktifkan HUD",
                                fontSize = 11.2.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF422C00),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                0.8.dp,
                when {
                    fpsActiveVisual -> colorScheme.primary.copy(alpha = 0.45f)
                    fpsWaitingHud -> Color(0x73F9BD48)
                    else -> Color.White.copy(alpha = 0.06f)
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = pinned, role = Role.Switch, onValueChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePin(it)
                        })
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(11.dp))
                            .background(if (fpsActiveVisual) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = if (fpsActiveVisual) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Tampilkan Monitor FPS (OSD)",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                isHudActive && pinned -> "Tampil mengambang di atas game · Sidebar ikut aktif"
                                isHudActive -> "Kotak angka disembunyikan · Sidebar tetap bisa dipakai"
                                pinned -> "Siap tampil begitu Layanan HUD diaktifkan"
                                else -> "Hanya mengatur kotak angka FPS/suhu · Sidebar terpisah"
                            },
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 14.5.sp
                        )
                    }
                    Switch(
                        checked = pinned,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colorScheme.primary,
                            checkedThumbColor = colorScheme.onPrimary,
                            uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedBorderColor = colorScheme.outline
                        )
                    )
                }

                if (!pinned || !isHudActive) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.7.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(13.5.dp)
                        )
                        Text(
                            text = when {
                                !isHudActive && pinned -> "Kotak FPS mengikuti sakelar utama Overlay Game (HUD) di kanan atas."
                                !isHudActive -> "Menyalakan sakelar ini akan otomatis mengaktifkan Layanan HUD."
                                else -> "Bisa dinyalakan atau disembunyikan kapan saja dari dalam Sidebar."
                            },
                            fontSize = 10.6.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        for (rowIdx in presets.indices step 2) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0..1) {
                    val (preset, title, desc) = presets[rowIdx + col]
                    OsdPresetThumbCard(
                        preset = preset,
                        title = title,
                        subtitle = desc,
                        selected = activeCustomId == null && matchesPreset(config, preset),
                        onClick = { onApplyBuiltIn(preset, title) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        OsdCustomPresetsSection(
            config = config,
            presets = customPresets,
            activeCustomId = activeCustomId,
            onApplyCustom = onApplyCustom,
            onSaveCustom = onSaveCustom,
            onDeleteCustom = onDeleteCustom,
            onImportJson = onImportJson
        )

        AnimatedVisibility(visible = !isDefault) {
            Surface(
                onClick = onRestoreAllDefaults,
                shape = RoundedCornerShape(13.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kembalikan setelan awal", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                }
            }
        }

        if (onOpenAddon != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { onOpenAddon("recorder") },
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainer.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Videocam, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Perekam Layar", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
                Surface(
                    onClick = { onOpenAddon("floating") },
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainer.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PictureInPicture, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Jendela Apung", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
        } else if (onOpenExtensions != null) {
            Surface(
                onClick = onOpenExtensions,
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text("Perekam layar & Jendela apung ada di Ekstensi Game", fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.primary)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
