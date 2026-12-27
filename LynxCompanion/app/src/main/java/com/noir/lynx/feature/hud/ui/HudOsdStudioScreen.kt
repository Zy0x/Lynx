package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudOsdOverrideStore
import com.noir.lynx.feature.hud.data.HudOsdUndoToken
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_PORT
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_PORT
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.toggleGameHud
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs

/**
 * OSD Studio v2 — 1:1 port of approved HTML prototype:
 * - Pinned Scope Dropdown Chip + `Pratinjau | Langsung` mode switch (NO `Mini` mode).
 * - Anchored floating app picker overlay (`HudOsdScopePopover`, NOT a bottom sheet), 100% dynamic via `HudAppCatalog`.
 * - Physically pinned `HudLivePreviewStage` OUTSIDE `LazyColumn` (0 px shift on scroll!).
 * - Landscape 2-column Studio (41% pinned preview / 59% scrollable controls).
 * - Single-layer 8-tab underline bar: Preset | Metrik | Kolom | Gaya | Grafik | Posisi | Tepi | Performa.
 */
@Composable
internal fun HudOsdStudioScreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    subscreenFling: FlingBehavior,
    onOpenExtensions: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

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
    var liveMode by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var activeCol by rememberSaveable { mutableIntStateOf(0) }
    var activeCustomPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedScene by rememberSaveable { mutableStateOf(HudSceneBackdrop.TWILIGHT) }

    val deviceIsPortrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    var isPortrait by rememberSaveable { mutableStateOf(deviceIsPortrait) }
    LaunchedEffect(deviceIsPortrait) { isPortrait = deviceIsPortrait }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // Suppress real overlay ONLY while inside Studio preview OR while the floating app picker is open,
    // and immediately restore real overlay when switching to `Langsung`, backgrounding, or leaving!
    DisposableEffect(liveMode, scopePopoverOpen, store, lifecycleOwner) {
        val syncFlags: (Boolean) -> Unit = { resumed ->
            if (!resumed) {
                store.setOsdSuppressLive(false)
                store.setOsdLiveTestActive(false)
            } else {
                val suppress = !liveMode || scopePopoverOpen
                store.setOsdSuppressLive(suppress)
                store.setOsdLiveTestActive(liveMode && !scopePopoverOpen)
            }
        }
        syncFlags(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> syncFlags(true)
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE,
                androidx.lifecycle.Lifecycle.Event.ON_STOP,
                androidx.lifecycle.Lifecycle.Event.ON_DESTROY -> syncFlags(false)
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

    if (scopePopoverOpen) {
        BackHandler { scopePopoverOpen = false }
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
        if (isGlobalScope) {
            store.applyOsdConfigGlobal(next)
        } else {
            overrideStore.saveOverride(selectedScope, next)
        }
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
    val highlightCol = if (
        selectedTab == 2 &&
        effectiveCfg.layout != HudOsdLayout.HORIZONTAL &&
        effectiveCfg.layout != HudOsdLayout.PILL &&
        effectiveCfg.columns > 1
    ) activeCol.coerceIn(0, effectiveCfg.columns - 1) else -1

    val tabLabels = remember { listOf("Preset", "Metrik", "Kolom", "Gaya", "Grafik", "Posisi", "Tepi", "Performa") }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedTab) { listState.scrollToItem(0) }

    val previewBlock: @Composable (Modifier) -> Unit = { m ->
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
                highlightEdgeHandle = selectedTab == 6,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }

    val controlsPane: @Composable (Modifier) -> Unit = { m ->
        Column(modifier = m.fillMaxSize()) {
            // Single-layer underline tab bar (pinned above LazyColumn)
            StudioUnderlineTabBar(
                labels = tabLabels,
                selectedIndex = selectedTab,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedTab = it
                }
            )

            // Scrollable control list — Preview pane OUTSIDE LazyColumn => 0 px shift!
            LazyColumn(
                state = listState,
                flingBehavior = subscreenFling,
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 11.dp,
                    bottom = if (liveMode) 116.dp else 80.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                // Scope status banner for per-app override
                if (!isGlobalScope) {
                    item(key = "scope_banner") {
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
                                    color = if (hasScopeOverride) colorScheme.surfaceContainerHigh else colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = if (hasScopeOverride) "Ikut Global" else "Override",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hasScopeOverride) colorScheme.onSurface else colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "studio_tab_$selectedTab") {
                    when (selectedTab) {
                        0 -> StudioPresetTab(
                            pinned = prefs.pinned,
                            onTogglePin = { store.pin(it) },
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
                            onOpenExtensions = onOpenExtensions
                        )
                        1 -> OsdStudioMetricsTab(
                            config = effectiveCfg,
                            groups = metricGroups,
                            onUpdate = mutateConfig,
                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                        )
                        2 -> OsdColumnCustomizationCard(
                            config = effectiveCfg,
                            store = store,
                            activeCol = activeCol,
                            onSelectCol = { activeCol = it },
                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) },
                            onMutateConfig = mutateConfig
                        )
                        3 -> OsdStudioStyleTab(
                            config = effectiveCfg,
                            onUpdate = mutateConfig,
                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                        )
                        4 -> OsdStudioGraphTab(
                            config = effectiveCfg,
                            onUpdate = mutateConfig,
                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                        )
                        5 -> OsdStudioPositionTab(
                            config = effectiveCfg,
                            curX = curPosX,
                            curY = curPosY,
                            isPortrait = isPortrait,
                            onSetPos = { x, y -> store.setOsdPositionFraction(!isPortrait, x, y) },
                            onResetPos = { store.resetOsdPosition() },
                            onUpdate = mutateConfig,
                            onBeforeMutate = { msg -> notifyUndo(msg, captureUndoToken(selectedScope)) }
                        )
                        6 -> OsdStudioEdgeTab(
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
                        else -> OsdStudioPerfTab(
                            config = effectiveCfg,
                            onUpdate = mutateConfig
                        )
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Compact 1-Line Master Switch Bar (frees ~80dp vertical tuning space vs stacked hero card!)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = uiState.isGameHudActive,
                            role = Role.Switch,
                            onValueChange = { viewModel.toggleGameHud(context, it) }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (uiState.isGameHudActive) Color(0xFF7DDA9B) else colorScheme.outline)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.isGameHudActive) "Overlay Game aktif" else "Overlay Game nonaktif",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = if (uiState.isGameHudActive) "Siaga di tepi layar · izin lengkap" else "Ketuk untuk mengaktifkan bilah tepi",
                            fontSize = 10.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = uiState.isGameHudActive,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                            uncheckedBorderColor = colorScheme.outline
                        )
                    )
                }
            }

            // 2. Scope Dropdown Chip + Clean 2-Mode Switch (`Pratinjau | Langsung`)
            val caretAngle by animateFloatAsState(
                targetValue = if (scopePopoverOpen) 180f else 0f,
                animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
                label = "scopeCaret"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = { scopePopoverOpen = !scopePopoverOpen },
                    shape = RoundedCornerShape(12.dp),
                    color = if (hasScopeOverride) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (hasScopeOverride || scopePopoverOpen) colorScheme.primary else colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .height(38.dp)
                        .widthIn(max = 210.dp)
                        .weight(1f, fill = false)
                        .semantics { contentDescription = "Pilih preset aplikasi: $selectedScopeLabel" }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 11.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = selectedScopeLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasScopeOverride) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasScopeOverride || (isGlobalScope && overridePkgs.isNotEmpty())) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasScopeOverride) Color(0x33381E72) else Color.White.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = if (hasScopeOverride) "Khusus" else "${overridePkgs.size}",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasScopeOverride) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = if (hasScopeOverride) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = caretAngle }
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Pinned `Pratinjau | Langsung` Switch (never clipped!)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.height(38.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModeSegButton("Pratinjau", !liveMode, isLivePill = false) { liveMode = false }
                        ModeSegButton("Langsung", liveMode, isLivePill = true) {
                            liveMode = true
                            if (!prefs.pinned) store.pin(true)
                        }
                    }
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

            // 3. Workspace: Pinned Preview + Scrollable Studio Tabs (Portrait stack / Landscape 2-col)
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
                        if (!liveMode) {
                            previewBlock(Modifier.fillMaxWidth())
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                        controlsPane(Modifier.weight(1f))
                    }
                }

                // Anchored Floating App Picker Overlay (NOT a Bottom Sheet!)
                androidx.compose.animation.AnimatedVisibility(
                    visible = scopePopoverOpen,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.44f))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { scopePopoverOpen = false }
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 14.dp, end = 14.dp, top = 6.dp)
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() }
                                ) { /* consume clicks inside popover */ }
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
            }
        }

        // Bottom `Langsung` floating control pill
        AnimatedVisibility(
            visible = liveMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (uiState.isGameHudActive) "Overlay nyata aktif" else "HUD belum aktif",
                        fontSize = 11.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    if (uiState.isGameHudActive) {
                        Surface(
                            onClick = { mutateConfig { it.copy(clickThrough = !it.clickThrough) } },
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = if (effectiveCfg.clickThrough) "Tembus ✓" else "Geser",
                                fontSize = 10.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        Surface(
                            onClick = { viewModel.toggleGameHud(context, true) },
                            shape = CircleShape,
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Aktifkan",
                                fontSize = 10.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = { liveMode = false },
                        shape = CircleShape,
                        color = colorScheme.primary
                    ) {
                        Text(
                            text = "Selesai",
                            fontSize = 10.8.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (liveMode) 68.dp else 12.dp, start = 16.dp, end = 16.dp)
        )
    }
}

@Composable
private fun ModeSegButton(label: String, selected: Boolean, isLivePill: Boolean, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val bg = when {
        selected && isLivePill -> colorScheme.primary
        selected -> colorScheme.surfaceContainerHighest
        else -> Color.Transparent
    }
    val fg = when {
        selected && isLivePill -> colorScheme.onPrimary
        selected -> colorScheme.onSurface
        else -> colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = bg,
        modifier = Modifier.height(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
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
    val scroll = rememberScrollState()
    Column(modifier = Modifier.fillMaxWidth().background(colorScheme.surfaceContainerLowest)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            labels.forEachIndexed { idx, label ->
                val isSel = idx == selectedIndex
                val indW by animateDpAsState(
                    targetValue = if (isSel) 26.dp else 0.dp,
                    animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
                    label = "studioTabInd"
                )
                Column(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 7.5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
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
    onOpenExtensions: (() -> Unit)?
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, if (pinned) colorScheme.primary.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.06f)),
            modifier = Modifier.fillMaxWidth()
        ) {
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
                        .background(if (pinned) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, tint = if (pinned) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pin Monitor OSD", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    Text(if (pinned) "Tampil mengambang di atas game" else "Disembunyikan di layar", fontSize = 11.2.sp, color = colorScheme.onSurfaceVariant)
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

        if (onOpenExtensions != null) {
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
