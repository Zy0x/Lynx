package com.noir.lynx.feature.hud.addins

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import com.noir.lynx.service.LynxFloatingHudService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

internal val GLOW_PRESET_COLORS: List<Int> = listOf(
    0xFF00E6BA.toInt(), // 0: Cyan Neon
    0xFF409CFF.toInt(), // 1: Electric Blue
    0xFFFFB45C.toInt(), // 2: Warm Amber
    0xFF34D399.toInt(), // 3: Emerald
    0xFFA78BFA.toInt(), // 4: Violet
    0xFFFB7185.toInt()  // 5: Crimson
)

data class HudGlowConfig(
    val style: String = "sidebar",
    val pattern: String = "pulse",
    val colorIndex: Int = 0,
    val customHex: String = "",
    val thickness: Int = 1,
    val intensity: Int = 1,
    val duration: Int = 1,
    val dockRight: Boolean = false
)

data class HudGlowPulseEvent(
    val nonce: Long,
    val argb: Int,
    val pattern: String,
    val thickness: Int,
    val intensity: Int,
    val durationMs: Long
)

private val HEX_RGB_REGEX = Regex("^#?[0-9A-Fa-f]{6}$")

internal fun resolveGlowArgb(colorIndex: Int, customHex: String): Int {
    val clean = customHex.trim()
    if (HEX_RGB_REGEX.matches(clean)) {
        val hexBody = clean.removePrefix("#")
        val parsed = hexBody.toLongOrNull(16)
        if (parsed != null) return (0xFF000000L or parsed).toInt()
    }
    return GLOW_PRESET_COLORS.getOrElse(colorIndex) { GLOW_PRESET_COLORS[0] }
}

internal fun glowDurationMs(level: Int): Long = when (level) {
    0 -> 800L
    2 -> 2500L
    else -> 1500L
}

private fun smoothStep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** Wall-clock alpha envelope (0..1) independent of system animator_duration_scale. */
internal fun glowPatternAlpha(pattern: String, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return when (pattern) {
        "double" -> when {
            p < 0.16f -> smoothStep(p / 0.16f)
            p < 0.34f -> 1f - 0.92f * smoothStep((p - 0.16f) / 0.18f)
            p < 0.52f -> 0.08f + 0.92f * smoothStep((p - 0.34f) / 0.18f)
            else -> 1f - smoothStep((p - 0.52f) / 0.48f)
        }
        else -> when {
            p < 0.22f -> smoothStep(p / 0.22f)
            p < 0.62f -> 1f
            else -> 1f - smoothStep((p - 0.62f) / 0.38f)
        }
    }.coerceIn(0f, 1f)
}

internal fun shouldTriggerGlowForSource(
    sourcePkg: String,
    filterMode: String,
    allowedPackages: Set<String>,
    lastPulseMs: Long,
    nowMs: Long,
    cooldownSec: Int
): Boolean {
    if (filterMode == "selected") {
        if (sourcePkg.isBlank() || !allowedPackages.contains(sourcePkg)) return false
    }
    if (cooldownSec > 0 && lastPulseMs > 0L) {
        val elapsed = nowMs - lastPulseMs
        if (elapsed in 0L until (cooldownSec * 1000L)) return false
    }
    return true
}

internal fun eligibleGlow(
    ownPackage: String,
    source: String,
    previous: Long?,
    postedAt: Long,
    now: Long,
    flags: Int
): Boolean =
    source != ownPackage && previous != postedAt && now - postedAt in 0L..10_000L &&
        flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY) == 0

internal fun glowWindowAlpha(maximum: Float) = maximum.coerceIn(0f, 1f) / 4f

/**
 * Guarantees combined alpha of [windowCount] overlapping overlay windows never exceeds
 * [maximum] (Android 12+ maximumObscuringOpacityForTouch), scaled by user [intensity] (0..2).
 */
internal fun glowOverlayOpacity(maximum: Float, intensity: Int, windowCount: Int): Float {
    val safeMax = maximum.coerceIn(0f, 1f)
    if (safeMax == 0f || windowCount <= 0) return 0f
    val perWindowMax = (1.0 - (1.0 - safeMax).pow(1.0 / windowCount.toDouble())).toFloat()
    val scale = when (intensity) {
        0 -> 0.60f
        2 -> 1.0f
        else -> 0.80f
    }
    return (perWindowMax * scale).coerceIn(0f, safeMax)
}

/** No notification text or sender is read. Only package name, key, timestamp & flags are checked. */
class HudNotificationGlowService : NotificationListenerService() {
    companion object {
        const val ACTION_HUD_NOTIFICATION_GLOW_PULSE = "com.noir.lynx.HUD_NOTIFICATION_GLOW_PULSE"
        const val ACTION_HUD_NOTIFICATION_GLOW_PREVIEW = "com.noir.lynx.HUD_NOTIFICATION_GLOW_PREVIEW"
        const val ACTION_HUD_NOTIFICATION_LISTENER_STATE = "com.noir.lynx.HUD_NOTIFICATION_LISTENER_STATE"
        const val EXTRA_LISTENER_CONNECTED = "extra_listener_connected"
        const val EXTRA_SOURCE_PACKAGE = "extra_source_package"
        const val EXTRA_GLOW_STYLE = "extra_glow_style"
        const val EXTRA_GLOW_PATTERN = "extra_glow_pattern"
        const val EXTRA_GLOW_COLOR_INDEX = "extra_glow_color_index"
        const val EXTRA_GLOW_CUSTOM_HEX = "extra_glow_custom_hex"
        const val EXTRA_GLOW_THICKNESS = "extra_glow_thickness"
        const val EXTRA_GLOW_INTENSITY = "extra_glow_intensity"
        const val EXTRA_GLOW_DURATION = "extra_glow_duration"
        const val EXTRA_GLOW_DOCK_RIGHT = "extra_glow_dock_right"

        private val mutableConnected = MutableStateFlow(false)
        val connected = mutableConnected.asStateFlow()

        fun isNotificationListenerEnabled(context: Context): Boolean = runCatching {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                .orEmpty()
            flat.split(':').any { entry ->
                entry == context.packageName || entry.startsWith("${context.packageName}/")
            }
        }.getOrDefault(false)
    }

    private val seen = object : LinkedHashMap<String, Long>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 128
    }

    private fun notifyHudListenerState(isConnected: Boolean) {
        if (!LynxFloatingHudService.isHudProcessAlive(this)) return
        runCatching {
            sendBroadcast(
                Intent(ACTION_HUD_NOTIFICATION_LISTENER_STATE)
                    .setPackage(packageName)
                    .putExtra(EXTRA_LISTENER_CONNECTED, isConnected)
            )
        }
    }

    override fun onListenerConnected() {
        seen.clear()
        runCatching { activeNotifications?.forEach { seen[it.key] = it.postTime } }
        mutableConnected.value = true
        notifyHudListenerState(true)
    }

    override fun onListenerDisconnected() {
        mutableConnected.value = false
        notifyHudListenerState(false)
    }

    override fun onDestroy() {
        mutableConnected.value = false
        notifyHudListenerState(false)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val previous = seen.put(sbn.key, sbn.postTime)
        if (!eligibleGlow(packageName, sbn.packageName, previous, sbn.postTime, System.currentTimeMillis(), sbn.notification.flags)) return
        val inProcess = HudGamingAddins.current
        if (inProcess != null) {
            inProcess.notificationArrived(sbn.packageName)
        } else if (LynxFloatingHudService.isHudProcessAlive(this)) {
            runCatching {
                sendBroadcast(
                    Intent(ACTION_HUD_NOTIFICATION_GLOW_PULSE)
                        .setPackage(packageName)
                        .putExtra(EXTRA_SOURCE_PACKAGE, sbn.packageName)
                )
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) { sbn?.let { seen.remove(it.key) } }
}

/**
 * Non-touchable notification glow overlay supporting 4 styles:
 * - "sidebar": single compact capsule pill (fallback when live HUD SidekickEdgeTab is hidden)
 * - "dual":    two narrow left/right edge strips
 * - "full":    four narrow screen-edge strips
 * - "notch":   single curved top-center camera capsule glow
 */
class HudNotificationGlow(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(WindowManager::class.java)
    private val activeViews = mutableListOf<View>()
    private var activeFrameCallback: Choreographer.FrameCallback? = null

    private fun clearOverlays() {
        activeFrameCallback?.let { runCatching { Choreographer.getInstance().removeFrameCallback(it) } }
        activeFrameCallback = null
        activeViews.forEach { runCatching { windows.removeView(it) } }
        activeViews.clear()
    }

    private fun dp(value: Float): Int =
        (context.resources.displayMetrics.density * value).toInt().coerceAtLeast(1)

    private fun maximumOpacity(): Float = if (Build.VERSION.SDK_INT >= 31) {
        runCatching {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        }.getOrDefault(0.8f)
    } else 0.8f

    private fun baseParams(width: Int, height: Int, gravity: Int, opacity: Float, title: String): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            this.alpha = opacity
            setTitle(title)
            com.noir.lynx.feature.hud.overlay.applyFullscreenOverlayWindowFlags(this)
        }

    /** Drives all glow overlays from real uptimeMillis so user duration holds even at 0x/0.25x animator scale. */
    private fun startWallClockPulse(
        pattern: String,
        durationMs: Long,
        onFrame: (alpha: Float, easedProgress: Float) -> Unit
    ) {
        val safeDur = durationMs.coerceAtLeast(300L).toFloat()
        val startMs = SystemClock.uptimeMillis()
        val choreographer = Choreographer.getInstance()
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (activeFrameCallback !== this) return
                val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L).toFloat()
                val progress = (elapsed / safeDur).coerceIn(0f, 1f)
                onFrame(glowPatternAlpha(pattern, progress), smoothStep(progress))
                if (progress < 1f) {
                    choreographer.postFrameCallback(this)
                } else {
                    clearOverlays()
                }
            }
        }
        activeFrameCallback = cb
        onFrame(glowPatternAlpha(pattern, 0f), 0f)
        choreographer.postFrameCallback(cb)
    }

    fun pulse(color: Int) = pulse(HudGlowConfig(style = "full", colorIndex = color))

    fun pulse(config: HudGlowConfig) = main.post {
        clearOverlays()

        val maximum = maximumOpacity()
        val windowCount = when (config.style) {
            "full" -> 4
            "dual" -> 2
            else -> 1
        }
        val opacity = glowOverlayOpacity(maximum, config.intensity, windowCount)
        if (opacity <= 0f) return@post

        val tint = resolveGlowArgb(config.colorIndex, config.customHex)
        val durationMs = glowDurationMs(config.duration)
        val stripPx = when (config.thickness) {
            0 -> dp(5f)
            2 -> dp(14f)
            else -> dp(9f)
        }
        val frameCallbacks = mutableListOf<(Float, Float) -> Unit>()

        when (config.style) {
            "sidebar" -> {
                // Strictly a compact floating capsule pill — NO side-edge screen strip.
                val pillW = dp(16f) + config.thickness * dp(2f)
                val pillH = dp(54f) + config.thickness * dp(8f)
                val haloPad = dp(8f) + config.thickness * dp(2f)
                val coreW = dp(5f) + config.thickness * dp(1f)
                val coreH = dp(24f) + config.thickness * dp(4f)
                val edgePad = dp(2f)

                val root = FrameLayout(context).apply {
                    alpha = 0f
                    clipChildren = true
                }
                val halo = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = (pillW + haloPad * 2).toFloat()
                        setColor(Color.argb(85, Color.red(tint), Color.green(tint), Color.blue(tint)))
                    }
                }
                root.addView(
                    halo,
                    FrameLayout.LayoutParams(pillW + haloPad * 2, pillH + haloPad * 2, Gravity.CENTER)
                )
                val pill = FrameLayout(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = pillW.toFloat()
                        setColor(Color.argb(92, Color.red(tint), Color.green(tint), Color.blue(tint)))
                        setStroke(dp(1.8f), tint)
                    }
                }
                val core = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = coreW.toFloat()
                        setColor(tint)
                    }
                }
                pill.addView(core, FrameLayout.LayoutParams(coreW, coreH, Gravity.CENTER))
                root.addView(pill, FrameLayout.LayoutParams(pillW, pillH, Gravity.CENTER))

                val gravity = Gravity.CENTER_VERTICAL or if (config.dockRight) Gravity.RIGHT else Gravity.LEFT
                val params = baseParams(
                    pillW + haloPad * 2,
                    pillH + haloPad * 2,
                    gravity,
                    opacity,
                    "Lynx sidebar glow"
                ).apply {
                    x = edgePad
                }
                runCatching {
                    windows.addView(root, params)
                    activeViews.add(root)
                }
                val shift = dp(14f).toFloat()
                frameCallbacks.add { a, eased ->
                    root.alpha = a
                    if (config.pattern == "sweep") core.translationY = -shift + eased * (shift * 2f)
                }
            }

            "notch" -> {
                val width = dp(116f) + config.thickness * dp(28f)
                val height = dp(18f) + config.thickness * dp(6f)
                val container = FrameLayout(context).apply {
                    alpha = 0f
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(
                            Color.argb(if (config.pattern == "sweep") 145 else 255, Color.red(tint), Color.green(tint), Color.blue(tint)),
                            Color.argb(if (config.pattern == "sweep") 55 else 120, Color.red(tint), Color.green(tint), Color.blue(tint)),
                            0x00000000
                        )
                    ).apply {
                        cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, height.toFloat(), height.toFloat(), height.toFloat(), height.toFloat())
                    }
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, -height, view.width, view.height, height.toFloat())
                        }
                    }
                    clipToOutline = true
                }
                val params = baseParams(width, height, Gravity.TOP or Gravity.CENTER_HORIZONTAL, opacity, "Lynx notch glow")
                runCatching {
                    windows.addView(container, params)
                    activeViews.add(container)
                }
                val beamW = (width * 0.42f).toInt().coerceAtLeast(dp(36f))
                val beam = if (config.pattern == "sweep") {
                    View(context).apply {
                        background = GradientDrawable(
                            GradientDrawable.Orientation.LEFT_RIGHT,
                            intArrayOf(0x00000000, tint, 0x00000000)
                        )
                    }.also {
                        container.addView(it, FrameLayout.LayoutParams(beamW, height, Gravity.START or Gravity.TOP))
                    }
                } else null
                frameCallbacks.add { a, eased ->
                    container.alpha = a
                    beam?.translationX = -beamW.toFloat() + eased * (width + beamW).toFloat()
                }
            }

            "dual", "full" -> {
                val edges = if (config.style == "dual") {
                    listOf(Gravity.LEFT, Gravity.RIGHT)
                } else {
                    listOf(Gravity.TOP, Gravity.BOTTOM, Gravity.LEFT, Gravity.RIGHT)
                }
                val isSweep = config.pattern == "sweep"
                val metrics = context.resources.displayMetrics
                edges.forEach { edge ->
                    val horizontal = edge == Gravity.TOP || edge == Gravity.BOTTOM
                    val baseTint = if (isSweep) {
                        Color.argb(120, Color.red(tint), Color.green(tint), Color.blue(tint))
                    } else tint
                    val container = FrameLayout(context).apply {
                        alpha = 0f
                        background = GradientDrawable(
                            when (edge) {
                                Gravity.TOP -> GradientDrawable.Orientation.TOP_BOTTOM
                                Gravity.BOTTOM -> GradientDrawable.Orientation.BOTTOM_TOP
                                Gravity.LEFT -> GradientDrawable.Orientation.LEFT_RIGHT
                                else -> GradientDrawable.Orientation.RIGHT_LEFT
                            },
                            intArrayOf(baseTint, 0x00000000)
                        )
                    }
                    val params = baseParams(
                        if (horizontal) -1 else stripPx,
                        if (horizontal) stripPx else -1,
                        edge,
                        opacity,
                        "Lynx notification glow"
                    )
                    runCatching {
                        windows.addView(container, params)
                        activeViews.add(container)
                    }
                    val span = (if (horizontal) metrics.widthPixels else metrics.heightPixels).toFloat()
                    val beamLen = (span * 0.34f).toInt().coerceAtLeast(dp(96f))
                    val beam = if (isSweep) {
                        View(context).apply {
                            background = GradientDrawable(
                                if (horizontal) GradientDrawable.Orientation.LEFT_RIGHT else GradientDrawable.Orientation.TOP_BOTTOM,
                                intArrayOf(0x00000000, tint, 0x00000000)
                            )
                        }.also {
                            val beamLp = if (horizontal) {
                                FrameLayout.LayoutParams(beamLen, stripPx, Gravity.START or Gravity.TOP)
                            } else {
                                FrameLayout.LayoutParams(stripPx, beamLen, Gravity.START or Gravity.TOP)
                            }
                            container.addView(it, beamLp)
                        }
                    } else null
                    frameCallbacks.add { a, eased ->
                        container.alpha = a
                        if (beam != null) {
                            val pos = -beamLen.toFloat() + eased * (span + beamLen)
                            if (horizontal) beam.translationX = pos else beam.translationY = pos
                        }
                    }
                }
            }
        }

        if (activeViews.isEmpty()) return@post
        startWallClockPulse(config.pattern, durationMs) { a, eased ->
            frameCallbacks.forEach { it(a, eased) }
        }
    }

    fun close() {
        main.post { clearOverlays() }
    }
}
