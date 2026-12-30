package com.noir.lynx.feature.appmanager.model

import com.noir.lynx.core.apps.CoreAppInfo

/**
 * Navigation routes inside the Manajer Aplikasi hub.
 * Each sub-page scans its heavy layer lazily on open to keep navigation snappy.
 */
enum class AppManagerRoute {
    HUB,
    DEFAULTS,
    STARTUP,
    PERMS,
    BACKGROUND,
    FREEZE,
    APK_BACKUP
}

/**
 * System role entry (Browser, Dialer, SMS, Launcher, PDF, Music, Video, Gallery).
 */
data class SystemRoleEntry(
    val id: String,
    val roleName: String?, // e.g. android.app.role.BROWSER
    val labelId: String,
    val labelEn: String,
    val currentPackage: String?,
    val candidatePackages: List<String>,
    val isSupported: Boolean = true
)

/**
 * File extension / URI / App Links handler entry.
 */
data class ExtensionHandlerEntry(
    val id: String,
    val displayExt: String,
    val mimeOrScheme: String,
    val intentAction: String,
    val sampleScheme: String?,
    val sampleMime: String?,
    val currentPackage: String?,
    val candidatePackages: List<String>,
    val isWebAppLink: Boolean = false
)

/**
 * Boot / startup broadcast receiver metadata for one app.
 */
data class BootReceiverEntry(
    val className: String,
    val action: String,
    val isEnabled: Boolean
)

/**
 * App joined with lazy-loaded startup receiver & RUN_ANY_IN_BACKGROUND state.
 */
data class StartupAppEntry(
    val core: CoreAppInfo,
    val isBackgroundRestricted: Boolean,
    val receivers: List<BootReceiverEntry>
) {
    val disabledReceiverCount: Int get() = receivers.count { !it.isEnabled }
    val isFullyRestricted: Boolean get() = receivers.isNotEmpty() && disabledReceiverCount == receivers.size
    val isPartiallyRestricted: Boolean get() = disabledReceiverCount > 0 || isBackgroundRestricted
}

/**
 * Supported App Ops categories matching `app_manager_1to1.html`.
 */
enum class AppOpKey(
    val key: String,
    val opName: String,
    val fallbackOps: List<String>,
    val labelId: String,
    val labelEn: String
) {
    BG_LOCATION("bg_loc", "ACCESS_BACKGROUND_LOCATION", listOf("COARSE_LOCATION", "FINE_LOCATION"), "Lokasi latar belakang", "Background location"),
    CAM_MIC("cam_mic", "CAMERA", listOf("RECORD_AUDIO"), "Kamera & mikrofon", "Camera & microphone"),
    CLIPBOARD("clipboard", "READ_CLIPBOARD", emptyList(), "Baca clipboard", "Read clipboard"),
    OVERLAY("overlay", "SYSTEM_ALERT_WINDOW", emptyList(), "Tampil di atas aplikasi", "Display over apps"),
    NOTIFICATIONS("notif", "POST_NOTIFICATION", emptyList(), "Notifikasi", "Notifications"),
    BG_RUN("bg_run", "RUN_ANY_IN_BACKGROUND", emptyList(), "Jalan di latar", "Run in background")
}

enum class AppOpMode(val cmdValue: String, val labelId: String, val labelEn: String) {
    ALLOW("allow", "Izinkan", "Allow"),
    FOREGROUND("foreground", "Saat aktif", "In use"),
    IGNORE("ignore", "Abaikan", "Ignore");

    companion object {
        fun fromRaw(raw: String): AppOpMode {
            val low = raw.lowercase()
            return when {
                "ignore" in low || "deny" in low -> IGNORE
                "foreground" in low -> FOREGROUND
                else -> ALLOW
            }
        }
    }
}

data class AppOpsEntry(
    val core: CoreAppInfo,
    val ops: Map<AppOpKey, AppOpMode>
) {
    val deniedCount: Int get() = ops.values.count { it == AppOpMode.IGNORE }
}

/**
 * Android App Standby Buckets.
 */
enum class StandbyBucket(val cmdValue: String, val numericCode: Int, val labelId: String, val labelEn: String) {
    ACTIVE("active", 10, "Aktif", "Active"),
    WORKING("working_set", 20, "Harian", "Working"),
    FREQUENT("frequent", 30, "Sering", "Frequent"),
    RARE("rare", 40, "Jarang", "Rare"),
    RESTRICTED("restricted", 45, "Dibatasi", "Restricted");

    companion object {
        fun fromRaw(raw: String): StandbyBucket {
            val s = raw.trim().lowercase()
            val num = s.toIntOrNull()
            if (num != null) {
                return when {
                    num <= 10 -> ACTIVE
                    num <= 20 -> WORKING
                    num <= 30 -> FREQUENT
                    num <= 40 -> RARE
                    else -> RESTRICTED
                }
            }
            return when {
                "working" in s -> WORKING
                "frequent" in s -> FREQUENT
                "rare" in s -> RARE
                "restricted" in s -> RESTRICTED
                else -> ACTIVE
            }
        }
    }
}

data class BackgroundAppEntry(
    val core: CoreAppInfo,
    val bucket: StandbyBucket,
    val isDozeExempt: Boolean
)

/**
 * JSON payload for `lynx_freeze_list_v1` backup/restore.
 */
data class FreezeListItem(
    val pkg: String,
    val mode: String // "disable-user" or "suspend"
)

data class FreezeListPayload(
    val format: String = FORMAT_V1,
    val count: Int,
    val packages: List<FreezeListItem>
) {
    companion object {
        const val FORMAT_V1 = "lynx_freeze_list_v1"
    }
}

data class FreezeActionResult(
    val ok: Boolean,
    val messageId: String,
    val messageEn: String
)

data class ApkExportProgress(
    val doneCount: Int,
    val totalCount: Int,
    val currentAppLabel: String,
    val fraction: Float
)

data class ApkExportResult(
    val exportedCount: Int,
    val failedCount: Int,
    val displayLocation: String
)
