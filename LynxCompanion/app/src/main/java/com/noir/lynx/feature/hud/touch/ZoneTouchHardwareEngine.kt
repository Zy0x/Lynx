package com.noir.lynx.feature.hud.touch

import com.noir.lynx.hardware.GraphicsPipelineProbe
import com.topjohnwu.superuser.Shell
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Ground-truth hardware & input pipeline snapshot for "Zona Sentuh & Respons".
 */
data class ZoneTouchHardwareState(
    val probed: Boolean = false,
    val hasRoot: Boolean = false,
    val touchIcLabel: String = "",
    val nvtPresent: Boolean = false,
    val gameModeSupported: Boolean = false,
    val gameModeActive: Boolean = false,
    val gameModeNode: String = "",
    val nvtSpiHz: Int = 0,
    val nvtSpiReqHz: Int = 0,
    val nvtHzAvg: String = "",
    val nvtDtAvgUs: Int = 0,
    val nvtDtMaxUs: Int = 0,
    val nvtSpiErrors: Int = 0,
    val nvtCsumErrors: Int = 0,
    val nvtIrqBigCores: Boolean? = null,
    val usrtchPresent: Boolean = false,
    val usrtchEnabled: Boolean = false,
    val usrtchEasBoost: Int = -1,
    val usrtchTouchOpp: Int = -1,
    val ktchEnabled: Boolean? = null,
    val qcomBoostPresent: Boolean = false,
    val qcomInputBoostMs: Int = 0,
    val resamplingSupported: Boolean = false,
    val resamplingValue: String = "",
    val highPollingSetting: Boolean = false,
    val touchGameSetting: Boolean = false,
    val lineageTouchHal: Boolean = false,
    val inputReaderNice: Int? = null,
    val inputDispatcherNice: Int? = null,
    val zoneTouchFlagActive: Boolean = false,
    val lastApplyOk: Boolean? = null,
    val activeNodeCount: Int = 0
) {
    /** True when `ro.input.resampling` disables VSYNC prediction/interpolation (zero-lag raw coordinates). */
    val isRawInputActive: Boolean
        get() = resamplingValue.isBlank() ||
            resamplingValue.equals("false", ignoreCase = true) ||
            resamplingValue == "0"

    /** True when both InputReader and InputDispatcher hold elevated anti-queueing nice priority (<= -16). */
    val isInputThreadsBoosted: Boolean
        get() = (inputReaderNice != null && inputReaderNice <= -16) &&
            (inputDispatcherNice != null && inputDispatcherNice <= -16)

    /** True when at least one SoC kernel touch-boost path is engaged cleanly. */
    val isKernelBoostActive: Boolean
        get() = (usrtchPresent && usrtchEnabled && usrtchEasBoost >= 95 && usrtchTouchOpp == 0) ||
            (qcomBoostPresent && qcomInputBoostMs > 0) ||
            (ktchEnabled == true && usrtchPresent && usrtchEnabled)

    val driverHzDouble: Double?
        get() = nvtHzAvg.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    val shortKernelLabel: String
        get() = when {
            usrtchPresent && usrtchEnabled -> "MTK eas=$usrtchEasBoost opp=$usrtchTouchOpp"
            usrtchPresent -> "MTK PerfMgr nonaktif"
            qcomBoostPresent && qcomInputBoostMs > 0 -> "QCOM boost ${qcomInputBoostMs}ms"
            qcomBoostPresent -> "QCOM input boost nonaktif"
            ktchEnabled == true -> "MTK KTCH aktif"
            else -> "Standar Android"
        }
}

/**
 * Single Source of Truth for gaming touch hardware tuning, live probing, and snapshot restoration.
 *
 * Design guarantees:
 * 1. Zero steady-state game overhead (event-driven kernel/IC flags + one-shot apply; 0 polling threads).
 * 2. Raw 1:1 input (`ro.input.resampling=false`) instead of buffered VSYNC interpolation.
 * 3. Surgical thread priority: ONLY `InputReader*` and `InputDispatcher*` inside `system_server`
 *    get `nice -20`. Never touches `android.anim*`, `system_server/RenderThread`, or `surfaceflinger`
 *    background/Mali worker threads (`TracingMuxer`, `RegionSampling`, `mali-utility-wo`, etc.).
 * 4. Snapshot-before-write & collision-free coordination with `HudTouchSession` and `lynxd`.
 */
object ZoneTouchHardwareEngine {
    const val ACTIVE_FLAG = "/dev/lynx_zt_active"
    const val ORIG_RESAMP = "/dev/lynx_zt_orig_resamp"
    const val ORIG_FLING_BOOST = "/dev/lynx_zt_orig_fling_boost"
    const val ORIG_SETTINGS = "/dev/lynx_zt_orig_settings"
    const val ORIG_NICE = "/dev/lynx_zt_orig_nice"
    const val ORIG_NODES = "/dev/lynx_zt_orig_nodes"
    const val ORIG_PPM = "/dev/lynx_zt_orig_ppm"
    const val ORIG_USRTCH = "/dev/lynx_hud_orig_usrtch"
    const val HUD_TOUCH_ACTIVE_FLAG = "/data/adb/lynx/hud_touch_active"
    const val LYNX_ACTIVE_GAME_FLAG = "/dev/lynx_active_game"

    /** Safe SPI ceiling for NT36672C (higher clocks risk flex noise / fw_ver=0xFF). */
    const val MAX_SAFE_NVT_SPI_HZ = 15_000_000

    private val mutex = Mutex()
    private val applyGen = AtomicLong(0L)

    /**
     * Common shell snippet to snapshot a node's exact current value (once per session)
     * and write a target value only if the node exists and is writable.
     */
    private fun snapshotAndWriteHelper(): String = """
        zt_snap_write() {
            local node="${'$'}1"
            local target="${'$'}2"
            [ -e "${'$'}node" ] && [ -w "${'$'}node" ] || return 1
            if ! grep -Fq "${'$'}node|" "$ORIG_NODES" 2>/dev/null; then
                local cur
                cur=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -d '\r')
                if [ -n "${'$'}cur" ]; then
                    printf '%s|%s\n' "${'$'}node" "${'$'}cur" >> "$ORIG_NODES"
                fi
            fi
            printf '%s\n' "${'$'}target" > "${'$'}node" 2>/dev/null
        }
    """.trimIndent()

    /** Shared shell snippet that restores `/proc/perfmgr/tchbst/user/usrtch` from snapshot. */
    fun buildUsrtchRestoreSnippet(): String = """
        if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
            if [ -f "$ORIG_USRTCH" ]; then
                orig_en=${'$'}(awk -F: '/^enable[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}' "$ORIG_USRTCH" 2>/dev/null | tr -dc '0-9')
                orig_eas=${'$'}(awk -F: '/^eas_boost[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}' "$ORIG_USRTCH" 2>/dev/null | tr -dc '0-9')
                orig_opp=${'$'}(awk -F: '/^touch_opp[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}' "$ORIG_USRTCH" 2>/dev/null | tr -dc '0-9')
                orig_deb=${'$'}(awk -F: '/^deboost_when_render[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}' "$ORIG_USRTCH" 2>/dev/null | tr -dc '0-9')
                echo "eas_boost ${'$'}{orig_eas:-80}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "touch_opp ${'$'}{orig_opp:-2}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "deboost_when_render ${'$'}{orig_deb:-0}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "enable ${'$'}{orig_en:-1}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                rm -f "$ORIG_USRTCH" 2>/dev/null
            fi
        fi
    """.trimIndent()

    /** Shared shell snippet that snapshots and enables MTK PerfMgr `usrtch` for instant touch response. */
    fun buildUsrtchEnableSnippet(): String = """
        if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
            if [ ! -f "$ORIG_USRTCH" ]; then
                cat /proc/perfmgr/tchbst/user/usrtch 2>/dev/null > "$ORIG_USRTCH"
                chmod 600 "$ORIG_USRTCH" 2>/dev/null
            fi
            echo "enable 1" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "eas_boost 100" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "touch_opp 0" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "deboost_when_render 0" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
        fi
    """.trimIndent()

    /** Shared shell snippet that enables `PPM_POLICY_SYS_BOOST` by dynamic ID (never hardcoded). */
    fun buildDynamicPpmSysBoostSnippet(snapshotFile: String?): String = """
        if [ -f /proc/ppm/policy_status ] && [ -w /proc/ppm/policy_status ]; then
            ppm_line=${'$'}(grep -i 'PPM_POLICY_SYS_BOOST' /proc/ppm/policy_status 2>/dev/null | head -n 1)
            ppm_id=${'$'}(echo "${'$'}ppm_line" | sed -n 's/^\[\([0-9][0-9]*\)\].*/\1/p')
            if [ -n "${'$'}ppm_id" ]; then
                ppm_was_en=0
                echo "${'$'}ppm_line" | grep -qi 'enabled' && ppm_was_en=1
                if [ "${'$'}ppm_was_en" -eq 0 ]; then
                    ${if (snapshotFile != null) "if [ ! -f \"$snapshotFile\" ]; then printf '%s|%s\\n' \"${'$'}ppm_id\" \"0\" > \"$snapshotFile\"; chmod 600 \"$snapshotFile\" 2>/dev/null; fi" else ""}
                    echo "${'$'}ppm_id 1" > /proc/ppm/policy_status 2>/dev/null
                fi
            fi
        fi
    """.trimIndent()

    /**
     * Universal `set_nice` helper handling BOTH Android Toybox `renice` (where `-n` is a relative
     * INCREMENT, so `-n -8` from `-20` would clamp at `-20` and never restore!) AND BusyBox/GNU
     * absolute `renice -n <priority>`.
     */
    private fun setNiceHelper(): String = """
        zt_set_nice() {
            local tid="${'$'}1"
            local target="${'$'}2"
            [ -r "/proc/${'$'}tid/stat" ] || return 1
            local cur
            cur=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
            case "${'$'}cur" in ''|*[!0-9-]*) return 1 ;; esac
            [ "${'$'}cur" -eq "${'$'}target" ] && return 0
            local delta=${'$'}((target - cur))
            if renice --help 2>&1 | grep -qi "INCREMENT"; then
                renice -n "${'$'}delta" -p "${'$'}tid" 2>/dev/null
            else
                renice -n "${'$'}target" -p "${'$'}tid" 2>/dev/null
            fi
            local after
            after=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
            if [ "${'$'}after" != "${'$'}target" ]; then
                if renice --help 2>&1 | grep -qi "INCREMENT"; then
                    renice -n "${'$'}target" -p "${'$'}tid" 2>/dev/null
                else
                    renice -n "${'$'}delta" -p "${'$'}tid" 2>/dev/null
                fi
                after=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
            fi
            [ "${'$'}after" = "${'$'}target" ]
        }
    """.trimIndent()

    /** Builds the idempotent, snapshot-backed shell command to engage gaming touch mode. */
    fun buildApplyScript(esports: Boolean, sampling: Boolean): String {
        if (!esports) return buildRestoreScript()
        val effectiveSampling = sampling
        val setRawResampCmd = GraphicsPipelineProbe.buildSetPropCommand(
            key = "ro.input.resampling",
            value = "false",
            readOnlyProp = true
        )
        val samplingBlock = if (effectiveSampling) {
            """
            # Sampling Rate & Bus Clock Maximize (only when Esports master is ON)
            zt_snap_write /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 4
            zt_snap_write /proc/touch_report_rate 240
            for bnode in /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                         /sys/class/touch/touch_dev/bump_sample_rate; do
                [ -e "${'$'}bnode" ] && zt_snap_write "${'$'}bnode" 1
            done
            # Safely try lifting Novatek SPI bus clock ONLY when link health is spotless
            if [ -e /proc/nvt_spi_speed ] && [ -w /proc/nvt_spi_speed ] && [ -r /proc/nvt_touch_stats ]; then
                nvt_stats=${'$'}(cat /proc/nvt_touch_stats 2>/dev/null)
                cur_spi=${'$'}(cat /proc/nvt_spi_speed 2>/dev/null | sed -n 's/.*spi_hz=\([0-9]*\).*/\1/p')
                spi_err=${'$'}(echo "${'$'}nvt_stats" | sed -n 's/.*spi_err=\([0-9]*\).*/\1/p')
                csum_err=${'$'}(echo "${'$'}nvt_stats" | sed -n 's/.*csum_err=\([0-9]*\).*/\1/p')
                recov_drop=${'$'}(echo "${'$'}nvt_stats" | sed -n 's/.*fw_recov_drop=\([0-9]*\).*/\1/p')
                compat=${'$'}(echo "${'$'}nvt_stats" | sed -n 's/.*compat=\([0-9]*\).*/\1/p')
                if [ "${'$'}{cur_spi:-0}" -gt 0 ] && [ "${'$'}{cur_spi:-0}" -lt 12000000 ] && \
                   [ "${'$'}{spi_err:-0}" -eq 0 ] && [ "${'$'}{csum_err:-0}" -eq 0 ] && \
                   [ "${'$'}{recov_drop:-0}" -eq 0 ] && [ "${'$'}{compat:-0}" -eq 0 ]; then
                    if ! grep -Fq "/proc/nvt_spi_speed|" "$ORIG_NODES" 2>/dev/null; then
                        printf '%s|%s\n' "/proc/nvt_spi_speed" "${'$'}cur_spi" >> "$ORIG_NODES"
                    fi
                    echo "$MAX_SAFE_NVT_SPI_HZ" > /proc/nvt_spi_speed 2>/dev/null
                    # Verify IC firmware remained healthy; immediately roll back if errors occur
                    after_stats=${'$'}(cat /proc/nvt_touch_stats 2>/dev/null)
                    after_err=${'$'}(echo "${'$'}after_stats" | sed -n 's/.*spi_err=\([0-9]*\).*/\1/p')
                    after_fw=${'$'}(echo "${'$'}after_stats" | sed -n 's/.*fw_ver=\(0x[0-9A-Fa-f]*\).*/\1/p')
                    if [ "${'$'}{after_err:-0}" -gt 0 ] || [ "${'$'}after_fw" = "0xFF" ] || [ "${'$'}after_fw" = "0xff" ]; then
                        echo "${'$'}cur_spi" > /proc/nvt_spi_speed 2>/dev/null
                    fi
                fi
            fi
            """.trimIndent()
        } else {
            """
            # Restore only sampling-specific nodes when Sampling Boost is toggled OFF while Esports stays ON
            if [ -f "$ORIG_NODES" ]; then
                for sn in /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval \
                          /proc/touch_report_rate \
                          /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                          /sys/class/touch/touch_dev/bump_sample_rate \
                          /proc/nvt_spi_speed; do
                    ov=${'$'}(grep -F "${'$'}sn|" "$ORIG_NODES" 2>/dev/null | head -n 1 | cut -d'|' -f2-)
                    if [ -n "${'$'}ov" ] && [ -w "${'$'}sn" ]; then
                        printf '%s\n' "${'$'}ov" > "${'$'}sn" 2>/dev/null
                    fi
                done
            fi
            """.trimIndent()
        }

        return """
            if [ ! -f "$ORIG_NODES" ]; then
                : > "$ORIG_NODES"
                chmod 600 "$ORIG_NODES" 2>/dev/null
            fi
            ${snapshotAndWriteHelper()}
            ${setNiceHelper()}
            applied_count=0

            # 1. Raw Zero-Interpolation Input (ro.input.resampling=false removes ~5ms VSYNC prediction delay)
            RESAMP_SUP=0
            for lib in /system/lib64/libinput.so /system/lib/libinput.so /system/lib64/libinputflinger.so /system/lib/libinputflinger.so /vendor/lib64/libinput.so; do
                if [ -r "${'$'}lib" ] && grep -Fqa "ro.input.resampling" "${'$'}lib" 2>/dev/null; then
                    RESAMP_SUP=1
                    break
                fi
            done
            if [ "${'$'}RESAMP_SUP" -eq 1 ]; then
                cur_resamp=${'$'}(getprop ro.input.resampling 2>/dev/null | tr -d '[:space:]')
                if [ ! -f "$ORIG_RESAMP" ]; then
                    if [ -n "${'$'}cur_resamp" ]; then
                        printf '%s\n' "${'$'}cur_resamp" > "$ORIG_RESAMP"
                    else
                        printf '__UNSET__\n' > "$ORIG_RESAMP"
                    fi
                    chmod 600 "$ORIG_RESAMP" 2>/dev/null
                fi
                if [ "${'$'}cur_resamp" != "false" ] && [ "${'$'}cur_resamp" != "0" ]; then
                    $setRawResampCmd
                fi
                applied_count=${'$'}((applied_count + 1))
            fi

            # 2. Android High-Polling & Touch Game Mode Settings (drives LineageOS IHighTouchPollingRate HAL)
            if [ ! -f "$ORIG_SETTINGS" ]; then
                : > "$ORIG_SETTINGS"
                for pair in system:high_touch_polling_rate_enable \
                            secure:high_touch_polling_rate_enable \
                            global:high_touch_polling_rate_enable \
                            system:high_touch_sensitivity_enable \
                            secure:high_touch_sensitivity_enable \
                            system:touch_game_mode; do
                    ns="${'$'}{pair%%:*}"
                    k="${'$'}{pair#*:}"
                    ov=${'$'}(settings get "${'$'}ns" "${'$'}k" 2>/dev/null | tr -d '\r\n')
                    [ "${'$'}ov" = "null" ] || [ -z "${'$'}ov" ] && ov="__UNSET__"
                    printf '%s|%s|%s\n' "${'$'}ns" "${'$'}k" "${'$'}ov" >> "$ORIG_SETTINGS"
                done
                chmod 600 "$ORIG_SETTINGS" 2>/dev/null
            fi
            for pair in system:high_touch_polling_rate_enable \
                        secure:high_touch_polling_rate_enable \
                        global:high_touch_polling_rate_enable \
                        system:high_touch_sensitivity_enable \
                        secure:high_touch_sensitivity_enable \
                        system:touch_game_mode; do
                ns="${'$'}{pair%%:*}"
                k="${'$'}{pair#*:}"
                cur_sv=${'$'}(settings get "${'$'}ns" "${'$'}k" 2>/dev/null | tr -d '\r\n')
                if [ "${'$'}cur_sv" != "1" ]; then
                    settings put "${'$'}ns" "${'$'}k" 1 2>/dev/null
                fi
            done
            if [ ! -f "$ORIG_FLING_BOOST" ]; then
                fb_camel=${'$'}(getprop vendor.perf.gestureFlingBoost.enable 2>/dev/null | tr -d '[:space:]')
                fb_lower=${'$'}(getprop vendor.perf.gestureflingboost.enable 2>/dev/null | tr -d '[:space:]')
                [ -z "${'$'}fb_camel" ] && fb_camel="__UNSET__"
                [ -z "${'$'}fb_lower" ] && fb_lower="__UNSET__"
                printf '%s|%s\n' "${'$'}fb_camel" "${'$'}fb_lower" > "$ORIG_FLING_BOOST"
                chmod 600 "$ORIG_FLING_BOOST" 2>/dev/null
            fi
            setprop vendor.perf.gestureFlingBoost.enable 1 2>/dev/null
            setprop vendor.perf.gestureflingboost.enable 1 2>/dev/null

            # 3. Hardware Digitizer / Touch IC Game Mode (Novatek NT36672C /proc/nvt_game_mode + multi-OEM)
            if [ -e /proc/nvt_game_mode ] && [ -w /proc/nvt_game_mode ]; then
                if ! grep -Fq "/proc/nvt_game_mode|" "$ORIG_NODES" 2>/dev/null; then
                    ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | sed -n 's/.*game_mode=\([0-9]*\).*/\1/p')
                    [ -z "${'$'}ngm" ] && ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | tr -dc '0-9' | head -c 1)
                    printf '%s|%s\n' "/proc/nvt_game_mode" "${'$'}{ngm:-0}" >> "$ORIG_NODES"
                fi
                echo 1 > /proc/nvt_game_mode 2>/dev/null && applied_count=${'$'}((applied_count + 1))
            fi
            if [ -e /proc/nvt_irq_big_cores ] && [ -w /proc/nvt_irq_big_cores ]; then
                zt_snap_write /proc/nvt_irq_big_cores 1 && applied_count=${'$'}((applied_count + 1))
            fi
            for node in /proc/touchpanel/game_switch_enable \
                        /proc/driver/touchpanel/game_switch_enable \
                        /sys/devices/platform/*novatek*/game_mode \
                        /sys/devices/platform/*goodix*/game_mode \
                        /sys/devices/platform/*focaltech*/game_mode \
                        /sys/devices/platform/tp_wake_switch/game_mode \
                        /sys/class/touch/touch_dev/touch_game_mode \
                        /sys/class/touch/touch_dev/game_mode \
                        /sys/devices/virtual/touch/touch_dev/game_mode \
                        /sys/devices/virtual/input/input*/touch_game_mode \
                        /sys/class/touchscreen/game_quick_mode \
                        /proc/touchscreen/game_mode; do
                [ -e "${'$'}node" ] && zt_snap_write "${'$'}node" 1 && applied_count=${'$'}((applied_count + 1))
            done

            # 4. Touch Driver Anti-Debounce (minimal hardware filter lag)
            for db in /sys/module/tpd_setting/parameters/tpd_em_debounce_time \
                      /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 \
                      /sys/module/tpd_setting/parameters/tpd_em_debounce_time1; do
                [ -e "${'$'}db" ] && zt_snap_write "${'$'}db" 1 && applied_count=${'$'}((applied_count + 1))
            done

            # 5. SoC Event-Driven Kernel Touch Boost (Zero Idle/Steady-State CPU Overhead)
            ${buildUsrtchEnableSnippet()}
            if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
                applied_count=${'$'}((applied_count + 1))
            fi
            if [ -e /proc/perfmgr/tchbst/kernel/tb_enable ] && [ -w /proc/perfmgr/tchbst/kernel/tb_enable ]; then
                zt_snap_write /proc/perfmgr/tchbst/kernel/tb_enable 1 && applied_count=${'$'}((applied_count + 1))
            fi
            ${buildDynamicPpmSysBoostSnippet(ORIG_PPM)}

            # Qualcomm Snapdragon CPU Input Boost & MSM Touchboost
            for qb in /sys/module/cpu_boost/parameters/input_boost_ms \
                      /sys/devices/system/cpu/cpu_boost/input_boost_ms; do
                [ -e "${'$'}qb" ] && zt_snap_write "${'$'}qb" 60 && applied_count=${'$'}((applied_count + 1))
            done
            for qflag in /sys/module/cpu_boost/parameters/sched_boost_on_input \
                         /sys/module/msm_performance/parameters/touchboost \
                         /sys/power/pbm/touchboost; do
                [ -e "${'$'}qflag" ] && zt_snap_write "${'$'}qflag" 1 && applied_count=${'$'}((applied_count + 1))
            done

            # 6. Sampling Maximize (strictly gated on Esports ON)
            $samplingBlock

            # 7. Surgical Input-Path Thread Priority ONLY (InputReader & InputDispatcher -> nice -20)
            # NEVER boosts android.anim*, system_server/RenderThread, or surfaceflinger worker/Mali threads!
            SAVE_NICE=0
            if [ ! -f "$ORIG_NICE" ]; then
                : > "$ORIG_NICE"
                chmod 600 "$ORIG_NICE" 2>/dev/null
                SAVE_NICE=1
            fi
            sys_pid=${'$'}(pidof system_server)
            if [ -n "${'$'}sys_pid" ] && [ -d "/proc/${'$'}sys_pid/task" ]; then
                for t in /proc/${'$'}sys_pid/task/*; do
                    comm=${'$'}(cat "${'$'}t/comm" 2>/dev/null)
                    case "${'$'}comm" in
                        InputReader*|InputDispatcher*)
                            tid=${'$'}(basename "${'$'}t")
                            cur_nice=${'$'}(awk -F') ' '{print ${'$'}2}' "${'$'}t/stat" 2>/dev/null | awk '{print ${'$'}17}')
                            if [ "${'$'}SAVE_NICE" = "1" ] && [ -n "${'$'}cur_nice" ]; then
                                printf '%s:%s:%s\n' "${'$'}tid" "${'$'}cur_nice" "${'$'}comm" >> "$ORIG_NICE"
                            fi
                            if [ -n "${'$'}cur_nice" ] && [ "${'$'}cur_nice" -gt -20 ] 2>/dev/null; then
                                zt_set_nice "${'$'}tid" -20 && applied_count=${'$'}((applied_count + 1))
                            fi
                            ;;
                    esac
                done
            fi

            # Mark ZoneTouch active flag for coordination with HudTouchSession & crash recovery
            echo 1 > "$ACTIVE_FLAG" 2>/dev/null
            chmod 644 "$ACTIVE_FLAG" 2>/dev/null
            echo "ZT_OK=${'$'}applied_count"
        """.trimIndent()
    }

    /** Builds the safe, snapshot-accurate restore shell command (zero hardcoded OEM defaults). */
    fun buildRestoreScript(): String = """
        ${setNiceHelper()}
        rm -f "$ACTIVE_FLAG" 2>/dev/null

        # 1. Restore ro.input.resampling
        if [ -f "$ORIG_RESAMP" ]; then
            rv=${'$'}(cat "$ORIG_RESAMP" 2>/dev/null | tr -d '\r\n')
            if [ "${'$'}rv" = "__UNSET__" ] || [ -z "${'$'}rv" ]; then
                ${GraphicsPipelineProbe.buildDeletePropCommand("ro.input.resampling")}
            else
                ${GraphicsPipelineProbe.buildSetPropCommand("ro.input.resampling", "\$rv", readOnlyProp = true)}
            fi
            rm -f "$ORIG_RESAMP" 2>/dev/null
        fi

        # 2. Restore vendor.perf.gestureFlingBoost.enable & lowercase sibling independently
        if [ -f "$ORIG_FLING_BOOST" ]; then
            fb_line=${'$'}(cat "$ORIG_FLING_BOOST" 2>/dev/null | head -n 1 | tr -d '\r\n')
            fb_camel=${'$'}{fb_line%%|*}
            fb_lower=${'$'}{fb_line#*|}
            if [ "${'$'}fb_camel" = "__UNSET__" ] || [ -z "${'$'}fb_camel" ]; then
                setprop vendor.perf.gestureFlingBoost.enable "" 2>/dev/null || true
            else
                setprop vendor.perf.gestureFlingBoost.enable "${'$'}fb_camel" 2>/dev/null || true
            fi
            if [ "${'$'}fb_lower" = "${'$'}fb_line" ]; then
                :
            elif [ "${'$'}fb_lower" = "__UNSET__" ] || [ -z "${'$'}fb_lower" ]; then
                setprop vendor.perf.gestureflingboost.enable "" 2>/dev/null || true
            else
                setprop vendor.perf.gestureflingboost.enable "${'$'}fb_lower" 2>/dev/null || true
            fi
            rm -f "$ORIG_FLING_BOOST" 2>/dev/null
        fi

        # 3. Restore Android settings from exact snapshot
        if [ -f "$ORIG_SETTINGS" ]; then
            while IFS='|' read -r ns key val; do
                [ -z "${'$'}ns" ] || [ -z "${'$'}key" ] && continue
                if [ "${'$'}val" = "__UNSET__" ] || [ -z "${'$'}val" ]; then
                    settings delete "${'$'}ns" "${'$'}key" 2>/dev/null
                else
                    settings put "${'$'}ns" "${'$'}key" "${'$'}val" 2>/dev/null
                fi
            done < "$ORIG_SETTINGS"
            rm -f "$ORIG_SETTINGS" 2>/dev/null
        fi

        # 4. Restore ONLY matching InputReader/InputDispatcher threads (comm check guards against PID reuse)
        if [ -f "$ORIG_NICE" ]; then
            while IFS=':' read -r tid nice_val saved_comm; do
                case "${'$'}tid" in ''|*[!0-9]*) continue ;; esac
                case "${'$'}nice_val" in ''|*[!0-9-]*) continue ;; esac
                if [ -d "/proc/${'$'}tid" ]; then
                    live_comm=${'$'}(cat "/proc/${'$'}tid/comm" 2>/dev/null)
                    if [ -z "${'$'}saved_comm" ] || [ "${'$'}live_comm" = "${'$'}saved_comm" ]; then
                        zt_set_nice "${'$'}tid" "${'$'}nice_val" || true
                    fi
                fi
            done < "$ORIG_NICE"
            rm -f "$ORIG_NICE" 2>/dev/null
        fi

        # 5. Restore all snapshotted kernel/digitizer nodes (respect active game / HudTouchSession flags)
        keep_game_mode=0
        if [ -f "$LYNX_ACTIVE_GAME_FLAG" ] || [ -f "$HUD_TOUCH_ACTIVE_FLAG" ]; then
            keep_game_mode=1
        fi
        if [ -f "$ORIG_NODES" ]; then
            while IFS='|' read -r node orig_val; do
                [ -z "${'$'}node" ] || [ -z "${'$'}orig_val" ] && continue
                if [ "${'$'}node" = "/proc/nvt_game_mode" ] && [ "${'$'}keep_game_mode" -eq 1 ]; then
                    continue
                fi
                if [ -e "${'$'}node" ] && [ -w "${'$'}node" ]; then
                    printf '%s\n' "${'$'}orig_val" > "${'$'}node" 2>/dev/null || true
                fi
            done < "$ORIG_NODES"
            rm -f "$ORIG_NODES" 2>/dev/null
        fi

        # 6. Restore MTK PerfMgr usrtch ONLY if HudTouchSession isn't still holding it
        if [ ! -f "$HUD_TOUCH_ACTIVE_FLAG" ]; then
            ${buildUsrtchRestoreSnippet()}
        fi

        # 7. Restore PPM policy ONLY if ZoneTouch originally flipped it ON
        if [ -f "$ORIG_PPM" ] && [ ! -f "$HUD_TOUCH_ACTIVE_FLAG" ]; then
            while IFS='|' read -r pid_id orig_state; do
                case "${'$'}pid_id" in ''|*[!0-9]*) continue ;; esac
                if [ -w /proc/ppm/policy_status ]; then
                    echo "${'$'}pid_id ${'$'}orig_state" > /proc/ppm/policy_status 2>/dev/null || true
                fi
            done < "$ORIG_PPM"
            rm -f "$ORIG_PPM" 2>/dev/null
        elif [ -f "$ORIG_PPM" ]; then
            rm -f "$ORIG_PPM" 2>/dev/null
        fi

        echo "ZT_RESTORED=1"
    """.trimIndent()

    /** Single fast shell probe reading real hardware IC, kernel boost, resampling & thread priorities. */
    fun buildProbeScript(): String = """
        echo "ROOT=1"
        [ -f "$ACTIVE_FLAG" ] && echo "ZT_FLAG=1" || echo "ZT_FLAG=0"
        if [ -e /proc/nvt_game_mode ]; then
            echo "NVT_PRESENT=1"
            echo "IC_LABEL=Novatek NT36672C"
            echo "GM_SUP=1"
            echo "GM_NODE=/proc/nvt_game_mode"
            ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | sed -n 's/.*game_mode=\([0-9]*\).*/\1/p')
            echo "GM_ACTIVE=${'$'}{ngm:-0}"
            echo "NVT_SPI=${'$'}(cat /proc/nvt_spi_speed 2>/dev/null | tr '\n' ' ')"
            echo "NVT_STATS=${'$'}(cat /proc/nvt_touch_stats 2>/dev/null | tr '\n' ' ')"
            [ -e /proc/nvt_irq_big_cores ] && echo "NVT_IRQ_BIG=${'$'}(cat /proc/nvt_irq_big_cores 2>/dev/null | tr -dc '0-9')"
        else
            echo "NVT_PRESENT=0"
            gm_node=""
            for node in /proc/touchpanel/game_switch_enable \
                        /proc/driver/touchpanel/game_switch_enable \
                        /sys/devices/platform/*novatek*/game_mode \
                        /sys/devices/platform/*goodix*/game_mode \
                        /sys/devices/platform/*focaltech*/game_mode \
                        /sys/devices/platform/tp_wake_switch/game_mode \
                        /sys/class/touch/touch_dev/touch_game_mode \
                        /sys/class/touch/touch_dev/game_mode \
                        /sys/devices/virtual/touch/touch_dev/game_mode \
                        /sys/class/touchscreen/game_quick_mode \
                        /proc/touchscreen/game_mode; do
                if [ -e "${'$'}node" ]; then
                    gm_node="${'$'}node"
                    break
                fi
            done
            if [ -n "${'$'}gm_node" ]; then
                echo "GM_SUP=1"
                echo "GM_NODE=${'$'}gm_node"
                echo "GM_ACTIVE=${'$'}(cat "${'$'}gm_node" 2>/dev/null | head -n 1 | tr -dc '0-9')"
                case "${'$'}gm_node" in
                    *goodix*) echo "IC_LABEL=Goodix Touch IC" ;;
                    *focaltech*) echo "IC_LABEL=FocalTech Touch IC" ;;
                    *novatek*) echo "IC_LABEL=Novatek Touch IC" ;;
                    *) echo "IC_LABEL=Digitizer Game Mode" ;;
                esac
            else
                echo "GM_SUP=0"
                echo "IC_LABEL=Universal Touchscreen"
            fi
        fi

        if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
            echo "USRTCH_PRESENT=1"
            u_raw=${'$'}(cat /proc/perfmgr/tchbst/user/usrtch 2>/dev/null)
            echo "USRTCH_EN=${'$'}(echo "${'$'}u_raw" | awk -F: '/^enable[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')"
            echo "USRTCH_EAS=${'$'}(echo "${'$'}u_raw" | awk -F: '/^eas_boost[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')"
            echo "USRTCH_OPP=${'$'}(echo "${'$'}u_raw" | awk -F: '/^touch_opp[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')"
        else
            echo "USRTCH_PRESENT=0"
        fi
        [ -e /proc/perfmgr/tchbst/kernel/tb_enable ] && echo "KTCH_EN=${'$'}(cat /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null | tr -dc '0-9')"

        if [ -e /sys/module/cpu_boost/parameters/input_boost_ms ]; then
            echo "QCOM_PRESENT=1"
            echo "QCOM_MS=${'$'}(cat /sys/module/cpu_boost/parameters/input_boost_ms 2>/dev/null | tr -dc '0-9')"
        elif [ -e /sys/devices/system/cpu/cpu_boost/input_boost_ms ]; then
            echo "QCOM_PRESENT=1"
            echo "QCOM_MS=${'$'}(cat /sys/devices/system/cpu/cpu_boost/input_boost_ms 2>/dev/null | tr -dc '0-9')"
        else
            echo "QCOM_PRESENT=0"
        fi

        RESAMP_SUP=0
        for lib in /system/lib64/libinput.so /system/lib/libinput.so /system/lib64/libinputflinger.so /system/lib/libinputflinger.so /vendor/lib64/libinput.so; do
            if [ -r "${'$'}lib" ] && grep -Fqa "ro.input.resampling" "${'$'}lib" 2>/dev/null; then
                RESAMP_SUP=1
                break
            fi
        done
        echo "RESAMP_SUP=${'$'}RESAMP_SUP"
        echo "RESAMP_VAL=${'$'}(getprop ro.input.resampling 2>/dev/null | tr -d '[:space:]')"
        echo "HIGH_POLL=${'$'}(settings get system high_touch_polling_rate_enable 2>/dev/null | tr -d '[:space:]')"
        echo "TOUCH_GM_SET=${'$'}(settings get system touch_game_mode 2>/dev/null | tr -d '[:space:]')"
        echo "TOUCH_HAL=${'$'}(getprop init.svc.vendor.touch-hal-1-0 2>/dev/null | tr -d '[:space:]')"

        sys_pid=${'$'}(pidof system_server)
        if [ -n "${'$'}sys_pid" ] && [ -d "/proc/${'$'}sys_pid/task" ]; then
            for t in /proc/${'$'}sys_pid/task/*; do
                comm=${'$'}(cat "${'$'}t/comm" 2>/dev/null)
                case "${'$'}comm" in
                    InputReader*)
                        echo "IR_NICE=${'$'}(awk -F') ' '{print ${'$'}2}' "${'$'}t/stat" 2>/dev/null | awk '{print ${'$'}17}')"
                        ;;
                    InputDispatcher*)
                        echo "ID_NICE=${'$'}(awk -F') ' '{print ${'$'}2}' "${'$'}t/stat" 2>/dev/null | awk '{print ${'$'}17}')"
                        ;;
                esac
            done
        fi
    """.trimIndent()

    internal fun parseProbeLines(lines: List<String>, hasRoot: Boolean = true): ZoneTouchHardwareState {
        if (!hasRoot) {
            return ZoneTouchHardwareState(probed = true, hasRoot = false)
        }
        val kv = HashMap<String, String>(lines.size)
        for (line in lines) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                kv[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        val spiRaw = kv["NVT_SPI"].orEmpty()
        val stats = kv["NVT_STATS"].orEmpty()
        val dtQuad = Regex("dt_us\\(last/avg/min/max\\)=(\\d+)/(\\d+)/\\d+/(\\d+)").find(stats)
        val dtTri = if (dtQuad == null) Regex("dt_us\\(last/min/max\\)=(\\d+)/\\d+/(\\d+)").find(stats) else null
        return ZoneTouchHardwareState(
            probed = true,
            hasRoot = true,
            touchIcLabel = kv["IC_LABEL"].orEmpty().ifBlank { "Universal Touchscreen" },
            nvtPresent = kv["NVT_PRESENT"] == "1",
            gameModeSupported = kv["GM_SUP"] == "1",
            gameModeActive = kv["GM_ACTIVE"]?.toIntOrNull()?.let { it > 0 } == true,
            gameModeNode = kv["GM_NODE"].orEmpty(),
            nvtSpiHz = Regex("spi_hz=(\\d+)").find(spiRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0,
            nvtSpiReqHz = Regex("req=(\\d+)").find(spiRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0,
            nvtHzAvg = Regex("hz_avg=([0-9]+(?:\\.[0-9]+)?)").find(stats)?.groupValues?.getOrNull(1).orEmpty(),
            nvtDtAvgUs = dtQuad?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0,
            nvtDtMaxUs = dtQuad?.groupValues?.getOrNull(3)?.toIntOrNull()
                ?: dtTri?.groupValues?.getOrNull(2)?.toIntOrNull()
                ?: 0,
            nvtSpiErrors = Regex("spi_err=(\\d+)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0,
            nvtCsumErrors = Regex("csum_err=(\\d+)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0,
            nvtIrqBigCores = kv["NVT_IRQ_BIG"]?.toIntOrNull()?.let { it > 0 },
            usrtchPresent = kv["USRTCH_PRESENT"] == "1",
            usrtchEnabled = kv["USRTCH_EN"] == "1",
            usrtchEasBoost = kv["USRTCH_EAS"]?.toIntOrNull() ?: -1,
            usrtchTouchOpp = kv["USRTCH_OPP"]?.toIntOrNull() ?: -1,
            ktchEnabled = kv["KTCH_EN"]?.toIntOrNull()?.let { it > 0 },
            qcomBoostPresent = kv["QCOM_PRESENT"] == "1",
            qcomInputBoostMs = kv["QCOM_MS"]?.toIntOrNull() ?: 0,
            resamplingSupported = kv["RESAMP_SUP"] == "1",
            resamplingValue = kv["RESAMP_VAL"].orEmpty(),
            highPollingSetting = kv["HIGH_POLL"] == "1",
            touchGameSetting = kv["TOUCH_GM_SET"] == "1",
            lineageTouchHal = kv["TOUCH_HAL"].equals("running", ignoreCase = true),
            inputReaderNice = kv["IR_NICE"]?.toIntOrNull(),
            inputDispatcherNice = kv["ID_NICE"]?.toIntOrNull(),
            zoneTouchFlagActive = kv["ZT_FLAG"] == "1"
        )
    }

    private fun isRootAvailable(): Boolean = runCatching { Shell.getShell().isRoot }.getOrDefault(false)

    suspend fun probe(): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) {
            return@withContext ZoneTouchHardwareState(probed = true, hasRoot = false)
        }
        val lines = runCatching { Shell.cmd(buildProbeScript()).exec().out }.getOrDefault(emptyList())
        parseProbeLines(lines, hasRoot = true)
    }

    suspend fun apply(esports: Boolean, sampling: Boolean): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        val gen = applyGen.incrementAndGet()
        mutex.withLock {
            if (!isRootAvailable()) {
                return@withLock ZoneTouchHardwareState(probed = true, hasRoot = false, lastApplyOk = false)
            }
            if (gen != applyGen.get()) {
                return@withLock probe()
            }
            val script = buildApplyScript(esports = esports, sampling = esports && sampling)
            val res = runCatching { Shell.cmd(script).exec() }.getOrNull()
            val ok = res?.isSuccess == true && res.out.any { it.startsWith("ZT_OK=") || it.startsWith("ZT_RESTORED=") }
            val nodeCount = res?.out
                ?.firstOrNull { it.startsWith("ZT_OK=") }
                ?.substringAfter("ZT_OK=")
                ?.trim()
                ?.toIntOrNull()
                ?: 0
            val probed = probe()
            probed.copy(lastApplyOk = ok, activeNodeCount = nodeCount)
        }
    }

    suspend fun restore(): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        applyGen.incrementAndGet()
        mutex.withLock { restoreLocked() }
    }

    /** Blocking restore safe for `Service.onDestroy()` / `release()` teardown paths. */
    fun restoreSyncBlocking() {
        applyGen.incrementAndGet()
        if (!isRootAvailable()) return
        runCatching { Shell.cmd(buildRestoreScript()).exec() }
    }

    fun hasOrphanedActiveState(): Boolean {
        if (!isRootAvailable()) return false
        return runCatching {
            Shell.cmd(
                "[ -f \"$ACTIVE_FLAG\" ] || [ -f \"$ORIG_NODES\" ] || [ -f \"$ORIG_NICE\" ] || [ -f \"$ORIG_RESAMP\" ] || [ -f \"$ORIG_SETTINGS\" ]"
            ).exec().isSuccess
        }.getOrDefault(false)
    }

    private fun restoreLocked(): ZoneTouchHardwareState {
        if (!isRootAvailable()) {
            return ZoneTouchHardwareState(probed = true, hasRoot = false)
        }
        val res = runCatching { Shell.cmd(buildRestoreScript()).exec() }.getOrNull()
        val ok = res?.isSuccess == true && res.out.any { it.startsWith("ZT_RESTORED=") }
        val lines = runCatching { Shell.cmd(buildProbeScript()).exec().out }.getOrDefault(emptyList())
        return parseProbeLines(lines, hasRoot = true).copy(lastApplyOk = ok, activeNodeCount = 0)
    }
}
