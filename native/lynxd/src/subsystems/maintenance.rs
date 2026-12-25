use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

use crate::daemon::screen::{ScreenDetector, ScreenState};
use crate::sysfs::{SysfsWriter, WriteMode};

pub struct MaintenanceController;

impl MaintenanceController {
    const BOOT_GRACE_SECS: f64 = 1800.0;
    const IDLE_MAINT_TS_PATH: &'static str = "/data/adb/lynx/last_idle_maint_ts";

    /// Parses Toybox/BusyBox `df -k /data` output -> `(avail_mb, total_mb, free_pct)`.
    pub(crate) fn parse_df_k_free_pct(raw: &str) -> Option<(u64, u64, u32)> {
        let mut tokens: Vec<&str> = Vec::new();
        for line in raw.lines().skip(1) {
            tokens.extend(line.split_whitespace());
        }
        let pct_idx = tokens.iter().position(|t| t.ends_with('%'))?;
        if pct_idx < 3 {
            return None;
        }
        let total_kb = tokens[pct_idx - 3].parse::<u64>().ok()?;
        let avail_kb = tokens[pct_idx - 1].parse::<u64>().ok()?;
        if total_kb == 0 {
            return None;
        }
        let free_pct = ((avail_kb.saturating_mul(100)) / total_kb).min(100) as u32;
        Some((avail_kb / 1024, total_kb / 1024, free_pct))
    }

    pub fn data_storage_free_pct() -> Option<(u64, u64, u32)> {
        let out = Command::new("df").args(["-k", "/data"]).output().ok()?;
        let raw = String::from_utf8_lossy(&out.stdout);
        Self::parse_df_k_free_pct(&raw)
    }

    pub(crate) fn can_run_idle_charging_maintenance(
        screen_off: bool,
        is_charging: bool,
        temp_c: f32,
        elapsed_secs: u64,
    ) -> bool {
        screen_off && is_charging && temp_c > 0.0 && temp_c < 39.0 && elapsed_secs >= 86_400
    }

    pub fn load_last_idle_maint_ts() -> u64 {
        fs::read_to_string(Self::IDLE_MAINT_TS_PATH)
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .unwrap_or(0)
    }

    pub fn save_last_idle_maint_ts(ts: u64) {
        let _ = fs::create_dir_all("/data/adb/lynx");
        let _ = fs::write(Self::IDLE_MAINT_TS_PATH, ts.to_string());
    }

    /// Bounded maintenance safe ONLY while Screen OFF + Charging + Cool (<39C), max 1x/24h:
    /// runs fstrim /data, ZRAM + VM compaction, and bounded 8s F2FS urgent GC.
    pub fn run_idle_charging_maintenance(now_secs: u64) -> String {
        if Self::is_device_busy() {
            return "{\"status\":\"skipped\",\"reason\":\"busy\"}".to_string();
        }
        let trim_reports = Self::trim_flash_storage();
        let ram_compacted = Self::compact_memory();
        let f2fs_defragged = if !Self::is_device_busy() {
            Self::defrag_f2fs_segments()
        } else {
            false
        };
        let hotcache_script = Path::new("/data/adb/modules/Lynx/core/ufs_hotcache.sh");
        if !Self::is_device_busy() && hotcache_script.exists() {
            let _ = Command::new("/system/bin/sh")
                .args([
                    hotcache_script.to_str().unwrap_or("/data/adb/modules/Lynx/core/ufs_hotcache.sh"),
                    "--sync-back",
                ])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
        }
        if !Self::is_device_busy() {
            crate::subsystems::GameController::drain_deferred_aot_packages();
        }
        Self::save_last_idle_maint_ts(now_secs);
        format!(
            "{{\"status\":\"success\",\"trim_reports\":[{}],\"ram_compacted\":{},\"f2fs_defragged\":{}}}",
            trim_reports.iter().map(|s| format!("\"{}\"", s)).collect::<Vec<_>>().join(","),
            ram_compacted,
            f2fs_defragged
        )
    }

    /// Parses `/proc/uptime` to detect whether the system is still in the cold-boot window.
    pub(crate) fn parse_uptime_secs(raw: &str) -> Option<f64> {
        raw.split_whitespace().next()?.parse::<f64>().ok()
    }

    pub fn is_in_boot_grace_period() -> bool {
        fs::read_to_string("/proc/uptime")
            .ok()
            .and_then(|s| Self::parse_uptime_secs(&s))
            .map(|secs| secs < Self::BOOT_GRACE_SECS)
            .unwrap_or(false)
    }

    /// Determines whether the device is currently under user workload (active gaming or screen ON).
    pub fn is_device_busy() -> bool {
        if Path::new("/dev/lynx_active_game").exists() {
            return true;
        }
        let detector = ScreenDetector::probe();
        matches!(detector.detect(), ScreenState::On)
    }

    fn remove_dir_contents(dir_path: impl AsRef<Path>) -> usize {
        let p = dir_path.as_ref();
        if !p.exists() || !p.is_dir() {
            return 0;
        }

        let mut count = 0;
        if let Ok(entries) = fs::read_dir(p) {
            for entry in entries.flatten() {
                let path = entry.path();
                if path.is_file() || path.is_symlink() {
                    if fs::remove_file(&path).is_ok() {
                        count += 1;
                    }
                } else if path.is_dir() {
                    if fs::remove_dir_all(&path).is_ok() {
                        count += 1;
                    }
                }
            }
        }
        count
    }

    /// Prunes system tombstones, ANR traces, and dropbox crash records safely.
    /// Never wipes `/data/local/tmp` indiscriminately so runtime binaries & logs stay intact.
    pub fn prune_system_clutter() -> usize {
        let mut total = 0;
        total += Self::remove_dir_contents("/data/tombstones");
        total += Self::remove_dir_contents("/data/anr");
        total += Self::remove_dir_contents("/data/system/dropbox");
        total
    }

    /// Trims flash storage blocks across active data and cache mount points.
    pub fn trim_flash_storage() -> Vec<String> {
        let mut reports = Vec::new();
        for mount in &["/data", "/cache"] {
            if let Ok(output) = Command::new("fstrim").args(&["-v", mount]).output() {
                let msg = String::from_utf8_lossy(&output.stdout).trim().to_string();
                if !msg.is_empty() {
                    reports.push(format!("{}: {}", mount, msg));
                }
            }
        }
        reports
    }

    /// Performs gentle zero-stutter kernel memory compaction & hardware ZRAM compaction.
    pub fn compact_memory() -> bool {
        let p = "/proc/sys/vm/compact_memory";
        let r1 = if Path::new(p).exists() {
            SysfsWriter::write(p, "1", WriteMode::ForcePermission).is_ok()
        } else {
            false
        };
        let r2 = super::zram::ZramController::compact();
        let r3 = if !Self::is_device_busy() {
            super::zram::ZramController::recompress_huge()
        } else {
            false
        };
        r1 || r2 || r3
    }

    /// Live SQLite VACUUM/REINDEX on open /data/system or /data/data DBs is unsafe under active WAL handles;
    /// keep disabled as a safe no-op to prevent DB corruption and eMMC write stalls.
    pub fn vacuum_sqlite_databases() -> usize {
        0
    }

    /// Ahead-of-Time (AOT) Dexopt compilation for high-frequency game packages.
    pub fn compile_game_packages() -> usize {
        let candidates = [
            "/data/adb/modules/Lynx/core/applist_perf.txt",
            "/data/local/tmp/applist_perf.txt",
        ];
        let applist_path = candidates.iter().find(|&&p| Path::new(p).exists());
        let path = match applist_path {
            Some(&p) => p,
            None => return 0,
        };

        let content = match fs::read_to_string(path) {
            Ok(c) => c,
            Err(_) => return 0,
        };

        let mut compiled = 0;
        for line in content.lines() {
            let pkg = line.trim();
            if pkg.is_empty() || pkg.starts_with('#') {
                continue;
            }
            let status = Command::new("cmd")
                .args(["package", "compile", "-m", "speed-profile", "-p", pkg])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
            if status.map(|s| s.success()).unwrap_or(false) {
                compiled += 1;
            }
        }
        compiled
    }

    /// Triggers bounded F2FS urgent GC defragmentation during idle maintenance and restores the node afterwards.
    pub fn defrag_f2fs_segments() -> bool {
        let mut modified_nodes: Vec<(PathBuf, String)> = Vec::new();
        if let Ok(entries) = fs::read_dir("/sys/fs/f2fs") {
            for entry in entries.flatten() {
                let gc_urgent_node = entry.path().join("gc_urgent");
                if gc_urgent_node.exists() {
                    let prev = fs::read_to_string(&gc_urgent_node)
                        .unwrap_or_else(|_| "0".to_string())
                        .trim()
                        .to_string();
                    if prev == "0" && SysfsWriter::write(&gc_urgent_node, "1", WriteMode::ForcePermission).is_ok() {
                        modified_nodes.push((gc_urgent_node, prev));
                    }
                }
            }
        }
        if modified_nodes.is_empty() {
            return false;
        }
        for _ in 0..16 {
            std::thread::sleep(std::time::Duration::from_millis(500));
            if Self::is_device_busy() {
                break;
            }
        }
        for (node, prev) in modified_nodes {
            let _ = SysfsWriter::write(&node, &prev, WriteMode::ForcePermission);
        }
        true
    }

    /// Executes complete system maintenance: clutter prune, flash storage TRIM, SQLite vacuum, RAM compaction, AOT dexopt, and F2FS GC.
    pub fn run(force: bool) -> String {
        if !force && Self::is_in_boot_grace_period() {
            return "{\"status\":\"skipped\",\"reason\":\"Cold boot grace period active.\"}".to_string();
        }
        if !force && Self::is_device_busy() {
            return "{\"status\":\"skipped\",\"reason\":\"Device is currently busy (game active or screen is ON).\"}".to_string();
        }

        let clutter_removed = Self::prune_system_clutter();
        let trim_reports = Self::trim_flash_storage();
        let ram_compacted = Self::compact_memory();
        let dbs_vacuumed = if force || !Self::is_device_busy() {
            Self::vacuum_sqlite_databases()
        } else {
            0
        };
        let aot_compiled = if force || !Self::is_device_busy() {
            Self::compile_game_packages()
        } else {
            0
        };
        let f2fs_defragged = if force || !Self::is_device_busy() {
            Self::defrag_f2fs_segments()
        } else {
            false
        };

        format!(
            "{{\"status\":\"success\",\"clutter_removed\":{},\"trim_reports\":[{}],\"ram_compacted\":{},\"databases_vacuumed\":{},\"aot_compiled\":{},\"f2fs_defragged\":{}}}",
            clutter_removed,
            trim_reports.iter().map(|s| format!("\"{}\"", s)).collect::<Vec<_>>().join(","),
            ram_compacted,
            dbs_vacuumed,
            aot_compiled,
            f2fs_defragged
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_proc_uptime_seconds_cleanly() {
        assert_eq!(MaintenanceController::parse_uptime_secs("362.45 1840.12"), Some(362.45));
        assert_eq!(MaintenanceController::parse_uptime_secs("2400.00 8000.00"), Some(2400.0));
        assert_eq!(MaintenanceController::parse_uptime_secs(""), None);
    }

    #[test]
    fn parses_df_free_pct_and_enforces_strict_idle_charging_maint_gate() {
        let sample = "Filesystem      1K-blocks     Used Available Use% Mounted on\n/dev/block/dm-5  51200000 47104000   4096000  92% /data\n";
        assert_eq!(MaintenanceController::parse_df_k_free_pct(sample), Some((4000, 50000, 8)));

        let wrapped = "Filesystem      1K-blocks     Used Available Use% Mounted on\n/dev/block/platform/soc/c0c4000.sdhci/by-name/userdata\n                 51200000 40960000  10240000  80% /data\n";
        assert_eq!(MaintenanceController::parse_df_k_free_pct(wrapped), Some((10000, 50000, 20)));

        assert!(MaintenanceController::can_run_idle_charging_maintenance(true, true, 35.0, 86_400));
        assert!(!MaintenanceController::can_run_idle_charging_maintenance(false, true, 35.0, 86_400));
        assert!(!MaintenanceController::can_run_idle_charging_maintenance(true, false, 35.0, 86_400));
        assert!(!MaintenanceController::can_run_idle_charging_maintenance(true, true, 39.5, 86_400));
        assert!(!MaintenanceController::can_run_idle_charging_maintenance(true, true, 34.0, 3600));
    }
}
