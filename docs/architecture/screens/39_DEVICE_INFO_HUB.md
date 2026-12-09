# 📐 Screen Architecture 39: Device Info Hub (DevCheck × Device Info HW Unified)
> **Scope**: Tab Navbar Ke-5 (`Device Info`) — Pusat Informasi Perangkat Read-Only Penuh, Anti-Truncate, dengan Interactive Drill-Down Sheets  
> **Target Package**: `com.noir.lynx.feature.deviceinfo` (`LynxCompanion`)  
> **Referensi Utama**: `DevCheck v6.69` (Bento UI, OpenGL/Vulkan Analysis, Camera/Sensors, Network/Apps/Play Integrity) × `Device Info HW v5.27.1` (Probing Kernel/Sysfs, Panel LCM, DRAM, UFS/eMMC, PMIC, Partitions, Mounts, I2C/SPI/IIO/Platform Drivers, Project, Codecs, USB)  
> **Status**: `[📋 DESIGN BLUEPRINT — COMPLETE AUDIT & CALM M3 ATOMIC UI]`

---

## 🎯 1. Prinsip Utama: Lengkap Penuh, Anti-Truncate, Anti-Tumpuk & 0% Redundansi

1. **Langsung Mendalam (Tanpa Gate `Umum vs Mendalam`)**:
   - Seluruh data gabungan **DevCheck** dan **Device Info HW** langsung tersedia tanpa mode penyembunyian.
2. **Aturan Tampilan Anti-Tumpuk (`1 Metric = 1 Clean Row`)**:
   - **Dilarang keras menggabungkan 2–4 fakta berbeda** dengan pemisah titik tengah (`·`) dalam satu kalimat panjang yang terpecah di tengah kata (mis. `60 Hz, 90 Hz · HDR10 · Wide Color DCI-P3`).
   - **Nilai Tunggal Pendek (≤ 22 karakter)**: Tampil horizontal **Label kiri ↔ Nilai kanan** agar cepat dipindai mata.
   - **Nilai Tunggal Panjang** (`Build.FINGERPRINT`, `/proc/version`, `/proc/cmdline`, path sysfs): Tampil vertikal **Label atas → Nilai penuh di bawah** (`softWrap = true`, tanpa `...`).
   - **Himpunan / Daftar Kemampuan** (Refresh Rates, HDR, Color Gamut, ISA CPU, Wi-Fi/BT Features, Camera AF Modes, GNSS Constellations): Tampil sebagai **M3 Tonal Chip Group (`FlowRow`)** dengan `maxLines = 1` per chip sehingga setiap tag utuh dan rapi.
3. **Semua Daftar & Step Teknis Bisa Diklik untuk Detail Penuh**:
   - Mengetuk baris dengan indikator jumlah + chevron (`›`) membuka **Material 3 ModalBottomSheet** (`28.dp` top radius) yang dapat dicari (*searchable*) dan mendukung **1-Tap Copy** di setiap baris.
4. **Pemisahan Tegas dengan `Dashboard` (`Tab 0`) — Zero Redundancy**:
   - **Dashboard (`Tab 0`)** = *Live Cockpit & Quick Actions* (`Quick Profile`, `Charging Mode`, `Clean RAM`, `Flush ZRAM`, `Live CPU/GPU Gauge`, `Live Thermal`).
   - **Device Info (`Tab 2` Navbar)** = *Hardware Passport & Deep Inspector (100% Read-Only)*.

---

## 🧭 2. Integrasi Navbar 5-Tab (`LynxBottomNavigationDock.kt`)

```text
[ ⚡ Dashboard (0) ]  [ 🎛️ Tuning (1) ]  [ 📱 Device Info (2) ]  [ 🛠️ Tools (3) ]  [ ⚙️ Settings (4) ]
```

- Mengikuti mekanisme *expanding pill* `LynxBottomNavigationDock`: hanya tab aktif yang menampilkan label teks; 4 tab lainnya tampil sebagai tombol ikon `48.dp` (`10.dp` padding horizontal, `4.dp` gap).
- Shortcut tambahan: ketuk **Chip SoC** di `DashboardHeaderCard` (`Tab 0`) untuk melompat langsung ke `Device Info`.
- `MainDashboard.kt`: memperbarui `BackHandler` menjadi `uiState.currentTab in 1..4`.

---

## 🎨 3. Bar Kontrol Atas & Sistem Komponen Compose

- **Single-Line TopAppBar (`56.dp`)**: Judul `Device Info` + 3 ikon tonal bersih (*Search*, *Privacy Shield*, *Export*). Kolom pencarian (`rounded-full`) mengembang hanya saat ikon *Search* diketuk.
- **M3 Secondary Scrollable Tabs**: Strip tab bersih dengan indikator garis bawah tipis (`3.dp`).
- **Tonal Segmented List (Zero Border Soup)**: Grup item `surfaceContainer` di atas latar `surface` dengan celah `2.dp` antar-baris (`20.dp` sudut luar grup, `6.dp` sudut dalam), bebas dari border ganda atau emoji/badge warna-warni yang bersaing.
- **Privacy Shield**: 1-klik menyensor `SSID`, `BSSID`, `IP`, `MAC`, `Gateway`, `DHCP`, `Serial`, `GSF ID`, `IMEI/SIM ICC`, dan `Carrier ID` sebelum screenshot atau ekspor (`Markdown` / `JSON`).

---

## 🗂️ 4. Cakupan Lengkap 7 Tab (Hasil Audit DevCheck × Device Info HW)

### Tab 1: `Identitas` (Paspor Hardware, Keamanan & Runtime)
- **Identitas Perangkat**: Manufacturer, Brand, Model, Codename, Product, Board, Hardware, Initial Android Release (`ro.product.first_api_level`).
- **Anti-Spoof Verifier**: SoC Ground Truth (DTB / `/sys/devices/soc0`) vs Reported Property (`ro.soc.manufacturer`, `ro.board.platform`) — menampilkan banner peringatan jika terdeteksi spoofer.
- **Keamanan & Ekosistem Runtime**:
  - Lingkungan Root (`KernelSU` / `APatch` / `Magisk` + Modul Lynx) & BusyBox (versi/path).
  - SELinux Mode, Verified Boot State, Encryption (`FBE`), Play Integrity Capabilities (*Basic / Device / Strong Integrity*).
  - Google Play Services (GMS) / HMS Version, Android System WebView Version, SSL/OpenSSL/BoringSSL Version, Java VM (ART), GSF ID (Privacy Shield).
- **Bento Akses Cepat 2×2**: Pintasan ke `SoC & GPU`, `Memori & Storage`, `Layar & Media`, dan `Kamera & Sensor`.

---

### Tab 2: `SoC & GPU` (Silikon, Step Clocks, OpenGL ES, Vulkan & PMIC)
1. **Identifikasi SoC & CPU Arsitektur**:
   - Nama SoC, Vendor, Revision, Process Node, ABI (`arm64-v8a`, `armeabi-v7a`), CPU Codenames / `MIDR_EL1` (`Cortex-A55/A76/X*` / `Kryo`).
   - **ISA Extensions** (`/proc/cpuinfo` `Features`) disajikan sebagai **M3 Tonal Chips** (`fp`, `asimd`, `aes`, `pmull`, `sha1`, `sha2`, `crc32`, `sve`, `fp16`).
   - **Cache Hierarchy**: L1i, L1d, L2, L3 Shared per cluster.
2. **CPU Step Clocks & `time_in_state` (Klik Per Cluster → Sheet Lengkap)**:
   - Daftar **seluruh step frekuensi (MHz)**, voltase OPP (jika diekspos), waktu aktif (`hh:mm:ss`), persentase pemakaian, `Deep Sleep`, `affected_cpus`, dan governor.
3. **GPU, Step Clocks, OpenGL ES & Vulkan (Klik → Sheet Lengkap)**:
   - GPU Renderer, Vendor, Cores, Driver Platform (`Adreno KGSL` / `Mali GED` / `PowerVR`).
   - **GPU Step Clocks (OPP Table)**: Seluruh frekuensi MHz, powerlevel, dan voltase.
   - **OpenGL ES & EGL Detail**: Version, GLSL Version, EGL Version, Limits (`MAX_TEXTURE_SIZE`, `MAX_3D_TEXTURE_SIZE`, `MAX_VIEWPORT_DIMS`, `ALIASED_LINE_WIDTH`, `FB_COLOR_ATTACHMENTS`), Shaders (`Compute`, `Geometry`), Texture Compression (`ASTC`, `ETC1`, `ETC2`), dan **Semua Ekstensi GL/EGL (searchable)**.
   - **Vulkan Analysis**: API Version (1.1–1.4), Driver Version, Device Name, dEQP Level, Queue Families, Limits, **Instance Extensions (searchable)**, dan **Device Extensions (searchable)**.
4. **PMIC, Regulators & RTC**:
   - Nama IC PMIC & Sub-PMIC, Real-Time Clock (`RTC`), dan sheet seluruh `/sys/class/regulator/*` (`name`, `state`, `microvolts`).

---

### Tab 3: `Memori & Storage` (DRAM, ZRAM, UFS/eMMC, Partitions & Mounts)
1. **DRAM & `/proc/meminfo` Lengkap**:
   - Total Fisik vs Usable, Tipe & Channel (`LPDDR4X`/`LPDDR5`/`LPDDR5X`, `ch_cnt`, vendor DRAM dari DTB/`draminfo`/`ddr_info`).
   - **Sheet `/proc/meminfo` & ZRAM `mm_stat`**: `MemTotal`, `MemFree`, `MemAvailable`, `Buffers`, `Cached`, `Active`, `Inactive`, `Slab`, `KernelStack`, `PageTables`, rasio kompresi ZRAM, `comp_algorithm`, `vm.swappiness`.
2. **Storage (UFS / eMMC / SCSI / SD Card)**:
   - Interface (`UFS 2.2/3.1/4.0` vs `eMMC 5.1`), `FLASH_NAME`, `FLASH_ID`, Vendor/Revision, `/proc/scsi/scsi`, I/O Scheduler & `read_ahead_kb`.
   - **Storage Health**: `LifeTime A`, `LifeTime B`, `LifeTime C`, `Pre-EOL Info`.
   - **SD Card Eksternal** (jika terpasang: kapasitas, path, filesystem).
3. **Partitions & Mounts Explorer (Sheet Searchable)**:
   - **Partitions**: `/proc/partitions`, `/dev/block/by-name/*`, `/proc/dumchar_info` (Nama, Start Address, Ukuran, Slot).
   - **Mounts**: `/proc/mounts` (Mount point, Source block, Filesystem `erofs`/`ext4`/`f2fs`, Mount flags lengkap).

---

### Tab 4: `Layar, Sentuh, Audio & Media`
1. **Display Hardware & Panel LCM**:
   - Resolusi (px & dp), Diagonal (inch), Dimensi Fisik (mm), `xdpi`/`ydpi` & Density Bucket, Aspect Ratio, Orientation, Display Cutout / Notch Insets.
   - **Panel & Driver IC**: `/proc/AllHWList/LCM`, `/proc/driver/lcm_info`, `/sys/android_lcd/lcd_name`, `LCM Technology` & `LCD Type` (LTPS IPS/AMOLED), dukungan dual-display (`LCM2`).
   - **Refresh Rate & HDR (Tonal Chips)**: Daftar `Display.Mode`, **Adaptive Refresh Rate (ARR)**, **HBM Support**, **HDR** (`HDR10`, `HDR10+`, `Dolby Vision`, `HLG`), **Wide Color Gamut** (`DCI-P3`, `sRGB`), Luminance (nits).
2. **Touchscreen & Input Devices**:
   - `TOUCHSCREEN_VENDOR`, `TOUCHSCREEN_MODEL`, `TOUCHSCREEN_FW`, `TOUCHSCREEN_KEY`, Max Pointers.
   - **Sheet Input Devices**: Daftar lengkap `/proc/bus/input/devices` + `InputDevice` (Touchscreen, Stylus, Gamepad, Keys).
3. **Subsistem Audio & USB Audio**:
   - Sound Card (`/proc/asound/cards`), **Audio Output Routes** (`Speaker`, `Earpiece`, `Wired`, `BT`, `USB`), dukungan **Low-Latency Audio**, **MIDI**, **Unprocessed Audio Source**, dan **USB Audio Capabilities**.
4. **DRM Security & Media Codecs**:
   - **Widevine CDM & ClearKey**: Security Level (`L1`/`L3`), Version, Max/Current HDCP, System ID.
   - **Sheet `MediaCodecList`**: Filter `Hardware` / `Software` / `Decoder` / `Encoder`, detail penuh MIME, Profil/Level, Max Resolusi, Bitrate, Frame Rate, Color Formats.

---

### Tab 5: `Baterai & Daya`
1. **Kesehatan, Kapasitas & Profil Daya**:
   - Design Capacity (`charge_full_design`), **Power Profile (`power_profile.xml`) vs Nominal vs Kernel Profile**, Actual Full Capacity (`charge_full`), Estimasi Health %, Cycle Count, Chemistry, Dual-Cell status (`Single`/`Dual`).
   - Charger & Gauge IC, Charge/Discharge Speed (`%/jam`) & Time to Full, USB Fastcharge / Type-C PD status.
2. **Sheet Power Supply Raw Nodes (`/sys/class/power_supply/*`)**:
   - Inspeksi seluruh atribut terbaca pada `battery`, `usb`, `bms`, `main`, `dc`, `wireless`.

---

### Tab 6: `Sistem, Drivers, USB & Aplikasi`
1. **OS, Build & Firmware Lengkap**:
   - Android Version, SDK/API, Build ID, Build Type (`user`/`userdebug`), Build Tags, Incremental, Build Date, Builder, Baseband/Radio, Bootloader, Active Slot (`_a`/`_b`), Treble/VNDK, Dynamic Partitions, Seamless Updates, MTK Build/Platform, Language & Timezone.
   - **Kernel Command Line (`/proc/cmdline`)** & **`/proc/version`** lengkap (anti-truncate).
2. **Hardware Drivers, Bus & Perangkat Terpasang (Sheets Searchable)**:
   - **Drivers Lengkap**: **`I2C`**, **`SPI`**, **`IIO`**, dan **`Platform Drivers`** (`/sys/bus/{i2c,spi,iio,platform}/...`), serta Kernel Modules (`/proc/modules`).
   - **Chip Spesifik**: Fingerprint IC, NFC / Secure NFC IC, Haptic/Vibrator IC, IR Blaster, UWB, USB Type-C Controller.
   - **USB Host & Gadget**: USB Host/Accessory support, USB Debugging (ADB), active gadget functions, dan descriptor perangkat USB tersambung.
   - **OEM Project Info**: `/proc/hwinfo`, `/proc/app_info`, metadata board/ODM.
3. **System Features, `getprop` & Apps Audit (Sheets Searchable)**:
   - **System Features**: Daftar `PackageManager.getSystemAvailableFeatures()`.
   - **`getprop` Explorer**: Pencarian seluruh properti sistem.
   - **Aplikasi & Ringkasan Izin**: Daftar User vs System apps (Target/Min SDK, Native ABI, Ukuran, Izin Sensitif Camera/Mic/Location).

---

### Tab 7: `Kamera, Sensor & Konektivitas`
Sub-pilihan rapi (`Kamera` | `Sensor & Termal` | `Jaringan & BT`):

1. **Kamera (`Camera2` + Kernel Sensor IC + EXIF)**:
   - Kartu ringkas per kamera (`0, 1, 2...`) + **Sheet Dump Penuh**:
     - Sensor IC (`/proc/driver/CameraModule*`, `persist.vendor.camera.*`), Aperture, Focal Length & **35mm Equivalent**, **Field of View (View Angle)**, **Optical Format**, **Sensor Size & Diagonal (mm)**, **Pixel Size (µm)**, **Crop Factor**, **Max Digital Zoom**.
     - Capabilities Chips: `LEVEL_3`/`FULL`, `RAW/DNG`, `OIS`, `EIS`, `Flash`, `Burst`, `Depth`, `Monochrome`, `Motion Tracking`, `Ultra High-Res (Remosaic)`.
     - **Focus Modes (`AF`)**, `Color Filter Arrangement` (`RGGB`/`BGGR`), Physical Camera Count, Supported Output Resolutions & FPS Ranges, serta pintasan **EXIF Reader**.
2. **Sensor MEMS, Thermal Zones & Pintasan Tes Hardware**:
   - Daftar lengkap `SensorManager` (Vendor, Daya mA, Resolusi, Max Range, Min/Max Delay, FIFO, Wake-Up flag) + **Live Stream On-Demand** saat diketuk.
   - **Thermal Zones**: `/sys/class/thermal/thermal_zone*` & `/proc/mtktz/*` dengan nama driver mentah dan label `ThermalZoneClassifier`.
3. **Konektivitas Lengkap (`Wi-Fi`, `Seluler`, `Bluetooth`, `GNSS`)**:
   - **Wi-Fi**: SSID/BSSID/MAC/IP/Gateway/DNS/DHCP Server & Lease/MTU/VPN Status (terproteksi Privacy Shield), Standar (`Wi-Fi 4/5/6/6E/7`), Frekuensi & Channel, Link Speed Tx/Rx, RSSI, Chipset WLAN, Capabilities Chips (`WPA3`, `5/6 GHz`, `Wi-Fi Direct`, `Wi-Fi Aware`, `OFDMA`, `MU-MIMO`), mDNS/Bonjour, dan pintasan ke **LAN Scanner** (jika ditempatkan di Tools).
   - **Seluler Per-SIM (SIM 1 & SIM 2)**: SIM State, Phone Type, Operator Name & Code (`MCC/MNC`), Country Code, ICC Card, Dual-SIM/eSIM, Tipe Jaringan, **5G NR Mode (`SA`/`NSA`)**, **Carrier Aggregation**, Band & **Cell Identifier** (Privacy Shield).
   - **Bluetooth**: Versi BT, Capabilities Chips (`LE`, `LE 2M PHY`, `LE Coded PHY`, `Extended/Periodic Advertising`, `Multiple Adv`, `Offloaded Filter/Batching`, `LE Audio`), dan Audio Codecs (`SBC`, `AAC`, `aptX`, `aptX HD`, `LDAC`, `LHDC`).
   - **GNSS / GPS**: Konstelasi (`GPS`, `GLONASS`, `Galileo`, `BeiDou`, `QZSS`, `NavIC`) + status satelit live (`CN0/SNR`, `Azimuth`, `Elevation`, `Used in Fix`) saat dibuka.

> **Catatan Pemisahan Tes Hardware Interaktif**: Alat uji fisik (LCD Color/Burn-in Test, Multi-Touch/Drawing/Sample Rate Test, Speaker/Mic Audio Test, Vibration/Flashlight Test, LAN Mapper) dapat diakses melalui tautan pintas dari Device Info menuju modul **Tools (`Tab 3`)** agar tab **Device Info** tetap murni 100% sebagai inspektor read-only yang bersih.
