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
 * Candidate activity/service that can handle a system role, extension, or URI scheme.
 */
data class HandlerCandidate(
    val packageName: String,
    val activityName: String = "",
    val activityLabel: String = "",
    val appLabel: String = "",
    val isSystem: Boolean = false,
    val versionName: String = "",
    val isCurrent: Boolean = false
)

/**
 * System role entry (official Android roles + Autofill + Camera).
 */
data class SystemRoleEntry(
    val id: String,
    val roleName: String?, // e.g. android.app.role.BROWSER
    val labelId: String,
    val labelEn: String,
    val descriptionId: String = "",
    val descriptionEn: String = "",
    val currentPackage: String?,
    val candidatePackages: List<String>,
    val candidates: List<HandlerCandidate> = emptyList(),
    val isSupported: Boolean = true,
    val supportsDirectSet: Boolean = false,
    val isAutofillRole: Boolean = false,
    val minApiNoteId: String? = null,
    val minApiNoteEn: String? = null
)

/**
 * Categories for file extensions & URI schemes.
 */
enum class ExtensionCategory(val labelId: String, val labelEn: String) {
    DOCS("Dokumen", "Documents"),
    TEXT_DEV("Teks & kode", "Text & code"),
    ARCHIVE("Arsip & disk", "Archives & disk"),
    VIDEO("Video & teks", "Video & subs"),
    AUDIO("Audio", "Audio"),
    IMAGE("Gambar", "Images"),
    UTILITY("Utilitas & URI", "Utilities & URI"),
    CUSTOM("Kustom", "Custom")
}

/**
 * File extension / URI scheme handler entry.
 */
data class ExtensionHandlerEntry(
    val id: String,
    val displayExt: String,
    val labelId: String = "",
    val labelEn: String = "",
    val mimeOrScheme: String,
    val intentAction: String,
    val sampleScheme: String?,
    val sampleMime: String?,
    val sampleUriString: String = "",
    val mimeAliases: List<String> = emptyList(),
    val category: ExtensionCategory = ExtensionCategory.UTILITY,
    val currentPackage: String?,
    val candidatePackages: List<String>,
    val candidates: List<HandlerCandidate> = emptyList(),
    val isWebAppLink: Boolean = false,
    val isCustom: Boolean = false
) {
    val totalOptions: Int get() = candidates.size.coerceAtLeast(candidatePackages.size)
}

/**
 * Verification / user-selection state for a single web domain declared by an app.
 */
enum class AppLinkDomainState {
    VERIFIED,
    APPROVED,
    UNSET,
    DENIED
}

data class AppLinkDomainEntry(
    val domain: String,
    val rawState: String,
    val state: AppLinkDomainState,
    val isUserSelected: Boolean = false,
    val conflictPackages: List<String> = emptyList()
) {
    val hasConflict: Boolean get() = conflictPackages.isNotEmpty()
}

data class AppLinkPackageEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isAllowed: Boolean,
    val domains: List<AppLinkDomainEntry>,
    val isLegacyMode: Boolean = false
) {
    val verifiedCount: Int get() = domains.count { it.state == AppLinkDomainState.VERIFIED }
    val approvedCount: Int get() = domains.count { it.state == AppLinkDomainState.APPROVED || it.isUserSelected }
    val conflictCount: Int get() = domains.count { it.hasConflict }
    val unsetCount: Int get() = domains.count { it.state == AppLinkDomainState.UNSET && !it.isUserSelected }
    val hasAnyConflict: Boolean get() = conflictCount > 0
}

/**
 * Portable JSON backup format for Default Apps & Web Link selections.
 */
data class DefaultsRoleBackupItem(
    val roleName: String,
    val pkg: String
)

data class DefaultsWebLinkBackupItem(
    val pkg: String,
    val allowed: Boolean,
    val selectedDomains: List<String>
)

data class DefaultsBackupPayload(
    val format: String = FORMAT_V1,
    val roles: List<DefaultsRoleBackupItem>,
    val webLinks: List<DefaultsWebLinkBackupItem>,
    val createdAtMs: Long = 0L,
    val androidRelease: String = "",
    val deviceModel: String = "",
    val appVersion: String = ""
) {
    companion object {
        const val FORMAT_V1 = "lynx_defaults_backup_v1"
    }
}

enum class DefaultsDiffStatus {
    CHANGED,
    SAME,
    SKIP_NOT_INSTALLED,
    UNSUPPORTED_ANDROID
}

/**
 * One reviewable item shown in the Import Review overlay before restoring.
 */
data class DefaultsRestoreDiffItem(
    val id: String,
    val isRole: Boolean,
    val pkg: String,
    val roleName: String? = null,
    val linkAllowed: Boolean = true,
    val selectedDomains: List<String> = emptyList(),
    val titleId: String,
    val titleEn: String,
    val detailId: String,
    val detailEn: String,
    val status: DefaultsDiffStatus
)

/**
 * Local backup summary displayed in the Saved Backups section under `/sdcard/Lynx/defaults/`.
 */
data class DefaultsBackupFileSummary(
    val name: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val roleCount: Int?,
    val linkCount: Int?,
    val androidRelease: String
)

/**
 * Logical grouping for startup broadcast triggers so post-update hooks are clearly separated from boot.
 */
enum class BootTriggerGroup {
    BOOT,
    POST_UPDATE
}

/**
 * Unique BroadcastReceiver component (1 switch = 1 real component className).
 * Multiple actions declared on the same receiver class are merged into [actions].
 */
data class BootReceiverEntry(
    val className: String,
    val action: String,
    val isEnabled: Boolean,
    val actions: List<String> = listOf(action),
    val isDefaultEnabled: Boolean = true,
    val group: BootTriggerGroup = if (actions.any { it != "MY_PACKAGE_REPLACED" }) BootTriggerGroup.BOOT else BootTriggerGroup.POST_UPDATE
) {
    val isWorkManager: Boolean
        get() = className.contains("RescheduleReceiver", ignoreCase = true) ||
            className.contains("androidx.work", ignoreCase = true)
    val hasEarlyBoot: Boolean
        get() = actions.any { it == "LOCKED_BOOT_COMPLETED" }
}

/**
 * App joined with deduplicated startup receiver components & RUN_ANY_IN_BACKGROUND state.
 */
data class StartupAppEntry(
    val core: CoreAppInfo,
    val isBackgroundRestricted: Boolean,
    val receivers: List<BootReceiverEntry>
) {
    val bootReceivers: List<BootReceiverEntry> get() = receivers.filter { it.group == BootTriggerGroup.BOOT }
    val updateReceivers: List<BootReceiverEntry> get() = receivers.filter { it.group == BootTriggerGroup.POST_UPDATE }
    val hasEarlyBoot: Boolean get() = receivers.any { it.hasEarlyBoot }
    val hasEnabledEarlyBoot: Boolean get() = receivers.any { it.hasEarlyBoot && it.isEnabled }
    val enabledBootCount: Int get() = bootReceivers.count { it.isEnabled }
    val enabledReceiverCount: Int get() = receivers.count { it.isEnabled }
    val disabledBootCount: Int get() = bootReceivers.count { !it.isEnabled }
    val disabledReceiverCount: Int get() = receivers.count { !it.isEnabled }
    val isFullyRestricted: Boolean get() = bootReceivers.isNotEmpty() && disabledBootCount == bootReceivers.size
    val isPartiallyRestricted: Boolean get() = disabledReceiverCount > 0 || isBackgroundRestricted
}

/**
 * Portable JSON backup format for Startup rules under `/sdcard/Lynx/apps/`.
 */
data class StartupBackupItem(
    val pkg: String,
    val bgRestricted: Boolean,
    val disabledReceivers: List<String>
)

data class StartupBackupPayload(
    val format: String = FORMAT_V1,
    val items: List<StartupBackupItem>,
    val createdAtMs: Long = 0L,
    val androidRelease: String = "",
    val deviceModel: String = "",
    val appVersion: String = ""
) {
    companion object {
        const val FORMAT_V1 = "lynx_startup_backup_v1"
    }
}

data class StartupBackupFileSummary(
    val name: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val appCount: Int?,
    val androidRelease: String
)

enum class StartupDiffStatus {
    CHANGED,
    SAME,
    SKIP_NOT_INSTALLED
}

data class StartupRestoreDiffItem(
    val pkg: String,
    val label: String,
    val bgRestricted: Boolean,
    val disabledReceivers: List<String>,
    val detailId: String,
    val detailEn: String,
    val status: StartupDiffStatus
)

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
 * Android App Standby Buckets — covers all 7 real Android 9–15 values including
 * EXEMPTED (5) and NEVER/UNUSED (50) so exempt & unused apps are never mislabeled.
 */
enum class StandbyBucket(
    val cmdValue: String,
    val numericCode: Int,
    val labelId: String,
    val labelEn: String,
    val sortRank: Int,
    val selectable: Boolean
) {
    EXEMPTED("exempted", 5, "Kebal", "Exempt", 0, false),
    ACTIVE("active", 10, "Aktif", "Active", 1, true),
    WORKING("working_set", 20, "Harian", "Working", 2, true),
    FREQUENT("frequent", 30, "Sering", "Frequent", 3, true),
    RARE("rare", 40, "Jarang", "Rare", 4, true),
    RESTRICTED("restricted", 45, "Dibatasi", "Restricted", 5, true),
    NEVER("never", 50, "Belum dipakai", "Unused", 6, false);

    companion object {
        fun fromRaw(raw: String): StandbyBucket {
            val s = raw.trim().lowercase()
            val num = s.toIntOrNull()
            if (num != null) {
                return when {
                    num <= 5 -> EXEMPTED
                    num <= 10 -> ACTIVE
                    num <= 20 -> WORKING
                    num <= 30 -> FREQUENT
                    num <= 40 -> RARE
                    num <= 45 -> RESTRICTED
                    else -> NEVER
                }
            }
            return when {
                "exempt" in s -> EXEMPTED
                "working" in s -> WORKING
                "frequent" in s -> FREQUENT
                "rare" in s -> RARE
                "restricted" in s -> RESTRICTED
                "never" in s || "unused" in s -> NEVER
                else -> ACTIVE
            }
        }
    }
}

/**
 * Exact `dumpsys deviceidle whitelist` entry class so `system-excidle` is never
 * misrepresented as a full user-controllable Doze exemption.
 */
enum class DozeWhitelistKind(val rawName: String) {
    NONE("none"),
    SYSTEM_EXCIDLE("system-excidle"),
    USER("user"),
    SYSTEM("system")
}

data class BackgroundAppEntry(
    val core: CoreAppInfo,
    val bucket: StandbyBucket,
    val whitelistKind: DozeWhitelistKind = DozeWhitelistKind.NONE,
    val isBgOpRestricted: Boolean = false
) {
    val isDozeExempt: Boolean
        get() = whitelistKind == DozeWhitelistKind.USER || whitelistKind == DozeWhitelistKind.SYSTEM
}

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
