package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.addins.HudRecordingPhase
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun HudTools(
    selectedPage: HudToolPage?,
    onSelectPage: (HudToolPage) -> Unit,
    onApps: () -> Unit,
    prefs: HudPreferences,
    store: HudPreferencesStore,
    rates: List<Float>,
    activeHz: HudReading,
    action: HudActionState,
    onHz: (Float) -> Unit,
    onStop: () -> Unit,
    onCloseDrawer: () -> Unit = {},
    focusActive: Boolean = false,
    onToggleFocus: () -> Unit = {},
    onSetFocus: ((Boolean) -> Unit)? = null,
    osdClickThrough: Boolean = prefs.osdClickThrough,
    onToggleOsdClickThrough: (() -> Unit)? = null,
    brightnessLocked: Boolean = false,
    onToggleBrightnessLock: (Boolean) -> Unit = {},
    onToggleAutoSkip: (Boolean) -> Unit = { store.setAutoSkipEnabled(it) },
    onSetAutoSkipSpeed: (Long) -> Unit = { store.setAutoSkipSpeed(it) },
    onSetAutoSkipChoiceBottom: (Boolean) -> Unit = { store.setAutoSkipChoiceBottom(it) },
    onSetAutoSkipChoiceRank: (Int) -> Unit = { store.setAutoSkipChoiceRank(it) },
    onSetAutoPickupEnabled: (Boolean) -> Unit = { store.setAutoPickupEnabled(it) },
    onSetAutoPickupCollectAll: (Boolean) -> Unit = { store.setAutoPickupCollectAll(it) },
    onSetAutoPickupTouchYield: (Boolean) -> Unit = { store.setAutoPickupTouchYield(it) },
    onSetAutoPickupPauseWithOverlay: (Boolean) -> Unit = { store.setAutoPickupPauseWithOverlay(it) },
    isSkipping: Boolean = false,
    isPaused: Boolean = false,
    isTappingLive: Boolean = false,
    autoSkipMode: com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode =
        com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED,
    onSetAutoSkipMode: (com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode) -> Unit = {},
    foregroundPkg: String = "",
    onStartBetaRecord: () -> Unit = {},
    onSnapshotScene: (GenshinSkipEngine.SceneCaptureCategory) -> Unit = {},
    sceneResult: GenshinSkipEngine.SceneSnapshotResult? = null,
    dryRunResult: String? = null,
    onDryRunVisionPack: () -> Unit = {},
    shieldStatus: HudShieldStatus = HudShieldStatus(),
    onToggleHeadsUpShield: (Boolean) -> Unit = {},
    onSelectFocusLevel: (Int) -> Unit = {},
    onToggleAwake: (Boolean) -> Unit = { HudGamingAddins.current?.setAwake(it) },
    timerRemainingSec: Int = 0,
    timerActivePreset: Int = 0,
    onSetTimer: (Int) -> Unit = {},
    appCount: Int = 0,
    comboActiveCount: Int = 0,
    isRecording: Boolean = false,
    awakeActive: Boolean = false
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val runtime = HudGamingAddins.current
    val recorder = runtime?.recorder
    val recorderState by (recorder?.state?.collectAsState() ?: remember { mutableStateOf(null) })
    val isSavingRecording = recorderState?.phase == HudRecordingPhase.SAVING
    val effRecording = isRecording || (recorderState?.busy == true && !isSavingRecording)
    val comboManager = runtime?.comboManager
    val activeComboPkg by (comboManager?.activeGamePackage?.collectAsState() ?: remember { mutableStateOf("") })
    val comboGameCfg by (comboManager?.gameConfig?.collectAsState() ?: remember { mutableStateOf(null) })
    val osdConfig = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }
    val activeOsdCount = remember(osdConfig) { HudOsdPolicy.activeSpecs(osdConfig).size }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (selectedPage == null) {
            val effFocusActive = focusActive || shieldStatus.headsUpBlocked || shieldStatus.zenMode > 0
            val autoSkipStatus = when {
                !prefs.autoSkipEnabled -> "Mati"
                isPaused -> "Jeda · ketuk untuk atur"
                isTappingLive -> "Berjalan"
                else -> "Aktif · siap deteksi"
            }
            val comboSubtitle = when {
                activeComboPkg.isBlank() -> "Buka game untuk kombo"
                comboGameCfg?.masterEnabled == true && comboActiveCount > 0 -> "$comboActiveCount kombo aktif"
                comboGameCfg?.masterEnabled == true -> "Master ON · belum ada kombo"
                else -> "Nonaktif untuk game ini"
            }
            val displaySubtitle = buildList {
                if (activeHz.status == "valid") add("${activeHz.text()} Hz")
                if (brightnessLocked) add("Kunci")
                if (awakeActive) add("Awake")
            }.joinToString(" · ").ifEmpty { "Hz, kecerahan & volume" }

            val overlaySubtitle = if (prefs.pinned) {
                if (osdClickThrough) "Pin ON · Tembus" else "Pin ON · Mode geser"
            } else {
                "$activeOsdCount metrik · Pin OFF"
            }

            val gamingItems = listOf(
                HudToolQuickItem(
                    title = hudString(HudToolPage.Automation.title),
                    subtitle = autoSkipStatus,
                    icon = HudToolPage.Automation.icon,
                    accent = HudToolPage.Automation.accentColor,
                    active = prefs.autoSkipEnabled,
                    checked = prefs.autoSkipEnabled,
                    switchEnabled = !action.busy,
                    onCheckedChange = onToggleAutoSkip,
                    onClick = { onSelectPage(HudToolPage.Automation) }
                ),
                HudToolQuickItem(
                    title = hudString(HudToolPage.Combo.title),
                    subtitle = comboSubtitle,
                    icon = HudToolPage.Combo.icon,
                    accent = HudToolPage.Combo.accentColor,
                    active = comboActiveCount > 0,
                    checked = if (comboManager != null && activeComboPkg.isNotBlank()) comboGameCfg?.masterEnabled == true else null,
                    switchEnabled = !action.busy,
                    onCheckedChange = comboManager?.let { mgr -> { en -> mgr.setMasterEnabled(en) } },
                    onClick = { onSelectPage(HudToolPage.Combo) }
                ),
                HudToolQuickItem(
                    title = hudString(HudToolPage.Focus.title),
                    subtitle = if (effFocusActive) "Fokus aktif · Edge Glow" else "Blok notif & Edge Glow",
                    icon = HudToolPage.Focus.icon,
                    accent = HudToolPage.Focus.accentColor,
                    active = effFocusActive,
                    checked = effFocusActive,
                    switchEnabled = !action.busy,
                    onCheckedChange = { want ->
                        if (onSetFocus != null) onSetFocus(want)
                        else if (want != effFocusActive) onToggleFocus()
                    },
                    onClick = { onSelectPage(HudToolPage.Focus) }
                ),
                HudToolQuickItem(
                    title = hudString(HudToolPage.Recorder.title),
                    subtitle = when {
                        isSavingRecording -> "Menyimpan rekaman..."
                        effRecording -> "Sedang merekam layar"
                        else -> "Rekam gameplay & audio"
                    },
                    icon = HudToolPage.Recorder.icon,
                    accent = HudToolPage.Recorder.accentColor,
                    active = effRecording || isSavingRecording,
                    actionLabel = if (recorder != null) when {
                        isSavingRecording -> "Simpan..."
                        effRecording -> "Stop"
                        else -> "Rekam"
                    } else null,
                    actionDanger = effRecording && !isSavingRecording,
                    actionEnabled = !isSavingRecording,
                    onActionClick = recorder?.let { rec ->
                        {
                            if (!isSavingRecording) {
                                if (effRecording) rec.stop()
                                else {
                                    onCloseDrawer()
                                    rec.start()
                                }
                            }
                        }
                    },
                    onClick = { onSelectPage(HudToolPage.Recorder) }
                )
            )

            val systemItems = listOf(
                HudToolQuickItem(
                    title = hudString(HudToolPage.Display.title),
                    subtitle = displaySubtitle,
                    icon = HudToolPage.Display.icon,
                    accent = HudToolPage.Display.accentColor,
                    active = brightnessLocked || awakeActive,
                    onClick = { onSelectPage(HudToolPage.Display) }
                ),
                HudToolQuickItem(
                    title = hudString(HudToolPage.Overlay.title),
                    subtitle = overlaySubtitle,
                    icon = HudToolPage.Overlay.icon,
                    accent = HudToolPage.Overlay.accentColor,
                    active = prefs.pinned,
                    checked = prefs.pinned,
                    switchEnabled = !action.busy,
                    onCheckedChange = { store.pin(it) },
                    onClick = { onSelectPage(HudToolPage.Overlay) }
                ),
                HudToolQuickItem(
                    title = hudString(R.string.hud_apps_manage),
                    subtitle = if (appCount > 0) "$appCount app di dock jendela" else "Pilih app jendela apung",
                    icon = Icons.Default.Apps,
                    accent = HudCyan,
                    active = false,
                    onClick = onApps
                )
            )

            HudToolNavigation(
                gamingItems = gamingItems,
                systemItems = systemItems,
                timerRemainingSec = timerRemainingSec,
                timerActivePreset = timerActivePreset,
                timerPresetsSec = prefs.timerPresetsSec,
                onSetTimer = onSetTimer
            )
            HudAction(
                label = hudString(R.string.hud_stop),
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                isDanger = true
            )
        } else {
            when (selectedPage) {
                HudToolPage.Focus -> HudFocusPage(
                    shieldStatus = shieldStatus,
                    busy = action.busy,
                    onToggleHeadsUpShield = onToggleHeadsUpShield,
                    onSelectFocusLevel = onSelectFocusLevel
                )
                HudToolPage.Combo -> HudComboControls()
                HudToolPage.Recorder -> HudRecorderControls()
                HudToolPage.Automation -> {
                    val isBetaGame = foregroundPkg.isNotBlank() &&
                        !com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry.isGenshinVision(foregroundPkg)
                    val installedPack = remember(isBetaGame, foregroundPkg, prefs.autoSkipVisionPacksRev) {
                        if (isBetaGame) com.noir.lynx.feature.hud.autoskip.VisionPackStore.findForPackage(context, foregroundPkg) else null
                    }
                    val betaProfile = remember(isBetaGame, foregroundPkg, prefs.autoSkipBetaProfilesJson) {
                        if (isBetaGame) com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec.readProfileForPackage(prefs.autoSkipBetaProfilesJson, foregroundPkg)
                        else null
                    }
                    val optionsDetail = when {
                        isBetaGame && installedPack != null -> "${installedPack.pack.rules.size} rule"
                        isBetaGame && betaProfile != null -> if (betaProfile.matchPatch) "Cocok ${betaProfile.similarityPct}%" else "${betaProfile.loopDelayMs} ms"
                        else -> "${prefs.autoSkipSpeedMs} ms · #${if (prefs.autoSkipChoiceRank == 0) "Akhir" else prefs.autoSkipChoiceRank}"
                    }
                    // Flattened single-screen Automation: main controls + collapsed options + collapsed scene diagnostics
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudAutomationControls(
                            showOptions = false,
                            prefs = prefs,
                            busy = action.busy,
                            isSkipping = isSkipping,
                            isPaused = isPaused,
                            isTappingLive = isTappingLive,
                            autoSkipMode = autoSkipMode,
                            onSetAutoSkipMode = onSetAutoSkipMode,
                            onEnabled = onToggleAutoSkip,
                            onSpeed = onSetAutoSkipSpeed,
                            onChoice = onSetAutoSkipChoiceBottom,
                            onChoiceRank = onSetAutoSkipChoiceRank,
                            onAutoPickup = onSetAutoPickupEnabled,
                            onAutoPickupCollectAll = onSetAutoPickupCollectAll,
                            onAutoPickupTouchYield = onSetAutoPickupTouchYield,
                            onAutoPickupPauseWithOverlay = onSetAutoPickupPauseWithOverlay,
                            foregroundPkg = foregroundPkg,
                            onStartBetaRecord = onStartBetaRecord,
                            onClearBetaRecord = {
                                if (foregroundPkg.isNotBlank()) {
                                    onSetAutoSkipMode(com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED)
                                    val pkgToClear = foregroundPkg
                                    val appCtx = context.applicationContext
                                    val current = com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
                                        .readProfileForPackage(prefs.autoSkipBetaProfilesJson, pkgToClear)
                                    store.setAutoSkipBetaProfile(pkgToClear, current.copy(steps = emptyList()))
                                    coroutineScope.launch(Dispatchers.IO) {
                                        current.steps.forEach { step ->
                                            step.patchPath?.let { path ->
                                                try {
                                                    java.io.File(path).delete()
                                                } catch (_: Throwable) {
                                                }
                                            }
                                        }
                                        withContext(Dispatchers.Main) {
                                            android.widget.Toast.makeText(
                                                appCtx,
                                                "Rekaman Auto-Skip dihapus",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            dryRunResult = dryRunResult,
                            onDryRunVisionPack = onDryRunVisionPack
                        )
                        HudExpandableSection(
                            title = hudString(R.string.hud_detail_options),
                            detail = optionsDetail,
                            initiallyOpen = false
                        ) {
                            HudAutomationControls(
                                showOptions = true,
                                prefs = prefs,
                                busy = action.busy,
                                isSkipping = isSkipping,
                                isPaused = isPaused,
                                isTappingLive = isTappingLive,
                                autoSkipMode = autoSkipMode,
                                onSetAutoSkipMode = onSetAutoSkipMode,
                                onEnabled = onToggleAutoSkip,
                                onSpeed = onSetAutoSkipSpeed,
                                onChoice = onSetAutoSkipChoiceBottom,
                                onChoiceRank = onSetAutoSkipChoiceRank,
                                onAutoPickup = onSetAutoPickupEnabled,
                                onAutoPickupCollectAll = onSetAutoPickupCollectAll,
                                onAutoPickupTouchYield = onSetAutoPickupTouchYield,
                                onAutoPickupPauseWithOverlay = onSetAutoPickupPauseWithOverlay,
                                foregroundPkg = foregroundPkg,
                                onStartBetaRecord = onStartBetaRecord,
                                dryRunResult = dryRunResult,
                                onDryRunVisionPack = onDryRunVisionPack,
                                embedded = true
                            )
                        }
                        HudSceneDiagnostics(prefs.autoSkipEnabled, isPaused, isTappingLive, onSnapshotScene, sceneResult)
                    }
                }
                HudToolPage.Display -> {
                    HudToolDisplay(
                        rates = rates,
                        activeHz = activeHz,
                        action = action,
                        onHz = onHz,
                        brightnessLocked = brightnessLocked,
                        onToggleBrightnessLock = onToggleBrightnessLock,
                        onToggleAwake = onToggleAwake
                    )
                }
                HudToolPage.Overlay -> {
                    HudOverlayQuickPage(
                        prefs = prefs,
                        store = store,
                        osdClickThrough = osdClickThrough,
                        onToggleOsdClickThrough = onToggleOsdClickThrough,
                        onCloseDrawer = onCloseDrawer,
                        onManageDock = onApps
                    )
                }
            }
        }
    }
}

/**
 * Fast in-game Overlay & OSD page for the sidebar drawer.
 * Keeps full standalone [HudMetricSelection] untouched for `HudMiniSettings` / `HudOsdStudioScreen`.
 */
@Composable
private fun HudOverlayQuickPage(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    osdClickThrough: Boolean,
    onToggleOsdClickThrough: (() -> Unit)?,
    onCloseDrawer: () -> Unit,
    onManageDock: () -> Unit
) {
    val osdConfig = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }
    val activeOsdCount = remember(osdConfig) { HudOsdPolicy.activeSpecs(osdConfig).size }
    val presets = remember {
        listOf(
            Triple(HudOsdPreset.RTSS_FULL, "Standar", "2 kolom lengkap"),
            Triple(HudOsdPreset.ESPORTS_MIN, "Ringkas", "FPS · 1%L · FT"),
            Triple(HudOsdPreset.THERMAL_POWER, "Suhu & Daya", "Tanpa FPS"),
            Triple(HudOsdPreset.GHOST, "Ghost", "1 baris tipis")
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudSection(
            title = "Monitor OSD",
            badge = if (prefs.pinned) "Pin ON" else "Pin OFF",
            accentColor = if (prefs.pinned) HudCyan else HudMuted
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PushPin,
                    contentDescription = null,
                    tint = if (prefs.pinned) HudCyan else HudMuted,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("Tampilkan OSD di Game", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text(
                        text = if (prefs.pinned) "$activeOsdCount metrik aktif mengambang" else "OSD sedang disembunyikan",
                        fontSize = 10.sp,
                        color = HudMuted
                    )
                }
                Switch(
                    checked = prefs.pinned,
                    onCheckedChange = { store.pin(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = HudCyan.copy(alpha = 0.65f),
                        uncheckedThumbColor = HudMuted,
                        uncheckedTrackColor = HudElevated
                    )
                )
            }

            if (prefs.pinned) {
                Surface(
                    onClick = {
                        if (onToggleOsdClickThrough != null) {
                            onToggleOsdClickThrough()
                        } else {
                            val next = !osdClickThrough
                            store.setOsdClickThrough(next)
                            if (!next) onCloseDrawer()
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (!osdClickThrough) Color(0x2ED0BCFF) else HudElevated,
                    border = BorderStroke(1.dp, if (!osdClickThrough) Color(0xFFD0BCFF) else HudBorder),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (osdClickThrough) Icons.Default.Lock else Icons.Default.OpenWith,
                                contentDescription = null,
                                tint = if (osdClickThrough) HudCyan else Color(0xFFD0BCFF),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (osdClickThrough) "Tembus sentuhan" else "Mode geser aktif",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }
                        Text(
                            text = if (osdClickThrough) "Geser OSD" else "Kunci Tembus",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (osdClickThrough) Color(0xFFD0BCFF) else Color(0xFF00E676)
                        )
                    }
                }
            }

            Text("Preset Instan", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = HudMuted)
            presets.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { (preset, label, desc) ->
                        val selected = matchesPreset(osdConfig, preset)
                        Surface(
                            onClick = {
                                val p = HudOsdPolicy.presetSpec(preset)
                                store.applyOsdPreset(
                                    layout = p.layout.key,
                                    colorScheme = p.colorScheme.key,
                                    graphMode = p.graphMode.key,
                                    clickThrough = p.clickThrough,
                                    tidyGrid = p.tidyGrid,
                                    zeroChrome = p.zeroChrome,
                                    showFps = p.showFps,
                                    scale = p.scale,
                                    bgOpacity = p.bgOpacity,
                                    textOpacity = p.textOpacity,
                                    selectedKeys = p.selectedKeys,
                                    columns = p.columns,
                                    columnAlign = p.columnAlign.key,
                                    labelMode = p.labelMode.key,
                                    columnDivider = p.columnDivider,
                                    rowDivider = p.rowDivider,
                                    columnGapDp = p.columnGapDp,
                                    rowGapDp = p.rowGapDp
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) HudCyan.copy(alpha = 0.16f) else HudElevated,
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 0.8.dp,
                                color = if (selected) HudCyan.copy(alpha = 0.72f) else HudBorder
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) HudCyan else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = desc,
                                    fontSize = 9.5.sp,
                                    color = HudMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        HudExpandableSection(
            title = hudString(R.string.hud_floating_short),
            detail = hudString(
                if (prefs.floatingEngine == "standalone") R.string.floating_engine_root else R.string.floating_engine_rom
            ),
            initiallyOpen = true
        ) {
            HudFloatingQuickControls(
                prefs = prefs,
                store = store,
                onManageDock = onManageDock
            )
        }

        HudExpandableSection(
            title = hudString(R.string.hud_mini_title),
            detail = hudString(R.string.hud_selected_count, activeOsdCount),
            initiallyOpen = false
        ) {
            HudMetricSelection(prefs, store, showPin = false)
        }
    }
}
