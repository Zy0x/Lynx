# 🗺️ Roadmap: Universal Engine-Agnostic Game Engine, Modular Per-App Add-Ons & Zero-Leak Stealth
> **Status**: `[🟢 FASE A, B, D (RC581) & TIKTOK ANTI-BLINK FIX (RC582) SELESAI & LIVE VERIFIED | FASE C DITUNDA]`  
> **Baseline Aktif**: `Lynx 7.0.0-RC582` / `LynxCompanion v3.4.187` + `Sol-Kernel-Virtues 4.19 R1.178+ #204` (`b2b25ed85`)  
> **Prinsip Utama**: *Zero-Bias, Zero-Hardcode, Multi-Engine + Emulator, Isolated Per-App Add-Ons, & Zero-Leak Financial/Anti-Cheat Stealth*

---

## 🎯 Latar Belakang & Prinsip Arsitektur Universal

Optimasi game pada `lynxd` (`7.0.0-RC580`) telah membuktikan peningkatan signifikan pada penguncian core, QoS kompositor, karantina I/O, dan jalur cepat kernel `sol_game_boost` — tetapi cakupannya masih perlu diperluas agar Lynx benar-benar menjadi **aplikasi optimasi kernel paling universal**, bukan bias ke Unity/MLBB/Genshin saja.

Overhaul ini dirancang dengan 3 komitmen mutlak:
1. **Zero-Bias Lintas Engine & Emulator**: Mendukung otomatis game Unity, Unreal Engine 4/5, Cocos2d, Godot, SDL2, Vulkan/GLES custom native, hingga Emulator (PPSSPP, AetherSX2/NetherSX2, Dolphin, Sudachi/Eden, Winlator) di semua SoC (Qualcomm Snapdragon, MediaTek, Exynos, Google Tensor, Unisoc).
2. **Add-On Modular Per-App yang Terisolasi (Tidak Digabung)**: Core Lynx tetap bersih & universal. Optimasi/unlocker khusus per game (WuWa, Genshin, MLBB, PUBG/UE, Emulator) berdiri sendiri di modul add-on masing-masing agar maintenance, toggle, backup/restore, dan pembaruan mengikuti patch game tidak saling mengganggu.
3. **Zero Performance Loss Security & Stealth**: Detektor Bank/E-Wallet bandel (**Livin' Mandiri, DANA, GoPay, Krom, SeaBank, BCA/myBCA, BRImo, BSI, OVO**) dan anti-cheat game tetap 100% aman untuk penggunaan harian tanpa mengurangi sedikit pun puncak performa kernel dan `lynxd`.

---

## 🏛️ 6 Pilar Arsitektur Overhaul

### 1. Pilar 1 — Auto-Discovery Game Universal (`native/lynxd/src/daemon/foreground/rules.rs`)
Menghilangkan ketergantungan pada daftar package hardcoded:
- **Tier A — Metadata Android (`android:appCategory="game"` / `FLAG_IS_GAME`)**:
  - Membaca kategori paket aplikasi (`category=GAME`) dengan cache ringan saat boot dan saat ada instalasi/update APK, sehingga ribuan game resmi Play Store langsung memicu profil Game Mode secara otomatis.
- **Tier B — Sidik Jari Runtime Engine (`/proc/<pid>/maps`)**:
  - Memindai library runtime saat foreground app aktif jika aplikasi belum tercatat di Tier A: `libunity.so`, `libil2cpp.so`, `libUE4.so`, `libUnreal.so`, `libcocos*.so`, `libgodot*.so`, `libSDL2.so`, serta signature runtime emulator populer.
  - Memberi cakupan penuh untuk game indie, sideload APK, rilisan baru, dan emulator tanpa menunggu update daftar paket.
- **User Override Priority**:
  - Whitelist dan blacklist per-app yang diatur pengguna melalui `LynxCompanion` dan `config.json` tetap menjadi otoritas tertinggi (menimpa hasil auto-discovery).

### 2. Pilar 2 — Multi-Engine Thread Classifier, Anti-Cheat Safe Tier & Delta-Tick Adaptive Pinning (`native/lynxd/src/subsystems/game.rs`)
Menggantikan klasifikasi Unity-sentris menjadi mesin penjadwalan thread lintas engine:
- **Perluasan Klasifikasi Multi-Engine & Emulator**:
  - **Unreal Engine 4 / 5**: `GameThread`, `RenderThread`, `RHIThread`, `RHIInterrupt*`, `TaskGraph*`, `PoolThread*`, `AsyncLoading*`.
  - **Unity**: `UnityMain`, `UnityGfx*`, `UnityChoreograp`, `Job.Worker*`, `Loading.*`.
  - **Cocos2d / Godot / SDL2 / Vulkan / GLES**: `GLThread`, `SDLThread`, `VulkanThread`.
  - **Emulator**: `EmuThread`, `CPUThread`, `GPUThread`, `VideoThread`.
- **Anti-Cheat Safe Tier (Wajib Netral `nice 0`)**:
  - Thread anti-cheat & proteksi SDK (`anogs`, `tprt`, `ace`, `msdk`, `xigncode`, `liapp`, `nprotect`, `mhyprot`) **WAJIB** diletakkan di tier netral (`worker_mask`, `nice 0`).
  - **Larangan Keras**: Dilarang memasukkan thread anti-cheat ke `QuarantineLow` (`nice +10` / `IOPRIO_CLASS_IDLE`) agar tidak memicu *watchdog timeout*, *freeze*, diskonek, atau false positive.
- **Multi-Vendor Engine Process Scoring**:
  - Memperluas `score_game_engine_pid()` dari `mali` saja menjadi lintas vendor GPU & runtime (`mali`, `kgsl`, `adreno`, `powervr`, `glthread`, `sdlthread`, `emuthread`, `vulkan`) untuk mengidentifikasi proses render utama pada app multi-proses baik di Snapdragon maupun MediaTek.
- **Delta-Tick Auto-Adaptive Hot-Thread Promotion**:
  - Mengukur delta CPU tick (`/proc/<pid>/task/<tid>/stat`, `utime + stime`) antar-sweep reguler sehingga game dengan custom engine C++/Rust/Java tak dikenal pun otomatis mempromosikan 2 thread terpanasnya (non-quarantine & non-anti-cheat) ke Big Cores.

### 3. Pilar 3 — Multi-SoC WiFi Low-Latency (`native/lynxd/src/subsystems/game.rs`)
Menyamakan latensi jaringan rendah selama sesi game aktif lintas driver WiFi:
- **MediaTek (`gen4m`)**: `/proc/net/wlan/setCAM` (`CAM 1` / `CAM 0`) — *sudah aktif di `7.0.0-RC580`*.
- **Qualcomm Snapdragon (`cnss` / `qcacld`) & Generic Linux**: `iw dev wlan0 set power_save off` saat `game_on` dan `on` saat `game_off` (dengan fallback `wpa_cli` / node sysfs vendor terverifikasi `write_node` serta restorasi penuh saat keluar game).

### 4. Pilar 4 — Sinergi Universal Kernel ↔ Lynx & `Sol-Kernel R1.177` (`[UPG-419-06]`)
Memastikan Lynx tetap 100% universal di semua kernel, sekaligus membuka jalur turbo penuh saat berpasangan dengan Sol-Kernel:
- **Universal Capability Discovery (Semua Kernel / Semua SoC)**:
  - Di kernel stok atau custom pihak ketiga (Qualcomm, MediaTek, Exynos, Tensor, Unisoc), Lynx mengoptimalkan lewat jalur standar Linux tanpa bergantung pada patch kustom (`sched_setaffinity`, `cgroup`/cpuset, `ionice`, SurfaceFlinger/composer boost, `iw` WiFi PSM, CPU/GPU DVFS).
- **Sol-Kernel Turbo Fast-Path (`R1.177`, `[UPG-419-06]`)**:
  - Kernel menambahkan sysctl `/proc/sys/kernel/sol_game_pid` (`0` = nonaktif) di `kernel/sched/core.c` & `kernel/sysctl.c`.
  - `lynxd` otomatis menulis PID proses engine aktif ke `/proc/sys/kernel/sol_game_pid` saat `game_on` dan meresetnya ke `0` saat `game_off` (*no-op* elegan jika node tidak ada di kernel non-Sol).
  - Pada `uclamp_eff_get()` dan `uclamp_latency_sensitive()`, setiap thread dengan `p->tgid == sol_game_pid && p->static_prio <= DEFAULT_PRIO - 10` otomatis mendapat floor `sol_game_boost` & `latency_sensitive=1` secara **100% engine-name-agnostic**.

### 5. Pilar 5 — Arsitektur Add-On Modular Per-App (Terisolasi, Tidak Digabung)
Setiap game atau kategori engine spesifik berdiri sebagai add-on terpisah agar mudah dirawat, di-update mengikuti patch game, dan dinonaktifkan per-app tanpa memengaruhi Core Lynx maupun app lain:

```text
Core Lynx Universal (id=Lynx)
└── Add-On Terpisah (/data/adb/lynx/addons/<addon_id>/ — isolated manifest, toggle, & backup/restore)
    ├── addons/wuwa/       --> Wuthering Waves (Unreal Engine 4/5 — Kuro Games)
    ├── addons/genshin/    --> Genshin Impact (Unity — HoYoverse)
    ├── addons/mlbb/       --> Mobile Legends: Bang Bang (Unity — Moonton)
    ├── addons/pubg_ue/    --> PUBG Mobile & Game UE4/5 Kompetitif (ACE/anogs safe tier)
    └── addons/emulators/  --> PPSSPP, NetherSX2, Dolphin, Sudachi/Eden, Winlator
```

#### Spesifikasi Keamanan Add-On Game Berat
- **`addons/wuwa/` (Wuthering Waves — UE4/UE5)**:
  - **Mode Safe (0% Risiko Ban — Default)**: Optimasi eksternal UE4 (`GameThread`/`RenderThread`/`RHIThread`/`TaskGraph*` pinning, `sol_game_pid`, UFS read-ahead untuk streaming aset open-world, Anti-Cheat Safe Tier).
  - **Mode Opt-In Unlocker/Config (Tanda Tangan Risiko Eksplisit)**: Preset opsional `Engine.ini`/`DeviceProfiles.ini`/`LocalStorage.db` atau Zygisk spoof yang dilengkapi **auto-backup otomatis sebelum tulis + tombol 1-klik Restore bersih**.
  - **Larangan Keras**: **Dilarang** melakukan *memory patching* atau injeksi DLL runtime ke `libUE4.so` karena `ConfigMonitor` & anti-cheat Kuro berisiko memicu ban permanen.
- **`addons/genshin/` (Genshin Impact — Unity)**:
  - **Mode Safe (Prioritas Utama — 100% Aman)**: Tuning runtime eksternal (`UnityMain`/`UnityGfx*`, RAM/ZRAM pressure shield untuk beban 3.4+ GB RSS, kestabilan termal/GPU tanpa artefak).
  - **Mode Opt-In Unlocker Maksimal Tier 1 Ultra-Stealth (`dlclose=1`)**: Hanya mem-patch `android.os.Build.*` dalam memori ART lalu `.so` **wajib langsung unload** dari `/proc/self/maps` sebelum `libil2cpp.so` & anti-cheat HoYoverse berjalan.
  - **Larangan Keras**: **Dilarang** memory-patching `targetFrameRate` atau memasang hook persisten di proses Genshin karena HoYoverse aktif menendang override ilegal (error `10310-4001` hingga suspend akun).

### 6. Pilar 6 — Zero-Leak Security & Stealth Hardening (Bank, E-Wallet & Anti-Cheat, Zero Performance Loss)
Seluruh boost performa kernel & `lynxd` berjalan *out-of-process* di level sistem sehingga peningkatan stealth berikut memberikan **0% penurunan performa game**:

1. **Pre-Filter Early Exit di `native/lynx_unlock/lynx_unlock.cpp` (`is_protected_or_financial_pkg()`)**:
   - Memindahkan guard paket sistem + finansial Indonesia (**Livin' Mandiri** `id.bmri.livin`, **DANA** `id.dana`, **GoPay/Gojek** `com.gojek.gopay`/`com.gojek.app`, **Krom** `id.krom.app`, **SeaBank** `id.co.seabank.android`, **BCA/myBCA** `com.bca`/`com.bca.mybca.omni.android`, **BRImo** `id.co.bri.brimo`, **BSI** `com.bsm.activity2`, **OVO** `ovo.id`, **ShopeePay**, dll.) ke **baris paling pertama di `preAppSpecialize()`** sebelum `is_debug_enabled()`, `is_unlocker_disabled()`, atau `load_rule_for_package()`.
   - Menjamin **0 syscall file**, **0 koneksi socket companion**, dan `DLCLOSE_MODULE_LIBRARY` seketika.
2. **Eliminasi Jejak `/storage/emulated/0/Lynx/` (`applist.rs` & `daemon/foreground/rules.rs`)**:
   - Menghapus sinkronisasi dan pembacaan dari penyimpanan publik `/sdcard/Lynx/`. Seluruh konfigurasi, daftar app, dan add-on diisolasi 100% di direktori privat root `/data/adb/lynx/` (tersembunyi oleh KSU/SuSFS).
3. **Hilangkan Raw Bind-Mount `/data/adb/modules/Lynx/...` (`post-fs-data.sh` & `service.sh`)**:
   - Mengganti `mount --bind "$MODPATH/platforms/qcom/system/vendor/etc/thermal-engine.conf"` (Qualcomm) ke mekanisme overlay native KernelSU yang otomatis ter-umount atau mendaftarkan mount tersebut ke SuSFS `add_sus_mount` sehingga `/proc/self/mountinfo` di app Bank/E-Wallet bersih 100%.
4. **Hardening Ekosistem Harian Bank/E-Wallet & Anti-Cheat**:
   - **SuSFS v2.4.0 + KSU Umount**: Memastikan app perbankan/e-wallet selalu masuk daftar non-root umount.
   - **Play Integrity & Package Visibility**: **SeaBank & Krom** memerlukan Device/Strong Integrity (PIF/Tricky Store), sedangkan **Livin' Mandiri** memerlukan isolasi visibilitas paket terhadap package manager/root companion (`com.rifsxd.ksunext`, `com.noir.lynx`) via HMA/isolasi paket.
   - **Silent Runtime**: `unlocker_debug` dan log debug anti-cheat tetap nonaktif secara default agar `logcat` harian benar-benar bersih.

---

## 📅 Tahapan Eksekusi & Kriteria Verifikasi

1. **Fase A — Stealth Hardening & Path Isolation (`lynx_unlock.cpp`, `applist.rs`, `rules.rs`, `post-fs-data.sh`, `service.sh`)** — `[🟢 DONE — v7.0.0-RC581 LIVE VERIFIED]`:
   - Penutupan celah stealth selesai & teruji di X698: `ovo.id` (`OVO_MAPS_LYNX=0`, `OVO_IN_UNLOCKER_LOG=0`), `MOUNT_LEAKS=0`, `SDCARD_APPLIST_EXISTS=NO`, `ZYGOTE64_DEL_FD=0`, `0` tombstone.
2. **Fase B — Auto-Discovery Engine (`rules.rs`) & Multi-Engine Scheduler (`game.rs`)** — `[🟢 DONE — v7.0.0-RC581 LIVE VERIFIED]`:
   - `dumpsys game`/`dumpsys package` + `/proc/<pid>/maps`, klasifikasi UE4/5/Cocos/Godot/SDL/Vulkan/Emulator, `ThreadRole::AntiCheatSafe` (`nice 0`), multi-vendor `score_game_engine_pid()`, Delta-Tick Adaptive (`compute_rank_ticks()`), & Multi-SoC WiFi PSM (`24/24` unit test ARM64 PASS).
3. **Fase C — Modular Per-App Add-On Architecture (`addons/`) & UI Isolasi di `LynxCompanion`** — `[⏸️ DITUNDA / QUEUED]`:
   - Ditunda sementara sesuai permintaan pengguna untuk memprioritaskan audit & perbaikan glitch layar berkedip pada scrolling TikTok (`7.0.0-RC582` + Kernel `R1.178`).
4. **Fase D — Kernel Universal PID Pairing (`Sol-Kernel 4.19 R1.177` `[UPG-419-06]` + `lynxd`)** — `[🟢 DONE — v7.0.0-RC581 LIVE VERIFIED]`:
   - Teruji live pada `com.mobile.legends` (`:UnityKillsMe` `SOL_GAME_PID=20142` -> reset `0` saat keluar game, `GX_TOP_APP_PID=20142`, `UnityMain` di Core `6-7`).
5. **Prioritas Baru — Audit & Perbaikan TikTok / Short-Form Social Feed Screen-Blinking Glitch (`7.0.0-RC582` + `[UPG-419-08]`)** — `[🟢 DONE — RC582 + R1.178 LIVE VERIFIED]`:
   - **Akar Masalah 1 — Regresi `5d23c59ec` (`7.0.0-RC535`) di `display.rs`**: Mengembalikan perilaku `is_social_feed` (TikTok, Reels, Instagram, X, Facebook) agar **turun `120Hz -> 60Hz`** setelah jendela sentuh `4.5–5.5 detik` (membatalkan fix `22463721` `RC407` yang mengunci `high_hz` stabil di social feed).
   - **Akar Masalah 2 — Kernel DSI VFP Stop/Restart VDO Blink (`mtk_dsi.c` + `arise_x698_419_defconfig`, `[UPG-419-08]`)**: Config nyasar `CONFIG_DRM_PANEL_DSI_K6T_38_0C_0A_DSC_VDO=y` mengaktifkan cabang `mtk_dsi_send_switch_cmd_vfp()` -> `mtk_dsi_stop_vdo_mode()`/`start_vdo_mode()` (`42×` di `dmesg`).
   - **Solusi Terverifikasi (`Lynx 7.0.0-RC582` + `Sol-Kernel R1.178+ #204`)**:
     - `display.rs`: Menjaga `high_hz` (`120Hz`) + `should_lock_steady_hz_bounds()` selama `is_social_feed` aktif (`5/5` unit test ARM64 PASS) lalu otomatis mengembalikan `Auto` (`min=60.0`, `peak=120.0`) saat keluar ke launcher/app lain.
     - `Sol-Kernel R1.178`: Menonaktifkan `CONFIG_DRM_PANEL_DSI_K6T_38_0C_0A_DSC_VDO`, menambahkan guard `dfps_cmd_table[0].cmd_num == 0` & pre-header `GET_PARAM_COLOR_DESC`, serta menurunkan `vcu_gce_clear_inst_id` ke `vcu_dbg_log`.
     - **Hasil Live X698**: Siklus `120 -> 60 -> 90 -> 120Hz` + jeda 8 detik + 5× swipe TikTok mencatat `DWELL_8S_SF_HZ=120.00 Hz`, `AFTER_5SWIPES_SF_HZ=120.00 Hz`, **`DELTA_VFP_CMD=0`**, **`DELTA_VDEC2746=0`**, **`DELTA_VCU_NOTFOUND=0`**, `POST_HOME_MIN_RR=60.0 / PEAK=120.0`, `DMESG_ERROR_COUNT=0`.
6. **Fase E — Uji Silang Lintas Game & Harian**:
   - Verifikasi live lanjutan pada Mobile Legends, Genshin Impact, UE4/UE5, Emulator, serta uji scrolling TikTok jangka panjang (uptime berjam-jam) bebas kedip/glitch.

7. **Fase F — Ekosistem Lanjutan Lynx (`7.0.0-RC583+` / `LynxCompanion v3.4.188+`)** — `[⚪ QUEUED]`:
   - **Sol-Kernel Live Control Hub**: Kartu kontrol slider `/proc/sys/kernel/sol_game_boost` (`0..1024`) + indikator live `sol_game_pid` & daftar thread hot game terpromosikan, kartu **`Sol-SoundControl v2.0`** (`speaker_gain`, `headphone_gain`, `mic_gain`, `highperf_mode`), serta pemantauan **`MicroSD Thermal & UHS Reprobe`** (`96/78/48/24 MHz`).
   - **Smart Gaming Auto-Bypass Charging**: Otomatis mengaktifkan **True Bypass Charging** saat bermain game sambil tercolok charger untuk menjaga suhu baterai & stabilitas GPU/CPU, lalu otomatis memulihkan fast-charge ketika keluar game.
   - **Upgrade `:hud` Overlay**: Menambahkan metrik **1% Low FPS / Frame-Time Jitter (ms)**, status aktif **`sol_game_pid`**, dan daya baterai real-time (**Watt / mA / °C**).
   - **Penyelarasan UI/UX MD3 Tonal Hierarchy**: Menerapkan standar layout tenang dan bahasa Indonesia yang jelas (*CPU Performa* & *Pusat Tuning*) ke halaman *Baterai/Charging*, *Storage/I/O*, dan *Audio/Network*.
