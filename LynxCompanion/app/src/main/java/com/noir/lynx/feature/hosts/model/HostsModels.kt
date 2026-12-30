package com.noir.lynx.feature.hosts.model

enum class HostsRuleMode(val raw: String) {
    BLOCK("block"),
    ALLOW("allow")
}

data class HostsRuleEntry(
    val domain: String,
    val mode: HostsRuleMode,
    val note: String = "",
    val isCustom: Boolean = true
)

data class HostsSourceEntry(
    val id: String,
    val nameId: String,
    val nameEn: String,
    val url: String,
    val enabled: Boolean,
    val domainCount: Int = 0,
    val updatedLabel: String = ""
)

data class HostsStatusSnapshot(
    val isEnabled: Boolean,
    val blockedCount: Int,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val conflictModules: List<String>,
    val targetPath: String,
    val hasRoot: Boolean
)

data class HostsBackupFileSummary(
    val name: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

data class HostsActionResult(
    val ok: Boolean,
    val messageId: String,
    val messageEn: String
)

data class HostsResolveResult(
    val blocked: Boolean,
    val detailId: String,
    val detailEn: String
)
