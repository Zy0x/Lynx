package com.noir.lynx.data

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Universal multi-backend Haptic / Vibrator hardware discovery, tuning, and pulse testing.
 * Supports:
 *  - Sol-HapticControl / percentage `strength` (`0..135%`)
 *  - Qualcomm QTI / EXKM / FKM `vmax_mv` & `vmax_mv_strong`
 *  - Qualcomm PMIC `vtg_level` (`vtg_min`..`vtg_max`)
 *  - Awinic LRA `AW862xx` / `AW869xx` `gain` (`0x00..0x80` / `0xB0`)
 *  - Samsung `timed_output/vibrator/intensity` (`0..10000`)
 *  - Generic `leds/vibrator/{level,amplitude}`
 */
object LynxHapticRepository {

    private const val HAPTIC_BOOT_CONF = "/data/adb/modules/Lynx/haptic_boot.conf"

    suspend fun readHapticControl(): HapticControlInfo = withContext(Dispatchers.IO) {
        try {
            val script = """
                backend=""
                node=""
                driver="Generic Vibrator"
                raw_val=""
                min_raw=0
                max_raw=100
                max_pct=100
                cur_pct=100
                vmax_mv=0
                gain_hex=""
                f0_val=""
                vbat_comp=-1
                vbat_comp_node=""
                status_line=""

                # Locate Awinic / device sysfs dir for extra LRA telemetry
                dev_dir=""
                for d in /sys/class/leds/vibrator/device /sys/class/leds/vibrator/awinic_haptic /sys/bus/i2c/drivers/awinic_haptic/*; do
                    if [ -d "${'$'}d" ] && [ -f "${'$'}d/gain" ]; then
                        dev_dir="${'$'}d"
                        break
                    fi
                done

                if [ -f /sys/class/leds/vibrator/strength ]; then
                    backend="sol_strength"
                    node="/sys/class/leds/vibrator/strength"
                    raw_val=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    [ -z "${'$'}raw_val" ] && raw_val=100
                    min_raw=0; max_raw=135; max_pct=135
                    cur_pct=${'$'}raw_val
                    driver="AW8622X LRA • Sol-HapticControl"
                    if [ -f /sys/class/leds/vibrator/haptic_status ]; then
                        st=${'$'}(cat /sys/class/leds/vibrator/haptic_status 2>/dev/null)
                        drv_hdr=${'$'}(echo "${'$'}st" | grep '^driver=' | head -n 1 | cut -d= -f2-)
                        [ -n "${'$'}drv_hdr" ] && driver="${'$'}drv_hdr"
                        gain_hex=${'$'}(echo "${'$'}st" | grep -o 'hw_playcfg2=0x[0-9A-Fa-f]*' | cut -d= -f2)
                        vmax_mv=${'$'}(echo "${'$'}st" | grep -o 'vmax_mv=[0-9]*' | cut -d= -f2)
                        f0_val=${'$'}(echo "${'$'}st" | grep -o 'f0=[0-9]*' | cut -d= -f2)
                    fi
                elif [ -f /sys/class/leds/vibrator/vmax_mv ] || [ -f /sys/class/leds/vibrator/vmax_mv_strong ] || [ -f /sys/devices/virtual/timed_output/vibrator/vmax_mv ]; then
                    backend="qti_vmax_mv"
                    for p in /sys/class/leds/vibrator/vmax_mv /sys/class/leds/vibrator/vmax_mv_strong /sys/devices/virtual/timed_output/vibrator/vmax_mv; do
                        [ -f "${'$'}p" ] && node="${'$'}p" && break
                    done
                    raw_val=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    [ -z "${'$'}raw_val" ] && raw_val=2500
                    min_raw=1000; max_raw=3596
                    dir=${'$'}(dirname "${'$'}node")
                    [ -f "${'$'}dir/vmax_mv_min" ] && mn=${'$'}(cat "${'$'}dir/vmax_mv_min" 2>/dev/null | tr -dc '0-9') && [ -n "${'$'}mn" ] && min_raw=${'$'}mn
                    [ -f "${'$'}dir/vmax_mv_max" ] && mx=${'$'}(cat "${'$'}dir/vmax_mv_max" 2>/dev/null | tr -dc '0-9') && [ -n "${'$'}mx" ] && max_raw=${'$'}mx
                    vmax_mv=${'$'}raw_val
                    if [ "${'$'}raw_val" -le 0 ]; then
                        cur_pct=0
                    elif [ "${'$'}max_raw" -gt "${'$'}min_raw" ]; then
                        cur_pct=${'$'}(( (raw_val - min_raw) * 100 / (max_raw - min_raw) ))
                        [ "${'$'}cur_pct" -lt 0 ] && cur_pct=0
                        [ "${'$'}cur_pct" -gt 100 ] && cur_pct=100
                    fi
                    driver="QTI Haptics (vmax_mv)"
                elif [ -f /sys/class/timed_output/vibrator/vtg_level ] || [ -f /sys/devices/virtual/timed_output/vibrator/vtg_level ]; then
                    backend="vtg_level"
                    for p in /sys/class/timed_output/vibrator/vtg_level /sys/devices/virtual/timed_output/vibrator/vtg_level; do
                        [ -f "${'$'}p" ] && node="${'$'}p" && break
                    done
                    dir=${'$'}(dirname "${'$'}node")
                    raw_val=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    min_raw=12; max_raw=31
                    [ -f "${'$'}dir/vtg_min" ] && mn=${'$'}(cat "${'$'}dir/vtg_min" 2>/dev/null | tr -dc '0-9') && [ -n "${'$'}mn" ] && min_raw=${'$'}mn
                    [ -f "${'$'}dir/vtg_max" ] && mx=${'$'}(cat "${'$'}dir/vtg_max" 2>/dev/null | tr -dc '0-9') && [ -n "${'$'}mx" ] && max_raw=${'$'}mx
                    [ -z "${'$'}raw_val" ] && raw_val=${'$'}max_raw
                    if [ "${'$'}max_raw" -gt "${'$'}min_raw" ]; then
                        cur_pct=${'$'}(( (raw_val - min_raw) * 100 / (max_raw - min_raw) ))
                        [ "${'$'}cur_pct" -lt 0 ] && cur_pct=0
                        [ "${'$'}cur_pct" -gt 100 ] && cur_pct=100
                    fi
                    driver="PMIC Vibrator (vtg_level)"
                elif [ -f /sys/class/leds/vibrator/gain ] || [ -n "${'$'}dev_dir" ]; then
                    backend="awinic_gain"
                    if [ -f /sys/class/leds/vibrator/gain ]; then
                        node="/sys/class/leds/vibrator/gain"
                    else
                        node="${'$'}dev_dir/gain"
                    fi
                    raw_str=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | awk '{print ${'$'}NF}')
                    gain_hex="${'$'}raw_str"
                    raw_val=${'$'}(printf "%d" "${'$'}raw_str" 2>/dev/null || echo 128)
                    min_raw=0; max_raw=128; max_pct=100
                    cur_pct=${'$'}(( raw_val * 100 / 128 ))
                    [ "${'$'}cur_pct" -gt 100 ] && cur_pct=100
                    driver="Awinic LRA Haptic (gain)"
                elif [ -f /sys/class/timed_output/vibrator/intensity ]; then
                    backend="samsung_intensity"
                    node="/sys/class/timed_output/vibrator/intensity"
                    raw_val=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    [ -z "${'$'}raw_val" ] && raw_val=10000
                    min_raw=0; max_raw=10000; max_pct=100
                    cur_pct=${'$'}(( raw_val / 100 ))
                    driver="Samsung Haptic (intensity)"
                elif [ -f /sys/class/leds/vibrator/level ] || [ -f /sys/class/leds/vibrator/amplitude ]; then
                    backend="generic_level"
                    for p in /sys/class/leds/vibrator/level /sys/class/leds/vibrator/amplitude; do
                        [ -f "${'$'}p" ] && node="${'$'}p" && break
                    done
                    raw_val=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    [ -z "${'$'}raw_val" ] && raw_val=100
                    min_raw=0; max_raw=255; max_pct=100
                    if [ "${'$'}raw_val" -le 100 ]; then
                        max_raw=100; cur_pct=${'$'}raw_val
                    else
                        cur_pct=${'$'}(( raw_val * 100 / 255 ))
                    fi
                    driver="Generic LED Vibrator"
                fi

                if [ -n "${'$'}dev_dir" ]; then
                    if [ -z "${'$'}f0_val" ] && [ -f "${'$'}dev_dir/f0" ]; then
                        f0_val=${'$'}(cat "${'$'}dev_dir/f0" 2>/dev/null | head -n 1 | tr -dc '0-9')
                    fi
                    if [ -f "${'$'}dev_dir/ram_vbat_comp" ]; then
                        vbat_comp_node="${'$'}dev_dir/ram_vbat_comp"
                        vc=${'$'}(cat "${'$'}vbat_comp_node" 2>/dev/null | grep -oE '[01]' | tail -n 1)
                        [ -n "${'$'}vc" ] && vbat_comp=${'$'}vc
                    fi
                fi

                apply_boot=0
                if [ -f "$HAPTIC_BOOT_CONF" ]; then
                    ab=${'$'}(grep '^APPLY_ON_BOOT=' "$HAPTIC_BOOT_CONF" 2>/dev/null | cut -d= -f2 | tr -dc '01')
                    [ "${'$'}ab" = "1" ] && apply_boot=1
                fi

                echo "BACKEND=${'$'}backend"
                echo "NODE=${'$'}node"
                echo "DRIVER=${'$'}driver"
                echo "RAW=${'$'}raw_val"
                echo "MIN_RAW=${'$'}min_raw"
                echo "MAX_RAW=${'$'}max_raw"
                echo "MAX_PCT=${'$'}max_pct"
                echo "CUR_PCT=${'$'}cur_pct"
                echo "VMAX_MV=${'$'}vmax_mv"
                echo "GAIN_HEX=${'$'}gain_hex"
                echo "F0=${'$'}f0_val"
                echo "VBAT_COMP=${'$'}vbat_comp"
                echo "VBAT_COMP_NODE=${'$'}vbat_comp_node"
                echo "APPLY_BOOT=${'$'}apply_boot"
            """.trimIndent()

            val res = Shell.cmd(script).exec()
            val kv = res.out.mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }.toMap()

            val backend = kv["BACKEND"].orEmpty()
            if (backend.isEmpty()) {
                return@withContext HapticControlInfo(
                    isSupported = false,
                    unsupportedReason = "Node kontrol kekuatan getar/haptic (vmax_mv, strength, gain, vtg_level, intensity) tidak ditemukan di kernel perangkat ini"
                )
            }

            val f0Raw = kv["F0"]?.toIntOrNull() ?: 0
            val f0Hz = if (f0Raw >= 500) String.format("%.1f Hz", f0Raw / 10.0)
            else if (f0Raw > 0) "$f0Raw Hz" else ""
            val vbatCompRaw = kv["VBAT_COMP"]?.toIntOrNull() ?: -1

            HapticControlInfo(
                isSupported = true,
                unsupportedReason = "",
                backendId = backend,
                sysfsPath = kv["NODE"].orEmpty(),
                driverLabel = kv["DRIVER"].orEmpty().ifEmpty { "Universal Haptic" },
                strengthPct = kv["CUR_PCT"]?.toIntOrNull()?.coerceIn(0, 135) ?: 100,
                maxStrengthPct = kv["MAX_PCT"]?.toIntOrNull()?.coerceIn(100, 135) ?: 100,
                minRaw = kv["MIN_RAW"]?.toIntOrNull() ?: 0,
                maxRaw = kv["MAX_RAW"]?.toIntOrNull() ?: 100,
                rawValue = kv["RAW"].orEmpty(),
                vmaxMv = kv["VMAX_MV"]?.toIntOrNull() ?: 0,
                gainHex = kv["GAIN_HEX"].orEmpty(),
                resonantF0Label = f0Hz,
                vbatCompSupported = vbatCompRaw >= 0 && !kv["VBAT_COMP_NODE"].isNullOrEmpty(),
                vbatCompEnabled = vbatCompRaw == 1,
                vbatCompPath = kv["VBAT_COMP_NODE"].orEmpty(),
                applyOnBoot = kv["APPLY_BOOT"] == "1"
            )
        } catch (e: Exception) {
            HapticControlInfo(
                isSupported = false,
                unsupportedReason = "Pemeriksaan driver haptic gagal: ${e.message}"
            )
        }
    }

    suspend fun applyHapticStrength(
        info: HapticControlInfo,
        strengthPct: Int,
        applyOnBoot: Boolean = info.applyOnBoot
    ): Boolean = withContext(Dispatchers.IO) {
        if (!info.isSupported || info.sysfsPath.isEmpty()) return@withContext false
        val clampedPct = strengthPct.coerceIn(0, info.maxStrengthPct)
        val writeValue = computeBackendWriteValue(info, clampedPct)
        try {
            val bootBlock = if (applyOnBoot) {
                """
                mkdir -p /data/adb/modules/Lynx 2>/dev/null
                cat > "$HAPTIC_BOOT_CONF" << 'EOF'
APPLY_ON_BOOT=1
BACKEND=${info.backendId}
NODE=${info.sysfsPath}
VALUE=$writeValue
STRENGTH_PCT=$clampedPct
VBAT_COMP_NODE=${info.vbatCompPath}
VBAT_COMP=${if (info.vbatCompEnabled) 1 else 0}
EOF
                chmod 644 "$HAPTIC_BOOT_CONF" 2>/dev/null
                """.trimIndent()
            } else {
                """
                if [ -f "$HAPTIC_BOOT_CONF" ]; then
                    sed -i 's/^APPLY_ON_BOOT=.*/APPLY_ON_BOOT=0/' "$HAPTIC_BOOT_CONF" 2>/dev/null || rm -f "$HAPTIC_BOOT_CONF"
                fi
                """.trimIndent()
            }

            val script = """
                node="${info.sysfsPath}"
                if [ -f "${'$'}node" ]; then
                    chmod 664 "${'$'}node" 2>/dev/null
                    echo "$writeValue" > "${'$'}node" 2>/dev/null
                    rc=${'$'}?
                    $bootBlock
                    [ ${'$'}rc -eq 0 ] && echo 1 || echo 0
                else
                    echo 0
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.out.firstOrNull()?.trim() == "1"
        } catch (_: Exception) {
            false
        }
    }

    suspend fun setVbatCompensation(
        info: HapticControlInfo,
        enabled: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (!info.vbatCompSupported || info.vbatCompPath.isEmpty()) return@withContext false
        val v = if (enabled) "1" else "0"
        try {
            val script = """
                node="${info.vbatCompPath}"
                if [ -f "${'$'}node" ]; then
                    chmod 664 "${'$'}node" 2>/dev/null
                    echo "$v" > "${'$'}node" 2>/dev/null && echo 1 || echo 0
                else
                    echo 0
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.out.firstOrNull()?.trim() == "1"
        } catch (_: Exception) {
            false
        }
    }

    suspend fun triggerHardwarePulse(durationMs: Int): Boolean = withContext(Dispatchers.IO) {
        val dur = durationMs.coerceIn(10, 500)
        try {
            val script = """
                if [ -f /sys/class/leds/vibrator/duration ] && [ -f /sys/class/leds/vibrator/activate ]; then
                    echo "$dur" > /sys/class/leds/vibrator/duration 2>/dev/null
                    echo 1 > /sys/class/leds/vibrator/activate 2>/dev/null
                    echo 1
                elif [ -f /sys/class/timed_output/vibrator/enable ]; then
                    echo "$dur" > /sys/class/timed_output/vibrator/enable 2>/dev/null
                    echo 1
                else
                    echo 0
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.out.firstOrNull()?.trim() == "1"
        } catch (_: Exception) {
            false
        }
    }

    private fun computeBackendWriteValue(info: HapticControlInfo, pct: Int): String {
        return when (info.backendId) {
            "sol_strength" -> pct.coerceIn(0, 135).toString()
            "qti_vmax_mv" -> {
                if (pct <= 0) "0"
                else {
                    val span = (info.maxRaw - info.minRaw).coerceAtLeast(1)
                    (info.minRaw + (pct.coerceIn(0, 100) * span) / 100).toString()
                }
            }
            "vtg_level" -> {
                val span = (info.maxRaw - info.minRaw).coerceAtLeast(1)
                (info.minRaw + (pct.coerceIn(0, 100) * span) / 100).toString()
            }
            "awinic_gain" -> {
                val gainInt = ((pct.coerceIn(0, info.maxStrengthPct) * 128) + 50) / 100
                String.format("0x%02X", gainInt.coerceIn(0, 0xB0))
            }
            "samsung_intensity" -> (pct.coerceIn(0, 100) * 100).toString()
            else -> {
                val maxR = info.maxRaw.coerceAtLeast(100)
                ((pct.coerceIn(0, 100) * maxR) / 100).toString()
            }
        }
    }
}
