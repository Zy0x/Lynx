use std::io::{BufRead, Read, Write};
use std::process::{Command, Stdio};
use std::sync::{Arc, atomic::{AtomicBool, Ordering}};
use std::time::{Duration, Instant};
use super::{now_ms, frame_now_ns, Metric, hardware::Hardware, frames::{Frames, CounterFrames, timestamps, top_package, belongs_to, clean_layer_name, refresh_rate, unique_content_candidate, extract_vsync_period_hz, parse_composition_layers, parse_hwc_fps_ring_buffer}};
use crate::utils::json::quote;

/// Canonical profile normalizer for HUD stream output.
fn normalize_profile_str(p: &str) -> &'static str {
    match p.trim().to_lowercase().as_str() {
        "powersave" | "power_save" | "battery" | "hemat" => "powersave",
        "performance" | "perf" | "game" | "kinerja" => "performance",
        "extreme" | "ekstrem" => "extreme",
        "balance" | "balanced" | "seimbang" => "balance",
        "auto" => "auto",
        "dormant" => "dormant",
        _ => "balance",
    }
}

/// Resolves the current active performance profile with last-known-profile persistence.
/// Updates `last_known` in-place when a profile is successfully detected.
/// Falls back to `last_known` (not "balance") if all detection methods fail temporarily,
/// preventing glitch from empty/unreadable state files at HUD startup.
fn detect_active_profile(last_known: &mut String) -> String {
    // Priority 1: Live ephemeral status snapshot from lynxd daemon (RAM tmpfs first, eMMC mirror fallback)
    for path in &["/dev/lynxd_status.json", "/data/local/tmp/lynxd_status.json"] {
        if let Ok(content) = std::fs::read_to_string(path) {
            if let Some(pos) = content.find("\"profile\":\"") {
                let after = &content[pos + 11..];
                if let Some(end) = after.find('"') {
                    let prof = &after[..end];
                    if !prof.is_empty() {
                        let norm = normalize_profile_str(prof).to_string();
                        *last_known = norm.clone();
                        return norm;
                    }
                }
            }
        }
    }
    // Priority 2: Plaintext active profile markers (/data/adb/lynx/active_profile & /data/local/tmp/lynxd_profile)
    for path in &["/data/adb/lynx/active_profile", "/data/local/tmp/lynxd_profile"] {
        if let Ok(content) = std::fs::read_to_string(path) {
            let p = content.trim();
            if !p.is_empty() {
                let norm = normalize_profile_str(p).to_string();
                *last_known = norm.clone();
                return norm;
            }
        }
    }
    // Priority 3: Android live system property lynx.mode
    if let Ok(output) = Command::new("/system/bin/getprop").arg("lynx.mode").output() {
        let p = String::from_utf8_lossy(&output.stdout).trim().to_string();
        if !p.is_empty() && p != "0" {
            let norm = normalize_profile_str(&p).to_string();
            *last_known = norm.clone();
            return norm;
        }
    }
    // Priority 4: Persistent config.json
    for path in ["/data/adb/modules/Lynx/config.json", "/data/adb/lynx/config.json"] {
        if let Ok(content) = std::fs::read_to_string(path) {
            if let Some(pos) = content.find("\"active_profile\"") {
                if let Some(after) = content[pos..].split(':').nth(1) {
                    let cleaned = after.trim().trim_start_matches('"').split('"').next().unwrap_or("");
                    if !cleaned.is_empty() {
                        let norm = normalize_profile_str(cleaned).to_string();
                        *last_known = norm.clone();
                        return norm;
                    }
                }
            }
        }
    }
    // Priority 5: Rust ProfileStateManager active_profile.json
    if let Some(state) = crate::state::ProfileStateManager::load_active().ok().flatten() {
        if !state.dirty && state.status == "applied" && !state.active_profile.is_empty() {
            let norm = normalize_profile_str(&state.active_profile).to_string();
            *last_known = norm.clone();
            return norm;
        }
    }
    // CRITICAL: Return last_known instead of blindly defaulting to "balance".
    // This prevents the HUD from flashing "balance" during brief file unavailability
    // at startup while the profile files are being written or SELinux is resolving.
    if last_known.is_empty() {
        "balance".to_string()
    } else {
        last_known.clone()
    }
}

/// Execute one bounded system query directly; never invoke a shell pipeline.
fn query(args: &[&str]) -> Result<String, &'static str> {
    let mut child = Command::new("/system/bin/dumpsys").args(args).stdout(Stdio::piped()).stderr(Stdio::null())
        .spawn().map_err(|_| "permission_denied")?;
    let mut output = child.stdout.take().ok_or("unsupported")?;
    let reader = std::thread::spawn(move || { let mut s = String::new(); let _ = output.by_ref().take(2_000_000).read_to_string(&mut s); s });
    let start = Instant::now();
    let success = loop {
        match child.try_wait() {
            Ok(Some(s)) => break s.success(),
            Err(_) => break false,
            _ if start.elapsed() > Duration::from_millis(800) => { let _ = child.kill(); let _ = child.wait(); break false; },
            _ => std::thread::sleep(Duration::from_millis(10)),
        }
    };
    let raw = reader.join().unwrap_or_default();
    if !success || raw.contains("Permission Denial") { Err("permission_denied") } else { Ok(raw) }
}

fn is_valid_android_app_token(token: &str) -> bool {
    let base = token.split(':').next().unwrap_or(token).trim();
    base.contains('.')
        && !base.contains('/')
        && !base.starts_with("android.hardware")
        && !base.contains(".hardware.")
        && !base.starts_with("vendor.")
        && !base.starts_with("com.noir.lynx")
        && !token.ends_with(":isolated_process")
        && !token.ends_with(":sandboxed_process")
        && base != "system_server"
        && !base.contains("inputmethod")
        && base.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '.')
}

/// Sub-millisecond, zero-fork direct kernel cgroup top app inspection.
fn detect_top_package_fast() -> Option<String> {
    let candidates = [
        "/dev/cpuset/top-app/cgroup.procs",
        "/dev/cpuset/top-app/tasks",
        "/dev/cpuset/foreground/cgroup.procs",
        "/sys/fs/cgroup/top-app/cgroup.procs",
        "/sys/fs/cgroup/cgroup.procs",
    ];
    let mut best: Option<(i32, String)> = None;
    for &node in &candidates {
        if let Ok(content) = std::fs::read_to_string(node) {
            for line in content.lines() {
                let pid_str = line.trim();
                if pid_str.is_empty() { continue; }
                let cmdline_path = format!("/proc/{}/cmdline", pid_str);
                if let Ok(bytes) = std::fs::read(&cmdline_path) {
                    if bytes.is_empty() { continue; }
                    let cmd_str = String::from_utf8_lossy(&bytes);
                    let token = cmd_str.split('\0').next().unwrap_or("").trim();
                    if is_valid_android_app_token(token) {
                        let oom_path = format!("/proc/{}/oom_score_adj", pid_str);
                        let oom_adj = std::fs::read_to_string(&oom_path).ok().and_then(|s| s.trim().parse::<i32>().ok()).unwrap_or(999);
                        let clean = token.split(':').next().unwrap_or(token).to_string();
                        if oom_adj <= 0 {
                            return Some(clean);
                        } else if oom_adj < 200 {
                            if best.as_ref().map_or(true, |(score, _)| oom_adj < *score) {
                                best = Some((oom_adj, clean));
                            }
                        }
                    }
                }
            }
        }
    }
    best.map(|(_, pkg)| pkg)
}

pub fn run() {
    // Keep HUD telemetry collector strictly on energy-efficient cores so SurfaceFlinger/sysfs
    // polling never preempts or pollutes caches on reserved game prime cores.
    let hud_cap = crate::hardware::capability::HardwareCapability::resolve();
    let hud_topo = crate::subsystems::game::TopologyMasks::from_policies(
        &hud_cap.cpu.policies,
        hud_cap.cpu.total_cores,
    );
    crate::subsystems::GameController::pin_self_to_little(hud_topo.little_mask);

    let alive = Arc::new(AtomicBool::new(true));
    let stdin_alive = alive.clone();
    std::thread::spawn(move || {
        let stdin = std::io::stdin();
        for line in stdin.lock().lines() {
            match line {
                Ok(l) if l.trim() == "stop" => {
                    stdin_alive.store(false, Ordering::Relaxed);
                    break;
                }
                Err(_) => {
                    // Stdin closed or non-interactive pipe (e.g. su -c /dev/null).
                    // Do NOT kill the collector! The collector will naturally terminate
                    // when stdout breaks (SIGPIPE / EPIPE) when the reader disconnects.
                    break;
                }
                _ => {}
            }
        }
    });
    let mut hw = Hardware::new();
    let mut last_known_profile = String::new();
    let mut last_known_hz: Option<f64> = None;
    let mut frames = Frames::default();
    let mut counter_frames = CounterFrames::default();
    let mut sf_list_broken = false;
    let mut use_counter_mode = false;
    let mut empty_latency_ticks: u32 = 0;
    let mut package = String::new();
    let mut layer = String::new();
    let mut layers: Vec<String> = Vec::new();
    let mut next_layers = 0;
    let mut next_hw = 0;
    let mut next_temp = 0;
    let mut next_dumpsys_top = 0;
    let mut next_hz_fallback = 0;
    let mut stdout = std::io::stdout().lock();
    while alive.load(Ordering::Relaxed) {
        let started = Instant::now();
        let now = now_ms();
        let mut target = detect_top_package_fast().unwrap_or_default();
        if target.is_empty() && now >= next_dumpsys_top {
            if let Some(t) = query(&["activity","activities"]).ok().and_then(|s| top_package(&s)) {
                target = t;
            }
            next_dumpsys_top = now + 3000;
        }
        if !target.is_empty() && target != package {
            frames.reset();
            counter_frames.reset();
            layer.clear();
            layers.clear();
            next_layers = 0;
            empty_latency_ticks = 0;
            if !sf_list_broken {
                use_counter_mode = false;
            }
            package = target;
        }
        let mut frame_status = "warming_up";
        let mut display_hz: Option<f64> = None;
        if package.is_empty() || package == "com.android.systemui" {
            frame_status = "unsupported";
        } else if use_counter_mode {
            match query(&["SurfaceFlinger"]) {
                Ok(sf_dump) => {
                    if let Some(hz) = extract_vsync_period_hz(&sf_dump) {
                        display_hz = Some(hz);
                    }
                    let comp_layers = parse_composition_layers(&sf_dump);
                    let mut matching: Vec<(String, u64)> = comp_layers
                        .into_iter()
                        .filter_map(|(name, frame_opt)| {
                            let f = frame_opt?;
                            if belongs_to(&name, &package) { Some((name, f)) } else { None }
                        })
                        .collect();
                    matching.sort_by(|a, b| {
                        let a_sv = a.0.contains("SurfaceView");
                        let b_sv = b.0.contains("SurfaceView");
                        b_sv.cmp(&a_sv)
                    });
                    let sample_now = frame_now_ns();
                    let chosen = if !layer.is_empty() && layer.contains("SurfaceView") {
                        matching.iter().find(|(n, _)| n == &layer).cloned().or_else(|| matching.into_iter().next())
                    } else if let Some(sv) = matching.iter().find(|(n, _)| n.contains("SurfaceView")).cloned() {
                        Some(sv)
                    } else if !layer.is_empty() {
                        matching.iter().find(|(n, _)| n == &layer).cloned().or_else(|| matching.into_iter().next())
                    } else {
                        matching.into_iter().next()
                    };
                    if let Some((matched_name, frame_num)) = chosen {
                        layer = matched_name.clone();
                        counter_frames.ingest(&matched_name, frame_num, sample_now, display_hz.or(last_known_hz));
                        frame_status = "valid";
                    } else if let Some((hwc_fps, max_ms, _)) = parse_hwc_fps_ring_buffer(&sf_dump) {
                        layer = "HWC FPS ring buffer".to_string();
                        counter_frames.ingest_hwc_fps(hwc_fps, max_ms, sample_now);
                        frame_status = "valid";
                    } else if counter_frames.initialized() {
                        frame_status = "valid";
                    } else {
                        frame_status = "warming_up";
                    }
                }
                Err(status) => frame_status = status,
            }
        } else {
            if layer.is_empty() && (now >= next_layers || layers.is_empty()) {
                let list_raw = query(&["SurfaceFlinger","--list"]).unwrap_or_default();
                if list_raw.trim().is_empty() {
                    sf_list_broken = true;
                    use_counter_mode = true;
                } else {
                    layers = list_raw.lines()
                        .filter(|s| belongs_to(s,&package)).map(clean_layer_name).take(8).collect();
                    layers.sort_by(|a, b| {
                        let a_sv = a.contains("SurfaceView");
                        let b_sv = b.contains("SurfaceView");
                        b_sv.cmp(&a_sv)
                    });
                }
                next_layers = now + 4000;
            }
            if use_counter_mode {
                if let Ok(sf_dump) = query(&["SurfaceFlinger"]) {
                    if let Some(hz) = extract_vsync_period_hz(&sf_dump) {
                        display_hz = Some(hz);
                    }
                    let comp_layers = parse_composition_layers(&sf_dump);
                    let mut matching: Vec<(String, u64)> = comp_layers
                        .into_iter()
                        .filter_map(|(name, frame_opt)| {
                            let f = frame_opt?;
                            if belongs_to(&name, &package) { Some((name, f)) } else { None }
                        })
                        .collect();
                    matching.sort_by(|a, b| {
                        let a_sv = a.0.contains("SurfaceView");
                        let b_sv = b.0.contains("SurfaceView");
                        b_sv.cmp(&a_sv)
                    });
                    let sample_now = frame_now_ns();
                    if let Some((matched_name, frame_num)) = matching.into_iter().next() {
                        layer = matched_name.clone();
                        counter_frames.ingest(&matched_name, frame_num, sample_now, display_hz.or(last_known_hz));
                        frame_status = "valid";
                    } else if let Some((hwc_fps, max_ms, _)) = parse_hwc_fps_ring_buffer(&sf_dump) {
                        layer = "HWC FPS ring buffer".to_string();
                        counter_frames.ingest_hwc_fps(hwc_fps, max_ms, sample_now);
                        frame_status = "valid";
                    }
                }
            } else {
                let mut candidates = Vec::new();
                let mut any_latency_ok = false;
                let probe_layers: Vec<_> = if !layer.is_empty() {
                    vec![layer.clone()]
                } else { layers.iter().take(2).cloned().collect() };
                for name in &probe_layers {
                    match query(&["SurfaceFlinger","--latency",name]) {
                        Ok(raw) => {
                            any_latency_ok = true;
                            if let Some(hz) = refresh_rate(&raw) { display_hz = Some(hz); }
                            let ts = timestamps(&raw);
                            if let Some(last) = ts.last() {
                                let sample_now = frame_now_ns();
                                if *last <= sample_now && sample_now - last <= 1_500_000_000 { candidates.push((*last,name.clone(),ts)); }
                            }
                        },
                        Err(status) => frame_status = status,
                    }
                }
                if let Some((_,name,ts)) = unique_content_candidate(&candidates) {
                    empty_latency_ticks = 0;
                    if *name != layer { frames.reset(); layer = name.clone(); }
                    frames.ingest(ts,frame_now_ns());
                    frame_status = if frames.gap { "warming_up" } else { "valid" };
                } else if !layer.is_empty() {
                    // Layer is known and package is active, but producer is currently idle (e.g. static webpage, reading, paused menu)
                    frames.ingest(&[], frame_now_ns());
                    frame_status = "valid";
                } else {
                    if any_latency_ok && candidates.is_empty() {
                        empty_latency_ticks = empty_latency_ticks.saturating_add(1);
                        if empty_latency_ticks >= 2 {
                            use_counter_mode = true;
                        }
                    }
                    frames.reset(); layer.clear(); next_layers = 0;
                    if frame_status != "permission_denied" { frame_status = "unsupported"; }
                }
            }
        }
        // Continuous, Dynamic, Real-time Display Refresh Rate Detection
        // Fallback query is throttled to 2s so SurfaceFlinger isn't forked redundantly on every tick.
        if display_hz.is_none() && (last_known_hz.is_none() || now >= next_hz_fallback) {
            if let Ok(raw) = query(&["SurfaceFlinger", "--latency"]) {
                display_hz = refresh_rate(&raw);
            }
            next_hz_fallback = now + 2000;
        }
        if let Some(hz) = display_hz {
            last_known_hz = Some(hz);
        } else if let Some(cached_hz) = last_known_hz {
            display_hz = Some(cached_hz);
        }

        let stamp = now_ms();
        if stamp >= next_hw {
            hw.sample(stamp, stamp>=next_temp);
            next_hw = stamp+1000;
            if stamp>=next_temp { next_temp=stamp+2000; }
        }
        let source = if use_counter_mode {
            format!("SurfaceFlinger Composition counter: {layer}")
        } else {
            format!("SurfaceFlinger actualPresentTime: {layer}")
        };
        let mut metrics = hw.metrics.clone();
        let hz_metric = display_hz.map(|hz| Metric::measured((hz * 10.0).round() / 10.0, "Hz", "SurfaceFlinger refreshPeriod", stamp))
            .unwrap_or_else(|| Metric::missing("Hz", "SurfaceFlinger", stamp, "unsupported"));
        metrics.insert("display_hz".into(), hz_metric);
        let frame_stamp = frame_now_ns();
        let fresh = frame_status == "valid";
        let (display_fps, latest_ft, avg_ft, low_fps, history) = if use_counter_mode {
            let fps_val = if fresh { counter_frames.fps(frame_stamp, display_hz) } else { None };
            let active = fresh && counter_frames.active(frame_stamp);
            (
                fps_val,
                if active { counter_frames.latest() } else { None },
                if active { counter_frames.average() } else { None },
                if active { counter_frames.low() } else { None },
                if fresh { counter_frames.history() } else { Vec::new() },
            )
        } else {
            let fps_val = if fresh {
                if frames.active(frame_stamp) {
                    frames.fps(frame_stamp)
                } else if frames.initialized() && !frames.gap {
                    Some(0.0) // App is active but idle on screen
                } else {
                    None
                }
            } else {
                None
            };
            let active = fresh && frames.active(frame_stamp);
            (
                fps_val,
                if active { frames.latest() } else { None },
                if active { frames.average() } else { None },
                if active { frames.low() } else { None },
                if fresh { frames.history() } else { Vec::new() },
            )
        };
        for (key,value,unit) in [
            ("fps", display_fps, "FPS"),
            ("frame_time", latest_ft, "ms"),
            ("frame_average", avg_ft, "ms"),
            ("fps_low", low_fps, "FPS"),
        ] {
            let metric = if fresh {
                value.map(|v|Metric::measured(v,unit,&source,stamp)).unwrap_or_else(||Metric::missing(unit,&source,stamp,"warming_up"))
            } else { Metric::missing(unit,&source,stamp,frame_status) };
            metrics.insert(key.into(),metric);
        }
        let metrics_json = metrics.iter().map(|(k,v)|format!("{}:{}",quote(k),v.json())).collect::<Vec<_>>().join(",");
        let policies_json = hw.policies.iter().map(|(k,v)|format!("{{\"id\":{},\"clock\":{}}}",quote(k),v.json())).collect::<Vec<_>>().join(",");
        let history_json = history.iter().map(|v|format!("{v:.4}")).collect::<Vec<_>>().join(",");
        let charging = hw.charging.map(|v| v.to_string()).unwrap_or("null".into());
        let profile_str = detect_active_profile(&mut last_known_profile);
        let profile = quote(&profile_str);
        if writeln!(stdout,"{{\"version\":1,\"at_ms\":{stamp},\"package\":{},\"layer\":{},\"profile\":{profile},\"charging\":{charging},\"metrics\":{{{metrics_json}}},\"policies\":[{policies_json}],\"history\":[{history_json}],\"collection_ms\":{}}}",quote(&package),quote(&layer),started.elapsed().as_millis()).is_err() { break; }
        if stdout.flush().is_err() { break; }
        let remaining = Duration::from_millis(750).saturating_sub(started.elapsed());
        std::thread::sleep(remaining);
    }
}

#[cfg(test)]
mod tests {
    use super::is_valid_android_app_token;

    #[test]
    fn rejects_hal_binary_paths_and_allows_app_packages() {
        assert!(!is_valid_android_app_token("/vendor/bin/hw/android.hardware.audio.service.mediatek"));
        assert!(!is_valid_android_app_token("/system/bin/surfaceflinger"));
        assert!(is_valid_android_app_token("com.miHoYo.GenshinImpact"));
        assert!(is_valid_android_app_token("com.ss.android.ugc.trill:push"));
    }
}
