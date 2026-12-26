package com.noir.lynx.feature.navigation.model

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeUp

enum class TuningCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    PROFILES("profiles", "Profil Performa", "Manajemen Profil & Otomasi Per-Aplikasi", Icons.Default.Speed),
    HUD("hud", "Overlay Game (HUD)", "Overlay Game & Telemetri Real-Time", Icons.Default.Visibility),
    ADDONS("addons", "Ekstensi Game", "Auto-Skip, Smart Combo & Pengaya In-Game", Icons.Default.Extension),
    CPU("cpu", "CPU & Penjadwal", "Kluster, Respon Daya & Penjadwal", Icons.Default.Memory),
    GPU("gpu", "GPU & Layar", "Clock GPU, Driver Boost & Refresh Rate", Icons.Default.SportsEsports),
    THERMAL("thermal", "Termal & Pendinginan", "Sensor Langsung, Trip Points & Bypass", Icons.Default.LocalFireDepartment),
    CHARGING("charging", "Baterai & Pengisian", "Bypass Pengisian & Arus Cepat", Icons.Default.BatteryChargingFull),
    MEMORY("memory", "Memori & Penyimpanan", "ZRAM, Swappiness, LMK & I/O", Icons.Default.Storage),
    NETWORK("network", "Wi-Fi & Jaringan", "Wi-Fi CAM, TCP Congestion & DNS", Icons.Default.Wifi),
    AUDIO("audio", "Audio & Getar", "Low-Latency MMAP, DAC Gain & Haptik", Icons.AutoMirrored.Filled.VolumeUp),
    SYSTEM("system", "Sistem & Kernel", "Sysfs Lanjutan, Printk & Keamanan Kernel", Icons.Default.Security);

    companion object {
        fun fromId(id: String?): TuningCategory? = values().firstOrNull { it.id == id }
    }
}
