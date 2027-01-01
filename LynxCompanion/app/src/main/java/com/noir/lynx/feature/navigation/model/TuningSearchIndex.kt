package com.noir.lynx.feature.navigation.model

import java.util.Locale

data class TuningSearchEntry(
    val id: String,
    val title: String,
    val breadcrumb: String,
    val categoryId: String,
    val subTabIndex: Int? = null,
    val addonId: String? = null,
    val keywords: String
)

/**
 * Pure-JVM index mapping Tuning sub-pages, sub-tabs, add-ons, and deep controls
 * to their exact navigation target inside [com.noir.lynx.ui.TuningTabContent].
 */
object TuningSearchIndex {
    val entries: List<TuningSearchEntry> = listOf(
        // ── Profil Performa ───────────────────────────────────────────────
        TuningSearchEntry(
            id = "prof_catalog",
            title = "Katalog Profil Performa",
            breadcrumb = "Profil Performa → Katalog Profil",
            categoryId = "profiles",
            subTabIndex = 0,
            keywords = "hemat daya powersave seimbang balance performa performance ekstrem extreme otomatis auto dormant kustom override"
        ),
        TuningSearchEntry(
            id = "prof_feedback",
            title = "Gaya Notifikasi & Umpan Balik",
            breadcrumb = "Profil Performa → Notifikasi",
            categoryId = "profiles",
            subTabIndex = 0,
            keywords = "pill pil melayang toast status bar notifikasi feedback pindah profil"
        ),
        TuningSearchEntry(
            id = "prof_automation",
            title = "Otomasi Aplikasi & Aturan",
            breadcrumb = "Profil Performa → Otomasi Aplikasi",
            categoryId = "profiles",
            subTabIndex = 1,
            keywords = "app rules aturan game otomatis smart ai cooldown daftar aplikasi"
        ),
        TuningSearchEntry(
            id = "prof_power_guard",
            title = "Proteksi Daya Gaming (2 Lapis)",
            breadcrumb = "Profil Performa → Otomasi Aplikasi",
            categoryId = "profiles",
            subTabIndex = 1,
            keywords = "auto bypass charging auto limit arus gaming 1500 1700 ma"
        ),

        // ── Overlay Game (HUD) ────────────────────────────────────────────
        TuningSearchEntry(
            id = "hud_studio",
            title = "Studio Overlay & Monitor OSD",
            breadcrumb = "Overlay Game (HUD)",
            categoryId = "hud",
            keywords = "fps osd sidebar bilah samping zero chrome tepi kiri kanan skala teks opasitas urutan metrik watermark"
        ),
        TuningSearchEntry(
            id = "hud_permissions",
            title = "Izin Layanan Overlay & Baterai",
            breadcrumb = "Overlay Game (HUD)",
            categoryId = "hud",
            keywords = "tampil di atas aplikasi overlay permission notifikasi layanan bebas pembatasan baterai"
        ),

        // ── Ekstensi Game (Add-ons — all 13 entries) ──────────────────────
        TuningSearchEntry(
            id = "addon_autoskip",
            title = "Auto-Skip Genshin & Dialog",
            breadcrumb = "Ekstensi Game → Otomasi & Input",
            categoryId = "addons",
            addonId = "autoskip",
            keywords = "autoskip auto skip dialog genshin narasi interval ketukan"
        ),
        TuningSearchEntry(
            id = "addon_glow",
            title = "Kilau Notifikasi (Edge Glow)",
            breadcrumb = "Ekstensi Game → Fokus & Layar",
            categoryId = "addons",
            addonId = "glow",
            keywords = "edge glow bezel cahaya tepi notifikasi pesan game"
        ),
        TuningSearchEntry(
            id = "addon_combo",
            title = "Smart Combo & Macro",
            breadcrumb = "Ekstensi Game → Otomasi & Input",
            categoryId = "addons",
            addonId = "combo",
            keywords = "macro combo touchshare loop delay rekaman koordinat"
        ),
        TuningSearchEntry(
            id = "addon_zonetouch",
            title = "Zone Touch & Boost",
            breadcrumb = "Ekstensi Game → Otomasi & Input",
            categoryId = "addons",
            addonId = "zonetouch",
            keywords = "zone touch sampling rate debounce inputreader dispatcher uji sentuh"
        ),
        TuningSearchEntry(
            id = "addon_focus",
            title = "Mode Fokus & Blokir Heads-Up",
            breadcrumb = "Ekstensi Game → Fokus & Layar",
            categoryId = "addons",
            addonId = "focus_shield",
            keywords = "focus shield dnd jangan ganggu blokir pop-up heads-up notifikasi"
        ),
        TuningSearchEntry(
            id = "addon_awake",
            title = "Kunci Kecerahan & Tetap Menyala",
            breadcrumb = "Ekstensi Game → Fokus & Layar",
            categoryId = "addons",
            addonId = "awake_brightness",
            keywords = "keep screen on brightness lock auto-brightness timeout 30 menit"
        ),
        TuningSearchEntry(
            id = "addon_net",
            title = "Penstabil Jaringan & Wi-Fi",
            breadcrumb = "Ekstensi Game → Jaringan & Daya",
            categoryId = "addons",
            addonId = "net_stabilizer",
            keywords = "wifi latensi rendah hot standby mobile_data_always_on tcp bufferbloat ping turbo"
        ),
        TuningSearchEntry(
            id = "addon_bypass",
            title = "Bypass Charging In-Game",
            breadcrumb = "Baterai & Pengisian → Pengisian",
            categoryId = "charging",
            subTabIndex = 0,
            keywords = "bypass session gaming charging langsung motherboard"
        ),
        TuningSearchEntry(
            id = "addon_cooldown",
            title = "Timer Pengingat Cooldown",
            breadcrumb = "Ekstensi Game → Utilitas",
            categoryId = "addons",
            addonId = "cooldown_timer",
            keywords = "timer cooldown preset sidebar tes getar pengingat"
        ),
        TuningSearchEntry(
            id = "addon_unlocker",
            title = "Game Unlocker & FPS Boost",
            breadcrumb = "Ekstensi Game → Grafis & Unlocker",
            categoryId = "addons",
            addonId = "game_unlocker",
            keywords = "game unlocker zygisk spoof gpu perangkat buka limit fps 90 120"
        ),
        TuningSearchEntry(
            id = "addon_magicbox",
            title = "Ketuk Otomatis (Auto-Tap / Kombo)",
            breadcrumb = "Ekstensi Game → Otomasi & Input",
            categoryId = "addons",
            addonId = "combo",
            keywords = "magic box auto tap ketuk otomatis koordinat interval kombo makro"
        ),
        TuningSearchEntry(
            id = "addon_recorder",
            title = "Perekam Layar Game",
            breadcrumb = "Ekstensi Game → Utilitas",
            categoryId = "addons",
            addonId = "recorder",
            keywords = "screen recorder rekam layar gameplay audio mic stealth 720p"
        ),
        TuningSearchEntry(
            id = "addon_floating",
            title = "Jendela Apung & Pintasan",
            breadcrumb = "Ekstensi Game → Utilitas",
            categoryId = "addons",
            addonId = "floating",
            keywords = "floating window freeform jendela virtual dock pintasan"
        ),

        // ── CPU & Penjadwal ───────────────────────────────────────────────
        TuningSearchEntry(
            id = "cpu_cluster_gov",
            title = "Governor & Frekuensi Kluster CPU",
            breadcrumb = "CPU & Penjadwal → Performa",
            categoryId = "cpu",
            subTabIndex = 0,
            keywords = "kluster cluster core clock min max lock schedutil rate limits up_rate down_rate load boost"
        ),
        TuningSearchEntry(
            id = "cpu_platform_boost",
            title = "Boost Input, Bus & Anti-Throttling",
            breadcrumb = "CPU & Penjadwal → Performa",
            categoryId = "cpu",
            subTabIndex = 0,
            keywords = "touchboost input boost ppm policy dlpt imax interconnect devfreq bus bandwidth power mode"
        ),
        TuningSearchEntry(
            id = "cpu_scheduler",
            title = "Penjadwal, Uclamp & Migrasi Task",
            breadcrumb = "CPU & Penjadwal → Sistem",
            categoryId = "cpu",
            subTabIndex = 1,
            keywords = "uclamp upmigrate downmigrate top-app prefer_idle big task rotation energy aware iowait boost workqueue power efficient"
        ),
        TuningSearchEntry(
            id = "cpu_cpusets",
            title = "Alokasi Core (CPU Sets)",
            breadcrumb = "CPU & Penjadwal → Sistem",
            categoryId = "cpu",
            subTabIndex = 1,
            keywords = "cpuset cpu sets isolasi thread core foreground background top-app"
        ),
        TuningSearchEntry(
            id = "cpu_idle",
            title = "C-States, Latensi & Core Parking",
            breadcrumb = "CPU & Penjadwal → Sistem",
            categoryId = "cpu",
            subTabIndex = 1,
            keywords = "cpuidle c-states cstate aware latensi arm pll core parking hotplug"
        ),
        TuningSearchEntry(
            id = "cpu_monitor",
            title = "Monitor Inti & Topologi Silikon",
            breadcrumb = "CPU & Penjadwal → Monitor",
            categoryId = "cpu",
            subTabIndex = 2,
            keywords = "beban cpu online offline core isa arsitektur frekuensi real-time"
        ),

        // ── GPU & Layar ───────────────────────────────────────────────────
        TuningSearchEntry(
            id = "gpu_clock",
            title = "Kontrol Clock OPP & Beban GPU",
            breadcrumb = "GPU & Layar → GPU",
            categoryId = "gpu",
            subTabIndex = 0,
            keywords = "mode cepat hemat seimbang esports ekstrem frekuensi mhz lock grafik waveform"
        ),
        TuningSearchEntry(
            id = "gpu_kernel_driver",
            title = "Driver Hardware Kernel GPU",
            breadcrumb = "GPU & Layar → GPU",
            categoryId = "gpu",
            subTabIndex = 0,
            keywords = "adreno kgsl mtk ged mali kbase devfreq preemption sptp pc power level floor dvfs margin core mask fpsgo bus always on idle timer llc"
        ),
        TuningSearchEntry(
            id = "gpu_hwui",
            title = "Compositor & Pipeline HWUI",
            breadcrumb = "GPU & Layar → GPU",
            categoryId = "gpu",
            subTabIndex = 0,
            keywords = "vulkan skiavk skiagl opengl surfaceflinger latch backpressure shader cache msaa hw vsync hint manager texture cache"
        ),
        TuningSearchEntry(
            id = "gpu_per_app",
            title = "Driver Grafis Per-Aplikasi (ANGLE)",
            breadcrumb = "GPU & Layar → GPU",
            categoryId = "gpu",
            subTabIndex = 0,
            keywords = "game driver aosp angle vulkan refresh rate per app"
        ),
        TuningSearchEntry(
            id = "gpu_refresh_scale",
            title = "Refresh Rate, DC Dimming & Skala Render",
            breadcrumb = "GPU & Layar → Layar",
            categoryId = "gpu",
            subTabIndex = 1,
            keywords = "60hz 90hz 120hz hwc dinamis dc dimming resolusi esports downscale layar"
        ),
        TuningSearchEntry(
            id = "gpu_touch",
            title = "Touch Micro-Sense & Presisi",
            breadcrumb = "GPU & Layar → Layar",
            categoryId = "gpu",
            subTabIndex = 1,
            keywords = "touch kalibrasi novatek spi irq pelindung tepi respons sentuh"
        ),
        TuningSearchEntry(
            id = "gpu_kcal",
            title = "Kalibrasi Warna Layar (KCAL)",
            breadcrumb = "GPU & Layar → Layar",
            categoryId = "gpu",
            subTabIndex = 1,
            keywords = "kcal warna rgb saturasi kontras hue value mdss layar"
        ),
        TuningSearchEntry(
            id = "gpu_info_diag",
            title = "Identitas Silikon, OPP & Node GPU",
            breadcrumb = "GPU & Layar → Info",
            categoryId = "gpu",
            subTabIndex = 2,
            keywords = "tabel opp dvfs pipeline komposisi surfaceflinger node kernel sysfs read-only"
        ),

        // ── Termal & Pendinginan ──────────────────────────────────────────
        TuningSearchEntry(
            id = "thermal_modes",
            title = "Mode Proteksi & Bypass Termal",
            breadcrumb = "Termal & Pendinginan → Mode & Proteksi",
            categoryId = "thermal",
            subTabIndex = 0,
            keywords = "oem stabil performa bypass darurat 75c throttling fps suhu"
        ),
        TuningSearchEntry(
            id = "thermal_oem",
            title = "Trip Points Kustom & Netralisasi OEM",
            breadcrumb = "Termal & Pendinginan → Mode & Proteksi",
            categoryId = "thermal",
            subTabIndex = 0,
            keywords = "joyose gos ppm msm_thermal bcl ambang suhu batas kecerahan"
        ),
        TuningSearchEntry(
            id = "thermal_vendor_hal",
            title = "Konfigurasi Vendor HAL & Editor INI",
            breadcrumb = "Termal & Pendinginan → Vendor & Sensor",
            categoryId = "thermal",
            subTabIndex = 1,
            keywords = "bind-mount thermal.conf raw ini vendor hal reset oem"
        ),
        TuningSearchEntry(
            id = "thermal_sensors",
            title = "Radar Sensor Temperatur Multi-Zona",
            breadcrumb = "Termal & Pendinginan → Vendor & Sensor",
            categoryId = "thermal",
            subTabIndex = 1,
            keywords = "thermal zone sensor suhu cpu gpu baterai skin real-time"
        ),

        // ── Baterai & Pengisian ───────────────────────────────────────────
        TuningSearchEntry(
            id = "bat_modes",
            title = "Mode Pengisian & Arus Cepat",
            breadcrumb = "Baterai & Pengisian → Pengisian",
            categoryId = "charging",
            subTabIndex = 0,
            keywords = "hyper charge pengisian sejuk standar kustom fast charge watt ma"
        ),
        TuningSearchEntry(
            id = "bat_protection",
            title = "Bypass, Auto-Cut & Penjaga Suhu",
            breadcrumb = "Baterai & Pengisian → Pengisian",
            categoryId = "charging",
            subTabIndex = 0,
            keywords = "auto-cut auto cut batas baterai persen smart tapering emergency temp guard motherboard"
        ),
        TuningSearchEntry(
            id = "bat_info",
            title = "Kesehatan Sel (SoH), SOT & Deep Sleep",
            breadcrumb = "Baterai & Pengisian → Informasi",
            categoryId = "charging",
            subTabIndex = 1,
            keywords = "bms kapasitas mah siklus kalibrasi fuel gauge screen on time"
        ),

        // ── Memori & Penyimpanan ──────────────────────────────────────────
        TuningSearchEntry(
            id = "mem_zram",
            title = "RAM Virtual (ZRAM) & Swappiness",
            breadcrumb = "Memori & Penyimpanan → RAM & ZRAM",
            categoryId = "memory",
            subTabIndex = 0,
            keywords = "zram swap lz4 zstd lzo kompresi kapasitas agresivitas swappiness"
        ),
        TuningSearchEntry(
            id = "mem_vm",
            title = "Virtual Memory, MGLRU & Writeback",
            breadcrumb = "Memori & Penyimpanan → VM & Entropi",
            categoryId = "memory",
            subTabIndex = 1,
            keywords = "mglru vfs cache pressure page-cluster dirty ratio background writeback ksm"
        ),
        TuningSearchEntry(
            id = "mem_lmk_rng",
            title = "LMK, Tekanan PSI & Entropy Pool",
            breadcrumb = "Memori & Penyimpanan → VM & Entropi",
            categoryId = "memory",
            subTabIndex = 1,
            keywords = "low memory killer lmk psi stall parsial penuh entropy rng kriptografi"
        ),
        TuningSearchEntry(
            id = "mem_storage",
            title = "Penjadwal I/O, Read-Ahead & Blok",
            breadcrumb = "Memori & Penyimpanan → Penyimpanan",
            categoryId = "memory",
            subTabIndex = 2,
            keywords = "ufs emmc microsd storage scheduler read-ahead antrean queue mountx partisi"
        ),

        // ── Wi-Fi & Jaringan ──────────────────────────────────────────────
        TuningSearchEntry(
            id = "net_monitor",
            title = "Monitor Tautan, Radio & Interface",
            breadcrumb = "Wi-Fi & Jaringan → Monitor",
            categoryId = "network",
            subTabIndex = 0,
            keywords = "link speed rssi sinyal mode gaming unduh cepat sys class net"
        ),
        TuningSearchEntry(
            id = "net_wifi_radio",
            title = "Optimasi Sinyal & Wi-Fi CAM",
            breadcrumb = "Wi-Fi & Jaringan → Kernel & TCP",
            categoryId = "network",
            subTabIndex = 1,
            keywords = "wifi power save cam ping stabilizer anti-jitter scan seluler siaga"
        ),
        TuningSearchEntry(
            id = "net_tcp",
            title = "Algoritma TCP, Qdisc & Buffer Soket",
            breadcrumb = "Wi-Fi & Jaringan → Kernel & TCP",
            categoryId = "network",
            subTabIndex = 1,
            keywords = "bbr cubic westwood reno fq_codel qdisc rps tcp fast open 16m bufferbloat"
        ),
        TuningSearchEntry(
            id = "net_dns",
            title = "Private DNS (DoT) & Katalog Server",
            breadcrumb = "Wi-Fi & Jaringan → DNS & ADB",
            categoryId = "network",
            subTabIndex = 2,
            keywords = "private dns dot tls adguard cloudflare nextdns controld custom hostname blokir iklan"
        ),
        TuningSearchEntry(
            id = "net_adb",
            title = "Kunci Koneksi ADB Nirkabel",
            breadcrumb = "Wi-Fi & Jaringan → DNS & ADB",
            categoryId = "network",
            subTabIndex = 2,
            keywords = "wireless adb port lock 5555 wifi debugging"
        ),

        // ── Audio & Getar ─────────────────────────────────────────────────
        TuningSearchEntry(
            id = "audio_pipeline",
            title = "MMAP Latensi Rendah & Hi-Res DAC",
            breadcrumb = "Audio & Getar → Pipeline",
            categoryId = "audio",
            subTabIndex = 0,
            keywords = "mmap aaudio fast track resampler spasial dac amp gain db sound control profil audio"
        ),
        TuningSearchEntry(
            id = "audio_bt",
            title = "Bluetooth Codec, LDAC & USB DAC",
            breadcrumb = "Audio & Getar → Bluetooth",
            categoryId = "audio",
            subTabIndex = 1,
            keywords = "bluetooth a2dp offload ldac sbc hd aptx le audio avrcp tws usb dac type-c"
        ),
        TuningSearchEntry(
            id = "audio_gsi",
            title = "Treble GSI, PHH Fix & AudioServer",
            breadcrumb = "Audio & Getar → GSI & HAL",
            categoryId = "audio",
            subTabIndex = 2,
            keywords = "phh treble gsi hal vendor properti bt audioserver restart reset oem"
        ),
        TuningSearchEntry(
            id = "audio_haptic",
            title = "Motor Getar & Intensitas Haptic",
            breadcrumb = "Audio & Getar → Haptic",
            categoryId = "audio",
            subTabIndex = 3,
            keywords = "haptic getar vibrasi intensitas uji pulsa kompensasi tegangan"
        ),

        // ── Sistem & Kernel ───────────────────────────────────────────────
        TuningSearchEntry(
            id = "sys_selinux",
            title = "SELinux, Printk & Framework GSI",
            breadcrumb = "Sistem & Kernel → Sistem",
            categoryId = "system",
            subTabIndex = 0,
            keywords = "selinux enforcing permissive printk silent log kernel treble gsi bilah navigasi doze"
        ),
        TuningSearchEntry(
            id = "sys_sysfs",
            title = "Katalog Node Sysfs & Deep Tunables",
            breadcrumb = "Sistem & Kernel → Sysfs",
            categoryId = "system",
            subTabIndex = 1,
            keywords = "deep tunables sysfs node kernel oem vendor parameter"
        ),
        TuningSearchEntry(
            id = "sys_kernel",
            title = "Skrip Shell Boot & Log Dmesg",
            breadcrumb = "Sistem & Kernel → Kernel",
            categoryId = "system",
            subTabIndex = 2,
            keywords = "custom script boot shell dmesg ring buffer kernel tools"
        ),
        TuningSearchEntry(
            id = "sys_devopts",
            title = "Opsi Pengembang & Skala Animasi",
            breadcrumb = "Sistem & Kernel → Opsi Dev",
            categoryId = "system",
            subTabIndex = 3,
            keywords = "opsi dev window transition animator duration scale cached freezer proses logd adb snapshot pemulihan oem"
        )
    )

    fun search(query: String, limit: Int = 20): List<TuningSearchEntry> {
        val tokens = query.trim().lowercase(Locale.US)
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return entries.mapNotNull { entry ->
            val titleLow = entry.title.lowercase(Locale.US)
            val crumbLow = entry.breadcrumb.lowercase(Locale.US)
            val keyLow = entry.keywords.lowercase(Locale.US)
            val haystack = "$titleLow $crumbLow $keyLow"
            if (!tokens.all { haystack.contains(it) }) return@mapNotNull null

            val score = tokens.sumOf { tok ->
                when {
                    titleLow.startsWith(tok) -> 10
                    titleLow.contains(tok) -> 6
                    crumbLow.contains(tok) -> 3
                    else -> 1
                }
            }
            entry to score
        }
            .sortedWith(compareByDescending<Pair<TuningSearchEntry, Int>> { it.second }.thenBy { it.first.title })
            .take(limit)
            .map { it.first }
    }
}
