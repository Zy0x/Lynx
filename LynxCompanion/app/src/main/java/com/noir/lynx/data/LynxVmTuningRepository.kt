package com.noir.lynx.data
import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class RamReclaimResult(
    val success: Boolean,
    val availableBeforeMb: Int? = null,
    val availableAfterMb: Int? = null
) {
    val availableDeltaMb: Int?
        get() = if (availableBeforeMb != null && availableAfterMb != null) {
            availableAfterMb - availableBeforeMb
        } else {
            null
        }
}

data class ZramFlushResult(
    val success: Boolean,
    val usedBeforeMb: Int = 0,
    val usedAfterMb: Int = 0,
    val stopped: Boolean = false,
    val message: String = ""
)

internal object LynxVmTuningRepository {
    private val flushStopRequested = AtomicBoolean(false)

    private const val FLUSH_SCRIPT_PATH = "/dev/lynx_zram_flush.sh"
    private const val FLUSH_STATUS_PATH = "/dev/lynx_zram_flush.status"
    private const val FLUSH_PID_PATH = "/dev/lynx_zram_flush.swapoff_pid"
    private const val FLUSH_CANCEL_PATH = "/dev/lynx_zram_flush.cancel"
    suspend fun cleanRam(): RamReclaimResult = withContext(Dispatchers.IO) {
        try {
            // Measure MemAvailable rather than MemFree because it includes reclaimable memory.
            // Uses zero-binder lynxd native memory clean (compact + drop_caches + native cached eviction)
            // Completely avoids dangerous 'am kill-all' that can trigger system_server OutOfMemoryError crashes.
            val cmd = """
                before_kb=${'$'}(/system/bin/awk '${'$'}1 == "MemAvailable:" { print ${'$'}2; exit }' /proc/meminfo 2>/dev/null)
                case "${'$'}before_kb" in ''|*[!0-9]*) echo LYNX_RAM_RECLAIM_ERROR:meminfo_before; exit 2 ;; esac
                if [ -x ${ShellEscape.quote(LYNXD_PATH)} ]; then
                    ${ShellEscape.quote(LYNXD_PATH)} memory clean >/dev/null 2>&1
                else
                    # Use drop_caches=1 (pagecache only) with bounded timeout to avoid stalling heavy I/O / gaming
                    if command -v timeout >/dev/null 2>&1; then
                        timeout 3 sync 2>/dev/null || true
                    else
                        sync 2>/dev/null || true
                    fi
                    echo 1 > /proc/sys/vm/drop_caches 2>/dev/null
                    echo 1 > /proc/sys/vm/compact_memory 2>/dev/null
                fi
                sleep 1
                after_kb=${'$'}(/system/bin/awk '${'$'}1 == "MemAvailable:" { print ${'$'}2; exit }' /proc/meminfo 2>/dev/null)
                case "${'$'}after_kb" in ''|*[!0-9]*) echo LYNX_RAM_RECLAIM_ERROR:meminfo_after; exit 3 ;; esac
                echo "LYNX_RAM_RECLAIM|${'$'}before_kb|${'$'}after_kb"
            """.trimIndent()
            val res = Shell.cmd(cmd).exec()
            val measurement = res.out.firstNotNullOfOrNull { line ->
                val fields = line.trim().split('|')
                if (fields.size == 3 && fields[0] == "LYNX_RAM_RECLAIM") {
                    val beforeMb = fields[1].toLongOrNull()?.div(1024L)?.toInt()
                    val afterMb = fields[2].toLongOrNull()?.div(1024L)?.toInt()
                    if (beforeMb != null && afterMb != null) beforeMb to afterMb else null
                } else {
                    null
                }
            }

            if (!res.isSuccess || measurement == null) {
                RamReclaimResult(success = false)
            } else {
                RamReclaimResult(
                    success = true,
                    availableBeforeMb = measurement.first,
                    availableAfterMb = measurement.second
                )
            }
        } catch (_: Exception) {
            RamReclaimResult(success = false)
        }
    }

    /**
     * Pulls active ZRAM compressed swap pages back into physical RAM using an async,
     * cancellable swapoff -> reset -> swapon cycle with live kernel progress & ETA,
     * preserving exact disksize bytes and compression algorithm while keeping a 512 MB
     * MemAvailable headroom safety guard.
     */
    suspend fun flushZramToRam(
        onProgress: ((ZramFlushProgress) -> Unit)? = null
    ): ZramFlushResult = withContext(Dispatchers.IO) {
        try {
            flushStopRequested.set(false)

            val probe = Shell.cmd("""
                [ -e /sys/block/zram0/disksize ] || { echo "PROBE_ERR:no_zram"; exit 2; }
                awk '/^MemAvailable:/{a=${'$'}2} /^MemFree:/{f=${'$'}2} /^Cached:/{c=${'$'}2} END{if(a=="") a=f+c; printf "MEM|%d\n", a+0}' /proc/meminfo 2>/dev/null
                awk '/zram0/{printf "SWAP|%d|%d\n", ${'$'}3+0, ${'$'}4+0; found=1} END{if(!found) print "SWAP|0|0"}' /proc/swaps 2>/dev/null
                DISK_BYTES=${'$'}(cat /sys/block/zram0/disksize 2>/dev/null || echo 0)
                ALGO_RAW=${'$'}(cat /sys/block/zram0/comp_algorithm 2>/dev/null || echo "lz4")
                echo "DISK|${'$'}DISK_BYTES"
                echo "ALGO|${'$'}ALGO_RAW"
            """.trimIndent()).exec()

            val lines = probe.out.map { it.trim() }
            if (!probe.isSuccess || lines.any { it.startsWith("PROBE_ERR:no_zram") }) {
                return@withContext ZramFlushResult(
                    success = false,
                    message = "Perangkat ZRAM tidak tersedia pada kernel ini."
                )
            }

            var memAvailKb = 0L
            var swapUsedKb = 0L
            var curDiskBytes = 0L
            var activeAlgo = "lz4"
            for (line in lines) {
                val p = line.split('|')
                when (p.firstOrNull()) {
                    "MEM" -> memAvailKb = p.getOrNull(1)?.toLongOrNull() ?: 0L
                    "SWAP" -> swapUsedKb = p.getOrNull(2)?.toLongOrNull() ?: 0L
                    "DISK" -> curDiskBytes = p.getOrNull(1)?.toLongOrNull() ?: 0L
                    "ALGO" -> {
                        val raw = p.getOrNull(1).orEmpty()
                        val bracketed = Regex("\\[([^\\]]+)\\]").find(raw)?.groupValues?.getOrNull(1)
                        activeAlgo = (bracketed ?: raw.split(Regex("\\s+")).firstOrNull { it.isNotBlank() } ?: "lz4").trim()
                    }
                }
            }

            val curDiskMb = (curDiskBytes / 1_048_576L).toInt()
            if (curDiskMb <= 0 || curDiskBytes <= 0L) {
                return@withContext ZramFlushResult(
                    success = false,
                    message = "ZRAM saat ini sedang nonaktif (0 MB)."
                )
            }

            val beforeUsedMb = ((swapUsedKb + 512L) / 1024L).toInt()
            if (swapUsedKb <= 0L) {
                return@withContext ZramFlushResult(
                    success = true,
                    usedBeforeMb = 0,
                    usedAfterMb = 0,
                    message = "ZRAM sudah kosong (0 MB terpakai)."
                )
            }

            val safetyHeadroomKb = 524_288L // 512 MB buffer
            if (memAvailKb > 0L && memAvailKb < swapUsedKb + safetyHeadroomKb) {
                val availMb = (memAvailKb / 1024L).toInt()
                return@withContext ZramFlushResult(
                    success = false,
                    usedBeforeMb = beforeUsedMb,
                    usedAfterMb = beforeUsedMb,
                    message = "RAM tersedia (${availMb} MB) belum cukup untuk menarik ${beforeUsedMb} MB isi ZRAM (butuh headroom min 512 MB). Bersihkan RAM terlebih dahulu."
                )
            }

            val safeAlgo = activeAlgo.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "lz4" }
            val rearmCmd = """
                reset_ok=0
                for i in 1 2 3 4 5 6; do
                    if echo 1 > /sys/block/zram0/reset 2>/dev/null; then reset_ok=1; break; fi
                    sleep 0.1 2>/dev/null || usleep 100000 2>/dev/null || sleep 1
                done
                if [ "${'$'}reset_ok" = "1" ]; then
                    if [ -n "$safeAlgo" ] && [ -e /sys/block/zram0/comp_algorithm ]; then
                        if grep -qw "$safeAlgo" /sys/block/zram0/comp_algorithm 2>/dev/null; then
                            echo "$safeAlgo" > /sys/block/zram0/comp_algorithm 2>/dev/null || true
                        fi
                    fi
                    echo "$curDiskBytes" > /sys/block/zram0/disksize 2>/dev/null || true
                    mkswap /dev/block/zram0 >/dev/null 2>&1 || true
                    swapon -p 100 /dev/block/zram0 >/dev/null 2>&1 || swapon /dev/block/zram0 >/dev/null 2>&1 || true
                fi
            """.trimIndent()

            val launchRes = Shell.cmd("""
                rm -f '$FLUSH_CANCEL_PATH' '$FLUSH_PID_PATH' '$FLUSH_STATUS_PATH'
                cat <<'LYNX_EOF' > '$FLUSH_SCRIPT_PATH'
#!/system/bin/sh
echo "RUNNING|${'$'}${'$'}" > '$FLUSH_STATUS_PATH'
if grep -q 'zram0' /proc/swaps 2>/dev/null; then
    swapoff /dev/block/zram0 >/dev/null 2>&1 &
    SPID=${'$'}!
    echo "${'$'}SPID" > '$FLUSH_PID_PATH'
    wait "${'$'}SPID"
    RC=${'$'}?
    rm -f '$FLUSH_PID_PATH'
    if [ -f '$FLUSH_CANCEL_PATH' ]; then
        if ! grep -q 'zram0' /proc/swaps 2>/dev/null; then
            $rearmCmd
        fi
        echo "STOPPED" > '$FLUSH_STATUS_PATH'
        exit 0
    fi
    if [ "${'$'}RC" != "0" ]; then
        echo "ERR|swapoff|${'$'}RC" > '$FLUSH_STATUS_PATH'
        exit 11
    fi
fi
rm -f '$FLUSH_PID_PATH'
if [ -f '$FLUSH_CANCEL_PATH' ]; then
    if ! grep -q 'zram0' /proc/swaps 2>/dev/null; then
        $rearmCmd
    fi
    echo "STOPPED" > '$FLUSH_STATUS_PATH'
    exit 0
fi
echo "FINALIZING" > '$FLUSH_STATUS_PATH'
reset_ok=0
for i in 1 2 3 4 5 6; do
    if echo 1 > /sys/block/zram0/reset 2>/dev/null; then reset_ok=1; break; fi
    sleep 0.1 2>/dev/null || usleep 100000 2>/dev/null || sleep 1
done
[ "${'$'}reset_ok" = "1" ] || { echo "ERR|reset|12" > '$FLUSH_STATUS_PATH'; exit 12; }
if [ -n "$safeAlgo" ] && [ -e /sys/block/zram0/comp_algorithm ]; then
    if grep -qw "$safeAlgo" /sys/block/zram0/comp_algorithm 2>/dev/null; then
        echo "$safeAlgo" > /sys/block/zram0/comp_algorithm 2>/dev/null || true
    fi
fi
echo "$curDiskBytes" > /sys/block/zram0/disksize 2>/dev/null || true
actual_bytes=${'$'}(cat /sys/block/zram0/disksize 2>/dev/null || echo 0)
if [ "${'$'}actual_bytes" = "0" ] || [ -z "${'$'}actual_bytes" ]; then
    echo "ERR|disksize|14" > '$FLUSH_STATUS_PATH'; exit 14
fi
mkswap /dev/block/zram0 >/dev/null 2>&1 || { echo "ERR|mkswap|16" > '$FLUSH_STATUS_PATH'; exit 16; }
swapon -p 100 /dev/block/zram0 >/dev/null 2>&1 || swapon /dev/block/zram0 >/dev/null 2>&1 || { echo "ERR|swapon|17" > '$FLUSH_STATUS_PATH'; exit 17; }
active_a=${'$'}(sed -n 's/.*\[\([^]]*\)\].*/\1/p' /sys/block/zram0/comp_algorithm 2>/dev/null | head -n1)
echo "OK|${'$'}actual_bytes|${'$'}active_a" > '$FLUSH_STATUS_PATH'
LYNX_EOF
                chmod 700 '$FLUSH_SCRIPT_PATH' 2>/dev/null
                if command -v setsid >/dev/null 2>&1; then
                    setsid sh '$FLUSH_SCRIPT_PATH' </dev/null >/dev/null 2>&1 &
                else
                    sh '$FLUSH_SCRIPT_PATH' </dev/null >/dev/null 2>&1 &
                fi
                echo "LAUNCHED"
            """.trimIndent()).exec()

            if (!launchRes.isSuccess || launchRes.out.none { it.trim() == "LAUNCHED" }) {
                return@withContext ZramFlushResult(
                    success = false,
                    usedBeforeMb = beforeUsedMb,
                    usedAfterMb = beforeUsedMb,
                    message = "Gagal memulai proses penarikan ZRAM di latar belakang."
                )
            }

            onProgress?.invoke(
                ZramFlushProgress(
                    fraction = 0f,
                    percent = 0,
                    initialUsedMb = beforeUsedMb,
                    remainingMb = beforeUsedMb,
                    etaSeconds = null,
                    isFinalizing = false,
                    isStopping = false
                )
            )

            val startedAtMs = System.currentTimeMillis()
            var lastSampleMs = startedAtMs
            var lastReclaimedKb = 0L
            var smoothedRateKbPerSec = 0.0
            var finalStatus = ""
            val maxWaitMs = 480_000L

            while (System.currentTimeMillis() - startedAtMs < maxWaitMs) {
                delay(450L)
                val poll = Shell.cmd("""
                    ST=${'$'}(cat '$FLUSH_STATUS_PATH' 2>/dev/null || echo "")
                    echo "ST|${'$'}ST"
                    awk '/zram0/{printf "USED|%d\n", ${'$'}4+0; found=1} END{if(!found) print "USED|0"}' /proc/swaps 2>/dev/null
                    WPID=${'$'}{ST#RUNNING|}
                    if [ "${'$'}ST" != "${'$'}WPID" ] && [ -n "${'$'}WPID" ]; then
                        kill -0 "${'$'}WPID" 2>/dev/null && echo "ALIVE|1" || echo "ALIVE|0"
                    else
                        echo "ALIVE|1"
                    fi
                """.trimIndent()).exec()

                var stLine = ""
                var curUsedKb = swapUsedKb
                var workerAlive = true
                for (line in poll.out) {
                    val t = line.trim()
                    when {
                        t.startsWith("ST|") -> stLine = t.removePrefix("ST|").trim()
                        t.startsWith("USED|") -> curUsedKb = t.removePrefix("USED|").toLongOrNull() ?: curUsedKb
                        t.startsWith("ALIVE|") -> workerAlive = t.removePrefix("ALIVE|") == "1"
                    }
                }

                if (stLine.startsWith("OK|") || stLine == "STOPPED" || stLine.startsWith("ERR|")) {
                    finalStatus = stLine
                    break
                }
                if (stLine.startsWith("RUNNING|") && !workerAlive) {
                    val retrySt = Shell.cmd("cat '$FLUSH_STATUS_PATH' 2>/dev/null || echo ''").exec().out.firstOrNull()?.trim().orEmpty()
                    if (retrySt.startsWith("OK|") || retrySt == "STOPPED" || retrySt.startsWith("ERR|")) {
                        finalStatus = retrySt
                        break
                    }
                    finalStatus = "ERR|aborted|1"
                    break
                }

                val now = System.currentTimeMillis()
                val elapsedMs = (now - startedAtMs).coerceAtLeast(1L)
                val deltaWindowMs = (now - lastSampleMs).coerceAtLeast(1L)
                val reclaimedKb = (swapUsedKb - curUsedKb).coerceIn(0L, swapUsedKb)

                if (reclaimedKb > lastReclaimedKb) {
                    val instRate = ((reclaimedKb - lastReclaimedKb).toDouble() * 1000.0) / deltaWindowMs.toDouble()
                    smoothedRateKbPerSec = if (smoothedRateKbPerSec <= 0.0) {
                        instRate
                    } else {
                        0.35 * instRate + 0.65 * smoothedRateKbPerSec
                    }
                    lastReclaimedKb = reclaimedKb
                    lastSampleMs = now
                } else if (deltaWindowMs >= 4000L && smoothedRateKbPerSec > 0.0) {
                    smoothedRateKbPerSec *= 0.85
                    lastSampleMs = now
                }

                val isFinalizing = stLine == "FINALIZING"
                val isStopping = flushStopRequested.get()
                val fraction = if (isFinalizing) {
                    1f
                } else {
                    (reclaimedKb.toFloat() / swapUsedKb.toFloat()).coerceIn(0f, 0.99f)
                }
                val percent = (fraction * 100f).toInt().coerceIn(0, 100)
                val remainingMb = if (isFinalizing) 0 else ((curUsedKb + 512L) / 1024L).toInt().coerceAtLeast(0)

                val avgRateKbPerSec = (reclaimedKb.toDouble() * 1000.0) / elapsedMs.toDouble()
                val effectiveRate = if (smoothedRateKbPerSec > 0.0) {
                    0.5 * smoothedRateKbPerSec + 0.5 * avgRateKbPerSec
                } else {
                    avgRateKbPerSec
                }

                val etaSeconds = if (!isFinalizing && !isStopping && elapsedMs >= 1500L && reclaimedKb >= 4096L && effectiveRate > 64.0) {
                    ceil(curUsedKb.toDouble() / effectiveRate).toInt().coerceIn(1, 3599)
                } else {
                    null
                }

                onProgress?.invoke(
                    ZramFlushProgress(
                        fraction = fraction,
                        percent = percent,
                        initialUsedMb = beforeUsedMb,
                        remainingMb = remainingMb,
                        etaSeconds = etaSeconds,
                        isFinalizing = isFinalizing,
                        isStopping = isStopping
                    )
                )
            }

            delay(150L)
            val afterProbe = Shell.cmd("awk '/zram0/{print ${'$'}4+0; found=1} END{if(!found) print 0}' /proc/swaps 2>/dev/null").exec()
            val afterUsedKb = afterProbe.out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            val afterUsedMb = ((afterUsedKb + 512L) / 1024L).toInt()
            val reclaimedMb = (beforeUsedMb - afterUsedMb).coerceAtLeast(0)

            Shell.cmd("rm -f '$FLUSH_SCRIPT_PATH' '$FLUSH_STATUS_PATH' '$FLUSH_PID_PATH' '$FLUSH_CANCEL_PATH' 2>/dev/null").exec()

            return@withContext when {
                finalStatus == "STOPPED" -> {
                    ZramFlushResult(
                        success = true,
                        usedBeforeMb = beforeUsedMb,
                        usedAfterMb = afterUsedMb,
                        stopped = true,
                        message = if (reclaimedMb > 0) {
                            "Penarikan ZRAM dihentikan. $reclaimedMb MB berhasil ditarik ke RAM, tersisa $afterUsedMb MB di ZRAM."
                        } else {
                            "Penarikan ZRAM dihentikan ($afterUsedMb MB masih di ZRAM)."
                        }
                    )
                }
                finalStatus.startsWith("OK|") -> {
                    val parts = finalStatus.split('|')
                    val actualBytes = parts.getOrNull(1)?.toLongOrNull() ?: curDiskBytes
                    val verifiedMb = (actualBytes / 1_048_576L).toInt()
                    val verifiedAlgo = parts.getOrNull(2).orEmpty().ifBlank { safeAlgo }
                    LynxRepository.writeStateKey("memory.zram_size_mb", verifiedMb.toString(), "val")
                    if (verifiedAlgo.isNotEmpty()) {
                        LynxRepository.writeStateKey("memory.comp_algorithm", verifiedAlgo, "str")
                    }
                    val msg = if (reclaimedMb > 0) {
                        "Berhasil menarik $reclaimedMb MB isi ZRAM ke RAM fisik ($beforeUsedMb -> $afterUsedMb MB)."
                    } else {
                        "Siklus reclaim ZRAM selesai ($afterUsedMb MB aktif)."
                    }
                    ZramFlushResult(
                        success = true,
                        usedBeforeMb = beforeUsedMb,
                        usedAfterMb = afterUsedMb,
                        message = msg
                    )
                }
                finalStatus.startsWith("ERR|") -> {
                    val errKind = finalStatus.split('|').getOrNull(1).orEmpty()
                    val errMsg = when (errKind) {
                        "swapoff" -> "swapoff gagal memindahkan halaman ZRAM kembali ke RAM (memori sedang sibuk)."
                        "reset" -> "Kernel masih mengunci perangkat ZRAM (/sys/block/zram0/reset sibuk)."
                        "disksize" -> "Kernel gagal menetapkan ulang ukuran ZRAM."
                        "mkswap" -> "Format swap (mkswap /dev/block/zram0) gagal."
                        "swapon" -> "Aktivasi ulang swap (swapon /dev/block/zram0) ditolak kernel."
                        else -> "Proses penarikan ZRAM terhenti tak terduga."
                    }
                    ZramFlushResult(
                        success = false,
                        usedBeforeMb = beforeUsedMb,
                        usedAfterMb = afterUsedMb,
                        message = errMsg
                    )
                }
                else -> {
                    ZramFlushResult(
                        success = false,
                        usedBeforeMb = beforeUsedMb,
                        usedAfterMb = afterUsedMb,
                        message = "Waktu tunggu penarikan ZRAM habis. Tersisa $afterUsedMb MB di ZRAM."
                    )
                }
            }
        } catch (_: Exception) {
            ZramFlushResult(
                success = false,
                message = "Gagal menjalankan reclaim ZRAM. Pastikan akses root aktif."
            )
        } finally {
            flushStopRequested.set(false)
        }
    }

    suspend fun stopFlushZramToRam(): Boolean = withContext(Dispatchers.IO) {
        try {
            flushStopRequested.set(true)
            val res = Shell.cmd("""
                touch '$FLUSH_CANCEL_PATH'
                SPID=${'$'}(cat '$FLUSH_PID_PATH' 2>/dev/null || echo "")
                if [ -n "${'$'}SPID" ]; then
                    kill -TERM "${'$'}SPID" 2>/dev/null || true
                    sleep 0.2 2>/dev/null || usleep 200000 2>/dev/null || sleep 1
                    if kill -0 "${'$'}SPID" 2>/dev/null; then
                        kill -KILL "${'$'}SPID" 2>/dev/null || true
                    fi
                fi
                echo "OK"
            """.trimIndent()).exec()
            res.isSuccess && res.out.any { it.trim() == "OK" }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun dropCaches(): Boolean = withContext(Dispatchers.IO) {
        try {
            val cmd = """
                [ -w /proc/sys/vm/drop_caches ] || exit 1
                # Guard against blocking dentry/inode slab reclaim stalls during active gaming or heavy I/O
                cur_mode=${'$'}(cat /data/adb/lynx/active_profile 2>/dev/null | tr -d '[:space:]')
                if command -v timeout >/dev/null 2>&1; then
                    timeout 5 sync || exit 1
                else
                    sync || exit 1
                fi
                drop_lvl=1
                case "${'$'}cur_mode" in
                    performance|extreme|gaming) drop_lvl=1 ;;
                    *) drop_lvl=3 ;;
                esac
                echo "${'$'}drop_lvl" > /proc/sys/vm/drop_caches || exit 1
                if [ -w /proc/sys/vm/compact_memory ]; then echo 1 > /proc/sys/vm/compact_memory || exit 1; fi
                if [ -w /sys/block/zram0/compact ]; then echo 1 > /sys/block/zram0/compact || exit 1; fi
                echo ok
            """.trimIndent()
            val res = Shell.cmd(cmd).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    @Volatile
    private var cachedVmConfig: VirtualMemoryAdvancedConfig? = null

    private fun readVmInt(path: String, default: Int): Int {
        return try {
            val file = java.io.File(path)
            if (file.exists() && file.canRead()) {
                file.readText().trim().toIntOrNull() ?: default
            } else {
                Shell.cmd("cat $path 2>/dev/null").exec().out.firstOrNull()?.trim()?.toIntOrNull() ?: default
            }
        } catch (_: Exception) {
            default
        }
    }

    private fun writeSysctlInt(path: String, value: Int): Int? {
        return try {
            val res = Shell.cmd("[ -e '$path' ] && echo $value > '$path' 2>/dev/null && cat '$path' 2>/dev/null").exec()
            val actual = res.out.firstOrNull()?.trim()?.toIntOrNull()
            if (res.isSuccess && actual == value) actual else null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMglruEnabled(raw: String): Boolean {
        val clean = raw.trim().lowercase()
        if (clean.isBlank() || clean == "n" || clean == "0" || clean == "false") return false
        if (clean == "y" || clean == "true") return true
        val num = if (clean.startsWith("0x")) {
            clean.removePrefix("0x").toIntOrNull(16)
        } else {
            clean.toIntOrNull()
        }
        return num != null && num != 0
    }

    suspend fun readDirtyRatio(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.dirtyRatio ?: readVmInt("/proc/sys/vm/dirty_ratio", 20)
    }

    suspend fun setDirtyRatio(ratio: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = ratio.coerceIn(1, 95)
        val actual = writeSysctlInt("/proc/sys/vm/dirty_ratio", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(dirtyRatio = actual, activePreset = "custom")
        true
    }

    suspend fun readVfsCachePressure(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.vfsCachePressure ?: readVmInt("/proc/sys/vm/vfs_cache_pressure", 100)
    }

    suspend fun setVfsCachePressure(pressure: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = pressure.coerceIn(1, 500)
        val actual = writeSysctlInt("/proc/sys/vm/vfs_cache_pressure", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(vfsCachePressure = actual, activePreset = "custom")
        true
    }

    suspend fun readDirtyBackgroundRatio(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.dirtyBackgroundRatio ?: readVmInt("/proc/sys/vm/dirty_background_ratio", 5)
    }

    suspend fun setDirtyBackgroundRatio(ratio: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = ratio.coerceIn(1, 80)
        val actual = writeSysctlInt("/proc/sys/vm/dirty_background_ratio", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(dirtyBackgroundRatio = actual, activePreset = "custom")
        true
    }

    suspend fun readDirtyExpireCentisecs(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.dirtyExpireCentisecs ?: readVmInt("/proc/sys/vm/dirty_expire_centisecs", 3000)
    }

    suspend fun setDirtyExpireCentisecs(cs: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = cs.coerceIn(100, 60000)
        val actual = writeSysctlInt("/proc/sys/vm/dirty_expire_centisecs", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(dirtyExpireCentisecs = actual, activePreset = "custom")
        true
    }

    suspend fun readDirtyWritebackCentisecs(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.dirtyWritebackCentisecs ?: readVmInt("/proc/sys/vm/dirty_writeback_centisecs", 500)
    }

    suspend fun setDirtyWritebackCentisecs(cs: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = cs.coerceIn(100, 30000)
        val actual = writeSysctlInt("/proc/sys/vm/dirty_writeback_centisecs", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(dirtyWritebackCentisecs = actual, activePreset = "custom")
        true
    }

    suspend fun readVmStatInterval(): Int = withContext(Dispatchers.IO) {
        cachedVmConfig?.statInterval ?: readVmInt("/proc/sys/vm/stat_interval", 1)
    }

    suspend fun setVmStatInterval(interval: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = interval.coerceIn(1, 60)
        val actual = writeSysctlInt("/proc/sys/vm/stat_interval", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(statInterval = actual, activePreset = "custom")
        true
    }

    suspend fun setMglruEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val cmd = if (enabled) {
                """
                p=/sys/kernel/mm/lru_gen/enabled
                [ -e "${'$'}p" ] || exit 1
                (echo 7 > "${'$'}p" 2>/dev/null || echo 3 > "${'$'}p" 2>/dev/null || echo y > "${'$'}p" 2>/dev/null || echo 1 > "${'$'}p" 2>/dev/null) && cat "${'$'}p" 2>/dev/null
                """.trimIndent()
            } else {
                """
                p=/sys/kernel/mm/lru_gen/enabled
                [ -e "${'$'}p" ] || exit 1
                (echo n > "${'$'}p" 2>/dev/null || echo 0 > "${'$'}p" 2>/dev/null) && cat "${'$'}p" 2>/dev/null
                """.trimIndent()
            }
            val res = Shell.cmd(cmd).exec()
            val raw = res.out.firstOrNull()?.trim().orEmpty()
            if (!res.isSuccess || raw.isBlank()) return@withContext false
            val actualEnabled = parseMglruEnabled(raw)
            if (actualEnabled != enabled) return@withContext false
            cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(mglruEnabled = actualEnabled)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun setMglruMinTtlMs(ttlMs: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = ttlMs.coerceIn(0, 5000)
        val actual = writeSysctlInt("/sys/kernel/mm/lru_gen/min_ttl_ms", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(mglruMinTtlMs = actual, activePreset = "custom")
        true
    }

    suspend fun setPageCluster(cluster: Int): Boolean = withContext(Dispatchers.IO) {
        val safe = cluster.coerceIn(0, 8)
        val actual = writeSysctlInt("/proc/sys/vm/page-cluster", safe) ?: return@withContext false
        cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(pageCluster = actual, activePreset = "custom")
        true
    }

    suspend fun setSwappinessUnified(value: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val res = Shell.cmd("""
                max_s=100
                kver=${'$'}(uname -r 2>/dev/null)
                kmaj=${'$'}(echo "${'$'}kver" | cut -d. -f1)
                kmin=${'$'}(echo "${'$'}kver" | cut -d. -f2 | tr -dc '0-9')
                [ -f /sys/kernel/mm/lru_gen/enabled ] && max_s=200
                [ "${'$'}kmaj" -gt 5 ] 2>/dev/null && max_s=200
                [ "${'$'}kmaj" -eq 5 ] && [ "${'$'}kmin" -ge 8 ] 2>/dev/null && max_s=200
                target=$value
                [ "${'$'}target" -lt 0 ] && target=0
                [ "${'$'}target" -gt "${'$'}max_s" ] && target=${'$'}max_s
                echo "${'$'}target" > /proc/sys/vm/swappiness 2>/dev/null || exit 1
                direct=$((target / 2))
                [ "${'$'}target" -gt 0 ] && [ "${'$'}target" -le 20 ] && direct=5
                [ -w /proc/sys/vm/direct_swappiness ] && echo "${'$'}direct" > /proc/sys/vm/direct_swappiness 2>/dev/null
                for mc in /dev/memcg/apps/memory.swappiness /dev/memcg/memory.swappiness /sys/fs/cgroup/memory/apps/memory.swappiness /sys/fs/cgroup/memory/memory.swappiness; do
                    [ -w "${'$'}mc" ] && echo "${'$'}target" > "${'$'}mc" 2>/dev/null
                done
                actual=${'$'}(cat /proc/sys/vm/swappiness 2>/dev/null)
                [ "${'$'}actual" = "${'$'}target" ] && echo "OK|${'$'}actual" || exit 2
            """.trimIndent()).exec()
            val okLine = res.out.firstOrNull { it.trim().startsWith("OK|") }?.trim()
            val actual = okLine?.removePrefix("OK|")?.toIntOrNull()
            if (res.isSuccess && actual != null) {
                cachedVmConfig = (cachedVmConfig ?: VirtualMemoryAdvancedConfig()).copy(swappiness = actual)
                true
            } else false
        } catch (_: Exception) { false }
    }

    suspend fun readVirtualMemoryAdvancedConfig(forceRefresh: Boolean = false): VirtualMemoryAdvancedConfig = withContext(Dispatchers.IO) {
        val cached = cachedVmConfig
        if (!forceRefresh && cached != null) {
            return@withContext cached
        }
        try {
            val probe = Shell.cmd("""
                sw=${'$'}(cat /proc/sys/vm/swappiness 2>/dev/null)
                dr=${'$'}(cat /proc/sys/vm/dirty_ratio 2>/dev/null)
                db=${'$'}(cat /proc/sys/vm/dirty_background_ratio 2>/dev/null)
                vf=${'$'}(cat /proc/sys/vm/vfs_cache_pressure 2>/dev/null)
                ex=${'$'}(cat /proc/sys/vm/dirty_expire_centisecs 2>/dev/null)
                wb=${'$'}(cat /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null)
                st=${'$'}(cat /proc/sys/vm/stat_interval 2>/dev/null)
                mglru=0
                ttl=0
                mglru_en=""
                mglru_w=0
                if [ -e /sys/kernel/mm/lru_gen/enabled ]; then
                    mglru=1
                    mglru_en=${'$'}(cat /sys/kernel/mm/lru_gen/enabled 2>/dev/null)
                    [ -w /sys/kernel/mm/lru_gen/enabled ] && mglru_w=1
                fi
                if [ -e /sys/kernel/mm/lru_gen/min_ttl_ms ]; then
                    mglru=1
                    ttl=${'$'}(cat /sys/kernel/mm/lru_gen/min_ttl_ms 2>/dev/null)
                fi
                pc=-1
                [ -r /proc/sys/vm/page-cluster ] && pc=${'$'}(cat /proc/sys/vm/page-cluster 2>/dev/null)
                max_s=100
                [ "${'$'}mglru" = "1" ] && max_s=200
                kver=${'$'}(uname -r 2>/dev/null)
                kmaj=${'$'}(echo "${'$'}kver" | cut -d. -f1)
                kmin=${'$'}(echo "${'$'}kver" | cut -d. -f2 | tr -dc '0-9')
                [ "${'$'}kmaj" -gt 5 ] 2>/dev/null && max_s=200
                [ "${'$'}kmaj" -eq 5 ] && [ "${'$'}kmin" -ge 8 ] 2>/dev/null && max_s=200
                echo "${'$'}sw|${'$'}dr|${'$'}db|${'$'}vf|${'$'}ex|${'$'}wb|${'$'}st|${'$'}mglru|${'$'}ttl|${'$'}pc|${'$'}max_s|${'$'}mglru_en|${'$'}mglru_w"
            """.trimIndent()).exec()
            val p = probe.out.firstOrNull()?.trim()?.split("|") ?: emptyList()

            val swappiness = p.getOrNull(0)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/swappiness", 60)
            val dirtyRatio = p.getOrNull(1)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/dirty_ratio", 20)
            val dirtyBackground = p.getOrNull(2)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/dirty_background_ratio", 5)
            val vfsPressure = p.getOrNull(3)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/vfs_cache_pressure", 100)
            val expire = p.getOrNull(4)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/dirty_expire_centisecs", 3000)
            val writeback = p.getOrNull(5)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/dirty_writeback_centisecs", 500)
            val stat = p.getOrNull(6)?.trim()?.toIntOrNull() ?: readVmInt("/proc/sys/vm/stat_interval", 1)
            val mglruSupported = p.getOrNull(7)?.trim() == "1"
            val mglruTtl = p.getOrNull(8)?.trim()?.toIntOrNull() ?: 0
            val pageCluster = p.getOrNull(9)?.trim()?.toIntOrNull() ?: -1
            val swappinessMax = p.getOrNull(10)?.trim()?.toIntOrNull()?.coerceIn(100, 200) ?: 100
            val mglruEnabledRaw = p.getOrNull(11)?.trim().orEmpty()
            val mglruEnabled = if (mglruEnabledRaw.isNotEmpty()) parseMglruEnabled(mglruEnabledRaw) else mglruSupported
            val mglruWritable = p.getOrNull(12)?.trim() == "1"

            val preset = when {
                (dirtyRatio == 10 && dirtyBackground == 5 && (vfsPressure == 50 || vfsPressure == 150)) ||
                    (dirtyRatio == 20 && dirtyBackground == 10 && vfsPressure == 60) -> "gaming"
                dirtyRatio == 30 && dirtyBackground == 15 && vfsPressure == 80 -> "battery"
                dirtyRatio == 20 && dirtyBackground == 5 && vfsPressure == 100 -> "balanced"
                else -> "custom"
            }

            val cfg = VirtualMemoryAdvancedConfig(
                swappiness = swappiness,
                swappinessMax = swappinessMax,
                dirtyRatio = dirtyRatio,
                dirtyBackgroundRatio = dirtyBackground,
                vfsCachePressure = vfsPressure,
                dirtyExpireCentisecs = expire,
                dirtyWritebackCentisecs = writeback,
                statInterval = stat,
                mglruSupported = mglruSupported,
                mglruEnabled = mglruEnabled,
                mglruWritable = mglruWritable,
                mglruMinTtlMs = mglruTtl,
                pageCluster = pageCluster,
                activePreset = preset
            )
            cachedVmConfig = cfg
            cfg
        } catch (_: Exception) {
            VirtualMemoryAdvancedConfig()
        }
    }

    suspend fun applyVmPreset(preset: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val lynxdPath = LynxRepository.getLynxdPath()
            if (LynxRepository.isLynxdAvailable()) {
                val res = Shell.cmd("${ShellEscape.quote(lynxdPath)} memory vm-preset ${ShellEscape.quote(preset.lowercase())} 2>/dev/null").exec()
                if (res.isSuccess) {
                    cachedVmConfig = null
                    return@withContext true
                }
            }
            val ok = when (preset.lowercase()) {
                "gaming" -> {
                    Shell.cmd("""
                        is_emmc=0
                        for blk in /sys/block/mmcblk*; do
                            [ -f "${'$'}blk/device/ext_csd" ] && is_emmc=1
                            [ "${'$'}(cat ${'$'}blk/device/type 2>/dev/null)" = "MMC" ] && is_emmc=1
                        done
                        if [ "${'$'}is_emmc" = "1" ]; then
                            echo 10 > /proc/sys/vm/dirty_ratio 2>/dev/null
                            echo 5 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                            echo 50 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                            echo 400 > /proc/sys/vm/dirty_expire_centisecs 2>/dev/null
                            echo 150 > /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null
                        else
                            echo 20 > /proc/sys/vm/dirty_ratio 2>/dev/null
                            echo 10 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                            echo 60 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                            echo 500 > /proc/sys/vm/dirty_expire_centisecs 2>/dev/null
                            echo 200 > /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null
                        fi
                        echo 1 > /proc/sys/vm/stat_interval 2>/dev/null
                        echo ok
                    """.trimIndent()).exec().out.firstOrNull()?.trim() == "ok"
                }
                "battery" -> {
                    Shell.cmd("""
                        echo 30 > /proc/sys/vm/dirty_ratio 2>/dev/null
                        echo 15 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                        echo 80 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                        echo 4500 > /proc/sys/vm/dirty_expire_centisecs 2>/dev/null
                        echo 1000 > /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null
                        echo 10 > /proc/sys/vm/stat_interval 2>/dev/null
                        echo ok
                    """.trimIndent()).exec().out.firstOrNull()?.trim() == "ok"
                }
                "balanced" -> {
                    Shell.cmd("""
                        echo 20 > /proc/sys/vm/dirty_ratio 2>/dev/null
                        echo 5 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                        echo 100 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                        echo 3000 > /proc/sys/vm/dirty_expire_centisecs 2>/dev/null
                        echo 500 > /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null
                        echo 1 > /proc/sys/vm/stat_interval 2>/dev/null
                        echo ok
                    """.trimIndent()).exec().out.firstOrNull()?.trim() == "ok"
                }
                else -> false
            }
            if (ok) cachedVmConfig = null
            ok
        } catch (_: Exception) { false }
    }


}
