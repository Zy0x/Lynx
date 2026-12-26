package com.noir.lynx.service

import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Intelligent Memory & Storage I/O Protection Shield (RAM Guard).
 *
 * Prevents Linux kernel kswapd0 / kshrinkd0 from entering runaway death loops
 * and eliminates storage I/O thrashing on devices with <= 4GB RAM.
 */
object LynxMemoryShield {

    private const val TAG = "LynxMemoryShield"
    private const val CRITICAL_MEM_KB = 150_000L // 150 MB
    @Volatile
    private var lastTrimTime = 0L

    /**
     * Applies optimal Linux Virtual Memory (VM) and storage queue parameters
     * to eliminate allocstall freezes and runaway ZRAM swapping.
     */
    suspend fun applyOptimalVmParameters() = withContext(Dispatchers.IO) {
        try {
            val lynxdPath = com.noir.lynx.data.LynxRepository.getLynxdPath()
            if (com.noir.lynx.data.LynxRepository.isLynxdAvailable()) {
                val res = Shell.cmd("'$lynxdPath' memory apply 2>/dev/null").exec()
                if (res.isSuccess) {
                    Log.i(TAG, "Applied memory and VM optimizations natively via lynxd.")
                    return@withContext
                }
                Log.w(TAG, "lynxd memory apply failed (code=${res.code}); falling back to shell.")
            }

            val script = """
                # 1. Dynamic Virtual Memory (VM) tuning with eMMC 5.1 Flash Protection
                is_emmc=0
                for blk in /sys/block/mmcblk*; do
                    [ -f "${'$'}blk/device/ext_csd" ] && is_emmc=1
                    [ "$(cat ${'$'}blk/device/type 2>/dev/null)" = "MMC" ] && is_emmc=1
                done

                ram_mb=$(awk '/^MemTotal:/ {printf "%d", ${'$'}2/1024}' /proc/meminfo 2>/dev/null)
                [ -z "${'$'}ram_mb" ] || [ "${'$'}ram_mb" -le 0 ] 2>/dev/null && ram_mb=4096
                mfk_kb=$(( (ram_mb * 32 / 10 + 2048) / 4096 * 4096 ))
                [ "${'$'}mfk_kb" -lt 16384 ] && mfk_kb=16384
                [ "${'$'}mfk_kb" -gt 32768 ] && mfk_kb=32768

                if [ "${'$'}is_emmc" = "1" ]; then
                    echo 40 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                    echo 10 > /proc/sys/vm/dirty_ratio 2>/dev/null
                    echo 5 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                    echo 200 > /proc/sys/vm/dirty_expire_centisecs 2>/dev/null
                    echo 100 > /proc/sys/vm/dirty_writeback_centisecs 2>/dev/null
                else
                    if [ "${'$'}ram_mb" -le 4500 ]; then
                        echo 75 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                    else
                        echo 50 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
                    fi
                    echo 16 > /proc/sys/vm/dirty_ratio 2>/dev/null
                    echo 8 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
                fi

                [ -e /proc/sys/vm/watermark_boost_factor ] && echo 0 > /proc/sys/vm/watermark_boost_factor 2>/dev/null

                if [ "${'$'}ram_mb" -le 4500 ]; then
                    echo 60 > /proc/sys/vm/swappiness 2>/dev/null
                    echo "${'$'}mfk_kb" > /proc/sys/vm/min_free_kbytes 2>/dev/null
                    echo 12288 > /proc/sys/vm/extra_free_kbytes 2>/dev/null
                    echo 30 > /proc/sys/vm/watermark_scale_factor 2>/dev/null
                else
                    echo 40 > /proc/sys/vm/swappiness 2>/dev/null
                    efk_kb=$(( (mfk_kb * 2 / 3 + 2048) / 4096 * 4096 ))
                    [ "${'$'}efk_kb" -lt 12288 ] && efk_kb=12288
                    permille=45
                    [ -e /sys/kernel/mm/lru_gen/enabled ] || permille=35
                    step_mb=$(( (ram_mb * permille + 5000) / 10000 ))
                    [ "${'$'}step_mb" -lt 20 ] && step_mb=20
                    [ "${'$'}step_mb" -gt 44 ] && step_mb=44
                    [ ! -e /proc/sys/vm/extra_free_kbytes ] && step_mb=$(( step_mb + efk_kb / 2048 ))
                    wsf=$(( (step_mb * 10000 + ram_mb / 2) / ram_mb ))
                    [ "${'$'}wsf" -gt 85 ] && wsf=85
                    echo "${'$'}mfk_kb" > /proc/sys/vm/min_free_kbytes 2>/dev/null
                    [ -e /proc/sys/vm/extra_free_kbytes ] && echo "${'$'}efk_kb" > /proc/sys/vm/extra_free_kbytes 2>/dev/null
                    echo "${'$'}wsf" > /proc/sys/vm/watermark_scale_factor 2>/dev/null
                fi
                echo 850 > /proc/sys/vm/extfrag_threshold 2>/dev/null
                # Enable full MGLRU feature bits (0x0007 = LRU gen + mm_walk + nonleaf_young) when supported
                if [ -e /sys/kernel/mm/lru_gen/enabled ]; then
                    (echo 7 > /sys/kernel/mm/lru_gen/enabled 2>/dev/null || echo 3 > /sys/kernel/mm/lru_gen/enabled 2>/dev/null || echo y > /sys/kernel/mm/lru_gen/enabled 2>/dev/null || echo 1 > /sys/kernel/mm/lru_gen/enabled 2>/dev/null)
                fi
                # Eliminate swap read-ahead amplification when ZRAM is active (string check avoids 32-bit mksh overflow on >=4GB ZRAM)
                zram_sz=0
                [ -r /sys/block/zram0/disksize ] && read -r zram_sz < /sys/block/zram0/disksize 2>/dev/null
                zram_active=0
                case "${'$'}zram_sz" in ''|0|*[!0-9]*) ;; *) zram_active=1 ;; esac
                if [ "${'$'}zram_active" = "1" ]; then
                    [ -e /proc/sys/vm/page-cluster ] && echo 0 > /proc/sys/vm/page-cluster 2>/dev/null
                    [ -e /sys/block/zram0/queue/read_ahead_kb ] && echo 0 > /sys/block/zram0/queue/read_ahead_kb 2>/dev/null
                    [ -e /sys/class/block/zram0/bdi/read_ahead_kb ] && echo 0 > /sys/class/block/zram0/bdi/read_ahead_kb 2>/dev/null
                fi

                # 2. Dynamic Block Device Queue Tuning (Strict Separation: eMMC vs MicroSD vs UFS)
                for blk in /sys/block/*; do
                    [ -d "${'$'}blk/queue" ] || continue
                    [ "$(cat ${'$'}blk/ro 2>/dev/null)" = "1" ] && continue

                    # Identify media type dynamically
                    b_type="unknown"
                    if [ -f "${'$'}blk/device/type" ]; then
                        t=${'$'}(cat "${'$'}blk/device/type" 2>/dev/null | tr '[:lower:]' '[:upper:]')
                        [ "${'$'}t" = "MMC" ] && b_type="emmc"
                        [ "${'$'}t" = "SD" ] || [ "${'$'}t" = "SDCOMBO" ] && b_type="sd"
                    fi
                    if [ "${'$'}b_type" = "unknown" ]; then
                        [ -f "${'$'}blk/device/ext_csd" ] && b_type="emmc"
                        [ -f "${'$'}blk/device/scr" ] && b_type="sd"
                    fi
                    if [ "${'$'}b_type" = "unknown" ]; then
                        blk_real=${'$'}(readlink -f "${'$'}blk" 2>/dev/null)
                        case "${'$'}blk_real" in
                            *ufshc*) b_type="ufs" ;;
                        esac
                    fi

                    case "${'$'}b_type" in
                        "emmc")
                            # eMMC 5.1: Bound read-ahead=128KB, nr_requests=64, rq_affinity=1, wbt=30ms
                            echo 128 > "${'$'}blk/queue/read_ahead_kb" 2>/dev/null
                            echo 64 > "${'$'}blk/queue/nr_requests" 2>/dev/null
                            echo 1 > "${'$'}blk/queue/rq_affinity" 2>/dev/null
                            echo 30000 > "${'$'}blk/queue/wbt_lat_usec" 2>/dev/null
                            ;;
                        "sd")
                            # External MicroSD: Sequential read-ahead 256KB
                            echo 256 > "${'$'}blk/queue/read_ahead_kb" 2>/dev/null
                            echo 128 > "${'$'}blk/queue/nr_requests" 2>/dev/null
                            ;;
                        "ufs")
                            # UFS: Direct Queue 512KB
                            echo 512 > "${'$'}blk/queue/read_ahead_kb" 2>/dev/null
                            echo 128 > "${'$'}blk/queue/nr_requests" 2>/dev/null
                            ;;
                    esac
                done
            """.trimIndent()

            Shell.cmd(script).exec()
            Log.i(TAG, "Applied optimal VM and eMMC block queue parameters via shell fallback.")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply VM parameters: ${e.message}")
        }
    }

    /**
     * Checks available memory and performs non-blocking ZRAM compaction (and cache drop only on
     * high-RAM non-eMMC systems) if MemAvailable drops below a dynamic RAM-proportional threshold.
     */
    suspend fun checkAndProtectMemory() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastTrimTime < 120_000L) return@withContext // 120s cooldown

        val (memTotalKb, memAvailKb) = readMemInfoKb()
        val dynamicThresholdKb = if (memTotalKb > 0) {
            (memTotalKb / 16).coerceIn(120_000L, 260_000L)
        } else {
            CRITICAL_MEM_KB
        }
        if (memAvailKb in 1..dynamicThresholdKb) {
            lastTrimTime = now
            Log.w(TAG, "Low RAM threshold detected (${memAvailKb / 1024} MB available). Triggering non-blocking memory relief.")
            val activeProfile = com.noir.lynx.data.LynxRepository.lastActiveProfile?.lowercase().orEmpty()
            val isGaming = !LynxAppAutomationService.activeGamePackage.isNullOrBlank() ||
                activeProfile == "performance" || activeProfile == "extreme" || activeProfile == "gaming"
            try {
                if (isGaming) {
                    Log.i(TAG, "Active gaming session detected; skipping aggressive drop_caches/compact_memory.")
                    Shell.cmd(
                        "[ -f /sys/block/zram0/compact ] && echo 1 > /sys/block/zram0/compact 2>/dev/null"
                    ).submit()
                } else {
                    Shell.cmd(
                        "[ -f /sys/block/zram0/compact ] && echo 1 > /sys/block/zram0/compact 2>/dev/null",
                        "ram_mb=\$(awk '/^MemTotal:/ {printf \"%d\", \$2/1024}' /proc/meminfo 2>/dev/null); " +
                            "is_emmc=0; for blk in /sys/block/mmcblk*; do " +
                            "[ -f \"\$blk/device/ext_csd\" ] && is_emmc=1; " +
                            "[ \"\$(cat \"\$blk/device/type\" 2>/dev/null | tr '[:lower:]' '[:upper:]')\" = \"MMC\" ] && is_emmc=1; " +
                            "done; " +
                            "if [ \"\$is_emmc\" = \"0\" ] && [ \"\$ram_mb\" -gt 4500 ] 2>/dev/null; then " +
                            "echo 2 > /proc/sys/vm/drop_caches 2>/dev/null; echo 1 > /proc/sys/vm/compact_memory 2>/dev/null; fi"
                    ).submit()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error executing proactive memory relief: ${e.message}")
            }
        }
    }

    private fun readMemInfoKb(): Pair<Long, Long> {
        return try {
            val file = File("/proc/meminfo")
            if (!file.exists()) return -1L to -1L
            var total = -1L
            var avail = -1L
            for (line in file.readLines()) {
                if (line.startsWith("MemTotal:")) {
                    total = line.split("\\s+".toRegex()).getOrNull(1)?.toLongOrNull() ?: -1L
                } else if (line.startsWith("MemAvailable:")) {
                    avail = line.split("\\s+".toRegex()).getOrNull(1)?.toLongOrNull() ?: -1L
                }
                if (total > 0 && avail > 0) break
            }
            total to avail
        } catch (_: Exception) {
            -1L to -1L
        }
    }
}
