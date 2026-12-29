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
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.data.LynxBenchmarkRepository
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.feature.benchmark.BenchmarkDropEvent
import com.noir.lynx.feature.benchmark.BenchmarkEvent
import com.noir.lynx.feature.benchmark.BenchmarkFrameSample
import com.noir.lynx.feature.benchmark.BenchmarkProcessSample
import com.noir.lynx.feature.benchmark.BenchmarkSessionManager
import com.noir.lynx.feature.benchmark.BenchmarkShaderSnapshot
import com.noir.lynx.feature.benchmark.SavedBenchmarkSession
import com.noir.lynx.ui.MainActivity
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * LynxBenchmarkService — Read-only, crash-safe foreground frame & event recorder.
 * Survives switching into games or screen-off; captures frames, crashes/ANR, tombstones,
 * PID/RSS/LMK, delta dmesg, and shader/EGL/Vulkan blob cache diffs without altering tuning.
 */
class LynxBenchmarkService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var recorderJob: Job? = null

    @Volatile
    private var isScreenOn = true
    @Volatile
    private var dmesgCursorSec = -1.0
    @Volatile
    private var isFinalizing = false

    private val frameSamples = mutableListOf<BenchmarkFrameSample>()
    private val procSamples = mutableListOf<BenchmarkProcessSample>()
    private val events = mutableListOf<BenchmarkEvent>()
    private val dropEvents = mutableListOf<BenchmarkDropEvent>()
    private val dmesgLines = mutableListOf<String>()
    private val logcatLines = mutableListOf<String>()
    private val shaderCompileLines = mutableListOf<String>()

    private var sessionId = ""
    private var startTimeMs = 0L
    private var startWallEpochSec = 0L
    private var mode = "timed"
    private var plannedDurationSec = 60
    private var targetPkg = ""
    private var targetName = ""
    private var activeLayer = ""
    private var targetHz = 60
    private var activeProfile = ""
    private var pidStart = -1
    private var lastPid = -1
    private var pidRestarts = 0
    private var rssStartMb = -1f
    private var rssEndMb = -1f
    private var memAvailMinMb = -1L
    private var crashCount = 0
    private var anrCount = 0
    private var lmkCount = 0
    private var gcSpikes = 0
    private var shaderStart = BenchmarkShaderSnapshot()
    private var settingsSnapshot = ""
    private var startTombstones: Set<String> = emptySet()
    private var startAnrs: Set<String> = emptySet()
    private var lastCpuSamples = mutableListOf<Int>()
    private var lastGpuSamples = mutableListOf<Int>()
    private var lastGpuLoadSamples = mutableListOf<Int>()
    private var lastTempSamples = mutableListOf<Float>()
    private var lastWattSamples = mutableListOf<Float>()
    private var rendererHint = ""

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    addEvent("Proses", if (AppLocale.isEnglish(this@LynxBenchmarkService)) "Screen turned off — recording stays active" else "Layar mati — rekaman tetap aktif")
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    addEvent("Proses", if (AppLocale.isEnglish(this@LynxBenchmarkService)) "Screen turned on" else "Layar menyala")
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
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val save = intent.getBooleanExtra(EXTRA_SAVE, true)
                scope.launch { finalizeSession(save = save) }
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (recorderJob?.isActive != true && !isFinalizing) {
                    BenchmarkSessionManager.loadSessions(this)
                    mode = intent.getStringExtra(EXTRA_MODE) ?: "timed"
                    plannedDurationSec = intent.getIntExtra(EXTRA_DURATION_SEC, if (mode == "free") 0 else 60)
                    targetPkg = intent.getStringExtra(EXTRA_TARGET_PKG)?.trim().orEmpty()
                    targetName = intent.getStringExtra(EXTRA_TARGET_NAME)?.trim().orEmpty()
                    startForegroundCompat(buildNotification(0L, 0f, plannedDurationSec))
                    startRecordingLoop()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        recorderJob?.cancel()
        runCatching { unregisterReceiver(screenReceiver) }
        scope.cancel()
        if (!isFinalizing) {
            BenchmarkSessionManager.resetLiveState()
        }
        super.onDestroy()
    }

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
                if (AppLocale.isEnglish(this)) "Benchmark Lab Recording" else "Perekaman Lab Benchmark",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(elapsedSec: Long, fps: Float, totalSec: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_BENCHMARK_LAB, true)
        }
        val openPending = PendingIntent.getActivity(
            this, 44, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, LynxBenchmarkService::class.java).apply {
            action = ACTION_STOP
            putExtra(EXTRA_SAVE, true)
        }
        val stopPending = PendingIntent.getService(
            this, 45, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val en = AppLocale.isEnglish(this)
        val timeText = if (totalSec > 0) {
            val rem = (totalSec - elapsedSec).coerceAtLeast(0L)
            "${rem}s"
        } else {
            BenchmarkSessionManager.formatDuration(elapsedSec)
        }
        val fpsText = if (fps > 0f) String.format(Locale.US, " · %.0f FPS", fps) else ""
        val sub = "$timeText$fpsText · Frame · Crash · dmesg · Shader"
        val stopLabel = if (en) "Stop" else "Berhenti"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (en) "Lynx · Recording frame test" else "Lynx · Merekam uji frame")
                .setContentText(sub)
                .setContentIntent(openPending)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, stopLabel, stopPending).build())
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (en) "Lynx · Recording frame test" else "Lynx · Merekam uji frame")
                .setContentText(sub)
                .setContentIntent(openPending)
                .setOngoing(true)
                .build()
        }
    }

    private fun updateNotification(elapsedSec: Long, fps: Float) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(elapsedSec, fps, plannedDurationSec))
    }

    private fun addEvent(source: String, message: String, severity: String = "") {
        val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
        synchronized(events) {
            if (events.size < 300) {
                events.add(BenchmarkEvent(elapsed, System.currentTimeMillis(), source, message, severity))
            }
        }
    }

    private fun startRecordingLoop() {
        frameSamples.clear()
        procSamples.clear()
        events.clear()
        dropEvents.clear()
        dmesgLines.clear()
        logcatLines.clear()
        shaderCompileLines.clear()
        lastCpuSamples.clear()
        lastGpuSamples.clear()
        lastGpuLoadSamples.clear()
        lastTempSamples.clear()
        lastWattSamples.clear()
        sessionId = UUID.randomUUID().toString()
        startTimeMs = System.currentTimeMillis()
        startWallEpochSec = startTimeMs / 1000L
        pidStart = -1
        lastPid = -1
        pidRestarts = 0
        rssStartMb = -1f
        rssEndMb = -1f
        memAvailMinMb = -1L
        crashCount = 0
        anrCount = 0
        lmkCount = 0
        gcSpikes = 0
        dmesgCursorSec = -1.0
        activeLayer = ""
        rendererHint = ""
        isFinalizing = false

        BenchmarkSessionManager.updateLiveState {
            it.copy(
                isRunning = true,
                mode = mode,
                targetPackage = targetPkg,
                targetAppName = targetName,
                durationSeconds = plannedDurationSec,
                remainingSeconds = plannedDurationSec,
                elapsedSeconds = 0L,
                liveFps = 0f,
                liveTempC = 0f,
                livePid = -1,
                liveEventsCount = 0,
                crashCount = 0,
                statusNote = if (targetPkg.isBlank()) {
                    if (AppLocale.isEnglish(this)) "Waiting for active app..." else "Menunggu aplikasi aktif..."
                } else ""
            )
        }

        recorderJob = scope.launch {
            val en = AppLocale.isEnglish(this@LynxBenchmarkService)
            // 1. Initial hardware/config/dmesg/tombstone/shader baselines (read-only)
            targetHz = LynxBenchmarkRepository.readActiveDisplayHz()
            activeProfile = runCatching { LynxRepository.readCurrentProfileFast() }.getOrDefault("")
            if (!LynxBenchmarkRepository.isValidTargetPackage(targetPkg)) {
                val top = LynxBenchmarkRepository.getTopAppPackage()
                if (top.isNotBlank()) targetPkg = top
            }
            if (targetPkg.isNotBlank()) {
                val meta = LynxBenchmarkRepository.readPackageMeta(targetPkg)
                targetName = meta.appName
                activeLayer = LynxBenchmarkRepository.readTargetSurfaceFlingerLayer(targetPkg)
                pidStart = LynxBenchmarkRepository.findPidForPackage(targetPkg)
                lastPid = pidStart
                shaderStart = LynxBenchmarkRepository.readShaderBlobSnapshot(targetPkg)
                val qPkg = ShellEscape.quote(targetPkg)
                Shell.cmd("dumpsys SurfaceFlinger --timestats -enable 2>/dev/null; dumpsys SurfaceFlinger --timestats -clear 2>/dev/null; dumpsys gfxinfo $qPkg reset 2>/dev/null").exec()
                addEvent(
                    "Proses",
                    if (en) "Started · ${meta.appName}${if (pidStart > 0) " (PID $pidStart)" else ""}"
                    else "Dimulai · ${meta.appName}${if (pidStart > 0) " (PID $pidStart)" else ""}",
                    "ok"
                )
                if (shaderStart.available) {
                    addEvent(
                        "Shader",
                        String.format(
                            Locale.US,
                            if (en) "Initial cache: %.1f MB (%d files)" else "Cache awal: %.1f MB (%d berkas)",
                            shaderStart.totalKb / 1024f, shaderStart.totalFiles
                        )
                    )
                }
            } else {
                Shell.cmd("dumpsys SurfaceFlinger --timestats -enable 2>/dev/null; dumpsys SurfaceFlinger --timestats -clear 2>/dev/null").exec()
                addEvent("Proses", if (en) "Auto-detect active — open your target app" else "Deteksi otomatis aktif — buka aplikasi target")
            }

            settingsSnapshot = LynxBenchmarkRepository.readSystemSnapshotText(targetPkg, activeProfile)
            startTombstones = LynxBenchmarkRepository.listDirBasenames("/data/tombstones")
            startAnrs = LynxBenchmarkRepository.listDirBasenames("/data/anr")
            // Advance dmesg cursor to "now" so pre-session boot chatter isn't duplicated
            runCatching {
                val initialDmesg = Shell.cmd("dmesg 2>/dev/null | tail -n 120").exec().out
                val (_, cur) = BenchmarkSessionManager.filterNewDmesgLines(initialDmesg, -1.0, targetPkg)
                dmesgCursorSec = cur
            }

            var lastSlowPollSec = -10L
            var lastNotifSec = -1L
            var lastGpuClock = 0
            var peakGpuSeen = 0
            val jankThreshold = (1000f / max(30, targetHz)) * 2.0f

            while (isActive && !isFinalizing) {
                val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
                if (plannedDurationSec > 0 && elapsed >= plannedDurationSec) {
                    break
                }

                // Dynamic auto-detect latch if user started before switching into the game
                if (targetPkg.isBlank()) {
                    val top = LynxBenchmarkRepository.getTopAppPackage()
                    if (top.isNotBlank()) {
                        targetPkg = top
                        val meta = LynxBenchmarkRepository.readPackageMeta(top)
                        targetName = meta.appName
                        activeLayer = LynxBenchmarkRepository.readTargetSurfaceFlingerLayer(top)
                        pidStart = LynxBenchmarkRepository.findPidForPackage(top)
                        lastPid = pidStart
                        shaderStart = LynxBenchmarkRepository.readShaderBlobSnapshot(top)
                        val qPkg = ShellEscape.quote(top)
                        Shell.cmd("dumpsys SurfaceFlinger --timestats -clear 2>/dev/null; dumpsys gfxinfo $qPkg reset 2>/dev/null").exec()
                        addEvent("Proses", if (en) "Locked target: ${meta.appName} ($top)" else "Target terdeteksi: ${meta.appName} ($top)", "ok")
                    }
                }

                val tel = runCatching { LynxRepository.readFloatingHudTelemetry() }.getOrNull()
                val cpuMhz = tel?.cpuFreqMhz ?: 0
                val gpuMhz = tel?.gpuFreqMhz ?: 0
                val gpuLoad = tel?.gpuLoadPct ?: 0
                val tempC = tel?.battTempC ?: 0f
                val watt = tel?.battWatt ?: 0f

                if (cpuMhz > 0) lastCpuSamples.add(cpuMhz)
                if (gpuMhz > 0) {
                    lastGpuSamples.add(gpuMhz)
                    if (gpuMhz > peakGpuSeen) peakGpuSeen = gpuMhz
                }
                if (gpuLoad > 0) lastGpuLoadSamples.add(gpuLoad)
                if (tempC > 0f) lastTempSamples.add(tempC)
                if (watt > 0.05f) lastWattSamples.add(watt)

                val layerMs = if (activeLayer.isNotBlank()) LynxBenchmarkRepository.readLayerFrameDurationMs(activeLayer) else null
                val ftMs = layerMs ?: if (tel != null && tel.renderFps > 0) {
                    ((1000f / tel.renderFps) * 100f).roundToInt() / 100f
                } else 0f

                if (ftMs > 0f) {
                    synchronized(frameSamples) {
                        frameSamples.add(
                            BenchmarkFrameSample(
                                elapsedSec = elapsed,
                                timestampMs = System.currentTimeMillis(),
                                frameDurationMs = ftMs,
                                cpuClockMhz = cpuMhz,
                                gpuClockMhz = gpuMhz,
                                gpuLoadPct = gpuLoad,
                                tempC = tempC,
                                watt = watt,
                                displayHz = targetHz
                            )
                        )
                    }
                    if (ftMs > jankThreshold && dropEvents.size < 40) {
                        val (src, cause) = classifyDrop(ftMs, tempC, gpuMhz, lastGpuClock, peakGpuSeen, gpuLoad, en)
                        dropEvents.add(BenchmarkDropEvent(elapsed.toInt(), ftMs, src, cause, gpuMhz, gpuLoad, tempC))
                    }
                }
                if (gpuMhz > 0) lastGpuClock = gpuMhz

                // Slow poll every 4s: /proc/<pid> memory, PID restart detection & delta dmesg
                if (elapsed - lastSlowPollSec >= 4L) {
                    lastSlowPollSec = elapsed
                    if (targetPkg.isNotBlank()) {
                        val curPid = LynxBenchmarkRepository.findPidForPackage(targetPkg)
                        if (curPid > 0 && pidStart <= 0) pidStart = curPid
                        if (curPid > 0 && lastPid > 0 && curPid != lastPid) {
                            pidRestarts++
                            addEvent(
                                "Crash",
                                if (en) "Process restarted: PID $lastPid → $curPid" else "Proses restart: PID $lastPid → $curPid",
                                "warn"
                            )
                        }
                        if (curPid > 0) lastPid = curPid
                        val pm = LynxBenchmarkRepository.readProcessMemSnapshot(elapsed, curPid)
                        procSamples.add(pm)
                        if (pm.rssMb >= 0f) {
                            if (rssStartMb < 0f) rssStartMb = pm.rssMb
                            rssEndMb = pm.rssMb
                        }
                        if (pm.memAvailableMb >= 0L && (memAvailMinMb < 0L || pm.memAvailableMb < memAvailMinMb)) {
                            memAvailMinMb = pm.memAvailableMb
                        }
                    }

                    // Delta dmesg capture
                    runCatching {
                        val batch = Shell.cmd("dmesg 2>/dev/null | tail -n 300").exec().out
                        val (fresh, newCur) = BenchmarkSessionManager.filterNewDmesgLines(batch, dmesgCursorSec, targetPkg)
                        dmesgCursorSec = newCur
                        for (line in fresh) {
                            dmesgLines.add(line)
                            if (line.contains("thermal", true) || line.contains("throttl", true) || line.contains("oom", true) || line.contains("panic", true) || line.contains("gpu", true)) {
                                addEvent("dmesg", line.take(120), "warn")
                            }
                        }
                    }
                }

                val liveFps = if (ftMs > 0f) (1000f / ftMs).coerceAtMost(240f) else (tel?.renderFps?.toFloat() ?: 0f)
                val rem = if (plannedDurationSec > 0) (plannedDurationSec - elapsed.toInt()).coerceAtLeast(0) else 0
                BenchmarkSessionManager.updateLiveState {
                    it.copy(
                        isRunning = true,
                        targetPackage = targetPkg,
                        targetAppName = targetName,
                        elapsedSeconds = elapsed,
                        remainingSeconds = rem,
                        liveFps = liveFps,
                        liveTempC = tempC,
                        livePid = lastPid,
                        liveEventsCount = events.size,
                        crashCount = crashCount,
                        statusNote = if (targetPkg.isBlank()) {
                            if (en) "Waiting for active app..." else "Menunggu aplikasi aktif..."
                        } else ""
                    )
                }
                if (elapsed != lastNotifSec) {
                    lastNotifSec = elapsed
                    updateNotification(elapsed, liveFps)
                }

                delay(if (isScreenOn) 500L else 2000L)
            }

            finalizeSession(save = true, fromRecorderJob = true)
        }
    }

    private fun classifyDrop(
        ftMs: Float,
        tempC: Float,
        gpuMhz: Int,
        prevGpuMhz: Int,
        peakGpuMhz: Int,
        gpuLoad: Int,
        en: Boolean
    ): Pair<String, String> = when {
        tempC >= 43f && peakGpuMhz > 0 && gpuMhz in 1..((peakGpuMhz * 0.85f).toInt()) ->
            "dmesg" to if (en) "High temp (${String.format(Locale.US, "%.1f", tempC)}°C) — GPU clock lowered" else "Suhu tinggi (${String.format(Locale.US, "%.1f", tempC)}°C) — clock GPU diturunkan"
        prevGpuMhz > 0 && gpuMhz in 1..((prevGpuMhz * 0.75f).toInt()) ->
            "Frame" to if (en) "GPU frequency dropped ($prevGpuMhz → $gpuMhz MHz)" else "Clock GPU turun sesaat ($prevGpuMhz → $gpuMhz MHz)"
        gpuLoad >= 92 ->
            "Frame" to if (en) "Full GPU load ($gpuLoad%) — render queue busy" else "Beban GPU penuh ($gpuLoad%) — antrean layar sibuk"
        gpuLoad in 1..39 ->
            "Proses" to if (en) "Low GPU load ($gpuLoad%) — likely CPU / asset / GC pause" else "Beban GPU rendah ($gpuLoad%) — jeda CPU / aset / GC"
        else ->
            "Frame" to if (en) "Late frame delivery (${String.format(Locale.US, "%.1f", ftMs)} ms)" else "Frame terlambat tampil (${String.format(Locale.US, "%.1f", ftMs)} ms)"
    }

    private suspend fun finalizeSession(save: Boolean, fromRecorderJob: Boolean = false) {
        if (isFinalizing) return
        isFinalizing = true
        if (!fromRecorderJob) {
            recorderJob?.cancel()
        }
        val en = AppLocale.isEnglish(this)

        withContext(NonCancellable) {
            if (save) {
                runCatching {
                val endMs = System.currentTimeMillis()
                val durationSec = ((endMs - startTimeMs) / 1000L).toInt().coerceAtLeast(1)

                // 1. Capture post-session logcat slice (bounded since session start)
                val tsFilter = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(startTimeMs))
                val rawLogcat = runCatching {
                    val qTs = ShellEscape.quote(tsFilter)
                    Shell.cmd("logcat -d -v time -b crash,events,main -T $qTs 2>/dev/null | tail -n 1200").exec().out
                }.getOrDefault(emptyList())
                val filteredLogcat = BenchmarkSessionManager.filterRelevantLogcatLines(rawLogcat, targetPkg, lastPid)
                logcatLines.addAll(filteredLogcat)

                val crashBuf = mutableListOf<String>()
                for (l in filteredLogcat) {
                    if (l.contains("FATAL EXCEPTION", true) || l.contains("am_crash", true) || l.contains("SIGSEGV", true) || l.contains("SIGABRT", true)) {
                        crashCount++
                        crashBuf.add(l)
                    }
                    if (l.contains("am_anr", true)) {
                        anrCount++
                        crashBuf.add(l)
                    }
                    if (l.contains("lmkd", true) || l.contains("OutOfMemory", true) || l.contains("am_kill", true)) {
                        lmkCount++
                    }
                    if (l.contains("Background concurrent", true) || l.contains("Davey!", true) || l.contains("Skipped ", true)) {
                        gcSpikes++
                    }
                    if (l.contains("shader", true) || l.contains("blobcache", true) || l.contains("blob_cache", true) || l.contains("pipeline", true) || l.contains("vkCreate", true)) {
                        shaderCompileLines.add(l)
                    }
                    if (rendererHint.isBlank()) {
                        when {
                            l.contains("vulkan", true) || l.contains("vkCreate", true) -> rendererHint = "Vulkan"
                            l.contains("ANGLE", false) -> rendererHint = "ANGLE"
                            l.contains("OpenGL ES", true) || l.contains("eglCreate", true) -> rendererHint = "OpenGL ES"
                        }
                    }
                }

                // 2. New tombstones / ANR files created during session
                val newTombstones = LynxBenchmarkRepository.listDirBasenames("/data/tombstones") - startTombstones
                val newAnrs = LynxBenchmarkRepository.listDirBasenames("/data/anr") - startAnrs
                if (newTombstones.isNotEmpty()) {
                    crashBuf.add("--- New tombstones ---")
                    newTombstones.forEach { crashBuf.add("/data/tombstones/$it") }
                    addEvent("Crash", "${newTombstones.size} tombstone baru", "err")
                }
                if (newAnrs.isNotEmpty()) {
                    crashBuf.add("--- New ANR traces ---")
                    newAnrs.forEach { crashBuf.add("/data/anr/$it") }
                    addEvent("Crash", "${newAnrs.size} berkas ANR baru", "warn")
                }
                if (crashCount == 0 && anrCount == 0 && newTombstones.isEmpty() && newAnrs.isEmpty()) {
                    addEvent("Crash", if (en) "Clean — 0 crash, 0 ANR, 0 new tombstones" else "Bersih — 0 crash, 0 ANR, 0 tombstone baru", "ok")
                }

                // 3. Final shader / EGL / blob cache diff
                val shaderEnd = LynxBenchmarkRepository.readShaderBlobSnapshot(targetPkg)
                val (sMb, eMb, deltaFiles) = BenchmarkSessionManager.computeShaderDiffMb(shaderStart, shaderEnd)
                if (shaderEnd.available) {
                    addEvent(
                        "Shader",
                        String.format(
                            Locale.US,
                            if (en) "Final cache: %.1f MB (%+d files · %d compiles)" else "Cache akhir: %.1f MB (%+d berkas · %d kompilasi)",
                            shaderEnd.totalKb / 1024f, deltaFiles, shaderCompileLines.size
                        ),
                        if (shaderCompileLines.size >= 3) "warn" else "ok"
                    )
                }

                // 4. Exact weighted timestats histogram (fallback to collected live samples)
                val histLine = LynxBenchmarkRepository.readTimestatsHistogramLine(targetPkg)
                val weighted = BenchmarkSessionManager.parseTimestatsHistogramWeighted(histLine)
                val jankThr = (1000f / max(30, targetHz)) * 2.0f
                val stats: BenchmarkSessionManager.WeightedStats
                val chartFts: List<Float>
                if (weighted.totalFrames >= 5) {
                    stats = BenchmarkSessionManager.computeWeightedHistogramStats(weighted.buckets, jankThr)
                    chartFts = weighted.chartSamples
                } else {
                    val liveFt = frameSamples.map { it.frameDurationMs }.filter { it > 0f }
                    val map = liveFt.groupBy { it }.mapValues { it.value.size }
                    stats = BenchmarkSessionManager.computeWeightedHistogramStats(map, jankThr)
                    chartFts = liveFt.takeLast(200)
                }

                val meta = LynxBenchmarkRepository.readPackageMeta(targetPkg)
                val unavail = mutableListOf<String>()
                if (targetPkg.isBlank()) unavail.add("target_package")
                if (!shaderStart.available && !shaderEnd.available) unavail.add("shader_blob_cache")
                if (pidStart <= 0) unavail.add("process_pid")
                if (dmesgLines.isEmpty()) unavail.add("dmesg_events")

                val peakTemp = lastTempSamples.maxOrNull() ?: 0f
                val avgTemp = if (lastTempSamples.isNotEmpty()) lastTempSamples.average().toFloat() else 0f
                val avgCpu = if (lastCpuSamples.isNotEmpty()) lastCpuSamples.average().toInt() else 0
                val avgGpu = if (lastGpuSamples.isNotEmpty()) lastGpuSamples.average().toInt() else 0
                val avgGpuLoad = if (lastGpuLoadSamples.isNotEmpty()) lastGpuLoadSamples.average().toInt() else 0
                val avgWatt = if (lastWattSamples.isNotEmpty()) lastWattSamples.average().toFloat() else 0f
                val (_, verdict) = BenchmarkSessionManager.verdictFor(stats.jankyPct, max(peakTemp, avgTemp), en)
                val kernelVer = Shell.cmd("uname -r 2>/dev/null").exec().out.firstOrNull()?.trim().orEmpty()

                val rec = when {
                    crashCount > 0 || anrCount > 0 ->
                        if (en) "Detected $crashCount crash / $anrCount ANR. Share the .zip report to inspect app_logcat.log & crashes_anr.log."
                        else "Terdeteksi $crashCount crash / $anrCount ANR. Bagikan arsip .zip untuk memeriksa app_logcat.log & crashes_anr.log."
                    shaderCompileLines.size >= 3 ->
                        if (en) "Detected ${shaderCompileLines.size} shader compilations; a second run is usually smoother once cache warms up."
                        else "Terdeteksi ${shaderCompileLines.size} kompilasi shader baru; sesi kedua biasanya lebih mulus setelah cache terisi."
                    peakTemp >= 43f ->
                        if (en) "Temperature exceeded 43°C. Consider lowering heavy shadows/refresh rate or using active cooling."
                        else "Suhu sempat melewati 43°C. Pertimbangkan menurunkan grafis bayangan atau memakai pendingin."
                    else -> verdict
                }

                val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(endMs))
                val session = SavedBenchmarkSession(
                    id = sessionId,
                    sessionNumber = 0,
                    timestampMs = endMs,
                    dateFormatted = dateStr,
                    appPackage = targetPkg,
                    appName = meta.appName.ifBlank { if (en) "Auto-detect" else "Deteksi otomatis" },
                    durationSeconds = durationSec,
                    sampledFrames = stats.totalFrames,
                    averageFps = ((stats.avgFps * 10f).roundToInt() / 10f),
                    medianFrametimeMs = ((stats.medianMs * 10f).roundToInt() / 10f),
                    averageFrametimeMs = ((stats.avgMs * 10f).roundToInt() / 10f),
                    minFrametimeMs = ((stats.minMs * 10f).roundToInt() / 10f),
                    maxFrametimeMs = ((stats.maxMs * 10f).roundToInt() / 10f),
                    frametimeJitterMs = ((stats.jitterMs * 10f).roundToInt() / 10f),
                    fps1PercentLow = ((stats.low1Fps * 10f).roundToInt() / 10f),
                    fps01PercentLow = ((stats.low01Fps * 10f).roundToInt() / 10f),
                    jankyFramesCount = stats.jankyCount,
                    jankyFramesPercent = ((stats.jankyPct * 10f).roundToInt() / 10f),
                    avgCpuClockMhz = avgCpu,
                    avgGpuClockMhz = avgGpu,
                    avgGpuLoadPct = avgGpuLoad,
                    avgBatteryTempC = ((avgTemp * 10f).roundToInt() / 10f),
                    avgBatteryWatt = ((avgWatt * 100f).roundToInt() / 100f),
                    activeProfile = activeProfile,
                    frametimes = chartFts,
                    stabilityGrade = verdict,
                    summary = verdict,
                    mode = mode,
                    p50Ms = ((stats.p50Ms * 10f).roundToInt() / 10f),
                    p95Ms = ((stats.p95Ms * 10f).roundToInt() / 10f),
                    p99Ms = ((stats.p99Ms * 10f).roundToInt() / 10f),
                    peakTempC = ((peakTemp * 10f).roundToInt() / 10f),
                    targetHz = targetHz,
                    pidStart = pidStart,
                    pidEnd = lastPid,
                    pidRestarts = pidRestarts,
                    rssStartMb = rssStartMb,
                    rssEndMb = rssEndMb,
                    memAvailMinMb = memAvailMinMb,
                    crashCount = crashCount,
                    anrCount = anrCount,
                    lmkCount = lmkCount,
                    dmesgCount = dmesgLines.size,
                    gcSpikes = gcSpikes,
                    shaderAvailable = shaderStart.available || shaderEnd.available,
                    shaderStartMb = sMb,
                    shaderEndMb = eMb,
                    shaderDeltaFiles = deltaFiles,
                    shaderCompiles = shaderCompileLines.size,
                    renderer = rendererHint,
                    abi = meta.primaryAbi,
                    appVersion = meta.versionName,
                    deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                    kernelVersion = kernelVer,
                    events = events.toList(),
                    dropEvents = dropEvents.take(20),
                    recommendation = rec,
                    unavailableFields = unavail
                )

                val crashText = if (crashBuf.isEmpty()) {
                    if (en) "No crashes, ANR, or new tombstones recorded during this session."
                    else "Tidak ada crash, ANR, atau tombstone baru tercatat selama sesi."
                } else crashBuf.joinToString("\n")
                val dmesgText = if (dmesgLines.isEmpty()) {
                    if (en) "No relevant kernel events detected during this session."
                    else "Tidak ada event kernel relevan terdeteksi selama sesi."
                } else dmesgLines.joinToString("\n")
                val logcatText = if (logcatLines.isEmpty()) {
                    if (en) "No matching app logcat entries recorded."
                    else "Tidak ada entri logcat aplikasi yang cocok."
                } else logcatLines.joinToString("\n")

                BenchmarkSessionManager.saveFullSession(
                    context = this@LynxBenchmarkService,
                    session = session,
                    framesCsv = BenchmarkSessionManager.buildFramesCsv(frameSamples),
                    processMemCsv = BenchmarkSessionManager.buildProcessMemCsv(procSamples),
                    appLogcat = logcatText,
                    crashesAnr = crashText,
                    dmesgLog = dmesgText,
                    shaderBlobJson = BenchmarkSessionManager.buildShaderBlobDiffJson(shaderStart, shaderEnd, shaderCompileLines),
                    settingsSnapshot = settingsSnapshot
                )
                    Log.i(TAG, "Benchmark session saved: pkg=$targetPkg dur=${durationSec}s frames=${stats.totalFrames} crashes=$crashCount")
                }.onFailure { err ->
                    Log.e(TAG, "Failed to finalize benchmark session", err)
                }
            }

            BenchmarkSessionManager.resetLiveState()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    companion object {
        private const val TAG = "LynxBenchmarkService"
        private const val CHANNEL_ID = "lynx_benchmark_lab"
        private const val NOTIFICATION_ID = 8844

        const val ACTION_START = "com.noir.lynx.BENCHMARK_LAB_START"
        const val ACTION_STOP = "com.noir.lynx.BENCHMARK_LAB_STOP"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_DURATION_SEC = "extra_duration_sec"
        const val EXTRA_TARGET_PKG = "extra_target_pkg"
        const val EXTRA_TARGET_NAME = "extra_target_name"
        const val EXTRA_SAVE = "extra_save"
        const val EXTRA_OPEN_BENCHMARK_LAB = "extra_open_benchmark_lab"

        fun start(context: Context, mode: String, durationSeconds: Int, targetPkg: String = "", targetName: String = "") {
            val intent = Intent(context, LynxBenchmarkService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODE, mode)
                putExtra(EXTRA_DURATION_SEC, durationSeconds)
                putExtra(EXTRA_TARGET_PKG, targetPkg)
                putExtra(EXTRA_TARGET_NAME, targetName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context, save: Boolean = true) {
            val intent = Intent(context, LynxBenchmarkService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_SAVE, save)
            }
            runCatching { context.startService(intent) }
        }
    }
}
