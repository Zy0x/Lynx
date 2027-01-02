package com.noir.lynx.service

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.FrameLayout
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.noir.lynx.core.locale.AppLocale
import androidx.lifecycle.*
import androidx.savedstate.*
import com.noir.lynx.feature.floating.LynxFreeformManager
import com.noir.lynx.feature.hud.HudController
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.*
import com.noir.lynx.feature.hud.ui.*
import com.noir.lynx.feature.hud.overlay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Bounded overlay host. Native collection is read-only and scoped to screen-on lifetime. */
class LynxFloatingHudService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private lateinit var windows: WindowManager
    private lateinit var displays: DisplayManager
    private lateinit var repository: HudStreamRepository
    private lateinit var preferences: HudPreferencesStore
    private lateinit var osdOverrideStore: com.noir.lynx.feature.hud.data.HudOsdOverrideStore
    private lateinit var controller: HudController
    private val handleTouchNonce = MutableStateFlow(0)
    private var view: View? = null
    private var composeView: ComposeView? = null
    private var isDrawerDragging = false
    private var stoppedForAutoExit = false
    private var params: WindowManager.LayoutParams? = null
    private var autoSkipWindow: HudAutoSkipWindow? = null
    private var rtssOsdWindow: HudRtssOsdWindow? = null
    private var dragStartY = 0
    private var dragStartX = 0
    private val handleDragging = MutableStateFlow(false)
    private val imeVisible = MutableStateFlow(false)
    private val tempHideUntilMs = MutableStateFlow(0L)
    private var comboRecorderWindow: com.noir.lynx.feature.hud.overlay.HudComboRecorderWindow? = null
    private var comboTriggersOverlay: com.noir.lynx.feature.hud.overlay.HudComboTriggersOverlay? = null
    private var betaRecorderWindow: com.noir.lynx.feature.hud.overlay.HudAutoSkipBetaRecorderWindow? = null
    private val interactive = MutableStateFlow(false)
    private val rendered = MutableStateFlow(HudSnapshot())
    private val foregroundPkg = MutableStateFlow("")
    private val viewport = MutableStateFlow(HudViewport())
    private val open = MutableStateFlow(false)
    private val localeVersion = MutableStateFlow(0)
    private val dockRight = MutableStateFlow(false)
    private val hz = MutableStateFlow(HudReading(unit = "Hz"))
    private val rates = MutableStateFlow<List<Float>>(emptyList())
    private val mainHandler = Handler(Looper.getMainLooper())
    private var safeLeft = 0
    private var safeRight = 0
    private var safeTop = 0
    private var safeWidth = 0
    private var safeHeight = 0
    private var screenWidth = 0
    private var screenHeight = 0
    private var registered = false
    private val foregroundDetector by lazy { LynxForegroundDetector(this) }
    private fun isLauncherOrSystemPackage(pkg: String): Boolean {
        if (pkg.isBlank()) return true
        val lower = pkg.lowercase()
        return lower == "com.android.systemui" ||
            lower.startsWith("com.android.systemui.") ||
            lower.contains("launcher") ||
            lower.contains("home") ||
            lower == "com.noir.lynx" ||
            lower.startsWith("com.noir.lynx.") ||
            lower.startsWith("com.noir.lynx:")
    }

    private fun resolveActivePackage(samplePkg: String): String {
        val detected = if (samplePkg.isNotBlank() && !isLauncherOrSystemPackage(samplePkg)) {
            samplePkg
        } else {
            val top = foregroundDetector.queryTopResumedPackage()?.packageName.orEmpty()
            if (top.isNotBlank() && !isLauncherOrSystemPackage(top)) top else ""
        }
        if (detected.isNotBlank()) {
            controller.currentPackage = detected
        }
        return detected
    }

    private fun resolveContextualProfile(pkg: String, streamProfile: String?): String {
        // Priority 1: Profile from native stream (reflect what lynxd actually detected and applied in real time)
        val streamProf = streamProfile?.takeIf { it.isNotBlank() && it != "null" }
        if (streamProf != null) {
            return com.noir.lynx.data.LynxRepository.normalizeProfileKey(streamProf)
        }
        // Priority 2: Authoritative profile confirmed via broadcast sync (fallback if stream warming up)
        val confirmedProfile = if (::repository.isInitialized) repository.lastConfirmedProfile else null
        if (confirmedProfile != null && confirmedProfile.isNotBlank()) {
            return com.noir.lynx.data.LynxRepository.normalizeProfileKey(confirmedProfile)
        }
        // Priority 3: lastActiveProfile in-memory cache (more reliable than sysprop which can be stale)
        val lastKnown = com.noir.lynx.data.LynxRepository.lastActiveProfile
        if (lastKnown != null && lastKnown.isNotBlank()) {
            return com.noir.lynx.data.LynxRepository.normalizeProfileKey(lastKnown)
        }
        // Priority 4: Final fallback - read from system (slower path)
        return com.noir.lynx.data.LynxRepository.readCurrentProfileFast()
    }

    companion object {
        const val ACTION_HUD_STATE_CHANGED = "com.noir.lynx.HUD_STATE_CHANGED"
        const val EXTRA_IS_RUNNING = "extra_is_running"
        const val FLAG_FILE_NAME = "hud_active.flag"
        val isRunningFlow = MutableStateFlow(false)
        fun isHudProcessAlive(context: Context): Boolean = hudProcessAlive(context, FLAG_FILE_NAME).also {
            if (!it) isRunningFlow.value = false
        }
        val isRunning: Boolean get() = runCatching {
            com.noir.lynx.data.LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance
        }.getOrNull()?.let { isHudProcessAlive(it) } ?: false
        val activeStyleFlow = MutableStateFlow(1)
        val activeModeFlow = MutableStateFlow(0)
        val pinMiniFpsFlow = MutableStateFlow(false)
        val snapshotFlow = MutableStateFlow(HudSnapshot())
        const val ACTION_START = "com.noir.lynx.service.START_HUD"
        const val ACTION_STOP = "com.noir.lynx.service.STOP_HUD"
        const val EXTRA_AUTO_TEMP_STOP = "extra_auto_temp_stop"
        const val ACTION_SET_STYLE = "com.noir.lynx.service.SET_STYLE"
        const val EXTRA_STYLE = "extra_hud_style"
        const val ACTION_SET_MODE = "com.noir.lynx.service.SET_MODE"
        const val EXTRA_MODE = "extra_hud_mode"
        const val ACTION_SET_PIN_FPS = "com.noir.lynx.service.SET_PIN_FPS"
        const val EXTRA_PIN_FPS = "extra_pin_fps"
        const val ACTION_RESTORE_DISPLAY = "com.noir.lynx.service.RESTORE_DISPLAY"
        const val ACTION_CLOSE_FLOATING_WINDOWS = "com.noir.lynx.service.CLOSE_FLOATING_WINDOWS"
        private const val CHANNEL = "lynx_game_hud_channel"
        private const val WINDOW_TITLE = "LynxFloatingHud"
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            interactive.value = intent?.action != Intent.ACTION_SCREEN_OFF && (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            if (!interactive.value) {
                open.value = false
                com.noir.lynx.feature.floating.StandaloneApps.closeWindows()
            }
        }
    }

    private val profileSyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val newProfile = intent?.getStringExtra(com.noir.lynx.core.sync.LynxProfileSyncBus.EXTRA_PROFILE)
                ?: intent?.getStringExtra("profile")
                ?: return
            if (::repository.isInitialized) {
                repository.updateProfileDirect(newProfile)
            }
        }
    }
    private var profileSyncRegistered = false
    private var dockPrefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val windowControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_CLOSE_FLOATING_WINDOWS) {
                com.noir.lynx.feature.floating.StandaloneApps.closeWindows()
            }
        }
    }
    private var windowControlRegistered = false
    private val localeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AppLocale.ACTION_LOCALE_CHANGED) return
            val tag = intent.getStringExtra(AppLocale.EXTRA_LANGUAGE_OVERRIDE) ?: return
            AppLocale.setSelected(this@LynxFloatingHudService, tag)
            localeVersion.value += 1
            startNotification()
        }
    }
    private var localeReceiverRegistered = false
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = updateDisplay()
        override fun onDisplayChanged(id: Int) { updateDisplay(); updateBounds() }
        override fun onDisplayRemoved(id: Int) = updateDisplay()
    }
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            runCatching {
                com.topjohnwu.superuser.Shell.cmd(
                    "appops set $packageName SYSTEM_ALERT_WINDOW allow 2>/dev/null",
                    "pm grant $packageName android.permission.SYSTEM_ALERT_WINDOW 2>/dev/null"
                ).exec()
            }
        }
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        windows = getSystemService(WINDOW_SERVICE) as WindowManager
        displays = getSystemService(DISPLAY_SERVICE) as DisplayManager
        repository = HudStreamRepository(this)
        preferences = HudPreferencesStore(this)
        osdOverrideStore = com.noir.lynx.feature.hud.data.HudOsdOverrideStore(this)
        controller = HudController(this, scope)
        LynxFreeformManager.init(this, windows, scope, this, this)
        val initHudPrefs = preferences.read()
        com.noir.lynx.feature.floating.StandaloneApps.init(
            this,
            windows,
            scope,
            maxWindows = initHudPrefs.floatingMaxWindows,
            showToolbar = initHudPrefs.floatingShowToolbar
        )
        val prefs = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
        if (prefs.getInt("hud_mode", 0) == 1) {
            val legacyStyle = prefs.getInt("hud_style", 1).coerceIn(1, 6)
            val migrated = HudOsdPolicy.presetSpec(HudOsdPolicy.presetFromLegacyClassicStyle(legacyStyle))
            preferences.applyOsdPreset(
                layout = migrated.layout.key,
                colorScheme = migrated.colorScheme.key,
                graphMode = migrated.graphMode.key,
                clickThrough = migrated.clickThrough,
                tidyGrid = migrated.tidyGrid,
                zeroChrome = migrated.zeroChrome,
                showFps = migrated.showFps,
                scale = migrated.scale,
                bgOpacity = migrated.bgOpacity,
                textOpacity = migrated.textOpacity,
                selectedKeys = migrated.selectedKeys,
                columns = migrated.columns,
                columnAlign = migrated.columnAlign.key,
                labelMode = migrated.labelMode.key
            )
            preferences.pin(true)
            prefs.edit().putInt("hud_mode", 0).apply()
        }
        activeStyleFlow.value = 1
        activeModeFlow.value = 0
        dockRight.value = prefs.getBoolean("hud_dock_right", false)
        dockPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "hud_dock_right" -> {
                    val nextRight = sp.getBoolean("hud_dock_right", false)
                    val eff = osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value)
                    if (eff.handleDockSide == "global" && dockRight.value != nextRight) {
                        dockRight.value = nextRight
                        mainHandler.post { clamp() }
                    }
                }
                "hud_y_landscape_fraction", "hud_y_portrait_fraction", "hud_handle_x_land", "hud_handle_x_port", "hud_handle_free_float" -> {
                    mainHandler.post { applySavedHandleY() }
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(dockPrefListener)
        pinMiniFpsFlow.value = preferences.read().pinned
        startNotification()
        interactive.value = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED) else registerReceiver(screenReceiver, filter)
        registered = true

        val profileFilter = IntentFilter().apply {
            addAction(com.noir.lynx.core.sync.LynxProfileSyncBus.ACTION_PROFILE_SYNCHRONIZED)
            addAction("com.noir.lynx.PROFILE_CHANGED")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(profileSyncReceiver, profileFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(profileSyncReceiver, profileFilter)
        }
        profileSyncRegistered = true
        val windowControlFilter = IntentFilter(ACTION_CLOSE_FLOATING_WINDOWS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(windowControlReceiver, windowControlFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(windowControlReceiver, windowControlFilter)
        }
        windowControlRegistered = true
        val localeFilter = IntentFilter(AppLocale.ACTION_LOCALE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(localeReceiver, localeFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(localeReceiver, localeFilter)
        }
        localeReceiverRegistered = true
        displays.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        updateBounds()
        updateDisplay()
        createOverlay()
        createAutoSkipOverlay()
        createMagicPinOverlay()
        createRtssOsdOverlay()
        scope.launch {
            var lastBypass = preferences.read().let { it.osdBypassCutout to it.osdBypassStatusBar }
            combine(preferences.changes, foregroundPkg, osdOverrideStore.versionFlow, imeVisible, tempHideUntilMs) { p, fg, _, ime, hideUntil ->
                val eff = osdOverrideStore.resolveEffectiveConfig(p, fg)
                Triple(p, eff, Triple(ime, hideUntil, fg))
            }.collect { (p, eff, extra) ->
                val (ime, hideUntil, _) = extra
                pinMiniFpsFlow.value = p.pinned
                com.noir.lynx.feature.floating.StandaloneApps.updateConfig(
                    maxWindows = p.floatingMaxWindows,
                    showToolbar = p.floatingShowToolbar
                )
                val nextBypass = p.osdBypassCutout to p.osdBypassStatusBar
                if (nextBypass != lastBypass) {
                    lastBypass = nextBypass
                    updateBounds()
                }
                val effDockRight = com.noir.lynx.feature.hud.ui.HudOsdPolicy.resolveEffectiveDockRight(p.dockRight, eff.handleDockSide)
                if (!handleDragging.value && dockRight.value != effDockRight) {
                    dockRight.value = effDockRight
                    mainHandler.post { clamp() }
                }
                val nowMs = System.currentTimeMillis()
                val shouldHideHandle = activeModeFlow.value == 0 && !open.value && (
                    (eff.handleHideOnIme && ime) || nowMs < hideUntil || (p.osdSuppressLive && !handleDragging.value)
                    )
                mainHandler.post {
                    view?.visibility = if (shouldHideHandle) View.GONE else View.VISIBLE
                }
            }
        }
        scope.launch {
            HudGamingAddins.current?.comboManager?.editingComboId?.collect { editingId ->
                if (editingId != null) open.value = false
            }
        }
        scope.launch {
            open.collect { isOpen ->
                if (::controller.isInitialized) {
                    controller.skipRunner.setHudOpenImmediate(isOpen)
                }
                val p = params ?: return@collect
                val v = view ?: return@collect
                val effD = effHudDensity()
                if (activeModeFlow.value == 0) {
                    p.gravity = Gravity.TOP or if (dockRight.value) Gravity.RIGHT else Gravity.LEFT
                    p.x = if (dockRight.value) safeRight else safeLeft
                    p.width = if (isOpen) (viewport.value.panelWidth * effD).roundToInt() else WindowManager.LayoutParams.WRAP_CONTENT
                    p.height = if (isOpen && viewport.value.landscape) safeHeight.coerceAtLeast(1) else WindowManager.LayoutParams.WRAP_CONTENT
                    if (isOpen) {
                        // Capture and save current handle Y before expanding
                        if (p.y > safeTop + 2) {
                            val isLandscape = viewport.value.landscape || (screenWidth > screenHeight && screenWidth > 0)
                            val key = if (isLandscape) "hud_y_landscape_fraction" else "hud_y_portrait_fraction"
                            val frac = ((p.y - safeTop).toFloat() / safeHeight.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                            getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).edit()
                                .putFloat(key, frac)
                                .putBoolean("hud_dock_right", dockRight.value)
                                .apply()
                        }
                        p.y = viewport.value.panelTop(safeTop, safeHeight, effD, getSavedHandleYFraction())
                    } else {
                        // Restore collapsed handle to user's saved strategic position
                        val frac = getSavedHandleYFraction()
                        val handleHeight = (72f * effD).roundToInt()
                        val maxHandleY = (safeTop + safeHeight - handleHeight).coerceAtLeast(safeTop)
                        p.y = (safeTop + safeHeight * frac).roundToInt().coerceIn(safeTop, maxHandleY)
                    }
                } else {
                    p.gravity = Gravity.TOP or Gravity.LEFT
                    p.width = WindowManager.LayoutParams.WRAP_CONTENT
                    p.height = WindowManager.LayoutParams.WRAP_CONTENT
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    if (isOpen) {
                        p.flags = p.flags or android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                        p.blurBehindRadius = 45
                    } else {
                        p.flags = p.flags and android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                        p.blurBehindRadius = 0
                    }
                }
                if (!isDrawerDragging) {
                    composeView?.animate()?.cancel()
                    if (isOpen) {
                        val offscreenX = if (dockRight.value) (viewport.value.panelWidth * effD) else -(viewport.value.panelWidth * effD)
                        composeView?.translationX = offscreenX
                        composeView?.animate()
                            ?.translationX(0f)
                            ?.setDuration(180)
                            ?.setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                            ?.start()
                    } else {
                        composeView?.translationX = 0f
                    }
                }
                runCatching { windows.updateViewLayout(v, p) }
                v.post { clamp() }
            }
        }
        // 1. Native telemetry collector: respects `telemetryPollMs` and `pauseOnClosed` (0 polling when closed by default).
        scope.launch {
            val visibilitySignals = combine(interactive, open, pinMiniFpsFlow, activeModeFlow) { a, b, c, d ->
                Triple(a, b || c || d == 1, d)
            }
            combine(
                visibilitySignals,
                preferences.changes,
                foregroundPkg,
                osdOverrideStore.versionFlow
            ) { (isInteractive, anyVisible, _), p, fg, _ ->
                val eff = osdOverrideStore.resolveEffectiveConfig(p, fg)
                isInteractive && (anyVisible || p.osdLiveTestActive || !eff.pauseOnClosed)
            }.distinctUntilChanged().collectLatest { needsTelemetryStream ->
                if (!needsTelemetryStream) {
                    return@collectLatest
                }
                coroutineScope {
                    launch(Dispatchers.IO) { repository.collect() }
                    try {
                        while (isActive) {
                            val sample = repository.current()
                            val streamHzReading = sample[HudMetric.DISPLAY_HZ]
                            val dynamicDisplayHz = targetDisplay()?.refreshRate?.toDouble()
                            val displayReading = if (streamHzReading.status == "valid" && (streamHzReading.value ?: 0.0) > 10.0) {
                                streamHzReading
                            } else if (dynamicDisplayHz != null && dynamicDisplayHz > 10.0) {
                                HudReading(
                                    value = (dynamicDisplayHz * 10.0).roundToInt() / 10.0,
                                    unit = "Hz",
                                    source = "DisplayManager",
                                    atMs = SystemClock.elapsedRealtime(),
                                    status = "valid"
                                )
                            } else {
                                hz.value.copy(atMs = SystemClock.elapsedRealtime())
                            }
                            val prevPkg = foregroundPkg.value
                            val detectedPkg = resolveActivePackage(sample.packageName)
                            if (detectedPkg != prevPkg) {
                                foregroundPkg.value = detectedPkg
                                if (prevPkg.isNotBlank() && detectedPkg.isBlank()) {
                                    val topPkg = foregroundDetector.queryTopResumedPackage()?.packageName.orEmpty()
                                    if (foregroundDetector.isHomeLauncher(topPkg)) {
                                        controller.restoreDisplaySessionOnly()
                                        updateDisplay()
                                    }
                                }
                            }
                            val resolvedProfile = resolveContextualProfile(detectedPkg, sample.profile)
                            val current = sample.copy(
                                packageName = detectedPkg,
                                profile = resolvedProfile,
                                metrics = sample.metrics + (HudMetric.DISPLAY_HZ.key to displayReading)
                            )
                            rendered.value = current
                            snapshotFlow.value = current
                            val dm = resources.displayMetrics
                            HudGamingAddins.current?.comboManager?.updateDimensions(current.packageName, open.value, dm.widthPixels, dm.heightPixels)
                            val curPrefs = preferences.read()
                            val effCfg = osdOverrideStore.resolveEffectiveConfig(curPrefs, detectedPkg)
                            val closedWarmOnly = !open.value && !pinMiniFpsFlow.value && !curPrefs.osdLiveTestActive
                            val pollMs = if (closedWarmOnly) maxOf(effCfg.telemetryPollMs, 1500L) else effCfg.telemetryPollMs
                            delay(pollMs)
                        }
                    } finally {
                        withContext(NonCancellable + Dispatchers.IO) { repository.stop() }
                    }
                }
            }
        }
        // 2. Whisper-light foreground package poll when HUD is collapsed to the edge tab (0 SurfaceFlinger forks, 0 JSON/Compose redraws).
        scope.launch {
            combine(
                interactive,
                open,
                pinMiniFpsFlow,
                activeModeFlow,
                preferences.changes.map { it.autoSkipEnabled }.distinctUntilChanged()
            ) { isInteractive, isOpen, isPinned, mode, autoSkipEnabled ->
                val needsStream = isOpen || isPinned || mode == 1
                val hasCombos = HudGamingAddins.current?.comboManager?.combos?.value?.any { it.enabled && it.taps.isNotEmpty() } == true
                val hasActiveGameScope = HudGamingAddins.current?.perGameStore?.getActivePackage() != null
                isInteractive && !needsStream && (autoSkipEnabled || hasCombos || hasActiveGameScope)
            }.distinctUntilChanged().collectLatest { needsLightPoll ->
                if (!needsLightPoll) return@collectLatest
                while (isActive) {
                    val detectedPkg = withContext(Dispatchers.IO) { resolveActivePackage("") }
                    if (detectedPkg != foregroundPkg.value) {
                        foregroundPkg.value = detectedPkg
                    }
                    val dm = resources.displayMetrics
                    HudGamingAddins.current?.comboManager?.updateDimensions(detectedPkg, open.value, dm.widthPixels, dm.heightPixels)
                    delay(2500L)
                }
            }
        }
        // 3. Dedicated AutoSkip state sync (decoupled from Compose so collapsed edge-tab triggers 0 recompositions).
        scope.launch {
            combine(foregroundPkg, open, viewport, preferences.changes) { pkg, isOpen, _, prefs ->
                Triple(pkg, isOpen, prefs)
            }.distinctUntilChanged().collect { (pkg, isOpen, prefs) ->
                val dm = resources.displayMetrics
                controller.syncAutoSkip(
                    pkg = pkg,
                    isHudOpen = isOpen,
                    width = dm.widthPixels,
                    height = dm.heightPixels,
                    prefs = prefs
                )
            }
        }
        runCatching {
            val flagFile = java.io.File(filesDir, FLAG_FILE_NAME)
            flagFile.writeText(android.os.Process.myPid().toString())
        }
        isRunningFlow.value = true
        scope.launch(Dispatchers.IO) {
            runCatching {
                val pid = android.os.Process.myPid()
                com.topjohnwu.superuser.Shell.cmd("echo -1000 > /proc/$pid/oom_score_adj").exec()
            }
        }
        runCatching {
            sendBroadcast(Intent(ACTION_HUD_STATE_CHANGED).putExtra(EXTRA_IS_RUNNING, true).setPackage(packageName))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stoppedForAutoExit = intent.getBooleanExtra(EXTRA_AUTO_TEMP_STOP, false)
            if (!stoppedForAutoExit) {
                stopHudByUser()
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        stoppedForAutoExit = false
        val prefs = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
        // Classic mode (S1-S6) is retired; always keep Edge Sidebar + Modular OSD active.
        activeModeFlow.value = 0
        when (intent?.action) {
            ACTION_SET_STYLE -> {
                val legacyStyle = intent.getIntExtra(EXTRA_STYLE, 1).coerceIn(1, 6)
                val migrated = HudOsdPolicy.presetSpec(HudOsdPolicy.presetFromLegacyClassicStyle(legacyStyle))
                preferences.applyOsdPreset(
                    layout = migrated.layout.key,
                    colorScheme = migrated.colorScheme.key,
                    graphMode = migrated.graphMode.key,
                    clickThrough = migrated.clickThrough,
                    tidyGrid = migrated.tidyGrid,
                    zeroChrome = migrated.zeroChrome,
                    showFps = migrated.showFps,
                    scale = migrated.scale,
                    bgOpacity = migrated.bgOpacity,
                    textOpacity = migrated.textOpacity,
                    selectedKeys = migrated.selectedKeys,
                    columns = migrated.columns,
                    columnAlign = migrated.columnAlign.key,
                    labelMode = migrated.labelMode.key
                )
                preferences.pin(true)
            }
            ACTION_SET_MODE -> {
                activeModeFlow.value = 0
                prefs.edit().putInt("hud_mode", 0).apply()
                view?.post { clamp() }
            }
            ACTION_SET_PIN_FPS -> preferences.pin(intent.getBooleanExtra(EXTRA_PIN_FPS, false))
            ACTION_RESTORE_DISPLAY -> {
                if (::controller.isInitialized) {
                    controller.restoreDisplaySessionOnly()
                    updateDisplay()
                }
            }
        }
        return START_STICKY
    }

    private fun targetDisplay(): Display? = view?.display ?: displays.getDisplay(Display.DEFAULT_DISPLAY)
    private fun updateDisplay() {
        val display = targetDisplay()
        val mode = display?.mode
        val liveHz = display?.refreshRate?.toDouble() ?: mode?.refreshRate?.toDouble() ?: 60.0
        val sourceStr = if (display != null) "Display ${display.displayId}: ${liveHz}Hz" else "Display (default)"
        hz.value = HudReading(liveHz, "Hz", sourceStr, SystemClock.elapsedRealtime(), "valid")
        rates.value = display?.supportedModes?.filter { m ->
            mode != null && ((m.physicalWidth == mode.physicalWidth && m.physicalHeight == mode.physicalHeight) ||
                    (m.physicalWidth == mode.physicalHeight && m.physicalHeight == mode.physicalWidth))
        }?.map { it.refreshRate }?.distinctBy { (it * 10).roundToInt() }?.sorted()
            ?.ifEmpty { listOf(60f, 90f, 120f) } ?: listOf(60f, 90f, 120f)
    }

    private fun effHudDensity(): Float {
        val dm = resources.displayMetrics
        val fontScale = resources.configuration.fontScale
        return com.noir.lynx.designsystem.theme.LynxDisplayScale.computeDensity(
            context = this,
            systemDensity = androidx.compose.ui.unit.Density(dm.density, fontScale),
            mode = com.noir.lynx.designsystem.theme.LynxDisplayScale.MODE_STABILIZED
        ).density
    }

    @Suppress("DEPRECATION")
    private fun updateBounds() {
        val density = effHudDensity()
        val hudPrefs = if (::preferences.isInitialized) preferences.read() else HudPreferences()
        val bounds = readHudPanelBounds(
            windows = windows,
            root = view?.rootWindowInsets,
            bypassCutout = hudPrefs.osdBypassCutout,
            bypassStatusBar = hudPrefs.osdBypassStatusBar
        )
        safeLeft = bounds.left; safeRight = bounds.rightInset; safeTop = bounds.top
        safeWidth = bounds.width; safeHeight = bounds.height
        screenWidth = bounds.fullWidth
        screenHeight = bounds.fullHeight
        if (::controller.isInitialized && screenWidth > 0 && screenHeight > 0) {
            controller.skipRunner.screenWidth = screenWidth
            controller.skipRunner.screenHeight = screenHeight
        }
        val rotated = viewport.value.landscape != (safeWidth > safeHeight)
        viewport.value = HudViewport(safeWidth / density, safeHeight / density)
        if (rotated && !open.value) params?.y = safeTop + (safeHeight * getSavedHandleYFraction()).roundToInt()
        com.noir.lynx.feature.floating.StandaloneApps.viewportChanged()
        clamp()
        autoSkipWindow?.updateBounds()
        rtssOsdWindow?.updateBounds()
    }

    private fun publishSidebarBounds() {
        if (!::controller.isInitialized) return
        val v = view
        if (v == null || !v.isAttachedToWindow || v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0) {
            controller.skipRunner.updateOverlayRect("hud_sidebar", null)
            return
        }
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        controller.skipRunner.updateOverlayRect(
            "hud_sidebar",
            GenshinSkipEngine.OverlayRect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
        )
    }

    private fun updateExclusionRects(v: View) {
        if (Build.VERSION.SDK_INT >= 29) {
            v.systemGestureExclusionRects = if (activeModeFlow.value == 0 && !open.value && v.width > 0 && v.height > 0) {
                val grip = (48f * resources.displayMetrics.density).roundToInt().coerceAtMost(v.width)
                listOf(if (dockRight.value) Rect(v.width - grip, 0, v.width, v.height) else Rect(0, 0, grip, v.height))
            } else {
                emptyList()
            }
        }
    }

    private fun getSavedHandleYFraction(): Float {
        val pref = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
        val isLandscape = viewport.value.landscape || (screenWidth > screenHeight && screenWidth > 0)
        val key = if (isLandscape) "hud_y_landscape_fraction" else "hud_y_portrait_fraction"
        val defaultFraction = if (isLandscape) 0.28f else 0.40f
        return pref.getFloat(key, defaultFraction).coerceIn(0.05f, 0.95f)
    }

    private fun getSavedHandleXFraction(): Float {
        val pref = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
        val isLandscape = viewport.value.landscape || (screenWidth > screenHeight && screenWidth > 0)
        val key = if (isLandscape) "hud_handle_x_land" else "hud_handle_x_port"
        return pref.getFloat(key, 0.02f).coerceIn(0f, 1f)
    }

    private fun isFreeFloatActive(): Boolean =
        osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleFreeFloat

    private fun executeHandleAction(action: String) {
        when (action) {
            "sidebar" -> open.value = true
            "osd" -> preferences.pin(!preferences.read().pinned)
            "click_through" -> toggleActiveOsdClickThrough(autoCloseOnUnlock = false)
            "snap" -> {
                val snap = rendered.value
                val fps = snap[HudMetric.FPS].text()
                val soc = snap[HudMetric.SOC_TEMP].text()
                val ram = snap[HudMetric.RAM_USED].text()
                val summary = "FPS $fps · SoC ${soc}°C · RAM ${ram}G"
                getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).edit()
                    .putString("hud_last_osd_snapshot", "${System.currentTimeMillis()}|$summary")
                    .apply()
                mainHandler.post {
                    val toastMsg = com.noir.lynx.core.locale.localizeUiText(
                        com.noir.lynx.core.locale.AppLocale.wrap(this@LynxFloatingHudService),
                        "Snapshot OSD: $summary"
                    )
                    android.widget.Toast.makeText(this@LynxFloatingHudService, toastMsg, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            "screenshot" -> {
                val v = view
                controller.screenshot(
                    hide = { hidden -> v?.visibility = if (hidden) View.INVISIBLE else View.VISIBLE },
                    onCaptured = { uri -> HudGamingAddins.current?.screenshotPreview?.show(uri) }
                )
            }
            "record" -> {
                val rec = HudGamingAddins.current?.recorder
                if (rec?.state?.value?.busy == true) rec.stop() else rec?.start()
            }
            "ram" -> controller.boostRam(rendered.value.packageName)
            "autoskip" -> preferences.setAutoSkipEnabled(!preferences.read().autoSkipEnabled)
            "focus" -> controller.toggleFocus()
            "hide_temp" -> {
                val until = System.currentTimeMillis() + 30_000L
                tempHideUntilMs.value = until
                mainHandler.postDelayed({
                    if (tempHideUntilMs.value <= System.currentTimeMillis()) {
                        tempHideUntilMs.value = 0L
                    }
                }, 30_150L)
            }
        }
    }

    private fun toggleActiveOsdClickThrough(autoCloseOnUnlock: Boolean) {
        val prefsNow = preferences.read()
        val fg = foregroundPkg.value
        val eff = osdOverrideStore.resolveEffectiveConfig(prefsNow, fg)
        val nextClickThrough = !eff.clickThrough
        if (osdOverrideStore.hasOverride(fg)) {
            osdOverrideStore.saveOverride(fg, eff.copy(clickThrough = nextClickThrough))
        } else {
            preferences.setOsdClickThrough(nextClickThrough)
        }
        if (autoCloseOnUnlock && !nextClickThrough) {
            open.value = false
        }
    }

    private fun applySavedHandleY() {
        if (isDrawerDragging || handleDragging.value || activeModeFlow.value != 0 || open.value) return
        val v = view ?: return
        val p = params ?: return
        val density = effHudDensity()
        val handleHeight = if (v.height in 1..(120f * density).toInt()) v.height else (72f * density).roundToInt()
        val handleWidth = if (v.width in 1..(120f * density).toInt()) v.width else (48f * density).roundToInt()
        val maxY = (safeTop + safeHeight - handleHeight).coerceAtLeast(safeTop)
        val nextY = (safeTop + safeHeight * getSavedHandleYFraction()).roundToInt().coerceIn(safeTop, maxY)
        val freeFloat = isFreeFloatActive()
        val nextGravity = if (freeFloat) Gravity.TOP or Gravity.LEFT else Gravity.TOP or if (dockRight.value) Gravity.RIGHT else Gravity.LEFT
        val nextX = if (freeFloat) {
            val maxX = (safeLeft + safeWidth - handleWidth).coerceAtLeast(safeLeft)
            (safeLeft + (maxX - safeLeft) * getSavedHandleXFraction()).roundToInt().coerceIn(safeLeft, maxX)
        } else {
            if (dockRight.value) safeRight else safeLeft
        }
        if (p.y != nextY || p.x != nextX || p.gravity != nextGravity) {
            p.gravity = nextGravity
            p.x = nextX
            p.y = nextY
            runCatching { windows.updateViewLayout(v, p) }
            updateExclusionRects(v)
            publishSidebarBounds()
        }
    }

    private fun clamp() {
        if (isDrawerDragging || handleDragging.value) return
        val v = view ?: return
        val p = params ?: return
        val nextGravity: Int
        val nextX: Int
        val nextY: Int
        val density = effHudDensity()
        if (activeModeFlow.value == 0) {
            val freeFloat = isFreeFloatActive()
            if (open.value) {
                nextGravity = Gravity.TOP or if (dockRight.value) Gravity.RIGHT else Gravity.LEFT
                nextX = if (dockRight.value) safeRight else safeLeft
                nextY = viewport.value.panelTop(safeTop, safeHeight, density, getSavedHandleYFraction())
            } else if (freeFloat) {
                val handleHeight = if (v.height in 1..(120f * density).toInt()) v.height else (72f * density).roundToInt()
                val handleWidth = if (v.width in 1..(120f * density).toInt()) v.width else (48f * density).roundToInt()
                val maxX = (safeLeft + safeWidth - handleWidth).coerceAtLeast(safeLeft)
                val maxY = (safeTop + safeHeight - handleHeight).coerceAtLeast(safeTop)
                nextGravity = Gravity.TOP or Gravity.LEFT
                nextX = (safeLeft + (maxX - safeLeft) * getSavedHandleXFraction()).roundToInt().coerceIn(safeLeft, maxX)
                nextY = (safeTop + safeHeight * getSavedHandleYFraction()).roundToInt().coerceIn(safeTop, maxY)
            } else {
                nextGravity = Gravity.TOP or if (dockRight.value) Gravity.RIGHT else Gravity.LEFT
                nextX = if (dockRight.value) safeRight else safeLeft
                val handleHeight = if (v.height in 1..(120f * density).toInt()) v.height else (72f * density).roundToInt()
                val maxY = (safeTop + safeHeight - handleHeight).coerceAtLeast(safeTop)
                nextY = (safeTop + safeHeight * getSavedHandleYFraction()).roundToInt().coerceIn(safeTop, maxY)
            }
        } else {
            nextGravity = Gravity.TOP or Gravity.LEFT
            val maxX = (safeLeft + safeWidth - v.width).coerceAtLeast(safeLeft)
            nextX = p.x.coerceIn(safeLeft, maxX)
            nextY = p.y.coerceIn(safeTop, (safeTop + safeHeight - v.height).coerceAtLeast(safeTop))
        }

        val nextWidth = if (activeModeFlow.value == 0 && open.value) (viewport.value.panelWidth * density).roundToInt()
            else WindowManager.LayoutParams.WRAP_CONTENT
        val nextHeight = if (activeModeFlow.value == 0 && open.value && viewport.value.landscape) safeHeight.coerceAtLeast(1)
            else WindowManager.LayoutParams.WRAP_CONTENT
        if (p.gravity != nextGravity || p.x != nextX || p.y != nextY || p.width != nextWidth || p.height != nextHeight) {
            p.width = nextWidth
            p.height = nextHeight
            p.gravity = nextGravity
            p.x = nextX
            p.y = nextY
            runCatching { windows.updateViewLayout(v, p) }
        }
        updateExclusionRects(v)
        publishSidebarBounds()
    }

    private fun dragClassic(dx: Float, dy: Float) {
        val p = params ?: return
        val v = view ?: return
        val maxX = (safeLeft + safeWidth - v.width).coerceAtLeast(safeLeft)
        val maxY = (safeTop + safeHeight - v.height).coerceAtLeast(safeTop)
        p.gravity = Gravity.TOP or Gravity.LEFT
        p.x = (p.x + dx.toInt()).coerceIn(safeLeft, maxX)
        p.y = (p.y + dy.toInt()).coerceIn(safeTop, maxY)
        runCatching { windows.updateViewLayout(v, p) }
        savePositionPrefs()
        publishSidebarBounds()
    }

    private fun savePositionPrefs() {
        val p = params ?: return
        val isLandscape = viewport.value.landscape || (screenWidth > screenHeight && screenWidth > 0)
        val yKey = if (isLandscape) "hud_y_landscape_fraction" else "hud_y_portrait_fraction"
        val xKey = if (isLandscape) "hud_handle_x_land" else "hud_handle_x_port"
        val pref = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).edit()
        val fg = foregroundPkg.value
        val eff = osdOverrideStore.resolveEffectiveConfig(preferences.read(), fg)
        if (activeModeFlow.value == 0) {
            if (!open.value) {
                val fracY = ((p.y - safeTop).toFloat() / safeHeight.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                pref.putFloat(yKey, fracY)
                if (eff.handleFreeFloat) {
                    val handleW = (view?.width ?: 48).coerceAtLeast(1)
                    val usableW = (safeWidth - handleW).coerceAtLeast(1)
                    val fracX = ((p.x - safeLeft).toFloat() / usableW).coerceIn(0f, 1f)
                    pref.putFloat(xKey, fracX)
                }
                if (eff.handleDockSide == "global" || !osdOverrideStore.hasOverride(fg)) {
                    pref.putBoolean("hud_dock_right", dockRight.value)
                } else {
                    osdOverrideStore.saveOverride(fg, eff.copy(handleDockSide = if (dockRight.value) "right" else "left"))
                }
            }
        } else {
            val frac = ((p.y - safeTop).toFloat() / safeHeight.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
            pref.putFloat(yKey, frac)
            pref.putInt("hud_x", p.x)
            pref.putBoolean("hud_dock_right", dockRight.value)
        }
        pref.apply()
    }

    private fun createAutoSkipOverlay() {
        val perGameStore = HudPerGameConfigStore(this)
        val visible = combine(foregroundPkg, preferences.changes, interactive) { pkg, prefs, isInteractive ->
            if (pkg.isNotBlank() && controller.currentPackage != pkg) controller.currentPackage = pkg
            if (pkg.isNotBlank() && controller.skipRunner.currentForegroundPackage != pkg) {
                controller.skipRunner.currentForegroundPackage = pkg
            }
            val syncedJson = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
                .readSyncedProfileJson(prefs.autoSkipProfilesJson, pkg)
            val perGameEnabled = when {
                syncedJson != null && pkg.isNotBlank() && syncedJson.has("autoskip_en") && !syncedJson.isNull("autoskip_en") ->
                    syncedJson.optBoolean("autoskip_en")
                pkg.isNotBlank() -> perGameStore.load(pkg).autoSkipEnabled
                else -> null
            }
            val packPkgs = com.noir.lynx.feature.hud.autoskip.VisionPackStore.allPackages(this)
            val supported = GenshinSkipEngine.isGameSupported(pkg, prefs.autoSkipCustomPackages, packPkgs)
            val defaultEnabled = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
                .defaultEnabledWhenUnset(pkg, prefs.autoSkipCustomPackages)
            val enabledForPkg = prefs.autoSkipEnabled && supported && (perGameEnabled ?: defaultEnabled)
            enabledForPkg && isInteractive && pkg.isNotBlank() && !isLauncherOrSystemPackage(pkg)
        }.distinctUntilChanged()
        autoSkipWindow = HudAutoSkipWindow(
            this, scope, this, this, controller.isSkipping,
            controller.isPaused, visible, controller::toggleAutoSkip,
            mode = controller.autoSkipMode, executing = controller.autoSkipExecuting,
            onTouchInteracting = { touching, wasDrag -> controller.skipRunner.onOverlayTouchChanged(touching, wasDrag) },
            shouldRecoverCancelledTap = { controller.skipRunner.shouldRecoverCancelledTap() },
            onBoundsChanged = { rect -> controller.skipRunner.updateOverlayRect("autoskip_badge", rect) }
        )
    }

    private fun createMagicPinOverlay() {
        val comboManager = HudGamingAddins.current?.comboManager
        if (comboManager != null) {
            comboRecorderWindow = com.noir.lynx.feature.hud.overlay.HudComboRecorderWindow(
                context = this,
                scope = scope,
                lifecycle = this,
                savedState = this,
                comboManager = comboManager,
                onClosePlacer = { reopen -> if (reopen) open.value = true }
            )

            comboTriggersOverlay = com.noir.lynx.feature.hud.overlay.HudComboTriggersOverlay(
                context = this,
                scope = scope,
                lifecycle = this,
                savedState = this,
                comboManager = comboManager,
                isHudOpenFlow = open
            )
        }
        betaRecorderWindow = com.noir.lynx.feature.hud.overlay.HudAutoSkipBetaRecorderWindow(
            context = this,
            scope = scope,
            lifecycle = this,
            savedState = this,
            preferencesStore = preferences,
            onFinished = { reopen -> if (reopen) open.value = true }
        )
    }

    private fun createRtssOsdOverlay() {
        val coreState = combine(interactive, pinMiniFpsFlow, activeModeFlow) { a, b, c -> Triple(a, b, c) }
        val visible = combine(
            coreState,
            foregroundPkg,
            preferences.changes,
            osdOverrideStore.versionFlow
        ) { (isInteractive, isPinned, mode), fgPkg, p, _ ->
            val eff = osdOverrideStore.resolveEffectiveConfig(p, fgPkg)
            val hideAtHome = eff.autoHideLauncher && !p.osdLiveTestActive && fgPkg.isBlank()
            isInteractive && (isPinned || p.osdLiveTestActive) && mode == 0 && !hideAtHome && !p.osdSuppressLive
        }.distinctUntilChanged()
        rtssOsdWindow = HudRtssOsdWindow(
            context = this,
            scope = scope,
            lifecycle = this,
            savedState = this,
            snapshotFlow = rendered,
            preferencesStore = preferences,
            overrideStore = osdOverrideStore,
            foregroundPkgFlow = foregroundPkg,
            localeVersion = localeVersion,
            visible = visible,
            onHideRequested = { preferences.pin(false) }
        )
    }

    private fun createOverlay() {
        val pref = getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
        val initial = getSavedHandleYFraction()
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = WINDOW_TITLE
            applyFullscreenOverlayWindowFlags(this)
            gravity = Gravity.TOP or if (dockRight.value) Gravity.RIGHT else Gravity.LEFT
            x = if (dockRight.value) safeRight else safeLeft
            y = safeTop + (safeHeight * initial).roundToInt()
        }
        val cv = ComposeView(AppLocale.wrap(this)).also { composeView = it }
        val host = HudSidebarHostView(
            context = this,
            sidebar = { activeModeFlow.value == 0 }, expanded = { open.value }, right = { dockRight.value },
            paged = { false },
            onOpen = { open.value = it },
            onDragStart = {
                dragStartY = params?.y ?: safeTop
                dragStartX = params?.x ?: safeLeft
            },
            onDrag = { dx, dy, rawX ->
                val p = params
                val v = view
                if (p != null && v != null) {
                    val freeFloat = isFreeFloatActive()
                    val handleW = v.width.coerceAtLeast(1)
                    val handleH = v.height.coerceAtLeast(1)
                    if (freeFloat) {
                        val maxX = (safeLeft + safeWidth - handleW).coerceAtLeast(safeLeft)
                        val maxY = (safeTop + safeHeight - handleH).coerceAtLeast(safeTop)
                        p.gravity = Gravity.TOP or Gravity.LEFT
                        p.x = (dragStartX + dx.toInt()).coerceIn(safeLeft, maxX)
                        p.y = (dragStartY + dy.toInt()).coerceIn(safeTop, maxY)
                        val midRight = p.x + handleW / 2 > safeLeft + safeWidth / 2
                        if (midRight != dockRight.value) {
                            dockRight.value = midRight
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        }
                    } else {
                        val prevRight = dockRight.value
                        val nextRight = if (prevRight) rawX >= safeLeft + safeWidth * .42f else rawX > safeLeft + safeWidth * .58f
                        dockRight.value = nextRight
                        if (nextRight != prevRight) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        }
                        p.gravity = Gravity.TOP or if (nextRight) Gravity.RIGHT else Gravity.LEFT
                        p.x = if (nextRight) safeRight else safeLeft
                        p.y = (dragStartY + dy.toInt()).coerceIn(safeTop, (safeTop + safeHeight - handleH).coerceAtLeast(safeTop))
                    }
                    runCatching { windows.updateViewLayout(v, p) }
                    publishSidebarBounds()
                }
            },
            onDragEnd = { savePositionPrefs(); clamp() },
            onDrawerDragStart = {
                controller.skipRunner.setHudOpenImmediate(true)
                val p = params ?: return@HudSidebarHostView
                val v = view ?: return@HudSidebarHostView
                val effD = effHudDensity()
                val panelWidthPx = (viewport.value.panelWidth * effD).roundToInt()
                val offscreenX = if (dockRight.value) panelWidthPx.toFloat() else -panelWidthPx.toFloat()

                isDrawerDragging = true
                cv.animate().cancel()
                cv.translationX = offscreenX

                if (p.y > safeTop + 2) {
                    val isLandscape = viewport.value.landscape || (screenWidth > screenHeight && screenWidth > 0)
                    val key = if (isLandscape) "hud_y_landscape_fraction" else "hud_y_portrait_fraction"
                    val frac = ((p.y - safeTop).toFloat() / safeHeight.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                    getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).edit()
                        .putFloat(key, frac)
                        .putBoolean("hud_dock_right", dockRight.value)
                        .apply()
                }

                p.width = panelWidthPx
                p.height = if (viewport.value.landscape) safeHeight.coerceAtLeast(1) else WindowManager.LayoutParams.WRAP_CONTENT
                p.y = viewport.value.panelTop(safeTop, safeHeight, effD, getSavedHandleYFraction())
                runCatching { windows.updateViewLayout(v, p) }

                open.value = true
            },
            onDrawerDrag = { inwardPx ->
                val effD = effHudDensity()
                val panelWidthPx = (viewport.value.panelWidth * effD).roundToInt()
                val remaining = (panelWidthPx - inwardPx).coerceIn(0f, panelWidthPx.toFloat())
                cv.translationX = if (dockRight.value) remaining else -remaining
            },
            onDrawerRelease = { inwardPx, inwardVel ->
                val effD = effHudDensity()
                val panelWidthPx = (viewport.value.panelWidth * effD).roundToInt()
                val snapOpen = inwardVel > 900f || (inwardVel > -500f && inwardPx >= panelWidthPx * 0.38f)
                val offscreenX = if (dockRight.value) panelWidthPx.toFloat() else -panelWidthPx.toFloat()

                cv.animate().cancel()
                if (snapOpen) {
                    cv.animate()
                        .translationX(0f)
                        .setDuration(160)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction {
                            isDrawerDragging = false
                            open.value = true
                        }
                        .start()
                } else {
                    cv.animate()
                        .translationX(offscreenX)
                        .setDuration(160)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction {
                            cv.translationX = 0f
                            isDrawerDragging = false
                            open.value = false
                        }
                        .start()
                }
            },
            onDrawerCloseDrag = { outwardPx ->
                val effD = effHudDensity()
                val panelWidthPx = (viewport.value.panelWidth * effD).roundToInt()
                val clamped = outwardPx.coerceIn(0f, panelWidthPx.toFloat())
                cv.translationX = if (dockRight.value) clamped else -clamped
            },
            onDrawerCloseRelease = { outwardPx, outwardVel ->
                val effD = effHudDensity()
                val panelWidthPx = (viewport.value.panelWidth * effD).roundToInt()
                val snapClose = outwardVel > 900f || (outwardVel > -500f && outwardPx >= panelWidthPx * 0.30f)
                val offscreenX = if (dockRight.value) panelWidthPx.toFloat() else -panelWidthPx.toFloat()

                cv.animate().cancel()
                if (snapClose) {
                    cv.animate()
                        .translationX(offscreenX)
                        .setDuration(160)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction {
                            cv.translationX = 0f
                            isDrawerDragging = false
                            open.value = false
                        }
                        .start()
                } else {
                    cv.animate()
                        .translationX(0f)
                        .setDuration(160)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction {
                            isDrawerDragging = false
                        }
                        .start()
                }
            },
            onBoundsChanged = { view?.let { updateExclusionRects(it) }; clamp(); publishSidebarBounds() },
            onTouchInteracting = { touching -> controller.skipRunner.onOverlayTouchChanged(touching, wasDrag = false) },
            shouldCloseOnOutsideTouch = { !isDrawerDragging && !controller.skipRunner.isSyntheticTapWindow() },
            singleTapAction = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleSingleTapAction },
            doubleTapAction = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleDoubleTapAction },
            longPressAction = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleLongPressAction },
            swipeInAction = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleSwipeInAction },
            isFreeFloat = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleFreeFloat },
            isLocked = { osdOverrideStore.resolveEffectiveConfig(preferences.read(), foregroundPkg.value).handleLocked },
            onExecuteAction = { action -> executeHandleAction(action) },
            onDragStateChanged = { dragging -> handleDragging.value = dragging },
            onHandleTouch = { handleTouchNonce.value += 1 }
        ).apply {
            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    imeVisible.value = insets.isVisible(android.view.WindowInsets.Type.ime())
                }
                insets
            }
            setViewTreeLifecycleOwner(this@LynxFloatingHudService)
            setViewTreeSavedStateRegistryOwner(this@LynxFloatingHudService)
            addView(
                cv,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
            setOnApplyWindowInsetsListener { _, insets -> post { updateBounds() }; insets }
        }
        cv.setContent {
            val locVer by localeVersion.collectAsState()
            val localizedContext = remember(locVer) { AppLocale.wrap(this@LynxFloatingHudService) }
            val localizedConfig = remember(locVer, localizedContext) { localizedContext.resources.configuration }
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            val hudDensity = remember(localizedContext, baseDensity.density, baseDensity.fontScale, localizedConfig.densityDpi, localizedConfig.orientation) {
                com.noir.lynx.designsystem.theme.LynxDisplayScale.computeDensity(
                    context = localizedContext,
                    systemDensity = baseDensity,
                    mode = com.noir.lynx.designsystem.theme.LynxDisplayScale.MODE_STABILIZED
                )
            }
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                androidx.compose.ui.platform.LocalDensity provides hudDensity
            ) {
            val mode by activeModeFlow.collectAsState()
            val expanded by open.collectAsState()
            val isDockRight by dockRight.collectAsState()

            if (mode == 0 && !expanded) {
                // Ultra-low-overhead collapsed edge handle: pinned RTSS OSD runs in its own click-through window.
                val livePrefs by preferences.changes.collectAsState(initial = preferences.read())
                val fgPkg by foregroundPkg.collectAsState()
                val ovVer by osdOverrideStore.versionFlow.collectAsState(initial = 0)
                val tNonce by handleTouchNonce.collectAsState()
                val isDraggingNow by handleDragging.collectAsState()
                val addinsRef = HudGamingAddins.current
                val fallbackGlowFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<com.noir.lynx.feature.hud.addins.HudGlowPulseEvent?>(null) }
                val activeGlowPulse by (addinsRef?.sidebarGlowPulse ?: fallbackGlowFlow).collectAsState()
                DisposableEffect(mode, expanded, addinsRef) {
                    addinsRef?.sidebarHandleVisible = true
                    onDispose { addinsRef?.sidebarHandleVisible = false }
                }
                val effCfg = remember(livePrefs, fgPkg, ovVer) {
                    osdOverrideStore.resolveEffectiveConfig(livePrefs, fgPkg)
                }
                HudTheme {
                    SidekickEdgeTab(
                        dockRight = isDockRight,
                        handleWidthDp = effCfg.handleWidthDp,
                        handleLengthDp = effCfg.handleLengthDp,
                        handleOpacityPct = effCfg.handleOpacityPct,
                        handleColorHex = effCfg.handleColorHex,
                        handleFadeSec = effCfg.handleFadeSec,
                        freeFloat = effCfg.handleFreeFloat,
                        dragging = isDraggingNow,
                        locked = effCfg.handleLocked,
                        touchNonce = tNonce,
                        glowPulse = activeGlowPulse
                    )
                }
            } else {

            val sample by rendered.collectAsState()
            val size by viewport.collectAsState()
            val style by activeStyleFlow.collectAsState()
            val action by controller.actions.collectAsState()
            val apps by controller.apps.collectAsState()
            val supported by rates.collectAsState()
            val bypassStatus by controller.bypassStatus.collectAsState()
            val focusActive by controller.focusActive.collectAsState()
            val benchmarkState by controller.benchmarkState.collectAsState()
            val touchStatus by controller.touchStatus.collectAsState()
            val shieldStatus by controller.shieldStatus.collectAsState()
            val brightnessLocked by controller.brightnessLocked.collectAsState()
            val timerRemainingSec by controller.timerRemainingSec.collectAsState()
            val timerActivePreset by controller.timerActivePreset.collectAsState()
            val isSkipping by controller.isSkipping.collectAsState()
            val isPaused by controller.isPaused.collectAsState()
            val isTappingLive by controller.autoSkipExecuting.collectAsState()
            val autoSkipMode by controller.autoSkipMode.collectAsState()
            val livePrefsExpanded by preferences.changes.collectAsState(initial = preferences.read())
            val fgPkgExpanded by foregroundPkg.collectAsState()
            val ovVerExpanded by osdOverrideStore.versionFlow.collectAsState(initial = 0)
            val effExpandedCfg = remember(livePrefsExpanded, fgPkgExpanded, ovVerExpanded) {
                osdOverrideStore.resolveEffectiveConfig(livePrefsExpanded, fgPkgExpanded)
            }
            val hiddenTiles = remember(effExpandedCfg.drawerHiddenTilesCsv) {
                com.noir.lynx.feature.hud.ui.HudOsdPolicy.parseHiddenTiles(effExpandedCfg.drawerHiddenTilesCsv)
            }

            if (true) {
                HudSidebar(
                    snapshot = sample,
                    viewport = size,
                    open = expanded,
                    preferences = preferences,
                    action = action,
                    apps = apps,
                    rates = supported,
                    onOpen = { open.value = it },
                    panelBgOpacityPct = effExpandedCfg.drawerBgOpacityPct,
                    osdClickThrough = effExpandedCfg.clickThrough,
                    onToggleOsdClickThrough = { toggleActiveOsdClickThrough(autoCloseOnUnlock = true) },
                    hiddenTileKeys = hiddenTiles,
                    onCloseFloatingWindows = { com.noir.lynx.feature.floating.StandaloneApps.closeWindows() },
                    onProfile = { profile -> controller.profile(profile, sample.packageName.takeIf { it.isNotBlank() }) },
                    onHz = { targetHz ->
                        controller.refresh(targetHz, supported.ifEmpty { listOf(60f, 90f, 120f) }, targetDisplay()) {
                            updateDisplay()
                            val cur: Float? = try {
                                kotlinx.coroutines.runBlocking { com.noir.lynx.data.LynxDisplayRepository.readDisplayRefreshRate().toFloat() }
                            } catch (_: Throwable) { null }
                            if (cur != null && kotlin.math.abs(cur - targetHz) < 1.0f) cur else hz.value.value?.toFloat()
                        }
                    },
                    onCapture = {
                        controller.screenshot(
                            hide = { hidden -> host.visibility = if (hidden) View.INVISIBLE else View.VISIBLE },
                            onCaptured = { uri ->
                                HudGamingAddins.current?.screenshotPreview?.show(uri)
                            }
                        )
                    },
                    onApp = controller::launch,
                    onStop = { stopHudByUser() },
                    onBoostRam = { controller.boostRam(sample.packageName) },
                    dockRight = isDockRight,
                    bypassStatus = bypassStatus,
                    focusActive = focusActive,
                    onToggleFocus = controller::toggleFocus,
                    onSetFocus = controller::setFocusEnabled,
                    benchmarkState = benchmarkState,
                    onStartBenchmark = { controller.startBenchmark60s(sample.packageName) },
                    onCancelBenchmark = controller::cancelBenchmark,
                    onToggleBypass = controller::setBypass,
                    onRefreshBypass = controller::refreshBypassStatus,
                    onSetBypassThreshold = controller::setBypassThreshold,
                    onProbeNetwork = controller::probeNetwork,
                    touchStatus = touchStatus,
                    shieldStatus = shieldStatus,
                    brightnessLocked = brightnessLocked,
                    onToggleTouchBoost = controller::setTouchBoost,
                    onToggleHeadsUpShield = controller::setHeadsUpShield,
                    onSelectFocusLevel = controller::setFocusLevel,
                    onToggleBrightnessLock = controller::setBrightnessLock,
                    onToggleAwake = controller::setAwake,
                    timerRemainingSec = timerRemainingSec,
                    timerActivePreset = timerActivePreset,
                    onSetTimer = controller::startCooldownTimer,
                    isSkipping = isSkipping,
                    isPaused = isPaused,
                    isTappingLive = isTappingLive,
                    autoSkipMode = autoSkipMode,
                    onSetAutoSkipMode = controller::setAutoSkipMode,
                    onToggleAutoSkip = controller::toggleAutoSkip,
                    foregroundPkg = fgPkgExpanded,
                    onStartBetaRecord = {
                        val pkg = fgPkgExpanded
                        if (pkg.isNotBlank() && !isLauncherOrSystemPackage(pkg)) {
                            controller.stopAutoSkip()
                            open.value = false
                            val label = runCatching {
                                packageManager.getApplicationLabel(
                                    packageManager.getApplicationInfo(pkg, 0)
                                ).toString()
                            }.getOrDefault(pkg.substringAfterLast('.'))
                            mainHandler.postDelayed({
                                betaRecorderWindow?.start(pkg, label)
                            }, 160L)
                        } else {
                            android.widget.Toast.makeText(
                                this@LynxFloatingHudService,
                                "Buka game terlebih dahulu sebelum mulai merekam",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    sceneResult = controller.lastSceneSnapshot.collectAsState().value,
                    dryRunResult = controller.lastVisionDryRun.collectAsState().value,
                    onDryRunVisionPack = {
                        host.visibility = View.INVISIBLE
                        mainHandler.postDelayed({
                            controller.triggerVisionPackDryRun()
                            mainHandler.postDelayed({ host.visibility = View.VISIBLE }, 220L)
                        }, 160L)
                    },
                    onSnapshotScene = { category ->
                        host.visibility = View.INVISIBLE
                        mainHandler.postDelayed({
                            controller.triggerSceneSnapshot(category) { dir ->
                                host.visibility = View.VISIBLE
                                android.widget.Toast.makeText(
                                    this@LynxFloatingHudService,
                                    com.noir.lynx.core.locale.localizeUiText(
                                        this@LynxFloatingHudService,
                                        "📸 Snapshot [${category.displayLabel}] tersimpan di $dir"
                                    ),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }, 180L)
                    }
                )
            }
            }
            }
        }
        view = host
        runCatching { windows.addView(host, params); updateDisplay() }.onFailure { stopSelf() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateBounds(); updateDisplay()
        if (!open.value) params?.y = safeTop + (safeHeight * getSavedHandleYFraction()).roundToInt()
        view?.post { clamp(); params?.let { p -> runCatching { windows.updateViewLayout(view, p) } } }
        autoSkipWindow?.updateBounds()
        rtssOsdWindow?.updateBounds()
    }

    private fun stopHudByUser() {
        stoppedForAutoExit = true
        runCatching {
            getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
                .edit()
                .putBoolean("hud_user_enabled", false)
                .apply()
        }
        stopSelf()
    }

    private fun startNotification() {
        startForeground(8801, hudForegroundNotification(AppLocale.wrap(this), CHANNEL, Intent(this, javaClass).setAction(ACTION_STOP)))
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (registered) unregisterReceiver(screenReceiver)
        if (profileSyncRegistered) {
            runCatching { unregisterReceiver(profileSyncReceiver) }
            profileSyncRegistered = false
        }
        if (windowControlRegistered) {
            runCatching { unregisterReceiver(windowControlReceiver) }
            windowControlRegistered = false
        }
        if (localeReceiverRegistered) {
            runCatching { unregisterReceiver(localeReceiver) }
            localeReceiverRegistered = false
        }
        dockPrefListener?.let { listener ->
            runCatching { getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(listener) }
            dockPrefListener = null
        }
        if (::displays.isInitialized) displays.unregisterDisplayListener(displayListener)
        com.noir.lynx.feature.floating.StandaloneApps.destroy()
        scope.cancel()
        if (::controller.isInitialized) {
            // Wait (bounded) for session restores to commit before Process.killProcess terminates :hud
            runCatching {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(1200L) {
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            controller.restoreDisplay()
                        }
                    }
                }
            }
        }
        LynxFreeformManager.destroy()
        view?.let {
            runCatching { windows.removeView(it) }
            ((it as? ViewGroup)?.getChildAt(0) as? ComposeView)?.disposeComposition()
        }
        view = null
        composeView = null
        if (::controller.isInitialized) {
            controller.skipRunner.updateOverlayRect("hud_sidebar", null)
            controller.skipRunner.onOverlayTouchChanged(false)
        }
        autoSkipWindow?.close()
        autoSkipWindow = null
        rtssOsdWindow?.close()
        rtssOsdWindow = null
        comboRecorderWindow?.close()
        comboRecorderWindow = null
        comboTriggersOverlay?.close()
        comboTriggersOverlay = null
        betaRecorderWindow?.close()
        betaRecorderWindow = null
        snapshotFlow.value = HudSnapshot()
        runCatching { java.io.File(filesDir, FLAG_FILE_NAME).delete() }
        isRunningFlow.value = false
        runCatching {
            sendBroadcast(Intent(ACTION_HUD_STATE_CHANGED).putExtra(EXTRA_IS_RUNNING, false).setPackage(packageName))
        }
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
        val userPinned = runCatching {
            getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE).getBoolean("hud_user_enabled", false)
        }.getOrDefault(false)
        val totalRamMb = HudMemoryPolicy.readDeviceTotalRamMb()
        if (HudMemoryPolicy.shouldTerminateHudProcessOnStop(totalRamMb, stoppedForAutoExit, userPinned)) {
            Handler(Looper.getMainLooper()).postDelayed({
                android.os.Process.killProcess(android.os.Process.myPid())
            }, 150L)
        }
    }
}
