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
            description = "Indikator kapsul dinamis melayang di bagian atas layar",
            isDefault = true,
        ),
        ModeFeedbackOption(
            key = STYLE_JEWEL_BOTTOM,
            title = "Kapsul Melayang (Bawah)",
            shortTitle = "Kapsul Bawah",
            description = "Indikator kapsul dinamis melayang di bagian bawah layar",
        ),
        ModeFeedbackOption(
            key = STYLE_SYSTEM_TOAST,
            title = "Toast Standar Android",
            shortTitle = "Toast Sistem",
            description = "Notifikasi teks ringkas bawaan sistem operasi Android",
        ),
        ModeFeedbackOption(
            key = STYLE_STATUS_BAR,
            title = "Status Bar Saja",
            shortTitle = "Status Bar",
            description = "Notifikasi senyap di bilah status tanpa pop-up melayang",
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

    fun resolveProfileDisplayInfo(profile: String): Pair<String, String> = when (profile.lowercase().trim()) {
        "extreme" -> "🔥" to "Ekstrem"
        "performance" -> "⚡" to "Performa"
        "powersave" -> "🍃" to "Hemat Daya"
        "auto" -> "🤖" to "Auto (AI)"
        else -> "⚖️" to "Seimbang"
    }

    fun resolveStatusBarMessage(profile: String, cleanReason: String = ""): Pair<String, String> {
        val (emoji, label) = resolveProfileDisplayInfo(profile)
        val suffix = cleanReason.trim().takeIf { it.isNotEmpty() }?.let { " • $it" }.orEmpty()
        return "Lynx Universal" to "$emoji Mode $label Aktif$suffix"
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

    fun testButtonLabel(style: String): String = when (normalizeStyle(style)) {
        STYLE_JEWEL_TOP -> "Uji Pratinjau Kapsul (Atas)"
        STYLE_JEWEL_BOTTOM -> "Uji Pratinjau Kapsul (Bawah)"
        STYLE_SYSTEM_TOAST -> "Uji Toast Standar Android"
        STYLE_STATUS_BAR -> "Kirim Notifikasi ke Status Bar"
        else -> "Mode Hening Aktif"
    }
}
