package com.noir.lynx.service

import com.noir.lynx.core.locale.AppLocale

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.noir.lynx.R
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.safety.OEMRestoreManager
import kotlinx.coroutines.*

/**
 * LynxThermalGuardService — Active background safety watchdog running every 3.0 seconds.
 * 
 * Safety Rules:
 * 1. Battery Temp >= 45°C -> Automatic de-escalation of aggressive thermal mode & battery protection.
 * 2. SoC Temp >= 85°C -> Immediate Emergency Failsafe Restore via OEMRestoreManager to prevent thermal runaway.
 * 3. Deep Sleep Shield -> Automatically suspends polling loops when display is OFF.
 */
class LynxThermalGuardService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isWatchdogRunning = false
    @Volatile
    private var isScreenOn = true
    @Volatile
    private var isPluggedCached = false
    @Volatile
    private var isHyperChargingCached = false
    @Volatile
    private var lastBaselineRestoreMs = 0L

    // Dynamic thresholds (configurable per device profile)
    private var batteryWarningC = 45.0f
    private var socEmergencyC = 85.0f

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    Log.d(TAG, "Screen OFF: Suspending active thermal watchdog polling for deep sleep")
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    Log.d(TAG, "Screen ON: Resuming active thermal watchdog polling")
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    isPluggedCached = true
                    Log.d(TAG, "Power connected: enabling charging thermal watch")
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isPluggedCached = false
                    isHyperChargingCached = false
                    Log.d(TAG, "Power disconnected: releasing charging thermal watch")
                }
                AppLocale.ACTION_LOCALE_CHANGED -> {
                    createNotificationChannel()
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(
                        NOTIFICATION_ID,
                        buildForegroundNotification(
                            AppLocale.getString(this@LynxThermalGuardService, R.string.thermal_guard_notification_status)
                        )
                    )
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        isScreenOn = runCatching {
            getSystemService(PowerManager::class.java)?.isInteractive ?: true
        }.getOrDefault(true)
        isPluggedCached = runCatching {
            val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) > 0
        }.getOrDefault(false)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(AppLocale.ACTION_LOCALE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildForegroundNotification(AppLocale.getString(this@LynxThermalGuardService, R.string.thermal_guard_notification_status)))
        startWatchdog()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.let {
            batteryWarningC = it.getFloatExtra(EXTRA_BATT_WARN, 45.0f)
            socEmergencyC = it.getFloatExtra(EXTRA_SOC_EMERGENCY, 85.0f)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isWatchdogRunning = false
        serviceScope.cancel()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {}
        Log.i(TAG, "LynxThermalGuardService stopped.")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startWatchdog() {
        if (isWatchdogRunning) return
        isWatchdogRunning = true

        serviceScope.launch {
            Log.i(TAG, "Thermal Guard Watchdog loop started. Batt Limit: ${batteryWarningC}°C, SoC Emergency: ${socEmergencyC}°C")
            while (isActive && isWatchdogRunning) {
                val screenOnNow = isScreenOn
                var isHyperCharging = isPluggedCached && isHyperChargingCached
                try {
                    // Deep Sleep Shield: NEVER invoke Shell.cmd while screen is OFF and charger is unplugged
                    // (or known non-Hyper mode), so the CPU stays in deep C-states.
                    if (screenOnNow || isPluggedCached) {
                        val chg = LynxRepository.readState().charging
                        isHyperCharging = isPluggedCached && (chg.chargingMode == "hyper" || chg.extremeChargingEnabled)
                        isHyperChargingCached = isHyperCharging

                        if (screenOnNow || isHyperCharging) {
                            val daemonAlive = com.topjohnwu.superuser.Shell.cmd("pgrep -f '[l]ynxd daemon run' >/dev/null 2>&1 && echo 1 || echo 0")
                                .exec().out.firstOrNull()?.trim() == "1"
                            val zones = LynxRepository.readThermalZones()
                            val battTemp = zones.firstOrNull {
                                val t = it.type.lowercase()
                                t.contains("batt") || t.contains("bms") || t.contains("charger")
                            }?.tempC ?: (LynxRepository.readTelemetry()?.temp?.toFloatOrNull() ?: 0f)

                            val socTemp = zones.filter {
                                val t = it.type.lowercase()
                                t.contains("soc") || t.contains("cpu") || t.contains("tsens") || t.contains("ap")
                            }.maxOfOrNull { it.tempC } ?: battTemp

                            // When native lynxd is active, defer normal 45°C pacing to lynxd to avoid ping-pong
                            // during performance/extreme gaming; still act as a last-resort hard emergency guard >= 51°C.
                            val shouldClamp = if (daemonAlive) {
                                battTemp >= 51f
                            } else {
                                (!isHyperCharging && battTemp >= batteryWarningC) || battTemp >= 51f
                            }
                            if (shouldClamp) {
                                Log.w(TAG, "EMERGENCY: Battery temperature reached ${battTemp}°C (hyper=$isHyperCharging, lynxd=$daemonAlive). Applying protective clamp!")
                                LynxRepository.applyThermalMode("stable")
                            }

                            // Rule 2: Silicon SoC Emergency Check (always active, with 60s cooldown)
                            val nowMs = System.currentTimeMillis()
                            if (socTemp >= socEmergencyC && (nowMs - lastBaselineRestoreMs >= BASELINE_RESTORE_COOLDOWN_MS)) {
                                lastBaselineRestoreMs = nowMs
                                Log.e(TAG, "CRITICAL: Silicon SoC temperature reached ${socTemp}°C (>= ${socEmergencyC}°C). Executing Emergency Baseline Restore!")
                                OEMRestoreManager.restoreCapturedBaseline()
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Watchdog polling cycle error: ${e.message}")
                }
                delay(if (!screenOnNow && !isHyperCharging) 15000L else if (isHyperCharging) 3000L else 5000L)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                AppLocale.getString(this@LynxThermalGuardService, R.string.thermal_guard_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = AppLocale.getString(this@LynxThermalGuardService, R.string.thermal_guard_channel_description)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(statusText: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(AppLocale.getString(this@LynxThermalGuardService, R.string.thermal_guard_channel_name))
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "LynxThermalGuard"
        private const val CHANNEL_ID = "lynx_thermal_guard_channel"
        private const val NOTIFICATION_ID = 4099
        private const val BASELINE_RESTORE_COOLDOWN_MS = 60_000L

        const val EXTRA_BATT_WARN = "extra_batt_warn"
        const val EXTRA_SOC_EMERGENCY = "extra_soc_emergency"

        fun start(context: Context, battWarnC: Float? = null, socEmergC: Float? = null) {
            val profile = com.noir.lynx.hardware.ThermalProfileManager.resolveActiveProfile()
            val finalBattWarn = battWarnC ?: profile.limits.batteryWarningC
            val finalSocEmerg = socEmergC ?: profile.limits.socEmergencyC
            val intent = Intent(context, LynxThermalGuardService::class.java).apply {
                putExtra(EXTRA_BATT_WARN, finalBattWarn)
                putExtra(EXTRA_SOC_EMERGENCY, finalSocEmerg)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start LynxThermalGuardService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, LynxThermalGuardService::class.java))
            } catch (_: Exception) {}
        }
    }
}
