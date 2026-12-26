use std::fs;
use std::path::Path;
use std::process::Command;

use crate::state::ConfigStore;
use crate::subsystems::IrqTopology;

pub struct TouchPrecisionController;

impl TouchPrecisionController {
    const NVT_MICRO_GAIN_NODE: &'static str = "/proc/nvt_micro_gain";
    const NVT_EDGE_GUARD_NODE: &'static str = "/proc/nvt_edge_guard";
    const NVT_SPI_SPEED_NODE: &'static str = "/proc/nvt_spi_speed";
    const NVT_GAME_MODE_NODE: &'static str = "/proc/nvt_game_mode";
    const NVT_TOUCH_CMD_NODE: &'static str = "/proc/nvt_touch_cmd";
    const NVT_TOUCH_STATS_NODE: &'static str = "/proc/nvt_touch_stats";
    const NVT_IRQ_BIG_CORES_NODE: &'static str = "/proc/nvt_irq_big_cores";
    const KTCH_ENABLE_NODE: &'static str = "/proc/perfmgr/tchbst/kernel/tb_enable";
    const KTCH_DUR_NODE: &'static str = "/proc/perfmgr/tchbst/kernel/tb_duration_ms";
    const KTCH_EAS_NODE: &'static str = "/proc/perfmgr/tchbst/kernel/tb_eas_boost";

    pub const DEFAULT_MICRO_GAIN: i64 = 1;
    pub const DEFAULT_EDGE_GUARD_PX: i64 = 48;
    pub const DEFAULT_SPI_SPEED_HZ: i64 = 15_000_000;
    pub const DEFAULT_NVT_GAME_MODE: bool = false;
    pub const DEFAULT_NVT_HOP_FIX: bool = true;
    pub const DEFAULT_KTCH_ENABLED: bool = true;
    pub const DEFAULT_KTCH_DURATION_MS: i64 = 280;
    pub const DEFAULT_KTCH_EAS_BOOST: i64 = 80;
    pub const DEFAULT_TOUCH_IRQ_BIG_CORES: bool = true;

    fn read_str(key: &str, default: &str) -> String {
        ConfigStore::get(key)
            .map(|s| s.trim().trim_matches('"').to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| default.to_string())
    }

    fn read_bool(key: &str, default: bool) -> bool {
        match ConfigStore::get(key)
            .map(|s| s.trim().trim_matches('"').to_ascii_lowercase())
            .as_deref()
        {
            Some("true") | Some("1") | Some("yes") | Some("on") => true,
            Some("false") | Some("0") | Some("no") | Some("off") => false,
            _ => default,
        }
    }

    fn read_i64(key: &str, default: i64, min_v: i64, max_v: i64) -> i64 {
        ConfigStore::get(key)
            .and_then(|s| s.trim().trim_matches('"').parse::<i64>().ok())
            .unwrap_or(default)
            .clamp(min_v, max_v)
    }

    fn read_f64(key: &str, default: f64, min_v: f64, max_v: f64) -> f64 {
        ConfigStore::get(key)
            .and_then(|s| s.trim().trim_matches('"').parse::<f64>().ok())
            .filter(|v| v.is_finite())
            .unwrap_or(default)
            .clamp(min_v, max_v)
    }

    fn write_node_if_exists(path: &str, val: &str) -> bool {
        if !Path::new(path).exists() {
            return false;
        }
        fs::write(path, val).is_ok()
    }

    fn set_prop_reset_first(key: &str, val: &str) {
        let resetprop_candidates = [
            "/data/adb/ksu/bin/resetprop",
            "/data/adb/magisk/resetprop",
            "/data/adb/ap/bin/resetprop",
            "resetprop",
        ];
        for bin in resetprop_candidates {
            if !bin.contains('/') || Path::new(bin).exists() {
                if let Ok(st) = Command::new(bin)
                    .args(["-n", key, val])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status()
                {
                    if st.success() {
                        return;
                    }
                }
                if let Ok(st) = Command::new(bin)
                    .args([key, val])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status()
                {
                    if st.success() {
                        return;
                    }
                }
            }
        }
        let _ = Command::new("/system/bin/setprop")
            .args([key, val])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
    }

    pub fn configured_input_resampling() -> bool {
        Self::read_bool("display_touch.input_resampling", false)
    }

    pub fn is_boot_persist_enabled() -> bool {
        Self::read_bool("display_touch.touch_boot_persist", true)
    }

    pub fn is_edge_gesture_custom_enabled() -> bool {
        Self::read_bool("display_touch.edge_gesture_custom_enabled", false)
    }

    /// Probes native input binaries to verify `ro.input.resampling` is actually honored by the ROM.
    pub fn is_input_resampling_supported() -> bool {
        const NEEDLE: &[u8] = b"ro.input.resampling";
        const LIB_PATHS: &[&str] = &[
            "/system/lib64/libinput.so",
            "/system/lib/libinput.so",
            "/system/lib64/libinputflinger.so",
            "/system/lib/libinputflinger.so",
            "/vendor/lib64/libinput.so",
        ];
        for path in LIB_PATHS {
            if let Ok(bytes) = fs::read(path) {
                if bytes.windows(NEEDLE.len()).any(|w| w == NEEDLE) {
                    return true;
                }
            }
        }
        if let Ok(out) = Command::new("getprop").arg("ro.input.resampling").output() {
            let val = String::from_utf8_lossy(&out.stdout).trim().to_string();
            return !val.is_empty();
        }
        false
    }

    /// Applies kernel Novatek NT36672C, MTK KTCH, and touch IRQ affinity parameters from config.json.
    pub fn apply_kernel_hardware() -> usize {
        let mut applied = 0usize;

        let micro_gain = Self::read_i64("display_touch.nvt_micro_gain", Self::DEFAULT_MICRO_GAIN, 0, 12);
        let edge_guard = Self::read_i64("display_touch.nvt_edge_guard_px", Self::DEFAULT_EDGE_GUARD_PX, 0, 240);
        let spi_hz = Self::read_i64("display_touch.nvt_spi_speed_hz", Self::DEFAULT_SPI_SPEED_HZ, 4_800_000, 24_000_000);
        let game_mode = Self::read_bool("display_touch.nvt_game_mode", Self::DEFAULT_NVT_GAME_MODE);
        let hop_fix = Self::read_bool("display_touch.nvt_hop_fix", Self::DEFAULT_NVT_HOP_FIX);
        let jitter_lvl = Self::read_i64("display_touch.nvt_jitter_level", 0, 0, 3);
        let smooth_lvl = Self::read_i64("display_touch.nvt_smooth_level", 0, 0, 3);

        if Self::write_node_if_exists(Self::NVT_GAME_MODE_NODE, if game_mode { "1" } else { "0" }) {
            applied += 1;
        }
        if Self::write_node_if_exists(Self::NVT_SPI_SPEED_NODE, &spi_hz.to_string()) {
            applied += 1;
        }
        if Self::write_node_if_exists(Self::NVT_MICRO_GAIN_NODE, &micro_gain.to_string()) {
            applied += 1;
        }
        if Self::write_node_if_exists(Self::NVT_EDGE_GUARD_NODE, &edge_guard.to_string()) {
            applied += 1;
        }
        if Path::new(Self::NVT_TOUCH_CMD_NODE).exists() {
            if Self::write_node_if_exists(Self::NVT_TOUCH_CMD_NODE, if hop_fix { "0x75" } else { "0x76" }) {
                applied += 1;
            }
            if Self::write_node_if_exists(Self::NVT_TOUCH_CMD_NODE, &format!("0x7F 0x0C 0x{:02X}", jitter_lvl)) {
                applied += 1;
            }
            if Self::write_node_if_exists(Self::NVT_TOUCH_CMD_NODE, &format!("0x7F 0x0D 0x{:02X}", smooth_lvl)) {
                applied += 1;
            }
        }

        let ktch_en = Self::read_bool("display_touch.ktch_enabled", Self::DEFAULT_KTCH_ENABLED);
        let ktch_dur = Self::read_i64("display_touch.ktch_duration_ms", Self::DEFAULT_KTCH_DURATION_MS, 0, 2000);
        let ktch_eas = Self::read_i64("display_touch.ktch_eas_boost", Self::DEFAULT_KTCH_EAS_BOOST, 0, 100);
        if Self::write_node_if_exists(Self::KTCH_ENABLE_NODE, if ktch_en { "1" } else { "0" }) {
            applied += 1;
        }
        if Self::write_node_if_exists(Self::KTCH_DUR_NODE, &ktch_dur.to_string()) {
            applied += 1;
        }
        if Self::write_node_if_exists(Self::KTCH_EAS_NODE, &ktch_eas.to_string()) {
            applied += 1;
        }

        let touch_big_cores = Self::read_bool("display_touch.touch_irq_big_cores", Self::DEFAULT_TOUCH_IRQ_BIG_CORES);
        if Self::write_node_if_exists(Self::NVT_IRQ_BIG_CORES_NODE, if touch_big_cores { "1" } else { "0" }) {
            applied += 1;
        }
        let (irq_updates, kthread_updates) = IrqTopology::apply_touch_irq_and_kthreads(touch_big_cores);
        applied += irq_updates + kthread_updates;

        applied
    }

    /// Applies Android input pipeline props only when verified against loaded system binaries.
    pub fn apply_input_props() {
        if Self::is_input_resampling_supported() {
            let resamp = if Self::configured_input_resampling() { "true" } else { "false" };
            Self::set_prop_reset_first("ro.input.resampling", resamp);
        }
    }

    /// Applies Edge Back Gesture overlays, left/right inset scales, and ML confidence threshold.
    pub fn apply_edge_gesture() {
        let overlay = Self::read_str("display_touch.back_gesture_overlay", "narrow");
        let scale_l = format!("{:.2}", Self::read_f64("display_touch.back_gesture_scale_left", 0.18, 0.0, 2.0));
        let scale_r = format!("{:.2}", Self::read_f64("display_touch.back_gesture_scale_right", 0.18, 0.0, 2.0));
        let ml_enabled = Self::read_bool("display_touch.back_gesture_ml_enabled", true);
        let ml_thresh = Self::read_f64("display_touch.back_gesture_ml_threshold", 0.96, 0.50, 0.99);
        let ml_thresh_str = format!("{:.2}", ml_thresh);

        const OVERLAYS: &[(&str, &str)] = &[
            ("narrow", "com.android.internal.systemui.navbar.gestural_narrow_back"),
            ("wide", "com.android.internal.systemui.navbar.gestural_wide_back"),
            ("extra_wide", "com.android.internal.systemui.navbar.gestural_extra_wide_back"),
        ];
        for (tier, pkg) in OVERLAYS {
            let action = if *tier == overlay { "enable" } else { "disable" };
            let _ = Command::new("/system/bin/cmd")
                .args(["overlay", action, pkg])
                .stdin(std::process::Stdio::null())
                .stdout(std::process::Stdio::null())
                .stderr(std::process::Stdio::null())
                .status();
        }

        let _ = Command::new("/system/bin/settings")
            .args(["put", "secure", "back_gesture_inset_scale_left", &scale_l])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        let _ = Command::new("/system/bin/settings")
            .args(["put", "secure", "back_gesture_inset_scale_right", &scale_r])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();

        // Force SystemUI EdgeBackGestureHandler to reload threshold via a transient sentinel value
        let tmp_thresh = if (ml_thresh - 0.95).abs() > 0.005 { "0.951" } else { "0.961" };
        let _ = Command::new("/system/bin/device_config")
            .args(["put", "systemui", "use_back_gesture_ml_model", "false"])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        let _ = Command::new("/system/bin/device_config")
            .args(["put", "systemui", "back_gesture_ml_model_threshold", tmp_thresh])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        std::thread::sleep(std::time::Duration::from_millis(250));
        let _ = Command::new("/system/bin/device_config")
            .args(["put", "systemui", "back_gesture_ml_model_threshold", &ml_thresh_str])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
        let _ = Command::new("/system/bin/device_config")
            .args([
                "put",
                "systemui",
                "use_back_gesture_ml_model",
                if ml_enabled { "true" } else { "false" },
            ])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status();
    }

    /// Safe cold-boot restore: applies fast procfs/sysfs kernel hardware & resampling synchronously,
    /// leaving SystemUI overlay mutations strictly opt-in and non-blocking.
    pub fn apply_boot() -> String {
        if !Self::is_boot_persist_enabled() {
            return "Touch precision boot restore disabled by user.".to_string();
        }
        let count = Self::apply_kernel_hardware();
        Self::apply_input_props();
        if Self::is_edge_gesture_custom_enabled() {
            std::thread::spawn(|| {
                std::thread::sleep(std::time::Duration::from_secs(2));
                Self::apply_edge_gesture();
            });
        }
        format!(
            "Touch boot restore complete ({} kernel/IRQ nodes, gain={}, edge_custom={}).",
            count,
            Self::read_i64("display_touch.nvt_micro_gain", Self::DEFAULT_MICRO_GAIN, 0, 12),
            Self::is_edge_gesture_custom_enabled()
        )
    }

    pub fn apply_full() -> String {
        let count = Self::apply_kernel_hardware();
        Self::apply_input_props();
        if Self::is_edge_gesture_custom_enabled() {
            Self::apply_edge_gesture();
        }
        format!(
            "Touch Precision applied ({} kernel/IRQ nodes, resampling={}, gain={}, edge_custom={}).",
            count,
            Self::configured_input_resampling(),
            Self::read_i64("display_touch.nvt_micro_gain", Self::DEFAULT_MICRO_GAIN, 0, 12),
            Self::is_edge_gesture_custom_enabled()
        )
    }

    fn read_node_i64(path: &str) -> Option<i64> {
        fs::read_to_string(path).ok()?.trim().parse::<i64>().ok()
    }

    pub fn status_json() -> String {
        let nvt_present = Path::new(Self::NVT_MICRO_GAIN_NODE).exists();
        let nvt_irq_node_present = Path::new(Self::NVT_IRQ_BIG_CORES_NODE).exists();
        let ktch_present = Path::new(Self::KTCH_ENABLE_NODE).exists();
        let resampling_supported = Self::is_input_resampling_supported();
        let touch_irq_supported = nvt_irq_node_present
            || fs::read_to_string("/proc/interrupts")
                .map(|text| {
                    let tokens = IrqTopology::discover_touch_controller_tokens();
                    !IrqTopology::find_touch_irqs_in_proc(&text, &tokens).is_empty()
                })
                .unwrap_or(false);

        let gain = Self::read_node_i64(Self::NVT_MICRO_GAIN_NODE)
            .unwrap_or_else(|| Self::read_i64("display_touch.nvt_micro_gain", Self::DEFAULT_MICRO_GAIN, 0, 12));
        let edge_guard = Self::read_node_i64(Self::NVT_EDGE_GUARD_NODE)
            .unwrap_or_else(|| Self::read_i64("display_touch.nvt_edge_guard_px", Self::DEFAULT_EDGE_GUARD_PX, 0, 240));
        let nvt_irq_big = Self::read_node_i64(Self::NVT_IRQ_BIG_CORES_NODE)
            .map(|v| v != 0)
            .unwrap_or_else(|| Self::read_bool("display_touch.touch_irq_big_cores", Self::DEFAULT_TOUCH_IRQ_BIG_CORES));
        let game_mode = Self::read_node_i64(Self::NVT_GAME_MODE_NODE)
            .map(|v| v != 0)
            .unwrap_or_else(|| Self::read_bool("display_touch.nvt_game_mode", Self::DEFAULT_NVT_GAME_MODE));
        let spi_raw = fs::read_to_string(Self::NVT_SPI_SPEED_NODE).unwrap_or_default();
        let spi_hz = spi_raw
            .split_whitespace()
            .find_map(|tok| tok.strip_prefix("spi_hz=").and_then(|v| v.parse::<i64>().ok()))
            .unwrap_or_else(|| Self::read_i64("display_touch.nvt_spi_speed_hz", Self::DEFAULT_SPI_SPEED_HZ, 4_800_000, 24_000_000));

        let stats = fs::read_to_string(Self::NVT_TOUCH_STATS_NODE).unwrap_or_default();
        let ktch_enabled = Self::read_node_i64(Self::KTCH_ENABLE_NODE)
            .map(|v| v != 0)
            .unwrap_or_else(|| Self::read_bool("display_touch.ktch_enabled", Self::DEFAULT_KTCH_ENABLED));
        let ktch_dur = Self::read_node_i64(Self::KTCH_DUR_NODE).unwrap_or(Self::DEFAULT_KTCH_DURATION_MS);
        let ktch_eas = Self::read_node_i64(Self::KTCH_EAS_NODE).unwrap_or(Self::DEFAULT_KTCH_EAS_BOOST);
        let stats_quoted = crate::utils::json::quote(stats.replace('\n', " ").trim());

        format!(
            "{{\"nvt_present\":{},\"nvt_irq_node_present\":{},\"ktch_present\":{},\"resampling_supported\":{},\"touch_irq_supported\":{},\"micro_gain\":{},\"edge_guard_px\":{},\"spi_speed_hz\":{},\"game_mode\":{},\"nvt_irq_big_cores\":{},\"ktch_enabled\":{},\"ktch_duration_ms\":{},\"ktch_eas_boost\":{},\"resampling\":{},\"touch_boot_persist\":{},\"edge_gesture_custom_enabled\":{},\"stats\":{}}}",
            nvt_present,
            nvt_irq_node_present,
            ktch_present,
            resampling_supported,
            touch_irq_supported,
            gain,
            edge_guard,
            spi_hz,
            game_mode,
            nvt_irq_big,
            ktch_enabled,
            ktch_dur,
            ktch_eas,
            Self::configured_input_resampling(),
            Self::is_boot_persist_enabled(),
            Self::is_edge_gesture_custom_enabled(),
            stats_quoted
        )
    }

    pub fn cli(args: &[String]) -> i32 {
        let sub = args.first().map(|s| s.as_str()).unwrap_or("status");
        match sub {
            "status" | "info" => {
                println!("{}", Self::status_json());
                0
            }
            "apply-hardware" | "hw" => {
                let count = Self::apply_kernel_hardware();
                Self::apply_input_props();
                println!("Touch hardware applied ({} nodes).", count);
                0
            }
            "apply-edge" => {
                Self::apply_edge_gesture();
                println!("Edge Back gesture applied.");
                0
            }
            "apply-boot" => {
                println!("{}", Self::apply_boot());
                0
            }
            "apply" | "full" => {
                println!("{}", Self::apply_full());
                0
            }
            other => {
                eprintln!("Unknown touch-precision subcommand: '{}'", other);
                1
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::TouchPrecisionController;

    #[test]
    fn default_micro_gain_matches_arise_kernel_baseline() {
        assert_eq!(TouchPrecisionController::DEFAULT_MICRO_GAIN, 1);
        assert_eq!(TouchPrecisionController::DEFAULT_EDGE_GUARD_PX, 48);
        assert_eq!(TouchPrecisionController::DEFAULT_SPI_SPEED_HZ, 15_000_000);
        assert!(!TouchPrecisionController::DEFAULT_NVT_GAME_MODE);
        assert_eq!(TouchPrecisionController::DEFAULT_KTCH_DURATION_MS, 280);
        assert_eq!(TouchPrecisionController::DEFAULT_KTCH_EAS_BOOST, 80);
        assert!(TouchPrecisionController::DEFAULT_TOUCH_IRQ_BIG_CORES);
    }

    #[test]
    fn status_json_emits_valid_fields() {
        let json = TouchPrecisionController::status_json();
        assert!(json.starts_with('{') && json.ends_with('}'));
        assert!(json.contains("\"nvt_present\":"));
        assert!(json.contains("\"nvt_irq_big_cores\":"));
        assert!(json.contains("\"micro_gain\":"));
        assert!(json.contains("\"edge_gesture_custom_enabled\":"));
    }
}
