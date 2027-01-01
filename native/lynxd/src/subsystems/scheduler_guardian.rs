use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};
#[cfg(unix)]
use std::fs;
use std::path::Path;
#[cfg(unix)]
use std::os::unix::fs::PermissionsExt;

use crate::hardware::MtkHardware;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};
use crate::utils::Logger;
use crate::subsystems::tui::ui;

/// Autonomous Guardian for CPU Scheduler, EAS Schedtune & Vendor Boost Priority.
/// Prevents Android framework (OomAdjuster / WindowManager) and vendor daemons (MTK perfservice)
/// from wiping top-app boost or inverting priority when notifications / background events occur.
pub struct SchedulerGuardian;

impl SchedulerGuardian {
    pub const STUNE_TOP_BOOST: &'static str = "/dev/stune/top-app/schedtune.boost";
    pub const STUNE_TOP_IDLE: &'static str = "/dev/stune/top-app/schedtune.prefer_idle";
    pub const STUNE_TOP_HIGH_CAP: &'static str = "/dev/stune/top-app/schedtune.prefer_high_cap";
    pub const STUNE_FG_BOOST: &'static str = "/dev/stune/foreground/schedtune.boost";
    pub const STUNE_FG_IDLE: &'static str = "/dev/stune/foreground/schedtune.prefer_idle";

    pub const PERFMGR_TA_BOOST: &'static str = MtkHardware::PERFMGR_TA_BOOST;
    pub const PERFMGR_FG_BOOST: &'static str = MtkHardware::PERFMGR_FG_BOOST;
    pub const PERFMGR_UCLAMP_MIN: &'static str = MtkHardware::PERFMGR_UCLAMP_MIN;
    pub const PERFMGR_TA_UCLAMP_MIN: &'static str = MtkHardware::PERFMGR_TA_UCLAMP_MIN;
    pub const PERFMGR_PERF_TA_UCLAMP_MIN: &'static str = "/proc/perfmgr/boost_ctrl/eas_ctrl/perf_ta_uclamp_min";

    pub const CPUCTL_TOP_UCLAMP_MIN: &'static str = "/dev/cpuctl/top-app/cpu.uclamp.min";
    pub const CPUCTL_TOP_UCLAMP_LAT: &'static str = "/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive";
    pub const CG2_TOP_UCLAMP_MIN: &'static str = "/sys/fs/cgroup/top-app/cpu.uclamp.min";
    pub const CG2_TOP_UCLAMP_LAT: &'static str = "/sys/fs/cgroup/top-app/cpu.uclamp.latency_sensitive";

    pub const GED_CUSTOM_BOOST_GPU_FREQ: &'static str = "/sys/kernel/ged/hal/custom_boost_gpu_freq";
    pub const GED_CUSTOM_UPBOUND_GPU_FREQ: &'static str = "/sys/kernel/ged/hal/custom_upbound_gpu_freq";

    /// Sets node permission safely on Unix.
    pub fn set_node_mode(_path_str: &str, _mode: u32) {
        #[cfg(unix)]
        {
            let p = Path::new(_path_str);
            if p.exists() {
                let perm = fs::Permissions::from_mode(_mode);
                let _ = fs::set_permissions(p, perm);
            }
        }
    }

    /// Enforces permission lock or restoration depending on whether the active profile is high-performance/extreme.
    ///
    /// When lock == true (Performance / Extreme):
    ///   - /dev/stune/top-app/schedtune.boost -> 0o644 (owned by root, un-overwritable by system_server UID 1000)
    ///   - /dev/stune/top-app/schedtune.prefer_idle -> 0o644
    ///   - /proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_boost -> 0o444 (read-only, un-overwritable by MTK perfservice)
    ///   - /proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_uclamp_min -> 0o444
    ///
    /// When lock == false (Balance / Powersave):
    ///   - /dev/stune/top-app/schedtune.boost -> 0o644 (owner-writable, not world-writable)
    ///   - /dev/stune/top-app/schedtune.prefer_idle -> 0o644
    ///   - /proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_boost -> 0o664 (system-writable default)
    ///   - /proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_uclamp_min -> 0o664
    /// PowerHAL-cooperative mode for top-app cgroup uclamp nodes (writable by `system` UID 1000).
    pub(crate) fn uclamp_node_mode(_lock: bool) -> u32 {
        0o664
    }

    pub fn enforce_permission_shield(lock: bool) {
        let uclamp_mode = Self::uclamp_node_mode(lock);
        if lock {
            Self::set_node_mode(Self::STUNE_TOP_BOOST, 0o644);
            Self::set_node_mode(Self::STUNE_TOP_IDLE, 0o644);
            Self::set_node_mode(Self::STUNE_TOP_HIGH_CAP, 0o644);
            Self::set_node_mode(Self::PERFMGR_TA_BOOST, 0o444);
            Self::set_node_mode(Self::PERFMGR_TA_UCLAMP_MIN, 0o444);
            Self::set_node_mode(Self::PERFMGR_PERF_TA_UCLAMP_MIN, 0o444);
            Self::set_node_mode(Self::CPUCTL_TOP_UCLAMP_MIN, uclamp_mode);
            Self::set_node_mode(Self::CPUCTL_TOP_UCLAMP_LAT, uclamp_mode);
            Self::set_node_mode(Self::CG2_TOP_UCLAMP_MIN, uclamp_mode);
            Self::set_node_mode(Self::CG2_TOP_UCLAMP_LAT, uclamp_mode);
            Self::set_node_mode(Self::GED_CUSTOM_BOOST_GPU_FREQ, 0o444);
            Self::set_node_mode(Self::GED_CUSTOM_UPBOUND_GPU_FREQ, 0o444);
        } else {
            Self::set_node_mode(Self::STUNE_TOP_BOOST, 0o644);
            Self::set_node_mode(Self::STUNE_TOP_IDLE, 0o644);
            Self::set_node_mode(Self::STUNE_TOP_HIGH_CAP, 0o644);
            Self::set_node_mode(Self::PERFMGR_TA_BOOST, 0o664);
            Self::set_node_mode(Self::PERFMGR_TA_UCLAMP_MIN, 0o664);
            Self::set_node_mode(Self::PERFMGR_PERF_TA_UCLAMP_MIN, 0o664);
            Self::set_node_mode(Self::CPUCTL_TOP_UCLAMP_MIN, uclamp_mode);
            Self::set_node_mode(Self::CPUCTL_TOP_UCLAMP_LAT, uclamp_mode);
            Self::set_node_mode(Self::CG2_TOP_UCLAMP_MIN, uclamp_mode);
            Self::set_node_mode(Self::CG2_TOP_UCLAMP_LAT, uclamp_mode);
            Self::set_node_mode(Self::GED_CUSTOM_BOOST_GPU_FREQ, 0o664);
            Self::set_node_mode(Self::GED_CUSTOM_UPBOUND_GPU_FREQ, 0o664);
        }
    }

    /// Periodic guardian check executed in daemon active loop.
    /// Protects against notification priority inversion, heads-up window degradation, and rogue framework resets.
    /// Derives scheduler protection targets dynamically from the device hardware tier
    /// so `SchedulerGuardian` stays aligned with `ClusterController` and never fights baseline floors.
    /// Returns `(target_stune_boost, target_ta_boost, target_fg_boost, enforce_high_cap, threshold)`.
    pub(crate) fn resolve_tick_policy(
        active_profile: &str,
        tier: &crate::hardware::DeviceTier,
    ) -> Option<(i32, i32, i32, bool, i64)> {
        if matches!(active_profile, "powersave" | "dormant") {
            return None;
        }
        let (top_str, _, fg_str) = tier.stune_targets(active_profile);
        let top_boost: i32 = top_str.parse().unwrap_or(20);
        let fg_boost: i32 = fg_str.parse().unwrap_or(15);
        let enforce_high_cap = match active_profile {
            "extreme" => true,
            "performance" => !tier.is_low_end_ram,
            _ => false,
        };
        let target_ta_boost = match active_profile {
            "extreme" => 100,
            "performance" => if tier.is_low_end_ram { 45 } else { 60 },
            _ => 0,
        };
        let threshold = ((top_boost as i64) * 3) / 4;
        Some((top_boost, target_ta_boost, fg_boost, enforce_high_cap, threshold))
    }

    /// Reads configured balance-profile top-app `uclamp.min` percent from `config.json`
    /// (`uclamp.balance_min_ratio`), clamped to `0..=25` with a default of `15`.
    pub(crate) fn configured_balance_uclamp_min_pct() -> u32 {
        crate::state::ConfigStore::get("uclamp.balance_min_ratio")
            .or_else(|| crate::state::ConfigStore::get("balance_min_ratio"))
            .and_then(|v| v.parse::<u32>().ok())
            .map(|v| v.min(25))
            .unwrap_or(15)
    }

    pub(crate) fn resolve_uclamp_floor_pct_with_balance(
        active_profile: &str,
        game_active: bool,
        configured_game_min: Option<u32>,
        configured_balance_min: Option<u32>,
        tier: &crate::hardware::DeviceTier,
    ) -> Option<u32> {
        if game_active && matches!(active_profile, "performance" | "extreme") {
            return Some(configured_game_min.unwrap_or(70).min(100));
        }
        match active_profile {
            "extreme" => Some(80),
            "performance" => Some(tier.performance_uclamp_min_percent(50) as u32),
            "balance" | "balanced" => {
                let pct = configured_balance_min.unwrap_or(15).min(25);
                if pct > 0 { Some(pct) } else { None }
            }
            _ => None,
        }
    }

    pub(crate) fn resolve_uclamp_floor_pct(
        active_profile: &str,
        game_active: bool,
        configured_game_min: Option<u32>,
        tier: &crate::hardware::DeviceTier,
    ) -> Option<u32> {
        Self::resolve_uclamp_floor_pct_with_balance(
            active_profile,
            game_active,
            configured_game_min,
            None,
            tier,
        )
    }

    fn read_uclamp_pct(path: &str) -> Option<f64> {
        let cur = SysfsReader::read_trimmed(path).ok()?;
        let max_raw = Path::new(path)
            .parent()
            .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
        crate::subsystems::cluster::parse_uclamp_to_pct(&cur, max_raw.as_deref())
    }

    pub fn tick(active_profile: &str, screen_on: bool) {
        if !screen_on {
            return;
        }

        static LAST_GUARDIAN_TICK_SECS: AtomicU64 = AtomicU64::new(0);
        let now_secs = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last_tick = LAST_GUARDIAN_TICK_SECS.load(Ordering::Relaxed);
        if last_tick > 0 && now_secs.saturating_sub(last_tick) < 4 {
            return;
        }
        LAST_GUARDIAN_TICK_SECS.store(now_secs, Ordering::Relaxed);

        let tier = crate::hardware::DeviceTier::cached_live();
        let Some((target_stune_boost, target_ta_boost, target_fg_boost, enforce_high_cap, threshold)) =
            Self::resolve_tick_policy(active_profile, &tier)
        else {
            return; // Powersave/dormant allows OS defaults
        };

        let is_locked_mode = matches!(active_profile, "performance" | "extreme");
        let touch_active = crate::subsystems::ClusterController::is_touch_boosted();
        let effective_stune_target = if touch_active {
            target_stune_boost.max(25)
        } else {
            target_stune_boost
        };

        // 0. Check & Restore Top-App cgroup uclamp.min when PowerHAL / libpowerhal drops it (e.g. 80% -> 25%)
        let game_active = Path::new("/dev/lynx_active_game").exists();
        let cfg_game_min = if game_active {
            crate::state::ConfigStore::get("game_min_ratio")
                .or_else(|| crate::state::ConfigStore::get("uclamp.game_min_ratio"))
                .and_then(|v| v.parse::<u32>().ok())
        } else {
            None
        };
        let cfg_balance_min = if matches!(active_profile, "balance" | "balanced") {
            Some(Self::configured_balance_uclamp_min_pct())
        } else {
            None
        };
        if let Some(target_uclamp) = Self::resolve_uclamp_floor_pct_with_balance(
            active_profile,
            game_active,
            cfg_game_min,
            cfg_balance_min,
            &tier,
        ) {
            let probe_node = if Path::new(Self::CPUCTL_TOP_UCLAMP_MIN).exists() {
                Self::CPUCTL_TOP_UCLAMP_MIN
            } else {
                Self::CG2_TOP_UCLAMP_MIN
            };
            if let Some(cur_pct) = Self::read_uclamp_pct(probe_node) {
                if cur_pct + 1.0 < (target_uclamp as f64) {
                    // Keep top-app uclamp nodes cooperative (0o664) so PowerHAL/ADPF never hits fd: -1.
                    Self::set_node_mode(Self::CPUCTL_TOP_UCLAMP_MIN, Self::uclamp_node_mode(is_locked_mode));
                    Self::set_node_mode(Self::CG2_TOP_UCLAMP_MIN, Self::uclamp_node_mode(is_locked_mode));
                    for node_str in [Self::CPUCTL_TOP_UCLAMP_MIN, Self::CG2_TOP_UCLAMP_MIN] {
                        let p = Path::new(node_str);
                        if !p.exists() {
                            continue;
                        }
                        let cur_raw = SysfsReader::read_trimmed(p).ok();
                        let max_raw = p
                            .parent()
                            .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
                        let val = crate::subsystems::cluster::format_uclamp_min_for_node(
                            target_uclamp,
                            cur_raw.as_deref(),
                            max_raw.as_deref(),
                            100,
                        );
                        let _ = SysfsWriter::write(p, &val, WriteMode::Direct);
                    }
                    // Keep global sched_util_clamp_min at 0 whenever per-cgroup top-app uclamp exists.
                    if SysfsReader::read_int::<u32>("/proc/sys/kernel/sched_util_clamp_min").unwrap_or(0) > 0 {
                        let _ = SysfsWriter::write(
                            Path::new("/proc/sys/kernel/sched_util_clamp_min"),
                            "0",
                            WriteMode::ForcePermission,
                        );
                    }
                    Logger::info(ui(
                        &format!(
                            "[SCHED-GUARDIAN] Terdeteksi penurunan top-app uclamp.min ({:.1}% -> {}%). Memulihkan EAS floor!",
                            cur_pct, target_uclamp
                        ),
                        &format!(
                            "[SCHED-GUARDIAN] Detected top-app uclamp.min drop ({:.1}% -> {}%). Restored EAS floor!",
                            cur_pct, target_uclamp
                        ),
                    ));
                }
            }
        }

        // 1. Check & Protect Schedtune Top-App Boost & UI prefer_idle
        // In balance (!is_locked_mode), ClusterController owns smart touch boost (10 tap / 20 swipe),
        // so SchedulerGuardian only preserves top-app & foreground prefer_idle without fighting touch boost.
        if !is_locked_mode {
            for idle_node in [Self::STUNE_TOP_IDLE, Self::STUNE_FG_IDLE] {
                if Path::new(idle_node).exists()
                    && SysfsReader::read_int::<i64>(idle_node).unwrap_or(0) == 0
                {
                    let _ = SysfsWriter::write(Path::new(idle_node), "1", WriteMode::ForcePermission);
                }
            }
        } else if Path::new(Self::STUNE_TOP_BOOST).exists() {
            if let Ok(cur_val) = SysfsReader::read_int::<i64>(Self::STUNE_TOP_BOOST) {
                // If wiped out below safe threshold (e.g. 1 or 0 by OomAdjuster on app switch / notifications)
                if cur_val < threshold {
                    if is_locked_mode {
                        Self::set_node_mode(Self::STUNE_TOP_BOOST, 0o644);
                    }
                    let _ = SysfsWriter::write(
                        Path::new(Self::STUNE_TOP_BOOST),
                        &effective_stune_target.to_string(),
                        WriteMode::ForcePermission,
                    );
                    if is_locked_mode {
                        Self::set_node_mode(Self::STUNE_TOP_BOOST, 0o644);
                    }

                    // Protect prefer_high_cap for flagship/extreme or active touch gestures
                    if (enforce_high_cap || touch_active) && Path::new(Self::STUNE_TOP_HIGH_CAP).exists() {
                        let cur_cap = SysfsReader::read_int::<i64>(Self::STUNE_TOP_HIGH_CAP).unwrap_or(0);
                        if cur_cap == 0 {
                            if is_locked_mode {
                                Self::set_node_mode(Self::STUNE_TOP_HIGH_CAP, 0o644);
                            }
                            let _ = SysfsWriter::write(
                                Path::new(Self::STUNE_TOP_HIGH_CAP),
                                "1",
                                WriteMode::ForcePermission,
                            );
                            if is_locked_mode {
                                Self::set_node_mode(Self::STUNE_TOP_HIGH_CAP, 0o644);
                            }
                        }
                    }

                    // Always ensure prefer_idle is 1 for instant core wake
                    if Path::new(Self::STUNE_TOP_IDLE).exists() {
                        let cur_idle = SysfsReader::read_int::<i64>(Self::STUNE_TOP_IDLE).unwrap_or(0);
                        if cur_idle == 0 {
                            let _ = SysfsWriter::write(
                                Path::new(Self::STUNE_TOP_IDLE),
                                "1",
                                WriteMode::ForcePermission,
                            );
                        }
                    }

                    Logger::info(ui(
                        &format!(
                            "[SCHED-GUARDIAN] Terdeteksi penurunan boost top-app ({} -> {}). Mengunci kembali EAS margin!",
                            cur_val, effective_stune_target
                        ),
                        &format!(
                            "[SCHED-GUARDIAN] Detected top-app schedtune boost degradation ({} -> {}). Re-asserting EAS margin!",
                            cur_val, effective_stune_target
                        ),
                    ));
                }
            }
        }

        // 2. Check & Protect MediaTek Perfmgr EAS Priority (legacy kernels without cpuctl uclamp floor)
        if Path::new(Self::PERFMGR_TA_BOOST).exists() {
            let cur_ta = SysfsReader::read_int::<i64>(Self::PERFMGR_TA_BOOST).unwrap_or(0);
            let cur_fg = SysfsReader::read_int::<i64>(Self::PERFMGR_FG_BOOST).unwrap_or(0);
            // Modern R1.127+ / 4.19+ kernels enforce top-app EAS protection via kernel-side uclamp floor
            // (/dev/cpuctl/top-app/cpu.uclamp.min >= 20%) while leaving legacy perfserv_ta_boost read-only at 0.
            let kernel_uclamp_active = Self::read_uclamp_pct(Self::CPUCTL_TOP_UCLAMP_MIN)
                .map(|v| v >= 20.0)
                .unwrap_or(false);

            // Priority inversion condition: ta_boost wiped to 0 (only on non-uclamp kernels) or fg_boost > ta_boost
            if !kernel_uclamp_active && cur_ta < (target_ta_boost - 15) as i64 {
                Self::set_node_mode(Self::PERFMGR_TA_BOOST, 0o664);
                let _ = SysfsWriter::write(
                    Path::new(Self::PERFMGR_TA_BOOST),
                    &target_ta_boost.to_string(),
                    WriteMode::ForcePermission,
                );
                Self::set_node_mode(Self::PERFMGR_TA_BOOST, 0o444);

                if cur_fg > target_fg_boost as i64 {
                    Self::set_node_mode(Self::PERFMGR_FG_BOOST, 0o664);
                    let _ = SysfsWriter::write(
                        Path::new(Self::PERFMGR_FG_BOOST),
                        &target_fg_boost.to_string(),
                        WriteMode::ForcePermission,
                    );
                }

                Logger::info(ui(
                    &format!(
                        "[SCHED-GUARDIAN] Terdeteksi inversi prioritas MediaTek EAS (TA: {}, FG: {}). Memulihkan prioritas game (TA: {})!",
                        cur_ta, cur_fg, target_ta_boost
                    ),
                    &format!(
                        "[SCHED-GUARDIAN] Detected MediaTek EAS priority inversion (TA: {}, FG: {}). Restored game priority (TA: {})!",
                        cur_ta, cur_fg, target_ta_boost
                    ),
                ));
            } else if cur_fg > cur_ta && cur_fg > target_fg_boost.max(30) as i64 && !(kernel_uclamp_active && cur_ta == 0) {
                Self::set_node_mode(Self::PERFMGR_FG_BOOST, 0o664);
                let _ = SysfsWriter::write(
                    Path::new(Self::PERFMGR_FG_BOOST),
                    &target_fg_boost.to_string(),
                    WriteMode::ForcePermission,
                );
                Logger::info(ui(
                    &format!(
                        "[SCHED-GUARDIAN] Terdeteksi lonjakan FG boost ({} -> {}). Menyelaraskan prioritas EAS!",
                        cur_fg, target_fg_boost
                    ),
                    &format!(
                        "[SCHED-GUARDIAN] Detected FG boost spike ({} -> {}). Re-aligning EAS priority!",
                        cur_fg, target_fg_boost
                    ),
                ));
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hardware::{BlockDeviceType, DeviceTier};

    #[test]
    fn guardian_uclamp_floor_matches_profile_and_game_state() {
        let low_end = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let flagship = DeviceTier::classify(8192, Some(BlockDeviceType::Ufs), false, false);

        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("extreme", true, Some(80), &flagship), Some(80));
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("extreme", true, None, &flagship), Some(70));
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("extreme", false, None, &flagship), Some(80));
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("performance", false, None, &flagship), Some(40));
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("performance", false, None, &low_end), Some(25));
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("balance", false, None, &flagship), Some(15));
        assert_eq!(
            SchedulerGuardian::resolve_uclamp_floor_pct_with_balance("balance", false, None, Some(0), &flagship),
            None
        );
        assert_eq!(
            SchedulerGuardian::resolve_uclamp_floor_pct_with_balance("balance", false, None, Some(40), &flagship),
            Some(25)
        );
        assert_eq!(SchedulerGuardian::resolve_uclamp_floor_pct("powersave", false, None, &flagship), None);
    }

    #[test]
    fn guardian_policy_aligns_with_device_tier_without_tug_of_war() {
        let low_end = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let flagship = DeviceTier::classify(8192, Some(BlockDeviceType::Ufs), false, false);

        for tier in [&low_end, &flagship] {
            for profile in ["balance", "performance", "extreme"] {
                let (top_boost, _, fg_boost, enforce_high_cap, threshold) =
                    SchedulerGuardian::resolve_tick_policy(profile, tier)
                        .expect("non-powersave profile must resolve policy");
                let (tier_top, _, tier_fg) = tier.stune_targets(profile);
                assert_eq!(top_boost.to_string(), tier_top);
                assert_eq!(fg_boost.to_string(), tier_fg);
                assert!((top_boost as i64) >= threshold);

                if profile == "performance" && tier.is_low_end_ram {
                    assert!(!enforce_high_cap);
                }
            }
        }

        assert!(SchedulerGuardian::resolve_tick_policy("powersave", &low_end).is_none());
        assert!(SchedulerGuardian::resolve_tick_policy("dormant", &flagship).is_none());
    }

    #[test]
    fn uclamp_nodes_stay_powerhal_cooperative_0664() {
        assert_eq!(SchedulerGuardian::uclamp_node_mode(true), 0o664);
        assert_eq!(SchedulerGuardian::uclamp_node_mode(false), 0o664);
    }
}
