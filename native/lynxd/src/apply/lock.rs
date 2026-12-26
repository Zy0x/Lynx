use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::PathBuf;

pub struct ModeLockGuard {
    path: PathBuf,
    owner_pid: u32,
}

impl Drop for ModeLockGuard {
    fn drop(&mut self) {
        // Only remove lockfile if we still own it (prevents deleting another process's lock)
        if let Ok(content) = fs::read_to_string(&self.path) {
            if content.trim().parse::<u32>().ok() == Some(self.owner_pid) {
                let _ = fs::remove_file(&self.path);
            }
        }
    }
}

pub struct ModeLock;

impl ModeLock {
    /// Resolves the mode lockfile location. On Android, strictly uses volatile RAM tmpfs (/dev/lynx_mode.lock).
    pub fn lock_path() -> PathBuf {
        #[cfg(target_os = "android")]
        {
            if std::path::Path::new("/dev").exists() {
                return PathBuf::from("/dev/lynx_mode.lock");
            }
        }
        PathBuf::from("./lynx_mode.lock")
    }

    /// Acquires the profile transaction lock atomically via O_CREAT|O_EXCL (`create_new(true)`).
    /// Returns a RAII guard that removes the lockfile only if still owned by this PID.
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
        const MAX_ATTEMPTS: usize = 6;

        for attempt in 0..MAX_ATTEMPTS {
            match OpenOptions::new().write(true).create_new(true).open(path) {
                Ok(mut f) => {
                    let _ = f.write_all(my_pid.to_string().as_bytes());
                    let _ = f.flush();
                    #[cfg(unix)]
                    {
                        use std::os::unix::fs::PermissionsExt;
                        let _ = fs::set_permissions(path, fs::Permissions::from_mode(0o600));
                    }
                    return Ok(ModeLockGuard {
                        path: path.to_path_buf(),
                        owner_pid: my_pid,
                    });
                }
                Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => {
                    if let Ok(content) = fs::read_to_string(path) {
                        if let Ok(existing_pid) = content.trim().parse::<u32>() {
                            if is_alive(existing_pid) && existing_pid != my_pid {
                                if attempt + 1 < MAX_ATTEMPTS {
                                    std::thread::sleep(std::time::Duration::from_millis(120));
                                    continue;
                                }
                                return Err(format!(
                                    "Profile transaction is currently locked by active process (PID: {}).",
                                    existing_pid
                                ));
                            } else {
                                // Stale lock from crashed process
                                let _ = fs::remove_file(path);
                                continue;
                            }
                        }
                    }
                    // Empty/mid-write lockfile: retry briefly before considering stale
                    if attempt + 1 < MAX_ATTEMPTS {
                        std::thread::sleep(std::time::Duration::from_millis(120));
                        continue;
                    }
                    let _ = fs::remove_file(path);
                }
                Err(e) => {
                    return Err(format!(
                        "Failed to acquire profile lock {}: {}",
                        path.display(),
                        e
                    ));
                }
            }
        }

        Err(format!("Failed to acquire profile lock {}: contention timeout", path.display()))
    }

    fn is_process_alive(pid: u32) -> bool {
        #[cfg(unix)]
        {
            std::path::Path::new(&format!("/proc/{}", pid)).exists()
        }
        #[cfg(not(unix))]
        {
            pid > 0
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_mode_lock_acquire_and_drop() {
        let tmp = std::env::temp_dir().join(format!("lynx_test_lock_{}", std::process::id()));
        let _ = fs::remove_file(&tmp);
        {
            let guard = ModeLock::acquire_at_with_liveness(&tmp, |p| p == std::process::id()).unwrap();
            assert!(tmp.exists());
            let content = fs::read_to_string(&tmp).unwrap();
            assert_eq!(content.trim(), std::process::id().to_string());
            drop(guard);
        }
        assert!(!tmp.exists());
    }

    #[test]
    fn test_mode_lock_recovers_stale_pid() {
        let tmp = std::env::temp_dir().join(format!("lynx_test_stale_{}", std::process::id()));
        fs::write(&tmp, "999999").unwrap();
        let guard = ModeLock::acquire_at_with_liveness(&tmp, |_| false).unwrap();
        assert_eq!(fs::read_to_string(&tmp).unwrap().trim(), std::process::id().to_string());
        drop(guard);
        assert!(!tmp.exists());
    }
}
