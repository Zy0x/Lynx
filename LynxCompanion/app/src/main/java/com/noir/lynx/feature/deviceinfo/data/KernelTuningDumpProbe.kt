package com.noir.lynx.feature.deviceinfo.data

import androidx.compose.runtime.Immutable
import java.io.File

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
 * - Thermal Engine Deep (ALL trip_point_0..15, IPA PID, hwmon die/PCB temps, IIO temps, MTK tz/cl*, Cooling actuators, dumpsys thermalservice)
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

    private const val MAX_ENTRY_VALUE_LEN = 360

    private data class ShellCaps(
        val timeoutOne: String,
        val hasTypesetL: Boolean,
        val hasKgsl: Boolean,
        val hasPpm: Boolean
    )

    @Volatile
    private var cachedCaps: ShellCaps? = null

    private fun probeCaps(): ShellCaps {
        cachedCaps?.let { return it }
        val ktKgsl = try { File("/sys/class/kgsl").exists() } catch (_: Throwable) { false }
        val ktPpm = try { File("/proc/ppm").exists() } catch (_: Throwable) { false }
        val raw = DeviceInfoShell.execSingle(
            "_t1=''; _tl=0; _kg=0; _pm=0; " +
                "if command -v timeout >/dev/null 2>&1; then " +
                "if timeout -k 1 1 true >/dev/null 2>&1; then _t1='timeout -k 1 1'; " +
                "elif timeout 1 true >/dev/null 2>&1; then _t1='timeout 1'; " +
                "elif timeout -t 1 true >/dev/null 2>&1; then _t1='timeout -t 1'; fi; fi; " +
                "if typeset -l _x=A 2>/dev/null && [ \"\$_x\" = 'a' ]; then _tl=1; fi; " +
                "[ -d /sys/class/kgsl ] && _kg=1; " +
                "[ -d /proc/ppm ] && _pm=1; " +
                "printf 'CAPS|%s|%s|%s|%s\\n' \"\$_t1\" \"\$_tl\" \"\$_kg\" \"\$_pm\"",
            timeoutSec = 4
        )
        if (raw.startsWith("CAPS|")) {
            val p = raw.split('|')
            val caps = ShellCaps(
                timeoutOne = p.getOrNull(1).orEmpty(),
                hasTypesetL = p.getOrNull(2) == "1",
                hasKgsl = ktKgsl || p.getOrNull(3) == "1",
                hasPpm = ktPpm || p.getOrNull(4) == "1"
            )
            cachedCaps = caps
            return caps
        }
        return ShellCaps(
            timeoutOne = "",
            hasTypesetL = false,
            hasKgsl = ktKgsl,
            hasPpm = ktPpm
        )
    }

    private fun sanitizeValue(raw: String): String {
        val cleaned = buildString(raw.length.coerceAtMost(MAX_ENTRY_VALUE_LEN + 8)) {
            var prevSpace = false
            for (ch in raw) {
                val mapped = if (ch.code < 32 || ch.code == 127) ' ' else ch
                if (mapped == ' ') {
                    if (!prevSpace && isNotEmpty()) {
                        append(' ')
                        prevSpace = true
                    }
                } else {
                    append(mapped)
                    prevSpace = false
                }
                if (length >= MAX_ENTRY_VALUE_LEN + 1) break
            }
        }.trim()
        return if (cleaned.length > MAX_ENTRY_VALUE_LEN) {
            cleaned.take(MAX_ENTRY_VALUE_LEN - 3) + "..."
        } else {
            cleaned
        }
    }

    fun probeAll(): List<KernelTuningSection> {
        val caps = probeCaps()
        val skipMtk = caps.hasKgsl && !caps.hasPpm
        val skipQcomPmic = caps.hasPpm && !caps.hasKgsl
        val tab = '\t'

        val toLowerFn = if (caps.hasTypesetL) {
            """
_to_lower() {
  typeset -l _tl_v
  _tl_v="${'$'}1"
  _TL_VAL="${'$'}_tl_v"
}
""".trimIndent()
        } else {
            """
_to_lower() {
  _TL_VAL=${'$'}(printf '%s' "${'$'}1" | tr '[:upper:]' '[:lower:]')
}
""".trimIndent()
        }

        val helper = """
_old_ifs="${'$'}IFS"
_ws_ifs=' $tab
'
_sr_to='${caps.timeoutOne}'
$toLowerFn
is_unsafe_node() {
  _to_lower "${'$'}{1##*/}"
  _bn="${'$'}_TL_VAL"
  case "${'$'}_bn" in
    uevent|modalias|driver|subsystem|power|of_node|wakeup*|device|wait|reset|coredump|trace*|raw*|firmware*|kmsg*|event*|set_*|*_set|get_sspm_*|*_sspm*|*_write*|*_cmd*|*_trigger*|*_ctl*|*_test*|*_dump*|*snapshot*|*fifo*|*ring*|*efuse*|*otp*|*serial*|*mac*|*imei*|*imsi*|*iccid*|*meid*|*bssid*|*ssid*|*uuid*|*chipid*|*chip_id*|*die_id*|*barcode*|*qrcode*|*_sn|*token*|*secret*|*key*|*addr*|*ptr*|*reg*|*panic*|*crash*|*reboot*|*wdt*|*hang*|*calib*|*debug*)
      return 0
      ;;
  esac
  return 1
}
norm_print() {
  _np_path="${'$'}1"
  _np_mode="${'$'}2"
  _np_raw="${'$'}3"
  [ -n "${'$'}_np_raw" ] || return
  case "${'$'}-" in *f*) _had_f=1 ;; *) _had_f=0 ;; esac
  IFS="${'$'}_ws_ifs"
  set -f
  set -- ${'$'}_np_raw
  IFS=' '
  [ "${'$'}_had_f" = "0" ] && set +f
  [ "${'$'}#" -gt 0 ] && printf '%s\t%s\t%s\n' "${'$'}_np_path" "${'$'}_np_mode" "${'$'}*"
  IFS="${'$'}_old_ifs"
}
safe_read_var() {
  _SR_VAL=''
  _sr_p="${'$'}1"
  _sr_n="${'$'}{2:-240}"
  is_unsafe_node "${'$'}_sr_p" && return 1
  case "${'$'}_sr_p" in
    /sys/bus/i2c/devices/*/name)
      # Kernel-cached client->name (never performs an I2C bus transaction)
      _sr_line=''
      if IFS= read -r _sr_line < "${'$'}_sr_p" 2>/dev/null || [ -n "${'$'}_sr_line" ]; then
        _SR_VAL="${'$'}_sr_line"
        return 0
      fi
      return 1
      ;;
    /proc/sys/kernel/sched_lib*|/proc/sys/walt/sched_lib*|/sys/kernel/debug/*|/sys/bus/i2c/*|/proc/kmsg*|/proc/sched_debug*|/proc/timer_list*|/proc/vmallocinfo*|/proc/sysrq-trigger*|/proc/pagetypeinfo*|/proc/slabinfo*|/proc/lockdep*)
      if [ -n "${'$'}_sr_to" ]; then
        _SR_VAL=${'$'}(${'$'}_sr_to head -c "${'$'}_sr_n" "${'$'}_sr_p" 2>/dev/null)
        _sr_rc=${'$'}?
        if [ "${'$'}_sr_rc" = "124" ] || [ "${'$'}_sr_rc" = "137" ]; then
          _SR_VAL="TIMEOUT(rc=${'$'}_sr_rc)"
          return 124
        fi
        [ -n "${'$'}_SR_VAL" ] && return 0
        return 1
      else
        _SR_VAL=${'$'}(head -c "${'$'}_sr_n" "${'$'}_sr_p" 2>/dev/null)
        [ -n "${'$'}_SR_VAL" ] && return 0
        return 1
      fi
      ;;
    /proc/ppm/*|/proc/gpufreq/*|/proc/gpufreqv2/*|/proc/driver/thermal/*)
      _sr_lc=0
      _sr_acc=''
      if [ -r "${'$'}_sr_p" ]; then
        while IFS= read -r _sr_l || [ -n "${'$'}_sr_l" ]; do
          [ -n "${'$'}_sr_l" ] || continue
          if [ -n "${'$'}_sr_acc" ]; then _sr_acc="${'$'}_sr_acc | ${'$'}_sr_l"; else _sr_acc="${'$'}_sr_l"; fi
          _sr_lc=${'$'}((_sr_lc + 1))
          [ "${'$'}_sr_lc" -ge 6 ] && break
        done < "${'$'}_sr_p" 2>/dev/null
      fi
      if [ -n "${'$'}_sr_acc" ]; then
        _SR_VAL="${'$'}_sr_acc"
        return 0
      fi
      return 1
      ;;
  esac
  # Zero-fork builtin fast path for /sys/*, /proc/irq/* and standard /proc/* nodes
  _sr_line=''
  if IFS= read -r _sr_line < "${'$'}_sr_p" 2>/dev/null; then
    _SR_VAL="${'$'}_sr_line"
    return 0
  fi
  if [ -n "${'$'}_sr_line" ]; then
    _SR_VAL="${'$'}_sr_line"
    return 0
  fi
  return 1
}
dump_f() {
  for _df_p in "$@"; do
    [ -f "${'$'}_df_p" ] && [ -r "${'$'}_df_p" ] || continue
    is_unsafe_node "${'$'}_df_p" && continue
    _df_m="RO"; [ -w "${'$'}_df_p" ] && _df_m="RW"
    safe_read_var "${'$'}_df_p" 260
    _df_rc=${'$'}?
    if [ "${'$'}_df_rc" = "124" ]; then
      norm_print "${'$'}_df_p" "RO" "TIMEOUT(rc=124)"
    elif [ "${'$'}_df_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
      norm_print "${'$'}_df_p" "${'$'}_df_m" "${'$'}_SR_VAL"
    fi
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
    safe_read_var "${'$'}_f" 240
    _rc=${'$'}?
    if [ "${'$'}_rc" = "124" ]; then
      norm_print "${'$'}_f" "RO" "TIMEOUT(rc=124)"
      _c=${'$'}((_c + 1))
    elif [ "${'$'}_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
      norm_print "${'$'}_f" "${'$'}_m" "${'$'}_SR_VAL"
      _c=${'$'}((_c + 1))
    fi
    [ "${'$'}_c" -ge "${'$'}_lim" ] && break
  done
}
"""
        val sections = LinkedHashMap<String, String>(24)

        sections["kernel_build_caps"] = """
$helper
if [ -r /proc/config.gz ]; then
  gzip -dc /proc/config.gz 2>/dev/null | awk '/^(CONFIG_LRU_GEN|CONFIG_ZRAM|CONFIG_ZSWAP|CONFIG_TCP_CONG_BBR|CONFIG_HZ=|CONFIG_PREEMPT|CONFIG_UCLAMP_TASK|CONFIG_ENERGY_MODEL|CONFIG_SCHED_WALT|CONFIG_SCHED_CLASS_EXT|CONFIG_LTO_CLANG|CONFIG_CFI_CLANG|CONFIG_EROFS_FS|CONFIG_F2FS_FS|CONFIG_DM_VERITY|CONFIG_BLK_INLINE_ENCRYPTION|CONFIG_POWERCAP|CONFIG_KSU|CONFIG_SUSFS)/ { sub(/=/, "\tRO\t"); print "kconfig:" ${'$'}0; if (++c >= 70) exit }'
fi
if [ -r /sys/kernel/security/lsm ]; then
  safe_read_var /sys/kernel/security/lsm 240
  [ -n "${'$'}_SR_VAL" ] && norm_print /sys/kernel/security/lsm RO "${'$'}_SR_VAL"
fi
""".trimIndent()

        sections["mglru_mm"] = """
$helper
dump_f /sys/kernel/mm/lru_gen/* /sys/kernel/mm/transparent_hugepage/enabled /sys/kernel/mm/transparent_hugepage/defrag /sys/kernel/mm/transparent_hugepage/shmem_enabled /sys/kernel/mm/ksm/run /sys/kernel/mm/ksm/pages_to_scan /sys/kernel/mm/ksm/sleep_millisecs /sys/kernel/mm/swap/* /sys/kernel/mm/cma/*
if [ -r /proc/buddyinfo ]; then
  _bc=0
  while IFS= read -r _bl; do
    [ -n "${'$'}_bl" ] || continue
    printf '/proc/buddyinfo\tRO\t%s\n' "${'$'}_bl"
    _bc=${'$'}((_bc + 1))
    [ "${'$'}_bc" -ge 8 ] && break
  done < /proc/buddyinfo 2>/dev/null
fi
""".trimIndent()

        sections["vm_zram_zswap"] = """
$helper
dump_f /proc/sys/vm/swappiness /proc/sys/vm/vfs_cache_pressure /proc/sys/vm/dirty_ratio /proc/sys/vm/dirty_background_ratio /proc/sys/vm/dirty_expire_centisecs /proc/sys/vm/dirty_writeback_centisecs /proc/sys/vm/page-cluster /proc/sys/vm/watermark_scale_factor /proc/sys/vm/watermark_boost_factor /proc/sys/vm/extra_free_kbytes /proc/sys/vm/min_free_kbytes /proc/sys/vm/stat_interval /proc/sys/vm/compaction_proactiveness /proc/sys/vm/laptop_mode /proc/sys/vm/overcommit_memory /proc/sys/vm/oom_kill_allocating_task /proc/sys/vm/reap_mem_on_sigkill /sys/block/zram0/disksize /sys/block/zram0/comp_algorithm /sys/block/zram0/max_comp_streams /sys/block/zram0/mm_stat /sys/block/zram0/backing_dev /sys/block/zram0/writeback_limit /sys/block/zram0/mem_used_total /sys/module/zswap/parameters/* /sys/module/lowmemorykiller/parameters/minfree /sys/module/lowmemorykiller/parameters/adj
if [ -r /proc/swaps ]; then
  _swi=0
  while read -r _dev _typ _sz _used _prio; do
    _swi=${'$'}((_swi + 1))
    [ "${'$'}_swi" -eq 1 ] && continue
    [ -n "${'$'}_dev" ] && printf '/proc/swaps:%s\tRO\ttype=%s size=%sKB used=%sKB prio=%s\n' "${'$'}_dev" "${'$'}_typ" "${'$'}_sz" "${'$'}_used" "${'$'}_prio"
  done < /proc/swaps 2>/dev/null
fi
""".trimIndent()

        sections["lmkd_memcg_props"] = """
$helper
getprop 2>/dev/null | awk '/^\[(ro\.lmk\.|persist\.lmk\.|persist\.sys\.lmk)/ { s = ${'$'}0; sub(/^\[/, "prop:", s); sub(/\]: \[/, "\tRO\t", s); sub(/\]$/, "", s); print s; if (++c >= 60) exit }'
dump_f /dev/memcg/memory.swappiness /dev/memcg/apps/memory.swappiness /dev/memcg/system/memory.swappiness /dev/blkio/blkio.weight /dev/blkio/background/blkio.weight
""".trimIndent()

        sections["cpu_topology_opp"] = """
$helper
for c in /sys/devices/system/cpu/cpu[0-9]*; do
  [ -d "${'$'}c" ] || continue
  _cid=''
  if [ -f "${'$'}c/topology/cluster_id" ]; then
    safe_read_var "${'$'}c/topology/cluster_id" 64; _cid="${'$'}_SR_VAL"
  fi
  if [ -z "${'$'}_cid" ] && [ -f "${'$'}c/topology/cluster_cpus_list" ]; then
    safe_read_var "${'$'}c/topology/cluster_cpus_list" 64; _cid="${'$'}_SR_VAL"
  fi
  _pkg=''
  if [ -f "${'$'}c/topology/physical_package_id" ]; then
    safe_read_var "${'$'}c/topology/physical_package_id" 64; _pkg="${'$'}_SR_VAL"
  fi
  _cap=''
  if [ -f "${'$'}c/cpu_capacity" ]; then
    safe_read_var "${'$'}c/cpu_capacity" 64; _cap="${'$'}_SR_VAL"
  fi
  _tc=''
  if [ -f "${'$'}c/thermal_throttle/core_throttle_count" ]; then
    safe_read_var "${'$'}c/thermal_throttle/core_throttle_count" 64; _tc="${'$'}_SR_VAL"
  fi
  _tt=''
  if [ -n "${'$'}_tc" ] && [ -f "${'$'}c/thermal_throttle/core_throttle_total_time_ms" ]; then
    safe_read_var "${'$'}c/thermal_throttle/core_throttle_total_time_ms" 64; _tt="${'$'}_SR_VAL"
  fi
  _info="pkg=${'$'}_pkg cluster=${'$'}_cid capacity=${'$'}_cap"
  [ -n "${'$'}_tc" ] && _info="${'$'}_info throttle_cnt=${'$'}_tc (${'$'}_tt ms)"
  norm_print "${'$'}c" RO "${'$'}_info"
done
dump_f /sys/devices/system/cpu/eas/enable /proc/sys/kernel/sched_energy_aware /proc/sys/kernel/sched_bore /sys/kernel/sched_ext/*
for reg in /sys/class/regulator/regulator.*; do
  [ -f "${'$'}reg/name" ] || continue
  safe_read_var "${'$'}reg/name" 96
  [ -n "${'$'}_SR_VAL" ] || continue
  _to_lower "${'$'}_SR_VAL"; _rn="${'$'}_TL_VAL"
  case "${'$'}_rn" in
    *vproc*|*vcore*|*vsram*|*vgpu*|*vdd_cx*|*vdd_mx*|*vdd_mm*|*apc*|*buck*|*cpu*|*gpu*|*mem*)
      _uv=''; _mn=''; _mx=''; _st=''
      [ -f "${'$'}reg/microvolts" ] && { safe_read_var "${'$'}reg/microvolts" 64; _uv="${'$'}_SR_VAL"; }
      [ -f "${'$'}reg/min_microvolts" ] && { safe_read_var "${'$'}reg/min_microvolts" 64; _mn="${'$'}_SR_VAL"; }
      [ -f "${'$'}reg/max_microvolts" ] && { safe_read_var "${'$'}reg/max_microvolts" 64; _mx="${'$'}_SR_VAL"; }
      [ -f "${'$'}reg/state" ] && { safe_read_var "${'$'}reg/state" 64; _st="${'$'}_SR_VAL"; }
      norm_print "${'$'}reg" RO "name=${'$'}_rn state=${'$'}_st uV=${'$'}_uv (range=${'$'}_mn..${'$'}_mx)"
    ;;
  esac
done
""".trimIndent()

        sections["cpufreq_gov"] = """
$helper
for pol in /sys/devices/system/cpu/cpufreq/policy*; do
  [ -d "${'$'}pol" ] || continue
  dump_f "${'$'}pol/affected_cpus" "${'$'}pol/scaling_governor" "${'$'}pol/scaling_available_governors" "${'$'}pol/scaling_min_freq" "${'$'}pol/scaling_max_freq" "${'$'}pol/cpuinfo_min_freq" "${'$'}pol/cpuinfo_max_freq" "${'$'}pol/scaling_available_frequencies"
  for gdir in "${'$'}pol/schedutil" "${'$'}pol/walt" "${'$'}pol/interactive" "${'$'}pol/schedhorizon" "${'$'}pol/scx"; do
    [ -d "${'$'}gdir" ] && dump_f "${'$'}gdir"/*
  done
done
""".trimIndent()

        sections["sched_walt_uclamp"] = """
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
""".trimIndent()

        sections["cpuidle_lpm_powercap"] = """
$helper
dump_f /sys/devices/system/cpu/cpuidle/current_driver /sys/devices/system/cpu/cpuidle/current_governor /sys/devices/system/cpu/cpuidle/available_governors /sys/module/lpm_levels/parameters/* /sys/power/mem_sleep /sys/power/state /sys/power/autosleep /sys/module/wakeup/parameters/*
for st in /sys/devices/system/cpu/cpu0/cpuidle/state*; do
  [ -d "${'$'}st" ] || continue
  _n=''; _lat=''; _dis=''
  [ -f "${'$'}st/name" ] && { safe_read_var "${'$'}st/name" 64; _n="${'$'}_SR_VAL"; }
  [ -f "${'$'}st/latency" ] && { safe_read_var "${'$'}st/latency" 64; _lat="${'$'}_SR_VAL"; }
  [ -f "${'$'}st/disable" ] && { safe_read_var "${'$'}st/disable" 64; _dis="${'$'}_SR_VAL"; }
  _m="RO"; [ -w "${'$'}st/disable" ] && _m="RW"
  norm_print "${'$'}st" "${'$'}_m" "name=${'$'}_n latency=${'$'}_lat us disable=${'$'}_dis"
done
for pc in /sys/devices/virtual/powercap/* /sys/devices/virtual/powercap/*/*; do
  [ -d "${'$'}pc" ] && dump_f "${'$'}pc/name" "${'$'}pc/enabled" "${'$'}pc/constraint_0_power_limit_uw" "${'$'}pc/max_energy_range_uj"
done
if [ -n "${'$'}_sr_to" ]; then
  _dz=${'$'}(${'$'}_sr_to dumpsys deviceidle enabled 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'dumpsys:deviceidle/enabled\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_dz" ]; then
    norm_print 'dumpsys:deviceidle/enabled' RO "${'$'}_dz"
  fi
else
  _dz=${'$'}(dumpsys deviceidle enabled 2>/dev/null)
  [ -n "${'$'}_dz" ] && norm_print 'dumpsys:deviceidle/enabled' RO "${'$'}_dz"
fi
""".trimIndent()

        if (!skipMtk) {
            sections["mtk_tuning"] = """
$helper
dump_f /proc/ppm/enabled /proc/ppm/policy_status /proc/ppm/policy/hard_userlimit_cpu_freq /proc/ppm/policy/userlimit_cpu_freq /proc/ppm/policy/ut_fix_freq_idx /proc/ppm/policy/sysboost_cluster_freqidx /proc/cpufreq/cpufreq_power_mode /proc/cpufreq/cpufreq_cci_mode /proc/cpufreq/cpufreq_sched_disable /proc/cpufreq/cpufreq_debug /proc/gpufreq/gpufreq_opp_freq /proc/gpufreq/gpufreq_limited_thermal_ignore /proc/gpufreq/gpufreq_limited_oc_ignore /proc/gpufreq/gpufreq_limited_low_batt_volume_ignore /proc/gpufreq/gpufreq_limited_low_batt_volt_ignore /proc/gpufreq/gpufreq_power_limited /proc/gpufreqv2/fix_target_opp_index /proc/gpufreqv2/gpufreq_status /sys/module/ged/parameters/* /sys/kernel/ged/hal/* /sys/kernel/fpsgo/common/* /sys/kernel/fpsgo/fbt/* /sys/kernel/fpsgo/fstb/* /sys/kernel/fpsgo/composer/* /sys/module/mtk_fpsgo/parameters/* /sys/kernel/eara_thermal/* /sys/devices/platform/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_opp_table /sys/devices/platform/soc/*dvfsrc*/dvfsrc_req_ddr_opp /sys/devices/platform/soc/*dvfsrc*/dvfsrc_force_vcore_dvfs_opp
for sub in /proc/cm_mgr/* /proc/perfmgr/* /proc/perfmgr/boost_ctrl/* /proc/perfmgr/boost_ctrl/*/* /proc/perfmgr/tchbst/* /proc/perfmgr/tchbst/*/* /proc/mtk_lpm/*; do
  [ -f "${'$'}sub" ] && [ -r "${'$'}sub" ] || continue
  is_unsafe_node "${'$'}sub" && continue
  _m="RO"; [ -w "${'$'}sub" ] && _m="RW"
  safe_read_var "${'$'}sub" 220
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    norm_print "${'$'}sub" "RO" "TIMEOUT(rc=124)"
  elif [ "${'$'}_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
    norm_print "${'$'}sub" "${'$'}_m" "${'$'}_SR_VAL"
  fi
done
""".trimIndent()
        }

        sections["qcom_mali_exynos_devfreq"] = """
$helper
dump_f /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies /sys/class/kgsl/kgsl-3d0/gpu_clock_mhz /sys/class/kgsl/kgsl-3d0/min_clock_mhz /sys/class/kgsl/kgsl-3d0/max_clock_mhz /sys/class/kgsl/kgsl-3d0/max_gpuclk /sys/class/kgsl/kgsl-3d0/min_gpuclk /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/throttling /sys/class/kgsl/kgsl-3d0/bus_split /sys/class/kgsl/kgsl-3d0/force_bus_on /sys/class/kgsl/kgsl-3d0/force_clk_on /sys/class/kgsl/kgsl-3d0/force_rail_on /sys/class/kgsl/kgsl-3d0/force_no_nap /sys/class/kgsl/kgsl-3d0/idle_timer /sys/class/kgsl/kgsl-3d0/perfcounter /sys/class/kgsl/kgsl-3d0/popp /sys/class/kgsl/kgsl-3d0/max_pwrlevel /sys/class/kgsl/kgsl-3d0/min_pwrlevel /sys/class/kgsl/kgsl-3d0/default_pwrlevel /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel /sys/class/kgsl/kgsl-3d0/adrenoboost /sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/kgsl/kgsl-3d0/devfreq/available_governors /sys/class/kgsl/kgsl-3d0/devfreq/min_freq /sys/class/kgsl/kgsl-3d0/devfreq/max_freq /sys/module/adreno_idler/parameters/* /sys/module/simple_gpu_algorithm/parameters/* /sys/devices/system/cpu/bus_dcvs/*/*/min_freq /sys/devices/system/cpu/bus_dcvs/*/*/max_freq /sys/class/misc/mali0/device/power_policy /sys/class/misc/mali0/device/dvfs /sys/class/misc/mali0/device/js_ctx_scheduling_mode /sys/class/misc/mali0/device/dvfs_period /sys/class/misc/mali0/device/highspeed_clock /sys/class/misc/mali0/device/highspeed_load /sys/kernel/ems/* /sys/devices/platform/exynos-migov/*
for df in /sys/class/devfreq/*; do
  [ -d "${'$'}df" ] || continue
  dump_f "${'$'}df/governor" "${'$'}df/available_governors" "${'$'}df/min_freq" "${'$'}df/max_freq" "${'$'}df/cur_freq"
done
""".trimIndent()

        sections["storage_io_ufs_crypto"] = """
$helper
for blk in /sys/block/sd[a-h] /sys/block/mmcblk0 /sys/block/mmcblk1 /sys/block/nvme*; do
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
  [ -f "${'$'}dm/dm/name" ] || continue
  safe_read_var "${'$'}dm/dm/name" 96; _n="${'$'}_SR_VAL"
  [ -n "${'$'}_n" ] || continue
  _r=''
  [ -f "${'$'}dm/queue/read_ahead_kb" ] && { safe_read_var "${'$'}dm/queue/read_ahead_kb" 64; _r="${'$'}_SR_VAL"; }
  norm_print "${'$'}dm/dm" RO "name=${'$'}_n read_ahead_kb=${'$'}_r"
done
if [ -r /proc/mounts ]; then
  while IFS= read -r _ml; do
    case "${'$'}_ml" in
      *' /data '*)
        printf '/proc/mounts:/data\tRO\t%s\n' "${'$'}_ml"
        break
        ;;
    esac
  done < /proc/mounts 2>/dev/null
fi
if [ -r /proc/crypto ]; then
  awk '/^name[[:space:]]*:/{n=${'$'}3} /^driver[[:space:]]*:/{d=${'$'}3} /^type[[:space:]]*:/{t=${'$'}3; if (d ~ /ice|ufs|ce|caam|crypto|aes|arm64/ && c < 20) { printf "/proc/crypto:%s\tRO\tdriver=%s type=%s\n", n, d, t; c++ }}' /proc/crypto 2>/dev/null
fi
""".trimIndent()

        sections["network_tcp_wifi"] = """
$helper
dump_f /proc/sys/net/ipv4/tcp_congestion_control /proc/sys/net/ipv4/tcp_available_congestion_control /proc/sys/net/ipv4/tcp_fastopen /proc/sys/net/ipv4/tcp_ecn /proc/sys/net/ipv4/tcp_low_latency /proc/sys/net/ipv4/tcp_timestamps /proc/sys/net/ipv4/tcp_sack /proc/sys/net/ipv4/tcp_tw_reuse /proc/sys/net/ipv4/tcp_rmem /proc/sys/net/ipv4/tcp_wmem /proc/sys/net/ipv4/tcp_slow_start_after_idle /proc/sys/net/core/default_qdisc /proc/sys/net/core/rmem_max /proc/sys/net/core/wmem_max /proc/sys/net/core/rmem_default /proc/sys/net/core/wmem_default /proc/sys/net/core/netdev_max_backlog /sys/module/wlan/parameters/* /sys/module/qca_cld3_wlan/parameters/* /sys/module/mtk_wmt_drv/parameters/*
for wcfg in /vendor/firmware/wifi.cfg /vendor/etc/wifi/WCNSS_qcom_cfg.ini; do
  [ -r "${'$'}wcfg" ] || continue
  _flags=''
  _fc=0
  while IFS= read -r _wl; do
    case "${'$'}_wl" in
      gChannelBondingMode*|gEnableBmps*|gEnableImps*|gEnableSuspend*|BandWidth*|TxPwr*)
        if [ -n "${'$'}_flags" ]; then _flags="${'$'}_flags; ${'$'}_wl"; else _flags="${'$'}_wl"; fi
        _fc=${'$'}((_fc + 1))
        [ "${'$'}_fc" -ge 12 ] && break
        ;;
    esac
  done < "${'$'}wcfg" 2>/dev/null
  printf '%s\tRO\texists (%s)\n' "${'$'}wcfg" "${'$'}{_flags:-readable}"
done
""".trimIndent()

        sections["power_supply_full"] = """
$helper
for psu in /sys/class/power_supply/*; do
  [ -d "${'$'}psu" ] || continue
  for attr in "${'$'}psu"/*; do
    [ -f "${'$'}attr" ] && [ -r "${'$'}attr" ] || continue
    is_unsafe_node "${'$'}attr" && continue
    _m="RO"; [ -w "${'$'}attr" ] && _m="RW"
    safe_read_var "${'$'}attr" 200
    _rc=${'$'}?
    if [ "${'$'}_rc" = "124" ]; then
      norm_print "${'$'}attr" "RO" "TIMEOUT(rc=124)"
    elif [ "${'$'}_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
      norm_print "${'$'}attr" "${'$'}_m" "${'$'}_SR_VAL"
    fi
  done
done
""".trimIndent()

        if (!skipQcomPmic) {
            sections["qcom_pmic_votables"] = """
$helper
if [ -d /sys/kernel/debug/pmic-votable ]; then
  for vd in /sys/kernel/debug/pmic-votable/*; do
    [ -f "${'$'}vd/status" ] && [ -r "${'$'}vd/status" ] || continue
    safe_read_var "${'$'}vd/status" 360
    _rc=${'$'}?
    if [ "${'$'}_rc" = "124" ]; then
      norm_print "${'$'}vd/status" "RO" "TIMEOUT(rc=124)"
    elif [ "${'$'}_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
      norm_print "${'$'}vd/status" "RO" "${'$'}_SR_VAL"
    fi
  done
fi
dump_f /sys/module/qti_battery_charger/parameters/* /sys/module/qpnp_smb5/parameters/* /sys/module/smb139x/parameters/* /sys/module/smb_lib/parameters/* /sys/module/mmi_charger/parameters/* /sys/class/thermal/thermal_message/*
""".trimIndent()
        }

        sections["hyper_charge_deep"] = """
$helper
for cd in /sys/class/*; do
  [ -d "${'$'}cd" ] || continue
  _to_lower "${'$'}{cd##*/}"; _bn="${'$'}_TL_VAL"
  [ "${'$'}_bn" = "power_supply" ] && continue
  case "${'$'}_bn" in
    *chg*|*charge*|*batt*|*vooc*|*ufcs*|*pps*|*typec*|*asuslib*|*nubia*|*hw_power*|*cms*|*tran*|*mi_chg*|*xm_chg*|*gauge*)
      dump_dir "${'$'}cd" 35
      for sub in "${'$'}cd"/*; do
        [ -d "${'$'}sub" ] && dump_dir "${'$'}sub" 35
      done
    ;;
  esac
done
for kd in /sys/kernel/*; do
  [ -d "${'$'}kd" ] || continue
  _to_lower "${'$'}{kd##*/}"; _bn="${'$'}_TL_VAL"
  case "${'$'}_bn" in
    *chg*|*charge*|*batt*|*vooc*|*nubia*|*tran*)
      dump_dir "${'$'}kd" 35
    ;;
  esac
done
dump_f /sys/devices/platform/charger/* /sys/devices/platform/mt-battery/*
for pd in /sys/devices/platform/* /sys/devices/platform/soc/*; do
  [ -d "${'$'}pd" ] || continue
  _to_lower "${'$'}{pd##*/}"; _bn="${'$'}_TL_VAL"
  case "${'$'}_bn" in
    *charger*|*pmic_glink*|*vooc*|*ufcs*|*smb*|*mi_chg*|*gauge*)
      dump_dir "${'$'}pd" 35
    ;;
  esac
done
for i2cd in /sys/bus/i2c/devices/*; do
  [ -f "${'$'}i2cd/name" ] || continue
  safe_read_var "${'$'}i2cd/name" 96
  [ -n "${'$'}_SR_VAL" ] || continue
  _to_lower "${'$'}_SR_VAL"; _nm="${'$'}_TL_VAL"
  case "${'$'}_nm" in
    *chg*|*charger*|*rt94*|*rt97*|*mt637*|*mt636*|*bq25*|*sc85*|*sgm41*|*ln8000*|*ln841*|*nu21*|*smb*|*tcpc*|*type_c*|*fusb*|*hl713*|*upm6*|*cp_*|*vooc*|*ufcs*)
      norm_print "${'$'}i2cd/name" RO "${'$'}_nm"
      # Avoid blind crawling live I2C charger/TCPC attributes; read only known safe summary nodes via timeout.
      dump_f "${'$'}i2cd/status" "${'$'}i2cd/online" "${'$'}i2cd/present" "${'$'}i2cd/model_name" "${'$'}i2cd/manufacturer" "${'$'}i2cd/health" "${'$'}i2cd/charge_type" "${'$'}i2cd/temp" "${'$'}i2cd/voltage_now" "${'$'}i2cd/current_now" "${'$'}i2cd/charging_enabled" "${'$'}i2cd/input_current_limit" "${'$'}i2cd/constant_charge_current_max" "${'$'}i2cd/constant_charge_voltage_max"
    ;;
  esac
done
""".trimIndent()

        sections["thermal_deep_hwmon"] = """
$helper
# 1. Thermal Zones with ALL trip points (0..15) + IPA PID + emul_temp RW check
for tz in /sys/class/thermal/thermal_zone*; do
  [ -f "${'$'}tz/type" ] || continue
  safe_read_var "${'$'}tz/type" 96; _t="${'$'}_SR_VAL"
  [ -n "${'$'}_t" ] || continue
  _m=''; _p=''; _tmp=''
  [ -f "${'$'}tz/mode" ] && { safe_read_var "${'$'}tz/mode" 32; _m="${'$'}_SR_VAL"; }
  [ -f "${'$'}tz/policy" ] && { safe_read_var "${'$'}tz/policy" 64; _p="${'$'}_SR_VAL"; }
  [ -f "${'$'}tz/temp" ] && { safe_read_var "${'$'}tz/temp" 64; _tmp="${'$'}_SR_VAL"; }
  _trips=''
  for i in 0 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
    [ -f "${'$'}tz/trip_point_${'$'}{i}_temp" ] || break
    safe_read_var "${'$'}tz/trip_point_${'$'}{i}_temp" 64; _tp="${'$'}_SR_VAL"
    [ -n "${'$'}_tp" ] || break
    _tt=''
    [ -f "${'$'}tz/trip_point_${'$'}{i}_type" ] && { safe_read_var "${'$'}tz/trip_point_${'$'}{i}_type" 64; _tt="${'$'}_SR_VAL"; }
    _trips="${'$'}_trips t${'$'}i(${'$'}{_tt:-?})=${'$'}_tp"
  done
  _ipa=''
  if [ -f "${'$'}tz/sustainable_power" ]; then
    safe_read_var "${'$'}tz/sustainable_power" 64; _sp="${'$'}_SR_VAL"
    if [ -n "${'$'}_sp" ]; then
      _kpo=''
      [ -f "${'$'}tz/k_po" ] && { safe_read_var "${'$'}tz/k_po" 64; _kpo="${'$'}_SR_VAL"; }
      _ipa=" sp=${'$'}_sp k_po=${'$'}_kpo"
    fi
  fi
  _w="RO"; { [ -w "${'$'}tz/mode" ] || [ -w "${'$'}tz/emul_temp" ]; } && _w="RW"
  norm_print "${'$'}tz" "${'$'}_w" "type=${'$'}_t mode=${'$'}_m policy=${'$'}_p temp=${'$'}_tmp${'$'}_trips${'$'}_ipa"
done
# 2. Cooling Actuators
for cd in /sys/class/thermal/cooling_device*; do
  [ -f "${'$'}cd/type" ] || continue
  safe_read_var "${'$'}cd/type" 96; _t="${'$'}_SR_VAL"
  [ -n "${'$'}_t" ] || continue
  _cur=''; _mx=''
  [ -f "${'$'}cd/cur_state" ] && { safe_read_var "${'$'}cd/cur_state" 32; _cur="${'$'}_SR_VAL"; }
  [ -f "${'$'}cd/max_state" ] && { safe_read_var "${'$'}cd/max_state" 32; _mx="${'$'}_SR_VAL"; }
  _w="RO"; [ -w "${'$'}cd/cur_state" ] && _w="RW"
  norm_print "${'$'}cd" "${'$'}_w" "type=${'$'}_t cur=${'$'}_cur max=${'$'}_mx"
done
# 3. hwmon & IIO Die/Board/Charger NTC Temps (Critical for Hyper Charge)
for hw in /sys/class/hwmon/hwmon* /sys/bus/iio/devices/iio:device*; do
  [ -d "${'$'}hw" ] || continue
  if [ -f "${'$'}hw/name" ]; then
    safe_read_var "${'$'}hw/name" 96
    [ -n "${'$'}_SR_VAL" ] && norm_print "${'$'}hw/name" RO "${'$'}_SR_VAL"
  fi
  dump_f "${'$'}hw"/temp* "${'$'}hw"/in_temp*
done
# 4. MTK Thermal /proc/driver/thermal & /proc/mtktz + QCOM BCL / msm_thermal
for th in /proc/driver/thermal/* /proc/mtktz/* /sys/module/msm_thermal/parameters/* /sys/kernel/msm_thermal/* /sys/module/bcl_soc/parameters/* /sys/devices/platform/soc/*bcl*/*; do
  [ -f "${'$'}th" ] && [ -r "${'$'}th" ] || continue
  is_unsafe_node "${'$'}th" && continue
  _w="RO"; [ -w "${'$'}th" ] && _w="RW"
  safe_read_var "${'$'}th" 200
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    norm_print "${'$'}th" "RO" "TIMEOUT(rc=124)"
  elif [ "${'$'}_rc" = "0" ] && [ -n "${'$'}_SR_VAL" ]; then
    norm_print "${'$'}th" "${'$'}_w" "${'$'}_SR_VAL"
  fi
done
# 5. Android ThermalService OS status & HAL VINTF (vendor, system_ext, odm, apex)
if [ -n "${'$'}_sr_to" ]; then
  _th_out=${'$'}(${'$'}_sr_to dumpsys thermalservice 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'dumpsys:thermalservice\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_th_out" ]; then
    printf '%s\n' "${'$'}_th_out" | awk 'tolower(${'$'}0) ~ /thermalstatus|headroom|temperature\{|coolingdevice\{|hal/ { printf "dumpsys:thermalservice\tRO\t%s\n", ${'$'}0; if (++c >= 35) exit }'
  fi
else
  dumpsys thermalservice 2>/dev/null | awk 'tolower(${'$'}0) ~ /thermalstatus|headroom|temperature\{|coolingdevice\{|hal/ { printf "dumpsys:thermalservice\tRO\t%s\n", ${'$'}0; if (++c >= 35) exit }'
fi
_vfiles=''
for _vf in /vendor/etc/vintf/manifest*.xml /vendor/etc/vintf/manifest/*.xml /system_ext/etc/vintf/manifest*.xml /system_ext/etc/vintf/manifest/*.xml /odm/etc/vintf/manifest*.xml /odm/etc/vintf/manifest/*.xml /apex/*/etc/vintf/*.xml; do
  [ -f "${'$'}_vf" ] && _vfiles="${'$'}_vfiles ${'$'}_vf"
done
if [ -n "${'$'}_vfiles" ]; then
  awk 'tolower(${'$'}0) ~ /android\.hardware\.(power|thermal)/ { gsub(/[ \t\r\n]+/, "", ${'$'}0); printf "vintf:hal\tRO\t%s\n", substr(${'$'}0, 1, 180); if (++c >= 24) exit }' ${'$'}_vfiles 2>/dev/null
fi
""".trimIndent()

        sections["display_touch_haptic_sf"] = """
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
if [ -n "${'$'}_sr_to" ]; then
  _sf_out=${'$'}(${'$'}_sr_to dumpsys SurfaceFlinger 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'dumpsys:SurfaceFlinger\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_sf_out" ]; then
    printf '%s\n' "${'$'}_sf_out" | awk 'tolower(${'$'}0) ~ /app phase|sf phase|vsync|refresh-rate|hwc|activeconfig|wide-color/ { printf "dumpsys:SurfaceFlinger\tRO\t%s\n", ${'$'}0; if (++c >= 14) exit }'
  fi
  _gm_out=${'$'}(${'$'}_sr_to dumpsys game 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'dumpsys:game\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_gm_out" ]; then
    _gc=0
    while IFS= read -r _gl; do
      [ -n "${'$'}_gl" ] || continue
      printf 'dumpsys:game\tRO\t%s\n' "${'$'}_gl"
      _gc=${'$'}((_gc + 1))
      [ "${'$'}_gc" -ge 20 ] && break
    done <<EOF_GM
${'$'}_gm_out
EOF_GM
  fi
else
  dumpsys SurfaceFlinger 2>/dev/null | awk 'tolower(${'$'}0) ~ /app phase|sf phase|vsync|refresh-rate|hwc|activeconfig|wide-color/ { printf "dumpsys:SurfaceFlinger\tRO\t%s\n", ${'$'}0; if (++c >= 14) exit }'
  dumpsys game 2>/dev/null | awk '{ if (length(${'$'}0) > 0) { printf "dumpsys:game\tRO\t%s\n", ${'$'}0; if (++c >= 20) exit } }'
fi
""".trimIndent()

        sections["irq_affinity"] = """
$helper
if [ -r /proc/interrupts ]; then
  _ic=0
  while IFS=: read -r _irq _rest; do
    [ -n "${'$'}_rest" ] || continue
    case "${'$'}_rest" in
      *[Kk][Gg][Ss][Ll]*|*[Mm][Aa][Ll][Ii]*|*[Gg][Ee][Dd]*|*[Uu][Ff][Ss]*|*[Mm][Mm][Cc]*|*[Tt][Oo][Uu][Cc][Hh]*|*[Nn][Vv][Tt]*|*[Gg][Oo][Oo][Dd][Ii][Xx]*|*[Ii][Ll][Ii][Tt][Ee][Kk]*|*[Ff][Tt]5[Xx]*|*[Ww][Ll][Aa][Nn]*|*[Ww][Ii][Ff][Ii]*)
        _irq="${'$'}{_irq#"${'$'}{_irq%%[! $tab]*}"}"
        _irq="${'$'}{_irq%"${'$'}{_irq##*[! $tab]}"}"
        case "${'$'}_irq" in ''|*[!0-9]*) continue ;; esac
        _rest="${'$'}{_rest%"${'$'}{_rest##*[! $tab]}"}"
        _name="${'$'}{_rest##*[ $tab]}"
        _aff_p="/proc/irq/${'$'}_irq/smp_affinity_list"
        [ -r "${'$'}_aff_p" ] || continue
        safe_read_var "${'$'}_aff_p" 64
        [ -n "${'$'}_SR_VAL" ] || continue
        _m="RO"; [ -w "${'$'}_aff_p" ] && _m="RW"
        norm_print "${'$'}_aff_p" "${'$'}_m" "${'$'}_name (cpus=${'$'}_SR_VAL)"
        _ic=${'$'}((_ic + 1))
        [ "${'$'}_ic" -ge 30 ] && break
        ;;
    esac
  done < /proc/interrupts 2>/dev/null
fi
""".trimIndent()

        sections["adaptive_props_services"] = """
$helper
# Comprehensive Tuning, Thermal, Charging, Perf, Render, Audio, ART, Radio Props
getprop 2>/dev/null | awk '
  BEGIN { c = 0; total = 0 }
  {
    l = tolower(${'$'}0)
    if (l ~ /^\[(debug\.(sf|hwui|egl|gralloc|renderengine)\.|ro\.(surface_flinger|hwui|lmk|vendor\.(qti|mtk|perf|thermal|gpu|oplus|mi|tran)|charger|vulkan)\.|persist\.(sys\.(perf|lmk|ui|chg|sf|game|tran)|vendor\.(chg|thermal|perf|qti\.inputopts|mi\.|oplus\.|mtk_pe)|device_config\.runtime_native|graphics\.)|vendor\.(perf\.|chg\.|thermal\.|audio\.)|dalvik\.vm\.|pm\.dexopt\.|ro\.iorapd\.|aaudio\.|init\.svc\..*(thermal|perf|power|fps|game|ged|ppm|charg))/) {
      total++
      if (c < 180) {
        s = ${'$'}0
        sub(/^\[/, "prop:", s)
        sub(/\]: \[/, "\tRO\t", s)
        sub(/\]$/, "", s)
        print s
        c++
      }
    }
  }
  END {
    if (total > 180) printf "prop:_truncated\tRO\tTruncated: 180/%d props\n", total
  }
'
if [ -r /proc/asound/pcm ]; then
  _ac=0
  while IFS= read -r _al; do
    [ -n "${'$'}_al" ] || continue
    printf '/proc/asound/pcm\tRO\t%s\n' "${'$'}_al"
    _ac=${'$'}((_ac + 1))
    [ "${'$'}_ac" -ge 16 ] && break
  done < /proc/asound/pcm 2>/dev/null
fi
if [ -n "${'$'}_sr_to" ]; then
  _sg_out=${'$'}(${'$'}_sr_to settings list global 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'settings:global\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_sg_out" ]; then
    printf '%s\n' "${'$'}_sg_out" | awk -F= 'BEGIN{k["window_animation_scale"]=1;k["transition_animation_scale"]=1;k["animator_duration_scale"]=1;k["cached_apps_freezer"]=1;k["ram_expand_size"]=1;k["adaptive_battery_management_enabled"]=1;k["low_power"]=1} (k[${'$'}1]){v=substr(${'$'}0,length(${'$'}1)+2); if(v!=""&&v!="null") printf "settings:global/%s\tRW\t%s\n",${'$'}1,v}'
  fi
  _ss_out=${'$'}(${'$'}_sr_to settings list system 2>/dev/null)
  _rc=${'$'}?
  if [ "${'$'}_rc" = "124" ]; then
    printf 'settings:system\tRO\tTIMEOUT(rc=124)\n'
  elif [ -n "${'$'}_ss_out" ]; then
    printf '%s\n' "${'$'}_ss_out" | awk -F= 'BEGIN{k["peak_refresh_rate"]=1;k["min_refresh_rate"]=1} (k[${'$'}1]){v=substr(${'$'}0,length(${'$'}1)+2); if(v!=""&&v!="null") printf "settings:system/%s\tRW\t%s\n",${'$'}1,v}'
  fi
else
  settings list global 2>/dev/null | awk -F= 'BEGIN{k["window_animation_scale"]=1;k["transition_animation_scale"]=1;k["animator_duration_scale"]=1;k["cached_apps_freezer"]=1;k["ram_expand_size"]=1;k["adaptive_battery_management_enabled"]=1;k["low_power"]=1} (k[${'$'}1]){v=substr(${'$'}0,length(${'$'}1)+2); if(v!=""&&v!="null") printf "settings:global/%s\tRW\t%s\n",${'$'}1,v}'
  settings list system 2>/dev/null | awk -F= 'BEGIN{k["peak_refresh_rate"]=1;k["min_refresh_rate"]=1} (k[${'$'}1]){v=substr(${'$'}0,length(${'$'}1)+2); if(v!=""&&v!="null") printf "settings:system/%s\tRW\t%s\n",${'$'}1,v}'
fi
for _ns in runtime_native activity_manager game_overlay lmkd; do
  if [ -n "${'$'}_sr_to" ]; then
    _dc_out=${'$'}(${'$'}_sr_to device_config list "${'$'}_ns" 2>/dev/null)
    _rc=${'$'}?
    if [ "${'$'}_rc" = "124" ]; then
      printf 'device_config:%s\tRO\tTIMEOUT(rc=124)\n' "${'$'}_ns"
      continue
    fi
  else
    _dc_out=${'$'}(device_config list "${'$'}_ns" 2>/dev/null)
  fi
  [ -n "${'$'}_dc_out" ] || continue
  _dcc=0
  while IFS= read -r _dc; do
    [ -n "${'$'}_dc" ] || continue
    printf 'device_config:%s/%s\tRW\t%s\n' "${'$'}_ns" "${'$'}{_dc%%=*}" "${'$'}{_dc#*=}"
    _dcc=${'$'}((_dcc + 1))
    [ "${'$'}_dcc" -ge 18 ] && break
  done <<EOF_DC
${'$'}_dc_out
EOF_DC
done
""".trimIndent()

        sections["vendor_tuning_configs"] = """
_cfgs=''
for _cfg in /vendor/etc/thermal* /vendor/etc/.tp/* /odm/etc/thermal* /vendor/etc/powerhint* /vendor/etc/perf/* /vendor/etc/mtk_power_applist.xml /vendor/etc/power_app_cfg.xml /vendor/etc/powerscntbl.xml /vendor/etc/powercontable.xml; do
  [ -f "${'$'}_cfg" ] && _cfgs="${'$'}_cfgs ${'$'}_cfg"
done
if [ -n "${'$'}_cfgs" ]; then
  ls -lL ${'$'}_cfgs 2>/dev/null | while read -r _p1 _p2 _p3 _p4 _sz _rest; do
    [ -n "${'$'}_rest" ] || continue
    _rest="${'$'}{_rest%"${'$'}{_rest##*[! $tab]}"}"
    _path="${'$'}{_rest##*[ $tab]}"
    [ -f "${'$'}_path" ] || continue
    _snip=''
    _sc=0
    _lr=0
    if [ -r "${'$'}_path" ]; then
      while IFS= read -r _cl; do
        _lr=${'$'}((_lr + 1))
        [ "${'$'}_lr" -gt 24 ] && break
        _t="${'$'}{_cl#"${'$'}{_cl%%[! $tab]*}"}"
        case "${'$'}_t" in ''|'#'*|'<!--'*) continue ;; esac
        if [ -n "${'$'}_snip" ]; then _snip="${'$'}_snip; ${'$'}_t"; else _snip="${'$'}_t"; fi
        _sc=${'$'}((_sc + 1))
        [ "${'$'}_sc" -ge 4 ] && break
      done < "${'$'}_path" 2>/dev/null
    fi
    printf '%s\tRO\t%s bytes | %s\n' "${'$'}_path" "${'$'}{_sz:-?}" "${'$'}{_snip:-binary/empty}"
  done
fi
""".trimIndent()

        sections["adaptive_kernel_radar"] = """
$helper
# Layer 2 Auto-Discovery Radar: surfaces any custom/vendor/future-SoC tuning dirs automatically
for kd in /sys/kernel/*; do
  [ -d "${'$'}kd" ] || continue
  _to_lower "${'$'}{kd##*/}"; _bn="${'$'}_TL_VAL"
  case "${'$'}_bn" in
    debug|tracing|slab|iommu_groups|irq|cgroup|btf|config|security|boot_params|notes|software_nodes|livepatch|kexec*|vmcore*) continue ;;
  esac
  dump_dir "${'$'}kd" 25
  for sub in "${'$'}kd"/*; do
    [ -d "${'$'}sub" ] && dump_dir "${'$'}sub" 20
  done
done
for pd in /proc/lynx /proc/ppm /proc/cpufreq /proc/gpufreq /proc/gpufreqv2 /proc/ged /proc/perfmgr /proc/cm_mgr /proc/mtk_lpm; do
  [ -d "${'$'}pd" ] && dump_dir "${'$'}pd" 30
done
for md in /sys/module/*; do
  [ -d "${'$'}md/parameters" ] || continue
  _to_lower "${'$'}{md##*/}"; _bn="${'$'}_TL_VAL"
  case "${'$'}_bn" in
    *therm*|*bcl*|*chg*|*charger*|*smb*|*fg*|*gauge*|*ged*|*fpsgo*|*ppm*|*walt*|*sched*|*boost*|*cpu*|*gpu*|*kgsl*|*mali*|*zram*|*zswap*|*lowmemory*|*workqueue*|*wakeup*|*wlan*|*touch*|*disp*|*lpm*|*vib*)
      dump_dir "${'$'}md/parameters" 25
    ;;
  esac
done
""".trimIndent()

        sections["active_root_modules"] = """
for mod in /data/adb/modules/*; do
  [ -d "${'$'}mod" ] || continue
  [ -f "${'$'}mod/disable" ] && continue
  [ -f "${'$'}mod/remove" ] && continue
  _id="${'$'}{mod##*/}"
  _nm=''
  _ver=''
  if [ -r "${'$'}mod/module.prop" ]; then
    while IFS='=' read -r _k _v; do
      case "${'$'}_k" in
        name) [ -z "${'$'}_nm" ] && _nm="${'$'}_v" ;;
        version) [ -z "${'$'}_ver" ] && _ver="${'$'}_v" ;;
      esac
      [ -n "${'$'}_nm" ] && [ -n "${'$'}_ver" ] && break
    done < "${'$'}mod/module.prop" 2>/dev/null
  fi
  printf '/data/adb/modules/%s\tRO\t%s (%s)\n' "${'$'}_id" "${'$'}{_nm:-${'$'}_id}" "${'$'}{_ver:-?}"
done
""".trimIndent()

        // Run in bounded batches with a hard wall-clock budget so libsu's single shell cannot stall for 2+ min.
        val slowKeys = setOf("hyper_charge_deep", "adaptive_kernel_radar", "vendor_tuning_configs")
        val fastSections = sections.filterKeys { it !in slowKeys }
        val slowSections = sections.filterKeys { it in slowKeys }
        val deadlineMs = System.currentTimeMillis() + 14_000L
        val raw = mutableMapOf<String, List<String>>()
        raw.putAll(DeviceInfoShell.execBatch(fastSections, timeoutSec = 3))
        if (System.currentTimeMillis() < deadlineMs && slowSections.isNotEmpty()) {
            raw.putAll(DeviceInfoShell.execBatch(slowSections, timeoutSec = 3))
        }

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
                    val joined = parts.subList(2, parts.size).joinToString(" ")
                    val v = if (key == "vendor_tuning_configs") sanitizeValue(joined).take(220) else sanitizeValue(joined)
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
