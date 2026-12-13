package com.noir.lynx.feature.deviceinfo.data

import androidx.compose.runtime.Immutable

@Immutable
data class KernelTuningEntry(
    val path: String,
    val value: String,
    val mode: String = "" // "RW" or "RO"
)

@Immutable
data class KernelTuningSection(
    val key: String,
    val title: String,
    val entries: List<KernelTuningEntry> = emptyList()
)

/**
 * Exhaustive, Adaptive 2-Layer Lynx Kernel Tuning, Thermal, Charging & HAL Dumper.
 *
 * Layer 1 (Targeted Forensic Domains):
 * - Kernel config capabilities (/proc/config.gz), MGLRU/THP/KSM, VM/ZRAM/ZSWAP/CMA/Buddyinfo, LMKD
 * - CPU Topology/EAS/SCX/BORE, Thermal Throttle Counters, OPP/Regulators, CPUFreq + Schedutil/WALT
 * - Modern Qualcomm WALT (/proc/sys/walt), Input Boost, UCLAMP/SchedTune/CPUSet/RCU/Memcg/Blkio
 * - CPUIdle/LPM/Powercap/Suspend/Wakelock Blockers/Doze
 * - MediaTek (PPM, CPUFreq, perfmgr, cm_mgr, DVFSRC, FPSGO common/fbt/fstb/composer, GED, EARA)
 * - Qualcomm (KGSL, Bus-DCVS, BCL, msm_thermal, PMIC Votables, inputopts, iop_v3) + Mali + Exynos + Devfreq
 * - Thermal Engine Deep (ALL trip_point_0..7, IPA PID, hwmon die/PCB temps, IIO temps, MTK tz/cl*, Cooling actuators, dumpsys thermalservice)
 * - Hyper Charge Universal (Full power_supply matrix, Dynamic OEM & I2C Charge Pump/PD discovery)
 * - Storage Block I/O, UFS, F2FS/EXT4, dm-verity/linear, Inline Crypto (/proc/crypto), /data Mount Flags
 * - Display/Touch/Haptic/DRM Dynamic Discovery + SurfaceFlinger + dumpsys game + Render/Audio/Modem props
 * - Android device_config namespaces, Vendor PowerHAL/Thermal config discovery, VINTF Power/Thermal HALs, IRQ Affinity, Active Root Modules
 *
 * Layer 2 (Adaptive Universal Auto-Discovery Radar):
 * - Safe bounded crawlers across /sys/kernel, /proc, /sys/class, and /sys/module/<mod>/parameters
 * - Cross-section deduplication in Kotlin so the Adaptive Radar surfaces ONLY newly discovered custom/OEM knobs without bloat.
 */
object KernelTuningDumpProbe {

    fun probeAll(): List<KernelTuningSection> {
        val helper = """
is_unsafe_node() {
  _bn=$(basename "${'$'}1")
  case "${'$'}_bn" in
    uevent|modalias|driver|subsystem|power|of_node|wakeup*|device|wait|reset|coredump|trace*|raw*|firmware*|kmsg*|event*|set_*|*_set|get_sspm_*|*_sspm*|*_write*|*_cmd*|*_trigger*|*_ctl*|*_test*|*_dump*)
      return 0
      ;;
  esac
  return 1
}
safe_read() {
  _sr_p="${'$'}1"
  _sr_n="${'$'}{2:-240}"
  if command -v timeout >/dev/null 2>&1; then
    timeout 1 head -c "${'$'}_sr_n" "${'$'}_sr_p" 2>/dev/null
  else
    head -c "${'$'}_sr_n" "${'$'}_sr_p" 2>/dev/null
  fi
}
dump_f() {
  for p in "$@"; do
    [ -f "${'$'}p" ] && [ -r "${'$'}p" ] || continue
    is_unsafe_node "${'$'}p" && continue
    m="RO"; [ -w "${'$'}p" ] && m="RW"
    v=$(safe_read "${'$'}p" 260 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}p" "${'$'}m" "${'$'}v"
  done
}
dump_dir() {
  _d="${'$'}1"
  _lim="${'$'}{2:-35}"
  _c=0
  for _f in "${'$'}_d"/*; do
    [ -f "${'$'}_f" ] && [ -r "${'$'}_f" ] || continue
    is_unsafe_node "${'$'}_f" && continue
    _m="RO"; [ -w "${'$'}_f" ] && _m="RW"
    _v=$(safe_read "${'$'}_f" 240 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}_v" ] && printf '%s\t%s\t%s\n' "${'$'}_f" "${'$'}_m" "${'$'}_v"
    _c=$((_c + 1))
    [ "${'$'}_c" -ge "${'$'}_lim" ] && break
  done
}
"""
        val sections = linkedMapOf(
            "kernel_build_caps" to """
if [ -r /proc/config.gz ]; then
  gzip -dc /proc/config.gz 2>/dev/null | grep -E '^(CONFIG_LRU_GEN|CONFIG_ZRAM|CONFIG_ZSWAP|CONFIG_TCP_CONG_BBR|CONFIG_HZ=|CONFIG_PREEMPT|CONFIG_UCLAMP_TASK|CONFIG_ENERGY_MODEL|CONFIG_SCHED_WALT|CONFIG_SCHED_CLASS_EXT|CONFIG_LTO_CLANG|CONFIG_CFI_CLANG|CONFIG_EROFS_FS|CONFIG_F2FS_FS|CONFIG_DM_VERITY|CONFIG_BLK_INLINE_ENCRYPTION|CONFIG_POWERCAP|CONFIG_KSU|CONFIG_SUSFS)' | head -n 70 | sed 's/^/kconfig:/; s/=/\tRO\t/'
fi
if [ -r /sys/kernel/security/lsm ]; then
  printf '/sys/kernel/security/lsm\tRO\t%s\n' "$(cat /sys/kernel/security/lsm 2>/dev/null)"
fi
""".trimIndent(),

            "mglru_mm" to """
$helper
dump_f /sys/kernel/mm/lru_gen/* /sys/kernel/mm/transparent_hugepage/enabled /sys/kernel/mm/transparent_hugepage/defrag /sys/kernel/mm/transparent_hugepage/shmem_enabled /sys/kernel/mm/ksm/run /sys/kernel/mm/ksm/pages_to_scan /sys/kernel/mm/ksm/sleep_millisecs /sys/kernel/mm/swap/* /sys/kernel/mm/cma/*
if [ -r /proc/buddyinfo ]; then
  head -n 8 /proc/buddyinfo 2>/dev/null | while read -r bl; do
    [ -n "${'$'}bl" ] && printf '/proc/buddyinfo\tRO\t%s\n' "${'$'}bl"
  done
fi
""".trimIndent(),

            "vm_zram_zswap" to """
$helper
dump_f /proc/sys/vm/swappiness /proc/sys/vm/vfs_cache_pressure /proc/sys/vm/dirty_ratio /proc/sys/vm/dirty_background_ratio /proc/sys/vm/dirty_expire_centisecs /proc/sys/vm/dirty_writeback_centisecs /proc/sys/vm/page-cluster /proc/sys/vm/watermark_scale_factor /proc/sys/vm/watermark_boost_factor /proc/sys/vm/extra_free_kbytes /proc/sys/vm/min_free_kbytes /proc/sys/vm/stat_interval /proc/sys/vm/compaction_proactiveness /proc/sys/vm/laptop_mode /proc/sys/vm/overcommit_memory /proc/sys/vm/oom_kill_allocating_task /proc/sys/vm/reap_mem_on_sigkill /sys/block/zram0/disksize /sys/block/zram0/comp_algorithm /sys/block/zram0/max_comp_streams /sys/block/zram0/mm_stat /sys/block/zram0/backing_dev /sys/block/zram0/writeback_limit /sys/block/zram0/mem_used_total /sys/module/zswap/parameters/* /sys/module/lowmemorykiller/parameters/minfree /sys/module/lowmemorykiller/parameters/adj
if [ -r /proc/swaps ]; then
  tail -n +2 /proc/swaps 2>/dev/null | while read -r dev typ sz used prio; do
    [ -n "${'$'}dev" ] && printf '/proc/swaps:%s\tRO\ttype=%s size=%sKB used=%sKB prio=%s\n' "${'$'}dev" "${'$'}typ" "${'$'}sz" "${'$'}used" "${'$'}prio"
  done
fi
""".trimIndent(),

            "lmkd_memcg_props" to """
$helper
getprop 2>/dev/null | grep -E '^\[(ro\.lmk\.|persist\.lmk\.|persist\.sys\.lmk)' | head -n 60 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
dump_f /dev/memcg/memory.swappiness /dev/memcg/apps/memory.swappiness /dev/memcg/system/memory.swappiness /dev/blkio/blkio.weight /dev/blkio/background/blkio.weight
""".trimIndent(),

            "cpu_topology_opp" to """
$helper
for c in /sys/devices/system/cpu/cpu[0-9]*; do
  [ -d "${'$'}c" ] || continue
  cid=$(cat "${'$'}c/topology/cluster_id" 2>/dev/null)
  pkg=$(cat "${'$'}c/topology/physical_package_id" 2>/dev/null)
  cap=$(cat "${'$'}c/cpu_capacity" 2>/dev/null)
  tc=$(cat "${'$'}c/thermal_throttle/core_throttle_count" 2>/dev/null)
  tt=$(cat "${'$'}c/thermal_throttle/core_throttle_total_time_ms" 2>/dev/null)
  info="pkg=${'$'}pkg cluster=${'$'}cid capacity=${'$'}cap"
  [ -n "${'$'}tc" ] && info="${'$'}info throttle_cnt=${'$'}tc (${'$'}tt ms)"
  printf '%s\tRO\t%s\n' "${'$'}c" "${'$'}info"
done
dump_f /sys/devices/system/cpu/eas/enable /proc/sys/kernel/sched_energy_aware /proc/sys/kernel/sched_bore /sys/kernel/sched_ext/*
for reg in /sys/class/regulator/regulator.*; do
  [ -d "${'$'}reg" ] || continue
  rn=$(cat "${'$'}reg/name" 2>/dev/null | tr '[:upper:]' '[:lower:]')
  case "${'$'}rn" in
    *vproc*|*vcore*|*vsram*|*vgpu*|*vdd_cx*|*vdd_mx*|*vdd_mm*|*apc*|*buck*|*cpu*|*gpu*|*mem*)
      uv=$(cat "${'$'}reg/microvolts" 2>/dev/null)
      mn=$(cat "${'$'}reg/min_microvolts" 2>/dev/null)
      mx=$(cat "${'$'}reg/max_microvolts" 2>/dev/null)
      st=$(cat "${'$'}reg/state" 2>/dev/null)
      printf '%s\tRO\tname=%s state=%s uV=%s (range=%s..%s)\n' "${'$'}reg" "${'$'}rn" "${'$'}st" "${'$'}uv" "${'$'}mn" "${'$'}mx"
    ;;
  esac
done
""".trimIndent(),

            "cpufreq_gov" to """
$helper
for pol in /sys/devices/system/cpu/cpufreq/policy*; do
  [ -d "${'$'}pol" ] || continue
  dump_f "${'$'}pol/affected_cpus" "${'$'}pol/scaling_governor" "${'$'}pol/scaling_available_governors" "${'$'}pol/scaling_min_freq" "${'$'}pol/scaling_max_freq" "${'$'}pol/cpuinfo_min_freq" "${'$'}pol/cpuinfo_max_freq" "${'$'}pol/scaling_available_frequencies"
  for gdir in "${'$'}pol/schedutil" "${'$'}pol/walt" "${'$'}pol/interactive" "${'$'}pol/schedhorizon" "${'$'}pol/scx"; do
    [ -d "${'$'}gdir" ] && dump_f "${'$'}gdir"/*
  done
done
""".trimIndent(),

            "sched_walt_uclamp" to """
$helper
dump_f /proc/sys/kernel/sched_* /proc/sys/walt/* /proc/sys/walt/input_boost/* /proc/sys/kernel/perf_cpu_time_max_percent /proc/sys/kernel/perf_event_paranoid /proc/sys/kernel/printk /proc/sys/kernel/hung_task_timeout_secs /proc/sys/kernel/nmi_watchdog /proc/sys/kernel/soft_watchdog /proc/sys/kernel/io_uring_disabled /proc/sys/kernel/timer_migration /proc/sys/kernel/randomize_va_space /sys/kernel/rcu_expedited /sys/kernel/rcu_normal /sys/module/workqueue/parameters/power_efficient /sys/kernel/debug/sched_features
for grp in /dev/cpuctl/top-app /dev/cpuctl/foreground /dev/cpuctl/background /dev/cpuctl/system-background /dev/cpuctl/camera-daemon /dev/cpuctl/restricted; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/cpu.uclamp.min" "${'$'}grp/cpu.uclamp.max" "${'$'}grp/cpu.uclamp.latency_sensitive" "${'$'}grp/cpu.shares"
done
for grp in /dev/stune/top-app /dev/stune/foreground /dev/stune/background /dev/stune/rt; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/schedtune.boost" "${'$'}grp/schedtune.prefer_idle" "${'$'}grp/schedtune.colocate"
done
for grp in /dev/cpuset/top-app /dev/cpuset/foreground /dev/cpuset/background /dev/cpuset/system-background /dev/cpuset/restricted /dev/cpuset/camera-daemon; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/cpus"
done
dump_f /sys/module/cpu_boost/parameters/* /sys/module/cpu_input_boost/parameters/* /sys/devices/system/cpu/cpu_boost/* /sys/module/msm_performance/parameters/* /sys/module/qcom_cpufreq_hw/parameters/* /sys/devices/system/cpu/cpu0/core_ctl/* /sys/devices/system/cpu/cpu4/core_ctl/* /sys/devices/system/cpu/cpu6/core_ctl/* /sys/devices/system/cpu/cpu7/core_ctl/*
""".trimIndent(),

            "cpuidle_lpm_powercap" to """
$helper
dump_f /sys/devices/system/cpu/cpuidle/current_driver /sys/devices/system/cpu/cpuidle/current_governor /sys/devices/system/cpu/cpuidle/available_governors /sys/module/lpm_levels/parameters/* /sys/power/mem_sleep /sys/power/state /sys/power/autosleep /sys/module/wakeup/parameters/*
for st in /sys/devices/system/cpu/cpu0/cpuidle/state*; do
  [ -d "${'$'}st" ] || continue
  n=$(cat "${'$'}st/name" 2>/dev/null)
  lat=$(cat "${'$'}st/latency" 2>/dev/null)
  dis=$(cat "${'$'}st/disable" 2>/dev/null)
  m="RO"; [ -w "${'$'}st/disable" ] && m="RW"
  printf '%s\t%s\tname=%s latency=%sus disable=%s\n' "${'$'}st" "${'$'}m" "${'$'}n" "${'$'}lat" "${'$'}dis"
done
for pc in /sys/devices/virtual/powercap/* /sys/devices/virtual/powercap/*/*; do
  [ -d "${'$'}pc" ] && dump_f "${'$'}pc/name" "${'$'}pc/enabled" "${'$'}pc/constraint_0_power_limit_uw" "${'$'}pc/max_energy_range_uj"
done
dz=$(dumpsys deviceidle enabled 2>/dev/null | tr '\r\n' ' ')
[ -n "${'$'}dz" ] && printf 'dumpsys:deviceidle/enabled\tRO\t%s\n' "${'$'}dz"
""".trimIndent(),

            "mtk_tuning" to """
$helper
dump_f /proc/ppm/enabled /proc/ppm/policy_status /proc/ppm/policy/hard_userlimit_cpu_freq /proc/ppm/policy/userlimit_cpu_freq /proc/ppm/policy/ut_fix_freq_idx /proc/ppm/policy/sysboost_cluster_freqidx /proc/cpufreq/cpufreq_power_mode /proc/cpufreq/cpufreq_cci_mode /proc/cpufreq/cpufreq_sched_disable /proc/cpufreq/cpufreq_debug /proc/gpufreq/gpufreq_opp_freq /proc/gpufreq/gpufreq_limited_thermal_ignore /proc/gpufreq/gpufreq_limited_oc_ignore /proc/gpufreq/gpufreq_limited_low_batt_volume_ignore /proc/gpufreq/gpufreq_limited_low_batt_volt_ignore /proc/gpufreq/gpufreq_power_limited /proc/gpufreqv2/fix_target_opp_index /proc/gpufreqv2/gpufreq_status /sys/module/ged/parameters/* /sys/kernel/ged/hal/* /sys/kernel/fpsgo/common/* /sys/kernel/fpsgo/fbt/* /sys/kernel/fpsgo/fstb/* /sys/kernel/fpsgo/composer/* /sys/module/mtk_fpsgo/parameters/* /sys/kernel/eara_thermal/* /sys/devices/platform/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/soc/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp
for sub in /proc/cm_mgr/* /proc/perfmgr/* /proc/perfmgr/boost_ctrl/* /proc/perfmgr/boost_ctrl/*/* /proc/perfmgr/tchbst/* /proc/perfmgr/tchbst/*/* /proc/mtk_lpm/*; do
  [ -f "${'$'}sub" ] && [ -r "${'$'}sub" ] || continue
  is_unsafe_node "${'$'}sub" && continue
  m="RO"; [ -w "${'$'}sub" ] && m="RW"
  v=$(safe_read "${'$'}sub" 220 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
  [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}sub" "${'$'}m" "${'$'}v"
done
""".trimIndent(),

            "qcom_mali_exynos_devfreq" to """
$helper
dump_f /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies /sys/class/kgsl/kgsl-3d0/gpu_clock_mhz /sys/class/kgsl/kgsl-3d0/min_clock_mhz /sys/class/kgsl/kgsl-3d0/max_clock_mhz /sys/class/kgsl/kgsl-3d0/max_gpuclk /sys/class/kgsl/kgsl-3d0/min_gpuclk /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/throttling /sys/class/kgsl/kgsl-3d0/bus_split /sys/class/kgsl/kgsl-3d0/force_bus_on /sys/class/kgsl/kgsl-3d0/force_clk_on /sys/class/kgsl/kgsl-3d0/force_rail_on /sys/class/kgsl/kgsl-3d0/force_no_nap /sys/class/kgsl/kgsl-3d0/idle_timer /sys/class/kgsl/kgsl-3d0/perfcounter /sys/class/kgsl/kgsl-3d0/popp /sys/class/kgsl/kgsl-3d0/max_pwrlevel /sys/class/kgsl/kgsl-3d0/min_pwrlevel /sys/class/kgsl/kgsl-3d0/default_pwrlevel /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel /sys/class/kgsl/kgsl-3d0/adrenoboost /sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/kgsl/kgsl-3d0/devfreq/available_governors /sys/class/kgsl/kgsl-3d0/devfreq/min_freq /sys/class/kgsl/kgsl-3d0/devfreq/max_freq /sys/module/adreno_idler/parameters/* /sys/module/simple_gpu_algorithm/parameters/* /sys/devices/system/cpu/bus_dcvs/*/*/min_freq /sys/devices/system/cpu/bus_dcvs/*/*/max_freq /sys/class/misc/mali0/device/power_policy /sys/class/misc/mali0/device/dvfs /sys/class/misc/mali0/device/js_ctx_scheduling_mode /sys/class/misc/mali0/device/dvfs_period /sys/class/misc/mali0/device/highspeed_clock /sys/class/misc/mali0/device/highspeed_load /sys/kernel/ems/* /sys/devices/platform/exynos-migov/*
for df in /sys/class/devfreq/*; do
  [ -d "${'$'}df" ] || continue
  dump_f "${'$'}df/governor" "${'$'}df/available_governors" "${'$'}df/min_freq" "${'$'}df/max_freq" "${'$'}df/cur_freq"
done
""".trimIndent(),

            "storage_io_ufs_crypto" to """
$helper
for blk in /sys/block/sda /sys/block/sdb /sys/block/sdc /sys/block/mmcblk0; do
  [ -d "${'$'}blk/queue" ] || continue
  dump_f "${'$'}blk/queue/scheduler" "${'$'}blk/queue/read_ahead_kb" "${'$'}blk/queue/nr_requests" "${'$'}blk/queue/max_sectors_kb" "${'$'}blk/queue/discard_max_bytes" "${'$'}blk/queue/iostats" "${'$'}blk/queue/add_random" "${'$'}blk/queue/rq_affinity" "${'$'}blk/queue/nomerges" "${'$'}blk/queue/rotational" "${'$'}blk/queue/write_cache" "${'$'}blk/device/queue_depth"
done
for ufs in /sys/devices/platform/bootdevice /sys/devices/platform/soc/*.ufshc /sys/bus/platform/devices/*.ufshc; do
  [ -d "${'$'}ufs" ] || continue
  dump_f "${'$'}ufs/clkscale_enable" "${'$'}ufs/clkgate_enable" "${'$'}ufs/auto_hibern8" "${'$'}ufs/wb_on" "${'$'}ufs/wb_cur_buf" "${'$'}ufs/rpm_lvl" "${'$'}ufs/spm_lvl" "${'$'}ufs/health_descriptor/life_time_estimation_a" "${'$'}ufs/health_descriptor/life_time_estimation_b" "${'$'}ufs/health_descriptor/eol_info"
done
for f2 in /sys/fs/f2fs/*; do
  [ -d "${'$'}f2" ] || continue
  dump_f "${'$'}f2/gc_urgent" "${'$'}f2/gc_urgent_sleep_time" "${'$'}f2/gc_min_sleep_time" "${'$'}f2/gc_max_sleep_time" "${'$'}f2/discard_granularity" "${'$'}f2/ram_thresh" "${'$'}f2/min_fsync_blocks" "${'$'}f2/iostat_enable"
done
for e4 in /sys/fs/ext4/*; do
  [ -d "${'$'}e4" ] || continue
  dump_f "${'$'}e4/inode_readahead_blks" "${'$'}e4/max_writeback_mb_bump"
done
for dm in /sys/block/dm-*; do
  [ -d "${'$'}dm/dm" ] || continue
  n=$(cat "${'$'}dm/dm/name" 2>/dev/null)
  r=$(cat "${'$'}dm/queue/read_ahead_kb" 2>/dev/null)
  [ -n "${'$'}n" ] && printf '%s/dm\tRO\tname=%s read_ahead_kb=%s\n' "${'$'}dm" "${'$'}n" "${'$'}r"
done
dmnt=$(grep ' /data ' /proc/mounts 2>/dev/null | head -n 1)
[ -n "${'$'}dmnt" ] && printf '/proc/mounts:/data\tRO\t%s\n' "${'$'}dmnt"
if [ -r /proc/crypto ]; then
  awk '/^name[[:space:]]*:/{n=${'$'}3} /^driver[[:space:]]*:/{d=${'$'}3} /^type[[:space:]]*:/{t=${'$'}3; if (d ~ /ice|ufs|ce|caam|crypto|aes|arm64/) printf "/proc/crypto:%s\tRO\tdriver=%s type=%s\n", n, d, t}' /proc/crypto 2>/dev/null | head -n 20
fi
""".trimIndent(),

            "network_tcp_wifi" to """
$helper
dump_f /proc/sys/net/ipv4/tcp_congestion_control /proc/sys/net/ipv4/tcp_available_congestion_control /proc/sys/net/ipv4/tcp_fastopen /proc/sys/net/ipv4/tcp_ecn /proc/sys/net/ipv4/tcp_low_latency /proc/sys/net/ipv4/tcp_timestamps /proc/sys/net/ipv4/tcp_sack /proc/sys/net/ipv4/tcp_tw_reuse /proc/sys/net/ipv4/tcp_rmem /proc/sys/net/ipv4/tcp_wmem /proc/sys/net/ipv4/tcp_slow_start_after_idle /proc/sys/net/core/default_qdisc /proc/sys/net/core/rmem_max /proc/sys/net/core/wmem_max /proc/sys/net/core/rmem_default /proc/sys/net/core/wmem_default /proc/sys/net/core/netdev_max_backlog /sys/module/wlan/parameters/* /sys/module/qca_cld3_wlan/parameters/* /sys/module/mtk_wmt_drv/parameters/*
for wcfg in /vendor/firmware/wifi.cfg /vendor/etc/wifi/WCNSS_qcom_cfg.ini; do
  [ -r "${'$'}wcfg" ] || continue
  flags=$(grep -E '^(gChannelBondingMode|gEnableBmps|gEnableImps|gEnableSuspend|BandWidth|TxPwr)' "${'$'}wcfg" 2>/dev/null | head -n 12 | tr '\r\n' ' ; ')
  printf '%s\tRO\texists (%s)\n' "${'$'}wcfg" "${'$'}{flags:-readable}"
done
""".trimIndent(),

            "power_supply_full" to """
$helper
for psu in /sys/class/power_supply/*; do
  [ -d "${'$'}psu" ] || continue
  for attr in "${'$'}psu"/*; do
    [ -f "${'$'}attr" ] && [ -r "${'$'}attr" ] || continue
    is_unsafe_node "${'$'}attr" && continue
    m="RO"; [ -w "${'$'}attr" ] && m="RW"
    v=$(safe_read "${'$'}attr" 200 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}attr" "${'$'}m" "${'$'}v"
  done
done
""".trimIndent(),

            "qcom_pmic_votables" to """
$helper
if [ -d /sys/kernel/debug/pmic-votable ]; then
  for vd in /sys/kernel/debug/pmic-votable/*; do
    [ -f "${'$'}vd/status" ] && [ -r "${'$'}vd/status" ] || continue
    v=$(safe_read "${'$'}vd/status" 360 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s/status\tRO\t%s\n' "${'$'}vd" "${'$'}v"
  done
fi
dump_f /sys/module/qti_battery_charger/parameters/* /sys/module/qpnp_smb5/parameters/* /sys/module/smb139x/parameters/* /sys/module/smb_lib/parameters/* /sys/module/mmi_charger/parameters/* /sys/class/thermal/thermal_message/*
""".trimIndent(),

            "hyper_charge_deep" to """
$helper
for cd in /sys/class/*; do
  [ -d "${'$'}cd" ] || continue
  bn=$(basename "${'$'}cd" | tr '[:upper:]' '[:lower:]')
  [ "${'$'}bn" = "power_supply" ] && continue
  case "${'$'}bn" in
    *chg*|*charge*|*batt*|*vooc*|*ufcs*|*pps*|*typec*|*asuslib*|*nubia*|*hw_power*|*cms*|*tran*|*mi_chg*|*xm_chg*|*gauge*)
      dump_dir "${'$'}cd" 35
      for sub in "${'$'}cd"/*; do
        [ -d "${'$'}sub" ] && dump_dir "${'$'}sub" 35
      done
    ;;
  esac
done
for kd in /sys/kernel/* /proc/*; do
  [ -d "${'$'}kd" ] || continue
  bn=$(basename "${'$'}kd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *chg*|*charge*|*batt*|*vooc*|*nubia*|*tran*)
      dump_dir "${'$'}kd" 35
    ;;
  esac
done
dump_f /sys/devices/platform/charger/* /sys/devices/platform/mt-battery/*
for pd in /sys/devices/platform/* /sys/devices/platform/soc/*; do
  [ -d "${'$'}pd" ] || continue
  bn=$(basename "${'$'}pd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *charger*|*pmic_glink*|*vooc*|*ufcs*|*smb*|*mi_chg*|*gauge*)
      dump_dir "${'$'}pd" 35
    ;;
  esac
done
for i2cd in /sys/bus/i2c/devices/*; do
  [ -d "${'$'}i2cd" ] || continue
  nm=$(cat "${'$'}i2cd/name" 2>/dev/null | tr '[:upper:]' '[:lower:]')
  case "${'$'}nm" in
    *chg*|*charger*|*rt94*|*rt97*|*mt637*|*mt636*|*bq25*|*sc85*|*sgm41*|*ln8000*|*ln841*|*nu21*|*smb*|*tcpc*|*type_c*|*fusb*|*hl713*|*upm6*|*cp_*|*vooc*|*ufcs*)
      printf '%s/name\tRO\t%s\n' "${'$'}i2cd" "${'$'}nm"
      dump_dir "${'$'}i2cd" 35
    ;;
  esac
done
""".trimIndent(),

            "thermal_deep_hwmon" to """
$helper
# 1. Thermal Zones with ALL trip points (0..7) + IPA PID + emul_temp RW check
for tz in /sys/class/thermal/thermal_zone*; do
  [ -d "${'$'}tz" ] || continue
  t=$(cat "${'$'}tz/type" 2>/dev/null)
  [ -n "${'$'}t" ] || continue
  m=$(cat "${'$'}tz/mode" 2>/dev/null)
  p=$(cat "${'$'}tz/policy" 2>/dev/null)
  tmp=$(cat "${'$'}tz/temp" 2>/dev/null)
  trips=""
  for i in 0 1 2 3 4 5 6 7; do
    tp=$(cat "${'$'}tz/trip_point_${'$'}i_temp" 2>/dev/null)
    [ -n "${'$'}tp" ] || break
    tt=$(cat "${'$'}tz/trip_point_${'$'}i_type" 2>/dev/null)
    trips="${'$'}trips t${'$'}i(${'$'}{tt:-?})=${'$'}tp"
  done
  ipa=""
  sp=$(cat "${'$'}tz/sustainable_power" 2>/dev/null)
  kpo=$(cat "${'$'}tz/k_po" 2>/dev/null)
  [ -n "${'$'}sp" ] && ipa=" sp=${'$'}sp k_po=${'$'}kpo"
  w="RO"; { [ -w "${'$'}tz/mode" ] || [ -w "${'$'}tz/emul_temp" ]; } && w="RW"
  printf '%s\t%s\ttype=%s mode=%s policy=%s temp=%s%s%s\n' "${'$'}tz" "${'$'}w" "${'$'}t" "${'$'}m" "${'$'}p" "${'$'}tmp" "${'$'}trips" "${'$'}ipa"
done
# 2. Cooling Actuators
for cd in /sys/class/thermal/cooling_device*; do
  [ -d "${'$'}cd" ] || continue
  t=$(cat "${'$'}cd/type" 2>/dev/null)
  cur=$(cat "${'$'}cd/cur_state" 2>/dev/null)
  mx=$(cat "${'$'}cd/max_state" 2>/dev/null)
  w="RO"; [ -w "${'$'}cd/cur_state" ] && w="RW"
  [ -n "${'$'}t" ] && printf '%s\t%s\ttype=%s cur=%s max=%s\n' "${'$'}cd" "${'$'}w" "${'$'}t" "${'$'}cur" "${'$'}mx"
done
# 3. hwmon & IIO Die/Board/Charger NTC Temps (Critical for Hyper Charge)
for hw in /sys/class/hwmon/hwmon* /sys/bus/iio/devices/iio:device*; do
  [ -d "${'$'}hw" ] || continue
  nm=$(cat "${'$'}hw/name" 2>/dev/null)
  [ -n "${'$'}nm" ] && printf '%s/name\tRO\t%s\n' "${'$'}hw" "${'$'}nm"
  dump_f "${'$'}hw"/temp* "${'$'}hw"/in_temp*
done
# 4. MTK Thermal /proc/driver/thermal & /proc/mtktz + QCOM BCL / msm_thermal
for th in /proc/driver/thermal/* /proc/mtktz/* /sys/module/msm_thermal/parameters/* /sys/kernel/msm_thermal/* /sys/module/bcl_soc/parameters/* /sys/devices/platform/soc/*bcl*/*; do
  [ -f "${'$'}th" ] && [ -r "${'$'}th" ] || continue
  is_unsafe_node "${'$'}th" && continue
  w="RO"; [ -w "${'$'}th" ] && w="RW"
  v=$(safe_read "${'$'}th" 200 | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
  [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}th" "${'$'}w" "${'$'}v"
done
# 5. Android ThermalService OS status & HAL VINTF
dumpsys thermalservice 2>/dev/null | grep -iE 'ThermalStatus|Headroom|Temperature\{|CoolingDevice\{|HAL' | head -n 35 | while read -r l; do
  [ -n "${'$'}l" ] && printf 'dumpsys:thermalservice\tRO\t%s\n' "${'$'}l"
done
grep -iE 'android\.hardware\.(power|thermal)' /vendor/etc/vintf/manifest*.xml /vendor/etc/vintf/manifest/*.xml 2>/dev/null | head -n 16 | while read -r l; do
  hl=$(echo "${'$'}l" | tr -d ' \t\r\n' | head -c 180)
  [ -n "${'$'}hl" ] && printf 'vintf:hal\tRO\t%s\n' "${'$'}hl"
done
""".trimIndent(),

            "display_touch_haptic_sf" to """
$helper
# Dynamic Touch & Display Discovery
for td in /proc/*touch* /proc/driver/tp* /sys/class/touch* /sys/devices/virtual/touch* /sys/devices/virtual/sec/tsp /sys/devices/platform/*touch*; do
  if [ -f "${'$'}td" ]; then
    dump_f "${'$'}td"
  elif [ -d "${'$'}td" ]; then
    dump_dir "${'$'}td" 25
  fi
done
for dd in /sys/class/leds/lcd-backlight /sys/class/backlight/* /sys/devices/platform/kcal_ctrl.0 /sys/class/mi_display/disp-DSI-0 /sys/kernel/oplus_display /sys/class/drm/card0-DSI-1; do
  [ -d "${'$'}dd" ] && dump_dir "${'$'}dd" 25
done
dump_f /proc/mtk_disp* /proc/mtk_fb* /sys/class/leds/vibrator/vmax_mv /sys/class/leds/vibrator/gain /sys/class/leds/vibrator/f0 /sys/class/leds/vibrator/rtp /sys/class/leds/vibrator/duration
dumpsys SurfaceFlinger 2>/dev/null | grep -iE 'app phase|sf phase|VSYNC|refresh-rate|HWC|activeConfig|wide-color' | head -n 14 | while read -r l; do
  [ -n "${'$'}l" ] && printf 'dumpsys:SurfaceFlinger\tRO\t%s\n' "${'$'}l"
done
dumpsys game 2>/dev/null | head -n 20 | while read -r l; do
  [ -n "${'$'}l" ] && printf 'dumpsys:game\tRO\t%s\n' "${'$'}l"
done
""".trimIndent(),

            "irq_affinity" to """
grep -iE 'kgsl|mali|ged|ufs|mmc|touch|nvt|goodix|ilitek|ft5x|wlan|wifi' /proc/interrupts 2>/dev/null | head -n 30 | while read -r line; do
  irq=$(echo "${'$'}line" | awk -F: '{print ${'$'}1}' | tr -d ' ')
  name=$(echo "${'$'}line" | awk '{print ${'$'}NF}')
  aff=$(cat "/proc/irq/${'$'}irq/smp_affinity_list" 2>/dev/null)
  m="RO"; [ -w "/proc/irq/${'$'}irq/smp_affinity_list" ] && m="RW"
  [ -n "${'$'}aff" ] && printf '/proc/irq/%s/smp_affinity_list\t%s\t%s (cpus=%s)\n' "${'$'}irq" "${'$'}m" "${'$'}name" "${'$'}aff"
done
""".trimIndent(),

            "adaptive_props_services" to """
# Comprehensive Tuning, Thermal, Charging, Perf, Render, Audio, ART, Radio Props
getprop 2>/dev/null | grep -iE '^\[(debug\.(sf|hwui|egl|gralloc|renderengine)\.|ro\.(surface_flinger|hwui|lmk|vendor\.(qti|mtk|perf|thermal|gpu|oplus|mi|tran)|charger|vulkan)\.|persist\.(sys\.(perf|lmk|ui|chg|sf|game|tran)|vendor\.(chg|thermal|perf|qti\.inputopts|mi\.|oplus\.|mtk_pe|radio)|device_config\.runtime_native|graphics\.)|vendor\.(perf\.|chg\.|thermal\.|audio\.)|dalvik\.vm\.|pm\.dexopt\.|ro\.iorapd\.|aaudio\.|init\.svc\..*(thermal|perf|power|fps|game|ged|ppm|charg))' | head -n 180 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
if [ -r /proc/asound/pcm ]; then
  head -n 16 /proc/asound/pcm 2>/dev/null | while read -r l; do
    [ -n "${'$'}l" ] && printf '/proc/asound/pcm\tRO\t%s\n' "${'$'}l"
  done
fi
for k in window_animation_scale transition_animation_scale animator_duration_scale cached_apps_freezer ram_expand_size adaptive_battery_management_enabled low_power; do
  v=$(settings get global "${'$'}k" 2>/dev/null)
  [ -n "${'$'}v" ] && [ "${'$'}v" != "null" ] && printf 'settings:global/%s\tRW\t%s\n' "${'$'}k" "${'$'}v"
done
for k in peak_refresh_rate min_refresh_rate; do
  v=$(settings get system "${'$'}k" 2>/dev/null)
  [ -n "${'$'}v" ] && [ "${'$'}v" != "null" ] && printf 'settings:system/%s\tRW\t%s\n' "${'$'}k" "${'$'}v"
done
for ns in runtime_native activity_manager game_overlay lmkd; do
  device_config list "${'$'}ns" 2>/dev/null | head -n 18 | while read -r dc; do
    [ -n "${'$'}dc" ] && printf 'device_config:%s/%s\tRW\t%s\n' "${'$'}ns" "${'$'}{dc%%=*}" "${'$'}{dc#*=}"
  done
done
""".trimIndent(),

            "vendor_tuning_configs" to """
for cfg in /vendor/etc/thermal* /vendor/etc/.tp/* /odm/etc/thermal* /vendor/etc/powerhint* /vendor/etc/perf/* /vendor/etc/mtk_power_applist.xml /vendor/etc/power_app_cfg.xml /vendor/etc/powerscntbl.xml /vendor/etc/powercontable.xml; do
  [ -f "${'$'}cfg" ] || continue
  sz=$(wc -c < "${'$'}cfg" 2>/dev/null | tr -d ' ')
  snip=$(grep -ivE '^[[:space:]]*(#|<!--|${'$'})' "${'$'}cfg" 2>/dev/null | head -n 4 | tr '\r\n' ' ; ' | head -c 200)
  printf '%s\tRO\t%s bytes | %s\n' "${'$'}cfg" "${'$'}{sz:-?}" "${'$'}{snip:-binary/empty}"
done
""".trimIndent(),

            "adaptive_kernel_radar" to """
$helper
# Layer 2 Auto-Discovery Radar: surfaces any custom/vendor/future-SoC tuning dirs automatically
for kd in /sys/kernel/*; do
  [ -d "${'$'}kd" ] || continue
  bn=$(basename "${'$'}kd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    debug|tracing|slab|iommu_groups|irq|cgroup|btf|config|security|boot_params|notes|software_nodes|livepatch|kexec*|vmcore*) continue ;;
  esac
  dump_dir "${'$'}kd" 25
  for sub in "${'$'}kd"/*; do
    [ -d "${'$'}sub" ] && dump_dir "${'$'}sub" 20
  done
done
for pd in /proc/*; do
  [ -d "${'$'}pd" ] || continue
  bn=$(basename "${'$'}pd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *ppm*|*cpufreq*|*gpufreq*|*ged*|*perfmgr*|*cm_mgr*|*mtk*|*tz*|*thermal*|*chg*|*batt*|*touch*|*tp_*|*disp*|*game*|*sched*|*walt*|*boost*|*lpm*|*tran*)
      dump_dir "${'$'}pd" 30
    ;;
  esac
done
for md in /sys/module/*; do
  [ -d "${'$'}md/parameters" ] || continue
  bn=$(basename "${'$'}md" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *therm*|*bcl*|*chg*|*charger*|*smb*|*fg*|*gauge*|*ged*|*fpsgo*|*ppm*|*walt*|*sched*|*boost*|*cpu*|*gpu*|*kgsl*|*mali*|*zram*|*zswap*|*lowmemory*|*workqueue*|*wakeup*|*wlan*|*touch*|*disp*|*lpm*|*vib*)
      dump_dir "${'$'}md/parameters" 25
    ;;
  esac
done
""".trimIndent(),

            "active_root_modules" to """
for mod in /data/adb/modules/*; do
  [ -d "${'$'}mod" ] || continue
  [ -f "${'$'}mod/disable" ] && continue
  [ -f "${'$'}mod/remove" ] && continue
  id=$(basename "${'$'}mod")
  nm=$(grep -m1 '^name=' "${'$'}mod/module.prop" 2>/dev/null | cut -d= -f2-)
  ver=$(grep -m1 '^version=' "${'$'}mod/module.prop" 2>/dev/null | cut -d= -f2-)
  printf '/data/adb/modules/%s\tRO\t%s (%s)\n' "${'$'}id" "${'$'}{nm:-${'$'}id}" "${'$'}{ver:-?}"
done
""".trimIndent()
        )

        val raw = DeviceInfoShell.execBatch(sections)

        val meta = listOf(
            "kernel_build_caps" to "Kernel Build Capability Flags & Security LSM",
            "mglru_mm" to "MGLRU, THP, KSM, CMA & Buddyinfo Fragmentation",
            "vm_zram_zswap" to "VM Sysctl, ZRAM, ZSWAP & Swaps",
            "lmkd_memcg_props" to "LMKD PSI Thresholds, Memcg & Blkio",
            "cpu_topology_opp" to "CPU Topology, EAS Capacity, Throttle Counters & Core Regulators",
            "cpufreq_gov" to "CPUFreq Policies & Governor Tunables",
            "sched_walt_uclamp" to "Scheduler, Modern WALT, UCLAMP, SchedTune, CPUSet, RCU & Watchdogs",
            "cpuidle_lpm_powercap" to "CPUIdle, LPM, Powercap, Suspend, Wakelock Blockers & Doze",
            "mtk_tuning" to "MediaTek Deep Tuning (PPM, CPUFreq, perfmgr, cm_mgr, DVFSRC, FPSGO, GED, EARA)",
            "qcom_mali_exynos_devfreq" to "Qualcomm KGSL/Bus-DCVS, ARM Mali, Exynos/EMS & Devfreq Buses",
            "storage_io_ufs_crypto" to "Storage Block I/O, UFS, F2FS/EXT4, dm-verity, Inline Crypto & /data Flags",
            "network_tcp_wifi" to "Network, TCP Stack & Wi-Fi Low-Latency Configs",
            "power_supply_full" to "Power Supply Full Sysfs Matrix (/sys/class/power_supply/*)",
            "qcom_pmic_votables" to "Qualcomm PMIC Votables (FCC/USB_ICL/FV/Thermal) & SMB/Glink",
            "hyper_charge_deep" to "Universal Dynamic OEM Hyper Charge, AICR, Gauge & I2C Charge Pump Discovery",
            "thermal_deep_hwmon" to "Thermal Zones (All Trips + IPA), Cooling Actuators, hwmon/IIO Die Temps, BCL & ThermalService",
            "display_touch_haptic_sf" to "Dynamic Display/Touch/Game-Touch Discovery, Haptic, SurfaceFlinger & GameMode",
            "irq_affinity" to "IRQ Affinity Map (GPU, Touch, UFS, Wi-Fi)",
            "adaptive_props_services" to "Android Tuning Props, device_config Namespaces, ALSA PCM & System Settings",
            "vendor_tuning_configs" to "Vendor Thermal & PowerHAL Hint Configs (/vendor/etc/thermal*, powerhint, perf)",
            "adaptive_kernel_radar" to "Adaptive Kernel/Proc/Module Auto-Discovery Radar (Custom & Future SoC Knobs)",
            "active_root_modules" to "Active Root Modules (Conflict Audit)"
        )

        // Cross-section deduplication: structured sections keep ownership of known paths,
        // while the Adaptive Radar surfaces ONLY newly discovered custom/OEM paths!
        val globalSeenPaths = HashSet<String>(512)
        return meta.mapNotNull { (key, title) ->
            val lines = raw[key].orEmpty()
            val entries = lines.mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size >= 3) {
                    val p = parts[0].trim()
                    val mode = parts[1].trim()
                    val v = parts.subList(2, parts.size).joinToString(" ").trim()
                    if (p.isNotEmpty() && v.isNotEmpty()) KernelTuningEntry(p, v, mode) else null
                } else null
            }.filter { entry ->
                val dedupKey = if (entry.path == "/proc/buddyinfo" || entry.path == "/proc/asound/pcm" ||
                    entry.path == "dumpsys:thermalservice" || entry.path == "dumpsys:SurfaceFlinger" ||
                    entry.path == "dumpsys:game" || entry.path == "vintf:hal"
                ) {
                    entry.path + "|" + entry.value
                } else {
                    entry.path
                }
                globalSeenPaths.add(dedupKey)
            }
            if (entries.isEmpty()) null else KernelTuningSection(key, title, entries)
        }
    }
}
