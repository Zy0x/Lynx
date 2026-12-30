package com.noir.lynx.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.noir.lynx.LynxApp
import com.noir.lynx.hardware.NodeWriter
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.hardware.gpu.GpuBackendManager
import com.noir.lynx.service.LynxAppAutomationService
import com.topjohnwu.superuser.Shell
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

internal data class BatteryFastSample(
    val level: Int,
    val status: String,
    val tempC: Float,
    val voltageMv: Int,
    val currentMa: Int,
    val chargeCounterMah: Int,
    val isPlugged: Boolean,
    val isCharging: Boolean,
    val watt: Float
)

internal object LynxBatteryTelemetryRepository {
    /**
     * Ultra-fast zero-fork read-only battery snapshot (~30 ms on device).
     * Reads only core power_supply nodes (no thermal-zone loop, no proc dumps) for smooth 1 Hz live UI.
     */
    suspend fun readBatteryFastSnapshot(context: Context? = null): BatteryFastSample? = withContext(Dispatchers.IO) {
        if (Shell.isAppGrantedRoot() != false) {
            val line = runCatching {
                val script =
                    "cap=\$(cat /sys/class/power_supply/battery/capacity 2>/dev/null || cat /sys/class/power_supply/bms/capacity 2>/dev/null || echo -1);" +
                        "stat=\$(cat /sys/class/power_supply/battery/status 2>/dev/null || cat /sys/class/power_supply/bms/status 2>/dev/null || echo Unknown);" +
                        "tmp=\$(cat /sys/class/power_supply/battery/temp 2>/dev/null || cat /sys/class/power_supply/bms/temp 2>/dev/null || echo 0);" +
                        "volt=\$(cat /sys/class/power_supply/battery/voltage_now 2>/dev/null || cat /sys/class/power_supply/bms/voltage_now 2>/dev/null || echo 0);" +
                        "cur=\$(cat /sys/class/power_supply/battery/current_now 2>/dev/null || cat /sys/class/power_supply/bms/current_now 2>/dev/null || cat /sys/class/power_supply/battery/current_avg 2>/dev/null || echo 0);" +
                        "cnt=\$(cat /sys/class/power_supply/battery/charge_counter 2>/dev/null || echo 0);" +
                        "onl=0; for p in /sys/class/power_supply/usb/online /sys/class/power_supply/ac/online /sys/class/power_supply/charger/online /sys/class/power_supply/wireless/online /sys/class/power_supply/main/online; do [ -r \"\$p\" ] && [ \"\$(cat \"\$p\" 2>/dev/null)\" = \"1\" ] && { onl=1; break; }; done;" +
                        "echo \"\$cap|\$stat|\$tmp|\$volt|\$cur|\$cnt|\$onl\""
                Shell.cmd(script).exec().out.firstOrNull { it.contains("|") }?.trim()
            }.getOrNull()
            if (!line.isNullOrBlank()) {
                val parts = line.split("|")
                val cap = parts.getOrNull(0)?.toIntOrNull() ?: -1
                if (parts.size >= 7 && cap in 0..100) {
                    val stat = parts[1].ifBlank { "Unknown" }
                    val rawTemp = parts[2].toFloatOrNull() ?: 0f
                    val tempC = when {
                        abs(rawTemp) > 1000f -> rawTemp / 1000f
                        abs(rawTemp) > 100f -> rawTemp / 10f
                        else -> rawTemp
                    }
                    val rawVolt = parts[3].toIntOrNull() ?: 0
                    val voltMv = if (abs(rawVolt) > 100_000) rawVolt / 1000 else rawVolt
                    val rawCur = parts[4].toLongOrNull() ?: 0L
                    val curMa = if (abs(rawCur) >= 10_000L || (abs(rawVolt) >= 100_000 && rawCur != 0L)) {
                        (rawCur / 1000L).toInt()
                    } else {
                        rawCur.toInt()
                    }
                    val rawCnt = parts[5].toLongOrNull() ?: 0L
                    val cntMah = if (rawCnt > 100_000L) (rawCnt / 1000L).toInt() else rawCnt.toInt()
                    val onl = parts[6].trim() == "1"
                    val isCharging = (onl && (curMa > 50 || stat.equals("Charging", ignoreCase = true))) ||
                        stat.equals("Charging", ignoreCase = true)
                    val isPlugged = onl || isCharging || stat.equals("Full", ignoreCase = true)
                    val watt = if (voltMv > 0 && curMa != 0) {
                        abs((curMa.toFloat() * voltMv.toFloat()) / 1_000_000f)
                    } else 0f
                    return@withContext BatteryFastSample(
                        level = cap,
                        status = if (!isPlugged && curMa <= 0) "Discharging" else stat,
                        tempC = tempC,
                        voltageMv = voltMv,
                        currentMa = curMa,
                        chargeCounterMah = cntMah,
                        isPlugged = isPlugged,
                        isCharging = isCharging,
                        watt = watt
                    )
                }
            }
        }
        // Fallback via Android BatteryManager when root is unavailable or busy
        val ctx = context ?: LynxRepository.appContext ?: return@withContext null
        runCatching {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
            val intent = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            val cap = if (lvl >= 0 && scale > 0) ((lvl * 100) / scale).coerceIn(0, 100) else return@withContext null
            val plugged = (intent?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) > 0
            val statusInt = intent?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
            val statusStr = when (statusInt) {
                android.os.BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                android.os.BatteryManager.BATTERY_STATUS_FULL -> "Full"
                android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                else -> "Discharging"
            }
            val voltMv = intent?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            val tempC = (intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            val rawCur = bm?.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Long.MIN_VALUE
            val curMa = if (rawCur != Long.MIN_VALUE && rawCur != Int.MIN_VALUE.toLong()) {
                if (abs(rawCur) >= 10_000L) (rawCur / 1000L).toInt() else rawCur.toInt()
            } else 0
            val rawCc = bm?.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0L
            val ccMah = if (rawCc > 100_000L) (rawCc / 1000L).toInt() else rawCc.toInt().coerceAtLeast(0)
            val isCharging = statusInt == android.os.BatteryManager.BATTERY_STATUS_CHARGING || (plugged && curMa > 50)
            val watt = if (voltMv > 0 && curMa != 0) abs((curMa.toFloat() * voltMv.toFloat()) / 1_000_000f) else 0f
            BatteryFastSample(
                level = cap,
                status = statusStr,
                tempC = tempC,
                voltageMv = voltMv,
                currentMa = curMa,
                chargeCounterMah = ccMah,
                isPlugged = plugged || isCharging,
                isCharging = isCharging,
                watt = watt
            )
        }.getOrNull()
    }

    data class OemChargingHwFlags(
        val hasTran: Boolean = false,
        val hasXiaomi: Boolean = false,
        val hasOplus: Boolean = false,
        val hasSamsung: Boolean = false,
        val hasQcom: Boolean = false
    )

    @Volatile
    private var cachedOemHwFlags: OemChargingHwFlags? = null

    fun getCachedOemChargingHwFlags(): OemChargingHwFlags = cachedOemHwFlags ?: OemChargingHwFlags()

    fun probeOemChargingHwFlags(): OemChargingHwFlags {
        cachedOemHwFlags?.let { return it }
        val flags = if (Shell.isAppGrantedRoot() != false) {
            runCatching {
                val out = Shell.cmd(
                    "{ [ -d /sys/devices/platform/odm/odm:tran_battery ] || [ -d /sys/devices/platform/tran_battery ] || [ -d /sys/bus/i2c/drivers/rt9759 ] || [ -e /sys/devices/platform/charger/BN_TestMode ]; } && echo tran=1; " +
                        "{ [ -e /sys/class/power_supply/battery/fastcharge_mode ] || [ -e /sys/class/thermal/thermal_message ] || [ -e /sys/class/power_supply/battery/turbo_power ] || [ -d /sys/bus/i2c/drivers/ln8000 ] || [ -d /sys/bus/i2c/drivers/sc8551 ]; } && echo xiaomi=1; " +
                        "{ [ -e /sys/class/power_supply/battery/vooc_charging ] || [ -d /sys/class/oplus_chg ]; } && echo oplus=1; " +
                        "{ [ -e /sys/class/power_supply/sec-battery ] || [ -e /sys/class/sec/sec-battery ]; } && echo samsung=1; " +
                        "{ [ -e /sys/class/qcom-battery ] || [ -e /sys/class/power_supply/bms ] || [ -d /sys/devices/soc0 ] || [ -d /sys/class/kgsl ] || [ -d /sys/bus/platform/drivers/pm8150b_charger ]; } && echo qcom=1"
                ).exec().out.joinToString(" ")
                OemChargingHwFlags(
                    hasTran = out.contains("tran=1"),
                    hasXiaomi = out.contains("xiaomi=1"),
                    hasOplus = out.contains("oplus=1"),
                    hasSamsung = out.contains("samsung=1"),
                    hasQcom = out.contains("qcom=1")
                )
            }.getOrDefault(OemChargingHwFlags())
        } else {
            OemChargingHwFlags()
        }
        cachedOemHwFlags = flags
        return flags
    }

        suspend fun readBatteryDetails(includeDeepAdcAndTz: Boolean = false): BatteryDetails? = withContext(Dispatchers.IO) {
            try {
                val deepFlag = if (includeDeepAdcAndTz) "1" else "0"
                val script = """
                    cap=${'$'}(cat /sys/class/power_supply/battery/capacity 2>/dev/null || cat /sys/class/power_supply/bms/capacity 2>/dev/null || echo 0)
                    stat=${'$'}(cat /sys/class/power_supply/battery/status 2>/dev/null || cat /sys/class/power_supply/bms/status 2>/dev/null || echo "Unknown")
                    hlth=${'$'}(cat /sys/class/power_supply/battery/health 2>/dev/null || cat /sys/class/power_supply/bms/health 2>/dev/null || echo "Good")
                    temp=${'$'}(cat /sys/class/power_supply/battery/temp 2>/dev/null)
                    [ -z "${'$'}temp" ] || [ "${'$'}temp" = "0" ] 2>/dev/null && temp=${'$'}(cat /sys/class/power_supply/bms/temp 2>/dev/null)
                    if [ -z "${'$'}temp" ] || [ "${'$'}temp" -le 0 ] 2>/dev/null; then
                        for tz in /sys/class/thermal/thermal_zone*; do
                            [ -d "${'$'}tz" ] || continue
                            tzt=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                            case "${'$'}tzt" in
                                battery|bms|mtktsbattery|battery_*|bms_*)
                                    tzv=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
                                    if [ -n "${'$'}tzv" ] && [ "${'$'}tzv" -gt 10000 ] 2>/dev/null; then
                                        temp=${'$'}(( tzv / 100 ))
                                        break
                                    fi
                                    ;;
                            esac
                        done
                    fi
                    [ -z "${'$'}temp" ] && temp=0
                    volt=${'$'}(cat /sys/class/power_supply/battery/voltage_now 2>/dev/null)
                    [ -z "${'$'}volt" ] || [ "${'$'}volt" = "0" ] 2>/dev/null && volt=${'$'}(cat /sys/class/power_supply/bms/voltage_now 2>/dev/null)
                    [ -z "${'$'}volt" ] && volt=0
                    cur=${'$'}(cat /sys/class/power_supply/battery/current_now 2>/dev/null)
                    [ -z "${'$'}cur" ] || [ "${'$'}cur" = "0" ] 2>/dev/null && cur=${'$'}(cat /sys/class/power_supply/battery/BatteryAverageCurrent 2>/dev/null)
                    [ -z "${'$'}cur" ] || [ "${'$'}cur" = "0" ] 2>/dev/null && cur=${'$'}(cat /sys/class/power_supply/bms/current_now 2>/dev/null)
                    [ -z "${'$'}cur" ] || [ "${'$'}cur" = "0" ] 2>/dev/null && cur=${'$'}(cat /sys/class/power_supply/battery/current_avg 2>/dev/null)
                    [ -z "${'$'}cur" ] && cur=0
                    cyc=${'$'}(cat /sys/class/power_supply/battery/cycle_count 2>/dev/null || echo -1)
                    cnt=${'$'}(cat /sys/class/power_supply/battery/charge_counter 2>/dev/null || echo 0)
                    full=${'$'}(cat /sys/class/power_supply/battery/charge_full 2>/dev/null)
                    if [ -z "${'$'}full" ] || [ "${'$'}full" = "0" ]; then full=${'$'}(cat /sys/class/power_supply/bms/charge_full 2>/dev/null); fi
                    if [ -z "${'$'}full" ] || [ "${'$'}full" = "0" ]; then full=${'$'}(cat /sys/class/power_supply/battery/charge_full_design 2>/dev/null); fi
                    if [ -z "${'$'}full" ] || [ "${'$'}full" = "0" ]; then full=${'$'}(cat /sys/class/power_supply/bms/charge_full_design 2>/dev/null); fi
                    [ -z "${'$'}full" ] && full=0

                    uon=${'$'}(for onl in /sys/class/power_supply/usb/online /sys/class/power_supply/ac/online /sys/class/power_supply/charger/online /sys/class/power_supply/wireless/online /sys/class/power_supply/main/online; do [ -r "${'$'}onl" ] && [ "${'$'}(cat "${'$'}onl" 2>/dev/null)" = "1" ] && { echo 1; break; }; done)
                    [ -z "${'$'}uon" ] && uon=0
                    chgtyp=${'$'}(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null || cat /sys/class/power_supply/usb/type 2>/dev/null || echo "")
                    adpv_probe=${'$'}(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null || cat /sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger 2>/dev/null || cat /sys/class/power_supply/usb/voltage_now 2>/dev/null || echo 0)
                    [ "${'$'}adpv_probe" -gt 100000 ] 2>/dev/null && adpv_probe=${'$'}(( adpv_probe / 1000 ))

                    is_plugged=0
                    if [ "${'$'}uon" = "1" ]; then
                        is_plugged=1
                    elif [ "${'$'}adpv_probe" -gt 4400 ]; then
                        is_plugged=1
                    elif [ "${'$'}adpv_probe" -gt 3500 ] && [ "${'$'}chgtyp" != "0" ] && [ -n "${'$'}chgtyp" ] && [ "${'$'}chgtyp" != "Unknown" ]; then
                        is_plugged=1
                    elif [ "${'$'}stat" = "Charging" ] || [ "${'$'}stat" = "Full" ]; then
                        is_plugged=1
                    fi

                    if [ "${'$'}is_plugged" = "0" ]; then
                        if [ "${'$'}cur" -lt 0 ] 2>/dev/null || [ "${'$'}cur" -eq 0 ]; then
                            stat="Discharging"
                        fi
                        adpv=0
                        raw_ibus=0
                        ibus=0
                        chgtyp=""
                        cst="state=discharging cap=${'$'}cap"
                    else
                        adpv=${'$'}(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null)
                        [ -z "${'$'}adpv" ] || [ "${'$'}adpv" -le 0 ] 2>/dev/null && adpv=${'$'}(cat /sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger 2>/dev/null)
                        [ -z "${'$'}adpv" ] || [ "${'$'}adpv" -le 0 ] 2>/dev/null && adpv=${'$'}(cat /sys/class/power_supply/usb/voltage_now 2>/dev/null)
                        [ -z "${'$'}adpv" ] || [ "${'$'}adpv" -le 0 ] 2>/dev/null && adpv=${'$'}(cat /sys/class/power_supply/battery/charger_voltage 2>/dev/null)
                        [ -z "${'$'}adpv" ] || [ "${'$'}adpv" -le 0 ] 2>/dev/null && adpv=${'$'}(cat /sys/class/power_supply/main/voltage_now 2>/dev/null)
                        [ -z "${'$'}adpv" ] && adpv=0

                        chgtyp=${'$'}(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null || cat /sys/class/power_supply/usb/type 2>/dev/null || echo "")

                        # Read genuine live ADC current sensor (NEVER read input_current limit register as measured Ibus!)
                        raw_ibus=${'$'}(cat /sys/devices/platform/odm/odm:tran_battery/Pump_Express_ICharger 2>/dev/null)
                        [ -z "${'$'}raw_ibus" ] || [ "${'$'}raw_ibus" -le 0 ] 2>/dev/null && raw_ibus=${'$'}(cat /sys/bus/i2c/drivers/rt9759/*/Ibus 2>/dev/null | head -n 1)
                        [ -z "${'$'}raw_ibus" ] || [ "${'$'}raw_ibus" -le 0 ] 2>/dev/null && raw_ibus=${'$'}(cat /sys/class/power_supply/usb/current_now 2>/dev/null)
                        [ -z "${'$'}raw_ibus" ] || [ "${'$'}raw_ibus" -le 0 ] 2>/dev/null && raw_ibus=${'$'}(cat /sys/class/power_supply/usb/input_current_now 2>/dev/null)
                        [ -z "${'$'}raw_ibus" ] || [ "${'$'}raw_ibus" -le 0 ] 2>/dev/null && raw_ibus=${'$'}(cat /sys/class/power_supply/main/current_now 2>/dev/null)

                        # Scaling heuristic: Length >= 10 is 32-bit wrap around; > 10000 is uA (divide by 1000); else mA
                        if [ "${'$'}{#raw_ibus}" -ge 10 ] || [ "${'$'}raw_ibus" -le 0 ] 2>/dev/null; then
                            ibus=0
                        elif [ "${'$'}raw_ibus" -gt 10000 ] 2>/dev/null; then
                            ibus=${'$'}(( raw_ibus / 1000 ))
                        else
                            ibus="${'$'}raw_ibus"
                        fi
                        [ -n "${'$'}ibus" ] && [ "${'$'}ibus" -gt 15000 ] 2>/dev/null && ibus=0
                    fi

                    rfc=${'$'}(cat /sys/bus/i2c/drivers/rt9759/*/rfc_dcp_ta 2>/dev/null | head -n 1)
                    if [ -z "${'$'}rfc" ] || [ "${'$'}rfc" = "0" ]; then
                        if [ "${'$'}chgtyp" = "9" ] || [ -d /sys/devices/platform/odm/odm:pca_rfc_ta ] || [ -e /sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger ]; then
                            rfc=1
                        fi
                    fi
                    [ -z "${'$'}rfc" ] && rfc=0
                    is_spoofed_temp=0
                    if [ -f /dev/lynx_spoofed_batt_temp ]; then
                        is_spoofed_temp=1
                    elif [ -f /sys/devices/platform/battery/Battery_Temperature ] && [ "${'$'}temp" -ge 245 ] && [ "${'$'}temp" -le 285 ] 2>/dev/null; then
                        bt_raw=${'$'}(cat /sys/devices/platform/battery/Battery_Temperature 2>/dev/null)
                        if [ -n "${'$'}bt_raw" ] && [ "${'$'}bt_raw" != "65535" ] && [ "${'$'}bt_raw" -le 30 ] 2>/dev/null; then
                            is_spoofed_temp=1
                        fi
                    fi
                    rtmp=""
                    if [ "${'$'}is_spoofed_temp" = "0" ] && [ -n "${'$'}temp" ] && [ "${'$'}temp" -gt 0 ] 2>/dev/null; then
                        rtmp="${'$'}temp"
                    fi
                    if [ -z "${'$'}rtmp" ] || [ "${'$'}rtmp" -le 0 ] 2>/dev/null; then
                        for tz in /sys/class/thermal/thermal_zone*; do
                            [ -d "${'$'}tz" ] || continue
                            tzt=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                            case "${'$'}tzt" in
                                *pmic*|*pm660*|*smb*|*cpu*|*gpu*) continue ;;
                                battery|bms|mtktsbattery|battery_*|bms_*)
                                    tzv=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
                                    if [ -n "${'$'}tzv" ] && [ "${'$'}tzv" -gt 10000 ] 2>/dev/null; then
                                        if [ "${'$'}is_spoofed_temp" = "1" ] && { [ "${'$'}tzv" = "25000" ] || [ "${'$'}tzv" = "28000" ]; }; then
                                            continue
                                        fi
                                        rtmp="${'$'}tzv"
                                        break
                                    fi
                                    ;;
                            esac
                        done
                    fi
                    if [ "${'$'}is_spoofed_temp" = "1" ] && { [ -z "${'$'}rtmp" ] || [ "${'$'}rtmp" -le 0 ] 2>/dev/null; }; then
                        for tz in /sys/class/thermal/thermal_zone*; do
                            [ -d "${'$'}tz" ] || continue
                            tzt=${'$'}(cat "${'$'}tz/type" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                            case "${'$'}tzt" in
                                *mtktswmt*)
                                    tzv=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
                                    [ -n "${'$'}tzv" ] && [ "${'$'}tzv" -gt 10000 ] 2>/dev/null && rtmp="${'$'}tzv" && break
                                    ;;
                            esac
                        done
                    fi
                    [ -z "${'$'}rtmp" ] || [ "${'$'}rtmp" -le 0 ] 2>/dev/null && rtmp=${'$'}temp
                    grd=${'$'}([ -f /dev/lynx_charging_guard ] && echo 1 || echo 0)
                    cst=${'$'}(cat /dev/lynx_charging_state 2>/dev/null || echo "")
                    bpa=${'$'}([ -f /dev/lynx_bypass_active ] && echo 1 || echo 0)

                    # Multi-vendor PMIC detection
                    pmic_sig=""
                    if [ -d /sys/bus/i2c/drivers/rt9759 ] || [ -d /sys/devices/platform/odm/odm:tran_battery ] || [ -d /sys/devices/platform/tran_battery ]; then
                        pmic_sig="rt9759"
                    elif [ -d /sys/class/power_supply/smb1390 ] || [ -d /sys/bus/i2c/drivers/smb1390 ]; then
                        pmic_sig="smb1390"
                    elif [ -d /sys/class/power_supply/smb1355 ] || [ -d /sys/bus/i2c/drivers/smb1355 ]; then
                        pmic_sig="smb1355"
                    elif [ -d /sys/class/power_supply/bms ] || [ -d /sys/class/qcom-battery ]; then
                        pmic_sig="qcom_pmic"
                    elif [ -e /sys/class/power_supply/sec-direct-charger ]; then
                        pmic_sig="sec_direct"
                    elif [ -d /sys/bus/i2c/drivers/max77705 ] || [ -d /sys/bus/i2c/drivers/max77854 ] || [ -d /sys/class/power_supply/sec-charger ]; then
                        pmic_sig="sec_max"
                    elif [ -d /sys/bus/i2c/drivers/ln8000 ] || [ -d /sys/bus/i2c/drivers/sc8551 ] || [ -e /sys/class/power_supply/battery/sub_charger_type ]; then
                        pmic_sig="mi_pump"
                    elif [ -e /sys/class/power_supply/battery/vooc_charging ] || [ -e /sys/class/power_supply/battery/cool_mode ]; then
                        pmic_sig="vooc_pump"
                    elif [ -d /sys/bus/i2c/drivers/max77759 ] || [ -d /sys/bus/i2c/drivers/da9121 ]; then
                        pmic_sig="pixel_pmic"
                    fi

                    # Multi-vendor fast charging protocol signals
                    sec_sig=${'$'}(cat /sys/class/power_supply/battery/afc_result 2>/dev/null || cat /sys/class/power_supply/battery/charge_mode 2>/dev/null || echo "")
                    vooc_sig=${'$'}(cat /sys/class/power_supply/battery/vooc_charging 2>/dev/null || cat /sys/class/power_supply/battery/fast_charge_user_type 2>/dev/null || echo "")
                    qc_sig=${'$'}(cat /sys/class/power_supply/usb/quick_charge_type 2>/dev/null || cat /sys/class/qcom-battery/qc_type 2>/dev/null || cat /sys/class/power_supply/usb/real_type 2>/dev/null || cat /sys/class/power_supply/usb/type 2>/dev/null || echo "")
                    mi_sig=${'$'}(cat /sys/class/power_supply/battery/fastcharge_mode 2>/dev/null || cat /sys/class/power_supply/battery/boost_current 2>/dev/null || echo "")
                    pd_raw=${'$'}(cat /sys/class/power_supply/usb/pd_active 2>/dev/null || cat /sys/class/typec/pd_active 2>/dev/null || echo "")
                    if [ "${'$'}pd_raw" = "1" ] || [ "${'$'}pd_raw" = "2" ]; then pd_sig="${'$'}pd_raw"; else pd_sig=""; fi

                    mtk_chg=${'$'}(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null || echo "")
                    ptyp=${'$'}(cat /sys/class/power_supply/usb/type 2>/dev/null || cat /sys/class/power_supply/usb/real_type 2>/dev/null || echo "")
                    [ -z "${'$'}ptyp" ] && [ -n "${'$'}mtk_chg" ] && [ "${'$'}mtk_chg" != "0" ] && ptyp="MTK_${'$'}mtk_chg"
                    [ -z "${'$'}ptyp" ] && [ -d /sys/class/power_supply/pc_port ] && ptyp="SDP"
                    rcbl=${'$'}(cat /sys/devices/platform/battery/FG_meter_resistance 2>/dev/null || cat /sys/class/power_supply/battery/resistance 2>/dev/null || cat /sys/class/power_supply/bms/resistance 2>/dev/null || echo 0)
                    spftmp=${'$'}(cat /dev/lynx_spoofed_batt_temp 2>/dev/null || cat /sys/devices/platform/battery/Battery_Temperature 2>/dev/null || echo 0)
                    centi_raw=${'$'}(sed -n 's/.*ui_soc_centi=\([0-9]*\).*/\1/p' /proc/lynx/soc_centi 2>/dev/null | head -n 1)
                    [ -z "${'$'}centi_raw" ] && centi_raw=-1
                    ta_fast=0
                    if grep -q "Transsion RFC Fast TA.*: 1" /proc/lynx/status 2>/dev/null; then ta_fast=1; fi
                    hyp_proc=${'$'}(cat /proc/lynx/hyper_charge 2>/dev/null || echo 0)
                    gcg=${'$'}(cat /dev/lynx_game_charge_guard 2>/dev/null | tr '\n' ' ' | xargs)

                    echo "${'$'}cap|${'$'}stat|${'$'}hlth|${'$'}temp|${'$'}volt|${'$'}cur|${'$'}cyc|${'$'}cnt|${'$'}adpv|${'$'}chgtyp|${'$'}ibus|${'$'}rfc|${'$'}rtmp|${'$'}grd|${'$'}cst|${'$'}pmic_sig|${'$'}sec_sig|${'$'}vooc_sig|${'$'}qc_sig|${'$'}mi_sig|${'$'}pd_sig|${'$'}ptyp|${'$'}rcbl|${'$'}spftmp|${'$'}is_plugged|${'$'}bpa|${'$'}full|${'$'}centi_raw|${'$'}ta_fast|${'$'}hyp_proc|${'$'}gcg"

                    if [ "$deepFlag" = "1" ]; then
                        echo "---ADC---"
                        echo "Pump_Express_VCharger=${'$'}adpv"
                        echo "Pump_Express_ICharger=${'$'}raw_ibus"
                        echo "ADC_Charger_Voltage=${'$'}(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null || echo 0)"
                        echo "BatteryAverageCurrent=${'$'}(cat /sys/class/power_supply/battery/BatteryAverageCurrent 2>/dev/null || echo 0)"
                        echo "sc_ibat_limit=${'$'}(cat /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null || echo 0)"
                        echo "pdc_max_watt=${'$'}(cat /sys/devices/platform/charger/pdc_max_watt 2>/dev/null || echo 0)"
                        echo "input_current=${'$'}(cat /sys/devices/platform/charger/input_current 2>/dev/null || echo 0)"
                        echo "chg1_current=${'$'}(cat /sys/devices/platform/charger/chg1_current 2>/dev/null || echo 0)"
                        echo "BN_TestMode=${'$'}(cat /sys/devices/platform/charger/BN_TestMode 2>/dev/null || echo 0)"
                        echo "pe40=${'$'}(cat /sys/devices/platform/charger/pe40 2>/dev/null || echo 0)"
                        echo "Battery_Temperature=${'$'}spftmp"
                        echo "pcb_thermal_debug=${'$'}(cat /sys/devices/platform/odm/odm:tran_battery/pcb_thermal_debug 2>/dev/null || cat /sys/devices/platform/tran_battery/pcb_thermal_debug 2>/dev/null || echo 0)"

                        echo "---TZ---"
                        for tz in /sys/class/thermal/thermal_zone*; do
                            [ -d "${'$'}tz" ] || continue
                            t=${'$'}(cat "${'$'}tz/type" 2>/dev/null)
                            v=${'$'}(cat "${'$'}tz/temp" 2>/dev/null)
                            [ -n "${'$'}t" ] && [ -n "${'$'}v" ] && echo "${'$'}{tz##*/}:${'$'}{t}:${'$'}{v}"
                        done
                    fi
                """.trimIndent()
                val r = Shell.cmd(script).exec()
                val lines = r.out
                val firstLine = lines.firstOrNull { it.contains("|") }?.trim() ?: return@withContext null
                val parts = firstLine.split("|")
                if (parts.size >= 8) {
                    val cap = parts[0].toIntOrNull() ?: 0
                    val stat = parts[1].ifBlank { "Unknown" }
                    val hlth = parts[2].ifBlank { "Good" }
                    val pmicSig = parts.getOrNull(15)?.trim() ?: ""
                    val rawTemp = parts[3].toFloatOrNull() ?: 0f
                    val tempC = if (kotlin.math.abs(rawTemp) > 1000f) rawTemp / 1000f else if (kotlin.math.abs(rawTemp) > 100f) rawTemp / 10f else rawTemp
                    val rawVolt = parts[4].toIntOrNull() ?: 0
                    val voltMv = if (kotlin.math.abs(rawVolt) > 100000) rawVolt / 1000 else rawVolt
                    val rawCur = parts[5].toIntOrNull() ?: 0
                    val isQcomUnit = pmicSig == "smb1390" || pmicSig == "smb1355" || pmicSig == "qcom_pmic" || probeOemChargingHwFlags().hasQcom
                    val curMa = if (Math.abs(rawCur) >= 10000 || (isQcomUnit && Math.abs(rawVolt) >= 100000)) rawCur / 1000 else rawCur
                    val cyc = parts[6].toIntOrNull() ?: -1
                    val rawCnt = parts[7].toIntOrNull() ?: 0
                    val cntMah = if (rawCnt > 100000) rawCnt / 1000 else rawCnt
                    val rawFull = parts.getOrNull(26)?.toLongOrNull() ?: 0L
                    val fullChargeMah = when {
                        rawFull in 1_000L..20_000L -> rawFull.toInt()
                        rawFull > 100_000L -> (rawFull / 1000L).toInt()
                        else -> 0
                    }
                    val rawCenti = parts.getOrNull(27)?.trim()?.toIntOrNull() ?: -1
                    val clampedCap = cap.coerceIn(0, 100)
                    val safeCenti = if (rawCenti in 0..10_000) {
                        val low = clampedCap * 100
                        val high = if (clampedCap >= 100) 10_000 else low + 99
                        rawCenti.coerceIn(low, high)
                    } else -1
                    val kernelTaFast = parts.getOrNull(28)?.trim() == "1"
                    val kernelHyperProc = parts.getOrNull(29)?.trim() == "1"
                    val rawGcg = parts.getOrNull(30)?.trim().orEmpty()
                    val gcgLayer = Regex("""layer=([a-zA-Z0-9_]+)""").find(rawGcg)?.groupValues?.getOrNull(1) ?: "none"
                    val gcgMa = Regex("""ma=([0-9]+)""").find(rawGcg)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val rawAdpv = parts.getOrNull(8)?.toIntOrNull() ?: 0
                    val chgTyp = parts.getOrNull(9) ?: ""
                    val adpMv = if (rawAdpv > 100000) rawAdpv / 1000 else rawAdpv

                    val rawIbus = parts.getOrNull(10)?.toIntOrNull() ?: 0
                    val ibusMa = if (Math.abs(rawIbus) > 10000) rawIbus / 1000 else rawIbus
                    val rfcAuth = parts.getOrNull(11)?.trim() == "1"
                    val rawRtmp = parts.getOrNull(12)?.toFloatOrNull() ?: 0f
                    val realTempC = if (kotlin.math.abs(rawRtmp) > 1000f) rawRtmp / 1000f else if (kotlin.math.abs(rawRtmp) > 100f) rawRtmp / 10f else rawRtmp
                    val rawSpf = parts.getOrNull(23)?.toFloatOrNull() ?: 0f
                    val spoofedTemp = if (kotlin.math.abs(rawSpf) > 1000f) rawSpf / 1000f else if (kotlin.math.abs(rawSpf) > 100f) rawSpf / 10f else rawSpf
                    val finalTempC = when {
                        tempC > 0f -> tempC
                        realTempC > 0f -> realTempC
                        spoofedTemp > 0f -> spoofedTemp
                        else -> 0f
                    }
                    val isGuardActive = parts.getOrNull(13)?.trim() == "1"
                    val chgState = parts.getOrNull(14)?.trim() ?: ""
                    val secSig = parts.getOrNull(16)?.trim() ?: ""
                    val voocSig = parts.getOrNull(17)?.trim() ?: ""
                    val qcSig = parts.getOrNull(18)?.trim() ?: ""
                    val miSig = parts.getOrNull(19)?.trim() ?: ""
                    val pdSig = parts.getOrNull(20)?.trim() ?: ""

                    val rawPtyp = parts.getOrNull(21)?.trim() ?: ""
                    val rawRcbl = parts.getOrNull(22)?.toIntOrNull() ?: 0

                    val isLaptop = rawPtyp.contains("SDP", ignoreCase = true) || rawPtyp.contains("CDP", ignoreCase = true) || rawPtyp.contains("PC", ignoreCase = true)
                    val portTypeDisplay = when {
                        isLaptop -> "USB PC/Laptop (SDP/CDP)"
                        rawPtyp.isNotBlank() && rawPtyp != "0" -> rawPtyp
                        else -> "Adaptor Charger"
                    }

                    // Parse Raw ADC block
                    val adcMap = mutableMapOf<String, String>()
                    var inAdc = false
                    var inTz = false
                    val tzList = mutableListOf<Pair<String, Float>>()

                    for (l in lines) {
                        val trimmed = l.trim()
                        if (trimmed == "---ADC---") {
                            inAdc = true
                            inTz = false
                            continue
                        } else if (trimmed == "---TZ---") {
                            inAdc = false
                            inTz = true
                            continue
                        }

                        if (inAdc && trimmed.contains("=")) {
                            val kv = trimmed.split("=", limit = 2)
                            if (kv.size == 2) adcMap[kv[0]] = kv[1]
                        } else if (inTz && trimmed.contains(":")) {
                            val tzParts = trimmed.split(":")
                            if (tzParts.size >= 3) {
                                val zName = "${tzParts[0]} (${tzParts[1]})"
                                val rawTzTemp = tzParts[2].toFloatOrNull() ?: 0f
                                val absTemp = kotlin.math.abs(rawTzTemp)
                                val normTemp = if (absTemp > 1000f) rawTzTemp / 1000f else if (absTemp > 100f) rawTzTemp / 10f else rawTzTemp
                                if (normTemp in 1.0f..125.0f) {
                                    tzList.add(Pair(zName, normTemp))
                                }
                            }
                        }
                    }

                    val isPlugged = parts.getOrNull(24)?.trim() == "1"
                    val rawBpa = parts.getOrNull(25)?.trim() == "1"
                    val rawIsBypass = rawBpa || chgState.contains("bypass")
                    val isHardwareActivelyCharging = stat.equals("Charging", ignoreCase = true) && curMa > 150
                    val isBypassActive = rawIsBypass && !isHardwareActivelyCharging
                    val isCharging = isPlugged && (curMa > 50 || stat.equals("Charging", ignoreCase = true))
                    val isOvernightLatched = isPlugged && (cap >= 100 || stat.equals("Full", ignoreCase = true) || chgState.contains("bypass_100"))
                    val isLimitLatched = isPlugged && !isHardwareActivelyCharging && (chgState.contains("bypass_limit") || (isBypassActive && !isOvernightLatched && !chgState.contains("bypass_forced")))
                    val isTapering = isPlugged && (chgState.contains("tapering") || (cap in 80..99 && isCharging))

                    val cal = java.util.Calendar.getInstance()
                    val hr = cal.get(java.util.Calendar.HOUR_OF_DAY)
                    val isNightHour = (hr >= 23 || hr < 6)
                    val isNightPref = LynxRepository.appContext?.getSharedPreferences("lynx_charging_prefs", Context.MODE_PRIVATE)?.getBoolean("night_sleep_guard", false) == true
                    val isNightGentle = isPlugged && (chgState.contains("night_gentle") || (isNightPref && isNightHour && isCharging && !isOvernightLatched && !isLimitLatched))

                    val watt = if (isCharging && curMa > 0 && voltMv > 0) {
                        (curMa.toFloat() * voltMv.toFloat()) / 1_000_000f
                    } else 0f

                    val isRt9759Active = (rfcAuth || chgTyp == "9") &&
                            !isBypassActive && !isOvernightLatched &&
                            (adpMv >= 6500 || curMa >= 2500)

                    val activeIC = when {
                        !isPlugged -> "Standby / Baterai"
                        isRt9759Active -> "Direct Charge Pump (RT9759 2:1)"
                        pmicSig == "rt9759" -> "Switching Buck Converter (RT9471)"
                        pmicSig == "smb1390" || (qcSig.contains("QC", ignoreCase = true) && adpMv > 7000) -> "Qualcomm SMB1390 Dual-Pump"
                        pmicSig == "smb1355" -> "Qualcomm SMB1355 Companion PMIC"
                        pmicSig == "qcom_pmic" -> "Qualcomm PMIC (PM8150/PM6150 Buck)"
                        pmicSig == "sec_direct" -> "Samsung Direct Charger (S2MU/Maxim)"
                        pmicSig == "sec_max" -> "Samsung PMIC (Maxim MAX77x Buck)"
                        pmicSig == "mi_pump" -> "Xiaomi HyperCharge Dual-Pump (LN8000/SC8551)"
                        pmicSig == "vooc_pump" || voocSig == "1" -> "SuperVOOC / Warp Charge Pump"
                        pmicSig == "pixel_pmic" -> "Google Tensor PMIC (MAX77759)"
                        pmicSig.isNotBlank() -> "Switching Buck Converter ($pmicSig)"
                        else -> "Switching Buck Converter (Universal PMIC)"
                    }

                    val ptypUpper = rawPtyp.uppercase(java.util.Locale.US)
                    val qcUpper = qcSig.uppercase(java.util.Locale.US)

                    val oemFlags = probeOemChargingHwFlags()
                    val hasTranHw = pmicSig == "rt9759" || oemFlags.hasTran
                    val hasXiaomiHw = pmicSig == "mi_pump" || oemFlags.hasXiaomi
                    val hasOplusHw = pmicSig == "vooc_pump" || oemFlags.hasOplus
                    val hasSamsungHw = pmicSig == "sec_direct" || pmicSig == "sec_max" || oemFlags.hasSamsung
                    val hasQcomHw = pmicSig == "smb1390" || pmicSig == "smb1355" || pmicSig == "qcom_pmic" || oemFlags.hasQcom

                    val mfgUpper = android.os.Build.MANUFACTURER.uppercase(java.util.Locale.US)
                    val brandUpper = android.os.Build.BRAND.uppercase(java.util.Locale.US)

                    // Hardware Ground Truth Tier 1: Hardware physical nodes ALWAYS override software props
                    val isTranssion = hasTranHw || (!hasXiaomiHw && !hasOplusHw && !hasSamsungHw && !hasQcomHw &&
                            (mfgUpper.contains("INFINIX") || mfgUpper.contains("TECNO") || mfgUpper.contains("TRANSSION") ||
                             brandUpper.contains("INFINIX") || brandUpper.contains("TECNO")))

                    val isXiaomi = (hasXiaomiHw && !hasTranHw) || (!hasTranHw && !hasOplusHw && !hasSamsungHw &&
                            (mfgUpper.contains("XIAOMI") || brandUpper.contains("XIAOMI") || brandUpper.contains("REDMI") || brandUpper.contains("POCO")))

                    val isQualcommBrand = (!hasTranHw && !hasXiaomiHw && !hasOplusHw && !hasSamsungHw) &&
                            (hasQcomHw || mfgUpper.contains("SONY") || brandUpper.contains("SONY") ||
                             mfgUpper.contains("QUALCOMM") || brandUpper.contains("QUALCOMM") ||
                             mfgUpper.contains("MOTOROLA") || brandUpper.contains("MOTO") ||
                             android.os.Build.HARDWARE.contains("qcom", ignoreCase = true) ||
                             android.os.Build.BOARD.contains("msm", ignoreCase = true) ||
                             android.os.Build.BOARD.contains("kona", ignoreCase = true) ||
                             android.os.Build.BOARD.contains("taro", ignoreCase = true))

                    val isPropsSpoofed = (hasTranHw && (mfgUpper.contains("XIAOMI") || brandUpper.contains("XIAOMI") || brandUpper.contains("REDMI") || brandUpper.contains("POCO") || mfgUpper.contains("GOOGLE") || brandUpper.contains("GOOGLE") || mfgUpper.contains("ASUS") || brandUpper.contains("ASUS") || mfgUpper.contains("SONY") || brandUpper.contains("SONY"))) ||
                            (hasXiaomiHw && (mfgUpper.contains("INFINIX") || brandUpper.contains("INFINIX") || mfgUpper.contains("GOOGLE") || brandUpper.contains("GOOGLE") || mfgUpper.contains("ASUS") || brandUpper.contains("ASUS") || mfgUpper.contains("SONY") || brandUpper.contains("SONY"))) ||
                            (hasQcomHw && (mfgUpper.contains("INFINIX") || brandUpper.contains("INFINIX") || mfgUpper.contains("TECNO") || brandUpper.contains("TECNO")))

                    val hwPlatformStr = when {
                        hasTranHw -> "Transsion"
                        hasXiaomiHw -> "Xiaomi"
                        hasOplusHw -> "OPPO/Realme"
                        hasSamsungHw -> "Samsung"
                        hasQcomHw -> "Qualcomm"
                        isTranssion -> "Transsion"
                        isXiaomi -> "Xiaomi"
                        isQualcommBrand -> "Qualcomm"
                        else -> "Generic Linux"
                    }

                    val spoofDetailStr = if (isPropsSpoofed) {
                        "Props: ${android.os.Build.MANUFACTURER} (${android.os.Build.MODEL}) | Hardware: $hwPlatformStr"
                    } else ""

                    val protocol = when {
                        !isPlugged -> "Battery Power"

                        // 1. Genuine Transsion Fast Charge (ONLY on genuine Infinix / Tecno hardware)
                        isTranssion && (rfcAuth || chgTyp == "9" || rawPtyp == "MTK_9" || ptypUpper.contains("TRAN") || ptypUpper.contains("RFC")) && pdSig.isBlank() && !ptypUpper.contains("PD") -> {
                            val wLabel = when {
                                watt >= 55f -> "68W"
                                watt >= 38f -> "45W"
                                watt >= 22f -> "33W"
                                watt >= 12f -> "18W"
                                adpMv > 8000 -> "Super Charge"
                                else -> "Flash"
                            }
                            if (wLabel == "Super Charge") "Transsion Super Charge (PE+)" else "Transsion $wLabel (PE+)"
                        }

                        // 2. USB Power Delivery & PPS
                        pdSig == "1" || pdSig == "2" || chgTyp == "7" || rawPtyp == "MTK_7" ||
                                ptypUpper.contains("PD") || ptypUpper.contains("PPS") -> {
                            if (pdSig == "2" || ptypUpper.contains("PPS") || adpMv > 8500) "USB-PD / PPS"
                            else "USB-PD"
                        }

                        // 3. SuperVOOC / Dart (OPPO / Realme / OnePlus)
                        voocSig == "1" || voocSig == "2" || ptypUpper.contains("VOOC") || ptypUpper.contains("DART") -> "SuperVOOC / Dart"

                        // 4. Xiaomi TurboCharge / HyperCharge (Xiaomi / Redmi / POCO)
                        isXiaomi && (miSig == "1" || miSig == "2" || ptypUpper.contains("TURBO") || ptypUpper.contains("HYPER") || (adpMv > 8000 && !ptypUpper.contains("PD"))) -> {
                            val wLabel = when {
                                watt >= 100f -> "120W HyperCharge"
                                watt >= 55f -> "67W TurboCharge"
                                watt >= 28f -> "33W TurboCharge"
                                watt >= 15f -> "TurboCharge"
                                else -> "Fast Charge"
                            }
                            "Xiaomi $wLabel"
                        }

                        // 5. Samsung SFC / AFC
                        secSig == "1" || secSig.contains("AFC", ignoreCase = true) -> if (adpMv > 8000) "Samsung SFC (25W/45W)" else "Samsung AFC"

                        // 6. Qualcomm Quick Charge
                        ptypUpper.contains("HVDCP_3P5") || qcUpper.contains("4") || qcUpper.contains("5") -> "Qualcomm QC 4/5"
                        ptypUpper.contains("HVDCP_3") || qcUpper.contains("3") || qcUpper.contains("QC3") -> "Qualcomm QC 3.0"
                        ptypUpper.contains("HVDCP") || qcUpper.contains("2") || qcUpper.contains("QC2") || qcUpper.contains("QC") || (qcSig.isNotBlank() && qcSig != "0") -> "Qualcomm QC"
                        isQualcommBrand && (adpMv > 8000 || watt >= 10f) -> if (adpMv > 8000) "Qualcomm QC 3.0" else "Qualcomm QC"

                        // 7. Generic MediaTek Pump Express
                        chgTyp == "8" || rawPtyp == "MTK_8" || ptypUpper.contains("PUMP") || ptypUpper.contains("PE") -> "MTK Pump Express"

                        // 8. High voltage / high power generic fallback
                        adpMv > 8500 || (watt >= 15f && isCharging) -> {
                            if (isTranssion) "Transsion Super Charge (PE+)" else "Adaptor Cepat (Fast)"
                        }

                        // 9. PC / Laptop port
                        isLaptop || ptypUpper.contains("SDP") || ptypUpper.contains("CDP") -> "USB PC / Laptop"

                        // 10. Default
                        else -> if (isTranssion && isCharging) "Transsion Super Charge (PE+)" else "Adaptor Standar (DCP)"
                    }

                    val adapterWatt = if (isPlugged && adpMv in 4000..25000 && ibusMa in 100..15000) {
                        (adpMv.toFloat() * ibusMa.toFloat()) / 1_000_000f
                    } else {
                        0f
                    }

                    val effectiveIbusMa = if (isPlugged && ibusMa in 100..15000) {
                        ibusMa
                    } else {
                        0
                    }

                    val efficiency = if (isPlugged && adapterWatt > 0.5f && watt > 0.5f) {
                        ((watt / adapterWatt) * 100f).toInt().coerceIn(50, 99)
                    } else 0

                    BatteryDetails(
                        level = cap,
                        status = stat,
                        health = hlth,
                        tempC = finalTempC,
                        voltageMv = voltMv,
                        currentMa = curMa,
                        cycleCount = cyc,
                        chargeCounterMah = cntMah,
                        fullChargeCapacityMah = fullChargeMah,
                        chargerVoltageMv = adpMv,
                        chargerWatt = watt,
                        fastChargeProtocol = protocol,
                        activeICName = activeIC,
                        adapterVoltageMv = adpMv,
                        adapterCurrentMa = effectiveIbusMa,
                        adapterWatt = adapterWatt,
                        chargingEfficiencyPercent = efficiency,
                        realPhysicalTempC = realTempC,
                        spoofedTempC = spoofedTemp,
                        cableResistanceMohm = rawRcbl,
                        portType = portTypeDisplay,
                        isLaptopPort = isLaptop,
                        rawAdcDetails = adcMap,
                        thermalZoneMatrix = tzList,
                        isPlugged = isPlugged,
                        isEmergencyGuardActive = isGuardActive,
                        isOvernightBypassLatched = isOvernightLatched,
                        isSmartLimitLatched = isLimitLatched,
                        isBypassActive = isBypassActive,
                        isSmartTaperingActive = isTapering,
                        isNightGentleActive = isNightGentle,
                        isPropsSpoofed = isPropsSpoofed,
                        spoofDetails = spoofDetailStr,
                        hardwarePlatform = hwPlatformStr,
                        capacityCenti = safeCenti,
                        hyperDecimalActive = isCharging && !isBypassActive && (
                            kernelTaFast || pdSig.isNotBlank() || adpMv >= 7500 ||
                                (kernelHyperProc && (watt >= 10f || kotlin.math.abs(curMa) >= 1800)) ||
                                watt >= 15f
                        ),
                        preciseSocSource = if (safeCenti >= 0) "kernel_gm30_centi" else "",
                        kernelRfcFastTa = kernelTaFast,
                        gameChargeGuardLayer = gcgLayer,
                        gameChargeGuardMa = gcgMa
                    )
                } else null
            } catch (e: Exception) { null }
        }

        suspend fun readBatteryInfoStats(currentDetails: BatteryDetails?): BatteryInfoStats = LynxBatteryInfoStatsRepository.readBatteryInfoStats(currentDetails)

}
