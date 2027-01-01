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
        if (sharedHudPrefs.contains("hud_glow_color")) sharedHudPrefs.getInt("hud_glow_color", 0).coerceIn(0, 2)
        else prefs.getInt("glow_color", 0).coerceIn(0, 2)
    )
    val color = mutableColor.asStateFlow()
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
    val networkTurbo = HudNetworkStabilizer(context, scope, prefs, perGameStore)
    private var wifiLock: WifiManager.WifiLock? = null
    private val mutableWifi = MutableStateFlow(false)
    val wifiBoost = mutableWifi.asStateFlow()
    val glowOverlay = HudNotificationGlow(context)
    @Volatile var focused = false
    @Volatile private var closed = false
    private var previousDimensions: Pair<Int, Int>? = null
    private val sessionMutex = kotlinx.coroutines.sync.Mutex()
    private val scopeGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    var beforeMagicStart: () -> Unit = {}
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                magic.stop()
                recorder.stop()
                setWifiBoost(false)
                glowOverlay.close()
                screenshotPreview.close()
                scope.launch(Dispatchers.IO) { qos.restore() }
            }
        }
    }
    private val notificationGlowReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PULSE -> notificationArrived()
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
                if (!enabled) glowOverlay.close()
            }
            "hud_glow_color" -> {
                val idx = sp.getInt("hud_glow_color", 0).coerceIn(0, 2)
                mutableColor.value = idx
                prefs.edit().putInt("glow_color", idx).apply()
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
            addAction(HudNotificationGlowService.ACTION_HUD_NOTIFICATION_LISTENER_STATE)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(notificationGlowReceiver, glowFilter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(notificationGlowReceiver, glowFilter)
    }

    fun startMagic() { beforeMagicStart(); magic.start() }
    fun setGameQos(enabled: Boolean) {
        val pkg = magic.foreground.value
        scope.launch(Dispatchers.IO) {
            if (!closed) qos.set(enabled, pkg)
            if (closed || magic.foreground.value != pkg) qos.restore()
        }
    }
    fun previewGlow() = glowOverlay.pulse(color.value)
    fun setAwake(enabled: Boolean) { scope.launch(Dispatchers.IO) { console.setAwake(enabled) } }

    fun setGlow(enabled: Boolean) {
        mutableGlow.value = enabled
        prefs.edit().putBoolean("glow", enabled).apply()
        sharedHudPrefs.edit().putBoolean("hud_glow_enabled", enabled).apply()
        if (!enabled) glowOverlay.close()
    }

    fun setColor(value: Int) {
        val clamped = value.coerceIn(0, 2)
        mutableColor.value = clamped
        prefs.edit().putInt("glow_color", clamped).apply()
        sharedHudPrefs.edit().putInt("hud_glow_color", clamped).apply()
    }

    fun notificationArrived() {
        val power = context.getSystemService(PowerManager::class.java)
        if (!closed && focused && glow.value && power?.isInteractive == true) {
            glowOverlay.pulse(color.value)
        }
    }

    fun openNotificationAccess() = openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun openSettings(action: String) {
        runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun setWifiBoost(enabled: Boolean) {
        if (enabled && wifiLock?.isHeld == true) return
        if (!enabled) {
            runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
            wifiLock = null
        } else if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
                wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Lynx:GameNetwork")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.onFailure { wifiLock = null }
        }
        mutableWifi.value = wifiLock?.isHeld == true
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
                        zoneTouch.exitGameScope()
                        networkTurbo.exitGameScope()
                        onScopeExitOrSwitch?.invoke(prevPkg, nextGamePkg)
                        if (qos.state.value.enabled) qos.restore()
                        touch.restore()
                        bypass.restore()
                        focus.restore()
                        console.restore()
                        focused = false
                    }
                    // Skip applying stale target if another transition already superseded this one
                    if (nextGamePkg != null && gen == scopeGeneration.get() && !closed) {
                        val cfg = perGameStore.load(nextGamePkg)
                        val globalPrefs = com.noir.lynx.feature.hud.data.HudPreferencesStore(context).read()
                        val useTouchEsports = cfg.touchEsportsEnabled ?: globalPrefs.touchEsportsEnabled
                        val useTouchSampling = useTouchEsports && (cfg.touchSamplingBoost ?: globalPrefs.touchSamplingBoost)
                        val useTouchProfile = com.noir.lynx.feature.hud.touch.ZoneTouchProfile(
                            tapBoostLevel = cfg.touchTapBoostLevel ?: globalPrefs.touchTapBoostLevel,
                            swipeGainLevel = cfg.touchSwipeGain ?: globalPrefs.touchSwipeGain,
                            microAccuracyLevel = cfg.touchMicroAccuracy ?: globalPrefs.touchMicroAccuracy,
                            edgeGuardPx = cfg.touchEdgeGuardPx ?: globalPrefs.touchEdgeGuardPx
                        )
                        val hasCustom = perGameStore.hasCustomConfig(nextGamePkg)
                        val useNetTurbo = if (hasCustom) cfg.netTurboEnabled else globalPrefs.netTurboEnabled
                        val useNetCellular = if (hasCustom) cfg.netCellularStandby else globalPrefs.netCellularStandby
                        val useNetTcp = if (hasCustom) cfg.netTcpTuning else globalPrefs.netTcpTuning
                        val useFocusAuto = if (hasCustom) cfg.focusAutoSession else globalPrefs.focusAutoSession
                        val useFocusLevel = if (hasCustom) cfg.focusAutoLevel else globalPrefs.focusAutoLevel
                        val useFocusBlockHu = if (hasCustom) cfg.focusBlockHeadsUp else globalPrefs.focusBlockHeadsUp
                        val useAwakeAuto = if (hasCustom) cfg.awakeAutoSession else globalPrefs.awakeAutoSession
                        val useBrightLockAuto = if (hasCustom) cfg.brightnessLockAutoSession else globalPrefs.brightnessLockAutoSession

                        val useTouchAutoMaxHz = cfg.touchAutoMaxHz ?: globalPrefs.touchAutoMaxHz
                        zoneTouch.applyForGame(nextGamePkg, useTouchEsports, useTouchSampling, useTouchProfile, useTouchAutoMaxHz)
                        networkTurbo.applyForGame(nextGamePkg, useNetTurbo, useNetCellular, useNetTcp)
                        if (cfg.kernelTouchBoost) touch.set(true)
                        if (cfg.bypassChargingEnabled) bypass.set(true)
                        if (useFocusAuto) {
                            focus.set("zen_mode", useFocusLevel.coerceIn(1, 3))
                            if (useFocusBlockHu) focus.set("heads_up_notifications_enabled", 0)
                            focused = true
                        }
                        if (useAwakeAuto) console.setAwake(true)
                        if (useBrightLockAuto) console.setBrightnessLock(true)
                        // Persist crash-safe HUD session journal so lynxd can reconcile if :hud dies unexpectedly
                        runCatching {
                            val j = org.json.JSONObject().apply {
                                put("pkg", nextGamePkg)
                                put("ts", System.currentTimeMillis())
                                put("kernel_touch", cfg.kernelTouchBoost)
                                put("touch_esports", useTouchEsports)
                                put("touch_sampling", useTouchSampling)
                                put("net_turbo", useNetTurbo)
                                put("bypass_chg", cfg.bypassChargingEnabled)
                                put("focus_auto", useFocusAuto)
                            }.toString()
                            com.topjohnwu.superuser.Shell.cmd(
                                "printf '%s\\n' ${com.noir.lynx.core.shell.ShellEscape.quote(j)} > /dev/lynx_hud_session.json.tmp && chmod 644 /dev/lynx_hud_session.json.tmp && mv -f /dev/lynx_hud_session.json.tmp /dev/lynx_hud_session.json"
                            ).exec()
                        }
                    } else if (nextGamePkg == null && gen == scopeGeneration.get()) {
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
            setWifiBoost(false)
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
        setWifiBoost(false)
        glowOverlay.close()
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
