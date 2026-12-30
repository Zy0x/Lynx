package com.noir.lynx.feature.rootmodules.model

enum class RootHostKind(val displayName: String, val badge: String, val mountMethod: String) {
    KERNEL_SU("KernelSU", "KS", "OverlayFS"),
    MAGISK("Magisk", "MG", "Magic Mount"),
    APATCH("APatch", "AP", "OverlayFS"),
    UNKNOWN("Root", "RT", "Module Mount")
}

data class RootHostInfo(
    val kind: RootHostKind,
    val version: String,
    val hasZygisk: Boolean,
    val zygiskLabel: String,
    val selinuxMode: String,
    val modulesDir: String,
    val canInstallZip: Boolean
)

data class RootModuleEntry(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: String,
    val author: String,
    val description: String,
    val updateJsonUrl: String,
    val sizeKb: Long,
    val isEnabled: Boolean,
    val isSkipMount: Boolean,
    val isPendingRemove: Boolean,
    val isPendingUpdate: Boolean,
    val isSelf: Boolean,
    val hasWebUi: Boolean,
    val hasAction: Boolean,
    val hooks: List<String>,
    val overlayPaths: List<String>,
    val bannerRelPath: String = ""
) {
    val sizeMb: Double get() = sizeKb.toDouble() / 1024.0
    val isMountEffective: Boolean get() = isEnabled && !isSkipMount && !isPendingRemove
}

data class ModuleOverlayConflict(
    val path: String,
    val modules: List<RootModuleEntry>
)

data class ModuleFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val modeOctal: String,
    val isTextLike: Boolean
)

data class ModuleUpdateInfo(
    val moduleId: String,
    val remoteVersion: String,
    val remoteVersionCode: Int,
    val zipUrl: String,
    val changelogUrl: String,
    val hasUpdate: Boolean
)

data class ZipModuleInspection(
    val stagedPath: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val id: String,
    val name: String,
    val version: String,
    val versionCode: String,
    val author: String,
    val description: String,
    val existingVersion: String?,
    val hooks: List<String>,
    val overlayPaths: List<String>,
    val conflictingModules: List<String>,
    val isValid: Boolean,
    val errorMessageId: String? = null,
    val errorMessageEn: String? = null
)

data class ModuleActionResult(
    val ok: Boolean,
    val messageId: String,
    val messageEn: String
)

data class ModuleBackupFileSummary(
    val name: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

enum class RebootTarget(
    val cmdArg: String,
    val titleId: String,
    val titleEn: String,
    val subId: String,
    val subEn: String
) {
    NORMAL(
        "",
        "Mulai ulang sistem", "Reboot system",
        "Menerapkan perubahan modul yang tertunda.", "Applies pending module changes."
    ),
    RECOVERY(
        "recovery",
        "Mulai ulang ke Recovery", "Reboot to Recovery",
        "Untuk cadangan, pasang ulang ROM, atau perbaikan darurat.", "For backups, ROM installs, or recovery fixes."
    ),
    BOOTLOADER(
        "bootloader",
        "Mulai ulang ke Bootloader", "Reboot to Bootloader",
        "Mode antarmuka bootloader perangkat keras (fastboot klasik).", "Hardware bootloader interface (classic fastboot)."
    ),
    FASTBOOTD(
        "fastboot",
        "Mulai ulang ke Fastbootd (userspace)", "Reboot to Fastbootd (userspace)",
        "Untuk mengelola partisi dinamis (system, vendor, product).", "For dynamic partitions (system, vendor, product)."
    )
}
