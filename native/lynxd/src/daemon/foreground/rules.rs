use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AppCategory {
    Game,
    Benchmark,
    Media,
    System,
    Normal,
}

impl AppCategory {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Game => "Game",
            Self::Benchmark => "Benchmark",
            Self::Media => "Media",
            Self::System => "System",
            Self::Normal => "Normal",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Confidence {
    High,   // Exact match in embedded database or user applist
    Medium, // Known publisher or game keyword match
    Low,    // Fallback heuristic
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ForegroundApp {
    pub package: String,
    pub category: AppCategory,
    pub confidence: Confidence,
    pub target_profile: Option<String>,
    pub target_refresh_rate: Option<u32>,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct AppRuleMeta {
    pub adaptive_authority: Option<i32>,
    pub gpu_min_freq_khz: Option<u64>,
    pub gpu_max_freq_khz: Option<u64>,
    pub gpu_boost_level: Option<i32>,
    pub auto_floating_hud: Option<bool>,
    pub color_profile: Option<String>,
    pub is_game: Option<bool>,
}

pub struct RulesEngine {
    custom_games: Vec<String>,
    app_rules: Vec<(String, String, Option<u32>)>, // (packageName lowercase, targetProfile lowercase, optional targetRefreshRate Hz)
    rule_meta: Vec<(String, AppRuleMeta)>,
    disabled_packages: Vec<String>,
}

impl RulesEngine {
    pub fn new() -> Self {
        let mut engine = Self {
            custom_games: Vec::new(),
            app_rules: Vec::new(),
            rule_meta: Vec::new(),
            disabled_packages: Vec::new(),
        };
        engine.load_default_custom_lists();
        engine
    }

    pub fn get_rule_meta(&self, package: &str) -> Option<&AppRuleMeta> {
        let pkg_lower = package.to_lowercase();
        self.rule_meta
            .iter()
            .find(|(p, _)| p == &pkg_lower)
            .map(|(_, m)| m)
    }

    /// Loads custom target apps from user storage, module root, TSV rules, app_rules.json, and config.json.
    pub fn load_default_custom_lists(&mut self) {
        // 1. Load app_rules.json FIRST so disabled_packages suppresses stale TSV / applist_perf entries.
        let json_candidates = [
            "/data/adb/modules/Lynx/core/app_rules.json",
            "/data/adb/lynx/app_rules.json",
            "./core/app_rules.json",
        ];
        let mut sorted_json: Vec<(u64, PathBuf)> = Vec::new();
        for &rule_path in &json_candidates {
            let p = PathBuf::from(rule_path);
            if p.exists() {
                let mtime = fs::metadata(&p)
                    .and_then(|m| m.modified())
                    .map(|t| t.duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_millis() as u64)
                    .unwrap_or(0);
                sorted_json.push((mtime, p));
            }
        }
        sorted_json.sort_by_key(|(mtime, _)| *mtime);
        for (_, p) in sorted_json {
            self.load_app_rules_json(&p);
        }

        // 2. Check all applist_perf.txt candidates and merge them (root-only paths; never public /sdcard)
        let candidates = [
            "/data/adb/lynx/applist_perf.txt",
            "/data/adb/modules/Lynx/core/applist_perf.txt",
            "./core/applist_perf.txt",
        ];
        for &c in &candidates {
            let p = PathBuf::from(c);
            if p.exists() {
                self.load_custom_file(&p);
            }
        }

        // 3. Check app_rules.tsv (including /core/app_rules.tsv matching Kotlin writer)
        let tsv_candidates = [
            "/data/adb/lynx/app_rules.tsv",
            "/data/adb/modules/Lynx/core/app_rules.tsv",
            "/data/adb/modules/Lynx/app_rules.tsv",
            "./app_rules.tsv",
        ];
        let mut sorted_tsv: Vec<(u64, PathBuf)> = Vec::new();
        for &tsv in &tsv_candidates {
            let p = PathBuf::from(tsv);
            if p.exists() {
                let mtime = fs::metadata(&p)
                    .and_then(|m| m.modified())
                    .map(|t| t.duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_millis() as u64)
                    .unwrap_or(0);
                sorted_tsv.push((mtime, p));
            }
        }
        sorted_tsv.sort_by_key(|(mtime, _)| *mtime);
        for (_, p) in sorted_tsv {
            self.load_tsv_file(&p);
        }

        // 4. Check custom_apps array inside config.json
        let cfg_candidates = [
            "/data/adb/modules/Lynx/config.json",
            "/data/adb/lynx/config.json",
            "./config.json",
        ];
        for &cfg in &cfg_candidates {
            let p = PathBuf::from(cfg);
            if p.exists() {
                self.load_config_custom_apps(&p);
            }
        }
    }

    pub fn load_app_rules_json(&mut self, path: &Path) {
        let Ok(content) = fs::read_to_string(path) else { return };
        for block in split_json_objects(&content) {
            let pkg = extract_json_string(block, "packageName");
            if let Some(pkg) = pkg {
                let pkg_lower = pkg.trim().to_lowercase();
                if pkg_lower.is_empty() {
                    continue;
                }
                let profile = extract_json_string(block, "targetProfile")
                    .unwrap_or_else(|| "performance".to_string())
                    .trim()
                    .to_lowercase();
                let target_hz = extract_json_i32(block, "targetRefreshRate")
                    .and_then(|v| if (30..=240).contains(&v) { Some(v as u32) } else { None });
                let enabled = extract_json_bool(block, "enabled").unwrap_or(true);
                let meta = AppRuleMeta {
                    adaptive_authority: extract_json_i32(block, "adaptiveAuthority"),
                    gpu_min_freq_khz: extract_json_i32(block, "gpuMinFreqKhz")
                        .and_then(|v| if v > 0 { Some(v as u64) } else { None }),
                    gpu_max_freq_khz: extract_json_i32(block, "gpuMaxFreqKhz")
                        .and_then(|v| if v > 0 { Some(v as u64) } else { None }),
                    gpu_boost_level: extract_json_i32(block, "gpuBoostLevel")
                        .filter(|v| (0..=3).contains(v)),
                    auto_floating_hud: extract_json_bool(block, "autoFloatingHud"),
                    color_profile: extract_json_string(block, "colorProfile")
                        .filter(|s| !s.trim().is_empty()),
                    is_game: extract_json_bool(block, "isGame"),
                };

                if enabled {
                    self.disabled_packages.retain(|p| p != &pkg_lower);
                    if !self.custom_games.contains(&pkg_lower) {
                        self.custom_games.push(pkg_lower.clone());
                    }
                    self.app_rules.retain(|(p, _, _)| p != &pkg_lower);
                    self.app_rules.push((pkg_lower.clone(), profile, target_hz));
                    self.rule_meta.retain(|(p, _)| p != &pkg_lower);
                    self.rule_meta.push((pkg_lower, meta));
                } else {
                    if !self.disabled_packages.contains(&pkg_lower) {
                        self.disabled_packages.push(pkg_lower.clone());
                    }
                    self.custom_games.retain(|p| p != &pkg_lower);
                    self.app_rules.retain(|(p, _, _)| p != &pkg_lower);
                    self.rule_meta.retain(|(p, _)| p != &pkg_lower);
                }
            }
        }
    }

    pub fn load_custom_file(&mut self, path: &Path) {
        if let Ok(content) = fs::read_to_string(path) {
            for line in content.lines() {
                let trimmed = line.trim();
                if !trimmed.is_empty() && !trimmed.starts_with('#') {
                    let lower = trimmed.to_lowercase();
                    if !self.disabled_packages.contains(&lower) && !self.custom_games.contains(&lower) {
                        self.custom_games.push(lower);
                    }
                }
            }
        }
    }

    pub fn load_tsv_file(&mut self, path: &Path) {
        if let Ok(content) = fs::read_to_string(path) {
            for line in content.lines() {
                let trimmed = line.trim();
                if trimmed.is_empty() || trimmed.starts_with('#') {
                    continue;
                }
                let parts: Vec<&str> = trimmed.split('|').collect();
                if !parts.is_empty() {
                    let pkg = parts[0].trim().to_lowercase();
                    if !pkg.is_empty() && !self.disabled_packages.contains(&pkg) {
                        if !self.custom_games.contains(&pkg) {
                            self.custom_games.push(pkg.clone());
                        }
                        if parts.len() >= 2 {
                            let prof = parts[1].trim().to_lowercase();
                            if !prof.is_empty() {
                                let prev_hz = self
                                    .app_rules
                                    .iter()
                                    .find(|(p, _, _)| p == &pkg)
                                    .and_then(|(_, _, hz)| *hz);
                                let next_hz = match parts.get(2).map(|s| s.trim()) {
                                    Some(col) if !col.is_empty() => col
                                        .parse::<i32>()
                                        .ok()
                                        .and_then(|v| if (30..=240).contains(&v) { Some(v as u32) } else { None }),
                                    _ => prev_hz,
                                };
                                self.app_rules.retain(|(p, _, _)| p != &pkg);
                                self.app_rules.push((pkg, prof, next_hz));
                            }
                        }
                    }
                }
            }
        }
    }

    pub fn load_config_custom_apps(&mut self, path: &Path) {
        if let Ok(content) = fs::read_to_string(path) {
            if let Some(pos) = content.find("\"custom_apps\"") {
                let rem = &content[pos..];
                if let (Some(b_start), Some(b_end)) = (rem.find('['), rem.find(']')) {
                    let array_str = &rem[b_start + 1..b_end];
                    for token in array_str.split(',') {
                        let clean = token.replace('"', "").replace('\\', "").trim().to_lowercase();
                        if !clean.is_empty() && !self.disabled_packages.contains(&clean) && !self.custom_games.contains(&clean) {
                            self.custom_games.push(clean);
                        }
                    }
                }
            }
        }
    }

    /// Deterministically categorizes an application package.
    pub fn categorize(&self, package: &str) -> ForegroundApp {
        let pkg_lower = package.to_lowercase();
        // Honor explicit disabled rules from app_rules.json even for KNOWN_GAMES / BENCHMARKS
        if self.disabled_packages.contains(&pkg_lower) {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Normal,
                confidence: Confidence::High,
                target_profile: None,
                target_refresh_rate: None,
            };
        }
        // 1. Exact match takes absolute priority
        let exact_rule = self.app_rules.iter().find(|(p, _, _)| p == &pkg_lower);
        // 2. Substring match finds the longest matching pattern (most specific match)
        let substring_rule = self
            .app_rules
            .iter()
            .filter(|(p, _, _)| pkg_lower.contains(p.as_str()))
            .max_by_key(|(p, _, _)| p.len());

        let matched_rule = exact_rule.or(substring_rule);
        let matched_meta = matched_rule.and_then(|(p, _, _)| {
            self.rule_meta.iter().find(|(mp, _)| mp == p).map(|(_, m)| m)
        });
        // Honor adaptiveAuthority == 0 (telemetry-only: do not force target_profile)
        let custom_target_profile = if matched_meta.and_then(|m| m.adaptive_authority) == Some(0) {
            None
        } else {
            matched_rule.map(|(_, prof, _)| prof.clone())
        };
        let custom_target_hz = matched_rule.and_then(|(_, _, hz)| *hz);
        let meta_is_game = matched_meta.and_then(|m| m.is_game);

        // ── Tier 1: Exact Benchmark Signatures ──────────────────────────────
        const BENCHMARKS: &[&str] = &[
            "com.antutu.abenchmark",
            "com.antutu.benchmark.full",
            "com.antutu.benchmark.full.lite",
            "com.antutu.benchmark",
            "com.primatelabs.geekbench5",
            "com.primatelabs.geekbench6",
            "com.futuremark.pcmark.android.benchmark",
            "com.futuremark.3dmark.android",
            "com.ludashi.benchmark",
            "com.andromeda.androbench2",
            "skynet.cputhrottlingtest",
            "com.greenecomputing.flint",
        ];
        let is_benchmark = BENCHMARKS.contains(&pkg_lower.as_str())
            || BENCHMARKS.iter().any(|b| pkg_lower.starts_with(b));
        if is_benchmark {
            // If the user configured an EXACT rule for this benchmark package, respect it.
            // Otherwise, default to "extreme" so generic substring rules (like legacy "antutu|performance")
            // never downgrade a recognized benchmark!
            let target = exact_rule
                .map(|(_, prof, _)| prof.clone())
                .or(custom_target_profile)
                .unwrap_or_else(|| "extreme".to_string());
            let final_target = if target == "performance" && exact_rule.is_none() {
                "extreme".to_string()
            } else {
                target
            };
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Benchmark,
                confidence: Confidence::High,
                target_profile: Some(final_target),
                target_refresh_rate: custom_target_hz,
            };
        }

        // ── Tier 2: Exact Known Game Signatures ─────────────────────────────
        const KNOWN_GAMES: &[&str] = &[
            "com.mobile.legends",
            "com.tencent.ig",
            "com.pubg.krmobile",
            "com.pubg.imobile",
            "com.vng.pubgmobile",
            "com.dts.freefireth",
            "com.dts.freefiremax",
            "com.mihoyo.genshinimpact",
            "com.hoyoverse.hkrpgoversea",
            "com.hoyoverse.nap",
            "com.epicgames.fortnite",
            "com.mojang.minecraftpe",
            "com.riotgames.league.wildrift",
            "com.activision.callofduty.shooter",
            "com.garena.game.codm",
            "com.roblox.client",
            "com.carxtech.sr",
            "com.ea.gp.apexleadsmobile",
            "com.kurogame.wutheringwaves.global",
        ];
        if KNOWN_GAMES.contains(&pkg_lower.as_str()) {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Game,
                confidence: Confidence::High,
                target_profile: custom_target_profile,
                target_refresh_rate: custom_target_hz,
            };
        }

        // ── Tier 3: Exact Known Media & Video Streaming Signatures ──────────
        // Checked BEFORE custom/keyword substring rules so WeChat, CapCut, TikTok, IG, etc.
        // are never hijacked into Game Mode by broad package prefixes.
        const MEDIA_APPS: &[&str] = &[
            "com.spotify.music",
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "com.google.android.apps.youtube.music",
            "com.netflix.mediaclient",
            "com.apple.android.music",
            "org.videolan.vlc",
            "tv.twitch.android.app",
            "com.mxtech.videoplayer.ad",
            "com.mxtech.videoplayer.pro",
            "com.disney.disneyplus",
            "com.amazon.avod.thirdpartyclient",
            "com.twitter.android",
            "com.twitter.android.lite",
            "com.zhiliaoapp.musically",
            "com.zhiliaoapp.musically.go",
            "com.instagram.android",
            "com.instagram.barcelona",
            "com.ss.android.ugc.trill",
            "com.ss.android.ugc.aweme",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.snapchat.android",
            "com.lemon.lvoverseas",
            "com.lemon.lvoverseas.lite",
            "com.kwai.video",
            "com.kwai.bulldog",
            "sg.bigo.live",
        ];
        if MEDIA_APPS.contains(&pkg_lower.as_str()) {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Media,
                confidence: Confidence::High,
                target_profile: custom_target_profile,
                target_refresh_rate: custom_target_hz,
            };
        }

        // ── Tier 4: User Custom Applist (applist_perf.txt / app_rules.json) ─
        for custom in &self.custom_games {
            if pkg_lower.contains(custom) {
                let target = custom_target_profile
                    .or_else(|| {
                        if matched_meta.and_then(|m| m.adaptive_authority) == Some(0) {
                            None
                        } else {
                            Some("performance".to_string())
                        }
                    });
                let cat = if meta_is_game == Some(false) {
                    AppCategory::Normal
                } else {
                    AppCategory::Game
                };
                return ForegroundApp {
                    package: package.to_string(),
                    category: cat,
                    confidence: Confidence::High,
                    target_profile: target,
                    target_refresh_rate: custom_target_hz,
                };
            }
        }

        // ── Tier 5: System Services, UI & OEM Launchers ─────────────────────
        if pkg_lower.starts_with("com.android.systemui")
            || pkg_lower.starts_with("com.android.settings")
            || pkg_lower.starts_with("com.android.launcher")
            || pkg_lower.starts_with("com.google.android.apps.nexuslauncher")
            || pkg_lower.starts_with("com.miui.home")
            || pkg_lower.starts_with("com.transsion.xoslauncher")
            || pkg_lower.starts_with("com.sec.android.app.launcher")
            || pkg_lower.starts_with("com.oppo.launcher")
            || pkg_lower.starts_with("com.bbk.launcher2")
            || pkg_lower == "android"
        {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::System,
                confidence: Confidence::High,
                target_profile: custom_target_profile,
                target_refresh_rate: custom_target_hz,
            };
        }

        // ── Tier 6: Keyword / Publisher Heuristics ──────────────────────────
        if pkg_lower.contains("benchmark") || pkg_lower.contains("throttling") {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Benchmark,
                confidence: Confidence::Medium,
                target_profile: custom_target_profile.or_else(|| Some("extreme".to_string())),
                target_refresh_rate: custom_target_hz,
            };
        }

        if pkg_lower.contains("game")
            || pkg_lower.contains("pubg")
            || pkg_lower.contains("codm")
            || pkg_lower.contains("genshin")
            || pkg_lower.contains("moonton")
            || pkg_lower.contains("garena")
            || pkg_lower.contains("hoyoverse")
            || pkg_lower.contains("gameloft")
            || pkg_lower.contains("konami")
        {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Game,
                confidence: Confidence::Medium,
                target_profile: custom_target_profile,
                target_refresh_rate: custom_target_hz,
            };
        }

        if pkg_lower.contains("tiktok")
            || pkg_lower.contains("musically")
            || pkg_lower.contains("trill")
            || pkg_lower.contains("shortvideo")
            || pkg_lower.contains("snackvideo")
        {
            return ForegroundApp {
                package: package.to_string(),
                category: AppCategory::Media,
                confidence: Confidence::Medium,
                target_profile: custom_target_profile,
                target_refresh_rate: custom_target_hz,
            };
        }

        // ── Tier 7: Default Normal Application ──────────────────────────────
        ForegroundApp {
            package: package.to_string(),
            category: AppCategory::Normal,
            confidence: Confidence::Low,
            target_profile: custom_target_profile,
            target_refresh_rate: custom_target_hz,
        }
    }

    /// Excludes system, launcher, social, browser, and Indonesian banking/e-wallet packages
    /// from automatic runtime Game discovery so financial/messaging apps never trigger Game Mode.
    pub fn is_excluded_from_auto_discovery(pkg: &str) -> bool {
        let base = pkg.split(':').next().unwrap_or(pkg).trim().to_ascii_lowercase();
        if base.is_empty() {
            return true;
        }
        const PREFIXES: &[&str] = &[
            "com.android.",
            "com.google.android.",
            "com.noir.lynx",
            "id.bmri.",
            "id.dana",
            "com.gojek.",
            "id.krom.",
            "id.co.seabank.",
            "com.bca",
            "id.co.bri.",
            "com.bsm.",
            "ovo.id",
            "com.shopee",
            "id.co.bankraya",
            "com.btpn.",
            "com.jago.",
            "com.cimb.",
            "id.co.cimbniaga.",
            "com.bni.",
            "src.com.bni",
            "id.co.bni",
            "com.telkom.mwallet",
            "id.co.bankmega.",
            "com.bankmega.",
            "id.co.permata.",
            "net.myinfosys.permatamobile",
            "id.co.danamon.",
            "id.co.btn.",
            "com.whatsapp",
            "org.telegram",
            "org.thoughtcrime.securesms",
            "jp.naver.line",
            "com.facebook.orca",
            "com.discord",
            "com.linkedin.",
            "com.chrome",
            "com.brave.",
            "com.opera.",
            "com.microsoft.emmx",
            "com.kiwibrowser.",
            "org.mozilla",
            "com.sec.android.",
            "com.miui.",
            "com.miui.home",
            "com.transsion.",
            "com.transsion.xoslauncher",
            "com.oppo.launcher",
            "com.bbk.launcher2",
            "com.itel.",
            "com.tecno.",
            "com.grabtaxi.",
            "com.tokopedia.",
            "com.lazada.",
            "com.bukalapak.",
            "com.blibli.",
        ];
        PREFIXES.iter().any(|p| base.starts_with(p))
    }

    /// Scans `/proc/<pid>/maps` text for dedicated game engine or console/PC emulator shared libraries.
    pub fn has_game_engine_in_maps(maps_content: &str) -> bool {
        const ENGINE_AND_EMU_LIBS: &[&str] = &[
            // Native mobile game engines & game audio middleware
            "libunity.so",
            "libil2cpp.so",
            "libue4.so",
            "libunreal.so",
            "libcocos2d",
            "libcocos.so",
            "libgodot_android.so",
            "libgodot.so",
            "libsdl2.so",
            "libsdl3.so",
            "libfmod.so",
            "libfmodstudio.so",
            "libwwise",
            "libakstreammgr",
            "libcri_ware",
            "libcryengine",
            "libdefold",
            "liblove.so",
            "librenpy",
            "libogre",
            // Console & PC Emulators (PSP, GameCube/Wii, Switch, 3DS, PS2, PS1, Dreamcast, NDS, Vita, PC/Box64)
            "libppsspp_jni.so",
            "libdolphin-emu.so",
            "libyuzu-android.so",
            "libsuyu",
            "libcitra_android.so",
            "liblime3ds",
            "libazahar",
            "libaethersx2",
            "libpcsx2",
            "libduckstation",
            "libflycast",
            "libmelonds",
            "libvita3k",
            "libbox64",
            "libretro",
            "libmupen64plus",
            "libdrastic",
        ];
        for line in maps_content.lines() {
            if !line.contains(".so") {
                continue;
            }
            let lower = line.to_ascii_lowercase();
            if ENGINE_AND_EMU_LIBS.iter().any(|sig| lower.contains(sig)) {
                return true;
            }
        }
        false
    }

    /// Parses Android 12+ `dumpsys game` output to check whether `GameManagerService` tracks `pkg`.
    pub fn parse_dumpsys_game_has_pkg(dumpsys_game_out: &str, pkg: &str) -> bool {
        let target = pkg.split(':').next().unwrap_or(pkg).trim().to_ascii_lowercase();
        if target.is_empty() {
            return false;
        }
        for line in dumpsys_game_out.lines() {
            for token in line.split(|c: char| c.is_whitespace() || matches!(c, '{' | '}' | ',' | ':' | ';' | '(' | ')' | '[' | ']')) {
                if token.eq_ignore_ascii_case(&target) {
                    return true;
                }
            }
        }
        false
    }

    /// Parses `dumpsys package <pkg>` output for Android `IS_GAME` / `CATEGORY_GAME` metadata.
    pub fn parse_dumpsys_package_is_game(dumpsys_output: &str) -> bool {
        for line in dumpsys_output.lines() {
            let trimmed = line.trim();
            if (trimmed.contains("flags=[") || trimmed.contains("pkgFlags=["))
                && trimmed.split(|c: char| c.is_whitespace() || matches!(c, '[' | ']' | '|'))
                    .any(|tok| tok == "IS_GAME")
            {
                return true;
            }
            let lower = trimmed.to_ascii_lowercase();
            if lower.contains("category=game") || lower.contains("appcategory=0") {
                return true;
            }
            if lower.contains("category=0") && !lower.contains("android.intent.category.") {
                return true;
            }
        }
        false
    }

    /// Universal 2-Tier Runtime Auto-Discovery for games & emulators missing from static lists:
    /// - Tier B (Zero-Fork): reads `/proc/<pid>/maps` of active package PIDs for engine/emulator `.so`s.
    /// - Tier A (One-Shot Cached): queries Android `GameManagerService` (`dumpsys game`) and `dumpsys package`.
    pub fn detect_runtime_game_for_pkg(pkg: &str) -> bool {
        if Self::is_excluded_from_auto_discovery(pkg) {
            return false;
        }

        // Tier B: Zero-Fork /proc/<pid>/maps library fingerprint
        let pids = crate::subsystems::GameController::find_all_pids_for_package(pkg);
        for pid in pids {
            if let Ok(maps) = fs::read_to_string(format!("/proc/{}/maps", pid)) {
                if Self::has_game_engine_in_maps(&maps) {
                    return true;
                }
            }
        }

        // Tier A: Android GameManagerService / PackageManager CATEGORY_GAME metadata (cached by caller)
        #[cfg(target_os = "android")]
        {
            if let Ok(out) = std::process::Command::new("dumpsys").arg("game").output() {
                if out.status.success() {
                    let stdout = String::from_utf8_lossy(&out.stdout);
                    if Self::parse_dumpsys_game_has_pkg(&stdout, pkg) {
                        return true;
                    }
                }
            }
            let base_pkg = pkg.split(':').next().unwrap_or(pkg).trim();
            if !base_pkg.is_empty() {
                if let Ok(out) = std::process::Command::new("dumpsys")
                    .args(&["package", base_pkg])
                    .output()
                {
                    if out.status.success() {
                        let stdout = String::from_utf8_lossy(&out.stdout);
                        if Self::parse_dumpsys_package_is_game(&stdout) {
                            return true;
                        }
                    }
                }
            }
        }

        false
    }
}

/// Scans JSON text for top-level/nested object slices while properly respecting
/// string quotes and backslash-escaped characters (`\"`, `\\`).
fn split_json_objects(content: &str) -> Vec<&str> {
    let mut objects = Vec::new();
    let bytes = content.as_bytes();
    let mut in_string = false;
    let mut escaped = false;
    let mut stack: Vec<usize> = Vec::new();

    for (i, &b) in bytes.iter().enumerate() {
        if in_string {
            if escaped {
                escaped = false;
            } else if b == b'\\' {
                escaped = true;
            } else if b == b'"' {
                in_string = false;
            }
            continue;
        }
        match b {
            b'"' => in_string = true,
            b'{' => stack.push(i + 1),
            b'}' => {
                if let Some(start) = stack.pop() {
                    if stack.is_empty() && start <= i {
                        objects.push(&content[start..i]);
                    }
                }
            }
            _ => {}
        }
    }
    objects
}

fn extract_json_string(block: &str, key: &str) -> Option<String> {
    let key_pattern = format!("\"{}\"", key);
    let key_pos = block.find(&key_pattern)?;
    let rem = &block[key_pos + key_pattern.len()..];
    let colon_pos = rem.find(':')?;
    let val_rem = rem[colon_pos + 1..].trim_start();
    if !val_rem.starts_with('"') {
        return None;
    }
    let mut out = String::new();
    let mut chars = val_rem[1..].chars();
    while let Some(ch) = chars.next() {
        match ch {
            '\\' => match chars.next() {
                Some('"') => out.push('"'),
                Some('\\') => out.push('\\'),
                Some('/') => out.push('/'),
                Some('n') => out.push('\n'),
                Some('r') => out.push('\r'),
                Some('t') => out.push('\t'),
                Some('b') => out.push('\x08'),
                Some('f') => out.push('\x0c'),
                Some(other) => out.push(other),
                None => return None,
            },
            '"' => return Some(out),
            other => out.push(other),
        }
    }
    None
}

fn extract_json_bool(block: &str, key: &str) -> Option<bool> {
    let key_pattern = format!("\"{}\"", key);
    let key_pos = block.find(&key_pattern)?;
    let rem = &block[key_pos + key_pattern.len()..];
    let colon_pos = rem.find(':')?;
    let val_rem = rem[colon_pos + 1..].trim_start();
    if val_rem.starts_with("true") {
        Some(true)
    } else if val_rem.starts_with("false") {
        Some(false)
    } else {
        None
    }
}

fn extract_json_i32(block: &str, key: &str) -> Option<i32> {
    let key_pattern = format!("\"{}\"", key);
    let key_pos = block.find(&key_pattern)?;
    let rem = &block[key_pos + key_pattern.len()..];
    let colon_pos = rem.find(':')?;
    let val_rem = rem[colon_pos + 1..].trim_start();
    let end = val_rem
        .find(|c: char| !c.is_ascii_digit() && c != '-')
        .unwrap_or(val_rem.len());
    if end == 0 {
        None
    } else {
        val_rem[..end].parse::<i32>().ok()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_categorize_known_games() {
        let engine = RulesEngine::new();
        let app = engine.categorize("com.mobile.legends");
        assert_eq!(app.category, AppCategory::Game);
        assert_eq!(app.confidence, Confidence::High);

        let app2 = engine.categorize("com.tencent.ig");
        assert_eq!(app2.category, AppCategory::Game);
        assert_eq!(app2.confidence, Confidence::High);
    }

    #[test]
    fn test_categorize_benchmarks() {
        let engine = RulesEngine::new();
        let app = engine.categorize("com.primatelabs.geekbench6");
        assert_eq!(app.category, AppCategory::Benchmark);
        assert_eq!(app.confidence, Confidence::High);
    }

    #[test]
    fn test_categorize_media() {
        let engine = RulesEngine::new();
        let app = engine.categorize("com.spotify.music");
        assert_eq!(app.category, AppCategory::Media);
        assert_eq!(app.confidence, Confidence::High);

        let twitter = engine.categorize("com.twitter.android");
        assert_eq!(twitter.category, AppCategory::Media);
        assert_eq!(twitter.confidence, Confidence::High);
        assert_eq!(twitter.target_profile, None);

        let tiktok = engine.categorize("com.zhiliaoapp.musically");
        assert_eq!(tiktok.category, AppCategory::Media);
        assert_eq!(tiktok.confidence, Confidence::High);
        assert_eq!(tiktok.target_profile, None);
    }

    #[test]
    fn test_categorize_system() {
        let engine = RulesEngine::new();
        let app = engine.categorize("com.android.settings");
        assert_eq!(app.category, AppCategory::System);
        assert_eq!(app.confidence, Confidence::High);
    }

    #[test]
    fn test_categorize_normal() {
        let engine = RulesEngine::new();
        let app = engine.categorize("org.wikipedia");
        assert_eq!(app.category, AppCategory::Normal);
        assert_eq!(app.confidence, Confidence::Low);
    }

    #[test]
    fn test_load_tsv_and_config_custom_apps() {
        let mut engine = RulesEngine::new();

        let temp_dir = std::env::temp_dir();
        let tsv_path = temp_dir.join("test_app_rules.tsv");
        let cfg_path = temp_dir.join("test_config.json");

        std::fs::write(&tsv_path, "com.custom.gameone|performance\ncom.custom.gametwo|extreme\n").unwrap();
        std::fs::write(&cfg_path, "{\"game_manager\":{\"custom_apps\":[\"com.custom.gamethree\",\"com.custom.gamefour\"]}}").unwrap();

        engine.load_tsv_file(&tsv_path);
        engine.load_config_custom_apps(&cfg_path);

        let a1 = engine.categorize("com.custom.gameone");
        assert_eq!(a1.category, AppCategory::Game);

        let a2 = engine.categorize("com.custom.gamethree");
        assert_eq!(a2.category, AppCategory::Game);

        let _ = std::fs::remove_file(&tsv_path);
        let _ = std::fs::remove_file(&cfg_path);
    }

    #[test]
    fn test_benchmark_exact_match_over_substring_rule() {
        let mut engine = RulesEngine::new();
        engine.app_rules.push(("antutu".to_string(), "performance".to_string(), None));
        engine.app_rules.push(("com.antutu.abenchmark".to_string(), "extreme".to_string(), None));

        let app = engine.categorize("com.antutu.ABenchMark");
        assert_eq!(app.category, AppCategory::Benchmark);
        assert_eq!(app.target_profile, Some("extreme".to_string()));
    }

    #[test]
    fn test_benchmark_generic_substring_never_downgrades_to_performance() {
        let mut engine = RulesEngine::new();
        engine.app_rules.push(("antutu".to_string(), "performance".to_string(), None));

        let app = engine.categorize("com.antutu.ABenchMark");
        assert_eq!(app.category, AppCategory::Benchmark);
        assert_eq!(app.target_profile, Some("extreme".to_string()));
    }

    #[test]
    fn test_has_game_engine_in_maps_multi_engine_and_emulator() {
        let unity_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.foo/lib/arm64/libunity.so\n";
        let ue_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.foo/lib/arm64/libUE4.so\n";
        let cocos_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.foo/lib/arm64/libcocos2dcpp.so\n";
        let godot_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.foo/lib/arm64/libgodot_android.so\n";
        let sdl_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.foo/lib/arm64/libSDL2.so\n";
        let ppsspp_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/org.ppsspp/lib/arm64/libppsspp_jni.so\n";
        let dolphin_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/org.dolphin/lib/arm64/libdolphin-emu.so\n";
        let yuzu_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/org.yuzu/lib/arm64/libyuzu-android.so\n";
        let ps2_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/xyz.aether/lib/arm64/libaethersx2.so\n";
        let box64_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /data/app/com.winlator/lib/arm64/libbox64.so\n";

        for sample in [
            unity_maps, ue_maps, cocos_maps, godot_maps, sdl_maps, ppsspp_maps, dolphin_maps,
            yuzu_maps, ps2_maps, box64_maps,
        ] {
            assert!(RulesEngine::has_game_engine_in_maps(sample));
        }

        let bank_maps = "71234000-71240000 r-xp 00000000 fd:00 123 /system/lib64/libGLESv3.so\n71235000-71239000 r-xp 00000000 fd:00 124 /system/lib64/libvulkan.so\n";
        assert!(!RulesEngine::has_game_engine_in_maps(bank_maps));
    }

    #[test]
    fn test_parse_dumpsys_game_and_package_is_game() {
        let dumpsys_game = "*Dump GameManagerService*\n\n No intervention found for package com.a3.topgirl.gplay\n";
        assert!(RulesEngine::parse_dumpsys_game_has_pkg(dumpsys_game, "com.a3.topgirl.gplay"));
        assert!(!RulesEngine::parse_dumpsys_game_has_pkg(dumpsys_game, "com.a3.topgirl"));
        assert!(!RulesEngine::parse_dumpsys_game_has_pkg(dumpsys_game, "id.bmri.livin"));

        let legacy_game = "    flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA IS_GAME ]\n    pkgFlags=[ HAS_CODE ]\n";
        assert!(RulesEngine::parse_dumpsys_package_is_game(legacy_game));

        let non_game = "          Category: \"android.intent.category.BROWSABLE\"\n    flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]\n";
        assert!(!RulesEngine::parse_dumpsys_package_is_game(non_game));
    }

    #[test]
    fn test_auto_discovery_exclusion_and_user_override_priority() {
        assert!(RulesEngine::is_excluded_from_auto_discovery("id.bmri.livin"));
        assert!(RulesEngine::is_excluded_from_auto_discovery("id.dana"));
        assert!(RulesEngine::is_excluded_from_auto_discovery("com.bca.mybca.omni.android"));
        assert!(RulesEngine::is_excluded_from_auto_discovery("com.whatsapp"));
        assert!(!RulesEngine::is_excluded_from_auto_discovery("com.a3.topgirl.gplay"));

        let mut engine = RulesEngine::new();
        engine.app_rules.push(("com.indie.customapp".to_string(), "balance".to_string(), None));
        let app = engine.categorize("com.indie.customapp");
        assert_eq!(app.category, AppCategory::Normal);
        assert_eq!(app.target_profile, Some("balance".to_string()));
        assert_eq!(app.target_refresh_rate, None);
    }

    #[test]
    fn test_per_app_refresh_rate_parsed_from_json_and_tsv() {
        let mut engine = RulesEngine::new();
        let temp_dir = std::env::temp_dir();
        let json_path = temp_dir.join("test_app_rules_hz.json");
        let tsv_path = temp_dir.join("test_app_rules_hz.tsv");

        std::fs::write(
            &json_path,
            "[{\"packageName\":\"com.miHoYo.GenshinImpact\",\"targetProfile\":\"extreme\",\"targetRefreshRate\":60,\"enabled\":true},{\"packageName\":\"com.mobile.legends\",\"targetProfile\":\"extreme\",\"targetRefreshRate\":120,\"enabled\":true},{\"packageName\":\"com.lemon.lvoverseas\",\"targetProfile\":\"performance\",\"targetRefreshRate\":-1,\"enabled\":true}]",
        )
        .unwrap();
        engine.load_app_rules_json(&json_path);

        let g_json = engine.categorize("com.miHoYo.GenshinImpact");
        assert_eq!(g_json.target_profile, Some("extreme".to_string()));
        assert_eq!(g_json.target_refresh_rate, Some(60));
        let ml_json = engine.categorize("com.mobile.legends");
        assert_eq!(ml_json.target_refresh_rate, Some(120));
        let cc_json = engine.categorize("com.lemon.lvoverseas");
        assert_eq!(cc_json.target_refresh_rate, None);

        std::fs::write(
            &tsv_path,
            "com.HoYoverse.hkrpgoversea|extreme|60|0|HSR\ncom.mobile.legends|extreme|90|0|MLBB\n",
        )
        .unwrap();
        engine.load_tsv_file(&tsv_path);

        let hsr = engine.categorize("com.HoYoverse.hkrpgoversea");
        assert_eq!(hsr.target_refresh_rate, Some(60));
        let ml_tsv = engine.categorize("com.mobile.legends");
        assert_eq!(ml_tsv.target_refresh_rate, Some(90));

        let _ = std::fs::remove_file(&json_path);
        let _ = std::fs::remove_file(&tsv_path);
    }
}
