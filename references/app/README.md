# 📱 Reference Apps — Decompiled Architecture & UI/UX Catalog

Direktori ini menyimpan APK referensi beserta hasil dekompilasi penuhnya (`apktool` + `jadx`) di `references/app/decompiled/` (dikecualikan dari Git via `.gitignore`) sebagai acuan perancangan UI/UX dan probing perangkat keras untuk **LynxCompanion**:

1. **Franco Kernel Manager v7.0.48** (`com.franco.kernel`) → Acuan **Simple Mode / Tampilan Sederhana Lynx**
2. **DevCheck v6.69** (`flar2.devcheck`) → Acuan **UI/UX Modern, Bento Segmented Cards, & Dashboard Informasi Perangkat**
3. **Device Info HW v5.27.1** (`ru.andr7e.deviceinfohw.pro`) → Acuan **Kedalaman Probing Hardware, Partitions, Drivers, PMIC, & Sensor Diagnostics**

---

## 📂 Lokasi Hasil Dekompilasi Lokal

Setiap APK telah dibongkar ke dua format di `references/app/decompiled/<app>/`:

| Aplikasi | Paket | `apktool/` (XML, Manifest, Values, Smali) | `jadx/` (Sumber Java/Kotlin & Resources) |
| :--- | :--- | :--- | :--- |
| **Franco Kernel Manager v7.0.48** | `com.franco.kernel` | `decompiled/franco_kernel_manager/apktool/` (112 layout app) | `decompiled/franco_kernel_manager/jadx/` (1 DEX) |
| **DevCheck v6.69** | `flar2.devcheck` | `decompiled/devcheck/apktool/` (277 layout app) | `decompiled/devcheck/jadx/` (6 DEX) |
| **Device Info HW v5.27.1** | `ru.andr7e.deviceinfohw.pro` | `decompiled/device_info_hw/apktool/` (68 layout app) | `decompiled/device_info_hw/jadx/` (1 DEX, pure Java/Kotlin) |

---

## 1. Franco Kernel Manager (`com.franco.kernel`) — Pola "Simple UI"

### Pola Navigasi Utama (`activity_main_.xml` + `MainActivity.java`)
- **Bottom-Anchored Expandable Sheet Navigation**: Menggunakan `CoordinatorLayout` dengan `BottomSheetBehavior` (`@id/bottom_navigation_container`) yang menempatkan judul halaman, tombol Settings, Help, dan Hamburger di bar bawah, lalu membentangkan daftar menu (`@id/drawer` via `drawer_item.xml`) ke atas saat ditekan.
- **Anchored Extended FAB (`@id/fab`)**: Terikat di atas bar bawah untuk aksi cepat kontekstual.
- **10 Halaman Drawer Utama** (`c3/e.java`):
  1. `Dashboard` (`Dashboard.java`)
  2. `Flasher` (`Flasher.java`)
  3. `Backups center` (`BackupRestore.java`)
  4. `CPU and GPU` (`CpuManager.java`)
  5. `Kernel settings` (`KernelSettings.java` → sub-tab `CUSTOM`, `IO`, `LED`, `MEMORY`, `MISC`, `SCHEDULER`, `SOUND`, `VIBRATION`)
  6. `Display control` (`DisplayControl.java` + `DisplayProfiles`, `NightShift`, `HighBrightnessMode`, `Klapse`)
  7. `Per-app profiles` (`PerAppProfiles.java` + `ForegroundAppDetectionService`)
  8. `Scripts manager` (`ScriptsManager.java` + QuickTiles `Script1Tile`–`Script3Tile`)
  9. `Battery life tips` (`Tips.java` + `BatteryMonitor`)
  10. `Build.prop editor` (`BuildPropEditor.java`)

### Struktur Dashboard Ringkas (`fragment_dashboard.xml`)
Dashboard FKM menampilkan **5 blok kartu utama** yang bersih dan langsung terbaca (*glanceable*):
1. **CPU**: `System load`, max freq per cluster (`cluster1` Little, `cluster2` Big, `cluster3` Prime), dan `Governor`.
2. **GPU**: `Usage`, `Current freq`, `Max freq`, serta vendor/renderer/version/model (`GpuUtilsAdreno`, `GpuUtilsMali`, `GpuUtilsGeneric`, `GpuUtilsKirin`, `GpuUtilsPvr`).
3. **MEMORY**: Ringkasan `RAM` (Total, Free, Used) dan `zRAM` (Total, Used).
4. **BATTERY**: Kapasitas, persentase, status, health, suhu, perkiraan sisa waktu, dan pintasan ke `Stats & options`.
5. **SYSTEM**: `loadavg`, `entropy`, `uptime`, `deep_sleep`, `wireguard_version`, dan versi `kernel`.

### Token Visual Kunci
- Aksen utama: `fkColorAccent` (`#66cdaa`) / `teal_700`, permukaan drawer `#f5f5f5` (light) / `md_grey_950` (`#bb111111`) / `navbar_color` (`#111111`).
- Item drawer aktif menggunakan kapsul sudut membulat `16dp` dengan fill transparan bertinta aksen (`alpha = 75`).

---

## 2. DevCheck (`flar2.devcheck`) — Pola UI/UX Device Monitor Modern

### Struktur Navigasi (`activity_main2.xml` + `MainActivity.java`)
- **Bottom Navigation Bar (3 Segmen)** (`bottom_navigation_dashboard.xml`):
  1. `Info` (TabLayout + `SafeViewPager` dengan **8 tab**: `Dashboard`, `Hardware`, `System`, `Battery`, `Network`, `Apps`, `Camera`, `Sensors`)
  2. `Monitors` (`MonitorActivity.java` — floating monitor overlay: CPU, GPU, FPS, Battery, Current, Temp, Load, RAM, Network, Signal)
  3. `Benchmarks` (`BenchmarkSuiteActivity.java` — home, running, results, history, compare, rankings, stress)
- **Sub-Aktivitas & Alat Tambahan**: `SystemGraphsActivity` (grafik real-time CPU, GPU, Memory, Disk, Network, Battery, Thermals, Subsystems), `NetworkMapperActivity`, `TaskManager2Activity` (`Processes` & `Services`), `PermissionsSummaryActivity`, `TemperatureActivity`, dan `ToolsActivity` (Bluetooth, CPU, GPS, USB, WiFi) + hardware `tests/` (Screen, Brightness, MultiTouch, Speakers, Mic, Earpiece, Vibration, Flashlight, Sensors).

### Sistem Segmented Bento Card (`styles.xml`)
DevCheck mengelompokkan kartu berpasangan dengan radius sudut asimetris agar terlihat menyatu rapi namun tetap terpisah:
- `ShapeAppearanceOverlay_card_custom_full`: semua sudut `16.0dp` (kartu tunggal)
- `ShapeAppearanceOverlay_card_custom_header_corners`: atas `16.0dp`, bawah `2.0dp`
- `ShapeAppearanceOverlay_card_custom_topleft_corners` / `topright`: sudut luar atas `16.0dp`, sudut dalam `2.0dp`
- `ShapeAppearanceOverlay_card_custom_bottomleft_corners` / `bottomright`: sudut luar bawah `16.0dp`, sudut dalam `2.0dp`

### Komposisi Dashboard (`dashboard_fragment2.xml`)
- **CPU Frequency Live View** (`dashboard_cpufreqs`) + **Temperature Card** (CPU & System temp + tombol `More`)
- **CPU Load & GPU Freq Card** (`dashboard_loadgpu`)
- **Paired Bento Grid**:
  - `Battery` + `Network` (upload/download live)
  - `Apps` (Total, User, System) + `Display` (GPU, resolusi)
  - `RAM` + `Storage` (masing-masing dengan `CircleProgressView` `48dp`, persentase di tengah ring, used/total di kanan)
- **Quick Action Grid (2×3)**: `Tests`, `Tools`, `Widgets`, `Monitors`, `Benchmarks`, `Battery monitor`
- **System Summary Card**: Logo brand, Model, SoC, versi Android, Uptime, Deep Sleep.

### Token Warna Kunci
- Background aplikasi: `#ededed` (light) / `#1f1f1f` (dark)
- Aksen kategori CPU cluster: `cpu_cluster_little` (`#9e9e9e`), `cpu_cluster_big` (`#42a5f5`), `cpu_cluster_prime` (`#4caf50`), `cpu_cluster_other` (`#b39ddb`)
- Aksen status dashboard: Green (`#4e9b45`), Yellow (`#eab308` / `#f4c534`), Orange (`#f97316` / `#f36d00`), Red (`#ef4444` / `#d73f3c`)
- Tipografi header kartu: `lato_semibold` (`11sp` bold) & angka nilai: `roboto_semibold`.

---

## 3. Device Info HW (`ru.andr7e.deviceinfohw.pro`) — Pola Probing Hardware Mendalam

### Struktur Navigasi (`activity_main.xml` + `activity_main_body.xml` + `activity_main_drawer.xml`)
- **Inisialisasi OpenGL Probe (`MainActivity.java`)**: Sebelum masuk ke `DeviceInfoActivity`, aplikasi menginisialisasi konteks EGL/GLES untuk mendeteksi renderer GPU & kapabilitas GLES secara akurat.
- **Drawer + ViewPager dengan 19 Tab Informasi Hardware**:
  - Inti: `General`, `SoC`, `System`, `Screen`, `Memory`, `Camera`, `Battery`, `Thermal`, `Sensors`, `Applications`
  - Lanjutan / Low-level: `Mounts`, `Partitions`, `Drivers`, `Project`, `PMIC`, `Net`, `Input`, `Codecs`, `USB`
- **Diagnostik & Tes Interaktif**:
  - `CPU Monitor` & `CPU operating time`
  - `Screen Test` (`LcdColorTestActivity`, `LcdTypeColorTestActivity`, `MultiTouchActivity`, `TouchDrawingActivity`, `TouchSpeedActivity`, `TouchSquareActivity`)
  - `Audio Test`, `SensorInfoActivity` (Accelerometer, Gyroscope, Light, Magnetometer, Pressure, Proximity)
  - `Info Center`, `Engineering menu`, `Test for fake text`.

### Token Visual Kunci
- Tema light: `colorPrimary` `#01946f`, `colorBackground1` `#e9e9e9`, `colorBackground2` `#ffffff`, `colorText` `#0f0f0f`
- Tema OLED/Black: `black_colorBackground` `#000000`, `black_colorBackground1` `#191919`, `black_colorBackground2` `#292929`, `black_colorPrimary` `#22b18e`, `black_colorText` `#f0f0f0`.

---

## 🎯 Peta Adopsi ke `LynxCompanion` (Jetpack Compose)

| Target Fitur Lynx | Referensi Utama | Bagian yang Diadopsi |
| :--- | :--- | :--- |
| **Simple Mode (`Lynx Lite View`)** | Franco Kernel Manager | Struktur dashboard 5-kartu ringkas, navigasi datar anti-overwhelm, dan penyederhanaan halaman tuning di atas `ViewModel` yang sama. |
| **Halaman Informasi Perangkat (Read-Only)** | DevCheck + Device Info HW | UI kartu & tab modern ala DevCheck (termasuk *segmented Bento corners* `16dp`/`2dp` & ring progress) dipadukan kedalaman tab hardware ala Device Info HW (`SoC`, `Screen`, `Memory/Partitions`, `Drivers`, `PMIC`, `Thermal`, `Input`, `Codecs`, `USB`). |
