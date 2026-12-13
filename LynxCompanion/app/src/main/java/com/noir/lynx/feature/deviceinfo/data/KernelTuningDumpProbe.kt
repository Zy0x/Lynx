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
 * Exhaustive, single-batch root sysfs/proc/getprop dumper designed specifically
 * for Lynx kernel tuning development & device enablement (MGLRU, VM, ZRAM,
 * CPUFreq/Schedutil/WALT, UCLAMP/SchedTune, MTK PPM/FPSGO/GED/GPUFreq,
 * QCOM KGSL/Devfreq, Mali, Block I/O/UFS, TCP/Net, Charging/Bypass, Thermal,
 * Display/Touch, and Android tuning properties).
 */
object KernelTuningDumpProbe {

    fun probeAll(): List<KernelTuningSection> {
        // Helper shell function injected once per section: dumps exact path, RW/RO flag, and single-line value.
        val helper = """
dump_f() {
  for p in "$@"; do
    [ -f "${'$'}p" ] && [ -r "${'$'}p" ] || continue
    m="RO"; [ -w "${'$'}p" ] && m="RW"
    v=$(head -c 240 "${'$'}p" 2>/dev/null | tr '\0\r\n' '   ' | sed 's/  */ /g; s/^ //; s/ $//')
    [ -n "${'$'}v" ] && printf '%s\t%s\t%s\n' "${'$'}p" "${'$'}m" "${'$'}v"
  done
}
"""
        val sections = linkedMapOf(
            "mglru_mm" to """
$helper
dump_f /sys/kernel/mm/lru_gen/* /sys/kernel/mm/transparent_hugepage/enabled /sys/kernel/mm/transparent_hugepage/defrag /sys/kernel/mm/transparent_hugepage/shmem_enabled /sys/kernel/mm/ksm/run /sys/kernel/mm/ksm/pages_to_scan /sys/kernel/mm/ksm/sleep_millisecs /sys/kernel/mm/swap/*
""".trimIndent(),

            "vm_zram" to """
$helper
dump_f /proc/sys/vm/swappiness /proc/sys/vm/vfs_cache_pressure /proc/sys/vm/dirty_ratio /proc/sys/vm/dirty_background_ratio /proc/sys/vm/dirty_expire_centisecs /proc/sys/vm/dirty_writeback_centisecs /proc/sys/vm/page-cluster /proc/sys/vm/watermark_scale_factor /proc/sys/vm/watermark_boost_factor /proc/sys/vm/extra_free_kbytes /proc/sys/vm/min_free_kbytes /proc/sys/vm/stat_interval /proc/sys/vm/compaction_proactiveness /proc/sys/vm/laptop_mode /proc/sys/vm/overcommit_memory /proc/sys/vm/oom_kill_allocating_task /proc/sys/vm/reap_mem_on_sigkill /sys/block/zram0/disksize /sys/block/zram0/comp_algorithm /sys/block/zram0/max_comp_streams /sys/block/zram0/mm_stat /sys/block/zram0/backing_dev /sys/block/zram0/writeback_limit /sys/block/zram0/mem_used_total /sys/module/lowmemorykiller/parameters/minfree /sys/module/lowmemorykiller/parameters/adj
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
dump_f /proc/sys/kernel/sched_* /proc/sys/kernel/perf_cpu_time_max_percent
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

            "mtk_tuning" to """
$helper
dump_f /proc/ppm/enabled /proc/ppm/policy_status /proc/ppm/policy/hard_userlimit_cpu_freq /proc/ppm/policy/userlimit_cpu_freq /proc/ppm/policy/ut_fix_freq_idx /proc/ppm/policy/sysboost_cluster_freqidx /proc/cpufreq/cpufreq_power_mode /proc/cpufreq/cpufreq_cci_mode /proc/cpufreq/cpufreq_sched_disable /proc/cpufreq/cpufreq_debug /proc/gpufreq/gpufreq_opp_freq /proc/gpufreq/gpufreq_limited_thermal_ignore /proc/gpufreq/gpufreq_limited_oc_ignore /proc/gpufreq/gpufreq_limited_low_batt_volume_ignore /proc/gpufreq/gpufreq_limited_low_batt_volt_ignore /proc/gpufreq/gpufreq_power_limited /proc/gpufreqv2/fix_target_opp_index /proc/gpufreqv2/gpufreq_status /sys/module/ged/parameters/* /sys/kernel/fpsgo/common/fpsgo_enable /sys/kernel/fpsgo/fbt/* /sys/kernel/fpsgo/fstb/* /sys/kernel/fpsgo/composer/* /sys/kernel/eara_thermal/*
""".trimIndent(),

            "qcom_mali_devfreq" to """
$helper
dump_f /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies /sys/class/kgsl/kgsl-3d0/gpu_clock_mhz /sys/class/kgsl/kgsl-3d0/max_gpuclk /sys/class/kgsl/kgsl-3d0/min_gpuclk /sys/class/kgsl/kgsl-3d0/throttling /sys/class/kgsl/kgsl-3d0/bus_split /sys/class/kgsl/kgsl-3d0/force_bus_on /sys/class/kgsl/kgsl-3d0/force_clk_on /sys/class/kgsl/kgsl-3d0/force_rail_on /sys/class/kgsl/kgsl-3d0/force_no_nap /sys/class/kgsl/kgsl-3d0/idle_timer /sys/class/kgsl/kgsl-3d0/max_pwrlevel /sys/class/kgsl/kgsl-3d0/min_pwrlevel /sys/class/kgsl/kgsl-3d0/default_pwrlevel /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel /sys/class/kgsl/kgsl-3d0/adrenoboost /sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/kgsl/kgsl-3d0/devfreq/available_governors /sys/class/kgsl/kgsl-3d0/devfreq/min_freq /sys/class/kgsl/kgsl-3d0/devfreq/max_freq /sys/module/adreno_idler/parameters/* /sys/module/simple_gpu_algorithm/parameters/* /sys/class/misc/mali0/device/power_policy /sys/class/misc/mali0/device/dvfs /sys/class/misc/mali0/device/js_ctx_scheduling_mode /sys/class/misc/mali0/device/dvfs_period /sys/class/misc/mali0/device/highspeed_clock /sys/class/misc/mali0/device/highspeed_load
for df in /sys/class/devfreq/*; do
  [ -d "${'$'}df" ] || continue
  dump_f "${'$'}df/governor" "${'$'}df/available_governors" "${'$'}df/min_freq" "${'$'}df/max_freq" "${'$'}df/cur_freq"
done
""".trimIndent(),

            "storage_io_ufs" to """
$helper
for blk in /sys/block/sda /sys/block/sdb /sys/block/sdc /sys/block/mmcblk0; do
  [ -d "${'$'}blk/queue" ] || continue
  dump_f "${'$'}blk/queue/scheduler" "${'$'}blk/queue/read_ahead_kb" "${'$'}blk/queue/nr_requests" "${'$'}blk/queue/iostats" "${'$'}blk/queue/add_random" "${'$'}blk/queue/rq_affinity" "${'$'}blk/queue/nomerges" "${'$'}blk/queue/rotational" "${'$'}blk/queue/write_cache"
done
for ufs in /sys/devices/platform/bootdevice /sys/devices/platform/soc/*.ufshc /sys/bus/platform/devices/*.ufshc; do
  [ -d "${'$'}ufs" ] || continue
  dump_f "${'$'}ufs/clkscale_enable" "${'$'}ufs/clkgate_enable" "${'$'}ufs/auto_hibern8" "${'$'}ufs/wb_on" "${'$'}ufs/wb_cur_buf" "${'$'}ufs/rpm_lvl" "${'$'}ufs/spm_lvl" "${'$'}ufs/health_descriptor/life_time_estimation_a" "${'$'}ufs/health_descriptor/life_time_estimation_b" "${'$'}ufs/health_descriptor/eol_info"
done
""".trimIndent(),

            "network_tcp" to """
$helper
dump_f /proc/sys/net/ipv4/tcp_congestion_control /proc/sys/net/ipv4/tcp_available_congestion_control /proc/sys/net/ipv4/tcp_fastopen /proc/sys/net/ipv4/tcp_ecn /proc/sys/net/ipv4/tcp_low_latency /proc/sys/net/ipv4/tcp_timestamps /proc/sys/net/ipv4/tcp_sack /proc/sys/net/ipv4/tcp_tw_reuse /proc/sys/net/ipv4/tcp_rmem /proc/sys/net/ipv4/tcp_wmem /proc/sys/net/ipv4/tcp_slow_start_after_idle /proc/sys/net/core/default_qdisc /proc/sys/net/core/rmem_max /proc/sys/net/core/wmem_max /proc/sys/net/core/rmem_default /proc/sys/net/core/wmem_default /proc/sys/net/core/netdev_max_backlog
""".trimIndent(),

            "power_thermal" to """
$helper
for psu in /sys/class/power_supply/*; do
  [ -d "${'$'}psu" ] || continue
  dump_f "${'$'}psu/status" "${'$'}psu/charging_enabled" "${'$'}psu/input_suspend" "${'$'}psu/battery_charging_enabled" "${'$'}psu/mmi_charging_enable" "${'$'}psu/constant_charge_current_max" "${'$'}psu/input_current_limit" "${'$'}psu/current_max" "${'$'}psu/voltage_max" "${'$'}psu/fastcharge_mode" "${'$'}psu/charge_control_limit"
done
dump_f /proc/mtk_battery_cmd/current_cmd /proc/mtk_battery_cmd/en_power_path /sys/devices/platform/charger/bypass_charger /sys/devices/platform/charger/Charging_Enable /sys/devices/platform/mt-battery/Battery_Temperature /sys/class/power_supply/battery/charge_disable /sys/class/power_supply/mtk-master-charger/constant_charge_current_max /sys/class/power_supply/mtk-master-charger/input_current_limit
for tz in /sys/class/thermal/thermal_zone*; do
  [ -d "${'$'}tz" ] || continue
  t=$(cat "${'$'}tz/type" 2>/dev/null)
  m=$(cat "${'$'}tz/mode" 2>/dev/null)
  p=$(cat "${'$'}tz/policy" 2>/dev/null)
  tp=$(cat "${'$'}tz/trip_point_0_temp" 2>/dev/null)
  tmp=$(cat "${'$'}tz/temp" 2>/dev/null)
  [ -n "${'$'}t" ] && printf '%s\tRO\ttype=%s mode=%s policy=%s temp=%s trip0=%s\n' "${'$'}tz" "${'$'}t" "${'$'}m" "${'$'}p" "${'$'}tmp" "${'$'}tp"
done
""".trimIndent(),

            "display_touch_props" to """
$helper
dump_f /sys/class/leds/lcd-backlight/brightness /sys/class/leds/lcd-backlight/max_brightness /sys/devices/platform/kcal_ctrl.0/kcal /sys/devices/platform/kcal_ctrl.0/kcal_enable /sys/devices/platform/kcal_ctrl.0/kcal_sat /sys/devices/platform/kcal_ctrl.0/kcal_val /sys/devices/platform/kcal_ctrl.0/kcal_cont /proc/touchpanel/game_switch_enable /proc/touchpanel/oplus_tp_limit_enable /sys/class/mi_display/disp-DSI-0/disp_param /sys/kernel/oplus_display/dimlayer_bl_en /sys/kernel/oplus_display/hbm
getprop 2>/dev/null | grep -E '^\[(debug\.sf\.|debug\.hwui\.|ro\.surface_flinger\.|dalvik\.vm\.|vendor\.perf\.|ro\.vendor\.qti\.|ro\.vendor\.mtk\.|persist\.sys\.perf|persist\.sys\.lmk|persist\.device_config\.runtime_native)' | head -n 90 | sed 's/^\[/prop:/; s/\]: \[/\tRO\t/; s/\]$//'
""".trimIndent()
        )

        val raw = DeviceInfoShell.execBatch(sections)

        val meta = listOf(
            "mglru_mm" to "MGLRU, THP, KSM & Memory Management (/sys/kernel/mm)",
            "vm_zram" to "VM Sysctl, ZRAM & LMK (/proc/sys/vm & /sys/block/zram0)",
            "cpufreq_gov" to "CPUFreq Policies & Governor Tunables",
            "sched_uclamp_boost" to "Scheduler, UCLAMP, SchedTune, CPUSet & Boost",
            "mtk_tuning" to "MediaTek Tuning Nodes (PPM, CPUFreq, FPSGO, GED, EARA, GPUFreq)",
            "qcom_mali_devfreq" to "Qualcomm KGSL, ARM Mali & Devfreq Bus Nodes",
            "storage_io_ufs" to "Storage Block I/O & UFS Tunables",
            "network_tcp" to "Network & TCP Stack (/proc/sys/net)",
            "power_thermal" to "Power, Charging, Bypass & Thermal Zones",
            "display_touch_props" to "Display, Touch & Android Tuning Properties"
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
            }.distinctBy { it.path }
            if (entries.isEmpty()) null else KernelTuningSection(key, title, entries)
        }
    }
}
