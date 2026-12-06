package com.noir.lynx.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.noir.lynx.service.LynxToastOverlayService
import com.noir.lynx.service.showReliableSystemToast
import java.io.File

/**
 * LynxProfileReceiver — Universal BroadcastReceiver for Lynx profile transitions.
 *
 * Listens to "com.noir.lynx.PROFILE_CHANGED" dispatched by root daemon (lynxd).
 * Dispatches the user-selected visual feedback style:
 * 1. "jewel_top" -> Transient Cyberpunk Dynamic Island Overlay (Top)
 * 2. "jewel_bottom" -> Transient Cyberpunk Dynamic Island Overlay (Bottom)
 * 3. "system_toast" -> Standard Android Toast (OS Text)
 * 4. "status_bar" -> Silent (handled entirely by lynxd in root space, 0 MB RAM)
 * 5. "disabled" -> Completely silent
 */
class LynxProfileReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_PROFILE_CHANGED = "com.noir.lynx.PROFILE_CHANGED"
        const val ACTION_SHOW_TOAST = "com.noir.lynx.SHOW_TOAST"
        private const val TAG = "LynxProfileReceiver"
        @Volatile
        private var lastBroadcastTime = 0L
        @Volatile
        private var lastBroadcastProfile = ""
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return

        if (action != ACTION_PROFILE_CHANGED && action != ACTION_SHOW_TOAST) return

        val pendingResult = goAsync()
        try {
            val profile = intent.getStringExtra("profile")
                ?: intent.getStringExtra("extra_profile")
                ?: "balance"
            val reason = intent.getStringExtra("reason")
                ?: intent.getStringExtra("extra_reason")
                ?: ""

            // Resolve feedback style (Intent > SharedPreferences > /data/adb/lynx/feedback_style > Default)
            val style = com.noir.lynx.data.ModeFeedbackCatalog.normalizeStyle(
                intent.getStringExtra("style") ?: resolveFeedbackStyle(context)
            )

            Log.i(TAG, "Profile broadcast received: profile=$profile, style=$style, reason=$reason")
            val now = android.os.SystemClock.elapsedRealtime()
            if (profile.equals(lastBroadcastProfile, ignoreCase = true) && (now - lastBroadcastTime < 600L)) {
                Log.d(TAG, "Duplicate profile broadcast ignored within 600ms debounce: $profile")
                return
            }
            lastBroadcastTime = now
            lastBroadcastProfile = profile

            com.noir.lynx.service.LynxAppAutomationService.notifyProfileChanged(profile, false)

            // If Lynx Companion app is active in foreground:
            // Internal Compose UI already handles live feedback; suppress floating overlay to prevent redundant action
            if (com.noir.lynx.LynxApp.isAppForeground) {
                Log.d(TAG, "Lynx app is active in foreground; floating system overlay suppressed")
                return
            }

            when (style) {
                "jewel_top", "jewel_bottom" -> {
                    if (Settings.canDrawOverlays(context)) {
                        val serviceIntent = Intent(context, LynxToastOverlayService::class.java).apply {
                            this.setAction(LynxToastOverlayService.ACTION_SHOW)
                            putExtra(LynxToastOverlayService.EXTRA_PROFILE, profile)
                            putExtra(LynxToastOverlayService.EXTRA_REASON, reason)
                            putExtra(LynxToastOverlayService.EXTRA_STYLE, style)
                        }
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(serviceIntent)
                            } else {
                                context.startService(serviceIntent)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to start overlay service from background: ${e.message}, falling back to system toast")
                            showReliableSystemToast(context, profile, reason)
                        }
                    } else {
                        // Fallback to system toast if overlay permission is not granted
                        showReliableSystemToast(context, profile, reason)
                    }
                }
                "system_toast" -> {
                    showReliableSystemToast(context, profile, reason)
                }
                "status_bar", "header_morph", "disabled" -> {
                    // No on-screen visual overlay/toast
                    Log.d(TAG, "Feedback style '$style' produces no on-screen popup")
                }
                else -> {
                    // Default fallback
                    if (Settings.canDrawOverlays(context)) {
                        val serviceIntent = Intent(context, LynxToastOverlayService::class.java).apply {
                            this.setAction(LynxToastOverlayService.ACTION_SHOW)
                            putExtra(LynxToastOverlayService.EXTRA_PROFILE, profile)
                            putExtra(LynxToastOverlayService.EXTRA_REASON, reason)
                            putExtra(LynxToastOverlayService.EXTRA_STYLE, "jewel_top")
                        }
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(serviceIntent)
                            } else {
                                context.startService(serviceIntent)
                            }
                        } catch (_: Exception) {
                            showReliableSystemToast(context, profile, reason)
                        }
                    } else {
                        showReliableSystemToast(context, profile, reason)
                    }
                }
            }
        } finally {
            pendingResult.finish()
        }
    }

    private fun resolveFeedbackStyle(context: Context): String {
        try {
            val prefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
            val saved = prefs.getString("mode_feedback_style", null)
            if (!saved.isNullOrBlank()) return saved
        } catch (_: Exception) {}

        try {
            val file = File("/data/adb/lynx/feedback_style")
            if (file.exists() && file.canRead()) {
                val content = file.readText().trim()
                if (content.isNotBlank()) return content
            }
        } catch (_: Exception) {}

        return com.noir.lynx.data.ModeFeedbackCatalog.normalizeStyle("jewel_top")
    }
}
