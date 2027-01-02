package com.noir.lynx.feature.hud.ui

import android.os.SystemClock
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.*
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.*
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun HudSidebar(
    snapshot: HudSnapshot,
    viewport: HudViewport,
    open: Boolean,
    preferences: HudPreferencesStore,
    action: HudActionState,
    apps: List<HudApp>,
    rates: List<Float>,
    onOpen: (Boolean) -> Unit,
    onProfile: (String) -> Unit,
    onHz: (Float) -> Unit,
    onCapture: () -> Unit,
    onApp: (HudApp) -> Unit,
    onStop: () -> Unit,
    onBoostRam: () -> Unit = {},
    dockRight: Boolean = false,
    bypassStatus: HudBypassStatus = HudBypassStatus(),
    focusActive: Boolean = false,
    onToggleFocus: () -> Unit = {},
    onSetFocus: ((Boolean) -> Unit)? = null,
    benchmarkState: HudBenchmarkState? = null,
    onStartBenchmark: (() -> Unit)? = null,
    onCancelBenchmark: (() -> Unit)? = null,
    onToggleBypass: (Boolean) -> Unit = {},
    onRefreshBypass: () -> Unit = {},
    onSetBypassThreshold: ((Int) -> Unit)? = null,
    onProbeNetwork: suspend () -> HudNetworkSample = { HudNetworkSample() },
    touchStatus: HudTouchStatus = HudTouchStatus(),
    shieldStatus: HudShieldStatus = HudShieldStatus(),
    brightnessLocked: Boolean = false,
    onToggleTouchBoost: (Boolean) -> Unit = {},
    onToggleHeadsUpShield: (Boolean) -> Unit = {},
    onSelectFocusLevel: (Int) -> Unit = {},
    onToggleBrightnessLock: (Boolean) -> Unit = {},
    onToggleAwake: (Boolean) -> Unit = { HudGamingAddins.current?.setAwake(it) },
    timerRemainingSec: Int = 0,
    timerActivePreset: Int = 0,
    onSetTimer: (Int) -> Unit = {},
    isSkipping: Boolean = false,
    isPaused: Boolean = false,
    isTappingLive: Boolean = false,
    autoSkipMode: com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode =
        com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED,
    onSetAutoSkipMode: (com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode) -> Unit = {},
    onToggleAutoSkip: () -> Unit = {},
    foregroundPkg: String = "",
    onStartBetaRecord: () -> Unit = {},
    onSnapshotScene: (com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine.SceneCaptureCategory) -> Unit = {},
    sceneResult: com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine.SceneSnapshotResult? = null,
    dryRunResult: String? = null,
    onDryRunVisionPack: () -> Unit = {},
    panelBgOpacityPct: Int = 94,
    osdClickThrough: Boolean = true,
    onToggleOsdClickThrough: (() -> Unit)? = null,
    hiddenTileKeys: Set<String> = emptySet(),
    onCloseFloatingWindows: (() -> Unit)? = null
) {
    val prefs by preferences.changes.collectAsState(initial = preferences.read())
    val addins = HudGamingAddins.current
    val batteryStartPct by (addins?.batteryStart?.collectAsState() ?: remember { mutableStateOf(null) })
    val esportsEnabled by (addins?.zoneTouch?.esportsEnabled?.collectAsState() ?: remember { mutableStateOf(false) })
    val turboEnabled by (addins?.networkTurbo?.turboEnabled?.collectAsState() ?: remember { mutableStateOf(false) })
    val wifiBoost by (addins?.wifiBoost?.collectAsState() ?: remember { mutableStateOf(false) })
    val qosState by (addins?.qos?.state?.collectAsState() ?: remember { mutableStateOf(null) })
    val comboGameCfg by (addins?.comboManager?.gameConfig?.collectAsState() ?: remember { mutableStateOf(null) })
    val recorderState by (addins?.recorder?.state?.collectAsState() ?: remember { mutableStateOf(null) })
    val consoleState by (addins?.console?.state?.collectAsState() ?: remember { mutableStateOf(null) })

    SideEffect {
        val level = snapshot[HudMetric.BATTERY_LEVEL]
        addins?.acceptBattery(
            level.value?.takeIf { level.status == "valid" && it in 0.0..100.0 }?.toInt()
        )
    }

    var page by rememberSaveable { mutableStateOf(HudPage.Summary) }
    var manageApps by rememberSaveable { mutableStateOf(false) }
    var toolPage by rememberSaveable { mutableStateOf<HudToolPage?>(null) }
    var monitorSubpage by rememberSaveable { mutableStateOf<HudMonitorSubpage?>(null) }
    var boostSubpage by rememberSaveable { mutableStateOf<HudBoostSubpage?>(null) }
    val toolScrolls = HudToolPage.values().associateWith { rememberScrollState() }
    val monitorScrolls = HudMonitorSubpage.values().associateWith { rememberScrollState() }
    val boostScrolls = remember { HudBoostSubpage.values().associateWith { ScrollState(0) } }
    val scrolls = HudPage.values().associateWith { rememberScrollState() }
    val pageState = rememberSaveableStateHolder()
    val context = LocalContext.current

    var sessionElapsedMs by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(open, addins) {
        if (!open || addins == null) return@LaunchedEffect
        while (true) {
            sessionElapsedMs = (SystemClock.elapsedRealtime() - addins.startedAt).coerceAtLeast(0L)
            delay(15_000L)
        }
    }

    var appLabel by remember { mutableStateOf("") }
    var unlockerSummary by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(snapshot.packageName, open) {
        if (!open) return@LaunchedEffect
        val pkg = snapshot.packageName
        if (pkg.isBlank()) {
            appLabel = "Lynx"
            unlockerSummary = null
            return@LaunchedEffect
        }
        val cached = HudAppCatalog.getCachedLabel(pkg)
        if (!cached.isNullOrBlank()) {
            appLabel = cached
        } else {
            appLabel = withContext(Dispatchers.IO) {
                runCatching {
                    val lbl = context.packageManager.getApplicationLabel(
                        context.packageManager.getApplicationInfo(pkg, 0)
                    ).toString()
                    HudAppCatalog.putCachedLabel(pkg, lbl)
                    lbl
                }.getOrDefault("Lynx")
            }
        }
        unlockerSummary = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(context.filesDir, "per_app_graphics.json")
                if (!file.exists()) return@runCatching null
                val json = file.readText()
                val candidate = parseGameUnlockerSummaryForPackage(json, pkg, masterEnabled = true)
                    ?: return@runCatching null
                val masterOn = runCatching {
                    Shell.cmd("[ ! -f /data/adb/modules/Lynx/unlocker_disabled ] && echo on || echo off")
                        .exec().out.joinToString("").trim() != "off"
                }.getOrDefault(true)
                if (masterOn) candidate else null
            }.getOrNull()
        }
    }

    val effBypassActive = (bypassStatus.enabled || bypassStatus.active) && bypassStatus.isPlugged
    val effFocusActive = focusActive || shieldStatus.headsUpBlocked || shieldStatus.zenMode > 0
    val boostActive = touchStatus.enabled ||
        esportsEnabled ||
        effBypassActive ||
        turboEnabled ||
        wifiBoost ||
        qosState?.enabled == true

    val comboActiveCount = if (comboGameCfg?.masterEnabled == true) {
        comboGameCfg?.combos?.count { it.enabled } ?: 0
    } else 0
    val isRecording = recorderState?.busy == true
    val toolsActive = effFocusActive ||
        timerRemainingSec > 0 ||
        prefs.autoSkipEnabled ||
        isSkipping ||
        brightnessLocked ||
        isRecording ||
        comboActiveCount > 0 ||
        consoleState?.awakeRequested == true

    val effectiveCloseFloating = if (prefs.floatingEnabled && prefs.floatingEngine == "standalone") {
        onCloseFloatingWindows
    } else null

    HudTheme {
        if (!open) {
            HudMiniOverlay(
                snapshot = snapshot,
                prefs = prefs,
                viewport = viewport,
                onOpen = { onOpen(true) },
                dockRight = dockRight
            )
        } else {
            val title = when {
                manageApps -> hudString(R.string.hud_apps_manage)
                page == HudPage.Tools && toolPage != null -> hudString(toolPage!!.title)
                page == HudPage.Details && monitorSubpage != null -> hudString(monitorSubpage!!.titleRes)
                page == HudPage.Lab && boostSubpage != null -> hudString(boostSubpage!!.titleRes)
                page == HudPage.Summary -> appLabel
                else -> hudString(page.label)
            }
            HudPanelShell(
                viewport = viewport,
                dockRight = dockRight,
                page = page,
                title = title,
                snapshot = snapshot,
                action = action,
                bypassActive = effBypassActive,
                canNavigateBack = manageApps || page != HudPage.Summary || monitorSubpage != null || toolPage != null || boostSubpage != null,
                panelBgOpacityPct = panelBgOpacityPct,
                boostActive = boostActive,
                toolsActive = toolsActive,
                batteryStartPct = batteryStartPct,
                sessionElapsedMs = sessionElapsedMs,
                onBack = {
                    when {
                        manageApps -> manageApps = false
                        page == HudPage.Tools && toolPage != null -> toolPage = null
                        page == HudPage.Details && monitorSubpage != null -> monitorSubpage = null
                        page == HudPage.Lab && boostSubpage != null -> boostSubpage = null
                        else -> page = HudPage.Summary
                    }
                },
                onSelect = {
                    manageApps = false
                    toolPage = null
                    monitorSubpage = null
                    boostSubpage = null
                    page = it
                },
                onClose = { onOpen(false) }
            ) {
                if (manageApps) {
                    HudAppManager(
                        prefs = prefs,
                        store = preferences,
                        modifier = Modifier.fillMaxSize(),
                        headerContent = {
                            HudAppDock(
                                apps = apps,
                                managing = true,
                                onManage = { manageApps = false },
                                onApp = { onOpen(false); onApp(it) },
                                floatingEngine = prefs.floatingEngine,
                                floatingEnabled = prefs.floatingEnabled,
                                onCloseFloatingWindows = effectiveCloseFloating,
                                showHeader = false
                            )
                        }
                    )
                } else pageState.SaveableStateProvider(page.name) {
                    val scroll = when {
                        page == HudPage.Tools && toolPage != null -> toolScrolls.getValue(toolPage!!)
                        page == HudPage.Details && monitorSubpage != null -> monitorScrolls.getValue(monitorSubpage!!)
                        page == HudPage.Lab && boostSubpage != null -> boostScrolls.getValue(boostSubpage!!)
                        else -> scrolls.getValue(page)
                    }
                    CompositionLocalProvider(LocalHudPageScroll provides scroll) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(scroll).padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (page) {
                                HudPage.Summary -> HudHomePage(
                                    landscape = viewport.landscape,
                                    snapshot = snapshot,
                                    action = action,
                                    prefs = prefs,
                                    store = preferences,
                                    focusActive = effFocusActive,
                                    onProfile = onProfile,
                                    onDetails = { page = HudPage.Details },
                                    onCapture = onCapture,
                                    onBoostRam = onBoostRam,
                                    onToggleFocus = onToggleFocus,
                                    onClose = { onOpen(false) },
                                    osdClickThrough = osdClickThrough,
                                    onToggleOsdClickThrough = onToggleOsdClickThrough,
                                    hiddenTileKeys = hiddenTileKeys,
                                    timerRemainingSec = timerRemainingSec,
                                    onResetTimer = { onSetTimer(0) },
                                    unlockerSummary = unlockerSummary,
                                    apps = apps,
                                    onManageApps = { manageApps = true },
                                    onApp = { onOpen(false); onApp(it) },
                                    onCloseFloatingWindows = effectiveCloseFloating
                                )
                                HudPage.Details -> HudDetails(
                                    snapshot = snapshot,
                                    selectedSubpage = monitorSubpage,
                                    onSelectSubpage = { monitorSubpage = it },
                                    benchmarkState = benchmarkState,
                                    onStartBenchmark = onStartBenchmark,
                                    onCancelBenchmark = onCancelBenchmark
                                )
                                HudPage.Lab -> HudLab(
                                    snapshot = snapshot,
                                    action = action,
                                    selectedSubpage = boostSubpage,
                                    onSelectSubpage = { boostSubpage = it },
                                    onBoostRam = onBoostRam,
                                    bypassStatus = bypassStatus,
                                    onToggleBypass = onToggleBypass,
                                    onRefreshBypass = onRefreshBypass,
                                    onSetBypassThreshold = onSetBypassThreshold,
                                    onProbeNetwork = onProbeNetwork,
                                    touchStatus = touchStatus,
                                    onToggleTouchBoost = onToggleTouchBoost,
                                    rates = rates,
                                    onHz = onHz,
                                    unlockerSummary = unlockerSummary,
                                    onOpenDisplay = {
                                        boostSubpage = null
                                        page = HudPage.Tools
                                        toolPage = HudToolPage.Display
                                    }
                                )
                                HudPage.Tools -> HudTools(
                                    selectedPage = toolPage,
                                    onSelectPage = { toolPage = it },
                                    onApps = { manageApps = true },
                                    prefs = prefs,
                                    store = preferences,
                                    rates = rates,
                                    activeHz = snapshot[HudMetric.DISPLAY_HZ],
                                    action = action,
                                    onHz = onHz,
                                    onStop = onStop,
                                    onCloseDrawer = { onOpen(false) },
                                    focusActive = effFocusActive,
                                    onToggleFocus = onToggleFocus,
                                    onSetFocus = onSetFocus,
                                    osdClickThrough = osdClickThrough,
                                    onToggleOsdClickThrough = onToggleOsdClickThrough,
                                    brightnessLocked = brightnessLocked,
                                    onToggleBrightnessLock = onToggleBrightnessLock,
                                    onToggleAutoSkip = preferences::setAutoSkipEnabled,
                                    onSetAutoSkipSpeed = preferences::setAutoSkipSpeed,
                                    onSetAutoSkipChoiceBottom = preferences::setAutoSkipChoiceBottom,
                                    onSetAutoSkipChoiceRank = preferences::setAutoSkipChoiceRank,
                                    onSetAutoPickupEnabled = preferences::setAutoPickupEnabled,
                                    onSetAutoPickupCollectAll = preferences::setAutoPickupCollectAll,
                                    onSetAutoPickupTouchYield = preferences::setAutoPickupTouchYield,
                                    onSetAutoPickupPauseWithOverlay = preferences::setAutoPickupPauseWithOverlay,
                                    isSkipping = isSkipping,
                                    isPaused = isPaused,
                                    isTappingLive = isTappingLive,
                                    autoSkipMode = autoSkipMode,
                                    onSetAutoSkipMode = onSetAutoSkipMode,
                                    foregroundPkg = foregroundPkg,
                                    onStartBetaRecord = onStartBetaRecord,
                                    onSnapshotScene = onSnapshotScene,
                                    sceneResult = sceneResult,
                                    dryRunResult = dryRunResult,
                                    onDryRunVisionPack = onDryRunVisionPack,
                                    shieldStatus = shieldStatus,
                                    onToggleHeadsUpShield = onToggleHeadsUpShield,
                                    onSelectFocusLevel = onSelectFocusLevel,
                                    onToggleAwake = onToggleAwake,
                                    timerRemainingSec = timerRemainingSec,
                                    timerActivePreset = timerActivePreset,
                                    onSetTimer = onSetTimer,
                                    appCount = apps.size,
                                    comboActiveCount = comboActiveCount,
                                    isRecording = isRecording,
                                    awakeActive = consoleState?.awakeRequested == true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
