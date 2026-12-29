package com.noir.lynx.feature.system.data

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.feature.deviceinfo.data.DeviceInfoSnapshotCollector
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.CollectorProbeStatus
import com.noir.lynx.feature.system.model.CollectorStatus
import com.noir.lynx.feature.system.model.DeviceExportSummary
import com.noir.lynx.feature.system.model.DmesgEntry
import com.noir.lynx.feature.system.model.ForensicSummarySnapshot
import com.noir.lynx.feature.system.model.HardwareEventEntry
import com.noir.lynx.feature.system.model.KernelHealthBundle
import com.noir.lynx.feature.system.model.KernelPanicDetails
import com.noir.lynx.feature.system.model.LiveRecordingState
import com.noir.lynx.feature.system.model.LmkKillEntry
import com.noir.lynx.feature.system.model.LogcatBufferSize
import com.noir.lynx.feature.system.model.LogcatEntry
import com.noir.lynx.feature.system.model.LogcatLevel
import com.noir.lynx.feature.system.model.LogcatSaveResult
import com.noir.lynx.feature.system.model.LynxLogSource
import com.noir.lynx.feature.system.model.PsiMetrics
import com.noir.lynx.feature.system.model.SavedLogFile
import com.noir.lynx.feature.system.model.SelinuxDenialSummary
import com.noir.lynx.feature.system.model.TimelineEvent
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DiagnosticZipResult(
    val cacheFile: File,
    val displayLocation: String,
    val sizeBytes: Long,
    val entryCount: Int,
    val savedToDownloads: Boolean,
    val usedFallbackPath: Boolean = false
)

/**
 * LogDiagnosticsRepository — Master Engine for Categorized System & Kernel Forensics.
 *
 * Security & Reliability Guarantees:
 * - Every dynamic shell argument and path is quoted via ShellEscape.quote(...).
 * - Presets use grep -iE (validated regex); free-text queries without regex fall back to grep -iF.
 * - Kernel panic & last_kmsg always inspect dropbox, /sys/fs/pstore/ entries, and /proc/last_kmsg
 *   regardless of dropbox exit code.
 * - Sensitive tokens, IMEI/IMSI/serial, MAC/BSSID, and public IPv4 addresses are redacted on export.
 * - Memory usage is bounded via per-entry caps and streaming ZIP + SHA-256 hashing.
 */
object LogDiagnosticsRepository {

    private const val MAX_ENTRY_BYTES = 1_200_000
    private const val MAX_LOGCAT_ZIP_BYTES = 2_000_000
    private const val MAX_INCIDENT_LOG_BYTES = 64 * 1024
    private const val MAX_LIVE_RECORD_BYTES = 25L * 1024L * 1024L
    private const val PREFS_LOG_SAVES = "lynx_log_saves"
    private const val KEY_SAVED_INDEX = "saved_logcat_index_v1"
    private const val KEY_LAST_SIG = "last_logcat_save_sig"

    private val DROPBOX_TAGS = listOf(
        "system_app_crash",
        "system_app_anr",
        "system_server_crash",
        "system_server_anr",
        "system_app_native_crash",
        "SYSTEM_TOMBSTONE",
        "SYSTEM_TOMBSTONE_PROTO",
        "SYSTEM_LAST_KMSG",
        "SYSTEM_BOOT",
        "SYSTEM_AUDIT",
        "data_app_crash",
        "data_app_anr",
        "data_app_native_crash",
        "watchdog"
    )

    // Pre-compiled redaction regexes
    private val IDENTIFIER_ASSIGN_REGEX = Regex(
        """(?i)\b(imei|imsi|iccid|meid|serialno|ro\.serialno|ro\.boot\.serialno|android_id|ssaid|bssid|mac_addr|wifi_mac|bt_mac|device_id|subscriber_id|phone_number|msisdn)\s*([:=])\s*("?)[^\s",;}\]]+\3"""
    )
    private val MAC_REGEX = Regex("""\b([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b""")
    private val IPV4_REGEX = Regex("""\b(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})\b""")
    private val SERIAL_PROP_LINE_REGEX = Regex("""(?im)^(\[(?:ro\.serialno|ro\.boot\.serialno|ril\.serialnumber|gsm\.sim\.operator\.alpha|persist\.radio\.imei[^\]]*)\]:\s*\[)[^\]]*(\].*)$""")

    private val LOGCAT_LINE_REGEX = Regex(
        """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3,6})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+(.*?):\s?(.*)$"""
    )
    private val DMESG_WALL_REGEX = Regex("""^\[\s*([A-Za-z]{3}\s+[A-Za-z]{3}\s+\d+\s+\d{2}:\d{2}:\d{2}\s+\d{4})\s*\]\s*(.*)$""")
    private val DMESG_BOOT_REGEX = Regex("""^\[\s*(\d+\.\d+)\s*\]\s*(.*)$""")
    private val AVC_REGEX = Regex(
        """avc:\s*denied\s*\{\s*([^}]+)\s*\}.*?scontext=u:[^:]+:([^:\s]+).*?tcontext=u:[^:]+:([^:\s]+).*?tclass=([^\s]+)"""
    )
    private val DROPBOX_HEADER_REGEX = Regex("""^(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2}:\d{2})\s+([a-zA-Z0-9_.-]+).*""")
    private val EXIT_INFO_HEADER_REGEX = Regex("""ApplicationExitInfo\(#\d+\):""")
    private val SHELL_SAFE_REGEX_CHARS = Regex("""[\x00-\x08\x0B\x0C\x0E-\x1F]""")

    private val logIdCounter = AtomicLong(1L)

    // Recording session scope (survives navigation inside app until stopped or OS kills process)
    private val recordingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordingJob: Job? = null
    private val _liveRecordingState = MutableStateFlow(LiveRecordingState())
    val liveRecordingState: StateFlow<LiveRecordingState> = _liveRecordingState.asStateFlow()

    @Volatile
    private var cachedPidMap: Map<String, String> = emptyMap()
    @Volatile
    private var cachedPidMapTimeMs: Long = 0L

    // ── Security & Redaction Helpers ─────────────────────────────────────────

    fun redactForensicText(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = LynxFeedbackClient.redactSecrets(raw)
        out = SERIAL_PROP_LINE_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]${m.groupValues[2]}" }
        out = IDENTIFIER_ASSIGN_REGEX.replace(out) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]}[REDACTED]${m.groupValues[3]}"
        }
        out = MAC_REGEX.replace(out) { m ->
            val v = m.value.lowercase(Locale.ROOT)
            if (v == "00:00:00:00:00:00" || v == "ff:ff:ff:ff:ff:ff") m.value else "[MAC_REDACTED]"
        }
        out = IPV4_REGEX.replace(out) { m ->
            val o1 = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val o2 = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            val o3 = m.groupValues[3].toIntOrNull() ?: return@replace m.value
            val o4 = m.groupValues[4].toIntOrNull() ?: return@replace m.value
            if (o1 > 255 || o2 > 255 || o3 > 255 || o4 > 255) return@replace m.value
            val isPrivateOrLoopback = (o1 == 10) ||
                (o1 == 127) ||
                (o1 == 0 && o2 == 0 && o3 == 0 && o4 == 0) ||
                (o1 == 192 && o2 == 168) ||
                (o1 == 172 && o2 in 16..31) ||
                (o1 == 169 && o2 == 254)
            // Keep version-like strings out only loosely: real public IPv4 is masked
            if (isPrivateOrLoopback) m.value else "[IP_REDACTED]"
        }
        return out
    }

    private fun isDefaultEnglish(): Boolean =
        Locale.getDefault().language.equals("en", ignoreCase = true)

    private fun formatUptimeLabel(english: Boolean): String {
        val totalMin = (SystemClock.elapsedRealtime() / 60_000L).coerceAtLeast(0L)
        val days = totalMin / (24L * 60L)
        val hours = (totalMin % (24L * 60L)) / 60L
        val mins = totalMin % 60L
        return when {
            days > 0L -> if (english) "Up ${days}d ${hours}h" else "Aktif ${days} hr ${hours} jam"
            hours > 0L -> if (english) "Up ${hours}h ${mins}m" else "Aktif ${hours} jam ${mins} mnt"
            else -> if (english) "Up ${mins}m" else "Aktif ${mins} mnt"
        }
    }

    private fun capUtf8(
        raw: String,
        maxBytes: Int = MAX_ENTRY_BYTES,
        english: Boolean = isDefaultEnglish()
    ): String {
        val redacted = redactForensicText(raw)
        val bytes = redacted.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return redacted
        // Safely avoid splitting a multi-byte UTF-8 sequence at the boundary
        var end = maxBytes
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        val note = if (english) {
            "\n\n[... trimmed at ${maxBytes / 1024} KB to keep the archive light ...]"
        } else {
            "\n\n[... dipotong otomatis di ${maxBytes / 1024} KB agar arsip tetap ringan ...]"
        }
        return String(bytes, 0, end, Charsets.UTF_8) + note
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }

    private fun nowStampCompact(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun nowHuman(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun runShellOut(cmd: String): List<String> =
        runCatching { Shell.cmd(cmd).exec().out }.getOrDefault(emptyList())

    // ── Preserved Public/Internal API (Required by Tests & Callers) ──────────

    internal fun candidateDaemonLogPaths(): List<String> = listOf(
        "/data/adb/lynx/lynxd.log",
        "/data/local/tmp/lynxd.log",
        "/data/adb/modules/Lynx/logs/lynxd.log",
        "/storage/emulated/0/Lynx/Lynx.log"
    )

    internal fun filterDaemonLogLines(lines: List<String>, filter: String): List<String> =
        when (filter.uppercase(Locale.ROOT)) {
            "ERRORS" -> lines.filter {
                it.contains("error", ignoreCase = true) ||
                    it.contains("fail", ignoreCase = true) ||
                    it.contains("warn", ignoreCase = true)
            }
            "PROFILE" -> lines.filter {
                it.contains("profile", ignoreCase = true) ||
                    it.contains("peralihan", ignoreCase = true) ||
                    it.contains("boost", ignoreCase = true)
            }
            "CHARGING" -> lines.filter {
                it.contains("charg", ignoreCase = true) ||
                    it.contains("pengisian", ignoreCase = true) ||
                    it.contains("battery", ignoreCase = true)
            }
            else -> lines
        }

    // ── 1. Boot Reason, PStore & Last Kmsg (Fixes || Bug) ────────────────────

    private fun readAllBootKmsgSources(english: Boolean = isDefaultEnglish()): Pair<String, String> {
        val sourcesUsed = mutableListOf<String>()
        val combined = StringBuilder()

        // Always inspect Dropbox SYSTEM_LAST_KMSG
        val dropboxOut = runShellOut("dumpsys dropbox --print SYSTEM_LAST_KMSG 2>/dev/null")
        val dropboxText = dropboxOut.joinToString("\n").trim()
        val hasDropboxEntries = dropboxText.isNotBlank() &&
            !dropboxText.contains("Drop box contents: 0 entries", ignoreCase = true) &&
            !dropboxText.contains("No entries", ignoreCase = true)
        if (hasDropboxEntries) {
            sourcesUsed += if (english) "Crash archive" else "Arsip sistem"
            combined.appendLine("=== DROPBOX: SYSTEM_LAST_KMSG ===")
            combined.appendLine(dropboxText.take(262_144))
            combined.appendLine()
        }

        // ALWAYS inspect ALL /sys/fs/pstore/* entries (even if dropbox returned exit 0 with 0 entries!)
        val pstoreFiles = runShellOut("ls -1 /sys/fs/pstore 2>/dev/null")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains('/') }
        var pstoreCount = 0
        for (name in pstoreFiles.take(12)) {
            val fullPath = "/sys/fs/pstore/$name"
            val qPath = ShellEscape.quote(fullPath)
            val content = runShellOut("tail -c 262144 $qPath 2>/dev/null").joinToString("\n").trim()
            if (content.isNotBlank()) {
                pstoreCount++
                combined.appendLine("=== PSTORE: $fullPath ===")
                combined.appendLine(content)
                combined.appendLine()
            }
        }
        if (pstoreCount > 0) {
            sourcesUsed += if (english) "Previous boot log ($pstoreCount)" else "Log boot sebelumnya ($pstoreCount)"
        }

        // ALWAYS inspect /proc/last_kmsg independently
        val lastKmsgOut = runShellOut("if [ -r /proc/last_kmsg ]; then tail -c 262144 /proc/last_kmsg 2>/dev/null; fi")
        val lastKmsgText = lastKmsgOut.joinToString("\n").trim()
        if (lastKmsgText.isNotBlank()) {
            sourcesUsed += if (english) "Kernel restart log" else "Log restart kernel"
            combined.appendLine("=== /proc/last_kmsg ===")
            combined.appendLine(lastKmsgText)
            combined.appendLine()
        }

        val sourceLabel = if (sourcesUsed.isEmpty()) {
            if (english) "System boot status" else "Status boot sistem"
        } else {
            sourcesUsed.joinToString(" + ")
        }
        return combined.toString().trim() to sourceLabel
    }

    suspend fun readKernelPanicDetails(english: Boolean = isDefaultEnglish()): KernelPanicDetails = withContext(Dispatchers.IO) {
        try {
            val propOut = runShellOut(
                "echo \"BR:\$(getprop sys.boot.reason)\"; " +
                    "echo \"BRL:\$(getprop sys.boot.reason.last)\"; " +
                    "echo \"RBR:\$(getprop ro.boot.bootreason)\"; " +
                    "echo \"HIST:\$(getprop persist.sys.boot.reason.history | head -n 4 | tr '\\n' ' ')\""
            )
            var bootReason = ""
            var bootReasonLast = ""
            var roBootReason = ""
            var history = ""
            for (line in propOut) {
                when {
                    line.startsWith("BR:") -> bootReason = line.removePrefix("BR:").trim()
                    line.startsWith("BRL:") -> bootReasonLast = line.removePrefix("BRL:").trim()
                    line.startsWith("RBR:") -> roBootReason = line.removePrefix("RBR:").trim()
                    line.startsWith("HIST:") -> history = line.removePrefix("HIST:").trim()
                }
            }

            val (rawMerged, sourceLabel) = readAllBootKmsgSources(english)
            val hasRaw = rawMerged.isNotBlank()
            val reasonBlob = "$bootReason $bootReasonLast $roBootReason".lowercase(Locale.ROOT)
            val hasPanicInLog = rawMerged.contains("Kernel panic", ignoreCase = true) ||
                rawMerged.contains("Internal error: Oops", ignoreCase = true) ||
                rawMerged.contains("Watchdog bark", ignoreCase = true) ||
                rawMerged.contains("watchdog bite", ignoreCase = true)
            val isAbnormal = hasPanicInLog ||
                reasonBlob.contains("panic") ||
                reasonBlob.contains("watchdog") ||
                reasonBlob.contains("wdt") ||
                reasonBlob.contains("crash") ||
                reasonBlob.contains("oops") ||
                reasonBlob.contains("die") ||
                reasonBlob.contains("kp") ||
                reasonBlob.contains("reboot,recovery")

            val displayReason = bootReason.ifBlank { roBootReason.ifBlank { "Normal" } }
            val fullLog = if (hasRaw) {
                rawMerged
            } else {
                buildString {
                    if (english) {
                        appendLine("No previous crash or forced-restart log was stored.")
                        appendLine("Boot reason : $displayReason")
                        if (bootReasonLast.isNotBlank()) appendLine("Previous    : $bootReasonLast")
                        if (history.isNotBlank()) appendLine("History     : $history")
                    } else {
                        appendLine("Tidak ada catatan crash atau restart paksa dari boot sebelumnya.")
                        appendLine("Alasan boot : $displayReason")
                        if (bootReasonLast.isNotBlank()) appendLine("Sebelumnya  : $bootReasonLast")
                        if (history.isNotBlank()) appendLine("Riwayat     : $history")
                    }
                }.trim()
            }

            val pcMatch = Regex("""pc\s*:\s*([a-zA-Z0-9_+/]+)""").find(rawMerged)
            val panicMatch = Regex("""Kernel panic[^\n]*""").find(rawMerged)
            val oopsMatch = Regex("""Internal error:\s*Oops[^\n]*""").find(rawMerged)
            val signature = when {
                panicMatch != null -> panicMatch.value.take(96)
                oopsMatch != null -> oopsMatch.value.take(96)
                pcMatch != null -> "PC: ${pcMatch.groupValues[1]}"
                isAbnormal -> {
                    val base = if (english) "Boot reason: $displayReason" else "Alasan boot: $displayReason"
                    if (bootReasonLast.isNotBlank()) "$base · ${if (english) "prev" else "sebelumnya"}: $bootReasonLast" else base
                }
                else -> if (english) {
                    "Last boot was normal — no forced-restart record."
                } else {
                    "Boot terakhir normal — tidak ada catatan restart paksa."
                }
            }

            KernelPanicDetails(
                bootReason = displayReason,
                bootReasonLast = bootReasonLast,
                isAbnormalReboot = isAbnormal,
                panicSignature = signature,
                timestamp = nowHuman(),
                fullLog = fullLog,
                logSource = sourceLabel,
                isLoading = false,
                hasRawLog = hasRaw
            )
        } catch (e: Exception) {
            android.util.Log.w("LynxDiag", "readKernelPanicDetails failed", e)
            KernelPanicDetails(
                bootReason = if (english) "Unavailable" else "Tidak terbaca",
                panicSignature = if (english) "Could not read restart status." else "Gagal membaca status restart.",
                fullLog = if (english) "Restart details are currently unavailable." else "Detail restart belum dapat dibaca saat ini.",
                logSource = if (english) "Unavailable" else "Tidak tersedia",
                isLoading = false,
                hasRawLog = false
            )
        }
    }

    // ── 2. Dropbox (14 tags), Tombstones, ANR & Exit Info ────────────────────

    private fun plainSummaryForIncident(
        tag: String,
        subject: String,
        snippet: String,
        english: Boolean = isDefaultEnglish()
    ): String {
        val lowTag = tag.lowercase(Locale.ROOT)
        return when {
            lowTag.contains("tombstone") || lowTag.contains("native") ->
                (if (english) "Native library crash (C/C++). " else "Crash pustaka native (C/C++). ") + snippet.take(120)
            lowTag.contains("anr") ->
                (if (english) "App stopped responding for over 5 seconds. " else "Aplikasi tidak merespons >5 detik. ") +
                    (subject.ifBlank { snippet }).take(120)
            lowTag == "exit_info" ->
                (if (english) "Process was closed by the system. " else "Proses ditutup oleh sistem. ") + snippet.take(120)
            lowTag.contains("watchdog") ->
                (if (english) "System watchdog timeout. " else "Layanan sistem melewati batas waktu respons. ") + snippet.take(120)
            lowTag.contains("system_server") ->
                (if (english) "Core Android service failure. " else "Kegagalan layanan inti Android. ") + snippet.take(120)
            lowTag.contains("system_boot") ->
                if (english) "System boot record." else "Catatan boot sistem."
            lowTag.contains("system_audit") ->
                if (english) "System permission audit record." else "Catatan audit izin sistem."
            lowTag.contains("last_kmsg") ->
                if (english) "Kernel log saved before the last restart." else "Log kernel terakhir sebelum restart."
            else ->
                (if (english) "App closed unexpectedly (force close). " else "Aplikasi berhenti paksa (force close). ") + snippet.take(120)
        }
    }

    private fun readDropboxRawDump(tags: List<String> = DROPBOX_TAGS): String {
        val sb = StringBuilder()
        for (tag in tags) {
            val qTag = ShellEscape.quote(tag)
            if (tag == "SYSTEM_TOMBSTONE_PROTO") {
                // Binary protobuf: only record metadata index so output stays clean UTF-8 text.
                val meta = runShellOut("dumpsys dropbox $qTag 2>/dev/null | head -n 40")
                if (meta.isNotEmpty() && !meta.joinToString("\n").contains("0 entries", ignoreCase = true)) {
                    sb.appendLine("================ TAG: $tag (metadata only) ================")
                    sb.appendLine(meta.joinToString("\n"))
                    sb.appendLine()
                }
                continue
            }
            val out = runShellOut("dumpsys dropbox --print $qTag 2>/dev/null")
            val text = out.joinToString("\n").trim()
            if (text.isNotBlank() && !text.contains("Drop box contents: 0 entries", ignoreCase = true)) {
                sb.appendLine("================ TAG: $tag ================")
                sb.appendLine(text.take(200_000))
                sb.appendLine()
            }
        }
        return sb.toString().trim()
    }

    private fun parseDropboxIncidents(
        lines: List<String>,
        english: Boolean = isDefaultEnglish()
    ): List<AndroidCrashIncident> {
        val incidents = mutableListOf<AndroidCrashIncident>()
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

        var counter = 0
        for (block in blocks) {
            if (block.isEmpty()) continue
            val headerLine = block.firstOrNull { DROPBOX_HEADER_REGEX.matches(it.trim()) } ?: continue
            val match = DROPBOX_HEADER_REGEX.find(headerLine.trim()) ?: continue
            val date = match.groupValues[1]
            val time = match.groupValues[2]
            val tag = match.groupValues[3]
            // Skip non-incident informational tags in the Crash & ANR UI list (they stay in the ZIP).
            if (tag == "SYSTEM_BOOT" || tag == "SYSTEM_AUDIT" || tag == "SYSTEM_LAST_KMSG" || tag == "SYSTEM_TOMBSTONE_PROTO") {
                continue
            }

            counter++
            val timestamp = "$date $time"
            val id = "${tag}_${date}_${time}_$counter"
            var pkg = ""
            var proc = ""
            var pid = ""
            var subject = ""
            val errorLines = mutableListOf<String>()

            for (raw in block) {
                val t = raw.trim()
                when {
                    t.startsWith("Process:") -> proc = t.removePrefix("Process:").trim()
                    t.startsWith("Package:") -> pkg = t.removePrefix("Package:").trim().split(" ").firstOrNull().orEmpty()
                    t.startsWith("PID:") -> pid = t.removePrefix("PID:").trim()
                    t.startsWith("Cmdline:") && proc.isBlank() -> proc = t.removePrefix("Cmdline:").trim()
                    t.startsWith("Subject:") -> subject = t.removePrefix("Subject:").trim()
                    t.isNotBlank() &&
                        !t.startsWith("SystemUptimeMs:") &&
                        !t.startsWith("Build:") &&
                        !t.startsWith("Timestamp:") &&
                        !t.startsWith("UID:") &&
                        !t.startsWith("Frozen:") &&
                        !t.startsWith("Flags:") &&
                        !t.startsWith("Foreground:") &&
                        !t.startsWith("Process-Runtime:") &&
                        !t.startsWith("Crash-Handler:") &&
                        !t.startsWith("Loading-Progress:") &&
                        !t.startsWith("Dropped-Count:") -> errorLines.add(t)
                }
            }

            if (pkg.isBlank() && proc.isNotBlank()) pkg = proc.substringBefore(':')
            if (pkg.isBlank()) pkg = "android"
            val snippet = when {
                subject.isNotBlank() -> subject
                else -> errorLines.firstOrNull {
                    it.contains("Exception") || it.contains("Error") || it.contains("signal ") || it.contains("Fatal")
                } ?: errorLines.firstOrNull() ?: "$tag detected"
            }

            val fullLog = capUtf8(block.joinToString("\n"), MAX_INCIDENT_LOG_BYTES, english)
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
                    fullLog = fullLog.ifBlank { if (english) "Detailed log is empty." else "Log detail kosong." },
                    count = 1,
                    plainSummary = plainSummaryForIncident(tag, subject, snippet, english),
                    source = "dropbox"
                )
            )
        }
        return incidents
    }

    private fun readTombstoneAndAnrFiles(
        english: Boolean = isDefaultEnglish()
    ): Pair<List<AndroidCrashIncident>, String> {
        val incidents = mutableListOf<AndroidCrashIncident>()
        val dump = StringBuilder()

        // /data/tombstones/
        val tombList = runShellOut("ls -lLt --time-style=long-iso /data/tombstones 2>/dev/null || ls -lLt /data/tombstones 2>/dev/null")
            .take(30)
        dump.appendLine("=== /data/tombstones/ ===")
        if (tombList.isEmpty()) {
            dump.appendLine("[Kosong atau tidak dapat diakses]")
        } else {
            tombList.forEach { dump.appendLine(it) }
            val textFiles = runShellOut("ls -1t /data/tombstones 2>/dev/null")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.endsWith(".pb") && !it.contains('/') }
                .take(5)
            for (name in textFiles) {
                val path = "/data/tombstones/$name"
                val qPath = ShellEscape.quote(path)
                val head = runShellOut("head -n 120 $qPath 2>/dev/null")
                if (head.isNotEmpty()) {
                    dump.appendLine("\n--- $path (head 120) ---")
                    head.forEach { dump.appendLine(it) }

                    val tsLine = head.firstOrNull { it.startsWith("Timestamp:") }?.removePrefix("Timestamp:")?.trim().orEmpty()
                    val cmdLine = head.firstOrNull { it.startsWith("pid:") }?.trim().orEmpty()
                    val signalLine = head.firstOrNull { it.startsWith("signal ") }?.trim().orEmpty()
                    val pkg = Regex(""">>>\s*([^\s<]+)\s*<<<""").find(cmdLine)?.groupValues?.getOrNull(1)
                        ?.substringBefore(':') ?: "native.process"
                    val pid = Regex("""pid:\s*(\d+)""").find(cmdLine)?.groupValues?.getOrNull(1).orEmpty()
                    incidents.add(
                        AndroidCrashIncident(
                            id = "tombstone_$name",
                            tag = "tombstone",
                            timestamp = tsLine.take(19).ifBlank { name },
                            packageName = pkg,
                            processName = pkg,
                            pid = pid,
                            subject = signalLine.ifBlank { name },
                            stackTraceSnippet = signalLine.ifBlank { cmdLine.ifBlank { name } },
                            fullLog = capUtf8(head.joinToString("\n"), MAX_INCIDENT_LOG_BYTES, english),
                            plainSummary = plainSummaryForIncident("tombstone", signalLine, cmdLine, english),
                            source = "tombstone"
                        )
                    )
                }
            }
        }

        // /data/anr/
        val anrList = runShellOut("ls -lLt --time-style=long-iso /data/anr 2>/dev/null || ls -lLt /data/anr 2>/dev/null")
            .take(30)
        dump.appendLine("\n=== /data/anr/ ===")
        if (anrList.isEmpty()) {
            dump.appendLine("[Kosong atau tidak dapat diakses]")
        } else {
            anrList.forEach { dump.appendLine(it) }
            val anrFiles = runShellOut("ls -1t /data/anr 2>/dev/null")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.contains('/') }
                .take(3)
            for (name in anrFiles) {
                val path = "/data/anr/$name"
                val qPath = ShellEscape.quote(path)
                val head = runShellOut("head -n 100 $qPath 2>/dev/null")
                if (head.isNotEmpty()) {
                    dump.appendLine("\n--- $path (head 100) ---")
                    head.forEach { dump.appendLine(it) }
                    val subject = head.firstOrNull { it.startsWith("Subject:") }?.removePrefix("Subject:")?.trim().orEmpty()
                    val cmd = head.firstOrNull { it.startsWith("Cmd line:") }?.removePrefix("Cmd line:")?.trim().orEmpty()
                    val pid = head.firstOrNull { it.contains("pid ") }?.let {
                        Regex("""pid\s+(\d+)""").find(it)?.groupValues?.getOrNull(1)
                    }.orEmpty()
                    val pkg = cmd.substringBefore(':').ifBlank { "android" }
                    incidents.add(
                        AndroidCrashIncident(
                            id = "anr_$name",
                            tag = "data_app_anr",
                            timestamp = normalizeIncidentTimestamp(name.removePrefix("anr_").take(19)),
                            packageName = pkg,
                            processName = cmd,
                            pid = pid,
                            subject = subject,
                            stackTraceSnippet = subject.ifBlank { if (english) "App freeze trace" else "Jejak aplikasi macet" },
                            fullLog = capUtf8(head.joinToString("\n"), MAX_INCIDENT_LOG_BYTES, english),
                            plainSummary = plainSummaryForIncident("anr", subject, "", english),
                            source = "anr"
                        )
                    )
                }
            }
        }

        return incidents to dump.toString().trim()
    }

    private data class ExitInfoParsed(
        val incidents: List<AndroidCrashIncident>,
        val lmkKills: List<LmkKillEntry>,
        val totalExitCount: Int,
        val rawText: String
    )

    private fun readExitInfoParsed(english: Boolean = isDefaultEnglish()): ExitInfoParsed {
        val rawLines = runShellOut("dumpsys activity exit-info 2>/dev/null | head -n 900")
        val rawText = rawLines.joinToString("\n").trim()
        if (rawText.isBlank()) {
            val emptyMsg = if (english) {
                "Process exit history is empty or unavailable."
            } else {
                "Riwayat penghentian proses kosong atau belum tersedia."
            }
            return ExitInfoParsed(emptyList(), emptyList(), 0, emptyMsg)
        }

        val blocks = mutableListOf<MutableList<String>>()
        var cur: MutableList<String>? = null
        var lastPkgHeader = ""
        val blockPkgMap = mutableMapOf<MutableList<String>, String>()

        for (line in rawLines) {
            val t = line.trim()
            if (t.startsWith("package:")) {
                lastPkgHeader = t.removePrefix("package:").trim().substringBefore(' ')
            } else if (EXIT_INFO_HEADER_REGEX.containsMatchIn(t)) {
                cur = mutableListOf()
                blocks.add(cur)
                blockPkgMap[cur] = lastPkgHeader
            } else {
                cur?.add(t)
            }
        }

        val lmkKills = mutableListOf<LmkKillEntry>()
        val exitByKey = linkedMapOf<String, AndroidCrashIncident>()
        var totalInteresting = 0

        for ((idx, blk) in blocks.withIndex()) {
            val joined = blk.joinToString(" ")
            val reason = Regex("""reason=\d+\s*\(([^)]+)\)""").find(joined)?.groupValues?.getOrNull(1)
                ?: Regex("""reason=([A-Z_]+)""").find(joined)?.groupValues?.getOrNull(1).orEmpty()
            val proc = Regex("""process=([^\s]+)""").find(joined)?.groupValues?.getOrNull(1).orEmpty()
            val pkg = proc.substringBefore(':').ifBlank { blockPkgMap[blk].orEmpty().ifBlank { "android" } }
            val ts = Regex("""timestamp=([0-9\-]+\s+[0-9:.]+)""").find(joined)?.groupValues?.getOrNull(1)
                ?.take(19).orEmpty()
            val rss = Regex("""rss=([0-9.]+[A-Za-z]+)""").find(joined)?.groupValues?.getOrNull(1)
                ?: Regex("""pss=([0-9.]+[A-Za-z]+)""").find(joined)?.groupValues?.getOrNull(1).orEmpty()
            val desc = Regex("""description=(.*)$""").find(joined)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val pid = Regex("""pid=(\d+)""").find(joined)?.groupValues?.getOrNull(1).orEmpty()

            val lowReason = reason.lowercase(Locale.ROOT)
            val isLmk = lowReason.contains("low_memory") || desc.contains("lmk", ignoreCase = true) ||
                desc.contains("oom", ignoreCase = true) || desc.contains("kill", ignoreCase = true)
            val isCrashOrAnr = lowReason.contains("crash") || lowReason.contains("anr") ||
                lowReason.contains("signal") || lowReason.contains("watchdog")

            if (isLmk) {
                lmkKills.add(
                    LmkKillEntry(
                        appName = pkg.substringAfterLast('.'),
                        packageName = pkg,
                        timestamp = ts.ifBlank { "-" },
                        reason = reason.ifBlank { "LOW_MEMORY" } + if (desc.isNotBlank()) " · ${desc.take(40)}" else "",
                        rssLabel = rss.ifBlank { "-" }
                    )
                )
            }

            if (isLmk || isCrashOrAnr) {
                totalInteresting++
                val dedupKey = "$pkg|$reason"
                val existing = exitByKey[dedupKey]
                if (existing != null) {
                    exitByKey[dedupKey] = existing.copy(count = existing.count + 1)
                } else {
                    val snippet = "$reason" + (if (rss.isNotBlank()) " · RSS $rss" else "") +
                        (if (desc.isNotBlank()) " · $desc" else "")
                    exitByKey[dedupKey] = AndroidCrashIncident(
                        id = "exit_${idx}_${pkg.hashCode()}",
                        tag = "exit_info",
                        timestamp = ts.ifBlank { "-" },
                        packageName = pkg,
                        processName = proc,
                        pid = pid,
                        subject = reason,
                        stackTraceSnippet = snippet.take(180),
                        fullLog = blk.joinToString("\n"),
                        count = 1,
                        plainSummary = plainSummaryForIncident("exit_info", reason, snippet, english),
                        source = "exit_info"
                    )
                }
            }
        }

        return ExitInfoParsed(
            incidents = exitByKey.values.toList(),
            lmkKills = lmkKills.take(25),
            totalExitCount = totalInteresting,
            rawText = rawText
        )
    }

    suspend fun readAndroidCrashes(english: Boolean = isDefaultEnglish()): List<AndroidCrashIncident> = withContext(Dispatchers.IO) {
        val merged = mutableListOf<AndroidCrashIncident>()
        try {
            val incidentTags = listOf(
                "system_app_crash",
                "system_app_anr",
                "system_server_crash",
                "system_server_anr",
                "system_app_native_crash",
                "SYSTEM_TOMBSTONE",
                "data_app_crash",
                "data_app_anr",
                "data_app_native_crash",
                "watchdog"
            )
            val cmdParts = incidentTags.joinToString("; ") { tag ->
                "dumpsys dropbox --print ${ShellEscape.quote(tag)} 2>/dev/null"
            }
            val dropboxLines = runShellOut(cmdParts)
            merged.addAll(parseDropboxIncidents(dropboxLines, english))

            val (fileIncidents, _) = readTombstoneAndAnrFiles(english)
            // Deduplicate tombstones/ANR already present in dropbox by package + rough timestamp prefix
            for (fi in fileIncidents) {
                val dup = merged.any {
                    it.packageName == fi.packageName &&
                        it.tag == fi.tag &&
                        fi.timestamp.take(13).isNotEmpty() &&
                        it.timestamp.startsWith(fi.timestamp.take(13))
                }
                if (!dup) merged.add(fi)
            }

            val exitParsed = readExitInfoParsed(english)
            merged.addAll(exitParsed.incidents)

            merged.sortByDescending { it.timestamp }
        } catch (_: Exception) {
            // Leave merged with whatever succeeded
        }
        // Safe generous upper bound without dropping recent crashes silently at 30
        merged.take(200)
    }

    /**
     * Collects real surrounding timeline events (±10s) from the incident log, dmesg, and logcat.
     */
    private fun normalizeIncidentTimestamp(raw: String): String {
        val t = raw.trim()
        val m = Regex("""^(\d{4}-\d{2}-\d{2})-(\d{2})-(\d{2})-(\d{2})$""").matchEntire(t)
        return if (m != null) {
            "${m.groupValues[1]} ${m.groupValues[2]}:${m.groupValues[3]}:${m.groupValues[4]}"
        } else t
    }

    private fun isIncidentRecentForLiveLogs(timestamp: String): Boolean {
        val norm = normalizeIncidentTimestamp(timestamp)
        val parsedMs = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(norm.take(19))?.time
        }.getOrNull() ?: return true
        val ageMs = System.currentTimeMillis() - parsedMs
        return ageMs in -60_000L..(24L * 60L * 60L * 1000L)
    }

    suspend fun buildIncidentTimeline(incident: AndroidCrashIncident): List<TimelineEvent> =
        withContext(Dispatchers.IO) {
            val events = mutableListOf<TimelineEvent>()
            val normTs = normalizeIncidentTimestamp(incident.timestamp)
            val timePart = Regex("""(\d{2}:\d{2}:\d{2})""").find(normTs)?.groupValues?.getOrNull(1)
            val pkgToken = incident.packageName.substringAfterLast('.').ifBlank { incident.packageName }
            val recent = isIncidentRecentForLiveLogs(normTs)

            // 1. Add key lines from the incident's own fullLog
            incident.fullLog.lines().map { it.trim() }.filter { line ->
                line.contains("signal ", ignoreCase = true) ||
                    line.contains("Fatal", ignoreCase = true) ||
                    line.contains("Exception", ignoreCase = true) ||
                    line.contains("Subject:", ignoreCase = true) ||
                    line.contains("ANR in", ignoreCase = true) ||
                    line.contains("Caused by:", ignoreCase = true)
            }.take(4).forEach { line ->
                events.add(
                    TimelineEvent(
                        time = timePart ?: "-",
                        source = incident.source.uppercase(Locale.ROOT),
                        severity = if (incident.tag.contains("anr", ignoreCase = true)) "warn" else "err",
                        text = line.take(140)
                    )
                )
            }

            // 2. Attach live logcat & kernel markers ONLY when incident is within 24h so old crashes aren't mixed with unrelated events
            if (recent) {
                val lcFilter = ShellEscape.quote(pkgToken)
                val lcLines = runShellOut("logcat -d -v threadtime -t 600 2>/dev/null | grep -iF -- $lcFilter | tail -n 8")
                for (line in lcLines) {
                    val m = LOGCAT_LINE_REGEX.find(line.trim())
                    val t = m?.groupValues?.getOrNull(1)?.substringAfter(' ')?.take(12) ?: (timePart ?: "-")
                    val lvl = m?.groupValues?.getOrNull(4) ?: "I"
                    val tag = m?.groupValues?.getOrNull(5)?.trim().orEmpty()
                    val msg = m?.groupValues?.getOrNull(6)?.trim().orEmpty().ifBlank { line.trim() }
                    events.add(
                        TimelineEvent(
                            time = t,
                            source = if (tag.isNotBlank()) tag.take(12) else "LOGCAT",
                            severity = when (lvl) {
                                "E", "F", "A" -> "err"
                                "W" -> "warn"
                                else -> "info"
                            },
                            text = msg.take(140)
                        )
                    )
                }

                // 3. Check dmesg for OOM / thermal / kill markers
                val dmLines = runShellOut("dmesg -T 2>/dev/null | grep -iE -- 'lowmemorykiller|oom|kill process|thermal|panic|watchdog|gpu.*hang' | tail -n 6")
                for (line in dmLines) {
                    val parsed = parseDmesgLine(line, wallClock = true)
                    events.add(
                        TimelineEvent(
                            time = parsed.wallTime.ifBlank { parsed.bootTime },
                            source = "KERNEL",
                            severity = if (parsed.severity == "err") "err" else "warn",
                            text = parsed.body.take(140)
                        )
                    )
                }
            }

            events.take(18)
        }

    // ── 3. Logcat Reader (6 Buffers + usec + App Mapping) ────────────────────

    private fun refreshPidMapIfStale(): Map<String, String> {
        val now = System.currentTimeMillis()
        if (now - cachedPidMapTimeMs < 8_000L && cachedPidMap.isNotEmpty()) return cachedPidMap
        val out = runShellOut("ps -A -o PID,NAME 2>/dev/null || ps 2>/dev/null")
        val map = HashMap<String, String>(256)
        for (line in out.drop(1)) {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                val pid = parts[0].takeIf { it.all(Char::isDigit) } ?: parts.getOrNull(1)?.takeIf { it.all(Char::isDigit) }
                val name = parts.last()
                if (pid != null && name.contains('.')) {
                    map[pid] = name.substringBefore(':')
                }
            }
        }
        cachedPidMap = map
        cachedPidMapTimeMs = now
        return map
    }

    internal fun parseLogcatLine(rawLine: String, bufferHint: String, pidMap: Map<String, String>): LogcatEntry? {
        val trimmed = rawLine.trimEnd()
        if (trimmed.isEmpty() || trimmed.startsWith("--------- beginning of")) return null
        val match = LOGCAT_LINE_REGEX.find(trimmed)
        if (match == null) {
            return LogcatEntry(
                id = logIdCounter.getAndIncrement(),
                timestampUsec = "",
                pid = "-",
                tid = "-",
                level = "I",
                tag = bufferHint.uppercase(Locale.ROOT),
                message = trimmed,
                buffer = bufferHint,
                packageName = "",
                rawLine = trimmed
            )
        }
        val ts = match.groupValues[1]
        val pid = match.groupValues[2]
        val tid = match.groupValues[3]
        val lvl = match.groupValues[4].let { if (it == "A") "F" else it }
        val tag = match.groupValues[5].trim()
        val msg = match.groupValues[6]
        val pkg = pidMap[pid].orEmpty()
        return LogcatEntry(
            id = logIdCounter.getAndIncrement(),
            timestampUsec = ts,
            pid = pid,
            tid = tid,
            level = lvl,
            tag = tag,
            message = msg,
            buffer = bufferHint,
            packageName = pkg,
            rawLine = trimmed
        )
    }

    suspend fun readLogcatSnapshot(
        bufferKey: String = "all",
        minLevelLetter: String = "V",
        limit: Int = 450,
        sinceTimestamp: String? = null
    ): List<LogcatEntry> = withContext(Dispatchers.IO) {
        val safeLimit = limit.coerceIn(50, 2000)
        val pidMap = refreshPidMapIfStale()
        val levelArg = when (minLevelLetter.uppercase(Locale.ROOT)) {
            "D", "I", "W", "E", "F" -> "*:${minLevelLetter.uppercase(Locale.ROOT)}"
            else -> "*:V"
        }

        val bufArgs = when (bufferKey.lowercase(Locale.ROOT)) {
            "main", "system", "events", "crash", "radio", "kernel" -> "-b ${ShellEscape.quote(bufferKey.lowercase(Locale.ROOT))}"
            else -> "-b main,system,crash,events,radio,kernel"
        }
        val sincePart = if (!sinceTimestamp.isNullOrBlank()) {
            "-T ${ShellEscape.quote(sinceTimestamp)}"
        } else {
            "-t $safeLimit"
        }
        val qLevel = ShellEscape.quote(levelArg)

        // Probe usec support cleanly without concatenating duplicate output
        val cmd = if (bufferKey == "all") {
            "if logcat -d -v threadtime,usec -b main,system,crash,events,radio,kernel -t 1 >/dev/null 2>&1; then " +
                "logcat -d -v threadtime,usec $bufArgs $sincePart $qLevel 2>/dev/null; " +
                "else logcat -d -v threadtime -b main,system,crash,events $sincePart $qLevel 2>/dev/null; fi"
        } else {
            "if logcat -d -v threadtime,usec $bufArgs -t 1 >/dev/null 2>&1; then " +
                "logcat -d -v threadtime,usec $bufArgs $sincePart $qLevel 2>/dev/null; " +
                "else logcat -d -v threadtime $bufArgs $sincePart $qLevel 2>/dev/null; fi"
        }

        val lines = runShellOut(cmd)
        val entries = ArrayList<LogcatEntry>(lines.size.coerceAtMost(safeLimit))
        var activeBuffer = if (bufferKey == "all") "main" else bufferKey
        for (line in lines) {
            if (line.startsWith("--------- beginning of ")) {
                activeBuffer = line.removePrefix("--------- beginning of ").trim().lowercase(Locale.ROOT)
                continue
            }
            parseLogcatLine(line, activeBuffer, pidMap)?.let { entries.add(it) }
        }
        if (entries.size > safeLimit) entries.takeLast(safeLimit) else entries
    }

    suspend fun collectLogcatBufferSizes(): List<LogcatBufferSize> = withContext(Dispatchers.IO) {
        val lines = runShellOut("logcat -g 2>/dev/null")
        val list = mutableListOf<LogcatBufferSize>()
        for (line in lines) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val name = t.substringBefore(':').trim()
            val detail = t.substringAfter(':', "").trim()
            if (detail.isNotEmpty()) {
                list.add(LogcatBufferSize(name, detail))
            }
        }
        list
    }

    // ── 4. Dmesg Wall-Clock (Fixes grep -iF vs grep -iE Bug) ────────────────

    internal fun buildDmesgShellCommand(
        filter: String,
        isRegex: Boolean,
        limit: Int,
        wallClock: Boolean
    ): String {
        val safeLimit = limit.coerceIn(20, 3000)
        val base = if (wallClock) {
            "(dmesg -T 2>/dev/null || dmesg 2>/dev/null)"
        } else {
            "dmesg 2>/dev/null"
        }
        val clean = filter.trim().replace(SHELL_SAFE_REGEX_CHARS, "")
        if (clean.isEmpty()) return "$base | tail -n $safeLimit"

        val useEre = if (isRegex) {
            runCatching { Regex(clean, RegexOption.IGNORE_CASE) }.isSuccess
        } else {
            clean.contains('|') && runCatching { Regex(clean, RegexOption.IGNORE_CASE) }.isSuccess
        }
        val flag = if (useEre) "-iE" else "-iF"
        return "$base | grep $flag -- ${ShellEscape.quote(clean)} | tail -n $safeLimit"
    }

    internal fun parseDmesgLine(rawLine: String, wallClock: Boolean, bootEpochMs: Long? = null): DmesgEntry {
        val wallMatch = DMESG_WALL_REGEX.find(rawLine)
        val bootMatch = DMESG_BOOT_REGEX.find(rawLine)
        val wallTime: String
        val bootTime: String
        val body: String
        when {
            wallMatch != null -> {
                val full = wallMatch.groupValues[1]
                wallTime = Regex("""(\d{2}:\d{2}:\d{2})""").find(full)?.groupValues?.getOrNull(1) ?: full
                bootTime = wallTime
                body = wallMatch.groupValues[2]
            }
            bootMatch != null -> {
                bootTime = bootMatch.groupValues[1]
                val sec = bootTime.toDoubleOrNull()
                wallTime = if (wallClock && bootEpochMs != null && sec != null) {
                    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(bootEpochMs + (sec * 1000.0).toLong()))
                } else {
                    bootTime
                }
                body = bootMatch.groupValues[2]
            }
            else -> {
                wallTime = "-"
                bootTime = "-"
                body = rawLine
            }
        }
        val low = body.lowercase(Locale.ROOT)
        val sev = when {
            low.contains("panic") || low.contains("oops") || low.contains("fatal") ||
                low.contains("error") || low.contains("fail") || low.contains("fault") ||
                low.contains("segfault") -> "err"
            low.contains("warn") || low.contains("avc: denied") || low.contains("throttle") ||
                low.contains("thermal") -> "warn"
            low.contains("lynx") -> "pri"
            low.contains("ready") || low.contains("online") || low.contains("complete") -> "ok"
            else -> "normal"
        }
        return DmesgEntry(
            rawLine = rawLine,
            bootTime = bootTime,
            wallTime = wallTime,
            body = body,
            severity = sev
        )
    }

    private fun estimateBootEpochMs(): Long =
        runCatching { System.currentTimeMillis() - SystemClock.elapsedRealtime() }.getOrDefault(0L)

    suspend fun readDmesgEntries(
        filter: String = "",
        isRegex: Boolean = false,
        limit: Int = 350,
        wallClock: Boolean = true
    ): List<DmesgEntry> = withContext(Dispatchers.IO) {
        val cmd = buildDmesgShellCommand(filter = filter, isRegex = isRegex, limit = limit, wallClock = wallClock)
        val bootEpoch = if (wallClock) estimateBootEpochMs().takeIf { it > 0L } else null
        val lines = runShellOut(cmd)
        lines.map { parseDmesgLine(it, wallClock = wallClock, bootEpochMs = bootEpoch) }
    }

    suspend fun readDmesgWallClock(
        filter: String = "",
        isRegex: Boolean = false,
        limit: Int = 350,
        wallClock: Boolean = true
    ): List<String> = withContext(Dispatchers.IO) {
        val cmd = buildDmesgShellCommand(filter = filter, isRegex = isRegex, limit = limit, wallClock = wallClock)
        runShellOut(cmd)
    }

    // ── 5. SELinux Denials, PSI, LMK & Hardware Events ───────────────────────

    private fun hintForAvc(
        tclass: String,
        perm: String,
        english: Boolean = isDefaultEnglish()
    ): String {
        return when {
            perm.contains("read") && tclass.contains("file") ->
                if (english) "File read access was blocked by system security policy."
                else "Akses baca file dibatasi kebijakan keamanan sistem."
            perm.contains("write") ->
                if (english) "Write access was blocked by system security policy."
                else "Akses tulis dibatasi kebijakan keamanan sistem."
            perm.contains("search") || perm.contains("getattr") ->
                if (english) "Folder inspection access was denied."
                else "Akses pemeriksaan folder ditolak."
            perm.contains("connect") || perm.contains("sendto") ->
                if (english) "Inter-process communication was blocked."
                else "Komunikasi antar-proses dibatasi."
            perm.contains("ioctl") ->
                if (english) "A driver control request was denied."
                else "Perintah kontrol driver ditolak."
            else ->
                if (english) "Check module policy if this causes noticeable errors."
                else "Periksa kebijakan modul bila ini memicu gangguan."
        }
    }

    suspend fun collectKernelHealthBundle(
        english: Boolean = isDefaultEnglish()
    ): KernelHealthBundle = withContext(Dispatchers.IO) {
        // PSI
        val psiOut = runShellOut(
            "echo \"CPU:\$(head -n 1 /proc/pressure/cpu 2>/dev/null)\"; " +
                "echo \"MEM:\$(head -n 1 /proc/pressure/memory 2>/dev/null)\"; " +
                "echo \"IO:\$(head -n 1 /proc/pressure/io 2>/dev/null)\""
        )
        fun parseAvg10(line: String): Float =
            Regex("""avg10=([0-9.]+)""").find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f

        var cpuVal = 0f; var memVal = 0f; var ioVal = 0f
        var hasPsi = false
        for (line in psiOut) {
            when {
                line.startsWith("CPU:") && line.contains("avg10=") -> { cpuVal = parseAvg10(line); hasPsi = true }
                line.startsWith("MEM:") && line.contains("avg10=") -> { memVal = parseAvg10(line); hasPsi = true }
                line.startsWith("IO:") && line.contains("avg10=") -> { ioVal = parseAvg10(line); hasPsi = true }
            }
        }
        val psi = PsiMetrics(
            cpuAvg10 = if (hasPsi) String.format(Locale.US, "%.1f%%", cpuVal) else "-",
            memAvg10 = if (hasPsi) String.format(Locale.US, "%.1f%%", memVal) else "-",
            ioAvg10 = if (hasPsi) String.format(Locale.US, "%.1f%%", ioVal) else "-",
            cpuSome = cpuVal,
            memSome = memVal,
            ioSome = ioVal,
            available = hasPsi
        )

        // SELinux denials (dmesg + events/main logcat)
        val avcLines = runShellOut(
            "(dmesg 2>/dev/null; logcat -d -b events,main,kernel -t 800 2>/dev/null) | grep -iF -- 'avc: denied' | tail -n 200"
        )
        data class AvcKey(val src: String, val dst: String, val cls: String, val perm: String)
        val counts = linkedMapOf<AvcKey, Pair<Int, String>>()
        for (line in avcLines) {
            val m = AVC_REGEX.find(line) ?: continue
            val key = AvcKey(
                src = m.groupValues[2],
                dst = m.groupValues[3],
                cls = m.groupValues[4],
                perm = m.groupValues[1].trim()
            )
            val prev = counts[key]
            counts[key] = (prev?.first ?: 0) + 1 to (prev?.second ?: line.trim())
        }
        val denials = counts.entries
            .sortedByDescending { it.value.first }
            .take(30)
            .map { (k, v) ->
                SelinuxDenialSummary(
                    sourceContext = k.src,
                    targetContext = k.dst,
                    targetClass = k.cls,
                    permissions = k.perm,
                    count = v.first,
                    hint = hintForAvc(k.cls, k.perm, english),
                    sampleLine = v.second
                )
            }

        // LMK & Exit Info
        val exitParsed = readExitInfoParsed(english)

        // Hardware events from dmesg -T
        val hwLines = runShellOut(
            "(dmesg -T 2>/dev/null || dmesg 2>/dev/null) | " +
                "grep -iE -- 'thermal|temp|battery|charger|usb|kgsl|mali|gpu|ufs|mmc|f2fs|ext4|wlan|wifi|panic|oops|watchdog|regulator|undervolt' | tail -n 80"
        )
        val hwEvents = hwLines.asReversed().take(50).map { line ->
            val parsed = parseDmesgLine(line, wallClock = true)
            val low = parsed.body.lowercase(Locale.ROOT)
            val cat = when {
                low.contains("thermal") || low.contains("temp") -> "TERMAL"
                low.contains("battery") || low.contains("charger") || low.contains("usb") -> "BATERAI"
                low.contains("kgsl") || low.contains("mali") || low.contains("gpu") -> "GPU"
                low.contains("ufs") || low.contains("mmc") || low.contains("f2fs") || low.contains("ext4") -> "STORAGE"
                low.contains("wlan") || low.contains("wifi") -> "WLAN"
                else -> "KERNEL"
            }
            val sev = when {
                parsed.severity == "err" -> "err"
                parsed.severity == "warn" -> "warn"
                parsed.severity == "ok" -> "ok"
                else -> "pri"
            }
            HardwareEventEntry(
                category = cat,
                severity = sev,
                message = parsed.body.trim().take(180),
                timestamp = parsed.wallTime
            )
        }

        val meminfo = runShellOut("head -n 30 /proc/meminfo 2>/dev/null").joinToString("\n")
        KernelHealthBundle(
            psi = psi,
            selinuxDenials = denials,
            lmkKills = exitParsed.lmkKills,
            hardwareEvents = hwEvents,
            meminfoSummary = meminfo,
            exitInfoCount = exitParsed.totalExitCount
        )
    }

    // ── 6. Lynx Service & Daemon Logs ────────────────────────────────────────

    suspend fun listLynxLogSources(): List<LynxLogSource> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "/data/adb/lynx/lynxd.log" to "Log utama",
            "/data/adb/modules/Lynx/logs/lynxd.log" to "Log modul",
            "/data/adb/lynx/service.log" to "Layanan",
            "/data/adb/modules/Lynx/logs/service.log" to "Layanan modul",
            "/data/adb/lynx/boot.log" to "Boot",
            "/data/local/tmp/lynxd.log" to "Sementara",
            "/storage/emulated/0/Lynx/Lynx.log" to "Eksternal"
        )
        candidates.mapIndexedNotNull { idx, (path, label) ->
            val qPath = ShellEscape.quote(path)
            val info = runShellOut("if [ -f $qPath ]; then stat -c %s $qPath 2>/dev/null || wc -c < $qPath 2>/dev/null; else echo -1; fi")
                .firstOrNull()?.trim()?.toLongOrNull() ?: -1L
            if (info >= 0L) {
                LynxLogSource(
                    id = "src_$idx",
                    displayName = label,
                    path = path,
                    exists = true,
                    sizeBytes = info
                )
            } else null
        }.ifEmpty {
            listOf(
                LynxLogSource(
                    id = "src_default",
                    displayName = "Log utama",
                    path = candidateDaemonLogPaths().first(),
                    exists = false,
                    sizeBytes = 0L
                )
            )
        }
    }

    suspend fun readLynxLogFile(
        path: String,
        filter: String = "ALL",
        tailLines: Int = 400,
        english: Boolean = isDefaultEnglish()
    ): List<String> =
        withContext(Dispatchers.IO) {
            try {
                val safeTail = tailLines.coerceIn(50, 2000)
                val qPath = ShellEscape.quote(path)
                val lines = runShellOut("tail -n $safeTail $qPath 2>/dev/null")
                if (lines.isEmpty()) {
                    return@withContext listOf(
                        if (english) "No log entries yet." else "Belum ada catatan log."
                    )
                }
                filterDaemonLogLines(lines.map { redactForensicText(it) }, filter)
            } catch (e: Exception) {
                android.util.Log.w("LynxDiag", "readLynxLogFile failed", e)
                listOf(
                    if (english) "Could not read this log right now."
                    else "Log belum dapat dibaca saat ini."
                )
            }
        }

    suspend fun readLynxDaemonLogs(
        filter: String = "ALL",
        english: Boolean = isDefaultEnglish()
    ): List<String> = withContext(Dispatchers.IO) {
        try {
            val candidates = candidateDaemonLogPaths()
            val target = candidates.firstOrNull { path ->
                Shell.cmd("[ -s ${ShellEscape.quote(path)} ]").exec().isSuccess
            } ?: candidates.firstOrNull { path ->
                Shell.cmd("[ -f ${ShellEscape.quote(path)} ]").exec().isSuccess
            } ?: candidates.last()

            val lines = runShellOut("tail -n 400 ${ShellEscape.quote(target)} 2>/dev/null")
            if (lines.isEmpty()) {
                return@withContext listOf(
                    if (english) "No Lynx service log entries yet."
                    else "Belum ada catatan log layanan Lynx."
                )
            }
            filterDaemonLogLines(lines.map { redactForensicText(it) }, filter)
        } catch (e: Exception) {
            android.util.Log.w("LynxDiag", "readLynxDaemonLogs failed", e)
            listOf(
                if (english) "Could not read Lynx service logs right now."
                else "Log layanan Lynx belum dapat dibaca saat ini."
            )
        }
    }

    // ── 7. Collector Status & Summary Snapshot ───────────────────────────────

    private fun buildDeviceExportSummary(
        context: Context,
        english: Boolean = AppLocale.isEnglish(context)
    ): DeviceExportSummary {
        val model = Build.MODEL.orEmpty().ifBlank { "Android" }
        val api = Build.VERSION.SDK_INT
        val rel = Build.VERSION.RELEASE.orEmpty()
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64" }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val ramGb = runCatching {
            val mi = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            String.format(Locale.US, "%.1f GB", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
        }.getOrDefault("-")
        val slot = runShellOut("getprop ro.boot.slot_suffix").firstOrNull()?.trim().orEmpty()
            .removePrefix("_").uppercase(Locale.ROOT)
        val socAndRamText = if (slot.isNotBlank()) "RAM $ramGb · Slot $slot" else "RAM $ramGb"
        val kernel = runShellOut("uname -r").firstOrNull()?.trim().orEmpty().ifBlank { "-" }
        val selinux = runShellOut("getenforce 2>/dev/null").firstOrNull()?.trim().orEmpty().ifBlank { "-" }

        val batIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val batLvl = batIntent?.let {
            val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (l >= 0 && s > 0) (l * 100) / s else -1
        } ?: -1
        val batTemp = batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }
            ?.let { String.format(Locale.US, "%.1f°C", it / 10f) } ?: "-"
        val freeData = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val gb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            String.format(Locale.US, "%.1f GB", gb)
        }.getOrDefault("-")
        val freeLabel = if (english) "Free $freeData" else "Ruang bebas $freeData"

        val modVer = BuildConfig.MODULE_VERSION_NAME.ifBlank { "-" }
        return DeviceExportSummary(
            androidLabel = "$model · Android $rel (API $api) · $abi",
            socAndRam = socAndRamText,
            kernelAndSelinux = "Linux ${kernel.take(22)} · $selinux",
            lynxVersion = "v${BuildConfig.VERSION_NAME} · $modVer",
            batteryAndDataFree = "${if (batLvl >= 0) "$batLvl%" else "-"} · $batTemp · $freeLabel"
        )
    }

    suspend fun getDeviceExportSummary(context: Context): DeviceExportSummary =
        withContext(Dispatchers.IO) { buildDeviceExportSummary(context) }

    suspend fun collectSummarySnapshot(context: Context): ForensicSummarySnapshot =
        withContext(Dispatchers.IO) {
            val english = AppLocale.isEnglish(context)
            val panic = readKernelPanicDetails(english)
            val crashes = readAndroidCrashes(english)
            val crashOnly = crashes.count { it.tag != "exit_info" }
            val exitCount = crashes.filter { it.tag == "exit_info" }.sumOf { it.count }
            val bufSizes = collectLogcatBufferSizes()
            val health = collectKernelHealthBundle(english)
            val logcatErr = runShellOut("logcat -d -t 500 *:E 2>/dev/null | grep -cv '^---------'").firstOrNull()?.trim()?.toIntOrNull() ?: 0
            val uptime = formatUptimeLabel(english)
            val lynxSources = listLynxLogSources()
            val devSummary = buildDeviceExportSummary(context, english)

            val probes = listOf(
                CollectorProbeStatus(
                    id = "pstore",
                    name = if (english) "Restart history" else "Riwayat restart",
                    detail = panic.logSource,
                    status = if (panic.hasRawLog) CollectorStatus.OK else CollectorStatus.EMPTY
                ),
                CollectorProbeStatus(
                    id = "dropbox",
                    name = if (english) "Crash & freeze archive" else "Arsip crash & macet",
                    detail = if (english) "$crashOnly events recorded" else "$crashOnly kejadian tercatat",
                    status = CollectorStatus.OK,
                    countHint = crashOnly
                ),
                CollectorProbeStatus(
                    id = "exit_info",
                    name = if (english) "Closed by system" else "Ditutup oleh sistem",
                    detail = if (english) "$exitCount process stops" else "$exitCount penghentian proses",
                    status = if (health.psi.available || exitCount > 0) CollectorStatus.OK else CollectorStatus.EMPTY,
                    countHint = exitCount
                ),
                CollectorProbeStatus(
                    id = "logcat_g",
                    name = if (english) "App log buffers" else "Buffer log aplikasi",
                    detail = if (bufSizes.isNotEmpty()) {
                        if (english) "${bufSizes.size} active buffers" else "${bufSizes.size} buffer aktif"
                    } else {
                        if (english) "Not readable" else "Tidak terbaca"
                    },
                    status = if (bufSizes.isNotEmpty()) CollectorStatus.OK else CollectorStatus.UNAVAILABLE,
                    countHint = bufSizes.size
                ),
                CollectorProbeStatus(
                    id = "dmesg",
                    name = if (english) "Kernel events" else "Catatan kernel",
                    detail = if (english) "${health.hardwareEvents.size} recent events" else "${health.hardwareEvents.size} kejadian terbaru",
                    status = if (health.hardwareEvents.isNotEmpty()) CollectorStatus.OK else CollectorStatus.EMPTY
                ),
                CollectorProbeStatus(
                    id = "psi",
                    name = if (english) "System pressure" else "Beban sistem",
                    detail = if (health.psi.available) {
                        "CPU ${health.psi.cpuAvg10} · ${if (english) "RAM" else "Memori"} ${health.psi.memAvg10}"
                    } else {
                        if (english) "Not supported by kernel" else "Tidak didukung kernel"
                    },
                    status = if (health.psi.available) CollectorStatus.OK else CollectorStatus.UNAVAILABLE
                ),
                CollectorProbeStatus(
                    id = "selinux",
                    name = if (english) "Permission blocks" else "Blokir izin sistem",
                    detail = if (english) "${health.selinuxDenials.size} patterns found" else "${health.selinuxDenials.size} pola terdeteksi",
                    status = if (health.selinuxDenials.isNotEmpty()) CollectorStatus.OK else CollectorStatus.EMPTY,
                    countHint = health.selinuxDenials.size
                ),
                CollectorProbeStatus(
                    id = "lynx_logs",
                    name = if (english) "Lynx service logs" else "Log layanan Lynx",
                    detail = if (english) "${lynxSources.count { it.exists }} files found" else "${lynxSources.count { it.exists }} berkas ditemukan",
                    status = if (lynxSources.any { it.exists }) CollectorStatus.OK else CollectorStatus.EMPTY
                )
            )

            ForensicSummarySnapshot(
                kernelPanic = panic,
                collectorProbes = probes,
                bufferSizes = bufSizes,
                crashCount = crashOnly,
                exitInfoCount = exitCount,
                avcCount = health.selinuxDenials.size,
                logcatErrorCount = logcatErr,
                uptimeLabel = uptime,
                deviceSummary = devSummary,
                updatedAt = nowHuman()
            )
        }

    // ── 8. Non-Overwriting Simpan Logcat Helper & Local Index ────────────────

    fun previewNextLogcatFilename(context: Context, isLive: Boolean): String {
        val modeTag = if (isLive) "live" else "snap"
        val base = "Lynx_Logcat_${nowStampCompact()}_$modeTag"
        val existingNames = listSavedLogcatFilesInternal(context).map { it.name }.toMutableSet()
        // Also check fallback folder
        val fbDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Lynx/Logs")
        fbDir.list()?.let { existingNames.addAll(it) }
        if ("$base.txt" !in existingNames) return "$base.txt"
        var seq = 2
        while ("${base}_$seq.txt" in existingNames) seq++
        return "${base}_$seq.txt"
    }

    fun isDuplicateLogcatSignature(context: Context, signatureRaw: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_LOG_SAVES, Context.MODE_PRIVATE)
        val last = prefs.getString(KEY_LAST_SIG, null) ?: return false
        return last == sha256Hex(signatureRaw.toByteArray(Charsets.UTF_8))
    }

    private fun recordSaveIndex(context: Context, file: SavedLogFile, signatureHash: String) {
        val prefs = context.getSharedPreferences(PREFS_LOG_SAVES, Context.MODE_PRIVATE)
        val existing = loadSaveIndex(context).filterNot { it.name == file.name && it.contentUriOrPath == file.contentUriOrPath }
        val updated = (listOf(file) + existing).take(40)
        val arr = JSONArray()
        updated.forEach { f ->
            arr.put(JSONObject().apply {
                put("name", f.name)
                put("mode", f.modeLabel)
                put("lines", f.lineCount)
                put("size", f.sizeBytes)
                put("ts", f.lastModifiedMs)
                put("ref", f.contentUriOrPath)
                put("ms", f.isMediaStore)
            })
        }
        prefs.edit()
            .putString(KEY_SAVED_INDEX, arr.toString())
            .putString(KEY_LAST_SIG, signatureHash)
            .apply()
    }

    private fun loadSaveIndex(context: Context): List<SavedLogFile> {
        val prefs = context.getSharedPreferences(PREFS_LOG_SAVES, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_INDEX, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<SavedLogFile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    SavedLogFile(
                        name = o.optString("name"),
                        modeLabel = o.optString("mode"),
                        lineCount = o.optInt("lines"),
                        sizeBytes = o.optLong("size"),
                        lastModifiedMs = o.optLong("ts"),
                        contentUriOrPath = o.optString("ref"),
                        isMediaStore = o.optBoolean("ms")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun listSavedLogcatFilesInternal(context: Context): List<SavedLogFile> {
        val indexed = loadSaveIndex(context)
        return indexed.filter { f ->
            if (f.isMediaStore) {
                runCatching {
                    val uri = Uri.parse(f.contentUriOrPath)
                    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { c ->
                        c.moveToFirst()
                    } == true
                }.getOrDefault(false)
            } else {
                File(f.contentUriOrPath).exists()
            }
        }
    }

    suspend fun listSavedLogcatFiles(context: Context): List<SavedLogFile> =
        withContext(Dispatchers.IO) { listSavedLogcatFilesInternal(context) }

    suspend fun deleteSavedLogcatFile(context: Context, target: SavedLogFile): Boolean =
        withContext(Dispatchers.IO) {
            val deleted = runCatching {
                if (target.isMediaStore) {
                    context.contentResolver.delete(Uri.parse(target.contentUriOrPath), null, null) > 0
                } else {
                    File(target.contentUriOrPath).delete()
                }
            }.getOrDefault(false)
            val prefs = context.getSharedPreferences(PREFS_LOG_SAVES, Context.MODE_PRIVATE)
            val remaining = loadSaveIndex(context).filterNot { it.contentUriOrPath == target.contentUriOrPath }
            val arr = JSONArray()
            remaining.forEach { f ->
                arr.put(JSONObject().apply {
                    put("name", f.name)
                    put("mode", f.modeLabel)
                    put("lines", f.lineCount)
                    put("size", f.sizeBytes)
                    put("ts", f.lastModifiedMs)
                    put("ref", f.contentUriOrPath)
                    put("ms", f.isMediaStore)
                })
            }
            prefs.edit().putString(KEY_SAVED_INDEX, arr.toString()).apply()
            deleted
        }

    private fun writeFileToDownloadsLogsStreaming(
        context: Context,
        desiredName: String,
        sourceFile: File
    ): Triple<String, Boolean, Boolean> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val msResult = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lynx/Logs")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert null")
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("openOutputStream null")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Triple(uri.toString(), true, false)
            }.getOrNull()
            if (msResult != null) return msResult
        } else {
            val legacyResult = runCatching {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lynx/Logs")
                if (!dir.exists()) dir.mkdirs()
                val dst = File(dir, desiredName)
                sourceFile.copyTo(dst, overwrite = true)
                Triple(dst.absolutePath, false, false)
            }.getOrNull()
            if (legacyResult != null) return legacyResult
        }
        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Lynx/Logs")
        if (!fallbackDir.exists()) fallbackDir.mkdirs()
        val dst = File(fallbackDir, desiredName)
        sourceFile.copyTo(dst, overwrite = true)
        return Triple(dst.absolutePath, false, true)
    }

    private fun writeTextToDownloadsLogs(
        context: Context,
        desiredName: String,
        contentBytes: ByteArray
    ): Triple<String, Boolean, Boolean> {
        // Returns (uriOrPath, isMediaStore, usedFallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val msResult = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lynx/Logs")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert null")
                resolver.openOutputStream(uri)?.use { it.write(contentBytes) } ?: error("openOutputStream null")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Triple(uri.toString(), true, false)
            }.getOrNull()
            if (msResult != null) return msResult
        } else {
            val legacyResult = runCatching {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lynx/Logs")
                if (!dir.exists()) dir.mkdirs()
                val dst = File(dir, desiredName)
                dst.writeBytes(contentBytes)
                Triple(dst.absolutePath, false, false)
            }.getOrNull()
            if (legacyResult != null) return legacyResult
        }

        // Safe fallback inside app-external Downloads/Lynx/Logs
        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Lynx/Logs")
        if (!fallbackDir.exists()) fallbackDir.mkdirs()
        val dst = File(fallbackDir, desiredName)
        dst.writeBytes(contentBytes)
        return Triple(dst.absolutePath, false, true)
    }

    suspend fun saveLogcatToFile(
        context: Context,
        isLive: Boolean,
        saveAllBuffers: Boolean,
        filteredEntries: List<LogcatEntry>,
        signatureRaw: String
    ): LogcatSaveResult = withContext(Dispatchers.IO) {
        val fileName = previewNextLogcatFilename(context, isLive = isLive)
        val rawText = if (saveAllBuffers) {
            val allLines = readLogcatSnapshot(bufferKey = "all", minLevelLetter = "V", limit = 2000)
            allLines.joinToString("\n") { it.rawLine }
        } else {
            filteredEntries.joinToString("\n") { it.rawLine }
        }
        val english = AppLocale.isEnglish(context)
        val safeText = capUtf8(rawText, MAX_LOGCAT_ZIP_BYTES, english)
        val lineCount = if (safeText.isBlank()) 0 else safeText.lineSequence().count()
        val header = buildString {
            appendLine("# Lynx Logcat Capture — $fileName")
            appendLine("# Mode: ${if (isLive) "Live" else if (saveAllBuffers) "All Buffers" else "Filtered"}")
            appendLine("# Captured At: ${nowHuman()}")
            appendLine("# Lines: $lineCount")
            appendLine("# Redaction: sensitive secrets, IMEI/serial, MAC/BSSID, public IP masked")
            appendLine()
        }
        val bytes = (header + safeText).toByteArray(Charsets.UTF_8)
        val (ref, isMs, usedFallback) = writeTextToDownloadsLogs(context, fileName, bytes)
        val modeKey = when {
            isLive -> "live"
            saveAllBuffers -> "all"
            else -> "filtered"
        }
        val saved = SavedLogFile(
            name = fileName,
            modeLabel = modeKey,
            lineCount = lineCount,
            sizeBytes = bytes.size.toLong(),
            lastModifiedMs = System.currentTimeMillis(),
            contentUriOrPath = ref,
            isMediaStore = isMs
        )
        recordSaveIndex(context, saved, sha256Hex(signatureRaw.toByteArray(Charsets.UTF_8)))
        val loc = if (usedFallback) {
            if (english) "App fallback storage/Lynx/Logs/$fileName"
            else "Penyimpanan cadangan aplikasi/Lynx/Logs/$fileName"
        } else {
            "Download/Lynx/Logs/$fileName"
        }
        LogcatSaveResult(file = saved, usedFallback = usedFallback, displayLocation = loc)
    }

    // ── 9. Live Bounded Recording Session (Max 25 MB / Duration) ─────────────

    fun startLiveRecording(
        context: Context,
        modeKey: String,
        customValue: String,
        customUnit: String,
        durationSeconds: Int
    ) {
        val current = _liveRecordingState.value
        if (current.isActive || current.isSaving) return
        val appCtx = context.applicationContext
        val english = AppLocale.isEnglish(appCtx)
        val fileName = previewNextLogcatFilename(appCtx, isLive = true)
        val startMs = System.currentTimeMillis()
        _liveRecordingState.value = LiveRecordingState(
            isActive = true,
            isSaving = false,
            modeKey = modeKey,
            customValue = customValue,
            customUnit = customUnit,
            durationSeconds = durationSeconds.coerceAtLeast(0),
            elapsedSeconds = 0,
            maxMb = 25,
            capturedBytes = 0L,
            capturedLines = 0,
            savedFileName = fileName,
            usedFallback = false,
            lastError = null,
            lastSavedLocation = null
        )

        recordingJob = recordingScope.launch {
            val tmpFile = File(appCtx.cacheDir, "diagnostics/$fileName").apply { parentFile?.mkdirs() }
            var totalBytes = 0L
            var totalLines = 0
            var lastSeenRaw = ""
            var errorMsg: String? = null
            try {
                BufferedOutputStream(FileOutputStream(tmpFile)).use { out ->
                    val hdr = "# Lynx Live Log Capture ($fileName)\n# Started: ${nowHuman()}\n# MaxSize: 25 MB\n\n"
                        .toByteArray(Charsets.UTF_8)
                    out.write(hdr)
                    totalBytes += hdr.size

                    // Initial dmesg + lynx header
                    val dmInit = runShellOut("(dmesg -T 2>/dev/null || dmesg 2>/dev/null) | tail -n 120")
                    if (dmInit.isNotEmpty()) {
                        val blk = ("\n=== INITIAL DMESG ===\n" + redactForensicText(dmInit.joinToString("\n")) + "\n")
                            .toByteArray(Charsets.UTF_8)
                        out.write(blk); totalBytes += blk.size; totalLines += dmInit.size
                    }

                    val targetEndMs = if (durationSeconds > 0) startMs + durationSeconds * 1000L else Long.MAX_VALUE
                    while (isActive && System.currentTimeMillis() < targetEndMs && totalBytes < MAX_LIVE_RECORD_BYTES) {
                        val chunk = runShellOut("logcat -d -v threadtime,usec -b main,system,crash,events,kernel -t 160 2>/dev/null || logcat -d -v threadtime -t 160 2>/dev/null")
                        val newLines = if (lastSeenRaw.isEmpty()) {
                            chunk
                        } else {
                            val idx = chunk.indexOfLast { it == lastSeenRaw }
                            if (idx >= 0) chunk.drop(idx + 1) else chunk.takeLast(40)
                        }
                        if (chunk.isNotEmpty()) lastSeenRaw = chunk.last()
                        if (newLines.isNotEmpty()) {
                            val redacted = redactForensicText(newLines.joinToString("\n")) + "\n"
                            val b = redacted.toByteArray(Charsets.UTF_8)
                            if (totalBytes + b.size <= MAX_LIVE_RECORD_BYTES) {
                                out.write(b)
                                out.flush()
                                totalBytes += b.size
                                totalLines += newLines.size
                            } else {
                                break
                            }
                        }
                        val elapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                        _liveRecordingState.value = _liveRecordingState.value.copy(
                            elapsedSeconds = elapsed,
                            capturedBytes = totalBytes,
                            capturedLines = totalLines
                        )
                        delay(1500L)
                    }
                    out.flush()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("LynxDiag", "startLiveRecording capture failed", e)
                errorMsg = if (english) "Could not record log session." else "Gagal merekam sesi log."
            } finally {
                _liveRecordingState.value = _liveRecordingState.value.copy(
                    isActive = false,
                    isSaving = true
                )
                val fileSize = if (tmpFile.exists()) tmpFile.length() else 0L
                val writeOutcome = if (fileSize > 0L) {
                    runCatching { writeFileToDownloadsLogsStreaming(appCtx, fileName, tmpFile) }
                        .onFailure { err ->
                            android.util.Log.w("LynxDiag", "live recording save failed", err)
                            if (errorMsg == null) {
                                errorMsg = if (english) "Could not save recorded log file." else "Gagal menyimpan berkas rekaman log."
                            }
                        }
                        .getOrNull()
                } else null
                val ref = writeOutcome?.first.orEmpty()
                val isMs = writeOutcome?.second ?: false
                val usedFb = writeOutcome?.third ?: false
                val savedLocation = when {
                    ref.isBlank() -> null
                    usedFb -> if (english) "App fallback storage/Lynx/Logs/$fileName" else "Penyimpanan cadangan aplikasi/Lynx/Logs/$fileName"
                    else -> "Download/Lynx/Logs/$fileName"
                }
                if (ref.isBlank() && errorMsg == null) {
                    errorMsg = if (english) "No log data was captured." else "Tidak ada data log yang terekam."
                }
                if (ref.isNotBlank()) {
                    recordSaveIndex(
                        appCtx,
                        SavedLogFile(
                            name = fileName,
                            modeLabel = "live",
                            lineCount = totalLines,
                            sizeBytes = fileSize,
                            lastModifiedMs = System.currentTimeMillis(),
                            contentUriOrPath = ref,
                            isMediaStore = isMs
                        ),
                        sha256Hex(fileName.toByteArray(Charsets.UTF_8))
                    )
                }
                runCatching { tmpFile.delete() }
                recordingJob = null
                _liveRecordingState.value = _liveRecordingState.value.copy(
                    isActive = false,
                    isSaving = false,
                    elapsedSeconds = ((System.currentTimeMillis() - startMs) / 1000L).toInt(),
                    capturedBytes = fileSize,
                    capturedLines = totalLines,
                    savedFileName = if (ref.isNotBlank()) fileName else null,
                    lastSavedLocation = savedLocation,
                    usedFallback = usedFb,
                    lastError = errorMsg
                )
            }
        }
    }

    fun stopLiveRecording() {
        recordingJob?.cancel()
        recordingJob = null
    }

    // ── 10. Comprehensive Single-Door ZIP Export + SHA256SUMS.txt ────────────

    private fun resolveDiagnosticZipTarget(context: Context): File {
        val timeStamp = nowStampCompact()
        val cacheDir = File(context.cacheDir, "diagnostics")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        runCatching {
            cacheDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { it.delete() }
        }
        var candidate = File(cacheDir, "Lynx_Diag_Report_$timeStamp.zip")
        var seq = 2
        while (candidate.exists()) {
            candidate = File(cacheDir, "Lynx_Diag_Report_${timeStamp}_$seq.zip")
            seq++
        }
        return candidate
    }

    private fun saveCopyToDownloads(context: Context, sourceZip: File): Pair<String, Boolean>? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, sourceZip.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lynx")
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
                "Download/Lynx/${sourceZip.name}" to false
            } else {
                val dl = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Lynx")
                if (!dl.exists()) dl.mkdirs()
                val dst = File(dl, sourceZip.name)
                sourceZip.copyTo(dst, overwrite = true)
                "Download/Lynx/${sourceZip.name}" to false
            }
        }.getOrNull()
    }

    private fun writeZipEntryHashed(
        zos: ZipOutputStream,
        entryName: String,
        content: String,
        maxBytes: Int,
        shaList: MutableList<String>
    ) {
        val capped = capUtf8(content, maxBytes)
        val md = MessageDigest.getInstance("SHA-256")
        val entry = ZipEntry(entryName)
        zos.putNextEntry(entry)
        val bytes = capped.toByteArray(Charsets.UTF_8)
        // Stream in 16KB chunks to keep peak overhead low
        var offset = 0
        while (offset < bytes.size) {
            val len = minOf(16_384, bytes.size - offset)
            zos.write(bytes, offset, len)
            md.update(bytes, offset, len)
            offset += len
        }
        zos.closeEntry()
        val hex = buildString(64) { for (b in md.digest()) append("%02x".format(b)) }
        shaList.add("$hex  $entryName")
    }

    suspend fun exportDiagnosticBundle(
        context: Context,
        includeFullDevicePassport: Boolean = true,
        mirrorToDownloads: Boolean = true,
        onProgress: ((fraction: Float, statusLabel: String) -> Unit)? = null
    ): DiagnosticZipResult? = buildDiagnosticZipDetailed(
        context = context,
        includeFullDevicePassport = includeFullDevicePassport,
        mirrorToDownloads = mirrorToDownloads,
        onProgress = onProgress?.let { cb -> { frac, _, _, label -> cb(frac, label) } }
    )

    /**
     * Generates a complete, redacted-safe diagnostic archive with exact entry layout:
     * 00_SUMMARY.txt, 00b_COLLECTOR_STATUS.json, 01_BOOT_PSTORE_LAST_KMSG.txt,
     * 02_DROPBOX_14TAG.txt, 02b_TOMBSTONES_AND_ANR.txt, 03_EXIT_INFO_LMK_PSI_MEMINFO.txt,
     * 04_LOGCAT_ALL_BUFFERS_USEC.txt, 05_DMESG_WALLCLOCK.txt, 05b_SELINUX_AND_HARDWARE.txt,
     * 06_LYNX_ALL_LOGS.txt, 07_DEVICE_TELEMETRY.json, 08_DEVICE_PASSPORT_FULL.{md,json},
     * 08b_SAVED_CAPTURES_INDEX.txt, SHA256SUMS.txt.
     */
    suspend fun buildDiagnosticZipDetailed(
        context: Context,
        includeFullDevicePassport: Boolean = true,
        mirrorToDownloads: Boolean = true,
        onProgress: ((fraction: Float, step: Int, totalSteps: Int, label: String) -> Unit)? = null
    ): DiagnosticZipResult? = withContext(Dispatchers.IO) {
        try {
            val english = AppLocale.isEnglish(context)
            val totalSteps = if (includeFullDevicePassport) 16 else 6
            val zipFile = resolveDiagnosticZipTarget(context)
            val warnings = mutableListOf<String>()
            val collectorJson = JSONArray()

            fun recordCollector(name: String, status: String, detail: String) {
                collectorJson.put(JSONObject().apply {
                    put("collector", name)
                    put("status", status)
                    put("detail", detail)
                })
            }

            onProgress?.invoke(0.05f, 1, totalSteps, if (english) "Checking restart history…" else "Memeriksa riwayat restart…")
            val devSummary = buildDeviceExportSummary(context, english)
            val bootProps = runShellOut(
                "echo \"sys.boot.reason=\$(getprop sys.boot.reason)\"; " +
                    "echo \"sys.boot.reason.last=\$(getprop sys.boot.reason.last)\"; " +
                    "echo \"ro.boot.bootreason=\$(getprop ro.boot.bootreason)\"; " +
                    "uname -a; uptime"
            ).joinToString("\n")
            val panic = runCatching { readKernelPanicDetails(english) }.getOrElse { err ->
                android.util.Log.w("LynxDiag", "restart history read failed", err)
                warnings += "restart_history_unavailable"
                KernelPanicDetails(
                    fullLog = if (english) "Restart history is unavailable." else "Riwayat restart tidak tersedia.",
                    logSource = if (english) "Unavailable" else "Tidak tersedia",
                    hasRawLog = false
                )
            }
            recordCollector("boot_pstore_last_kmsg", if (panic.hasRawLog) "OK" else "EMPTY", panic.logSource)

            onProgress?.invoke(0.14f, 2, totalSteps, if (english) "Reading crash & freeze history…" else "Membaca riwayat crash & macet…")
            val dropboxDump = runCatching { readDropboxRawDump(DROPBOX_TAGS) }.getOrElse { err ->
                android.util.Log.w("LynxDiag", "crash archive read failed", err)
                warnings += "crash_archive_unavailable"
                if (english) "Crash archive is unavailable." else "Arsip crash tidak tersedia."
            }
            recordCollector("dropbox_14tag", if (dropboxDump.isBlank()) "EMPTY" else "OK", "${DROPBOX_TAGS.size} tags queried")

            onProgress?.invoke(0.20f, 2, totalSteps, if (english) "Checking native crash & freeze files…" else "Memeriksa arsip crash native…")
            val (fileIncidents, tombAnrDump) = runCatching { readTombstoneAndAnrFiles(english) }.getOrElse { err ->
                android.util.Log.w("LynxDiag", "native crash files read failed", err)
                warnings += "native_archive_unavailable"
                emptyList<AndroidCrashIncident>() to (if (english) "Native crash files are unavailable." else "Berkas crash native tidak tersedia.")
            }
            recordCollector("tombstones_anr", if (fileIncidents.isNotEmpty()) "OK" else "EMPTY", "${fileIncidents.size} parsed")

            onProgress?.invoke(0.26f, 3, totalSteps, if (english) "Reading memory & process info…" else "Membaca info memori & proses…")
            val exitParsed = runCatching { readExitInfoParsed(english) }.getOrElse { err ->
                android.util.Log.w("LynxDiag", "exit-info read failed", err)
                warnings += "exit_info_unavailable"
                ExitInfoParsed(
                    emptyList(),
                    emptyList(),
                    0,
                    if (english) "Process exit history is unavailable." else "Riwayat penghentian proses tidak tersedia."
                )
            }
            onProgress?.invoke(0.31f, 3, totalSteps, if (english) "Checking system pressure & health…" else "Memeriksa beban & kesehatan sistem…")
            val kernelHealth = runCatching { collectKernelHealthBundle(english) }.getOrElse { err ->
                android.util.Log.w("LynxDiag", "kernel health read failed", err)
                warnings += "kernel_health_unavailable"
                KernelHealthBundle()
            }
            val exitPsiMemText = buildString {
                appendLine("=== PSI (/proc/pressure/*) ===")
                appendLine("CPU avg10: ${kernelHealth.psi.cpuAvg10} | MEM avg10: ${kernelHealth.psi.memAvg10} | IO avg10: ${kernelHealth.psi.ioAvg10}")
                appendLine()
                appendLine("=== /proc/meminfo ===")
                appendLine(kernelHealth.meminfoSummary)
                appendLine()
                appendLine("=== dumpsys activity exit-info ===")
                appendLine(exitParsed.rawText)
            }
            recordCollector("exit_info_psi", if (kernelHealth.psi.available) "OK" else "TRUNCATED", "${exitParsed.totalExitCount} exits")

            onProgress?.invoke(0.36f, 4, totalSteps, if (english) "Collecting app log buffers…" else "Mengumpulkan buffer log aplikasi…")
            val logcatBufSizes = runShellOut("logcat -g 2>/dev/null").joinToString("\n")
            onProgress?.invoke(0.39f, 4, totalSteps, if (english) "Collecting app activity logs…" else "Mengumpulkan log aktivitas aplikasi…")
            val logcatAll = runShellOut(
                "if logcat -d -v threadtime,usec -b main,system,crash,events,radio,kernel -t 2500 >/dev/null 2>&1; then " +
                    "logcat -d -v threadtime,usec -b main,system,crash,events,radio,kernel -t 2500 2>/dev/null; " +
                    "else logcat -d -v threadtime -b main,system,crash,events -t 2500 2>/dev/null; fi"
            ).joinToString("\n")
            val logcatFullText = buildString {
                appendLine("=== logcat -g ===")
                appendLine(logcatBufSizes.ifBlank { "[unavailable]" })
                appendLine()
                appendLine("=== logcat (threadtime,usec) ===")
                appendLine(logcatAll.ifBlank { "[empty]" })
            }
            recordCollector("logcat_all_buffers", if (logcatAll.isNotBlank()) "OK" else "EMPTY", "6-buffer snapshot")

            onProgress?.invoke(0.43f, 4, totalSteps, if (english) "Collecting kernel event logs…" else "Mengumpulkan log kejadian kernel…")
            val dmesgWall = runShellOut("(dmesg -T 2>/dev/null || dmesg 2>/dev/null) | tail -n 1600").joinToString("\n")
            recordCollector("dmesg_wallclock", if (dmesgWall.isNotBlank()) "OK" else "EMPTY", "wall-clock tail 1600")

            onProgress?.invoke(0.46f, 4, totalSteps, if (english) "Collecting permission & hardware events…" else "Mengumpulkan catatan izin & hardware…")
            val selinuxHwText = buildString {
                appendLine("=== SELinux Denials (aggregated) ===")
                if (kernelHealth.selinuxDenials.isEmpty()) {
                    appendLine("[No avc: denied patterns found]")
                } else {
                    kernelHealth.selinuxDenials.forEach { d ->
                        appendLine("x${d.count} ${d.sourceContext} -> ${d.targetContext} (${d.targetClass}) { ${d.permissions} }")
                        appendLine("   sample: ${d.sampleLine}")
                    }
                }
                appendLine()
                appendLine("=== Hardware & Subsystem Events ===")
                kernelHealth.hardwareEvents.forEach { e ->
                    appendLine("[${e.timestamp}] [${e.category}/${e.severity}] ${e.message}")
                }
            }

            onProgress?.invoke(0.49f, 5, totalSteps, if (english) "Collecting Lynx service logs…" else "Mengumpulkan log layanan Lynx…")
            val lynxSources = listLynxLogSources()
            val lynxLogsCombined = buildString {
                for (src in lynxSources.filter { it.exists }) {
                    appendLine("=== ${src.path} (${src.sizeBytes} bytes) ===")
                    val tail = runShellOut("tail -n 600 ${ShellEscape.quote(src.path)} 2>/dev/null").joinToString("\n")
                    appendLine(tail.ifBlank { "[empty]" })
                    appendLine()
                }
                appendLine("=== /data/adb/modules/Lynx/config.json (redacted) ===")
                appendLine(
                    runShellOut(
                        "if [ -s /data/adb/modules/Lynx/config.json ]; then cat /data/adb/modules/Lynx/config.json; " +
                            "elif [ -s /data/adb/lynx/config.json ]; then cat /data/adb/lynx/config.json; fi"
                    ).joinToString("\n").ifBlank { "{}" }
                )
                appendLine()
                appendLine("=== /data/adb/lynx/app_rules.json (redacted) ===")
                appendLine(
                    runShellOut("if [ -s /data/adb/lynx/app_rules.json ]; then cat /data/adb/lynx/app_rules.json; fi")
                        .joinToString("\n").ifBlank { "{}" }
                )
            }
            recordCollector("lynx_logs", if (lynxSources.any { it.exists }) "OK" else "EMPTY", "${lynxSources.count { it.exists }} files")

            onProgress?.invoke(0.51f, 5, totalSteps, if (english) "Collecting service telemetry…" else "Mengumpulkan telemetri layanan…")
            // Direct lynxd telemetry lookup inside subshell without killing persistent root shell
            val lynxdJson = runShellOut(
                "lynx_found=0; " +
                    "for b in /data/adb/modules/Lynx/system/bin/lynxd /system/bin/lynxd \$(command -v lynxd 2>/dev/null); do " +
                    "if [ -x \"\$b\" ] && \"\$b\" status --json 2>/dev/null; then lynx_found=1; break; fi; " +
                    "done; " +
                    "if [ \"\$lynx_found\" = \"0\" ]; then getprop; fi"
            ).joinToString("\n")

            val passport = if (includeFullDevicePassport) {
                runCatching {
                    DeviceInfoSnapshotCollector.collectFullRedactedPassport(
                        context = context,
                        english = english,
                        includeApps = true,
                        includeKernelDump = true,
                        onProgress = { done, pTotal, label ->
                            val frac = 0.54f + (done.toFloat() / pTotal.coerceAtLeast(1).toFloat()) * 0.32f
                            onProgress?.invoke(
                                frac.coerceIn(0.54f, 0.86f),
                                (5 + done).coerceAtMost(totalSteps - 2),
                                totalSteps,
                                if (english) "Device info: $label" else "Info perangkat: $label"
                            )
                        }
                    )
                }.onFailure { err ->
                    android.util.Log.w("LynxDiag", "Device Passport collector failed", err)
                    warnings += "device_info_unavailable"
                }.getOrNull()
            } else null
            if (passport != null) warnings.addAll(passport.warnings)

            onProgress?.invoke(0.89f, totalSteps - 1, totalSteps, if (english) "Preparing saved capture index…" else "Menyiapkan indeks berkas tersimpan…")
            val savedList = listSavedLogcatFilesInternal(context)
            val savedIndexText = if (savedList.isEmpty()) {
                if (english) "No local log captures saved yet." else "Belum ada tangkapan log lokal tersimpan."
            } else {
                savedList.joinToString("\n") {
                    "${it.name} | mode=${it.modeLabel} | lines=${it.lineCount} | bytes=${it.sizeBytes}"
                }
            }

            val summaryText = buildString {
                appendLine("===================================================")
                appendLine("LYNX DIAGNOSTIC PACKAGE")
                appendLine("===================================================")
                appendLine("Device         : ${devSummary.androidLabel}")
                appendLine("SoC / RAM      : ${devSummary.socAndRam}")
                appendLine("Kernel/SELinux : ${devSummary.kernelAndSelinux}")
                appendLine("Lynx           : ${devSummary.lynxVersion}")
                appendLine("Battery / Data : ${devSummary.batteryAndDataFree}")
                appendLine("Generated At   : ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())}")
                appendLine("Privacy Mode   : Secrets, tokens, IMEI/IMSI/serial/MAC/BSSID/WAN IP redacted")
                appendLine("Passport Tabs  : ${if (passport != null) "${passport.okTabs}/${passport.totalTabs}" else "skipped"}")
                appendLine("Warnings       : ${warnings.size}")
                appendLine()
                appendLine("--- Boot Reason & Uptime ---")
                appendLine(bootProps)
                if (warnings.isNotEmpty()) {
                    appendLine()
                    appendLine("--- Collector Warnings ---")
                    warnings.forEach { appendLine("- $it") }
                }
            }

            val collectorStatusJson = JSONObject().apply {
                put("generated_at", nowHuman())
                put("collectors", collectorJson)
                put("warnings", JSONArray(warnings))
            }.toString(2)

            onProgress?.invoke(0.91f, totalSteps - 1, totalSteps, if (english) "Packing archive & checksum…" else "Mengemas arsip & checksum…")
            val shaList = mutableListOf<String>()
            var entryCount = 0
            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                fun add(name: String, content: String, cap: Int = MAX_ENTRY_BYTES) {
                    writeZipEntryHashed(zos, name, content, cap, shaList)
                    entryCount++
                }
                add("00_SUMMARY.txt", summaryText)
                add("00b_COLLECTOR_STATUS.json", collectorStatusJson)
                add("01_BOOT_PSTORE_LAST_KMSG.txt", panic.fullLog.ifBlank { "[empty]" })
                add(
                    "02_DROPBOX_14TAG.txt",
                    dropboxDump.ifBlank {
                        if (english) "Crash archive is empty or unavailable."
                        else "Arsip crash kosong atau tidak tersedia."
                    }
                )
                add("02b_TOMBSTONES_AND_ANR.txt", tombAnrDump.ifBlank { "[empty]" })
                add("03_EXIT_INFO_LMK_PSI_MEMINFO.txt", exitPsiMemText)
                add("04_LOGCAT_ALL_BUFFERS_USEC.txt", logcatFullText, MAX_LOGCAT_ZIP_BYTES)
                add(
                    "05_DMESG_WALLCLOCK.txt",
                    dmesgWall.ifBlank {
                        if (english) "Kernel log is empty or unavailable."
                        else "Log kernel kosong atau tidak tersedia."
                    }
                )
                add("05b_SELINUX_AND_HARDWARE.txt", selinuxHwText)
                add("06_LYNX_ALL_LOGS.txt", lynxLogsCombined)
                add("07_DEVICE_TELEMETRY.json", lynxdJson)
                if (passport != null) {
                    add("08_DEVICE_PASSPORT_FULL.md", passport.markdown)
                    add("08_DEVICE_PASSPORT_FULL.json", passport.json)
                }
                add("08b_SAVED_CAPTURES_INDEX.txt", savedIndexText)

                // Write SHA256SUMS.txt last
                val shaContent = shaList.joinToString("\n") + "\n"
                val entry = ZipEntry("SHA256SUMS.txt")
                zos.putNextEntry(entry)
                zos.write(shaContent.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                entryCount++
            }

            onProgress?.invoke(0.96f, totalSteps, totalSteps, if (english) "Saving archive…" else "Menyimpan arsip…")
            val dlResult = if (mirrorToDownloads) saveCopyToDownloads(context, zipFile) else null
            val publicMirrored = if (dlResult == null && mirrorToDownloads) {
                runCatching {
                    val dirPath = "/storage/emulated/0/Lynx/Diagnostics"
                    val pubPath = "$dirPath/${zipFile.name}"
                    val res = Shell.cmd(
                        "mkdir -p ${ShellEscape.quote(dirPath)} 2>/dev/null && " +
                            "cp -f ${ShellEscape.quote(zipFile.absolutePath)} ${ShellEscape.quote(pubPath)} 2>/dev/null && " +
                            "chmod 640 ${ShellEscape.quote(pubPath)} 2>/dev/null && echo OK"
                    ).exec()
                    if (res.out.any { it.trim() == "OK" }) "Lynx/Diagnostics/${zipFile.name}" else null
                }.getOrNull()
            } else null

            val displayPath = dlResult?.first ?: publicMirrored ?: (
                if (english) "App temporary storage/${zipFile.name}"
                else "Penyimpanan sementara aplikasi/${zipFile.name}"
            )
            val usedFallback = dlResult == null && mirrorToDownloads
            onProgress?.invoke(1.0f, totalSteps, totalSteps, if (english) "Done" else "Selesai")

            DiagnosticZipResult(
                cacheFile = zipFile,
                displayLocation = displayPath,
                sizeBytes = zipFile.length(),
                entryCount = entryCount,
                savedToDownloads = dlResult != null,
                usedFallbackPath = usedFallback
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

    suspend fun generateQuickSummary(english: Boolean = isDefaultEnglish()): String = withContext(Dispatchers.IO) {
        try {
            val model = Build.MODEL.orEmpty().ifBlank { "Android" }
            val os = Build.VERSION.RELEASE.orEmpty()
            val kernel = runShellOut("uname -r").firstOrNull()?.trim().orEmpty().ifBlank { "-" }
            val bootReason = runShellOut("getprop sys.boot.reason").firstOrNull()?.trim().orEmpty().ifBlank { "Normal" }
            val uptime = formatUptimeLabel(english)
            val isPanic = bootReason.contains("panic", ignoreCase = true) || bootReason.contains("watchdog", ignoreCase = true)

            if (english) {
                """
                ════════════════════════════════════════════
                LYNX DIAGNOSTIC SUMMARY
                ════════════════════════════════════════════
                • Device        : $model (Android $os)
                • Kernel        : $kernel
                • Uptime        : $uptime
                • Boot reason   : $bootReason
                • Boot status   : ${if (isPanic) "FORCED RESTART / PANIC DETECTED" else "NORMAL BOOT"}
                • Lynx          : v${BuildConfig.VERSION_NAME} (${BuildConfig.MODULE_VERSION_NAME})
                • Generated at  : ${nowHuman()}
                ════════════════════════════════════════════
                """.trimIndent()
            } else {
                """
                ════════════════════════════════════════════
                RINGKASAN DIAGNOSTIK LYNX
                ════════════════════════════════════════════
                • Perangkat     : $model (Android $os)
                • Kernel        : $kernel
                • Waktu aktif   : $uptime
                • Alasan boot   : $bootReason
                • Status boot   : ${if (isPanic) "TERDETEKSI RESTART PAKSA / PANIC" else "BOOT NORMAL"}
                • Lynx          : v${BuildConfig.VERSION_NAME} (${BuildConfig.MODULE_VERSION_NAME})
                • Dibuat pada   : ${nowHuman()}
                ════════════════════════════════════════════
                """.trimIndent()
            }
        } catch (e: Exception) {
            android.util.Log.w("LynxDiag", "generateQuickSummary failed", e)
            if (english) "Could not generate diagnostic summary."
            else "Ringkasan diagnostik belum dapat dibuat."
        }
    }
}
