package com.noir.lynx.safety

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * LynxMediaSafeguardManager - Dynamic App-Aware Safeguard Engine.
 * Automatically suspends aggressive compositor overrides (swapinterval=0, latch_unsignaled=1)
 * when media players or browsers (Twitter/X, Chrome, Facebook, YouTube) are in the foreground,
 * preventing ExoPlayer/MediaCodec "Playback Error" and Chromium WebView stutter.
 */
object LynxMediaSafeguardManager {

    private const val TAG = "LynxMediaSafeguard"

    private val MEDIA_AND_BROWSER_PACKAGES = setOf(
        // Twitter / X
        "com.twitter.android",
        "com.twitter.android.lite",
        // Browsers & WebViews
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.opera.browser",
        "com.brave.browser",
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.google.android.webview",
        // Social Media & Feeds
        "com.facebook.katana",
        "com.facebook.orca",
        "com.facebook.lite",
        "com.instagram.android",
        "com.google.android.youtube",
        "com.google.android.apps.youtube.music",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.netflix.mediaclient",
        "com.disney.disneyplus",
        "com.spotify.music"
    )

    private val _isSafeguardEngaged = MutableStateFlow(false)
    val isSafeguardEngaged: StateFlow<Boolean> = _isSafeguardEngaged.asStateFlow()

    private val _activeProtectedPackage = MutableStateFlow<String?>(null)
    val activeProtectedPackage: StateFlow<String?> = _activeProtectedPackage.asStateFlow()

    private const val ORIG_GPU_BOOST_PATH = "/dev/lynx_media_orig_gpu_boost"
    private const val ORIG_DVFS_MARGIN_PATH = "/dev/lynx_media_orig_dvfs_margin"
    private const val ORIG_BOOST_AMP_PATH = "/dev/lynx_media_orig_boost_amp"
    private const val ORIG_KGSL_MIN_PATH = "/dev/lynx_media_orig_kgsl_min"

    internal fun shouldSkipGpuOverride(activeProfile: String?, gpuLocked: Boolean): Boolean {
        if (gpuLocked) return true
        val norm = activeProfile?.trim()?.lowercase().orEmpty()
        return norm == "extreme" || norm == "performance"
    }

    fun isMediaOrBrowserApp(context: Context, packageName: String): Boolean {
        if (MEDIA_AND_BROWSER_PACKAGES.contains(packageName.lowercase())) return true

        val lower = packageName.lowercase()
        if (lower.contains("twitter") || lower.contains("browser") || lower.contains("chrome") ||
            lower.contains("facebook") || lower.contains("youtube") || lower.contains("instagram") ||
            lower.contains("player") || lower.contains("video") || lower.contains("media") ||
            lower.contains("cinema") || lower.contains("streaming")) {
            return true
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
                appInfo.category == ApplicationInfo.CATEGORY_VIDEO ||
                    appInfo.category == ApplicationInfo.CATEGORY_AUDIO ||
                    appInfo.category == ApplicationInfo.CATEGORY_IMAGE
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun onForegroundChanged(context: Context, packageName: String) = withContext(Dispatchers.IO) {
        val isMedia = isMediaOrBrowserApp(context, packageName)

        if (isMedia) {
            if (!_isSafeguardEngaged.value) {
                // Entering media app: preserve video stability while maintaining fluid compositor latching
                Log.i(TAG, "[Shield Engage] $packageName foreground -> applying safe VSync & fluid compositor latch")

                // Enforce safety: swapinterval=1 (prevents ExoPlayer drift) and latch_unsignaled=0
                // to prevent black frames / black screen flicker during video playback and scrolling feeds.
                // NOTE: debug.stagefright.ccodec is intentionally NOT overridden here so that user/system
                // codec backend preferences (e.g. omx_compat for devices lacking C2 hardware decoders) are strictly preserved.
                // Check whether user locked GPU or active profile is extreme/performance before mutating GPU nodes.
                val profRes = Shell.cmd(
                    "cat /data/adb/lynx/active_profile 2>/dev/null || echo balance; " +
                        "grep -q '\"is_locked\"[[:space:]]*:[[:space:]]*true' /data/adb/modules/Lynx/config.json /data/adb/lynx/config.json 2>/dev/null && echo LOCKED || echo UNLOCKED"
                ).exec().out
                val activeProf = profRes.firstOrNull()?.trim()
                val isGpuLocked = profRes.any { it.trim() == "LOCKED" }
                val skipGpuOverride = shouldSkipGpuOverride(activeProf, isGpuLocked)

                val cmds = mutableListOf(
                    "setprop debug.egl.swapinterval 1",
                    "setprop debug.sf.latch_unsignaled 0",
                    "setprop debug.sf.auto_latch_unsignaled 0",
                    "setprop debug.sf.disable_backpressure 0",
                    "resetprop -d debug.hwui.render_thread 2>/dev/null",
                    "resetprop -d debug.hwui.use_buffer_age 2>/dev/null",
                    "setprop debug.sf.disable_client_composition_cache 0",
                    "setprop debug.hwui.target_cpu_time_percent 85",
                    "resetprop -d media.stagefright.thumbnail.prefer_hw_codecs 2>/dev/null",
                    "setprop media.stagefright.thumbnail.prefer_hw_codecs true",
                    "setprop vendor.perf.gestureflingboost.enable 1",
                    "setprop ro.vendor.perf.scroll_opt 1",
                    "setprop persist.vendor.qti.inputopts.touchboost 1",
                    "setprop vendor.media.vdec.prefer.hw 1",
                    "echo 0 > /proc/sys/vm/page-cluster 2>/dev/null"
                )
                if (!skipGpuOverride) {
                    cmds.add("if [ -w /sys/kernel/ged/hal/custom_boost_gpu_freq ]; then [ ! -f $ORIG_GPU_BOOST_PATH ] && cat /sys/kernel/ged/hal/custom_boost_gpu_freq 2>/dev/null > $ORIG_GPU_BOOST_PATH; echo 32 > /sys/kernel/ged/hal/custom_boost_gpu_freq; fi")
                    cmds.add("if [ -w /sys/kernel/ged/hal/dvfs_margin_value ]; then [ ! -f $ORIG_DVFS_MARGIN_PATH ] && cat /sys/kernel/ged/hal/dvfs_margin_value 2>/dev/null > $ORIG_DVFS_MARGIN_PATH; echo 40 > /sys/kernel/ged/hal/dvfs_margin_value; fi")
                    cmds.add("if [ -w /sys/module/ged/parameters/boost_amp ]; then [ ! -f $ORIG_BOOST_AMP_PATH ] && cat /sys/module/ged/parameters/boost_amp 2>/dev/null > $ORIG_BOOST_AMP_PATH; echo 30 > /sys/module/ged/parameters/boost_amp; fi")
                    cmds.add("if [ -w /sys/class/kgsl/kgsl-3d0/devfreq/min_freq ]; then [ ! -f $ORIG_KGSL_MIN_PATH ] && cat /sys/class/kgsl/kgsl-3d0/devfreq/min_freq 2>/dev/null > $ORIG_KGSL_MIN_PATH; echo 300000000 > /sys/class/kgsl/kgsl-3d0/devfreq/min_freq; fi")
                }
                Shell.cmd(*cmds.toTypedArray()).submit()

                _isSafeguardEngaged.value = true
                _activeProtectedPackage.value = packageName
            }
        } else {
            if (_isSafeguardEngaged.value) {
                Log.i(TAG, "[Shield Disengage] Returning to non-media app: $packageName")

                // Restore only the exact original GPU scaling floor values captured before engaging safeguard.
                Shell.cmd(
                    "if [ -f $ORIG_GPU_BOOST_PATH ]; then v=\$(tr -d '[:space:]' < $ORIG_GPU_BOOST_PATH); [ -n \"\$v\" ] && [ -w /sys/kernel/ged/hal/custom_boost_gpu_freq ] && printf '%s' \"\$v\" > /sys/kernel/ged/hal/custom_boost_gpu_freq 2>/dev/null; rm -f $ORIG_GPU_BOOST_PATH; fi",
                    "if [ -f $ORIG_DVFS_MARGIN_PATH ]; then v=\$(tr -d '[:space:]' < $ORIG_DVFS_MARGIN_PATH); [ -n \"\$v\" ] && [ -w /sys/kernel/ged/hal/dvfs_margin_value ] && printf '%s' \"\$v\" > /sys/kernel/ged/hal/dvfs_margin_value 2>/dev/null; rm -f $ORIG_DVFS_MARGIN_PATH; fi",
                    "if [ -f $ORIG_BOOST_AMP_PATH ]; then v=\$(tr -d '[:space:]' < $ORIG_BOOST_AMP_PATH); [ -n \"\$v\" ] && [ -w /sys/module/ged/parameters/boost_amp ] && printf '%s' \"\$v\" > /sys/module/ged/parameters/boost_amp 2>/dev/null; rm -f $ORIG_BOOST_AMP_PATH; fi",
                    "if [ -f $ORIG_KGSL_MIN_PATH ]; then v=\$(tr -d '[:space:]' < $ORIG_KGSL_MIN_PATH); [ -n \"\$v\" ] && [ -w /sys/class/kgsl/kgsl-3d0/devfreq/min_freq ] && printf '%s' \"\$v\" > /sys/class/kgsl/kgsl-3d0/devfreq/min_freq 2>/dev/null; rm -f $ORIG_KGSL_MIN_PATH; fi"
                ).submit()

                _isSafeguardEngaged.value = false
                _activeProtectedPackage.value = null
            }
        }
    }
}
