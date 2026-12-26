#!/system/bin/sh
# Lynx Universal - Late Start Service Router (100% Native Rust Core)
MODPATH=${0%/*}
[ -d "$MODPATH" ] || MODPATH="/data/adb/modules/Lynx"

# Guard against safe-mode / module-disabled states (aligns with lynxd lifecycle_hooks.rs)
if [ -f "/cache/.disable_magisk" ] || [ -f "/data/adb/apatch/.disable" ] || [ -f "$MODPATH/disable" ] || [ -f "/sdcard/Debug/SAFE_MODE" ]; then
    exit 0
fi

ACTIVE_PROF_EARLY=$(grep -o '"active_profile"[[:space:]]*:[[:space:]]*"[^"]*"' "$MODPATH/config.json" 2>/dev/null | head -n1 | cut -d'"' -f4)

# Save stock max_map_count once for uninstall reversibility; lynxd boot sets tuned value natively
if [ "$ACTIVE_PROF_EARLY" != "dormant" ] && [ -f /proc/sys/vm/max_map_count ]; then
    mkdir -p "$MODPATH/stock_state" 2>/dev/null
    [ ! -s "$MODPATH/stock_state/max_map_count" ] && cat /proc/sys/vm/max_map_count > "$MODPATH/stock_state/max_map_count" 2>/dev/null
fi


(
    while [ "$(getprop sys.boot_completed)" != "1" ]; do
        sleep 2
    done
    # Wait for native `lynxd boot` marker (max 40s) so late shell steps never race lynxd boot writes
    waited_boot=0
    while [ ! -f /dev/lynx_boot_applied ] && [ "$waited_boot" -lt 20 ]; do
        sleep 2
        waited_boot=$((waited_boot + 1))
    done

    # Self-heal companion APK upgrade on first boot if recovery/installer skipped pm install -r (with versionCode anti-downgrade guard)
    if [ -f "$MODPATH/LynxKernelManager.apk" ] && command -v pm >/dev/null 2>&1; then
        CUR_APP_VC=$(dumpsys package com.noir.lynx 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)
        BUNDLED_APP_VC=$(cat "$MODPATH/.companion_vc" 2>/dev/null | tr -dc '0-9')
        if [ -n "$CUR_APP_VC" ] && [ -n "$BUNDLED_APP_VC" ] && [ "$CUR_APP_VC" -ge "$BUNDLED_APP_VC" ] 2>/dev/null; then
            rm -f "$MODPATH/LynxKernelManager.apk" "$MODPATH/.companion_vc" 2>/dev/null
        else
            APK_SIZE=$(wc -c < "$MODPATH/LynxKernelManager.apk" 2>/dev/null | tr -dc '0-9')
            if [ -n "$APK_SIZE" ] && [ "$APK_SIZE" -gt 0 ] 2>/dev/null; then
                pm install -r -S "$APK_SIZE" < "$MODPATH/LynxKernelManager.apk" >/dev/null 2>&1 && rm -f "$MODPATH/LynxKernelManager.apk" "$MODPATH/.companion_vc" 2>/dev/null
            elif pm install -r "$MODPATH/LynxKernelManager.apk" >/dev/null 2>&1; then
                rm -f "$MODPATH/LynxKernelManager.apk" "$MODPATH/.companion_vc" 2>/dev/null
            fi
        fi
    fi

    # Ensure GSI/vendor audio_policy_configuration.xml survived late-boot overlays
    if [ -f "$MODPATH/core/audio_policy_guard.sh" ]; then
        sh "$MODPATH/core/audio_policy_guard.sh" --late >/dev/null 2>&1 || true
    fi

    # Universal Dynamic Hybrid UFS Hot-Cache for MountX / MicroSD games (deferred past 18s unlock window)
    if [ -f "$MODPATH/core/ufs_hotcache.sh" ]; then
        (sleep 15; sh "$MODPATH/core/ufs_hotcache.sh" --boot >/dev/null 2>&1 || true) &
    fi

    # Prioritize GSI system Bluetooth Audio HAL (sysbta) threads to prevent A2DP frame drops under UI load
    for sysbta_pid in $(pidof android.hardware.bluetooth.audio-service-system 2>/dev/null); do
        for tid_path in /proc/"$sysbta_pid"/task/*; do
            tid=${tid_path##*/}
            case "$tid" in
                *[!0-9]*|"") ;;
                *) renice -n -10 -p "$tid" 2>/dev/null || true ;;
            esac
        done
    done

    # Respect Dormant first-boot safety: do not apply tuning overlays, WLAN params, or RPS/XPS in standby
    ACTIVE_PROF=$(grep -o '"active_profile"[[:space:]]*:[[:space:]]*"[^"]*"' "$MODPATH/config.json" 2>/dev/null | head -n1 | cut -d'"' -f4)
    if [ "$ACTIVE_PROF" = "dormant" ]; then
        exit 0
    fi
    BLURS_MODE=$(cat /data/adb/lynx/devopts_blurs_mode 2>/dev/null | tr -d '\r\n ')
    if [ "$BLURS_MODE" = "off" ]; then
        [ "$(settings get global disable_window_blurs 2>/dev/null)" != "1" ] && settings put global disable_window_blurs 1 2>/dev/null
        setprop persist.sys.sf.disable_blurs 1 2>/dev/null
    fi

    # Universal Haptic & Vibrator strength restore (opt-in via Lynx Companion)
    HAPTIC_CONF="$MODPATH/haptic_boot.conf"
    if [ -f "$HAPTIC_CONF" ] && grep -q '^APPLY_ON_BOOT=1' "$HAPTIC_CONF" 2>/dev/null; then
        H_NODE=$(grep '^NODE=' "$HAPTIC_CONF" | head -n 1 | cut -d= -f2-)
        H_VAL=$(grep '^VALUE=' "$HAPTIC_CONF" | head -n 1 | cut -d= -f2-)
        H_VC_NODE=$(grep '^VBAT_COMP_NODE=' "$HAPTIC_CONF" | head -n 1 | cut -d= -f2-)
        H_VC=$(grep '^VBAT_COMP=' "$HAPTIC_CONF" | head -n 1 | cut -d= -f2- | tr -dc '01')
        case "$H_NODE" in
            /sys/class/leds/vibrator/*|/sys/class/timed_output/vibrator/*|/sys/devices/*)
                if [ -f "$H_NODE" ] && [ -n "$H_VAL" ]; then
                    case "$H_VAL" in *[!0-9xXa-fA-F]*) ;; *) echo "$H_VAL" > "$H_NODE" 2>/dev/null ;; esac
                fi
                ;;
        esac
        case "$H_VC_NODE" in
            *..*) ;;
            /sys/class/leds/vibrator/*|/sys/class/timed_output/vibrator/*|/sys/devices/*)
                if [ -f "$H_VC_NODE" ] && [ -n "$H_VC" ]; then
                    echo "$H_VC" > "$H_VC_NODE" 2>/dev/null
                fi
                ;;
        esac
    fi

    # Preserve genuine OEM /vendor/firmware/wifi.cfg RF/EDCCA/antenna calibration on MediaTek gen4m
    # and avoid runtime /proc/net/wlan/{cfg,autoPerfCfg,setCAM} writes that can stall MT6631 FW.

    # Qualcomm thermal-engine override relies on KSU/Magisk/APatch native module overlay (no raw bind-mount leaks)

    # Dynamic Multi-Vendor Kernel Module Parameter Discovery (skip in performance/extreme to avoid racing lynxd)
    LIVE_MODE=$(getprop lynx.mode 2>/dev/null | tr -d '\r\n ')
    [ -z "$LIVE_MODE" ] && LIVE_MODE="$ACTIVE_PROF"
    if [ "$LIVE_MODE" != "performance" ] && [ "$LIVE_MODE" != "extreme" ]; then
        for mod_dir in /sys/module/*wlan*/parameters /sys/module/*qca*/parameters /sys/module/*cnss*/parameters /sys/module/dhd/parameters /sys/module/bcmdhd/parameters /sys/module/scsc_wlan/parameters /sys/module/sprdwl*/parameters; do
            [ -d "$mod_dir" ] || continue
            for p_one in dynamic_ps auto_power packet_filter gEnablePacketFilter dhd_slpauto dhd_pkt_filter_enable slp_enable; do
                [ -f "$mod_dir/$p_one" ] && echo 1 > "$mod_dir/$p_one" 2>/dev/null
            done
        done
    fi

    # Dynamic CPU Bitmask Discovery (4, 6, 8, 10, 12+ Cores) for RPS/XPS queue steering
    CPU_MASK=0
    if [ -f /sys/devices/system/cpu/present ]; then
        PRESENT_CPUS=$(cat /sys/devices/system/cpu/present 2>/dev/null)
        IFS=','
        for part in $PRESENT_CPUS; do
            case "$part" in
                *-*)
                    start=${part%-*}
                    end=${part#*-}
                    i=$start
                    while [ "$i" -le "$end" ] && [ "$i" -lt 31 ]; do
                        CPU_MASK=$(( CPU_MASK | (1 << i) ))
                        i=$(( i + 1 ))
                    done
                    ;;
                *)
                    if [ -n "$part" ] && [ "$part" -lt 31 ]; then
                        CPU_MASK=$(( CPU_MASK | (1 << part) ))
                    fi
                    ;;
            esac
        done
        unset IFS
    fi
    [ "$CPU_MASK" -le 0 ] && CPU_MASK=255
    CPU_HEX=$(printf "%x" "$CPU_MASK")

    # Dynamically compute non-Peak CPU bitmask from actual cpufreq cluster topology (handles 4/6/8/10/12 cores)
    PEAK_FREQ=0
    for pol in /sys/devices/system/cpu/cpufreq/policy*; do
        [ -d "$pol" ] || continue
        PF=$(cat "$pol/cpuinfo_max_freq" 2>/dev/null)
        [ -n "$PF" ] && [ "$PF" -gt "$PEAK_FREQ" ] 2>/dev/null && PEAK_FREQ=$PF
    done
    NON_BIG_MASK=0
    for pol in /sys/devices/system/cpu/cpufreq/policy*; do
        [ -d "$pol" ] || continue
        PF=$(cat "$pol/cpuinfo_max_freq" 2>/dev/null)
        if [ -n "$PF" ] && [ "$PEAK_FREQ" -gt 0 ] && [ "$PF" -lt "$PEAK_FREQ" ]; then
            for cid in $(cat "$pol/related_cpus" 2>/dev/null); do
                [ "$cid" -gt 0 ] 2>/dev/null && [ "$cid" -lt 31 ] && NON_BIG_MASK=$(( NON_BIG_MASK | (1 << cid) ))
            done
        fi
    done
    if [ "$NON_BIG_MASK" -le 0 ]; then
        # Homogeneous / single-cluster SoC: use all cores except CPU0 to keep hardware IRQ latency clean
        NON_BIG_MASK=$(( CPU_MASK & ~1 ))
        [ "$NON_BIG_MASK" -le 0 ] && NON_BIG_MASK=$CPU_MASK
    fi
    NON_BIG_HEX=$(printf "%x" "$NON_BIG_MASK")

    MEM_KB=$(grep MemTotal /proc/meminfo 2>/dev/null | awk '{print $2}')
    [ -z "$MEM_KB" ] && MEM_KB=4000000
    if [ "$MEM_KB" -ge 8000000 ]; then
        RPS_ENTRIES=65536
    elif [ "$MEM_KB" -ge 4000000 ]; then
        RPS_ENTRIES=32768
    elif [ "$MEM_KB" -ge 2500000 ]; then
        RPS_ENTRIES=16384
    else
        RPS_ENTRIES=8192
    fi

    # Android DNS caching (TCP/UDP sysctls, qdisc & push-safe network params are managed by lynxd boot
    # so OEM baseline capture in NetworkController stays completely clean)
    setprop net.dns_cache_size 1024 2>/dev/null
    setprop net.dns_cache_ttl 7200 2>/dev/null

    # Dynamic Interface Queue Enumeration (Wi-Fi, Cellular RMNET/CCCI, Ethernet, USB)
    for if_path in /sys/class/net/*; do
        [ -d "$if_path" ] || continue
        iface=${if_path##*/}
        case "$iface" in
            lo|dummy*|sit*|ip6tnl*|bond*|tun*|tap*|ifb*|veth*|docker*|br-*|p2p*) continue ;;
            wlan*|swlan*|wlp*|mlan*)
                # Avoid overwriting lynxd gaming Wi-Fi rps_cpus=0 when performance/extreme is active
                if [ "$LIVE_MODE" = "performance" ] || [ "$LIVE_MODE" = "extreme" ]; then
                    continue
                fi
                ;;
        esac
        RX_CNT=0
        for rx in "$if_path"/queues/rx-*; do
            [ -d "$rx" ] && RX_CNT=$(( RX_CNT + 1 ))
        done
        [ "$RX_CNT" -le 0 ] && RX_CNT=1
        FLOW_PER_Q=$(( RPS_ENTRIES / RX_CNT ))
        [ "$FLOW_PER_Q" -lt 1024 ] && FLOW_PER_Q=1024
        # Steer SoftIRQ RPS/XPS onto non-Big Little/Mid cores computed dynamically from cpufreq topology
        RPS_HEX="$NON_BIG_HEX"
        for rx in "$if_path"/queues/rx-*; do
            [ -f "$rx/rps_cpus" ] && echo "$RPS_HEX" > "$rx/rps_cpus" 2>/dev/null
            [ -f "$rx/rps_flow_cnt" ] && echo "$FLOW_PER_Q" > "$rx/rps_flow_cnt" 2>/dev/null
        done
        for tx in "$if_path"/queues/tx-*; do
            [ -f "$tx/xps_cpus" ] && echo "$RPS_HEX" > "$tx/xps_cpus" 2>/dev/null
        done
    done
) &

exec "$MODPATH/system/bin/lynxd" boot
