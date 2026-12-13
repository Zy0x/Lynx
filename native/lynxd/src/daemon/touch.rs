use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::Arc;
use std::time::Duration;

static LAST_TOUCH_MS: AtomicU64 = AtomicU64::new(0);
static LAST_MOTION_MS: AtomicU64 = AtomicU64::new(0);
static TOUCH_ACTIVE: AtomicBool = AtomicBool::new(false);
static IS_FINGER_DOWN: AtomicBool = AtomicBool::new(false);
static SCREEN_SUSPENDED: AtomicBool = AtomicBool::new(false);
static WAKE_HINT: AtomicBool = AtomicBool::new(false);
static LAST_CALLBACK_MS: AtomicU64 = AtomicU64::new(0);
const TOUCH_CALLBACK_DEBOUNCE_MS: u64 = 60;
const INPUT_EVENT_SIZE: usize = 24;
const INPUT_BATCH_EVENTS: usize = 64;

// Ring buffer of last 16 touch event timestamps (in ms) for rapid gesture / velocity detection
const TOUCH_HISTORY_LEN: usize = 16;
static TOUCH_HISTORY: [AtomicU64; TOUCH_HISTORY_LEN] = [
    AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0),
    AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0),
    AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0),
    AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0), AtomicU64::new(0),
];
static TOUCH_HISTORY_HEAD: AtomicUsize = AtomicUsize::new(0);
static TOUCH_TOTAL_EVENTS: AtomicU64 = AtomicU64::new(0);

pub struct TouchDetector {
    running: Arc<AtomicBool>,
}

impl TouchDetector {
    /// Discovers all physical touchscreen and digitizer input event devices in `/dev/input/`
    /// across Qualcomm, MediaTek, Samsung Exynos, Google Tensor, and generic Android platforms.
    /// Returns a list of valid device paths (supporting foldables, dual-displays, stylus digitizers).
    pub fn find_touchscreen_devices() -> Vec<PathBuf> {
        let mut devices = Vec::new();

        // 25+ Touchscreen Driver Identifiers across major OEMs & vendors
        const TOUCH_KEYWORDS: &[&str] = &[
            "touch", "tpd", "ts", "touchscreen", "fts", "goodix", "synaptics",
            "focaltech", "ilitek", "novatek", "sec_touch", "atmel", "cyttsp",
            "elan", "himax", "melfas", "msg2xxx", "zinitix", "chipone",
            "parade", "wacom", "stmicro", "gt9xx", "ft5x", "hx83100",
            "nt36xxx", "gslx680", "ft6336", "mxt",
        ];

        // Priority 1: Check driver / device name in /sys/class/input/event*/device/name
        if let Ok(entries) = fs::read_dir("/sys/class/input") {
            for entry in entries.flatten() {
                let file_name = entry.file_name();
                let file_name_str = file_name.to_string_lossy();
                if !file_name_str.starts_with("event") {
                    continue;
                }

                let name_path = entry.path().join("device/name");
                if let Ok(dev_name) = fs::read_to_string(&name_path) {
                    let name_lower = dev_name.trim().to_lowercase();
                    if TOUCH_KEYWORDS.iter().any(|&kw| name_lower.contains(kw)) {
                        let dev_node = PathBuf::from("/dev/input").join(&file_name);
                        if dev_node.exists() && !devices.contains(&dev_node) {
                            devices.push(dev_node);
                        }
                    }
                }
            }
        }

        // Priority 2 (Fallback ONLY if Priority 1 found nothing): check EV_ABS input devices while
        // strictly excluding accelerometers, hall/proximity sensors, fingerprint, side keys, and audio jacks.
        if devices.is_empty() {
            const NON_TOUCH_BLACKLIST: &[&str] = &[
                "sensor", "accel", "gyro", "mag", "prox", "light", "hall",
                "fingerprint", "fp_", "uinput", "gpio", "headset", "jack",
                "pwrkey", "qpnp_pon", "vibrator",
            ];
            if let Ok(entries) = fs::read_dir("/sys/class/input") {
                for entry in entries.flatten() {
                    let file_name = entry.file_name();
                    let file_name_str = file_name.to_string_lossy();
                    if !file_name_str.starts_with("event") {
                        continue;
                    }
                    let dev_name = fs::read_to_string(entry.path().join("device/name"))
                        .unwrap_or_default()
                        .trim()
                        .to_lowercase();
                    if NON_TOUCH_BLACKLIST.iter().any(|&kw| dev_name.contains(kw)) {
                        continue;
                    }

                    let abs_path = entry.path().join("device/capabilities/abs");
                    if let Ok(abs_str) = fs::read_to_string(&abs_path) {
                        let trimmed = abs_str.trim();
                        if !trimmed.is_empty() && trimmed != "0" {
                            let dev_node = PathBuf::from("/dev/input").join(&file_name);
                            if dev_node.exists() && !devices.contains(&dev_node) {
                                devices.push(dev_node);
                            }
                        }
                    }
                }
            }
        }

        devices.sort();
        devices
    }

    /// Spawns zero-CPU blocking touch listener threads for all discovered touchscreen devices.
    pub fn start() -> Option<Self> {
        let dev_paths = Self::find_touchscreen_devices();
        if dev_paths.is_empty() {
            return None;
        }

        let running = Arc::new(AtomicBool::new(true));

        for (idx, path) in dev_paths.into_iter().enumerate() {
            let running_clone = running.clone();
            let path_clone = path.clone();

            let _ = std::thread::Builder::new()
                .name(format!("lynx-touch-{}", idx))
                .spawn(move || {
                    let mut buf = [0u8; INPUT_EVENT_SIZE * INPUT_BATCH_EVENTS]; // Batched Linux 64-bit input_event frames
                    while running_clone.load(Ordering::Relaxed) {
                        match fs::File::open(&path_clone) {
                            Ok(mut file) => {
                                use std::io::Read;
                                while running_clone.load(Ordering::Relaxed) {
                                    match file.read(&mut buf) {
                                        Ok(0) => {
                                            let backoff_ms = if SCREEN_SUSPENDED.load(Ordering::Relaxed) { 3000 } else { 750 };
                                            std::thread::sleep(Duration::from_millis(backoff_ms));
                                            break;
                                        }
                                        Ok(bytes_read) => {
                                            let frames = Self::count_valid_event_frames(bytes_read);
                                            if frames == 0 {
                                                continue;
                                            }
                                            let mut batch_now_ms: Option<u64> = None;
                                            let mut batch_has_active_touch = false;
                                            for ev in buf[..frames * INPUT_EVENT_SIZE].chunks_exact(INPUT_EVENT_SIZE) {
                                                // On 64-bit Linux / aarch64:
                                                // struct input_event {
                                                //   struct timeval time; // 16 bytes (8s + 8us)
                                                //   __u16 type;          // 2 bytes (offset 16)
                                                //   __u16 code;          // 2 bytes (offset 18)
                                                //   __s32 value;         // 4 bytes (offset 20)
                                                // }
                                                let ev_type = u16::from_ne_bytes([ev[16], ev[17]]);
                                                if ev_type != 1 && ev_type != 3 {
                                                    continue;
                                                }
                                                let touch_allowed = if !SCREEN_SUSPENDED.load(Ordering::Relaxed) {
                                                    true
                                                } else if crate::daemon::screen::ScreenDetector::is_fast_node_awake() {
                                                    SCREEN_SUSPENDED.store(false, Ordering::Relaxed);
                                                    WAKE_HINT.store(true, Ordering::Release);
                                                    true
                                                } else {
                                                    false
                                                };
                                                if !touch_allowed {
                                                    continue;
                                                }

                                                let ev_code = u16::from_ne_bytes([ev[18], ev[19]]);
                                                let ev_value = i32::from_ne_bytes([ev[20], ev[21], ev[22], ev[23]]);
                                                let now_ms = *batch_now_ms.get_or_insert_with(|| {
                                                    std::time::SystemTime::now()
                                                        .duration_since(std::time::UNIX_EPOCH)
                                                        .unwrap_or_default()
                                                        .as_millis() as u64
                                                });

                                                if ev_type == 1 && ev_code == 330 {
                                                    // BTN_TOUCH: finger down / up
                                                    IS_FINGER_DOWN.store(ev_value > 0, Ordering::Relaxed);
                                                    if ev_value > 0 {
                                                        LAST_MOTION_MS.store(now_ms, Ordering::Relaxed);
                                                    }
                                                } else if ev_type == 3 {
                                                    // EV_ABS: MT Protocol B finger release emits ABS_MT_TRACKING_ID (57) == -1
                                                    if ev_code == 57 {
                                                        IS_FINGER_DOWN.store(ev_value >= 0, Ordering::Relaxed);
                                                    }
                                                    if !(ev_code == 57 && ev_value < 0) {
                                                        LAST_MOTION_MS.store(now_ms, Ordering::Relaxed);
                                                    }
                                                }

                                                let is_touch_release = (ev_type == 1 && ev_code == 330 && ev_value <= 0)
                                                    || (ev_type == 3 && ev_code == 57 && ev_value < 0);
                                                if !is_touch_release {
                                                    batch_has_active_touch = true;
                                                    TOUCH_TOTAL_EVENTS.fetch_add(1, Ordering::Relaxed);
                                                }
                                            }

                                            if batch_has_active_touch {
                                                let now_ms = batch_now_ms.unwrap_or_else(|| {
                                                    std::time::SystemTime::now()
                                                        .duration_since(std::time::UNIX_EPOCH)
                                                        .unwrap_or_default()
                                                        .as_millis() as u64
                                                });
                                                LAST_TOUCH_MS.store(now_ms, Ordering::Relaxed);
                                                TOUCH_ACTIVE.store(true, Ordering::Relaxed);

                                                // Record once per read batch in circular history buffer
                                                let head = TOUCH_HISTORY_HEAD.fetch_add(1, Ordering::Relaxed) % TOUCH_HISTORY_LEN;
                                                TOUCH_HISTORY[head].store(now_ms, Ordering::Relaxed);

                                                // Debounced once-per-batch non-blocking hardware touch boost notification (>= 60ms)
                                                let last_cb = LAST_CALLBACK_MS.load(Ordering::Relaxed);
                                                if now_ms.saturating_sub(last_cb) >= TOUCH_CALLBACK_DEBOUNCE_MS {
                                                    LAST_CALLBACK_MS.store(now_ms, Ordering::Relaxed);
                                                    crate::subsystems::ClusterController::on_hardware_touch();
                                                    crate::subsystems::GpuController::on_hardware_touch();
                                                    crate::subsystems::DisplayController::on_hardware_touch();
                                                }
                                            }
                                        }
                                        Err(ref e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
                                        Err(_) => {
                                            // Input device suspended / display off: back off deeply to preserve C-states
                                            let backoff_ms = if SCREEN_SUSPENDED.load(Ordering::Relaxed) { 3000 } else { 750 };
                                            std::thread::sleep(Duration::from_millis(backoff_ms));
                                            break;
                                        }
                                    }
                                }
                            }
                            Err(_) => {
                                let backoff_ms = if SCREEN_SUSPENDED.load(Ordering::Relaxed) { 3000 } else { 1500 };
                                std::thread::sleep(Duration::from_millis(backoff_ms));
                            }
                        }
                    }
                });
        }

        Some(Self { running })
    }

    /// Checks if a hardware touch event was registered within the last `window_ms` milliseconds.
    pub fn is_touch_recent(window_ms: u64) -> bool {
        let last = LAST_TOUCH_MS.load(Ordering::Relaxed);
        if last == 0 {
            return false;
        }
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;
        now.saturating_sub(last) <= window_ms
    }

    /// Checks if active touch motion / swipe / drag was registered within `window_ms`.
    pub fn is_touch_moving(window_ms: u64) -> bool {
        let last = LAST_MOTION_MS.load(Ordering::Relaxed);
        if last == 0 {
            return false;
        }
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;
        now.saturating_sub(last) <= window_ms
    }

    /// Checks if a finger is currently held down on the physical panel.
    pub fn is_finger_down() -> bool {
        IS_FINGER_DOWN.load(Ordering::Relaxed)
    }

    /// Detects rapid gesture / fling / multi-finger swipe by checking if at least `min_events`
    /// occurred within `window_ms` (e.g. 3 events within 150ms).
    pub fn is_rapid_touch(window_ms: u64, min_events: usize) -> bool {
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;

        let mut count = 0;
        for slot in &TOUCH_HISTORY {
            let t = slot.load(Ordering::Relaxed);
            if t > 0 && now.saturating_sub(t) <= window_ms {
                count += 1;
                if count >= min_events {
                    return true;
                }
            }
        }
        false
    }

    pub fn last_touch_ms() -> u64 {
        LAST_TOUCH_MS.load(Ordering::Relaxed)
    }

    pub fn total_events() -> u64 {
        TOUCH_TOTAL_EVENTS.load(Ordering::Relaxed)
    }

    pub fn take_wake_hint() -> bool {
        WAKE_HINT.swap(false, Ordering::AcqRel)
    }

    pub fn set_screen_suspended(suspended: bool) {
        SCREEN_SUSPENDED.store(suspended, Ordering::Relaxed);
        if suspended {
            IS_FINGER_DOWN.store(false, Ordering::Relaxed);
            TOUCH_ACTIVE.store(false, Ordering::Relaxed);
            WAKE_HINT.store(false, Ordering::Relaxed);
        }
    }

    pub fn stop(&self) {
        self.running.store(false, Ordering::Relaxed);
    }

    pub(crate) fn count_valid_event_frames(bytes_read: usize) -> usize {
        bytes_read / INPUT_EVENT_SIZE
    }
}

#[cfg(test)]
mod tests {
    use super::TouchDetector;

    #[test]
    fn batch_event_frame_counter_handles_partial_and_multiple_frames() {
        assert_eq!(TouchDetector::count_valid_event_frames(0), 0);
        assert_eq!(TouchDetector::count_valid_event_frames(23), 0);
        assert_eq!(TouchDetector::count_valid_event_frames(24), 1);
        assert_eq!(TouchDetector::count_valid_event_frames(1536), 64);
        assert_eq!(TouchDetector::count_valid_event_frames(1559), 64);
    }
}
