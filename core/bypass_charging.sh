#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-or-later
# ==============================================================================
# Lynx Universal - Hardware Bypass Charging Orchestrator
# Target: MediaTek Helio G96 (MT6781) & Qualcomm Snapdragon
# Dual-Layer: KernelPatch Module (KPM) + MediaTek/Transsion PMIC Sysfs
# Author: É´á´ÉªÊ€
# ==============================================================================

LOG_TAG="LynxBypass"

log_info() {
    echo "[+] $1"
    log -t "$LOG_TAG" "[INFO] $1" 2>/dev/null
}

log_warn() {
    echo "[!] $1"
    log -t "$LOG_TAG" "[WARN] $1" 2>/dev/null
}

log_success() {
    echo "[✓] $1"
    log -t "$LOG_TAG" "[OK] $1" 2>/dev/null
}

is_charger_connected() {
    local ac_on=$(cat /sys/class/power_supply/ac/online 2>/dev/null)
    local usb_on=$(cat /sys/class/power_supply/usb/online 2>/dev/null)
    local chg_on=$(cat /sys/class/power_supply/charger/online 2>/dev/null)
    local vbus=$(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null)
    local chg_type=$(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null)

    if [ "$ac_on" = "1" ] || [ "$usb_on" = "1" ] || [ "$chg_on" = "1" ]; then
        return 0
    fi
    if [ -n "$chg_type" ] && [ "$chg_type" -gt 0 ]; then
        return 0
    fi
    if [ -n "$vbus" ] && [ "$vbus" -gt 3500 ]; then
        return 0
    fi
    return 1
}

enable_bypass() {
    # 0. Hardware Interlock & Brownout Protection
    if ! is_charger_connected; then
        log_warn "GAGAL: Kabel charger / adaptor tidak terhubung!"
        log_warn "Bypass Charging membutuhkan daya listrik eksternal (VBUS) untuk memberi daya ke motherboard."
        log_warn "Mengaktifkan bypass tanpa charger akan memutus daya baterai dan memicu shutdown darurat (brownout)."
        echo "ERROR_CHARGER_NOT_CONNECTED"
        return 1
    fi

    log_info "Mengaktifkan Lynx Real Hardware Bypass Charging..."

    # 1. Direct Kernel Hardware Bypass Fast-Path (/proc/lynx/bypass_charging)
    # Jika kernel mengekspos node direct hardware bypass, hindari workaround legacy MTK/sysfs.
    if [ -e "/proc/lynx/bypass_charging" ]; then
        chmod 644 /proc/lynx/bypass_charging 2>/dev/null
        local err_msg
        if ! err_msg=$(printf '1' > /proc/lynx/bypass_charging 2>&1) || [ "$(cat /proc/lynx/bypass_charging 2>/dev/null | tr -d '\r\n')" != "1" ]; then
            rm -f /dev/lynx_bypass_active 2>/dev/null
            log_warn "GAGAL: Kernel menolak aktivasi Bypass Charging${err_msg:+ ($err_msg)}"
            return 1
        fi
        log_success "Layer 1: Direct Kernel /proc/lynx/bypass_charging set to 1"
        echo 1 > /dev/lynx_bypass_active 2>/dev/null
        dumpsys battery reset 2>/dev/null
        log_success "Hardware Bypass Charging AKTIF!"
        log_info "Arus Baterai Sekarang: $(cat /sys/class/power_supply/battery/current_now 2>/dev/null) uA"
        log_info "Suhu Baterai: $(awk '{print $1/10}' /sys/class/power_supply/battery/temp 2>/dev/null) °C"
        return 0
    fi

    # 0. Prefer native lynxd charging engine whenever available (avoids legacy shell unit/permission drift)
    for _lynxd_bin in "/data/adb/modules/Lynx/system/bin/lynxd" "/data/adb/lynx/bin/lynxd"; do
        if [ -x "$_lynxd_bin" ]; then
            "$_lynxd_bin" charging bypass && return 0
        fi
    done

    # 2. Fallback Legacy / Non-Direct-Kernel: Only open individual nodes we write (no wildcard chmod 666)

    # Layer 1 Fallback: APatch KPM ctl0 jika ada
    if command -v kpm >/dev/null 2>&1; then
        kpm ctl0 lynx_bypass_charge 1 2>/dev/null
        log_success "Layer 1: APatch KPM ctl0 engaged"
    fi

    # 3. Layer 2: MediaTek & Transsion Hardware PMIC Power Path & Cutoff
    # Enforce Power Path: Adapter VBUS -> Motherboard VSYS
    if [ -f "/proc/mtk_battery_cmd/en_power_path" ]; then
        echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null
    fi
    if [ -f "/proc/mtk_battery_cmd/current_cmd" ]; then
        echo "0 1" > /proc/mtk_battery_cmd/current_cmd 2>/dev/null
    fi

    # Keep Input Current Rail alive at 2.5A (uA) for Motherboard Load (Anti-Brownout)
    if [ -f "/sys/devices/platform/charger/input_current" ]; then
        echo 2500000 > /sys/devices/platform/charger/input_current 2>/dev/null
    fi

    # Keep Switching Buck Converter (RT9471) active in uA to feed Motherboard Vsys directly
    if [ -f "/sys/devices/platform/charger/chg1_current" ]; then
        echo 2500000 > /sys/devices/platform/charger/chg1_current 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/chg2_current" ]; then
        echo 2500000 > /sys/devices/platform/charger/chg2_current 2>/dev/null
    fi

    # Transsion Direct Pump Current Limit to 0 mA
    if [ -f "/sys/devices/platform/charger/enable_sc" ]; then
        echo 0 > /sys/devices/platform/charger/enable_sc 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/sc_ibat_limit" ]; then
        echo 0 > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
    fi

    # Transsion Charger Full Flag & Battery Notify
    if [ -f "/sys/devices/platform/charger/tran_charger_full" ]; then
        echo 0 > /sys/devices/platform/charger/tran_charger_full 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/BatteryNotify" ]; then
        echo 0 > /sys/devices/platform/charger/BatteryNotify 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/odm/odm:tran_battery/Charging_CallState" ]; then
        echo 1 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/tran_battery/Charging_CallState" ]; then
        echo 1 > /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
    fi
    if [ -f "/proc/driver/thermal/clabcct" ]; then
        cur_n=$(awk '{print NF}' /proc/driver/thermal/clabcct 2>/dev/null | head -n 1)
        if [ "$cur_n" = "12" ]; then
            echo "42000 1000 200000 0 0 0 1 1 0 0 0 0" > /proc/driver/thermal/clabcct 2>/dev/null
        elif [ "$cur_n" = "9" ]; then
            echo "42000 1000 200000 0 0 0 1 1 0" > /proc/driver/thermal/clabcct 2>/dev/null
        else
            echo "0 1 42000 1000 200000 0 0" > /proc/driver/thermal/clabcct 2>/dev/null
        fi
    fi
    if [ -f "/proc/driver/thermal/clbcct" ]; then
        echo 3 > /proc/driver/thermal/clbcct 2>/dev/null
    fi

    # Check whether device exposes a real hardware bypass node (vs single-path QCOM PMIC)
    has_hw_bypass=0
    for _bp in /sys/devices/platform/charger/bypass_charger \
               /sys/class/power_supply/battery/device/smart_charging \
               /sys/class/power_supply/battery/charging_limit_mode \
               /sys/class/power_supply/battery/smart_charging_activation \
               /sys/class/power_supply/battery/store_mode \
               /sys/class/power_supply/battery/batt_slate_mode \
               /sys/class/power_supply/battery/charge_stop_level; do
        if [ -e "$_bp" ]; then has_hw_bypass=1; break; fi
    done

    # Qualcomm Snapdragon Direct Power Path (NEVER set restricted_charging=1: drops FV to 4.20V Store Demo Mode!)
    if [ -d "/sys/class/qcom-battery" ]; then
        echo 0 > /sys/class/qcom-battery/restricted_charging 2>/dev/null
        if [ "$has_hw_bypass" -eq 1 ]; then
            echo 0 > /sys/class/qcom-battery/restrict_cur 2>/dev/null
        else
            echo 100 > /sys/class/qcom-battery/restrict_cur 2>/dev/null
        fi
        echo 0 > /sys/class/qcom-battery/direct_charging 2>/dev/null
    fi
    if [ -f "/sys/class/power_supply/battery/constant_charge_current_max" ]; then
        if [ "$has_hw_bypass" -eq 1 ]; then
            echo 0 > /sys/class/power_supply/battery/constant_charge_current_max 2>/dev/null
            echo 0 > /sys/class/power_supply/battery/constant_charge_current 2>/dev/null
        else
            # Safe float trickle on single-path PMICs to prevent power-path flapping/brownout
            echo 100000 > /sys/class/power_supply/battery/constant_charge_current_max 2>/dev/null
            echo 100000 > /sys/class/power_supply/battery/constant_charge_current 2>/dev/null
        fi
    fi
    if [ -f "/sys/class/power_supply/battery/input_current_limit" ]; then
        echo 2500000 > /sys/class/power_supply/battery/input_current_limit 2>/dev/null
    fi

    # Universal Linux Power Supply Fallback: ONLY cut charging_enabled on genuine dual-path hardware!
    # On single-path QCOM PMICs, charging_enabled=0 can drop VSYS power path and force battery drain.
    if [ "$has_hw_bypass" -eq 1 ] && [ ! -d "/sys/class/qcom-battery" ]; then
        for node in /sys/class/power_supply/battery/charging_enabled \
                     /sys/class/power_supply/charger/charging_enabled \
                     /sys/devices/platform/charger/charging_enabled \
                     /sys/class/power_supply/battery/battery_charging_enabled; do
            if [ -w "$node" ]; then
                echo 0 > "$node" 2>/dev/null
            fi
        done
    fi

    # 4. State Marker untuk Lynx Daemon & Companion App
    echo 1 > /dev/lynx_bypass_active 2>/dev/null

    # 5. Android Battery HAL Synchronization (Live uevent sync, zero mock)
    dumpsys battery reset 2>/dev/null

    log_success "Hardware Bypass Charging AKTIF!"
    log_info "Arus Baterai Sekarang: $(cat /sys/class/power_supply/battery/current_now 2>/dev/null) uA"
    log_info "Suhu Baterai: $(awk '{print $1/10}' /sys/class/power_supply/battery/temp 2>/dev/null) °C"
}

disable_bypass() {
    log_info "Memulihkan Pengisian Daya Standar (Disable Bypass)..."

    # 1. Direct Kernel Hardware Bypass Fast-Path: cukup kembalikan node ke 0
    # tanpa mengotori limit arus legacy (mis. 3000mA) saat pengisian normal/hyper aktif.
    if [ -e "/proc/lynx/bypass_charging" ]; then
        chmod 644 /proc/lynx/bypass_charging 2>/dev/null
        [ "$(cat /proc/lynx/bypass_charging 2>/dev/null | tr -d '\r\n')" = "1" ] && echo 0 > /proc/lynx/bypass_charging 2>/dev/null
        rm -f /dev/lynx_bypass_active /dev/lynx_bypass_telemetry 2>/dev/null
        dumpsys battery reset 2>/dev/null
        log_success "Pengisian Daya Standar Telah Dipulihkan."
        log_info "Arus Baterai Sekarang: $(cat /sys/class/power_supply/battery/current_now 2>/dev/null) uA"
        return 0
    fi

    # Prefer native lynxd engine when available (syncs bypass_enabled=false before reset)
    for _lynxd_bin in "/data/adb/modules/Lynx/system/bin/lynxd" "/data/adb/lynx/bin/lynxd"; do
        if [ -x "$_lynxd_bin" ]; then
            "$_lynxd_bin" state set charging.bypass_enabled false >/dev/null 2>&1 || true
            "$_lynxd_bin" charging reset && return 0
        fi
    done

    # 2. Fallback Legacy: targeted permissions only (no wildcard chmod 666)
    for _n in /sys/devices/platform/charger/tran_charger_full \
              /sys/devices/platform/charger/enable_sc \
              /sys/devices/platform/charger/sc_ibat_limit \
              /sys/devices/platform/charger/chg1_current \
              /sys/devices/platform/charger/chg2_current \
              /sys/devices/platform/charger/input_current \
              /proc/mtk_battery_cmd/current_cmd \
              /proc/mtk_battery_cmd/en_power_path; do
        [ -e "$_n" ] && chmod 644 "$_n" 2>/dev/null
    done

    if command -v kpm >/dev/null 2>&1; then
        kpm ctl0 lynx_bypass_charge 0 2>/dev/null
    fi

    # 3. Layer 2: Restore MediaTek & Transsion OEM Current limits
    if [ -f "/sys/devices/platform/charger/tran_charger_full" ]; then
        echo 0 > /sys/devices/platform/charger/tran_charger_full 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/enable_sc" ]; then
        echo 0 > /sys/devices/platform/charger/enable_sc 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/sc_ibat_limit" ]; then
        echo 2000 > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/chg1_current" ]; then
        echo 3000000 > /sys/devices/platform/charger/chg1_current 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/chg2_current" ]; then
        echo 3000000 > /sys/devices/platform/charger/chg2_current 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/input_current" ]; then
        echo 3000000 > /sys/devices/platform/charger/input_current 2>/dev/null
    fi
    if [ -f "/proc/mtk_battery_cmd/current_cmd" ]; then
        echo "1 0" > /proc/mtk_battery_cmd/current_cmd 2>/dev/null
    fi
    if [ -f "/proc/mtk_battery_cmd/en_power_path" ]; then
        echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null
    fi

    for node in /sys/class/power_supply/battery/charging_enabled \
                 /sys/class/power_supply/charger/charging_enabled \
                 /sys/devices/platform/charger/charging_enabled \
                 /sys/class/power_supply/battery/battery_charging_enabled; do
        if [ -w "$node" ]; then
            echo 1 > "$node" 2>/dev/null
        fi
    done

    # Clear spurious BatteryNotify OV flag on bypass release (0=normal, 1=fault injection)
    if [ -f "/sys/devices/platform/charger/BatteryNotify" ]; then
        echo 0 > /sys/devices/platform/charger/BatteryNotify 2>/dev/null
    fi
    chmod 644 /sys/devices/platform/odm/odm:tran_battery/Charging_CallState /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
    echo 0 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
    echo 0 > /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
    if [ -f "/sys/devices/platform/charger/pe20" ]; then
        echo 1 > /sys/devices/platform/charger/pe20 2>/dev/null
    fi
    if [ -f "/sys/devices/platform/charger/pe40" ]; then
        echo 1 > /sys/devices/platform/charger/pe40 2>/dev/null
    fi
    if [ -f "/proc/driver/thermal/clbcct" ]; then
        echo 0 > /proc/driver/thermal/clbcct 2>/dev/null
    fi
    if [ -d "/sys/class/qcom-battery" ]; then
        echo 0 > /sys/class/qcom-battery/restricted_charging 2>/dev/null
        echo 4500 > /sys/class/qcom-battery/restrict_cur 2>/dev/null
    fi
    if [ -f "/sys/class/power_supply/battery/constant_charge_current_max" ]; then
        echo 4500000 > /sys/class/power_supply/battery/constant_charge_current_max 2>/dev/null
        echo 4500000 > /sys/class/power_supply/battery/constant_charge_current 2>/dev/null
    fi
    if [ -f "/sys/class/power_supply/battery/input_current_limit" ]; then
        echo 4500000 > /sys/class/power_supply/battery/input_current_limit 2>/dev/null
    fi
    if [ -f "/sys/class/power_supply/usb/current_max" ]; then
        echo 3000000 > /sys/class/power_supply/usb/current_max 2>/dev/null
    fi
    [ -e /sys/class/power_supply/usb/rerun_aicl ] && echo 1 > /sys/class/power_supply/usb/rerun_aicl 2>/dev/null

    # 4. Hapus State Marker & Reset Android Battery HAL (single reset)
    rm -f /dev/lynx_bypass_active 2>/dev/null
    rm -f /dev/lynx_bypass_telemetry 2>/dev/null
    dumpsys battery reset 2>/dev/null

    log_success "Pengisian Daya Standar Telah Dipulihkan."
    log_info "Arus Baterai Sekarang: $(cat /sys/class/power_supply/battery/current_now 2>/dev/null) uA"
}

get_status() {
    echo "=================================================="
    echo " ⚡ LYNX HARDWARE BYPASS CHARGING TELEMETRY"
    echo "=================================================="
    local is_kpm=0
    local is_active=0
    local manual_val=""
    local full_enabled=""
    local kernel_active=""

    if [ -e "/proc/lynx/bypass_charging" ]; then
        is_kpm=1
        manual_val=$(cat /proc/lynx/bypass_charging 2>/dev/null | tr -d '\r\n')
        [ "$manual_val" = "1" ] && is_active=1
    fi
    if [ -e "/proc/lynx/full_bypass" ]; then
        full_enabled=$(cat /proc/lynx/full_bypass 2>/dev/null | tr -d '\r\n')
    fi
    if [ -e "/proc/lynx/bypass_active" ]; then
        kernel_active=$(cat /proc/lynx/bypass_active 2>/dev/null | tr -d '\r\n')
        [ "$kernel_active" = "1" ] && is_active=1
    fi

    [ -f "/dev/lynx_bypass_active" ] && is_active=1

    local cur_uA=$(cat /sys/class/power_supply/battery/current_now 2>/dev/null)
    local cur_mA=0
    [ -n "$cur_uA" ] && cur_mA=$((cur_uA / 1000))

    local temp_raw=$(cat /sys/class/power_supply/battery/temp 2>/dev/null)
    local temp_c="N/A"
    [ -n "$temp_raw" ] && temp_c=$(awk "BEGIN {print $temp_raw/10}")

    local cap=$(cat /sys/class/power_supply/battery/capacity 2>/dev/null)
    local batt_stat=$(cat /sys/class/power_supply/battery/status 2>/dev/null)
    local vbus=$(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null)

    local bypass_label='NONAKTIF [NORMAL CHARGE]'
    if [ "$is_active" = "1" ]; then
        if [ "$manual_val" != "1" ] && [ "$kernel_active" = "1" ]; then
            bypass_label='AKTIF [FULL-CHARGE BYPASS EOC]'
        else
            bypass_label='AKTIF [BYPASS / DIRECT POWER]'
        fi
    fi

    echo "Status Bypass   : $bypass_label"
    echo "Kernel Node     : $( [ "$is_kpm" = "1" ] && echo 'TERPASANG (/proc/lynx/bypass_charging)' || echo 'TIDAK TERPASANG' )"
    if [ -n "$full_enabled" ] || [ -n "$kernel_active" ]; then
        echo "Manual Bypass   : ${manual_val:-0} | Full-Chg Bypass: ${full_enabled:-N/A} | HW Active: ${kernel_active:-0}"
    fi
    echo "Kabel Charger   : $( is_charger_connected && echo "TERHUBUNG (VBUS: ${vbus:-0} mV)" || echo 'TIDAK TERHUBUNG' )"
    echo "Status Baterai  : $batt_stat ($cap%)"
    echo "Arus Baterai    : $cur_mA mA ($cur_uA uA)"
    echo "Suhu Baterai    : $temp_c °C"
    echo "SC Pump Limit   : $(cat /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null) mA"
    echo "CHG1 Limit      : $(cat /sys/devices/platform/charger/chg1_current 2>/dev/null)"
    echo "Input Limit     : $(cat /sys/devices/platform/charger/input_current 2>/dev/null)"
    echo "=================================================="
}

case "$1" in
    enable|on|1)
        enable_bypass
        ;;
    disable|off|0)
        disable_bypass
        ;;
    status)
        get_status
        ;;
    toggle)
        if [ -f "/dev/lynx_bypass_active" ] || [ "$(cat /proc/lynx/bypass_charging 2>/dev/null | tr -d '\r\n')" = "1" ]; then
            disable_bypass
        else
            enable_bypass
        fi
        ;;
    *)
        echo "Penggunaan: $0 {enable|disable|status|toggle}"
        exit 1
        ;;
esac
