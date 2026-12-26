# 📜 RELEASE_LEDGER.md — Buku Besar Rilis & Evolusi Nyata Lynx Universal

> **Otoritas**: Catatan tunggal perubahan yang **benar-benar terverifikasi** berdasarkan riwayat Git nyata, metadata `module.prop` & `LynxCompanion/app/build.gradle.kts`, keluaran *test runner* (Cargo ARM64 & Gradle JVM), dan inspeksi langsung perangkat uji fisik.  
> **Larangan Keras**: Dilarang mencantumkan fitur, angka metrik, hash commit, atau status lulus uji yang tidak diamati secara langsung.

---

## 📊 Ringkasan Statistik Repositori (Terverifikasi dari Git)

- **Rentang Sejarah**: `2023-08-05` (`1ddb2bba`) hingga `2026-12-08` (`7.0.0-RC580`)
- **Total Commit Historis (pra-`RC528`)**: `946` commit pada `main`
  - **2023**: `33` commit (Fondasi skrip modul root Qualcomm Snapdragon & dokumentasi awal)
  - **2024**: `35` commit (Panduan pengguna ID/EN, OTA `update.json` & skrip pembaruan)
  - **2025**: `21` commit (Automasi CI rilis & pembaruan halaman web/pendukung)
  - **2026 (pra-`RC528`)**: `857` commit (Unifikasi Hybrid Qualcomm + MediaTek/Chimera, lahirnya `LynxCompanion` Jetpack Compose, migrasi 100% ke daemon native Rust `lynxd v0.5.0`, serta siklus Rilis Generasi V7 `RC1`–`RC527`)

---

## 🚀 Daftar Rilis Aktif (Terbaru ke Terdahulu)

### `7.0.0-RC645` (`versionCode: 1337`) & `LynxCompanion v3.4.231` — *2026-12-27*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,928,824 B`, `SHA256: 87dd321f0e7951e42a64bf461417174e71a886f8f893e724ad77ca40f8ab415c`, `lynxd v0.5.0 (7.0.0-RC645 rev=1337)`)
- **APK Companion**: `LynxCompanion v3.4.231` (`versionCode: 20261677`, `LynxKernelManager.apk` `12,145,284 B`, `SHA256: 54238acc882aa2b587fbafe360dcff8fe09fbf49b5f265d8479452e85c2f1d10`)
- **Commit Induk**: Branch `main` (`16303cd2`, `7.0.0-RC644` / `v3.4.230`)
- **Ringkasan Perubahan (Fix *Audio Priority Inversion* `NI -12`, `mali-compiler NI -9`, `WQ_PE=N` & `GED boost_extra=1`)**:
  - **`native/lynxd/src/subsystems/game.rs`**:
    1. `resolve_thread_target_nice()`: `ThreadRole::AudioRealtime` dipisah ke **`NI -12`** (sebelumnya `-8`), berada tepat di bawah `audioserver` (`-16`) & primary Big-core (`-20`) serta di atas `mali-compiler` (`-9`) dan secondary `UnityMain`/`RenderBackend` (`-10`).
    2. `resolve_shader_compiler_policy()`: Pada `6+2` mengembalikan `(0b0011_1111, -9)` (sebelumnya `-10`).
    3. `game_on()` / `game_off()`: Simpan/pulihkan `/sys/module/workqueue/parameters/power_efficient` (`N` saat game) dan `/sys/module/ged/parameters/boost_extra` (`1` saat game); `dvfs_margin_value=100` tetap dipertahankan.
- **Verifikasi Nyata**:
  - **Build APK & `lynxd`**: `0` error (`lynxd` `1,928,824 B`, `APK` `12,145,284 B`, `assets/bin/lynxd` & `system/bin/lynxd` identik `87dd321f...`).
  - **Rust ARM64 On-Device Unit Tests (`H812X69801234567`, root)**: `subsystems::game::tests` **`24/24`** (`0.01s`) + `subsystems::zram::tests` **`3/3`** (`0.00s`) = **`27 passed; 0 failed`**.
  - **Live Verification (`Sol-Kernel-Virtues R1.250 #320`, `Enforcing`, `PID 4710/4846`)**: `THP_DIR=ABSENT_OK`, `compact_stall=0`, `compact_daemon_wake=0`, `allocstall=0`, `job_irq_throttle=0`, `pm_poweroff=1000000 25 0`, `lp_mem_pool_size` Group 6 = `48` (`96 MB`), `zram0/backing_dev=/dev/block/loop36` (`limit_en=1`, `writeback_limit=65536`), `SuSFS` aktif, `SD 182 MHz`, ART `speed` compile OK (Genshin & WuWa), `0` Oops/display/GPU fault.

### `7.0.0-RC644` (`versionCode: 1336`) & `LynxCompanion v3.4.230` — *2026-12-27*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,923,952 B`, `SHA256: 316eb725f0ce2039d45f6e3e84468e799a4fe2e7b646d15683f5b9c4e0ecb81a`, `lynxd v0.5.0 (7.0.0-RC644 rev=1336)` — dibangun ulang otomatis oleh `:app:buildHudCollector` dengan metadata `module.prop` `RC644/1336` final)
- **APK Companion**: `LynxCompanion v3.4.230` (`versionCode: 20261676`, `LynxKernelManager.apk` `12,142,018 B`, `SHA256: 73ad0f96df81882420ec750785043e66776be7fd6989d8975e04199c6aac81d9`) — membundel `assets/bin/lynxd` `316eb725...` & `assets/module/module.prop` `7.0.0-RC644/1336` sehingga tidak lagi menimpa daemon balik ke `RC642` (`137c8be9...`) saat aplikasi dibuka.
- **Commit Induk**: Branch `main` (`f0007ec9`, `7.0.0-RC643`)
- **Ringkasan Perubahan (UE4 `RHIThread` Anti-Eviction, `mali-compiler` `CPU 0–5 NI -10`, `pm_poweroff`/`DDR OPP 0` Re-Assert & Bounded Safe `ZRAM Writeback`)**:
  - **`native/lynxd/src/subsystems/game.rs`**:
    1. `is_gpu_submit_thread()` + Pass 1 `select_exclusive_tids()`: Memprioritaskan `RHIThread`/`UnityGfxDeviceW` (`vksubmit`/`vkworker`/`glworker`) di `CPU 7` di atas `RenderThread 1` bertick lebih tinggi.
    2. `resolve_shader_compiler_policy()`: Pada `6+2` (`high_non_reserved == 0`) mengembalikan `(0b0011_1111, -10)` (`CPU 0–5`, `NI -10`, di luar `CPU 6–7`).
    3. `game_on()` / `game_off()`: Simpan/pulihkan `pm_poweroff` (`/dev/lynx_orig_mali_pm_poweroff`, target `1000000 25 0`), panggil `ZramController::writeback_idle_and_huge()`, dan tegaskan ulang `DVFSRC` `MTK_PM_QOS_DDR_OPP == 0x0` di `optimize_pid()` (`extreme`/`performance`).
  - **`native/lynxd/src/subsystems/zram.rs` & `memory.rs`**:
    1. `can_arm_writeback()`, `ensure_writeback_backing_dev()` (`512 MB` `/data/adb/lynx/zram_wb.img`, UFS-only, `/data` free `>= 8 GB`, `MemAvailable >= zram_used + 768 MB`, `writeback_limit_enable=1`, `writeback_limit=65536` = `256 MB`, full rollback on error), dan `writeback_idle_and_huge()` (cooldown `180s`).
    2. Terhubung di `MemoryController::apply_ram()`.
- **Verifikasi Nyata**:
  - **Build ARM64 Release (`aarch64-linux-android`)**: `0` error (`1,923,952 B`).
  - **Rust ARM64 On-Device Unit Tests (`H812X69801234567`, root)**: `subsystems::game::tests` **`24/24`** (`0.01s`) + `subsystems::zram::tests` **`3/3`** (`0.00s`) = **`27 passed; 0 failed`**.
  - **Live Verification `Infinix Note 11S` (`H812X69801234567`, `Sol-Kernel-Virtues R1.248 #315`, `Enforcing`, `lynxd PID 5002/5310` pra-`v3.4.230` `89eea1bc...`)**: `backing_dev=/dev/block/loop36` (`/data/adb/lynx/zram_wb.img`), `writeback_limit_enable=1`, `writeback_limit=65536`, `comp_algorithm=lzo [lz4] lz4hc zstd`, `pm_poweroff=1000000 25 0`, uji `huge`/`idle`/`all` tanpa error & `0` AVC `lynxd`/`zram`/`loop`, `MountX` (`sdext2=1`, `kuro=9`, `mihoyo=54`, `hkrpg=81`), `SuSFS` aktif, `SD 91 MHz` (`FALL tap=16 len=32 ckgen=0`).
  - **Live Monitoring & `v3.4.230` Sync Fix (`lynxd PID 8410/8701`, SHA `316eb725...`)**: Sebelumnya APK `v3.4.229` menimpa `lynxd` balik ke `RC642` (`137c8be9...`) saat dibuka (tertangkap saat monitoring Genshin: `UnityMain` bertumpuk di `CPU 7`, `nvol=40,161/vol=35,454`, `mali-compiler` di `CPU 6 NI -8`, `IRQ 89 CPU 0=+114`; ZRAM Writeback tetap aktif `9,779` hal / `~38.2 MB`, `mali_fault=0`, `sd_data_err=0`, `allocstall=0`). Pasca-install `LynxCompanion v3.4.230` (`versionCode: 20261676`) + sinkronisasi `316eb725...`: membuka `com.noir.lynx` terverifikasi **tidak lagi menimpa** `lynxd`; 20s telemetry (`RC644`, foreground `com.rvext.patcher`/launcher): **`IRQ 89` `cpu4=+24,376` (`cpu0=+0`, `100%` murni `CPU 4`)**, `pm_poweroff=1000000 25 0`, `mali_fault=0`, `sd_data_err=0`, `allocstall=0`, Audio HAL jitter `-0.76/+0.77 ms` (uji ulang pin thread in-game menunggu game dibuka).

### `7.0.0-RC643` (`versionCode: 1335`) — *2026-12-27*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,914,280 B`, `SHA256: cc09be0048ab97f1ef8e7a7d576e72b7aa3c0e92614ebdc587adf94831d02e69`)
- **Commit Induk**: Branch `main` (`a465a190`, `7.0.0-RC642`)
- **Ringkasan Perubahan (Pemisahan Eksklusif `CPU 6` vs `CPU 7`, Anti-Wrap `IRQ 89` GPU & Fix `mmap_sem` *Priority Inversion*)**:
  - **`native/lynxd/src/subsystems/game.rs`**:
    1. `resolve_exclusive_slot_mask()`: Tetap menjaga `all_mask` selama *startup grace* 30 detik; pasca-grace pada SoC 2+ Big core (`reserved_mask.count_ones() >= 2`), memisahkan `MainGameLoop` (`1 << 6`) dan `RenderBackend` (`1 << 7`) agar CFS `wake_affine` tidak lagi menumpuk dua thread `nice -20` di `CPU 7`.
    2. `resolve_single_core_irq_mask()`: Menjaga IRQ GPU (`mali`/`kgsl`/`adreno`) berputar di lane `CPU 4..n` (`n >= 5`) atau `CPU 1..n` (`n >= 2`), menghilangkan wrap `(4+2)%6 = 0` untuk `IRQ 89` Mali JOB ke `CPU 0` (Boot/Wi-Fi/Timer/Audio HAL).
    3. `resolve_thread_target_nice()`: Mengompres spread `nice` intra-proses (`-10/-8/-7/-6/-2/+2`, menggantikan `-14/-12/-11/-10/0/+10`) untuk mencegah *priority inversion* `15×–135×` pada `mm->mmap_sem` write lock (tertangkap di trace ANR Wuthering Waves `/data/anr/temp_anr_3449351354480932961.txt`: `Thread-48` `NI 0` di `__arm64_sys_munmap` menahan `main`/`GameThread`/`RHIThread` di `do_page_fault` selama 5 detik).
    4. Menyinkronkan biner `lynxd` ke `system/bin/lynxd` & `LynxCompanion/app/src/main/assets/bin/lynxd`.
- **Verifikasi Nyata**:
  - **Build ARM64 Release (`aarch64-linux-android`)**: `0` error (`1,914,280 B`, `23.88s`).
  - **Rust ARM64 On-Device Unit Tests (`H812X69801234567`, root)**: `subsystems::game::tests` → **`23 passed; 0 failed; 0 ignored`** (`0.01s`).
  - **Live Verification `Infinix Note 11S` (`H812X69801234567`, `Sol-Kernel-Virtues R1.247 #313`, `lynxd PID 28271`)**:
    - **Genshin Impact (2m+ / `4,861` frame)**: `UnityMain` `UM=6/6` & `UnityGfxDeviceW` `UG=7/7` (100% sampel), rasio `nvol/vol` `UnityMain` turun **3.6×** (`135% → 37.8%`), `IRQ 89` `CPU 0 = +0` (`+328,094` di `CPU 4`), `AudioTrack` `Underruns = 0` (`FrmRdy 3776/3776`, raw mixer `partial=0 empty=0`), `87.7%` frame `30–60 FPS`, `0` GPU/display/SD error.
    - **Wuthering Waves (`PID 25170`)**: `GameThread` `CPU 6` (`NI -20`), `RHIThread` `CPU 7` (`NI -20`), distribusi `nice` terverifikasi `2× -20, 2× -6, 29× -2, 2× +2` (`0` thread `NI 0` / `NI +10`).
    - **MicroSD `.blk` Matrix (17 kombinasi, `41–47.7°C`) + 6 uji live**: mengonfirmasi default gaming `mq-deadline / ra=64 / max_sectors_kb=64` tetap paling seimbang (dipertahankan).

### `7.0.0-RC631` (`versionCode: 1323`) — *2026-12-26*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,857,040 B`, `SHA256: 8e1a116dcb765c04bd4438cc85b909d8667f673253a0b8f561812ccec4060621`)
- **Commit Induk**: Branch `main` (`ca20ab37`, `7.0.0-RC630`)
- **Ringkasan Perubahan (Universal Fix 1-Core `GameThread` Pinning & Startup Grace `30s` untuk UE4/5)**:
  - **`native/lynxd/src/subsystems/game.rs`**: Menambahkan `parse_proc_starttime_ticks()`, `parse_uptime_secs()`, `is_process_in_startup_grace(pid, 30.0)`, dan `resolve_exclusive_slot_mask()` agar `GameOptimizer::optimize_pid()` mempertahankan `all_mask` selama `30 dtk` pertama (sehingga `FAndroidMisc::NumberOfCores()` UE4/5 membaca `8 assignable cores` dan mengaktifkan `RHIThread`/`RenderThread 0`) serta tidak pernah mengunci `MainGameLoop` ke 1-bit mask setelah masa grace (`reserved_mask` jika `>= 2` core prime, atau `all_mask`), sambil tetap membiarkan `RenderBackend` matang memakai 1 core prime eksklusif pasca-grace. Menambahkan guard `worker_mask.count_ones() >= 2` dan grace check pada `promote_package_to_top_app()`.
  - Menambahkan 3 unit test baru: `parse_proc_starttime_handles_spaces_and_parens_in_comm`, `exclusive_slot_mask_keeps_all_cores_during_startup_grace`, dan `exclusive_slot_mask_never_pins_main_game_loop_to_single_core`.
  - Menyinkronkan biner `lynxd` ke `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`.
- **Verifikasi**:
  - **Build ARM64 Release (`aarch64-linux-android`)**: `0` warning, `0` error (`1,857,040 B`).
  - **Rust ARM64 Unit Tests (on-device `H812X69801234567`, root)**: `subsystems::game::tests` → `23 passed; 0 failed; 0 ignored` (`0.02s`).
  - **Live Verification `Infinix Note 11S` (`H812X69801234567`, `lynxd PID 8717`)**:
    - **Proof A (Wuthering Waves Clean GLES 3.2)**: `8 cores and 8 assignable cores`, `RHIThread=True`, `FAuxRHIThread=True`, `RenderThread 0=True`, `GameThread mask=c0 (6-7)`, `RHIThread mask=80 (7)`, layar login tajam penuh (`2,054,331 B`, blank hitam hilang total).
    - **Proof B (Wuthering Waves Vulkan 1.3.219 + 45-round `ev_jflip` direction-flip double-dash)**: `8 cores and 8 assignable cores`, `VulkanRHI will be used!`, `RHIThread=True`, `RenderThread 0=True`, `GameThread mask=c0 (6-7)`, `RenderThread mask=80 (7)`, **lulus 45/45 putaran** (`FINAL_PID=13468`, `100001=64`, `QIC_100001=18`, `ROT_ERR=0`, `VK_ERR=0`, `0` CVar `ConfigMonitor` ditolak; sebelumnya crash di putaran 34 saat `1 assignable core`).

### `7.0.0-RC608` (`versionCode: 1300`) & `LynxCompanion v3.4.211` — *2026-12-10*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,737,544 B`, `SHA256: A919CB0DDA49A0E065E952AF0D30DAC9F478E32675F9B12A8C6D88883B68F958`)
- **APK Companion**: `LynxCompanion v3.4.211` (`versionCode: 20261657`, `app-release.apk` / `LynxKernelManager.apk` `10,838,059 B`, `SHA256: E70A10D036E0E808E9D0130F1FBE8CC48091A3CCDAD1E00164BFCD0F940C9558`)
- **Commit Induk**: Branch `main` (`cdb9c54f`, `7.0.0-RC608` awal)
- **Ringkasan Perubahan (16 Peningkatan Efisiensi Daya, Low-End Universal, Kelancaran UI & Paritas 100% Standalone App-Only)**:
  - **Fase A–D (16 Peningkatan Low-End & Efisiensi Daya)**: Termasuk di commit dasar `cdb9c54f` (`apply_early_boot_art_props`, MGLRU `"7"`/`"y"` fallback + `min_ttl_ms=1000`, `cached_process_cap_for_tier_sdk`, ZRAM `lz4` + `page-cluster=0`, `schedtune.prefer_idle=1`, pembedaan tap vs swipe + `SchedulerGuardian`, Big `schedutil 1000/8000 us` Low-RAM/eMMC, isolasi `cpuset/background` ke `0-1`, debounce sentuh `60 ms` + jeda idle `12s`, karantina `oom>=500`, `blkio 1000:100` + eMMC `max_sectors_kb=128`, guard `/data < 10%` + idle charging maintenance `1x/24j`, gating ADPF `use_hint_manager` berbasis UCLAMP, deteksi `CLIENT` GLES / `color_saturation != 1.0`, terminasi `:hud` di luar game pada RAM `<= 4.5 GB`, nol-wakeup Screen OFF & deduplikasi notifikasi, serta optimasi scroll Dashboard).
  - **Paritas 100% Mode Standalone App-Only Non-Modul ([runner.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/runner.rs), [config_store.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/state/config_store.rs), [profile_state.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/state/profile_state.rs), [memory.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/memory.rs), [system.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/system.rs), [executor.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/apply/executor.rs), [LynxRepository.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxRepository.kt))**:
    - Menambahkan bootstrap otomatis pada `DaemonRunner::run()` saat `/dev/lynx_boot_applied` belum ada atau biner `lynxd` mengalami upgrade (`/dev/lynxd_running_ver` + `/dev/lynxd_running_meta`), sehingga perangkat **App-Only tanpa modul** tetap mengeksekusi `apply_early_boot_art_props()`, `SystemController::apply()`, `NetworkController::apply_balance()`, `ChargingRegulator`, `TouchPrecisionController`, `AdbController`, dan `MemoryController::apply_ram()`.
    - Menghindari pembuatan/penulisan ke `/data/adb/modules/Lynx/` saat modul tidak terpasang (`ConfigStore::resolve_config_path_with` & `ProfileStateManager::sync_config_json` fallback ke `/data/adb/lynx/config.json`).
    - Memperbaiki ekspor `PATH` Android (`/system/bin:/system/xbin:/vendor/bin`) di `DaemonRunner::ensure_android_path()`, `MemoryController`, `SystemController`, dan `LynxRepository.ensureDaemonRunning()` agar `getprop`/`setprop`/`device_config`/`settings` berjalan mulus saat daemon diluncurkan dari `libsu`.
    - Menambahkan `shouldRestartRunningDaemon()` + dukungan hotfix same-rev di `LynxRepository` untuk mengganti & merestart daemon usang di `/data/local/tmp/lynxd` secara otomatis serta mengarahkan output ke `/data/adb/lynx/lynxd.log`.
- **Verifikasi**:
  - **Rust ARM64 Unit Tests (on-device Redmi Note 7)**: 13 suite lulus (`40 passed; 0 failed`, `0.07s`).
  - **Android Gradle Unit Tests (`:app:testReleaseUnitTest`)**: `41 suites, 176 tests, 0 failures, 0 errors, 0 skipped` (termasuk uji `standaloneDaemonRestartDetectsStaleExeDeletedOrOlderRev` di [LowEndPowerEfficiencyPolicyTest.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/test/java/com/noir/lynx/data/LowEndPowerEfficiencyPolicyTest.kt)).
  - **Live Redmi Note 7 (`192.168.1.13:5555`, 100% App-Only tanpa modul)**: `LynxCompanion` otomatis mengekstrak `/data/local/tmp/lynxd`, mematikan daemon lama `2d 15j`, dan menjalankan `PID 20102` (`112 MB` RSS app, **0 proses `:hud`**, `0` crash/ANR). Parameter aktif terverifikasi: `CUR_MAX_CACHED_PROCESSES=16` (`device_config` & `settings` `16`), `heapgrowthlimit=192m`, `madvise_odex=16777216`, `background-dex2oat-threads=2`, `cpu-set=0,1`, `cpuset/background=0-1`, `stune/fg/prefer_idle=1`, `ro.sys.fw.bg_apps_limit=16`, `ro.lmk.thrashing_limit=100`. Uji live 3-round: `Launcher3` jank R2 turun `13.79% -> 3.16%` (`p99: 1100 ms -> 93 ms`), `com.noir.lynx` `11.55%` (`p50=5 ms`, R3 wake `HOT 306 ms`), dan WhatsApp cold launch membaik `13.68s -> 5.21s` (`workingset_refault` delta turun `+1.96M -> +1.67M`).
  - **Infinix Note 11S (`192.168.1.3:5555`)**: `lynxd 7.0.0-RC608` aktif (`PID 30207`) bersama `LynxCompanion v3.4.211` dalam sesi pemantauan pengisian daya terjadwal (`T+0s` 3% -> `T+20s` 5.55%, `5.04 A`, `43.0°C`).

### `LynxCompanion v3.4.210` (`7.0.0-RC607` — Companion UI/Tools Release) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.210` (`versionCode: 20261656`, `app-release.apk` / `LynxKernelManager.apk` `10,820,672 B`, `SHA256: F142B56E024593BEC89E427B652801F587EE612131DFFEA167BF44AC71D6C142`)
- **Commit Induk**: Branch `main` (`8df1a9c7`, `Lynx 7.0.0-RC607 (lynxd)`)
- **Ringkasan Perubahan**:
  - **Perbaikan Backend Tools, Flasher, Wakelock & Log (`FlasherManager.kt`, `LogDiagnosticsRepository.kt`, `LynxWakelockRepository.kt`, `LynxBatteryDiagnosticsRepository.kt`, `LynxGpuModels.kt`)**: Menghapus path hardcoded `/data/local/tmp/lynxd` & `/data/adb/modules/Lynx/system/bin/lynxd` dengan resolver dinamis `LynxSystemControlRepository.resolveNetworkBinary()`; memperluas jalur log daemon (`candidateDaemonLogPaths`) ke `/data/adb/lynx/lynxd.log`; menggabungkan entri wakelock duplikat (`aggregateWakelocks`, e.g. `eventpoll`); serta menghapus fallback kapasitas baterai palsu (`BatteryHealthStats` default `0` / tidak terukur saat register `charge_full` tidak diekspos kernel).
  - **Perombakan Hub Pusat Alat & 5 Subhalaman (`ToolsCategory.kt`, `ToolsTabContent.kt`, `BatteryLabSubscreen.kt`, `BenchmarkLabSubscreen.kt`, `FlasherSubscreen.kt`, `LogDiagnosticsSubscreen.kt`, `MediaCodecSubscreen.kt`)**: Menyingkat judul & subjudul kartu Hub serta TopBar (`Pusat Log & Forensik`, `Video & Codec VPU`) agar bebas pemotongan `...`; memperbaiki kontradiksi `Standby` vs `CHARGING` pada `IntelligentChargingPipelineCard`; memisahkan tab `Profiler & BLAST` vs `Suite & Riwayat` pada `BenchmarkLabSubscreen` dan mengganti fallback paket statis `com.HoYoverse.hkrpgoversea` menjadi pemilih aplikasi target; merapikan filter chip `Lynx Daemon` agar 4 filter tampil penuh tanpa terpotong (`Cha`) serta mengganti seluruh emoji UI/log dengan ikon vektor MD3 dan permukaan `surfaceContainerLow` / `BgSurfaceLowest`.
- **Verifikasi**: `:app:testReleaseUnitTest` lulus penuh (`40 suites`, `172 tests`, termasuk 4 test baru di `ToolsRepositoryPolicyTest.kt`, `0 failures`, `0 errors`, `0 skipped`); `:app:assembleRelease` sukses (`10,820,672 B`); verifikasi visual menyeluruh pada `emulator-5554` (`1080×2460`) untuk Tools Hub + seluruh 5 subhalaman (`/sdcard/Debug` tetap bersih `total 0`).

### `7.0.0-RC607` (`versionCode: 1299`) — *2026-12-10*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,730,400 B`, `SHA256: 9F6F88A9FCFA262B4AA8B8F0C7FEDDBF084A6DE788FAA665CC3C9E430053FA33`)
- **Commit Induk**: Branch `main` (`c9357f1c`, `Lynx 7.0.0-RC606 (lynxd)`)
- **Ringkasan Perubahan**:
  - **Bangun Deep-Sleep Instan Tanpa Ganggu C-State ([screen.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/screen.rs), [touch.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/touch.rs), [runner.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/runner.rs))**: Menambahkan `ScreenDetector::is_fast_node_awake()` (<0,05 ms tanpa fork `dumpsys`) dan `TouchDetector::take_wake_hint()` agar sentuhan pertama setelah layar menyala langsung membuka `SCREEN_SUSPENDED` untuk touch boost 0 ms, serta mempercepat polling node sysfs `CLOCK_MONOTONIC` saat `ScreenState::Off` menjadi `500 ms` (tetap tidur nol-wakeup selama S3 deep sleep, maksimal jeda `<=500 ms` saat bangun tombol).
  - **Perbaikan Leak `foreground/uclamp.min` & Staged Notification Drain ([wakeup.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/wakeup.rs))**: Menghapus snapshot-before-write pada cgroup `cpu.uclamp.min`/`schedtune` (menggantinya dengan pemulihan baseline deterministik + `SHARED_VENDOR_SNAPSHOTS`), menggabungkan `[LAUNCH-BOOST]` yang bertumpuk ke `[WAKEUP-BOOST]` aktif tanpa mereset generasi, serta menunda uncap `background`/`system-background` ke Stage 2 (`<=900 ms` pasca-bangun) agar Keyguard, SystemUI, dan Recents mendapat prioritas bersih lebih dulu.
  - **Pemulihan `120 Hz` Seketika Saat Bangun & Recents Multitask ([display.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/display.rs), [gpu.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/gpu.rs))**: Menambahkan `DisplayController::on_screen_wake()` pada transisi `ScreenState::On`, mengenali paket Launcher/Overview via `is_launcher_package()` sebagai sesi multitask untuk menahan `120 Hz` kinetik Recents dan menurunkan ambang GPU (`52/30/18`), serta memperpanjang `fluid_hold_ms` mode `balance` dari `350 ms` menjadi `700 ms`.
  - **Perlindungan Ulang SystemUI/Launcher & Tuning `balance` Harian ([runner.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/runner.rs), [cluster.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/cluster.rs), [device_tier.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/hardware/device_tier.rs))**: Memanggil ulang `shield_systemui()` & `shield_launcher()` saat bangun tidur, saat Launcher masuk foreground (dengan micro-burst `850 ms`), dan setiap `30` siklus (menghormati `game_boost_active`); menaikkan touch boost `balance` (`uclamp.min = 28%` UFS / `20%` Low-RAM/eMMC); menyelaraskan `schedutil` (`1000/3000 us` pada UFS); serta menurunkan `vm.swappiness` Classic-LRU 8GB+ UFS `balance`/`powersave` dari `60`/`50` menjadi `40` (tetap mempertahankan proteksi `80`/`70` untuk Low-RAM/eMMC).
- **Verifikasi**: `cargo test --no-run` & 4 suite unit test ARM64 on-device (`wakeup`, `display`, `device_tier`, `screen`) lulus (`16 passed; 0 failed`); `cargo build --release` sukses (`1,730,400 B`); live check pada Infinix X698 (`192.168.1.3:5555`) memastikan `lynxd` aktif (`fg/uclamp.min=0.00`, `bg/uclamp.max=35.00`, `sysbg/uclamp.max=85.00`, `swappiness=40`, `schedutil=1000/3000`, `SystemUI NI=-10/-16`, `NexusLauncher NI=-4/-10`, pasca `lynxd system wakeup-boost` kembali bersih ke `0.00` / `35.00`).

### `7.0.0-RC606` (`versionCode: 1298`) — *2026-12-10*
- **Daemon Native `lynxd`**: `aarch64-linux-android` release (`1,723,112 B`, `SHA256: 54271A1E6A43AE731CD1EB3A0BDBE21A64A9CFE8F6E5DF7D6BB08F355B6B24B2`)
- **Commit Induk**: Branch `main` (`758cf1e1`, `Lynx 7.0.0-RC605 / Companion v3.4.209`)
- **Ringkasan Perubahan**:
  - **Anti-Ping-Pong 90Hz Stabil untuk TikTok & Social Feed (`native/lynxd/src/subsystems/display.rs`)**: Mengunci feed video pendek (`is_social_feed`: TikTok/Reels/Shorts) ke frekuensi menengah stabil (`select_social_feed_steady_hz` = `90 Hz` pada panel 60/90/120Hz) dengan flag `STEADY_SOCIAL_HZ_LOCKED` agar `on_hardware_touch()` tidak menembak ulang `SurfaceFlinger 1035` bolak-balik ke `120Hz` saat swipe video — mencegah kedipan VFP di tengah pemutaran video sambil tetap menjaga guard anti-drift 10 detik dan mengembalikan mode Auto `60–120Hz` secara bersih saat keluar aplikasi.
  - **Higienitas Tulis `/proc/nvt_spi_speed` (`display.rs`)**: Mencocokkan string output asli kernel (`spi_hz=15000000 req=15000000`) via `.contains("15000000")` sehingga `lynxd` tidak lagi menulis ulang `/proc/nvt_spi_speed` secara berulang saat sudah berjalan di 15 MHz.
- **Verifikasi**: `cargo build --release --target aarch64-linux-android` sukses (`0` error); unit test `subsystems::display::tests` lulus penuh on-device (`6 passed; 0 failed`); biner `lynxd` baru terpasang & berjalan live pada Infinix Note 11S (`192.168.1.3:5555`).

### `7.0.0-RC605` (`versionCode: 1297`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.209` (`versionCode: 20261655`, `app-release.apk` / `LynxKernelManager.apk` `10,809,475 B`, `SHA256: 22BCB3CDAF5E714C65207C3C9524227F81C787BFEEA7A4CC4E0BD16136B53689`)
- **Commit Induk**: Branch `main` (`ad3b0c23`, dataset & pelabelan scene V5 dari `194e970d`)
- **Ringkasan Perubahan**:
  - **Visi AutoSkip V5 Terkalibrasi 60 Scene Nyata (`GenshinChoiceAndPickupVision.kt`, `GenshinSkipEngine.kt`, `GenshinBottomSceneVision.kt`, `tools/train_scene_classifier.py`)**: Pemisahan presisi Dialog vs Non-Dialog & Menu Fullscreen/Asimetris NPC (`SceneType.NPC_SERVICE_MENU`) dengan dukungan dialog redup (`dimmedDiscCount` + `speakerGold` / `subtitleWhiteRows` + kontras gelap) yang memblokir false-positive di seluruh menu Genshin (`map`, `inventory`, `character`, `handbook`, `events`, `battlepass`, `wish`, `quest`, `paimon`, `achievement`, `mail`, `shop`, `settings`, NPC/Craft/Patung) serta throttling adaptif `screencap` saat battle (`320 -> 750 -> 1400 -> 2200 ms`).
  - **Pilihan Opsi Dialog Presisi Bertingkat `#1–#5` & `Bawah` (`selectChoiceByRank`, `GenshinSkipRunner.kt`, `HudPreferences.kt`)**: Mendukung hingga 5+ pilihan dialog secara deterministik dari atas ke bawah (atau opsi terbawah) dengan pengamanan clamping jumlah pilihan yang tampil.
  - **Turunan Baru: Auto Pick-Up Loot Open-World (`evaluateOpenWorldPickups`, `resolvePickupTapTarget`)**: Mengambil drop item berwarna di Open-World secara otomatis (termasuk opsi `Collect All` via tap ruang aman di atas tumpukan drop murni), namun menolak ikon monokrom prompt NPC/Craft/Patung/Waypoint serta menghindari blind-tap saat tumpukan bercampur dengan NPC.
  - **Pemilih Kategori SS Diagnostik Sidebar (`HudSceneDiagnostics.kt`, `HudTools.kt`)**: Penambahan selector 3 kategori (`Dialog`, `Non-Dialog`, `Pick-Up`) pada panel diagnostik & sidebar agar snapshot tersortir otomatis beserta label JSON `user_label`.
- **Verifikasi**: `tools/train_scene_classifier.py --evaluate` lulus 60/60 (`100.0%` Dialog vs Non-Dialog & `100.0%` Pick-Up vs Non-Loot); parity `strings.xml` (`values`, `values-en`, `values-id`) 5.734 key sinkron (`0` selisih); `:app:testReleaseUnitTest :app:assembleRelease` lulus penuh (`39 suites`, `168 tests`, `0 skipped`, `0 failures`, `0 errors`); deployed ke `192.168.1.3:5555` (Infinix X698) & `192.168.1.13:5555` (Redmi Note 7 app-only).

### `7.0.0-RC604` (`versionCode: 1296`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.208` (`versionCode: 20261654`, `app-release.apk` / `LynxKernelManager.apk` `10,770,685 B`, `SHA256: 65384769E0591289130F8DD4FB6BAFC1F2EFAD9E55429F04549D1464D473C477`)
- **Commit Induk**: Branch `main` (`0859bd81`, `Lynx 7.0.0-RC603` / `Companion v3.4.207`)
- **Ringkasan Perubahan**:
  - **Editor Skala Animasi 2 Desimal via Ikon Pensil (`SystemDevOptsTab.kt`, `LynxDevOptsRepository.kt`, `native/lynxd/src/subsystems/devopts.rs`)**: Menggantikan 18 tombol grid skala animasi terpisah dengan kapsul nilai + ikon pensil (`0.00–10.00x`, presisi 2 desimal), lengkap dengan modal input angka langsung, tombol mikro `-0.05/+0.05`, slider halus, serta 8 preset desimal cepat yang konsisten di UI dan `lynxd`.
  - **Akurasi Deep Sysfs & Uji Path Manual (`LynxDeepTunableRepository.kt`, `LynxDeepTunableMetadata.kt`, `scanner.rs`, `DeepTunableItemCard.kt`)**: Mengutamakan biner native `lynxd`/`liblynxhud.so` untuk pemindaian sysfs, mencegah klasifikasi boolean keliru pada node integer (`sched_rt_*`, `sched_rr_timeslice_ms`, `sched_pelt_multiplier`), menampilkan kartu hasil `Uji Path` (`manualInspectResult`) dengan tombol tutup, serta merapikan partisi 100% filter kategori node.
  - **Perombakan MD3 Tab Sistem, Kernel & Kartu Hub (`SystemSubscreen.kt`, `CustomScriptManagerCard.kt`, `DmesgViewerCard.kt`, `TuningTabContent.kt`)**: Menghilangkan duplikasi kontrol Opsi Dev dari Tab Sistem via pintasan terarah dan hydration guard anti-flash, menghapus pemotongan `.take(12)` pada Uptime kernel, mengganti chip emoji dmesg dengan ikon vektor MD3, menambah dialog konfirmasi sebelum menjalankan skrip root, serta menyempurnakan badge kartu Hub agar judul tidak terpotong.
- **Verifikasi**: `cargo check --tests --offline` lulus; `:app:assembleRelease :app:testReleaseUnitTest` lulus penuh (`39 suites`, `164 tests`, `0 skipped`, `0 failures`, `0 errors`); seluruh 12 skenario visual & interaksi Subsystem/Opsi Dev terverifikasi langsung pada `emulator-5554`.

### `7.0.0-RC603` (`versionCode: 1295`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.207` (`versionCode: 20261653`, `app-release.apk` / `LynxKernelManager.apk` `10,752,106 B`, `SHA256: 8EBD635B088E010E176633B0F1D1C84B434C7983A0C9EB2305F8516E0448CEB1`)
- **Commit Induk**: Branch `main` (`b7f70a9a`, `Lynx 7.0.0-RC602` / `Companion v3.4.206`)
- **Ringkasan Perubahan**:
  - **Akurasi Telemetri Audio & LE Audio (`LynxSystemControlRepository.kt`)**: Menghapus pemotongan `.take(28)` pada `cleanBuildTag` agar nama build perangkat tampil penuh; memisahkan pembacaan `persist.lynx.audio.le_audio_lc3` dan fallback `bluetooth.profile.bap.unicast.client.enabled` dari properti statis `ro.bluetooth.leaudio_offload.supported`.
  - **Perombakan UI MD3 `AudioSubscreen.kt` (Tab Pipeline, Bluetooth, & GSI & HAL)**: Menyeragamkan kartu, badge `CircleShape` (`AudioStatusPill`), dan ubin telemetri MD3 dalam bahasa Indonesia tanpa teks terpotong, menyertakan status node ASoC PMDown secara jujur, serta menyembunyikan kartu `Kompatibilitas HAL Vendor` ketika tidak relevan pada perangkat non-QCOM/non-MTK.
  - **Perombakan `AudioHapticTab.kt` & Kartu Hub (`TuningTabContent.kt`)**: Grid chip preset haptic seimbang, panel status non-sysfs `Vibrator Dikelola Android AIDL HAL` dengan tombol **Uji Getar Sistem** + **Pindai Ulang Driver**, serta penyelarasan badge status kartu `Audio & Haptic` pada Pusat Tuning.
- **Verifikasi**: `:app:assembleRelease :app:testReleaseUnitTest` lulus penuh (`39 suites`, `162 tests`, `0 skipped`, `0 failures`, `0 errors`); seluruh 7 skenario tampilan Audio & Haptic terverifikasi bersih di `emulator-5554`.

### `7.0.0-RC602` (`versionCode: 1294`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.206` (`versionCode: 20261652`, `app-release.apk` / `LynxKernelManager.apk` `10,750,721 B`, `SHA256: D75275945CCB7EBA9EC1688E1C4323551FF0BDF6A19848976DD48A6A49BE9493`)
- **Commit Induk**: Branch `main` (`bb4b4a59`, `Lynx 7.0.0-RC601` / `Companion v3.4.205`)
- **Perubahan Terverifikasi**:
  - **Penghapusan Kedip Status Aktif-lalu-Mati & *Reload* Berulang Lintas-Halaman**: Mengubah default `false` yang jujur pada [LynxModels.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxModels.kt) (`NetworkConfig`, `AudioConfig`, `DisplayTouchConfig`), [LynxStateParser.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxStateParser.kt), dan `isPrintkSilent` di [LynxGpuModels.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxGpuModels.kt) (serta menambahkan flag `isCpuHydrated`, `isGpuHydrated`, `isThermalHydrated`, `isSystemHydrated`); melindungi state kernel yang sudah terhidrasi dari penimpaan `refreshState()` di [LynxViewModelTelemetry.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelTelemetry.kt); melengkapi pra-hidrasi Stage 2 di [LynxViewModel.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModel.kt); dan memasang *hydration guard* pada perpindahan tab serta entri subsistem di [LynxViewModelTabsAndSystem.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelTabsAndSystem.kt), [LynxViewModelModuleActions.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelModuleActions.kt), [LynxViewModelStorageThermal.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelStorageThermal.kt), [TuningTabSubscreenPagers.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/TuningTabSubscreenPagers.kt), [NetworkSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/network/ui/NetworkSubscreen.kt), [AudioSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/audio/ui/AudioSubscreen.kt), [CpuSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/cpu/ui/CpuSubscreen.kt), [GpuSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/gpu/ui/GpuSubscreen.kt), dan [ThermalSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/thermal/ui/ThermalSubscreen.kt).
  - Menambahkan unit test regresi [LynxStateParserDefaultsTest.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/test/java/com/noir/lynx/data/LynxStateParserDefaultsTest.kt).
- **Verifikasi Build & Uji**:
  - `:app:assembleRelease :app:testReleaseUnitTest`: `39` suites, `162` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji transisi instan pada AVD `emulator-5554` (`v3.4.206`) ke tab `Kernel & TCP`: status seluruh switch langsung akurat sejak frame animasi awal tanpa kedip aktif-lalu-mati; `/sdcard/Debug` bersih (`total 0`).

### `7.0.0-RC601` (`versionCode: 1293`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.205` (`versionCode: 20261651`, `app-release.apk` / `LynxKernelManager.apk` `10,749,932 B`, `SHA256: 59B28CF4A32750AC653B5229EEFC553CA2E531C9D985FC7EECDFE5C758FA1BE4`)
- **Commit Induk**: Branch `main` (`b1529462`, `Lynx 7.0.0-RC600` / `Companion v3.4.204`)
- **Perubahan Terverifikasi**:
  - **Perbaikan Status Ping, Fallback TCP & Pemisahan `RPS/XPS` (`lynxd` + Repository + ViewModel)**: Memisahkan flag `hasPingResult` dan `probeMethod` pada [LynxModels.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxModels.kt) serta [LynxSystemControlRepository.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxSystemControlRepository.kt) agar status RTT tidak menampakkan `"Timeout"` merah palsu sebelum ping diuji; menambahkan fallback TCP port `853` saat ICMP echo diblokir NAT/firewall serta mengekspor `"rps_active"` + handler khusus `"rps_only"` di [network.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/network.rs) dan [LynxViewModelThermalNetwork.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelThermalNetwork.kt) agar pengaturan RPS CPU tidak mengubah pilihan Qdisc secara diam-diam.
  - **Perombakan Total UI MD3 Wi-Fi & Network Engine (Anti-Truncate Multi-Opsi)**: Merombak [NetworkOverviewCards.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/network/ui/NetworkOverviewCards.kt) (bar status driver HAL utuh bebas elipsis, 3 aksi utama ringkas, **Mode Jaringan Cepat** horizontal 3 pil hemat ruang, dan `FlowRow` pada sheet interface), [NetworkTuningCards.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/network/ui/NetworkTuningCards.kt) (grid TCP bebas ruang kosong pada jumlah ganjil, bar 3 pil Qdisc seimbang anti-yatim, pemisahan label Private DNS tanpa duplikasi `Otomatis`, dan pilihan port ADB bersih tanpa himpitan teks), [PrivateDnsCatalogSheet.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/network/ui/PrivateDnsCatalogSheet.kt) (chip kategori `FlowRow` bebas pemotongan dan pembungkus hostname DoT 2 baris), [NetworkSpeedtestSheet.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/network/ui/NetworkSpeedtestSheet.kt), serta [TuningTabContent.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/TuningTabContent.kt).
  - Sinkronisasi biner `lynxd` (`SHA256: E39E59429EB90BE7E7D8D4520D1ED7F158936292328A29714607196534D3C024`).
- **Verifikasi Build & Uji**:
  - `cargo test --no-run` pada `lynxd`: lulus tanpa error.
  - `:app:assembleRelease :app:testReleaseUnitTest`: `38` suites, `160` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji visual langsung APK Release `v3.4.205` pada AVD `emulator-5554` (Magisk) mencakup Kartu Hub `Wi-Fi & Network Engine`, Tab `Monitor` sebelum & sesudah uji ping, Sheet Daftar Interface, Tab `Kernel & TCP`, Tab `DNS & ADB`, serta Sheet Katalog 18 DNS; `/sdcard/Debug` bersih (`total 0`).

### `7.0.0-RC600` (`versionCode: 1292`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.204` (`versionCode: 20261650`, `app-release.apk` `10,738,020 B`, `SHA256: BDB2D545DD28D8800BA44C7BCAD3A36F2BC9120511055812B5DF93B3ADC75EFF`)
- **Commit Induk**: Branch `main` (`5ebd1f9a`)
- **Perubahan Terverifikasi**:
  - **Overhaul 4 Fase Efisiensi Harian, Wakeup/App-Launch Burst, Tiering Low-RAM/eMMC & Clean Game Exit (`lynxd` + Modul)**:
    - *Fase 1 (Efisiensi Harian, Keamanan & Notifikasi Zero-Delay)*: Lingkup `sched_util_clamp_min=0` global di Balanced/Powersave dengan floor terisolasi di cgroup `top-app`, pertahankan EAS `schedutil`/`walt` di Powersave (hilangkan bottleneck governor `powersave`), perbaikan `ABS_MT_TRACKING_ID == -1` pada [touch.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/touch.rs), penghapusan KSM/RCU expedited/panic=0, batas Doze aman (1h/2h), pembatasan `adb_keepalive` & `httpd` menjadi opt-in, penghapusan auto-wipe `/data/local/tmp` & vacuum live SQLite, pengetatan whitelist proses penting (`gms`, `whatsapp`, `telegram`, `signal`, `line`, `shopee`, launcher) pada eviksi/sanitiser, pembersihan `applist_perf.txt`/`rules.rs`, serta perbaikan batas IPv6/TFO/TCP sync retries & MTU/GRO di [network.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/network.rs).
    - *Fase 2 (Wakeup Burst, App-Launch Boost & Overhead Daemon Rendah)*: Implementasi `wakeup_boost` non-blocking & `app_launch_boost` di [wakeup.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/wakeup.rs) dengan snapshot/restore penuh seluruh node `stune`, `uclamp`, WALT `upmigrate`, dan GPU pulse; cache `CACHED_CPU_CAP` & `OnceLock` untuk `zygote_guard`, single-pass `/proc` scan di `detector.rs`, true LRU di `cache.rs`, symlink `/data/local/tmp/lynxd_{telemetry,status}.json -> /dev/lynxd_*.json` di [runner.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/daemon/runner.rs) & pembacaan `/dev/` langsung di [LynxTelemetryReader.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxTelemetryReader.kt), serta pemulihan bersih `throttle_noisy_helpers_for_game(None, false)` & `shield_systemui()` saat keluar game.
    - *Fase 3 (Tiering Universal, eMMC, ZRAM, LMKD & Kapabilitas)*: Klasifikasi kluster CPU berdasarkan peringkat `max_freq` & penghapusan injeksi clock OC hardcoded di [capability.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/hardware/capability.rs), isolasi deteksi `has_mountx_sd` agar hanya aktif jika bind MountX nyata berjalan, penambahan `compute_min_free_kbytes_for_storage` & `dirty_bytes_caps` eMMC di [device_tier.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/hardware/device_tier.rs), penyesuaian `mq-deadline`/RA `64`/`32` KB & WBT `15ms` eMMC di [storage.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/hardware/storage.rs), penulisan berurut `queue/scheduler` sebelum `iosched/*` & proteksi `fsync_enabled=1` di [translator.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/hardware/translator.rs), penyelarasan `lmkd_policy_for_ram` + eviksi berurut `oom_score_adj` di [memory.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/memory.rs), prioritas ZRAM `-p 100` dengan rollback di [zram.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/zram.rs), serta guard `/data/swap` `-p 1` pada eMMC di [swap.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/swap.rs).
    - *Fase 4 (Game Engine, Executor & Verifier)*: Skala floor GPU berbasis tier & penghapusan `am kill-all` + skip AOT `dex2oat` tengah game pada perangkat `<=4.5GB`/eMMC serta pemulihan penuh node MTK/QCOM/F2FS pada `game_off()` di [game.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/subsystems/game.rs), pengaktifan `boost_ddr_peak(true)` pada Extreme di [executor.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/apply/executor.rs), dan sinkronisasi ekspektasi [verifier.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/profile/verifier.rs).
  - Sinkronisasi biner `lynxd` (`1,709,472 B`, `SHA256: 24286887B88F0CF9CB37C24AA3E91009D714B20DDF14114AD6F84B68EF61F655`).
- **Verifikasi Build & Uji**:
  - `cargo test --target x86_64-pc-windows-msvc`: `204 passed, 0 failed, 0 skipped`.
  - `:app:assembleRelease`: `BUILD SUCCESSFUL` (`79` tasks, APK `10,738,020 B`).

### `7.0.0-RC599` (`versionCode: 1291`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.203` (`versionCode: 20261649`, `app-release.apk` / `LynxKernelManager.apk` `10,697,058 B`, `SHA256: AF84D846860D06D6AB845DC9AD5E2BF1F779C96DFAC22A46DA31645B041273BA`)
- **Commit Induk**: Branch `main` (`813ae35c`, `Lynx 7.0.0-RC598` / `Companion v3.4.202`)
- **Perubahan Terverifikasi**:
  - **Perbaikan Telemetri & Sinkronisasi Battery/Charging**: Menghapus fallback suhu palsu `"38.0"` dengan membaca `BatteryManager.EXTRA_TEMPERATURE` + `EXTRA_PLUGGED` di [LynxTelemetryReader.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxTelemetryReader.kt) & [LynxTelemetryMapper.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxTelemetryMapper.kt), memperbaiki probe `online` multi-rail di [LynxBatteryTelemetryRepository.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxBatteryTelemetryRepository.kt), menyinkronkan `custom_limit_current_ma` hingga `25000 mA` di [main.rs](file:///E:/Data/GitHub/Lynx/native/lynxd/src/main.rs), [ChargingRepository.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/data/ChargingRepository.kt), & [LynxViewModelBattery.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelBattery.kt), serta menormalisasi pembacaan `charge_counter` pada [LynxBatteryInfoStatsRepository.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxBatteryInfoStatsRepository.kt) agar anomali counter tidak melampaui kapasitas penuh.
  - **Perombakan Total Battery & Charging (`2 Tab`: `Pengisian Daya`, `Informasi Baterai`)**: Menambahkan deteksi kapabilitas kernel non-destruktif [ChargingCapabilityDetector.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/hardware/ChargingCapabilityDetector.kt) dan resolver tunggal [ChargingUiStateResolver.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/model/ChargingUiStateResolver.kt), menyeragamkan `ChargingLiveTelemetryHeroCard` + baris 4 pil mode horizontal di [FastChargingControlCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/ui/FastChargingControlCard.kt) & [ChargingSparklineWaveform.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/ui/ChargingSparklineWaveform.kt), merombak [BatteryProtectionCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/ui/BatteryProtectionCard.kt) dengan grid preset Auto-Cut anti-scroll + *Smart Tapering* + laci batas suhu & sel `1S/2S`, menyelaraskan kartu Hub [TuningTabContent.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/TuningTabContent.kt) & [TuningTabSubscreenPagers.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/TuningTabSubscreenPagers.kt), serta memoles Tab 1 di [BatteryHardwareCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/ui/BatteryHardwareCard.kt) & [BatteryRuntimeCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/battery/ui/BatteryRuntimeCard.kt).
  - Sinkronisasi biner `lynxd` (`SHA256: B1DF01560E39D5041E6F366281AE5F081D535585496C05183F840A9B8031EA03`).
- **Verifikasi Build & Uji**:
  - `:app:assembleRelease :app:testReleaseUnitTest`: `38` suites, `160` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji visual langsung APK Release `v3.4.203` pada AVD `emulator-5554` (Magisk) mencakup Kartu Battery & Charging di Tuning Hub, Tab `Pengisian Daya` (Hero MD3, 4 pil mode, kartu proteksi + laci Cutoff & sel `1S/2S`), dan Tab `Informasi Baterai` (Runtime + SoH/Muatan Tersisa/Fuel Gauge); `/sdcard/Debug` bersih (`total 0`).

### `7.0.0-RC598` (`versionCode: 1290`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.202` (`versionCode: 20261648`, `app-release.apk` / `LynxKernelManager.apk` `10,682,554 B`, `SHA256: FFDACB0B5355F395E9DE0F9065E51ABE98BE389578E3AB94928151EF4EACECA6`)
- **Commit Induk**: Branch `main` (`da7ae8df`, `Lynx 7.0.0-RC597` / `Companion v3.4.201`)
- **Perubahan Terverifikasi**:
  - **Sinkronisasi State & Eksekusi Atomik Thermal**: Menyelaraskan default batas trip point `custom_temp_limit_c` ke `52°C`, mem-parsing `mode`, `hardware_safety_dominant`, dan memulihkan `thermal.anti_dimming` di [LynxStateParser.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxStateParser.kt) & [LynxViewModel.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModel.kt), menambahkan *single source of truth* `resolveThermalEngineMode()` di [LynxModels.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/data/LynxModels.kt), serta menyatukan perubahan profil ke `applyThermalPresetAtomically()` di [LynxViewModelThermalNetwork.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/LynxViewModelThermalNetwork.kt).
  - **Perombakan Total Thermal & Anti-Throttling (`2 Tab`: `Mode & Proteksi`, `Vendor & Sensor`)**: Menyeragamkan [ThermalHeroCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/thermal/ui/ThermalHeroCard.kt) dengan gaya MD3 `CpuDashboardHeroCard`/`GpuStatusHeroCard`, merombak [ThermalSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/thermal/ui/ThermalSubscreen.kt) menjadi baris 4 pil horizontal + grid trip point `3×2` anti-clipping, menjadikan label mitigasi OEM & Tuning Hub dinamis berdasarkan `ThermalCapabilities` di [TuningTabContent.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/ui/TuningTabContent.kt), merombak matriks sensor berbasis `ThermalZoneClassifier.classifyDomain`, serta menambahkan ringkasan *baseline safety* `ThermalProfileManager.resolveActiveProfile()` di [VendorThermalCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/thermal/ui/VendorThermalCard.kt).
  - Sinkronisasi biner `lynxd` (`SHA256: CD004AD0F5974B8C5F12CA86E0DABA189BEEB9230F7DE27954D57DF687695CC8`).
- **Verifikasi Build & Uji**:
  - `:app:assembleRelease :app:testReleaseUnitTest`: `37` suites, `155` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji visual langsung APK Release `v3.4.202` pada AVD `emulator-5554` (Magisk) mencakup Kartu Thermal di Tuning Hub, Tab `Mode & Proteksi` (Hero, 4 pil mode, grid trip `3×2`, toggle mitigasi OEM & Anti-Dimming), serta Tab `Vendor & Sensor` (baseline profil SoC, filter domain sensor, kartu sensor 2 kolom); `/sdcard/Debug` bersih (`total 0`).

### `7.0.0-RC597` (`versionCode: 1289`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.201` (`versionCode: 20261647`, `app-release.apk` / `LynxKernelManager.apk` `10,677,078 B`, `SHA256: E6D9DAA93B9144B4B75D56810D1687A81B75010CD2CBDC229BDB05869B499B7E`)
- **Commit Induk**: Branch `main` (`d23f82ef`, `Lynx 7.0.0-RC596`; berlanjut dari rilis UI `aa431bc5` / `Companion v3.4.200`)
- **Perubahan Terverifikasi**:
  - **Pemisahan Domain Arsitektur**: Memindahkan Tab **Lab (`Performance Lab — Frame Recorder`)** dari **GPU & Display** ke **Tools (`Lab Benchmark & Frame`)** di [BenchmarkLabSubscreen.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/benchmark/ui/BenchmarkLabSubscreen.kt), serta memindahkan fitur injeksi **Zygisk Deep Unlocker v3** + **Buka Limit FPS Game** ke modul baru **`Game Unlocker & FPS Boost`** di **Lynx Add-ons** ([AddonGameUnlockerDetail.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/hud/ui/AddonGameUnlockerDetail.kt) & [HudAddonSettings.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/hud/ui/HudAddonSettings.kt)).
  - **Perombakan Total GPU & Display (`3 Tab`: `GPU`, `Layar`, `Info`)**: Menambahkan `GpuStatusHeroCard` di Tab 0 ([GpuHeroCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/gpu/ui/GpuHeroCard.kt)), merombak `GpuQuickProfilesCard` menjadi baris 4 pil horizontal anti-terpotong ([GpuQuickProfilesCard.kt](file:///E:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/gpu/ui/GpuQuickProfilesCard.kt)), merampingkan `GpuMasterTunerCard` & `DisplayHeroCard`, menyeragamkan palet monokrom MD3 + kontras *border* pada `DisplayRefreshRateTouchCard`, meratakan tinggi baris 2 kolom *Matriks Kapabilitas Vulkan & Hardware* di Tab `Info`, serta menyederhanakan `LynxGpuDisplayComponents.kt` menjadi kontrol driver AOSP murni + pintasan ke Add-ons.
  - Sinkronisasi biner `lynxd` (`SHA256: 22AD1BB00F34239E5BE52947CED22981E70195F8232CEE0C2E837D23D4EC35FF`).
- **Verifikasi Build & Uji**:
  - `:app:assembleRelease :app:testReleaseUnitTest`: `37` suites, `155` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji visual langsung APK Release `v3.4.201` pada AVD `emulator-5554` (Magisk `v31.1`) meliputi Tab `GPU` (hero, profil cepat, clock, 3 akordeon), `Layar`, `Info`, `Lynx Add-ons → Game Unlocker & FPS Boost`, dan `Tools → Lab Benchmark & Frame`; `/sdcard/Debug` dibersihkan (`total 0`).

### `7.0.0-RC595` (`versionCode: 1287`) — *2026-12-10*
- **APK Companion**: `LynxCompanion v3.4.200` (`versionCode: 20261646`, `app-release.apk` / `LynxKernelManager.apk` `10,650,885 B`, `SHA256: 15D525BE02F1E7A06530CC9985E304B0715B87EBCC386DC6EA98A6D441BD8B44`)
- **Commit Induk**: Branch `main` (`137ad20b`, rilis `7.0.0-RC594` / `Companion v3.4.199`)
- **Perubahan Terverifikasi**:
  - Perbaikan pemisahan kontras & hierarki kotak bertumpuk (*nested containers*) pada layar **CPU Performa**: mempertegas *border* `0.7–1.2 dp` dan diferensiasi elevasi *surface* antara kartu induk (`surfaceContainerLow`), sel metrik/grid selector (`BgSurfaceLowest`), tombol/pil non-aktif (`surfaceContainerHigh`), serta menyingkirkan kotak bertumpuk pada `Clock Puncak` & `Kontrol Daya` menjadi metadata *inline* di bawah pembatas tipis.
  - Perbaikan sinkronisasi status lencana kesehatan CPU pada `CpuDashboardHeroCard`: menangani `CpuHealthQuality.WARM` menjadi `"Hangat"` (`>= 65°C`) atau `"Beban Padat"` sehingga tidak lagi menampilkan teks `"Optimal"` berwarna kuning saat suhu sejuk namun beban CPU sesaat tinggi.
  - Sinkronisasi biner `lynxd` (`SHA256: 0E78619BC4F1B0F3AB6AF868E5AE3247891C08BA9125940D96614B72739AB748`, identik pada `native/lynxd`, `system/bin/lynxd`, `assets/lynxd`, dan `assets/bin/lynxd`).
- **Verifikasi Build & Uji**:
  - `:app:assembleRelease :app:testReleaseUnitTest`: `37` suites, `155` tests, `0` failed, `0` skipped (`BUILD SUCCESSFUL`).
  - Uji visual langsung APK Release `v3.4.200` pada AVD `emulator-5554` (Magisk `v31.1`) dengan verifikasi tangkapan layar pada Tab Performa (atas, kluster expanded, platform expanded), Tab Sistem (expanded), dan Tab Monitor; perangkat fisik tidak disentuh dan `/sdcard/Debug` AVD dibersihkan.

### `7.0.0-RC594` (`versionCode: 1286`) — *2026-12-09*
- **APK Companion**: `LynxCompanion v3.4.199` (`versionCode: 20261645`, `app-release.apk` / `LynxKernelManager.apk` `10,650,420 B`, `SHA256: 829C3E0FCB0BA9BE5064C16335C35E43754CF1BAF5744C7217E5394858E689D2`)
- **Commit Induk**: Branch `main` (`68121d55`, rilis `7.0.0-RC593` / `Companion v3.4.198`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik di 4 lokasi)**:
  - `SHA256`: `90C2109F95B21D23EA5F7B7315B033AB641C3084987C45FA79E8D19E62C0DC83` (`1,680,872 B` pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`)
- **Perubahan Nyata (`feature/cpu/ui/`, `module.prop`, `app/build.gradle.kts`)**:
  - **Penataan Psikologis & Tone MD3 Tab Performa (`CpuSubscreen.kt`, `CpuOverviewCards.kt`, `CpuTuningCards.kt`, `CpuClusterCard.kt`, `PlatformHardwareEngineCard.kt`, `CpuSchedLoadBoostCard.kt`)**:
    - Menghilangkan warna peringatan oranye (`AccentOrange`) yang berlebihan dan duplikasi tombol reset pada penyesuaian lokal dengan konsolidasi strip status `secondary`/`secondaryContainer` (`Selaraskan`), sambil menjaga pembedaan risiko khusus mode `Ekstrem`.
    - Menerapkan hierarki permukaan 3 lapis (`surfaceContainer` untuk kartu hero dengan metrik utama `Suhu CPU` & `Beban Total`, `primaryContainer`/`onPrimaryContainer` untuk pil aktif lintas tema Terang/Gelap, serta kartu lanjutan netral saat tertutup).
    - Memisahkan zona harian vs lanjutan (`Kluster Prosesor`, `Kontrol Silikon & Platform`), menambahkan badge `Sensitif Suhu` sebelum kontrol plafon/termal di `PlatformHardwareEngineCard`, dan merapikan ubin diagnostik driver/sysfs.
  - **Tab Sistem & Monitor (`CpuUnifiedSystemCard.kt`, `CpuUnifiedSystemAccordions.kt`, `CpuHardwareMonitorCard.kt`, `CpuTopologyAndVerification.kt`)**:
    - Mengubah label zona slider responsivitas di Tab Sistem menjadi `Santai | Normal | Sigap | Instan` agar tidak bertabrakan istilah dengan Mode Cepat di Tab Performa, serta menetralkan tombol reset seksi dari merah destruktif ke tonal netral.
    - Menyelaraskan warna grafik gelombang Bezier & bar beban inti Tab Monitor mengikuti kategori beban aktual, mengubah status inti idle dari `Parkir` merah menjadi `Tidur` netral, dan menaikkan keterbacaan label kecil ke `11.sp`–`12.sp`.
- **Verifikasi Nyata**:
  - `:app:assembleRelease` + `:app:testReleaseUnitTest` (`BUILD SUCCESSFUL in 4m 6s`, `37` suite / `155` unit test lulus, `0` skipped, `0` failed, `0` errors).
  - Menjaga seluruh perubahan sebelumnya pada `origin/main` (`68121d55`) tetap sinkron; instalasi ke perangkat fisik `Infinix X698` dilewati sesuai arahan pengujian AVD.

### `7.0.0-RC580` (`versionCode: 1272`) — *2026-12-08*
- **APK Companion**: `LynxCompanion v3.4.185` (`versionCode: 20261631`, `app-release.apk` `10,634,461 B`, `SHA256: 8A4B1D9A2D62ACE53FB01B8E32811C346E67B8970AF9D7E8714E20F91990E551`)
- **Arsip Modul**: `dist/Lynx-v7.0.0-RC580.zip` (`11,201,710 B`, `SHA256: EAF72AA7891A8970A9FCE54517DF439E9D600EEB72BF5745D7C4BA4F9A0F31B8`)
- **Commit Induk**: Branch `main` (`d11c2ea4`, rilis `7.0.0-RC579`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik di 4 lokasi + perangkat)**:
  - `SHA256`: `BB41D5F27F34CB2041C1698E66D0A0CC8840956CAA2E975A7A58EB5F8FE5E820` (`1,672,200 B` pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`)
- **Perubahan Nyata (`native/lynxd/src/subsystems/game.rs`, `module.prop`, `app/build.gradle.kts`)**:
  - **2-Pass Surgical Big-Core Pinning + QuarantineLow**: Tambah `select_exclusive_tids()` & `compute_low_little_mask()` + `set_tid_ioprio_idle()`, karantina `PreDownload*`/`bdgp_*`/`OkHttp*`/`NativeDownloader` ke `CPU 0-3 nice +10 IDLE I/O`, serta pindahkan `UnityChoreograp` (`choreogra`) ke `EngineHeavyWorker`.
  - **Anti-Stutter Compositor, Audio, IRQ, GED & Network**: Promosi `surfaceflinger` (`nice -20`) & `composer@*` (`nice -16`) ke `/top-app` (`0-7`) saat game dengan pemulihan ke `/foreground` di `game_off()`, boost `audioserver` (`CPU 0-5 nice -16`), offload IRQ `.spi` (`IRQ 78 -> 0-5`), live-check `gx_top_app_pid`, MTK WiFi `setCAM` (`CAM 1`/`CAM 0`), `vm.swappiness=10` selama game, dan `kernel.sol_game_boost=768`.
- **Verifikasi Nyata**:
  - ARM64 unit test `subsystems::game::tests` (`7/7` passed di `192.168.1.3:5555`), `:app:assembleRelease` (`BUILD SUCCESSFUL`), `pack_module.ps1` OK, serta uji live pasca-reboot pada `4.19.325-cip121-st5-Sol-Kernel-Virtues-R1.176+ #202` + Mobile Legends (`GX_TOP_APP_PID=16978`, `RenderThread CPU 7 ni=-20`, `UnityMain CPU 6 ni=-20`, `OkHttp`/`NativeDownloader CPU 0-3 ni=10`, `surfaceflinger`/`composer /top-app 0-7`, `IRQ 78=0-5`, `swappiness=10`, `0` tombstone baru).

### `7.0.0-RC579` (`versionCode: 1271`) — *2026-12-08*
- **APK Companion**: `LynxCompanion v3.4.184` (`versionCode: 20261630`, `app-release.apk` `10,631,283 B`, `SHA256: 428879EE15E5DF4DA5259B5EC7942863C191AFB7ACB49F17C4441C35CB7B1162`)
- **Arsip Modul**: `dist/Lynx-v7.0.0-RC579.zip` (`11,198,063 B`, `SHA256: 170B9CE32004F2584DC36435D9627C8002890AC10AFF3192965D6BABB1FE94CB`)
- **Commit Induk**: Branch `main` (`15e463cc`, rilis `7.0.0-RC578`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik di 4 lokasi + perangkat)**:
  - `SHA256`: `934CDDCD5DDC9C9602D32F7A36F5790AE336C098C188004CF1DDAD0E3ECFC161` (`1,673,040 B` pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`)
- **Biner Zygisk API v4 v3 (`native/lynx_unlock/`, bit-identik di perangkat)**:
  - `zygisk/arm64-v8a.so` (`278,440 B`, `SHA256: 5FD6A5DB0627653554D3146CBCF28D33EB6FAD6136AE7FC67C3E13F26E691958`)
  - `zygisk/armeabi-v7a.so` (`167,956 B`, `SHA256: 60ECD4B2F93D8D89CF5B87AB44B65074D55225F524A907F53BA5E64F1BEBC0C8`)
- **Perubahan Nyata (`lynx_unlock.cpp`, `LynxGpuModels.kt`, `LynxGraphicsEngineRepository.kt`, `LynxGpuDisplayComponents.kt`, `LynxGameUnlockerCodecTest.kt`, `module.prop`)**:
  - **Zygisk Unlocker v3 Stealth, Sub-Process Guard & Deep Expansion**: Auto-`DLCLOSE_MODULE_LIBRARY` untuk mode Tier 1 Java-only, mode log silent default (`unlocker_debug` opt-in), `FLAG_MAIN_PROC_ONLY` (bit 8) melewati `:webview`/`:push`/`:crash`, perluasan guard sistem, hook `libcutils` `property_get`, overload `native_get(String)`, target ELF tambahan (`libcutils.so`, `libbase.so`, `libart.so`, `libEGL.so`, `libGLESv2.so`, `libGLESv3.so`), penjagaan slot pointer original multi-ELF, dan proteksi agar `ro.hardware.egl` tidak pernah dipalsukan.
  - **Layer 3 GPU `glGetString` + Companion Hook Proof**: Dukungan opt-in `FLAG_GPU_SPOOF` (bit 4) via PLT/JNI `GLES20`/`GLES10` (`GL_VENDOR`/`GL_RENDERER`), plus `REGISTER_ZYGISK_COMPANION` menulis log atomik `unlocker_runtime.log`.
  - **14 Preset + Profil Kustom + 3-Tier UI & Health Strip**: Tambah `redmagic10` & `x200pro` (Immortalis-G925), pembuat profil `custom`, pemilih 3-Tier, preset GPU Mali-Safe, indikator kesehatan ReZygisk + Watchdog, tampilan Bukti Hook Live, serta perbaikan `detectZygiskActive()`.
- **Verifikasi Nyata**:
  - `LynxGameUnlockerCodecTest` (`5/5` tests passed, `0` failed), `llvm-readelf` ELF audit (0 `libc++_shared.so`, ekspor `zygisk_module_entry` + `zygisk_companion_entry`), `:app:assembleRelease` (`BUILD SUCCESSFUL`), `pack_module.ps1` OK, serta **uji live pasca-reboot** di `192.168.1.3:5555` (`BOOT_COMPLETED=1`, `DELETED_FD_COUNT=0`, `0` tombstone baru; `Settings`, `LynxCompanion` & `com.mobile.legends` normal; `unlocker_runtime.log` mencatat hook `flags=3`, Tier 1 `flags=9` `dlclose=1` dengan `0` `.so` di `/proc/<pid>/maps`, Tier 3 `flags=15` `ARM::Immortalis-G925 MC12`, dan `logcat -s LynxUnlock` = `0` baris).

### `7.0.0-RC578` (`versionCode: 1270`) — *2026-12-07*
- **APK Companion**: `LynxCompanion v3.4.183` (`versionCode: 20261629`, `app-release.apk` `10,609,093 B`, `SHA256: EDABFE431E666CE80007DA23A25F2D02E27118C7515259E8AE54B14EC34F5EFA`)
- **Commit Induk**: Branch `main` (`835ded57`, rilis `7.0.0-RC577`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik di 4 lokasi + perangkat)**:
  - `SHA256`: `1DFF7A133391F66B47BBB3EAE8CBFEE90510E911429EDDDD04DBD1C2457F4561` (`1,673,040 B` pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`)
- **Biner Zygisk API v4 v2 (`native/lynx_unlock/`)**:
  - `zygisk/arm64-v8a.so` (`225,912 B`, `SHA256: 19DA3298220448AF9BE016EDEEB0C1D66F559F4A763ECE1C27A5416D40977409`)
  - `zygisk/armeabi-v7a.so` (`132,824 B`, `SHA256: 2C41E01AE81E1E77B6D3154F9A0B6AF64E510FC9848E2F3EBD0C4413A11D7FAC`)
- **Perubahan Nyata (`lynx_unlock.cpp`, `LynxGpuModels.kt`, `LynxGraphicsEngineRepository.kt`, `LynxGpuDisplayComponents.kt`, `LynxViewModelGpu.kt`, `LynxGameUnlockerCodecTest.kt`, `pack_module.ps1`, `module.prop`)**:
  - **Universal Deep Unlocker v2 (Layer 1 + Layer 2 + Stealth Safety)**: Spoofing 10 field Java `Build` + JNI `SystemProperties.native_get` + PLT hook (`__system_property_get`, `__system_property_read_callback`) pada `libandroid_runtime.so`, `libhwui.so`, `libgui.so`, dan `libui.so` untuk membuka opsi tertinggi PUBGM UE4, CODM, MLBB 120Hz, dan HoK, disertai **Master Kill-Switch instan** (`unlocker_disabled`) dan **GMS / Play Store / SystemUI Guard** (`DLCLOSE_MODULE_LIBRARY`).
  - **12 Flagship Presets, Quick-Add, Overlay & Zero-Reboot**: Preset lengkap termasuk Redmi K70 Ultra (`D9300+`) & vivo X100 Pro (`D9300`) ARM Mali, `POPULAR_GAME_QUICK_PROFILES`, pengaturan target FPS `game_overlay` (`Auto/60/90/120/144`) + `downscaleFactor` (`100%/90%/85%/75%`), saklar **Injeksi Game Unlocker (Master ON/OFF)**, serta `am force-stop` otomatis saat simpan agar aktif langsung tanpa reboot HP.
- **Verifikasi Nyata**:
  - `LynxGameUnlockerCodecTest` (`4/4` tests passed, `0` failed), `llvm-readelf` ELF audit (0 `libc++_shared.so`, ekspor `zygisk_module_entry`), `:app:assembleRelease` (`BUILD SUCCESSFUL`), serta verifikasi deploy live di `192.168.1.3:5555`.

### `7.0.0-RC577` (`versionCode: 1269`) — *2026-12-07*
- **APK Companion**: `LynxCompanion v3.4.182` (`versionCode: 20261628`, `app-release.apk` `10,597,090 B`, `SHA256: 41A02F5625B2498A998A731978DC1320DF4E747DA1FD67A37957DDC14102579E`)
- **Commit Induk**: Branch `main` (`5ec57c97`, pasca `7.0.0-RC576`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik di 4 lokasi + perangkat)**:
  - `SHA256`: `A6AE02374D0399017E852A88257F3D9E2ED8A393B9D70162049268FE9A7B67F3` (`1,673,040 B` pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, dan `LynxCompanion/app/src/main/assets/bin/lynxd`)
- **Biner Zygisk API v4 (`native/lynx_unlock/`)**:
  - `zygisk/arm64-v8a.so` (`218,456 B`, `SHA256: F3ABCA030A07F7EEF11CB4C330B4C5EA19861873602B9D058503DE359670EC97`)
  - `zygisk/armeabi-v7a.so` (`125,468 B`, `SHA256: B058F96C397A3944649E7417E1D1E265C381C353B997D8FF1488DF32DD048E27`)
- **Perubahan Nyata (`game.rs`, `runner.rs`, `display.rs`, `lynx_unlock.cpp`, `zygisk.hpp`, `LynxGpuModels.kt`, `LynxGraphicsEngineRepository.kt`, `GpuSubscreen.kt`, `LynxGpuDisplayComponents.kt`, `customize.sh`, `module.prop`)**:
  - **Multi-Process Game Engine Fix (`lynxd`)**: Menambahkan `find_all_pids_for_package`, `compute_engine_pid_score`, `promote_package_to_top_app`, dan `game_on_for_package` agar seluruh PID + child engine process (`*:UnityKillsMe`) ikut dipromosikan ke `/dev/cpuset/top-app` (`Big Core`), mendapat uclamp penuh, dan PID engine tersibuk dikunci ke `gx_top_app_pid` (diperbarui per-10 detik).
  - **SD Recovery, Background Uclamp & SPI Dedup (`lynxd`)**: Menambahkan pemulihan SD `24MHz DS -> 48MHz HS -> 96MHz SDR104` (`resolve_sd_reprobe_target`), membatasi background uclamp `15%/35%`, dan menghindari write ulang `/proc/nvt_spi_speed` bila sudah `15000000`.
  - **Universal 120Hz & Ultra Graphics Game Unlocker**: Modul Zygisk API v4 (`game_unlocker.conf`, `DLCLOSE_MODULE_LIBRARY` untuk non-target) + integrasi UI `PerAppGraphicsHubCard` (`device_config game_overlay` + `cmd game mode performance`).
- **Verifikasi Nyata**:
  - ARM64 unit tests `lynxd` di perangkat fisik (`192.168.1.3:5555`): `6/6` passed (`0` failed).
  - Build APK release (`assembleRelease` -> `v3.4.182` / `versionCode: 20261628`) sukses (`BUILD SUCCESSFUL`) dan terpasang live di `192.168.1.3:5555` bersamaan dengan Kernel `Sol-Kernel-Virtues-R1.170+`.

### `7.0.0-RC576` (`versionCode: 1268`) — *2026-12-07*
- **APK Companion**: `LynxCompanion v3.4.181` (`versionCode: 20261627`, `app-release.apk` `10,575,338 B`, `SHA256: C6DCE0DF040DE9D21A979B90D5D30ADD515FC3DD672FBD6E63285AE7CBEB9698`)
- **Commit Induk**: Branch `main` (`34384ef7`, rilis `7.0.0-RC575`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `07F92A7A41D0D7AB255560BF828DB94B67351A4BDCA95E5923BB840822F5EA84` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`HudAddonSettings.kt`, `HudAddonExtendedDetails.kt`, `HudPreferences.kt`, `HudComboModels.kt`, `HudComboManager.kt`, `HudZoneTouchManager.kt`, `HudNetworkStabilizer.kt`, `HudMagicBox.kt`, `HudController.kt`, `HudToolTimer.kt`, `HudTools.kt`, `TuningTabContent.kt`)**:
  - Menerapkan arsitektur Hub 3 tingkat pada `Lynx Add-ons`: `9` modul membuka layar detail/uji coba eksklusif langsung di dalam hub (`Auto-Skip`, `Edge Glow` + tes pulsa, `Smart Combo` + TouchShare, `Zone Touch` + canvas sampling sentuh live, `Penstabil Jaringan` + uji ping/jitter, `Magic Box`, `Mode Fokus` + uji 3 detik aman, `Tetap Menyala/Kecerahan` + uji jurnal 3 detik, dan `Timer` 4 slot kustom + tes getar), serta `1` pintasan pintar berstatus hardware ke `Battery & Charging` (`Bypass Charging`).
  - Menyinkronkan seluruh preferensi add-on melalui `"lynx_hud_prefs"` (`HudPreferenceSync`) dan menghubungkan auto-apply berbasis jurnal ke `HudController` serta kustomisasi slot timer ke `HudToolTimer`.
- **Verifikasi Nyata**:
  - JVM unit test (`:app:testDebugUnitTest` + `:freeform:testDebugUnitTest`): `174/174` tes lulus (`45` file suite, `0` fail, `0` error, `0` skipped — termasuk `HudAddonSyncCodecsTest`).
  - Build APK release (`assembleRelease` -> `v3.4.181` / `versionCode: 20261627`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`**: tampilan katalog `Lynx Add-ons` (`3 add-on aktif • 10 modul tersedia`), canvas uji sentuh `Zone Touch` (`62 Hz / 16.1 ms`), dan `Penstabil Jaringan & Wi-Fi`.

### `7.0.0-RC575` (`versionCode: 1267`) — *2026-12-06*
- **APK Companion**: `LynxCompanion v3.4.180` (`versionCode: 20261626`, `app-release.apk` `10,522,977 B`, `SHA256: 3fac5f68a6bc2c681a2f45dcc3803ac52c82a1b0b1c30bb773bc37366680d6b0`)
- **Native Rust Engine**: `lynxd v0.5.0 (7.0.0-RC575 rev=1267)` (`1,664,520 B`, `SHA256: 54d1e856522728cc209697d2a1b0b3b9007856166c34ff12cf8415ea6ff383c2`)
- **Ringkasan Perubahan**: Memperbaiki `resolve_active_ic()` di `native/lynxd/src/hardware/charging.rs` dan `isRt9759Active` di `LynxBatteryTelemetryRepository.kt` agar pengisian PE+ `9V–12V` pada perangkat Transsion/MediaTek tanpa `rfc_auth` (`chgtyp != "9"`) dilaporkan akurat sebagai `Switching Buck Converter (RT9471)` dan bukan `Direct Charge Pump (RT9759 2:1)`.
- **Verifikasi Uji**: `:app:testDebugUnitTest` + `:freeform:testDebugUnitTest` `170/170` passed (`44` suites); Rust `hardware::charging::tests` di perangkat `MT6781` `34/34` passed (`0` failures).

### `7.0.0-RC574` (`versionCode: 1266`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.179` (`versionCode: 20261625`)
- **Commit Induk**: Branch `main` (`d1ec8061`, rilis `7.0.0-RC573`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `FA66A30FA32B280A888E39115BE3E602E1EEEDF068F311CDFAD90F49B212D636` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`native/lynxd/src/hardware/charging.rs`, `ChargingHeroDisplayCard.kt`, `LynxBatteryTelemetryRepository.kt`)**:
  - Memperbaiki salah-deteksi `USB-PD` pada charger USB-A/5V standar (`Charger_Type == 4 / 7 / 10`) di `lynxd` (`charging.rs`), `ChargingHeroDisplayCard.kt`, dan `LynxBatteryTelemetryRepository.kt`.
  - Menambahkan label eksplisit `"MTK Pump Express+ (12V HV)"` / `"MTK Pump Express+ (9V HV)"` untuk adaptor `Pump_Express == 1` / `chgtyp == 8` serta klasifikasi `"High-Voltage Fast Charge (9V-12V)"` pada rail >8V non-PD.
- **Verifikasi Nyata**:
  - JVM unit test (`:app:testDebugUnitTest` + `:freeform:testDebugUnitTest`): `170/170` tes lulus (`44` file suite, `0` fail, `0` error, `0` skipped).
  - Rust unit test di perangkat fisik (`hardware::charging::tests` pada `192.168.1.7:5555`): `34/34` lulus (`0` fail, `0.07s`).
  - Release build `:app:assembleRelease` (`v3.4.179`) sukses & terpasang di perangkat fisik (`192.168.1.7:5555`) bersama `lynxd rev=1266`.

### `7.0.0-RC573` (`versionCode: 1265`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.178` (`versionCode: 20261624`)
- **Commit Induk**: Branch `main` (`184965ee`, rilis `7.0.0-RC572`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `82884A1979C0C1A6C0D1D78D43BA705DE588CCF6397A8E4D211DA121AC44F591` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`HudFloatingSettings.kt`, `HudAppManager.kt`, `HudDockPolicy.kt`, `HudPreferences.kt`, `HudTools.kt`, `TuningTabSubscreenPagers.kt`, `LynxFreeform.kt`, `StandaloneApps.kt`, `LynxFloatingHudService.kt`)**:
  - Merombak Tab `Jendela` di `Lynx Engine` ke `LazyListScope` (`hudFloatingSettingsItems` + `hudAppManagerItems`), menambahkan switcher mesin 2-kolom dengan status kesiapan, serta menyambungkan `floatingMaxWindows` (`1–4`), `floatingShowToolbar`, dan `ACTION_CLOSE_FLOATING_WINDOWS` ke mesin `:freeform`.
  - Menambahkan pratinjau strip dock horizontal, tombol `Reset`, perbaikan anti-crash indeks `-1` lewat `HudDockPolicy.move()` & `HudDockPolicy.toggle()`, serta `HudFloatingQuickControls` ringkas di `HudTools`.
- **Verifikasi Nyata**:
  - JVM unit test (`:app:testDebugUnitTest` + `:freeform:testDebugUnitTest`): `170/170` tes lulus (`44` file suite, `0` fail, `0` error, `0` skipped).
  - Build APK release (`assembleRelease` -> `v3.4.178` / `versionCode: 20261624`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`**: tampilan tab `Jendela` bagian atas & tengah (`rc573_jendela_top.png`, `rc573_jendela_mid.png`).

### `7.0.0-RC572` (`versionCode: 1264`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.177` (`versionCode: 20261623`)
- **Commit Induk**: Branch `main` (`dabe8c6d`, rilis `7.0.0-RC571`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `C60AF30CB5522EDCBA7B68A21C8D148FADB23A2317E7BB7A79B82D9B6A706586` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`HudUiTokens.kt`, `FloatingHudContent.kt`, `HudLayoutStyles.kt`, `HudDeckAndTelemetryStyles.kt`)**:
  - Mengganti header bertumpuk eksternal di atas seluruh Jendela Klasik dengan header internal ringkas + **Quick Menu Terpadu (`ClassicQuickMenuPanel`)** yang dipicu dari `S1 ▾..S6 ▾` atau chip profil (`BAL/PERF/EXT/PWR`).
  - Memperbarui palet ke OLED Tactical (`BgHud = #E60B0F17`, `HudTabularMono`), mengganti seluruh field mati (`ZRAM —G`, `±— ms`) dengan metrik nyata, membuat `HudGhostText` transparan penuh dengan drop-shadow tajam, dan menyesuaikan lebar serta kapsul `HudTopRibbon` agar bebas terpotong di sisi kanan.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped).
  - Build APK release (`assembleRelease` -> `v3.4.177` / `versionCode: 20261623`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`**: inspeksi langsung tangkapan layar Style 1–6, verifikasi ulang `HudTopRibbon` bebas clipping (`rc572_s2_fix.png`), dan pembukaan `ClassicQuickMenuPanel` dari ketukan `S1 ▾` (`rc572_qm_fix.png`).

### `7.0.0-RC571` (`versionCode: 1263`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.176` (`versionCode: 20261622`)
- **Commit Induk**: Branch `main` (`47ecdc84`, rilis `7.0.0-RC570`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `EBD81DFDE4E33C44377CCF2BA32030790F7E3EFB13ED1C5A2EC47A9AA898966C` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`HudAddonSettings.kt`, `TuningCategory.kt`, `TuningTabContent.kt`, `LynxNavigationCards.kt`, `EngineTabRow.kt`, `TuningTabSubscreenPagers.kt`, `HudPreferences.kt`, `HudGamingAddins.kt`)**:
  - Memindahkan fitur Add-on keluar dari tab ke-5 `Lynx Engine` menjadi hub mandiri **`Lynx Add-ons`** (`TuningCategory.ADDONS`) di **Pusat Tuning** serta mengembalikan `Lynx Engine` ke 4 tab fokus (`Gaya`, `Metrik`, `Jendela`, `Perekam`).
  - Membangun `AddonsHubSubscreen` dengan katalog 10 modul dalam 4 kategori (`Otomasi & Input`, `Fokus & Layar`, `Jaringan & Daya`, `Utilitas`), pencarian `LynxSearchField`, filter chip kategori, serta navigasi detail eksklusif penuh untuk **`Auto-Skip Genshin & Dialog`** dan **`Kilau Notifikasi (Edge Glow)`** yang menyinkronkan `"hud_glow_enabled"` & `"hud_glow_color"` dua arah dengan `HudGamingAddins`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped).
  - Build APK release (`assembleRelease` -> `v3.4.176` / `versionCode: 20261622`) & `buildHudCollector` sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): tampilan `Pusat Tuning` (`hub_card_addons`), katalog `Lynx Add-ons` (`2 add-on aktif • 10 modul tersedia`), serta layar detail eksklusif `Auto-Skip Genshin & Dialog` dan `Kilau Notifikasi (Edge Glow)`.

### `7.0.0-RC570` (`versionCode: 1262`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.175` (`versionCode: 20261621`)
- **Commit Induk**: Branch `main` (`9b332a57`, rilis `7.0.0-RC569`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `EA75A7BFC84847D5EBDD389C9CECB4227DD8B5BF00413E8D61E95A1C6B3E8A79` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`HudAddonSettings.kt`, `EngineTabRow.kt`, `LynxSegmentedTabRow.kt`, `TuningTabSubscreenPagers.kt`, `EngineSubscreenCards.kt`, `HudPreferences.kt`, `GenshinSkipEngine.kt`, `GenshinSkipRunner.kt`, `HudController.kt`, `HudAutoSkipWindow.kt`, `GenshinSkipEngineTest.kt`)**:
  - Memisahkan fitur **Auto-Skip Genshin & Dialog** serta **Kilau Notifikasi (Edge Glow)** dari Tab `Gaya` ke Tab ke-5 baru **`Add-on`** dengan `LynxSegmentedTabRow` scrollable otomatis pada 5 tab.
  - Menambahkan kustomisasi menyeluruh di `HudPreferences` -> `HudController` -> `GenshinSkipRunner` -> `HudAutoSkipWindow`: slider kecepatan ketukan granular `45–600 ms`, preset `70/200/380 ms`, prioritas opsi `Atas/Bawah`, timeout mode manual nonstop (`30/60/120 dtk`), toggle **Skip Narasi Layar Hitam** & **Umpan Balik Getar Pil**, pemilih **Game Kustom** terpasang, serta tombol **Reset Posisi** pil mengambang lintas-proses.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped — termasuk cakupan paket kustom di `GenshinSkipEngineTest`).
  - Build APK release (`assembleRelease` -> `v3.4.175` / `versionCode: 20261621`) & `buildHudCollector` sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): bilah 5 tab menggulir rapi ke **`Add-on`** dan seluruh kartu (`Auto-Skip Genshin & Dialog`, `Kecepatan & Presisi Ketukan`, `Daftar Game Target`, `Pil Pemicu In-Game`, `Add-on Ekosistem Lainnya`) tampil bersih tanpa tumpang tindih.

### `7.0.0-RC569` (`versionCode: 1261`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.174` (`versionCode: 20261620`)
- **Commit Induk**: Branch `main` (`54af66bf`, rilis `7.0.0-RC568`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `837ED356121DEF7476C48002038152FA59783AD6497525EBEAF6B4FD9DFF8AFB` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`LynxViewModel.kt`, `LynxFloatingHudService.kt`, `LynxAppAutomationService.kt`, `TuningTabContent.kt`, `TuningTabSubscreenPagers.kt`, `EngineSubscreenCards.kt`, `HudMiniSettings.kt`, `HudFloatingSettings.kt`, `HudAppManager.kt`, `HudRecorderControls.kt`)**:
  - Menambahkan sinkronisasi reaktif `HudPreferenceSync` + `OnSharedPreferenceChangeListener` di `LynxViewModel`, mempersistensikan `hud_user_enabled = false` pada `stopHudByUser()` di `LynxFloatingHudService` (dengan pengaman `EXTRA_AUTO_TEMP_STOP` di `LynxAppAutomationService`), dan memperjelas kartu `hub_card_hud` (`Bilah Samping` vs `Jendela Klasik`, `Aktif`/`Nonaktif`).
  - Memperbarui UI `Lynx Engine` dengan token Material 3 (`surfaceContainer*`, `primaryContainer`, `CircleShape`, Title Case): `Lifecycle.Event.ON_RESUME` izin overlay + hitungan `Auto Game`, pratinjau layout 6 gaya `Jendela Klasik`, kontrol Auto-Skip Dialog & Kilau Notifikasi di Tab `Gaya`, lipat grup sekunder default di Tab `Metrik`, penghapusan nested `LazyColumn` dengan paginasi `Column` + `LynxSearchField` di Tab `Jendela`, serta perataan 4 sub-tab `Perekam` menjadi susunan kartu Bento langsung.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped).
  - Build APK release (`assembleRelease` -> `v3.4.174` / `versionCode: 20261620`) & `buildHudCollector` sukses (`BUILD SUCCESSFUL`).
  - Verifikasi visual via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): tampilan Pusat Tuning dan 4 tab Lynx Engine (`Gaya`, `Metrik`, `Jendela`, `Perekam`), diikuti pemulihan APK rilis setelah penyempurnaan label subteks & chip Auto-Skip.

### `7.0.0-RC568` (`versionCode: 1260`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.173` (`versionCode: 20261619`)
- **Commit Induk**: Branch `main` (`1de8b161`, rilis `7.0.0-RC567`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `43B4B6B366C97C6974F48431AFC4FD4DA067E0E8A2778A80E316334A24F0D98A` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`LynxModeToastHud.kt`, `ModeFeedbackCatalog.kt`, `LynxToastOverlayService.kt`, `ProfilesFeedbackBottomSheet.kt`, `LynxViewModelKernelProfiles.kt`, `runner.rs`, `ModeFeedbackCatalogTest.kt`)**:
  - Membedakan aksen warna spesifik per mode pada `resolveToastAccent()` serta merombak `JewelToastPill` ke geometri konsentris (`CircleShape` ikon & tag *title-case* tanpa kotak `AKTIF` atau teks berulang).
  - Menyeragamkan teks `Toast Standar Android` tanpa emoji melalui `ModeFeedbackCatalog`, mengganti label `"Lynx Universal"` menjadi `"Lynx"`, dan memutakhirkan saluran status bar (`lynx_mode_status_quiet_v2`, `IMPORTANCE_DEFAULT` senyap) dengan `subText="Profil Kernel"`, judul `Mode <Nama> Aktif`, serta meredupkan tombol uji sheet saat pratinjau bawah aktif.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped).
  - Build APK release (`assembleRelease` -> `v3.4.173` / `versionCode: 20261619`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi langsung via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): kapsul konsentris tampil berbeda warna untuk `Seimbang`, `Performa` (`Mobile Legends`), `Ekstrem` (`Genshin Impact`), dan `Hemat Daya`; notifikasi #8806 terverifikasi pada `dumpsys notification` (`importance=3`, `isNoisy=false`, `android.title="Mode Performa Aktif"`, `android.subText="Profil Kernel"`).

### `7.0.0-RC567` (`versionCode: 1259`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.172` (`versionCode: 20261618`)
- **Commit Induk**: Branch `main` (`aca3005e`, rilis `7.0.0-RC566`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `EE2B9C94A3755B59432AB345E97C4EB580510FB14CA424287806186E404EB720` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ModeFeedbackCatalog.kt`, `ProfilesFeedbackBottomSheet.kt`, `LynxToastOverlayService.kt`, `SettingsTabContent.kt`, `DashboardHeaderItem.kt`, `LynxViewModelAutomation.kt`, `LynxAppAutomationService.kt`, `LynxProfileReceiver.kt`, `TuningTabContent.kt`, `runner.rs`, `ModeFeedbackCatalogTest.kt`)**:
  - Membungkus `ComposeView` pada `LynxToastOverlayService` dengan `LynxTheme` dinamis berbasis preferensi pengguna (`selected_accent`, `theme_mode`, `custom_seed_hex`) agar overlay eksternal di atas game/launcher mengikuti tema aktif, bukan default putih/ungu Material.
  - Memperbaiki z-order pratinjau `Kapsul Melayang (Atas)` & `(Bawah)` pada `ProfilesFeedbackBottomSheet` agar tampil terang di atas scrim/sheet lewat `LynxToastOverlayService` + fallback inline, memisahkan perilaku nyata `Status Bar Saja` (`showStatusBarNotification`) dan `Nonaktifkan Feedback` (tanpa pop-up palsu), serta menyelaraskan katalog & `Morphing Subjudul Dashboard` dengan `SettingsTabContent`.
  - Membatasi posting `cmd notification post` di `lynxd` (`runner.rs`) hanya saat `feedback_style == "status_bar"` serta menyingkronkan `/data/adb/lynx/feedback_style` secara otomatis dari `syncHudPrefs()`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `144/144` tes lulus (`35` suite, `0` fail, `0` error, `0` skipped — termasuk `ModeFeedbackCatalogTest`).
  - Build APK release (`assembleRelease` -> `v3.4.172` / `versionCode: 20261618`) & kompilasi `lynxd` ARM64 sukses (`BUILD SUCCESSFUL`).
  - Verifikasi langsung via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): overlay latar belakang mengikuti tema gelap Terracotta, pratinjau `jewel_top` & `jewel_bottom` tampil bersih di atas sheet, serta mode `Nonaktifkan Feedback` tetap hening total.

### `7.0.0-RC566` (`versionCode: 1258`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.171` (`versionCode: 20261617`)
- **Commit Induk**: Branch `main` (`587c339d`, rilis `7.0.0-RC565`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `0F3475AFDA70191865BC4CADE33AB78617C97DB40BB8F8E434E157EF7CB545AC` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`KernelPerformanceProfile.kt`, `LynxKernelProfileCatalogRepository.kt`, `TuningProfilesCategory.kt`, `ProfileGrid.kt`, `KernelPerformanceProfileTest.kt`)**:
  - Memperbaiki akar masalah kartu **`Ekstrem`** yang masih menampakkan badge `Tersuai` akibat sisa skema bawaan pra-RC508 (`"name": "Extreme"`, `thermal="dominant"`) pada `kernel_profiles.json` perangkat lewat `parseWithMigration()` + `upgradeLegacyBuiltIn()` serta persistensi otomatis saat `read()`.
  - Menyeimbangkan tata letak simetris pita `CPU • GPU • Termal`, melokalisasi label override aktif & mode termal `dominant`/`default`, dan menyeragamkan bentuk badge `Tersuai`/`Kustom` ke `CircleShape`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `142/142` tes lulus (`34` suite, `0` fail, `0` error, `0` skipped — termasuk `legacyPreRc508ExtremeDefaultMigratesCleanlyWithoutModifiedBadge`).
  - Build APK release (`assembleRelease` -> `v3.4.171` / `versionCode: 20261617`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi langsung via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): `/data/adb/modules/Lynx/kernel_profiles.json` termigrasi otomatis ke `Ekstrem` (`thermal="extreme"`), seluruh 5 kartu bawaan Tab 0 tampil bersih tanpa badge `Tersuai`.

### `7.0.0-RC565` (`versionCode: 1257`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.170` (`versionCode: 20261616`)
- **Commit Induk**: Branch `main` (`9b338e32`, rilis `7.0.0-RC564`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `46350DE20A63319E4D3004E8D422BA728F51616CBF893DD41A153811554C38B3` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`KernelPerformanceProfile.kt`, `TuningProfilesCategory.kt`, `ProfileGrid.kt`, `AutomationHeroServiceCard.kt`, `AutomationRulesHeaderFilter.kt`, `AppRuleBentoCard.kt`, `KernelPerformanceProfileTest.kt`)**:
  - Menambahkan `isModifiedFromBuiltIn()` pada `KernelPerformanceProfile` agar profil bawaan yang tidak diubah tidak lagi salah menampilkan badge `Tersuai` maupun menu `Pulihkan Bawaan`, sekaligus menyeragamkan label `Extreme` → `Ekstrem`, tag `Auto (AI)`, serta deskripsi `60 Hz Target`.
  - Merombak Hero Card Tab 0 (`Profil Sistem Aktif`), katalog profil (`ProfileGrid`), Hero Card Tab 1 (`Layanan Latar` / `Pemantauan Per-App`), filter header (`AutomationRulesHeaderFilter`), dan kartu aturan (`AppRuleBentoCard`, termasuk `ENGINE` → `HUD`) ke token Material 3 dinamis (`surfaceContainer*` & `CircleShape`) dengan status otomasi reaktif.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `141/141` tes lulus (`34` suite, `0` fail, `0` error, `0` skipped — termasuk `builtInsAreNotMarkedModifiedAndOnlyRealEditsTriggerModifiedFlag`).
  - Build APK release (`assembleRelease` -> `v3.4.170` / `versionCode: 20261616`) sukses (`BUILD SUCCESSFUL`).
  - Verifikasi langsung via ADB pada **`192.168.1.7:5555`** (*Infinix X698*): Tab 0 & Tab 1 terpasang (`v3.4.170`), profil bawaan bersih dari false `Tersuai` (hanya profil dengan override nyata yang bertanda `Tersuai`), serta konsisten pada skema MD3.

### `7.0.0-RC564` (`versionCode: 1256`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.169` (`versionCode: 20261615`)
- **Commit Induk**: Branch `main` (`009a77f4`, rilis `7.0.0-RC563`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `3470E29B4B3E279C37663F41D051D413EFF717F2EEAE523F6574925E9C8681BC` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`DashboardHeaderItem.kt`, `DashboardTabContent.kt`, `MainDashboard.kt`, `LynxGpuModels.kt`, `LynxViewModelTelemetry.kt`)**:
  - Merombak header menjadi *Title Case* bersih dengan sub-teks dinamis (`Deity • Helio G96` / `Siaga Awal`), memisahkan rute **`Kustom ›`** (`Tab 0`) dengan banner **`Otomasi Per-App Siaga | Atur ›`** (`Tab 1`), menghapus titik ganda & divider ganda, serta memperbaiki penyorotan *baseline* `Auto (AI)` / `Dormant`.
  - Menambahkan `automationActiveGameName` & `automationBaselineProfile` ke `LynxUiState` dengan sinkronisasi live di `LynxViewModelTelemetry`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `140/140` tes lulus (`0` fail, `0` error, `0` skipped).
  - Build Android release (`assembleRelease`): `BUILD SUCCESSFUL` (`v3.4.169`).
  - Live device check pada `192.168.1.7:5555` (*Infinix X698*): Terverifikasi di Dark Mode, Light Mode, serta navigasi langsung tombol `Atur ›` menuju Tab 1 Otomasi Aplikasi.

### `7.0.0-RC563` (`versionCode: 1255`) — *2026-12-06*
- **APK**: `LynxCompanion v3.4.168` (`versionCode: 20261614`)
- **Commit Induk**: Branch `main` (`3d296a6c`, rilis `7.0.0-RC562`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `FC1898D566933F09DE95DA8DD0A8327760533D9AB2B2D636FC485E839F78DBC6` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ThermalZoneClassifier.kt`, `ThermalZoneClassifierTest.kt`, `TelemetryDashboardCards.kt`, `DashboardTabContent.kt`)**:
  - Menambahkan `ThermalZoneClassifier` untuk klasifikasi domain termal lintas-SoC (MediaTek, Qualcomm, Exynos/Tensor, OEM thermistors), deduplikasi baterai & kluster multi-core, *disambiguated backfill*, sintesis baterai `power_supply`, ambang warna per jenis komponen, serta format `Locale.US` + `tnum`.
  - Mengekstrak kartu ringkas 2×3 ke `TelemetryThermalCard` dengan mempertahankan tampilan kompak yang sama persis.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `140/140` tes lulus (`0` fail, `0` error, `0` skipped, termasuk `ThermalZoneClassifierTest`).
  - Build Android release (`assembleRelease`): `BUILD SUCCESSFUL` (`v3.4.168`).
  - Live device check pada `192.168.1.7:5555` (*Infinix X698*): Terverifikasi menampilkan `CPU`, `AP / SoC`, `PMIC`, `RF / PA`, `Baterai`, dan `Bodi` tanpa duplikat dan format titik konsisten.

### `7.0.0-RC562` (`versionCode: 1254`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.167` (`versionCode: 20261613`)
- **Commit Induk**: Branch `main` (`5065e256`, rilis `7.0.0-RC561`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `6ECF36AE46299B67C981340BE698F4438F0430170113655E52BC831E2D8BD1A2` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`, `DashboardTabContent.kt`, `LynxVmTuningRepository.kt`, `LynxViewModelStorageThermal.kt`, `LynxRepository.kt`, `LynxGpuModels.kt`)**:
  - Mengubah `flushZramToRam()` menjadi pekerja root latar asinkron (`/dev/lynx_zram_flush.sh`) dengan polling progres `/proc/swaps` (`450 ms`), estimasi waktu adaptif (*smoothed rate* + rata-rata berjalan), pelestarian `disksize` byte persisi, dan aksi pembatalan aman `stopFlushZramToRam()`.
  - Menambahkan `ZramFlushProgressPillButton` (*liquid fill* + strip `2.5.dp` + sub-label sisa MB & ETA + chip `Stop`) di dalam baris tombol `44.dp` yang identik tingginya dengan kondisi idle.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `135/135` tes lulus (`0` fail, `0` error, `0` skipped dari `33` berkas tes).
  - Build Android release (`assembleRelease`): `BUILD SUCCESSFUL` (`v3.4.167`).
  - Uji pasang APK langsung pada `192.168.1.7:5555` tertunda karena perangkat tidak merespons ping/ADB (`10060`).

### `7.0.0-RC561` (`versionCode: 1253`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.166` (`versionCode: 20261612`)
- **Commit Induk**: Branch `main` (`1f7172ce`, rilis `7.0.0-RC560`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `D1DFD743255E704A653874357486D111373FBE60E4986528586E870A894D1A32` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`, `DashboardTabContent.kt`, `LynxVmTuningRepository.kt`, `LynxRepository.kt`, `LynxGpuModels.kt`, `LynxViewModelStorageThermal.kt`)**:
  - Merombak `TelemetryMemoryCard` menjadi bento simetris `RAM Fisik | ZRAM Swap` (`formatZramGb` 2 desimal, `tnum`, `animateFloatAsState`, strip `Swap Virtual Disk` MD3) + dua tombol aksi (`Bersihkan RAM` & `Tarik ke RAM`).
  - Menambahkan `flushZramToRam()` dengan proteksi headroom `MemAvailable >= swapUsed + 512 MB`, modal konfirmasi `LynxConfirmDialog`, dan siklus atomik `swapoff -> reset -> swapon` (`lynxd memory zram-set`).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `135/135` tes lulus (`0` fail, `0` error, `0` skipped dari `33` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`5m 15s`, `v3.4.166`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): terverifikasi pada **Light Mode**, **Dark Mode**, serta dialog konfirmasi **`Tarik ZRAM ke RAM?`**.

### `7.0.0-RC560` (`versionCode: 1252`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.165` (`versionCode: 20261611`)
- **Commit Induk**: Branch `main` (`019d5f6b`, rilis `7.0.0-RC559`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `7EF2EF10E720AE3099FCCA20071DA5DC5903FE2AA5172FDEAD0CF994BFEDE78E` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Membatasi badge kapsul mode (`HYPER`, `STD`, `COOL`, `CUSTOM`, `BYPASS`) dan aksen `%` di dalam dial lingkaran *Status Daya & Baterai* agar hanya tampil ketika `isCharging || isBypass` bernilai benar.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`1m 58s`, `v3.4.165`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): terverifikasi pada **Light Mode** dan **Dark Mode** dalam kondisi tidak charging (persentase baterai terpusat bersih tanpa badge).

### `7.0.0-RC559` (`versionCode: 1251`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.164` (`versionCode: 20261610`)
- **Commit Induk**: Branch `main` (`96063e82`, rilis `7.0.0-RC558`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `947F6AB5C385EDFFBBF0C4DA3266FF159F7AFD7D2F190919CCD988291516CF91` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`)**:
  - Menyatukan angka dan satuan `MHz` pada tile `TelemetryIntiCoreGrid` menggunakan `AnnotatedString` (`SpanStyle`) agar rata pada satu *baseline* teks.
  - Mengganti lencana blok `[L]`/`[B]` dengan indikator ringan `• L` / `• B` serta menghapus progress bar ganda di `TelemetryIntiClusterSummaryStrip`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`1m 53s`, `v3.4.164`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): mode `Inti` terverifikasi rapi pada **Light Mode** dan **Dark Mode**.

### `7.0.0-RC558` (`versionCode: 1250`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.163` (`versionCode: 20261609`)
- **Commit Induk**: Branch `main` (`e330eba2`, rilis `7.0.0-RC557`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `485C238A1CDCB0CF3FF4E25992C937CCCC67BB43F727C02D16685DF40E7C121D` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`)**:
  - Menghapus duplikasi GHz + MHz di `TelemetryIntiCoreGrid` sehingga tile inti menampilkan langsung **`<mhz> MHz`** dalam satu baris (`1700 MHz`, `OFF`).
  - Memperbarui label kluster pada `TelemetryIntiClusterSummaryStrip` menjadi **`<Nama> <N> Core`** (contoh: `Little 6 Core`, `Big 2 Core`).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`1m 50s`, `v3.4.163`).
  - Perangkat fisik **`192.168.1.7:5555`**: APK berhasil dipasang (`Success`), tangkapan layar UI tertunda karena perangkat sedang terkunci (*lockscreen*).

### `7.0.0-RC557` (`versionCode: 1249`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.162` (`versionCode: 20261608`)
- **Commit Induk**: Branch `main` (`3d3ad376`, rilis `7.0.0-RC556`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `E3DE36120484604105AF063CDA4DA6BD10AB383D6C6F9E6F75F9BAFA06D61413` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`)**:
  - Menghilangkan `minimumInteractiveComponentSize` 48dp Material3 pada `TelemetryMiniModeSwitch` sehingga kapsul tab `Ringkas | Kluster | Inti` sejajar presisi dan ramping di header `Clock Hardware`.
  - Memadatkan padding dan spasi vertikal di `HardwareMainHeroRow`, `TelemetryKlusterGrid`, `TelemetryIntiClusterSummaryStrip`, dan `TelemetryIntiCoreGrid`, serta mengganti label `(N)` ke `• N` untuk mencegah substitusi glif ligatur `⑥`.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`2m 4s`, `v3.4.162`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada **Light Mode** dan **Dark Mode** di seluruh tab `Ringkas`, `Kluster`, dan `Inti`.

### `7.0.0-RC556` (`versionCode: 1248`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.161` (`versionCode: 20261607`)
- **Commit Induk**: Branch `main` (`9a9d1526`, rilis `7.0.0-RC555`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `6D25CA9435BEBE050974787AC7C1EC4C96D9642ADDA0E04A305B25849028CABF` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`)**:
  - Mengubah judul menjadi `Clock Hardware` dengan tab mini `Ringkas | Kluster | Inti` (`TelemetryMiniModeSwitch`) sejajar di pojok kanan header.
  - Menyederhanakan mode `Ringkas` menjadi `HardwareMainHeroRow` (GPU & CPU simetris murni tanpa kluster), menyatukan hero card yang sama di mode `Kluster` (sub-kartu kompak `2+1`/`2×2` lebih kecil dari hero) dan mode `Inti` (strip kluster berisi `Maks` clock + scheduler/governor serta matriks inti 4 kolom).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`1m 59s`, `v3.4.161`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada **Light Mode** dan **Dark Mode** di seluruh tab `Ringkas`, `Kluster`, dan `Inti`.

### `7.0.0-RC555` (`versionCode: 1247`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.160` (`versionCode: 20261606`)
- **Commit Induk**: Branch `main` (`8e1ba079`, rilis `7.0.0-RC554`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `463B508DDFB23DAF330AAA435AEC9650E5F6A99FF082DA563553F37C53F950A7` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`TelemetryDashboardCards.kt`, `DashboardTabContent.kt`, `TelemetryCpuTopologyCards.kt`)**:
  - Merombak `TelemetryGaugesCard` ke desain **Option 5** (*Segmented Pill Switch* `Ringkas | Kluster | Inti`) dengan format clock presisi **2 desimal GHz** (`"1.57"` / `1.57G` / `1.57 GHz`) dan angka tabular (`tnum`).
  - Memisahkan zona **Clock** (`GPU MHz`, `CPU GHz`, *N-core equalizer*, *2-col micro cluster chips* anti-truncate untuk 1–4 kluster) secara tegas dari zona **Beban** (`TelemetryProgressTrack` + pill beban murni) di mode `Ringkas`, serta menambahkan tampilan adaptif `Kluster` (1–4 kluster) dan matriks 4-kolom `Inti` (`C0..CN`).
  - Merapikan `TelemetryCpuTopologyCard` agar mendukung topologi `clusters` dinamis, format GHz presisi 2 desimal, dan token permukaan MD3.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped dari `32` berkas tes).
  - Release APK build (`assembleRelease`): sukses (`2m 43s`, `v3.4.160`).
  - Perangkat fisik **`192.168.1.7:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada **Light Mode** dan **Dark Mode** di seluruh tab `Ringkas`, `Kluster`, dan `Inti`.

### `7.0.0-RC554` (`versionCode: 1246`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.159` (`versionCode: 20261605`)
- **Commit Induk**: Branch `main` (pendahulu `7dd35b7a`, rilis `7.0.0-RC553`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `153158B89E6F3914AA371DD31A7A466460FB4B55EF464DC43099D07828539364` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Mengubah judul mode standby ke Title Case bersih (`Pengisian Hyper`, `Pengisian Standar`, `Pengisian Sejuk`, `Pengisian Kustom`, `Bypass Charging`) dengan subteks konstan `Aktif saat charger dicolok` (`• Cutoff <target>%` bila Auto-Cut aktif).
  - Menyelaraskan judul `QuickChargingModeModal` beserta deskripsi 1-baris kompak (`heightIn(min = 52.dp)`, `vertical = 10.dp`, `maxLines = 1`) sehingga bebas orphan-word wrapping.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped).
  - Release APK build (`assembleRelease`): sukses (`2m 26s`, `v3.4.159`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Light Mode, Dark Mode, dan `QuickChargingModeModal`.

### `7.0.0-RC553` (`versionCode: 1245`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.158` (`versionCode: 20261604`)
- **Commit Induk**: Branch `main` (pendahulu `1b06a551`, rilis `7.0.0-RC552`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `CB587032D9CB549D3D3BE503458F679CA4E264B01C4FB3365FDF93837B946BFD` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Dashboard Charging + Modal + Subscreen Battery)**:
  - `ChargingHeroDisplayCard.kt`: memadatkan tinggi kartu Turbo (`102.dp`/`82.dp` dial, banner `vertical = 4.5.dp`, tile `vertical = 4.dp`), mengganti subteks banner saat charging menjadi **Estimasi Charging** (*mis.* `Estimasi penuh: ~6 mnt • 🛡️ Anti-Spoof`), mewarnai metrik *Daya Baterai* & *Arus Baterai* secara adaptif, dan merombak `QuickChargingModeModal` ke kontainer MD3 dengan 5 mode (*Hyper*, *Standar*, *Sejuk*, *Kustom*, *Bypass*) + badge `AKTIF`.
  - `DashboardTabContent.kt`: menghost `CustomCurrentLimitDialog` langsung di Dashboard saat *Mode Kustom* dipilih dari modal cepat.
  - `FastChargingControlCard.kt`, `ChargingSparklineWaveform.kt`, `BatteryProtectionCard.kt`, `BatteryHardwareCard.kt`, `TuningChargingCategory.kt`: menyelaraskan kontainer permukaan ke triad MD3 (`surfaceContainer*`), membedakan aksen 4 kartu mode, menambahkan ETA pada detail *Tegangan & Level Sel*, dan mengubah badge `BatteryProtectionCard` menjadi dinamis.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped).
  - Release APK build (`assembleRelease`): sukses (`2m 27s`, `v3.4.158`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`) saat **Live Charging**: terverifikasi visual pada Light Mode & Dark Mode (*Custom Terracotta* & *Forest Emerald*), popup `QuickChargingModeModal` 5 mode, dan subscreen `Battery & Charging`.

### `7.0.0-RC552` (`versionCode: 1244`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.157` (`versionCode: 20261603`)
- **Commit Induk**: Branch `main` (pendahulu `0466e1d8`, rilis `7.0.0-RC551`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `7100AB9DA1708EEB1AA0C906CDD3097604B0C15377C70D6A2E583C76334129B5` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Mengubah badge mode di dalam dial baterai menjadi pill rounded penuh (`CircleShape`) ringkas (`padding(horizontal = 6.dp, vertical = 1.dp)`, ikon `8.5.dp`, teks `7.5.sp`, `HYPER`/`STD`/`COOL`/`CUSTOM`/`BYPASS`) dan merapatkan spasi angka persentase + `LIVE PRECISION` agar lega sempurna saat *charging*.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `1m 35s` (termasuk Cargo build `lynxd` `18.24s`).
  - Release APK build (`assembleRelease`): sukses (`1m 50s`, `v3.4.157`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`) saat **Live Charging (`Transsion Super Charge (PE+)`, `10.6 W` / `11.1 W`, `+2439 mA` / `+2211 mA`)**: terverifikasi visual pada Dark Mode & Light Mode (*Forest Emerald*).

### `7.0.0-RC551` (`versionCode: 1243`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.156` (`versionCode: 20261602`)
- **Commit Induk**: Branch `main` (pendahulu `c8704811` / penyesuaian pasca `e349d169`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `BFFC5A677EEA192366A1C1480E23398ED716BA1EA93C00C84051B6FE624A6DDE` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Mengembalikan struktur visual, header (`TAMPILAN PENGISIAN TURBO` / `STATUS DAYA & BATERAI` + `Detail ›`), dial `114.dp`/`92.dp`, pill outline di dalam lingkaran (`HYPER`, `STANDARD`, `COOL`, `CUSTOM`, `BYPASS`), label `LIVE PRECISION`, banner 1 baris `surfaceContainerLow`, dan kotak metrik ringkas (`vertical = 6.dp`, label `9.5.sp`) mengikuti `457f50b5` (`rn7_check_now.png`).
  - Menyeragamkan warna aksen mode (`modeInfo.badgeColor == ringAccent`) secara adaptif di tema MD3 Dark & Light (*Hyper/Bypass* = Amber/Oranye hangat, *Standar* = `primaryAccent`, *Sejuk* = `secondaryAccent`, *Kustom* = `tertiaryAccent`).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `1m 33s` (termasuk Cargo build `lynxd` `18.12s`).
  - Release APK build (`assembleRelease`): sukses (`1m 49s`, `v3.4.156`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Dark Mode & Light Mode (*Forest Emerald*).

### `7.0.0-RC550` (`versionCode: 1242`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.155` (`versionCode: 20261601`)
- **Commit Induk**: Branch `main` (pendahulu `e349d169`, rilis `7.0.0-RC549`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `4EAAD4058E384ED7818D6FF50D667559735BFC86AF7E293CB0D81C8FAD7C4510` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Penyelarasan 1:1 dengan desain historis `457f50b5` (`rn7_check_now.png`) pada tema MD3 Dark/Light: dial baterai `106.dp` / `86.dp`, pill outline **icon + `HYPER` / `STANDARD` / `COOL` / `CUSTOM` / `BYPASS`** permanen di dalam lingkaran, label `LIVE PRECISION` saat presisi desimal aktif, serta banner protokol/mode `surfaceContainerLow` 1 baris bersih berborder tipis di atas 4 kotak (*Konsumsi* / *Daya Baterai*, *Suhu Baterai*, *Tegangan Sel*, *Arus Baterai*).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `1m 21s` (termasuk Cargo build `lynxd` `18.62s`).
  - Release APK build (`assembleRelease`): sukses (`1m 52s`, `v3.4.155`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Dark Mode & Light Mode (*Forest Emerald*).

### `7.0.0-RC549` (`versionCode: 1241`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.154` (`versionCode: 20261600`)
- **Commit Induk**: Branch `main` (pendahulu `c8704811`, rilis `7.0.0-RC548`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `15CA1EB3FBB5F10082FCA011B0CEE3367309FD994BB56C8092D977F22820CA49` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Restorasi verbatim `ChargingHeroDisplayCard.kt` dari commit `6078ee04` (`7.0.0-RC544`): dial `98.dp` / `80.dp`, pill mode di dalam lingkaran saat charging/bypass, banner mode/protokol MD3 tonal container dengan ikon `Tune` di atas kisi 2×2 (*Konsumsi* / *Daya Baterai*, *Suhu Baterai*, *Tegangan Sel*, *Arus Baterai*).
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `1m 34s` (termasuk Cargo build `lynxd` `19.39s`).
  - Release APK build (`assembleRelease`): sukses (`2m 20s`, `v3.4.154`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Dark Mode & Light Mode (*Forest Emerald*).

### `7.0.0-RC548` (`versionCode: 1240`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.153` (`versionCode: 20261599`)
- **Commit Induk**: Branch `main` (pendahulu `ca55272d`, rilis `7.0.0-RC547`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `613863B9BDEEE9FF0137591C609638AC41EB17DA4CE9F9A025905F6B2AFDF9F9` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Mengembalikan ukuran *Battery Circle Dial* ke **`98.dp`** (dial dalam **`80.dp`**) dengan persentase proporsional (`23.sp`/`21.sp`) dan pill mode bergaya ikon (`⚡ HYPER`, `⚡ STD`, `❄️ COOL`, `⚙️ CUSTOM`, `🛡️ BYPASS`) tertanam di dalam lingkaran.
  - Mengembalikan banner protokol/mode ringkas tepat **di atas 4 kotak metrik** (`Daya`, `Suhu`, `Tegangan`, `Arus`) dengan padding ringkas (`vertical = 5.dp`) agar proporsional dan nyaman dibaca di Dark & Light Mode.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `1m 38s` (termasuk Cargo build `lynxd` `21.57s`).
  - Release APK build (`assembleRelease`): sukses (`1m 50s`, `v3.4.153`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Dark Mode & Light Mode (*Forest Emerald*).

### `7.0.0-RC547` (`versionCode: 1239`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.152` (`versionCode: 20261598`)
- **Commit Induk**: Branch `main` (pendahulu `8f35651c`, rilis `7.0.0-RC546`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `5ABC91E69CF7F750680DA5CA86A832579DADB5422A7060AFE811AA598A6ACA50` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (`ChargingHeroDisplayCard.kt`)**:
  - Memperbesar *Battery Circle Dial* dari `94.dp` → **`108.dp`** (dial klik dalam `76.dp` → **`88.dp`**) dan menyematkan kapsul pill mode (`HYPER ▾`, `STD ▾`, `COOL ▾`, `CUSTOM ▾`, `BYPASS ▾`) permanen di dalam lingkaran baterai; mengetuk dial membuka `QuickChargingModeModal` (*Mode Pengisian Daya*).
  - Menggantikan banner mode di sisi kanan menjadi kisi 2×2 simetris (*Daya*, *Suhu*, *Tegangan*, *Arus*) sejajar 1:1 dengan tinggi dial `108.dp`, serta memindahkan pill protokol aktif ke baris header.
- **Verifikasi Nyata**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) dalam `45s`.
  - Release APK build (`assembleRelease`): sukses (`2m 2s`, `v3.4.152`).
  - Perangkat fisik **`192.168.0.162:5555`** (*Infinix X698*, `1080×2460`): terverifikasi visual pada Dark Mode, klik dial `[213, 1013]` membuka modal *Mode Pengisian Daya*, dan Light Mode.

### `7.0.0-RC546` (`versionCode: 1238`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.151` (`versionCode: 20261597`)
- **Commit Induk**: Branch `main` (pendahulu `2f88b2bd`, rilis `7.0.0-RC545`)
- **Perubahan Nyata (Optimasi Kompilasi Anti-Lag)**:
  - Menyetel `org.gradle.workers.max=3`, `org.gradle.parallel=true`, `org.gradle.vfs.watch=true`, dan `kotlin.incremental=true` pada `LynxCompanion/gradle.properties`, serta `lto = "thin"`, `codegen-units = 2`, dan `jobs = 4` pada konfigurasi Rust `native/lynxd`.
- **Hasil Benchmark & Verifikasi Nyata**:
  - Rust `cargo build --release` (`lynxd`): **`18.36s`** (turun dari ~32–42s).
  - JVM unit test (`testDebugUnitTest`): **`1m 26s`**, `131/131` tes lulus (`0` fail, `0` error, `0` skipped).
  - Release APK build (`assembleRelease` daemon hangat): **`1m 53s`** (`v3.4.151`).

### `7.0.0-RC545` (`versionCode: 1237`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.150` (`versionCode: 20261596`)
- **Commit Induk**: Branch `main` (pendahulu `6078ee04`, rilis `7.0.0-RC544`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `957D36F8E9B384886B63040E4227DD0C611F2F7FD19787061B488D5C99104946` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Pemadatan Kartu Status Baterai — Opsi 1)**:
  - Mengubah banner mode pengisian menjadi **1 baris** (`Mode Hyper Siaga` + `Ubah`), mengubah 4 `MetricMiniTile` (`Daya`, `Suhu`, `Volt`, `Arus`) ke tata letak horizontal, dan menyelaraskan ukuran dial (`94.dp`) dengan kolom kanan di `ChargingHeroDisplayCard.kt`.
- **Verifikasi Rilis**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped).
  - Release APK build (`assembleRelease`): Sukses (`v3.4.150`).
  - Uji langsung pada **Infinix X698** (`192.168.0.162:5555`, *Forest Emerald Dark & Light Mode*): Kartu Status Baterai sejajar pas dengan dial dan kartu *Alokasi Memori & ZRAM Swap* tampil penuh di layar utama.

### `7.0.0-RC544` (`versionCode: 1236`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.149` (`versionCode: 20261595`)
- **Commit Induk**: Branch `main` (pendahulu `b3bdb4b1`, rilis `7.0.0-RC543`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `A3A7762A509BE0C075E4944DF02A5577EE4FD44EF760EB60C0C5FA8466A15493` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Triad Warna MD3 Non-Monoton di Dashboard)**:
  1. **Diferensiasi Kontainer Kartu & Mode (`LynxCard.kt`, `DashboardHeaderItem.kt`, `DashboardTabContent.kt`)**: Memberi kapsul ikon & tombol `Detail ›` warna kontainer peran masing-masing (`primaryContainer`, `secondaryContainer`, `tertiaryContainer`), tombol `Kustom ->` bertonal `primaryContainer`, banner otomasi `tertiaryContainer`/`warnContainer`, serta 4 mode performa berbeda peran (*Hemat* `tertiary`, *Seimbang* `primary`, *Performa* `secondary`, *Ekstrem* `error`).
  2. **Kontras Harmonis GPU vs CPU, RAM vs ZRAM & Ring Baterai (`TelemetryDashboardCards.kt`, `ChargingHeroDisplayCard.kt`)**: Mengubah kotak **Prosesor (CPU)** dan bar **ZRAM Swap** ke aksen **`tertiary` / `tertiaryContainer`** agar kontras harmonis dengan **Grafis (GPU)** & **RAM Fisik** (`primary`), serta menambahkan gradasi dua-nada (`tertiary → primary`) pada dial baterai.
- **Verifikasi Rilis**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) termasuk `LocalizationParityTest`.
  - Release APK build (`assembleRelease`): Sukses (`v3.4.149`).
  - Uji langsung pada **Infinix X698** (`192.168.0.162:5555`, *Rose Berry Dark & Light Mode*): Terverifikasi rapi pada Dashboard atas & bawah serta transisi warna mode *Seimbang* ↔ *Hemat*.

### `7.0.0-RC543` (`versionCode: 1235`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.148` (`versionCode: 20261594`)
- **Commit Induk**: Branch `main` (pendahulu `27cd7a7a`, rilis `7.0.0-RC542`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `49C0A84DBCDA3D8FFFD5AD3E4A4AC3488D1FC6A679A6C045A326FCC46C0A52BA` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Perombakan Total Dashboard)**:
  1. **Compactness & Hierarki Visual (`LynxCard.kt`, `DashboardHeaderItem.kt`, `ChargingHeroDisplayCard.kt`, `TelemetryDashboardCards.kt`, `DashboardTabContent.kt`)**: Menambah varian `compact` + dukungan `onClick` pada `LynxCard`, menyeragamkan header kartu baterai ke gaya `LynxCard`, memangkas ketinggian dial/kartu dan label statis ganda pada kartu Memori, serta menyelaraskan warna ring baterai saat tidak dicas ke `primaryAccent` tanpa emoji teks berlebih.
  2. **Keterbacaan, Bahasa & Pintasan (`MainDashboard.kt`, `strings.xml`, `LegacyUiTextResources.kt`, `LynxText.kt`)**: Menghapus nama node *sysfs* mentah pada **Sensor Suhu Perangkat**, mengganti fallback palsu `300`/`2050` menjadi `"—"`, menyatukan label GPU/CPU/Beban/Siaga ID-EN secara konsisten, membuka **`Mode Pengisian Daya`** dari banner baterai, serta menghubungkan pintasan `Detail ›` dari kartu Baterai, GPU, CPU, Memori, dan Termal langsung ke `TuningCategory`.
- **Verifikasi Rilis**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) termasuk `LocalizationParityTest`.
  - Release APK build (`assembleRelease`): Sukses (`v3.4.148`).
  - Uji langsung pada **Infinix X698** (*Warm Amber Dark & Light Mode*): Terverifikasi rapi pada Dashboard atas & bawah (*Sensor Suhu Perangkat*), modal *Mode Pengisian Daya*, dan pintasan ketuk ke *GPU & Display*.

### `7.0.0-RC542` (`versionCode: 1234`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.147` (`versionCode: 20261593`)
- **Commit Induk**: Branch `main` (pendahulu `7702fbb9`, rilis `7.0.0-RC541`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `E2A192CF704BE3CF8CCB333A04B29E20D1FA38F5F37F94220FC3F272C5FF1825` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Penyelarasan Tema MD3 hingga Lapisan Terdalam)**:
  1. **Toast HUD, Sheet Parameter & Token Inti (`LynxModeToastHud.kt`, `DashboardHeaderItem.kt`, `LynxComponents.kt`, `LynxAppShell.kt`, `SocChip.kt`, `LynxTweakSheet.kt`, `LynxSwitchInfoSheet.kt`, `LynxSchedulerPresetSheet.kt`, `LynxTweakTile.kt`, `LynxSwitch.kt`, `LynxDialogsAndSheets.kt`, `SettingsTabContent.kt`)**: Mengganti `ToastBgObsidian`, hex gelap statis (`0xFF12151F`, `0xFF141722`, `0xFF1C202E`, `0xFF1B150A`), `accentColorHex` statis, dan aksen statis dengan token reaktif MD3 (`surfaceContainerHigh`, `surfaceContainerLow`, `LocalLynxSemanticColors`, `MaterialTheme.colorScheme.primary/secondary/tertiary`) serta pemeriksaan luminansi ikon checkmark seed.
  2. **Kontras Tombol & Sub-Halaman Fitur (`46` berkas Kotlin total)**: Menyelaraskan seluruh tombol terisi (`contentColor`), `Switch`/`Checkbox`, grafik sparkline/topologi, kartu diagnostik CPU/GPU, dan kontrol in-app **Lynx Engine** (`EngineSubscreenCards.kt` bebas paksaan `HudTheme` saat dibuka di tab app, `HudMiniSettings.kt`, `HudFloatingSettings.kt`, `HudRecorderControls.kt`, `HudAppManager.kt`).
- **Verifikasi Rilis**:
  - JVM unit test (`testDebugUnitTest`): `131/131` tes lulus (`0` fail, `0` error, `0` skipped) termasuk `LocalizationParityTest`.
  - Release APK build (`assembleRelease`): Sukses (`v3.4.147`).
  - Uji langsung pada **Infinix X698** (*Light Mode / Baseline Purple*): Terverifikasi rapi pada Dasbor portrait/landscape, *Pusat Tuning*, sub-halaman *CPU Performa* (*Performa*, *Sistem*, *Mikro-Tweak*), serta kartu notifikasi `SUKSES` `LynxModeToastHud`.

### `7.0.0-RC541` (`versionCode: 1233`) — *2026-12-05*
- **APK**: `LynxCompanion v3.4.146` (`versionCode: 20261592`)
- **Commit Induk**: Branch `main` (pendahulu `7c893069`, rilis `7.0.0-RC540`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `383FCEB30D890BF5FB2EE623AF14470D11EF8BF2F7FA0A2C0CF89F56FF52A55A` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Mode Terang/Gelap MD3 Penuh, 8 Palet Resmi & Custom Seed)**:
  1. **Arsitektur Light & Dark Mode MD3 (`LynxThemeTokens.kt`, `LynxTheme.kt`, `MainActivity.kt`, `LynxGpuModels.kt`, `LynxViewModel.kt`, `LynxViewModelMemoryNetwork.kt`)**:
     - Menghadirkan **8 Palet Resmi MD3** berkalibrasi Light & Dark (*Baseline Purple*, *Ocean Blue*, *Forest Emerald*, *Terracotta Sunset*, *Deep Teal*, *Rose Berry*, *Warm Amber*, *Monochrome Slate*), **Generator Palet Custom Seed** berbasis HSL (`generateCustomM3Palette`), `LynxSemanticColors` (*Safe/Warn/Danger* berketegasan tinggi di latar terang maupun gelap), serta toggle `Mode Tampilan` (*Ikuti Sistem / Light / Dark*) dengan pembaruan `enableEdgeToEdge` bilah sistem otomatis.
     - Mengubah token permukaan, teks, border, dan semantik menjadi `@Composable @ReadOnlyComposable` reaktif agar seluruh `122+` berkas antarmuka beradaptasi ke mode terang dan gelap secara langsung.
  2. **UI Picker 4-Segmen & Dialog Custom Seed (`DashboardHeaderItem.kt`, `SettingsTabContent.kt`, `LynxDialogsAndSheets.kt`, `LegacyUiTextResources.kt`, `strings.xml`)**:
     - Menambahkan pintasan pengubah Light/Dark pada header Dasbor, strip 4 segmen tonal (`primary`, `primaryContainer`, `secondary`, `tertiary`) berbingkai tipis di Header & Pengaturan, serta `CustomSeedColorDialog` (Hue, Saturasi, 10 preset cepat, pratinjau langsung) lengkap dengan paritas ID/EN.
  3. **Penyelarasan Komponen Lintas Mode (`MainDashboard.kt`, `LynxCard.kt`, `LynxBottomNavigationDock.kt`, `DashboardTabContent.kt`, `ChargingHeroDisplayCard.kt`, `DischargeHistoryGraph.kt`, & modul tuning terkait)**:
     - Mengikat `currentAccent` ke `MaterialTheme.colorScheme.primary` agar kontrol aktif di Light Mode memakai warna Tone-40 yang tajam, memindahkan warna tombol konfirmasi/kartu crash ke `onPrimary`/`errorContainer`/`onErrorContainer`, serta menyesuaikan ring baterai, garis grafik, dan batas kartu agar nyaman dipandang pada kedua mode.
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus (`0` gagal, `0` error, `0` skipped), termasuk `LocalizationParityTest`.
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.146` (`versionCode 20261592`) terpasang; verifikasi visual tangkapan layar pada **Dark Mode** (*Rose Berry*) maupun **Light Mode** (*Baseline Purple* & *Rose Berry*, *Dashboard*, picker 8 palet, dialog *Custom Seed*, *Pusat Tuning*, dan *Pengaturan & Preferensi*) terkonfirmasi bersih dan kontras terjaga.

### `7.0.0-RC540` (`versionCode: 1232`) — *2026-12-04*
- **APK**: `LynxCompanion v3.4.145` (`versionCode: 20261591`)
- **Commit Induk**: Branch `main` (pendahulu `b500381b`, rilis `7.0.0-RC539`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `A5CCA20AE91E08236D800C28809977109F58E56CC12FF1B8417C6BCD47E8CD13` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Sistem Tema Material Design 3 & Pemisahan Peran Warna)**:
  1. **6 Tema Tonal MD3 Terkurasi (`LynxThemeTokens.kt`, `LynxTheme.kt`, `LynxAppShell.kt`, `MainDashboard.kt`, `LynxBottomNavigationDock.kt`, `LynxCard.kt`)**:
     - Mendefinisikan `LynxMd3ThemeSpec` & `LynxMd3Themes` (`Cyan Cyber`, `Sapphire Blue`, `Amethyst`, `Amber Flame`, `Rose Crimson`, `Emerald`) dengan triad aksen `primary`/`secondary`/`tertiary` rendah silau dan kontainer permukaan gelap bernuansa *seed hue* halus.
     - Memisahkan `Rose Crimson` (`#F0A3B2`) dari `SemanticDanger` (`#EC7586`) serta memasang `fontFeatureSettings = "liga 0, dlig 0, calt 0"` pada seluruh gaya `LynxTypography` guna menuntaskan anomali ligatur huruf (`rf`) di seluruh aplikasi.
  2. **Triad Role Separation & Picker Tri-Dot (`DashboardHeaderItem.kt`, `SettingsTabContent.kt`, `TelemetryDashboardCards.kt`, `ChargingHeroDisplayCard.kt`, `DashboardTabContent.kt`, `LynxNavigationCards.kt`)**:
     - Mengubah panel pilihan tema di Header Dasbor dan Pengaturan (`Tema Antarmuka (MD3)` 2 kolom bebas terpotong, paritas ID/EN di `LegacyUiTextResources.kt` & `strings.xml`) menjadi kapsul pratinjau tri-dot `primary`/`secondary`/`tertiary`.
     - Menerapkan peran warna harmonis antara GPU (`primary`) vs CPU (`secondary`), RAM Fisik (`primary`) vs ZRAM Swap (`secondary`), Matriks Termal (`tertiary`), kartu mode siaga pengisian daya, serta peran ikon kategori di Hub Tuning & Tools tanpa keluar dari palet tema aktif.
  3. **Poles Subscreen & Flasher (`FlasherSubscreen.kt`, `LynxDialogsAndSheets.kt`)**:
     - Mengubah tombol *"Buat Cadangan Partisi Baru"* menjadi tombol tonal MD3 lembut serta menonaktifkan ligatur pada `LynxSubscreenTopBar`.
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus (`0` gagal, `0` error, `0` skipped), termasuk `LocalizationParityTest`.
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.145` (`versionCode 20261591`) terpasang; verifikasi screenshot pada tema **Rose Crimson** dan **Emerald** menunjukkan perubahan menyeluruh latar permukaan + triad peran warna, picker 2 kolom tanpa pemotongan, topbar & katalog *"Performa"* bebas glitch `rf`, serta tombol tonal **Flasher**.

### `7.0.0-RC539` (`versionCode: 1231`) — *2026-12-04*
- **APK**: `LynxCompanion v3.4.144` (`versionCode: 20261590`)
- **Commit Induk**: Branch `main` (pendahulu `97d3d469`, rilis `7.0.0-RC538`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `A591CFADF92897EFFEE5659B581BDF338886F5C66C17FC11B517F9CE4ECF7066` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Perampingan Proporsi & Perbaikan Clipping MD3)**:
  1. **Perampingan Kartu & Hub (`LynxCard.kt`, `LynxNavigationCards.kt`, `SettingsTabContent.kt`)**:
     - Memadatkan padding `LynxCard` (`18.dp -> 14.dp`), radius `18.dp`, margin `vertical = 5.dp`, serta kartu Hub (`minHeight = 76.dp`, ikon `42.dp`, padding `14.dp × 11.dp`, deskripsi 1 baris) sambil menjaga target sentuh kontrol/slider/switch `>= 44–48.dp`.
  2. **Dashboard & Hero Baterai (`DashboardHeaderItem.kt`, `ChargingHeroDisplayCard.kt`, `TelemetryDashboardCards.kt`)**:
     - Merampingkan bingkai kartu header, tile GPU/CPU (`12.dp`), dan *ring gauge* (`106.dp`), serta membolehkan 2 baris pada deskripsi mode pengisian agar tidak terpotong elipsis.
  3. **Otomasi Aplikasi, Dialog Edit & Flasher (`AutomationRulesHeaderFilter.kt`, `AutomationHeroServiceCard.kt`, `EditAppRuleDialog.kt`, `FlasherSubscreen.kt`)**:
     - Menghilangkan *right-edge clipping* di `AutomationSectionHeader` pada layar `360dp`, merampingkan dialog `EditAppRuleDialog` (`padding 15.dp`, jarak `8.dp`), dan mencegah judul header `ActiveKernelSlotHeroCard` tertekuk 4 baris di *Flasher*.
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus (`0` gagal, `0` error, `0` skipped), termasuk `LocalizationParityTest`.
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.144` (`versionCode 20261590`) terpasang; inspeksi screenshot langsung pada **Dashboard** (teks banner terpasang utuh), **Pusat Tuning** (`6+` kartu langsung terlihat), **Otomasi Aplikasi** (bebas clipping tepi kanan), **Dialog Edit Aturan**, dan **Flasher** (judul 1 baris bersih, 4 kartu langsung tampak) terverifikasi rapi.

### `7.0.0-RC538` (`versionCode: 1230`) — *2026-12-04*
- **APK**: `LynxCompanion v3.4.143` (`versionCode: 20261589`)
- **Commit Induk**: Branch `main` (pendahulu `2683e473`, rilis `7.0.0-RC537`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `A36A4E9902DA13C82733C2DDC7A9020352326F8FA4FEB154C3DFD4F9EDB2D31F` (pada `native/lynxd/target/aarch64-linux-android/release/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `system/bin/lynxd`)
- **Perubahan Nyata (Sistem Warna Tonal Calm Material Design 3 — Aturan 60-30-10)**:
  1. **Kalibrasi Token Permukaan & Palet Tone-80 (`LynxThemeTokens.kt`, `colors.xml`, `LynxCard.kt`, `LynxTweakTile.kt`)**:
     - Meredam latar obsidian & kontras teks putih (`BgDeepOled #0A0C10`, `BgCard #161A25`, `BgElevated #1E2331`, `BgModalSheet #12151E`, `TextPrimary #ECEFF4`, `TextSecondary #A0ACBF`, `TextTertiary #8896AC`) serta menurunkan saturasi 6 aksen (`AccentCyan #64D8B4`, `AccentBlue #79B8FF`, `AccentOrange #EBB46A`, `AccentRed #EA7D8E`, `AccentPurple #C29EFF`, `AccentGreen #68CE9E`) dengan alias semantik eksplisit (`SemanticSafe`, `SemanticWarn`, `SemanticDanger`).
  2. **Harmonisasi Global 90+ Berkas Fitur (`ui/*`, `designsystem/*`, `feature/*`)**:
     - Menghilangkan aksen warna acak antar-kartu pada *Dashboard*, *Profiles*, *CPU*, *GPU & Display*, *Thermal*, *Battery & Lab*, *Memory & Storage*, *Network & Audio*, *Flasher*, *Benchmark*, *Media*, *Log Center*, *System & DevOpts*, *Settings*, dan *HudMiniSettings* agar kartu mengikuti aksen primer terpadu (`MaterialTheme.colorScheme.primary`), chip metadata tampil dalam abu-abu netral (`BgElevated`/`BorderSubtle`), dan warna hijau/amber/merah hanya dipakai untuk kondisi fisik atau aksi destruktif.
     - Memperbesar target sentuh tombol bersihkan RAM pada `TelemetryDashboardCards.kt` menjadi `44.dp`.
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus (`0` gagal, `0` error, `0` skipped), termasuk `LocalizationParityTest`.
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.143` (`versionCode 20261589`) terpasang; verifikasi tangkapan layar langsung pada **Dashboard**, **Pusat Tuning**, **Pusat Alat & Lab**, **Pengaturan & Preferensi**, **Otomasi Aplikasi**, **Flasher & Partisi Boot**, dan **Pusat Log & Forensik** memastikan keseragaman aksen tunggal yang lembut dan lencana metadata netral.

### `7.0.0-RC537` (`versionCode: 1229`) — *2026-12-04*
- **APK**: `LynxCompanion v3.4.142` (`versionCode: 20261588`)
- **Commit Induk**: Branch `main` (pendahulu `9ca7de35`, rilis `7.0.0-RC536`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `CD813CBF9BAA454568BC1E25480F2809665A18274DBAF48E07B115E13D89282B` (pada `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `liblynxhud.so`)
- **Perubahan Nyata (Perombakan Material Design 3 & Ergonomi Menyeluruh)**:
  1. **Fondasi `LynxTheme` MD3 & Primitif Bersama (`designsystem/theme/LynxTheme.kt`, `LynxSegmentedTabRow.kt`, `LynxDialogsAndSheets.kt`)**:
     - Memasang root `MaterialTheme` (`darkColorScheme`, `LynxTypography >= 11.sp`, `LynxShapes`) + `enableEdgeToEdge()` di `MainActivity.kt`, menaikkan kontras `TextTertiary` ke `#8899B0`, dan merambatkan warna aksen dinamis + `SnackbarHost` MD3 ke seluruh tab.
     - Menyatukan `11` *TabRow* & `ScrollableTabRow` menjadi `LynxSegmentedTabRow` (`48.dp+`, scroll otomatis layar sempit), menyatukan seluruh header sub-halaman ke `LynxSubscreenTopBar`, membakukan `LynxConfirmDialog`, `LynxModalBottomSheet`, dan `LynxSearchField`, serta memperbaiki bug ketuk `LynxSwitch` dan pemotongan lencana di `LynxNavigationCards.kt`.
     - Memecah `LegacyUiTextResources.kt` (`3.994` entri) menjadi 6 fungsi *chunk* agar lolos batas *bytecode* JVM `<clinit>`.
  2. **Restrukturisasi Shell, Profil, Tuning & Tools (`MainDashboard.kt`, `TuningTabContent.kt`, `ToolsTabContent.kt`, 5 Sub-Agen Modul)**:
     - Menyembunyikan *bottom capsule* saat membuka sub-halaman detail, mengelompokkan `Tuning Hub` menjadi 4 kategori visual yang tenang, membuang spasi kosong ganda, virtualisasi `LazyColumn` pada CPU/GPU/Log/Dmesg, serta menaikkan seluruh tipografi aplikasi ke `>= 11.sp` dan target sentuh kontrol/dialog ke `44–48.dp`.
     - Menghapus `24` berkas UI/layanan mati & duplikat (`7.990+` baris kode berlebih dibersihkan), memperbaiki dialog ganda `CustomCurrentLimitDialog`, memperbaiki inisialisasi `CpuSwipeableSubscreen` / `GpuSwipeableSubscreen`, mengganti nilai palsu (`"38°C"`, `"1080×2460 (xxhdpi)"`), meringkas paragraf teknis Audio/Tweak agar nyaman dibaca, serta menambahkan `LynxConfirmDialog` untuk aksi berisiko tinggi (Thermal *Safety Dominant*, GPU *Extreme*/Purge, Flasher multi-warning + checkbox non-backup, Audio/System reset/reload, Benchmark cancel guard, dan `MediaCodecSubscreen` mediaserver restart).
  3. **Perbaikan Floating HUD, Overlay, Toasts & Cutout (`service/*`, `feature/hud/**`, `LynxModeToastHud.kt`)**:
     - Menambahkan tombol tutup (`X`) konsisten di seluruh `6` gaya *Classic Floating HUD*, memperbaiki *overflow* lebar `HudTopRibbon`/`HudDeckBanner` dan kontras `HudGhostText`, mengaktifkan *tap-to-open* `SidekickEdgeTab`, menyelaraskan preview `HudMiniSettings` dengan kapsul live, serta memperbaiki bug `readHudBadgeBounds` cutout, bug ganti gaya `LynxToastOverlayService`, dan `RECEIVER_NOT_EXPORTED`.
  4. **Paritas Lokalisasi Lengkap**: Sinkronisasi `+204` entri statis dan `+20` pola dinamis (`5.689` `<string>`, `4` `<plurals>` identik di `values`, `values-id`, `values-en`).
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus pada `32` berkas uji (`0` gagal, `0` skipped, `0` error), termasuk `LocalizationParityTest`.
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.142` (`versionCode 20261588`) terpasang; verifikasi tangkapan layar langsung pada **Dashboard**, **Pusat Tuning** (4 kelompok kategori + aksen aktif konsisten), **CPU Performa** (`LynxSubscreenTopBar`, `LynxSegmentedTabRow`, tanpa *double dock* di bawah), **Pusat Alat & Lab** (bebas pemotongan lencana), dan **Flasher** (`48.dp` refresh, kartu rapi, tanpa overlap navigasi bawah).

### `7.0.0-RC529` (`versionCode: 1221`) — *2026-12-02*
- **APK**: `LynxCompanion v3.4.141` (`versionCode: 20261587`)
- **Commit Induk**: Branch `main` (pendahulu `350e8fa7`, rilis `7.0.0-RC528`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `CAA8C30FC21C31FF16FCF37E115EC93CE5D4B993822E59C4E9BB3D87F9B1243B` (pada `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `liblynxhud.so`)
- **Perubahan Nyata**:
  1. **Infrastruktur Multi-Locale & Runtime (`AppLocale.kt`, `LynxText.kt`, `LegacyUiTextResources.kt`)**:
     - Sinkronisasi `setLocales(LocaleList(locale))` pada `AppLocale.wrap()`, penambahan helper non-Composable `localizeUiText(context, source)`, serta lokalisasi detail status terpisah di `SubsystemCategoryCard` & `ToolCategoryCard` (`LynxNavigationCards.kt`) dan pembersihan penggunaan `Text` Compose mentah (`HudSpeedometerGauges.kt`, `RealDischargeStepHistoryCard.kt`).
     - Pemisahan resource tombol *Restart Daemon* (`settings_daemon_restart`: `"Mulai Ulang"` / `"Restart"`) di `SettingsTabContent.kt` agar tidak bentrok dengan konfirmasi `"Reboot"` pada Flasher.
  2. **Paritas 100% ID/EN & Lapisan Dalam UI (`values`, `values-id`, `values-en`)**:
     - Penyetaraan penuh `5.465` `<string>` dan `4` `<plurals>` beserta aturan dinamis `dynamicUiTextResources` (termasuk pesan respons `lynxd devopts`/`network`, `"Maks {0}°C"`, string multi-baris, dan `TuningCategory`).
     - Pelokalisasian seluruh `Toast.makeText` non-Composable, layanan *floating HUD/overlay* (`LynxModeToastHud.kt`, `LynxToastOverlayService.kt`, `LynxFloatingHudService.kt`, `HudLayoutStyles.kt`), serta `78` label aksesibilitas `Icon` (`contentDescription` bernama maupun posisional).
  3. **Pengujian Paritas Permanen (`LocalizationParityTest.kt`)**:
     - Gerbang uji otomatis untuk kesetaraan kunci XML, *format specifier*, bebas kosakata Indonesia di `values-en`, dan validitas seluruh `Regex`/`R.string.*`.
- **Verifikasi Uji Nyata**:
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `131/131` lulus pada `32` berkas uji (`0` gagal, `0` skipped, `0` error).
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): `LynxCompanion v3.4.141` (`versionCode 20261587`) terpasang, antarmuka bahasa Inggris diverifikasi langsung lewat tangkapan layar pada **Settings**, **Tools & Lab Hub**, **Tuning Center**, dan **Subsystem & Deep Tunables**, serta 5 penyempurnaan minor yang ditemukan dari inspeksi layar (*Restart* button, label warna aksen, `ToolCategoryCard`, `0.25x (Flash)`, `Maks °C`, dan `Icon` posisional) langsung diperbaiki dan di-build ulang (`131/131` lulus + APK terpasang).

### `7.0.0-RC528` (`versionCode: 1220`) — *2026-12-02* — `350e8fa7`
- **APK**: `LynxCompanion v3.4.140` (`versionCode: 20261586`)
- **Commit Induk**: Branch `main` (pendahulu `41592203`, rilis `7.0.0-RC528`)
- **Biner `lynxd` (`aarch64-linux-android`, bit-identik)**:
  - `SHA256`: `16A985C9A988CFF98F28FC71CCE62864587B94DD32F4AEE875766342070DBA7A` (pada `system/bin/lynxd`, `LynxCompanion/app/src/main/assets/lynxd`, `LynxCompanion/app/src/main/assets/bin/lynxd`, dan `liblynxhud.so`)
- **Perubahan Nyata**:
  1. **Perombakan Halaman Pengaturan & Preferensi (`SettingsTabContent.kt`, `LynxViewModel.kt`, `LynxViewModelMemoryNetwork.kt`)**:
     - Persistensi `selected_accent` via `SharedPreferences("lynx_app_preferences")` saat startup (`restorePersistedAccent()`) & saat pemilihan swatch warna (tahan terhadap `Activity.recreate()` / ganti bahasa & restart).
     - Kartu status mesin faktual (status & PID daemon `lynxd` + tombol *Restart Daemon*, manajer root dari `RootCapabilityChecker`, SoC asli + deteksi spoofer, SELinux, dan kecocokan revisi modul vs `BUNDLED_LYNXD_REV`).
     - Grid swatch berlabel (`AccentSwatchGrid`, target sentuh `>= 48.dp`), kontrol gaya feedback profil (`modeFeedbackStyle` + `DualMorph`), utilitas ekspor paket diagnostik ZIP, serta backup/restore/reset konfigurasi dengan dialog konfirmasi.
  2. **Relokasi Pemulihan Media Stok (`MediaCodecSubscreen.kt`)**:
     - Memindahkan aksi pemulihan properti media stok & restart *media server* dari Pengaturan ke **Tools → Akselerasi Video & Codec** lengkap dengan dialog konfirmasi.
  3. **Sistem Opsi Pengembang Dinamis — Universal QC & MTK (`devopts.rs`, `runner.rs`, `game.rs`, `lifecycle_hooks.rs`, `service.sh`, `SystemDevOptsTab.kt`, `SystemSubscreen.kt`, `LynxDevOptsRepository.kt`, `LynxViewModelDevOpts.kt`)**:
     - Probing kemampuan perangkat nyata (`cgroup.freeze`/`/proc/cgroups` untuk `cached_apps_freezer`, API level untuk blur & phantom guard, paket driver `pm list packages`, dan fitur hardware Bluetooth) sebelum menampilkan atau menulis tuning.
     - Mekanisme **Snapshot Baseline OEM** (`/data/adb/lynx/devopts_baseline.json`) dengan sentinel `"__NULL__"` untuk kunci yang aslinya `null` agar terhapus bersih (`settings delete` / `resetprop --delete`) saat restore manual maupun `uninstall`.
     - Tab ke-4 **`Opsi Dev`** di `SystemSwipeableSubscreen` (*Animasi & Blur Adaptif*, *Freezer & Dynamic Game BG Limit*, *Debugging logd 3×2 / Stay Awake OLED Warning / ADB Verifier*, dan *Pemulihan OEM*), sinkron dengan `AndroidFrameworkUiCard`.
     - Penghapusan paksaan `disable_window_blurs 1` di `service.sh` & `runner.rs` (diganti `apply_boot_blurs_policy()`).
  4. **Integrasi Lintas-Domain Tanpa Duplikasi**:
     - *Jaringan (`network.rs`, `NetworkTuningCards.kt`, `LynxSystemControlRepository.kt`)*: Penambahan sakelar *Akselerasi Hardware Tethering* (`tether_offload_disabled`) dan manajemen `mobile_data_always_on` (`0` pada *Balance* Wi-Fi, `1` siaga saat *Game*).
     - *GPU & Display (`GraphicsPipelineProbe.kt`, `GraphicsDriverHwuiCard.kt`, `LynxGpuDisplayComponents.kt`)*: Validasi nyata paket *Game Driver / ANGLE* yang benar-benar terpasang.
     - *Audio (`AudioSubscreen.kt`)*: Pengecekan hardware Bluetooth untuk kontrol *Bluetooth Absolute Volume*.
  5. **Tata Kelola Ledger (`RELEASE_LEDGER.md`, `AGENTS.md`)**: Menjadikan pembaruan buku besar ini kewajiban default pada setiap rilis.
- **Verifikasi Uji Nyata**:
  - Rust ARM64 di `Infinix X698` (`192.168.1.7:5555`): `devopts` (`4/4` lulus), `network` (`5/5` lulus).
  - Kotlin JVM `./gradlew.bat testDebugUnitTest`: `128/128` lulus (`0` gagal).
  - Build Release `./gradlew.bat assembleRelease`: selesai bersih (`BUILD SUCCESSFUL`).
  - Uji live & visual pada `Infinix X698` (`192.168.1.7:5555`, Android 14 SDK 34): UI Pengaturan (`v3.4.140`, `7.0.0-RC528`, `KernelSU`, `MT6781`), tab `Opsi Dev` (`64K` normalized, grid 3×2, snapshot `19` kunci OEM + restore ke nilai awal), dan relokasi **Pemulihan Media Stok & Default** di **Akselerasi Video & Codec** terverifikasi langsung lewat tangkapan layar.

---

### `7.0.0-RC527` (`versionCode: 1219`) — *2026-12-02* — `41592203`
- **APK**: `LynxCompanion v3.4.139`
- **Biner `lynxd`**: `SHA256: 2655FEDF5ED0944B3A4C1674B0CFF2DF6E7FFE0E1F62073FE30DD150EFC5E8AE`
- **Perubahan Terverifikasi**:
  - Desain ulang kartu pemulihan & reboot Flasher (`FlasherSafetyToolsCard`, `RebootTargetTile`, `RebootTargetRow`) menjadi grid responsif 3 target dengan dialog konfirmasi dan kartu baris **Reset Tuning ke Bawaan**.
  - Penghapusan blokir UI *main-thread* pada `MediaCodecSubscreen.kt` (`LazyColumn`, `declared_codecs` XML native via `lynxd media status`, caching streaming 256 KiB di `media_catalog.rs`).
  - Migrasi navigasi tab `LogDiagnosticsSubscreen.kt` ke `LynxTabPager`.

### `7.0.0-RC526` (`versionCode: 1218`) — *2026-12-02* — `0a4bd978`
- **APK**: `LynxCompanion v3.4.138`
- **Biner `lynxd`**: `SHA256: BC373415DD34DBC8AE766B2E4ED7FB3C07BCBD77E481F5679C2199FF03933495`
- **Perubahan Terverifikasi**:
  - Perisai fokus *StatusBar / NotificationShade* (`ForegroundDetector::is_transient_system_overlay()`) agar menarik panel notifikasi tidak memutus mode game atau memicu *cooldown*.
  - Sanitasi kandidat `top-app` (`detector.rs`) dan eliminasi warning `EFAULT (os error 14)` pada `/proc/gpufreq/gpufreq_opp_freq`.

### `7.0.0-RC525` (`versionCode: 1217`) — *2026-12-02* — `975f36cf`
- **Perubahan Terverifikasi**: Pemulihan otomatis MicroSD `48 MHz → 96 MHz SDR104` saat suhu baterai dingin & idle, eksekusi asinkron `nvt_game_mode`, perbaikan switch IRQ/schedutil, dan `dontaudit` sepolicy tambahan.

### `7.0.0-RC524` — *2026-12-01* — `db7e205e` (`v3.4.138`)
- **Perubahan Terverifikasi**: Koreksi `read_ahead` UFS/eMMC, penyesuaian anti-fragmentasi F2FS, `dontaudit` AVC, dan penjaga BT/audio `sysbta`.

### `7.0.0-RC523` — *2026-12-01* — `2dcc1bac`
- **Perubahan Terverifikasi**: Mesin anti-lag pasca-boot, konfigurasi VM *classic-LRU*, dan akselerasi boot eMMC/low-RAM.

### `7.0.0-RC522` — *2026-12-01* — `289132d8` (`v3.4.137`)
- **Perubahan Terverifikasi**: *Self-heal* kebijakan Bluetooth/audio GSI, prioritas `sysbta`, dan peredaman log `pnpmgr`.

### `7.0.0-RC521` — *2026-12-01* — `badb8b87` (`v3.4.136`)
- **Perubahan Terverifikasi**: Perlindungan menyeluruh profil & aturan per-aplikasi pengguna saat update modul serta pembaruan *installer* APK anti-*race*.

### `7.0.0-RC518` – `7.0.0-RC520` — *2026-12-01* — `84fd6676`..`7712a9a5` (`v3.4.133`–`v3.4.135`)
- **Perubahan Terverifikasi**: Pemulihan aktif `uclamp.min` EAS, penghilangan spam log guardian, akurasi pembacaan `active_ic` charger, penyelarasan `<47.0C` DV2 re-arm, dan perapian kemasan arsip 7z.

---

## 🏛️ Tonggak Arsitektur Historis (2023 — Nov 2026)

| Periode / Versi | Hash Commit | Tonggak Nyata |
| :--- | :--- | :--- |
| **Agu 2023** | `1ddb2bba` | Commit perdana repositori Lynx (*Initial commit*, modul root Qualcomm Snapdragon berbasis skrip shell). |
| **Jan–Feb 2024** | `46792496`..`10efd6bc` | Penambahan dokumentasi pengguna multibahasa (`UserGuide-ID.md`, `UserGuide-EN.md`), pelacakan `changelog.md`, dan sistem OTA `update.json`. |
| **Mar–Okt 2025** | `a25ad898`..`a8aaa567` | Otomatisasi GitHub Actions (`auto_update.yml`), penambahan `LICENSE`, dan pembaruan aset web awal. |
| **Sep 2026 (`v3.0.1`–`v3.0.5`)** | `c68ac619`, `4c05c600`, `88d3b364` | Ekspansi *Deep Hardware Scanner v2* (450+ node sysfs), audit 18 sub-sistem `LynxCompanion`, serta perbaikan OPP KHz vs indeks frekuensi. |
| **Okt 2026 (`7.0.0-RC1`–`RC200`)** | `0b5bbecb`, `245c1b16`, `7108c790` | **Migrasi 100% mesin inti ke daemon native Rust `lynxd v0.5.0`** (`0b5bbecb`), arsitektur Zero-Shell Compose (`RC143`), dukungan penuh Adreno KGSL & MTK GED (`RC161`–`RC164`), serta HUD melayang ringkas (`RC200`). |
| **Nov 2026 (`RC300`–`RC500`)** | `48105a06`, `9769a589`, `193f800b`, `f2e77393` | Kokpit monitor HUD (`RC300`), proteksi QC 3.0 & penjinakan `rerun_apsd` (`RC400`), Unified Network Engine `lynxd` (`RC442`), optimasi CPU daemon 8× lebih hemat (`d914d631`), dan perombakan diagnostik & forensik log (`RC500`). |
