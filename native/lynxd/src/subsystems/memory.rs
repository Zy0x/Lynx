use std::fmt::Write as FmtWrite;
use std::path::Path;
use std::process::Command;

extern "C" {
    fn kill(pid: i32, sig: i32) -> i32;
}

use crate::daemon::foreground::rules::{AppCategory, ForegroundApp};
use crate::hardware::capability::HardwareCapability;
use crate::state::ConfigStore;
use crate::subsystems::tui::{is_english, ui};
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};
use crate::Logger;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct LmkdPolicy {
    pub kill_heaviest_task: &'static str,
    pub kill_timeout_ms: &'static str,
    pub swap_free_low_percentage: &'static str,
    pub psi_partial_stall_ms: &'static str,
    pub psi_complete_stall_ms: &'static str,
    pub thrashing_limit: &'static str,
    pub thrashing_limit_decay: &'static str,
}

pub struct MemoryController;

impl MemoryController {
    fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) {
        let p = path.as_ref();
        if p.exists() {
            let _ = SysfsWriter::write(p, val, WriteMode::ForcePermission);
        }
    }

    /// Universal RAM-tiered LMKD policy balancing daily app retention against low-RAM OOM safety.
    /// Guarantees `0 < psi_partial_stall_ms < psi_complete_stall_ms < 1000` (AOSP `PSI_WINDOW_SIZE_MS`).
    pub fn lmkd_policy_for_ram(total_ram_mb: u64) -> LmkdPolicy {
        if total_ram_mb <= 3500 {
            LmkdPolicy {
                kill_heaviest_task: if total_ram_mb <= 2500 { "true" } else { "false" },
                kill_timeout_ms: "100",
                swap_free_low_percentage: "10",
                psi_partial_stall_ms: "200",
                psi_complete_stall_ms: "700",
                thrashing_limit: "100",
                thrashing_limit_decay: "10",
            }
        } else if total_ram_mb <= 4500 {
            LmkdPolicy {
                kill_heaviest_task: "false",
                kill_timeout_ms: "100",
                swap_free_low_percentage: "10",
                psi_partial_stall_ms: "150",
                psi_complete_stall_ms: "700",
                thrashing_limit: "100",
                thrashing_limit_decay: "10",
            }
        } else if total_ram_mb <= 6500 {
            LmkdPolicy {
                kill_heaviest_task: "false",
                kill_timeout_ms: "100",
                swap_free_low_percentage: "12",
                psi_partial_stall_ms: "120",
                psi_complete_stall_ms: "800",
                thrashing_limit: "125",
                thrashing_limit_decay: "10",
            }
        } else if total_ram_mb <= 10500 {
            LmkdPolicy {
                kill_heaviest_task: "false",
                kill_timeout_ms: "100",
                swap_free_low_percentage: "10",
                psi_partial_stall_ms: "150",
                psi_complete_stall_ms: "850",
                thrashing_limit: "150",
                thrashing_limit_decay: "10",
            }
        } else {
            LmkdPolicy {
                kill_heaviest_task: "false",
                kill_timeout_ms: "100",
                swap_free_low_percentage: "8",
                psi_partial_stall_ms: "180",
                psi_complete_stall_ms: "900",
                thrashing_limit: "200",
                thrashing_limit_decay: "10",
            }
        }
    }

    /// Detects whether Android cgroup v2 freezer is available/enabled so frozen cached apps cost 0% CPU.
    pub fn detect_cgroup_freezer() -> bool {
        if Path::new("/sys/fs/cgroup/uid_0/cgroup.freeze").exists() {
            return true;
        }
        let getprop_bin = if Path::new("/system/bin/getprop").exists() { "/system/bin/getprop" } else { "getprop" };
        if let Ok(out) = Command::new(getprop_bin).arg("ro.product.freezer").output() {
            let s = String::from_utf8_lossy(&out.stdout).trim().to_ascii_lowercase();
            if s == "true" || s == "1" {
                return true;
            }
        }
        let devcfg_bin = if Path::new("/system/bin/device_config").exists() { "/system/bin/device_config" } else { "device_config" };
        if let Ok(out) = Command::new(devcfg_bin)
            .args(["get", "activity_manager_native_boot", "use_freezer"])
            .output()
        {
            let s = String::from_utf8_lossy(&out.stdout).trim().to_ascii_lowercase();
            if s == "true" || s == "1" {
                return true;
            }
        }
        false
    }

    /// Returns whether MGLRU is enabled in `config.json` (defaults to `true` when unset).
    pub fn is_mglru_enabled_by_user() -> bool {
        !ConfigStore::get("memory.mglru_enabled")
            .map(|v| v.trim().eq_ignore_ascii_case("false") || v.trim() == "0")
            .unwrap_or(false)
    }

    /// Resolves effective swappiness honoring `memory.swappiness_custom` and strictly scoped
    /// `memory.swappiness` (never shadowed by `overclock.swappiness`, allowing `0..=200`).
    pub fn resolve_effective_swappiness(default_swap: u32) -> u32 {
        let custom = ConfigStore::get("memory.swappiness_custom")
            .is_some_and(|v| v.trim().eq_ignore_ascii_case("true") || v.trim() == "1");
        if !custom {
            return default_swap;
        }
        ConfigStore::get("memory.swappiness")
            .and_then(|v| v.trim().parse::<u32>().ok())
            .filter(|&n| n <= 200)
            .unwrap_or(default_swap)
    }

    /// Enables Linux MGLRU across bitmask (`7` -> full 0x0007) and boolean (`y`) kernels.
    /// Honors explicit user opt-out in `config.json` (`memory.mglru_enabled == false`).
    pub fn enable_mglru() {
        if !Self::is_mglru_enabled_by_user() {
            return;
        }
        let p = Path::new("/sys/kernel/mm/lru_gen/enabled");
        if p.exists()
            && SysfsWriter::write(p, "7", WriteMode::ForcePermission).is_err()
        {
            let _ = SysfsWriter::write(p, "y", WriteMode::ForcePermission);
        }
    }

    pub fn detect_android_sdk() -> u32 {
        static CACHED_SDK: std::sync::OnceLock<u32> = std::sync::OnceLock::new();
        *CACHED_SDK.get_or_init(|| {
            let getprop_bin = if Path::new("/system/bin/getprop").exists() { "/system/bin/getprop" } else { "getprop" };
            Command::new(getprop_bin)
                .arg("ro.build.version.sdk")
                .output()
                .ok()
                .and_then(|o| String::from_utf8_lossy(&o.stdout).trim().parse::<u32>().ok())
                .unwrap_or(30)
        })
    }

    /// Freezer-aware, SDK-aware & RAM-proportional cached process cap across Android 10-15 & all OEMs.
    pub fn cached_process_cap_for_tier_sdk(
        total_ram_mb: u64,
        has_freezer: bool,
        sdk_version: u32,
    ) -> &'static str {
        if total_ram_mb <= 4500 && sdk_version >= 34 {
            if total_ram_mb <= 3500 || !has_freezer {
                "14"
            } else {
                "16"
            }
        } else {
            Self::cached_process_cap_for_tier(total_ram_mb, has_freezer)
        }
    }

    pub(crate) fn dalvik_heap_tier_for_ram(
        total_ram_mb: u64,
    ) -> (&'static str, &'static str, &'static str, &'static str, &'static str) {
        if total_ram_mb <= 4500 {
            ("192m", "512m", "8m", "4m", "16m")
        } else if total_ram_mb <= 6500 {
            ("256m", "640m", "16m", "8m", "32m")
        } else if total_ram_mb <= 10500 {
            ("384m", "768m", "24m", "16m", "48m")
        } else {
            ("512m", "1024m", "32m", "24m", "64m")
        }
    }

    pub(crate) fn early_boot_art_resetprops(
        total_ram_mb: u64,
        is_emmc: bool,
        bg_dex_cpus: &str,
        bg_dex_threads: usize,
    ) -> Vec<(&'static str, String)> {
        if total_ram_mb == 0 {
            return Vec::new();
        }
        // Mid/High-RAM UFS devices: keep heapgrowthlimit, dex2oat-Xmx, and background-dex2oat unrestricted,
        // while bounding GSI madvise prefetch caps (32M/32M/64M) to prevent page-cache storms & Normal-zone fragmentation.
        if total_ram_mb > 4500 && !is_emmc {
            return vec![
                ("dalvik.vm.madvise.odexfile.size", "33554432".to_string()),
                ("dalvik.vm.madvise.vdexfile.size", "33554432".to_string()),
                ("dalvik.vm.madvise.artfile.size", "67108864".to_string()),
            ];
        }
        let mut props: Vec<(&'static str, String)> = Vec::new();
        if total_ram_mb <= 4500 {
            props.push(("dalvik.vm.heapgrowthlimit", "192m".to_string()));
            props.push(("dalvik.vm.heapsize", "512m".to_string()));
            props.push(("dalvik.vm.heapstartsize", "8m".to_string()));
            props.push(("dalvik.vm.heapmaxfree", "16m".to_string()));
            props.push(("dalvik.vm.dex2oat-Xmx", "256m".to_string()));
        } else {
            props.push(("dalvik.vm.dex2oat-Xmx", "384m".to_string()));
        }
        let odex_vdex_limit = if total_ram_mb <= 4500 {
            "16777216"
        } else {
            "33554432"
        };
        props.push(("dalvik.vm.madvise.odexfile.size", odex_vdex_limit.to_string()));
        props.push(("dalvik.vm.madvise.vdexfile.size", odex_vdex_limit.to_string()));
        props.push(("dalvik.vm.madvise.artfile.size", "33554432".to_string()));
        props.push((
            "dalvik.vm.background-dex2oat-threads",
            bg_dex_threads.clamp(2, 4).to_string(),
        ));
        let clean_cpus: String = bg_dex_cpus
            .chars()
            .filter(|c| c.is_ascii_digit() || *c == ',' || *c == '-')
            .collect();
        if !clean_cpus.is_empty() {
            props.push(("dalvik.vm.background-dex2oat-cpu-set", clean_cpus));
        }
        props
    }

    /// Runs before Zygote starts (invoked from `post-fs-data.sh`) so ART madvise prefetch limits,
    /// heapgrowthlimit, and background-dex2oat CPU/RAM caps take effect for Zygote & system_server.
    pub fn apply_early_boot_art_props() -> String {
        let cap = HardwareCapability::resolve();
        let tier = crate::hardware::DeviceTier::detect(&cap);
        let mut little_cpus: Vec<usize> = Vec::new();
        for p in &cap.cpu.policies {
            let role_l = p.role.to_ascii_lowercase();
            if role_l.contains("little") || role_l.contains("efisiensi") || role_l.contains("silver") {
                for tok in p.related_cpus.split_whitespace() {
                    if let Ok(id) = tok.parse::<usize>() {
                        little_cpus.push(id);
                    }
                }
            }
        }
        little_cpus.sort_unstable();
        little_cpus.dedup();
        if little_cpus.is_empty() {
            let max_l = if cap.cpu.total_cores >= 8 { 1 } else { 0 };
            little_cpus.extend(0..=max_l);
        }
        let dex_count = 2.min(little_cpus.len()).max(1);
        let bg_dex_cpus = little_cpus[..dex_count]
            .iter()
            .map(|c| c.to_string())
            .collect::<Vec<_>>()
            .join(",");
        let props = Self::early_boot_art_resetprops(
            cap.memory.total_ram_mb,
            tier.is_emmc_primary,
            &bg_dex_cpus,
            dex_count.max(2),
        );
        if props.is_empty() {
            return "Early-boot ART resetprop skipped (High-RAM UFS tier).".to_string();
        }
        let script = props
            .iter()
            .map(|(k, v)| format!("resetprop {} {} 2>/dev/null || true", k, v))
            .collect::<Vec<_>>()
            .join("; ");
        let wrapped = format!(
            "PATH=\"/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:$PATH\"; {}",
            script
        );
        let _ = Command::new("/system/bin/sh")
            .args(["-c", &wrapped])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        format!(
            "Early-boot ART resetprop applied ({} props, cpus={}, RAM={}MB, eMMC={}).",
            props.len(),
            bg_dex_cpus,
            cap.memory.total_ram_mb,
            tier.is_emmc_primary
        )
    }

    /// Freezer-aware & RAM-proportional cached process cap across Android 10-15 & all OEMs.
    pub fn cached_process_cap_for_tier(total_ram_mb: u64, has_freezer: bool) -> &'static str {
        if has_freezer {
            if total_ram_mb <= 3500 {
                "20"
            } else if total_ram_mb <= 4500 {
                "24"
            } else if total_ram_mb <= 6500 {
                "40"
            } else if total_ram_mb <= 10500 {
                "64"
            } else {
                "80"
            }
        } else if total_ram_mb <= 3500 {
            "18"
        } else if total_ram_mb <= 4500 {
            "24"
        } else if total_ram_mb <= 6500 {
            "36"
        } else if total_ram_mb <= 10500 {
            "48"
        } else {
            "64"
        }
    }

    /// Universal RAM-proportional cached process cap assuming modern freezer-capable Android.
    pub fn cached_process_cap_for_ram(total_ram_mb: u64) -> &'static str {
        Self::cached_process_cap_for_tier(total_ram_mb, true)
    }

    pub(crate) fn merge_activity_manager_constants(existing: &str, max_cached: &str) -> String {
        let trimmed = existing.trim();
        let mut parts: Vec<String> = if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("null") {
            Vec::new()
        } else {
            trimmed
                .split(',')
                .map(|s| s.trim())
                .filter(|s| !s.is_empty() && !s.starts_with("max_cached_processes="))
                .map(|s| s.to_string())
                .collect()
        };
        parts.push(format!("max_cached_processes={}", max_cached));
        parts.join(",")
    }

    /// Synchronizes `max_cached_processes` across both `device_config` and
    /// `settings global activity_manager_constants` once `system_server` is live.
    pub fn sync_cached_process_cap() {
        let mem = HardwareCapability::resolve_memory();
        let has_freezer = Self::detect_cgroup_freezer();
        let sdk = Self::detect_android_sdk();
        let mc = Self::cached_process_cap_for_tier_sdk(mem.total_ram_mb, has_freezer, sdk);
        let settings_bin = if Path::new("/system/bin/settings").exists() { "/system/bin/settings" } else { "settings" };
        let cur_constants = Command::new(settings_bin)
            .args(["get", "global", "activity_manager_constants"])
            .output()
            .ok()
            .and_then(|o| if o.status.success() { Some(String::from_utf8_lossy(&o.stdout).into_owned()) } else { None })
            .unwrap_or_default();
        let merged = Self::merge_activity_manager_constants(&cur_constants, mc);
        let merged_clean = merged.replace('\'', "");
        let cmd_bin = if Path::new("/system/bin/cmd").exists() { "/system/bin/cmd" } else { "cmd" };
        let cmd = format!(
            "PATH=\"/system/bin:/system/xbin:/vendor/bin:$PATH\"; \
             DC_CUR=$({cmd_bin} device_config get activity_manager max_cached_processes 2>/dev/null || device_config get activity_manager max_cached_processes 2>/dev/null); \
             if [ \"$DC_CUR\" != \"{mc}\" ]; then \
               {cmd_bin} device_config put activity_manager max_cached_processes {mc} 2>&1 || device_config put activity_manager max_cached_processes {mc} 2>&1; \
             fi; \
             {cmd_bin} settings put global activity_manager_constants '{merged}' 2>&1 || settings put global activity_manager_constants '{merged}' 2>&1 || true",
            cmd_bin = cmd_bin,
            mc = mc,
            merged = merged_clean,
        );
        if let Ok(out) = Command::new("/system/bin/sh").args(["-c", &cmd]).output() {
            let msg = String::from_utf8_lossy(&out.stdout).trim().to_string();
            let err = String::from_utf8_lossy(&out.stderr).trim().to_string();
            if !msg.is_empty() || !err.is_empty() {
                crate::utils::Logger::warn(format!(
                    "[MEM] sync_cached_process_cap(mc={}) output: {} {}",
                    mc, msg, err
                ));
            }
        }
    }

    /// Applies universal MGLRU and RAM-proportional VM parameters.
    pub fn apply_ram() -> String {
        let mem = HardwareCapability::resolve_memory();

        let tier = crate::hardware::DeviceTier::detect_live();
        let mglru_on = mem.mglru_supported && Self::is_mglru_enabled_by_user();
        if mglru_on {
            Self::enable_mglru();
            Self::write_opt(
                "/sys/kernel/mm/lru_gen/min_ttl_ms",
                Self::mglru_min_ttl_ms_for_tier(
                    tier.vm_profile_targets("balance").swappiness,
                    tier.is_low_end_ram,
                ),
            );
        }

        // Dynamic Hardware-Aware Storage & RAM Proportional Dirty Ratios:
        // On eMMC (Half-Duplex), large dirty accumulation triggers massive writeback bursts that starve reads.
        // We enforce frequent, small asynchronous writebacks (5% bg / 10% ratio) and keep dentry/inode caches in RAM (vfs=50).
        let vm = tier.vm_profile_targets("balance");
        let dirty_bg = vm.dirty_background_ratio.to_string();
        let dirty_ratio = vm.dirty_ratio.to_string();
        let dirty_expire = vm.dirty_expire_cs.to_string();
        let dirty_writeback = vm.dirty_writeback_cs.to_string();

        Self::write_opt("/proc/sys/vm/dirty_background_ratio", &dirty_bg);
        Self::write_opt("/proc/sys/vm/dirty_ratio", &dirty_ratio);
        Self::write_opt("/sys/module/page_writeback/parameters/dirty_background_ratio", &dirty_bg);
        Self::write_opt("/sys/module/page_writeback/parameters/vm_dirty_ratio", &dirty_ratio);
        Self::write_opt("/proc/sys/vm/dirty_expire_centisecs", &dirty_expire);
        Self::write_opt("/proc/sys/vm/dirty_writeback_centisecs", &dirty_writeback);
        Self::write_opt("/proc/sys/vm/extfrag_threshold", "750");
        Self::write_opt("/proc/sys/vm/oom_kill_allocating_task", "0");
        Self::write_opt("/proc/sys/vm/oom_dump_tasks", "0");
        Self::write_opt("/proc/sys/vm/overcommit_ratio", "80");
        Self::write_opt("/proc/sys/kernel/sched_schedstats", "0");
        Self::write_opt("/proc/sys/vm/compact_unevictable_allowed", "0");
        super::zram::ZramController::ensure_low_end_zram_tuned();
        let _ = super::zram::ZramController::ensure_recomp_algorithm();
        let _ = super::zram::ZramController::mark_idle_pages();
        let _ = super::zram::ZramController::ensure_writeback_backing_dev();
        Self::write_opt("/proc/sys/vm/watermark_boost_factor", "0");
        let max_maps = if mem.total_ram_mb <= 4500 { "524288" } else { "1048576" };
        Self::write_opt("/proc/sys/vm/max_map_count", max_maps);

        let eff_min_free = crate::hardware::DeviceTier::compute_min_free_kbytes_for_storage(
            mem.total_ram_mb,
            tier.is_emmc_primary,
        );
        Self::write_opt("/proc/sys/vm/min_free_kbytes", eff_min_free.to_string());
        if let Some((bg_b, fg_b)) = tier.dirty_bytes_caps("balance") {
            Self::write_opt("/proc/sys/vm/dirty_background_bytes", bg_b.to_string());
            Self::write_opt("/proc/sys/vm/dirty_bytes", fg_b.to_string());
        }
        Self::write_opt("/proc/sys/vm/watermark_scale_factor", vm.watermark_scale_factor.to_string());
        Self::write_opt("/proc/sys/vm/extra_free_kbytes", vm.extra_free_kbytes.to_string());

        // Multitasking & ActivityManager / LMKD Tiering
        // Strictly guards <= 4.5GB RAM devices from lag & OOM stuttering,
        // while unleashing true seamless multitasking & recent app retention on 6GB-16GB+ devices.
        let has_freezer = Self::detect_cgroup_freezer();
        let bg_limit = Self::cached_process_cap_for_tier_sdk(
            mem.total_ram_mb,
            has_freezer,
            Self::detect_android_sdk(),
        );
        let phantom = if mem.total_ram_mb <= 4500 {
            "32"
        } else {
            "2147483647"
        };
        let empty_ms = if mem.total_ram_mb <= 4500 {
            "1800000"
        } else {
            "7200000"
        };
        let lmkd = Self::lmkd_policy_for_ram(mem.total_ram_mb);

        Self::write_opt("/proc/sys/vm/vfs_cache_pressure", vm.vfs_cache_pressure.to_string());
        let effective_swap = Self::resolve_effective_swappiness(vm.swappiness);
        Self::sync_swappiness_controls(effective_swap);
        if mglru_on && std::path::Path::new("/sys/kernel/mm/lru_gen/min_ttl_ms").exists() {
            let ttl_ms = Self::mglru_min_ttl_ms_for_tier(effective_swap, tier.is_low_end_ram);
            Self::write_opt("/sys/kernel/mm/lru_gen/min_ttl_ms", ttl_ms);
        }

        // Runtime dynamic Dalvik VM Heap & LMKD / ActivityManager enforcement batched in 1 shell call
        // (synchronizes both Android 10-11 ro.lmk.* and Android 12-15 persist.device_config.lmkd_native.* + lmkd.reinit).
        let (growth_limit, heap_size, start_size, min_free, max_free) =
            Self::dalvik_heap_tier_for_ram(mem.total_ram_mb);

        let batch_props = format!(
            concat!(
                "PATH=\"/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/vendor/bin:$PATH\"; ",
                "setprop persist.sys.fw.bg_apps_limit {bg} 2>/dev/null; ",
                "CHANGED=0; ",
                "sync_lmkd() {{ ",
                "local k=\"$1\"; local v=\"$2\"; ",
                "if [ \"$(getprop \"persist.device_config.lmkd_native.$k\" 2>/dev/null)\" != \"$v\" ]; then ",
                "setprop \"persist.device_config.lmkd_native.$k\" \"$v\" 2>/dev/null && CHANGED=1; ",
                "fi; ",
                "if command -v device_config >/dev/null 2>&1; then ",
                "[ \"$(device_config get lmkd_native \"$k\" 2>/dev/null)\" != \"$v\" ] && device_config put lmkd_native \"$k\" \"$v\" 2>/dev/null; ",
                "fi; ",
                "}}; ",
                "sync_lmkd kill_heaviest_task {kill_h}; ",
                "sync_lmkd kill_timeout_ms {kill_t}; ",
                "sync_lmkd swap_free_low_percentage {swap_low}; ",
                "sync_lmkd psi_partial_stall_ms {psi_p}; ",
                "sync_lmkd psi_complete_stall_ms {psi_c}; ",
                "sync_lmkd thrashing_limit {thrash}; ",
                "sync_lmkd thrashing_limit_decay {thrash_d}; ",
                "if command -v resetprop >/dev/null 2>&1; then ",
                "resetprop ro.sys.fw.bg_apps_limit {bg} 2>/dev/null; ",
                "resetprop ro.lmk.swap_free_low_percentage {swap_low} 2>/dev/null; ",
                "resetprop ro.lmk.kill_heaviest_task {kill_h} 2>/dev/null; ",
                "resetprop ro.lmk.kill_timeout_ms {kill_t} 2>/dev/null; ",
                "resetprop ro.lmk.psi_partial_stall_ms {psi_p} 2>/dev/null; ",
                "resetprop ro.lmk.psi_complete_stall_ms {psi_c} 2>/dev/null; ",
                "resetprop ro.lmk.thrashing_limit {thrash} 2>/dev/null; ",
                "resetprop ro.lmk.thrashing_limit_decay {thrash_d} 2>/dev/null; ",
                "resetprop dalvik.vm.heapgrowthlimit {gl} 2>/dev/null; ",
                "resetprop dalvik.vm.heapsize {hs} 2>/dev/null; ",
                "resetprop dalvik.vm.heapstartsize {ss} 2>/dev/null; ",
                "resetprop dalvik.vm.heapminfree {minf} 2>/dev/null; ",
                "resetprop dalvik.vm.heapmaxfree {mf} 2>/dev/null; ",
                "resetprop dalvik.vm.heaptargetutilization 0.75 2>/dev/null; ",
                "fi; ",
                "if [ \"$CHANGED\" = \"1\" ] && [ \"$(getprop sys.boot_completed 2>/dev/null)\" = \"1\" ] && pidof lmkd >/dev/null 2>&1; then ",
                "setprop lmkd.reinit 1 2>/dev/null; ",
                "fi; ",
                "if command -v device_config >/dev/null 2>&1; then ",
                "[ \"$(device_config get activity_manager max_phantom_processes 2>/dev/null)\" != \"{ph}\" ] && device_config put activity_manager max_phantom_processes {ph} 2>/dev/null; ",
                "[ \"$(device_config get activity_manager max_empty_time_millis 2>/dev/null)\" != \"{emp}\" ] && device_config put activity_manager max_empty_time_millis {emp} 2>/dev/null; ",
                "fi"
            ),
            bg = bg_limit,
            swap_low = lmkd.swap_free_low_percentage,
            kill_h = lmkd.kill_heaviest_task,
            kill_t = lmkd.kill_timeout_ms,
            psi_p = lmkd.psi_partial_stall_ms,
            psi_c = lmkd.psi_complete_stall_ms,
            thrash = lmkd.thrashing_limit,
            thrash_d = lmkd.thrashing_limit_decay,
            gl = growth_limit,
            hs = heap_size,
            ss = start_size,
            minf = min_free,
            mf = max_free,
            ph = phantom,
            emp = empty_ms,
        );
        let _ = Command::new("/system/bin/sh")
            .args(["-c", &batch_props])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        Self::sync_cached_process_cap();

        let swap_val = effective_swap.to_string();

        Self::write_opt("/proc/sys/vm/swappiness", &swap_val);
        if !Self::apply_multitask_memcg(&tier, "balance") {
            Self::write_opt("/dev/memcg/memory.swappiness", &swap_val);
            Self::write_opt("/dev/memcg/apps/memory.swappiness", &swap_val);
            Self::write_opt("/dev/memcg/system/memory.swappiness", "20");
        } else {
            let _ = Self::sync_multitask_memcg_pids(&tier, None);
        }
        Self::write_opt(
            "/sys/module/process_reclaim/parameters/enable_process_reclaim",
            "0",
        );

        let mglru_status = if !mem.mglru_supported {
            "N/A"
        } else if mglru_on {
            "Active"
        } else {
            "Disabled (user)"
        };
        format!(
            "Universal Memory & VM optimization applied (RAM: {} MB, MGLRU: {}, Swappiness: {}).",
            mem.total_ram_mb,
            mglru_status,
            swap_val
        )
    }

    pub fn zram_info_json() -> String {
        let mem = HardwareCapability::resolve_memory();
        let algos: Vec<String> = mem
            .zram_supported_algos
            .iter()
            .map(|a| format!("\"{}\"", a))
            .collect();
        let max_safe_bytes = ((mem.total_ram_mb * 1024 * 1024 * 3) / 4).max(mem.zram_disksize_bytes);

        let mut out = String::new();
        let _ = write!(
            out,
            "{{\"available\":{},\"live_reconfigure_requires_unused\":true,\"disksize_bytes\":{},\"active_algo\":\"{}\",\"supported_algos\":[{}],\"total_ram_mb\":{},\"max_safe_bytes\":{}}}",
            mem.zram_available,
            mem.zram_disksize_bytes,
            mem.zram_active_algo,
            algos.join(","),
            mem.total_ram_mb,
            max_safe_bytes
        );
        out
    }

    pub fn parse_size_bytes(raw: &str) -> Option<u64> {
        super::zram::ZramController::parse_size_bytes(raw)
    }

    pub fn set_zram(size: Option<&str>, algorithm: Option<&str>) -> Result<String, String> {
        super::zram::ZramController::set_zram(size, algorithm)
    }

    pub fn disable_zram() -> Result<String, String> {
        super::zram::ZramController::disable_zram()
    }

    /// Safely evicts idle background cached processes (oom_score_adj >= 900)
    /// using direct native kernel signals (SIGKILL), identical to Android AOSP LMKD.
    /// Completely avoids dangerous 'am kill-all' Binder IPC calls that cause
    /// Parcel OutOfMemoryError and system_server framework crashes under memory pressure.
    pub fn evict_cached_processes() -> usize {
        Self::evict_cached_processes_filtered(None)
    }

    fn is_protected_from_game_evict(cmdline_lower: &str, protected_pkg_lower: &str) -> bool {
        let is_self = cmdline_lower.contains("lynxd") || cmdline_lower.contains("com.noir.lynx");
        let is_critical_ui = cmdline_lower.contains("com.android.systemui")
            || cmdline_lower.contains("inputmethod")
            || cmdline_lower.contains("gboard")
            || cmdline_lower.contains("latinime")
            || cmdline_lower.contains("swiftkey")
            || cmdline_lower.contains("com.android.phone")
            || cmdline_lower.contains("com.android.telecom")
            || cmdline_lower.contains("launcher")
            || cmdline_lower.contains("trebuchet")
            || cmdline_lower.contains("com.miui.home")
            || cmdline_lower.contains("quickstep")
            || cmdline_lower.contains("lawnchair")
            || cmdline_lower.contains("com.teslacoilsw.launcher");
        let is_push_or_messaging = cmdline_lower.contains("com.google.android.gms")
            || cmdline_lower.contains("mountx")
            || cmdline_lower.contains("com.whatsapp")
            || cmdline_lower.contains("org.telegram")
            || cmdline_lower.contains("org.thoughtcrime.securesms")
            || cmdline_lower.contains("jp.naver.line")
            || cmdline_lower.contains("com.shopee");
        let is_game = !protected_pkg_lower.is_empty() && cmdline_lower.contains(protected_pkg_lower);
        is_self || is_critical_ui || is_push_or_messaging || is_game
    }

    fn read_proc_rss_kb(proc_path: &std::path::Path) -> u64 {
        let Ok(status) = std::fs::read_to_string(proc_path.join("status")) else {
            return 0;
        };
        for line in status.lines() {
            if let Some(rest) = line.strip_prefix("VmRSS:") {
                if let Some(kb_str) = rest.split_whitespace().next() {
                    if let Ok(kb) = kb_str.parse::<u64>() {
                        return kb;
                    }
                }
            }
        }
        0
    }

    /// Safely evicts idle background cached/heavy processes (`oom_score_adj >= min_oom_adj.max(500)`)
    /// using direct native kernel signals (`SIGKILL`), identical to Android AOSP LMKD.
    /// Shields `protected_pkg` as well as critical SystemUI, IME, launcher, telephony, and Lynx processes across all OEMs.
    pub fn evict_cached_processes_with_min_adj(
        protected_pkg: Option<&str>,
        min_oom_adj: i32,
    ) -> usize {
        let min_adj = min_oom_adj.max(500);
        let mut evicted = 0;
        let protected = protected_pkg.unwrap_or("").trim().to_lowercase();
        if let Ok(entries) = std::fs::read_dir("/proc") {
            for entry in entries.flatten() {
                let path = entry.path();
                if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                    if let Ok(pid) = name.parse::<i32>() {
                        // Safety guard: only inspect user-space application PIDs (> 1000)
                        if pid > 1000 {
                            let oom_path = path.join("oom_score_adj");
                            if let Ok(content) = std::fs::read_to_string(&oom_path) {
                                if let Ok(score) = content.trim().parse::<i32>() {
                                    if score >= min_adj {
                                        let is_safe = if let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) {
                                            let clean = cmd.replace('\0', " ").to_lowercase();
                                            !Self::is_protected_from_game_evict(&clean, &protected)
                                        } else {
                                            false
                                        };

                                        if is_safe {
                                            unsafe {
                                                if kill(pid, 9) == 0 {
                                                    evicted += 1;
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        evicted
    }

    /// Non-destructively offloads cold anonymous pages of heavy background apps
    /// (`oom_score_adj >= min_oom_adj.max(500)`, `VmRSS >= min_rss_mb`) into ZRAM via
    /// `/proc/<pid>/reclaim` (`"anon"`) so foreground games keep file cache without killing BG apps.
    pub fn reclaim_heavy_bg_anon_for_game(
        protected_pkg: Option<&str>,
        min_oom_adj: i32,
        min_rss_mb: u64,
    ) -> (usize, u64) {
        let min_adj = min_oom_adj.max(500);
        let min_rss_kb = min_rss_mb.saturating_mul(1024);
        let protected = protected_pkg.unwrap_or("").trim().to_lowercase();
        let mut reclaimed_procs = 0usize;
        let mut targeted_rss_mb = 0u64;

        let Ok(entries) = std::fs::read_dir("/proc") else {
            return (0, 0);
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid) = path
                .file_name()
                .and_then(|n| n.to_str())
                .and_then(|n| n.parse::<i32>().ok())
            else {
                continue;
            };
            if pid <= 1000 {
                continue;
            }
            let reclaim_path = path.join("reclaim");
            if !reclaim_path.exists() {
                continue;
            }
            let Ok(adj_str) = std::fs::read_to_string(path.join("oom_score_adj")) else {
                continue;
            };
            let Ok(score) = adj_str.trim().parse::<i32>() else {
                continue;
            };
            if score < min_adj {
                continue;
            }
            let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            let clean = cmd.replace('\0', " ").to_lowercase();
            if Self::is_protected_from_game_evict(&clean, &protected) {
                continue;
            }
            let rss_kb = Self::read_proc_rss_kb(&path);
            if rss_kb < min_rss_kb {
                continue;
            }
            if std::fs::write(&reclaim_path, "anon\n").is_ok() {
                reclaimed_procs += 1;
                targeted_rss_mb = targeted_rss_mb.saturating_add(rss_kb / 1024);
            }
        }
        (reclaimed_procs, targeted_rss_mb)
    }

    /// Last-resort eviction under critical game RAM/PSI pressure when no `adj >= 700`
    /// cached processes remain: evicts heavy background hogs (`adj >= 500`, `VmRSS >= min_rss_mb`).
    pub fn evict_heavy_bg_hogs_for_game(
        protected_pkg: Option<&str>,
        min_rss_mb: u64,
    ) -> (usize, u64) {
        Self::evict_heavy_bg_hogs_for_game_capped(protected_pkg, 500, min_rss_mb, usize::MAX)
    }

    /// Surgical bounded last-resort eviction under critical game RAM/PSI pressure:
    /// enforces `oom_score_adj >= min_oom_adj.max(700)` so active services (`adj < 700`) stay untouched,
    /// shields critical UI/messaging/MountX/active game, and kills at most `max_kills` bloated hogs.
    pub fn evict_heavy_bg_hogs_for_game_capped(
        protected_pkg: Option<&str>,
        min_oom_adj: i32,
        min_rss_mb: u64,
        max_kills: usize,
    ) -> (usize, u64) {
        if max_kills == 0 {
            return (0, 0);
        }
        let min_adj = min_oom_adj.max(700);
        let min_rss_kb = min_rss_mb.saturating_mul(1024);
        let protected = protected_pkg.unwrap_or("").trim().to_lowercase();
        let mut evicted = 0usize;
        let mut freed_rss_mb = 0u64;

        let Ok(entries) = std::fs::read_dir("/proc") else {
            return (0, 0);
        };
        let mut victims: Vec<(i32, u64, i32)> = Vec::new();
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid) = path
                .file_name()
                .and_then(|n| n.to_str())
                .and_then(|n| n.parse::<i32>().ok())
            else {
                continue;
            };
            if pid <= 1000 {
                continue;
            }
            let Ok(adj_str) = std::fs::read_to_string(path.join("oom_score_adj")) else {
                continue;
            };
            let Ok(score) = adj_str.trim().parse::<i32>() else {
                continue;
            };
            if score < min_adj {
                continue;
            }
            let Ok(cmd) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            let clean = cmd.replace('\0', " ").to_lowercase();
            if Self::is_protected_from_game_evict(&clean, &protected) {
                continue;
            }
            let rss_kb = Self::read_proc_rss_kb(&path);
            if rss_kb < min_rss_kb {
                continue;
            }
            victims.push((score, rss_kb, pid));
        }
        // Evict highest oom_score_adj (999 -> 700) and largest RSS processes first (LMKD order).
        victims.sort_unstable_by(|a, b| b.0.cmp(&a.0).then_with(|| b.1.cmp(&a.1)));
        for (_, rss_kb, pid) in victims.into_iter().take(max_kills) {
            unsafe {
                if kill(pid, 9) == 0 {
                    evicted += 1;
                    freed_rss_mb = freed_rss_mb.saturating_add(rss_kb / 1024);
                }
            }
        }
        (evicted, freed_rss_mb)
    }

    /// Safely evicts idle background cached processes (oom_score_adj >= 900)
    /// using direct native kernel signals (SIGKILL), identical to Android AOSP LMKD.
    /// If `protected_pkg` is supplied, any process belonging to the active game/app is strictly shielded.
    pub fn evict_cached_processes_filtered(protected_pkg: Option<&str>) -> usize {
        Self::evict_cached_processes_with_min_adj(protected_pkg, 900)
    }

    pub fn clean_memory() -> String {
        Self::clean_memory_safe(None)
    }

    pub fn clean_memory_safe(protected_pkg: Option<&str>) -> String {
        let is_gaming = protected_pkg.map_or(false, |p| !p.trim().is_empty());

        let mut compact = false;
        if !is_gaming {
            // Avoid full pagecache eviction (drop_caches=3) on eMMC/FBE to prevent cold-read stalls
            let is_emmc = crate::hardware::storage::StoragePolicy::is_primary_system_emmc();
            if is_emmc {
                let _ = SysfsWriter::write("/proc/sys/vm/drop_caches", "2", WriteMode::Direct);
            } else {
                let _ = Command::new("sync")
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status();
                let _ = SysfsWriter::write("/proc/sys/vm/drop_caches", "3", WriteMode::Direct);
                let total_ram_mb = HardwareCapability::resolve_memory().total_ram_mb;
                if total_ram_mb > 4500 {
                    compact = SysfsWriter::write("/proc/sys/vm/compact_memory", "1", WriteMode::Direct).is_ok();
                }
            }
        } else {
            // Gaming Mode (HUD shortcut during active gameplay like Genshin Impact / MLBB):
            // 1. Strictly DO NOT execute blocking sync to prevent flash storage bus contention with game asset streaming.
            // 2. Strictly DO NOT drop file pagecache (drop_caches 3) so game textures, shaders, and .assets bundles stay hot in RAM.
            // 3. Drop only unreferenced dentries/inodes (drop_caches 2) safely.
            // 4. Strictly DO NOT trigger blocking /proc/sys/vm/compact_memory which stalls CPU rendering pipeline.
            let _ = SysfsWriter::write("/proc/sys/vm/drop_caches", "2", WriteMode::Direct);
        }

        let zram_compact = super::zram::ZramController::compact();
        // Evict idle background cached processes natively (zero-binder, zero-fork)
        let evicted = Self::evict_cached_processes_filtered(protected_pkg);

        if !compact && !zram_compact && evicted == 0 {
            return ui(
                "Sebagian permintaan pembersihan memori ditolak kernel.",
                "The kernel rejected some memory cleanup requests.",
            )
            .to_string();
        }
        if is_english() {
            format!(
                "Memory optimized: {} cached processes evicted, RAM defragmented, ZRAM compacted without game stutter.",
                evicted
            )
        } else {
            format!(
                "Memori dioptimalkan: {} proses cached dievakuasi, RAM didefragmentasi, ZRAM dipadatkan tanpa lag pada game.",
                evicted
            )
        }
    }

    /// Reads kernel VM parameters from /proc/sys/vm/ and returns JSON for WebUI / Companion App.
    pub fn get_vm_tunables_json() -> String {
        let read_num = |path: &str, default: i64| -> i64 {
            SysfsReader::read_trimmed(Path::new(path))
                .ok()
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or(default)
        };

        let dirty_ratio = read_num("/proc/sys/vm/dirty_ratio", 20);
        let dirty_bg_ratio = read_num("/proc/sys/vm/dirty_background_ratio", 10);
        let vfs_pressure = read_num("/proc/sys/vm/vfs_cache_pressure", 100);
        let swappiness = read_num("/proc/sys/vm/swappiness", 80);
        let dirty_expire = read_num("/proc/sys/vm/dirty_expire_centisecs", 500);
        let dirty_wb = read_num("/proc/sys/vm/dirty_writeback_centisecs", 200);
        let stat_interval = read_num("/proc/sys/vm/stat_interval", 1);

        format!(
            "{{\"dirty_ratio\":{},\"dirty_background_ratio\":{},\"vfs_cache_pressure\":{},\"swappiness\":{},\"dirty_expire_centisecs\":{},\"dirty_writeback_centisecs\":{},\"stat_interval\":{}}}",
            dirty_ratio, dirty_bg_ratio, vfs_pressure, swappiness, dirty_expire, dirty_wb, stat_interval
        )
    }

    /// Sets an individual VM parameter with strict whitelist protection.
    pub fn set_vm_tunable(param: &str, val: &str) -> Result<String, String> {
        let allowed = [
            "dirty_ratio",
            "dirty_background_ratio",
            "vfs_cache_pressure",
            "swappiness",
            "dirty_expire_centisecs",
            "dirty_writeback_centisecs",
            "stat_interval",
            "overcommit_ratio",
            "compact_unevictable_allowed",
            "extfrag_threshold",
        ];

        let clean_param = param.trim();
        if !allowed.contains(&clean_param) {
            return Err(if is_english() {
                format!(
                    "Parameter '{}' is not in the VM tunables whitelist.",
                    clean_param
                )
            } else {
                format!(
                    "Parameter '{}' tidak ada dalam daftar izin VM tunables.",
                    clean_param
                )
            });
        }

        let clean_val = val.trim();
        if clean_val.is_empty() || !clean_val.chars().all(|c| c.is_ascii_digit() || c == '-') {
            return Err(if is_english() {
                format!("Invalid numeric value '{}'.", clean_val)
            } else {
                format!("Nilai numerik '{}' tidak valid.", clean_val)
            });
        }

        let target_path = format!("/proc/sys/vm/{}", clean_param);
        Self::write_opt(&target_path, clean_val);

        Ok(if is_english() {
            format!("VM {} set to {}.", clean_param, clean_val)
        } else {
            format!("VM {} diatur ke {}.", clean_param, clean_val)
        })
    }

    /// Derives safe `(direct_swappiness, memcg_swappiness)` aligned with target `vm_swappiness`.
    /// Prevents OPLUS/MGLRU `direct_vm_swappiness` (default 60) and memcg cgroups (default 50)
    /// from causing swap stalls during foreground gaming while avoiding complete file-cache starvation.
    pub fn derived_swappiness_targets(vm_swappiness: u32) -> (u32, u32) {
        let direct = if vm_swappiness <= 20 {
            vm_swappiness.min(5)
        } else {
            (vm_swappiness / 3).clamp(10, 30)
        };
        let memcg = if vm_swappiness == 0 {
            0
        } else {
            vm_swappiness.clamp(1, 100)
        };
        (direct, memcg)
    }

    /// Detects mounted memcg v1 hierarchy root (`/dev/memcg` or `/sys/fs/cgroup/memory`).
    pub fn detect_memcg_root() -> Option<&'static Path> {
        for root in &["/dev/memcg", "/sys/fs/cgroup/memory"] {
            let p = Path::new(root);
            if p.join("memory.swappiness").exists() {
                return Some(p);
            }
        }
        None
    }

    /// Configures 3-group universal memcg v1 multitasking hierarchy (`system`, `apps`, `apps_bg`)
    /// strictly on 6GB & 8GB ZRAM devices. Uses ONLY `soft_limit_in_bytes` on `apps_bg` (never hard limit).
    pub fn apply_multitask_memcg(tier: &crate::hardware::DeviceTier, profile: &str) -> bool {
        let Some(policy) = tier.memcg_multitask_policy(profile) else {
            return false;
        };
        let Some(root) = Self::detect_memcg_root() else {
            return false;
        };
        let _ = std::fs::write(root.join("memory.use_hierarchy"), "1");
        let groups: [(&str, u32, Option<u64>); 3] = [
            ("system", policy.system_swappiness, None),
            ("apps", policy.apps_fg_swappiness, None),
            ("apps_bg", policy.apps_bg_swappiness, Some(policy.apps_bg_soft_limit_bytes)),
        ];
        for (name, swap, soft_limit) in groups {
            let gdir = root.join(name);
            let _ = std::fs::create_dir_all(&gdir);
            if !gdir.is_dir() {
                continue;
            }
            Self::write_opt(gdir.join("memory.move_charge_at_immigrate"), "0");
            Self::write_opt(gdir.join("memory.swappiness"), swap.to_string());
            if let Some(bytes) = soft_limit {
                Self::write_opt(gdir.join("memory.soft_limit_in_bytes"), bytes.to_string());
            }
        }
        true
    }

    fn is_critical_memcg_system_proc(cmdline_lower: &str) -> bool {
        cmdline_lower.contains("system_server")
            || cmdline_lower.contains("surfaceflinger")
            || cmdline_lower.contains("com.android.systemui")
            || cmdline_lower.contains("launcher")
            || cmdline_lower.contains("quickstep")
            || cmdline_lower.contains("trebuchet")
            || cmdline_lower.contains("inputmethod")
            || cmdline_lower.contains("gboard")
            || cmdline_lower.contains("latinime")
            || cmdline_lower.contains("lynxd")
            || cmdline_lower.contains("mountx")
    }

    fn read_cgroup_procs_set(path: &Path) -> std::collections::HashSet<i32> {
        let mut set = std::collections::HashSet::new();
        if let Ok(content) = std::fs::read_to_string(path) {
            for tok in content.split_whitespace() {
                if let Ok(pid) = tok.parse::<i32>() {
                    set.insert(pid);
                }
            }
        }
        set
    }

    /// Classifies running PIDs into `system`, `apps` (foreground/recent), and `apps_bg` (cached/background)
    /// strictly on 6GB & 8GB memcg-enabled devices, throttled to once per 15s unless `fg_pkg` changes.
    pub fn sync_multitask_memcg_pids(
        tier: &crate::hardware::DeviceTier,
        fg_pkg: Option<&str>,
    ) -> (usize, usize, usize) {
        if !tier.is_multitask_memcg_tier() {
            return (0, 0, 0);
        }
        let Some(root) = Self::detect_memcg_root() else {
            return (0, 0, 0);
        };
        let sys_procs = root.join("system/cgroup.procs");
        let fg_procs = root.join("apps/cgroup.procs");
        let bg_procs = root.join("apps_bg/cgroup.procs");
        if !sys_procs.exists() || !fg_procs.exists() || !bg_procs.exists() {
            return (0, 0, 0);
        }

        static LAST_MEMCG_SYNC_TS: std::sync::atomic::AtomicU64 =
            std::sync::atomic::AtomicU64::new(0);
        static LAST_MEMCG_FG_PKG: std::sync::OnceLock<std::sync::Mutex<String>> =
            std::sync::OnceLock::new();

        let fg_clean = fg_pkg.unwrap_or("").trim().to_ascii_lowercase();
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let fg_changed = {
            let lock = LAST_MEMCG_FG_PKG.get_or_init(|| std::sync::Mutex::new(String::new()));
            let mut prev = lock.lock().unwrap_or_else(|e| e.into_inner());
            let changed = !fg_clean.is_empty() && *prev != fg_clean;
            if changed {
                *prev = fg_clean.clone();
            }
            changed
        };
        let last = LAST_MEMCG_SYNC_TS.load(std::sync::atomic::Ordering::Relaxed);
        if !fg_changed && last != 0 && now.saturating_sub(last) < 15 {
            return (0, 0, 0);
        }
        LAST_MEMCG_SYNC_TS.store(now, std::sync::atomic::Ordering::Relaxed);

        let cur_sys = Self::read_cgroup_procs_set(&sys_procs);
        let cur_fg = Self::read_cgroup_procs_set(&fg_procs);
        let cur_bg = Self::read_cgroup_procs_set(&bg_procs);

        let (mut moved_sys, mut moved_fg, mut moved_bg) = (0usize, 0usize, 0usize);
        let Ok(entries) = std::fs::read_dir("/proc") else {
            return (0, 0, 0);
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Some(pid) = path
                .file_name()
                .and_then(|n| n.to_str())
                .and_then(|n| n.parse::<i32>().ok())
            else {
                continue;
            };
            if pid <= 100 {
                continue;
            }
            let Ok(cmd_raw) = std::fs::read_to_string(path.join("cmdline")) else {
                continue;
            };
            if cmd_raw.is_empty() {
                continue;
            }
            let cmd_lower = cmd_raw.replace('\0', " ").to_ascii_lowercase();
            let is_sys = Self::is_critical_memcg_system_proc(&cmd_lower);
            if is_sys {
                if !cur_sys.contains(&pid) && std::fs::write(&sys_procs, pid.to_string()).is_ok() {
                    moved_sys += 1;
                }
                continue;
            }
            if pid <= 1000 {
                continue;
            }
            let score = std::fs::read_to_string(path.join("oom_score_adj"))
                .ok()
                .and_then(|s| s.trim().parse::<i32>().ok())
                .unwrap_or(0);
            let is_fg = (!fg_clean.is_empty() && cmd_lower.contains(&fg_clean)) || score <= 200;
            if is_fg {
                if !cur_fg.contains(&pid) && std::fs::write(&fg_procs, pid.to_string()).is_ok() {
                    moved_fg += 1;
                }
            } else if score >= 300 {
                if !cur_bg.contains(&pid) && std::fs::write(&bg_procs, pid.to_string()).is_ok() {
                    moved_bg += 1;
                }
            }
        }
        (moved_sys, moved_fg, moved_bg)
    }

    /// Synchronizes `/proc/sys/vm/swappiness`, `/proc/sys/vm/direct_swappiness`,
    /// discovered memcg `memory.swappiness` nodes, and `/proc/sys/vm/extfrag_threshold`.
    pub fn sync_swappiness_controls(vm_swappiness: u32) {
        let (direct, memcg) = Self::derived_swappiness_targets(vm_swappiness);
        Self::write_opt("/proc/sys/vm/swappiness", vm_swappiness.to_string());
        Self::write_opt("/proc/sys/vm/direct_swappiness", direct.to_string());
        let skip_apps_override = crate::hardware::DeviceTier::cached_live().is_multitask_memcg_tier();
        for memcg_path in &[
            "/dev/memcg/apps/memory.swappiness",
            "/dev/memcg/memory.swappiness",
            "/sys/fs/cgroup/memory/apps/memory.swappiness",
            "/sys/fs/cgroup/memory/memory.swappiness",
        ] {
            if skip_apps_override && memcg_path.contains("/apps/") {
                continue;
            }
            if std::path::Path::new(memcg_path).exists() {
                Self::write_opt(memcg_path, memcg.to_string());
            }
        }
        // Match HardwareTranslator extfrag tier policy instead of blindly hardcoding 850
        let tier = crate::hardware::DeviceTier::cached_live();
        let active_p = ConfigStore::get("active_profile").unwrap_or_default().to_ascii_lowercase();
        let extfrag_target = if matches!(active_p.as_str(), "performance" | "extreme")
            && !tier.is_low_end_ram
            && !tier.is_emmc_primary
        {
            "350"
        } else {
            "750"
        };
        Self::write_opt("/proc/sys/vm/extfrag_threshold", extfrag_target);
    }

    /// Returns a non-zero MGLRU working-set protection TTL (in ms) so kswapd does not
    /// continuously evict active foreground/SystemUI anonymous & file pages on low-RAM devices.
    pub fn mglru_min_ttl_ms(vm_swappiness: u32) -> &'static str {
        if vm_swappiness <= 20 { "500" } else { "250" }
    }

    pub fn mglru_min_ttl_ms_for_tier(vm_swappiness: u32, is_low_end_ram: bool) -> &'static str {
        if is_low_end_ram {
            "1000"
        } else {
            Self::mglru_min_ttl_ms(vm_swappiness)
        }
    }

    fn apply_vm_targets(vm: &crate::hardware::VmProfileTargets, stat_interval: &str, is_low_end_ram: bool) {
        let dr = vm.dirty_ratio.to_string();
        let dbr = vm.dirty_background_ratio.to_string();
        Self::write_opt("/proc/sys/vm/dirty_ratio", &dr);
        Self::write_opt("/proc/sys/vm/dirty_background_ratio", &dbr);
        Self::write_opt("/sys/module/page_writeback/parameters/vm_dirty_ratio", &dr);
        Self::write_opt("/sys/module/page_writeback/parameters/dirty_background_ratio", &dbr);
        Self::write_opt("/proc/sys/vm/vfs_cache_pressure", vm.vfs_cache_pressure.to_string());
        Self::sync_swappiness_controls(vm.swappiness);
        if Self::is_mglru_enabled_by_user() && std::path::Path::new("/sys/kernel/mm/lru_gen/min_ttl_ms").exists() {
            Self::write_opt(
                "/sys/kernel/mm/lru_gen/min_ttl_ms",
                Self::mglru_min_ttl_ms_for_tier(vm.swappiness, is_low_end_ram),
            );
        }
        Self::write_opt("/proc/sys/vm/dirty_expire_centisecs", vm.dirty_expire_cs.to_string());
        Self::write_opt("/proc/sys/vm/dirty_writeback_centisecs", vm.dirty_writeback_cs.to_string());
        Self::write_opt("/proc/sys/vm/min_free_kbytes", vm.min_free_kbytes.to_string());
        Self::write_opt("/proc/sys/vm/watermark_scale_factor", vm.watermark_scale_factor.to_string());
        Self::write_opt("/proc/sys/vm/extra_free_kbytes", vm.extra_free_kbytes.to_string());
        super::zram::ZramController::disable_swap_readahead();
        Self::write_opt("/proc/sys/vm/stat_interval", stat_interval);
    }

    /// Applies predefined VM tuning profiles dynamically per hardware tier.
    pub fn apply_vm_preset(preset: &str) -> Result<String, String> {
        let tier = crate::hardware::DeviceTier::detect_live();
        match preset.to_lowercase().as_str() {
            "gaming" | "game" => {
                let vm = tier.vm_profile_targets("performance");
                Self::apply_vm_targets(&vm, "1", tier.is_low_end_ram);
                let _ = Self::apply_multitask_memcg(&tier, "performance");
                Self::write_opt("/proc/sys/vm/watermark_boost_factor", "0");
                Ok(ui("Preset VM diterapkan: Gaming (buffer dirty adaptif, writeback terukur, pelindung VFS).", "VM preset applied: Gaming (Adaptive dirty buffers, measured writeback, VFS shield).").to_string())
            }
            "balanced" | "balance" => {
                let vm = tier.vm_profile_targets("balance");
                Self::apply_vm_targets(&vm, "1", tier.is_low_end_ram);
                let _ = Self::apply_multitask_memcg(&tier, "balance");
                Self::write_opt("/proc/sys/vm/watermark_boost_factor", "0");
                Self::write_opt("/proc/sys/vm/compaction_proactiveness", "20");
                Ok(ui(
                    "Preset VM diterapkan: Balanced (proporsi optimal multitasking & streaming video).",
                    "VM preset applied: Balanced (Optimized for fluid multitasking & video playback).",
                )
                .to_string())
            }
            "battery" | "powersave" => {
                let vm = tier.vm_profile_targets("powersave");
                Self::apply_vm_targets(&vm, "5", tier.is_low_end_ram);
                let _ = Self::apply_multitask_memcg(&tier, "powersave");
                Ok(ui("Preset VM diterapkan: Battery (writeback tertunda, interval flush lebih renggang).", "VM preset applied: Battery (Delayed writeback, relaxed flush intervals).").to_string())
            }
            other => Err(if is_english() {
                format!(
                    "Unknown VM preset: '{}'. Valid options: gaming, balanced, battery.",
                    other
                )
            } else {
                format!(
                    "Preset VM '{}' tidak dikenal. Pilihan valid: gaming, balanced, battery.",
                    other
                )
            }),
        }
    }

    /// Autonomous Memory & Swap Watchdog:
    /// 1. Monitors system_server VMA mapping count. If mappings exceed safe limits (>= 40,000 VMAs),
    ///    triggers gentle memory compaction.
    /// 2. Monitors Swap / ZRAM saturation from /proc/meminfo. If Swap is critically full (free < 20% or free < 512MB),
    ///    autonomously triggers hardware ZRAM compaction & evicts dead cached processes to shield against
    ///    Android framework Watchdog freeze (SIGABRT / soft reboot).
    ///    When an active game is in the foreground, strictly shields textures and prevents synchronous compaction stalls.
    pub fn check_vma_health(fg_app: Option<&ForegroundApp>) {
        Self::check_swap_pressure(fg_app);
        let is_game = fg_app
            .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
            .unwrap_or(false);
        if !is_game {
            let tier = crate::hardware::DeviceTier::cached_live();
            let fg_pkg = fg_app.map(|a| a.package.as_str());
            let _ = Self::sync_multitask_memcg_pids(&tier, fg_pkg);
            Self::check_system_server_vma();
        }
    }

    /// Evaluates whether background swap/memory relief should run.
    /// Avoids thrashing ZRAM/caches when `MemAvailable` is healthy.
    pub(crate) fn should_trigger_swap_relief(
        mem_total_kb: u64,
        mem_avail_kb: u64,
        swap_total_kb: u64,
        swap_free_kb: u64,
    ) -> (bool, bool, bool) {
        if swap_total_kb <= 524_288 {
            return (false, false, false);
        }
        let swap_low = swap_free_kb < swap_total_kb / 8 || swap_free_kb < 262_144;
        let swap_emergency = swap_free_kb < swap_total_kb / 16;
        let mem_pressure_ceiling = (mem_total_kb / 8).clamp(180_000, 400_000);
        let mem_evict_ceiling = (mem_total_kb / 10).clamp(150_000, 320_000);
        let mem_low = mem_avail_kb > 0 && mem_avail_kb < mem_pressure_ceiling;
        let should_evict = swap_emergency || (mem_avail_kb > 0 && mem_avail_kb < mem_evict_ceiling);
        ((swap_low && mem_low) || swap_emergency, swap_emergency, should_evict)
    }

    fn check_swap_pressure(fg_app: Option<&ForegroundApp>) {
        if let Ok(content) = std::fs::read_to_string("/proc/meminfo") {
            let mut mem_total = 0u64;
            let mut mem_avail = 0u64;
            let mut swap_total = 0u64;
            let mut swap_free = 0u64;
            for line in content.lines() {
                let parse_kb = |l: &str| -> u64 {
                    l.split_whitespace()
                        .nth(1)
                        .and_then(|s| s.parse().ok())
                        .unwrap_or(0)
                };
                if line.starts_with("MemTotal:") {
                    mem_total = parse_kb(line);
                } else if line.starts_with("MemAvailable:") {
                    mem_avail = parse_kb(line);
                } else if line.starts_with("SwapTotal:") {
                    swap_total = parse_kb(line);
                } else if line.starts_with("SwapFree:") {
                    swap_free = parse_kb(line);
                }
            }

            let (should_relief, swap_emergency, should_evict) =
                Self::should_trigger_swap_relief(mem_total, mem_avail, swap_total, swap_free);

            if should_relief {
                // Cooldown guard to avoid rapid repeated eviction (120s cooldown)
                static LAST_RECLAIM: std::sync::atomic::AtomicU64 =
                    std::sync::atomic::AtomicU64::new(0);
                let now = std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map(|d| d.as_secs())
                    .unwrap_or(0);
                let last = LAST_RECLAIM.load(std::sync::atomic::Ordering::Relaxed);
                if now.saturating_sub(last) >= 120 {
                    LAST_RECLAIM.store(now, std::sync::atomic::Ordering::Relaxed);

                    let is_game = fg_app
                        .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
                        .unwrap_or(false);
                    let protected_pkg = fg_app.map(|a| a.package.as_str());

                    // Hardware ZRAM compaction is non-blocking and merges fragmented zsmalloc pages safely
                    let _ = super::zram::ZramController::compact();
                    if !is_game {
                        let _ = super::zram::ZramController::recompress_huge();
                    }

                    // Never trigger synchronous compact_memory or drop_caches on eMMC/low-end RAM or during gameplay,
                    // as flushing slab dentries/inodes triggers severe FBE cold-read stalls on half-duplex flash.
                    let tier = crate::hardware::DeviceTier::cached_live();
                    if !is_game && !tier.is_emmc_primary && !tier.is_low_end_ram && (swap_emergency || mem_avail < 120_000) {
                        let _ = SysfsWriter::write("/proc/sys/vm/compact_memory", "1", WriteMode::ForcePermission);
                        let _ = SysfsWriter::write("/proc/sys/vm/drop_caches", "2", WriteMode::ForcePermission);
                    }

                    // Safely evict idle cached background processes (oom_score_adj >= 900) only under real pressure
                    let evicted = if should_evict {
                        Self::evict_cached_processes_filtered(protected_pkg)
                    } else {
                        0
                    };

                    Logger::warn(if is_english() {
                        format!(
                            "[DAEMON] Memory/Swap Pressure (MemAvail: {} kB, SwapFree: {}/{} kB)! ZRAM compacted & evicted {} cached processes natively.",
                            mem_avail, swap_free, swap_total, evicted
                        )
                    } else {
                        format!(
                            "[DAEMON] Tekanan Memori/Swap (MemAvail: {} kB, SwapFree: {}/{} kB)! ZRAM dipadatkan & eviksi {} proses cached native dijalankan.",
                            mem_avail, swap_free, swap_total, evicted
                        )
                    });
                }
            }
        }
    }

    fn check_system_server_vma() {
        let pid_str = match std::fs::read_to_string("/dev/lynx_system_server_pid") {
            Ok(p) => p.trim().to_string(),
            Err(_) => {
                if let Ok(out) = Command::new("pidof").arg("system_server").output() {
                    let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
                    if let Some(first_pid) = s.split_whitespace().next() {
                        let _ = std::fs::write("/dev/lynx_system_server_pid", first_pid);
                        first_pid.to_string()
                    } else {
                        return;
                    }
                } else {
                    return;
                }
            }
        };

        let maps_path = format!("/proc/{}/maps", pid_str);
        if let Ok(file) = std::fs::File::open(&maps_path) {
            use std::io::{BufRead, BufReader};
            let reader = BufReader::new(file);
            let vma_count = reader.lines().count();

            if vma_count >= 40000 {
                let tier = crate::hardware::DeviceTier::detect_live();
                if !tier.is_emmc_primary && !tier.is_low_end_ram {
                    let now_secs = std::time::SystemTime::now()
                        .duration_since(std::time::UNIX_EPOCH)
                        .map(|d| d.as_secs())
                        .unwrap_or(0);
                    let last = std::fs::read_to_string("/dev/lynx_last_compact_ts")
                        .ok()
                        .and_then(|s| s.trim().parse::<u64>().ok())
                        .unwrap_or(0);
                    if now_secs.saturating_sub(last) >= 300 {
                        let _ = std::fs::write("/dev/lynx_last_compact_ts", now_secs.to_string());
                        Self::write_opt("/proc/sys/vm/compact_memory", "1");
                    }
                }
            }
        } else {
            let _ = std::fs::remove_file("/dev/lynx_system_server_pid");
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn swap_relief_ignores_healthy_mem_available_and_triggers_on_real_pressure() {
        // 4GB RN7 with 1.15 GB MemAvailable and 2.5 GB/4.0 GB SwapFree -> must NOT trigger
        assert_eq!(
            MemoryController::should_trigger_swap_relief(3_751_688, 1_158_628, 4_194_300, 2_465_536),
            (false, false, false)
        );
        // 4GB RN7 with low SwapFree (< 12.5%) AND healthy MemAvailable (800 MB) -> must NOT thrash
        assert_eq!(
            MemoryController::should_trigger_swap_relief(3_751_688, 800_000, 4_194_300, 400_000),
            (false, false, false)
        );
        // 4GB RN7 with low SwapFree AND low MemAvailable (250 MB < 400 MB) -> triggers relief & eviction
        assert_eq!(
            MemoryController::should_trigger_swap_relief(3_751_688, 250_000, 4_194_300, 400_000),
            (true, false, true)
        );
        // Severe swap exhaustion (< 6.25% SwapFree) -> emergency relief even if MemAvailable slightly higher
        assert_eq!(
            MemoryController::should_trigger_swap_relief(7_800_000, 600_000, 4_194_300, 200_000),
            (true, true, true)
        );
    }

    #[test]
    fn swappiness_controls_sync_direct_and_memcg_without_starving_file_cache() {
        assert_eq!(MemoryController::derived_swappiness_targets(1), (1, 1));
        assert_eq!(MemoryController::derived_swappiness_targets(8), (5, 8));
        assert_eq!(MemoryController::derived_swappiness_targets(10), (5, 10));
        assert_eq!(MemoryController::derived_swappiness_targets(15), (5, 15));
        assert_eq!(MemoryController::derived_swappiness_targets(40), (13, 40));
        assert_eq!(MemoryController::derived_swappiness_targets(60), (20, 60));
        assert_eq!(MemoryController::derived_swappiness_targets(80), (26, 80));
        assert_eq!(MemoryController::derived_swappiness_targets(100), (30, 100));
        assert_eq!(MemoryController::derived_swappiness_targets(0), (0, 0));
    }

    #[test]
    fn mglru_min_ttl_ms_protects_working_set_across_tiers() {
        assert_eq!(MemoryController::mglru_min_ttl_ms(10), "500");
        assert_eq!(MemoryController::mglru_min_ttl_ms(20), "500");
        assert_eq!(MemoryController::mglru_min_ttl_ms(60), "250");
        assert_eq!(MemoryController::mglru_min_ttl_ms(100), "250");
        assert_eq!(MemoryController::mglru_min_ttl_ms_for_tier(70, true), "1000");
        assert_eq!(MemoryController::mglru_min_ttl_ms_for_tier(40, false), "250");
    }

    #[test]
    fn early_boot_art_props_and_sdk_cap_gate_low_ram_without_touching_flagship() {
        let ufs8g = MemoryController::early_boot_art_resetprops(7812, false, "0,1", 2);
        assert_eq!(ufs8g.len(), 3);
        assert!(ufs8g.iter().any(|(k, v)| *k == "dalvik.vm.madvise.odexfile.size" && v == "33554432"));
        assert!(ufs8g.iter().any(|(k, v)| *k == "dalvik.vm.madvise.vdexfile.size" && v == "33554432"));
        assert!(ufs8g.iter().any(|(k, v)| *k == "dalvik.vm.madvise.artfile.size" && v == "67108864"));
        assert!(!ufs8g.iter().any(|(k, _)| *k == "dalvik.vm.heapgrowthlimit" || *k == "dalvik.vm.dex2oat-Xmx" || k.contains("background-dex2oat")));

        let rn7 = MemoryController::early_boot_art_resetprops(3663, true, "0,1", 2);
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.heapgrowthlimit" && v == "192m"));
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.madvise.odexfile.size" && v == "16777216"));
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.madvise.vdexfile.size" && v == "16777216"));
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.madvise.artfile.size" && v == "33554432"));
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.background-dex2oat-cpu-set" && v == "0,1"));
        assert!(rn7.iter().any(|(k, v)| *k == "dalvik.vm.dex2oat-Xmx" && v == "256m"));

        assert_eq!(MemoryController::cached_process_cap_for_tier_sdk(3663, true, 35), "16");
        assert_eq!(MemoryController::cached_process_cap_for_tier_sdk(3400, true, 35), "14");
        assert_eq!(MemoryController::cached_process_cap_for_tier_sdk(3663, false, 34), "14");
        assert_eq!(MemoryController::cached_process_cap_for_tier_sdk(3663, true, 33), "24");
        assert_eq!(MemoryController::cached_process_cap_for_tier_sdk(7812, true, 35), "64");
    }

    #[test]
    fn cached_process_cap_and_constants_merge_prevent_freezer_bloat() {
        assert_eq!(MemoryController::cached_process_cap_for_tier(3000, true), "20");
        assert_eq!(MemoryController::cached_process_cap_for_tier(3800, true), "24");
        assert_eq!(MemoryController::cached_process_cap_for_tier(6000, true), "40");
        assert_eq!(MemoryController::cached_process_cap_for_tier(7800, true), "64");
        assert_eq!(MemoryController::cached_process_cap_for_tier(12000, true), "80");

        assert_eq!(MemoryController::cached_process_cap_for_tier(3000, false), "18");
        assert_eq!(MemoryController::cached_process_cap_for_tier(3800, false), "24");
        assert_eq!(MemoryController::cached_process_cap_for_tier(6000, false), "36");
        assert_eq!(MemoryController::cached_process_cap_for_tier(7800, false), "48");
        assert_eq!(MemoryController::cached_process_cap_for_tier(12000, false), "64");

        assert_eq!(MemoryController::cached_process_cap_for_ram(3800), "24");
        assert_eq!(MemoryController::cached_process_cap_for_ram(6000), "40");
        assert_eq!(MemoryController::cached_process_cap_for_ram(7800), "64");
        assert_eq!(MemoryController::cached_process_cap_for_ram(12000), "80");

        assert_eq!(
            MemoryController::merge_activity_manager_constants("null", "64"),
            "max_cached_processes=64"
        );
        assert_eq!(
            MemoryController::merge_activity_manager_constants("", "24"),
            "max_cached_processes=24"
        );
        assert_eq!(
            MemoryController::merge_activity_manager_constants("max_cached_processes=160", "64"),
            "max_cached_processes=64"
        );
        assert_eq!(
            MemoryController::merge_activity_manager_constants(
                "power_check_interval=300000,max_cached_processes=160,cur_max_cached_processes=1024",
                "64"
            ),
            "power_check_interval=300000,cur_max_cached_processes=1024,max_cached_processes=64"
        );
    }

    #[test]
    fn lmkd_policy_scales_across_all_ram_tiers() {
        let p2 = MemoryController::lmkd_policy_for_ram(2000);
        assert_eq!(p2.kill_heaviest_task, "true");
        assert_eq!(p2.swap_free_low_percentage, "10");
        assert_eq!(p2.psi_partial_stall_ms, "200");

        let p3 = MemoryController::lmkd_policy_for_ram(3000);
        assert_eq!(p3.kill_heaviest_task, "false");
        assert_eq!(p3.swap_free_low_percentage, "10");
        assert_eq!(p3.psi_partial_stall_ms, "200");
        assert_eq!(p3.psi_complete_stall_ms, "700");

        let p4 = MemoryController::lmkd_policy_for_ram(4000);
        assert_eq!(p4.kill_heaviest_task, "false");
        assert_eq!(p4.swap_free_low_percentage, "10");
        assert_eq!(p4.psi_partial_stall_ms, "150");
        assert_eq!(p4.psi_complete_stall_ms, "700");

        let p6 = MemoryController::lmkd_policy_for_ram(6000);
        assert_eq!(p6.kill_heaviest_task, "false");
        assert_eq!(p6.swap_free_low_percentage, "12");
        assert_eq!(p6.psi_partial_stall_ms, "120");
        assert_eq!(p6.psi_complete_stall_ms, "800");

        let p8 = MemoryController::lmkd_policy_for_ram(7800);
        assert_eq!(p8.kill_heaviest_task, "false");
        assert_eq!(p8.swap_free_low_percentage, "10");
        assert_eq!(p8.psi_partial_stall_ms, "150");
        assert_eq!(p8.psi_complete_stall_ms, "850");
        assert_eq!(p8.thrashing_limit, "150");

        let p12 = MemoryController::lmkd_policy_for_ram(12000);
        assert_eq!(p12.kill_heaviest_task, "false");
        assert_eq!(p12.swap_free_low_percentage, "8");
        assert_eq!(p12.psi_partial_stall_ms, "180");
        assert_eq!(p12.psi_complete_stall_ms, "900");
        assert_eq!(p12.thrashing_limit, "200");

        // Invariant: AOSP PSI_WINDOW_SIZE_MS is 1000ms; threshold >= 1000ms makes kernel reject with -EINVAL
        // and silently forces lmkd back to legacy cgroup v1 vmpressure!
        for ram_mb in [2000u64, 3000, 4000, 6000, 7800, 12000, 16000] {
            let p = MemoryController::lmkd_policy_for_ram(ram_mb);
            let partial: u32 = p.psi_partial_stall_ms.parse().unwrap();
            let complete: u32 = p.psi_complete_stall_ms.parse().unwrap();
            assert!(partial > 0 && partial < complete && complete < 1000, "invalid PSI window for {ram_mb}MB: {partial}/{complete}");
        }
    }

    #[test]
    fn game_evict_protection_shields_mountx_messaging_and_active_game() {
        assert!(MemoryController::is_protected_from_game_evict("app.mountx", "com.hoyoverse.hkrpgoversea"));
        assert!(MemoryController::is_protected_from_game_evict("com.whatsapp", "com.hoyoverse.hkrpgoversea"));
        assert!(MemoryController::is_protected_from_game_evict("com.google.android.gms", "com.hoyoverse.hkrpgoversea"));
        assert!(MemoryController::is_protected_from_game_evict("com.android.systemui", "com.hoyoverse.hkrpgoversea"));
        assert!(MemoryController::is_protected_from_game_evict("com.noir.lynx", "com.hoyoverse.hkrpgoversea"));
        assert!(MemoryController::is_protected_from_game_evict("com.hoyoverse.hkrpgoversea", "com.hoyoverse.hkrpgoversea"));
        assert!(!MemoryController::is_protected_from_game_evict("com.instagram.android", "com.hoyoverse.hkrpgoversea"));
        assert!(!MemoryController::is_protected_from_game_evict("com.facebook.katana", "com.hoyoverse.hkrpgoversea"));
    }

    #[test]
    fn dalvik_heap_tier_scales_universally_and_protects_low_ram() {
        assert_eq!(
            MemoryController::dalvik_heap_tier_for_ram(3663),
            ("192m", "512m", "8m", "4m", "16m")
        );
        assert_eq!(
            MemoryController::dalvik_heap_tier_for_ram(6000),
            ("256m", "640m", "16m", "8m", "32m")
        );
        assert_eq!(
            MemoryController::dalvik_heap_tier_for_ram(7812),
            ("384m", "768m", "24m", "16m", "48m")
        );
        assert_eq!(
            MemoryController::dalvik_heap_tier_for_ram(12288),
            ("512m", "1024m", "32m", "24m", "64m")
        );
    }
}
