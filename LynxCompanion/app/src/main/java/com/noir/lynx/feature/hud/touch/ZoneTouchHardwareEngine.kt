package com.noir.lynx.feature.hud.touch

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.noir.lynx.hardware.GraphicsPipelineProbe
import com.topjohnwu.superuser.Shell
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Tuning profile modelled after Infinix Game Booster (XArena):
 * - [tapBoostLevel]: 0 = Standar (bawaan kernel), 1 = Responsif, 2 = Esports (pulse big core & usrtch max)
 * - [swipeGainLevel]: -1 = biarkan bawaan IC, 0..12 = pengali pergeseran mikro `/proc/nvt_micro_gain` (1.0x..7.0x)
 * - [microAccuracyLevel]: -1 = biarkan bawaan IC, 0 = Mentah 1:1 (0x00), 1 = Seimbang (0x01), 2 = Stabil (0x02)
 * - [edgeGuardPx]: -1 = biarkan bawaan IC, 0..240 px = kunci tepi layar `/proc/nvt_edge_guard`
 */
data class ZoneTouchProfile(
    val tapBoostLevel: Int = 2,
    val swipeGainLevel: Int = -1,
    val microAccuracyLevel: Int = 0,
    val edgeGuardPx: Int = -1
) {
    fun normalized(): ZoneTouchProfile = ZoneTouchProfile(
        tapBoostLevel = tapBoostLevel.coerceIn(0, 2),
        swipeGainLevel = if (swipeGainLevel < 0) -1 else swipeGainLevel.coerceIn(0, 12),
        microAccuracyLevel = if (microAccuracyLevel < 0) -1 else microAccuracyLevel.coerceIn(0, 3),
        edgeGuardPx = if (edgeGuardPx < 0) -1 else edgeGuardPx.coerceIn(0, 240)
    )

    companion object {
        fun swipeGainLabel(level: Int): String {
            if (level < 0) return "Bawaan"
            val tenths = 10 + level.coerceIn(0, 12) * 5
            return "${tenths / 10}.${tenths % 10}×"
        }

        fun tapBoostLabel(level: Int): String = when (level.coerceIn(0, 2)) {
            0 -> "Standar"
            1 -> "Responsif"
            else -> "Esports"
        }

        fun microAccuracyLabel(level: Int): String = when (level) {
            -1 -> "Bawaan"
            0 -> "Mentah 1:1"
            1 -> "Seimbang"
            else -> "Stabil"
        }
    }
}

/**
 * Ground-truth hardware & input pipeline snapshot for "Zona Sentuh & Respons".
 * Distinguishes clearly between parameters actively changed by Lynx, parameters already enabled
 * by ROM/kernel, parameters locked by kernel, and unsupported hardware features.
 */
data class ZoneTouchHardwareState(
    val probed: Boolean = false,
    val hasRoot: Boolean = false,
    val touchIcLabel: String = "",
    val nvtPresent: Boolean = false,
    val nvtCompatMode: Boolean = false,
    val gameModeSupported: Boolean = false,
    val gameModeActive: Boolean = false,
    val gameModeNode: String = "",
    val tapThresholdSupported: Boolean = false,
    val swipeGainSupported: Boolean = false,
    val swipeGainLevel: Int = -1,
    val edgeGuardSupported: Boolean = false,
    val edgeGuardPx: Int = -1,
    val microFilterSupported: Boolean = false,
    val nvtJitterLevel: Int = -1,
    val nvtSmoothLevel: Int = -1,
    val nvtHopFixActive: Boolean = false,
    val nvtSpiHz: Int = 0,
    val nvtSpiReqHz: Int = 0,
    val spiBoostSupported: Boolean? = null,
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
    val usrtchDurationMs: Int = 0,
    val tbFreqSupported: Boolean = false,
    val tbFreqHz: Int = 0,
    val bigMaxFreqHz: Int = 0,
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
    val displayRefreshHz: Int = 0,
    val displayRenderHz: Int = 0,
    val displayMaxRefreshHz: Int = 0,
    val zoneTouchFlagActive: Boolean = false,
    val lastApplyOk: Boolean? = null,
    val activeNodeCount: Int = 0,
    val changedNodeCount: Int = 0,
    val alreadyActiveCount: Int = 0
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
        get() = (usrtchPresent && usrtchEnabled && usrtchEasBoost >= 90 && usrtchTouchOpp <= 1) ||
            (qcomBoostPresent && qcomInputBoostMs > 0) ||
            (ktchEnabled == true && usrtchPresent && usrtchEnabled)

    val driverHzDouble: Double?
        get() = nvtHzAvg.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    val shortKernelLabel: String
        get() = when {
            usrtchPresent && usrtchEnabled -> buildString {
                append("MTK eas=$usrtchEasBoost opp=$usrtchTouchOpp")
                if (tbFreqHz > 0) append(" · ${tbFreqHz / 1000} MHz")
            }
            usrtchPresent -> "MTK PerfMgr nonaktif"
            qcomBoostPresent && qcomInputBoostMs > 0 -> "QCOM boost ${qcomInputBoostMs}ms"
            qcomBoostPresent -> "QCOM input boost nonaktif"
            ktchEnabled == true -> "MTK KTCH aktif"
            else -> "Standar Android"
        }

    val honestSpiLabel: String
        get() = when {
            !nvtPresent -> "Tidak diekspos driver"
            spiBoostSupported == false -> "Dikunci kernel ${(nvtSpiHz / 1_000_000.0).let { String.format(java.util.Locale.US, "%.1f", it) }} MHz (Tidak Support)"
            nvtSpiHz >= 12_000_000 -> "${String.format(java.util.Locale.US, "%.1f", nvtSpiHz / 1_000_000.0)} MHz (Aktif)"
            nvtSpiHz > 0 -> "${String.format(java.util.Locale.US, "%.1f", nvtSpiHz / 1_000_000.0)} MHz (Bawaan)"
            else -> "Tidak terbaca"
        }
}

/**
 * Single Source of Truth for gaming touch hardware tuning, live probing, and snapshot restoration.
 *
 * Design guarantees:
 * 1. Zero steady-state game overhead (event-driven kernel/IC flags + one-shot apply; 0 polling threads).
 * 2. Honest capability reporting: never fakes `pointer_speed`, never hides kernel-locked SPI clocks,
 *    and separates newly changed parameters (`ZT_CHANGED`) from ROM/kernel defaults (`ZT_ALREADY`).
 * 3. Surgical thread priority: ONLY `InputReader*` and `InputDispatcher*` inside `system_server`
 *    get `nice -20`. Never touches `android.anim*`, `system_server/RenderThread`, or `surfaceflinger`
 *    workers (`TracingMuxer`, `RegionSampling`, `mali-utility-wo`, etc.).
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
    const val ORIG_NVT_FILTER = "/dev/lynx_zt_orig_nvt_filter"
    const val ORIG_REFRESH = "/dev/lynx_zt_orig_refresh"
    const val SPI_LOCKED_FLAG = "/dev/lynx_zt_spi_locked"
    const val HUD_TOUCH_ACTIVE_FLAG = "/data/adb/lynx/hud_touch_active"
    const val LYNX_ACTIVE_GAME_FLAG = "/dev/lynx_active_game"

    /** Safe SPI ceiling for NT36672C (higher clocks risk flex noise / fw_ver=0xFF). */
    const val MAX_SAFE_NVT_SPI_HZ = 15_000_000

    private val mutex = Mutex()
    private val applyGen = AtomicLong(0L)

    /** Display refresh triple: (physical panel mode Hz, SurfaceFlinger render Hz, max supported panel Hz). */
    data class DisplayRefreshInfo(val panelHz: Int, val renderHz: Int, val maxHz: Int)

    /** Reads physical panel mode Hz (`display.mode.refreshRate`) separately from `renderFrameRate` (`display.refreshRate`). */
    fun readDisplayRefreshInfo(context: Context): DisplayRefreshInfo = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return@runCatching DisplayRefreshInfo(0, 0, 0)
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching DisplayRefreshInfo(0, 0, 0)
        val renderHz = display.refreshRate.roundToInt()
        val panelHz = if (Build.VERSION.SDK_INT >= 23) display.mode.refreshRate.roundToInt() else renderHz
        val maxHz = if (Build.VERSION.SDK_INT >= 23) {
            display.supportedModes.maxOfOrNull { it.refreshRate.roundToInt() } ?: panelHz
        } else panelHz
        DisplayRefreshInfo(panelHz = panelHz, renderHz = renderHz, maxHz = maxHz)
    }.getOrDefault(DisplayRefreshInfo(0, 0, 0))

    private fun snapshotAndWriteHelper(): String = """
        zt_snap_write() {
            local node="${'$'}1"
            local target="${'$'}2"
            [ -e "${'$'}node" ] && [ -w "${'$'}node" ] || return 2
            local cur
            cur=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -d '\r')
            if [ "${'$'}cur" = "${'$'}target" ]; then
                return 3
            fi
            if ! grep -Fq "${'$'}node|" "$ORIG_NODES" 2>/dev/null && [ -n "${'$'}cur" ]; then
                printf '%s|%s\n' "${'$'}node" "${'$'}cur" >> "$ORIG_NODES"
            fi
            printf '%s\n' "${'$'}target" > "${'$'}node" 2>/dev/null || return 1
            local after
            after=${'$'}(cat "${'$'}node" 2>/dev/null | head -n 1 | tr -d '\r')
            [ "${'$'}after" = "${'$'}target" ] && return 0 || return 1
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
                orig_dur=${'$'}(awk -F: '/^duration\(ns\)[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}' "$ORIG_USRTCH" 2>/dev/null | tr -dc '0-9')
                echo "eas_boost ${'$'}{orig_eas:-80}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "touch_opp ${'$'}{orig_opp:-2}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "deboost_when_render ${'$'}{orig_deb:-0}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                [ -n "${'$'}orig_dur" ] && echo "duration ${'$'}orig_dur" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                echo "enable ${'$'}{orig_en:-1}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
                rm -f "$ORIG_USRTCH" 2>/dev/null
            fi
        fi
    """.trimIndent()

    /** Shared shell snippet that snapshots and configures MTK PerfMgr `usrtch`. */
    fun buildUsrtchEnableSnippet(easBoost: Int = 100, touchOpp: Int = 0, durationNs: Long = 300_000_000L): String = """
        if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
            if [ ! -f "$ORIG_USRTCH" ]; then
                cat /proc/perfmgr/tchbst/user/usrtch 2>/dev/null > "$ORIG_USRTCH"
                chmod 600 "$ORIG_USRTCH" 2>/dev/null
            fi
            echo "enable 1" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "eas_boost ${easBoost.coerceIn(0, 100)}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "touch_opp ${touchOpp.coerceIn(0, 15)}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
            echo "duration ${durationNs.coerceIn(50_000_000L, 1_000_000_000L)}" > /proc/perfmgr/tchbst/user/usrtch 2>/dev/null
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

    private fun setNiceHelper(): String = """
        zt_set_nice() {
            local tid="${'$'}1"
            local target="${'$'}2"
            [ -r "/proc/${'$'}tid/stat" ] || return 1
            local cur
            cur=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
            case "${'$'}cur" in ''|*[!0-9-]*) return 1 ;; esac
            [ "${'$'}cur" -eq "${'$'}target" ] && return 3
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

    private fun nvtFilterHelper(): String = """
        zt_nvt_send_filter() {
            local sub="${'$'}1"
            local val="${'$'}2"
            [ -w /proc/nvt_touch_cmd ] || return 1
            local tries=0
            while [ "${'$'}tries" -lt 6 ]; do
                local st qos last
                st=${'$'}(head -n 1 /proc/nvt_touch_stats 2>/dev/null)
                qos=${'$'}(echo "${'$'}st" | sed -n 's/.*qos=\([0-9]*\).*/\1/p')
                if [ "${'$'}{qos:-0}" -eq 0 ]; then
                    echo "0x7F ${'$'}sub ${'$'}val" > /proc/nvt_touch_cmd 2>/dev/null
                    sleep 0.04
                    last=${'$'}(tail -n 1 /proc/nvt_touch_stats 2>/dev/null)
                    echo "${'$'}last" | grep -q "ret=0" && return 0
                fi
                tries=${'$'}((tries + 1))
                sleep 0.08
            done
            return 1
        }
    """.trimIndent()

    /** Builds the idempotent, snapshot-backed shell command to engage gaming touch mode. */
    fun buildApplyScript(
        esports: Boolean,
        sampling: Boolean,
        profile: ZoneTouchProfile = ZoneTouchProfile(),
        boostDisplayHz: Int = 0
    ): String {
        if (!esports) return buildRestoreScript()
        val p = profile.normalized()
        val effectiveSampling = sampling
        val setRawResampCmd = GraphicsPipelineProbe.buildSetPropCommand(
            key = "ro.input.resampling",
            value = "false",
            readOnlyProp = true
        )

        val easVal: Int
        val oppVal: Int
        val durNs: Long
        val qcomBoostMs: Int
        val tbPct: Int
        when (p.tapBoostLevel) {
            0 -> { easVal = 80; oppVal = 2; durNs = 200_000_000L; qcomBoostMs = 0; tbPct = 0 }
            1 -> { easVal = 90; oppVal = 1; durNs = 250_000_000L; qcomBoostMs = 40; tbPct = 75 }
            else -> { easVal = 100; oppVal = 0; durNs = 300_000_000L; qcomBoostMs = 60; tbPct = 90 }
        }

        val swipeGainBlock = if (p.swipeGainLevel >= 0) {
            """
            if [ -e /proc/nvt_micro_gain ] && [ -w /proc/nvt_micro_gain ]; then
                zt_snap_write /proc/nvt_micro_gain ${p.swipeGainLevel}
                rc=${'$'}?
                if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
            fi
            """.trimIndent()
        } else ""

        val edgeGuardBlock = if (p.edgeGuardPx >= 0) {
            """
            if [ -e /proc/nvt_edge_guard ] && [ -w /proc/nvt_edge_guard ]; then
                zt_snap_write /proc/nvt_edge_guard ${p.edgeGuardPx}
                rc=${'$'}?
                if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
            fi
            """.trimIndent()
        } else ""

        val microFilterBlock = if (p.microAccuracyLevel >= 0) {
            val hexVal = String.format(java.util.Locale.US, "0x%02X", p.microAccuracyLevel)
            val hexBare = String.format(java.util.Locale.US, "%02X", p.microAccuracyLevel)
            """
            if [ -e /proc/nvt_touch_cmd ] && [ -w /proc/nvt_touch_cmd ] && [ -r /proc/nvt_touch_stats ]; then
                cur_stats=${'$'}(head -n 1 /proc/nvt_touch_stats 2>/dev/null)
                cur_compat=${'$'}(echo "${'$'}cur_stats" | sed -n 's/.*compat=\([0-9]*\).*/\1/p')
                if [ "${'$'}{cur_compat:-0}" -eq 0 ]; then
                    cur_jit=${'$'}(echo "${'$'}cur_stats" | sed -n 's/.*jitter=[0-9]*(0x\([0-9A-Fa-f]*\)).*/\1/p' | tr 'a-f' 'A-F')
                    cur_sm=${'$'}(echo "${'$'}cur_stats" | sed -n 's/.*smooth=[0-9]*(0x\([0-9A-Fa-f]*\)).*/\1/p' | tr 'a-f' 'A-F')
                    if [ ! -f "$ORIG_NVT_FILTER" ] && [ -n "${'$'}cur_jit" ] && [ -n "${'$'}cur_sm" ]; then
                        printf '0x%s|0x%s\n' "${'$'}cur_jit" "${'$'}cur_sm" > "$ORIG_NVT_FILTER"
                        chmod 600 "$ORIG_NVT_FILTER" 2>/dev/null
                    fi
                    want_hex="$hexBare"
                    if [ "${'$'}cur_jit" != "${'$'}want_hex" ]; then
                        zt_nvt_send_filter 0x0C $hexVal && changed_count=${'$'}((changed_count + 1)) || true
                    else
                        already_count=${'$'}((already_count + 1))
                    fi
                    if [ "${'$'}cur_sm" != "${'$'}want_hex" ]; then
                        zt_nvt_send_filter 0x0D $hexVal && changed_count=${'$'}((changed_count + 1)) || true
                    else
                        already_count=${'$'}((already_count + 1))
                    fi
                fi
            fi
            """.trimIndent()
        } else ""

        val refreshBlock = if (boostDisplayHz >= 60) {
            val hzF = "${boostDisplayHz}.0"
            """
            # Temporary session refresh-rate lock so display-synced touch ICs (e.g. NT36672C) reach full Hz
            if [ ! -f "$ORIG_REFRESH" ]; then
                : > "$ORIG_REFRESH"
                for rpair in system:min_refresh_rate system:peak_refresh_rate system:user_refresh_rate global:min_refresh_rate global:peak_refresh_rate; do
                    rns="${'$'}{rpair%%:*}"
                    rk="${'$'}{rpair#*:}"
                    rov=${'$'}(settings get "${'$'}rns" "${'$'}rk" 2>/dev/null | tr -d '\r\n')
                    [ "${'$'}rov" = "null" ] || [ -z "${'$'}rov" ] && rov="__UNSET__"
                    printf '%s|%s|%s\n' "${'$'}rns" "${'$'}rk" "${'$'}rov" >> "$ORIG_REFRESH"
                done
                chmod 600 "$ORIG_REFRESH" 2>/dev/null
            fi
            cur_peak=${'$'}(settings get system peak_refresh_rate 2>/dev/null | tr -d '\r\n')
            cur_min=${'$'}(settings get system min_refresh_rate 2>/dev/null | tr -d '\r\n')
            if [ "${'$'}cur_peak" != "$hzF" ] || [ "${'$'}cur_min" != "$hzF" ]; then
                settings put system min_refresh_rate "$hzF" 2>/dev/null
                settings put system peak_refresh_rate "$hzF" 2>/dev/null
                settings put system user_refresh_rate "$boostDisplayHz" 2>/dev/null
                settings put global min_refresh_rate "$hzF" 2>/dev/null
                settings put global peak_refresh_rate "$hzF" 2>/dev/null
                changed_count=${'$'}((changed_count + 1))
            else
                already_count=${'$'}((already_count + 1))
            fi
            """.trimIndent()
        } else {
            """
            if [ -f "$ORIG_REFRESH" ]; then
                while IFS='|' read -r rns rk rval; do
                    [ -z "${'$'}rns" ] || [ -z "${'$'}rk" ] && continue
                    if [ "${'$'}rval" = "__UNSET__" ] || [ -z "${'$'}rval" ]; then
                        settings delete "${'$'}rns" "${'$'}rk" </dev/null 2>/dev/null
                    else
                        settings put "${'$'}rns" "${'$'}rk" "${'$'}rval" </dev/null 2>/dev/null
                    fi
                done < "$ORIG_REFRESH"
                rm -f "$ORIG_REFRESH" 2>/dev/null
            fi
            """.trimIndent()
        }

        val tbFreqBlock = if (tbPct > 0) {
            """
            # Dynamically choose ~${tbPct}% of BIG-cluster OPP table for event-driven touch pulse (0 idle heat!)
            if [ -e /proc/perfmgr/tchbst/kernel/tb_freq ] && [ -w /proc/perfmgr/tchbst/kernel/tb_freq ]; then
                best_max=0
                best_pol=""
                for pdir in /sys/devices/system/cpu/cpufreq/policy*; do
                    [ -r "${'$'}pdir/cpuinfo_max_freq" ] || continue
                    mf=${'$'}(cat "${'$'}pdir/cpuinfo_max_freq" 2>/dev/null | tr -dc '0-9')
                    if [ "${'$'}{mf:-0}" -gt "${'$'}best_max" ]; then
                        best_max="${'$'}mf"
                        best_pol="${'$'}pdir"
                    fi
                done
                if [ -n "${'$'}best_pol" ] && [ -r "${'$'}best_pol/scaling_available_frequencies" ]; then
                    goal=${'$'}((best_max * $tbPct / 100))
                    pick=""
                    for f in ${'$'}(cat "${'$'}best_pol/scaling_available_frequencies" 2>/dev/null); do
                        if [ "${'$'}f" -le "${'$'}goal" ] && [ "${'$'}f" -gt "${'$'}{pick:-0}" ]; then
                            pick="${'$'}f"
                        fi
                    done
                    if [ -n "${'$'}pick" ] && [ "${'$'}pick" -gt 0 ]; then
                        zt_snap_write /proc/perfmgr/tchbst/kernel/tb_freq "${'$'}pick"
                        rc=${'$'}?
                        if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                    fi
                fi
            fi
            """.trimIndent()
        } else ""

        val samplingBlock = if (effectiveSampling) {
            """
            # Sampling Rate & Bus Clock Maximize (verified by readback — flags kernel-locked SPI honestly!)
            zt_snap_write /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 4
            rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
            zt_snap_write /proc/touch_report_rate 240
            rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
            for bnode in /sys/devices/virtual/touch/touch_dev/bump_sample_rate \
                         /sys/class/touch/touch_dev/bump_sample_rate; do
                if [ -e "${'$'}bnode" ]; then
                    zt_snap_write "${'$'}bnode" 1
                    rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                fi
            done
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
                    after_spi=${'$'}(cat /proc/nvt_spi_speed 2>/dev/null | sed -n 's/.*spi_hz=\([0-9]*\).*/\1/p')
                    after_stats=${'$'}(cat /proc/nvt_touch_stats 2>/dev/null)
                    after_err=${'$'}(echo "${'$'}after_stats" | sed -n 's/.*spi_err=\([0-9]*\).*/\1/p')
                    after_fw=${'$'}(echo "${'$'}after_stats" | sed -n 's/.*fw_ver=\(0x[0-9A-Fa-f]*\).*/\1/p')
                    if [ "${'$'}{after_err:-0}" -gt 0 ] || [ "${'$'}after_fw" = "0xFF" ] || [ "${'$'}after_fw" = "0xff" ]; then
                        echo "${'$'}cur_spi" > /proc/nvt_spi_speed 2>/dev/null
                        echo 1 > "$SPI_LOCKED_FLAG" 2>/dev/null
                        echo "ZT_SPI_LOCKED=1"
                    elif [ "${'$'}{after_spi:-0}" -le "${'$'}{cur_spi:-0}" ]; then
                        echo 1 > "$SPI_LOCKED_FLAG" 2>/dev/null
                        echo "ZT_SPI_LOCKED=1"
                    else
                        rm -f "$SPI_LOCKED_FLAG" 2>/dev/null
                        changed_count=${'$'}((changed_count + 1))
                    fi
                elif [ "${'$'}{cur_spi:-0}" -ge 12000000 ]; then
                    rm -f "$SPI_LOCKED_FLAG" 2>/dev/null
                    already_count=${'$'}((already_count + 1))
                fi
            fi
            """.trimIndent()
        } else {
            """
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
            ${nvtFilterHelper()}
            changed_count=0
            already_count=0

            # 1. Raw Zero-Interpolation Input (ro.input.resampling=false removes VSYNC prediction delay)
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
                    after_resamp=${'$'}(getprop ro.input.resampling 2>/dev/null | tr -d '[:space:]')
                    if [ "${'$'}after_resamp" = "false" ] || [ "${'$'}after_resamp" = "0" ]; then
                        changed_count=${'$'}((changed_count + 1))
                    fi
                else
                    already_count=${'$'}((already_count + 1))
                fi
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
                    settings put "${'$'}ns" "${'$'}k" 1 2>/dev/null && changed_count=${'$'}((changed_count + 1))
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
                cur_ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | sed -n 's/.*game_mode=\([0-9]*\).*/\1/p')
                [ -z "${'$'}cur_ngm" ] && cur_ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | tr -dc '0-9' | head -c 1)
                if ! grep -Fq "/proc/nvt_game_mode|" "$ORIG_NODES" 2>/dev/null; then
                    printf '%s|%s\n' "/proc/nvt_game_mode" "${'$'}{cur_ngm:-0}" >> "$ORIG_NODES"
                fi
                if [ "${'$'}{cur_ngm:-0}" != "1" ]; then
                    echo 1 > /proc/nvt_game_mode 2>/dev/null
                    after_ngm=${'$'}(cat /proc/nvt_game_mode 2>/dev/null | sed -n 's/.*game_mode=\([0-9]*\).*/\1/p')
                    [ "${'$'}after_ngm" = "1" ] && changed_count=${'$'}((changed_count + 1))
                else
                    already_count=${'$'}((already_count + 1))
                fi
            fi
            if [ -e /proc/nvt_irq_big_cores ] && [ -w /proc/nvt_irq_big_cores ]; then
                zt_snap_write /proc/nvt_irq_big_cores 1
                rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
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
                if [ -e "${'$'}node" ]; then
                    zt_snap_write "${'$'}node" 1
                    rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                fi
            done

            # 4. Infinix-style Real Touch Controls: Swipe Gain, Edge Guard, Micro-Control IC Filters & Optional Temp Max Hz
            $swipeGainBlock
            $edgeGuardBlock
            $microFilterBlock
            $refreshBlock

            # 5. Touch Driver Anti-Debounce
            for db in /sys/module/tpd_setting/parameters/tpd_em_debounce_time \
                      /sys/module/tpd_setting/parameters/tpd_em_debounce_time0 \
                      /sys/module/tpd_setting/parameters/tpd_em_debounce_time1; do
                if [ -e "${'$'}db" ]; then
                    zt_snap_write "${'$'}db" 1
                    rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                fi
            done

            # 6. SoC Event-Driven Kernel Touch Boost (MTK usrtch + dynamic BIG-core tb_freq pulse)
            if [ -f /proc/perfmgr/tchbst/user/usrtch ]; then
                u_before=${'$'}(cat /proc/perfmgr/tchbst/user/usrtch 2>/dev/null)
                u_beas=${'$'}(echo "${'$'}u_before" | awk -F: '/^eas_boost[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')
                u_bopp=${'$'}(echo "${'$'}u_before" | awk -F: '/^touch_opp[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')
                ${buildUsrtchEnableSnippet(easVal, oppVal, durNs)}
                u_after=${'$'}(cat /proc/perfmgr/tchbst/user/usrtch 2>/dev/null)
                u_aeas=${'$'}(echo "${'$'}u_after" | awk -F: '/^eas_boost[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')
                u_aopp=${'$'}(echo "${'$'}u_after" | awk -F: '/^touch_opp[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')
                if [ "${'$'}u_aeas" != "${'$'}u_beas" ] || [ "${'$'}u_aopp" != "${'$'}u_bopp" ]; then
                    changed_count=${'$'}((changed_count + 1))
                else
                    already_count=${'$'}((already_count + 1))
                fi
            fi
            $tbFreqBlock
            if [ -e /proc/perfmgr/tchbst/kernel/tb_enable ] && [ -w /proc/perfmgr/tchbst/kernel/tb_enable ]; then
                zt_snap_write /proc/perfmgr/tchbst/kernel/tb_enable 1
                rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
            fi
            ${buildDynamicPpmSysBoostSnippet(ORIG_PPM)}

            # Qualcomm Snapdragon CPU Input Boost & MSM Touchboost
            for qb in /sys/module/cpu_boost/parameters/input_boost_ms \
                      /sys/devices/system/cpu/cpu_boost/input_boost_ms; do
                if [ -e "${'$'}qb" ]; then
                    zt_snap_write "${'$'}qb" $qcomBoostMs
                    rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                fi
            done
            for qflag in /sys/module/cpu_boost/parameters/sched_boost_on_input \
                         /sys/module/msm_performance/parameters/touchboost \
                         /sys/power/pbm/touchboost; do
                if [ -e "${'$'}qflag" ]; then
                    zt_snap_write "${'$'}qflag" ${if (qcomBoostMs > 0) 1 else 0}
                    rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                fi
            done

            # 7. Sampling Maximize (strictly gated on Esports ON)
            $samplingBlock

            # 8. Surgical Input-Path Thread Priority ONLY (InputReader & InputDispatcher -> nice -20)
            SAVE_NICE=0
            if [ ! -f "$ORIG_NICE" ]; then
                : > "$ORIG_NICE"
                chmod 600 "$ORIG_NICE" 2>/dev/null
                SAVE_NICE=1
            fi
            sys_pid=${'$'}(pidof system_server)
            if [ -n "${'$'}sys_pid" ] && [ -d "/proc/${'$'}sys_pid/task" ]; then
                grep -s -E "^(InputReader|InputDispatcher)" /proc/${'$'}sys_pid/task/*/comm 2>/dev/null | while IFS=: read -r cpath comm; do
                    tid=${'$'}(basename "${'$'}(dirname "${'$'}cpath")")
                    cur_nice=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}sys_pid/task/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
                    if [ "${'$'}SAVE_NICE" = "1" ] && [ -n "${'$'}cur_nice" ]; then
                        printf '%s:%s:%s\n' "${'$'}tid" "${'$'}cur_nice" "${'$'}comm" >> "$ORIG_NICE"
                    fi
                    if [ -n "${'$'}cur_nice" ] && [ "${'$'}cur_nice" -gt -20 ] 2>/dev/null; then
                        zt_set_nice "${'$'}tid" -20
                        rc=${'$'}?; if [ "${'$'}rc" -eq 0 ]; then changed_count=${'$'}((changed_count + 1)); elif [ "${'$'}rc" -eq 3 ]; then already_count=${'$'}((already_count + 1)); fi
                    elif [ -n "${'$'}cur_nice" ]; then
                        already_count=${'$'}((already_count + 1))
                    fi
                done
            fi

            echo 1 > "$ACTIVE_FLAG" 2>/dev/null
            chmod 644 "$ACTIVE_FLAG" 2>/dev/null
            total_ok=${'$'}((changed_count + already_count))
            echo "ZT_CHANGED=${'$'}changed_count"
            echo "ZT_ALREADY=${'$'}already_count"
            echo "ZT_OK=${'$'}total_ok"
        """.trimIndent()
    }

    /** Builds the safe, snapshot-accurate restore shell command (zero hardcoded OEM defaults). */
    fun buildRestoreScript(): String = """
        ${setNiceHelper()}
        ${nvtFilterHelper()}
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
            fb_camel=""
            fb_lower=""
            IFS='|' read -r fb_camel fb_lower < "$ORIG_FLING_BOOST" 2>/dev/null || true
            fb_camel=${'$'}(printf '%s' "${'$'}fb_camel" | tr -d '\r\n')
            fb_lower=${'$'}(printf '%s' "${'$'}fb_lower" | tr -d '\r\n')
            if [ "${'$'}fb_camel" = "__UNSET__" ] || [ -z "${'$'}fb_camel" ]; then
                setprop vendor.perf.gestureFlingBoost.enable "" 2>/dev/null || true
            else
                setprop vendor.perf.gestureFlingBoost.enable "${'$'}fb_camel" 2>/dev/null || true
            fi
            if [ "${'$'}fb_lower" = "__UNSET__" ] || [ -z "${'$'}fb_lower" ]; then
                setprop vendor.perf.gestureflingboost.enable "" 2>/dev/null || true
            else
                setprop vendor.perf.gestureflingboost.enable "${'$'}fb_lower" 2>/dev/null || true
            fi
            rm -f "$ORIG_FLING_BOOST" 2>/dev/null
        fi

        # 3. Restore Android settings from exact snapshot (</dev/null prevents cmd settings stdin Binder error)
        if [ -f "$ORIG_SETTINGS" ]; then
            while IFS='|' read -r ns key val; do
                [ -z "${'$'}ns" ] || [ -z "${'$'}key" ] && continue
                if [ "${'$'}val" = "__UNSET__" ] || [ -z "${'$'}val" ]; then
                    settings delete "${'$'}ns" "${'$'}key" </dev/null 2>/dev/null
                else
                    settings put "${'$'}ns" "${'$'}key" "${'$'}val" </dev/null 2>/dev/null
                fi
            done < "$ORIG_SETTINGS"
            rm -f "$ORIG_SETTINGS" 2>/dev/null
        fi

        # 3b. Restore display refresh rate from exact snapshot (</dev/null prevents cmd settings stdin Binder error)
        if [ -f "$ORIG_REFRESH" ]; then
            while IFS='|' read -r rns rk rval; do
                [ -z "${'$'}rns" ] || [ -z "${'$'}rk" ] && continue
                if [ "${'$'}rval" = "__UNSET__" ] || [ -z "${'$'}rval" ]; then
                    settings delete "${'$'}rns" "${'$'}rk" </dev/null 2>/dev/null
                else
                    settings put "${'$'}rns" "${'$'}rk" "${'$'}rval" </dev/null 2>/dev/null
                fi
            done < "$ORIG_REFRESH"
            rm -f "$ORIG_REFRESH" 2>/dev/null
        fi

        # 4. Restore ONLY matching InputReader/InputDispatcher threads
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

        # 5. Restore Novatek IC jitter/smooth filters from exact snapshot (POSIX IFS read + qos=0 guard)
        if [ -f "$ORIG_NVT_FILTER" ]; then
            if [ -w /proc/nvt_touch_cmd ]; then
                nf_jit=""
                nf_sm=""
                IFS='|' read -r nf_jit nf_sm < "$ORIG_NVT_FILTER" 2>/dev/null || true
                nf_jit=${'$'}(printf '%s' "${'$'}nf_jit" | tr -d '\r\n')
                nf_sm=${'$'}(printf '%s' "${'$'}nf_sm" | tr -d '\r\n')
                [ -n "${'$'}nf_jit" ] && zt_nvt_send_filter 0x0C "${'$'}nf_jit" || true
                [ -n "${'$'}nf_sm" ] && zt_nvt_send_filter 0x0D "${'$'}nf_sm" || true
            fi
            rm -f "$ORIG_NVT_FILTER" 2>/dev/null
        fi

        # 6. Restore all snapshotted kernel/digitizer nodes (respect active game / HudTouchSession flags)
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

        # 7. Restore MTK PerfMgr usrtch ONLY if HudTouchSession isn't still holding it
        if [ ! -f "$HUD_TOUCH_ACTIVE_FLAG" ]; then
            ${buildUsrtchRestoreSnippet()}
        fi

        # 8. Restore PPM policy ONLY if ZoneTouch originally flipped it ON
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

    /** Single fast shell probe reading real hardware IC, gain, filters, kernel boost, resampling & thread priorities. */
    fun buildProbeScript(): String = """
        echo "ROOT=1"
        [ -f "$ACTIVE_FLAG" ] && echo "ZT_FLAG=1" || echo "ZT_FLAG=0"
        [ -f "$SPI_LOCKED_FLAG" ] && echo "SPI_LOCKED=1" || echo "SPI_LOCKED=0"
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
            if [ -e /proc/nvt_micro_gain ] && [ -w /proc/nvt_micro_gain ]; then
                echo "GAIN_SUP=1"
                echo "GAIN_VAL=${'$'}(cat /proc/nvt_micro_gain 2>/dev/null | tr -dc '0-9')"
            else
                echo "GAIN_SUP=0"
            fi
            if [ -e /proc/nvt_edge_guard ] && [ -w /proc/nvt_edge_guard ]; then
                echo "EG_SUP=1"
                echo "EG_VAL=${'$'}(cat /proc/nvt_edge_guard 2>/dev/null | tr -dc '0-9')"
            else
                echo "EG_SUP=0"
            fi
            if [ -e /proc/nvt_touch_cmd ] && [ -w /proc/nvt_touch_cmd ]; then
                echo "FILTER_SUP=1"
            else
                echo "FILTER_SUP=0"
            fi
        else
            echo "NVT_PRESENT=0"
            echo "GAIN_SUP=0"
            echo "EG_SUP=0"
            echo "FILTER_SUP=0"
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
            echo "USRTCH_DUR_NS=${'$'}(echo "${'$'}u_raw" | awk -F: '/^duration\(ns\)[[:space:]]*:/ {gsub(/[[:space:]]/,"",${'$'}2); print ${'$'}2}')"
        else
            echo "USRTCH_PRESENT=0"
        fi
        [ -e /proc/perfmgr/tchbst/kernel/tb_enable ] && echo "KTCH_EN=${'$'}(cat /proc/perfmgr/tchbst/kernel/tb_enable 2>/dev/null | tr -dc '0-9')"
        if [ -e /proc/perfmgr/tchbst/kernel/tb_freq ] && [ -w /proc/perfmgr/tchbst/kernel/tb_freq ]; then
            echo "TBF_SUP=1"
            echo "TBF_HZ=${'$'}(cat /proc/perfmgr/tchbst/kernel/tb_freq 2>/dev/null | tr -dc '0-9')"
        else
            echo "TBF_SUP=0"
        fi
        big_max=0
        for pdir in /sys/devices/system/cpu/cpufreq/policy*; do
            [ -r "${'$'}pdir/cpuinfo_max_freq" ] || continue
            mf=${'$'}(cat "${'$'}pdir/cpuinfo_max_freq" 2>/dev/null | tr -dc '0-9')
            [ "${'$'}{mf:-0}" -gt "${'$'}big_max" ] && big_max="${'$'}mf"
        done
        echo "BIG_MAX=${'$'}big_max"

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
            grep -s -E "^(InputReader|InputDispatcher)" /proc/${'$'}sys_pid/task/*/comm 2>/dev/null | while IFS=: read -r cpath comm; do
                tid=${'$'}(basename "${'$'}(dirname "${'$'}cpath")")
                ni=${'$'}(awk -F') ' '{print ${'$'}2}' "/proc/${'$'}sys_pid/task/${'$'}tid/stat" 2>/dev/null | awk '{print ${'$'}17}')
                case "${'$'}comm" in
                    InputReader*) echo "IR_NICE=${'$'}ni" ;;
                    InputDispatcher*) echo "ID_NICE=${'$'}ni" ;;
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
        val compat = Regex("compat=(\\d+)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull() == 1
        val spiHz = Regex("spi_hz=(\\d+)").find(spiRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val spiLocked = kv["SPI_LOCKED"] == "1"
        val durNs = kv["USRTCH_DUR_NS"]?.toLongOrNull() ?: 0L
        return ZoneTouchHardwareState(
            probed = true,
            hasRoot = true,
            touchIcLabel = kv["IC_LABEL"].orEmpty().ifBlank { "Universal Touchscreen" },
            nvtPresent = kv["NVT_PRESENT"] == "1",
            nvtCompatMode = compat,
            gameModeSupported = kv["GM_SUP"] == "1",
            gameModeActive = kv["GM_ACTIVE"]?.toIntOrNull()?.let { it > 0 } == true,
            gameModeNode = kv["GM_NODE"].orEmpty(),
            tapThresholdSupported = false, // NT36672C & generic Android expose no firmware tap-threshold slider
            swipeGainSupported = kv["GAIN_SUP"] == "1",
            swipeGainLevel = kv["GAIN_VAL"]?.toIntOrNull() ?: -1,
            edgeGuardSupported = kv["EG_SUP"] == "1",
            edgeGuardPx = kv["EG_VAL"]?.toIntOrNull() ?: -1,
            microFilterSupported = kv["FILTER_SUP"] == "1" && !compat,
            nvtJitterLevel = Regex("jitter=\\d+\\(0x([0-9A-Fa-f]+)\\)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull(16) ?: -1,
            nvtSmoothLevel = Regex("smooth=\\d+\\(0x([0-9A-Fa-f]+)\\)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull(16) ?: -1,
            nvtHopFixActive = Regex("hop_fix=(\\d+)").find(stats)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { it > 0 } == true,
            nvtSpiHz = spiHz,
            nvtSpiReqHz = Regex("req=(\\d+)").find(spiRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0,
            spiBoostSupported = when {
                kv["NVT_PRESENT"] != "1" -> null
                spiLocked -> false
                spiHz >= 12_000_000 -> true
                else -> null
            },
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
            usrtchDurationMs = (durNs / 1_000_000L).toInt(),
            tbFreqSupported = kv["TBF_SUP"] == "1",
            tbFreqHz = kv["TBF_HZ"]?.toIntOrNull() ?: 0,
            bigMaxFreqHz = kv["BIG_MAX"]?.toIntOrNull() ?: 0,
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

    suspend fun probe(context: Context? = null): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        val disp = context?.let(::readDisplayRefreshInfo) ?: DisplayRefreshInfo(0, 0, 0)
        if (!isRootAvailable()) {
            return@withContext ZoneTouchHardwareState(
                probed = true,
                hasRoot = false,
                displayRefreshHz = disp.panelHz,
                displayRenderHz = disp.renderHz,
                displayMaxRefreshHz = disp.maxHz
            )
        }
        val lines = runCatching { Shell.cmd(buildProbeScript()).exec().out }.getOrDefault(emptyList())
        parseProbeLines(lines, hasRoot = true).copy(
            displayRefreshHz = disp.panelHz,
            displayRenderHz = disp.renderHz,
            displayMaxRefreshHz = disp.maxHz
        )
    }

    suspend fun apply(
        esports: Boolean,
        sampling: Boolean,
        profile: ZoneTouchProfile = ZoneTouchProfile(),
        context: Context? = null,
        autoMaxHz: Boolean = false
    ): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        val gen = applyGen.incrementAndGet()
        mutex.withLock {
            val disp = context?.let(::readDisplayRefreshInfo) ?: DisplayRefreshInfo(0, 0, 0)
            if (!isRootAvailable()) {
                return@withLock ZoneTouchHardwareState(
                    probed = true,
                    hasRoot = false,
                    lastApplyOk = false,
                    displayRefreshHz = disp.panelHz,
                    displayRenderHz = disp.renderHz,
                    displayMaxRefreshHz = disp.maxHz
                )
            }
            if (gen != applyGen.get()) {
                return@withLock probe(context)
            }
            val boostHz = if (esports && autoMaxHz && disp.maxHz >= 90) disp.maxHz else 0
            val script = buildApplyScript(
                esports = esports,
                sampling = esports && sampling,
                profile = profile,
                boostDisplayHz = boostHz
            )
            val res = runCatching { Shell.cmd(script).exec() }.getOrNull()
            val outLines = res?.out.orEmpty()
            val ok = res?.isSuccess == true && outLines.any { it.startsWith("ZT_OK=") || it.startsWith("ZT_RESTORED=") }
            val changed = outLines.firstOrNull { it.startsWith("ZT_CHANGED=") }?.substringAfter("=")?.trim()?.toIntOrNull() ?: 0
            val already = outLines.firstOrNull { it.startsWith("ZT_ALREADY=") }?.substringAfter("=")?.trim()?.toIntOrNull() ?: 0
            val spiLocked = outLines.any { it.trim() == "ZT_SPI_LOCKED=1" }
            val probed = probe(context)
            probed.copy(
                lastApplyOk = ok,
                activeNodeCount = changed + already,
                changedNodeCount = changed,
                alreadyActiveCount = already,
                spiBoostSupported = if (spiLocked) false else probed.spiBoostSupported
            )
        }
    }

    suspend fun restore(context: Context? = null): ZoneTouchHardwareState = withContext(Dispatchers.IO) {
        applyGen.incrementAndGet()
        mutex.withLock { restoreLocked(context) }
    }

    fun restoreSyncBlocking() {
        applyGen.incrementAndGet()
        if (!isRootAvailable()) return
        runCatching { Shell.cmd(buildRestoreScript()).exec() }
    }

    fun hasOrphanedActiveState(): Boolean {
        if (!isRootAvailable()) return false
        return runCatching {
            Shell.cmd(
                "[ -f \"$ACTIVE_FLAG\" ] || [ -f \"$ORIG_NODES\" ] || [ -f \"$ORIG_NICE\" ] || [ -f \"$ORIG_RESAMP\" ] || [ -f \"$ORIG_SETTINGS\" ] || [ -f \"$ORIG_NVT_FILTER\" ] || [ -f \"$ORIG_REFRESH\" ]"
            ).exec().isSuccess
        }.getOrDefault(false)
    }

    private fun restoreLocked(context: Context?): ZoneTouchHardwareState {
        val disp = context?.let(::readDisplayRefreshInfo) ?: DisplayRefreshInfo(0, 0, 0)
        if (!isRootAvailable()) {
            return ZoneTouchHardwareState(
                probed = true,
                hasRoot = false,
                displayRefreshHz = disp.panelHz,
                displayRenderHz = disp.renderHz,
                displayMaxRefreshHz = disp.maxHz
            )
        }
        val res = runCatching { Shell.cmd(buildRestoreScript()).exec() }.getOrNull()
        val ok = res?.isSuccess == true && res.out.any { it.startsWith("ZT_RESTORED=") }
        val lines = runCatching { Shell.cmd(buildProbeScript()).exec().out }.getOrDefault(emptyList())
        return parseProbeLines(lines, hasRoot = true).copy(
            lastApplyOk = ok,
            activeNodeCount = 0,
            changedNodeCount = 0,
            alreadyActiveCount = 0,
            displayRefreshHz = disp.panelHz,
            displayRenderHz = disp.renderHz,
            displayMaxRefreshHz = disp.maxHz
        )
    }
}
