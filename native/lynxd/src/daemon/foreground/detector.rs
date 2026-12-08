use std::fs;
use std::path::PathBuf;

use crate::daemon::foreground::cache::ForegroundCache;
use crate::daemon::foreground::rules::{AppCategory, ForegroundApp, RulesEngine};
use crate::sysfs::SysfsReader;

pub struct ForegroundDetector {
    rules: RulesEngine,
    cache: ForegroundCache,
    cgroup_nodes: Vec<PathBuf>,
    last_rules_mtime: u64,
}

impl ForegroundDetector {
    pub fn new() -> Self {
        // Multi-tier cgroup candidates: prefer `cgroup.procs` (process PIDs only, ~20 entries)
        // and fall back to `tasks` (all threads, 500-1000+ TIDs) ONLY if `cgroup.procs` is absent.
        let mut cgroup_nodes = Vec::new();
        let paired_candidates = [
            ("/dev/cpuset/top-app/cgroup.procs", "/dev/cpuset/top-app/tasks"),
            ("/dev/cpuset/foreground/cgroup.procs", "/dev/cpuset/foreground/tasks"),
        ];
        for (procs_path, tasks_path) in &paired_candidates {
            let p = PathBuf::from(procs_path);
            if SysfsReader::exists(&p) {
                cgroup_nodes.push(p);
            } else {
                let t = PathBuf::from(tasks_path);
                if SysfsReader::exists(&t) {
                    cgroup_nodes.push(t);
                }
            }
        }
        for c in &["/sys/fs/cgroup/top-app/cgroup.procs", "/sys/fs/cgroup/cgroup.procs"] {
            let p = PathBuf::from(c);
            if SysfsReader::exists(&p) {
                cgroup_nodes.push(p);
            }
        }

        let mut detector = Self {
            rules: RulesEngine::new(),
            cache: ForegroundCache::new(64),
            cgroup_nodes,
            last_rules_mtime: 0,
        };
        detector.last_rules_mtime = detector.probe_max_rules_mtime();
        detector
    }

    /// Returns true if a package is a transient Android system UI overlay
    /// (status bar / notification shade, permission dialog, package installer)
    /// that must never break foreground app focus or cause profile switching.
    pub fn is_transient_system_overlay(pkg: &str) -> bool {
        let base = pkg.split(':').next().unwrap_or(pkg).trim().to_ascii_lowercase();
        matches!(
            base.as_str(),
            "com.android.systemui"
                | "com.android.permissioncontroller"
                | "com.google.android.permissioncontroller"
                | "com.android.packageinstaller"
                | "com.google.android.packageinstaller"
        ) || base.starts_with("com.android.systemui.")
    }

    fn push_unique_candidate(list: &mut Vec<String>, pkg: &str) {
        if !list.iter().any(|existing| existing.eq_ignore_ascii_case(pkg)) {
            list.push(pkg.to_string());
        }
    }

    fn scan_cgroup_node(
        node_path: &PathBuf,
        candidates_oom0: &mut Vec<String>,
        best_fallback: &mut Option<(i32, String)>,
    ) {
        let Ok(content) = fs::read_to_string(node_path) else {
            return;
        };
        for line in content.lines() {
            let pid_str = line.trim();
            if pid_str.is_empty() {
                continue;
            }

            let cmdline_path = format!("/proc/{}/cmdline", pid_str);
            let Ok(cmd_bytes) = fs::read(&cmdline_path) else {
                continue;
            };
            if cmd_bytes.is_empty() {
                continue;
            }

            let cmd_str = String::from_utf8_lossy(&cmd_bytes);
            let first_token = cmd_str.split('\0').next().unwrap_or("").trim();

            if Self::is_valid_user_package(first_token) {
                // Check /proc/{pid}/oom_score_adj (TOP_APP_ADJ = 0; root boosts <= 0)
                let oom_adj_path = format!("/proc/{}/oom_score_adj", pid_str);
                let oom_adj = fs::read_to_string(&oom_adj_path)
                    .ok()
                    .and_then(|s| s.trim().parse::<i32>().ok())
                    .unwrap_or(999);

                let clean_pkg = first_token.split(':').next().unwrap_or(first_token);

                if oom_adj <= 0 {
                    Self::push_unique_candidate(candidates_oom0, clean_pkg);
                } else if oom_adj < 200
                    && best_fallback
                        .as_ref()
                        .map_or(true, |(score, _)| oom_adj < *score)
                {
                    *best_fallback = Some((oom_adj, clean_pkg.to_string()));
                }
            }
        }
    }

    /// Selects the active foreground package when one or more valid user packages
    /// are co-located in `top-app`/`foreground` with `oom_score_adj <= 0`.
    pub(crate) fn select_top_package_from_candidates(
        &self,
        candidates: &[String],
        dumpsys_pkg: Option<String>,
    ) -> Option<String> {
        if candidates.is_empty() {
            return None;
        }
        if candidates.len() == 1 {
            return Some(candidates[0].clone());
        }

        if let Some(ref d_pkg) = dumpsys_pkg {
            if !Self::is_transient_system_overlay(d_pkg) && Self::is_valid_user_package(d_pkg) {
                return Some(d_pkg.clone());
            }
        }

        // Disambiguation fallback if dumpsys is unavailable/rate-limited:
        // prefer configured Game / Benchmark / per-app target profile (higher PID first).
        for pkg in candidates.iter().rev() {
            let cat = self.rules.categorize(pkg);
            if cat.category == AppCategory::Game
                || cat.category == AppCategory::Benchmark
                || cat.target_profile.is_some()
            {
                return Some(pkg.clone());
            }
        }

        // Next prefer the newest (highest-PID) non-Lynx user app.
        if let Some(non_lynx) = candidates
            .iter()
            .rev()
            .find(|pkg| !pkg.eq_ignore_ascii_case("com.noir.lynx"))
        {
            return Some(non_lynx.clone());
        }

        candidates.last().cloned()
    }

    /// Detects the raw package name of the top-most foreground application.
    /// Priority 1 & 2: Direct kernel cpuset procfs & cgroup v2 inspection (Sub-1ms, Zero Fork).
    pub fn detect_top_package(&self) -> Option<String> {
        // ── Priority 1: Kernel Cpuset top-app Inspection ─────────────────────
        let mut top_candidates: Vec<String> = Vec::new();
        let mut fg_candidates: Vec<String> = Vec::new();
        let mut best_fallback: Option<(i32, String)> = None;

        for node_path in &self.cgroup_nodes {
            if node_path.to_string_lossy().contains("top-app") {
                Self::scan_cgroup_node(node_path, &mut top_candidates, &mut best_fallback);
            }
        }

        if !top_candidates.is_empty() {
            let dumpsys_pkg = if top_candidates.len() >= 2 {
                #[cfg(target_os = "android")]
                {
                    Self::query_dumpsys_top_app()
                }
                #[cfg(not(target_os = "android"))]
                {
                    None
                }
            } else {
                None
            };
            return self.select_top_package_from_candidates(&top_candidates, dumpsys_pkg);
        }

        // Scan foreground / fallback cgroups only when top-app has no valid user candidates.
        for node_path in &self.cgroup_nodes {
            if !node_path.to_string_lossy().contains("top-app") {
                Self::scan_cgroup_node(node_path, &mut fg_candidates, &mut best_fallback);
            }
        }

        if !fg_candidates.is_empty() {
            let dumpsys_pkg = if fg_candidates.len() >= 2 {
                #[cfg(target_os = "android")]
                {
                    Self::query_dumpsys_top_app()
                }
                #[cfg(not(target_os = "android"))]
                {
                    None
                }
            } else {
                None
            };
            return self.select_top_package_from_candidates(&fg_candidates, dumpsys_pkg);
        }

        if let Some((_, candidate_pkg)) = best_fallback {
            return Some(candidate_pkg);
        }

        // ── Priority 2: Fallback focused dumpsys parsing ────────────────────
        #[cfg(target_os = "android")]
        {
            Self::query_dumpsys_top_app()
        }
        #[cfg(not(target_os = "android"))]
        {
            None
        }
    }

    /// Detects if multitasking (Split-Screen / Freeform / PiP) is actively running
    /// by checking for multiple distinct user packages at TOP_APP priority inside `top-app` cgroups.
    pub fn is_multitasking_active(&self) -> bool {
        let mut active_packages = std::collections::HashSet::new();

        for node_path in &self.cgroup_nodes {
            if !node_path.to_string_lossy().contains("top-app") {
                continue;
            }
            if let Ok(content) = fs::read_to_string(node_path) {
                for line in content.lines() {
                    let pid_str = line.trim();
                    if pid_str.is_empty() {
                        continue;
                    }

                    let oom_adj_path = format!("/proc/{}/oom_score_adj", pid_str);
                    let oom_adj = fs::read_to_string(&oom_adj_path)
                        .ok()
                        .and_then(|s| s.trim().parse::<i32>().ok())
                        .unwrap_or(999);

                    if oom_adj <= 0 {
                        let cmdline_path = format!("/proc/{}/cmdline", pid_str);
                        if let Ok(cmd_bytes) = fs::read(&cmdline_path) {
                            if !cmd_bytes.is_empty() {
                                let cmd_str = String::from_utf8_lossy(&cmd_bytes);
                                let first_token = cmd_str.split('\0').next().unwrap_or("").trim();
                                if Self::is_valid_user_package(first_token) {
                                    let clean_pkg = first_token.split(':').next().unwrap_or(first_token);
                                    if clean_pkg != "com.android.systemui" {
                                        active_packages.insert(clean_pkg.to_string());
                                        if active_packages.len() >= 2 {
                                            return true;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        false
    }

    fn probe_max_rules_mtime(&self) -> u64 {
        let candidates = [
            "/data/adb/lynx/rules_version",
            "/data/adb/lynx/reload_rules",
            "/data/adb/lynx/app_rules.json",
            "/data/adb/modules/Lynx/core/app_rules.json",
            "/data/adb/lynx/app_rules.tsv",
            "/data/adb/modules/Lynx/core/app_rules.tsv",
            "/data/adb/modules/Lynx/app_rules.tsv",
            "/data/adb/lynx/applist_perf.txt",
            "/data/adb/modules/Lynx/core/applist_perf.txt",
        ];
        let mut max_mtime = 0u64;
        for path in &candidates {
            if let Ok(meta) = fs::metadata(path) {
                if let Ok(mtime) = meta.modified() {
                    let millis = mtime
                        .duration_since(std::time::UNIX_EPOCH)
                        .unwrap_or_default()
                        .as_millis() as u64;
                    if millis > max_mtime {
                        max_mtime = millis;
                    }
                }
            }
        }
        max_mtime
    }

    fn check_and_reload_rules(&mut self) {
        let trigger1 = std::path::Path::new("/data/adb/lynx/reload_rules");
        let trigger2 = std::path::Path::new("/data/adb/modules/Lynx/core/reload_rules");
        let force_trigger = trigger1.exists() || trigger2.exists();
        if trigger1.exists() {
            let _ = fs::remove_file(trigger1);
        }
        if trigger2.exists() {
            let _ = fs::remove_file(trigger2);
        }

        let current_max = self.probe_max_rules_mtime();
        if force_trigger || current_max > self.last_rules_mtime {
            if self.last_rules_mtime > 0 || force_trigger {
                crate::utils::Logger::info(crate::subsystems::tui::ui(
                    "[DAEMON] Aturan aplikasi diperbarui! Memuat ulang RulesEngine & membersihkan cache...",
                    "[DAEMON] App profile rules updated! Reloading RulesEngine & purging cache..."
                ));
                self.rules = RulesEngine::new();
                self.cache.clear();
            }
            self.last_rules_mtime = current_max;
        }
    }

    /// Queries, categorizes, and caches the current foreground application.
    pub fn detect(&mut self) -> Option<ForegroundApp> {
        self.check_and_reload_rules();
        let pkg = self.detect_top_package()?;

        // Fast in-memory cache lookup
        if let Some(cached) = self.cache.lookup(&pkg) {
            return Some(cached);
        }

        // Evaluate rules & store in cache
        let mut categorized = self.rules.categorize(&pkg);
        // Universal Auto-Discovery fallback ONLY for apps with no explicit user profile override
        if categorized.category == AppCategory::Normal && categorized.target_profile.is_none() {
            if RulesEngine::detect_runtime_game_for_pkg(&pkg) {
                categorized.category = AppCategory::Game;
                categorized.confidence = crate::daemon::foreground::rules::Confidence::High;
            }
        }
        self.cache.store(pkg, categorized.clone());
        Some(categorized)
    }

    /// Validates whether a process cmdline represents an Android application package.
    pub fn is_valid_user_package(cmd: &str) -> bool {
        let trimmed = cmd.trim();
        // Reject empty strings, filesystem paths (e.g. /data/app/.../librvx_daemon.so), and whitespace
        if trimmed.is_empty()
            || trimmed.contains('/')
            || trimmed.chars().any(char::is_whitespace)
        {
            return false;
        }

        let lower = trimmed.to_ascii_lowercase();
        // Reject native binaries, libraries, and script executables that may live in top-app
        if lower.ends_with(".so")
            || lower.ends_with(".sh")
            || lower.ends_with(".bin")
            || lower.ends_with(".dex")
            || lower.ends_with(".oat")
        {
            return false;
        }

        // Ignore background provider/service processes, IMEs, and common system daemons
        if lower.starts_with("surfaceflinger")
            || lower.starts_with("android.hardware")
            || lower.starts_with("vendor.")
            || lower.starts_with("composer-service")
            || lower.contains("inputmethod")
            || lower.contains("keyboard")
            || lower.ends_with(".tts")
            || lower.ends_with(":hud")
            || lower.ends_with(":provider")
            || lower.ends_with(":push")
            || lower.ends_with(":channel")
            || lower.contains(":sandboxed_process")
            || lower.contains(":isolated_process")
            || lower.contains(":privileged_process")
            || lower == "system_server"
        {
            return false;
        }

        // Strict Android package syntax validation on base package (before any `:subprocess` tag)
        let base_pkg = trimmed.split(':').next().unwrap_or("");
        let mut segment_count = 0usize;
        for seg in base_pkg.split('.') {
            let bytes = seg.as_bytes();
            if bytes.is_empty() {
                return false;
            }
            if !(bytes[0].is_ascii_alphabetic() || bytes[0] == b'_') {
                return false;
            }
            if !bytes.iter().all(|b| b.is_ascii_alphanumeric() || *b == b'_') {
                return false;
            }
            segment_count += 1;
        }
        if segment_count < 2 {
            return false;
        }

        // Exclude transient system overlays (SystemUI / PermissionController / PackageInstaller)
        if Self::is_transient_system_overlay(base_pkg) {
            return false;
        }

        true
    }

    fn extract_pkg_from_dumpsys_line(line: &str) -> Option<String> {
        for part in line.split_whitespace() {
            if part.contains('/') && part.contains('.') {
                let token = part.trim_matches(|c: char| {
                    c == '{' || c == '}' || c == ',' || c == ';'
                });
                let before_slash = token.split('/').next()?;
                let pkg = before_slash
                    .split('{')
                    .last()
                    .unwrap_or(before_slash)
                    .split(':')
                    .next()
                    .unwrap_or("")
                    .trim();
                if Self::is_valid_user_package(pkg) {
                    return Some(pkg.to_string());
                }
            }
        }
        None
    }

    /// Parses `dumpsys activity activities` or `dumpsys window` output in strict
    /// priority order so pulling down the NotificationShade (`mCurrentFocus`)
    /// never overrides the underlying `topResumedActivity` / `mFocusedApp`.
    pub(crate) fn parse_dumpsys_top_package(output: &str) -> Option<String> {
        let passes: &[fn(&str) -> bool] = &[
            |l| l.contains("topResumedActivity"),
            |l| l.contains("mResumedActivity") || l.contains("ResumedActivity:"),
            |l| l.contains("mFocusedApp"),
            |l| l.contains("mCurrentFocus"),
        ];

        for pred in passes {
            for line in output.lines() {
                if pred(line) {
                    if let Some(pkg) = Self::extract_pkg_from_dumpsys_line(line) {
                        return Some(pkg);
                    }
                }
            }
        }

        None
    }

    #[cfg(target_os = "android")]
    fn query_dumpsys_top_app() -> Option<String> {
        use std::process::Command;
        use std::sync::{Mutex, OnceLock};
        use std::time::{SystemTime, UNIX_EPOCH};

        // Anti-throttling cache: avoid invoking dumpsys faster than once per second,
        // returning the last valid package during sub-second bursts.
        static LAST_DUMPSYS_CACHE: OnceLock<Mutex<(u64, Option<String>)>> = OnceLock::new();
        let cache = LAST_DUMPSYS_CACHE.get_or_init(|| Mutex::new((0, None)));

        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();

        if let Ok(guard) = cache.lock() {
            if now.saturating_sub(guard.0) < 1 && guard.0 > 0 {
                return guard.1.clone();
            }
        }

        // Priority A: dumpsys activity activities (topResumedActivity stays accurate
        // even when NotificationShade / Quick Settings / Volume HUD has window focus).
        let mut resolved = None;
        if let Ok(output) = Command::new("dumpsys").args(&["activity", "activities"]).output() {
            if output.status.success() {
                let out_str = String::from_utf8_lossy(&output.stdout);
                resolved = Self::parse_dumpsys_top_package(&out_str);
            }
        }

        // Priority B: dumpsys window (mFocusedApp preferred over mCurrentFocus).
        if resolved.is_none() {
            if let Ok(output) = Command::new("dumpsys").args(&["window"]).output() {
                if output.status.success() {
                    let out_str = String::from_utf8_lossy(&output.stdout);
                    resolved = Self::parse_dumpsys_top_package(&out_str);
                }
            }
        }

        if let Ok(mut guard) = cache.lock() {
            *guard = (now, resolved.clone());
        }

        resolved
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_valid_user_package_filter() {
        assert!(ForegroundDetector::is_valid_user_package("com.tencent.ig"));
        assert!(ForegroundDetector::is_valid_user_package("com.mobile.legends"));
        assert!(ForegroundDetector::is_valid_user_package("com.miHoYo.GenshinImpact"));
        assert!(ForegroundDetector::is_valid_user_package("com.android.chrome"));
        assert!(!ForegroundDetector::is_valid_user_package("surfaceflinger"));
        assert!(!ForegroundDetector::is_valid_user_package("vendor.qti.hardware.display"));
        assert!(!ForegroundDetector::is_valid_user_package("system_server"));
        assert!(!ForegroundDetector::is_valid_user_package("com.google.android.inputmethod.latin"));
        assert!(!ForegroundDetector::is_valid_user_package("com.google.android.tts"));
        // Reject native binaries & shared objects in top-app (live X698 regression fix)
        assert!(!ForegroundDetector::is_valid_user_package(
            "/data/app/~~qfBjGV1q5XC6zAfu7kJvqg==/com.rvext.patcher-xyz==/lib/arm64/librvx_daemon.so"
        ));
        assert!(!ForegroundDetector::is_valid_user_package("librvx_daemon.so"));
        // Reject Chrome sandboxed/privileged helper subprocesses
        assert!(!ForegroundDetector::is_valid_user_package(
            "com.android.chrome:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:5"
        ));
        assert!(!ForegroundDetector::is_valid_user_package("com.android.chrome:privileged_process0"));
        // Reject transient system overlays (status bar / notification shade / permission dialogs)
        assert!(!ForegroundDetector::is_valid_user_package("com.android.systemui"));
        assert!(!ForegroundDetector::is_valid_user_package("com.android.permissioncontroller"));
        assert!(!ForegroundDetector::is_valid_user_package("com.google.android.permissioncontroller"));
        assert!(ForegroundDetector::is_transient_system_overlay("com.android.systemui"));
        assert!(ForegroundDetector::is_transient_system_overlay("com.android.systemui:screenshot"));
    }

    #[test]
    fn test_parse_dumpsys_top_package_ignores_notification_shade() {
        let live_shade_window = "\
  mCurrentFocus=Window{b38e71b u0 NotificationShade}
  mFocusedApp=ActivityRecord{fce9c51 u0 com.miHoYo.GenshinImpact/com.miHoYo.GetMobileInfo.MainActivity t25}
";
        assert_eq!(
            ForegroundDetector::parse_dumpsys_top_package(live_shade_window),
            Some("com.miHoYo.GenshinImpact".to_string())
        );

        let activities_out = "\
    topResumedActivity=ActivityRecord{fce9c51 u0 com.android.chrome/com.google.android.apps.chrome.Main t25}
  ResumedActivity: ActivityRecord{fce9c51 u0 com.android.chrome/com.google.android.apps.chrome.Main t25}
  mCurrentFocus=Window{b38e71b u0 com.android.systemui/com.android.systemui.shade}
";
        assert_eq!(
            ForegroundDetector::parse_dumpsys_top_package(activities_out),
            Some("com.android.chrome".to_string())
        );

        let shade_only = "  mCurrentFocus=Window{b38e71b u0 NotificationShade}\n";
        assert_eq!(ForegroundDetector::parse_dumpsys_top_package(shade_only), None);
    }

    #[test]
    fn test_select_top_package_from_candidates_disambiguation() {
        let detector = ForegroundDetector::new();

        // Single valid package fast path
        assert_eq!(
            detector.select_top_package_from_candidates(&["com.miHoYo.GenshinImpact".to_string()], None),
            Some("com.miHoYo.GenshinImpact".to_string())
        );

        // Multiple candidates disambiguated via dumpsys
        assert_eq!(
            detector.select_top_package_from_candidates(
                &[
                    "com.rvext.patcher".to_string(),
                    "com.miHoYo.GenshinImpact".to_string()
                ],
                Some("com.miHoYo.GenshinImpact".to_string())
            ),
            Some("com.miHoYo.GenshinImpact".to_string())
        );

        // Rate-limited dumpsys fallback: prefers configured Game over patcher/launcher
        assert_eq!(
            detector.select_top_package_from_candidates(
                &[
                    "com.miHoYo.GenshinImpact".to_string(),
                    "com.rvext.patcher".to_string()
                ],
                None
            ),
            Some("com.miHoYo.GenshinImpact".to_string())
        );
    }
}
