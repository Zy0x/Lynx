use std::collections::BTreeMap;
use std::fs;
use std::path::Path;
use std::process::Command;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::state::ConfigStore;

const BASELINE_PATH: &str = "/data/adb/lynx/devopts_baseline.json";
const BLURS_MODE_MARKER: &str = "/data/adb/lynx/devopts_blurs_mode";
const GAME_BG_LIMIT_ORIG_PATH: &str = "/dev/lynx_orig_bg_limit";
const GAME_BLURS_ACTIVE_PATH: &str = "/dev/lynx_auto_blurs_game";
const GAME_HEADS_UP_ORIG_PATH: &str = "/data/adb/lynx/game_orig_heads_up";
const GAME_DND_ORIG_PATH: &str = "/data/adb/lynx/game_dnd_orig";
const NULL_SENTINEL: &str = "__NULL__";

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DevOptsCapabilities {
    pub sdk_version: u32,
    pub supports_cached_apps_freezer: bool,
    pub supports_window_blurs: bool,
    pub supports_phantom_guard: bool,
    pub supports_tether_offload: bool,
    pub supports_game_driver: bool,
    pub supports_angle: bool,
    pub supports_bt_abs_vol: bool,
    pub driver_packages: Vec<String>,
}

static CACHED_CAPS: OnceLock<DevOptsCapabilities> = OnceLock::new();
static DEVOPTS_GAME_LOCK: OnceLock<Mutex<()>> = OnceLock::new();
static DEVOPTS_GAME_GEN: AtomicU64 = AtomicU64::new(0);

pub struct DevOptsController;

fn format_animation_scale(scale: f32) -> String {
    let rounded = (scale.clamp(0.0, 10.0) * 100.0).round() / 100.0;
    let formatted = format!("{:.2}", rounded);
    let trimmed = formatted.trim_end_matches('0').trim_end_matches('.');
    if trimmed.contains('.') {
        trimmed.to_string()
    } else {
        format!("{}.0", trimmed)
    }
}

impl DevOptsController {
    fn run_stdout(bin: &str, args: &[&str]) -> Option<String> {
        let direct = format!("/system/bin/{}", bin);
        let cmd = if Path::new(&direct).exists() { &direct } else { bin };
        Command::new(cmd)
            .args(args)
            .output()
            .ok()
            .filter(|o| o.status.success())
            .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
    }

    fn run_shell_stdout(script: &str) -> String {
        Command::new("/system/bin/sh")
            .args(["-c", script])
            .output()
            .ok()
            .map(|o| String::from_utf8_lossy(&o.stdout).to_string())
            .unwrap_or_default()
    }

    fn run_shell_ok(script: &str) -> bool {
        Command::new("/system/bin/sh")
            .args(["-c", script])
            .stdin(std::process::Stdio::null())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .status()
            .map(|s| s.success())
            .unwrap_or(false)
    }

    fn json_escape(s: &str) -> String {
        let mut out = String::with_capacity(s.len() + 2);
        out.push('"');
        for ch in s.chars() {
            match ch {
                '"' => out.push_str("\\\""),
                '\\' => out.push_str("\\\\"),
                '\n' => out.push_str("\\n"),
                '\r' => out.push_str("\\r"),
                '\t' => out.push_str("\\t"),
                c if c.is_control() => out.push(' '),
                c => out.push(c),
            }
        }
        out.push('"');
        out
    }

    pub(crate) fn has_cgroup_freezer(cgroups_txt: Option<&str>, paths_exist: bool) -> bool {
        if paths_exist {
            return true;
        }
        cgroups_txt
            .map(|raw| {
                raw.lines().any(|line| {
                    let cols: Vec<&str> = line.split_whitespace().collect();
                    cols.len() >= 4 && cols[0] == "freezer" && cols[2] != "0" && cols[3] == "1"
                })
            })
            .unwrap_or(false)
    }

    pub(crate) fn parse_driver_packages(pm_list_out: &str) -> (Vec<String>, bool, bool) {
        let mut drivers = Vec::new();
        let mut has_angle = Path::new("/apex/com.android.angle").exists()
            || Path::new("/system/lib64/libEGL_angle.so").exists();
        let mut has_game_driver = false;
        for line in pm_list_out.lines() {
            let pkg = line.trim().strip_prefix("package:").unwrap_or(line.trim());
            if pkg.is_empty() {
                continue;
            }
            let lower = pkg.to_ascii_lowercase();
            if lower.contains("angle") {
                has_angle = true;
                if !drivers.contains(&pkg.to_string()) {
                    drivers.push(pkg.to_string());
                }
            } else if lower.contains("gamedriver") || lower.contains("updatable_driver") {
                has_game_driver = true;
                if !drivers.contains(&pkg.to_string()) {
                    drivers.push(pkg.to_string());
                }
            }
        }
        (drivers, has_game_driver, has_angle)
    }

    pub fn probe_capabilities() -> DevOptsCapabilities {
        CACHED_CAPS
            .get_or_init(|| {
                let sdk_version = Self::run_stdout("getprop", &["ro.build.version.sdk"])
                    .and_then(|s| s.parse::<u32>().ok())
                    .unwrap_or(30);

                let freezer_paths = Path::new("/sys/fs/cgroup/freezer/cgroup.freeze").exists()
                    || Path::new("/sys/fs/cgroup/uid_0/cgroup.freeze").exists()
                    || Path::new("/dev/freezer").exists();
                let cgroups_raw = fs::read_to_string("/proc/cgroups").ok();
                let supports_cached_apps_freezer =
                    sdk_version >= 30 && Self::has_cgroup_freezer(cgroups_raw.as_deref(), freezer_paths);

                let pkg_out = Self::run_shell_stdout(
                    "pm list packages 2>/dev/null | grep -iE 'angle|gamedriver|updatable_driver'; \
                     pm has-feature android.hardware.bluetooth 2>/dev/null && echo __HAS_BT=1 || echo __HAS_BT=0",
                );
                let supports_bt_abs_vol = pkg_out.contains("__HAS_BT=1") || Path::new("/sys/class/bluetooth").exists();
                let (driver_packages, supports_game_driver, supports_angle) = Self::parse_driver_packages(&pkg_out);

                DevOptsCapabilities {
                    sdk_version,
                    supports_cached_apps_freezer,
                    supports_window_blurs: sdk_version >= 31,
                    supports_phantom_guard: sdk_version >= 31,
                    supports_tether_offload: sdk_version >= 28,
                    supports_game_driver,
                    supports_angle,
                    supports_bt_abs_vol,
                    driver_packages,
                }
            })
            .clone()
    }

    pub(crate) fn normalize_setting_read(raw: &str) -> String {
        let trimmed = raw.trim();
        if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("null") {
            NULL_SENTINEL.to_string()
        } else {
            trimmed.to_string()
        }
    }

    pub(crate) fn serialize_baseline_json(timestamp: u64, entries: &BTreeMap<String, String>) -> String {
        let mut out = String::new();
        out.push_str("{\n");
        out.push_str(&format!("  \"captured_at\": {},\n", timestamp));
        out.push_str("  \"entries\": {\n");
        let len = entries.len();
        for (idx, (k, v)) in entries.iter().enumerate() {
            let comma = if idx + 1 < len { "," } else { "" };
            out.push_str(&format!(
                "    {}: {}{}\n",
                Self::json_escape(k),
                Self::json_escape(v),
                comma
            ));
        }
        out.push_str("  }\n}\n");
        out
    }

    fn sh_quote(s: &str) -> String {
        let mut out = String::with_capacity(s.len() + 2);
        out.push('\'');
        for ch in s.chars() {
            if ch == '\'' {
                out.push_str("'\\''");
            } else {
                out.push(ch);
            }
        }
        out.push('\'');
        out
    }

    fn is_safe_value(s: &str) -> bool {
        !s.chars().any(|c| c == '\0' || c == '\n' || c == '\r')
    }

    fn unescape_json(s: &str) -> String {
        let mut out = String::with_capacity(s.len());
        let mut chars = s.chars();
        while let Some(c) = chars.next() {
            if c == '\\' {
                match chars.next() {
                    Some('"') => out.push('"'),
                    Some('\\') => out.push('\\'),
                    Some('n') => out.push('\n'),
                    Some('r') => out.push('\r'),
                    Some('t') => out.push('\t'),
                    Some(other) => {
                        out.push('\\');
                        out.push(other);
                    }
                    None => out.push('\\'),
                }
            } else {
                out.push(c);
            }
        }
        out
    }

    fn parse_json_kv_line(line: &str) -> Option<(String, String)> {
        let rest = line.strip_prefix('"')?;
        let mut escaped = false;
        let mut key_end = None;
        for (idx, ch) in rest.char_indices() {
            if escaped {
                escaped = false;
                continue;
            }
            if ch == '\\' {
                escaped = true;
            } else if ch == '"' {
                key_end = Some(idx);
                break;
            }
        }
        let key_end = key_end?;
        let key = Self::unescape_json(&rest[..key_end]);
        let after_colon = rest[key_end + 1..].trim_start().strip_prefix(':')?.trim_start();
        let val_rest = after_colon.strip_prefix('"')?;
        let mut escaped = false;
        let mut val_end = None;
        for (idx, ch) in val_rest.char_indices() {
            if escaped {
                escaped = false;
                continue;
            }
            if ch == '\\' {
                escaped = true;
            } else if ch == '"' {
                val_end = Some(idx);
                break;
            }
        }
        let val_end = val_end?;
        let val = Self::unescape_json(&val_rest[..val_end]);
        Some((key, val))
    }

    pub(crate) fn parse_baseline_json(raw: &str) -> (u64, BTreeMap<String, String>) {
        let mut ts = 0u64;
        let mut map = BTreeMap::new();
        let mut in_entries = false;
        for line in raw.lines() {
            let t = line.trim().trim_end_matches(',');
            if let Some(rest) = t.strip_prefix("\"captured_at\":") {
                ts = rest.trim().parse::<u64>().unwrap_or(0);
                continue;
            }
            if t.starts_with("\"entries\"") {
                in_entries = true;
                continue;
            }
            if !in_entries {
                continue;
            }
            if t == "}" {
                break;
            }
            if let Some((k, v)) = Self::parse_json_kv_line(t) {
                if !k.is_empty() && Self::tracked_keys().contains(&k.as_str()) && Self::is_safe_value(&v) {
                    map.insert(k, v);
                }
            }
        }
        (ts, map)
    }

    fn tracked_keys() -> &'static [&'static str] {
        &[
            "global.window_animation_scale",
            "global.transition_animation_scale",
            "global.animator_duration_scale",
            "global.disable_window_blurs",
            "global.cached_apps_freezer",
            "global.tether_offload_disabled",
            "global.wifi_scan_throttle_enabled",
            "global.mobile_data_always_on",
            "global.stay_on_while_plugged_in",
            "global.verifier_verify_adb_installs",
            "global.updatable_driver_all_apps",
            "global.updatable_driver_production_all_apps",
            "global.settings_enable_monitor_phantom_procs",
            "global.heads_up_notifications_enabled",
            "global.zen_mode",
            "secure.usb_audio_automatic_routing_disabled",
            "device_config.activity_manager.max_phantom_processes",
            "device_config.activity_manager.max_cached_processes",
            "device_config.activity_manager_native_boot.use_freezer",
            "prop.persist.logd.size",
            "prop.persist.sys.sf.disable_blurs",
            "prop.persist.bluetooth.disableabsvol",
            "prop.debug.sf.enable_gl_backpressure",
        ]
    }

    pub fn capture_baseline_if_missing() {
        if Path::new(BASELINE_PATH).is_file() {
            return;
        }
        let mut script = String::new();
        for key in Self::tracked_keys() {
            if let Some(rest) = key.strip_prefix("global.") {
                script.push_str(&format!(
                    "echo \"{}=$(settings get global {} 2>/dev/null)\"\n",
                    key, rest
                ));
            } else if let Some(rest) = key.strip_prefix("secure.") {
                script.push_str(&format!(
                    "echo \"{}=$(settings get secure {} 2>/dev/null)\"\n",
                    key, rest
                ));
            } else if let Some(rest) = key.strip_prefix("device_config.activity_manager.") {
                script.push_str(&format!(
                    "echo \"{}=$(device_config get activity_manager {} 2>/dev/null)\"\n",
                    key, rest
                ));
            } else if let Some(rest) = key.strip_prefix("device_config.activity_manager_native_boot.") {
                script.push_str(&format!(
                    "echo \"{}=$(device_config get activity_manager_native_boot {} 2>/dev/null)\"\n",
                    key, rest
                ));
            } else if let Some(rest) = key.strip_prefix("prop.") {
                script.push_str(&format!(
                    "echo \"{}=$(getprop {} 2>/dev/null)\"\n",
                    key, rest
                ));
            }
        }

        let raw_out = Self::run_shell_stdout(&script);
        let mut map = BTreeMap::new();
        for line in raw_out.lines() {
            if let Some((k, v)) = line.split_once('=') {
                map.insert(k.trim().to_string(), Self::normalize_setting_read(v));
            }
        }
        if map.is_empty() {
            return;
        }
        let ts = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let _ = fs::create_dir_all("/data/adb/lynx");
        let _ = fs::write(BASELINE_PATH, Self::serialize_baseline_json(ts, &map));
    }

    pub(crate) fn build_restore_command(entries: &BTreeMap<String, String>) -> String {
        let allowed = Self::tracked_keys();
        let mut cmds = Vec::new();
        for (k, v) in entries {
            // Strict allowlist + control-char guard prevents command injection from tampered baseline JSON.
            if !allowed.contains(&k.as_str()) || !Self::is_safe_value(v) {
                continue;
            }
            let is_null = v == NULL_SENTINEL || v.trim().is_empty();
            let qv = Self::sh_quote(v);
            if let Some(name) = k.strip_prefix("global.") {
                if is_null {
                    cmds.push(format!("settings delete global {} 2>/dev/null", name));
                } else {
                    cmds.push(format!("settings put global {} {} 2>/dev/null", name, qv));
                }
            } else if let Some(name) = k.strip_prefix("secure.") {
                if is_null {
                    cmds.push(format!("settings delete secure {} 2>/dev/null", name));
                } else {
                    cmds.push(format!("settings put secure {} {} 2>/dev/null", name, qv));
                }
            } else if let Some(name) = k.strip_prefix("device_config.activity_manager.") {
                if is_null {
                    cmds.push(format!("device_config delete activity_manager {} 2>/dev/null", name));
                } else {
                    cmds.push(format!(
                        "device_config put activity_manager {} {} 2>/dev/null",
                        name, qv
                    ));
                }
            } else if let Some(name) = k.strip_prefix("device_config.activity_manager_native_boot.") {
                if is_null {
                    cmds.push(format!(
                        "device_config delete activity_manager_native_boot {} 2>/dev/null",
                        name
                    ));
                } else {
                    cmds.push(format!(
                        "device_config put activity_manager_native_boot {} {} 2>/dev/null",
                        name, qv
                    ));
                }
            } else if let Some(prop) = k.strip_prefix("prop.") {
                if is_null {
                    cmds.push(format!(
                        "(resetprop --delete {p} 2>/dev/null || resetprop -d {p} 2>/dev/null || setprop {p} '')",
                        p = prop
                    ));
                } else {
                    cmds.push(format!("setprop {} {} 2>/dev/null", prop, qv));
                }
            }
        }
        cmds.join("; ")
    }

    pub fn restore_baseline() -> String {
        let _ = fs::remove_file(BLURS_MODE_MARKER);
        let _ = fs::remove_file(GAME_BG_LIMIT_ORIG_PATH);
        let _ = fs::remove_file(GAME_BLURS_ACTIVE_PATH);
        let _ = fs::remove_file(GAME_HEADS_UP_ORIG_PATH);
        let _ = fs::remove_file(GAME_DND_ORIG_PATH);
        let _ = ConfigStore::set_batch(&[
            ("devopts.blurs_mode".to_string(), "oem".to_string(), Some("str".to_string())),
            ("devopts.game_bg_process_limit".to_string(), "-1".to_string(), Some("int".to_string())),
        ]);

        let Ok(raw) = fs::read_to_string(BASELINE_PATH) else {
            return "{\"ok\":true,\"restored\":0,\"message\":\"Tidak ada snapshot baseline OEM yang tersimpan.\"}".to_string();
        };
        let (_, entries) = Self::parse_baseline_json(&raw);
        let count = entries.len();
        if count > 0 {
            let cmd = Self::build_restore_command(&entries);
            if !cmd.is_empty() {
                let _ = Self::run_shell_ok(&cmd);
            }
        }
        format!(
            "{{\"ok\":true,\"restored\":{},\"message\":{}}}",
            count,
            Self::json_escape(&format!(
                "Baseline OEM berhasil dipulihkan ({} parameter, termasuk key unset -> delete).",
                count
            ))
        )
    }

    pub fn restore_baseline_on_uninstall() {
        if Path::new(BASELINE_PATH).is_file() {
            let _ = Self::restore_baseline();
            let _ = fs::remove_file(BASELINE_PATH);
        } else {
            for scale in &[
                "window_animation_scale",
                "transition_animation_scale",
                "animator_duration_scale",
            ] {
                let _ = Self::run_stdout("settings", &["put", "global", scale, "1.0"]);
            }
        }
    }

    pub fn read_blurs_mode() -> String {
        if let Ok(m) = fs::read_to_string(BLURS_MODE_MARKER) {
            let t = m.trim().to_ascii_lowercase();
            if matches!(t.as_str(), "off" | "auto" | "oem") {
                return t;
            }
        }
        ConfigStore::get("devopts.blurs_mode")
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| matches!(s.as_str(), "off" | "auto" | "oem"))
            .unwrap_or_else(|| "off".to_string())
    }

    pub(crate) fn should_disable_blurs_on_boot(mode: &str) -> bool {
        mode == "off"
    }

    pub fn apply_boot_blurs_policy() {
        let mode = Self::read_blurs_mode();
        if Self::should_disable_blurs_on_boot(&mode) {
            let _ = Self::run_shell_ok(
                "[ \"$(settings get global disable_window_blurs 2>/dev/null)\" != \"1\" ] && settings put global disable_window_blurs 1 2>/dev/null; \
                 setprop persist.sys.sf.disable_blurs 1 2>/dev/null",
            );
        }
    }

    pub(crate) fn build_cached_apps_freezer_command(target: &str) -> String {
        match target {
            "enabled" => "settings put global cached_apps_freezer enabled 2>/dev/null; \
                          device_config put activity_manager_native_boot use_freezer true 2>/dev/null"
                .to_string(),
            "disabled" => "settings put global cached_apps_freezer disabled 2>/dev/null; \
                           device_config put activity_manager_native_boot use_freezer false 2>/dev/null"
                .to_string(),
            _ => "settings put global cached_apps_freezer device_default 2>/dev/null; \
                  device_config delete activity_manager_native_boot use_freezer 2>/dev/null"
                .to_string(),
        }
    }

    pub(crate) fn should_suppress_heads_up_in_game(cfg_val: Option<&str>) -> bool {
        !matches!(
            cfg_val.map(|v| v.trim().to_ascii_lowercase()).as_deref(),
            Some("0" | "false" | "off" | "no")
        )
    }

    pub(crate) fn should_enable_game_dnd(cfg_val: Option<&str>) -> bool {
        matches!(
            cfg_val.map(|v| v.trim().to_ascii_lowercase()).as_deref(),
            Some("1" | "true" | "on" | "yes")
        )
    }

    pub(crate) fn build_heads_up_restore_command(saved: &str) -> String {
        let trimmed = saved.trim();
        if trimmed == NULL_SENTINEL || trimmed.is_empty() {
            "settings delete global heads_up_notifications_enabled 2>/dev/null".to_string()
        } else if matches!(trimmed, "0" | "1") {
            format!(
                "settings put global heads_up_notifications_enabled '{}' 2>/dev/null",
                trimmed
            )
        } else {
            "settings delete global heads_up_notifications_enabled 2>/dev/null".to_string()
        }
    }

    fn restore_game_heads_up_if_saved() -> bool {
        let Ok(orig_hu) = fs::read_to_string(GAME_HEADS_UP_ORIG_PATH) else {
            return false;
        };
        let cmd = Self::build_heads_up_restore_command(&orig_hu);
        let _ = Self::run_shell_ok(&cmd);
        let _ = fs::remove_file(GAME_HEADS_UP_ORIG_PATH);
        true
    }

    pub(crate) fn build_dnd_restore_command(saved: &str) -> String {
        match saved.trim() {
            "1" => "cmd notification set_dnd priority 2>/dev/null || settings put global zen_mode 1 2>/dev/null".to_string(),
            "2" => "cmd notification set_dnd none 2>/dev/null || settings put global zen_mode 2 2>/dev/null".to_string(),
            "3" => "cmd notification set_dnd alarms 2>/dev/null || settings put global zen_mode 3 2>/dev/null".to_string(),
            _ => "cmd notification set_dnd off 2>/dev/null || settings put global zen_mode 0 2>/dev/null".to_string(),
        }
    }

    fn restore_game_dnd_if_saved() -> bool {
        let Ok(orig_dnd) = fs::read_to_string(GAME_DND_ORIG_PATH) else {
            return false;
        };
        let cmd = Self::build_dnd_restore_command(&orig_dnd);
        let _ = Self::run_shell_ok(&cmd);
        let _ = fs::remove_file(GAME_DND_ORIG_PATH);
        true
    }

    pub fn recover_stale_game_overrides_on_boot() {
        if !Path::new("/dev/lynx_active_game").exists() {
            if Path::new(GAME_HEADS_UP_ORIG_PATH).exists() && Self::restore_game_heads_up_if_saved() {
                crate::utils::Logger::info(
                    "[DEVOPTS] Recovered stale heads-up notification setting from previous unexpected exit.",
                );
            }
            if Path::new(GAME_DND_ORIG_PATH).exists() && Self::restore_game_dnd_if_saved() {
                crate::utils::Logger::info(
                    "[DEVOPTS] Recovered stale DND zen_mode setting from previous unexpected exit.",
                );
            }
        }
    }

    pub(crate) fn should_capture_blurs_baseline(marker_exists: bool) -> bool {
        !marker_exists
    }

    pub fn apply_game_entry() {
        let gen = DEVOPTS_GAME_GEN.fetch_add(1, Ordering::AcqRel) + 1;
        let mode = Self::read_blurs_mode();
        let suppress_hu = Self::should_suppress_heads_up_in_game(
            ConfigStore::get("game.suppress_heads_up").as_deref(),
        );
        let enable_dnd = Self::should_enable_game_dnd(
            ConfigStore::get("game.enable_dnd").as_deref(),
        );
        let limit = ConfigStore::get("devopts.game_bg_process_limit")
            .and_then(|s| s.trim().parse::<i32>().ok())
            .unwrap_or(-1);

        // Dispatch Binder-heavy `settings`/`cmd`/`device_config` IPC asynchronously off the
        // main daemon hot path while serializing transitions with a mutex + generation guard.
        std::thread::spawn(move || {
            let lock = DEVOPTS_GAME_LOCK.get_or_init(|| Mutex::new(()));
            let _guard = lock.lock().unwrap_or_else(|e| e.into_inner());
            if DEVOPTS_GAME_GEN.load(Ordering::Acquire) != gen {
                return;
            }

            let mut cmds: Vec<String> = Vec::new();
            if mode == "auto" {
                if Self::should_capture_blurs_baseline(Path::new(GAME_BLURS_ACTIVE_PATH).exists()) {
                    let orig = Self::run_stdout("settings", &["get", "global", "disable_window_blurs"])
                        .unwrap_or_else(|| "0".to_string());
                    let _ = fs::write(GAME_BLURS_ACTIVE_PATH, Self::normalize_setting_read(&orig));
                }
                cmds.push("settings put global disable_window_blurs 1 2>/dev/null; setprop persist.sys.sf.disable_blurs 1 2>/dev/null".to_string());
            }

            if suppress_hu {
                if !Path::new(GAME_HEADS_UP_ORIG_PATH).exists() {
                    let cur = Self::run_stdout("settings", &["get", "global", "heads_up_notifications_enabled"])
                        .unwrap_or_default();
                    let _ = fs::create_dir_all("/data/adb/lynx");
                    let _ = fs::write(GAME_HEADS_UP_ORIG_PATH, Self::normalize_setting_read(&cur));
                }
                cmds.push("settings put global heads_up_notifications_enabled 0 2>/dev/null".to_string());

                // System DND (zen_mode=3) is strictly opt-in (`game.enable_dnd=true`) so incoming push/calls aren't muted silently.
                if enable_dnd {
                    if !Path::new(GAME_DND_ORIG_PATH).exists() {
                        let cur_dnd = Self::run_stdout("settings", &["get", "global", "zen_mode"])
                            .unwrap_or_default();
                        let norm_dnd = Self::normalize_setting_read(&cur_dnd);
                        let _ = fs::create_dir_all("/data/adb/lynx");
                        let _ = fs::write(GAME_DND_ORIG_PATH, &norm_dnd);
                        if matches!(norm_dnd.as_str(), "0" | NULL_SENTINEL | "") {
                            cmds.push("cmd notification set_dnd alarms 2>/dev/null || settings put global zen_mode 3 2>/dev/null".to_string());
                        }
                    } else if matches!(
                        fs::read_to_string(GAME_DND_ORIG_PATH).ok().as_deref().map(str::trim),
                        Some("0" | NULL_SENTINEL | "")
                    ) {
                        cmds.push("cmd notification set_dnd alarms 2>/dev/null || settings put global zen_mode 3 2>/dev/null".to_string());
                    }
                }
            }

            if (1..=8).contains(&limit) {
                Self::capture_baseline_if_missing();
                if !Path::new(GAME_BG_LIMIT_ORIG_PATH).exists() {
                    let cur = Self::run_stdout("device_config", &["get", "activity_manager", "max_cached_processes"])
                        .unwrap_or_default();
                    let _ = fs::write(GAME_BG_LIMIT_ORIG_PATH, Self::normalize_setting_read(&cur));
                }
                cmds.push(format!(
                    "device_config put activity_manager max_cached_processes {} 2>/dev/null",
                    limit
                ));
            }

            if !cmds.is_empty() && DEVOPTS_GAME_GEN.load(Ordering::Acquire) == gen {
                let _ = Self::run_shell_ok(&cmds.join("; "));
            }
        });
    }

    pub fn restore_game_exit() {
        let gen = DEVOPTS_GAME_GEN.fetch_add(1, Ordering::AcqRel) + 1;
        std::thread::spawn(move || {
            let lock = DEVOPTS_GAME_LOCK.get_or_init(|| Mutex::new(()));
            let _guard = lock.lock().unwrap_or_else(|e| e.into_inner());
            if DEVOPTS_GAME_GEN.load(Ordering::Acquire) != gen {
                return;
            }

            let _ = Self::restore_game_heads_up_if_saved();
            let _ = Self::restore_game_dnd_if_saved();

            if let Ok(orig_blurs) = fs::read_to_string(GAME_BLURS_ACTIVE_PATH) {
                let val = orig_blurs.trim();
                if val == NULL_SENTINEL || val.is_empty() {
                    let _ = Self::run_shell_ok(
                        "settings delete global disable_window_blurs 2>/dev/null; setprop persist.sys.sf.disable_blurs 0 2>/dev/null",
                    );
                } else if matches!(val, "0" | "1") {
                    let _ = Self::run_shell_ok(&format!(
                        "settings put global disable_window_blurs {v} 2>/dev/null; setprop persist.sys.sf.disable_blurs {v} 2>/dev/null",
                        v = val
                    ));
                }
                let _ = fs::remove_file(GAME_BLURS_ACTIVE_PATH);
            }

            if let Ok(orig_limit) = fs::read_to_string(GAME_BG_LIMIT_ORIG_PATH) {
                let val = orig_limit.trim();
                if val == NULL_SENTINEL || val.is_empty() {
                    let _ = Self::run_shell_ok("device_config delete activity_manager max_cached_processes 2>/dev/null");
                    crate::subsystems::MemoryController::sync_cached_process_cap();
                } else if val.parse::<u32>().is_ok() {
                    let _ = Self::run_shell_ok(&format!(
                        "device_config put activity_manager max_cached_processes {} 2>/dev/null",
                        val
                    ));
                }
                let _ = fs::remove_file(GAME_BG_LIMIT_ORIG_PATH);
            }
        });
    }

    pub fn set_option(key: &str, value: &str) -> String {
        Self::capture_baseline_if_missing();
        let caps = Self::probe_capabilities();
        let norm_key = key.trim().to_ascii_lowercase();
        let val = value.trim();

        let (ok, msg) = match norm_key.as_str() {
            "window_animation_scale" | "transition_animation_scale" | "animator_duration_scale" => {
                let parsed = val.parse::<f32>().ok().map(|f| f.clamp(0.0, 10.0));
                if let Some(scale) = parsed {
                    let final_s = format_animation_scale(scale);
                    let success = Self::run_shell_ok(&format!(
                        "settings put global {} {} 2>/dev/null",
                        norm_key, final_s
                    ));
                    (success, format!("{} diatur ke {}x.", norm_key, final_s))
                } else {
                    (false, "Nilai skala animasi tidak valid.".to_string())
                }
            }
            "all_animation_scales" => {
                let parsed = val.parse::<f32>().ok().map(|f| f.clamp(0.0, 10.0));
                if let Some(scale) = parsed {
                    let final_s = format_animation_scale(scale);
                    let success = Self::run_shell_ok(&format!(
                        "settings put global window_animation_scale {s} 2>/dev/null; \
                         settings put global transition_animation_scale {s} 2>/dev/null; \
                         settings put global animator_duration_scale {s} 2>/dev/null",
                        s = final_s
                    ));
                    (success, format!("Semua skala animasi diatur ke {}x.", final_s))
                } else {
                    (false, "Nilai skala animasi tidak valid.".to_string())
                }
            }
            "blurs_mode" | "disable_window_blurs" => {
                if !caps.supports_window_blurs {
                    return "{\"ok\":false,\"message\":\"Window blurs tidak didukung pada Android < 12.\"}".to_string();
                }
                let mode = match val.to_ascii_lowercase().as_str() {
                    "off" | "1" | "true" | "disable" => "off",
                    "auto" | "adaptive" => "auto",
                    _ => "oem",
                };
                let _ = fs::create_dir_all("/data/adb/lynx");
                let _ = fs::write(BLURS_MODE_MARKER, mode);
                let _ = ConfigStore::set("devopts.blurs_mode", mode, "str");
                let success = match mode {
                    "off" => Self::run_shell_ok(
                        "settings put global disable_window_blurs 1 2>/dev/null; setprop persist.sys.sf.disable_blurs 1 2>/dev/null",
                    ),
                    _ => Self::run_shell_ok(
                        "settings put global disable_window_blurs 0 2>/dev/null; setprop persist.sys.sf.disable_blurs 0 2>/dev/null",
                    ),
                };
                (success, format!("Mode Window Blurs diatur ke '{}'.", mode))
            }
            "cached_apps_freezer" => {
                if !caps.supports_cached_apps_freezer {
                    return "{\"ok\":false,\"message\":\"Cgroup freezer tidak didukung kernel/OS ini.\"}".to_string();
                }
                let target = match val.to_ascii_lowercase().as_str() {
                    "enabled" | "1" | "true" => "enabled",
                    "disabled" | "0" | "false" => "disabled",
                    _ => "device_default",
                };
                let cmd = Self::build_cached_apps_freezer_command(target);
                let success = Self::run_shell_ok(&cmd);
                (success, format!("Cached Apps Freezer diatur ke '{}'.", target))
            }
            "game_bg_process_limit" => {
                let parsed = val.parse::<i32>().unwrap_or(-1);
                let sanitized = if (1..=8).contains(&parsed) { parsed } else { -1 };
                let ok = ConfigStore::set("devopts.game_bg_process_limit", &sanitized.to_string(), "int").is_ok();
                if sanitized < 0 {
                    Self::restore_game_exit();
                }
                (
                    ok,
                    if sanitized < 0 {
                        "Batas proses latar game diatur ke Standar OEM.".to_string()
                    } else {
                        format!("Batas proses latar khusus saat bermain game diatur ke maks {} proses.", sanitized)
                    },
                )
            }
            "logd_size" | "persist.logd.size" => {
                let target = match val.to_ascii_lowercase().as_str() {
                    "off" | "0" => "off",
                    "64k" | "65536" => "65536",
                    "256k" | "262144" => "262144",
                    "1m" | "1048576" => "1048576",
                    "4m" | "4194304" => "4194304",
                    "8m" | "8388608" => "8388608",
                    _ => "262144",
                };
                let success = Self::run_shell_ok(&format!("setprop persist.logd.size {} 2>/dev/null", target));
                (success, format!("Logger buffer size diatur ke {}.", target))
            }
            "stay_awake" | "stay_on_while_plugged_in" => {
                let enable = matches!(val.to_ascii_lowercase().as_str(), "1" | "true" | "on");
                let raw = if enable { "7" } else { "0" };
                let success = Self::run_shell_ok(&format!(
                    "settings put global stay_on_while_plugged_in {} 2>/dev/null",
                    raw
                ));
                (
                    success,
                    if enable {
                        "Stay Awake While Charging diaktifkan (AC/USB/Wireless)."
                    } else {
                        "Stay Awake While Charging dimatikan (aman untuk layar OLED)."
                    }
                    .to_string(),
                )
            }
            "adb_verifier_disabled" | "verifier_verify_adb_installs" => {
                let disable_verify = matches!(val.to_ascii_lowercase().as_str(), "1" | "true" | "disable" | "off");
                let raw = if disable_verify { "0" } else { "1" };
                let success = Self::run_shell_ok(&format!(
                    "settings put global verifier_verify_adb_installs {} 2>/dev/null",
                    raw
                ));
                (
                    success,
                    if disable_verify {
                        "Verifikasi paket ADB dinonaktifkan (instalasi cepat)."
                    } else {
                        "Verifikasi paket ADB diaktifkan."
                    }
                    .to_string(),
                )
            }
            "disable_phantom_procs" => {
                if !caps.supports_phantom_guard {
                    return "{\"ok\":false,\"message\":\"Phantom Process Killer hanya relevan pada Android 12+.\"}".to_string();
                }
                let disable = matches!(val.to_ascii_lowercase().as_str(), "1" | "true" | "on");
                let success = if disable {
                    Self::run_shell_ok(
                        "settings put global settings_enable_monitor_phantom_procs false 2>/dev/null; \
                         device_config put activity_manager max_phantom_processes 2147483647 2>/dev/null; \
                         device_config set_sync_disabled_for_tests persistent 2>/dev/null",
                    )
                } else {
                    Self::run_shell_ok(
                        "device_config set_sync_disabled_for_tests none 2>/dev/null; \
                         settings put global settings_enable_monitor_phantom_procs true 2>/dev/null; \
                         device_config put activity_manager max_phantom_processes 32 2>/dev/null",
                    )
                };
                (
                    success,
                    if disable {
                        "Phantom Process Guard aktif (batas tak terbatas)."
                    } else {
                        "Phantom Process Killer dipulihkan ke standar Android (32)."
                    }
                    .to_string(),
                )
            }
            "gl_backpressure" => {
                let enable = matches!(val.to_ascii_lowercase().as_str(), "1" | "true" | "on");
                let raw = if enable { "1" } else { "0" };
                let success = Self::run_shell_ok(&format!(
                    "setprop debug.sf.enable_gl_backpressure {} 2>/dev/null",
                    raw
                ));
                (
                    success,
                    if enable {
                        "SurfaceFlinger GL Backpressure diaktifkan (aman untuk komposisi frame)."
                    } else {
                        "SurfaceFlinger GL Backpressure dinonaktifkan."
                    }
                    .to_string(),
                )
            }
            _ => (false, format!("Opsi pengembang tidak dikenal: {}", key)),
        };

        format!(
            "{{\"ok\":{},\"message\":{}}}",
            ok,
            Self::json_escape(&msg)
        )
    }

    pub(crate) fn detect_gles_client_fallback(sf_dump: &str, color_saturation: &str) -> (bool, String) {
        let mut client_layers = 0usize;
        let mut device_layers = 0usize;
        for line in sf_dump.lines() {
            let t = line.trim();
            if t.contains("CLIENT") && !t.contains("Composition") {
                client_layers += 1;
            }
            if t.contains("DEVICE") && !t.contains("Composition") {
                device_layers += 1;
            }
        }
        let sat_raw = color_saturation.trim();
        let sat_non_unit = sat_raw
            .parse::<f32>()
            .map(|v| (v - 1.0).abs() > 0.01)
            .unwrap_or(false);
        let full_client = client_layers >= 2 && device_layers == 0;
        if full_client || sat_non_unit {
            let reason = if sat_non_unit && full_client {
                format!(
                    "100% CLIENT GLES ({} layer, color_saturation={} != 1.0 / Managed ColorMode)",
                    client_layers, sat_raw
                )
            } else if sat_non_unit {
                format!("color_saturation={} != 1.0 memicu SurfaceFlinger GLES/Managed ColorMode", sat_raw)
            } else {
                format!("100% CLIENT GLES composition ({} CLIENT / 0 DEVICE layer)", client_layers)
            };
            (true, reason)
        } else {
            (false, String::new())
        }
    }

    pub fn status_json() -> String {
        let caps = Self::probe_capabilities();
        let out = Self::run_shell_stdout(
            "echo \"W=$(settings get global window_animation_scale 2>/dev/null)\"; \
             echo \"T=$(settings get global transition_animation_scale 2>/dev/null)\"; \
             echo \"A=$(settings get global animator_duration_scale 2>/dev/null)\"; \
             echo \"B=$(settings get global disable_window_blurs 2>/dev/null)\"; \
             echo \"F=$(settings get global cached_apps_freezer 2>/dev/null)\"; \
             echo \"S=$(settings get global stay_on_while_plugged_in 2>/dev/null)\"; \
             echo \"V=$(settings get global verifier_verify_adb_installs 2>/dev/null)\"; \
             echo \"P1=$(settings get global settings_enable_monitor_phantom_procs 2>/dev/null)\"; \
             echo \"P2=$(device_config get activity_manager max_phantom_processes 2>/dev/null)\"; \
             echo \"L=$(getprop persist.logd.size 2>/dev/null)\"; \
             echo \"SAT=$(getprop persist.sys.sf.color_saturation 2>/dev/null)\"; \
             echo \"GLBP=$(getprop debug.sf.enable_gl_backpressure 2>/dev/null)\"; \
             dumpsys SurfaceFlinger 2>/dev/null | grep -E 'CLIENT|DEVICE' | head -n 40 | sed 's/^/SF=/'",
        );

        let mut w = 1.0f32;
        let mut t = 1.0f32;
        let mut a = 1.0f32;
        let mut blurs_disabled = false;
        let mut freezer = "device_default".to_string();
        let mut stay_awake = false;
        let mut adb_verifier_disabled = false;
        let mut phantom_mon = "";
        let mut phantom_max = "";
        let mut logd_size = "262144".to_string();
        let mut color_sat = String::new();
        let mut gl_backpressure = true;
        let mut sf_lines = String::new();

        for line in out.lines() {
            let trimmed = line.trim();
            if let Some(v) = trimmed.strip_prefix("W=") {
                if let Ok(f) = v.trim().parse::<f32>() { w = f; }
            } else if let Some(v) = trimmed.strip_prefix("T=") {
                if let Ok(f) = v.trim().parse::<f32>() { t = f; }
            } else if let Some(v) = trimmed.strip_prefix("A=") {
                if let Ok(f) = v.trim().parse::<f32>() { a = f; }
            } else if let Some(v) = trimmed.strip_prefix("B=") {
                blurs_disabled = v.trim() == "1";
            } else if let Some(v) = trimmed.strip_prefix("F=") {
                let vt = v.trim();
                if matches!(vt, "enabled" | "disabled" | "device_default") {
                    freezer = vt.to_string();
                }
            } else if let Some(v) = trimmed.strip_prefix("S=") {
                stay_awake = v.trim().parse::<i32>().unwrap_or(0) > 0;
            } else if let Some(v) = trimmed.strip_prefix("V=") {
                adb_verifier_disabled = v.trim() == "0";
            } else if let Some(v) = trimmed.strip_prefix("P1=") {
                if v.trim() == "false" || v.trim() == "0" { phantom_mon = "off"; }
            } else if let Some(v) = trimmed.strip_prefix("P2=") {
                if v.trim().parse::<u64>().unwrap_or(32) >= 2_000_000_000 { phantom_max = "inf"; }
            } else if let Some(v) = trimmed.strip_prefix("SAT=") {
                color_sat = v.trim().to_string();
            } else if let Some(v) = trimmed.strip_prefix("GLBP=") {
                let vt = v.trim();
                if vt == "0" || vt.eq_ignore_ascii_case("false") {
                    gl_backpressure = false;
                }
            } else if let Some(v) = trimmed.strip_prefix("SF=") {
                sf_lines.push_str(v);
                sf_lines.push('\n');
            } else if let Some(v) = trimmed.strip_prefix("L=") {
                let vt = v.trim();
                if !vt.is_empty() {
                    logd_size = match vt.to_ascii_uppercase().as_str() {
                        "65536" | "64K" => "64K".to_string(),
                        "262144" | "256K" => "256K".to_string(),
                        "1048576" | "1M" => "1M".to_string(),
                        "4194304" | "4M" => "4M".to_string(),
                        "OFF" | "-1" | "0" => "OFF".to_string(),
                        _ => vt.to_string(),
                    };
                }
            }
        }

        let disable_phantom_procs = phantom_mon == "off" || phantom_max == "inf";
        let blurs_mode = Self::read_blurs_mode();
        let game_bg_limit = ConfigStore::get("devopts.game_bg_process_limit")
            .and_then(|s| s.trim().parse::<i32>().ok())
            .unwrap_or(-1);

        let (baseline_captured, baseline_keys_count, baseline_timestamp) =
            match fs::read_to_string(BASELINE_PATH) {
                Ok(raw) => {
                    let (ts, map) = Self::parse_baseline_json(&raw);
                    (!map.is_empty(), map.len(), ts)
                }
                Err(_) => (false, 0, 0),
            };

        let (gles_client_fallback, gles_fallback_reason) =
            Self::detect_gles_client_fallback(&sf_lines, &color_sat);
        let driver_pkgs_json: Vec<String> = caps.driver_packages.iter().map(|p| Self::json_escape(p)).collect();

        format!(
            concat!(
                "{{",
                "\"sdk_version\":{},",
                "\"supports_cached_apps_freezer\":{},",
                "\"supports_window_blurs\":{},",
                "\"supports_phantom_guard\":{},",
                "\"supports_tether_offload\":{},",
                "\"supports_game_driver\":{},",
                "\"supports_angle\":{},",
                "\"supports_bt_abs_vol\":{},",
                "\"driver_packages\":[{}],",
                "\"window_animation_scale\":{:.2},",
                "\"transition_animation_scale\":{:.2},",
                "\"animator_duration_scale\":{:.2},",
                "\"disable_window_blurs\":{},",
                "\"blurs_mode\":{},",
                "\"cached_apps_freezer\":{},",
                "\"game_bg_process_limit\":{},",
                "\"disable_phantom_procs\":{},",
                "\"logd_size\":{},",
                "\"stay_awake\":{},",
                "\"adb_verifier_disabled\":{},",
                "\"gl_backpressure\":{},",
                "\"gles_client_fallback\":{},",
                "\"gles_fallback_reason\":{},",
                "\"baseline_captured\":{},",
                "\"baseline_keys_count\":{},",
                "\"baseline_timestamp\":{}",
                "}}"
            ),
            caps.sdk_version,
            caps.supports_cached_apps_freezer,
            caps.supports_window_blurs,
            caps.supports_phantom_guard,
            caps.supports_tether_offload,
            caps.supports_game_driver,
            caps.supports_angle,
            caps.supports_bt_abs_vol,
            driver_pkgs_json.join(","),
            w,
            t,
            a,
            blurs_disabled,
            Self::json_escape(&blurs_mode),
            Self::json_escape(&freezer),
            game_bg_limit,
            disable_phantom_procs,
            Self::json_escape(&logd_size),
            stay_awake,
            adb_verifier_disabled,
            gl_backpressure,
            gles_client_fallback,
            Self::json_escape(&gles_fallback_reason),
            baseline_captured,
            baseline_keys_count,
            baseline_timestamp
        )
    }
}

#[cfg(test)]
mod tests {
    use super::{DevOptsController, NULL_SENTINEL};
    use std::collections::BTreeMap;

    #[test]
    fn freezer_detection_requires_active_hierarchy_or_node() {
        let no_freezer = "cpuset\t0\t12\t1\nmemory\t0\t90\t1\n";
        let disabled_freezer = "freezer\t0\t0\t1\n";
        let live_freezer = "cpuset\t0\t12\t1\nfreezer\t0\t344\t1\n";
        assert!(!DevOptsController::has_cgroup_freezer(Some(no_freezer), false));
        assert!(!DevOptsController::has_cgroup_freezer(Some(disabled_freezer), false));
        assert!(DevOptsController::has_cgroup_freezer(Some(live_freezer), false));
        assert!(DevOptsController::has_cgroup_freezer(None, true));
    }

    #[test]
    fn baseline_json_roundtrip_and_null_delete_restore() {
        let mut entries = BTreeMap::new();
        entries.insert("global.cached_apps_freezer".to_string(), NULL_SENTINEL.to_string());
        entries.insert("global.window_animation_scale".to_string(), "1.0".to_string());
        entries.insert("prop.persist.logd.size".to_string(), NULL_SENTINEL.to_string());

        let json = DevOptsController::serialize_baseline_json(1796214000, &entries);
        let (ts, parsed) = DevOptsController::parse_baseline_json(&json);
        assert_eq!(ts, 1796214000);
        assert_eq!(parsed.get("global.cached_apps_freezer").map(String::as_str), Some(NULL_SENTINEL));
        assert_eq!(parsed.get("global.window_animation_scale").map(String::as_str), Some("1.0"));

        let restore_cmd = DevOptsController::build_restore_command(&parsed);
        assert!(restore_cmd.contains("settings delete global cached_apps_freezer"));
        assert!(restore_cmd.contains("settings put global window_animation_scale '1.0'"));
        assert!(restore_cmd.contains("resetprop --delete persist.logd.size"));

        // Injection payloads: untrusted keys rejected, single quotes escaped, newlines rejected
        let mut evil = BTreeMap::new();
        evil.insert("global.evil;id".to_string(), "1".to_string());
        evil.insert("global.window_animation_scale".to_string(), "1'; reboot #".to_string());
        evil.insert("global.transition_animation_scale".to_string(), "1\nreboot".to_string());
        let evil_cmd = DevOptsController::build_restore_command(&evil);
        assert!(!evil_cmd.contains("evil;id"));
        assert!(!evil_cmd.contains("transition_animation_scale"));
        assert!(evil_cmd.contains("'1'\\''; reboot #'"));
    }

    #[test]
    fn parse_driver_packages_discovers_angle_and_gamedriver() {
        let raw = "package:com.android.angle\npackage:com.qualcomm.qti.gamedriver.kalama\npackage:com.other.app\n";
        let (pkgs, has_gd, has_angle) = DevOptsController::parse_driver_packages(raw);
        assert!(has_angle);
        assert!(has_gd);
        assert_eq!(pkgs.len(), 2);
    }

    #[test]
    fn blurs_boot_policy_respects_oem_and_auto_modes() {
        assert!(DevOptsController::should_disable_blurs_on_boot("off"));
        assert!(!DevOptsController::should_disable_blurs_on_boot("auto"));
        assert!(!DevOptsController::should_disable_blurs_on_boot("oem"));
    }

    #[test]
    fn heads_up_game_suppression_policy_and_restore_command() {
        assert!(DevOptsController::should_suppress_heads_up_in_game(None));
        assert!(DevOptsController::should_suppress_heads_up_in_game(Some("true")));
        assert!(!DevOptsController::should_suppress_heads_up_in_game(Some("false")));
        assert!(!DevOptsController::should_suppress_heads_up_in_game(Some("0")));

        assert_eq!(
            DevOptsController::build_heads_up_restore_command("1\n"),
            "settings put global heads_up_notifications_enabled '1' 2>/dev/null"
        );
        assert_eq!(
            DevOptsController::build_heads_up_restore_command(NULL_SENTINEL),
            "settings delete global heads_up_notifications_enabled 2>/dev/null"
        );
    }

    #[test]
    fn dnd_restore_command_maps_all_zen_modes_cleanly() {
        assert!(DevOptsController::build_dnd_restore_command("0\n").contains("set_dnd off"));
        assert!(DevOptsController::build_dnd_restore_command(NULL_SENTINEL).contains("zen_mode 0"));
        assert!(DevOptsController::build_dnd_restore_command("1").contains("set_dnd priority"));
        assert!(DevOptsController::build_dnd_restore_command("2").contains("set_dnd none"));
        assert!(DevOptsController::build_dnd_restore_command("3").contains("set_dnd alarms"));
    }

    #[test]
    fn cached_apps_freezer_syncs_native_boot_flag_and_baseline_restore() {
        let en = DevOptsController::build_cached_apps_freezer_command("enabled");
        assert!(en.contains("settings put global cached_apps_freezer enabled"));
        assert!(en.contains("device_config put activity_manager_native_boot use_freezer true"));

        let def = DevOptsController::build_cached_apps_freezer_command("device_default");
        assert!(def.contains("settings put global cached_apps_freezer device_default"));
        assert!(def.contains("device_config delete activity_manager_native_boot use_freezer"));

        let mut entries = BTreeMap::new();
        entries.insert(
            "device_config.activity_manager_native_boot.use_freezer".to_string(),
            NULL_SENTINEL.to_string(),
        );
        let cmd = DevOptsController::build_restore_command(&entries);
        assert!(cmd.contains("device_config delete activity_manager_native_boot use_freezer"));
    }

    #[test]
    fn animation_scale_formatter_preserves_two_decimals_cleanly() {
        assert_eq!(super::format_animation_scale(0.0), "0.0");
        assert_eq!(super::format_animation_scale(0.25), "0.25");
        assert_eq!(super::format_animation_scale(0.35), "0.35");
        assert_eq!(super::format_animation_scale(0.5), "0.5");
        assert_eq!(super::format_animation_scale(1.0), "1.0");
        assert_eq!(super::format_animation_scale(1.374), "1.37");
        assert_eq!(super::format_animation_scale(12.5), "10.0");
    }

    #[test]
    fn gles_client_fallback_detector_flags_full_client_or_non_unit_saturation() {
        let all_client = "  CLIENT | layer A\n  CLIENT | layer B\n";
        let (flag1, reason1) = DevOptsController::detect_gles_client_fallback(all_client, "1.0");
        assert!(flag1 && reason1.contains("100% CLIENT GLES"));

        let mixed = "  CLIENT | wallpaper\n  DEVICE | app\n";
        let (flag2, _) = DevOptsController::detect_gles_client_fallback(mixed, "1.0");
        assert!(!flag2);

        let (flag3, reason3) = DevOptsController::detect_gles_client_fallback(mixed, "1.1");
        assert!(flag3 && reason3.contains("color_saturation=1.1"));
    }

    #[test]
    fn blurs_baseline_is_captured_only_once_across_game_switches() {
        assert!(DevOptsController::should_capture_blurs_baseline(false));
        assert!(!DevOptsController::should_capture_blurs_baseline(true));
    }
}
