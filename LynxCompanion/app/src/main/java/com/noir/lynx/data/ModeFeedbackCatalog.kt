package com.noir.lynx.data

/** Metadata for a profile-transition feedback style. */
data class ModeFeedbackOption(
    val key: String,
    val title: String,
    val shortTitle: String,
    val description: String,
    val isDefault: Boolean = false,
)

/** Single source of truth for notification & transition feedback policies across UI and services. */
object ModeFeedbackCatalog {
    const val STYLE_JEWEL_TOP = "jewel_top"
    const val STYLE_JEWEL_BOTTOM = "jewel_bottom"
    const val STYLE_SYSTEM_TOAST = "system_toast"
    const val STYLE_STATUS_BAR = "status_bar"
    const val STYLE_DISABLED = "disabled"

    const val MORPH_SWITCH_TITLE = "Morphing Subjudul Dashboard"
    const val MORPH_SWITCH_SUBTITLE = "Subjudul header Dashboard ikut menampilkan status mode secara singkat saat beralih"

    val options: List<ModeFeedbackOption> = listOf(
        ModeFeedbackOption(
            key = STYLE_JEWEL_TOP,
            title = "Kapsul Melayang (Atas)",
            shortTitle = "Kapsul Atas",
            description = "Kapsul dinamis ringkas di tepi atas layar",
            isDefault = true,
        ),
        ModeFeedbackOption(
            key = STYLE_JEWEL_BOTTOM,
            title = "Kapsul Melayang (Bawah)",
            shortTitle = "Kapsul Bawah",
            description = "Kapsul dinamis ringkas di tepi bawah layar",
        ),
        ModeFeedbackOption(
            key = STYLE_SYSTEM_TOAST,
            title = "Toast Standar Android",
            shortTitle = "Toast Sistem",
            description = "Teks sistem Android yang ringkas tanpa pop-up melayang",
        ),
        ModeFeedbackOption(
            key = STYLE_STATUS_BAR,
            title = "Status Bar Saja",
            shortTitle = "Status Bar",
            description = "Notifikasi senyap rapi di bilah status tanpa pop-up layar",
        ),
        ModeFeedbackOption(
            key = STYLE_DISABLED,
            title = "Nonaktifkan Feedback",
            shortTitle = "Hening Total",
            description = "Hening total — tanpa notifikasi atau pop-up visual apa pun",
        ),
    )

    fun normalizeStyle(raw: String?): String = when (raw?.lowercase()?.trim()) {
        STYLE_JEWEL_BOTTOM -> STYLE_JEWEL_BOTTOM
        STYLE_SYSTEM_TOAST -> STYLE_SYSTEM_TOAST
        STYLE_STATUS_BAR -> STYLE_STATUS_BAR
        STYLE_DISABLED -> STYLE_DISABLED
        else -> STYLE_JEWEL_TOP
    }

    fun isOverlayStyle(style: String): Boolean {
        val norm = normalizeStyle(style)
        return norm == STYLE_JEWEL_TOP || norm == STYLE_JEWEL_BOTTOM
    }

    fun resolveProfileShortName(profile: String): String = when (profile.lowercase().trim()) {
        "extreme" -> "Ekstrem"
        "performance" -> "Performa"
        "powersave" -> "Hemat Daya"
        "auto" -> "Otomatis"
        else -> "Seimbang"
    }

    /** Returns compact non-redundant (mainLabel, tagBadge) pair for floating capsules. */
    fun resolveCapsuleLabelAndTag(profile: String, cleanReason: String = ""): Pair<String, String> {
        val shortName = resolveProfileShortName(profile)
        val trimmedReason = cleanReason.trim()
        return if (trimmedReason.isNotEmpty()) {
            shortName to trimmedReason
        } else {
            "Mode $shortName" to "Aktif"
        }
    }

    /** Returns crisp, emoji-free notification (title, body) for Android Status Bar. */
    fun resolveStatusBarMessage(profile: String, cleanReason: String = ""): Pair<String, String> {
        val shortName = resolveProfileShortName(profile)
        val trimmedReason = cleanReason.trim()
        val body = if (trimmedReason.isNotEmpty()) trimmedReason else "Profil sistem aktif"
        return "Mode $shortName Aktif" to body
    }

    /** Clean OS toast string without emojis or redundant branding repetition. */
    fun formatSystemToastText(
        profile: String,
        cleanReason: String = "",
        localize: (String) -> String = { it }
    ): String {
        val shortName = resolveProfileShortName(profile)
        val trimmedReason = cleanReason.trim()
        return if (trimmedReason.isNotEmpty()) {
            "Lynx • ${localize(shortName)} (${localize(trimmedReason)})"
        } else {
            "Lynx • ${localize("Mode $shortName Aktif")}"
        }
    }

    fun formatSystemToastText(
        toast: ModeToastData,
        localize: (String) -> String = { it }
    ): String {
        return when (toast.type) {
            ToastType.MODE -> {
                val cleanLabel = toast.modeLabel
                    .replace(Regex("\\s*\\([^)]*\\)"), "")
                    .trim()
                    .removePrefix("Mode ")
                    .removePrefix("mode ")
                    .removeSuffix(" Aktif")
                    .removeSuffix(" aktif")
                    .trim()
                val reason = toast.statusTag.trim()
                    .takeIf { it.isNotEmpty() && !it.equals("aktif", ignoreCase = true) }
                    .orEmpty()
                if (toast.modeId.isNotBlank()) {
                    formatSystemToastText(toast.modeId, reason, localize)
                } else if (reason.isNotEmpty()) {
                    "Lynx • ${localize(cleanLabel)} (${localize(reason)})"
                } else {
                    "Lynx • ${localize("Mode $cleanLabel Aktif")}"
                }
            }
            ToastType.SUCCESS, ToastType.ERROR, ToastType.WARNING ->
                "Lynx • ${localize(toast.modeLabel.trim())}"
            else -> "Lynx • ${localize(toast.modeLabel.trim())}"
        }
    }

    fun formatHeaderMorphText(toast: ModeToastData): String {
        if (toast.type != ToastType.MODE) return toast.modeLabel
        val stripped = toast.modeLabel
            .replace(Regex("\\s*\\([^)]*\\)"), "")
            .trim()
            .removePrefix("Mode ")
            .removePrefix("mode ")
            .removeSuffix(" Aktif")
            .removeSuffix(" aktif")
            .trim()
            .ifBlank { "Seimbang" }
        return "Mode $stripped Aktif"
    }

    fun formatTagLabel(rawTag: String): String {
        val trimmed = rawTag.trim()
        return when (trimmed.lowercase()) {
            "aktif" -> "Aktif"
            "sukses" -> "Sukses"
            "gagal" -> "Gagal"
            "peringatan" -> "Peringatan"
            "info" -> "Info"
            "preset" -> "Preset"
            else -> trimmed
        }
    }

    fun testButtonLabel(style: String): String = when (normalizeStyle(style)) {
        STYLE_JEWEL_TOP -> "Uji Pratinjau Kapsul (Atas)"
        STYLE_JEWEL_BOTTOM -> "Uji Pratinjau Kapsul (Bawah)"
        STYLE_SYSTEM_TOAST -> "Uji Toast Standar Android"
        STYLE_STATUS_BAR -> "Kirim Notifikasi ke Status Bar"
        else -> "Mode Hening Aktif"
    }
}
