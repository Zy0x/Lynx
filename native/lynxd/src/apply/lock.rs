use std::fs;
use std::path::PathBuf;

pub struct ModeLockGuard {
    path: PathBuf,
}

impl Drop for ModeLockGuard {
    fn drop(&mut self) {
        if self.path.exists() {
            let _ = fs::remove_file(&self.path);
        }
    }
}

pub struct ModeLock;

impl ModeLock {
    /// Resolves the mode lockfile location. On Android, strictly uses volatile RAM tmpfs (/dev/lynx_mode.lock).
    pub fn lock_path() -> PathBuf {
        #[cfg(target_os = "android")]
        {
            if std::path::Path::new("/data/adb/lynx").exists() {
                return PathBuf::from("/data/adb/lynx/lynx_mode.lock");
            }
            if std::path::Path::new("/dev").exists() {
                return PathBuf::from("/dev/lynx_mode.lock");
            }
        }
        PathBuf::from("./lynx_mode.lock")
    }

    /// Acquires the profile transaction lock with brief contention retries (1 + 3 x 150ms).
    /// Returns a RAII guard that automatically removes the lockfile when dropped.
    pub fn acquire() -> Result<ModeLockGuard, String> {
        let path = Self::lock_path();
        Self::acquire_at_with_liveness(&path, Self::is_process_alive)
    }

    pub(crate) fn acquire_at_with_liveness<F>(
        path: &std::path::Path,
        is_alive: F,
    ) -> Result<ModeLockGuard, String>
    where
        F: Fn(u32) -> bool,
    {
        let my_pid = std::process::id();
        const MAX_ATTEMPTS: usize = 4;

        for attempt in 0..MAX_ATTEMPTS {
            if path.exists() {
                if let Ok(content) = fs::read_to_string(path) {
                    if let Ok(existing_pid) = content.trim().parse::<u32>() {
                        if is_alive(existing_pid) && existing_pid != my_pid {
                            if attempt + 1 < MAX_ATTEMPTS {
                                std::thread::sleep(std::time::Duration::from_millis(150));
                                continue;
                            }
                            return Err(format!(
                                "Profile transaction is currently locked by active process (PID: {}).",
                                existing_pid
                            ));
                        } else {
                            // Stale lock from crashed process
                            let _ = fs::remove_file(path);
                        }
                    }
                }
            }
            break;
        }

        if let Err(e) = fs::write(path, my_pid.to_string()) {
            return Err(format!(
                "Failed to acquire profile lock {}: {}",
                path.display(),
                e
            ));
        }

        Ok(ModeLockGuard {
            path: path.to_path_buf(),
        })
    }

    fn is_process_alive(pid: u32) -> bool {
        #[cfg(unix)]
        {
            std::path::Path::new(&format!("/proc/{}", pid)).exists()
        }
        #[cfg(windows)]
        {
            let _ = pid;
            false
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_mode_lock_acquire_and_drop() {
        let guard = ModeLock::acquire().expect("Failed to acquire mode lock");
        assert!(guard.path.exists());
        let path_clone = guard.path.clone();
        drop(guard);
        assert!(!path_clone.exists());
    }

    #[test]
    fn test_mode_lock_retry_succeeds_after_holder_releases() {
        let lock_path = std::env::temp_dir().join(format!("lynx_retry_test_{}.lock", std::process::id()));
        let _ = fs::remove_file(&lock_path);
        fs::write(&lock_path, "999999").expect("seed active lock");
        let path_for_thread = lock_path.clone();
        let releaser = std::thread::spawn(move || {
            std::thread::sleep(std::time::Duration::from_millis(180));
            let _ = fs::remove_file(&path_for_thread);
        });

        let guard = ModeLock::acquire_at_with_liveness(&lock_path, |_| true)
            .expect("Retry loop should acquire lock once active holder releases");
        assert!(guard.path.exists());
        drop(guard);
        let _ = releaser.join();
        assert!(!lock_path.exists());
    }
}
