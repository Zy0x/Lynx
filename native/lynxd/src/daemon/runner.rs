use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use std::thread::sleep;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use crate::apply::{ExecutionPlan, ProfileExecutor};
use crate::daemon::foreground::{AppCategory, ForegroundDetector};
use crate::daemon::lifecycle::DaemonLifecycle;
use crate::daemon::screen::{ScreenDetector, ScreenState};
use crate::daemon::state::DaemonState;
use crate::decision::{apply_modifier, DecisionAction, DecisionEngine, ModifierLevel};
use crate::hardware::ChargingRegulator;
use crate::profile::get_profile_by_name;
use crate::state::{DeviceState, ProfileStateManager};
use crate::utils::Logger;
use crate::subsystems::tui::{is_english, ui};

#[cfg(unix)]
extern "C" {
    fn setpriority(which: i32, who: u32, prio: i32) -> i32;
    fn kill(pid: i32, sig: i32) -> i32;
}

#[cfg(all(target_os = "android", target_arch = "aarch64"))]
extern "C" {
    fn syscall(number: i64, ...) -> i64;
}

const IOPRIO_WHO_PROCESS: i64 = 1;
const IOPRIO_BE_NORMAL: i64 = (2 << 13) | 4;
const IOPRIO_BE_LOWEST: i64 = (2 << 13) | 7;
#[cfg(all(target_os = "android", target_arch = "aarch64"))]
const SYS_IOPRIO_SET: i64 = 30;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) struct SdReprobeStatus {
    pub sclk: u64,
    pub mclk: u64,
    pub hs: bool,
    pub cap_hz: u64,
    pub stepdowns: u32,
}

#[derive(Debug, Clone)]
struct OrigThrottledState {
    cpuctl: String,
    cpuset: Option<String>,
    is_systemui: bool,
}

static ORIG_THROTTLED_CGROUP: OnceLock<Mutex<HashMap<u32, OrigThrottledState>>> = OnceLock::new();
static LAST_BLE_GUARD_TS: AtomicU64 = AtomicU64::new(0);

pub struct DaemonRunner;


impl DaemonRunner {
    pub(crate) fn format_running_version_string() -> String {
        const MODULE_PROP: &str = include_str!("../../../../module.prop");
        let mod_ver = MODULE_PROP
            .lines()
            .find_map(|l| l.strip_prefix("version="))
            .map(str::trim)
            .filter(|v| !v.is_empty())
            .unwrap_or("7.0.0");
        let mod_rev = MODULE_PROP
            .lines()
            .find_map(|l| l.strip_prefix("versionCode="))
            .map(str::trim)
            .filter(|r| !r.is_empty() && r.chars().all(|c| c.is_ascii_digit()))
            .unwrap_or("0");
        format!("lynxd v{} ({} rev={})", env!("CARGO_PKG_VERSION"), mod_ver, mod_rev)
    }

    fn publish_running_version_marker() -> bool {
        let ver = Self::format_running_version_string();
        let ver_line = format!("{}\n", ver);
        let marker = std::path::Path::new("/dev/lynxd_running_ver");
        let exe_meta = std::fs::metadata("/proc/self/exe")
            .map(|m| format!("{}|{}", ver.trim(), m.len()))
            .unwrap_or_else(|_| ver.trim().to_string());
        let meta_marker = std::path::Path::new("/dev/lynxd_running_meta");
        let changed = std::fs::read_to_string(meta_marker)
            .map(|prev| prev.trim() != exe_meta)
            .unwrap_or(true);
        if std::fs::write(marker, &ver_line).is_ok() {
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(marker, std::fs::Permissions::from_mode(0o644));
            }
        }
        let _ = std::fs::write(meta_marker, format!("{}\n", exe_meta));
        changed
    }

    fn ensure_android_path() {
        let current = std::env::var("PATH").unwrap_or_default();
        let required = "/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/system/xbin:/vendor/bin";
        if !current.split(':').any(|p| p == "/system/bin") {
            let merged = if current.is_empty() {
                required.to_string()
            } else {
                format!("{}:{}", required, current)
            };
            std::env::set_var("PATH", merged);
        }
    }

    /// Runs the autonomous Phase 4C daemon loop with Foreground App Awareness,
    /// Hysteresis Cooldown, and Deterministic Profile Switching.
    pub fn run() -> Result<(), String> {
        Self::ensure_android_path();
        let pid = DaemonLifecycle::acquire_lock()?;
        let _ = std::fs::create_dir_all("/data/adb/lynx");
        let version_upgraded = Self::publish_running_version_marker();
        let boot_cap = crate::hardware::capability::HardwareCapability::resolve();
        let boot_topo = crate::subsystems::game::TopologyMasks::from_policies(&boot_cap.cpu.policies, boot_cap.cpu.total_cores);
        crate::subsystems::GameController::pin_self_to_little(boot_topo.little_mask);
        // Yield CPU/IO priority during the initial 18s post-unlock window so SystemUI & Launcher stay silky smooth.
        #[cfg(unix)]
        unsafe {
            setpriority(0, 0, 10);
        }
        #[cfg(all(target_os = "android", target_arch = "aarch64"))]
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, 0i64, IOPRIO_BE_LOWEST);
        }
        Logger::info(if is_english() { format!("Lynx Daemon (lynxd) started successfully [PID: {}]", pid) } else { format!("Daemon Lynx (lynxd) berhasil dimulai [PID: {}]", pid) });
        Logger::info(ui("Mode: Mesin Profil Otonom dengan Histeresis dan Perlindungan Tidur Dalam", "Mode: Autonomous Profile Engine with Hysteresis and Deep Sleep Shield"));
        crate::utils::update_module_prop_description("[ Auto (AI) Mode Active ] Deity Hybrid Architecture");

        let screen = ScreenDetector::probe();
        let mut fg_detector = ForegroundDetector::new();
        let mut daemon_state = DaemonState::new();
        let _touch_detector = crate::daemon::TouchDetector::start();
        if _touch_detector.is_some() {
            Logger::info(ui(
                "[DAEMON] Detektor sentuhan fisik aktif (respons sub-milidetik)",
                "[DAEMON] Physical touch detector active (sub-millisecond response)",
            ));
        }

        let initial_profile = Self::read_baseline_profile()
            .or_else(|| {
                ProfileStateManager::load_active()
                    .ok()
                    .flatten()
                    .map(|a| a.active_profile)
            })
            .unwrap_or_else(|| "balance".to_string());

        let initial_cooldown = Self::read_cooldown_duration();
        let mut decision_engine = DecisionEngine::new(&initial_profile, initial_cooldown);
        let dur_label = if initial_cooldown == 0 { "Persistent (RAM)" } else { "dynamic" };
        Logger::info(if is_english() {
            format!("[DAEMON] Initialized DecisionEngine with baseline profile: '{}' (Exit Hysteresis: {}s [{}])", initial_profile, initial_cooldown, dur_label)
        } else {
            format!("[DAEMON] Mesin keputusan diinisialisasi dengan profil dasar: '{}' (Histeresis keluar: {} dtk [{}])", initial_profile, initial_cooldown, dur_label)
        });

        // Apply initial baseline profile if it wasn't just applied cleanly (e.g. by `lynxd boot` moments ago)
        let now_boot_ts = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();
        let boot_marker_path = std::path::Path::new("/dev/lynx_boot_applied");
        if (!boot_marker_path.exists() || version_upgraded) && !initial_profile.eq_ignore_ascii_case("dormant") {
            let _ = crate::subsystems::MemoryController::apply_early_boot_art_props();
            let _ = crate::subsystems::SystemController::apply();
            let _ = crate::subsystems::NetworkController::apply_balance();
            ChargingRegulator::apply_from_config();
            let _ = crate::subsystems::TouchPrecisionController::apply_boot();
            crate::subsystems::AdbController::apply_from_config();
            let _ = crate::subsystems::MemoryController::apply_ram();
            if std::fs::write(boot_marker_path, format!("{}|{}\n", now_boot_ts, initial_profile)).is_ok() {
                #[cfg(unix)]
                {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = std::fs::set_permissions(boot_marker_path, std::fs::Permissions::from_mode(0o644));
                }
            }
            Logger::info(ui(
                "[DAEMON] Bootstrap standalone non-modul selesai (seluruh subsistem diinisialisasi/disinkronkan tanpa modul).",
                "[DAEMON] Standalone non-module bootstrap completed (all subsystems initialized/synced without module).",
            ));
        }
        let recently_applied = ProfileStateManager::load_active()
            .ok()
            .flatten()
            .map(|s| {
                !s.dirty
                    && s.status == "applied"
                    && s.active_profile.eq_ignore_ascii_case(&initial_profile)
                    && now_boot_ts.saturating_sub(s.timestamp) <= 20
            })
            .unwrap_or(false);

        if !recently_applied {
            if let Some(base_prof) = get_profile_by_name(&initial_profile) {
                let plan = ExecutionPlan::build(&base_prof);
                match ProfileExecutor::execute(&plan, false) {
                    Ok(report) => {
                        Logger::info(if is_english() {
                            format!("[DAEMON] Initial baseline profile '{}' applied ({} nodes committed)", initial_profile, report.operations_committed)
                        } else {
                            format!("[DAEMON] Profil dasar awal '{}' berhasil diterapkan ({} node dikomit)", initial_profile, report.operations_committed)
                        });
                    }
                    Err(e) => {
                        Logger::error(if is_english() {
                            format!("[DAEMON] Failed to apply initial baseline profile '{}': {}", initial_profile, e)
                        } else {
                            format!("[DAEMON] Gagal menerapkan profil dasar awal '{}': {}", initial_profile, e)
                        });
                    }
                }
            }
        } else {
            Logger::info(ui(
                "[DAEMON] Profil dasar baru saja diterapkan saat boot; melewati eksekusi ganda.",
                "[DAEMON] Baseline profile already applied during boot; skipping duplicate commit.",
            ));
        }

        // Optimize SystemUI priority, active Launcher, HWC VSyncThread_0 SCHED_FIFO, kswapd0/kcompactd0 -10 on Little cores,
        // & respect user's Window Blurs preference on boot (off/auto/oem)
        Self::shield_systemui();
        Self::shield_launcher();
        Self::shield_sysbta();
        Self::sync_vendor_sf_latch_unsignaled();
        crate::subsystems::GameController::prioritize_surfaceflinger(-10);
        crate::subsystems::GameController::offload_kswapd_kcompactd(&boot_topo, false);
        if initial_profile == "powersave" {
            crate::subsystems::thermal::ThermalController::un_isolate_all_cpus_opt(false);
        } else {
            crate::subsystems::thermal::ThermalController::un_isolate_all_cpus_opt(true);
        }
        crate::subsystems::DevOptsController::apply_boot_blurs_policy();
        crate::subsystems::DevOptsController::recover_stale_game_overrides_on_boot();
        crate::subsystems::MemoryController::sync_cached_process_cap();

        let mut boot_window_done = Self::read_uptime_secs().map(|u| u > 180.0).unwrap_or(false);
        if !boot_window_done && !matches!(initial_profile.as_str(), "performance" | "extreme") {
            let (reniced, moved) = Self::sanitize_background_priorities(true, None);
            if reniced > 0 || moved > 0 {
                Logger::info(format!(
                    "[DAEMON] Initial boot-storm quarantine: normalized {} procs/threads, moved {} to cpuctl/background.",
                    reniced, moved
                ));
            }
        }

        crate::state::ConfigStore::sync_profile_markers(&initial_profile, true);
        Self::ensure_tmp_ram_symlinks();

        // Restore normal daemon scheduling after startup bootstrap completes.
        #[cfg(unix)]
        unsafe {
            setpriority(0, 0, 0);
        }
        #[cfg(all(target_os = "android", target_arch = "aarch64"))]
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, 0i64, IOPRIO_BE_NORMAL);
        }

        let monotonic_boot = std::time::Instant::now();
        let mut last_detect_instant = std::time::Instant::now();
        let mut last_cooldown_check = 0u64;
        let mut last_dev_tele_sync = 0u64;
        let mut last_tmp_status_sync = 0u64;
        let mut last_tmp_status_sig = String::new();
        let mut last_tmp_bat_pct = u32::MAX;
        let mut last_tele_log_ts = 0u64;
        let mut last_tele_log_sig = String::new();
        let mut last_hud_override: Option<(String, String)> = None;
        let mut game_boost_active: bool = false;
        let mut game_boost_pkg: Option<String> = None;
        let mut game_boost_pid: Option<u32> = None;
        let mut game_boost_recheck_at: Option<u64> = None;
        let mut game_worker_guard_at: Option<u64> = None;
        let mut game_notif_quarantine_at: Option<u64> = None;
        let mut game_mem_guard_at: Option<u64> = None;
        let mut game_proactive_reclaim_at: Option<u64> = None;
        let mut last_bg_reclaim_at: u64 = 0;
        let mut last_hotcache_refresh_at: u64 = 0;
        let mut last_bg_sanitize_ts = 0u64;
        let mut last_boot_relief_ts = 0u64;
        let mut last_daily_mem_relief_ts = 0u64;
        let mut sd_recovery_attempts: u8 = 0;
        let mut sd_recovery_last_attempt_ts: u64 = 0;
        let mut sd_recovery_last_check_ts: u64 = 0;
        let mut last_maintenance_ts = {
            let saved = crate::subsystems::MaintenanceController::load_last_idle_maint_ts();
            if saved > 0 {
                saved
            } else {
                SystemTime::now()
                    .duration_since(UNIX_EPOCH)
                    .unwrap_or_default()
                    .as_secs()
            }
        };
        if let Some((avail_mb, total_mb, free_pct)) = crate::subsystems::MaintenanceController::data_storage_free_pct() {
            if free_pct < 10 {
                Logger::info(format!(
                    "[STORAGE-GUARD] WARNING: /data free space critically low ({}% | {} / {} MB) — F2FS/eMMC GC overhead may cause lag.",
                    free_pct, avail_mb, total_mb
                ));
            }
        }
        let mut last_state_capture_ts = 0u64;
        let mut last_state = DeviceState::capture();

        while DaemonLifecycle::is_running() {
            let now = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs();
            let current_screen = screen.detect();

            // Dynamic cooldown duration reload from Companion App / WebUI config
            if now.saturating_sub(last_cooldown_check) >= 2 {
                let target_cooldown = Self::read_cooldown_duration();
                if target_cooldown != decision_engine.cooldown_duration() {
                    decision_engine.set_cooldown_duration(target_cooldown);
                    let label = if target_cooldown == 0 { "Persistent (RAM)".to_string() } else { format!("{}s", target_cooldown) };
                    Logger::info(format!("[DAEMON] Durasi histeresis keluar diperbarui: {}", label));
                }
                last_cooldown_check = now;
            }

            // Dynamic baseline profile reload (checked every cycle, zero lag)
            if let Some(target_baseline) = Self::read_baseline_profile() {
                if target_baseline != decision_engine.baseline_profile() {
                    Logger::info(if is_english() {
                        format!("[DAEMON] Dynamic baseline profile updated: '{}' -> '{}'", decision_engine.baseline_profile(), target_baseline)
                    } else {
                        format!("[DAEMON] Profil dasar dinamis diperbarui: '{}' -> '{}'", decision_engine.baseline_profile(), target_baseline)
                    });
                    decision_engine.update_baseline_profile(&target_baseline);
                }
            }

            // Sync active in-session HUD override (/dev/lynx_hud_override or /data/adb/lynx/hud_override) before active_profile & evaluate
            let hud_override_path = std::path::Path::new("/dev/lynx_hud_override");
            let hud_adb_override_path = std::path::Path::new("/data/adb/lynx/hud_override");
            let override_content = std::fs::read_to_string(hud_override_path)
                .or_else(|_| std::fs::read_to_string(hud_adb_override_path));
            match override_content {
                Ok(content) => {
                    if let Some((pkg_raw, prof_raw)) = content.trim().split_once('|') {
                        let pkg = pkg_raw.trim().to_lowercase();
                        let prof = prof_raw.trim().to_lowercase();
                        if prof == "auto" {
                            decision_engine.clear_session_override();
                            last_hud_override = None;
                            let _ = std::fs::remove_file(hud_override_path);
                            let _ = std::fs::remove_file(hud_adb_override_path);
                        } else if !pkg.is_empty()
                            && matches!(prof.as_str(), "powersave" | "balance" | "performance" | "extreme")
                        {
                            let next_ov = (pkg.clone(), prof.clone());
                            if last_hud_override.as_ref() != Some(&next_ov) {
                                Logger::info(if is_english() {
                                    format!("[DAEMON] HUD session override active: '{}' -> '{}'", pkg, prof)
                                } else {
                                    format!("[DAEMON] Override sesi HUD aktif: '{}' -> '{}'", pkg, prof)
                                });
                                decision_engine.set_session_override(&pkg, &prof);
                                last_hud_override = Some(next_ov);
                            }
                        }
                    }
                }
                Err(_) => {
                    if last_hud_override.is_some() {
                        decision_engine.clear_session_override();
                        last_hud_override = None;
                    }
                }
            }

            // Dynamic sync of active profile from external events (HUD, Companion, CLI)
            if let Ok(active_content) = std::fs::read_to_string("/data/adb/lynx/active_profile") {
                let raw_active = active_content.trim();
                let active_str = if raw_active.eq_ignore_ascii_case("balanced") {
                    "balance"
                } else {
                    raw_active
                };
                if !active_str.is_empty()
                    && active_str != decision_engine.current_profile()
                    && !(current_screen == ScreenState::Off
                        && matches!(active_str, "performance" | "extreme"))
                {
                    if matches!(active_str, "powersave" | "balance" | "performance" | "extreme" | "dormant") {
                        // Disengage Game Mode BEFORE committing Balance/Powersave/Dormant so game_off()
                        // never overwrites the newly applied profile (e.g. powersave -> balance 100%).
                        if game_boost_active && !matches!(active_str, "performance" | "extreme") {
                            Self::throttle_noisy_helpers_for_game(None, false);
                            Self::shield_systemui();
                            crate::subsystems::GameController::game_off();
                            game_boost_active = false;
                            game_boost_pkg = None;
                            game_boost_pid = None;
                            game_boost_recheck_at = None;
                            game_worker_guard_at = None;
                            game_notif_quarantine_at = None;
                            game_mem_guard_at = None;
                            game_proactive_reclaim_at = None;
                            last_bg_reclaim_at = 0;
                            Self::maybe_refresh_ufs_hotcache_on_game_exit(&mut last_hotcache_refresh_at, now);
                            ChargingRegulator::set_game_charging_context(false);
                            ChargingRegulator::apply_from_config();
                        }
                        decision_engine.notify_applied(active_str);
                        crate::state::ConfigStore::sync_profile_markers(active_str, true);
                        if active_str != "dormant" {
                            if let Some(target_prof) = get_profile_by_name(active_str) {
                                let plan = ExecutionPlan::build(&target_prof);
                                let _ = ProfileExecutor::execute(&plan, false);
                            }
                            if current_screen == ScreenState::On {
                                crate::subsystems::NetworkController::on_screen_state_changed(
                                    matches!(active_str, "performance" | "extreme"),
                                    active_str,
                                );
                            }
                        }
                        // External active_profile sync intentionally preserves user baseline_profile
                    }
                }
            }

            // Universal Reapply Trigger (root-only /data/adb/lynx/reapply; never watch shell-writable /data/local/tmp)
            for reapply_trigger in &["/data/adb/lynx/reapply"] {
                if std::path::Path::new(reapply_trigger).exists() {
                    let _ = std::fs::remove_file(reapply_trigger);
                    if let Some(cur_prof) = get_profile_by_name(decision_engine.current_profile()) {
                        let plan = ExecutionPlan::build(&cur_prof);
                        let _ = ProfileExecutor::execute(&plan, false);
                        Logger::info(ui("[DAEMON] Trigger re-apply profil dieksekusi secara instan.", "[DAEMON] Profile re-apply trigger executed instantly."));
                    }
                }
            }

            // Screen transition tracking
            if daemon_state.update_screen(current_screen, now) {
                let prof_for_screen = decision_engine.current_profile().to_string();
                match current_screen {
                    ScreenState::Off => {
                        Logger::info(ui("[DAEMON] Layar MATI terdeteksi. Perlindungan tidur dalam aktif (interval loop 20 dtk).", "[DAEMON] Screen OFF detected. Activating Deep Sleep Shield (loop throttled to 20s)."));
                        crate::daemon::TouchDetector::set_screen_suspended(true);
                        let _ = std::fs::write("/dev/lynx_screen_state", "off");
                        ChargingRegulator::set_game_charging_context(false);
                        ChargingRegulator::apply_from_config();
                        std::thread::spawn(move || {
                            if matches!(prof_for_screen.as_str(), "balance" | "balanced") {
                                for p in [
                                    crate::subsystems::SchedulerGuardian::CPUCTL_TOP_UCLAMP_MIN,
                                    crate::subsystems::SchedulerGuardian::CG2_TOP_UCLAMP_MIN,
                                ] {
                                    if std::path::Path::new(p).exists() {
                                        let _ = std::fs::write(p, "0");
                                    }
                                }
                            }
                            crate::subsystems::NetworkController::on_screen_state_changed(false, &prof_for_screen);
                            let ufs_cg = std::path::Path::new("/sys/devices/platform/bootdevice/clkgate_enable");
                            if ufs_cg.exists() {
                                let _ = std::fs::write(ufs_cg, "1\n");
                            }
                            Self::maybe_idle_zram_and_buddy_relief();
                        });
                    }
                    ScreenState::On => {
                        Logger::info(ui("[DAEMON] Layar MENYALA terdeteksi. Pemantauan aktif dilanjutkan.", "[DAEMON] Screen ON detected. Resuming active monitoring."));
                        crate::daemon::TouchDetector::set_screen_suspended(false);
                        crate::subsystems::DisplayController::on_screen_wake(&prof_for_screen);
                        let _ = std::fs::write("/dev/lynx_screen_state", "on");
                        ChargingRegulator::apply_from_config();
                        let allow_wake_boost = prof_for_screen != "dormant"
                            && (prof_for_screen != "powersave"
                                || decision_engine.baseline_profile() != "powersave");
                        std::thread::spawn(move || {
                            if allow_wake_boost {
                                crate::subsystems::SystemController::wakeup_boost(0);
                            }
                            Self::shield_systemui();
                            Self::shield_launcher();
                            if !matches!(prof_for_screen.as_str(), "performance" | "extreme")
                                && !std::path::Path::new("/dev/lynx_active_game").exists()
                                && crate::subsystems::DisplayController::current_active_hz_fast() < 90
                            {
                                crate::subsystems::GameController::prioritize_surfaceflinger(-10);
                            }
                            crate::subsystems::NetworkController::on_screen_state_changed(true, &prof_for_screen);
                        });
                    }
                    ScreenState::Unknown => {}
                }
            }

            // Foreground app detection (Only when screen is ON to preserve deep sleep)
            let fg_app = if current_screen == ScreenState::Off {
                None
            } else {
                fg_detector.detect()
            };

            // App transition tracking + Transient App-Launch Burst for daily apps
            let app_switched = daemon_state.update_app(fg_app.clone(), now);
            if app_switched {
                last_detect_instant = std::time::Instant::now();
                let detect_ns = last_detect_instant.duration_since(monotonic_boot).as_nanos();
                if let Some(ref app) = fg_app {
                    Logger::info(if is_english() {
                        format!("[DAEMON] GAME_DETECTED_NS: {} | Foreground switch: '{}' [Category: {}, Confidence: {:?}]", detect_ns, app.package, app.category.as_str(), app.confidence)
                    } else {
                        format!("[DAEMON] GAME_DETECTED_NS: {} | Peralihan aplikasi depan: '{}' [Kategori: {}, Keyakinan: {:?}]", detect_ns, app.package, app.category.as_str(), app.confidence)
                    });
                    let is_launcher = crate::subsystems::DisplayController::is_launcher_package(&app.package);
                    if current_screen == ScreenState::On
                        && decision_engine.current_profile() == "balance"
                    {
                        if is_launcher {
                            std::thread::spawn(|| {
                                Self::shield_launcher();
                                crate::subsystems::SystemController::app_launch_boost(850);
                            });
                        } else if matches!(app.category, AppCategory::Normal | AppCategory::Media)
                            && !crate::daemon::foreground::ForegroundDetector::is_transient_system_overlay(&app.package)
                        {
                            std::thread::spawn(|| {
                                crate::subsystems::SystemController::app_launch_boost(0);
                            });
                        }
                    }
                }
            }

            // Health snapshot: skip expensive 64-zone thermal/sysfs crawls while Screen OFF & unplugged,
            // and throttle stationary idle `balance`/`powersave` snapshots to every 12s (or steady
            // extreme gaming to every 6s when clocks are already locked) to slash daemon CPU overhead.
            let plugged_now = ChargingRegulator::is_hardware_plugged();
            let cur_prof_idle = matches!(decision_engine.current_profile(), "balance" | "powersave");
            let extreme_game_steady = current_screen == ScreenState::On
                && !app_switched
                && decision_engine.current_profile() == "extreme"
                && game_boost_active;
            let perf_idle_steady = current_screen == ScreenState::On
                && !app_switched
                && decision_engine.current_profile() == "performance"
                && !game_boost_active
                && last_state.derived.workload_level == crate::state::device_state::WorkloadLevel::Idle
                && !crate::daemon::TouchDetector::is_touch_recent(3000)
                && !crate::daemon::TouchDetector::is_finger_down();
            let stationary_idle = (current_screen == ScreenState::On
                && !plugged_now
                && !app_switched
                && cur_prof_idle
                && last_state.derived.workload_level == crate::state::device_state::WorkloadLevel::Idle
                && !crate::daemon::TouchDetector::is_touch_recent(3000)
                && !crate::daemon::TouchDetector::is_finger_down())
                || perf_idle_steady;
            let capture_interval = Self::state_capture_interval_secs(
                app_switched,
                stationary_idle,
                extreme_game_steady,
                plugged_now,
            );
            let capture_due = capture_interval == 0
                || last_state_capture_ts == 0
                || now.saturating_sub(last_state_capture_ts) >= capture_interval;
            if (current_screen != ScreenState::Off || plugged_now) && capture_due {
                last_state = DeviceState::capture();
                last_state_capture_ts = now;
            }
            let state = last_state.clone();
            if current_screen == ScreenState::On {
                Self::maybe_recover_stepped_down_sd(
                    state.derived.temp_celsius_float,
                    plugged_now,
                    game_boost_active,
                    now,
                    &mut sd_recovery_attempts,
                    &mut sd_recovery_last_attempt_ts,
                    &mut sd_recovery_last_check_ts,
                );
            }

            // ── Phase 4C: Autonomous Profile Decision & Hysteresis ───────────
            // Honor /data/adb/lynx/automation_enabled toggle from LynxCompanion UI
            let automation_enabled = std::fs::read_to_string("/data/adb/lynx/automation_enabled")
                .map(|s| s.trim() != "0")
                .unwrap_or(true);
            let eval_fg = if automation_enabled { fg_app.as_ref() } else { None };
            let action = decision_engine.evaluate(
                eval_fg,
                current_screen,
                &state,
                now,
            );
            // Crash-safe reconciliation of orphaned :hud session journal
            Self::reconcile_orphaned_hud_session(now);
            let in_exit_cooldown = matches!(action, DecisionAction::HoldInCooldown { .. });

            match action {
                DecisionAction::ApplyProfile { target_profile, reason } => {
                    let switch_start = std::time::Instant::now();
                    Logger::info(if is_english() { format!("[DAEMON] Profile switch triggered -> '{}' (Reason: {})", target_profile, reason) } else { format!("[DAEMON] Peralihan profil dipicu -> '{}' (Alasan: {})", target_profile, reason) });
                    if game_boost_active && !matches!(target_profile, "performance" | "extreme") {
                        // Disengage Game Mode & restore throttled push/messenger cgroups/ioprio BEFORE committing Balance/Powersave.
                        Self::throttle_noisy_helpers_for_game(None, false);
                        Self::shield_systemui();
                        crate::subsystems::GameController::game_off();
                        game_boost_active = false;
                        game_boost_pkg = None;
                        game_boost_pid = None;
                        game_boost_recheck_at = None;
                        game_worker_guard_at = None;
                        game_notif_quarantine_at = None;
                        game_mem_guard_at = None;
                        game_proactive_reclaim_at = None;
                        last_bg_reclaim_at = 0;
                        Self::maybe_refresh_ufs_hotcache_on_game_exit(&mut last_hotcache_refresh_at, now);
                        ChargingRegulator::set_game_charging_context(false);
                        ChargingRegulator::apply_from_config();
                    }
                    if let Some(prof) = get_profile_by_name(target_profile) {
                        let plan = ExecutionPlan::build(&prof);
                        match ProfileExecutor::execute(&plan, false) {
                            Ok(report) => {
                                let total_transitions = daemon_state.increment_transition();
                                let commit_ns = switch_start.duration_since(monotonic_boot).as_nanos();
                                let delta_ns = last_detect_instant.elapsed().as_nanos();
                                let delta_ms = delta_ns as f64 / 1_000_000.0;
                                Logger::info(if is_english() {
                                    format!("[DAEMON] PROFILE_COMMIT_NS: {} -> '{}' (Switch Latency delta: {:.2} ms [{} ns], Committed: {} nodes, Total Transitions: {})", commit_ns, target_profile, delta_ms, delta_ns, report.operations_committed, total_transitions)
                                } else {
                                    format!("[DAEMON] PROFILE_COMMIT_NS: {} -> '{}' (Selisih latensi peralihan: {:.2} ms [{} ns], Commit: {} node, Total peralihan: {})", commit_ns, target_profile, delta_ms, delta_ns, report.operations_committed, total_transitions)
                                });
                                decision_engine.notify_applied(target_profile);
                                // Synchronize active profile markers & lynx.mode without redundant flash churn
                                crate::state::ConfigStore::sync_profile_markers(target_profile, true);
                                let _ = Self::notify_profile_transition(target_profile, &reason);
                            }
                            Err(e) => {
                                Logger::error(if is_english() { format!("[DAEMON] Failed to apply profile '{}': {}", target_profile, e) } else { format!("[DAEMON] Gagal menerapkan profil '{}': {}", target_profile, e) });
                            }
                        }
                    } else {
                        Logger::error(if is_english() { format!("[DAEMON] Target profile '{}' not found in registry!", target_profile) } else { format!("[DAEMON] Profil target '{}' tidak ditemukan di registry!", target_profile) });
                    }
                }
                DecisionAction::ApplyModifier { target_profile, modifier, reason } => {
                    Logger::info(if is_english() { format!("[DAEMON] Adaptive Modifier triggered -> '{}' [{}] (Reason: {})", target_profile, modifier.as_str(), reason) } else { format!("[DAEMON] Modifier adaptif dipicu -> '{}' [{}] (Alasan: {})", target_profile, modifier.as_str(), reason) });
                    if let Some(base_prof) = get_profile_by_name(target_profile) {
                        let adapted_prof = apply_modifier(&base_prof, modifier);
                        let plan = ExecutionPlan::build(&adapted_prof);
                        match ProfileExecutor::execute(&plan, false) {
                            Ok(report) => {
                                Logger::info(if is_english() { format!("[DAEMON] Adaptive modifier applied successfully in {:.2} ms ({} nodes adjusted)", report.elapsed_micros as f64 / 1000.0, report.operations_committed) } else { format!("[DAEMON] Modifier adaptif berhasil diterapkan dalam {:.2} ms ({} node disesuaikan)", report.elapsed_micros as f64 / 1000.0, report.operations_committed) });
                            }
                            Err(e) => {
                                Logger::error(if is_english() { format!("[DAEMON] Failed to apply adaptive modifier: {}", e) } else { format!("[DAEMON] Gagal menerapkan modifier adaptif: {}", e) });
                            }
                        }
                    }
                }
                DecisionAction::HoldInCooldown { remaining_secs } => {
                    Logger::info(if is_english() { format!("[DAEMON] Target app exited: Holding '{}' in hysteresis cooldown ({}s remaining)...", decision_engine.current_profile(), remaining_secs) } else { format!("[DAEMON] Aplikasi target ditutup: Mempertahankan '{}' selama cooldown histeresis (tersisa {} dtk)...", decision_engine.current_profile(), remaining_secs) });
                }
                DecisionAction::Inhibited { target_profile, reason } => {
                    let localized_reason = match reason {
                        "Battery level <= 15% (Low battery guard prevents performance boost)" => ui("Level baterai ≤15% (pengaman baterai rendah mencegah boost performa)", "Battery level <= 15% (Low battery guard prevents performance boost)"),
                        "Thermal throttling active (Boost blocked to protect SoC temperature)" => ui("Thermal throttling aktif (boost diblokir untuk melindungi suhu SoC)", "Thermal throttling active (Boost blocked to protect SoC temperature)"),
                        other => other,
                    };
                    Logger::warn(if is_english() { format!("[DAEMON] Boost transition to '{}' inhibited by safety guardrail: {}", target_profile, reason) } else { format!("[DAEMON] Peralihan boost ke '{}' ditahan oleh pengaman keselamatan: {}", target_profile, localized_reason) });
                }
                DecisionAction::MaintainCurrent => {}
            }

            if decision_engine.session_override().is_none() && last_hud_override.is_some() {
                let _ = std::fs::remove_file("/dev/lynx_hud_override");
                let _ = std::fs::remove_file("/data/adb/lynx/hud_override");
                last_hud_override = None;
                Logger::info(ui(
                    "[DAEMON] Sesi override HUD selesai: aturan per-aplikasi kembali aktif.",
                    "[DAEMON] HUD session override cleared: per-app automation resumed.",
                ));
            }

            let active_prof = decision_engine.current_profile();
            let fg_is_transient_overlay = fg_app
                .as_ref()
                .map(|a| {
                    crate::daemon::foreground::detector::ForegroundDetector::is_transient_system_overlay(
                        &a.package,
                    )
                })
                .unwrap_or(false);
            let fg_is_game = current_screen == ScreenState::On
                && eval_fg
                    .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
                    .unwrap_or(false);
            let gaming_charge_guard_active = current_screen == ScreenState::On
                && (fg_is_game
                    || (game_boost_active && (in_exit_cooldown || fg_is_transient_overlay)));
            ChargingRegulator::set_game_charging_context(gaming_charge_guard_active);
            let is_high_perf_prof = active_prof == "performance" || active_prof == "extreme";
            if fg_is_game && is_high_perf_prof {
                let fg_pkg = fg_app.as_ref().map(|a| a.package.clone());
                if !game_boost_active || game_boost_pkg != fg_pkg {
                    let game_pid = fg_app.as_ref().and_then(|app| {
                        crate::subsystems::GameController::find_pid_for_package(&app.package)
                    });
                    crate::subsystems::GameController::game_on_for_package(fg_pkg.as_deref(), game_pid);
                    let active_pid = fg_pkg
                        .as_deref()
                        .and_then(crate::subsystems::GameController::find_pid_for_package)
                        .or(game_pid);
                    game_boost_active = true;
                    game_boost_pkg = fg_pkg;
                    game_boost_pid = active_pid;
                    Self::relax_systemui_for_game();
                    Self::throttle_noisy_helpers_for_game(game_boost_pkg.as_deref(), true);
                    Self::sweep_stale_top_app_cpuctl_for_game(game_boost_pkg.as_deref(), game_boost_pid);
                    Self::sanitize_background_priorities_ex(false, game_boost_pkg.as_deref(), true);
                    game_boost_recheck_at = Some(now + 6);
                    game_worker_guard_at = Some(now + 4);
                    game_notif_quarantine_at = Some(now + 5);
                    game_mem_guard_at = Some(now + 10);
                    game_proactive_reclaim_at = Some(now + 3);
                } else {
                    if game_boost_pid.is_none() {
                        if let Some(ref pkg) = game_boost_pkg {
                            if let Some(pid) = crate::subsystems::GameController::promote_package_to_top_app(pkg) {
                                game_boost_pid = Some(pid);
                                game_boost_recheck_at = Some(now + 6);
                            }
                        }
                    } else if game_boost_recheck_at.map(|ts| now >= ts).unwrap_or(false) {
                        if let Some(ref pkg) = game_boost_pkg {
                            if let Some(primary_pid) = crate::subsystems::GameController::promote_package_to_top_app(pkg) {
                                game_boost_pid = Some(primary_pid);
                            } else if let Some(pid) = game_boost_pid {
                                crate::subsystems::GameController::optimize_pid(pid);
                            }
                        } else if let Some(pid) = game_boost_pid {
                            crate::subsystems::GameController::optimize_pid(pid);
                        }
                        // Keep periodic thread quarantine, IRQ offload, adaptive pacing & SystemUI yield lightweight
                        let sweep_cap = crate::hardware::capability::HardwareCapability::resolve_cpu();
                        let sweep_topo = crate::subsystems::game::TopologyMasks::from_policies(
                            &sweep_cap.policies,
                            sweep_cap.total_cores,
                        );
                        crate::subsystems::GameController::offload_heavy_irqs(&sweep_topo);
                        let cpu_temp_c = state
                            .raw
                            .thermal_zones
                            .iter()
                            .filter(|z| {
                                let t = z.zone_type.to_ascii_lowercase();
                                !t.contains("batt")
                                    && (t.contains("cpu")
                                        || t.contains("soc")
                                        || t.contains("cpuss")
                                        || t.contains("tsens")
                                        || t.contains("big"))
                            })
                            .map(|z| z.temp_c)
                            .fold(0.0f32, f32::max);
                        crate::subsystems::GameController::apply_adaptive_game_pacing(
                            &active_prof,
                            state.derived.temp_celsius_float,
                            cpu_temp_c,
                        );
                        Self::relax_systemui_for_game();
                        Self::sweep_stale_top_app_cpuctl_for_game(game_boost_pkg.as_deref(), game_boost_pid);
                        Self::sanitize_background_priorities_ex(false, game_boost_pkg.as_deref(), true);
                        game_boost_recheck_at = Some(now + 30);
                    }
                    if game_worker_guard_at.map(|ts| now >= ts).unwrap_or(false) {
                        if let Some(pid) = game_boost_pid {
                            crate::subsystems::GameController::guard_active_game_thread_priorities(pid);
                        }
                        game_worker_guard_at = Some(now + 4);
                    }
                    if game_notif_quarantine_at.map(|ts| now >= ts).unwrap_or(false) {
                        Self::throttle_noisy_helpers_for_game(game_boost_pkg.as_deref(), true);
                        Self::sweep_stale_top_app_cpuctl_for_game(game_boost_pkg.as_deref(), game_boost_pid);
                        game_notif_quarantine_at = Some(now + 45);
                    }
                }
                if game_proactive_reclaim_at.map(|ts| now >= ts).unwrap_or(false) {
                    game_proactive_reclaim_at = None;
                    if let Ok(meminfo) = std::fs::read_to_string("/proc/meminfo") {
                        let (mem_total_kb, _, mem_avail_kb, _, swap_free_kb) = Self::parse_meminfo_kb(&meminfo);
                        let total_ram_mb = mem_total_kb / 1024;
                        let mem_avail_pct = if mem_total_kb > 0 {
                            mem_avail_kb.saturating_mul(100) / mem_total_kb
                        } else {
                            100
                        };
                        let tier = crate::hardware::DeviceTier::cached_live();
                        if swap_free_kb > 512 * 1024 && (mem_avail_pct < 35 || tier.has_mountx_sd) {
                            let reclaim_rss_mb = Self::proactive_game_reclaim_rss_threshold(total_ram_mb);
                            let (reclaimed_bg, reclaimed_mb) =
                                crate::subsystems::MemoryController::reclaim_heavy_bg_anon_for_game(
                                    game_boost_pkg.as_deref(),
                                    700,
                                    reclaim_rss_mb,
                                );
                            if reclaimed_bg > 0 {
                                last_bg_reclaim_at = now;
                                Logger::info(format!(
                                    "[GAME-PROACTIVE-ZRAM] Cushioned heavy game launch (MemAvail={}%, MountX={}): offloaded {} bloated BG apps (~{}MB) to ZRAM.",
                                    mem_avail_pct, tier.has_mountx_sd, reclaimed_bg, reclaimed_mb
                                ));
                                if !tier.is_low_end_ram && !tier.is_emmc_primary {
                                    crate::subsystems::GameController::ensure_unfragmented_normal_zone();
                                }
                            }
                        }
                    }
                }
                if game_mem_guard_at.map(|ts| now >= ts).unwrap_or(false) {
                    static CACHED_NR_CPUS: std::sync::OnceLock<usize> = std::sync::OnceLock::new();
                    let nr_cpus = *CACHED_NR_CPUS.get_or_init(|| {
                        crate::hardware::capability::HardwareCapability::resolve_cpu()
                            .total_cores
                            .max(1)
                    });
                    let mut triggered = false;
                    let mut tight_mem = false;
                    let mut evicted_any = false;
                    if let Ok(meminfo) = std::fs::read_to_string("/proc/meminfo") {
                        let (
                            mem_total_kb,
                            mem_free_kb,
                            mem_avail_kb,
                            swap_total_kb,
                            swap_free_kb,
                        ) = Self::parse_meminfo_kb(&meminfo);
                        let total_ram_mb = mem_total_kb / 1024;
                        let (mut ram_soft, ram_hard) = Self::evaluate_game_ram_tier_pressure(
                            total_ram_mb,
                            mem_total_kb,
                            mem_free_kb,
                            mem_avail_kb,
                            swap_total_kb,
                            swap_free_kb,
                        );
                        let cpu_psi = std::fs::read_to_string("/proc/pressure/cpu")
                            .ok()
                            .and_then(|s| Self::parse_cpu_psi_some_avg10(&s));
                        let mem_psi = std::fs::read_to_string("/proc/pressure/memory")
                            .ok()
                            .and_then(|s| Self::parse_mem_psi_avg10(&s));
                        let load_per_cpu = if cpu_psi.is_none() {
                            std::fs::read_to_string("/proc/loadavg")
                                .ok()
                                .and_then(|s| Self::parse_loadavg_1m(&s))
                                .map(|l| l / (nr_cpus.max(1) as f32))
                        } else {
                            None
                        };
                        let mem_avail_pct = if mem_total_kb > 0 {
                            mem_avail_kb.saturating_mul(100) / mem_total_kb
                        } else {
                            100
                        };
                        let tier = crate::hardware::DeviceTier::cached_live();
                        ram_soft = Self::evaluate_mountx_game_soft_pressure(
                            tier.has_mountx_sd,
                            mem_avail_pct,
                            ram_soft,
                        );
                        tight_mem = mem_avail_pct < 22;
                        let (cpu_soft, cpu_hard) = Self::should_guard_game_cpu_pressure(
                            cpu_psi,
                            load_per_cpu,
                            mem_avail_pct,
                            total_ram_mb,
                        );
                        let (mem_psi_soft, mem_psi_hard) = Self::should_guard_game_mem_psi(
                            mem_psi,
                            mem_avail_pct,
                            total_ram_mb,
                        );

                        let is_critical = ram_hard || cpu_hard || mem_psi_hard;
                        let is_pressure = is_critical || ram_soft || cpu_soft || mem_psi_soft;
                        if is_pressure {
                            triggered = true;
                            let reclaim_rss_mb = Self::game_guard_reclaim_rss_threshold(total_ram_mb);
                            let (reclaimed_bg, reclaimed_mb) =
                                if swap_free_kb > 512 * 1024 && now.saturating_sub(last_bg_reclaim_at) >= 45 {
                                    let res = crate::subsystems::MemoryController::reclaim_heavy_bg_anon_for_game(
                                        game_boost_pkg.as_deref(),
                                        500,
                                        reclaim_rss_mb,
                                    );
                                    if res.0 > 0 {
                                        last_bg_reclaim_at = now;
                                    }
                                    res
                                } else {
                                    (0, 0)
                                };
                            // Evict idle cached processes (adj >= 900) first without risking active services.
                            let min_adj = 900;
                            let evicted = crate::subsystems::MemoryController::evict_cached_processes_with_min_adj(
                                game_boost_pkg.as_deref(),
                                min_adj,
                            );
                            // Surgical protection when ZRAM offload & adj>=900 yielded 0 (e.g. kernels without
                            // per-process reclaim) under critical stall or tight memory (<22% avail):
                            // trim at most 2 bloated (>=256MB), adj>=700 non-protected hogs.
                            let (heavy_evicted, heavy_freed_mb) =
                                if Self::should_evict_heavy_bg_hogs_for_game(
                                    is_critical,
                                    tight_mem,
                                    reclaimed_bg,
                                    evicted,
                                ) {
                                    crate::subsystems::MemoryController::evict_heavy_bg_hogs_for_game_capped(
                                        game_boost_pkg.as_deref(),
                                        700,
                                        256,
                                        2,
                                    )
                                } else {
                                    (0usize, 0u64)
                                };
                            let total_evicted = evicted + heavy_evicted;
                            let did_am = false;
                            evicted_any = reclaimed_bg > 0 || total_evicted > 0 || did_am;
                            if evicted_any {
                                let label = if is_critical { "CRITICAL" } else { "PRESSURE" };
                                crate::utils::Logger::info(&format!(
                                    "[GAME-PRESSURE-GUARD] {} (ram_hard={}, cpu_hard={}, mem_psi_hard={}, ram_soft={}, cpu_soft={}, mem_psi_soft={}, MemFree={}MB, MemAvail={}MB, SwapFree={}MB, cpu_psi={:?}, mem_psi={:?}, load_per_cpu={:?}) -> reclaimed_bg={}({}MB) evicted={}(>={}) heavy_evicted={}({}MB) am_sync={}",
                                    label,
                                    ram_hard,
                                    cpu_hard,
                                    mem_psi_hard,
                                    ram_soft,
                                    cpu_soft,
                                    mem_psi_soft,
                                    mem_free_kb / 1024,
                                    mem_avail_kb / 1024,
                                    swap_free_kb / 1024,
                                    cpu_psi,
                                    mem_psi,
                                    load_per_cpu,
                                    reclaimed_bg,
                                    reclaimed_mb,
                                    evicted,
                                    min_adj,
                                    heavy_evicted,
                                    heavy_freed_mb,
                                    did_am
                                ));
                            }
                        }
                    }
                    // When no cached apps or AMS sync happened (e.g. game alone holds RAM), back off 45s instead of churning every 20s.
                    let guard_cooldown = if triggered {
                        if evicted_any && tight_mem { 20 } else { 45 }
                    } else {
                        15
                    };
                    game_mem_guard_at = Some(now + guard_cooldown);
                }
            } else if !in_exit_cooldown && !fg_is_transient_overlay && game_boost_active {
                Self::throttle_noisy_helpers_for_game(None, false);
                Self::shield_systemui();
                crate::subsystems::GameController::game_off();
                game_boost_active = false;
                game_boost_pkg = None;
                game_boost_pid = None;
                game_boost_recheck_at = None;
                game_worker_guard_at = None;
                game_notif_quarantine_at = None;
                game_mem_guard_at = None;
                game_proactive_reclaim_at = None;
                last_bg_reclaim_at = 0;
                Self::maybe_refresh_ufs_hotcache_on_game_exit(&mut last_hotcache_refresh_at, now);
                ChargingRegulator::set_game_charging_context(false);
                ChargingRegulator::apply_from_config();
                // Re-apply baseline execution plan for performance/extreme/powersave so game_off()
                // never leaves the kernel silently downgraded/upgraded to balance.
                if matches!(active_prof, "performance" | "extreme" | "powersave") {
                    if let Some(base_prof) = get_profile_by_name(active_prof) {
                        let plan = ExecutionPlan::build(&base_prof);
                        let _ = ProfileExecutor::execute(&plan, false);
                    }
                }
            }

            // Maintain or cleanly restore the universal 60s cold-boot Big-Core thermal burst window
            if let Some(reason) = crate::subsystems::ThermalController::maintain_cold_boot_burst(
                now,
                state.derived.temp_celsius_float,
                current_screen == ScreenState::On,
                active_prof,
                game_boost_active,
            ) {
                Logger::info(format!(
                    "[DAEMON] Cold-boot Big-Core thermal burst ended cleanly (reason: {}, batt: {:.1}°C).",
                    reason, state.derived.temp_celsius_float
                ));
            }

            // Universal Post-Boot Calm & Background Nice/Cgroup/IOPrio Sanitizer:
            // Strictly skips active gaming / Performance / Extreme modes and never touches oom < 700 or audio/UI/launcher.
            if current_screen == ScreenState::On && !game_boost_active && !is_high_perf_prof {
                let in_boot_window = if boot_window_done {
                    false
                } else if Self::read_uptime_secs().map(|u| u > 180.0).unwrap_or(true) {
                    boot_window_done = true;
                    false
                } else {
                    true
                };
                let interval_secs = if in_boot_window { 10 } else { 60 };
                if now.saturating_sub(last_bg_sanitize_ts) >= interval_secs {
                    last_bg_sanitize_ts = now;
                    let fg_pkg_ref = fg_app.as_ref().map(|a| a.package.as_str());
                    let (reniced, moved) = Self::sanitize_background_priorities(in_boot_window, fg_pkg_ref);
                    if in_boot_window {
                        if daemon_state.cycle_count % 3 == 0 {
                            Self::shield_launcher();
                        }
                        let tier = crate::hardware::DeviceTier::cached_live();
                        let evicted = Self::maybe_low_ram_boot_relief(&tier, fg_pkg_ref, now, &mut last_boot_relief_ts);
                        if evicted > 0 {
                            Logger::info(format!(
                                "[DAEMON] Boot-storm low-RAM/eMMC relief evicted {} idle cached apps cleanly.",
                                evicted
                            ));
                        }
                    } else {
                        let _ = crate::subsystems::GameController::ensure_sd_uhs_96mhz_if_cool(365);
                    }
                    if reniced > 0 || moved > 0 {
                        Logger::info(format!(
                            "[DAEMON] Background quarantine ({}): normalized {} procs/threads, moved {} to cpuctl/background.",
                            if in_boot_window { "boot-storm" } else { "steady" },
                            reniced,
                            moved
                        ));
                    }
                }
            }
            let current_mod = decision_engine.current_modifier();
            let profile_desc = if current_mod == ModifierLevel::None {
                active_prof.to_string()
            } else {
                format!("{} [{}]", active_prof, current_mod.as_str())
            };

            let temp_c = state.derived.temp_celsius_float;
            let bat_pct = state.raw.battery.capacity;
            let workload = state.derived.workload_level.as_str();

            let app_desc = match &daemon_state.current_app {
                Some(app) => format!("{} ({})", app.package, app.category.as_str()),
                None => ui("Tidak ada (Diam/Layar Mati)", "None (Idle/ScreenOff)").to_string(),
            };

            // Deduplicate telemetry log lines to eliminate continuous 1Hz flash writes during idle;
            // still logs immediately on any meaningful state change or 60s heartbeat.
            let temp_bucket = temp_c.round() as i32;
            let tele_log_sig = format!(
                "{}|{}|{}|{}|{:?}|{}",
                temp_bucket, bat_pct, workload, profile_desc, current_screen, app_desc
            );
            if tele_log_sig != last_tele_log_sig || now.saturating_sub(last_tele_log_ts) >= 60 {
                last_tele_log_sig = tele_log_sig;
                last_tele_log_ts = now;
                Logger::info(if is_english() {
                    format!("[DAEMON] Telemetry: Temp: {:.1}°C | Battery: {}% | Workload: {} | Profile: {} | Screen: {:?} | App: {}", temp_c, bat_pct, workload, profile_desc, current_screen, app_desc)
                } else {
                    format!("[DAEMON] Telemetri: Suhu: {:.1}°C | Baterai: {}% | Beban: {} | Profil: {} | Layar: {:?} | Aplikasi: {}", temp_c, bat_pct, workload, profile_desc, current_screen, app_desc)
                });
            }

            daemon_state.update_telemetry(state.clone());
            daemon_state.cycle_count += 1;

            // Autonomous Charging Regulator & Safety Guard tick (Zero-fork native)
            ChargingRegulator::tick();

            // Autonomous Scheduler & EAS Boost Priority Guardian tick
            // Performance & Extreme stay 100% unrestricted without thermal/battery downgrade.
            let guardian_prof = match (active_prof, current_mod) {
                ("extreme", _) | ("performance", _) => active_prof,
                (_, ModifierLevel::None) => active_prof,
                (_, ModifierLevel::ThermalThrottled) | (_, ModifierLevel::BatterySaver) => "balance",
                _ => active_prof,
            };
            crate::subsystems::SchedulerGuardian::tick(guardian_prof, current_screen == ScreenState::On);

            // Check if multitasking is active (reuses latest ForegroundDetector pass, zero extra /proc scan)
            let is_multitask = if current_screen == ScreenState::On {
                fg_detector.is_multitasking_active()
            } else {
                false
            };

            // Autonomous Universal Multi-Factor Dynamic GPU Governor tick
            crate::subsystems::GpuController::tick_dynamic_scaler(
                state.derived.workload_level,
                state.derived.temp_celsius_float,
                active_prof,
                current_screen == ScreenState::On,
                is_multitask,
                eval_fg,
            );

            // Autonomous Universal Dynamic Display Governor tick (Auto 60 <-> 90 <-> 120Hz)
            crate::subsystems::DisplayController::tick_dynamic_display_scaler(
                eval_fg,
                active_prof,
                current_screen == ScreenState::On,
                is_multitask,
            );

            // Autonomous Universal Dynamic CPU Cluster Governor & Ceiling Guardian tick
            crate::subsystems::ClusterController::tick_dynamic_scaler(
                current_screen == ScreenState::On,
                active_prof,
            );

            // Self-heal stale multi-core thermal isolation when silicon is below recovery ceiling
            if current_screen == ScreenState::On && daemon_state.cycle_count % 10 == 0 && active_prof != "powersave" {
                crate::subsystems::thermal::ThermalController::recover_stale_cpu_isolation();
            }

            // Autonomous ADB Wireless Keep-Alive & Port Lock Watchdog tick
            crate::subsystems::AdbController::tick();

            // Autonomous Zygote & USAP Pool Integrity Guard tick (Screen-on, throttled)
            crate::subsystems::ZygoteGuard::tick(current_screen == ScreenState::On);

            // Autonomous VMA Shield Watchdog tick (Screen-ON only, every ~60 cycles)
            if current_screen == ScreenState::On && daemon_state.cycle_count % 60 == 0 {
                crate::subsystems::MemoryController::check_vma_health(fg_app.as_ref());
            }

            // Fast SystemUI Priority Guardian tick every 5 cycles (restores nice -10 / fg cpuctl immediately after game exit or SystemUI restart)
            if current_screen == ScreenState::On && !game_boost_active && daemon_state.cycle_count % 5 == 0 {
                Self::shield_systemui_fast();
            }

            // Daily Balance Soft Memory-Stall Relief every 10 cycles (Screen-ON, non-gaming)
            if current_screen == ScreenState::On
                && !game_boost_active
                && !matches!(active_prof, "performance" | "extreme")
                && daemon_state.cycle_count % 10 == 0
            {
                let fg_pkg_ref = fg_app.as_ref().map(|a| a.package.as_str());
                let trimmed = Self::maybe_daily_mem_relief(fg_pkg_ref, now, &mut last_daily_mem_relief_ts);
                if trimmed > 0 {
                    Logger::info(format!(
                        "[MEM-RELIEF] Trimmed {} dead cached apps + compacted ZRAM to prevent UI reclaim stutter.",
                        trimmed
                    ));
                }
            }

            // Autonomous Companion App Shield & SystemUI/Launcher/SysBTA Priority Guardian tick (Screen-ON only, every ~30 cycles)
            if current_screen == ScreenState::On && daemon_state.cycle_count % 30 == 0 {
                Self::shield_companion_app();
                if !game_boost_active {
                    Self::shield_systemui();
                    if crate::subsystems::DisplayController::current_active_hz_fast() < 90 {
                        crate::subsystems::GameController::prioritize_surfaceflinger(-10);
                    }
                }
                Self::shield_launcher();
                Self::shield_sysbta();
            }

            // Native Idle Charging Maintenance Scheduler (max 1x/24h strictly when Screen OFF + Charging + Cool <39C)
            if crate::subsystems::MaintenanceController::can_run_idle_charging_maintenance(
                current_screen == ScreenState::Off,
                ChargingRegulator::is_hardware_plugged(),
                temp_c,
                now.saturating_sub(last_maintenance_ts),
            ) {
                last_maintenance_ts = now;
                Logger::info(ui(
                    "[DAEMON] Memulai pemeliharaan idle-charging 24 jam (Screen OFF + Charging + Suhu Aman)...",
                    "[DAEMON] Running scheduled 24h idle-charging maintenance (Screen OFF + Charging + Cool)...",
                ));
                std::thread::spawn(move || {
                    let _ = crate::subsystems::MaintenanceController::run_idle_charging_maintenance(now);
                });
            }

            let (mod_name, mod_desc) = match current_mod {
                ModifierLevel::None => ("None", "Full Base Profile"),
                ModifierLevel::ThermalCooling => ("ThermalCooling", "-15% CPU floor"),
                ModifierLevel::ThermalThrottled => ("ThermalThrottled", "-30% CPU floor, GPU boost off"),
                ModifierLevel::BatterySaver => ("BatterySaver", "-10% CPU floor"),
            };

            let status_sig = format!("{}|{}|{}|{:?}", active_prof, mod_name, app_desc, current_screen);
            let status_changed = status_sig != last_tmp_status_sig;
            let screen_on = current_screen == ScreenState::On;
            let bat_changed = bat_pct != last_tmp_bat_pct;
            let tier = crate::hardware::DeviceTier::cached_live();
            let is_plugged_now = ChargingRegulator::is_hardware_plugged();
            let mirror_status_tmp = status_changed
                || (screen_on && (bat_changed || now.saturating_sub(last_tmp_status_sync) >= 60));
            let mirror_tele_tmp = false;

            if status_changed {
                last_tmp_status_sig = status_sig;
            }
            if mirror_status_tmp {
                last_tmp_status_sync = now;
                last_tmp_bat_pct = bat_pct;
            }

            // Live status & telemetry live strictly in RAM tmpfs (`/dev/lynxd_*.json`);
            // `/data/local/tmp/lynxd_*.json` symlinks point to `/dev` at daemon startup (zero flash wear).
            if screen_on || status_changed || is_plugged_now {
                Self::write_status_snapshot(
                    active_prof,
                    current_mod,
                    &app_desc,
                    temp_c,
                    bat_pct,
                    mirror_status_tmp,
                );
            }

            let tele_interval = if extreme_game_steady { 5 } else { 3 };
            let refresh_dev_tele = (screen_on || is_plugged_now)
                && (status_changed || now.saturating_sub(last_dev_tele_sync) >= tele_interval);
            if refresh_dev_tele {
                last_dev_tele_sync = now;
                let unified_json = state.to_unified_json(
                    Some(active_prof),
                    Some(mod_name),
                    Some(mod_desc),
                    Some(std::process::id()),
                );
                Self::write_telemetry_snapshot(&unified_json, mirror_tele_tmp);
            }

            // Dynamic Polling Interval per PROJECT.md interface contract:
            // - If ChargingRegulator::is_hardware_plugged() is true: loop interval <= 1 second (regardless of screen state).
            // - If unplugged and screen off: loop interval 20 seconds.
            // - Disconnect latency guarantee: <= 1000 ms (strictly < 2 seconds).
            let is_plugged = ChargingRegulator::is_hardware_plugged();
            let sleep_duration = if is_plugged {
                match current_screen {
                    ScreenState::Off => Duration::from_secs(4), // Screen off while charging: active 1s ticks in 500ms chunks
                    _ if extreme_game_steady || stationary_idle => Duration::from_secs(2),
                    _ => Duration::from_secs(1),                // Screen active while charging: responsive yet zero churn
                }
            } else {
                match current_screen {
                    ScreenState::Off => Duration::from_secs(20), // Deep Sleep Shield: 20 seconds
                    _ => {
                        if (active_prof == "balance" || active_prof == "powersave")
                            && state.derived.workload_level == crate::state::device_state::WorkloadLevel::Idle
                            && !crate::daemon::TouchDetector::is_touch_recent(2500)
                            && !crate::daemon::TouchDetector::is_finger_down()
                        {
                            Duration::from_secs(tier.balance_daemon_idle_sleep_secs())
                        } else if active_prof == "extreme" && game_boost_active {
                            Duration::from_secs(2) // Extreme locked-clock gaming: clocks are pinned, avoid 1Hz daemon CPU churn while keeping <=1s plug-in detection
                        } else {
                            Duration::from_secs(1) // Active touch / burst / gaming: 1 second for instant responsiveness
                        }
                    }
                }
            };

            // Dynamic sleep chunking:
            // - While plugged in: 500ms chunks for sub-500ms disconnect detection.
            // - While unplugged & screen off: undisturbed deep sleep without sysfs polling wakeups.
            // - While unplugged & screen active: 250ms chunks to detect events promptly.
            if is_plugged {
                let chunks = (sleep_duration.as_millis() / 500) as usize;
                for idx in 0..chunks {
                    if !DaemonLifecycle::is_running() {
                        break;
                    }
                    let currently_plugged = ChargingRegulator::is_hardware_plugged();
                    if currently_plugged != is_plugged {
                        // Edge trigger: hardware plug state changed! Break sleep loop immediately
                        if !currently_plugged {
                            ChargingRegulator::handle_disconnect();
                        }
                        break;
                    }

                    if !currently_plugged {
                        ChargingRegulator::handle_disconnect();
                        break;
                    } else if idx > 0 && idx % 2 == 0 {
                        ChargingRegulator::tick();
                    }
                    sleep(Duration::from_millis(500));
                    if current_screen == ScreenState::Off && screen.detect() == ScreenState::On {
                        break;
                    }
                }
            } else if current_screen == ScreenState::Off {
                // Deep Sleep Shield: Unplugged & screen OFF uses monotonic 500ms chunking when a
                // zero-fork sysfs display node exists (kernel sleep suspends CLOCK_MONOTONIC timers,
                // so C-state sleep wakes 0 extra times while guaranteeing <=500ms button-wake detection
                // plus instant TouchDetector WAKE_HINT break on first finger contact).
                let chunk_ms: u64 = if screen.active_node.is_some() { 500 } else { 2000 };
                let total_chunks = ((sleep_duration.as_millis() as u64) / chunk_ms).max(1);
                for _ in 0..total_chunks {
                    if !DaemonLifecycle::is_running() {
                        break;
                    }
                    sleep(Duration::from_millis(chunk_ms));
                    if crate::daemon::TouchDetector::take_wake_hint()
                        || screen.detect() == ScreenState::On
                    {
                        break;
                    }
                }
            } else {
                // Active screen (unplugged):
                // - In Extreme mode clocks are locked at peak OPP/Hz, so sub-cycle scaling is redundant CPU waste.
                // - In Performance mode: 250ms sub-cycle ticks (4 Hz) for aggressive 60<->120Hz & GPU scaling.
                // - In Balance/Powersave during active touch: 500ms sub-cycle ticks (2 Hz), relying on sub-1ms
                //   TouchDetector::on_hardware_touch() for instant ramp-up while cutting daemon CPU wakeups in half.
                let needs_subcycle = active_prof != "extreme"
                    && ((active_prof == "performance"
                        && (crate::daemon::TouchDetector::is_touch_recent(1500)
                            || crate::daemon::TouchDetector::is_finger_down()
                            || state.derived.workload_level != crate::state::device_state::WorkloadLevel::Idle))
                        || crate::daemon::TouchDetector::is_touch_recent(1500)
                        || crate::daemon::TouchDetector::is_finger_down());
                if needs_subcycle {
                    let tick_ms: u128 = if active_prof == "performance" { 250 } else { 500 };
                    let chunks = (sleep_duration.as_millis() / tick_ms).max(1);
                    for _ in 0..chunks {
                        if !DaemonLifecycle::is_running() {
                            break;
                        }
                        if ChargingRegulator::is_hardware_plugged() {
                            break;
                        }
                        sleep(Duration::from_millis(tick_ms as u64));
                        if screen.active_node.is_some() && screen.detect() == ScreenState::Off {
                            break;
                        }

                        crate::subsystems::DisplayController::tick_dynamic_display_scaler(
                            eval_fg,
                            active_prof,
                            true,
                            is_multitask,
                        );
                        crate::subsystems::GpuController::tick_dynamic_scaler(
                            state.derived.workload_level,
                            state.derived.temp_celsius_float,
                            active_prof,
                            true,
                            is_multitask,
                            eval_fg,
                        );
                    }
                } else {
                    let half_secs = (sleep_duration.as_millis() / 500).max(1);
                    for _ in 0..half_secs {
                        if !DaemonLifecycle::is_running() || ChargingRegulator::is_hardware_plugged() {
                            break;
                        }
                        sleep(Duration::from_millis(500));
                        if screen.active_node.is_some() && screen.detect() == ScreenState::Off {
                            break;
                        }
                        if active_prof != "extreme"
                            && (crate::daemon::TouchDetector::is_touch_recent(1000)
                                || crate::daemon::TouchDetector::is_finger_down())
                        {
                            break;
                        }
                    }
                }
            }
        }

        Logger::info(if is_english() {
            format!("Lynx Daemon shutting down gracefully after {} health cycles. Releasing PID lock...", daemon_state.cycle_count)
        } else {
            format!("Daemon Lynx berhenti dengan aman setelah {} siklus kesehatan. Melepaskan kunci PID...", daemon_state.cycle_count)
        });
        let _ = std::fs::remove_file(Self::status_snapshot_path());
        let _ = std::fs::remove_file(Self::telemetry_snapshot_path());
        DaemonLifecycle::release_lock();
        Logger::info(ui("Daemon Lynx berhenti dengan bersih.", "Lynx Daemon stopped cleanly."));

        Ok(())
    }

    pub fn status_snapshot_path() -> std::path::PathBuf {
        #[cfg(target_os = "android")]
        {
            if std::path::Path::new("/dev").exists() {
                return std::path::PathBuf::from("/dev/lynxd_status.json");
            }
        }
        std::path::PathBuf::from("./lynxd_status.json")
    }

    pub fn telemetry_snapshot_path() -> std::path::PathBuf {
        #[cfg(target_os = "android")]
        {
            if std::path::Path::new("/dev").exists() {
                return std::path::PathBuf::from("/dev/lynxd_telemetry.json");
            }
        }
        std::path::PathBuf::from("./lynxd_telemetry.json")
    }

    fn ensure_tmp_ram_symlinks() {
        #[cfg(target_os = "android")]
        {
            for (src, dst) in [
                ("/dev/lynxd_telemetry.json", "/data/local/tmp/lynxd_telemetry.json"),
                ("/dev/lynxd_status.json", "/data/local/tmp/lynxd_status.json"),
            ] {
                if !std::path::Path::new(src).exists() {
                    let _ = std::fs::write(src, "{}\n");
                }
                let _ = std::fs::remove_file(dst);
                let _ = std::os::unix::fs::symlink(src, dst);
            }
        }
    }

    fn write_telemetry_snapshot(content: &str, mirror_to_tmp: bool) {
        let path = Self::telemetry_snapshot_path();
        if std::fs::write(&path, content).is_ok() {
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o644));
            }
        }
        if mirror_to_tmp {
            #[cfg(target_os = "android")]
            {
                let tmp_path = std::path::Path::new("/data/local/tmp/lynxd_telemetry.json");
                if std::fs::write(tmp_path, content).is_ok() {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = std::fs::set_permissions(tmp_path, std::fs::Permissions::from_mode(0o644));
                }
            }
        }
    }

    fn write_status_snapshot(
        profile: &str,
        modifier: ModifierLevel,
        app_desc: &str,
        temp_c: f32,
        battery_pct: u32,
        mirror_to_tmp: bool,
    ) {
        let (mod_name, mod_desc) = match modifier {
            ModifierLevel::None => ("None", "Full Base Profile"),
            ModifierLevel::ThermalCooling => ("ThermalCooling", "-15% CPU floor"),
            ModifierLevel::ThermalThrottled => ("ThermalThrottled", "-30% CPU floor, GPU boost off"),
            ModifierLevel::BatterySaver => ("BatterySaver", "-10% CPU floor"),
        };

        let content = format!(
            "{{\"profile\":{},\"modifier\":{},\"modifier_desc\":{},\"app\":{},\"temp_c\":{:.1},\"battery_pct\":{}}}\n",
            crate::utils::json::quote(profile),
            crate::utils::json::quote(mod_name),
            crate::utils::json::quote(mod_desc),
            crate::utils::json::quote(app_desc),
            temp_c,
            battery_pct
        );

        let status_path = Self::status_snapshot_path();
        if std::fs::write(&status_path, &content).is_ok() {
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(&status_path, std::fs::Permissions::from_mode(0o644));
            }
        }
        if mirror_to_tmp {
            #[cfg(target_os = "android")]
            {
                let tmp_path = std::path::Path::new("/data/local/tmp/lynxd_status.json");
                if std::fs::write(tmp_path, &content).is_ok() {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = std::fs::set_permissions(tmp_path, std::fs::Permissions::from_mode(0o644));
                }
            }
        }
    }

    pub fn notify_profile_transition(profile: &str, reason: &str) -> std::thread::JoinHandle<()> {
        #[cfg(target_os = "android")]
        {
            let feedback_style = std::fs::read_to_string("/data/adb/lynx/feedback_style")
                .unwrap_or_default()
                .trim()
                .to_string();

            let mode_label = match profile {
                "extreme" => "Ekstrem",
                "performance" => "Performa",
                "powersave" => "Hemat Daya",
                "auto" => "Auto (AI)",
                _ => "Seimbang",
            };
            let clean_reason = reason.trim();
            let is_generic_reason = clean_reason.is_empty()
                || clean_reason.eq_ignore_ascii_case("manual")
                || clean_reason.eq_ignore_ascii_case("manual select")
                || clean_reason.to_lowercase().contains("cli")
                || clean_reason.to_lowercase().contains("apply");
            let short_reason = if is_generic_reason {
                String::new()
            } else if clean_reason.len() > 30 {
                clean_reason[..30].to_string()
            } else {
                clean_reason.to_string()
            };
            let notif_text = if short_reason.is_empty() {
                format!("Mode {} Aktif", mode_label)
            } else {
                format!("Mode {} Aktif — {}", mode_label, short_reason)
            };
            let profile_owned = profile.to_string();

            // Run system notifications and broadcast asynchronously so main transition thread is NEVER blocked by Java VM startup
            std::thread::spawn(move || {
                // 1. Post native Android System Notification ONLY when user explicitly chose status_bar
                if feedback_style == "status_bar" {
                    let _ = std::process::Command::new("/system/bin/cmd")
                        .args(&[
                            "notification",
                            "post",
                            "-t",
                            "Lynx",
                            "lynx_mode",
                            &notif_text,
                        ])
                        .stdin(std::process::Stdio::null())
                        .stdout(std::process::Stdio::null())
                        .stderr(std::process::Stdio::null())
                        .status();
                }

                // 2. Broadcast intent for Lynx Companion APK & Floating HUD (ALWAYS broadcast for state synchronization!)
                let _ = std::process::Command::new("/system/bin/am")
                    .args(&[
                        "broadcast",
                        "--user",
                        "0",
                        "-a",
                        "com.noir.lynx.PROFILE_CHANGED",
                        "-n",
                        "com.noir.lynx/.receiver.LynxProfileReceiver",
                        "-f",
                        "0x10000000",
                        "--include-stopped-packages",
                        "-e",
                        "profile",
                        &profile_owned,
                        "-e",
                        "reason",
                        &short_reason,
                    ])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status();

                let _ = std::process::Command::new("/system/bin/am")
                    .args(&[
                        "broadcast",
                        "--user",
                        "0",
                        "-a",
                        "com.noir.lynx.ACTION_PROFILE_SYNCHRONIZED",
                        "-p",
                        "com.noir.lynx",
                        "-f",
                        "0x10000000",
                        "--es",
                        "profile",
                        &profile_owned,
                    ])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status();
            })
        }
        #[cfg(not(target_os = "android"))]
        {
            let _ = (profile, reason);
            std::thread::spawn(|| {})
        }
    }

    pub fn read_cooldown_duration() -> u64 {
        for path in &[
            "/data/adb/lynx/cooldown_duration",
            "/data/adb/modules/Lynx/cooldown_duration",
        ] {
            if let Ok(s) = std::fs::read_to_string(path) {
                if let Ok(val) = s.trim().parse::<u64>() {
                    return val;
                }
            }
        }
        30 // Default 30s
    }

    pub fn read_baseline_profile() -> Option<String> {
        for path in &[
            "/data/adb/lynx/baseline_profile",
            "/data/adb/modules/Lynx/baseline_profile",
        ] {
            if let Ok(s) = std::fs::read_to_string(path) {
                let trimmed = s.trim().to_lowercase();
                if !trimmed.is_empty() {
                    return Some(trimmed);
                }
            }
        }
        None
    }

    /// Protects the Companion App (com.noir.lynx) by setting its OOM score to -900 on >=6GB RAM,
    /// while skipping -900 lock on <=4.5GB devices so the 120-250MB UI never squeezes foreground multitasking.
    pub fn shield_companion_app() {
        if crate::hardware::DeviceTier::cached_live().is_low_end_ram {
            return;
        }
        for pkg in &["com.noir.lynx", "com.noir.lynx.debug"] {
            if let Some(pid) = crate::subsystems::GameController::find_pid_for_package(pkg) {
                let oom_path = format!("/proc/{}/oom_score_adj", pid);
                let _ = std::fs::write(&oom_path, "-900");
            }
        }
    }

    /// Evaluates two-tier universal game memory guard thresholds from `/proc/meminfo`:
    /// - `soft_trim`: invokes graceful AMS `am kill-all` only on genuine free/swap pressure
    ///   (`MemFree < 1.5%`, or `< 3%` coupled with `< 70% SwapFree`, or `MemAvailable < 25%`,
    ///   or `SwapFree < 55%`) so healthy Linux page-cache (`~150–260MB` free on 8GB) never
    ///   triggers spurious mid-combat `am kill-all` Binder IPC storms.
    /// - `hard_evict`: reserves selective native eviction strictly for critical exhaustion
    ///   (`MemAvailable < 14%` or `< 512MB`, or `SwapFree < 30%`).
    pub fn should_guard_game_memory(
        mem_total_kb: u64,
        mem_free_kb: u64,
        mem_avail_kb: u64,
        swap_total_kb: u64,
        swap_free_kb: u64,
    ) -> (bool, bool) {
        let free_critical_low = mem_total_kb > 0 && mem_free_kb.saturating_mul(200) < mem_total_kb.saturating_mul(3);
        let free_with_swap_pressure = mem_total_kb > 0
            && swap_total_kb > 0
            && mem_free_kb.saturating_mul(100) < mem_total_kb.saturating_mul(3)
            && swap_free_kb.saturating_mul(100) < swap_total_kb.saturating_mul(70);
        let avail_soft_low = mem_total_kb > 0 && mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(22);
        let swap_soft_low = swap_total_kb > 0 && swap_free_kb.saturating_mul(100) < swap_total_kb.saturating_mul(55);
        let soft_trim = free_critical_low || free_with_swap_pressure || avail_soft_low || swap_soft_low;

        let avail_critical = (mem_total_kb > 0 && mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(14))
            || mem_avail_kb < 512 * 1024;
        let swap_critical = swap_total_kb > 0 && swap_free_kb.saturating_mul(100) < swap_total_kb.saturating_mul(30);
        let hard_evict = avail_critical || swap_critical;

        (soft_trim, hard_evict)
    }

    fn parse_meminfo_kb(meminfo: &str) -> (u64, u64, u64, u64, u64) {
        let mut mem_total_kb = 0u64;
        let mut mem_free_kb = u64::MAX;
        let mut mem_avail_kb = u64::MAX;
        let mut swap_total_kb = 0u64;
        let mut swap_free_kb = 0u64;
        for line in meminfo.lines() {
            let mut parts = line.split_whitespace();
            let Some(key) = parts.next() else { continue };
            let val = parts.next().and_then(|s| s.parse::<u64>().ok());
            match (key, val) {
                ("MemTotal:", Some(v)) => mem_total_kb = v,
                ("MemFree:", Some(v)) => mem_free_kb = v,
                ("MemAvailable:", Some(v)) => mem_avail_kb = v,
                ("SwapTotal:", Some(v)) => swap_total_kb = v,
                ("SwapFree:", Some(v)) => swap_free_kb = v,
                _ => {}
            }
        }
        (mem_total_kb, mem_free_kb, mem_avail_kb, swap_total_kb, swap_free_kb)
    }

    pub(crate) fn proactive_game_reclaim_rss_threshold(total_ram_mb: u64) -> u64 {
        if total_ram_mb > 0 && total_ram_mb <= 4500 {
            128
        } else if total_ram_mb > 0 && total_ram_mb <= 8500 {
            150
        } else {
            256
        }
    }

    pub(crate) fn game_guard_reclaim_rss_threshold(total_ram_mb: u64) -> u64 {
        if total_ram_mb > 0 && total_ram_mb <= 4500 {
            128
        } else if total_ram_mb > 0 && total_ram_mb <= 8500 {
            160
        } else {
            256
        }
    }

    pub(crate) fn evaluate_mountx_game_soft_pressure(
        has_mountx_sd: bool,
        mem_avail_pct: u64,
        base_ram_soft: bool,
    ) -> bool {
        base_ram_soft || (has_mountx_sd && mem_avail_pct < 25)
    }

    fn reconcile_orphaned_hud_session(now: u64) {
        static LAST_CHECK: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        let prev = LAST_CHECK.load(std::sync::atomic::Ordering::Relaxed);
        if now.saturating_sub(prev) < 15 {
            return;
        }
        LAST_CHECK.store(now, std::sync::atomic::Ordering::Relaxed);
        let journal = std::path::Path::new("/dev/lynx_hud_session.json");
        if !journal.exists() {
            return;
        }
        // Only clean up when :hud process (release OR debug) is confirmed dead
        let hud_alive = std::process::Command::new("/system/bin/pgrep")
            .args(["-f", r"com\.noir\.lynx(\.debug)?:hud"])
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map(|s| s.success())
            .unwrap_or(false);
        if !hud_alive {
            let content = std::fs::read_to_string(journal).unwrap_or_default();
            let flag_true = |k: &str| content.contains(&format!("\"{}\":true", k)) || content.contains(&format!("\"{}\": true", k));
            if flag_true("kernel_touch") || flag_true("touch_esports") || flag_true("touch_sampling") {
                let _ = std::fs::remove_file("/data/adb/lynx/hud_touch_active");
                let _ = std::fs::write("/sys/module/tpd_setting/parameters/tpd_em_debounce_time", "4");
                let _ = std::fs::write("/sys/module/tpd_setting/parameters/tpd_em_auto_time_interval", "10");
                let _ = std::process::Command::new("settings").args(["put", "system", "touch_game_mode", "0"]).status();
            }
            if flag_true("net_turbo") {
                let _ = crate::subsystems::NetworkController::apply_balance();
            }
            if flag_true("focus_auto") {
                let _ = std::process::Command::new("settings").args(["put", "global", "zen_mode", "0"]).status();
                let _ = std::process::Command::new("settings").args(["put", "global", "heads_up_notifications_enabled", "1"]).status();
            }
            let _ = std::fs::remove_file(journal);
            let _ = std::fs::remove_file("/dev/lynx_hud_override");
            let _ = std::fs::remove_file("/data/adb/lynx/hud_override");
            ChargingRegulator::set_game_charging_context(false);
            ChargingRegulator::apply_from_config();
            Logger::info("[DAEMON] Reconciled orphaned /dev/lynx_hud_session.json and restored active HUD mutations.");
        }
    }

    fn maybe_refresh_ufs_hotcache_on_game_exit(last_refresh_at: &mut u64, now: u64) {
        if now.saturating_sub(*last_refresh_at) < 300 {
            return;
        }
        let tier = crate::hardware::DeviceTier::cached_live();
        if !tier.has_mountx_sd {
            return;
        }
        let script = std::path::Path::new("/data/adb/modules/Lynx/core/ufs_hotcache.sh");
        if !script.exists() {
            return;
        }
        *last_refresh_at = now;
        let _ = std::process::Command::new("/system/bin/sh")
            .args([script.to_str().unwrap_or_default(), "--refresh"])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .spawn();
    }

    pub(crate) fn evaluate_game_ram_tier_pressure(
        total_ram_mb: u64,
        mem_total_kb: u64,
        mem_free_kb: u64,
        mem_avail_kb: u64,
        swap_total_kb: u64,
        swap_free_kb: u64,
    ) -> (bool, bool) {
        let (mut soft, mut hard) = Self::should_guard_game_memory(
            mem_total_kb,
            mem_free_kb,
            mem_avail_kb,
            swap_total_kb,
            swap_free_kb,
        );
        if total_ram_mb > 0 && total_ram_mb <= 4500 && mem_total_kb > 0 {
            if mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(30) {
                soft = true;
            }
            if mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(22) {
                hard = true;
            }
        }
        (soft, hard)
    }

    /// Parses Linux `/proc/pressure/cpu` `some avg10=XX.XX` percentage.
    pub(crate) fn parse_cpu_psi_some_avg10(content: &str) -> Option<f32> {
        for line in content.lines() {
            let trimmed = line.trim();
            if trimmed.starts_with("some ") {
                for tok in trimmed.split_whitespace() {
                    if let Some(val) = tok.strip_prefix("avg10=") {
                        if let Ok(parsed) = val.parse::<f32>() {
                            return Some(parsed);
                        }
                    }
                }
            }
        }
        None
    }

    /// Parses Linux `/proc/pressure/memory` (`some avg10=X`, `full avg10=Y`).
    pub(crate) fn parse_mem_psi_avg10(content: &str) -> Option<(f32, f32)> {
        let mut some_val: Option<f32> = None;
        let mut full_val: Option<f32> = None;
        for line in content.lines() {
            let trimmed = line.trim();
            let target = if trimmed.starts_with("some ") {
                Some(&mut some_val)
            } else if trimmed.starts_with("full ") {
                Some(&mut full_val)
            } else {
                None
            };
            if let Some(slot) = target {
                for tok in trimmed.split_whitespace() {
                    if let Some(val) = tok.strip_prefix("avg10=") {
                        if let Ok(parsed) = val.parse::<f32>() {
                            *slot = Some(parsed);
                        }
                    }
                }
            }
        }
        match (some_val, full_val) {
            (Some(s), Some(f)) => Some((s, f)),
            (Some(s), None) => Some((s, 0.0)),
            (None, Some(f)) => Some((f, f)),
            (None, None) => None,
        }
    }

    /// Universal Memory-PSI pressure classifier during gameplay (detects page-cache/reclaim thrash
    /// even when `MemAvailable` looks high due to reclaimable file cache).
    pub(crate) fn should_guard_game_mem_psi(
        mem_psi: Option<(f32, f32)>,
        mem_avail_pct: u64,
        total_ram_mb: u64,
    ) -> (bool, bool) {
        let Some((some, full)) = mem_psi else {
            return (false, false);
        };
        let hard_avail_gate = if total_ram_mb > 0 && total_ram_mb <= 4500 {
            32
        } else {
            26
        };
        let hard = full >= 2.0 || (some >= 6.0 && mem_avail_pct < hard_avail_gate);
        let soft = hard || some >= 2.5 || full >= 0.8;
        (soft, hard)
    }

    /// Parses 1-minute load average from Linux `/proc/loadavg`.
    pub(crate) fn parse_loadavg_1m(content: &str) -> Option<f32> {
        content
            .split_whitespace()
            .next()
            .and_then(|s| s.parse::<f32>().ok())
    }

    /// Rate-limits heavy `am kill-all` JVM spawns during gameplay: syncs AMS at most once/60s after
    /// real native eviction, or at most once/120s under critical exhaustion when 0 cached apps remain.
    #[cfg(test)]
    pub(crate) fn should_invoke_am_kill_all(
        native_evicted: usize,
        now: u64,
        last_am_at: u64,
        is_critical: bool,
    ) -> bool {
        if native_evicted > 0 {
            last_am_at == 0 || now.saturating_sub(last_am_at) >= 60
        } else {
            is_critical && (last_am_at == 0 || now.saturating_sub(last_am_at) >= 120)
        }
    }

    /// Universal in-game CPU contention guard using PSI (`some avg10`) on modern kernels
    /// or normalized `load1 / nr_cpus` fallback on legacy 4.4/4.9/4.14 kernels.
    pub fn should_guard_game_cpu_pressure(
        cpu_psi_some_avg10: Option<f32>,
        load1_per_cpu: Option<f32>,
        mem_avail_pct: u64,
        total_ram_mb: u64,
    ) -> (bool, bool) {
        let avail_gate = if total_ram_mb > 0 && total_ram_mb <= 4500 {
            48
        } else {
            42
        };
        if let Some(psi) = cpu_psi_some_avg10 {
            let hard_evict = psi >= 50.0 && mem_avail_pct < 38;
            let soft_trim = hard_evict || psi >= 35.0 || (psi >= 18.0 && mem_avail_pct < avail_gate);
            (soft_trim, hard_evict)
        } else if let Some(lpc) = load1_per_cpu {
            let hard_evict = lpc >= 2.00 && mem_avail_pct < 35;
            let soft_trim = hard_evict || lpc >= 1.50 || (lpc >= 1.15 && mem_avail_pct < avail_gate);
            (soft_trim, hard_evict)
        } else {
            (false, false)
        }
    }

    #[allow(dead_code)]
    fn evaluate_game_mem_guard(meminfo: &str) -> (bool, bool, u64, u64, u64) {
        let (mem_total_kb, mem_free_kb, mem_avail_kb, swap_total_kb, swap_free_kb) =
            Self::parse_meminfo_kb(meminfo);
        let (soft_trim, hard_evict) = Self::should_guard_game_memory(
            mem_total_kb,
            mem_free_kb,
            mem_avail_kb,
            swap_total_kb,
            swap_free_kb,
        );
        (soft_trim, hard_evict, mem_free_kb, mem_avail_kb, swap_free_kb)
    }

    fn apply_systemui_priorities(yield_for_game: bool) {
        if let Some(pid) = crate::subsystems::GameController::find_pid_for_package("com.android.systemui") {
            if !yield_for_game {
                let sui_path = std::path::PathBuf::from(format!("/proc/{}", pid));
                let (cur_cpuctl, _) = Self::read_pid_cgroups(&sui_path);
                if matches!(
                    cur_cpuctl.as_deref(),
                    Some("/system-background") | Some("/background")
                ) {
                    let fg_cg = std::path::Path::new("/dev/cpuctl/foreground/cgroup.procs");
                    let root_cg = std::path::Path::new("/dev/cpuctl/cgroup.procs");
                    if fg_cg.exists() {
                        let _ = std::fs::write(fg_cg, format!("{}\n", pid));
                    } else if root_cg.exists() {
                        let _ = std::fs::write(root_cg, format!("{}\n", pid));
                    }
                }
            }

            let main_prio = if yield_for_game { 0 } else { -10 };
            #[cfg(unix)]
            unsafe {
                setpriority(0, pid, main_prio);
            }
            #[cfg(not(unix))]
            {
                let pid_str = pid.to_string();
                let prio_str = main_prio.to_string();
                let _ = std::process::Command::new("renice").args(&["-n", &prio_str, "-p", &pid_str]).output();
            }

            if let Ok(entries) = std::fs::read_dir(format!("/proc/{}/task", pid)) {
                for entry in entries.flatten() {
                    let comm_path = entry.path().join("comm");
                    if let Ok(comm) = std::fs::read_to_string(&comm_path) {
                        let comm_trim = comm.trim();
                        let tid_str = entry.file_name().to_string_lossy().to_string();
                        #[allow(unused_variables)]
                        if let Ok(tid) = tid_str.parse::<u32>() {
                            let is_ui_worker = comm_trim == "RenderThread"
                                || comm_trim.starts_with("wmshell.anim")
                                || comm_trim.starts_with("wmshell.main")
                                || comm_trim.starts_with("hwuiTask");
                            if !is_ui_worker {
                                continue;
                            }
                            let p = if yield_for_game {
                                0
                            } else if comm_trim == "RenderThread" {
                                -16
                            } else if comm_trim.starts_with("hwuiTask") {
                                -8
                            } else {
                                -10
                            };

                            #[cfg(unix)]
                            unsafe {
                                setpriority(0, tid, p);
                            }
                            #[cfg(not(unix))]
                            {
                                let p_str = p.to_string();
                                let _ = std::process::Command::new("renice").args(&["-n", &p_str, "-p", &tid_str]).output();
                            }
                        }
                    }
                }
            }

            let oom_path = format!("/proc/{}/oom_score_adj", pid);
            let _ = std::fs::write(&oom_path, "-1000");
        }
    }

    /// Protects SystemUI (com.android.systemui) and elevates its UI thread and RenderThread
    /// to eliminate notification shade and status bar stutter when many notifications are active.
    pub fn shield_systemui() {
        Self::apply_systemui_priorities(false);
    }

    /// Lightweight check run every ~5 Screen-ON cycles that re-elevates SystemUI immediately
    /// only when its main thread nice drifted > -10 or its cpuctl remained in background.
    pub fn shield_systemui_fast() {
        static CACHED_SYSTEMUI_PID: std::sync::atomic::AtomicU32 =
            std::sync::atomic::AtomicU32::new(0);
        let cached_pid = CACHED_SYSTEMUI_PID.load(std::sync::atomic::Ordering::Relaxed);
        let pid = if cached_pid > 0
            && std::fs::read(format!("/proc/{}/cmdline", cached_pid))
                .ok()
                .map(|bytes| {
                    let s = String::from_utf8_lossy(&bytes);
                    s.split('\0').next().unwrap_or("") == "com.android.systemui"
                })
                .unwrap_or(false)
        {
            cached_pid
        } else {
            let Some(found) = crate::subsystems::GameController::find_pid_for_package("com.android.systemui") else {
                CACHED_SYSTEMUI_PID.store(0, std::sync::atomic::Ordering::Relaxed);
                return;
            };
            CACHED_SYSTEMUI_PID.store(found, std::sync::atomic::Ordering::Relaxed);
            found
        };
        let sui_path = std::path::PathBuf::from(format!("/proc/{}", pid));
        let cur_nice = std::fs::read_to_string(sui_path.join("stat"))
            .ok()
            .and_then(|s| Self::parse_proc_stat_nice(&s))
            .unwrap_or(0);
        let (cur_cpuctl, _) = Self::read_pid_cgroups(&sui_path);
        let in_bg_cpuctl = matches!(
            cur_cpuctl.as_deref(),
            Some("/system-background") | Some("/background")
        );
        if cur_nice > -10 || in_bg_cpuctl {
            Self::apply_systemui_priorities(false);
        }
    }

    pub(crate) fn should_sync_vendor_latch_unsignaled(vendor_val: &str, current_val: &str) -> bool {
        vendor_val.trim() == "1" && current_val.trim() == "0"
    }

    pub(crate) fn should_sync_legacy_latch_unsignaled(
        vendor_val: &str,
        current_val: &str,
        auto_val: &str,
    ) -> bool {
        // Android 14 AutoSingleLayer (`debug.sf.auto_latch_unsignaled=1`) avoids premature Mali
        // fence stalls; never force legacy `debug.sf.latch_unsignaled=1` when auto mode is active.
        auto_val.trim() != "1" && Self::should_sync_vendor_latch_unsignaled(vendor_val, current_val)
    }

    fn sync_vendor_sf_latch_unsignaled() {
        let Ok(out) = std::process::Command::new("sh")
            .args([
                "-c",
                "echo \"$(getprop vendor.debug.sf.latch_unsignaled 2>/dev/null)|$(getprop debug.sf.latch_unsignaled 2>/dev/null)|$(getprop debug.sf.auto_latch_unsignaled 2>/dev/null)\"",
            ])
            .stdin(std::process::Stdio::null())
            .output()
        else {
            return;
        };
        let raw = String::from_utf8_lossy(&out.stdout);
        let mut parts = raw.trim().split('|');
        let vendor_val = parts.next().unwrap_or("");
        let current_val = parts.next().unwrap_or("");
        let auto_val = parts.next().unwrap_or("");
        let need_legacy = Self::should_sync_legacy_latch_unsignaled(vendor_val, current_val, auto_val);
        let need_auto = Self::should_sync_vendor_latch_unsignaled(vendor_val, auto_val);
        if need_legacy {
            let _ = std::process::Command::new("/system/bin/setprop")
                .args(["debug.sf.latch_unsignaled", "1"])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
            Logger::info(ui(
                "[SF-SYNC] Menyelaraskan debug.sf.latch_unsignaled=1 sesuai kalibrasi vendor.",
                "[SF-SYNC] Synchronized debug.sf.latch_unsignaled=1 to match vendor calibration.",
            ));
        }
        if need_auto {
            let _ = std::process::Command::new("/system/bin/setprop")
                .args(["debug.sf.auto_latch_unsignaled", "1"])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
            Logger::info(ui(
                "[SF-SYNC] Menyelaraskan debug.sf.auto_latch_unsignaled=1 sesuai kalibrasi vendor.",
                "[SF-SYNC] Synchronized debug.sf.auto_latch_unsignaled=1 to match vendor calibration.",
            ));
        }
    }

    /// Relaxes SystemUI priorities to normal (`nice=0`, keeping OOM `-1000`) while gaming so
    /// incoming notification shade redraws never preempt active game render threads on Big cores.
    pub fn relax_systemui_for_game() {
        Self::apply_systemui_priorities(true);
    }

    fn read_uptime_secs() -> Option<f64> {
        std::fs::read_to_string("/proc/uptime")
            .ok()?
            .split_whitespace()
            .next()?
            .parse::<f64>()
            .ok()
    }

    /// Parses Linux `/proc/<pid>/stat` field 19 (`nice`, 0-based index 16 after the closing `)`)
    /// safely even when `comm` contains spaces or nested parentheses.
    pub(crate) fn parse_proc_stat_nice(stat_content: &str) -> Option<i32> {
        let close_paren = stat_content.rfind(')')?;
        let tail = stat_content.get(close_paren + 1..)?;
        tail.split_whitespace().nth(16)?.parse::<i32>().ok()
    }

    /// Returns true if a process is critical infrastructure, audio/BT, launcher, IME, or active foreground app.
    pub(crate) fn is_bg_sanitizer_exempt(cmdline_lower: &str, active_fg_pkg: Option<&str>) -> bool {
        let trimmed = cmdline_lower.trim();
        if trimmed.is_empty() {
            return true;
        }
        if let Some(fg) = active_fg_pkg {
            let fg_low = fg.trim().to_ascii_lowercase();
            if !fg_low.is_empty() && trimmed.contains(&fg_low) {
                return true;
            }
        }
        const EXEMPT_TOKENS: &[&str] = &[
            "lynxd",
            "com.noir.lynx",
            "system_server",
            "surfaceflinger",
            "systemui",
            "audioserver",
            "bluetooth",
            "sysbta",
            "media.",
            "mediaserver",
            "mediaextractor",
            "inputmethod",
            "latinime",
            "gboard",
            "launcher",
            "nexuslauncher",
            "trebuchet",
            "quickstep",
            "miui.home",
            "webview",
            "com.google.android.gms.persistent",
            "com.google.android.gsf",
            "com.android.phone",
            "com.android.telecom",
            "com.android.bluetooth",
            "com.whatsapp",
            "org.telegram",
            "org.thoughtcrime.securesms",
            "jp.naver.line",
            "com.shopee",
        ];
        EXEMPT_TOKENS.iter().any(|tok| trimmed.contains(tok))
    }

    /// Evaluates whether a background process inside `cpuset:/background` should have its nice value
    /// normalized, moved out of root `2:cpu:/` into `/dev/cpuctl/background`, or I/O lowered to BE/7.
    /// High-RAM UFS targets `oom_adj >= 700` (cached); Low-RAM/eMMC also covers `oom_adj >= 500` services.
    #[cfg(test)]
    pub(crate) fn evaluate_bg_quarantine(
        oom_adj: i32,
        cgroup_content: &str,
        nice: i32,
        cmdline: &str,
        active_fg_pkg: Option<&str>,
        boot_window: bool,
    ) -> (Option<i32>, bool, bool) {
        Self::evaluate_bg_quarantine_for_tier(
            oom_adj,
            cgroup_content,
            nice,
            cmdline,
            active_fg_pkg,
            boot_window,
            false,
        )
    }

    #[cfg(test)]
    pub(crate) fn evaluate_bg_quarantine_for_tier(
        oom_adj: i32,
        cgroup_content: &str,
        nice: i32,
        cmdline: &str,
        active_fg_pkg: Option<&str>,
        boot_window: bool,
        is_low_end_or_emmc: bool,
    ) -> (Option<i32>, bool, bool) {
        Self::evaluate_bg_quarantine_ex(
            oom_adj,
            cgroup_content,
            nice,
            cmdline,
            active_fg_pkg,
            boot_window,
            is_low_end_or_emmc,
            false,
        )
    }

    /// Evaluates background process quarantine across both AOSP `cpuset:/background` and GSI ROMs
    /// that keep cached (`oom >= 700`) or game-background / sandboxed renderer (`oom >= 500`) apps in `cpuset:/foreground`.
    #[allow(clippy::too_many_arguments)]
    pub(crate) fn evaluate_bg_quarantine_ex(
        oom_adj: i32,
        cgroup_content: &str,
        nice: i32,
        cmdline: &str,
        active_fg_pkg: Option<&str>,
        boot_window: bool,
        is_low_end_or_emmc: bool,
        in_game: bool,
    ) -> (Option<i32>, bool, bool) {
        let lower_cmd = cmdline.replace('\0', " ").to_ascii_lowercase();
        let is_sandboxed_renderer =
            lower_cmd.contains(":sandboxed_process") || lower_cmd.contains("webview_service");
        let min_oom = if is_low_end_or_emmc || in_game || is_sandboxed_renderer {
            500
        } else {
            700
        };
        if oom_adj < min_oom {
            return (None, false, false);
        }
        let mut in_bg_cpuset = false;
        let mut in_root_cpu_cg = false;
        let mut in_bg_cpu_cg = false;
        for line in cgroup_content.lines() {
            let mut parts = line.splitn(3, ':');
            let _id = parts.next();
            let subs = parts.next().unwrap_or("");
            let path = parts.next().unwrap_or("").trim();
            if subs.split(',').any(|s| s == "cpuset") && path.contains("/background") {
                in_bg_cpuset = true;
            }
            if subs.split(',').any(|s| s == "cpu") {
                if path == "/" {
                    in_root_cpu_cg = true;
                }
                if path.contains("/background") {
                    in_bg_cpu_cg = true;
                }
            }
        }
        let bg_eligible =
            in_bg_cpuset || oom_adj >= 700 || ((in_game || is_sandboxed_renderer) && oom_adj >= 500);
        if !bg_eligible {
            return (None, false, false);
        }
        if Self::is_bg_sanitizer_exempt(&lower_cmd, active_fg_pkg) {
            return (None, false, false);
        }

        let target_nice = if boot_window || in_game { 10 } else { 5 };
        // Sandboxed browser renderers run main process at nice=0 while child threads (`CrRendererMain`) run at nice=-4,
        // so return Some(target_nice) when nice < 5 so task/* thread walker normalizes any boosted child threads too.
        let nice_override = if nice < 0
            || ((boot_window || in_game) && nice < 5)
            || (is_sandboxed_renderer && nice < target_nice)
        {
            Some(target_nice)
        } else {
            None
        };
        let move_cpuctl = if in_game || is_sandboxed_renderer {
            !in_bg_cpu_cg
        } else {
            in_root_cpu_cg
        };
        let needs_ioprio = boot_window || nice < 0 || ((in_game || is_sandboxed_renderer) && nice < 5);
        (nice_override, move_cpuctl, needs_ioprio)
    }

    #[inline]
    fn set_be_normal_ioprio(who_id: i64) {
        #[cfg(all(target_os = "android", target_arch = "aarch64"))]
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, who_id, IOPRIO_BE_NORMAL);
        }
        #[cfg(not(all(target_os = "android", target_arch = "aarch64")))]
        let _ = (who_id, IOPRIO_WHO_PROCESS, IOPRIO_BE_NORMAL);
    }

    #[inline]
    fn set_be_lowest_ioprio(who_id: i64) {
        #[cfg(all(target_os = "android", target_arch = "aarch64"))]
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, who_id, IOPRIO_BE_LOWEST);
        }
        #[cfg(not(all(target_os = "android", target_arch = "aarch64")))]
        let _ = (who_id, IOPRIO_WHO_PROCESS, IOPRIO_BE_LOWEST);
    }

    /// Quarantines cached `BOOT_COMPLETED` / background apps (`oom_score_adj >= 700`, `cpuset:/background`)
    /// that escaped into `NI < 0` or root `cpu:/` cgroup, preventing starvation of SystemUI & SurfaceFlinger.
    pub fn sanitize_background_priorities(
        boot_window: bool,
        active_fg_pkg: Option<&str>,
    ) -> (usize, usize) {
        Self::sanitize_background_priorities_ex(boot_window, active_fg_pkg, false)
    }

    pub fn sanitize_background_priorities_ex(
        boot_window: bool,
        active_fg_pkg: Option<&str>,
        in_game: bool,
    ) -> (usize, usize) {
        #[cfg_attr(not(unix), allow(unused_mut))]
        let mut reniced_count = 0usize;
        let mut cgroup_moved_count = 0usize;
        let cpuctl_bg_procs = std::path::Path::new("/dev/cpuctl/background/cgroup.procs");
        let cpuctl_bg_exists = cpuctl_bg_procs.exists();

        let tier = crate::hardware::DeviceTier::cached_live();
        let low_tier = tier.is_low_end_ram || tier.is_emmc_primary;

        let Ok(entries) = std::fs::read_dir("/proc") else {
            return (0, 0);
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid_str) = path.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            let Ok(pid) = pid_str.parse::<u32>() else {
                continue;
            };
            if pid <= 1000 {
                continue;
            }

            let Ok(oom_raw) = std::fs::read_to_string(path.join("oom_score_adj")) else {
                continue;
            };
            let Ok(oom_adj) = oom_raw.trim().parse::<i32>() else {
                continue;
            };
            if oom_adj < 500 {
                continue;
            }

            let Ok(cgroup_raw) = std::fs::read_to_string(path.join("cgroup")) else {
                continue;
            };
            let Ok(cmdline_raw) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            let Ok(stat_raw) = std::fs::read_to_string(path.join("stat")) else {
                continue;
            };
            let nice = Self::parse_proc_stat_nice(&stat_raw).unwrap_or(0);

            let (nice_target, move_cpuctl, demote_io) = Self::evaluate_bg_quarantine_ex(
                oom_adj,
                &cgroup_raw,
                nice,
                &cmdline_raw,
                active_fg_pkg,
                boot_window,
                low_tier,
                in_game,
            );
            if nice_target.is_none() && !move_cpuctl && !demote_io {
                continue;
            }

            #[cfg_attr(not(unix), allow(unused_variables))]
            if let Some(target_prio) = nice_target {
                #[cfg(unix)]
                unsafe {
                    if setpriority(0, pid, target_prio) == 0 {
                        reniced_count += 1;
                    }
                }
                if demote_io {
                    Self::set_be_lowest_ioprio(pid as i64);
                }
                if let Ok(tids) = std::fs::read_dir(path.join("task")) {
                    for t_entry in tids.flatten() {
                        let t_path = t_entry.path();
                        let Some(tid_str) = t_path.file_name().and_then(|n| n.to_str()) else {
                            continue;
                        };
                        let Ok(tid) = tid_str.parse::<u32>() else {
                            continue;
                        };
                        let t_nice = std::fs::read_to_string(t_path.join("stat"))
                            .ok()
                            .and_then(|s| Self::parse_proc_stat_nice(&s))
                            .unwrap_or(0);
                        if t_nice < 0 || ((boot_window || in_game) && t_nice < 5) {
                            #[cfg(unix)]
                            unsafe {
                                if setpriority(0, tid, target_prio) == 0 && tid != pid {
                                    reniced_count += 1;
                                }
                            }
                            if demote_io {
                                Self::set_be_lowest_ioprio(tid as i64);
                            }
                        }
                    }
                }
            } else if demote_io {
                Self::set_be_lowest_ioprio(pid as i64);
            }

            if move_cpuctl && cpuctl_bg_exists && std::fs::write(cpuctl_bg_procs, format!("{}\n", pid)).is_ok() {
                cgroup_moved_count += 1;
            }
        }
        (reniced_count, cgroup_moved_count)
    }

    /// Identifies heavy background install/dex2oat/Play Store daemons that compete with active
    /// game worker threads on Little cores and I/O queues during gameplay.
    pub(crate) fn is_heavy_bg_compile_or_store_helper(
        cmdline: &str,
        active_fg_pkg: Option<&str>,
    ) -> bool {
        let proc_name = cmdline.split('\0').next().unwrap_or("").trim();
        if proc_name.is_empty() {
            return false;
        }
        if let Some(fg) = active_fg_pkg {
            let fg_trim = fg.trim();
            if !fg_trim.is_empty()
                && (proc_name == fg_trim || proc_name.starts_with(&format!("{}:", fg_trim)))
            {
                return false;
            }
        }
        let base = proc_name.rsplit('/').next().unwrap_or(proc_name);
        if matches!(
            base,
            "installd"
                | "dex2oat"
                | "dex2oat64"
                | "dex2oat32"
                | "artd"
                | "profman"
                | "odrefresh"
                | "otapreopt"
                | "bg_dexopt"
        ) {
            return true;
        }
        proc_name == "com.android.vending" || proc_name.starts_with("com.android.vending:")
    }

    /// Returns true only when a throttled background process still needs renice/ioprio/cgroup work,
    /// avoiding redundant `/proc/<pid>/task/*` walks when already pinned cleanly.
    pub(crate) fn should_apply_game_throttle_proc_tree(
        cur_cpuctl: Option<&str>,
        cur_cpuset: Option<&str>,
        target_cpuctl: &str,
        target_cpuset: &str,
        cur_main_nice: Option<i32>,
        target_nice: i32,
    ) -> bool {
        let cpuctl_ok = cur_cpuctl == Some(target_cpuctl);
        let cpuset_ok = cur_cpuset == Some(target_cpuset);
        let nice_ok = cur_main_nice.map(|n| n >= target_nice).unwrap_or(false);
        !(cpuctl_ok && cpuset_ok && nice_ok)
    }

    /// Identifies noisy Google/system helper daemons that spike CPU/IO in root `cpuset:/foreground`
    /// while a game is active, while strictly protecting critical Android OS servers and foreground apps.
    pub(crate) fn is_noisy_game_helper(cmdline: &str, active_fg_pkg: Option<&str>) -> bool {
        let proc_name = cmdline.split('\0').next().unwrap_or("").trim();
        if proc_name.is_empty() {
            return false;
        }
        if let Some(fg) = active_fg_pkg {
            if !fg.is_empty() && (proc_name == fg || proc_name.starts_with(&format!("{}:", fg))) {
                return false;
            }
        }
        if matches!(
            proc_name,
            "system_server" | "com.android.systemui" | "audioserver" | "surfaceflinger"
        ) || proc_name == "com.google.android.gms.persistent"
        {
            return false;
        }
        const NOISY_HELPERS: &[&str] = &[
            "com.google.android.gms",
            "com.android.providers.media.module",
            "com.google.android.as",
            "com.google.android.ext.services",
        ];
        NOISY_HELPERS.iter().any(|prefix| {
            proc_name == *prefix
                || proc_name.starts_with(&format!("{}:", prefix))
                || proc_name.starts_with(&format!("{}.", prefix))
        })
    }

    /// Returns true if a process is core OS/rendering/audio/input/mount/overlay/voice-music
    /// infrastructure that must remain unthrottled during active gameplay (unlike social/shopping
    /// push apps which are soft-quarantined instead of killed so notifications arrive without stutter).
    pub(crate) fn is_game_quarantine_exempt(cmdline_lower: &str, active_fg_pkg: Option<&str>) -> bool {
        let trimmed = cmdline_lower.trim();
        if trimmed.is_empty() {
            return true;
        }
        if let Some(fg) = active_fg_pkg {
            let fg_low = fg.trim().to_ascii_lowercase();
            if !fg_low.is_empty() && trimmed.contains(&fg_low) {
                return true;
            }
        }
        const GAME_EXEMPT_TOKENS: &[&str] = &[
            "lynxd",
            "com.noir.lynx",
            "app.mountx",
            "system_server",
            "surfaceflinger",
            "systemui",
            "audioserver",
            "bluetooth",
            "sysbta",
            "media.",
            "mediaserver",
            "mediaextractor",
            "inputmethod",
            "latinime",
            "gboard",
            "webview",
            "com.google.android.gms.persistent",
            "com.android.phone",
            "com.android.telecom",
            "com.android.bluetooth",
            "android.hardware.",
            "vendor.",
            "launcher",
            "nexuslauncher",
            "trebuchet",
            "quickstep",
            "miui.home",
            "com.discord",
            "com.spotify",
            "youtube.music",
            "com.apple.android.music",
            "dirac",
            "dolby",
            "jamesdsp",
            "viper",
        ];
        GAME_EXEMPT_TOKENS.iter().any(|tok| trimmed.contains(tok))
    }

    /// Identifies user-space background/push/broadcast apps (`oom_adj >= 0`, including transient
    /// `broadcast=0` & `started-services=200..250` wakes) during active gameplay so they stay alive
    /// for real-time notifications while confined to background CPU/cpuset/I/O limits.
    pub(crate) fn is_game_bg_wake_app(
        oom_adj: i32,
        cmdline: &str,
        active_fg_pkg: Option<&str>,
    ) -> bool {
        if oom_adj < 0
            || Self::is_heavy_bg_compile_or_store_helper(cmdline, active_fg_pkg)
            || Self::is_noisy_game_helper(cmdline, active_fg_pkg)
        {
            return false;
        }
        let proc_name = cmdline.split('\0').next().unwrap_or("").trim();
        if proc_name.is_empty() || !proc_name.contains('.') {
            return false;
        }
        let lower = cmdline.replace('\0', " ").to_ascii_lowercase();
        !Self::is_game_quarantine_exempt(&lower, active_fg_pkg)
    }

    fn read_pid_cgroups(proc_path: &std::path::Path) -> (Option<String>, Option<String>) {
        let Ok(cgroup_raw) = std::fs::read_to_string(proc_path.join("cgroup")) else {
            return (None, None);
        };
        let mut cpuctl = None;
        let mut cpuset = None;
        for line in cgroup_raw.lines() {
            let mut parts = line.splitn(3, ':');
            let _id = parts.next();
            let subs = parts.next().unwrap_or("");
            let path = parts.next().unwrap_or("").trim();
            if cpuctl.is_none() && subs.split(',').any(|s| s == "cpu") {
                cpuctl = Some(path.to_string());
            }
            if cpuset.is_none() && subs.split(',').any(|s| s == "cpuset") {
                cpuset = Some(path.to_string());
            }
        }
        (cpuctl, cpuset)
    }

    fn set_proc_tree_nice_and_ioprio(pid: u32, target_nice: i32, lowest_io: bool) {
        #[cfg(unix)]
        unsafe {
            let _ = setpriority(0, pid, target_nice);
        }
        if lowest_io {
            Self::set_be_lowest_ioprio(pid as i64);
        } else {
            Self::set_be_normal_ioprio(pid as i64);
        }
        let task_dir = std::path::PathBuf::from(format!("/proc/{}/task", pid));
        if let Ok(tids) = std::fs::read_dir(task_dir) {
            for t_entry in tids.flatten() {
                let t_path = t_entry.path();
                let Some(tid_str) = t_path.file_name().and_then(|n| n.to_str()) else {
                    continue;
                };
                let Ok(tid) = tid_str.parse::<u32>() else {
                    continue;
                };
                if lowest_io {
                    let cur_nice = std::fs::read_to_string(t_path.join("stat"))
                        .ok()
                        .and_then(|s| Self::parse_proc_stat_nice(&s))
                        .unwrap_or(0);
                    if cur_nice < target_nice {
                        #[cfg(unix)]
                        unsafe {
                            let _ = setpriority(0, tid, target_nice);
                        }
                        Self::set_be_lowest_ioprio(tid as i64);
                    }
                } else {
                    #[cfg(unix)]
                    unsafe {
                        let _ = setpriority(0, tid, target_nice);
                    }
                    Self::set_be_normal_ioprio(tid as i64);
                }
            }
        }
    }

    /// Soft-throttles noisy helpers + `SystemUI` into `/dev/cpuctl/system-background` and
    /// woken push/notification/user apps into `/dev/cpuctl/background` + `/dev/cpuset/background`
    /// while recording original cgroups/cpusets so game exit restores `nice`, `ioprio`, and cgroups cleanly.
    pub fn throttle_noisy_helpers_for_game(active_fg_pkg: Option<&str>, engage: bool) -> usize {
        let sysbg_cg = std::path::Path::new("/dev/cpuctl/system-background/cgroup.procs");
        let bg_cg = std::path::Path::new("/dev/cpuctl/background/cgroup.procs");
        let fg_cg = std::path::Path::new("/dev/cpuctl/foreground/cgroup.procs");
        let root_cg = std::path::Path::new("/dev/cpuctl/cgroup.procs");
        let sysbg_cpuset = std::path::Path::new("/dev/cpuset/system-background/cgroup.procs");
        let bg_cpuset = std::path::Path::new("/dev/cpuset/background/cgroup.procs");
        let fg_cpuset = std::path::Path::new("/dev/cpuset/foreground/cgroup.procs");
        let orig_map = ORIG_THROTTLED_CGROUP.get_or_init(|| Mutex::new(HashMap::new()));
        let mut adjusted = 0usize;

        if !engage {
            if let Ok(mut guard) = orig_map.lock() {
                for (pid, orig_state) in guard.drain() {
                    if !std::path::Path::new(&format!("/proc/{}", pid)).exists() {
                        continue;
                    }
                    if !orig_state.is_systemui {
                        Self::set_proc_tree_nice_and_ioprio(pid, 0, false);
                    }
                    let trimmed = orig_state.cpuctl.trim_start_matches('/');
                    let candidate = if trimmed.is_empty() {
                        root_cg.to_path_buf()
                    } else {
                        std::path::PathBuf::from(format!("/dev/cpuctl/{}/cgroup.procs", trimmed))
                    };
                    if candidate.exists() {
                        let _ = std::fs::write(&candidate, format!("{}\n", pid));
                    } else if fg_cg.exists() {
                        let _ = std::fs::write(fg_cg, format!("{}\n", pid));
                    } else if root_cg.exists() {
                        let _ = std::fs::write(root_cg, format!("{}\n", pid));
                    }
                    if let Some(orig_cs) = orig_state.cpuset {
                        let cs_trimmed = orig_cs.trim_start_matches('/');
                        let cs_candidate = if cs_trimmed.is_empty() {
                            std::path::PathBuf::from("/dev/cpuset/cgroup.procs")
                        } else {
                            std::path::PathBuf::from(format!("/dev/cpuset/{}/cgroup.procs", cs_trimmed))
                        };
                        if cs_candidate.exists() {
                            let _ = std::fs::write(&cs_candidate, format!("{}\n", pid));
                        } else if fg_cpuset.exists() {
                            let _ = std::fs::write(fg_cpuset, format!("{}\n", pid));
                        }
                    }
                    adjusted += 1;
                }
            }
            return adjusted;
        }

        let Ok(entries) = std::fs::read_dir("/proc") else {
            return 0;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid_str) = path.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            let Ok(pid) = pid_str.parse::<u32>() else {
                continue;
            };
            if pid <= 1000 {
                continue;
            }
            let Ok(cmdline) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            let is_heavy_compile_store =
                Self::is_heavy_bg_compile_or_store_helper(&cmdline, active_fg_pkg);
            let is_helper =
                !is_heavy_compile_store && Self::is_noisy_game_helper(&cmdline, active_fg_pkg);
            let is_wake_app = if !is_heavy_compile_store && !is_helper {
                let oom_adj = std::fs::read_to_string(path.join("oom_score_adj"))
                    .ok()
                    .and_then(|s| s.trim().parse::<i32>().ok())
                    .unwrap_or(0);
                Self::is_game_bg_wake_app(oom_adj, &cmdline, active_fg_pkg)
            } else {
                false
            };
            if !is_heavy_compile_store && !is_helper && !is_wake_app {
                continue;
            }
            let (cur_cpuctl, cur_cpuset) = Self::read_pid_cgroups(&path);
            let target_cpuctl_name = if is_helper {
                "/system-background"
            } else {
                "/background"
            };
            let target_cpuset_name = if is_helper {
                "/system-background"
            } else {
                "/background"
            };
            let target_nice = if is_heavy_compile_store { 15 } else { 10 };
            let cur_main_nice = std::fs::read_to_string(path.join("stat"))
                .ok()
                .and_then(|s| Self::parse_proc_stat_nice(&s));
            if !Self::should_apply_game_throttle_proc_tree(
                cur_cpuctl.as_deref(),
                cur_cpuset.as_deref(),
                target_cpuctl_name,
                target_cpuset_name,
                cur_main_nice,
                target_nice,
            ) {
                continue;
            }
            if let Some(orig_grp) = cur_cpuctl.clone() {
                if let Ok(mut guard) = orig_map.lock() {
                    guard.entry(pid).or_insert(OrigThrottledState {
                        cpuctl: orig_grp,
                        cpuset: cur_cpuset.clone(),
                        is_systemui: false,
                    });
                }
            }
            Self::set_proc_tree_nice_and_ioprio(pid, target_nice, true);
            if cur_cpuctl.as_deref() != Some(target_cpuctl_name) {
                let target = if is_helper { sysbg_cg } else { bg_cg };
                if target.exists() {
                    let _ = std::fs::write(target, format!("{}\n", pid));
                }
            }
            if cur_cpuset.as_deref() != Some(target_cpuset_name) {
                let cs_target = if is_helper { sysbg_cpuset } else { bg_cpuset };
                if cs_target.exists() {
                    let _ = std::fs::write(cs_target, format!("{}\n", pid));
                }
            }
            adjusted += 1;
        }

        if let Some(sui_pid) = crate::subsystems::GameController::find_pid_for_package("com.android.systemui") {
            let sui_path = std::path::PathBuf::from(format!("/proc/{}", sui_pid));
            let (cur_cpuctl, _) = Self::read_pid_cgroups(&sui_path);
            if let Some(orig_grp) = cur_cpuctl.clone() {
                if let Ok(mut guard) = orig_map.lock() {
                    guard.entry(sui_pid).or_insert(OrigThrottledState {
                        cpuctl: orig_grp,
                        cpuset: None,
                        is_systemui: true,
                    });
                }
            }
            if cur_cpuctl.as_deref() != Some("/system-background") && sysbg_cg.exists() {
                let _ = std::fs::write(sysbg_cg, format!("{}\n", sui_pid));
                adjusted += 1;
            }
        }
        adjusted
    }

    /// Universal predicate deciding whether a process currently placed in `cpu:/top-app`
    /// is a leaked non-game background process that should yield `top-app` uclamp bandwidth
    /// to the active game while staying responsive in `cpu:/foreground`.
    pub(crate) fn should_demote_from_top_app_cpuctl(
        pid: u32,
        active_game_pid: Option<u32>,
        cmdline: &str,
        active_game_pkg: Option<&str>,
    ) -> bool {
        if pid <= 100 || Some(pid) == active_game_pid {
            return false;
        }
        let base_pkg = cmdline.split('\0').next().unwrap_or("").trim();
        if base_pkg.is_empty() {
            return false;
        }
        let lower = base_pkg.to_ascii_lowercase();
        if let Some(game_pkg) = active_game_pkg {
            let g_low = game_pkg.trim().to_ascii_lowercase();
            if !g_low.is_empty()
                && (lower == g_low || lower.starts_with(&format!("{}:", g_low)))
            {
                return false;
            }
        }
        const EXEMPT_INFRA: &[&str] = &[
            "surfaceflinger",
            "composer",
            "hwcomposer",
            "audioserver",
            "audio.service",
            "audio-hal",
            "android.hardware.audio",
            "android.hardware.graphics",
            "media.codec",
            "media.swcodec",
            "cameraserver",
            "system_server",
            "inputmethod",
            "keyboard",
            "com.noir.lynx",
        ];
        if EXEMPT_INFRA.iter().any(|tok| lower.contains(tok)) {
            return false;
        }
        true
    }

    /// Demotes leaked non-game processes out of `cpuctl/top-app` (cgroup v1 & v2) into `foreground`
    /// without scanning `/proc` (reads only `top-app/cgroup.procs`). Original cgroup is saved in
    /// `ORIG_THROTTLED_CGROUP` with `is_systemui=true` so game exit restores `/top-app` cleanly.
    fn sweep_stale_top_app_cpuctl_for_game(
        active_fg_pkg: Option<&str>,
        active_game_pid: Option<u32>,
    ) -> usize {
        let orig_map = ORIG_THROTTLED_CGROUP.get_or_init(|| Mutex::new(HashMap::new()));
        let mut demoted = 0usize;
        for (top_path, fg_path) in [
            (
                std::path::Path::new("/dev/cpuctl/top-app/cgroup.procs"),
                std::path::Path::new("/dev/cpuctl/foreground/cgroup.procs"),
            ),
            (
                std::path::Path::new("/sys/fs/cgroup/top-app/cgroup.procs"),
                std::path::Path::new("/sys/fs/cgroup/foreground/cgroup.procs"),
            ),
        ] {
            if !top_path.exists() || !fg_path.exists() {
                continue;
            }
            let Ok(content) = std::fs::read_to_string(top_path) else {
                continue;
            };
            for line in content.lines() {
                let Ok(pid) = line.trim().parse::<u32>() else {
                    continue;
                };
                if pid <= 100 || Some(pid) == active_game_pid {
                    continue;
                }
                let Ok(cmd_bytes) = std::fs::read(format!("/proc/{}/cmdline", pid)) else {
                    continue;
                };
                let cmdline = String::from_utf8_lossy(&cmd_bytes);
                if !Self::should_demote_from_top_app_cpuctl(
                    pid,
                    active_game_pid,
                    &cmdline,
                    active_fg_pkg,
                ) {
                    continue;
                }
                if let Ok(mut guard) = orig_map.lock() {
                    guard.entry(pid).or_insert(OrigThrottledState {
                        cpuctl: "/top-app".to_string(),
                        cpuset: None,
                        is_systemui: true,
                    });
                }
                if std::fs::write(fg_path, format!("{}\n", pid)).is_ok() {
                    demoted += 1;
                }
            }
        }
        demoted
    }

    /// Elevates the active Home Launcher (`nexuslauncher`/`launcher3`/`XOSLauncher`/etc.) and its RenderThread
    /// in a single `/proc` pass so home gestures stay smooth during post-boot storms.
    pub fn shield_launcher() {
        const LAUNCHER_MARKERS: &[&str] = &[
            "com.google.android.apps.nexuslauncher",
            "com.android.launcher3",
            "com.transsion.xoslauncher",
            "com.miui.home",
            "com.sec.android.app.launcher",
            "com.oppo.launcher",
            "com.bbk.launcher2",
        ];
        let Ok(entries) = std::fs::read_dir("/proc") else {
            return;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid_str) = path.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            let Ok(pid) = pid_str.parse::<u32>() else {
                continue;
            };
            if pid <= 1000 {
                continue;
            }
            let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            let clean = cmd.replace('\0', " ").trim().to_ascii_lowercase();
            let base_proc = clean.split_whitespace().next().unwrap_or("");
            if !LAUNCHER_MARKERS.iter().any(|&m| base_proc == m) {
                continue;
            }
            #[cfg(unix)]
            unsafe {
                setpriority(0, pid, -4);
            }
            if let Ok(tids) = std::fs::read_dir(path.join("task")) {
                for t_entry in tids.flatten() {
                    let t_path = t_entry.path();
                    if let Ok(comm) = std::fs::read_to_string(t_path.join("comm")) {
                        if comm.trim() == "RenderThread" {
                            #[cfg_attr(not(unix), allow(unused_variables))]
                            if let Some(tid) = t_path
                                .file_name()
                                .and_then(|n| n.to_str())
                                .and_then(|s| s.parse::<u32>().ok())
                            {
                                #[cfg(unix)]
                                unsafe {
                                    setpriority(0, tid, -10);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pub(crate) fn is_bt_hal_cmdline(clean_cmdline: &str) -> bool {
        let lower = clean_cmdline.trim().to_ascii_lowercase();
        if lower.is_empty() || lower.contains("com.android.bluetooth") {
            return false;
        }
        lower.contains("android.hardware.bluetooth.audio-service-system")
            || lower.contains("android.hardware.bluetooth")
            || lower.contains("bluetooth@1.0-service")
            || lower.contains("bluetooth@1.1-service")
            || lower.contains("bluetooth-service")
    }

    pub(crate) fn is_bt_critical_audio_thread(comm: &str) -> bool {
        let lower = comm.trim().to_ascii_lowercase();
        lower.starts_with("bt_a2dp_")
            || lower == "bt_main_thread"
            || lower == "bt_stack_manage"
            || lower.starts_with("bt_audio_")
            || lower.starts_with("btif_a2dp")
            || lower == "audioporteventh"
            || lower.starts_with("media_worker")
    }

    pub(crate) fn should_clamp_ble_scan_duty(window_ms: Option<u32>, interval_ms: Option<u32>) -> bool {
        window_ms.map(|w| w > 40 || w < 35).unwrap_or(false)
            || interval_ms.map(|i| i < 2400 || i > 2560).unwrap_or(false)
    }

    pub(crate) fn parse_bt_irq_ids_from_interrupts(interrupts_content: &str) -> Vec<u32> {
        let mut irqs = Vec::new();
        for line in interrupts_content.lines() {
            let trimmed = line.trim_start();
            let Some(first) = trimmed.split_whitespace().next() else {
                continue;
            };
            let Ok(irq_num) = first.trim_end_matches(':').parse::<u32>() else {
                continue;
            };
            let lower = trimmed.to_ascii_lowercase();
            if lower.contains("btif tx dma")
                || lower.contains("btif rx dma")
                || lower.contains("btif_wakeup_irq")
                || lower.contains("btcvsd")
            {
                irqs.push(irq_num);
            }
        }
        irqs
    }

    /// Shields Bluetooth HALs (`sysbta` & vendor BT HAL), pins BTIF DMA IRQs to Little CPUs,
    /// and guards against aggressive GMS BLE scan duty-cycles that starve single-antenna A2DP.
    pub fn shield_sysbta() {
        let fg_cpuset = std::path::Path::new("/dev/cpuset/foreground/cgroup.procs");
        let has_fg_cpuset = fg_cpuset.exists();

        if let Ok(entries) = std::fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let path = entry.path();
                let Some(pid_str) = path.file_name().and_then(|n| n.to_str()) else {
                    continue;
                };
                let Ok(pid) = pid_str.parse::<u32>() else {
                    continue;
                };
                if pid <= 500 {
                    continue;
                }
                let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) else {
                    continue;
                };
                let clean = cmd.replace('\0', " ");
                let clean_trimmed = clean.trim();
                let is_bt_hal = Self::is_bt_hal_cmdline(clean_trimmed);
                let is_bt_app = clean_trimmed == "com.android.bluetooth"
                    || clean_trimmed.starts_with("com.android.bluetooth ");
                if !is_bt_hal && !is_bt_app {
                    continue;
                }

                if has_fg_cpuset {
                    if let Ok(cpuset_val) = std::fs::read_to_string(path.join("cpuset")) {
                        let cur_cs = cpuset_val.trim();
                        if cur_cs == "/" || cur_cs == "/background" {
                            let _ = crate::sysfs::SysfsWriter::write(
                                fg_cpuset,
                                pid.to_string(),
                                crate::sysfs::WriteMode::Direct,
                            );
                        }
                    }
                }

                let Ok(tids) = std::fs::read_dir(path.join("task")) else {
                    continue;
                };
                for t_entry in tids.flatten() {
                    let t_path = t_entry.path();
                    #[cfg_attr(not(unix), allow(unused_variables))]
                    if let Some(tid) = t_path
                        .file_name()
                        .and_then(|n| n.to_str())
                        .and_then(|s| s.parse::<u32>().ok())
                    {
                        if is_bt_app {
                            let comm = std::fs::read_to_string(t_path.join("comm")).unwrap_or_default();
                            if !Self::is_bt_critical_audio_thread(&comm) {
                                continue;
                            }
                        }
                        let target_nice = if is_bt_app { -14 } else { -10 };
                        let cur_nice = std::fs::read_to_string(t_path.join("stat"))
                            .ok()
                            .and_then(|s| Self::parse_proc_stat_nice(&s))
                            .unwrap_or(0);
                        if cur_nice > target_nice {
                            #[cfg(unix)]
                            unsafe {
                                setpriority(0, tid, target_nice);
                            }
                        }
                    }
                }
            }
        }

        // Pin BTIF DMA / BTCVSD IRQs off Big/isolated CPUs onto Little cores when asymmetric
        if let Ok(interrupts) = std::fs::read_to_string("/proc/interrupts") {
            let bt_irqs = Self::parse_bt_irq_ids_from_interrupts(&interrupts);
            if !bt_irqs.is_empty() {
                let clusters = crate::subsystems::IrqTopology::probe_clusters();
                if clusters.is_asymmetric && !clusters.little_cpu_range.is_empty() {
                    for irq in bt_irqs {
                        let aff_path = format!("/proc/irq/{}/smp_affinity_list", irq);
                        if std::path::Path::new(&aff_path).exists() {
                            let cur = crate::sysfs::SysfsReader::read_trimmed(&aff_path).unwrap_or_default();
                            if cur != clusters.little_cpu_range {
                                let _ = crate::sysfs::SysfsWriter::write(
                                    &aff_path,
                                    &clusters.little_cpu_range,
                                    crate::sysfs::WriteMode::ForcePermission,
                                );
                            }
                        }
                    }
                }
            }
        }

        // Clamp aggressive Phenotype BLE scan duty cycles every 120s when BT is enabled
        let now_secs = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();
        let last_guard = LAST_BLE_GUARD_TS.load(Ordering::Relaxed);
        if now_secs.saturating_sub(last_guard) >= 120
            && LAST_BLE_GUARD_TS
                .compare_exchange(last_guard, now_secs, Ordering::Relaxed, Ordering::Relaxed)
                .is_ok()
        {
            if let Ok(out) = std::process::Command::new("sh")
                .args([
                    "-c",
                    "echo \"$(settings get global bluetooth_on 2>/dev/null)|$(settings get global ble_scan_balanced_window_ms 2>/dev/null)|$(settings get global ble_scan_balanced_interval_ms 2>/dev/null)|$(settings get global ble_scan_low_power_window_ms 2>/dev/null)|$(settings get global ble_scan_low_power_interval_ms 2>/dev/null)\"",
                ])
                .output()
            {
                let line = String::from_utf8_lossy(&out.stdout).trim().to_string();
                let parts: Vec<&str> = line.split('|').collect();
                if parts.len() == 5 && parts[0].trim() == "1" {
                    let bal_win = parts[1].trim().parse::<u32>().ok();
                    let bal_int = parts[2].trim().parse::<u32>().ok();
                    let lp_win = parts[3].trim().parse::<u32>().ok();
                    let lp_int = parts[4].trim().parse::<u32>().ok();
                    if Self::should_clamp_ble_scan_duty(bal_win, bal_int)
                        || Self::should_clamp_ble_scan_duty(lp_win, lp_int)
                    {
                        let _ = std::process::Command::new("sh")
                            .args([
                                "-c",
                                "settings put global ble_scan_balanced_window_ms 36; settings put global ble_scan_balanced_interval_ms 2500; settings put global ble_scan_low_power_window_ms 36; settings put global ble_scan_low_power_interval_ms 2560",
                            ])
                            .output();
                        Logger::info(ui(
                            "[BT-SHIELD] Duty cycle BLE scan disetel aman ke 36/2500 ms (MT6631-safe) agar A2DP bebas putus-putus.",
                            "[BT-SHIELD] Clamped BLE scan duty cycle to MT6631-safe 36/2500 ms to prevent A2DP dropouts.",
                        ));
                    }
                }
            }
        }
    }

    /// On Low-RAM (<=4.5GB) or eMMC devices during the cold-boot storm, proactively trims dead cached apps
    /// (`oom_score_adj >= 900`) only when MemAvailable falls below 18% of RAM (30s cooldown).
    pub(crate) fn maybe_low_ram_boot_relief(
        tier: &crate::hardware::DeviceTier,
        active_fg_pkg: Option<&str>,
        now: u64,
        last_relief_ts: &mut u64,
    ) -> usize {
        if !(tier.is_low_end_ram || tier.is_emmc_primary) || now.saturating_sub(*last_relief_ts) < 30 {
            return 0;
        }
        let Ok(meminfo) = std::fs::read_to_string("/proc/meminfo") else {
            return 0;
        };
        let mut total_kb = 0u64;
        let mut avail_kb = 0u64;
        for line in meminfo.lines() {
            let mut parts = line.split_whitespace();
            let Some(key) = parts.next() else { continue };
            let val = parts.next().and_then(|s| s.parse::<u64>().ok()).unwrap_or(0);
            match key {
                "MemTotal:" => total_kb = val,
                "MemAvailable:" => avail_kb = val,
                _ => {}
            }
        }
        if total_kb > 0 && avail_kb > 0 && avail_kb.saturating_mul(100) < total_kb.saturating_mul(18) {
            *last_relief_ts = now;
            crate::subsystems::MemoryController::evict_cached_processes_filtered(active_fg_pkg)
        } else {
            0
        }
    }

    pub(crate) fn should_run_daily_mem_relief(
        total_kb: u64,
        avail_kb: u64,
        free_kb: u64,
        psi_mem_some_avg10: Option<f32>,
    ) -> bool {
        total_kb > 0
            && (avail_kb.saturating_mul(100) / total_kb) < 16
            && (free_kb < 140_000 || psi_mem_some_avg10.unwrap_or(0.0) >= 1.5)
    }

    /// Gently relieves daily Balance memory reclaim / compaction pressure (90s cooldown)
    /// by trimming at most 3 dead cached background apps (`oom_score_adj >= 900`) and compacting ZRAM.
    pub(crate) fn maybe_daily_mem_relief(
        active_fg_pkg: Option<&str>,
        now: u64,
        last_ts: &mut u64,
    ) -> usize {
        if now.saturating_sub(*last_ts) < 90 {
            return 0;
        }
        let Ok(meminfo) = std::fs::read_to_string("/proc/meminfo") else {
            return 0;
        };
        let mut total_kb = 0u64;
        let mut avail_kb = 0u64;
        let mut free_kb = 0u64;
        for line in meminfo.lines() {
            let mut parts = line.split_whitespace();
            let Some(key) = parts.next() else { continue };
            let val = parts.next().and_then(|s| s.parse::<u64>().ok()).unwrap_or(0);
            match key {
                "MemTotal:" => total_kb = val,
                "MemAvailable:" => avail_kb = val,
                "MemFree:" => free_kb = val,
                _ => {}
            }
        }
        let psi_some = std::fs::read_to_string("/proc/pressure/memory")
            .ok()
            .and_then(|c| Self::parse_mem_psi_avg10(&c))
            .map(|(some, _)| some);
        if !Self::should_run_daily_mem_relief(total_kb, avail_kb, free_kb, psi_some) {
            return 0;
        }
        *last_ts = now;

        let mut victims: Vec<(i32, i32)> = Vec::new();
        if let Ok(entries) = std::fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let path = entry.path();
                let Some(pid) = path
                    .file_name()
                    .and_then(|n| n.to_str())
                    .and_then(|s| s.parse::<i32>().ok())
                else {
                    continue;
                };
                if pid <= 1000 {
                    continue;
                }
                let oom_adj = std::fs::read_to_string(path.join("oom_score_adj"))
                    .ok()
                    .and_then(|s| s.trim().parse::<i32>().ok())
                    .unwrap_or(0);
                if oom_adj < 900 {
                    continue;
                }
                let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) else {
                    continue;
                };
                let cmd_lower = cmd.replace('\0', " ").to_ascii_lowercase();
                if Self::is_bg_sanitizer_exempt(&cmd_lower, active_fg_pkg) {
                    continue;
                }
                victims.push((oom_adj, pid));
            }
        }
        victims.sort_unstable_by(|a, b| b.0.cmp(&a.0).then_with(|| b.1.cmp(&a.1)));

        let mut trimmed = 0usize;
        for (_, pid) in victims.into_iter().take(3) {
            #[cfg(unix)]
            unsafe {
                if kill(pid, 9) == 0 {
                    trimmed += 1;
                }
            }
        }
        let zram_compact = std::path::Path::new("/sys/block/zram0/compact");
        if zram_compact.exists() {
            let _ = crate::sysfs::SysfsWriter::write(
                zram_compact,
                "1",
                crate::sysfs::WriteMode::Direct,
            );
        }
        let _ = crate::subsystems::zram::ZramController::recompress_cold_and_huge(600);
        trimmed
    }

    /// Sums free contiguous blocks of order >= 4 in the `Normal` zone from `/proc/buddyinfo`.
    pub(crate) fn normal_zone_high_order_blocks(buddyinfo: &str) -> Option<u64> {
        for line in buddyinfo.lines() {
            let tokens: Vec<&str> = line.split_whitespace().collect();
            let Some(pos) = tokens.iter().position(|&t| t == "zone") else {
                continue;
            };
            if tokens.get(pos + 1).copied() != Some("Normal") {
                continue;
            }
            let counts = &tokens[pos + 2..];
            if counts.len() <= 4 {
                return Some(0);
            }
            let high_sum = counts[4..]
                .iter()
                .filter_map(|s| s.parse::<u64>().ok())
                .sum();
            return Some(high_sum);
        }
        None
    }

    /// Performs cooldown-guarded cold-page ZRAM recompression and gentle `Normal` zone
    /// compaction strictly while the screen is off.
    fn maybe_idle_zram_and_buddy_relief() {
        static LAST_IDLE_BUDDY_COMPACT_SECS: AtomicU64 = AtomicU64::new(0);
        let recompressed =
            crate::subsystems::zram::ZramController::recompress_cold_and_huge(600);
        let tier = crate::hardware::DeviceTier::cached_live();
        if tier.is_emmc_primary || tier.is_low_end_ram {
            if recompressed {
                Logger::info("[ZRAM-DUAL] Recompressed idle/huge ZRAM pages with zstd during screen-off.");
            }
            return;
        }
        let now_secs = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_IDLE_BUDDY_COMPACT_SECS.load(Ordering::Relaxed);
        let mut compacted = false;
        if last == 0 || now_secs.saturating_sub(last) >= 1800 {
            if let Ok(buddy) = std::fs::read_to_string("/proc/buddyinfo") {
                if Self::normal_zone_high_order_blocks(&buddy)
                    .map(|n| n < 4)
                    .unwrap_or(false)
                {
                    let compact_node = std::path::Path::new("/proc/sys/vm/compact_memory");
                    if compact_node.exists()
                        && crate::sysfs::SysfsWriter::write(
                            compact_node,
                            "1",
                            crate::sysfs::WriteMode::ForcePermission,
                        )
                        .is_ok()
                    {
                        LAST_IDLE_BUDDY_COMPACT_SECS.store(now_secs, Ordering::Relaxed);
                        compacted = true;
                    }
                }
            }
        }
        if recompressed || compacted {
            Logger::info(format!(
                "[IDLE-MEM] Screen-off relief: zram_recomp={}, buddy_compact={}.",
                recompressed, compacted
            ));
        }
    }

    pub(crate) fn should_evict_heavy_bg_hogs_for_game(
        is_critical: bool,
        tight_mem: bool,
        reclaimed_bg: usize,
        evicted_cached: usize,
    ) -> bool {
        (is_critical || tight_mem) && reclaimed_bg == 0 && evicted_cached == 0
    }

    pub(crate) fn state_capture_interval_secs(
        app_switched: bool,
        stationary_idle: bool,
        extreme_game_steady: bool,
        plugged_now: bool,
    ) -> u64 {
        if app_switched {
            0
        } else if stationary_idle && plugged_now {
            6
        } else if stationary_idle {
            12
        } else if extreme_game_steady {
            6
        } else if plugged_now {
            2
        } else {
            4
        }
    }

    pub(crate) fn parse_sd_reprobe_status(raw: &str) -> Option<SdReprobeStatus> {
        let mut sclk = None;
        let mut mclk = None;
        let mut hs = None;
        let mut cap_hz = None;
        let mut stepdowns = None;

        for tok in raw.split_whitespace() {
            if let Some(v) = tok.strip_prefix("sclk=") {
                sclk = v.parse::<u64>().ok();
            } else if let Some(v) = tok.strip_prefix("mclk=") {
                mclk = v.parse::<u64>().ok();
            } else if let Some(v) = tok.strip_prefix("hs=") {
                hs = v.parse::<u8>().ok().map(|b| b != 0);
            } else if let Some(v) = tok.strip_prefix("cap_hz=") {
                cap_hz = v.parse::<u64>().ok();
            } else if let Some(v) = tok.strip_prefix("stepdowns=") {
                stepdowns = v.parse::<u32>().ok();
            }
        }

        Some(SdReprobeStatus {
            sclk: sclk?,
            mclk: mclk?,
            hs: hs?,
            cap_hz: cap_hz.unwrap_or(0),
            stepdowns: stepdowns.unwrap_or(0),
        })
    }

    pub(crate) fn decide_sd_recovery_target(
        status: &SdReprobeStatus,
        temp_c: f32,
        plugged: bool,
        game_active: bool,
        attempts: u8,
        now_secs: u64,
        last_attempt_secs: u64,
    ) -> Option<&'static str> {
        // Never trigger a MicroSD POR reset during active gameplay or above a kernel-proven <=25MHz cap.
        if game_active {
            return None;
        }
        if status.cap_hz > 0 && status.cap_hz <= 25_000_000 {
            return None;
        }
        if status.hs || status.sclk > 25_000_000 {
            return None;
        }
        if attempts >= 2 {
            return None;
        }
        if last_attempt_secs > 0 && now_secs.saturating_sub(last_attempt_secs) < 900 {
            return None;
        }
        let preferred = if attempts == 0 && (status.cap_hz == 0 || status.cap_hz >= 48_000_000) {
            "48"
        } else if status.cap_hz == 0 || status.cap_hz >= 39_000_000 {
            "39"
        } else {
            return None;
        };
        if plugged {
            if temp_c >= 36.5 {
                return None;
            }
            return Some(preferred);
        }
        if temp_c < 38.5 {
            return Some(preferred);
        }
        // Warm unplugged tier after chronic stepdowns (>=5): fall directly to conservative 39 MHz SD_HS
        if status.stepdowns >= 5
            && temp_c < 41.0
            && (status.cap_hz == 0 || status.cap_hz >= 39_000_000)
        {
            return Some("39");
        }
        None
    }

    fn maybe_recover_stepped_down_sd(
        temp_c: f32,
        plugged: bool,
        game_active: bool,
        now_secs: u64,
        attempts: &mut u8,
        last_attempt_secs: &mut u64,
        last_check_secs: &mut u64,
    ) {
        if game_active {
            return;
        }
        if *last_check_secs > 0 && now_secs.saturating_sub(*last_check_secs) < 60 {
            return;
        }
        *last_check_secs = now_secs;

        let path = std::path::Path::new("/sys/devices/platform/externdevice/sd_reprobe");
        let Ok(raw) = std::fs::read_to_string(path) else {
            return;
        };
        let Some(status) = Self::parse_sd_reprobe_status(&raw) else {
            return;
        };
        if let Some(target_mhz) = Self::decide_sd_recovery_target(
            &status,
            temp_c,
            plugged,
            game_active,
            *attempts,
            now_secs,
            *last_attempt_secs,
        ) {
            *attempts = attempts.saturating_add(1);
            *last_attempt_secs = now_secs;
            match std::fs::write(path, target_mhz) {
                Ok(_) => {
                    Logger::info(format!(
                        "[SD-RECOVERY] Stepped-down MicroSD detected (sclk={} mclk={} hs={} stepdowns={}) -> reprobed to {} MHz (attempt {}/2, temp={:.1}C)",
                        status.sclk, status.mclk, status.hs as u8, status.stepdowns, target_mhz, *attempts, temp_c
                    ));
                }
                Err(e) => {
                    Logger::info(format!(
                        "[SD-RECOVERY] Failed to reprobe MicroSD to {} MHz (attempt {}/2): {}",
                        target_mhz, *attempts, e
                    ));
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_write_and_parse_status_snapshot() {
        let path = DaemonRunner::status_snapshot_path();
        DaemonRunner::write_status_snapshot(
            "performance",
            ModifierLevel::ThermalCooling,
            "com.dts.freefireth (Gaming)",
            41.2,
            78,
            true,
        );

        assert!(path.exists());
        let content = std::fs::read_to_string(&path).expect("read snapshot");
        assert!(content.contains("\"profile\":\"performance\""));
        assert!(content.contains("\"modifier\":\"ThermalCooling\""));
        assert!(content.contains("\"app\":\"com.dts.freefireth (Gaming)\""));
        assert!(content.contains("\"temp_c\":41.2"));
        assert!(content.contains("\"battery_pct\":78"));

        let _ = std::fs::remove_file(&path);
    }

    #[test]
    fn test_game_mem_guard_catches_low_memfree_before_allocstall_without_over_evicting() {
        // Real X698 8GB ZRAM storm case: MemFree fell to 92MB (1.1%) while Inactive(file) kept
        // MemAvailable inflated at 3.25GB (40.6%) and SwapFree at 1.85GB/4.38GB (42.3%).
        // Must trigger graceful `am kill-all` ONLY, never hard SIGKILL eviction.
        assert_eq!(
            DaemonRunner::should_guard_game_memory(8_003_720, 92_704, 3_249_100, 4_384_368, 1_855_088),
            (true, false)
        );

        // Warm gaming steady-state (200MB Linux page-cache headroom + 73% free swap): no spurious trim.
        assert_eq!(
            DaemonRunner::should_guard_game_memory(8_003_720, 200_000, 3_300_000, 4_384_368, 3_200_000),
            (false, false)
        );

        // Post-cleanup healthy state (663MB free, 3.49GB avail, 2.55GB/4.38GB swap free): no action.
        assert_eq!(
            DaemonRunner::should_guard_game_memory(8_003_720, 663_768, 3_490_732, 4_384_368, 2_550_896),
            (false, false)
        );

        // Warm Genshin/MountX steady state (7196 MB total, 1318 MB avail = 18.3%, 3115 MB/3940 MB free swap):
        // must soft-trim cleanly WITHOUT spamming CRITICAL ram_hard=true evictions.
        assert_eq!(
            DaemonRunner::should_guard_game_memory(7_196_480, 202_000, 1_318_000, 3_940_388, 3_115_000),
            (true, false)
        );

        // Critical exhaustion (< 14% MemAvailable, < 512MB avail, or < 30% SwapFree): escalates to hard eviction.
        assert_eq!(
            DaemonRunner::should_guard_game_memory(8_003_720, 48_000, 1_000_000, 4_384_368, 2_000_000),
            (true, true)
        );
    }

    #[test]
    fn test_parse_proc_stat_nice_handles_spaces_and_negative_values() {
        let sample_neg = "21853 (AsyncTask #1 (B)) S 1252 1252 0 0 -1 4194624 1200 0 12 0 45 12 0 0 1 -19 24 0 5123 1024000 5000";
        assert_eq!(DaemonRunner::parse_proc_stat_nice(sample_neg), Some(-19));

        let sample_pos = "9001 (kswapd0) S 2 0 0 0 -1 2129984 0 0 0 0 0 11600 0 0 30 10 1 0 98";
        assert_eq!(DaemonRunner::parse_proc_stat_nice(sample_pos), Some(10));
    }

    #[test]
    fn test_evaluate_bg_quarantine_catches_rogue_cached_apps_and_protects_fg_audio_launcher() {
        let rogue_cg = "4:cpuset:/background\n2:cpu:/\n1:blkio:/background\n";
        let already_moved_cg = "4:cpuset:/background\n2:cpu:/background\n";
        let top_cg = "4:cpuset:/top-app\n2:cpu:/top-app\n";

        // Rogue background bloat process at NI=-19 in root cpu:/ gets quarantined; Shopee stays exempt
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(975, rogue_cg, -19, "com.rogue.bloat\0", None, true),
            (Some(10), true, true)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(975, rogue_cg, -19, "com.rogue.bloat\0", None, false),
            (Some(5), true, true)
        );
        // Already in cpu:/background and nice=10 -> no redundant cgroup or renice churn
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(975, already_moved_cg, 10, "com.rogue.bloat\0", None, false),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(975, rogue_cg, -19, "com.shopee.id\0", None, true),
            (None, false, false)
        );
        // Foreground game or audio/perceptible or home/launcher must NEVER be touched
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(0, top_cg, -10, "com.miHoYo.GenshinImpact\0", None, true),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(200, rogue_cg, -10, "com.spotify.music\0", None, true),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(900, rogue_cg, -10, "com.google.android.apps.nexuslauncher\0", None, true),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine(900, rogue_cg, -10, "com.example.chat\0", Some("com.example.chat"), true),
            (None, false, false)
        );
        // Low-RAM/eMMC quarantines background services at oom_adj >= 500 (e.g., TeraBox NI=-4),
        // while leaving High-RAM UFS untouched and protecting telephony/GSF.
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_for_tier(500, rogue_cg, -4, "com.dubox.drive\0", None, false, true),
            (Some(5), true, true)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_for_tier(500, rogue_cg, -4, "com.dubox.drive\0", None, false, false),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_for_tier(500, rogue_cg, -4, "com.google.android.gsf\0", None, false, true),
            (None, false, false)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_for_tier(500, rogue_cg, -4, "com.android.phone\0", None, false, true),
            (None, false, false)
        );
        // GSI cached apps kept in cpuset:/foreground + root cpu:/ must still be quarantined
        let gsi_fg_cg = "3:cpuset:/foreground\n2:cpu:/\n1:blkio:/\n";
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_ex(700, gsi_fg_cg, 0, "com.facebook.katana\0", None, false, false, false),
            (None, true, false)
        );
        // Active gameplay escalates background apps (oom >= 500) even in cpuset:/foreground
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_ex(500, gsi_fg_cg, -20, "com.instagram.android\0", None, false, false, true),
            (Some(10), true, true)
        );
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_ex(900, already_moved_cg, 10, "com.instagram.android\0", None, false, false, true),
            (None, false, false)
        );
    }

    #[test]
    fn test_mountx_game_soft_pressure_and_reclaim_thresholds() {
        assert!(DaemonRunner::evaluate_mountx_game_soft_pressure(true, 24, false));
        assert!(!DaemonRunner::evaluate_mountx_game_soft_pressure(true, 25, false));
        assert!(!DaemonRunner::evaluate_mountx_game_soft_pressure(false, 27, false));
        assert!(DaemonRunner::evaluate_mountx_game_soft_pressure(false, 35, true));

        assert_eq!(DaemonRunner::proactive_game_reclaim_rss_threshold(3663), 128);
        assert_eq!(DaemonRunner::proactive_game_reclaim_rss_threshold(7027), 150);
        assert_eq!(DaemonRunner::proactive_game_reclaim_rss_threshold(12000), 256);

        assert_eq!(DaemonRunner::game_guard_reclaim_rss_threshold(3663), 128);
        assert_eq!(DaemonRunner::game_guard_reclaim_rss_threshold(7027), 160);
        assert_eq!(DaemonRunner::game_guard_reclaim_rss_threshold(12000), 256);
    }

    #[test]
    fn test_game_cpu_and_tier_ram_pressure_guards() {
        let psi_sample = "some avg10=28.40 avg60=12.10 avg300=4.00 total=123456\nfull avg10=4.20 avg60=1.10 avg300=0.40 total=9876\n";
        assert_eq!(DaemonRunner::parse_cpu_psi_some_avg10(psi_sample), Some(28.40));
        assert_eq!(DaemonRunner::parse_loadavg_1m("11.42 9.10 6.55 4/820 12345\n"), Some(11.42));

        // Healthy CPU during gameplay -> no guard trigger
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(Some(14.0), None, 48, 7800),
            (false, false)
        );
        // Combined moderate CPU contention (>=18%) + tighter RAM on 8GB (<42%) -> soft trim
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(Some(19.0), None, 38, 7800),
            (true, false)
        );
        // Severe CPU contention (PSI >= 35%) even with 60% RAM free -> soft trim
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(Some(36.0), None, 60, 7800),
            (true, false)
        );
        // Critical CPU starvation + low RAM (<38%) -> hard evict
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(Some(55.0), None, 30, 7800),
            (true, true)
        );
        // Legacy non-PSI kernel loadavg fallback (normalized by cores): 1.60/core triggers soft trim, 2.20/core + low RAM -> hard
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(None, Some(0.95), 55, 6000),
            (false, false)
        );
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(None, Some(1.60), 50, 6000),
            (true, false)
        );
        assert_eq!(
            DaemonRunner::should_guard_game_cpu_pressure(None, Some(2.20), 30, 4000),
            (true, true)
        );
        // Low-RAM 4GB device tier bonus check
        assert_eq!(
            DaemonRunner::evaluate_game_ram_tier_pressure(4000, 4_000_000, 220_000, 1_100_000, 2_000_000, 1_500_000),
            (true, false)
        );
    }

    #[test]
    fn test_noisy_game_helper_filter_protects_system_and_foreground() {
        assert!(DaemonRunner::is_noisy_game_helper("com.google.android.gms\0", Some("com.miHoYo.GenshinImpact")));
        assert!(!DaemonRunner::is_noisy_game_helper("com.google.android.gms.persistent\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_noisy_game_helper("com.google.android.gms:unstable\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_noisy_game_helper("com.android.providers.media.module\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_noisy_game_helper("com.google.android.as\0", None));
        assert!(!DaemonRunner::is_noisy_game_helper("system_server\0", None));
        assert!(!DaemonRunner::is_noisy_game_helper("com.android.systemui\0", None));
        assert!(!DaemonRunner::is_noisy_game_helper("audioserver\0", None));
        assert!(!DaemonRunner::is_noisy_game_helper("com.google.android.gms\0", Some("com.google.android.gms")));
    }

    #[test]
    fn test_game_bg_wake_app_filter_throttles_push_apps_and_protects_game_audio_system() {
        assert!(DaemonRunner::is_game_bg_wake_app(700, "com.facebook.katana\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_game_bg_wake_app(0, "com.instagram.android\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_game_bg_wake_app(227, "com.whatsapp\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_game_bg_wake_app(700, "com.whatsapp\0", Some("com.miHoYo.GenshinImpact")));
        assert!(DaemonRunner::is_game_bg_wake_app(905, "com.shopee.id\0", Some("com.miHoYo.GenshinImpact")));
        assert!(!DaemonRunner::is_game_bg_wake_app(0, "com.miHoYo.GenshinImpact\0", Some("com.miHoYo.GenshinImpact")));
        assert!(!DaemonRunner::is_game_bg_wake_app(700, "com.miHoYo.GenshinImpact\0", Some("com.miHoYo.GenshinImpact")));
        assert!(!DaemonRunner::is_game_bg_wake_app(900, "com.android.systemui\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(100, "com.noir.lynx\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(200, "app.mountx\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(-900, "com.whatsapp\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(0, "com.google.android.gms.persistent\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(200, "com.spotify.music\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(200, "com.discord\0", None));
        assert!(!DaemonRunner::is_game_bg_wake_app(700, "audioserver\0", None));
    }

    #[test]
    fn test_am_kill_all_rate_limit_prevents_empty_jvm_storms() {
        assert!(DaemonRunner::should_invoke_am_kill_all(2, 1000, 0, false));
        assert!(!DaemonRunner::should_invoke_am_kill_all(2, 1030, 1000, true));
        assert!(DaemonRunner::should_invoke_am_kill_all(1, 1065, 1000, false));
        assert!(!DaemonRunner::should_invoke_am_kill_all(0, 1050, 0, false));
        assert!(DaemonRunner::should_invoke_am_kill_all(0, 1050, 0, true));
        assert!(!DaemonRunner::should_invoke_am_kill_all(0, 1100, 1050, true));
        assert!(DaemonRunner::should_invoke_am_kill_all(0, 1175, 1050, true));
    }

    #[test]
    fn test_mem_psi_pressure_guard_detects_reclaim_thrash() {
        let sample = "some avg10=4.80 avg60=5.12 avg300=4.19 total=49895002\nfull avg10=2.12 avg60=2.42 avg300=2.04 total=22449444\n";
        assert_eq!(DaemonRunner::parse_mem_psi_avg10(sample), Some((4.80, 2.12)));
        // Calm idle
        assert_eq!(DaemonRunner::should_guard_game_mem_psi(Some((0.40, 0.05)), 35, 7027), (false, false));
        // Moderate file thrash -> non-destructive BG ZRAM offload
        assert_eq!(DaemonRunner::should_guard_game_mem_psi(Some((2.80, 0.30)), 28, 7027), (true, false));
        // Critical reclaim stall matching observed Genshin telemetry (full >= 2.0)
        assert_eq!(DaemonRunner::should_guard_game_mem_psi(Some((4.80, 2.12)), 21, 7027), (true, true));
        // High some + low avail on 8GB/7GB tier
        assert_eq!(DaemonRunner::should_guard_game_mem_psi(Some((6.20, 1.10)), 22, 7027), (true, true));
    }

    #[test]
    fn test_bt_hal_and_ble_duty_and_irq_helpers() {
        assert!(DaemonRunner::is_bt_hal_cmdline("/vendor/bin/hw/android.hardware.bluetooth@1.0-service-mediatek"));
        assert!(DaemonRunner::is_bt_hal_cmdline("/system_ext/bin/android.hardware.bluetooth.audio-service-system"));
        assert!(DaemonRunner::is_bt_hal_cmdline("/vendor/bin/hw/bluetooth@1.0-service"));
        assert!(!DaemonRunner::is_bt_hal_cmdline("com.android.bluetooth"));
        assert!(!DaemonRunner::is_bt_hal_cmdline(""));

        assert!(DaemonRunner::is_bt_critical_audio_thread("bt_a2dp_source_"));
        assert!(DaemonRunner::is_bt_critical_audio_thread("bt_main_thread"));
        assert!(DaemonRunner::is_bt_critical_audio_thread("bt_stack_manage"));
        assert!(DaemonRunner::is_bt_critical_audio_thread("AudioPortEventH"));
        assert!(!DaemonRunner::is_bt_critical_audio_thread("Binder:4832_1"));
        assert!(!DaemonRunner::is_bt_critical_audio_thread("GattService"));
        assert!(!DaemonRunner::is_bt_critical_audio_thread(""));

        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(183), Some(730)));
        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(30), Some(4096)));
        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(30), Some(5120)));
        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(70), Some(2000)));
        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(50), Some(1400)));
        assert!(DaemonRunner::should_clamp_ble_scan_duty(Some(50), Some(2000)));
        assert!(!DaemonRunner::should_clamp_ble_scan_duty(Some(36), Some(2500)));
        assert!(!DaemonRunner::should_clamp_ble_scan_duty(Some(36), Some(2560)));
        assert!(!DaemonRunner::should_clamp_ble_scan_duty(None, None));

        let sample_irqs = "\
 70:     317458     GICv3 317 Level     wlan0\n\
 73:          0     GICv3 165 Level     mtk btif irq\n\
 74:      25626     GICv3 414 Level     mtk btif tx dma irq\n\
 75:      51774     GICv3 415 Level     mtk btif rx dma irq\n\
 82:          0     GICv3 315 Level     BTCVSD_ISR_Handle\n\
120:          8     GICv3 316 Level     BTIF_WAKEUP_IRQ\n";
        assert_eq!(
            DaemonRunner::parse_bt_irq_ids_from_interrupts(sample_irqs),
            vec![74, 75, 82, 120]
        );
    }

    #[test]
    fn test_should_sync_vendor_latch_unsignaled() {
        assert!(DaemonRunner::should_sync_vendor_latch_unsignaled("1", "0"));
        assert!(DaemonRunner::should_sync_vendor_latch_unsignaled(" 1\n", "0 "));
        assert!(!DaemonRunner::should_sync_vendor_latch_unsignaled("1", "1"));
        assert!(!DaemonRunner::should_sync_vendor_latch_unsignaled("0", "0"));
        assert!(!DaemonRunner::should_sync_vendor_latch_unsignaled("", "0"));
        // Android 14 auto_latch_unsignaled uses the same gate against vendor calibration.
        assert!(DaemonRunner::should_sync_vendor_latch_unsignaled("1", "0"));
        assert!(!DaemonRunner::should_sync_vendor_latch_unsignaled("1", "1"));
        // Never force legacy debug.sf.latch_unsignaled=1 when auto_latch_unsignaled=1 is active.
        assert!(!DaemonRunner::should_sync_legacy_latch_unsignaled("1", "0", "1"));
        assert!(DaemonRunner::should_sync_legacy_latch_unsignaled("1", "0", "0"));
        assert!(!DaemonRunner::should_sync_legacy_latch_unsignaled("0", "0", "0"));
    }

    #[test]
    fn test_should_run_daily_mem_relief() {
        // 7.2GB device, <16% avail (<1.15GB) and MemFree 84MB -> trigger
        assert!(DaemonRunner::should_run_daily_mem_relief(7_196_480, 1_059_472, 84_836, Some(1.18)));
        // 7.2GB device, <16% avail and PSI some >= 1.5 -> trigger even if MemFree 200MB
        assert!(DaemonRunner::should_run_daily_mem_relief(7_196_480, 1_059_472, 200_000, Some(1.80)));
        // <16% avail, but MemFree healthy and PSI low -> skip
        assert!(!DaemonRunner::should_run_daily_mem_relief(7_196_480, 1_059_472, 200_000, Some(0.40)));
        // >=16% avail -> skip even if MemFree low
        assert!(!DaemonRunner::should_run_daily_mem_relief(7_196_480, 1_800_000, 90_000, Some(2.50)));
        assert!(!DaemonRunner::should_run_daily_mem_relief(0, 0, 0, None));
    }

    #[test]
    fn test_heavy_bg_compile_store_helper_and_throttle_skip_guard() {
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "installd\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "/system/bin/installd\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "/apex/com.android.art/bin/dex2oat64\0--instruction-set=arm64",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "artd\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "com.android.vending\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "com.android.vending:background\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(!DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "com.android.vending\0",
            Some("com.android.vending")
        ));
        assert!(!DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "system_server\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(!DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "audioserver\0",
            Some("com.miHoYo.GenshinImpact")
        ));
        assert!(!DaemonRunner::is_heavy_bg_compile_or_store_helper(
            "com.miHoYo.GenshinImpact\0",
            Some("com.miHoYo.GenshinImpact")
        ));

        // Skip re-walking threads once cpuctl, cpuset, and main nice already match target
        assert!(!DaemonRunner::should_apply_game_throttle_proc_tree(
            Some("/background"),
            Some("/background"),
            "/background",
            "/background",
            Some(15),
            15
        ));
        assert!(DaemonRunner::should_apply_game_throttle_proc_tree(
            Some("/foreground"),
            Some("/background"),
            "/background",
            "/background",
            Some(15),
            15
        ));
        assert!(DaemonRunner::should_apply_game_throttle_proc_tree(
            Some("/background"),
            Some("/foreground"),
            "/background",
            "/background",
            Some(15),
            15
        ));
        assert!(DaemonRunner::should_apply_game_throttle_proc_tree(
            Some("/background"),
            Some("/background"),
            "/background",
            "/background",
            Some(10),
            15
        ));
    }

    #[test]
    fn test_sd_reprobe_parser_and_recovery_policy() {
        let live_raw = "sclk=23999992 mclk=25000000 timing=0 f_max=25000000 sdr104=0 hs=0 hs_phase=1 cap_hz=25000000 stepdowns=4\n";
        let status = DaemonRunner::parse_sd_reprobe_status(live_raw).expect("parse sd_reprobe");
        assert_eq!(
            status,
            SdReprobeStatus {
                sclk: 23_999_992,
                mclk: 25_000_000,
                hs: false,
                cap_hz: 25_000_000,
                stepdowns: 4,
            }
        );
        assert!(DaemonRunner::parse_sd_reprobe_status("invalid garbage").is_none());

        // Capped at 25 MHz by kernel -> never attempt reprobe (prevents CRC ping-pong)
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&status, 37.0, false, false, 0, 1000, 0),
            None
        );
        // Active gameplay -> never POR-reset MicroSD even if uncapped
        let uncapped = SdReprobeStatus { cap_hz: 0, ..status };
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 35.0, false, true, 0, 1000, 0),
            None
        );
        // Uncapped card when cool & unplugged -> try 48 MHz SD_HS
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 37.0, false, false, 0, 1000, 0),
            Some("48")
        );
        // Inside 900s cooldown after attempt 0 -> skip
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 37.0, false, false, 1, 1500, 1000),
            None
        );
        // After 900s cooldown on attempt 1 -> fallback to 39 MHz SD_HS
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 37.0, false, false, 1, 2000, 1000),
            Some("39")
        );
        // After 2 attempts -> hard cap reached (never loop)
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 35.0, false, false, 2, 5000, 2000),
            None
        );
        // Hot temp >= 38.5C -> skip
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 38.5, false, false, 0, 1000, 0),
            None
        );
        // Plugged & warm >= 36.5C -> skip
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 36.5, true, false, 0, 1000, 0),
            None
        );
        // Plugged & cool (< 36.5C) -> allowed
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&uncapped, 36.0, true, false, 0, 1000, 0),
            Some("48")
        );
        // Card capped at 40 MHz -> never exceed cap to 48 MHz, step cleanly to 39 MHz
        let capped_40m = SdReprobeStatus { cap_hz: 40_000_000, ..status };
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&capped_40m, 35.0, false, false, 0, 1000, 0),
            Some("39")
        );
        // Healthy 48 MHz or 39 MHz (hs=true or sclk > 25MHz) -> no-op
        let healthy_hs = SdReprobeStatus {
            sclk: 48_000_000,
            mclk: 48_000_000,
            hs: true,
            cap_hz: 48_000_000,
            stepdowns: 0,
        };
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&healthy_hs, 35.0, false, false, 0, 1000, 0),
            None
        );
        let healthy_39m = SdReprobeStatus {
            sclk: 39_000_000,
            mclk: 40_000_000,
            hs: false,
            cap_hz: 40_000_000,
            stepdowns: 1,
        };
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&healthy_39m, 35.0, false, false, 0, 1000, 0),
            None
        );
        // Chronic stepdowns (>=5) when warm unplugged (<41.0C) & uncapped -> step to conservative 39 MHz SD_HS
        let chronic_sd = SdReprobeStatus {
            stepdowns: 6,
            cap_hz: 0,
            ..status
        };
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&chronic_sd, 39.5, false, false, 0, 1000, 0),
            Some("39")
        );
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&chronic_sd, 41.0, false, false, 0, 1000, 0),
            None
        );
        assert_eq!(
            DaemonRunner::decide_sd_recovery_target(&chronic_sd, 39.5, true, false, 0, 1000, 0),
            None
        );
    }

    #[test]
    fn test_heavy_bg_hog_eviction_gate() {
        // When kernel 4.19 lacks per-process reclaim (reclaimed_bg==0) and cached adj>=900 yields 0,
        // tight_mem or critical stall permits bounded heavy-hog eviction.
        assert!(DaemonRunner::should_evict_heavy_bg_hogs_for_game(false, true, 0, 0));
        assert!(DaemonRunner::should_evict_heavy_bg_hogs_for_game(true, false, 0, 0));
        assert!(!DaemonRunner::should_evict_heavy_bg_hogs_for_game(false, false, 0, 0));
        assert!(!DaemonRunner::should_evict_heavy_bg_hogs_for_game(true, true, 1, 0));
        assert!(!DaemonRunner::should_evict_heavy_bg_hogs_for_game(true, true, 0, 1));
    }

    #[test]
    fn test_state_capture_interval_secs() {
        assert_eq!(DaemonRunner::state_capture_interval_secs(true, true, true, true), 0);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, true, false, false), 12);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, true, false, true), 6);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, false, true, false), 6);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, false, true, true), 6);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, false, false, true), 2);
        assert_eq!(DaemonRunner::state_capture_interval_secs(false, false, false, false), 4);
    }

    #[test]
    fn test_sandboxed_renderer_background_quarantine() {
        let fg_cg = "1:cpuset:/foreground\n2:cpu:/foreground\n";
        let bg_cg = "1:cpuset:/background\n2:cpu:/background\n";
        let cmd = "com.android.chrome:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:56";

        // When user switched to TikTok (Chrome not foreground), sandboxed renderer at oom=700 & nice=0
        // gets quarantined (target_nice=5 to clean NI=-4 CrRendererMain threads, moved to cpuctl/background).
        let (nice, move_cg, ioprio) = DaemonRunner::evaluate_bg_quarantine_ex(
            700,
            fg_cg,
            0,
            cmd,
            Some("com.ss.android.ugc.trill"),
            false,
            false,
            false,
        );
        assert_eq!(nice, Some(5));
        assert!(move_cg);
        assert!(ioprio);

        // Once already in cpuctl/background and normalized (nice=5), no redundant cgroup move
        let (nice2, move_cg2, _) = DaemonRunner::evaluate_bg_quarantine_ex(
            700,
            bg_cg,
            5,
            cmd,
            Some("com.ss.android.ugc.trill"),
            false,
            false,
            false,
        );
        assert_eq!(nice2, None);
        assert!(!move_cg2);

        // When Chrome IS in foreground, its sandboxed renderer is strictly exempt
        assert_eq!(
            DaemonRunner::evaluate_bg_quarantine_ex(
                500,
                fg_cg,
                0,
                cmd,
                Some("com.android.chrome"),
                false,
                false,
                false,
            ),
            (None, false, false)
        );
    }

    #[test]
    fn test_should_demote_from_top_app_cpuctl_universal() {
        let game = Some("com.example.heavygame");
        // Exempt: active game, its subprocesses, compositor/audio/input/system/lynx
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(5000, Some(5000), "com.example.heavygame", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(5001, Some(5000), "com.example.heavygame:UnityKillsMe", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(922, Some(5000), "/system/bin/surfaceflinger", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(860, Some(5000), "/vendor/bin/hw/android.hardware.graphics.composer3-service.mtk", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(913, Some(5000), "/system/bin/audioserver", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(853, Some(5000), "/vendor/bin/hw/android.hardware.audio.service.mediatek", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(1683, Some(5000), "system_server", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(2400, Some(5000), "com.google.android.inputmethod.latin", game));
        assert!(!DaemonRunner::should_demote_from_top_app_cpuctl(2500, Some(5000), "com.noir.lynx", game));
        // Demoted: leaked launchers, floating overlays, sidebars, EQ daemons, arbitrary background apps
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(2081, Some(5000), "com.android.launcher3", game));
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(3825, Some(5000), "com.libremobileos.freeform", game));
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(3790, Some(5000), "com.libremobileos.sidebar", game));
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(2369, Some(5000), "org.lunaris.dolby", game));
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(3000, Some(5000), "com.miui.home", game));
        assert!(DaemonRunner::should_demote_from_top_app_cpuctl(3100, Some(5000), "com.random.utility", game));
    }

    #[test]
    fn test_normal_zone_high_order_blocks_parsing() {
        let fragmented = "\
Node 0, zone    DMA32  28629  12991   4316   1672    482    169     22      5      0      0      0
Node 0, zone   Normal  20691  13366   1610   1046      1      0      0      0      0      0      0
";
        assert_eq!(DaemonRunner::normal_zone_high_order_blocks(fragmented), Some(1));

        let healthy = "\
Node 0, zone    DMA32  100  100  100  100   50   20    5    1    0    0    0
Node 0, zone   Normal  500  400  300  200   12    8    4    1    0    0    0
";
        assert_eq!(DaemonRunner::normal_zone_high_order_blocks(healthy), Some(25));

        assert_eq!(DaemonRunner::normal_zone_high_order_blocks("Node 0, zone DMA32 1 2 3 4 5\n"), None);
    }
}

