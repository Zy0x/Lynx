package com.noir.lynx.data

import com.noir.lynx.core.cache.SystemProbeCache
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

    private fun tr(english: Boolean, id: String, en: String): String = if (english) en else id

    private fun readMemInfoSnapshot(force: Boolean = true): MemInfoSnapshot {
        val snap = SystemProbeCache.readMemInfo(force = force)
        if (snap.totalKb > 0L) {
            return MemInfoSnapshot(
                memAvailableKb = snap.availableKb,
                memTotalKb = snap.totalKb,
                swapFreeKb = snap.swapFreeKb,
                swapTotalKb = snap.swapTotalKb
            )
        }
        val raw = runCatching { Shell.cmd("cat /proc/meminfo 2>/dev/null").exec().out.joinToString("\n") }
            .getOrDefault("")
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

    private fun formatRamDelta(beforeKb: Long, afterKb: Long, english: Boolean): String {
        if (beforeKb < 0L || afterKb < 0L) return ""
        val beforeMb = beforeKb / 1024.0
        val afterMb = afterKb / 1024.0
        val deltaMb = (afterKb - beforeKb) / 1024.0
        val sign = if (deltaMb >= 0.0) "+" else ""
        val label = tr(english, "RAM bebas", "Free RAM")
        return if (afterMb >= 1024.0 || beforeMb >= 1024.0) {
            String.format(
                Locale.US,
                "%s: %.2f → %.2f GB (%s%.0f MB)",
                label,
                beforeMb / 1024.0,
                afterMb / 1024.0,
                sign,
                deltaMb
            )
        } else {
            String.format(Locale.US, "%s: %.0f → %.0f MB (%s%.0f MB)", label, beforeMb, afterMb, sign, deltaMb)
        }
    }

    private fun formatTrimmedAmount(lines: List<String>, english: Boolean): String {
        val text = lines.joinToString(" ")
        val byteMatch = Regex("""(\d+)\s*bytes""", RegexOption.IGNORE_CASE).find(text)
        if (byteMatch != null) {
            val bytes = byteMatch.groupValues[1].toLongOrNull() ?: 0L
            if (bytes > 0L) {
                val mb = bytes / (1024.0 * 1024.0)
                return when {
                    mb >= 1024.0 -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
                    mb >= 10.0 -> String.format(Locale.US, "%.0f MB", mb)
                    mb >= 0.1 -> String.format(Locale.US, "%.1f MB", mb)
                    else -> tr(english, "< 0.1 MB", "< 0.1 MB")
                }
            }
        }
        val unitMatch = Regex("""(\d+(?:\.\d+)?)\s*(GiB|MiB|KiB|GB|MB|KB)""", RegexOption.IGNORE_CASE).find(text)
        if (unitMatch != null) {
            val num = unitMatch.groupValues[1]
            val unit = unitMatch.groupValues[2].uppercase(Locale.US).replace("IB", "B")
            return "$num $unit"
        }
        return ""
    }

    private fun isValidPidList(raw: String): Boolean =
        raw.trim().isNotEmpty() && raw.trim().split(Regex("\\s+")).all { tok -> tok.matches(Regex("^\\d+$")) }

    private fun localizeResetSections(raw: String, english: Boolean): String {
        val items = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val labels = items.mapNotNull { key ->
            when (key) {
                "CPU" -> tr(english, "prosesor", "processor")
                "GPU" -> tr(english, "grafis", "graphics")
                "THERMAL" -> tr(english, "pengatur suhu", "thermal control")
                "IO" -> tr(english, "penyimpanan", "storage")
                else -> null
            }
        }.distinct()
        if (labels.isEmpty()) return tr(english, "sistem", "system")
        return when (labels.size) {
            1 -> labels[0]
            2 -> labels.joinToString(tr(english, " dan ", " and "))
            else -> labels.dropLast(1).joinToString(", ") + tr(english, ", dan ", ", and ") + labels.last()
        }
    }

    suspend fun readKernelSummary(): KernelEnvironmentSummary = readKernelSummary(english = false)

    suspend fun readKernelSummary(english: Boolean): KernelEnvironmentSummary = withContext(Dispatchers.IO) {
        try {
            val procVersion = runCatching { File("/proc/version").readText().trim() }
                .getOrElse { Shell.cmd("cat /proc/version 2>/dev/null").exec().out.joinToString(" ").trim() }

            val kernelRel = System.getProperty("os.version")?.ifBlank { null }
                ?: runCatching { File("/proc/sys/kernel/osrelease").readText().trim() }.getOrDefault("")

            val arch = System.getProperty("os.arch") ?: "aarch64"

            val compiler = when {
                procVersion.contains("clang", ignoreCase = true) -> {
                    val clangPart = procVersion.substringAfter("clang version", "").trim().takeWhile { it != ' ' && it != '(' }
                    if (clangPart.isNotBlank()) "Clang $clangPart" else "Clang"
                }
                procVersion.contains("gcc", ignoreCase = true) -> {
                    val gccPart = procVersion.substringAfter("gcc version", "").trim().takeWhile { it != ' ' && it != '(' }
                    if (gccPart.isNotBlank()) "GCC $gccPart" else "GCC"
                }
                else -> tr(english, "Toolchain standar", "Standard toolchain")
            }

            val procUptimeSeconds = runCatching {
                val upStr = File("/proc/uptime").readText().trim().split(Regex("\\s+")).firstOrNull() ?: "0"
                upStr.toDoubleOrNull()?.toLong() ?: 0L
            }.getOrDefault(0L)
            val uptimeSeconds = if (procUptimeSeconds > 0L) {
                procUptimeSeconds
            } else {
                android.os.SystemClock.elapsedRealtime() / 1000L
            }

            val uptimeFormatted = when {
                uptimeSeconds >= 86400L -> {
                    val days = uptimeSeconds / 86400L
                    val hours = (uptimeSeconds % 86400L) / 3600L
                    val mins = (uptimeSeconds % 3600L) / 60L
                    if (english) "${days}d ${hours}h ${mins}m" else "$days hari $hours jam $mins menit"
                }
                uptimeSeconds >= 3600L -> {
                    val hours = uptimeSeconds / 3600L
                    val mins = (uptimeSeconds % 3600L) / 60L
                    if (english) "${hours}h ${mins}m" else "$hours jam $mins menit"
                }
                else -> {
                    val mins = uptimeSeconds / 60L
                    val secs = uptimeSeconds % 60L
                    if (english) "${mins}m ${secs}s" else "$mins menit $secs detik"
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
                tr(english, "Ditemukan catatan gangguan sistem sebelumnya", "Previous system crash record found")
            } else {
                tr(english, "Sistem stabil tanpa catatan gangguan", "System stable with no crash records")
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
                KernelCapabilityBadge("ZRAM", zramOk),
                KernelCapabilityBadge(tr(english, "Penjadwal Hemat Daya", "Energy-Aware Scheduler"), easOk),
                KernelCapabilityBadge(tr(english, "Kompaksi RAM", "RAM Compaction"), compactOk),
                KernelCapabilityBadge(tr(english, "Probe Kernel", "Kernel Probes"), kprobesOk),
                KernelCapabilityBadge("eBPF", ebpfOk),
                KernelCapabilityBadge(tr(english, "Memori KSM", "KSM Memory"), ksmOk),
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
        } catch (_: Exception) {
            KernelEnvironmentSummary(
                kernelVersion = "Linux " + (System.getProperty("os.version") ?: "Generic"),
                kernelRelease = System.getProperty("os.version") ?: "",
                compiler = tr(english, "Toolchain standar", "Standard toolchain"),
                architecture = System.getProperty("os.arch") ?: "aarch64",
                uptimeFormatted = "—",
                panicStatus = tr(english, "Status stabilitas tidak dapat dipindai.", "Unable to check stability status."),
                hasPanicLog = false,
                capabilities = emptyList(),
                isLoading = false
            )
        }
    }

    suspend fun executeQuickMaintenance(action: String): Pair<Boolean, String> =
        executeQuickMaintenance(action = action, english = false, onStatus = null)

    suspend fun executeQuickMaintenance(
        action: String,
        english: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            when (action) {
                "drop_caches" -> {
                    if (!File("/proc/sys/vm/drop_caches").exists()) {
                        return@withContext Pair(
                            false,
                            tr(
                                english,
                                "Pembersihan cache sementara tidak didukung oleh perangkat ini.",
                                "Temporary cache clearing isn't supported on this device."
                            )
                        )
                    }
                    onStatus?.invoke(tr(english, "Mengukur memori saat ini…", "Measuring current memory…"))
                    val before = readMemInfoSnapshot()
                    onStatus?.invoke(tr(english, "Membersihkan cache sementara…", "Clearing temporary cache…"))
                    val res = Shell.cmd("sync && echo 3 > /proc/sys/vm/drop_caches 2>&1").exec()
                    if (!res.isSuccess) {
                        return@withContext Pair(
                            false,
                            tr(
                                english,
                                "Gagal membersihkan cache sementara. Akses mungkin dibatasi sistem.",
                                "Couldn't clear temporary cache. System access may be restricted."
                            )
                        )
                    }
                    onStatus?.invoke(tr(english, "Memverifikasi memori bebas…", "Verifying free memory…"))
                    delay(250L)
                    val after = readMemInfoSnapshot()
                    val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb, english)
                    Pair(
                        true,
                        tr(english, "Cache sementara berhasil dibersihkan.", "Temporary cache cleared successfully.") +
                            if (delta.isNotBlank()) " $delta." else ""
                    )
                }

                "clean_memory_and_cache" -> {
                    val hasDrop = File("/proc/sys/vm/drop_caches").exists()
                    val hasCompact = File("/proc/sys/vm/compact_memory").exists()
                    if (!hasDrop && !hasCompact) {
                        return@withContext Pair(
                            false,
                            tr(
                                english,
                                "Fitur perapian memori tidak didukung oleh perangkat ini.",
                                "Memory cleanup isn't supported on this device."
                            )
                        )
                    }
                    onStatus?.invoke(tr(english, "Mengukur memori saat ini…", "Measuring current memory…"))
                    val before = readMemInfoSnapshot()

                    var dropOk = false
                    var compactOk = false

                    if (hasDrop) {
                        onStatus?.invoke(tr(english, "Membersihkan cache sementara…", "Clearing temporary cache…"))
                        val dropRes = Shell.cmd("sync && echo 3 > /proc/sys/vm/drop_caches 2>&1").exec()
                        dropOk = dropRes.isSuccess
                    }
                    if (hasCompact) {
                        onStatus?.invoke(tr(english, "Merapikan alokasi RAM…", "Compacting RAM allocation…"))
                        val compactRes = Shell.cmd("echo 1 > /proc/sys/vm/compact_memory 2>&1").exec()
                        compactOk = compactRes.isSuccess
                    }

                    if (!dropOk && !compactOk) {
                        return@withContext Pair(
                            false,
                            tr(
                                english,
                                "Gagal merapikan memori. Perangkat mungkin membatasi akses ini.",
                                "Couldn't clean memory. Your device may restrict this action."
                            )
                        )
                    }

                    onStatus?.invoke(tr(english, "Mengukur memori bebas terbaru…", "Measuring updated free memory…"))
                    delay(300L)
                    val after = readMemInfoSnapshot()
                    val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb, english)
                    val steps = buildList {
                        if (dropOk) add(tr(english, "cache sementara", "temporary cache"))
                        if (compactOk) add(tr(english, "kompaksi RAM", "RAM compaction"))
                    }.joinToString(" + ")
                    val partialNote = when {
                        !dropOk && hasDrop -> tr(english, " (sebagian dilewati)", " (partially skipped)")
                        !compactOk && hasCompact -> tr(english, " (kompaksi dilewati)", " (compaction skipped)")
                        !hasCompact -> tr(english, " (kompaksi tidak didukung)", " (compaction unsupported)")
                        else -> ""
                    }
                    Pair(
                        true,
                        tr(english, "Selesai ($steps)$partialNote.", "Done ($steps)$partialNote.") +
                            if (delta.isNotBlank()) " $delta." else ""
                    )
                }

                "fstrim" -> {
                    onStatus?.invoke(tr(english, "Menyiapkan perapian penyimpanan…", "Preparing storage trim…"))
                    onStatus?.invoke(tr(english, "Merapikan blok penyimpanan…", "Trimming storage blocks…"))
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
                    onStatus?.invoke(tr(english, "Memverifikasi hasil…", "Verifying result…"))
                    val marker = res.out.lastOrNull { it.startsWith("LYNX_FSTRIM|") }
                    val tool = marker?.split('|')?.getOrNull(1) ?: "none"
                    val rc = marker?.split('|')?.getOrNull(2)?.toIntOrNull() ?: 127
                    val lines = res.out
                        .filterNot { it.startsWith("LYNX_FSTRIM|") }
                        .filterNot { it.contains("PersistableBundle", ignoreCase = true) }
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    val detailLower = lines.joinToString(" ").lowercase(Locale.ROOT)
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
                        Pair(
                            false,
                            tr(
                                english,
                                "Perapian penyimpanan tidak tersedia di perangkat ini.",
                                "Storage trimming isn't available on this device."
                            )
                        )
                    } else if (looksFailed) {
                        Pair(
                            false,
                            tr(
                                english,
                                "Gagal merapikan penyimpanan. Pastikan ruang kosong cukup lalu coba lagi.",
                                "Couldn't trim storage. Make sure free space is available and try again."
                            )
                        )
                    } else {
                        val trimmed = formatTrimmedAmount(lines, english)
                        if (trimmed.isNotBlank()) {
                            Pair(
                                true,
                                tr(
                                    english,
                                    "Penyimpanan selesai dirapikan ($trimmed dioptimalkan).",
                                    "Storage trimmed successfully ($trimmed optimized)."
                                )
                            )
                        } else {
                            Pair(
                                true,
                                tr(english, "Penyimpanan selesai dirapikan.", "Storage trimmed successfully.")
                            )
                        }
                    }
                }

                "compact_memory" -> {
                    if (File("/proc/sys/vm/compact_memory").exists()) {
                        onStatus?.invoke(tr(english, "Mengukur memori saat ini…", "Measuring current memory…"))
                        val before = readMemInfoSnapshot()
                        onStatus?.invoke(tr(english, "Merapikan alokasi RAM…", "Compacting RAM allocation…"))
                        val res = Shell.cmd("echo 1 > /proc/sys/vm/compact_memory 2>&1").exec()
                        if (!res.isSuccess) {
                            return@withContext Pair(
                                false,
                                tr(
                                    english,
                                    "Gagal merapikan alokasi RAM. Akses mungkin dibatasi sistem.",
                                    "Couldn't compact RAM allocation. System access may be restricted."
                                )
                            )
                        }
                        onStatus?.invoke(tr(english, "Memverifikasi memori bebas…", "Verifying free memory…"))
                        delay(250L)
                        val after = readMemInfoSnapshot()
                        val delta = formatRamDelta(before.memAvailableKb, after.memAvailableKb, english)
                        Pair(
                            true,
                            tr(english, "Kompaksi RAM selesai.", "RAM compaction complete.") +
                                if (delta.isNotBlank()) " $delta." else ""
                        )
                    } else {
                        Pair(
                            false,
                            tr(
                                english,
                                "Kompaksi RAM tidak didukung oleh perangkat ini.",
                                "RAM compaction isn't supported on this device."
                            )
                        )
                    }
                }

                "restart_audioserver" -> {
                    onStatus?.invoke(tr(english, "Memeriksa layanan audio…", "Checking audio service…"))
                    val oldPidRaw = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                    onStatus?.invoke(tr(english, "Memulai ulang layanan audio…", "Restarting audio service…"))
                    if (oldPidRaw.isNotEmpty() && isValidPidList(oldPidRaw)) {
                        Shell.cmd("kill -9 $oldPidRaw 2>/dev/null || killall -9 audioserver 2>/dev/null || true").exec()
                    } else {
                        Shell.cmd("killall -9 audioserver 2>/dev/null || pkill -9 -x audioserver 2>/dev/null || true").exec()
                    }
                    onStatus?.invoke(tr(english, "Menunggu layanan audio pulih…", "Waiting for audio service to recover…"))
                    var newPidRaw = ""
                    for (attempt in 0 until 8) {
                        delay(350L)
                        val candidate = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                        if (candidate.isNotEmpty() && candidate != oldPidRaw) {
                            newPidRaw = candidate
                            break
                        }
                    }
                    when {
                        newPidRaw.isNotEmpty() ->
                            Pair(true, tr(english, "Layanan audio berhasil dimulai ulang.", "Audio service restarted successfully."))
                        else -> {
                            val check = Shell.cmd("pidof audioserver 2>/dev/null || true").exec().out.firstOrNull()?.trim().orEmpty()
                            if (check.isEmpty()) {
                                Pair(
                                    false,
                                    tr(
                                        english,
                                        "Layanan audio belum aktif kembali. Tunggu beberapa detik lalu periksa suara.",
                                        "Audio service hasn't recovered yet. Wait a moment and check your sound."
                                    )
                                )
                            } else {
                                Pair(
                                    false,
                                    tr(
                                        english,
                                        "Sistem membatasi pemulihan ulang layanan audio.",
                                        "The system blocked restarting the audio service."
                                    )
                                )
                            }
                        }
                    }
                }

                "restart_media" -> {
                    onStatus?.invoke(tr(english, "Memeriksa layanan media…", "Checking media services…"))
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
                        return@withContext Pair(
                            false,
                            tr(
                                english,
                                "Tidak ada layanan media yang sedang berjalan.",
                                "No media services are currently running."
                            )
                        )
                    }
                    onStatus?.invoke(tr(english, "Memulai ulang layanan video & codec…", "Restarting video & codec services…"))
                    val killCmds = oldPids.map { (proc, pid) ->
                        val qProc = ShellEscape.quote(proc)
                        "kill -9 $pid 2>/dev/null || killall -9 $qProc 2>/dev/null || true"
                    }
                    Shell.cmd(*killCmds.toTypedArray()).exec()

                    onStatus?.invoke(tr(english, "Menunggu layanan media pulih…", "Waiting for media services to recover…"))
                    var recoveredCount = 0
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
                                recoveredCount++
                                iter.remove()
                            }
                        }
                    }
                    when {
                        recoveredCount > 0 && pending.isEmpty() ->
                            Pair(true, tr(english, "Layanan media berhasil dimulai ulang.", "Media services restarted successfully."))
                        recoveredCount > 0 ->
                            Pair(
                                true,
                                tr(
                                    english,
                                    "Sebagian layanan media sudah pulih, sisanya masih memuat.",
                                    "Some media services recovered; the rest are still starting."
                                )
                            )
                        else ->
                            Pair(
                                false,
                                tr(
                                    english,
                                    "Layanan media belum dapat dimulai ulang. Tunggu beberapa detik lalu coba lagi.",
                                    "Media services couldn't restart yet. Wait a moment and try again."
                                )
                            )
                    }
                }

                "flush_logs" -> {
                    onStatus?.invoke(tr(english, "Membersihkan log sistem…", "Clearing system logs…"))
                    val res = Shell.cmd(
                        "d_ok=0; l_ok=0",
                        "if dmesg -c >/dev/null 2>&1; then d_ok=1; fi",
                        "if logcat -c >/dev/null 2>&1; then l_ok=1; fi",
                        "echo \"LYNX_FLUSH|\$d_ok|\$l_ok\""
                    ).exec()
                    val marker = res.out.lastOrNull { it.startsWith("LYNX_FLUSH|") }
                    val dOk = marker?.split('|')?.getOrNull(1) == "1"
                    val lOk = marker?.split('|')?.getOrNull(2) == "1"
                    when {
                        dOk && lOk -> Pair(true, tr(english, "Log sistem berhasil dibersihkan.", "System logs cleared successfully."))
                        lOk -> Pair(
                            true,
                            tr(
                                english,
                                "Log aplikasi dibersihkan. Sebagian catatan inti dikunci oleh perangkat.",
                                "App logs cleared. Some core records are locked by the device."
                            )
                        )
                        dOk -> Pair(
                            true,
                            tr(
                                english,
                                "Catatan inti dibersihkan. Sebagian log aplikasi tidak dapat dihapus.",
                                "Core records cleared. Some app logs couldn't be removed."
                            )
                        )
                        else -> Pair(false, tr(english, "Gagal membersihkan log sistem.", "Couldn't clear system logs."))
                    }
                }

                "reset_to_stock" -> resetKernelToStockDetailed(english = english, onStatus = onStatus)

                else -> {
                    Pair(false, tr(english, "Aksi pemeliharaan tidak tersedia.", "This maintenance action is unavailable."))
                }
            }
        } catch (_: Exception) {
            Pair(false, tr(english, "Gagal menjalankan pemeliharaan. Coba lagi nanti.", "Maintenance action failed. Please try again."))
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
            if (res.out.isEmpty()) listOf("Tidak ada catatan sistem yang cocok.") else res.out
        } catch (_: Exception) {
            listOf("Gagal membaca catatan sistem.")
        }
    }

    suspend fun exportDmesgToFile(): String? = withContext(Dispatchers.IO) {
        try {
            val targetDir = com.noir.lynx.core.storage.LynxStoragePaths.dir(com.noir.lynx.core.storage.LynxStoragePaths.SUB_LOGS)
            val qDir = ShellEscape.quote(targetDir.absolutePath)
            val filename = "dmesg_dump_${System.currentTimeMillis()}.txt"
            val targetPath = "${targetDir.absolutePath}/$filename"
            val qTarget = ShellEscape.quote(targetPath)
            val res = Shell.cmd("mkdir -p $qDir 2>/dev/null && dmesg > $qTarget 2>/dev/null && chmod 640 $qTarget").exec()
            if (res.isSuccess) targetPath else null
        } catch (_: Exception) {
            null
        }
    }

    // ============================================================
    //  BOOTLOOP PROTECTION & EMERGENCY REVERT TO STOCK
    // ============================================================

    suspend fun resetKernelToStock(): String = resetKernelToStockDetailed(english = false, onStatus = null).second

    suspend fun resetKernelToStockDetailed(): Pair<Boolean, String> =
        resetKernelToStockDetailed(english = false, onStatus = null)

    suspend fun resetKernelToStockDetailed(
        english: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val writeSafeHelper = """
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
            """.trimIndent()

            var totalOk = 0
            var totalFail = 0
            val sections = mutableListOf<String>()
            var gotMarker = false

            fun absorbMarker(out: List<String>) {
                val marker = out.lastOrNull { it.startsWith("LYNX_RESET|") } ?: return
                gotMarker = true
                val parts = marker.split('|')
                totalOk += parts.getOrNull(1)?.toIntOrNull() ?: 0
                totalFail += parts.getOrNull(2)?.toIntOrNull() ?: 0
                parts.getOrNull(3).orEmpty().split(',').forEach { s ->
                    if (s.isNotBlank() && s !in sections) sections.add(s)
                }
            }

            // Phase 1: Processor policies
            onStatus?.invoke(tr(english, "Memulihkan setelan prosesor…", "Restoring processor settings…"))
            val cpuScript = """
                $writeSafeHelper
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
                echo "LYNX_RESET|${'$'}ok|${'$'}fail|${'$'}sections"
            """.trimIndent()
            absorbMarker(Shell.cmd(cpuScript).exec().out)

            // Phase 2: Graphics & thermal settings (MTK, Adreno KGSL, Generic Devfreq)
            onStatus?.invoke(tr(english, "Memulihkan setelan grafis & suhu…", "Restoring graphics & thermal settings…"))
            val gpuScript = """
                $writeSafeHelper
                gpu_touched=0
                therm_touched=0

                # MediaTek GPU & thermal nodes (only if present)
                write_safe /proc/gpufreq/gpufreq_opp_freq 0 && gpu_touched=1
                write_safe /proc/gpufreq/gpufreq_fixed_freq_volt "0 0" && gpu_touched=1
                if [ -e /proc/gpufreq/gpufreq_limit_table ]; then
                  for id in 3 4 5 6 7; do
                    write_safe /proc/gpufreq/gpufreq_limit_table "${'$'}id 1 1" && gpu_touched=1
                  done
                fi
                write_safe /proc/gpufreqv2/gpufreq_opp_freq 0 && gpu_touched=1
                if [ -e /proc/gpufreqv2/gpufreq_power_limited ]; then
                  write_safe /proc/gpufreqv2/gpufreq_power_limited "ignore_thermal_protect 0" && gpu_touched=1
                  write_safe /proc/gpufreqv2/gpufreq_power_limited "ignore_pbm_limited 0" && gpu_touched=1
                fi
                write_safe /proc/mali/dvfs_enable 1 && gpu_touched=1
                write_safe /sys/module/ged/parameters/gpu_cust_boost_freq 0 && gpu_touched=1
                write_safe /sys/kernel/ged/hal/custom_boost_gpu_freq 0 && gpu_touched=1
                write_safe /sys/kernel/ged/hal/custom_upbound_gpu_freq 0 && gpu_touched=1
                write_safe /sys/module/fbt_cpu/parameters/thrm_limit_cpu 1 && therm_touched=1
                write_safe /sys/kernel/fpsgo/fbt/thrm_limit_cpu 1 && therm_touched=1
                write_safe /sys/kernel/eara_thermal/enable 1 && therm_touched=1

                # Qualcomm Adreno KGSL & devfreq nodes (only if present)
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                  K="/sys/class/kgsl/kgsl-3d0"
                  n_pwr=${'$'}(cat "${'$'}K/num_pwrlevels" 2>/dev/null)
                  case "${'$'}n_pwr" in
                    ''|*[!0-9]*) ;;
                    *)
                      if [ "${'$'}n_pwr" -ge 1 ]; then
                        low_idx=$((n_pwr - 1))
                        write_safe "${'$'}K/min_pwrlevel" "${'$'}low_idx" && gpu_touched=1
                        write_safe "${'$'}K/max_pwrlevel" 0 && gpu_touched=1
                      fi
                      ;;
                  esac
                  write_safe "${'$'}K/pwrscale" 1 && gpu_touched=1
                  write_safe "${'$'}K/throttling" 1 && therm_touched=1
                  for fn in force_clk_on force_bus_on force_rail_on force_no_nap; do
                    write_safe "${'$'}K/${'$'}fn" 0 && gpu_touched=1
                  done
                  D="${'$'}K/devfreq"
                  [ ! -d "${'$'}D" ] && D=${'$'}(ls -d /sys/class/devfreq/*kgsl-3d0* 2>/dev/null | head -n 1)
                  if [ -n "${'$'}D" ] && [ -d "${'$'}D" ]; then
                    write_safe "${'$'}D/adrenoboost" 0 && gpu_touched=1
                    if [ -e "${'$'}D/governor" ] && [ -r "${'$'}D/available_governors" ]; then
                      g_avail=${'$'}(cat "${'$'}D/available_governors" 2>/dev/null)
                      g_target=""
                      case " ${'$'}g_avail " in
                        *" msm-adreno-tz "*) g_target="msm-adreno-tz" ;;
                        *" simple_ondemand "*) g_target="simple_ondemand" ;;
                        *) g_target=${'$'}(printf '%s\n' "${'$'}g_avail" | awk '{print ${'$'}1}') ;;
                      esac
                      [ -n "${'$'}g_target" ] && write_safe "${'$'}D/governor" "${'$'}g_target" && gpu_touched=1
                    fi
                    if [ -r "${'$'}D/available_frequencies" ]; then
                      freqs=${'$'}(cat "${'$'}D/available_frequencies" 2>/dev/null | tr ' ' '\n' | grep -E '^[0-9]+$' | sort -n)
                      f_min=${'$'}(printf '%s\n' "${'$'}freqs" | head -n 1)
                      f_max=${'$'}(printf '%s\n' "${'$'}freqs" | tail -n 1)
                      [ -n "${'$'}f_min" ] && write_safe "${'$'}D/min_freq" "${'$'}f_min" && gpu_touched=1
                      [ -n "${'$'}f_max" ] && write_safe "${'$'}D/max_freq" "${'$'}f_max" && gpu_touched=1
                    fi
                  fi
                fi

                # Generic devfreq GPU nodes (non-KGSL)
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
                    [ -n "${'$'}g_target" ] && write_safe "${'$'}d/governor" "${'$'}g_target" && gpu_touched=1
                  fi
                  if [ -r "${'$'}d/available_frequencies" ]; then
                    freqs=${'$'}(cat "${'$'}d/available_frequencies" 2>/dev/null | tr ' ' '\n' | grep -E '^[0-9]+$' | sort -n)
                    f_min=${'$'}(printf '%s\n' "${'$'}freqs" | head -n 1)
                    f_max=${'$'}(printf '%s\n' "${'$'}freqs" | tail -n 1)
                    [ -n "${'$'}f_min" ] && write_safe "${'$'}d/min_freq" "${'$'}f_min" && gpu_touched=1
                    [ -n "${'$'}f_max" ] && write_safe "${'$'}d/max_freq" "${'$'}f_max" && gpu_touched=1
                  fi
                done

                [ "${'$'}gpu_touched" -eq 1 ] && add_sec "GPU"
                [ "${'$'}therm_touched" -eq 1 ] && add_sec "THERMAL"
                echo "LYNX_RESET|${'$'}ok|${'$'}fail|${'$'}sections"
            """.trimIndent()
            absorbMarker(Shell.cmd(gpuScript).exec().out)

            // Phase 3: Safe block I/O defaults
            onStatus?.invoke(tr(english, "Memulihkan setelan penyimpanan…", "Restoring storage settings…"))
            val ioScript = """
                $writeSafeHelper
                io_touched=0
                for b in /sys/block/sd* /sys/block/mmcblk*; do
                  [ -d "${'$'}b/queue" ] || continue
                  write_safe "${'$'}b/queue/iostats" 1 && io_touched=1
                  write_safe "${'$'}b/queue/nomerges" 0 && io_touched=1
                done
                [ "${'$'}io_touched" -eq 1 ] && add_sec "IO"
                # NOTE: Intentionally DO NOT delete /data/adb/service.d/lynx* or boot scripts.
                echo "LYNX_RESET|${'$'}ok|${'$'}fail|${'$'}sections"
            """.trimIndent()
            absorbMarker(Shell.cmd(ioScript).exec().out)

            if (!gotMarker) {
                return@withContext Pair(
                    false,
                    tr(
                        english,
                        "Gagal memverifikasi hasil pemulihan setelan sistem.",
                        "Couldn't verify the system settings reset."
                    )
                )
            }

            val sectionText = localizeResetSections(sections.joinToString(","), english)
            when {
                totalOk == 0 -> Pair(
                    false,
                    tr(
                        english,
                        "Tidak ada setelan sistem yang berhasil dipulihkan. Akses perangkat mungkin dibatasi.",
                        "No system settings could be restored. Device access may be restricted."
                    )
                )
                totalFail > 0 -> Pair(
                    true,
                    tr(
                        english,
                        "Setelan $sectionText berhasil dipulihkan (sebagian dikunci perangkat). Skrip boot tidak diubah.",
                        "Restored $sectionText settings (some are locked by the device). Boot scripts untouched."
                    )
                )
                else -> Pair(
                    true,
                    tr(
                        english,
                        "Setelan $sectionText dikembalikan ke bawaan. Skrip boot tidak diubah.",
                        "Restored $sectionText settings to default. Boot scripts untouched."
                    )
                )
            }
        } catch (_: Exception) {
            Pair(
                false,
                tr(
                    english,
                    "Gagal memulihkan setelan sistem. Coba lagi nanti.",
                    "Couldn't restore system settings. Please try again."
                )
            )
        }
    }
}
