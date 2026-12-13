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
 * Complete 24-point Lynx Kernel Tuning & Sysfs/Proc Reference Dumper.
 * Captures exact existing paths, RW/RO writability flags, and live values across
 * MGLRU, VM, ZRAM/ZSWAP, LMKD, CPU Topology/EAS/SCX/BORE, CPUFreq/Governors,
 * Scheduler/UCLAMP/RCU, CPUIdle/LPM/Wakelock Blockers, MTK PPM/FPSGO/GED/DVFSRC,
 * QCOM KGSL/Bus-DCVS/Devfreq, Exynos/Tensor/Mali/Unisoc, Block I/O/UFS/F2FS/EXT4,
 * Network/TCP/Wi-Fi, Charging/PD/Bypass, Thermal Zones/Cooling/HALs,
 * Display/Touch/Haptic/SurfaceFlinger, IRQ Affinity, ART/Audio/Settings, & Active Root Modules.
 */
object KernelTuningDumpProbe {

    fun probeAll(): List<KernelTuningSection> {
        val helper = """
dump_f() {
  for p in "$@"; do
    [ -f "${'$'}p" ] && [ -r "${'$'}p" ] || continue
    m="RO"; [ -w "${'$'}p" ] && m="RW"
    v=$(head -c 260 "${'$'}p" 2>/dev/null | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}p" "${'$'}m" "${'$'}v"
  done
}
"""
        val sections = linkedMapOf(
            "kernel_build_caps" to """
if [ -r /proc/config.gz ]; then
  gzip -dc /proc/config.gz 2>/dev/null | grep -E '^(CONFIG_LRU_GEN|CONFIG_ZRAM|CONFIG_ZSWAP|CONFIG_TCP_CONG_BBR|CONFIG_HZ=|CONFIG_PREEMPT|CONFIG_UCLAMP_TASK|CONFIG_ENERGY_MODEL|CONFIG_SCHED_WALT|CONFIG_SCHED_CLASS_EXT|CONFIG_LTO_CLANG|CONFIG_CFI_CLANG|CONFIG_EROFS_FS|CONFIG_F2FS_FS|CONFIG_KSU|CONFIG_SUSFS)' | head -n 60 | sed 's/^/kconfig:/; s/=/\tRO\t/'
fi
""".trimIndent(),

            "mglru_mm" to """
$helper
dump_f /sys/kernel/mm/lru_gen/* /sys/kernel/mm/transparent_hugepage/enabled /sys/kernel/mm/transparent_hugepage/defrag /sys/kernel/mm/transparent_hugepage/shmem_enabled /sys/kernel/mm/ksm/run /sys/kernel/mm/ksm/pages_to_scan /sys/kernel/mm/ksm/sleep_millisecs /sys/kernel/mm/swap/*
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

            "lmkd_props" to """
getprop 2>/dev/null | grep -E '^\[(ro\.lmk\.|persist\.lmk\.)' | head -n 50 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
""".trimIndent(),

            "cpu_topology_eas" to """
$helper
for c in /sys/devices/system/cpu/cpu[0-9]*; do
  [ -d "${'$'}c/topology" ] || continue
  cid=$(cat "${'$'}c/topology/cluster_id" 2>/dev/null)
  pkg=$(cat "${'$'}c/topology/physical_package_id" 2>/dev/null)
  cap=$(cat "${'$'}c/cpu_capacity" 2>/dev/null)
  printf '%s\tRO\tpkg=%s cluster=%s capacity=%s\n' "${'$'}c" "${'$'}pkg" "${'$'}cid" "${'$'}cap"
done
dump_f /sys/devices/system/cpu/eas/enable /proc/sys/kernel/sched_energy_aware /proc/sys/kernel/sched_bore /sys/kernel/sched_ext/*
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

            "sched_uclamp_boost" to """
$helper
dump_f /proc/sys/kernel/sched_* /proc/sys/kernel/perf_cpu_time_max_percent /proc/sys/kernel/perf_event_paranoid /proc/sys/kernel/printk /proc/sys/kernel/hung_task_timeout_secs /sys/kernel/rcu_expedited /sys/kernel/rcu_normal /sys/module/workqueue/parameters/power_efficient /sys/kernel/debug/sched_features
for grp in /dev/cpuctl/top-app /dev/cpuctl/foreground /dev/cpuctl/background /dev/cpuctl/system-background /dev/cpuctl/camera-daemon /dev/cpuctl/restricted; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/cpu.uclamp.min" "${'$'}grp/cpu.uclamp.max" "${'$'}grp/cpu.uclamp.latency_sensitive" "${'$'}grp/cpu.shares"
done
for grp in /dev/stune/top-app /dev/stune/foreground /dev/stune/background /dev/stune/rt; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/schedtune.boost" "${'$'}grp/schedtune.prefer_idle" "${'$'}grp/schedtune.colocate"
done
for grp in /dev/cpuset/top-app /dev/cpuset/foreground /dev/cpuset/background /dev/cpuset/system-background /dev/cpuset/restricted /dev/cpuset/camera-daemon; do
  [ -d "${'$'}grp" ] && dump_f "${'$'}grp/cpus"
done
dump_f /sys/module/cpu_boost/parameters/* /sys/devices/system/cpu/cpu_boost/* /sys/module/msm_performance/parameters/* /sys/devices/system/cpu/cpu0/core_ctl/* /sys/devices/system/cpu/cpu4/core_ctl/* /sys/devices/system/cpu/cpu6/core_ctl/* /sys/devices/system/cpu/cpu7/core_ctl/*
""".trimIndent(),

            "cpuidle_lpm_suspend" to """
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
dz=$(dumpsys deviceidle enabled 2>/dev/null | tr '\r\n' ' ')
[ -n "${'$'}dz" ] && printf 'dumpsys:deviceidle/enabled\tRO\t%s\n' "${'$'}dz"
""".trimIndent(),

            "mtk_tuning" to """
$helper
dump_f /proc/ppm/enabled /proc/ppm/policy_status /proc/ppm/policy/hard_userlimit_cpu_freq /proc/ppm/policy/userlimit_cpu_freq /proc/ppm/policy/ut_fix_freq_idx /proc/ppm/policy/sysboost_cluster_freqidx /proc/cpufreq/cpufreq_power_mode /proc/cpufreq/cpufreq_cci_mode /proc/cpufreq/cpufreq_sched_disable /proc/cpufreq/cpufreq_debug /proc/gpufreq/gpufreq_opp_freq /proc/gpufreq/gpufreq_limited_thermal_ignore /proc/gpufreq/gpufreq_limited_oc_ignore /proc/gpufreq/gpufreq_limited_low_batt_volume_ignore /proc/gpufreq/gpufreq_limited_low_batt_volt_ignore /proc/gpufreq/gpufreq_power_limited /proc/gpufreqv2/fix_target_opp_index /proc/gpufreqv2/gpufreq_status /sys/module/ged/parameters/* /sys/kernel/ged/hal/* /sys/kernel/fpsgo/common/fpsgo_enable /sys/kernel/fpsgo/fbt/* /sys/kernel/fpsgo/fstb/* /sys/kernel/fpsgo/composer/* /sys/module/mtk_fpsgo/parameters/* /sys/kernel/eara_thermal/* /sys/devices/platform/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/soc/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp
""".trimIndent(),

            "qcom_mali_exynos_devfreq" to """
$helper
dump_f /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies /sys/class/kgsl/kgsl-3d0/gpu_clock_mhz /sys/class/kgsl/kgsl-3d0/min_clock_mhz /sys/class/kgsl/kgsl-3d0/max_clock_mhz /sys/class/kgsl/kgsl-3d0/max_gpuclk /sys/class/kgsl/kgsl-3d0/min_gpuclk /sys/class/kgsl/kgsl-3d0/throttling /sys/class/kgsl/kgsl-3d0/bus_split /sys/class/kgsl/kgsl-3d0/force_bus_on /sys/class/kgsl/kgsl-3d0/force_clk_on /sys/class/kgsl/kgsl-3d0/force_rail_on /sys/class/kgsl/kgsl-3d0/force_no_nap /sys/class/kgsl/kgsl-3d0/idle_timer /sys/class/kgsl/kgsl-3d0/perfcounter /sys/class/kgsl/kgsl-3d0/popp /sys/class/kgsl/kgsl-3d0/max_pwrlevel /sys/class/kgsl/kgsl-3d0/min_pwrlevel /sys/class/kgsl/kgsl-3d0/default_pwrlevel /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel /sys/class/kgsl/kgsl-3d0/adrenoboost /sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/kgsl/kgsl-3d0/devfreq/available_governors /sys/class/kgsl/kgsl-3d0/devfreq/min_freq /sys/class/kgsl/kgsl-3d0/devfreq/max_freq /sys/module/adreno_idler/parameters/* /sys/module/simple_gpu_algorithm/parameters/* /sys/devices/system/cpu/bus_dcvs/*/*/min_freq /sys/devices/system/cpu/bus_dcvs/*/*/max_freq /sys/class/misc/mali0/device/power_policy /sys/class/misc/mali0/device/dvfs /sys/class/misc/mali0/device/js_ctx_scheduling_mode /sys/class/misc/mali0/device/dvfs_period /sys/class/misc/mali0/device/highspeed_clock /sys/class/misc/mali0/device/highspeed_load /sys/kernel/ems/* /sys/devices/platform/exynos-migov/*
for df in /sys/class/devfreq/*; do
  [ -d "${'$'}df" ] || continue
  dump_f "${'$'}df/governor" "${'$'}df/available_governors" "${'$'}df/min_freq" "${'$'}df/max_freq" "${'$'}df/cur_freq"
done
""".trimIndent(),

            "storage_io_ufs_fs" to """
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
dmnt=$(grep ' /data ' /proc/mounts 2>/dev/null | head -n 1)
[ -n "${'$'}dmnt" ] && printf '/proc/mounts:/data\tRO\t%s\n' "${'$'}dmnt"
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
    bn=$(basename "${'$'}attr")
    case "${'$'}bn" in uevent|type|device|subsystem|power|wakeup*) [ "${'$'}bn" != "type" ] && continue ;; esac
    m="RO"; [ -w "${'$'}attr" ] && m="RW"
    v=$(head -c 200 "${'$'}attr" 2>/dev/null | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}attr" "${'$'}m" "${'$'}v"
  done
done
""".trimIndent(),

            "qcom_pmic_votables" to """
$helper
if [ -d /sys/kernel/debug/pmic-votable ]; then
  for vd in /sys/kernel/debug/pmic-votable/*; do
    [ -f "${'$'}vd/status" ] && [ -r "${'$'}vd/status" ] || continue
    v=$(head -c 360 "${'$'}vd/status" 2>/dev/null | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s/status\tRO\t%s\n' "${'$'}vd" "${'$'}v"
  done
fi
dump_f /sys/module/qti_battery_charger/parameters/* /sys/module/qpnp_smb5/parameters/* /sys/module/smb139x/parameters/* /sys/module/smb_lib/parameters/* /sys/module/mmi_charger/parameters/* /sys/class/thermal/thermal_message/*
""".trimIndent(),

            "hyper_charge_deep" to """
$helper
dump_dir_safe() {
  local d="${'$'}1"
  local cnt=0
  for f in "${'$'}d"/*; do
    [ -f "${'$'}f" ] && [ -r "${'$'}f" ] || continue
    local bn=$(basename "${'$'}f")
    case "${'$'}bn" in uevent|modalias|driver|subsystem|power|of_node|wakeup*|device|wait) continue ;; esac
    local m="RO"; [ -w "${'$'}f" ] && m="RW"
    local v=$(head -c 220 "${'$'}f" 2>/dev/null | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}f" "${'$'}m" "${'$'}v"
    cnt=$((cnt + 1))
    [ "${'$'}cnt" -ge 35 ] && break
  done
}
# 1. Dynamic /sys/class/* OEM & Charging Discovery (QCOM, Xiaomi, OPPO/OnePlus, Vivo, ASUS, Huawei/Honor, Transsion, USB-C)
for cd in /sys/class/*; do
  [ -d "${'$'}cd" ] || continue
  bn=$(basename "${'$'}cd" | tr '[:upper:]' '[:lower:]')
  [ "${'$'}bn" = "power_supply" ] && continue
  case "${'$'}bn" in
    *chg*|*charge*|*batt*|*vooc*|*ufcs*|*pps*|*typec*|*asuslib*|*nubia*|*hw_power*|*cms*|*tran*|*mi_chg*|*xm_chg*)
      dump_dir_safe "${'$'}cd"
      for sub in "${'$'}cd"/*; do
        [ -d "${'$'}sub" ] && dump_dir_safe "${'$'}sub"
      done
    ;;
  esac
done
# 2. Dynamic /sys/kernel/* & /proc/* Charging / BCCT / OEM Discovery
for kd in /sys/kernel/* /proc/*; do
  [ -d "${'$'}kd" ] || continue
  bn=$(basename "${'$'}kd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *chg*|*charge*|*batt*|*vooc*|*nubia*|*tran*)
      dump_dir_safe "${'$'}kd"
    ;;
  esac
done
dump_f /proc/driver/thermal/clbcct* /proc/driver/thermal/clatm* /sys/devices/platform/charger/* /sys/devices/platform/mt-battery/*
# 3. Dynamic Platform Charging & PMIC Glink / SMB / Charge Pump Discovery
for pd in /sys/devices/platform/* /sys/devices/platform/soc/*; do
  [ -d "${'$'}pd" ] || continue
  bn=$(basename "${'$'}pd" | tr '[:upper:]' '[:lower:]')
  case "${'$'}bn" in
    *charger*|*pmic_glink*|*vooc*|*ufcs*|*smb*|*mi_chg*)
      dump_dir_safe "${'$'}pd"
    ;;
  esac
done
# 4. Direct I2C Charger, Charge Pump & USB-PD TCPC IC Sysfs Discovery
for i2cd in /sys/bus/i2c/devices/*; do
  [ -d "${'$'}i2cd" ] || continue
  nm=$(cat "${'$'}i2cd/name" 2>/dev/null | tr '[:upper:]' '[:lower:]')
  case "${'$'}nm" in
    *chg*|*charger*|*rt94*|*rt97*|*mt637*|*mt636*|*bq25*|*sc85*|*sgm41*|*ln8000*|*ln841*|*nu21*|*smb*|*tcpc*|*type_c*|*fusb*|*hl713*|*upm6*|*cp_*|*vooc*|*ufcs*)
      printf '%s/name\tRO\t%s\n' "${'$'}i2cd" "${'$'}nm"
      dump_dir_safe "${'$'}i2cd"
    ;;
  esac
done
# 5. OEM Charging Protocol & Fast-Charge Properties
getprop 2>/dev/null | grep -iE '^\[(persist\.vendor\.chg|ro\.vendor\.chg|vendor\.chg|persist\.sys\.chg|ro\.charger|ro\.product\.tran\.chg|persist\.sys\.tran\.chg|ro\.vendor\.mtk_pump_express|ro\.vendor\.mtk_pe|persist\.vendor\.mtk_pe|ro\.vendor\.oplus\.chg|persist\.sys\.oplus\.chg|persist\.vendor\.mi\.chg|ro\.vendor\.qti\.chg|init\.svc\..*charg)' | head -n 70 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
""".trimIndent(),

            "thermal_cooling_hal" to """
for tz in /sys/class/thermal/thermal_zone*; do
  [ -d "${'$'}tz" ] || continue
  t=$(cat "${'$'}tz/type" 2>/dev/null)
  m=$(cat "${'$'}tz/mode" 2>/dev/null)
  p=$(cat "${'$'}tz/policy" 2>/dev/null)
  tp=$(cat "${'$'}tz/trip_point_0_temp" 2>/dev/null)
  tmp=$(cat "${'$'}tz/temp" 2>/dev/null)
  [ -n "${'$'}t" ] && printf '%s\tRO\ttype=%s mode=%s policy=%s temp=%s trip0=%s\n' "${'$'}tz" "${'$'}t" "${'$'}m" "${'$'}p" "${'$'}tmp" "${'$'}tp"
done
for cd in /sys/class/thermal/cooling_device*; do
  [ -d "${'$'}cd" ] || continue
  t=$(cat "${'$'}cd/type" 2>/dev/null)
  cur=$(cat "${'$'}cd/cur_state" 2>/dev/null)
  mx=$(cat "${'$'}cd/max_state" 2>/dev/null)
  w="RO"; [ -w "${'$'}cd/cur_state" ] && w="RW"
  [ -n "${'$'}t" ] && printf '%s\t%s\ttype=%s cur=%s max=%s\n' "${'$'}cd" "${'$'}w" "${'$'}t" "${'$'}cur" "${'$'}mx"
done
getprop 2>/dev/null | grep -iE '^\[init\.svc\..*(thermal|perf|power|fps|game|ged|ppm)' | head -n 40 | sed 's/^\[/svc:/; s/\]: \[/\tRO\t/; s/\]$//'
for tf in /vendor/etc/thermal* /vendor/etc/.tp/*; do
  [ -e "${'$'}tf" ] && printf '%s\tRO\tvendor thermal config\n' "${'$'}tf"
done
""".trimIndent(),

            "display_touch_haptic_sf" to """
$helper
dump_f /sys/class/leds/lcd-backlight/brightness /sys/class/leds/lcd-backlight/max_brightness /sys/devices/platform/kcal_ctrl.0/kcal /sys/devices/platform/kcal_ctrl.0/kcal_enable /sys/devices/platform/kcal_ctrl.0/kcal_sat /sys/devices/platform/kcal_ctrl.0/kcal_val /sys/devices/platform/kcal_ctrl.0/kcal_cont /proc/touchpanel/game_switch_enable /proc/touchpanel/oplus_tp_limit_enable /sys/devices/virtual/sec/tsp/cmd_list /sys/class/mi_display/disp-DSI-0/disp_param /sys/kernel/oplus_display/dimlayer_bl_en /sys/kernel/oplus_display/hbm /sys/class/leds/vibrator/vmax_mv /sys/class/leds/vibrator/gain /sys/class/leds/vibrator/f0 /sys/class/leds/vibrator/rtp /sys/class/leds/vibrator/duration
dumpsys SurfaceFlinger 2>/dev/null | grep -iE 'app phase|sf phase|VSYNC|refresh-rate|HWC|activeConfig' | head -n 12 | while read -r line; do
  [ -n "${'$'}line" ] && printf 'dumpsys:SurfaceFlinger\tRO\t%s\n' "${'$'}line"
done
""".trimIndent(),

            "irq_affinity" to """
grep -iE 'kgsl|mali|ged|ufs|mmc|touch|nvt|goodix|ilitek|ft5x|wlan|wifi' /proc/interrupts 2>/dev/null | head -n 25 | while read -r line; do
  irq=$(echo "${'$'}line" | awk -F: '{print ${'$'}1}' | tr -d ' ')
  name=$(echo "${'$'}line" | awk '{print ${'$'}NF}')
  aff=$(cat "/proc/irq/${'$'}irq/smp_affinity_list" 2>/dev/null)
  m="RO"; [ -w "/proc/irq/${'$'}irq/smp_affinity_list" ] && m="RW"
  [ -n "${'$'}aff" ] && printf '/proc/irq/%s/smp_affinity_list\t%s\t%s (cpus=%s)\n' "${'$'}irq" "${'$'}m" "${'$'}name" "${'$'}aff"
done
""".trimIndent(),

            "audio_art_settings" to """
getprop 2>/dev/null | grep -E '^\[(debug\.sf\.|debug\.hwui\.|ro\.surface_flinger\.|dalvik\.vm\.|pm\.dexopt\.|ro\.iorapd\.|aaudio\.|vendor\.audio\.|vendor\.perf\.|ro\.vendor\.qti\.|ro\.vendor\.mtk\.|persist\.sys\.perf|persist\.device_config\.runtime_native)' | head -n 110 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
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
            "kernel_build_caps" to "Kernel Build Capability Flags (/proc/config.gz)",
            "mglru_mm" to "MGLRU, THP, KSM & Memory Management (/sys/kernel/mm)",
            "vm_zram_zswap" to "VM Sysctl, ZRAM, ZSWAP & Swaps",
            "lmkd_props" to "LMKD & Memory PSI Kill Thresholds",
            "cpu_topology_eas" to "CPU Topology, EAS Capacity, SCX & BORE",
            "cpufreq_gov" to "CPUFreq Policies & Governor Tunables",
            "sched_uclamp_boost" to "Scheduler, UCLAMP, SchedTune, CPUSet, RCU & Boost",
            "cpuidle_lpm_suspend" to "CPUIdle, LPM, Suspend, Wakelock Blockers & Doze",
            "mtk_tuning" to "MediaTek Tuning (PPM, CPUFreq, FPSGO, GED, EARA, GPUFreq, DVFSRC)",
            "qcom_mali_exynos_devfreq" to "Qualcomm KGSL/Bus-DCVS, ARM Mali, Exynos/EMS & Devfreq Buses",
            "storage_io_ufs_fs" to "Storage Block I/O, UFS, F2FS/EXT4 & /data Mount Flags",
            "network_tcp_wifi" to "Network, TCP Stack & Wi-Fi Low-Latency Configs",
            "power_supply_full" to "Power Supply Full Sysfs Matrix (/sys/class/power_supply/*)",
            "qcom_pmic_votables" to "Qualcomm PMIC Votables (FCC/USB_ICL/FV/Thermal Voters) & SMB/Glink",
            "hyper_charge_deep" to "Universal Dynamic OEM Hyper Charge, AICR, Charge Pump I2C & BCCT Discovery",
            "thermal_cooling_hal" to "Thermal Zones, Cooling Actuators & Vendor Thermal/Perf HALs",
            "display_touch_haptic_sf" to "Display, Touch, Haptic Motor & SurfaceFlinger Pipeline",
            "irq_affinity" to "IRQ Affinity Map (GPU, Touch, UFS, Wi-Fi)",
            "audio_art_settings" to "ART/DEX2OAT, AAudio/ALSA, SurfaceFlinger & Android Settings",
            "active_root_modules" to "Active Root Modules (Conflict Audit)"
        )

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
            }.distinctBy { it.path + "|" + it.value }
            if (entries.isEmpty()) null else KernelTuningSection(key, title, entries)
        }
    }
}
