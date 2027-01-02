package com.noir.lynx.feature.hud

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Display
import com.noir.lynx.display.HudDisplaySession
import com.noir.lynx.R
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.feature.floating.LynxFreeformManager
import com.noir.lynx.feature.floating.StandaloneApps
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudBypassStatus
import com.noir.lynx.feature.hud.data.HudDockPolicy
import com.noir.lynx.feature.hud.data.HudLabRepository
import com.noir.lynx.feature.hud.data.HudNetworkSample
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.feature.hud.data.HudShieldStatus
import com.noir.lynx.feature.hud.data.HudTouchStatus
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import com.noir.lynx.core.locale.AppLocale

data class HudActionState(
    val busy: Boolean = false,
    val message: Int? = null,
    val requestedHz: Float? = null,
    val detailMessage: String? = null,
    val actionType: String? = null
)
data class HudApp(val packageName: String, val label: String, val icon: android.graphics.Bitmap)

internal data class HudMemorySnapshot(
    val totalKb: Long,
    val availableKb: Long,
    val cachedKb: Long,
    val freeKb: Long
)

internal fun readHudMeminfo(): HudMemorySnapshot {
    var total = 0L
    var available = 0L
    var cached = 0L
    var free = 0L
    runCatching {
        File("/proc/meminfo").forEachLine { line ->
            when {
                line.startsWith("MemTotal:") -> total = parseMemKb(line)
                line.startsWith("MemAvailable:") -> available = parseMemKb(line)
                line.startsWith("Cached:") -> cached = parseMemKb(line)
                line.startsWith("MemFree:") -> free = parseMemKb(line)
            }
        }
    }
    if (available == 0L) available = free + cached
    return HudMemorySnapshot(total, available, cached, free)
}

private fun parseMemKb(line: String): Long {
    return line.substringAfter(':').trim().substringBefore(' ').toLongOrNull() ?: 0L
}

data class HudBenchmarkState(
    val running: Boolean = false,
    val countdown: Int = 60,
    val result: com.noir.lynx.data.LynxBenchmarkResult? = null
)

/** Event-driven actions only; telemetry and presentation never execute these commands. */
class HudController(private val context: Context, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(HudActionState())
    private var actionGeneration = 0L
    val actions = mutable.asStateFlow()
    private val screenshotFlow = MutableStateFlow<android.net.Uri?>(null)
    val lastScreenshotUri = screenshotFlow.asStateFlow()
    private val appState = MutableStateFlow<List<HudApp>>(emptyList())
    val apps = appState.asStateFlow()
    private val displaySession = HudDisplaySession(context)
    private val labRepository = HudLabRepository(context)
    private val gaming = HudGamingAddins(context, scope)
    private data class SkipContext(val pkg: String, val open: Boolean, val width: Int, val height: Int,
        val prefs: com.noir.lynx.feature.hud.data.HudPreferences)
    private var skipContext: SkipContext? = null
    val skipRunner = GenshinSkipRunner(context, scope)
    val autoSkipMode = skipRunner.currentMode
    val autoSkipExecuting = skipRunner.isTappingLive
    val isPickingUp = skipRunner.isPickingUpLive
    val isSkipping = skipRunner.isSkipping
    val isPaused = skipRunner.isPaused

    private val bypassState = MutableStateFlow(HudBypassStatus())
    val bypassStatus = bypassState.asStateFlow()

    private val touchState = MutableStateFlow(HudTouchStatus())
    val touchStatus = touchState.asStateFlow()

    private val shieldState = MutableStateFlow(HudShieldStatus())
    val shieldStatus = shieldState.asStateFlow()

    private val brightnessLockState = MutableStateFlow(false)
    val brightnessLocked = brightnessLockState.asStateFlow()

    private val focusState = MutableStateFlow(false)
    val focusActive = focusState.asStateFlow()

    private val mutableTimerRemainingSec = MutableStateFlow(0)
    val timerRemainingSec = mutableTimerRemainingSec.asStateFlow()

    private val mutableTimerActivePreset = MutableStateFlow(0)
    val timerActivePreset = mutableTimerActivePreset.asStateFlow()

    private var cooldownTimerJob: kotlinx.coroutines.Job? = null
    private var cooldownEndElapsedMs: Long = 0L

    private val mutableBenchmarkState = MutableStateFlow(HudBenchmarkState())
    val benchmarkState = mutableBenchmarkState.asStateFlow()
    @Volatile private var benchmarkJob: kotlinx.coroutines.Job? = null

    private val hudForegroundDetector by lazy { com.noir.lynx.service.LynxForegroundDetector(context) }

    init {
        gaming.beforeMagicStart = { syncSkipRunner(forceDisabled = true) }
        gaming.onScopeExitOrSwitch = { _, nextPkg ->
            scope.launch(Dispatchers.IO) {
                displaySession.restore()
                mutable.value = mutable.value.copy(requestedHz = null)
                if (nextPkg == null) {
                    Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                    com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, "", "")
                } else {
                    val savedCfg = gaming.perGameStore.load(nextPkg)
                    val savedProf = savedCfg.profile
                    if (savedProf != null) {
                        val payload = buildHudOverridePayload(nextPkg, savedProf)
                        if (payload != null) {
                            val qPayload = com.noir.lynx.core.shell.ShellEscape.quote(payload)
                            Shell.cmd(
                                "printf '%s' $qPayload > /dev/lynx_hud_override 2>/dev/null; " +
                                    "chmod 644 /dev/lynx_hud_override 2>/dev/null; " +
                                    "printf '%s' $qPayload > /data/adb/lynx/hud_override 2>/dev/null; " +
                                    "chmod 644 /data/adb/lynx/hud_override 2>/dev/null"
                            ).exec()
                            com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, nextPkg, savedProf)
                            LynxRepository.setProfile(savedProf, caller = "hud_game")
                        }
                    } else {
                        Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                        com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, "", "")
                    }
                }
            }
        }
        scope.launch { gaming.magic.running.collect { syncSkipRunner() } }
        scope.launch(Dispatchers.IO) {
            gaming.setRootAvailable(runCatching { Shell.getShell().isRoot }.getOrDefault(false))
            displaySession.restore()
            gaming.focus.restore()
            // Only restore touch state when an orphaned active touch session exists (never wipe global/OEM touch on idle init)
            if (gaming.touch.hasActiveSession()) {
                gaming.touch.restore()
            }
            gaming.bypass.restore()
            gaming.qos.restore()
            gaming.qos.probe()
            gaming.console.restore()
            gaming.console.refreshSettings()
            val prefStore = HudPreferencesStore(context)
            // Focus, keep-awake, and brightness lock are applied ONLY per-game when entering a scoped game
            // inside HudGamingAddins.update() — never unconditionally on the launcher during init!
            bypassState.value = runCatching { labRepository.probeBypass() }.getOrDefault(HudBypassStatus())
            touchState.value = runCatching { labRepository.probeTouchBoost() }.getOrDefault(HudTouchStatus())
            val shield = runCatching { labRepository.probeShield() }.getOrDefault(HudShieldStatus())
            shieldState.value = shield
            val isFocused = shield.zenMode > 0 || shield.headsUpBlocked
            focusState.value = isFocused
            gaming.focused = isFocused
            gaming.console.refreshSettings()
            brightnessLockState.value = gaming.console.state.value.brightnessLocked
            val catalog = HudAppCatalog(context)
            prefStore.changes.collect { prefs ->
                val candidates = HudDockPolicy.candidatePackages(prefs.dockPackages)
                val loaded = catalog.loadTargetPackages(candidates)
                appState.value = loaded
            }
        }
    }

    fun refreshBypassStatus() {
        scope.launch(Dispatchers.IO) {
            bypassState.value = runCatching { labRepository.probeBypass() }.getOrDefault(bypassState.value)
            touchState.value = runCatching { labRepository.probeTouchBoost() }.getOrDefault(touchState.value)
            val shield = runCatching { labRepository.probeShield() }.getOrDefault(shieldState.value)
            shieldState.value = shield
            val isFocused = shield.zenMode > 0 || shield.headsUpBlocked
            focusState.value = isFocused
            gaming.focused = isFocused
            gaming.console.refreshSettings()
            brightnessLockState.value = gaming.console.state.value.brightnessLocked
        }
    }

    fun setBypass(enabled: Boolean) = perform {
        val status = labRepository.setBypass(enabled)
        bypassState.value = status
        val activeGame = gaming.activeScopedPackage
        val applied = (enabled && (status.enabled || status.active)) || (!enabled && !status.enabled && !status.active)
        if (applied && activeGame != null) {
            gaming.perGameStore.update(activeGame) { it.copy(bypassChargingEnabled = enabled) }
        }
        when {
            enabled && (status.enabled || status.active) -> R.string.hud_bypass_on_verified
            !enabled && !status.enabled && !status.active -> R.string.hud_bypass_off_verified
            else -> R.string.hud_bypass_failed
        }
    }

    fun setBypassThreshold(pct: Int) = perform {
        val status = labRepository.setBypassThreshold(pct)
        bypassState.value = status
        R.string.hud_verified
    }

    fun setTouchBoost(enabled: Boolean) = perform {
        val status = labRepository.setTouchBoost(enabled)
        touchState.value = status
        val activeGame = gaming.activeScopedPackage
        if (activeGame != null && status.enabled == enabled) {
            gaming.perGameStore.update(activeGame) { it.copy(kernelTouchBoost = enabled) }
        }
        when {
            enabled && status.enabled -> R.string.hud_touch_on_verified
            !enabled && !status.enabled -> R.string.hud_touch_off_verified
            else -> R.string.hud_failed
        }
    }

    fun setHeadsUpShield(blocked: Boolean) = perform {
        val targetVal = if (blocked) 0 else 1
        val applied = gaming.focus.set("heads_up_notifications_enabled", targetVal)
        val shield = labRepository.probeShield()
        shieldState.value = shield
        val isFocused = shield.headsUpBlocked || shield.zenMode > 0
        focusState.value = isFocused
        gaming.focused = isFocused
        val activeGame = gaming.activeScopedPackage
        if (applied && shield.headsUpBlocked == blocked && activeGame != null) {
            gaming.perGameStore.update(activeGame) {
                it.copy(
                    focusBlockHeadsUp = blocked,
                    focusAutoSession = blocked || shield.zenMode > 0,
                    focusExplicit = true
                )
            }
        }
        if (applied && shield.headsUpBlocked == blocked) {
            if (blocked) R.string.hud_shield_on_verified else R.string.hud_shield_off_verified
        } else {
            R.string.hud_failed
        }
    }

    fun setFocusLevel(zenTarget: Int) = perform {
        if (zenTarget !in 0..3) return@perform R.string.hud_failed
        val applied = gaming.focus.set("zen_mode", zenTarget)
        val shield = labRepository.probeShield()
        shieldState.value = shield
        val isFocused = shield.zenMode > 0 || shield.headsUpBlocked
        focusState.value = isFocused
        gaming.focused = isFocused
        val activeGame = gaming.activeScopedPackage
        val verified = applied && shield.zenMode == zenTarget
        if (verified && activeGame != null) {
            gaming.perGameStore.update(activeGame) {
                it.copy(
                    focusAutoSession = zenTarget > 0 || shield.headsUpBlocked,
                    focusAutoLevel = if (zenTarget > 0) zenTarget else it.focusAutoLevel,
                    focusExplicit = true
                )
            }
        }
        if (!verified) R.string.hud_failed else if (zenTarget > 0) R.string.hud_focus_on else R.string.hud_focus_off
    }

    fun setAwake(enabled: Boolean) = perform {
        val applied = gaming.console.setAwake(enabled)
        val activeGame = gaming.activeScopedPackage
        if (applied && activeGame != null) {
            gaming.perGameStore.update(activeGame) {
                it.copy(awakeAutoSession = enabled, awakeExplicit = true)
            }
        }
        if (applied) R.string.hud_verified else R.string.hud_failed
    }

    fun setBrightnessLock(locked: Boolean) = perform {
        val applied = gaming.console.setBrightnessLock(locked)
        brightnessLockState.value = gaming.console.state.value.brightnessLocked
        val activeGame = gaming.activeScopedPackage
        if (applied && brightnessLockState.value == locked && activeGame != null) {
            gaming.perGameStore.update(activeGame) {
                it.copy(brightnessLockAutoSession = locked, brightLockExplicit = true)
            }
        }
        if (applied && brightnessLockState.value == locked) {
            if (locked) R.string.hud_brightness_on_verified else R.string.hud_brightness_off_verified
        } else R.string.hud_failed
    }

    private fun isEffectivelyFocused(): Boolean =
        focusState.value || shieldState.value.headsUpBlocked || shieldState.value.zenMode > 0

    fun toggleFocus() = setFocusEnabled(!isEffectivelyFocused())

    fun setFocusEnabled(enabled: Boolean) = perform {
        val activeGame = gaming.activeScopedPackage
        val targetLevel = activeGame?.let { gaming.perGameStore.load(it).focusAutoLevel }
            ?.coerceIn(1, 3)
            ?: com.noir.lynx.feature.hud.data.HudPreferencesStore(context).read().focusAutoLevel.coerceIn(1, 3)
        val zen = gaming.focus.set("zen_mode", if (enabled) targetLevel else 0)
        val heads = if (!enabled || zen) {
            gaming.focus.set("heads_up_notifications_enabled", if (enabled) 0 else 1)
        } else false
        if (enabled && zen && !heads) {
            gaming.focus.restore()
        }
        val shield = labRepository.probeShield()
        shieldState.value = shield
        val isFocused = shield.zenMode > 0 || shield.headsUpBlocked
        focusState.value = isFocused
        gaming.focused = isFocused
        if (zen && heads && activeGame != null) {
            gaming.perGameStore.update(activeGame) {
                it.copy(
                    focusAutoSession = enabled,
                    focusAutoLevel = if (enabled) targetLevel else it.focusAutoLevel,
                    focusBlockHeadsUp = enabled,
                    focusExplicit = true
                )
            }
        }
        if (zen && heads) {
            if (enabled) R.string.hud_focus_on else R.string.hud_focus_off
        } else R.string.hud_failed
    }

    /** Persistent `:hud` cooldown timer — keeps ticking across sidebar collapse & tab switches. */
    fun startCooldownTimer(seconds: Int) {
        cooldownTimerJob?.cancel()
        cooldownTimerJob = null
        if (seconds <= 0) {
            cooldownEndElapsedMs = 0L
            mutableTimerRemainingSec.value = 0
            mutableTimerActivePreset.value = 0
            return
        }
        val clamped = seconds.coerceIn(5, 1800)
        mutableTimerActivePreset.value = clamped
        cooldownEndElapsedMs = SystemClock.elapsedRealtime() + clamped * 1_000L
        mutableTimerRemainingSec.value = clamped
        cooldownTimerJob = scope.launch {
            while (true) {
                val leftMs = cooldownEndElapsedMs - SystemClock.elapsedRealtime()
                if (leftMs <= 0L) {
                    mutableTimerRemainingSec.value = 0
                    triggerCooldownVibration()
                    break
                }
                val leftSec = ((leftMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
                mutableTimerRemainingSec.value = leftSec
                delay(250L)
            }
        }
    }

    private fun triggerCooldownVibration() {
        runCatching {
            val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                val timings = longArrayOf(0, 180, 80, 220)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    vibrator.vibrate(android.os.VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
            }
        }
    }

    suspend fun probeNetwork(): HudNetworkSample = labRepository.probeNetwork()

    fun launch(app: HudApp, forceFullscreen: Boolean = false) {
        val prefs = HudPreferencesStore(context).read()
        val size = prefs.appSizes[app.packageName]
        val width = size?.width ?: prefs.floatingWidthPct
        val height = size?.height ?: prefs.floatingHeightPct
        if (!prefs.floatingEnabled || forceFullscreen) {
            runCatching {
                val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)!!
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }.onFailure {
                mutable.value = HudActionState(message = R.string.hud_app_failed)
            }
            return
        }

        if (prefs.floatingEngine == "standalone") {
            StandaloneApps.launch(app, width, height)
            return
        }
        // The ROM backend is selected explicitly; it is never a silent standalone fallback.
        LynxFreeformManager.launchRealApp(
            packageName = app.packageName,
            label = app.label,
            icon = app.icon,
            widthPct = width,
            heightPct = height,
            engine = prefs.floatingEngine
        )
    }

    fun launchFloating(app: HudApp, widthPct: Int = 70, heightPct: Int = 65) {
        StandaloneApps.launch(app, widthPct, heightPct)
    }

    @Volatile
    var currentPackage: String? = null

    private fun isNonTargetHudPackage(pkg: String?): Boolean {
        if (isSystemOrLauncherPkg(pkg)) return true
        return hudForegroundDetector.isHomeLauncher(pkg!!)
    }

    private fun readActiveAppFromDaemonStatus(): String? {
        if (Shell.isAppGrantedRoot() == false) return null
        // Read via persistent root shell to avoid untrusted_app SELinux avc audit denials on /dev or /data/local/tmp
        val rootText = runCatching {
            Shell.cmd("cat /dev/lynxd_status.json 2>/dev/null").exec().out.joinToString("\n").trim()
        }.getOrNull()
        if (!rootText.isNullOrBlank()) {
            val candidate = parseDaemonStatusApp(rootText)
            if (candidate != null && !isNonTargetHudPackage(candidate)) {
                return candidate
            }
        }
        return null
    }

    private fun resolveActiveAppForHud(explicitPkg: String? = null): String? {
        val candidates = listOfNotNull(
            explicitPkg?.takeIf { !isNonTargetHudPackage(it) },
            currentPackage?.takeIf { !isNonTargetHudPackage(it) },
            skipContext?.pkg?.takeIf { !isNonTargetHudPackage(it) },
            readActiveAppFromDaemonStatus(),
            hudForegroundDetector.queryTopResumedPackage()?.packageName?.takeIf { !isNonTargetHudPackage(it) },
            com.noir.lynx.service.LynxAppAutomationService.activeGamePackage?.takeIf { !isNonTargetHudPackage(it) }
        )
        return candidates.firstOrNull { !isNonTargetHudPackage(it) }
    }

    fun profile(profile: String, explicitPkg: String? = null) = perform {
        if (profile !in setOf("powersave", "balance", "performance", "auto", "extreme")) return@perform R.string.hud_failed

        val activePkg = resolveActiveAppForHud(explicitPkg)
        val isTargetGame = !activePkg.isNullOrBlank()

        if (profile == "auto") {
            // Returning control to Smart-AI per-app/baseline automation clears any active HUD session override
            activePkg?.let { pkg -> gaming.perGameStore.update(pkg) { it.copy(profile = null) } }
            Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
            displaySession.restore()
            com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, "", "")
            val appliedAuto = LynxRepository.setProfile("auto", caller = "user")
            val daemonRunning = Shell.cmd("pgrep -f '[l]ynxd daemon run' >/dev/null 2>&1").exec().isSuccess
            if (daemonRunning) {
                delay(1150)
            }
            LynxRepository.invalidateCurrentProfileCache()
            val resolved = LynxRepository.normalizeProfileKey(LynxRepository.readCurrentProfileFast())
            com.noir.lynx.core.sync.LynxProfileSyncBus.broadcastProfileChange(context, resolved, "hud")
            return@perform if (appliedAuto && resolved in setOf("powersave", "balance", "performance", "extreme")) {
                R.string.hud_verified
            } else {
                R.string.hud_failed
            }
        }

        // Broadcast profile change immediately across all processes (0ms reactive feedback)
        com.noir.lynx.core.sync.LynxProfileSyncBus.broadcastProfileChange(context, profile, "hud")

        val applied = if (isTargetGame) {
            val pkg = activePkg
            val safePayload = buildHudOverridePayload(pkg, profile)
            // 1. Write RAM & persistent session override BEFORE updating active_profile so lynxd never reverts mid-session
            if (safePayload != null) {
                val qPayload = com.noir.lynx.core.shell.ShellEscape.quote(safePayload)
                Shell.cmd(
                    "printf '%s' $qPayload > /dev/lynx_hud_override 2>/dev/null; " +
                        "chmod 644 /dev/lynx_hud_override 2>/dev/null; " +
                        "printf '%s' $qPayload > /data/adb/lynx/hud_override 2>/dev/null; " +
                        "chmod 644 /data/adb/lynx/hud_override 2>/dev/null"
                ).exec()
            }
            // 2. Notify companion automation service across processes so notifications & standalone fallback stay synced
            val cleanPkg = safePayload?.substringBefore('|') ?: pkg
            gaming.perGameStore.update(cleanPkg) { it.copy(profile = profile) }
            com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, cleanPkg, profile)
            // 3. Apply transient profile with caller = "hud_game" (preserves user baseline_profile & app rules)
            LynxRepository.setProfile(profile, caller = "hud_game")
        } else {
            // Global profile change from launcher/workspace clears any leftover session override
            Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
            com.noir.lynx.service.LynxAppAutomationService.notifyHudSessionOverride(context, "", "")
            LynxRepository.setProfile(profile, caller = "user")
        }

        // Broadcast profile change to sync MainActivity and all app components instantly
        com.noir.lynx.core.sync.LynxProfileSyncBus.broadcastProfileChange(context, profile, "hud")

        val binPath = runCatching {
            val bundled = File(context.applicationInfo.nativeLibraryDir, "liblynxhud.so")
            if (bundled.exists()) bundled.absolutePath else LynxRepository.getLynxdPath()
        }.getOrDefault("/data/adb/lynx/bin/lynxd")

        val expected = profile
        // Brief settle delay to allow multi-core frequency scaling and sysfs kernel commits to land
        delay(120)
        val qBin = com.noir.lynx.core.shell.ShellEscape.quote(binPath)
        val qExp = com.noir.lynx.core.shell.ShellEscape.quote(expected)
        val output = Shell.cmd("$qBin profile verify $qExp --json").exec()
        val audit = runCatching { JSONObject(output.out.joinToString("\n").substringAfter('{', "").let { "{$it" }) }.getOrNull()
        LynxRepository.invalidateCurrentProfileCache()
        val actual = LynxRepository.readCurrentProfileFast()
        val actualNorm = LynxRepository.normalizeProfileKey(actual)
        val expectedNorm = LynxRepository.normalizeProfileKey(expected)

        val isVerified = applied && (
            actualNorm == expectedNorm ||
            (audit != null && audit.optInt("total", 0) > 0 && audit.optInt("errors", 0) == 0)
        )
        if (isVerified) R.string.hud_verified else R.string.hud_failed
    }

    fun refresh(hz: Float, supported: List<Float>, display: Display?, current: () -> Float?) = perform {
        if (supported.none { kotlin.math.abs(it - hz) < 0.2f }) return@perform R.string.hud_failed
        mutable.value = mutable.value.copy(requestedHz = hz)
        val applied = display?.let { displaySession.apply(it, hz) } == true
        if (applied) {
            gaming.activeScopedPackage?.let { activeGame ->
                gaming.perGameStore.update(activeGame) { it.copy(targetRefreshRate = hz) }
            }
        }
        delay(1200)
        if (applied && current()?.let { kotlin.math.abs(it - hz) < 0.6f } == true) R.string.hud_verified else R.string.hud_failed
    }

    fun toggleAutoSkip() { gaming.magic.stop(); skipRunner.toggle() }
    fun setAutoSkipMode(mode: GenshinSkipRunner.SkipMode) {
        if (mode != GenshinSkipRunner.SkipMode.PAUSED) gaming.magic.stop()
        skipRunner.setMode(mode)
    }
    fun stopAutoSkip() { skipRunner.stop() }

    val lastSceneSnapshot = MutableStateFlow<GenshinSkipEngine.SceneSnapshotResult?>(null)
    val lastVisionDryRun = MutableStateFlow<String?>(null)
    private var cachedPacksRev: Int = -1
    private var cachedVisionPacks: List<com.noir.lynx.feature.hud.autoskip.InstalledVisionPack> = emptyList()

    fun triggerVisionPackDryRun() {
        scope.launch(Dispatchers.IO) {
            val pkg = currentPackage ?: skipContext?.pkg.orEmpty()
            val pack = com.noir.lynx.feature.hud.autoskip.VisionPackStore.findForPackage(context, pkg)
            if (pack == null) {
                withContext(Dispatchers.Main) {
                    lastVisionDryRun.value = "Belum ada Vision Pack untuk game ini"
                }
                return@launch
            }
            val result = skipRunner.probeVisionPack(pack)
            withContext(Dispatchers.Main) {
                lastVisionDryRun.value = result.formatDryRunLabel()
            }
        }
    }

    fun triggerSceneSnapshot(
        category: GenshinSkipEngine.SceneCaptureCategory? = GenshinSkipEngine.SceneCaptureCategory.NON_DIALOG,
        onSaved: ((String) -> Unit)? = null
    ) {
        scope.launch(Dispatchers.IO) {
            val pkg = currentPackage ?: skipContext?.pkg ?: "unknown"
            val isGenshin = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry.isGenshinVision(pkg)
            val mode = skipRunner.currentMode.value.name
            val scene = if (isGenshin) skipRunner.probeScene() else null
            val isNarrationScene = scene?.sceneType == GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL ||
                scene?.sceneType == GenshinSkipEngine.SceneType.SPECIAL_NARRATION
            val result = GenshinSkipEngine.captureSceneSnapshotDetailed(
                context = context,
                screenWidth = skipRunner.screenWidth,
                screenHeight = skipRunner.screenHeight,
                packageName = pkg,
                mode = mode,
                matchingPixels = if (isNarrationScene) scene?.goldMatches ?: 0 else scene?.dialogueMatches ?: 0,
                sceneClassification = scene,
                category = category,
                customSubFolder = if (isGenshin) null else com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry.sanitizeSceneSlug(pkg)
            )
            withContext(Dispatchers.Main) {
                lastSceneSnapshot.value = result
                onSaved?.invoke(result?.directory ?: "/sdcard/Lynx/scenes")
            }
        }
    }

    fun clearSceneSnapshot() {
        lastSceneSnapshot.value = null
    }
    fun syncAutoSkip(pkg: String, isHudOpen: Boolean, width: Int, height: Int, prefs: com.noir.lynx.feature.hud.data.HudPreferences) {
        val resolved = if (pkg.isNotBlank()) pkg else currentPackage ?: com.noir.lynx.service.LynxAppAutomationService.activeGamePackage ?: ""
        if (resolved.isNotBlank()) currentPackage = resolved
        skipContext = SkipContext(resolved, isHudOpen, width, height, prefs)
        gaming.update(pkg, isHudOpen, width, height)
        syncSkipRunner()
    }

    private fun syncSkipRunner(forceDisabled: Boolean = false) {
        val state = skipContext ?: return
        val effectivePkg = state.pkg.ifBlank { gaming.activeScopedPackage.orEmpty() }
        val syncedJson = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
            .readSyncedProfileJson(state.prefs.autoSkipProfilesJson, effectivePkg)
        val gameCfg = when {
            syncedJson != null && effectivePkg.isNotBlank() ->
                com.noir.lynx.feature.hud.data.HudPerGameConfig.fromJson(effectivePkg, syncedJson)
            effectivePkg.isNotBlank() && gaming.perGameStore.hasCustomConfig(effectivePkg) ->
                gaming.perGameStore.load(effectivePkg)
            else -> null
        }
        val builtIn = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry.resolveBuiltInByPackage(effectivePkg)
        val isGenshin = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry.isGenshinVision(effectivePkg)
        val betaProfile = com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
            .readProfileForPackage(state.prefs.autoSkipBetaProfilesJson, effectivePkg)
        if (state.prefs.autoSkipVisionPacksRev != cachedPacksRev) {
            cachedVisionPacks = com.noir.lynx.feature.hud.autoskip.VisionPackStore.listInstalled(context)
            cachedPacksRev = state.prefs.autoSkipVisionPacksRev
        }
        val activeVisionPack = if (isGenshin) null else cachedVisionPacks.firstOrNull { inst ->
            inst.pack.packages.any { it.equals(effectivePkg, ignoreCase = true) }
        }
        val packPackages = cachedVisionPacks.flatMap { it.pack.packages }.toSet()
        val defaultEnabled = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
            .defaultEnabledWhenUnset(effectivePkg, state.prefs.autoSkipCustomPackages)
        val enabledForPkg = state.prefs.autoSkipEnabled && (gameCfg?.autoSkipEnabled ?: defaultEnabled)
        skipRunner.syncState(
            pkg = state.pkg,
            isHudOpen = state.open,
            width = state.width,
            height = state.height,
            enabled = enabledForPkg && !gaming.magic.running.value && !forceDisabled,
            speedMs = gameCfg?.autoSkipSpeedMs ?: (if (isGenshin) state.prefs.autoSkipSpeedMs else builtIn?.defaultSpeedMs ?: state.prefs.autoSkipSpeedMs),
            targetChoiceBottom = state.prefs.autoSkipChoiceBottom,
            skipNarrationScreens = gameCfg?.autoSkipNarration ?: state.prefs.autoSkipNarration,
            hapticEnabled = state.prefs.autoSkipHaptic,
            manualTimeoutSec = if (isGenshin) {
                gameCfg?.autoSkipManualTimeoutSec ?: state.prefs.autoSkipManualTimeoutSec
            } else {
                betaProfile.manualTimeoutSec
            },
            customPackages = state.prefs.autoSkipCustomPackages,
            choiceRank = gameCfg?.autoSkipChoiceRank ?: state.prefs.autoSkipChoiceRank,
            autoPickupEnabled = isGenshin && (gameCfg?.autoPickupEnabled ?: state.prefs.autoPickupEnabled),
            autoPickupCollectAll = gameCfg?.autoPickupCollectAll ?: state.prefs.autoPickupCollectAll,
            autoPickupTouchYield = gameCfg?.autoPickupTouchYield ?: state.prefs.autoPickupTouchYield,
            autoPickupPauseWithOverlay = gameCfg?.autoPickupPauseWithOverlay ?: state.prefs.autoPickupPauseWithOverlay,
            manualUseTwoPins = gameCfg?.autoSkipUseTwoPins ?: builtIn?.defaultTwoPins ?: true,
            manualPin1X = gameCfg?.autoSkipPin1X ?: builtIn?.defaultPin1X ?: 0.90f,
            manualPin1Y = gameCfg?.autoSkipPin1Y ?: builtIn?.defaultPin1Y ?: 0.13f,
            manualPin2X = gameCfg?.autoSkipPin2X ?: builtIn?.defaultPin2X ?: 0.50f,
            manualPin2Y = gameCfg?.autoSkipPin2Y ?: builtIn?.defaultPin2Y ?: 0.78f,
            manualTouchYield = if (isGenshin) (gameCfg?.autoSkipTouchYield ?: true) else betaProfile.touchYield,
            betaProfile = betaProfile,
            visionPack = activeVisionPack,
            packPackages = packPackages
        )
    }

    fun startBenchmark60s(targetPackage: String?) {
        if (mutableBenchmarkState.value.running) return
        benchmarkJob?.cancel()
        val prevResult = mutableBenchmarkState.value.result
        mutableBenchmarkState.value = HudBenchmarkState(running = true, countdown = 60, result = prevResult)
        val pkg = targetPackage?.ifBlank { null }
        val launched = scope.launch(context = Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val res = LynxRepository.runHardwareBenchmark(
                    durationSeconds = 60,
                    targetPackage = pkg,
                    onProgress = { remaining ->
                        if (benchmarkJob === coroutineContext[kotlinx.coroutines.Job]) {
                            mutableBenchmarkState.value = mutableBenchmarkState.value.copy(countdown = remaining)
                        }
                    }
                )
                com.noir.lynx.feature.benchmark.BenchmarkSessionManager.saveSession(context, res)
                if (benchmarkJob === coroutineContext[kotlinx.coroutines.Job]) {
                    mutableBenchmarkState.value = HudBenchmarkState(running = false, countdown = 60, result = res)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                if (benchmarkJob === coroutineContext[kotlinx.coroutines.Job]) {
                    mutableBenchmarkState.value = mutableBenchmarkState.value.copy(running = false, countdown = 60)
                }
                throw ce
            } catch (_: Throwable) {
                if (benchmarkJob === coroutineContext[kotlinx.coroutines.Job]) {
                    mutableBenchmarkState.value = mutableBenchmarkState.value.copy(running = false, countdown = 60)
                }
            } finally {
                if (benchmarkJob === coroutineContext[kotlinx.coroutines.Job]) {
                    benchmarkJob = null
                }
            }
        }
        benchmarkJob = launched
        launched.start()
    }

    fun cancelBenchmark() {
        benchmarkJob?.cancel()
        benchmarkJob = null
        mutableBenchmarkState.value = mutableBenchmarkState.value.copy(running = false, countdown = 60)
    }

    fun restoreDisplay() {
        benchmarkJob?.cancel()
        benchmarkJob = null
        gaming.close()
        skipRunner.stop()
        displaySession.restore()
        mutable.value = mutable.value.copy(requestedHz = null)
    }

    fun restoreDisplaySessionOnly() {
        scope.launch(Dispatchers.IO) {
            displaySession.restore()
            mutable.value = mutable.value.copy(requestedHz = null)
        }
    }

    private var lastBoostRamTime = 0L

    fun boostRam(foregroundPkg: String? = null) {
        if (mutable.value.busy) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastBoostRamTime > 0 && now - lastBoostRamTime < 15_000L) {
            // Smart protection: RAM already optimal, prevent I/O kernel churn
            val mem = readHudMeminfo()
            val availGb = String.format(Locale.US, "%.1f", mem.availableKb / 1024.0 / 1024.0)
            val cooldownRem = ((15_000L - (now - lastBoostRamTime)) / 1000).toInt().coerceAtLeast(1)
            val detail = AppLocale.getString(context, R.string.hud_clean_ram_optimal, availGb) + " · Cooldown ${cooldownRem}s"
            mutable.value = HudActionState(
                busy = false,
                message = R.string.hud_boost_ram,
                detailMessage = detail,
                actionType = "ram"
            )
            val generation = ++actionGeneration
            scope.launch {
                delay(2000)
                if (generation == actionGeneration && !mutable.value.busy) {
                    mutable.value = HudActionState()
                }
            }
            return
        }
        lastBoostRamTime = now
        val generation = ++actionGeneration
        mutable.value = HudActionState(busy = true, message = R.string.hud_pending, actionType = "ram")
        scope.launch(Dispatchers.IO) {
            val before = readHudMeminfo()
            val path = File(context.applicationInfo.nativeLibraryDir, "liblynxhud.so").absolutePath
            val qPath = com.noir.lynx.core.shell.ShellEscape.quote(path)
            val targetPkg = foregroundPkg?.trim()?.ifBlank { null }
            val cleanCmd = if (targetPkg != null) {
                "$qPath memory clean ${com.noir.lynx.core.shell.ShellEscape.quote(targetPkg)}"
            } else {
                "$qPath memory clean"
            }
            Shell.cmd(cleanCmd).exec()
            delay(400)
            val after = readHudMeminfo()

            val freedKb = (after.availableKb - before.availableKb).coerceAtLeast(0L)
            val cachedDiff = (before.cachedKb - after.cachedKb).coerceAtLeast(0L)
            val effectiveKb = maxOf(freedKb, cachedDiff)
            val freedMb = (effectiveKb / 1024L).toInt()
            val availGb = String.format(Locale.US, "%.1f", after.availableKb / 1024.0 / 1024.0)

            val detail = if (freedMb > 0) {
                AppLocale.getString(context, R.string.hud_clean_ram_freed, freedMb, availGb)
            } else {
                AppLocale.getString(context, R.string.hud_clean_ram_optimal, availGb)
            }

            mutable.value = HudActionState(
                busy = false,
                message = R.string.hud_boost_ram,
                detailMessage = detail,
                actionType = "ram"
            )
            delay(2500)
            if (generation == actionGeneration && !mutable.value.busy) {
                mutable.value = HudActionState()
            }
        }
    }

    fun screenshot(hide: (Boolean) -> Unit, onCaptured: ((android.net.Uri) -> Unit)? = null) = perform(actionType = "capture") {
        withContext(Dispatchers.Main) { hide(true) }
        try {
            delay(180)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Lynx_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Screenshots")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@perform R.string.hud_failed
            var success = false
            try {
                val tempFile = File(context.cacheDir, "lynx_snap_${System.currentTimeMillis()}.png")
                val tempPath = tempFile.absolutePath
                val qTemp = com.noir.lynx.core.shell.ShellEscape.quote(tempPath)
                val res = Shell.cmd("screencap -p $qTemp && chmod 644 $qTemp").exec()
                if (res.isSuccess && tempFile.exists() && tempFile.length() > 1024L) {
                    resolver.openOutputStream(uri)?.use { output ->
                        tempFile.inputStream().use { input ->
                            input.copyTo(output)
                        }
                    }
                    tempFile.delete()
                    Shell.cmd("rm -f $qTemp").exec()
                    success = true
                    if (Build.VERSION.SDK_INT >= 29) {
                        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    }
                }
            } finally {
                if (!success) resolver.delete(uri, null, null)
            }
            if (success) {
                screenshotFlow.value = uri
                withContext(Dispatchers.Main) {
                    onCaptured?.invoke(uri)
                }
                R.string.hud_captured
            } else R.string.hud_failed
        } finally {
            withContext(Dispatchers.Main) { hide(false) }
        }
    }

    private fun perform(actionType: String? = null, action: suspend () -> Int) {
        if (mutable.value.busy) return
        val generation = ++actionGeneration
        mutable.value = mutable.value.copy(busy = true, message = R.string.hud_pending, actionType = actionType)
        scope.launch(Dispatchers.IO) {
            val message = runCatching { action() }.getOrDefault(R.string.hud_failed)
            mutable.value = mutable.value.copy(busy = false, message = message, actionType = actionType)
            delay(4000)
            if (generation == actionGeneration && !mutable.value.busy) mutable.value = HudActionState()
        }
    }

    companion object {
        internal fun isSystemOrLauncherPkg(pkg: String?): Boolean {
            if (pkg.isNullOrBlank() || pkg == "null") return true
            val lower = pkg.lowercase(Locale.ROOT)
            return lower == "com.noir.lynx" ||
                lower.startsWith("com.noir.lynx:") ||
                lower == "com.android.systemui" ||
                lower.contains("launcher") ||
                lower.contains("home")
        }

        internal fun parseDaemonStatusApp(jsonContent: String): String? {
            val rawApp = runCatching { JSONObject(jsonContent).optString("app", "") }.getOrNull().orEmpty()
            val candidate = rawApp.substringBefore(' ').trim()
            return candidate.takeIf { it.contains('.') && !isSystemOrLauncherPkg(it) }
        }

        internal fun buildHudOverridePayload(pkg: String, profile: String): String? {
            val cleanPkg = pkg.replace("'", "").replace("|", "").replace("\n", "").replace("\r", "").trim()
            val cleanProf = profile.trim().lowercase(Locale.ROOT)
            if (cleanPkg.isBlank() || cleanProf !in setOf("powersave", "balance", "performance", "extreme")) {
                return null
            }
            return "$cleanPkg|$cleanProf"
        }
    }
}
