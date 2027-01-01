package com.noir.lynx

import android.app.Application
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Lynx Companion Application class.
 *
 * Initializes LibSU root shell at application startup for universal root access
 * across Magisk, KernelSU, and APatch environments.
 */
class LynxApp : Application() {

    companion object {
        lateinit var instance: LynxApp
            private set
        @Volatile
        var isAppForeground: Boolean = false
        private val lastStartupSyncMs = java.util.concurrent.atomic.AtomicLong(0L)

        fun markStartupSyncCompleted() {
            lastStartupSyncMs.set(android.os.SystemClock.elapsedRealtime())
        }

        fun shouldRunStartupSync(windowMs: Long = 15_000L): Boolean {
            val prev = lastStartupSyncMs.get()
            if (prev == 0L) return true
            return android.os.SystemClock.elapsedRealtime() - prev >= windowMs
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Initialize TopJohnWu LibSU with mount master and 20s timeout.
        // FLAG_MOUNT_MASTER ensures all root operations and bind mounts execute in the global mount namespace.
        // Note: FLAG_REDIRECT_STDERR was removed/deprecated in libsu 6.0.0; scripts use `2>&1` explicitly where needed.
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(20)
        )
        com.noir.lynx.data.LynxRepository.appContext = this

        // Connect cross-process preference sync from millisecond 0 in both UI and :hud processes
        // so background receivers/tiles never cache stale lynx_hud_prefs and miss live :hud combo writes.
        com.noir.lynx.feature.hud.data.HudPreferenceSync.connect(
            this,
            getSharedPreferences("lynx_hud_prefs", android.content.Context.MODE_PRIVATE)
        )

        // Secondary processes (e.g. :hud overlay) must not spawn duplicate root startup jobs
        // or compete with the main process / LynxBootReceiver during cold boot or package updates.
        if (!isMainProcess()) return

        // Multi-process state synchronization & self-healing for isolated :hud process
        val isAlive = com.noir.lynx.service.LynxFloatingHudService.isHudProcessAlive(this)
        com.noir.lynx.service.LynxFloatingHudService.isRunningFlow.value = isAlive

        // Auto-grant critical overlay and usage stats permissions via root asynchronously on startup
        // (short yield avoids contending with LynxBootReceiver on BOOT_COMPLETED / MY_PACKAGE_REPLACED)
        CoroutineScope(Dispatchers.IO).launch {
            kotlinx.coroutines.delay(1500L)
            if (!shouldRunStartupSync()) return@launch
            markStartupSyncCompleted()
            runCatching {
                com.noir.lynx.data.LynxRepository.grantOverlayPermission()
                com.noir.lynx.data.LynxRepository.grantUsageStatsPermission()
                com.noir.lynx.data.LynxRepository.grantBackgroundKeepAlive()
                com.noir.lynx.data.LynxModuleManager.checkAndSyncModuleSilently(this@LynxApp)
                com.noir.lynx.data.LynxRepository.ensureDaemonRunning()
            }
        }

        val hudFilter = android.content.IntentFilter(com.noir.lynx.service.LynxFloatingHudService.ACTION_HUD_STATE_CHANGED)
        val hudStateReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == com.noir.lynx.service.LynxFloatingHudService.ACTION_HUD_STATE_CHANGED) {
                    val running = intent.getBooleanExtra(com.noir.lynx.service.LynxFloatingHudService.EXTRA_IS_RUNNING, false)
                    com.noir.lynx.service.LynxFloatingHudService.isRunningFlow.value = running
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(hudStateReceiver, hudFilter, android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(hudStateReceiver, hudFilter)
        }
    }

    private fun isMainProcess(): Boolean {
        val processName = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            runCatching {
                java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
            }.getOrNull()
        }
        return processName.isNullOrBlank() || processName == packageName
    }
}
