use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};

#[cfg(unix)]
use std::os::unix::fs::PermissionsExt;

#[derive(Debug, Clone)]
pub struct ChargingConfigState {
    pub active_profile: String,
    pub charging_mode: String,
    pub bypass_enabled: bool,
    pub extreme_charging_enabled: bool,
    pub temp_cutoff_c: i32,
    pub limit_current_ma: i32,
    pub is_unconstrained_max_hw: bool,
    pub custom_limit_current_ma: i32,
    pub auto_cut_enabled: bool,
    pub max_battery_percent: i32,
    pub high_current_target_percent: i32,
    pub emergency_temp_guard_enabled: bool,
    pub thermal_lockout_bypass_enabled: bool,
    pub smart_tapering_enabled: bool,
    pub night_sleep_guard_enabled: bool,
    pub dual_cell_multiplier: i32,
    pub game_auto_bypass_enabled: bool,
    pub game_auto_limit_enabled: bool,
    pub game_limit_current_ma: i32,
}

impl Default for ChargingConfigState {
    fn default() -> Self {
        Self {
            active_profile: "balance".to_string(),
            charging_mode: "standard".to_string(),
            bypass_enabled: false,
            extreme_charging_enabled: false,
            temp_cutoff_c: 45,
            limit_current_ma: 6000,
            is_unconstrained_max_hw: false,
            custom_limit_current_ma: 6000,
            auto_cut_enabled: false,
            max_battery_percent: 100,
            high_current_target_percent: 100,
            emergency_temp_guard_enabled: true,
            thermal_lockout_bypass_enabled: false,
            smart_tapering_enabled: true,
            night_sleep_guard_enabled: false,
            dual_cell_multiplier: 1,
            game_auto_bypass_enabled: true,
            game_auto_limit_enabled: true,
            game_limit_current_ma: 0,
        }
    }
}

pub struct ConfigStore;

static CONFIG_RAW_CACHE: std::sync::OnceLock<std::sync::Mutex<Option<(PathBuf, u128, u64, String)>>> =
    std::sync::OnceLock::new();

impl ConfigStore {
    pub fn resolve_config_path() -> PathBuf {
        Self::resolve_config_path_with(
            Path::new("/data/adb/modules/Lynx/module.prop").exists(),
        )
    }

    pub(crate) fn resolve_config_path_with(module_installed: bool) -> PathBuf {
        let candidates = [
            "/data/adb/modules/Lynx/config.json",
            "/data/adb/lynx/config.json",
            "/data/user/0/com.noir.lynx/files/config.json",
            "/data/user/0/com.noir.lynx.debug/files/config.json",
        ];
        for c in candidates {
            let p = Path::new(c);
            if p.exists() {
                return p.to_path_buf();
            }
        }
        if module_installed {
            PathBuf::from("/data/adb/modules/Lynx/config.json")
        } else {
            PathBuf::from("/data/adb/lynx/config.json")
        }
    }

    fn lock_path() -> PathBuf {
        if Path::new("/dev").exists() {
            PathBuf::from("/dev/lynx_config.lock")
        } else {
            PathBuf::from("/data/local/tmp/lynx_config.lock")
        }
    }

pub const DEFAULT_CONFIG_TEMPLATE: &str = r#"{
  "version": 1,
  "module_version": "7.0.0",
  "release_type": "rc",
  "active_profile": "dormant",
  "setup_pending": true,
  "media": {
    "decoder_mode": "system",
    "decoder_apply_on_boot": false
  },
  "target_soc": "generic",
  "is_spoofed": false,
  "engine": {
    "native_enabled": true,
    "legacy_fallback": true,
    "failure_threshold": 3,
    "consecutive_failures": 0,
    "last_failure_reason": "",
    "failure_history": []
  },
  "hardware": {
    "soc_type": "generic",
    "soc_name": "Generic Linux",
    "is_overclocked": false
  },
  "overclock": {
    "enabled": false,
    "cpu_floor_ratio": 85,
    "zram_size_mb": 2048,
    "swappiness": 50,
    "custom_scaling_min": 0,
    "custom_scaling_max": 0
  },
  "memory": {
    "zram_enabled": true,
    "zram_size_mb": 2048,
    "comp_algorithm": "auto",
    "swappiness": 50,
    "mglru_enabled": true
  },
  "charging": {
    "charging_mode": "standard",
    "bypass_enabled": false,
    "extreme_charging_enabled": false,
    "temp_cutoff_c": 45,
    "limit_current_ma": 4500,
    "max_battery_percent": 100,
    "high_current_target_percent": 100,
    "auto_cut_enabled": false,
    "game_auto_bypass_enabled": true,
    "game_auto_limit_enabled": true,
    "game_limit_current_ma": 0
  },
  "uclamp": {
    "game_min_ratio": 70,
    "game_max_ratio": 100,
    "balance_min_ratio": 20,
    "schedutil_up_rate_us": 500,
    "schedutil_down_rate_us": 20000
  },
  "display_touch": {
    "refresh_rate_lock": 0
  },
  "network": {
    "wifi_ping_stabilizer": true,
    "tcp_congestion": "bbr",
    "fq_codel_enabled": true,
    "wifi_power_save_in_game": false
  },
  "adb_keepalive": {
    "enabled": false,
    "port": 5555
  },
  "audio": {
    "low_latency_mmap": false,
    "fast_track_enabled": true,
    "bt_crackle_guard": true
  },
  "oem_neutralizer": {
    "joyose_neutralize": true,
    "gos_neutralize": true,
    "freeze_method": "sigstop"
  },
  "thermal": {
    "full_bypass": false,
    "custom_temp_limit_c": 50,
    "trip_point_override_c": 150
  },
  "game_manager": {
    "auto_detect_games": true,
    "custom_apps": []
  },
  "features": {
    "touchboost": true,
    "network_boost": true,
    "audio_mmap": true,
    "oem_neutralizer": true,
    "unity_trick": false,
    "sched_features": true
  },
  "diagnostics": {
    "log_level": "verbose",
    "last_bugreport": ""
  }
}
"#;

    fn invalidate_read_cache() {
        if let Some(lock) = CONFIG_RAW_CACHE.get() {
            if let Ok(mut guard) = lock.lock() {
                *guard = None;
            }
        }
    }

    pub(crate) fn cache_entry_matches(
        cached_path: &Path,
        cached_mtime_ns: u128,
        cached_len: u64,
        path: &Path,
        mtime_ns: u128,
        len: u64,
    ) -> bool {
        cached_path == path && cached_mtime_ns == mtime_ns && cached_len == len
    }

    pub fn read_raw() -> Result<String, String> {
        let path = Self::resolve_config_path();
        let meta_key = fs::metadata(&path).ok().map(|m| {
            let mtime_ns = m
                .modified()
                .ok()
                .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|d| d.as_nanos())
                .unwrap_or(0);
            (mtime_ns, m.len())
        });

        if let Some((mtime_ns, len)) = meta_key {
            if mtime_ns > 0 {
                let lock = CONFIG_RAW_CACHE.get_or_init(|| std::sync::Mutex::new(None));
                if let Ok(guard) = lock.lock() {
                    if let Some((ref c_path, c_mtime, c_len, ref c_body)) = *guard {
                        if Self::cache_entry_matches(c_path, c_mtime, c_len, &path, mtime_ns, len) {
                            return Ok(c_body.clone());
                        }
                    }
                }
            }
        }

        let content = match fs::read_to_string(&path) {
            Ok(c) => c,
            Err(_) => {
                let fallback = Self::DEFAULT_CONFIG_TEMPLATE.to_string();
                if let Some(parent) = path.parent() {
                    let _ = fs::create_dir_all(parent);
                }
                let _ = fs::write(&path, &fallback);
                Self::invalidate_read_cache();
                return Ok(fallback);
            }
        };

        if content.contains('\0') || content.trim().is_empty() || !content.trim().starts_with('{') {
            let fallback = Self::DEFAULT_CONFIG_TEMPLATE.to_string();
            let _ = fs::write(&path, &fallback);
            Self::invalidate_read_cache();
            Ok(fallback)
        } else {
            if let Some((mtime_ns, len)) = meta_key {
                if mtime_ns > 0 {
                    let lock = CONFIG_RAW_CACHE.get_or_init(|| std::sync::Mutex::new(None));
                    if let Ok(mut guard) = lock.lock() {
                        *guard = Some((path, mtime_ns, len, content.clone()));
                    }
                }
            }
            Ok(content)
        }
    }

    /// Fast O(N) single-pass lookup of a top-level or `section.field` key in `config.json`.
    pub fn get(key: &str) -> Option<String> {
        let content = Self::read_raw().ok()?;
        Self::get_from_str(&content, key)
    }

    pub fn get_from_str(content: &str, key: &str) -> Option<String> {
        if let Some((sec, fld)) = key.split_once('.') {
            let sec_pat = format!("\"{}\"", sec);
            let fld_pat = format!("\"{}\"", fld);
            let mut in_sec = false;
            let mut depth = 0i32;

            for line in content.lines() {
                let trimmed = line.trim();
                let line_depth = depth;
                depth += Self::json_brace_delta(line);

                if !in_sec {
                    if line_depth != 1 || !trimmed.starts_with(&sec_pat) {
                        continue;
                    }
                    let after = trimmed[sec_pat.len()..].trim_start();
                    if !after.starts_with(':') {
                        continue;
                    }
                    let val_start = after[1..].trim_start();
                    if val_start.starts_with('{') {
                        if let Some(close_idx) = Self::find_matching_brace(val_start) {
                            // Inline single-line object: parse quote/escape-aware members strictly.
                            let inner = &val_start[1..close_idx];
                            for (k, v) in Self::split_json_members(inner) {
                                if k == fld {
                                    return Some(Self::unquote_json_scalar(&v));
                                }
                            }
                            continue;
                        }
                        in_sec = true;
                    }
                } else if depth < 2 {
                    in_sec = false;
                } else if line_depth == 2 {
                    if let Some(val) = Self::extract_field_value(trimmed, &fld_pat) {
                        return Some(val);
                    }
                }
            }
            None
        } else {
            let key_pat = format!("\"{}\"", key);
            let mut depth = 0i32;
            for line in content.lines() {
                let trimmed = line.trim();
                let line_depth = depth;
                depth += Self::json_brace_delta(line);
                // Strictly scope unscoped lookups to JSON root depth (depth == 1)
                // so `overclock.swappiness` / `memory.swappiness` never shadow top-level keys.
                if line_depth != 1 {
                    continue;
                }
                if let Some(val) = Self::extract_field_value(trimmed, &key_pat) {
                    return Some(val);
                }
            }
            None
        }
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

    fn unquote_json_scalar(raw: &str) -> String {
        let t = raw.trim();
        if let Some(inner) = t.strip_prefix('"') {
            let mut escaped = false;
            for (idx, ch) in inner.char_indices() {
                if escaped {
                    escaped = false;
                    continue;
                }
                if ch == '\\' {
                    escaped = true;
                } else if ch == '"' {
                    return Self::unescape_json(&inner[..idx]);
                }
            }
        }
        t.to_string()
    }

    fn find_matching_brace(s: &str) -> Option<usize> {
        let mut depth = 0i32;
        let mut in_str = false;
        let mut escaped = false;
        for (idx, ch) in s.char_indices() {
            if escaped {
                escaped = false;
                continue;
            }
            if ch == '\\' && in_str {
                escaped = true;
                continue;
            }
            if ch == '"' {
                in_str = !in_str;
            } else if !in_str {
                if ch == '{' {
                    depth += 1;
                } else if ch == '}' {
                    depth -= 1;
                    if depth == 0 {
                        return Some(idx);
                    }
                }
            }
        }
        None
    }

    /// Quote- and escape-aware JSON object member splitter safe for values with `:`, `,`, `{`, `}`, `\"`.
    fn split_json_members(inner: &str) -> Vec<(String, String)> {
        let mut members = Vec::new();
        let mut start = 0usize;
        let mut in_str = false;
        let mut escaped = false;
        let mut brace_depth = 0i32;
        let mut bracket_depth = 0i32;
        let mut colon_pos: Option<usize> = None;

        let flush = |chunk: &str, rel_colon: Option<usize>, out: &mut Vec<(String, String)>| {
            let Some(cp) = rel_colon else { return };
            let k_raw = chunk[..cp].trim();
            let v_raw = chunk[cp + 1..].trim();
            if !k_raw.is_empty() && !v_raw.is_empty() {
                out.push((Self::unquote_json_scalar(k_raw), v_raw.to_string()));
            }
        };

        for (idx, ch) in inner.char_indices() {
            if escaped {
                escaped = false;
                continue;
            }
            if ch == '\\' && in_str {
                escaped = true;
                continue;
            }
            if ch == '"' {
                in_str = !in_str;
                continue;
            }
            if in_str {
                continue;
            }
            match ch {
                '{' => brace_depth += 1,
                '}' => brace_depth = (brace_depth - 1).max(0),
                '[' => bracket_depth += 1,
                ']' => bracket_depth = (bracket_depth - 1).max(0),
                ':' if brace_depth == 0 && bracket_depth == 0 && colon_pos.is_none() => {
                    colon_pos = Some(idx - start);
                }
                ',' if brace_depth == 0 && bracket_depth == 0 => {
                    flush(&inner[start..idx], colon_pos, &mut members);
                    start = idx + 1;
                    colon_pos = None;
                }
                _ => {}
            }
        }
        if start < inner.len() {
            flush(&inner[start..], colon_pos, &mut members);
        }
        members
    }

    fn extract_field_value(trimmed_line: &str, quoted_key: &str) -> Option<String> {
        if !trimmed_line.starts_with(quoted_key) {
            return None;
        }
        let after_key = trimmed_line[quoted_key.len()..].trim_start();
        let val_start = after_key.strip_prefix(':')?.trim_start();
        if val_start.starts_with('{') || val_start.starts_with('[') {
            return None;
        }
        if let Some(inner) = val_start.strip_prefix('"') {
            let mut escaped = false;
            for (idx, ch) in inner.char_indices() {
                if escaped {
                    escaped = false;
                    continue;
                }
                if ch == '\\' {
                    escaped = true;
                } else if ch == '"' {
                    return Some(Self::unescape_json(&inner[..idx]));
                }
            }
            return None;
        }
        let mut val_part = val_start.trim();
        if val_part.ends_with(',') {
            val_part = val_part[..val_part.len() - 1].trim();
        }
        if val_part.is_empty() {
            None
        } else {
            Some(val_part.to_string())
        }
    }

    fn format_json_value(raw_val: &str, type_hint: Option<&str>) -> String {
        let esc_json = |s: &str| {
            s.replace('\\', "\\\\")
                .replace('"', "\\\"")
                .replace('\n', "\\n")
                .replace('\r', "\\r")
                .replace('\t', "\\t")
        };
        match type_hint {
            Some("str") | Some("string") | Some("true") => {
                format!("\"{}\"", esc_json(raw_val.trim_matches('"')))
            }
            Some("bool") | Some("false") => {
                let lc = raw_val.trim().to_ascii_lowercase();
                if lc == "true" || lc == "1" { "true".to_string() } else { "false".to_string() }
            }
            Some("int") => {
                raw_val.trim().parse::<i64>().map(|v| v.to_string()).unwrap_or_else(|_| "0".to_string())
            }
            Some("val") => {
                let t = raw_val.trim();
                if t == "true" || t == "false" || t == "null" || t.parse::<i64>().is_ok() || t.parse::<f64>().is_ok() {
                    t.to_string()
                } else {
                    format!("\"{}\"", esc_json(t.trim_matches('"')))
                }
            }
            _ => {
                let t = raw_val.trim();
                if t == "true" || t == "false" || t == "null" {
                    t.to_string()
                } else if t.parse::<i64>().is_ok() || t.parse::<f64>().is_ok() {
                    t.to_string()
                } else {
                    format!("\"{}\"", esc_json(t.trim_matches('"')))
                }
            }
        }
    }

    /// Convenience helper to atomically update a single key in `config.json`.
    pub fn set(key: &str, val: &str, type_hint: &str) -> Result<(), String> {
        Self::set_batch(&[(key.to_string(), val.to_string(), Some(type_hint.to_string()))])
    }

    /// Atomically updates one or multiple keys in `config.json` in a single in-memory pass.
    /// Zero temporary file collisions (uses PID suffix + `/dev/lynx_config.lock`).
    pub fn set_batch(updates: &[(String, String, Option<String>)]) -> Result<(), String> {
        if updates.is_empty() {
            return Ok(());
        }

        let _lock = super::config_lock::ConfigLock::acquire(&Self::lock_path())?;
        Self::set_batch_locked(updates)
    }

    fn set_batch_locked(updates: &[(String, String, Option<String>)]) -> Result<(), String> {
        let path = Self::resolve_config_path();
        let mut content = match fs::read_to_string(&path) {
            Ok(c) => c,
            Err(_) => Self::DEFAULT_CONFIG_TEMPLATE.to_string(),
        };

        if content.contains('\0') || content.trim().is_empty() || !content.trim().starts_with('{') {
            content = Self::DEFAULT_CONFIG_TEMPLATE.to_string();
        }

        for (key, raw_val, hint) in updates {
            let formatted_val = Self::format_json_value(raw_val, hint.as_deref());
            content = Self::apply_single_mutation(&content, key, &formatted_val);
        }

        let pid = std::process::id();
        let tmp_path = path.with_extension(format!("json.tmp.{}", pid));

        {
            let mut file = fs::OpenOptions::new()
                .write(true)
                .create(true)
                .truncate(true)
                .open(&tmp_path)
                .map_err(|e| format!("Failed to create temp config {}: {}", tmp_path.display(), e))?;
            file.write_all(content.as_bytes())
                .map_err(|e| format!("Failed to write temp config: {}", e))?;
            let _ = file.flush();
            let _ = file.sync_all();
        }

        #[cfg(unix)]
        {
            let _ = fs::set_permissions(&tmp_path, fs::Permissions::from_mode(0o644));
        }

        fs::rename(&tmp_path, &path).map_err(|e| {
            let _ = fs::remove_file(&tmp_path);
            format!("Failed to rename temp config to {}: {}", path.display(), e)
        })?;
        Self::invalidate_read_cache();

        // 2-Way Profile Sync: update /data/adb/lynx/active_profile, /data/local/tmp/lynxd_profile, and system property lynx.mode
        for (k, v, _) in updates {
            if k == "active_profile" {
                Self::sync_profile_markers(v, true);
            } else if k == "baseline_profile" {
                Self::sync_baseline_marker(v);
            }
        }

        Ok(())
    }

    /// Persists an explicit manual baseline profile selection without modifying runtime overrides.
    pub fn sync_baseline_marker(profile: &str) {
        let clean_p = profile.trim().trim_matches('"');
        if clean_p.is_empty() || clean_p.eq_ignore_ascii_case("auto") || clean_p.eq_ignore_ascii_case("dormant") {
            return;
        }
        Self::write_marker_if_changed(Path::new("/data/adb/lynx/baseline_profile"), clean_p);
    }

    /// Synchronizes active profile state files only when their content differs from `profile`,
    /// eliminating redundant flash/eMMC writes while keeping CLI, daemon, and HUD aligned.
    pub fn sync_profile_markers(profile: &str, update_prop: bool) {
        let raw_p = profile.trim().trim_matches('"');
        if raw_p.is_empty() {
            return;
        }
        let clean_p = match raw_p {
            "balanced" | "default" => "balance",
            other => other,
        };
        Self::write_marker_if_changed(Path::new("/data/adb/lynx/active_profile"), clean_p);
        Self::write_marker_if_changed(Path::new("/data/local/tmp/lynxd_profile"), clean_p);
        Self::update_status_snapshot_profile(clean_p);
        if update_prop {
            #[cfg(target_os = "android")]
            {
                let _ = std::process::Command::new("/system/bin/setprop")
                    .args(&["lynx.mode", clean_p])
                    .stdin(std::process::Stdio::null())
                    .stdout(std::process::Stdio::null())
                    .stderr(std::process::Stdio::null())
                    .status();
            }
        }
    }

    fn update_status_snapshot_profile(profile: &str) {
        for status_path in &[
            Path::new("/dev/lynxd_status.json"),
            Path::new("/data/local/tmp/lynxd_status.json"),
        ] {
            if let Ok(content) = fs::read_to_string(status_path) {
                if let Some(pos) = content.find("\"profile\":\"") {
                    let prefix_end = pos + 11;
                    if let Some(rel_end) = content[prefix_end..].find('"') {
                        let old_prof = &content[prefix_end..prefix_end + rel_end];
                        if old_prof != profile {
                            let mut updated = String::with_capacity(content.len() + 16);
                            updated.push_str(&content[..prefix_end]);
                            updated.push_str(profile);
                            updated.push_str(&content[prefix_end + rel_end..]);
                            let _ = fs::write(status_path, updated);
                        }
                    }
                }
            }
        }
    }

    fn write_marker_if_changed(path: &Path, target: &str) {
        if let Ok(existing) = fs::read_to_string(path) {
            if existing.trim() == target {
                return;
            }
        }
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        if fs::write(path, target).is_ok() {
            #[cfg(unix)]
            {
                let _ = fs::set_permissions(path, fs::Permissions::from_mode(0o644));
            }
        }
    }

    #[inline]
    fn is_orphaned_root_line(trimmed_line: &str) -> bool {
        const LEAKED_FIELD_PREFIXES: &[&str] = &[
            "\"bypass_enabled\":",
            "\"charging_mode\":",
            "\"extreme_charging_enabled\":",
            "\"limit_current_ma\":",
            "\"is_unconstrained_max_hw\":",
            "\"high_current_target_percent\":",
            "\"temp_cutoff_c\":",
            "\"thermal_lockout_bypass_enabled\":",
            "\"emergency_temp_guard_enabled\":",
            "\"night_sleep_guard_enabled\":",
            "\"smart_tapering_enabled\":",
            "\"auto_cut_enabled\":",
            "\"max_battery_percent\":",
            "\"custom_limit_current_ma\":",
            "\"game_auto_bypass_enabled\":",
            "\"game_auto_limit_enabled\":",
            "\"game_limit_current_ma\":",
            "\"refresh_rate_lock\":",
            "\"touchboost\":",
        ];
        LEAKED_FIELD_PREFIXES.iter().any(|prefix| trimmed_line.starts_with(prefix))
    }

    fn json_brace_delta(line: &str) -> i32 {
        let mut delta = 0i32;
        let mut in_str = false;
        let mut escaped = false;
        for ch in line.chars() {
            if escaped {
                escaped = false;
                continue;
            }
            if ch == '\\' && in_str {
                escaped = true;
                continue;
            }
            if ch == '"' {
                in_str = !in_str;
            } else if !in_str {
                if ch == '{' {
                    delta += 1;
                } else if ch == '}' {
                    delta -= 1;
                }
            }
        }
        delta
    }

    fn apply_single_mutation(content: &str, key: &str, formatted_val: &str) -> String {
        let mut out = String::with_capacity(content.len() + 64);

        if let Some((sec, fld)) = key.split_once('.') {
            let sec_pat = format!("\"{}\"", sec);
            let fld_pat = format!("\"{}\"", fld);
            let mut in_sec = false;
            let mut sec_handled = false;
            let mut sec_lines: Vec<String> = Vec::new();
            let mut found_in_sec = false;
            let mut depth = 0i32;

            let lines: Vec<&str> = content.lines().collect();
            for (idx, line) in lines.iter().enumerate() {
                let trimmed = line.trim();
                let line_depth = depth;
                depth += Self::json_brace_delta(line);

                if !in_sec && !sec_handled {
                    // Only filter orphaned root lines at JSON root depth (depth == 1)
                    if line_depth == 1 && Self::is_orphaned_root_line(trimmed) {
                        continue;
                    }

                    if line_depth == 1 {
                        if let Some(pos) = trimmed.find(&sec_pat) {
                            let after = trimmed[pos + sec_pat.len()..].trim_start();
                            if after.starts_with(':') && after.contains('{') {
                                if after.contains('}') {
                                    // Inline single-line object: e.g. "charging": { "charging_mode": "standard", "bypass_enabled": false },
                                    let brace_open = line.find('{').unwrap();
                                    let brace_close = line.rfind('}').unwrap();
                                    let indent_len = line.len() - line.trim_start().len();
                                    let indent = &line[..indent_len];
                                    let inner = line[brace_open + 1..brace_close].trim();
                                    let comma_suffix = if line[brace_close + 1..].trim().ends_with(',') { "," } else { "" };

                                    let mut fields: Vec<(String, String)> = Vec::new();
                                    let mut updated = false;

                                    for (k, v) in Self::split_json_members(inner) {
                                        if k == fld {
                                            fields.push((k, formatted_val.to_string()));
                                            updated = true;
                                        } else {
                                            fields.push((k, v));
                                        }
                                    }
                                    if !updated {
                                        fields.push((fld.to_string(), formatted_val.to_string()));
                                    }

                                    out.push_str(&format!("{}\"{}\": {{\n", indent, sec));
                                    for (i, (k, v)) in fields.iter().enumerate() {
                                        let c = if i < fields.len() - 1 { "," } else { "" };
                                        out.push_str(&format!("{}  \"{}\": {}{}\n", indent, k, v, c));
                                    }
                                    out.push_str(&format!("{}}}{}\n", indent, comma_suffix));
                                    sec_handled = true;
                                    continue;
                                }

                                in_sec = true;
                                out.push_str(line);
                                out.push('\n');
                                continue;
                            }
                        }
                    }
                    if idx == lines.len() - 1 && trimmed == "}" {
                        let trimmed_out = out.trim_end();
                        if !trimmed_out.ends_with(',') && !trimmed_out.ends_with('{') {
                            out = format!("{},\n", trimmed_out);
                        }
                        out.push_str(&format!(
                            "  \"{}\": {{\n    \"{}\": {}\n  }}\n",
                            sec, fld, formatted_val
                        ));
                        out.push_str(line);
                        out.push('\n');
                        sec_handled = true;
                        continue;
                    }
                    out.push_str(line);
                    out.push('\n');
                } else if in_sec {
                    if trimmed.starts_with('}') {
                        in_sec = false;
                        sec_handled = true;
                        if !found_in_sec {
                            // Insert new field at top of section with comma if section has existing fields
                            let has_other_fields = sec_lines.iter().any(|l| l.contains(':'));
                            let comma = if has_other_fields { "," } else { "" };
                            out.push_str(&format!("    \"{}\": {}{}\n", fld, formatted_val, comma));
                        }
                        for sl in &sec_lines {
                            out.push_str(sl);
                            out.push('\n');
                        }
                        out.push_str(line);
                        out.push('\n');
                    } else if trimmed.starts_with(&fld_pat)
                        && trimmed[fld_pat.len()..].trim_start().starts_with(':')
                    {
                        found_in_sec = true;
                        let indent_len = line.len() - line.trim_start().len();
                        let indent = &line[..indent_len];
                        let comma = if trimmed.ends_with(',') { "," } else { "" };
                        sec_lines.push(format!("{}\"{}\": {}{}", indent, fld, formatted_val, comma));
                    } else {
                        sec_lines.push(line.to_string());
                    }
                } else {
                    // Only filter orphaned root lines at JSON root depth (depth == 1), never sibling sections!
                    if line_depth == 1 && Self::is_orphaned_root_line(trimmed) {
                        continue;
                    }
                    out.push_str(line);
                    out.push('\n');
                }
            }
            out
        } else {
            let key_pat = format!("\"{}\"", key);
            let mut found = false;
            let lines: Vec<&str> = content.lines().collect();
            for (idx, line) in lines.iter().enumerate() {
                let trimmed = line.trim();
                if !found
                    && trimmed.starts_with(&key_pat)
                    && trimmed[key_pat.len()..].trim_start().starts_with(':')
                    && !trimmed.ends_with('{')
                {
                    found = true;
                    let indent_len = line.len() - line.trim_start().len();
                    let indent = &line[..indent_len];
                    let comma = if trimmed.ends_with(',') { "," } else { "" };
                    out.push_str(&format!("{}\"{}\": {}{}\n", indent, key, formatted_val, comma));
                } else if idx == lines.len() - 1 && trimmed == "}" && !found {
                    let trimmed_out = out.trim_end();
                    if !trimmed_out.ends_with(',') && !trimmed_out.ends_with('{') {
                        out = format!("{},\n", trimmed_out);
                    }
                    out.push_str(&format!("  \"{}\": {}\n", key, formatted_val));
                    out.push_str(line);
                    out.push('\n');
                } else {
                    out.push_str(line);
                    out.push('\n');
                }
            }
            out
        }
    }

    /// Loads the complete charging configuration from `config.json` in a single fast read.
    pub fn load_charging_config() -> ChargingConfigState {
        let mut cfg = ChargingConfigState::default();
        let content = match Self::read_raw() {
            Ok(c) => c,
            Err(_) => return cfg,
        };

        if let Some(p) = Self::get_from_str(&content, "active_profile") {
            cfg.active_profile = p;
        }
        if let Some(m) = Self::get_from_str(&content, "charging.charging_mode") {
            cfg.charging_mode = m;
        }
        if let Some(v) = Self::get_from_str(&content, "charging.bypass_enabled") {
            cfg.bypass_enabled = v == "true";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.extreme_charging_enabled") {
            cfg.extreme_charging_enabled = v == "true";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.temp_cutoff_c") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.temp_cutoff_c = n;
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.limit_current_ma") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.limit_current_ma = n;
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.is_unconstrained_max_hw") {
            cfg.is_unconstrained_max_hw = v == "true";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.custom_limit_current_ma") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.custom_limit_current_ma = n;
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.auto_cut_enabled") {
            cfg.auto_cut_enabled = v == "true";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.max_battery_percent") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.max_battery_percent = n;
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.high_current_target_percent") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.high_current_target_percent = n;
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.emergency_temp_guard_enabled") {
            cfg.emergency_temp_guard_enabled = v != "false";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.thermal_lockout_bypass_enabled") {
            cfg.thermal_lockout_bypass_enabled = v != "false";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.smart_tapering_enabled") {
            cfg.smart_tapering_enabled = v != "false";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.night_sleep_guard_enabled") {
            cfg.night_sleep_guard_enabled = v == "true";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.dual_cell_multiplier") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.dual_cell_multiplier = n.max(1);
            }
        }
        if let Some(v) = Self::get_from_str(&content, "charging.game_auto_bypass_enabled") {
            cfg.game_auto_bypass_enabled = v != "false";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.game_auto_limit_enabled") {
            cfg.game_auto_limit_enabled = v != "false";
        }
        if let Some(v) = Self::get_from_str(&content, "charging.game_limit_current_ma") {
            if let Ok(n) = v.parse::<i32>() {
                cfg.game_limit_current_ma = n.clamp(0, 3000);
            }
        }

        cfg
    }
}

#[cfg(test)]
mod tests {
    use super::ConfigStore;

    #[test]
    fn multi_key_charging_mutation_preserves_siblings() {
        let mut content = ConfigStore::DEFAULT_CONFIG_TEMPLATE.to_string();
        let updates = [
            ("charging.charging_mode", "\"hyper\""),
            ("charging.max_battery_percent", "100"),
            ("charging.bypass_enabled", "false"),
            ("charging.extreme_charging_enabled", "true"),
        ];
        for (k, v) in updates {
            content = ConfigStore::apply_single_mutation(&content, k, v);
        }
        assert_eq!(ConfigStore::get_from_str(&content, "charging.charging_mode").as_deref(), Some("hyper"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.max_battery_percent").as_deref(), Some("100"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.bypass_enabled").as_deref(), Some("false"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.extreme_charging_enabled").as_deref(), Some("true"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.temp_cutoff_c").as_deref(), Some("45"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.limit_current_ma").as_deref(), Some("4500"));
        assert_eq!(ConfigStore::get_from_str(&content, "display_touch.refresh_rate_lock").as_deref(), Some("0"));
    }

    #[test]
    fn resolve_config_path_respects_standalone_non_module_mode() {
        let mod_path = ConfigStore::resolve_config_path_with(true);
        let standalone_path = ConfigStore::resolve_config_path_with(false);
        assert!(standalone_path.ends_with("config.json"));
        if !std::path::Path::new("/data/adb/modules/Lynx/config.json").exists()
            && !std::path::Path::new("/data/adb/lynx/config.json").exists()
        {
            assert_eq!(mod_path, std::path::PathBuf::from("/data/adb/modules/Lynx/config.json"));
            assert_eq!(standalone_path, std::path::PathBuf::from("/data/adb/lynx/config.json"));
        }
    }

    #[test]
    fn config_read_cache_validates_path_mtime_and_length() {
        let p = std::path::Path::new("/data/adb/modules/Lynx/config.json");
        let other = std::path::Path::new("/data/adb/lynx/config.json");
        assert!(ConfigStore::cache_entry_matches(p, 12345, 4096, p, 12345, 4096));
        assert!(!ConfigStore::cache_entry_matches(p, 12345, 4096, p, 12346, 4096));
        assert!(!ConfigStore::cache_entry_matches(p, 12345, 4096, p, 12345, 4097));
        assert!(!ConfigStore::cache_entry_matches(p, 12345, 4096, other, 12345, 4096));
    }

    #[test]
    fn config_store_roundtrip_game_charging_guard_keys() {
        let mut content = ConfigStore::DEFAULT_CONFIG_TEMPLATE.to_string();
        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_auto_bypass_enabled").as_deref(), Some("true"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_auto_limit_enabled").as_deref(), Some("true"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_limit_current_ma").as_deref(), Some("0"));

        content = ConfigStore::apply_single_mutation(&content, "charging.game_auto_bypass_enabled", "false");
        content = ConfigStore::apply_single_mutation(&content, "charging.game_auto_limit_enabled", "true");
        content = ConfigStore::apply_single_mutation(&content, "charging.game_limit_current_ma", "1650");

        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_auto_bypass_enabled").as_deref(), Some("false"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_auto_limit_enabled").as_deref(), Some("true"));
        assert_eq!(ConfigStore::get_from_str(&content, "charging.game_limit_current_ma").as_deref(), Some("1650"));

        // Ensure adding keys into a legacy config lacking game_* keys stays nested inside charging
        let legacy = "{\n  \"charging\": {\n    \"charging_mode\": \"hyper\",\n    \"bypass_enabled\": false\n  },\n  \"thermal\": {\n    \"full_bypass\": false\n  }\n}\n";
        let migrated = ConfigStore::apply_single_mutation(legacy, "charging.game_limit_current_ma", "1500");
        assert_eq!(ConfigStore::get_from_str(&migrated, "charging.game_limit_current_ma").as_deref(), Some("1500"));
        assert_eq!(ConfigStore::get_from_str(&migrated, "charging.charging_mode").as_deref(), Some("hyper"));
    }

    #[test]
    fn unscoped_lookup_is_not_shadowed_and_special_chars_parse_cleanly() {
        let mut content = ConfigStore::DEFAULT_CONFIG_TEMPLATE.to_string();
        assert_eq!(ConfigStore::get_from_str(&content, "swappiness"), None);
        assert_eq!(ConfigStore::get_from_str(&content, "overclock.swappiness").as_deref(), Some("50"));
        assert_eq!(ConfigStore::get_from_str(&content, "memory.swappiness").as_deref(), Some("50"));

        content = ConfigStore::apply_single_mutation(&content, "memory.swappiness", "35");
        assert_eq!(ConfigStore::get_from_str(&content, "swappiness"), None);
        assert_eq!(ConfigStore::get_from_str(&content, "overclock.swappiness").as_deref(), Some("50"));
        assert_eq!(ConfigStore::get_from_str(&content, "memory.swappiness").as_deref(), Some("35"));

        let inline = "{\n  \"note\": {\"text\": \"a:b, {c}, \\\"d\\\"\", \"ok\": true}\n}\n";
        assert_eq!(ConfigStore::get_from_str(inline, "note.text").as_deref(), Some("a:b, {c}, \"d\""));
        let updated = ConfigStore::apply_single_mutation(inline, "note.ok", "false");
        assert_eq!(ConfigStore::get_from_str(&updated, "note.text").as_deref(), Some("a:b, {c}, \"d\""));
        assert_eq!(ConfigStore::get_from_str(&updated, "note.ok").as_deref(), Some("false"));
    }

    #[test]
    fn guard_rc648_default_charging_limits_are_100() {
        let def = super::ChargingConfigState::default();
        assert_eq!(def.max_battery_percent, 100);
        assert_eq!(def.high_current_target_percent, 100);
        assert_eq!(
            ConfigStore::get_from_str(ConfigStore::DEFAULT_CONFIG_TEMPLATE, "charging.max_battery_percent").as_deref(),
            Some("100")
        );
        assert_eq!(
            ConfigStore::get_from_str(ConfigStore::DEFAULT_CONFIG_TEMPLATE, "charging.high_current_target_percent").as_deref(),
            Some("100")
        );
    }
}
