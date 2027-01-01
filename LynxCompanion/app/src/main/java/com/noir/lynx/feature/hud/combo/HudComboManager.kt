package com.noir.lynx.feature.hud.combo

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.PowerManager
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.autoskip.RootFrameProbeClient
import com.noir.lynx.feature.hud.autoskip.RootTapPipeClient
import com.noir.lynx.feature.hud.autoskip.RootTouchWatcher
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Strictly per-game Macro Combo Manager.
 * - Cross-process synchronized via `lynx_hud_prefs["hud_combo_games_json"]` (HudPreferenceSync).
 * - Uses synchronous `RootTapPipeClient` with real `swipe x y x y holdMs` duration support.
 * - Reuses `RootTouchWatcher` for per-combo touch policies and `RootFrameProbeClient` + `AutoSkipBetaCodec`
 *   for optional "Tunggu tombol muncul dulu" visual matching.
 */
class HudComboManager(
    private val context: Context,
    private val scope: CoroutineScope,
    @Suppress("UNUSED_PARAMETER") private val prefs: SharedPreferences
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val tapPipe = RootTapPipeClient(scope)
    private val touchWatcher = RootTouchWatcher(scope)
    private val frameProbe = RootFrameProbeClient(scope)

    private val mutableForeground = MutableStateFlow("")
    val foreground = mutableForeground.asStateFlow()

    private val mutableActiveGamePkg = MutableStateFlow("")
    val activeGamePackage = mutableActiveGamePkg.asStateFlow()

    private val mutableGameConfig = MutableStateFlow(GameComboConfig(masterEnabled = false, combos = emptyList()))
    val gameConfig = mutableGameConfig.asStateFlow()

    private val mutableCombos = MutableStateFlow<List<MacroCombo>>(emptyList())
    val combos = mutableCombos.asStateFlow()

    private val mutableActiveRunning = MutableStateFlow<String?>(null)
    val activeRunning = mutableActiveRunning.asStateFlow()

    private val mutableRunningStepIndex = MutableStateFlow(-1)
    val runningStepIndex = mutableRunningStepIndex.asStateFlow()

    private val mutableRunningHoldMs = MutableStateFlow(0L)
    val runningHoldMs = mutableRunningHoldMs.asStateFlow()

    private val mutableEditingComboId = MutableStateFlow<String?>(null)
    val editingComboId = mutableEditingComboId.asStateFlow()

    private val mutableEditingStartRecording = MutableStateFlow(false)
    val editingStartRecording = mutableEditingStartRecording.asStateFlow()

    private val mutableMoveMode = MutableStateFlow(false)
    val moveMode = mutableMoveMode.asStateFlow()

    @Volatile private var screenWidth = 0
    @Volatile private var screenHeight = 0
    @Volatile private var hudOpen = false
    @Volatile private var activeComboPackage: String? = null
    @Volatile private var holdingTrigger = false
    @Volatile private var injectingTapUntilMs = 0L

    fun isInjectingSyntheticTap(): Boolean = android.os.SystemClock.uptimeMillis() <= injectingTapUntilMs

    private var executionJob: Job? = null
    private val runToken = AtomicLong(0)

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_GAMES_MAP) {
            reloadActiveGameConfig()
        }
    }

    init {
        runCatching {
            val dm = context.resources.displayMetrics
            screenWidth = dm.widthPixels
            screenHeight = dm.heightPixels
        }
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
        scope.launch(Dispatchers.IO) {
            ComboSnapshotHelper.purgeOrphanSnapshots(context, sharedHudPrefs.getString(KEY_GAMES_MAP, null))
        }
    }

    private fun isIgnoredPackage(pkg: String): Boolean {
        val lower = pkg.trim().lowercase()
        return lower.isBlank() || lower == "null" ||
            lower == "com.android.systemui" ||
            lower == "com.android.settings" ||
            lower == "com.android.permissioncontroller" ||
            lower == "com.google.android.permissioncontroller" ||
            lower == "me.bmax.apatch" ||
            lower == "me.weishu.kernelsu" ||
            lower == "com.topjohnwu.magisk" ||
            lower == "com.noir.lynx" ||
            lower.startsWith("com.noir.lynx:") ||
            lower.contains("launcher") ||
            lower.endsWith(".home") ||
            lower.endsWith(".trebuchet")
    }

    private fun reloadActiveGameConfig() {
        val pkg = activeComboPackage
        if (pkg.isNullOrBlank()) {
            mutableGameConfig.value = GameComboConfig(masterEnabled = false, combos = emptyList())
            mutableCombos.value = emptyList()
            return
        }
        val mapJson = sharedHudPrefs.getString(KEY_GAMES_MAP, null)
        val cfg = MacroComboCodec.readGameConfig(mapJson, pkg)
        mutableGameConfig.value = cfg
        mutableCombos.value = cfg.combos
        if (!cfg.masterEnabled && mutableActiveRunning.value != null) {
            stopExecution()
        }
    }

    private fun persistGameConfig(pkg: String, config: GameComboConfig) {
        val currentMap = sharedHudPrefs.getString(KEY_GAMES_MAP, null)
        val updatedMap = MacroComboCodec.upsertGameConfig(currentMap, pkg, config)
        sharedHudPrefs.edit().putString(KEY_GAMES_MAP, updatedMap).apply()
        if (pkg == activeComboPackage) {
            mutableGameConfig.value = config
            mutableCombos.value = config.combos
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        val pkg = activeComboPackage ?: return
        if (!enabled) {
            stopExecution()
            mutableMoveMode.value = false
        }
        val next = mutableGameConfig.value.copy(masterEnabled = enabled)
        persistGameConfig(pkg, next)
    }

    fun setMoveMode(enabled: Boolean) {
        if (enabled && !mutableGameConfig.value.masterEnabled) return
        if (enabled) stopExecution()
        mutableMoveMode.value = enabled
    }

    fun saveCombos(updated: List<MacroCombo>) {
        val pkg = activeComboPackage ?: return
        val next = mutableGameConfig.value.copy(combos = updated.take(MacroLimits.MAX_SLOTS))
        persistGameConfig(pkg, next)
    }

    fun updateCombo(combo: MacroCombo) {
        val pkg = activeComboPackage ?: return
        val current = mutableGameConfig.value.combos.toMutableList()
        val index = current.indexOfFirst { it.id == combo.id }
        if (index >= 0) {
            val prevSnap = current[index].screenshotPath
            if (!prevSnap.isNullOrBlank() && prevSnap != combo.screenshotPath) {
                MacroComboCodec.deleteScreenshotFile(prevSnap)
            }
            current[index] = combo
        } else if (current.size < MacroLimits.MAX_SLOTS) {
            current.add(combo)
        }
        persistGameConfig(pkg, mutableGameConfig.value.copy(combos = current))
    }

    fun addCombo(): MacroCombo? {
        val pkg = activeComboPackage ?: return null
        val current = mutableGameConfig.value.combos
        if (current.size >= MacroLimits.MAX_SLOTS) return null
        val newCombo = MacroComboCodec.nextCombo(current)
        persistGameConfig(pkg, mutableGameConfig.value.copy(combos = current + newCombo))
        return newCombo
    }

    fun removeCombo(id: String) {
        val pkg = activeComboPackage ?: return
        if (mutableActiveRunning.value == id) stopExecution()
        val current = mutableGameConfig.value.combos
        val removed = current.firstOrNull { it.id == id }
        removed?.screenshotPath?.let { MacroComboCodec.deleteScreenshotFile(it) }
        persistGameConfig(pkg, mutableGameConfig.value.copy(combos = current.filterNot { it.id == id }))
    }

    fun setEditing(comboId: String?, startRecording: Boolean = false) {
        stopExecution()
        mutableMoveMode.value = false
        mutableEditingStartRecording.value = comboId != null && startRecording
        mutableEditingComboId.value = comboId
    }

    fun updateDimensions(pkg: String, isHudOpen: Boolean, w: Int, h: Int) {
        mutableForeground.value = pkg
        hudOpen = isHudOpen
        screenWidth = w
        screenHeight = h

        val lower = pkg.trim().lowercase()
        // Keep active game intact transiently while opening Lynx companion or SystemUI.
        if (lower == "com.noir.lynx" || lower.startsWith("com.noir.lynx:") || lower == "com.android.systemui") {
            return
        }
        val normPkg = if (isIgnoredPackage(pkg)) null else HudPerGameConfig.normalizePkgKey(pkg)
        if (normPkg != activeComboPackage) {
            stopExecution()
            mutableMoveMode.value = false
            activeComboPackage = normPkg
            mutableActiveGamePkg.value = normPkg.orEmpty()
            reloadActiveGameConfig()
        }
    }

    fun beginHoldLoop(comboId: String) {
        executeCombo(comboId = comboId, forceStopIfRunning = false, dryRun = false, holdStart = true)
    }

    fun endHoldLoop() {
        if (!holdingTrigger) return
        holdingTrigger = false
        val runningId = mutableActiveRunning.value ?: return
        val runningCombo = mutableCombos.value.find { it.id == runningId }
        if (runningCombo?.executionMode == ExecutionMode.HOLD_LOOP) {
            stopExecution()
        }
    }

    fun executeCombo(
        comboId: String,
        forceStopIfRunning: Boolean = true,
        dryRun: Boolean = false,
        overrideCombo: MacroCombo? = null,
        holdStart: Boolean = false
    ) {
        if (!dryRun && !holdStart && mutableActiveRunning.value == comboId) {
            if (forceStopIfRunning) stopExecution()
            return
        }

        stopExecution()
        val target = overrideCombo ?: mutableCombos.value.find { it.id == comboId } ?: return
        if (!dryRun && (!mutableGameConfig.value.masterEnabled || !target.enabled)) return

        val dm = runCatching { context.resources.displayMetrics }.getOrNull()
        val w = if (screenWidth > 0) screenWidth else (dm?.widthPixels ?: 1080).coerceAtLeast(320)
        val h = if (screenHeight > 0) screenHeight else (dm?.heightPixels ?: 2400).coerceAtLeast(320)
        if (target.taps.isEmpty()) return

        if (holdStart && !dryRun && target.executionMode == ExecutionMode.HOLD_LOOP) {
            holdingTrigger = true
        }

        val token = runToken.incrementAndGet()
        mutableActiveRunning.value = target.id
        mutableRunningStepIndex.value = -1
        mutableRunningHoldMs.value = 0L

        val needsTouchWatch = !dryRun &&
            target.executionMode != ExecutionMode.HOLD_LOOP &&
            target.touchPolicy != ComboTouchPolicy.KEEP_GOING
        if (needsTouchWatch) touchWatcher.start()

        executionJob = scope.launch(Dispatchers.IO) {
            try {
                val expectedPkg = activeComboPackage
                val maxLoops = when {
                    dryRun -> 1
                    target.executionMode == ExecutionMode.ONE_SHOT -> target.repeatCount.coerceIn(1, MacroLimits.MAX_REPEAT_TIMES)
                    target.executionMode == ExecutionMode.HOLD_LOOP -> 500
                    else -> 500
                }
                val apiLevel = Build.VERSION.SDK_INT

                var loopCount = 0
                while (isActive && loopCount < maxLoops && runToken.get() == token) {
                    if (!dryRun && target.executionMode == ExecutionMode.HOLD_LOOP && !holdingTrigger) break
                    val powerManager = context.getSystemService(PowerManager::class.java)
                    if (powerManager?.isInteractive != true) break
                    if (!dryRun && expectedPkg != null && expectedPkg != activeComboPackage) break

                    var aborted = false
                    for ((idx, touch) in target.taps.withIndex()) {
                        if (!isActive || runToken.get() != token) { aborted = true; break }
                        if (!dryRun && target.executionMode == ExecutionMode.HOLD_LOOP && !holdingTrigger) { aborted = true; break }
                        if (needsTouchWatch && touchWatcher.isPhysicalFingerDown()) {
                            if (target.touchPolicy == ComboTouchPolicy.STOP_ON_TOUCH) {
                                aborted = true
                                break
                            }
                            while (isActive && runToken.get() == token && touchWatcher.isPhysicalFingerDown()) {
                                delay(60L)
                            }
                            if (!isActive || runToken.get() != token) { aborted = true; break }
                        }

                        mutableRunningStepIndex.value = idx
                        mutableRunningHoldMs.value = 0L

                        if (touch.delayBeforeMs > 0L) {
                            delay(touch.delayBeforeMs.coerceIn(5L, MacroLimits.MAX_WAIT_MS))
                        }
                        if (!isActive || runToken.get() != token) { aborted = true; break }
                        if (!dryRun && target.executionMode == ExecutionMode.HOLD_LOOP && !holdingTrigger) { aborted = true; break }

                        // Optional visual readiness wait reusing AutoSkip's 16x12x3 RGB patch matcher
                        if (touch.waitForVisual && touch.signatureHex.isNotBlank()) {
                            val matched = waitForPatchMatch(touch, token, timeoutMs = 8_000L)
                            if (!matched) {
                                aborted = true
                                break
                            }
                        }

                        val px = touch.toPixelX(w)
                        val py = touch.toPixelY(h)
                        if (touch.isHold) {
                            mutableRunningHoldMs.value = touch.holdDurationMs
                        }
                        injectingTapUntilMs = android.os.SystemClock.uptimeMillis() + touch.holdDurationMs + 450L
                        tapPipe.executeTapOrHoldSync(apiLevel, px, py, touch.holdDurationMs)
                        injectingTapUntilMs = android.os.SystemClock.uptimeMillis() + 200L
                        mutableRunningHoldMs.value = 0L
                    }

                    if (aborted) break
                    loopCount++
                    if (loopCount < maxLoops && runToken.get() == token) {
                        if (!dryRun && target.executionMode == ExecutionMode.HOLD_LOOP && !holdingTrigger) break
                        delay(target.loopDelayMs.coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS))
                    }
                }
            } finally {
                if (needsTouchWatch) touchWatcher.stop()
                if (runToken.get() == token) {
                    holdingTrigger = false
                    mutableActiveRunning.value = null
                    mutableRunningStepIndex.value = -1
                    mutableRunningHoldMs.value = 0L
                }
            }
        }
    }

    private suspend fun waitForPatchMatch(
        step: RecordedTouch,
        token: Long,
        timeoutMs: Long
    ): Boolean {
        val expectedSig = AutoSkipBetaCodec.decodeSignatureHex(step.signatureHex)
        if (expectedSig.isEmpty()) return true
        val deadline = android.os.SystemClock.uptimeMillis() + timeoutMs
        while (android.os.SystemClock.uptimeMillis() < deadline && runToken.get() == token) {
            val matched = withContext(Dispatchers.IO) {
                runCatching {
                    frameProbe.captureFrame { stream ->
                        val hdr = ByteArray(16)
                        if (readExact(stream, hdr, 0, 16) < 16) return@captureFrame false
                        val parsed = GenshinSkipEngine.parseScreencapHeader(hdr) ?: return@captureFrame false
                        val spec = AutoSkipBetaCodec.calculatePatchBandSpec(parsed.width, parsed.height, step.xRatio, step.yRatio)
                        val skipBytes = (spec.bandStartByte - 16L).coerceAtLeast(0L)
                        if (!skipExact(stream, skipBytes)) return@captureFrame false
                        val band = ByteArray(spec.bandBytes)
                        if (readExact(stream, band, 0, band.size) < band.size) return@captureFrame false
                        val actualSig = AutoSkipBetaCodec.samplePatchSignatureFromBand(band, spec, parsed.isBgra)
                        AutoSkipBetaCodec.computeRgbSimilarityPct(expectedSig, actualSig) >= 82
                    } ?: false
                }.getOrDefault(false)
            }
            if (matched) return true
            delay(180L)
        }
        return false
    }

    private fun readExact(stream: InputStream, dst: ByteArray, offset: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = stream.read(dst, offset + total, len - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipExact(stream: InputStream, count: Long): Boolean {
        if (count <= 0L) return true
        val buf = ByteArray(65536)
        var left = count
        while (left > 0L) {
            val r = stream.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r <= 0) return false
            left -= r
        }
        return true
    }

    fun stopExecution() {
        holdingTrigger = false
        runToken.incrementAndGet()
        executionJob?.cancel()
        executionJob = null
        touchWatcher.stop()
        mutableActiveRunning.value = null
        mutableRunningStepIndex.value = -1
        mutableRunningHoldMs.value = 0L
    }

    fun release() {
        stopExecution()
        tapPipe.closeAsync()
        frameProbe.closeAsync()
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
    }

    companion object {
        const val KEY_GAMES_MAP = "hud_combo_games_json"
    }
}
