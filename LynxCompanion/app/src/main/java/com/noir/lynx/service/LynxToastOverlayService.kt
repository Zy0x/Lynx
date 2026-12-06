package com.noir.lynx.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.ModeFeedbackCatalog
import com.noir.lynx.data.ModeToastData
import com.noir.lynx.data.ToastType
import com.noir.lynx.designsystem.theme.LynxTheme
import com.noir.lynx.designsystem.theme.normalizePaletteKey
import com.noir.lynx.designsystem.theme.normalizeSeedHex
import com.noir.lynx.ui.JewelToastPill
import com.noir.lynx.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * LynxToastOverlayService — Transient, zero-latency floating Jewel HUD overlay.
 *
 * Renders the official cyberpunk Jewel Dynamic Island / Pill directly over running apps/games.
 * Non-intrusive (FLAG_NOT_FOCUSABLE), automatically dismisses and frees memory in ~2.5s.
 */
class LynxToastOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private lateinit var windowManager: WindowManager
    private var floatView: View? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var dismissJob: Job? = null

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private val toastDataFlow = MutableStateFlow<ModeToastData?>(null)
    private val isVisibleFlow = MutableStateFlow(false)
    private val themeConfigFlow = MutableStateFlow(Triple("baseline-purple", true, "#0061A4"))
    private var currentStyle: String = "jewel_top"

    companion object {
        const val ACTION_SHOW = "com.noir.lynx.service.SHOW_TRANSIENT_TOAST"
        const val EXTRA_PROFILE = "extra_profile"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_STYLE = "extra_style"
        private const val NOTIF_CHANNEL_ID = "lynx_transient_toast_channel"
        private const val NOTIF_ID = 8805
        internal const val STATUS_NOTIF_CHANNEL_ID = "lynx_mode_status_channel"
        internal const val STATUS_NOTIF_ID = 8806
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    buildSilentNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, buildSilentNotification(), 0)
            } else {
                startForeground(NOTIF_ID, buildSilentNotification())
            }
        } catch (e: Exception) {
            android.util.Log.e("LynxToastOverlayService", "startForeground failed: ${e.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val profile = intent?.getStringExtra(EXTRA_PROFILE)
            ?: intent?.getStringExtra("profile")
            ?: intent?.getStringExtra("extra_profile")
            ?: "balance"
        val style = intent?.getStringExtra(EXTRA_STYLE)
            ?: intent?.getStringExtra("style")
            ?: "jewel_top"
        val reason = intent?.getStringExtra(EXTRA_REASON)
            ?: intent?.getStringExtra("reason")
            ?: intent?.getStringExtra("extra_reason")
            ?: ""
        val previousStyle = currentStyle

        if (style == "system_toast") {
            showReliableSystemToast(this, profile, reason)
            cleanUpAndStop()
            return START_NOT_STICKY
        }

        val (profileName, accentHex) = when (profile.lowercase()) {
            "extreme" -> AppLocale.getString(this, R.string.profile_extreme) to 0xFFFF3366L
            "performance" -> AppLocale.getString(this, R.string.profile_performance) to 0xFFFF9900L
            "powersave" -> AppLocale.getString(this, R.string.profile_powersave) to 0xFF00E676L
            else -> AppLocale.getString(this, R.string.profile_balance) to 0xFF00A3FFL
        }
        val baseLabel = AppLocale.getString(this, R.string.profile_mode_name_format, profileName)
        val cleanReason = sanitizeReason(reason, baseLabel, profileName)
        val label = if (cleanReason.isNotBlank()) {
            "$baseLabel • $cleanReason"
        } else {
            baseLabel
        }

        val toastData = ModeToastData(
            modeId = profile,
            modeLabel = label,
            accentColorHex = accentHex,
            statusTag = com.noir.lynx.core.locale.localizeUiText(this, "AKTIF"),
            type = ToastType.MODE
        )

        toastDataFlow.value = toastData
        themeConfigFlow.value = readPersistedThemeConfig()

        if (floatView != null && style != previousStyle) {
            try {
                windowManager.removeView(floatView)
            } catch (_: Exception) {}
            floatView = null
        }
        currentStyle = style

        if (floatView == null) {
            createOverlayWindow(style)
        }

        // Trigger entrance animation
        isVisibleFlow.value = true

        // Schedule automatic dismissal
        dismissJob?.cancel()
        dismissJob = serviceScope.launch {
            delay(2400L) // visible duration
            isVisibleFlow.value = false // exit animation
            delay(250L) // wait for animation exit
            cleanUpAndStop()
        }

        return START_NOT_STICKY
    }

    private fun readSafeTopBottomOffsets(): Pair<Int, Int> {
        val density = resources.displayMetrics.density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return insets.top to insets.bottom
        }
        @Suppress("DEPRECATION")
        val statusResId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarHeight = if (statusResId > 0) {
            resources.getDimensionPixelSize(statusResId)
        } else {
            (28 * density).toInt()
        }
        @Suppress("DEPRECATION")
        val navResId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navBarHeight = if (navResId > 0) {
            resources.getDimensionPixelSize(navResId)
        } else {
            (48 * density).toInt()
        }
        return statusBarHeight to navBarHeight
    }

    private fun createOverlayWindow(style: String) {
        val isBottom = style == "jewel_bottom"
        val (safeTop, safeBottom) = readSafeTopBottomOffsets()

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (isBottom) (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) else (Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val density = resources.displayMetrics.density
            y = if (isBottom) {
                safeBottom + (16 * density).toInt()
            } else {
                safeTop + (8 * density).toInt()
            }
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@LynxToastOverlayService)
            setViewTreeSavedStateRegistryOwner(this@LynxToastOverlayService)
            setContent {
                val data by toastDataFlow.collectAsState()
                val isVisible by isVisibleFlow.collectAsState()
                val themeConfig by themeConfigFlow.collectAsState()

                LynxTheme(
                    accentKey = themeConfig.first,
                    isDark = themeConfig.second,
                    customSeedHex = themeConfig.third
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = if (isBottom) Alignment.BottomCenter else Alignment.TopCenter
                    ) {
                        AnimatedVisibility(
                            visible = isVisible && data != null,
                            enter = if (isBottom) {
                                slideInVertically(
                                    initialOffsetY = { it / 2 },
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)
                                ) + fadeIn(animationSpec = tween(140))
                            } else {
                                slideInVertically(
                                    initialOffsetY = { -it },
                                    animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f)
                                ) + fadeIn(animationSpec = tween(140))
                            },
                            exit = if (isBottom) {
                                slideOutVertically(
                                    targetOffsetY = { it / 2 },
                                    animationSpec = tween(150)
                                ) + fadeOut(animationSpec = tween(120))
                            } else {
                                slideOutVertically(
                                    targetOffsetY = { -it },
                                    animationSpec = tween(160)
                                ) + fadeOut(animationSpec = tween(120))
                            }
                        ) {
                            data?.let { toast ->
                                JewelToastPill(
                                    toastData = toast,
                                    onDismiss = { cleanUpAndStop() },
                                    isCompactMini = isBottom
                                )
                            }
                        }
                    }
                }
            }
        }

        floatView = composeView
        try {
            windowManager.addView(composeView, layoutParams)
        } catch (e: Exception) {
            android.util.Log.e("LynxToastOverlayService", "Failed to add floating view: ${e.message}")
            val profile = toastDataFlow.value?.modeId ?: "balance"
            showReliableSystemToast(this, profile)
            cleanUpAndStop()
        }
    }

    private fun cleanUpAndStop() {
        dismissJob?.cancel()
        floatView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
            floatView = null
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanUpAndStop()
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIF_CHANNEL_ID,
                AppLocale.getString(this@LynxToastOverlayService, R.string.transient_feedback_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun readPersistedThemeConfig(): Triple<String, Boolean, String> {
        val prefs = runCatching {
            getSharedPreferences("lynx_app_preferences", Context.MODE_PRIVATE)
        }.getOrNull()
        val accentKey = normalizePaletteKey(prefs?.getString("selected_accent", null))
        val themeMode = prefs?.getString("theme_mode", "system")?.lowercase() ?: "system"
        val customSeed = normalizeSeedHex(prefs?.getString("custom_seed_hex", "#0061A4") ?: "#0061A4")
        val sysDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val isDark = when (themeMode) {
            "light" -> false
            "dark" -> true
            else -> sysDark
        }
        return Triple(accentKey, isDark, customSeed)
    }

    private fun buildSilentNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIF_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Lynx")
            .setContentText(AppLocale.getString(this@LynxToastOverlayService, R.string.transient_feedback_notification_text))
            .setSmallIcon(R.drawable.ic_mode_balance)
            .setPriority(Notification.PRIORITY_MIN)
            .build()
    }
}

/** Dispatches a quiet status-bar notification without any floating popup overlay. */
fun showStatusBarNotification(context: Context, profile: String, reason: String = ""): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return false
    }
    return try {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                LynxToastOverlayService.STATUS_NOTIF_CHANNEL_ID,
                "Status Profil Lynx",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Pemberitahuan senyap di bilah status saat profil performa beralih"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        val cleanReason = sanitizeReason(reason)
        val (title, body) = ModeFeedbackCatalog.resolveStatusBarMessage(profile, cleanReason)
        val smallIcon = when (profile.lowercase().trim()) {
            "extreme" -> R.drawable.ic_mode_extreme
            "performance" -> R.drawable.ic_mode_performance
            "powersave" -> R.drawable.ic_mode_powersave
            "auto" -> R.drawable.ic_mode_auto
            else -> R.drawable.ic_mode_balance
        }
        val helper = LynxAutomationNotificationHelper(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = android.app.PendingIntent.getActivity(
            context,
            12,
            openIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, LynxToastOverlayService.STATUS_NOTIF_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notif = builder
            .setContentTitle(com.noir.lynx.core.locale.localizeUiText(context, title))
            .setContentText(com.noir.lynx.core.locale.localizeUiText(context, body))
            .setSmallIcon(smallIcon)
            .setColor(helper.getModeColor(profile))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        nm.notify(LynxToastOverlayService.STATUS_NOTIF_ID, notif)
        true
    } catch (e: Exception) {
        android.util.Log.w("LynxToast", "Status bar notification failed: ${e.message}")
        false
    }
}

/**
 * Universal, reliable Android OS system toast dispatcher.
 * Safely dispatches synchronously on main looper or via handler if on worker thread.
 */
fun showReliableSystemToast(context: Context, profile: String, reason: String = "") {
    val (emoji, rawName) = when (profile.lowercase()) {
        "extreme" -> "🔥" to AppLocale.getString(context, R.string.profile_extreme)
        "performance" -> "⚡" to AppLocale.getString(context, R.string.profile_performance)
        "powersave" -> "🍃" to AppLocale.getString(context, R.string.profile_powersave)
        else -> "⚖️" to AppLocale.getString(context, R.string.profile_balance)
    }
    var cleanName = rawName.replace(Regex("\\s*\\([^)]*\\)"), "").trim()
    if (cleanName.startsWith("Mode ", ignoreCase = true)) {
        cleanName = cleanName.substring(5).trim()
    }
    val cleanReason = sanitizeReason(reason, cleanName, rawName)
    val reasonSuffix = if (cleanReason.isNotBlank()) " • $cleanReason" else ""
    val text = com.noir.lynx.core.locale.localizeUiText(context, "$emoji Mode $cleanName Aktif$reasonSuffix")

    try {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            android.widget.Toast.makeText(context.applicationContext, text, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                try {
                    android.widget.Toast.makeText(context.applicationContext, text, android.widget.Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    android.util.Log.e("LynxToast", "Handler system toast failed: ${e.message}")
                }
            }
        }
    } catch (e: Exception) {
        android.util.Log.e("LynxToast", "Direct system toast failed: ${e.message}")
    }
}


/**
 * Strips technical CLI terms, redundant mode names, and internal strings
 * so the Dynamic Island stays compact, clean, and concise.
 */
fun sanitizeReason(rawReason: String, baseLabel: String = "", profileName: String = ""): String {
    val trimmed = rawReason.trim()
    if (trimmed.isBlank()) return ""
    val lower = trimmed.lowercase()

    // Filter out technical, CLI, manual, or internal daemon strings
    if (lower == "manual" || lower == "manual select" || lower == "qs tile" || lower == "quick settings tile" ||
        lower.contains("cli") || lower.contains("apply") || lower.contains("cooldown") ||
        lower.contains("closed") || lower.contains("expire") || lower.contains("revert") ||
        lower.contains("restore") || lower.contains("restoring") || lower.contains("baseline") ||
        lower.contains("screen") || lower.contains("kembali ke") || lower.contains("target application") ||
        lower == baseLabel.lowercase() || lower == profileName.lowercase() || lower.startsWith("mode ")
    ) {
        return ""
    }

    // If reason contains an app name with package or extra info, extract concise title
    var result = trimmed
    if (result.contains('(') && result.contains(')')) {
        val extracted = result.substringAfter('(').substringBefore(')').trim()
        if (extracted.isNotBlank() && !extracted.contains("requesting", ignoreCase = true)) {
            result = extracted
        } else {
            result = result.substringBefore('(').trim()
        }
    }
    // If it's a raw package name (e.g., com.tencent.ig), extract readable name
    if (result.contains('.') && !result.contains(' ')) {
        result = result.substringAfterLast('.')
    }

    // Keep app name compact (max 14 chars)
    if (result.length > 14) {
        result = result.take(13) + "…"
    }
    return result
}