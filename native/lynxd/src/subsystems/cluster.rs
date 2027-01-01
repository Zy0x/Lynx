use std::fmt::Write as FmtWrite;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicU8, Ordering};
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

#[cfg(unix)]
use std::fs;
#[cfg(unix)]
use std::os::unix::fs::PermissionsExt;

use crate::hardware::capability::{HardwareCapability, PolicyCapability};
use crate::hardware::DeviceTier;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};

static LAST_CPU_TOUCH_BOOST_MS: AtomicU64 = AtomicU64::new(0);
static IS_CPU_TOUCH_BOOSTED: AtomicBool = AtomicBool::new(false);
// 0 = powersave, 1 = balance, 2 = performance, 3 = extreme
static ACTIVE_PROFILE_TIER: AtomicU8 = AtomicU8::new(1);

#[derive(Clone)]
struct CachedTouchCluster {
    min_path: PathBuf,
    max_path: PathBuf,
    gov_path: PathBuf,
    mtk_cluster_index: usize,
    max_freq: u64,
    touch_min_hz: u64,
    touch_min_str: String,
    is_big_cluster: bool,
}

static TOUCH_CLUSTERS_CACHE: OnceLock<Vec<CachedTouchCluster>> = OnceLock::new();
static CACHED_CPU_CAP: OnceLock<crate::hardware::capability::CpuCapability> = OnceLock::new();

pub struct ClusterController;

/// Parses a cgroup `cpu.uclamp.{min,max}` value into a normalized `0.0..=100.0` percentage,
/// handling pure cgroup v2 floats (`"28.50"`), `"max"`, integer percentages (`"28"`), and
/// legacy 1024-scaled values (`"512"`).
pub(crate) fn parse_uclamp_to_pct(raw: &str, max_raw: Option<&str>) -> Option<f64> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    if trimmed.eq_ignore_ascii_case("max") {
        return Some(100.0);
    }
    let val = trimmed.parse::<f64>().ok()?;
    if !val.is_finite() {
        return None;
    }
    if trimmed.contains('.') {
        return Some(val.clamp(0.0, 100.0));
    }
    if let Some(ms) = max_raw {
        let mt = ms.trim();
        if !mt.contains('.') {
            if let Ok(max_num) = mt.parse::<f64>() {
                if max_num > 100.0 {
                    return Some(((val / max_num) * 100.0).clamp(0.0, 100.0));
                }
            }
        }
    }
    if val > 100.0 {
        Some(((val / 1024.0) * 100.0).clamp(0.0, 100.0))
    } else {
        Some(val.clamp(0.0, 100.0))
    }
}

/// Formats a `0..=100` uclamp percentage to match the target kernel node's syntax:
/// pure cgroup v2 float (`"28.00"`), integer percent (`"28"`), or legacy `0..1024`.
pub(crate) fn format_uclamp_min_for_node(
    min_ratio_pct: u32,
    cur_raw: Option<&str>,
    max_raw: Option<&str>,
    default_scale: u32,
) -> String {
    let clamped = min_ratio_pct.min(100);
    let is_float = cur_raw.is_some_and(|s| s.trim().contains('.'))
        || max_raw.is_some_and(|s| s.trim().contains('.'));
    if is_float {
        return format!("{:.2}", clamped as f64);
    }
    if let Some(ms) = max_raw {
        let mt = ms.trim();
        if mt.eq_ignore_ascii_case("max") {
            return clamped.to_string();
        }
        if let Ok(max_num) = mt.parse::<u32>() {
            if max_num > 100 {
                return ((clamped * max_num) / 100).to_string();
            }
            return clamped.to_string();
        }
    }
    if default_scale > 100 {
        ((clamped * default_scale) / 100).to_string()
    } else {
        clamped.to_string()
    }
}

fn read_uclamp_pct_from_node(path: &str) -> f64 {
    let cur = SysfsReader::read_trimmed(path).ok();
    let max_raw = Path::new(path)
        .parent()
        .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
    cur.as_deref()
        .and_then(|c| parse_uclamp_to_pct(c, max_raw.as_deref()))
        .unwrap_or(0.0)
}

fn write_uclamp_pct_to_node(path: &str, pct: u32) {
    let p = Path::new(path);
    if !p.exists() {
        return;
    }
    let cur = SysfsReader::read_trimmed(p).ok();
    let max_raw = p
        .parent()
        .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
    let payload = format_uclamp_min_for_node(pct, cur.as_deref(), max_raw.as_deref(), 100);
    let _ = SysfsWriter::write(p, payload, WriteMode::Direct);
}

/// Selects an OPP frequency from sorted `available_freqs` at fractional quantile `(num / den)`,
/// falling back to linear interpolation between `min_freq..max_freq`. Zero hardcoded SoC kHz values.
pub(crate) fn pick_opp_quantile_freq(
    available_freqs: &[u64],
    min_freq: u64,
    max_freq: u64,
    num: usize,
    den: usize,
) -> u64 {
    if !available_freqs.is_empty() {
        let idx = ((available_freqs.len().saturating_sub(1)) * num) / den.max(1);
        return available_freqs[idx];
    }
    let span = max_freq.saturating_sub(min_freq);
    min_freq + (span.saturating_mul(num as u64)) / (den.max(1) as u64)
}

/// Computes dynamic CPU touch-hold window based on hardware tier & live touch motion continuity.
pub(crate) fn touch_decay_window_ms(tier: &DeviceTier, actively_moving: bool) -> u64 {
    if actively_moving {
        if tier.is_low_end_ram || tier.is_emmc_primary {
            650
        } else {
            1200
        }
    } else if tier.is_low_end_ram || tier.is_emmc_primary {
        450
    } else {
        600
    }
}

impl ClusterController {
    /// Exposes current touch-boost window state so `SchedulerGuardian` yields cleanly during swipes.
    pub fn is_touch_boosted() -> bool {
        IS_CPU_TOUCH_BOOSTED.load(Ordering::Relaxed)
    }

    fn cached_touch_clusters() -> &'static [CachedTouchCluster] {
        TOUCH_CLUSTERS_CACHE
            .get_or_init(|| {
                let cpu = HardwareCapability::resolve_cpu();
                let tier = DeviceTier::cached_live();
                let is_single_cluster = cpu.policies.len() <= 1;

                cpu.policies
                    .into_iter()
                    .map(|pol: PolicyCapability| {
                        let is_big = !is_single_cluster
                            && (pol.index > 0
                                || pol.role.contains("Big")
                                || pol.role.contains("Performa")
                                || pol.role.contains("Prime"));
                        let (q_num, q_den) = if !is_big {
                            if is_single_cluster { (22, 100) } else { (15, 100) }
                        } else if tier.is_low_end_ram || tier.is_emmc_primary {
                            (30, 100)
                        } else {
                            (45, 100)
                        };
                        let touch_min = pick_opp_quantile_freq(
                            &pol.available_freqs,
                            pol.min_freq,
                            pol.max_freq,
                            q_num,
                            q_den,
                        );
                        let min_path = pol.path.join("scaling_min_freq");
                        let max_path = pol.path.join("scaling_max_freq");
                        let gov_path = pol.path.join("scaling_governor");
                        CachedTouchCluster {
                            min_path,
                            max_path,
                            gov_path,
                            mtk_cluster_index: pol.mtk_cluster_index,
                            max_freq: pol.max_freq,
                            touch_min_hz: touch_min,
                            touch_min_str: touch_min.to_string(),
                            is_big_cluster: is_big || is_single_cluster,
                        }
                    })
                    .collect()
            })
            .as_slice()
    }

    fn set_perm(path: &Path, mode: u32) {
        #[cfg(unix)]
        {
            let _ = fs::set_permissions(path, fs::Permissions::from_mode(mode));
        }
        #[cfg(not(unix))]
        {
            let _ = (path, mode);
        }
    }

    /// Emits the exact JSON schema expected by LynxRepository & WebUI for CPU cluster topology.
    pub fn topology_json() -> String {
        let cpu = HardwareCapability::resolve_cpu();
        let mut out = String::from("{\"clusters\":[");

        for (idx, pol) in cpu.policies.iter().enumerate() {
            if idx > 0 {
                out.push(',');
            }
            let freqs_str: Vec<String> = pol.available_freqs.iter().map(|f| f.to_string()).collect();
            let govs_str: Vec<String> = pol.available_governors.iter().map(|g| format!("\"{}\"", g)).collect();

            let _ = write!(
                out,
                "{{\"id\":{},\"role\":\"{}\",\"cpus\":\"{}\",\"cur_min\":{},\"cur_max\":{},\"cur_gov\":\"{}\",\"avail_freqs\":[{}],\"avail_govs\":[{}],\"is_locked\":{}}}",
                pol.index,
                pol.role,
                pol.related_cpus,
                pol.current_min_freq,
                pol.current_max_freq,
                pol.current_governor,
                freqs_str.join(","),
                govs_str.join(","),
                pol.is_locked
            );
        }

        out.push_str("]}");
        out
    }

    pub fn set_freq(policy_id: usize, min_khz: Option<u64>, max_khz: Option<u64>) -> Result<String, String> {
        let cpu = HardwareCapability::resolve_cpu();
        let pol = cpu
            .policies
            .iter()
            .find(|p| p.index == policy_id)
            .ok_or_else(|| format!("Error: Policy policy{} does not exist.", policy_id))?;

        let mut target_min = min_khz.unwrap_or(pol.current_min_freq).max(pol.min_freq);
        let mut target_max = max_khz.unwrap_or(pol.current_max_freq).min(pol.max_freq);
        if target_min > target_max {
            target_max = target_min;
        }

        // Snap to closest valid OPP frequency if table is present
        if !pol.available_freqs.is_empty() {
            target_min = pol
                .available_freqs
                .iter()
                .copied()
                .filter(|&f| f >= target_min)
                .min()
                .unwrap_or(pol.max_freq);
            target_max = pol
                .available_freqs
                .iter()
                .copied()
                .filter(|&f| f <= target_max)
                .max()
                .unwrap_or(pol.min_freq);
            if target_min > target_max {
                target_min = target_max;
            }
        }

        let min_path = pol.path.join("scaling_min_freq");
        let max_path = pol.path.join("scaling_max_freq");
        let was_locked = pol.is_locked;

        Self::set_perm(&min_path, 0o644);
        Self::set_perm(&max_path, 0o644);

        // Raise ceiling first to avoid kernel clamping floor
        let _ = SysfsWriter::write(&max_path, pol.max_freq.to_string(), WriteMode::ForcePermission);
        let _ = SysfsWriter::write(&min_path, target_min.to_string(), WriteMode::ForcePermission);
        let _ = SysfsWriter::write(&max_path, target_max.to_string(), WriteMode::ForcePermission);

        // Synchronize MediaTek PPM limits if present
        for ppm_max in &[
            "/proc/ppm/policy/hard_userlimit_max_cpu_freq",
            "/proc/ppm/policy/userlimit_max_cpu_freq",
        ] {
            if Path::new(ppm_max).exists() {
                let _ = SysfsWriter::write(
                    ppm_max,
                    format!("{} {}", pol.mtk_cluster_index, target_max),
                    WriteMode::ForcePermission,
                );
            }
        }
        for ppm_min in &[
            "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
            "/proc/ppm/policy/userlimit_min_cpu_freq",
        ] {
            if Path::new(ppm_min).exists() {
                let _ = SysfsWriter::write(
                    ppm_min,
                    format!("{} {}", pol.mtk_cluster_index, target_min),
                    WriteMode::ForcePermission,
                );
            }
        }
        if target_min == target_max {
            if let Some(pid) = crate::hardware::MtkHardware::resolve_ppm_policy_id("FORCE_LIMIT") {
                let _ = SysfsWriter::write("/proc/ppm/policy_status", format!("{} 0", pid), WriteMode::ForcePermission);
            }
        }

        if was_locked {
            Self::set_perm(&min_path, 0o444);
            Self::set_perm(&max_path, 0o444);
        }

        Ok(format!(
            "Cluster policy{} frequencies updated (Min: {}, Max: {}).",
            policy_id, target_min, target_max
        ))
    }

    pub fn lock_freq(policy_id: usize, min_khz: Option<u64>, max_khz: Option<u64>) -> Result<String, String> {
        let pol_dir = format!("/sys/devices/system/cpu/cpufreq/policy{}", policy_id);
        let pol_path = Path::new(&pol_dir);
        if !pol_path.is_dir() {
            return Err(format!("Error: Policy policy{} does not exist.", policy_id));
        }
        let min_path = pol_path.join("scaling_min_freq");
        let max_path = pol_path.join("scaling_max_freq");
        Self::set_perm(&min_path, 0o644);
        Self::set_perm(&max_path, 0o644);

        let _ = Self::set_freq(policy_id, min_khz, max_khz)?;

        Self::set_perm(&min_path, 0o444);
        Self::set_perm(&max_path, 0o444);

        let cur_min = SysfsReader::read_int::<u64>(&min_path).unwrap_or(0);
        let cur_max = SysfsReader::read_int::<u64>(&max_path).unwrap_or(0);
        Ok(format!(
            "Cluster policy{} frequency range locked (Min: {}, Max: {}, Read-Only Guard Enabled).",
            policy_id, cur_min, cur_max
        ))
    }

    pub fn unlock_freq(policy_id: usize) -> Result<String, String> {
        let cpu = HardwareCapability::resolve_cpu();
        let pol = cpu
            .policies
            .iter()
            .find(|p| p.index == policy_id)
            .ok_or_else(|| format!("Error: Policy policy{} does not exist.", policy_id))?;

        let min_path = pol.path.join("scaling_min_freq");
        let max_path = pol.path.join("scaling_max_freq");
        Self::set_perm(&min_path, 0o644);
        Self::set_perm(&max_path, 0o644);

        let _ = SysfsWriter::write(&max_path, pol.max_freq.to_string(), WriteMode::ForcePermission);
        let _ = SysfsWriter::write(&min_path, pol.min_freq.to_string(), WriteMode::ForcePermission);

        for ppm_node in &[
            "/proc/ppm/policy/hard_userlimit_max_cpu_freq",
            "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
            "/proc/ppm/policy/userlimit_max_cpu_freq",
            "/proc/ppm/policy/userlimit_min_cpu_freq",
        ] {
            if Path::new(ppm_node).exists() {
                let _ = SysfsWriter::write(
                    ppm_node,
                    format!("{} -1", pol.mtk_cluster_index),
                    WriteMode::ForcePermission,
                );
            }
        }
        if let Some(pid) = crate::hardware::MtkHardware::resolve_ppm_policy_id("FORCE_LIMIT") {
            let _ = SysfsWriter::write("/proc/ppm/policy_status", format!("{} 1", pid), WriteMode::ForcePermission);
        }

        Ok(format!(
            "Cluster policy{} frequency lock released (Restored Min: {}, Max: {}).",
            policy_id, pol.min_freq, pol.max_freq
        ))
    }

    pub fn set_gov(policy_id: usize, target_gov: &str) -> Result<String, String> {
        let cpu = HardwareCapability::resolve_cpu();
        let pol = cpu
            .policies
            .iter()
            .find(|p| p.index == policy_id)
            .ok_or_else(|| format!("Error: Policy policy{} does not exist.", policy_id))?;

        if !pol.available_governors.is_empty() && !pol.available_governors.iter().any(|g| g == target_gov) {
            return Err(format!(
                "Error: Governor {} is not supported on policy{}.",
                target_gov, policy_id
            ));
        }

        let gov_path = pol.path.join("scaling_governor");
        SysfsWriter::write(&gov_path, target_gov, WriteMode::ForcePermission)
            .map_err(|e| format!("Failed to set governor on policy{}: {}", policy_id, e))?;

        Ok(format!("Cluster policy{} governor set to {}.", policy_id, target_gov))
    }

    /// Sets schedutil rate limit presets across all CPU clusters.
    pub fn set_schedutil_preset(preset: &str) -> String {
        let (up_us, down_us) = match preset.to_lowercase().as_str() {
            "responsive" | "game" | "fast" => ("500", "20000"),
            "powersave" | "battery" | "slow" => ("4000", "2000"),
            _ => ("1000", "4000"), // balanced
        };

        let mut count = 0usize;
        for id in 0..16 {
            let up_path = format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/up_rate_limit_us", id);
            let down_path = format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/down_rate_limit_us", id);

            if Path::new(&up_path).exists() {
                let _ = SysfsWriter::write(&up_path, up_us, WriteMode::ForcePermission);
                count += 1;
            }
            if Path::new(&down_path).exists() {
                let _ = SysfsWriter::write(&down_path, down_us, WriteMode::ForcePermission);
                count += 1;
            }
        }

        // Also check legacy global schedutil folder
        let global_up = "/sys/devices/system/cpu/cpufreq/schedutil/up_rate_limit_us";
        let global_down = "/sys/devices/system/cpu/cpufreq/schedutil/down_rate_limit_us";
        if Path::new(global_up).exists() {
            let _ = SysfsWriter::write(global_up, up_us, WriteMode::ForcePermission);
            count += 1;
        }
        if Path::new(global_down).exists() {
            let _ = SysfsWriter::write(global_down, down_us, WriteMode::ForcePermission);
            count += 1;
        }

        format!("Schedutil preset '{}' applied (up: {}us, down: {}us, {} nodes updated).", preset, up_us, down_us, count)
    }

    /// Sub-millisecond physical touch boost notification called from touchscreen interrupt thread.
    /// Adapts dynamically to the active profile so daily Balance/Powersave taps stay ultra-frugal
    /// while Performance/Extreme profiles unleash full Big-cluster floor & uclamp responsiveness.
    pub(crate) fn resolve_balance_stune_touch_targets(is_rapid_or_moving: bool) -> (u32, u32) {
        if is_rapid_or_moving {
            (20, 10)
        } else {
            (10, 0)
        }
    }

    pub fn on_hardware_touch() {
        let prof_tier = ACTIVE_PROFILE_TIER.load(Ordering::Relaxed);
        if prof_tier == 0 {
            // Powersave: zero synthetic CPU touch-boost (let kernel schedutil scale naturally)
            return;
        }

        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        let last = LAST_CPU_TOUCH_BOOST_MS.load(Ordering::Relaxed);
        LAST_CPU_TOUCH_BOOST_MS.store(now_ms, Ordering::Relaxed);

        if now_ms.saturating_sub(last) < 40 && IS_CPU_TOUCH_BOOSTED.load(Ordering::Relaxed) {
            return; // Debounce rapid multi-finger touches within 40ms
        }

        IS_CPU_TOUCH_BOOSTED.store(true, Ordering::Relaxed);

        if prof_tier == 1 {
            // Balance (Daily Mode): Crisp, energy-frugal touch response supporting BOTH EAS schedtune
            // (tap: top-app=10 / swipe: top-app=20 + fg=10) and modern UCLAMP kernels (28% UFS / 20% Low-RAM/eMMC).
            let tier = DeviceTier::cached_live();
            let uclamp_touch = if tier.is_low_end_ram || tier.is_emmc_primary { 20 } else { 28 };
            let is_swipe = crate::daemon::TouchDetector::is_rapid_touch(180, 2)
                || crate::daemon::TouchDetector::is_touch_moving(160);
            let (stune_top, stune_fg) = Self::resolve_balance_stune_touch_targets(is_swipe);
            let cur_stune = SysfsReader::read_int::<u32>("/dev/stune/top-app/schedtune.boost").unwrap_or(0);
            if cur_stune < stune_top {
                let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.boost", stune_top.to_string(), WriteMode::Direct);
            }
            if stune_fg > 0 {
                let cur_fg = SysfsReader::read_int::<u32>("/dev/stune/foreground/schedtune.boost").unwrap_or(0);
                if cur_fg < stune_fg {
                    let _ = SysfsWriter::write("/dev/stune/foreground/schedtune.boost", stune_fg.to_string(), WriteMode::Direct);
                }
            }
            for uclamp_p in [
                "/dev/cpuctl/top-app/cpu.uclamp.min",
                "/sys/fs/cgroup/top-app/cpu.uclamp.min",
            ] {
                if Path::new(uclamp_p).exists() {
                    let cur_u = read_uclamp_pct_from_node(uclamp_p);
                    if cur_u + 0.5 < (uclamp_touch as f64) {
                        write_uclamp_pct_to_node(uclamp_p, uclamp_touch);
                    }
                }
            }
            return;
        }

        let tier = DeviceTier::cached_live();
        let (base_top, _, base_fg) = tier.stune_targets("performance");
        let base_top_val: u32 = base_top.parse().unwrap_or(20);
        let touch_boost_val = base_top_val.max(if tier.is_low_end_ram { 25 } else { 30 });

        // Exclusive upward-only top-app UI priority boost (never downgrade higher active profiles like Extreme)
        let cur_stune = SysfsReader::read_int::<u32>("/dev/stune/top-app/schedtune.boost").unwrap_or(0);
        if touch_boost_val > cur_stune {
            let _ = SysfsWriter::write(
                "/dev/stune/top-app/schedtune.boost",
                touch_boost_val.to_string(),
                WriteMode::Direct,
            );
        }
        let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.prefer_high_cap", "1", WriteMode::Direct);
        if !tier.is_low_end_ram && !tier.is_emmc_primary {
            // Lift top-app UI & RenderThread minimum capacity above Little cluster ceiling
            // during active touch/scroll on UFS >=6GB+ multi-cluster platforms (skip on low-end/eMMC like RN7).
            let (util_min, uclamp_pct) = if tier.is_mid_ram { (250u32, 25u32) } else { (450u32, 45u32) };
            if SysfsReader::read_int::<u32>("/dev/stune/top-app/schedtune.util.min").unwrap_or(0) < util_min {
                let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.util.min", util_min.to_string(), WriteMode::Direct);
            }
            for uclamp_p in [
                "/dev/cpuctl/top-app/cpu.uclamp.min",
                "/sys/fs/cgroup/top-app/cpu.uclamp.min",
            ] {
                if Path::new(uclamp_p).exists() && read_uclamp_pct_from_node(uclamp_p) + 0.5 < (uclamp_pct as f64) {
                    write_uclamp_pct_to_node(uclamp_p, uclamp_pct);
                }
            }
        }
        if SysfsReader::read_int::<u32>("/dev/stune/foreground/schedtune.boost").unwrap_or(0) < base_fg.parse::<u32>().unwrap_or(0) {
            let _ = SysfsWriter::write("/dev/stune/foreground/schedtune.boost", base_fg, WriteMode::Direct);
        }

        // Elevate discovered Big/Performance clusters upward only (respecting locks and performance governor)
        let has_ppm_min = Path::new("/proc/ppm/policy/hard_userlimit_min_cpu_freq").exists();
        for pol in Self::cached_touch_clusters() {
            if !pol.is_big_cluster {
                continue;
            }
            let is_locked = std::fs::metadata(&pol.min_path)
                .map(|m| m.permissions().readonly())
                .unwrap_or(false);
            if is_locked {
                continue;
            }
            if SysfsReader::read_trimmed(&pol.gov_path).ok().as_deref() == Some("performance") {
                continue;
            }
            let cur_min = SysfsReader::read_int::<u64>(&pol.min_path).unwrap_or(0);
            if cur_min < pol.touch_min_hz {
                let _ = SysfsWriter::write(&pol.min_path, &pol.touch_min_str, WriteMode::Direct);
                if has_ppm_min {
                    let _ = SysfsWriter::write(
                        "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
                        format!("{} {}", pol.mtk_cluster_index, pol.touch_min_str),
                        WriteMode::Direct,
                    );
                }
            }
        }
    }

    /// Autonomous CPU Cluster Dynamic Governor & Ceiling Guardian tick executed on every daemon cycle.
    /// 1. Un-clamps performance cluster scaling_max_freq only if restricted below hardware capability.
    /// 2. Decays touch boost cleanly via motion-adaptive hysteresis back to tier-appropriate baseline.
    pub fn tick_dynamic_scaler(is_screen_on: bool, current_profile: &str) {
        if current_profile == "dormant" {
            return;
        }
        let tier_code = match current_profile {
            "powersave" | "battery" => 0,
            "performance" => 2,
            "extreme" => 3,
            _ => 1,
        };
        ACTIVE_PROFILE_TIER.store(tier_code, Ordering::Relaxed);
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        // 1. Self-healing CPU ceiling & Extreme peak-floor guard across all clusters
        let clusters = Self::cached_touch_clusters();
        let has_ppm_min = Path::new("/proc/ppm/policy/hard_userlimit_min_cpu_freq").exists();
        let has_ppm_max = Path::new("/proc/ppm/policy/hard_userlimit_max_cpu_freq").exists();
        let has_ppm_user_max = Path::new("/proc/ppm/policy/userlimit_max_cpu_freq").exists();
        let is_boost_profile = matches!(current_profile, "performance" | "extreme");
        let is_daily_auto_heal = matches!(current_profile, "balance" | "balanced" | "auto");
        let thermal_throttled = std::fs::read_to_string("/dev/lynxd_status.json")
            .map(|s| s.contains("ThermalCooling") || s.contains("ThermalThrottled"))
            .unwrap_or(false);
        let mut neutralized = false;
        let mut cached_temps: Option<(f32, f32)> = None;
        for pol in clusters {
            if !is_screen_on {
                break;
            }
            if is_daily_auto_heal && !thermal_throttled {
                if let Ok(cur_max) = SysfsReader::read_int::<u64>(&pol.max_path) {
                    if cur_max > 0 && cur_max < pol.max_freq {
                        let is_locked = std::fs::metadata(&pol.max_path)
                            .map(|m| m.permissions().readonly())
                            .unwrap_or(false);
                        if !is_locked {
                            let (silicon_c, batt_c) = *cached_temps.get_or_insert_with(|| {
                                (
                                    crate::subsystems::ThermalController::max_silicon_temp_c(),
                                    Self::read_battery_temp_c(),
                                )
                            });
                            if Self::is_anomalous_max_cap(
                                pol.max_freq,
                                cur_max,
                                current_profile,
                                silicon_c,
                                batt_c,
                            ) {
                                Self::reset_policy_cooling_devices(&pol.max_path);
                                let _ = SysfsWriter::write(
                                    &pol.max_path,
                                    pol.max_freq.to_string(),
                                    WriteMode::ForcePermission,
                                );
                                if has_ppm_max {
                                    let _ = SysfsWriter::write(
                                        "/proc/ppm/policy/hard_userlimit_max_cpu_freq",
                                        format!("{} {}", pol.mtk_cluster_index, pol.max_freq),
                                        WriteMode::Direct,
                                    );
                                }
                                if has_ppm_user_max {
                                    let _ = SysfsWriter::write(
                                        "/proc/ppm/policy/userlimit_max_cpu_freq",
                                        format!("{} {}", pol.mtk_cluster_index, pol.max_freq),
                                        WriteMode::Direct,
                                    );
                                }
                            }
                        }
                    }
                }
                continue;
            }
            if !pol.is_big_cluster && current_profile != "extreme" {
                continue;
            }
            if is_boost_profile {
                if let Ok(cur_max) = SysfsReader::read_int::<u64>(&pol.max_path) {
                    if cur_max < pol.max_freq {
                        if !neutralized {
                            crate::subsystems::ThermalController::neutralize_quiet_therm();
                            neutralized = true;
                        }
                        let is_locked = std::fs::metadata(&pol.max_path)
                            .map(|m| m.permissions().readonly())
                            .unwrap_or(false);
                        if !is_locked {
                            let _ = SysfsWriter::write(&pol.max_path, pol.max_freq.to_string(), WriteMode::ForcePermission);
                        }
                        if has_ppm_max {
                            let _ = SysfsWriter::write(
                                "/proc/ppm/policy/hard_userlimit_max_cpu_freq",
                                format!("{} {}", pol.mtk_cluster_index, pol.max_freq),
                                WriteMode::Direct,
                            );
                        }
                    }
                }
                // In Extreme mode with screen ON (and NOT thermally throttled), keep every cluster pinned flat at ceiling
                if current_profile == "extreme" && !thermal_throttled {
                    if SysfsReader::read_trimmed(&pol.gov_path).ok().as_deref() != Some("performance") {
                        let _ = SysfsWriter::write(&pol.gov_path, "performance", WriteMode::ForcePermission);
                    }
                    let cur_min = SysfsReader::read_int::<u64>(&pol.min_path).unwrap_or(0);
                    if cur_min < pol.max_freq {
                        let is_locked = std::fs::metadata(&pol.min_path)
                            .map(|m| m.permissions().readonly())
                            .unwrap_or(false);
                        if !is_locked {
                            let _ = SysfsWriter::write(&pol.min_path, pol.max_freq.to_string(), WriteMode::ForcePermission);
                        }
                        if has_ppm_min {
                            let _ = SysfsWriter::write(
                                "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
                                format!("{} {}", pol.mtk_cluster_index, pol.max_freq),
                                WriteMode::Direct,
                            );
                        }
                    }
                }
            }
        }

        // 1b. Self-heal stale max-floor pinning in daily Balance/Powersave modes
        if matches!(current_profile, "balance" | "balanced" | "powersave" | "battery")
            && !IS_CPU_TOUCH_BOOSTED.load(Ordering::Relaxed)
            && !crate::subsystems::wakeup::is_wakeup_boost_active()
            && !Path::new("/dev/lynx_active_game").exists()
        {
            for pol in clusters {
                let is_locked = std::fs::metadata(&pol.min_path)
                    .map(|m| m.permissions().readonly())
                    .unwrap_or(false);
                if is_locked {
                    continue;
                }
                let cur_min = SysfsReader::read_int::<u64>(&pol.min_path).unwrap_or(0);
                let live_gov = SysfsReader::read_trimmed(&pol.gov_path).unwrap_or_default();
                if live_gov == "performance" || (pol.max_freq > 0 && cur_min >= pol.max_freq) {
                    let cpu = CACHED_CPU_CAP.get_or_init(HardwareCapability::resolve_cpu);
                    if live_gov == "performance" {
                        let avail_govs = pol
                            .gov_path
                            .parent()
                            .and_then(|p| SysfsReader::read_trimmed(p.join("scaling_available_governors")).ok())
                            .unwrap_or_default();
                        let target_gov = if avail_govs.split_whitespace().any(|g| g == "schedutil") {
                            "schedutil"
                        } else if avail_govs.split_whitespace().any(|g| g == "walt") {
                            "walt"
                        } else {
                            ""
                        };
                        if !target_gov.is_empty() {
                            let _ = SysfsWriter::write(&pol.gov_path, target_gov, WriteMode::ForcePermission);
                        }
                    }
                    Self::restore_baseline_floor(cpu, current_profile);
                    break;
                }
            }
        }

        // 2. Adaptive Touch Boost Decay (fast cooldown when idle, stretched smoothly while flinging,
        // and NEVER cancels an active Wakeup / App-Launch Burst window)
        let was_boosted = IS_CPU_TOUCH_BOOSTED.load(Ordering::Relaxed);
        if was_boosted {
            if is_screen_on && crate::subsystems::wakeup::is_wakeup_boost_active() {
                return;
            }
            let last_touch = LAST_CPU_TOUCH_BOOST_MS.load(Ordering::Relaxed);
            let tier = DeviceTier::cached_live();
            let actively_moving = crate::daemon::TouchDetector::is_touch_moving(200)
                || crate::daemon::TouchDetector::is_rapid_touch(180, 2);
            let hold_ms = touch_decay_window_ms(&tier, actively_moving);
            if !is_screen_on || now_ms.saturating_sub(last_touch) >= hold_ms {
                IS_CPU_TOUCH_BOOSTED.store(false, Ordering::Relaxed);
                let cpu = CACHED_CPU_CAP.get_or_init(HardwareCapability::resolve_cpu);
                Self::restore_baseline_floor(cpu, current_profile);
            }
        }
    }

    pub(crate) fn matches_policy_cooling_device(cdev_type: &str, related_cpus: &[u32]) -> bool {
        let low = cdev_type.trim().to_ascii_lowercase();
        if low.is_empty() || related_cpus.is_empty() {
            return false;
        }
        const FORBIDDEN: &[&str] = &[
            "sysrst", "shutdown", "rst", "battery", "chg", "charger",
            "gpu", "devfreq", "isolate", "backlight", "panel", "modem",
        ];
        if FORBIDDEN.iter().any(|tok| low.contains(tok)) {
            return false;
        }
        if let Some(cpu) = low.strip_prefix("thermal-cpufreq-").and_then(|s| s.parse::<u32>().ok()) {
            return related_cpus.contains(&cpu);
        }
        if let Some(cpu) = low.strip_prefix("cpufreq-cpu").and_then(|s| s.parse::<u32>().ok()) {
            return related_cpus.contains(&cpu);
        }
        if let Some(cpu) = low.strip_prefix("cpufreq-").and_then(|s| s.parse::<u32>().ok()) {
            return related_cpus.contains(&cpu);
        }
        if low == "cpu_adaptive" || low == "cpu-adaptive" {
            return true;
        }
        if let Some(rest) = low.strip_prefix("cpu") {
            if !rest.is_empty() && rest.bytes().all(|b| b.is_ascii_digit()) {
                if let Ok(cpu) = rest.parse::<u32>() {
                    return related_cpus.contains(&cpu);
                }
            }
        }
        false
    }

    fn reset_policy_cooling_devices(max_path: &Path) {
        let Some(policy_dir) = max_path.parent() else { return };
        let related: Vec<u32> = SysfsReader::read_trimmed(policy_dir.join("related_cpus"))
            .unwrap_or_default()
            .split_whitespace()
            .filter_map(|s| s.parse::<u32>().ok())
            .collect();
        if related.is_empty() {
            return;
        }
        for id in 0..128 {
            let cdev_dir = format!("/sys/class/thermal/cooling_device{}", id);
            let type_path = format!("{}/type", cdev_dir);
            let Ok(c_type) = SysfsReader::read_trimmed(&type_path) else {
                continue;
            };
            if !Self::matches_policy_cooling_device(&c_type, &related) {
                continue;
            }
            let min_path = format!("{}/min_state", cdev_dir);
            if SysfsReader::read_int::<i64>(&min_path).unwrap_or(0) > 0 {
                let _ = SysfsWriter::write(&min_path, "0", WriteMode::Direct);
            }
            let cur_path = format!("{}/cur_state", cdev_dir);
            if SysfsReader::read_int::<i64>(&cur_path).unwrap_or(0) > 0 {
                let _ = SysfsWriter::write(&cur_path, "0", WriteMode::Direct);
            }
        }
    }

    pub(crate) fn is_anomalous_max_cap(
        hw_max_khz: u64,
        cur_max_khz: u64,
        profile: &str,
        silicon_temp_c: f32,
        batt_temp_c: f32,
    ) -> bool {
        if hw_max_khz == 0 || cur_max_khz == 0 || cur_max_khz >= hw_max_khz {
            return false;
        }
        if matches!(profile, "powersave" | "battery" | "dormant") {
            return false;
        }
        if silicon_temp_c >= 75.0 || batt_temp_c >= 44.0 {
            return false;
        }
        let threshold = 200_000u64.max(hw_max_khz / 10);
        hw_max_khz.saturating_sub(cur_max_khz) >= threshold
    }

    fn read_battery_temp_c() -> f32 {
        SysfsReader::read_int::<i64>("/sys/class/power_supply/battery/temp")
            .ok()
            .filter(|&v| v > 0 && v < 150_000)
            .map(|v| {
                if v >= 1000 {
                    v as f32 / 1000.0
                } else {
                    v as f32 / 10.0
                }
            })
            .unwrap_or(0.0)
    }

    pub(crate) fn should_keep_max_floor_on_restore(
        target_gov: &str,
        live_gov: &str,
        current_profile: &str,
    ) -> bool {
        target_gov == "performance"
            || (live_gov == "performance" && matches!(current_profile, "performance" | "extreme"))
    }

    pub(crate) fn format_ppm_min_payload(cluster_idx: usize, target_min_hz: u64, hw_min_hz: u64) -> String {
        if target_min_hz <= hw_min_hz {
            format!("{} -1", cluster_idx)
        } else {
            format!("{} {}", cluster_idx, target_min_hz)
        }
    }

    pub fn restore_baseline_floor(cpu: &crate::hardware::capability::CpuCapability, current_profile: &str) {
        let tier = crate::hardware::DeviceTier::cached_live();
        let active_game = Path::new("/dev/lynx_active_game").exists();
        let cfg_game_min = if active_game {
            crate::state::ConfigStore::get("game_min_ratio")
                .or_else(|| crate::state::ConfigStore::get("uclamp.game_min_ratio"))
                .and_then(|s| s.parse::<u32>().ok())
                .map(|v| v.clamp(20, 100))
        } else {
            None
        };
        if active_game && matches!(current_profile, "performance" | "extreme") {
            let game_uclamp = crate::subsystems::SchedulerGuardian::resolve_uclamp_floor_pct(
                current_profile,
                true,
                cfg_game_min,
                &tier,
            )
            .unwrap_or(70);
            let game_stune = if current_profile == "extreme" {
                "55"
            } else if tier.is_low_end_ram {
                "35"
            } else {
                "50"
            };
            let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.boost", game_stune, WriteMode::Direct);
            let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.prefer_high_cap", "1", WriteMode::Direct);
            write_uclamp_pct_to_node("/dev/cpuctl/top-app/cpu.uclamp.min", game_uclamp);
            write_uclamp_pct_to_node("/sys/fs/cgroup/top-app/cpu.uclamp.min", game_uclamp);
            return;
        }
        let (target_boost, _, fg_boost) = tier.stune_targets(current_profile);
        let prefer_high = match current_profile {
            "extreme" => "1",
            "performance" => if tier.is_low_end_ram { "0" } else { "1" },
            _ => "0",
        };
        let idle_util_min = match current_profile {
            "extreme" => "250",
            "performance" => if tier.is_low_end_ram { "100" } else { "150" },
            _ => "0",
        };
        let cfg_balance_min = if matches!(current_profile, "balance" | "balanced") {
            Some(crate::subsystems::SchedulerGuardian::configured_balance_uclamp_min_pct())
        } else {
            None
        };
        let idle_uclamp_pct_val = if let Some(floor_pct) =
            crate::subsystems::SchedulerGuardian::resolve_uclamp_floor_pct_with_balance(
                current_profile,
                false,
                None,
                cfg_balance_min,
                &tier,
            )
        {
            floor_pct
        } else if let Some(prof) = crate::profile::get_profile_by_name(current_profile) {
            if matches!(current_profile, "powersave" | "dormant" | "balance" | "balanced") {
                0
            } else {
                prof.scheduler.uclamp_min_percent.min(25) as u32
            }
        } else {
            0
        };
        let fg_uclamp_pct_val: u32 = crate::subsystems::wakeup::foreground_uclamp_baseline_pct(current_profile)
            .parse()
            .unwrap_or(0);
        let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.boost", target_boost, WriteMode::Direct);
        let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.prefer_high_cap", prefer_high, WriteMode::Direct);
        let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.prefer_idle", "1", WriteMode::Direct);
        let _ = SysfsWriter::write("/dev/stune/top-app/schedtune.util.min", idle_util_min, WriteMode::Direct);
        write_uclamp_pct_to_node("/dev/cpuctl/top-app/cpu.uclamp.min", idle_uclamp_pct_val);
        write_uclamp_pct_to_node("/sys/fs/cgroup/top-app/cpu.uclamp.min", idle_uclamp_pct_val);
        write_uclamp_pct_to_node("/dev/cpuctl/foreground/cpu.uclamp.min", fg_uclamp_pct_val);
        write_uclamp_pct_to_node("/sys/fs/cgroup/foreground/cpu.uclamp.min", fg_uclamp_pct_val);
        let _ = SysfsWriter::write("/dev/stune/foreground/schedtune.boost", fg_boost, WriteMode::Direct);
        let _ = SysfsWriter::write("/dev/stune/foreground/schedtune.prefer_high_cap", "0", WriteMode::Direct);
        let bg_caps = tier.background_uclamp_max_pct(current_profile);
        for cg_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
            for (grp, pct_opt) in [
                ("background", bg_caps.map(|(bg, _)| bg)),
                ("system-background", bg_caps.map(|(_, sysbg)| sysbg)),
            ] {
                let p = format!("{}/{}/cpu.uclamp.max", cg_dir, grp);
                if Path::new(&p).exists() {
                    let val = match pct_opt {
                        Some(pct) => {
                            let cur = SysfsReader::read_trimmed(&p).ok();
                            let max_ref = std::fs::read_to_string(format!("{}/top-app/cpu.uclamp.max", cg_dir)).ok();
                            format_uclamp_min_for_node(pct, cur.as_deref(), max_ref.as_deref(), 100)
                        }
                        None => "max".to_string(),
                    };
                    let _ = SysfsWriter::write(&p, val, WriteMode::Direct);
                }
            }
        }

        if let Some(prof) = crate::profile::get_profile_by_name(current_profile) {
            let anti_heat_enabled = crate::state::ConfigStore::get("cpu.anti_heat_mode")
                .map(|s| s != "false" && s != "0")
                .unwrap_or(true);
            let has_ppm_hard_min = Path::new("/proc/ppm/policy/hard_userlimit_min_cpu_freq").exists();
            let has_ppm_user_min = Path::new("/proc/ppm/policy/userlimit_min_cpu_freq").exists();
            let total_policies = cpu.policies.len();
            for pol in &cpu.policies {
                if pol.is_locked {
                    continue;
                }
                let (target_gov, _, _, computed_min_hz, target_max_hz) =
                    crate::hardware::HardwareTranslator::resolve_policy_cpu_targets(
                        &prof,
                        pol,
                        &tier,
                        anti_heat_enabled,
                        total_policies,
                    );
                let live_gov = SysfsReader::read_trimmed(pol.path.join("scaling_governor"))
                    .unwrap_or_else(|_| pol.current_governor.clone());
                let target_min_hz = if Self::should_keep_max_floor_on_restore(target_gov, &live_gov, current_profile) {
                    target_max_hz
                } else {
                    computed_min_hz
                };
                let min_path = pol.path.join("scaling_min_freq");
                let _ = SysfsWriter::write(&min_path, target_min_hz.to_string(), WriteMode::Direct);
                let ppm_min_payload = Self::format_ppm_min_payload(
                    pol.mtk_cluster_index,
                    target_min_hz,
                    pol.min_freq,
                );
                if has_ppm_hard_min {
                    let _ = SysfsWriter::write(
                        "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
                        &ppm_min_payload,
                        WriteMode::Direct,
                    );
                }
                if has_ppm_user_min {
                    let _ = SysfsWriter::write(
                        "/proc/ppm/policy/userlimit_min_cpu_freq",
                        &ppm_min_payload,
                        WriteMode::Direct,
                    );
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::ClusterController;

    #[test]
    fn test_should_keep_max_floor_on_restore_ignores_stale_perf_gov_in_balance() {
        assert!(!ClusterController::should_keep_max_floor_on_restore("schedutil", "performance", "balance"));
        assert!(!ClusterController::should_keep_max_floor_on_restore("schedutil", "performance", "balanced"));
        assert!(!ClusterController::should_keep_max_floor_on_restore("schedutil", "performance", "powersave"));
        assert!(ClusterController::should_keep_max_floor_on_restore("performance", "schedutil", "extreme"));
        assert!(ClusterController::should_keep_max_floor_on_restore("schedutil", "performance", "extreme"));
        assert!(ClusterController::should_keep_max_floor_on_restore("schedutil", "performance", "performance"));
    }

    #[test]
    fn test_format_ppm_min_payload_releases_userlimit_at_hardware_min() {
        assert_eq!(ClusterController::format_ppm_min_payload(0, 500_000, 500_000), "0 -1");
        assert_eq!(ClusterController::format_ppm_min_payload(1, 774_000, 774_000), "1 -1");
        assert_eq!(ClusterController::format_ppm_min_payload(0, 400_000, 500_000), "0 -1");
        assert_eq!(ClusterController::format_ppm_min_payload(1, 1_169_000, 774_000), "1 1169000");
    }

    #[test]
    fn test_is_anomalous_max_cap_universal_guards() {
        // RN7 SDM660 big cluster capped at 1.747 GHz vs 2.457 GHz hardware ceiling
        assert!(ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "balance", 42.0, 34.0));
        assert!(ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "auto", 42.0, 34.0));
        // Small delta (< 10% and < 200 MHz) ignored
        assert!(!ClusterController::is_anomalous_max_cap(2_000_000, 1_900_000, "balance", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(3_200_000, 2_950_000, "balance", 42.0, 34.0));
        // Protected profiles and critical thermals respected
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "powersave", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "battery", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "dormant", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "balance", 75.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 1_747_200, "balance", 42.0, 44.0));
        // Invalid/equal readings rejected
        assert!(!ClusterController::is_anomalous_max_cap(0, 1_747_200, "balance", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 0, "balance", 42.0, 34.0));
        assert!(!ClusterController::is_anomalous_max_cap(2_457_600, 2_457_600, "balance", 42.0, 34.0));
    }

    #[test]
    fn test_matches_policy_cooling_device_safety() {
        assert!(ClusterController::matches_policy_cooling_device("thermal-cpufreq-4", &[4, 5, 6, 7]));
        assert!(ClusterController::matches_policy_cooling_device("cpufreq-cpu4", &[4, 5, 6, 7]));
        assert!(ClusterController::matches_policy_cooling_device("cpu4", &[4, 5, 6, 7]));
        assert!(ClusterController::matches_policy_cooling_device("cpu_adaptive", &[4, 5, 6, 7]));
        assert!(!ClusterController::matches_policy_cooling_device("thermal-cpufreq-0", &[4, 5, 6, 7]));
        assert!(!ClusterController::matches_policy_cooling_device("cpu-isolate4", &[4, 5, 6, 7]));
        assert!(!ClusterController::matches_policy_cooling_device("thermal-devfreq-0", &[0, 1, 2, 3]));
        assert!(!ClusterController::matches_policy_cooling_device("battery", &[4, 5, 6, 7]));
        assert!(!ClusterController::matches_policy_cooling_device("sysrst", &[4, 5, 6, 7]));
    }

    #[test]
    fn uclamp_cgroup_v2_float_and_legacy_scale_helpers() {
        use super::{format_uclamp_min_for_node, parse_uclamp_to_pct};
        assert_eq!(parse_uclamp_to_pct("0.00", Some("max")), Some(0.0));
        assert_eq!(parse_uclamp_to_pct("28.50", Some("max")), Some(28.5));
        assert_eq!(parse_uclamp_to_pct("max", Some("max")), Some(100.0));
        assert_eq!(parse_uclamp_to_pct("512", Some("1024")), Some(50.0));
        assert_eq!(parse_uclamp_to_pct("25", Some("100")), Some(25.0));

        assert_eq!(format_uclamp_min_for_node(28, Some("0.00"), Some("max"), 100), "28.00");
        assert_eq!(format_uclamp_min_for_node(140, Some("0.00"), Some("max"), 100), "100.00");
        assert_eq!(format_uclamp_min_for_node(28, Some("0"), Some("max"), 100), "28");
        assert_eq!(format_uclamp_min_for_node(50, Some("0"), Some("1024"), 1024), "512");
    }
}

