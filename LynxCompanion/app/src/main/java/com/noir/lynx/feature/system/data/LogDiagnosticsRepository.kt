package com.noir.lynx.feature.system.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxSystemControlRepository
import com.noir.lynx.feature.deviceinfo.data.DeviceInfoSnapshotCollector
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.KernelPanicDetails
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

data class DiagnosticZipResult(
    val cacheFile: File,
    val displayLocation: String,
    val sizeBytes: Long,
    val entryCount: Int,
    val savedToDownloads: Boolean
)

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

    private const val MAX_ENTRY_BYTES = 1_200_000

    private fun capUtf8(raw: String, maxBytes: Int = MAX_ENTRY_BYTES): String {
        val redacted = LynxFeedbackClient.redactSecrets(raw)
        val bytes = redacted.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return redacted
        return String(bytes, 0, maxBytes, Charsets.UTF_8) +
            "\n\n[... dipotong otomatis di ${maxBytes / 1024} KB agar arsip tetap ringan ...]"
    }

    private fun resolveDiagnosticZipTarget(context: Context): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Lynx_Diag_Report_$timeStamp.zip"
        val cacheDir = File(context.cacheDir, "diagnostics")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        // Keep only the 3 most recent cached archives so app cache stays tiny.
        runCatching {
            cacheDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { it.delete() }
        }
        return File(cacheDir, fileName)
    }

    private fun saveCopyToDownloads(context: Context, sourceZip: File): String? {
        return runCatching {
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
                val dst = File(dl, sourceZip.name)
                sourceZip.copyTo(dst, overwrite = true)
                "Download/${sourceZip.name}"
            }
        }.getOrNull()
    }

    /**
     * Generates a complete, redacted-safe diagnostic archive and returns rich metadata
     * including live progress callbacks (`fraction 0..1`, `step`, `totalSteps`, `label`)
     * and the exact human-readable save path (preferring `Download/<file>.zip`).
     */
    suspend fun buildDiagnosticZipDetailed(
        context: Context,
        includeFullDevicePassport: Boolean = true,
        mirrorToDownloads: Boolean = true,
        onProgress: ((fraction: Float, step: Int, totalSteps: Int, label: String) -> Unit)? = null
    ): DiagnosticZipResult? = withContext(Dispatchers.IO) {
        try {
            val english = AppLocale.isEnglish(context)
            val totalSteps = if (includeFullDevicePassport) 15 else 4
            val zipFile = resolveDiagnosticZipTarget(context)
            val warnings = mutableListOf<String>()

            onProgress?.invoke(0.06f, 1, totalSteps, if (english) "Reading kernel & crash logs..." else "Membaca log kernel & crash...")
            val bootReason = Shell.cmd(
                "getprop sys.boot.reason; getprop sys.boot.reason.last; getprop ro.boot.bootreason; uname -a; uptime"
            ).exec().out.joinToString("\n")
            val lastKmsg = Shell.cmd(
                "dumpsys dropbox --print SYSTEM_LAST_KMSG 2>/dev/null || " +
                    "cat /sys/fs/pstore/console-ramoops-0 2>/dev/null || " +
                    "cat /sys/fs/pstore/dmesg-ramoops-0 2>/dev/null || " +
                    "cat /proc/last_kmsg 2>/dev/null"
            ).exec().out.joinToString("\n")
            val dropboxIndex = Shell.cmd("dumpsys dropbox 2>/dev/null | tail -n 120").exec().out.joinToString("\n")

            val crashIncidents = runCatching { readAndroidCrashes() }.getOrElse { err ->
                warnings += "Android crashes read failed: ${err.message}"
                emptyList()
            }
            val fullCrashDump = if (crashIncidents.isEmpty()) {
                "[No dropbox crash/ANR/system_server_crash/watchdog records found]"
            } else {
                buildString {
                    appendLine("Total recorded incidents (latest ${crashIncidents.size}): ${crashIncidents.size}")
                    appendLine()
                    crashIncidents.forEachIndexed { idx, inc ->
                        appendLine("================ INCIDENT #${idx + 1}: ${inc.tag} ================")
                        appendLine("Timestamp : ${inc.timestamp}")
                        appendLine("Package   : ${inc.packageName}")
                        appendLine("Process   : ${inc.processName} (PID: ${inc.pid})")
                        if (inc.subject.isNotBlank()) appendLine("Subject   : ${inc.subject}")
                        appendLine("--- Log ---")
                        appendLine(inc.fullLog)
                        appendLine()
                    }
                }
            }

            onProgress?.invoke(0.18f, 2, totalSteps, if (english) "Collecting engine log, dmesg & logcat..." else "Mengumpulkan log mesin, dmesg & logcat...")
            val daemonLogTarget = candidateDaemonLogPaths().firstOrNull { path ->
                Shell.cmd("[ -s '$path' ]").exec().isSuccess
            } ?: candidateDaemonLogPaths().last()
            val daemonLog = Shell.cmd("tail -n 1000 '$daemonLogTarget' 2>/dev/null").exec().out.joinToString("\n")
            val dmesgSnapshot = Shell.cmd("dmesg 2>/dev/null | tail -n 1000").exec().out.joinToString("\n")
            val logcatRecent = Shell.cmd("logcat -d -v threadtime -t 1200 2>/dev/null").exec().out.joinToString("\n")

            val configJson = Shell.cmd(
                "if [ -s /data/adb/modules/Lynx/config.json ]; then cat /data/adb/modules/Lynx/config.json; " +
                    "elif [ -s /data/adb/lynx/config.json ]; then cat /data/adb/lynx/config.json; fi"
            ).exec().out.joinToString("\n")
            val appRulesJson = Shell.cmd(
                "if [ -s /data/adb/lynx/app_rules.json ]; then cat /data/adb/lynx/app_rules.json; fi"
            ).exec().out.joinToString("\n")

            val lynxdBin = LynxSystemControlRepository.resolveNetworkBinary()
            val hardwareSpec = if (lynxdBin != null) {
                Shell.cmd("'$lynxdBin' status --json 2>/dev/null || getprop").exec().out.joinToString("\n")
            } else {
                Shell.cmd("getprop").exec().out.joinToString("\n")
            }

            val passport = if (includeFullDevicePassport) {
                runCatching {
                    DeviceInfoSnapshotCollector.collectFullRedactedPassport(
                        context = context,
                        english = english,
                        includeApps = true,
                        includeKernelDump = true,
                        onProgress = { done, pTotal, label ->
                            val frac = 0.22f + (done.toFloat() / pTotal.coerceAtLeast(1).toFloat()) * 0.62f
                            onProgress?.invoke(
                                frac.coerceIn(0.22f, 0.85f),
                                (2 + done).coerceAtMost(totalSteps - 2),
                                totalSteps,
                                if (english) "Device info: $label" else "Info perangkat: $label"
                            )
                        }
                    )
                }.onFailure { err ->
                    warnings += "Device Passport collector failed: ${err.message}"
                }.getOrNull()
            } else {
                null
            }
            if (passport != null) warnings.addAll(passport.warnings)

            val summary = buildString {
                appendLine("===================================================")
                appendLine("LYNX DIAGNOSTIC & FORENSIC PACKAGE")
                appendLine("===================================================")
                appendLine("App Version    : Lynx v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Module Version : ${BuildConfig.MODULE_VERSION_NAME} (rev ${BuildConfig.BUNDLED_LYNXD_REV})")
                appendLine("Generated At   : ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())}")
                appendLine("Crash Entries  : ${crashIncidents.size}")
                appendLine("Daemon Log Src : $daemonLogTarget")
                if (passport != null) {
                    appendLine("Device Passport: ${passport.okTabs}/${passport.totalTabs} tabs (redacted-safe)")
                } else {
                    appendLine("Device Passport: skipped")
                }
                appendLine("Privacy Mode   : Secrets, tokens, IMEI/IMSI/serial/MAC/WAN IP redacted")
                appendLine()
                appendLine("--- Boot Reason & Uptime ---")
                appendLine(bootReason)
            }

            onProgress?.invoke(0.90f, totalSteps - 1, totalSteps, if (english) "Compressing ZIP archive..." else "Mengemas arsip ZIP...")
            var entryCount = 0
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun addEntry(name: String, content: String) {
                    val entry = ZipEntry(name)
                    zos.putNextEntry(entry)
                    zos.write(capUtf8(content).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    entryCount++
                }

                addEntry("00_REPORT_SUMMARY.txt", summary)
                addEntry("01_KERNEL_LAST_KMSG.txt", lastKmsg.ifBlank { "[Tidak ada log last_kmsg / ramoops tersimpan]" })
                addEntry("02_ANDROID_DROPBOX_INDEX.txt", dropboxIndex.ifBlank { "[Dropbox kosong atau tidak dapat diakses]" })
                addEntry("02b_ANDROID_CRASHES_AND_ANR.txt", fullCrashDump)
                addEntry("03_LYNX_DAEMON.log", daemonLog.ifBlank { "[Log daemon lynxd kosong]" })
                addEntry("04_DMESG_SNAPSHOT.txt", dmesgSnapshot.ifBlank { "[dmesg kosong atau tidak dapat diakses]" })
                addEntry("05_LOGCAT_RECENT.txt", logcatRecent.ifBlank { "[logcat kosong atau tidak dapat diakses]" })
                addEntry("06_LYNX_CONFIG_REDACTED.json", configJson.ifBlank { "{}" })
                addEntry("06b_LYNX_APP_RULES_REDACTED.json", appRulesJson.ifBlank { "{}" })
                addEntry("07_DEVICE_TELEMETRY.json", hardwareSpec)
                if (passport != null) {
                    addEntry("08_DEVICE_PASSPORT_FULL.md", passport.markdown)
                    addEntry("08b_DEVICE_PASSPORT_FULL.json", passport.json)
                }
                addEntry(
                    "09_COLLECTOR_WARNINGS.txt",
                    if (warnings.isEmpty()) "[No warnings — all probes completed cleanly]"
                    else warnings.joinToString("\n")
                )
            }

            onProgress?.invoke(0.96f, totalSteps, totalSteps, if (english) "Saving archive..." else "Menyimpan arsip...")
            val downloadsLabel = if (mirrorToDownloads) saveCopyToDownloads(context, zipFile) else null
            // Also keep a best-effort mirror under /sdcard/Lynx/Diagnostics/ when root is available.
            val publicMirrored = runCatching {
                val publicCopy = "/storage/emulated/0/Lynx/Diagnostics/${zipFile.name}"
                val res = Shell.cmd(
                    "mkdir -p /storage/emulated/0/Lynx/Diagnostics 2>/dev/null && " +
                        "cp -f '${zipFile.absolutePath}' '$publicCopy' 2>/dev/null && " +
                        "chmod 640 '$publicCopy' 2>/dev/null && echo OK"
                ).exec()
                if (res.out.any { it.trim() == "OK" }) "/sdcard/Lynx/Diagnostics/${zipFile.name}" else null
            }.getOrNull()

            val displayPath = downloadsLabel ?: publicMirrored ?: zipFile.name
            onProgress?.invoke(1.0f, totalSteps, totalSteps, if (english) "Done" else "Selesai")
            DiagnosticZipResult(
                cacheFile = zipFile,
                displayLocation = displayPath,
                sizeBytes = zipFile.length(),
                entryCount = entryCount,
                savedToDownloads = downloadsLabel != null
            )
        } catch (e: Exception) {
            android.util.Log.e("LynxDiag", "buildDiagnosticZipDetailed failed", e)
            null
        }
    }

    suspend fun buildDiagnosticZip(
        context: Context,
        includeFullDevicePassport: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): File? = buildDiagnosticZipDetailed(
        context = context,
        includeFullDevicePassport = includeFullDevicePassport,
        mirrorToDownloads = true,
        onProgress = onProgress?.let { cb -> { _, _, _, label -> cb(label) } }
    )?.cacheFile

    suspend fun generateDiagnosticZip(context: Context): String? =
        buildDiagnosticZip(context, includeFullDevicePassport = true)?.absolutePath

    suspend fun generateQuickSummary(): String = withContext(Dispatchers.IO) {
        try {
            val model = Shell.cmd("getprop ro.product.model").exec().out.firstOrNull()?.trim() ?: "Android"
            val os = Shell.cmd("getprop ro.build.version.release").exec().out.firstOrNull()?.trim() ?: ""
            val kernel = Shell.cmd("uname -r").exec().out.firstOrNull()?.trim() ?: ""
            val bootReason = Shell.cmd("getprop sys.boot.reason").exec().out.firstOrNull()?.trim() ?: "Normal"
            val uptime = Shell.cmd("uptime").exec().out.firstOrNull()?.trim() ?: ""

            """
            ════════════════════════════════════════════
            LYNX FORENSIC & DIAGNOSTIC SUMMARY
            ════════════════════════════════════════════
            • Perangkat    : $model (Android $os)
            • Kernel       : $kernel
            • Uptime       : $uptime
            • Boot Reason  : $bootReason
            • Panic State  : ${if (bootReason.contains("panic", ignoreCase = true) || bootReason.contains("watchdog", ignoreCase = true)) "KERNEL PANIC / WATCHDOG DETECTED" else "NORMAL BOOT"}
            • Generated At : ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}
            ════════════════════════════════════════════
            """.trimIndent()
        } catch (e: Exception) {
            "Gagal menghasilkan ringkasan: ${e.message}"
        }
    }
}
