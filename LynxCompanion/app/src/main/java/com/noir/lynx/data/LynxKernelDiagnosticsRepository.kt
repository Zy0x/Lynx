package com.noir.lynx.data

import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Kernel log export, environment summary, and emergency return-to-stock operations. */
object LynxKernelDiagnosticsRepository {

    private data class MemInfoSnapshot(
        val memAvailableKb: Long = -1L,
        val memTotalKb: Long = -1L,
        val swapFreeKb: Long = -1L,
        val swapTotalKb: Long = -1L
    )

    private fun readMemInfoSnapshot(): MemInfoSnapshot {
        val raw = runCatching { File("/proc/meminfo").readText() }
            .getOrElse {
                runCatching { Shell.cmd("cat /proc/meminfo 2>/dev/null").exec().out.joinToString("\n") }
                    .getOrDefault("")
            }
        var avail = -1L
        var total = -1L
        var swapFree = -1L
        var swapTotal = -1L
        val numRegex = Regex("""(\d+)""")
        raw.lineSequence().forEach { line ->
            when {
                line.startsWith("MemAvailable:") -> avail = numRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                line.startsWith("MemTotal:") -> total = numRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                line.startsWith("SwapFree:") -> swapFree = numRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                line.startsWith("SwapTotal:") -> swapTotal = numRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
            }
        }
        return MemInfoSnapshot(avail, total, swapFree, swapTotal)
    }

    private fun formatRamDelta(beforeKb: Long, afterKb: Long): String {
        if (beforeKb < 0L || afterKb < 0L) return ""
        val beforeMb = beforeKb / 1024.0
        val afterMb = afterKb / 1024.0
        val deltaMb = ((afterKb - beforeKb) / 1024.0)
        val sign = if (deltaMb >= 0.0) "+" else ""
        return if (afterMb >= 1024.0 || beforeMb >= 1024.0) {
            String.format(
                Locale.US,
                "RAM bebas: %.2f → %.2f GB (%s%.0f MB)",
                beforeMb / 1024.0,
                afterMb / 1024.0,
                sign,
                deltaMb
            )
        } else {
            String.format(Locale.US, "RAM bebas: %.0f → %.0f MB (%s%.0f MB)", beforeMb, afterMb, sign, deltaMb)
        }
    }

    private fun isValidPidList(raw: String): Boolean =
        raw.trim().isNotEmpty() && raw.trim().split(Regex("\\s+")).all { tok -> tok.matches(Regex("^\\d+$")) }

    suspend fun readKernelSummary(): KernelEnvironmentSummary = withContext(Dispatchers.IO) {
        try {
            val procVersion = runCatching { File("/proc/version").readText().trim() }
                .getOrElse { Shell.cmd("cat /proc/version 2>/dev/null").exec().out.joinToString(" ").trim() }

            val kernelRel = System.getProperty("os.version")?.ifBlank { null }
                ?: runCatching { File("/proc/sys/kernel/osrelease").readText().trim() }.getOrDefault("")

            val arch = System.getProperty("os.arch") ?: "aarch64"

            val compiler = when {
                procVersion.contains("clang", ignoreCase = true) -> {
                    val clangPart = procVersion.substringAfter("clang version", "").trim().takeWhile { it != ' ' && it != '(' }
                    if (clangPart.isNotBlank()) "Clang $clangPart" else "Clang (LLVM)"
                }
                procVersion.contains("gcc", ignoreCase = true) -> {
                    val gccPart = procVersion.substringAfter("gcc version", "").trim().takeWhile { it != ' ' && it != '(' }
                    if (gccPart.isNotBlank()) "GCC $gccPart" else "GCC"
                }
                else -> "Linux Toolchain"
            }

            val uptimeSeconds = runCatching {
                val upStr = File("/proc/uptime").readText().trim().split(" ").firstOrNull() ?: "0"
                upStr.toDoubleOrNull()?.toLong() ?: 0L
            }.getOrDefault(0L)

            val uptimeFormatted = when {
                uptimeSeconds >= 86400L -> {
                    val days = uptimeSeconds / 86400L
                    val hours = (uptimeSeconds % 86400L) / 3600L
                    val mins = (uptimeSeconds % 3600L) / 60L
                    "$days hari $hours jam $mins mnt"
                }
                uptimeSeconds >= 3600L -> {
                    val hours = uptimeSeconds / 3600L
                    val mins = (uptimeSeconds % 3600L) / 60L
                    "$hours jam $mins menit"
                }
                else -> {
                    val mins = uptimeSeconds / 60L
                    val secs = uptimeSeconds % 60L
                    "$mins menit $secs detik"
                }
            }

            val pstoreConsole = File("/sys/fs/pstore/console-ramoops")
            val pstoreDmesg = File("/sys/fs/pstore/dmesg-ramoops-0")
            val lastKmsg = File("/proc/last_kmsg")
            val dontPanic = File("/data/vendor/dontpanic")

            val hasPanicLog = (pstoreConsole.exists() && pstoreConsole.length() > 0) ||
                    (pstoreDmesg.exists() && pstoreDmesg.length() > 0) ||
                    (lastKmsg.exists() && lastKmsg.length() > 0) ||
                    (dontPanic.exists() && (dontPanic.listFiles()?.isNotEmpty() == true))

            val panicStatus = if (hasPanicLog) {
                "Terdeteksi Catatan Crash / Panic Kernel Sebelumnya"
            } else {
                "Sistem Stabil (Bebas Panic/Crash)"
            }

            val zramOk = File("/sys/block/zram0").exists()
            val easOk = File("/sys/devices/system/cpu/eas").exists() ||
                    runCatching { File("/proc/sys/kernel/sched_energy_aware").readText().trim() == "1" }.getOrDefault(false) ||
                    runCatching { File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors").readText().contains("schedutil") }.getOrDefault(false)
            val compactOk = File("/proc/sys/vm/compact_memory").exists()
            val kprobesOk = File("/sys/kernel/debug/kprobes").exists() || File("/proc/kallsyms").exists()
            val ebpfOk = File("/sys/fs/bpf").exists()
            val ksmOk = File("/sys/kernel/mm/ksm/run").exists()
            val uclampOk = File("/proc/sys/kernel/sched_util_clamp_min").exists()
            val mglruOk = File("/sys/kernel/mm/lru_gen/enabled").exists()

            val badges = listOf(
                KernelCapabilityBadge("ZRAM Swap", zramOk),
                KernelCapabilityBadge("EAS / Schedutil", easOk),
                KernelCapabilityBadge("RAM Compaction", compactOk),
                KernelCapabilityBadge("Kernel Probes", kprobesOk),
                KernelCapabilityBadge("eBPF Subsystem", ebpfOk),
                KernelCapabilityBadge("KSM Memory", ksmOk),
                KernelCapabilityBadge("UCLAMP", uclampOk),
                KernelCapabilityBadge("MGLRU", mglruOk)
            )

            KernelEnvironmentSummary(
                kernelVersion = procVersion,
                kernelRelease = kernelRel,
                compiler = compiler,
                architecture = arch,
                uptimeFormatted = uptimeFormatted,
                panicStatus = panicStatus,
                hasPanicLog = hasPanicLog,
                capabilities = badges,
                isLoading = false
            )
        } catch (e: Exception) {
            KernelEnvironmentSummary(
                kernelVersion = "Linux " + (System.getProperty("os.version") ?: "Generic"),
                kernelRelease = System.getProperty("os.version") ?: "",
                compiler = "Toolchain",
                architecture = System.getProperty("os.arch") ?: "aarch64",
                uptimeFormatted = "Aktif",
                panicStatus = "Status tidak dapat dipindai: ${e.message}",
                hasPanicLog = false,
                capabilities = emptyList(),
                isLoading = false
            )
        }
    }

    suspend fun executeQuickMaintenance(action: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            when (action) {
                "drop_caches" -> {
                    if (!File("/proc/sys/vm/drop_caches").exists()) {
                        return@withContext Pair(false, "Node /proc/sys/vm/drop_caches tidak tersedia di kernel ini.")
                    }
                    val before = readMemInfoSnapshot()
                    val res = Shell.cmd("sync && echo 3 > /proc/sys/vm/drop_caches 2>&1").exec()
                    if (!res.isSuccess) {
                        val err = res.out.joinToString(" ").trim()
                        return@withContext Pair(false, "Gagal membersihkan pagecache: ${err.ifBlank { "kode ${res.code}" }}")
                    }
                    delay(250L)
                    val after = readMemInfoSnapshot()
                    val duration = System.currentTimeMillis() - startTime
                    val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb)
                    Pair(
                        true,
                        "Cache pagecache, dentries & inodes dibersihkan (${duration}ms)." +
                            if (delta.isNotBlank()) " $delta." else ""
                    )
                }
                "clean_memory_and_cache" -> {
                    val hasDrop = File("/proc/sys/vm/drop_caches").exists()
                    val hasCompact = File("/proc/sys/vm/compact_memory").exists()
                    if (!hasDrop && !hasCompact) {
                        return@withContext Pair(false, "Node drop_caches dan compact_memory tidak didukung kernel ini.")
                    }
                    val before = readMemInfoSnapshot()
                    val script = """
                        sync
                        drop_ok=0; drop_err=""
                        compact_ok=0; compact_err=""
                        if [ -e /proc/sys/vm/drop_caches ]; then
                          err=${'$'}(echo 3 > /proc/sys/vm/drop_caches 2>&1)
                          if [ ${'$'}? -eq 0 ]; then drop_ok=1; else drop_err="${'$'}err"; fi
                        fi
                        if [ -e /proc/sys/vm/compact_memory ]; then
                          err=${'$'}(echo 1 > /proc/sys/vm/compact_memory 2>&1)
                          if [ ${'$'}? -eq 0 ]; then compact_ok=1; else compact_err="${'$'}err"; fi
                        fi
                        echo "LYNX_MEM|${'$'}drop_ok|${'$'}compact_ok|${'$'}drop_err|${'$'}compact_err"
                    """.trimIndent()
                    val res = Shell.cmd(script).exec()
                    val marker = res.out.lastOrNull { it.startsWith("LYNX_MEM|") }
                    val parts = marker?.split('|') ?: emptyList()
                    val dropOk = parts.getOrNull(1) == "1"
                    val compactOk = parts.getOrNull(2) == "1"
                    if (!dropOk && !compactOk) {
                        val reason = listOfNotNull(
                            parts.getOrNull(3)?.takeIf { it.isNotBlank() },
                            parts.getOrNull(4)?.takeIf { it.isNotBlank() }
                        ).joinToString("; ")
                        return@withContext Pair(
                            false,
                            "Gagal merapikan memori & cache: ${reason.ifBlank { "akses ditolak atau node tidak dapat ditulis." }}"
                        )
                    }
                    delay(300L)
                    val after = readMemInfoSnapshot()
                    val duration = System.currentTimeMillis() - startTime
                    val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb)
                    val steps = buildList {
                        if (dropOk) add("pagecache")
                        if (compactOk) add("kompaksi RAM")
                    }.joinToString(" + ")
                    val partialNote = when {
                        !dropOk && hasDrop -> " (drop_caches gagal)"
                        !compactOk && hasCompact -> " (compact_memory gagal)"
                        !hasCompact -> " (compact_memory tidak didukung)"
                        else -> ""
                    }
                    Pair(
                        true,
                        "Selesai ($steps)$partialNote · ${duration}ms." +
                            if (delta.isNotBlank()) " $delta." else ""
                    )
                }
                "fstrim" -> {
                    val res = Shell.cmd(
                        "tool='none'; rc=127",
                        "if command -v fstrim >/dev/null 2>&1; then",
                        "  tool='fstrim'",
                        "  fstrim -v /data 2>&1; rc=\$?",
                        "  if [ -d /cache ] && mountpoint -q /cache 2>/dev/null; then fstrim -v /cache 2>&1 || true; fi",
                        "elif command -v toybox >/dev/null 2>&1 && toybox --list 2>/dev/null | grep -qx 'fstrim'; then",
                        "  tool='toybox fstrim'",
                        "  toybox fstrim -v /data 2>&1; rc=\$?",
                        "elif command -v sm >/dev/null 2>&1; then",
                        "  tool='sm fstrim'",
                        "  sm fstrim 2>&1; rc=\$?",
                        "elif command -v vdc >/dev/null 2>&1; then",
                        "  tool='vdc cryptfs fstrim'",
                        "  vdc cryptfs fstrim 2>&1; rc=\$?",
                        "fi",
                        "echo \"LYNX_FSTRIM|\$tool|\$rc\""
                    ).exec()
                    val duration = System.currentTimeMillis() - startTime
                    val marker = res.out.lastOrNull { it.startsWith("LYNX_FSTRIM|") }
                    val tool = marker?.split('|')?.getOrNull(1) ?: "none"
                    val rc = marker?.split('|')?.getOrNull(2)?.toIntOrNull() ?: 127
                    val lines = res.out
                        .filterNot { it.startsWith("LYNX_FSTRIM|") }
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    val detail = lines.joinToString(" | ")
                    val detailLower = detail.lowercase(Locale.ROOT)
                    val looksFailed = tool == "none" ||
                        rc != 0 ||
                        detailLower.contains("not found") ||
                        detailLower.contains("inaccessible") ||
                        detailLower.contains("permission denied") ||
                        detailLower.contains("unsupported") ||
                        detailLower.contains("not supported") ||
                        detailLower.contains("unknown command") ||
                        detailLower.contains("invalid command") ||
                        detailLower.contains("operation failed") ||
                        (tool == "vdc cryptfs fstrim" && detailLower.contains("400 "))

                    if (tool == "none") {
                        Pair(false, "Utilitas FSTRIM tidak tersedia (tidak ditemukan fstrim, toybox fstrim, sm, maupun vdc).")
                    } else if (looksFailed) {
                        Pair(
                            false,
                            "FSTRIM gagal via $tool (kode $rc)${if (detail.isNotBlank()) ": $detail" else "."}"
                        )
                    } else {
                        val cleanedDetail = lines
                            .filterNot { it.contains("PersistableBundle", ignoreCase = true) }
                            .joinToString(" | ")
                        Pair(
                            true,
                            "FSTRIM /data selesai via $tool (${duration}ms)" +
                                if (cleanedDetail.isNotBlank()) ": $cleanedDetail" else "."
                        )
                    }
                }
                "compact_memory" -> {
                    if (File("/proc/sys/vm/compact_memory").exists()) {
                        val before = readMemInfoSnapshot()
                        val res = Shell.cmd("echo 1 > /proc/sys/vm/compact_memory 2>&1").exec()
                        if (!res.isSuccess) {
                            val err = res.out.joinToString(" ").trim()
                            return@withContext Pair(false, "Gagal memicu kompaksi memori: ${err.ifBlank { "kode ${res.code}" }}")
                        }
                        delay(250L)
                        val after = readMemInfoSnapshot()
                        val duration = System.currentTimeMillis() - startTime
                        val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb)
                        Pair(
                            true,
                            "Kompaksi memori fisik selesai (${duration}ms)." +
                                if (delta.isNotBlank()) " $delta." else ""
                        )
                    } else {
                        Pair(false, "Node /proc/sys/vm/compact_memory tidak didukung oleh kernel ini.")
                    }
                }
                "restart_audioserver" -> {
                    val oldPidRaw = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                    if (oldPidRaw.isNotEmpty() && isValidPidList(oldPidRaw)) {
                        Shell.cmd("kill -9 $oldPidRaw 2>/dev/null || killall -9 audioserver 2>/dev/null || true").exec()
                    } else {
                        Shell.cmd("killall -9 audioserver 2>/dev/null || pkill -9 -x audioserver 2>/dev/null || true").exec()
                    }
                    var newPidRaw = ""
                    for (attempt in 0 until 8) {
                        delay(350L)
                        val candidate = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                        if (candidate.isNotEmpty() && candidate != oldPidRaw) {
                            newPidRaw = candidate
                            break
                        }
                    }
                    val duration = System.currentTimeMillis() - startTime
                    when {
                        newPidRaw.isNotEmpty() && oldPidRaw.isNotEmpty() && newPidRaw != oldPidRaw ->
                            Pair(true, "audioserver pulih (${duration}ms) · PID $oldPidRaw → $newPidRaw.")
                        newPidRaw.isNotEmpty() ->
                            Pair(true, "audioserver aktif (${duration}ms) · PID baru $newPidRaw.")
                        else -> {
                            val check = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                            if (check.isEmpty()) {
                                Pair(false, "audioserver belum aktif kembali setelah restart (${duration}ms). Periksa logcat atau tunggu beberapa detik.")
                            } else {
                                Pair(false, "PID audioserver tidak berubah ($check); restart mungkin ditolak sistem.")
                            }
                        }
                    }
                }
                "restart_media" -> {
                    val targets = listOf("mediaserver", "media.extractor", "media.codec")
                    val oldPids = mutableMapOf<String, String>()
                    for (proc in targets) {
                        val qProc = ShellEscape.quote(proc)
                        val pid = Shell.cmd("pidof $qProc 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                        if (pid.isNotEmpty() && isValidPidList(pid)) {
                            oldPids[proc] = pid
                        }
                    }
                    if (oldPids.isEmpty()) {
                        return@withContext Pair(false, "Tidak ada layanan media aktif (mediaserver / media.extractor / media.codec).")
                    }
                    val killCmds = oldPids.map { (proc, pid) ->
                        val qProc = ShellEscape.quote(proc)
                        "kill -9 $pid 2>/dev/null || killall -9 $qProc 2>/dev/null || true"
                    }
                    Shell.cmd(*killCmds.toTypedArray()).exec()

                    val restarted = mutableListOf<String>()
                    val pending = oldPids.keys.toMutableSet()
                    for (attempt in 0 until 8) {
                        if (pending.isEmpty()) break
                        delay(400L)
                        val iter = pending.iterator()
                        while (iter.hasNext()) {
                            val proc = iter.next()
                            val old = oldPids[proc].orEmpty()
                            val qProc = ShellEscape.quote(proc)
                            val nowPid = Shell.cmd("pidof $qProc 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                            if (nowPid.isNotEmpty() && nowPid != old) {
                                restarted.add("$proc ($old→$nowPid)")
                                iter.remove()
                            }
                        }
                    }
                    val duration = System.currentTimeMillis() - startTime
                    when {
                        restarted.isNotEmpty() && pending.isEmpty() ->
                            Pair(true, "Layanan media pulih (${duration}ms): ${restarted.joinToString(", ")}.")
                        restarted.isNotEmpty() ->
                            Pair(true, "Sebagian pulih (${duration}ms): ${restarted.joinToString(", ")}. Menunggu: ${pending.joinToString(", ")}.")
                        else ->
                            Pair(false, "Layanan media belum kembali dengan PID baru (${duration}ms): ${pending.joinToString(", ")}.")
                    }
                }
                "flush_logs" -> {
                    val res = Shell.cmd(
                        "d_ok=0; l_ok=0",
                        "if dmesg -c >/dev/null 2>&1; then d_ok=1; fi",
                        "if logcat -c >/dev/null 2>&1; then l_ok=1; fi",
                        "echo \"LYNX_FLUSH|\$d_ok|\$l_ok\""
                    ).exec()
                    val duration = System.currentTimeMillis() - startTime
                    val marker = res.out.lastOrNull { it.startsWith("LYNX_FLUSH|") }
                    val dOk = marker?.split('|')?.getOrNull(1) == "1"
                    val lOk = marker?.split('|')?.getOrNull(2) == "1"
                    when {
                        dOk && lOk -> Pair(true, "Buffer dmesg dan logcat dikosongkan (${duration}ms).")
                        lOk -> Pair(true, "Buffer logcat dikosongkan; dmesg tidak dapat di-reset kernel (${duration}ms).")
                        dOk -> Pair(true, "Buffer dmesg dikosongkan; logcat gagal dibersihkan (${duration}ms).")
                        else -> Pair(false, "Gagal mengosongkan buffer dmesg maupun logcat.")
                    }
                }
                "reset_to_stock" -> {
                    val (ok, msg) = resetKernelToStockDetailed()
                    val duration = System.currentTimeMillis() - startTime
                    Pair(ok, "$msg (${duration}ms)")
                }
                else -> {
                    Pair(false, "Aksi pemeliharaan tidak dikenal: $action")
                }
            }
        } catch (e: Exception) {
            Pair(false, "Gagal menjalankan pemeliharaan: ${e.message}")
        }
    }

    suspend fun readDmesgLog(limit: Int = 300, filter: String = ""): List<String> = withContext(Dispatchers.IO) {
        try {
            val safeLimit = limit.coerceIn(1, 5000)
            val cmd = if (filter.isBlank()) {
                "dmesg 2>/dev/null | tail -n $safeLimit"
            } else {
                val qFilter = ShellEscape.quote(filter.trim())
                "dmesg 2>/dev/null | grep -iF -- $qFilter | tail -n $safeLimit"
            }
            val res = Shell.cmd(cmd).exec()
            if (res.out.isEmpty()) listOf("[Dmesg kosong atau tidak ada entri yang cocok dengan filter]") else res.out
        } catch (e: Exception) {
            listOf("[Gagal membaca dmesg log: ${e.message}]")
        }
    }

    suspend fun exportDmesgToFile(): String? = withContext(Dispatchers.IO) {
        try {
            val debugDir = "/storage/emulated/0/Debug"
            val qDebugDir = ShellEscape.quote(debugDir)
            Shell.cmd("mkdir -p $qDebugDir 2>/dev/null").exec()
            val filename = "dmesg_dump_${System.currentTimeMillis()}.txt"
            val targetPath = "$debugDir/$filename"
            val qTarget = ShellEscape.quote(targetPath)
            val res = Shell.cmd("dmesg > $qTarget 2>/dev/null && chmod 640 $qTarget").exec()
            if (res.isSuccess) targetPath else null
        } catch (e: Exception) {
            null
        }
    }

    // ============================================================
    //  BOOTLOOP PROTECTION & EMERGENCY REVERT TO STOCK
    // ============================================================

    suspend fun resetKernelToStock(): String = resetKernelToStockDetailed().second

    suspend fun resetKernelToStockDetailed(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val script = """
                ok=0
                fail=0
                sections=""
                add_sec() {
                  case ",${'$'}sections," in *,"${'$'}1",*) ;; *) sections="${'$'}{sections:+${'$'}sections,}${'$'}1" ;; esac
                }
                write_safe() {
                  node="${'$'}1"; val="${'$'}2"
                  [ -e "${'$'}node" ] || return 2
                  chmod 644 "${'$'}node" 2>/dev/null || true
                  if printf '%s\n' "${'$'}val" > "${'$'}node" 2>/dev/null; then
                    ok=$((ok + 1))
                    return 0
                  else
                    fail=$((fail + 1))
                    return 1
                  fi
                }

                # 1. CPU policies (use actual scaling_available_governors)
                cpu_touched=0
                for p in /sys/devices/system/cpu/cpufreq/policy*; do
                  [ -d "${'$'}p" ] || continue
                  hw_min=${'$'}(cat "${'$'}p/cpuinfo_min_freq" 2>/dev/null)
                  hw_max=${'$'}(cat "${'$'}p/cpuinfo_max_freq" 2>/dev/null)
                  if [ -n "${'$'}hw_max" ]; then write_safe "${'$'}p/scaling_max_freq" "${'$'}hw_max" && cpu_touched=1; fi
                  if [ -n "${'$'}hw_min" ]; then write_safe "${'$'}p/scaling_min_freq" "${'$'}hw_min" && cpu_touched=1; fi
                  if [ -n "${'$'}hw_max" ]; then write_safe "${'$'}p/scaling_max_freq" "${'$'}hw_max" >/dev/null 2>&1 || true; fi
                  if [ -e "${'$'}p/scaling_governor" ] && [ -r "${'$'}p/scaling_available_governors" ]; then
                    avail=${'$'}(cat "${'$'}p/scaling_available_governors" 2>/dev/null)
                    target_gov=""
                    case " ${'$'}avail " in
                      *" schedutil "*) target_gov="schedutil" ;;
                      *" interactive "*) target_gov="interactive" ;;
                      *" ondemand "*) target_gov="ondemand" ;;
                      *) target_gov=${'$'}(printf '%s\n' "${'$'}avail" | awk '{print ${'$'}1}') ;;
                    esac
                    if [ -n "${'$'}target_gov" ]; then
                      write_safe "${'$'}p/scaling_governor" "${'$'}target_gov" && cpu_touched=1
                    fi
                  fi
                done
                [ "${'$'}cpu_touched" -eq 1 ] && add_sec "CPU"

                # 2. MediaTek GPU & thermal nodes (only if present)
                mtk_touched=0
                write_safe /proc/gpufreq/gpufreq_opp_freq 0 && mtk_touched=1
                write_safe /proc/gpufreq/gpufreq_fixed_freq_volt "0 0" && mtk_touched=1
                if [ -e /proc/gpufreq/gpufreq_limit_table ]; then
                  for id in 3 4 5 6 7; do
                    write_safe /proc/gpufreq/gpufreq_limit_table "${'$'}id 1 1" && mtk_touched=1
                  done
                fi
                write_safe /proc/gpufreqv2/gpufreq_opp_freq 0 && mtk_touched=1
                if [ -e /proc/gpufreqv2/gpufreq_power_limited ]; then
                  write_safe /proc/gpufreqv2/gpufreq_power_limited "ignore_thermal_protect 0" && mtk_touched=1
                  write_safe /proc/gpufreqv2/gpufreq_power_limited "ignore_pbm_limited 0" && mtk_touched=1
                fi
                write_safe /proc/mali/dvfs_enable 1 && mtk_touched=1
                write_safe /sys/module/ged/parameters/gpu_cust_boost_freq 0 && mtk_touched=1
                write_safe /sys/kernel/ged/hal/custom_boost_gpu_freq 0 && mtk_touched=1
                write_safe /sys/kernel/ged/hal/custom_upbound_gpu_freq 0 && mtk_touched=1
                [ "${'$'}mtk_touched" -eq 1 ] && add_sec "GPU MTK"

                therm_touched=0
                write_safe /sys/module/fbt_cpu/parameters/thrm_limit_cpu 1 && therm_touched=1
                write_safe /sys/kernel/fpsgo/fbt/thrm_limit_cpu 1 && therm_touched=1
                write_safe /sys/kernel/eara_thermal/enable 1 && therm_touched=1

                # 3. Qualcomm Adreno KGSL & devfreq nodes (only if present)
                kgsl_touched=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                  K="/sys/class/kgsl/kgsl-3d0"
                  n_pwr=${'$'}(cat "${'$'}K/num_pwrlevels" 2>/dev/null)
                  case "${'$'}n_pwr" in
                    ''|*[!0-9]*) ;;
                    *)
                      if [ "${'$'}n_pwr" -ge 1 ]; then
                        low_idx=$((n_pwr - 1))
                        write_safe "${'$'}K/min_pwrlevel" "${'$'}low_idx" && kgsl_touched=1
                        write_safe "${'$'}K/max_pwrlevel" 0 && kgsl_touched=1
                      fi
                      ;;
                  esac
                  write_safe "${'$'}K/pwrscale" 1 && kgsl_touched=1
                  write_safe "${'$'}K/throttling" 1 && therm_touched=1
                  for fn in force_clk_on force_bus_on force_rail_on force_no_nap; do
                    write_safe "${'$'}K/${'$'}fn" 0 && kgsl_touched=1
                  done
                  D="${'$'}K/devfreq"
                  [ ! -d "${'$'}D" ] && D=${'$'}(ls -d /sys/class/devfreq/*kgsl-3d0* 2>/dev/null | head -n 1)
                  if [ -n "${'$'}D" ] && [ -d "${'$'}D" ]; then
                    write_safe "${'$'}D/adrenoboost" 0 && kgsl_touched=1
                    if [ -e "${'$'}D/governor" ] && [ -r "${'$'}D/available_governors" ]; then
                      g_avail=${'$'}(cat "${'$'}D/available_governors" 2>/dev/null)
                      g_target=""
                      case " ${'$'}g_avail " in
                        *" msm-adreno-tz "*) g_target="msm-adreno-tz" ;;
                        *" simple_ondemand "*) g_target="simple_ondemand" ;;
                        *) g_target=${'$'}(printf '%s\n' "${'$'}g_avail" | awk '{print ${'$'}1}') ;;
                      esac
                      [ -n "${'$'}g_target" ] && write_safe "${'$'}D/governor" "${'$'}g_target" && kgsl_touched=1
                    fi
                    if [ -r "${'$'}D/available_frequencies" ]; then
                      freqs=${'$'}(cat "${'$'}D/available_frequencies" 2>/dev/null | tr ' ' '\n' | grep -E '^[0-9]+$' | sort -n)
                      f_min=${'$'}(printf '%s\n' "${'$'}freqs" | head -n 1)
                      f_max=${'$'}(printf '%s\n' "${'$'}freqs" | tail -n 1)
                      [ -n "${'$'}f_min" ] && write_safe "${'$'}D/min_freq" "${'$'}f_min" && kgsl_touched=1
                      [ -n "${'$'}f_max" ] && write_safe "${'$'}D/max_freq" "${'$'}f_max" && kgsl_touched=1
                    fi
                  fi
                fi
                [ "${'$'}kgsl_touched" -eq 1 ] && add_sec "GPU Adreno"

                # 4. Generic devfreq GPU nodes (non-KGSL)
                gen_gpu=0
                for d in /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali* /sys/class/devfreq/*sgpu*; do
                  [ -d "${'$'}d" ] || continue
                  case "${'$'}d" in *kgsl*) continue ;; esac
                  if [ -e "${'$'}d/governor" ] && [ -r "${'$'}d/available_governors" ]; then
                    g_avail=${'$'}(cat "${'$'}d/available_governors" 2>/dev/null)
                    g_target=""
                    case " ${'$'}g_avail " in
                      *" simple_ondemand "*) g_target="simple_ondemand" ;;
                      *" interactive "*) g_target="interactive" ;;
                      *) g_target=${'$'}(printf '%s\n' "${'$'}g_avail" | awk '{print ${'$'}1}') ;;
                    esac
                    [ -n "${'$'}g_target" ] && write_safe "${'$'}d/governor" "${'$'}g_target" && gen_gpu=1
                  fi
                  if [ -r "${'$'}d/available_frequencies" ]; then
                    freqs=${'$'}(cat "${'$'}d/available_frequencies" 2>/dev/null | tr ' ' '\n' | grep -E '^[0-9]+$' | sort -n)
                    f_min=${'$'}(printf '%s\n' "${'$'}freqs" | head -n 1)
                    f_max=${'$'}(printf '%s\n' "${'$'}freqs" | tail -n 1)
                    [ -n "${'$'}f_min" ] && write_safe "${'$'}d/min_freq" "${'$'}f_min" && gen_gpu=1
                    [ -n "${'$'}f_max" ] && write_safe "${'$'}d/max_freq" "${'$'}f_max" && gen_gpu=1
                  fi
                done
                [ "${'$'}gen_gpu" -eq 1 ] && add_sec "GPU Devfreq"
                [ "${'$'}therm_touched" -eq 1 ] && add_sec "Thermal"

                # 5. Safe block I/O defaults (do not force vendor-specific scheduler names)
                io_touched=0
                for b in /sys/block/sd* /sys/block/mmcblk*; do
                  [ -d "${'$'}b/queue" ] || continue
                  write_safe "${'$'}b/queue/iostats" 1 && io_touched=1
                  write_safe "${'$'}b/queue/nomerges" 0 && io_touched=1
                done
                [ "${'$'}io_touched" -eq 1 ] && add_sec "I/O"

                # NOTE: Intentionally DO NOT delete /data/adb/service.d/lynx* or boot scripts.
                echo "LYNX_RESET|${'$'}ok|${'$'}fail|${'$'}sections"
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            val marker = res.out.lastOrNull { it.startsWith("LYNX_RESET|") }
            if (marker == null) {
                return@withContext Pair(false, "Gagal memverifikasi hasil reset parameter kernel.")
            }
            val parts = marker.split('|')
            val okCount = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val failCount = parts.getOrNull(2)?.toIntOrNull() ?: 0
            val sections = parts.getOrNull(3).orEmpty().ifBlank { "-" }
            when {
                okCount == 0 -> Pair(
                    false,
                    "Tidak ada parameter kernel yang berhasil dikembalikan (gagal: $failCount). Akses sysfs mungkin dikunci."
                )
                failCount > 0 -> Pair(
                    true,
                    "Parameter $sections dipulihkan ($okCount node OK, $failCount dilewati/terkunci). Skrip boot tetap aman."
                )
                else -> Pair(
                    true,
                    "Parameter $sections dikembalikan ke bawaan ($okCount node OK). Skrip boot tetap aman."
                )
            }
        } catch (e: Exception) {
            Pair(false, "Gagal reset parameter kernel: ${e.message}")
        }
    }
}
