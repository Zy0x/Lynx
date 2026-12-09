# 📐 Screen Architecture 39: Device Info Hub (DevCheck × Device Info HW Unified)
> **Scope**: Tab Navbar Ke-5 (`Device Info`) — Pusat Informasi Perangkat Read-Only Penuh, Anti-Truncate, dengan Interactive Drill-Down Sheets  
> **Target Package**: `com.noir.lynx.feature.deviceinfo` (`LynxCompanion`)  
> **Referensi Utama**: `DevCheck v6.69` (Bento UI, OpenGL/Vulkan Analysis, Camera/Sensors) × `Device Info HW v5.27.1` (Probing Kernel/Sysfs, Panel LCM, DRAM, UFS/eMMC, PMIC, Partitions, Mounts, Drivers, Codecs, USB)  
> **Status**: `[📋 DESIGN BLUEPRINT — FULL DEPTH / ANTI-TRUNCATE]`

---

## 🎯 1. Prinsip Utama: Lengkap Penuh, Anti-Truncate, & 0% Redundansi Dashboard

1. **Langsung Mendalam (Tanpa Mode Penyembunyian `Umum vs Mendalam`)**:
   - Seluruh data gabungan **DevCheck** dan **Device Info HW** langsung tersedia tanpa gerbang filter yang menyembunyikan informasi teknis.
   - Kerapian dijaga melalui **pengelompokan kartu `LynxCard` / `Segmented Bento`** serta **Interactive Drill-Down Sheets** untuk daftar panjang (seperti *GPU Extensions*, *CPU/GPU Step Clocks*, *Partitions*, *Mounts*, *Codecs*, `getprop`, dan *Drivers*).
2. **Kebijakan Keras Anti-Truncate**:
   - **Dilarang keras memotong nilai spesifikasi** (`maxLines = 1` + `TextOverflow.Ellipsis`) pada baris data teknis (`Build.FINGERPRINT`, `Linux /proc/version`, string driver panel, MIME codec, mount flags, nama ekstensi OpenGL/Vulkan).
   - Baris dengan nilai panjang otomatis menggunakan **layout bertumpuk (Stacked Key-Value)** atau **`softWrap = true`** multi-baris monospace yang tetap terbaca penuh, lengkap dengan **1-Tap Copy**.
3. **Semua Daftar & Step Teknis Bisa Diklik untuk Detail Penuh**:
   - Mengetuk baris atau badge interaktif (`▶ Buka Detail`) langsung membuka **Full Detail Bottom Sheet / Sub-view** yang dapat di-scroll dan dicari (misal: semua ekstensi GL/Vulkan, semua step MHz & `time_in_state` CPU/GPU, seluruh tabel partisi/mount, seluruh properti `CameraCharacteristics`, atau seluruh node `/sys/class/power_supply/*`).
4. **Pemisahan Tegas dengan `Dashboard` (`Tab 0`) — Zero Redundancy**:
   - **Dashboard (`Tab 0`)** tetap fokus sebagai **Live Cockpit & Quick Actions** (`Quick Profile`, `Charging Mode`, `Clean RAM`, `Flush ZRAM`, `Live CPU/GPU Gauge`, `Live Thermal`).
   - **Device Info (`Tab 2` Navbar)** fokus sebagai **Hardware Passport & Deep Inspector (100% Read-Only)** — membedah identitas silikon, arsitektur, kapabilitas grafis, memori/flash, driver kernel, partisi, kodek, kamera, sensor, dan konektivitas tanpa mengulang kontrol atau kartu live Dashboard.

---

## 🧭 2. Integrasi Navbar 5-Tab (`LynxBottomNavigationDock.kt`)

Menambah opsi **`Device Info`** pada `LynxBottomNavigationDock`:

```text
[ ⚡ Dashboard (0) ]  [ 🎛️ Tuning (1) ]  [ 📱 Device Info (2) ]  [ 🛠️ Tools (3) ]  [ ⚙️ Settings (4) ]
```

- Mengikuti mekanisme *expanding pill* `LynxBottomNavigationDock`: **hanya tab aktif** yang menampilkan label teks; 4 tab lainnya tampil sebagai tombol ikon `48.dp` (`10.dp` padding horizontal, `4.dp` gap) sehingga seluruh 5 item tetap muat bersih di layar `360dp`–`412dp` tanpa scroll dock.
- Shortcut tambahan: mengetuk **Chip SoC** di `DashboardHeaderCard` (`Tab 0`) langsung mengarahkan ke tab `Device Info`.
- `MainDashboard.kt`: memperbarui `BackHandler` top-level menjadi `uiState.currentTab in 1..4` (serta menutup detail sheet sebelum keluar tab).

---

## 🎨 3. Bar Kontrol Atas & Komponen Standar (`LynxThemeTokens` + `LynxCard`)

### Bar Kontrol Atas `DeviceInfoHubScreen` (M3 TopAppBar Tenang)
- **Single-Line TopAppBar (`56.dp`)**: Judul `Device Info` + 3 tombol ikon tonal bersih (*Search*, *Privacy Shield*, *Export*). Bilah pencarian penuh (`rounded-full`) hanya mengembang saat ikon *Search* diketuk agar area pandang awal tetap lega.
- **M3 Secondary Scrollable Tabs**: Strip tab dengan indikator garis bawah tipis (`3.dp`), tanpa kotak ganda atau border berat.
- **Privacy Shield**: 1-klik menyensor `SSID`, `BSSID`, `IP`, `MAC`, `Serial`, dan `Carrier ID` sebelum screenshot atau ekspor (`Markdown` / `JSON`).

### Pola Komponen Compose (Material 3 Expressive Tonal Segmented List)
- **Zero Border Soup (Tonal Hierarchy)**: Menggunakan kontainer grup `surfaceContainer` di atas latar `surface` dengan celah `2.dp` antar-baris (`20.dp` sudut luar grup, `6.dp` sudut dalam), menggantikan kotak-di-dalam-kotak dan garis border keras.
- **Label-over-Value Konsisten (`AntiTruncateSpecRow`)**: Setiap baris memakai ritme vertikal seragam — label tenang (`12.sp`, `onSurfaceVariant`) di atas dan nilai penuh (`14.sp`, `onSurface`, `softWrap = true`) di bawah — sehingga teks pendek maupun panjang terbaca rapi tanpa terpotong `...` dan tanpa pola zig-zag yang melelahkan mata.
- **Ikon Vektor Monokrom / Tonal**: Menggunakan ikon Material vector bersih (`20.dp`), bebas dari emoji atau badge kotak warna-warni yang bersaing di setiap baris.
- **`DrillDownActionRow`**: Baris M3 standar (`minHeight = 56.dp`) dengan jumlah ringkas dan chevron (`›`) yang membuka `ModalBottomSheet` bertipe tonal (`28.dp` top radius) lengkap dengan bilah pencarian internal.

---

## 🗂️ 4. Spesifikasi 7 Tab & Seluruh Drill-Down Detail

### Tab 1: `Identitas` (Paspor Hardware & Indeks Lengkap)
*(Menggantikan overview live agar tidak menduplikasi Dashboard)*
- **Identitas Perangkat & Anti-Spoof**:
  - Brand, Manufacturer, Model, Device Codename, Board, Hardware (`ro.hardware`), Build Fingerprint lengkap (anti-truncate).
  - **SoC Ground Truth vs Reported**: `/sys/firmware/devicetree/base/compatible`, `/proc/device-tree/model`, `/sys/devices/soc0/*` dibandingkan dengan `ro.soc.manufacturer` & `ro.board.platform` — menampilkan peringatan merah bila terdeteksi SoC Spoofer.
  - Lingkungan Root (`KernelSU` / `APatch` / `Magisk` + Modul Lynx), SELinux Mode, Active Slot (`_a`/`_b`), Verified Boot State.
- **Peta Hardware Segmented Bento (Ketuk untuk Lompat ke Tab Detail)**:
  - `SoC & GPU` · `Memori & Flash` · `Layar & Touch IC` · `Baterai & PMIC` · `Kamera & Sensor` · `Sistem & Driver`

---

### Tab 2: `SoC & GPU` (Silikon, Step Clocks, OpenGL ES, Vulkan & PMIC)
1. **Identifikasi SoC & CPU Arsitektur**:
   - Nama SoC, Implementer + Part (`MIDR_EL1` decode ke `Cortex-A55/A76/X*` / `Kryo`), Process Node (jika terpetakan), ABI (`arm64-v8a`, `armeabi-v7a`), seluruh CPU ISA Features (`/proc/cpuinfo` `Features`: `fp`, `asimd`, `aes`, `pmull`, `sha1`, `sha2`, `crc32`, `sve`, dll. ditampilkan penuh tanpa terpotong).
   - **Cache Hierarchy**: L1 Instruction, L1 Data, L2, L3 Shared dari `/sys/devices/system/cpu/cpu*/cache/index*`.
2. **CPU Step Clocks & `time_in_state` (Klik Per Cluster → Sheet Lengkap)**:
   - Setiap cluster menampilkan min–max MHz, jumlah step (`scaling_available_frequencies`), governor, serta `cpufreq/affected_cpus`.
   - **Drill-Down Sheet per Cluster**:
     - Daftar **seluruh step frekuensi (MHz)** secara vertikal lengkap (jika kernel mengekspos `opp_table` / voltase mV, ikut ditampilkan).
     - Tabel **`time_in_state`**: waktu (jam:menit:detik) dan persentase di setiap frekuensi + `Deep Sleep`.
3. **GPU Step Clocks, OpenGL ES & Vulkan Analysis (Klik → Sheet Lengkap)**:
   - **GPU Hardware**: Renderer, Vendor, Driver Platform (`Adreno KGSL` / `Mali GED` / `PowerVR`), frekuensi min–max & jumlah OPP steps.
   - **Drill-Down: GPU Step Clocks (OPP Table)**: Membaca `/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies` + `pwrlevel` atau `/proc/gpufreq/gpufreq_opp_dump` / `/proc/gpufreqv2/*` (Frekuensi MHz, Powerlevel, Voltase jika tersedia).
   - **Drill-Down: OpenGL ES & EGL Detail (ala DevCheck `OpenGLInfoActivity`)**:
     - `GL_VERSION`, `GL_SHADING_LANGUAGE_VERSION`, `GL_VENDOR`, `GL_RENDERER`, `EGL_VERSION`, `EGL_VENDOR`.
     - Limits: `GL_MAX_TEXTURE_SIZE`, `MAX_VIEWPORT_DIMS`, `MAX_VERTEX_ATTRIBS`, `MAX_COMBINED_TEXTURE_IMAGE_UNITS`, `ALIASED_LINE_WIDTH_RANGE`, `NUM_COMPRESSED_TEXTURE_FORMATS`.
     - **Semua Ekstensi OpenGL ES & EGL**: tombol `Lihat Semua Ekstensi (N)` → membuka sheet dengan search bar dan daftar penuh 1 ekstensi per baris.
   - **Drill-Down: Vulkan Analysis (ala DevCheck `VulkanInfoActivity`)**:
     - API Version, Driver Version, Device Name, Device Type, Vendor ID / Device ID, dEQP Level.
     - **Instance Extensions (N)**, **Device Extensions (N)**, **Physical Device Features & Limits**, dan **Queue Families** — masing-masing dapat dibuka penuh dalam sheet yang bisa dicari.
4. **PMIC & Voltage Regulators (Klik → Sheet Lengkap)**:
   - Nama IC PMIC terdeteksi + tombol membuka daftar seluruh `/sys/class/regulator/regulator.*/name`, `state`, `microvolts`.

---

### Tab 3: `Memori & Storage` (DRAM, ZRAM, UFS/eMMC, Partitions & Mounts)
1. **DRAM & `/proc/meminfo` Lengkap**:
   - Total Fisik vs Usable, Tipe & Channel (`LPDDR4X`/`LPDDR5`/`LPDDR5X`, `ch_cnt`, density/vendor dari `/proc/device-tree/dram*`, `/proc/ddr_info`, `/proc/AllHWList/draminfo`, `/proc/devinfo/ddr_type`).
   - **Drill-Down: Full `/proc/meminfo`**: `MemTotal`, `MemFree`, `MemAvailable`, `Buffers`, `Cached`, `SwapCached`, `Active`, `Inactive`, `Shmem`, `Slab`, `SReclaimable`, `SUnreclaim`, `KernelStack`, `PageTables`, `VmTotal`.
   - **ZRAM Detail (`/sys/block/zram0/mm_stat`)**: Disksize, `orig_data_size`, `compr_data_size`, rasio kompresi aktual, `mem_used_total`, `comp_algorithm`, `max_comp_streams`, `vm.swappiness`.
2. **Penyimpanan Flash (UFS / eMMC) & Health**:
   - Interface (`/proc/bootdevice/type`), Vendor & Model IC (`/sys/block/sda/device/model`, `vendor`, `rev` atau `mmcblk0/device/name`, `manfid`, `oemid`), Serial/CID (terproteksi Privacy Shield), I/O Scheduler & `read_ahead_kb`.
   - **Health / EOL Descriptors**: `bDeviceLifeTimeEstA/B`, `bPreEOLInfo` (UFS) atau `life_time`, `pre_eol_info` (eMMC).
3. **Partitions & Mounts Explorer (Klik → Tabel Penuh Searchable)**:
   - **Partisi (`/proc/partitions` + `/dev/block/by-name/*` + `/proc/dumchar_info`)**: Nama partisi, block node, ukuran MB/GB, slot A/B.
   - **Mounts (`/proc/mounts`)**: Mount point, block source, filesystem (`erofs`, `ext4`, `f2fs`, `vfat`, `tmpfs`), dan seluruh mount options lengkap (anti-truncate, toggle filter *Physical Only* vs *All Mounts*).

---

### Tab 4: `Layar, Sentuh & Media` (Panel LCM, Input, DRM & Codecs)
1. **Display Hardware & Panel Driver IC**:
   - Resolusi fisik (px) & logis (dp), Aspect Ratio, Diagonal (inch), `xdpi`/`ydpi` & Density Bucket.
   - **Panel Vendor & Driver IC**: `/proc/AllHWList/LCM`, `/proc/driver/lcm_info`, `/sys/android_lcd/lcd_name`, `/sys/class/drm/*/edid`, `/proc/cmdline`.
   - **Display Modes (Klik → Daftar Mode Fisik)**: Semua `Display.Mode` (`WxH @ Hz`), Wide Color Gamut (`DCI-P3`, `sRGB`), HDR Capabilities (`HDR10`, `HDR10+`, `Dolby Vision`, `HLG`), Luminance Min/Max (nits).
2. **Touchscreen & Input Devices (`/proc/bus/input/devices`)**:
   - Touch Controller IC (`/proc/driver/tp_info`, `/proc/tp_info`, `/proc/hw_info/tp_info`), Max Pointers.
   - **Drill-Down: Semua Input Devices**: Nama, Vendor/Product ID, Bus Type, Capabilities (`ABS_MT`, `KEY`, `REL`, `SW`).
3. **DRM Security & Media Codecs Explorer**:
   - **Widevine CDM & ClearKey (`MediaDrm`)**: Vendor, Version, Security Level (`L1`/`L3`), Algorithms, Max HDCP Level, Current HDCP Level, System ID.
   - **MediaCodecList (Klik Tiap Codec → Detail Penuh)**: Filter `Semua` / `Hardware` / `Decoder` / `Encoder`. Mengetuk salah satu codec membuka MIME type, Hardware/Software flag, Profile & Level didukung, Max Resolution, Bitrate Range, Frame Rate Range, dan Color Formats.

---

### Tab 5: `Baterai & Daya` (Sel, Kesehatan & Power Supply Raw Nodes)
1. **Spesifikasi & Kesehatan Sel**:
   - Design Capacity (`charge_full_design`), Actual Full Capacity (`charge_full`), Estimasi Health %, Cycle Count (`cycle_count`), Chemistry (`Li-poly` / `Li-ion`), Status & Health String.
   - Tegangan Min/Max Sel, Internal Resistance (jika tersedia), Gauge / Charger IC terdeteksi.
2. **Power Supply Subsystem Explorer (Klik Tiap Node → Semua Atribut Sysfs)**:
   - Memindai semua direktori di `/sys/class/power_supply/*` (`battery`, `usb`, `bms`, `main`, `dc`, `wireless`, `parallel`).
   - Mengetuk node langsung menampilkan **seluruh file atribut terbaca** di node tersebut (`type`, `online`, `voltage_max`, `current_max`, `input_current_limit`, `pd_active`, `temp`, `capacity`, `status`, dll.) tanpa pemotongan!

---

### Tab 6: `Sistem, Kernel, Drivers & USB`
1. **Android OS, Build, Treble & Security**:
   - Android Version, Codename, SDK/API Level, Build ID, Build Fingerprint (multi-line penuh), Security Patch, Build Date, Baseband/Radio, Bootloader, Active Slot (`_a`/`_b`), Dynamic Partitions, Project Treble & VNDK, Seamless Updates, Encryption (`FBE`), Play Services & WebView Version.
2. **Kernel, Runtime & Root**:
   - `/proc/version` penuh (Compiler Clang/GCC, build host/date), `uname -s -r -m`, Java VM (ART), SELinux (`Enforcing`/`Permissive`), Verified Boot State, Root Manager (`KernelSU`/`APatch`/`Magisk`) + status Lynx Module.
3. **Hardware Drivers, USB & `getprop` (Klik → Explorer Penuh Searchable)**:
   - **I2C / Platform Drivers**: Daftar `/sys/bus/i2c/devices/*/name` & `/sys/bus/i2c/drivers/`, Fingerprint IC (`/proc/fp_id`), NFC IC.
   - **USB Host & Devices (`UsbManager` + `/sys/class/android_usb/` + `/dev/bus/usb/`)**: OTG support, active USB gadget functions, detail device tersambung (VID, PID, Class, Endpoints).
   - **Kernel Modules (`/proc/modules`)** (jika kernel modular).
   - **Full `getprop` Explorer**: Seluruh properti sistem dengan search bar & filter grup (`ro.*`, `persist.*`, `vendor.*`, `sys.*`), tetap patuh pada Privacy Shield.

---

### Tab 7: `Kamera, Sensor & Konektivitas`
Menggunakan 3 sub-tab rapi (`Kamera` | `Sensor & Termal` | `Jaringan & BT`):

1. **Kamera (`Camera2` + Kernel Module Probe — Klik Tiap Lensa → Dump Penuh)**:
   - Ringkasan per kamera (`Camera ID 0, 1, 2...`): Arah (`Back`/`Front`), Megapiksel, Aperture, Focal Length, **Sensor Hardware IC** (`IMX`/`S5K`/`OV`/`GC` dari `/proc/driver/CameraModule*`, `persist.vendor.camera.*`), Hardware Support Level.
   - **Drill-Down Sheet per Kamera**: Sensor Physical Size (`mm`), Pixel Array, Pixel Size (`µm`), Crop Factor, OIS/EIS, RAW/DNG, ISO Range, Exposure Time Range, **Semua Supported Output Resolutions & FPS Ranges**, AE/AF/AWB Modes, Color Filter Arrangement.
2. **Sensor MEMS & Thermal Zones**:
   - Daftar lengkap `SensorManager` (Nama, Vendor, Tipe, Daya mA, Resolusi, Max Range, Min/Max Delay, FIFO Max Event, Wake-Up Sensor).
   - Mengetuk sensor membuka **Live Value Inspector** (X/Y/Z, Lux, hPa, Proximity, Step) dengan grafik mini real-time on-demand.
   - Daftar seluruh **Thermal Zones** (`/sys/class/thermal/thermal_zone*` + `/proc/mtktz/*`) beserta tipe mentah & klasifikasi `ThermalZoneClassifier`.
3. **Konektivitas (`Wi-Fi`, `Seluler`, `Bluetooth`, `GNSS`, `NFC`)**:
   - **Wi-Fi**: SSID/BSSID/MAC/IP/Gateway/DNS (terproteksi Privacy Shield), Wi-Fi Standard (4/5/6/6E/7), Frekuensi & Channel, Link Speed Tx/Rx, RSSI, Security Type, WLAN Chipset (`/proc/device-tree/wireless-wlan/wifi_chip_type`, `persist.vendor.connsys.chipid`), Wi-Fi Direct / RTT / Aware support.
   - **Seluler**: Operator, MCC/MNC, Tipe Jaringan (`5G NR`/`LTE`/`HSPA+`), Dual-SIM / eSIM, Band / Signal (dBm, ASU, RSRP/RSRQ).
   - **Bluetooth & GNSS**: Versi BT, LE/2M PHY/Coded PHY/LE Audio, Supported Audio Codecs (`SBC`, `AAC`, `aptX`, `aptX HD`, `LDAC`, `LHDC`), dan konstelasi GNSS (`GPS`, `GLONASS`, `Galileo`, `BeiDou`, `QZSS`, `NavIC`).

---

## ⚙️ 5. Arsitektur Data & Performa (`LynxCompanion`)

- **Batch Root Probe (`libsu`) + Lazy Per-Tab Caching**: Pembacaan `/sys` & `/proc` dieksekusi sekali per tab saat pertama dibuka menggunakan batch shell di `Dispatchers.IO`, disimpan di `StateFlow` cache, dan bisa di-refresh manual.
- **Zero-Truncate UI Contract**: Seluruh composable `SpecKeyValueRow` wajib memakai `softWrap = true` dan berpindah otomatis ke layout vertikal saat nilai panjang sehingga tidak ada satu pun karakter teknis yang terpotong `...`.
