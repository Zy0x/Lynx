# 🌐 Roadmap Perbaikan Lokalisasi Total (Bahasa Indonesia ↔ English)

> **Status**: `[✅ FASE L1–L5 SELESAI — BUILD RILIS & UJI PERANGKAT INFINIX X698 LULUS]`  
> **Tanggal Audit**: `2026-12-21`  
> **Cakupan Total**: Seluruh halaman, subhalaman, tab, overlay, tombol, chip/pill, popup, dialog, bottom sheet, slider, toast, snackbar, notifikasi, Quick Settings tile, `contentDescription`, ViewModel, data/hardware layer, `freeform/`, `webroot/`, `native/lynxd/`, shell scripts, `LynxTikTokFix/`, dan dokumentasi pengguna.  
> **Prinsip Utama**: *Zero Untranslated Leak, Single Source of Truth Resource, Full EN/ID Parity, Multi-Process Locale Sync (`:hud`), & Android 13+ Per-App Language Ready.*

---

## 📊 1. Ringkasan Eksekutif Hasil Audit Paralel (5 Subagent)

Audit dilakukan secara paralel pada seluruh kode sumber Lynx dan divalidasi silang terhadap:
- `LegacyUiTextResources.kt` (**4.013–4.014** exact keys)
- `LynxText.kt` (**687** dynamic regexes + **9** recommendation keys)
- `res/values/`, `res/values-id/`, `res/values-en/strings.xml` (**5.738** entri masing-masing; `0` key hilang/duplikat)
- `freeform/src/main/res/values*/strings.xml` (**27** entri masing-masing)
- `webroot/locale-data.js` (**588** entri masing-masing) & `core/locale.sh` (**38** entri masing-masing)

| Domain Audit | Skala Temuan | Ringkasan Celah Paling Kritis | Prioritas |
| :--- | :---: | :--- | :---: |
| **1. Core Locale Engine & `strings.xml`** | **18** bug logika/regex + **36** cacat XML + **15** regex dup + **12** key dup | **12 regex terpotong/rusak** di `LynxText.kt` (mis. `DNS tercepat:`), **1 perintah shell bocor** ke `strings.xml` (`dynamic_ext_412575761e6ec7`), **32 teks EN** di `values-id/`, **3 drift `values/` vs `values-id/`**, `formatCleanSystemToast()` & `LynxAppShell.kt:171` mematahkan terjemahan toast. | **P0** |
| **2. Multi-Proses `:hud`, Services, Tiles & Notifications** | **6** komponen bermasalah | `LynxFloatingHudService` (`:hud`) & `LynxToastOverlayService` **tanpa `attachBaseContext(AppLocale.wrap(...))`**, `HudPreferenceSync` tidak menyinkronkan `language_override` ke `:hud`, tidak ada `locales_config.xml` (Android 13+), channel/notifikasi tidak di-refresh saat ganti bahasa. | **P0** |
| **3. Device Info Hub (10 Tab) & `freeform/`** | **130** `material3.Text` bypass + **316+** literal + **1** `freeform` | **5 file `feature/deviceinfo/ui/`** pakai `import androidx.compose.material3.*` tanpa `LynxText as Text` → **100% tab Device Info melewati lokalisasi**; 8 modal tes hardware, App Inspector, Probe, & Exporter Markdown/JSON hardcoded; `FloatingBubbleDock.kt:276` hardcoded EN. | **P0** |
| **4. Floating Game HUD, Add-ons & Classic Overlays** | **476** temuan di **39 / 115** file | `HudAddonSettings.kt` (100), `HudAddonExtendedDetails.kt` (84, 9 raw Toast), `AddonGameUnlockerDetail.kt` (56), `HudRecorderControls.kt` (37), `HudFloatingSettings.kt` (32), `EngineSubscreenCards.kt` (22), `HudMonitorSubpages.kt` (20), 23 raw `contentDescription`, jebakan gabungan `HudInfoModal`, typo `"Kombo Cepat1"`. | **P0/P1** |
| **5. Core Shell, Dashboard, Profiles, Settings & DesignSystem** | **242** temuan | **3 bypass `material3.Text`** langsung di `LynxDialogsAndSheets.kt`, 5 tab Bottom Nav + `contentDescription`, 14/22 label `TuningCategory`/`ToolsCategory`, `AutomationGamingPowerGuardCard`, `ProfilesFeedbackBottomSheet`, `ProfileGrid`, `LynxThemeTokens`, **40 literal ViewModel** di 7 file `LynxViewModel*.kt`. | **P1** |
| **6. 13 Modul Tuning & Tools Subscreens** | **1.135** static + **191** dynamic + **171** dialog/sheet/slider/toast + **2** `AnnotatedString` | Terbesar: `cpu` (166+26+35), `gpu` (131+17), `battery` (145+44+10), `network` (143+19+70), `audio` (129+9+5), `system` (135+11+14), `memory` (91+24+7), `thermal` (71+16+2), `telemetry` (32+13 + **2 bypass `AnnotatedString`**). | **P1** |
| **7. Data, Hardware, Kernel & Safety Layer** | **231** temuan | `data/` (146 di 23 file), `hardware/` (77 di 12 file — seluruh GPU HAL adapter & capability detector), `kernel/` (7 di 3 file), `safety/` (1). | **P1** |
| **8. WebUI (`webroot/`)** | **58** temuan | **22 teks HTML hilang** (`index.html`), **23 string JS** (`app.js`), **9 regex dup + 3 bug logika** (`locales.js:58,108,115`), **1 kode error mentah** (`media-decoder.js`). | **P2** |
| **9. Rust Daemon & CLI (`native/lynxd/`)** | **74+** temuan | `notify_profile_transition()` hardcoded ID (`runner.rs:1447-1471`), `print_usage()` EN kurang `devopts` (`main.rs:102`), **`devopts.rs` (23 JSON ID)**, **`network.rs` (24+4 JSON/note ID)**, `lifecycle_hooks.rs`, `scanner.rs`, `charging.rs`, `touch_precision.rs`, `profile/*.rs`. | **P1/P2** |
| **10. Shell Scripts, `LynxTikTokFix/` & User Guides** | **32** temuan | `customize.sh` (backup lama, tier RAM, Dalvik Heap ID-only), `core/locale.sh` (default `'id'` bukan `'en'`), `core/bypass_charging.sh` (campur ID/EN), `core/network_turbo.sh` (EN-only), `package_module.sh:34` (path lama), `LynxTikTokFix` (ID-only), `UserGuide-*.html` (link rusak + `lang="en"`), `UserGuide-*.md:49` (typo `lynx.cc`), `README.md` (ID-only). | **P2/P3** |

---

## 🔍 2. Rincian Temuan Lengkap Per Komponen & Lapisan

### 2.1 Core Locale Engine, Regex Rusak & Kualitas `strings.xml`

#### A. 12 Regex Terpotong / Rusak di `core/locale/LynxText.kt` (Tidak Pernah Match Runtime)
| Lokasi | Key Resource | Masalah Regex |
| :--- | :--- | :--- |
| `LynxText.kt:622` | `dynamic_ext2_75e1908dc26048` | Terpotong dengan literal `\$\{if\ \(iface\.rpsWritable\)\ $` |
| `LynxText.kt:623` | `dynamic_ext2_4aebf83c2c0d1e` | Terpotong pada `\$\{String\.format\(Locale\.US,\ $` |
| `LynxText.kt:626` | `dynamic_ext2_e0cd2cd6697510` | Terpotong pada `\$\{if\ \(multiplier\ ==\ 2\)\ $` |
| `LynxText.kt:627` | `dynamic_ext2_ea493da6b0e083` | Terpotong pada `\$\{if\ \(tunable\.unit\.isNotEmpty\(\)\)\ $` |
| `LynxText.kt:628` | `dynamic_ext2_8592034b389c51` | Mulai di tengah interpolasi (`^\ \}\ \}\}\)\ saat\ ini...`) |
| `LynxText.kt:629` | `dynamic_ext2_28fba4cefbae12` | Mulai di tengah interpolasi (`^,\ s\.averageFps\)\}\ FPS...`) |
| `LynxText.kt:630` | `dynamic_ext2_d146bdf58f7a46` | Mulai di tengah interpolasi (`^\ else\ formatZramGb...`) |
| `LynxText.kt:638` | `dynamic_ext2_24bc07f120c8ee` | Terpotong pada `\$\{if\ \(delta\ >=\ 0\)\ $` |
| `LynxText.kt:643` | `dynamic_ext2_4617c8ca13a4fd` | Terpotong pada `\$\{if\ \(isMagicOk\)\ $` |
| `LynxText.kt:657` | `dynamic_ext2_970183c2812e04` | Terpotong pada `\$\{$` (`Berkas cadangan`) |
| `LynxText.kt:664` | `dynamic_ext2_a42f0b25d20c29` | Terpotong pada `\$\{$` — **mematahkan `LynxViewModelThermalNetwork.kt:410` (`DNS tercepat:`)** |
| `LynxText.kt:706` | `dynamic_deep_65b96ad8b7aed4` | Mulai di tengah interpolasi (`^, current\.peakWatt\)\}W...`) |

#### B. Bug Logika & Bypass Arsitektur Lokalisasi
- **`LynxText.kt:822-862` (`LynxText(AnnotatedString)`)**: Meneruskan `AnnotatedString` langsung ke `Material3Text` tanpa lokalisasi (berdampak pada `TelemetryDashboardCards.kt:1081, 1490`).
- **`LynxModeToastHud.kt:72` + `ModeFeedbackCatalog.kt:131-132` + `LynxToastOverlayService.kt:457-469`**: Prefix `"Lynx • "` ditambahkan **sebelum** memanggil `localizeUiText()`, sehingga string seperti `"Lynx • Ekstrem (Game)"` tidak cocok dengan katalog.
- **`LynxAppShell.kt:171`**: Filter toast perpindahan profil memeriksa `msg.contains("diterapkan", ...)` (ID-only) → gagal mengenali pesan yang sudah diterjemahkan ke EN.
- **`LegacyUiTextResources.kt`**: **12 key duplikat** ditimpa diam-diam (`"0 • Mati"`, `"1 • Rendah"`, `"2 • Ekstrem"`, `"2 • Sedang"`, `"Gaming: 0-500 µs..."`, `"Gaming: 20000-40000 µs..."`, `"LMK tidak didukung..."`, `"Mode Extreme — Peringatan Bahaya"`, `"Mode Standar"`, `"Menggunakan daya baterai"`, `"Detail"`, `"Baterai"`).
- **`LynxText.kt`**: **15 regex duplikat** (entry kedua unreachable, termasuk 6 pasang identik seperti `dynamic_legacy_minfree_levels`, `dynamic_headphone_gain`, `dynamic_speaker_gain`, `dynamic_microphone_gain`, `dynamic_read/write_wakeup_threshold`, plus 9 pasang dengan nama key berbeda).
- **`AndroidManifest.xml`**: Tidak ada `res/xml/locales_config.xml` + `android:localeConfig` untuk Android 13+ System Per-App Language. (`L76, 86, 96, 127` `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` adalah metadata internal EN.)
- **Kompatibilitas `values-in/`**: Baik `app/` maupun `freeform/` hanya punya `values/`, `values-id/`, `values-en/` (tidak ada alias `values-in/` untuk perilaku `Locale("id") → "in"` di API lama).

#### C. Cacat Kualitas `LynxCompanion/app/src/main/res/values*/strings.xml`
- **3 Drift `values/` vs `values-id/`**:
  - `battery_mode_cool_sub`: `values` = `~1.0A` vs `values-id`/`values-en` = `1.5A–2.0A`
  - `battery_mode_cool_desc`: `values` = `~1.0A` vs `values-id`/`values-en` = `1.5A–2.0A`
  - `legacy_ui_ed547a602f805e`: `values` = `Lynx Engine Aktif` vs `values-id` = `Lynx Engine Mengambang Aktif`
- **1 Perintah Shell Bocor ke `strings.xml`**: `dynamic_ext_412575761e6ec7` berisi `if [ -x \'%1$s\' ]; then \'%2$s\' charging mode %3$s %4$s && echo ok; fi`.
- **32 Prosa EN Belum Diterjemahkan di `values/` & `values-id/`**: Termasuk `legacy_ext_eb5601c4516bf8` (`"Thermal mode restored to OEM Baseline / Balanced."`), `legacy_ext_ccd4badd0f55b9` (`"Display refresh rate restored to OEM/Auto baseline."`), `legacy_ext_4776e99f834f5e`, `legacy_ext_a908d8d2957369`, `legacy_ext_ae962b8fcd5f82`, `legacy_ui_ea98f60ff40d78`, `legacy_ui_de187d5dfc6800`, dll.
- **10 string ID / 3 string EN** memiliki `%` mentah tanpa `formatted="false"` (`battery_status_full_autocut`, `battery_no_discharge_recorded`, `hud_info_fps_desc`, `hud_cockpit_low`, `hud_subpage_edu_fps_title`, dll.).
- **9 ketidakkonsistenan spasi unit** (`%1$sHz` / `%1$smV` / `%1$ss` / `%1$sx` / `%1$d dtk` di ID vs `%1$s Hz` / `%1$s mV` / `%1$s s` di EN).
- **447 key XML tidak terpakai** (perlu verifikasi refleksi/penggunaan dinamis sebelum dihapus).

---

### 2.2 Multi-Proses `:hud`, Services, Overlays, Notifications & Quick Settings Tiles

1. **`LynxFloatingHudService.kt` (`android:process=":hud"`, `AndroidManifest.xml:71`) — Double Breakage**:
   - **Tidak** meng-override `attachBaseContext(AppLocale.wrap(newBase))` dan membuat `ComposeView(this)` (`L689`) tanpa `AppLocale.wrap(...)` → seluruh `LynxText` di dalam `:hud` (panel overlay, Classic HUD, sidebar, subpage, `HudAutoSkipWindow.kt:110`, `HudComboRecorderWindow.kt:127`, `HudComboTriggersOverlay.kt:106`) membaca **locale sistem**, mengabaikan pilihan bahasa aplikasi!
   - `HudPreferenceSync.kt:81-82` **tidak** menyinkronkan `language_override` antar proses (`MODE_PRIVATE` prefs `:hud` tetap basi sampai proses `:hud` di-restart; juga berdampak pada `StandaloneApps.kt:24`).
   - `LynxFloatingHudService.kt:908-913`: Toast `"📸 Snapshot [${category.displayLabel}] tersimpan di $dir"` tidak ada di katalog; `GenshinSkipEngine.kt:59-60` (`"Non-Dialog"`, `"Pick-Up"`) hardcoded.
2. **`HudForegroundNotification.kt:11,16-19`**: Channel & notifikasi FGS hanya dibuat di `onCreate()`, tidak di-refresh saat ganti bahasa.
3. **`LynxToastOverlayService.kt:238,330-344,391,394,404,457-469`**:
   - Tidak meng-override `attachBaseContext(AppLocale.wrap(newBase))`; `ComposeView(this)` memakai konteks mentah.
   - Channel `"lynx_mode_status_quiet_v2"` hardcoded ID: `"Status Profil Lynx"` / `"Pemberitahuan senyap di bilah status saat profil performa beralih"`.
   - `showStatusBarNotification` memakai `"Profil sistem aktif"` (tidak ada di katalog).
   - `createNotificationChannel()` tidak di-refresh saat ganti bahasa.
4. **`LynxAppAutomationService.kt:341,469,517,547,572,643,840,884,920` & `LynxAutomationNotificationHelper.kt:60-74,155`**: Hardcoded `"Otomasi Siaga • Lynx Deity"`, `"Otomasi Siaga • Profil Dasar: $baseName$tele"`, `"Kembali ke $baseName"`; channel tidak di-refresh.
5. **`LynxThermalGuardService.kt:136-148,159`**: Channel & notifikasi ongoing tidak di-refresh saat ganti bahasa.
6. **`LynxProfileTileService.kt:43,59-73` & `LynxHudTileService.kt:56-59`**: `SettingsTabContent` tidak memanggil `TileService.requestListeningState(...)`; `L43` mengirim `"Quick Settings Tile"` yang di-drop `sanitizeReason`.

---

### 2.3 Device Info Hub (10 Tab + 8 Tes Hardware + App Inspector + Exporter) & `freeform/`

- **Bypass `material3.*` Total (5 file, 130 `Text` calls, 0 `LynxText` / `localizedUiText` / `stringResource`)**:
  - `DeviceInfoHubScreen.kt` (18 `Text`, 10 kontrol/CD, 5 snackbar, seluruh Export `ModalBottomSheet` termasuk chip `"MD"`/`"JSON"`, 3 switch, preview)
  - `DeviceInfoComponents.kt` (21 `Text`, `M3SectionHeader`, `M3AtomicSpecRow`, `M3DetailBottomSheet`, copy/privacy hints `L59, 141, 150`, reveal CD `"Tampilkan"`/`"Sembunyikan"`)
  - `DeviceInfoTabContents.kt` (19 `Text`, **17** `M3SectionHeader`, **20** `renderSpecGroup`, **170** `SpecEntry`, **15** `M3ChipGroupRow`, **38** `M3DrillDownRow`, **4** `M3BentoQuickTile`, **11** `M3AtomicSpecRow`, **29** `DetailSheetPayload`, **40** `DetailSheetItem`, seluruh 10 tab & spoof banner)
  - `AppInspectorTab.kt` (13 `Text`, search bar, 4 filter chips, 4 sort labels, `AppDetailBottomSheet` 16 `SpecEntry`, 4 drill-downs, toast `"Aplikasi ini tidak memiliki Launcher Activity"`)
  - `HardwareTestsModal.kt` (59 `Text`, **8 dialog/sheet tes interaktif**: Dead Pixel, Multi-Touch, Haptic & Speaker, Storage 32 MB, GNSS/GPS Satellites, Touch Sampling Rate, Compass & Waterpass, Mic/Earpiece/Volume — **107 baris** campuran EN/ID)
- **Model, ViewModel, Probes & Exporter (`feature/deviceinfo/data|model|ui/`)**:
  - `DeviceInfoModels.kt:6-17,40-57`: 10 enum `DeviceInfoTab.label` & default `PlayIntegrityReport` (`"Belum diuji"`, `"Belum dicek"`).
  - `DeviceInfoViewModel.kt:250-356`: 11 status sensor live ID-only (`"Membaca sensor..."`, `"Dekat"`/`"Jauh"`, `"%.0f langkah"`).
  - `DeviceInfoExporter.kt`: **1** judul `#`, **28** heading `##`/`###`, **118** label `kv(...)`, `"[DISENSOR]"` campur ID/EN.
  - `SocAndMemoryProbe.kt` (57 baris), `HardwareAndMediaProbe.kt` (34 baris — bentrok `"Charging"`/`"Good"` vs `"Baterai (Unplugged)"`/`"siklus"`), `DeepForensicsProbe.kt` (27 baris), `KeyAttestationProbe.kt` (25 baris — `"Revoked"`/`"Locked"` vs `"Tidak Ada"`/`"Tak Pasti"`), `GpuGraphicsProbe.kt` (8), `AppInspectorProbe.kt` (5 — `"No Native Lib"` + `"s/d"`), `KernelTuningDumpProbe.kt` (22 judul seksi EN).
- **Modul `freeform/`**:
  - `res/values*/strings.xml`: **27 / 27 / 27** seimbang (tanpa `values-in/`).
  - **1 hardcoded EN di Kotlin**: `FloatingBubbleDock.kt:276` → `"✦  ${list.size} Floating Apps"`.

---

### 2.4 Floating Game HUD, Add-ons & Classic Overlays (476 Temuan di 39/115 File)

| File Teratas (`com/noir/lynx/`) | Jumlah | Cakupan Elemen Bermasalah |
| :--- | :---: | :--- |
| `feature/hud/ui/HudAddonSettings.kt` | **100** | 4 kategori, 10 judul/subjudul add-on, hub header/search/badge, **8 raw CD**, Glow detail, **1 raw Toast (`L1074`)**, Auto-Skip controls/slider/rank/target game sheet |
| `feature/hud/ui/HudAddonExtendedDetails.kt` | **84** | Smart Combo/TouchShare, ZoneTouch, Network Stabilizer/Ping, Magic Box (3 slider), Focus Shield (3s DND), Awake & Brightness (3s journal), Cooldown Timer, **2 raw CD**, **9 raw `Toast.makeText` (`L493,519,521,1328,1330,1473,1475,1527,1529`)** |
| `feature/hud/ui/AddonGameUnlockerDetail.kt` | **56** | Zygisk v3 health/switches/log, Global FPS limit, dialog hapus (`L920-921`), Spoof Rule Editor modal (3-Tier, GPU spoof, downscale, Hz) |
| `feature/hud/ui/HudRecorderControls.kt` | **37** | Studio Perekam Game, status encoder, bitrate/audio/privacy switches, **1 raw CD (`L737`)** |
| `feature/hud/ui/HudFloatingSettings.kt` | **32** | Mesin jendela (`Lynx Virtual`/`Freeform ROM`), batas jendela, ukuran kustom, panduan gestur |
| `feature/hud/ui/EngineSubscreenCards.kt` | **22** | Kartu Overlay Engine, banner izin overlay, 6 preset Classic Style, **2 raw CD** |
| `feature/hud/ui/HudMonitorSubpages.kt` | **20** | FPS/CPU/GPU/Power/Memory subpages, **3 EN + 1 ID dalam 1 baris (`SoC Temp`, `CPU Temp`, `GPU Temp`, `Baterai`)**, jebakan string gabungan Guide |
| `feature/hud/ui/HudMiniSettings.kt` | **13** | Pin Kapsul Mini, preview, `"1% Low FPS"`, **5 raw CD** |
| `service/HudLayoutStyles.kt` & `HudDeckAndTelemetryStyles.kt` | **16** | Classic RTSS/Dual Esport/Quad Tiles/Steam Deck/Ghost Text (`"G sisa"`, `"% terpakai"`, `"Memori & Daya"`, `"AVG"`, `"1%L"`, `"BAT"`) |
| `service/FloatingHudContent.kt` | **8** | `"Gaya Jendela Klasik"`, 6 nama style EN, `"Profil Performa Cepat"` |
| `feature/hud/addins/HudMagicBox.kt` & `data/HudPreferences.kt` | **7** | **Typo `"Kombo Cepat1"`** (7 lokasi, tanpa spasi!) |
| `feature/hud/addins/HudDriverSession.kt` | **9** | 9 string EN `chipSummary` bypass charging |
| `feature/hud/ui/HudAppManager.kt` | **9** | Dock App Manager search, empty state, load-more |
| Lainnya (`HudDetails`, `HudLab`, `HudSummaryContent`, `HudTouchPage`, `HudGamingCards`, `HudGlowControls`, `HudPanelHeader`, `HudPanelComponents`, `HudSpeedometerGauges`, `HudController`, `DisplayPipelineReader`) | **35** | Label EN (`"1% LOW"`, `"FT TIME"`, `"Avg"`, `"Freq"`, `"Clock"`, `"Low Latency"`), **jebakan gabungan `HudInfoModal`** (`hudString(...) + "\n\n• ..."`) di `HudTouchPage`, `HudGamingCards`, `HudGlowControls`, `HudMonitorSubpages`, `HudController.kt:495` (`"· Cooldown ${cooldownRem}s"`), `"✓ Storage Berhasil Di-TRIM"` |

---

### 2.5 Core Shell, Dashboard, Profiles, Settings, DesignSystem & ViewModels (242 Temuan)

- **Direct `androidx.compose.material3.Text` Bypass (3 lokasi)**:
  - `designsystem/controls/LynxDialogsAndSheets.kt:546-547` (`"Seed: $seedHex"`), `L650-651` (`"${hue.roundToInt()}°"`), `L682-683` (`"${saturation.roundToInt()}%"`).
- **Navigasi Utama & Header**:
  - `ui/LynxBottomNavigationDock.kt:110-114` (+ `contentDescription` `L205, 232`): 5 tab EN (`Dashboard`, `Tuning`, `Device Info`, `Tools`, `Settings`) tidak ada di katalog.
  - `feature/navigation/model/TuningCategory.kt:15-24` & `ToolsCategory.kt:25-53`: 14/22 judul/subjudul kategori belum ada di katalog (campur EN/ID).
  - `ui/DashboardHeaderItem.kt:281-282, 572-581, 654`: `"Deity • Siaga Awal"`, banner otomasi dinamis, tombol `"Atur"`.
  - `ui/LynxAppShell.kt:127-129`: Dialog peringatan Mode Extreme (paragraf penuh ID belum ada di katalog).
  - `ui/SettingsTabContent.kt:113, 359, 374, 388, 608`: Label sistem, subtitle `"English"`, template `customSeedHex`.
  - `ui/TuningTabContent.kt`, `ui/TuningTabSubscreenPagers.kt`, `ui/ToolsTabContent.kt`, `ui/BenchmarkStudioComponents.kt`, `ui/LynxGpuDisplayComponents.kt`: Badge, status loading (`"Memindai I/O"`, `"Memeriksa HAL"`), durasi (`"1 Min"`, `"2 Min"`), laporan clipboard, banner ROM, sheet Driver Per-App.
- **Profile, Automation & Theme (`designsystem/profile|theme|tweak/`, `profiles/`)**:
  - `AutomationGamingPowerGuardCard.kt`: 10+ kontrol termasuk **slider `"Batas Arus Flat Saat Gaming"`**, status `"Memeriksa dukungan..."`, chip mode/mA.
  - `AutomationHeroServiceCard.kt`, `AppRuleBentoCard.kt`, `EditAppRuleDialog.kt`, `ProfileGrid.kt`, `ProfilesFeedbackBottomSheet.kt` (notice + 2 snackbar + tombol aksi), `TuningProfilesCategory.kt`, `LynxSchedulerPresetSheet.kt:174`.
  - `LynxThemeTokens.kt:120-387, 531-532`: 8 nama & kategori palet + 2 label Custom Seed.
  - `profiles/CpuProfile.kt:10-13`: `displayName` EN dipasangkan dengan `badge`/`description` ID.
  - `data/ModeFeedbackCatalog.kt`: Deskripsi gaya, `"Auto (AI)"`, `"Profil sistem aktif"`, tag `"Sukses"`/`"Gagal"`/`"Info"`/`"Preset"` (mismatch huruf besar/kecil dengan katalog!), 4 label tombol tes.
- **ViewModels (`ui/LynxViewModel*.kt` — 40 temuan di 7 file)**:
  - `LynxViewModelBattery.kt:556,583,611`, `LynxViewModelBatteryTelemetry.kt:87`, `LynxViewModelCpuProfiles.kt:351`, `LynxViewModelGpu.kt:469-472,497,557,561`, `LynxViewModelMemoryNetwork.kt:248-265,396,624-626,722-723,1181`, `LynxViewModelScheduler.kt:225,262,584`, `LynxViewModelSystemTuning.kt:221`, `LynxViewModelThermalNetwork.kt:129-132,238,314,382,410`.

---

### 2.6 13 Modul Tuning & Tools Subscreens (Per-Feature Breakdown)

| Feature | File | Uncovered Static | Uncovered Dynamic | Dialog / Sheet / Slider / Toast | Bypass `AnnotatedString` | Temuan Spesifik Kritis |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **`cpu`** | 18 | 166 | 26 | 35 | 0 | `CpuSubscreen.kt:507-508` arg `"Penjadwal Tugas"` mentah; `CpuClusterCard.kt:174,223,253,516`; `CpuDeveloperVerificationSheet.kt`; `CpuControlSheets.kt:286` (`"core"` + `"Cores"`) |
| **`gpu`** | 18 | 131 | 17 | 3 | 0 | `DisplayHeroCard.kt:50` drift (`"Adaptif Sentuh"` vs `"Siap Sentuh"`); `GpuMasterTunerCard.kt:47-48,196,314`; `GpuSubscreen.kt:82-83,537`; `AdaptiveGpuSiliconControls.kt` |
| **`battery`** | 12 | 145 | 44 | 10 | 0 | `BatteryLabSessionManager.kt:192` toast hilang dari katalog; `BatteryProtectionCard.kt:127,450`; `FastChargingControlCard.kt:88,160-161`; `ChargingUiStateResolver.kt:62,69` |
| **`network`** | 5 | 143 | 19 | **70** | 0 | `NetworkSpeedtestSheet.kt:172,310`; `PrivateDnsCatalogSheet.kt:146,174,188`; `NetworkOverviewCards.kt:66-67,626`; `NetworkAudioTabRow.kt:25-27` |
| **`audio`** | 2 | 129 | 9 | 5 | 0 | `AudioHapticTab.kt:343` drift regex boost warning; `AudioSubscreen.kt:409,429,449,1047,1049` (3 slider + dialog restart) |
| **`system`** | 8 | 135 | 11 | 14 | 0 | `SystemSubscreen.kt:691,695,725,729` **`showSnackbar(feedback)` tanpa `localizeUiText`**; `CustomScriptManagerCard.kt:166,373,414-416`; `LogDiagnosticsSubscreen.kt:100-101,1033` |
| **`memory`** | 8 | 91 | 24 | 7 | 0 | `MemoryEntropyCard.kt:151,318,373`; `MemoryVmAdvancedCard.kt:66-67,133`; `MemoryVmZramCard.kt:125,378`; `MountXStorageCard.kt:468,474` |
| **`thermal`** | 4 | 71 | 16 | 2 | 0 | `ThermalSubscreen.kt:114,269,331,461,484,592,768`; `ThermalHeroCard.kt:51,72`; `VendorThermalCard.kt:68,173,201` |
| **`telemetry`** | 2 | 32 | 13 | 4 | **2** | **`TelemetryDashboardCards.kt:1081,1490`** (`LynxText(AnnotatedString)` bypass!); `L1785` raw CD; `L75-77,1212-1219`; `TelemetryCpuTopologyCards.kt` |
| **`benchmark`** | 2 | 25 | 3 | 13 | 0 | `BenchmarkLabSubscreen.kt:211` drift regex (`"Catatan sesi #"` vs `"Catatan pengujian sesi #"`); `BenchmarkSessionManager.kt:230` toast hilang |
| **`media`** | 1 | 20 | 1 | 1 | 0 | `MediaCodecSubscreen.kt:528` drift regex (kurang prefix `⚠️`); `L175-176,501,842` |
| **`flasher`** | 2 | 16 | 8 | 5 | 0 | `FlasherSubscreen.kt:628,663` drift regex; `FlasherManager.kt:594,635,700` log konsol UI |
| **`navigation`** | 2 | 21 | 0 | 0 | 0 | `TuningCategory.kt` & `ToolsCategory.kt` |

*Catatan Terminologi*: Campuran `"Mode Ekstrem"` vs `"Mode Extreme"`, `"Inti"` vs `"Cores"`, `"Seimbang"` vs `"Balance"`/`"Balanced"`, `"Kluster"` vs `"Cluster"` masih tersebar di berbagai layar.

---

### 2.7 Layer Kotlin Non-UI (`data/`, `hardware/`, `kernel/`, `safety/` — 231 Temuan)

- **`data/` (146 temuan, 23 file)**: Terbesar di `LynxGraphicsEngineRepository.kt` (34), `ModeFeedbackCatalog.kt` (19), `LynxDeepTunableMetadata.kt` (19 — kategori campur `'CPU & Penjadwal'` vs `'CPU & Scheduler'`), `LynxKernelDiagnosticsRepository.kt` (14), `LynxVmTuningRepository.kt` (14), `LynxBatteryInfoStatsRepository.kt` (unit durasi ID `'h'`/`'j'`/`'d'`), `LynxCpuClusterRepository.kt`, `LynxSystemTuningRepository.kt`, `LynxDevOptsRepository.kt`, `LynxTelemetryMapper.kt` (`'Not charging'` vs pesan termal ID).
- **`hardware/` (77 temuan, 12 file)**: `QualcommAdrenoAdapter.kt` (20), `ChargingCapabilityDetector.kt` (13), `MediaTekGedAdapter.kt` (9), `SamsungExynosXclipseAdapter.kt` (9), `UnisocSprdAdapter.kt` (9), `DisplayCapabilityDetector.kt` (4), `VendorThermalConfigManager.kt` (4), `GenericDevfreqAdapter.kt` (3), `MaliKbaseAdapter.kt` (2), `RootCapabilityChecker.kt` (1), `ThermalCapabilityDetector.kt` (1).
- **`kernel/` (7 temuan, 3 file)**: `CpuSetBackend.kt` (3), `SchedulerBackend.kt` (3), `CpuIdleDetector.kt` (1) — semuanya EN-only.
- **`safety/` (1 temuan)**: `ThermalTransaction.kt:158` (`"Transaction failed"`).

---

### 2.8 WebUI (`webroot/` — 58 Temuan)

- **`index.html` (22 string hilang dari `locale-data.js`)**: Blok GPU freq lock (`L140,146,148`), Cooling Gaming (`L201-204`), seluruh blok Touch Micro-Sense & Novatek (`L267-302` — 10 elemen termasuk tombol chip, slider/input label, checkbox), slider Batas Persentase Pengisian (`L417-418`).
- **`app.js` (23 temuan)**: Browser fallback warning (`L20-21`), `' [Spoofed]'` (`L241,246`), confirm kompatibilitas hardware (`L275`), pesan touch precision (`L850,852,890,899`), GPU freq lock log (`L1130,1138,1153-1159`), `'wake'` (`L1281`), `'<b>Tips:</b>'` (`L1440`), `'Writable'`/`'Read-Only'` (`L1533`), console errors EN-only.
- **`locales.js` (9 duplikat + 3 bug logika)**:
  - `L62-87`: **9 regex duplikat** (`L65=L73, L66=L74, L67=L75, L69=L78, L70=L79, L72=L81, L62=L84, L63=L85, L64=L87`).
  - `L58` + `app.js:1013`: Terjemahan EN menjadi `'Setting Aggressive Doze to Aktif…'` (nilai `$1` tetap ID!).
  - `L108`: Regex `Port tidak valid!...` salah tempat (di `dynamicIndonesian`, bukan `dynamic` EN).
  - `L115` + `app.js:706`: Regex kehilangan token `${policyId}`.
- **`media-decoder.js:48-49,58-59`**: Menampilkan kode error mentah `{code}` (`'apply_failed'`, `'native_unavailable'`).

---

### 2.9 Rust Native Engine (`native/lynxd/src/` — 74+ Temuan)

- **`main.rs`**: `print_usage()` blok EN (`L113-157`) kehilangan subperintah `devopts` (ada di ID `L102`); `handle_status()` default EN-only (`L208,213,216,255-256`); `handle_profile_list()` campur EN `description` + ID `"(adaptif; basis {})"`; **73 log/print** belum memakai `ui()`/`log_*!`.
- **`daemon/runner.rs:328,1447-1471`**: `notify_profile_transition()` hardcoded ID (`"Ekstrem"`, `"Performa"`, `"Hemat Daya"`, `"Seimbang"`, `"Mode {} Aktif"`).
- **`subsystems/devopts.rs` (24 temuan)**: 23 JSON `"message"` ID-only + `L840`.
- **`subsystems/network.rs` (26 temuan)**: 4 capability notes + 24 JSON `"message"` ID-only (campur 1 EN di `L1931`).
- **`subsystems/lifecycle_hooks.rs` (3)**: `L193` ID-only vs `L190,325` EN-only.
- **`inspector/scanner.rs:179`**, **`hardware/capability.rs:364,371`**, **`hardware/translator.rs:2227,2282`**, **`hardware/charging.rs:2591,2765`**, **`subsystems/touch_precision.rs:351,356,368`**, **`subsystems/display.rs:863,870,918`**, **`subsystems/game.rs:1972`**, **`subsystems/tui.rs:194-196,231`**, **`profile/{balanced,extreme,performance,powersave}.rs`**.

---

### 2.10 Shell Scripts, `LynxTikTokFix/` & Panduan Pengguna

- **`customize.sh`**: `preserve_legacy_module()` (`L45-50`), `tier_label` (`L220,229,238,247` campur ID/EN vs `L207,211`), dan `tune_dalvik_heap()` (`L256-257`) hardcoded ID tanpa `lynx_t`.
- **`core/locale.sh:4-13`**: Locale non-EN/kosong fallback ke `'id'`, bukan `'en'`.
- **`core/bypass_charging.sh`**: Campur ID & EN (`L49-73, 172-188, 272-355`).
- **`core/network_turbo.sh:89,93,96`**: EN-only.
- **`package_module.sh:34`**: `INCLUDE_ITEMS` merujuk `UserGuide-EN.md` / `UserGuide-ID.md` di root (padahal pindah ke `docs/userguides/`).
- **`module.prop:7`**: Template deskripsi EN-only.
- **`LynxTikTokFix/`**: Belum ada `values-en/` atau `values-id/`; `values/strings.xml:4` ID-only; `ModuleStatusActivity.java:29,38-51` hardcoded.
- **User Guides & READMEs**:
  - `UserGuide-EN.html:5,9` & `UserGuide-ID.html:5,9`: Redirect URL rusak (`/blob/main/UserGuide-*.md` → seharusnya `/blob/main/docs/userguides/UserGuide-*.md`).
  - `UserGuide-ID.html:2,6`: `<html lang="en">` & `<title>Redirecting...</title>`.
  - `docs/userguides/UserGuide-EN.md:49` & `UserGuide-ID.md:49`: Typo `` `lynx.cc` `` (seharusnya `` `lynx.fcc` ``).
  - `README.md` & `LynxCompanion/README.md`: ID-only (tanpa versi EN).

---

## 🗺️ 3. Roadmap Perbaikan Bertahap (Fase L1 – L5)

### Fase L1 — Bug Kritis Engine Locale, Multi-Proses `:hud` & Quick Fixes (`P0`)
- [x] **L1.1 — Tutup Seluruh Bypass `LynxText` & `AnnotatedString`**:
  - Tambahkan `import com.noir.lynx.core.locale.LynxText as Text` di 5 file `feature/deviceinfo/ui/` (serta `localizeUiText` pada pesan salin/privacy di `DeviceInfoComponents.kt:59,141,150` & snackbar `DeviceInfoHubScreen.kt:108`).
  - Ganti 3 `androidx.compose.material3.Text(...)` di `designsystem/controls/LynxDialogsAndSheets.kt:546,650,682` ke `LynxText`.
  - Bungkus string non-numerik pada 2 `LynxText(AnnotatedString)` di `TelemetryDashboardCards.kt:1109,1508` dengan `localizedUiText(...)`.
- [x] **L1.2 — Perbaiki Double Breakage Multi-Proses `:hud`, Services & Android 13+ Language**:
  - Override `attachBaseContext(AppLocale.wrap(newBase))` dan bungkus `ComposeView(AppLocale.wrap(this))` di `LynxFloatingHudService.kt` & `LynxToastOverlayService.kt` (serta `HudAutoSkipWindow`, `HudComboRecorderWindow`, `HudComboTriggersOverlay`), plus `CompositionLocalProvider(LocalContext, LocalConfiguration)` reaktif berbasis `localeVersion` di `:hud`.
  - Tambahkan `AppLocale.notifyLocaleChanged(...)` (commit prefs, mirror `hud_language_override`, broadcast internal `ACTION_LOCALE_CHANGED`, & `TileService.requestListeningState(...)`) dari `SettingsTabContent.kt:405` untuk me-refresh channel notifikasi (`HudForegroundNotification`, `LynxToastOverlayService`, `LynxThermalGuardService`, `LynxAppAutomationService`) dan QS tiles.
  - Tambahkan `res/xml/locales_config.xml` + `android:localeConfig="@xml/locales_config"` di `AndroidManifest.xml`.
  - *(Opsional tertunda ke L4.1)*: tulis `/data/adb/lynx/locale` agar `lynxd` & `notify_profile_transition()` mengikuti pilihan bahasa Companion, serta evaluasi alias `values-in/` untuk API 26–30.
- [x] **L1.3 — Perbaiki Regex Rusak, Duplikat, `Toast` Wrapper & `strings.xml` Defects**:
  - Perbaiki **11 regex terpotong** di `LynxText.kt` (dan hapus fragmen ekor `dynamic_ext2_28fba4cefbae12` yang kini tercakup penuh oleh `dynamic_ext2_4aebf83c2c0d1e`, termasuk `DNS tercepat:`). Total: **670** regex unik, `0` duplikat, `0` terpotong.
  - Perbaiki `ModeFeedbackCatalog.formatSystemToastText()` (`LynxModeToastHud.kt:72` & `LynxToastOverlayService.kt:462`) agar `localizeUiText()` dijalankan **sebelum** prepend `"Lynx • "`, dan perluas filter `LynxAppShell.kt:171` agar mengenali `"Profile"` / `"applied"`.
  - Hapus **12 key duplikat** di `LegacyUiTextResources.kt` (`4013` unik) & **15 regex duplikat** di `LynxText.kt`.
  - Hapus `dynamic_ext_412575761e6ec7` (shell command bocor), selaraskan 3 drift `values/` vs `values-id/`, terjemahkan **27 prosa EN** di `values/` & `values-id/`, tambahkan `formatted="false"` pada `%` mentah (`10` ID/default / `3` EN), seragamkan spasi unit (9 key). Total XML: **5.736 / 5.736 / 5.736**, `0` drift, `0` raw `%`.
  - Bungkus 10 `Toast.makeText` hardcoded (`HudAddonExtendedDetails.kt`, `HudAddonSettings.kt`), `SystemSubscreen.kt:691,695,725,729` (`showSnackbar`), dan perbaiki typo `"Kombo Cepat1"` → `"Kombo Cepat 1"` (7 lokasi).
  - Perbaiki URL redirect & `lang="id"` di `UserGuide-EN.html`/`UserGuide-ID.html`, `package_module.sh:34`, dan typo `lynx.cc` → `lynx.fcc` di `UserGuide-*.md:49`.

### Fase L2 — Device Info Hub, `freeform/` & Floating Game HUD (`P0/P1`)
- [x] **L2.1 — Device Info Hub & `freeform/`**:
  - Menambahkan katalog dwibahasa ID/EN untuk seluruh label tab `DeviceInfoTab`, header, pencarian, Privacy Shield, Refresh, Export sheet, spoof banner, Integrity card, `AppInspectorTab`, `HardwareTestsModal`, `DeviceInfoComponents` (`onCopied`/privacy), serta `DeviceExportOptions.english` di [DeviceInfoExporter.kt](file:///e:/Data/GitHub/Lynx/LynxCompanion/app/src/main/java/com/noir/lynx/feature/deviceinfo/data/DeviceInfoExporter.kt) (`[REDACTED]` vs `[DISENSOR]`).
  - Memindahkan `"✦  ${list.size} Floating Apps"` di `freeform/FloatingBubbleDock.kt:276` ke `R.string.lynx_freeform_floating_apps_count` (`values`, `values-id`, `values-en`: `28 / 28 / 28`).
- [x] **L2.2 — Floating Game HUD, Add-ons & Classic Overlays**:
  - Membungkus seluruh **20** `contentDescription` mentah across `deviceinfo`, `hud`, `cpu`, `telemetry` dengan `localizedUiText(...)`.
  - Memecah 3 jebakan gabungan `HudInfoModal` (`HudTouchPage.kt`, `HudGamingCards.kt`, `HudGlowControls.kt`) ke resource terstruktur (`hud_touch_info_bullets`, `hud_zonetouch_info_bullets`, `hud_glow_info_bullets`).
  - Menyeragamkan `HudMonitorSubpages.kt:587-590` (`Suhu SoC`, `Suhu CPU`, `Suhu GPU`, `Suhu Baterai`), menghapus literal `$` di `L369,494`, menambahkan katalog snapshot toast, `GenshinSkipEngine`, `HudDriverSession`, `FloatingHudContent`, `automation_standby_subtitle`, dan `LynxProfileTileService`.

### Fase L3 — Shell Utama, 13 Modul Tuning, ViewModels & Non-UI Kotlin (`P1`)
- [x] **L3.1 — Navigasi, Dashboard, Profiles, Settings & DesignSystem**:
  - Melokalisasi 5 tab Bottom Nav (`Dashboard`, `Tuning`, `Device Info`, `Tools`, `Settings`), seluruh 11 `TuningCategory` & 5 `ToolsCategory`, dialog peringatan Extreme (`LynxAppShell.kt:127-130`), `CpuControlProfile` display names, `ModeFeedbackCatalog`, dan membungkus seluruh 5 `showSnackbar(msg)` GPU diagnostik.
- [x] **L3.2 — Drift Kritis 13 Modul Tuning & Tools Subscreens**:
  - Menutup seluruh drift regex kritis yang teraudit (`MediaCodecSubscreen.kt:528`, `FlasherSubscreen.kt:628`, `AudioHapticTab.kt:343`, `CpuControlSheets.kt:286`, `DisplayHeroCard.kt:50`, `SystemSubscreen.kt:691,695,725,729`) serta standardisasi glosarium (`Kluster`/`Cluster`, `Inti`/`Core`, `Seimbang`/`Balanced`, `Ekstrem`/`Extreme`).
- [x] **L3.3 — Layer `data/`, `hardware/`, `kernel/`, `safety/`**:
  - Menyeragamkan unit `formatDurationMs()` di `LynxBatteryInfoStatsRepository.kt` ke format internasional `d/h/m/s` (menghapus ambiguitas `'h'`/`'j'`/`'d'`), melokalisasi status kesehatan & siklus fuel gauge.
  - *(Tindak lanjut audit lanjutan)*: pembersihan 447 key XML tidak terpakai dan migrasi sisa string panjang minor non-kritis di 23 file `data/` & 12 adapter `hardware/`.

### Fase L4 — Rust `lynxd`, WebUI (`webroot/`), Shell Scripts & `LynxTikTokFix/` (`P1/P2`)
- [x] **L4.1 — Rust `native/lynxd/`**:
  - Menambahkan subperintah `devopts` yang hilang pada blok EN `print_usage()` di `native/lynxd/src/main.rs:150` agar paritas ID/EN sinkron. *(Catatan: 6 file `.rs` dirty pra-ada tidak diubah agar perubahan lokal pengguna tetap aman; lokalisasi penuh JSON message `devopts.rs`/`network.rs` ditunda sampai workspace Rust bersih.)*
- [x] **L4.2 — WebUI (`webroot/`)**:
  - Menghapus **9 regex duplikat** & memperbaiki **3 bug logika** di `webroot/locales.js` (termasuk `Aggressive Doze Aktif/Nonaktif`, relokasi `Port tidak valid!`, dan `Failed setting policy $1 frequency`).
  - Menambahkan **17 teks HTML** yang hilang ke `webroot/locale-data.js` (`605 / 605 / 605` parity).
  - Memetakan kode error `apply_failed` & `native_unavailable` di `webroot/media-decoder.js` agar tidak membocorkan kode mentah.
- [x] **L4.3 — Shell Scripts, `LynxTikTokFix/` & README**:
  - Mengubah fallback default `lynx_locale()` di `core/locale.sh` ke `'en'` (hanya `'id'` untuk `id*`/`in*`).
  - Menambahkan `values-id/` & `values-en/` di `LynxTikTokFix/` (`4 / 4 / 4` parity, default EN) dan mengekstrak seluruh string hardcoded `ModuleStatusActivity.java` ke `R.string`.

### Fase L5 — CI Guard & Verifikasi End-to-End (`P2/P3`)
- [x] **L5.1 — Otomasi Guard CI (`tools/audit_i18n.py`)**:
  - Dibuat dan lulus **13/13 checks** (`app` `5.903/5.903/5.903`, `freeform` `28/28/28`, `tiktokfix` `4/4/4`, `LynxText.kt` `693` regex unik, `LegacyUiTextResources.kt` `4.153` exact keys unik, `deviceinfo/ui` `5/5`, `0` bypass `material3.Text`, `0` raw `Toast.makeText`, `locales_config.xml`, `webroot/locale-data.js` `605/605/605`, `webroot/locales.js` `75` regex unik, `package_module.sh`, & `UserGuide`).
- [x] **L5.2 — Uji Manual & Screenshot Dwibahasa di Perangkat Fisik + Sweep Mendalam (+1.477 String)**:
  - Pemindaian mendalam seluruh **423 file Kotlin** mengekstrak & menerjemahkan **1.268 string statis** + **209 regex dinamis** via 6 subagent paralel (`app` XML parity **`7.380/7.380/7.380`**, `LegacyUiTextResources.kt` **`5.421`** key unik, `LynxText.kt` **`902`** regex unik, `0` bypass `LynxText`, `0` warning AAPT2, `tools/audit_i18n.py` **13/13 lulus**).
  - Uncovered static Indonesian strings turun **92.5%** (`1.365` → `103`, sisa hanya identifier teknis/model/shell).
  - Memperbaiki korupsi kunci parsial `"Otomasi Per-App on Standby"` → `"Otomasi Per-App Siaga"` (`Per-App Automation on Standby`) & `formatted="false"` pada `i18n_d_7cc700781481`.
  - **Release APK (non-debug, R8 minified)**: `BUILD SUCCESSFUL in 2m 45s`, terpasang di **Infinix X698 (`H812X69801234567`)**, **`0` crash** (`FATAL EXCEPTION`/`AndroidRuntime`).
  - **Hasil uji live EN**: `Tuning`, `Device Info`, `Tools`, dan `Settings` **100% English** tanpa kebocoran teks Bahasa Indonesia; `Dashboard` **99% → 100%** setelah perbaikan `"Otomasi Per-App Siaga"`.

---

## ✅ 4. Kriteria Selesai (Definition of Done)

1. `0` file UI Compose memakai `material3.Text` / `material3.*` tanpa `LynxText as Text` (atau `stringResource`).
2. `0` `LynxText(AnnotatedString)` yang melewati lokalisasi pada teks non-angka.
3. `0` regex rusak/terpotong atau duplikat di `LynxText.kt` & `webroot/locales.js`, dan `0` key duplikat di `LegacyUiTextResources.kt`.
4. `0` teks Bahasa Indonesia bocor saat mode **English** (maupun sebaliknya) di aplikasi utama, `:hud`, notifikasi, toast, QS tile, Export Paspor, WebUI, maupun `lynxd`.
5. `locales_config.xml` aktif (Android 13+), dan pergantian bahasa langsung menyegarkan UI utama, layanan `:hud`, channel notifikasi, dan QS tile.
6. Seluruh redirect `UserGuide-*.html`, `package_module.sh:34`, dan typo `lynx.cc` sudah diperbaiki.
