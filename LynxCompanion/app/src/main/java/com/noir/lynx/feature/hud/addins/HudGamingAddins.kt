package com.noir.lynx.feature.hud.addins

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.util.DisplayMetrics
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.noir.lynx.feature.hud.combo.HudComboManager
import com.noir.lynx.feature.hud.touch.HudZoneTouchManager
import com.noir.lynx.feature.hud.network.HudNetworkStabilizer

/** One HUD-owned session in :hud. UI never owns hardware or notification listeners. */
class HudGamingAddins(val context: Context, private val scope: CoroutineScope) {
    companion object { @Volatile var current: HudGamingAddins? = null; private set }
    val prefs = context.getSharedPreferences("hud_gaming_addins", Context.MODE_PRIVATE)
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val mutableGlow = MutableStateFlow(
        if (sharedHudPrefs.contains("hud_glow_enabled")) sharedHudPrefs.getBoolean("hud_glow_enabled", true)
        else prefs.getBoolean("glow", true)
    )
    val glow = mutableGlow.asStateFlow()
    private val mutableColor = MutableStateFlow(
        if (sharedHudPrefs.contains("hud_glow_color")) sharedHudPrefs.getInt("hud_glow_color", 0).coerceIn(0, 5)
        else prefs.getInt("glow_color", 0).coerceIn(0, 5)
    )
    val color = mutableColor.asStateFlow()
    private val mutableCustomHex = MutableStateFlow(
        sharedHudPrefs.getString("hud_glow_custom_hex", "")?.trim().orEmpty()
    )
    val glowCustomHex = mutableCustomHex.asStateFlow()
    private val mutableGlowStyle = MutableStateFlow(
        sharedHudPrefs.getString("hud_glow_style", "sidebar")
            ?.takeIf { it in setOf("sidebar", "dual", "full", "notch") } ?: "sidebar"
    )
    val glowStyle = mutableGlowStyle.asStateFlow()
    private val mutableSidebarGlowPulse = MutableStateFlow<HudGlowPulseEvent?>(null)
    val sidebarGlowPulse = mutableSidebarGlowPulse.asStateFlow()
    @Volatile var sidebarHandleVisible: Boolean = false
    @Volatile private var lastGlowTriggeredMs: Long = 0L
    private val glowNonce = java.util.concurrent.atomic.AtomicLong(0L)
    private val mutableListenerConnected = MutableStateFlow(
        HudNotificationGlowService.connected.value ||
            HudNotificationGlowService.isNotificationListenerEnabled(context)
    )
    val listenerConnected = mutableListenerConnected.asStateFlow()
    private val mutableRoot = MutableStateFlow(false)
    val rootAvailable = mutableRoot.asStateFlow()
    fun setRootAvailable(available: Boolean) { mutableRoot.value = available }
    val focus = HudFocusSession(context)
    val touch = HudTouchSession(context)
    val bypass = HudBypassSession(context)
    val qos = HudGameQos(context)
    val recorder = HudScreenRecorder(context)
    private val recordingIndicator = HudRecordingIndicator(context, recorder::stop)
    val screenshotPreview = HudScreenshotPreview(context)
    private var hudExpanded = false
    val console = HudGameConsole(context)
    val startedAt = SystemClock.elapsedRealtime()
    private val mutableBatteryStart = MutableStateFlow<Int?>(null)
    val batteryStart = mutableBatteryStart.asStateFlow()
    fun acceptBattery(value: Int?) { if (mutableBatteryStart.value == null && value != null && value in 0..100) mutableBatteryStart.value = value }
    val perGameStore = com.noir.lynx.feature.hud.data.HudPerGameConfigStore(context)
    @Volatile var activeScopedPackage: String? = null
        private set
    var onScopeExitOrSwitch: ((prevPkg: String?, nextPkg: String?) -> Unit)? = null
    val magic = HudMagicBox(context, scope, prefs)
    val comboManager = HudComboManager(context, scope, prefs)
    val zoneTouch = HudZoneTouchManager(context, scope, prefs, perGameStore)
    private val wifiLockTracker = com.noir.lynx.feature.hud.network.WifiLockReasonTracker()
    private val wifiLockGuard = Any()
    private var wifiLock: WifiManager.WifiLock? = null
    private val mutableWifi = MutableStateFlow(false)
    val wifiBoost = mutableWifi.asStateFlow()
    private val mutableWifiLockReasons = MutableStateFlow<Set<String>>(emptySet())
    val wifiLockReasons = mutableWifiLockReasons.asStateFlow()
    val networkTurbo = HudNetworkStabilizer(
        context = context,
        scope = scope,
        prefs = prefs,
        perGameStore = perGameStore,
        onWifiLockReasonChanged = { reason, active -> updateWifiLockReason(reason, active) }
    )
    val glowOverlay = HudNotificationGlow(context)
    @Volatile var focused = false
    @Volatile var inGame = false
    @Volatile private var closed = false
    private var previousDimensions: Pair<Int, Int>? = null
    private val sessionMutex = kotlinx.coroutines.sync.Mutex()
    private val scopeGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val gamePkgCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var applistPerfCache: Set<String> = emptySet()
    @Volatile private var applistPerfCacheTsMs: Long = 0L
    var beforeMagicStart: () -> Unit = {}
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                magic.stop()
                recorder.stop()
                clearAllWifiLocks()
                glowOverlay.close()
                screenshotPreview.close()
                scope.launch(Dispatchers.IO) { qos.restore() }
            }
        }
    }
    private val notificationGlowReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PULSE -> {
                    val sourcePkg = intent.getStringExtra(HudNotificationGlowService.EXTRA_SOURCE_PACKAGE).orEmpty()
                    notificationArrived(sourcePkg)
                }
                HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PREVIEW -> {
                    val overrideCfg = if (intent.hasExtra(HudNotificationGlowService.EXTRA_GLOW_STYLE)) {
                        val fallback = readGlowConfig()
                        HudGlowConfig(
                            style = intent.getStringExtra(HudNotificationGlowService.EXTRA_GLOW_STYLE)
                                ?.takeIf { it in setOf("sidebar", "dual", "full", "notch") } ?: fallback.style,
                            pattern = intent.getStringExtra(HudNotificationGlowService.EXTRA_GLOW_PATTERN)
                                ?.takeIf { it in setOf("pulse", "double", "sweep") } ?: fallback.pattern,
                            colorIndex = intent.getIntExtra(HudNotificationGlowService.EXTRA_GLOW_COLOR_INDEX, fallback.colorIndex).coerceIn(0, 5),
                            customHex = intent.getStringExtra(HudNotificationGlowService.EXTRA_GLOW_CUSTOM_HEX)?.trim().orEmpty(),
                            thickness = intent.getIntExtra(HudNotificationGlowService.EXTRA_GLOW_THICKNESS, fallback.thickness).coerceIn(0, 2),
                            intensity = intent.getIntExtra(HudNotificationGlowService.EXTRA_GLOW_INTENSITY, fallback.intensity).coerceIn(0, 2),
                            duration = intent.getIntExtra(HudNotificationGlowService.EXTRA_GLOW_DURATION, fallback.duration).coerceIn(0, 2),
                            dockRight = intent.getBooleanExtra(HudNotificationGlowService.EXTRA_GLOW_DOCK_RIGHT, fallback.dockRight)
                        )
                    } else null
                    previewGlow(overrideCfg)
                }
                HudNotificationGlowService.ACTION_HUD_NOTIFICATION_LISTENER_STATE -> {
                    mutableListenerConnected.value = intent.getBooleanExtra(
                        HudNotificationGlowService.EXTRA_LISTENER_CONNECTED,
                        false
                    )
                }
            }
        }
    }

    private val sharedHudPrefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        when (key) {
            "hud_glow_enabled" -> {
                val enabled = sp.getBoolean("hud_glow_enabled", true)
                mutableGlow.value = enabled
                prefs.edit().putBoolean("glow", enabled).apply()
                if (!enabled) {
                    glowOverlay.close()
                    mutableSidebarGlowPulse.value = null
                }
            }
            "hud_glow_color" -> {
                val idx = sp.getInt("hud_glow_color", 0).coerceIn(0, 5)
                mutableColor.value = idx
                prefs.edit().putInt("glow_color", idx).apply()
            }
            "hud_glow_custom_hex" -> {
                mutableCustomHex.value = sp.getString("hud_glow_custom_hex", "")?.trim().orEmpty()
            }
            "hud_glow_style" -> {
                val valid = sp.getString("hud_glow_style", "sidebar")
                    ?.takeIf { it in setOf("sidebar", "dual", "full", "notch") } ?: "sidebar"
                mutableGlowStyle.value = valid
            }
        }
    }

    init {
        current = this
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedHudPrefListener)
        scope.launch { recorder.state.collect { recordingIndicator.update(it, !hudExpanded) } }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val glowFilter = IntentFilter().apply {
            addAction(HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PULSE)
            addAction(HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PREVIEW)
            addAction(HudNotificationGlowService.ACTION_HUD_NOTIFICATION_LISTENER_STATE)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(notificationGlowReceiver, glowFilter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(notificationGlowReceiver, glowFilter)
    }

    fun readGlowConfig(): HudGlowConfig = HudGlowConfig(
        style = sharedHudPrefs.getString("hud_glow_style", "sidebar")
            ?.takeIf { it in setOf("sidebar", "dual", "full", "notch") } ?: "sidebar",
        pattern = sharedHudPrefs.getString("hud_glow_pattern", "pulse")
            ?.takeIf { it in setOf("pulse", "double", "sweep") } ?: "pulse",
        colorIndex = (if (sharedHudPrefs.contains("hud_glow_color")) sharedHudPrefs.getInt("hud_glow_color", 0)
            else color.value).coerceIn(0, 5),
        customHex = sharedHudPrefs.getString("hud_glow_custom_hex", "")?.trim().orEmpty(),
        thickness = sharedHudPrefs.getInt("hud_glow_thickness", 1).coerceIn(0, 2),
        intensity = sharedHudPrefs.getInt("hud_glow_intensity", 1).coerceIn(0, 2),
        duration = sharedHudPrefs.getInt("hud_glow_duration", 1).coerceIn(0, 2),
        dockRight = sharedHudPrefs.getBoolean("hud_dock_right", false)
    )

    private fun triggerGlowVisual(cfg: HudGlowConfig) {
        if (cfg.style == "sidebar" && sidebarHandleVisible) {
            mutableSidebarGlowPulse.value = HudGlowPulseEvent(
                nonce = glowNonce.incrementAndGet(),
                argb = resolveGlowArgb(cfg.colorIndex, cfg.customHex),
                pattern = cfg.pattern,
                thickness = cfg.thickness,
                intensity = cfg.intensity,
                durationMs = glowDurationMs(cfg.duration),
                emittedAtUptimeMs = SystemClock.uptimeMillis()
            )
        } else {
            glowOverlay.pulse(cfg)
        }
    }

    fun startMagic() { beforeMagicStart(); magic.start() }
    fun setGameQos(enabled: Boolean) {
        val pkg = magic.foreground.value
        scope.launch(Dispatchers.IO) {
            if (!closed) qos.set(enabled, pkg)
            if (closed || magic.foreground.value != pkg) qos.restore()
        }
    }
    fun previewGlow(overrideConfig: HudGlowConfig? = null) = triggerGlowVisual(overrideConfig ?: readGlowConfig())
    fun setAwake(enabled: Boolean) { scope.launch(Dispatchers.IO) { console.setAwake(enabled) } }

    fun setGlow(enabled: Boolean) {
        mutableGlow.value = enabled
        prefs.edit().putBoolean("glow", enabled).apply()
        sharedHudPrefs.edit().putBoolean("hud_glow_enabled", enabled).apply()
        if (!enabled) {
            glowOverlay.close()
            mutableSidebarGlowPulse.value = null
        }
    }

    fun setColor(value: Int) {
        val clamped = value.coerceIn(0, 5)
        mutableColor.value = clamped
        mutableCustomHex.value = ""
        prefs.edit().putInt("glow_color", clamped).apply()
        sharedHudPrefs.edit()
            .putInt("hud_glow_color", clamped)
            .putString("hud_glow_custom_hex", "")
            .apply()
    }

    fun setGlowStyle(style: String) {
        val valid = if (style in setOf("sidebar", "dual", "full", "notch")) style else "sidebar"
        mutableGlowStyle.value = valid
        sharedHudPrefs.edit().putString("hud_glow_style", valid).apply()
    }

    fun notificationArrived(sourcePkg: String = "") {
        val power = context.getSystemService(PowerManager::class.java)
        if (closed || !glow.value || power?.isInteractive != true) return
        val gameOnly = sharedHudPrefs.getBoolean("hud_glow_game_only", true)
        if (!shouldAllowGlowForContext(gameOnly, inGame, focused)) return
        val filterMode = sharedHudPrefs.getString("hud_glow_filter_mode", "all") ?: "all"
        val allowed = sharedHudPrefs.getStringSet("hud_glow_allowed_packages", emptySet()).orEmpty()
        val cooldownSec = sharedHudPrefs.getInt("hud_glow_cooldown_sec", 3)
        val now = System.currentTimeMillis()
        if (!shouldTriggerGlowForSource(sourcePkg, filterMode, allowed, lastGlowTriggeredMs, now, cooldownSec)) return
        lastGlowTriggeredMs = now
        triggerGlowVisual(readGlowConfig())
    }

    fun openNotificationAccess() = openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun openSettings(action: String) {
        runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun updateWifiLockReason(reason: String, active: Boolean) = synchronized(wifiLockGuard) {
        val shouldHold = wifiLockTracker.setReason(reason, active)
        syncPhysicalWifiLock(shouldHold)
    }

    private fun clearAllWifiLocks() = synchronized(wifiLockGuard) {
        wifiLockTracker.clear()
        syncPhysicalWifiLock(false)
    }

    private fun syncPhysicalWifiLock(shouldHold: Boolean) {
        if (shouldHold) {
            if (Build.VERSION.SDK_INT >= 29 && wifiLock?.isHeld != true) {
                runCatching {
                    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
                    wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Lynx:GameLowLatency")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                }.onFailure { wifiLock = null }
            }
        } else {
            runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
            wifiLock = null
        }
        val activeReasons = wifiLockTracker.snapshot()
        mutableWifiLockReasons.value = activeReasons
        mutableWifi.value = wifiLock?.isHeld == true && activeReasons.contains(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_MANUAL)
    }

    fun setWifiBoost(enabled: Boolean) {
        updateWifiLockReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_MANUAL, enabled)
    }

    fun network(): HudGameNetwork {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return HudGameNetwork()
        return runCatching {
            @Suppress("DEPRECATION")
            val all = manager.allNetworks.mapNotNull { manager.getNetworkCapabilities(it) }
            val active = manager.getNetworkCapabilities(manager.activeNetwork)
            HudGameNetwork(
                wifi = all.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) },
                cellular = all.any { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) },
                validated = active?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                metered = manager.isActiveNetworkMetered,
                transport = when {
                    active?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> "VPN"
                    active?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                    active?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile"
                    active?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                    else -> "—"
                }
            )
        }.getOrDefault(HudGameNetwork())
    }

    private fun loadApplistPerfSetCached(): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (applistPerfCacheTsMs > 0L && now - applistPerfCacheTsMs < 30_000L) {
            return applistPerfCache
        }
        val paths = listOf("/data/adb/lynx/applist_perf.txt", "/data/adb/modules/Lynx/core/applist_perf.txt")
        val collected = LinkedHashSet<String>()
        var readAnyDirectly = false
        for (p in paths) {
            val f = java.io.File(p)
            if (f.canRead()) {
                runCatching {
                    f.readLines().forEach { line ->
                        val norm = line.trim().lowercase()
                        if (norm.isNotEmpty() && !norm.startsWith("#")) collected.add(norm)
                    }
                    readAnyDirectly = true
                }
            }
        }
        if (!readAnyDirectly) {
            runCatching {
                val res = com.topjohnwu.superuser.Shell.cmd(
                    "cat /data/adb/lynx/applist_perf.txt /data/adb/modules/Lynx/core/applist_perf.txt 2>/dev/null"
                ).exec()
                res.out.forEach { line ->
                    val norm = line.trim().lowercase()
                    if (norm.isNotEmpty() && !norm.startsWith("#")) collected.add(norm)
                }
            }
        }
        applistPerfCache = collected
        applistPerfCacheTsMs = now
        return collected
    }

    private fun isGamePackage(pkg: String): Boolean {
        val key = pkg.trim().lowercase()
        if (key.isEmpty()) return false
        gamePkgCache[key]?.let { cached ->
            if (cached) return true
            if (loadApplistPerfSetCached().contains(key)) {
                gamePkgCache[key] = true
                return true
            }
            return false
        }
        val builtIn = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
            .resolveBuiltInByPackage(key) != null
        val pmGame = runCatching {
            val ai = context.packageManager.getApplicationInfo(pkg, 0)
            val catGame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME
            } else false
            @Suppress("DEPRECATION")
            val flagGame = (ai.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
            catGame || flagGame
        }.getOrDefault(false)
        val inApplist = loadApplistPerfSetCached().contains(key)
        val result = builtIn || pmGame || inApplist
        gamePkgCache[key] = result
        return result
    }

    fun update(pkg: String, hudOpen: Boolean, width: Int, height: Int) {
        hudExpanded = hudOpen
        recordingIndicator.update(recorder.state.value, !hudExpanded)
        val lowerPkg = pkg.trim().lowercase()
        // Transiently opening Lynx Companion or SystemUI MUST NOT tear down an active game session.
        if (lowerPkg == "com.noir.lynx" || lowerPkg.startsWith("com.noir.lynx:") || lowerPkg == "com.android.systemui") {
            return
        }
        val isIgnoredPkg = lowerPkg.isBlank() || lowerPkg == "null" ||
            lowerPkg.contains("launcher") ||
            lowerPkg == "com.android.launcher" ||
            lowerPkg == "com.android.launcher3" ||
            lowerPkg == "com.miui.home" ||
            lowerPkg == "com.sec.android.app.launcher" ||
            lowerPkg == "com.transsion.hilauncher" ||
            lowerPkg == "com.transsion.xoslauncher" ||
            lowerPkg == "com.oppo.launcher" ||
            lowerPkg == "com.huawei.android.launcher" ||
            lowerPkg.endsWith(".home") ||
            lowerPkg.endsWith(".trebuchet")
        val nextGamePkg = if (isIgnoredPkg) null else com.noir.lynx.feature.hud.data.HudPerGameConfig.normalizePkgKey(pkg)
        val transition = com.noir.lynx.feature.hud.data.HudPerGameConfig.resolveScopeTransition(activeScopedPackage, nextGamePkg)
        if (transition != com.noir.lynx.feature.hud.data.HudPerGameConfig.Companion.ScopeTransition.NONE) {
            val prevPkg = activeScopedPackage
            val gen = scopeGeneration.incrementAndGet()
            activeScopedPackage = nextGamePkg
            perGameStore.setActivePackage(nextGamePkg)
            val shouldRestore = transition == com.noir.lynx.feature.hud.data.HudPerGameConfig.Companion.ScopeTransition.EXIT_GAME ||
                transition == com.noir.lynx.feature.hud.data.HudPerGameConfig.Companion.ScopeTransition.SWITCH_GAME
            scope.launch(Dispatchers.IO) {
                sessionMutex.lock()
                try {
                    if (shouldRestore) {
                        if (transition == com.noir.lynx.feature.hud.data.HudPerGameConfig.Companion.ScopeTransition.EXIT_GAME) {
                            zoneTouch.exitGameScope()
                        }
                        networkTurbo.exitGameScope()
                        onScopeExitOrSwitch?.invoke(prevPkg, nextGamePkg)
                        if (qos.state.value.enabled) qos.restore()
                        touch.restore()
                        bypass.restore()
                        focus.restore()
                        console.restore()
                        focused = false
                        inGame = false
                    }
                    // Skip applying stale target if another transition already superseded this one
                    if (nextGamePkg != null && gen == scopeGeneration.get() && !closed) {
                        val cfg = perGameStore.load(nextGamePkg)
                        val globalPrefs = com.noir.lynx.feature.hud.data.HudPreferencesStore(context).read()
                        val isGamePkg = isGamePackage(nextGamePkg)
                        inGame = isGamePkg
                        val useTouchEsports = com.noir.lynx.feature.hud.data.HudPerGameConfig.resolveEffectiveTouchEsports(
                            perAppOverride = cfg.touchEsportsEnabled,
                            globalEsportsEnabled = globalPrefs.touchEsportsEnabled,
                            isGamePkg = isGamePkg
                        )
                        val useTouchSampling = useTouchEsports && (cfg.touchSamplingBoost ?: globalPrefs.touchSamplingBoost)
                        val useTouchProfile = com.noir.lynx.feature.hud.touch.ZoneTouchProfile(
                            tapBoostLevel = cfg.touchTapBoostLevel ?: globalPrefs.touchTapBoostLevel,
                            swipeGainLevel = cfg.touchSwipeGain ?: globalPrefs.touchSwipeGain,
                            microAccuracyLevel = cfg.touchMicroAccuracy ?: globalPrefs.touchMicroAccuracy,
                            edgeGuardPx = cfg.touchEdgeGuardPx ?: globalPrefs.touchEdgeGuardPx
                        )
                        val useNetTurbo = isGamePkg && (if (cfg.netExplicit) cfg.netTurboEnabled else globalPrefs.netTurboEnabled)
                        val useNetCellular = isGamePkg && (if (cfg.netExplicit) cfg.netCellularStandby else globalPrefs.netCellularStandby)
                        val useNetTcp = isGamePkg && (if (cfg.netExplicit) cfg.netTcpTuning else globalPrefs.netTcpTuning)
                        val useFocusAuto = isGamePkg && (if (cfg.focusExplicit) cfg.focusAutoSession else globalPrefs.focusAutoSession)
                        val useFocusLevel = if (cfg.focusExplicit) cfg.focusAutoLevel else globalPrefs.focusAutoLevel
                        val useFocusBlockHu = if (cfg.focusExplicit) cfg.focusBlockHeadsUp else globalPrefs.focusBlockHeadsUp
                        val useAwakeAuto = isGamePkg && (if (cfg.awakeExplicit) cfg.awakeAutoSession else globalPrefs.awakeAutoSession)
                        val useBrightLockAuto = isGamePkg && (if (cfg.brightLockExplicit) cfg.brightnessLockAutoSession else globalPrefs.brightnessLockAutoSession)

                        val useTouchAutoMaxHz = cfg.touchAutoMaxHz ?: globalPrefs.touchAutoMaxHz
                        zoneTouch.applyForGame(
                            pkg = nextGamePkg,
                            esports = useTouchEsports,
                            sampling = useTouchSampling,
                            touchProfile = useTouchProfile,
                            autoMaxHz = useTouchAutoMaxHz,
                            isGamePkg = isGamePkg
                        )
                        if (useNetTurbo) {
                            networkTurbo.applyForGame(nextGamePkg, true, useNetCellular, useNetTcp)
                        } else if (isGamePkg) {
                            networkTurbo.applyForGame(nextGamePkg, false, useNetCellular, useNetTcp)
                        }
                        if (cfg.kernelTouchBoost) touch.set(true)
                        if (cfg.bypassChargingEnabled) bypass.set(true)
                        var headsUpBefore: String? = null
                        if (useFocusAuto) {
                            headsUpBefore = runCatching {
                                com.topjohnwu.superuser.Shell.cmd("settings get global heads_up_notifications_enabled 2>/dev/null")
                                    .exec().out.firstOrNull()?.trim()
                            }.getOrNull()
                            val zOk = focus.set("zen_mode", useFocusLevel.coerceIn(1, 3))
                            val hOk = if (zOk && useFocusBlockHu) focus.set("heads_up_notifications_enabled", 0) else true
                            if (zOk && !hOk) {
                                focus.restore()
                                focused = false
                            } else {
                                focused = zOk
                            }
                        }
                        if (useAwakeAuto) console.setAwake(true)
                        if (useBrightLockAuto) console.setBrightnessLock(true)
                        val anyActive = isGamePkg || cfg.kernelTouchBoost || cfg.bypassChargingEnabled ||
                            useTouchEsports || useNetTurbo || useFocusAuto || useAwakeAuto || useBrightLockAuto
                        if (anyActive) {
                            // Persist crash-safe HUD session journal so lynxd can reconcile if :hud dies unexpectedly
                            runCatching {
                                val j = org.json.JSONObject().apply {
                                    put("pkg", nextGamePkg)
                                    put("ts", System.currentTimeMillis())
                                    put("is_game", isGamePkg)
                                    put("kernel_touch", cfg.kernelTouchBoost)
                                    put("touch_esports", useTouchEsports)
                                    put("touch_sampling", useTouchSampling)
                                    put("net_turbo", useNetTurbo)
                                    put("net_cellular", useNetCellular)
                                    put("net_tcp", useNetTcp)
                                    put("bypass_chg", cfg.bypassChargingEnabled)
                                    put("focus_auto", useFocusAuto)
                                    put("focus_level", useFocusLevel.coerceIn(1, 3))
                                    put("focus_block_hu", useFocusBlockHu)
                                    if (headsUpBefore in setOf("0", "1", "null")) {
                                        put("heads_up_before", headsUpBefore)
                                    }
                                    put("awake_auto", useAwakeAuto)
                                    put("bright_lock_auto", useBrightLockAuto)
                                }.toString()
                                com.topjohnwu.superuser.Shell.cmd(
                                    "printf '%s\\n' ${com.noir.lynx.core.shell.ShellEscape.quote(j)} > /dev/lynx_hud_session.json.tmp && chmod 644 /dev/lynx_hud_session.json.tmp && mv -f /dev/lynx_hud_session.json.tmp /dev/lynx_hud_session.json"
                                ).exec()
                            }
                        } else {
                            com.topjohnwu.superuser.Shell.cmd("rm -f /dev/lynx_hud_session.json 2>/dev/null").exec()
                        }
                    } else if (nextGamePkg == null && gen == scopeGeneration.get()) {
                        inGame = false
                        com.topjohnwu.superuser.Shell.cmd("rm -f /dev/lynx_hud_session.json 2>/dev/null").exec()
                    }
                } finally {
                    sessionMutex.unlock()
                }
            }
        }
        val windows = context.getSystemService(WindowManager::class.java)
        val dimensions = runCatching {
            if (Build.VERSION.SDK_INT >= 30) windows.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            else {
                @Suppress("DEPRECATION")
                DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
            }
        }.getOrDefault(width to height)
        if (previousDimensions != null && previousDimensions != dimensions && recorder.state.value.busy) recorder.stop()
        previousDimensions = dimensions
        magic.update(pkg, hudOpen, dimensions.first, dimensions.second)
        comboManager.updateDimensions(pkg, hudOpen, dimensions.first, dimensions.second)
        if (context.getSystemService(PowerManager::class.java)?.isInteractive != true) {
            clearAllWifiLocks()
            glowOverlay.close()
        }
    }

    /** Teardown restoration runs on its caller's IO context, independently of the HUD scope. */
    fun close() {
        closed = true
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedHudPrefListener) }
        runCatching { context.unregisterReceiver(screenOff) }
        runCatching { context.unregisterReceiver(notificationGlowReceiver) }
        magic.release()
        comboManager.release()
        zoneTouch.release()
        networkTurbo.release()
        recorder.close()
        recordingIndicator.close()
        screenshotPreview.close()
        clearAllWifiLocks()
        glowOverlay.close()
        mutableSidebarGlowPulse.value = null
        inGame = false
        focused = false
        if (current === this) {
            focus.restore()
            touch.restore()
            bypass.restore()
            qos.restore()
            console.restore()
        }
        if (current === this) current = null
    }
}

data class HudGameNetwork(
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val validated: Boolean = false,
    val metered: Boolean = false,
    val transport: String = "—"
)
