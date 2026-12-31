use crate::hardware::capability::HardwareCapability;
use crate::subsystems::tui::{is_english, ui};
use crate::sysfs::{SysfsWriter, WriteMode};
use std::path::Path;
use std::process::Command;
use std::thread::sleep;
use std::time::Duration;

pub struct ZramController;

impl ZramController {
    fn max_allowed_zram_bytes(total_ram_mb: u64, current_disksize_bytes: u64) -> u64 {
        let ratio_cap = (total_ram_mb.saturating_mul(1024 * 1024).saturating_mul(3)) / 4;
        ratio_cap.max(current_disksize_bytes)
    }

    fn read_mem_available_kb() -> u64 {
        let Ok(meminfo) = std::fs::read_to_string("/proc/meminfo") else {
            return 0;
        };
        let mut avail_kb = None;
        let mut free_kb = 0u64;
        let mut cached_kb = 0u64;
        for line in meminfo.lines() {
            let mut parts = line.split_whitespace();
            let Some(key) = parts.next() else { continue };
            let Some(val) = parts.next().and_then(|v| v.parse::<u64>().ok()) else { continue };
            match key {
                "MemAvailable:" => {
                    avail_kb = Some(val);
                    break;
                }
                "MemFree:" => free_kb = val,
                "Cached:" => cached_kb = val,
                _ => {}
            }
        }
        avail_kb.unwrap_or(free_kb.saturating_add(cached_kb))
    }

    /// Ensures zram0 is either unused or has >= 512 MB MemAvailable headroom for safe swapoff.
    fn prepare_live_zram() -> Result<bool, String> {
        let swaps = std::fs::read_to_string("/proc/swaps").map_err(|_| {
            ui(
                "Status swap tidak dapat dibaca; perubahan ZRAM dibatalkan.",
                "Cannot read swap status; ZRAM changes were cancelled.",
            )
            .to_string()
        })?;
        for line in swaps.lines().skip(1) {
            let fields: Vec<_> = line.split_whitespace().collect();
            if fields
                .first()
                .and_then(|p| Path::new(p).file_name())
                .and_then(|n| n.to_str())
                != Some("zram0")
            {
                continue;
            }
            let used_kb = fields
                .get(3)
                .and_then(|n| n.parse::<u64>().ok())
                .ok_or_else(|| {
                    ui(
                        "Pemakaian ZRAM tidak dapat diverifikasi.",
                        "ZRAM usage could not be verified.",
                    )
                    .to_string()
                })?;
            if used_kb > 0 {
                let avail_kb = Self::read_mem_available_kb();
                const SAFETY_HEADROOM_KB: u64 = 524_288; // 512 MB
                if avail_kb == 0 || avail_kb < used_kb.saturating_add(SAFETY_HEADROOM_KB) {
                    let used_mb = used_kb / 1024;
                    let avail_mb = avail_kb / 1024;
                    return Err(if is_english() {
                        format!(
                            "Insufficient free RAM for safe live swapoff (ZRAM used: {} MB, MemAvailable: {} MB). Free background memory first.",
                            used_mb, avail_mb
                        )
                    } else {
                        format!(
                            "MemAvailable tidak cukup untuk membongkar ZRAM aktif ({} MB terpakai, tersedia {} MB). Bersihkan RAM latar dahulu.",
                            used_mb, avail_mb
                        )
                    });
                }
            }
            return Ok(true);
        }
        Ok(false)
    }

    fn reset_zram_with_retry() -> Result<(), String> {
        for attempt in 0..6 {
            if SysfsWriter::write("/sys/block/zram0/reset", "1", WriteMode::Direct).is_ok() {
                return Ok(());
            }
            if attempt < 5 {
                sleep(Duration::from_millis(80));
            }
        }
        Err(ui(
            "Reset ZRAM gagal; konfigurasi dihentikan.",
            "ZRAM reset failed; configuration stopped.",
        )
        .to_string())
    }

    fn stop_unused_zram(active: bool) -> Result<(), String> {
        if active
            && !Command::new("swapoff")
                .arg("/dev/block/zram0")
                .output()
                .map(|out| out.status.success())
                .unwrap_or(false)
        {
            return Err(ui(
                "swapoff gagal; reset ZRAM dibatalkan.",
                "swapoff failed; ZRAM reset was cancelled.",
            )
            .to_string());
        }
        Ok(())
    }

    pub fn parse_size_bytes(raw: &str) -> Option<u64> {
        let s = raw.trim().to_uppercase();
        if let Some(num) = s.strip_suffix("GB").or_else(|| s.strip_suffix('G')) {
            num.trim()
                .parse::<f64>()
                .ok()
                .map(|v| (v * 1_073_741_824.0) as u64)
        } else if let Some(num) = s.strip_suffix("MB").or_else(|| s.strip_suffix('M')) {
            num.trim()
                .parse::<f64>()
                .ok()
                .map(|v| (v * 1_048_576.0) as u64)
        } else if let Some(num) = s.strip_suffix('B') {
            num.trim().parse::<u64>().ok()
        } else {
            s.parse::<u64>().ok()
        }
    }

    pub fn set_zram(size_arg: Option<&str>, algo_arg: Option<&str>) -> Result<String, String> {
        let _guard = crate::apply::ModeLock::acquire().map_err(|_| {
            ui(
                "Pengontrol memori sedang sibuk.",
                "The memory controller is busy.",
            )
            .to_string()
        })?;
        let mem = HardwareCapability::resolve_memory();
        if !mem.zram_available {
            return Err(ui(
                "ERROR: Perangkat ZRAM (/sys/block/zram0) tidak tersedia pada kernel ini.",
                "ERROR: ZRAM device (/sys/block/zram0) is not available on this kernel.",
            )
            .to_string());
        }

        let active = Self::prepare_live_zram()?;

        if let Some(algo) = algo_arg {
            if !algo.is_empty()
                && !mem.zram_supported_algos.is_empty()
                && !mem.zram_supported_algos.iter().any(|a| a == algo)
            {
                return Err(if is_english() {
                    format!(
                        "ERROR: Algorithm '{}' is not supported. Supported: {}",
                        algo,
                        mem.zram_supported_algos.join(" ")
                    )
                } else {
                    format!(
                        "ERROR: Algoritma '{}' tidak didukung. Pilihan yang didukung: {}",
                        algo,
                        mem.zram_supported_algos.join(" ")
                    )
                });
            }
        }

        let target_bytes = match size_arg {
            Some(size_str) if !size_str.is_empty() => {
                let parsed = Self::parse_size_bytes(size_str).ok_or_else(|| {
                    if is_english() {
                        format!(
                            "ERROR: Invalid ZRAM size '{}'. Use e.g. 2G or 2048M.",
                            size_str
                        )
                    } else {
                        format!(
                            "ERROR: Ukuran ZRAM '{}' tidak valid. Contoh: 2G atau 2048M.",
                            size_str
                        )
                    }
                })?;
                if parsed == 0 {
                    drop(_guard);
                    return Self::disable_zram();
                }
                let max_bytes = Self::max_allowed_zram_bytes(mem.total_ram_mb, mem.zram_disksize_bytes);
                if parsed > max_bytes {
                    return Err(if is_english() {
                        format!(
                            "ERROR: Requested ZRAM size ({} bytes) exceeds 75% RAM safety limit ({} MB).",
                            parsed, mem.total_ram_mb
                        )
                    } else {
                        format!(
                            "ERROR: Ukuran ZRAM ({} byte) melebihi batas aman 75% RAM ({} MB).",
                            parsed, mem.total_ram_mb
                        )
                    });
                }
                Some(parsed)
            }
            _ => {
                if let Some(algo) = algo_arg.filter(|a| !a.is_empty()) {
                    if algo != mem.zram_active_algo && mem.zram_disksize_bytes > 0 {
                        Some(mem.zram_disksize_bytes)
                    } else {
                        None
                    }
                } else {
                    None
                }
            }
        };

        if let Some(bytes) = target_bytes {
            let old_bytes = std::fs::read_to_string("/sys/block/zram0/disksize")
                .ok()
                .and_then(|s| s.trim().parse::<u64>().ok())
                .unwrap_or(0);
            let old_algo = mem.zram_active_algo.clone();
            let rollback_zram = || {
                let _ = Self::reset_zram_with_retry();
                if !old_algo.is_empty() {
                    let _ = SysfsWriter::write("/sys/block/zram0/comp_algorithm", &old_algo, WriteMode::Direct);
                }
                if old_bytes > 0 {
                    let _ = SysfsWriter::write("/sys/block/zram0/disksize", old_bytes.to_string(), WriteMode::Direct);
                    let _ = Command::new("mkswap").arg("/dev/block/zram0").output();
                    if !Command::new("swapon").args(["-p", "100", "/dev/block/zram0"]).output().map(|o| o.status.success()).unwrap_or(false) {
                        let _ = Command::new("swapon").arg("/dev/block/zram0").output();
                    }
                }
            };

            Self::stop_unused_zram(active)?;
            Self::reset_zram_with_retry()?;
            let algo = algo_arg
                .filter(|algo| !algo.is_empty())
                .unwrap_or(&mem.zram_active_algo);
            if !algo.is_empty() {
                if SysfsWriter::write("/sys/block/zram0/comp_algorithm", algo, WriteMode::Direct).is_err() {
                    rollback_zram();
                    return Err(ui(
                        "Penulisan algoritma ZRAM gagal; konfigurasi sebelumnya dipulihkan.",
                        "Failed to write the ZRAM algorithm; previous configuration restored.",
                    )
                    .to_string());
                }
            }
            let _ = SysfsWriter::write(
                "/sys/block/zram0/disksize",
                bytes.to_string(),
                WriteMode::Direct,
            );
            let actual_bytes = std::fs::read_to_string("/sys/block/zram0/disksize")
                .ok()
                .and_then(|s| s.trim().parse::<u64>().ok())
                .unwrap_or(0);
            if actual_bytes == 0 {
                rollback_zram();
                return Err(ui(
                    "Ukuran ZRAM gagal diterapkan; konfigurasi sebelumnya dipulihkan.",
                    "Failed to apply the ZRAM size; previous configuration restored.",
                )
                .to_string());
            }
            if !Command::new("mkswap")
                .arg("/dev/block/zram0")
                .output()
                .map(|out| out.status.success())
                .unwrap_or(false)
            {
                rollback_zram();
                return Err(if is_english() {
                    "ZRAM configuration stopped: mkswap failed (previous ZRAM restored).".to_string()
                } else {
                    "Konfigurasi ZRAM dihentikan: mkswap gagal (ZRAM sebelumnya dipulihkan).".to_string()
                });
            }
            let swapon_ok = Command::new("swapon")
                .args(["-p", "100", "/dev/block/zram0"])
                .output()
                .map(|out| out.status.success())
                .unwrap_or(false)
                || Command::new("swapon")
                    .args(["/dev/block/zram0", "-p", "100"])
                    .output()
                    .map(|out| out.status.success())
                    .unwrap_or(false);
            if !swapon_ok {
                rollback_zram();
                return Err(if is_english() {
                    "ZRAM configuration stopped: swapon failed (previous ZRAM restored).".to_string()
                } else {
                    "Konfigurasi ZRAM dihentikan: swapon gagal (ZRAM sebelumnya dipulihkan).".to_string()
                });
            }
            Self::disable_swap_readahead();
            if actual_bytes != bytes {
                let actual_mb = actual_bytes / (1024 * 1024);
                return Ok(if is_english() {
                    format!(
                        "Algorithm updated; kernel enforced ZRAM disksize at {} MB.",
                        actual_mb
                    )
                } else {
                    format!(
                        "Algoritma diterapkan; kernel mengunci ukuran ZRAM pada {} MB.",
                        actual_mb
                    )
                });
            }
        } else if let Some(algo) = algo_arg.filter(|a| !a.is_empty()) {
            if algo != mem.zram_active_algo {
                SysfsWriter::write("/sys/block/zram0/comp_algorithm", algo, WriteMode::Direct)
                    .map_err(|_| {
                        ui(
                            "Penulisan algoritma ZRAM gagal.",
                            "Failed to write the ZRAM algorithm.",
                        )
                        .to_string()
                    })?;
            }
        }

        Ok(ui(
            "Konfigurasi ZRAM berhasil diperbarui.",
            "ZRAM configuration updated successfully.",
        )
        .to_string())
    }

    pub fn disable_zram() -> Result<String, String> {
        let _guard = crate::apply::ModeLock::acquire().map_err(|_| {
            ui(
                "Pengontrol memori sedang sibuk.",
                "The memory controller is busy.",
            )
            .to_string()
        })?;
        let active = Self::prepare_live_zram()?;
        Self::stop_unused_zram(active)?;
        Self::reset_zram_with_retry()?;
        Ok(ui(
            "ZRAM berhasil dinonaktifkan.",
            "ZRAM disabled successfully.",
        )
        .to_string())
    }

    /// Picks fastest low-latency ZRAM compressor (`lz4` first on low-end/refaulting CPUs).
    pub fn preferred_zram_algo(supported_algos: &[String], is_low_end_or_emmc: bool) -> Option<&'static str> {
        let candidates: &[&str] = if is_low_end_or_emmc {
            &["lz4", "lz4hc", "lzo-rle", "lzo", "zstd"]
        } else {
            &["lz4", "zstd", "lz4hc", "lzo-rle", "lzo"]
        };
        candidates
            .iter()
            .copied()
            .find(|cand| supported_algos.iter().any(|s| s == cand))
    }

    /// Always locks `page-cluster=0` & `zram0` RA=0; on <=4.5GB RAM devices using heavy `zstd`/`deflate`,
    /// switches safely to `lz4` ONLY when `memory.comp_algorithm` is unset or `"auto"` so explicit
    /// user choices (`zstd`, `deflate`, etc.) are never silently overwritten.
    pub fn ensure_low_end_zram_tuned() {
        Self::disable_swap_readahead();
        let configured_algo = crate::state::ConfigStore::get("memory.comp_algorithm")
            .map(|s| s.trim().to_ascii_lowercase())
            .unwrap_or_default();
        if !configured_algo.is_empty() && configured_algo != "auto" {
            return;
        }
        let mem = HardwareCapability::resolve_memory();
        let tier = crate::hardware::DeviceTier::detect_live();
        if !tier.is_low_end_ram || !mem.zram_available {
            return;
        }
        let active_low = mem.zram_active_algo.trim().to_ascii_lowercase();
        if (active_low == "zstd" || active_low == "deflate")
            && Self::preferred_zram_algo(&mem.zram_supported_algos, true) == Some("lz4")
        {
            let _ = Self::set_zram(None, Some("lz4"));
        }
    }

    /// Forces single-page swap read-in and disables zram0 block read-ahead waste.
    pub fn disable_swap_readahead() {
        for p in &[
            "/proc/sys/vm/page-cluster",
            "/sys/block/zram0/queue/read_ahead_kb",
            "/sys/class/block/zram0/bdi/read_ahead_kb",
        ] {
            if Path::new(p).exists() {
                let _ = SysfsWriter::write(p, "0", WriteMode::ForcePermission);
            }
        }
    }

    /// Triggers hardware ZRAM page compaction via sysfs to merge chunk allocations
    /// and reclaim physical memory without dropping active swap pages.
    pub fn compact() -> bool {
        let p = "/sys/block/zram0/compact";
        if Path::new(p).exists() {
            SysfsWriter::write(p, "1", WriteMode::ForcePermission).is_ok()
        } else {
            false
        }
    }

    /// Pure helper deciding whether `/data` free space & RAM headroom allow safe ZRAM writeback arming.
    pub(crate) fn can_arm_writeback(
        backing_dev_raw: &str,
        is_emmc_primary: bool,
        data_free_bytes: u64,
        mem_avail_kb: u64,
        zram_used_kb: u64,
    ) -> bool {
        const MIN_DATA_FREE_BYTES: u64 = 8 * 1024 * 1024 * 1024; // 8 GB
        const SAFETY_HEADROOM_KB: u64 = 768 * 1024; // 768 MB
        let bdev = backing_dev_raw.trim();
        if bdev.is_empty() || bdev != "none" {
            return false;
        }
        if is_emmc_primary || data_free_bytes < MIN_DATA_FREE_BYTES {
            return false;
        }
        if zram_used_kb > 0 && (mem_avail_kb == 0 || mem_avail_kb < zram_used_kb.saturating_add(SAFETY_HEADROOM_KB)) {
            return false;
        }
        true
    }

    fn read_data_free_bytes() -> u64 {
        let Ok(out) = Command::new("df").args(["-k", "/data"]).output() else {
            return 0;
        };
        if !out.status.success() {
            return 0;
        }
        let text = String::from_utf8_lossy(&out.stdout);
        for line in text.lines().skip(1) {
            let cols: Vec<&str> = line.split_whitespace().collect();
            if let Some(avail_kb) = cols.get(3).and_then(|s| s.parse::<u64>().ok()) {
                return avail_kb.saturating_mul(1024);
            }
        }
        0
    }

    fn read_zram_used_kb() -> u64 {
        let Ok(swaps) = std::fs::read_to_string("/proc/swaps") else {
            return 0;
        };
        for line in swaps.lines().skip(1) {
            let fields: Vec<&str> = line.split_whitespace().collect();
            if fields
                .first()
                .and_then(|p| Path::new(p).file_name())
                .and_then(|n| n.to_str())
                == Some("zram0")
            {
                return fields.get(3).and_then(|n| n.parse::<u64>().ok()).unwrap_or(0);
            }
        }
        0
    }

    fn find_existing_loop_for_file(img_path: &str) -> Option<String> {
        let entries = std::fs::read_dir("/sys/block").ok()?;
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            if !name.starts_with("loop") {
                continue;
            }
            let bf = entry.path().join("loop/backing_file");
            if let Ok(content) = std::fs::read_to_string(bf) {
                if content.trim() == img_path {
                    return Some(format!("/dev/block/{}", name));
                }
            }
        }
        None
    }

    fn attach_writeback_loop(img_path: &str) -> Option<String> {
        if let Some(existing) = Self::find_existing_loop_for_file(img_path) {
            return Some(existing);
        }
        if let Ok(out) = Command::new("losetup").args(["-f", "--show", img_path]).output() {
            if out.status.success() {
                let dev = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if dev.starts_with("/dev/") {
                    return Some(dev);
                }
            }
        }
        if let Ok(out) = Command::new("losetup").arg("-f").output() {
            if out.status.success() {
                let dev = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if dev.starts_with("/dev/") {
                    if Command::new("losetup").args([&dev, img_path]).output().map(|o| o.status.success()).unwrap_or(false) {
                        return Some(dev);
                    }
                }
            }
        }
        None
    }

    /// Arms a bounded 512 MB UFS backing device for ZRAM writeback (256 MB/day wear budget)
    /// when `CONFIG_ZRAM_WRITEBACK=y` is compiled in and `/data` has >= 8 GB free.
    /// Never runs on eMMC; rolls back to plain `lz4` zram0 on any failure.
    pub fn ensure_writeback_backing_dev() -> bool {
        let backing_path = Path::new("/sys/block/zram0/backing_dev");
        if !backing_path.exists() {
            return false;
        }
        let Ok(cur_backing) = std::fs::read_to_string(backing_path) else {
            return false;
        };
        let tier = crate::hardware::DeviceTier::cached_live();
        let data_free = Self::read_data_free_bytes();
        let mem_avail = Self::read_mem_available_kb();
        let zram_used = Self::read_zram_used_kb();
        if !Self::can_arm_writeback(&cur_backing, tier.is_emmc_primary, data_free, mem_avail, zram_used) {
            return cur_backing.trim() != "none";
        }
        let Ok(_guard) = crate::apply::ModeLock::acquire() else {
            return false;
        };
        const WB_IMG_PATH: &str = "/data/adb/lynx/zram_wb.img";
        const WB_SIZE_BYTES: u64 = 512 * 1024 * 1024;
        const WB_LIMIT_PAGES: &str = "65536"; // 256 MB @ 4KB pages
        if std::fs::create_dir_all("/data/adb/lynx").is_err() {
            return false;
        }
        let need_create = std::fs::metadata(WB_IMG_PATH)
            .map(|m| m.len() != WB_SIZE_BYTES)
            .unwrap_or(true);
        if need_create {
            let Ok(file) = std::fs::OpenOptions::new()
                .create(true)
                .write(true)
                .truncate(true)
                .open(WB_IMG_PATH)
            else {
                return false;
            };
            if file.set_len(WB_SIZE_BYTES).is_err() {
                return false;
            }
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(WB_IMG_PATH, std::fs::Permissions::from_mode(0o600));
            }
        }
        let Some(loop_dev) = Self::attach_writeback_loop(WB_IMG_PATH) else {
            return false;
        };
        let mem = HardwareCapability::resolve_memory();
        let orig_algo = if mem.zram_active_algo.trim().is_empty() {
            "lz4".to_string()
        } else {
            mem.zram_active_algo.trim().to_string()
        };
        let orig_size = std::fs::read_to_string("/sys/block/zram0/disksize")
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .filter(|&v| v > 0)
            .unwrap_or(mem.zram_disksize_bytes);
        if orig_size == 0 {
            return false;
        }
        let was_active = zram_used > 0 || Self::read_swaps_has_zram0();
        let restore_plain = || {
            let _ = SysfsWriter::write("/sys/block/zram0/comp_algorithm", &orig_algo, WriteMode::Direct);
            let _ = SysfsWriter::write("/sys/block/zram0/disksize", &orig_size.to_string(), WriteMode::Direct);
            let _ = Command::new("mkswap").arg("/dev/block/zram0").output();
            let _ = Command::new("swapon").args(["-p", "100", "/dev/block/zram0"]).output();
            Self::disable_swap_readahead();
        };
        if Self::stop_unused_zram(was_active).is_err() {
            return false;
        }
        if Self::reset_zram_with_retry().is_err() {
            restore_plain();
            return false;
        }
        if SysfsWriter::write(backing_path, &loop_dev, WriteMode::Direct).is_err() {
            let _ = Self::reset_zram_with_retry();
            restore_plain();
            return false;
        }
        let _ = SysfsWriter::write("/sys/block/zram0/comp_algorithm", &orig_algo, WriteMode::Direct);
        if SysfsWriter::write("/sys/block/zram0/disksize", &orig_size.to_string(), WriteMode::Direct).is_err() {
            let _ = Self::reset_zram_with_retry();
            restore_plain();
            return false;
        }
        let mkswap_ok = Command::new("mkswap")
            .arg("/dev/block/zram0")
            .output()
            .map(|o| o.status.success())
            .unwrap_or(false);
        let swapon_ok = mkswap_ok
            && (Command::new("swapon")
                .args(["-p", "100", "/dev/block/zram0"])
                .output()
                .map(|o| o.status.success())
                .unwrap_or(false)
                || Command::new("swapon")
                    .args(["/dev/block/zram0", "-p", "100"])
                    .output()
                    .map(|o| o.status.success())
                    .unwrap_or(false));
        if !swapon_ok {
            let _ = Self::reset_zram_with_retry();
            restore_plain();
            return false;
        }
        Self::disable_swap_readahead();
        let _ = SysfsWriter::write("/sys/block/zram0/writeback_limit_enable", "1", WriteMode::ForcePermission);
        let _ = SysfsWriter::write("/sys/block/zram0/writeback_limit", WB_LIMIT_PAGES, WriteMode::ForcePermission);
        crate::Logger::info(format!(
            "[ZRAM-WB] Armed 512 MB UFS backing dev ({}) with 256 MB writeback limit",
            loop_dev
        ));
        true
    }

    fn read_swaps_has_zram0() -> bool {
        std::fs::read_to_string("/proc/swaps")
            .map(|s| s.lines().skip(1).any(|l| l.contains("zram0")))
            .unwrap_or(false)
    }

    /// Writes back incompressible (`huge`) and cold (`idle`) ZRAM pages to the armed UFS backing file
    /// (rate-limited to 180s cooldown) to free physical RAM before heavy game RSS climbs past 3.5 GB.
    pub fn writeback_idle_and_huge() -> bool {
        static LAST_WB_SECS: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        let wb_path = Path::new("/sys/block/zram0/writeback");
        let backing_path = Path::new("/sys/block/zram0/backing_dev");
        if !wb_path.exists() || !backing_path.exists() {
            return false;
        }
        let Ok(backing) = std::fs::read_to_string(backing_path) else {
            return false;
        };
        if backing.trim().is_empty() || backing.trim() == "none" {
            return false;
        }
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_WB_SECS.load(std::sync::atomic::Ordering::Relaxed);
        if last != 0 && now_secs.saturating_sub(last) < 180 {
            return false;
        }
        let idle_path = Path::new("/sys/block/zram0/idle");
        let mut did = false;
        if SysfsWriter::write(wb_path, "huge", WriteMode::ForcePermission).is_ok() {
            did = true;
        }
        if SysfsWriter::write(wb_path, "idle", WriteMode::ForcePermission).is_ok() {
            did = true;
        }
        if idle_path.exists() {
            let _ = SysfsWriter::write(idle_path, "all", WriteMode::ForcePermission);
        }
        if did {
            LAST_WB_SECS.store(now_secs, std::sync::atomic::Ordering::Relaxed);
        }
        did
    }

    /// Determines the secondary cold-page recompression algorithm when dual-comp is supported.
    pub(crate) fn desired_recomp_algo(
        comp_algos_raw: &str,
        current_recomp_raw: &str,
    ) -> Option<&'static str> {
        let cur = current_recomp_raw.trim();
        if !cur.is_empty() && cur != "none" {
            return None;
        }
        let primary = comp_algos_raw
            .split_whitespace()
            .find_map(|tok| tok.strip_prefix('[').and_then(|s| s.strip_suffix(']')))
            .unwrap_or("")
            .trim();
        if primary.eq_ignore_ascii_case("zstd") {
            return None;
        }
        let supports_zstd = comp_algos_raw.split_whitespace().any(|tok| {
            let clean = tok.trim_matches(|c| c == '[' || c == ']');
            clean.eq_ignore_ascii_case("zstd")
        });
        if supports_zstd {
            Some("zstd")
        } else {
            None
        }
    }

    /// Arms `recomp_algorithm` (`zstd`) when dual-compression sysfs is exposed and not yet configured.
    pub fn ensure_recomp_algorithm() -> bool {
        let recomp_algo = Path::new("/sys/block/zram0/recomp_algorithm");
        let comp_algo = Path::new("/sys/block/zram0/comp_algorithm");
        if !recomp_algo.exists() || !comp_algo.exists() {
            return false;
        }
        let cur_recomp = std::fs::read_to_string(recomp_algo).unwrap_or_default();
        let trimmed = cur_recomp.trim();
        if !trimmed.is_empty() && trimmed != "none" {
            return true;
        }
        let comp_raw = std::fs::read_to_string(comp_algo).unwrap_or_default();
        let Some(target) = Self::desired_recomp_algo(&comp_raw, &cur_recomp) else {
            return false;
        };
        SysfsWriter::write(recomp_algo, target, WriteMode::ForcePermission).is_ok()
    }

    /// Marks currently allocated ZRAM slots as idle candidates for the next cold-page sweep.
    pub fn mark_idle_pages() -> bool {
        let idle_path = Path::new("/sys/block/zram0/idle");
        if !idle_path.exists() {
            return false;
        }
        SysfsWriter::write(idle_path, "all", WriteMode::ForcePermission).is_ok()
    }

    /// Recompresses untouched cold (`idle`) and incompressible (`huge`) ZRAM pages with `zstd`
    /// while leaving hot `lz4` pages zero-latency, then compacts zsmalloc pools.
    pub fn recompress_cold_and_huge(min_cooldown_secs: u64) -> bool {
        static LAST_COLD_RECOMP_SECS: std::sync::atomic::AtomicU64 =
            std::sync::atomic::AtomicU64::new(0);
        let recomp = Path::new("/sys/block/zram0/recompress");
        let recomp_algo = Path::new("/sys/block/zram0/recomp_algorithm");
        if !recomp.exists() || !recomp_algo.exists() {
            return false;
        }
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_COLD_RECOMP_SECS.load(std::sync::atomic::Ordering::Relaxed);
        if last != 0 && now_secs.saturating_sub(last) < min_cooldown_secs {
            return false;
        }
        if !Self::ensure_recomp_algorithm() {
            return false;
        }
        let idle_ok = SysfsWriter::write(recomp, "type=idle", WriteMode::ForcePermission).is_ok();
        let huge_ok = SysfsWriter::write(recomp, "type=huge", WriteMode::ForcePermission).is_ok();
        if idle_ok || huge_ok {
            let _ = Self::compact();
            let _ = Self::mark_idle_pages();
            LAST_COLD_RECOMP_SECS.store(now_secs, std::sync::atomic::Ordering::Relaxed);
            true
        } else {
            false
        }
    }

    /// Compresses incompressible ZRAM huge pages in-place using Linux 6.2 ZRAM Dual-Comp (`zstd`)
    /// when idle (protected by a 300s cooldown to avoid CPU burn).
    pub fn recompress_huge() -> bool {
        static LAST_RECOMP_SECS: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        let recomp = Path::new("/sys/block/zram0/recompress");
        let recomp_algo = Path::new("/sys/block/zram0/recomp_algorithm");
        if !recomp.exists() || !recomp_algo.exists() {
            return false;
        }
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let last = LAST_RECOMP_SECS.load(std::sync::atomic::Ordering::Relaxed);
        if last != 0 && now_secs.saturating_sub(last) < 300 {
            return false;
        }
        if !Self::ensure_recomp_algorithm() {
            return false;
        }
        if SysfsWriter::write(recomp, "type=huge", WriteMode::ForcePermission).is_ok() {
            let _ = Self::compact();
            LAST_RECOMP_SECS.store(now_secs, std::sync::atomic::Ordering::Relaxed);
            true
        } else {
            false
        }
    }
}

#[cfg(test)]
mod tests {
    use super::ZramController;

    #[test]
    fn desired_recomp_algo_arms_zstd_only_when_appropriate() {
        assert_eq!(
            ZramController::desired_recomp_algo("lzo [lz4] lz4hc zstd\n", "none\n"),
            Some("zstd")
        );
        assert_eq!(
            ZramController::desired_recomp_algo("lzo [lz4] lz4hc zstd\n", "zstd\n"),
            None
        );
        assert_eq!(
            ZramController::desired_recomp_algo("lzo lz4 [zstd]\n", "none\n"),
            None
        );
        assert_eq!(
            ZramController::desired_recomp_algo("lzo [lz4] lz4hc\n", "none\n"),
            None
        );
    }

    #[test]
    fn preferred_zram_algo_prioritizes_lz4_for_low_end_refault_cpus() {
        let algos: Vec<String> = ["lzo", "lzo-rle", "lz4", "zstd"].iter().map(|s| s.to_string()).collect();
        assert_eq!(ZramController::preferred_zram_algo(&algos, true), Some("lz4"));
        assert_eq!(ZramController::preferred_zram_algo(&algos, false), Some("lz4"));
        let no_lz4: Vec<String> = ["lzo-rle", "zstd"].iter().map(|s| s.to_string()).collect();
        assert_eq!(ZramController::preferred_zram_algo(&no_lz4, true), Some("lzo-rle"));
    }

    #[test]
    fn parses_zram_size_units_and_bare_bytes() {
        assert_eq!(ZramController::parse_size_bytes("2048MB"), Some(2048 * 1_048_576));
        assert_eq!(ZramController::parse_size_bytes("2048M"), Some(2048 * 1_048_576));
        assert_eq!(ZramController::parse_size_bytes("2G"), Some(2 * 1_073_741_824));
        assert_eq!(ZramController::parse_size_bytes("2048B"), Some(2048));
        assert_eq!(ZramController::parse_size_bytes("2147483648"), Some(2_147_483_648));
    }

    #[test]
    fn can_arm_writeback_enforces_ufs_space_and_ram_headroom() {
        let gb20 = 20u64 * 1024 * 1024 * 1024;
        let gb4 = 4u64 * 1024 * 1024 * 1024;
        // Normal UFS device with 20 GB free and 2 GB MemAvailable vs 900 MB ZRAM used -> allow
        assert!(ZramController::can_arm_writeback("none\n", false, gb20, 2_000_000, 900_000));
        // Already armed -> skip re-arming
        assert!(!ZramController::can_arm_writeback("/dev/block/loop36\n", false, gb20, 2_000_000, 0));
        // eMMC primary -> forbidden
        assert!(!ZramController::can_arm_writeback("none", true, gb20, 2_000_000, 0));
        // Low /data free (< 8 GB) -> forbidden
        assert!(!ZramController::can_arm_writeback("none", false, gb4, 2_000_000, 0));
        // Tight RAM headroom (< used + 768 MB) -> forbidden
        assert!(!ZramController::can_arm_writeback("none", false, gb20, 1_200_000, 900_000));
        // Unused ZRAM with low MemAvailable still safe (no pages to pull into RAM)
        assert!(ZramController::can_arm_writeback("none", false, gb20, 500_000, 0));
    }
}
