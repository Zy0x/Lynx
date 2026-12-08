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
    PROFILES("profiles", "Profil Performa Kernel", "Manajemen Profil & Otomasi Per-Aplikasi", Icons.Default.Speed),
    HUD("hud", "Lynx Engine", "Overlay Game, Telemetri Real-Time & Alat Taktis", Icons.Default.Visibility),
    ADDONS("addons", "Lynx Add-ons", "Auto-Skip, Smart Combo & Pengaya In-Game", Icons.Default.Extension),
    CPU("cpu", "CPU Performa", "Kluster, Respon Daya & Penjadwal", Icons.Default.Memory),
    GPU("gpu", "GPU & Display", "Clock GPU, Driver Boost & Refresh Rate", Icons.Default.SportsEsports),
    THERMAL("thermal", "Thermal & Anti-Throttling", "Live Matrix, Trip Points & Bypass", Icons.Default.LocalFireDepartment),
    CHARGING("charging", "Battery & Charging", "Bypass Charging & Extreme Fast Charge", Icons.Default.BatteryChargingFull),
    MEMORY("memory", "Memory & Storage", "ZRAM, Swappiness, LMK & I/O", Icons.Default.Storage),
    NETWORK("network", "Wi-Fi & Network Engine", "Wi-Fi CAM, TCP Congestion & DNS Switcher", Icons.Default.Wifi),
    AUDIO("audio", "Audio & Haptic", "Low-Latency MMAP, DAC Gain & Haptic Motor", Icons.AutoMirrored.Filled.VolumeUp),
    SYSTEM("system", "Subsystem & Deep Tunables", "Sysfs Lanjutan, Printk & Kernel Safety", Icons.Default.Security);

    companion object {
        fun fromId(id: String?): TuningCategory? = values().firstOrNull { it.id == id }
    }
}
