package com.noir.lynx.feature.battery.data

/**
 * Standard & Regulated Charging Scripts:
 * Restores OEM charging policies or enforces safe regulated limits (Cool & Custom).
 */
object StandardChargingScript {

    /** Standalone fallback restores negotiation and charging enable flags without guessing limits. */
    fun buildOemStandardChargingScript(): String = """
        applied=0
        failed=0
        rm -f /dev/lynx_bypass_active /dev/lynx_extreme_charging
        [ "${'$'}(cat /proc/mtk_battery_cmd/current_cmd 2>/dev/null)" != "1 0" ] && echo "1 0" > /proc/mtk_battery_cmd/current_cmd 2>/dev/null
        [ "${'$'}(cat /proc/mtk_battery_cmd/en_power_path 2>/dev/null)" != "1" ] && echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null
        echo 0 > /proc/lynx/bypass_charging 2>/dev/null
        chmod 644 /sys/devices/platform/odm/odm:tran_battery/Charging_CallState /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
        echo 0 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
        echo 0 > /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
        # Resume legacy OEM services using exact process names.
        for process in thermalloadalgod com.xiaomi.joyose mi_thermald thermal-engine; do
            for pid in ${'$'}(pidof "${'$'}process" 2>/dev/null); do
                kill -CONT "${'$'}pid" 2>/dev/null || failed=1
            done
        done
        for node in /sys/devices/platform/charger/pe20 \
                    /sys/devices/platform/charger/pe40 \
                    /sys/devices/platform/charger/enable_sc \
                    /sys/devices/platform/charger/bypass_charger \
                    /sys/devices/platform/charger/sw_jeita \
                    /sys/devices/platform/charger/BatteryNotify \
                    /sys/class/power_supply/battery/input_suspend \
                    /sys/class/power_supply/battery/charging_enabled \
                    /sys/class/power_supply/battery/fastcharge_mode \
                    /sys/class/power_supply/battery/fast_charge \
                    /sys/class/power_supply/battery/step_charging_enabled \
                    /sys/class/power_supply/battery/sw_jeita_enabled; do
            [ -e "${'$'}node" ] || continue
            case "${'$'}node" in
                */charging_enabled|*/fastcharge_mode|*/fast_charge) echo 1 > "${'$'}node" 2>/dev/null ;;
                *) echo 0 > "${'$'}node" 2>/dev/null ;;
            esac
            if [ "${'$'}?" -eq 0 ]; then applied=1; else failed=1; fi
        done
        # Xiaomi & Qualcomm hardware unclamp for screen-off & deep sleep
        echo 1 > /sys/class/thermal/thermal_message/boost 2>/dev/null
        echo 0 > /sys/class/thermal/thermal_message/sconfig 2>/dev/null
        echo 0 > /sys/class/thermal/thermal_message/temp_state 2>/dev/null
        echo 0 > /sys/class/power_supply/battery/step_charging_enabled 2>/dev/null
        echo 0 > /sys/class/power_supply/battery/sw_jeita_enabled 2>/dev/null
        for node in /sys/class/power_supply/battery/constant_charge_current_max \
                    /sys/class/power_supply/battery/constant_charge_current \
                    /sys/class/power_supply/battery/input_current_limit \
                    /sys/class/power_supply/usb/current_max \
                    /sys/class/power_supply/main/current_max; do
            [ -e "${'$'}node" ] && chmod 644 "${'$'}node" 2>/dev/null && echo 3000000 > "${'$'}node" 2>/dev/null
        done
        if [ -d /sys/class/qcom-battery ]; then
            echo 0 > /sys/class/qcom-battery/restricted_charging 2>/dev/null
            has_cp=0
            if [ -d /sys/class/power_supply/smb1390 ] || [ -d /sys/class/power_supply/smb1396 ] || [ -d /sys/class/power_supply/charge_pump ] || [ -d /sys/class/power_supply/charge_pump_master ]; then
                has_cp=1
            fi
            echo "${'$'}has_cp" > /sys/class/qcom-battery/direct_charging 2>/dev/null
            echo 3000 > /sys/class/qcom-battery/restrict_cur 2>/dev/null
            echo 0 > /sys/class/qcom-battery/system_temp_level 2>/dev/null
        fi
        echo 0 > /sys/class/power_supply/battery/system_temp_level 2>/dev/null
        echo -1 > /sys/class/power_supply/battery/thermal_input_current_limit 2>/dev/null
        echo 1 > /sys/class/power_supply/usb/pd_allowed 2>/dev/null
        echo 1 > /sys/class/power_supply/allow_hvdcp3 2>/dev/null
        echo 68 > /sys/devices/platform/charger/pdc_max_watt 2>/dev/null
        for cd in /sys/class/thermal/cooling_device*; do
            if [ -f "${'$'}cd/type" ]; then
                read -r t < "${'$'}cd/type" 2>/dev/null
                case "${'$'}t" in
                    *sysrst*|*shutdown*|*rst*) ;; # CRITICAL: NEVER write to kernel reset devices!
                    *isolate*|*thermal-cpufreq*|battery|*charger*|*bcct*|*abcct*)
                        chmod 644 "${'$'}cd/cur_state" 2>/dev/null
                        echo 0 > "${'$'}cd/cur_state" 2>/dev/null
                        ;;
                esac
            fi
        done
        if [ "${'$'}failed" -eq 0 ] && [ "${'$'}applied" -eq 1 ]; then
            rm -f /dev/lynx_extreme_charging /dev/lynx_bypass_active /dev/lynx_charging_state
        else
            false
        fi
    """.trimIndent()

    /** Cool Mode: Caps current to safe gentle rates (~1000-1500mA) with write-lock to prevent thermal stress. */
    fun buildCoolChargingScript(limitMa: Int = 1000): String {
        val effectiveMa = limitMa.coerceIn(500, 2500)
        val effectiveUa = effectiveMa * 1000L

        return """
            rm -f /dev/lynx_extreme_charging /dev/lynx_bypass_active 2>/dev/null
            [ "${'$'}(cat /proc/mtk_battery_cmd/current_cmd 2>/dev/null)" != "1 0" ] && echo "1 0" > /proc/mtk_battery_cmd/current_cmd 2>/dev/null
            [ "${'$'}(cat /proc/mtk_battery_cmd/en_power_path 2>/dev/null)" != "1" ] && echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null
            echo 0 > /proc/lynx/bypass_charging 2>/dev/null

            # Unfreeze OEM thermal daemons so normal safety protections operate
            for p in thermalloadalgod com.xiaomi.joyose mi_thermald thermal-engine; do
                pids=${'$'}(pgrep -f "${'$'}p" 2>/dev/null)
                for pid in ${'$'}pids; do
                    kill -CONT "${'$'}pid" 2>/dev/null
                    kill -18 "${'$'}pid" 2>/dev/null
                done
            done

            # Restore Qualcomm thermal-engine bind-mount & quiet-therm trip points if active
            if grep -q "/dev/lynx_thermal_engine.conf" /proc/mounts 2>/dev/null; then
                umount /vendor/etc/thermal-engine.conf 2>/dev/null
                rm -f /dev/lynx_thermal_engine.conf 2>/dev/null
            fi
            if grep -q "/dev/lynx_spoofed_batt_temp" /proc/mounts 2>/dev/null; then
                umount /sys/class/power_supply/battery/temp 2>/dev/null
                umount /sys/class/power_supply/bms/temp 2>/dev/null
                umount /sys/class/power_supply/battery/batt_temp 2>/dev/null
                rm -f /dev/lynx_spoofed_batt_temp 2>/dev/null
            fi
            if grep -q "/dev/lynx_spoofed_quiet_therm" /proc/mounts 2>/dev/null; then
                for tz in /sys/class/thermal/thermal_zone*; do
                    umount "${'$'}tz/temp" 2>/dev/null
                done
                rm -f /dev/lynx_spoofed_quiet_therm 2>/dev/null
            fi
            for tz in /sys/class/thermal/thermal_zone*; do
                [ -f "${'$'}tz/type" ] || continue
                read -r t < "${'$'}tz/type" 2>/dev/null
                case "${'$'}t" in
                    *quiet-therm*)
                        [ -f "${'$'}tz/trip_point_0_temp" ] && chmod 644 "${'$'}tz/trip_point_0_temp" 2>/dev/null && echo 37000 > "${'$'}tz/trip_point_0_temp" 2>/dev/null
                        [ -f "${'$'}tz/trip_point_1_temp" ] && chmod 644 "${'$'}tz/trip_point_1_temp" 2>/dev/null && echo 41000 > "${'$'}tz/trip_point_1_temp" 2>/dev/null
                        [ -f "${'$'}tz/mode" ] && chmod 644 "${'$'}tz/mode" 2>/dev/null
                        [ -f "${'$'}tz/policy" ] && chmod 644 "${'$'}tz/policy" 2>/dev/null
                        ;;
                esac
            done

            # Restore thermal policy nodes (dynamic arg count for clabcct)
            if [ -e /proc/driver/thermal/clabcct ]; then
                chmod 644 /proc/driver/thermal/clabcct 2>/dev/null
                cur_n=${'$'}(awk '{print NF}' /proc/driver/thermal/clabcct 2>/dev/null | head -n 1)
                if [ "${'$'}cur_n" = "12" ]; then
                    echo "42000 1000 200000 5 2000 0 1 1 0 2000 2000 0" > /proc/driver/thermal/clabcct 2>/dev/null
                elif [ "${'$'}cur_n" = "7" ]; then
                    echo "1 42000 1000 200000 5 2000 0" > /proc/driver/thermal/clabcct 2>/dev/null
                else
                    echo "42000 1000 200000 5 2000 0 1 1 0" > /proc/driver/thermal/clabcct 2>/dev/null
                fi
            fi
            if [ -e /proc/driver/thermal/clabcct_lcmoff ]; then
                chmod 644 /proc/driver/thermal/clabcct_lcmoff 2>/dev/null
                echo "1 42000 1000 200000 5 2000 0 2000 0" > /proc/driver/thermal/clabcct_lcmoff 2>/dev/null
            fi
            if [ -e /proc/driver/thermal/tzbts_param ]; then
                chmod 644 /proc/driver/thermal/tzbts_param 2>/dev/null
                echo "PUP_R 100000 PUP_VOLT 1800 OVER_CRITICAL_L 4397119 NTC_TABLE 7 0" > /proc/driver/thermal/tzbts_param 2>/dev/null
            fi

            # Restrict MTK fast charge & charge pump (keep 644 so kernel/subsequent switches work)
            if [ -e /sys/devices/platform/charger/pdc_max_watt ]; then
                chmod 644 /sys/devices/platform/charger/pdc_max_watt 2>/dev/null
                echo 5 > /sys/devices/platform/charger/pdc_max_watt 2>/dev/null
            fi
            if [ -e /sys/devices/platform/odm/odm:tran_battery/Charging_CallState ]; then
                chmod 644 /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
                echo 2 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
            fi
            for c in /sys/class/thermal/cooling_device*; do
                if [ -f "${'$'}c/type" ] && grep -qi "bcct" "${'$'}c/type" 2>/dev/null; then
                    echo 1 > "${'$'}c/cur_state" 2>/dev/null
                fi
            done

            # Disable dual-pump/supercharge/smartcharging rails and clear BatteryNotify fault flag
            for node in /sys/devices/platform/charger/pe20 \
                        /sys/devices/platform/charger/pe40 \
                        /sys/devices/platform/charger/enable_sc \
                        /sys/devices/platform/charger/BatteryNotify \
                        /sys/devices/platform/charger/bypass_charger; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo 0 > "${'$'}node" 2>/dev/null
                fi
            done

            # Standard battery enabled
            for node in /sys/devices/platform/charger/sw_jeita \
                        /sys/class/power_supply/battery/input_suspend \
                        /sys/class/power_supply/battery/charging_enabled; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    case "${'$'}node" in
                        */input_suspend) echo 0 > "${'$'}node" 2>/dev/null ;;
                        *) echo 1 > "${'$'}node" 2>/dev/null ;;
                    esac
                fi
            done

            # Active current lock to cool limit (uA for MTK charger rails, mA for sc_ibat_limit)
            for node in /sys/devices/platform/charger/input_current \
                        /sys/devices/platform/charger/chg1_current; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo $effectiveUa > "${'$'}node" 2>/dev/null
                fi
            done
            if [ -e /sys/devices/platform/charger/sc_ibat_limit ]; then
                chmod 644 /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
                echo $effectiveMa > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
            fi

            for node in /sys/class/power_supply/battery/constant_charge_current_max \
                        /sys/class/power_supply/battery/constant_charge_current \
                        /sys/class/power_supply/main/current_max \
                        /sys/class/power_supply/usb/current_max; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo $effectiveUa > "${'$'}node" 2>/dev/null
                fi
            done

            echo ok
        """.trimIndent()
    }

    /** Custom Mode: Enforces user-defined mA limit with active write-lock. */
    fun buildCustomChargingScript(limitMa: Int): String {
        val effectiveMa = limitMa.coerceIn(500, 25000)
        val effectiveUa = effectiveMa * 1000L

        return """
            rm -f /dev/lynx_bypass_active 2>/dev/null
            [ "${'$'}(cat /proc/mtk_battery_cmd/current_cmd 2>/dev/null)" != "1 0" ] && echo "1 0" > /proc/mtk_battery_cmd/current_cmd 2>/dev/null
            [ "${'$'}(cat /proc/mtk_battery_cmd/en_power_path 2>/dev/null)" != "1" ] && echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null
            echo 0 > /proc/lynx/bypass_charging 2>/dev/null
            chmod 644 /sys/devices/platform/odm/odm:tran_battery/Charging_CallState /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null
            echo 0 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null
            echo 0 > /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null

            # enable_sc is MTK SmartCharging limiter, NOT RT9759 pump; keep 0 and clear BatteryNotify
            for node in /sys/devices/platform/charger/enable_sc \
                        /sys/devices/platform/charger/BatteryNotify \
                        /sys/devices/platform/charger/BN_TestMode; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo 0 > "${'$'}node" 2>/dev/null
                fi
            done

            for node in /sys/devices/platform/charger/pe20 \
                        /sys/devices/platform/charger/pe40; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo 1 > "${'$'}node" 2>/dev/null
                fi
            done

            echo 1 > /sys/class/power_supply/usb/pd_allowed 2>/dev/null
            echo 1 > /sys/class/power_supply/allow_hvdcp3 2>/dev/null
            echo 120 > /sys/devices/platform/charger/pdc_max_watt 2>/dev/null
            echo 20000 > /sys/devices/platform/charger/pd_vbus_upper_bound 2>/dev/null
            echo 5000 > /sys/devices/platform/charger/pd_vbus_low_bound 2>/dev/null
            echo 6000 > /sys/devices/platform/charger/pd_input_current 2>/dev/null
            echo 20000000 > /sys/class/power_supply/usb/pd_voltage_max 2>/dev/null
            echo 6000000 > /sys/class/power_supply/usb/pd_current_max 2>/dev/null
            echo 6000000 > /sys/class/power_supply/usb/apdo_max 2>/dev/null
            echo 1 > /sys/class/power_supply/battery/turbo_power 2>/dev/null
            echo 1 > /sys/class/power_supply/battery/is_turbo_charging 2>/dev/null

            for node in /sys/devices/platform/charger/sw_jeita \
                        /sys/class/power_supply/battery/input_suspend \
                        /sys/class/power_supply/battery/charging_enabled; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    case "${'$'}node" in
                        */input_suspend) echo 0 > "${'$'}node" 2>/dev/null ;;
                        *) echo 1 > "${'$'}node" 2>/dev/null ;;
                    esac
                fi
            done

            # Active current limit (uA for MTK charger rails, mA for sc_ibat_limit)
            for node in /sys/devices/platform/charger/input_current \
                        /sys/devices/platform/charger/chg1_current \
                        /sys/devices/platform/charger/chg2_current; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo $effectiveUa > "${'$'}node" 2>/dev/null
                fi
            done
            if [ -e /sys/devices/platform/charger/sc_ibat_limit ]; then
                chmod 644 /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
                echo $effectiveMa > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
            fi

            for node in /sys/class/power_supply/battery/constant_charge_current_max \
                        /sys/class/power_supply/battery/constant_charge_current \
                        /sys/class/power_supply/main/current_max \
                        /sys/class/power_supply/usb/current_max; do
                if [ -e "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    echo $effectiveUa > "${'$'}node" 2>/dev/null
                fi
            done

            echo ok
        """.trimIndent()
    }
}

