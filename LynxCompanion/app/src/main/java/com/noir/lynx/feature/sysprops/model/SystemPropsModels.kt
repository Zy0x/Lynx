package com.noir.lynx.feature.sysprops.model

enum class PropScope(val labelId: String, val labelEn: String) {
    LIVE("Langsung", "Live"),
    REBOOT("Perlu restart", "Reboot"),
    BOOT_RO("Saat boot (ro)", "Boot (ro)"),
    RUNTIME("Sistem", "System")
}

enum class PropRisk { LOW, MEDIUM, HIGH }

data class SystemPropEntry(
    val key: String,
    val value: String,
    val origValue: String,
    val scope: PropScope,
    val isVendor: Boolean,
    val isDisplay: Boolean,
    val isProtected: Boolean,
    val risk: PropRisk,
    val descId: String,
    val descEn: String,
    val presets: List<String> = emptyList()
) {
    val isChanged: Boolean get() = value != origValue
}

data class PropBackupItem(
    val key: String,
    val value: String
)

data class PropBackupPayload(
    val format: String = FORMAT_V1,
    val items: List<PropBackupItem>,
    val createdAtMs: Long = 0L,
    val androidRelease: String = "",
    val deviceModel: String = "",
    val appVersion: String = ""
) {
    companion object {
        const val FORMAT_V1 = "lynx_props_backup_v1"
    }
}

data class PropBackupFileSummary(
    val name: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val propCount: Int?,
    val androidRelease: String
)

enum class PropDiffStatus {
    CHANGED,
    SAME,
    SKIP_PROTECTED
}

data class PropRestoreDiffItem(
    val key: String,
    val targetValue: String,
    val currentValue: String,
    val status: PropDiffStatus
)

data class PropActionResult(
    val ok: Boolean,
    val messageId: String,
    val messageEn: String
)
