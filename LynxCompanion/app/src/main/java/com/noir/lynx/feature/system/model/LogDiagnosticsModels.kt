package com.noir.lynx.feature.system.model

/**
 * Legacy enum preserved for binary/source compatibility with LynxViewModelDiagnostics.
 */
enum class LogCategoryTab(val id: Int, val title: String, val subtitle: String) {
    KERNEL_PANIC(0, "Ringkasan", "Boot, Restart & Status Sumber"),
    ANDROID_CRASH(1, "Crash & ANR", "Riwayat Crash, ANR & Native"),
    LYNX_DAEMON(2, "Layanan Lynx", "Layanan & Log Sistem Lynx"),
    LIVE_DMESG(3, "Kernel & Dmesg", "Catatan Kernel & Subsistem")
}

/**
 * Approved 4 balanced tabs for Pusat log & diagnostik.
 */
enum class ForensicHubTab(val index: Int, val labelId: String, val labelEn: String) {
    SUMMARY(0, "Ringkasan", "Summary"),
    CRASH(1, "Crash & ANR", "Crashes"),
    LOGCAT(2, "Logcat", "Logcat"),
    KERNEL(3, "Kernel & Lynx", "Kernel")
}

/**
 * Sub-tabs under Kernel & Lynx.
 */
enum class KernelSubTab(val key: String, val labelId: String, val labelEn: String) {
    DMESG("dmesg", "Dmesg", "Dmesg"),
    SELINUX_LMK("selinux", "SELinux & LMK", "SELinux & LMK"),
    HARDWARE("hw", "Hardware", "Hardware"),
    LYNX_ENGINE("daemon", "Layanan Lynx", "Lynx service")
}

enum class CrashFilterCategory(val key: String, val labelId: String, val labelEn: String) {
    ALL("ALL", "Semua", "All"),
    CRASH("CRASH", "Force close", "Force close"),
    ANR("ANR", "ANR", "ANR"),
    NATIVE("NATIVE", "Native", "Native"),
    EXIT("EXIT", "Ditutup sistem", "Closed by OS"),
    SYSTEM("SYSTEM", "Sistem", "System")
}

enum class LogcatBuffer(val key: String, val labelId: String, val labelEn: String) {
    ALL("all", "Semua", "All"),
    MAIN("main", "Main", "Main"),
    SYSTEM("system", "System", "System"),
    EVENTS("events", "Events", "Events"),
    CRASH("crash", "Crash", "Crash"),
    RADIO("radio", "Radio", "Radio"),
    KERNEL("kernel", "Kernel", "Kernel")
}

enum class LogcatLevel(val letter: String, val rank: Int) {
    V("V", 0),
    D("D", 1),
    I("I", 2),
    W("W", 3),
    E("E", 4),
    F("F", 5);

    companion object {
        fun rankOf(letter: String): Int = when (letter.uppercase()) {
            "V" -> 0
            "D" -> 1
            "I" -> 2
            "W" -> 3
            "E" -> 4
            "F", "A" -> 5
            else -> 2
        }
    }
}

enum class CollectorStatus {
    OK,
    TRUNCATED,
    EMPTY,
    UNAVAILABLE
}

data class CollectorProbeStatus(
    val id: String,
    val name: String,
    val detail: String,
    val status: CollectorStatus,
    val countHint: Int = 0
)

data class LogcatBufferSize(
    val buffer: String,
    val summary: String
)

data class TimelineEvent(
    val time: String,
    val source: String,
    val severity: String, // "err", "warn", "ok", "info"
    val text: String
)

/**
 * Kernel Panic & Boot Reason details extracted from system properties and kernel buffers
 */
data class KernelPanicDetails(
    val bootReason: String = "",
    val bootReasonLast: String = "",
    val isAbnormalReboot: Boolean = false,
    val panicSignature: String = "",
    val timestamp: String = "",
    val fullLog: String = "",
    val logSource: String = "",
    val isLoading: Boolean = false,
    val hasRawLog: Boolean = false
)

/**
 * Individual Android Crash / ANR / Tombstone / ExitInfo incident
 */
data class AndroidCrashIncident(
    val id: String,
    val tag: String,
    val timestamp: String,
    val packageName: String,
    val processName: String,
    val pid: String,
    val subject: String,
    val stackTraceSnippet: String,
    val fullLog: String,
    val count: Int = 1,
    val plainSummary: String = "",
    val source: String = "dropbox", // "dropbox", "tombstone", "anr", "exit_info"
    val timeline: List<TimelineEvent> = emptyList()
)

/**
 * Android Crash Log State
 */
data class AndroidCrashState(
    val incidents: List<AndroidCrashIncident> = emptyList(),
    val isLoading: Boolean = false,
    val selectedIncident: AndroidCrashIncident? = null,
    val searchFilter: String = ""
)

/**
 * Lynx Daemon Log State
 */
data class LynxDaemonLogState(
    val logs: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val filter: String = "ALL" // "ALL", "ERRORS", "PROFILE", "CHARGING"
)

/**
 * Master Diagnostic Hub State
 */
data class DiagnosticHubState(
    val selectedTab: LogCategoryTab = LogCategoryTab.KERNEL_PANIC,
    val kernelPanic: KernelPanicDetails = KernelPanicDetails(),
    val androidCrashes: AndroidCrashState = AndroidCrashState(),
    val lynxDaemon: LynxDaemonLogState = LynxDaemonLogState(),
    val isExportingZip: Boolean = false,
    val exportZipPath: String? = null,
    val quickSummary: String = "",
    val hasUnreadCrashAlert: Boolean = false
)

data class LogcatEntry(
    val id: Long,
    val timestampUsec: String,
    val pid: String,
    val tid: String,
    val level: String,
    val tag: String,
    val message: String,
    val buffer: String,
    val packageName: String = "",
    val rawLine: String
)

data class DmesgEntry(
    val rawLine: String,
    val bootTime: String,
    val wallTime: String,
    val body: String,
    val severity: String // "err", "warn", "ok", "pri", "normal"
)

data class PsiMetrics(
    val cpuAvg10: String = "-",
    val memAvg10: String = "-",
    val ioAvg10: String = "-",
    val cpuSome: Float = 0f,
    val memSome: Float = 0f,
    val ioSome: Float = 0f,
    val available: Boolean = false
)

data class SelinuxDenialSummary(
    val sourceContext: String,
    val targetContext: String,
    val targetClass: String,
    val permissions: String,
    val count: Int,
    val hint: String,
    val sampleLine: String
)

data class LmkKillEntry(
    val appName: String,
    val packageName: String,
    val timestamp: String,
    val reason: String,
    val rssLabel: String
)

data class HardwareEventEntry(
    val category: String,
    val severity: String, // "err", "warn", "ok", "pri"
    val message: String,
    val timestamp: String
)

data class KernelHealthBundle(
    val psi: PsiMetrics = PsiMetrics(),
    val selinuxDenials: List<SelinuxDenialSummary> = emptyList(),
    val lmkKills: List<LmkKillEntry> = emptyList(),
    val hardwareEvents: List<HardwareEventEntry> = emptyList(),
    val meminfoSummary: String = "",
    val exitInfoCount: Int = 0
)

data class LynxLogSource(
    val id: String,
    val displayName: String,
    val path: String,
    val exists: Boolean,
    val sizeBytes: Long = 0L
)

data class SavedLogFile(
    val name: String,
    val modeLabel: String,
    val lineCount: Int,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val contentUriOrPath: String,
    val isMediaStore: Boolean
)

data class LogcatSaveResult(
    val file: SavedLogFile,
    val usedFallback: Boolean,
    val displayLocation: String
)

data class DeviceExportSummary(
    val androidLabel: String,
    val socAndRam: String,
    val kernelAndSelinux: String,
    val lynxVersion: String,
    val batteryAndDataFree: String
)

data class LiveRecordingState(
    val isActive: Boolean = false,
    val modeKey: String = "120",
    val customValue: String = "90",
    val customUnit: String = "s",
    val durationSeconds: Int = 120,
    val elapsedSeconds: Int = 0,
    val maxMb: Int = 25,
    val capturedBytes: Long = 0L,
    val capturedLines: Int = 0,
    val savedFileName: String? = null,
    val usedFallback: Boolean = false,
    val lastError: String? = null,
    val isSaving: Boolean = false,
    val lastSavedLocation: String? = null
)

data class ForensicSummarySnapshot(
    val kernelPanic: KernelPanicDetails,
    val collectorProbes: List<CollectorProbeStatus>,
    val bufferSizes: List<LogcatBufferSize>,
    val crashCount: Int,
    val exitInfoCount: Int,
    val avcCount: Int,
    val logcatErrorCount: Int,
    val uptimeLabel: String,
    val deviceSummary: DeviceExportSummary,
    val updatedAt: String
)
