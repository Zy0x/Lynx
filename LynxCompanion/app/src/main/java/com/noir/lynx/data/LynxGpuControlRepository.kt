package com.noir.lynx.data
import android.util.Log
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.hardware.NodeWriter
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.hardware.gpu.GpuBackendManager
import com.noir.lynx.hardware.gpu.QualcommAdrenoSiliconExt
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
internal object LynxGpuControlRepository {
    suspend fun writeGpuFeature(nodePath: String, value: String): WriteResult = withContext(Dispatchers.IO) {
        try {
            NodeWriter.writeVerified(nodePath, value)
        } catch (e: Exception) {
            WriteResult.Rejected("Eksepsi: ${e.message}")
        }
    }

    suspend fun setGpuBoostLevel(level: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeLevel = level.coerceIn(0, 3)
            val adapterRes = GpuBackendManager.getActiveAdapter().setBoost(safeLevel)

            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                    for b in /sys/class/kgsl/kgsl-3d0/devfreq/adrenoboost /sys/class/devfreq/*kgsl*/adrenoboost; do
                        if [ -f "${'$'}b" ]; then
                            chmod 644 "${'$'}b" 2>/dev/null
                            if echo $safeLevel > "${'$'}b" 2>/dev/null; then wrote=1; fi
                        fi
                    done
                elif [ -d /sys/module/ged/parameters ] || [ -d /sys/kernel/ged/hal ]; then
                    chmod 644 /sys/module/ged/parameters/ged_boost_enable 2>/dev/null
                    if [ "$safeLevel" = "0" ]; then
                        echo 0 > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null && wrote=1
                        echo 0 > /sys/module/ged/parameters/gx_game_mode 2>/dev/null && wrote=1
                        echo 0 > /sys/module/ged/parameters/boost_amp 2>/dev/null && wrote=1
                        echo 0 > /sys/module/ged/parameters/gx_boost_on 2>/dev/null && wrote=1
                        echo 0 > /sys/module/ged/parameters/ged_smart_boost 2>/dev/null && wrote=1
                        echo 0 > /sys/kernel/ged/hal/gpu_boost_level 2>/dev/null && wrote=1
                    elif [ "$safeLevel" = "1" ]; then
                        echo 1 > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null && wrote=1
                        echo 0 > /sys/module/ged/parameters/gx_game_mode 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/boost_amp 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/ged_smart_boost 2>/dev/null && wrote=1
                        echo 1 > /sys/kernel/ged/hal/gpu_boost_level 2>/dev/null && wrote=1
                    elif [ "$safeLevel" -ge "2" ]; then
                        echo 2 > /sys/module/ged/parameters/ged_boost_enable 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/gx_game_mode 2>/dev/null && wrote=1
                        echo 2 > /sys/module/ged/parameters/boost_amp 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/gx_boost_on 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/enable_gpu_boost 2>/dev/null && wrote=1
                        echo 1 > /sys/module/ged/parameters/ged_smart_boost 2>/dev/null && wrote=1
                        echo 2 > /sys/kernel/ged/hal/gpu_boost_level 2>/dev/null && wrote=1
                    fi
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val scriptRes = Shell.cmd(script).exec()
            val scriptOk = scriptRes.isSuccess && scriptRes.out.any { it.trim() == "ok" }
            scriptOk || adapterRes is WriteResult.Applied
        } catch (e: Exception) { false }
    }

    suspend fun setGpuFreq(minHz: Long?, maxHz: Long?): Boolean = withContext(Dispatchers.IO) {
        try {
            fun toMhz(hz: Long?): Int? {
                if (hz == null || hz <= 0L) return null
                return if (hz > 1_000_000L) (hz / 1_000_000L).toInt() else if (hz > 10_000L) (hz / 1000L).toInt() else hz.toInt()
            }
            val minMhzVal = toMhz(minHz)
            val maxMhzVal = toMhz(maxHz)

            // Tier 0: Direct Native lynxd invocation (Updates config.json + KGSL pwrlevels + devfreq atomics)
            val lynxdPath = LynxRepository.getLynxdPath()
            val qLynxd = ShellEscape.quote(lynxdPath)
            val minArg = minMhzVal ?: 0
            val maxArg = maxMhzVal ?: 0
            val lynxRes = Shell.cmd("[ -x $qLynxd ] && $qLynxd gpu set-freq $minArg $maxArg").exec()
            if (lynxRes.isSuccess && lynxRes.out.any { !it.contains("not exposed") }) {
                return@withContext true
            }

            val adapterRes = GpuBackendManager.getActiveAdapter().setFrequencyRange(minMhzVal, maxMhzVal)
            if (adapterRes !is WriteResult.Rejected) return@withContext true

            val isLock = minMhzVal != null && maxMhzVal != null && minMhzVal == maxMhzVal
            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                    K="/sys/class/kgsl/kgsl-3d0"
                    D="/sys/class/kgsl/kgsl-3d0/devfreq"
                    [ ! -d "${'$'}D" ] && D=${'$'}(ls -d /sys/class/devfreq/*kgsl-3d0* /sys/devices/platform/soc/*.qcom,kgsl-3d0/devfreq/* 2>/dev/null | head -n 1)
                    avail=${'$'}(cat "${'$'}K/gpu_available_frequencies" "${'$'}D/available_frequencies" "${'$'}K/freq_table_mhz" 2>/dev/null)
                    unit_mult=1000000
                    for tok in ${'$'}avail; do
                        if [ "${'$'}tok" -gt 10000000 ] 2>/dev/null; then unit_mult=1000000; break; fi
                        if [ "${'$'}tok" -gt 10000 ] 2>/dev/null; then unit_mult=1000; break; fi
                        if [ "${'$'}tok" -gt 0 ] 2>/dev/null; then unit_mult=1; break; fi
                    done
                    # Anti -EINVAL: Relax min_freq before lowering max_freq
                    chmod 644 "${'$'}D/min_freq" 2>/dev/null; echo 0 > "${'$'}D/min_freq" 2>/dev/null
                    ${if (maxMhzVal != null) """
                        maxVal=$(( $maxMhzVal * unit_mult ))
                        chmod 644 "${'$'}D/max_freq" 2>/dev/null; echo "${'$'}maxVal" > "${'$'}D/max_freq" 2>/dev/null && wrote=1
                        echo $maxMhzVal > "${'$'}K/max_clock_mhz" 2>/dev/null && wrote=1
                        echo $(( $maxMhzVal * 1000000 )) > "${'$'}K/max_gpuclk" 2>/dev/null && wrote=1
                    """ else ""}
                    ${if (minMhzVal != null) """
                        minVal=$(( $minMhzVal * unit_mult ))
                        chmod 644 "${'$'}D/min_freq" 2>/dev/null; echo "${'$'}minVal" > "${'$'}D/min_freq" 2>/dev/null && wrote=1
                        echo $minMhzVal > "${'$'}K/min_clock_mhz" 2>/dev/null && wrote=1
                    """ else ""}
                    pwr_idx=0
                    max_pwr_idx=""
                    min_pwr_idx=""
                    for tok in ${'$'}(echo "${'$'}avail" | tr ' ' '\n' | sort -nru); do
                        mhz=${'$'}tok
                        [ "${'$'}tok" -gt 1000000 ] 2>/dev/null && mhz=$(( tok / 1000000 ))
                        [ "${'$'}tok" -gt 10000 -a "${'$'}tok" -le 1000000 ] 2>/dev/null && mhz=$(( tok / 1000 ))
                        ${if (maxMhzVal != null) """
                            if [ -z "${'$'}max_pwr_idx" ] && [ "${'$'}mhz" -le $maxMhzVal ] 2>/dev/null; then
                                max_pwr_idx=${'$'}pwr_idx
                            fi
                        """ else ""}
                        ${if (minMhzVal != null) """
                            if [ "${'$'}mhz" -ge $minMhzVal ] 2>/dev/null; then
                                min_pwr_idx=${'$'}pwr_idx
                            fi
                        """ else ""}
                        pwr_idx=$(( pwr_idx + 1 ))
                    done
                    lowest_idx=$(( pwr_idx - 1 ))
                    [ "${'$'}lowest_idx" -lt 0 ] && lowest_idx=0
                    chmod 644 "${'$'}K/min_pwrlevel" "${'$'}K/max_pwrlevel" "${'$'}K/default_pwrlevel" 2>/dev/null
                    echo "${'$'}lowest_idx" > "${'$'}K/min_pwrlevel" 2>/dev/null
                    [ -n "${'$'}max_pwr_idx" ] && echo "${'$'}max_pwr_idx" > "${'$'}K/max_pwrlevel" 2>/dev/null && wrote=1
                    safe_min_pwr=${'$'}{min_pwr_idx:-${'$'}lowest_idx}
                    [ -n "${'$'}max_pwr_idx" ] && [ "${'$'}safe_min_pwr" -lt "${'$'}max_pwr_idx" ] && safe_min_pwr=${'$'}max_pwr_idx
                    echo "${'$'}safe_min_pwr" > "${'$'}K/min_pwrlevel" 2>/dev/null && wrote=1
                    [ -n "${'$'}max_pwr_idx" ] && echo "${'$'}max_pwr_idx" > "${'$'}K/default_pwrlevel" 2>/dev/null
                    echo 1 > "${'$'}K/pwrscale" 2>/dev/null
                elif [ -d /proc/gpufreq ] || [ -d /sys/module/ged ] || [ -d /sys/kernel/ged/hal ]; then
                    ${if (isLock) """
                        lockKhz=${maxMhzVal * 1000}
                        [ -e /proc/gpufreq/gpufreq_opp_freq ] && echo ${'$'}lockKhz > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null && wrote=1
                        [ -e /proc/gpufreqv2/gpufreq_opp_freq ] && echo ${'$'}lockKhz > /proc/gpufreqv2/gpufreq_opp_freq 2>/dev/null && wrote=1
                    """ else """
                        [ -e /proc/gpufreq/gpufreq_opp_freq ] && echo 0 > /proc/gpufreq/gpufreq_opp_freq 2>/dev/null && wrote=1
                        [ -e /proc/gpufreqv2/gpufreq_opp_freq ] && echo 0 > /proc/gpufreqv2/gpufreq_opp_freq 2>/dev/null && wrote=1
                    """}
                    ${if (minHz != null) """
                        minKhz=${if (minHz > 1_000_000L) minHz / 1000L else if (minHz < 10_000L) minHz * 1000L else minHz}
                        minIdx=${'$'}(awk -F'[][]' -v f="freq = ${'$'}minKhz," '${'$'}0 ~ f {print int(${'$'}2); exit}' /proc/gpufreq/gpufreq_opp_dump /proc/gpufreqv2/gpu_working_opp_table /proc/gpufreqv2/gpufreq_opp_dump 2>/dev/null)
                        [ -n "${'$'}minIdx" ] && echo ${'$'}minIdx > /sys/kernel/ged/hal/custom_boost_gpu_freq 2>/dev/null && wrote=1
                        chmod 644 /sys/module/ged/parameters/gpu_bottom_freq 2>/dev/null
                        echo ${'$'}minKhz > /sys/module/ged/parameters/gpu_bottom_freq 2>/dev/null && wrote=1
                        chmod 644 /sys/module/ged/parameters/gpu_cust_boost_freq 2>/dev/null
                        echo ${'$'}minKhz > /sys/module/ged/parameters/gpu_cust_boost_freq 2>/dev/null && wrote=1
                    """ else ""}
                    ${if (maxHz != null) """
                        maxKhz=${if (maxHz > 1_000_000L) maxHz / 1000L else if (maxHz < 10_000L) maxHz * 1000L else maxHz}
                        maxIdx=${'$'}(awk -F'[][]' -v f="freq = ${'$'}maxKhz," '${'$'}0 ~ f {print int(${'$'}2); exit}' /proc/gpufreq/gpufreq_opp_dump /proc/gpufreqv2/gpu_working_opp_table /proc/gpufreqv2/gpufreq_opp_dump 2>/dev/null)
                        [ -n "${'$'}maxIdx" ] && echo ${'$'}maxIdx > /sys/kernel/ged/hal/custom_upbound_gpu_freq 2>/dev/null && wrote=1
                        chmod 644 /sys/module/ged/parameters/gpu_cust_upbound_freq 2>/dev/null
                        echo ${'$'}maxKhz > /sys/module/ged/parameters/gpu_cust_upbound_freq 2>/dev/null && wrote=1
                    """ else ""}
                else
                    devpath=""
                    for d in /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali* /sys/class/devfreq/*sgpu*; do
                        if [ -d "${'$'}d" ]; then devpath="${'$'}d"; break; fi
                    done
                    if [ -n "${'$'}devpath" ]; then
                        ${if (minHz != null) "chmod 644 \"\$devpath/min_freq\" 2>/dev/null; echo $minHz > \"\$devpath/min_freq\" 2>/dev/null && wrote=1;" else ""}
                        ${if (maxHz != null) "chmod 644 \"\$devpath/max_freq\" 2>/dev/null; echo $maxHz > \"\$devpath/max_freq\" 2>/dev/null && wrote=1;" else ""}
                    fi
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setGpuGovernor(governor: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val raw = governor.trim()
            val cleanGov = (if (raw.startsWith("ged_mode_")) raw.removePrefix("ged_mode_")
                           else raw.split(Regex("[\\s•]+")).firstOrNull()?.trim() ?: raw)
                .replace(Regex("[^a-zA-Z0-9_-]"), "")
            if (cleanGov.isBlank()) return@withContext false
            val qGov = ShellEscape.quote(cleanGov)
            val adapterRes = GpuBackendManager.getActiveAdapter().setGovernor(cleanGov)
            if (adapterRes !is WriteResult.Rejected) return@withContext true

            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0/devfreq ]; then
                    chmod 644 /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null
                    if printf '%s\n' $qGov > /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null && \
                       [ "${'$'}(cat /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null)" = $qGov ]; then
                        wrote=1
                    fi
                elif [ -d /sys/kernel/ged/hal ]; then
                    dfPath=${'$'}(ls -d /sys/class/devfreq/*mali* /sys/class/devfreq/*gpu* 2>/dev/null | head -n 1)
                    if [ -n "${'$'}dfPath" ] && [ -f "${'$'}dfPath/governor" ]; then
                        chmod 644 "${'$'}dfPath/governor" 2>/dev/null
                        if printf '%s\n' $qGov > "${'$'}dfPath/governor" 2>/dev/null && \
                           [ "${'$'}(cat "${'$'}dfPath/governor" 2>/dev/null)" = $qGov ]; then
                            wrote=1
                        fi
                    elif [ -f /sys/kernel/ged/hal/dvfs_loading_mode ]; then
                        if printf '%s\n' $qGov > /sys/kernel/ged/hal/dvfs_loading_mode 2>/dev/null; then
                            wrote=1
                        fi
                    fi
                else
                    devpath=""
                    for d in /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali* /sys/class/devfreq/*sgpu*; do
                        if [ -d "${'$'}d" ]; then devpath="${'$'}d"; break; fi
                    done
                    if [ -n "${'$'}devpath" ] && [ -f "${'$'}devpath/governor" ]; then
                        chmod 644 "${'$'}devpath/governor" 2>/dev/null
                        if printf '%s\n' $qGov > "${'$'}devpath/governor" 2>/dev/null && \
                           [ "${'$'}(cat "${'$'}devpath/governor" 2>/dev/null)" = $qGov ]; then
                            wrote=1
                        fi
                    fi
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setGpuThermalBypass(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val adapterRes = GpuBackendManager.getActiveAdapter().setThermalBypass(enabled)

            val limitEnable = if (enabled) 0 else 1
            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                    chmod 644 /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel 2>/dev/null
                    chmod 644 /sys/class/kgsl/kgsl-3d0/throttling 2>/dev/null
                    echo $limitEnable > /sys/class/kgsl/kgsl-3d0/thermal_pwrlevel 2>/dev/null && wrote=1
                    echo $limitEnable > /sys/class/kgsl/kgsl-3d0/throttling 2>/dev/null && wrote=1
                elif [ -f /proc/gpufreq/gpufreq_limit_table ] || [ -f /proc/gpufreqv2/gpufreq_power_limited ] || [ -d /sys/kernel/fpsgo ]; then
                    if [ -f /proc/gpufreq/gpufreq_limit_table ]; then
                        for id in 3 4 5 6 7; do
                            echo "${'$'}id $limitEnable $limitEnable" > /proc/gpufreq/gpufreq_limit_table 2>/dev/null && wrote=1
                        done
                    fi
                    if [ -f /proc/gpufreqv2/gpufreq_power_limited ]; then
                        echo "ignore_thermal_protect ${if (enabled) 1 else 0}" > /proc/gpufreqv2/gpufreq_power_limited 2>/dev/null && wrote=1
                        echo "ignore_pbm_limited ${if (enabled) 1 else 0}" > /proc/gpufreqv2/gpufreq_power_limited 2>/dev/null && wrote=1
                    fi
                    echo $limitEnable > /sys/module/fbt_cpu/parameters/thrm_limit_cpu 2>/dev/null && wrote=1
                    echo $limitEnable > /sys/kernel/fpsgo/fbt/thrm_limit_cpu 2>/dev/null && wrote=1
                    echo $limitEnable > /sys/kernel/eara_thermal/enable 2>/dev/null && wrote=1
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val scriptRes = Shell.cmd(script).exec()
            val scriptOk = scriptRes.isSuccess && scriptRes.out.any { it.trim() == "ok" }
            scriptOk || adapterRes is WriteResult.Applied
        } catch (e: Exception) { false }
    }

    suspend fun setGpuBusAlwaysOn(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val valStr = if (enabled) "1" else "0"
            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                    for f in force_bus_on force_clk_on force_rail_on force_no_nap; do
                        node="/sys/class/kgsl/kgsl-3d0/${'$'}f"
                        if [ -f "${'$'}node" ]; then
                            chmod 644 "${'$'}node" 2>/dev/null
                            echo $valStr > "${'$'}node" 2>/dev/null && wrote=1
                        fi
                    done
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setGpuFramePacing(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val valStr = if (enabled) "1" else "0"
            // Match lynxd (translator.rs/game.rs) 3-token gpu_block_boost format, falling back to 1-token only if kernel rejects
            val blockBoostVal = if (enabled) "1 1 -1" else "0 0 -1"
            val script = """
                wrote=0
                if [ -d /sys/kernel/fpsgo/common ] || [ -d /sys/kernel/fpsgo/fbt ]; then
                    if [ -e /sys/kernel/fpsgo/common/gpu_block_boost ]; then
                        (printf '%s\n' '$blockBoostVal' > /sys/kernel/fpsgo/common/gpu_block_boost 2>/dev/null || \
                         printf '%s\n' '$valStr' > /sys/kernel/fpsgo/common/gpu_block_boost 2>/dev/null) && wrote=1
                    fi
                    if [ -e /sys/kernel/fpsgo/common/fpsgo_enable ]; then
                        echo $valStr > /sys/kernel/fpsgo/common/fpsgo_enable 2>/dev/null && wrote=1
                    fi
                    if [ -e /sys/kernel/fpsgo/fbt/boost_ta ]; then
                        echo $valStr > /sys/kernel/fpsgo/fbt/boost_ta 2>/dev/null && wrote=1
                    fi
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setGpuIdleTimer(ms: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeMs = ms.coerceIn(0, 10000)
            val script = """
                if [ -f /sys/class/kgsl/kgsl-3d0/idle_timer ]; then
                    chmod 644 /sys/class/kgsl/kgsl-3d0/idle_timer 2>/dev/null
                    if echo $safeMs > /sys/class/kgsl/kgsl-3d0/idle_timer 2>/dev/null && \
                       [ "${'$'}(cat /sys/class/kgsl/kgsl-3d0/idle_timer 2>/dev/null)" = "$safeMs" ]; then
                        echo ok
                    fi
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setMaliDvfsMargin(margin: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeMargin = margin.coerceIn(0, 100)
            val script = """
                if [ -f /sys/kernel/ged/hal/dvfs_margin_value ]; then
                    chmod 644 /sys/kernel/ged/hal/dvfs_margin_value 2>/dev/null
                    if echo $safeMargin > /sys/kernel/ged/hal/dvfs_margin_value 2>/dev/null; then
                        echo ok
                    fi
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setAdrenoPwrLevel(pwrLevel: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeLvl = pwrLevel.coerceIn(0, 16)
            val script = """
                K="/sys/class/kgsl/kgsl-3d0"
                wrote=0
                if [ -d "${'$'}K" ]; then
                    chmod 644 "${'$'}K/min_pwrlevel" "${'$'}K/max_pwrlevel" "${'$'}K/default_pwrlevel" 2>/dev/null
                    num_p=${'$'}(cat "${'$'}K/num_pwrlevels" 2>/dev/null | tr -dc '0-9')
                    lvl=$safeLvl
                    if [ -n "${'$'}num_p" ] && [ "${'$'}num_p" -gt 0 ] 2>/dev/null; then
                        lowest=$((num_p - 1))
                        [ "${'$'}lvl" -gt "${'$'}lowest" ] && lvl=${'$'}lowest
                    else
                        lowest=${'$'}lvl
                    fi
                    # Relax bounds first (KGSL invariant: max_pwrlevel <= min_pwrlevel, 0 = highest clock)
                    echo 0 > "${'$'}K/max_pwrlevel" 2>/dev/null
                    echo "${'$'}lowest" > "${'$'}K/min_pwrlevel" 2>/dev/null
                    echo "${'$'}lvl" > "${'$'}K/max_pwrlevel" 2>/dev/null && wrote=1
                    echo "${'$'}lvl" > "${'$'}K/min_pwrlevel" 2>/dev/null && wrote=1
                    echo "${'$'}lvl" > "${'$'}K/default_pwrlevel" 2>/dev/null && wrote=1
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setAdrenoTzTargetLoad(targetLoad: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeLoad = targetLoad.coerceIn(1, 100)
            val script = """
                node="/sys/class/kgsl/kgsl-3d0/pwrscale/trustzone/target_load"
                if [ -f "${'$'}node" ]; then
                    chmod 644 "${'$'}node" 2>/dev/null
                    if echo $safeLoad > "${'$'}node" 2>/dev/null; then
                        echo ok
                    fi
                fi
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setAdrenoForceRail(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val v = if (enabled) "1" else "0"
            val script = """
                wrote=0
                if [ -d /sys/class/kgsl/kgsl-3d0 ]; then
                    for f in force_rail_on force_bus_on force_clk_on; do
                        node="/sys/class/kgsl/kgsl-3d0/${'$'}f"
                        if [ -f "${'$'}node" ]; then
                            chmod 644 "${'$'}node" 2>/dev/null
                            echo $v > "${'$'}node" 2>/dev/null && wrote=1
                        fi
                    done
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setFpsgoUltraRescue(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val v = if (enabled) "1" else "0"
            val script = """
                wrote=0
                for n in /sys/kernel/fpsgo/fbt/ultra_rescue /sys/kernel/fpsgo/common/ultra_rescue; do
                    if [ -e "${'$'}n" ]; then
                        echo $v > "${'$'}n" 2>/dev/null && wrote=1
                    fi
                done
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setMaliCoreMask(unmaskAll: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val cpuCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
            val fullCpuMask = (1 shl cpuCount) - 1
            val halfCpuMask = (1 shl (cpuCount / 2).coerceAtLeast(1)) - 1
            val fallbackHex = if (unmaskAll) "0x${fullCpuMask.toString(16).uppercase()}" else "0x${halfCpuMask.toString(16).uppercase()}"
            val script = """
                wrote=0
                for mask in /sys/devices/platform/*mali*/core_mask /sys/devices/platform/soc/*mali*/core_mask /sys/class/misc/mali0/device/core_mask; do
                    if [ -f "${'$'}mask" ]; then
                        dir=${'$'}(dirname "${'$'}mask")
                        target='$fallbackHex'
                        if [ -r "${'$'}dir/shader_present" ]; then
                            sp=${'$'}(cat "${'$'}dir/shader_present" 2>/dev/null | awk '{print ${'$'}1}')
                            case "${'$'}sp" in
                                0x*|0X*)
                                    if [ "$unmaskAll" = "true" ]; then
                                        target="${'$'}sp"
                                    else
                                        sp_dec=${'$'}((sp))
                                        if [ "${'$'}sp_dec" -gt 1 ] 2>/dev/null; then
                                            half_dec=${'$'}((sp_dec & (sp_dec >> 1)))
                                            [ "${'$'}half_dec" -le 0 ] && half_dec=1
                                            target=${'$'}(printf '0x%X' "${'$'}half_dec")
                                        else
                                            target="${'$'}sp"
                                        fi
                                    fi
                                    ;;
                            esac
                        fi
                        chmod 644 "${'$'}mask" 2>/dev/null
                        if printf '%s\n' "${'$'}target" > "${'$'}mask" 2>/dev/null; then
                            wrote=1
                        fi
                    fi
                done
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setMaliPowerPolicy(policy: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanPolicy = policy.trim().replace(Regex("[^a-zA-Z0-9_-]"), "")
            if (cleanPolicy.isBlank()) return@withContext false
            val qPolicy = ShellEscape.quote(cleanPolicy)
            val alwaysOnVal = if (cleanPolicy == "always_on") "1" else "0"
            val script = """
                wrote=0
                for pol in /sys/devices/platform/*mali*/power_policy /sys/devices/platform/soc/*mali*/power_policy /sys/class/misc/mali0/device/power_policy; do
                    if [ -f "${'$'}pol" ]; then
                        chmod 644 "${'$'}pol" 2>/dev/null
                        if printf '%s\n' $qPolicy > "${'$'}pol" 2>/dev/null; then
                            cur=${'$'}(cat "${'$'}pol" 2>/dev/null)
                            case "${'$'}cur" in
                                *\[$cleanPolicy\]*|$cleanPolicy) wrote=1 ;;
                            esac
                        fi
                    fi
                done
                if [ -e /proc/mali/always_on ]; then
                    echo $alwaysOnVal > /proc/mali/always_on 2>/dev/null && wrote=1
                fi
                [ "${'$'}wrote" = "1" ] && echo ok
            """.trimIndent()
            val res = Shell.cmd(script).exec()
            res.isSuccess && res.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun setGpuPowerPolicy(policy: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanPolicy = policy.trim().replace(Regex("[^a-zA-Z0-9_-]"), "")
            if (cleanPolicy.isBlank()) return@withContext false
            val adapterRes = GpuBackendManager.getActiveAdapter().applyPowerPolicy(cleanPolicy)
            if (adapterRes !is WriteResult.Rejected) return@withContext true

            val isPerf = cleanPolicy == "always_on"
            val maliOk = setMaliPowerPolicy(cleanPolicy)
            val boostOk = setGpuBoostLevel(if (isPerf) 2 else 0)
            val idleOk = setGpuIdleTimer(if (isPerf) 80 else 20)
            maliOk || boostOk || idleOk
        } catch (e: Exception) { false }
    }

    suspend fun setSurfaceFlingerLatchUnsignaled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isSfLatchSupported) return@withContext false
            val autoV = if (enabled) "1" else "0"
            // Never force latch_unsignaled=1 while auto_latch_unsignaled=1 (AGENTS.md §1.3 invariant)
            Shell.cmd("setprop debug.sf.latch_unsignaled 0; setprop debug.sf.auto_latch_unsignaled $autoV").exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setSurfaceFlingerDisableBackpressure(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isSfDisableBackpressureSupported) return@withContext false
            val v = if (enabled) "1" else "0"
            val glV = if (enabled) "0" else "1"
            Shell.cmd("setprop debug.sf.disable_backpressure $v; setprop debug.sf.enable_gl_backpressure $glV").exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun applyGpuProfile(profile: String, gpu: GpuInfo): Boolean = withContext(Dispatchers.IO) {
        try {
            val freqs = gpu.availFreqsMhz.sorted()
            val minAvail = freqs.firstOrNull() ?: 300
            val maxAvail = freqs.lastOrNull() ?: 850

            when (profile) {
                "battery" -> {
                    val halfMax = freqs.filter { it <= (maxAvail * 0.65).toInt() }.lastOrNull() ?: minAvail
                    setGpuFreq(minAvail.toLong() * 1_000_000L, halfMax.toLong() * 1_000_000L)
                    setGpuBoostLevel(0)
                    setGpuThermalBypass(false)
                    setGpuBusAlwaysOn(false)
                    setGpuFramePacing(false)
                    setGpuIdleTimer(20)
                    setMaliDvfsMargin(0)
                    setFpsgoUltraRescue(false)
                    setMaliPowerPolicy("coarse_demand")
                    setMaliCoreMask(false)
                    QualcommAdrenoSiliconExt.setGpuLlcSlice(false)
                    setAdrenoTzTargetLoad(90)
                    Shell.cmd(
                        "chmod 644 /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "echo 0 > /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "for d in /sys/devices/platform/*.mali /sys/devices/platform/*mali* /sys/class/misc/mali0/device; do " +
                        "[ -f \"${'$'}d/dvfs_period\" ] && echo 100 > \"${'$'}d/dvfs_period\" 2>/dev/null; done"
                    ).exec()
                    setSurfaceFlingerLatchUnsignaled(false)
                    setSurfaceFlingerDisableBackpressure(false)
                    QualcommAdrenoSiliconExt.setSptpPc(true)
                    QualcommAdrenoSiliconExt.setSkipSaveRestore(false)
                    QualcommAdrenoSiliconExt.setWakeNice(0)
                    setAsyncShaderPipeline(false)
                    setTextureCacheSize(48)
                    setPureHwVsync(false)
                    LynxGraphicsEngineRepository.setEglMultifileBlobCache(true)
                    LynxGraphicsEngineRepository.setHwuiHintManager(false)
                    LynxGraphicsEngineRepository.setHwuiSkipEmptyDamage(true)
                }
                "balanced" -> {
                    setGpuFreq(minAvail.toLong() * 1_000_000L, maxAvail.toLong() * 1_000_000L)
                    setGpuBoostLevel(1)
                    setGpuThermalBypass(false)
                    setGpuBusAlwaysOn(false)
                    setGpuFramePacing(false)
                    setGpuIdleTimer(64)
                    setMaliDvfsMargin(10)
                    setFpsgoUltraRescue(false)
                    setMaliPowerPolicy("coarse_demand")
                    setMaliCoreMask(false)
                    QualcommAdrenoSiliconExt.setGpuLlcSlice(false)
                    setAdrenoTzTargetLoad(80)
                    Shell.cmd(
                        "chmod 644 /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "echo 0 > /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "for d in /sys/devices/platform/*.mali /sys/devices/platform/*mali* /sys/class/misc/mali0/device; do " +
                        "[ -f \"${'$'}d/dvfs_period\" ] && echo 50 > \"${'$'}d/dvfs_period\" 2>/dev/null; done"
                    ).exec()
                    setSurfaceFlingerLatchUnsignaled(false)
                    setSurfaceFlingerDisableBackpressure(false)
                    QualcommAdrenoSiliconExt.setSptpPc(true)
                    QualcommAdrenoSiliconExt.setSkipSaveRestore(false)
                    QualcommAdrenoSiliconExt.setWakeNice(0)
                    setAsyncShaderPipeline(false)
                    setTextureCacheSize(72)
                    setPureHwVsync(false)
                    LynxGraphicsEngineRepository.setEglMultifileBlobCache(true)
                    LynxGraphicsEngineRepository.setHwuiHintManager(true)
                    LynxGraphicsEngineRepository.setHwuiSkipEmptyDamage(true)
                }
                "esports" -> {
                    val floor = freqs.filter { it >= (maxAvail * 0.65).toInt() }.firstOrNull() ?: minAvail
                    setGpuFreq(floor.toLong() * 1_000_000L, maxAvail.toLong() * 1_000_000L)
                    setGpuBoostLevel(2)
                    setGpuThermalBypass(false)
                    setGpuBusAlwaysOn(true)
                    setGpuFramePacing(true)
                    setGpuIdleTimer(80)
                    setMaliDvfsMargin(20)
                    setFpsgoUltraRescue(true)
                    setMaliPowerPolicy("always_on")
                    setMaliCoreMask(true)
                    setAdrenoTzTargetLoad(60)
                    Shell.cmd(
                        "chmod 644 /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "echo 1 > /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "for d in /sys/devices/platform/*.mali /sys/devices/platform/*mali* /sys/class/misc/mali0/device; do " +
                        "[ -f \"${'$'}d/dvfs_period\" ] && echo 25 > \"${'$'}d/dvfs_period\" 2>/dev/null; done"
                    ).exec()
                    setSurfaceFlingerLatchUnsignaled(true)
                    setSurfaceFlingerDisableBackpressure(true)
                    QualcommAdrenoSiliconExt.setSptpPc(false)
                    QualcommAdrenoSiliconExt.setSkipSaveRestore(true)
                    QualcommAdrenoSiliconExt.setWakeNice(-10)
                    QualcommAdrenoSiliconExt.setGpuLlcSlice(true)
                    setAsyncShaderPipeline(true)
                    setTextureCacheSize(96)
                    setPureHwVsync(true)
                    LynxGraphicsEngineRepository.setEglMultifileBlobCache(true)
                    LynxGraphicsEngineRepository.setHwuiHintManager(true)
                    LynxGraphicsEngineRepository.setHwuiSkipEmptyDamage(true)
                }
                "extreme" -> {
                    setGpuFreq(maxAvail.toLong() * 1_000_000L, maxAvail.toLong() * 1_000_000L)
                    setGpuBoostLevel(2)
                    setGpuThermalBypass(true)
                    setGpuBusAlwaysOn(true)
                    setGpuFramePacing(true)
                    setGpuIdleTimer(100)
                    setMaliDvfsMargin(30)
                    setFpsgoUltraRescue(true)
                    setMaliPowerPolicy("always_on")
                    setMaliCoreMask(true)
                    setAdrenoPwrLevel(0)
                    setAdrenoTzTargetLoad(50)
                    Shell.cmd(
                        "chmod 644 /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "echo 1 > /sys/module/ged/parameters/ged_monitor_3D_fence_disable 2>/dev/null; " +
                        "for d in /sys/devices/platform/*.mali /sys/devices/platform/*mali* /sys/class/misc/mali0/device; do " +
                        "[ -f \"${'$'}d/dvfs_period\" ] && echo 10 > \"${'$'}d/dvfs_period\" 2>/dev/null; done"
                    ).exec()
                    setSurfaceFlingerLatchUnsignaled(true)
                    setSurfaceFlingerDisableBackpressure(true)
                    QualcommAdrenoSiliconExt.setSptpPc(false)
                    QualcommAdrenoSiliconExt.setSkipSaveRestore(true)
                    QualcommAdrenoSiliconExt.setWakeNice(-20)
                    QualcommAdrenoSiliconExt.setGpuLlcSlice(true)
                    setAsyncShaderPipeline(true)
                    setTextureCacheSize(128)
                    setPureHwVsync(true)
                    LynxGraphicsEngineRepository.setEglMultifileBlobCache(true)
                    LynxGraphicsEngineRepository.setHwuiHintManager(true)
                    LynxGraphicsEngineRepository.setHwuiSkipEmptyDamage(true)
                }
            }
            true
        } catch (e: Exception) { false }
    }


    // ----------------------------------------------------------------
    //  Universal Compositor & HWUI Texture Cache Tweaks
    // ----------------------------------------------------------------

    suspend fun setTextureCacheSize(mb: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isTextureCacheSupported || !caps.hasResetprop) return@withContext false
            val validMb = mb.coerceIn(48, 128)
            val r1 = Shell.cmd(com.noir.lynx.hardware.GraphicsPipelineProbe.buildSetPropCommand("ro.hwui.texture_cache_size", validMb.toString(), readOnlyProp = true)).exec().isSuccess
            val r2 = Shell.cmd(com.noir.lynx.hardware.GraphicsPipelineProbe.buildSetPropCommand("ro.hwui.layer_cache_size", (validMb * 0.75).toInt().toString(), readOnlyProp = true)).exec().isSuccess
            val r3 = Shell.cmd(com.noir.lynx.hardware.GraphicsPipelineProbe.buildSetPropCommand("ro.hwui.path_cache_size", (validMb * 0.5).toInt().toString(), readOnlyProp = true)).exec().isSuccess
            r1 || r2 || r3
        } catch (e: Exception) { false }
    }

    suspend fun setAsyncShaderPipeline(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isAsyncShaderSupported) return@withContext false
            val delUnsafe = "${com.noir.lynx.hardware.GraphicsPipelineProbe.buildDeletePropCommand("debug.hwui.render_thread")}\n${com.noir.lynx.hardware.GraphicsPipelineProbe.buildDeletePropCommand("debug.hwui.use_buffer_age")}"
            // NEVER override debug.hwui.render_thread or debug.hwui.use_buffer_age (can corrupt rendering)
            val cmd = if (enabled) {
                "setprop debug.hwui.use_gpu_pixel_buffers true\n$delUnsafe"
            } else {
                "${com.noir.lynx.hardware.GraphicsPipelineProbe.buildDeletePropCommand("debug.hwui.use_gpu_pixel_buffers")}\n$delUnsafe"
            }
            Shell.cmd(cmd).exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setPureHwVsync(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isPureHwVsyncSupported) return@withContext false
            // debug.cpurend.vsync=false = Pure Hardware VSync (disable CPU rendering vsync)
            val v = if (enabled) "false" else "true"
            Shell.cmd("setprop debug.cpurend.vsync $v").exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun readNativeResolution(): Triple<String, String, Int> = withContext(Dispatchers.IO) {
        try {
            // Read current wm size and wm density
            val wmOut = Shell.cmd("wm size; wm density").exec().out.joinToString("\n")
            val physicalMatch = Regex("Physical size:\\s*(\\d+x\\d+)").find(wmOut)
            val overrideMatch = Regex("Override size:\\s*(\\d+x\\d+)").find(wmOut)
            val physicalDensity = Regex("Physical density:\\s*(\\d+)").find(wmOut)?.groupValues?.get(1)?.toIntOrNull() ?: 0

            val physical = physicalMatch?.groupValues?.get(1) ?: ""
            val current = overrideMatch?.groupValues?.get(1) ?: physical
            Triple(physical, current, physicalDensity)
        } catch (e: Exception) { Triple("", "", 0) }
    }

    suspend fun setDisplayRenderScale(preset: String): Boolean = withContext(Dispatchers.IO) {
        try {
            when (preset) {
                "native" -> {
                    // Reset to native resolution
                    val r1 = Shell.cmd("wm size reset").exec().isSuccess
                    val r2 = Shell.cmd("wm density reset").exec().isSuccess
                    r1 || r2
                }
                "720p_esports" -> {
                    val (physical, _, physDpi) = readNativeResolution()
                    val parts = physical.split("x")
                    val physW = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    val physH = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    if (physW <= 0 || physH <= 0 || physDpi <= 0) return@withContext false
                    val targetW = 720
                    if (physW <= targetW) return@withContext false
                    val targetH = ((physH.toFloat() / physW.toFloat()) * targetW).toInt().coerceIn(720, 4096)
                    val targetDpi = ((physDpi.toFloat() / physW.toFloat()) * targetW).toInt().coerceIn(200, 640)
                    val r1 = Shell.cmd("wm size ${ShellEscape.quote("${targetW}x${targetH}")}").exec().isSuccess
                    val r2 = Shell.cmd("wm density ${ShellEscape.quote(targetDpi.toString())}").exec().isSuccess
                    r1 && r2
                }
                "900p_balanced" -> {
                    val (physical, _, physDpi) = readNativeResolution()
                    val parts = physical.split("x")
                    val physW = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    val physH = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    if (physW <= 0 || physH <= 0 || physDpi <= 0) return@withContext false
                    val targetW = 900
                    if (physW <= targetW) return@withContext false
                    val targetH = ((physH.toFloat() / physW.toFloat()) * targetW).toInt().coerceIn(900, 4096)
                    val targetDpi = ((physDpi.toFloat() / physW.toFloat()) * targetW).toInt().coerceIn(230, 640)
                    val r1 = Shell.cmd("wm size ${ShellEscape.quote("${targetW}x${targetH}")}").exec().isSuccess
                    val r2 = Shell.cmd("wm density ${ShellEscape.quote(targetDpi.toString())}").exec().isSuccess
                    r1 && r2
                }
                else -> false
            }
        } catch (e: Exception) { false }
    }

    // ----------------------------------------------------------------
    //  Phase 1 Quick Wins: KSM (Kernel Same-page Merging)
    // ----------------------------------------------------------------


}
