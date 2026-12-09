# 📐 Screen Architecture 39: Device Info Hub (DevCheck × Device Info HW Unified)
> **Scope**: Pusat Informasi Perangkat Read-Only Terpadu (Hardware Deep-Probing + Live Telemetry + Clean Progressive UI)  
> **Target Package**: `com.noir.lynx.feature.deviceinfo` (akan diimplementasikan di `LynxCompanion`)  
> **Referensi Utama**: `DevCheck v6.69` (UI/UX, Bento Segmented Cards, Live Summary) × `Device Info HW v5.27.1` (Probing Kernel/Sysfs, Panel, DRAM, UFS/eMMC, PMIC, Partitions, Codecs, Drivers)  
> **Status**: `[📋 DESIGN BLUEPRINT — SIAP IMPLEMENTASI]`

---

## 🎯 1. Visi, Prinsip Desain & Batas Domain

Tujuan **Device Info Hub** adalah menghadirkan satu halaman informasi perangkat yang **sangat luas, mendalam, dan akurat** setara gabungan **DevCheck** dan **Device Info HW**, namun tetap **nyaman dilihat, terstruktur, dan tidak membingungkan pengguna biasa**.

### 5 Pilar UX Anti-Overwhelm
1. **Progressive Disclosure (Ringkas di Atas, Mendalam Saat Diminta)**:
   - Setiap kartu menampilkan **3–5 metrik inti** yang paling sering dicari (*glanceable*).
   - Detail teknis tingkat lanjut (alamat sysfs, tabel lengkap, partisi, register/properti mentah) berada di **accordion yang dapat dibuka**, **modal detail**, atau **Mode Kedalaman `Pro / Teknis`**.
2. **Dual Depth Filter (`Umum` vs `Mendalam`)**:
   - Chip pemilih di bar atas memungkinkan pengguna awam melihat hanya informasi esensial yang rapi, sementara pengguna *power-user* / pengembang kernel dapat menyalakan mode **`Mendalam (Teknis)`** untuk membuka node `/sys`, `/proc`, partisi, mount, PMIC, I2C drivers, dan kodek mentah.
3. **Global Search & Tap-to-Copy**:
   - Bilah pencarian instan di header Device Info memfilter seluruh kategori sekaligus (misal ketik `"UFS"`, `"Widevine"`, `"IMX"`, `"LPDDR"`, `"SELinux"`, `"LCM"`, `"BSSID"`).
   - Setiap baris key-value mendukung ketuk/tahan untuk **Salin Nilai** dengan umpan balik haptic halus.
4. **Privacy Shield (Sensor Screenshot 1-Klik)**:
   - Sakelar cepat di header untuk menyembunyikan informasi sensitif (`SSID`, `BSSID`, `IP`, `MAC`, `Serial/Hardware ID`, `Carrier ID`) sebelum pengguna mengambil screenshot atau mengekspor laporan.
5. **100% Read-Only (Single Source of Truth Boundary)**:
   - Sesuai tata kelola domain `AGENTS.md`, halaman ini **murni inspeksi & diagnostik**. Tidak boleh ada tombol pengubah clock, governor, atau sysfs kernel di dalam Device Info Hub (untuk tuning tetap diarahkan ke Tab 1 *Tuning*).

---

## 🧭 2. Titik Masuk & Navigasi (Tanpa Mengubah 4-Tab Dock Utama)

Dock utama `LynxBottomNavigationDock` tetap bersih dengan 4 tab (`Dashboard`, `Tuning`, `Tools`, `Settings`). **Device Info Hub** diakses melalui **2 pintu masuk alami**:

1. **Tools Hub (`Tab 2` → `ToolsCategory.DEVICE_INFO`)**:
   - Masuk sebagai kategori baru di `ToolsCategory` (*"Informasi Perangkat & Hardware"*) dengan ikon perangkat/chip dan aksen Cyan/Teal.
2. **Shortcut Langsung dari Header Dashboard (`Tab 0`)**:
   - Mengetuk **Chip SoC / Kartu Identitas Perangkat** pada `DashboardHeaderItem` membuka langsung Device Info Hub (mendukung navigasi mendalam ke tab `Compute/SoC`).

```text
                       ┌────────────────────────────────────┐
                       │       DeviceInfoHubScreen          │
                       │  [Search] [Umum|Mendalam] [Shield] │
                       │             [Export]               │
                       └─────────────────┬──────────────────┘
                                         │
       ┌───────────┬──────────┬──────────┼──────────┬──────────┬──────────┐
       ▼           ▼          ▼          ▼          ▼          ▼          ▼
  [Ringkasan] [SoC & GPU] [Layar &   [Memori &  [Baterai] [Sistem &  [Kamera,
                           Media]     Storage]             Kernel]    Sensor &
                                                                      Koneksi]
```

> **Catatan Ergonomi**: 7 tab horizontal (`LynxSegmentedTabRow` / scrollable pill tabs) menjaga lebar tab nyaman disentuh (tinggi minimal `48.dp`) di layar 20:9 / 21:9 tanpa membuat daftar drawer yang panjang seperti 19 tab terpisah. Sub-topik lanjutan dari Device Info HW (seperti `Partitions`, `Mounts`, `Drivers`, `PMIC`, `Codecs`, `USB`, `Input`) ditempatkan di dalam 7 tab tematik tersebut sebagai blok kartu modular yang rapi.

---

## 🎨 3. Sistem Visual & Komponen UI (Material 3 Lynx × DevCheck Bento)

Menggunakan token tema `LynxThemeTokens.kt` (`surfaceContainerLow`, `surfaceContainer`, `outlineVariant`, `LynxSemanticColors`) tanpa warna hardcoded yang bertabrakan dengan 8 palet tema Lynx:

### 3.1 Segmented Bento Card Radius (Adopsi Pola DevCheck)
Untuk pasangan kartu yang sejajar (2 kolom) atau grup kartu berurutan, gunakan sudut asimetris agar tampilan terasa terikat rapi dan modern:
- **Kartu Tunggal**: `RoundedCornerShape(16.dp)`
- **Pasangan Kiri / Kanan** (`SegmentedBentoPair`):
  - Kiri: `RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 4.dp, bottomEnd = 4.dp)`
  - Kanan: `RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp)`
- **Header + Body Bertumpuk**:
  - Atas: `topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp`
  - Bawah: `topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp`

### 3.2 Komponen Reusable Standar
| Komponen | Fungsi & Aturan Tampilan |
| :--- | :--- |
| `DeviceHeroBannerCard` | Menampilkan Brand/OEM, Nama Komersial + Codename, Badge SoC terverifikasi, dan Badge Anti-Spoof jika ada ketidaksesuaian `getprop`. |
| `CircularMetricRing` | Ring progress `48.dp`–`56.dp` (terinspirasi `CircleProgressView` DevCheck) untuk RAM, Storage, dan Baterai dengan persentase di tengah dan detail `Used / Total` di sisi kanan. |
| `InfoKeyValueRow` | Baris standar label kiri (`onSurfaceVariant`) + nilai kanan monospace/semibold (`onSurface`), mendukung badge sumber (`API` / `SYSFS` / `DTB`), dan *tap-to-copy*. |
| `ExpandableSpecSection` | Accordion halus (animasi 200ms) untuk menyembunyikan tabel teknis panjang hingga diketuk pengguna. |
| `SourceConfidencePill` | Indikator kecil transparan jika sebuah nilai berasal dari kernel/root (`KERNEL`), API Android (`API`), atau terdeteksi dipalsukan spoofer (`SPOOFED`). |

---

## 🗂️ 4. Spesifikasi Lengkap 7 Tab & Pemetaan Probing Hardware

Setiap baris data dilengkapi **Fallback Berjenjang**: jika sebuah node sysfs tidak ada di OEM tertentu (atau aplikasi berjalan tanpa root), baris otomatis jatuh ke Android API standar atau **disembunyikan secara bersih** (dilarang menampilkan deretan `"Unknown"` / `"N/A"`).

### Tab 1: Ringkasan (`Overview`)
Terinspirasi langsung oleh **DevCheck Dashboard**:
1. **Device Identity Hero**: Brand, Model, Codename (`ro.product.device`), Marketing Chipset, Status Root (`KernelSU` / `APatch` / `Magisk` / `Non-Root`) & Lynx Engine Status.
2. **Live Compute Card**:
   - Mini bar frekuensi CPU real-time per-cluster (`Little`, `Big`, `Prime`) dengan pewarnaan semantik cluster.
   - GPU Clock (MHz) + Load (%) + Suhu SoC/Baterai dalam satu baris ringkas.
3. **Segmented Pair — RAM & Storage**:
   - Kiri: `CircularMetricRing` RAM (`Used / Total GB`, tipe `LPDDR*`, zRAM aktif).
   - Kanan: `CircularMetricRing` Internal Storage (`Used / Total GB`, badge `UFS` / `eMMC`).
4. **Segmented Pair — Battery & Network**:
   - Kiri: Level %, Suhu °C, Arus mA / Watt, Status Charging.
   - Kanan: Wi-Fi SSID/Band/Link Speed (Mbps) atau Tipe Seluler (`5G NR` / `LTE`) + Signal dBm.
5. **System Quick Strip**: Android Version + API Level, Security Patch, Kernel (`Linux X.Y.Z`), Uptime vs Deep Sleep (%).

---

### Tab 2: SoC, CPU, GPU & PMIC (`Compute`)
Menggabungkan **DevCheck Hardware** + **Device Info HW SoC & PMIC**:
1. **Identifikasi SoC & Anti-Spoof**:
   - **Hardware Ground Truth**: `/sys/firmware/devicetree/base/compatible`, `/proc/device-tree/model`, `/sys/devices/soc0/*` (Qualcomm `soc_id`, `revision`, `machine`).
   - **Spoof Comparison**: Membandingkan `ro.soc.manufacturer` & `ro.board.platform` terhadap ground truth kernel.
   - **ABI & Instruksi**: `Build.SUPPORTED_ABIS`, fitur CPU dari `/proc/cpuinfo` (`asimd`, `aes`, `pmull`, `sha1`, `sha2`, `crc32`, `sve`, `fp16`).
2. **Topologi CPU & Cache**:
   - Deteksi cluster dari `/sys/devices/system/cpu/cpufreq/policy*`: jumlah core per cluster, nama mikroarsitektur (mapping `CPU implementer` + `CPU part` dari `/proc/cpuinfo` → mis. `Cortex-A55`, `Cortex-A78`, `Cortex-X3`), rentang MHz Min–Max, Governor aktif, serta *live frequency*.
   - **Cache Hierarchy** (Mode Mendalam): Membaca `/sys/devices/system/cpu/cpu0/cache/index*` (L1i, L1d, L2, L3 size & line size).
   - **CPU Operating Time** (Expandable): Ringkasan waktu aktif per frekuensi (`time_in_state`) + Deep Sleep ratio.
3. **GPU & Graphics Stack**:
   - **Renderer & Driver**: `GL_RENDERER`, `GL_VENDOR`, `GL_VERSION` (via offscreen EGL probe sekali per sesi, terinspirasi `MainActivity` Device Info HW), serta daftar ekstensi OpenGL ES.
   - **Vulkan Info**: `PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL`, `FEATURE_VULKAN_HARDWARE_VERSION`, `FEATURE_VULKAN_DEQP_LEVEL`.
   - **GPU Clock & Topology**: Adreno (`/sys/class/kgsl/kgsl-3d0/*`), Mali/MediaTek (`/proc/gpufreq*/`, `/sys/module/ged/*`, `/sys/class/misc/mali0/*`), jumlah OPP steps.
4. **PMIC & Regulator (Mode Mendalam — dari Device Info HW)**:
   - Pembacaan nama IC PMIC & regulator rail dari `/sys/class/regulator/regulator.*/name`, `/proc/device-tree/`, dan PMIC chip properties.

---

### Tab 3: Layar, Sentuh, Input & Media (`Display & Media`)
Menggabungkan **Device Info HW Screen / Input / Codecs** + **DevCheck Display**:
1. **Spesifikasi Layar & Panel Hardware**:
   - Resolusi (px & dp), Density (`dpi` + bucket `xxhdpi`/`xxxhdpi`), Ukuran Diagonal (inch, dihitung dari `xdpi`/`ydpi`), Refresh Rate aktif & semua mode fisik (`Display.getSupportedModes()`), HDR (`HDR10`, `HDR10+`, `Dolby Vision`, `HLG`), Wide Color Gamut.
   - **Panel LCD/OLED & Driver IC (Root/Sysfs Probe — dari Device Info HW)**:
     - Membaca `/proc/AllHWList/LCM`, `/proc/driver/lcm_info`, `/sys/android_lcd/lcd_name`, `/sys/class/drm/*/edid`, `/proc/cmdline` (`mdss_dsi_*` / `dsi_panel` / `lcm_name`), atau `persist.vivo.phone.panel_type`.
2. **Touchscreen & Perangkat Input (`Input` dari Device Info HW)**:
   - **Touch Controller IC**: Probe dari `/proc/driver/tp_info`, `/proc/driver/tpd_info`, `/proc/tp_info`, `/proc/hw_info/tp_info`, `/proc/AEON_TPD`.
   - **Input Devices (`InputDevice.getDeviceIds()` + `/proc/bus/input/devices`)**: Touchscreens (max pointers), Hardware Keys, Gamepads/Controllers, Stylus.
3. **Media Codecs & DRM Security (`Codecs` dari Device Info HW)**:
   - **DRM Info (`MediaDrm`)**: Widevine CDM (Security Level `L1` / `L3`, Vendor, Version, Max HDCP), ClearKey.
   - **Hardware/Software Codecs (`MediaCodecList`)**: Ringkasan dukungan codec modern (`AV1`, `HEVC/H.265`, `H.264`, `VP9`, `VVC`, `Dolby AC3/EAC3`, `Opus`, `FLAC`) dengan filter *Hardware Accelerated Only* + daftar lengkap expandable (resolusi max, bitrate, frame rate).

---

### Tab 4: Memori, Penyimpanan, Partisi & Mounts (`Memory & Storage`)
Menggabungkan **DevCheck Memory/Storage** + **Device Info HW Memory/Partitions/Mounts**:
1. **DRAM & Virtual Memory**:
   - Total RAM fisik vs *Usable* (`/proc/meminfo`: `MemTotal`, `MemAvailable`, `Cached`, `Buffers`, `Slab`, `PageTables`).
   - **Chip & Tipe DRAM (Root/DTB Probe)**: Tipe (`LPDDR4X` / `LPDDR5` / `LPDDR5X`), Jumlah Channel (`ch_cnt`), Vendor/Density dari `/proc/device-tree/dram*`, `/proc/device-tree/memory/ddr_device_type`, `/proc/ddr_info`, `/proc/AllHWList/draminfo`, `/proc/devinfo/ddr_type`.
   - **ZRAM / Swap**: Ukuran disksize, algoritma kompresi aktif (`[lz4]` / `[zstd]`), rasio kompresi real-time dari `/sys/block/zram0/mm_stat`, `vm.swappiness`.
2. **Storage Controller (UFS / eMMC)**:
   - Tipe interface (`/proc/bootdevice/type`, keberadaan `/sys/block/sda` vs `mmcblk0`), Model & Vendor IC (`/sys/block/sda/device/model`, `vendor`, `rev`), Kapasitas blok fisik.
   - **Storage Health & Lifetime (Mode Mendalam)**: Membaca eMMC `life_time` / `pre_eol_info` atau UFS `health_descriptor` (`bDeviceLifeTimeEstA/B`, `bPreEOLInfo`), serta I/O Scheduler aktif (`/sys/block/*/queue/scheduler`) & `read_ahead_kb`.
3. **Partisi & Mount Points (Mode Mendalam / Accordion)**:
   - **Partitions**: Nama partisi logis/fisik (`/dev/block/by-name/*`, `/proc/partitions`, `/proc/dumchar_info`), ukuran, dan slot A/B.
   - **Mounts (`Mount` dari Device Info HW)**: Daftar mount dari `/proc/mounts` (Mount point, Filesystem `erofs`/`ext4`/`f2fs`, Mount flags `ro`/`rw`/`noatime`, filter *Physical Partitions Only* secara default agar tidak penuh bind-mount teknis).

---

### Tab 5: Baterai, Daya & Pengisian (`Battery & Power`)
Menggabungkan **DevCheck Battery** + **Device Info HW Battery**:
1. **Telemetri Baterai Real-Time**:
   - Level (%), Status (Charging/Discharging/Full), Suhu (°C), Tegangan (mV), Arus (mA) dengan polaritas jelas (+ Masuk / − Keluar), Daya Instan (Watt).
   - **Estimasi & Sumber Daya**: Tipe Charger (`USB`, `AC`, `USB-PD`, `PPS`, `Wireless`), `voltage_max` / `current_max`, sisa waktu estimasi.
2. **Kesehatan & Kapasitas**:
   - Design Capacity (`charge_full_design` / `BatteryManager` + `PowerProfile` fallback), Actual Full Capacity (`charge_full`), Estimasi Health (%), Cycle Count (`cycle_count`), Teknologi (`Li-poly` / `Li-ion`).
3. **Power Supply Subsystem Inspector (Mode Mendalam)**:
   - Daftar sub-node di `/sys/class/power_supply/*` (`battery`, `usb`, `bms`, `main`, `dc`, `wireless`) menampilkan atribut mentah secara terorganisir.

---

### Tab 6: Sistem, Kernel, Drivers & Keamanan (`System & Kernel`)
Menggabungkan **DevCheck System** + **Device Info HW System / Drivers / USB / Project**:
1. **Android OS & Build Metadata**:
   - Versi Android, API Level, Build ID, Build Fingerprint, Security Patch, Build Time, Baseband/Modem, Bootloader Version, Active Slot (`ro.boot.slot_suffix`), Dynamic Partitions, Project Treble & VNDK Version, Language & Timezone, Uptime & Deep Sleep.
2. **Kernel, Runtime & Security**:
   - Kernel Version (`uname -r`, full `/proc/version`), Architecture, Compiler Toolchain (Clang/GCC), SELinux Status (`Enforcing` / `Permissive`), Verified Boot State (`green` / `orange`), Java VM (ART), Root Environment (KernelSU / APatch / Magisk version + Lynx module state).
3. **Drivers, Kernel Modules & USB Host (`Drivers` & `USB` dari Device Info HW — Mode Mendalam)**:
   - **I2C / Hardware Drivers**: Ringkasan perangkat terdeteksi pada `/sys/bus/i2c/devices/*/name` dan `/sys/bus/i2c/drivers/` (NFC, Audio PA, Charger IC, Gauge, Fingerprints, Touch).
   - **USB Capabilities & Connected Devices**: Dukungan OTG/USB Host, fungsi USB aktif (`mtp`, `adb`, `rndis`), serta perangkat USB tersambung (`UsbManager` + `/dev/bus/usb/`).
   - **Fingerprint & NFC IC**: Vendor fingerprint (`/proc/fp_id`, `persist.vendor.sys.fp.vendor`) & chip NFC (`/proc/oplus_nfc/chipset`, `persist.vendor.vivo.nfc.chip.type`).
4. **System Properties Explorer (`getprop` — Expandable)**:
   - Pencarian cepat seluruh properti sistem (`ro.*`, `vendor.*`, `persist.*`) dengan *Privacy Shield* otomatis pada field sensitif.

---

### Tab 7: Kamera, Sensor, Termal & Konektivitas (`Sensors, Camera & I/O`)
Menggabungkan **DevCheck Camera/Sensors/Network** + **Device Info HW Camera/Thermal/Sensors/Net**:
*(Menggunakan Sub-Filter Chip di bagian atas tab: `Kamera` | `Sensor & Termal` | `Jaringan & BT` agar masing-masing bagian sangat lega dibaca)*

1. **Sub-Seksi Kamera (`Camera2` + Kernel Module Probe)**:
   - Kartu per lensa (Rear Main, Ultrawide, Telephoto, Macro, Front):
   - **Sensor Hardware IC**: Identifikasi chip sensor (IMX/S5K/OV/GC) dari `/proc/driver/CameraModule*`, `/proc/hw_info/camera_info`, `persist.vendor.camera.sensor*`, `persist.vendor.camera.mi.module*`.
   - **Optik & Kemampuan**: Resolusi (MP & piksel), Aperture (`f/`), Focal Length (`mm`), Sensor Physical Size (`mm`), Pixel Size (`µm`), Hardware Support Level (`LEVEL_3`/`FULL`/`LIMITED`), RAW/DNG, OIS/EIS, Max ISO, Exposure Range, Supported FPS & Video Sizes.
2. **Sub-Seksi Sensor & Termal**:
   - **MEMS Sensors (`SensorManager`)**: Jumlah total sensor + daftar tiap sensor (Nama, Vendor, Tipe, Daya mA, Resolusi, Max Range, Min/Max Delay).
   - **On-Demand Live Sensor Preview**: Nilai X/Y/Z atau Lux/hPa hanya dibaca **ketika user mengetuk kartu sensor tertentu** (menghemat baterai).
   - **Thermal Zones Matrix**: Daftar seluruh `/sys/class/thermal/thermal_zone*` + `/proc/mtktz/*` yang sudah diberi label manusiawi melalui `ThermalZoneClassifier` bawaan Lynx (SoC, CPU, GPU, Battery, Skin, Charger, Modem).
3. **Sub-Seksi Jaringan, Bluetooth & GNSS**:
   - **Wi-Fi**: Status, SSID/BSSID (disensor jika Privacy Shield aktif), Standar Wi-Fi (Wi-Fi 4/5/6/6E/7), Frekuensi & Channel (2.4/5/6 GHz), Link Speed Tx/Rx (Mbps), RSSI (dBm), Chipset WLAN (`/proc/device-tree/wireless-wlan/wifi_chip_type`, `persist.vendor.connsys.chipid`), IPv4/IPv6, Gateway, DNS.
   - **Seluler & Telepon**: Operator, Tipe Jaringan (`5G NR` / `LTE` / `HSPA+`), Dual-SIM / eSIM capability, Signal Strength (dBm / ASU).
   - **Bluetooth & Lokasi**: Versi Bluetooth, LE Audio/5.x flags, dukungan Codec Audio BT (`SBC`, `AAC`, `aptX`, `aptX HD`, `LDAC`, `LHDC`), dan kapabilitas GNSS/GPS.

---

## ⚙️ 5. Arsitektur Teknis, Caching & Eksekusi (`LynxCompanion`)

### 5.1 Struktur Paket Modular
```text
LynxCompanion/app/src/main/java/com/noir/lynx/feature/deviceinfo/
├── model/
│   ├── DeviceInfoModels.kt         # State per tab, SpecRow, ProbeSource, DepthLevel
│   └── CpuPartLookup.kt            # Kamus Implementer+Part -> Nama Cortex / Kryo / Oryon
├── data/
│   ├── DeviceInfoRepository.kt     # Orchestrator, session cache, Privacy redaction, Export JSON/MD
│   ├── probe/
│   │   ├── SocAndComputeProbe.kt   # CPU/GPU/PMIC/Cache/Vulkan/EGL probe
│   │   ├── DisplayAndMediaProbe.kt # Panel LCM, EDID, Input/TP, MediaCodecList, Widevine
│   │   ├── MemoryStorageProbe.kt   # DRAM DTB, ZRAM, UFS/eMMC health, Partitions, Mounts
│   │   ├── BatteryHardwareProbe.kt # power_supply/*, design/actual capacity, cycle count
│   │   ├── SystemDriverProbe.kt    # Build, Kernel, SELinux, Root, I2C drivers, USB, getprop
│   │   └── CameraSensorNetProbe.kt # Camera2 + kernel module, SensorManager, Thermal, Wi-Fi/BT
├── ui/
│   ├── DeviceInfoHubScreen.kt      # TopBar (Search, Depth Filter, Privacy Shield, Export) + Pager
│   ├── DeviceInfoComponents.kt     # SegmentedBentoPair, CircularMetricRing, InfoKeyValueRow
│   └── tabs/
│       ├── OverviewTab.kt
│       ├── ComputeTab.kt
│       ├── DisplayMediaTab.kt
│       ├── MemoryStorageTab.kt
│       ├── BatteryTab.kt
│       ├── SystemKernelTab.kt
│       └── CameraSensorNetTab.kt
```

### 5.2 Kebijakan Performa & Stabilitas (60/120 FPS)
1. **Batch Root Shell Read**: Untuk pembacaan node sysfs/proc (seperti `/proc/cpuinfo`, `/proc/meminfo`, `/proc/partitions`, `/proc/mounts`, `/sys/class/power_supply/*`), jalankan dalam **1 batch script shell via `libsu`** pada `Dispatchers.IO` ketimbang puluhan pemanggilan shell terpisah—menjaga latency pemuatan di bawah **120 ms**.
2. **Lazy Per-Tab + Session Cache**: Data statis (Partisi, Codecs, Camera2, DRAM, Drivers) dipindai **hanya saat tab tersebut pertama kali dibuka**, lalu disimpan di `StateFlow` repositori hingga pengguna menekan tombol **Refresh** manual.
3. **Foreground-Only Live Polling**: Data dinamis (CPU freq, GPU freq, RAM used, Battery mA/°C, Network speed, Thermal) hanya melakukan polling saat `DeviceInfoHubScreen` aktif di layar dan dijeda otomatis saat `onStop()` atau saat pengguna berpindah ke tab statis.
4. **Satu-Kali EGL Probe Aman**: Informasi `GL_RENDERER` / `GL_VENDOR` diambil melalui konteks offscreen `EGL10` ringan sekali saja saat tab `Compute` dibuka (atau dari cache sesi), tanpa memblokir `MainActivity` saat startup aplikasi.

---

## ✅ 6. Tahapan Implementasi yang Disarankan

1. **Fase 1 (Fondasi Data & Probes)**: Implementasi `model/` + `DeviceInfoRepository` + 6 probe terpisah dengan pengujian fallback Non-Root vs Root (`Qualcomm` & `MediaTek`).
2. **Fase 2 (UI Inti & Overview)**: Bangun `DeviceInfoHubScreen`, `TopBar` (Search + Depth Toggle + Privacy Shield), `OverviewTab`, `ComputeTab`, dan `MemoryStorageTab`.
3. **Fase 3 (Media, Baterai & Sistem)**: Implementasi `DisplayMediaTab`, `BatteryTab`, dan `SystemKernelTab` (termasuk Partitions, Mounts, Drivers, DRM, Codecs).
4. **Fase 4 (Kamera, Sensor, Thermal, Koneksi & Export)**: Implementasi `CameraSensorNetTab` + fitur Export JSON/Markdown + integrasi pintu masuk dari `ToolsCategory` dan `DashboardHeaderItem`.
