package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.designsystem.theme.LynxDisplayScale
import com.noir.lynx.feature.hud.data.HudOsdOverrideStore
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.feature.hud.data.HudSnapshot
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_PORT
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_PORT
import com.noir.lynx.feature.hud.autoskip.RootFrameProbeClient
import com.noir.lynx.feature.hud.ui.HudAutoContrast
import com.noir.lynx.feature.hud.ui.HudAutoContrastState
import com.noir.lynx.feature.hud.ui.HudOsdConfig
import com.noir.lynx.feature.hud.ui.HudRtssOsdContent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dedicated WindowManager overlay for the modular RTSS / MangoHud Pin Monitor OSD.
 * Separated from the interactive HUD sidebar so `FLAG_NOT_TOUCHABLE` gives 100% real
 * click-through over game controls without disabling sidebar touch handling.
 */
internal class HudRtssOsdWindow(
    private val context: Context,
    scope: CoroutineScope,
    private val lifecycle: LifecycleOwner,
    private val savedState: SavedStateRegistryOwner,
    private val snapshotFlow: StateFlow<HudSnapshot>,
    private val preferencesStore: HudPreferencesStore,
    private val overrideStore: HudOsdOverrideStore,
    private val foregroundPkgFlow: StateFlow<String>,
    private val localeVersion: StateFlow<Int>,
    visible: Flow<Boolean>,
    private val onHideRequested: () -> Unit
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val rawPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private var bypassCutout = rawPrefs.getBoolean("hud_bypass_cutout", true)
    private var bypassStatusBar = rawPrefs.getBoolean("hud_bypass_status_bar", true)
    private var bounds = readHudBadgeBounds(windows, null, bypassCutout, bypassStatusBar)
    private var landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        baseFlags(clickThrough = true),
        PixelFormat.TRANSLUCENT
    ).apply {
        title = "LynxRtssOsd"
        gravity = Gravity.TOP or Gravity.LEFT
        applyFullscreenOverlayWindowFlags(this)
    }

    private val posPrefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!dragging && attached && key != null && (key.startsWith("hud_osd_x_") || key.startsWith("hud_osd_y_"))) {
            host?.post {
                if (!dragging && attached) {
                    bounds = readHudBadgeBounds(windows, null, bypassCutout, bypassStatusBar)
                    landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
                    restorePosition()
                }
            }
        }
    }

    private var host: FrameLayout? = null
    private var compose: ComposeView? = null
    private var attached = false
    private var currentClickThrough = true
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private val osdScope = scope
    private val autoContrastState = MutableStateFlow(HudAutoContrastState(systemBrightness = readSystemBrightness()))
    private var brightnessObserver: ContentObserver? = null
    private var contrastSamplerJob: Job? = null
    private var frameProbeClient: RootFrameProbeClient? = null
    private val job: Job

    private fun readSystemBrightness(): Float = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            .coerceIn(0, 255) / 255f
    }.getOrDefault(0.5f)

    private fun startBrightnessObserver() {
        if (brightnessObserver != null) return
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                autoContrastState.value = autoContrastState.value.copy(systemBrightness = readSystemBrightness())
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                obs
            )
            brightnessObserver = obs
        }
    }

    private fun stopBrightnessObserver() {
        brightnessObserver?.let { obs ->
            runCatching { context.contentResolver.unregisterContentObserver(obs) }
        }
        brightnessObserver = null
    }

    private fun updateContrastSampler(active: Boolean) {
        if (!active) {
            contrastSamplerJob?.cancel()
            contrastSamplerJob = null
            frameProbeClient?.closeAsync()
            frameProbeClient = null
            autoContrastState.value = HudAutoContrastState(systemBrightness = readSystemBrightness())
            return
        }
        if (contrastSamplerJob?.isActive == true) return
        val client = frameProbeClient ?: RootFrameProbeClient(osdScope).also { frameProbeClient = it }
        contrastSamplerJob = osdScope.launch(Dispatchers.IO) {
            while (isActive) {
                val fg = foregroundPkgFlow.value
                val shouldSample = attached && !dragging && fg.isNotBlank() && fg != context.packageName
                if (shouldSample) {
                    val roiX = params.x
                    val roiY = params.y
                    val roiW = osdWidth()
                    val roiH = osdHeight()
                    val result = runCatching {
                        client.captureFrame { stream ->
                            HudAutoContrast.sampleRawScreencapRoi(
                                stream = stream,
                                roiLeft = roiX,
                                roiTop = roiY,
                                roiWidth = roiW,
                                roiHeight = roiH,
                                hasDataspaceHeader = Build.VERSION.SDK_INT >= 28
                            )
                        }
                    }.getOrNull()
                    if (result != null) {
                        val (lum, std) = result
                        val prev = autoContrastState.value
                        val nextDark = HudAutoContrast.nextUseDarkInk(prev.useDarkInk, lum, std)
                        autoContrastState.value = prev.copy(
                            useDarkInk = nextDark,
                            sampledLuminance = lum,
                            sampledContrastStd = std,
                            systemBrightness = readSystemBrightness()
                        )
                    }
                } else if (fg == context.packageName) {
                    autoContrastState.value = autoContrastState.value.copy(
                        useDarkInk = false,
                        sampledLuminance = null,
                        systemBrightness = readSystemBrightness()
                    )
                }
                delay(1800L)
            }
        }
    }

    private fun baseFlags(clickThrough: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (clickThrough) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun xKey() = if (landscape) "hud_osd_x_land" else "hud_osd_x_port"
    private fun yKey() = if (landscape) "hud_osd_y_land" else "hud_osd_y_port"

    private fun osdWidth(): Int = host?.width?.takeIf { it > 0 } ?: (170f * context.resources.displayMetrics.density).roundToInt()
    private fun osdHeight(): Int = host?.height?.takeIf { it > 0 } ?: (110f * context.resources.displayMetrics.density).roundToInt()

    private fun applyClickThrough(clickThrough: Boolean) {
        currentClickThrough = clickThrough
        params.flags = baseFlags(clickThrough)
        // Android 12+ enforces alpha <= 0.80f on FLAG_NOT_TOUCHABLE overlay windows.
        params.alpha = if (clickThrough) 0.80f else 1.0f
        applyFullscreenOverlayWindowFlags(params)
        val currentHost = host
        if (attached && currentHost != null) {
            runCatching { windows.updateViewLayout(currentHost, params) }
        }
    }

    private fun createHost(): FrameLayout = object : FrameLayout(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (currentClickThrough) return false
            val density = resources.displayMetrics.density
            val dragSlop = maxOf(ViewConfiguration.get(context).scaledTouchSlop.toFloat(), 6f * density)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    super.dispatchTouchEvent(event)
                    // Always claim ACTION_DOWN in Geser mode so ViewRootImpl keeps delivering MOVE/UP
                    // even when zeroChrome hides all clickable child buttons.
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) >= dragSlop) {
                        dragging = true
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                    if (dragging) {
                        val pt = bounds.place(
                            (startX + dx).roundToInt(),
                            (startY + dy).roundToInt(),
                            osdWidth(),
                            osdHeight()
                        )
                        params.x = pt.x
                        params.y = pt.y
                        runCatching { windows.updateViewLayout(this, params) }
                    } else {
                        super.dispatchTouchEvent(event)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasDragging = dragging
                    dragging = false
                    if (wasDragging) {
                        savePosition()
                    } else {
                        super.dispatchTouchEvent(event)
                    }
                    return true
                }
            }
            return true
        }
    }

    private fun restorePosition() {
        val defaultX = if (landscape) OSD_DEFAULT_X_LAND else OSD_DEFAULT_X_PORT
        val defaultY = if (landscape) OSD_DEFAULT_Y_LAND else OSD_DEFAULT_Y_PORT
        val pt = bounds.fromFractions(
            rawPrefs.getFloat(xKey(), defaultX),
            rawPrefs.getFloat(yKey(), defaultY),
            osdWidth(),
            osdHeight()
        )
        params.x = pt.x
        params.y = pt.y
        val currentHost = host
        if (attached && currentHost != null) {
            runCatching { windows.updateViewLayout(currentHost, params) }
        }
    }

    private fun savePosition() {
        val (fx, fy) = bounds.fractions(params.x, params.y, osdWidth(), osdHeight())
        rawPrefs.edit().putFloat(xKey(), fx).putFloat(yKey(), fy).apply()
    }

    private fun attach() {
        if (attached) return
        val initPrefs = preferencesStore.read()
        val initCfg = overrideStore.resolveEffectiveConfig(initPrefs, foregroundPkgFlow.value)
        currentClickThrough = initCfg.clickThrough
        bypassCutout = initCfg.bypassCutout
        bypassStatusBar = initCfg.bypassStatusBar
        params.flags = baseFlags(currentClickThrough)
        params.alpha = if (currentClickThrough) 0.80f else 1.0f
        applyFullscreenOverlayWindowFlags(params)
        val newHost = createHost().apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
        }
        val newCompose = ComposeView(AppLocale.wrap(context)).apply {
            setContent {
                val locVer by localeVersion.collectAsState()
                val localizedContext = remember(locVer) { AppLocale.wrap(context) }
                val localizedConfig = remember(locVer, localizedContext) { localizedContext.resources.configuration }
                val baseDensity = LocalDensity.current
                val hudDensity = remember(
                    localizedContext,
                    baseDensity.density,
                    baseDensity.fontScale,
                    localizedConfig.densityDpi,
                    localizedConfig.orientation
                ) {
                    LynxDisplayScale.computeDensity(
                        context = localizedContext,
                        systemDensity = baseDensity,
                        mode = LynxDisplayScale.MODE_STABILIZED
                    )
                }
                CompositionLocalProvider(
                    LocalContext provides localizedContext,
                    LocalConfiguration provides localizedConfig,
                    LocalDensity provides hudDensity
                ) {
                    val sample by snapshotFlow.collectAsState()
                    val prefs by preferencesStore.changes.collectAsState(initial = initPrefs)
                    val fgPkg by foregroundPkgFlow.collectAsState()
                    val ovVer by overrideStore.versionFlow.collectAsState(initial = 0)
                    val config = remember(prefs, fgPkg, ovVer) {
                        overrideStore.resolveEffectiveConfig(prefs, fgPkg)
                    }
                    val contrastState by autoContrastState.collectAsState()
                    HudRtssOsdContent(
                        snapshot = sample,
                        config = config,
                        disableIdleDim = prefs.osdLiveTestActive,
                        autoContrastState = contrastState,
                        onHide = onHideRequested
                    )
                }
            }
        }
        newHost.addView(newCompose)
        newHost.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (!dragging && (r - l != oldR - oldL || b - t != oldB - oldT)) restorePosition()
        }
        newHost.setOnApplyWindowInsetsListener { _, insets ->
            // Moving via updateViewLayout() re-dispatches window insets; never snap back mid-drag.
            if (!dragging) updateBounds()
            insets
        }
        bounds = readHudBadgeBounds(windows, null, bypassCutout, bypassStatusBar)
        landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
        restorePosition()
        runCatching {
            windows.addView(newHost, params)
            host = newHost
            compose = newCompose
            attached = true
        }.onFailure {
            newCompose.disposeComposition()
        }
    }

    private fun detach() {
        if (!attached && host == null) return
        val currentHost = host
        val currentCompose = compose
        host = null
        compose = null
        attached = false
        if (currentHost != null) {
            runCatching { windows.removeView(currentHost) }
        }
        currentCompose?.disposeComposition()
    }

    init {
        rawPrefs.registerOnSharedPreferenceChangeListener(posPrefListener)
        job = scope.launch {
            combine(
                visible.distinctUntilChanged(),
                preferencesStore.changes,
                foregroundPkgFlow,
                overrideStore.versionFlow
            ) { shouldShow, prefs: HudPreferences, fgPkg: String, _: Int ->
                val eff = overrideStore.resolveEffectiveConfig(prefs, fgPkg)
                listOf(shouldShow, eff.clickThrough, eff.bypassCutout, eff.bypassStatusBar, eff.osdAutoContrastMode)
            }.distinctUntilChanged().collect { tuple ->
                val shouldShow = tuple[0] as Boolean
                val clickThrough = tuple[1] as Boolean
                val nextCutout = tuple[2] as Boolean
                val nextStatus = tuple[3] as Boolean
                val contrastMode = tuple[4] as String
                val boundsModeChanged = bypassCutout != nextCutout || bypassStatusBar != nextStatus
                bypassCutout = nextCutout
                bypassStatusBar = nextStatus
                if (shouldShow) {
                    if (!attached) {
                        attach()
                    } else {
                        if (clickThrough != currentClickThrough) applyClickThrough(clickThrough)
                        if (boundsModeChanged) updateBounds(forceRestore = true)
                        else if (!dragging) restorePosition()
                    }
                    if (contrastMode != HudAutoContrast.MODE_OFF) startBrightnessObserver() else stopBrightnessObserver()
                    updateContrastSampler(contrastMode == HudAutoContrast.MODE_SAMPLE_ROOT)
                } else {
                    stopBrightnessObserver()
                    updateContrastSampler(false)
                    detach()
                }
            }
        }
    }

    fun updateBounds(forceRestore: Boolean = false) {
        val nextBounds = readHudBadgeBounds(windows, null, bypassCutout, bypassStatusBar)
        val nextLandscape = nextBounds.frame.right - nextBounds.frame.left > nextBounds.frame.bottom - nextBounds.frame.top
        val changed = nextBounds != bounds || nextLandscape != landscape
        bounds = nextBounds
        landscape = nextLandscape
        if (attached && !dragging && (forceRestore || changed)) restorePosition()
    }

    fun close() {
        runCatching { rawPrefs.unregisterOnSharedPreferenceChangeListener(posPrefListener) }
        stopBrightnessObserver()
        updateContrastSampler(false)
        job.cancel()
        detach()
    }
}
