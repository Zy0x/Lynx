use std::path::Path;

use super::capability::{BlockDeviceType, HardwareCapability};
use super::storage::StoragePolicy;

/// Hardware resource tier differentiating Low-End RAM (<= 4.5 GB) and
/// Half-Duplex eMMC storage from high-RAM UFS/NVMe platforms.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DeviceTier {
    pub total_ram_mb: u64,
    pub is_low_end_ram: bool,
    pub is_mid_ram: bool,
    pub is_emmc_primary: bool,
    pub is_ufs_primary: bool,
    pub has_mountx_sd: bool,
    pub has_mglru: bool,
    pub has_extra_free_node: bool,
    pub has_zram: bool,
}

/// Unified VM & filesystem checkpoint targets for a given profile and device tier.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct VmProfileTargets {
    pub swappiness: u32,
    pub vfs_cache_pressure: u32,
    pub dirty_background_ratio: u32,
    pub dirty_ratio: u32,
    pub dirty_writeback_cs: u32,
    pub dirty_expire_cs: u32,
    pub min_free_kbytes: u32,
    pub watermark_scale_factor: u32,
    pub extra_free_kbytes: u32,
    pub f2fs_cp_interval_secs: u32,
    pub allow_drop_caches_full: bool,
}

/// Universal memcg v1 multitasking policy scoped strictly to 6GB & 8GB RAM tiers
/// so 6–8 background apps stay warm in ZRAM without evicting critical UI or foreground apps.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct MemcgMultitaskPolicy {
    pub system_swappiness: u32,
    pub apps_fg_swappiness: u32,
    pub apps_bg_swappiness: u32,
    pub apps_bg_soft_limit_bytes: u64,
}

impl DeviceTier {
    pub const LOW_END_RAM_MAX_MB: u64 = 4500;
    pub const MID_RAM_MAX_MB: u64 = 6500;

    /// Pure hardware tier classification (unit-testable without live sysfs).
    pub fn classify(
        total_ram_mb: u64,
        primary_storage: Option<BlockDeviceType>,
        has_emmc_only_fallback: bool,
        has_mountx_sd: bool,
    ) -> Self {
        Self::classify_with_vm_caps(
            total_ram_mb,
            primary_storage,
            has_emmc_only_fallback,
            has_mountx_sd,
            false,
            true,
        )
    }

    /// Extended pure classification including kernel VM capabilities (MGLRU & `extra_free_kbytes`).
    pub fn classify_with_vm_caps(
        total_ram_mb: u64,
        primary_storage: Option<BlockDeviceType>,
        has_emmc_only_fallback: bool,
        has_mountx_sd: bool,
        has_mglru: bool,
        has_extra_free_node: bool,
    ) -> Self {
        let is_low_end_ram = total_ram_mb > 0 && total_ram_mb <= Self::LOW_END_RAM_MAX_MB;
        let is_mid_ram =
            total_ram_mb > Self::LOW_END_RAM_MAX_MB && total_ram_mb <= Self::MID_RAM_MAX_MB;
        let is_emmc_primary = match primary_storage {
            Some(BlockDeviceType::Emmc) => true,
            Some(_) => false,
            None => has_emmc_only_fallback,
        };
        let is_ufs_primary = matches!(
            primary_storage,
            Some(BlockDeviceType::Ufs | BlockDeviceType::Nvme)
        );
        Self {
            total_ram_mb,
            is_low_end_ram,
            is_mid_ram,
            is_emmc_primary,
            is_ufs_primary,
            has_mountx_sd,
            has_mglru,
            has_extra_free_node,
            has_zram: true,
        }
    }

    /// Overrides detected ZRAM presence for pure capability-matrix unit testing.
    pub fn with_zram(mut self, has_zram: bool) -> Self {
        self.has_zram = has_zram;
        self
    }

    /// Detects device tier from already-probed hardware capabilities.
    pub fn detect(cap: &HardwareCapability) -> Self {
        let primary_type = StoragePolicy::primary_storage(&cap.storage).map(|(_, t)| t);
        let has_emmc = cap
            .storage
            .devices
            .iter()
            .any(|d| d.device_type == BlockDeviceType::Emmc);
        let has_ufs = cap
            .storage
            .devices
            .iter()
            .any(|d| d.device_type == BlockDeviceType::Ufs);
        let has_mountx_sd = Path::new("/dev/lynx_mountx_active").exists()
            || crate::subsystems::IoController::probe_mountx_sd_active();
        Self::classify_with_vm_caps(
            cap.memory.total_ram_mb,
            primary_type,
            has_emmc && !has_ufs,
            has_mountx_sd,
            cap.memory.mglru_supported,
            Path::new("/proc/sys/vm/extra_free_kbytes").exists(),
        )
        .with_zram(cap.memory.zram_available)
    }

    /// Detects device tier directly from live memory & storage capabilities.
    pub fn detect_live() -> Self {
        let mem = HardwareCapability::resolve_memory();
        let storage = HardwareCapability::resolve_storage();
        let primary_type = StoragePolicy::primary_storage(&storage).map(|(_, t)| t);
        let has_emmc = storage
            .devices
            .iter()
            .any(|d| d.device_type == BlockDeviceType::Emmc);
        let has_ufs = storage
            .devices
            .iter()
            .any(|d| d.device_type == BlockDeviceType::Ufs);
        let has_mountx_sd = Path::new("/dev/lynx_mountx_active").exists()
            || crate::subsystems::IoController::probe_mountx_sd_active();
        Self::classify_with_vm_caps(
            mem.total_ram_mb,
            primary_type,
            has_emmc && !has_ufs,
            has_mountx_sd,
            mem.mglru_supported,
            Path::new("/proc/sys/vm/extra_free_kbytes").exists(),
        )
        .with_zram(mem.zram_available)
    }

    /// Aligns a KB reserve to 4 MiB blocks within `[min_kb, max_kb]`.
    fn align_kb(raw_kb: u64, min_kb: u64, max_kb: u64) -> u32 {
        (((raw_kb + 2048) / 4096) * 4096).clamp(min_kb, max_kb) as u32
    }

    /// Derives monotonic `vm.min_free_kbytes` (~0.32% of RAM, 4 MiB-aligned in 16..=32 MiB).
    pub fn compute_min_free_kbytes(total_ram_mb: u64) -> u32 {
        if total_ram_mb == 0 {
            return 16384;
        }
        let raw_kb = (total_ram_mb.saturating_mul(32)) / 10;
        Self::align_kb(raw_kb, 16384, 32768)
    }

    /// Storage-aware `vm.min_free_kbytes` that avoids pinning excessive lowmem reserves on
    /// ultra-low-RAM eMMC devices (`<= 2.5GB`: 8 MiB, `<= 3.5GB`: 12 MiB) so cached apps fit cleanly.
    pub fn compute_min_free_kbytes_for_storage(total_ram_mb: u64, is_emmc: bool) -> u32 {
        if is_emmc && total_ram_mb > 0 && total_ram_mb <= 2500 {
            8192
        } else if is_emmc && total_ram_mb > 0 && total_ram_mb <= 3500 {
            12288
        } else {
            Self::compute_min_free_kbytes(total_ram_mb)
        }
    }

    /// Returns `(dirty_background_bytes, dirty_bytes)` caps for half-duplex eMMC primary storage
    /// so dirty writeback never bursts to hundreds of megabytes on 12GB/eMMC devices and stalls reads.
    pub fn dirty_bytes_caps(&self, profile: &str) -> Option<(u64, u64)> {
        if !self.is_emmc_primary {
            return None;
        }
        let is_2g = self.total_ram_mb > 0 && self.total_ram_mb <= 2500;
        if is_2g {
            Some((8 * 1024 * 1024, 20 * 1024 * 1024))
        } else if matches!(profile, "powersave" | "battery") {
            Some((8 * 1024 * 1024, 16 * 1024 * 1024))
        } else {
            Some((12 * 1024 * 1024, 24 * 1024 * 1024))
        }
    }

    /// Computes dynamic `(watermark_scale_factor, extra_free_kbytes)` headroom from physical RAM,
    /// storage duplex behavior, and MGLRU availability so large-RAM devices avoid `allocstall` freezes
    /// without pushing `WMARK_HIGH` into kswapd over-reclaim or squeezing <=4.5 GB ZRAM devices.
    fn compute_reclaim_headroom(&self, profile: &str, min_free_kb: u32) -> (u32, u32) {
        let ram_mb = if self.total_ram_mb > 0 { self.total_ram_mb } else { 4096 };
        let mfk = min_free_kb as u64;

        if self.is_low_end_ram {
            let extra_free = match profile {
                "extreme" | "performance" | "gaming" | "game" => {
                    if self.has_mountx_sd || self.is_emmc_primary { 8192 } else { 12288 }
                }
                "powersave" | "battery" => 8192,
                _ => 12288,
            };
            let wsf = match profile {
                "extreme" => if self.has_mountx_sd { 25 } else { 30 },
                "performance" | "gaming" | "game" => if self.has_mountx_sd || self.is_emmc_primary { 25 } else { 30 },
                _ => 30,
            };
            return (wsf, extra_free);
        }

        // MountX MicroSD active gaming long-session protection:
        // - MGLRU kernels (4.14 / 4.19 with lru_gen): empirically verified sweet spot wsf=95 + efk=32768
        //   wakes kswapd in time while keeping WMARK_HIGH below steady-state gaming MemFree (180-290MB),
        //   whereas wsf=135/efk=49152 pushed WMARK_HIGH (~355MB) into perpetual reclaim<->refault loops.
        // - Classic LRU kernels without MGLRU: wsf=75 + efk=24576 + swappiness=45 +
        //   vfs_cache_pressure=10 keeps hot MicroSD AssetBundles page-cache resident while preventing
        //   4-8s ZRAM bounce & refault spikes, relying on extfrag_threshold=350 + post-ZRAM compaction for order-4+.
        if self.has_mountx_sd && matches!(profile, "extreme" | "performance" | "gaming" | "game") {
            return if self.has_mglru { (95, 32768) } else { (75, 24576) };
        }

        // Secondary microSD presence on full-duplex UFS/NVMe systems must not halve /data VM buffers.
        let is_halved_io = self.is_emmc_primary;
        let is_high_ram = ram_mb > Self::MID_RAM_MAX_MB;
        let extra_free = match profile {
            "extreme" | "performance" | "gaming" | "game" => {
                if is_halved_io {
                    Self::align_kb((mfk * 2) / 3, 12288, 16384)
                } else if is_high_ram && self.has_zram {
                    Self::align_kb(mfk, 16384, 24576)
                } else {
                    Self::align_kb(mfk / 2, 12288, 16384)
                }
            }
            "powersave" | "battery" => {
                if is_high_ram && self.has_zram {
                    16384
                } else {
                    Self::align_kb(mfk / 2, 8192, 12288)
                }
            }
            _ => {
                if is_high_ram && self.has_zram && !is_halved_io {
                    Self::align_kb(mfk, 16384, 24576)
                } else {
                    Self::align_kb(mfk / 2, 12288, 16384)
                }
            }
        };

        let (permille, min_step_mb, max_step_mb): (u64, u64, u64) = if is_high_ram && self.has_zram && !is_halved_io {
            match profile {
                "powersave" | "battery" => (45, 32, 48),
                _ => (75, 54, 72),
            }
        } else {
            match profile {
                "extreme" => if is_halved_io { (32, 20, 32) } else { (32, 22, 36) },
                "performance" | "gaming" | "game" => if is_halved_io { (30, 18, 30) } else { (30, 20, 34) },
                "powersave" | "battery" => (25, 16, 26),
                _ => {
                    if self.has_mglru {
                        if is_halved_io { (28, 18, 28) } else { (30, 20, 32) }
                    } else if is_halved_io {
                        (26, 16, 28)
                    } else {
                        (28, 18, 30)
                    }
                }
            }
        };

        // Compute step in KiB to avoid integer MB truncation error (e.g. 7812 MB stays exact wsf=75).
        let base_step_kb = (ram_mb.saturating_mul(1024).saturating_mul(permille) / 10_000)
            .clamp(min_step_mb * 1024, max_step_mb * 1024);
        // When kernel omits /proc/sys/vm/extra_free_kbytes (e.g. GKI), shift half of EFK cushion into wsf.
        let efk_comp_kb = if self.has_extra_free_node { 0 } else { (extra_free as u64) / 2 };
        let max_cap_kb = if self.has_extra_free_node { 72 * 1024 } else { 84 * 1024 };
        let effective_step_kb = (base_step_kb + efk_comp_kb).min(max_cap_kb);
        let ram_kb = ram_mb.saturating_mul(1024);
        let wsf = ((effective_step_kb.saturating_mul(10_000) + ram_kb / 2) / ram_kb).clamp(25, 85) as u32;

        (wsf, extra_free)
    }

    /// Computes hardware-aware VM, writeback, watermark, and F2FS checkpoint targets.
    /// Protects half-duplex eMMC 5.1 & <=4.5 GB ZRAM-heavy devices from reclaim/IO storms
    /// while giving high-RAM UFS/NVMe platforms non-stalling async `kswapd` headroom.
    pub fn vm_profile_targets(&self, profile_name: &str) -> VmProfileTargets {
        let profile = profile_name.trim().to_ascii_lowercase();
        let min_free_kbytes = Self::compute_min_free_kbytes(self.total_ram_mb);
        let (watermark_scale_factor, extra_free_kbytes) =
            self.compute_reclaim_headroom(profile.as_str(), min_free_kbytes);

        let (dirty_bg, dirty_ratio, writeback_cs, expire_cs) = if self.is_emmc_primary {
            if self.has_mountx_sd && matches!(profile.as_str(), "performance" | "extreme" | "gaming" | "game") {
                (10, 25, 1500, 3000)
            } else {
                // Keep dirty buffers small on half-duplex eMMC to eliminate 45MB+ writeback stalls
                (5, 10, 150, 400)
            }
        } else if self.has_mountx_sd && matches!(profile.as_str(), "performance" | "extreme" | "gaming" | "game") {
            // Defer non-critical background writebacks during MountX MicroSD asset streaming so half-duplex
            // SD writes never preempt foreground game reads.
            (10, 25, 1500, 3000)
        } else if self.is_low_end_ram {
            (5, 15, 200, 500)
        } else if matches!(profile.as_str(), "extreme" | "performance") {
            (10, 20, 200, 500)
        } else {
            (8, 16, 200, 500)
        };

        let is_high_ram_zram = self.has_zram && !self.is_low_end_ram && !self.is_mid_ram && !self.is_emmc_primary;
        let targets = match profile.as_str() {
            "extreme" => VmProfileTargets {
                swappiness: if self.is_low_end_ram {
                    if !self.has_mglru && self.has_zram {
                        60
                    } else {
                        35
                    }
                } else if self.has_mountx_sd {
                    // On classic LRU kernels without MGLRU, swappiness=45 balances cold anon ZRAM offload
                    // without causing ION order=4/8 allocation pressure, allocstall spikes, or 4-8s ZRAM refault bounces.
                    // On MGLRU kernels with ZRAM, keep swappiness=5 during calm play so file cache stays dominant
                    // while Sol's MGLRU thrash escape hatch opens cold background swap only when needed.
                    if !self.has_mglru && self.has_zram {
                        45
                    } else if self.has_mglru && self.has_zram {
                        5
                    } else {
                        1
                    }
                } else if is_high_ram_zram {
                    60
                } else {
                    8
                },
                vfs_cache_pressure: if self.has_mountx_sd {
                    if self.has_mglru { 40 } else { 10 }
                } else {
                    100
                },
                dirty_background_ratio: dirty_bg,
                dirty_ratio,
                dirty_writeback_cs: writeback_cs,
                dirty_expire_cs: expire_cs,
                min_free_kbytes,
                watermark_scale_factor,
                extra_free_kbytes,
                f2fs_cp_interval_secs: if self.is_emmc_primary { 180 } else { 600 },
                allow_drop_caches_full: !self.is_emmc_primary && !self.has_mountx_sd,
            },
            "performance" | "gaming" | "game" => VmProfileTargets {
                swappiness: if self.is_low_end_ram {
                    if !self.has_mglru && self.has_zram {
                        60
                    } else {
                        35
                    }
                } else if self.has_mountx_sd {
                    if !self.has_mglru && self.has_zram {
                        45
                    } else if self.has_mglru && self.has_zram {
                        5
                    } else {
                        1
                    }
                } else if is_high_ram_zram {
                    60
                } else {
                    10
                },
                // Keep F2FS .blk inode/dentry trees resident in RAM during open-world streaming
                // (40 on MGLRU 4.14; 10 on classic LRU 4.19 to slash open-world refaults from MicroSD).
                vfs_cache_pressure: if self.has_mountx_sd {
                    if self.has_mglru { 40 } else { 10 }
                } else if self.is_emmc_primary {
                    40
                } else {
                    85
                },
                dirty_background_ratio: dirty_bg,
                dirty_ratio,
                dirty_writeback_cs: writeback_cs,
                dirty_expire_cs: expire_cs,
                min_free_kbytes,
                watermark_scale_factor,
                extra_free_kbytes,
                // Shorter F2FS checkpoint interval on eMMC prevents giant sync stalls on full /data
                f2fs_cp_interval_secs: if self.is_emmc_primary {
                    150
                } else if self.is_low_end_ram {
                    240
                } else {
                    450
                },
                allow_drop_caches_full: !self.is_emmc_primary && !self.is_low_end_ram && !self.has_mountx_sd,
            },
            "powersave" | "battery" => VmProfileTargets {
                swappiness: if !self.has_mglru {
                    if self.is_low_end_ram {
                        80
                    } else if self.is_emmc_primary {
                        65
                    } else if is_high_ram_zram {
                        40
                    } else {
                        55
                    }
                } else if self.is_low_end_ram {
                    70
                } else if is_high_ram_zram {
                    25
                } else {
                    40
                },
                vfs_cache_pressure: if self.is_emmc_primary {
                    35
                } else if self.has_mountx_sd {
                    50
                } else {
                    85
                },
                dirty_background_ratio: dirty_bg,
                dirty_ratio,
                dirty_writeback_cs: if self.is_emmc_primary { 200 } else { 500 },
                dirty_expire_cs: if self.is_emmc_primary { 600 } else { 1500 },
                min_free_kbytes,
                watermark_scale_factor,
                extra_free_kbytes,
                f2fs_cp_interval_secs: if self.is_emmc_primary { 60 } else { 120 },
                allow_drop_caches_full: !self.is_emmc_primary,
            },
            "balance" | "balanced" | _ => VmProfileTargets {
                // On classic 2-list LRU kernels without MGLRU (e.g. Linux 4.19), low swappiness forces
                // kswapd to cannibalize hot .odex/.so/.apk file cache instead of compressing cold anon into ZRAM.
                swappiness: if !self.has_mglru {
                    if self.is_low_end_ram {
                        80
                    } else if self.is_emmc_primary {
                        70
                    } else if self.is_mid_ram {
                        55
                    } else if is_high_ram_zram {
                        40
                    } else {
                        50
                    }
                } else if self.is_low_end_ram {
                    70
                } else if self.is_emmc_primary {
                    50
                } else if self.is_mid_ram {
                    40
                } else if is_high_ram_zram {
                    20
                } else {
                    25
                },
                vfs_cache_pressure: if self.is_emmc_primary {
                    35
                } else if self.is_low_end_ram {
                    60
                } else {
                    50
                },
                dirty_background_ratio: dirty_bg,
                dirty_ratio,
                dirty_writeback_cs: writeback_cs,
                dirty_expire_cs: expire_cs,
                min_free_kbytes,
                watermark_scale_factor,
                extra_free_kbytes,
                f2fs_cp_interval_secs: if self.is_emmc_primary { 90 } else { 300 },
                allow_drop_caches_full: !self.is_emmc_primary,
            },
        };
        if !self.has_zram {
            VmProfileTargets {
                swappiness: targets.swappiness.min(10),
                ..targets
            }
        } else {
            targets
        }
    }

    /// Computes dynamic (min_percent, max_percent) frequency bounds for performance mode.
    /// Uncaps Little cores so FBE crypto & UI workers are never starved, while avoiding
    /// static high frequency floors on 14nm/low-end SoCs that trigger early thermal throttling.
    pub fn cpu_bounds(
        &self,
        profile_name: &str,
        is_little: bool,
        default_min_pct: u8,
        default_max_pct: u8,
    ) -> (u8, u8) {
        if profile_name == "performance" {
            if is_little {
                // Allow Little cluster to scale freely from min to 100% without floor drag or cap
                (0, default_max_pct.max(100))
            } else if self.is_low_end_ram || self.is_emmc_primary {
                // Keep Big cluster warm enough (~25% -> 1.40 GHz on SD660) so performance strictly
                // beats balance without redlining 14nm/low-end silicon.
                (default_min_pct.min(25), default_max_pct)
            } else {
                (default_min_pct.min(35), default_max_pct)
            }
        } else if profile_name == "powersave" && is_little {
            // Keep Little cluster slightly above 60% (~65% -> 1.40 GHz on SD660) so incoming
            // notifications, IME, and light tasks stay responsive while Big stays capped at 60%.
            (default_min_pct, default_max_pct.max(65))
        } else {
            (default_min_pct, default_max_pct)
        }
    }

    /// Target GPU floor percentage for `GpuMode::High` (`performance` profile).
    /// Replaces permanent >=95% GPU redline lock so Adreno/Mali can scale coolly.
    pub fn gpu_high_floor_percent(&self) -> u64 {
        if self.is_low_end_ram || self.is_emmc_primary {
            40
        } else {
            55
        }
    }

    /// Effective `uclamp.min` percent for top-app tasks in performance profile.
    pub fn performance_uclamp_min_percent(&self, configured_pct: u8) -> u8 {
        if self.is_low_end_ram {
            configured_pct.min(25)
        } else {
            configured_pct.min(40)
        }
    }

    /// Returns cached boot hardware tier (`OnceLock`) for zero-cost sub-second hot paths.
    pub fn cached_live() -> Self {
        static CACHED: std::sync::OnceLock<DeviceTier> = std::sync::OnceLock::new();
        *CACHED.get_or_init(Self::detect_live)
    }

    /// Schedtune targets `(top_app_boost, top_app_util_min, foreground_boost)` for a profile.
    pub fn stune_targets(&self, profile_name: &str) -> (&'static str, &'static str, &'static str) {
        match profile_name {
            "extreme" => ("50", "30", "30"),
            "performance" => {
                if self.is_low_end_ram {
                    ("20", "15", "10")
                } else {
                    ("25", "20", "15")
                }
            }
            "powersave" => ("0", "0", "0"),
            _ => ("0", "0", "0"),
        }
    }

    /// Universal tier-aware `schedutil` rate limits `(up_rate_limit_us, down_rate_limit_us)`
    /// for `balance` mode: instant 0.5ms ramp-up paired with frame-coherent hold (10ms Little /
    /// 16ms Big on Low-RAM/eMMC so frequencies do not dip mid-frame on 60Hz panels), while keeping
    /// idle downclock 100% intact for daily battery efficiency.
    pub fn balance_schedutil_rates(&self, is_little: bool, is_single_cluster: bool) -> (&'static str, &'static str) {
        if self.is_low_end_ram || self.is_emmc_primary || is_single_cluster {
            if is_little || is_single_cluster {
                ("500", "10000")
            } else {
                ("500", "16000")
            }
        } else {
            ("500", "8000")
        }
    }

    /// Universal background `cpu.uclamp.max` ceilings `(background_pct, system_background_pct)`.
    /// Keeps `top-app` and `foreground` uncapped (`max`) so multitasking & app launches never lag,
    /// preserves generous `system-background` headroom (85-90% balance) so fingerprint/biometric/keyguard HALs
    /// never choke on wakeup, and protects Low-RAM/eMMC background I/O.
    pub fn background_uclamp_max_pct(&self, profile_name: &str) -> Option<(u32, u32)> {
        match profile_name {
            "balance" | "balanced" => {
                if self.is_low_end_ram || self.is_emmc_primary {
                    Some((45, 90))
                } else {
                    Some((35, 85))
                }
            }
            "powersave" | "battery" => {
                if self.is_low_end_ram || self.is_emmc_primary {
                    Some((40, 80))
                } else {
                    Some((30, 75))
                }
            }
            _ => None,
        }
    }

    /// Universal Auto-Hz `(kinetic_window_ms, step_down_dwell_ms)` for `balance` mode.
    /// `TouchDetector::on_hardware_touch()` always ramps back to peak Hz in <1ms on touch contact.
    pub fn balance_display_idle_windows_ms(&self, is_multitask: bool, is_social_feed: bool) -> (u64, u64) {
        let low_tier = self.is_low_end_ram || self.is_emmc_primary;
        if is_social_feed {
            if low_tier { (6000, 2000) } else { (5500, 1800) }
        } else if is_multitask {
            (9000, 3500)
        } else if low_tier {
            (7500, 2500)
        } else {
            (8000, 3000)
        }
    }

    /// Daemon idle loop sleep seconds in stationary `balance`/`powersave` mode.
    pub fn balance_daemon_idle_sleep_secs(&self) -> u64 {
        if self.is_low_end_ram || self.is_emmc_primary { 5 } else { 4 }
    }

    /// True strictly for 6GB & 8GB RAM tiers (4.5 GB < RAM <= 9.0 GB), leaving
    /// <=4.5 GB low-RAM and >=10 GB flagship tiers untouched.
    pub fn is_multitask_memcg_tier(&self) -> bool {
        self.total_ram_mb > Self::LOW_END_RAM_MAX_MB && self.total_ram_mb <= 9000
    }

    /// Computes universal 3-group memcg v1 multitasking policy (`system`, `apps`, `apps_bg`)
    /// strictly for 6GB & 8GB ZRAM-enabled devices.
    pub fn memcg_multitask_policy(&self, profile: &str) -> Option<MemcgMultitaskPolicy> {
        if !self.is_multitask_memcg_tier() || !self.has_zram {
            return None;
        }
        let prof = profile.trim().to_ascii_lowercase();
        let is_gaming = matches!(prof.as_str(), "performance" | "extreme" | "gaming" | "game");
        let is_6gb = self.total_ram_mb <= Self::MID_RAM_MAX_MB;
        let (system_swappiness, apps_fg_swappiness, apps_bg_swappiness, pct) = match (is_6gb, is_gaming) {
            (true, true) => (15, 50, 95, 22u64),
            (true, false) => (15, 50, 85, 35u64),
            (false, true) => (15, 45, 90, 28u64),
            (false, false) => (15, 45, 80, 45u64),
        };
        let apps_bg_soft_limit_bytes =
            (self.total_ram_mb.saturating_mul(pct) / 100).saturating_mul(1024 * 1024);
        Some(MemcgMultitaskPolicy {
            system_swappiness,
            apps_fg_swappiness,
            apps_bg_swappiness,
            apps_bg_soft_limit_bytes,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn universal_vm_scaling_across_ram_and_storage_tiers() {
        let rn7 = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let ram6g = DeviceTier::classify_with_vm_caps(6000, Some(BlockDeviceType::Ufs), false, false, true, true);
        let ufs8g = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, true, true);
        let ufs12g = DeviceTier::classify_with_vm_caps(12000, Some(BlockDeviceType::Ufs), false, false, true, true);
        let gki_no_efk = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, true, false);

        assert!(rn7.is_low_end_ram);
        assert!(rn7.is_emmc_primary);
        assert!(!ufs8g.is_low_end_ram);
        assert!(ufs8g.is_ufs_primary);

        let rn7_perf = rn7.vm_profile_targets("performance");
        assert_eq!(rn7_perf.min_free_kbytes, 16384);
        assert_eq!(rn7_perf.watermark_scale_factor, 25);
        assert_eq!(rn7_perf.extra_free_kbytes, 8192);
        assert_eq!(rn7_perf.f2fs_cp_interval_secs, 150);
        assert!(!rn7_perf.allow_drop_caches_full);

        let rn7_bal = rn7.vm_profile_targets("balance");
        assert_eq!(rn7_bal.min_free_kbytes, 16384);
        assert_eq!(rn7_bal.watermark_scale_factor, 30);
        assert_eq!(rn7_bal.extra_free_kbytes, 12288);
        assert_eq!(rn7_bal.swappiness, 80);
        assert_eq!(rn7_bal.vfs_cache_pressure, 35);

        let rn7_mglru = DeviceTier::classify_with_vm_caps(3663, Some(BlockDeviceType::Emmc), false, false, true, true);
        let rn7_mglru_bal = rn7_mglru.vm_profile_targets("balance");
        assert_eq!(rn7_mglru_bal.swappiness, 70);
        assert_eq!(rn7_mglru_bal.vfs_cache_pressure, 35);

        let emmc_mid_classic = DeviceTier::classify_with_vm_caps(6000, Some(BlockDeviceType::Emmc), false, false, false, true);
        let emmc_mid_classic_bal = emmc_mid_classic.vm_profile_targets("balance");
        assert_eq!(emmc_mid_classic_bal.swappiness, 70);
        assert_eq!(emmc_mid_classic_bal.vfs_cache_pressure, 35);

        let ufs8g_classic = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, false, false, true);
        let ufs8g_classic_bal = ufs8g_classic.vm_profile_targets("balance");
        assert_eq!(ufs8g_classic_bal.swappiness, 40);
        assert_eq!(ufs8g_classic_bal.vfs_cache_pressure, 50);

        let no_zram_bal = rn7.with_zram(false).vm_profile_targets("balance");
        assert_eq!(no_zram_bal.swappiness, 10);

        let ram6g_perf = ram6g.vm_profile_targets("performance");
        assert_eq!(ram6g_perf.min_free_kbytes, 20480);
        assert_eq!(ram6g_perf.extra_free_kbytes, 12288);
        assert_eq!(ram6g_perf.watermark_scale_factor, 33);
        assert_eq!(ram6g_perf.swappiness, 10);
        assert_eq!(ram6g_perf.vfs_cache_pressure, 85);

        let ufs8g_ext = ufs8g.vm_profile_targets("extreme");
        assert_eq!(ufs8g_ext.min_free_kbytes, 24576);
        assert_eq!(ufs8g_ext.watermark_scale_factor, 75);
        assert_eq!(ufs8g_ext.extra_free_kbytes, 24576);
        assert_eq!(ufs8g_ext.swappiness, 60);
        assert_eq!(ufs8g_ext.vfs_cache_pressure, 100);
        assert_eq!(ufs8g_ext.f2fs_cp_interval_secs, 600);
        assert!(ufs8g_ext.allow_drop_caches_full);

        let ufs8g_bal = ufs8g.vm_profile_targets("balance");
        assert_eq!(ufs8g_bal.min_free_kbytes, 24576);
        assert_eq!(ufs8g_bal.watermark_scale_factor, 75);
        assert_eq!(ufs8g_bal.extra_free_kbytes, 24576);
        assert_eq!(ufs8g_bal.swappiness, 20);
        assert_eq!(ufs8g_bal.vfs_cache_pressure, 50);
        assert_eq!(ufs8g_bal.f2fs_cp_interval_secs, 300);

        // 12GB UFS caps step size cleanly without over-scanning normal zone
        let ufs12g_ext = ufs12g.vm_profile_targets("extreme");
        assert_eq!(ufs12g_ext.min_free_kbytes, 32768);
        assert_eq!(ufs12g_ext.extra_free_kbytes, 24576);
        assert_eq!(ufs12g_ext.watermark_scale_factor, 60);

        let ufs8g_sd = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, true, true, true);
        let ufs8g_sd_ext = ufs8g_sd.vm_profile_targets("extreme");
        assert_eq!(ufs8g_sd_ext.watermark_scale_factor, 95);
        assert_eq!(ufs8g_sd_ext.extra_free_kbytes, 32768);
        assert_eq!(ufs8g_sd_ext.swappiness, 5);
        assert_eq!(ufs8g_sd_ext.vfs_cache_pressure, 40);
        assert_eq!(ufs8g_sd_ext.dirty_writeback_cs, 1500);
        assert_eq!(ufs8g_sd_ext.dirty_expire_cs, 3000);

        let ram6g_sd_ext = DeviceTier::classify_with_vm_caps(6000, Some(BlockDeviceType::Emmc), false, true, true, true)
            .vm_profile_targets("extreme");
        assert_eq!(ram6g_sd_ext.watermark_scale_factor, 95);
        assert_eq!(ram6g_sd_ext.extra_free_kbytes, 32768);

        let ram12g_sd_ext = DeviceTier::classify_with_vm_caps(12000, Some(BlockDeviceType::Ufs), false, true, true, true)
            .vm_profile_targets("extreme");
        assert_eq!(ram12g_sd_ext.watermark_scale_factor, 95);
        assert_eq!(ram12g_sd_ext.extra_free_kbytes, 32768);

        // Classic LRU (non-MGLRU, e.g. Kernel 4.19) + MountX SD + ZRAM must swap cold anon into ZRAM
        // while keeping hot AssetBundles file-cache resident and bounded watermarks.
        let ufs8g_sd_classic = DeviceTier::classify_with_vm_caps(7812, Some(BlockDeviceType::Ufs), false, true, false, true);
        let ufs8g_sd_classic_ext = ufs8g_sd_classic.vm_profile_targets("extreme");
        assert_eq!(ufs8g_sd_classic_ext.watermark_scale_factor, 75);
        assert_eq!(ufs8g_sd_classic_ext.extra_free_kbytes, 24576);
        assert_eq!(ufs8g_sd_classic_ext.swappiness, 45);
        assert_eq!(ufs8g_sd_classic_ext.vfs_cache_pressure, 10);
        let ufs8g_sd_classic_perf = ufs8g_sd_classic.vm_profile_targets("performance");
        assert_eq!(ufs8g_sd_classic_perf.swappiness, 45);
        assert_eq!(ufs8g_sd_classic_perf.vfs_cache_pressure, 10);

        // Mainline/GKI kernel lacking extra_free_kbytes automatically compensates via wsf (bounded <= 85)
        let gki_ext = gki_no_efk.vm_profile_targets("extreme");
        assert!(gki_ext.watermark_scale_factor > ufs8g_ext.watermark_scale_factor);
        assert!(gki_ext.watermark_scale_factor <= 85);
    }

    #[test]
    fn performance_cpu_bounds_never_cap_little_and_keep_cool_floor() {
        let rn7 = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        assert_eq!(rn7.cpu_bounds("performance", true, 35, 100), (0, 100));
        assert_eq!(rn7.cpu_bounds("performance", false, 35, 100), (25, 100));
        assert_eq!(rn7.cpu_bounds("powersave", true, 0, 60), (0, 65));
        assert_eq!(rn7.cpu_bounds("powersave", false, 0, 60), (0, 60));
        assert_eq!(rn7.gpu_high_floor_percent(), 40);
    }

    #[test]
    fn universal_touch_and_gpu_scaling_helpers_are_soc_agnostic() {
        use crate::subsystems::cluster::{pick_opp_quantile_freq, touch_decay_window_ms};
        use crate::subsystems::gpu::normalized_gpu_compute_pct;

        let sample_big_opps = vec![1_113_600, 1_401_600, 1_747_200, 1_958_400, 2_150_400, 2_457_600];
        let low_end_floor = pick_opp_quantile_freq(&sample_big_opps, 1_113_600, 2_457_600, 30, 100);
        let flagship_floor = pick_opp_quantile_freq(&sample_big_opps, 1_113_600, 2_457_600, 45, 100);
        assert_eq!(low_end_floor, 1_401_600);
        assert!(flagship_floor >= low_end_floor);

        // Fallback linear interpolation when kernel hides scaling_available_frequencies
        let fallback_floor = pick_opp_quantile_freq(&[], 500_000, 2_500_000, 30, 100);
        assert_eq!(fallback_floor, 1_100_000);

        let rn7 = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let ufs_flagship = DeviceTier::classify(8192, Some(BlockDeviceType::Ufs), false, false);
        assert_eq!(touch_decay_window_ms(&rn7, false), 450);
        assert_eq!(touch_decay_window_ms(&ufs_flagship, false), 600);
        assert_eq!(touch_decay_window_ms(&rn7, true), 650);
        assert_eq!(touch_decay_window_ms(&ufs_flagship, true), 1200);

        // Proportional GPU normalization works equally across 450 MHz Mali and 1000 MHz Adreno
        assert_eq!(normalized_gpu_compute_pct(450, 450, 50), 50);
        assert_eq!(normalized_gpu_compute_pct(500, 1000, 50), 25);
        assert_eq!(normalized_gpu_compute_pct(375, 750, 80), 40);
    }

    #[test]
    fn universal_balance_power_saving_respects_low_ram_emmc_vs_ufs_tiers() {
        let low_emmc = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), false, false);
        let ufs_8g = DeviceTier::classify(7812, Some(BlockDeviceType::Ufs), false, false);

        // Low-RAM/eMMC keeps fast 1ms Little ramp & 4ms hold while holding Big cluster 8ms to eliminate 60Hz sawtooth
        assert_eq!(low_emmc.balance_schedutil_rates(true, false), ("500", "10000"));
        assert_eq!(low_emmc.balance_schedutil_rates(false, false), ("500", "16000"));
        assert_eq!(low_emmc.balance_schedutil_rates(true, true), ("500", "10000"));

        // High-RAM UFS uses symmetric 0.5ms instant ramp-up and 8ms hold across Little & Big clusters
        assert_eq!(ufs_8g.balance_schedutil_rates(true, false), ("500", "8000"));
        assert_eq!(ufs_8g.balance_schedutil_rates(false, false), ("500", "8000"));

        // Background uclamp caps protect Low-RAM/eMMC breathing room and system-background HAL headroom
        assert_eq!(low_emmc.background_uclamp_max_pct("balance"), Some((45, 90)));
        assert_eq!(ufs_8g.background_uclamp_max_pct("balance"), Some((35, 85)));
        assert_eq!(low_emmc.background_uclamp_max_pct("powersave"), Some((40, 80)));
        assert_eq!(ufs_8g.background_uclamp_max_pct("powersave"), Some((30, 75)));
        assert_eq!(ufs_8g.background_uclamp_max_pct("extreme"), None);

        // Display idle step-down gives Low-RAM/eMMC & interactive browsing extra touch headroom
        assert_eq!(low_emmc.balance_display_idle_windows_ms(false, false), (7500, 2500));
        assert_eq!(ufs_8g.balance_display_idle_windows_ms(false, false), (8000, 3000));
        assert_eq!(low_emmc.balance_display_idle_windows_ms(false, true), (6000, 2000));
        assert_eq!(ufs_8g.balance_display_idle_windows_ms(false, true), (5500, 1800));
        assert_eq!(ufs_8g.balance_display_idle_windows_ms(true, false), (9000, 3500));

        // Daemon sleep cadence
        assert_eq!(low_emmc.balance_daemon_idle_sleep_secs(), 5);
        assert_eq!(ufs_8g.balance_daemon_idle_sleep_secs(), 4);
    }

    #[test]
    fn storage_aware_min_free_and_dirty_byte_caps_scale_for_emmc_and_2g_devices() {
        assert_eq!(DeviceTier::compute_min_free_kbytes_for_storage(2048, true), 8192);
        assert_eq!(DeviceTier::compute_min_free_kbytes_for_storage(3000, true), 12288);
        assert_eq!(DeviceTier::compute_min_free_kbytes_for_storage(3663, true), 16384);
        assert_eq!(DeviceTier::compute_min_free_kbytes_for_storage(2048, false), 16384);

        let emmc_2g = DeviceTier::classify(2048, Some(BlockDeviceType::Emmc), true, false);
        assert_eq!(emmc_2g.dirty_bytes_caps("balance"), Some((8 * 1024 * 1024, 20 * 1024 * 1024)));

        let emmc_4g = DeviceTier::classify(3663, Some(BlockDeviceType::Emmc), true, false);
        assert_eq!(emmc_4g.dirty_bytes_caps("balance"), Some((12 * 1024 * 1024, 24 * 1024 * 1024)));
        assert_eq!(emmc_4g.dirty_bytes_caps("powersave"), Some((8 * 1024 * 1024, 16 * 1024 * 1024)));

        let ufs_8g = DeviceTier::classify(7812, Some(BlockDeviceType::Ufs), false, false);
        assert_eq!(ufs_8g.dirty_bytes_caps("balance"), None);
    }

    #[test]
    fn memcg_multitask_policy_targets_only_6gb_and_8gb_zram_tiers() {
        let ram4g = DeviceTier::classify_with_vm_caps(3663, Some(BlockDeviceType::Emmc), false, false, false, true);
        let ram6g = DeviceTier::classify_with_vm_caps(6000, Some(BlockDeviceType::Ufs), false, false, false, true);
        let ram8g = DeviceTier::classify_with_vm_caps(7028, Some(BlockDeviceType::Ufs), false, false, false, true);
        let ram12g = DeviceTier::classify_with_vm_caps(12000, Some(BlockDeviceType::Ufs), false, false, true, true);
        let ram8g_no_zram = ram8g.with_zram(false);

        assert!(!ram4g.is_multitask_memcg_tier());
        assert!(ram6g.is_multitask_memcg_tier());
        assert!(ram8g.is_multitask_memcg_tier());
        assert!(!ram12g.is_multitask_memcg_tier());

        assert_eq!(ram4g.memcg_multitask_policy("balance"), None);
        assert_eq!(ram12g.memcg_multitask_policy("balance"), None);
        assert_eq!(ram8g_no_zram.memcg_multitask_policy("balance"), None);

        let p6_bal = ram6g.memcg_multitask_policy("balance").unwrap();
        assert_eq!((p6_bal.system_swappiness, p6_bal.apps_fg_swappiness, p6_bal.apps_bg_swappiness), (15, 50, 85));
        assert_eq!(p6_bal.apps_bg_soft_limit_bytes, 2100 * 1024 * 1024);

        let p6_game = ram6g.memcg_multitask_policy("extreme").unwrap();
        assert_eq!((p6_game.system_swappiness, p6_game.apps_fg_swappiness, p6_game.apps_bg_swappiness), (15, 50, 95));
        assert_eq!(p6_game.apps_bg_soft_limit_bytes, 1320 * 1024 * 1024);

        let p8_bal = ram8g.memcg_multitask_policy("balance").unwrap();
        assert_eq!((p8_bal.system_swappiness, p8_bal.apps_fg_swappiness, p8_bal.apps_bg_swappiness), (15, 45, 80));
        assert_eq!(p8_bal.apps_bg_soft_limit_bytes, 3162 * 1024 * 1024);

        let p8_game = ram8g.memcg_multitask_policy("performance").unwrap();
        assert_eq!((p8_game.system_swappiness, p8_game.apps_fg_swappiness, p8_game.apps_bg_swappiness), (15, 45, 90));
        assert_eq!(p8_game.apps_bg_soft_limit_bytes, 1967 * 1024 * 1024);
    }
}
