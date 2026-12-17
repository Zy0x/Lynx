use std::collections::VecDeque;

/// Extract the refresh rate (Hz) from the first line of SurfaceFlinger latency dump.
pub fn refresh_rate(raw: &str) -> Option<f64> {
    let first = raw.lines().next()?.trim();
    let period_ns = first.parse::<f64>().ok().filter(|v| *v > 0.0)?;
    let hz = 1_000_000_000.0 / period_ns;
    if (20.0..=360.0).contains(&hz) {
        Some(hz)
    } else {
        None
    }
}

/// Clean Android 14/15 SurfaceFlinger layer format:
/// "RequestedLayerState{8ceb8ea com.noir.lynx/com.noir.lynx.ui.MainActivity#2152 parentId=2143}"
/// into: "8ceb8ea com.noir.lynx/com.noir.lynx.ui.MainActivity#2152"
pub fn clean_layer_name(raw: &str) -> String {
    let mut s = raw.trim();
    if let Some(stripped) = s.strip_prefix("RequestedLayerState{") {
        s = stripped;
    } else if let Some(stripped) = s.strip_prefix("Layer{") {
        s = stripped;
    }
    for marker in [" parentId=", " relativeParentId=", " z=", " !handle"] {
        if let Some(idx) = s.find(marker) {
            s = &s[..idx];
        }
    }
    s = s.trim_end_matches('}').trim();
    s.to_string()
}

/// Parse actual-present timestamps (column two), excluding unresolved fences.
pub fn timestamps(raw: &str) -> Vec<u64> {
    let mut values: Vec<u64> = raw.lines().filter_map(|line| {
        let cols: Vec<_> = line.split_whitespace().collect();
        if cols.len() != 3 { return None; }
        cols[1].parse::<u64>().ok().filter(|v| *v > 0 && *v < i64::MAX as u64)
    }).collect();
    values.sort_unstable();
    values.dedup();
    values
}

/// Extract display refresh rate (Hz) from full `dumpsys SurfaceFlinger` output when `--latency` is empty.
pub fn extract_vsync_period_hz(sf_dump: &str) -> Option<f64> {
    for line in sf_dump.lines() {
        let trimmed = line.trim();
        if let Some(pos) = trimmed.find("VSYNC period:") {
            let after = trimmed[pos + 13..].trim();
            if let Some(ns_str) = after.split_whitespace().next() {
                if let Ok(period_ns) = ns_str.parse::<f64>() {
                    if period_ns > 0.0 {
                        let hz = 1_000_000_000.0 / period_ns;
                        if (20.0..=360.0).contains(&hz) {
                            return Some(hz);
                        }
                    }
                }
            }
        }
        if let Some(pos) = trimmed.find("refresh-rate") {
            if let Some(colon) = trimmed[pos..].find(':') {
                let after = trimmed[pos + colon + 1..].trim();
                if let Some(hz_str) = after.split_whitespace().next() {
                    if let Ok(hz) = hz_str.parse::<f64>() {
                        if (20.0..=360.0).contains(&hz) {
                            return Some(hz);
                        }
                    }
                }
            }
        }
    }
    None
}

/// Parse Android 13-16 `Composition list` layers and their monotonic `frame=<N>` buffer counters.
pub fn parse_composition_layers(sf_dump: &str) -> Vec<(String, Option<u64>)> {
    let mut results = Vec::new();
    let mut in_comp_list = false;
    let mut current_layer: Option<(String, Option<u64>)> = None;

    for line in sf_dump.lines() {
        let trimmed = line.trim();
        if trimmed == "Composition list" {
            in_comp_list = true;
            continue;
        }
        if !in_comp_list {
            continue;
        }
        if trimmed == "Input list" || trimmed.starts_with("Displays (") || trimmed.starts_with("Display ") {
            if let Some(cur) = current_layer.take() {
                results.push(cur);
            }
            break;
        }
        if let Some(rest) = trimmed.strip_prefix("Layer [") {
            if let Some(cur) = current_layer.take() {
                results.push(cur);
            }
            if let Some(bracket_end) = rest.find("] ") {
                let layer_name = rest[bracket_end + 2..].trim().to_string();
                if !layer_name.is_empty() {
                    current_layer = Some((layer_name, None));
                }
            }
        } else if let Some((_, ref mut frame_opt)) = current_layer {
            if frame_opt.is_none() {
                if let Some(fpos) = trimmed.find("frame=") {
                    let after = &trimmed[fpos + 6..];
                    let digits: String = after.chars().take_while(|c| c.is_ascii_digit()).collect();
                    if let Ok(num) = digits.parse::<u64>() {
                        *frame_opt = Some(num);
                    }
                }
            }
        }
    }
    if let Some(cur) = current_layer {
        results.push(cur);
    }
    results
}

/// Parse MediaTek/HWC `FPS ring buffer:` entries, returning `(fps, max_ms, min_ms)` for the newest timestamp.
pub fn parse_hwc_fps_ring_buffer(sf_dump: &str) -> Option<(f64, f64, f64)> {
    let mut in_ring = false;
    let mut entries: Vec<(u64, f64, f64, f64)> = Vec::new();
    for line in sf_dump.lines() {
        let trimmed = line.trim();
        if trimmed.starts_with("FPS ring buffer:") {
            in_ring = true;
            continue;
        }
        if !in_ring {
            continue;
        }
        if !trimmed.starts_with('(') {
            break;
        }
        let mut tokens = trimmed.split_whitespace();
        let _slot = tokens.next();
        let ts_str = match tokens.next() {
            Some(s) => s,
            None => continue,
        };
        let ts_parts: Vec<_> = ts_str.split(':').collect();
        if ts_parts.len() != 3 {
            continue;
        }
        let sec_parts: Vec<_> = ts_parts[2].split('.').collect();
        if sec_parts.len() != 2 {
            continue;
        }
        let h = ts_parts[0].parse::<u64>().ok()?;
        let m = ts_parts[1].parse::<u64>().ok()?;
        let s = sec_parts[0].parse::<u64>().ok()?;
        let ms = sec_parts[1].parse::<u64>().unwrap_or(0);
        let tod_ms = ((h * 3600 + m * 60 + s) * 1000) + ms;

        let mut fps_val = None;
        let mut max_val = 0.0f64;
        let mut min_val = 0.0f64;
        for tok in tokens {
            if let Some(v) = tok.strip_prefix("fps=") {
                fps_val = v.parse::<f64>().ok();
            } else if let Some(v) = tok.strip_prefix("max=") {
                max_val = v.parse::<f64>().unwrap_or(0.0);
            } else if let Some(v) = tok.strip_prefix("min=") {
                min_val = v.parse::<f64>().unwrap_or(0.0);
            }
        }
        if let Some(fps) = fps_val.filter(|v| v.is_finite() && *v >= 0.0 && *v <= 360.0) {
            entries.push((tod_ms, fps, max_val, min_val));
        }
    }
    if entries.is_empty() {
        return None;
    }
    let has_late_night = entries.iter().any(|e| e.0 >= 23 * 3600 * 1000);
    let has_early_morning = entries.iter().any(|e| e.0 < 3600 * 1000);
    let midnight_wrap = has_late_night && has_early_morning;
    let best = entries.into_iter().max_by_key(|e| {
        if midnight_wrap && e.0 < 3600 * 1000 {
            e.0 + 24 * 3600 * 1000
        } else {
            e.0
        }
    })?;
    Some((best.1, best.2, best.3))
}

#[derive(Default)]
pub struct CounterFrames {
    last_frame: Option<u64>,
    last_ns: u64,
    last_active_ns: u64,
    samples: VecDeque<(u64, u64)>,
    intervals: VecDeque<f64>,
    latest_ms: Option<f64>,
    pub layer_name: String,
}

impl CounterFrames {
    pub fn reset(&mut self) {
        *self = Self::default();
    }

    pub fn initialized(&self) -> bool {
        self.samples.len() >= 2
    }

    pub fn ingest(&mut self, layer: &str, frame: u64, now_ns: u64, max_hz: Option<f64>) {
        if self.layer_name != layer {
            self.reset();
            self.layer_name = layer.to_string();
        }
        if let Some(prev_f) = self.last_frame {
            if frame < prev_f {
                self.reset();
                self.layer_name = layer.to_string();
            } else if now_ns > self.last_ns {
                let dt_ns = now_ns - self.last_ns;
                let df = frame - prev_f;
                if dt_ns >= 150_000_000 {
                    if df > 0 {
                        let raw_fps = (df as f64 * 1_000_000_000.0) / dt_ns as f64;
                        let cap = max_hz.unwrap_or(240.0) * 1.15;
                        let clamped_fps = raw_fps.min(cap);
                        let ft_ms = 1000.0 / clamped_fps.max(0.1);
                        self.latest_ms = Some(ft_ms);
                        self.intervals.push_back(ft_ms);
                        while self.intervals.len() > 60 {
                            self.intervals.pop_front();
                        }
                        self.last_active_ns = now_ns;
                    } else if now_ns.saturating_sub(self.last_active_ns) > 1_500_000_000 {
                        self.latest_ms = None;
                    }
                }
            }
        }
        self.last_frame = Some(frame);
        self.last_ns = now_ns;
        self.samples.push_back((now_ns, frame));
        while self.samples.len() > 2 && now_ns.saturating_sub(self.samples.front().map_or(now_ns, |s| s.0)) > 1_600_000_000 {
            self.samples.pop_front();
        }
    }

    pub fn ingest_hwc_fps(&mut self, fps: f64, max_ms: f64, now_ns: u64) {
        self.layer_name = "HWC FPS ring buffer".to_string();
        if fps >= 1.0 {
            let ft_ms = 1000.0 / fps;
            self.latest_ms = Some(ft_ms);
            let sample_ft = if max_ms > ft_ms && max_ms < 500.0 { max_ms } else { ft_ms };
            self.intervals.push_back(sample_ft);
            while self.intervals.len() > 60 {
                self.intervals.pop_front();
            }
            self.last_active_ns = now_ns;
        } else if now_ns.saturating_sub(self.last_active_ns) > 1_500_000_000 {
            self.latest_ms = None;
        }
        self.samples.push_back((now_ns, (fps * 100.0).round() as u64));
        while self.samples.len() > 2 && now_ns.saturating_sub(self.samples.front().map_or(now_ns, |s| s.0)) > 1_600_000_000 {
            self.samples.pop_front();
        }
        self.last_ns = now_ns;
    }

    pub fn active(&self, now_ns: u64) -> bool {
        self.last_active_ns > 0 && now_ns.saturating_sub(self.last_active_ns) <= 1_500_000_000
    }

    pub fn fps(&self, now_ns: u64, max_hz: Option<f64>) -> Option<f64> {
        if self.layer_name == "HWC FPS ring buffer" {
            return if self.active(now_ns) {
                self.latest_ms.map(|ft| (1000.0 / ft).min(max_hz.unwrap_or(240.0)))
            } else if self.initialized() {
                Some(0.0)
            } else {
                None
            };
        }
        let first = self.samples.front()?;
        let last = self.samples.back()?;
        if self.samples.len() < 2 || last.0 <= first.0 || now_ns.saturating_sub(last.0) > 2_000_000_000 {
            return None;
        }
        let dt_ns = last.0 - first.0;
        if dt_ns < 400_000_000 {
            return None;
        }
        let df = last.1.saturating_sub(first.1);
        let raw_fps = (df as f64 * 1_000_000_000.0) / dt_ns as f64;
        Some(raw_fps.min(max_hz.unwrap_or(240.0)))
    }

    pub fn latest(&self) -> Option<f64> {
        self.latest_ms
    }

    pub fn average(&self) -> Option<f64> {
        if self.intervals.is_empty() {
            None
        } else {
            Some(self.intervals.iter().sum::<f64>() / self.intervals.len() as f64)
        }
    }

    pub fn low(&self) -> Option<f64> {
        if self.intervals.len() < 8 {
            return None;
        }
        let mut sorted: Vec<f64> = self.intervals.iter().copied().collect();
        sorted.sort_by(|a, b| b.total_cmp(a));
        let n = (sorted.len() as f64 * 0.05).ceil().max(1.0) as usize;
        let avg_worst = sorted[..n].iter().sum::<f64>() / n as f64;
        if avg_worst > 0.0 { Some(1000.0 / avg_worst) } else { None }
    }

    pub fn history(&self) -> Vec<f64> {
        self.intervals.iter().rev().take(30).copied().collect::<Vec<_>>().into_iter().rev().collect()
    }
}

/// A producing SurfaceView outranks its activity container; multiple content producers are ambiguous.
pub fn unique_content_candidate(candidates: &[(u64, String, Vec<u64>)]) -> Option<&(u64, String, Vec<u64>)> {
    let has_surface = candidates.iter().any(|c| c.1.contains("SurfaceView"));
    let mut selected = candidates.iter().filter(|c| !has_surface || c.1.contains("SurfaceView"));
    let first = selected.next()?;
    if selected.next().is_some() { None } else { Some(first) }
}

#[derive(Default)]
pub struct Frames {
    last: u64,
    epoch: u64,
    points: VecDeque<u64>,
    intervals: VecDeque<f64>,
    pub gap: bool,
}

impl Frames {
    pub fn reset(&mut self) { *self = Self::default(); }
    pub fn initialized(&self) -> bool { self.epoch > 0 }

    pub fn ingest(&mut self, times: &[u64], now_ns: u64) {
        self.gap = false;
        if times.is_empty() { return; }
        // No overlap means the producer wrapped its ring while we were away.
        if self.last > 0 && times[0] > self.last {
            self.reset();
            self.gap = true;
        }
        for &time in times {
            if time <= self.last || time > now_ns { continue; }
            if self.epoch == 0 { self.epoch = time; }
            if self.last > 0 {
                self.intervals.push_back((time - self.last) as f64 / 1_000_000.0);
                while self.intervals.len() > 6000 { self.intervals.pop_front(); }
            }
            self.points.push_back(time);
            self.last = time;
        }
        while self.points.front().map_or(false, |v| now_ns.saturating_sub(*v) >= 1_000_000_000) {
            self.points.pop_front();
        }
    }

    pub fn active(&self, now_ns: u64) -> bool {
        self.last > 0 && now_ns.saturating_sub(self.last) <= 1_500_000_000
    }
    pub fn fps(&self, now_ns: u64) -> Option<f64> {
        if !self.active(now_ns) || self.gap || now_ns.saturating_sub(self.epoch) < 1_000_000_000 { return None; }
        Some(self.points.len() as f64)
    }
    pub fn latest(&self) -> Option<f64> { self.intervals.back().copied() }
    pub fn average(&self) -> Option<f64> {
        if self.intervals.is_empty() { None } else { Some(self.intervals.iter().sum::<f64>() / self.intervals.len() as f64) }
    }
    pub fn low(&self) -> Option<f64> {
        if self.intervals.len() < 100 || self.gap { return None; }
        let mut sorted: Vec<_> = self.intervals.iter().copied().collect();
        sorted.sort_by(|a,b| b.total_cmp(a));
        let n = (sorted.len() as f64 * 0.01).ceil() as usize;
        Some(1000.0 / (sorted[..n].iter().sum::<f64>() / n as f64))
    }
    pub fn history(&self) -> Vec<f64> {
        let vals: Vec<_> = self.intervals.iter().rev().take(240).copied().collect::<Vec<_>>().into_iter().rev().collect();
        vals.chunks(4).map(|c| c.iter().sum::<f64>() / c.len() as f64).collect()
    }
}

pub fn top_package(raw: &str) -> Option<String> {
    let line = raw.lines().find(|s| s.contains("topResumedActivity"))
        .or_else(|| raw.lines().find(|s| s.contains("mResumedActivity")))?;
    line.split_whitespace().find_map(|s| {
        let pkg = s.split('/').next()?;
        if s.contains('/') && pkg.contains('.') && pkg.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '.') {
            Some(pkg.to_owned())
        } else { None }
    })
}

pub fn belongs_to(layer: &str, pkg: &str) -> bool {
    if [
        "Snapshot", "Starting ", "ScreenDecor", "LynxFloatingHud", "Toast",
        "InputSink", "Background for", "Bounds for", "ActivityRecord{"
    ].iter().any(|s| layer.contains(s)) { return false; }
    layer.match_indices(pkg).any(|(i, _)| {
        let end = i + pkg.len();
        let boundary = |c: char| !c.is_ascii_alphanumeric() && c != '_' && c != '.';
        (i == 0 || layer[..i].chars().last().map_or(false, boundary)) &&
            (end == layer.len() || layer[end..].chars().next().map_or(false, boundary))
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn ambiguous_producing_layers_never_guess_the_newest() {
        let activity = (100, "com.game/.Main".into(), vec![100]);
        let surface = (101, "SurfaceView[com.game/.Main]#1".into(), vec![101]);
        let other = (102, "SurfaceView[com.game/.Main]#2".into(), vec![102]);
        assert!(unique_content_candidate(&[]).is_none());
        assert_eq!(unique_content_candidate(&[activity, surface.clone()]).unwrap().1, surface.1);
        assert!(unique_content_candidate(&[surface, other]).is_none());
    }
    #[test]
    fn parses_only_actual_unique_resolved_frames() {
        assert_eq!(timestamps("8333333\n1 22 8\n2 22 9\n0 0 0\n1 9223372036854775807 3\n"), vec![22]);
    }
    #[test]
    fn parses_refresh_rate_from_latency_header() {
        assert!((refresh_rate("16666666\n0 0 0").unwrap() - 60.0).abs() < 0.1);
        assert!((refresh_rate("11111111\n0 0 0").unwrap() - 90.0).abs() < 0.1);
        assert!((refresh_rate("8333333\n0 0 0").unwrap() - 120.0).abs() < 0.1);
        assert_eq!(refresh_rate("0\n0 0 0"), None);
    }
    #[test]
    fn cleans_android_14_15_layer_names() {
        assert_eq!(
            clean_layer_name("RequestedLayerState{8ceb8ea com.noir.lynx/com.noir.lynx.ui.MainActivity#2152 parentId=2143}"),
            "8ceb8ea com.noir.lynx/com.noir.lynx.ui.MainActivity#2152"
        );
        assert_eq!(
            clean_layer_name("RequestedLayerState{com.android.chrome/com.google.android.apps.chrome.Main#2251 parentId=2202}"),
            "com.android.chrome/com.google.android.apps.chrome.Main#2251"
        );
        assert_eq!(
            clean_layer_name("com.android.chrome/com.google.android.apps.chrome.Main#0"),
            "com.android.chrome/com.google.android.apps.chrome.Main#0"
        );
    }
    #[test]
    fn fixed_cadences_and_deduplication() {
        for hz in [30,60,90,120] {
            let mut frames = Frames::default();
            let times: Vec<_> = (1..=hz*2).map(|i| 1_000_000_000 + i as u64 * 1_000_000_000 / hz as u64).collect();
            let now = *times.last().unwrap();
            frames.ingest(&times, now);
            let fps = frames.fps(now).unwrap();
            assert!((fps - hz as f64).abs() <= 1.0);
            frames.ingest(&times, now);
            assert_eq!(fps, frames.fps(now).unwrap());
            assert!((frames.latest().unwrap() - 1000.0 / hz as f64).abs() < 0.001);
        }
    }
    #[test]
    fn gaps_and_stale_data_are_unavailable() {
        let mut f = Frames::default();
        f.ingest(&[1_000_000_000, 1_010_000_000], 1_010_000_000);
        f.ingest(&[2_000_000_000, 2_010_000_000], 2_010_000_000);
        assert!(f.gap);
        assert_eq!(f.fps(2_010_000_000), None);
        assert!(!f.active(4_000_000_000));
    }
    #[test]
    fn low_requires_one_hundred_real_intervals() {
        let mut f = Frames::default();
        let times: Vec<_> = (1..=100).map(|i| i * 16_666_667).collect();
        f.ingest(&times, *times.last().unwrap());
        assert_eq!(f.low(), None);
        let next = 101 * 16_666_667;
        f.ingest(&[times[99], next], next);
        assert!((f.low().unwrap() - 60.0).abs() < 0.001);
    }
    #[test]
    fn low_uses_slowest_one_percent_not_fps_percentiles() {
        let mut f = Frames::default();
        let mut t = 1_000_000_000;
        let mut times = vec![t];
        for i in 0..100 { t += if i == 99 { 100_000_000 } else { 10_000_000 }; times.push(t); }
        f.ingest(&times, t);
        assert_eq!(f.low(), Some(10.0));
    }
    #[test]
    fn foreground_and_layer_identity_are_exact() {
        assert_eq!(top_package("topResumedActivity=ActivityRecord{abc u0 com.game.test/.Main t3}"), Some("com.game.test".into()));
        assert!(belongs_to("SurfaceView[com.game.test/.Main](BLAST)#9", "com.game.test"));
        assert!(!belongs_to("SurfaceView[com.game.testing/.Main]", "com.game.test"));
        assert!(!belongs_to("Snapshot com.game.test", "com.game.test"));
    }

    #[test]
    fn parses_android15_composition_list_and_vsync_period() {
        let dump = "\
         present offset: 0 ns\t VSYNC period: 16666667 ns\n\
Composition list\n\
LayerStack=0\n\
  Layer [364] Background for SurfaceView[com.miHoYo.GenshinImpact/com.miHoYo.GetMobileInfo.MainActivity]#364\n\
    visible reason= color{< 0, 0, 0, 1 >}\n\
  Layer [363] SurfaceView[com.miHoYo.GenshinImpact/com.miHoYo.GetMobileInfo.MainActivity](BLAST)#363\n\
    visible reason= buffer=65000035057670 frame=810615 color{< 0, 0, 0, 1 >}\n\
Input list\n";
        assert!((extract_vsync_period_hz(dump).unwrap() - 60.0).abs() < 0.1);
        let layers = parse_composition_layers(dump);
        assert_eq!(layers.len(), 2);
        assert_eq!(layers[1].0, "SurfaceView[com.miHoYo.GenshinImpact/com.miHoYo.GetMobileInfo.MainActivity](BLAST)#363");
        assert_eq!(layers[1].1, Some(810615));
    }

    #[test]
    fn parses_hwc_fps_ring_buffer_newest_slot() {
        let dump = "\
     FPS ring buffer:\n\
     (0) 04:06:31.852 fps=60.28 dur=1011.87       max=17.70         min=14.75\n\
     (1) 04:06:32.868 fps=58.07 dur=1015.97       max=49.92         min=8.87\n\
     (2) 04:06:33.899 fps=36.86 dur=1031.00       max=83.37         min=15.13\n\
[HRT DRM] [(0) mode:0]\n";
        let (fps, max_ms, min_ms) = parse_hwc_fps_ring_buffer(dump).unwrap();
        assert!((fps - 36.86).abs() < 0.01);
        assert!((max_ms - 83.37).abs() < 0.01);
        assert!((min_ms - 15.13).abs() < 0.01);
    }

    #[test]
    fn counter_frames_computes_accurate_fps() {
        let mut cf = CounterFrames::default();
        cf.ingest("SurfaceView#363", 1000, 1_000_000_000, Some(60.0));
        cf.ingest("SurfaceView#363", 1045, 1_750_000_000, Some(60.0));
        let fps = cf.fps(1_750_000_000, Some(60.0)).unwrap();
        assert!((fps - 60.0).abs() < 0.1);
        assert!(cf.active(1_750_000_000));
    }
}
