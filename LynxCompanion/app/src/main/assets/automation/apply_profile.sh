#!/system/bin/sh
PROFILE="${1:-balance}"
CALLER="${2:-user}"
TARGET_APP="${3:-}"
mkdir -p /data/adb/lynx 2>/dev/null
echo "$PROFILE" > /data/adb/lynx/active_profile 2>/dev/null
setprop lynx.mode "$PROFILE" 2>/dev/null
if [ "$CALLER" != "watcher" ] && [ "$CALLER" != "automation" ] && [ "$PROFILE" != "auto" ]; then
    echo "$PROFILE" > /data/adb/lynx/baseline_profile 2>/dev/null
fi

# Zero-Fork Fast Path: only chmod if direct write failed
write_node() {
    [ -e "$2" ] || return 0
    echo "$1" > "$2" 2>/dev/null && return 0
    chmod 644 "$2" 2>/dev/null
    echo "$1" > "$2" 2>/dev/null
}

# Write charger current respecting kernel unit (uA vs mA).
# Fail-safe direction: if node reads empty/0/negative/<=15000 (e.g. previously corrupted),
# default to uA (ma * 1000) unless sibling charger rails explicitly confirm mA scale.
write_chg_ma() {
    local ma="$1"
    local node="$2"
    [ -e "$node" ] || return 0
    local raw
    raw=$(cat "$node" 2>/dev/null | tr -d ' \t\r\n')
    case "$raw" in
        ''|*[!0-9-]*) raw="" ;;
    esac
    if [ -n "$raw" ] && [ "$raw" -ge 100000 ] 2>/dev/null; then
        write_node "$((ma * 1000))" "$node"
        return 0
    fi
    # Check sibling MTK charger nodes to confirm whether kernel expects uA
    local sib
    for sib in /sys/devices/platform/charger/input_current \
               /sys/devices/platform/charger/chg1_current \
               /sys/devices/platform/charger/chg2_current \
               /sys/class/power_supply/battery/constant_charge_current_max; do
        [ -e "$sib" ] || continue
        local sraw
        sraw=$(cat "$sib" 2>/dev/null | tr -d ' \t\r\n')
        case "$sraw" in
            ''|*[!0-9-]*) continue ;;
        esac
        if [ "$sraw" -ge 100000 ] 2>/dev/null; then
            write_node "$((ma * 1000))" "$node"
            return 0
        fi
    done
    # Only write raw mA when node is verified positive mA (> 15000 isn't mA; treat unknown <=0 as uA)
    if [ -n "$raw" ] && [ "$raw" -gt 15000 ] 2>/dev/null; then
        write_node "$ma" "$node"
    else
        write_node "$((ma * 1000))" "$node"
    fi
}

enable_mglru() {
    [ -e "/sys/kernel/mm/lru_gen/enabled" ] || return 0
    write_node "y" "/sys/kernel/mm/lru_gen/enabled" || write_node "7" "/sys/kernel/mm/lru_gen/enabled"
}

pick_dynamic_gov() {
    avail=$(cat "$1/scaling_available_governors" 2>/dev/null)
    for g in walt sugov_ext schedutil energy_step interactive ondemand; do
        case " $avail " in
            *" $g "*) echo "$g"; return 0 ;;
        esac
    done
    echo "schedutil"
}

IS_QCOM=false
if [ -d "/sys/class/kgsl" ] || [ -c "/dev/kgsl-3d0" ] || [ -d "/sys/devices/soc0" ] || [ -d "/sys/class/power_supply/bms" ]; then
    IS_QCOM=true
fi

if [ "$IS_QCOM" = "true" ]; then
    OEM_TARGET_PROCS="mi_thermald ituxd com.samsung.android.game.gos"
    killall -CONT thermal-engine thermal-engine-v2 2>/dev/null
else
    OEM_TARGET_PROCS="mi_thermald thermal-engine thermal-engine-v2 ituxd com.samsung.android.game.gos"
fi

is_bluetooth_audio() {
    dumpsys audio 2>/dev/null | grep -iE "a2dp.*connected|device.*bluetooth_a2dp" | grep -qv "state=0"
}

case "$PROFILE" in
    extreme|performance)
        for c in /sys/devices/system/cpu/cpu[0-9]*; do
            [ -d "$c" ] || continue
            [ -e "$c/online" ] && echo 1 > "$c/online" 2>/dev/null
        done

        for p in /sys/devices/system/cpu/cpufreq/policy*; do
            [ -d "$p" ] || continue
            chmod 644 "$p/scaling_min_freq" "$p/scaling_max_freq" 2>/dev/null
            dyn_gov=$(pick_dynamic_gov "$p")

            max_freq=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)
            if [ -z "$max_freq" ]; then
                max_freq=$(tr -s ' ' '
' < "$p/scaling_available_frequencies" 2>/dev/null | sort -n | tail -n 1)
            fi
            min_freq=$(cat "$p/cpuinfo_min_freq" 2>/dev/null)
            if [ -z "$min_freq" ]; then
                min_freq=$(tr -s ' ' '
' < "$p/scaling_available_frequencies" 2>/dev/null | sort -n | head -n 1)
            fi

            if [ "$PROFILE" = "extreme" ]; then
                write_node "$max_freq" "$p/scaling_max_freq"
                write_node "$max_freq" "$p/scaling_min_freq"
                avail_govs=$(cat "$p/scaling_available_governors" 2>/dev/null)
                if echo "$avail_govs" | grep -q "performance"; then
                    write_node "performance" "$p/scaling_governor"
                else
                    write_node "$dyn_gov" "$p/scaling_governor"
                    for gdir in "$p/schedutil" "$p/walt" "$p/sugov_ext"; do
                        [ -d "$gdir" ] || continue
                        write_node "0" "$gdir/up_rate_limit_us"
                        write_node "0" "$gdir/down_rate_limit_us"
                        write_node "1" "$gdir/pl"
                        write_node "$max_freq" "$gdir/hispeed_freq"
                    done
                fi
            else
                write_node "$max_freq" "$p/scaling_max_freq"
                write_node "$dyn_gov" "$p/scaling_governor"
                for gdir in "$p/schedutil" "$p/walt" "$p/sugov_ext"; do
                    [ -d "$gdir" ] || continue
                    write_node "0" "$gdir/up_rate_limit_us"
                    write_node "5000" "$gdir/down_rate_limit_us"
                    write_node "85" "$gdir/hispeed_load"
                    write_node "1" "$gdir/iowait_boost_enable"
                    write_node "1" "$gdir/pl"
                    write_node "$max_freq" "$gdir/hispeed_freq"
                done
                if [ -n "$max_freq" ] && [ -n "$min_freq" ]; then
                    # Never trap Little cores at high 85% floor; scale dynamically from min_freq
                    # and keep Big/Prime cluster on a modest ~20% responsive floor in performance.
                    local pol_id="${p##*policy}"
                    if [ "$pol_id" = "0" ]; then
                        write_node "$min_freq" "$p/scaling_min_freq"
                    else
                        floor=$(( min_freq + (max_freq - min_freq) * 20 / 100 ))
                        snapped_floor=""
                        for f in $(tr -s ' ' '
' < "$p/scaling_available_frequencies" 2>/dev/null | sort -n); do
                            if [ "$f" -ge "$floor" ]; then
                                snapped_floor="$f"
                                break
                            fi
                        done
                        [ -z "$snapped_floor" ] && snapped_floor="$min_freq"
                        [ "$snapped_floor" -lt "$min_freq" ] && snapped_floor="$min_freq"
                        write_node "$snapped_floor" "$p/scaling_min_freq"
                    fi
                fi
            fi
        done

        for ctl in /sys/devices/system/cpu/cpu*/core_ctl; do
            [ -d "$ctl" ] || continue
            write_node "1000" "$ctl/offline_delay_ms"
            write_node "1 1 1 1" "$ctl/not_preferred"
            [ "$PROFILE" = "extreme" ] && write_node "4" "$ctl/min_cpus"
        done

        write_node "N" "/sys/module/workqueue/parameters/power_efficient"
        write_node "1" "/sys/devices/system/cpu/perf/enable"
        # Respect user preferred architecture or preserve Hybrid (2) / EAS (1)
        if [ -f /data/adb/lynx/preferred_architecture ]; then
            pref_arch=$(cat /data/adb/lynx/preferred_architecture 2>/dev/null | tr -d '[:space:]' | tr '[:upper:]' '[:lower:]')
            if [ "$pref_arch" = "hybrid" ]; then
                write_node "2" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "eas" ]; then
                write_node "1" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "hmp" ]; then
                write_node "0" "/sys/devices/system/cpu/eas/enable"
            fi
        elif [ -f /sys/devices/system/cpu/eas/enable ]; then
            cur_eas=$(cat /sys/devices/system/cpu/eas/enable 2>/dev/null | tr '[:upper:]' '[:lower:]')
            case "$cur_eas" in
                *hybrid*|2) write_node "2" "/sys/devices/system/cpu/eas/enable" ;;
            esac
        fi
        write_node "1" "/proc/sys/kernel/sched_autogroup_enabled"
        write_node "0" "/proc/sys/kernel/sched_tunable_scaling"
        write_node "1" "/proc/sys/kernel/sched_sync_hint_enable"

        write_node "3" "/proc/cpufreq/cpufreq_power_mode"
        write_node "1" "/proc/cpufreq/cpufreq_cci_mode"
        write_node "1" "/proc/cpufreq/cpufreq_imax_enable"
        write_node "0" "/proc/cpufreq/cpufreq_debug"
        write_node "1" "/proc/cpufreq/cpufreq_sched_disable"
        write_node "0" "/proc/cpuidle/control/armpll_mode"
        write_node "0" "/proc/cpuidle/control/buck_mode"
        write_node "1" "/proc/perfmgr/syslimiter/syslimiter_force_disable"
        write_node "0" "/sys/kernel/eara_thermal/enable"
        write_node "0" "/sys/kernel/eara_thermal/fake_throttle"
        write_node "100 99" "/proc/driver/thermal/clatm_gpu_threshold"

        write_node "100" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_boost"
        write_node "100" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_boost"
        write_node "100" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_uclamp_min"
        write_node "100" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_uclamp_min"
        write_node "100" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_uclamp_min"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_prefer_idle"
        write_node "1" "/proc/perfmgr/boost_ctrl/eas_ctrl/sched_big_task_rotation"
        write_node "200000" "/proc/perfmgr/boost_ctrl/eas_ctrl/m_sched_migrate_cost_n"
        write_node "500" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_up_throttle"
        write_node "40000" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_down_throttle"
        write_node "1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_sync_flag"

        write_node "0" "/proc/ppm/enabled"
        write_node "0 0" "/proc/ppm/policy_status"
        write_node "1 1" "/proc/ppm/policy_status"
        write_node "2 0" "/proc/ppm/policy_status"
        write_node "3 0" "/proc/ppm/policy_status"
        write_node "4 0" "/proc/ppm/policy_status"
        write_node "5 0" "/proc/ppm/policy_status"
        write_node "6 1" "/proc/ppm/policy_status"
        write_node "7 1" "/proc/ppm/policy_status"
        write_node "8 0" "/proc/ppm/policy_status"
        write_node "9 1" "/proc/ppm/policy_status"
        write_node "0" "/proc/ppm/cpi/cpi_enabled"

        for c in 0 1 2; do
            table="/proc/ppm/dump_cluster_${c}_dvfs_table"
            [ -f "$table" ] || continue
            c_max=$(awk '{print $1}' "$table" 2>/dev/null | head -n 1)
            c_min=$(awk '{print $NF}' "$table" 2>/dev/null | tail -n 1)
            [ -z "$c_max" ] && continue
            if [ "$PROFILE" = "extreme" ]; then
                write_node "$c $c_max" "/proc/ppm/policy/hard_userlimit_max_cpu_freq"
                write_node "$c $c_max" "/proc/ppm/policy/hard_userlimit_min_cpu_freq"
            else
                total_opp=$(wc -w < "$table" 2>/dev/null)
                perf_floor_idx=$(( total_opp * 15 / 100 ))
                [ "$perf_floor_idx" -lt 1 ] 2>/dev/null && perf_floor_idx=2
                perf_floor=$(awk -v idx="$perf_floor_idx" '{print $idx}' "$table" 2>/dev/null)
                [ -z "$perf_floor" ] && perf_floor=$c_max
                write_node "$c $c_max" "/proc/ppm/policy/hard_userlimit_max_cpu_freq"
                write_node "$c $perf_floor" "/proc/ppm/policy/hard_userlimit_min_cpu_freq"
            fi
        done

        for dev in /sys/class/devfreq/*; do
            [ -d "$dev" ] || continue
            case "$dev" in
                *ufshc*|*cpubw*|*gpubw*|*llccbw*|*l3-cpu*|*bus_ddr*)
                    write_node "performance" "$dev/governor"
                    if [ -f "$dev/max_freq" ]; then
                        write_node "$(cat "$dev/max_freq" 2>/dev/null)" "$dev/min_freq"
                    else
                        freq_table="$dev/available_frequencies"
                        if [ -s "$freq_table" ]; then
                            h_freq=$(tr -s ' ' '
' < "$freq_table" 2>/dev/null | sort -n | tail -n 1)
                            [ -n "$h_freq" ] && write_node "$h_freq" "$dev/min_freq"
                        fi
                    fi
                    ;;
            esac
        done

        if [ "$PROFILE" = "extreme" ]; then
            write_node "0" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
            write_node "0" "/sys/kernel/ged/hal/custom_upbound_gpu_freq"
            write_node "2" "/sys/kernel/ged/hal/gpu_boost_level"
            write_node "50" "/sys/kernel/ged/hal/dvfs_margin_value"
            write_node "50" "/sys/module/ged/parameters/gx_fb_dvfs_margin"
            write_node "performance" "/sys/class/kgsl/kgsl-3d0/pwrscale/policy"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/force_no_nap"
            write_node "0" "/sys/class/kgsl/kgsl-3d0/min_pwrlevel"
            write_node "0" "/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel"
            write_node "0" "/sys/class/kgsl/kgsl-3d0/default_pwrlevel"
            write_node "3" "/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/force_bus_on"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/force_clk_on"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/force_rail_on"
            write_node "0" "/sys/class/kgsl/kgsl-3d0/throttling"
            write_node "120" "/sys/class/kgsl/kgsl-3d0/idle_timer"
            write_node "0" "/sys/class/kgsl/kgsl-3d0/bus_split"

            if [ -f "/proc/gpufreq/gpufreq_opp_dump" ]; then
                opp_line=$(head -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
                peak_f=$(echo "$opp_line" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
                peak_vgpu=$(echo "$opp_line" | grep -Eo 'vgpu = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
                if [ -n "$peak_f" ]; then
                    write_node "$peak_f" "/sys/module/ged/parameters/gpu_cust_upbound_freq"
                    write_node "$peak_f" "/sys/module/ged/parameters/gpu_cust_boost_freq"
                    write_node "$peak_f" "/sys/module/ged/parameters/gpu_bottom_freq"
                    write_node "$peak_f" "/proc/gpufreq/gpufreq_opp_freq"
                    if [ -n "$peak_vgpu" ]; then
                        write_node "$peak_f $peak_vgpu" "/proc/gpufreq/gpufreq_fixed_freq_volt"
                    fi
                fi
            fi
            for i in 0 1 2 3 4 5 6 7 8; do
                write_node "$i 0 0" "/proc/gpufreq/gpufreq_limit_table"
            done
            write_node "1" "/proc/mali/dvfs_enable"
            write_node "1" "/proc/mali/always_on"
            write_node "150 149" "/proc/driver/thermal/clatm_gpu_threshold"
        else
            if grep -q "is enabled" /proc/gpufreq/gpufreq_fixed_freq_volt 2>/dev/null; then
                write_node "0 0" "/proc/gpufreq/gpufreq_fixed_freq_volt"
            fi
            write_node "0" "/sys/kernel/ged/hal/custom_upbound_gpu_freq"
            write_node "1" "/sys/kernel/ged/hal/gpu_boost_level"
            write_node "30" "/sys/kernel/ged/hal/dvfs_margin_value"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/min_pwrlevel"
            write_node "1" "/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost"
            write_node "60" "/sys/class/kgsl/kgsl-3d0/idle_timer"
            if [ -f "/proc/gpufreq/gpufreq_opp_dump" ]; then
                opp_line=$(head -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
                peak_f=$(echo "$opp_line" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
                if [ -n "$peak_f" ]; then
                    perf_target=$(( peak_f * 75 / 100 ))
                    perf_opp_line=$(awk -v t="$perf_target" '{
                        match($0, /freq = [0-9]+/);
                        f = substr($0, RSTART+7, RLENGTH-7) + 0;
                        if (f >= t) last_line = $0;
                    } END { print last_line }' /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
                    perf_floor=$(echo "$perf_opp_line" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
                    perf_idx=$(echo "$perf_opp_line" | awk -F'[][]' '{print int($2)}')
                    [ -z "$perf_floor" ] && perf_floor="$perf_target"
                    [ -z "$perf_idx" ] && perf_idx="12"
                    write_node "$perf_idx" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
                    write_node "$peak_f" "/sys/module/ged/parameters/gpu_cust_upbound_freq"
                    write_node "$perf_floor" "/sys/module/ged/parameters/gpu_cust_boost_freq"
                    write_node "$perf_floor" "/sys/module/ged/parameters/gpu_bottom_freq"
                fi
            else
                write_node "12" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
            fi
            write_node "0" "/proc/gpufreq/gpufreq_opp_freq"
            for i in 0 1 2 3 4 5 6 7 8; do
                write_node "$i 0 0" "/proc/gpufreq/gpufreq_limit_table"
            done
            write_node "1" "/proc/mali/dvfs_enable"
            write_node "1" "/proc/mali/always_on"
        fi

        write_node "1" "/sys/module/ged/parameters/boost_gpu_enable"
        write_node "1" "/sys/module/ged/parameters/enable_gpu_boost"
        write_node "1" "/sys/module/ged/parameters/enable_cpu_boost"
        write_node "1" "/sys/module/ged/parameters/gx_game_mode"
        write_node "1" "/sys/module/ged/parameters/gx_boost_on"
        write_node "1" "/sys/module/ged/parameters/boost_amp"
        write_node "1" "/sys/module/ged/parameters/boost_extra"
        write_node "1" "/sys/module/ged/parameters/cpu_boost_policy"
        write_node "0" "/sys/module/ged/parameters/deboost_reduce"
        write_node "100" "/sys/module/ged/parameters/g_fb_dvfs_threshold"
        write_node "1" "/sys/module/ged/parameters/ged_boost_enable"
        write_node "1" "/sys/module/ged/parameters/ged_force_mdp_enable"
        write_node "1" "/sys/module/ged/parameters/ged_monitor_3D_fence_disable"
        cur_rr_int=$(settings get system peak_refresh_rate 2>/dev/null | cut -d. -f1)
        case "$cur_rr_int" in
            [0-9]*) [ "$cur_rr_int" -lt 60 ] 2>/dev/null && cur_rr_int=60 ;;
            *) cur_rr_int=60 ;;
        esac
        t_cpu_full=$(( 1000000000 / cur_rr_int ))
        t_cpu_half=$(( t_cpu_full / 2 ))
        if [ "$PROFILE" = "extreme" ]; then
            write_node "0" "/sys/module/ged/parameters/gpu_idle"
            write_node "0" "/sys/module/ged/parameters/ged_smart_boost"
            write_node "100" "/sys/module/ged/parameters/boost_upper_bound"
            # Disable Mali DVFS — freq dikunci via hardware PLL
            write_node "0" "/proc/mali/dvfs_enable"
            # Improve CPU response for the render thread (dynamic half-frame budget).
            write_node "$t_cpu_half" "/sys/module/ged/parameters/target_t_cpu_remained"
            # Dynamically route Mali/GPU IRQs to the big cores.
            big_mask=0
            max_cap=0
            for c in /sys/devices/system/cpu/cpu[0-9]*; do
                [ -d "$c" ] || continue
                cap=$(cat "$c/cpu_capacity" 2>/dev/null)
                [ -z "$cap" ] && cap=$(cat "$c/cpufreq/cpuinfo_max_freq" 2>/dev/null)
                [ -z "$cap" ] && cap=0
                [ "$cap" -gt "$max_cap" ] && max_cap="$cap"
            done
            for c in /sys/devices/system/cpu/cpu[0-9]*; do
                [ -d "$c" ] || continue
                id=$(basename "$c" | tr -d 'cpu')
                cap=$(cat "$c/cpu_capacity" 2>/dev/null)
                [ -z "$cap" ] && cap=$(cat "$c/cpufreq/cpuinfo_max_freq" 2>/dev/null)
                [ -z "$cap" ] && cap=0
                if [ "$cap" -ge "$max_cap" ] && [ "$max_cap" -gt 0 ]; then
                    big_mask=$(( big_mask | (1 << id) ))
                fi
            done
            [ "$big_mask" -eq 0 ] && big_mask=192
            gpu_irq_mask=$(printf "%x" "$big_mask")
            for irq_dir in /proc/irq/*/actions; do
                [ -f "$irq_dir" ] || continue
                irq_name=$(cat "$irq_dir" 2>/dev/null)
                case "$irq_name" in
                    *mali*|*gpu*|*g3d*|*kgsl*)
                        irq_num=$(echo "$irq_dir" | grep -Eo '/[0-9]+/' | tr -d '/')
                        [ -f "/proc/irq/$irq_num/smp_affinity" ] && \
                            write_node "$gpu_irq_mask" "/proc/irq/$irq_num/smp_affinity"
                        ;;
                esac
            done
        else
            write_node "1" "/sys/module/ged/parameters/gpu_idle"
            write_node "1" "/sys/module/ged/parameters/ged_smart_boost"
            write_node "80" "/sys/module/ged/parameters/boost_upper_bound"
            write_node "1" "/proc/mali/dvfs_enable"
            write_node "$t_cpu_full" "/sys/module/ged/parameters/target_t_cpu_remained"
        fi
        write_node "1" "/sys/module/ged/parameters/gx_force_cpu_boost"
        write_node "0" "/proc/gpufreq/gpufreq_aging_enable"


        # Disable MediaTek FPSGO in extreme mode (no FPS cap); enable it in performance mode.
        if [ "$PROFILE" = "extreme" ]; then
            write_node "0" "/sys/kernel/fpsgo/common/fpsgo_enable"
            write_node "0" "/sys/kernel/fpsgo/fbt/thrm_limit_cpu"
            write_node "85" "/sys/kernel/fpsgo/fbt/thrm_temp_th"
        else
            write_node "1" "/sys/kernel/fpsgo/common/fpsgo_enable"
            write_node "1" "/sys/kernel/fpsgo/common/force_onoff"
            write_node "1" "/sys/kernel/fpsgo/common/gpu_block_boost"
            write_node "1" "/sys/kernel/fpsgo/fbt/boost_ta"
            write_node "1" "/sys/kernel/fpsgo/fbt/ultra_rescue"
            write_node "0" "/sys/kernel/fpsgo/fbt/switch_idleprefer"
            write_node "0" "/sys/kernel/fpsgo/fbt/enable_switch_down_throttle"
            write_node "0" "/sys/kernel/fpsgo/fbt/light_loading_policy"
            write_node "0" "/sys/kernel/fpsgo/fbt/light_loading_policy_90"
            write_node "0" "/sys/kernel/fpsgo/fbt/llf_task_policy"
            write_node "0" "/sys/kernel/fpsgo/fbt/llf_task_policy_90"
            write_node "0" "/sys/kernel/fpsgo/fbt/thrm_limit_cpu"
            write_node "0" "/sys/kernel/fpsgo/fstb/fstb_soft_level"
        fi

        # Mali power policy — universal glob
        for pp in /sys/devices/platform/*mali*/power_policy \
                  /sys/devices/platform/soc/*mali*/power_policy \
                  /sys/class/misc/mali*/device/power_policy; do
            [ -e "$pp" ] && write_node "always_on" "$pp"
        done
        write_node "1" "/proc/mali/always_on"

        write_node "0" "/proc/mali/debug_log"

        uclamp_val=75
        stune_boost=15
        if [ "$PROFILE" = "extreme" ]; then
            uclamp_val=100
            stune_boost=25
        fi
        for u_node in "/dev/cpuset/top-app/cpu.uclamp.min" "/proc/sys/kernel/sched_util_clamp_min"; do
            if [ -e "$u_node" ]; then
                max_sc=100
                [ -e "/dev/cpuset/top-app/cpu.uclamp.max" ] && max_sc=$(cat "/dev/cpuset/top-app/cpu.uclamp.max" 2>/dev/null)
                if [ "$max_sc" -gt 100 ] 2>/dev/null; then
                    write_node "$(( (uclamp_val * 1024) / 100 ))" "$u_node"
                else
                    write_node "$uclamp_val" "$u_node"
                fi
            fi
        done
        write_node "1" "/dev/cpuset/top-app/cpu.uclamp.latency_sensitive"
        write_node "1" "/dev/cpuset/foreground/boost/cpu.uclamp.latency_sensitive"

        local max_cpu=7
        [ -e /sys/devices/system/cpu/present ] && max_cpu=$(cat /sys/devices/system/cpu/present 2>/dev/null | awk -F- '{print $NF}')
        write_node "0-$max_cpu" "/dev/cpuset/foreground/cpus"
        write_node "0-$max_cpu" "/dev/cpuset/foreground_window/cpus"
        write_node "0-1" "/dev/cpuset/background/cpus"
        write_node "0-2" "/dev/cpuset/system-background/cpus"
        write_node "0-$max_cpu" "/dev/cpuset/top-app/cpus"
        write_node "0-1" "/dev/cpuset/restricted/cpus"
        write_node "1" "/dev/stune/schedtune.sched_boost_enabled"
        write_node "5" "/dev/stune/schedtune.boost"
        write_node "0" "/dev/stune/schedtune.prefer_idle"
        write_node "10" "/dev/stune/foreground/schedtune.boost"
        write_node "$stune_boost" "/dev/stune/top-app/schedtune.boost"

        # CFS Low-Latency Scheduler & Hardware-Tiered VM Optimization (No eMMC drop_caches=3 stall)
        write_node "1" "/proc/sys/vm/compact_memory"
        local is_emmc_primary=0
        local has_ufs_primary=0
        for blk in /sys/block/sd*; do
            [ -d "$blk/queue" ] && has_ufs_primary=1
        done
        if [ "$has_ufs_primary" = "0" ]; then
            for blk in /sys/block/mmcblk*; do
                [ -f "$blk/device/ext_csd" ] && is_emmc_primary=1
                [ "$(cat "$blk/device/type" 2>/dev/null)" = "MMC" ] && is_emmc_primary=1
            done
        fi
        local total_ram_mb=0
        total_ram_mb=$(awk '/^MemTotal:/ {printf "%d", $2/1024}' /proc/meminfo 2>/dev/null)
        local ram_mb="${total_ram_mb:-4096}"
        [ "$ram_mb" -le 0 ] 2>/dev/null && ram_mb=4096
        local mfk_kb=$(( (ram_mb * 32 / 10 + 2048) / 4096 * 4096 ))
        [ "$mfk_kb" -lt 16384 ] && mfk_kb=16384
        [ "$mfk_kb" -gt 32768 ] && mfk_kb=32768
        local efk_kb=$mfk_kb
        local target_wsf=30

        if [ "$PROFILE" = "extreme" ]; then
            write_node "10000000" "/proc/sys/kernel/sched_latency_ns"
            write_node "3000000" "/proc/sys/kernel/sched_min_granularity_ns"
            write_node "2000000" "/proc/sys/kernel/sched_wakeup_granularity_ns"
            write_node "500000" "/proc/sys/kernel/sched_migration_cost_ns"
            write_node "60" "/proc/sys/kernel/sched_upmigrate"
            write_node "40" "/proc/sys/kernel/sched_downmigrate"
            write_node "0" "/proc/sys/kernel/sched_schedstats"
            write_node "1" "/proc/sys/kernel/sched_child_runs_first"
            write_node "0" "/proc/sys/kernel/sched_cstate_aware"
            write_node "10" "/proc/sys/vm/stat_interval"
            write_node "15" "/proc/sys/vm/vfs_cache_pressure"
            write_node "10" "/proc/sys/vm/swappiness"
            if [ "$is_emmc_primary" = "1" ]; then
                write_node "10" "/proc/sys/vm/dirty_ratio"
                write_node "5" "/proc/sys/vm/dirty_background_ratio"
            else
                write_node "20" "/proc/sys/vm/dirty_ratio"
                write_node "10" "/proc/sys/vm/dirty_background_ratio"
            fi
            if [ "$ram_mb" -le 4500 ]; then
                target_wsf=30
                [ "$is_emmc_primary" = "1" ] && efk_kb=8192 || efk_kb=12288
            else
                local step_mb=$(( (ram_mb * 75 + 5000) / 10000 ))
                local step_cap=64
                if [ "$is_emmc_primary" = "1" ]; then
                    step_mb=$(( (ram_mb * 60 + 5000) / 10000 ))
                    step_cap=54
                fi
                [ "$step_mb" -lt 32 ] && step_mb=32
                [ "$step_mb" -gt "$step_cap" ] && step_mb="$step_cap"
                [ ! -e /proc/sys/vm/extra_free_kbytes ] && step_mb=$(( step_mb + efk_kb / 2048 ))
                target_wsf=$(( (step_mb * 10000 + ram_mb / 2) / ram_mb ))
                [ "$target_wsf" -gt 85 ] && target_wsf=85
            fi
        else
            write_node "10000000" "/proc/sys/kernel/sched_latency_ns"
            write_node "3000000" "/proc/sys/kernel/sched_min_granularity_ns"
            write_node "2000000" "/proc/sys/kernel/sched_wakeup_granularity_ns"
            write_node "500000" "/proc/sys/kernel/sched_migration_cost_ns"
            write_node "65 80" "/proc/sys/kernel/sched_upmigrate"
            write_node "45 65" "/proc/sys/kernel/sched_downmigrate"
            write_node "0" "/proc/sys/kernel/sched_schedstats"
            write_node "0" "/proc/sys/kernel/sched_child_runs_first"
            write_node "1" "/proc/sys/kernel/sched_cstate_aware"
            write_node "1" "/proc/sys/vm/stat_interval"
            if [ "$ram_mb" -le 4500 ]; then
                write_node "35" "/proc/sys/vm/swappiness"
                target_wsf=25
                [ "$is_emmc_primary" = "1" ] && efk_kb=8192 || efk_kb=12288
            else
                write_node "15" "/proc/sys/vm/swappiness"
                local step_mb=$(( (ram_mb * 65 + 5000) / 10000 ))
                local step_cap=58
                if [ "$is_emmc_primary" = "1" ]; then
                    step_mb=$(( (ram_mb * 55 + 5000) / 10000 ))
                    step_cap=48
                    efk_kb=$(( (mfk_kb * 3 / 4 + 2048) / 4096 * 4096 ))
                fi
                [ "$step_mb" -lt 28 ] && step_mb=28
                [ "$step_mb" -gt "$step_cap" ] && step_mb="$step_cap"
                [ ! -e /proc/sys/vm/extra_free_kbytes ] && step_mb=$(( step_mb + efk_kb / 2048 ))
                target_wsf=$(( (step_mb * 10000 + ram_mb / 2) / ram_mb ))
                [ "$target_wsf" -gt 85 ] && target_wsf=85
            fi
            if [ "$is_emmc_primary" = "1" ]; then
                write_node "25" "/proc/sys/vm/vfs_cache_pressure"
                write_node "10" "/proc/sys/vm/dirty_ratio"
                write_node "5" "/proc/sys/vm/dirty_background_ratio"
                write_node "400" "/proc/sys/vm/dirty_expire_centisecs"
                write_node "150" "/proc/sys/vm/dirty_writeback_centisecs"
            else
                write_node "20" "/proc/sys/vm/vfs_cache_pressure"
                write_node "20" "/proc/sys/vm/dirty_ratio"
                write_node "10" "/proc/sys/vm/dirty_background_ratio"
                write_node "500" "/proc/sys/vm/dirty_expire_centisecs"
                write_node "200" "/proc/sys/vm/dirty_writeback_centisecs"
            fi
        fi
        write_node "$mfk_kb" "/proc/sys/vm/min_free_kbytes"
        write_node "$target_wsf" "/proc/sys/vm/watermark_scale_factor"
        write_node "$efk_kb" "/proc/sys/vm/extra_free_kbytes"

        write_node "0" "/proc/sys/vm/watermark_boost_factor"
        write_node "980000" "/proc/sys/kernel/sched_rt_runtime_us"
        write_node "1000000" "/proc/sys/kernel/sched_rt_period_us"
        if [ -e "/sys/kernel/mm/lru_gen/enabled" ]; then
            enable_mglru
            write_node "1000" "/sys/kernel/mm/lru_gen/min_ttl_ms"
        fi
        write_node "850" "/proc/sys/vm/extfrag_threshold"
        local cur_swap_val=$(cat /proc/sys/vm/swappiness 2>/dev/null)
        if [ -n "$cur_swap_val" ]; then
            local direct_swap=$(( cur_swap_val <= 20 ? (cur_swap_val < 5 ? cur_swap_val : 5) : (cur_swap_val / 2) ))
            write_node "$direct_swap" "/proc/sys/vm/direct_swappiness"
            local memcg_swap=$(( cur_swap_val == 0 ? 0 : (cur_swap_val < 10 ? 10 : (cur_swap_val > 60 ? 60 : cur_swap_val)) ))
            for cg_sw in /dev/memcg/apps/memory.swappiness /dev/memcg/memory.swappiness /sys/fs/cgroup/memory/apps/memory.swappiness; do
                [ -e "$cg_sw" ] && write_node "$memcg_swap" "$cg_sw"
            done
        fi
        write_node "0" "/proc/sys/vm/oom_dump_tasks"
        write_node "80" "/proc/sys/vm/overcommit_ratio"
        write_node "1" "/proc/sys/vm/compact_unevictable_allowed"
        write_node "32" "/proc/sys/kernel/sched_nr_migrate"
        write_node "40" "/proc/sys/kernel/perf_cpu_time_max_percent"
        write_node "1" "/proc/sys/kernel/sched_boost"
        write_node "512" "/proc/sys/kernel/random/read_wakeup_threshold"
        write_node "2048" "/proc/sys/kernel/random/write_wakeup_threshold"

        # Universal Dynamic Multi-Tier Storage Classifier (Anti-Hardcode & Anti-Freeze)
        classify_storage_device() {
            local dev_dir="$1"
            local dev_name
            dev_name=$(basename "$dev_dir")

            # 1. Skip virtual, loop, and zram
            [ -d "$dev_dir/loop" ] && echo "virtual" && return
            case "$dev_name" in
                loop*|ram*|zram*) echo "virtual"; return ;;
            esac

            # 2. Check SCSI / UFS / NVMe / USB
            local real_path
            real_path=$(readlink -f "$dev_dir" 2>/dev/null)
            case "$real_path" in
                *nvme*) echo "nvme"; return ;;
                *usb*) echo "usb"; return ;;
            esac

            # Check UFS Host Controller ancestry (ufshcd, clkgate, ufs_features, ufshci)
            for anc in "$dev_dir" "$dev_dir/device" "$dev_dir/device/.." "$dev_dir/device/../.." "$dev_dir/device/../../.." "$dev_dir/device/../../../.."; do
                [ -d "$anc" ] || continue
                local drv
                drv=$(readlink "$anc/driver" 2>/dev/null)
                case "$drv" in
                    *ufshcd*|*ufs*) echo "ufs"; return ;;
                esac
                if [ -e "$anc/clkgate_delay_ms" ] || [ -e "$anc/manual_gc_status" ] || [ -e "$anc/device_descriptor/ufs_features" ]; then
                    echo "ufs"; return
                fi
                local of_n
                of_n=$(readlink "$anc/of_node" 2>/dev/null)
                case "$of_n" in
                    *ufs*) echo "ufs"; return ;;
                esac
            done

            # 3. Dynamic MMC Multi-Tier Ground Truth (eMMC vs MicroSD)
            # Only evaluate MMC subsystem candidates (mmcblk*, /mmc_host/, /bus/mmc/)
            local is_mmc=0
            case "$dev_name" in
                mmcblk*) is_mmc=1 ;;
            esac
            case "$real_path" in
                */mmc_host/*|*/bus/mmc/*) is_mmc=1 ;;
            esac

            if [ "$is_mmc" = "1" ]; then
                # Tier 1: Kernel MMC Driver Card Type
                if [ -f "$dev_dir/device/type" ]; then
                    local dev_type
                    dev_type=$(cat "$dev_dir/device/type" 2>/dev/null | tr '[:lower:]' '[:upper:]')
                    if [ "$dev_type" = "MMC" ]; then
                        echo "emmc"; return
                    elif [ "$dev_type" = "SD" ] || [ "$dev_type" = "SDCOMBO" ]; then
                        echo "sd"; return
                    fi
                fi

                # Tier 2: JEDEC Register vs SD Spec Probing
                if [ -f "$dev_dir/device/ext_csd" ] || [ -f "$dev_dir/device/life_time" ]; then
                    echo "emmc"; return
                fi
                if [ -f "$dev_dir/device/scr" ] || [ -f "$dev_dir/device/ssr" ] || [ -f "$dev_dir/device/speedclass" ]; then
                    echo "sd"; return
                fi

                # Tier 3: Companion Boot / RPMB Hardware Partitions
                if [ -e "/sys/block/${dev_name}boot0" ] || [ -e "/sys/block/${dev_name}rpmb" ]; then
                    echo "emmc"; return
                fi

                # Tier 4: Ancestry & Removable Flag
                case "$real_path" in
                    *externdevice*|*external*) echo "sd"; return ;;
                    *bootdevice*|*emmc*) echo "emmc"; return ;;
                esac
                if [ "$(cat "$dev_dir/removable" 2>/dev/null)" = "1" ]; then
                    echo "sd"; return
                fi

                echo "emmc"; return
            fi

            echo "generic"
        }

        # Apply profile-specific dynamic storage tuning per classified device
        for blk in /sys/block/*; do
            [ -d "$blk/queue" ] || continue
            # Skip read-only devices (EROFS, read-only system)
            [ "$(cat "$blk/ro" 2>/dev/null)" = "1" ] && continue

            local st_type
            st_type=$(classify_storage_device "$blk")
            [ "$st_type" = "virtual" ] && continue

            local q="$blk/queue"
            write_node "0" "$q/add_random"
            write_node "0" "$q/rotational"
            write_node "2" "$q/rq_affinity"
            [ "$PROFILE" = "extreme" ] && write_node "0" "$q/iostats"

            case "$st_type" in
                "emmc")
                    # eMMC 5.1: Half-Duplex serial bus. Keep read-ahead=128KB, nr_requests=64, rq_affinity=1
                    local emmc_ra=128
                    local emmc_nr=64
                    local emmc_wbt=50000
                    [ "$PROFILE" = "powersave" ] && emmc_ra=64 && emmc_nr=32 && emmc_wbt=100000
                    [ "$PROFILE" = "performance" ] && emmc_wbt=30000
                    [ "$PROFILE" = "extreme" ] && emmc_wbt=35000
                    write_node "1" "$q/rq_affinity"
                    write_node "$emmc_ra" "$q/read_ahead_kb"
                    write_node "$emmc_nr" "$q/nr_requests"
                    write_node "$emmc_wbt" "$q/wbt_lat_usec"

                    # Select best available scheduler for eMMC dynamically
                    local avail_sched
                    avail_sched=$(cat "$q/scheduler" 2>/dev/null)
                    for s in bfq mq-deadline deadline cfq noop; do
                        if echo "$avail_sched" | grep -qw "$s"; then
                            write_node "$s" "$q/scheduler"
                            break
                        fi
                    done
                    # Tune BFQ / Deadline if exposed
                    write_node "0" "$q/iosched/slice_idle"
                    write_node "1" "$q/iosched/low_latency"
                    write_node "100" "$q/iosched/timeout_sync"
                    write_node "50" "$q/iosched/read_expire"
                    write_node "2" "$q/iosched/writes_starved"
                    ;;
                "sd")
                    # External MicroSD: Sequential throughput for game OBB/assets
                    local sd_ra=256
                    [ "$PROFILE" = "extreme" ] && sd_ra=512
                    [ "$PROFILE" = "powersave" ] && sd_ra=128
                    write_node "$sd_ra" "$q/read_ahead_kb"
                    write_node "128" "$q/nr_requests"

                    local avail_sched
                    avail_sched=$(cat "$q/scheduler" 2>/dev/null)
                    for s in mq-deadline deadline bfq noop; do
                        if echo "$avail_sched" | grep -qw "$s"; then
                            write_node "$s" "$q/scheduler"
                            break
                        fi
                    done
                    ;;
                "ufs"|"nvme"|*)
                    # UFS / NVMe: High-Throughput multi-queue
                    local ufs_ra=512
                    [ "$PROFILE" = "extreme" ] && ufs_ra=1024
                    [ "$PROFILE" = "powersave" ] && ufs_ra=256
                    write_node "$ufs_ra" "$q/read_ahead_kb"
                    write_node "128" "$q/nr_requests"
                    [ "$PROFILE" = "extreme" ] && write_node "256" "$q/nr_requests"

                    local avail_sched
                    avail_sched=$(cat "$q/scheduler" 2>/dev/null)
                    for s in none noop mq-deadline kyber deadline; do
                        if echo "$avail_sched" | grep -qw "$s"; then
                            write_node "$s" "$q/scheduler"
                            break
                        fi
                    done
                    ;;
            esac
        done
        for ufs in /sys/devices/platform/soc/*ufshc* /sys/devices/platform/bootdevice /sys/devices/platform/*ufshc*; do
            [ -d "$ufs" ] || continue
            write_node "1000" "$ufs/clkgate_delay_ms"
            write_node "0" "$ufs/clkgate_delay_ms_perf"
            write_node "1000" "$ufs/clkgate_delay_ms_pwr_save"
            write_node "0" "$ufs/auto_hibern8_enable"
        done

        # Network Gaming Stack
        cmd wifi force-low-latency-mode enabled >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_slow_start_after_idle=0 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_low_latency=1 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_autocorking=0 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_notsent_lowat=16384 >/dev/null 2>&1
        sysctl -w net.core.netdev_max_backlog=5000 >/dev/null 2>&1

        # Zero-Risk Video & Compositor Safety: Do not force latch_unsignaled, early_phase, or disable_backpressure
        # to ensure zero regressions in hardware video decoding (Twitter, TikTok, YouTube).
        if which resetprop >/dev/null 2>&1; then
            resetprop -p --delete debug.sf.early_phase_offset_ns 2>/dev/null
            resetprop -p --delete debug.sf.early_app_phase_offset_ns 2>/dev/null
            resetprop -p --delete debug.sf.disable_backpressure 2>/dev/null
            resetprop -p --delete debug.sf.enable_gl_backpressure 2>/dev/null
            resetprop -p --delete debug.sf.latch_unsignaled 2>/dev/null
        fi

        if which resetprop >/dev/null 2>&1; then
            for p in debug.renderengine.backend \
                     debug.hwui.renderer \
                     debug.hwui.use_buffer_age \
                     debug.hwui.fps_divisor \
                     debug.sf.early_gl_phase_offset_ns \
                     debug.sf.high_fps_early_phase_offset_ns \
                     debug.sf.high_fps_early_gl_phase_offset_ns \
                     debug.sf.high_fps_late_app_phase_offset_ns \
                     debug.composition.type \
                     persist.sys.composition.type \
                     ro.hwui.render_dirty_regions; do
                resetprop -p --delete "$p" 2>/dev/null
            done
        fi
        setprop vendor.perf.gestureFlingBoost.enable 1 2>/dev/null
        setprop vendor.perf.gestureflingboost.enable true 2>/dev/null

        peak_rr=$(settings get system peak_refresh_rate 2>/dev/null)
        if [ -n "$peak_rr" ] && [ "$peak_rr" != "null" ]; then
            if [ ! -f "/dev/lynx_orig_min_rr" ]; then
                orig_min=$(settings get system min_refresh_rate 2>/dev/null)
                echo "${orig_min:-60.0}" > "/dev/lynx_orig_min_rr"
            fi
            settings put system min_refresh_rate "$peak_rr" 2>/dev/null
        fi

        for tn in /sys/class/touch/touch_dev/touch_game_mode \
                 /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                 /proc/touchscreen/game_mode \
                 /sys/devices/platform/goodix_ts.*/game_mode \
                 /sys/devices/platform/tp_wake_switch/game_mode \
                 /sys/devices/virtual/input/input*/touch_game_mode; do
            write_node "1" "$tn"
        done

        # Network Low Latency
        sysctl -w net.ipv4.tcp_low_latency=1 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_autocorking=0 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_fastopen=3 >/dev/null 2>&1
        sysctl -w net.ipv4.tcp_notsent_lowat=16384 >/dev/null 2>&1
        for ps_node in /sys/module/wlan/parameters/power_save /sys/module/bcmdhd/parameters/op_mode; do
            write_node "0" "$ps_node"
        done

        # Multi-SoC GPU & Display IRQ SMP Affinity
        for irq in $(grep -iE "mali|kgsl|adreno|msm_drm|mdss" /proc/interrupts 2>/dev/null | awk '{print $1}' | tr -d ':'); do
            write_node "3f" "/proc/irq/$irq/smp_affinity"
        done

        GAME_LIBS="com.miHoYo., com.miHoYo.GenshinImpact, com.activision., com.epicgames, com.dts., UnityMain, libunity.so, libil2cpp.so, libmain.so, libcri_vip_unity.so, libopus.so, libxlua.so, libUE4.so, libAsphalt9.so, libnative-lib.so, libRiotGamesApi.so, libResources.so, libagame.so, libapp.so, libflutter.so, libMSDKCore.so, libFIFAMobileNeon.so, libUnreal.so, libEOSSDK.so, libcocos2dcpp.so, libfb.so"
        write_node "$GAME_LIBS" "/proc/sys/kernel/sched_lib_name"
        write_node "255" "/proc/sys/kernel/sched_lib_mask_force"

        sf="/sys/kernel/debug/sched_features"
        [ -f "$sf" ] || sf="/d/sched_features"
        if [ -f "$sf" ]; then
            for feat in "NO_GENTLE_FAIR_SLEEPERS" "START_DEBIT" "NO_NEXT_BUDDY" "LAST_BUDDY" "WAKEUP_PREEMPTION" "NO_HRTICK" "NO_DOUBLE_TICK"; do
                echo "$feat" > "$sf" 2>/dev/null
            done
        fi

        tz_base="/dev/lynx_thermal_zone_baseline"
        if [ ! -d "$tz_base" ]; then
            mkdir -p "$tz_base" 2>/dev/null
            for tz in /sys/class/thermal/thermal_zone*; do
                [ -d "$tz" ] || continue
                tz_id=$(basename "$tz")
                [ -r "$tz/mode" ] && cat "$tz/mode" 2>/dev/null > "$tz_base/${tz_id}.mode"
                [ -r "$tz/trip_point_0_temp" ] && cat "$tz/trip_point_0_temp" 2>/dev/null > "$tz_base/${tz_id}.trip0"
            done
        fi
        is_safe_tz_override() {
            local tz_t
            tz_t=$(cat "$1/type" 2>/dev/null | tr '[:upper:]' '[:lower:]')
            case "$tz_t" in
                *battery*|*bms*|*bcct*|*chg*|mtkts*|*quiet-therm*|*skin-therm*|*xo-therm*|*msm-therm*|*panel*|*backlight*|*modem*|*pm*|*sysrst*|*shutdown*|*rst*) return 1 ;;
            esac
            return 0
        }
        if [ "$PROFILE" = "extreme" ]; then
            write_node "0" "/proc/cpufreq/cpufreq_imax_thermal_protect"
            for tz in /sys/class/thermal/thermal_zone*; do
                [ -d "$tz" ] || continue
                is_safe_tz_override "$tz" || continue
                # Never disable thermal zone modes — keep hardware critical shutdown armed!
                write_node "85000" "$tz/trip_point_0_temp"
            done
        else
            write_node "1" "/proc/cpufreq/cpufreq_imax_thermal_protect"
            for tz in /sys/class/thermal/thermal_zone*; do
                [ -d "$tz" ] || continue
                is_safe_tz_override "$tz" || continue
                write_node "enabled" "$tz/mode"
                write_node "75000" "$tz/trip_point_0_temp"
            done
        fi

        # Async Fast Background Fork (Zero-delay profile completion)
        (
            if [ "$PROFILE" = "extreme" ] || [ -f "/dev/lynx_extreme_charging" ]; then
                cmd thermalservice override-status 0 2>/dev/null
            else
                cmd thermalservice reset 2>/dev/null
            fi
            cmd wifi set-power-save-mode 0 2>/dev/null
            cmd wifi force-low-latency-mode enabled 2>/dev/null

            for proc in "surfaceflinger" "android.hardware.graphics.composer" "vendor.qti.hardware.display.composer" "vendor.mediatek.hardware.pq"; do
                for pid in $(pgrep -f "$proc" 2>/dev/null); do
                    renice -n -20 -p "$pid" 2>/dev/null
                    write_node "$pid" "/dev/cpuset/top-app/cgroup.procs"
                done
            done

            for proc in $OEM_TARGET_PROCS; do
                for pid in $(pidof "$proc" 2>/dev/null); do
                    kill -STOP "$pid" 2>/dev/null
                done
            done
            for jpid in $(pgrep -f "com.xiaomi.joyose" 2>/dev/null); do
                kill -STOP "$jpid" 2>/dev/null
            done
        ) >/dev/null 2>&1 &

        # MediaTek DVFSRC / Interconnect & DDR RAM Clock Lock (4.266 GHz peak memory bandwidth)
        if [ "$PROFILE" = "extreme" ]; then
            for dvfsrc_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_force_vcore_dvfs_opp; do
                write_node "0" "$dvfsrc_node"
            done
            for ddr_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_req_ddr_opp; do
                write_node "0" "$ddr_node"
            done
            for m_dir in /sys/devices/platform/*mali* /sys/devices/platform/soc/*mali* /sys/class/misc/mali*/device; do
                [ -d "$m_dir" ] || continue
                write_node "25" "$m_dir/js_scheduling_period"
                write_node "20" "$m_dir/dvfs_period"
            done
        else
            for ddr_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_req_ddr_opp; do
                write_node "0" "$ddr_node"
            done
            for dvfsrc_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_force_vcore_dvfs_opp; do
                write_node "-1" "$dvfsrc_node"
            done
            for m_dir in /sys/devices/platform/*mali* /sys/devices/platform/soc/*mali* /sys/class/misc/mali*/device; do
                [ -d "$m_dir" ] || continue
                write_node "50" "$m_dir/js_scheduling_period"
                write_node "30" "$m_dir/dvfs_period"
            done
        fi

        # ── Extreme Charging & Bypass Alignment ─────────────────────────────
        if [ "$PROFILE" = "extreme" ]; then
            cfg_bypass="false"
            cfg_max=80
            for c_path in "/data/adb/modules/Lynx/config.json" "/data/adb/lynx/config.json" "/data/user/0/com.noir.lynx/files/config.json" "/data/user/0/com.noir.lynx.debug/files/config.json"; do
                if [ -f "$c_path" ]; then
                    cfg_bypass=$(awk -F': ' '/"bypass_enabled"/ {print $2}' "$c_path" 2>/dev/null | grep -q "true" && echo "true" || echo "false")
                    cfg_max=$(awk -F': ' '/"max_battery_percent"/ {gsub(/[^0-9]/,"",$2); print $2}' "$c_path" 2>/dev/null)
                    [ -z "$cfg_max" ] && cfg_max=80
                    break
                fi
            done

            cur_cap=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null || echo 50)
            if [ "$cfg_bypass" = "true" ] && { [ "$cur_cap" -ge "$cfg_max" ] || [ "$cur_cap" -ge 100 ]; }; then
                has_hw_bypass=0
                [ -e /sys/devices/platform/charger/bypass_charger ] && has_hw_bypass=1
                [ -e /sys/class/power_supply/battery/device/smart_charging ] && has_hw_bypass=1
                [ -e /sys/class/power_supply/battery/smart_charging_activation ] && has_hw_bypass=1
                [ -e /sys/class/power_supply/battery/store_mode ] && has_hw_bypass=1
                [ -e /sys/class/power_supply/battery/batt_slate_mode ] && has_hw_bypass=1

                has_cp=0
                if [ -d /sys/class/power_supply/smb1390 ] || [ -d /sys/class/power_supply/smb1396 ] || [ -d /sys/class/power_supply/charge_pump ] || [ -d /sys/class/power_supply/charge_pump_master ]; then
                    has_cp=1
                fi

                write_node "0" "/sys/class/power_supply/battery/input_suspend"
                write_chg_ma "6000" "/sys/devices/platform/charger/input_current"
                write_node "4500000" "/sys/class/power_supply/usb/current_max"
                write_node "4500000" "/sys/class/power_supply/main/current_max"
                write_node "1" "/sys/devices/platform/charger/bypass_charger"
                write_node "1" "/sys/class/power_supply/battery/device/smart_charging"
                write_node "1" "/sys/class/power_supply/battery/smart_charging_activation"
                write_node "$has_cp" "/sys/class/qcom-battery/direct_charging"
                write_node "1" "/sys/class/power_supply/battery/store_mode"
                write_node "1" "/sys/class/power_supply/battery/batt_slate_mode"
                write_node "0" "/sys/devices/platform/charger/enable_sc"
                write_node "$cur_cap" "/sys/devices/platform/charger/sc_tuisoc"
                write_node "0" "/sys/devices/platform/charger/sc_ibat_limit"
                write_node "0" "/sys/devices/platform/charger/chg1_current"
                write_node "0" "/sys/devices/platform/charger/chg2_current"

                if [ "$has_hw_bypass" = "1" ]; then
                    write_node "0" "/sys/class/power_supply/battery/constant_charge_current"
                    write_node "0" "/sys/class/power_supply/battery/constant_charge_current_max"
                    write_node "0" "/sys/class/power_supply/battery/charging_enabled"
                else
                    # Single-Path Float Mode: Keep charging_enabled=1 and clamp to tiny float current (~100mA)
                    write_node "100000" "/sys/class/power_supply/battery/constant_charge_current"
                    write_node "100000" "/sys/class/power_supply/battery/constant_charge_current_max"
                    write_node "1" "/sys/class/power_supply/battery/charging_enabled"
                fi
            else
                write_node "0" "/sys/devices/platform/charger/bypass_charger"
                write_node "0" "/sys/devices/platform/charger/sw_jeita"
                write_node "1" "/sys/devices/platform/charger/pe20"
                write_node "1" "/sys/devices/platform/charger/pe40"
                write_node "68" "/sys/devices/platform/charger/pdc_max_watt"
                write_chg_ma "6000" "/sys/devices/platform/charger/input_current"
                write_chg_ma "6000" "/sys/devices/platform/charger/chg1_current"
                write_chg_ma "6000" "/sys/devices/platform/charger/chg2_current"
                write_node "8000" "/sys/devices/platform/charger/sc_ibat_limit"
                write_node "0" "/sys/devices/platform/charger/enable_sc"
                write_node "0" "/sys/devices/platform/charger/BatteryNotify"
                write_node "0" "/sys/devices/platform/charger/BN_TestMode"
                write_node "0" "/sys/class/power_supply/battery/input_suspend"
                write_node "1" "/sys/class/power_supply/battery/charging_enabled"
                usb_cap="3000000"
                [ -f /sys/class/power_supply/usb/hw_current_max ] && read -r hw_cap < /sys/class/power_supply/usb/hw_current_max 2>/dev/null && [ "${hw_cap:-0}" -ge 1500000 ] 2>/dev/null && [ "$hw_cap" -le 3000000 ] 2>/dev/null && usb_cap="$hw_cap"
                if [ -d /sys/class/power_supply/smb1390 ] || [ -d /sys/class/power_supply/smb1396 ] || [ -d /sys/class/power_supply/charge_pump ] || [ -d /sys/class/power_supply/charge_pump_master ]; then
                    usb_cap="6000000"
                fi
                write_node "3150000" "/sys/class/power_supply/battery/constant_charge_current_max"
                write_node "3150000" "/sys/class/power_supply/battery/constant_charge_current"
                write_node "$usb_cap" "/sys/class/power_supply/main/current_max"
                write_node "$usb_cap" "/sys/class/power_supply/usb/current_max"
                write_node "0" "/sys/class/qcom-battery/restricted_charging"
                write_node "3150" "/sys/class/qcom-battery/restrict_cur"
                write_node "1" "/sys/class/power_supply/battery/fastcharge_mode"
            fi
        else
            # Non-extreme profiles: release bypass locks if battery is below 100%
            cur_cap=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null || echo 50)
            if [ "$cur_cap" -lt 100 ]; then
                write_node "0" "/sys/devices/platform/charger/bypass_charger"
                write_node "0" "/sys/devices/platform/charger/enable_sc"
                write_node "0" "/sys/devices/platform/charger/BatteryNotify"
                write_node "6000" "/sys/devices/platform/charger/sc_ibat_limit"
                write_chg_ma "5376" "/sys/devices/platform/charger/chg1_current"
                write_chg_ma "5376" "/sys/devices/platform/charger/chg2_current"
                write_node "1" "/sys/class/power_supply/battery/charging_enabled"
                write_node "0" "/sys/class/power_supply/battery/input_suspend"
            fi
        fi

        setprop lynx.mode "$PROFILE"
        ;;

    powersave)
        for c in /sys/devices/system/cpu/cpu[0-9]*; do
            [ -d "$c" ] || continue
            write_node "1" "$c/online"
        done

        for p in /sys/devices/system/cpu/cpufreq/policy*; do
            [ -d "$p" ] || continue
            chmod 644 "$p/scaling_min_freq" "$p/scaling_max_freq" 2>/dev/null
            pol_num=$(basename "$p" | tr -dc '0-9')
            dyn_gov=$(pick_dynamic_gov "$p")
            write_node "$dyn_gov" "$p/scaling_governor"
            for gdir in "$p/schedutil" "$p/walt" "$p/sugov_ext"; do
                [ -d "$gdir" ] || continue
                write_node "20000" "$gdir/up_rate_limit_us"
                write_node "500" "$gdir/down_rate_limit_us"
                write_node "99" "$gdir/hispeed_load"
                write_node "0" "$gdir/iowait_boost_enable"
                write_node "0" "$gdir/pl"
            done

            min_freq=$(cat "$p/cpuinfo_min_freq" 2>/dev/null)
            max_freq=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)
            avail_f=$(cat "$p/scaling_available_frequencies" 2>/dev/null)
            sorted_f=$(echo "$avail_f" | tr -s ' ' '
' | sort -n)
            if [ -z "$max_freq" ]; then
                max_freq=$(echo "$sorted_f" | tail -n 1)
            fi
            if [ -z "$min_freq" ]; then
                min_freq=$(echo "$sorted_f" | head -n 1)
            fi
            [ -n "$min_freq" ] && write_node "$min_freq" "$p/scaling_min_freq"
            if [ -n "$max_freq" ]; then
                if [ "$pol_num" = "0" ]; then
                    raw_cap=$(( max_freq * 65 / 100 ))
                else
                    raw_cap=$(( max_freq * 55 / 100 ))
                fi
                snapped_cap=""
                for f in $sorted_f; do
                    if [ "$f" -le "$raw_cap" ] 2>/dev/null; then
                        snapped_cap="$f"
                    fi
                done
                [ -z "$snapped_cap" ] && snapped_cap="$raw_cap"
                [ -n "$min_freq" ] && [ "$snapped_cap" -lt "$min_freq" ] 2>/dev/null && snapped_cap="$min_freq"
                write_node "$snapped_cap" "$p/scaling_max_freq"
            fi
        done

        for np in /sys/devices/system/cpu/cpu*/core_ctl/not_preferred; do
            [ -f "$np" ] && write_node "0 0 0 0" "$np"
        done

        # Respect user preferred architecture or preserve Hybrid (2) / EAS (1)
        if [ -f /data/adb/lynx/preferred_architecture ]; then
            pref_arch=$(cat /data/adb/lynx/preferred_architecture 2>/dev/null | tr -d '[:space:]' | tr '[:upper:]' '[:lower:]')
            if [ "$pref_arch" = "hybrid" ]; then
                write_node "2" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "eas" ]; then
                write_node "1" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "hmp" ]; then
                write_node "0" "/sys/devices/system/cpu/eas/enable"
            fi
        elif [ -f /sys/devices/system/cpu/eas/enable ]; then
            cur_eas=$(cat /sys/devices/system/cpu/eas/enable 2>/dev/null | tr '[:upper:]' '[:lower:]')
            case "$cur_eas" in
                *hybrid*|2) write_node "2" "/sys/devices/system/cpu/eas/enable" ;;
                *) write_node "1" "/sys/devices/system/cpu/eas/enable" ;;
            esac
        fi
        write_node "0" "/sys/devices/system/cpu/perf/enable"

        write_node "1" "/proc/cpufreq/cpufreq_power_mode"
        write_node "0" "/proc/cpufreq/cpufreq_cci_mode"
        write_node "0" "/proc/cpufreq/cpufreq_imax_enable"
        write_node "0" "/proc/cpufreq/cpufreq_sched_disable"
        write_node "1" "/proc/cpuidle/control/armpll_mode"
        write_node "0" "/proc/cpuidle/control/buck_mode"
        for dvfsrc_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_force_vcore_dvfs_opp \
                           /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_req_ddr_opp; do
            write_node "-1" "$dvfsrc_node"
        done
        for m_dir in /sys/devices/platform/*mali* /sys/devices/platform/soc/*mali* /sys/class/misc/mali*/device; do
            [ -d "$m_dir" ] || continue
            write_node "100" "$m_dir/js_scheduling_period"
            write_node "100" "$m_dir/dvfs_period"
        done

        write_node "1" "/proc/ppm/enabled"
        write_node "0 0" "/proc/ppm/policy_status"
        write_node "1 1" "/proc/ppm/policy_status"
        write_node "2 1" "/proc/ppm/policy_status"
        write_node "3 1" "/proc/ppm/policy_status"
        write_node "4 1" "/proc/ppm/policy_status"
        write_node "5 1" "/proc/ppm/policy_status"
        write_node "6 1" "/proc/ppm/policy_status"
        write_node "7 1" "/proc/ppm/policy_status"
        write_node "8 1" "/proc/ppm/policy_status"
        write_node "9 1" "/proc/ppm/policy_status"
        write_node "1" "/proc/ppm/cpi/cpi_enabled"

        c_idx=0
        for p in /sys/devices/system/cpu/cpufreq/policy*; do
            [ -d "$p" ] || continue
            cur_max=$(cat "$p/scaling_max_freq" 2>/dev/null)
            cur_min=$(cat "$p/scaling_min_freq" 2>/dev/null)
            if [ -f /proc/ppm/policy/hard_userlimit_max_cpu_freq ]; then
                [ -n "$cur_max" ] && write_node "$c_idx $cur_max" "/proc/ppm/policy/hard_userlimit_max_cpu_freq"
                [ -n "$cur_min" ] && write_node "$c_idx $cur_min" "/proc/ppm/policy/hard_userlimit_min_cpu_freq"
            fi
            c_idx=$(( c_idx + 1 ))
        done

        little_cpus=$(cat /sys/devices/system/cpu/cpufreq/policy0/related_cpus /sys/devices/system/cpu/cpufreq/policy0/affected_cpus 2>/dev/null | head -n1)
        for c in /sys/devices/system/cpu/cpu[0-9]*; do
            [ -d "$c" ] || continue
            cid="${c##*cpu}"
            [ "$cid" = "0" ] && continue
            case " $little_cpus " in
                *" $cid "*) [ -e "$c/online" ] && write_node "1" "$c/online" ;;
                *) [ -e "$c/online" ] && write_node "0" "$c/online" ;;
            esac
        done

        for dev in /sys/class/devfreq/*; do
            [ -d "$dev" ] || continue
            case "$dev" in
                *ufshc*|*cpubw*|*gpubw*|*llccbw*|*l3-cpu*|*bus_ddr*)
                    write_node "powersave" "$dev/governor"
                    ;;
            esac
        done

        write_node "0" "/proc/gpufreq/gpufreq_opp_freq"
        if grep -q "is enabled" /proc/gpufreq/gpufreq_fixed_freq_volt 2>/dev/null; then
            write_node "0 0" "/proc/gpufreq/gpufreq_fixed_freq_volt"
        fi
        if [ -f "/proc/gpufreq/gpufreq_opp_dump" ]; then
            opp_top=$(head -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
            opp_bot=$(tail -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
            peak_f=$(echo "$opp_top" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
            min_f=$(echo "$opp_bot" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
            last_idx=$(echo "$opp_bot" | awk -F'[][]' '{print int($2)}')
            [ -z "$last_idx" ] && last_idx="48"
            write_node "$last_idx" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
            [ -n "$min_f" ] && write_node "$min_f" "/sys/module/ged/parameters/gpu_cust_boost_freq"
            [ -n "$min_f" ] && write_node "$min_f" "/sys/module/ged/parameters/gpu_bottom_freq"
            if [ -n "$peak_f" ]; then
                ps_target=$(( peak_f * 65 / 100 ))
                ps_opp_line=$(awk -v t="$ps_target" '{
                    match($0, /freq = [0-9]+/);
                    f = substr($0, RSTART+7, RLENGTH-7) + 0;
                    if (f >= t) last_line = $0;
                } END { print last_line }' /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
                ps_cap_f=$(echo "$ps_opp_line" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
                ps_cap_idx=$(echo "$ps_opp_line" | awk -F'[][]' '{print int($2)}')
                [ -n "$ps_cap_idx" ] && write_node "$ps_cap_idx" "/sys/kernel/ged/hal/custom_upbound_gpu_freq"
                [ -n "$ps_cap_f" ] && write_node "$ps_cap_f" "/sys/module/ged/parameters/gpu_cust_upbound_freq"
            fi
        else
            write_node "48" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
        fi
        for i in 0 1 2 3 4 5 6 7 8; do
            write_node "$i 1 1" "/proc/gpufreq/gpufreq_limit_table"
        done
        write_node "0" "/sys/kernel/ged/hal/gpu_boost_level"
        write_node "0" "/sys/kernel/ged/hal/dvfs_margin_value"
        write_node "0" "/sys/module/ged/parameters/boost_gpu_enable"
        write_node "0" "/sys/module/ged/parameters/ged_smart_boost"
        write_node "0" "/sys/module/ged/parameters/enable_gpu_boost"
        write_node "0" "/sys/module/ged/parameters/enable_cpu_boost"
        write_node "0" "/sys/module/ged/parameters/gx_game_mode"
        write_node "0" "/sys/module/ged/parameters/gx_boost_on"
        write_node "0" "/sys/module/ged/parameters/ged_boost_enable"
        write_node "0" "/sys/module/ged/parameters/boost_amp"
        write_node "0" "/sys/kernel/fpsgo/common/gpu_block_boost"
        write_node "1" "/sys/kernel/fpsgo/common/fpsgo_enable"
        write_node "1" "/sys/kernel/fpsgo/fbt/thrm_limit_cpu"
        write_node "55" "/sys/kernel/fpsgo/fbt/thrm_temp_th"
        for pp in /sys/devices/platform/*mali*/power_policy /sys/devices/platform/soc/*mali*/power_policy; do
            [ -e "$pp" ] && write_node "coarse_demand" "$pp"
        done
        write_node "0" "/proc/mali/always_on"
        write_node "1" "/proc/mali/dvfs_enable"
        num_pwr=$(cat "/sys/class/kgsl/kgsl-3d0/num_pwrlevels" 2>/dev/null)
        [ -n "$num_pwr" ] && [ "$num_pwr" -gt 1 ] && write_node "$((num_pwr - 1))" "/sys/class/kgsl/kgsl-3d0/min_pwrlevel"
        write_node "0" "/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost"
        write_node "1" "/sys/class/kgsl/kgsl-3d0/throttling"
        write_node "20" "/sys/class/kgsl/kgsl-3d0/idle_timer"
        write_node "1" "/proc/cpufreq/cpufreq_imax_thermal_protect"
        tz_base="/dev/lynx_thermal_zone_baseline"
        for tz in /sys/class/thermal/thermal_zone*; do
            [ -d "$tz" ] || continue
            tz_id=$(basename "$tz")
            if [ -f "$tz_base/${tz_id}.mode" ]; then
                write_node "$(cat "$tz_base/${tz_id}.mode" 2>/dev/null)" "$tz/mode"
            else
                write_node "enabled" "$tz/mode"
            fi
            if [ -f "$tz_base/${tz_id}.trip0" ]; then
                write_node "$(cat "$tz_base/${tz_id}.trip0" 2>/dev/null)" "$tz/trip_point_0_temp"
            fi
        done

        for u_node in "/dev/cpuset/top-app/cpu.uclamp.min" "/proc/sys/kernel/sched_util_clamp_min"; do
            write_node "0" "$u_node"
        done
        write_node "0-5" "/dev/cpuset/top-app/cpus"
        write_node "0-5" "/dev/cpuset/foreground/cpus"
        write_node "0-1" "/dev/cpuset/background/cpus"
        write_node "0-2" "/dev/cpuset/system-background/cpus"
        write_node "0-1" "/dev/cpuset/restricted/cpus"
        write_node "10" "/proc/sys/vm/dirty_ratio"
        write_node "5" "/proc/sys/vm/dirty_background_ratio"
        write_node "100" "/proc/sys/vm/swappiness"
        write_node "50" "/proc/sys/vm/vfs_cache_pressure"
        for q in /sys/block/*/queue/scheduler; do
            [ -e "$q" ] && echo noop > "$q" 2>/dev/null
        done
        for ra in /sys/block/*/queue/read_ahead_kb; do
            write_node "64" "$ra"
        done

        (
            for proc in $OEM_TARGET_PROCS; do
                for pid in $(pidof "$proc" 2>/dev/null); do kill -CONT "$pid" 2>/dev/null; done
            done
            for jpid in $(pgrep -f "com.xiaomi.joyose" 2>/dev/null); do kill -CONT "$jpid" 2>/dev/null; done
            cmd wifi set-power-save-mode 1 >/dev/null 2>&1
            cmd wifi force-low-latency-mode disabled >/dev/null 2>&1
            [ ! -f "/dev/lynx_extreme_charging" ] && cmd thermalservice reset 2>/dev/null
        ) >/dev/null 2>&1 &

        sysctl -w net.ipv4.tcp_low_latency=0 >/dev/null 2>&1
        if which resetprop >/dev/null 2>&1; then
            for p in debug.sf.latch_unsignaled \
                     debug.sf.enable_gl_backpressure \
                     debug.sf.disable_backpressure \
                     debug.renderengine.backend \
                     debug.hwui.renderer \
                     debug.hwui.use_buffer_age \
                     debug.hwui.fps_divisor \
                     debug.sf.early_phase_offset_ns \
                     debug.sf.early_app_phase_offset_ns \
                     debug.sf.early_gl_phase_offset_ns \
                     debug.sf.high_fps_early_phase_offset_ns \
                     debug.sf.high_fps_early_gl_phase_offset_ns \
                     debug.sf.high_fps_late_app_phase_offset_ns \
                     debug.composition.type \
                     persist.sys.composition.type \
                     ro.hwui.render_dirty_regions; do
                resetprop -p --delete "$p" 2>/dev/null
            done
        else
            setprop debug.sf.latch_unsignaled "" 2>/dev/null
            setprop debug.sf.enable_gl_backpressure "" 2>/dev/null
            setprop debug.sf.disable_backpressure "" 2>/dev/null
        fi
        setprop af.fast_track_multiplier 2 2>/dev/null
        setprop aaudio.mmap_policy 1 2>/dev/null
        write_node "" "/proc/sys/kernel/sched_lib_name"
        write_node "0" "/proc/sys/kernel/sched_lib_mask_force"

        cur_min_rr=$(settings get system min_refresh_rate 2>/dev/null)
        cur_peak_rr=$(settings get system peak_refresh_rate 2>/dev/null)
        if [ ! -f "/dev/lynx_orig_min_rr" ] && [ -n "$cur_min_rr" ] && [ "$cur_min_rr" != "null" ]; then
            echo "$cur_min_rr" > /dev/lynx_orig_min_rr
        fi
        if [ ! -f "/dev/lynx_orig_peak_rr" ] && [ -n "$cur_peak_rr" ] && [ "$cur_peak_rr" != "null" ]; then
            echo "$cur_peak_rr" > /dev/lynx_orig_peak_rr
        fi
        settings put system min_refresh_rate 60.0 2>/dev/null
        settings put system peak_refresh_rate 60.0 2>/dev/null

        write_node "1" "/proc/cpufreq/cpufreq_imax_thermal_protect"
        tz_base="/dev/lynx_thermal_zone_baseline"
        for tz in /sys/class/thermal/thermal_zone*; do
            [ -d "$tz" ] || continue
            tz_id=$(basename "$tz")
            if [ -f "$tz_base/${tz_id}.mode" ]; then
                write_node "$(cat "$tz_base/${tz_id}.mode" 2>/dev/null)" "$tz/mode"
            else
                write_node "enabled" "$tz/mode"
            fi
            if [ -f "$tz_base/${tz_id}.trip0" ]; then
                write_node "$(cat "$tz_base/${tz_id}.trip0" 2>/dev/null)" "$tz/trip_point_0_temp"
            fi
        done

        # Reset MediaTek EAS perfmgr
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_boost"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_boost"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_uclamp_min"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_uclamp_min"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_uclamp_min"
        write_node "1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_prefer_idle"
        write_node "50000" "/proc/perfmgr/boost_ctrl/eas_ctrl/m_sched_migrate_cost_n"
        write_node "-1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_up_throttle"
        write_node "-1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_down_throttle"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_sync_flag"
        write_node "24000000" "/proc/sys/kernel/sched_latency_ns"
        write_node "6000000" "/proc/sys/kernel/sched_min_granularity_ns"
        write_node "4000000" "/proc/sys/kernel/sched_wakeup_granularity_ns"
        write_node "500000" "/proc/sys/kernel/sched_migration_cost_ns"
        write_node "0" "/proc/sys/kernel/sched_child_runs_first"
        write_node "1" "/proc/sys/kernel/sched_cstate_aware"

        setprop lynx.mode powersave
        ;;

    balance|auto|*)
        for c in /sys/devices/system/cpu/cpu[0-9]*; do
            [ -d "$c" ] || continue
            [ -e "$c/online" ] && echo 1 > "$c/online" 2>/dev/null
        done

        for p in /sys/devices/system/cpu/cpufreq/policy*; do
            [ -d "$p" ] || continue
            chmod 644 "$p/scaling_min_freq" "$p/scaling_max_freq" 2>/dev/null
            dyn_gov=$(pick_dynamic_gov "$p")
            write_node "$dyn_gov" "$p/scaling_governor"
            for gdir in "$p/schedutil" "$p/walt" "$p/sugov_ext"; do
                [ -d "$gdir" ] || continue
                write_node "0" "$gdir/up_rate_limit_us"
                write_node "15000" "$gdir/down_rate_limit_us"
                write_node "80" "$gdir/hispeed_load"
                write_node "1" "$gdir/iowait_boost_enable"
                write_node "1" "$gdir/pl"
            done

            min_freq=$(cat "$p/cpuinfo_min_freq" 2>/dev/null)
            max_freq=$(cat "$p/cpuinfo_max_freq" 2>/dev/null)
            if [ -z "$max_freq" ]; then
                max_freq=$(tr -s ' ' '
' < "$p/scaling_available_frequencies" 2>/dev/null | sort -n | tail -n 1)
            fi
            if [ -z "$min_freq" ]; then
                min_freq=$(tr -s ' ' '
' < "$p/scaling_available_frequencies" 2>/dev/null | sort -n | head -n 1)
            fi
            [ -n "$min_freq" ] && write_node "$min_freq" "$p/scaling_min_freq"
            [ -n "$max_freq" ] && write_node "$max_freq" "$p/scaling_max_freq"
            if [ -n "$max_freq" ] && [ "$max_freq" -gt 0 ] 2>/dev/null; then
                hi_f=$(( max_freq * 75 / 100 ))
                for gdir in "$p/schedutil" "$p/walt" "$p/sugov_ext"; do
                    [ -d "$gdir" ] && write_node "$hi_f" "$gdir/hispeed_freq"
                done
            fi
        done

        for np in /sys/devices/system/cpu/cpu*/core_ctl/not_preferred; do
            [ -f "$np" ] && write_node "0 0 0 0" "$np"
        done

        # Respect user preferred architecture or preserve Hybrid (2) / EAS (1)
        if [ -f /data/adb/lynx/preferred_architecture ]; then
            pref_arch=$(cat /data/adb/lynx/preferred_architecture 2>/dev/null | tr -d '[:space:]' | tr '[:upper:]' '[:lower:]')
            if [ "$pref_arch" = "hybrid" ]; then
                write_node "2" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "eas" ]; then
                write_node "1" "/sys/devices/system/cpu/eas/enable"
            elif [ "$pref_arch" = "hmp" ]; then
                write_node "0" "/sys/devices/system/cpu/eas/enable"
            fi
        elif [ -f /sys/devices/system/cpu/eas/enable ]; then
            cur_eas=$(cat /sys/devices/system/cpu/eas/enable 2>/dev/null | tr '[:upper:]' '[:lower:]')
            case "$cur_eas" in
                *hybrid*|2) write_node "2" "/sys/devices/system/cpu/eas/enable" ;;
                *) write_node "1" "/sys/devices/system/cpu/eas/enable" ;;
            esac
        fi
        write_node "1" "/sys/devices/system/cpu/perf/enable"
        write_node "1" "/proc/sys/kernel/sched_autogroup_enabled"
        write_node "0" "/proc/sys/kernel/sched_tunable_scaling"

        write_node "0" "/proc/cpufreq/cpufreq_power_mode"
        write_node "0" "/proc/cpufreq/cpufreq_cci_mode"
        write_node "0" "/proc/cpufreq/cpufreq_imax_enable"
        write_node "0" "/proc/cpufreq/cpufreq_sched_disable"
        write_node "1" "/proc/cpuidle/control/armpll_mode"
        write_node "0" "/proc/cpuidle/control/buck_mode"
        for dvfsrc_node in /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_force_vcore_dvfs_opp \
                           /sys/devices/platform/*dvfsrc*/helio-dvfsrc/dvfsrc_req_ddr_opp; do
            write_node "-1" "$dvfsrc_node"
        done
        for m_dir in /sys/devices/platform/*mali* /sys/devices/platform/soc/*mali* /sys/class/misc/mali*/device; do
            [ -d "$m_dir" ] || continue
            write_node "50" "$m_dir/js_scheduling_period"
            write_node "50" "$m_dir/dvfs_period"
        done

        # MediaTek EAS perfmgr Responsive Balanced
        write_node "15" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_boost"
        write_node "10" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_boost"
        write_node "10" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ta_uclamp_min"
        write_node "5" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_fg_uclamp_min"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_uclamp_min"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_prefer_idle"
        write_node "1" "/proc/perfmgr/boost_ctrl/eas_ctrl/sched_big_task_rotation"
        write_node "1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_ext_launch_mon"
        write_node "50000" "/proc/perfmgr/boost_ctrl/eas_ctrl/m_sched_migrate_cost_n"
        write_node "-1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_up_throttle"
        write_node "-1" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_down_throttle"
        write_node "0" "/proc/perfmgr/boost_ctrl/eas_ctrl/perfserv_schedplus_sync_flag"

        write_node "1" "/proc/ppm/enabled"
        write_node "0 0" "/proc/ppm/policy_status"
        write_node "1 1" "/proc/ppm/policy_status"
        write_node "2 0" "/proc/ppm/policy_status"
        write_node "3 0" "/proc/ppm/policy_status"
        write_node "4 0" "/proc/ppm/policy_status"
        write_node "5 0" "/proc/ppm/policy_status"
        write_node "6 1" "/proc/ppm/policy_status"
        write_node "7 1" "/proc/ppm/policy_status"
        write_node "8 0" "/proc/ppm/policy_status"
        write_node "9 1" "/proc/ppm/policy_status"
        write_node "0" "/proc/ppm/cpi/cpi_enabled"

        for c in 0 1 2; do
            dvfs_table="/proc/ppm/dump_cluster_${c}_dvfs_table"
            if [ -f "$dvfs_table" ]; then
                c_max=$(awk '{print $1}' "$dvfs_table" 2>/dev/null | head -n 1)
                c_min=$(tail -n 1 "$dvfs_table" 2>/dev/null | awk '{print $NF}')
                [ -n "$c_max" ] && write_node "$c $c_max" "/proc/ppm/policy/hard_userlimit_max_cpu_freq"
                [ -n "$c_min" ] && write_node "$c $c_min" "/proc/ppm/policy/hard_userlimit_min_cpu_freq"
            fi
        done

        for dev in /sys/class/devfreq/*; do
            [ -d "$dev" ] || continue
            case "$dev" in
                *ufshc*)       write_node "simple_ondemand" "$dev/governor" ;;
                *cpubw*|*llccbw*) write_node "bw_hwmon" "$dev/governor" ;;
                *gpubw*)       write_node "bw_vbif" "$dev/governor" ;;
                *l3-cpu*)      write_node "mem_latency" "$dev/governor" ;;
                *bus_ddr*)     write_node "msm-vidc-ddr" "$dev/governor" ;;
            esac
            freq_table="$dev/available_frequencies"
            if [ -s "$freq_table" ]; then
                l_freq=$(tr -s ' ' '
' < "$freq_table" 2>/dev/null | sort -n | head -n 1)
                [ -n "$l_freq" ] && write_node "$l_freq" "$dev/min_freq"
            fi
        done

        write_node "0" "/proc/gpufreq/gpufreq_opp_freq"
        if grep -q "is enabled" /proc/gpufreq/gpufreq_fixed_freq_volt 2>/dev/null; then
            write_node "0 0" "/proc/gpufreq/gpufreq_fixed_freq_volt"
        fi
        write_node "0" "/sys/kernel/ged/hal/custom_upbound_gpu_freq"
        if [ -f "/proc/gpufreq/gpufreq_opp_dump" ]; then
            opp_top=$(head -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
            opp_bot=$(tail -n 1 /proc/gpufreq/gpufreq_opp_dump 2>/dev/null)
            peak_f=$(echo "$opp_top" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
            min_f=$(echo "$opp_bot" | grep -Eo 'freq = [0-9]+' | cut -d'=' -f2 | tr -d ' ')
            last_idx=$(echo "$opp_bot" | awk -F'[][]' '{print int($2)}')
            [ -z "$last_idx" ] && last_idx="48"
            write_node "$last_idx" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
            [ -n "$peak_f" ] && write_node "$peak_f" "/sys/module/ged/parameters/gpu_cust_upbound_freq"
            [ -n "$min_f" ] && write_node "$min_f" "/sys/module/ged/parameters/gpu_cust_boost_freq"
            [ -n "$min_f" ] && write_node "$min_f" "/sys/module/ged/parameters/gpu_bottom_freq"
        else
            write_node "48" "/sys/kernel/ged/hal/custom_boost_gpu_freq"
        fi
        for i in 0 1 2 3 4 5 6 7 8; do
            write_node "$i 1 1" "/proc/gpufreq/gpufreq_limit_table"
        done
        write_node "0" "/sys/kernel/ged/hal/gpu_boost_level"
        write_node "10" "/sys/kernel/ged/hal/dvfs_margin_value"
        write_node "1" "/sys/module/ged/parameters/boost_gpu_enable"
        write_node "1" "/sys/module/ged/parameters/ged_smart_boost"
        write_node "0" "/sys/module/ged/parameters/gx_game_mode"
        write_node "0" "/sys/module/ged/parameters/gx_boost_on"
        write_node "0" "/sys/module/ged/parameters/ged_boost_enable"
        write_node "0" "/sys/module/ged/parameters/boost_amp"
        write_node "1" "/sys/kernel/fpsgo/common/gpu_block_boost"
        for pp in /sys/devices/platform/*mali*/power_policy /sys/devices/platform/soc/*mali*/power_policy; do
            [ -e "$pp" ] && write_node "always_on" "$pp"
        done
        write_node "1" "/proc/mali/always_on"
        write_node "1" "/proc/mali/dvfs_enable"

        cur_peak_rr=$(settings get system peak_refresh_rate 2>/dev/null | cut -d. -f1)
        case "$cur_peak_rr" in
            [0-9]*) [ "$cur_peak_rr" -lt 60 ] 2>/dev/null && cur_peak_rr=60 ;;
            *) cur_peak_rr=60 ;;
        esac
        write_node "$(( 1000000000 / cur_peak_rr ))" "/sys/module/ged/parameters/target_t_cpu_remained"

        write_node "1" "/sys/class/kgsl/kgsl-3d0/throttling"
        write_node "0" "/sys/class/kgsl/kgsl-3d0/force_bus_on"
        write_node "0" "/sys/class/kgsl/kgsl-3d0/force_clk_on"
        write_node "0" "/sys/class/kgsl/kgsl-3d0/force_rail_on"
        write_node "80" "/sys/class/kgsl/kgsl-3d0/idle_timer"
        num_pwr=$(cat "/sys/class/kgsl/kgsl-3d0/num_pwrlevels" 2>/dev/null)
        [ -n "$num_pwr" ] && [ "$num_pwr" -gt 1 ] && write_node "$((num_pwr - 1))" "/sys/class/kgsl/kgsl-3d0/min_pwrlevel"
        write_node "0" "/sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost"

        for u_node in "/dev/cpuset/top-app/cpu.uclamp.min" "/proc/sys/kernel/sched_util_clamp_min"; do
            if [ -e "$u_node" ]; then
                max_sc=100
                [ -e "/dev/cpuset/top-app/cpu.uclamp.max" ] && max_sc=$(cat "/dev/cpuset/top-app/cpu.uclamp.max" 2>/dev/null)
                if [ "$max_sc" -gt 100 ] 2>/dev/null; then
                    write_node "100" "$u_node"
                else
                    write_node "10" "$u_node"
                fi
            fi
        done
        write_node "1" "/dev/cpuset/top-app/cpu.uclamp.latency_sensitive"
        write_node "1" "/dev/cpuset/foreground/boost/cpu.uclamp.latency_sensitive"

        write_node "0-7" "/dev/cpuset/foreground/cpus"
        write_node "0-3" "/dev/cpuset/background/cpus"
        write_node "0-3" "/dev/cpuset/system-background/cpus"
        write_node "0-7" "/dev/cpuset/top-app/cpus"
        write_node "0-5" "/dev/cpuset/restricted/cpus"
        write_node "1" "/dev/stune/schedtune.sched_boost_enabled"
        write_node "5" "/dev/stune/schedtune.boost"
        write_node "0" "/dev/stune/schedtune.prefer_idle"
        write_node "10" "/dev/stune/foreground/schedtune.boost"
        write_node "1" "/dev/stune/foreground/schedtune.prefer_idle"
        write_node "15" "/dev/stune/top-app/schedtune.boost"
        write_node "1" "/dev/stune/top-app/schedtune.prefer_idle"
        write_node "1" "/proc/sys/kernel/sched_big_task_rotation"
        write_node "1" "/proc/sys/kernel/sched_sync_hint_enable"

        enable_mglru
        bal_ram_mb=$(awk '/^MemTotal:/ {printf "%d", $2/1024}' /proc/meminfo 2>/dev/null)
        [ -z "$bal_ram_mb" ] || [ "$bal_ram_mb" -le 0 ] 2>/dev/null && bal_ram_mb=4096
        bal_mfk_kb=$(( (bal_ram_mb * 32 / 10 + 2048) / 4096 * 4096 ))
        [ "$bal_mfk_kb" -lt 16384 ] && bal_mfk_kb=16384
        [ "$bal_mfk_kb" -gt 32768 ] && bal_mfk_kb=32768
        bal_emmc=0
        bal_ufs=0
        for b in /sys/block/sd*; do [ -d "$b/queue" ] && bal_ufs=1; done
        if [ "$bal_ufs" = "0" ]; then
            for b in /sys/block/mmcblk*; do
                [ -f "$b/device/ext_csd" ] && bal_emmc=1
                [ "$(cat "$b/device/type" 2>/dev/null)" = "MMC" ] && bal_emmc=1
            done
        fi
        if [ "$bal_emmc" = "1" ]; then
            write_node "10" "/proc/sys/vm/dirty_ratio"
            write_node "5" "/proc/sys/vm/dirty_background_ratio"
            write_node "50" "/proc/sys/vm/vfs_cache_pressure"
        else
            write_node "16" "/proc/sys/vm/dirty_ratio"
            write_node "8" "/proc/sys/vm/dirty_background_ratio"
            write_node "50" "/proc/sys/vm/vfs_cache_pressure"
        fi
        if [ "$bal_ram_mb" -le 4500 ]; then
            write_node "80" "/proc/sys/vm/swappiness"
            write_node "$bal_mfk_kb" "/proc/sys/vm/min_free_kbytes"
            write_node "12288" "/proc/sys/vm/extra_free_kbytes"
            write_node "30" "/proc/sys/vm/watermark_scale_factor"
        else
            write_node "40" "/proc/sys/vm/swappiness"
            bal_efk_kb=$(( (bal_mfk_kb * 2 / 3 + 2048) / 4096 * 4096 ))
            [ "$bal_efk_kb" -lt 12288 ] && bal_efk_kb=12288
            bal_permille=45
            [ -e /sys/kernel/mm/lru_gen/enabled ] || bal_permille=35
            bal_step_mb=$(( (bal_ram_mb * bal_permille + 5000) / 10000 ))
            [ "$bal_step_mb" -lt 20 ] && bal_step_mb=20
            [ "$bal_step_mb" -gt 44 ] && bal_step_mb=44
            [ ! -e /proc/sys/vm/extra_free_kbytes ] && bal_step_mb=$(( bal_step_mb + bal_efk_kb / 2048 ))
            bal_wsf=$(( (bal_step_mb * 10000 + bal_ram_mb / 2) / bal_ram_mb ))
            [ "$bal_wsf" -gt 85 ] && bal_wsf=85
            write_node "$bal_mfk_kb" "/proc/sys/vm/min_free_kbytes"
            write_node "$bal_efk_kb" "/proc/sys/vm/extra_free_kbytes"
            write_node "$bal_wsf" "/proc/sys/vm/watermark_scale_factor"
        fi
        for q in /sys/block/*/queue/scheduler; do
            [ -e "$q" ] && echo deadline > "$q" 2>/dev/null
        done
        for ra in /sys/block/*/queue/read_ahead_kb; do
            write_node "512" "$ra"
        done

        # Restore Scheduler & VM Balanced Tunables
        write_node "10000000" "/proc/sys/kernel/sched_latency_ns"
        write_node "3000000" "/proc/sys/kernel/sched_min_granularity_ns"
        write_node "2000000" "/proc/sys/kernel/sched_wakeup_granularity_ns"
        write_node "500000" "/proc/sys/kernel/sched_migration_cost_ns"
        write_node "32" "/proc/sys/kernel/sched_nr_migrate"
        write_node "0" "/proc/sys/kernel/sched_schedstats"
        write_node "0" "/proc/sys/kernel/sched_child_runs_first"
        write_node "1" "/proc/sys/kernel/sched_cstate_aware"
        write_node "1" "/proc/sys/vm/stat_interval"

        # Restore FPSGO & GED Parameters
        write_node "1" "/sys/kernel/fpsgo/common/fpsgo_enable"
        write_node "1" "/sys/kernel/fpsgo/fbt/thrm_limit_cpu"
        write_node "65" "/sys/kernel/fpsgo/fbt/thrm_temp_th"
        write_node "1" "/sys/module/ged/parameters/gpu_idle"
        write_node "0" "/sys/module/ged/parameters/gx_top_app_pid"
        write_node "0" "/sys/module/ged/parameters/ged_force_mdp_enable"
        write_node "0" "/sys/kernel/fpsgo/fbt/ultra_rescue"
        write_node "1" "/sys/kernel/fpsgo/fstb/fstb_soft_level"
        write_node "1" "/sys/kernel/fpsgo/fbt/light_loading_policy"
        write_node "1" "/sys/kernel/fpsgo/fbt/light_loading_policy_90"

        (
            for proc in $OEM_TARGET_PROCS; do
                for pid in $(pidof "$proc" 2>/dev/null); do kill -CONT "$pid" 2>/dev/null; done
            done
            for jpid in $(pgrep -f "com.xiaomi.joyose" 2>/dev/null); do kill -CONT "$jpid" 2>/dev/null; done
            cmd wifi set-power-save-mode 1 >/dev/null 2>&1
            cmd wifi force-low-latency-mode disabled >/dev/null 2>&1
            [ ! -f "/dev/lynx_extreme_charging" ] && cmd thermalservice reset 2>/dev/null
        ) >/dev/null 2>&1 &

        sysctl -w net.ipv4.tcp_low_latency=0 >/dev/null 2>&1

        # Video playback & touch safety: Do NOT force latch_unsignaled (prevents Twitter/TikTok video freezes)
        setprop vendor.perf.gestureFlingBoost.enable 1 2>/dev/null
        setprop vendor.perf.gestureflingboost.enable true 2>/dev/null

        if which resetprop >/dev/null 2>&1; then
            for p in debug.sf.enable_gl_backpressure \
                     debug.sf.disable_backpressure \
                     debug.sf.latch_unsignaled \
                     debug.renderengine.backend \
                     debug.hwui.renderer \
                     debug.hwui.use_buffer_age \
                     debug.hwui.fps_divisor \
                     debug.sf.early_phase_offset_ns \
                     debug.sf.early_app_phase_offset_ns \
                     debug.sf.early_gl_phase_offset_ns \
                     debug.sf.high_fps_early_phase_offset_ns \
                     debug.sf.high_fps_early_gl_phase_offset_ns \
                     debug.sf.high_fps_late_app_phase_offset_ns \
                     debug.composition.type \
                     persist.sys.composition.type \
                     ro.hwui.render_dirty_regions; do
                resetprop -p --delete "$p" 2>/dev/null
            done
        else
            setprop debug.sf.enable_gl_backpressure "" 2>/dev/null
            setprop debug.sf.disable_backpressure "" 2>/dev/null
        fi

        setprop af.fast_track_multiplier 2 2>/dev/null
        setprop aaudio.mmap_policy 1 2>/dev/null
        write_node "" "/proc/sys/kernel/sched_lib_name"
        write_node "0" "/proc/sys/kernel/sched_lib_mask_force"

        if [ -f "/dev/lynx_orig_min_rr" ]; then
            orig_min=$(cat "/dev/lynx_orig_min_rr" 2>/dev/null)
            [ -n "$orig_min" ] && settings put system min_refresh_rate "$orig_min" 2>/dev/null
            rm -f "/dev/lynx_orig_min_rr" 2>/dev/null
        fi
        if [ -f "/dev/lynx_orig_peak_rr" ]; then
            orig_peak=$(cat "/dev/lynx_orig_peak_rr" 2>/dev/null)
            [ -n "$orig_peak" ] && settings put system peak_refresh_rate "$orig_peak" 2>/dev/null
            rm -f "/dev/lynx_orig_peak_rr" 2>/dev/null
        fi

        for tn in /sys/class/touch/touch_dev/touch_game_mode \
                 /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                 /proc/touchscreen/game_mode \
                 /sys/devices/platform/goodix_ts.*/game_mode \
                 /sys/devices/platform/tp_wake_switch/game_mode \
                 /sys/devices/virtual/input/input*/touch_game_mode; do
            write_node "0" "$tn"
        done

        write_node "1" "/proc/cpufreq/cpufreq_imax_thermal_protect"
        tz_base="/dev/lynx_thermal_zone_baseline"
        for tz in /sys/class/thermal/thermal_zone*; do
            [ -d "$tz" ] || continue
            tz_id=$(basename "$tz")
            if [ -f "$tz_base/${tz_id}.mode" ]; then
                write_node "$(cat "$tz_base/${tz_id}.mode" 2>/dev/null)" "$tz/mode"
            else
                write_node "enabled" "$tz/mode"
            fi
            if [ -f "$tz_base/${tz_id}.trip0" ]; then
                write_node "$(cat "$tz_base/${tz_id}.trip0" 2>/dev/null)" "$tz/trip_point_0_temp"
            fi
        done

        if [ "$PROFILE" = "auto" ]; then
            setprop lynx.mode auto
        else
            setprop lynx.mode balance
        fi
        ;;
esac
