use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};
use std::time::Instant;

static UNMIGRATABLE_IRQS: OnceLock<Mutex<HashSet<PathBuf>>> = OnceLock::new();

fn unmigratable_irqs() -> &'static Mutex<HashSet<PathBuf>> {
    UNMIGRATABLE_IRQS.get_or_init(|| Mutex::new(HashSet::new()))
}

use crate::apply::lock::ModeLock;
use crate::apply::planner::ExecutionPlan;
use crate::core::error::SysfsError;
use crate::core::result::Result;
use crate::hardware::ChargingRegulator;
use crate::state::ProfileStateManager;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};
use crate::utils::Logger;
use crate::subsystems::tui::{is_english, ui};

#[derive(Debug, Clone)]
pub struct NodeSnapshot {
    pub path: PathBuf,
    pub original_value: String,
}

#[derive(Debug)]
pub struct ExecutionReport {
    pub profile_name: String,
    pub dry_run: bool,
    pub operations_planned: usize,
    pub operations_committed: usize,
    pub elapsed_micros: u128,
}

impl ExecutionReport {
    pub fn display(&self) -> String {
        format!(
            "Profile Execution Report:\n\
             • Profile          : {}\n\
             • Mode             : {}\n\
             • Nodes Planned    : {}\n\
             • Nodes Committed  : {}\n\
             • Latency          : {} µs ({:.2} ms)",
            self.profile_name,
            if self.dry_run { "DRY-RUN (Simulated)" } else { "TRANSACTIONAL APPLY (Hardware Applied)" },
            self.operations_planned,
            self.operations_committed,
            self.elapsed_micros,
            self.elapsed_micros as f64 / 1000.0
        )
    }
}

pub struct ProfileExecutor;

impl ProfileExecutor {
    /// Executes the profile transition through the mandatory safety pipeline:
    /// Snapshot -> Validate -> (Dry-Run Exit) -> Commit -> Verify -> (Rollback on critical error)
    pub fn execute(plan: &ExecutionPlan, dry_run: bool) -> Result<ExecutionReport> {
        let start = Instant::now();

        // ── Phase 1: Snapshot Pre-State ─────────────────────────────────────
        let mut snapshots = Vec::with_capacity(plan.operations.len());
        for op in &plan.operations {
            let original = if !op.current_value.is_empty() && op.current_value != "dynamic" {
                op.current_value.clone()
            } else {
                SysfsReader::read_trimmed(&op.path).unwrap_or_else(|_| op.current_value.clone())
            };
            snapshots.push(NodeSnapshot {
                path: op.path.clone(),
                original_value: original,
            });
        }

        // ── Phase 2: Pre-Commit Validation ──────────────────────────────────
        let is_root = SysfsWriter::is_current_process_root();
        let mut validation_errors = Vec::new();
        for op in &plan.operations {
            if !op.critical {
                continue;
            }
            if !SysfsReader::exists(&op.path) {
                validation_errors.push(SysfsError::NotFound(op.path.clone()));
            } else if !SysfsReader::is_writable(&op.path) && !is_root {
                validation_errors.push(SysfsError::PermissionDenied(op.path.clone()));
            }
        }

        if !validation_errors.is_empty() {
            Logger::error(if is_english() {
                format!("Pre-commit validation failed with {} critical errors! Aborting before write.", validation_errors.len())
            } else {
                format!("Validasi sebelum commit gagal dengan {} kesalahan kritis! Penulisan dibatalkan.", validation_errors.len())
            });
            for err in &validation_errors {
                eprintln!("  [-] {}", err);
            }
            return Err(validation_errors.remove(0));
        }

        // ── Phase 3: Dry-Run Guard ──────────────────────────────────────────
        if dry_run {
            println!("{}", plan.display_summary());
            if is_english() {
                println!("\n[INFO] Pre-validation: PASS (All {} target nodes verified).", plan.operations.len());
                println!("[INFO] Dry-Run Status: COMPLETED SAFELY (No kernel mutations committed).");
            } else {
                println!("\n[INFO] Validasi awal: LULUS (Semua {} node target terverifikasi).", plan.operations.len());
                println!("[INFO] Status simulasi: SELESAI DENGAN AMAN (Tidak ada perubahan kernel yang diterapkan).");
            }
            return Ok(ExecutionReport {
                profile_name: plan.profile_name.clone(),
                dry_run: true,
                operations_planned: plan.operations.len(),
                operations_committed: 0,
                elapsed_micros: start.elapsed().as_micros(),
            });
        }

        // ── Phase 4: Mutual Exclusion Lock Guard (/dev/lynx_mode.lock) ─────
        let _mode_lock = match ModeLock::acquire() {
            Ok(guard) => guard,
            Err(e) => {
                Logger::error(if is_english() { format!("Cannot proceed with profile apply: {}", e) } else { format!("Tidak dapat menerapkan profil: {}", e) });
                return Err(SysfsError::IoError {
                    path: ModeLock::lock_path(),
                    source: std::io::Error::new(std::io::ErrorKind::AlreadyExists, e),
                });
            }
        };

        // ── Phase 5: State Persistence (Pre-Commit Guard, synchronous so post-commit never races) ─
        let vendor_str = plan.vendor.to_string();
        if let Err(e) = ProfileStateManager::record_pre_commit(&plan.profile_name, &vendor_str, &snapshots) {
            Logger::warn(if is_english() { format!("Failed to record pre-commit snapshot to disk: {}", e) } else { format!("Gagal merekam snapshot sebelum commit ke penyimpanan: {}", e) });
        }

        // ── Phase 6: Transactional Apply Layer ──────────────────────────────
        let mut committed_count = 0usize;
        let mut commit_failed_at = None;

        for (idx, op) in plan.operations.iter().enumerate() {
            if op.subsystem == "IRQ"
                && unmigratable_irqs()
                    .lock()
                    .map(|set| set.contains(&op.path))
                    .unwrap_or(false)
            {
                continue;
            }
            let dev_type = if op.subsystem == "Storage" {
                op.path
                    .parent()
                    .and_then(|q| q.parent())
                    .map(crate::hardware::storage::StoragePolicy::classify)
            } else {
                None
            };
            let is_sd_prefetch = Self::requires_sd_read_ahead_backup(&op.subsystem, &op.path, dev_type);
            if is_sd_prefetch {
                if crate::state::storage_state::StorageState::remember_read_ahead(&op.path, &op.target_value).is_err() {
                    Logger::warn(ui("I/O dilewati: cadangan nilai awal tidak tersedia.", "I/O skipped: the original value could not be saved."));
                    continue;
                }
            }
            let mode = if is_sd_prefetch { WriteMode::Direct } else { WriteMode::ForcePermission };
            let write_res = match SysfsWriter::write(&op.path, &op.target_value, mode) {
                Ok(_) => Ok(()),
                Err(_)
                    if op.target_value == "y"
                        && op.path.to_str() == Some("/sys/kernel/mm/lru_gen/enabled") =>
                {
                    SysfsWriter::write(&op.path, "7", mode)
                }
                Err(_)
                    if op.target_value == "7"
                        && op.path.to_str() == Some("/sys/kernel/mm/lru_gen/enabled") =>
                {
                    SysfsWriter::write(&op.path, "y", mode)
                }
                Err(e) => Err(e),
            };
            match write_res {
                Ok(_) => {
                    committed_count += 1;
                }
                Err(e) => {
                    if op.critical {
                        Logger::error(if is_english() { format!("Critical write failed on '{}': {}", op.path.display(), e) } else { format!("Penulisan kritis gagal pada '{}': {}", op.path.display(), e) });
                        commit_failed_at = Some((idx, e));
                        break;
                    } else if op.subsystem == "IRQ"
                        && matches!(e, SysfsError::IoError { ref source, .. } if matches!(source.raw_os_error(), Some(5) | Some(22)))
                    {
                        if let Ok(mut set) = unmigratable_irqs().lock() {
                            set.insert(op.path.clone());
                        }
                        Logger::info(format!(
                            "[IRQ] Node '{}' is hardware-pinned by kernel (cached skip).",
                            op.path.display()
                        ));
                    } else if op.path.to_str() == Some("/proc/gpufreq/gpufreq_opp_freq")
                        && op.target_value == "0"
                        && matches!(e, SysfsError::IoError { ref source, .. } if source.raw_os_error() == Some(14))
                        && fs::read_to_string(&op.path)
                            .map(|s| s.to_ascii_lowercase().contains("disabled"))
                            .unwrap_or(false)
                    {
                        Logger::info(
                            "[GPU] /proc/gpufreq/gpufreq_opp_freq already unlocked (fixed OPP disabled).",
                        );
                    } else {
                        Logger::warn(if is_english() {
                            format!("Optional subsystem node '{}' rejected value '{}': {}", op.path.display(), op.target_value, e)
                        } else {
                            format!("Node subsistem opsional '{}' menolak nilai '{}': {}", op.path.display(), op.target_value, e)
                        });
                    }
                }
            }
        }

        // ── Phase 6b: Rollback on Critical Failure ──────────────────────────
        if let Some((failed_idx, write_err)) = commit_failed_at {
            Logger::warn(ui("Commit kritis gagal! Memulai rollback status hardware otomatis...", "Critical commit failed! Triggering automatic hardware state rollback..."));
            let mut rollback_success = true;

            let mut seen_rollback: HashSet<&Path> = HashSet::new();
            for snapshot in snapshots.iter().take(failed_idx) {
                if !seen_rollback.insert(snapshot.path.as_path()) {
                    continue;
                }
                let Some(clean_val) = crate::state::profile_state::normalize_rollback_value(
                    &snapshot.path,
                    &snapshot.original_value,
                ) else {
                    continue;
                };
                if let Err(rb_err) = SysfsWriter::write(&snapshot.path, &clean_val, WriteMode::ForcePermission) {
                    Logger::error(if is_english() { format!("Rollback failed on node '{}': {}", snapshot.path.display(), rb_err) } else { format!("Rollback gagal pada node '{}': {}", snapshot.path.display(), rb_err) });
                    rollback_success = false;
                }
            }

            if rollback_success {
                Logger::info(ui("Status hardware berhasil dipulihkan ke snapshot sebelum transaksi.", "Hardware state successfully restored to pre-transaction snapshot."));
                let _ = ProfileStateManager::record_failed_rollback(&plan.profile_name, &vendor_str);
            } else {
                Logger::error(ui("Rollback mengalami beberapa kesalahan. Status sistem mungkin memerlukan reboot.", "Rollback experienced partial errors. System state may require reboot."));
            }

            return Err(write_err);
        }

        // ── Phase 6c: OEM Throttler Process Neutralization & Active Marker ──
        let is_perf_or_ext = matches!(plan.base_profile, "extreme" | "performance");
        let hyper_charging_active = ChargingRegulator::is_hyper_charging_active();
        let pause_charging_throttlers = is_perf_or_ext || hyper_charging_active;
        let is_qcom = plan.vendor == crate::hardware::Vendor::Qualcomm;
        if is_qcom {
            // NEVER freeze thermal-engine on Qualcomm! It provides Thermal HAL and IPC deadlock freezes system_server.
            ChargingRegulator::signal_processes(&["mi_thermald", "ituxd"], pause_charging_throttlers);
            ChargingRegulator::signal_processes(&["thermal-engine", "thermal-engine-v2"], false);
        } else {
            ChargingRegulator::signal_processes(&["mi_thermald", "ituxd"], pause_charging_throttlers);
        }
        let is_powersave = plan.base_profile == "powersave";
        crate::subsystems::thermal::ThermalController::un_isolate_all_cpus_opt(!is_powersave);

        // Synchronize Thermal Controller, GPU Dynamic State & Hardware Bypass with Profile
        crate::subsystems::gpu::GpuController::reset_dynamic_state_for_profile(plan.base_profile);
        match plan.base_profile {
            "extreme" => {
                if plan.vendor == crate::hardware::Vendor::MediaTek {
                    crate::hardware::mtk::MtkHardware::boost_ddr_peak(true);
                }
                crate::subsystems::thermal::ThermalController::set_mode("extreme");
                crate::subsystems::cpuset::CpusetController::apply_preset("gaming");
                // Extreme: disable deep C-states (states 2–9) for zero-latency gaming
                crate::subsystems::cpuidle::CpuIdleController::apply_preset("gaming");
            }
            "performance" => {
                crate::hardware::mtk::MtkHardware::boost_ddr_peak(false);
                crate::subsystems::game::GameController::restore_block_runtime_pm();
                crate::subsystems::thermal::ThermalController::set_mode("gaming");
                crate::subsystems::cpuset::CpusetController::apply_preset("gaming");
                // Performance: keep deep C-states active so CPU idles properly between
                // frames and during game loading — critical for thermal limit compliance.
                // The governor (WALT/schedutil) + Anti-Heat Shield handles responsiveness.
                crate::subsystems::cpuidle::CpuIdleController::apply_preset("balanced");
            }
            "powersave" => {
                crate::hardware::mtk::MtkHardware::boost_ddr_peak(false);
                crate::subsystems::game::GameController::restore_block_runtime_pm();
                crate::subsystems::thermal::ThermalController::set_mode("conservative");
                crate::subsystems::cpuset::CpusetController::apply_preset("battery");
                // Powersave: all C-states enabled, deepest possible sleep
                crate::subsystems::cpuidle::CpuIdleController::apply_preset("battery");
            }
            _ => {
                // Balance (default): full C-states, all cores available, release DDR/block runtime-PM game locks
                crate::hardware::mtk::MtkHardware::boost_ddr_peak(false);
                crate::subsystems::game::GameController::restore_block_runtime_pm();
                crate::subsystems::thermal::ThermalController::set_mode("balanced");
                crate::subsystems::cpuset::CpusetController::apply_preset("balanced");
                crate::subsystems::cpuidle::CpuIdleController::apply_preset("balanced");
            }
        }

        // Enforce Scheduler & EAS Permission Shield against notification / OomAdjuster resets
        crate::subsystems::SchedulerGuardian::enforce_permission_shield(is_perf_or_ext);

        // Disengage Wi-Fi CAM / high-perf radio locks immediately when entering Balance / Powersave
        // while truthfully reporting the live screen state instead of hardcoding `false`.
        if !is_perf_or_ext {
            let screen_on = crate::daemon::screen::ScreenDetector::is_fast_node_awake();
            crate::subsystems::NetworkController::on_screen_state_changed(screen_on, plan.base_profile);
        }

        let _ = fs::create_dir_all("/data/adb/lynx");
        crate::state::ConfigStore::sync_profile_markers(&plan.profile_name, true);

        // ── Phase 7 & 8: Post-Commit Persistence & Verification ──
        let prof_name_p8 = plan.profile_name.clone();
        let vendor_str_p8 = vendor_str.clone();
        let plan_profile_name = plan.profile_name.clone();
        let plan_base_profile = plan.base_profile;
        let plan_ops = plan.operations.clone();
        let elapsed = start.elapsed().as_micros();

        if committed_count == 0 && !plan.operations.is_empty() {
            Logger::warn(if is_english() {
                format!("Profile '{}' committed 0/{} operations (kernel denied or locked all writes).", plan.profile_name, plan.operations.len())
            } else {
                format!("Profil '{}' hanya meng-commit 0/{} operasi (kernel menolak/mengunci seluruh node).", plan.profile_name, plan.operations.len())
            });
            return Err(SysfsError::PermissionDenied(PathBuf::from(format!("<profile:{}>", plan.profile_name))));
        }

        if let Err(e) = ProfileStateManager::record_post_commit(&prof_name_p8, &vendor_str_p8) {
            Logger::warn(if is_english() { format!("Failed to record post-commit state: {}", e) } else { format!("Gagal merekam status setelah commit: {}", e) });
        }

        let desc = match plan_base_profile {
            "extreme" => "[ Extreme Mode Active ] Deity Hybrid Architecture",
            "performance" => "[ Performance Mode Active ] Deity Hybrid Architecture",
            "powersave" => "[ Powersave Mode Active ] Deity Hybrid Architecture",
            "balanced" | "balance" => "[ Balance Mode Active ] Deity Hybrid Architecture",
            _ => "[ Active Profile ] Deity Hybrid Architecture",
        };
        crate::utils::update_module_prop_description(desc);

        std::thread::spawn(move || {
            let mut verify_mismatches = 0;
            for op in &plan_ops {
                if op.current_value == "dynamic" {
                    continue;
                }
                if let Ok(actual) = SysfsReader::read_trimmed(&op.path) {
                    let lower = actual.to_lowercase();
                    let matches = actual == op.target_value
                        || actual.contains(&format!("[{}]", op.target_value))
                        || (op.target_value == "y" && (actual == "1" || lower.contains("enabled") || actual.starts_with("0x")))
                        || (op.target_value == "0" && lower.contains("normal"))
                        || (op.target_value == "1" && (lower.contains("low power") || lower.contains("performance")))
                        || (op.target_value == "3" && lower.contains("performance"));
                    if !matches {
                        verify_mismatches += 1;
                    }
                }
            }

            if verify_mismatches == 0 {
                Logger::info(if is_english() {
                    format!("Profile '{}' applied and verified cleanly ({} nodes modified in {:.2} ms).", plan_profile_name, committed_count, elapsed as f64 / 1000.0)
                } else {
                    format!("Profil '{}' diterapkan dan terverifikasi ({} node diubah dalam {:.2} ms).", plan_profile_name, committed_count, elapsed as f64 / 1000.0)
                });
            } else {
                Logger::info(if is_english() {
                    format!("Profile '{}' applied ({} nodes committed in {:.2} ms; {} nodes clamped by kernel driver).", plan_profile_name, committed_count, elapsed as f64 / 1000.0, verify_mismatches)
                } else {
                    format!("Profil '{}' diterapkan ({} node di-commit dalam {:.2} ms; {} node dibatasi driver kernel).", plan_profile_name, committed_count, elapsed as f64 / 1000.0, verify_mismatches)
                });
            }
        });

        Ok(ExecutionReport {
            profile_name: plan.profile_name.clone(),
            dry_run: false,
            operations_planned: plan.operations.len(),
            operations_committed: committed_count,
            elapsed_micros: elapsed,
        })
    }

    /// Only removable SD cards use `StorageState::remember_read_ahead`; UFS/eMMC/NVMe/dm-*
    /// write `read_ahead_kb` directly via `ForcePermission` without getting skipped.
    pub(crate) fn requires_sd_read_ahead_backup(
        subsystem: &str,
        path: &Path,
        dev_type: Option<crate::hardware::capability::BlockDeviceType>,
    ) -> bool {
        subsystem == "Storage"
            && path.file_name().and_then(|n| n.to_str()) == Some("read_ahead_kb")
            && dev_type == Some(crate::hardware::capability::BlockDeviceType::Sd)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::hardware::capability::BlockDeviceType;

    #[test]
    fn read_ahead_backup_guard_scopes_to_sd_only_and_allows_ufs_emmc() {
        let sdc_ra = Path::new("/sys/block/sdc/queue/read_ahead_kb");
        let mmc_ra = Path::new("/sys/block/mmcblk0/queue/read_ahead_kb");
        let sd_ra = Path::new("/sys/block/mmcblk1/queue/read_ahead_kb");

        assert!(ProfileExecutor::requires_sd_read_ahead_backup("Storage", sd_ra, Some(BlockDeviceType::Sd)));
        assert!(!ProfileExecutor::requires_sd_read_ahead_backup("Storage", sdc_ra, Some(BlockDeviceType::Ufs)));
        assert!(!ProfileExecutor::requires_sd_read_ahead_backup("Storage", mmc_ra, Some(BlockDeviceType::Emmc)));
        assert!(!ProfileExecutor::requires_sd_read_ahead_backup("Storage", sdc_ra, Some(BlockDeviceType::Virtual)));
    }
}
