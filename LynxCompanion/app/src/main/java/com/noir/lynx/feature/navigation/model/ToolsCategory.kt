package com.noir.lynx.feature.navigation.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import com.noir.lynx.designsystem.theme.*

/**
 * ToolsCategory — Categorized navigation model for Halaman Alat (Tools & Lab Hub).
 *
 * Separates diagnostic tools, bench testing runners, and partition flashers
 * from kernel configuration parameters (Tuning Engine), ensuring zero redundancy.
 */
enum class ToolsCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color
) {
    BATTERY_LAB(
        id = "battery_lab",
        title = "Lab baterai & daya",
        subtitle = "Pengisian & kesehatan baterai",
        icon = Icons.Default.BatteryChargingFull,
        accentColor = StaticAccentGreen
    ),
    BENCHMARK(
        id = "benchmark",
        title = "Lab benchmark & frame",
        subtitle = "FPS & kelancaran frame",
        icon = Icons.Default.Assessment,
        accentColor = StaticAccentPurple
    ),
    FLASHER(
        id = "flasher",
        title = "Flasher & partisi boot",
        subtitle = "AnyKernel3 & cadangan",
        icon = Icons.Default.InstallMobile,
        accentColor = StaticAccentOrange
    ),
    LOG_CENTER(
        id = "log_center",
        title = "Pusat log & diagnostik",
        subtitle = "Crash, reboot & log kernel",
        icon = Icons.Default.Terminal,
        accentColor = StaticAccentBlue
    ),
    MAINTENANCE(
        id = "maintenance",
        title = "Pemeliharaan sistem",
        subtitle = "Penyimpanan, RAM, audio & reset",
        icon = Icons.Default.Build,
        accentColor = StaticAccentCyan
    ),
    APP_MANAGER(
        id = "app_manager",
        title = "Manajer aplikasi",
        subtitle = "Default, startup, izin & paket",
        icon = Icons.Default.Apps,
        accentColor = StaticAccentPurple
    ),
    SYSTEM_PROPS(
        id = "system_props",
        title = "Properti sistem",
        subtitle = "Inspeksi & resetprop",
        icon = Icons.Default.Tune,
        accentColor = StaticAccentBlue
    ),
    ROOT_MODULES(
        id = "root_modules",
        title = "Modul root",
        subtitle = "Pasang, bentrok & boot",
        icon = Icons.Default.Layers,
        accentColor = StaticAccentOrange
    ),
    HOSTS_MANAGER(
        id = "hosts_manager",
        title = "Pemblokir domain",
        subtitle = "Berkas hosts lokal",
        icon = Icons.Default.Shield,
        accentColor = StaticAccentGreen
    ),
    MEDIA_CODEC(
        id = "media_codec",
        title = "Video & codec",
        subtitle = "OMX & Codec 2.0",
        icon = Icons.Default.Movie,
        accentColor = StaticAccentCyan
    );

    companion object {
        fun fromId(id: String?): ToolsCategory? = when (id) {
            "preferences", "media_codec" -> MEDIA_CODEC
            else -> values().firstOrNull { it.id == id }
        }
    }
}
