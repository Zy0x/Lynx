use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::Path;
use std::process::{Command, Stdio};
use std::thread::sleep;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use crate::daemon::DaemonLifecycle;
use crate::hardware::{ChargingRegulator, ScoreBoard};
use crate::inspector::TunableStore;
use crate::state::{ConfigStore, ProfileStateManager};
use crate::subsystems::{
    MaintenanceController, MemoryController, SwapController, SystemController, ThermalController,
};
use crate::subsystems::tui::ui;
use crate::sysfs::{SysfsWriter, WriteMode};

const MODPATH: &str = "/data/adb/modules/Lynx";
const LOG_FILE: &str = "/storage/emulated/0/Lynx/Lynx.log";

pub struct LifecycleHooks;

impl LifecycleHooks {
    fn log_msg(msg: &str) {
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();
        let line = format!("[{}] {}\n", now, msg);
        if let Ok(mut f) = OpenOptions::new().create(true).append(true).open(LOG_FILE) {
            let _ = f.write_all(line.as_bytes());
        }
    }

    fn rotate_log(target: &str, max_size: u64) {
        if let Ok(meta) = fs::metadata(target) {
            if meta.len() > max_size {
                let archive_dir = format!("{}/logs/archive", MODPATH);
                let _ = fs::create_dir_all(&archive_dir);
                if let Some(fname) = Path::new(target).file_name() {
                    let dst = format!("{}/{}.old", archive_dir, fname.to_string_lossy());
                    let _ = fs::rename(target, dst);
                }
            }
        }
    }

    fn getprop(prop: &str) -> String {
        if let Ok(out) = Command::new("getprop").arg(prop).output() {
            return String::from_utf8_lossy(&out.stdout).trim().to_string();
        }
        String::new()
    }

    fn post_notification(_text: &str) {
        // Redundant shell notification suppressed in favor of unified status bar notification
    }

    /// Replaces the 289-line `service.sh` with a 100% native Rust boot orchestrator.
    pub fn run_boot() -> i32 {
        // 0. Critical Safe Mode & Bootloop Protection Guard
        for flag in &[
            "/cache/.disable_magisk",
            "/data/adb/apatch/.disable",
            "/data/adb/modules/Lynx/disable",
            "/sdcard/Debug/SAFE_MODE",
        ] {
            if Path::new(flag).exists() {
                return 0;
            }
        }

        // Clean up any legacy service.d scripts
        if let Ok(entries) = fs::read_dir("/data/adb/service.d") {
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_string();
                if name.starts_with("lynx") {
                    let _ = fs::remove_file(entry.path());
                }
            }
        }

        // 1. Wait for boot completion (max 120s timeout)
        for _ in 0..60 {
            if Self::getprop("sys.boot_completed") == "1" {
                break;
            }
            sleep(Duration::from_secs(2));
        }

        // 2. Wait for decrypted user storage (max 50s timeout for FBE)
        for _ in 0..25 {
            if Path::new("/sdcard/Android").is_dir() {
                break;
            }
            sleep(Duration::from_secs(2));
        }

        if Path::new("/sdcard/Debug/SAFE_MODE").exists() {
            return 0;
        }

        // Media compatibility is independent of performance profiles and requires explicit opt-in.
        if let Err(error) = crate::subsystems::media::MediaController::apply_boot() {
            Self::log_msg(&format!("media_boot_apply: {}", error));
        }

        // Dynamic Zygote/USAP integrity guard (aligns ROM policy & blocks POLLHUP spin conflicts)
        let zygote_status = crate::subsystems::ZygoteGuard::reconcile_boot();
        Self::log_msg(&format!("zygote_guard: {}", zygote_status));

        let _ = fs::create_dir_all("/storage/emulated/0/Lynx");
        let _ = fs::create_dir_all(format!("{}/logs/archive", MODPATH));

        Self::rotate_log(LOG_FILE, 524_288);
        Self::rotate_log(&format!("{}/logs/transaction.log", MODPATH), 1_048_576);

        // 3. Target Architecture & Environment
        let target_soc_file = format!("{}/target_soc", MODPATH);
        let mut target_soc = fs::read_to_string(&target_soc_file)
            .unwrap_or_default()
            .trim()
            .to_string();

        if target_soc.is_empty() || target_soc == "generic" {
            let cfg_soc = ConfigStore::get("soc_type").unwrap_or_default();
            if !cfg_soc.is_empty() && cfg_soc != "generic" {
                target_soc = cfg_soc;
            } else {
                let eval = ScoreBoard::evaluate();
                target_soc = eval.0.as_platform_id().to_string();
            }
            let _ = fs::write(&target_soc_file, &target_soc);
        }

        let brand = Self::getprop("ro.product.brand");
        let model = Self::getprop("ro.product.model");
        Self::log_msg("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        Self::log_msg("Lynx Universal Native Boot Engine Initializing...");
        Self::log_msg(&format!("• Platform: {}", target_soc));
        Self::log_msg(&format!("• Device: {} {}", brand, model));

        // 3b. Boot Recovery Guard
        if let Ok(report) = ProfileStateManager::recover_boot() {
            Self::log_msg(&format!("[+] Boot recovery verified system state: {:?}", report));
        }

        // 4. Optional WebUI HTTP Server on 127.0.0.1:8080 (opt-in via `webui.httpd_enabled` in config.json)
        let httpd_enabled = ConfigStore::get("webui.httpd_enabled")
            .map(|v| v == "true" || v == "1")
            .unwrap_or(false);
        let webroot = format!("{}/webroot", MODPATH);
        if httpd_enabled && Path::new(&webroot).is_dir() {
            let webroot_bg = webroot.clone();
            std::thread::spawn(move || {
                sleep(Duration::from_secs(10));
                ChargingRegulator::signal_processes(&["httpd -p 127.0.0.1:8080"], true);
                for bin in &[
                    "/data/adb/magisk/busybox",
                    "/data/adb/ksu/bin/busybox",
                    "/data/adb/ap/bin/busybox",
                    "busybox",
                    "toybox",
                ] {
                    if *bin == "busybox" || *bin == "toybox" || Path::new(bin).exists() {
                        if Command::new(bin)
                            .args(["httpd", "-p", "127.0.0.1:8080", "-h", &webroot_bg])
                            .stdout(Stdio::null())
                            .stderr(Stdio::null())
                            .spawn()
                            .is_ok()
                        {
                            Self::log_msg("[*] WebUI HTTP Server active on 127.0.0.1:8080");
                            break;
                        }
                    }
                }
            });
        }

        // 5. Profile Enforcement & First-Boot Dormant Safety Guard
        let mut active_profile = ConfigStore::get("active_profile").unwrap_or_else(|| "dormant".to_string());
        if active_profile.is_empty() {
            active_profile = "dormant".to_string();
        }
        Self::log_msg(&format!("Active profile: {}", active_profile));

        if active_profile == "dormant" {
            crate::utils::update_module_prop_description(
                "[ Dormant (Pending Setup) ] Universal Hybrid Performance Engine",
            );
            Self::post_notification(
                "Modul terpasang aman (Standby). Buka WebUI atau Aplikasi Lynx untuk konfigurasi awal.",
            );
            Self::log_msg("Lynx initialized safely in dormant standby mode. No hardware sysfs applied.");
            return 0;
        }

        // 6. Universal & Platform-Specific Subsystem Optimization
        // Resolve effective boot baseline preferring persistent `baseline_profile` over stale `active_profile`
        // (e.g. if a reboot/crash occurred mid-game while `config.json` held `extreme`).
        let existing_baseline = crate::daemon::DaemonRunner::read_baseline_profile();
        let normalized_string: String = match existing_baseline.as_deref() {
            Some("balanced") => "balance".to_string(),
            Some(base) if matches!(base, "powersave" | "balance" | "performance" | "extreme") => {
                base.to_string()
            }
            _ => match active_profile.as_str() {
                "balanced" | "auto" => "balance".to_string(),
                other => other.to_string(),
            },
        };
        let normalized = normalized_string.as_str();

        // Pre-arm 60s cold-boot Big-Core thermal burst window immediately so early boot storm
        // does not choke Big cores at premature 56°C skin/adaptive thermal trip points.
        let _ = ThermalController::start_cold_boot_burst(normalized);
        if !matches!(normalized, "performance" | "extreme") {
            let (reniced, moved) =
                crate::daemon::DaemonRunner::sanitize_background_priorities(true, None);
            if reniced > 0 || moved > 0 {
                Self::log_msg(&format!(
                    "[+] Early boot-storm quarantine: normalized {} procs/threads, moved {} to cpuctl/background",
                    reniced, moved
                ));
            }
        }
        let _ = SystemController::apply();
        let _ = crate::subsystems::NetworkController::apply_balance();
        Self::log_msg("[+] Core, network, and platform subsystems optimized natively via lynxd");

        // 7. Apply Charging, Touch Micro-Sense Hardware, ADB Keep-Alive & VM Setup
        ChargingRegulator::apply_from_config();
        let touch_boot = crate::subsystems::TouchPrecisionController::apply_boot();
        Self::log_msg(&format!("[+] Touch precision boot: {}", touch_boot));
        crate::subsystems::AdbController::apply_from_config();
        let _ = MemoryController::apply_ram();
        Self::log_msg("[+] Memory & VM optimizations, Charging & ADB Keep-Alive applied natively via lynxd");

        // 8. Profile Action Execution (in-process, avoiding duplicate binary spawn & double network apply)
        // & Autonomous Daemon Spawning
        let lynxd_bin = format!("{}/system/bin/lynxd", MODPATH);

        // Apply baseline profile directly in-process via transactional executor
        if let Some(profile) = crate::profile::get_profile_by_name(normalized) {
            if crate::profile::ProfileValidator::validate(&profile).is_ok() {
                let display_name = if crate::profile::user_catalog::resolve_profile(normalized).is_some() {
                    normalized
                } else {
                    profile.name
                };
                let plan = crate::apply::ExecutionPlan::build_named(&profile, display_name);
                if crate::apply::ProfileExecutor::execute(&plan, false).is_ok() {
                    if existing_baseline.is_none() {
                        ConfigStore::sync_baseline_marker(&plan.profile_name);
                    }
                    if plan.profile_name == "performance" || plan.profile_name == "extreme" {
                        crate::subsystems::NetworkController::apply_game();
                    }
                }
            }
        }
        // Re-assert cold-boot 60s Big-Core thermal burst after baseline profile execution
        // (since `balance` profile restores OEM thermal limits; daemon restores cleanly at t+60s or on safety trigger).
        if ThermalController::start_cold_boot_burst(normalized) {
            Self::log_msg("[+] Cold-boot 60s Big-Core thermal burst window armed (auto-restores at +60s or >=42°C batt / >=82°C SoC)");
        }
        Self::log_msg(&format!(
            "[+] Applied baseline profile '{}' via lynxd transactional pipeline",
            normalized
        ));

        // Publish volatile boot-applied marker so Companion BootReceiver avoids redundant profile re-application
        let boot_ts = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();
        let boot_marker = Path::new("/dev/lynx_boot_applied");
        if fs::write(boot_marker, format!("{}|{}\n", boot_ts, normalized)).is_ok() {
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = fs::set_permissions(boot_marker, fs::Permissions::from_mode(0o644));
            }
        }

        // Always launch the native autonomous daemon (Per-App watcher, Charging Regulator, ADB keepalive)
        let lynxd_log = format!("{}/logs/lynxd.log", MODPATH);
        Self::rotate_log(&lynxd_log, 1_048_576);
        let _ = DaemonLifecycle::stop_running();
        if let Ok(log_file) = OpenOptions::new().create(true).append(true).open(&lynxd_log) {
            let err_file = log_file.try_clone().unwrap_or_else(|_| {
                OpenOptions::new().create(true).append(true).open(&lynxd_log).unwrap()
            });
            let _ = Command::new(&lynxd_bin)
                .args(["daemon", "run"])
                .stdout(Stdio::from(log_file))
                .stderr(Stdio::from(err_file))
                .spawn();
            Self::log_msg("[+] Native lynxd daemon launched autonomously (Active Per-App, Charging & Thermal Watchdog)");
        }

        // 9. Lynx Thermal Framework Boot Mode Application
        let thermal_boot_cfg = format!("{}/thermal_boot_mode.json", MODPATH);
        if let Ok(content) = fs::read_to_string(&thermal_boot_cfg) {
            if let Some(mode) = crate::state::extract_json_string(&content, "mode") {
                if !mode.is_empty() && mode != "default_oem" {
                    Self::log_msg(&format!("[*] Applying boot thermal mode via lynxd: {}", mode));
                    let _ = ThermalController::set_mode(&mode);
                }
            }
        }

        // 10. Execute Custom User Rules & Deep Tunables
        let _ = TunableStore::apply_all();
        let custom_rules = format!("{}/custom_rules.sh", MODPATH);
        if Path::new(&custom_rules).is_file() {
            let _ = Command::new("sh")
                .arg(&custom_rules)
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
        }

        Self::post_notification(&format!("{} Mode Applied...", active_profile));
        Self::log_msg("Lynx native boot sequence completed successfully.");
        0
    }

    /// Replaces the 109-line `uninstall.sh` with a 100% native Rust system restoration engine.
    pub fn run_uninstall() -> i32 {
        // 1. Terminate Background Daemons
        let _ = DaemonLifecycle::stop_running();
        let hotcache_script = Path::new("/data/adb/modules/Lynx/core/ufs_hotcache.sh");
        if hotcache_script.exists() {
            let _ = Command::new("/system/bin/sh")
                .args([
                    hotcache_script.to_str().unwrap_or("/data/adb/modules/Lynx/core/ufs_hotcache.sh"),
                    "--sync-back",
                ])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
        }
        let _ = crate::subsystems::AdbController::disable();
        if let Err(error) = crate::subsystems::media::MediaController::restore_session() {
            Self::log_msg(&format!("media_uninstall_restore: {}", error));
        }
        if let Err(error) = crate::subsystems::ZygoteGuard::restore_uninstall() {
            Self::log_msg(&format!("zygote_guard_restore: {}", error));
        }

        // 2. Unfreeze any OEM Throttler Processes
        ThermalController::unfreeze_oem_throttlers();

        // 3. Restore Battery Charging Nodes & Thermal Tables
        ChargingRegulator::unlock_extreme_nodes();
        ChargingRegulator::write_node("/sys/class/power_supply/battery/charging_enabled", "1");
        ChargingRegulator::write_node("/sys/class/power_supply/battery/input_suspend", "0");
        for bypass in &[
            "/sys/devices/platform/charger/bypass_charger",
            "/sys/class/power_supply/battery/device/smart_charging",
            "/sys/class/power_supply/battery/smart_charging_activation",
            "/sys/class/qcom-battery/direct_charging",
        ] {
            ChargingRegulator::write_node(bypass, "0");
        }

        // 4. Restore CPU Frequency & Capacity Permissions across all detected CPUs (0..16)
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            for cpu in 0..16 {
                for suffix in &["cpufreq/cpuinfo_max_freq", "cpu_capacity"] {
                    let p = format!("/sys/devices/system/cpu/cpu{}/{}", cpu, suffix);
                    if let Ok(meta) = fs::metadata(&p) {
                        let mut perms = meta.permissions();
                        perms.set_mode(0o444);
                        let _ = fs::set_permissions(&p, perms);
                    }
                }
            }
        }

        // 5. Remove SWAP file if present
        let _ = SwapController::remove();

        // 6. Reset Android Framework Services, Display, Network & Thermal Baseline
        let _ = Command::new("cmd")
            .args(["thermalservice", "reset"])
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status();
        let _ = Command::new("cmd")
            .args(["wifi", "force-low-latency-mode", "disabled"])
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status();
        let _ = crate::subsystems::DisplayController::restore_refresh_rate();
        let _ = crate::subsystems::NetworkController::apply_preset("oem");
        let _ = ThermalController::set_mode("restore");
        let _ = fs::remove_file(format!("{}/thermal_boot_mode.json", MODPATH));
        let _ = fs::remove_file(format!("{}/thermal_baseline.json", MODPATH));

        // 6b. Cleanly unmount tmpfs bind-mounts created by core/* guards & UFS hotcache
        for target in &[
            "/vendor/etc/audio_policy_configuration.xml",
            "/vendor/etc/task_profiles.json",
        ] {
            let _ = Command::new("umount")
                .args(["-l", target])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
        }
        if let Ok(mountinfo) = fs::read_to_string("/proc/1/mountinfo") {
            for line in mountinfo.lines() {
                if line.contains(".lynx_ufs_hot") {
                    let fields: Vec<&str> = line.split_whitespace().collect();
                    if let Some(mount_point) = fields.get(4) {
                        if mount_point.starts_with('/') && !mount_point.contains("..") {
                            let _ = Command::new("umount")
                                .args(["-l", mount_point])
                                .stdin(Stdio::null())
                                .stdout(Stdio::null())
                                .stderr(Stdio::null())
                                .status();
                        }
                    }
                }
            }
        }
        let _ = fs::remove_file("/dev/.lynx_vendor_audio_policy.xml");
        let _ = fs::remove_file("/dev/.lynx_vendor_task_profiles.json");

        // 6c. Reset DNS cache props & remove module haptic_boot.conf
        for prop in &["net.dns_cache_size", "net.dns_cache_ttl"] {
            let _ = Command::new("resetprop")
                .args(["-d", prop])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
        }
        let _ = fs::remove_file(format!("{}/haptic_boot.conf", MODPATH));

        crate::subsystems::DevOptsController::restore_baseline_on_uninstall();

        // 7. Restore Core Kernel & VM Tunables to stock_state backup (fallback to ProfileStateManager / defaults)
        let _ = ProfileStateManager::revert();
        let _ = TunableStore::reset("all");

        let stock_dir = format!("{}/stock_state", MODPATH);
        for (key, node, fallback) in &[
            ("dirty_ratio", "/proc/sys/vm/dirty_ratio", "20"),
            ("dirty_background_ratio", "/proc/sys/vm/dirty_background_ratio", "10"),
            ("vfs_cache_pressure", "/proc/sys/vm/vfs_cache_pressure", "100"),
            ("swappiness", "/proc/sys/vm/swappiness", "60"),
            ("max_map_count", "/proc/sys/vm/max_map_count", "65530"),
            ("sched_util_clamp_min", "/proc/sys/kernel/sched_util_clamp_min", "0"),
            ("sched_util_clamp_max", "/proc/sys/kernel/sched_util_clamp_max", "1024"),
        ] {
            let p = Path::new(node);
            if p.exists() {
                let saved = fs::read_to_string(format!("{}/{}", stock_dir, key))
                    .ok()
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty());
                if let Some(val) = saved {
                    let _ = SysfsWriter::write(p, &val, WriteMode::ForcePermission);
                } else if !Path::new("/data/adb/modules/Lynx/state/profile_baseline.json").exists() {
                    let _ = SysfsWriter::write(p, fallback, WriteMode::ForcePermission);
                }
            }
        }

        // 8. Clean Runtime Lockfiles, Storage, & Shared Memory
        if let Ok(entries) = fs::read_dir("/dev") {
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_string();
                if name.starts_with("lynx") {
                    let p = entry.path();
                    if p.is_dir() {
                        let _ = fs::remove_dir_all(p);
                    } else {
                        let _ = fs::remove_file(p);
                    }
                }
            }
        }
        // Remove only module-owned runtime logs/cache files; preserve user backups & exported reports in /storage/emulated/0/Lynx
        for entry in &[
            "/storage/emulated/0/Lynx/Lynx.log",
            "/storage/emulated/0/Lynx/applist_perf.txt",
            "/storage/emulated/0/Lynx/README.md",
        ] {
            let _ = fs::remove_file(entry);
        }

        // 9. Uninstall Companion App & Notification Utilities
        for pkg in &["com.noir.lynx", "com.noir.lynx.debug", "bellavita.toast"] {
            let _ = Command::new("pm")
                .args(["uninstall", pkg])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
        }
        for dir in &[
            "/data/user/0/com.noir.lynx",
            "/data/user/0/com.noir.lynx.debug",
            "/data/data/com.noir.lynx",
            "/data/data/com.noir.lynx.debug",
        ] {
            let _ = fs::remove_dir_all(dir);
        }

        0
    }

    /// Replaces `action.sh` with a 100% native Rust maintenance & memory compaction runner.
    pub fn run_action() -> i32 {
        println!("==========================================");
        println!("      LYNX DEITY — MAINTENANCE ACTION     ");
        println!("==========================================");
        println!("");
        println!("[*] {}", ui("Menjalankan pemeliharaan penyimpanan dan memori native Lynx...", "Executing Lynx native storage and memory maintenance..."));
        println!("{}", MaintenanceController::run(true));
        println!("{}", MemoryController::clean_memory());
        println!("");
        println!("==========================================");
        println!("    [OK] {}    ", ui("Optimasi Sistem Selesai!", "System Optimization Finished!"));
        println!("==========================================");
        0
    }
}
