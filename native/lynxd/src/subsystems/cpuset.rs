use std::fs;
use std::path::Path;

use crate::hardware::capability::HardwareCapability;
use crate::sysfs::{SysfsReader, SysfsWriter, WriteMode};

pub struct CpusetController;

const CPUMASK_GROUPS: &[&str] = &[
    "top-app",
    "foreground",
    "background",
    "system-background",
    "restricted",
    "audio-app",
    "camera-daemon",
    "dex2oat",
];

impl CpusetController {
    fn write_opt(path: impl AsRef<Path>, val: impl AsRef<str>) -> bool {
        let p = path.as_ref();
        if p.exists() {
            SysfsWriter::write(p, val, WriteMode::ForcePermission).is_ok()
        } else {
            false
        }
    }

    fn read_trimmed(path: impl AsRef<Path>) -> Option<String> {
        SysfsReader::read_trimmed(path.as_ref()).ok().filter(|s| !s.is_empty())
    }

    fn write_cpuset_group(group: &str, val: &str) -> bool {
        let mut ok = false;
        for root in &["/dev/cpuset", "/sys/fs/cgroup/cpuset"] {
            for leaf in &["cpus", "cpuset.cpus"] {
                let target = format!("{}/{}/{}", root, group, leaf);
                if Path::new(&target).exists() {
                    if Self::write_opt(&target, val) {
                        ok = true;
                    }
                }
            }
        }
        ok
    }

    /// Emits JSON inspection of current cpuset groups and their core assignments.
    pub fn info_json() -> String {
        let mut entries = Vec::new();

        for &grp in CPUMASK_GROUPS {
            let mut cpus_val = None;
            let mut procs_count = 0usize;

            for root in &["/dev/cpuset", "/sys/fs/cgroup/cpuset"] {
                for leaf in &["cpus", "cpuset.cpus"] {
                    let p = format!("{}/{}/{}", root, grp, leaf);
                    if let Some(v) = Self::read_trimmed(&p) {
                        cpus_val = Some(v);
                        break;
                    }
                }

                let proc_path = format!("{}/{}/cgroup.procs", root, grp);
                if let Ok(content) = fs::read_to_string(&proc_path) {
                    procs_count = content.lines().filter(|l| !l.trim().is_empty()).count();
                } else {
                    let task_path = format!("{}/{}/tasks", root, grp);
                    if let Ok(content) = fs::read_to_string(&task_path) {
                        procs_count = content.lines().filter(|l| !l.trim().is_empty()).count();
                    }
                }

                if cpus_val.is_some() {
                    break;
                }
            }

            let cpus_str = cpus_val.unwrap_or_else(|| "unsupported".to_string());
            entries.push(format!(
                "{{\"group\":\"{}\",\"cpus\":\"{}\",\"procs\":{}}}",
                grp, cpus_str, procs_count
            ));
        }

        format!("{{\"cpusets\":[{}]}}", entries.join(","))
    }

    fn format_cpulist(cpus: &[usize]) -> String {
        if cpus.is_empty() {
            return "0".to_string();
        }
        let first = cpus[0];
        let last = *cpus.last().unwrap();
        let is_contig = cpus.windows(2).all(|w| w[1] == w[0] + 1);
        if is_contig && first < last {
            format!("{}-{}", first, last)
        } else {
            cpus.iter().map(|c| c.to_string()).collect::<Vec<_>>().join(",")
        }
    }

    /// Computes balanced cpuset masks `(bg_mask, sysbg_mask, dex2oat_mask)`:
    /// locks `background` & `dex2oat` strictly to 2 Little cores (`0-1`) so cores `2-3` on 4+4 SoCs
    /// remain free for SystemUI, FBE inline crypto, and foreground UI transitions.
    pub(crate) fn compute_balanced_cpuset_masks(little_cpus: &[usize], _total_cores: usize) -> (String, String, String) {
        let bg_cnt = 2.min(little_cpus.len()).max(1);
        let bg_mask = Self::format_cpulist(&little_cpus[..bg_cnt]);
        let sysbg_cnt = if little_cpus.len() >= 6 { 3 } else { 2.min(little_cpus.len()).max(1) };
        let sysbg_mask = Self::format_cpulist(&little_cpus[..sysbg_cnt]);
        (bg_mask.clone(), sysbg_mask, bg_mask)
    }

    /// Applies cpuset layout preset dynamically derived from hardware CPU topology.
    pub fn apply_preset(preset: &str) -> String {
        let cap = HardwareCapability::resolve();
        let total_cores = cap.cpu.total_cores.max(1);
        let max_core = total_cores - 1;

        let mut little_cpus: Vec<usize> = Vec::new();
        for p in &cap.cpu.policies {
            let role_l = p.role.to_lowercase();
            if role_l.contains("little") || role_l.contains("efisiensi") || role_l.contains("silver") {
                for part in p.related_cpus.split_whitespace() {
                    if let Ok(id) = part.parse::<usize>() {
                        little_cpus.push(id);
                    } else if let Some(dash) = part.find('-') {
                        if let (Ok(s), Ok(e)) = (part[..dash].parse::<usize>(), part[dash + 1..].parse::<usize>()) {
                            for id in s..=e {
                                little_cpus.push(id);
                            }
                        }
                    }
                }
            }
        }
        little_cpus.sort_unstable();
        little_cpus.dedup();
        if little_cpus.is_empty() {
            let fallback_max = if total_cores >= 8 { 3 } else { (total_cores / 2).max(1) - 1 };
            little_cpus.extend(0..=fallback_max);
        }
        let little_mask = Self::format_cpulist(&little_cpus);
        let bg_count = if little_cpus.len() >= 6 { 3 } else { 2.min(little_cpus.len()) };
        let bg_mask = Self::format_cpulist(&little_cpus[..bg_count.max(1)]);
        let min_bg_mask = Self::format_cpulist(&little_cpus[..2.min(little_cpus.len()).max(1)]);
        let solo_bg_mask = little_cpus[0].to_string();

        let p = preset.trim().to_lowercase();
        match p.as_str() {
            "gaming" => {
                // Keep foreground and foreground_window able to use Big cores so SystemUI,
                // IME, and navigation transitions never choke on Little cores while background stays pinned.
                let fg_mask = format!("0-{}", max_core);
                Self::write_cpuset_group("top-app", &fg_mask);
                Self::write_cpuset_group("foreground", &fg_mask);
                Self::write_cpuset_group("foreground_window", &fg_mask);
                Self::write_cpuset_group("background", &min_bg_mask);
                Self::write_cpuset_group("system-background", &bg_mask);
                Self::write_cpuset_group("restricted", &min_bg_mask);
                Self::write_cpuset_group("dex2oat", &min_bg_mask);
                format!(
                    "Cpuset Gaming preset applied (top-app/fg: 0-{}, sys-bg: {}, bg: {}).",
                    max_core, bg_mask, min_bg_mask
                )
            }

            "battery" | "powersave" => {
                // Keep top-app and foreground_window (heads-up notifications, PiP, split-screen) able to
                // schedule across all online cores bounded by the powersave frequency ceiling so alerts
                // and light tasks never stutter, while background stays confined to Little cores.
                let all_mask = format!("0-{}", max_core);
                Self::write_cpuset_group("top-app", &all_mask);
                Self::write_cpuset_group("foreground", &little_mask);
                Self::write_cpuset_group("foreground_window", &all_mask);
                Self::write_cpuset_group("background", &min_bg_mask);
                Self::write_cpuset_group("system-background", &min_bg_mask);
                Self::write_cpuset_group("restricted", &min_bg_mask);
                Self::write_cpuset_group("dex2oat", &solo_bg_mask);
                format!("Cpuset Battery preset applied (top-app/win: {}, fg: {}).", all_mask, little_mask)
            }

            "balanced" | "default" => {
                // Keep top-app & foreground uncontested across ALL cores (0-max_core) for instant app launch,
                // multitasking, and heavy bursts, while containing background/dex2oat on 0-1 Little subset
                // so cores 2-3 remain free for SystemUI, FBE crypto, and UI headroom.
                let all_mask = format!("0-{}", max_core);
                let (bal_bg, bal_sysbg, bal_dex) = Self::compute_balanced_cpuset_masks(&little_cpus, total_cores);
                Self::write_cpuset_group("top-app", &all_mask);
                Self::write_cpuset_group("foreground", &all_mask);
                Self::write_cpuset_group("foreground_window", &all_mask);
                Self::write_cpuset_group("background", &bal_bg);
                Self::write_cpuset_group("system-background", &bal_sysbg);
                Self::write_cpuset_group("dex2oat", &bal_dex);
                Self::write_cpuset_group("restricted", &min_bg_mask);
                format!(
                    "Cpuset Balanced preset applied (top-app/fg: 0-{}, bg/dex2oat: {}, sys-bg: {}).",
                    max_core, bal_bg, bal_sysbg
                )
            }

            "background-isolation" => {
                Self::write_cpuset_group("background", &solo_bg_mask);
                Self::write_cpuset_group("system-background", &solo_bg_mask);
                Self::write_cpuset_group("restricted", &solo_bg_mask);
                format!(
                    "Cpuset Background Isolation preset applied (background clamped to little cpu{}).",
                    solo_bg_mask
                )
            }

            unknown => format!("Error: Unknown cpuset preset '{}'. Valid presets: gaming, battery, balanced, background-isolation.", unknown),
        }
    }

    /// Sets explicit CPU core mask for a specific cpuset group.
    pub fn set_group(group: &str, cores: &str) -> String {
        if Self::write_cpuset_group(group, cores) {
            format!("Cpuset group '{}' updated to '{}'.", group, cores)
        } else {
            format!("Error: Failed to write cpuset group '{}' (Node not found or locked).", group)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::CpusetController;

    #[test]
    fn balanced_cpuset_isolates_bg_and_dex2oat_to_first_two_little_cores() {
        assert_eq!(
            CpusetController::compute_balanced_cpuset_masks(&[0, 1, 2, 3], 8),
            ("0-1".to_string(), "0-1".to_string(), "0-1".to_string())
        );
        assert_eq!(
            CpusetController::compute_balanced_cpuset_masks(&[0, 1, 2, 3, 4, 5], 8),
            ("0-1".to_string(), "0-2".to_string(), "0-1".to_string())
        );
    }
}
