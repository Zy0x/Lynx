# 📐 Screen Architecture 39: Device Info Hub (DevCheck × Device Info HW Unified)
> **Scope**: Tab Navbar Ke-5 (`Device Info`) — Pusat Informasi Perangkat Read-Only Penuh (9 Tab Spesialis), Anti-Truncate, Voltase OPP, Drivers Lengkap, Partisi/Mount Terpisah, & Play Integrity Powerhouse  
> **Target Package**: `com.noir.lynx.feature.deviceinfo` (`LynxCompanion`)  
> **Referensi Utama**: `DevCheck v6.69` × `Device Info HW v5.27.1`  
> **Status**: `[📋 DESIGN BLUEPRINT — 9-TAB FULL DEPTH & PLAY INTEGRITY]`

---

## 🎯 1. Prinsip Utama: Lengkap Penuh, Anti-Truncate, Anti-Tumpuk & 0% Redundansi

1. **Langsung Mendalam (Tanpa Gate `Umum vs Mendalam`)**: Seluruh metrik dari DevCheck dan Device Info HW langsung tersedia tanpa mode penyembunyian.
2. **Aturan Tampilan Anti-Tumpuk (`1 Metric = 1 Clean Row`)**:
   - Dilarang menggabungkan 2–4 fakta berbeda dengan `·` dalam satu baris panjang.
   - Nilai singkat (≤ 22 karakter): horizontal **Label kiri ↔ Nilai kanan**.
   - Nilai panjang (`Build.FINGERPRINT`, `/proc/version`, `/proc/cmdline`, mount flags): vertikal **Label atas → Nilai penuh di bawah** (`softWrap = true`, tanpa `...`).
   - Daftar kemampuan/mode (Refresh Rate, HDR, ISA CPU, Wi-Fi/BT Features, GNSS): **M3 Tonal Chip Group (`FlowRow`)** agar tidak terpotong di tengah kata.
3. **Interactive Drill-Down Sheets**: Daftar panjang (*CPU/GPU Step Clocks + Voltase*, *GL/Vulkan Extensions*, *PMIC Regulators*, *Partitions/Mounts*, *Drivers Bus*, *Codecs*, *getprop*, *Play Integrity Key Attestation*, *Camera2*) dibuka penuh lewat `ModalBottomSheet` yang bisa dicari & mendukung **1-Tap Copy**.
4. **Zero Redundancy dengan `Dashboard` (`Tab 0`)**: Dashboard fokus ke *Live Cockpit & Quick Actions*; Device Info fokus ke *Hardware Passport & Deep Inspector (100% Read-Only)*.

---

## 🧭 2. Integrasi Navbar 5-Tab & Susunan 9 Tab Spesialis

```text
Navbar Dock: [ Dashboard (0) ] [ Tuning (1) ] [ Device Info (2) ] [ Tools (3) ] [ Settings (4) ]

Inside Device Info (9 Scrollable M3 Secondary Tabs):
1. Identitas        → Paspor Hardware, Anti-Spoof, & Play Integrity Powerhouse
2. Sistem           → OS, Build, Kernel, /proc/cmdline, Runtime, System Features, getprop, Apps
3. SoC & GPU        → Silikon, Cache, Step Clocks + Voltase OPP, OpenGL/Vulkan Extensions, PMIC
4. Memori           → DRAM DTB, /proc/meminfo, ZRAM mm_stat, Flash UFS/eMMC Health, SD Card
5. Partisi & Mount  → Tab Khusus Partitions (/proc/partitions, by-name) & Mounts (/proc/mounts)
6. Drivers & Chip   → Tab Khusus Semua Bus Driver (I2C/SPI/IIO/Platform), USB, Input, Audio, IC
7. Layar & Media    → Panel LCM, Refresh/HDR Chips, Touch IC, Audio Routes, Widevine & Codecs
8. Baterai          → Design vs Power Profile vs Kernel vs Actual, Cycles, Power Supply Sysfs
9. Kamera & Koneksi → Camera2 + Optik + EXIF, MEMS Live + Thermal, Wi-Fi/SIM/BT/GNSS
```

---

## 🗂️ 3. Spesifikasi Detail Per-Tab

### Tab 1: `Identitas` (Paspor Hardware, Anti-Spoof & Play Integrity Powerhouse)
- **Identitas & Anti-Spoof**:
  - Manufacturer, Brand, Model, Codename, Board, Hardware, Initial Android Release (`ro.product.first_api_level`), Build Fingerprint penuh.
  - **SoC Ground Truth vs Reported**: Membandingkan `/sys/firmware/devicetree/base/compatible` & `/sys/devices/soc0` terhadap `ro.soc.manufacturer` / `ro.board.platform`.
- **Play Integrity & Hardware Attestation Powerhouse (Kartu + Drill-Down Forensik)**:
  1. **Verdict Play Integrity (On-Demand Check via `StandardIntegrityManager` / Play Core)**:
     - `MEETS_BASIC_INTEGRITY`, `MEETS_DEVICE_INTEGRITY`, `MEETS_STRONG_INTEGRITY` (+ `MEETS_VIRTUAL_INTEGRITY`), serta status error bila Play Services/jaringan tidak tersedia.
  2. **Audit Hardware KeyStore & TEE Key Attestation (100% Lokal — X.509 OID `1.3.6.1.4.1.11129.2.1.17`)**:
     - Menghasilkan kunci uji sementara di `AndroidKeyStore` (`setAttestationChallenge`), mem-parsing ekstensi sertifikat X.509 secara lokal, lalu menghapus kunci uji:
       - **Attestation Security Level**: `StrongBox` / `TEE (TrustedEnvironment)` / `Software`.
       - **Keymaster / KeyMint Version** & **OS / Boot / Vendor Patch Level** di dalam sertifikat hardware.
       - **Root of Trust Hardware**: `deviceLocked` (`true`/`false`), `verifiedBootState` (`Verified` / `SelfSigned` / `Unverified` / `Failed`), dan hash `verifiedBootKey`.
       - **Validitas Rantai Sertifikat (Root CA)**: Apakah berakar ke *Google Hardware Attestation Root CA* atau AOSP/software fallback + tanggal kedaluwarsa sertifikat.
  3. **Boot & Stealth Environment Signals (Read-Only)**:
     - `ro.boot.verifiedbootstate`, `ro.boot.flash.locked`, `ro.boot.vbmeta.device_state`, `SELinux Enforcing`, `ro.debuggable`, `ro.build.tags`, keberadaan modul `KernelSU/APatch/Magisk`, `SuSFS`, `Tricky Store`, `PIF`, serta **Diagnosis Akar Masalah** (penjelasan manusiawi faktor penyebab status tiap tier).

---

### Tab 2: `Sistem` (Tepat Setelah Identitas)
- **OS & Firmware**: Android Version, API Level, ROM/OEM UI, Security Patch, Build ID, Build Type (`user`/`userdebug`), Build Tags, Incremental, Build Date, Builder, Baseband/Modem, Bootloader, Active Slot (`_a`/`_b`), Dynamic Partitions, Project Treble & VNDK, Seamless Updates, Language & Timezone.
- **Kernel & Runtime**: `/proc/version` lengkap, `/proc/cmdline` lengkap (anti-truncate), SELinux Mode, Verified Boot, Root Manager & BusyBox (versi/path), GMS/HMS Version, Android System WebView Version, SSL/BoringSSL Version, Java VM (ART), GSF ID (Privacy Shield).
- **Explorers (Sheets Searchable)**:
  - **System Features** (`PackageManager.getSystemAvailableFeatures()`).
  - **`getprop` Explorer** (filter `ro.*`, `persist.*`, `vendor.*`, `sys.*`).
  - **Aplikasi & Ringkasan Izin** (User vs System, Target/Min SDK, ABI native, ukuran, audit izin sensitif Camera/Mic/Location).

---

### Tab 3: `SoC & GPU` (Dengan Voltase Per Step Clock OPP)
- **Silikon & CPU**: SoC Name, Vendor, Process Node, ABI, `MIDR_EL1` core architecture (`Cortex-A55/A76/X*` / `Kryo`), ISA Extensions (`FlowRow` chips), Cache Hierarchy (L1i/L1d/L2/L3).
- **CPU Step Clocks + Voltase OPP + `time_in_state` (Sheet per Cluster)**:
  - Menampilkan setiap step frekuensi (**MHz**), **Voltase (mV)** jika diekspos kernel, waktu aktif (`hh:mm:ss`), persentase pemakaian, dan `Deep Sleep`.
  - **Jalur Probe Voltase CPU**:
    - MediaTek: `/proc/cpufreq/cpufreq_opp_dump` / `/proc/cpufreq/MT_CPU_DVFS_*/cpufreq_oppidx`.
    - Qualcomm / Generic: `/sys/kernel/debug/opp/*/opp_*/u_volt` (via root) atau `/proc/device-tree/cpus/opp-table-*/opp-*/opp-microvolt`.
    - *Fallback jujur*: jika kernel OEM men-strip data voltase OPP, tampilkan `"Voltase tidak diekspos kernel"` (tanpa angka fiktif).
- **GPU Step Clocks + Voltase OPP + OpenGL ES + Vulkan**:
  - **GPU OPP Table**: Frekuensi (MHz) + **Voltase (mV / Powerlevel Corner)** dari `/proc/gpufreq/gpufreq_opp_dump` (`gpufreqv2` di MTK) atau `/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies` + `qcom,gpu-pwrlevels` / `debug/opp` (di QCOM).
  - **OpenGL ES & EGL**: Version, GLSL, Limits (`MAX_TEXTURE_SIZE`, `MAX_3D_TEXTURE_SIZE`, `MAX_VIEWPORT_DIMS`), Compute/Geometry Shaders, ASTC/ETC1/ETC2, dan **Semua Ekstensi (searchable)**.
  - **Vulkan Analysis**: API/Driver Version, Queue Families, Limits, **Instance Extensions**, dan **Device Extensions (searchable)**.
- **PMIC & Regulators**: Chip PMIC/Sub-PMIC & sheet `/sys/class/regulator/*` (`name`, `state`, `microvolts`).

---

### Tab 4: `Memori`
- **DRAM & Virtual Memory**: Total Fisik vs Usable, Tipe/Channel/MHz/Vendor DRAM (`/proc/device-tree/dram*`, `/proc/AllHWList/draminfo`, `/proc/ddr_info`), ZRAM disksize/algoritma/rasio `mm_stat`, `vm.swappiness`, serta **Sheet Full `/proc/meminfo`**.
- **Storage Flash (UFS / eMMC / SCSI / SD Card)**: Kapasitas, Interface, `FLASH_NAME`, `FLASH_ID`, `/proc/scsi/scsi`, I/O Scheduler & `read_ahead_kb`, Storage Health (`LifeTime A`, `LifeTime B`, `LifeTime C`, `Pre-EOL`), dan SD Card eksternal.

---

### Tab 5: `Partisi & Mount` (Tab Terpisah Khusus)
- **Filter & Pencarian Langsung di Tab** (`Partisi` | `Mount Points` + Search Bar):
  - **Partisi (`/proc/partitions`, `/dev/block/by-name/*`, `/proc/dumchar_info`)**: Nama partisi (`boot`, `dtbo`, `vbmeta`, `super`, `userdata`, `persist`, `modem`, dll.), device block/dm-mapper, Start Address (jika ada), Ukuran (KB/MB/GB), Slot A/B, serta rincian logical partitions di dalam `super`.
  - **Mount Points (`/proc/mounts`)**: Toggle cepat **`Partisi Fisik`** vs **`Semua Mount (termasuk tmpfs/apex)`**. Setiap baris menampilkan Mount Point, Block Source, Tipe Filesystem (`erofs`, `f2fs`, `ext4`, `vfat`), Status (`RO`/`RW`), dan seluruh Mount Flags tanpa pemotongan (`nosuid`, `nodev`, `noatime`, `discard`, `background_gc=on`, dll.).

---

### Tab 6: `Drivers & Hardware` (Tab Terpisah Penuh & Lengkap)
Satu tab khusus yang menghimpun seluruh komponen bus & chip fisik perangkat:
1. **Kernel Bus Drivers (Sheet / Daftar Searchable dengan Alamat)**:
   - **`I2C Bus`** (`/sys/bus/i2c/devices/*`, nama driver + bus & alamat hex `0x..` seperti PMIC, Charger IC, SmartPA, Touch, NFC).
   - **`SPI Bus`** (`/sys/bus/spi/devices/*`, mis. Fingerprint SPI, Display/Modem SPI).
   - **`IIO Bus`** (`/sys/bus/iio/devices/*`, Industrial I/O ADC, sensor suhu/voltase).
   - **`Platform Drivers`** (`/sys/bus/platform/drivers/*`) & **Kernel Modules** (`/proc/modules`).
2. **Chip & Subsistem Teridentifikasi (1 Fakta = 1 Baris)**:
   - **Touchscreen IC**: Vendor, Model, Firmware Version, Node Driver (`/proc/driver/tp_info`), Max Pointers.
   - **Audio Hardware**: Sound Card ALSA (`/proc/asound/cards`), Codec/SmartPA IC (`aw882xx`/`tfa98xx`/`wcd93xx`).
   - **Biometrik & Sensor IC**: Fingerprint Sensor IC (`/proc/fp_id`), Accelerometer/Gyro/Mag/ALSPS chip dari driver/SensorManager.
   - **Daya & Jam**: PMIC, Sub-PMIC, Charger IC, Fuel Gauge IC, Real-Time Clock (`RTC` `/sys/class/rtc/rtc0/name`).
   - **Konektivitas & Optik**: WLAN/BT Connsys Chip, Modem Baseband, NFC / Secure NFC IC, UWB, IR Blaster, Camera Modules (`/proc/driver/CameraModule*`).
   - **Haptic / Aktuator**: Vibrator/LRA IC (`/sys/class/leds/vibrator`).
3. **Input Devices, USB & OEM Project**:
   - **Input Devices** (`/proc/bus/input/devices`: Nama, Bus, VID/PID, Capabilities `ABS_MT`/`KEY`/`SW`).
   - **USB Hardware & OTG**: USB Host/Accessory support, USB Type-C CC Controller, Active USB Gadget (`mtp`, `adb`, `rndis`), Connected USB Devices (`/dev/bus/usb/` + `UsbManager`: VID, PID, Class, Speed).
   - **OEM Project Metadata**: `/proc/hwinfo`, `/proc/app_info`, board/ODM project tags.

---

### Tab 7: `Layar & Media`
- **Display & Panel LCM**: Panel IC, Teknologi (`LTPS IPS`/`AMOLED`), Node LCM, Resolusi (px & dp), Diagonal (inch), Dimensi (mm), Density (`dpi`), Aspect Ratio, Display Cutout, ARR, HBM, Refresh Rate Chips, HDR & Color Gamut Chips, dual-display (`LCM2`).
- **Audio Routes & Capabilities**: Output Routes chips (`Speaker`, `Earpiece`, `Wired`, `Bluetooth`, `USB`), Low-Latency Audio, MIDI, Unprocessed Mic, USB Audio Class.
- **DRM & Media Codecs**: Widevine CDM (L1/L3, HDCP, System ID), ClearKey, dan Sheet `MediaCodecList` (HW/SW, MIME, Profil/Level, Max Res, Bitrate, FPS, Color Formats).

---

### Tab 8: `Baterai`
- **Kesehatan & Profil**: Design Capacity (Kernel) vs `power_profile.xml` (Framework) vs Actual Full Capacity, Health %, Cycle Count, Dual-Cell vs Single-Cell, Chemistry, Charge/Discharge Speed (`%/jam`), USB Fastcharge / PD status.
- **Sheet Power Supply Raw Nodes**: Seluruh atribut pada `/sys/class/power_supply/*` (`battery`, `usb`, `bms`, `main`, `dc`, `wireless`).

---

### Tab 9: `Kamera & Koneksi`
Sub-pilihan (`Kamera` | `Sensor & Termal` | `Jaringan & BT`):
- **Kamera (`Camera2` + Kernel IC + EXIF)**: Aperture, Focal Length + 35mm Equiv, FOV, Optical Format, Sensor Size & Diagonal, Pixel Size, Crop Factor, Max Zoom, Color Filter (`RGGB`/`BGGR`), Physical Count, AF Modes, Capabilities Chips (`RAW`, `OIS`, `EIS`, `Flash`, `Burst`, `Depth`, `Monochrome`, `Ultra High-Res`), Supported Streams/FPS, EXIF Reader.
- **Sensor MEMS & Thermal Zones**: Daftar `SensorManager` lengkap + Live On-Demand Stream + Thermal Zones (`/sys/class/thermal/*`, `/proc/mtktz/*`).
- **Wi-Fi, Seluler, Bluetooth & GNSS**: SSID/BSSID/IP/Gateway/DNS/DHCP/VPN/MTU/MAC (Privacy Shield), Wi-Fi Capabilities Chips (`WPA3`, `Wi-Fi 6/6E/7`, `Direct`, `Aware`, `mDNS`), SIM 1/2 (`MCC/MNC`, `5G SA/NSA`, `CA`, `Cell ID`), Bluetooth (`BLE`, `LE 2M/Coded PHY`, `Extended/Periodic Adv`, `LE Audio`, Codecs `SBC/AAC/aptX/LDAC`), dan GNSS Live Satellites.
