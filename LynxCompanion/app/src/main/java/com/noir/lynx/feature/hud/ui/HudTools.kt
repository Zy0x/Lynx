package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.*
import java.util.Locale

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
    onSetTimer: (Int) -> Unit = {},
    appCount: Int = 0,
    comboActiveCount: Int = 0,
    isRecording: Boolean = false,
    sessionElapsedMs: Long = -1L,
    awakeActive: Boolean = false
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (selectedPage == null) {
            val focusActive = shieldStatus.headsUpBlocked || shieldStatus.zenMode > 0
            val timerBadge = if (timerRemainingSec > 0) {
                HudToolTileBadge(
                    text = String.format(Locale.US, "%02d:%02d", timerRemainingSec / 60, timerRemainingSec % 60),
                    active = true
                )
            } else HudToolTileBadge("Siap", active = false)

            val displayText = buildString {
                if (activeHz.status == "valid") append("${activeHz.text()} Hz")
                if (brightnessLocked) {
                    if (isNotEmpty()) append(" · ")
                    append("Kunci")
                }
                if (isEmpty()) append("Atur")
            }

            val sessionText = if (sessionElapsedMs >= 0L) {
                val mins = sessionElapsedMs / 60_000L
                when {
                    mins < 1L -> "<1m"
                    mins < 60L -> "${mins}m"
                    else -> "${mins / 60L}h${mins % 60L}m"
                }
            } else "Live"

            val badges = mapOf(
                HudToolPage.Focus to HudToolTileBadge(
                    text = if (focusActive) "Aktif" else "Mati",
                    active = focusActive
                ),
                HudToolPage.Combo to HudToolTileBadge(
                    text = if (comboActiveCount > 0) "$comboActiveCount aktif" else "Siap",
                    active = comboActiveCount > 0
                ),
                HudToolPage.Recorder to HudToolTileBadge(
                    text = if (isRecording) "REC" else "Siap",
                    active = isRecording
                ),
                HudToolPage.Automation to HudToolTileBadge(
                    text = when {
                        !prefs.autoSkipEnabled -> "Mati"
                        isPaused -> "Jeda"
                        isTappingLive -> "Jalan"
                        else -> "Aktif"
                    },
                    active = prefs.autoSkipEnabled
                ),
                HudToolPage.Timer to timerBadge,
                HudToolPage.Display to HudToolTileBadge(
                    text = displayText,
                    active = brightnessLocked
                ),
                HudToolPage.Console to HudToolTileBadge(
                    text = if (awakeActive) "Awake" else "Audio",
                    active = awakeActive
                ),
                HudToolPage.Overlay to HudToolTileBadge(
                    text = if (prefs.pinned) "Pin ON" else "${prefs.selected.size} metrik",
                    active = prefs.pinned
                ),
                HudToolPage.Session to HudToolTileBadge(
                    text = sessionText,
                    active = sessionElapsedMs >= 60_000L
                )
            )

            HudToolNavigation(
                onSelect = onSelectPage,
                onApps = onApps,
                badges = badges,
                appCount = appCount
            )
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
                    // Streamlined from 3 subtabs to 2: Kontrol & Opsi + Diagnostik
                    HudSubpages(listOf(R.string.hud_detail_controls, R.string.hud_detail_diagnostics)) { section ->
                        if (section == 0) {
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
                                HudExpandableSection(
                                    title = hudString(R.string.hud_detail_options),
                                    detail = "${prefs.autoSkipSpeedMs} ms · #${if (prefs.autoSkipChoiceRank == 0) "Akhir" else prefs.autoSkipChoiceRank}",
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
                            }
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudExpandableSection(
                            title = hudString(R.string.hud_mini_title),
                            detail = hudString(R.string.hud_selected_count, prefs.selected.size),
                            initiallyOpen = true
                        ) {
                            HudMetricSelection(prefs, store, showPin = false)
                        }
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
                HudToolPage.Session -> HudSessionControls(snapshot = snapshot)
            }
        }
    }
}
