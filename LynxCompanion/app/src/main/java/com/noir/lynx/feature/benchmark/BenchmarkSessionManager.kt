package com.noir.lynx.feature.benchmark

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxBenchmarkResult
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class BenchmarkEvent(
    val elapsedSec: Long,
    val timestampMs: Long,
    val source: String, // Frame | Crash | Proses | dmesg | Shader
    val message: String,
    val severity: String = "" // "" | ok | warn | err
)

data class BenchmarkDropEvent(
    val offsetSec: Int,
    val frameTimeMs: Float,
    val source: String = "Frame",
    val cause: String = "",
    val gpuClockMhz: Int = 0,
    val gpuLoadPct: Int = 0,
    val tempC: Float = 0f
)

data class BenchmarkFrameSample(
    val elapsedSec: Long,
    val timestampMs: Long,
    val frameDurationMs: Float,
    val cpuClockMhz: Int = 0,
    val gpuClockMhz: Int = 0,
    val gpuLoadPct: Int = 0,
    val tempC: Float = 0f,
    val watt: Float = 0f,
    val displayHz: Int = 0
)

data class BenchmarkProcessSample(
    val elapsedSec: Long,
    val timestampMs: Long,
    val pid: Int = -1,
    val rssMb: Float = -1f,
    val threads: Int = -1,
    val fdCount: Int = -1,
    val oomScoreAdj: Int = Int.MIN_VALUE,
    val memAvailableMb: Long = -1L,
    val swapUsedMb: Long = -1L
)

data class BenchmarkShaderDirEntry(
    val path: String,
    val sizeKb: Long,
    val fileCount: Int
)

data class BenchmarkShaderSnapshot(
    val available: Boolean = false,
    val totalKb: Long = 0L,
    val totalFiles: Int = 0,
    val dirs: List<BenchmarkShaderDirEntry> = emptyList()
)

data class BenchmarkZipExportResult(
    val cacheFile: File,
    val displayLocation: String,
    val sizeBytes: Long,
    val entryCount: Int,
    val savedToDownloads: Boolean
)

data class BenchmarkLiveState(
    val isRunning: Boolean = false,
    val mode: String = "timed", // timed | free
    val targetPackage: String = "",
    val targetAppName: String = "",
    val durationSeconds: Int = 60,
    val remainingSeconds: Int = 0,
    val elapsedSeconds: Long = 0L,
    val liveFps: Float = 0f,
    val liveTempC: Float = 0f,
    val livePid: Int = -1,
    val liveEventsCount: Int = 0,
    val crashCount: Int = 0,
    val statusNote: String = ""
)

data class SavedBenchmarkSession(
    val id: String,
    val sessionNumber: Int,
    val timestampMs: Long,
    val dateFormatted: String,
    val appPackage: String,
    val appName: String,
    val durationSeconds: Int,
    val sampledFrames: Int,
    val averageFps: Float,
    val medianFrametimeMs: Float,
    val averageFrametimeMs: Float,
    val minFrametimeMs: Float,
    val maxFrametimeMs: Float,
    val frametimeJitterMs: Float,
    val fps1PercentLow: Float,
    val fps01PercentLow: Float,
    val jankyFramesCount: Int,
    val jankyFramesPercent: Float,
    val avgCpuClockMhz: Int,
    val avgGpuClockMhz: Int,
    val avgGpuLoadPct: Int,
    val avgBatteryTempC: Float,
    val avgBatteryWatt: Float,
    val activeProfile: String,
    val frametimes: List<Float> = emptyList(),
    val stabilityGrade: String,
    val summary: String,
    // Extended zero-miss forensic fields (backward compatible defaults)
    val mode: String = "timed",
    val p50Ms: Float = 0f,
    val p95Ms: Float = 0f,
    val p99Ms: Float = 0f,
    val peakTempC: Float = 0f,
    val targetHz: Int = 0,
    val pidStart: Int = -1,
    val pidEnd: Int = -1,
    val pidRestarts: Int = 0,
    val rssStartMb: Float = -1f,
    val rssEndMb: Float = -1f,
    val memAvailMinMb: Long = -1L,
    val crashCount: Int = 0,
    val anrCount: Int = 0,
    val lmkCount: Int = 0,
    val dmesgCount: Int = 0,
    val gcSpikes: Int = 0,
    val shaderAvailable: Boolean = false,
    val shaderStartMb: Float = -1f,
    val shaderEndMb: Float = -1f,
    val shaderDeltaFiles: Int = 0,
    val shaderCompiles: Int = 0,
    val renderer: String = "",
    val abi: String = "",
    val appVersion: String = "",
    val deviceModel: String = "",
    val kernelVersion: String = "",
    val events: List<BenchmarkEvent> = emptyList(),
    val dropEvents: List<BenchmarkDropEvent> = emptyList(),
    val recommendation: String = "",
    val unavailableFields: List<String> = emptyList()
)

object BenchmarkSessionManager {

    data class WeightedHistogram(
        val buckets: Map<Float, Int> = emptyMap(),
        val totalFrames: Int = 0,
        val chartSamples: List<Float> = emptyList()
    )

    data class WeightedStats(
        val totalFrames: Int = 0,
        val avgMs: Float = 0f,
        val medianMs: Float = 0f,
        val minMs: Float = 0f,
        val maxMs: Float = 0f,
        val p50Ms: Float = 0f,
        val p95Ms: Float = 0f,
        val p99Ms: Float = 0f,
        val p999Ms: Float = 0f,
        val jitterMs: Float = 0f,
        val avgFps: Float = 0f,
        val low1Fps: Float = 0f,
        val low01Fps: Float = 0f,
        val jankyCount: Int = 0,
        val jankyPct: Float = 0f
    )

    private val _liveState = MutableStateFlow(BenchmarkLiveState())
    val liveState: StateFlow<BenchmarkLiveState> = _liveState.asStateFlow()

    private val _savedSessions = MutableStateFlow<List<SavedBenchmarkSession>>(emptyList())
    val savedSessions: StateFlow<List<SavedBenchmarkSession>> = _savedSessions.asStateFlow()

    private val _sessionsLoaded = MutableStateFlow(false)
    val sessionsLoaded: StateFlow<Boolean> = _sessionsLoaded.asStateFlow()

    private const val SESSIONS_FILE_NAME = "benchmark_sessions.json"
    private const val LOGS_ROOT_DIR = "benchmark_logs"
    private const val MAX_SAVED_SESSIONS = 20
    private const val MAX_EVENTS = 300
    private const val MAX_DMESG_BYTES = 1_048_576L
    private const val MAX_LOGCAT_BYTES = 1_572_864L

    private val DMESG_TS_REGEX = Regex("""^\[\s*(\d+(?:\.\d+)?)]""")
    private val DMESG_CORE_REGEX = Regex(
        """\b(thermal|throttl\w*|lmk\w*|lowmemorykiller|oom[-_ ]?killer|out of memory|kgsl|adreno|mali|ged|fpsgo|ppm|ion|dmabuf|binder|panic|gpu|ufshcd|mmc\d*|i/o error)\b|avc:\s*denied""",
        RegexOption.IGNORE_CASE
    )
    private val LOGCAT_SIGNAL_REGEX = Regex(
        """(FATAL EXCEPTION|am_crash|am_anr|am_proc_died|am_kill|SIGSEGV|SIGABRT|lmkd|OutOfMemory|Davey!|Skipped \d+ frames|Background concurrent|shader|blobcache|blob_cache|pipeline|vkCreate|eglCreate|gralloc|BufferQueue|BLAST|gpu hang|Thermal)""",
        RegexOption.IGNORE_CASE
    )

    fun sessionLogDir(context: Context, sessionId: String): File =
        File(File(context.filesDir, LOGS_ROOT_DIR), sessionId)

    fun updateLiveState(transform: (BenchmarkLiveState) -> BenchmarkLiveState) {
        _liveState.update(transform)
    }

    fun resetLiveState() {
        _liveState.value = BenchmarkLiveState()
    }

    // ── PURE TESTABLE PARSERS & MATH ─────────────────────────────────────────

    /** Parses SurfaceFlinger `present2present` histogram keeping TRUE counts (fixes coerceIn(1,10) bug). */
    fun parseTimestatsHistogramWeighted(histogramLine: String, maxChartPoints: Int = 200): WeightedHistogram {
        if (histogramLine.isBlank()) return WeightedHistogram()
        val map = linkedMapOf<Float, Int>()
        var total = 0L
        for (token in histogramLine.trim().split(Regex("\\s+"))) {
            val parts = token.split('=')
            if (parts.size != 2) continue
            val ms = parts[0].removeSuffix("ms").toFloatOrNull() ?: continue
            val count = parts[1].toIntOrNull() ?: continue
            if (ms in 1.0f..500.0f && count > 0) {
                map[ms] = (map[ms] ?: 0) + count
                total += count.toLong()
            }
        }
        if (map.isEmpty() || total <= 0L) return WeightedHistogram()
        val chart = ArrayList<Float>(maxChartPoints.coerceAtLeast(1))
        val entries = map.entries.sortedBy { it.key }
        val step = max(1L, total / maxChartPoints.coerceAtLeast(1))
        var acc = 0L
        var nextPick = 0L
        for ((ms, cnt) in entries) {
            val end = acc + cnt
            while (nextPick < end && chart.size < maxChartPoints) {
                chart.add(ms)
                nextPick += step
            }
            acc = end
        }
        return WeightedHistogram(
            buckets = map,
            totalFrames = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            chartSamples = chart
        )
    }

    /** Exact weighted percentile/average/jitter/jank stats from bucket counts. */
    fun computeWeightedHistogramStats(buckets: Map<Float, Int>, jankThresholdMs: Float = 33.33f): WeightedStats {
        if (buckets.isEmpty()) return WeightedStats()
        val sorted = buckets.entries.filter { it.key > 0f && it.value > 0 }.sortedBy { it.key }
        if (sorted.isEmpty()) return WeightedStats()

        var total = 0L
        var weightedSum = 0.0
        var janky = 0L
        for ((ms, cnt) in sorted) {
            val c = cnt.toLong()
            total += c
            weightedSum += ms.toDouble() * c
            if (ms > jankThresholdMs) janky += c
        }
        if (total <= 0L) return WeightedStats()

        val mean = (weightedSum / total.toDouble()).toFloat()
        var varSum = 0.0
        for ((ms, cnt) in sorted) {
            val d = ms.toDouble() - mean.toDouble()
            varSum += d * d * cnt.toLong()
        }
        val stdDev = sqrt(varSum / total.toDouble()).toFloat()

        fun percentile(p: Double): Float {
            val targetRank = (total * p).coerceIn(1.0, total.toDouble()).toLong()
            var acc = 0L
            for ((ms, cnt) in sorted) {
                acc += cnt.toLong()
                if (acc >= targetRank) return ms
            }
            return sorted.last().key
        }

        val p50 = percentile(0.50)
        val p95 = percentile(0.95)
        val p99 = percentile(0.99)
        val p999 = percentile(0.999)
        val avgFps = if (mean > 0f) 1000f / mean else 0f
        val low1Fps = if (p99 > 0f) (1000f / p99).coerceAtMost(avgFps) else 0f
        val low01Fps = if (p999 > 0f) (1000f / p999).coerceAtMost(low1Fps) else 0f
        val jankPct = (janky.toFloat() / total.toFloat()) * 100f

        return WeightedStats(
            totalFrames = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            avgMs = mean,
            medianMs = p50,
            minMs = sorted.first().key,
            maxMs = sorted.last().key,
            p50Ms = p50,
            p95Ms = p95,
            p99Ms = p99,
            p999Ms = p999,
            jitterMs = stdDev,
            avgFps = avgFps,
            low1Fps = low1Fps,
            low01Fps = low01Fps,
            jankyCount = janky.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            jankyPct = jankPct
        )
    }

    /** Cursor-based zero-duplicate dmesg filter for hardware, thermal, GPU, LMK, I/O & target package. */
    fun filterNewDmesgLines(
        lines: List<String>,
        lastCursorSec: Double,
        targetPackage: String = ""
    ): Pair<List<String>, Double> {
        var maxCursor = lastCursorSec
        val shortPkg = targetPackage.substringAfterLast('.').takeIf { it.length >= 4 }.orEmpty()
        val kept = mutableListOf<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isBlank()) continue
            val tsMatch = DMESG_TS_REGEX.find(line)
            val ts = tsMatch?.groupValues?.get(1)?.toDoubleOrNull()
            if (ts != null) {
                if (ts <= lastCursorSec) continue
                if (ts > maxCursor) maxCursor = ts
            }
            val matchesPkg = targetPackage.isNotBlank() && (
                line.contains(targetPackage, ignoreCase = true) ||
                    (shortPkg.isNotBlank() && line.contains(shortPkg, ignoreCase = true))
                )
            if (matchesPkg || DMESG_CORE_REGEX.containsMatchIn(line)) {
                kept.add(line)
            }
        }
        return kept to maxCursor
    }

    fun filterRelevantLogcatLines(lines: List<String>, targetPackage: String, targetPid: Int): List<String> {
        val pidToken = if (targetPid > 0) "$targetPid" else ""
        return lines.map { it.trim() }.filter { line ->
            if (line.isBlank()) return@filter false
            val matchesTarget = (targetPackage.isNotBlank() && line.contains(targetPackage, ignoreCase = true)) ||
                (pidToken.isNotBlank() && Regex("""\b$pidToken\b""").containsMatchIn(line))
            val isSignal = LOGCAT_SIGNAL_REGEX.containsMatchIn(line)
            (matchesTarget && isSignal) ||
                line.contains("am_crash", ignoreCase = true) ||
                line.contains("am_anr", ignoreCase = true) ||
                line.contains("FATAL EXCEPTION", ignoreCase = true) ||
                line.contains("lmkd", ignoreCase = true) ||
                line.contains("gpu hang", ignoreCase = true)
        }
    }

    fun parseShaderCacheOutput(lines: List<String>): BenchmarkShaderSnapshot {
        val entries = mutableListOf<BenchmarkShaderDirEntry>()
        var totalKb = 0L
        var totalFiles = 0
        for (line in lines) {
            val parts = line.trim().split('|')
            if (parts.size == 4 && parts[0] == "DIR") {
                val kb = parts[2].toLongOrNull() ?: 0L
                val cnt = parts[3].toIntOrNull() ?: 0
                entries.add(BenchmarkShaderDirEntry(parts[1], kb, cnt))
                totalKb += kb
                totalFiles += cnt
            }
        }
        return BenchmarkShaderSnapshot(
            available = entries.isNotEmpty(),
            totalKb = totalKb,
            totalFiles = totalFiles,
            dirs = entries
        )
    }

    fun computeShaderDiffMb(start: BenchmarkShaderSnapshot, end: BenchmarkShaderSnapshot): Triple<Float, Float, Int> {
        if (!start.available && !end.available) return Triple(-1f, -1f, 0)
        val sMb = ((start.totalKb / 1024f) * 10f).roundToInt() / 10f
        val eMb = ((end.totalKb / 1024f) * 10f).roundToInt() / 10f
        return Triple(sMb, eMb, end.totalFiles - start.totalFiles)
    }

    fun verdictFor(
        jankPct: Float,
        peakTempC: Float,
        english: Boolean,
        sampledFrames: Int = -1
    ): Pair<String, String> = when {
        sampledFrames == 0 -> "neutral" to if (english) {
            "No frame data recorded yet."
        } else {
            "Belum ada data frame."
        }
        jankPct <= 5f && peakTempC < 43f -> "ok" to if (english) {
            "Smooth — frame pacing stayed very consistent."
        } else {
            "Mulus — pergerakan frame sangat konsisten."
        }
        jankPct > 12f -> "warn" to if (english) {
            "Frequent stutters — try lowering heavy graphics or closing background apps."
        } else {
            "Cukup sering tersendat — coba turunkan grafis berat atau tutup aplikasi latar."
        }
        peakTempC >= 43f -> "warn" to if (english) {
            "Getting warm — brief dips may happen when temp exceeds 43°C."
        } else {
            "Mulai hangat — bisa tersendat saat suhu naik di atas 43°C."
        }
        else -> "pri" to if (english) {
            "Good — brief dips may appear while loading heavy scenes."
        } else {
            "Baik — jeda singkat sesekali muncul saat memuat aset berat."
        }
    }

    fun buildFramesCsv(samples: List<BenchmarkFrameSample>): String {
        val sb = StringBuilder()
        sb.appendLine("elapsed_sec,timestamp_ms,frame_duration_ms,cpu_mhz,gpu_mhz,gpu_load_pct,temp_c,watt,display_hz")
        for (s in samples) {
            sb.appendLine(
                String.format(
                    Locale.US,
                    "%d,%d,%.2f,%d,%d,%d,%.1f,%.2f,%d",
                    s.elapsedSec, s.timestampMs, s.frameDurationMs,
                    s.cpuClockMhz, s.gpuClockMhz, s.gpuLoadPct,
                    s.tempC, s.watt, s.displayHz
                )
            )
        }
        return sb.toString()
    }

    fun buildProcessMemCsv(rows: List<BenchmarkProcessSample>): String {
        val sb = StringBuilder()
        sb.appendLine("elapsed_sec,timestamp_ms,pid,rss_mb,threads,fd_count,oom_score_adj,mem_available_mb,swap_used_mb")
        for (r in rows) {
            val rss = if (r.rssMb >= 0f) String.format(Locale.US, "%.1f", r.rssMb) else ""
            val th = if (r.threads >= 0) r.threads.toString() else ""
            val fd = if (r.fdCount >= 0) r.fdCount.toString() else ""
            val oom = if (r.oomScoreAdj != Int.MIN_VALUE) r.oomScoreAdj.toString() else ""
            val ma = if (r.memAvailableMb >= 0L) r.memAvailableMb.toString() else ""
            val sw = if (r.swapUsedMb >= 0L) r.swapUsedMb.toString() else ""
            sb.appendLine("${r.elapsedSec},${r.timestampMs},${if (r.pid > 0) r.pid else ""},$rss,$th,$fd,$oom,$ma,$sw")
        }
        return sb.toString()
    }

    fun buildEventsJsonl(events: List<BenchmarkEvent>): String = buildString {
        for (ev in events) {
            appendLine(
                JSONObject().apply {
                    put("elapsed_sec", ev.elapsedSec)
                    put("timestamp_ms", ev.timestampMs)
                    put("source", ev.source)
                    put("severity", ev.severity)
                    put("message", ev.message)
                }.toString()
            )
        }
    }

    fun buildShaderBlobDiffJson(
        start: BenchmarkShaderSnapshot,
        end: BenchmarkShaderSnapshot,
        compileMatches: List<String>
    ): String {
        fun snapObj(s: BenchmarkShaderSnapshot) = JSONObject().apply {
            put("available", s.available)
            put("total_kb", s.totalKb)
            put("total_files", s.totalFiles)
            val arr = JSONArray()
            s.dirs.forEach { d ->
                arr.put(JSONObject().apply {
                    put("path", d.path)
                    put("size_kb", d.sizeKb)
                    put("file_count", d.fileCount)
                })
            }
            put("dirs", arr)
        }
        return JSONObject().apply {
            put("start", snapObj(start))
            put("end", snapObj(end))
            put("delta_kb", if (start.available || end.available) end.totalKb - start.totalKb else JSONObject.NULL)
            put("delta_files", if (start.available || end.available) end.totalFiles - start.totalFiles else JSONObject.NULL)
            put("compile_event_count", compileMatches.size)
            put("compile_samples", JSONArray(compileMatches.take(80)))
        }.toString(2)
    }

    private fun activeDateLocale(context: Context): Locale =
        if (AppLocale.isEnglish(context)) {
            AppLocale.wrap(context).resources.configuration.locales[0] ?: Locale.ENGLISH
        } else {
            Locale.forLanguageTag("id-ID")
        }

    fun localizeEventSource(source: String, english: Boolean): String = when (source.trim().lowercase(Locale.ROOT)) {
        "frame" -> "Frame"
        "crash" -> "Crash"
        "proses", "process" -> if (english) "Process" else "Proses"
        "dmesg", "kernel" -> "Kernel"
        "shader" -> "Shader"
        else -> source
    }

    fun buildReportText(session: SavedBenchmarkSession, english: Boolean): String {
        val unavail = if (english) "Unavailable" else "Tidak tersedia"
        val modeLbl = if (session.mode == "free") {
            if (english) "Free" else "Bebas"
        } else {
            if (english) "Timed" else "Terjadwal"
        }
        val (_, verdict) = verdictFor(
            session.jankyFramesPercent,
            max(session.peakTempC, session.avgBatteryTempC),
            english,
            sampledFrames = session.sampledFrames
        )
        val shaderLine = if (session.shaderAvailable && session.shaderStartMb >= 0f && session.shaderEndMb >= 0f) {
            val diff = session.shaderEndMb - session.shaderStartMb
            val sign = if (diff >= 0f) "+" else ""
            String.format(
                Locale.US,
                "%.1f → %.1f MB (%s%.1f MB · %+d %s · %d %s)",
                session.shaderStartMb, session.shaderEndMb, sign, diff,
                session.shaderDeltaFiles, if (english) "files" else "berkas",
                session.shaderCompiles, if (english) "compiles" else "kompilasi"
            )
        } else unavail
        val procLine = if (session.pidStart > 0) {
            val pidText = if (session.pidEnd > 0 && session.pidEnd != session.pidStart) {
                if (english) "Process ${session.pidStart} → ${session.pidEnd} (restarted ${session.pidRestarts}×)"
                else "Proses ${session.pidStart} → ${session.pidEnd} (dimulai ulang ${session.pidRestarts}×)"
            } else {
                if (english) "Process ${session.pidStart}" else "Proses ${session.pidStart}"
            }
            val rssText = if (session.rssStartMb >= 0f && session.rssEndMb >= 0f) {
                if (english) String.format(Locale.US, " · memory %.0f → %.0f MB", session.rssStartMb, session.rssEndMb)
                else String.format(Locale.US, " · memori %.0f → %.0f MB", session.rssStartMb, session.rssEndMb)
            } else ""
            val memText = if (session.memAvailMinMb >= 0L) {
                if (english) " · min free ${session.memAvailMinMb} MB"
                else " · sisa bebas min ${session.memAvailMinMb} MB"
            } else ""
            pidText + rssText + memText
        } else unavail
        val prof = session.activeProfile.ifBlank { unavail }
        val appLabel = session.appName.ifBlank { if (session.appPackage.isNotBlank()) session.appPackage else unavail }
        val pkgLabel = session.appPackage.ifBlank { unavail }
        val renAbi = listOf(session.renderer.ifBlank { unavail }, session.abi.ifBlank { unavail }).joinToString(" / ")
        val durText = if (english) "${session.durationSeconds}s" else "${session.durationSeconds} dtk"

        val sb = StringBuilder()
        sb.appendLine(
            if (english) "Full Frame Session Report — Session #${session.sessionNumber}"
            else "Laporan Lengkap Sesi Frame — Sesi #${session.sessionNumber}"
        )
        sb.appendLine("${session.dateFormatted} · $appLabel ($pkgLabel)")
        sb.appendLine()
        sb.appendLine(if (english) "1. Summary" else "1. Ringkasan")
        sb.appendLine("  Mode: $modeLbl ($durText · ${session.sampledFrames} frame)")
        sb.appendLine("  ${if (english) "Active profile" else "Profil aktif"}: $prof")
        sb.appendLine("  ${if (english) "Graphics / Architecture" else "Grafis / arsitektur"}: $renAbi")
        if (session.appVersion.isNotBlank()) sb.appendLine("  ${if (english) "App version" else "Versi aplikasi"}: ${session.appVersion}")
        sb.appendLine("  ${if (english) "Verdict" else "Kesimpulan"}: $verdict")
        sb.appendLine()
        sb.appendLine(if (english) "2. Frame pacing" else "2. Kelancaran frame")
        sb.appendLine(String.format(Locale.US, "  %s: %.1f FPS", if (english) "Average FPS" else "FPS rata-rata", session.averageFps))
        sb.appendLine(String.format(Locale.US, "  %s: %.1f / %.1f FPS", if (english) "1% / 0.1% low" else "1% / 0.1% terendah", session.fps1PercentLow, session.fps01PercentLow))
        sb.appendLine(String.format(Locale.US, "  %s: %.1f ms / ±%.1f ms", if (english) "Median / Jitter" else "Median / variasi frame", session.medianFrametimeMs, session.frametimeJitterMs))
        sb.appendLine(String.format(Locale.US, "  %s: %d (%.1f%%)", if (english) "Jank frames" else "Frame tersendat", session.jankyFramesCount, session.jankyFramesPercent))
        if (session.p50Ms > 0f || session.p95Ms > 0f || session.p99Ms > 0f) {
            sb.appendLine(String.format(Locale.US, "  %s: %.1f / %.1f / %.1f ms", if (english) "Percentiles (50 / 95 / 99%)" else "Persentil (50 / 95 / 99%)", session.p50Ms, session.p95Ms, session.p99Ms))
        }
        sb.appendLine()
        sb.appendLine(if (english) "3. Process, stability & shader cache" else "3. Proses, stabilitas & cache shader")
        sb.appendLine("  ${if (english) "Process & memory" else "Proses & memori"}: $procLine")
        sb.appendLine("  ${if (english) "Crashes / Freezes / Low-memory kills" else "Crash / macet / ditutup karena memori"}: ${session.crashCount} / ${session.anrCount} / ${session.lmkCount}")
        sb.appendLine("  ${if (english) "Kernel events recorded" else "Kejadian kernel tercatat"}: ${session.dmesgCount}")
        sb.appendLine("  ${if (english) "Shader cache" else "Cache shader"}: $shaderLine")
        sb.appendLine()
        sb.appendLine(if (english) "4. Device during test" else "4. Perangkat saat uji")
        val cpuStr = if (session.avgCpuClockMhz > 0) "${session.avgCpuClockMhz} MHz" else unavail
        val gpuStr = if (session.avgGpuClockMhz > 0) "${session.avgGpuClockMhz} MHz (${session.avgGpuLoadPct}%)" else unavail
        val peakT = max(session.peakTempC, session.avgBatteryTempC)
        val tempStr = if (peakT > 0f) String.format(Locale.US, "%.1f°C", peakT) else unavail
        val wattStr = if (session.avgBatteryWatt > 0f) String.format(Locale.US, "%.2f W", session.avgBatteryWatt) else unavail
        sb.appendLine("  CPU / GPU: $cpuStr / $gpuStr")
        sb.appendLine("  ${if (english) "Peak temp / Power" else "Suhu tertinggi / Daya"}: $tempStr / $wattStr")
        if (session.recommendation.isNotBlank()) {
            sb.appendLine()
            sb.appendLine(if (english) "5. Recommendation" else "5. Rekomendasi")
            sb.appendLine("  ${session.recommendation}")
        }
        if (session.events.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(if (english) "6. Key timeline events" else "6. Ringkasan kejadian penting")
            for (ev in session.events.take(25)) {
                sb.appendLine("  [${formatDuration(ev.elapsedSec)}] [${localizeEventSource(ev.source, english)}] ${ev.message}")
            }
        }
        sb.appendLine()
        sb.appendLine(if (english) "Complete .zip archive:" else "Isi arsip lengkap (.zip):")
        sb.appendLine(
            if (english) {
                "  Includes 10 files: summary report, session info, frame log, event timeline, app log, crash/freeze log, kernel log, shader cache diff, memory log, and settings snapshot."
            } else {
                "  Berisi 10 berkas: ringkasan laporan, info sesi, catatan frame, kejadian penting, log aplikasi, log crash/macet, log kernel, perbandingan cache shader, log memori, dan cuplikan pengaturan."
            }
        )
        return sb.toString()
    }

    fun formatDuration(sec: Long): String {
        val s = sec.coerceAtLeast(0L)
        val m = s / 60L
        val r = s % 60L
        return String.format(Locale.US, "%02d:%02d", m, r)
    }

    // ── PERSISTENCE & EXPORT ─────────────────────────────────────────────────

    fun loadSessions(context: Context) {
        try {
            runCatching {
                val file = File(context.filesDir, SESSIONS_FILE_NAME)
                if (!file.exists()) {
                    _savedSessions.value = emptyList()
                    return
                }
                val content = file.readText()
                if (content.isBlank()) {
                    _savedSessions.value = emptyList()
                    return
                }
                val jsonArray = JSONArray(content)
                val list = mutableListOf<SavedBenchmarkSession>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val frametimesList = mutableListOf<Float>()
                    obj.optJSONArray("frametimes")?.let { fArray ->
                        for (j in 0 until fArray.length()) frametimesList.add(fArray.optDouble(j, 0.0).toFloat())
                    }
                    val evList = mutableListOf<BenchmarkEvent>()
                    obj.optJSONArray("events")?.let { arr ->
                        for (j in 0 until arr.length()) {
                            val o = arr.getJSONObject(j)
                            evList.add(
                                BenchmarkEvent(
                                    elapsedSec = o.optLong("elapsedSec", 0L),
                                    timestampMs = o.optLong("timestampMs", 0L),
                                    source = o.optString("source", "Frame"),
                                    message = o.optString("message", ""),
                                    severity = o.optString("severity", "")
                                )
                            )
                        }
                    }
                    val dropList = mutableListOf<BenchmarkDropEvent>()
                    obj.optJSONArray("dropEvents")?.let { arr ->
                        for (j in 0 until arr.length()) {
                            val o = arr.getJSONObject(j)
                            dropList.add(
                                BenchmarkDropEvent(
                                    offsetSec = o.optInt("offsetSec", 0),
                                    frameTimeMs = o.optDouble("frameTimeMs", 0.0).toFloat(),
                                    source = o.optString("source", "Frame"),
                                    cause = o.optString("cause", ""),
                                    gpuClockMhz = o.optInt("gpuClockMhz", 0),
                                    gpuLoadPct = o.optInt("gpuLoadPct", 0),
                                    tempC = o.optDouble("tempC", 0.0).toFloat()
                                )
                            )
                        }
                    }
                    val unavail = mutableListOf<String>()
                    obj.optJSONArray("unavailableFields")?.let { arr ->
                        for (j in 0 until arr.length()) unavail.add(arr.optString(j))
                    }
                    list.add(
                        SavedBenchmarkSession(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            sessionNumber = obj.optInt("sessionNumber", i + 1),
                            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                            dateFormatted = obj.optString("dateFormatted", "—"),
                            appPackage = obj.optString("appPackage", ""),
                            appName = obj.optString("appName", ""),
                            durationSeconds = obj.optInt("durationSeconds", 0),
                            sampledFrames = obj.optInt("sampledFrames", 0),
                            averageFps = obj.optDouble("averageFps", 0.0).toFloat(),
                            medianFrametimeMs = obj.optDouble("medianFrametimeMs", 0.0).toFloat(),
                            averageFrametimeMs = obj.optDouble("averageFrametimeMs", 0.0).toFloat(),
                            minFrametimeMs = obj.optDouble("minFrametimeMs", 0.0).toFloat(),
                            maxFrametimeMs = obj.optDouble("maxFrametimeMs", 0.0).toFloat(),
                            frametimeJitterMs = obj.optDouble("frametimeJitterMs", 0.0).toFloat(),
                            fps1PercentLow = obj.optDouble("fps1PercentLow", 0.0).toFloat(),
                            fps01PercentLow = obj.optDouble("fps01PercentLow", 0.0).toFloat(),
                            jankyFramesCount = obj.optInt("jankyFramesCount", 0),
                            jankyFramesPercent = obj.optDouble("jankyFramesPercent", 0.0).toFloat(),
                            avgCpuClockMhz = obj.optInt("avgCpuClockMhz", 0),
                            avgGpuClockMhz = obj.optInt("avgGpuClockMhz", 0),
                            avgGpuLoadPct = obj.optInt("avgGpuLoadPct", 0),
                            avgBatteryTempC = obj.optDouble("avgBatteryTempC", 0.0).toFloat(),
                            avgBatteryWatt = obj.optDouble("avgBatteryWatt", 0.0).toFloat(),
                            activeProfile = obj.optString("activeProfile", ""),
                            frametimes = frametimesList,
                            stabilityGrade = obj.optString("stabilityGrade", "Normal"),
                            summary = obj.optString("summary", ""),
                            mode = obj.optString("mode", "timed"),
                            p50Ms = obj.optDouble("p50Ms", obj.optDouble("medianFrametimeMs", 0.0)).toFloat(),
                            p95Ms = obj.optDouble("p95Ms", 0.0).toFloat(),
                            p99Ms = obj.optDouble("p99Ms", 0.0).toFloat(),
                            peakTempC = obj.optDouble("peakTempC", obj.optDouble("avgBatteryTempC", 0.0)).toFloat(),
                            targetHz = obj.optInt("targetHz", 0),
                            pidStart = obj.optInt("pidStart", -1),
                            pidEnd = obj.optInt("pidEnd", -1),
                            pidRestarts = obj.optInt("pidRestarts", 0),
                            rssStartMb = obj.optDouble("rssStartMb", -1.0).toFloat(),
                            rssEndMb = obj.optDouble("rssEndMb", -1.0).toFloat(),
                            memAvailMinMb = obj.optLong("memAvailMinMb", -1L),
                            crashCount = obj.optInt("crashCount", 0),
                            anrCount = obj.optInt("anrCount", 0),
                            lmkCount = obj.optInt("lmkCount", 0),
                            dmesgCount = obj.optInt("dmesgCount", 0),
                            gcSpikes = obj.optInt("gcSpikes", 0),
                            shaderAvailable = obj.optBoolean("shaderAvailable", false),
                            shaderStartMb = obj.optDouble("shaderStartMb", -1.0).toFloat(),
                            shaderEndMb = obj.optDouble("shaderEndMb", -1.0).toFloat(),
                            shaderDeltaFiles = obj.optInt("shaderDeltaFiles", 0),
                            shaderCompiles = obj.optInt("shaderCompiles", 0),
                            renderer = obj.optString("renderer", ""),
                            abi = obj.optString("abi", ""),
                            appVersion = obj.optString("appVersion", ""),
                            deviceModel = obj.optString("deviceModel", ""),
                            kernelVersion = obj.optString("kernelVersion", ""),
                            events = evList,
                            dropEvents = dropList,
                            recommendation = obj.optString("recommendation", ""),
                            unavailableFields = unavail
                        )
                    )
                }
                _savedSessions.value = list
            }
        } finally {
            _sessionsLoaded.value = true
        }
    }

    private fun persistSessions(context: Context) {
        runCatching {
            val file = File(context.filesDir, SESSIONS_FILE_NAME)
            val jsonArray = JSONArray()
            for (s in _savedSessions.value.take(MAX_SAVED_SESSIONS)) {
                val obj = JSONObject().apply {
                    put("id", s.id)
                    put("sessionNumber", s.sessionNumber)
                    put("timestampMs", s.timestampMs)
                    put("dateFormatted", s.dateFormatted)
                    put("appPackage", s.appPackage)
                    put("appName", s.appName)
                    put("durationSeconds", s.durationSeconds)
                    put("sampledFrames", s.sampledFrames)
                    put("averageFps", s.averageFps.toDouble())
                    put("medianFrametimeMs", s.medianFrametimeMs.toDouble())
                    put("averageFrametimeMs", s.averageFrametimeMs.toDouble())
                    put("minFrametimeMs", s.minFrametimeMs.toDouble())
                    put("maxFrametimeMs", s.maxFrametimeMs.toDouble())
                    put("frametimeJitterMs", s.frametimeJitterMs.toDouble())
                    put("fps1PercentLow", s.fps1PercentLow.toDouble())
                    put("fps01PercentLow", s.fps01PercentLow.toDouble())
                    put("jankyFramesCount", s.jankyFramesCount)
                    put("jankyFramesPercent", s.jankyFramesPercent.toDouble())
                    put("avgCpuClockMhz", s.avgCpuClockMhz)
                    put("avgGpuClockMhz", s.avgGpuClockMhz)
                    put("avgGpuLoadPct", s.avgGpuLoadPct)
                    put("avgBatteryTempC", s.avgBatteryTempC.toDouble())
                    put("avgBatteryWatt", s.avgBatteryWatt.toDouble())
                    put("activeProfile", s.activeProfile)
                    put("stabilityGrade", s.stabilityGrade)
                    put("summary", s.summary)
                    put("mode", s.mode)
                    put("p50Ms", s.p50Ms.toDouble())
                    put("p95Ms", s.p95Ms.toDouble())
                    put("p99Ms", s.p99Ms.toDouble())
                    put("peakTempC", s.peakTempC.toDouble())
                    put("targetHz", s.targetHz)
                    put("pidStart", s.pidStart)
                    put("pidEnd", s.pidEnd)
                    put("pidRestarts", s.pidRestarts)
                    put("rssStartMb", s.rssStartMb.toDouble())
                    put("rssEndMb", s.rssEndMb.toDouble())
                    put("memAvailMinMb", s.memAvailMinMb)
                    put("crashCount", s.crashCount)
                    put("anrCount", s.anrCount)
                    put("lmkCount", s.lmkCount)
                    put("dmesgCount", s.dmesgCount)
                    put("gcSpikes", s.gcSpikes)
                    put("shaderAvailable", s.shaderAvailable)
                    put("shaderStartMb", s.shaderStartMb.toDouble())
                    put("shaderEndMb", s.shaderEndMb.toDouble())
                    put("shaderDeltaFiles", s.shaderDeltaFiles)
                    put("shaderCompiles", s.shaderCompiles)
                    put("renderer", s.renderer)
                    put("abi", s.abi)
                    put("appVersion", s.appVersion)
                    put("deviceModel", s.deviceModel)
                    put("kernelVersion", s.kernelVersion)
                    put("recommendation", s.recommendation)
                    put("unavailableFields", JSONArray(s.unavailableFields))

                    val fArray = JSONArray()
                    val sampled = if (s.frametimes.size > 200) {
                        val step = max(1, s.frametimes.size / 200)
                        s.frametimes.filterIndexed { idx, _ -> idx % step == 0 }.take(200)
                    } else s.frametimes
                    sampled.forEach { fArray.put(it.toDouble()) }
                    put("frametimes", fArray)

                    val eArr = JSONArray()
                    s.events.take(MAX_EVENTS).forEach { ev ->
                        eArr.put(JSONObject().apply {
                            put("elapsedSec", ev.elapsedSec)
                            put("timestampMs", ev.timestampMs)
                            put("source", ev.source)
                            put("message", ev.message)
                            put("severity", ev.severity)
                        })
                    }
                    put("events", eArr)

                    val dArr = JSONArray()
                    s.dropEvents.take(20).forEach { d ->
                        dArr.put(JSONObject().apply {
                            put("offsetSec", d.offsetSec)
                            put("frameTimeMs", d.frameTimeMs.toDouble())
                            put("source", d.source)
                            put("cause", d.cause)
                            put("gpuClockMhz", d.gpuClockMhz)
                            put("gpuLoadPct", d.gpuLoadPct)
                            put("tempC", d.tempC.toDouble())
                        })
                    }
                    put("dropEvents", dArr)
                }
                jsonArray.put(obj)
            }
            file.writeText(jsonArray.toString(2))
            // Prune orphaned log directories beyond retained sessions
            val keepIds = _savedSessions.value.take(MAX_SAVED_SESSIONS).map { it.id }.toSet()
            val logsRoot = File(context.filesDir, LOGS_ROOT_DIR)
            if (logsRoot.exists()) {
                logsRoot.listFiles()?.forEach { dir ->
                    if (dir.isDirectory && dir.name !in keepIds) {
                        runCatching { dir.deleteRecursively() }
                    }
                }
            }
        }
    }

    fun saveFullSession(
        context: Context,
        session: SavedBenchmarkSession,
        framesCsv: String,
        processMemCsv: String,
        appLogcat: String,
        crashesAnr: String,
        dmesgLog: String,
        shaderBlobJson: String,
        settingsSnapshot: String
    ): SavedBenchmarkSession {
        val nextNum = (_savedSessions.value.maxOfOrNull { it.sessionNumber } ?: 0) + 1
        val numbered = session.copy(sessionNumber = nextNum)
        val dir = sessionLogDir(context, numbered.id).apply { mkdirs() }
        runCatching {
            File(dir, "frames.csv").writeText(framesCsv)
            File(dir, "process_mem.csv").writeText(processMemCsv)
            File(dir, "events.jsonl").writeText(buildEventsJsonl(numbered.events))
            File(dir, "app_logcat.log").writeText(appLogcat.takeLast(MAX_LOGCAT_BYTES.toInt()))
            File(dir, "crashes_anr.log").writeText(crashesAnr.takeLast(MAX_LOGCAT_BYTES.toInt()))
            File(dir, "dmesg_session.log").writeText(dmesgLog.takeLast(MAX_DMESG_BYTES.toInt()))
            File(dir, "shader_blob_diff.json").writeText(shaderBlobJson)
            File(dir, "settings_snapshot.txt").writeText(settingsSnapshot)
        }
        _savedSessions.update { (listOf(numbered) + it).take(MAX_SAVED_SESSIONS) }
        persistSessions(context)
        return numbered
    }

    fun saveSession(context: Context, result: LynxBenchmarkResult): SavedBenchmarkSession {
        val now = System.currentTimeMillis()
        val english = AppLocale.isEnglish(context)
        val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", activeDateLocale(context))
        val nextNumber = (_savedSessions.value.maxOfOrNull { it.sessionNumber } ?: 0) + 1
        val (_, grade) = verdictFor(
            result.jankyFramesPercent,
            result.avgBatteryTempC,
            english,
            sampledFrames = result.sampledFrames
        )
        val session = SavedBenchmarkSession(
            id = UUID.randomUUID().toString(),
            sessionNumber = nextNumber,
            timestampMs = now,
            dateFormatted = dateFormat.format(Date(now)),
            appPackage = result.appPackage,
            appName = result.appName.ifBlank {
                result.appPackage.substringAfterLast('.').ifBlank {
                    if (english) "Auto-detect" else "Deteksi otomatis"
                }
            },
            durationSeconds = result.durationSeconds,
            sampledFrames = result.sampledFrames,
            averageFps = result.averageFps,
            medianFrametimeMs = result.medianFrametimeMs,
            averageFrametimeMs = result.averageFrametimeMs,
            minFrametimeMs = result.minFrametimeMs,
            maxFrametimeMs = result.maxFrametimeMs,
            frametimeJitterMs = result.frametimeJitterMs,
            fps1PercentLow = result.fps1PercentLow,
            fps01PercentLow = result.fps01PercentLow,
            jankyFramesCount = result.jankyFramesCount,
            jankyFramesPercent = result.jankyFramesPercent,
            avgCpuClockMhz = result.avgCpuClockMhz,
            avgGpuClockMhz = result.avgGpuClockMhz,
            avgGpuLoadPct = result.avgGpuLoadPct,
            avgBatteryTempC = result.avgBatteryTempC,
            avgBatteryWatt = result.avgBatteryWatt,
            activeProfile = result.activeProfile,
            frametimes = result.frametimes,
            stabilityGrade = grade,
            summary = grade,
            peakTempC = result.avgBatteryTempC
        )
        _savedSessions.update { (listOf(session) + it).take(MAX_SAVED_SESSIONS) }
        persistSessions(context)
        return session
    }

    fun deleteSession(context: Context, sessionId: String) {
        _savedSessions.update { list -> list.filterNot { it.id == sessionId } }
        runCatching { sessionLogDir(context, sessionId).deleteRecursively() }
        persistSessions(context)
        Toast.makeText(
            context,
            if (AppLocale.isEnglish(context)) "Benchmark session deleted" else "Sesi benchmark berhasil dihapus",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun clearAllSessions(context: Context) {
        _savedSessions.value = emptyList()
        runCatching { File(context.filesDir, SESSIONS_FILE_NAME).delete() }
        runCatching { File(context.filesDir, LOGS_ROOT_DIR).deleteRecursively() }
        Toast.makeText(
            context,
            if (AppLocale.isEnglish(context)) "All benchmark sessions cleared" else "Seluruh riwayat sesi benchmark dibersihkan",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun exportSavedSessionReport(context: Context, session: SavedBenchmarkSession): Boolean {
        val en = AppLocale.isEnglish(context)
        val text = buildReportText(session, en)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return if (clipboard != null) {
            val label = if (en) "Lynx Frame Report #${session.sessionNumber}" else "Laporan Frame Lynx #${session.sessionNumber}"
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(
                context,
                if (en) "Session #${session.sessionNumber} report copied"
                else "Laporan Sesi #${session.sessionNumber} disalin",
                Toast.LENGTH_SHORT
            ).show()
            true
        } else false
    }

    /** Exports complete 10-file `.zip` archive to `Download/Lynx_Frame_S<N>_<timestamp>.zip` with secret redaction. */
    suspend fun exportSessionZip(context: Context, session: SavedBenchmarkSession): BenchmarkZipExportResult? = withContext(Dispatchers.IO) {
        runCatching {
            val english = AppLocale.isEnglish(context)
            val unavail = if (english) "Unavailable" else "Tidak tersedia"
            val dir = sessionLogDir(context, session.id)
            fun readOr(name: String, fallback: String): String =
                File(dir, name).takeIf { it.exists() && it.length() > 0L }?.readText() ?: fallback

            val outDir = File(context.cacheDir, "benchmark_exports").apply { mkdirs() }
            // Retention cap: keep only 3 latest ZIPs in cacheDir/benchmark_exports/
            outDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("Lynx_Frame_") && it.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { it.delete() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(session.timestampMs))
            val baseName = "Lynx_Frame_S${session.sessionNumber}_$stamp"
            var zipFile = File(outDir, "$baseName.zip")
            var suffix = 2
            while (zipFile.exists()) {
                zipFile = File(outDir, "${baseName}_$suffix.zip")
                suffix++
            }

            val metaJson = JSONObject().apply {
                put("lynx_version", BuildConfig.VERSION_NAME)
                put("session_number", session.sessionNumber)
                put("session_id", session.id)
                put("timestamp_ms", session.timestampMs)
                put("date", session.dateFormatted)
                put("mode", session.mode)
                put("app_package", session.appPackage.ifBlank { JSONObject.NULL })
                put("app_name", session.appName.ifBlank { JSONObject.NULL })
                put("app_version", session.appVersion.ifBlank { JSONObject.NULL })
                put("renderer", session.renderer.ifBlank { JSONObject.NULL })
                put("abi", session.abi.ifBlank { JSONObject.NULL })
                put("target_hz", if (session.targetHz > 0) session.targetHz else JSONObject.NULL)
                put("duration_sec", session.durationSeconds)
                put("sampled_frames", session.sampledFrames)
                put("active_profile", session.activeProfile.ifBlank { JSONObject.NULL })
                put("device_model", session.deviceModel.ifBlank { "${Build.MANUFACTURER} ${Build.MODEL}" })
                put("android_release", Build.VERSION.RELEASE)
                put("sdk_int", Build.VERSION.SDK_INT)
                put("kernel", session.kernelVersion.ifBlank { JSONObject.NULL })
                put("pid_start", if (session.pidStart > 0) session.pidStart else JSONObject.NULL)
                put("pid_end", if (session.pidEnd > 0) session.pidEnd else JSONObject.NULL)
                put("pid_restarts", session.pidRestarts)
                put("crash_count", session.crashCount)
                put("anr_count", session.anrCount)
                put("lmk_count", session.lmkCount)
                put("dmesg_event_count", session.dmesgCount)
                put("gc_spikes", session.gcSpikes)
                put("unavailable_fields", JSONArray(session.unavailableFields))
            }.toString(2)

            val settingsJson = JSONObject().apply {
                put("active_profile", session.activeProfile.ifBlank { JSONObject.NULL })
                put("target_hz", if (session.targetHz > 0) session.targetHz else JSONObject.NULL)
                put("raw_snapshot", readOr("settings_snapshot.txt", unavail))
            }.toString(2)

            val framesFallback = buildFramesCsv(
                session.frametimes.mapIndexed { idx, ft ->
                    BenchmarkFrameSample(
                        elapsedSec = idx.toLong(),
                        timestampMs = session.timestampMs + (idx * 500L),
                        frameDurationMs = ft,
                        gpuClockMhz = session.avgGpuClockMhz,
                        gpuLoadPct = session.avgGpuLoadPct,
                        tempC = session.avgBatteryTempC,
                        watt = session.avgBatteryWatt,
                        displayHz = session.targetHz
                    )
                }
            )

            val reportText = buildReportText(session, english)
            val framesCsv = readOr("frames.csv", framesFallback)
            val eventsJsonl = readOr("events.jsonl", buildEventsJsonl(session.events))
            val appLogcat = readOr("app_logcat.log", unavail)
            val crashesAnr = readOr(
                "crashes_anr.log",
                if (english) "No crashes or ANR recorded during this session." else "Tidak ada crash atau ANR tercatat selama sesi."
            )
            val dmesgLog = readOr("dmesg_session.log", unavail)
            val shaderDiff = readOr(
                "shader_blob_diff.json",
                JSONObject().apply { put("available", false); put("note", unavail) }.toString(2)
            )
            val procMemCsv = readOr("process_mem.csv", "elapsed_sec,timestamp_ms,pid,rss_mb,threads,fd_count,oom_score_adj,mem_available_mb,swap_used_mb\n")

            var entryCount = 0
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun put(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(LynxFeedbackClient.redactSecrets(content).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    entryCount++
                }
                put("report.txt", reportText)
                put("metadata.json", metaJson)
                put("frames.csv", framesCsv)
                put("events.jsonl", eventsJsonl)
                put("app_logcat.log", appLogcat)
                put("crashes_anr.log", crashesAnr)
                put("dmesg_session.log", dmesgLog)
                put("shader_blob_diff.json", shaderDiff)
                put("process_mem.csv", procMemCsv)
                put("settings_snapshot.json", settingsJson)
            }

            val dlPath = saveCopyToDownloads(context, zipFile)
            BenchmarkZipExportResult(
                cacheFile = zipFile,
                displayLocation = dlPath ?: zipFile.name,
                sizeBytes = zipFile.length(),
                entryCount = entryCount,
                savedToDownloads = dlPath != null
            )
        }.getOrNull()
    }

    private fun saveCopyToDownloads(context: Context, sourceZip: File): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceZip.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                sourceZip.inputStream().use { input -> input.copyTo(out) }
            } ?: return null
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Download/${sourceZip.name}"
        } else {
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dl.exists()) dl.mkdirs()
            sourceZip.copyTo(File(dl, sourceZip.name), overwrite = true)
            "Download/${sourceZip.name}"
        }
    }.getOrNull()

    fun shareZipFile(context: Context, file: File) {
        runCatching {
            val english = AppLocale.isEnglish(context)
            val subject = if (english) "Lynx Frame Session Report" else "Laporan Sesi Frame Lynx"
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData.newRawUri(subject, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(
                    intent,
                    if (english) "Share frame report" else "Bagikan laporan frame"
                ).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    /** Formats a symmetric human delta badge between consecutive sessions. */
    fun sessionDeltaBadge(current: SavedBenchmarkSession, previous: SavedBenchmarkSession?, english: Boolean): Pair<String, Boolean>? {
        if (previous == null) return null
        val df = current.averageFps - previous.averageFps
        val ct = max(current.peakTempC, current.avgBatteryTempC)
        val pt = max(previous.peakTempC, previous.avgBatteryTempC)
        val dt = ct - pt
        return when {
            abs(df) >= 2.0f -> if (df > 0f) {
                String.format(Locale.US, "+%.1f FPS %s", df, if (english) "smoother" else "lebih mulus") to true
            } else {
                String.format(Locale.US, "%.1f FPS %s", df, if (english) "slower" else "lebih lambat") to false
            }
            ct > 0f && pt > 0f && abs(dt) >= 1.5f -> if (dt < 0f) {
                String.format(Locale.US, "%.1f°C %s", abs(dt), if (english) "cooler" else "lebih sejuk") to true
            } else {
                String.format(Locale.US, "+%.1f°C %s", dt, if (english) "warmer" else "lebih hangat") to false
            }
            else -> null
        }
    }
}
