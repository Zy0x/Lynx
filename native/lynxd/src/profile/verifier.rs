use std::fmt::Write as FmtWrite;
use std::fs;
use std::path::Path;
use std::time::Instant;

use crate::hardware::capability::{GpuDriver, HardwareCapability};
use crate::hardware::storage::StoragePolicy;
use crate::hardware::detector::Vendor;
use crate::hardware::{HardwareTranslator, MtkHardware};
use crate::profile::get_profile_by_name;
use crate::state::ProfileStateManager;
use crate::sysfs::SysfsReader;

#[derive(Debug, Clone)]
pub struct AuditItem {
    pub subsystem: &'static str,
    pub parameter: String,
    pub path: String,
    pub expected: String,
    pub actual: String,
    pub status: &'static str,
}

pub struct ProfileVerifier;

impl ProfileVerifier {
    pub fn resolve_active_profile_name(requested: Option<&str>) -> String {
        if let Some(req) = requested {
            if !req.trim().is_empty() {
                let normalized = req.trim().to_ascii_lowercase();
                return match normalized.as_str() {
                    "perf" | "performance" => "performance".to_string(),
                    "ext" | "extreme" => "extreme".to_string(),
                    "ps" | "powersave" => "powersave".to_string(),
                    "balance" | "balanced" => "balanced".to_string(),
                    _ if super::user_catalog::resolve_profile(&normalized).is_some() => normalized,
                    _ => "balanced".to_string(),
                };
            }
        }
        if let Ok(Some(state)) = ProfileStateManager::load_active() {
            return state.active_profile;
        }
        if let Ok(s) = SysfsReader::read_trimmed("/data/adb/lynx/active_profile") {
            if !s.is_empty() {
                return if s == "balance" { "balanced".to_string() } else { s };
            }
        }
        "balanced".to_string()
    }

    pub fn verify(requested: Option<&str>, json_only: bool) -> i32 {
        let start = Instant::now();
        let prof_name = Self::resolve_active_profile_name(requested);
        let profile = match get_profile_by_name(&prof_name) {
            Some(p) => p,
            None => get_profile_by_name("balanced").unwrap(),
        };

        let cap = HardwareCapability::resolve();
        let tier = crate::hardware::DeviceTier::detect(&cap);
        let anti_heat_enabled = crate::state::ConfigStore::get("cpu.anti_heat_mode")
            .map(|s| s != "false" && s != "0")
            .unwrap_or(true);
        let is_perf_or_ext = matches!(profile.name, "extreme" | "performance");
        let is_extreme = profile.name == "extreme";

        let mut items = Vec::new();

        // 1. Audit CPU Policies using exact HardwareTranslator target bounds & governor resolution
        for pol in &cap.cpu.policies {
            let (expected_gov, _, _, target_min, target_max) =
                HardwareTranslator::resolve_policy_cpu_targets(
                    &profile,
                    pol,
                    &tier,
                    anti_heat_enabled,
                    cap.cpu.policies.len(),
                );

            let gov_path = pol.path.join("scaling_governor");
            let actual_gov = SysfsReader::read_trimmed(&gov_path).unwrap_or_else(|_| "unknown".to_string());
            let gov_status = if actual_gov == expected_gov {
                "VERIFIED"
            } else if pol.available_governors.contains(&actual_gov) {
                "FALLBACK"
            } else {
                "MISMATCH"
            };
            items.push(AuditItem {
                subsystem: "CPU",
                parameter: format!("Policy {} ({}) Governor", pol.index, pol.role),
                path: gov_path.display().to_string(),
                expected: expected_gov.to_string(),
                actual: actual_gov,
                status: gov_status,
            });

            let min_path = pol.path.join("scaling_min_freq");
            let actual_min = SysfsReader::read_int::<u64>(&min_path).unwrap_or(pol.current_min_freq);
            let min_status = if actual_min == target_min || (expected_gov == "performance" && actual_min == target_max) {
                "VERIFIED"
            } else if pol.available_freqs.contains(&actual_min) {
                "CLAMPED"
            } else {
                "MISMATCH"
            };
            items.push(AuditItem {
                subsystem: "CPU",
                parameter: format!("Policy {} Min Freq", pol.index),
                path: min_path.display().to_string(),
                expected: target_min.to_string(),
                actual: actual_min.to_string(),
                status: min_status,
            });

            let max_path = pol.path.join("scaling_max_freq");
            let actual_max = SysfsReader::read_int::<u64>(&max_path).unwrap_or(pol.current_max_freq);
            let max_status = if actual_max == target_max {
                "VERIFIED"
            } else if pol.available_freqs.contains(&actual_max) {
                "CLAMPED"
            } else {
                "MISMATCH"
            };
            items.push(AuditItem {
                subsystem: "CPU",
                parameter: format!("Policy {} Max Freq", pol.index),
                path: max_path.display().to_string(),
                expected: target_max.to_string(),
                actual: actual_max.to_string(),
                status: max_status,
            });
        }

        // 2. Audit Vendor & GPU
        if cap.vendor == Vendor::MediaTek {
            Self::audit_exact(
                &mut items,
                "MTK",
                "CPUFreq Power Mode",
                MtkHardware::CPUFREQ_POWER_MODE,
                match profile.name {
                    "extreme" | "performance" => "3",
                    "powersave" => "1",
                    _ => "0",
                },
            );
            Self::audit_exact(
                &mut items,
                "MTK",
                "CCI Interconnect Mode",
                MtkHardware::CPUFREQ_CCI_MODE,
                if is_perf_or_ext { "1" } else { "0" },
            );
            Self::audit_exact(
                &mut items,
                "GPU",
                "GED Boost GPU Enable",
                "/sys/module/ged/parameters/boost_gpu_enable",
                if profile.name == "powersave" { "0" } else { "1" },
            );
        } else if cap.vendor == Vendor::Qualcomm && cap.gpu.driver == GpuDriver::QcomKgsl {
            Self::audit_exact(
                &mut items,
                "GPU",
                "Adreno KGSL Throttling",
                "/sys/class/kgsl/kgsl-3d0/throttling",
                if is_extreme || (profile.name == "performance" && !tier.is_low_end_ram) { "0" } else { "1" },
            );
        }

        // 3. Audit Scheduler & Memory (exact match with HardwareTranslator)
        let eff_uclamp_pct = if profile.name == "performance" {
            tier.performance_uclamp_min_percent(profile.scheduler.uclamp_min_percent)
        } else if matches!(profile.name, "balance" | "balanced") {
            crate::subsystems::SchedulerGuardian::configured_balance_uclamp_min_pct() as u8
        } else {
            profile.scheduler.uclamp_min_percent
        };
        if let Some(ref uclamp_min) = cap.scheduler.uclamp_min_node {
            let global_pct = HardwareTranslator::resolve_global_uclamp_pct(
                is_perf_or_ext,
                eff_uclamp_pct,
                cap.scheduler.top_app_uclamp_min.is_some(),
            );
            let expected_uclamp = ((global_pct as u32 * 1024) / 100).to_string();
            Self::audit_exact(
                &mut items,
                "Scheduler",
                "EAS UClamp Min Floor",
                &uclamp_min.display().to_string(),
                &expected_uclamp,
            );
        }
        if let Some(ref top_uclamp) = cap.scheduler.top_app_uclamp_min {
            let cur_raw = SysfsReader::read_trimmed(top_uclamp).ok();
            let max_raw = top_uclamp
                .parent()
                .and_then(|d| SysfsReader::read_trimmed(d.join("cpu.uclamp.max")).ok());
            let expected_top = crate::subsystems::cluster::format_uclamp_min_for_node(
                eff_uclamp_pct as u32,
                cur_raw.as_deref(),
                max_raw.as_deref(),
                cap.scheduler.uclamp_max_scale,
            );
            Self::audit_exact(
                &mut items,
                "Scheduler",
                "Top-App UClamp Min Floor",
                &top_uclamp.display().to_string(),
                &expected_top,
            );
        }

        Self::audit_exact(
            &mut items,
            "Scheduler",
            "Kernel Migration Cost",
            "/proc/sys/kernel/sched_migration_cost_ns",
            "500000",
        );

        if cap.vendor == Vendor::MediaTek {
            let (exp_mtk_mig, exp_down_throt) = if is_extreme {
                ("200000", "20000000")
            } else if is_perf_or_ext {
                ("200000", "15000000")
            } else {
                ("50000", "-1")
            };
            Self::audit_exact(
                &mut items,
                "MTK-EAS",
                "MTK EAS Migrate Cost",
                MtkHardware::PERFMGR_MIGRATE_COST,
                exp_mtk_mig,
            );
            Self::audit_exact(
                &mut items,
                "MTK-EAS",
                "MTK EAS Schedplus Down Throttle",
                MtkHardware::PERFMGR_SCHEDPLUS_DOWN_THROTTLE,
                exp_down_throt,
            );
            let exp_ta = if is_extreme && profile.cpu.min_percent >= 100 {
                "100"
            } else if is_extreme && profile.cpu.min_percent >= 80 {
                "65"
            } else if is_extreme {
                "30"
            } else if is_perf_or_ext {
                "60"
            } else {
                "0"
            };
            Self::audit_exact(
                &mut items,
                "MTK-EAS",
                "MTK Perfmgr Top-App Boost",
                MtkHardware::PERFMGR_TA_BOOST,
                exp_ta,
            );
        }

        if std::path::Path::new("/dev/stune/top-app/schedtune.boost").exists() {
            let (exp_stune, _, _) = tier.stune_targets(profile.name);
            Self::audit_exact(
                &mut items,
                "Scheduler",
                "Schedtune Top-App Boost",
                "/dev/stune/top-app/schedtune.boost",
                exp_stune,
            );
        }

        if cap.memory.mglru_supported {
            if let Ok(actual) = SysfsReader::read_trimmed("/sys/kernel/mm/lru_gen/enabled") {
                let ok = is_mglru_enabled_value(&actual);
                items.push(AuditItem {
                    subsystem: "Memory",
                    parameter: "Linux MGLRU Status".to_string(),
                    path: "/sys/kernel/mm/lru_gen/enabled".to_string(),
                    expected: "enabled (>0)".to_string(),
                    actual,
                    status: if ok { "VERIFIED" } else { "MISMATCH" },
                });
            }
        }

        // 4. Audit Storage I/O
        let mountx = crate::subsystems::IoController::detect_mountx();
        for dev in &cap.storage.devices {
            if mountx.is_disk_protected(&dev.name)
                || dev.name.contains("boot")
                || dev.name.contains("rpmb")
            {
                continue;
            }
            if let Some(target) = StoragePolicy::read_ahead_target(dev) {
                let path = dev.queue_path.join("read_ahead_kb");
                let actual = SysfsReader::read_trimmed(&path).unwrap_or_default();
                let status = if actual.parse::<u32>().ok() == Some(target) { "VERIFIED" } else { "MISMATCH" };
                items.push(AuditItem {
                    subsystem: "Storage",
                    parameter: format!("Block {} SD prefetch ceiling", dev.name),
                    path: path.display().to_string(),
                    expected: target.to_string(),
                    actual,
                    status,
                });
            }
        }

        // 5. Audit Network TCP
        if !cap.network.best_tcp_algo.is_empty() {
            Self::audit_exact(
                &mut items,
                "Network",
                "TCP Congestion Control",
                "/proc/sys/net/ipv4/tcp_congestion_control",
                &cap.network.best_tcp_algo,
            );
        }

        let elapsed_us = start.elapsed().as_micros();
        let verified_count = items.iter().filter(|i| i.status == "VERIFIED").count();
        let clamped_count = items.iter().filter(|i| i.status == "CLAMPED").count();
        let fallback_count = items.iter().filter(|i| i.status == "FALLBACK").count();
        let mismatch_count = items.iter().filter(|i| i.status == "MISMATCH").count();

        let json_report = Self::format_json(
            profile.name,
            &cap.vendor.to_string(),
            elapsed_us,
            verified_count,
            clamped_count,
            fallback_count,
            mismatch_count,
            &items,
        );

        let _ = fs::create_dir_all("/data/adb/lynx");
        let _ = fs::write("/data/adb/lynx/profile_audit.json", &json_report);
        if Path::new("/storage/emulated/0/Debug").is_dir() {
            let _ = fs::write("/storage/emulated/0/Debug/profile_audit.json", &json_report);
        }

        if json_only {
            println!("{}", json_report);
        } else {
            println!("==========================================================================");
            println!(
                " LYNX NATIVE PROFILE VERIFIER v0.3.0 | Profile: {} | SoC: {} | {:.2} ms",
                profile.name.to_uppercase(),
                cap.vendor,
                elapsed_us as f64 / 1000.0
            );
            println!("==========================================================================");
            for item in &items {
                println!(
                    " [{:<8}] {:<10} | {:<28} | exp: {:<10} | cur: {}",
                    item.status, item.subsystem, item.parameter, item.expected, item.actual
                );
            }
            println!("--------------------------------------------------------------------------");
            println!(
                " Summary: Total={} | Verified={} | Clamped={} | Fallback={} | Mismatch={}",
                items.len(),
                verified_count,
                clamped_count,
                fallback_count,
                mismatch_count
            );
            println!("==========================================================================");
        }

        if mismatch_count == 0 { 0 } else { 1 }
    }

    fn audit_exact(
        items: &mut Vec<AuditItem>,
        subsystem: &'static str,
        param: &str,
        path: &str,
        expected: &str,
    ) {
        if !Path::new(path).exists() {
            return;
        }
        let actual = SysfsReader::read_trimmed(path).unwrap_or_default();
        let lower = actual.to_lowercase();
        let status = if actual == expected
            || actual.contains(&format!("[{}]", expected))
            || actual.ends_with(&format!(" {}", expected))
            || actual.ends_with(&format!(":{}", expected))
            || (expected == "0" && lower.contains("normal"))
            || (expected == "1" && (lower.contains("low power") || lower.contains("performance")))
            || (expected == "3" && lower.contains("performance"))
        {
            "VERIFIED"
        } else {
            "CLAMPED"
        };
        items.push(AuditItem {
            subsystem,
            parameter: param.to_string(),
            path: path.to_string(),
            expected: expected.to_string(),
            actual,
            status,
        });
    }

    #[allow(clippy::too_many_arguments)]
    fn format_json(
        profile: &str,
        soc: &str,
        elapsed_us: u128,
        verified: usize,
        clamped: usize,
        fallback: usize,
        mismatch: usize,
        items: &[AuditItem],
    ) -> String {
        let mut out = String::new();
        let _ = write!(
            out,
            "{{\"profile\":\"{}\",\"soc\":\"{}\",\"elapsed_us\":{},\"total\":{},\"verified\":{},\"clamped\":{},\"fallback\":{},\"errors\":{},\"items\":[",
            profile,
            soc,
            elapsed_us,
            items.len(),
            verified,
            clamped,
            fallback,
            mismatch
        );
        for (idx, it) in items.iter().enumerate() {
            if idx > 0 {
                out.push(',');
            }
            let safe_actual = it.actual.replace('\\', "\\\\").replace('"', "\\\"");
            let safe_exp = it.expected.replace('\\', "\\\\").replace('"', "\\\"");
            let _ = write!(
                out,
                "{{\"subsystem\":\"{}\",\"parameter\":\"{}\",\"path\":\"{}\",\"expected\":\"{}\",\"actual\":\"{}\",\"status\":\"{}\"}}",
                it.subsystem, it.parameter, it.path, safe_exp, safe_actual, it.status
            );
        }
        out.push_str("]}");
        out
    }
}

/// Parses MGLRU `/sys/kernel/mm/lru_gen/enabled` values across both boolean (`y`/`n`)
/// and bitmask (`0x0000`..`0x0007`, decimal `0`..`7`) sysfs formats.
pub(crate) fn is_mglru_enabled_value(raw: &str) -> bool {
    let s = raw.trim().to_ascii_lowercase();
    if s.is_empty() || matches!(s.as_str(), "0" | "n" | "no" | "false" | "off") {
        return false;
    }
    if matches!(s.as_str(), "y" | "yes" | "true" | "on") {
        return true;
    }
    if let Some(hex) = s.strip_prefix("0x") {
        return u64::from_str_radix(hex, 16).map(|v| v != 0).unwrap_or(false);
    }
    s.parse::<u64>().map(|v| v != 0).unwrap_or(false)
}

#[cfg(test)]
mod tests {
    use super::is_mglru_enabled_value;

    #[test]
    fn parses_mglru_hex_decimal_and_boolean_values() {
        assert!(!is_mglru_enabled_value(""));
        assert!(!is_mglru_enabled_value("0"));
        assert!(!is_mglru_enabled_value("n"));
        assert!(!is_mglru_enabled_value("0x0000"));
        assert!(!is_mglru_enabled_value("0x0\n"));

        assert!(is_mglru_enabled_value("y"));
        assert!(is_mglru_enabled_value("Y\n"));
        assert!(is_mglru_enabled_value("1"));
        assert!(is_mglru_enabled_value("7"));
        assert!(is_mglru_enabled_value("0x0001"));
        assert!(is_mglru_enabled_value("0x0007\n"));
    }
}
