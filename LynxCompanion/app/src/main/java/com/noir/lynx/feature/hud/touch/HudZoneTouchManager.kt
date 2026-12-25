package com.noir.lynx.feature.hud.touch

import android.content.Context
import android.content.SharedPreferences
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Per-game ZoneTouch Master & Esports Touch Engine Manager.
 * Settings are isolated per package via [HudPerGameConfigStore] so tuning one game
 * never leaks renice -20 / debounce overrides into other games or the desktop.
 */
class HudZoneTouchManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
    private val perGameStore: HudPerGameConfigStore = HudPerGameConfigStore(context),
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    @Volatile private var activePackage: String? = null
    @Volatile private var appliedAnyHardware: Boolean = false

    private val mutableEsports = MutableStateFlow(false)
    val esportsEnabled = mutableEsports.asStateFlow()

    private val mutableSamplingBoost = MutableStateFlow(false)
    val samplingBoost = mutableSamplingBoost.asStateFlow()

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        val pkg = activePackage ?: return@OnSharedPreferenceChangeListener
        when (key) {
            "hud_touch_esports" -> {
                val enabled = sp.getBoolean("hud_touch_esports", false)
                mutableEsports.value = enabled
                perGameStore.update(pkg) { it.copy(touchEsportsEnabled = enabled) }
                applySettings()
            }
            "hud_touch_sampling" -> {
                val enabled = sp.getBoolean("hud_touch_sampling", false)
                mutableSamplingBoost.value = enabled
                perGameStore.update(pkg) { it.copy(touchSamplingBoost = enabled) }
                applySettings()
            }
        }
    }

    init {
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
    }

    fun applyForGame(pkg: String, esports: Boolean, sampling: Boolean) {
        activePackage = pkg
        mutableEsports.value = esports
        mutableSamplingBoost.value = sampling
        if (esports || sampling) {
            applySettings()
        } else if (appliedAnyHardware) {
            restore()
        }
    }

    fun exitGameScope() {
        activePackage = null
        mutableEsports.value = false
        mutableSamplingBoost.value = false
        if (appliedAnyHardware) {
            restore()
        }
    }

    fun setEsportsEnabled(enabled: Boolean) {
        mutableEsports.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(touchEsportsEnabled = enabled) }
        } else {
            prefs.edit().putBoolean("touch_esports_enabled", enabled).apply()
        }
        applySettings()
    }

    fun setSamplingBoost(enabled: Boolean) {
        mutableSamplingBoost.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(touchSamplingBoost = enabled) }
        } else {
            prefs.edit().putBoolean("touch_sampling_boost", enabled).apply()
        }
        applySettings()
    }

    fun release() {
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
        if (appliedAnyHardware) {
            restoreSync()
        }
    }

    fun restore() {
        scope.launch(Dispatchers.IO) { restoreSync() }
    }

    private fun restoreSync() {
        appliedAnyHardware = false
        val restoreCmd = """
            [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time ] && echo 4 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time 2>/dev/null
            [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 ] && echo 4 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 2>/dev/null
            [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time1 ] && echo 4 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time1 2>/dev/null
            [ -e /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval ] && echo 10 > /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 2>/dev/null
            [ -e /proc/touch_report_rate ] && echo 0 > /proc/touch_report_rate 2>/dev/null
            [ -e /proc/driver/touchpanel/game_switch_enable ] && echo 0 > /proc/driver/touchpanel/game_switch_enable 2>/dev/null
            [ -e /sys/class/touchscreen/game_quick_mode ] && echo 0 > /sys/class/touchscreen/game_quick_mode 2>/dev/null
            for node in /sys/devices/platform/*novatek*/game_mode \
                        /sys/devices/platform/*goodix*/game_mode \
                        /sys/devices/platform/*focaltech*/game_mode \
                        /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                        /sys/devices/virtual/touch/touch_dev/game_mode \
                        /sys/class/touch/touch_dev/touch_game_mode \
                        /sys/class/touch/touch_dev/game_mode \
                        /sys/devices/platform/tp_wake_switch/game_mode \
                        /proc/touchscreen/game_mode; do
                [ -e "${'$'}node" ] && echo 0 > "${'$'}node" 2>/dev/null
            done
            settings put system touch_game_mode 0 2>/dev/null
            settings put system high_touch_polling_rate_enable 0 2>/dev/null
            settings put system high_touch_sensitivity_enable 0 2>/dev/null
        """.trimIndent()
        Shell.cmd(restoreCmd).exec()
    }

    private fun applySettings() {
        scope.launch(Dispatchers.IO) {
            val esports = mutableEsports.value
            val sampling = mutableSamplingBoost.value

            if (esports || sampling) {
                appliedAnyHardware = true
                val samplingCmd = if (sampling) {
                    """
                    [ -e /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval ] && echo 4 > /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 2>/dev/null
                    [ -e /proc/touch_report_rate ] && echo 240 > /proc/touch_report_rate 2>/dev/null
                    [ -e /sys/devices/virtual/touch/touch_dev/bump_sample_rate ] && echo 1 > /sys/devices/virtual/touch/touch_dev/bump_sample_rate 2>/dev/null
                    """.trimIndent()
                } else {
                    """
                    [ -e /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval ] && echo 10 > /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 2>/dev/null
                    [ -e /proc/touch_report_rate ] && echo 0 > /proc/touch_report_rate 2>/dev/null
                    [ -e /sys/devices/virtual/touch/touch_dev/bump_sample_rate ] && echo 0 > /sys/devices/virtual/touch/touch_dev/bump_sample_rate 2>/dev/null
                    """.trimIndent()
                }
                val esportsCmd = if (esports) {
                    """
                    RESAMP_CMD=""
                    for lib in /system/lib64/libinput.so /system/lib/libinput.so /system/lib64/libinputflinger.so /system/lib/libinputflinger.so; do
                        if [ -r "${'$'}lib" ] && grep -Fq "ro.input.resampling" "${'$'}lib" 2>/dev/null; then
                            RESAMP_CMD='1'
                            break
                        fi
                    done
                    if [ "${'$'}RESAMP_CMD" = "1" ]; then
                        ${com.noir.lynx.hardware.GraphicsPipelineProbe.buildSetPropCommand("ro.input.resampling", "1", readOnlyProp = true)}
                    fi
                    setprop vendor.perf.gestureFlingBoost.enable 1 2>/dev/null
                    settings put system high_touch_polling_rate_enable 1 2>/dev/null
                    settings put secure high_touch_polling_rate_enable 1 2>/dev/null
                    settings put global high_touch_polling_rate_enable 1 2>/dev/null
                    settings put system high_touch_sensitivity_enable 1 2>/dev/null
                    settings put secure high_touch_sensitivity_enable 1 2>/dev/null
                    settings put system touch_game_mode 1 2>/dev/null
                    [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time ] && echo 1 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time 2>/dev/null
                    [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 ] && echo 1 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 2>/dev/null
                    [ -e /sys/module/tpd_setting/parameters/tpd_em_debounce_time1 ] && echo 1 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time1 2>/dev/null
                    [ -e /proc/driver/touchpanel/game_switch_enable ] && echo 1 > /proc/driver/touchpanel/game_switch_enable 2>/dev/null
                    for node in /sys/devices/platform/*novatek*/game_mode \
                                /sys/devices/platform/*goodix*/game_mode \
                                /sys/devices/platform/*focaltech*/game_mode \
                                /sys/devices/virtual/touch/touch_dev/game_mode \
                                /sys/class/touch/touch_dev/touch_game_mode \
                                /sys/class/touch/touch_dev/game_mode \
                                /sys/class/touchscreen/game_quick_mode \
                                /sys/devices/platform/tp_wake_switch/game_mode \
                                /proc/touchscreen/game_mode; do
                        [ -e "${'$'}node" ] && echo 1 > "${'$'}node" 2>/dev/null
                    done
                    sys_pid=${'$'}(pidof system_server)
                    if [ -n "${'$'}sys_pid" ] && [ -d "/proc/${'$'}sys_pid/task" ]; then
                        for t in /proc/${'$'}sys_pid/task/*; do
                            comm=${'$'}(cat "${'$'}t/comm" 2>/dev/null)
                            case "${'$'}comm" in
                                InputReader*|InputDispatcher*|android.anim*|RenderThread*)
                                    tid=${'$'}(basename "${'$'}t")
                                    renice -n -20 -p "${'$'}tid" 2>/dev/null
                                    ;;
                            esac
                        done
                    fi
                    sf_pid=${'$'}(pidof surfaceflinger)
                    if [ -n "${'$'}sf_pid" ] && [ -d "/proc/${'$'}sf_pid/task" ]; then
                        renice -n -20 -p "${'$'}sf_pid" 2>/dev/null
                        for st in /proc/${'$'}sf_pid/task/*; do
                            renice -n -20 -p "${'$'}(basename "${'$'}st")" 2>/dev/null
                        done
                    fi
                    """.trimIndent()
                } else ""
                Shell.cmd("$samplingCmd\n$esportsCmd".trim()).submit()
            } else if (appliedAnyHardware) {
                restoreSync()
            }
        }
    }
}
