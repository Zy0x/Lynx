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
    val canInstallZip: Boolean,
    val variantName: String = kind.displayName,
    val variantBadge: String = kind.badge,
    val uapiVersion: String = "",
    val kernelVersionCode: String = "",
    val runtimeMode: String = "",
    val mountMethodLabel: String = kind.mountMethod,
    val mountShortLabel: String = kind.mountMethod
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
    val bannerRelPath: String = "",
    val isMetaModule: Boolean = false,
    val isSusfsModule: Boolean = false,
    val metaMountBackend: String = ""
) {
    val sizeMb: Double get() = sizeKb.toDouble() / 1024.0
    val isMountEffective: Boolean get() = isEnabled && !isSkipMount && !isPendingRemove
}

enum class MetaModuleStatus {
    ACTIVE,
    MISSING_REQUIRED,
    NOT_NEEDED,
    PENDING_REBOOT,
    DISABLED,
    CONFLICT
}

data class MetaModuleInfo(
    val status: MetaModuleStatus,
    val activeModuleId: String = "",
    val activeModuleName: String = "",
    val activeVersion: String = "",
    val mountBackend: String = "",
    val shortBackend: String = "",
    val symlinkTarget: String = "",
    val symlinkExists: Boolean = false,
    val ksudReportedInstalled: Boolean? = null,
    val activeRulesCount: Int? = null,
    val hooks: List<String> = emptyList(),
    val allMetaModuleIds: List<String> = emptyList(),
    val hasKernelConfigSupport: Boolean = false,
    val kernelSupportLabel: String = ""
)

enum class SusfsStatus {
    ACTIVE,
    KERNEL_ONLY,
    MODULE_ONLY,
    PENDING_REBOOT,
    DISABLED,
    NOT_DETECTED
}

data class SusfsInfo(
    val status: SusfsStatus,
    val version: String = "",
    val variant: String = "",
    val source: String = "",
    val moduleId: String = "",
    val moduleName: String = "",
    val moduleVersion: String = "",
    val enabledFeatures: List<String> = emptyList(),
    val symbolsHidden: Boolean = false,
    val kernelConfigPresent: Boolean = false,
    val binaryPath: String = ""
)

enum class EcosystemTone {
    ACTIVE, INFO, WARN, NEUTRAL
}

enum class EcosystemCategory {
    FRAMEWORK, INTEGRITY, HIDE, NETWORK, UTILITY, KERNEL
}

data class RootEcosystemItem(
    val key: String,
    val category: EcosystemCategory,
    val label: String,
    val value: String,
    val detail: String = "",
    val tone: EcosystemTone = EcosystemTone.NEUTRAL,
    val moduleId: String = ""
)

data class RootEnvironmentReport(
    val host: RootHostInfo,
    val metaModule: MetaModuleInfo,
    val susfs: SusfsInfo,
    val items: List<RootEcosystemItem>,
    val overlayMountsCount: Int = 0,
    val kernelOverlayFsSupported: Boolean = false,
    val kernelNoMountSupported: Boolean = false,
    val hasZeroMountDev: Boolean = false,
    val hasHymoDev: Boolean = false,
    val busyboxVersion: String = "",
    val busyboxApplets: Int = 0
)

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
