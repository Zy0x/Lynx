use std::fs;
use std::path::Path;
use std::process::Command;

use crate::hardware::capability::HardwareCapability;
use crate::hardware::{MtkHardware, QcomHardware};
use crate::state::ConfigStore;
use crate::subsystems::thermal::ThermalController;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};
use crate::utils::Logger;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum GameEntryMemAction {
    PreserveMultitasking,
    TrimStaleBloat,
    FullEvict,
}

pub struct GameController;

static LAST_GX_TOP_PID: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
static LAST_SOL_GAME_PID: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
static PREV_THREAD_TICKS: std::sync::OnceLock<std::sync::Mutex<std::collections::HashMap<(u32, u32), u64>>> =
    std::sync::OnceLock::new();
static INITIALIZED_PIDS: std::sync::OnceLock<std::sync::Mutex<std::collections::HashSet<u32>>> =
    std::sync::OnceLock::new();
static DEFERRED_AOT_QUEUE: std::sync::OnceLock<std::sync::Mutex<Vec<String>>> =
    std::sync::OnceLock::new();
static LIGHT_LOAD_STREAK: std::sync::atomic::AtomicU8 = std::sync::atomic::AtomicU8::new(0);
static THERMAL_STEP_ACTIVE: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static ADAPTIVE_LAST_FLOOR_PCT: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
static ACTIVE_GAME_HOT_TIDS: std::sync::OnceLock<std::sync::Mutex<(u32, Vec<(u32, i32)>)>> =
    std::sync::OnceLock::new();

const GAME_LIBS: &str = "com.HoYoverse., com.HoYoverse.hkrpgoversea, com.miHoYo., com.miHoYo.GenshinImpact, com.activision., com.epicgames, com.dts., UnityMain, libunity.so, libil2cpp.so, libmain.so, libcri_vip_unity.so, libopus.so, libxlua.so, libUE4.so, libAsphalt9.so, libnative-lib.so, libRiotGamesApi.so, libResources.so, libagame.so, libapp.so, libflutter.so, libMSDKCore.so, libFIFAMobileNeon.so, libUnreal.so, libEOSSDK.so, libcocos2dcpp.so, libfb.so";

impl GameController {
    fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) -> bool {
        let p = path.as_ref();
        if p.exists() {
            SysfsWriter::write(p, val, WriteMode::ForcePermission).is_ok()
        } else {
            false
        }
    }

    fn read_trimmed(path: impl AsRef<Path>) -> Option<String> {
        SysfsReader::read_trimmed(path.as_ref()).ok().filter(|s| !s.is_empty())
    }

    /// Computes MGLRU/tier-aware game-session swappiness (`50` on classic <=4GB, `30` on MGLRU <=4GB,
    /// `45` on classic 6GB+ with active MountX SD + ZRAM to keep game .blk file cache warm in RAM,
    /// `5` on 8GB+ MGLRU, `10` on standard classic 6GB+) while kernel `sol_game_pid` shields active
    /// game anon allocations.
    pub(crate) fn compute_game_swappiness(tier: &crate::hardware::DeviceTier) -> u32 {
        if tier.is_low_end_ram {
            if tier.has_mglru { 30 } else { 50 }
        } else if tier.has_mountx_sd && !tier.has_mglru && tier.has_zram {
            45
        } else if tier.has_mglru {
            5
        } else {
            10
        }
    }

    /// Maps configured `game_min_ratio` percentage into Sol Kernel `sol_game_boost` (0..1024 scale).
    pub(crate) fn compute_sol_game_boost(min_ratio_pct: u32) -> u32 {
        ((min_ratio_pct.min(100) * 1024) / 100).clamp(512, 920)
    }

    /// Pairs the primary game engine PID directly with Sol Kernel's engine-agnostic
    /// `/proc/sys/kernel/sol_game_pid` hook (`uclamp_eff_get` & `latency_sensitive`).
    /// Gracefully no-ops on stock / Qualcomm / non-Sol kernels where the node is absent.
    pub(crate) fn sync_sol_game_pid(pid: u32) {
        let path = Path::new("/proc/sys/kernel/sol_game_pid");
        if !path.exists() {
            return;
        }
        if pid == 0 {
            Self::write_opt(path, "0");
            LAST_SOL_GAME_PID.store(0, std::sync::atomic::Ordering::Relaxed);
            return;
        }
        let pid_str = pid.to_string();
        let live_val = Self::read_trimmed(path);
        if LAST_SOL_GAME_PID.load(std::sync::atomic::Ordering::Relaxed) != pid
            || live_val.as_deref() != Some(pid_str.as_str())
        {
            Self::write_opt(path, &pid_str);
            LAST_SOL_GAME_PID.store(pid, std::sync::atomic::Ordering::Relaxed);
        }
    }

    /// Engages or disengages Wi-Fi low-latency power-save suppression across MediaTek `gen4m`
    /// (`/proc/net/wlan/setCAM`) and Qualcomm/Exynos/Generic drivers (`iw` / `wpa_cli`).
    fn set_wifi_low_latency(gaming: bool) {
        if Path::new("/proc/net/wlan/setCAM").exists() {
            Self::write_opt("/proc/net/wlan/setCAM", if gaming { "CAM 1" } else { "CAM 0" });
            return;
        }
        let iw_mode = if gaming { "off" } else { "on" };
        let iw_ok = Command::new("iw")
            .args(&["dev", "wlan0", "set", "power_save", iw_mode])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map(|s| s.success())
            .unwrap_or(false);
        if !iw_ok {
            let wpa_mode = if gaming { "0" } else { "1" };
            let _ = Command::new("wpa_cli")
                .args(&["-i", "wlan0", "SET", "power_save", wpa_mode])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
        }
    }

    /// Engages aggressive low-latency game optimizations across scheduler, touch, render pipeline, and thermal guards.
    pub fn game_on(top_pid: Option<u32>) -> String {
        Self::game_on_for_package(None, top_pid)
    }

    /// Package-aware Game Mode entry that also promotes all child/sub-processes (e.g. `:UnityKillsMe`)
    /// out of `foreground` into `top-app` so multi-process engines get Big/Prime cores.
    pub fn game_on_for_package(pkg: Option<&str>, top_pid: Option<u32>) -> String {
        // 1. Freeze OEM background throttlers, mark active game early for display touch guard,
        //    & engage optional game-only DevOpts (auto blurs / bg process limit / heads-up suppress)
        ThermalController::freeze_oem_throttlers();
        let _ = fs::write("/dev/lynx_active_game", "1\n");
        crate::subsystems::DevOptsController::apply_game_entry();

        // 2. UCLAMP Min & Latency-Sensitive Allocation (Android 12+ cpuctl + legacy cpuset + global sysctl)
        let min_ratio = ConfigStore::get("game_min_ratio")
            .and_then(|v| v.parse::<u32>().ok())
            .unwrap_or(70)
            .min(100);
        Self::enforce_game_uclamp(min_ratio, true);

        // Schedutil Ultra-Fast Rate Limits (Sub-millisecond latency)
        for id in 0..16 {
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/up_rate_limit_us", id),
                "500",
            );
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/down_rate_limit_us", id),
                "20000",
            );
        }
        Self::write_opt("/sys/devices/system/cpu/cpufreq/schedutil/up_rate_limit_us", "500");
        Self::write_opt("/sys/devices/system/cpu/cpufreq/schedutil/down_rate_limit_us", "20000");

        // 3. Multi-Gen LRU (MGLRU)
        super::memory::MemoryController::enable_mglru();

        // 4. Kernel Game Library Priority Injection (only on kernels exposing sched_lib_name)
        if Path::new("/proc/sys/kernel/sched_lib_name").exists() {
            let cpu_cap = HardwareCapability::resolve_cpu();
            let lib_topo = TopologyMasks::from_policies(&cpu_cap.policies, cpu_cap.total_cores);
            let non_little = lib_topo.all_mask & !lib_topo.little_mask;
            let lib_mask = if non_little != 0 {
                non_little
            } else if lib_topo.all_mask != 0 {
                lib_topo.all_mask
            } else {
                255
            };
            Self::write_opt("/proc/sys/kernel/sched_lib_name", GAME_LIBS);
            Self::write_opt("/proc/sys/kernel/sched_lib_mask_force", lib_mask.to_string());
        }

        // 5. Audio Pipeline Safety: Preserve OEM/user audio policies to prevent
        // audioserver watchdog crash loops with custom HALs / Dolby Atmos / AML mods.
        let _ = Command::new("setprop").args(&["af.fast_track_multiplier", "1"]).output();

        // 6. Display Refresh Rate & Touch Sampling (preserve Auto vs Fixed baseline cleanly)
        if !Path::new("/dev/lynx_orig_rr_state").exists() {
            let lock_cfg = ConfigStore::get("display_touch.refresh_rate_lock")
                .and_then(|v| v.parse::<u32>().ok())
                .unwrap_or(0);
            let orig_min = Command::new("settings")
                .args(&["get", "system", "min_refresh_rate"])
                .output()
                .ok()
                .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
                .filter(|s| !s.is_empty() && s != "null")
                .unwrap_or_else(|| "60.0".to_string());
            let orig_peak = Command::new("settings")
                .args(&["get", "system", "peak_refresh_rate"])
                .output()
                .ok()
                .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
                .filter(|s| !s.is_empty() && s != "null")
                .unwrap_or_else(|| "120.0".to_string());
            let is_auto = lock_cfg == 0 || orig_min != orig_peak;
            let _ = fs::write(
                "/dev/lynx_orig_rr_state",
                format!("{}|{}|{}", if is_auto { "1" } else { "0" }, orig_min, orig_peak),
            );
            if !Path::new("/dev/lynx_orig_min_rr").exists() {
                let _ = fs::write("/dev/lynx_orig_min_rr", &orig_min);
            }
        }
        let explicit_hz = {
            let s = crate::subsystems::DisplayController::effective_refresh_lock_hz();
            if s > 0 { s } else { crate::subsystems::DisplayController::active_app_rule_hz() }
        };
        if explicit_hz > 0 {
            let hz_str = format!("{}.0", explicit_hz);
            let target_str = explicit_hz.to_string();
            let cmd = format!(
                "settings put system min_refresh_rate {hz} 2>/dev/null; \
                 settings put system peak_refresh_rate {hz} 2>/dev/null; \
                 settings put system user_refresh_rate {t} 2>/dev/null; \
                 settings put secure user_refresh_rate {t} 2>/dev/null; \
                 settings put global min_refresh_rate {hz} 2>/dev/null; \
                 settings put global peak_refresh_rate {hz} 2>/dev/null; \
                 settings put global user_refresh_rate {t} 2>/dev/null",
                hz = hz_str,
                t = target_str,
            );
            let _ = Command::new("sh").args(&["-c", &cmd]).output();
        } else if let Ok(output) = Command::new("settings").args(&["get", "system", "peak_refresh_rate"]).output() {
            let peak = String::from_utf8_lossy(&output.stdout).trim().to_string();
            if !peak.is_empty() && peak != "null" {
                let target_int = peak
                    .parse::<f32>()
                    .map(|v| (v.round() as u32).to_string())
                    .unwrap_or_else(|_| peak.clone());
                let cmd = format!(
                    "settings put system min_refresh_rate {p} 2>/dev/null; \
                     settings put system user_refresh_rate {t} 2>/dev/null; \
                     settings put secure user_refresh_rate {t} 2>/dev/null; \
                     settings put global min_refresh_rate {p} 2>/dev/null; \
                     settings put global peak_refresh_rate {p} 2>/dev/null; \
                     settings put global user_refresh_rate {t} 2>/dev/null",
                    p = peak,
                    t = target_int,
                );
                let _ = Command::new("sh").args(&["-c", &cmd]).output();
            }
        }

        // 7. MediaTek Platform Game Boost (GED, FPSGO, PPM, Perfmgr, Mali)
        Self::write_opt(MtkHardware::GED_GX_GAME_MODE, "1");
        Self::write_opt(MtkHardware::GED_GX_BOOST_ON, "1");
        Self::write_opt(MtkHardware::GED_GX_FORCE_CPU_BOOST, "1");
        Self::write_opt(MtkHardware::GED_FB_DVFS_THRESHOLD, "30");
        Self::write_opt(MtkHardware::GED_BOOST_AMP, "3");
        Self::write_opt(MtkHardware::GED_BOOST_EXTRA, "1");
        Self::write_opt(MtkHardware::GED_BOOST_GPU_ENABLE, "1");
        Self::write_opt(MtkHardware::GED_GPU_IDLE, "0");
        Self::write_opt(MtkHardware::GED_MONITOR_3D_FENCE_DISABLE, "1");
        if !Path::new("/dev/lynx_orig_ged_t_cpu").exists() {
            if let Some(orig_t) = Self::read_trimmed("/sys/module/ged/parameters/target_t_cpu_remained") {
                let _ = fs::write("/dev/lynx_orig_ged_t_cpu", orig_t);
            }
        }
        let game_hz = crate::subsystems::DisplayController::active_refresh_hz();
        let game_t_cpu = crate::subsystems::DisplayController::ged_target_cpu_remained_ns(game_hz, true);
        Self::write_opt("/sys/module/ged/parameters/target_t_cpu_remained", game_t_cpu.to_string());

        // Universal Dynamic Hardware-Aware GPU Frequency Floor & Ceiling
        // BANS all hardcoded frequencies (e.g. 850/950 MHz). Adapts dynamically to ANY SoC
        // (Helio, Dimensity, Snapdragon Adreno, Exynos Xclipse).
        // Resolves max hardware clock and locks floor strictly to >= 95% of peak (or 100% max OPP)
        // to prevent premature downclocking and ensure rock-solid frame rates.
        let (vendor, _) = crate::hardware::detector::ScoreBoard::evaluate();
        let gpu = HardwareCapability::resolve_gpu(vendor);

        // Probe live kernel hardware nodes directly to detect any Overclock (OC) kernel or KPM in real-time
        let live_upbound_mhz = SysfsReader::read_int::<u64>(MtkHardware::GED_GPU_CUST_UPBOUND_FREQ)
            .or_else(|_| SysfsReader::read_int::<u64>("/sys/class/kgsl/kgsl-3d0/max_clock_mhz"))
            .or_else(|_| SysfsReader::read_int::<u64>("/sys/class/kgsl/kgsl-3d0/max_gpuclk"))
            .map(HardwareCapability::normalize_freq_to_mhz)
            .unwrap_or(0);

        let live_cur_mhz = gpu.cur_freq_mhz;
        let table_max_mhz = gpu.available_freqs_mhz.last().copied().unwrap_or(gpu.max_freq_mhz);

        // Peak frequency: dynamically probe & verify highest silicon-capable OPP (zero hardcoding)
        let verified_peak = if Path::new(MtkHardware::LYNX_GPU_MAX_KHZ).exists() {
            MtkHardware::resolve_verified_peak_opp(&gpu)
        } else {
            gpu.highest_opp().cloned()
        };
        let peak_mhz = verified_peak
            .as_ref()
            .map(|e| e.freq_mhz)
            .unwrap_or_else(|| table_max_mhz.max(live_upbound_mhz).max(live_cur_mhz));

        if peak_mhz > 0 {
            let peak_khz = verified_peak.as_ref().map(|e| e.freq_khz).unwrap_or(peak_mhz * 1000);
            Self::write_opt(MtkHardware::LYNX_GPU_MAX_KHZ, peak_khz.to_string());

            let tier_gpu = crate::hardware::DeviceTier::cached_live();
            let is_extreme_prof = Self::read_trimmed("/data/adb/lynx/active_profile")
                .or_else(|| ConfigStore::get("active_profile"))
                .is_some_and(|p| p.eq_ignore_ascii_case("extreme"));
            let target_floor_mhz = if is_extreme_prof {
                peak_mhz
            } else {
                let target_mhz = (peak_mhz * tier_gpu.gpu_high_floor_percent()) / 100;
                gpu.opp_table
                    .iter()
                    .filter(|e| e.freq_mhz >= target_mhz && e.freq_mhz <= peak_mhz)
                    .min_by_key(|e| e.freq_mhz)
                    .map(|e| e.freq_mhz)
                    .unwrap_or_else(|| {
                        gpu.available_freqs_mhz
                            .iter()
                            .copied()
                            .filter(|&f| f >= target_mhz && f <= peak_mhz)
                            .min()
                            .unwrap_or(peak_mhz)
                    })
            };
            let target_floor_khz = target_floor_mhz * 1000;

            // Apply universal GPU frequency boost ephemerally without mutating user config.json
            crate::subsystems::GpuController::apply_freq_ephemeral(target_floor_mhz, Some(peak_mhz));

            // Specialized MediaTek GED parameter bindings (Dynamic kHz & respects live OC ceiling)
            let final_upbound_khz = peak_khz;

            Self::write_opt(MtkHardware::GED_GPU_CUST_UPBOUND_FREQ, final_upbound_khz.to_string());
            Self::write_opt(MtkHardware::GED_GPU_CUST_BOOST_FREQ, peak_khz.to_string());
            Self::write_opt(MtkHardware::GED_GPU_BOTTOM_FREQ, target_floor_khz.to_string());
            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", target_floor_khz.to_string());
            Self::write_opt("/sys/module/ged/parameters/gpu_cust_boost_freq", peak_khz.to_string());
            Self::write_opt("/sys/module/ged/parameters/gpu_cust_upbound_freq", final_upbound_khz.to_string());
            Self::write_opt("/sys/module/ged/parameters/boost_upper_bound", "100");
            Self::write_opt("/sys/module/ged/parameters/boost_extra", "1");
            Self::write_opt("/sys/module/ged/parameters/gx_force_cpu_boost", "1");
            Self::write_opt("/sys/module/ged/parameters/gx_game_mode", "1");
            Self::write_opt("/sys/module/ged/parameters/gx_boost_on", "1");

            // GED HAL upbound and boost: resolve exact OPP index matching verified peak_mhz
            let peak_opp_idx = verified_peak
                .as_ref()
                .map(|e| e.index.to_string())
                .unwrap_or_else(|| {
                    gpu.opp_table
                        .iter()
                        .min_by_key(|e| (e.freq_mhz as i64 - peak_mhz as i64).abs())
                        .map(|e| e.index.to_string())
                        .unwrap_or_else(|| "0".to_string())
                });
            Self::write_opt("/sys/kernel/ged/hal/custom_upbound_gpu_freq", &peak_opp_idx);
            Self::write_opt("/sys/kernel/ged/hal/custom_boost_gpu_freq", &peak_opp_idx);
            Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "100");
            Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");

            // MediaTek GPU Hardware Throttling Bypass (gpufreq v1 + gpufreqv2)
            MtkHardware::set_gpufreq_thermal_limit_bypass(true);
        }

        Self::write_opt(MtkHardware::FPSGO_ENABLE, "1");
        Self::write_opt(MtkHardware::FPSGO_BOOST_TA, "1");
        Self::write_opt(MtkHardware::FPSGO_ULTRA_RESCUE, "1");
        Self::write_opt(MtkHardware::FPSGO_FBT_THRM_TEMP_TH, "85");
        Self::write_opt(MtkHardware::FPSGO_FBT_THRM_LIMIT_CPU, "0");
        Self::write_opt(MtkHardware::FBT_CPU_BOOST_AFFINITY, "1");
        Self::write_opt(MtkHardware::FBT_CPU_RESCUE_SECOND, "1");
        Self::write_opt(MtkHardware::FBT_CPU_RESCUE_OPP_F, "8");
        Self::write_opt(MtkHardware::FBT_CPU_RESCUE_PERCENT, "100");
        Self::write_opt(MtkHardware::FBT_CPU_CM_BIG_CAP, "80");
        Self::write_opt(MtkHardware::FBT_CPU_BHR_OPP, "1");
        Self::write_opt(MtkHardware::FBT_CPU_GCC_ENABLE, "1");

        Self::write_opt("/sys/kernel/fpsgo/fbt/switch_idleprefer", "0");
        Self::write_opt("/sys/kernel/fpsgo/fbt/enable_switch_down_throttle", "0");
        Self::write_opt("/sys/kernel/fpsgo/common/gpu_block_boost", "1 1 -1");
        Self::write_opt("/sys/kernel/fpsgo/common/force_onoff", "1");
        if let Some(sys_boost_id) = MtkHardware::resolve_ppm_policy_id("PPM_POLICY_SYS_BOOST") {
            Self::write_opt(MtkHardware::PPM_POLICY_STATUS, format!("{} 1", sys_boost_id));
        }
        Self::write_opt(MtkHardware::PERFMGR_TA_BOOST, "60");
        Self::write_opt(MtkHardware::PERFMGR_BIG_TASK_ROTATION, "1");

        // EAS Schedtune Top-App Gaming Boost & Permission Shield
        Self::write_opt("/dev/stune/top-app/schedtune.boost", "50");
        Self::write_opt("/dev/stune/top-app/schedtune.prefer_idle", "1");
        Self::write_opt("/dev/stune/top-app/schedtune.prefer_high_cap", "1");
        crate::subsystems::SchedulerGuardian::enforce_permission_shield(true);

        // Dynamic Mali Bifrost/Valhall GPU Driver Tuning (aligned with GpuController::compute_mali_pool_targets)
        let mem_info = HardwareCapability::resolve_memory();
        let active_prof_for_mali = ConfigStore::get("active_profile").unwrap_or_default();
        let mali_prof = if active_prof_for_mali.eq_ignore_ascii_case("extreme") { "extreme" } else { "performance" };
        let (mali_4k, mali_2m, mali_dvfs_period, mali_power_policy) =
            crate::subsystems::GpuController::compute_mali_pool_targets(mem_info.total_ram_mb, mali_prof);
        for entry in MtkHardware::mali_sysfs_paths() {
            Self::write_opt(entry.join("dvfs_period"), mali_dvfs_period);
            Self::write_opt(entry.join("power_policy"), mali_power_policy);
            Self::write_opt(entry.join("js_scheduling_period"), "100");
            Self::write_opt(entry.join("js_ctx_scheduling_mode"), "0");
            let pm_off_node = entry.join("pm_poweroff");
            if pm_off_node.exists() {
                let save_path = Path::new("/dev/lynx_orig_mali_pm_poweroff");
                if !save_path.exists() {
                    if let Ok(orig) = fs::read_to_string(&pm_off_node) {
                        let t = orig.trim();
                        if !t.is_empty() {
                            let _ = fs::write(save_path, t);
                        }
                    }
                }
                Self::write_opt(&pm_off_node, "1000000 25 0");
            }
            crate::subsystems::GpuController::sync_mali_mempool_dir(&entry, mali_4k, mali_2m);
        }
        let _ = crate::subsystems::zram::ZramController::writeback_idle_and_huge();
        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "100");
        Self::write_opt("/sys/kernel/ged/hal/timer_base_dvfs_margin", "100");
        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "4");
        // Virtues/Lynx RC645: disable WQ_POWER_EFFICIENT & enable GED boost_extra during active game
        let wq_pe_node = Path::new("/sys/module/workqueue/parameters/power_efficient");
        if wq_pe_node.exists() {
            let save_wq = Path::new("/dev/lynx_orig_wq_power_efficient");
            if !save_wq.exists() {
                if let Ok(orig) = fs::read_to_string(wq_pe_node) {
                    let t = orig.trim();
                    if !t.is_empty() {
                        let _ = fs::write(save_wq, t);
                    }
                }
            }
            Self::write_opt(wq_pe_node, "N");
        }
        let ged_be_node = Path::new("/sys/module/ged/parameters/boost_extra");
        if ged_be_node.exists() {
            let save_be = Path::new("/dev/lynx_orig_ged_boost_extra");
            if !save_be.exists() {
                if let Ok(orig) = fs::read_to_string(ged_be_node) {
                    let t = orig.trim();
                    if !t.is_empty() {
                        let _ = fs::write(save_be, t);
                    }
                }
            }
            Self::write_opt(ged_be_node, "1");
        }
        Self::write_opt(MtkHardware::LYNX_THERMAL_SILENCER, "1");
        MtkHardware::capture_and_disable_imax();
        Self::write_opt(MtkHardware::CPUFREQ_IMAX_THERMAL_PROTECT, "0");
        MtkHardware::boost_ddr_peak(true);
        let cap_for_irq = HardwareCapability::resolve();
        let topo_for_irq = TopologyMasks::from_policies(&cap_for_irq.cpu.policies, cap_for_irq.cpu.total_cores);
        Self::isolate_prime_cores_for_game(&topo_for_irq);
        Self::offload_heavy_irqs(&topo_for_irq);
        Self::offload_kswapd_kcompactd(&topo_for_irq, true);
        Self::pin_self_to_little(topo_for_irq.little_mask);

        // 8. Unified Media-Aware Storage Engine (Shared Single Source of Truth with StoragePolicy)
        // Even when MountX protects SD disks during idle/compile/download, apply bounded low-latency
        // game overrides cleanly (with snapshot restore in game_off) so 1024KB/512 FIFO bloat never chokes gameplay.
        let mountx = crate::subsystems::IoController::detect_mountx();
        let mountx_active = mountx.mountx_installed && mountx.active_bind_count > 0;
        let kernel_ge_54 = SysfsReader::read_trimmed("/proc/sys/kernel/osrelease")
            .ok()
            .and_then(|r| {
                let mut parts = r.split('.');
                let maj = parts.next()?.parse::<u32>().ok()?;
                let min = parts.next()?.parse::<u32>().ok()?;
                Some(maj > 5 || (maj == 5 && min >= 4))
            })
            .unwrap_or(false);
        let storage = HardwareCapability::resolve_storage();
        for dev in &storage.devices {
            if !dev.queue_path.is_dir() || dev.name.contains("boot") || dev.name.contains("rpmb") {
                continue;
            }
            let block = match dev.queue_path.parent() {
                Some(b) => b,
                None => continue,
            };
            if SysfsReader::read_trimmed(block.join("ro")).ok().as_deref() == Some("1") {
                continue;
            }
            // Keep physical SD/eMMC/UFS controllers active (`power/control = on`) during active gameplay
            // so 3s runtime autosuspend never power-gates / re-tunes the storage bus before random asset reads.
            let effective_type = crate::hardware::storage::StoragePolicy::effective_device_type(dev);
            if matches!(
                effective_type,
                crate::hardware::capability::BlockDeviceType::Sd
                    | crate::hardware::capability::BlockDeviceType::Emmc
                    | crate::hardware::capability::BlockDeviceType::Ufs
            ) {
                Self::disable_block_runtime_pm(block, &dev.name);
            }
            if mountx.is_disk_protected(&dev.name) {
                if effective_type == crate::hardware::capability::BlockDeviceType::Sd {
                    let orig_path = Path::new("/dev/lynx_orig_sd_io");
                    if !orig_path.exists() {
                        let ra = SysfsReader::read_trimmed(dev.queue_path.join("read_ahead_kb")).unwrap_or_else(|_| "256".into());
                        let nr = SysfsReader::read_trimmed(dev.queue_path.join("nr_requests")).unwrap_or_else(|_| "128".into());
                        let rexp = SysfsReader::read_trimmed(dev.queue_path.join("iosched/read_expire")).unwrap_or_else(|_| "20".into());
                        let wexp = SysfsReader::read_trimmed(dev.queue_path.join("iosched/write_expire")).unwrap_or_else(|_| "350".into());
                        let batch = SysfsReader::read_trimmed(dev.queue_path.join("iosched/fifo_batch")).unwrap_or_else(|_| "16".into());
                        let starv = SysfsReader::read_trimmed(dev.queue_path.join("iosched/writes_starved")).unwrap_or_else(|_| "4".into());
                        let maxsec = SysfsReader::read_trimmed(dev.queue_path.join("max_sectors_kb")).unwrap_or_else(|_| "512".into());
                        let _ = fs::write(orig_path, format!("{}|{}|{}|{}|{}|{}|{}|{}\n", dev.name, ra, nr, rexp, wexp, batch, starv, maxsec));
                    }
                    if let Some(params) = crate::hardware::storage::StoragePolicy::profile_targets(dev, "performance") {
                        Self::apply_game_block_params(&dev.queue_path, &params);
                        Self::write_opt(dev.queue_path.join("iosched/front_merges"), "1");
                        // Cap active-gaming SD DMA bursts to 64KB (restored to 1024KB in game_off) so
                        // large coalesced transfers never trigger CRC errors or head-of-line block
                        // random 32-45KB .blk asset slices on external MicroSD cards.
                        Self::write_opt(dev.queue_path.join("max_sectors_kb"), "64");
                    }
                }
                continue;
            }
            if let Some(params) = crate::hardware::storage::StoragePolicy::profile_targets(dev, "performance") {
                let sched_candidates: &[&str] = match effective_type {
                    crate::hardware::capability::BlockDeviceType::Emmc => {
                        if kernel_ge_54 {
                            &["bfq", "mq-deadline", "deadline", "none"]
                        } else {
                            &["mq-deadline", "deadline", "bfq", "none"]
                        }
                    }
                    crate::hardware::capability::BlockDeviceType::Ufs
                    | crate::hardware::capability::BlockDeviceType::Nvme => &["ssg", "none", "mq-deadline", "deadline", "kyber", "bfq"],
                    crate::hardware::capability::BlockDeviceType::Sd => &["mq-deadline", "deadline", "kyber", "bfq", "none"],
                    _ => &["mq-deadline", "deadline", "kyber", "none"],
                };
                if let Some(chosen) = sched_candidates.iter().find(|&&c| dev.available_schedulers.iter().any(|s| s == c)) {
                    Self::write_opt(dev.queue_path.join("scheduler"), chosen);
                    if *chosen == "ssg" {
                        Self::write_opt(dev.queue_path.join("iosched/max_write_ratio"), "35");
                        Self::write_opt(dev.queue_path.join("iosched/boost_sync_read"), "1");
                    }
                }
                Self::apply_game_block_params(&dev.queue_path, &params);
                Self::write_opt(dev.queue_path.join("nomerges"), "0");
                if effective_type == crate::hardware::capability::BlockDeviceType::Ufs {
                    Self::set_ufs_clkgate(false);
                }
            }
        }

        // F2FS metadata cache retention, sequential directory readahead & anti-discard-stall protection
        if let Ok(entries) = fs::read_dir("/sys/fs/f2fs") {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() && entry.file_name() != "features" {
                    let is_ext_sd = entry.file_name().to_string_lossy().starts_with("mmcblk0");
                    Self::write_opt(p.join("ram_thresh"), "20");
                    Self::write_opt(p.join("readdir_ra"), "1");
                    Self::write_opt(p.join("ipu_policy"), if is_ext_sd { "0" } else { "3" });
                    Self::write_opt(p.join("discard_granularity"), "512");
                    Self::write_opt(p.join("max_victim_search"), "512");
                }
            }
        }

        // Virtual Memory & VFS Cache Shield (Hardware-Tiered: Protects 4GB RAM & eMMC FBE from reclaim thrashing)
        let mem = HardwareCapability::resolve_memory();
        let primary_type = crate::hardware::storage::StoragePolicy::primary_storage(&storage).map(|(_, t)| t);
        let has_emmc = storage.devices.iter().any(|d| d.device_type == crate::hardware::capability::BlockDeviceType::Emmc);
        let has_ufs = storage.devices.iter().any(|d| d.device_type == crate::hardware::capability::BlockDeviceType::Ufs);
        let tier = crate::hardware::DeviceTier::classify_with_vm_caps(
            mem.total_ram_mb,
            primary_type,
            has_emmc && !has_ufs,
            mountx_active,
            mem.mglru_supported,
            Path::new("/proc/sys/vm/extra_free_kbytes").exists(),
        )
        .with_zram(mem.zram_available);
        let vm = tier.vm_profile_targets("performance");

        Self::write_opt("/proc/sys/vm/vfs_cache_pressure", vm.vfs_cache_pressure.to_string());
        if Path::new("/proc/sys/vm/swappiness").exists()
            && !Path::new("/dev/lynx_orig_game_swappiness").exists()
        {
            if let Some(orig_swap) = Self::read_trimmed("/proc/sys/vm/swappiness") {
                let _ = fs::write("/dev/lynx_orig_game_swappiness", orig_swap);
            }
        }
        let game_swap = Self::compute_game_swappiness(&tier);
        crate::subsystems::MemoryController::sync_swappiness_controls(game_swap);
        if Path::new("/proc/sys/kernel/sol_game_boost").exists() {
            Self::write_opt(
                "/proc/sys/kernel/sol_game_boost",
                Self::compute_sol_game_boost(min_ratio).to_string(),
            );
        }
        Self::set_wifi_low_latency(true);
        if crate::subsystems::MemoryController::is_mglru_enabled_by_user()
            && Path::new("/sys/kernel/mm/lru_gen/min_ttl_ms").exists()
        {
            Self::write_opt("/sys/kernel/mm/lru_gen/min_ttl_ms", "500");
        }
        if crate::subsystems::DisplayController::active_refresh_rate_hz() >= 90 {
            Self::write_opt("/proc/sys/kernel/sched_latency_ns", "6000000");
            Self::write_opt("/proc/sys/kernel/sched_min_granularity_ns", "1000000");
            Self::write_opt("/proc/sys/kernel/sched_wakeup_granularity_ns", "750000");
            Self::write_opt("/proc/sys/kernel/sched_migration_cost_ns", "500000");
        } else {
            Self::write_opt("/proc/sys/kernel/sched_latency_ns", "8000000");
            Self::write_opt("/proc/sys/kernel/sched_min_granularity_ns", "1500000");
            Self::write_opt("/proc/sys/kernel/sched_wakeup_granularity_ns", "1500000");
            Self::write_opt("/proc/sys/kernel/sched_migration_cost_ns", "500000");
        }
        // Keep SurfaceFlinger auto_latch_unsignaled untouched (0) so Mali-G57 + ADPF HintSession pace frames without premature fence latches.
        Self::write_opt("/proc/sys/vm/watermark_boost_factor", "0");
        let extfrag_target = "750";
        Self::write_opt("/proc/sys/vm/extfrag_threshold", extfrag_target);
        Self::write_opt("/proc/sys/vm/compact_unevictable_allowed", "0");
        if !tier.is_emmc_primary && !tier.is_low_end_ram {
            Self::ensure_unfragmented_normal_zone();
        }
        Self::write_opt("/proc/sys/vm/min_free_kbytes", vm.min_free_kbytes.to_string());
        Self::write_opt("/proc/sys/vm/watermark_scale_factor", vm.watermark_scale_factor.to_string());
        Self::write_opt("/proc/sys/vm/extra_free_kbytes", vm.extra_free_kbytes.to_string());
        Self::write_opt("/proc/sys/vm/dirty_writeback_centisecs", vm.dirty_writeback_cs.to_string());
        Self::write_opt("/proc/sys/vm/dirty_expire_centisecs", vm.dirty_expire_cs.to_string());
        let game_dirty_bg = vm.dirty_background_ratio.to_string();
        let game_dirty_fg = vm.dirty_ratio.to_string();
        Self::write_opt("/proc/sys/vm/dirty_background_ratio", &game_dirty_bg);
        Self::write_opt("/proc/sys/vm/dirty_ratio", &game_dirty_fg);
        Self::write_opt("/sys/module/page_writeback/parameters/dirty_background_ratio", &game_dirty_bg);
        Self::write_opt("/sys/module/page_writeback/parameters/vm_dirty_ratio", &game_dirty_fg);
        crate::subsystems::zram::ZramController::disable_swap_readahead();
        Self::write_opt("/proc/sys/vm/stat_interval", "20");

        if mountx_active {
            let _ = std::fs::write("/dev/lynx_mountx_active", "1\n");
        } else {
            let _ = std::fs::remove_file("/dev/lynx_mountx_active");
        }

        // Dynamic Schedutil iowait_boost_enable across all CPU clusters
        for id in 0..16 {
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/iowait_boost_enable", id),
                "1",
            );
        }

        // 9. Qualcomm Snapdragon Platform Game Boost (KGSL, WALT, Core Control, CPU Boost)
        Self::write_opt(QcomHardware::KGSL_IDLE_TIMER, "120");
        Self::write_opt(QcomHardware::KGSL_THROTTLING, "0");
        Self::write_opt(QcomHardware::KGSL_THERMAL_PWRLEVEL, "0");
        Self::write_opt(QcomHardware::KGSL_PMQOS_ACTIVE_LATENCY, "0");
        let is_ext_qcom = ConfigStore::get("active_profile")
            .is_some_and(|p| p.trim().eq_ignore_ascii_case("extreme"));
        let game_adreno = if is_ext_qcom { "3" } else { "2" };
        Self::write_opt(QcomHardware::KGSL_ADRENOBOOST, game_adreno);
        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", game_adreno);
        Self::write_opt(QcomHardware::KGSL_SPTP_PC, "0");
        Self::write_opt(QcomHardware::KGSL_SKIPSAVERESTORE, "1");
        Self::write_opt(QcomHardware::KGSL_WAKE_NICE, "-20");
        Self::write_opt(QcomHardware::KGSL_GPU_LLC_SLICE, "1");

        // Qualcomm WALT Scheduler Gaming Latency (downmigrate first to comply with kernel down < up rule)
        Self::write_opt(QcomHardware::SCHED_BOOST, "1");
        Self::write_opt(QcomHardware::SCHED_DOWNMIGRATE, "50 70");
        Self::write_opt(QcomHardware::SCHED_UPMIGRATE, "65 85");
        Self::write_opt(QcomHardware::SCHED_WALT_ROTATE_BIG_TASKS, "1");
        Self::write_opt(QcomHardware::SCHED_MIN_TASK_UTIL_FOR_BOOST, "10");

        // Dynamic Core Control Active Core Unparking across any cluster topology (cpu3/cpu4/cpu6/cpu7)
        Self::tune_dynamic_core_ctl(true);

        // Qualcomm CPU Boost
        Self::write_opt(QcomHardware::CPU_BOOST_INPUT_MS, "80");
        Self::write_opt(QcomHardware::CPU_BOOST_SCHED_BOOST_ON_INPUT, "1");

        // 9. Active Game Flag
        let _ = fs::write("/dev/lynx_active_game", "1\n");

        // 10. Dynamic Low-Latency Network & Wi-Fi Silicon Engagement
        crate::subsystems::NetworkController::apply_game();

        // 11. Pressure-aware game entry memory policy: preserve 1-3+ recent apps when RAM headroom
        // is healthy, trim stale bloat (oom_score_adj >= 930) under moderate pressure, and perform
        // full eviction only when RAM/swap is genuinely tight.
        let protected_pkg = pkg
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                top_pid.and_then(|pid| {
                    fs::read_to_string(format!("/proc/{}/cmdline", pid))
                        .ok()
                        .map(|raw| raw.split('\0').next().unwrap_or("").trim().to_string())
                        .filter(|s| !s.is_empty())
                })
            });
        if let Some((mem_total, mem_free, mem_avail, swap_total, swap_free)) = Self::read_meminfo_snapshot() {
            let total_ram_mb = HardwareCapability::resolve_memory().total_ram_mb;
            match Self::evaluate_game_entry_mem_action(
                total_ram_mb,
                mem_total,
                mem_free,
                mem_avail,
                swap_total,
                swap_free,
            ) {
                GameEntryMemAction::PreserveMultitasking => {
                    Logger::info(format!(
                        "[GAME-ENTRY] Healthy RAM headroom (Avail={}MB, SwapFree={}MB) -> preserving recent multitasking apps.",
                        mem_avail / 1024,
                        swap_free / 1024
                    ));
                }
                GameEntryMemAction::TrimStaleBloat => {
                    let evicted = crate::subsystems::MemoryController::evict_cached_processes_with_min_adj(
                        protected_pkg.as_deref(),
                        930,
                    );
                    Logger::info(format!(
                        "[GAME-ENTRY] Moderate RAM pressure (Avail={}MB, SwapFree={}MB) -> trimmed {} stale cached bloat.",
                        mem_avail / 1024,
                        swap_free / 1024,
                        evicted
                    ));
                }
                GameEntryMemAction::FullEvict => {
                    let evicted = crate::subsystems::MemoryController::evict_cached_processes_with_min_adj(
                        protected_pkg.as_deref(),
                        900,
                    );
                    Logger::info(format!(
                        "[GAME-ENTRY] Tight RAM/swap (Avail={}MB, SwapFree={}MB) -> evicted {} cached processes (protected messaging/GMS/launchers).",
                        mem_avail / 1024,
                        swap_free / 1024,
                        evicted
                    ));
                }
            }
        }
        Self::prioritize_surfaceflinger(-20);

        let mut resolved_pid = pkg.and_then(Self::promote_package_to_top_app);
        if resolved_pid.is_none() {
            if let Some(pid) = top_pid {
                Self::optimize_pid(pid);
                resolved_pid = Some(pid);
            }
        }
        let pid_msg = if let Some(pid) = resolved_pid {
            format!(" [PID {} optimized]", pid)
        } else {
            String::new()
        };

        format!("Game Mode successfully engaged (UClamp: {}%, SchedLib, Audio MMAP, TouchBoost).{}", min_ratio, pid_msg)
    }

    /// Universal RAM-tiered game-entry memory gate so casual game switches keep 1-3+ recent apps
    /// alive when memory headroom is healthy, while trimming bloat or evicting fully under real pressure.
    pub fn evaluate_game_entry_mem_action(
        total_ram_mb: u64,
        mem_total_kb: u64,
        mem_free_kb: u64,
        mem_avail_kb: u64,
        swap_total_kb: u64,
        swap_free_kb: u64,
    ) -> GameEntryMemAction {
        if mem_total_kb == 0 {
            return GameEntryMemAction::PreserveMultitasking;
        }
        let (soft_avail_pct, soft_free_x10, soft_swap_pct, hard_avail_pct, hard_swap_pct) =
            if total_ram_mb > 0 && total_ram_mb <= 4500 {
                (50u64, 40u64, 70u64, 35u64, 45u64)
            } else if total_ram_mb > 0 && total_ram_mb <= 6500 {
                (42u64, 30u64, 65u64, 28u64, 40u64)
            } else {
                (35u64, 25u64, 55u64, 22u64, 35u64)
            };

        let avail_hard = mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(hard_avail_pct);
        let swap_hard = swap_total_kb > 0
            && swap_free_kb.saturating_mul(100) < swap_total_kb.saturating_mul(hard_swap_pct);
        if avail_hard || swap_hard {
            return GameEntryMemAction::FullEvict;
        }

        let avail_soft = mem_avail_kb.saturating_mul(100) < mem_total_kb.saturating_mul(soft_avail_pct);
        let free_soft = mem_free_kb.saturating_mul(1000) < mem_total_kb.saturating_mul(soft_free_x10);
        let swap_soft = swap_total_kb > 0
            && swap_free_kb.saturating_mul(100) < swap_total_kb.saturating_mul(soft_swap_pct);
        if avail_soft || free_soft || swap_soft {
            GameEntryMemAction::TrimStaleBloat
        } else {
            GameEntryMemAction::PreserveMultitasking
        }
    }

    /// Reads `/proc/meminfo` fields needed by universal game-entry & pressure decisions.
    fn read_meminfo_snapshot() -> Option<(u64, u64, u64, u64, u64)> {
        let meminfo = fs::read_to_string("/proc/meminfo").ok()?;
        let mut mem_total = 0u64;
        let mut mem_free = u64::MAX;
        let mut mem_avail = u64::MAX;
        let mut swap_total = 0u64;
        let mut swap_free = 0u64;
        for line in meminfo.lines() {
            let mut parts = line.split_whitespace();
            let Some(key) = parts.next() else { continue };
            let Some(val) = parts.next().and_then(|s| s.parse::<u64>().ok()) else { continue };
            match key {
                "MemTotal:" => mem_total = val,
                "MemFree:" => mem_free = val,
                "MemAvailable:" => mem_avail = val,
                "SwapTotal:" => swap_total = val,
                "SwapFree:" => swap_free = val,
                _ => {}
            }
        }
        Some((mem_total, mem_free, mem_avail, swap_total, swap_free))
    }

    /// Parses an integer `key=value` token from kernel `sd_reprobe` state output.
    pub(crate) fn parse_sd_state_u32(state_str: &str, key: &str) -> Option<u32> {
        let prefix = format!("{}=", key);
        state_str
            .split_whitespace()
            .find_map(|tok| tok.strip_prefix(&prefix))
            .and_then(|v| v.parse::<u32>().ok())
    }

    /// Pure policy decision for whether to reprobe external MicroSD (`48` for 24MHz DS recovery,
    /// `96` for SDR104 UHS recovery) under persistent kernel stable-ceiling, thermal, cooldown, and boot-attempt limits.
    pub(crate) fn resolve_sd_reprobe_target(
        state_str: &str,
        bat_temp_decideg: i32,
        max_batt_decideg: i32,
        attempts: u32,
        elapsed_since_last: u64,
    ) -> Option<&'static str> {
        if attempts >= 2 {
            return None;
        }
        let cap_hz = Self::parse_sd_state_u32(state_str, "cap_hz").unwrap_or(0);
        let sclk = Self::parse_sd_state_u32(state_str, "sclk").unwrap_or(0);
        let stepdowns = Self::parse_sd_state_u32(state_str, "stepdowns").unwrap_or(0);
        if state_str.contains("hs=0") {
            if cap_hz > 0 && cap_hz < 48_000_000 {
                return None;
            }
            if bat_temp_decideg <= 365 && elapsed_since_last >= 300 {
                return Some("48");
            }
            return None;
        }
        // Never silently promote 39MHz SD_HS cards or previously stepped-down cards to 96MHz SDR104
        // (avoids 96 -> 78 -> 48 -> 39 -> 24 MHz CRC cascade via 1.8V<->3.3V reprobe).
        if state_str.contains("sdr104=0")
            && stepdowns == 0
            && (sclk == 0 || sclk >= 45_000_000)
            && (cap_hz == 0 || cap_hz >= 96_000_000)
            && bat_temp_decideg <= max_batt_decideg
            && elapsed_since_last >= 600
        {
            return Some("96");
        }
        None
    }

    /// Pure policy decision for whether to reprobe external MicroSD back to 96MHz SDR104.
    #[cfg(test)]
    pub(crate) fn should_reprobe_sd_uhs(
        state_str: &str,
        bat_temp_decideg: i32,
        max_batt_decideg: i32,
        attempts: u32,
        elapsed_since_last: u64,
    ) -> bool {
        Self::resolve_sd_reprobe_target(
            state_str,
            bat_temp_decideg,
            max_batt_decideg,
            attempts,
            elapsed_since_last,
        ) == Some("96")
    }

    /// Safely restores external MicroSD out of 24MHz Default-Speed (`-> 48MHz HS`) or 48MHz HS (`-> 96MHz SDR104`)
    /// when cool & idle, with persistent stable-ceiling awareness, cooldowns, and max 2 attempts per boot.
    pub fn ensure_sd_uhs_96mhz_if_cool(max_batt_decideg: i32) -> bool {
        static LAST_SD_REPROBE_SECS: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        static SD_REPROBE_ATTEMPTS: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
        let reprobe_path = Path::new("/sys/devices/platform/externdevice/sd_reprobe");
        if !reprobe_path.exists() {
            return false;
        }
        let state = match fs::read_to_string(reprobe_path) {
            Ok(s) => s,
            Err(_) => return false,
        };
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_SD_REPROBE_SECS.load(std::sync::atomic::Ordering::Relaxed);
        let elapsed = if last == 0 { u64::MAX } else { now_secs.saturating_sub(last) };
        let attempts = SD_REPROBE_ATTEMPTS.load(std::sync::atomic::Ordering::Relaxed);
        let bat_temp = fs::read_to_string("/sys/class/power_supply/battery/temp")
            .ok()
            .and_then(|s| s.trim().parse::<i32>().ok())
            .unwrap_or(350);
        let Some(target) = Self::resolve_sd_reprobe_target(&state, bat_temp, max_batt_decideg, attempts, elapsed) else {
            return false;
        };
        LAST_SD_REPROBE_SECS.store(now_secs, std::sync::atomic::Ordering::Relaxed);
        let attempt_num = SD_REPROBE_ATTEMPTS.fetch_add(1, std::sync::atomic::Ordering::Relaxed) + 1;
        let desc = if target == "48" { "48MHz HS" } else { "96MHz SDR104" };
        Logger::info(format!(
            "[SD-UHS] MicroSD speed recovery (batt {:.1}°C, attempt {}/2) -> reprobing {} in background.",
            bat_temp as f32 / 10.0,
            attempt_num,
            desc
        ));
        std::thread::spawn(move || {
            let _ = SysfsWriter::write(
                Path::new("/sys/devices/platform/externdevice/sd_reprobe"),
                target,
                WriteMode::ForcePermission,
            );
        });
        true
    }

    /// Disengages game mode, restoring standard system responsiveness and scheduler balance.
    pub fn game_off() -> String {
        // 0. Release Sol Kernel game PID lock BEFORE restoring top-app cpu.uclamp.min baseline
        Self::sync_sol_game_pid(0);

        // 1. Unfreeze OEM Throttlers & restore game-only DevOpts cleanly to baseline
        // Note: MicroSD speed recovery runs later from runner's steady cool-idle loop (<= 36.5°C),
        // never immediately on hot game exit.
        ThermalController::unfreeze_oem_throttlers();
        crate::subsystems::DevOptsController::restore_game_exit();

        // 2. Reset UCLAMP (restore cpuctl, cgroup2, legacy cpuset, and global sysctl)
        let orig_uclamp_min = fs::read_to_string("/dev/lynx_orig_cpuctl_uclamp_min")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "0".to_string());
        let orig_uclamp_lat = fs::read_to_string("/dev/lynx_orig_cpuctl_uclamp_lat")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "0".to_string());
        Self::write_opt("/dev/cpuctl/top-app/cpu.uclamp.min", &orig_uclamp_min);
        Self::write_opt("/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive", &orig_uclamp_lat);
        Self::write_opt("/sys/fs/cgroup/top-app/cpu.uclamp.min", &orig_uclamp_min);
        Self::write_opt("/sys/fs/cgroup/top-app/cpu.uclamp.latency_sensitive", &orig_uclamp_lat);
        Self::write_opt("/dev/cpuset/top-app/cpu.uclamp.min", "0");
        Self::write_opt("/proc/sys/kernel/sched_util_clamp_min", "0");
        let _ = fs::remove_file("/dev/lynx_orig_cpuctl_uclamp_min");
        let _ = fs::remove_file("/dev/lynx_orig_cpuctl_uclamp_lat");

        // Restore background / system-background UCLAMP max ceilings cleanly
        let orig_bg_max = fs::read_to_string("/dev/lynx_orig_bg_uclamp_max")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "max".to_string());
        let orig_sysbg_max = fs::read_to_string("/dev/lynx_orig_sysbg_uclamp_max")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "max".to_string());
        Self::write_opt("/dev/cpuctl/background/cpu.uclamp.max", &orig_bg_max);
        Self::write_opt("/dev/cpuctl/system-background/cpu.uclamp.max", &orig_sysbg_max);
        Self::write_opt("/sys/fs/cgroup/background/cpu.uclamp.max", "max");
        Self::write_opt("/sys/fs/cgroup/system-background/cpu.uclamp.max", "max");
        let _ = fs::remove_file("/dev/lynx_orig_bg_uclamp_max");
        let _ = fs::remove_file("/dev/lynx_orig_sysbg_uclamp_max");

        // Restore tier-aware Balanced schedutil rate limits
        let tier = crate::hardware::DeviceTier::cached_live();
        let is_single_cluster = HardwareCapability::resolve_cpu().policies.len() <= 1;
        let (little_up, little_dn) = tier.balance_schedutil_rates(true, is_single_cluster);
        let (big_up, big_dn) = tier.balance_schedutil_rates(false, is_single_cluster);
        for id in 0..16 {
            let (up_us, down_us) = if is_single_cluster || id == 0 {
                (little_up, little_dn)
            } else {
                (big_up, big_dn)
            };
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/up_rate_limit_us", id),
                up_us,
            );
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/down_rate_limit_us", id),
                down_us,
            );
        }
        Self::write_opt("/sys/devices/system/cpu/cpufreq/schedutil/up_rate_limit_us", little_up);
        Self::write_opt("/sys/devices/system/cpu/cpufreq/schedutil/down_rate_limit_us", little_dn);

        // 3. Clear Sched Lib only on kernels exposing Qualcomm/WALT sched_lib_name
        if Path::new("/proc/sys/kernel/sched_lib_name").exists() {
            Self::write_opt("/proc/sys/kernel/sched_lib_name", "");
            Self::write_opt("/proc/sys/kernel/sched_lib_mask_force", "0");
        }
        Self::write_opt("/proc/sys/kernel/sched_latency_ns", "10000000");
        Self::write_opt("/proc/sys/kernel/sched_min_granularity_ns", "3000000");
        Self::write_opt("/proc/sys/kernel/sched_wakeup_granularity_ns", "2000000");
        Self::write_opt("/proc/sys/kernel/sched_migration_cost_ns", "500000");
        // Android 14 SurfaceFlinger relies on debug.sf.auto_latch_unsignaled=1 (AutoSingleLayer)
        // for 120 Hz pacing on Mali-G57 + MT6781; never force it to 0 on game exit.
        Self::prioritize_surfaceflinger(-8);

        // 4. Reset Audio Multiplier
        let _ = Command::new("setprop").args(&["af.fast_track_multiplier", "2"]).output();

        // 5. Remove active game flag first so TouchDetector cannot race with Refresh Rate restoration
        let _ = fs::remove_file("/dev/lynx_active_game");
        let _ = crate::subsystems::DisplayController::restore_refresh_rate();

        // Touch Game Mode Nodes Reset
        const TOUCH_NODES: &[&str] = &[
            "/sys/class/touch/touch_dev/touch_game_mode",
            "/sys/devices/virtual/touch/touch_dev/bump_sample_rate",
            "/proc/touchscreen/game_mode",
            "/sys/devices/platform/tp_wake_switch/game_mode",
        ];
        for node in TOUCH_NODES {
            Self::write_opt(node, "0");
        }

        // 6. Universal GPU Clock Restore: clear game peak lock, preserve saved user GPU lock if configured, else reset to Auto DVFS
        crate::subsystems::GpuController::clear_game_peak_lock();
        let saved_locked = ConfigStore::get("gpu.is_locked")
            .map(|v| v == "true" || v == "1")
            .unwrap_or(false);
        let saved_freq = ConfigStore::get("gpu.locked_freq_mhz")
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(0);
        if saved_locked && saved_freq > 0 {
            crate::subsystems::GpuController::apply_freq_ephemeral(saved_freq, Some(saved_freq));
        } else {
            crate::subsystems::GpuController::apply_freq_ephemeral(0, Some(0));
        }
        Self::restore_prime_cores_after_game();
        Self::restore_offloaded_irqs();
        let cap_for_reclaim = HardwareCapability::resolve();
        let topo_for_reclaim = TopologyMasks::from_policies(&cap_for_reclaim.cpu.policies, cap_for_reclaim.cpu.total_cores);
        Self::offload_kswapd_kcompactd(&topo_for_reclaim, false);

        // Restore MediaTek GPU limit table (gpufreq v1 + gpufreqv2)
        MtkHardware::set_gpufreq_thermal_limit_bypass(false);
        Self::write_opt("/sys/kernel/ged/hal/gpu_boost_level", "0");
        Self::write_opt("/sys/kernel/ged/hal/dvfs_loading_mode", "1");

        // Reset MediaTek GED, FPSGO, and PPM Hooks completely (zero game-mode residue; sol_game_pid cleared upfront)
        LAST_GX_TOP_PID.store(0, std::sync::atomic::Ordering::Relaxed);
        Self::write_opt("/sys/module/ged/parameters/gx_top_app_pid", "0");
        if let Some(map) = PREV_THREAD_TICKS.get() {
            if let Ok(mut g) = map.lock() {
                g.clear();
            }
        }
        if let Some(set) = INITIALIZED_PIDS.get() {
            if let Ok(mut g) = set.lock() {
                g.clear();
            }
        }
        Self::write_opt(MtkHardware::GED_GX_GAME_MODE, "0");
        Self::write_opt(MtkHardware::GED_GX_BOOST_ON, "0");
        Self::write_opt(MtkHardware::GED_GX_FORCE_CPU_BOOST, "0");
        Self::write_opt(MtkHardware::GED_FB_DVFS_THRESHOLD, "80");
        Self::write_opt(MtkHardware::GED_BOOST_AMP, "0");
        Self::write_opt(MtkHardware::GED_BOOST_EXTRA, "0");
        Self::write_opt(MtkHardware::GED_GPU_IDLE, "100");
        Self::write_opt(MtkHardware::GED_MONITOR_3D_FENCE_DISABLE, "0");
        Self::write_opt("/sys/kernel/fpsgo/fbt/switch_idleprefer", "1");
        Self::write_opt("/sys/kernel/fpsgo/fbt/enable_switch_down_throttle", "1");
        Self::write_opt(MtkHardware::FBT_CPU_BOOST_AFFINITY, "0");
        Self::write_opt("/sys/kernel/fpsgo/common/gpu_block_boost", "0 0 -1");
        Self::write_opt("/sys/kernel/fpsgo/common/force_onoff", "0");
        if Path::new("/dev/lynx_orig_ged_t_cpu").exists() {
            if let Ok(orig_t) = fs::read_to_string("/dev/lynx_orig_ged_t_cpu") {
                let t = orig_t.trim();
                if !t.is_empty() {
                    Self::write_opt("/sys/module/ged/parameters/target_t_cpu_remained", t);
                }
            }
            let _ = fs::remove_file("/dev/lynx_orig_ged_t_cpu");
        } else {
            let bal_hz = crate::subsystems::DisplayController::active_refresh_hz();
            let bal_t_cpu = crate::subsystems::DisplayController::ged_target_cpu_remained_ns(bal_hz, false);
            Self::write_opt("/sys/module/ged/parameters/target_t_cpu_remained", bal_t_cpu.to_string());
        }

        Self::write_opt(MtkHardware::FPSGO_FBT_THRM_TEMP_TH, "65");
        Self::write_opt(MtkHardware::FPSGO_FBT_THRM_LIMIT_CPU, "1");
        Self::write_opt(MtkHardware::FBT_CPU_RESCUE_SECOND, "0");
        Self::write_opt(MtkHardware::FBT_CPU_RESCUE_PERCENT, "0");
        Self::write_opt(MtkHardware::FBT_CPU_CM_BIG_CAP, "100");
        Self::write_opt(MtkHardware::FBT_CPU_BHR_OPP, "1");
        Self::write_opt(MtkHardware::FBT_CPU_GCC_ENABLE, "0");
        Self::write_opt("/proc/sys/kernel/sol_game_boost", "0");

        let active_prof_for_st = ConfigStore::get("active_profile").unwrap_or_else(|| "balance".to_string());
        let norm_prof_for_st = match active_prof_for_st.trim().to_ascii_lowercase().as_str() {
            "balanced" | "default" | "" => "balance",
            "extreme" => "extreme",
            "performance" => "performance",
            "powersave" | "battery" => "powersave",
            "dormant" => "dormant",
            _ => "balance",
        };
        if let Some(sys_boost_id) = MtkHardware::resolve_ppm_policy_id("PPM_POLICY_SYS_BOOST") {
            let flag = if matches!(norm_prof_for_st, "powersave" | "dormant") { "0" } else { "1" };
            Self::write_opt(MtkHardware::PPM_POLICY_STATUS, format!("{} {}", sys_boost_id, flag));
        }
        let ta_restore = match norm_prof_for_st {
            "extreme" => "100",
            "performance" => "60",
            _ => "0",
        };
        Self::write_opt(MtkHardware::PERFMGR_TA_BOOST, ta_restore);
        Self::write_opt(MtkHardware::PERFMGR_BIG_TASK_ROTATION, "1");

        // EAS Schedtune Top-App Restore to active profile baseline & Unlock Shield
        let (st_top, _, _) = crate::hardware::DeviceTier::cached_live().stune_targets(norm_prof_for_st);
        let st_high = if matches!(norm_prof_for_st, "extreme") { "1" } else { "0" };
        Self::write_opt("/dev/stune/top-app/schedtune.boost", st_top);
        Self::write_opt("/dev/stune/top-app/schedtune.prefer_idle", "1");
        Self::write_opt("/dev/stune/top-app/schedtune.prefer_high_cap", st_high);
        crate::subsystems::SchedulerGuardian::enforce_permission_shield(false);

        let mem_info = HardwareCapability::resolve_memory();
        let (mali_4k, mali_2m, mali_dvfs_period, mali_power_policy) =
            crate::subsystems::GpuController::compute_mali_pool_targets(mem_info.total_ram_mb, norm_prof_for_st);
        for entry in MtkHardware::mali_sysfs_paths() {
            Self::write_opt(entry.join("dvfs_period"), mali_dvfs_period);
            Self::write_opt(entry.join("power_policy"), mali_power_policy);
            Self::write_opt(entry.join("js_scheduling_period"), "100");
            Self::write_opt(entry.join("js_ctx_scheduling_mode"), "1");
            crate::subsystems::GpuController::sync_mali_mempool_dir(&entry, mali_4k, mali_2m);
        }
        Self::write_opt("/sys/kernel/ged/hal/dvfs_margin_value", "25");
        Self::write_opt("/sys/kernel/ged/hal/timer_base_dvfs_margin", "0");
        Self::write_opt("/sys/kernel/ged/hal/loading_base_dvfs_step", "5");
        let save_wq = Path::new("/dev/lynx_orig_wq_power_efficient");
        if save_wq.exists() {
            if let Ok(orig) = fs::read_to_string(save_wq) {
                let t = orig.trim();
                if !t.is_empty() {
                    Self::write_opt("/sys/module/workqueue/parameters/power_efficient", t);
                }
            }
            let _ = fs::remove_file(save_wq);
        }
        let save_be = Path::new("/dev/lynx_orig_ged_boost_extra");
        if save_be.exists() {
            if let Ok(orig) = fs::read_to_string(save_be) {
                let t = orig.trim();
                if !t.is_empty() {
                    Self::write_opt("/sys/module/ged/parameters/boost_extra", t);
                }
            }
            let _ = fs::remove_file(save_be);
        }
        Self::write_opt(MtkHardware::LYNX_THERMAL_SILENCER, "0");
        MtkHardware::restore_orig_imax();
        Self::write_opt(MtkHardware::CPUFREQ_IMAX_THERMAL_PROTECT, "1");
        MtkHardware::restore_orig_gpu_max_khz();
        MtkHardware::boost_ddr_peak(false);
        let pm_save_path = Path::new("/dev/lynx_orig_mali_pm_poweroff");
        if pm_save_path.exists() {
            if let Ok(orig) = fs::read_to_string(pm_save_path) {
                let t = orig.trim();
                if !t.is_empty() {
                    for entry in MtkHardware::mali_sysfs_paths() {
                        Self::write_opt(entry.join("pm_poweroff"), t);
                    }
                }
            }
            let _ = fs::remove_file(pm_save_path);
        }
        Self::write_opt(MtkHardware::FPSGO_ULTRA_RESCUE, "0");

        // Restore Dynamic Storage to Balanced Targets (Respecting MountX protection)
        let mountx = crate::subsystems::IoController::detect_mountx();
        let storage = HardwareCapability::resolve_storage();
        for dev in &storage.devices {
            if !dev.queue_path.is_dir() || mountx.is_disk_protected(&dev.name) {
                continue;
            }
            if let Some(params) = crate::hardware::storage::StoragePolicy::profile_targets(dev, "balance") {
                Self::write_opt(dev.queue_path.join("read_ahead_kb"), params.read_ahead_kb.to_string());
                if !dev.name.starts_with("dm-") {
                    if let Some(nr) = params.nr_requests {
                        Self::write_opt(dev.queue_path.join("nr_requests"), nr.to_string());
                    }
                    if let Some(msk) = params.max_sectors_kb {
                        Self::write_opt(dev.queue_path.join("max_sectors_kb"), msk.to_string());
                    }
                    let target_iostats = if dev.name.starts_with("zram") { "0" } else { "1" };
                    Self::write_opt(dev.queue_path.join("iostats"), target_iostats);
                    Self::write_opt(dev.queue_path.join("rq_affinity"), params.rq_affinity.to_string());
                }
            }
        }
        let tier = crate::hardware::DeviceTier::detect_live();
        if let Ok(entries) = fs::read_dir("/sys/fs/f2fs") {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() && entry.file_name() != "features" {
                    let is_ext_sd = entry.file_name().to_string_lossy().starts_with("mmcblk0");
                    Self::write_opt(p.join("ram_thresh"), "10");
                    Self::write_opt(p.join("ipu_policy"), if is_ext_sd { "0" } else { "2" });
                    Self::write_opt(p.join("max_victim_search"), "16");
                    Self::write_opt(
                        p.join("discard_granularity"),
                        if tier.is_emmc_primary { "64" } else { "16" },
                    );
                }
            }
        }

        // Restore Virtual Memory & VFS Cache according to device hardware tier
        Self::set_wifi_low_latency(false);
        let vm = tier.vm_profile_targets("balance");
        let eff_min_free = crate::hardware::DeviceTier::compute_min_free_kbytes_for_storage(
            tier.total_ram_mb,
            tier.is_emmc_primary,
        );
        Self::write_opt("/proc/sys/vm/vfs_cache_pressure", vm.vfs_cache_pressure.to_string());
        let restored_swap = fs::read_to_string("/dev/lynx_orig_game_swappiness")
            .ok()
            .and_then(|s| s.trim().parse::<u32>().ok())
            .unwrap_or(vm.swappiness);
        let _ = fs::remove_file("/dev/lynx_orig_game_swappiness");
        crate::subsystems::MemoryController::sync_swappiness_controls(restored_swap);
        if crate::subsystems::MemoryController::is_mglru_enabled_by_user()
            && Path::new("/sys/kernel/mm/lru_gen/min_ttl_ms").exists()
        {
            let ttl_ms = if matches!(norm_prof_for_st, "performance" | "extreme") {
                "500"
            } else {
                crate::subsystems::MemoryController::mglru_min_ttl_ms_for_tier(
                    restored_swap,
                    tier.is_low_end_ram,
                )
            };
            Self::write_opt("/sys/kernel/mm/lru_gen/min_ttl_ms", ttl_ms);
        }
        Self::write_opt("/proc/sys/vm/min_free_kbytes", eff_min_free.to_string());
        let has_dirty_bytes_caps = if let Some((bg_b, fg_b)) = tier.dirty_bytes_caps("balance") {
            Self::write_opt("/proc/sys/vm/dirty_background_bytes", bg_b.to_string());
            Self::write_opt("/proc/sys/vm/dirty_bytes", fg_b.to_string());
            true
        } else {
            false
        };
        Self::write_opt("/proc/sys/vm/stat_interval", "1");
        Self::write_opt("/proc/sys/vm/extra_free_kbytes", vm.extra_free_kbytes.to_string());
        Self::write_opt("/proc/sys/vm/watermark_scale_factor", vm.watermark_scale_factor.to_string());
        Self::write_opt("/proc/sys/vm/watermark_boost_factor", "0");
        let extfrag_restore = if matches!(norm_prof_for_st, "performance" | "extreme")
            && !tier.is_low_end_ram
            && !tier.is_emmc_primary
        {
            "350"
        } else {
            "750"
        };
        Self::write_opt("/proc/sys/vm/extfrag_threshold", extfrag_restore);

        for id in 0..16 {
            Self::write_opt(
                format!("/sys/devices/system/cpu/cpufreq/policy{}/schedutil/iowait_boost_enable", id),
                "0",
            );
        }

        // 7. Reset Qualcomm Snapdragon KGSL, WALT, and Core Control Hooks
        Self::write_opt(QcomHardware::KGSL_IDLE_TIMER, "80");
        Self::write_opt(QcomHardware::KGSL_THROTTLING, "1");
        Self::write_opt(QcomHardware::KGSL_THERMAL_PWRLEVEL, "0");
        Self::write_opt(QcomHardware::KGSL_PMQOS_ACTIVE_LATENCY, "100");
        let restore_adreno = match norm_prof_for_st {
            "extreme" => "3",
            "performance" => "2",
            "powersave" | "dormant" => "0",
            _ => "1",
        };
        Self::write_opt(QcomHardware::KGSL_ADRENOBOOST, restore_adreno);
        Self::write_opt("/sys/class/kgsl/kgsl-3d0/adrenoboost", restore_adreno);
        Self::write_opt(QcomHardware::KGSL_BUS_SPLIT, "1");
        Self::write_opt(QcomHardware::KGSL_FORCE_BUS_ON, "0");
        Self::write_opt(QcomHardware::KGSL_FORCE_CLK_ON, "0");
        Self::write_opt(QcomHardware::KGSL_FORCE_RAIL_ON, "0");
        Self::write_opt(QcomHardware::KGSL_GPU_LLC_SLICE, "0");
        Self::write_opt(QcomHardware::KGSL_SPTP_PC, "1");
        Self::write_opt(QcomHardware::KGSL_SKIPSAVERESTORE, "0");
        Self::write_opt(QcomHardware::KGSL_WAKE_NICE, "0");

        // Qualcomm WALT Scheduler Balanced Baseline (upmigrate first when raising thresholds)
        Self::write_opt(QcomHardware::SCHED_UPMIGRATE, "85 95");
        Self::write_opt(QcomHardware::SCHED_DOWNMIGRATE, "65 85");
        Self::write_opt(QcomHardware::SCHED_BOOST, "0");
        Self::write_opt(QcomHardware::SCHED_WALT_ROTATE_BIG_TASKS, "0");
        Self::write_opt(QcomHardware::SCHED_MIN_TASK_UTIL_FOR_BOOST, "15");

        // Dynamic Core Control Reset across any cluster topology
        Self::tune_dynamic_core_ctl(false);

        // Qualcomm CPU Boost Reset
        Self::write_opt(QcomHardware::CPU_BOOST_INPUT_MS, "40");
        Self::write_opt(QcomHardware::CPU_BOOST_SCHED_BOOST_ON_INPUT, "0");

        // Restore physical block device runtime PM (`auto`) & UFS clock gating so standby battery drain stays untouched.
        Self::restore_block_runtime_pm();
        Self::set_ufs_clkgate(true);

        // Restore MountX-protected SD queue & smooth compile/download writeback pacing
        let orig_sd_path = Path::new("/dev/lynx_orig_sd_io");
        if let Ok(saved) = fs::read_to_string(orig_sd_path) {
            let parts: Vec<&str> = saved.trim().split('|').collect();
            if parts.len() >= 6 {
                let q = Path::new("/sys/block").join(parts[0]).join("queue");
                if q.is_dir() {
                    Self::write_opt(q.join("read_ahead_kb"), parts[1]);
                    Self::write_opt(q.join("nr_requests"), parts[2]);
                    Self::write_opt(q.join("iosched/read_expire"), parts[3]);
                    Self::write_opt(q.join("iosched/write_expire"), parts[4]);
                    Self::write_opt(q.join("iosched/fifo_batch"), parts[5]);
                    if parts.len() >= 7 {
                        Self::write_opt(q.join("iosched/writes_starved"), parts[6]);
                    }
                    if parts.len() >= 8 {
                        Self::write_opt(q.join("max_sectors_kb"), parts[7]);
                    }
                }
            }
            let _ = fs::remove_file(orig_sd_path);
        }
        Self::write_opt("/proc/sys/vm/dirty_writeback_centisecs", vm.dirty_writeback_cs.to_string());
        Self::write_opt("/proc/sys/vm/dirty_expire_centisecs", vm.dirty_expire_cs.to_string());
        // Only write dirty ratios when dirty_bytes caps weren't applied — writing ratios zeroes byte caps in Linux!
        if !has_dirty_bytes_caps {
            Self::write_opt("/proc/sys/vm/dirty_background_ratio", vm.dirty_background_ratio.to_string());
            Self::write_opt("/proc/sys/vm/dirty_ratio", vm.dirty_ratio.to_string());
            Self::write_opt("/sys/module/page_writeback/parameters/dirty_background_ratio", vm.dirty_background_ratio.to_string());
            Self::write_opt("/sys/module/page_writeback/parameters/vm_dirty_ratio", vm.dirty_ratio.to_string());
        }
        // Reset boost_upper_bound if supported by FPSGO/FBT
        Self::write_opt("/sys/kernel/fpsgo/fbt/boost_upper_bound", "0");
        Self::write_opt("/sys/module/fbt_cpu/parameters/boost_upper_bound", "0");

        // 8. Remove Active Game Flag & reset adaptive pacing state
        let _ = fs::remove_file("/dev/lynx_active_game");
        if let Some(map) = ACTIVE_GAME_HOT_TIDS.get() {
            if let Ok(mut guard) = map.lock() {
                guard.0 = 0;
                guard.1.clear();
            }
        }
        LIGHT_LOAD_STREAK.store(0, std::sync::atomic::Ordering::Relaxed);
        THERMAL_STEP_ACTIVE.store(false, std::sync::atomic::Ordering::Relaxed);
        ADAPTIVE_LAST_FLOOR_PCT.store(0, std::sync::atomic::Ordering::Relaxed);

        // 9. Always restore NetworkController baseline on game exit so game_on() radio tweaks never leak
        // into extreme, powersave, or dormant.
        match norm_prof_for_st {
            "powersave" | "dormant" => {
                let _ = crate::subsystems::NetworkController::apply_preset("oem");
            }
            _ => {
                let _ = crate::subsystems::NetworkController::apply_balance();
            }
        }

        // 10. Drain any deferred AOT game compilations safely in the background now that gameplay ended
        Self::drain_deferred_aot_packages();

        "Game Mode disengaged (Restored Balanced EAS, Network, and Audio profiles).".to_string()
    }

    fn enforce_game_uclamp(min_ratio: u32, save_orig: bool) {
        let cpuctl_min_path = "/dev/cpuctl/top-app/cpu.uclamp.min";
        let cpuctl_max_path = "/dev/cpuctl/top-app/cpu.uclamp.max";
        let cpuctl_lat_path = "/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive";
        if Path::new(cpuctl_min_path).exists() {
            if save_orig && !Path::new("/dev/lynx_orig_cpuctl_uclamp_min").exists() {
                if let Some(orig) = Self::read_trimmed(cpuctl_min_path) {
                    let _ = fs::write("/dev/lynx_orig_cpuctl_uclamp_min", orig);
                }
            }
            let cpuctl_max = Self::read_trimmed(cpuctl_max_path);
            let cpuctl_val = format_uclamp_min_for_max(min_ratio, cpuctl_max.as_deref());
            Self::write_opt(cpuctl_min_path, &cpuctl_val);
        }
        if Path::new(cpuctl_lat_path).exists() {
            if save_orig && !Path::new("/dev/lynx_orig_cpuctl_uclamp_lat").exists() {
                if let Some(orig) = Self::read_trimmed(cpuctl_lat_path) {
                    let _ = fs::write("/dev/lynx_orig_cpuctl_uclamp_lat", orig);
                }
            }
            Self::write_opt(cpuctl_lat_path, "1");
        }
        let cg2_min_path = "/sys/fs/cgroup/top-app/cpu.uclamp.min";
        if Path::new(cg2_min_path).exists() {
            let cg2_max = Self::read_trimmed("/sys/fs/cgroup/top-app/cpu.uclamp.max");
            let cg2_val = format_uclamp_min_for_max(min_ratio, cg2_max.as_deref());
            Self::write_opt(cg2_min_path, &cg2_val);
            Self::write_opt("/sys/fs/cgroup/top-app/cpu.uclamp.latency_sensitive", "1");
        }
        if Path::new("/dev/cpuset/top-app/cpu.uclamp.min").exists() {
            let legacy_max = Self::read_trimmed("/dev/cpuset/top-app/cpu.uclamp.max");
            let legacy_val = format_uclamp_min_for_max(min_ratio, legacy_max.as_deref());
            Self::write_opt("/dev/cpuset/top-app/cpu.uclamp.min", &legacy_val);
        }
        let has_cgroup_uclamp = Path::new(cpuctl_min_path).exists()
            || Path::new(cg2_min_path).exists()
            || Path::new("/dev/cpuset/top-app/cpu.uclamp.min").exists();
        if has_cgroup_uclamp {
            // Keep global sched_util_clamp_min at 0 when per-cgroup top-app uclamp exists
            // so background/sync/kworker threads never contend with top-app on Big Cores.
            Self::write_opt("/proc/sys/kernel/sched_util_clamp_min", "0");
        } else {
            let sysctl_uclamp = ((min_ratio * 1024) / 100).to_string();
            Self::write_opt("/proc/sys/kernel/sched_util_clamp_min", &sysctl_uclamp);
        }

        // Cap background / system-background cgroups tightly during gameplay so social/sync services
        // cannot boost onto max capacity and steal thermal/CPU/I/O headroom from top-app.
        for (cpuctl_path, cg2_path, save_path, cap_pct) in [
            (
                "/dev/cpuctl/background/cpu.uclamp.max",
                "/sys/fs/cgroup/background/cpu.uclamp.max",
                "/dev/lynx_orig_bg_uclamp_max",
                15u32,
            ),
            (
                "/dev/cpuctl/system-background/cpu.uclamp.max",
                "/sys/fs/cgroup/system-background/cpu.uclamp.max",
                "/dev/lynx_orig_sysbg_uclamp_max",
                35u32,
            ),
        ] {
            if Path::new(cpuctl_path).exists() {
                let orig = Self::read_trimmed(cpuctl_path);
                if save_orig && !Path::new(save_path).exists() {
                    if let Some(ref o) = orig {
                        let _ = fs::write(save_path, o);
                    }
                }
                let val = format_uclamp_min_for_max(cap_pct, orig.as_deref());
                Self::write_opt(cpuctl_path, &val);
            }
            if Path::new(cg2_path).exists() {
                let cur = Self::read_trimmed(cg2_path);
                let val = format_uclamp_min_for_max(cap_pct, cur.as_deref());
                Self::write_opt(cg2_path, &val);
            }
        }

        // Re-apply permission shield after writing so PowerHAL/mtkpower (UID system) cannot drop
        // top-app uclamp.min back to 25% or GED gpu_bottom_freq back to 300 MHz mid-gameplay.
        crate::subsystems::SchedulerGuardian::enforce_permission_shield(true);
    }

    /// Disables runtime PM autosuspend (`power/control = on`) for a physical block device during
    /// active gameplay, saving original state once so `game_off` restores `auto` cleanly.
    fn disable_block_runtime_pm(block_dir: &Path, dev_name: &str) {
        let pm_ctrl = block_dir.join("device/power/control");
        if !pm_ctrl.exists() {
            return;
        }
        let save_file = Path::new("/dev/lynx_orig_blk_pm");
        let existing = fs::read_to_string(save_file).unwrap_or_default();
        let prefix = format!("{}|", dev_name);
        if !existing.lines().any(|l| l.starts_with(&prefix)) {
            if let Some(orig) = Self::read_trimmed(&pm_ctrl) {
                let mut updated = existing;
                if !updated.is_empty() && !updated.ends_with('\n') {
                    updated.push('\n');
                }
                updated.push_str(&format!("{}|{}|{}\n", dev_name, pm_ctrl.display(), orig));
                let _ = fs::write(save_file, updated);
            }
        }
        Self::write_opt(&pm_ctrl, "on");
    }

    fn set_ufs_clkgate(enable: bool) {
        let val = if enable { "1" } else { "0" };
        let bootdev = Path::new("/sys/devices/platform/bootdevice/clkgate_enable");
        if bootdev.exists() {
            Self::write_opt(bootdev, val);
        }
        for scan_root in ["/sys/devices/platform/soc", "/sys/devices/platform"] {
            if let Ok(entries) = fs::read_dir(scan_root) {
                for entry in entries.flatten() {
                    let name = entry.file_name().to_string_lossy().to_ascii_lowercase();
                    if name.ends_with(".ufshc") {
                        let cg = entry.path().join("clkgate_enable");
                        if cg.exists() {
                            Self::write_opt(cg, val);
                        }
                    }
                }
            }
        }
    }

    fn tune_dynamic_core_ctl(gaming: bool) {
        let cpu = HardwareCapability::resolve_cpu();
        let total_pols = cpu.policies.len();
        let mut touched = false;
        for pol in &cpu.policies {
            let is_little = pol.role.contains("Little")
                || pol.role.contains("Efisiensi")
                || (total_pols > 1
                    && pol.index == 0
                    && !pol.role.contains("Big")
                    && !pol.role.contains("Prime")
                    && !pol.role.contains("Performa")
                    && !pol.role.contains("Mid"));
            if is_little {
                continue;
            }
            let cpu_ids: Vec<usize> = pol
                .related_cpus
                .split_whitespace()
                .filter_map(|t| t.parse::<usize>().ok())
                .collect();
            let first_cpu = cpu_ids.first().copied().unwrap_or(pol.index);
            let n_cores = cpu_ids.len().max(1);
            let dir = format!("/sys/devices/system/cpu/cpu{}/core_ctl", first_cpu);
            if Path::new(&dir).is_dir() {
                touched = true;
                let min_cpus = if gaming { n_cores } else { 1.min(n_cores) };
                let up_val = if gaming { "40" } else { "60" };
                Self::write_opt(format!("{}/min_cpus", dir), min_cpus.to_string());
                Self::write_opt(format!("{}/busy_up_thres", dir), vec![up_val; n_cores].join(" "));
            }
        }
        if !touched {
            for dir in [QcomHardware::CORE_CTL_DIR_CPU4, QcomHardware::CORE_CTL_DIR_CPU7] {
                let dpath = Path::new(dir);
                if !dpath.is_dir() {
                    continue;
                }
                let n_cores = SysfsReader::read_int::<usize>(dpath.join("max_cpus"))
                    .ok()
                    .filter(|&n| n >= 1 && n <= 16)
                    .or_else(|| {
                        SysfsReader::read_trimmed(dpath.join("busy_up_thres"))
                            .ok()
                            .map(|s| s.split_whitespace().count())
                            .filter(|&n| n >= 1 && n <= 16)
                    })
                    .unwrap_or(1);
                let min_cpus = if gaming { n_cores } else { 1 };
                let up_val = if gaming { "40" } else { "60" };
                Self::write_opt(format!("{}/min_cpus", dir), min_cpus.to_string());
                Self::write_opt(format!("{}/busy_up_thres", dir), vec![up_val; n_cores].join(" "));
            }
        }
    }

    pub fn restore_block_runtime_pm() {
        let save_file = Path::new("/dev/lynx_orig_blk_pm");
        if let Ok(saved) = fs::read_to_string(save_file) {
            for line in saved.lines() {
                let mut parts = line.split('|');
                let _dev = parts.next();
                if let (Some(path_s), Some(orig)) = (parts.next(), parts.next()) {
                    if !path_s.is_empty() && !orig.is_empty() {
                        Self::write_opt(path_s, orig);
                    }
                }
            }
            let _ = fs::remove_file(save_file);
        }
    }

    fn apply_game_block_params(
        q_dir: &Path,
        params: &crate::hardware::storage::StorageTuneParams,
    ) {
        Self::write_opt(q_dir.join("read_ahead_kb"), params.read_ahead_kb.to_string());
        if !q_dir.to_string_lossy().contains("/dm-") {
            if let Some(nr) = params.nr_requests {
                Self::write_opt(q_dir.join("nr_requests"), nr.to_string());
            }
        }
        Self::write_opt(q_dir.join("rq_affinity"), params.rq_affinity.to_string());
        Self::write_opt(q_dir.join("add_random"), "0");
        Self::write_opt(q_dir.join("iostats"), "0");
        if let Some(wbt) = params.wbt_lat_usec {
            Self::write_opt(q_dir.join("wbt_lat_usec"), wbt.to_string());
        }
        if let Some(exp) = params.read_expire_ms {
            Self::write_opt(q_dir.join("iosched/read_expire"), exp.to_string());
        }
        if let Some(wexp) = params.write_expire_ms {
            Self::write_opt(q_dir.join("iosched/write_expire"), wexp.to_string());
        }
        if let Some(starv) = params.writes_starved {
            Self::write_opt(q_dir.join("iosched/writes_starved"), starv.to_string());
        }
        if let Some(batch) = params.fifo_batch {
            Self::write_opt(q_dir.join("iosched/fifo_batch"), batch.to_string());
        }
        if let Some(low_lat) = params.bfq_low_latency {
            Self::write_opt(q_dir.join("iosched/low_latency"), low_lat.to_string());
        }
    }

    pub(crate) fn is_hwc_composer_process(comm: &str, cmdline: &str) -> bool {
        if comm.starts_with("composer@")
            || comm.contains("hwcomposer")
            || comm.starts_with("composer3")
        {
            return true;
        }
        let argv0 = cmdline.split('\0').next().unwrap_or("").trim();
        argv0.contains("graphics.composer")
            || argv0.contains("composer3-service")
            || argv0.contains("hwcomposer")
            || argv0.contains("composer@")
    }

    pub(crate) fn prioritize_surfaceflinger(nice: i32) {
        let cap = HardwareCapability::resolve();
        let topo = TopologyMasks::from_policies(&cap.cpu.policies, cap.cpu.total_cores);
        let is_gaming = nice <= -16;
        let non_prime_mask = if !topo.prime_cores.is_empty() && topo.all_mask != 0 {
            let prime_mask: u64 = topo
                .prime_cores
                .iter()
                .fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
            let m = topo.all_mask & !prime_mask;
            if m != 0 { m } else { topo.little_mask }
        } else {
            0
        };

        if let Ok(entries) = fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let Ok(pid) = entry.file_name().to_string_lossy().parse::<u32>() else { continue };
                let Ok(comm) = fs::read_to_string(entry.path().join("comm")) else { continue };
                let cname = comm.trim();
                let pid_str = pid.to_string();
                if cname == "surfaceflinger" {
                    if is_gaming {
                        Self::write_opt("/dev/cpuset/top-app/cgroup.procs", &pid_str);
                        Self::write_opt("/dev/cpuctl/top-app/cgroup.procs", &pid_str);
                    } else {
                        Self::write_opt("/dev/cpuset/foreground/cgroup.procs", &pid_str);
                        Self::write_opt("/dev/cpuctl/foreground/cgroup.procs", &pid_str);
                    }
                    Self::set_tid_nice(pid, nice);
                    // Quarantine SurfaceFlinger's Mali utility helper threads off reserved Big/Prime game cores
                    // during gaming, and restore full affinity when leaving Game Mode.
                    if let Ok(tasks) = fs::read_dir(entry.path().join("task")) {
                        for t in tasks.flatten() {
                            let Ok(tid) = t.file_name().to_string_lossy().parse::<u32>() else { continue };
                            let Ok(tcomm) = fs::read_to_string(t.path().join("comm")) else { continue };
                            if tcomm.trim().starts_with("mali-utility") {
                                if is_gaming && non_prime_mask != 0 {
                                    Self::set_thread_affinity(tid, non_prime_mask);
                                } else if !is_gaming && topo.all_mask != 0 {
                                    Self::set_thread_affinity(tid, topo.all_mask);
                                }
                            }
                        }
                    }
                } else if cname.starts_with("composer@")
                    || cname.contains("hwcomposer")
                    || cname.starts_with("composer3")
                    || ((cname.starts_with("binder:")
                        || cname.starts_with("Binder:")
                        || cname.starts_with("HwBinder:")
                        || cname.starts_with("android.hardwar")
                        || cname.starts_with("vendor."))
                        && fs::read(entry.path().join("cmdline"))
                            .map(|raw| {
                                let cmdline = String::from_utf8_lossy(&raw);
                                Self::is_hwc_composer_process(cname, &cmdline)
                            })
                            .unwrap_or(false))
                {
                    if is_gaming {
                        Self::write_opt("/dev/cpuset/top-app/cgroup.procs", &pid_str);
                        Self::write_opt("/dev/cpuctl/top-app/cgroup.procs", &pid_str);
                        Self::set_tid_nice(pid, -16);
                    } else {
                        Self::write_opt("/dev/cpuset/foreground/cgroup.procs", &pid_str);
                        Self::write_opt("/dev/cpuctl/foreground/cgroup.procs", &pid_str);
                        Self::set_tid_nice(pid, -8);
                    }
                    if let Ok(tasks) = fs::read_dir(entry.path().join("task")) {
                        for t in tasks.flatten() {
                            let Ok(tid) = t.file_name().to_string_lossy().parse::<u32>() else { continue };
                            if is_gaming && topo.all_mask != 0 {
                                Self::set_thread_affinity(tid, topo.all_mask);
                            } else if !is_gaming && non_prime_mask != 0 {
                                Self::set_thread_affinity(tid, non_prime_mask);
                            }
                            if let Ok(tcomm) = fs::read_to_string(t.path().join("comm")) {
                                if tcomm.trim().starts_with("VSyncThread") {
                                    // Android Toybox `chrt` uses `-p <PID> <PRIO>`; fall back to util-linux order if needed
                                    let tid_s = tid.to_string();
                                    let (sched_flag, prio) = if is_gaming { ("-f", "2") } else { ("-o", "0") };
                                    let ok = Command::new("chrt")
                                        .args(&[sched_flag, "-p", &tid_s, prio])
                                        .stdin(std::process::Stdio::null())
                                        .stdout(std::process::Stdio::null())
                                        .stderr(std::process::Stdio::null())
                                        .status()
                                        .map(|s| s.success())
                                        .unwrap_or(false);
                                    if !ok {
                                        let _ = Command::new("chrt")
                                            .args(&[sched_flag, "-p", prio, &tid_s])
                                            .stdin(std::process::Stdio::null())
                                            .output();
                                    }
                                }
                            }
                        }
                    }
                } else if cname == "audioserver" {
                    let audio_nice = if is_gaming { -16 } else { 0 };
                    let audio_mask = if is_gaming && non_prime_mask != 0 {
                        non_prime_mask
                    } else {
                        topo.all_mask
                    };
                    if let Ok(tasks) = fs::read_dir(entry.path().join("task")) {
                        for t in tasks.flatten() {
                            let Ok(tid) = t.file_name().to_string_lossy().parse::<u32>() else { continue };
                            Self::set_thread_affinity_and_nice(tid, audio_mask, audio_nice);
                            let tcomm = fs::read_to_string(t.path().join("comm")).unwrap_or_default();
                            if tcomm.trim().starts_with("AudioOut_D") {
                                #[cfg(target_os = "android")]
                                unsafe {
                                    #[repr(C)]
                                    struct SchedParam {
                                        sched_priority: i32,
                                    }
                                    extern "C" {
                                        fn sched_setscheduler(
                                            pid: i32,
                                            policy: i32,
                                            param: *const SchedParam,
                                        ) -> i32;
                                    }
                                    let (pol, prio) = if is_gaming { (1, 1) } else { (0, 0) };
                                    let sp = SchedParam { sched_priority: prio };
                                    let _ = sched_setscheduler(tid as i32, pol, &sp);
                                }
                            }
                        }
                    } else {
                        Self::set_thread_affinity_and_nice(pid, audio_mask, audio_nice);
                    }
                }
            }
        }
    }

    /// Optimizes thread scheduling, CPU affinity, and I/O priority for a specific process ID
    /// dynamically across any SoC cluster layout and any game engine without hardcoding.
    pub fn optimize_pid(pid: u32) {
        let first_pass = {
            let set = INITIALIZED_PIDS.get_or_init(|| std::sync::Mutex::new(std::collections::HashSet::new()));
            let mut guard = set.lock().unwrap_or_else(|e| e.into_inner());
            if guard.len() > 64 {
                guard.clear();
            }
            guard.insert(pid)
        };

        let pid_str = pid.to_string();

        // Process level priority & one-time cpuset/cpuctl/IO/GED/Sol binding (avoid 10s fork+exec / Binder storms)
        Self::set_tid_nice(pid, -20);
        if first_pass {
            Self::set_tid_ioprio_rt(pid, 0);
            Self::write_opt("/dev/cpuset/top-app/cgroup.procs", &pid_str);
            Self::write_opt("/dev/cpuctl/top-app/cgroup.procs", &pid_str);
            Self::write_opt("/sys/fs/cgroup/top-app/cgroup.procs", &pid_str);
            Self::write_opt("/sys/module/ged/parameters/gx_top_app_pid", &pid_str);
            Self::sync_sol_game_pid(pid);
        }

        // Re-assert cpuctl/cgroup2 uclamp floor & peak DDR OPP on periodic sweeps so Android
        // PowerHAL/DVFSRC idle hints cannot drag top-app uclamp or DDR below peak mid-gameplay.
        if Path::new("/dev/lynx_active_game").exists() {
            let min_ratio = ConfigStore::get("game_min_ratio")
                .and_then(|v| v.parse::<u32>().ok())
                .unwrap_or(70)
                .min(100);
            Self::enforce_game_uclamp(min_ratio, false);
            let prof_low = ConfigStore::get("active_profile")
                .unwrap_or_default()
                .trim()
                .to_ascii_lowercase();
            if matches!(prof_low.as_str(), "extreme" | "performance") {
                if let Some(dvfsrc_dir) = MtkHardware::find_dvfsrc_dir() {
                    let dump = fs::read_to_string(dvfsrc_dir.join("dvfsrc_dump")).unwrap_or_default();
                    let at_opp0 = dump
                        .lines()
                        .any(|l| l.contains("MTK_PM_QOS_DDR_OPP") && l.contains("0x0"));
                    if !at_opp0 {
                        MtkHardware::boost_ddr_peak(true);
                    }
                }
            }
        }

        // Dynamic topology discovery (Zero hardcoding of core counts or SoC IDs)
        let cap = HardwareCapability::resolve();
        let topo = TopologyMasks::from_policies(&cap.cpu.policies, cap.cpu.total_cores);

        // Read process short binary name for unknown-engine fallback matching
        let proc_comm = fs::read_to_string(format!("/proc/{}/comm", pid))
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();

        // Collect all live threads with `(tid, comm, raw_ticks = utime + stime)` via pure Rust std,
        // then compute delta CPU ticks since the previous sweep so unknown engines promote live hot threads.
        let task_dir = format!("/proc/{}/task", pid);
        let mut raw_entries: Vec<(u32, String, u64)> = Vec::new();
        if let Ok(entries) = fs::read_dir(&task_dir) {
            for entry in entries.flatten() {
                let Ok(tid) = entry.file_name().to_string_lossy().parse::<u32>() else { continue };
                let comm = fs::read_to_string(entry.path().join("comm"))
                    .map(|s| s.trim().to_string())
                    .unwrap_or_default();
                if comm.is_empty() {
                    continue;
                }
                let raw_ticks = fs::read_to_string(entry.path().join("stat"))
                    .ok()
                    .map(|s| Self::parse_stat_ticks(&s))
                    .unwrap_or(0);
                raw_entries.push((tid, comm, raw_ticks));
            }
        }

        let raw_samples: Vec<(u32, u64)> = raw_entries.iter().map(|(tid, _, t)| (*tid, *t)).collect();
        let rank_ticks = {
            let map = PREV_THREAD_TICKS.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()));
            let mut guard = map.lock().unwrap_or_else(|e| e.into_inner());
            compute_rank_ticks(pid, &raw_samples, &mut guard)
        };

        let mut threads: Vec<ThreadInfo> = raw_entries
            .into_iter()
            .zip(rank_ticks.into_iter())
            .map(|((tid, comm, raw_ticks), eff_ticks)| {
                let role = classify_thread_role(&comm, raw_ticks.max(eff_ticks), &proc_comm);
                let comm_lower = comm.to_ascii_lowercase();
                let is_engine_worker_pool = comm.eq_ignore_ascii_case("Worker Thread")
                    || comm_lower.contains("choreograph");
                let is_gpu_submit = is_gpu_submit_thread(&comm_lower);
                ThreadInfo {
                    tid,
                    ticks: eff_ticks,
                    role,
                    is_engine_worker_pool,
                    is_gpu_submit,
                }
            })
            .collect();

        // Order critical threads cleanly: RenderBackend -> MainLoop -> HeavyRuntime -> ActiveUnknown
        // Within same role tier, highest live CPU ticks wins; smallest TID breaks zero-tick ties at launch.
        threads.sort_by(|a, b| {
            b.role
                .tier()
                .cmp(&a.role.tier())
                .then_with(|| b.ticks.cmp(&a.ticks))
                .then_with(|| a.tid.cmp(&b.tid))
        });

        // Allocate exclusive prime cores when the SoC genuinely has separate non-prime cores to absorb workers
        let mut isolated_cores: Vec<usize> = Vec::new();
        if topo.has_asymmetric_worker_pool() {
            // Reserve up to 2 highest prime cores (or n-1 if prime cluster has >= 3 cores) for #1 Render + #2 Main
            let max_exclusive = if topo.prime_cores.len() == 1 {
                1
            } else if topo.prime_cores.len() == 2 {
                2
            } else {
                2.min(topo.prime_cores.len().saturating_sub(1))
            };

            // Reverse order puts highest physical core ID first (e.g. Core 7 then Core 6 on 6+2)
            for &core_id in topo.prime_cores.iter().rev().take(max_exclusive) {
                isolated_cores.push(core_id);
            }
        }

        let reserved_mask: u64 = isolated_cores.iter().fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
        let worker_mask = if reserved_mask != 0 && (topo.all_mask & !reserved_mask) != 0 {
            topo.all_mask & !reserved_mask
        } else {
            topo.all_mask
        };
        let low_little_mask = compute_low_little_mask(topo.little_mask);
        let (shader_compiler_mask, shader_compiler_nice) = resolve_shader_compiler_policy(&topo, reserved_mask);

        // 2-Pass Surgical Big-Core Pinning: reserve critical RenderBackend/MainGameLoop threads first
        // (including dual-UnityMain engines like MLBB) before falling back to ActiveGeneric.
        let exclusive_tids = select_exclusive_tids(&threads, isolated_cores.len());
        let mut assigned_core_by_idx: Vec<Option<usize>> = vec![None; threads.len()];
        for (slot_idx, target_tid) in exclusive_tids.iter().enumerate() {
            if let Some(pos) = threads.iter().position(|t| t.tid == *target_tid) {
                assigned_core_by_idx[pos] = Some(isolated_cores[slot_idx]);
            }
        }

        let mut hot_tids: Vec<(u32, i32, u64)> = Vec::new();
        let in_startup_grace = Self::is_process_in_startup_grace(pid, 30.0);
        for (idx, t) in threads.iter().enumerate() {
            if let Some(core) = assigned_core_by_idx[idx] {
                let core_mask = resolve_exclusive_slot_mask(
                    t.role,
                    core,
                    reserved_mask,
                    topo.all_mask,
                    in_startup_grace,
                );
                Self::set_thread_affinity_and_nice(t.tid, core_mask, -20);
                Self::set_tid_ioprio_rt(t.tid, 0);
                hot_tids.push((t.tid, -20, t.ticks.saturating_add(1_000_000)));
                continue;
            }

            let nice = resolve_thread_target_nice(
                t.role,
                t.is_engine_worker_pool,
                t.ticks,
                shader_compiler_nice,
            );
            let (base_mask, rt_io, idle_io) = match t.role {
                // Allow a 3rd+ critical Render/Main thread (e.g. UE4/5 RHIThread on 2x Big core SoCs)
                // to spill onto idle Big cores without ever preempting nice -20 slots #1/#2.
                ThreadRole::RenderBackend | ThreadRole::MainGameLoop => (topo.all_mask, true, false),
                ThreadRole::GpuShaderCompiler => (shader_compiler_mask, true, false),
                ThreadRole::AssetStreamLoader => (worker_mask, true, false),
                // Heavy game/render workers run at nice -12 (strictly below nice -20 exclusive slots #1/#2),
                // so allowing topo.all_mask lets NativeThread/UnityMultiRende/mali-cmar use idle Big-core headroom.
                ThreadRole::EngineHeavyWorker => (topo.all_mask, true, false),
                ThreadRole::GpuDriverWorker => (topo.all_mask, false, false),
                ThreadRole::AudioRealtime => (topo.little_mask.max(1), false, false),
                ThreadRole::AntiCheatSafe => (worker_mask, false, false),
                ThreadRole::ActiveGeneric => (worker_mask, false, false),
                ThreadRole::BackgroundHelper => (worker_mask, false, false),
                ThreadRole::QuarantineLow => (low_little_mask, false, true),
            };
            // Never shrink any thread's affinity mask during the 30s startup grace window so
            // engines probing sched_getaffinity() (e.g. UE4/5 FAndroidMisc::NumberOfCores) keep
            // full multi-threaded rendering (RHIThread / RenderThread 0) and worker pools enabled.
            let t_comm_opt = if matches!(t.role, ThreadRole::EngineHeavyWorker | ThreadRole::GpuDriverWorker) {
                fs::read_to_string(format!("/proc/{}/task/{}/comm", pid, t.tid)).unwrap_or_default()
            } else {
                String::new()
            };
            let (base_mask, eff_nice) = resolve_heavy_render_worker_override(
                &t_comm_opt,
                t.role,
                &topo,
                reserved_mask,
                base_mask,
                nice,
            );
            let mask = if in_startup_grace { topo.all_mask } else { base_mask };
            Self::set_thread_affinity_and_nice(t.tid, mask, eff_nice);
            if eff_nice < 0 {
                hot_tids.push((t.tid, eff_nice, t.ticks));
            }
            if rt_io {
                Self::set_tid_ioprio_rt(t.tid, 0);
            } else if idle_io {
                Self::set_tid_ioprio_idle(t.tid);
            }
        }
        // Keep only the top 24 hot negative-nice TIDs for the ultra-lightweight 4s priority guard
        hot_tids.sort_by(|a, b| b.2.cmp(&a.2).then_with(|| a.1.cmp(&b.1)));
        hot_tids.truncate(24);
        let cached_pairs: Vec<(u32, i32)> = hot_tids.into_iter().map(|(tid, n, _)| (tid, n)).collect();
        let store = ACTIVE_GAME_HOT_TIDS.get_or_init(|| std::sync::Mutex::new((0, Vec::new())));
        if let Ok(mut guard) = store.lock() {
            *guard = (pid, cached_pairs);
        }

        if first_pass {
            // Keep background VM reclaimers (kswapd0/kcompactd0) and lynxd confined to energy-efficient little cores
            Self::offload_kswapd_kcompactd(&topo, true);
            Self::pin_self_to_little(topo.little_mask);

            // Defer Ahead-Of-Time (AOT) machine code compilation until AFTER gameplay ends
            // (or idle charging maintenance) so mid-game dex2oat never causes CPU/UFS stutter.
            let tier = crate::hardware::DeviceTier::cached_live();
            if !tier.is_low_end_ram && !tier.is_emmc_primary {
                if let Ok(cmd_bytes) = fs::read(format!("/proc/{}/cmdline", pid)) {
                    let cmd_str = String::from_utf8_lossy(&cmd_bytes);
                    let pkg = cmd_str.split('\0').next().unwrap_or("").trim().to_string();
                    if !pkg.is_empty() && !pkg.starts_with('/') && pkg.contains('.') {
                        Self::queue_deferred_aot_package(&pkg);
                    }
                }
            }
        }
    }

    fn parse_stat_ticks(stat_line: &str) -> u64 {
        let Some(rparen) = stat_line.rfind(')') else { return 0 };
        let after = &stat_line[rparen + 1..];
        let mut fields = after.split_whitespace();
        // After ')': field 0 is state, indices 11 & 12 are utime ($14) and stime ($15)
        let utime = fields.nth(11).and_then(|v| v.parse::<u64>().ok()).unwrap_or(0);
        let stime = fields.next().and_then(|v| v.parse::<u64>().ok()).unwrap_or(0);
        utime.saturating_add(stime)
    }

    /// Pure helper deciding whether `zone Normal` lacks sufficient order-2/3 or high-order (order-4+)
    /// contiguous blocks and would suffer synchronous `allocstall_movable`/`compact_stall` freezes.
    pub(crate) fn needs_normal_zone_compaction(buddyinfo: &str) -> bool {
        for line in buddyinfo.lines() {
            if let Some(idx) = line.find("Normal") {
                let counts: Vec<u64> = line[idx + 6..]
                    .split_whitespace()
                    .filter_map(|s| s.parse::<u64>().ok())
                    .collect();
                if counts.len() < 4 {
                    continue;
                }
                let order2_plus = counts.get(2).copied().unwrap_or(0)
                    + counts.get(3).copied().unwrap_or(0);
                let order4 = counts.get(4).copied().unwrap_or(0);
                let order5_plus: u64 = counts.iter().skip(5).copied().sum();
                if order2_plus < 32 || (order4 < 96 && order5_plus < 16) {
                    return true;
                }
            }
        }
        false
    }

    /// Prevents 200-450ms synchronous direct-compaction freezes (`allocstall_normal` + `compact_stall`)
    /// during gameplay when `zone Normal` has been drained of order-2+ or high-order contiguous blocks.
    pub(crate) fn ensure_unfragmented_normal_zone() {
        let Ok(buddy) = fs::read_to_string("/proc/buddyinfo") else { return };
        if Self::needs_normal_zone_compaction(&buddy) {
            Self::write_opt("/proc/sys/vm/compact_memory", "1");
        }
    }

    /// Pins all threads of `lynxd` itself onto the energy-efficient cluster so daemon telemetry
    /// polling never preempts or pollutes L1/L2 caches on reserved game prime cores.
    pub fn pin_self_to_little(little_mask: u64) {
        if little_mask == 0 {
            return;
        }
        if let Ok(entries) = fs::read_dir("/proc/self/task") {
            for entry in entries.flatten() {
                if let Ok(tid) = entry.file_name().to_string_lossy().parse::<u32>() {
                    Self::set_thread_affinity(tid, little_mask);
                }
            }
        } else {
            Self::set_thread_affinity(0, little_mask);
        }
    }

    /// Resolves `(cpu_mask, nice)` for `kswapd*`:
    /// - Gaming: isolates `kswapd*` strictly to energy-efficient Little cores (`topo.little_mask`,
    ///   falling back to `topo.all_mask` only on symmetric SoCs) at `nice -10` so background VM scanning
    ///   never contends on Big/Prime render & main-loop cores.
    /// - Balanced/Normal: allows `all_mask` at `nice -5` for snappy background app launches & multitasking.
    pub(crate) fn resolve_kswapd_policy(topo: &TopologyMasks, gaming: bool) -> (u64, i32) {
        if gaming {
            let mask = if topo.little_mask != 0 {
                topo.little_mask
            } else {
                topo.all_mask
            };
            return (mask, -10);
        }
        let mask = if topo.all_mask != 0 {
            topo.all_mask
        } else {
            topo.little_mask
        };
        (mask, -5)
    }

    pub(crate) fn offload_kswapd_kcompactd(topo: &TopologyMasks, gaming: bool) {
        let little_mask = topo.little_mask;
        let (kswapd_mask, kswapd_nice) = Self::resolve_kswapd_policy(topo, gaming);
        if little_mask == 0 && kswapd_mask == 0 {
            return;
        }
        if let Ok(entries) = fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let Ok(pid) = entry.file_name().to_string_lossy().parse::<u32>() else { continue };
                if let Ok(comm) = fs::read_to_string(entry.path().join("comm")) {
                    let c = comm.trim();
                    let is_kswapd = c.starts_with("kswapd");
                    let is_kcompactd = c.starts_with("kcompactd");
                    let is_bg_sys = c == "fuelgauged"
                        || c == "charger_thread"
                        || c == "battery_thread"
                        || c == "thermal_manager"
                        || c == "logd"
                        || c == "statsd"
                        || c.starts_with("health@");
                    if !(is_kswapd || is_kcompactd || is_bg_sys) {
                        continue;
                    }
                    let (target_mask, target_nice) = if is_kswapd {
                        (kswapd_mask, Some(kswapd_nice))
                    } else if is_kcompactd {
                        if gaming { (little_mask, Some(-10)) } else { (topo.all_mask.max(little_mask), Some(0)) }
                    } else if gaming {
                        (little_mask, None)
                    } else {
                        (topo.all_mask.max(little_mask), None)
                    };
                    if target_mask == 0 {
                        continue;
                    }
                    if let Ok(tasks) = fs::read_dir(entry.path().join("task")) {
                        for t in tasks.flatten() {
                            if let Ok(tid) = t.file_name().to_string_lossy().parse::<u32>() {
                                Self::set_thread_affinity(tid, target_mask);
                                if let Some(n) = target_nice {
                                    Self::set_tid_nice(tid, n);
                                }
                            }
                        }
                    } else {
                        Self::set_thread_affinity(pid, target_mask);
                        if let Some(n) = target_nice {
                            Self::set_tid_nice(pid, n);
                        }
                    }
                }
            }
        }
    }

    /// Confines non-top-app `foreground` cpuset to non-prime cores and disables EAS overhead while
    /// a game holds max-boosted clocks, saving original state for exact restoration on `game_off`.
    fn isolate_prime_cores_for_game(topo: &TopologyMasks) {
        if topo.has_asymmetric_worker_pool() {
            let prime_mask: u64 = topo
                .prime_cores
                .iter()
                .fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
            let non_prime_mask = topo.all_mask & !prime_mask;
            let non_prime_list = mask_to_cpuset_list(non_prime_mask);
            if !non_prime_list.is_empty() {
                let fg_save = Path::new("/dev/lynx_orig_fg_cpus");
                if !fg_save.exists() {
                    if let Some(orig) = Self::read_trimmed("/dev/cpuset/foreground/cpus")
                        .or_else(|| Self::read_trimmed("/sys/fs/cgroup/cpuset/foreground/cpus"))
                    {
                        let _ = fs::write(fg_save, orig);
                    }
                }
                Self::write_opt("/dev/cpuset/foreground/cpus", &non_prime_list);
                Self::write_opt("/sys/fs/cgroup/cpuset/foreground/cpus", &non_prime_list);
            }
        }
        let eas_path = Path::new("/proc/sys/kernel/sched_energy_aware");
        if eas_path.exists() {
            let eas_save = Path::new("/dev/lynx_orig_eas");
            if !eas_save.exists() {
                if let Some(orig) = Self::read_trimmed(eas_path) {
                    let _ = fs::write(eas_save, orig);
                }
            }
            Self::write_opt(eas_path, "0");
        }
    }

    fn restore_prime_cores_after_game() {
        let fg_save = Path::new("/dev/lynx_orig_fg_cpus");
        let fg_restore = fs::read_to_string(fg_save)
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| {
                let cap = HardwareCapability::resolve();
                let max_cpu = cap.cpu.total_cores.saturating_sub(1);
                format!("0-{}", max_cpu)
            });
        Self::write_opt("/dev/cpuset/foreground/cpus", &fg_restore);
        Self::write_opt("/sys/fs/cgroup/cpuset/foreground/cpus", &fg_restore);
        let _ = fs::remove_file(fg_save);

        let eas_path = Path::new("/proc/sys/kernel/sched_energy_aware");
        let eas_save = Path::new("/dev/lynx_orig_eas");
        if eas_path.exists() {
            let eas_restore = fs::read_to_string(eas_save)
                .ok()
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "1".to_string());
            Self::write_opt(eas_path, &eas_restore);
        }
        let _ = fs::remove_file(eas_save);
    }

    fn enqueue_aot_package(queue: &mut Vec<String>, pkg: &str) -> bool {
        let p = pkg.trim();
        if p.is_empty() || p.starts_with('/') || !p.contains('.') {
            return false;
        }
        if queue.iter().any(|existing| existing == p) {
            return false;
        }
        if queue.len() >= 16 {
            queue.remove(0);
        }
        queue.push(p.to_string());
        true
    }

    pub(crate) fn queue_deferred_aot_package(pkg: &str) {
        let q = DEFERRED_AOT_QUEUE.get_or_init(|| std::sync::Mutex::new(Vec::new()));
        if let Ok(mut guard) = q.lock() {
            if Self::enqueue_aot_package(&mut guard, pkg) {
                Logger::info(format!(
                    "[GAME-AOT] Queued '{}' for post-game AOT speed compile (zero mid-game dex2oat).",
                    pkg
                ));
            }
        }
    }

    pub fn drain_deferred_aot_packages() {
        if Path::new("/dev/lynx_active_game").exists() {
            return;
        }
        let pkgs: Vec<String> = {
            let q = DEFERRED_AOT_QUEUE.get_or_init(|| std::sync::Mutex::new(Vec::new()));
            let Ok(mut guard) = q.lock() else { return };
            if guard.is_empty() {
                return;
            }
            guard.drain(..).collect()
        };
        std::thread::spawn(move || {
            for pkg in pkgs {
                if Path::new("/dev/lynx_active_game").exists() {
                    Self::queue_deferred_aot_package(&pkg);
                    return;
                }
                let dump = Command::new("dumpsys").args(&["package", &pkg]).output().ok();
                let already_speed = dump
                    .map(|d| String::from_utf8_lossy(&d.stdout).contains("status=speed]"))
                    .unwrap_or(false);
                if !already_speed {
                    Logger::info(format!("[GAME-AOT] Running deferred speed compile for '{}'.", pkg));
                    let _ = Command::new("cmd")
                        .args(&["package", "compile", "-m", "speed", &pkg])
                        .output();
                }
            }
        });
    }

    pub(crate) fn compute_adaptive_game_gpu_floor_pct(
        profile: &str,
        tier_floor_pct: u64,
        gpu_busy_pct: u32,
        batt_temp_c: f32,
        cpu_temp_c: f32,
        light_load_streak: u8,
    ) -> (u64, bool) {
        if profile.eq_ignore_ascii_case("extreme") {
            return (100, false);
        }
        if batt_temp_c >= 41.5 || cpu_temp_c >= 76.0 {
            return (80, true);
        }
        if gpu_busy_pct < 45 && light_load_streak >= 2 {
            return (65, false);
        }
        (tier_floor_pct.clamp(75, 100), false)
    }

    fn read_live_gpu_busy_pct() -> Option<u32> {
        if let Some(raw) = Self::read_trimmed(MtkHardware::GED_HAL_UTIL) {
            if let Some(v) = raw.split_whitespace().next().and_then(|t| t.parse::<u32>().ok()) {
                return Some(v.min(100));
            }
        }
        if let Some(raw) = Self::read_trimmed("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage") {
            let digits: String = raw.chars().filter(|c| c.is_ascii_digit()).collect();
            if let Ok(v) = digits.parse::<u32>() {
                return Some(v.min(100));
            }
        }
        None
    }

    /// Closed-loop GPU load & smooth thermal sustainability for `performance` gaming sessions.
    /// Strictly leaves `extreme` unrestricted for users running external phone coolers.
    pub(crate) fn apply_adaptive_game_pacing(profile: &str, batt_temp_c: f32, cpu_temp_c: f32) {
        if !profile.eq_ignore_ascii_case("performance") {
            LIGHT_LOAD_STREAK.store(0, std::sync::atomic::Ordering::Relaxed);
            THERMAL_STEP_ACTIVE.store(false, std::sync::atomic::Ordering::Relaxed);
            return;
        }
        let Some(gpu_busy) = Self::read_live_gpu_busy_pct() else { return };
        let prev_streak = LIGHT_LOAD_STREAK.load(std::sync::atomic::Ordering::Relaxed);
        let new_streak = if gpu_busy < 45 {
            prev_streak.saturating_add(1).min(10)
        } else {
            0
        };
        LIGHT_LOAD_STREAK.store(new_streak, std::sync::atomic::Ordering::Relaxed);

        let was_thermal = THERMAL_STEP_ACTIVE.load(std::sync::atomic::Ordering::Relaxed);
        let eff_batt = if was_thermal && batt_temp_c > 39.5 { 42.0 } else { batt_temp_c };
        let eff_cpu = if was_thermal && cpu_temp_c > 71.0 { 77.0 } else { cpu_temp_c };

        let tier = crate::hardware::DeviceTier::cached_live();
        let (target_floor_pct, is_thermal_step) = Self::compute_adaptive_game_gpu_floor_pct(
            profile,
            tier.gpu_high_floor_percent(),
            gpu_busy,
            eff_batt,
            eff_cpu,
            new_streak,
        );
        THERMAL_STEP_ACTIVE.store(is_thermal_step, std::sync::atomic::Ordering::Relaxed);

        let prev_pct = ADAPTIVE_LAST_FLOOR_PCT.load(std::sync::atomic::Ordering::Relaxed);
        if prev_pct == target_floor_pct && was_thermal == is_thermal_step {
            return;
        }
        ADAPTIVE_LAST_FLOOR_PCT.store(target_floor_pct, std::sync::atomic::Ordering::Relaxed);

        let (vendor, _) = crate::hardware::detector::ScoreBoard::evaluate();
        let gpu = HardwareCapability::resolve_gpu(vendor);
        let peak_mhz = MtkHardware::resolve_verified_peak_opp(&gpu)
            .map(|e| e.freq_mhz)
            .unwrap_or_else(|| gpu.available_freqs_mhz.last().copied().unwrap_or(gpu.max_freq_mhz));
        if peak_mhz > 0 {
            let target_mhz = (peak_mhz * target_floor_pct) / 100;
            let snapped_mhz = gpu
                .available_freqs_mhz
                .iter()
                .copied()
                .filter(|&f| f >= target_mhz && f <= peak_mhz)
                .min()
                .unwrap_or(peak_mhz);
            let ceil_mhz = if is_thermal_step && gpu.available_freqs_mhz.len() >= 2 {
                // Smooth 1-step ceiling drop (~90-95% of peak) to avoid abrupt PMIC thermal cliffs
                let target_ceil = (peak_mhz * 90) / 100;
                gpu.available_freqs_mhz
                    .iter()
                    .copied()
                    .filter(|&f| f >= target_ceil && f < peak_mhz)
                    .min()
                    .unwrap_or(peak_mhz)
            } else {
                peak_mhz
            };
            let floor_khz = snapped_mhz * 1000;
            crate::subsystems::GpuController::apply_freq_ephemeral(snapped_mhz, Some(ceil_mhz));
            Self::write_opt(MtkHardware::GED_GPU_BOTTOM_FREQ, floor_khz.to_string());
            Self::write_opt("/sys/module/ged/parameters/gpu_bottom_freq", floor_khz.to_string());
            Logger::info(format!(
                "[GAME-PACING] GPU floor {}% ({}MHz, ceil {}MHz) | busy={}% batt={:.1}°C cpu={:.1}°C thermal_step={}",
                target_floor_pct, snapped_mhz, ceil_mhz, gpu_busy, batt_temp_c, cpu_temp_c, is_thermal_step
            ));
        }
    }

    /// Maps a heavy peripheral IRQ line to a SINGLE non-prime CPU core bitmask (`cpumask_weight == 1`)
    /// so ARM64 GICv3 (`CONFIG_MTK_GIC_TARGET_ALL`) actually pins the IRQ off Big/Prime cores instead
    /// of collapsing multi-bit masks back into `GICD_IROUTER_SPI_MODE_ANY` (all cores).
    pub(crate) fn resolve_single_core_irq_mask(
        irq_line_lower: &str,
        non_prime_cpus: &[usize],
        gpu_idx: usize,
    ) -> u64 {
        let n = non_prime_cpus.len();
        if n == 0 {
            return 0;
        }
        let cpu = if irq_line_lower.contains("wlan")
            || irq_line_lower.contains("wifi")
            || irq_line_lower.contains("cnss")
            || irq_line_lower.contains("wmt")
            || irq_line_lower.contains("ccci")
            || irq_line_lower.contains("dpmaif")
            || irq_line_lower.contains("btif")
        {
            non_prime_cpus[0]
        } else if irq_line_lower.contains("novatek")
            || irq_line_lower.contains("nvt-ts")
            || irq_line_lower.contains("ts-spi")
            || irq_line_lower.contains(".spi")
            || irq_line_lower.contains("mt65xx-spi")
        {
            non_prime_cpus[1 % n]
        } else if irq_line_lower.contains("ufshcd")
            || irq_line_lower.contains("msdc")
            || irq_line_lower.contains("mmc")
            || irq_line_lower.contains("externdevice")
        {
            non_prime_cpus[2 % n]
        } else if irq_line_lower.contains("disp")
            || irq_line_lower.contains("dsi")
            || irq_line_lower.contains("mdss")
            || irq_line_lower.contains("cmdq")
        {
            non_prime_cpus[3 % n]
        } else if irq_line_lower.contains("mali")
            || irq_line_lower.contains("kgsl")
            || irq_line_lower.contains("adreno")
        {
            if n >= 5 {
                // Keep GPU IRQs strictly inside dedicated upper non-prime lanes (e.g. CPUs 4..n
                // on 6+2 SoCs) so 3+ Mali Valhall IRQs (GPU/MMU/JOB) never wrap onto CPU 0
                // (Boot/Wi-Fi/Timers/Audio HAL core).
                let gpu_lanes = n - 4;
                non_prime_cpus[4 + (gpu_idx % gpu_lanes)]
            } else if n >= 2 {
                // Avoid non_prime_cpus[0] (Boot/Wi-Fi/Timer/Audio core) on 4+4 layouts too.
                non_prime_cpus[1 + (gpu_idx % (n - 1))]
            } else {
                non_prime_cpus[0]
            }
        } else {
            non_prime_cpus[0]
        };
        if cpu < 64 { 1u64 << cpu } else { 0 }
    }

    pub(crate) fn offload_heavy_irqs(topo: &TopologyMasks) {
        let worker_mask = if !topo.prime_cores.is_empty() && topo.all_mask != 0 {
            let prime_mask: u64 = topo.prime_cores.iter().fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
            let non_prime = topo.all_mask & !prime_mask;
            if non_prime != 0 { non_prime } else { topo.little_mask }
        } else {
            return;
        };
        if worker_mask == 0 || worker_mask == topo.all_mask {
            return;
        }
        let non_prime_cpus: Vec<usize> = (0..64).filter(|&c| (worker_mask & (1u64 << c)) != 0).collect();
        if non_prime_cpus.is_empty() {
            return;
        }
        // Disable Novatek NT36672C Big-core IRQ pinning BEFORE writing smp_affinity so
        // nvt_ts_resume() cannot overwrite IRQ 78 (11013000.spi3) back to cores 6-7.
        let nvt_big_node = Path::new("/proc/nvt_irq_big_cores");
        if nvt_big_node.exists() {
            let nvt_save = Path::new("/dev/lynx_orig_nvt_irq_big_cores");
            let cur_nvt = fs::read_to_string(nvt_big_node).unwrap_or_default();
            let cur_nvt_trim = cur_nvt.trim();
            if !nvt_save.exists() && !cur_nvt_trim.is_empty() {
                let _ = fs::write(nvt_save, cur_nvt_trim);
            }
            if cur_nvt_trim != "0" {
                let _ = fs::write(nvt_big_node, "0");
            }
        }
        let Ok(interrupts) = fs::read_to_string("/proc/interrupts") else { return };
        let save_file = Path::new("/dev/lynx_orig_irq_aff");
        let should_save = !save_file.exists();
        let mut saved_lines: Vec<String> = Vec::new();
        let mut gpu_rr: usize = 0;
        for line in interrupts.lines() {
            let lower = line.to_ascii_lowercase();
            let is_gpu_irq = lower.contains("mali")
                || lower.contains("kgsl")
                || lower.contains("adreno");
            let is_heavy_irq = is_gpu_irq
                || lower.contains("ufshcd")
                || lower.contains("msdc")
                || lower.contains("mmc")
                || lower.contains("externdevice")
                || lower.contains("disp")
                || lower.contains("dsi")
                || lower.contains("mdss")
                || lower.contains("cmdq")
                || lower.contains("wlan")
                || lower.contains("wifi")
                || lower.contains("cnss")
                || lower.contains("wmt")
                || lower.contains("ccci")
                || lower.contains("dpmaif")
                || lower.contains("btif")
                || lower.contains("novatek")
                || lower.contains("nvt-ts")
                || lower.contains("ts-spi")
                || lower.contains(".spi")
                || lower.contains("mt65xx-spi");
            if !is_heavy_irq {
                continue;
            }
            let Some(colon_pos) = line.find(':') else { continue };
            let irq_str = line[..colon_pos].trim();
            if irq_str.is_empty() || !irq_str.chars().all(|c| c.is_ascii_digit()) {
                continue;
            }
            let target_mask = Self::resolve_single_core_irq_mask(&lower, &non_prime_cpus, gpu_rr);
            if is_gpu_irq {
                gpu_rr = gpu_rr.wrapping_add(1);
            }
            if target_mask == 0 {
                continue;
            }
            let mask_hex = format!("{:x}", target_mask);
            let aff_path = format!("/proc/irq/{}/smp_affinity", irq_str);
            if Path::new(&aff_path).exists() {
                let cur_raw = fs::read_to_string(&aff_path).unwrap_or_default();
                let cur_trimmed = cur_raw.trim();
                if should_save && !cur_trimmed.is_empty() {
                    saved_lines.push(format!("{}:{}", aff_path, cur_trimmed));
                }
                let cur_mask = u64::from_str_radix(&cur_trimmed.replace(',', ""), 16).ok();
                if cur_mask != Some(target_mask) {
                    let _ = fs::write(&aff_path, &mask_hex);
                }
            }
        }
        if should_save && !saved_lines.is_empty() {
            let _ = fs::write(save_file, saved_lines.join("\n"));
        }
    }

    fn restore_offloaded_irqs() {
        let nvt_save = Path::new("/dev/lynx_orig_nvt_irq_big_cores");
        if let Ok(orig) = fs::read_to_string(nvt_save) {
            let orig_trim = orig.trim();
            if !orig_trim.is_empty() && Path::new("/proc/nvt_irq_big_cores").exists() {
                let _ = fs::write("/proc/nvt_irq_big_cores", orig_trim);
            }
            let _ = fs::remove_file(nvt_save);
        }
        let save_file = Path::new("/dev/lynx_orig_irq_aff");
        if let Ok(content) = fs::read_to_string(save_file) {
            for line in content.lines() {
                if let Some((path, orig)) = line.split_once(':') {
                    if !orig.is_empty() {
                        let _ = fs::write(path, orig);
                    }
                }
            }
            let _ = fs::remove_file(save_file);
        }
    }

    #[cfg(any(target_os = "android", target_os = "linux"))]
    fn set_tid_nice(tid: u32, nice: i32) {
        extern "C" {
            fn setpriority(which: i32, who: u32, prio: i32) -> i32;
        }
        unsafe {
            let _ = setpriority(0, tid, nice);
        }
    }

    #[cfg(not(any(target_os = "android", target_os = "linux")))]
    fn set_tid_nice(_tid: u32, _nice: i32) {}

    /// Parses Linux `/proc/<pid>/task/<tid>/stat` live `nice` value (field 19, index 16 after `) `),
    /// safely handling thread names containing spaces or parentheses (e.g. `(Worker Thread)`).
    pub(crate) fn parse_stat_nice(stat: &str) -> Option<i32> {
        let after_comm = stat.rsplit_once(')')?.1;
        let nice_tok = after_comm.split_whitespace().nth(16)?;
        nice_tok.parse::<i32>().ok()
    }

    /// Ultra-lightweight 4s guard for active game hot threads (zero `/proc` or `task/` directory scans).
    /// Restores any cached critical/worker thread whose nice value drifted worse (higher) than target.
    pub fn guard_active_game_thread_priorities(pid: u32) -> usize {
        let snapshot: Vec<(u32, i32)> = match ACTIVE_GAME_HOT_TIDS.get() {
            Some(store) => match store.lock() {
                Ok(guard) if guard.0 == pid => guard.1.clone(),
                _ => return 0,
            },
            None => return 0,
        };
        let mut restored = 0usize;
        for (tid, target_nice) in snapshot {
            if target_nice >= 0 {
                continue;
            }
            let stat_path = format!("/proc/{}/task/{}/stat", pid, tid);
            let Ok(stat) = fs::read_to_string(&stat_path) else {
                continue;
            };
            if let Some(live_nice) = Self::parse_stat_nice(&stat) {
                if live_nice > target_nice {
                    Self::set_tid_nice(tid, target_nice);
                    restored += 1;
                }
            }
        }
        restored
    }

    #[cfg(any(target_os = "android", target_os = "linux"))]
    fn set_thread_affinity(tid: u32, mask: u64) {
        if mask == 0 {
            return;
        }
        extern "C" {
            fn syscall(num: i64, ...) -> i64;
        }
        #[cfg(target_arch = "aarch64")]
        const SYS_SCHED_SETAFFINITY: i64 = 122;
        #[cfg(target_arch = "arm")]
        const SYS_SCHED_SETAFFINITY: i64 = 241;
        #[cfg(target_arch = "x86_64")]
        const SYS_SCHED_SETAFFINITY: i64 = 203;
        #[cfg(target_arch = "x86")]
        const SYS_SCHED_SETAFFINITY: i64 = 241;

        let mut cpuset = [0u64; 16]; // 128-byte Linux cpu_set_t
        cpuset[0] = mask;
        unsafe {
            let _ = syscall(
                SYS_SCHED_SETAFFINITY,
                tid as i32 as i64,
                std::mem::size_of_val(&cpuset) as i64,
                cpuset.as_ptr(),
            );
        }
    }

    #[cfg(not(any(target_os = "android", target_os = "linux")))]
    fn set_thread_affinity(_tid: u32, _mask: u64) {}

    fn set_thread_affinity_and_nice(tid: u32, mask: u64, nice: i32) {
        Self::set_tid_nice(tid, nice);
        Self::set_thread_affinity(tid, mask);
    }

    /// Assigns Real-Time I/O scheduling class (`IOPRIO_CLASS_RT`) to a specific thread ID via native
    /// `ioprio_set` syscall (zero fork/exec overhead) so asset/shader reads preempt background writes.
    #[cfg(any(target_os = "android", target_os = "linux"))]
    pub(crate) fn set_tid_ioprio_rt(tid: u32, level: i32) {
        extern "C" {
            fn syscall(num: i64, ...) -> i64;
        }
        #[cfg(target_arch = "aarch64")]
        const SYS_IOPRIO_SET: i64 = 30;
        #[cfg(target_arch = "arm")]
        const SYS_IOPRIO_SET: i64 = 314;
        #[cfg(target_arch = "x86_64")]
        const SYS_IOPRIO_SET: i64 = 251;
        #[cfg(target_arch = "x86")]
        const SYS_IOPRIO_SET: i64 = 289;

        const IOPRIO_WHO_PROCESS: i64 = 1;
        const IOPRIO_CLASS_RT: i32 = 1;
        const IOPRIO_CLASS_SHIFT: i32 = 13;
        let ioprio = ((IOPRIO_CLASS_RT << IOPRIO_CLASS_SHIFT) | level.clamp(0, 7)) as i64;
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, tid as i32 as i64, ioprio);
        }
    }

    #[cfg(not(any(target_os = "android", target_os = "linux")))]
    pub(crate) fn set_tid_ioprio_rt(_tid: u32, _level: i32) {}

    /// Demotes background download/telemetry threads inside game processes to `IOPRIO_CLASS_IDLE`
    /// so asset pre-downloads never contend with active render/shader reads.
    #[cfg(any(target_os = "android", target_os = "linux"))]
    pub(crate) fn set_tid_ioprio_idle(tid: u32) {
        extern "C" {
            fn syscall(num: i64, ...) -> i64;
        }
        #[cfg(target_arch = "aarch64")]
        const SYS_IOPRIO_SET: i64 = 30;
        #[cfg(target_arch = "arm")]
        const SYS_IOPRIO_SET: i64 = 314;
        #[cfg(target_arch = "x86_64")]
        const SYS_IOPRIO_SET: i64 = 251;
        #[cfg(target_arch = "x86")]
        const SYS_IOPRIO_SET: i64 = 289;

        const IOPRIO_WHO_PROCESS: i64 = 1;
        const IOPRIO_CLASS_IDLE: i32 = 3;
        const IOPRIO_CLASS_SHIFT: i32 = 13;
        let ioprio = ((IOPRIO_CLASS_IDLE << IOPRIO_CLASS_SHIFT) | 7) as i64;
        unsafe {
            let _ = syscall(SYS_IOPRIO_SET, IOPRIO_WHO_PROCESS, tid as i32 as i64, ioprio);
        }
    }

    #[cfg(not(any(target_os = "android", target_os = "linux")))]
    pub(crate) fn set_tid_ioprio_idle(_tid: u32) {}

    /// Finds all running PIDs belonging to a package (base process + `:UnityKillsMe` / `:render` sub-processes).
    pub fn find_all_pids_for_package(pkg: &str) -> Vec<u32> {
        let pkg_clean = pkg.split(':').next().unwrap_or(pkg).trim();
        if pkg_clean.is_empty() {
            return Vec::new();
        }
        let colon_prefix = format!("{}:", pkg_clean);
        let mut pids = Vec::new();
        if let Ok(entries) = fs::read_dir("/proc") {
            for entry in entries.flatten() {
                if let Ok(file_name) = entry.file_name().into_string() {
                    if let Ok(pid) = file_name.parse::<u32>() {
                        let cmd_path = entry.path().join("cmdline");
                        if let Ok(bytes) = fs::read(&cmd_path) {
                            let cmd_str = String::from_utf8_lossy(&bytes);
                            let first = cmd_str.split('\0').next().unwrap_or("").trim();
                            if first == pkg_clean || first.starts_with(&colon_prefix) {
                                pids.push(pid);
                            }
                        }
                    }
                }
            }
        }
        pids.sort_unstable();
        pids
    }

    pub(crate) fn compute_engine_pid_score(has_engine_thread: bool, rss_kb: u64, thread_count: u64) -> u64 {
        let engine_bonus = if has_engine_thread { 1_000_000_000u64 } else { 0 };
        engine_bonus
            .saturating_add(rss_kb.saturating_mul(16))
            .saturating_add(thread_count)
    }

    fn score_game_engine_pid(pid: u32) -> u64 {
        let rss_kb = fs::read_to_string(format!("/proc/{}/status", pid))
            .ok()
            .and_then(|txt| {
                txt.lines()
                    .find(|l| l.starts_with("VmRSS:"))
                    .and_then(|l| l.split_whitespace().nth(1)?.parse::<u64>().ok())
            })
            .unwrap_or(0);

        let mut has_engine_thread = false;
        let mut thread_count = 0u64;
        if let Ok(tasks) = fs::read_dir(format!("/proc/{}/task", pid)) {
            for t in tasks.flatten() {
                thread_count += 1;
                if has_engine_thread {
                    continue;
                }
                if let Ok(comm) = fs::read_to_string(t.path().join("comm")) {
                    let lower = comm.trim().to_ascii_lowercase();
                    if lower.contains("unitymain")
                        || lower.contains("unitygfx")
                        || lower.contains("gamethread")
                        || lower.contains("renderthread")
                        || lower.contains("rhithread")
                        || lower.contains("rhiinterrupt")
                        || lower.contains("taskgraph")
                        || lower.contains("mali-cmar")
                        || lower.contains("kgsl")
                        || lower.contains("adreno")
                        || lower.contains("powervr")
                        || lower.contains("vkworker")
                        || lower.contains("glworker")
                        || lower.contains("glthread")
                        || lower.contains("vulkanthread")
                        || lower.contains("sdlthread")
                        || lower.contains("emuthread")
                        || lower.contains("cputhread")
                        || lower.contains("gputhread")
                        || lower == "ee thread"
                        || lower == "gs thread"
                    {
                        has_engine_thread = true;
                    }
                }
            }
        }

        Self::compute_engine_pid_score(has_engine_thread, rss_kb, thread_count)
    }

    /// Locates the primary game engine PID for a package across base and `:subprocess` processes.
    pub fn find_pid_for_package(pkg: &str) -> Option<u32> {
        let pids = Self::find_all_pids_for_package(pkg);
        pids.into_iter()
            .max_by_key(|&pid| (Self::score_game_engine_pid(pid), pid))
    }

    /// Promotes ALL processes of a game package into `top-app` cpuset/cpuctl (escaping `foreground` 0-5 locks),
    /// keeps secondary wrapper PIDs off reserved Big/Prime cores, and locks `gx_top_app_pid` + thread tuning
    /// onto the true highest-scored game engine PID (e.g. `:UnityKillsMe`).
    pub fn promote_package_to_top_app(pkg: &str) -> Option<u32> {
        let pids = Self::find_all_pids_for_package(pkg);
        if pids.is_empty() {
            return None;
        }

        for &pid in &pids {
            let pid_s = pid.to_string();
            Self::write_opt("/dev/cpuset/top-app/cgroup.procs", &pid_s);
            Self::write_opt("/dev/cpuctl/top-app/cgroup.procs", &pid_s);
            Self::write_opt("/sys/fs/cgroup/top-app/cgroup.procs", &pid_s);
        }

        let primary_pid = pids
            .iter()
            .copied()
            .max_by_key(|&pid| (Self::score_game_engine_pid(pid), pid))?;

        let cap = HardwareCapability::resolve();
        let topo = TopologyMasks::from_policies(&cap.cpu.policies, cap.cpu.total_cores);
        let worker_mask = if topo.has_asymmetric_worker_pool() {
            let prime_mask: u64 = topo
                .prime_cores
                .iter()
                .fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
            let m = topo.all_mask & !prime_mask;
            if m.count_ones() >= 2 { m } else { topo.all_mask }
        } else {
            topo.all_mask
        };

        for &pid in &pids {
            if pid == primary_pid {
                continue;
            }
            if Self::is_process_in_startup_grace(pid, 30.0) {
                continue;
            }
            if let Ok(tasks) = fs::read_dir(format!("/proc/{}/task", pid)) {
                for t in tasks.flatten() {
                    if let Ok(tid) = t.file_name().to_string_lossy().parse::<u32>() {
                        Self::set_thread_affinity(tid, worker_mask);
                    }
                }
            }
        }

        let primary_pid_str = primary_pid.to_string();
        let live_gx = Self::read_trimmed("/sys/module/ged/parameters/gx_top_app_pid");
        if LAST_GX_TOP_PID.load(std::sync::atomic::Ordering::Relaxed) != primary_pid
            || live_gx.as_deref() != Some(primary_pid_str.as_str())
        {
            Self::write_opt("/sys/module/ged/parameters/gx_top_app_pid", &primary_pid_str);
            LAST_GX_TOP_PID.store(primary_pid, std::sync::atomic::Ordering::Relaxed);
        }
        Self::sync_sol_game_pid(primary_pid);

        Self::optimize_pid(primary_pid);
        Some(primary_pid)
    }

    /// Emits JSON status of the game optimizer.
    pub fn status_json() -> String {
        let is_active = Path::new("/dev/lynx_active_game").exists();
        let uclamp_val = Self::read_trimmed("/dev/cpuctl/top-app/cpu.uclamp.min")
            .or_else(|| Self::read_trimmed("/sys/fs/cgroup/top-app/cpu.uclamp.min"))
            .or_else(|| Self::read_trimmed("/dev/cpuset/top-app/cpu.uclamp.min"))
            .unwrap_or_else(|| "0".to_string());
        let sched_lib = Self::read_trimmed("/proc/sys/kernel/sched_lib_name").unwrap_or_default();
        let has_sched_lib = !sched_lib.is_empty();
        let sol_game_pid = Self::read_trimmed("/proc/sys/kernel/sol_game_pid")
            .and_then(|s| s.parse::<u32>().ok())
            .unwrap_or(0);

        format!(
            "{{\"game_mode_active\":{},\"uclamp_min\":\"{}\",\"sched_lib_injected\":{},\"sol_game_pid\":{}}}",
            is_active, uclamp_val, has_sched_lib, sol_game_pid
        )
    }

    /// Returns true while a game process is still inside its startup grace window so engines
    /// querying `sched_getaffinity()` during initialization (e.g. UE4/5 `NumberOfCores()`)
    /// never see a 1-core mask and disable `RHIThread`/`RenderThread`.
    fn is_process_in_startup_grace(pid: u32, grace_secs: f64) -> bool {
        let Ok(stat) = fs::read_to_string(format!("/proc/{}/stat", pid)) else {
            return true;
        };
        let Ok(uptime_txt) = fs::read_to_string("/proc/uptime") else {
            return true;
        };
        let (Some(start_ticks), Some(uptime_secs)) = (
            parse_proc_starttime_ticks(&stat),
            parse_uptime_secs(&uptime_txt),
        ) else {
            return true;
        };
        let age_secs = (uptime_secs - (start_ticks as f64 / 100.0)).max(0.0);
        age_secs < grace_secs
    }
}

/// Parses Linux `/proc/<pid>/stat` field 22 (`starttime` in clock ticks since boot),
/// safely handling spaces and parentheses inside the process `comm` field.
pub(crate) fn parse_proc_starttime_ticks(stat_line: &str) -> Option<u64> {
    let close_paren = stat_line.rfind(')')?;
    let after_comm = stat_line.get(close_paren + 1..)?;
    after_comm.split_whitespace().nth(19)?.parse::<u64>().ok()
}

/// Parses system uptime in seconds from the first token of `/proc/uptime`.
pub(crate) fn parse_uptime_secs(uptime_line: &str) -> Option<f64> {
    uptime_line.split_whitespace().next()?.parse::<f64>().ok()
}

/// Resolves the CPU affinity mask for an exclusive big-core slot:
/// - During startup grace, keeps `all_mask` so engines detect full core count
///   (e.g. UE4/5 `FAndroidMisc::NumberOfCores()` and Unity worker pool sizing).
/// - After startup on SoCs with 2+ exclusive prime cores (e.g. 6+2 MT6781 / SD660),
///   pins BOTH `RenderBackend` (`assigned_core`, e.g. CPU 7) and `MainGameLoop`
///   (`assigned_core`, e.g. CPU 6) to disjoint single prime cores so CFS `wake_affine`
///   never stacks both `nice -20` threads onto the same core (e.g. CPU 7).
/// - On 1-prime-core SoCs (`reserved_mask.count_ones() <= 1`), keeps `all_mask` for
///   `MainGameLoop` so it never starves alone on a single core.
pub(crate) fn resolve_exclusive_slot_mask(
    role: ThreadRole,
    assigned_core: usize,
    reserved_mask: u64,
    all_mask: u64,
    in_startup_grace: bool,
) -> u64 {
    if in_startup_grace {
        return all_mask;
    }
    if role == ThreadRole::MainGameLoop && reserved_mask.count_ones() < 2 {
        return all_mask;
    }
    if assigned_core < 64 {
        1u64 << assigned_core
    } else {
        all_mask
    }
}

/// Formats `cpu.uclamp.min` for both modern percentage-based `cpuctl`/`cgroup2` (`max` or decimal
/// `100.00`) and legacy 1024-scaled `cpuset` backports without hardcoding kernel version.
pub(crate) fn format_uclamp_min_for_max(min_ratio_pct: u32, max_raw: Option<&str>) -> String {
    let clamped = min_ratio_pct.min(100);
    if let Some(raw) = max_raw {
        let trimmed = raw.trim();
        if trimmed.eq_ignore_ascii_case("max") || trimmed.contains('.') {
            return clamped.to_string();
        }
        if let Ok(max_num) = trimmed.parse::<u32>() {
            if max_num > 100 {
                return ((clamped * max_num) / 100).to_string();
            }
        }
    }
    clamped.to_string()
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum ThreadRole {
    RenderBackend,
    MainGameLoop,
    EngineHeavyWorker,
    ActiveGeneric,
    GpuShaderCompiler,
    AssetStreamLoader,
    GpuDriverWorker,
    AudioRealtime,
    AntiCheatSafe,
    BackgroundHelper,
    QuarantineLow,
}

impl ThreadRole {
    pub(crate) fn tier(self) -> u8 {
        match self {
            Self::RenderBackend => 4,
            Self::MainGameLoop => 3,
            Self::EngineHeavyWorker => 2,
            Self::ActiveGeneric => 1,
            Self::GpuShaderCompiler
            | Self::AssetStreamLoader
            | Self::GpuDriverWorker
            | Self::AudioRealtime
            | Self::AntiCheatSafe
            | Self::BackgroundHelper
            | Self::QuarantineLow => 0,
        }
    }
}

#[derive(Debug, Clone)]
pub(crate) struct ThreadInfo {
    pub(crate) tid: u32,
    pub(crate) ticks: u64,
    pub(crate) role: ThreadRole,
    pub(crate) is_engine_worker_pool: bool,
    pub(crate) is_gpu_submit: bool,
}

pub(crate) fn is_gpu_submit_thread(comm_lower: &str) -> bool {
    comm_lower.contains("rhithread")
        || comm_lower.contains("rhi_thread")
        || comm_lower.contains("unitygfx")
        || comm_lower.contains("vksubmit")
        || comm_lower.contains("vkworker")
        || comm_lower.contains("glworker")
}

pub(crate) fn compute_low_little_mask(little_mask: u64) -> u64 {
    if little_mask == 0 {
        return 0x0F;
    }
    let mut low = 0u64;
    let mut count = 0usize;
    for bit in 0..64 {
        if (little_mask & (1u64 << bit)) != 0 {
            low |= 1u64 << bit;
            count += 1;
            if count >= 4 {
                break;
            }
        }
    }
    if low != 0 { low } else { little_mask }
}

pub(crate) fn select_exclusive_tids(threads: &[ThreadInfo], max_slots: usize) -> Vec<u32> {
    if max_slots == 0 || threads.is_empty() {
        return Vec::new();
    }
    let mut picked: Vec<u32> = Vec::with_capacity(max_slots);

    // Pass 1: Prefer actual GPU-submission threads (RHIThread / UnityGfxDeviceW / VkSubmit)
    // over generic RenderThread 1 so UE4/5 RHIThread never gets evicted off CPU 7 mid-session.
    if let Some(t) = threads
        .iter()
        .find(|t| t.role == ThreadRole::RenderBackend && t.is_gpu_submit)
        .or_else(|| threads.iter().find(|t| t.role == ThreadRole::RenderBackend))
    {
        picked.push(t.tid);
    }
    if picked.len() < max_slots {
        if let Some(t) = threads
            .iter()
            .find(|t| t.role == ThreadRole::MainGameLoop && !picked.contains(&t.tid))
        {
            picked.push(t.tid);
        }
    }
    // Pass 2: Promote secondary RenderBackend / MainGameLoop threads (e.g. dual UnityMain in MLBB)
    for t in threads {
        if picked.len() >= max_slots {
            break;
        }
        if matches!(t.role, ThreadRole::RenderBackend | ThreadRole::MainGameLoop)
            && !picked.contains(&t.tid)
        {
            picked.push(t.tid);
        }
    }
    // Pass 3: Fallback only if unused slots remain (ActiveGeneric with non-zero CPU ticks)
    for t in threads {
        if picked.len() >= max_slots {
            break;
        }
        if t.role == ThreadRole::ActiveGeneric && t.ticks > 0 && !picked.contains(&t.tid) {
            picked.push(t.tid);
        }
    }
    picked
}

#[derive(Debug, Clone)]
pub(crate) struct TopologyMasks {
    pub(crate) all_mask: u64,
    pub(crate) little_mask: u64,
    pub(crate) prime_cores: Vec<usize>,
}

impl TopologyMasks {
    pub(crate) fn from_policies(policies: &[crate::hardware::capability::PolicyCapability], total_cores: usize) -> Self {
        let cores = total_cores.max(1);
        let fallback_all: u64 = if cores >= 64 { !0 } else { (1u64 << cores) - 1 };

        if policies.is_empty() {
            return Self {
                all_mask: fallback_all,
                little_mask: fallback_all,
                prime_cores: (0..cores).collect(),
            };
        }

        let mut all_mask: u64 = 0;
        let min_policy_freq = policies.iter().map(|p| p.max_freq).min().unwrap_or(0);
        let max_policy_freq = policies.iter().map(|p| p.max_freq).max().unwrap_or(0);

        let mut little_mask: u64 = 0;
        let mut prime_cores: Vec<usize> = Vec::new();

        for p in policies {
            let parsed = parse_cpu_list(&p.related_cpus);
            let mut p_mask = 0u64;
            for &id in &parsed {
                if id < 64 {
                    all_mask |= 1u64 << id;
                    p_mask |= 1u64 << id;
                }
            }
            if p.max_freq == min_policy_freq {
                little_mask |= p_mask;
            }
            if p.max_freq == max_policy_freq {
                for id in parsed {
                    if id < 64 && !prime_cores.contains(&id) {
                        prime_cores.push(id);
                    }
                }
            }
        }
        prime_cores.sort_unstable();

        if all_mask == 0 {
            all_mask = fallback_all;
        }
        if little_mask == 0 {
            little_mask = all_mask;
        }

        Self {
            all_mask,
            little_mask,
            prime_cores,
        }
    }

    pub(crate) fn has_asymmetric_worker_pool(&self) -> bool {
        if self.prime_cores.is_empty() {
            return false;
        }
        let prime_mask: u64 = self
            .prime_cores
            .iter()
            .fold(0u64, |acc, &c| if c < 64 { acc | (1u64 << c) } else { acc });
        let non_prime = self.all_mask & !prime_mask;
        non_prime != 0
    }

    /// Returns a CPU bitmask covering all high-performance (Big + Prime) cores by excluding the
    /// lowest-frequency Little cluster. Falls back to `all_mask` on symmetric topologies.
    pub(crate) fn big_plus_prime_mask(&self) -> u64 {
        let high = self.all_mask & !self.little_mask;
        if high != 0 {
            high
        } else {
            self.all_mask
        }
    }
}

pub(crate) fn resolve_heavy_render_worker_override(
    comm: &str,
    role: ThreadRole,
    topo: &TopologyMasks,
    reserved_mask: u64,
    base_mask: u64,
    base_nice: i32,
) -> (u64, i32) {
    // On 6+2 / symmetric topologies where every Big core is reserved for Render+Main,
    // pin UnityMultiRende and mali-cmar-backe to non-reserved cores at nice -10
    // (above mali-compiler -9 & workers -6, strictly below AudioRealtime -12 & Big -20)
    // to stop Big-core collisions and Little-core preemption storms.
    let high_non_reserved = topo.big_plus_prime_mask() & !reserved_mask;
    if high_non_reserved == 0 && reserved_mask != 0 {
        let lower = comm.trim().to_ascii_lowercase();
        let is_hot_pipeline = (role == ThreadRole::EngineHeavyWorker && lower.contains("multirend"))
            || (role == ThreadRole::GpuDriverWorker && lower.contains("mali-cmar"));
        if is_hot_pipeline {
            let non_reserved = topo.all_mask & !reserved_mask;
            if non_reserved != 0 {
                return (non_reserved, -10);
            }
        }
    }
    (base_mask, base_nice)
}

pub(crate) fn resolve_shader_compiler_policy(topo: &TopologyMasks, reserved_mask: u64) -> (u64, i32) {
    let high_non_reserved = topo.big_plus_prime_mask() & !reserved_mask;
    if high_non_reserved != 0 {
        (topo.big_plus_prime_mask(), -12)
    } else {
        // 6+2 / symmetric topologies where every Big core is reserved for Render+Main:
        // Confine shader compiler to non-reserved worker cores (e.g. CPU 0-5) at nice -9
        // (above nice -8 workers, strictly below AudioRealtime -12 so shader bursts never starve audio).
        let non_reserved = topo.all_mask & !reserved_mask;
        let mask = if non_reserved != 0 { non_reserved } else { topo.all_mask };
        (mask, -9)
    }
}

pub(crate) fn mask_to_cpuset_list(mask: u64) -> String {
    if mask == 0 {
        return String::new();
    }
    let mut ranges: Vec<String> = Vec::new();
    let mut cpu = 0usize;
    while cpu < 64 {
        if (mask & (1u64 << cpu)) != 0 {
            let start = cpu;
            while cpu + 1 < 64 && (mask & (1u64 << (cpu + 1))) != 0 {
                cpu += 1;
            }
            if start == cpu {
                ranges.push(start.to_string());
            } else {
                ranges.push(format!("{}-{}", start, cpu));
            }
        }
        cpu += 1;
    }
    ranges.join(",")
}

pub(crate) fn parse_cpu_list(spec: &str) -> Vec<usize> {
    let mut out = Vec::new();
    for token in spec.split(|c: char| c.is_whitespace() || c == ',') {
        let tok = token.trim();
        if tok.is_empty() {
            continue;
        }
        if let Some((start_s, end_s)) = tok.split_once('-') {
            if let (Ok(s), Ok(e)) = (start_s.trim().parse::<usize>(), end_s.trim().parse::<usize>()) {
                let (lo, hi) = if s <= e { (s, e) } else { (e, s) };
                for id in lo..=hi {
                    if id < 64 && !out.contains(&id) {
                        out.push(id);
                    }
                }
            }
        } else if let Ok(id) = tok.parse::<usize>() {
            if id < 64 && !out.contains(&id) {
                out.push(id);
            }
        }
    }
    out
}

/// Computes effective CPU ranking ticks for `raw_samples` = `[(tid, cumulative_ticks)]` using
/// live delta ticks since the previous sweep whenever available, falling back to cumulative ticks
/// on the first sweep or during idle/paused frames so unknown custom engines pin their hottest active threads.
pub(crate) fn compute_rank_ticks(
    pid: u32,
    raw_samples: &[(u32, u64)],
    prev_map: &mut std::collections::HashMap<(u32, u32), u64>,
) -> Vec<u64> {
    if prev_map.len() > 2048 {
        prev_map.retain(|(p, _), _| *p == pid);
        if prev_map.len() > 2048 {
            prev_map.clear();
        }
    }

    let mut has_prev = false;
    let mut deltas = Vec::with_capacity(raw_samples.len());
    let mut max_delta = 0u64;

    for &(tid, ticks) in raw_samples {
        let delta = if let Some(&prev) = prev_map.get(&(pid, tid)) {
            has_prev = true;
            ticks.saturating_sub(prev)
        } else {
            ticks
        };
        if has_prev {
            max_delta = max_delta.max(delta);
        }
        deltas.push(delta);
    }

    // Replace previous snapshot for this PID cleanly (evicting exited TIDs)
    prev_map.retain(|(p, _), _| *p != pid);
    for &(tid, ticks) in raw_samples {
        prev_map.insert((pid, tid), ticks);
    }

    if has_prev && max_delta > 0 {
        deltas
    } else {
        raw_samples.iter().map(|(_, ticks)| *ticks).collect()
    }
}

/// Universal engine-agnostic nice target selector with intra-process `mmap_sem` anti-inversion.
/// Compresses the CFS nice spread on shared worker cores (`CPU 0-5`) so low-activity/anti-cheat
/// (`AntiCheatSafe`, `BackgroundHelper`, e.g. `Thread-48` calling `munmap()`) and quarantined
/// telemetry threads (`QuarantineLow`) are NEVER starved 15x-135x while holding the process-wide
/// `mm->mmap_sem` write lock (which Linux `rwsem` does not priority-inherit, otherwise freezing
/// `main` UI / `GameThread` / `RHIThread` in `do_page_fault` for 3-5s -> ANR).
pub(crate) fn resolve_thread_target_nice(
    role: ThreadRole,
    is_engine_worker_pool: bool,
    eff_ticks: u64,
    shader_compiler_nice: i32,
) -> i32 {
    match role {
        ThreadRole::RenderBackend | ThreadRole::MainGameLoop => -10,
        ThreadRole::AudioRealtime => -12,
        ThreadRole::GpuShaderCompiler => shader_compiler_nice,
        ThreadRole::AssetStreamLoader => -7,
        ThreadRole::EngineHeavyWorker | ThreadRole::GpuDriverWorker => -8,
        ThreadRole::AntiCheatSafe => -2,
        ThreadRole::QuarantineLow => 2,
        ThreadRole::ActiveGeneric | ThreadRole::BackgroundHelper => {
            if is_engine_worker_pool || eff_ticks >= 20 {
                -6
            } else {
                -2
            }
        }
    }
}

pub(crate) fn classify_thread_role(comm: &str, ticks: u64, proc_comm: &str) -> ThreadRole {
    let lower = comm.trim().to_ascii_lowercase();

    // On-demand GPU shader / pipeline compiler & shader loader threads (Mali, Adreno, Xclipse, Vulkan/GLES).
    // Checked BEFORE generic driver utility quarantine so synchronous shader compilation bursts
    // can leverage idle Big/Prime cores instead of stalling 2.5-3x longer on Little cores.
    if lower.contains("mali-compil")
        || lower.contains("shadercomp")
        || lower.contains("shaderload")
        || lower.contains("qgl-compil")
        || lower.contains("vkpipeline")
        || lower.contains("shader_comp")
        || lower.contains("glsl_comp")
        || lower.contains("spirv")
    {
        return ThreadRole::GpuShaderCompiler;
    }

    // Driver / kernel-helper / audio / telemetry / async loader threads MUST stay off reserved exclusive render cores
    if lower.starts_with("mali-")
        || lower.starts_with("kgsl")
        || lower.contains("adreno")
        || lower.contains("utility-wo")
    {
        return ThreadRole::GpuDriverWorker;
    }
    if lower.contains("audio")
        || lower.contains("sound")
        || lower.contains("fmod")
        || lower.contains("wwise")
        || lower.contains("criware")
        || lower.starts_with("cri_")
        || lower.starts_with("ak::")
    {
        return ThreadRole::AudioRealtime;
    }
    // Burst asset/bundle streaming & decompression loaders (Unity AsyncReadManager / Loading.AsyncRe /
    // Loading.Prefetc / Loading.Preload, MHYLoadThreadWo, AssetBundle, Unreal AsyncLoading/PakAsync, FileIO) run
    // on all_mask at nice -11 + RT I/O so area/character transitions use idle Big/Prime cores without
    // preempting nice -20 render/main.
    if lower.starts_with("loading.")
        || lower.contains("asyncread")
        || lower.contains("asyncre")
        || lower.contains("asyncloading")
        || lower.contains("prefetc")
        || lower.contains("loadthread")
        || lower.contains("mhyload")
        || lower.contains("assetbundle")
        || lower.contains("preload")
        || lower.contains("fileio")
        || lower.contains("pakasync")
        || lower.contains("decompress")
        || lower.contains("streamload")
    {
        return ThreadRole::AssetStreamLoader;
    }

    // Anti-Cheat Integrity Safe Tier: MUST be evaluated BEFORE QuarantineLow & BackgroundHelper so
    // anti-cheat heartbeats keep neutral `nice 0` + normal BE I/O and never trigger timing false-positives.
    if lower.contains("anogs")
        || lower.contains("tprt")
        || lower.contains("tersafe")
        || lower.contains("mhyprot")
        || lower.contains("xigncode")
        || lower.contains("liapp")
        || lower.contains("nprotect")
        || lower.contains("tss_sdk")
        || lower.contains("anticheat")
        || lower.contains("battleye")
        || lower.contains("easyanticheat")
        || lower.contains("npgg")
        || lower.starts_with("msdk")
        || lower.starts_with("tp2")
        || lower == "ace"
        || lower.starts_with("ace_")
        || lower.starts_with("ace-")
        || lower.contains("ace_worker")
        || lower.contains("ace_sdk")
    {
        return ThreadRole::AntiCheatSafe;
    }

    // Quarantine background download, telemetry, and SDK noise threads strictly to low LITTLE cores
    // + nice +10 + IDLE I/O so they never starve main/render threads during 5v5 battles.
    if lower.contains("predownload")
        || lower.starts_with("bdgp_")
        || lower.contains("download")
        || lower.contains("bugly")
        || lower.contains("gcloud")
        || lower.contains("tgp")
        || lower.contains("beacon")
        || lower.contains("crash")
        || lower.contains("report")
        || lower.contains("analytics")
        || lower.contains("cronet")
        || lower.contains("okhttp")
        || lower.contains("webview")
        || lower.contains("adservice")
        || lower.contains("umsdk")
        || lower.contains("tinker")
        || lower.contains("patch")
    {
        return ThreadRole::QuarantineLow;
    }

    // Primary render backend MUST be evaluated BEFORE generic worker patterns so
    // VkWorker / GLWorker / RenderWorker are never misclassified as BackgroundHelper.
    if lower.contains("unitygfx")
        || lower.contains("rhithread")
        || lower.contains("rhi_thread")
        || lower.contains("rhiinterrupt")
        || lower.contains("renderthread")
        || lower.contains("renderworker")
        || lower.contains("gfxworker")
        || lower.contains("vkworker")
        || lower.contains("vksubmit")
        || lower.contains("glworker")
        || lower.contains("glthread")
        || lower.contains("vulkanthread")
        || lower.contains("gputhread")
        || lower.contains("gfxthread")
        || lower.contains("videothread")
        || lower == "gs thread"
        || lower.contains("gs_thread")
    {
        return ThreadRole::RenderBackend;
    }

    // Primary game/main loop thread (Unity, Unreal, SDL, Emulators CPU/EE)
    if lower.contains("unitymain")
        || lower.contains("gamethread")
        || lower.contains("sdlthread")
        || lower.contains("emuthread")
        || lower.contains("cputhread")
        || lower.contains("game_main")
        || lower == "ee thread"
        || lower.contains("ee_thread")
        || lower == "mainthread"
        || (!proc_comm.is_empty() && lower == proc_comm)
    {
        return ThreadRole::MainGameLoop;
    }

    // Continuous per-frame workers (UnityMultiRende, UnityChoreograp, NativeThread, Job.Worker,
    // Unreal TaskGraph / PoolThread / FGWorker / RenderGraph / Chaos / PhysX / Havok)
    if lower.contains("multirend")
        || lower.contains("choreogra")
        || lower.contains("nativethread")
        || lower.starts_with("job.worker")
        || lower.contains("unityjob")
        || lower.contains("taskgraph")
        || lower.contains("poolthread")
        || lower.contains("fgworker")
        || lower.contains("foregroundworke")
        || lower.contains("fasync")
        || lower.contains("rendergraph")
        || lower.contains("chaos")
        || lower.contains("physx")
        || lower.contains("havok")
    {
        return ThreadRole::EngineHeavyWorker;
    }

    if lower.contains("worker")
        || lower.starts_with("job")
        || lower.contains("network")
        || lower.contains("il2cpp")
        || lower.contains("telemetry")
        || lower.contains("okio")
        || lower.contains("firebase")
        || lower.contains("sentry")
        || lower.contains("logupload")
        || lower.contains("apm")
        || lower.contains("gme")
        || lower.contains("astrolabe")
        || lower.contains("mihoyosdk")
        || lower.contains("nanohttpd")
        || lower.contains("noelle")
        || lower.contains("deviceinfo")
        || lower.starts_with("binder:")
        || lower.starts_with("thread-")
        || lower.starts_with("rx")
        || lower.contains("finalizer")
        || lower.contains("jit")
        || lower.contains("heap")
        || lower.contains("gcd")
    {
        return ThreadRole::BackgroundHelper;
    }

    if ticks > 0 {
        ThreadRole::ActiveGeneric
    } else {
        ThreadRole::BackgroundHelper
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hardware::capability::PolicyCapability;
    use std::path::PathBuf;

    fn mock_policy(index: usize, related_cpus: &str, max_freq: u64) -> PolicyCapability {
        PolicyCapability {
            index,
            mtk_cluster_index: index,
            role: String::new(),
            related_cpus: related_cpus.to_string(),
            path: PathBuf::new(),
            gov_tunable_dirs: vec![],
            min_freq: 300_000,
            max_freq,
            available_freqs: vec![],
            available_governors: vec![],
            current_governor: String::new(),
            current_min_freq: 0,
            current_max_freq: max_freq,
            is_locked: false,
        }
    }

    #[test]
    fn dynamic_topology_supports_heterogeneous_and_symmetric_socs() {
        // 6+2 SoC (e.g. Helio G96)
        let topo_6_2 = TopologyMasks::from_policies(
            &[mock_policy(0, "0 1 2 3 4 5", 2_000_000), mock_policy(6, "6 7", 2_050_000)],
            8,
        );
        assert_eq!(topo_6_2.prime_cores, vec![6, 7]);
        assert_eq!(topo_6_2.little_mask, 0b0011_1111);
        assert_eq!(topo_6_2.big_plus_prime_mask(), 0b1100_0000);
        assert!(topo_6_2.has_asymmetric_worker_pool());
        assert_eq!(resolve_shader_compiler_policy(&topo_6_2, 0b1100_0000), (0b0011_1111, -9));
        assert_eq!(
            resolve_heavy_render_worker_override(
                "UnityMultiRende",
                ThreadRole::EngineHeavyWorker,
                &topo_6_2,
                0b1100_0000,
                0b1111_1111,
                -8
            ),
            (0b0011_1111, -10)
        );
        assert_eq!(
            resolve_heavy_render_worker_override(
                "mali-cmar-backe",
                ThreadRole::GpuDriverWorker,
                &topo_6_2,
                0b1100_0000,
                0b1111_1111,
                -8
            ),
            (0b0011_1111, -10)
        );

        // 1+3+4 SoC (e.g. Snapdragon flagship)
        let topo_1_3_4 = TopologyMasks::from_policies(
            &[
                mock_policy(0, "0-3", 1_800_000),
                mock_policy(4, "4-6", 2_400_000),
                mock_policy(7, "7", 3_000_000),
            ],
            8,
        );
        assert_eq!(topo_1_3_4.prime_cores, vec![7]);
        assert_eq!(topo_1_3_4.little_mask, 0b0000_1111);
        assert_eq!(topo_1_3_4.big_plus_prime_mask(), 0b1111_0000);
        assert!(topo_1_3_4.has_asymmetric_worker_pool());

        // Symmetric quad-core (must not isolate or split worker pool)
        let topo_sym = TopologyMasks::from_policies(&[mock_policy(0, "0 1 2 3", 1_800_000)], 4);
        assert_eq!(topo_sym.prime_cores, vec![0, 1, 2, 3]);
        assert_eq!(topo_sym.big_plus_prime_mask(), 0b1111);
        assert!(!topo_sym.has_asymmetric_worker_pool());
    }

    #[test]
    fn thread_classifier_handles_multiple_engines_and_unknown_games() {
        assert_eq!(classify_thread_role("UnityGfxDeviceW", 300, "game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("RHIThread", 250, "ue4game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("UnityMain", 210, "game"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("GameThread", 210, "ue4game"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("UnityMultiRende", 150, "game"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("NativeThread", 145, "game"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("ShaderLoadManag", 90, "game"), ThreadRole::GpuShaderCompiler);
        assert_eq!(classify_thread_role("MHYLoadThreadWo", 90, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("AsyncReadManage", 80, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("Loading.Preload", 75, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("Loading.AsyncRe", 75, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("Loading.Prefetc", 75, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("AssetBundleLoad", 70, "game"), ThreadRole::AssetStreamLoader);
        assert_eq!(classify_thread_role("Job.Worker 0", 85, "game"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("mali-compiler", 95, "game"), ThreadRole::GpuShaderCompiler);
        assert_eq!(classify_thread_role("qgl-compiler", 95, "game"), ThreadRole::GpuShaderCompiler);
        assert_eq!(classify_thread_role("vkpipeline", 95, "game"), ThreadRole::GpuShaderCompiler);
        assert_eq!(classify_thread_role("mali-cmar-backe", 110, "game"), ThreadRole::GpuDriverWorker);
        assert_eq!(classify_thread_role("IL2CPP Threadpo", 120, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("Thread-108", 20, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("MIHOYO_NETWORK", 25, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("GmeSdkMain", 30, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("AstrolabeFlush", 30, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("MiHoYoSDKPoll", 25, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("SentryAsync", 15, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("LogUploadTask", 12, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("apm_sampler", 12, "game"), ThreadRole::BackgroundHelper);
        assert_eq!(classify_thread_role("ComboReportTask", 18, "game"), ThreadRole::QuarantineLow);
        assert_eq!(classify_thread_role("OkHttp Dispatch", 40, "game"), ThreadRole::QuarantineLow);
        assert_eq!(classify_thread_role("CronetPool", 35, "game"), ThreadRole::QuarantineLow);
        assert_eq!(classify_thread_role("UnityChoreograp", 776, "game"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("PreDownloadComb", 13957, "game"), ThreadRole::QuarantineLow);
        assert_eq!(classify_thread_role("bdgp_1.4.173_2", 4845, "game"), ThreadRole::QuarantineLow);
        assert_eq!(classify_thread_role("CustomRenderX", 190, "custom"), ThreadRole::ActiveGeneric);
    }

    #[test]
    fn exclusive_pinning_promotes_dual_unity_main_over_active_generic() {
        let threads = vec![
            ThreadInfo { tid: 101, ticks: 7457, role: ThreadRole::MainGameLoop, is_engine_worker_pool: false, is_gpu_submit: false },
            ThreadInfo { tid: 102, ticks: 5837, role: ThreadRole::MainGameLoop, is_engine_worker_pool: false, is_gpu_submit: false },
            ThreadInfo { tid: 103, ticks: 13957, role: ThreadRole::QuarantineLow, is_engine_worker_pool: false, is_gpu_submit: false },
            ThreadInfo { tid: 104, ticks: 5969, role: ThreadRole::ActiveGeneric, is_engine_worker_pool: false, is_gpu_submit: false },
        ];
        assert_eq!(select_exclusive_tids(&threads, 2), vec![101, 102]);
        assert_eq!(compute_low_little_mask(0b0011_1111), 0b0000_1111);
    }

    #[test]
    fn exclusive_pinning_prefers_rhithread_over_higher_tick_render_thread() {
        // Simulates WuWa mid-session where RenderThread 1 accumulates more ticks than RHIThread.
        // RHIThread must KEEP exclusive CPU 7 slot alongside GameThread on CPU 6.
        let threads = vec![
            ThreadInfo { tid: 25817, ticks: 66604, role: ThreadRole::RenderBackend, is_engine_worker_pool: false, is_gpu_submit: false },
            ThreadInfo { tid: 25647, ticks: 30255, role: ThreadRole::RenderBackend, is_engine_worker_pool: false, is_gpu_submit: true },
            ThreadInfo { tid: 24685, ticks: 66309, role: ThreadRole::MainGameLoop, is_engine_worker_pool: false, is_gpu_submit: false },
        ];
        assert_eq!(select_exclusive_tids(&threads, 2), vec![25647, 24685]);
        assert!(is_gpu_submit_thread("rhithread"));
        assert!(is_gpu_submit_thread("unitygfxdevicew"));
        assert!(!is_gpu_submit_thread("renderthread 1"));
    }

    #[test]
    fn uclamp_formatter_handles_cpuctl_max_decimal_and_legacy_1024_scales() {
        assert_eq!(format_uclamp_min_for_max(70, Some("max")), "70");
        assert_eq!(format_uclamp_min_for_max(70, Some("100.00")), "70");
        assert_eq!(format_uclamp_min_for_max(70, Some("100")), "70");
        assert_eq!(format_uclamp_min_for_max(70, Some("1024")), "716");
        assert_eq!(format_uclamp_min_for_max(120, Some("max")), "100");
        assert_eq!(format_uclamp_min_for_max(70, None), "70");
    }

    #[cfg(any(target_os = "android", target_os = "linux"))]
    #[test]
    fn thread_priority_and_affinity_syscalls_take_effect_on_target_pid() {
        let Ok(mut child) = Command::new("sleep").arg("2").spawn() else {
            return;
        };
        let pid = child.id();
        GameController::set_tid_nice(pid, -12);
        GameController::set_thread_affinity(pid, 0b0000_0001);
        GameController::set_tid_ioprio_rt(pid, 0);

        let stat_ok = fs::read_to_string(format!("/proc/{}/stat", pid))
            .ok()
            .and_then(|s| s.rfind(')').map(|pos| s[pos + 1..].split_whitespace().nth(16).map(|n| n.to_string())))
            .flatten();
        let cpus_ok = fs::read_to_string(format!("/proc/{}/status", pid))
            .ok()
            .and_then(|s| {
                s.lines()
                    .find(|l| l.starts_with("Cpus_allowed:"))
                    .map(|l| l.trim_start_matches("Cpus_allowed:").trim().to_string())
            });

        let is_root = fs::read_to_string("/proc/self/status")
            .map(|s| s.lines().any(|l| l.starts_with("Uid:") && l.split_whitespace().nth(1) == Some("0")))
            .unwrap_or(false);

        #[cfg(target_arch = "aarch64")]
        let ioprio_val = {
            extern "C" {
                fn syscall(num: i64, ...) -> i64;
            }
            const SYS_IOPRIO_GET: i64 = 31;
            const IOPRIO_WHO_PROCESS: i64 = 1;
            unsafe { syscall(SYS_IOPRIO_GET, IOPRIO_WHO_PROCESS, pid as i32 as i64) }
        };

        let _ = child.kill();
        let _ = child.wait();

        if is_root {
            assert_eq!(stat_ok.as_deref(), Some("-12"));
            #[cfg(target_arch = "aarch64")]
            assert_eq!(ioprio_val, 1 << 13);
        }
        if let Some(mask) = cpus_ok {
            let parsed = u64::from_str_radix(mask.trim_start_matches('0'), 16).unwrap_or(1);
            assert_eq!(parsed, 1);
        }
    }

    #[test]
    fn sd_uhs_reprobe_policy_enforces_temp_cooldown_and_attempt_caps() {
        let fallback = "sclk=47999984 mclk=50000000 timing=2 f_max=50000000 sdr104=0 hs=1 hs_phase=0 cap_hz=0 stepdowns=0\n";
        let capped_48 = "sclk=47999984 mclk=50000000 timing=2 f_max=50000000 sdr104=0 hs=1 hs_phase=0 cap_hz=50000000 stepdowns=2\n";
        let healthy = "sclk=96000000 mclk=96000000 timing=6 f_max=97000000 sdr104=1 hs=1 cap_hz=0 stepdowns=0\n";

        assert!(GameController::should_reprobe_sd_uhs(fallback, 360, 365, 0, u64::MAX));
        assert!(GameController::should_reprobe_sd_uhs(fallback, 365, 365, 1, 600));
        assert!(!GameController::should_reprobe_sd_uhs(fallback, 366, 365, 0, u64::MAX));
        assert!(!GameController::should_reprobe_sd_uhs(healthy, 350, 365, 0, u64::MAX));
        assert!(!GameController::should_reprobe_sd_uhs(fallback, 350, 365, 2, u64::MAX));
        assert!(!GameController::should_reprobe_sd_uhs(fallback, 350, 365, 0, 599));
        // Persistent kernel stable ceiling (cap_hz < 96MHz), 39MHz SD_HS tier, or prior stepdowns must block 96MHz SDR104 reprobe
        assert!(!GameController::should_reprobe_sd_uhs(capped_48, 340, 365, 0, u64::MAX));
        let hs39 = "sclk=39000000 mclk=40000000 timing=2 f_max=40000000 sdr104=0 hs=1 hs_phase=0 cap_hz=0 stepdowns=0\n";
        let hs48_stepped = "sclk=47999984 mclk=50000000 timing=2 f_max=50000000 sdr104=0 hs=1 hs_phase=0 cap_hz=0 stepdowns=1\n";
        assert!(!GameController::should_reprobe_sd_uhs(hs39, 340, 365, 0, u64::MAX));
        assert!(!GameController::should_reprobe_sd_uhs(hs48_stepped, 340, 365, 0, u64::MAX));

        // 24MHz Default-Speed (`hs=0`) only recovers to 48MHz HS when genuinely cool (<= 36.5C),
        // >= 300s elapsed, and kernel has not capped stable speed below 48MHz.
        let ds24 = "sclk=23999992 mclk=25000000 timing=0 f_max=25000000 sdr104=0 hs=0 hs_phase=1 cap_hz=0\n";
        let ds24_capped = "sclk=23999992 mclk=25000000 timing=0 f_max=25000000 sdr104=0 hs=0 hs_phase=1 cap_hz=25000000 stepdowns=4\n";
        assert_eq!(GameController::resolve_sd_reprobe_target(ds24, 365, 365, 0, u64::MAX), Some("48"));
        assert_eq!(GameController::resolve_sd_reprobe_target(ds24, 410, 365, 0, u64::MAX), None);
        assert_eq!(GameController::resolve_sd_reprobe_target(ds24, 350, 365, 1, 299), None);
        assert_eq!(GameController::resolve_sd_reprobe_target(ds24, 350, 365, 1, 300), Some("48"));
        assert_eq!(GameController::resolve_sd_reprobe_target(ds24_capped, 340, 365, 0, u64::MAX), None);
    }

    #[test]
    fn normal_zone_compaction_detects_high_order_fragmentation() {
        // Post-HSR device state: plenty of order-2/3, but order-4=155 ok; depleted order-4<96 & order-5+<16 must compact
        let fragmented = "Node 0, zone Normal 45582 59513 13941 1587 40 2 0 0 0 0 0\n";
        assert!(GameController::needs_normal_zone_compaction(fragmented));
        let healthy = "Node 0, zone Normal 10000 8000 4000 1200 180 42 8 1 0 0 0\n";
        assert!(!GameController::needs_normal_zone_compaction(healthy));
    }

    #[test]
    fn multiprocess_engine_pid_scorer_prefers_unity_render_process_over_empty_wrapper() {
        let wrapper_score = GameController::compute_engine_pid_score(false, 159_000, 25);
        let unity_score = GameController::compute_engine_pid_score(true, 1_450_000, 140);
        assert!(unity_score > wrapper_score + 1_000_000_000);
    }

    #[test]
    fn thread_classifier_supports_anticheat_safe_tier_ue5_cocos_and_emulators() {
        // Anti-cheat must land in neutral AntiCheatSafe, never QuarantineLow
        for name in ["anogs_worker", "tprt_hb", "ace_worker", "ace", "msdk_core", "mhyprot", "tersafe", "xigncode"] {
            assert_eq!(classify_thread_role(name, 100, "game"), ThreadRole::AntiCheatSafe, "failed for {name}");
        }
        // Make sure bare "ace" substring doesn't false-positive on normal words
        assert_ne!(classify_thread_role("SurfaceView", 100, "game"), ThreadRole::AntiCheatSafe);
        assert_ne!(classify_thread_role("trace_writer", 100, "game"), ThreadRole::AntiCheatSafe);

        // UE4/UE5
        assert_eq!(classify_thread_role("RHIInterrupt", 100, "ue5"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("TaskGraphNP 0", 100, "ue5"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("PoolThread 1", 100, "ue5"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("FGWorkerThread", 100, "ue5"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("AsyncLoadingTh", 100, "ue5"), ThreadRole::AssetStreamLoader);

        // Cocos / Godot / SDL / Emulators
        assert_eq!(classify_thread_role("GLThread 412", 100, "cocos"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("VulkanThread", 100, "godot"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("GS Thread", 100, "ps2"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("SDLThread", 100, "emu"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("EmuThread", 100, "emu"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("CPUThread", 100, "emu"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("EE Thread", 100, "ps2"), ThreadRole::MainGameLoop);
    }

    #[test]
    fn delta_tick_ranker_promotes_newly_active_custom_threads_over_stale_startup_threads() {
        let mut prev = std::collections::HashMap::new();
        // Sweep 1 (first pass): no history -> falls back to cumulative ticks
        let s1 = compute_rank_ticks(4242, &[(1, 5000), (2, 100)], &mut prev);
        assert_eq!(s1, vec![5000, 100]);

        // Sweep 2: TID 1 was idle during menu, TID 2 burned 800 ticks in gameplay -> TID 2 wins!
        let s2 = compute_rank_ticks(4242, &[(1, 5000), (2, 900)], &mut prev);
        assert_eq!(s2, vec![0, 800]);
    }

    #[test]
    fn game_entry_mem_action_adapts_universally_across_ram_tiers_and_pressure() {
        // 8GB RAM healthy (~3.7GB avail, 3.0GB/4.0GB swap free, 450MB free) -> keep recent apps!
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                7800,
                8_000_000,
                450_000,
                3_700_000,
                4_000_000,
                3_000_000
            ),
            GameEntryMemAction::PreserveMultitasking
        );
        // 8GB RAM moderate bloat (avail 32% < 35%, swap 60%) -> trim stale bloat (>=930) only
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                7800,
                8_000_000,
                300_000,
                2_560_000,
                4_000_000,
                2_400_000
            ),
            GameEntryMemAction::TrimStaleBloat
        );
        // 8GB RAM critical exhaustion (avail 20% < 22% or swap 30% < 35%) -> full evict
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                7800,
                8_000_000,
                100_000,
                1_600_000,
                4_000_000,
                2_000_000
            ),
            GameEntryMemAction::FullEvict
        );
        // 4GB Low-RAM stricter gates: 45% avail (1.8GB/4GB) trims bloat; 30% avail triggers full evict
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                4000,
                4_000_000,
                250_000,
                1_800_000,
                2_000_000,
                1_600_000
            ),
            GameEntryMemAction::TrimStaleBloat
        );
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                4000,
                4_000_000,
                120_000,
                1_200_000,
                2_000_000,
                1_500_000
            ),
            GameEntryMemAction::FullEvict
        );
        // 12GB flagship without swap configured (`swap_total_kb == 0`): must not false-trigger
        assert_eq!(
            GameController::evaluate_game_entry_mem_action(
                12000,
                12_000_000,
                900_000,
                6_000_000,
                0,
                0
            ),
            GameEntryMemAction::PreserveMultitasking
        );
    }

    #[test]
    fn game_swappiness_and_sol_boost_scale_across_ram_tiers_and_mglru() {
        let mut mglru_8g = crate::hardware::DeviceTier::classify(8192, None, false, false);
        mglru_8g.is_low_end_ram = false;
        mglru_8g.has_mglru = true;
        assert_eq!(GameController::compute_game_swappiness(&mglru_8g), 5);

        let mut classic_8g = mglru_8g.clone();
        classic_8g.has_mglru = false;
        assert_eq!(GameController::compute_game_swappiness(&classic_8g), 10);

        let mut classic_8g_mountx_sd = classic_8g.clone();
        classic_8g_mountx_sd.has_mountx_sd = true;
        classic_8g_mountx_sd.has_zram = true;
        assert_eq!(GameController::compute_game_swappiness(&classic_8g_mountx_sd), 45);

        let mut low_4g = crate::hardware::DeviceTier::classify(4096, None, true, false);
        low_4g.is_low_end_ram = true;
        low_4g.has_mglru = true;
        assert_eq!(GameController::compute_game_swappiness(&low_4g), 30);

        let mut low_4g_classic = low_4g.clone();
        low_4g_classic.has_mglru = false;
        assert_eq!(GameController::compute_game_swappiness(&low_4g_classic), 50);

        assert_eq!(GameController::compute_sol_game_boost(30), 512);
        assert_eq!(GameController::compute_sol_game_boost(70), 716);
        assert_eq!(GameController::compute_sol_game_boost(80), 819);
        assert_eq!(GameController::compute_sol_game_boost(100), 920);
    }

    #[test]
    fn kswapd_policy_isolates_little_cluster_in_gaming_and_unblocks_in_balance() {
        let topo_6_2 = TopologyMasks::from_policies(
            &[mock_policy(0, "0 1 2 3 4 5", 2_000_000), mock_policy(6, "6 7", 2_050_000)],
            8,
        );
        assert_eq!(GameController::resolve_kswapd_policy(&topo_6_2, true), (0x3f, -10));
        assert_eq!(GameController::resolve_kswapd_policy(&topo_6_2, false), (0xff, -5));

        let topo_1_3_4 = TopologyMasks::from_policies(
            &[
                mock_policy(0, "0-3", 1_800_000),
                mock_policy(4, "4-6", 2_400_000),
                mock_policy(7, "7", 3_000_000),
            ],
            8,
        );
        assert_eq!(GameController::resolve_kswapd_policy(&topo_1_3_4, true), (0x0f, -10));
        assert_eq!(GameController::resolve_kswapd_policy(&topo_1_3_4, false), (0xff, -5));

        let topo_sym = TopologyMasks::from_policies(&[mock_policy(0, "0 1 2 3", 1_800_000)], 4);
        assert_eq!(GameController::resolve_kswapd_policy(&topo_sym, true), (0x0f, -10));
        assert_eq!(GameController::resolve_kswapd_policy(&topo_sym, false), (0x0f, -5));
    }

    #[test]
    fn is_hwc_composer_process_matches_hidl_and_aidl_hwc3() {
        assert!(GameController::is_hwc_composer_process("composer@2.1-se", ""));
        assert!(GameController::is_hwc_composer_process(
            "binder:816_2",
            "/vendor/bin/hw/android.hardware.graphics.composer3-service.mtk\0"
        ));
        assert!(GameController::is_hwc_composer_process(
            "android.hardwar",
            "/vendor/bin/hw/android.hardware.graphics.composer3-service.default\0"
        ));
        assert!(!GameController::is_hwc_composer_process(
            "binder:500_1",
            "/vendor/bin/hw/android.hardware.graphics.allocator@4.0-service-mediatek\0"
        ));
        assert!(!GameController::is_hwc_composer_process(
            "surfaceflinger",
            "/system/bin/surfaceflinger\0"
        ));
    }

    #[test]
    fn classify_thread_role_prioritizes_render_and_unreal_over_generic_worker() {
        assert_eq!(classify_thread_role("VkWorker", 10, "com.example.game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("GLWorker", 10, "com.example.game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("RenderWorker", 10, "com.example.game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("RHIThread", 10, "com.example.game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("UnityGfxDeviceW", 10, "com.example.game"), ThreadRole::RenderBackend);
        assert_eq!(classify_thread_role("GameThread", 10, "com.example.game"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("UnityMain", 10, "com.example.game"), ThreadRole::MainGameLoop);
        assert_eq!(classify_thread_role("WwiseSoundEngin", 5, "com.example.game"), ThreadRole::AudioRealtime);
        assert_eq!(classify_thread_role("ChaosPhysics", 5, "com.example.game"), ThreadRole::EngineHeavyWorker);
        assert_eq!(classify_thread_role("BuglyThread", 5, "com.example.game"), ThreadRole::QuarantineLow);
    }

    #[test]
    fn adaptive_game_gpu_floor_respects_extreme_and_scales_performance_load_thermal() {
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("extreme", 95, 20, 45.0, 82.0, 5),
            (100, false)
        );
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("performance", 95, 85, 42.0, 68.0, 0),
            (80, true)
        );
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("performance", 95, 85, 38.0, 77.0, 0),
            (80, true)
        );
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("performance", 95, 30, 37.0, 60.0, 2),
            (65, false)
        );
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("performance", 95, 30, 37.0, 60.0, 1),
            (95, false)
        );
        assert_eq!(
            GameController::compute_adaptive_game_gpu_floor_pct("performance", 95, 72, 37.0, 60.0, 5),
            (95, false)
        );
    }

    #[test]
    fn deferred_aot_queue_deduplicates_without_blocking() {
        let mut q = Vec::new();
        assert!(GameController::enqueue_aot_package(&mut q, "com.example.game1"));
        assert!(!GameController::enqueue_aot_package(&mut q, "com.example.game1"));
        assert!(!GameController::enqueue_aot_package(&mut q, "/system/bin/app"));
        assert!(GameController::enqueue_aot_package(&mut q, "com.example.game2"));
        assert_eq!(q.len(), 2);
    }

    #[test]
    fn resolve_single_core_irq_mask_spreads_single_bit_masks_off_big_cores() {
        let np_6_2 = [0, 1, 2, 3, 4, 5];
        let big_6_2 = 0b1100_0000u64;
        assert_eq!(GameController::resolve_single_core_irq_mask("wlan0", &np_6_2, 0), 1 << 0);
        assert_eq!(GameController::resolve_single_core_irq_mask("11013000.spi3", &np_6_2, 0), 1 << 1);
        assert_eq!(GameController::resolve_single_core_irq_mask("ufshcd", &np_6_2, 0), 1 << 2);
        assert_eq!(GameController::resolve_single_core_irq_mask("14007000.disp_rdma0", &np_6_2, 0), 1 << 3);
        assert_eq!(GameController::resolve_single_core_irq_mask("13000000.mali", &np_6_2, 0), 1 << 4);
        assert_eq!(GameController::resolve_single_core_irq_mask("13000000.mali", &np_6_2, 1), 1 << 5);
        // 3rd Mali Valhall IRQ (JOB IRQ) must wrap onto CPU 4, NEVER CPU 0 (Boot/Wi-Fi/Audio)
        assert_eq!(GameController::resolve_single_core_irq_mask("13000000.mali", &np_6_2, 2), 1 << 4);
        assert_eq!(GameController::resolve_single_core_irq_mask("13000000.mali", &np_6_2, 3), 1 << 5);
        for line in ["wlan0", "11013000.spi3", "ufshcd", "14013000.dsi", "13000000.mali"] {
            let m = GameController::resolve_single_core_irq_mask(line, &np_6_2, 0);
            assert_eq!(m.count_ones(), 1, "IRQ {} must be single-core mask", line);
            assert_eq!(m & big_6_2, 0, "IRQ {} must stay off Big cores", line);
        }

        let np_4_4 = [0, 1, 2, 3];
        let big_4_4 = 0b1111_0000u64;
        for (idx, line) in ["wlan0", "nvt-ts", "ufshcd", "disp_ovl0", "kgsl-3d0"].iter().enumerate() {
            let m = GameController::resolve_single_core_irq_mask(line, &np_4_4, idx);
            assert_eq!(m.count_ones(), 1);
            assert_eq!(m & big_4_4, 0);
        }
        // GPU IRQs on 4+4 must also stay off CPU 0
        for gpu_idx in 0..4 {
            let m = GameController::resolve_single_core_irq_mask("13000000.mali", &np_4_4, gpu_idx);
            assert_eq!(m & (1 << 0), 0, "GPU IRQ idx {} must stay off CPU 0", gpu_idx);
        }
        assert_eq!(GameController::resolve_single_core_irq_mask("ufshcd", &[], 0), 0);
    }

    #[test]
    fn resolve_thread_target_nice_promotes_unknown_active_workers_safely() {
        assert_eq!(resolve_thread_target_nice(ThreadRole::RenderBackend, false, 0, -8), -10);
        assert_eq!(resolve_thread_target_nice(ThreadRole::MainGameLoop, false, 0, -8), -10);
        assert_eq!(resolve_thread_target_nice(ThreadRole::GpuShaderCompiler, false, 0, -6), -6);
        assert_eq!(resolve_thread_target_nice(ThreadRole::AssetStreamLoader, false, 0, -8), -7);
        assert_eq!(resolve_thread_target_nice(ThreadRole::EngineHeavyWorker, false, 0, -9), -8);
        assert_eq!(resolve_thread_target_nice(ThreadRole::GpuDriverWorker, false, 0, -9), -8);
        assert_eq!(resolve_thread_target_nice(ThreadRole::AudioRealtime, false, 0, -9), -12);
        // AudioRealtime strictly outranks shader compiler (-9) and engine workers (-8)
        assert!(
            resolve_thread_target_nice(ThreadRole::AudioRealtime, false, 0, -9)
                < resolve_thread_target_nice(ThreadRole::GpuShaderCompiler, false, 0, -9)
        );
        assert!(
            resolve_thread_target_nice(ThreadRole::GpuShaderCompiler, false, 0, -9)
                < resolve_thread_target_nice(ThreadRole::EngineHeavyWorker, false, 0, -9)
        );
        // Compressed intra-process floor prevents mm->mmap_sem write-lock starvation (ANR)
        assert_eq!(resolve_thread_target_nice(ThreadRole::AntiCheatSafe, true, 500, -8), -2);
        assert_eq!(resolve_thread_target_nice(ThreadRole::QuarantineLow, true, 500, -8), 2);
        // Behavioral promotion for ANY engine's active generic/worker threads
        assert_eq!(resolve_thread_target_nice(ThreadRole::ActiveGeneric, false, 20, -8), -6);
        assert_eq!(resolve_thread_target_nice(ThreadRole::ActiveGeneric, false, 5, -8), -2);
        assert_eq!(resolve_thread_target_nice(ThreadRole::BackgroundHelper, true, 0, -8), -6);
        assert_eq!(resolve_thread_target_nice(ThreadRole::BackgroundHelper, false, 40, -8), -6);
        assert_eq!(resolve_thread_target_nice(ThreadRole::BackgroundHelper, false, 4, -8), -2);
    }

    #[test]
    fn parse_stat_nice_handles_spaces_and_parens_in_comm() {
        let s1 = "17461 (Worker Thread) S 17130 850 0 0 -1 1077936192 10 0 0 0 100 50 0 0 30 10 90 0 12345 0 0";
        assert_eq!(GameController::parse_stat_nice(s1), Some(10));
        let s2 = "17459 (UnityGfx (Main)) R 17130 850 0 0 -1 1077936192 10 0 0 0 100 50 0 0 0 -20 90 0 12345 0 0";
        assert_eq!(GameController::parse_stat_nice(s2), Some(-20));
        assert_eq!(GameController::parse_stat_nice("malformed"), None);
    }

    #[test]
    fn parse_proc_starttime_handles_spaces_and_parens_in_comm() {
        let s1 = "32721 (ingwaves.global) R 889 889 0 0 -1 1077936192 10 0 0 0 100 50 0 0 20 0 90 0 2676123 0 0";
        assert_eq!(parse_proc_starttime_ticks(s1), Some(2676123));
        let s2 = "32722 (Game (Main) Loop) S 889 889 0 0 -1 1077936192 10 0 0 0 100 50 0 0 20 0 90 0 9876543 0 0";
        assert_eq!(parse_proc_starttime_ticks(s2), Some(9876543));
        assert_eq!(parse_proc_starttime_ticks("malformed"), None);
        assert_eq!(parse_uptime_secs("26791.42 98123.11\n"), Some(26791.42));
        assert_eq!(parse_uptime_secs(""), None);
    }

    #[test]
    fn exclusive_slot_mask_keeps_all_cores_during_startup_grace() {
        let all_mask = 0xFFu64;
        let reserved = 0xC0u64;
        assert_eq!(
            resolve_exclusive_slot_mask(ThreadRole::MainGameLoop, 6, reserved, all_mask, true),
            all_mask
        );
        assert_eq!(
            resolve_exclusive_slot_mask(ThreadRole::RenderBackend, 7, reserved, all_mask, true),
            all_mask
        );
    }

    #[test]
    fn exclusive_slot_mask_separates_main_and_render_on_dual_prime_socs() {
        let all_mask = 0xFFu64;
        // 2-prime-core SoC (e.g. 6+2 MT6781 / SD660): MainGameLoop gets dedicated CPU 6,
        // completely disjoint from RenderBackend on CPU 7 (eliminates CFS wake_affine collision).
        let main_mask = resolve_exclusive_slot_mask(ThreadRole::MainGameLoop, 6, 0xC0u64, all_mask, false);
        let render_mask = resolve_exclusive_slot_mask(ThreadRole::RenderBackend, 7, 0xC0u64, all_mask, false);
        assert_eq!(main_mask, 1u64 << 6);
        assert_eq!(render_mask, 1u64 << 7);
        assert_eq!(main_mask & render_mask, 0);
        // 1-prime-core SoC (e.g. 1+3+4): MainGameLoop falls back to all_mask rather than 1-bit mask
        assert_eq!(
            resolve_exclusive_slot_mask(ThreadRole::MainGameLoop, 7, 0x80u64, all_mask, false),
            all_mask
        );
    }
}
