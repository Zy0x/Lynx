use std::fmt::Write as FmtWrite;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicU8, Ordering};
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

use crate::daemon::foreground::rules::{AppCategory, ForegroundApp};
use crate::hardware::capability::{GpuCapability, GpuDriver, HardwareCapability};
use crate::hardware::detector::ScoreBoard;
use crate::hardware::DeviceTier;
use crate::state::device_state::WorkloadLevel;
use crate::state::ConfigStore;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub enum DynamicGpuState {
    Idle = 0,  // Tier 0: Lowest OPP (idle floor) - Stationary / Reading / Deep Sleep
    Light = 1, // Tier 1: Light OPP (~25-30% quantile) - Single tap, photo preview, light UI
    Fluid = 2, // Tier 2: Fluid OPP (~50% quantile) - Continuous scroll, rapid fling, video
    Peak = 3,  // Tier 3: Peak OPP (100% quantile) - Heavy 3D games, sustained high load
}

static CURRENT_SCALER_STATE: AtomicU8 = AtomicU8::new(0); // 0 = Idle, 1 = Light, 2 = Fluid, 3 = Peak
static LAST_TOUCH_BOOST_MS: AtomicU64 = AtomicU64::new(0);
static LAST_PEAK_MS: AtomicU64 = AtomicU64::new(0);
static LAST_FLUID_MS: AtomicU64 = AtomicU64::new(0);
static LAST_LIGHT_MS: AtomicU64 = AtomicU64::new(0);
static SMOOTHED_COMPUTE_PCT: AtomicU64 = AtomicU64::new(0);
static LAST_LOCK_CHECK_MS: AtomicU64 = AtomicU64::new(0);
static IS_GPU_LOCKED_CACHED: AtomicBool = AtomicBool::new(false);
static ACTIVE_PROFILE_IS_EXTREME: AtomicBool = AtomicBool::new(false);
static ACTIVE_WORKLOAD_IS_HEAVY: AtomicBool = AtomicBool::new(false);
static ACTIVE_GAME_PEAK_LOCK: AtomicBool = AtomicBool::new(false);
static SCREEN_IS_ON: AtomicBool = AtomicBool::new(true);
static SCREEN_OFF_IDLE_APPLIED: AtomicBool = AtomicBool::new(false);
// 0 = powersave, 1 = balance, 2 = performance, 3 = extreme
static ACTIVE_GPU_PROFILE_TIER: AtomicU8 = AtomicU8::new(1);

fn cached_gpu_vendor() -> crate::hardware::detector::Vendor {
    static CACHED_VENDOR: OnceLock<crate::hardware::detector::Vendor> = OnceLock::new();
    *CACHED_VENDOR.get_or_init(|| ScoreBoard::evaluate().0)
}

struct SocThermalSensor {
    temp_path: PathBuf,
    passive_trip_c: Option<f32>,
}

/// Resolves a silicon throttle reference temperature (°C) from a thermal zone's trip points.
/// - Prefers the lowest valid `passive` trip in `[55, 115]°C` (standard Linux / Qualcomm / Exynos).
/// - On MediaTek and kernels exposing only `active` trips (e.g., `mtktscpu` with `117/68/56°C active`
///   where lower trips are daemon polling/ATM hooks), uses the highest `active` trip in `[75, 120]°C`
///   capped to a safe silicon reference (`<= 103°C`) so `103 - 8 = 95°C` guards overheating without
///   false-throttling normal `78–92°C` die gaming temps.
pub(crate) fn resolve_thermal_trip_c(trips: &[(f32, &str)]) -> Option<f32> {
    let mut min_passive: Option<f32> = None;
    let mut max_active: Option<f32> = None;

    for &(t_c, t_type) in trips {
        let ty = t_type.to_lowercase();
        if ty.contains("passive") && (55.0..=115.0).contains(&t_c) {
            min_passive = Some(match min_passive {
                Some(prev) => prev.min(t_c),
                None => t_c,
            });
        } else if ty.contains("active") && (75.0..=120.0).contains(&t_c) {
            max_active = Some(match max_active {
                Some(prev) => prev.max(t_c),
                None => t_c,
            });
        }
    }

    min_passive.or_else(|| max_active.map(|t| t.min(103.0)))
}

/// Computes the SoC die temperature ceiling (°C) above which GPU Peak steps down to Fluid
/// (or stationary UI drops to Idle). Avoids unrealistically low fallback ceilings on junction sensors.
pub(crate) fn compute_soc_thermal_ceiling_c(trip_c: Option<f32>, margin_from_trip: f32) -> f32 {
    trip_c
        .map(|t| (t - margin_from_trip).max(52.0))
        .unwrap_or(if margin_from_trip > 10.0 { 82.0 } else { 92.0 })
}

/// Discovers the device's physical GPU/SoC thermal zone and its kernel throttle trip point once,
/// completely free of device-specific paths or hardcoded thermal zone IDs.
fn cached_soc_thermal_sensor() -> Option<&'static SocThermalSensor> {
    static SENSOR: OnceLock<Option<SocThermalSensor>> = OnceLock::new();
    SENSOR
        .get_or_init(|| {
            let mut best_gpu: Option<(PathBuf, Option<f32>)> = None;
            let mut best_soc: Option<(PathBuf, Option<f32>)> = None;

            for id in 0..96 {
                let tz_dir = PathBuf::from(format!("/sys/class/thermal/thermal_zone{}", id));
                if !tz_dir.is_dir() {
                    continue;
                }
                let Ok(ztype_raw) = SysfsReader::read_trimmed(tz_dir.join("type")) else {
                    continue;
                };
                let ztype = ztype_raw.to_lowercase();
                let is_gpu_zone = ztype.contains("gpu") || ztype.contains("g3d") || ztype.contains("gpuss");
                let is_soc_zone = ztype.contains("soc")
                    || ztype.contains("tsens")
                    || ztype.contains("mtktscpu")
                    || ztype.contains("cpuss")
                    || ztype.contains("cpu-1-")
                    || ztype.contains("ap_ntc");
                if !is_gpu_zone && !is_soc_zone {
                    continue;
                }
                let temp_path = tz_dir.join("temp");
                if !temp_path.exists() {
                    continue;
                }

                // Collect valid trip points (both passive and active) from kernel DT thermal zone
                let mut parsed_trips: Vec<(f32, String)> = Vec::new();
                for tid in 0..8 {
                    let tp = tz_dir.join(format!("trip_point_{}_temp", tid));
                    if let Ok(raw_t) = SysfsReader::read_int::<i64>(&tp) {
                        let t_c = if raw_t.abs() > 1000 {
                            raw_t as f32 / 1000.0
                        } else if raw_t.abs() > 150 {
                            raw_t as f32 / 10.0
                        } else {
                            raw_t as f32
                        };
                        if (50.0..=125.0).contains(&t_c) {
                            let trip_type = SysfsReader::read_trimmed(tz_dir.join(format!("trip_point_{}_type", tid)))
                                .unwrap_or_else(|_| "passive".to_string());
                            parsed_trips.push((t_c, trip_type));
                        }
                    }
                }
                let trip_refs: Vec<(f32, &str)> = parsed_trips
                    .iter()
                    .map(|(t, ty)| (*t, ty.as_str()))
                    .collect();
                let passive_trip = resolve_thermal_trip_c(&trip_refs);

                if is_gpu_zone && best_gpu.is_none() {
                    best_gpu = Some((temp_path, passive_trip));
                } else if is_soc_zone && best_soc.is_none() {
                    best_soc = Some((temp_path, passive_trip));
                }
            }

            best_gpu.or(best_soc).map(|(temp_path, passive_trip_c)| SocThermalSensor {
                temp_path,
                passive_trip_c,
            })
        })
        .as_ref()
}

fn read_sensor_celsius(path: &Path) -> Option<f32> {
    let raw = SysfsReader::read_int::<i64>(path).ok()?;
    let c = if raw.abs() > 1000 {
        raw as f32 / 1000.0
    } else if raw.abs() > 150 {
        raw as f32 / 10.0
    } else {
        raw as f32
    };
    if (-10.0..=150.0).contains(&c) { Some(c) } else { None }
}

/// Computes normalized effective compute demand (%) proportional to the GPU's own peak OPP,
/// scaling cleanly across any mobile GPU clock range (e.g. 400 MHz entry Mali to 1400 MHz flagship).
pub(crate) fn normalized_gpu_compute_pct(cur_freq_mhz: u64, max_freq_mhz: u64, load_pct: u32) -> u64 {
    let capped_load = (load_pct as u64).min(100);
    if max_freq_mhz == 0 {
        return capped_load;
    }
    ((cur_freq_mhz.min(max_freq_mhz) * capped_load) / max_freq_mhz).min(100)
}

pub struct GpuController;

impl GpuController {
    fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) {
        let p = path.as_ref();
        if p.exists() {
            let _ = SysfsWriter::write(p, val, WriteMode::ForcePermission);
        }
    }

    /// Emits the exact JSON schema expected by LynxRepository & WebUI for GPU telemetry & capabilities.
    pub fn info_json() -> String {
        let (vendor, _) = ScoreBoard::evaluate();
        let gpu = HardwareCapability::resolve_gpu(vendor);

        let freqs_str: Vec<String> = gpu.available_freqs_mhz.iter().map(|f| f.to_string()).collect();
        let govs_str: Vec<String> = gpu.available_governors.iter().map(|g| format!("\"{}\"", g)).collect();

        let cfg_locked = ConfigStore::get("gpu.is_locked").unwrap_or_default() == "true";
        let locked_freq: u64 = ConfigStore::get("gpu.locked_freq_mhz")
            .and_then(|s| s.parse().ok())
            .unwrap_or(0);

        let (final_min, final_max, is_locked) = if cfg_locked && locked_freq > 0 {
            let snapped = gpu.snap_freq_mhz(locked_freq);
            (snapped, snapped, true)
        } else if gpu.min_freq_mhz > 0 && gpu.min_freq_mhz == gpu.max_freq_mhz {
            (gpu.min_freq_mhz, gpu.max_freq_mhz, true)
        } else {
            (gpu.min_freq_mhz, gpu.max_freq_mhz, false)
        };

        let mut out = String::new();
        let _ = write!(
            out,
            "{{\"vendor\":\"{}\",\"platform\":\"{}\",\"cur_freq\":{},\"cur_mhz\":{},\"min_freq\":{},\"min_mhz\":{},\"max_freq\":{},\"max_mhz\":{},\"cur_gov\":\"{}\",\"load\":{},\"busy\":{},\"boost\":{},\"is_locked\":{},\"avail_freqs\":[{}],\"avail_govs\":[{}]}}",
            gpu.vendor_name,
            gpu.platform_tag,
            gpu.cur_freq_mhz,
            gpu.cur_freq_mhz,
            final_min,
            final_min,
            final_max,
            final_max,
            gpu.cur_governor,
            gpu.load_pct,
            gpu.load_pct,
            gpu.boost_level,
            is_locked,
            freqs_str.join(","),
            govs_str.join(",")
        );
        out
    }

    fn detect_unit_mult(primary: &Path, secondary: Option<&Path>) -> u64 {
        let raw = SysfsReader::read_trimmed(primary)
            .ok()
            .or_else(|| secondary.and_then(|s| SysfsReader::read_trimmed(s).ok()));
        if let Some(txt) = raw {
            if txt.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000_000) {
                return 1_000_000;
            }
            if txt.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000) {
                return 1_000;
            }
            if txt.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 0) {
                return 1;
            }
        }
        1_000_000
    }

    /// Clears the game peak-lock flag when leaving Game Mode even while staying in Performance.
    pub fn clear_game_peak_lock() {
        ACTIVE_GAME_PEAK_LOCK.store(false, Ordering::Relaxed);
    }

    /// Resets dynamic GPU scaler flags synchronously on profile switch so Extreme/Game peak locks cannot leak into Balance/Powersave.
    pub fn reset_dynamic_state_for_profile(profile_name: &str) {
        let tier = match profile_name {
            "extreme" => 3,
            "performance" => 2,
            "powersave" | "dormant" => 0,
            _ => 1,
        };
        ACTIVE_GPU_PROFILE_TIER.store(tier, Ordering::Relaxed);
        ACTIVE_PROFILE_IS_EXTREME.store(tier == 3, Ordering::Relaxed);
        if tier < 2 {
            ACTIVE_GAME_PEAK_LOCK.store(false, Ordering::Relaxed);
            ACTIVE_WORKLOAD_IS_HEAVY.store(false, Ordering::Relaxed);
            CURRENT_SCALER_STATE.store(0, Ordering::Relaxed);
        }
    }

    pub fn set_freq(min_mhz: u64, max_mhz: Option<u64>) -> String {
        Self::set_freq_internal(min_mhz, max_mhz, true)
    }

    /// Applies runtime GPU frequency bounds without overwriting persistent user preferences in `config.json`.
    pub fn apply_freq_ephemeral(min_mhz: u64, max_mhz: Option<u64>) -> String {
        Self::set_freq_internal(min_mhz, max_mhz, false)
    }

    fn set_freq_internal(min_mhz: u64, max_mhz: Option<u64>, persist_config: bool) -> String {
        let mut target_min = min_mhz;
        let mut target_max = max_mhz.unwrap_or(min_mhz);
        if target_min > target_max {
            std::mem::swap(&mut target_min, &mut target_max);
        }

        let (vendor, _) = ScoreBoard::evaluate();
        let gpu = HardwareCapability::resolve_gpu(vendor);

        let unit_mult: u64 = if let Ok(avail_str) = SysfsReader::read_trimmed("/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies")
            .or_else(|_| SysfsReader::read_trimmed("/sys/class/kgsl/kgsl-3d0/devfreq/available_frequencies")) {
            if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000_000) {
                1_000_000
            } else if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000) {
                1_000
            } else {
                1
            }
        } else {
            1_000_000
        };

        if target_min == 0 && target_max == 0 {
            if persist_config {
                let _ = ConfigStore::set_batch(&[
                    ("gpu.is_locked".to_string(), "false".to_string(), Some("bool".to_string())),
                    ("gpu.locked_freq_mhz".to_string(), "0".to_string(), Some("val".to_string())),
                    ("gpu.min_freq_mhz".to_string(), "0".to_string(), Some("val".to_string())),
                    ("gpu.max_freq_mhz".to_string(), "0".to_string(), Some("val".to_string())),
                ]);
            }

            match gpu.driver {
                GpuDriver::QcomKgsl => {
                    let min_f = gpu.idle_opp().map(|e| e.freq_mhz).unwrap_or(gpu.min_freq_mhz);
                    let max_f = gpu.peak_opp().map(|e| e.freq_mhz).unwrap_or(gpu.max_freq_mhz);
                    let lowest_idx = gpu.num_pwrlevels.saturating_sub(1);
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", lowest_idx.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0");
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", lowest_idx.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", min_f.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_clock_mhz", max_f.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", "0");
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/max_freq", (max_f * unit_mult).to_string());
                    return "Adreno GPU clock reset to Auto DVFS.".to_string();
                }
                GpuDriver::MtkGed | GpuDriver::MtkGpufreq => {
                    crate::hardware::mtk::MtkHardware::restore_orig_gpu_max_khz();
                    Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", "0");
                    Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", "0");
                    if let Some(min_opp) = gpu.idle_opp() {
                        Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", min_opp.freq_khz.to_string());
                        Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", min_opp.freq_khz.to_string());
                        Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", min_opp.index.to_string());
                    }
                    if let Some(max_opp) = gpu.peak_opp() {
                        let safe_upbound_khz = crate::hardware::mtk::MtkHardware::capture_orig_gpu_max_khz()
                            .map(|orig| max_opp.freq_khz.min(orig))
                            .unwrap_or(max_opp.freq_khz);
                        Self::write_opt("/sys/module/ged/parameters/gpu_cust_upbound_freq", safe_upbound_khz.to_string());
                        Self::write_opt("/sys/kernel/ged/hal/custom_upbound_gpu_freq", max_opp.index.to_string());
                    }
                    return "MediaTek Mali GPU clock reset to Auto DVFS (0).".to_string();
                }
                GpuDriver::GenericDevfreq => {
                    if let (Some(ref devpath), Some(lowest), Some(highest)) = (
                        &gpu.devfreq_path,
                        gpu.idle_opp(),
                        gpu.peak_opp(),
                    ) {
                        let mult = Self::detect_unit_mult(
                            &devpath.join("available_frequencies"),
                            Some(&devpath.join("cur_freq")),
                        );
                        Self::write_opt(devpath.join("min_freq"), (lowest.freq_mhz * mult).to_string());
                        Self::write_opt(devpath.join("max_freq"), (highest.freq_mhz * mult).to_string());
                    }
                    return "Devfreq GPU clock reset to Auto DVFS.".to_string();
                }
                GpuDriver::Unsupported => return "GPU frequency control is not exposed on this kernel.".to_string(),
            }
        }

        // Snap to real hardware OPP frequencies if available
        if !gpu.available_freqs_mhz.is_empty() {
            target_min = gpu
                .available_freqs_mhz
                .iter()
                .copied()
                .filter(|&f| f >= target_min)
                .min()
                .unwrap_or(*gpu.available_freqs_mhz.last().unwrap());
            target_max = gpu
                .available_freqs_mhz
                .iter()
                .copied()
                .filter(|&f| f <= target_max)
                .max()
                .unwrap_or(*gpu.available_freqs_mhz.first().unwrap());
            if target_min > target_max {
                target_min = target_max;
            }
        }

        let is_locked = target_min == target_max;
        if persist_config {
            let _ = ConfigStore::set_batch(&[
                ("gpu.is_locked".to_string(), is_locked.to_string(), Some("bool".to_string())),
                ("gpu.locked_freq_mhz".to_string(), if is_locked { target_max.to_string() } else { "0".to_string() }, Some("val".to_string())),
                ("gpu.min_freq_mhz".to_string(), target_min.to_string(), Some("val".to_string())),
                ("gpu.max_freq_mhz".to_string(), target_max.to_string(), Some("val".to_string())),
            ]);
        }

        match gpu.driver {
            GpuDriver::QcomKgsl => {
                let max_gpuclk_mult = Self::detect_unit_mult(
                    Path::new("/sys/class/kgsl/kgsl-3d0/max_gpuclk"),
                    Some(Path::new("/sys/class/kgsl/kgsl-3d0/gpuclk")),
                );
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_clock_mhz", target_max.to_string());
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", target_min.to_string());
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_gpuclk", (target_max * max_gpuclk_mult).to_string());
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", "0");
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/max_freq", (target_max * unit_mult).to_string());
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", (target_min * unit_mult).to_string());

                if let Ok(entries) = std::fs::read_dir("/sys/class/devfreq") {
                    for entry in entries.flatten() {
                        let path = entry.path();
                        if path.to_string_lossy().contains("kgsl") {
                            Self::write_opt(path.join("min_freq"), "0");
                            Self::write_opt(path.join("max_freq"), (target_max * unit_mult).to_string());
                            Self::write_opt(path.join("min_freq"), (target_min * unit_mult).to_string());
                        }
                    }
                }

                let mut freqs_desc = gpu.available_freqs_mhz.clone();
                freqs_desc.sort_unstable_by(|a, b| b.cmp(a));
                freqs_desc.dedup();

                if !freqs_desc.is_empty() {
                    let lowest_idx = freqs_desc.len() - 1;
                    let max_pwr_idx = freqs_desc.iter().position(|&f| f <= target_max).unwrap_or(0);
                    let min_pwr_idx = freqs_desc.iter().rposition(|&f| f >= target_min).unwrap_or(lowest_idx);
                    let safe_min_pwr = min_pwr_idx.max(max_pwr_idx);

                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", lowest_idx.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", max_pwr_idx.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", safe_min_pwr.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", max_pwr_idx.to_string());
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
                    Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                }
                format!("Adreno GPU clock set to {} - {} MHz.", target_min, target_max)
            }
            GpuDriver::MtkGed | GpuDriver::MtkGpufreq => {
                let min_khz = target_min * 1000;
                let max_khz = target_max * 1000;

                // Release kernel KIR_LYNX_OC ceiling dynamically above captured boot default
                let base_khz = crate::hardware::mtk::MtkHardware::capture_orig_gpu_max_khz().unwrap_or(max_khz);
                Self::write_opt("/proc/lynx/gpu_max_khz", max_khz.max(base_khz).to_string());

                if target_min == target_max {
                    Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", max_khz.to_string());
                    Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", max_khz.to_string());
                } else {
                    Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", "0");
                    Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", "0");
                }

                if let Some(min_opp) = gpu.opp_table.iter().min_by_key(|e| (e.freq_mhz as i64 - target_min as i64).abs()) {
                    Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", min_opp.index.to_string());
                }
                if let Some(max_opp) = gpu.opp_table.iter().min_by_key(|e| (e.freq_mhz as i64 - target_max as i64).abs()) {
                    Self::write_opt("/sys/kernel/ged/hal/custom_upbound_gpu_freq", max_opp.index.to_string());
                }

                Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", min_khz.to_string());
                Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", min_khz.to_string());

                Self::write_opt("/sys/module/ged/parameters/gpu_cust_upbound_freq", max_khz.to_string());
                format!("MediaTek Mali GPU clock set to {} - {} MHz.", target_min, target_max)
            }
            GpuDriver::GenericDevfreq => {
                if let Some(ref devpath) = gpu.devfreq_path {
                    let mult = Self::detect_unit_mult(
                        &devpath.join("available_frequencies"),
                        Some(&devpath.join("cur_freq")),
                    );
                    Self::write_opt(devpath.join("min_freq"), (target_min * mult).to_string());
                    Self::write_opt(devpath.join("max_freq"), (target_max * mult).to_string());
                }
                if Path::new("/sys/kernel/gpu/gpu_min_clock").exists() {
                    let g_mult = Self::detect_unit_mult(
                        Path::new("/sys/kernel/gpu/gpu_max_clock"),
                        Some(Path::new("/sys/kernel/gpu/gpu_min_clock")),
                    );
                    Self::write_opt("/sys/kernel/gpu/gpu_min_clock", (target_min * g_mult).to_string());
                    Self::write_opt("/sys/kernel/gpu/gpu_max_clock", (target_max * g_mult).to_string());
                }
                format!("Devfreq GPU clock set to {} - {} MHz.", target_min, target_max)
            }
            GpuDriver::Unsupported => "GPU frequency control is not exposed on this kernel.".to_string(),
        }
    }

    pub fn set_gov(target_gov: &str) -> String {
        let (vendor, _) = ScoreBoard::evaluate();
        let gpu = HardwareCapability::resolve_gpu(vendor);

        match gpu.driver {
            GpuDriver::QcomKgsl => {
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/governor", target_gov);
                format!("Qualcomm Adreno GPU governor set to {}.", target_gov)
            }
            GpuDriver::MtkGed | GpuDriver::MtkGpufreq => {
                if let Some(ref devpath) = gpu.devfreq_path {
                    Self::write_opt(devpath.join("governor"), target_gov);
                    format!("MediaTek Devfreq GPU governor set to {}.", target_gov)
                } else {
                    let clean_gov = target_gov.strip_prefix("ged_mode_").unwrap_or(target_gov);
                    Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", clean_gov);
                    format!("MediaTek GED GPU loading mode set to {}.", clean_gov)
                }
            }
            GpuDriver::GenericDevfreq => {
                if let Some(ref devpath) = gpu.devfreq_path {
                    Self::write_opt(devpath.join("governor"), target_gov);
                }
                format!("Devfreq GPU governor set to {}.", target_gov)
            }
            GpuDriver::Unsupported => "GPU governor control is not exposed on this kernel.".to_string(),
        }
    }

    pub fn set_boost(level: u32) -> String {
        let lvl = level.min(3);
        if Path::new("/sys/class/kgsl/kgsl-3d0").is_dir() {
            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost", lvl.to_string());
            Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", lvl.to_string());
            return format!("Adreno GPU boost set to {}.", lvl);
        }
        let flag = if lvl > 0 { "1" } else { "0" };
        Self::write_opt("/sys/module/ged/parameters/boost_amp", lvl.to_string());
        Self::write_opt("/sys/module/ged/parameters/ged_boost_enable", flag);
        Self::write_opt("/sys/module/ged/parameters/boost_gpu_enable", flag);
        Self::write_opt("/sys/module/ged/parameters/enable_gpu_boost", flag);
        Self::write_opt("/sys/module/ged/parameters/ged_smart_boost", flag);
        format!("MediaTek GED GPU boost set to level {}.", lvl)
    }

    fn is_soc_thermally_hot(batt_temp_c: f32, margin_from_passive: f32, batt_fallback_c: f32) -> bool {
        if batt_temp_c >= batt_fallback_c {
            return true;
        }
        if let Some(sensor) = cached_soc_thermal_sensor() {
            if let Some(die_c) = read_sensor_celsius(&sensor.temp_path) {
                let ceiling = compute_soc_thermal_ceiling_c(sensor.passive_trip_c, margin_from_passive);
                if die_c >= ceiling {
                    return true;
                }
            }
        }
        false
    }

    /// Immediate sub-1ms hardware touch boost notification triggered by TouchDetector thread.
    /// Performs zero disk reads (`config.json` / sysfs crawls) by reading cached atomic state.
    pub fn on_hardware_touch() {
        if !SCREEN_IS_ON.load(Ordering::Relaxed) || IS_GPU_LOCKED_CACHED.load(Ordering::Relaxed) {
            return;
        }
        let prof_tier = ACTIVE_GPU_PROFILE_TIER.load(Ordering::Relaxed);
        if prof_tier == 0 {
            return; // Powersave: zero synthetic GPU touch boost
        }

        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        let is_extreme = ACTIVE_PROFILE_IS_EXTREME.load(Ordering::Relaxed);
        let is_heavy = ACTIVE_WORKLOAD_IS_HEAVY.load(Ordering::Relaxed);
        let is_kinetic = crate::daemon::TouchDetector::is_touch_moving(120)
            || crate::daemon::TouchDetector::is_rapid_touch(160, 2);

        // Balance: single taps (e.g. keyboard typing) wake cleanly to frugal Light OPP (~30% quantile)
        // and only promote to Fluid (~50% quantile) on active kinetic scroll/fling or heavy load.
        // Performance/Extreme: instant Fluid promotion on every touch.
        let target_state = if prof_tier >= 2 || is_extreme || is_heavy || is_kinetic {
            DynamicGpuState::Fluid
        } else {
            DynamicGpuState::Light
        };

        let last = LAST_TOUCH_BOOST_MS.load(Ordering::Relaxed);
        let current = CURRENT_SCALER_STATE.load(Ordering::Relaxed);
        if now_ms.saturating_sub(last) < 40 && current >= (target_state as u8) {
            return;
        }
        LAST_TOUCH_BOOST_MS.store(now_ms, Ordering::Relaxed);

        if current < (target_state as u8) {
            let vendor = cached_gpu_vendor();
            let gpu = HardwareCapability::sample_gpu_fast(vendor);
            if gpu.is_supported && !gpu.opp_table.is_empty() {
                let target_u8 = target_state as u8;
                CURRENT_SCALER_STATE.store(target_u8, Ordering::Relaxed);
                if target_state == DynamicGpuState::Fluid {
                    LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                    LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                } else if target_state == DynamicGpuState::Light {
                    LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                }
                Self::apply_state_hardware(&gpu, target_state);
            }
        }
    }

    /// Autonomous Universal Multi-Factor Dynamic GPU Governor tick executed on every daemon cycle.
    pub fn tick_dynamic_scaler(
        workload: WorkloadLevel,
        temp_c: f32,
        active_profile: &str,
        is_screen_on: bool,
        multitasking_active: bool,
        fg_app: Option<&ForegroundApp>,
    ) {
        SCREEN_IS_ON.store(is_screen_on, Ordering::Relaxed);
        ACTIVE_PROFILE_IS_EXTREME.store(active_profile == "extreme", Ordering::Relaxed);
        ACTIVE_WORKLOAD_IS_HEAVY.store(workload == WorkloadLevel::Heavy, Ordering::Relaxed);
        let tier_code = match active_profile {
            "dormant" => 0,
            "powersave" | "battery" => 0,
            "performance" => 2,
            "extreme" => 3,
            _ => 1,
        };
        ACTIVE_GPU_PROFILE_TIER.store(tier_code, Ordering::Relaxed);
        if active_profile == "dormant" {
            return;
        }

        // When screen is OFF, drop directly to Idle BEFORE reading flash ConfigStore or probing GPUs.
        if !is_screen_on {
            if !SCREEN_OFF_IDLE_APPLIED.swap(true, Ordering::Relaxed)
                || CURRENT_SCALER_STATE.load(Ordering::Relaxed) != 0
            {
                let vendor = cached_gpu_vendor();
                let gpu = HardwareCapability::sample_gpu_fast(vendor);
                if gpu.is_supported && !gpu.opp_table.is_empty() {
                    CURRENT_SCALER_STATE.store(0, Ordering::Relaxed);
                    Self::apply_state_hardware(&gpu, DynamicGpuState::Idle);
                }
            }
            return;
        }
        SCREEN_OFF_IDLE_APPLIED.store(false, Ordering::Relaxed);

        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        // Refresh lock flag from config store at most once every 3s (zero eMMC read churn on 250ms ticks)
        let last_lock_check = LAST_LOCK_CHECK_MS.load(Ordering::Relaxed);
        let is_locked = if now_ms.saturating_sub(last_lock_check) >= 3000 {
            LAST_LOCK_CHECK_MS.store(now_ms, Ordering::Relaxed);
            let locked = ConfigStore::get("gpu.is_locked")
                .map(|v| v == "true" || v == "1")
                .unwrap_or(false);
            IS_GPU_LOCKED_CACHED.store(locked, Ordering::Relaxed);
            locked
        } else {
            IS_GPU_LOCKED_CACHED.load(Ordering::Relaxed)
        };
        if is_locked {
            return;
        }

        let vendor = cached_gpu_vendor();
        let gpu = HardwareCapability::sample_gpu_fast(vendor);
        if !gpu.is_supported || gpu.opp_table.is_empty() {
            return;
        }

        let tier = DeviceTier::cached_live();
        let normalized_pct = normalized_gpu_compute_pct(gpu.cur_freq_mhz, gpu.max_freq_mhz, gpu.load_pct);
        let is_active_game = fg_app
            .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
            .unwrap_or(false);

        // Step 1: Base State Resolution from Profile, Workload, Normalized GPU Demand & Touch Dynamics
        let mut target_state = if active_profile == "extreme" {
            DynamicGpuState::Peak
        } else if active_profile == "powersave" {
            DynamicGpuState::Idle
        } else if active_profile == "performance" {
            let is_rapid = crate::daemon::TouchDetector::is_rapid_touch(160, 2);
            let is_moving = crate::daemon::TouchDetector::is_touch_moving(450);
            let is_touch = crate::daemon::TouchDetector::is_touch_recent(450);
            let is_media = fg_app.map(|a| a.category == AppCategory::Media).unwrap_or(false);

            // Keep active Game/Benchmark sessions pinned to Peak in performance mode (subject to
            // Step 2's 47.5C battery / thermal guard) so mid-combat DVFS drops (e.g. 1004 -> 689 MHz
            // during turn-based pauses or 30 FPS pacing) never cause frame-time spikes on sudden bursts.
            if is_active_game
                || workload == WorkloadLevel::Heavy
                || gpu.load_pct > 75
                || normalized_pct > 62
            {
                DynamicGpuState::Peak
            } else if workload == WorkloadLevel::Moderate
                || is_moving
                || is_rapid
                || gpu.load_pct > 35
                || normalized_pct > 32
            {
                DynamicGpuState::Fluid
            } else if is_touch || is_media || gpu.load_pct > 20 || normalized_pct > 18 {
                DynamicGpuState::Light
            } else if tier.is_low_end_ram || tier.is_emmc_primary {
                // Stationary reading/idle UI drops cleanly to Idle floor (0ms wake on touch)
                DynamicGpuState::Idle
            } else {
                DynamicGpuState::Light
            }
        } else {
            // Balance profile: Universal 4-Tier Normalized Percentage Multi-Factor Decision
            let is_rapid = crate::daemon::TouchDetector::is_rapid_touch(150, 3);
            let is_moving = crate::daemon::TouchDetector::is_touch_moving(400);
            let is_touch = crate::daemon::TouchDetector::is_touch_recent(350);
            let _is_finger_down = crate::daemon::TouchDetector::is_finger_down();
            let is_kinetic_motion = crate::daemon::TouchDetector::is_touch_recent(600)
                || crate::daemon::TouchDetector::is_touch_moving(600);

            let effective_calc = if is_touch || is_rapid || is_moving {
                SMOOTHED_COMPUTE_PCT.store(normalized_pct, Ordering::Relaxed);
                normalized_pct
            } else {
                let prev = SMOOTHED_COMPUTE_PCT.load(Ordering::Relaxed);
                let smoothed = if prev == 0 {
                    normalized_pct
                } else {
                    (prev * 2 + normalized_pct * 3) / 5
                };
                SMOOTHED_COMPUTE_PCT.store(smoothed, Ordering::Relaxed);
                smoothed
            };

            let is_launcher = fg_app
                .map(|a| crate::subsystems::DisplayController::is_launcher_package(&a.package))
                .unwrap_or(false);
            let effective_multitask = multitasking_active || is_launcher;

            let (thresh_peak, thresh_fluid, thresh_light) = if effective_multitask {
                (52u64, 30u64, 18u64)
            } else {
                (62u64, 36u64, 22u64)
            };

            if workload == WorkloadLevel::Heavy || effective_calc > thresh_peak || gpu.load_pct > 75 {
                DynamicGpuState::Peak
            } else if is_rapid
                || is_moving
                || workload == WorkloadLevel::Moderate
                || effective_calc > thresh_fluid
                || gpu.load_pct > 50
            {
                DynamicGpuState::Fluid
            } else if is_touch
                || is_kinetic_motion
                || effective_calc > thresh_light
                || gpu.load_pct > 30
            {
                DynamicGpuState::Light
            } else {
                DynamicGpuState::Idle
            }
        };

        // Step 2: Proactive Thermal Guard using real hardware thermal zone + battery temperature
        // Performance & Extreme bypass thermal downclocking completely for unrestricted gaming/heavy loads.
        if !matches!(active_profile, "extreme" | "performance")
            && target_state == DynamicGpuState::Peak
            && Self::is_soc_thermally_hot(temp_c, 8.0, 47.5)
        {
            target_state = DynamicGpuState::Fluid;
        }
        ACTIVE_GAME_PEAK_LOCK.store(
            is_active_game
                && matches!(active_profile, "performance" | "extreme")
                && target_state == DynamicGpuState::Peak,
            Ordering::Relaxed,
        );

        let current_u8 = CURRENT_SCALER_STATE.load(Ordering::Relaxed);
        let current_state = match current_u8 {
            1 => DynamicGpuState::Light,
            2 => DynamicGpuState::Fluid,
            3 => DynamicGpuState::Peak,
            _ => DynamicGpuState::Idle,
        };

        let fluid_hold_ms = if matches!(active_profile, "balance" | "balanced") {
            700
        } else if tier.is_low_end_ram || tier.is_emmc_primary {
            450
        } else {
            600
        };

        // Step 3: Multi-Tier Staircase Hysteresis (Instant UP, Gradual Downclocking)
        let resolved_state = if target_state > current_state {
            if target_state == DynamicGpuState::Peak {
                LAST_PEAK_MS.store(now_ms, Ordering::Relaxed);
                LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
            } else if target_state == DynamicGpuState::Fluid {
                LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
            } else if target_state == DynamicGpuState::Light {
                LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
            }
            target_state
        } else if target_state < current_state {
            match current_state {
                DynamicGpuState::Peak => {
                    let last_peak = LAST_PEAK_MS.load(Ordering::Relaxed);
                    if now_ms.saturating_sub(last_peak) < 500 {
                        DynamicGpuState::Peak
                    } else {
                        LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                        DynamicGpuState::Fluid
                    }
                }
                DynamicGpuState::Fluid => {
                    let last_fluid = LAST_FLUID_MS.load(Ordering::Relaxed);
                    let is_kinetic_motion = crate::daemon::TouchDetector::is_touch_recent(fluid_hold_ms)
                        || crate::daemon::TouchDetector::is_touch_moving(fluid_hold_ms);
                    let is_rapid = crate::daemon::TouchDetector::is_rapid_touch(150, 3);
                    if now_ms.saturating_sub(last_fluid) < fluid_hold_ms || is_kinetic_motion || is_rapid {
                        DynamicGpuState::Fluid
                    } else {
                        LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                        DynamicGpuState::Light
                    }
                }
                DynamicGpuState::Light => {
                    let last_light = LAST_LIGHT_MS.load(Ordering::Relaxed);
                    let is_touch = crate::daemon::TouchDetector::is_touch_recent(250);
                    if now_ms.saturating_sub(last_light) < 250 || is_touch {
                        DynamicGpuState::Light
                    } else {
                        DynamicGpuState::Idle
                    }
                }
                DynamicGpuState::Idle => DynamicGpuState::Idle,
            }
        } else {
            match current_state {
                DynamicGpuState::Peak => {
                    LAST_PEAK_MS.store(now_ms, Ordering::Relaxed);
                    LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                    LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                }
                DynamicGpuState::Fluid => {
                    LAST_FLUID_MS.store(now_ms, Ordering::Relaxed);
                    LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                }
                DynamicGpuState::Light => {
                    LAST_LIGHT_MS.store(now_ms, Ordering::Relaxed);
                }
                DynamicGpuState::Idle => {}
            }
            current_state
        };

        let new_u8 = resolved_state as u8;
        if current_u8 != new_u8 {
            CURRENT_SCALER_STATE.store(new_u8, Ordering::Relaxed);
            Self::apply_state_hardware(&gpu, resolved_state);
        } else if resolved_state == DynamicGpuState::Peak
            && (active_profile == "extreme"
                || workload == WorkloadLevel::Heavy
                || ACTIVE_GAME_PEAK_LOCK.load(Ordering::Relaxed))
        {
            // Self-healing GPU ceiling guard: prevents GED / PowerHAL / screen-wake transitions
            // from releasing fixed peak OPP or dropping gpu_bottom_freq back down to 300 MHz.
            static LAST_PEAK_GUARD_MS: AtomicU64 = AtomicU64::new(0);
            if now_ms.saturating_sub(LAST_PEAK_GUARD_MS.load(Ordering::Relaxed)) >= 2000 {
                LAST_PEAK_GUARD_MS.store(now_ms, Ordering::Relaxed);
                let mut needs_relock = false;
                if matches!(gpu.driver, GpuDriver::MtkGed | GpuDriver::MtkGpufreq) {
                    if let Some(high) = gpu.peak_opp() {
                        let opp_txt = SysfsReader::read_trimmed("/proc/gpufreq/gpufreq_opp_freq")
                            .or_else(|_| SysfsReader::read_trimmed("/proc/gpufreqv2/gpufreq_opp_freq"))
                            .unwrap_or_default();
                        let cur_bottom = SysfsReader::read_int::<u64>("/sys/module/ged/parameters/gpu_bottom_freq")
                            .unwrap_or(0);
                        if opp_txt.contains("disabled") || cur_bottom < high.freq_khz {
                            needs_relock = true;
                        }
                    }
                }
                if needs_relock {
                    Self::apply_state_hardware(&gpu, DynamicGpuState::Peak);
                }
            }
        }
    }

    /// Universally configures the underlying hardware registers & sysfs nodes for any SoC.
    fn apply_state_hardware(gpu: &GpuCapability, state: DynamicGpuState) {
        let idle_opp = gpu.idle_opp();
        let light_opp = gpu.light_opp();
        let fluid_opp = gpu.fluid_opp();
        let peak_opp = gpu.peak_opp();

        match gpu.driver {
            // ── 1. MEDIATEK GED & GPUFREQ ──────────────────────────────────────────
            GpuDriver::MtkGed | GpuDriver::MtkGpufreq => {
                match state {
                    DynamicGpuState::Idle => {
                        if let Some(low) = idle_opp {
                            Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", low.index.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", low.freq_khz.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", low.freq_khz.to_string());
                        }
                        Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "0");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "25");
                        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "4");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");
                        Self::write_opt("/sys/module/ged/parameters/boost_amp", "0");
                        Self::write_opt("/sys/module/ged/parameters/ged_boost_enable", "0");
                        Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", "0");
                        Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", "0");
                    }
                    DynamicGpuState::Light => {
                        Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", "0");
                        Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", "0");
                        if let Some(light) = light_opp {
                            Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", light.index.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", light.freq_khz.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", light.freq_khz.to_string());
                        }
                        Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "20");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "55");
                        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "5");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");
                        Self::write_opt("/sys/module/ged/parameters/boost_amp", "1");
                        Self::write_opt("/sys/module/ged/parameters/ged_boost_enable", "1");
                    }
                    DynamicGpuState::Fluid => {
                        Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", "0");
                        Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", "0");
                        if let Some(fluid) = fluid_opp {
                            Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", fluid.index.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", fluid.freq_khz.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", fluid.freq_khz.to_string());
                        }
                        Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "40");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "70");
                        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "6");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");
                        Self::write_opt("/sys/module/ged/parameters/boost_amp", "1");
                        Self::write_opt("/sys/module/ged/parameters/ged_boost_enable", "1");
                    }
                    DynamicGpuState::Peak => {
                        if let Some(high) = peak_opp {
                            Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", high.index.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", high.freq_khz.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_cust_upbound_freq", high.freq_khz.to_string());
                            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", high.freq_khz.to_string());
                            // Hard-lock peak OPP in gpufreq when Extreme, Heavy workload, or an active
                            // Performance-mode Game session is running so GPU clock stays 100% flat at ceiling.
                            if ACTIVE_PROFILE_IS_EXTREME.load(Ordering::Relaxed)
                                || ACTIVE_WORKLOAD_IS_HEAVY.load(Ordering::Relaxed)
                                || ACTIVE_GAME_PEAK_LOCK.load(Ordering::Relaxed)
                            {
                                Self::write_opt("/proc/gpufreq/gpufreq_opp_freq", high.freq_khz.to_string());
                                Self::write_opt("/proc/gpufreqv2/gpufreq_opp_freq", high.freq_khz.to_string());
                            }
                        }
                        Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "100");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "100");
                        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "10");
                        Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");
                        Self::write_opt("/sys/module/ged/parameters/boost_amp", "3");
                        Self::write_opt("/sys/module/ged/parameters/ged_boost_enable", "1");
                    }
                }
            }

            // ── 2. QUALCOMM SNAPDRAGON ADRENO (KGSL & DEVFREQ) ───────────────────
            GpuDriver::QcomKgsl => {
                static KGSL_UNIT_MULT: OnceLock<u64> = OnceLock::new();
                let unit_mult: u64 = *KGSL_UNIT_MULT.get_or_init(|| {
                    if let Ok(avail_str) = SysfsReader::read_trimmed("/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies")
                        .or_else(|_| SysfsReader::read_trimmed("/sys/class/kgsl/kgsl-3d0/devfreq/available_frequencies"))
                    {
                        if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000_000) {
                            1_000_000
                        } else if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000) {
                            1_000
                        } else {
                            1
                        }
                    } else {
                        1_000_000
                    }
                });

                let max_gpuclk_mult = Self::detect_unit_mult(
                    Path::new("/sys/class/kgsl/kgsl-3d0/max_gpuclk"),
                    Some(Path::new("/sys/class/kgsl/kgsl-3d0/gpuclk")),
                );
                let num_pwr = gpu.num_pwrlevels.max(1);
                let lowest_pwr_idx = num_pwr.saturating_sub(1);
                let light_pwr_idx = (lowest_pwr_idx * 3) / 4;
                let fluid_pwr_idx = lowest_pwr_idx / 2;

                match state {
                    DynamicGpuState::Idle => {
                        if let Some(low) = idle_opp {
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", low.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", (low.freq_khz * unit_mult / 1000).to_string());
                        }
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", lowest_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", lowest_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", "0");
                    }
                    DynamicGpuState::Light => {
                        if let Some(light) = light_opp {
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", light.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", (light.freq_khz * unit_mult / 1000).to_string());
                        }
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", light_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", light_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost", "1");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", "1");
                    }
                    DynamicGpuState::Fluid => {
                        if let Some(fluid) = fluid_opp {
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", fluid.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", (fluid.freq_khz * unit_mult / 1000).to_string());
                        }
                        if let Some(high) = peak_opp {
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_clock_mhz", high.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_gpuclk", (high.freq_mhz * max_gpuclk_mult).to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/max_freq", (high.freq_khz * unit_mult / 1000).to_string());
                        }
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", fluid_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", fluid_pwr_idx.to_string());
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost", "2");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", "2");
                    }
                    DynamicGpuState::Peak => {
                        if let Some(high) = peak_opp {
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_clock_mhz", high.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_clock_mhz", high.freq_mhz.to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_gpuclk", (high.freq_mhz * max_gpuclk_mult).to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/min_freq", (high.freq_khz * unit_mult / 1000).to_string());
                            Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/max_freq", (high.freq_khz * unit_mult / 1000).to_string());
                        }
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/min_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/default_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/pwrscale", "1");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost", "3");
                        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", "3");
                    }
                }

                // Sync all /sys/class/devfreq/*kgsl* and interconnect bus instances
                if let Ok(entries) = std::fs::read_dir("/sys/class/devfreq") {
                    for entry in entries.flatten() {
                        let path = entry.path();
                        let path_str = path.to_string_lossy();
                        if path_str.contains("kgsl") {
                            let target_f = match state {
                                DynamicGpuState::Idle => idle_opp.map(|e| e.freq_khz * unit_mult / 1000).unwrap_or(0),
                                DynamicGpuState::Light => light_opp.map(|e| e.freq_khz * unit_mult / 1000).unwrap_or(0),
                                DynamicGpuState::Fluid => fluid_opp.map(|e| e.freq_khz * unit_mult / 1000).unwrap_or(0),
                                DynamicGpuState::Peak => peak_opp.map(|e| e.freq_khz * unit_mult / 1000).unwrap_or(0),
                            };
                            Self::write_opt(path.join("min_freq"), target_f.to_string());
                        } else if path_str.contains("gpubw") || path_str.contains("gpu-dram-lat") {
                            match state {
                                DynamicGpuState::Idle | DynamicGpuState::Light => {
                                    // Memory bus floor power save
                                    Self::write_opt(path.join("min_freq"), "0");
                                }
                                DynamicGpuState::Fluid | DynamicGpuState::Peak => {
                                    // Memory bus floor boost to eliminate DDR latency bottleneck
                                    if let Ok(avail) = SysfsReader::read_trimmed(path.join("available_frequencies")) {
                                        let freqs: Vec<&str> = avail.split_whitespace().collect();
                                        if !freqs.is_empty() {
                                            let mid_idx = freqs.len() / 2;
                                            Self::write_opt(path.join("min_freq"), freqs[mid_idx]);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── 3. SAMSUNG EXYNOS, GOOGLE TENSOR & GENERIC DEVFREQ ────────────────
            GpuDriver::GenericDevfreq => {
                let unit_mult: u64 = if let Some(ref devpath) = gpu.devfreq_path {
                    if let Ok(avail_str) = SysfsReader::read_trimmed(devpath.join("available_frequencies")) {
                        if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000_000) {
                            1_000_000
                        } else if avail_str.split_whitespace().any(|tok| tok.parse::<u64>().unwrap_or(0) > 10_000) {
                            1_000
                        } else {
                            1
                        }
                    } else {
                        1_000_000
                    }
                } else {
                    1_000_000
                };

                let target_opp = match state {
                    DynamicGpuState::Idle => idle_opp,
                    DynamicGpuState::Light => light_opp,
                    DynamicGpuState::Fluid => fluid_opp,
                    DynamicGpuState::Peak => peak_opp,
                };

                if let Some(opp) = target_opp {
                    if let Some(ref devpath) = gpu.devfreq_path {
                        let target_f = opp.freq_khz * unit_mult / 1000;
                        Self::write_opt(devpath.join("min_freq"), target_f.to_string());
                    }
                    if Path::new("/sys/kernel/gpu/gpu_min_clock").exists() {
                        Self::write_opt("/sys/kernel/gpu/gpu_min_clock", opp.freq_khz.to_string());
                    }
                    // Sync multi-devfreq nodes for Exynos / Tensor
                    if let Ok(entries) = std::fs::read_dir("/sys/class/devfreq") {
                        for entry in entries.flatten() {
                            let name = entry.file_name().to_string_lossy().to_lowercase();
                            if name.contains("gpu") || name.contains("mali") || name.contains("sgpu") {
                                let target_f = opp.freq_khz * unit_mult / 1000;
                                Self::write_opt(entry.path().join("min_freq"), target_f.to_string());
                            }
                        }
                    }
                }
            }

            GpuDriver::Unsupported => {}
        }
    }

    /// Computes universal RAM-and-profile-aware ARM Mali memory pool limits & DVFS window:
    /// returns `(mem_pool_max_4k_pages, lp_mem_pool_max_2m_pages, dvfs_period_ms, power_policy)`.
    pub fn compute_mali_pool_targets(
        total_ram_mb: u64,
        profile_name: &str,
    ) -> (u64, u64, &'static str, &'static str) {
        let mem_4k = if total_ram_mb <= 4096 {
            16_384 // 64 MiB
        } else if total_ram_mb <= 8192 {
            32_768 // 128 MiB
        } else {
            65_536 // 256 MiB
        };

        let is_powersave = matches!(profile_name, "powersave" | "battery");
        let is_perf_or_ext = matches!(profile_name, "performance" | "perf" | "esports" | "extreme" | "ext");
        let is_extreme = matches!(profile_name, "extreme" | "ext");

        let lp_2m = if is_powersave {
            if total_ram_mb > 8192 { 32 } else { 16 }
        } else if is_perf_or_ext {
            if total_ram_mb <= 4096 {
                32
            } else if total_ram_mb <= 8192 {
                64
            } else {
                96
            }
        } else {
            // Balanced
            if total_ram_mb <= 4096 {
                24
            } else if total_ram_mb <= 8192 {
                48
            } else {
                64
            }
        };

        let dvfs_period = if is_extreme {
            "10"
        } else if is_perf_or_ext {
            "25"
        } else if is_powersave {
            "100"
        } else {
            "50"
        };

        let power_policy = if is_perf_or_ext {
            "always_on"
        } else {
            "coarse_demand"
        };

        (mem_4k, lp_2m, dvfs_period, power_policy)
    }

    /// Formats a space-delimited group payload matching the kernel attr's exposed group count.
    pub fn format_group_attr_payload(existing_raw: &str, value: u64) -> String {
        let count = existing_raw.split_whitespace().count().clamp(1, 16);
        let tok = value.to_string();
        vec![tok; count].join(" ")
    }

    pub fn mali_pool_attr_payload(attr_path: &Path, value: u64) -> String {
        let existing = SysfsReader::read_trimmed(attr_path).unwrap_or_default();
        Self::format_group_attr_payload(&existing, value)
    }

    /// Updates simplified `mempool/*` and multi-group `*_mem_pool_max_size` sysfs attributes safely.
    pub fn sync_mali_mempool_dir(mali_dir: &Path, mem_4k: u64, lp_2m: u64) {
        let simp_dir = mali_dir.join("mempool");
        if simp_dir.is_dir() {
            Self::write_opt(simp_dir.join("max_size"), mem_4k.to_string());
            Self::write_opt(simp_dir.join("lp_max_size"), lp_2m.to_string());
        }
        let max_attr = mali_dir.join("mem_pool_max_size");
        if max_attr.exists() {
            let payload = Self::mali_pool_attr_payload(&max_attr, mem_4k);
            Self::write_opt(&max_attr, payload);
        }
        let lp_attr = mali_dir.join("lp_mem_pool_max_size");
        if lp_attr.exists() {
            let payload = Self::mali_pool_attr_payload(&lp_attr, lp_2m);
            Self::write_opt(&lp_attr, payload);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{compute_soc_thermal_ceiling_c, resolve_thermal_trip_c, GpuController};

    #[test]
    fn mali_pool_targets_scale_monotonically_with_ram_and_profile() {
        let (m4_low, lp_low_bal, dvfs_bal, pol_bal) =
            GpuController::compute_mali_pool_targets(4096, "balanced");
        assert_eq!((m4_low, lp_low_bal, dvfs_bal, pol_bal), (16_384, 24, "50", "coarse_demand"));

        let (m8_mid, lp_mid_perf, dvfs_perf, pol_perf) =
            GpuController::compute_mali_pool_targets(8192, "performance");
        assert_eq!((m8_mid, lp_mid_perf, dvfs_perf, pol_perf), (32_768, 64, "25", "always_on"));

        let (m12_hi, lp_hi_ext, dvfs_ext, pol_ext) =
            GpuController::compute_mali_pool_targets(12288, "extreme");
        assert_eq!((m12_hi, lp_hi_ext, dvfs_ext, pol_ext), (65_536, 96, "10", "always_on"));

        assert_eq!(GpuController::format_group_attr_payload("64", 48), "48");
        assert_eq!(GpuController::format_group_attr_payload("64 64 64", 48), "48 48 48");
    }

    #[test]
    fn thermal_trip_resolver_handles_mtk_active_only_and_qcom_passive_zones() {
        // MediaTek mtktscpu: active-only trips (117C ceiling, 68C/56C daemon hooks)
        let mtk_trips = [(117.0, "active"), (68.0, "active"), (56.0, "active")];
        let mtk_ref = resolve_thermal_trip_c(&mtk_trips);
        assert_eq!(mtk_ref, Some(103.0));
        // 95C ceiling prevents false Peak->Fluid throttling at 78-91C normal gaming die temps
        assert_eq!(compute_soc_thermal_ceiling_c(mtk_ref, 8.0), 95.0);
        assert_eq!(compute_soc_thermal_ceiling_c(mtk_ref, 12.0), 91.0);

        // Qualcomm gpuss-0-usr: passive trip preferred over critical/active
        let qcom_trips = [(115.0, "critical"), (95.0, "passive"), (88.0, "passive")];
        let qcom_ref = resolve_thermal_trip_c(&qcom_trips);
        assert_eq!(qcom_ref, Some(88.0));
        assert_eq!(compute_soc_thermal_ceiling_c(qcom_ref, 8.0), 80.0);

        // Fallback when kernel exposes no usable trips must not false-trigger at 72C
        assert_eq!(resolve_thermal_trip_c(&[(45.0, "active")]), None);
        assert_eq!(compute_soc_thermal_ceiling_c(None, 8.0), 92.0);
        assert_eq!(compute_soc_thermal_ceiling_c(None, 12.0), 82.0);
    }
}
