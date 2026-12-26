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
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.feature.hud.data.HudSnapshot
import com.noir.lynx.feature.hud.ui.HudOsdConfig
import com.noir.lynx.feature.hud.ui.HudRtssOsdContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    private val localeVersion: StateFlow<Int>,
    visible: Flow<Boolean>,
    private val onHideRequested: () -> Unit
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val rawPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private var bounds = readHudBadgeBounds(windows, null)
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
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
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
    private val job: Job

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
        val currentHost = host
        if (attached && currentHost != null) {
            runCatching { windows.updateViewLayout(currentHost, params) }
        }
    }

    private fun createHost(): FrameLayout = object : FrameLayout(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (currentClickThrough) return false
            val density = resources.displayMetrics.density
            val dragSlop = maxOf(ViewConfiguration.get(context).scaledTouchSlop.toFloat(), 10f * density)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) >= dragSlop) dragging = true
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
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) savePosition()
                    dragging = false
                }
            }
            return if (dragging) true else super.dispatchTouchEvent(event)
        }
    }

    private fun restorePosition() {
        val defaultX = 0.03f
        val defaultY = if (landscape) 0.06f else 0.08f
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
        currentClickThrough = initPrefs.osdClickThrough
        params.flags = baseFlags(currentClickThrough)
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
                    val config = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }
                    HudRtssOsdContent(
                        snapshot = sample,
                        config = config,
                        onHide = onHideRequested
                    )
                }
            }
        }
        newHost.addView(newCompose)
        newHost.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) restorePosition()
        }
        newHost.setOnApplyWindowInsetsListener { _, insets ->
            updateBounds()
            insets
        }
        bounds = readHudBadgeBounds(windows, null)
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
        job = scope.launch {
            combine(
                visible.distinctUntilChanged(),
                preferencesStore.changes
            ) { shouldShow, prefs: HudPreferences ->
                shouldShow to prefs.osdClickThrough
            }.distinctUntilChanged().collect { (shouldShow, clickThrough) ->
                if (shouldShow) {
                    if (!attached) {
                        attach()
                    } else if (clickThrough != currentClickThrough) {
                        applyClickThrough(clickThrough)
                    }
                } else {
                    detach()
                }
            }
        }
    }

    fun updateBounds() {
        bounds = readHudBadgeBounds(windows, null)
        landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
        if (attached) restorePosition()
    }

    fun close() {
        job.cancel()
        detach()
    }
}
