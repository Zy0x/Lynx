use std::fs;
use std::path::{Path, PathBuf};

use crate::hardware::capability::{GpuDriver, HardwareCapability};
use crate::hardware::device_tier::DeviceTier;
use crate::hardware::storage::StoragePolicy;
use crate::hardware::detector::Vendor;
use crate::hardware::{MtkHardware, QcomHardware};
use crate::profile::profile::Profile;
use crate::profile::GpuMode;
use crate::state::ConfigStore;
use crate::sysfs::SysfsReader;

#[derive(Debug, Clone)]
pub struct PlannedOperation {
    pub subsystem: &'static str,
    pub description: String,
    pub path: PathBuf,
    pub current_value: String,
    pub target_value: String,
    pub critical: bool,
}

pub struct HardwareTranslator;

impl HardwareTranslator {
    /// Helper to add a planned operation only if the node exists, is writable (or root-unlockable),
    /// and its current value differs from target_value.
    fn push_op(
        ops: &mut Vec<PlannedOperation>,
        subsystem: &'static str,
        description: impl Into<String>,
        path: impl Into<PathBuf>,
        target_value: impl Into<String>,
        critical: bool,
    ) {
        let p: PathBuf = path.into();
        if !p.exists() {
            return;
        }
        let target: String = target_value.into();
        let cur = SysfsReader::read_trimmed(&p).unwrap_or_default();
        // Compare against the last queued target for this exact path (if any) so an earlier
        // relax/unclamp op never causes a later restore op to be dropped based on stale live sysfs.
        let last_planned = ops
            .iter()
            .rev()
            .find(|op| op.path == p)
            .map(|op| op.target_value.as_str());
        let effective_cur = last_planned.unwrap_or(cur.as_str());

        // Handle MediaTek fixed OPP status node explicitly
        if p.ends_with("gpufreq_opp_freq") {
            if last_planned.is_some() {
                if effective_cur == target {
                    return;
                }
            } else {
                if target == "0" && cur.contains("fixed OPP is disabled") {
                    return;
                }
                if target != "0" && cur.contains(&format!("freq = {}", target)) && cur.contains("fixed OPP is enabled") {
                    return;
                }
            }
        } else {
            // Handle bracketed active choice strings like "mq-deadline [kyber] none"
            let is_choice_node = p.ends_with("scheduler") || p.ends_with("scaling_governor") || p.ends_with("current_governor");
            if last_planned.is_some() {
                if effective_cur == target {
                    return;
                }
            } else if (is_choice_node && cur.contains(&format!("[{}]", target))) || cur == target {
                return;
            }
        }

        ops.push(PlannedOperation {
            subsystem,
            description: description.into(),
            path: p,
            current_value: cur,
            target_value: target,
            critical,
        });
    }

    fn pick_dynamic_governor<'a>(
        avail: &'a [String],
        requested: &'a str,
        is_powersave: bool,
    ) -> &'a str {
        // Never blindly accept raw Linux "powersave" governor upfront when dynamic/conservative
        // governors exist: raw "powersave" locks every core to min OPP (~500 MHz) permanently,
        // starving foreground UI while CPU max_freq ceiling already bounds power draw cleanly.
        if !(is_powersave && requested == "powersave") && avail.iter().any(|g| g == requested) {
            return requested;
        }
        let chain: &[&str] = if is_powersave {
            &["schedutil", "walt", "sugov_ext", "energy_step", "interactive", "conservative", "ondemand", "powersave"]
        } else {
            &["walt", "sugov_ext", "schedutil", "energy_step", "conservative", "interactive", "ondemand"]
        };
        for candidate in chain {
            if let Some(found) = avail.iter().find(|g| g.as_str() == *candidate) {
                return found.as_str();
            }
        }
        avail.first().map(|s| s.as_str()).unwrap_or(requested)
    }

    fn resolve_f2fs_cp_interval(
        entry_name: &str,
        default_target: u32,
        is_emmc_primary: bool,
        is_powersave: bool,
    ) -> u32 {
        let block_is_emmc = if entry_name.starts_with("mmcblk") {
            let base = entry_name
                .split('p')
                .next()
                .unwrap_or(entry_name);
            let sys_blk = Path::new("/sys/block").join(base);
            if sys_blk.is_dir() {
                matches!(StoragePolicy::classify(&sys_blk), crate::hardware::capability::BlockDeviceType::Emmc)
            } else {
                is_emmc_primary
            }
        } else {
            is_emmc_primary
        };

        if block_is_emmc || is_powersave {
            return default_target;
        }

        let cache_file = Path::new("/dev").join(format!("lynx_orig_f2fs_cp_{}", entry_name));
        let cp_node = Path::new("/sys/fs/f2fs").join(entry_name).join("cp_interval");
        let orig_cp = SysfsReader::read_int::<u32>(&cache_file).ok().or_else(|| {
            let live = SysfsReader::read_int::<u32>(&cp_node).ok()?;
            if live > 0 {
                let _ = fs::write(&cache_file, live.to_string());
                Some(live)
            } else {
                None
            }
        });

        match orig_cp {
            Some(orig) if orig > 0 => default_target.max(orig.min(600)),
            _ => default_target,
        }
    }

    /// Selects a valid governor from `avail_govs` tailored to the Qualcomm devfreq node role.
    /// Prevents writing `bw_hwmon` onto `*-latfloor` / `*-lat` / `*gpubw*` nodes where drivers return ENODEV/EINVAL.
    pub(crate) fn pick_devfreq_governor(
        dev_name: &str,
        avail_govs: &str,
        is_powersave: bool,
        is_boosted: bool,
    ) -> Option<&'static str> {
        let has = |g: &str| avail_govs.split_whitespace().any(|a| a == g);
        if is_boosted && has("performance") {
            return Some("performance");
        }
        let lower = dev_name.to_ascii_lowercase();
        let candidates: &[&str] = if lower.contains("latfloor") {
            &["compute", "mem_latency", "simple_ondemand"]
        } else if lower.contains("lat") {
            &["mem_latency", "compute", "simple_ondemand"]
        } else if lower.contains("gpubw") {
            &["simple_ondemand", "gpubw_mon"]
        } else if is_powersave {
            &["bw_hwmon", "mem_latency", "gpubw_mon", "simple_ondemand", "powersave"]
        } else {
            &["bw_hwmon", "mem_latency", "gpubw_mon", "simple_ondemand", "ondemand"]
        };
        candidates.iter().copied().find(|c| has(c))
    }

    /// Resolves `(governor, min_pct, max_pct, min_khz, max_khz)` for one CPU policy cleanly across all profiles.
    pub(crate) fn resolve_global_uclamp_pct(
        is_perf_or_ext: bool,
        eff_uclamp_pct: u8,
        has_top_app_cgroup: bool,
    ) -> u8 {
        if has_top_app_cgroup || !is_perf_or_ext {
            0
        } else {
            eff_uclamp_pct
        }
    }

    pub(crate) fn resolve_policy_cpu_targets<'a>(
        profile: &'a Profile,
        pol: &'a crate::hardware::capability::PolicyCapability,
        tier: &DeviceTier,
        anti_heat_enabled: bool,
        total_policies: usize,
    ) -> (&'a str, u8, u8, u64, u64) {
        let is_extreme = profile.name == "extreme";
        let is_powersave = profile.name == "powersave";
        let is_little = pol.role.contains("Little")
            || pol.role.contains("Efisiensi")
            || (total_policies > 1
                && pol.index == 0
                && !pol.role.contains("Big")
                && !pol.role.contains("Prime")
                && !pol.role.contains("Performa")
                && !pol.role.contains("Mid"));

        let (target_gov, min_pct, max_pct) = if is_extreme && profile.cpu.min_percent >= 100 {
            let picked_gov = if pol.available_governors.iter().any(|g| g == "performance") {
                "performance"
            } else {
                Self::pick_dynamic_governor(&pol.available_governors, profile.cpu.governor.as_str(), false)
            };
            (picked_gov, 100, 100)
        } else if is_extreme {
            // Cooling/battery modifier reduced min_percent below 100: step down to dynamic EAS governor,
            // and let efficiency/little cores scale coolly from low baseline instead of cooking all cores at high floor.
            let picked_gov = Self::pick_dynamic_governor(&pol.available_governors, "schedutil", false);
            let adj_min = if is_little { profile.cpu.min_percent.min(35) } else { profile.cpu.min_percent };
            (picked_gov, adj_min, profile.cpu.max_percent.min(100))
        } else {
            let picked_gov = Self::pick_dynamic_governor(
                &pol.available_governors,
                profile.cpu.governor.as_str(),
                is_powersave,
            );
            let (t_min, t_max) = if profile.name == "performance" && !anti_heat_enabled {
                (if is_little { 0 } else { profile.cpu.min_percent }, profile.cpu.max_percent)
            } else {
                tier.cpu_bounds(
                    profile.name,
                    is_little,
                    profile.cpu.min_percent,
                    profile.cpu.max_percent,
                )
            };
            (picked_gov, t_min, t_max)
        };

        let raw_min_hz = Self::snap_frequency(pol.min_freq, pol.max_freq, min_pct, &pol.available_freqs, true);
        let target_max_hz = Self::snap_frequency(pol.min_freq, pol.max_freq, max_pct, &pol.available_freqs, false);
        // Linux 'performance' governor pins target_max_hz; aligning min == max prevents
        // MediaTek Hybrid CPU DVFS (SSPM) from drifting hardware PLLs toward a looser min OPP.
        let target_min_hz = if target_gov == "performance" {
            target_max_hz
        } else {
            raw_min_hz.min(target_max_hz)
        };
        (target_gov, min_pct, max_pct, target_min_hz, target_max_hz)
    }

    /// Translates declarative profile intent into concrete sysfs planned operations across
    /// all 7 hardware subsystems based on the device's probed capabilities (Zero-Hardcode).
    pub fn translate(profile: &Profile, cap: &HardwareCapability) -> Vec<PlannedOperation> {
        let mut ops = Vec::new();
        let is_perf_or_ext = matches!(profile.name, "extreme" | "performance");
        let is_extreme = profile.name == "extreme";
        let is_powersave = profile.name == "powersave";
        let tier = DeviceTier::detect(cap);
        let vm_targets = tier.vm_profile_targets(profile.name);
        let anti_heat_enabled = ConfigStore::get("cpu.anti_heat_mode")
            .map(|s| s != "false" && s != "0")
            .unwrap_or(true);

        // ── 1. CPU Policies, Governor Sub-Tunables & PPM Sync ───────────────
        for pol in &cap.cpu.policies {
            // A & B. Dynamic Governor Resolution, Tiered Thermal Bounds & OPP Snapping
            let (target_gov, min_pct, max_pct, target_min_hz, target_max_hz) =
                Self::resolve_policy_cpu_targets(
                    profile,
                    pol,
                    &tier,
                    anti_heat_enabled,
                    cap.cpu.policies.len(),
                );

            // Respect manual CPU frequency locks (e.g. chmod 0444 or user lock) without overwriting freqs or governor
            if pol.is_locked {
                continue;
            }

            // Only pre-unclamp min_freq when actually LEAVING 'performance' governor so re-applying
            // performance/balance never writes a lower floor that could clobber or flap live clocks.
            if pol.current_governor == "performance" && target_gov != "performance" {
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} unclamp min freq for governor switch", pol.index),
                    pol.path.join("scaling_min_freq"),
                    pol.min_freq.to_string(),
                    false,
                );
            }
            if target_gov != "performance" {
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} ({}) governor", pol.index, pol.role),
                    pol.path.join("scaling_governor"),
                    target_gov,
                    false,
                );
            }

            // Order matters: raise max before raising min, or lower min before lowering max.
            // Marked non-critical so PPM/Thermal/Governor clamping never aborts the entire profile.
            if target_max_hz >= pol.current_max_freq {
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} ceiling clock ({}%)", pol.index, max_pct),
                    pol.path.join("scaling_max_freq"),
                    target_max_hz.to_string(),
                    false,
                );
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} floor clock ({}%)", pol.index, min_pct),
                    pol.path.join("scaling_min_freq"),
                    target_min_hz.to_string(),
                    false,
                );
            } else {
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} floor clock ({}%)", pol.index, min_pct),
                    pol.path.join("scaling_min_freq"),
                    target_min_hz.to_string(),
                    false,
                );
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} ceiling clock ({}%)", pol.index, max_pct),
                    pol.path.join("scaling_max_freq"),
                    target_max_hz.to_string(),
                    false,
                );
            }

            // If entering 'performance' governor, apply governor after setting frequency bounds
            if target_gov == "performance" {
                Self::push_op(
                    &mut ops,
                    "CPU",
                    format!("Policy {} ({}) governor", pol.index, pol.role),
                    pol.path.join("scaling_governor"),
                    target_gov,
                    false,
                );
            }

            // C. Governor Sub-Directory Rate Limits (schedutil / walt / sugov_ext)
            // Tier-aware Balance: Low-RAM/eMMC/single-cluster keeps instant 1ms ramp + 4ms hold;
            // UFS devices use Little 1.5/2.5ms & Big 4.5/1.5ms to filter idle wakes without slowing app launch.
            let is_little_pol = cap.cpu.policies.len() > 1
                && (pol.role.contains("Little")
                    || pol.role.contains("Efisiensi")
                    || pol.role.contains("Efficiency")
                    || (pol.index == 0
                        && !pol.role.contains("Big")
                        && !pol.role.contains("Prime")
                        && !pol.role.contains("Performa")
                        && !pol.role.contains("Mid")));
            let is_single_cluster = cap.cpu.policies.len() <= 1;
            let (up_rate, down_rate) = match profile.name {
                "extreme" => ("0", "25000"),
                "performance" => if is_little_pol { ("0", "20000") } else { ("0", "25000") },
                "powersave" => ("1000", "6000"),
                _ => tier.balance_schedutil_rates(is_little_pol, is_single_cluster),
            };

            // Skip schedutil rate-limit nodes when switching into performance/powersave
            // because kernels remove `schedutil/` sysfs once governor changes away from schedutil.
            // Conversely, when leaving `performance`/`powersave` back INTO `schedutil`/`walt`/`sugov_ext`,
            // the tunable subdirectory does not exist yet at planning time — synthesize it so the executor
            // applies rate limits right after phase 1 writes `scaling_governor`.
            if target_gov != "performance" && target_gov != "powersave" {
                let is_interactive = target_gov == "interactive" || target_gov == "ondemand";
                let go_hispeed = if is_perf_or_ext { "75" } else if is_powersave { "95" } else { "90" };
                let timer_rate = if is_perf_or_ext { "20000" } else if is_powersave { "40000" } else { "20000" };
                let mut gdirs = pol.gov_tunable_dirs.clone();
                if !is_interactive && matches!(target_gov, "schedutil" | "walt" | "sugov_ext") {
                    let synthesized = pol.path.join(target_gov);
                    if !gdirs.iter().any(|d| d == &synthesized) {
                        gdirs.push(synthesized);
                    }
                }
                for gdir in &gdirs {
                    let dir_name = gdir.file_name().and_then(|s| s.to_str()).unwrap_or("");
                    if dir_name == "interactive" {
                        if !is_interactive {
                            continue;
                        }
                        Self::push_op(&mut ops, "CPU", format!("Policy {} interactive go_hispeed_load", pol.index), gdir.join("go_hispeed_load"), go_hispeed, false);
                        Self::push_op(&mut ops, "CPU", format!("Policy {} interactive timer_rate", pol.index), gdir.join("timer_rate"), timer_rate, false);
                        Self::push_op(&mut ops, "CPU", format!("Policy {} interactive min_sample_time", pol.index), gdir.join("min_sample_time"), "40000", false);
                        continue;
                    }
                    if dir_name == "ondemand" {
                        if !is_interactive {
                            continue;
                        }
                        Self::push_op(&mut ops, "CPU", format!("Policy {} ondemand up_threshold", pol.index), gdir.join("up_threshold"), go_hispeed, false);
                        continue;
                    }
                    if gdir.exists() {
                        Self::push_op(
                            &mut ops,
                            "CPU",
                            format!("Policy {} governor up_rate_limit_us", pol.index),
                            gdir.join("up_rate_limit_us"),
                            up_rate,
                            false,
                        );
                        Self::push_op(
                            &mut ops,
                            "CPU",
                            format!("Policy {} governor down_rate_limit_us", pol.index),
                            gdir.join("down_rate_limit_us"),
                            down_rate,
                            false,
                        );
                    } else if matches!(dir_name, "schedutil" | "walt" | "sugov_ext") && dir_name == target_gov {
                        ops.push(PlannedOperation {
                            subsystem: "CPU",
                            description: format!("Policy {} governor up_rate_limit_us", pol.index),
                            path: gdir.join("up_rate_limit_us"),
                            current_value: String::new(),
                            target_value: up_rate.to_string(),
                            critical: false,
                        });
                        ops.push(PlannedOperation {
                            subsystem: "CPU",
                            description: format!("Policy {} governor down_rate_limit_us", pol.index),
                            path: gdir.join("down_rate_limit_us"),
                            current_value: String::new(),
                            target_value: down_rate.to_string(),
                            critical: false,
                        });
                    }
                }
            }

            // D. MediaTek PPM Per-Cluster Frequency Sync (raise max->min or lower min->max)
            if cap.vendor == Vendor::MediaTek {
                let push_ppm_max = |ops_vec: &mut Vec<PlannedOperation>| {
                    for ppm_max in &[
                        "/proc/ppm/policy/hard_userlimit_max_cpu_freq",
                        "/proc/ppm/policy/userlimit_max_cpu_freq",
                    ] {
                        if Path::new(ppm_max).exists() {
                            ops_vec.push(PlannedOperation {
                                subsystem: "MTK-PPM",
                                description: format!("Cluster {} PPM max limit", pol.mtk_cluster_index),
                                path: PathBuf::from(ppm_max),
                                current_value: "dynamic".to_string(),
                                target_value: format!("{} {}", pol.mtk_cluster_index, target_max_hz),
                                critical: false,
                            });
                        }
                    }
                };
                let push_ppm_min = |ops_vec: &mut Vec<PlannedOperation>| {
                    for ppm_min in &[
                        "/proc/ppm/policy/hard_userlimit_min_cpu_freq",
                        "/proc/ppm/policy/userlimit_min_cpu_freq",
                    ] {
                        if Path::new(ppm_min).exists() {
                            ops_vec.push(PlannedOperation {
                                subsystem: "MTK-PPM",
                                description: format!("Cluster {} PPM min limit", pol.mtk_cluster_index),
                                path: PathBuf::from(ppm_min),
                                current_value: "dynamic".to_string(),
                                target_value: format!("{} {}", pol.mtk_cluster_index, target_min_hz),
                                critical: false,
                            });
                        }
                    }
                };
                if target_max_hz >= pol.current_max_freq {
                    push_ppm_max(&mut ops);
                    push_ppm_min(&mut ops);
                } else {
                    push_ppm_min(&mut ops);
                    push_ppm_max(&mut ops);
                }
            }
        }

        // ── 2. Vendor & GPU OPP Acceleration ────────────────────────────────
        match cap.vendor {
            Vendor::MediaTek => {
                // MediaTek EEM (Energy Estimation Model) Undervolt: strictly opt-in via config
                // (`mtk.eem_undervolt_enabled`), defaulting to "0" so unbinned silicon never crashes.
                let eem_enabled = ConfigStore::get("mtk.eem_undervolt_enabled")
                    .map(|v| v == "true" || v == "1")
                    .unwrap_or(false);
                let eem_step = if eem_enabled {
                    match profile.name {
                        "powersave" => "-4",
                        _ => "-3",
                    }
                } else {
                    "0"
                };
                if let Ok(entries) = std::fs::read_dir("/proc/eem") {
                    let mut paths: Vec<PathBuf> = entries
                        .flatten()
                        .filter_map(|e| {
                            let name = e.file_name().to_string_lossy().to_string();
                            if name.starts_with("EEM_DET_") && !name.contains("GPU") {
                                let p = e.path().join("eem_offset");
                                if p.exists() {
                                    return Some(p);
                                }
                            }
                            None
                        })
                        .collect();
                    paths.sort();
                    for p in paths {
                        let p_str = p.to_string_lossy().to_string();
                        Self::push_op(&mut ops, "MTK-EEM", "MediaTek EEM hardware undervolt offset", p_str, eem_step, false);
                    }
                }

                // Dynamic MediaTek GPU OPP & GED Translation
                if !cap.gpu.opp_table.is_empty() {
                    let lowest_opp = cap.gpu.lowest_opp().unwrap();
                    let highest_opp = cap.gpu.highest_opp().unwrap();
                    let peak_mhz = highest_opp.freq_mhz;
                    let target_95_pct = (peak_mhz * 95) / 100;

                    // Dynamic >= 95% OPP floor for Performance profile (bans hardcoding, respects OC):
                    let opp_95 = cap.gpu.opp_table
                        .iter()
                        .filter(|e| e.freq_mhz >= target_95_pct && e.freq_mhz <= peak_mhz)
                        .min_by_key(|e| e.freq_mhz)
                        .unwrap_or(highest_opp);

                    // For Balanced mode: Calculate a proportional, adaptive boost floor (~50% of available OPP range).
                    // This is strictly universal across any MediaTek chipset (Helio P35, Helio G96, Dimensity 1200, 9000):
                    // When idle, GPU downclocks all the way to lowest_opp to conserve battery.
                    // When UI touch or rendering activity occurs, GED boosts to target_boost_opp (50% OPP),
                    // guaranteeing fast frame rasterization under vsync deadlines on ANY display Hz (60, 90, 120, 144Hz)
                    // without pinning high clock or causing battery drain.
                    let gpu_mid_opp = {
                        let floor_pct = tier.gpu_high_floor_percent();
                        let target_mhz = (peak_mhz * floor_pct) / 100;
                        cap.gpu
                            .opp_table
                            .iter()
                            .filter(|o| o.freq_mhz <= target_mhz.max(lowest_opp.freq_mhz))
                            .max_by_key(|o| o.freq_mhz)
                            .or_else(|| cap.gpu.opp_table.get(cap.gpu.opp_table.len() / 2))
                            .unwrap_or(lowest_opp)
                    };

                    let (target_min_opp, target_boost_opp, target_max_opp) = match profile.name {
                        "extreme" => (highest_opp, highest_opp, highest_opp),
                        "performance" => (gpu_mid_opp, opp_95, highest_opp),
                        "powersave" => {
                            let cap_idx = cap.gpu.opp_table.len() / 3;
                            let ceil_opp = cap.gpu.opp_table.get(cap_idx).unwrap_or(highest_opp);
                            (lowest_opp, lowest_opp, ceil_opp)
                        }
                        _ => (lowest_opp, lowest_opp, highest_opp),
                    };

                    Self::push_op(
                        &mut ops,
                        "GPU",
                        format!("MediaTek GED bottom floor ({} MHz)", target_min_opp.freq_mhz),
                        "/sys/module/ged/parameters/gpu_bottom_freq",
                        target_min_opp.freq_khz.to_string(),
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        format!("MediaTek GED boost floor ({} MHz)", target_boost_opp.freq_mhz),
                        "/sys/module/ged/parameters/gpu_cust_boost_freq",
                        target_boost_opp.freq_khz.to_string(),
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        format!("MediaTek GED upbound ceiling ({} MHz)", target_max_opp.freq_mhz),
                        "/sys/module/ged/parameters/gpu_cust_upbound_freq",
                        target_max_opp.freq_khz.to_string(),
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        format!("MediaTek GED HAL boost OPP index ({})", target_boost_opp.index),
                        "/sys/kernel/ged/hal/custom_boost_gpu_freq",
                        target_boost_opp.index.to_string(),
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        format!("MediaTek GED HAL upbound OPP index ({})", target_max_opp.index),
                        "/sys/kernel/ged/hal/custom_upbound_gpu_freq",
                        target_max_opp.index.to_string(),
                        false,
                    );

                    // Fixed OPP frequency lock for Extreme mode or user manual lock!
                    // In Performance/Balance/Powersave without user lock, keep OPP fixed at "0" (dynamic DVFS enabled)
                    // so the GPU scales down during idle to preserve battery and keep device cool!
                    let is_gpu_locked = ConfigStore::get("gpu.is_locked")
                        .map(|v| v == "true" || v == "1")
                        .unwrap_or(false);
                    let locked_freq = ConfigStore::get("gpu.locked_freq_mhz")
                        .and_then(|s| s.parse::<u64>().ok())
                        .unwrap_or(0);
                    let resolved_locked_khz = if is_gpu_locked && locked_freq > 0 {
                        cap.gpu
                            .opp_table
                            .iter()
                            .min_by_key(|e| (e.freq_mhz as i64 - locked_freq as i64).abs())
                            .map(|e| e.freq_khz)
                            .unwrap_or(locked_freq * 1000)
                    } else {
                        target_max_opp.freq_khz
                    };

                    Self::push_op(
                        &mut ops,
                        "GPU",
                        "MediaTek Kernel OC Ceiling Unlock/Release",
                        MtkHardware::LYNX_GPU_MAX_KHZ,
                        if is_extreme || (is_gpu_locked && locked_freq > 0) {
                            resolved_locked_khz.to_string()
                        } else {
                            target_max_opp.freq_khz.to_string()
                        },
                        false,
                    );

                    let opp_nodes = MtkHardware::gpufreq_opp_freq_nodes();
                    for opp_node in opp_nodes {
                        let mtk_opp_val = if is_gpu_locked && locked_freq > 0 {
                            Some(resolved_locked_khz.to_string())
                        } else if is_extreme {
                            Some(target_max_opp.freq_khz.to_string())
                        } else {
                            let already_disabled = std::fs::read_to_string(opp_node)
                                .map(|s| s.to_ascii_lowercase().contains("disabled"))
                                .unwrap_or(false);
                            if already_disabled {
                                None
                            } else {
                                Some("0".to_string())
                            }
                        };
                        if let Some(opp_val) = mtk_opp_val {
                            Self::push_op(
                                &mut ops,
                                "GPU",
                                "MediaTek GPUFreq Fixed OPP Lock/Release",
                                opp_node,
                                opp_val,
                                false,
                            );
                        }
                    }
                }

                // Frame Pacing & Smart Boost: Active in Balanced, Performance, and Extreme to eliminate scroll/video jitter
                let frame_pacer_flag = if is_powersave { "0" } else { "1" };
                for (node, desc) in &[
                    (MtkHardware::FPSGO_ENABLE, "MediaTek FPSGO frame pacer"),
                    (MtkHardware::FPSGO_BOOST_TA, "FPSGO top-app boost"),
                    ("/sys/module/ged/parameters/ged_smart_boost", "GED smart boost"),
                    ("/sys/module/ged/parameters/boost_gpu_enable", "GED boost GPU enable"),
                    ("/sys/module/ged/parameters/enable_gpu_boost", "GED GPU boost"),
                ] {
                    Self::push_op(&mut ops, "MTK-GPU", *desc, *node, frame_pacer_flag, false);
                }

                // Heavy 3D Gaming Game Mode Toggles: Active in Performance & Extreme
                let ged_game_flag = if is_perf_or_ext { "1" } else { "0" };
                for (node, desc) in &[
                    (MtkHardware::GED_GX_GAME_MODE, "GED GX game mode"),
                    (MtkHardware::GED_GX_BOOST_ON, "GED GX boost"),
                    (MtkHardware::GED_GX_FORCE_CPU_BOOST, "GED GX force CPU boost"),
                    (MtkHardware::FPSGO_ULTRA_RESCUE, "FPSGO emergency ultra rescue"),
                ] {
                    Self::push_op(&mut ops, "MTK-GPU", *desc, *node, ged_game_flag, false);
                }

                // MediaTek 3D Fence Monitoring Bypass: 1 in Extreme / Performance to eliminate frame pacing queue serialization overhead
                let ged_fence_bypass = if is_perf_or_ext { "1" } else { "0" };
                Self::push_op(&mut ops, "MTK-GPU", "GED monitor 3D fence bypass", MtkHardware::GED_MONITOR_3D_FENCE_DISABLE, ged_fence_bypass, false);

                // MediaTek GED GPU Boost Amplitude (0=native dynamic, 2=perf, 3=extreme)
                let boost_amp = if is_extreme { "3" } else if is_perf_or_ext { "2" } else { "0" };
                Self::push_op(&mut ops, "MTK-GPU", "GED boost amplitude", MtkHardware::GED_BOOST_AMP, boost_amp, false);

                // MediaTek GED GPU Boost Level (100 for extreme, 50 for perf, 10 for balance, 0 for powersave)
                let boost_lvl = if is_extreme { "100" } else if is_perf_or_ext { "50" } else if is_powersave { "0" } else { "10" };
                Self::push_op(&mut ops, "MTK-GPU", "GED GPU boost level", "/sys/kernel/ged/hal/gpu_boost_level", boost_lvl, false);

                // MediaTek GED DVFS Loading Mode: 1 (load-based scaling) in Balanced, Perf & Extreme so GPU scales instantly with UI load
                let loading_mode = if is_powersave { "0" } else { "1" };
                Self::push_op(&mut ops, "MTK-GPU", "GED DVFS loading mode", MtkHardware::GED_HAL_DVFS, loading_mode, false);

                // MediaTek GED DVFS Step & Margin (frugal 25% headroom in Balance prevents idle 600MHz inflation)
                let dvfs_step = if is_extreme { "10" } else if is_perf_or_ext { "8" } else if is_powersave { "4" } else { "5" };
                let dvfs_margin = if is_extreme { "100" } else if is_perf_or_ext { "75" } else if is_powersave { "15" } else { "25" };
                Self::push_op(&mut ops, "MTK-GPU", "GED DVFS step", "/sys/kernel/ged/hal/loading_base_dvfs_step", dvfs_step, false);
                Self::push_op(&mut ops, "MTK-GPU", "GED DVFS margin", "/sys/kernel/ged/hal/dvfs_margin_value", dvfs_margin, false);

                let active_hz = crate::subsystems::DisplayController::active_refresh_hz();
                let target_t_cpu = crate::subsystems::DisplayController::ged_target_cpu_remained_ns(active_hz, is_perf_or_ext);
                Self::push_op(
                    &mut ops,
                    "MTK-GPU",
                    format!("GED CPU-remained frame budget ({}Hz)", active_hz),
                    "/sys/module/ged/parameters/target_t_cpu_remained",
                    target_t_cpu.to_string(),
                    false,
                );

                // MediaTek CoreLink Interconnect (CCI) & Power Mode
                let power_mode = if is_perf_or_ext { "3" } else if is_powersave { "1" } else { "0" };
                let cci_mode = if is_perf_or_ext { "1" } else { "0" };
                Self::push_op(&mut ops, "MTK-CCI", "MediaTek CPU frequency power mode", MtkHardware::CPUFREQ_POWER_MODE, power_mode, false);
                Self::push_op(&mut ops, "MTK-CCI", "MediaTek CCI interconnect mode", MtkHardware::CPUFREQ_CCI_MODE, cci_mode, false);

                // MediaTek CM_MGR SSPM DDR/Vcore Gate:
                // Disable SSPM idle DDR pinning (4266MHz/800mV -> 1534MHz/700mV at idle, HW EMI/QoS still bursts on demand)
                // in Balance/Powersave, while keeping SSPM proactive DDR boosting ENABLED in Performance & Extreme!
                if Path::new(MtkHardware::CM_MGR_DBG).exists() {
                    let sspm_cmd = if is_perf_or_ext {
                        "cm_mgr_sspm_enable 1"
                    } else {
                        "cm_mgr_sspm_enable 0"
                    };
                    ops.push(PlannedOperation {
                        subsystem: "MTK-DVFSRC",
                        description: "MediaTek CM_MGR SSPM DDR boost gate".to_string(),
                        path: PathBuf::from(MtkHardware::CM_MGR_DBG),
                        current_value: "dynamic".to_string(),
                        target_value: sspm_cmd.to_string(),
                        critical: false,
                    });
                }

                // MediaTek PPM Policies resolved dynamically from /proc/ppm/policy_status
                // (never hardcode indices since SoC kernels reorder PPM_POLICY_* entries).
                if let Some(sys_boost_id) = MtkHardware::resolve_ppm_policy_id("PPM_POLICY_SYS_BOOST") {
                    let flag = if is_powersave { "0" } else { "1" };
                    Self::push_op(
                        &mut ops,
                        "MTK-PPM",
                        "MediaTek PPM System Boost Policy",
                        MtkHardware::PPM_POLICY_STATUS,
                        format!("{} {}", sys_boost_id, flag),
                        false,
                    );
                }
                if let Some(pwr_thro_id) = MtkHardware::resolve_ppm_policy_id("PPM_POLICY_PWR_THRO") {
                    let (desc, flag) = if is_extreme {
                        ("MediaTek PPM Power Throttling Disable", "0")
                    } else {
                        ("MediaTek PPM Power Throttling Restore", "1")
                    };
                    Self::push_op(
                        &mut ops,
                        "MTK-PPM",
                        desc,
                        MtkHardware::PPM_POLICY_STATUS,
                        format!("{} {}", pwr_thro_id, flag),
                        false,
                    );
                }

                // MediaTek FPSGO / Game Hook Cleanup on Balance & Powersave (zero leak if game_off wasn't run)
                if !is_perf_or_ext {
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO switch idleprefer restore", "/sys/kernel/fpsgo/fbt/switch_idleprefer", "1", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO down throttle restore", "/sys/kernel/fpsgo/fbt/enable_switch_down_throttle", "1", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO boost affinity release", MtkHardware::FBT_CPU_BOOST_AFFINITY, "0", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO rescue second release", MtkHardware::FBT_CPU_RESCUE_SECOND, "0", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO gcc release", MtkHardware::FBT_CPU_GCC_ENABLE, "0", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO gpu block boost release", "/sys/kernel/fpsgo/common/gpu_block_boost", "0 0 -1", false);
                    Self::push_op(&mut ops, "MTK-FPSGO", "FPSGO force_onoff release", "/sys/kernel/fpsgo/common/force_onoff", "0", false);
                }

                // MediaTek Perfmgr EAS Boosting (note: kernel check_uclamp_value clamps strictly 0..=100!)
                // Keep CGROUP_ROOT (`perfserv_uclamp_min`) conservative so efficiency/idle cores scale coolly,
                // while directing high uclamp floor specifically to CGROUP_TA (`perfserv_ta_uclamp_min`).
                let unthrottled_extreme = is_extreme && profile.cpu.min_percent >= 100;
                let (ta_boost, fg_boost, root_uclamp_pct, ta_uclamp_pct, big_task_rot) = if unthrottled_extreme {
                    ("100", "50", "40", "100", "1")
                } else if is_extreme && profile.cpu.min_percent >= 80 {
                    ("65", "30", "0", "65", "1")
                } else if is_extreme {
                    ("30", "15", "0", "35", "1")
                } else if is_perf_or_ext {
                    ("60", "25", "0", "55", "1")
                } else if is_powersave {
                    ("0", "0", "0", "0", "0")
                } else {
                    // Balanced: zero static idle floor; touch-boost & big_task_rotation handle heavy bursts instantly
                    ("0", "0", "0", "0", "1")
                };
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek Perfmgr top-app boost", MtkHardware::PERFMGR_TA_BOOST, ta_boost, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek Perfmgr foreground boost", MtkHardware::PERFMGR_FG_BOOST, fg_boost, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek Perfmgr global root uclamp min", MtkHardware::PERFMGR_UCLAMP_MIN, root_uclamp_pct, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek Perfmgr top-app uclamp min", MtkHardware::PERFMGR_TA_UCLAMP_MIN, ta_uclamp_pct, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek Perfmgr big task rotation", MtkHardware::PERFMGR_BIG_TASK_ROTATION, big_task_rot, false);

                // MediaTek Perfmgr EAS Task Migration Cost & Throttle Bounds (Anti-Jank & Frame Pacing)
                // Note: kernel `perfserv_schedplus_{up,down}_throttle` takes NANOSECONDS (`update_schedplus_down_throttle_ns`)!
                // Passing 40000 ns previously truncated Performance/Extreme down_rate_limit_us to 40 us.
                let (mtk_mig_cost, up_throttle, down_throttle, sync_flag) = if is_extreme {
                    ("200000", "0", "20000000", "1")
                } else if is_perf_or_ext {
                    ("200000", "0", "15000000", "1")
                } else {
                    ("50000", "-1", "-1", "0")
                };
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek EAS task migration cost", MtkHardware::PERFMGR_MIGRATE_COST, mtk_mig_cost, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek EAS schedplus up throttle", MtkHardware::PERFMGR_SCHEDPLUS_UP_THROTTLE, up_throttle, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek EAS schedplus down throttle", MtkHardware::PERFMGR_SCHEDPLUS_DOWN_THROTTLE, down_throttle, false);
                Self::push_op(&mut ops, "MTK-EAS", "MediaTek EAS schedplus sync flag", MtkHardware::PERFMGR_SCHEDPLUS_SYNC_FLAG, sync_flag, false);
            }
            Vendor::Qualcomm => {
                // ── A. Qualcomm CPU Boost Driver ────────────────────────────
                let target_input_boost_ms = match profile.name {
                    "extreme" => "120",
                    "performance" => "80",
                    "powersave" => "0",
                    _ => "80",
                };
                let target_sched_boost_input = if is_powersave { "0" } else { "1" };

                Self::push_op(
                    &mut ops,
                    "Qualcomm",
                    "Qualcomm CPU input boost duration",
                    QcomHardware::CPU_BOOST_INPUT_MS,
                    target_input_boost_ms,
                    false,
                );
                Self::push_op(
                    &mut ops,
                    "Qualcomm",
                    "Qualcomm sched boost on input",
                    QcomHardware::CPU_BOOST_SCHED_BOOST_ON_INPUT,
                    target_sched_boost_input,
                    false,
                );

                // ── B. Qualcomm WALT Scheduler (Safe Migration Ordering, Legacy + GKI /proc/sys/walt) ─
                let sched_boost_val = if is_extreme || (profile.name == "performance" && !tier.is_low_end_ram) {
                    "1"
                } else {
                    "0"
                };
                for boost_node in [QcomHardware::SCHED_BOOST, "/proc/sys/walt/sched_boost"] {
                    if Path::new(boost_node).exists() {
                        Self::push_op(
                            &mut ops,
                            "Qualcomm",
                            "Qualcomm WALT task placement sched_boost",
                            boost_node,
                            sched_boost_val,
                            false,
                        );
                    }
                }

                let (qcom_up, qcom_down) = match profile.name {
                    "extreme" => ("50 70", "35 55"),
                    "performance" => {
                        if tier.is_low_end_ram {
                            ("65 80", "45 65")
                        } else {
                            ("60 75", "45 60")
                        }
                    }
                    "powersave" => ("90 95", "75 85"),
                    _ => ("80 90", "65 75"), // Balanced: pack light daily work on efficiency cores, burst >80% to Big cores
                };
                // Some Qualcomm 2-cluster kernels expect 1 integer for sched_upmigrate instead of "up1 up2"
                let up_node = if Path::new(QcomHardware::SCHED_UPMIGRATE).exists() {
                    QcomHardware::SCHED_UPMIGRATE
                } else {
                    "/proc/sys/walt/sched_upmigrate"
                };
                let down_node = if Path::new(QcomHardware::SCHED_DOWNMIGRATE).exists() {
                    QcomHardware::SCHED_DOWNMIGRATE
                } else {
                    "/proc/sys/walt/sched_downmigrate"
                };
                let single_token = SysfsReader::read_trimmed(up_node)
                    .map(|s| s.split_whitespace().count() == 1)
                    .unwrap_or(false);
                let eff_up = if single_token { qcom_up.split_whitespace().next().unwrap_or(qcom_up) } else { qcom_up };
                let eff_down = if single_token { qcom_down.split_whitespace().next().unwrap_or(qcom_down) } else { qcom_down };

                // Critical Linux WALT rule: downmigrate must strictly be <= upmigrate.
                // When lowering thresholds (performance/extreme), lower downmigrate FIRST!
                // When raising thresholds (powersave/balance), raise upmigrate FIRST!
                if Path::new(up_node).exists() && Path::new(down_node).exists() {
                    if is_perf_or_ext {
                        Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT task downmigrate threshold", down_node, eff_down, false);
                        Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT task upmigrate threshold", up_node, eff_up, false);
                    } else {
                        Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT task upmigrate threshold", up_node, eff_up, false);
                        Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT task downmigrate threshold", down_node, eff_down, false);
                    }
                }

                let min_task_util = match profile.name {
                    "extreme" => "0",
                    "performance" => "10",
                    "powersave" => "25",
                    _ => "15",
                };
                Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT min task util for boost", QcomHardware::SCHED_MIN_TASK_UTIL_FOR_BOOST, min_task_util, false);
                Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT rotate big tasks", QcomHardware::SCHED_WALT_ROTATE_BIG_TASKS, "1", false);

                let little_max_freq = cap
                    .cpu
                    .policies
                    .iter()
                    .map(|p| p.max_freq)
                    .min()
                    .unwrap_or(1_800_000);
                let coloc_fmin = if is_perf_or_ext {
                    ((little_max_freq * 55) / 100).max(800_000).to_string()
                } else if is_powersave {
                    "0".to_string()
                } else {
                    ((little_max_freq * 40) / 100).max(600_000).to_string()
                };
                Self::push_op(&mut ops, "Qualcomm", "Qualcomm little cluster colocation fmin", QcomHardware::SCHED_LITTLE_CLUSTER_COLOC_FMIN_KHZ, coloc_fmin, false);

                let cstate_aware = if is_extreme { "0" } else { "1" };
                Self::push_op(&mut ops, "Qualcomm", "Qualcomm WALT C-state power awareness", QcomHardware::SCHED_CSTATE_AWARE, cstate_aware, false);

                // ── C. Dynamic Cluster-Aware Core Control (Tri/Quad/Dual Clusters: cpu3/cpu4/cpu6/cpu7) ─
                let total_pols = cap.cpu.policies.len();
                let mut pushed_core_ctl = false;
                for (pol_idx, pol) in cap.cpu.policies.iter().enumerate() {
                    let is_little = pol.role.contains("Little")
                        || pol.role.contains("Efisiensi")
                        || (total_pols > 1
                            && pol_idx == 0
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
                    let core_count = cpu_ids.len().max(1);
                    let cctl_dir = format!("/sys/devices/system/cpu/cpu{}/core_ctl", first_cpu);
                    if !Path::new(&cctl_dir).is_dir() {
                        continue;
                    }
                    pushed_core_ctl = true;
                    let is_prime = pol.role.contains("Prime") || (total_pols >= 3 && pol_idx + 1 == total_pols) || core_count == 1;
                    let (min_cpus, up_pct, down_pct) = match profile.name {
                        "extreme" => (core_count, 40, 20),
                        "performance" => (if is_prime { 1 } else { (core_count * 2 + 2) / 3 }.min(core_count), 50, 30),
                        "powersave" => (0, 80, 40),
                        _ => (if is_prime { 1 } else { 1 }.min(core_count), 60, 30),
                    };
                    let up_str = vec![up_pct.to_string(); core_count].join(" ");
                    let down_str = vec![down_pct.to_string(); core_count].join(" ");
                    Self::push_op(&mut ops, "Qualcomm", format!("Dynamic core_ctl {} min_cpus", pol.role), format!("{}/min_cpus", cctl_dir), min_cpus.to_string(), false);
                    Self::push_op(&mut ops, "Qualcomm", format!("Dynamic core_ctl {} busy_up_thres", pol.role), format!("{}/busy_up_thres", cctl_dir), up_str, false);
                    Self::push_op(&mut ops, "Qualcomm", format!("Dynamic core_ctl {} busy_down_thres", pol.role), format!("{}/busy_down_thres", cctl_dir), down_str, false);
                }
                if !pushed_core_ctl {
                    // Legacy fallback if policy discovery couldn't match cpu*/core_ctl:
                    // probe real cluster core counts via max_cpus / busy_up_thres token count.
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
                        let (min_c, up_p, dn_p) = match profile.name {
                            "extreme" => (n_cores, 40, 20),
                            "performance" => ((n_cores.min(2)).max(1), 50, 30),
                            "powersave" => (0, 80, 40),
                            _ => (1, 60, 30),
                        };
                        Self::push_op(&mut ops, "Qualcomm", "Legacy core_ctl min_cpus", format!("{}/min_cpus", dir), min_c.to_string(), false);
                        Self::push_op(&mut ops, "Qualcomm", "Legacy core_ctl busy_up_thres", format!("{}/busy_up_thres", dir), vec![up_p.to_string(); n_cores].join(" "), false);
                        Self::push_op(&mut ops, "Qualcomm", "Legacy core_ctl busy_down_thres", format!("{}/busy_down_thres", dir), vec![dn_p.to_string(); n_cores].join(" "), false);
                    }
                }

                // ── D. Dynamic Qualcomm GPU Bandwidth & Memlat/LLCC DDR Scaling ──────────
                // Scans /sys/class/devfreq cleanly across SD660/7s/8Gen1-Elite layouts; never leaves DDR pinned in Balance!
                let mut bus_dirs: Vec<PathBuf> = Vec::new();
                if let Ok(entries) = std::fs::read_dir("/sys/class/devfreq") {
                    for entry in entries.flatten() {
                        let name = entry.file_name().to_string_lossy().to_lowercase();
                        if name.contains("gpubw") || name.contains("llcc-ddr-bw") || name.contains("ddr-bw") || name.contains("memlat") || name.contains("latfloor") {
                            bus_dirs.push(entry.path());
                        }
                    }
                }
                if let Ok(entries) = std::fs::read_dir("/sys/devices/system/cpu/bus_dcvs") {
                    for entry in entries.flatten() {
                        let d = entry.path();
                        let d_name = entry.file_name().to_string_lossy().to_ascii_lowercase();
                        let is_ddr_domain = d_name.contains("ddr")
                            || d_name.contains("llcc")
                            || d_name.contains("memlat")
                            || d_name.contains("latfloor")
                            || d_name.contains("gpubw")
                            || d_name.contains("bwmon");
                        if !is_ddr_domain {
                            continue;
                        }
                        if d.join("governor").exists() && !bus_dirs.contains(&d) {
                            bus_dirs.push(d);
                        } else if d.is_dir() {
                            // Support 2-level nested bus_dcvs layouts on Snapdragon 8 Gen 1-Elite
                            // scoped strictly to DDR/LLCC/memlat domains (skip non-DDR compute/power nodes).
                            if let Ok(sub_entries) = std::fs::read_dir(&d) {
                                for sub in sub_entries.flatten() {
                                    let sub_name = sub.file_name().to_string_lossy().to_ascii_lowercase();
                                    let is_non_ddr = sub_name.contains("cdsp")
                                        || sub_name.contains("npu")
                                        || sub_name.contains("adsp")
                                        || sub_name.contains("venus")
                                        || sub_name.contains("cam")
                                        || sub_name.contains("disp")
                                        || sub_name.contains("mdss")
                                        || sub_name.contains("power")
                                        || sub_name.contains("l3");
                                    let sd = sub.path();
                                    if !is_non_ddr && sd.join("governor").exists() && !bus_dirs.contains(&sd) {
                                        bus_dirs.push(sd);
                                    }
                                }
                            }
                        }
                    }
                }
                for fallback in [QcomHardware::QCOM_GPUBW_DIR, QcomHardware::QCOM_LLCC_DDR_BW] {
                    let p = PathBuf::from(fallback);
                    if p.is_dir() && !bus_dirs.contains(&p) {
                        bus_dirs.push(p);
                    }
                }
                let mut seen_bus_canon: std::collections::HashSet<PathBuf> = std::collections::HashSet::new();
                for bdir in bus_dirs {
                    let canon = std::fs::canonicalize(&bdir).unwrap_or_else(|_| bdir.clone());
                    if !seen_bus_canon.insert(canon) {
                        continue;
                    }
                    let gov_path = bdir.join("governor");
                    if !gov_path.exists() {
                        continue;
                    }
                    let dev_name = bdir.file_name().and_then(|s| s.to_str()).unwrap_or("");
                    let avail_list = SysfsReader::read_trimmed(bdir.join("available_governors")).unwrap_or_default();
                    let is_boosted = is_extreme || (profile.name == "performance" && !tier.is_low_end_ram && !tier.is_emmc_primary);
                    if let Some(picked) = Self::pick_devfreq_governor(dev_name, &avail_list, is_powersave, is_boosted) {
                        let desc = if picked == "performance" {
                            "Qualcomm bus/DDR performance governor"
                        } else {
                            "Qualcomm bus/DDR dynamic governor restore"
                        };
                        Self::push_op(&mut ops, "MEMLAT", desc, gov_path, picked, false);
                    }
                }

                // ── E. Qualcomm Adreno KGSL GPU Acceleration ────────────────
                if cap.gpu.driver == GpuDriver::QcomKgsl {
                    let is_gpu_locked = ConfigStore::get("gpu.is_locked")
                        .map(|v| v == "true" || v == "1")
                        .unwrap_or(false);
                    let locked_freq = ConfigStore::get("gpu.locked_freq_mhz")
                        .and_then(|s| s.parse::<u64>().ok())
                        .unwrap_or(0);

                    let max_idx = cap.gpu.num_pwrlevels.saturating_sub(1);
                    let target_throttling = if is_extreme || (profile.name == "performance" && !tier.is_low_end_ram) {
                        "0"
                    } else {
                        "1"
                    };
                    // Power level 0 allows full hardware peak clock (e.g. 647 MHz on Adreno 512, 670 MHz on Adreno 650).
                    // Clamping to "1" artificially blocks level 0 and restricts the GPU to 588 MHz or below!
                    let target_thermal_pwr = "0";
                    let target_idle_timer = match profile.name {
                        "extreme" => "250",
                        "performance" => if tier.is_low_end_ram { "90" } else { "120" },
                        "powersave" => "40",
                        _ => "80",
                    };
                    let target_adrenoboost = match profile.name {
                        "extreme" => "3",
                        "performance" => "2",
                        "powersave" => "0",
                        _ => "1", // Balance: Touch boost active so UI scrolling ramps GPU clock instantaneously
                    };

                    if is_gpu_locked && locked_freq > 0 {
                        // User manual hardware clamp: preserve locked frequency across profile switches!
                        let mut freqs_desc = cap.gpu.available_freqs_mhz.clone();
                        freqs_desc.sort_unstable_by(|a, b| b.cmp(a));
                        freqs_desc.dedup();
                        let pwr_idx = freqs_desc.iter().position(|&f| f <= locked_freq).unwrap_or(0);

                        Self::push_op(&mut ops, "GPU", "Adreno KGSL relax floor for lock", QcomHardware::KGSL_MIN_PWRLEVEL, max_idx.to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL lock ceiling", QcomHardware::KGSL_MAX_PWRLEVEL, pwr_idx.to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL lock floor", QcomHardware::KGSL_MIN_PWRLEVEL, pwr_idx.to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL lock default", QcomHardware::KGSL_DEFAULT_PWRLEVEL, pwr_idx.to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno devfreq lock min", QcomHardware::KGSL_DEVFREQ_MIN, (locked_freq * 1_000_000).to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno devfreq lock max", QcomHardware::KGSL_DEVFREQ_MAX, (locked_freq * 1_000_000).to_string(), false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL pulse pwrscale", QcomHardware::KGSL_PWRSCALE, "1", false);
                    } else {
                        // In Qualcomm Adreno KGSL driver architecture:
                        // OPP Index 0 = Highest Clock (Peak Performance, e.g. 750 MHz)
                        // OPP Index max_idx = Lowest Clock (Idle / Power Saving, e.g. 160 MHz)
                        // max_pwrlevel = MAXIMUM PERFORMANCE CEILING (lower numerical index)
                        // min_pwrlevel = MINIMUM PERFORMANCE FLOOR (higher numerical index)
                        // Kernel invariant: min_pwrlevel >= max_pwrlevel
                        let target_ceiling_pwr = match profile.gpu.mode {
                            GpuMode::Maximum => 0,
                            GpuMode::High => 0,
                            GpuMode::PowerEfficient => (max_idx * 2 / 3).max(1),
                            GpuMode::Balanced => 0, // Full dynamic headroom (Level 0 = peak clock)
                        };
                        let (target_floor_pwr, target_floor_mhz) = match profile.gpu.mode {
                            GpuMode::Maximum => {
                                let peak_mhz = cap.gpu.available_freqs_mhz.iter().copied().max().unwrap_or(cap.gpu.max_freq_mhz);
                                (0, peak_mhz)
                            }
                            GpuMode::High => {
                                // Fluid GPU floor scaled by device tier: avoids baking 14nm/low-end silicon at 95% peak while keeping instant boost headroom
                                let mut freqs_desc = cap.gpu.available_freqs_mhz.clone();
                                freqs_desc.sort_unstable_by(|a, b| b.cmp(a));
                                freqs_desc.dedup();
                                let peak_mhz = freqs_desc.first().copied().unwrap_or(cap.gpu.max_freq_mhz);
                                let floor_pct = tier.gpu_high_floor_percent();
                                let target_mhz = (peak_mhz * floor_pct) / 100;
                                let idx = freqs_desc.iter().rposition(|&f| f >= target_mhz).unwrap_or(max_idx / 2);
                                let resolved_mhz = freqs_desc.get(idx).copied().unwrap_or(0);
                                (idx, resolved_mhz)
                            }
                            GpuMode::Balanced | GpuMode::PowerEfficient => (max_idx, 0), // Downclock fully to idle floor
                        };
                        let target_default_pwr = match profile.gpu.mode {
                            GpuMode::Maximum => 0,
                            GpuMode::High => if tier.is_low_end_ram { (max_idx * 2 / 3).max(0) } else { (max_idx / 2).max(0) },
                            GpuMode::PowerEfficient => max_idx,
                            GpuMode::Balanced => (max_idx * 2 / 3).max(0),
                        };

                        // Step 1: Relax min_pwrlevel to max_idx first so min_pwrlevel >= max_pwrlevel is NEVER violated
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno KGSL relax floor (min_pwrlevel)",
                            QcomHardware::KGSL_MIN_PWRLEVEL,
                            max_idx.to_string(),
                            false,
                        );
                        // Step 2: Set ceiling bound (max_pwrlevel)
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno KGSL ceiling bound (max_pwrlevel)",
                            QcomHardware::KGSL_MAX_PWRLEVEL,
                            target_ceiling_pwr.to_string(),
                            false,
                        );
                        // Step 3: Set actual floor bound (min_pwrlevel)
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno KGSL floor bound (min_pwrlevel)",
                            QcomHardware::KGSL_MIN_PWRLEVEL,
                            target_floor_pwr.to_string(),
                            false,
                        );
                        // Step 4: Set default resume pwrlevel
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno KGSL default wake pwrlevel",
                            QcomHardware::KGSL_DEFAULT_PWRLEVEL,
                            target_default_pwr.to_string(),
                            false,
                        );
                        // Step 5: Pulse pwrscale to immediately trigger driver OPP update
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno KGSL pulse pwrscale",
                            QcomHardware::KGSL_PWRSCALE,
                            "1",
                            false,
                        );

                        // Ensure Devfreq & KGSL frequency bounds match the resolved profile floor
                        let devfreq_min_val = if is_extreme {
                            (cap.gpu.available_freqs_mhz.iter().copied().max().unwrap_or(0) * 1_000_000).to_string()
                        } else if matches!(profile.gpu.mode, GpuMode::High) && target_floor_mhz > 0 {
                            (target_floor_mhz * 1_000_000).to_string()
                        } else {
                            let min_mhz = cap.gpu.available_freqs_mhz.iter().copied().min().unwrap_or(0);
                            (min_mhz * 1_000_000).to_string()
                        };
                        Self::push_op(
                            &mut ops,
                            "GPU",
                            "Adreno devfreq relax min_freq",
                            QcomHardware::KGSL_DEVFREQ_MIN,
                            devfreq_min_val,
                            false,
                        );
                        if let Some(&highest_mhz) = cap.gpu.available_freqs_mhz.last() {
                            Self::push_op(
                                &mut ops,
                                "GPU",
                                "Adreno devfreq restore max_freq",
                                QcomHardware::KGSL_DEVFREQ_MAX,
                                (highest_mhz as u64 * 1_000_000).to_string(),
                                false,
                            );
                            Self::push_op(
                                &mut ops,
                                "GPU",
                                "Adreno KGSL restore max_clock_mhz",
                                QcomHardware::KGSL_MAX_CLOCK_MHZ,
                                highest_mhz.to_string(),
                                false,
                            );
                            Self::push_op(
                                &mut ops,
                                "GPU",
                                "Adreno KGSL restore max_gpuclk",
                                QcomHardware::KGSL_MAX_GPUCLK,
                                (highest_mhz as u64 * 1_000_000).to_string(),
                                false,
                            );
                        }
                    }
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        "Adreno KGSL thermal throttling",
                        QcomHardware::KGSL_THROTTLING,
                        target_throttling,
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        "Adreno KGSL thermal power level clamp",
                        QcomHardware::KGSL_THERMAL_PWRLEVEL,
                        target_thermal_pwr,
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        "Adreno KGSL idle clock downscale timer",
                        QcomHardware::KGSL_IDLE_TIMER,
                        target_idle_timer,
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "GPU",
                        "Adreno devfreq boost level",
                        QcomHardware::KGSL_ADRENOBOOST,
                        target_adrenoboost,
                        false,
                    );

                    // Extreme hardware rails, deep silicon uncollapse & zero-latency PMQoS
                    if is_extreme {
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL bus split disable", QcomHardware::KGSL_BUS_SPLIT, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force bus always on", QcomHardware::KGSL_FORCE_BUS_ON, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force clk always on", QcomHardware::KGSL_FORCE_CLK_ON, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force power rail on", QcomHardware::KGSL_FORCE_RAIL_ON, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL active latency PMQoS", QcomHardware::KGSL_PMQOS_ACTIVE_LATENCY, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL disable SPTP PC", QcomHardware::KGSL_SPTP_PC, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL skip context save restore", QcomHardware::KGSL_SKIPSAVERESTORE, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL realtime worker wake nice", QcomHardware::KGSL_WAKE_NICE, "-20", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL enable LLC slice", QcomHardware::KGSL_GPU_LLC_SLICE, "1", false);
                    } else if is_perf_or_ext {
                        // High Performance: Keep SPTP power collapse and dynamic rails active so 14nm GPUs stay cool
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL bus split restore", QcomHardware::KGSL_BUS_SPLIT, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force bus auto restore", QcomHardware::KGSL_FORCE_BUS_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force clk auto restore", QcomHardware::KGSL_FORCE_CLK_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force power rail auto restore", QcomHardware::KGSL_FORCE_RAIL_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL performance active latency PMQoS", QcomHardware::KGSL_PMQOS_ACTIVE_LATENCY, "50", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore SPTP PC", QcomHardware::KGSL_SPTP_PC, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore save restore", QcomHardware::KGSL_SKIPSAVERESTORE, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL performance wake nice", QcomHardware::KGSL_WAKE_NICE, "-10", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL enable LLC slice", QcomHardware::KGSL_GPU_LLC_SLICE, "1", false);
                    } else if !is_perf_or_ext {
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL bus split restore", QcomHardware::KGSL_BUS_SPLIT, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force bus auto restore", QcomHardware::KGSL_FORCE_BUS_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force clk auto restore", QcomHardware::KGSL_FORCE_CLK_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL force power rail auto restore", QcomHardware::KGSL_FORCE_RAIL_ON, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore active latency PMQoS", QcomHardware::KGSL_PMQOS_ACTIVE_LATENCY, "100", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore SPTP PC", QcomHardware::KGSL_SPTP_PC, "1", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore save restore", QcomHardware::KGSL_SKIPSAVERESTORE, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL restore wake nice", QcomHardware::KGSL_WAKE_NICE, "0", false);
                        Self::push_op(&mut ops, "GPU", "Adreno KGSL disable pinned LLC slice", QcomHardware::KGSL_GPU_LLC_SLICE, "0", false);
                    }
                }
            }
            Vendor::Generic => {}
        }

        // Universal ARM Mali Kbase Memory Pool & Scheduler Tuning (MediaTek / Exynos / Tensor)
        let mali_dirs = MtkHardware::mali_sysfs_paths();
        if !mali_dirs.is_empty() {
            let (mem_4k, lp_2m, dvfs_period, power_policy) =
                crate::subsystems::GpuController::compute_mali_pool_targets(cap.memory.total_ram_mb, profile.name);
            let ctx_sched = if is_perf_or_ext { "0" } else { "1" };
            for mdir in &mali_dirs {
                let simp_dir = mdir.join("mempool");
                if simp_dir.is_dir() {
                    Self::push_op(&mut ops, "GPU", "Mali mempool 4K max_size", simp_dir.join("max_size"), mem_4k.to_string(), false);
                    Self::push_op(&mut ops, "GPU", "Mali mempool 2MB lp_max_size", simp_dir.join("lp_max_size"), lp_2m.to_string(), false);
                }
                let max_attr = mdir.join("mem_pool_max_size");
                if max_attr.exists() {
                    let payload = crate::subsystems::GpuController::mali_pool_attr_payload(&max_attr, mem_4k);
                    Self::push_op(&mut ops, "GPU", "Mali 4K pool max_size", max_attr, payload, false);
                }
                let lp_attr = mdir.join("lp_mem_pool_max_size");
                if lp_attr.exists() {
                    let payload = crate::subsystems::GpuController::mali_pool_attr_payload(&lp_attr, lp_2m);
                    Self::push_op(&mut ops, "GPU", "Mali 2MB huge-page pool max_size", lp_attr, payload, false);
                }
                Self::push_op(&mut ops, "GPU", "Mali DVFS polling period", mdir.join("dvfs_period"), dvfs_period, false);
                Self::push_op(&mut ops, "GPU", "Mali power policy", mdir.join("power_policy"), power_policy, false);
                Self::push_op(&mut ops, "GPU", "Mali context priority mode", mdir.join("js_ctx_scheduling_mode"), ctx_sched, false);
            }
        }

        // Generic Devfreq GPU Fallback (Exynos / Google Tensor / Unisoc / Mali-Devfreq)
        if cap.gpu.driver == GpuDriver::GenericDevfreq {
            if let (Some(ref devpath), Some(&min_mhz), Some(&max_mhz)) = (
                &cap.gpu.devfreq_path,
                cap.gpu.available_freqs_mhz.first(),
                cap.gpu.available_freqs_mhz.last(),
            ) {
                let unit_mult: u64 = SysfsReader::read_trimmed(devpath.join("available_frequencies"))
                    .ok()
                    .map(|raw| {
                        if raw.split_whitespace().any(|t| t.parse::<u64>().unwrap_or(0) > 10_000_000) {
                            1_000_000
                        } else if raw.split_whitespace().any(|t| t.parse::<u64>().unwrap_or(0) > 10_000) {
                            1_000
                        } else {
                            1
                        }
                    })
                    .unwrap_or(1_000_000);

                let target_min_mhz = match profile.name {
                    "extreme" => max_mhz,
                    "performance" => {
                        let mid = cap.gpu.available_freqs_mhz.len() / 2;
                        cap.gpu.available_freqs_mhz.get(mid).copied().unwrap_or(min_mhz)
                    }
                    _ => min_mhz,
                };
                let target_max_mhz = if is_powersave {
                    let cap_idx = (cap.gpu.available_freqs_mhz.len() * 2 / 3).max(1).min(cap.gpu.available_freqs_mhz.len().saturating_sub(1));
                    cap.gpu.available_freqs_mhz.get(cap_idx).copied().unwrap_or(max_mhz)
                } else {
                    max_mhz
                };
                Self::push_op(
                    &mut ops,
                    "GPU",
                    "Devfreq GPU min_freq",
                    devpath.join("min_freq"),
                    (target_min_mhz * unit_mult).to_string(),
                    false,
                );
                Self::push_op(
                    &mut ops,
                    "GPU",
                    "Devfreq GPU max_freq",
                    devpath.join("max_freq"),
                    (target_max_mhz * unit_mult).to_string(),
                    false,
                );
                let gov_path = devpath.join("governor");
                if gov_path.exists() {
                    let avail = SysfsReader::read_trimmed(devpath.join("available_governors")).unwrap_or_default();
                    let candidates: &[&str] = if is_extreme {
                        &["performance", "simple_ondemand", "ondemand"]
                    } else if is_powersave {
                        &["powersave", "simple_ondemand", "ondemand", "conservative"]
                    } else {
                        &["simple_ondemand", "ondemand", "interactive", "powersave"]
                    };
                    if let Some(gov) = candidates.iter().copied().find(|c| avail.split_whitespace().any(|a| a == *c)) {
                        Self::push_op(&mut ops, "GPU", "Devfreq GPU governor", gov_path, gov, false);
                    }
                }
            }
        }

        // ── 3. Scheduler, EAS & UClamp Translation ──────────────────────────
        let eff_uclamp_pct = if profile.name == "performance" {
            tier.performance_uclamp_min_percent(profile.scheduler.uclamp_min_percent)
        } else if matches!(profile.name, "balance" | "balanced") {
            crate::subsystems::SchedulerGuardian::configured_balance_uclamp_min_pct() as u8
        } else {
            profile.scheduler.uclamp_min_percent
        };
        let global_pct = Self::resolve_global_uclamp_pct(
            is_perf_or_ext,
            eff_uclamp_pct,
            cap.scheduler.top_app_uclamp_min.is_some(),
        );
        if let Some(ref uclamp_min) = cap.scheduler.uclamp_min_node {
            // Only elevate global kernel sched_util_clamp_min when no top-app cgroup node exists;
            // when top-app cgroup uclamp is available, keep global at "0" so kworkers, GMS, timers,
            // and background threads never steal Big-Core headroom from top-app.
            let target_uclamp_val = ((global_pct as u32 * 1024) / 100).to_string();
            Self::push_op(
                &mut ops,
                "Scheduler",
                format!("EAS global sched_util_clamp_min ({}%)", global_pct),
                uclamp_min.clone(),
                target_uclamp_val,
                false,
            );
        }

        if let Some(ref top_uclamp) = cap.scheduler.top_app_uclamp_min {
            let cur_raw = SysfsReader::read_trimmed(top_uclamp).ok();
            let max_raw = top_uclamp
                .parent()
                .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
            let scaled = crate::subsystems::cluster::format_uclamp_min_for_node(
                eff_uclamp_pct as u32,
                cur_raw.as_deref(),
                max_raw.as_deref(),
                cap.scheduler.uclamp_max_scale,
            );
            Self::push_op(
                &mut ops,
                "Scheduler",
                format!("Top-App cpuset uclamp.min ({}%)", eff_uclamp_pct),
                top_uclamp.clone(),
                scaled,
                false,
            );
        }

        // Performance & Extreme: 6ms CFS period / 1.0ms min_gran / 0.75ms wakeup_gran for crisp 120Hz frame
        // preemption paired with 0.5ms migration cost (measured 3x interleaved: -60% P99 wakeup latency vs 0.2ms, avoids 1.2ms+ stalls).
        let (sched_lat, sched_min_gran, sched_wakeup_gran, mig_cost, timer_mig, child_runs_first, cstate_aware) = if is_extreme {
            ("6000000", "1000000", "750000", "500000", "0", "1", "0")
        } else if is_perf_or_ext {
            ("6000000", "1000000", "750000", "500000", "1", "0", "1")
        } else if is_powersave {
            ("12000000", "3000000", "2000000", "500000", "1", "0", "1")
        } else {
            // Balanced: 10ms period, 3ms min gran, 2ms wakeup, 500us migration, timer migration & cstate aware active
            ("10000000", "3000000", "2000000", "500000", "1", "0", "1")
        };
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_latency_ns",
            "/proc/sys/kernel/sched_latency_ns",
            sched_lat,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_min_granularity_ns",
            "/proc/sys/kernel/sched_min_granularity_ns",
            sched_min_gran,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_wakeup_granularity_ns",
            "/proc/sys/kernel/sched_wakeup_granularity_ns",
            sched_wakeup_gran,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_migration_cost_ns",
            "/proc/sys/kernel/sched_migration_cost_ns",
            mig_cost,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel timer_migration",
            "/proc/sys/kernel/timer_migration",
            timer_mig,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_child_runs_first",
            "/proc/sys/kernel/sched_child_runs_first",
            child_runs_first,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Kernel sched_cstate_aware",
            "/proc/sys/kernel/sched_cstate_aware",
            cstate_aware,
            false,
        );
        Self::push_op(
            &mut ops,
            "Scheduler",
            "Disable scheduler statistics overhead",
            "/proc/sys/kernel/sched_schedstats",
            "0",
            false,
        );

        // ── 4. Memory, VM & MGLRU (Proportional to Physical RAM) ────────────
        let mglru_user_opt_out = !crate::subsystems::MemoryController::is_mglru_enabled_by_user();
        if cap.memory.mglru_supported && !mglru_user_opt_out {
            Self::push_op(
                &mut ops,
                "Memory",
                "Linux Multi-Gen LRU (MGLRU)",
                "/sys/kernel/mm/lru_gen/enabled",
                "7",
                false,
            );
        }

        // Unified Hardware-Tiered VM parameters (eMMC + <=4.5GB ZRAM Shield vs UFS High-End)
        let eff_swappiness = crate::subsystems::MemoryController::resolve_effective_swappiness(vm_targets.swappiness);
        let (direct_swap, memcg_swap) = crate::subsystems::MemoryController::derived_swappiness_targets(eff_swappiness);
        Self::push_op(&mut ops, "Memory", "VM swappiness (hardware-tiered)", "/proc/sys/vm/swappiness", eff_swappiness.to_string(), false);
        Self::push_op(&mut ops, "Memory", "VM direct_swappiness (OPLUS/MGLRU direct reclaim clamp)", "/proc/sys/vm/direct_swappiness", direct_swap.to_string(), false);
        for memcg_path in &[
            "/dev/memcg/apps/memory.swappiness",
            "/dev/memcg/memory.swappiness",
            "/sys/fs/cgroup/memory/apps/memory.swappiness",
            "/sys/fs/cgroup/memory/memory.swappiness",
        ] {
            if Path::new(memcg_path).exists() {
                Self::push_op(&mut ops, "Memory", "Memcg swappiness alignment", *memcg_path, memcg_swap.to_string(), false);
            }
        }
        let extfrag_target = if is_perf_or_ext && !tier.is_low_end_ram && !tier.is_emmc_primary {
            "350"
        } else {
            "750"
        };
        Self::push_op(&mut ops, "Memory", "VM extfrag_threshold (keep contiguous order-4+ pools in gaming)", "/proc/sys/vm/extfrag_threshold", extfrag_target, false);
        Self::push_op(&mut ops, "Memory", "VM compact_unevictable_allowed (skip mlocked GPU pages)", "/proc/sys/vm/compact_unevictable_allowed", "0", false);
        if cap.memory.mglru_supported && !mglru_user_opt_out && Path::new("/sys/kernel/mm/lru_gen/min_ttl_ms").exists() {
            let ttl_ms = if is_perf_or_ext {
                "500"
            } else {
                crate::subsystems::MemoryController::mglru_min_ttl_ms_for_tier(
                    eff_swappiness,
                    tier.is_low_end_ram,
                )
            };
            Self::push_op(&mut ops, "Memory", "MGLRU min_ttl_ms working-set shield", "/sys/kernel/mm/lru_gen/min_ttl_ms", ttl_ms, false);
        }
        Self::push_op(&mut ops, "Memory", "VM vfs_cache_pressure (media-aware)", "/proc/sys/vm/vfs_cache_pressure", vm_targets.vfs_cache_pressure.to_string(), false);

        let dirty_bg = vm_targets.dirty_background_ratio.to_string();
        let dirty_fg = vm_targets.dirty_ratio.to_string();
        Self::push_op(&mut ops, "Memory", "VM dirty_background_ratio (smooth writeback)", "/proc/sys/vm/dirty_background_ratio", &dirty_bg, false);
        Self::push_op(&mut ops, "Memory", "VM dirty_ratio ceiling", "/proc/sys/vm/dirty_ratio", &dirty_fg, false);
        Self::push_op(&mut ops, "Memory", "Kernel page_writeback dirty_background_ratio sync", "/sys/module/page_writeback/parameters/dirty_background_ratio", &dirty_bg, false);
        Self::push_op(&mut ops, "Memory", "Kernel page_writeback vm_dirty_ratio sync", "/sys/module/page_writeback/parameters/vm_dirty_ratio", &dirty_fg, false);
        Self::push_op(&mut ops, "Memory", "VM dirty_writeback_centisecs (smooth flush cadence)", "/proc/sys/vm/dirty_writeback_centisecs", vm_targets.dirty_writeback_cs.to_string(), false);
        Self::push_op(&mut ops, "Memory", "VM dirty_expire_centisecs", "/proc/sys/vm/dirty_expire_centisecs", vm_targets.dirty_expire_cs.to_string(), false);
        if let Some((bg_bytes, fg_bytes)) = tier.dirty_bytes_caps(profile.name) {
            Self::push_op(&mut ops, "Memory", "VM eMMC dirty_background_bytes cap", "/proc/sys/vm/dirty_background_bytes", bg_bytes.to_string(), false);
            Self::push_op(&mut ops, "Memory", "VM eMMC dirty_bytes cap", "/proc/sys/vm/dirty_bytes", fg_bytes.to_string(), false);
        }
        let eff_min_free_kb = DeviceTier::compute_min_free_kbytes_for_storage(cap.memory.total_ram_mb, tier.is_emmc_primary);
        Self::push_op(&mut ops, "Memory", "VM min_free_kbytes baseline", "/proc/sys/vm/min_free_kbytes", eff_min_free_kb.to_string(), false);
        Self::push_op(&mut ops, "Memory", "VM watermark_scale_factor (anti-allocstall buffer)", "/proc/sys/vm/watermark_scale_factor", vm_targets.watermark_scale_factor.to_string(), false);
        Self::push_op(&mut ops, "Memory", "VM extra_free_kbytes buffer", "/proc/sys/vm/extra_free_kbytes", vm_targets.extra_free_kbytes.to_string(), false);

        // Universal ZRAM Latency Eliminator (page-cluster = 0 & block RA = 0 cut swap fault waste)
        Self::push_op(&mut ops, "Memory", "ZRAM single-page read latency fix (page-cluster 0)", "/proc/sys/vm/page-cluster", "0", false);
        for zram_ra in &[
            "/sys/block/zram0/queue/read_ahead_kb",
            "/sys/class/block/zram0/bdi/read_ahead_kb",
        ] {
            if Path::new(zram_ra).exists() {
                Self::push_op(&mut ops, "Memory", "ZRAM zero block read-ahead", *zram_ra, "0", false);
            }
        }

        // Keep KSM disabled on Android (ksmd continuous scanning burns battery & CPU on weak A53/A73 cores).
        Self::push_op(&mut ops, "Memory", "KSM background memory scanning control", "/sys/kernel/mm/ksm/run", "0", false);

        // ── 5. EAS Schedtune, CFS CPU Shares & Media-Aware Storage Policy ───

        // A. EAS Schedtune (/dev/stune) for 4.9 / 4.14 / 4.19 Kernels (e.g., SDM660)
        let (s_boost, s_min, fg_boost) = tier.stune_targets(profile.name);
        let stune_top = Path::new("/dev/stune/top-app");
        if stune_top.is_dir() {
            let (s_idle, s_high_cap) = match profile.name {
                "extreme" => ("1", "1"),
                "performance" => ("1", if tier.is_low_end_ram { "0" } else { "1" }),
                "powersave" => ("0", "0"),
                _ => ("1", "0"),
            };
            Self::push_op(&mut ops, "Scheduler", "Schedtune top-app boost", stune_top.join("schedtune.boost"), s_boost, false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune top-app util min", stune_top.join("schedtune.util.min"), s_min, false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune top-app prefer_idle", stune_top.join("schedtune.prefer_idle"), s_idle, false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune top-app prefer_high_cap", stune_top.join("schedtune.prefer_high_cap"), s_high_cap, false);
        }

        let stune_fg = Path::new("/dev/stune/foreground");
        if stune_fg.is_dir() {
            // Keep foreground prefer_idle enabled in balance as well so SystemUI/SurfaceFlinger stay responsive on EAS kernels.
            let fg_idle = if is_powersave { "0" } else { "1" };
            Self::push_op(&mut ops, "Scheduler", "Schedtune foreground boost", stune_fg.join("schedtune.boost"), fg_boost, false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune foreground prefer_idle", stune_fg.join("schedtune.prefer_idle"), fg_idle, false);
        }

        let stune_bg = Path::new("/dev/stune/background");
        if stune_bg.is_dir() {
            Self::push_op(&mut ops, "Scheduler", "Schedtune background boost clamp", stune_bg.join("schedtune.boost"), "0", false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune background prefer_idle clamp", stune_bg.join("schedtune.prefer_idle"), "0", false);
            Self::push_op(&mut ops, "Scheduler", "Schedtune background prefer_high_cap clamp", stune_bg.join("schedtune.prefer_high_cap"), "0", false);
        }

        // B. CFS CPU Controller Shares (v1) & Weights (pure cgroup v2) + Background UClamp Caps
        // Always keep `top-app` & `foreground` uncapped (`max`) so multitasking & app launches stay instant,
        // while limiting background daemons proportionally to hardware tier in Balance/Powersave.
        let top_shares = if is_perf_or_ext { "4096" } else if is_powersave { "1024" } else { "2048" };
        let fg_shares = if is_perf_or_ext { "2048" } else if is_powersave { "1024" } else { "1536" };
        let bg_shares = if is_perf_or_ext { "64" } else { "128" };
        let top_weight = if is_perf_or_ext { "400" } else if is_powersave { "100" } else { "200" };
        let fg_weight = if is_perf_or_ext { "200" } else if is_powersave { "100" } else { "150" };
        let bg_weight = if is_perf_or_ext { "10" } else { "15" };
        for base_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
            let root = Path::new(base_dir);
            if root.is_dir() {
                Self::push_op(&mut ops, "Scheduler", "CFS top-app cpu.shares priority", root.join("top-app/cpu.shares"), top_shares, false);
                Self::push_op(&mut ops, "Scheduler", "CFS foreground cpu.shares priority", root.join("foreground/cpu.shares"), fg_shares, false);
                Self::push_op(&mut ops, "Scheduler", "CFS system cpu.shares priority", root.join("system/cpu.shares"), "1024", false);
                Self::push_op(&mut ops, "Scheduler", "CFS system-background cpu.shares clamp", root.join("system-background/cpu.shares"), "256", false);
                Self::push_op(&mut ops, "Scheduler", "CFS background cpu.shares clamp", root.join("background/cpu.shares"), bg_shares, false);
                Self::push_op(&mut ops, "Scheduler", "CFS dex2oat cpu.shares clamp", root.join("dex2oat/cpu.shares"), "128", false);
                // Pure cgroup v2 cpu.weight (1..=10000, default 100)
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 top-app cpu.weight priority", root.join("top-app/cpu.weight"), top_weight, false);
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 foreground cpu.weight priority", root.join("foreground/cpu.weight"), fg_weight, false);
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 system cpu.weight priority", root.join("system/cpu.weight"), "100", false);
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 system-background cpu.weight clamp", root.join("system-background/cpu.weight"), "25", false);
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 background cpu.weight clamp", root.join("background/cpu.weight"), bg_weight, false);
                Self::push_op(&mut ops, "Scheduler", "cgroup v2 dex2oat cpu.weight clamp", root.join("dex2oat/cpu.weight"), "15", false);
            }
        }
        if Path::new("/dev/cpuctl").is_dir() || Path::new("/sys/fs/cgroup/top-app").is_dir() {

            for fg_group in ["top-app", "foreground"] {
                for base_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
                    let p = Path::new(base_dir).join(fg_group).join("cpu.uclamp.max");
                    if p.exists() {
                        Self::push_op(&mut ops, "Scheduler", format!("Uncap {} cpu.uclamp.max", fg_group), p, "max", false);
                    }
                }
            }

            if let Some((bg_pct, sysbg_pct)) = tier.background_uclamp_max_pct(profile.name) {
                let top_max_ref = SysfsReader::read_trimmed("/dev/cpuctl/top-app/cpu.uclamp.max")
                    .or_else(|_| SysfsReader::read_trimmed("/sys/fs/cgroup/top-app/cpu.uclamp.max"))
                    .ok();
                for (grp, pct) in [("background", bg_pct), ("system-background", sysbg_pct)] {
                    for base_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
                        let p = Path::new(base_dir).join(grp).join("cpu.uclamp.max");
                        if p.exists() {
                            let cur_raw = SysfsReader::read_trimmed(&p).ok();
                            let val = crate::subsystems::cluster::format_uclamp_min_for_node(
                                pct,
                                cur_raw.as_deref(),
                                top_max_ref.as_deref(),
                                cap.scheduler.uclamp_max_scale,
                            );
                            Self::push_op(
                                &mut ops,
                                "Scheduler",
                                format!("Tiered {} cpu.uclamp.max ({}%)", grp, pct),
                                p,
                                val,
                                false,
                            );
                        }
                    }
                }
            } else if !Path::new("/dev/lynx_active_game").exists() {
                for grp in ["background", "system-background"] {
                    for base_dir in ["/dev/cpuctl", "/sys/fs/cgroup"] {
                        let p = Path::new(base_dir).join(grp).join("cpu.uclamp.max");
                        if p.exists() {
                            Self::push_op(&mut ops, "Scheduler", format!("Restore {} cpu.uclamp.max", grp), p, "max", false);
                        }
                    }
                }
            }
        }

        // C. Universal Tri-Tier Block Queue & Storage Engine (Module 15 / AGENTS.md)
        // Protect MountX-managed disks unless explicit override is unlocked.
        let mountx = crate::subsystems::IoController::detect_mountx();
        for dev in &cap.storage.devices {
            if !dev.queue_path.is_dir()
                || mountx.is_disk_protected(&dev.name)
                || dev.name.contains("boot")
                || dev.name.contains("rpmb")
            {
                continue;
            }
            let block = match dev.queue_path.parent() {
                Some(b) => b,
                None => continue,
            };
            // Safety: Skip read-only block devices (e.g., EROFS system partition)
            if SysfsReader::read_trimmed(block.join("ro")).ok().as_deref() == Some("1") {
                continue;
            }

            if let Some(params) = StoragePolicy::profile_targets(dev, profile.name) {
                let q_dir = &dev.queue_path;
                let target_ra = params.read_ahead_kb.to_string();
                Self::push_op(
                    &mut ops,
                    "Storage",
                    format!("Block {} ({}): {}KB read-ahead", dev.name, dev.device_type.as_str(), target_ra),
                    q_dir.join("read_ahead_kb"),
                    target_ra,
                    false,
                );

                // Dynamic Adaptive Scheduler Selection using effective physical media type (incl. dm-* slaves):
                // On Linux >= 5.4 BFQ is well-optimized when present; below 5.4 prefer mq-deadline first on eMMC
                let kernel_ge_54 = SysfsReader::read_trimmed("/proc/sys/kernel/osrelease")
                    .ok()
                    .and_then(|r| {
                        let mut parts = r.split('.');
                        let maj = parts.next()?.parse::<u32>().ok()?;
                        let min = parts.next()?.parse::<u32>().ok()?;
                        Some(maj > 5 || (maj == 5 && min >= 4))
                    })
                    .unwrap_or(false);
                let effective_type = StoragePolicy::effective_device_type(dev);
                let candidate_schedulers: &[&str] = match effective_type {
                    crate::hardware::capability::BlockDeviceType::Emmc => {
                        if kernel_ge_54 {
                            &["bfq", "mq-deadline", "deadline", "kyber", "cfq", "none"]
                        } else {
                            &["mq-deadline", "deadline", "bfq", "kyber", "cfq", "none"]
                        }
                    }
                    crate::hardware::capability::BlockDeviceType::Ufs
                    | crate::hardware::capability::BlockDeviceType::Nvme => {
                        &["ssg", "none", "mq-deadline", "deadline", "kyber", "bfq"]
                    }
                    crate::hardware::capability::BlockDeviceType::Sd => {
                        &["mq-deadline", "deadline", "kyber", "bfq", "none"]
                    }
                    _ => &["mq-deadline", "deadline", "kyber", "none"],
                };

                let chosen_sched = candidate_schedulers
                    .iter()
                    .find(|&&cand| dev.available_schedulers.iter().any(|s| s == cand))
                    .copied()
                    .unwrap_or("");

                if !chosen_sched.is_empty() && dev.current_scheduler != chosen_sched {
                    Self::push_op(
                        &mut ops,
                        "Storage",
                        format!("Block {} ({}): {} scheduler", dev.name, effective_type.as_str(), chosen_sched),
                        q_dir.join("scheduler"),
                        chosen_sched,
                        false,
                    );
                }

                Self::push_op(
                    &mut ops,
                    "Storage",
                    format!("Block {} ({}): rq_affinity", dev.name, effective_type.as_str()),
                    q_dir.join("rq_affinity"),
                    params.rq_affinity.to_string(),
                    false,
                );
                Self::push_op(
                    &mut ops,
                    "Storage",
                    format!("Block {} ({}): disable add_random entropy", dev.name, effective_type.as_str()),
                    q_dir.join("add_random"),
                    "0",
                    false,
                );

                if !dev.name.starts_with("dm-") {
                    if let Some(nr) = params.nr_requests {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): nr_requests queue depth", dev.name, effective_type.as_str()),
                            q_dir.join("nr_requests"),
                            nr.to_string(),
                            false,
                        );
                    }
                }

                let iostats_val = if is_perf_or_ext { "0" } else { "1" };
                Self::push_op(
                    &mut ops,
                    "Storage",
                    format!("Block {} ({}): iostats telemetry", dev.name, effective_type.as_str()),
                    q_dir.join("iostats"),
                    iostats_val,
                    false,
                );

                // Push iosched/* tunables without gating on pre-switch exists() when scheduler changes in the same apply
                let deadline_active = chosen_sched.contains("deadline");
                let bfq_active = chosen_sched == "bfq";
                if deadline_active || q_dir.join("iosched/read_expire").exists() {
                    if let Some(exp) = params.read_expire_ms {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): iosched read_expire", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/read_expire"),
                            exp.to_string(),
                            false,
                        );
                    }
                    if let Some(starv) = params.writes_starved {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): iosched writes_starved", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/writes_starved"),
                            starv.to_string(),
                            false,
                        );
                    }
                    if let Some(wexp) = params.write_expire_ms {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): iosched write_expire", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/write_expire"),
                            wexp.to_string(),
                            false,
                        );
                    }
                    if let Some(batch) = params.fifo_batch {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): iosched fifo_batch", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/fifo_batch"),
                            batch.to_string(),
                            false,
                        );
                    }
                }

                // BFQ scheduler tunables
                if bfq_active || q_dir.join("iosched/slice_idle").exists() {
                    if let Some(slice_idle) = params.bfq_slice_idle_us {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): bfq slice_idle", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/slice_idle"),
                            slice_idle.to_string(),
                            false,
                        );
                    }
                    if let Some(low_lat) = params.bfq_low_latency {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): bfq low_latency", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/low_latency"),
                            low_lat.to_string(),
                            false,
                        );
                    }
                    if let Some(to_sync) = params.bfq_timeout_sync_ms {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): bfq timeout_sync", dev.name, dev.device_type.as_str()),
                            q_dir.join("iosched/timeout_sync"),
                            to_sync.to_string(),
                            false,
                        );
                    }
                }

                if chosen_sched == "ssg" {
                    Self::push_op(
                        &mut ops,
                        "Storage",
                        format!("Block {} ({}): ssg max_write_ratio 35%", dev.name, effective_type.as_str()),
                        q_dir.join("iosched/max_write_ratio"),
                        "35",
                        false,
                    );
                    Self::push_op(
                        &mut ops,
                        "Storage",
                        format!("Block {} ({}): ssg boost_sync_read", dev.name, effective_type.as_str()),
                        q_dir.join("iosched/boost_sync_read"),
                        "1",
                        false,
                    );
                }

                if effective_type == crate::hardware::capability::BlockDeviceType::Ufs {
                    Self::push_op(
                        &mut ops,
                        "Storage",
                        format!("Block {} (UFS): nomerges=0 for peak 4K/Seq", dev.name),
                        q_dir.join("nomerges"),
                        "0",
                        false,
                    );
                }

                // Write-back throttling (WBT) latency target (skip nodes exposing empty/disabled value)
                if let Some(wbt) = params.wbt_lat_usec {
                    let p = q_dir.join("wbt_lat_usec");
                    let wbt_supported = p.exists()
                        && SysfsReader::read_trimmed(&p)
                            .map(|s| !s.is_empty())
                            .unwrap_or(false);
                    if wbt_supported {
                        Self::push_op(
                            &mut ops,
                            "Storage",
                            format!("Block {} ({}): wbt_lat_usec", dev.name, dev.device_type.as_str()),
                            p,
                            wbt.to_string(),
                            false,
                        );
                    }
                }

                // Cap eMMC 5.1 half-duplex DMA burst size to keep 4K foreground I/O latency low
                if !dev.name.starts_with("dm-") {
                    if let Some(max_sec) = params.max_sectors_kb {
                        let hw_max = SysfsReader::read_int::<u32>(q_dir.join("max_hw_sectors_kb"))
                            .unwrap_or(max_sec)
                            .max(64);
                        let target_sec = max_sec.min(hw_max);
                        let ms_path = q_dir.join("max_sectors_kb");
                        if ms_path.exists() {
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("Block {} ({}): max_sectors_kb clamp", dev.name, effective_type.as_str()),
                                ms_path,
                                target_sec.to_string(),
                                false,
                            );
                        }
                    }
                }
            }
        }

        // C2. Block Cgroup Foreground vs Background Weight (10:1 I/O Prioritization)
        for blk_root in ["/dev/blkio", "/sys/fs/cgroup/blkio"] {
            let root = Path::new(blk_root);
            if !root.is_dir() {
                continue;
            }
            for fg_leaf in [
                root.join("blkio.weight"),
                root.join("blkio.bfq.weight"),
                root.join("foreground/blkio.weight"),
                root.join("foreground/blkio.bfq.weight"),
                root.join("top-app/blkio.weight"),
                root.join("top-app/blkio.bfq.weight"),
            ] {
                if fg_leaf.exists() {
                    Self::push_op(&mut ops, "Storage", "Block cgroup foreground weight (1000)", fg_leaf, "1000", false);
                }
            }
            for bg_leaf in [
                root.join("background/blkio.weight"),
                root.join("background/blkio.bfq.weight"),
            ] {
                if bg_leaf.exists() {
                    Self::push_op(&mut ops, "Storage", "Block cgroup background weight clamp (100)", bg_leaf, "100", false);
                }
            }
        }
        // Pure cgroup v2 io.weight / io.bfq.weight prioritization
        let cg2_root = Path::new("/sys/fs/cgroup");
        if cg2_root.is_dir() {
            for (rel, weight_num) in [
                ("foreground/io.weight", "1000"),
                ("top-app/io.weight", "1000"),
                ("background/io.weight", "100"),
                ("foreground/io.bfq.weight", "1000"),
                ("top-app/io.bfq.weight", "1000"),
                ("background/io.bfq.weight", "100"),
            ] {
                let leaf = cg2_root.join(rel);
                if leaf.exists() {
                    let cur = SysfsReader::read_trimmed(&leaf).unwrap_or_default();
                    let payload = if cur.starts_with("default") {
                        format!("default {}", weight_num)
                    } else {
                        weight_num.to_string()
                    };
                    Self::push_op(&mut ops, "Storage", "cgroup v2 io weight", leaf, payload, false);
                }
            }
        }

        // D. F2FS Dynamic In-Place Updates (IPU) & Checkpoint Interval (Module 15)
        let f2fs_dir = Path::new("/sys/fs/f2fs");
        if f2fs_dir.is_dir() {
            let ipu_target = if is_perf_or_ext { "3" } else { "2" };
            let daily_discard = if tier.is_emmc_primary { "64" } else { "16" };
            if let Ok(entries) = fs::read_dir(f2fs_dir) {
                for entry in entries.flatten() {
                    let p = entry.path();
                    if p.is_dir() {
                        let entry_name = entry.file_name().to_string_lossy().to_string();
                        if entry_name == "features" {
                            continue;
                        }
                        let is_ext_sd = entry_name.starts_with("mmcblk0");
                        let ipu_node = p.join("ipu_policy");
                        if ipu_node.exists() {
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("F2FS {} in-place updates (anti-gc stutter)", entry_name),
                                ipu_node,
                                if is_ext_sd { "0" } else { ipu_target },
                                false,
                            );
                        }
                        let cp_node = p.join("cp_interval");
                        if cp_node.exists() {
                            let eff_cp = Self::resolve_f2fs_cp_interval(
                                &entry_name,
                                vm_targets.f2fs_cp_interval_secs,
                                tier.is_emmc_primary,
                                is_powersave,
                            );
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("F2FS {} checkpoint interval", entry_name),
                                cp_node,
                                eff_cp.to_string(),
                                false,
                            );
                        }
                        let discard_gran_node = p.join("discard_granularity");
                        if discard_gran_node.exists() {
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("F2FS {} discard granularity", entry_name),
                                discard_gran_node,
                                if is_perf_or_ext { "512" } else { daily_discard },
                                false,
                            );
                        }
                        let ram_thresh_node = p.join("ram_thresh");
                        if ram_thresh_node.exists() {
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("F2FS {} NAT/SIT RAM cache budget", entry_name),
                                ram_thresh_node,
                                if is_powersave { "4" } else { "10" },
                                false,
                            );
                        }
                        let readdir_ra_node = p.join("readdir_ra");
                        if readdir_ra_node.exists() {
                            Self::push_op(
                                &mut ops,
                                "Storage",
                                format!("F2FS {} directory scan readahead", entry_name),
                                readdir_ra_node,
                                "1",
                                false,
                            );
                        }
                    }
                }
            }
        }

        // Dynamic Fsync (Dyn_Fsync) & safe fsync_enabled retention + UFS clock gating
        let dyn_fsync = if is_perf_or_ext { "0" } else { "1" };
        Self::push_op(&mut ops, "Storage", "Dynamic Fsync storage barrier suspend", "/sys/kernel/dyn_fsync/Dyn_fsync_active", dyn_fsync, false);
        Self::push_op(&mut ops, "Storage", "Keep filesystem fsync enabled for integrity", "/sys/class/misc/fsynccontrol/fsync_enabled", "1", false);
        // UFS Controller Link Power Management (UFS-only; never executes on eMMC)
        let mut ufs_dirs: Vec<PathBuf> = Vec::new();
        let bootdev = Path::new("/sys/devices/platform/bootdevice");
        if bootdev.join("clkgate_enable").exists() || bootdev.join("auto_hibern8").exists() {
            ufs_dirs.push(bootdev.to_path_buf());
        }
        for scan_root in ["/sys/devices/platform/soc", "/sys/devices/platform"] {
            if let Ok(entries) = std::fs::read_dir(scan_root) {
                for entry in entries.flatten() {
                    let name = entry.file_name().to_string_lossy().to_lowercase();
                    if name.ends_with(".ufshc") {
                        let p = entry.path();
                        if (p.join("clkgate_enable").exists() || p.join("auto_hibern8").exists()) && !ufs_dirs.contains(&p) {
                            ufs_dirs.push(p);
                        }
                    }
                }
            }
        }
        if tier.is_ufs_primary || !ufs_dirs.is_empty() {
            for ufs_dir in &ufs_dirs {
                let cg = ufs_dir.join("clkgate_enable");
                let cgd = ufs_dir.join("clkgate_delay_ms");
                let hib = ufs_dir.join("auto_hibern8");
                if is_perf_or_ext {
                    if cg.exists() {
                        Self::push_op(&mut ops, "Storage", "UFS Controller: disable clkgate wakeup penalty", cg, "0", false);
                    }
                    if hib.exists() {
                        Self::push_op(&mut ops, "Storage", "UFS Controller: gaming auto_hibern8 50ms", hib, "50000", false);
                    }
                } else {
                    if cg.exists() {
                        Self::push_op(&mut ops, "Storage", "UFS Controller: enable clkgate link power saving", cg, "1", false);
                    }
                    if cgd.exists() {
                        Self::push_op(&mut ops, "Storage", "UFS Controller: clkgate_delay_ms 100ms", cgd, "100", false);
                    }
                    if hib.exists() {
                        let hib_us = if is_powersave { "5000" } else { "10000" };
                        Self::push_op(&mut ops, "Storage", format!("UFS Controller: auto_hibern8 {}us", hib_us), hib, hib_us, false);
                    }
                }
            }
        }

        // ── 6. Network & Low-Latency TCP Stack ──────────────────────────────
        if !cap.network.best_tcp_algo.is_empty() {
            Self::push_op(
                &mut ops,
                "Network",
                "Dynamic TCP congestion control",
                "/proc/sys/net/ipv4/tcp_congestion_control",
                cap.network.best_tcp_algo.clone(),
                false,
            );
        }
        let tcp_low_lat = if is_perf_or_ext { "1" } else { "0" };
        Self::push_op(
            &mut ops,
            "Network",
            "TCP low latency socket mode",
            "/proc/sys/net/ipv4/tcp_low_latency",
            tcp_low_lat,
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "TCP FastOpen (client + server)",
            "/proc/sys/net/ipv4/tcp_fastopen",
            "3",
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "TCP time-wait socket reuse",
            "/proc/sys/net/ipv4/tcp_tw_reuse",
            "1",
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "TCP window scaling enabled",
            "/proc/sys/net/ipv4/tcp_window_scaling",
            "1",
            false,
        );
        // RAM-scaled TCP/UDP socket buffer windows aligned with NetworkController::resolve_ram_scaled_params()
        let (_, scaled_max_buf, scaled_def_buf) = crate::subsystems::NetworkController::ram_scaled_tcp_buffers();
        let (tcp_rmem, tcp_wmem, max_buf) = if is_powersave {
            let ps_max = scaled_max_buf.min(2_097_152);
            (
                format!("4096 87380 {}", ps_max),
                format!("4096 16384 {}", ps_max),
                ps_max.to_string(),
            )
        } else {
            (
                format!("4096 {} {}", scaled_def_buf, scaled_max_buf),
                format!("4096 {} {}", scaled_def_buf / 2, scaled_max_buf),
                scaled_max_buf.to_string(),
            )
        };
        Self::push_op(
            &mut ops,
            "Network",
            "TCP receive memory window autotune",
            "/proc/sys/net/ipv4/tcp_rmem",
            tcp_rmem,
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "TCP write memory window autotune",
            "/proc/sys/net/ipv4/tcp_wmem",
            tcp_wmem,
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "Core socket receive buffer max",
            "/proc/sys/net/core/rmem_max",
            max_buf.as_str(),
            false,
        );
        Self::push_op(
            &mut ops,
            "Network",
            "Core socket send buffer max",
            "/proc/sys/net/core/wmem_max",
            max_buf.as_str(),
            false,
        );

        // ── 7. Display, Touch Game Mode & Driver Perf Flags ─────────────────
        let perf_flag = if is_perf_or_ext { "1" } else { "0" };
        Self::push_op(
            &mut ops,
            "Display",
            "QCOM DRM core performance mode",
            "/d/dri/0/debug/core_perf/perf_mode",
            perf_flag,
            false,
        );
        Self::push_op(
            &mut ops,
            "CPU",
            "MediaTek syslimiter force disable",
            "/proc/perfmgr/syslimiter/syslimiter_force_disable",
            perf_flag,
            false,
        );
        for pmu_node in &[
            "/sys/devices/system/cpu/perf/gpu_pmu_enable",
            "/sys/devices/system/cpu/perf/fuel_gauge_enable",
            "/sys/devices/system/cpu/perf/enable",
            "/sys/devices/system/cpu/perf/charger_enable",
        ] {
            Self::push_op(
                &mut ops,
                "CPU",
                "MediaTek Perf PMU hardware counter",
                *pmu_node,
                "0",
                false,
            );
        }
        let touch_val = perf_flag;
        // (`/proc/nvt_game_mode` is handled asynchronously by DisplayController::sync_nvt_game_mode
        //  to prevent SPI contention timeouts blocking profile transitions for 6+ seconds.)
        for tnode in &[
            "/sys/class/touch/touch_dev/touch_game_mode",
            "/sys/devices/virtual/touch/touch_dev/bump_sample_rate",
            "/proc/touchscreen/game_mode",
            "/sys/devices/platform/tp_wake_switch/game_mode",
        ] {
            Self::push_op(
                &mut ops,
                "Display",
                "Touchscreen high-sampling game mode",
                *tnode,
                touch_val,
                false,
            );
        }

        // ── 8. Hardware IRQ Affinity Steering (Unchoke CPU0) ────────────────
        let irqs = crate::subsystems::IrqController::scan_interrupts();
        let clusters = crate::subsystems::IrqTopology::probe_clusters();
        if is_perf_or_ext {
            if let Some(&touch_irq) = irqs.get("touchscreen") {
                let core = clusters.little_offload_core(0).to_string();
                Self::push_op(&mut ops, "IRQ", "Touchscreen interrupt affinity (LITTLE offload)", format!("/proc/irq/{}/smp_affinity_list", touch_irq), core, false);
            }
            if let Some(&wifi_irq) = irqs.get("wifi") {
                let core = clusters.little_offload_core(1).to_string();
                Self::push_op(&mut ops, "IRQ", "Wi-Fi interrupt affinity (LITTLE offload)", format!("/proc/irq/{}/smp_affinity_list", wifi_irq), core, false);
            }
            if let Some(&gpu_irq) = irqs.get("gpu") {
                // Offload GPU IRQs off reserved Big/Prime game cores so millions of Mali/Adreno interrupts
                // never preempt UnityMain/UnityGfxDeviceW (harmonized with GameController::offload_heavy_irqs).
                let core = clusters.little_offload_core(2).to_string();
                Self::push_op(&mut ops, "IRQ", "GPU interrupt affinity (LITTLE offload)", format!("/proc/irq/{}/smp_affinity_list", gpu_irq), core, false);
            }
        } else {
            for (_, &irq) in irqs.iter() {
                Self::push_op(&mut ops, "IRQ", "Restore universal IRQ affinity", format!("/proc/irq/{}/smp_affinity_list", irq), &clusters.all_cpu_range, false);
            }
        }

        // ── 8. Power-Efficient Workqueue (Battery Saver & Balanced) ─────────
        // Active (Y) in Balance/Powersave to pack unbound background workqueues onto Little cores;
        // Disabled (N) in BOTH Performance & Extreme for zero workqueue latency during gaming.
        let wq_path = Path::new("/sys/module/workqueue/parameters/power_efficient");
        if wq_path.exists() {
            let target_wq = if is_perf_or_ext { "N" } else { "Y" };
            Self::push_op(
                &mut ops,
                "Kernel",
                "Power-efficient workqueue",
                wq_path,
                target_wq,
                false,
            );
        }

        // ── 9. Top-App Latency Sensitivity (Instant UI/Touch/App-Launch Wake) ─
        let lat_val = if is_powersave { "0" } else { "1" };
        for top_lat in [
            "/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive",
            "/sys/fs/cgroup/top-app/cpu.uclamp.latency_sensitive",
        ] {
            let top_lat_path = Path::new(top_lat);
            if top_lat_path.exists() {
                Self::push_op(
                    &mut ops,
                    "Scheduler",
                    "Top-App uclamp latency sensitivity",
                    top_lat_path,
                    lat_val,
                    false,
                );
            }
        }

        ops
    }

    /// Snaps a percentage target into real hardware frequency tables.
    pub fn snap_frequency(min: u64, max: u64, percent: u8, available: &[u64], snap_up: bool) -> u64 {
        if percent == 0 {
            return min;
        }
        if percent >= 100 {
            return max;
        }

        let calculated = min + ((max - min) * percent as u64) / 100;

        if available.is_empty() {
            return calculated;
        }

        if snap_up {
            for &f in available {
                if f >= calculated {
                    return f;
                }
            }
            max
        } else {
            let mut best = min;
            for &f in available {
                if f <= calculated {
                    best = f;
                } else {
                    break;
                }
            }
            best
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::decision::{apply_modifier, ModifierLevel};
    use crate::hardware::capability::{BlockDeviceType, PolicyCapability};
    use crate::profile::{balanced, extreme, powersave};

    fn sample_policy(index: usize, role: &str, freqs: Vec<u64>, govs: Vec<&str>) -> PolicyCapability {
        PolicyCapability {
            index,
            mtk_cluster_index: index,
            role: role.to_string(),
            related_cpus: "0".to_string(),
            path: PathBuf::from(format!("/sys/devices/system/cpu/cpufreq/policy{}", index)),
            gov_tunable_dirs: Vec::new(),
            min_freq: *freqs.first().unwrap_or(&500_000),
            max_freq: *freqs.last().unwrap_or(&2_000_000),
            available_freqs: freqs,
            available_governors: govs.into_iter().map(String::from).collect(),
            current_governor: "schedutil".to_string(),
            current_min_freq: 500_000,
            current_max_freq: 2_000_000,
            is_locked: false,
        }
    }

    #[test]
    fn extreme_pins_min_equal_to_max_and_honors_thermal_relaxation() {
        let tier = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, true, true);
        let ext = extreme::get_profile();
        let big_pol = sample_policy(
            1,
            "Performa Big",
            vec![725_000, 1_400_000, 1_860_000, 2_050_000],
            vec!["schedutil", "performance", "powersave"],
        );

        let (gov, min_pct, max_pct, min_hz, max_hz) =
            HardwareTranslator::resolve_policy_cpu_targets(&ext, &big_pol, &tier, true, 2);
        assert_eq!(gov, "performance");
        assert_eq!((min_pct, max_pct), (100, 100));
        assert_eq!(min_hz, 2_050_000);
        assert_eq!(max_hz, 2_050_000);

        // Cooling modifier relaxes extreme floor from 100% -> 85% and yields back to dynamic EAS governor,
        // while releasing Little/Efficiency cluster down to <=35% floor to prevent passive heat saturation.
        let cooled = apply_modifier(&ext, ModifierLevel::ThermalCooling);
        let (c_gov, c_min_pct, c_max_pct, c_min_hz, c_max_hz) =
            HardwareTranslator::resolve_policy_cpu_targets(&cooled, &big_pol, &tier, true, 2);
        assert_eq!(c_gov, "schedutil");
        assert_eq!((c_min_pct, c_max_pct), (85, 100));
        assert_eq!(c_max_hz, 2_050_000);
        assert!(c_min_hz < c_max_hz);

        let little_pol = sample_policy(
            0,
            "Efisiensi Little",
            vec![500_000, 1_000_000, 1_500_000, 2_000_000],
            vec!["schedutil", "performance"],
        );
        let (l_gov, l_min_pct, l_max_pct, _, _) =
            HardwareTranslator::resolve_policy_cpu_targets(&cooled, &little_pol, &tier, true, 2);
        assert_eq!(l_gov, "schedutil");
        assert_eq!((l_min_pct, l_max_pct), (35, 100));
    }

    #[test]
    fn resolves_dynamic_governors_across_heterogeneous_kernels() {
        let tier = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let bal = balanced::get_profile();
        let walt_pol = sample_policy(
            0,
            "Efisiensi Little",
            vec![633_600, 1_401_600, 1_843_200],
            vec!["walt", "schedutil", "performance"],
        );
        // Exact requested governor ("schedutil") is honored when present
        let (gov, _, _, min_hz, max_hz) =
            HardwareTranslator::resolve_policy_cpu_targets(&bal, &walt_pol, &tier, true, 2);
        assert_eq!(gov, "schedutil");
        assert_eq!(min_hz, 633_600);
        assert_eq!(max_hz, 1_843_200);

        // Without performance governor, extreme still locks 100% using the best dynamic EAS chain
        let ext = extreme::get_profile();
        let no_perf_pol = sample_policy(
            1,
            "Performa Big",
            vec![800_000, 1_600_000, 2_400_000],
            vec!["walt", "interactive"],
        );
        let (e_gov, _, _, e_min, e_max) =
            HardwareTranslator::resolve_policy_cpu_targets(&ext, &no_perf_pol, &tier, true, 2);
        assert_eq!(e_gov, "walt");
        assert_eq!(e_min, 2_400_000);
        assert_eq!(e_max, 2_400_000);

        // Powersave must avoid pinning CPUs to hardware min with raw "powersave" governor
        // whenever conservative/schedutil governors are available; frequency ceiling bounds power.
        let ps = powersave::get_profile();
        let ps_pol = sample_policy(
            0,
            "Efisiensi Little",
            vec![500_000, 1_000_000, 1_500_000, 2_000_000],
            vec!["schedutil", "powersave", "performance"],
        );
        let (ps_gov, _, ps_max_pct, ps_min_hz, ps_max_hz) =
            HardwareTranslator::resolve_policy_cpu_targets(&ps, &ps_pol, &tier, true, 2);
        assert_eq!(ps_gov, "schedutil");
        assert!(ps_max_pct <= 65);
        assert!(ps_max_hz > ps_min_hz);
    }

    #[test]
    fn devfreq_governor_picker_matches_node_role() {
        let sd660_avail = "compute mem_latency bw_hwmon gpubw_mon bw_vbif msm-adreno-tz userspace powersave performance simple_ondemand";
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,cpu0-cpu-ddr-latfloor", sd660_avail, false, false), Some("compute"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,cpu4-cpu-ddr-latfloor", sd660_avail, false, false), Some("compute"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,cpu0-cpu-ddr-lat", sd660_avail, false, false), Some("mem_latency"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,gpubw", sd660_avail, false, false), Some("simple_ondemand"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,cpu-cpu-ddr-bw", sd660_avail, false, false), Some("bw_hwmon"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,gpubw", sd660_avail, false, true), Some("performance"));
        assert_eq!(HardwareTranslator::pick_devfreq_governor("soc:qcom,gpubw", "", false, false), None);
    }

    #[test]
    fn push_op_tracks_planned_values_instead_of_stale_live_sysfs() {
        let dir = std::env::temp_dir().join("lynx_push_op_test");
        let _ = std::fs::create_dir_all(&dir);
        let node = dir.join("scaling_min_freq");
        let _ = std::fs::write(&node, "1401600");
        let mut ops = Vec::new();
        // First relax to 1113600 (differs from live 1401600 -> queued)
        HardwareTranslator::push_op(&mut ops, "CPU", "relax", &node, "1113600", false);
        // Then restore floor back to 1401600 (same as stale live, differs from planned 1113600 -> MUST be queued!)
        HardwareTranslator::push_op(&mut ops, "CPU", "restore floor", &node, "1401600", false);
        // Duplicate 1401600 after planned 1401600 -> skipped
        HardwareTranslator::push_op(&mut ops, "CPU", "dup floor", &node, "1401600", false);
        let _ = std::fs::remove_dir_all(&dir);
        assert_eq!(ops.len(), 2);
        assert_eq!(ops[0].target_value, "1113600");
        assert_eq!(ops[1].target_value, "1401600");
    }

    #[test]
    fn global_uclamp_stays_zero_when_top_app_cgroup_exists() {
        assert_eq!(HardwareTranslator::resolve_global_uclamp_pct(true, 70, true), 0);
        assert_eq!(HardwareTranslator::resolve_global_uclamp_pct(true, 80, true), 0);
        assert_eq!(HardwareTranslator::resolve_global_uclamp_pct(false, 40, true), 0);
        assert_eq!(HardwareTranslator::resolve_global_uclamp_pct(true, 70, false), 70);
        assert_eq!(HardwareTranslator::resolve_global_uclamp_pct(false, 40, false), 0);
    }
}
