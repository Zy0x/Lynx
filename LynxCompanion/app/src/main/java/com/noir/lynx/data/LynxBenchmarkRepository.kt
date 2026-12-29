package com.noir.lynx.data

import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.noir.lynx.LynxApp
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.feature.benchmark.BenchmarkDropEvent
import com.noir.lynx.feature.benchmark.BenchmarkProcessSample
import com.noir.lynx.feature.benchmark.BenchmarkSessionManager
import com.noir.lynx.feature.benchmark.BenchmarkShaderSnapshot
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class BenchmarkPackageMeta(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val primaryAbi: String
)

data class BenchmarkResourceSummary(
    val memAvailableMb: Long = -1L,
    val memTotalMb: Long = -1L,
    val swapUsedPct: Int = -1,
    val dataFreeGb: Float = -1f,
    val dataTotalGb: Float = -1f
)

/** Hardware benchmark and read-only session telemetry helpers (zero hardcoded apps). */
object LynxBenchmarkRepository {

    suspend fun getTopAppPackage(): String = withContext(Dispatchers.IO) {
        try {
            val actRes = Shell.cmd("dumpsys activity activities 2>/dev/null | grep -m1 'topResumedActivity'").exec()
            val focusRes = if (actRes.out.isEmpty()) {
                Shell.cmd("dumpsys window 2>/dev/null | grep -m1 'mCurrentFocus'").exec()
            } else actRes
            val line = focusRes.out.firstOrNull() ?: ""
            val match = Regex("""([a-zA-Z0-9_.]+)/[a-zA-Z0-9_.$]*""").find(line)
            val detected = match?.groupValues?.get(1)?.trim() ?: ""
            if (isValidTargetPackage(detected)) detected else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun isValidTargetPackage(pkg: String): Boolean {
        val low = pkg.trim().lowercase(Locale.ROOT)
        if (low.isBlank()) return false
        if (low.contains("com.noir.lynx")) return false
        if (low.contains("launcher") || low.contains("systemui") || low.contains("permissioncontroller")) return false
        return low.contains('.')
    }

    fun readPackageMeta(pkg: String): BenchmarkPackageMeta {
        val clean = pkg.trim()
        if (clean.isBlank()) {
            return BenchmarkPackageMeta("", "", "", 0L, "")
        }
        return runCatching {
            val pm = LynxApp.instance.packageManager
            val ai = pm.getApplicationInfo(clean, 0)
            val label = pm.getApplicationLabel(ai).toString().ifBlank { clean.substringAfterLast('.') }
            @Suppress("DEPRECATION")
            val pi = pm.getPackageInfo(clean, 0)
            val vName = pi.versionName?.trim().orEmpty()
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            val abi = runCatching { ai.nativeLibraryDir?.substringAfterLast('/') ?: "" }.getOrDefault("")
                .ifBlank { Build.SUPPORTED_ABIS.firstOrNull().orEmpty() }
            BenchmarkPackageMeta(clean, label, vName, vCode, abi)
        }.getOrElse {
            BenchmarkPackageMeta(
                packageName = clean,
                appName = clean.substringAfterLast('.').ifBlank { clean },
                versionName = "",
                versionCode = 0L,
                primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
            )
        }
    }

    suspend fun findPidForPackage(pkg: String): Int = withContext(Dispatchers.IO) {
        if (pkg.isBlank()) return@withContext -1
        runCatching {
            val q = ShellEscape.quote(pkg.trim())
            val out = Shell.cmd("pidof $q 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
            out.split(Regex("\\s+")).firstOrNull()?.toIntOrNull() ?: -1
        }.getOrDefault(-1)
    }

    /** Sub-1ms read-only process memory & system RAM snapshot (avoids heavy dumpsys meminfo). */
    suspend fun readProcessMemSnapshot(elapsedSec: Long, pid: Int): BenchmarkProcessSample = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var rssMb = -1f
        var threads = -1
        var oomAdj = Int.MIN_VALUE
        var fdCount = -1

        if (pid > 0) {
            val pOut = runCatching {
                Shell.cmd(
                    "grep -E '^(VmRSS|Threads):' /proc/$pid/status 2>/dev/null; " +
                        "echo OOM=$(cat /proc/$pid/oom_score_adj 2>/dev/null); " +
                        "echo FD=$(ls /proc/$pid/fd 2>/dev/null | wc -l)"
                ).exec().out
            }.getOrDefault(emptyList())
            for (line in pOut) {
                val tr = line.trim()
                when {
                    tr.startsWith("VmRSS:") -> {
                        val kb = tr.removePrefix("VmRSS:").trim().substringBefore(' ').toFloatOrNull()
                        if (kb != null) rssMb = ((kb / 1024f) * 10f).roundToInt() / 10f
                    }
                    tr.startsWith("Threads:") -> threads = tr.removePrefix("Threads:").trim().toIntOrNull() ?: -1
                    tr.startsWith("OOM=") -> oomAdj = tr.removePrefix("OOM=").trim().toIntOrNull() ?: Int.MIN_VALUE
                    tr.startsWith("FD=") -> fdCount = tr.removePrefix("FD=").trim().toIntOrNull() ?: -1
                }
            }
        }

        val (memAvail, swapFree, swapTotal) = readMemInfoQuick()
        val swapUsed = if (swapTotal > 0L && swapFree >= 0L) (swapTotal - swapFree).coerceAtLeast(0L) else -1L
        BenchmarkProcessSample(
            elapsedSec = elapsedSec,
            timestampMs = now,
            pid = pid,
            rssMb = rssMb,
            threads = threads,
            fdCount = fdCount,
            oomScoreAdj = oomAdj,
            memAvailableMb = memAvail,
            swapUsedMb = swapUsed
        )
    }

    private fun readMemInfoQuick(): Triple<Long, Long, Long> {
        var availKb = -1L
        var swapFreeKb = -1L
        var swapTotalKb = -1L
        runCatching {
            File("/proc/meminfo").useLines { seq ->
                for (line in seq) {
                    when {
                        line.startsWith("MemAvailable:") -> availKb = parseMeminfoKb(line)
                        line.startsWith("SwapFree:") -> swapFreeKb = parseMeminfoKb(line)
                        line.startsWith("SwapTotal:") -> swapTotalKb = parseMeminfoKb(line)
                    }
                }
            }
        }
        return Triple(
            if (availKb >= 0L) availKb / 1024L else -1L,
            if (swapFreeKb >= 0L) swapFreeKb / 1024L else -1L,
            if (swapTotalKb >= 0L) swapTotalKb / 1024L else -1L
        )
    }

    private fun parseMeminfoKb(line: String): Long =
        Regex("""(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L

    suspend fun readResourceSummary(): BenchmarkResourceSummary = withContext(Dispatchers.IO) {
        var availKb = -1L
        var totalKb = -1L
        var swapFreeKb = -1L
        var swapTotalKb = -1L
        runCatching {
            File("/proc/meminfo").useLines { seq ->
                for (line in seq) {
                    when {
                        line.startsWith("MemAvailable:") -> availKb = parseMeminfoKb(line)
                        line.startsWith("MemTotal:") -> totalKb = parseMeminfoKb(line)
                        line.startsWith("SwapFree:") -> swapFreeKb = parseMeminfoKb(line)
                        line.startsWith("SwapTotal:") -> swapTotalKb = parseMeminfoKb(line)
                    }
                }
            }
        }
        val swapPct = if (swapTotalKb > 0L && swapFreeKb >= 0L) {
            (((swapTotalKb - swapFreeKb).coerceAtLeast(0L) * 100L) / swapTotalKb).toInt().coerceIn(0, 100)
        } else -1

        var dataFreeGb = -1f
        var dataTotalGb = -1f
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val div = 1024.0 * 1024.0 * 1024.0
            dataFreeGb = ((stat.availableBytes / div) * 10.0).roundToInt() / 10f
            dataTotalGb = ((stat.totalBytes / div) * 10.0).roundToInt() / 10f
        }
        BenchmarkResourceSummary(
            memAvailableMb = if (availKb >= 0L) availKb / 1024L else -1L,
            memTotalMb = if (totalKb >= 0L) totalKb / 1024L else -1L,
            swapUsedPct = swapPct,
            dataFreeGb = dataFreeGb,
            dataTotalGb = dataTotalGb
        )
    }

    /** Fast read-only snapshot of target app shader/EGL/Vulkan/blob cache size & file count (2× per session). */
    suspend fun readShaderBlobSnapshot(pkg: String): BenchmarkShaderSnapshot = withContext(Dispatchers.IO) {
        if (pkg.isBlank()) return@withContext BenchmarkShaderSnapshot(available = false)
        val safePkg = ShellEscape.quote(pkg.trim())
        runCatching {
            val script = """
                P=$safePkg
                for d in "/data/user/0/${'$'}P/cache" "/data/user/0/${'$'}P/code_cache" "/data/user/0/${'$'}P/app_webview/GPUCache" "/data/user/0/${'$'}P/files/shader" "/data/vendor/gpu"; do
                    if [ -d "${'$'}d" ]; then
                        kb=${'$'}(du -sk "${'$'}d" 2>/dev/null | awk '{print ${'$'}1}')
                        cnt=${'$'}(find "${'$'}d" -maxdepth 4 -type f 2>/dev/null | wc -l)
                        echo "DIR|${'$'}d|${'$'}{kb:-0}|${'$'}{cnt:-0}"
                    fi
                done
            """.trimIndent()
            val out = Shell.cmd(script).exec().out
            BenchmarkSessionManager.parseShaderCacheOutput(out)
        }.getOrDefault(BenchmarkShaderSnapshot(available = false))
    }

    suspend fun listDirBasenames(path: String): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            val q = ShellEscape.quote(path)
            Shell.cmd("ls -1 $q 2>/dev/null || true").exec().out
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun readTargetSurfaceFlingerLayer(pkg: String): String = withContext(Dispatchers.IO) {
        if (pkg.isBlank()) return@withContext ""
        runCatching {
            val q = ShellEscape.quote(pkg.trim())
            val out = Shell.cmd("dumpsys SurfaceFlinger --list 2>/dev/null | grep -iF -- $q | grep -iE 'BLAST|SurfaceView' | head -n1").exec().out
            out.firstOrNull()?.trim().orEmpty().ifBlank {
                Shell.cmd("dumpsys SurfaceFlinger --list 2>/dev/null | grep -iF -- $q | head -n1").exec().out.firstOrNull()?.trim().orEmpty()
            }
        }.getOrDefault("")
    }

    suspend fun readLayerFrameDurationMs(layer: String): Float? = withContext(Dispatchers.IO) {
        if (layer.isBlank()) return@withContext null
        runCatching {
            val q = ShellEscape.quote(layer)
            val lines = Shell.cmd("dumpsys SurfaceFlinger --latency $q 2>/dev/null | tail -n 8").exec().out
            val pTimes = mutableListOf<Long>()
            for (l in lines) {
                val parts = l.trim().split(Regex("""\s+"""))
                if (parts.size >= 3) {
                    val p = parts[1].toLongOrNull() ?: parts[2].toLongOrNull() ?: 0L
                    if (p > 0L && p < Long.MAX_VALUE / 2) pTimes.add(p)
                }
            }
            if (pTimes.size >= 2) {
                val diffNs = pTimes.last() - pTimes[pTimes.size - 2]
                val ms = diffNs / 1_000_000f
                if (ms in 1.0f..250.0f) ((ms * 100f).roundToInt() / 100f) else null
            } else null
        }.getOrNull()
    }

    suspend fun readActiveDisplayHz(): Int = withContext(Dispatchers.IO) {
        runCatching {
            val out = Shell.cmd("dumpsys display 2>/dev/null | grep -m1 -oE 'fps=[0-9]+(\\.[0-9]+)?'").exec().out.firstOrNull().orEmpty()
            Regex("""([0-9]+(?:\.[0-9]+)?)""").find(out)?.groupValues?.get(1)?.toFloatOrNull()?.roundToInt()?.coerceIn(30, 240) ?: 60
        }.getOrDefault(60)
    }

    suspend fun readSystemSnapshotText(pkg: String, activeProfile: String): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        sb.appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("soc_hardware=${Build.HARDWARE}")
        sb.appendLine("active_profile=${activeProfile.ifBlank { "unavailable" }}")
        sb.appendLine("target_pkg=${pkg.ifBlank { "auto" }}")
        runCatching {
            val lines = Shell.cmd(
                "uname -r 2>/dev/null | sed 's/^/kernel=/'; " +
                    "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
                    "  [ -d \"\$p\" ] && echo \"\$(basename \$p)_gov=\$(cat \$p/scaling_governor 2>/dev/null) max=\$(cat \$p/scaling_max_freq 2>/dev/null)\"; " +
                    "done; " +
                    "dumpsys thermalservice 2>/dev/null | grep -m1 'Thermal Status' | sed 's/^/thermal=/' || true"
            ).exec().out
            lines.forEach { sb.appendLine(it) }
        }
        sb.toString().trim()
    }

    suspend fun readTimestatsHistogramLine(pkg: String): String = withContext(Dispatchers.IO) {
        if (pkg.isBlank()) return@withContext ""
        runCatching {
            val tsDump = Shell.cmd("dumpsys SurfaceFlinger --timestats -dump 2>/dev/null").exec().out
            var foundLayer = false
            for (line in tsDump) {
                val tr = line.trim()
                if (tr.startsWith("layerName = ") && tr.contains(pkg, ignoreCase = true)) {
                    foundLayer = true
                    continue
                }
                if (foundLayer) {
                    if (tr.startsWith("layerName = ") && !tr.contains(pkg, ignoreCase = true)) break
                    if (tr.startsWith("present2present histogram is as below:") || tr.startsWith("present2presentDelta histogram is as below:")) {
                        return@withContext tr.substringAfter(":").trim()
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    suspend fun runHardwareBenchmark(
        durationSeconds: Int = 10,
        targetPackage: String? = null,
        onProgress: (remainingSeconds: Int) -> Unit = {}
    ): LynxBenchmarkResult = withContext(Dispatchers.IO) {
        val safeDuration = durationSeconds.coerceIn(3, 120)

        // Zero hardcoded fallback: keep honest empty string if no foreground app detected
        var pkg = targetPackage?.trim().orEmpty()
        if (!isValidTargetPackage(pkg)) {
            pkg = getTopAppPackage()
        }
        val meta = readPackageMeta(pkg)
        val appName = meta.appName.ifBlank { "" }

        if (pkg.isNotBlank()) {
            val qPkg = ShellEscape.quote(pkg)
            Shell.cmd(
                "dumpsys SurfaceFlinger --timestats -enable 2>/dev/null; " +
                    "dumpsys SurfaceFlinger --timestats -clear 2>/dev/null; " +
                    "dumpsys gfxinfo $qPkg reset 2>/dev/null"
            ).exec()
        } else {
            Shell.cmd(
                "dumpsys SurfaceFlinger --timestats -enable 2>/dev/null; " +
                    "dumpsys SurfaceFlinger --timestats -clear 2>/dev/null"
            ).exec()
        }

        val cpuList = mutableListOf<Int>()
        val gpuList = mutableListOf<Int>()
        val gpuLoadList = mutableListOf<Int>()
        val tempList = mutableListOf<Float>()
        val wattList = mutableListOf<Float>()
        val liveFrametimes = mutableListOf<Float>()

        val endTime = System.currentTimeMillis() + (safeDuration * 1000L)
        var lastReportedSec = safeDuration
        onProgress(lastReportedSec)

        while (System.currentTimeMillis() < endTime) {
            if (pkg.isBlank()) {
                val top = getTopAppPackage()
                if (top.isNotBlank()) pkg = top
            }
            val tel = LynxRepository.readFloatingHudTelemetry()
            if (tel.cpuFreqMhz > 0) cpuList.add(tel.cpuFreqMhz)
            if (tel.gpuFreqMhz > 0) gpuList.add(tel.gpuFreqMhz)
            if (tel.gpuLoadPct > 0) gpuLoadList.add(tel.gpuLoadPct)
            if (tel.battTempC > 0f) tempList.add(tel.battTempC)
            if (tel.battWatt > 0.05f) wattList.add(tel.battWatt)
            if (tel.renderFps > 0) {
                liveFrametimes.add(((1000f / tel.renderFps) * 100f).roundToInt() / 100f)
            }
            delay(300L)
            val secRem = ((endTime - System.currentTimeMillis()) / 1000L).coerceAtLeast(0).toInt()
            if (secRem != lastReportedSec) {
                lastReportedSec = secRem
                onProgress(secRem)
            }
        }

        // Exact weighted SurfaceFlinger timestats histogram (fixes count.coerceIn(1,10) bug!)
        val histLine = readTimestatsHistogramLine(pkg)
        val weighted = BenchmarkSessionManager.parseTimestatsHistogramWeighted(histLine)

        val frametimes: List<Float>
        val stats: BenchmarkSessionManager.WeightedStats
        if (weighted.totalFrames >= 5) {
            stats = BenchmarkSessionManager.computeWeightedHistogramStats(weighted.buckets)
            frametimes = weighted.chartSamples
        } else if (liveFrametimes.isNotEmpty()) {
            val buckets = liveFrametimes.groupBy { it }.mapValues { it.value.size }
            stats = BenchmarkSessionManager.computeWeightedHistogramStats(buckets)
            frametimes = liveFrametimes
        } else if (pkg.isNotBlank()) {
            val gfxFt = mutableListOf<Float>()
            val qPkg = ShellEscape.quote(pkg)
            val gfxDump = Shell.cmd("dumpsys gfxinfo $qPkg 2>/dev/null").exec().out
            var inProfile = false
            for (line in gfxDump) {
                val tr = line.trim()
                if (tr.startsWith("Draw\tPrepare\tProcess\tExecute") || tr.startsWith("Flags\tIntendedVsync")) {
                    inProfile = true
                    continue
                }
                if (inProfile) {
                    if (tr.isEmpty() || tr.startsWith("---")) break
                    val sumMs = tr.split('\t').mapNotNull { it.toFloatOrNull() }.sum()
                    if (sumMs in 1f..500f) gfxFt.add(((sumMs * 100f).roundToInt() / 100f))
                }
            }
            if (gfxFt.isNotEmpty()) {
                val buckets = gfxFt.groupBy { it }.mapValues { it.value.size }
                stats = BenchmarkSessionManager.computeWeightedHistogramStats(buckets)
                frametimes = gfxFt
            } else {
                stats = BenchmarkSessionManager.WeightedStats()
                frametimes = emptyList()
            }
        } else {
            stats = BenchmarkSessionManager.WeightedStats()
            frametimes = emptyList()
        }

        val activeProfile = runCatching { LynxRepository.readCurrentProfileFast() }.getOrDefault("")
        LynxBenchmarkResult(
            appPackage = pkg,
            appName = appName,
            durationSeconds = safeDuration,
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
            frametimes = frametimes,
            avgCpuClockMhz = if (cpuList.isNotEmpty()) cpuList.average().toInt() else 0,
            avgGpuClockMhz = if (gpuList.isNotEmpty()) gpuList.average().toInt() else 0,
            avgGpuLoadPct = if (gpuLoadList.isNotEmpty()) gpuLoadList.average().toInt() else 0,
            avgBatteryTempC = if (tempList.isNotEmpty()) ((tempList.average().toFloat() * 10f).roundToInt() / 10f) else 0f,
            avgBatteryWatt = if (wattList.isNotEmpty()) ((wattList.average().toFloat() * 100f).roundToInt() / 100f) else 0f,
            activeProfile = activeProfile,
            timestamp = System.currentTimeMillis()
        )
    }

    internal fun simpleStdDev(values: List<Float>, mean: Float): Float {
        if (values.size <= 1) return 0f
        var sum = 0.0
        for (v in values) {
            val d = v - mean
            sum += d * d
        }
        return sqrt(sum / values.size).toFloat()
    }
}
