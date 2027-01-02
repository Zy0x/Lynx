package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay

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
    snapshot: HudSnapshot = HudSnapshot(),
    shieldStatus: HudShieldStatus = HudShieldStatus(),
    onToggleHeadsUpShield: (Boolean) -> Unit = {},
    onSelectFocusLevel: (Int) -> Unit = {},
    onToggleAwake: (Boolean) -> Unit = { com.noir.lynx.feature.hud.addins.HudGamingAddins.current?.setAwake(it) },
    timerRemainingSec: Int = 0,
    timerActivePreset: Int = 0,
    onSetTimer: (Int) -> Unit = {}
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (selectedPage == null) {
            HudToolNavigation(onSelectPage, onApps)
            HudAction(
                label = hudString(R.string.hud_stop),
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                isDanger = true
            )
        } else {
            when (selectedPage) {
                // 🎮 Alat Bermain (Gaming Utilities)
                HudToolPage.Focus -> HudFocusPage(
                    shieldStatus = shieldStatus,
                    busy = action.busy,
                    onToggleHeadsUpShield = onToggleHeadsUpShield,
                    onSelectFocusLevel = onSelectFocusLevel
                )
                HudToolPage.Combo -> HudComboControls()
                HudToolPage.Recorder -> HudRecorderControls()
                HudToolPage.Automation -> {
                    HudSubpages(listOf(R.string.hud_detail_controls, R.string.hud_detail_options, R.string.hud_detail_diagnostics)) { section ->
                        if (section != 2) {
                            HudAutomationControls(
                                showOptions = section == 1,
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
                                        val current = com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
                                            .readProfileForPackage(prefs.autoSkipBetaProfilesJson, foregroundPkg)
                                        current.steps.forEach { step ->
                                            step.patchPath?.let { path ->
                                                runCatching { java.io.File(path).delete() }
                                            }
                                        }
                                        store.setAutoSkipBetaProfile(foregroundPkg, current.copy(steps = emptyList()))
                                        android.widget.Toast.makeText(
                                            context,
                                            "Rekaman Auto-Skip dihapus",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                dryRunResult = dryRunResult,
                                onDryRunVisionPack = onDryRunVisionPack
                            )
                        } else {
                            HudSceneDiagnostics(prefs.autoSkipEnabled, isPaused, isTappingLive, onSnapshotScene, sceneResult)
                        }
                    }
                }
                HudToolPage.Timer -> {
                    HudToolTimer(
                        timerRemainingSec = timerRemainingSec,
                        timerActivePreset = timerActivePreset,
                        presetSeconds = prefs.timerPresetsSec,
                        onSetTimer = onSetTimer
                    )
                }

                // ⚙️ Alat Sistem & Kustomisasi (System Tools)
                HudToolPage.Display -> {
                    HudToolDisplay(rates, activeHz, action, onHz, brightnessLocked, onToggleBrightnessLock)
                }
                HudToolPage.Console -> HudConsoleControls(onToggleAwake = onToggleAwake)
                HudToolPage.Overlay -> {
                    HudSubpages(listOf(R.string.hud_mini_title, R.string.hud_floating_short)) { section ->
                        if (section == 0) {
                            HudExpandableSection(
                                title = hudString(R.string.hud_mini_title),
                                detail = hudString(R.string.hud_selected_count, prefs.selected.size),
                                initiallyOpen = false
                            ) {
                                HudMetricSelection(prefs, store, showPin = false)
                            }
                        } else {
                            HudExpandableSection(
                                title = hudString(R.string.hud_floating_short),
                                detail = hudString(
                                    if (prefs.floatingEngine == "standalone") R.string.floating_engine_root else R.string.floating_engine_rom
                                ),
                                initiallyOpen = false
                            ) {
                                HudFloatingQuickControls(
                                    prefs = prefs,
                                    store = store,
                                    onManageDock = onApps
                                )
                            }
                        }
                    }
                }
                HudToolPage.Session -> HudSessionControls(snapshot = snapshot)
            }
        }
    }
}
