package com.noir.lynx.feature.battery.data

import android.util.Log
import com.noir.lynx.data.LynxRepository
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ChargingRepository: Encapsulates hardware bypass, super fast charging,
 * power disconnect watchdog, and sysfs thermal/current controls.
 */
class ChargingRepository(
    private val repository: LynxRepository
) {
    companion object {
        private const val TAG = "LynxCharging"
        private const val MODULE_DIR = "/data/adb/modules/Lynx"
        private val LYNXD_PATH get() = LynxRepository.getLynxdPath()
    }

    suspend fun setMaxBatteryPercent(percent: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safePercent = percent.coerceIn(50, 100)
            repository.writeStateKey("charging.max_battery_percent", safePercent.toString(), "val")
            val nativeResult = Shell.cmd("if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging apply && echo lynx_applied; fi").exec()
            if (nativeResult.isSuccess && nativeResult.out.any { it.trim() == "lynx_applied" }) {
                // An apply command can exit successfully while a policy guard has
                // skipped it. Verify the latch if this battery is already past
                // its requested limit instead of reporting a false success.
                val liveLevel = Shell.cmd("cat /sys/class/power_supply/battery/capacity 2>/dev/null || echo 0").exec()
                    .out.firstOrNull()?.trim()?.toIntOrNull() ?: 0
                if (safePercent >= 100 || liveLevel < safePercent) return@withContext true
                val status = Shell.cmd("'$LYNXD_PATH' charging status 2>/dev/null").exec()
                val latched = status.out.any {
                    it.contains("\"smart_limit_latched\": true") || it.contains("\"overnight_bypass_latched\": true")
                }
                return@withContext latched
            }

            // Standalone mode: use only a kernel stop-limit node the device
            // actually exposes, and report unsupported when neither is writable.
            val fallback = Shell.cmd("""
                applied=0
                for node in /sys/class/power_supply/battery/charge_control_limit_max /sys/class/power_supply/battery/charge_control_limit; do
                    [ -w "${'$'}node" ] || continue
                    if printf '%s\n' '$safePercent' > "${'$'}node" 2>/dev/null; then applied=1; fi
                done
                [ "${'$'}applied" = "1" ] && echo node_applied || echo unsupported
            """.trimIndent()).exec()
            fallback.isSuccess && fallback.out.any { it.trim() == "node_applied" }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun setAutoCutEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val fullVal = if (enabled) "1" else "0"
            val syncFullBypassCmd = "if [ -e /proc/lynx/full_bypass ]; then chmod 644 /proc/lynx/full_bypass 2>/dev/null; echo $fullVal > /proc/lynx/full_bypass 2>/dev/null; fi"
            val nativeResult = Shell.cmd("$syncFullBypassCmd; if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging apply && echo lynx_applied; fi").exec()
            if (nativeResult.isSuccess && nativeResult.out.any { it.trim() == "lynx_applied" }) {
                return@withContext true
            }
            if (!enabled) {
                Shell.cmd("""
                    if [ ! -e /proc/lynx/bypass_charging ]; then
                        for node in /sys/class/power_supply/battery/charge_control_limit_max /sys/class/power_supply/battery/charge_control_limit; do
                            [ -w "${'$'}node" ] && printf '100\n' > "${'$'}node" 2>/dev/null
                        done
                        for node in /sys/class/power_supply/battery/charging_enabled /sys/class/power_supply/battery/battery_charging_enabled; do
                            [ -w "${'$'}node" ] && printf '1\n' > "${'$'}node" 2>/dev/null
                        done
                        for node in /sys/class/power_supply/battery/input_suspend; do
                            [ -w "${'$'}node" ] && printf '0\n' > "${'$'}node" 2>/dev/null
                        done
                        rm -f /dev/lynx_bypass_active 2>/dev/null
                        dumpsys battery reset 2>/dev/null
                    fi
                """.trimIndent()).exec()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Apply OEM bypass, fast-charge negotiation, or standard-rate charging mode.
     * Supports Qualcomm Snapdragon, MediaTek (Dimensity/Helio), Samsung Exynos,
     * Google Tensor, Xiaomi, OnePlus/OPPO, ASUS ROG, and Universal Linux kernels.
     */
    suspend fun applyChargingMode(
        bypass: Boolean,
        extremeCharging: Boolean,
        limitMa: Int = 6000,
        highTargetPercent: Int = 90,
        lockoutBypass: Boolean = true,
        tempGuard: Boolean = true,
        maxBatteryPercent: Int = 80,
        isUnconstrainedMaxHw: Boolean = false,
        isLaptopPort: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            if (bypass) {
                val isPlugged = Shell.cmd(
                    "if cat /sys/class/power_supply/ac/online /sys/class/power_supply/usb/online /sys/class/power_supply/charger/online 2>/dev/null | grep -q '^1$' || " +
                    "[ \$(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null || echo 0) -gt 0 ] || " +
                    "[ \$(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null || echo 0) -gt 3500 ]; then echo 1; else echo 0; fi"
                ).exec().out.any { it.trim() == "1" }
                if (!isPlugged) {
                    android.util.Log.w("ChargingRepo", "Refusing bypass charging: Charger not connected (Brownout Guard).")
                    return@withContext false
                }
            }

            val effectiveMa = if (isLaptopPort) 1500 else if (isUnconstrainedMaxHw && extremeCharging) 12000 else limitMa.coerceIn(500, 25000)
            val allowUnconstrained = isUnconstrainedMaxHw && extremeCharging
            val nativeCmd = """
                if [ -x '$LYNXD_PATH' ]; then
                    '$LYNXD_PATH' state set charging.bypass_enabled=$bypass charging.extreme_charging_enabled=$extremeCharging charging.limit_current_ma=$effectiveMa charging.high_current_target_percent=$highTargetPercent charging.thermal_lockout_bypass_enabled=$lockoutBypass charging.emergency_temp_guard_enabled=$tempGuard charging.max_battery_percent=${maxBatteryPercent.coerceIn(50, 100)} charging.is_unconstrained_max_hw=$allowUnconstrained &&
                    '$LYNXD_PATH' charging apply && echo ok
                fi
            """.trimIndent()
            val fastRes = Shell.cmd(nativeCmd).exec()
            if (fastRes.isSuccess && fastRes.out.any { it.trim() == "ok" }) {
                return@withContext true
            }

            val script = if (bypass) {
                """
                cur_cap=${'$'}(cat /sys/class/power_supply/battery/capacity 2>/dev/null || echo 50)
                if [ "${'$'}cur_cap" -ge $maxBatteryPercent ] || [ "${'$'}cur_cap" -ge 100 ]; then
                    chmod 644 /sys/class/power_supply/battery/input_suspend 2>/dev/null
                    echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null

                    # Check for genuine hardware bypass switches
                    has_hw_bypass=0
                    for n in /sys/devices/platform/charger/bypass_charger /sys/class/power_supply/battery/device/smart_charging /sys/class/power_supply/battery/battery_care /sys/class/power_supply/battery/store_mode /sys/class/power_supply/battery/charge_stop_level; do
                        if [ -e "${'$'}n" ]; then has_hw_bypass=1; break; fi
                    done

                    if [ -e /proc/lynx/bypass_charging ]; then
                        chmod 644 /proc/lynx/bypass_charging 2>/dev/null
                        if printf '1' > /proc/lynx/bypass_charging 2>/dev/null; then
                            echo 1 > /dev/lynx_bypass_active 2>/dev/null
                        fi
                        dumpsys battery reset 2>/dev/null
                    elif [ "${'$'}has_hw_bypass" -eq 1 ]; then
                        # 1. MediaTek / Transsion Hardware Bypass
                        echo 1 > /sys/devices/platform/charger/bypass_charger 2>/dev/null
                        echo 0 > /sys/devices/platform/charger/enable_sc 2>/dev/null
                        echo "${'$'}cur_cap" > /sys/devices/platform/charger/sc_tuisoc 2>/dev/null
                        echo 0 > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
                        echo 0 > /sys/devices/platform/charger/chg1_current 2>/dev/null
                        echo 0 > /sys/devices/platform/charger/chg2_current 2>/dev/null
                        echo 2500000 > /sys/devices/platform/charger/input_current 2>/dev/null
                        echo "[30,0,35,0,0]" > /sys/devices/platform/odm/odm:tran_battery/pcb_thermal_debug 2>/dev/null
                        echo 1 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null

                        # 2. ASUS ROG Hardware Bypass
                        echo 1 > /sys/class/power_supply/battery/device/smart_charging 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/charging_limit_mode 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/smart_charging_activation 2>/dev/null

                        # 3. Sony Xperia Hardware Bypass
                        echo 1 > /sys/class/power_supply/battery/smart_charging_activation 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/battery_care 2>/dev/null

                        # 4. Samsung One UI Slate / Store Mode Bypass
                        echo 1 > /sys/class/power_supply/battery/store_mode 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/batt_slate_mode 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/wc_control 2>/dev/null

                        # 5. Google Pixel (Tensor) Stop Level Latch
                        echo "${'$'}cur_cap" > /sys/class/power_supply/battery/charge_stop_level 2>/dev/null
                        echo "${'$'}cur_cap" > /sys/devices/platform/google,battery/charge_stop_level 2>/dev/null
                        echo "${'$'}cur_cap" > /sys/devices/platform/google,charger/charge_stop_level 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/bd_trickle_dry_run 2>/dev/null

                        # Universal Hardware Bypass Rails: keep Vsys input alive at 1.5A
                        echo 1500000 > /sys/class/power_supply/battery/input_current_limit 2>/dev/null
                        echo 1500000 > /sys/class/power_supply/usb/current_max 2>/dev/null
                        echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/charging_enabled 2>/dev/null
                        echo 0 > /sys/class/power_supply/battery/constant_charge_current 2>/dev/null
                        echo 0 > /sys/class/power_supply/battery/constant_charge_current_max 2>/dev/null
                        echo 0 > /sys/class/power_supply/battery/current_max 2>/dev/null
                    else
                        # Single-Path PMIC Anti-Flapping Float Mode (Redmi, Xiaomi, Poco, generic MTK/QCOM)
                        # NEVER cut charging_enabled to 0 or enable direct_charging on single-path devices!
                        echo 100000 > /sys/class/power_supply/battery/constant_charge_current 2>/dev/null
                        echo 100000 > /sys/class/power_supply/battery/constant_charge_current_max 2>/dev/null
                        echo 100000 > /sys/class/power_supply/battery/current_max 2>/dev/null
                        echo 1500000 > /sys/class/power_supply/battery/input_current_limit 2>/dev/null
                        echo 1500000 > /sys/class/power_supply/usb/current_max 2>/dev/null
                        echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null
                        echo 1 > /sys/class/power_supply/battery/charging_enabled 2>/dev/null
                        echo 0 > /sys/class/qcom-battery/direct_charging 2>/dev/null
                    fi
                    dumpsys battery reset 2>/dev/null
                else
                    # Below target: unlock fast charging to reach target percent quickly
                    echo 0 > /sys/devices/platform/charger/bypass_charger 2>/dev/null
                    echo 0 > /sys/devices/platform/charger/enable_sc 2>/dev/null
                    echo 1 > /sys/devices/platform/charger/sw_jeita 2>/dev/null
                    echo 0 > /sys/devices/platform/charger/BatteryNotify 2>/dev/null
                    echo 0 > /sys/devices/platform/charger/BN_TestMode 2>/dev/null
                    echo 1 > /sys/devices/platform/charger/pe20 2>/dev/null
                    echo 1 > /sys/devices/platform/charger/pe40 2>/dev/null
                    echo 68 > /sys/devices/platform/charger/pdc_max_watt 2>/dev/null
                    for _n in /sys/devices/platform/charger/input_current \
                              /sys/devices/platform/charger/chg1_current \
                              /sys/devices/platform/charger/chg2_current; do
                        [ -e "${'$'}_n" ] && echo 6000000 > "${'$'}_n" 2>/dev/null
                    done
                    echo 6000 > /sys/devices/platform/charger/sc_ibat_limit 2>/dev/null
                    echo 0 > /sys/class/qcom-battery/direct_charging 2>/dev/null
                    echo 0 > /sys/class/qcom-battery/restricted_charging 2>/dev/null
                    echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null
                    echo 1 > /sys/class/power_supply/battery/charging_enabled 2>/dev/null
                    dumpsys battery reset 2>/dev/null
                fi
                echo ok
                """.trimIndent()
            } else if (extremeCharging) {
                ExtremeChargingScript.buildUniversalExtremeChargingScript(
                    targetMa = limitMa,
                    highTargetPercent = highTargetPercent,
                    lockoutBypass = lockoutBypass,
                    isUnconstrainedMaxHw = isUnconstrainedMaxHw,
                    isLaptopPort = isLaptopPort
                )
            } else {
                StandardChargingScript.buildOemStandardChargingScript()
            }
            Shell.cmd(script).exec().isSuccess
        } catch (e: Exception) {
            Log.e(TAG, "applyChargingMode error: ${e.message}")
            false
        }
    }

    /**
     * Request the fastest OEM-negotiated charging mode while retaining device thermal policy.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun applyMasterFastCharging(
        enabled: Boolean,
        targetMa: Int = 6000,
        isUnconstrainedMaxHw: Boolean = false,
        lockoutBypass: Boolean = true,
        highTargetPercent: Int = 100,
        isLaptopPort: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        // Fast charging must never persist a request to bypass OEM thermal protection.
        val lockVal = false
        if (repository.isModuleInstalled()) {
            val modeLimitMa = if (enabled) targetMa else 2000
            val allowUnconstrained = isUnconstrainedMaxHw && enabled
            val batchCmd = "if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' state set charging.extreme_charging_enabled=$enabled charging.thermal_lockout_bypass_enabled=$lockVal charging.limit_current_ma=$modeLimitMa charging.is_unconstrained_max_hw=$allowUnconstrained; fi"
            val r = Shell.cmd(batchCmd).exec()
            if (!r.isSuccess) {
                repository.writeStateKey("charging.extreme_charging_enabled", enabled.toString(), "bool")
                repository.writeStateKey("charging.thermal_lockout_bypass_enabled", lockVal.toString(), "bool")
                repository.writeStateKey("charging.limit_current_ma", modeLimitMa.toString(), "val")
                repository.writeStateKey("charging.is_unconstrained_max_hw", allowUnconstrained.toString(), "bool")
            }
        } else {
            repository.writeStateKey("charging.extreme_charging_enabled", enabled.toString(), "bool")
            repository.writeStateKey("charging.thermal_lockout_bypass_enabled", lockVal.toString(), "bool")
            repository.writeStateKey("charging.limit_current_ma", (if (enabled) targetMa else 2000).toString(), "val")
            repository.writeStateKey("charging.is_unconstrained_max_hw", (isUnconstrainedMaxHw && enabled).toString(), "bool")
        }
        applyChargingMode(
            bypass = false,
            extremeCharging = enabled,
            limitMa = if (enabled) targetMa else 2000,
            highTargetPercent = highTargetPercent,
            lockoutBypass = false,
            isUnconstrainedMaxHw = isUnconstrainedMaxHw && enabled,
            isLaptopPort = isLaptopPort
        )
    }

    suspend fun forceMaxSuperCharge(): Boolean = withContext(Dispatchers.IO) {
        applyMasterFastCharging(
            enabled = true,
            targetMa = 6000,
            isUnconstrainedMaxHw = true,
            lockoutBypass = true,
            highTargetPercent = 100
        )
    }

    /**
     * Periodic watchdog re-assertion to prevent kernel dv2_algo_task or userspace thermalloadalgod
     * from clamping high-power super charging back to 1.5A/2.0A.
     */
    suspend fun reapplyExtremeChargingLock(): Boolean = withContext(Dispatchers.IO) {
        try {
            val chg = repository.readState().charging
            if (chg.chargingMode != "hyper" && !chg.extremeChargingEnabled) {
                return@withContext false
            }
            val fastRes = Shell.cmd("if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging tick && echo ok; fi").exec()
            if (fastRes.isSuccess && fastRes.out.any { it.trim() == "ok" }) {
                return@withContext true
            }
            val isPlugged = Shell.cmd("uon=\$(cat /sys/class/power_supply/usb/online /sys/class/power_supply/ac/online /sys/class/power_supply/charger/online 2>/dev/null | grep -m1 1); [ -n \"\$uon\" ] && echo 1 || echo 0").exec().out.firstOrNull()?.trim() == "1"
            if (!isPlugged) {
                handlePowerDisconnected()
                return@withContext false
            }
            val script = ExtremeChargingScript.buildUniversalExtremeChargingScript()
            Shell.cmd(script).exec()
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Reverts fast charging locks, unfreezes thermal daemons, and restores thermal baseline upon charger disconnect.
     */
    suspend fun handlePowerDisconnected(): Boolean = withContext(Dispatchers.IO) {
        try {
            Log.i(TAG, "Handling charger disconnection: reverting fast charging locks and restoring thermal baseline...")
            val lynxdPath = LynxRepository.getLynxdPath()
            if (LynxRepository.isLynxdAvailable()) {
                Shell.cmd("'$lynxdPath' charging disconnect").exec()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "handlePowerDisconnected error: ${e.message}")
            false
        }
    }

    /**
     * Enforces one of the 4 Universal Charging Modes:
     * - "cool": safe regulated ~2000mA with thermal protections intact
     * - "standard": OEM stock default algorithms
     * - "hyper": dynamic hardware ceiling uncap (up to 120W+, dual-pump, third-party PD uncap)
     * - "custom": specific user-defined mA limit
     */
    suspend fun setChargingMode(
        mode: String,
        customMa: Int = 2000
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val normalizedMode = when (mode.lowercase()) {
                "cool" -> "cool"
                "hyper" -> "hyper"
                "custom" -> "custom"
                else -> "standard"
            }
            val isExtreme = normalizedMode == "hyper"
            val targetMa = when (normalizedMode) {
                "cool" -> 1000
                "custom" -> customMa.coerceIn(500, 25000)
                "hyper" -> 12000
                else -> 2000
            }

            val nativeCmd = "if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging mode $normalizedMode $targetMa && echo ok; fi"
            val fastRes = Shell.cmd(nativeCmd).exec()
            if (fastRes.isSuccess && fastRes.out.any { it.trim() == "ok" }) {
                return@withContext true
            }

            Shell.cmd(
                "rm -f /dev/lynx_bypass_active /dev/lynx_charging_state /dev/lynx_standard_charging; " +
                "if [ -e /proc/lynx/bypass_charging ]; then " +
                "chmod 644 /proc/lynx/bypass_charging /proc/lynx/full_bypass /proc/lynx/hyper_charge 2>/dev/null; " +
                "[ \"$(cat /proc/lynx/bypass_charging 2>/dev/null)\" != '0' ] && echo 0 > /proc/lynx/bypass_charging 2>/dev/null; " +
                "[ \"$(cat /proc/lynx/full_bypass 2>/dev/null)\" != '1' ] && echo 1 > /proc/lynx/full_bypass 2>/dev/null; " +
                (if (normalizedMode == "hyper") "echo 1 > /proc/lynx/hyper_charge 2>/dev/null; " else "") +
                "else " +
                "[ \"$(cat /proc/mtk_battery_cmd/current_cmd 2>/dev/null)\" != '1 0' ] && echo '1 0' > /proc/mtk_battery_cmd/current_cmd 2>/dev/null; " +
                "[ \"$(cat /proc/mtk_battery_cmd/en_power_path 2>/dev/null)\" != '1' ] && echo 1 > /proc/mtk_battery_cmd/en_power_path 2>/dev/null; " +
                "chmod 644 /sys/devices/platform/odm/odm:tran_battery/Charging_CallState /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null; " +
                "echo 0 > /sys/devices/platform/odm/odm:tran_battery/Charging_CallState 2>/dev/null; " +
                "echo 0 > /sys/devices/platform/tran_battery/Charging_CallState 2>/dev/null; " +
                "echo 0 > /sys/class/qcom-battery/restricted_charging 2>/dev/null; " +
                "echo 3500 > /sys/class/qcom-battery/restrict_cur 2>/dev/null; " +
                "echo 1 > /sys/class/power_supply/battery/charging_enabled 2>/dev/null; " +
                "echo 0 > /sys/class/power_supply/battery/input_suspend 2>/dev/null; " +
                "fi"
            ).exec()

            // Fallback: batch write config state keys when native daemon is not reachable
            if (repository.isModuleInstalled()) {
                val customPair = if (normalizedMode == "custom") " charging.custom_limit_current_ma=$targetMa" else ""
                val batchStateCmd = "if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' state set charging.charging_mode=$normalizedMode charging.extreme_charging_enabled=$isExtreme charging.limit_current_ma=$targetMa$customPair charging.is_unconstrained_max_hw=${normalizedMode == "hyper"} charging.bypass_enabled=false; fi"
                val res = Shell.cmd(batchStateCmd).exec()
                if (!res.isSuccess) {
                    repository.writeStateKey("charging.charging_mode", normalizedMode, "str")
                    repository.writeStateKey("charging.extreme_charging_enabled", isExtreme.toString(), "bool")
                    repository.writeStateKey("charging.limit_current_ma", targetMa.toString(), "val")
                    if (normalizedMode == "custom") repository.writeStateKey("charging.custom_limit_current_ma", targetMa.toString(), "val")
                    repository.writeStateKey("charging.is_unconstrained_max_hw", (normalizedMode == "hyper").toString(), "bool")
                    repository.writeStateKey("charging.bypass_enabled", "false", "bool")
                }
            } else {
                repository.writeStateKey("charging.charging_mode", normalizedMode, "str")
                repository.writeStateKey("charging.extreme_charging_enabled", isExtreme.toString(), "bool")
                repository.writeStateKey("charging.limit_current_ma", targetMa.toString(), "val")
                if (normalizedMode == "custom") repository.writeStateKey("charging.custom_limit_current_ma", targetMa.toString(), "val")
                repository.writeStateKey("charging.is_unconstrained_max_hw", (normalizedMode == "hyper").toString(), "bool")
                repository.writeStateKey("charging.bypass_enabled", "false", "bool")
            }

            // Fallback shell execution if lynxd daemon is not reachable
            val script = when (normalizedMode) {
                "cool" -> StandardChargingScript.buildCoolChargingScript(targetMa)
                "standard" -> StandardChargingScript.buildOemStandardChargingScript()
                "hyper" -> ExtremeChargingScript.buildUniversalExtremeChargingScript(targetMa = 12000, isUnconstrainedMaxHw = true)
                "custom" -> StandardChargingScript.buildCustomChargingScript(targetMa)
                else -> StandardChargingScript.buildOemStandardChargingScript()
            }
            Shell.cmd(script).exec().isSuccess
        } catch (e: Exception) {
            Log.e(TAG, "setChargingMode error: ${e.message}")
            false
        }
    }

    /**
     * Re-apply saved charging configuration from state (used by boot receiver & power connected receiver).
     */
    suspend fun applySavedChargingConfig(): Boolean = withContext(Dispatchers.IO) {
        try {
            val chg = repository.readState().charging
            if (chg.bypassEnabled) {
                applyChargingMode(
                    bypass = true,
                    extremeCharging = false,
                    limitMa = chg.limitCurrentMa,
                    highTargetPercent = chg.highCurrentTargetPercent,
                    lockoutBypass = chg.thermalLockoutBypassEnabled,
                    tempGuard = chg.emergencyTempGuardEnabled,
                    maxBatteryPercent = chg.maxBatteryPercent,
                    isUnconstrainedMaxHw = chg.isUnconstrainedMaxHw
                )
            } else if (chg.chargingMode.equals("custom", ignoreCase = true)) {
                setChargingMode("custom", chg.customLimitCurrentMa)
            } else if (chg.chargingMode.isNotBlank()) {
                setChargingMode(chg.chargingMode, chg.limitCurrentMa)
            } else {
                setChargingMode(if (chg.extremeChargingEnabled) "hyper" else "standard", chg.limitCurrentMa)
            }
        } catch (e: Exception) {
            Log.e(TAG, "applySavedChargingConfig error: ${e.message}")
            false
        }
    }

    suspend fun setExtremeCharging(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            repository.writeStateKey("charging.extreme_charging_enabled", enabled.toString(), "bool")
            val chg = repository.readState().charging
            applyChargingMode(
                bypass = chg.bypassEnabled,
                extremeCharging = enabled,
                limitMa = chg.limitCurrentMa,
                highTargetPercent = chg.highCurrentTargetPercent,
                lockoutBypass = chg.thermalLockoutBypassEnabled,
                tempGuard = chg.emergencyTempGuardEnabled,
                maxBatteryPercent = chg.maxBatteryPercent
            )
        } catch (e: Exception) {
            false
        }
    }

    suspend fun setHighCurrentTarget(percent: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            repository.writeStateKey("charging.high_current_target_percent", percent.toString(), "val")
            // Native lynxd owns sc_tuisoc; only write directly when the daemon is unavailable.
            if (LynxRepository.isLynxdAvailable()) {
                Shell.cmd("if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging apply 2>/dev/null; fi").exec()
            } else {
                Shell.cmd("echo $percent > /sys/devices/platform/charger/sc_tuisoc 2>/dev/null").exec()
            }
            true
        } catch (e: Exception) { false }
    }

    suspend fun setEmergencyTempGuard(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            repository.writeStateKey("charging.emergency_temp_guard_enabled", enabled.toString(), "bool")
            true
        } catch (e: Exception) { false }
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun setThermalLockoutBypass(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            repository.writeStateKey("charging.thermal_lockout_bypass_enabled", "false", "bool")
            Shell.cmd("if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging apply 2>/dev/null; fi").exec()
            true
        } catch (e: Exception) { false }
    }

    suspend fun setSmartTapering(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            repository.writeStateKey("charging.smart_tapering_enabled", enabled.toString(), "bool")
            Shell.cmd("if [ -x '$LYNXD_PATH' ]; then '$LYNXD_PATH' charging apply 2>/dev/null; fi").exec()
            true
        } catch (e: Exception) { false }
    }
}
