# 🗺️ Roadmap: Universal Engine-Agnostic Game Engine Overhaul (Zero-Bias, Zero-Hardcode)
> **Status**: `[📋 QUEUED — NEXT EXECUTION PHASE]`  
> **Baseline**: `Lynx 7.0.0-RC580` / `LynxCompanion v3.4.185` + `Sol-Kernel-Virtues 4.19 R1.176+ #202`  
> **Prinsip Utama**: *Zero-Bias, Zero-Hardcode, Multi-Engine, Anti-Cheat Safe, & Multi-SoC*

---

## 🎯 Latar Belakang & Prinsip Zero-Bias

Optimasi game pada `lynxd` (`7.0.0-RC580`) telah membuktikan lompatan besar pada penguncian core, QoS kompositor, karantina I/O, dan integrasi kernel `sol_game_boost` — tetapi fokus awalnya masih condong ke pola Unity (`UnityMain`, `UnityGfx*`) dan daftar paket game populer seperti Mobile Legends dan Genshin Impact.

Sebagai platform optimasi kernel & runtime yang universal, Lynx tidak boleh bias ke satu engine atau segelintir judul. Overhaul berikutnya memastikan setiap kategori game otomatis mendapat perlakuan presisi secara *zero-bias*:
- **Unity** (Mobile Legends, Genshin Impact, Honkai: Star Rail, CODM, dll.)
- **Unreal Engine 4 / 5** (PUBG Mobile, Wuthering Waves, Fortnite, Arena Breakout, dll.)
- **Cocos2d / Godot / SDL / Custom Native C++** (Roblox, Minecraft, Free Fire, indie games)
- **Emulator & Translation Layers** (PPSSPP, AetherSX2/NetherSX2, Yuzu/Sudachi, Dolphin, Winlator)
- **Lintas SoC**: MediaTek (Helio / Dimensity), Qualcomm Snapdragon, Samsung Exynos, Google Tensor, dan Unisoc.

---

## 🏛️ 4 Pilar Arsitektur Overhaul

### 1. Pilar 1 — Auto-Discovery Game Universal (`native/lynxd/src/subsystems/rules.rs`)
Menghilangkan ketergantungan pada daftar package hardcoded agar ribuan game di Play Store, rilisan baru, maupun APK sideload otomatis terdeteksi:
- **Tier A — Metadata Android (`android:appCategory="game"` / `FLAG_IS_GAME`)**:
  - Membaca kategori paket aplikasi (`category=GAME`) dengan mekanisme caching ringan saat boot dan saat ada perubahan paket aplikasi (install/update), sehingga seluruh game resmi Play Store langsung memicu profil Game Mode tanpa entri manual.
- **Tier B — Sidik Jari Runtime Engine (`/proc/<pid>/maps`)**:
  - Memindai pustaka runtime aktif saat foreground window berubah jika aplikasi belum tercatat di Tier A: `libunity.so`, `libil2cpp.so`, `libUE4.so`, `libUnreal.so`, `libcocos*.so`, `libgodot*.so`, `libSDL2.so`, serta signature runtime emulator umum.
  - Memberi cakupan penuh untuk game indie, sideload, engine hybrid, atau rilisan baru yang lupa menyetel flag kategori di `AndroidManifest.xml`.
- **User Override Priority**:
  - Whitelist dan blacklist per-app yang diatur pengguna via `LynxCompanion` dan `config.json` selalu menjadi prioritas tertinggi (menimpa hasil auto-discovery).

### 2. Pilar 2 — Multi-Engine Thread Classifier, Anti-Cheat Safe Tier & Delta-Tick Adaptive Pinning (`native/lynxd/src/subsystems/game.rs`)
Menggantikan klasifikasi berbasis Unity-sentris dengan mesin pengenalan thread lintas arsitektur:
- **Perluasan Klasifikasi Multi-Engine**:
  - **Unreal Engine 4 / 5**: `GameThread`, `RenderThread`, `RHIThread`, `RHIInterrupt*`, `TaskGraph*`, `PoolThread*`, `AsyncLoading*`.
  - **Unity**: `UnityMain`, `UnityGfx*`, `UnityChoreograp`, `Job.Worker*`, `Loading.*`.
  - **Cocos2d / Godot / SDL / Vulkan / OpenGL / Emulator**: `GLThread`, `SDLThread`, `VulkanThread`, `EmuThread`, `CPUThread`, `GPUThread`, `VideoThread`.
- **Anti-Cheat Safe Tier (Wajib Netral)**:
  - Thread modul anti-cheat dan SDK proteksi (`anogs`, `tprt`, `ace`, `msdk`, `xigncode`, `liapp`, `nprotect`) **WAJIB** ditempatkan di tier normal/netral (`worker_mask`, `nice 0`).
  - **Larangan Keras**: Dilarang memasukkan thread anti-cheat ke `QuarantineLow` (`nice +10` / `IOPRIO_CLASS_IDLE`) karena pelambatan agresif dapat memicu *watchdog timeout*, *freeze*, atau deteksi anomali/kick pada sesi kompetitif.
- **Multi-Vendor Engine Process Scoring**:
  - Memperluas `score_game_engine_pid()` dari deteksi `mali` saja menjadi lintas vendor GPU & grafis (`mali`, `kgsl`, `adreno`, `powervr`, `glthread`, `sdlthread`, `emuthread`, `vulkan`) agar deteksi multi-proses (seperti `:UnityKillsMe` atau proses render terpisah) bekerja akurat di Qualcomm maupun MediaTek.
- **Delta-Tick Auto-Adaptive Hot-Thread Promotion**:
  - Mengukur delta tick CPU (`/proc/<pid>/task/<tid>/stat`, `utime + stime`) antar-sweep reguler sehingga game dengan custom engine C++/Rust/Java yang namanya tidak ada di tabel statis sekalipun tetap otomatis mempromosikan 2 thread non-quarantine dan non-anti-cheat terpanasnya ke Big Cores.

### 3. Pilar 3 — Multi-SoC WiFi Low-Latency (`native/lynxd/src/subsystems/game.rs`)
Menyamaratakan latensi jaringan rendah saat sesi game aktif across vendor WiFi driver:
- **MediaTek (`gen4m`)**: `/proc/net/wlan/setCAM` (`CAM 1` saat game aktif / `CAM 0` saat keluar) — *sudah aktif di `7.0.0-RC580`*.
- **Qualcomm Snapdragon (`cnss` / `qcacld`) & Generic Linux**: `iw dev wlan0 set power_save off` saat `game_on` dan `on` saat `game_off` (dengan fallback `wpa_cli` / node sysfs vendor yang terverifikasi keberadaannya via `write_node` dan restorasi penuh saat keluar game).

### 4. Pilar 4 — Kernel-Level Universal Game PID Boost (`Sol-Kernel-Virtues 4.19 R1.177`, `[UPG-419-06]`)
Membawa dukungan kernel ke level 100% *engine-name-agnostic*:
- **Sysctl Baru (`/proc/sys/kernel/sol_game_pid`)**:
  - Ditambahkan di kernel (`kernel/sched/core.c` + `kernel/sysctl.c`), bernilai default `0` (nonaktif).
  - `lynxd` otomatis menulis PID proses engine aktif ke `/proc/sys/kernel/sol_game_pid` saat `game_on`, dan mengembalikannya ke `0` saat `game_off` (dengan fallback *no-op* yang aman pada kernel non-Sol).
- **Fast-Path Scheduler**:
  - Pada `uclamp_eff_get()` dan `uclamp_latency_sensitive()`, setiap thread dengan `p->tgid == sol_game_pid && p->static_prio <= DEFAULT_PRIO - 10` otomatis mendapat floor `sol_game_boost` & `latency_sensitive=1` — melengkapi `sol_is_game_render_task()` sehingga bekerja mulus untuk Unity, UE4/UE5, Cocos2d, Godot, Roblox, Minecraft, hingga Emulator.

---

## 📅 Tahapan Eksekusi & Kriteria Verifikasi

1. **Fase A (`rules.rs`)**: Implementasi Auto-Discovery Tier A (`category=GAME` cached) + Tier B (`/proc/<pid>/maps` fingerprint) + unit test ARM64 on-device.
2. **Fase B (`game.rs`)**: Implementasi Multi-Engine Classifier, Anti-Cheat Safe Tier, Multi-Vendor `score_game_engine_pid()`, Delta-Tick Auto-Adaptive Hot-Thread Promotion, serta Multi-SoC WiFi Low-Latency (`iw`/`wpa_cli` fallback) + unit test ARM64 on-device.
3. **Fase C (`Sol-Kernel 4.19 R1.177` `[UPG-419-06]` + `lynxd` pairing)**: Tambah sysctl `/proc/sys/kernel/sol_game_pid`, integrasi penulisan PID di `lynxd`, rebuild `32MB` boot image + APK + modul ZIP.
4. **Fase D (Verifikasi Live Multi-Game)**:
   - Unity: Mobile Legends & Genshin Impact / Honkai: Star Rail (cek pinning + tidak ada penurunan stabilitas).
   - Unreal Engine 4/5: PUBG Mobile / Wuthering Waves (cek `GameThread`/`RenderThread`/`RHIThread`, `anogs`/`ace` tetap `nice 0`, 0 disconnect/timeout).
   - Custom Engine / Emulator: Minecraft / Roblox / emulator (cek Delta-Tick Hot-Thread Promotion & `sol_game_pid` di kernel).
