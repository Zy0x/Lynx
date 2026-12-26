package com.noir.lynx.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.receiver.LynxProfileReceiver
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * LynxAppAutomationService — Per-App Profile Automation Daemon.
 */
class LynxAppAutomationService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var isWatcherRunning = false

    private lateinit var notificationHelper: LynxAutomationNotificationHelper
    private lateinit var foregroundDetector: LynxForegroundDetector

    private var baselineProfile = "balance"
    private var baselineRefreshRate: Int? = null
    private var baselineIsAutoRefreshRate: Boolean = true
    private var appliedGameHzOverride: Boolean = false
    private var appliedGameGpuOverride: Boolean = false
    private var appliedGameGpuBoostOverride: Boolean = false
    private var activeCustomPkg: String? = null
    private var activeCustomPid: Int? = null
    @Volatile
    private var sessionOverridePkg: String? = null
    @Volatile
    private var sessionOverrideProfile: String? = null
    private var autoStartedHud = false
    private var autoHudAttemptedPkg: String? = null
    private var previousHudMode: Int? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private suspend fun captureDisplayBaseline() {
        baselineIsAutoRefreshRate = LynxRepository.readIsAutoRefreshRate()
        baselineRefreshRate = LynxRepository.readDisplayRefreshRate()
    }

    private fun restoreSessionGpu() {
        val hadFreq = appliedGameGpuOverride
        val hadBoost = appliedGameGpuBoostOverride
        appliedGameGpuOverride = false
        appliedGameGpuBoostOverride = false
        if (!hadFreq && !hadBoost) return
        serviceScope.launch(Dispatchers.IO) {
            if (hadFreq) {
                LynxRepository.setGpuFreq(null, null)
            }
            if (hadBoost) {
                val baseBoost = when (baselineProfile.lowercase()) {
                    "extreme" -> 2
                    "performance" -> 2
                    "powersave" -> 0
                    else -> 1
                }
                LynxRepository.setGpuBoostLevel(baseBoost)
            }
        }
    }

    private fun restoreSessionDisplay() {
        val wasApplied = appliedGameHzOverride
        appliedGameHzOverride = false

        if (LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService)) {
            runCatching {
                val restoreIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                    action = LynxFloatingHudService.ACTION_RESTORE_DISPLAY
                }
                startService(restoreIntent)
            }.onFailure {
                Log.w(TAG, "Safe startService(RESTORE_DISPLAY) skipped: ${it.message}")
            }
        }

        val restoreHz = baselineRefreshRate ?: 120
        val restoreAuto = baselineIsAutoRefreshRate
        serviceScope.launch(Dispatchers.IO) {
            val shouldRestore = wasApplied || runCatching {
                com.topjohnwu.superuser.Shell.cmd("[ -e /dev/lynx_session_hz_override ]").exec().isSuccess
            }.getOrDefault(false)
            if (shouldRestore) {
                LynxRepository.setDisplayRefreshRate(restoreHz, isAuto = restoreAuto, persistConfig = false)
            }
        }
    }

    private fun restoreOrStopAutoHud() {
        autoHudAttemptedPkg = null
        val userPinned = runCatching {
            getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE).getBoolean("hud_user_enabled", false)
        }.getOrDefault(false)
        if (autoStartedHud || (!userPinned && LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService))) {
            try {
                val hudIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                    action = LynxFloatingHudService.ACTION_STOP
                    putExtra(LynxFloatingHudService.EXTRA_AUTO_TEMP_STOP, true)
                }
                startService(hudIntent)
                stopService(hudIntent)
            } catch (_: Exception) {}
            autoStartedHud = false
            previousHudMode = null
        } else if (previousHudMode != null) {
            try {
                val hudIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                    action = LynxFloatingHudService.ACTION_SET_MODE
                    putExtra(LynxFloatingHudService.EXTRA_MODE, previousHudMode ?: 0)
                }
                startService(hudIntent)
            } catch (_: Exception) {}
            previousHudMode = null
        }
    }
    private var cooldownJob: Job? = null
    private var rulesCache: List<AppProfileRule> = emptyList()
    private var graphicsRulesCache: List<com.noir.lynx.data.PerAppGraphicsRule> = emptyList()

    private var isScreenOn = true
    private val screenOnFlow = MutableStateFlow(true)
    private val isLowRamTier by lazy {
        com.noir.lynx.feature.hud.overlay.HudMemoryPolicy.isLowRamDevice()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                AppLocale.ACTION_LOCALE_CHANGED -> {
                    if (::notificationHelper.isInitialized) {
                        notificationHelper.createNotificationChannel()
                        val target = (sessionOverrideProfile ?: baselineProfile).ifBlank { "balance" }
                        val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                        notificationHelper.updateNotification(
                            notificationHelper.formatModeTitle(target),
                            notificationHelper.getStandbySubtitle(target, pct, tempC),
                            target
                        )
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    screenOnFlow.value = false
                    cooldownJob?.cancel()
                    cooldownJob = null
                    if (activeCustomPkg != null) {
                        restoreOrStopAutoHud()
                        restoreSessionDisplay()
                        restoreSessionGpu()
                        activeCustomPkg = null
                        activeCustomPid = null
                        val base = if (baselineProfile.isBlank() || baselineProfile == "dormant") "balance" else baselineProfile
                        serviceScope.launch(Dispatchers.IO) {
                            if (!isNativeDaemonHandlingProfiles()) {
                                LynxRepository.setProfile(base, caller = "watcher")
                            }
                        }
                    } else if (LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService)) {
                        val userPinned = runCatching {
                            getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE).getBoolean("hud_user_enabled", false)
                        }.getOrDefault(false)
                        if (!userPinned) {
                            runCatching {
                                val hudIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                                    action = LynxFloatingHudService.ACTION_STOP
                                    putExtra(LynxFloatingHudService.EXTRA_AUTO_TEMP_STOP, true)
                                }
                                startService(hudIntent)
                            }
                        }
                    }
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            // Native lynxd already re-evaluates charging on screen transitions.
                            // Re-applying from the app here re-handshakes the charger (bypass/full-bypass
                            // toggle + full hyper re-init), which drops current every time the phone is locked.
                            if (!isNativeDaemonHandlingProfiles()) {
                                LynxRepository.applySavedChargingConfig()
                            }
                        } catch (_: Exception) {}
                    }
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    screenOnFlow.value = true
                    serviceScope.launch(Dispatchers.IO) {
                        val base = if (baselineProfile.isBlank() || baselineProfile == "dormant") "balance" else baselineProfile
                        val nativeAlive = isNativeDaemonHandlingProfiles()
                        try {
                            // Same as SCREEN_OFF: avoid re-handshaking the charger on every unlock.
                            if (!nativeAlive) {
                                LynxRepository.applySavedChargingConfig()
                            }
                        } catch (_: Exception) {}
                        if (!nativeAlive) {
                            triggerWakeupBoost()
                        }
                        val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                        withContext(Dispatchers.Main) {
                            notificationHelper.updateNotification(
                                notificationHelper.formatModeTitle(base),
                                notificationHelper.getStandbySubtitle(base, pct, tempC),
                                base
                            )
                        }
                    }
                }
            }
        }
    }

    @Volatile
    private var lastWakeupBoostMs = 0L

    private fun triggerWakeupBoost() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastWakeupBoostMs < 4000L) return
        lastWakeupBoostMs = now
        try {
            val lynxdPath = LynxRepository.getLynxdPath()
            Shell.cmd("'$lynxdPath' system wakeup-boost 1500 2>/dev/null || (echo 1 > /proc/sys/kernel/sched_boost 2>/dev/null; echo 0-7 > /dev/cpuset/top-app/cpus 2>/dev/null; sleep 1; echo 0 > /proc/sys/kernel/sched_boost 2>/dev/null) &").submit()
        } catch (_: Exception) {}
    }

    private var lastPowerConnectedTime = 0L

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    val now = System.currentTimeMillis()
                    if (now - lastPowerConnectedTime < 3000L) return
                    lastPowerConnectedTime = now
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            if (isNativeDaemonHandlingProfiles()) {
                                return@launch
                            }
                            LynxMemoryShield.checkAndProtectMemory()

                            // Enforce fluid compositor latching during charging only when standalone (no lynxd)
                            Shell.cmd("setprop debug.sf.latch_unsignaled 0; setprop debug.sf.disable_backpressure 0; resetprop -d debug.hwui.render_thread 2>/dev/null; resetprop -d debug.hwui.use_buffer_age 2>/dev/null; setprop debug.sf.disable_client_composition_cache 0; setprop debug.hwui.target_cpu_time_percent 70").submit()

                            val state = LynxRepository.readState().charging
                            if (state.extremeChargingEnabled || state.bypassEnabled) {
                                LynxRepository.applySavedChargingConfig()
                            }
                        } catch (_: Exception) {}
                    }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            if (!isNativeDaemonHandlingProfiles()) {
                                LynxRepository.applySavedChargingConfig()
                            }
                        } catch (_: Exception) {}
                    }
                }
            }
        }
    }

    private val hudOverrideReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_HUD_SESSION_OVERRIDE) return
            val pkg = intent.getStringExtra("package").orEmpty().trim()
            val prof = intent.getStringExtra("profile").orEmpty().trim()
            onHudSessionOverrideInternal(pkg, prof)
        }
    }

    companion object {
        @Volatile
        var currentInstance: LynxAppAutomationService? = null
            private set

        var isRunning: Boolean = false
            private set

        const val ACTION_START = "com.noir.lynx.service.START_AUTOMATION"
        const val ACTION_STOP = "com.noir.lynx.service.STOP_AUTOMATION"
        const val ACTION_RELOAD_RULES = "com.noir.lynx.service.RELOAD_RULES"
        const val ACTION_UPDATE_BASELINE = "com.noir.lynx.service.UPDATE_BASELINE"
        const val ACTION_HUD_SESSION_OVERRIDE = "com.noir.lynx.service.HUD_SESSION_OVERRIDE"
        private const val NOTIF_ID = 8802
        private const val TAG = "LynxAppAutomation"

        @Volatile
        var cachedBaseline: String = "balance"

        fun updateBaselineProfile(context: Context, profile: String) {
            cachedBaseline = profile
            LynxRepository.cachedBaselineProfile = profile
            val inst = currentInstance
            if (inst != null) {
                inst.onManualProfileChanged(profile)
            } else if (isRunning) {
                try {
                    val intent = Intent(context, LynxAppAutomationService::class.java).apply {
                        action = ACTION_UPDATE_BASELINE
                        putExtra("baseline", profile)
                    }
                    context.startService(intent)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to update baseline profile: ${e.message}")
                }
            }
        }

        fun notifyProfileChanged(profile: String, isManual: Boolean = true) {
            if (isManual && profile.isNotBlank() && !profile.equals("dormant", ignoreCase = true)) {
                cachedBaseline = profile
                LynxRepository.cachedBaselineProfile = profile
            }
            currentInstance?.onProfileChangedLive(profile, isManual)
        }

        fun reloadRules() {
            currentInstance?.reloadRulesInternal()
        }

        fun onGameProfileOverridden(pkg: String, newProfile: String) {
            currentInstance?.onGameProfileOverriddenInternal(pkg, newProfile)
        }

        fun notifyHudSessionOverride(context: Context, pkg: String, newProfile: String) {
            currentInstance?.onHudSessionOverrideInternal(pkg, newProfile)
            runCatching {
                val intent = Intent(ACTION_HUD_SESSION_OVERRIDE).apply {
                    setPackage(context.packageName)
                    putExtra("package", pkg)
                    putExtra("profile", newProfile)
                }
                context.sendBroadcast(intent)
            }
        }

        val activeGamePackage: String?
            get() = currentInstance?.activeCustomPkg

        val activeGameName: String?
            get() = currentInstance?.let { inst ->
                val pkg = inst.activeCustomPkg ?: return@let null
                inst.rulesCache.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.appName ?: pkg
            }

        val currentBaseline: String
            get() {
                val inst = currentInstance?.baselineProfile
                if (!inst.isNullOrBlank() && inst != "dormant" && inst != "auto") return inst
                return cachedBaseline
            }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        currentInstance = this
        notificationHelper = LynxAutomationNotificationHelper(this)
        foregroundDetector = LynxForegroundDetector(this)

        notificationHelper.createNotificationChannel()

        // 1. Zero-IO static notification satisfying Android strict FGS contract
        startForeground(
            NOTIF_ID,
            notificationHelper.buildNotification(
                notificationHelper.formatModeTitle("balance"),
                "Otomasi Siaga • Lynx Deity",
                "balance"
            )
        )
        isRunning = true

        // 2. Kill any rogue shell watcher to guarantee mutual exclusion & apply VM parameters
        serviceScope.launch(Dispatchers.IO) {
            val state = runCatching { LynxRepository.readState() }.getOrNull()
            val rawProfile = state?.activeProfile.orEmpty()
            try {
                Shell.cmd("pkill -f lynx_watcher.sh 2>/dev/null").exec()
                if (!isNativeDaemonHandlingProfiles()) {
                    LynxMemoryShield.applyOptimalVmParameters()
                }
                com.noir.lynx.safety.CpuCeilingAndVmGuard.reconcileIfNeeded(
                    activeProfile = if (rawProfile.isNotBlank()) rawProfile else "balance",
                    lockedPolicyIds = LynxRepository.lockedClusterBounds.keys.toSet(),
                    desiredMglruEnabled = state?.memory?.mglruEnabled ?: true,
                    force = true,
                )
            } catch (_: Exception) {}

            val initialProfile = LynxRepository.readBaselineProfile().ifBlank {
                rawProfile
            }.ifBlank { "balance" }
            val safeProfile = if (initialProfile.isBlank() || initialProfile == "dormant") "balance" else initialProfile
            baselineProfile = safeProfile
            cachedBaseline = safeProfile
            LynxRepository.cachedBaselineProfile = safeProfile
            val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
            withContext(Dispatchers.Main) {
                notificationHelper.updateNotification(
                    notificationHelper.formatModeTitle(safeProfile),
                    notificationHelper.getStandbySubtitle(safeProfile, pct, tempC),
                    safeProfile
                )
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AppLocale.ACTION_LOCALE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }

        val pFilter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(powerReceiver, pFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(powerReceiver, pFilter)
        }

        val hudFilter = IntentFilter(ACTION_HUD_SESSION_OVERRIDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(hudOverrideReceiver, hudFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(hudOverrideReceiver, hudFilter)
        }

        // Persistent Charging Guardian: Guarantees high-power charging holds when native lynxd daemon is unavailable
        serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    if (!isNativeDaemonHandlingProfiles()) {
                        val chg = LynxRepository.readState().charging
                        if (chg.chargingMode == "hyper" || chg.extremeChargingEnabled) {
                            LynxRepository.chargingRepository.reapplyExtremeChargingLock()
                        }
                    }
                } catch (_: Exception) {}
                delay(15000L)
            }
        }

        startWatcher()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD_RULES -> {
                reloadRulesInternal()
            }
            ACTION_UPDATE_BASELINE -> {
                val newBase = intent.getStringExtra("baseline") ?: "balance"
                onManualProfileChanged(newBase)
            }
            ACTION_HUD_SESSION_OVERRIDE -> {
                val pkg = intent.getStringExtra("package").orEmpty().trim()
                val prof = intent.getStringExtra("profile").orEmpty().trim()
                onHudSessionOverrideInternal(pkg, prof)
            }
        }
        return START_STICKY
    }

    fun onManualProfileChanged(profile: String) {
        val safeProfile = if (profile.isBlank() || profile == "dormant") "balance" else profile
        baselineProfile = safeProfile
        if (activeCustomPkg == null) {
            val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
            notificationHelper.updateNotification(
                notificationHelper.formatModeTitle(safeProfile),
                notificationHelper.getStandbySubtitle(safeProfile, pct, tempC),
                safeProfile
            )
        }
    }

    fun onProfileChangedLive(profile: String, isManual: Boolean) {
        if (isManual) {
            onManualProfileChanged(profile)
        } else {
            val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
            val tele = notificationHelper.formatTelemetry(pct, tempC)
            val title = notificationHelper.formatModeTitle(profile)
            val sub = if (activeCustomPkg != null) {
                val rule = rulesCache.firstOrNull { it.packageName.equals(activeCustomPkg, ignoreCase = true) }
                val appName = rule?.appName ?: activeCustomPkg ?: AppLocale.getString(this@LynxAppAutomationService, R.string.automation_game_active)
                val hzStr = rule?.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
                val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
                "$appName$hzStr • Kembali ke $baseName$tele"
            } else {
                notificationHelper.getStandbySubtitle(baselineProfile, pct, tempC)
            }
            notificationHelper.updateNotification(title, sub, profile)
        }
    }

    fun reloadRulesInternal() {
        serviceScope.launch(Dispatchers.IO) {
            rulesCache = LynxRepository.readAppProfileRules()
            graphicsRulesCache = LynxRepository.readPerAppGraphicsRules(this@LynxAppAutomationService)
            autoHudAttemptedPkg = null
            Log.i(TAG, "Rules reloaded live: ${rulesCache.size} app rules, ${graphicsRulesCache.size} gfx rules")
        }
    }

    fun onGameProfileOverriddenInternal(pkg: String, newProfile: String) {
        serviceScope.launch(Dispatchers.IO) {
            activeCustomPkg = pkg
            val existing = rulesCache.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
            val updatedRule = if (existing != null) {
                existing.copy(targetProfile = newProfile, enabled = true)
            } else {
                val appLabel = try {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) { pkg }
                AppProfileRule(
                    packageName = pkg,
                    appName = appLabel,
                    targetProfile = newProfile,
                    enabled = true,
                    isGame = true
                )
            }
            rulesCache = rulesCache.filter { !it.packageName.equals(pkg, ignoreCase = true) } + updatedRule

            // Save to persistent app rules JSON
            LynxRepository.saveAppProfileRule(updatedRule)

            // Update live notification
            val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
            val tele = notificationHelper.formatTelemetry(pct, tempC)
            val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
            val hzStr = updatedRule.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
            withContext(Dispatchers.Main) {
                notificationHelper.updateNotification(
                    notificationHelper.formatModeTitle(newProfile),
                    "${updatedRule.appName}$hzStr • Kembali ke $baseName$tele",
                    newProfile
                )
            }
        }
    }

    fun onHudSessionOverrideInternal(pkg: String, newProfile: String) {
        serviceScope.launch(Dispatchers.IO) {
            if (pkg.isBlank() || newProfile.isBlank() || newProfile.equals("auto", ignoreCase = true)) {
                val clearedPkg = sessionOverridePkg
                sessionOverridePkg = null
                sessionOverrideProfile = null
                val currentPkg = activeCustomPkg
                if (!currentPkg.isNullOrBlank()) {
                    val existing = rulesCache.firstOrNull { it.packageName.equals(currentPkg, ignoreCase = true) }
                    val restored = existing?.targetProfile ?: baselineProfile
                    if (!isNativeDaemonHandlingProfiles()) {
                        LynxRepository.setProfile(restored, caller = "watcher")
                        if (clearedPkg != null) {
                            triggerProfileFeedback(restored, existing?.appName ?: currentPkg)
                        }
                    }
                    val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                    val tele = notificationHelper.formatTelemetry(pct, tempC)
                    val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
                    val hzStr = existing?.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
                    withContext(Dispatchers.Main) {
                        notificationHelper.updateNotification(
                            notificationHelper.formatModeTitle(restored),
                            "${existing?.appName ?: currentPkg}$hzStr • Kembali ke $baseName$tele",
                            restored
                        )
                    }
                }
                return@launch
            }

            sessionOverridePkg = pkg
            sessionOverrideProfile = newProfile
            activeCustomPkg = pkg
            cooldownJob?.cancel()
            cooldownJob = null

            val existing = rulesCache.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
            val appLabel = existing?.appName ?: runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
            val tele = notificationHelper.formatTelemetry(pct, tempC)
            val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
            val hzStr = existing?.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
            withContext(Dispatchers.Main) {
                notificationHelper.updateNotification(
                    notificationHelper.formatModeTitle(newProfile),
                    "$appLabel$hzStr • Kembali ke $baseName$tele",
                    newProfile
                )
            }
        }
    }

    private fun startWatcher() {
        if (isWatcherRunning) return
        isWatcherRunning = true
        Log.i(TAG, "Starting foreground app watcher loop (Zero-Dumpsys / Procfs-Only)...")

        serviceScope.launch {
            rulesCache = LynxRepository.readAppProfileRules()
            graphicsRulesCache = LynxRepository.readPerAppGraphicsRules(this@LynxAppAutomationService)
            val current = LynxRepository.readBaselineProfile().ifBlank {
                LynxRepository.readState().activeProfile
            }
            baselineProfile = if (current.isBlank() || current == "dormant") "balance" else current
            captureDisplayBaseline()

            while (isActive) {
                if (!isScreenOn) {
                    screenOnFlow.first { it }
                    continue
                }

                val nativeAlive = runCatching { isNativeDaemonHandlingProfiles() }.getOrDefault(false)
                try {
                    val appInfo = foregroundDetector.queryTopResumedPackage()
                    if (appInfo != null && appInfo.packageName.isNotBlank()) {
                        handleForegroundPackage(appInfo.packageName, appInfo.pid)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Watcher cycle error: ${e.message}")
                }

                // Yield Kotlin watcher cadence (3500ms) when native lynxd already owns profile automation outside games
                val pollDelayMs = if (nativeAlive && activeCustomPkg == null) 3500L else 1200L
                delay(pollDelayMs)
            }
        }

        // Live Telemetry Ticker & Memory Shield Check (60s standby / 30s active custom session, zero wake when Screen OFF)
        serviceScope.launch {
            while (isActive) {
                if (!isScreenOn) {
                    screenOnFlow.first { it }
                    continue
                }
                val intervalMs = if (activeCustomPkg != null) 30_000L else 60_000L
                delay(intervalMs)
                if (!isScreenOn) continue
                try {
                    if (!isNativeDaemonHandlingProfiles()) {
                        LynxMemoryShield.checkAndProtectMemory()
                    }
                    if (com.noir.lynx.safety.CpuCeilingAndVmGuard.canReconcileNow()) {
                        val activeProf = if (activeCustomPkg != null) {
                            val rule = rulesCache.firstOrNull { it.packageName.equals(activeCustomPkg, ignoreCase = true) }
                            val overrideProf = if (sessionOverridePkg.equals(activeCustomPkg, ignoreCase = true)) {
                                sessionOverrideProfile?.takeIf { it.isNotBlank() }
                            } else null
                            overrideProf ?: rule?.targetProfile ?: baselineProfile
                        } else {
                            baselineProfile
                        }
                        val desiredMglru = runCatching { LynxRepository.readState().memory.mglruEnabled }.getOrDefault(true)
                        com.noir.lynx.safety.CpuCeilingAndVmGuard.reconcileIfNeeded(
                            activeProfile = activeProf,
                            lockedPolicyIds = LynxRepository.lockedClusterBounds.keys.toSet(),
                            desiredMglruEnabled = desiredMglru,
                        )
                    }

                    val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                    val tele = notificationHelper.formatTelemetry(pct, tempC)
                    if (activeCustomPkg != null) {
                        val rule = rulesCache.firstOrNull { it.packageName.equals(activeCustomPkg, ignoreCase = true) }
                        val overrideProf = if (sessionOverridePkg.equals(activeCustomPkg, ignoreCase = true)) {
                            sessionOverrideProfile?.takeIf { it.isNotBlank() }
                        } else null
                        val activeProfile = overrideProf ?: rule?.targetProfile ?: baselineProfile
                        val appName = rule?.appName ?: activeCustomPkg ?: AppLocale.getString(this@LynxAppAutomationService, R.string.automation_game_active)
                        val hzInfo = rule?.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
                        val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
                        notificationHelper.updateNotification(
                            notificationHelper.formatModeTitle(activeProfile),
                            "$appName$hzInfo • Kembali ke $baseName$tele",
                            activeProfile,
                            isStandbyTelemetryTick = false,
                        )
                    } else {
                        notificationHelper.updateNotification(
                            notificationHelper.formatModeTitle(baselineProfile),
                            notificationHelper.getStandbySubtitle(baselineProfile, pct, tempC),
                            baselineProfile,
                            isStandbyTelemetryTick = true,
                        )
                    }
                } catch (_: Exception) {}
            }
        }

        // Lightweight 60s-300s charging bypass integrity watchdog (yields 300s when native lynxd handles charging)
        serviceScope.launch {
            while (isActive) {
                val nativeAlive = runCatching { isNativeDaemonHandlingProfiles() }.getOrDefault(false)
                delay(if (nativeAlive) 300_000L else 60_000L)
                if (!isScreenOn) continue
                try {
                    if (!isNativeDaemonHandlingProfiles()) {
                        val state = LynxRepository.readState().charging
                        if (state.extremeChargingEnabled || state.bypassEnabled || state.maxBatteryPercent in 50..99) {
                            val stat = Shell.cmd("cat /sys/class/power_supply/battery/status 2>/dev/null").exec().out.firstOrNull()?.trim()
                            if (stat.equals("Charging", ignoreCase = true) || stat.equals("Not charging", ignoreCase = true)) {
                                LynxRepository.applySavedChargingConfig()
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    @Volatile
    private var lastDaemonCheckMs: Long = 0L

    @Volatile
    private var lastDaemonAlive: Boolean = false

    private suspend fun isNativeDaemonHandlingProfiles(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastDaemonCheckMs in 0..3999L) {
            return lastDaemonAlive
        }
        val alive = withContext(Dispatchers.IO) {
            Shell.cmd("pgrep -f '[l]ynxd daemon run'").exec().isSuccess
        }
        lastDaemonAlive = alive
        lastDaemonCheckMs = now
        return alive
    }

    private fun isTransientSystemOverlay(pkg: String): Boolean {
        val base = pkg.substringBefore(':').trim().lowercase()
        return base == "com.android.systemui" ||
            base.startsWith("com.android.systemui.") ||
            base == "com.android.permissioncontroller" ||
            base == "com.google.android.permissioncontroller" ||
            base == "com.android.packageinstaller" ||
            base == "com.google.android.packageinstaller" ||
            base == "com.android.intentresolver" ||
            base == "com.android.vpndialogs" ||
            base == "com.android.captiveportallogin" ||
            base == "com.google.android.captiveportallogin"
    }

    private fun safeStartService(intent: Intent, foreground: Boolean = false) {
        try {
            if (foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Background service start blocked (${intent.action}): ${e.message}")
        } catch (e: SecurityException) {
            Log.w(TAG, "Service start denied (${intent.action}): ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "Service start failed (${intent.action}): ${e.message}")
        }
    }

    private suspend fun restoreOverridesBeforeSwitch(
        keepAutoHud: Boolean,
        keepHz: Boolean,
        keepGpuFreq: Boolean,
        keepGpuBoost: Boolean
    ) {
        if (!keepAutoHud) {
            restoreOrStopAutoHud()
        } else {
            autoHudAttemptedPkg = null
        }
        if (!keepHz && appliedGameHzOverride) {
            appliedGameHzOverride = false
            if (LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService)) {
                safeStartService(
                    Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                        action = LynxFloatingHudService.ACTION_RESTORE_DISPLAY
                    }
                )
            }
            val restoreHz = baselineRefreshRate ?: 120
            LynxRepository.setDisplayRefreshRate(restoreHz, isAuto = baselineIsAutoRefreshRate, persistConfig = false)
        }
        if (!keepGpuFreq && appliedGameGpuOverride) {
            appliedGameGpuOverride = false
            LynxRepository.setGpuFreq(null, null)
        }
        if (!keepGpuBoost && appliedGameGpuBoostOverride) {
            appliedGameGpuBoostOverride = false
            val baseBoost = when (baselineProfile.lowercase()) {
                "extreme", "performance" -> 2
                "powersave" -> 0
                else -> 1
            }
            LynxRepository.setGpuBoostLevel(baseBoost)
        }
    }

    private suspend fun handleForegroundPackage(pkg: String, pid: Int?) {
        // Ignore transient SystemUI / permission / resolver overlays so game session never tears down
        if (isTransientSystemOverlay(pkg)) {
            return
        }
        if (pkg == packageName || pkg.startsWith("$packageName:") || com.noir.lynx.LynxApp.isAppForeground) {
            // Opening Lynx Companion stands down automation WITHOUT killing an active living game session
            val livingGame = activeCustomPkg?.let { foregroundDetector.isTargetAppAlive(it, activeCustomPid) } == true
            if (activeCustomPkg != null && !livingGame) {
                cooldownJob?.cancel()
                cooldownJob = null
                val restoreTarget = baselineProfile.ifBlank { "balance" }
                activeCustomPkg = null
                activeCustomPid = null
                sessionOverridePkg = null
                sessionOverrideProfile = null
                restoreOrStopAutoHud()
                restoreSessionDisplay()
                restoreSessionGpu()
                if (!isNativeDaemonHandlingProfiles() && restoreTarget != "dormant") {
                    serviceScope.launch(Dispatchers.IO) {
                        Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                        LynxRepository.setProfile(restoreTarget, caller = "watcher")
                    }
                }
            }
            return
        }

        com.noir.lynx.safety.LynxMediaSafeguardManager.onForegroundChanged(this@LynxAppAutomationService, pkg)

        if (rulesCache.isEmpty()) {
            rulesCache = LynxRepository.readAppProfileRules()
        }

        var matchingRule = rulesCache.firstOrNull { it.enabled && it.packageName.equals(pkg, ignoreCase = true) }
        val matchingGfxRule = graphicsRulesCache.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) && it.targetRefreshRate > 0 }
        if (matchingRule != null && matchingGfxRule != null && (matchingRule.targetRefreshRate ?: 0) <= 0) {
            matchingRule = matchingRule.copy(targetRefreshRate = matchingGfxRule.targetRefreshRate)
        }

        if (matchingRule == null && !foregroundDetector.isHomeLauncher(pkg)) {
            val catProfile = foregroundDetector.resolveAppCategoryProfile(pkg)
            if (catProfile != "balance") {
                val appLabel = try {
                    val appInfo = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) { pkg }
                val targetHz = matchingGfxRule?.targetRefreshRate ?: if (catProfile == "powersave") 60 else null
                matchingRule = AppProfileRule(
                    packageName = pkg,
                    appName = appLabel,
                    targetProfile = catProfile,
                    targetRefreshRate = targetHz,
                    autoFloatingHud = (catProfile == "performance" || catProfile == "extreme"),
                    enabled = true
                )
            } else if (matchingGfxRule != null) {
                matchingRule = AppProfileRule(
                    packageName = pkg,
                    appName = matchingGfxRule.appName.ifBlank { pkg },
                    targetProfile = baselineProfile.ifBlank { "balance" },
                    targetRefreshRate = matchingGfxRule.targetRefreshRate,
                    autoFloatingHud = false,
                    enabled = true
                )
            }
        }

        val activeHudOverride = sessionOverrideProfile?.takeIf {
            it.isNotBlank() && sessionOverridePkg.equals(pkg, ignoreCase = true)
        }
        if (activeHudOverride != null) {
            if (matchingRule != null) {
                matchingRule = matchingRule.copy(targetProfile = activeHudOverride)
            } else {
                val appLabel = try {
                    val appInfo = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) { pkg }
                matchingRule = AppProfileRule(
                    packageName = pkg,
                    appName = appLabel,
                    targetProfile = activeHudOverride,
                    targetRefreshRate = matchingGfxRule?.targetRefreshRate,
                    autoFloatingHud = false,
                    enabled = true
                )
            }
        }

        if (matchingRule != null) {
            cooldownJob?.cancel()
            cooldownJob = null

            if (activeCustomPkg != pkg) {
                val prevPkg = activeCustomPkg
                val ruleMinGpu = matchingRule.gpuMinFreqKhz?.takeIf { it > 0 }?.toLong()
                val ruleMaxGpu = matchingRule.gpuMaxFreqKhz?.takeIf { it > 0 }?.toLong()
                val ruleGpuBoost = matchingRule.gpuBoostLevel?.takeIf { it in 0..3 }
                val nextHasHz = (matchingRule.targetRefreshRate ?: 0) > 0
                val nextHasGpuFreq = matchingRule.adaptiveAuthority > 0 && (ruleMinGpu != null || ruleMaxGpu != null)
                val nextHasGpuBoost = matchingRule.adaptiveAuthority > 0 && ruleGpuBoost != null

                if (prevPkg == null) {
                    val current = LynxRepository.readBaselineProfile().ifBlank {
                        LynxRepository.readState().activeProfile
                    }
                    baselineProfile = if (current.isBlank() || current == "dormant") "balance" else current
                    captureDisplayBaseline()
                } else {
                    // Cleanly tear down Game A overrides BEFORE applying Game B (prevents Game A -> B leak!)
                    if (!sessionOverridePkg.equals(pkg, ignoreCase = true)) {
                        sessionOverridePkg = null
                        sessionOverrideProfile = null
                        Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                    }
                    restoreOverridesBeforeSwitch(
                        keepAutoHud = matchingRule.autoFloatingHud,
                        keepHz = nextHasHz,
                        keepGpuFreq = nextHasGpuFreq,
                        keepGpuBoost = nextHasGpuBoost
                    )
                }
                activeCustomPkg = pkg
                activeCustomPid = pid
                val target = matchingRule.targetProfile
                Log.i(TAG, "App match detected: $pkg -> activating [$target]")

                if (matchingRule.autoFloatingHud) {
                    autoHudAttemptedPkg = pkg
                    if (!android.provider.Settings.canDrawOverlays(this@LynxAppAutomationService)) {
                        runCatching { LynxRepository.grantOverlayPermission() }
                    }
                    val isHudAlreadyRunning = LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService)
                    if (!isHudAlreadyRunning) {
                        autoStartedHud = true
                        previousHudMode = null
                        // Respect the user's base default configured mode (Sidebar vs Floating)
                        val hudIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                            action = LynxFloatingHudService.ACTION_START
                        }
                        safeStartService(hudIntent, foreground = true)
                    }
                }

                matchingRule.targetRefreshRate?.let { hz ->
                    if (hz > 0) {
                        appliedGameHzOverride = true
                        serviceScope.launch(Dispatchers.IO) {
                            LynxRepository.setDisplayRefreshRate(hz, isAuto = false, persistConfig = false)
                        }
                    }
                }

                // Honor optional per-app GPU clock & boost rules (restored cleanly on exit or Game A -> B switch).
                if (matchingRule.adaptiveAuthority > 0 && (ruleMinGpu != null || ruleMaxGpu != null || ruleGpuBoost != null)) {
                    if (ruleMinGpu != null || ruleMaxGpu != null) {
                        appliedGameGpuOverride = true
                    }
                    if (ruleGpuBoost != null) {
                        appliedGameGpuBoostOverride = true
                    }
                    serviceScope.launch(Dispatchers.IO) {
                        if (ruleMinGpu != null || ruleMaxGpu != null) {
                            LynxRepository.setGpuFreq(ruleMinGpu, ruleMaxGpu)
                        }
                        if (ruleGpuBoost != null) {
                            LynxRepository.setGpuBoostLevel(ruleGpuBoost)
                        }
                    }
                }

                // adaptiveAuthority == 0 means Telemetry Only (do not force profile switch for this app).
                if (matchingRule.adaptiveAuthority > 0 && !isNativeDaemonHandlingProfiles()) {
                    serviceScope.launch(Dispatchers.IO) {
                        LynxRepository.setProfile(target, caller = "watcher")
                    }
                    triggerProfileFeedback(target, matchingRule.appName)
                }

                val hzInfo = matchingRule.targetRefreshRate?.takeIf { it > 0 }?.let { " • ${it}Hz" } ?: ""
                val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                val tele = notificationHelper.formatTelemetry(pct, tempC)
                val baseName = notificationHelper.getProfileDisplayName(baselineProfile)
                notificationHelper.updateNotification(
                    notificationHelper.formatModeTitle(target),
                    "${matchingRule.appName}$hzInfo • Kembali ke $baseName$tele",
                    target
                )
            } else if (matchingRule.autoFloatingHud && autoHudAttemptedPkg != pkg) {
                autoHudAttemptedPkg = pkg
                try {
                    if (!android.provider.Settings.canDrawOverlays(this@LynxAppAutomationService)) {
                        LynxRepository.grantOverlayPermission()
                    }
                    if (!LynxFloatingHudService.isHudProcessAlive(this@LynxAppAutomationService)) {
                        autoStartedHud = true
                        previousHudMode = null
                        val hudIntent = Intent(this@LynxAppAutomationService, LynxFloatingHudService::class.java).apply {
                            action = LynxFloatingHudService.ACTION_START
                        }
                        safeStartService(hudIntent, foreground = true)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to late-activate HUD after rule reload: ${e.message}")
                }
            }
        } else {
            val targetPkg = activeCustomPkg
            val targetPid = activeCustomPid
            if (targetPkg != null) {
                val isAlive = foregroundDetector.isTargetAppAlive(targetPkg, targetPid)
                if (!isAlive) {
                    cooldownJob?.cancel()
                    cooldownJob = null
                    val restoreTarget = baselineProfile.ifBlank { "balance" }
                    Log.i(TAG, "Target app [$targetPkg] closed: immediate restoration to baseline [$restoreTarget]")

                    restoreOrStopAutoHud()
                    restoreSessionDisplay()
                    restoreSessionGpu()
                    val baseDisplayName = notificationHelper.getProfileDisplayName(restoreTarget)
                    if (!isNativeDaemonHandlingProfiles()) {
                        serviceScope.launch(Dispatchers.IO) {
                            Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                            if (restoreTarget != "dormant") {
                                LynxRepository.setProfile(restoreTarget, caller = "watcher")
                            }
                        }
                        triggerProfileFeedback(restoreTarget, "Kembali ke $baseDisplayName")
                    }
                    sessionOverridePkg = null
                    sessionOverrideProfile = null
                    activeCustomPkg = null
                    activeCustomPid = null
                    val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                    notificationHelper.updateNotification(
                        notificationHelper.formatModeTitle(restoreTarget),
                        notificationHelper.getStandbySubtitle(restoreTarget, pct, tempC),
                        restoreTarget
                    )
                } else if (cooldownJob == null || !cooldownJob!!.isActive) {
                    val cooldownMs = getBufferCooldownMs()
                    cooldownJob = serviceScope.launch {
                        var elapsed = 0L
                        val step = 1000L
                        while (elapsed < cooldownMs) {
                            delay(step)
                            elapsed += step
                            if (!foregroundDetector.isTargetAppAlive(targetPkg, targetPid)) {
                                break
                            }
                        }

                        val restoreTarget = baselineProfile.ifBlank { "balance" }
                        Log.i(TAG, "Cooldown finished (${elapsed}ms), restoring baseline [$restoreTarget]")

                        restoreOrStopAutoHud()
                        restoreSessionDisplay()
                        restoreSessionGpu()
                        val baseDisplayName = notificationHelper.getProfileDisplayName(restoreTarget)
                        if (!isNativeDaemonHandlingProfiles()) {
                            serviceScope.launch(Dispatchers.IO) {
                                Shell.cmd("rm -f /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                                if (restoreTarget != "dormant") {
                                    LynxRepository.setProfile(restoreTarget, caller = "watcher")
                                }
                            }
                            triggerProfileFeedback(restoreTarget, "Kembali ke $baseDisplayName")
                        }
                        sessionOverridePkg = null
                        sessionOverrideProfile = null
                        activeCustomPkg = null
                        activeCustomPid = null
                        val (pct, tempC) = notificationHelper.getLiveBatteryTelemetry()
                        notificationHelper.updateNotification(
                            notificationHelper.formatModeTitle(restoreTarget),
                            notificationHelper.getStandbySubtitle(restoreTarget, pct, tempC),
                            restoreTarget
                        )
                    }
                }
            }
        }
    }

    private fun getBufferCooldownMs(): Long {
        return try {
            val file = java.io.File("/data/adb/lynx/cooldown_duration")
            if (file.exists()) {
                val secs = file.readText().trim().toLongOrNull() ?: 30L
                if (secs == 0L) 86400000L else secs * 1000L
            } else {
                30000L
            }
        } catch (_: Exception) {
            30000L
        }
    }

    private fun triggerProfileFeedback(target: String, reason: String) {
        try {
            val prefs = getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
            val style = com.noir.lynx.data.ModeFeedbackCatalog.normalizeStyle(
                prefs.getString("mode_feedback_style", null)
                    ?: if (java.io.File("/data/adb/lynx/feedback_style").exists()) {
                        try { java.io.File("/data/adb/lynx/feedback_style").readText().trim() } catch (_: Exception) { "jewel_top" }
                    } else "jewel_top"
            )

            if (style == com.noir.lynx.data.ModeFeedbackCatalog.STYLE_DISABLED) {
                return
            }
            if (style == com.noir.lynx.data.ModeFeedbackCatalog.STYLE_STATUS_BAR) {
                showStatusBarNotification(this, target, reason)
                return
            }

            val feedbackIntent = Intent(LynxProfileReceiver.ACTION_PROFILE_CHANGED).apply {
                setPackage(packageName)
                putExtra("profile", target)
                putExtra("extra_profile", target)
                putExtra("reason", reason)
                putExtra("extra_reason", reason)
                putExtra("style", style)
            }
            sendBroadcast(feedbackIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to trigger profile feedback: ${e.message}")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.i(TAG, "onTaskRemoved: Ensuring native lynxd daemon continues autonomously")
        serviceScope.launch(Dispatchers.IO) {
            try {
                Shell.cmd("pkill -f lynx_watcher.sh 2>/dev/null").exec()
                LynxRepository.ensureDaemonRunning()
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (currentInstance === this) {
            currentInstance = null
        }
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {}
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Exception) {}
        try {
            unregisterReceiver(hudOverrideReceiver)
        } catch (_: Exception) {}
        isRunning = false
        isWatcherRunning = false
        serviceScope.cancel()
        Log.i(TAG, "LynxAppAutomationService stopped.")
    }
}
