package com.noir.lynx.hardware

import androidx.compose.runtime.Immutable
import com.noir.lynx.data.LynxRepository
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class ChargingCapabilities(
    val hardwarePlatform: String = "Generic Linux",
    val hasDedicatedHwBypass: Boolean = false,
    val writableBypassCount: Int = 0,
    val hasSinglePathSuspend: Boolean = false,
    val hasCurrentControlNodes: Boolean = false,
    val writableCurrentCount: Int = 0,
    val hasFastChargeBoostNodes: Boolean = false,
    val hasDualPumpChip: Boolean = false,
    val hasAutoCutNodes: Boolean = false,
    val isLynxdDaemonActive: Boolean = false,
    val totalScannedNodes: Int = 0,
    val writableControlCount: Int = 0,
) {
    val isReadOnlyKernel: Boolean
        get() = writableControlCount == 0 && !hasDedicatedHwBypass && !hasSinglePathSuspend

    val architectureLabel: String
        get() = when {
            hasDedicatedHwBypass -> "Dual-Path Bypass"
            hasDualPumpChip -> "Direct Pump"
            writableControlCount > 0 -> "Single-Path PMIC"
            isLynxdDaemonActive -> "Guard lynxd"
            else -> "Kernel Read-Only"
        }

    val modeSupportSummary: String
        get() = when {
            writableCurrentCount > 0 -> "Kendali arus PMIC aktif ($writableCurrentCount RW)"
            isLynxdDaemonActive && totalScannedNodes > 0 -> "Dikelola via daemon lynxd (kernel terbatas)"
            isLynxdDaemonActive -> "Profil diatur oleh daemon lynxd"
            else -> "Kernel read-only (hanya pemantauan)"
        }

    val bypassSupportSummary: String
        get() = when {
            hasDedicatedHwBypass -> "Bypass hardware tersedia ($writableBypassCount node)"
            hasSinglePathSuspend -> "Single-Path PMIC • Histeresis Auto-Cut via suspend/enabled"
            isLynxdDaemonActive -> "Proteksi dikawal daemon lynxd"
            else -> "Node kontrol bypass kernel tidak ditemukan / RO"
        }
}

/**
 * ChargingCapabilityDetector — Non-destructive kernel discovery for charging subsystems.
 * Distinguishes Dual-Path hardware bypass, Single-Path PMIC suspend rails, Direct Charge Pumps,
 * and read-only sandboxes (such as emulators) without blocking interactive controls.
 */
object ChargingCapabilityDetector {

    @Volatile
    private var cachedCaps: ChargingCapabilities? = null

    suspend fun detect(forceRefresh: Boolean = false): ChargingCapabilities = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedCaps != null) {
            return@withContext cachedCaps!!
        }
        try {
            val lynxdAvailable = LynxRepository.isLynxdAvailable()
            val script = """
                total=0
                writable=0
                hw_bypass=0
                w_bypass=0
                single_suspend=0
                cur_ctrl=0
                w_cur=0
                fc_boost=0
                dual_pump=0
                autocut=0

                for n in /proc/lynx/bypass_charging /proc/mtk_battery_cmd/current_cmd /sys/devices/platform/charger/bypass_charger /sys/class/power_supply/battery/device/smart_charging /sys/class/power_supply/battery/charging_limit_mode /sys/class/power_supply/battery/smart_charging_activation /sys/class/power_supply/battery/store_mode /sys/class/power_supply/battery/batt_slate_mode /sys/class/power_supply/battery/charge_stop_level /sys/devices/platform/google,battery/charge_stop_level /sys/devices/platform/google,charger/charge_stop_level /sys/class/power_supply/battery/bd_trickle_dry_run; do
                    if [ -e "${'$'}n" ]; then
                        total=${'$'}((total + 1))
                        hw_bypass=1
                        autocut=1
                        if [ -w "${'$'}n" ]; then
                            w_bypass=${'$'}((w_bypass + 1))
                            writable=${'$'}((writable + 1))
                        fi
                    fi
                done

                for n in /sys/class/power_supply/battery/input_suspend /sys/class/power_supply/battery/charging_enabled /sys/class/power_supply/battery/battery_charging_enabled /sys/class/power_supply/battery/charge_control_limit /sys/class/power_supply/battery/charge_control_limit_max /proc/lynx/full_bypass; do
                    if [ -e "${'$'}n" ]; then
                        total=${'$'}((total + 1))
                        autocut=1
                        case "${'$'}n" in
                            *input_suspend|*charging_enabled|*battery_charging_enabled) single_suspend=1 ;;
                        esac
                        if [ -w "${'$'}n" ]; then
                            w_bypass=${'$'}((w_bypass + 1))
                            writable=${'$'}((writable + 1))
                        fi
                    fi
                done

                for n in /sys/class/power_supply/battery/constant_charge_current_max /sys/class/power_supply/battery/constant_charge_current /sys/class/power_supply/battery/current_max /sys/class/power_supply/battery/input_current_limit /sys/class/power_supply/main/constant_charge_current_max /sys/class/power_supply/usb/current_max /sys/class/qcom-battery/restrict_cur /sys/devices/platform/charger/input_current /sys/devices/platform/charger/chg1_current /sys/devices/platform/charger/sc_ibat_limit; do
                    if [ -e "${'$'}n" ]; then
                        total=${'$'}((total + 1))
                        cur_ctrl=1
                        if [ -w "${'$'}n" ]; then
                            w_cur=${'$'}((w_cur + 1))
                            writable=${'$'}((writable + 1))
                        fi
                    fi
                done

                for n in /sys/class/power_supply/battery/fastcharge_mode /sys/class/power_supply/battery/fast_charge /sys/class/power_supply/battery/boost_current /sys/devices/platform/charger/pe20 /sys/devices/platform/charger/pe40 /sys/devices/platform/charger/pdc_max_watt /sys/class/power_supply/battery/vooc_charging /sys/class/qcom-battery/direct_charging /sys/class/power_supply/battery/afc_result; do
                    if [ -e "${'$'}n" ]; then
                        total=${'$'}((total + 1))
                        fc_boost=1
                        if [ -w "${'$'}n" ]; then writable=${'$'}((writable + 1)); fi
                    fi
                done

                for d in /sys/bus/i2c/drivers/rt9759 /sys/bus/i2c/drivers/smb1390 /sys/bus/i2c/drivers/smb1396 /sys/bus/i2c/drivers/ln8000 /sys/bus/i2c/drivers/sc8551 /sys/bus/i2c/drivers/bq25970 /sys/bus/i2c/drivers/bq25980 /sys/class/power_supply/charge_pump; do
                    [ -e "${'$'}d" ] && dual_pump=1
                done

                echo "${'$'}hw_bypass|${'$'}w_bypass|${'$'}single_suspend|${'$'}cur_ctrl|${'$'}w_cur|${'$'}fc_boost|${'$'}dual_pump|${'$'}autocut|${'$'}total|${'$'}writable"
            """.trimIndent()
            val out = Shell.cmd(script).exec().out.firstOrNull { it.contains("|") }?.trim() ?: ""
            val p = out.split("|")
            val caps = ChargingCapabilities(
                hasDedicatedHwBypass = p.getOrNull(0) == "1",
                writableBypassCount = p.getOrNull(1)?.toIntOrNull() ?: 0,
                hasSinglePathSuspend = p.getOrNull(2) == "1",
                hasCurrentControlNodes = p.getOrNull(3) == "1",
                writableCurrentCount = p.getOrNull(4)?.toIntOrNull() ?: 0,
                hasFastChargeBoostNodes = p.getOrNull(5) == "1",
                hasDualPumpChip = p.getOrNull(6) == "1",
                hasAutoCutNodes = p.getOrNull(7) == "1" || lynxdAvailable,
                isLynxdDaemonActive = lynxdAvailable,
                totalScannedNodes = p.getOrNull(8)?.toIntOrNull() ?: 0,
                writableControlCount = p.getOrNull(9)?.toIntOrNull() ?: 0,
            )
            cachedCaps = caps
            caps
        } catch (_: Exception) {
            ChargingCapabilities(isLynxdDaemonActive = LynxRepository.isLynxdAvailable())
        }
    }
}
