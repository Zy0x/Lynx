use std::fs;
use std::path::Path;
use std::process::Command;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

use crate::daemon::foreground::rules::{AppCategory, ForegroundApp};
use crate::daemon::TouchDetector;
use crate::state::ConfigStore;
use crate::sysfs::{SysfsWriter, WriteMode};
use crate::utils::Logger;

pub const SESSION_HZ_OVERRIDE_PATH: &str = "/dev/lynx_session_hz_override";

static CURRENT_DISPLAY_HZ: AtomicU32 = AtomicU32::new(0);
static LAST_HZ_CHANGE_MS: AtomicU64 = AtomicU64::new(0);
static LAST_GAME_HZ_VERIFY_MS: AtomicU64 = AtomicU64::new(0);
static LAST_CFG_MTIME_MS: AtomicU64 = AtomicU64::new(0);
static LAST_CFG_SIZE: AtomicU64 = AtomicU64::new(0);
static CACHED_REFRESH_LOCK_HZ: AtomicU32 = AtomicU32::new(0);
static ACTIVE_APP_RULE_HZ: AtomicU32 = AtomicU32::new(0);
static WAS_HZ_LOCKED: AtomicBool = AtomicBool::new(false);
static WAS_GAME_HZ_LOCKED: AtomicBool = AtomicBool::new(false);
static STEADY_SOCIAL_HZ_LOCKED: AtomicBool = AtomicBool::new(false);
static LAST_ANDROID_HZ_KEY: AtomicU64 = AtomicU64::new(0);
static LAST_NVT_GAMING_STATE: AtomicU32 = AtomicU32::new(0); // 0=unset, 1=off, 2=on
static NVT_WRITE_IN_FLIGHT: AtomicBool = AtomicBool::new(false);
static LAST_DISPLAY_PKG_HASH: AtomicU64 = AtomicU64::new(0);
static LAST_APP_SWITCH_MS: AtomicU64 = AtomicU64::new(0);
static LAST_GAME_FPS_PROBE_MS: AtomicU64 = AtomicU64::new(0);
static GAME_LOW_FPS_STREAK: AtomicU32 = AtomicU32::new(0);
static GAME_DYNAMIC_HZ_CACHED: AtomicU32 = AtomicU32::new(0);
static LAST_EXTERNAL_RR_POLL_MS: AtomicU64 = AtomicU64::new(0);
static LAST_EXTERNAL_RR_SYNC_TS: AtomicU64 = AtomicU64::new(0);
static EXTERNAL_RR_SYNC_INIT: AtomicBool = AtomicBool::new(false);
static LAST_RR_SETTINGS_MTIME_NS: AtomicU64 = AtomicU64::new(0);
static LAST_RR_SETTINGS_FALLBACK_EPOCH: AtomicU64 = AtomicU64::new(0);

#[derive(Debug, Clone, Default)]
pub struct DisplayModeTable {
    pub width: u32,
    pub height: u32,
    pub supported_rates: Vec<u32>,
    pub sf_modes: Vec<(u32, i32)>, // (Hz, SurfaceFlinger mode ID)
}

static DISPLAY_MODE_TABLE: OnceLock<DisplayModeTable> = OnceLock::new();

pub struct DisplayController;

impl DisplayController {
    fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) -> bool {
        let p = path.as_ref();
        if p.exists() {
            SysfsWriter::write(p, val, WriteMode::ForcePermission).is_ok()
        } else {
            false
        }
    }

    /// Robust command execution using exact /system/bin/ absolute path fallback
    pub fn run_cmd(bin: &str, args: &[&str]) -> Result<std::process::Output, std::io::Error> {
        let direct = format!("/system/bin/{}", bin);
        let path = if Path::new(&direct).exists() {
            &direct
        } else {
            bin
        };
        Command::new(path).args(args).output()
    }

    pub(crate) fn parse_resolution_token(token: &str) -> Option<(u32, u32)> {
        let raw = token.strip_prefix("resolution=")?.trim();
        let (w_s, h_s) = raw.split_once('x')?;
        let w = w_s.trim().parse::<u32>().ok()?;
        let h = h_s.trim().parse::<u32>().ok()?;
        if (320..=8192).contains(&w) && (320..=8192).contains(&h) {
            Some((w, h))
        } else {
            None
        }
    }

    /// Automatically probes physical display refresh rates and SurfaceFlinger mode IDs.
    /// Runs once at startup and caches the result with zero continuous shell overhead.
    pub fn probe_display_modes() -> DisplayModeTable {
        let mut width = 0u32;
        let mut height = 0u32;
        let mut supported_rates = Vec::new();
        let mut sf_modes = Vec::new();

        // 1. Try dumpsys SurfaceFlinger (Direct HWC mode indices)
        if let Ok(out) = Self::run_cmd("dumpsys", &["SurfaceFlinger"]) {
            let text = String::from_utf8_lossy(&out.stdout);
            for line in text.lines() {
                if line.contains("refreshRate=") && line.contains("id=") {
                    let mut sf_id: Option<i32> = None;
                    let mut hz: Option<u32> = None;

                    for token in line.split(',') {
                        let token = token.trim();
                        if token.starts_with("{id=") || token.starts_with("id=") {
                            if let Some(id_str) = token.split('=').nth(1) {
                                sf_id = id_str.trim().parse::<i32>().ok();
                            }
                        } else if token.starts_with("resolution=") {
                            if width == 0 || height == 0 {
                                if let Some((w, h)) = Self::parse_resolution_token(token) {
                                    width = w;
                                    height = h;
                                }
                            }
                        } else if token.starts_with("refreshRate=") {
                            if let Some(val_str) = token.split('=').nth(1) {
                                let num_str = val_str.split_whitespace().next().unwrap_or("");
                                if let Ok(val_f) = num_str.parse::<f32>() {
                                    hz = Some(val_f.round() as u32);
                                }
                            }
                        }
                    }

                    if let (Some(id), Some(rate)) = (sf_id, hz) {
                        if rate >= 30 && rate <= 360 {
                            if !supported_rates.contains(&rate) {
                                supported_rates.push(rate);
                            }
                            if !sf_modes.iter().any(|(r, _)| *r == rate) {
                                sf_modes.push((rate, id));
                            }
                        }
                    }
                }
            }
        }

        // 2. Fallback to dumpsys display if SurfaceFlinger parsing didn't find modes
        if supported_rates.is_empty() {
            if let Ok(out) = Self::run_cmd("dumpsys", &["display"]) {
                let text = String::from_utf8_lossy(&out.stdout);
                for line in text.lines() {
                    if line.contains("fps=") || line.contains("renderFrameRate") {
                        for token in line.split(|c: char| c == ',' || c == ' ' || c == '{' || c == '}') {
                            if token.starts_with("fps=") {
                                if let Some(fps_val) = token.strip_prefix("fps=") {
                                    if let Ok(val_f) = fps_val.parse::<f32>() {
                                        let rate = val_f.round() as u32;
                                        if rate >= 30 && rate <= 360 && !supported_rates.contains(&rate) {
                                            supported_rates.push(rate);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Fallback baseline 60 Hz if detection returned empty
        if supported_rates.is_empty() {
            supported_rates.push(60);
            sf_modes.push((60, 0));
        }

        supported_rates.sort_unstable();
        sf_modes.sort_by_key(|(hz, _)| *hz);

        DisplayModeTable {
            width,
            height,
            supported_rates,
            sf_modes,
        }
    }

    pub fn get_display_modes() -> &'static DisplayModeTable {
        DISPLAY_MODE_TABLE.get_or_init(Self::probe_display_modes)
    }

    /// Sets the physical display refresh rate (e.g. 60, 90, 120, 144 Hz).
    /// Updates Android settings (min_refresh_rate and peak_refresh_rate),
    /// SurfaceFlinger HWC physical mode, and backs up original baseline for clean restoration.
    pub fn set_refresh_rate(hz: u32) -> String {
        let hz_str = format!("{}.0", hz);

        // Backup original min refresh rate once
        let orig_path = Path::new("/dev/lynx_orig_min_rr");
        if !orig_path.exists() {
            if let Ok(out) = Self::run_cmd("settings", &["get", "system", "min_refresh_rate"]) {
                let cur = String::from_utf8_lossy(&out.stdout).trim().to_string();
                let val_to_save = if cur.is_empty() || cur == "null" {
                    "60.0".to_string()
                } else {
                    cur
                };
                let _ = fs::write(orig_path, val_to_save);
            }
        }

        let modes = Self::get_display_modes();
        let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == hz).map(|(_, id)| *id);
        Self::apply_hz_hardware(hz, sf_id);

        CURRENT_DISPLAY_HZ.store(hz, Ordering::Relaxed);
        format!("Display refresh rate set to {} Hz (min/peak: {}).", hz, hz_str)
    }

    /// Restores the original baseline refresh rate (and releases any ephemeral session lock).
    pub fn restore_refresh_rate() -> String {
        let _ = fs::remove_file(SESSION_HZ_OVERRIDE_PATH);
        STEADY_SOCIAL_HZ_LOCKED.store(false, Ordering::Relaxed);
        let orig_state_path = Path::new("/dev/lynx_orig_rr_state");
        let orig_path = Path::new("/dev/lynx_orig_min_rr");
        let lock_cfg = ConfigStore::get("display_touch.refresh_rate_lock")
            .and_then(|v| v.parse::<u32>().ok())
            .unwrap_or(0);

        if orig_state_path.exists() {
            if let Ok(raw) = fs::read_to_string(orig_state_path) {
                let parts: Vec<&str> = raw.trim().split('|').collect();
                let was_auto = parts.first().copied() == Some("1") || lock_cfg == 0;
                let orig_min = parts.get(1).copied().filter(|s| !s.is_empty()).unwrap_or("60.0");
                let orig_peak = parts.get(2).copied().filter(|s| !s.is_empty()).unwrap_or("120.0");
                if was_auto && lock_cfg == 0 {
                    Self::sync_android_auto_refresh_settings(orig_min, orig_peak);
                    let _ = Self::run_cmd("cmd", &["display", "clear-user-preferred-display-mode", "0"]);
                    let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", "-1"]);
                    WAS_HZ_LOCKED.store(false, Ordering::Relaxed);
                    CURRENT_DISPLAY_HZ.store(0, Ordering::Relaxed);
                } else {
                    let _ = Self::run_cmd("settings", &["put", "system", "min_refresh_rate", orig_min]);
                    let _ = Self::run_cmd("settings", &["put", "system", "peak_refresh_rate", orig_peak]);
                }
            }
            let _ = fs::remove_file(orig_state_path);
            let _ = fs::remove_file(orig_path);
            return "Display refresh rate restored to OEM/Auto baseline.".to_string();
        }

        if orig_path.exists() {
            if let Ok(orig_val) = fs::read_to_string(orig_path) {
                let trimmed = orig_val.trim();
                if !trimmed.is_empty() {
                    let _ = Self::run_cmd("settings", &["put", "system", "min_refresh_rate", trimmed]);
                }
            }
            let _ = fs::remove_file(orig_path);
            if lock_cfg == 0 {
                let modes = Self::get_display_modes();
                let low_hz = modes.supported_rates.first().copied().unwrap_or(60);
                let high_hz = modes.supported_rates.last().copied().unwrap_or(low_hz);
                Self::sync_android_auto_refresh_settings(&format!("{}.0", low_hz), &format!("{}.0", high_hz));
                let _ = Self::run_cmd("cmd", &["display", "clear-user-preferred-display-mode", "0"]);
                let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", "-1"]);
                WAS_HZ_LOCKED.store(false, Ordering::Relaxed);
                CURRENT_DISPLAY_HZ.store(0, Ordering::Relaxed);
            }
            "Display refresh rate restored to OEM baseline.".to_string()
        } else {
            "No refresh rate override active (baseline intact).".to_string()
        }
    }

    fn write_panel_fps_nodes(target_str: &str) {
        const PANEL_FPS_NODES: [&str; 4] = [
            "/proc/driver/disp_fps",
            "/sys/devices/virtual/graphics/fb0/mode",
            "/sys/class/graphics/fb0/mode",
            "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/fps",
        ];
        for node in PANEL_FPS_NODES {
            Self::write_opt(node, target_str);
        }
    }

    pub fn active_refresh_rate_hz() -> u32 {
        let cur = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);
        if cur > 0 {
            return cur;
        }
        ConfigStore::get("display_touch.refresh_rate_lock")
            .and_then(|v| v.parse::<u32>().ok())
            .filter(|&hz| hz >= 30)
            .unwrap_or(60)
    }

    pub(crate) fn parse_nvt_game_mode_state(raw: &str) -> Option<bool> {
        let trimmed = raw.trim();
        if trimmed == "1" || trimmed.contains("game_mode=1") {
            Some(true)
        } else if trimmed == "0" || trimmed.contains("game_mode=0") {
            Some(false)
        } else {
            None
        }
    }

    fn sync_nvt_game_mode(is_gaming_or_perf: bool) {
        let path = Path::new("/proc/nvt_game_mode");
        if !path.exists() {
            return;
        }
        let user_forced = ConfigStore::get("display_touch.nvt_game_mode")
            .map(|v| matches!(v.trim().to_ascii_lowercase().as_str(), "true" | "1"))
            .unwrap_or(false);
        let enable = is_gaming_or_perf || user_forced;
        let state_code = if enable { 2u32 } else { 1u32 };
        if LAST_NVT_GAMING_STATE.load(Ordering::Relaxed) == state_code {
            return;
        }
        if let Ok(raw) = fs::read_to_string(path) {
            if Self::parse_nvt_game_mode_state(&raw) == Some(enable) {
                LAST_NVT_GAMING_STATE.store(state_code, Ordering::Relaxed);
                return;
            }
        }
        if NVT_WRITE_IN_FLIGHT
            .compare_exchange(false, true, Ordering::AcqRel, Ordering::Relaxed)
            .is_ok()
        {
            std::thread::spawn(move || {
                Self::write_opt("/proc/nvt_game_mode", if enable { "1" } else { "0" });
                LAST_NVT_GAMING_STATE.store(state_code, Ordering::Relaxed);
                NVT_WRITE_IN_FLIGHT.store(false, Ordering::Release);
            });
        }
    }

    /// Aligns CFS scheduler preemption tightness & HWC/Touch responsiveness to active display refresh rate:
    /// - High refresh (>= 90Hz): scales preemption latency proportionally to frame period (90Hz ~7.5ms,
    ///   120Hz ~6.25ms, 144Hz ~5.2ms) without locking Novatek touch game mode during desktop Auto idle.
    /// - Standard 60Hz (16.67ms/frame): preserves 60Hz cache-affinity tuning (8ms / 1.5ms / 1.5ms / 1.5ms)
    ///   and explicitly releases Novatek game mode when not actively gaming.
    pub(crate) fn resolve_dynamic_game_hz(
        measured_fps: Option<f64>,
        _current_hz: u32,
        supported_rates: &[u32],
        low_fps_streak: u8,
    ) -> Option<u32> {
        if supported_rates.is_empty() {
            return None;
        }
        let fps = measured_fps?;
        if fps < 18.0 {
            return None;
        }
        let low_hz = *supported_rates.first()?;
        let high_hz = *supported_rates.last()?;
        if fps > 94.0 {
            Some(high_hz)
        } else if fps > 66.0 {
            supported_rates
                .iter()
                .copied()
                .find(|&r| r >= 90)
                .or(Some(high_hz))
        } else if fps <= 62.5 && low_fps_streak >= 3 {
            Some(low_hz)
        } else {
            None
        }
    }

    pub(crate) fn resolve_surfaceflinger_nice(target_hz: u32, is_gaming_or_perf: bool) -> i32 {
        if target_hz >= 90 || is_gaming_or_perf {
            -20
        } else {
            -10
        }
    }

    fn sync_cfs_and_hwc_for_hz(target_hz: u32, is_gaming_or_perf: bool) {
        Self::sync_nvt_game_mode(is_gaming_or_perf);
        let active_game = is_gaming_or_perf || Path::new("/dev/lynx_active_game").exists();
        if target_hz >= 90 || is_gaming_or_perf {
            // Aligned with HardwareTranslator performance/extreme (6ms / 1ms / 0.75ms)
            Self::write_opt("/proc/sys/kernel/sched_latency_ns", "6000000");
            Self::write_opt("/proc/sys/kernel/sched_min_granularity_ns", "1000000");
            Self::write_opt("/proc/sys/kernel/sched_wakeup_granularity_ns", "750000");
            Self::write_opt("/proc/sys/kernel/sched_migration_cost_ns", "500000");
            // Keep NT36672C SPI at user-configured safe speed (<= 15MHz; 20MHz degrades flex signal integrity to fw_ver=0xFF)
            if Path::new("/proc/nvt_spi_speed").exists() {
                let desired_spi = ConfigStore::get("display_touch.nvt_spi_speed_hz")
                    .and_then(|s| s.trim().parse::<i64>().ok())
                    .unwrap_or(crate::subsystems::touch_precision::TouchPrecisionController::DEFAULT_SPI_SPEED_HZ)
                    .clamp(4_800_000, 15_000_000)
                    .to_string();
                if !std::fs::read_to_string("/proc/nvt_spi_speed").map(|s| s.contains(&desired_spi)).unwrap_or(false) {
                    Self::write_opt("/proc/nvt_spi_speed", &desired_spi);
                }
            }
            let _ = Self::run_cmd("setprop", &["persist.sys.sf.disable_hwc_overlays", "0"]);
            // Keep SurfaceFlinger & HWC composer in top-app & elevate VSyncThread_0 to SCHED_FIFO
            crate::subsystems::game::GameController::prioritize_surfaceflinger(-20);
        } else {
            let active_prof = ConfigStore::get("active_profile").unwrap_or_default().to_ascii_lowercase();
            let lat_ns = if active_prof == "powersave" { "12000000" } else { "10000000" };
            // Aligned with HardwareTranslator balance (10ms / 3ms / 2ms) & powersave (12ms / 3ms / 2ms)
            Self::write_opt("/proc/sys/kernel/sched_latency_ns", lat_ns);
            Self::write_opt("/proc/sys/kernel/sched_min_granularity_ns", "3000000");
            Self::write_opt("/proc/sys/kernel/sched_wakeup_granularity_ns", "2000000");
            Self::write_opt("/proc/sys/kernel/sched_migration_cost_ns", "500000");
            crate::subsystems::game::GameController::prioritize_surfaceflinger(
                Self::resolve_surfaceflinger_nice(target_hz, active_game),
            );
        }
    }

    /// Universally configures hardware composer, Android framework settings, and panel sysfs nodes.
    /// Used when a static fixed refresh rate is locked by the user.
    pub fn apply_hz_hardware(target_hz: u32, sf_id: Option<i32>) {
        // 1. Direct SurfaceFlinger HWC mode switch FIRST (sub-5ms visual transition)
        if let Some(id) = sf_id {
            let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", &id.to_string()]);
        }

        // 2. Kernel / Vendor Panel Sysfs Nodes & CFS/HWC alignment immediately
        let hz_str = format!("{}.0", target_hz);
        let target_str = target_hz.to_string();
        let active_prof = ConfigStore::get("active_profile").unwrap_or_else(|| "balance".to_string());
        let is_perf = matches!(active_prof.as_str(), "performance" | "extreme");
        Self::write_panel_fps_nodes(&target_str);
        Self::sync_cfs_and_hwc_for_hz(target_hz, is_perf);

        // 3. Synchronize Android Settings Provider & DisplayManager in ONE batched shell invocation
        // (avoids 8x serial Java `settings`/`cmd` forks that previously stalled transition for ~2s),
        // then re-assert SurfaceFlinger 1035 so DisplayManager policy updates never override the lock.
        let modes = Self::get_display_modes();
        let w = modes.width;
        let h = modes.height;
        std::thread::spawn(move || {
            if w > 0 && h > 0 {
                let _ = Self::run_cmd(
                    "cmd",
                    &[
                        "display",
                        "set-user-preferred-display-mode",
                        &w.to_string(),
                        &h.to_string(),
                        &target_str,
                        "0",
                    ],
                );
            }
            Self::sync_android_refresh_settings(&hz_str, &target_str);
            if let Some(id) = sf_id {
                if Self::effective_refresh_lock_hz() == target_hz {
                    let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", &id.to_string()]);
                }
            }
        });
    }

    /// Returns the active per-app `targetRefreshRate` rule resolved from `app_rules.json`/`app_rules.tsv` (0 = unset).
    pub fn active_app_rule_hz() -> u32 {
        ACTIVE_APP_RULE_HZ.load(Ordering::Relaxed)
    }

    pub(crate) fn resolve_app_rule_hz(requested: Option<u32>, supported_rates: &[u32]) -> Option<u32> {
        let req = requested.filter(|&hz| (30..=240).contains(&hz))?;
        if supported_rates.is_empty() {
            return Some(req);
        }
        if supported_rates.contains(&req) {
            return Some(req);
        }
        supported_rates
            .iter()
            .copied()
            .min_by_key(|&hz| hz.abs_diff(req))
    }

    /// Reads ephemeral session override (/dev/lynx_session_hz_override) first, then persistent config.json
    /// using fast `stat` mtime/size invalidation so UI changes are visible immediately with zero 1.5s rollback glitch.
    pub fn effective_refresh_lock_hz() -> u32 {
        if let Ok(raw) = fs::read_to_string(SESSION_HZ_OVERRIDE_PATH) {
            if let Ok(hz) = raw.trim().parse::<u32>() {
                if hz > 0 {
                    return hz;
                }
            }
        }
        let cfg_path = ConfigStore::resolve_config_path();
        if let Ok(meta) = fs::metadata(&cfg_path) {
            let mtime_ms = meta
                .modified()
                .ok()
                .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                .map(|d| d.as_millis() as u64)
                .unwrap_or(0);
            let size = meta.len();
            let prev_mtime = LAST_CFG_MTIME_MS.load(Ordering::Relaxed);
            let prev_size = LAST_CFG_SIZE.load(Ordering::Relaxed);
            if prev_mtime != 0 && prev_mtime == mtime_ms && prev_size == size {
                return CACHED_REFRESH_LOCK_HZ.load(Ordering::Relaxed);
            }
            let parsed = ConfigStore::get("display_touch.refresh_rate_lock")
                .and_then(|v| v.parse::<u32>().ok())
                .unwrap_or(0);
            CACHED_REFRESH_LOCK_HZ.store(parsed, Ordering::Relaxed);
            LAST_CFG_MTIME_MS.store(mtime_ms.max(1), Ordering::Relaxed);
            LAST_CFG_SIZE.store(size, Ordering::Relaxed);
            return parsed;
        }
        CACHED_REFRESH_LOCK_HZ.load(Ordering::Relaxed)
    }

    /// Smooth zero-jitter adaptive rate adjustment for Auto mode.
    /// Switches SurfaceFlinger HWC & panel sysfs cleanly while keeping Android's Auto bounds (min < peak, user=0).
    pub fn apply_hz_auto(target_hz: u32, sf_id: Option<i32>) {
        Self::apply_hz_auto_state(target_hz, sf_id, false, false);
    }

    pub(crate) fn should_lock_android_refresh_bounds(is_gaming_or_perf: bool, active_game_marker: bool) -> bool {
        is_gaming_or_perf || active_game_marker
    }

    pub(crate) fn should_lock_steady_hz_bounds(
        is_gaming_or_perf: bool,
        is_social_feed: bool,
        active_game_marker: bool,
    ) -> bool {
        Self::should_lock_android_refresh_bounds(is_gaming_or_perf, active_game_marker) || is_social_feed
    }

    pub(crate) fn should_skip_touch_hz_boost(
        lock_hz: u32,
        steady_social_locked: bool,
        steady_game_or_rule_locked: bool,
        active_app_rule_hz: u32,
        active_game_marker: bool,
    ) -> bool {
        lock_hz > 0
            || steady_social_locked
            || steady_game_or_rule_locked
            || active_app_rule_hz > 0
            || active_game_marker
    }

    pub(crate) fn select_social_feed_steady_hz(supported_rates: &[u32]) -> u32 {
        if supported_rates.len() >= 3 {
            supported_rates[supported_rates.len() / 2]
        } else {
            supported_rates.last().copied().unwrap_or(60)
        }
    }

    /// Heavy 3D RPG/gacha titles capped to 30/60 FPS on Android do not benefit from 90/120 Hz
    /// panel scanout; locking them at 60 Hz unless overridden by an explicit per-app rule slashes
    /// SurfaceFlinger/SystemUI CPU overhead, display power draw, and thermal soak.
    pub(crate) fn is_60fps_capped_game(pkg: &str) -> bool {
        let p = pkg.trim().to_ascii_lowercase();
        if p.is_empty() {
            return false;
        }
        matches!(
            p.as_str(),
            "com.mihoyo.genshinimpact"
                | "com.mihoyo.yuanshen"
                | "com.hoyoverse.hkrpgoversea"
                | "com.mihoyo.hkrpg"
                | "com.hoyoverse.nap"
        ) || p.starts_with("com.kurogame.wutheringwaves")
    }

    fn apply_hz_auto_state(
        target_hz: u32,
        sf_id: Option<i32>,
        is_gaming_or_perf: bool,
        is_social_feed: bool,
    ) {
        let target_str = target_hz.to_string();

        // 1. Direct SurfaceFlinger HWC mode switch (instant zero-latency mode change)
        if let Some(id) = sf_id {
            let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", &id.to_string()]);
        }

        // 2. Kernel / Vendor Panel Sysfs Nodes & CFS/HWC alignment (never force NVT touch game mode for social feeds)
        Self::write_panel_fps_nodes(&target_str);
        Self::sync_cfs_and_hwc_for_hz(target_hz, is_gaming_or_perf);

        // 3. Keep Android settings locked to target_hz during gaming/perf or short-form social video feeds
        // to block 120<->60Hz VFP mid-video blinks; elsewhere keep genuine Auto range (min < peak, user = 0).
        let lock_bounds = Self::should_lock_steady_hz_bounds(
            is_gaming_or_perf,
            is_social_feed,
            Path::new("/dev/lynx_active_game").exists(),
        );
        let modes = Self::get_display_modes();
        let low_str = format!("{}.0", modes.supported_rates.first().copied().unwrap_or(60));
        let high_str = format!("{}.0", modes.supported_rates.last().copied().unwrap_or(target_hz));
        let lock_hz_str = format!("{}.0", target_hz);
        std::thread::spawn(move || {
            if lock_bounds {
                Self::sync_android_game_lock_refresh_settings(&lock_hz_str, &target_str);
            } else {
                Self::sync_android_auto_refresh_settings(&low_str, &high_str);
            }
        });
    }

    fn sync_android_game_lock_refresh_settings(hz_str: &str, target_str: &str) {
        let key = Self::encode_android_hz_key(target_str, target_str, true);
        if LAST_ANDROID_HZ_KEY.swap(key, Ordering::Relaxed) == key {
            return;
        }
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
        let _ = Self::run_cmd("sh", &["-c", &cmd]);
    }

    fn sync_android_auto_refresh_settings(min_hz_str: &str, peak_hz_str: &str) {
        let key = Self::encode_android_hz_key(min_hz_str, peak_hz_str, false);
        if LAST_ANDROID_HZ_KEY.swap(key, Ordering::Relaxed) == key {
            return;
        }
        let cmd = format!(
            "settings put system min_refresh_rate {min} 2>/dev/null; \
             settings put system peak_refresh_rate {peak} 2>/dev/null; \
             settings put system user_refresh_rate 0 2>/dev/null; \
             settings put secure user_refresh_rate 0 2>/dev/null; \
             settings put global min_refresh_rate {min} 2>/dev/null; \
             settings put global peak_refresh_rate {peak} 2>/dev/null; \
             settings put global user_refresh_rate 0 2>/dev/null; \
             ir=$(settings get global infinix_refresh_rate_mode 2>/dev/null); \
             [ -n \"$ir\" ] && [ \"$ir\" != \"null\" ] && settings put global infinix_refresh_rate_mode 0 2>/dev/null",
            min = min_hz_str,
            peak = peak_hz_str,
        );
        let _ = Self::run_cmd("sh", &["-c", &cmd]);
    }

    fn encode_android_hz_key(min_hz_str: &str, peak_hz_str: &str, locked: bool) -> u64 {
        let min_v = min_hz_str.split('.').next().and_then(|s| s.parse::<u64>().ok()).unwrap_or(0);
        let peak_v = peak_hz_str.split('.').next().and_then(|s| s.parse::<u64>().ok()).unwrap_or(0);
        (min_v << 17) | (peak_v << 1) | if locked { 1 } else { 0 }
    }

    fn sync_android_refresh_settings(hz_str: &str, target_str: &str) {
        let cmd = format!(
            "settings put system min_refresh_rate {hz} 2>/dev/null; \
             settings put system peak_refresh_rate {hz} 2>/dev/null; \
             settings put system user_refresh_rate {t} 2>/dev/null; \
             settings put secure user_refresh_rate {t} 2>/dev/null; \
             settings put global min_refresh_rate {hz} 2>/dev/null; \
             settings put global peak_refresh_rate {hz} 2>/dev/null; \
             settings put global user_refresh_rate {t} 2>/dev/null; \
             ir=$(settings get global infinix_refresh_rate_mode 2>/dev/null); \
             [ -n \"$ir\" ] && [ \"$ir\" != \"null\" ] && settings put global infinix_refresh_rate_mode {t} 2>/dev/null; \
             tr=$(settings get system tran_refresh_mode 2>/dev/null); \
             [ -n \"$tr\" ] && [ \"$tr\" != \"null\" ] && settings put system tran_refresh_mode {t} 2>/dev/null",
            hz = hz_str,
            t = target_str,
        );
        let _ = Self::run_cmd("sh", &["-c", &cmd]);
    }

    pub fn has_multi_hz() -> bool {
        static HAS_MULTI_HZ: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
        *HAS_MULTI_HZ.get_or_init(|| Self::get_display_modes().supported_rates.len() > 1)
    }

    pub fn current_active_hz_fast() -> u32 {
        let cur = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);
        if cur > 0 {
            cur
        } else {
            Self::get_display_modes()
                .supported_rates
                .last()
                .copied()
                .unwrap_or(60)
        }
    }

    /// Immediate sub-1ms hardware touch boost notification triggered by TouchDetector thread.
    /// Elevates SurfaceFlinger HWC mode to high_hz ceiling with zero latency on touch contact when in Auto mode.
    pub fn on_hardware_touch() {
        if !Self::has_multi_hz() {
            return;
        }
        let prof = crate::state::ConfigStore::get("active_profile").unwrap_or_default();
        let prof_lc = prof.trim().to_ascii_lowercase();
        if prof_lc == "powersave" || prof_lc == "dormant" {
            return;
        }
        let modes = Self::get_display_modes();

        if Self::should_skip_touch_hz_boost(
            Self::effective_refresh_lock_hz(),
            STEADY_SOCIAL_HZ_LOCKED.load(Ordering::Relaxed),
            WAS_GAME_HZ_LOCKED.load(Ordering::Relaxed),
            ACTIVE_APP_RULE_HZ.load(Ordering::Relaxed),
            Path::new("/dev/lynx_active_game").exists(),
        ) {
            return;
        }

        let high_hz = modes.supported_rates.last().copied().unwrap_or(60);
        let cur = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);
        if cur != high_hz {
            CURRENT_DISPLAY_HZ.store(high_hz, Ordering::Relaxed);
            let now_ms = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap_or_default()
                .as_millis() as u64;
            LAST_HZ_CHANGE_MS.store(now_ms, Ordering::Relaxed);

            // 1. Direct sub-1ms kernel panel sysfs write inline on touch contact
            let nodes = [
                "/proc/driver/disp_fps",
                "/sys/devices/virtual/graphics/fb0/mode",
                "/sys/class/graphics/fb0/mode",
                "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/fps",
            ];
            for node in nodes {
                Self::write_opt(node, &high_hz.to_string());
            }

            // 2. Offload SurfaceFlinger Binder IPC & settings sync off the input event reader thread
            let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == high_hz).map(|(_, id)| *id);
            let lock_bounds = Self::should_lock_steady_hz_bounds(
                false,
                WAS_GAME_HZ_LOCKED.load(Ordering::Relaxed),
                Path::new("/dev/lynx_active_game").exists(),
            );
            let low_str = format!("{}.0", modes.supported_rates.first().copied().unwrap_or(60));
            let high_str = format!("{}.0", high_hz);
            let high_int_str = high_hz.to_string();
            std::thread::spawn(move || {
                if let Some(id) = sf_id {
                    let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", &id.to_string()]);
                }
                if lock_bounds {
                    Self::sync_android_game_lock_refresh_settings(&high_str, &high_int_str);
                } else {
                    Self::sync_android_auto_refresh_settings(&low_str, &high_str);
                }
            });
        }
    }

    /// Autonomous Universal Multi-Factor Dynamic Display Governor tick executed on every daemon cycle.
    /// Scales physical display refresh rate instantly (0 ms) on touch, drops to low-rate during media/reading,
    /// and locks to high-rate during gaming to prevent mode-switching flickers.
    pub(crate) fn is_launcher_package(pkg: &str) -> bool {
        let p = pkg.trim().to_ascii_lowercase();
        p.contains("launcher")
            || p.contains("miui.home")
            || p.contains("quickstep")
            || p.contains("trebuchet")
    }

    pub(crate) fn is_static_or_reading_app(pkg: &str) -> bool {
        let p = pkg.trim().to_ascii_lowercase();
        p.contains("kindle")
            || p.contains("tachiyomi")
            || p.contains("mihon")
            || p.contains("moonreader")
            || p.contains("readera")
            || p.contains("adobe.reader")
            || p.contains("wps")
            || p.contains("maps")
            || p.contains("waze")
            || p.contains("clock")
            || p.contains("deskclock")
            || p.contains("calculator")
            || p.contains("gallery")
            || p.contains("photos")
    }

    /// Immediately restores high refresh rate on physical screen wake so post-deep-sleep gestures
    /// and Recents transitions never start stuck at 60Hz.
    #[inline]
    pub(crate) fn is_within_app_switch_grace(now_ms: u64, last_switch_ms: u64, grace_ms: u64) -> bool {
        last_switch_ms > 0 && now_ms.saturating_sub(last_switch_ms) < grace_ms
    }

    fn fnv1a_pkg_hash(pkg: &str) -> u64 {
        let mut hash: u64 = 0xcbf29ce484222325;
        for &b in pkg.as_bytes() {
            hash ^= b as u64;
            hash = hash.wrapping_mul(0x100000001b3);
        }
        hash.max(1)
    }

    pub fn on_screen_wake(active_profile: &str) {
        if active_profile == "powersave" || active_profile == "dormant" || !Self::has_multi_hz() {
            return;
        }
        let modes = Self::get_display_modes();
        STEADY_SOCIAL_HZ_LOCKED.store(false, Ordering::Relaxed);
        let high_hz = modes.supported_rates.last().copied().unwrap_or(60);
        let lock_cfg = Self::effective_refresh_lock_hz();
        let target_hz = if lock_cfg > 0 { lock_cfg } else { high_hz };
        let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == target_hz).map(|(_, id)| *id);

        Self::write_panel_fps_nodes(&target_hz.to_string());
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;
        CURRENT_DISPLAY_HZ.store(target_hz, Ordering::Relaxed);
        LAST_HZ_CHANGE_MS.store(now_ms, Ordering::Relaxed);

        let is_perf = matches!(active_profile, "performance" | "extreme");
        std::thread::spawn(move || {
            if let Some(id) = sf_id {
                let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", &id.to_string()]);
            }
            Self::sync_cfs_and_hwc_for_hz(target_hz, is_perf);
        });
    }

    pub(crate) fn game_fps_probe_interval_ms(
        is_capped_60_game: bool,
        cached_hz: u32,
        low_fps_streak: u32,
    ) -> u64 {
        if is_capped_60_game || (cached_hz > 0 && low_fps_streak >= 3) {
            30_000
        } else {
            5_000
        }
    }

    fn sync_external_refresh_rate_request(now_ms: u64) {
        let last_poll = LAST_EXTERNAL_RR_POLL_MS.load(Ordering::Relaxed);
        if now_ms.saturating_sub(last_poll) < 2000 {
            return;
        }
        LAST_EXTERNAL_RR_POLL_MS.store(now_ms, Ordering::Relaxed);
        let xml_path = Path::new("/data/system/users/0/settings_global.xml");
        let initialized = EXTERNAL_RR_SYNC_INIT.load(Ordering::Relaxed);
        if !crate::hardware::ChargingRegulator::settings_global_changed_or_fallback(
            xml_path,
            initialized,
            &LAST_RR_SETTINGS_MTIME_NS,
            now_ms / 1000,
            &LAST_RR_SETTINGS_FALLBACK_EPOCH,
        ) {
            return;
        }
        let ts_raw = match Self::run_cmd("settings", &["get", "global", "infinix_refresh_rate_sync_ts"]) {
            Ok(out) => String::from_utf8_lossy(&out.stdout).trim().to_string(),
            Err(_) => return,
        };
        let ts = match ts_raw.parse::<u64>() {
            Ok(v) if v > 0 => v,
            _ => {
                EXTERNAL_RR_SYNC_INIT.store(true, Ordering::Relaxed);
                return;
            }
        };
        if !EXTERNAL_RR_SYNC_INIT.swap(true, Ordering::AcqRel) {
            LAST_EXTERNAL_RR_SYNC_TS.store(ts, Ordering::Relaxed);
            return;
        }
        let prev_ts = LAST_EXTERNAL_RR_SYNC_TS.load(Ordering::Relaxed);
        if ts <= prev_ts {
            return;
        }
        LAST_EXTERNAL_RR_SYNC_TS.store(ts, Ordering::Relaxed);
        let mode_raw = match Self::run_cmd("settings", &["get", "global", "infinix_refresh_rate_mode"]) {
            Ok(out) => String::from_utf8_lossy(&out.stdout).trim().to_string(),
            Err(_) => return,
        };
        let req_mode = mode_raw.parse::<u32>().unwrap_or(0);
        let _ = fs::remove_file(SESSION_HZ_OVERRIDE_PATH);
        let _ = ConfigStore::set(
            "display_touch.refresh_rate_lock",
            &req_mode.to_string(),
            "val",
        );
        CACHED_REFRESH_LOCK_HZ.store(req_mode, Ordering::Relaxed);
        LAST_CFG_MTIME_MS.store(0, Ordering::Relaxed);
        LAST_CFG_SIZE.store(0, Ordering::Relaxed);

        let modes = Self::get_display_modes();
        if req_mode == 0 {
            WAS_HZ_LOCKED.store(false, Ordering::Relaxed);
            STEADY_SOCIAL_HZ_LOCKED.store(false, Ordering::Relaxed);
            let low_hz = modes.supported_rates.first().copied().unwrap_or(60);
            let high_hz = modes.supported_rates.last().copied().unwrap_or(low_hz);
            let _ = Self::run_cmd("cmd", &["display", "clear-user-preferred-display-mode", "0"]);
            let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", "-1"]);
            Self::sync_android_auto_refresh_settings(&format!("{}.0", low_hz), &format!("{}.0", high_hz));
            CURRENT_DISPLAY_HZ.store(0, Ordering::Relaxed);
            Logger::info("[DISPLAY] External sync -> Auto adaptive refresh rate");
        } else {
            let chosen = Self::resolve_app_rule_hz(Some(req_mode), &modes.supported_rates).unwrap_or(req_mode);
            let sf_id = modes.sf_modes.iter().find(|(hz, _)| *hz == chosen).map(|(_, id)| *id);
            WAS_HZ_LOCKED.store(true, Ordering::Relaxed);
            Self::apply_hz_hardware(chosen, sf_id);
            CURRENT_DISPLAY_HZ.store(chosen, Ordering::Relaxed);
            Logger::info(format!("[DISPLAY] External sync -> locked {} Hz", chosen));
        }
    }

    pub fn tick_dynamic_display_scaler(
        fg_app: Option<&ForegroundApp>,
        active_profile: &str,
        is_screen_on: bool,
        is_multitask: bool,
    ) {
        if !is_screen_on || active_profile == "dormant" {
            return;
        }
        let is_actual_game_single_hz = fg_app
            .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
            .unwrap_or(false);
        if !Self::has_multi_hz() {
            // Single-Hz (60 Hz) panels still need /proc/nvt_game_mode reset when leaving a game or entering powersave!
            let want_nvt_game = active_profile != "powersave"
                && (active_profile == "performance" || active_profile == "extreme" || is_actual_game_single_hz);
            if Path::new("/proc/nvt_game_mode").exists() {
                let target = if want_nvt_game { "1" } else { "0" };
                let _ = SysfsWriter::write("/proc/nvt_game_mode", target, WriteMode::Direct);
            }
            return;
        }

        let now_poll_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;
        Self::sync_external_refresh_rate_request(now_poll_ms);

        let modes = Self::get_display_modes();

        // Check ephemeral session lock (/dev/lynx_session_hz_override) OR persistent config.json lock
        let lock_cfg = Self::effective_refresh_lock_hz();

        if lock_cfg > 0 {
            // Explicit fixed rate active (persistent user lock OR ephemeral HUD/per-app game session)!
            WAS_HZ_LOCKED.store(true, Ordering::Relaxed);
            STEADY_SOCIAL_HZ_LOCKED.store(false, Ordering::Relaxed);
            let locked_rate = lock_cfg;

            if CURRENT_DISPLAY_HZ.load(Ordering::Relaxed) != locked_rate {
                let sf_id = modes.sf_modes.iter().find(|(hz, _)| *hz == locked_rate).map(|(_, id)| *id);
                Self::apply_hz_hardware(locked_rate, sf_id);
                CURRENT_DISPLAY_HZ.store(locked_rate, Ordering::Relaxed);
            }
            return;
        }

        // Transitioned from locked session (persistent or ephemeral game Hz) back to Auto (0)!
        if WAS_HZ_LOCKED.swap(false, Ordering::Relaxed) {
            STEADY_SOCIAL_HZ_LOCKED.store(false, Ordering::Relaxed);
            let low_hz = modes.supported_rates.first().copied().unwrap_or(60);
            let high_hz = modes.supported_rates.last().copied().unwrap_or(low_hz);
            let _ = Self::run_cmd("cmd", &["display", "clear-user-preferred-display-mode", "0"]);
            let _ = Self::run_cmd("service", &["call", "SurfaceFlinger", "1035", "i32", "-1"]);
            Self::sync_android_auto_refresh_settings(&format!("{}.0", low_hz), &format!("{}.0", high_hz));
            CURRENT_DISPLAY_HZ.store(0, Ordering::Relaxed);
            Logger::info("[DISPLAY] Lock released -> restored Auto adaptive refresh rate bounds");
        }

        // ── Auto (Dynamic / Adaptive) Mode ─────────────────────────────────
        let low_hz = modes.supported_rates.first().copied().unwrap_or(60);
        let high_hz = modes.supported_rates.last().copied().unwrap_or(60);

        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        let cur_pkg_hash = fg_app
            .map(|a| Self::fnv1a_pkg_hash(&a.package))
            .unwrap_or(0);
        if cur_pkg_hash != 0 {
            let prev_hash = LAST_DISPLAY_PKG_HASH.swap(cur_pkg_hash, Ordering::Relaxed);
            if prev_hash != cur_pkg_hash {
                LAST_APP_SWITCH_MS.store(now_ms, Ordering::Relaxed);
            }
        }
        let is_app_switch_grace = Self::is_within_app_switch_grace(
            now_ms,
            LAST_APP_SWITCH_MS.load(Ordering::Relaxed),
            2200,
        );

        let is_actual_game_app = fg_app
            .map(|a| a.category == AppCategory::Game || a.category == AppCategory::Benchmark)
            .unwrap_or(false);
        let is_game = active_profile != "powersave"
            && (active_profile == "performance"
                || active_profile == "extreme"
                || is_actual_game_app);

        let is_media = fg_app.map(|a| a.category == AppCategory::Media).unwrap_or(false);
        let is_social_feed = is_media
            && fg_app
                .map(|a| {
                    let p = a.package.to_lowercase();
                    p.contains("instagram")
                        || p.contains("trill")
                        || p.contains("aweme")
                        || p.contains("tiktok")
                        || p.contains("musically")
                        || p.contains("twitter")
                        || p.contains("facebook")
                        || p.contains("snapchat")
                        || p.contains("kwai")
                        || p.contains("snackvideo")
                        || p.contains("barcelona")
                        || p.contains("threads")
                })
                .unwrap_or(false);

        // Tier-aware kinetic interaction window: keeps touch scrolling & multitasking (plus active
        // Launcher/Recents browsing) locked at peak Hz while stepping down cleanly when idle.
        let is_launcher = fg_app
            .map(|a| Self::is_launcher_package(&a.package))
            .unwrap_or(false);
        let effective_multitask = is_multitask || is_launcher;
        let is_static_reader = fg_app
            .map(|a| Self::is_static_or_reading_app(&a.package))
            .unwrap_or(false);
        let tier = crate::hardware::DeviceTier::cached_live();
        let (base_kinetic_ms, base_dwell_ms) = tier.balance_display_idle_windows_ms(effective_multitask, is_social_feed);
        let (kinetic_window_ms, dwell_ms) = if is_static_reader && !effective_multitask && !is_social_feed {
            (base_kinetic_ms.min(1200), base_dwell_ms.min(1200))
        } else {
            (base_kinetic_ms, base_dwell_ms)
        };

        let app_rule_hz = Self::resolve_app_rule_hz(
            fg_app.and_then(|a| a.target_refresh_rate),
            &modes.supported_rates,
        );
        ACTIVE_APP_RULE_HZ.store(app_rule_hz.unwrap_or(0), Ordering::Relaxed);
        let is_capped_60_game = is_game
            && app_rule_hz.is_none()
            && fg_app
                .map(|a| Self::is_60fps_capped_game(&a.package))
                .unwrap_or(false);

        let mut dynamic_game_hz: Option<u32> = None;
        if is_actual_game_app && app_rule_hz.is_none() && lock_cfg == 0 && active_profile != "powersave" {
            let last_probe = LAST_GAME_FPS_PROBE_MS.load(Ordering::Relaxed);
            let cached_before = GAME_DYNAMIC_HZ_CACHED.load(Ordering::Relaxed);
            let streak_before = GAME_LOW_FPS_STREAK.load(Ordering::Relaxed);
            let probe_interval =
                Self::game_fps_probe_interval_ms(is_capped_60_game, cached_before, streak_before);
            if now_ms.saturating_sub(last_probe) >= probe_interval {
                LAST_GAME_FPS_PROBE_MS.store(now_ms, Ordering::Relaxed);
                let measured = Self::run_cmd("dumpsys", &["SurfaceFlinger"])
                    .ok()
                    .and_then(|o| {
                        let s = String::from_utf8_lossy(&o.stdout);
                        crate::hud::frames::parse_hwc_fps_ring_buffer(&s).map(|(fps, _, _)| fps)
                    });
                if let Some(fps) = measured {
                    let prev_streak = GAME_LOW_FPS_STREAK.load(Ordering::Relaxed);
                    let next_streak = if fps >= 18.0 && fps <= 62.5 {
                        prev_streak.saturating_add(1).min(10)
                    } else if fps > 62.5 {
                        0
                    } else {
                        prev_streak
                    };
                    GAME_LOW_FPS_STREAK.store(next_streak, Ordering::Relaxed);
                    if let Some(chosen) = Self::resolve_dynamic_game_hz(
                        Some(fps),
                        CURRENT_DISPLAY_HZ.load(Ordering::Relaxed),
                        &modes.supported_rates,
                        next_streak as u8,
                    ) {
                        GAME_DYNAMIC_HZ_CACHED.store(chosen, Ordering::Relaxed);
                    }
                }
            }
            let cached = GAME_DYNAMIC_HZ_CACHED.load(Ordering::Relaxed);
            if cached > 0 {
                dynamic_game_hz = Some(cached);
            }
        } else {
            GAME_LOW_FPS_STREAK.store(0, Ordering::Relaxed);
            GAME_DYNAMIC_HZ_CACHED.store(0, Ordering::Relaxed);
        }

        let is_kinetic_active = TouchDetector::is_touch_recent(kinetic_window_ms)
            || TouchDetector::is_touch_moving(kinetic_window_ms)
            || TouchDetector::is_rapid_touch(150, 2)
            || is_app_switch_grace;

        let target_hz = if active_profile == "powersave" {
            // Powersave: Lock to Low Tier (60Hz) for maximum battery conservation
            low_hz
        } else if let Some(rule_hz) = app_rule_hz {
            // Per-App explicit targetRefreshRate rule (e.g. Genshin 60Hz, MLBB 120Hz) takes priority over generic high_hz
            rule_hz
        } else if let Some(dyn_hz) = dynamic_game_hz {
            // Universal closed-loop FPS-driven cadence matcher for ANY game (no package hardcode needed)
            dyn_hz
        } else if is_capped_60_game {
            // Fallback before first FPS probe completes for known 60FPS-capped RPGs
            low_hz
        } else if is_game {
            // Gaming without explicit Hz rule: Lock to High Tier continuously to eliminate panel switching flicker
            high_hz
        } else if effective_multitask && is_kinetic_active {
            // Multitasking (Split-Screen / Freeform / PiP) or active Recents/Launcher browsing:
            // Keep pinned at High Tier (120Hz) to guarantee zero compositor jank
            high_hz
        } else if is_media {
            if is_social_feed {
                // Short-form social video feeds (TikTok/Reels/Shorts): hold a steady intermediate rate
                // (e.g. 90Hz on 60/90/120Hz panels) with zero touch ping-pong to eliminate mid-video VFP blinks.
                Self::select_social_feed_steady_hz(&modes.supported_rates)
            } else {
                // Long-form video streaming (YouTube, Netflix, VLC, MX Player):
                // If actively touching / scrubbing timeline: High Tier (120Hz)
                // If watching video hands-off: Low Tier (60Hz) after 2s to match 24/30/60 FPS video and save ~35-40% battery
                if TouchDetector::is_touch_recent(1500) || TouchDetector::is_touch_moving(1500) {
                    high_hz
                } else {
                    low_hz
                }
            }
        } else if is_kinetic_active || CURRENT_DISPLAY_HZ.load(Ordering::Relaxed) == 0 {
            // Active touch / scrolling / initial screen wake: Zero Latency (0 ms) High Tier
            high_hz
        } else {
            // Stationary reading / deep idle: Drop to Low Tier (60Hz) for maximum panel power savings
            low_hz
        };

        Self::sync_nvt_game_mode(is_game);

        let social_steady_active = app_rule_hz.is_none() && is_social_feed && active_profile != "powersave" && !is_game;
        STEADY_SOCIAL_HZ_LOCKED.store(social_steady_active, Ordering::Relaxed);
        let enforce_exact_hz_lock =
            (app_rule_hz.is_some() || is_capped_60_game) && active_profile != "powersave";
        let lock_gaming_bounds = is_game || enforce_exact_hz_lock;
        let need_steady_lock = lock_gaming_bounds || social_steady_active;
        let was_steady_locked = WAS_GAME_HZ_LOCKED.swap(need_steady_lock, Ordering::Relaxed);
        let entered_steady_lock = need_steady_lock && !was_steady_locked;
        let exited_steady_lock = !need_steady_lock && was_steady_locked;

        let current_hz = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);
        if target_hz != current_hz {
            let last_change = LAST_HZ_CHANGE_MS.load(Ordering::Relaxed);
            // Instant apply on per-app / capped-60Hz game rule OR Instant Ramp-Up (0 ms) when target > current.
            // Tier-aware dwell time when stepping down to prevent visual flapping.
            if enforce_exact_hz_lock
                || target_hz > current_hz
                || now_ms.saturating_sub(last_change) >= dwell_ms
            {
                let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == target_hz).map(|(_, id)| *id);
                Self::apply_hz_auto_state(target_hz, sf_id, lock_gaming_bounds, is_social_feed);
                if is_game {
                    let t_cpu = Self::ged_target_cpu_remained_ns(target_hz, true);
                    Self::write_opt("/sys/module/ged/parameters/target_t_cpu_remained", t_cpu.to_string());
                }
                CURRENT_DISPLAY_HZ.store(target_hz, Ordering::Relaxed);
                LAST_HZ_CHANGE_MS.store(now_ms, Ordering::Relaxed);
                LAST_GAME_HZ_VERIFY_MS.store(now_ms, Ordering::Relaxed);
                Logger::info(format!(
                    "[DISPLAY] Dynamic Hz scale: {} Hz -> {} Hz (App: {:?}, Multitask: {})",
                    current_hz,
                    target_hz,
                    fg_app.map(|a| a.package.as_str()),
                    is_multitask
                ));
            }
        } else if entered_steady_lock || exited_steady_lock {
            let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == target_hz).map(|(_, id)| *id);
            Self::apply_hz_auto_state(target_hz, sf_id, lock_gaming_bounds, is_social_feed);
            LAST_GAME_HZ_VERIFY_MS.store(now_ms, Ordering::Relaxed);
        } else if need_steady_lock && (target_hz >= 90 || enforce_exact_hz_lock) {
            // Anti-drift guard: every 30s during gaming, per-app Hz lock, or social-feed playback,
            // verify SurfaceFlinger's real activeMode was not drifted by Android DisplayModeDirector.
            let last_verify = LAST_GAME_HZ_VERIFY_MS.load(Ordering::Relaxed);
            if now_ms.saturating_sub(last_verify) >= 30_000 {
                LAST_GAME_HZ_VERIFY_MS.store(now_ms, Ordering::Relaxed);
                if let Some(live_hz) = Self::probe_live_active_hz() {
                    if live_hz + 5 < target_hz
                        || (enforce_exact_hz_lock && live_hz > target_hz + 5)
                    {
                        let sf_id = modes.sf_modes.iter().find(|(h, _)| *h == target_hz).map(|(_, id)| *id);
                        Self::apply_hz_auto_state(target_hz, sf_id, lock_gaming_bounds, is_social_feed);
                        LAST_HZ_CHANGE_MS.store(now_ms, Ordering::Relaxed);
                        Logger::info(format!(
                            "[DISPLAY] Anti-drift healed activeMode: {} Hz -> {} Hz (App: {:?})",
                            live_hz,
                            target_hz,
                            fg_app.map(|a| a.package.as_str())
                        ));
                    }
                }
            }
        }
    }

    /// Reads SurfaceFlinger's real active display refresh rate (e.g. `activeMode=60.00 Hz`) for anti-drift healing.
    fn probe_live_active_hz() -> Option<u32> {
        let out = Self::run_cmd("dumpsys", &["SurfaceFlinger"]).ok()?;
        let text = String::from_utf8_lossy(&out.stdout);
        for line in text.lines() {
            let trimmed = line.trim();
            if let Some(rest) = trimmed.strip_prefix("activeMode=") {
                let num = rest.split_whitespace().next()?;
                if let Ok(hz_f) = num.parse::<f32>() {
                    let hz = hz_f.round() as u32;
                    if (30..=360).contains(&hz) {
                        return Some(hz);
                    }
                }
            }
        }
        None
    }

    /// Returns current refresh rate settings as JSON.
    pub fn info_json() -> String {
        let min_rr = Self::run_cmd("settings", &["get", "system", "min_refresh_rate"])
            .ok()
            .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
            .filter(|s| !s.is_empty() && s != "null")
            .unwrap_or_else(|| "60.0".to_string());

        let peak_rr = Self::run_cmd("settings", &["get", "system", "peak_refresh_rate"])
            .ok()
            .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
            .filter(|s| !s.is_empty() && s != "null")
            .unwrap_or_else(|| "60.0".to_string());

        let has_override = Path::new("/dev/lynx_orig_min_rr").exists();
        let modes = Self::get_display_modes();
        let rates_str = modes
            .supported_rates
            .iter()
            .map(|r| r.to_string())
            .collect::<Vec<_>>()
            .join(",");

        let cur_hz = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);

        format!(
            "{{\"current_hz\":{},\"min_refresh_rate\":\"{}\",\"peak_refresh_rate\":\"{}\",\"supported_rates\":[{}],\"override_active\":{}}}",
            cur_hz, min_rr, peak_rr, rates_str, has_override
        )
    }

    /// Resolves live active refresh rate cleanly without hardcoding a panel ceiling.
    pub fn active_refresh_hz() -> u32 {
        let cached = CURRENT_DISPLAY_HZ.load(Ordering::Relaxed);
        if cached >= 30 {
            return cached.clamp(60, 240);
        }
        for key in ["peak_refresh_rate", "min_refresh_rate"] {
            if let Ok(out) = Self::run_cmd("settings", &["get", "system", key]) {
                let raw = String::from_utf8_lossy(&out.stdout).trim().to_string();
                if let Ok(val) = raw.parse::<f32>() {
                    let rounded = val.round() as u32;
                    if (30..=360).contains(&rounded) {
                        return rounded.clamp(60, 240);
                    }
                }
            }
        }
        Self::get_display_modes()
            .supported_rates
            .last()
            .copied()
            .unwrap_or(60)
            .clamp(60, 240)
    }

    /// Computes dynamic MediaTek GED CPU-remained frame budget (ns) matching display Hz.
    pub fn ged_target_cpu_remained_ns(hz: u32, gaming: bool) -> u64 {
        let safe_hz = hz.clamp(60, 240) as u64;
        let frame_ns = 1_000_000_000u64 / safe_hz;
        if gaming {
            frame_ns / 2
        } else {
            frame_ns
        }
    }
}

#[cfg(test)]
mod tests {
    use super::DisplayController;

    #[test]
    fn ged_target_cpu_remained_scales_with_refresh_rate() {
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(60, true), 8_333_333);
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(90, true), 5_555_555);
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(120, true), 4_166_666);
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(144, true), 3_472_222);
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(120, false), 8_333_333);
        assert_eq!(DisplayController::ged_target_cpu_remained_ns(30, false), 16_666_666);
    }

    #[test]
    fn parses_resolution_dimensions_and_rejects_invalid_tokens() {
        assert_eq!(DisplayController::parse_resolution_token("resolution=1080x2460"), Some((1080, 2460)));
        assert_eq!(DisplayController::parse_resolution_token("resolution=1440x3200"), Some((1440, 3200)));
        assert_eq!(DisplayController::parse_resolution_token("resolution=bad"), None);
    }

    #[test]
    fn parses_nvt_game_mode_proc_status_without_spurious_writes() {
        assert_eq!(
            DisplayController::parse_nvt_game_mode_state("game_mode=0 pid=0x6243 fw_ver=0x06"),
            Some(false)
        );
        assert_eq!(
            DisplayController::parse_nvt_game_mode_state("game_mode=1 pid=0x6243 fw_ver=0x06"),
            Some(true)
        );
        assert_eq!(DisplayController::parse_nvt_game_mode_state("1\n"), Some(true));
        assert_eq!(DisplayController::parse_nvt_game_mode_state(""), None);
    }

    #[test]
    fn android_refresh_bounds_lock_while_gaming_or_perf() {
        assert!(!DisplayController::should_lock_android_refresh_bounds(false, false));
        assert!(DisplayController::should_lock_android_refresh_bounds(true, false));
        assert!(DisplayController::should_lock_android_refresh_bounds(false, true));
        assert!(DisplayController::should_lock_android_refresh_bounds(true, true));
    }

    #[test]
    fn social_feed_steady_hz_locks_bounds_without_normal_app_leak() {
        assert!(!DisplayController::should_lock_steady_hz_bounds(false, false, false));
        assert!(DisplayController::should_lock_steady_hz_bounds(false, true, false));
        assert!(DisplayController::should_lock_steady_hz_bounds(true, false, false));
        assert!(DisplayController::should_lock_steady_hz_bounds(false, false, true));
    }

    #[test]
    fn resolves_per_app_refresh_rate_to_supported_panel_mode() {
        assert_eq!(DisplayController::resolve_app_rule_hz(Some(60), &[60, 90, 120]), Some(60));
        assert_eq!(DisplayController::resolve_app_rule_hz(Some(120), &[60, 90, 120]), Some(120));
        assert_eq!(DisplayController::resolve_app_rule_hz(Some(85), &[60, 120]), Some(60));
        assert_eq!(DisplayController::resolve_app_rule_hz(Some(100), &[60, 120]), Some(120));
        assert_eq!(DisplayController::resolve_app_rule_hz(None, &[60, 90, 120]), None);
        assert_eq!(DisplayController::resolve_app_rule_hz(Some(0), &[60, 90, 120]), None);
    }

    #[test]
    fn social_feed_selects_steady_intermediate_hz_and_blocks_touch_pingpong() {
        assert_eq!(DisplayController::select_social_feed_steady_hz(&[60, 90, 120]), 90);
        assert_eq!(DisplayController::select_social_feed_steady_hz(&[60, 120]), 120);
        assert_eq!(DisplayController::select_social_feed_steady_hz(&[60]), 60);
        assert!(!DisplayController::should_skip_touch_hz_boost(0, false, false, 0, false));
        assert!(DisplayController::should_skip_touch_hz_boost(90, false, false, 0, false));
        assert!(DisplayController::should_skip_touch_hz_boost(0, true, false, 0, false));
        assert!(DisplayController::should_skip_touch_hz_boost(0, false, true, 0, false));
        assert!(DisplayController::should_skip_touch_hz_boost(0, false, false, 60, false));
        assert!(DisplayController::should_skip_touch_hz_boost(0, false, false, 0, true));
    }

    #[test]
    fn identifies_launcher_packages_for_recents_multitasking_hz() {
        assert!(DisplayController::is_launcher_package("com.google.android.apps.nexuslauncher"));
        assert!(DisplayController::is_launcher_package("com.android.launcher3"));
        assert!(DisplayController::is_launcher_package("com.miui.home"));
        assert!(DisplayController::is_launcher_package("com.android.quickstep"));
        assert!(!DisplayController::is_launcher_package("com.zhiliaoapp.musically"));
        assert!(!DisplayController::is_launcher_package("com.whatsapp"));
    }

    #[test]
    fn identifies_static_or_reading_apps_for_battery_saving_60hz() {
        assert!(DisplayController::is_static_or_reading_app("com.amazon.kindle"));
        assert!(DisplayController::is_static_or_reading_app("app.mihon"));
        assert!(DisplayController::is_static_or_reading_app("com.google.android.apps.maps"));
        assert!(DisplayController::is_static_or_reading_app("com.google.android.deskclock"));
        assert!(DisplayController::is_static_or_reading_app("com.google.android.apps.photos"));
        assert!(!DisplayController::is_static_or_reading_app("com.infinix.parts"));
        assert!(!DisplayController::is_static_or_reading_app("com.zhiliaoapp.musically"));
        assert!(!DisplayController::is_static_or_reading_app("com.miHoYo.GenshinImpact"));
    }

    #[test]
    fn detects_60fps_capped_heavy_3d_games() {
        assert!(DisplayController::is_60fps_capped_game("com.miHoYo.GenshinImpact"));
        assert!(DisplayController::is_60fps_capped_game("com.HoYoverse.hkrpgoversea"));
        assert!(DisplayController::is_60fps_capped_game("com.HoYoverse.Nap"));
        assert!(DisplayController::is_60fps_capped_game("com.kurogame.wutheringwaves.global"));
        assert!(!DisplayController::is_60fps_capped_game("com.mobile.legends"));
        assert!(!DisplayController::is_60fps_capped_game("com.tencent.ig"));
        assert!(!DisplayController::is_60fps_capped_game("com.activision.callofduty.shooter"));
        assert!(!DisplayController::is_60fps_capped_game("com.riotgames.league.wildrift"));
        assert!(!DisplayController::is_60fps_capped_game("com.google.android.youtube"));
    }

    #[test]
    fn app_switch_grace_window_prevents_hz_ping_pong() {
        assert!(!DisplayController::is_within_app_switch_grace(10_000, 0, 4500));
        assert!(DisplayController::is_within_app_switch_grace(10_000, 8_000, 4500));
        assert!(DisplayController::is_within_app_switch_grace(12_499, 8_000, 4500));
        assert!(!DisplayController::is_within_app_switch_grace(12_500, 8_000, 4500));
    }

    #[test]
    fn resolve_surfaceflinger_nice_preserves_top_app_for_60hz_gaming() {
        assert_eq!(DisplayController::resolve_surfaceflinger_nice(120, false), -20);
        assert_eq!(DisplayController::resolve_surfaceflinger_nice(60, true), -20);
        assert_eq!(DisplayController::resolve_surfaceflinger_nice(60, false), -10);
    }

    #[test]
    fn resolve_dynamic_game_hz_matches_any_game_cadence_with_hysteresis() {
        let rates = [60, 90, 120];
        assert_eq!(DisplayController::resolve_dynamic_game_hz(None, 120, &rates, 5), None);
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(12.0), 120, &rates, 5), None);
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(59.8), 120, &rates, 2), None);
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(59.8), 120, &rates, 3), Some(60));
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(64.0), 60, &rates, 0), None);
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(88.0), 60, &rates, 0), Some(90));
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(118.0), 60, &rates, 0), Some(120));
        assert_eq!(DisplayController::resolve_dynamic_game_hz(Some(88.0), 60, &[60, 120], 0), Some(120));
    }

    #[test]
    fn game_fps_probe_interval_backs_off_when_cadence_settled() {
        assert_eq!(DisplayController::game_fps_probe_interval_ms(false, 0, 0), 5_000);
        assert_eq!(DisplayController::game_fps_probe_interval_ms(false, 60, 2), 5_000);
        assert_eq!(DisplayController::game_fps_probe_interval_ms(false, 60, 3), 30_000);
        assert_eq!(DisplayController::game_fps_probe_interval_ms(true, 0, 0), 30_000);
    }
}
