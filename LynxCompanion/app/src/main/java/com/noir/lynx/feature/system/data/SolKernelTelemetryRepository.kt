package com.noir.lynx.feature.system.data

import androidx.compose.runtime.Immutable
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Snapshot of Sol-Kernel runtime features: game boost shield, Novatek touch watchdog,
 * and Linux 6.2 ZRAM dual-algorithm recompression telemetry.
 */
@Immutable
data class SolKernelLiveTelemetry(
    val isLoading: Boolean = false,
    val kernelRelease: String = "",
    val solGamePresent: Boolean = false,
    val solGamePid: Int = 0,
    val solGameComm: String = "",
    val solGameBoost: Int = 0,
    val reclaimShieldPresent: Boolean = false,
    val touchPresent: Boolean = false,
    val touchHzAvg: String = "",
    val touchDtAvgUs: Int = 0,
    val touchDtMaxUs: Int = 0,
    val touchRecoveries: Int = 0,
    val touchStuckRel: Int = 0,
    val touchErrors: Int = 0,
    val touchFwVer: String = "-",
    val zramDualCompPresent: Boolean = false,
    val zramPrimaryAlgo: String = "",
    val zramRecompAlgo: String = "none",
    val zramOrigMb: Long = 0L,
    val zramComprMb: Long = 0L,
    val zramRatio: Float = 0f,
    val zramRecompPages: Long = 0L,
    val zramHugePages: Long = 0L,
) {
    val hasAnySection: Boolean
        get() = solGamePresent || touchPresent || zramDualCompPresent
}

/**
 * Read-only probe and manual ZRAM dual-compression trigger for Sol-Kernel live diagnostics.
 */
object SolKernelTelemetryRepository {
    suspend fun probe(): SolKernelLiveTelemetry = withContext(Dispatchers.IO) {
        val script = """
            krel=${'$'}(uname -r 2>/dev/null | tr -d '\n')
            gpid_p=0; [ -e /proc/sys/kernel/sol_game_pid ] && gpid_p=1
            gpid=${'$'}(cat /proc/sys/kernel/sol_game_pid 2>/dev/null | tr -dc '0-9')
            gboost=${'$'}(cat /proc/sys/kernel/sol_game_boost 2>/dev/null | tr -dc '0-9')
            gcomm=""
            if [ -n "${'$'}gpid" ] && [ "${'$'}gpid" -gt 0 ] && [ -r "/proc/${'$'}gpid/comm" ]; then
                gcomm=${'$'}(cat "/proc/${'$'}gpid/comm" 2>/dev/null | tr -d '\r\n')
            fi
            recl_p=0; [ -e /proc/self/reclaim ] && recl_p=1
            nvt_p=0; [ -e /proc/nvt_touch_stats ] && nvt_p=1
            nvt_stats=${'$'}(head -n 4 /proc/nvt_touch_stats 2>/dev/null | tr '\n' ' ')
            nvt_wdt=${'$'}(cat /proc/nvt_fw_watchdog 2>/dev/null | tr '\n' ' ')
            zrc_p=0; [ -e /sys/block/zram0/recompress ] && [ -e /sys/block/zram0/recomp_algorithm ] && zrc_p=1
            zcomp=${'$'}(cat /sys/block/zram0/comp_algorithm 2>/dev/null | tr '\n' ' ')
            zrecomp=${'$'}(cat /sys/block/zram0/recomp_algorithm 2>/dev/null | tr -d '\r\n')
            zstat=${'$'}(cat /sys/block/zram0/mm_stat 2>/dev/null | tr '\n' ' ')
            echo "KREL=${'$'}krel"
            echo "GPID_P=${'$'}gpid_p"
            echo "GPID=${'$'}gpid"
            echo "GBOOST=${'$'}gboost"
            echo "GCOMM=${'$'}gcomm"
            echo "RECL_P=${'$'}recl_p"
            echo "NVT_P=${'$'}nvt_p"
            echo "NVT_STATS=${'$'}nvt_stats"
            echo "NVT_WDT=${'$'}nvt_wdt"
            echo "ZRC_P=${'$'}zrc_p"
            echo "ZCOMP=${'$'}zcomp"
            echo "ZRECOMP=${'$'}zrecomp"
            echo "ZSTAT=${'$'}zstat"
        """.trimIndent()
        val lines = runCatching { Shell.cmd(script).exec().out }.getOrDefault(emptyList())
        parseProbeLines(lines)
    }

    suspend fun triggerZramRecompress(): Boolean = withContext(Dispatchers.IO) {
        val script = """
            if [ ! -e /sys/block/zram0/recompress ] || [ ! -e /sys/block/zram0/recomp_algorithm ]; then
                echo "RC=0"
                exit 0
            fi
            cur=${'$'}(awk '{print $1}' /sys/block/zram0/recomp_algorithm 2>/dev/null | tr -d '[:space:]')
            if [ -z "${'$'}cur" ] || [ "${'$'}cur" = "none" ]; then
                echo zstd > /sys/block/zram0/recomp_algorithm 2>/dev/null || true
            fi
            ok=0
            if echo type=idle > /sys/block/zram0/recompress 2>/dev/null; then ok=1; fi
            if echo type=huge > /sys/block/zram0/recompress 2>/dev/null; then ok=1; fi
            if [ "${'$'}ok" = "1" ]; then
                echo 1 > /sys/block/zram0/compact 2>/dev/null || true
                echo all > /sys/block/zram0/idle 2>/dev/null || true
            fi
            echo "RC=${'$'}ok"
        """.trimIndent()
        val out = runCatching { Shell.cmd(script).exec().out }.getOrDefault(emptyList())
        out.any { it.trim() == "RC=1" }
    }

    internal fun parseProbeLines(lines: List<String>): SolKernelLiveTelemetry {
        val kv = lines.mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
        }.toMap()

        val solGamePresent = kv["GPID_P"] == "1"
        val solGamePid = kv["GPID"]?.trim()?.toIntOrNull() ?: 0
        val solGameComm = kv["GCOMM"]?.trim().orEmpty()
        val solGameBoost = kv["GBOOST"]?.trim()?.toIntOrNull() ?: 0
        val reclaimShieldPresent = solGamePresent && kv["RECL_P"] == "1"

        val touchPresent = kv["NVT_P"] == "1"
        val nvtStats = kv["NVT_STATS"].orEmpty()
        val nvtWdt = kv["NVT_WDT"].orEmpty()
        val dtQuad = Regex("dt_us\\(last/avg/min/max\\)=\\d+/(\\d+)/\\d+/(\\d+)").find(nvtStats)
        val dtAvg = dtQuad?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val dtMax = dtQuad?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        val hzAvg = Regex("hz_avg=([0-9]+(?:\\.[0-9]+)?)").find(nvtStats)?.groupValues?.getOrNull(1).orEmpty()
        val spiErr = Regex("spi_err=(\\d+)").find(nvtStats)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val csumErr = Regex("csum_err=(\\d+)").find(nvtStats)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val fwVer = Regex("fw_ver=(0x[0-9A-Fa-f]+|\\d+)").find(nvtStats)?.groupValues?.getOrNull(1) ?: "-"
        val recoveries = Regex("recoveries=(\\d+)").find(nvtWdt)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val stuckRel = Regex("stuck_rel=(\\d+)").find(nvtWdt)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

        val zramDualCompPresent = kv["ZRC_P"] == "1"
        val zcompRaw = kv["ZCOMP"].orEmpty()
        val zramPrimary = Regex("\\[([^\\]]+)\\]").find(zcompRaw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val zramRecompRaw = kv["ZRECOMP"]?.trim().orEmpty()
        val zramRecomp = zramRecompRaw
            .split(Regex("\\s+"))
            .firstOrNull()
            .orEmpty()
            .ifBlank { "none" }
        val zTokens = kv["ZSTAT"].orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val origBytes = zTokens.getOrNull(0)?.toLongOrNull() ?: 0L
        val comprBytes = zTokens.getOrNull(1)?.toLongOrNull() ?: 0L
        val hugePages = zTokens.getOrNull(7)?.toLongOrNull() ?: 0L
        val recompPages = Regex("recomp_pages=(\\d+)")
            .find(zramRecompRaw)
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull() ?: 0L
        val ratio = if (comprBytes > 0L) origBytes.toFloat() / comprBytes.toFloat() else 0f

        return SolKernelLiveTelemetry(
            isLoading = false,
            kernelRelease = kv["KREL"]?.trim().orEmpty(),
            solGamePresent = solGamePresent,
            solGamePid = solGamePid,
            solGameComm = solGameComm,
            solGameBoost = solGameBoost,
            reclaimShieldPresent = reclaimShieldPresent,
            touchPresent = touchPresent,
            touchHzAvg = hzAvg,
            touchDtAvgUs = dtAvg,
            touchDtMaxUs = dtMax,
            touchRecoveries = recoveries,
            touchStuckRel = stuckRel,
            touchErrors = spiErr + csumErr,
            touchFwVer = fwVer,
            zramDualCompPresent = zramDualCompPresent,
            zramPrimaryAlgo = zramPrimary,
            zramRecompAlgo = zramRecomp,
            zramOrigMb = origBytes / (1024L * 1024L),
            zramComprMb = comprBytes / (1024L * 1024L),
            zramRatio = ratio,
            zramRecompPages = recompPages,
            zramHugePages = hugePages,
        )
    }
}
