package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.*
import android.widget.FrameLayout
import androidx.compose.runtime.*
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.ui.HudSmartTriggerOverlay
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Owns the badge window only. It cannot start a game or execute a touch sequence. */
internal class HudAutoSkipWindow(
    private val context: Context, scope: CoroutineScope,
    private val lifecycle: LifecycleOwner, private val savedState: SavedStateRegistryOwner,
    private val skipping: StateFlow<Boolean>, private val paused: StateFlow<Boolean>, visible: Flow<Boolean>,
    private val onToggle: () -> Unit,
    private val mode: StateFlow<com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode>? = null,
    private val executing: StateFlow<Boolean>? = null,
    private val onTouchInteracting: (Boolean, Boolean) -> Unit = { _, _ -> },
    private val shouldRecoverCancelledTap: () -> Boolean = { false },
    private val onBoundsChanged: (GenshinSkipEngine.OverlayRect?) -> Unit = {}
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val preferences = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private fun bypassCutout(): Boolean = preferences.getBoolean("hud_bypass_cutout", true)
    private fun bypassStatusBar(): Boolean = preferences.getBoolean("hud_bypass_status_bar", true)
    private var bounds = readHudBadgeBounds(windows, null, bypassCutout(), bypassStatusBar())
    private var landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
    private val alignment = MutableStateFlow(HudBadgePoint(0, 0, 0f, 0f))
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        title = "LynxAutoSkipBadge"; gravity = Gravity.TOP or Gravity.LEFT
        applyFullscreenOverlayWindowFlags(this)
    }
    private var downX = 0f; private var downY = 0f; private var downUptimeMs = 0L
    private var startX = 0; private var startY = 0; private var dragging = false
    private var host: FrameLayout? = null
    private var compose: ComposeView? = null
    private var attached = false
    private val visibilityJob: Job
    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && attached) {
            if (key == "hud_bypass_cutout" || key == "hud_bypass_status_bar") {
                host?.post { updateBounds() }
            } else if (key.startsWith("autoskip_")) {
                host?.post { restore() }
            }
        }
    }

    private fun createHost(): FrameLayout = object : FrameLayout(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val density = resources.displayMetrics.density
            val dragSlop = maxOf(ViewConfiguration.get(context).scaledTouchSlop * 1.6f, 14f * density)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    onTouchInteracting(true, false)
                    downX = event.rawX; downY = event.rawY
                    downUptimeMs = SystemClock.uptimeMillis()
                    startX = params.x; startY = params.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX; val dy = event.rawY - downY
                    if (!dragging && hypot(dx, dy) >= dragSlop) dragging = true
                    if (dragging) move(bounds.place((startX + dx).roundToInt(), (startY + dy).roundToInt(), badgeWidth(), badgeHeight()))
                }
                MotionEvent.ACTION_UP -> {
                    onTouchInteracting(false, dragging)
                    if (dragging) save() else performClick()
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    onTouchInteracting(false, dragging)
                    val elapsed = SystemClock.uptimeMillis() - downUptimeMs
                    if (dragging) {
                        save()
                    } else if (elapsed in 0L..350L && shouldRecoverCancelledTap()) {
                        // Recover single-tap toggle if an in-flight synthetic tap caused InputDispatcher to cancel ACTION_DOWN
                        performClick()
                    }
                    dragging = false
                }
            }
            return true
        }
    }

    private fun attach() {
        if (attached) return
        val newHost = createHost().apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
            setOnClickListener { onToggle() }
        }
        val newCompose = ComposeView(com.noir.lynx.core.locale.AppLocale.wrap(context)).apply {
            setContent {
                val modeState = mode?.collectAsState()?.value
                val tapping = executing?.collectAsState()?.value ?: false
                val active by skipping.collectAsState(); val idle by paused.collectAsState(); val position by alignment.collectAsState()
                if (modeState != null) {
                    HudSmartTriggerOverlay(modeState, isExecuting = tapping, contentAlignment = BiasAlignment(position.edgeX, position.edgeY))
                } else {
                    HudSmartTriggerOverlay(active, idle, contentAlignment = BiasAlignment(position.edgeX, position.edgeY))
                }
            }
        }
        newHost.addView(newCompose)
        newHost.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) restore() else publishBounds()
        }
        newHost.setOnApplyWindowInsetsListener { _, insets -> updateBounds(); insets }
        bounds = readHudBadgeBounds(windows, null, bypassCutout(), bypassStatusBar())
        landscape = bounds.frame.right - bounds.frame.left > bounds.frame.bottom - bounds.frame.top
        restore()
        runCatching {
            windows.addView(newHost, params)
            host = newHost
            compose = newCompose
            attached = true
            newHost.post { publishBounds() }
        }.onFailure {
            newCompose.disposeComposition()
        }
    }

    private fun detach() {
        if (!attached && host == null) return
        onTouchInteracting(false, false)
        onBoundsChanged(null)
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
        preferences.registerOnSharedPreferenceChangeListener(prefListener)
        visibilityJob = scope.launch {
            visible.distinctUntilChanged().collect { shouldShow ->
                if (shouldShow) attach() else detach()
            }
        }
    }

    private fun badgeWidth(): Int = host?.width?.takeIf { it > 0 } ?: (48f * context.resources.displayMetrics.density).roundToInt()
    private fun badgeHeight(): Int = host?.height?.takeIf { it > 0 } ?: (48f * context.resources.displayMetrics.density).roundToInt()
    private fun xKey() = if (landscape) "autoskip_x_landscape_fraction" else "autoskip_x_portrait_fraction"
    private fun yKey() = if (landscape) "autoskip_y_landscape_fraction" else "autoskip_y_portrait_fraction"
    private fun restore() = move(bounds.fromFractions(preferences.getFloat(xKey(), if (landscape) .94f else .88f),
        preferences.getFloat(yKey(), .65f), badgeWidth(), badgeHeight()))
    private fun save() {
        val (x, y) = bounds.fractions(params.x, params.y, badgeWidth(), badgeHeight())
        preferences.edit().putFloat(xKey(), x).putFloat(yKey(), y).apply()
    }
    private fun publishBounds() {
        val currentHost = host
        if (!attached || currentHost == null || currentHost.visibility != View.VISIBLE || !currentHost.isAttachedToWindow) {
            onBoundsChanged(null)
            return
        }
        val w = badgeWidth()
        val h = badgeHeight()
        onBoundsChanged(GenshinSkipEngine.OverlayRect(params.x, params.y, params.x + w, params.y + h))
    }
    private fun move(point: HudBadgePoint) {
        val changed = params.x != point.x || params.y != point.y
        params.x = point.x; params.y = point.y; alignment.value = point
        val currentHost = host
        if (changed && attached && currentHost != null && currentHost.isAttachedToWindow) {
            runCatching { windows.updateViewLayout(currentHost, params) }
        }
        publishBounds()
    }
    fun updateBounds() {
        val next = readHudBadgeBounds(windows, host?.rootWindowInsets, bypassCutout(), bypassStatusBar())
        val nextLandscape = next.frame.right - next.frame.left > next.frame.bottom - next.frame.top
        val rotated = nextLandscape != landscape
        bounds = next; landscape = nextLandscape
        if (rotated) restore() else move(bounds.place(params.x, params.y, badgeWidth(), badgeHeight()))
    }
    fun close() {
        runCatching { preferences.unregisterOnSharedPreferenceChangeListener(prefListener) }
        visibilityJob.cancel()
        detach()
    }
}
