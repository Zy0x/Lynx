use std::path::Path;
use std::process::Command;

use crate::state::ConfigStore;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};

pub struct ThermalController;

impl ThermalController {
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

    const SAFE_SILICON_TRIP_FLOOR_MC: i64 = 90_000;
    const SILICON_RECOVERY_CEILING_MC: i64 = 80_000;
    const BOOT_BURST_MARKER: &'static str = "/dev/lynx_boot_burst_until";
    const BOOT_BURST_DURATION_SECS: u64 = 60;
    const BOOT_BURST_MAX_UPTIME_SECS: f64 = 120.0;
    const BOOT_BURST_MAX_BATT_C: f32 = 42.0;
    const BOOT_BURST_MAX_SOC_C: f32 = 82.0;
    const PERSISTENT_TZ_BASELINE_PATH: &'static str = "/data/adb/lynx/thermal_baseline.json";

    fn json_escape(input: &str) -> String {
        let mut out = String::with_capacity(input.len());
        for ch in input.chars() {
            match ch {
                '\\' => out.push_str("\\\\"),
                '"' => out.push_str("\\\""),
                '\n' => out.push_str("\\n"),
                '\r' => out.push_str("\\r"),
                '\t' => out.push_str("\\t"),
                c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
                c => out.push(c),
            }
        }
        out
    }

    fn list_thermal_entries(prefix: &str) -> Vec<(u32, String)> {
        let mut items = Vec::new();
        if let Ok(entries) = std::fs::read_dir("/sys/class/thermal") {
            for entry in entries.flatten() {
                let name = entry.file_name();
                let name_str = name.to_string_lossy();
                if let Some(rest) = name_str.strip_prefix(prefix) {
                    if let Ok(id) = rest.parse::<u32>() {
                        items.push((id, format!("/sys/class/thermal/{}", name_str)));
                    }
                }
            }
        }
        items.sort_by_key(|(id, _)| *id);
        items
    }

    /// Dynamically parses `/proc/ppm/policy_status` to locate a MediaTek PPM policy index
    /// (e.g., `"[4] PPM_POLICY_THERMAL: enabled"` -> `Some(4)`) without hardcoding indices.
    pub(crate) fn parse_ppm_policy_index(policy_status: &str, needle: &str) -> Option<u32> {
        let target = needle.to_ascii_uppercase();
        for line in policy_status.lines() {
            let trimmed = line.trim();
            if !trimmed.starts_with('[') {
                continue;
            }
            if let Some((idx_part, rest)) = trimmed[1..].split_once(']') {
                if rest.to_ascii_uppercase().contains(&target) {
                    if let Ok(idx) = idx_part.trim().parse::<u32>() {
                        return Some(idx);
                    }
                }
            }
        }
        None
    }

    /// Evaluates whether the 60-second cold-boot Big-Core thermal burst window should terminate
    /// and restore normal OEM thermal limits.
    pub(crate) fn boot_burst_should_restore(
        now_secs: u64,
        deadline_secs: u64,
        batt_c: f32,
        soc_c: f32,
        screen_on: bool,
        active_profile: &str,
        game_active: bool,
    ) -> Option<&'static str> {
        if game_active {
            return Some("handoff_game");
        }
        if matches!(active_profile, "powersave" | "battery" | "dormant") {
            return Some("powersave_profile");
        }
        if !screen_on {
            return Some("screen_off");
        }
        if batt_c >= Self::BOOT_BURST_MAX_BATT_C {
            return Some("thermal_guard_batt");
        }
        if soc_c >= Self::BOOT_BURST_MAX_SOC_C {
            return Some("thermal_guard_soc");
        }
        if now_secs >= deadline_secs {
            return Some("expired_60s");
        }
        None
    }

    fn read_uptime_secs() -> Option<f64> {
        std::fs::read_to_string("/proc/uptime")
            .ok()?
            .split_whitespace()
            .next()?
            .parse::<f64>()
            .ok()
    }

    fn now_epoch_secs() -> u64 {
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs()
    }

    /// Returns the highest valid silicon compute thermal zone temperature in °C.
    pub fn max_silicon_temp_c() -> f32 {
        let mut max_c: f32 = 0.0;
        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            if let Some(t_type) = Self::read_trimmed(format!("{}/type", tz_dir)) {
                if Self::is_silicon_compute_zone(&t_type) {
                    if let Some(raw_mc) = Self::read_trimmed(format!("{}/temp", tz_dir))
                        .and_then(|s| s.parse::<i64>().ok())
                    {
                        if raw_mc > 0 && raw_mc < 120_000 {
                            let c = if raw_mc > 1000 {
                                raw_mc as f32 / 1000.0
                            } else {
                                raw_mc as f32
                            };
                            if c > max_c {
                                max_c = c;
                            }
                        }
                    }
                }
            }
        }
        max_c
    }

    pub(crate) fn cold_boot_swappiness_target(tier: &crate::hardware::DeviceTier) -> u32 {
        let base = tier.vm_profile_targets("balance").swappiness;
        if !tier.has_zram {
            return base;
        }
        // During the initial 60s boot storm, proactively push cold background anon into LZ4 ZRAM
        // so .odex/.so/.apk page cache never thrashes or triggers direct-reclaim allocstalls.
        (base + 20).min(100)
    }

    fn apply_boot_burst_unthrottle() {
        // 0. Pause KSM & elevate ZRAM swappiness temporarily during 60s cold-boot storm
        if Path::new("/sys/kernel/mm/ksm/run").exists() {
            Self::write_opt("/sys/kernel/mm/ksm/run", "0");
        }
        let tier = crate::hardware::DeviceTier::cached_live();
        if tier.has_zram {
            let boot_swap = Self::cold_boot_swappiness_target(&tier);
            crate::subsystems::MemoryController::sync_swappiness_controls(boot_swap);
        }
        // 1. Kernel custom thermal silencer hook (when present; keeps hardware critical sysrst 100% intact)
        if Path::new(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER).exists() {
            Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER, "1");
        }
        // 1b. Cold-boot anti-lag process flood quarantine: contain dex2oat & background storms
        // to Little cores (0-2) with low CFS shares while keeping top-app/foreground latency-sensitive.
        for grp in &["background", "dex2oat"] {
            for root in &["/dev/cpuset", "/sys/fs/cgroup/cpuset"] {
                let p = format!("{}/{}/cpus", root, grp);
                if Path::new(&p).exists() {
                    Self::write_opt(&p, "0-2");
                }
            }
            let shares = format!("/dev/cpuctl/{}/cpu.shares", grp);
            if Path::new(&shares).exists() {
                Self::write_opt(&shares, "64");
            }
        }
        if Path::new("/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive").exists() {
            Self::write_opt("/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive", "1");
        }
        // 2. MediaTek PPM dynamic thermal policy pause (never hardcoded index)
        if let Ok(ppm) = std::fs::read_to_string("/proc/ppm/policy_status") {
            if let Some(idx) = Self::parse_ppm_policy_index(&ppm, "PPM_POLICY_THERMAL") {
                Self::write_opt("/proc/ppm/policy_status", format!("{} 0", idx));
            }
        }
        // 3. Universal Qualcomm / Generic Linux: ensure all CPU clusters stay un-isolated at physical Fmax
        for i in 0..16 {
            let iso = format!("/sys/devices/system/cpu/cpu{}/isolate", i);
            if Path::new(&iso).exists() && Self::read_trimmed(&iso).as_deref() == Some("1") {
                Self::write_opt(&iso, "0");
            }
            let max_info = format!("/sys/devices/system/cpu/cpu{}/cpufreq/cpuinfo_max_freq", i);
            let scaling_max = format!("/sys/devices/system/cpu/cpu{}/cpufreq/scaling_max_freq", i);
            if let Some(info_max) = Self::read_trimmed(&max_info) {
                if Self::read_trimmed(&scaling_max).as_deref() != Some(info_max.as_str()) {
                    Self::write_opt(&scaling_max, &info_max);
                }
            }
        }
        // 4. Clear premature adaptive CPU cooling clamps (never touches sysrst/shutdown)
        for (_, cdev) in Self::list_thermal_entries("cooling_device") {
            if let Some(ct) = Self::read_trimmed(format!("{}/type", cdev)) {
                let lower = ct.to_lowercase();
                if lower.contains("sysrst") || lower.contains("shutdown") || lower.contains("rst") {
                    continue;
                }
                if lower.contains("thermal-cpufreq") || lower.contains("cpu_adaptive") {
                    if Self::read_trimmed(format!("{}/cur_state", cdev))
                        .and_then(|s| s.parse::<i64>().ok())
                        .unwrap_or(0)
                        > 0
                    {
                        Self::write_opt(format!("{}/cur_state", cdev), "0");
                    }
                }
            }
        }
    }

    fn user_explicitly_bypassed_thermal() -> bool {
        std::fs::read_to_string("/data/adb/modules/Lynx/thermal_boot_mode.json")
            .ok()
            .and_then(|c| crate::state::extract_json_string(&c, "mode"))
            .map(|m| matches!(m.trim().to_ascii_lowercase().as_str(), "bypass" | "unrestricted" | "extreme"))
            .unwrap_or(false)
    }

    fn restore_boot_burst_thermal() {
        if Self::user_explicitly_bypassed_thermal() {
            return;
        }
        if !crate::hardware::ChargingRegulator::is_hyper_charging_active()
            && Path::new(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER).exists()
        {
            Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER, "0");
        }
        if let Ok(ppm) = std::fs::read_to_string("/proc/ppm/policy_status") {
            if let Some(idx) = Self::parse_ppm_policy_index(&ppm, "PPM_POLICY_THERMAL") {
                Self::write_opt("/proc/ppm/policy_status", format!("{} 1", idx));
            }
        }
        let active_prof = ConfigStore::get("active_profile").unwrap_or_default().to_ascii_lowercase();
        let is_low_power_or_dormant = matches!(active_prof.as_str(), "dormant" | "powersave" | "battery");
        // Release cold-boot background/dex2oat CFS shares & restore normal cpuset only when not in powersave/dormant
        if !is_low_power_or_dormant {
            for grp in &["background", "dex2oat"] {
                let shares = format!("/dev/cpuctl/{}/cpu.shares", grp);
                if Path::new(&shares).exists() {
                    Self::write_opt(&shares, "128");
                }
            }
            let tier = crate::hardware::DeviceTier::cached_live();
            crate::subsystems::MemoryController::sync_swappiness_controls(
                tier.vm_profile_targets("balance").swappiness,
            );
            let _ = crate::subsystems::cpuset::CpusetController::apply_preset("balanced");
        }
        // Never enable KSM in daily/balance mode: ksmd background scanning drains battery & weak A53/A73 CPUs.
        if Path::new("/sys/kernel/mm/ksm/run").exists() {
            Self::write_opt("/sys/kernel/mm/ksm/run", "0");
        }
    }

    /// Starts (or refreshes) the universal 60-second cold-boot Big-Core thermal burst window.
    /// Prevents premature 56°C skin/adaptive thermal throttling from chopping Big cores to ~1.0 GHz
    /// during the post-unlock cold-boot app storm, guarded strictly by uptime, battery, and silicon ceilings.
    pub fn start_cold_boot_burst(active_profile: &str) -> bool {
        let prof = active_profile.trim().to_ascii_lowercase();
        if matches!(prof.as_str(), "dormant" | "powersave" | "battery") {
            return false;
        }
        let uptime = Self::read_uptime_secs().unwrap_or(999.0);
        if uptime > Self::BOOT_BURST_MAX_UPTIME_SECS {
            return false;
        }
        let state = crate::state::DeviceState::capture();
        let batt_c = state.derived.temp_celsius_float;
        let soc_c = Self::max_silicon_temp_c();
        if batt_c >= Self::BOOT_BURST_MAX_BATT_C || soc_c >= (Self::BOOT_BURST_MAX_SOC_C - 4.0) {
            return false;
        }

        let now = Self::now_epoch_secs();
        // Preserve original 60s deadline if pre-armed earlier in boot so total burst never exceeds 60s
        let deadline = std::fs::read_to_string(Self::BOOT_BURST_MARKER)
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .filter(|&d| d > now && d <= now + Self::BOOT_BURST_DURATION_SECS)
            .unwrap_or(now + Self::BOOT_BURST_DURATION_SECS);

        Self::apply_boot_burst_unthrottle();
        let _ = std::fs::write(Self::BOOT_BURST_MARKER, format!("{}\n", deadline));
        true
    }

    /// Maintains or cleanly terminates the 60-second cold-boot thermal burst window from `DaemonRunner`.
    /// Zero-cost fast path (`!Path::exists`) once the boot window has ended.
    pub fn maintain_cold_boot_burst(
        now_secs: u64,
        batt_c: f32,
        screen_on: bool,
        active_profile: &str,
        game_active: bool,
    ) -> Option<&'static str> {
        let marker = Path::new(Self::BOOT_BURST_MARKER);
        if !marker.exists() {
            return None;
        }
        let deadline = std::fs::read_to_string(marker)
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .unwrap_or(0);
        let soc_c = Self::max_silicon_temp_c();

        if let Some(reason) = Self::boot_burst_should_restore(
            now_secs,
            deadline,
            batt_c,
            soc_c,
            screen_on,
            active_profile,
            game_active,
        ) {
            let _ = std::fs::remove_file(marker);
            if reason != "handoff_game" {
                Self::restore_boot_burst_thermal();
            }
            return Some(reason);
        }

        // Still inside the safe 60s cold-boot window: re-assert unthrottled Big-Core ceiling if OEM daemon re-clamped
        Self::apply_boot_burst_unthrottle();
        None
    }

    pub fn is_battery_zone(zone_type: &str) -> bool {
        let t = zone_type.to_lowercase();
        t.contains("batt") || t.contains("chg") || t.contains("charger") || t.contains("bms") || t.contains("battery")
    }

    /// Identifies SoC silicon, CPU cluster/core, GPU, PMIC, DSP, modem, and board-ADC zones
    /// whose normal operating temperature sits between 55°C and 80°C (never clamp to skin limits).
    pub fn is_silicon_compute_zone(zone_type: &str) -> bool {
        let t = zone_type.to_lowercase();
        !Self::is_battery_zone(&t)
            && (t.contains("cpu")
                || t.contains("cpuss")
                || t.contains("gpu")
                || t.contains("tsens")
                || t.contains("soc")
                || t.contains("mpm")
                || t.contains("cdsp")
                || t.contains("mdm")
                || t.contains("video")
                || t.contains("camera")
                || t.contains("npu")
                || t.contains("ddr")
                || t.contains("pm660")
                || t.contains("pm8")
                || t.contains("pm7")
                || t.contains("pmic")
                || t.contains("mtktswmt")
                || t.contains("mtktsabb")
                || t.contains("mtktspmic")
                || t.contains("mtktsap")
                || t.contains("mtktspa")
                || t.contains("modem")
                || t.contains("aoss")
                || t.contains("wlan")
                || t.contains("little")
                || t.contains("big")
                || t.contains("prime"))
    }

    fn is_peripheral_or_pmic_zone(zone_type: &str) -> bool {
        let t = zone_type.to_lowercase();
        t.contains("pm660")
            || t.contains("pm8")
            || t.contains("pm7")
            || t.contains("pmic")
            || t.contains("mtktspmic")
            || t.contains("mtktsabb")
            || t.contains("mtktswmt")
            || t.contains("mtktspa")
            || t.contains("camera")
            || t.contains("video")
            || t.contains("modem")
            || t.contains("mdm")
            || t.contains("wlan")
    }

    /// Decides what millidegree Celsius trip point (if any) should be written for a zone trip node.
    /// Protects battery zones, PMIC/peripheral zones, and hardware critical/hot shutdown trips,
    /// prevents clamping silicon compute/core-isolate zones down to skin comfort limits (e.g. 52°C),
    /// and heals any previously poisoned CPU/GPU silicon trip points back up to `90000` (90.0°C).
    pub(crate) fn resolve_zone_trip_write(
        zone_type: &str,
        trip_type: &str,
        current_trip_mc: Option<i64>,
        requested_mc: i64,
    ) -> Option<i64> {
        if Self::is_battery_zone(zone_type) {
            return None;
        }
        let tp_lower = trip_type.trim().to_lowercase();
        if tp_lower == "critical" || tp_lower == "hot" {
            return None;
        }
        // Leave PMIC/modem/camera/peripheral zones strictly untouched so conservative/stable modes
        // never raise them blindly to 90°C nor lower them down to 46-52°C.
        if Self::is_peripheral_or_pmic_zone(zone_type) {
            return None;
        }
        if Self::is_silicon_compute_zone(zone_type) && requested_mc < Self::SAFE_SILICON_TRIP_FLOOR_MC {
            // Never clamp silicon/cpu-isolate zones below 90°C (accounting for 10°C step_wise hysteresis);
            // if a prior profile poisoned this trip point below 90°C, heal it back to 90000.
            return match current_trip_mc {
                Some(cur) if cur > 0 && cur < Self::SAFE_SILICON_TRIP_FLOOR_MC => {
                    Some(Self::SAFE_SILICON_TRIP_FLOOR_MC)
                }
                _ => None,
            };
        }
        Some(requested_mc)
    }

    /// Restores any silicon/CPU/GPU zone trip points that were previously clamped below 90°C
    /// (such as legacy `stable` mode writing 52000 to `cpuss-0-step` / `cpu-1-*-step`),
    /// preventing kernel `step_wise` hysteresis from trapping CPU cores in `isolate=1`.
    pub fn heal_silicon_trip_points() -> usize {
        let mut healed = 0usize;
        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            let Some(t_type) = Self::read_trimmed(format!("{}/type", tz_dir)) else {
                continue;
            };
            if !Self::is_silicon_compute_zone(&t_type) {
                continue;
            }
            for tid in 0..16 {
                let tp_path = format!("{}/trip_point_{}_temp", tz_dir, tid);
                let Some(cur_tp) = Self::read_trimmed(&tp_path).and_then(|s| s.parse::<i64>().ok()) else {
                    continue;
                };
                let tp_type = Self::read_trimmed(format!("{}/trip_point_{}_type", tz_dir, tid))
                    .unwrap_or_default();
                if let Some(target_mc) = Self::resolve_zone_trip_write(
                    &t_type,
                    &tp_type,
                    Some(cur_tp),
                    Self::SAFE_SILICON_TRIP_FLOOR_MC,
                ) {
                    if target_mc != cur_tp && Self::write_opt(&tp_path, target_mc.to_string()) {
                        healed += 1;
                    }
                }
            }
        }
        healed
    }

    /// Recovers stale thermal core isolation (e.g., multiple cores left at `isolate=1`)
    /// whenever no silicon thermal zone is genuinely overheating (`< 78°C`).
    pub fn recover_stale_cpu_isolation() {
        let mut isolated_count = 0usize;
        for i in 0..16 {
            let iso_path = format!("/sys/devices/system/cpu/cpu{}/isolate", i);
            if let Some(val) = Self::read_trimmed(&iso_path) {
                if val == "1" {
                    isolated_count += 1;
                }
            }
        }
        if isolated_count < 2 {
            return;
        }
        let mut max_silicon_mc = 0i64;
        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            if let Some(t_type) = Self::read_trimmed(format!("{}/type", tz_dir)) {
                if Self::is_silicon_compute_zone(&t_type) {
                    if let Some(temp_mc) = Self::read_trimmed(format!("{}/temp", tz_dir))
                        .and_then(|s| s.parse::<i64>().ok())
                    {
                        if temp_mc > max_silicon_mc && temp_mc < 120_000 {
                            max_silicon_mc = temp_mc;
                        }
                    }
                }
            }
        }
        if max_silicon_mc < Self::SILICON_RECOVERY_CEILING_MC {
            Self::un_isolate_all_cpus();
        }
    }

    /// Scans all thermal zones and cooling devices in /sys/class/thermal, returning a detailed JSON string.
    pub fn status_json() -> String {
        let mut out = String::new();
        out.push_str("{\"thermal_zones\":[");

        let mut tz_entries = Vec::new();
        for (id, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            let z_type = Self::read_trimmed(format!("{}/type", tz_dir)).unwrap_or_else(|| "unknown".to_string());
            let z_temp = Self::read_trimmed(format!("{}/temp", tz_dir))
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or(0);
            let z_mode = Self::read_trimmed(format!("{}/mode", tz_dir)).unwrap_or_else(|| "unknown".to_string());
            let is_batt = Self::is_battery_zone(&z_type);

            let mut trips = Vec::new();
            for tid in 0..16 {
                let tp_temp_path = format!("{}/trip_point_{}_temp", tz_dir, tid);
                let tp_type_path = format!("{}/trip_point_{}_type", tz_dir, tid);
                if let Some(t_val) = Self::read_trimmed(&tp_temp_path).and_then(|s| s.parse::<i64>().ok()) {
                    let t_type = Self::read_trimmed(&tp_type_path).unwrap_or_else(|| "unknown".to_string());
                    trips.push(format!("{{\"id\":{},\"type\":\"{}\",\"temp\":{}}}", tid, Self::json_escape(&t_type), t_val));
                }
            }

            tz_entries.push(format!(
                "{{\"id\":{},\"type\":\"{}\",\"temp\":{},\"temp_c\":{:.1},\"mode\":\"{}\",\"is_battery\":{},\"trip_points\":[{}]}}",
                id,
                Self::json_escape(&z_type),
                z_temp,
                z_temp as f64 / 1000.0,
                Self::json_escape(&z_mode),
                is_batt,
                trips.join(",")
            ));
        }

        out.push_str(&tz_entries.join(","));
        out.push_str("],\"cooling_devices\":[");

        let mut cdev_entries = Vec::new();
        for (id, cdev_dir) in Self::list_thermal_entries("cooling_device") {
            let c_type = Self::read_trimmed(format!("{}/type", cdev_dir)).unwrap_or_else(|| "unknown".to_string());
            let cur_state = Self::read_trimmed(format!("{}/cur_state", cdev_dir))
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or(0);
            let max_state = Self::read_trimmed(format!("{}/max_state", cdev_dir))
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or(0);

            cdev_entries.push(format!(
                "{{\"id\":{},\"type\":\"{}\",\"cur_state\":{},\"max_state\":{}}}",
                id, Self::json_escape(&c_type), cur_state, max_state
            ));
        }

        out.push_str(&cdev_entries.join(","));
        out.push(']');
        out.push('}');
        out
    }

    /// Un-isolates any thermal-isolated CPU cores, heals silicon trip floors, resets core cooling devices,
    /// and optionally restores physical hardware Fmax (`restore_fmax`).
    pub fn un_isolate_all_cpus() {
        Self::un_isolate_all_cpus_opt(true);
    }

    pub fn un_isolate_all_cpus_opt(restore_fmax: bool) {
        // 1. Heal poisoned silicon zone trip floors (>= 90°C) first so step_wise drops cooling targets cleanly
        Self::heal_silicon_trip_points();

        // 2. Clear cooling device min_state / cur_state clamps before clearing cpu/isolate sysfs
        for (id, _) in Self::list_thermal_entries("cooling_device") {
            let cdev_type_path = format!("/sys/class/thermal/cooling_device{}/type", id);
            if let Some(c_type) = Self::read_trimmed(&cdev_type_path) {
                let lower = c_type.to_lowercase();
                // CRITICAL SAFETY GUARD: NEVER touch sysrst, shutdown, or reset cooling devices!
                if lower.contains("sysrst") || lower.contains("shutdown") || lower.contains("rst") {
                    continue;
                }
                if lower.contains("isolate")
                    || lower.contains("thermal-cpufreq")
                    || lower.contains("battery")
                    || lower.contains("cpu_adaptive")
                    || lower.contains("adaptive")
                    || lower.contains("abcct")
                    || (lower.starts_with("cpu") && lower[3..].chars().all(|c| c.is_ascii_digit()))
                {
                    let min_state_path = format!("/sys/class/thermal/cooling_device{}/min_state", id);
                    if Path::new(&min_state_path).exists() {
                        Self::write_opt(&min_state_path, "0");
                    }
                    Self::write_opt(format!("/sys/class/thermal/cooling_device{}/cur_state", id), "0");
                }
            }
        }

        // 3. Un-isolate CPUs, ensure online=1, and restore physical hardware Fmax
        for i in 0..16 {
            let cpu_isolate = format!("/sys/devices/system/cpu/cpu{}/isolate", i);
            let cpu_online = format!("/sys/devices/system/cpu/cpu{}/online", i);
            if Path::new(&cpu_isolate).exists() {
                Self::write_opt(&cpu_isolate, "0");
            }
            if Path::new(&cpu_online).exists() {
                Self::write_opt(&cpu_online, "1");
            }

            // Restore full physical hardware Fmax dynamically unless preserving a ceiling (e.g. Powersave 60%)
            if restore_fmax {
                let max_info_path = format!("/sys/devices/system/cpu/cpu{}/cpufreq/cpuinfo_max_freq", i);
                let scaling_max_path = format!("/sys/devices/system/cpu/cpu{}/cpufreq/scaling_max_freq", i);
                if let Ok(info_max) = SysfsReader::read_trimmed(&max_info_path) {
                    if !info_max.is_empty() {
                        let cur_scaling_max = SysfsReader::read_trimmed(&scaling_max_path).unwrap_or_default();
                        if cur_scaling_max != info_max {
                            Self::write_opt(&scaling_max_path, &info_max);
                        }
                    }
                }
            }
        }
    }

    /// Neutralizes Qualcomm's premature 37°C software skin throttling zone (quiet-therm-step)
    /// and resets the cpufreq QoS clamp on Big cores.
    pub fn neutralize_quiet_therm() {
        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            if let Some(t_type) = Self::read_trimmed(format!("{}/type", tz_dir)) {
                let lower = t_type.to_lowercase();
                if lower.contains("quiet-therm-step") || lower.contains("skin-therm-step") {
                    // CRITICAL: NEVER set mode to "disabled"! Setting mode to "disabled" causes the kernel
                    // to read -274000 (-274°C), which trips JEITA cold charging protection and locks charging to 500mA!
                    // Keep mode "enabled" and elevate trip points to 75°C instead.
                    // Keep mode "enabled" and elevate trip points BEFORE switching policy to step_wise
                    // so step_wise releases any stale instance->target instead of freezing user_space at state 3+.
                    let _ = Self::write_opt(format!("{}/mode", tz_dir), "enabled");
                    let _ = Self::write_opt(format!("{}/trip_point_0_temp", tz_dir), "75000");
                    let _ = Self::write_opt(format!("{}/trip_point_1_temp", tz_dir), "75000");
                    let _ = Self::write_opt(format!("{}/policy", tz_dir), "step_wise");
                } else if lower.contains("quiet-therm") || lower.contains("skin-therm") {
                    let _ = Self::write_opt(format!("{}/mode", tz_dir), "enabled");
                }
            }
        }
        for (_, cdev_dir) in Self::list_thermal_entries("cooling_device") {
            if let Some(c_type) = Self::read_trimmed(format!("{}/type", cdev_dir)) {
                let lower = c_type.to_lowercase();
                if lower.contains("thermal-cpufreq") || lower.contains("cpu_adaptive") {
                    let cur = Self::read_trimmed(format!("{}/cur_state", cdev_dir))
                        .and_then(|s| s.parse::<i64>().ok())
                        .unwrap_or(0);
                    if cur > 0 {
                        let _ = Self::write_opt(format!("{}/cur_state", cdev_dir), "0");
                    }
                }
            }
        }
    }

    /// Dynamically toggles MTK PPM thermal/power-budget policies by name (supports Helio & Dimensity layouts).
    fn set_ppm_thermal_policies(enable: bool) {
        let p_path = Path::new("/proc/ppm/policy_status");
        if !p_path.exists() {
            return;
        }
        let val = if enable { "1" } else { "0" };
        if let Ok(content) = std::fs::read_to_string(p_path) {
            let mut wrote = false;
            for name in ["PPM_POLICY_PWR_THRO", "PPM_POLICY_THERMAL", "PPM_POLICY_DLPT"] {
                if let Some(idx) = Self::parse_ppm_policy_index(&content, name) {
                    Self::write_opt(p_path, format!("{} {}", idx, val));
                    wrote = true;
                }
            }
            if wrote {
                return;
            }
        }
        for idx in [3, 4, 5] {
            Self::write_opt(p_path, format!("{} {}", idx, val));
        }
    }

    /// Freezes aggressive OEM user-space thermal/game throttlers with SIGSTOP (HAL daemons are NEVER touched).
    pub fn freeze_oem_throttlers() {
        let (vendor, _) = crate::hardware::detector::ScoreBoard::evaluate();
        // NEVER freeze thermal-engine / thermal-hal! Freezing Thermal HAL IPC freezes system_server / SystemUI.
        let targets: &[&str] = &[
            "mi_thermald",
            "ituxd",
            "thermalloadalgod",
            "horae",
            "tr_thermal",
            "com.samsung.android.game.gos",
            "com.xiaomi.joyose",
            "com.oplus.battery",
            "com.coloros.oppoguardelf",
            "com.oplus.athena",
            "com.vivo.pem",
            "com.iqoo.powersaving",
            "com.transsion.powercenter",
            "com.transsion.thermal",
            "com.transsion.gameassistant",
            "iomanager",
        ];
        crate::hardware::ChargingRegulator::signal_processes(targets, true);
        if vendor == crate::hardware::Vendor::Qualcomm {
            crate::hardware::ChargingRegulator::signal_processes(&["thermal-engine", "thermal-engine-v2"], false);
        }
        let _ = Command::new("cmd").args(&["thermalservice", "override-status", "0"]).output();
        Self::un_isolate_all_cpus();
    }

    /// Unfreezes OEM thermal daemons with SIGCONT.
    pub fn unfreeze_oem_throttlers() {
        Self::unfreeze_oem_throttlers_opt(true);
    }

    pub fn unfreeze_oem_throttlers_opt(restore_fmax: bool) {
        const TARGETS: &[&str] = &[
            "mi_thermald",
            "thermal-engine",
            "thermal-engine-v2",
            "ituxd",
            "thermalloadalgod",
            "horae",
            "tr_thermal",
            "com.samsung.android.game.gos",
            "com.xiaomi.joyose",
            "com.oplus.battery",
            "com.coloros.oppoguardelf",
            "com.oplus.athena",
            "com.vivo.pem",
            "com.iqoo.powersaving",
            "com.transsion.powercenter",
            "com.transsion.thermal",
            "com.transsion.gameassistant",
            "iomanager",
        ];
        crate::hardware::ChargingRegulator::signal_processes(TARGETS, false);
        let _ = Command::new("cmd").args(&["thermalservice", "reset"]).output();
        Self::un_isolate_all_cpus_opt(restore_fmax);
    }

    #[inline]
    pub(crate) fn should_skip_restore_during_hyper(name_lower: &str, hyper_charging: bool) -> bool {
        hyper_charging
            && (name_lower.contains("battery")
                || name_lower.contains("bms")
                || name_lower.contains("bcct")
                || name_lower.contains("chg"))
    }

    const TZ_BASELINE_DIR: &'static str = "/dev/lynx_thermal_zone_baseline";

    fn capture_thermal_zone_baseline_once() {
        let base = Path::new(Self::TZ_BASELINE_DIR);
        let persist = Path::new(Self::PERSISTENT_TZ_BASELINE_PATH);
        if base.exists() && persist.exists() {
            return;
        }
        let _ = std::fs::create_dir_all(base);
        let mut entries_json = Vec::new();
        for (id, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            for attr in &[
                "mode", "policy",
                "trip_point_0_temp", "trip_point_1_temp", "trip_point_2_temp", "trip_point_3_temp",
                "trip_point_4_temp", "trip_point_5_temp", "trip_point_6_temp", "trip_point_7_temp",
                "trip_point_8_temp", "trip_point_9_temp", "trip_point_10_temp", "trip_point_11_temp",
                "trip_point_12_temp", "trip_point_13_temp", "trip_point_14_temp", "trip_point_15_temp",
            ] {
                let src = format!("{}/{}", tz_dir, attr);
                if let Some(val) = Self::read_trimmed(&src) {
                    let key = format!("tz{}.{}", id, attr);
                    let dev_file = base.join(&key);
                    if !dev_file.exists() {
                        let _ = std::fs::write(&dev_file, &val);
                    }
                    let effective_val = Self::read_trimmed(&dev_file).unwrap_or(val);
                    entries_json.push(format!(
                        "\"{}\":\"{}\"",
                        Self::json_escape(&key),
                        Self::json_escape(&effective_val)
                    ));
                }
            }
        }
        if !persist.exists() && !entries_json.is_empty() {
            if let Some(parent) = persist.parent() {
                let _ = std::fs::create_dir_all(parent);
                #[cfg(unix)]
                {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = std::fs::set_permissions(parent, std::fs::Permissions::from_mode(0o700));
                }
            }
            let payload = format!("{{\"nodes\":{{{}}}}}\n", entries_json.join(","));
            let _ = std::fs::write(persist, payload);
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(persist, std::fs::Permissions::from_mode(0o600));
            }
        }
    }

    fn read_persistent_baseline_map() -> std::collections::HashMap<String, String> {
        let mut map = std::collections::HashMap::new();
        let Ok(raw) = std::fs::read_to_string(Self::PERSISTENT_TZ_BASELINE_PATH) else {
            return map;
        };
        let Some(start) = raw.find("\"nodes\":{") else {
            return map;
        };
        let body = &raw[start + 9..];
        let Some(end) = body.find('}') else {
            return map;
        };
        for pair in body[..end].split(',') {
            if let Some((k, v)) = pair.split_once(':') {
                let key = k.trim().trim_matches('"');
                let val = v.trim().trim_matches('"');
                if !key.is_empty() && !val.is_empty() {
                    map.insert(key.to_string(), val.to_string());
                }
            }
        }
        map
    }

    fn restore_thermal_zone_baseline_if_saved(hyper_charging: bool) -> bool {
        let base = Path::new(Self::TZ_BASELINE_DIR);
        let persist_map = if !base.exists() {
            Self::read_persistent_baseline_map()
        } else {
            std::collections::HashMap::new()
        };
        if !base.exists() && persist_map.is_empty() {
            return false;
        }
        let mut restored_any = false;
        for (id, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            let skip = Self::read_trimmed(format!("{}/type", tz_dir))
                .map(|t| Self::should_skip_restore_during_hyper(&t.to_lowercase(), hyper_charging))
                .unwrap_or(false);
            if skip {
                continue;
            }
            for attr in &[
                "trip_point_0_temp", "trip_point_1_temp", "trip_point_2_temp", "trip_point_3_temp",
                "trip_point_4_temp", "trip_point_5_temp", "trip_point_6_temp", "trip_point_7_temp",
                "trip_point_8_temp", "trip_point_9_temp", "trip_point_10_temp", "trip_point_11_temp",
                "trip_point_12_temp", "trip_point_13_temp", "trip_point_14_temp", "trip_point_15_temp",
                "policy", "mode",
            ] {
                let key = format!("tz{}.{}", id, attr);
                let val_opt = std::fs::read_to_string(base.join(&key))
                    .ok()
                    .or_else(|| persist_map.get(&key).cloned());
                if let Some(val) = val_opt {
                    let v = val.trim();
                    if !v.is_empty() {
                        let _ = Self::write_opt(format!("{}/{}", tz_dir, attr), v);
                        restored_any = true;
                    }
                }
            }
        }
        restored_any
    }

    fn restore_thermal_protections(hyper_charging: bool, restore_fmax: bool) {
        if hyper_charging {
            // Keep charging throttlers (mi_thermald, joyose, ituxd, thermalloadalgod) paused
            // while Hyper Charge is actively plugged in, even when CPU profile switches to balance/powersave.
            crate::hardware::ChargingRegulator::signal_processes(
                &["thermal-engine", "thermal-engine-v2", "iomanager"],
                false,
            );
            let _ = std::process::Command::new("cmd")
                .args(["thermalservice", "reset"])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
            Self::un_isolate_all_cpus_opt(restore_fmax);
        } else {
            Self::unfreeze_oem_throttlers_opt(restore_fmax);
        }

        // Restore PPM (MTK dynamic index lookup)
        Self::set_ppm_thermal_policies(true);
        Self::write_opt("/proc/ppm/cpi/cpi_enabled", "1");
        Self::write_opt(crate::hardware::mtk::MtkHardware::CPUFREQ_IMAX_THERMAL_PROTECT, "1");
        crate::hardware::mtk::MtkHardware::restore_orig_imax();
        if !hyper_charging {
            Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER, "0");
        }
        crate::hardware::mtk::MtkHardware::restore_orig_gpu_max_khz();

        // Restore GPU limits (MTK v1 & v2)
        if Path::new("/proc/gpufreq/gpufreq_limit_table").exists() {
            for id in 3..=7 {
                Self::write_opt("/proc/gpufreq/gpufreq_limit_table", format!("{} 1 1", id));
            }
        }
        Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_thermal_protect 0");
        Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_pbm_limited 0");
        Self::write_opt("/sys/module/fbt_cpu/parameters/thrm_limit_cpu", "1");
        Self::write_opt("/sys/kernel/fpsgo/fbt/thrm_limit_cpu", "1");
        Self::write_opt("/sys/kernel/eara_thermal/enable", "1");

        // Restore KGSL & msm_thermal (QCOM)
        Self::write_opt("/sys/class/kgsl/kgsl-3d0/throttling", "1");
        Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
        Self::write_opt("/sys/module/msm_thermal/parameters/enabled", "Y");
        Self::write_opt("/sys/module/msm_thermal/core_control/enabled", "1");

        // Re-enable thermal zone modes (skip battery charging zones while Hyper Charge is active)
        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            let skip = Self::read_trimmed(format!("{}/type", tz_dir))
                .map(|t| Self::should_skip_restore_during_hyper(&t.to_lowercase(), hyper_charging))
                .unwrap_or(false);
            if !skip {
                Self::write_opt(format!("{}/mode", tz_dir), "enabled");
            }
        }

        // Reset cooling devices (CRITICAL: NEVER touch sysrst/shutdown/rst kernel reset devices!)
        for (_, cdev_dir) in Self::list_thermal_entries("cooling_device") {
            let ctype = Self::read_trimmed(format!("{}/type", cdev_dir))
                .unwrap_or_default()
                .to_lowercase();
            if ctype.contains("sysrst") || ctype.contains("shutdown") || ctype.contains("rst") {
                continue;
            }
            let skip = Self::should_skip_restore_during_hyper(&ctype, hyper_charging);
            if !skip {
                Self::write_opt(format!("{}/cur_state", cdev_dir), "0");
            }
        }
        Self::un_isolate_all_cpus_opt(restore_fmax);
    }

    /// Applies thermal mode (conservative, balanced, stable, gaming, extreme, bypass).
    pub fn set_mode(mode: &str) -> String {
        // Always capture the OEM thermal zone baseline before any mode mutates trip points or mode flags.
        Self::capture_thermal_zone_baseline_once();
        let m = mode.trim().to_lowercase();
        match m.as_str() {
            "conservative" | "balanced" | "default" | "default_oem" | "restore" => {
                let hyper_charging = crate::hardware::ChargingRegulator::is_hyper_charging_active();
                let restore_fmax = m != "conservative";
                Self::restore_thermal_protections(hyper_charging, restore_fmax);

                if m == "conservative" {
                    Self::set_limit_raw(46_000);
                } else {
                    let restored_baseline = Self::restore_thermal_zone_baseline_if_saved(hyper_charging);
                    if !restored_baseline {
                        let fallback_limit = ConfigStore::get("thermal.custom_temp_limit_c")
                            .and_then(|s| s.parse::<i32>().ok())
                            .unwrap_or(52)
                            .clamp(40, 65);
                        Self::set_limit_raw((fallback_limit as i64) * 1000);
                    }
                }

                "Thermal mode restored to OEM Baseline / Balanced.".to_string()
            }

            "stable" | "thermal_stable" => {
                let hyper_charging = crate::hardware::ChargingRegulator::is_hyper_charging_active();
                Self::restore_thermal_protections(hyper_charging, true);

                // Calibrate non-battery zones to user's configured temperature limit (default 50°C)
                let custom_limit = ConfigStore::get("thermal.custom_temp_limit_c")
                    .and_then(|s| s.parse::<i32>().ok())
                    .unwrap_or(50)
                    .clamp(40, 95);
                Self::set_limit(custom_limit);

                format!("Thermal mode configured to Thermal Stable ({}°C calibrated curve).", custom_limit)
            }

            "gaming" | "hardware_safety_dominant" | "dominant" | "performance" => {
                Self::freeze_oem_throttlers();

                // Software Throttling Stripped (MTK)
                Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER, "1");
                crate::hardware::mtk::MtkHardware::capture_and_disable_imax();
                Self::write_opt(crate::hardware::mtk::MtkHardware::CPUFREQ_IMAX_THERMAL_PROTECT, "0");
                if Path::new(crate::hardware::mtk::MtkHardware::LYNX_GPU_MAX_KHZ).exists() {
                    let (v, _) = crate::hardware::detector::ScoreBoard::evaluate();
                    let gpu = crate::hardware::capability::HardwareCapability::resolve_gpu(v);
                    if let Some(opp) = crate::hardware::mtk::MtkHardware::resolve_verified_peak_opp(&gpu) {
                        let base_khz = crate::hardware::mtk::MtkHardware::capture_orig_gpu_max_khz().unwrap_or(opp.freq_khz);
                        Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_GPU_MAX_KHZ, opp.freq_khz.max(base_khz).to_string());
                    }
                }
                Self::set_ppm_thermal_policies(false);
                Self::write_opt("/proc/ppm/cpi/cpi_enabled", "0");

                if Path::new("/proc/gpufreq/gpufreq_limit_table").exists() {
                    for id in 3..=7 {
                        Self::write_opt("/proc/gpufreq/gpufreq_limit_table", format!("{} 0 0", id));
                    }
                }
                Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_thermal_protect 1");
                Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_pbm_limited 1");
                Self::write_opt("/sys/module/fbt_cpu/parameters/thrm_limit_cpu", "0");
                Self::write_opt("/sys/kernel/fpsgo/fbt/thrm_limit_cpu", "0");
                Self::write_opt("/sys/kernel/eara_thermal/enable", "0");

                // KGSL (QCOM)
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/throttling", "0");
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
                Self::write_opt("/sys/module/msm_thermal/parameters/enabled", "0");
                Self::write_opt("/sys/module/msm_thermal/core_control/enabled", "0");

                // Neutralize quiet-therm/skin-therm first, then elevate non-battery zones to 75°C (75000)
                Self::neutralize_quiet_therm();
                Self::set_limit_raw(75000);

                "Thermal mode configured to Hardware Safety Dominant (Gaming, 75°C limits).".to_string()
            }

            "extreme" | "bypass" => {
                Self::freeze_oem_throttlers();

                // Maximum bypass for extreme benchmarks/gaming
                Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_THERMAL_SILENCER, "1");
                crate::hardware::mtk::MtkHardware::capture_and_disable_imax();
                Self::write_opt(crate::hardware::mtk::MtkHardware::CPUFREQ_IMAX_THERMAL_PROTECT, "0");
                if Path::new(crate::hardware::mtk::MtkHardware::LYNX_GPU_MAX_KHZ).exists() {
                    let (v, _) = crate::hardware::detector::ScoreBoard::evaluate();
                    let gpu = crate::hardware::capability::HardwareCapability::resolve_gpu(v);
                    if let Some(opp) = crate::hardware::mtk::MtkHardware::resolve_verified_peak_opp(&gpu) {
                        let base_khz = crate::hardware::mtk::MtkHardware::capture_orig_gpu_max_khz().unwrap_or(opp.freq_khz);
                        Self::write_opt(crate::hardware::mtk::MtkHardware::LYNX_GPU_MAX_KHZ, opp.freq_khz.max(base_khz).to_string());
                    }
                }
                Self::set_ppm_thermal_policies(false);
                Self::write_opt("/proc/ppm/cpi/cpi_enabled", "0");

                // Unthrottle MediaTek GPU & FPSGO limits
                if Path::new("/proc/gpufreq/gpufreq_limit_table").exists() {
                    for id in 3..=7 {
                        Self::write_opt("/proc/gpufreq/gpufreq_limit_table", format!("{} 0 0", id));
                    }
                }
                Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_thermal_protect 1");
                Self::write_opt("/proc/gpufreqv2/gpufreq_power_limited", "ignore_pbm_limited 1");
                Self::write_opt("/sys/module/fbt_cpu/parameters/thrm_limit_cpu", "0");
                Self::write_opt("/sys/kernel/fpsgo/fbt/thrm_limit_cpu", "0");
                Self::write_opt("/sys/kernel/eara_thermal/enable", "0");

                Self::write_opt("/sys/class/kgsl/kgsl-3d0/throttling", "0");
                Self::write_opt("/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel", "0");
                Self::write_opt("/sys/module/msm_thermal/parameters/enabled", "0");
                Self::write_opt("/sys/module/msm_thermal/core_control/enabled", "0");

                // Neutralize quiet-therm/skin-therm first, then elevate non-battery trip points to 85°C (85000)
                // while keeping thermal zone modes enabled so critical hardware shutdown remains armed.
                Self::neutralize_quiet_therm();
                Self::set_limit_raw(85000);

                "Thermal mode configured to Extreme Bypass (85°C limits, zones kept armed for hardware safety).".to_string()
            }

            unknown => format!("Error: Unknown thermal mode '{}'. Valid: conservative, stable, gaming, extreme.", unknown),
        }
    }

    fn set_limit_raw(milli_c: i64) -> usize {
        let mut modified = 0;

        for (_, tz_dir) in Self::list_thermal_entries("thermal_zone") {
            // Skip disabled/dummy zones reporting uninitialized negative readings (e.g. -273000)
            if let Some(cur_temp) = Self::read_trimmed(format!("{}/temp", tz_dir))
                .and_then(|s| s.parse::<i64>().ok())
            {
                if cur_temp < 0 {
                    continue;
                }
            }

            let t_type = Self::read_trimmed(format!("{}/type", tz_dir)).unwrap_or_default();
            if Self::is_battery_zone(&t_type) {
                // NEVER tamper with battery / charger thermal safety
                continue;
            }

            for tid in 0..16 {
                let tp_path = format!("{}/trip_point_{}_temp", tz_dir, tid);
                if !Path::new(&tp_path).exists() {
                    continue;
                }
                let cur_tp = Self::read_trimmed(&tp_path).and_then(|s| s.parse::<i64>().ok());
                let tp_type = Self::read_trimmed(format!("{}/trip_point_{}_type", tz_dir, tid))
                    .unwrap_or_default();
                if let Some(target_mc) =
                    Self::resolve_zone_trip_write(&t_type, &tp_type, cur_tp, milli_c)
                {
                    if cur_tp != Some(target_mc) && Self::write_opt(&tp_path, target_mc.to_string()) {
                        modified += 1;
                    }
                }
            }
        }
        modified
    }

    /// Sets custom trip point temperature limit on eligible non-silicon skin zones
    /// while shielding silicon CPU/GPU trip floors and recovering stale core isolation.
    pub fn set_limit(temp_c: i32) -> String {
        let clamped = temp_c.clamp(40, 95);
        let milli_c = (clamped as i64) * 1000;
        let count = Self::set_limit_raw(milli_c);
        Self::recover_stale_cpu_isolation();
        if count == 0 {
            format!("Error: No writable thermal trip points were updated for {}°C.", clamped)
        } else {
            format!("Successfully updated {} trip points to {}°C across active SoC thermal zones.", count, clamped)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn silicon_zone_classifier_protects_cpu_gpu_pmic_and_allows_skin_zones() {
        for z in [
            "cpuss-0-step",
            "cpu-1-0-step",
            "cpu-1-3-step",
            "gpu-step",
            "pm660-tz",
            "mpm-lowf",
            "camera-lowf",
        ] {
            assert!(ThermalController::is_silicon_compute_zone(z), "expected silicon zone: {}", z);
        }
        for z in [
            "quiet-therm-step",
            "quiet-therm-adc",
            "pa-therm0-step",
            "msm-therm-step",
            "xo-therm-step",
            "mtktsbts",
            "panel",
            "backlight",
            "battery",
            "bms",
        ] {
            assert!(!ThermalController::is_silicon_compute_zone(z), "unexpected silicon classification: {}", z);
        }
    }

    #[test]
    fn resolve_zone_trip_write_protects_silicon_from_stable_52c_and_heals_poisoned_trips() {
        // Skin passive zone accepts 52°C
        assert_eq!(
            ThermalController::resolve_zone_trip_write("quiet-therm-step", "passive", Some(46_000), 52_000),
            Some(52_000)
        );
        // Healthy silicon zone at 95°C must NOT be lowered to 52°C
        assert_eq!(
            ThermalController::resolve_zone_trip_write("cpu-1-0-step", "passive", Some(95_000), 52_000),
            None
        );
        // Poisoned silicon zone stuck at 52°C or 75°C must heal to 90°C floor
        assert_eq!(
            ThermalController::resolve_zone_trip_write("cpuss-0-step", "passive", Some(52_000), 52_000),
            Some(90_000)
        );
        assert_eq!(
            ThermalController::resolve_zone_trip_write("cpu-1-1-step", "passive", Some(75_000), 52_000),
            Some(90_000)
        );
        // Critical / hot shutdown trips and battery zones are strictly untouchable
        assert_eq!(
            ThermalController::resolve_zone_trip_write("cpu-1-0-step", "critical", Some(52_000), 90_000),
            None
        );
        assert_eq!(
            ThermalController::resolve_zone_trip_write("quiet-therm-step", "hot", Some(60_000), 52_000),
            None
        );
        assert_eq!(
            ThermalController::resolve_zone_trip_write("battery", "passive", Some(45_000), 80_000),
            None
        );
        assert_eq!(
            ThermalController::resolve_zone_trip_write("bms", "passive", Some(45_000), 52_000),
            None
        );
    }

    #[test]
    fn ppm_policy_index_parser_is_dynamic_and_zero_hardcoded() {
        let sample = "\
[0] PPM_POLICY_PTPOD: enabled
[3] PPM_POLICY_PWR_THRO: enabled
[4] PPM_POLICY_THERMAL: enabled
[5] PPM_POLICY_DLPT: enabled
[7] PPM_POLICY_USER_LIMIT: enabled
";
        assert_eq!(ThermalController::parse_ppm_policy_index(sample, "PPM_POLICY_THERMAL"), Some(4));
        assert_eq!(ThermalController::parse_ppm_policy_index(sample, "PPM_POLICY_PWR_THRO"), Some(3));
        assert_eq!(ThermalController::parse_ppm_policy_index(sample, "PPM_POLICY_MISSING"), None);
    }

    #[test]
    fn cold_boot_thermal_burst_respects_60s_timer_and_all_safety_guardrails() {
        // Safe inside 60s window
        assert_eq!(
            ThermalController::boot_burst_should_restore(1030, 1060, 37.5, 68.0, true, "balance", false),
            None
        );
        // Expires cleanly at 60s
        assert_eq!(
            ThermalController::boot_burst_should_restore(1060, 1060, 37.5, 68.0, true, "balance", false),
            Some("expired_60s")
        );
        // Immediate thermal guard on battery >= 42°C
        assert_eq!(
            ThermalController::boot_burst_should_restore(1020, 1060, 42.0, 68.0, true, "balance", false),
            Some("thermal_guard_batt")
        );
        // Immediate thermal guard on SoC >= 82°C
        assert_eq!(
            ThermalController::boot_burst_should_restore(1020, 1060, 38.0, 82.5, true, "balance", false),
            Some("thermal_guard_soc")
        );
        // Restores on screen off or powersave
        assert_eq!(
            ThermalController::boot_burst_should_restore(1020, 1060, 36.0, 60.0, false, "balance", false),
            Some("screen_off")
        );
        assert_eq!(
            ThermalController::boot_burst_should_restore(1020, 1060, 36.0, 60.0, true, "powersave", false),
            Some("powersave_profile")
        );
        // Hands off cleanly without killing active game thermal policy
        assert_eq!(
            ThermalController::boot_burst_should_restore(1020, 1060, 39.0, 75.0, true, "performance", true),
            Some("handoff_game")
        );
    }

    #[test]
    fn hyper_charging_shields_battery_zones_and_coolers_during_profile_restore() {
        assert!(ThermalController::should_skip_restore_during_hyper("battery", true));
        assert!(ThermalController::should_skip_restore_during_hyper("bms", true));
        assert!(ThermalController::should_skip_restore_during_hyper("mtk-bcct-0", true));
        assert!(ThermalController::should_skip_restore_during_hyper("charger-chg", true));
        assert!(!ThermalController::should_skip_restore_during_hyper("cpu-1-0-step", true));
        assert!(!ThermalController::should_skip_restore_during_hyper("battery", false));
    }

    #[test]
    fn cold_boot_swappiness_target_shields_classic_lru_and_low_ram_without_harming_no_zram() {
        use crate::hardware::{capability::BlockDeviceType, DeviceTier};

        let ufs8g_classic = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, false, true);
        let rn7_classic = DeviceTier::classify_with_vm_caps(3663, Some(BlockDeviceType::Emmc), false, false, false, true);
        let ufs8g_mglru = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, true, true);
        let no_zram = rn7_classic.with_zram(false);

        assert_eq!(ThermalController::cold_boot_swappiness_target(&ufs8g_classic), 60);
        assert_eq!(ThermalController::cold_boot_swappiness_target(&rn7_classic), 100);
        assert_eq!(ThermalController::cold_boot_swappiness_target(&ufs8g_mglru), 40);
        assert_eq!(ThermalController::cold_boot_swappiness_target(&no_zram), 10);
    }
}
