package com.noir.lynx.feature.hud.addins

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.noir.lynx.feature.hud.data.*
import com.topjohnwu.superuser.Shell
import java.io.File

/**
 * Universal Hardware & Kernel Driver Session for Lynx Engine Add-ins.
 * Supports multi-vendor architectures: Qualcomm Snapdragon, MediaTek (Helio/Dimensity),
 * Samsung Exynos, Google Tensor, Xiaomi, ASUS ROG, Sony Xperia, and Generic Linux.
 */
open class HudDriverSession(protected val context: Context, protected val name: String, protected val candidates: List<String>) {
    protected val journal = context.getSharedPreferences("hud_driver_$name", Context.MODE_PRIVATE)
    protected fun read(path: String): String? = Shell.cmd("[ -r '$path' ] && [ -w '$path' ] && cat '$path'").exec().let {
        if (it.isSuccess) it.out.joinToString("").trim().takeIf { value -> value == "0" || value == "1" } else null
    }
    protected fun path(): String? = candidates.firstOrNull { read(it) != null }
    protected fun root() = runCatching { Shell.getShell().isRoot }.getOrDefault(false)
    @Synchronized protected fun status(): Pair<String, Boolean>? = path()?.let { it to (read(it) == "1") }
    @Synchronized open fun set(enabled: Boolean): Boolean {
        if (!root()) return false
        val path = path() ?: return false
        val before = read(path) ?: return false
        val ownedBefore = journal.contains("path") && path == journal.getString("path", null) && before == journal.getString("after", null)
        if (!ownedBefore &&
            !journal.edit().putString("path", path).putString("before", before).commit()) return false
        val target = if (enabled) "1" else "0"
        if (!journal.edit().putString("after", target).commit()) return false
        val result = Shell.cmd("[ -w '$path' ] && printf '%s\\n' '$target' > '$path'").exec()
        if (result.isSuccess && read(path) == target) return true
        if (read(path) == before) {
            if (ownedBefore) journal.edit().putString("after", before).commit() else journal.edit().clear().commit()
        } else restore()
        return false
    }
    @Synchronized open fun restore(): Boolean {
        val path = journal.getString("path", null) ?: return true
        val before = journal.getString("before", null) ?: return false
        if (path !in candidates || before !in listOf("0", "1")) return false
        val actual = read(path) ?: return false
        if (actual == journal.getString("after", null) && before != actual) {
            if (!Shell.cmd("[ -w '$path' ] && printf '%s\\n' '$before' > '$path'").exec().isSuccess || read(path) != before) return false
        }
        journal.edit().clear().commit()
        return true
    }
}

class HudTouchSession(context: Context) : HudDriverSession(context, "touch", listOf(
    "/proc/nvt_game_mode",
    "/sys/module/msm_performance/parameters/touchboost",
    "/proc/touchpanel/game_switch_enable",
    "/sys/class/touch/touch_dev/game_mode",
    "/sys/devices/virtual/touch/touch_dev/game_mode"
)) {
    @Synchronized
    fun probe(): HudTouchStatus {
        if (!root()) return HudTouchStatus(capability = HudCapability.NEEDS_ROOT)

        // 1. MediaTek Architecture Check (PerfMgr / Novatek / PPM)
        val isMtk = Shell.cmd("[ -f /proc/perfmgr/tchbst/user/usrtch ] || [ -f /proc/nvt_game_mode ] || [ -f /proc/ppm/policy_status ] && echo 1")
            .exec().out.any { it.trim() == "1" }
        if (isMtk) {
            val probeOut = Shell.cmd("""
                active=0
                nvt=0
                [ -f /data/adb/lynx/hud_touch_active ] && active=1
                if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
                    grep -q "eas_boost:[[:space:]]*100" /proc/perfmgr/tchbst/user/usrtch 2>/dev/null && \
                    grep -q "touch_opp:[[:space:]]*0" /proc/perfmgr/tchbst/user/usrtch 2>/dev/null && active=1
                fi
                if [ -e /proc/nvt_game_mode ]; then
                    nvt=1
                    cat /proc/nvt_game_mode 2>/dev/null | grep -q "game_mode=1" && active=1
                fi
                echo "ACT=${'$'}active"
                echo "NVT=${'$'}nvt"
            """.trimIndent()).exec().out
            val isBoosted = probeOut.any { it.trim() == "ACT=1" }
            val hasNvt = probeOut.any { it.trim() == "NVT=1" }
            return HudTouchStatus(
                capability = HudCapability.READY,
                enabled = isBoosted || journal.getBoolean("touch_boost_enabled", false),
                backendLabel = if (hasNvt) "Novatek NT36672C + MTK PerfMgr" else "MediaTek PerfMgr Touch Boost"
            )
        }

        // 2. Qualcomm Snapdragon CPU Boost / MSM Touchboost Check
        val isQcom = Shell.cmd("""
            [ -e /sys/module/cpu_boost/parameters/input_boost_ms ] || \
            [ -e /sys/module/cpu_boost/parameters/sched_boost_on_input ] || \
            [ -e /sys/module/cpu_boost/parameters/input_boost_freq ] || \
            [ -e /sys/devices/system/cpu/cpu_boost/input_boost_ms ] || \
            [ -e /sys/module/msm_performance/parameters/touchboost ] || \
            [ -e /sys/power/pbm/touchboost ] && echo 1
        """.trimIndent()).exec().out.any { it.trim() == "1" }
        if (isQcom) {
            val isBoosted = Shell.cmd("""
                active=0
                [ -f /data/adb/lynx/hud_touch_active ] && active=1
                cat /sys/module/cpu_boost/parameters/input_boost_ms 2>/dev/null | grep -qv '^0$' && active=1
                cat /sys/module/msm_performance/parameters/touchboost 2>/dev/null | grep -q '^1$' && active=1
                cat /sys/devices/system/cpu/cpu_boost/input_boost_ms 2>/dev/null | grep -qv '^0$' && active=1
                echo ${'$'}active
            """.trimIndent()).exec().out.any { it.trim() == "1" }
            return HudTouchStatus(
                capability = HudCapability.READY,
                enabled = isBoosted || journal.getBoolean("touch_boost_enabled", false),
                backendLabel = "Qualcomm CPU Input Boost"
            )
        }

        // 3. Digitizer / Touchscreen Game Mode Nodes (expand globs unquoted via shell loop)
        val digitizerNode = Shell.cmd("""
            for p in /proc/touchpanel/game_switch_enable \
                     /sys/devices/platform/goodix_ts.0/game_mode \
                     /sys/devices/platform/goodix_ts.*/game_mode \
                     /sys/devices/platform/tp_wake_switch/game_mode \
                     /sys/class/touch/touch_dev/game_mode \
                     /sys/class/touch/touch_dev/touch_game_mode \
                     /sys/devices/virtual/touch/touch_dev/game_mode \
                     /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                     /proc/touchscreen/game_mode; do
                if [ -e "${'$'}p" ]; then
                    printf '%s\n' "${'$'}p"
                    break
                fi
            done
        """.trimIndent()).exec().out.firstOrNull()?.trim()?.takeIf { it.startsWith("/") }
        if (digitizerNode != null) {
            val qNode = com.noir.lynx.core.shell.ShellEscape.quote(digitizerNode)
            val isBoosted = Shell.cmd("""
                active=0
                [ -f /data/adb/lynx/hud_touch_active ] && active=1
                cat $qNode 2>/dev/null | grep -q '^[1-9]' && active=1
                echo ${'$'}active
            """.trimIndent()).exec().out.any { it.trim() == "1" }
            return HudTouchStatus(
                capability = HudCapability.READY,
                enabled = isBoosted || journal.getBoolean("touch_boost_enabled", false),
                backendLabel = "Digitizer Game Mode"
            )
        }

        // 4. Universal Schedutil / Android Framework Touch Boost
        val hasCpuGov = Shell.cmd("[ -d /sys/devices/system/cpu/cpufreq/policy0 ] && echo 1").exec().out.any { it.trim() == "1" }
        if (hasCpuGov) {
            val isBoosted = Shell.cmd("[ -f /data/adb/lynx/hud_touch_active ] && echo 1").exec().out.any { it.trim() == "1" }
            return HudTouchStatus(
                capability = HudCapability.READY,
                enabled = isBoosted || journal.getBoolean("touch_boost_enabled", false),
                backendLabel = "Universal Adaptive Touch Boost"
            )
        }

        return HudTouchStatus(capability = HudCapability.UNSUPPORTED)
    }

    fun hasActiveSession(): Boolean {
        if (journal.getBoolean("touch_boost_enabled", false) || journal.contains("path")) return true
        if (journal.getBoolean("session_show_touches_dirty", false) || journal.getBoolean("session_nvt_gain_dirty", false)) return true
        return root() && Shell.cmd(
            "[ -f /data/adb/lynx/hud_touch_active ] || [ -f /dev/lynx_hud_orig_show_touches ] || [ -f /dev/lynx_hud_orig_nvt_gain ] || [ -f /dev/lynx_hud_orig_usrtch ]"
        ).exec().isSuccess
    }

    fun recordSessionShowTouches(enabled: Boolean): Boolean {
        if (!root()) return false
        journal.edit().putBoolean("session_show_touches_dirty", true).commit()
        val target = if (enabled) "1" else "0"
        return Shell.cmd(
            "if [ ! -f /dev/lynx_hud_orig_show_touches ]; then settings get system show_touches 2>/dev/null > /dev/lynx_hud_orig_show_touches; chmod 600 /dev/lynx_hud_orig_show_touches 2>/dev/null; fi; " +
                "settings put system show_touches $target 2>/dev/null"
        ).exec().isSuccess
    }

    fun recordSessionNvtGain(level: Int): Boolean {
        if (!root()) return false
        val clamped = level.coerceIn(0, 12)
        journal.edit().putBoolean("session_nvt_gain_dirty", true).commit()
        return Shell.cmd(
            "if [ -e /proc/nvt_micro_gain ]; then " +
                "[ ! -f /dev/lynx_hud_orig_nvt_gain ] && cat /proc/nvt_micro_gain 2>/dev/null > /dev/lynx_hud_orig_nvt_gain && chmod 600 /dev/lynx_hud_orig_nvt_gain 2>/dev/null; " +
                "echo '$clamped' > /proc/nvt_micro_gain 2>/dev/null; fi"
        ).exec().isSuccess
    }

    @Synchronized
    override fun set(enabled: Boolean): Boolean {
        if (!root()) return false
        journal.edit().putBoolean("touch_boost_enabled", enabled).commit()
        val valStr = if (enabled) "1" else "0"
        val qcomMs = if (enabled) "60" else "0"
        val ztActive = com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.ACTIVE_FLAG
        val usrtchCmd = if (enabled) {
            com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.buildUsrtchEnableSnippet()
        } else {
            """
            if [ ! -f "$ztActive" ]; then
                ${com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.buildUsrtchRestoreSnippet()}
            fi
            """.trimIndent()
        }
        val ppmCmd = if (enabled) {
            com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.buildDynamicPpmSysBoostSnippet(null)
        } else ""
        val nvtCmd = if (enabled) {
            """
            if [ -e /proc/nvt_game_mode ] && [ -w /proc/nvt_game_mode ]; then
                [ ! -f /dev/lynx_hud_orig_nvt_gm ] && cat /proc/nvt_game_mode 2>/dev/null | sed -n 's/.*game_mode=\([0-9]*\).*/\1/p' > /dev/lynx_hud_orig_nvt_gm && chmod 600 /dev/lynx_hud_orig_nvt_gm 2>/dev/null
                echo 1 > /proc/nvt_game_mode 2>/dev/null
            fi
            """.trimIndent()
        } else {
            """
            if [ -f /dev/lynx_hud_orig_nvt_gm ]; then
                if [ ! -f /dev/lynx_active_game ] && [ ! -f "$ztActive" ] && [ -w /proc/nvt_game_mode ]; then
                    ngm=${'$'}(tr -dc '0-9' < /dev/lynx_hud_orig_nvt_gm 2>/dev/null)
                    echo "${'$'}{ngm:-0}" > /proc/nvt_game_mode 2>/dev/null
                fi
                rm -f /dev/lynx_hud_orig_nvt_gm 2>/dev/null
            fi
            """.trimIndent()
        }
        val script = """
            # 1. MediaTek PerfMgr, KTCH & Dynamic PPM
            $usrtchCmd
            if [ -e /proc/perfmgr/tchbst/kernel/tb_enable ] && [ -w /proc/perfmgr/tchbst/kernel/tb_enable ]; then
                if [ "$valStr" = "1" ]; then
                    [ ! -f /dev/lynx_hud_orig_tb_en ] && cat /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null | tr -dc '0-9' > /dev/lynx_hud_orig_tb_en && chmod 600 /dev/lynx_hud_orig_tb_en 2>/dev/null
                    echo 1 > /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null
                elif [ -f /dev/lynx_hud_orig_tb_en ] && [ ! -f "$ztActive" ]; then
                    otb=${'$'}(tr -dc '0-9' < /dev/lynx_hud_orig_tb_en 2>/dev/null)
                    echo "${'$'}{otb:-1}" > /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null
                    rm -f /dev/lynx_hud_orig_tb_en 2>/dev/null
                fi
            fi
            $ppmCmd

            # 2. Qualcomm Snapdragon CPU Boost & MSM Touchboost
            [ -f /sys/module/cpu_boost/parameters/input_boost_ms ] && echo "$qcomMs" > /sys/module/cpu_boost/parameters/input_boost_ms 2>/dev/null
            [ -f /sys/module/cpu_boost/parameters/sched_boost_on_input ] && echo "$valStr" > /sys/module/cpu_boost/parameters/sched_boost_on_input 2>/dev/null
            [ -f /sys/module/msm_performance/parameters/touchboost ] && echo "$valStr" > /sys/module/msm_performance/parameters/touchboost 2>/dev/null
            [ -f /sys/power/pbm/touchboost ] && echo "$valStr" > /sys/power/pbm/touchboost 2>/dev/null
            [ -f /sys/devices/system/cpu/cpu_boost/input_boost_ms ] && echo "$qcomMs" > /sys/devices/system/cpu/cpu_boost/input_boost_ms 2>/dev/null

            # 3. Novatek /proc/nvt_game_mode + Multi-OEM Digitizer Game Mode
            $nvtCmd
            if [ "$valStr" = "1" ] || [ ! -f "$ztActive" ]; then
                for d in /proc/touchpanel/game_switch_enable \
                         /proc/driver/touchpanel/game_switch_enable \
                         /sys/devices/platform/*novatek*/game_mode \
                         /sys/devices/platform/*goodix*/game_mode \
                         /sys/devices/platform/*focaltech*/game_mode \
                         /sys/devices/platform/tp_wake_switch/game_mode \
                         /sys/class/touch/touch_dev/game_mode \
                         /sys/class/touch/touch_dev/touch_game_mode \
                         /sys/devices/virtual/touch/touch_dev/game_mode \
                         /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                         /proc/touchscreen/game_mode; do
                    [ -e "${'$'}d" ] && echo "$valStr" > "${'$'}d" 2>/dev/null
                done
                if [ "$valStr" = "1" ]; then
                    if [ ! -f /dev/lynx_hud_orig_fling ]; then
                        fb_c=${'$'}(getprop vendor.perf.gestureFlingBoost.enable 2>/dev/null | tr -d '[:space:]')
                        fb_l=${'$'}(getprop vendor.perf.gestureflingboost.enable 2>/dev/null | tr -d '[:space:]')
                        printf '%s|%s\n' "${'$'}{fb_c:-__UNSET__}" "${'$'}{fb_l:-__UNSET__}" > /dev/lynx_hud_orig_fling
                        chmod 600 /dev/lynx_hud_orig_fling 2>/dev/null
                    fi
                    setprop vendor.perf.gestureFlingBoost.enable 1 2>/dev/null
                    setprop vendor.perf.gestureflingboost.enable 1 2>/dev/null
                elif [ -f /dev/lynx_hud_orig_fling ]; then
                    fb_line=${'$'}(head -n 1 /dev/lynx_hud_orig_fling 2>/dev/null | tr -d '\r\n')
                    fb_c=${'$'}{fb_line%%|*}
                    fb_l=${'$'}{fb_line#*|}
                    [ "${'$'}fb_c" = "__UNSET__" ] && fb_c=""
                    setprop vendor.perf.gestureFlingBoost.enable "${'$'}fb_c" 2>/dev/null
                    if [ "${'$'}fb_l" != "${'$'}fb_line" ]; then
                        [ "${'$'}fb_l" = "__UNSET__" ] && fb_l=""
                        setprop vendor.perf.gestureflingboost.enable "${'$'}fb_l" 2>/dev/null
                    fi
                    rm -f /dev/lynx_hud_orig_fling 2>/dev/null
                fi
            fi

            # 4. State Flag
            mkdir -p /data/adb/lynx 2>/dev/null
            if [ "$valStr" = "1" ]; then
                echo 1 > /data/adb/lynx/hud_touch_active
            else
                rm -f /data/adb/lynx/hud_touch_active 2>/dev/null
            fi
            echo ok
        """.trimIndent()
        val res = Shell.cmd(script).exec()
        return res.isSuccess && res.out.any { it.trim() == "ok" }
    }

    @Synchronized
    override fun restore(): Boolean {
        // Restore original journaled node value FIRST before clearing journal!
        super.restore()
        journal.edit().clear().commit()
        val ztActive = com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.ACTIVE_FLAG
        val script = """
            rm -f /data/adb/lynx/hud_touch_active 2>/dev/null
            if [ ! -f "$ztActive" ]; then
                ${com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine.buildUsrtchRestoreSnippet()}
            fi
            if [ -f /dev/lynx_hud_orig_tb_en ]; then
                if [ ! -f "$ztActive" ] && [ -w /proc/perfmgr/tchbst/kernel/tb_enable ]; then
                    otb=${'$'}(tr -dc '0-9' < /dev/lynx_hud_orig_tb_en 2>/dev/null)
                    echo "${'$'}{otb:-1}" > /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null
                fi
                rm -f /dev/lynx_hud_orig_tb_en 2>/dev/null
            fi
            if [ -f /dev/lynx_hud_orig_nvt_gm ]; then
                if [ ! -f /dev/lynx_active_game ] && [ ! -f "$ztActive" ] && [ -w /proc/nvt_game_mode ]; then
                    ngm=${'$'}(tr -dc '0-9' < /dev/lynx_hud_orig_nvt_gm 2>/dev/null)
                    echo "${'$'}{ngm:-0}" > /proc/nvt_game_mode 2>/dev/null
                fi
                rm -f /dev/lynx_hud_orig_nvt_gm 2>/dev/null
            fi
            if [ -f /dev/lynx_hud_orig_show_touches ]; then
                st=${'$'}(tr -d '[:space:]' < /dev/lynx_hud_orig_show_touches 2>/dev/null)
                if [ "${'$'}st" = "0" ] || [ "${'$'}st" = "1" ]; then
                    settings put system show_touches "${'$'}st" 2>/dev/null
                else
                    settings delete system show_touches 2>/dev/null
                fi
                rm -f /dev/lynx_hud_orig_show_touches 2>/dev/null
            fi
            if [ -f /dev/lynx_hud_orig_nvt_gain ]; then
                ng=${'$'}(tr -dc '0-9' < /dev/lynx_hud_orig_nvt_gain 2>/dev/null)
                [ -n "${'$'}ng" ] && [ -e /proc/nvt_micro_gain ] && echo "${'$'}ng" > /proc/nvt_micro_gain 2>/dev/null
                rm -f /dev/lynx_hud_orig_nvt_gain 2>/dev/null
            fi
            if [ ! -f "$ztActive" ]; then
                [ -f /sys/module/cpu_boost/parameters/input_boost_ms ] && echo 0 > /sys/module/cpu_boost/parameters/input_boost_ms 2>/dev/null
                [ -f /sys/module/cpu_boost/parameters/sched_boost_on_input ] && echo 0 > /sys/module/cpu_boost/parameters/sched_boost_on_input 2>/dev/null
                [ -f /sys/module/msm_performance/parameters/touchboost ] && echo 0 > /sys/module/msm_performance/parameters/touchboost 2>/dev/null
                [ -f /sys/devices/system/cpu/cpu_boost/input_boost_ms ] && echo 0 > /sys/devices/system/cpu/cpu_boost/input_boost_ms 2>/dev/null
                for d in /proc/touchpanel/game_switch_enable \
                         /proc/driver/touchpanel/game_switch_enable \
                         /sys/devices/platform/*novatek*/game_mode \
                         /sys/devices/platform/*goodix*/game_mode \
                         /sys/devices/platform/*focaltech*/game_mode \
                         /sys/devices/platform/tp_wake_switch/game_mode \
                         /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                         /sys/devices/virtual/touch/touch_dev/game_mode \
                         /sys/class/touch/touch_dev/game_mode \
                         /sys/class/touch/touch_dev/touch_game_mode \
                         /proc/touchscreen/game_mode; do
                    [ -e "${'$'}d" ] && echo 0 > "${'$'}d" 2>/dev/null
                done
                if [ -f /dev/lynx_hud_orig_fling ]; then
                    fb_line=${'$'}(head -n 1 /dev/lynx_hud_orig_fling 2>/dev/null | tr -d '\r\n')
                    fb_c=${'$'}{fb_line%%|*}
                    fb_l=${'$'}{fb_line#*|}
                    [ "${'$'}fb_c" = "__UNSET__" ] && fb_c=""
                    setprop vendor.perf.gestureFlingBoost.enable "${'$'}fb_c" 2>/dev/null
                    if [ "${'$'}fb_l" != "${'$'}fb_line" ]; then
                        [ "${'$'}fb_l" = "__UNSET__" ] && fb_l=""
                        setprop vendor.perf.gestureflingboost.enable "${'$'}fb_l" 2>/dev/null
                    fi
                    rm -f /dev/lynx_hud_orig_fling 2>/dev/null
                fi
            fi
        """.trimIndent()
        Shell.cmd(script).exec()
        return true
    }
}

/**
 * Universal Bypass Charging Session.
 * Prioritizes native lynxd daemon topology crawling, then checks multi-vendor hardware bypass nodes.
 */
class HudBypassSession(context: Context) : HudDriverSession(context, "bypass", listOf(
    "/proc/lynx/bypass_charging",
    "/sys/devices/platform/charger/tran_charger_full",
    "/sys/devices/platform/charger/bypass_charger",
    "/sys/class/power_supply/battery/device/smart_charging",
    "/sys/class/power_supply/battery/charging_limit_mode",
    "/sys/class/power_supply/battery/smart_charging_activation",
    "/sys/class/power_supply/battery/battery_care",
    "/sys/class/power_supply/battery/store_mode",
    "/sys/class/power_supply/battery/batt_slate_mode",
    "/sys/class/power_supply/battery/charge_stop_level",
    "/sys/devices/platform/google,battery/charge_stop_level",
    "/sys/devices/platform/google,charger/charge_stop_level",
    "/sys/class/power_supply/battery/charge_control_limit_max",
    "/sys/class/power_supply/battery/charge_control_limit",
    "/sys/class/power_supply/battery/bypass_charging",
    "/sys/class/power_supply/battery/charge_bypass",
    "/sys/class/power_supply/battery/bd_trickle_dry_run",
    "/sys/class/power_supply/battery/charging_enabled",
    "/sys/class/power_supply/charger/charging_enabled",
    "/sys/devices/platform/charger/charging_enabled",
    "/sys/class/power_supply/battery/battery_charging_enabled",
    "/sys/class/power_supply/main/charging_enabled",
    "/sys/class/power_supply/battery/mmi_charging_enable",
    "/sys/class/power_supply/battery/input_suspend"
)) {
    fun getThreshold(): Int = journal.getInt("threshold_pct", 40).coerceIn(20, 90)

    fun setThreshold(pct: Int) {
        val clamped = pct.coerceIn(20, 90)
        journal.edit().putInt("threshold_pct", clamped).commit()
        if (root()) {
            val active = journal.getBoolean("enabled", false) || journal.getBoolean("active", false)
            if (active) {
                Shell.cmd(
                    "mkdir -p /data/adb/lynx 2>/dev/null; printf '%s\\n' '$clamped' > /data/adb/lynx/hud_bypass_threshold 2>/dev/null"
                ).submit()
            } else {
                // Never leave stale threshold file behind while HUD bypass is disabled
                Shell.cmd("rm -f /data/adb/lynx/hud_bypass_threshold 2>/dev/null").submit()
            }
        }
    }

    private fun isThermalCutActiveNow(parsedJson: String? = null): Boolean {
        if (parsedJson != null && Regex(""""emergency_guard_active"\s*:\s*true""").containsMatchIn(parsedJson)) {
            return true
        }
        return runCatching {
            val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempTenths = statusIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            tempTenths >= 420
        }.getOrDefault(false)
    }

    private fun binaryPath(): String? {
        val packaged = File(context.applicationInfo.nativeLibraryDir, "liblynxhud.so")
        if (packaged.canExecute()) return packaged.absolutePath
        val moduleBin = File("/data/adb/modules/Lynx/system/bin/lynxd")
        if (moduleBin.canExecute()) return moduleBin.absolutePath
        return null
    }

    private fun isChargerConnected(): Boolean {
        // 1. Android Framework BatteryManager (zero permission, instant, 100% reliable)
        try {
            val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val statusIntent = context.registerReceiver(null, intentFilter)
            val plugged = statusIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
            if (plugged == BatteryManager.BATTERY_PLUGGED_AC ||
                plugged == BatteryManager.BATTERY_PLUGGED_USB ||
                plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) {
                return true
            }
        } catch (_: Throwable) {}

        // 2. Multi-rail sysfs check (AC, USB, Main, DC, Platform Charger)
        return Shell.cmd("cat /sys/class/power_supply/ac/online /sys/class/power_supply/usb/online /sys/class/power_supply/main/online /sys/class/power_supply/dc/online 2>/dev/null | grep -q 1 || [ \$(cat /sys/devices/platform/charger/Charger_Type 2>/dev/null || echo 0) -gt 0 ] || [ \$(cat /sys/devices/platform/charger/ADC_Charger_Voltage 2>/dev/null || echo 0) -gt 3500 ] && echo 1").exec().out.any { it.trim() == "1" }
    }

    @Synchronized
    fun probe(): HudBypassStatus {
        if (!root()) return HudBypassStatus(capability = HudCapability.NEEDS_ROOT)
        val threshold = getThreshold()
        val isThermalCut = isThermalCutActiveNow()
        val isPlugged = isChargerConnected()

        // 1. Check Native Lynx Daemon (lynxd / liblynxhud.so)
        val bin = binaryPath()
        if (bin != null) {
            val res = Shell.cmd("'$bin' charging status 2>/dev/null").exec()
            if (res.isSuccess && res.out.isNotEmpty()) {
                val raw = res.out.joinToString("\n")
                val parsed = parseChargingStatusJson(raw, rootAvailable = true)
                if (parsed.capability == HudCapability.READY) {
                    val activeFile = Shell.cmd("[ -f /dev/lynx_bypass_active ] && echo 1").exec().out.any { it.trim() == "1" }
                    val kernelActive = Shell.cmd("[ -e /proc/lynx/bypass_active ] && grep -q '^1' /proc/lynx/bypass_active 2>/dev/null && echo 1").exec().out.any { it.trim() == "1" }
                    val isEffectiveActive = isPlugged && (parsed.active || activeFile || kernelActive)
                    val isEffectiveEnabled = isPlugged && (parsed.enabled || activeFile || kernelActive)
                    if (!isPlugged && (journal.getBoolean("active", false) || journal.getBoolean("enabled", false))) {
                        journal.edit().putBoolean("enabled", false).putBoolean("active", false).commit()
                    }
                    return parsed.copy(
                        enabled = isEffectiveEnabled,
                        active = isEffectiveActive,
                        thresholdPct = threshold,
                        thermalCutActive = isThermalCutActiveNow(raw),
                        isPlugged = isPlugged
                    )
                }
            }
        }

        // 2. Hardware Bypass Node Scan
        for (candidate in candidates) {
            val exists = Shell.cmd("[ -e '$candidate' ] && echo 1").exec().out.any { it.trim() == "1" }
            if (exists) {
                val readVal = Shell.cmd("cat '$candidate' 2>/dev/null").exec().out.firstOrNull()?.trim().orEmpty()
                val activeFile = Shell.cmd("[ -f /dev/lynx_bypass_active ] && echo 1").exec().out.any { it.trim() == "1" }
                val kernelFullBypassActive = if (candidate == "/proc/lynx/bypass_charging") {
                    Shell.cmd("[ -e /proc/lynx/bypass_active ] && grep -q '^1' /proc/lynx/bypass_active 2>/dev/null && echo 1").exec().out.any { it.trim() == "1" }
                } else {
                    false
                }
                val isChargingEnabledNode = candidate.contains("charging_enabled") || candidate.contains("charging_enable")
                val isNodeActive = if (isChargingEnabledNode) readVal == "0" else (readVal == "1" || readVal.toIntOrNull()?.let { it > 0 } == true)
                val isEffectiveActive = isPlugged && (isNodeActive || activeFile || kernelFullBypassActive)
                val isEffectiveEnabled = isPlugged && (isEffectiveActive || (readVal == "1"))
                if (!isPlugged && (journal.getBoolean("active", false) || journal.getBoolean("enabled", false))) {
                    journal.edit().putBoolean("enabled", false).putBoolean("active", false).commit()
                }

                val chipLabel = when {
                    candidate.contains("proc/lynx") -> "Lynx True Hardware KPM Bypass"
                    candidate.contains("tran_charger_full") -> "Transsion Dual-Pump Hardware Bypass"
                    candidate.contains("bypass_charger") -> "Transsion Dual-Pump Bypass"
                    candidate.contains("smart_charging") -> "ASUS ROG Smart Bypass"
                    candidate.contains("charging_limit") -> "Xiaomi Charging Limit"
                    candidate.contains("store_mode") || candidate.contains("batt_slate") -> "Samsung Store Mode Bypass"
                    candidate.contains("charge_stop_level") -> "Pixel Hardware Bypass"
                    candidate.contains("charge_control") -> "Standard Linux Bypass Control"
                    isChargingEnabledNode -> "Universal Power Supply Switch"
                    else -> "Hardware Power Bypass"
                }

                return HudBypassStatus(
                    capability = HudCapability.READY,
                    enabled = isEffectiveEnabled,
                    active = isEffectiveActive,
                    chipSummary = chipLabel,
                    thresholdPct = threshold,
                    thermalCutActive = isThermalCut,
                    isPlugged = isPlugged
                )
            }
        }

        return HudBypassStatus(
            capability = HudCapability.UNSUPPORTED,
            thresholdPct = threshold,
            thermalCutActive = isThermalCut,
            isPlugged = isPlugged
        )
    }

    @Synchronized
    override fun set(enabled: Boolean): Boolean {
        if (!root()) return false
        if (enabled) {
            val isPlugged = isChargerConnected()
            if (!isPlugged) {
                android.util.Log.w("HudBypassSession", "Refusing bypass activation: Charger not connected (Brownout Guard).")
                return false
            }
        }
        val bin = binaryPath()
        if (bin != null) {
            val cmd = if (enabled) {
                val clamped = getThreshold()
                """
                mkdir -p /data/adb/lynx 2>/dev/null
                printf '%s\n' '$clamped' > /data/adb/lynx/hud_bypass_threshold 2>/dev/null
                if '$bin' charging bypass 2>/dev/null; then
                    echo ok
                fi
                """.trimIndent()
            } else {
                """
                rm -f /data/adb/lynx/hud_bypass_threshold 2>/dev/null
                '$bin' state set charging.bypass_enabled=false 2>/dev/null
                '$bin' charging apply 2>/dev/null
                rm -f /dev/lynx_bypass_active 2>/dev/null
                echo ok
                """.trimIndent()
            }
            val res = Shell.cmd(cmd).exec()
            if (res.isSuccess && res.out.any { it.trim() == "ok" }) {
                journal.edit().putBoolean("enabled", enabled).putBoolean("active", enabled).commit()
                return true
            }
            if (enabled && Shell.cmd("[ -e /proc/lynx/bypass_charging ] && echo 1").exec().out.any { it.trim() == "1" }) {
                journal.edit().putBoolean("enabled", false).putBoolean("active", false).commit()
                return false
            }
        }

        // Direct hardware node fallback
        for (candidate in candidates) {
            val writable = Shell.cmd("[ -w '$candidate' ] && echo 1").exec().out.any { it.trim() == "1" }
            if (writable) {
                val isChargingEnabledNode = candidate.contains("charging_enabled") || candidate.contains("charging_enable")
                val targetVal = if (isChargingEnabledNode) {
                    if (enabled) "0" else "1"
                } else {
                    if (enabled) "1" else "0"
                }
                val writeRes = Shell.cmd("printf '%s' '$targetVal' > '$candidate' 2>/dev/null && echo ok").exec()
                if (!writeRes.isSuccess || !writeRes.out.any { it.trim() == "ok" }) {
                    return false
                }
                if (enabled) {
                    val clamped = getThreshold()
                    Shell.cmd("mkdir -p /data/adb/lynx 2>/dev/null; printf '%s\\n' '$clamped' > /data/adb/lynx/hud_bypass_threshold 2>/dev/null; touch /dev/lynx_bypass_active 2>/dev/null").exec()
                } else {
                    Shell.cmd("rm -f /dev/lynx_bypass_active /data/adb/lynx/hud_bypass_threshold 2>/dev/null").exec()
                }
                journal.edit().putBoolean("enabled", enabled).putBoolean("active", enabled).commit()
                return true
            }
        }

        return false
    }

    @Synchronized
    override fun restore(): Boolean {
        // Only disable bypass when THIS HUD session turned it on!
        // Never kill a global bypass charging setting that the user enabled in the main app.
        val wasEnabledInJournal = journal.getBoolean("enabled", false) || journal.getBoolean("active", false)
        if (!wasEnabledInJournal) {
            return true
        }
        journal.edit().clear().commit()
        val bin = binaryPath()
        val script = """
            if [ -x '$bin' ]; then
                '$bin' state set charging.bypass_enabled=false 2>/dev/null
                '$bin' charging apply 2>/dev/null
            fi
            rm -f /dev/lynx_bypass_active /data/adb/lynx/hud_bypass_threshold 2>/dev/null
            if [ -e /proc/lynx/bypass_charging ]; then
                chmod 644 /proc/lynx/bypass_charging 2>/dev/null
                grep -q '^1' /proc/lynx/bypass_charging 2>/dev/null && echo 0 > /proc/lynx/bypass_charging 2>/dev/null
            else
                for n in /sys/class/power_supply/battery/charging_enabled \
                         /sys/class/power_supply/charger/charging_enabled \
                         /sys/devices/platform/charger/charging_enabled \
                         /sys/class/power_supply/battery/battery_charging_enabled \
                         /sys/class/power_supply/main/charging_enabled; do
                    [ -w "${'$'}n" ] && echo 1 > "${'$'}n" 2>/dev/null
                done
                for n in /sys/devices/platform/charger/bypass_charger \
                         /sys/class/power_supply/battery/device/smart_charging \
                         /sys/class/power_supply/battery/store_mode \
                         /sys/class/power_supply/battery/bypass_charging; do
                    [ -w "${'$'}n" ] && echo 0 > "${'$'}n" 2>/dev/null
                done
            fi
        """.trimIndent()
        Shell.cmd(script).exec()
        super.restore()
        return true
    }
}
