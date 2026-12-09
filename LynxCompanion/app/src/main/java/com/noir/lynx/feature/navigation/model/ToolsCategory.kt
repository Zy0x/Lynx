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
        title = "Lab Baterai & Daya",
        subtitle = "Bench Pengisian, Stopwatch & Uji Kapasitas Nyata",
        icon = Icons.Default.BatteryChargingFull,
        accentColor = StaticAccentGreen
    ),
    BENCHMARK(
        id = "benchmark",
        title = "Lab Benchmark & Frame",
        subtitle = "FPS Profiler, Frame Recorder BLAST, Storage I/O & CCleaner",
        icon = Icons.Default.Assessment,
        accentColor = StaticAccentPurple
    ),
    FLASHER(
        id = "flasher",
        title = "Flasher & Partisi Boot",
        subtitle = "AnyKernel3 Flasher & Backup / Restore Citra Boot",
        icon = Icons.Default.InstallMobile,
        accentColor = StaticAccentOrange
    ),
    LOG_CENTER(
        id = "log_center",
        title = "Pusat Log & Forensik Sistem",
        subtitle = "Kernel Panic, Dropbox Crash, Log Daemon & Ring Buffer Dmesg",
        icon = Icons.Default.Terminal,
        accentColor = StaticAccentBlue
    ),
    MEDIA_CODEC(
        id = "media_codec",
        title = "Akselerasi Video & Codec",
        subtitle = "VPU Hardware Engine, Switch OMX / Codec2 & Codec Explorer",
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
