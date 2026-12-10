use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};

use crate::subsystems::tui::ui;
use crate::sysfs::{SysfsWriter, WriteMode};
use crate::Logger;

const WAKEUP_COOLDOWN_MS: u64 = 700;
const APP_LAUNCH_COOLDOWN_MS: u64 = 2000;

static LAST_WAKEUP_MS: AtomicU64 = AtomicU64::new(0);
static LAST_LAUNCH_MS: AtomicU64 = AtomicU64::new(0);
pub static WAKEUP_BOOST_ACTIVE_UNTIL_MS: AtomicU64 = AtomicU64::new(0);
static WAKEUP_GENERATION: AtomicU64 = AtomicU64::new(0);
static SHARED_VENDOR_SNAPSHOTS: OnceLock<Mutex<Option<Vec<(PathBuf, String)>>>> = OnceLock::new();
static ELEVATED_PIDS: OnceLock<Mutex<HashMap<&'static str, i32>>> = OnceLock::new();
static CACHED_CPU_CAP: OnceLock<crate::hardware::capability::CpuCapability> = OnceLock::new();

#[inline]
pub(crate) fn staged_wakeup_split_ms(dur_ms: u64) -> (u64, u64) {
    let stage1_ms = (dur_ms / 2).min(900);
    let stage2_ms = dur_ms.saturating_sub(stage1_ms);
    (stage1_ms, stage2_ms)
}

#[inline]
pub(crate) fn foreground_uclamp_baseline_pct(profile: &str) -> &'static str {
    match profile {
        "extreme" => "20",
        "performance" => "10",
        _ => "0",
    }
}

#[inline]
fn now_unix_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

pub fn is_wakeup_boost_active() -> bool {
    let until = WAKEUP_BOOST_ACTIVE_UNTIL_MS.load(Ordering::Acquire);
    until > 0 && now_unix_ms() < until
}

fn fast_battery_temp_and_pct_charging() -> (f32, u32, bool) {
    let cap = std::fs::read_to_string("/sys/class/power_supply/battery/capacity")
        .ok()
        .and_then(|s| s.trim().parse::<u32>().ok())
        .unwrap_or(50);
    let temp = std::fs::read_to_string("/sys/class/power_supply/battery/temp")
        .ok()
        .and_then(|s| s.trim().parse::<i32>().ok())
        .map(|t| (t as f32) / 10.0)
        .unwrap_or(33.0);
    let plugged = crate::hardware::ChargingRegulator::is_hardware_plugged();
    (temp, cap, plugged)
}

pub(crate) fn is_wakeup_cooldown_active(now_ms: u64, last_ms: u64) -> bool {
    last_ms > 0 && now_ms.saturating_sub(last_ms) < WAKEUP_COOLDOWN_MS
}

fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) {
    let p = path.as_ref();
    if p.exists() {
        let _ = SysfsWriter::write(p, val, WriteMode::ForcePermission);
    }
}

/// Resolves thermal- and battery-aware wakeup boost parameters without hardcoded frequencies.
/// Returns `(duration_ms, opp_quantile_pct, stune_boost, top_shares)`.
pub(crate) fn resolve_wakeup_boost_params(
    requested_ms: u64,
    active_profile: &str,
    batt_temp_c: f32,
    batt_pct: u32,
    is_charging: bool,
) -> (u64, usize, &'static str, &'static str) {
    let base_dur = if requested_ms == 0 {
        3000
    } else {
        requested_ms.clamp(800, 4000)
    };
    if active_profile == "powersave" {
        return (base_dur.min(1200), 25, "20", "2048");
    }
    let thermally_warm = batt_temp_c >= 43.0;
    let low_battery = batt_pct > 0 && batt_pct <= 15 && !is_charging;
    if thermally_warm || low_battery {
        return (base_dur.min(1600), 35, "25", "3072");
    }
    (base_dur, 55, "45", "4096")
}

fn discover_core_ctl_min_nodes() -> Vec<PathBuf> {
    let mut nodes = Vec::new();
    for cpu_idx in 1..16 {
        let p = PathBuf::from(format!(
            "/sys/devices/system/cpu/cpu{}/core_ctl/min_cpus",
            cpu_idx
        ));
        if p.exists() {
            nodes.push(p);
        }
    }
    nodes
}

/// Triggers an instantaneous, debounced, hardware-level Wakeup Boost to absorb deep sleep wakeup stutter.
pub fn run_wakeup_boost(duration_ms: u64) -> String {
    let (msg, _) = run_transient_boost_internal(duration_ms, false);
    msg
}

/// Runs Wakeup Boost synchronously waiting for decay completion (for standalone CLI invocation).
pub fn run_wakeup_boost_blocking(duration_ms: u64) -> String {
    let (msg, handle) = run_transient_boost_internal(duration_ms, false);
    if let Some(h) = handle {
        let _ = h.join();
    }
    msg
}

/// Triggers a short, tier-scaled transient App-Launch Burst (1.5-2.0s) on foreground app switch
/// so heavy daily apps (Shopee, TikTok, WhatsApp, Instagram, Chrome) cold-launch cleanly.
pub fn run_app_launch_boost(duration_ms: u64) -> String {
    let (msg, _) = run_transient_boost_internal(duration_ms, true);
    msg
}

fn run_transient_boost_internal(
    duration_ms: u64,
    is_app_launch: bool,
) -> (String, Option<std::thread::JoinHandle<()>>) {
    let now_ms = now_unix_ms();

    let marker_path = Path::new("/dev/lynx_last_wakeup_ms");
    if is_app_launch {
        if is_wakeup_boost_active() {
            return ("App-launch boost coalesced into active wakeup boost.".to_string(), None);
        }
        let last_launch = LAST_LAUNCH_MS.load(Ordering::Relaxed);
        if last_launch > 0 && now_ms.saturating_sub(last_launch) < APP_LAUNCH_COOLDOWN_MS {
            return ("App-launch boost skipped (cooldown active).".to_string(), None);
        }
        LAST_LAUNCH_MS.store(now_ms, Ordering::Relaxed);
    } else {
        let last_cross_ms = std::fs::read_to_string(marker_path)
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .unwrap_or(0);
        let last_ms = LAST_WAKEUP_MS.load(Ordering::Relaxed).max(last_cross_ms);
        if is_wakeup_cooldown_active(now_ms, last_ms) {
            return ("Wakeup boost skipped (cooldown active).".to_string(), None);
        }
        LAST_WAKEUP_MS.store(now_ms, Ordering::Relaxed);
    }

    let my_gen = WAKEUP_GENERATION.fetch_add(1, Ordering::AcqRel) + 1;
    let _ = std::fs::write(marker_path, now_ms.to_string());

    let active_profile = std::fs::read_to_string("/data/adb/lynx/active_profile")
        .or_else(|_| std::fs::read_to_string("/data/local/tmp/lynxd_profile"))
        .unwrap_or_else(|_| "balance".to_string())
        .trim()
        .to_ascii_lowercase();

    if active_profile == "dormant" {
        return ("Boost skipped (dormant).".to_string(), None);
    }

    // Fast single-node sysfs thermal/battery read (never block hot wake path on 64-zone DeviceState::capture)
    let (batt_temp_c, batt_pct, is_plugged) = fast_battery_temp_and_pct_charging();
    let tier = crate::hardware::DeviceTier::cached_live();
    let is_low_end_or_emmc = tier.is_low_end_ram || tier.is_emmc_primary;
    let effective_req = if duration_ms == 0 {
        if is_app_launch {
            if is_low_end_or_emmc { 2000 } else { 1500 }
        } else if is_low_end_or_emmc {
            3000
        } else {
            1800
        }
    } else {
        duration_ms
    };
    let effective_prof = if !is_app_launch && active_profile == "powersave" {
        let baseline = std::fs::read_to_string("/data/adb/lynx/baseline_profile")
            .or_else(|_| std::fs::read_to_string("/data/adb/modules/Lynx/baseline_profile"))
            .unwrap_or_else(|_| "balance".to_string())
            .trim()
            .to_ascii_lowercase();
        if baseline == "powersave" { "powersave" } else { "balance" }
    } else {
        active_profile.as_str()
    };

    let (dur, base_q, stune_boost, top_shares) = resolve_wakeup_boost_params(
        effective_req,
        effective_prof,
        batt_temp_c,
        batt_pct,
        is_plugged,
    );
    let quantile_pct = if is_low_end_or_emmc && base_q > 35 { 75 } else { base_q };

    // Protect burst from premature touch-decay cancellation inside ClusterController
    WAKEUP_BOOST_ACTIVE_UNTIL_MS.store(now_ms.saturating_add(dur).saturating_add(150), Ordering::Release);

    Logger::info(if is_app_launch {
        ui(
            "[LAUNCH-BOOST] Memicu akselerasi peluncuran aplikasi harian...",
            "[LAUNCH-BOOST] Triggering transient daily app-launch burst...",
        )
    } else {
        ui(
            "[WAKEUP-BOOST] Memicu lonjakan CPU adaptif untuk menyerap banjir notifikasi & bangun tidur...",
            "[WAKEUP-BOOST] Triggering adaptive transient CPU boost for wakeup & notification drain...",
        )
    });

    // Helper to record pre-burst vendor baselines once (never overwrite an active burst's baseline)
    let vendor_snap_lock = SHARED_VENDOR_SNAPSHOTS.get_or_init(|| Mutex::new(None));
    let mut pending_vendor_snaps: Option<Vec<(PathBuf, String)>> = match vendor_snap_lock.lock() {
        Ok(guard) if guard.is_none() => Some(Vec::new()),
        _ => None,
    };
    let mut write_vendor_snapshotted = |path: &str, val: &str| {
        let p = PathBuf::from(path);
        if p.exists() {
            if let Some(ref mut snaps) = pending_vendor_snaps {
                if let Ok(prev) = std::fs::read_to_string(&p) {
                    let t = prev.trim().to_string();
                    if !t.is_empty() {
                        snaps.push((p.clone(), t));
                    }
                }
            }
            let _ = SysfsWriter::write(&p, val, WriteMode::ForcePermission);
        }
    };

    // 1. Ensure top-app and foreground have access to all online cores
    let cpu = CACHED_CPU_CAP.get_or_init(crate::hardware::capability::HardwareCapability::resolve_cpu);
    let (vendor, _) = crate::hardware::detector::ScoreBoard::evaluate();
    let total_cores = cpu.total_cores.max(1);
    let all_cores_str = format!("0-{}", total_cores.saturating_sub(1));

    write_opt("/dev/cpuset/top-app/cpus", &all_cores_str);
    write_opt("/dev/cpuset/foreground/cpus", &all_cores_str);
    write_opt("/sys/fs/cgroup/cpuset/top-app/cpus", &all_cores_str);
    write_opt("/sys/fs/cgroup/cpuset/foreground/cpus", &all_cores_str);

    // 2. Universal EAS Schedtune + Modern UCLAMP cgroup surge (deterministic baseline restore in ClusterController)
    let uclamp_pct: u32 = if quantile_pct <= 35 { 30 } else if is_low_end_or_emmc { 50 } else { 35 };
    let fg_uclamp_pct: u32 = if quantile_pct <= 35 { 20 } else { 30 };
    let fg_boost = if quantile_pct <= 35 { "20" } else { "30" };

    write_opt("/dev/stune/top-app/schedtune.boost", stune_boost);
    write_opt("/dev/stune/top-app/schedtune.prefer_idle", "1");
    write_opt("/dev/stune/top-app/schedtune.prefer_high_cap", "1");
    write_opt("/dev/stune/foreground/schedtune.boost", fg_boost);
    write_opt("/dev/cpuctl/top-app/cpu.shares", top_shares);

    for cg_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
        for (grp, pct) in [("top-app", uclamp_pct), ("foreground", fg_uclamp_pct)] {
            let p = format!("{}/{}/cpu.uclamp.min", cg_dir, grp);
            if Path::new(&p).exists() {
                let prev = std::fs::read_to_string(&p).ok();
                let formatted = crate::subsystems::game::format_uclamp_min_for_max(pct, prev.as_deref());
                write_opt(&p, &formatted);
            }
        }
    }

    // 3. Elevate OPP floors across Big/Prime (and Little on low-end/eMMC so system_server/keyguard never choke)
    let single_cluster = cpu.policies.len() <= 1;
    let little_q = if quantile_pct <= 35 { 35 } else { 55 };
    for pol in &cpu.policies {
        for gdir in &pol.gov_tunable_dirs {
            write_opt(gdir.join("up_rate_limit_us"), "0");
        }
        let is_big = single_cluster
            || pol.index > 0
            || pol.role.contains("Big")
            || pol.role.contains("Prime");
        if (!is_big && !is_low_end_or_emmc) || pol.is_locked || pol.current_governor == "performance" {
            continue;
        }
        let pol_q = if is_big { quantile_pct } else { little_q };
        let boost_hz = crate::subsystems::cluster::pick_opp_quantile_freq(
            &pol.available_freqs,
            pol.min_freq,
            pol.max_freq,
            pol_q,
            100,
        );
        if pol.current_min_freq < boost_hz {
            let boost_str = boost_hz.to_string();
            let _ = SysfsWriter::write(
                pol.path.join("scaling_min_freq"),
                &boost_str,
                WriteMode::ForcePermission,
            );
            if vendor == crate::hardware::detector::Vendor::MediaTek {
                write_opt(
                    "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
                    format!("{} {}", pol.mtk_cluster_index, boost_hz),
                );
            }
        }
    }
    write_opt("/sys/devices/system/cpu/cpufreq/schedutil/up_rate_limit_us", "0");

    // 4. Asynchronous UI/Keystore I/O priority boost & touch GPU pulse
    if is_low_end_or_emmc {
        std::thread::spawn(elevate_ui_io_priority);
    }
    crate::subsystems::GpuController::on_hardware_touch();

    // 5. Vendor acceleration (all modified vendor nodes recorded once in SHARED_VENDOR_SNAPSHOTS)
    let walt_upmigrate_val = if cpu.policies.len() <= 2 { "65" } else { "65 80" };
    match vendor {
        crate::hardware::detector::Vendor::Qualcomm => {
            write_vendor_snapshotted(crate::hardware::QcomHardware::SCHED_BOOST, "1");
            write_vendor_snapshotted("/proc/sys/walt/sched_boost", "1");
            write_vendor_snapshotted("/proc/sys/kernel/sched_upmigrate", walt_upmigrate_val);
            write_vendor_snapshotted("/proc/sys/walt/sched_upmigrate", walt_upmigrate_val);
            for node in discover_core_ctl_min_nodes() {
                let node_str = node.to_string_lossy().to_string();
                let target_min = if quantile_pct <= 35 { "1" } else { "2" };
                write_vendor_snapshotted(&node_str, target_min);
            }
            write_vendor_snapshotted(crate::hardware::QcomHardware::CPU_BOOST_INPUT_MS, "100");
            write_vendor_snapshotted(crate::hardware::QcomHardware::CPU_BOOST_SCHED_BOOST_ON_INPUT, "1");
        }
        crate::hardware::detector::Vendor::MediaTek => {
            write_vendor_snapshotted("/proc/perfmgr/boost_ta/req_boost", "1");
            write_vendor_snapshotted("/proc/perfmgr/syslimiter/syslimiter_force_disable", "1");
        }
        crate::hardware::detector::Vendor::Generic => {}
    }

    if let Some(snaps) = pending_vendor_snaps {
        if let Ok(mut guard) = vendor_snap_lock.lock() {
            if guard.is_none() {
                *guard = Some(snaps);
            }
        }
    }

    // 6. Staged wakeup decay: give UI/Keyguard/Recents clear priority in Stage 1, uncap background
    //    notification queues in Stage 2 (on wakeup), then deterministically restore profile baselines.
    let handle = std::thread::spawn(move || {
        if !is_app_launch {
            let (stage1_ms, stage2_ms) = staged_wakeup_split_ms(dur);
            std::thread::sleep(std::time::Duration::from_millis(stage1_ms));
            if WAKEUP_GENERATION.load(Ordering::Acquire) != my_gen {
                return;
            }
            let mid_profile = std::fs::read_to_string("/data/adb/lynx/active_profile")
                .or_else(|_| std::fs::read_to_string("/data/local/tmp/lynxd_profile"))
                .unwrap_or_else(|_| "balance".to_string())
                .trim()
                .to_ascii_lowercase();
            let skip_bg_uncap = Path::new("/dev/lynx_active_game").exists()
                || matches!(mid_profile.as_str(), "performance" | "extreme" | "powersave");
            if !skip_bg_uncap {
                for cg_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
                    for grp in ["system-background", "background"] {
                        let p = format!("{}/{}/cpu.uclamp.max", cg_dir, grp);
                        write_opt(&p, "max");
                    }
                }
            }
            if stage2_ms > 0 {
                std::thread::sleep(std::time::Duration::from_millis(stage2_ms));
            }
        } else {
            std::thread::sleep(std::time::Duration::from_millis(dur));
        }

        if WAKEUP_GENERATION.load(Ordering::Acquire) != my_gen {
            return;
        }
        WAKEUP_BOOST_ACTIVE_UNTIL_MS.store(0, Ordering::Release);

        let latest_profile = std::fs::read_to_string("/data/adb/lynx/active_profile")
            .or_else(|_| std::fs::read_to_string("/data/local/tmp/lynxd_profile"))
            .unwrap_or_else(|_| "balance".to_string())
            .trim()
            .to_string();

        let cpu = CACHED_CPU_CAP.get_or_init(crate::hardware::capability::HardwareCapability::resolve_cpu);
        crate::subsystems::ClusterController::restore_baseline_floor(cpu, &latest_profile);

        // Restore shared pre-burst vendor nodes cleanly (unless active gaming/perf was entered)
        let game_active = Path::new("/dev/lynx_active_game").exists()
            || matches!(latest_profile.as_str(), "performance" | "extreme");
        if let Some(lock) = SHARED_VENDOR_SNAPSHOTS.get() {
            if let Ok(mut guard) = lock.lock() {
                if let Some(snaps) = guard.take() {
                    if !game_active {
                        for (path, orig_val) in &snaps {
                            write_opt(path, orig_val);
                        }
                    }
                }
            }
        }

        let multi_cluster = cpu.policies.len() > 1;
        let is_single = !multi_cluster;
        let tier = crate::hardware::DeviceTier::cached_live();
        for pol in &cpu.policies {
            let is_little = multi_cluster
                && (pol.role.contains("Little") || pol.role.contains("Efficiency") || pol.index == 0);
            let restored_up = match latest_profile.as_str() {
                "extreme" | "performance" => "0",
                "powersave" => "2000",
                _ => tier.balance_schedutil_rates(is_little, is_single).0,
            };
            for gdir in &pol.gov_tunable_dirs {
                write_opt(gdir.join("up_rate_limit_us"), restored_up);
            }
        }
        let global_restored_up = match latest_profile.as_str() {
            "extreme" | "performance" => "0",
            "powersave" => "2000",
            _ => tier.balance_schedutil_rates(true, is_single).0,
        };
        write_opt("/sys/devices/system/cpu/cpufreq/schedutil/up_rate_limit_us", global_restored_up);

        Logger::info(if is_app_launch {
            ui(
                "[LAUNCH-BOOST] Lonjakan peluncuran selesai, ritme seimbang normal dipulihkan.",
                "[LAUNCH-BOOST] Launch surge completed, restored to normal balanced rhythm.",
            )
        } else {
            ui(
                "[WAKEUP-BOOST] Lonjakan bangun tidur selesai, ritme seimbang normal dipulihkan.",
                "[WAKEUP-BOOST] Wakeup surge completed, restored to normal balanced rhythm.",
            )
        });
    });

    (
        format!(
            "{} triggered for {}ms (OPP quantile {}%, uclamp={}%, stune={}, profile={}).",
            if is_app_launch { "App launch boost" } else { "Wakeup boost" },
            dur,
            quantile_pct,
            uclamp_pct,
            stune_boost,
            active_profile
        ),
        Some(handle),
    )
}

/// Dynamically elevates I/O priority for lockscreen & UI render critical processes
/// using cached PIDs to avoid repeated `/proc` directory scans on every wakeup.
pub fn elevate_ui_io_priority() {
    let cache = ELEVATED_PIDS.get_or_init(|| Mutex::new(HashMap::new()));

    let ionice_bin = if Path::new("/system/bin/ionice").exists() {
        "/system/bin/ionice"
    } else if Path::new("/vendor/bin/ionice").exists() {
        "/vendor/bin/ionice"
    } else {
        "ionice"
    };

    let target_procs: [&'static str; 4] = [
        "keystore2",
        "android.system.keystore2",
        "system_server",
        "surfaceflinger",
    ];

    let mut guard = match cache.lock() {
        Ok(g) => g,
        Err(_) => return,
    };

    let mut missing: Vec<&'static str> = Vec::new();
    for &target in &target_procs {
        if let Some(&cached_pid) = guard.get(target) {
            let cmd_path = format!("/proc/{}/cmdline", cached_pid);
            if let Ok(bytes) = std::fs::read(&cmd_path) {
                if String::from_utf8_lossy(&bytes).contains(target) {
                    continue;
                }
            }
        }
        missing.push(target);
    }

    if missing.is_empty() {
        return;
    }

    if let Ok(entries) = std::fs::read_dir("/proc") {
        for entry in entries.flatten() {
            if let Ok(file_name) = entry.file_name().into_string() {
                if let Ok(pid) = file_name.parse::<i32>() {
                    let cmd_path = entry.path().join("cmdline");
                    if let Ok(cmd_bytes) = std::fs::read(&cmd_path) {
                        let cmd = String::from_utf8_lossy(&cmd_bytes);
                        for &target in &missing {
                            if cmd.contains(target) {
                                let pid_str = pid.to_string();
                                let rt_res = Command::new(ionice_bin)
                                    .args(["-c", "1", "-n", "0", "-p", &pid_str])
                                    .output();
                                if rt_res.is_err()
                                    || !rt_res.as_ref().map(|o| o.status.success()).unwrap_or(false)
                                {
                                    let _ = Command::new(ionice_bin)
                                        .args(["-c", "2", "-n", "0", "-p", &pid_str])
                                        .output();
                                }
                                guard.insert(target, pid);
                                break;
                            }
                        }
                    }
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{
        foreground_uclamp_baseline_pct, is_wakeup_cooldown_active, resolve_wakeup_boost_params,
        staged_wakeup_split_ms,
    };

    #[test]
    fn wakeup_cooldown_allows_rapid_toggles_after_700ms() {
        assert!(!is_wakeup_cooldown_active(10_000, 0));
        assert!(is_wakeup_cooldown_active(10_699, 10_000));
        assert!(!is_wakeup_cooldown_active(10_700, 10_000));
        assert!(!is_wakeup_cooldown_active(12_000, 10_000));
    }

    #[test]
    fn wakeup_boost_scales_down_under_warm_or_low_battery_and_powersave() {
        assert_eq!(
            resolve_wakeup_boost_params(3500, "balance", 34.0, 75, false),
            (3500, 55, "45", "4096")
        );
        assert_eq!(
            resolve_wakeup_boost_params(3500, "balance", 43.5, 60, false),
            (1600, 35, "25", "3072")
        );
        assert_eq!(
            resolve_wakeup_boost_params(3500, "balance", 35.0, 15, false),
            (1600, 35, "25", "3072")
        );
        assert_eq!(
            resolve_wakeup_boost_params(3500, "balance", 35.0, 15, true),
            (3500, 55, "45", "4096")
        );
        assert_eq!(
            resolve_wakeup_boost_params(3500, "powersave", 32.0, 80, false),
            (1200, 25, "20", "2048")
        );
    }

    #[test]
    fn staged_wakeup_splits_ui_window_and_deterministic_fg_uclamp_baseline() {
        assert_eq!(staged_wakeup_split_ms(1800), (900, 900));
        assert_eq!(staged_wakeup_split_ms(3000), (900, 2100));
        assert_eq!(staged_wakeup_split_ms(1200), (600, 600));

        assert_eq!(foreground_uclamp_baseline_pct("balance"), "0");
        assert_eq!(foreground_uclamp_baseline_pct("powersave"), "0");
        assert_eq!(foreground_uclamp_baseline_pct("performance"), "10");
        assert_eq!(foreground_uclamp_baseline_pct("extreme"), "20");
    }
}
