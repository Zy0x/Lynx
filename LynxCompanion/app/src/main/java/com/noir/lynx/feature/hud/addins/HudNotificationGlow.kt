package com.noir.lynx.feature.hud.addins

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.hardware.input.InputManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.noir.lynx.service.LynxFloatingHudService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun eligibleGlow(ownPackage: String, source: String, previous: Long?, postedAt: Long, now: Long, flags: Int): Boolean =
    source != ownPackage && previous != postedAt && now - postedAt in 0L..10_000L &&
        flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY) == 0

internal fun glowWindowAlpha(maximum: Float) = maximum.coerceIn(0f, 1f) / 4f

/** No notification text or sender is read. Duplicate callbacks and reconnection replay are ignored. */
class HudNotificationGlowService : NotificationListenerService() {
    companion object {
        const val ACTION_HUD_NOTIFICATION_GLOW_PULSE = "com.noir.lynx.HUD_NOTIFICATION_GLOW_PULSE"
        const val ACTION_HUD_NOTIFICATION_LISTENER_STATE = "com.noir.lynx.HUD_NOTIFICATION_LISTENER_STATE"
        const val EXTRA_LISTENER_CONNECTED = "extra_listener_connected"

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
            inProcess.notificationArrived()
        } else if (LynxFloatingHudService.isHudProcessAlive(this)) {
            runCatching {
                sendBroadcast(Intent(ACTION_HUD_NOTIFICATION_GLOW_PULSE).setPackage(packageName))
            }
        }
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { sbn?.let { seen.remove(it.key) } }
}

/** Four narrow, non-touchable windows; there is no full-screen input/occlusion surface. */
class HudNotificationGlow(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(WindowManager::class.java)
    private val edges = mutableListOf<View>()
    private val remove = Runnable { edges.forEach { runCatching { windows.removeView(it) } }; edges.clear() }
    fun pulse(color: Int) = main.post {
        main.removeCallbacks(remove)
        remove.run()
        val tint = when (color) { 1 -> 0xff409cff.toInt(); 2 -> 0xffffb45c.toInt(); else -> 0xff00e6ba.toInt() }
        val thickness = (context.resources.displayMetrics.density * 6).toInt().coerceAtLeast(2)
        val maximum = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        } else .8f
        val opacity = glowWindowAlpha(maximum)
        if (opacity == 0f) return@post
        listOf(Gravity.TOP, Gravity.BOTTOM, Gravity.LEFT, Gravity.RIGHT).forEach { edge ->
            val horizontal = edge == Gravity.TOP || edge == Gravity.BOTTOM
            val view = View(context).apply {
                background = GradientDrawable(when (edge) {
                    Gravity.TOP -> GradientDrawable.Orientation.TOP_BOTTOM
                    Gravity.BOTTOM -> GradientDrawable.Orientation.BOTTOM_TOP
                    Gravity.LEFT -> GradientDrawable.Orientation.LEFT_RIGHT
                    else -> GradientDrawable.Orientation.RIGHT_LEFT
                }, intArrayOf(tint, 0x00000000))
                alpha = 0f
            }
            val params = WindowManager.LayoutParams(
                if (horizontal) -1 else thickness, if (horizontal) thickness else -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = edge
                alpha = opacity
                setTitle("Lynx notification glow")
                com.noir.lynx.feature.hud.overlay.applyFullscreenOverlayWindowFlags(this)
            }
            runCatching { windows.addView(view, params); edges.add(view) }
            view.animate().alpha(1f).setDuration(180).withEndAction {
                view.animate().alpha(0f).setStartDelay(500).setDuration(450).start()
            }.start()
        }
        main.postDelayed(remove, 1250)
    }
    fun close() { main.post { main.removeCallbacks(remove); remove.run() } }
}
