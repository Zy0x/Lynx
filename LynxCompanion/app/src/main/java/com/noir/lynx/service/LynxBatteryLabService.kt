package com.noir.lynx.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.BatteryHealthStats
import com.noir.lynx.data.LynxBatteryTelemetryRepository
import com.noir.lynx.feature.battery.lab.BatteryLabSessionManager
import com.noir.lynx.ui.MainActivity
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * LynxBatteryLabService — Standalone, read-only, crash-safe foreground recorder
 * for Lab Baterai & Daya. Survives app close, tab switch, and screen OFF cleanly.
 * Never writes any sysfs node or touches native charging invariants.
 */
class LynxBatteryLabService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var recorderJob: Job? = null
    private var startEnrichJob: Job? = null
    private val finalizing = AtomicBoolean(false)

    @Volatile
    private var stopRequested = false
    @Volatile
    private var isScreenOn = true
    @Volatile
    private var dmesgCursorSec = -1.0
    @Volatile
    private var lastDetails: BatteryDetails? = null
    @Volatile
    private var lastHealth: BatteryHealthStats = BatteryHealthStats()
    private var lastSampledMinute = 0
    private var lastCurrentMa = 0
    private var lastVbusMv = 0
    private var lastProtocol = ""
    private var lastTempC = 0f
    private var lastUiSoc = -1
    private var lastFgSoc = -1f
    private var lastPlugged = false
    private var lastLimiterFlags = ""
    private var sawCharging = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = this@LynxBatteryLabService
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    BatteryLabSessionManager.appendEvent(
                        ctx,
                        if (AppLocale.isEnglish(ctx)) "Screen turned off — recording stays active"
                        else "Layar mati — rekaman tetap aktif",
                        kind = "screen"
                    )
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    BatteryLabSessionManager.appendEvent(
                        ctx,
                        if (AppLocale.isEnglish(ctx)) "Screen turned on" else "Layar menyala",
                        kind = "screen"
                    )
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    BatteryLabSessionManager.appendEvent(
                        ctx,
                        if (AppLocale.isEnglish(ctx)) "Power connected" else "Charger terhubung",
                        severity = "ok",
                        kind = "adapter"
                    )
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    BatteryLabSessionManager.appendEvent(
                        ctx,
                        if (AppLocale.isEnglish(ctx)) "Power disconnected" else "Charger dilepas",
                        severity = "warn",
                        kind = "adapter"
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
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stateReceiver, filter)
        }
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val reason = intent.getStringExtra(EXTRA_STOP_REASON) ?: if (AppLocale.isEnglish(this)) "Notification" else "Notifikasi"
                stopAndFinalize(reason)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (recorderJob?.isActive != true || stopRequested) {
                    stopRequested = false
                    finalizing.set(false)
                    BatteryLabSessionManager.loadSessions(this)
                    val initialLevel = intent.getIntExtra(EXTRA_LEVEL, 0)
                    startForegroundCompat(buildNotification(initialLevel, 0f))
                    startRecordingLoop(initialLevel)
                }
                return START_STICKY
            }
            else -> {
                if (recorderJob?.isActive != true) stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        stopRequested = true
        recorderJob?.cancel()
        startEnrichJob?.cancel()
        runCatching { unregisterReceiver(stateReceiver) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                AppLocale.getString(this, R.string.bat_lab_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(level: Int, watt: Float): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_BATTERY_LAB, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, LynxBatteryLabService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_STOP_REASON, if (AppLocale.isEnglish(this@LynxBatteryLabService)) "Notification" else "Notifikasi")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val wattStr = String.format(Locale.US, "%.1f W", watt)
        val screenOff = AppLocale.getString(this, R.string.bat_lab_notif_screen_off)
        val body = "$level% · $wattStr · $screenOff"
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(AppLocale.getString(this, R.string.bat_lab_notif_title))
            .setContentText(body)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    AppLocale.getString(this, R.string.bat_lab_notif_stop),
                    stopIntent
                ).build()
            )
            .build()
    }

    private fun updateNotification(level: Int, watt: Float) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(level, watt))
    }

    private fun captureSysfsSnapshot(details: BatteryDetails?): String = runCatching {
        val sb = StringBuilder()
        sb.appendLine("# Read-only power_supply & thermal snapshot")
        if (details != null) {
            sb.appendLine("level=${details.level}")
            sb.appendLine("status=${details.status}")
            sb.appendLine("health=${details.health}")
            sb.appendLine("temp_c=${details.tempC}")
            sb.appendLine("voltage_mv=${details.voltageMv}")
            sb.appendLine("current_ma=${details.currentMa}")
            sb.appendLine("adapter_voltage_mv=${details.adapterVoltageMv}")
            sb.appendLine("adapter_current_ma=${details.adapterCurrentMa}")
            sb.appendLine("efficiency_pct=${details.chargingEfficiencyPercent}")
            sb.appendLine("protocol=${details.fastChargeProtocol}")
            sb.appendLine("active_ic=${details.activeICName}")
            sb.appendLine("capacity_centi=${details.capacityCenti}")
            sb.appendLine("hyper_decimal=${details.hyperDecimalActive}")
            sb.appendLine("kernel_rfc_fast_ta=${details.kernelRfcFastTa}")
            sb.appendLine("game_guard_layer=${details.gameChargeGuardLayer}")
            sb.appendLine("game_guard_ma=${details.gameChargeGuardMa}")
            sb.appendLine("cable_resistance_mohm=${details.cableResistanceMohm}")
            if (details.rawAdcDetails.isNotEmpty()) {
                sb.appendLine("\n[rawAdcDetails]")
                details.rawAdcDetails.forEach { (k, v) -> sb.appendLine("$k=$v") }
            }
            if (details.thermalZoneMatrix.isNotEmpty()) {
                sb.appendLine("\n[thermalZoneMatrix]")
                details.thermalZoneMatrix.forEach { (k, v) -> sb.appendLine("$k=${String.format(Locale.US, "%.1f", v)}C") }
            }
        }
        val extra = Shell.cmd(
            "head -n 40 /sys/class/power_supply/battery/uevent /sys/class/power_supply/usb/uevent 2>/dev/null; " +
                "echo '---soc_centi---'; cat /proc/lynx/soc_centi 2>/dev/null; " +
                "echo '---hyper_charge---'; cat /proc/lynx/hyper_charge 2>/dev/null; " +
                "echo '---game_guard---'; cat /dev/lynx_game_charge_guard 2>/dev/null"
        ).exec().out
        if (extra.isNotEmpty()) {
            sb.appendLine("\n[power_supply]")
            extra.forEach { sb.appendLine(it) }
        }
        sb.toString()
    }.getOrDefault("[Snapshot unavailable]")

    private fun captureIncrementalDmesg() {
        runCatching {
            val raw = Shell.cmd(BatteryLabSessionManager.buildChargingDmesgCommand()).exec().out
            val (fresh, newCursor) = BatteryLabSessionManager.filterNewChargingDmesgLines(raw, dmesgCursorSec)
            dmesgCursorSec = newCursor
            if (fresh.isNotEmpty()) {
                BatteryLabSessionManager.appendDmesgLines(this, fresh)
            }
        }
    }

    private fun startRecordingLoop(initialLevel: Int) {
        recorderJob?.cancel()
        startEnrichJob?.cancel()
        recorderJob = scope.launch {
            // 1. Fast snapshot (~30 ms) so RECORDING flips immediately without stalling on 31 thermal zones / dmesg.
            val fast = withTimeoutOrNull(1200L) {
                runCatching { LynxBatteryTelemetryRepository.readBatteryFastSnapshot(this@LynxBatteryLabService) }.getOrNull()
            }
            if (stopRequested || !isActive) return@launch

            val seedDetails = BatteryDetails(
                level = fast?.level ?: initialLevel,
                status = fast?.status ?: "Unknown",
                tempC = fast?.tempC ?: 0f,
                voltageMv = fast?.voltageMv ?: 0,
                currentMa = fast?.currentMa ?: 0,
                chargeCounterMah = fast?.chargeCounterMah ?: 0,
                chargerWatt = fast?.watt ?: 0f,
                isPlugged = fast?.isPlugged == true
            )
            lastDetails = seedDetails
            val seedSamples = BatteryLabSessionManager.consumePendingSeedSamples()
            BatteryLabSessionManager.beginSession(
                context = this@LynxBatteryLabService,
                details = seedDetails,
                health = lastHealth,
                sysfsStartSnapshot = "",
                seedSamples = seedSamples
            )
            seedBaselines(seedDetails)
            updateNotification(seedDetails.level, BatteryLabSessionManager.computeWatt(seedDetails, seedDetails.voltageMv, seedDetails.currentMa))

            // 2. Non-blocking background enrichment for start sysfs snapshot, health, and initial dmesg cursor.
            startEnrichJob = scope.launch {
                val full = withTimeoutOrNull(3500L) {
                    runCatching { LynxBatteryTelemetryRepository.readBatteryDetails(includeDeepAdcAndTz = true) }.getOrNull()
                }
                if (stopRequested || !isActive) return@launch
                if (full != null) {
                    lastDetails = full
                    BatteryLabSessionManager.updateTelemetry(this@LynxBatteryLabService, full, lastHealth)
                    seedBaselines(full)
                }
                val health = withTimeoutOrNull(2000L) { runCatching { readHealthQuick(full ?: lastDetails) }.getOrNull() }
                if (health != null) lastHealth = health
                if (stopRequested || !isActive) return@launch
                val snap = withTimeoutOrNull(2500L) { captureSysfsSnapshot(full ?: lastDetails) }.orEmpty()
                BatteryLabSessionManager.saveStartSnapshot(this@LynxBatteryLabService, full ?: lastDetails, snap)
                if (!stopRequested && isActive) {
                    withTimeoutOrNull(2000L) { captureIncrementalDmesg() }
                }
            }

            // 3. Fast 1 Hz live sample loop; heavier protocol/limiter & dmesg checks run periodically.
            var tick = 0
            while (isActive && !stopRequested && BatteryLabSessionManager.sessionState.value.isRunning) {
                delay(SAMPLE_INTERVAL_MS)
                if (stopRequested || !isActive || !BatteryLabSessionManager.sessionState.value.isRunning) break
                tick++

                val f = withTimeoutOrNull(1200L) {
                    runCatching { LynxBatteryTelemetryRepository.readBatteryFastSnapshot(this@LynxBatteryLabService) }.getOrNull()
                }
                if (stopRequested || !isActive) break
                if (f != null) {
                    if (f.isCharging) sawCharging = true
                    BatteryLabSessionManager.updateFastSample(
                        context = this@LynxBatteryLabService,
                        level = f.level,
                        voltageMv = f.voltageMv,
                        currentMa = f.currentMa,
                        tempC = f.tempC,
                        chargeCounterMah = f.chargeCounterMah,
                        isPlugged = f.isPlugged,
                        isCharging = f.isCharging,
                        status = f.status
                    )
                    if (tick % 2 == 0) {
                        updateNotification(f.level, f.watt)
                    }
                    if (sawCharging && BatteryLabSessionManager.sessionState.value.elapsedSeconds >= 15L && f.level >= 100 && f.currentMa < 200) {
                        stopAndFinalize(if (AppLocale.isEnglish(this@LynxBatteryLabService)) "Full 100%" else "Penuh 100%")
                        break
                    }
                }

                // Every 4s: richer read for VBUS/IBUS/protocol/limiters & minute buckets
                if (tick % 4 == 0 && !stopRequested) {
                    val deep = tick % 60 == 0 || (f?.tempC ?: lastDetails?.tempC ?: 0f) >= 42f
                    val d = withTimeoutOrNull(3000L) {
                        runCatching { LynxBatteryTelemetryRepository.readBatteryDetails(includeDeepAdcAndTz = deep) }.getOrNull()
                    }
                    if (stopRequested || !isActive) break
                    if (d != null) {
                        lastDetails = d
                        if (d.isCharging) sawCharging = true
                        BatteryLabSessionManager.updateTelemetry(this@LynxBatteryLabService, d, lastHealth)
                        detectAndLogEvents(d)

                        val elapsed = BatteryLabSessionManager.sessionState.value.elapsedSeconds
                        val targetMinute = (elapsed / 60L).toInt()
                        if (elapsed >= 60L && targetMinute > lastSampledMinute) {
                            lastSampledMinute = targetMinute
                            val bucket = BatteryLabSessionManager.buildMinuteBucket(
                                minute = targetMinute,
                                timestampMs = System.currentTimeMillis(),
                                elapsedSeconds = elapsed,
                                screenOn = isScreenOn,
                                details = d,
                                fgSoc = BatteryLabSessionManager.extractFgSoc(d)
                            )
                            BatteryLabSessionManager.appendMinuteBucket(this@LynxBatteryLabService, bucket)
                        }
                    }
                }

                if (tick % 8 == 0 && !stopRequested) {
                    withTimeoutOrNull(2000L) { captureIncrementalDmesg() }
                }
            }
        }
    }

    private fun seedBaselines(d: BatteryDetails?) {
        lastSampledMinute = 0
        lastCurrentMa = d?.currentMa ?: 0
        lastVbusMv = d?.adapterVoltageMv ?: 0
        lastProtocol = d?.fastChargeProtocol.orEmpty()
        lastTempC = d?.tempC ?: 0f
        lastUiSoc = d?.level ?: -1
        lastFgSoc = BatteryLabSessionManager.extractFgSoc(d) ?: -1f
        lastPlugged = d?.isPlugged == true
        lastLimiterFlags = BatteryLabSessionManager.buildLimiterFlags(d)
        sawCharging = d?.isCharging == true
    }

    private fun detectAndLogEvents(d: BatteryDetails) {
        val en = AppLocale.isEnglish(this)
        if (d.isPlugged != lastPlugged) {
            lastPlugged = d.isPlugged
            val msg = if (d.isPlugged) {
                val v = if (d.adapterVoltageMv > 0) String.format(Locale.US, " · %.2f V", d.adapterVoltageMv / 1000f) else ""
                if (en) "Adapter connected$v" else "Adaptor tersambung$v"
            } else {
                if (en) "Adapter disconnected" else "Adaptor dilepas"
            }
            BatteryLabSessionManager.appendEvent(this, msg, if (d.isPlugged) "ok" else "warn", "adapter")
        }
        if (lastVbusMv > 0 && d.adapterVoltageMv > 0 && abs(d.adapterVoltageMv - lastVbusMv) >= 400) {
            BatteryLabSessionManager.appendEvent(
                this,
                String.format(Locale.US, if (en) "VBUS changed %.2f V → %.2f V" else "VBUS berubah %.2f V → %.2f V", lastVbusMv / 1000f, d.adapterVoltageMv / 1000f),
                "warn",
                "vbus"
            )
            lastVbusMv = d.adapterVoltageMv
        } else if (lastVbusMv == 0 && d.adapterVoltageMv > 0) {
            lastVbusMv = d.adapterVoltageMv
        }
        if (d.fastChargeProtocol.isNotBlank() && d.fastChargeProtocol != lastProtocol && lastProtocol.isNotBlank()) {
            BatteryLabSessionManager.appendEvent(
                this,
                if (en) "Protocol changed: ${d.fastChargeProtocol}" else "Protokol berubah: ${d.fastChargeProtocol}",
                kind = "protocol"
            )
        }
        if (d.fastChargeProtocol.isNotBlank()) lastProtocol = d.fastChargeProtocol

        if (abs(lastCurrentMa) >= 150 && abs(d.currentMa - lastCurrentMa).toFloat() / abs(lastCurrentMa) >= 0.15f) {
            val prevFmt = if (lastCurrentMa > 0) "+$lastCurrentMa" else "$lastCurrentMa"
            val curFmt = if (d.currentMa > 0) "+${d.currentMa}" else "${d.currentMa}"
            val dropped = abs(d.currentMa) < abs(lastCurrentMa)
            BatteryLabSessionManager.appendEvent(
                this,
                if (en) "Current $prevFmt → $curFmt mA" else "Arus $prevFmt → $curFmt mA",
                if (dropped && d.currentMa > 0) "warn" else "",
                "current"
            )
            lastCurrentMa = d.currentMa
        } else if (lastCurrentMa == 0) {
            lastCurrentMa = d.currentMa
        }

        if (abs(d.tempC - lastTempC) >= 1.0f && lastTempC > 0f) {
            val sev = if (d.tempC >= 43f) "err" else if (d.tempC >= 39f) "warn" else ""
            BatteryLabSessionManager.appendEvent(
                this,
                String.format(Locale.US, if (en) "Temp %.1f°C → %.1f°C" else "Suhu %.1f°C → %.1f°C", lastTempC, d.tempC),
                sev,
                "temp"
            )
            lastTempC = d.tempC
        } else if (lastTempC <= 0f) {
            lastTempC = d.tempC
        }

        val curFg = BatteryLabSessionManager.extractFgSoc(d)
        if (lastUiSoc in 0..100 && d.level != lastUiSoc) {
            val deltaTxt = curFg?.let { String.format(Locale.US, " (FG %.1f%%)", it) }.orEmpty()
            BatteryLabSessionManager.appendEvent(
                this,
                if (en) "UI SoC $lastUiSoc% → ${d.level}%$deltaTxt" else "UI SoC $lastUiSoc% → ${d.level}%$deltaTxt",
                kind = "soc"
            )
            lastUiSoc = d.level
            if (curFg != null) lastFgSoc = curFg
        } else if (lastUiSoc < 0) {
            lastUiSoc = d.level
        }

        val lim = BatteryLabSessionManager.buildLimiterFlags(d)
        if (lim != lastLimiterFlags) {
            lastLimiterFlags = lim
            BatteryLabSessionManager.appendEvent(
                this,
                if (lim.isBlank()) {
                    if (en) "Active limiters cleared" else "Pembatas daya dilepas"
                } else {
                    if (en) "Limiter updated: ${lim.replace("|", ", ")}" else "Pembatas berubah: ${lim.replace("|", ", ")}"
                },
                if (lim.contains("emergency") || lim.contains("limit")) "warn" else "",
                "limiter"
            )
        }
    }

    private fun readHealthQuick(d: BatteryDetails?): BatteryHealthStats {
        val raw = runCatching {
            Shell.cmd(
                "fd=\$(cat /sys/class/power_supply/battery/charge_full_design 2>/dev/null || cat /sys/class/power_supply/bms/charge_full_design 2>/dev/null || echo 0); " +
                    "fa=\$(cat /sys/class/power_supply/battery/charge_full 2>/dev/null || cat /sys/class/power_supply/bms/charge_full 2>/dev/null || echo 0); " +
                    "echo \"\$fd|\$fa\""
            ).exec().out.firstOrNull()?.trim().orEmpty()
        }.getOrDefault("")
        val parts = raw.split("|")
        fun normMah(s: String?): Int {
            val v = s?.trim()?.toLongOrNull() ?: 0L
            return when {
                v in 1_000L..20_000L -> v.toInt()
                v > 100_000L -> (v / 1000L).toInt()
                else -> 0
            }
        }
        val design = normMah(parts.getOrNull(0))
        val actual = normMah(parts.getOrNull(1))
        val pct = if (design > 0 && actual > 0) ((actual.toFloat() / design) * 100f).toInt().coerceIn(1, 100) else 0
        return BatteryHealthStats(
            isSupported = design > 0 && actual > 0,
            healthPct = pct,
            cycleCount = d?.cycleCount ?: -1,
            designedCapacityMah = design,
            actualCapacityMah = actual
        )
    }

    private fun stopAndFinalize(reason: String) {
        stopRequested = true
        BatteryLabSessionManager.markStopping()
        if (!finalizing.compareAndSet(false, true)) return
        recorderJob?.cancel()
        startEnrichJob?.cancel()
        scope.launch {
            var savedId: String? = null
            val endDetails = lastDetails
            val endHealth = lastHealth
            try {
                // Finalize immediately from the latest 1 Hz reading so Stop returns in < 200 ms.
                if (BatteryLabSessionManager.sessionState.value.isRunning) {
                    savedId = BatteryLabSessionManager.finishSession(
                        context = this@LynxBatteryLabService,
                        details = endDetails,
                        health = endHealth,
                        stopReason = reason,
                        sysfsEndSnapshot = ""
                    )
                } else {
                    BatteryLabSessionManager.resetToIdle()
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                // Capture end sysfs snapshot + tail dmesg asynchronously into the unique saved session folder.
                if (savedId != null) {
                    val freshDmesg = withTimeoutOrNull(1800L) {
                        runCatching {
                            val raw = Shell.cmd(BatteryLabSessionManager.buildChargingDmesgCommand()).exec().out
                            val (fresh, newCursor) = BatteryLabSessionManager.filterNewChargingDmesgLines(raw, dmesgCursorSec)
                            dmesgCursorSec = newCursor
                            fresh
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                    val endSnap = withTimeoutOrNull(1800L) { captureSysfsSnapshot(endDetails) }.orEmpty()
                    BatteryLabSessionManager.saveEndArtifacts(
                        context = this@LynxBatteryLabService,
                        sessionId = savedId,
                        sysfsEndSnapshot = endSnap,
                        dmesgLines = freshDmesg
                    )
                }
                Log.i(TAG, "BatteryLab recording finalized: $reason (id=$savedId)")
            } finally {
                finalizing.set(false)
                stopSelf()
            }
        }
    }

    companion object {
        private const val TAG = "LynxBatteryLabService"
        private const val CHANNEL_ID = "lynx_battery_lab"
        private const val NOTIFICATION_ID = 8842
        private const val SAMPLE_INTERVAL_MS = 1000L

        const val ACTION_START = "com.noir.lynx.BATTERY_LAB_START"
        const val ACTION_STOP = "com.noir.lynx.BATTERY_LAB_STOP"
        const val EXTRA_LEVEL = "extra_level"
        const val EXTRA_STOP_REASON = "extra_stop_reason"
        const val EXTRA_OPEN_BATTERY_LAB = "extra_open_battery_lab"

        fun start(context: Context, level: Int) {
            val intent = Intent(context, LynxBatteryLabService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LEVEL, level)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context, reason: String = "Manual") {
            val intent = Intent(context, LynxBatteryLabService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_STOP_REASON, reason)
            }
            runCatching { context.startService(intent) }
        }
    }
}
