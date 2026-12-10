package com.noir.lynx.feature.system.data

import android.content.Context
import com.noir.lynx.data.LynxSystemControlRepository
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.AndroidCrashState
import com.noir.lynx.feature.system.model.KernelPanicDetails
import com.noir.lynx.feature.system.model.LynxDaemonLogState
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * LogDiagnosticsRepository — Master Engine for Categorized System & Kernel Forensics.
 */
object LogDiagnosticsRepository {

    suspend fun readKernelPanicDetails(): KernelPanicDetails = withContext(Dispatchers.IO) {
        try {
            val bootReason = Shell.cmd("getprop sys.boot.reason").exec().out.firstOrNull()?.trim() ?: ""
            val bootReasonLast = Shell.cmd("getprop sys.boot.reason.last").exec().out.firstOrNull()?.trim() ?: ""
            val roBootReason = Shell.cmd("getprop ro.boot.bootreason").exec().out.firstOrNull()?.trim() ?: ""

            val combinedReasons = "$bootReason $bootReasonLast $roBootReason".lowercase(Locale.ROOT)
            val isAbnormal = combinedReasons.contains("panic") ||
                    combinedReasons.contains("watchdog") ||
                    combinedReasons.contains("crash") ||
                    combinedReasons.contains("oops") ||
                    combinedReasons.contains("die") ||
                    combinedReasons.contains("reboot,recovery")

            // 1. Try dumpsys dropbox SYSTEM_LAST_KMSG
            var logSource = ""
            var fullLog = ""
            val dropboxRes = Shell.cmd("dumpsys dropbox --print SYSTEM_LAST_KMSG 2>/dev/null").exec()
            if (dropboxRes.isSuccess && dropboxRes.out.isNotEmpty() && !dropboxRes.out.joinToString("\n").contains("Drop box contents: 0 entries")) {
                fullLog = dropboxRes.out.joinToString("\n")
                logSource = "Dropbox (SYSTEM_LAST_KMSG)"
            }

            // 2. Fallback to /sys/fs/pstore/console-ramoops-0 or dmesg-ramoops-0
            if (fullLog.isBlank()) {
                val pstoreRes = Shell.cmd("cat /sys/fs/pstore/console-ramoops-0 2>/dev/null || cat /sys/fs/pstore/dmesg-ramoops-0 2>/dev/null").exec()
                if (pstoreRes.isSuccess && pstoreRes.out.isNotEmpty()) {
                    fullLog = pstoreRes.out.joinToString("\n")
                    logSource = "Kernel PStore (/sys/fs/pstore/ramoops)"
                }
            }

            // 3. Fallback to /proc/last_kmsg
            if (fullLog.isBlank()) {
                val procKmsgRes = Shell.cmd("cat /proc/last_kmsg 2>/dev/null").exec()
                if (procKmsgRes.isSuccess && procKmsgRes.out.isNotEmpty()) {
                    fullLog = procKmsgRes.out.joinToString("\n")
                    logSource = "Kernel Buffer (/proc/last_kmsg)"
                }
            }

            if (fullLog.isBlank()) {
                fullLog = "[Tidak ada log panic/kmsg tersimpan dari boot sebelumnya. Boot reason saat ini: ${if (bootReason.isNotBlank()) bootReason else "Normal"}]"
                logSource = "System Property Status"
            }

            // Extract panic signature
            var signature = ""
            val pcRegex = Regex("""pc\s*:\s*([a-zA-Z0-9_+/]+)""")
            val pcMatch = pcRegex.find(fullLog)
            if (pcMatch != null) {
                signature = "PC: " + pcMatch.groupValues[1]
            } else {
                val panicRegex = Regex("""Kernel panic[^\n]*""")
                val panicMatch = panicRegex.find(fullLog)
                if (panicMatch != null) {
                    signature = panicMatch.value.take(60)
                } else if (isAbnormal) {
                    signature = "Boot Reason: $bootReason"
                } else {
                    signature = "Sistem berjalan normal (Tidak ada rekaman Panic)"
                }
            }

            KernelPanicDetails(
                bootReason = if (bootReason.isNotBlank()) bootReason else if (roBootReason.isNotBlank()) roBootReason else "Normal",
                bootReasonLast = bootReasonLast,
                isAbnormalReboot = isAbnormal,
                panicSignature = signature,
                timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()),
                fullLog = fullLog,
                logSource = logSource,
                isLoading = false
            )
        } catch (e: Exception) {
            KernelPanicDetails(
                bootReason = "Error",
                panicSignature = "Gagal membaca log: ${e.message}",
                fullLog = "Exception reading panic details: ${e.message}",
                logSource = "Error",
                isLoading = false
            )
        }
    }

    suspend fun readAndroidCrashes(): List<AndroidCrashIncident> = withContext(Dispatchers.IO) {
        val incidents = mutableListOf<AndroidCrashIncident>()
        try {
            // Fast single-pass execution: stream all crash & ANR records at once (sub-200ms vs 25 individual calls)
            val dumpCmd = "dumpsys dropbox --print data_app_crash 2>/dev/null; dumpsys dropbox --print data_app_anr 2>/dev/null; dumpsys dropbox --print system_server_crash 2>/dev/null; dumpsys dropbox --print watchdog 2>/dev/null"
            val lines = Shell.cmd(dumpCmd).exec().out
            if (lines.isEmpty()) return@withContext emptyList()

            val blocks = mutableListOf<MutableList<String>>()
            var currentBlock: MutableList<String>? = null

            for (line in lines) {
                if (line.startsWith("========================================")) {
                    currentBlock = mutableListOf()
                    blocks.add(currentBlock)
                } else {
                    currentBlock?.add(line)
                }
            }

            var entryCounter = 0
            val headerRegex = Regex("""^(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2}:\d{2})\s+([a-zA-Z0-9_-]+).*""")

            for (block in blocks) {
                if (block.isEmpty()) continue
                val headerLine = block.firstOrNull { headerRegex.matches(it.trim()) } ?: continue
                val match = headerRegex.find(headerLine.trim()) ?: continue
                val date = match.groupValues[1]
                val time = match.groupValues[2]
                val tag = match.groupValues[3]
                val timestamp = "$date $time"
                entryCounter++
                val id = "${tag}_${date}_${time}_${entryCounter}"

                var pkg = ""
                var proc = ""
                var pid = ""
                var subject = ""
                val errorLines = mutableListOf<String>()

                for (l in block) {
                    val trimmed = l.trim()
                    if (trimmed.startsWith("Process:")) {
                        proc = trimmed.removePrefix("Process:").trim()
                    } else if (trimmed.startsWith("Package:")) {
                        pkg = trimmed.removePrefix("Package:").trim().split(" ").firstOrNull() ?: ""
                    } else if (trimmed.startsWith("PID:")) {
                        pid = trimmed.removePrefix("PID:").trim()
                    } else if (trimmed.startsWith("Subject:")) {
                        subject = trimmed.removePrefix("Subject:").trim()
                    } else if (trimmed.isNotBlank() &&
                        !trimmed.startsWith("SystemUptimeMs:") &&
                        !trimmed.startsWith("Build:") &&
                        !trimmed.startsWith("Timestamp:") &&
                        !trimmed.startsWith("UID:") &&
                        !trimmed.startsWith("Frozen:") &&
                        !trimmed.startsWith("Flags:") &&
                        !trimmed.startsWith("Foreground:") &&
                        !trimmed.startsWith("Process-Runtime:") &&
                        !trimmed.startsWith("Crash-Handler:") &&
                        !trimmed.startsWith("Loading-Progress:") &&
                        !trimmed.startsWith("Dropped-Count:")
                    ) {
                        errorLines.add(trimmed)
                    }
                }

                if (pkg.isBlank() && proc.isNotBlank()) pkg = proc
                if (pkg.isBlank()) pkg = "android.system"

                val snippet = if (subject.isNotBlank()) {
                    subject
                } else {
                    errorLines.firstOrNull { it.contains("Exception") || it.contains("Error") || it.contains("signal") }
                        ?: errorLines.firstOrNull()
                        ?: "$tag detected"
                }

                val fullSnippet = block.joinToString("\n")

                incidents.add(
                    AndroidCrashIncident(
                        id = id,
                        tag = tag,
                        timestamp = timestamp,
                        packageName = pkg,
                        processName = proc,
                        pid = pid,
                        subject = subject,
                        stackTraceSnippet = snippet,
                        fullLog = if (fullSnippet.isNotBlank()) fullSnippet else "[Log detail kosong untuk $id]"
                    )
                )
            }

            // Urutkan berdasarkan waktu terbaru (descending)
            incidents.sortByDescending { it.timestamp }
        } catch (e: Exception) {
            // Return empty list on failure
        }
        incidents.take(30)
    }

    internal fun candidateDaemonLogPaths(): List<String> = listOf(
        "/data/adb/lynx/lynxd.log",
        "/data/local/tmp/lynxd.log",
        "/data/adb/modules/Lynx/logs/lynxd.log",
        "/storage/emulated/0/Lynx/Lynx.log"
    )

    internal fun filterDaemonLogLines(lines: List<String>, filter: String): List<String> =
        when (filter.uppercase(Locale.ROOT)) {
            "ERRORS" -> lines.filter { it.contains("error", ignoreCase = true) || it.contains("fail", ignoreCase = true) || it.contains("warn", ignoreCase = true) }
            "PROFILE" -> lines.filter { it.contains("profile", ignoreCase = true) || it.contains("peralihan", ignoreCase = true) || it.contains("boost", ignoreCase = true) }
            "CHARGING" -> lines.filter { it.contains("charg", ignoreCase = true) || it.contains("pengisian", ignoreCase = true) || it.contains("battery", ignoreCase = true) }
            else -> lines
        }

    suspend fun readLynxDaemonLogs(filter: String = "ALL"): List<String> = withContext(Dispatchers.IO) {
        try {
            val candidates = candidateDaemonLogPaths()
            val target = candidates.firstOrNull { path ->
                Shell.cmd("[ -s '$path' ]").exec().isSuccess
            } ?: candidates.firstOrNull { path ->
                Shell.cmd("[ -f '$path' ]").exec().isSuccess
            } ?: candidates.last()

            val lines = Shell.cmd("tail -n 400 '$target' 2>/dev/null").exec().out
            if (lines.isEmpty()) {
                return@withContext listOf("[Log daemon lynxd masih kosong atau file belum dibuat]")
            }

            filterDaemonLogLines(lines, filter)
        } catch (e: Exception) {
            listOf("[Gagal membaca log daemon: ${e.message}]")
        }
    }

    suspend fun generateDiagnosticZip(context: Context): String? = withContext(Dispatchers.IO) {
        try {
            val diagDir = File("/storage/emulated/0/Lynx/Diagnostics")
            if (!diagDir.exists()) {
                diagDir.mkdirs()
            }
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val zipFile = File(diagDir, "Lynx_Diag_Report_$timeStamp.zip")

            val bootReason = Shell.cmd("getprop sys.boot.reason; getprop sys.boot.reason.last; getprop ro.boot.bootreason; uptime").exec().out.joinToString("\n")
            val lastKmsg = Shell.cmd("dumpsys dropbox --print SYSTEM_LAST_KMSG 2>/dev/null || cat /sys/fs/pstore/console-ramoops-0 2>/dev/null").exec().out.joinToString("\n")
            val dropboxCrashes = Shell.cmd("dumpsys dropbox 2>/dev/null | tail -n 60").exec().out.joinToString("\n")
            val daemonLogTarget = candidateDaemonLogPaths().firstOrNull { path ->
                Shell.cmd("[ -s '$path' ]").exec().isSuccess
            } ?: candidateDaemonLogPaths().last()
            val daemonLog = Shell.cmd("tail -n 500 '$daemonLogTarget' 2>/dev/null").exec().out.joinToString("\n")
            val dmesgSnapshot = Shell.cmd("dmesg 2>/dev/null | tail -n 500").exec().out.joinToString("\n")
            val lynxdBin = LynxSystemControlRepository.resolveNetworkBinary()
            val hardwareSpec = if (lynxdBin != null) {
                Shell.cmd("'$lynxdBin' status --json 2>/dev/null || getprop").exec().out.joinToString("\n")
            } else {
                Shell.cmd("getprop").exec().out.joinToString("\n")
            }

            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun addEntry(name: String, content: String) {
                    val entry = ZipEntry(name)
                    zos.putNextEntry(entry)
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }

                addEntry("00_BOOT_REASON_AND_UPTIME.txt", bootReason)
                addEntry("01_KERNEL_LAST_KMSG.txt", lastKmsg)
                addEntry("02_ANDROID_DROPBOX_CRASHES.txt", dropboxCrashes)
                addEntry("03_LYNX_DAEMON.log", daemonLog)
                addEntry("04_DMESG_SNAPSHOT.txt", dmesgSnapshot)
                addEntry("05_DEVICE_TELEMETRY.json", hardwareSpec)
            }

            Shell.cmd("chmod 666 '${zipFile.absolutePath}' 2>/dev/null").exec()
            zipFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    suspend fun generateQuickSummary(): String = withContext(Dispatchers.IO) {
        try {
            val model = Shell.cmd("getprop ro.product.model").exec().out.firstOrNull()?.trim() ?: "Android"
            val os = Shell.cmd("getprop ro.build.version.release").exec().out.firstOrNull()?.trim() ?: ""
            val kernel = Shell.cmd("uname -r").exec().out.firstOrNull()?.trim() ?: ""
            val bootReason = Shell.cmd("getprop sys.boot.reason").exec().out.firstOrNull()?.trim() ?: "Normal"
            val uptime = Shell.cmd("uptime").exec().out.firstOrNull()?.trim() ?: ""

            """
            ════════════════════════════════════════════
            📊 LYNX FORENSIC & DIAGNOSTIC SUMMARY
            ════════════════════════════════════════════
            • Perangkat    : $model (Android $os)
            • Kernel       : $kernel
            • Uptime       : $uptime
            • Boot Reason  : $bootReason
            • Panic State  : ${if (bootReason.contains("panic", ignoreCase = true) || bootReason.contains("watchdog", ignoreCase = true)) "⚠️ KERNEL PANIC / WATCHDOG DETECTED" else "✅ NORMAL BOOT"}
            • Generated At : ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}
            ════════════════════════════════════════════
            """.trimIndent()
        } catch (e: Exception) {
            "Gagal menghasilkan ringkasan: ${e.message}"
        }
    }
}
