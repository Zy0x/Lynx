package com.noir.lynx.safety

import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Universal guard that heals anomalous OEM/thermal-engine CPU max-frequency caps
 * (including stuck `thermal-cpufreq-*` / `cpufreq-cpu*` cooling devices capping
 * `scaling_max_freq` well below `cpuinfo_max_freq` in daily balance/auto mode),
 * upgrades partial MGLRU masks up to the kernel's maximum supported mask (`0x0007`,
 * `0x0003`, or `0x0001`), and keeps ZRAM swap-in latency free of read-ahead
 * amplification (`page-cluster = 0`, `read_ahead_kb = 0`).
 *
 * Safe across Qualcomm, MediaTek, Exynos, Tensor, Unisoc, and generic Linux kernels:
 * - Never touches clusters locked by the user or marked read-only (`0444`).
 * - Never touches `sysrst`, `shutdown`, `rst`, `battery`, `charger`, `gpu`, or `isolate` cooling devices.
 * - Never un-clamps CPU ceilings in `powersave`, `battery`, or `dormant` modes.
 * - Never un-clamps CPU ceilings while CPU/SoC temp >= 75°C or battery temp >= 44°C.
 */
object CpuCeilingAndVmGuard {

    private const val TAG = "CpuCeilingAndVmGuard"
    const val CPU_THERMAL_GUARD_C = 75f
    const val BATT_THERMAL_GUARD_C = 44f
    const val MIN_ANOMALY_DELTA_KHZ = 200_000L
    const val MIN_ANOMALY_RATIO_DEN = 10L
    const val RECONCILE_INTERVAL_MS = 90_000L
    const val FULL_MGLRU_MASK = 7

    private val reconcileMutex = Mutex()
    private val lastRunAtMs = AtomicLong(0L)
    private val maxSupportedMglruMask = AtomicInteger(FULL_MGLRU_MASK)

    private val PROTECTED_PROFILES = setOf("powersave", "battery", "dormant")
    private val FORBIDDEN_CDEV_TOKENS = listOf(
        "sysrst", "shutdown", "rst", "battery", "chg", "charger",
        "gpu", "devfreq", "isolate", "backlight", "panel", "modem",
    )

    data class ReconcileReport(
        val healedPolicies: Int = 0,
        val resetCoolingDevices: Int = 0,
        val skippedLockedPolicies: Int = 0,
        val cpuTempC: Float? = null,
        val battTempC: Float? = null,
        val mglruChanged: Boolean = false,
        val mglruMaxSupportedMask: Int = FULL_MGLRU_MASK,
        val pageClusterChanged: Boolean = false,
        val details: List<String> = emptyList(),
    )

    /**
     * Pure predicate deciding whether a CPU policy's `scaling_max_freq` is anomalously capped
     * below its hardware ceiling (`cpuinfo_max_freq`) and safe to restore.
     */
    fun isAnomalousCpuMaxCap(
        hwMaxKhz: Long,
        curMaxKhz: Long,
        profile: String,
        isUserLocked: Boolean,
        cpuTempC: Float?,
        battTempC: Float?,
    ): Boolean {
        if (hwMaxKhz <= 0L || curMaxKhz <= 0L || curMaxKhz >= hwMaxKhz) return false
        if (isUserLocked) return false
        val normalizedProfile = profile.trim().lowercase()
        if (normalizedProfile in PROTECTED_PROFILES) return false
        if (cpuTempC != null && cpuTempC >= CPU_THERMAL_GUARD_C) return false
        if (battTempC != null && battTempC >= BATT_THERMAL_GUARD_C) return false
        val threshold = maxOf(MIN_ANOMALY_DELTA_KHZ, hwMaxKhz / MIN_ANOMALY_RATIO_DEN)
        return (hwMaxKhz - curMaxKhz) >= threshold
    }

    /**
     * Returns true when a Linux cooling device `type` safely corresponds to cpufreq throttling
     * for one of the capped policy's `related_cpus`.
     */
    fun matchesPolicyCoolingDevice(cdevType: String, relatedCpus: Set<Int>): Boolean {
        val low = cdevType.trim().lowercase()
        if (low.isEmpty() || relatedCpus.isEmpty()) return false
        if (FORBIDDEN_CDEV_TOKENS.any { low.contains(it) }) return false
        return when {
            low.startsWith("thermal-cpufreq-") -> {
                val cpu = low.removePrefix("thermal-cpufreq-").toIntOrNull()
                cpu != null && cpu in relatedCpus
            }
            low.startsWith("cpufreq-cpu") -> {
                val cpu = low.removePrefix("cpufreq-cpu").toIntOrNull()
                cpu != null && cpu in relatedCpus
            }
            low.startsWith("cpufreq-") -> {
                val cpu = low.removePrefix("cpufreq-").toIntOrNull()
                cpu != null && cpu in relatedCpus
            }
            low == "cpu_adaptive" || low == "cpu-adaptive" -> true
            low.startsWith("cpu") && low.length > 3 && low.substring(3).all { it.isDigit() } -> {
                val cpu = low.substring(3).toIntOrNull()
                cpu != null && cpu in relatedCpus
            }
            else -> false
        }
    }

    /**
     * Parses Linux `/sys/kernel/mm/lru_gen/enabled` values such as `0x0007`, `0x0001`, `7`, `y`, `n`.
     */
    fun parseMglruMask(raw: String): Int? {
        val clean = raw.trim().lowercase()
        if (clean.isEmpty()) return null
        return when (clean) {
            "n", "false" -> 0
            "y", "true" -> 1
            else -> if (clean.startsWith("0x")) {
                clean.removePrefix("0x").toIntOrNull(16)
            } else {
                clean.toIntOrNull()
            }
        }
    }

    /**
     * Returns true when MGLRU should be upgraded toward [targetMaxMask] (up to `0x0007`).
     * Respects explicit user opt-out (`desiredEnabled = false`) and detected kernel ceiling.
     */
    fun needsMglruUpgrade(
        rawEnabled: String,
        desiredEnabled: Boolean = true,
        targetMaxMask: Int = FULL_MGLRU_MASK,
    ): Boolean {
        if (!desiredEnabled || targetMaxMask <= 0) return false
        val mask = parseMglruMask(rawEnabled) ?: return false
        return mask in 0 until targetMaxMask
    }

    /**
     * Convenience overload checking against the guard's internal last-run timestamp so callers
     * can skip expensive state reads when cooldown is still active.
     */
    fun canReconcileNow(
        isUserScrolling: Boolean = false,
        force: Boolean = false,
    ): Boolean = shouldReconcileNow(
        nowMs = System.currentTimeMillis(),
        lastRunMs = lastRunAtMs.get(),
        isUserScrolling = isUserScrolling,
        force = force,
    )

    /**
     * Rate-limiter to keep background reconciliation cheap and avoid running during active scroll.
     */
    fun shouldReconcileNow(
        nowMs: Long,
        lastRunMs: Long,
        isUserScrolling: Boolean,
        force: Boolean = false,
    ): Boolean {
        if (isUserScrolling) return false
        if (force || lastRunMs <= 0L) return true
        return (nowMs - lastRunMs) >= RECONCILE_INTERVAL_MS
    }

    /**
     * Normalizes raw kernel temperature values into °C.
     * Battery power_supply nodes normally expose decidegrees (e.g. `345` -> `34.5°C`),
     * while thermal_zone nodes normally expose millidegrees (e.g. `42100` -> `42.1°C`).
     */
    fun parseThermalTempC(raw: Long, isBatteryDeciC: Boolean = false): Float? {
        if (raw <= 0L || raw >= 150_000L) return null
        return when {
            raw >= 1_000L -> raw / 1_000f
            isBatteryDeciC -> raw / 10f
            else -> raw.toFloat()
        }
    }

    /**
     * Runs one batched, low-overhead root reconciliation pass when cooldown allows.
     */
    suspend fun reconcileIfNeeded(
        activeProfile: String,
        lockedPolicyIds: Set<Int> = emptySet(),
        desiredMglruEnabled: Boolean = true,
        isUserScrolling: Boolean = false,
        force: Boolean = false,
    ): ReconcileReport? = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        if (!shouldReconcileNow(nowMs, lastRunAtMs.get(), isUserScrolling, force)) {
            return@withContext null
        }
        if (!reconcileMutex.tryLock()) return@withContext null
        try {
            val recheckNow = System.currentTimeMillis()
            if (!shouldReconcileNow(recheckNow, lastRunAtMs.get(), isUserScrolling, force)) {
                return@withContext null
            }
            lastRunAtMs.set(recheckNow)

            val lockedSpace = lockedPolicyIds.joinToString(" ")
            val normalizedProfile = activeProfile.trim().lowercase().ifEmpty { "balance" }
            val allowCpuHeal = normalizedProfile !in PROTECTED_PROFILES
            val wantMglru = if (desiredMglruEnabled) 1 else 0
            val targetMglruMask = maxSupportedMglruMask.get()

            val script = buildReconcileScript(
                allowCpuHeal = allowCpuHeal,
                lockedIdsSpaceSeparated = lockedSpace,
                wantMglru = wantMglru,
                targetMglruMask = targetMglruMask,
                verboseReadback = force,
            )
            val res = Shell.cmd(script).exec()
            if (!res.isSuccess && res.out.isEmpty()) {
                return@withContext ReconcileReport()
            }

            val report = parseReport(res.out, targetMglruMask)
            if (report.mglruMaxSupportedMask in 1 until maxSupportedMglruMask.get()) {
                maxSupportedMglruMask.set(report.mglruMaxSupportedMask)
            }
            val shouldLog = force || report.healedPolicies > 0 || report.resetCoolingDevices > 0 ||
                report.mglruChanged || report.pageClusterChanged ||
                report.skippedLockedPolicies > 0 || report.details.isNotEmpty()
            if (shouldLog) {
                val summary = report.details.joinToString(" ; ").ifEmpty { "healthy" }
                Log.i(
                    TAG,
                    "profile=$normalizedProfile cpu=${report.cpuTempC ?: -1f}C batt=${report.battTempC ?: -1f}C " +
                        "healed=${report.healedPolicies} cdevReset=${report.resetCoolingDevices} " +
                        "lockedRo=${report.skippedLockedPolicies} mglruCap=0x${report.mglruMaxSupportedMask.toString(16)} " +
                        "mglruChanged=${report.mglruChanged} pcChanged=${report.pageClusterChanged} | $summary",
                )
            }
            report
        } catch (e: Exception) {
            Log.w(TAG, "reconcile failed: ${e.message}")
            null
        } finally {
            reconcileMutex.unlock()
        }
    }

    private fun parseReport(lines: List<String>, initialMaxMask: Int): ReconcileReport {
        var cpuTemp: Float? = null
        var battTemp: Float? = null
        var healed = 0
        var cdevReset = 0
        var lockedRo = 0
        var mglruChanged = false
        var detectedMaxMask = initialMaxMask
        var pcChanged = false
        val details = mutableListOf<String>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("THERM|") -> {
                    val cpuRaw = line.substringAfter("cpu=", "").substringBefore("|").toLongOrNull()
                    val battRaw = line.substringAfter("batt=", "").substringBefore("|").toLongOrNull()
                    if (cpuRaw != null && cpuRaw > 0L) cpuTemp = cpuRaw.toFloat()
                    if (battRaw != null && battRaw > 0L) battTemp = battRaw / 10f
                }
                line.startsWith("CDEV|") -> {
                    val before = line.substringAfter("before=", "").substringBefore("|")
                    val after = line.substringAfter("after=", "").substringBefore("|")
                    if (before != after) cdevReset++
                    details.add(line)
                }
                line.startsWith("CPU|") -> {
                    val status = line.substringAfter("status=", "").substringBefore("|")
                    when (status) {
                        "HEALED", "PARTIAL" -> {
                            healed++
                            details.add(line)
                        }
                        "LOCKED_RO" -> {
                            lockedRo++
                            details.add(line)
                        }
                    }
                }
                line.startsWith("MGLRU|") -> {
                    val before = line.substringAfter("before=", "").substringBefore("|")
                    val after = line.substringAfter("after=", "").substringBefore("|")
                    if (before.isNotEmpty() && after.isNotEmpty() && before != after) {
                        mglruChanged = true
                    }
                    details.add(line)
                }
                line.startsWith("MGLRU_CAP|") -> {
                    val cap = line.substringAfter("max=", "").substringBefore("|").toIntOrNull()
                    if (cap != null && cap in 1..FULL_MGLRU_MASK) {
                        detectedMaxMask = cap
                    }
                    details.add(line)
                }
                line.startsWith("PC|") -> {
                    val before = line.substringAfter("before=", "").substringBefore("|")
                    val after = line.substringAfter("after=", "").substringBefore("|")
                    if (before.isNotEmpty() && after.isNotEmpty() && before != after) {
                        pcChanged = true
                    }
                    details.add(line)
                }
                line.startsWith("ZRAM_RA|") || line.startsWith("MSM_PERF|") ||
                    line.startsWith("TZ_BIND|") || line.startsWith("TZ_HEAL|") ||
                    line.startsWith("ZRAM|") -> {
                    details.add(line)
                }
            }
        }
        return ReconcileReport(
            healedPolicies = healed,
            resetCoolingDevices = cdevReset,
            skippedLockedPolicies = lockedRo,
            cpuTempC = cpuTemp,
            battTempC = battTemp,
            mglruChanged = mglruChanged,
            mglruMaxSupportedMask = detectedMaxMask,
            pageClusterChanged = pcChanged,
            details = details,
        )
    }

    private fun buildReconcileScript(
        allowCpuHeal: Boolean,
        lockedIdsSpaceSeparated: String,
        wantMglru: Int,
        targetMglruMask: Int,
        verboseReadback: Boolean,
    ): String {
        val allowCpuFlag = if (allowCpuHeal) 1 else 0
        val verboseFlag = if (verboseReadback) 1 else 0
        val cpuGuardInt = CPU_THERMAL_GUARD_C.toInt()
        val battGuardDeci = (BATT_THERMAL_GUARD_C * 10f).toInt()
        return """
            allow_cpu=$allowCpuFlag
            locked_ids=" $lockedIdsSpaceSeparated "
            want_mglru=$wantMglru
            target_mglru=$targetMglruMask
            verbose=$verboseFlag

            # 1. Zero-fork thermal read (max CPU/SoC °C, battery decidegrees °C)
            cpu_c=0
            for tz in /sys/class/thermal/thermal_zone*; do
                [ -r "${'$'}tz/type" ] && [ -r "${'$'}tz/temp" ] || continue
                read -r t_type < "${'$'}tz/type" 2>/dev/null || continue
                t_low=$(printf '%s' "${'$'}t_type" | tr '[:upper:]' '[:lower:]')
                case "${'$'}t_low" in
                    *skin*|*batt*|*chg*|*usb*|*pmic*|*xo*) continue ;;
                    *cpu*|*soc*|*tsens*|*mtktscpu*|*cluster*|*kryo*|*big*|*little*|*prime*|*core*|*exynos*|*die*|*tj*)
                        read -r t_raw < "${'$'}tz/temp" 2>/dev/null || continue
                        case "${'$'}t_raw" in ''|*[!0-9-]*) continue ;; esac
                        if [ "${'$'}t_raw" -gt 0 ] && [ "${'$'}t_raw" -lt 150000 ]; then
                            if [ "${'$'}t_raw" -ge 1000 ]; then
                                t_c=$((t_raw / 1000))
                            else
                                t_c=${'$'}t_raw
                            fi
                            [ "${'$'}t_c" -gt "${'$'}cpu_c" ] && cpu_c=${'$'}t_c
                        fi
                        ;;
                esac
            done

            batt_dc=0
            if [ -r /sys/class/power_supply/battery/temp ]; then
                read -r b_raw < /sys/class/power_supply/battery/temp 2>/dev/null
                case "${'$'}b_raw" in
                    ''|*[!0-9-]*) ;;
                    *)
                        if [ "${'$'}b_raw" -gt 0 ] && [ "${'$'}b_raw" -lt 150000 ]; then
                            if [ "${'$'}b_raw" -ge 1000 ]; then
                                batt_dc=$((b_raw / 100))
                            else
                                batt_dc=${'$'}b_raw
                            fi
                        fi
                        ;;
                esac
            fi
            echo "THERM|cpu=${'$'}cpu_c|batt=${'$'}batt_dc"

            # 2. Universal CPU scaling_max_freq anomaly healing (+ stuck cooling_device reset)
            can_heal=${'$'}allow_cpu
            [ "${'$'}cpu_c" -ge $cpuGuardInt ] 2>/dev/null && can_heal=0
            [ "${'$'}batt_dc" -ge $battGuardDeci ] 2>/dev/null && can_heal=0

            if [ "${'$'}can_heal" = "1" ]; then
                has_ppm_hard=0
                has_ppm_user=0
                [ -e /proc/ppm/policy/hard_userlimit_max_cpu_freq ] && has_ppm_hard=1
                [ -e /proc/ppm/policy/userlimit_max_cpu_freq ] && has_ppm_user=1
                msm_max_node=/sys/module/msm_performance/parameters/cpu_max_freq
                c_idx=0
                for p in /sys/devices/system/cpu/cpufreq/policy*; do
                    [ -d "${'$'}p" ] || continue
                    pid="${'$'}{p##*policy}"
                    cur_idx=${'$'}c_idx
                    c_idx=$((c_idx + 1))

                    case "${'$'}locked_ids" in
                        *" ${'$'}pid "*) continue ;;
                    esac

                    [ -r "${'$'}p/cpuinfo_max_freq" ] && [ -r "${'$'}p/scaling_max_freq" ] || continue
                    read -r hw_max < "${'$'}p/cpuinfo_max_freq" 2>/dev/null || continue
                    read -r cur_max < "${'$'}p/scaling_max_freq" 2>/dev/null || continue
                    case "${'$'}hw_max" in ''|*[!0-9]*) continue ;; esac
                    case "${'$'}cur_max" in ''|*[!0-9]*) continue ;; esac
                    if [ "${'$'}hw_max" -le 0 ] || [ "${'$'}cur_max" -le 0 ] || [ "${'$'}cur_max" -ge "${'$'}hw_max" ]; then
                        continue
                    fi

                    delta=$((hw_max - cur_max))
                    pct_thr=$((hw_max / $MIN_ANOMALY_RATIO_DEN))
                    thr=$MIN_ANOMALY_DELTA_KHZ
                    [ "${'$'}pct_thr" -gt "${'$'}thr" ] && thr=${'$'}pct_thr
                    if [ "${'$'}delta" -lt "${'$'}thr" ]; then
                        continue
                    fi

                    # Do not override read-only 0444 locks (preserve intentional user locks across process restarts)
                    mode_u=$(ls -l "${'$'}p/scaling_max_freq" 2>/dev/null | cut -c3)
                    if [ "${'$'}mode_u" = "-" ]; then
                        echo "CPU|p=${'$'}pid|before=${'$'}cur_max|after=${'$'}cur_max|hw=${'$'}hw_max|status=LOCKED_RO"
                        continue
                    fi

                    # 2a. Clear stuck thermal-cpufreq-* / cpufreq-cpu* / cpu_adaptive cooling devices for this policy
                    rel_cpus="${'$'}pid"
                    [ -r "${'$'}p/related_cpus" ] && read -r rel_cpus < "${'$'}p/related_cpus" 2>/dev/null
                    rel_pad=" ${'$'}rel_cpus "
                    for cd in /sys/class/thermal/cooling_device*; do
                        [ -r "${'$'}cd/type" ] && [ -e "${'$'}cd/cur_state" ] || continue
                        read -r cd_type < "${'$'}cd/type" 2>/dev/null || continue
                        cd_low=$(printf '%s' "${'$'}cd_type" | tr '[:upper:]' '[:lower:]')
                        case "${'$'}cd_low" in
                            *sysrst*|*shutdown*|*rst*|*battery*|*chg*|*charger*|*gpu*|*devfreq*|*isolate*|*backlight*|*panel*|*modem*) continue ;;
                        esac
                        cd_match=0
                        case "${'$'}cd_low" in
                            thermal-cpufreq-*)
                                c_cpu="${'$'}{cd_low#thermal-cpufreq-}"
                                case "${'$'}rel_pad" in *" ${'$'}c_cpu "*) cd_match=1 ;; esac
                                ;;
                            cpufreq-cpu*)
                                c_cpu="${'$'}{cd_low#cpufreq-cpu}"
                                case "${'$'}rel_pad" in *" ${'$'}c_cpu "*) cd_match=1 ;; esac
                                ;;
                            cpufreq-*)
                                c_cpu="${'$'}{cd_low#cpufreq-}"
                                case "${'$'}rel_pad" in *" ${'$'}c_cpu "*) cd_match=1 ;; esac
                                ;;
                            cpu_adaptive|cpu-adaptive)
                                cd_match=1
                                ;;
                            cpu[0-9]*)
                                c_cpu="${'$'}{cd_low#cpu}"
                                case "${'$'}c_cpu" in
                                    ''|*[!0-9]*) ;;
                                    *) case "${'$'}rel_pad" in *" ${'$'}c_cpu "*) cd_match=1 ;; esac ;;
                                esac
                                ;;
                        esac
                        [ "${'$'}cd_match" = "1" ] || continue
                        read -r cd_cur < "${'$'}cd/cur_state" 2>/dev/null || cd_cur=0
                        cd_min=0
                        [ -r "${'$'}cd/min_state" ] && read -r cd_min < "${'$'}cd/min_state" 2>/dev/null
                        case "${'$'}cd_cur" in ''|*[!0-9]*) cd_cur=0 ;; esac
                        case "${'$'}cd_min" in ''|*[!0-9]*) cd_min=0 ;; esac
                        if [ "${'$'}cd_cur" -gt 0 ] || [ "${'$'}cd_min" -gt 0 ]; then
                            cd_name=$(basename "${'$'}cd")
                            [ -e "${'$'}cd/min_state" ] && [ "${'$'}cd_min" -gt 0 ] && echo 0 > "${'$'}cd/min_state" 2>/dev/null
                            cd_err=$(echo 0 2>&1 > "${'$'}cd/cur_state" || true)
                            read -r cd_after < "${'$'}cd/cur_state" 2>/dev/null
                            # If direct write stayed pinned (e.g. stale user_space thermal_zone instance->target),
                            # safely raise premature passive skin trip (<55C) to 60C and restore step_wise so the
                            # kernel itself clears instance->target while preserving hardware protection (never mode=disabled).
                            case "${'$'}cd_after" in ''|*[!0-9]*) cd_after=0 ;; esac
                            if [ "${'$'}cd_after" -gt 0 ]; then
                                tz_did_heal=0
                                for tz in /sys/class/thermal/thermal_zone*; do
                                    [ -r "${'$'}tz/type" ] && [ -r "${'$'}tz/policy" ] || continue
                                    bound=0
                                    for c_link in "${'$'}tz"/cdev*; do
                                        [ -L "${'$'}c_link" ] || continue
                                        case "$(readlink "${'$'}c_link" 2>/dev/null)" in
                                            *"/${'$'}cd_name"|"${'$'}cd_name") bound=1; break ;;
                                        esac
                                    done
                                    [ "${'$'}bound" = "1" ] || continue
                                    read -r tz_t < "${'$'}tz/type" 2>/dev/null || continue
                                    tz_low=$(printf '%s' "${'$'}tz_t" | tr '[:upper:]' '[:lower:]')
                                    case "${'$'}tz_low" in
                                        *lowf*|*cpu*|*soc*|*batt*|*chg*|*bms*|*tsens*|*pmic*|*gpu*|*camera*|*video*|*mdm*|*critical*|*shutdown*) continue ;;
                                    esac
                                    read -r tz_pol < "${'$'}tz/policy" 2>/dev/null || tz_pol=""
                                    is_skin_step=0
                                    case "${'$'}tz_low" in
                                        *quiet-therm-step*|*skin-therm-step*|*skin_therm*) is_skin_step=1 ;;
                                    esac
                                    if [ "${'$'}is_skin_step" != "1" ] && [ "${'$'}tz_pol" != "user_space" ]; then
                                        continue
                                    fi
                                    read -r tz_temp < "${'$'}tz/temp" 2>/dev/null || tz_temp=0
                                    case "${'$'}tz_temp" in ''|*[!0-9-]*) continue ;; esac
                                    [ "${'$'}tz_temp" -ge 55000 ] 2>/dev/null && continue
                                    tz_t0_before=""
                                    tz_t0_after=""
                                    for tp_idx in 0 1 2 3; do
                                        tp_file="${'$'}tz/trip_point_${'$'}{tp_idx}_temp"
                                        tp_type_file="${'$'}tz/trip_point_${'$'}{tp_idx}_type"
                                        [ -e "${'$'}tp_file" ] || continue
                                        tp_type="passive"
                                        [ -r "${'$'}tp_type_file" ] && read -r tp_type < "${'$'}tp_type_file" 2>/dev/null
                                        [ "${'$'}tp_type" = "passive" ] || continue
                                        read -r tp_val < "${'$'}tp_file" 2>/dev/null || continue
                                        case "${'$'}tp_val" in ''|*[!0-9]*) continue ;; esac
                                        [ "${'$'}tp_idx" = "0" ] && tz_t0_before="${'$'}tp_val"
                                        if [ "${'$'}tp_val" -gt 0 ] && [ "${'$'}tp_val" -lt 55000 ]; then
                                            echo 60000 > "${'$'}tp_file" 2>/dev/null
                                        fi
                                        [ "${'$'}tp_idx" = "0" ] && read -r tz_t0_after < "${'$'}tp_file" 2>/dev/null
                                    done
                                    tz_pol_after="${'$'}tz_pol"
                                    avail_pols=""
                                    [ -r "${'$'}tz/available_policies" ] && read -r avail_pols < "${'$'}tz/available_policies" 2>/dev/null
                                    case " ${'$'}avail_pols " in
                                        *" step_wise "*)
                                            # Ensure mode remains enabled (never disabled, avoids JEITA -274C fault)
                                            [ -e "${'$'}tz/mode" ] && echo enabled > "${'$'}tz/mode" 2>/dev/null
                                            echo step_wise > "${'$'}tz/policy" 2>/dev/null
                                            read -r tz_pol_after < "${'$'}tz/policy" 2>/dev/null
                                            tz_did_heal=1
                                            ;;
                                    esac
                                    echo "TZ_HEAL|zone=$(basename "${'$'}tz")|type=${'$'}tz_t|temp=${'$'}tz_temp|pol=${'$'}tz_pol->${'$'}tz_pol_after|t0=${'$'}tz_t0_before->${'$'}tz_t0_after"
                                done
                                if [ "${'$'}tz_did_heal" = "1" ]; then
                                    sleep 1
                                    echo 0 > "${'$'}cd/cur_state" 2>/dev/null
                                    read -r cd_after < "${'$'}cd/cur_state" 2>/dev/null
                                    # step_wise decrements 1 step per poll; allow quick extra drain up to 5 steps
                                    step_i=0
                                    while [ "${'$'}step_i" -lt 5 ]; do
                                        case "${'$'}cd_after" in ''|0|*[!0-9]*) break ;; esac
                                        echo 0 > "${'$'}cd/cur_state" 2>/dev/null
                                        read -r cd_after < "${'$'}cd/cur_state" 2>/dev/null
                                        [ "${'$'}cd_after" = "0" ] && break
                                        sleep 1
                                        step_i=$((step_i + 1))
                                    done
                                fi
                            fi
                            cd_e_clean=$(printf '%s' "${'$'}cd_err" | tr '\r\n|' '   ')
                            echo "CDEV|p=${'$'}pid|id=${'$'}cd_name|type=${'$'}cd_type|before=${'$'}cd_cur|after=${'$'}cd_after|err=${'$'}cd_e_clean"
                        fi
                    done

                    # 2b. Release Qualcomm msm_performance per-core ceiling if capping this policy
                    if [ -r "${'$'}msm_max_node" ] && [ -n "${'$'}rel_cpus" ]; then
                        read -r msm_before < "${'$'}msm_max_node" 2>/dev/null
                        msm_patch=""
                        for cpu_n in ${'$'}rel_cpus; do
                            for tok in ${'$'}msm_before; do
                                case "${'$'}tok" in
                                    "${'$'}cpu_n:"*)
                                        cap="${'$'}{tok#*:}"
                                        case "${'$'}cap" in ''|*[!0-9]*) continue ;; esac
                                        if [ "${'$'}cap" -gt 0 ] && [ "${'$'}cap" -lt "${'$'}hw_max" ]; then
                                            msm_patch="${'$'}msm_patch ${'$'}cpu_n:${'$'}hw_max"
                                        fi
                                        ;;
                                esac
                            done
                        done
                        if [ -n "${'$'}msm_patch" ]; then
                            echo "${'$'}{msm_patch# }" > "${'$'}msm_max_node" 2>/dev/null
                            read -r msm_after < "${'$'}msm_max_node" 2>/dev/null
                            echo "MSM_PERF|before=${'$'}msm_before|after=${'$'}msm_after"
                        fi
                    fi

                    # 2c. Release MediaTek PPM userlimit ceiling if present
                    [ "${'$'}has_ppm_hard" = "1" ] && echo "${'$'}cur_idx ${'$'}hw_max" > /proc/ppm/policy/hard_userlimit_max_cpu_freq 2>/dev/null
                    [ "${'$'}has_ppm_user" = "1" ] && echo "${'$'}cur_idx ${'$'}hw_max" > /proc/ppm/policy/userlimit_max_cpu_freq 2>/dev/null

                    # 2d. Write hardware max back to scaling_max_freq and verify readback
                    echo "${'$'}hw_max" > "${'$'}p/scaling_max_freq" 2>/dev/null
                    read -r after_max < "${'$'}p/scaling_max_freq" 2>/dev/null
                    if [ "${'$'}after_max" = "${'$'}hw_max" ]; then
                        echo "CPU|p=${'$'}pid|before=${'$'}cur_max|after=${'$'}after_max|hw=${'$'}hw_max|status=HEALED"
                    else
                        echo "CPU|p=${'$'}pid|before=${'$'}cur_max|after=${'$'}after_max|hw=${'$'}hw_max|status=PARTIAL"
                        for tz in /sys/class/thermal/thermal_zone*; do
                            [ -r "${'$'}tz/type" ] || continue
                            read -r tz_t < "${'$'}tz/type" 2>/dev/null || continue
                            case "${'$'}tz_t" in
                                *quiet-therm-step*|*skin-therm-step*)
                                    read -r tz_temp < "${'$'}tz/temp" 2>/dev/null
                                    read -r tz_pol < "${'$'}tz/policy" 2>/dev/null
                                    read -r tz_trip0 < "${'$'}tz/trip_point_0_temp" 2>/dev/null
                                    echo "TZ_BIND|zone=$(basename "${'$'}tz")|type=${'$'}tz_t|temp=${'$'}tz_temp|pol=${'$'}tz_pol|trip0=${'$'}tz_trip0"
                                    ;;
                            esac
                        done
                    fi
                done
            fi

            # 3. Full MGLRU bitmask upgrade (probes 7 -> 3 -> y -> 1; honors user opt-out in config.json)
            mglru_user_off=0
            for cfgp in /data/adb/modules/Lynx/config.json /data/adb/lynx/config.json; do
                if [ -r "${'$'}cfgp" ] && grep -qE '"mglru_enabled"[[:space:]]*:[[:space:]]*false' "${'$'}cfgp" 2>/dev/null; then
                    mglru_user_off=1
                    break
                fi
            done
            if [ "${'$'}want_mglru" = "1" ] && [ "${'$'}mglru_user_off" = "0" ] && [ -e /sys/kernel/mm/lru_gen/enabled ]; then
                read -r mg_before < /sys/kernel/mm/lru_gen/enabled 2>/dev/null
                mg_low=$(printf '%s' "${'$'}mg_before" | tr '[:upper:]' '[:lower:]')
                mg_val=-1
                case "${'$'}mg_low" in
                    n|false) mg_val=0 ;;
                    y|true) mg_val=1 ;;
                    0x*) mg_val=$(printf '%d' "${'$'}mg_low" 2>/dev/null || echo -1) ;;
                    [0-9]*) mg_val=${'$'}mg_low ;;
                esac
                if [ "${'$'}mg_val" -ge 0 ] && [ "${'$'}mg_val" -lt "${'$'}target_mglru" ] 2>/dev/null; then
                    mg_after="${'$'}mg_before"
                    mg_err7=""
                    mg_err3=""
                    if [ "${'$'}target_mglru" -ge 7 ]; then
                        mg_err7=$(echo 7 2>&1 > /sys/kernel/mm/lru_gen/enabled || true)
                        read -r mg_after < /sys/kernel/mm/lru_gen/enabled 2>/dev/null
                        mg_alow=$(printf '%s' "${'$'}mg_after" | tr '[:upper:]' '[:lower:]')
                        mg_aval=-1
                        case "${'$'}mg_alow" in
                            n|false) mg_aval=0 ;;
                            y|true) mg_aval=1 ;;
                            0x*) mg_aval=$(printf '%d' "${'$'}mg_alow" 2>/dev/null || echo -1) ;;
                            [0-9]*) mg_aval=${'$'}mg_alow ;;
                        esac
                    else
                        mg_aval=${'$'}mg_val
                    fi
                    if [ "${'$'}mg_aval" -lt 3 ] && [ "${'$'}target_mglru" -ge 3 ]; then
                        mg_err3=$(echo 3 2>&1 > /sys/kernel/mm/lru_gen/enabled || true)
                        read -r mg_after < /sys/kernel/mm/lru_gen/enabled 2>/dev/null
                        mg_alow=$(printf '%s' "${'$'}mg_after" | tr '[:upper:]' '[:lower:]')
                        case "${'$'}mg_alow" in
                            n|false) mg_aval=0 ;;
                            y|true) mg_aval=1 ;;
                            0x*) mg_aval=$(printf '%d' "${'$'}mg_alow" 2>/dev/null || echo -1) ;;
                            [0-9]*) mg_aval=${'$'}mg_alow ;;
                        esac
                    fi
                    if [ "${'$'}mg_aval" -lt 1 ]; then
                        echo y > /sys/kernel/mm/lru_gen/enabled 2>/dev/null || echo 1 > /sys/kernel/mm/lru_gen/enabled 2>/dev/null
                        read -r mg_after < /sys/kernel/mm/lru_gen/enabled 2>/dev/null
                        mg_alow=$(printf '%s' "${'$'}mg_after" | tr '[:upper:]' '[:lower:]')
                        case "${'$'}mg_alow" in
                            n|false) mg_aval=0 ;;
                            y|true) mg_aval=1 ;;
                            0x*) mg_aval=$(printf '%d' "${'$'}mg_alow" 2>/dev/null || echo -1) ;;
                            [0-9]*) mg_aval=${'$'}mg_alow ;;
                        esac
                    fi
                    echo "MGLRU|before=${'$'}mg_before|after=${'$'}mg_after"
                    if [ "${'$'}mg_aval" -ge 1 ] && [ "${'$'}mg_aval" -lt "${'$'}target_mglru" ]; then
                        mg_e7=$(printf '%s' "${'$'}mg_err7" | tr '\r\n|' '   ')
                        mg_e3=$(printf '%s' "${'$'}mg_err3" | tr '\r\n|' '   ')
                        echo "MGLRU_CAP|max=${'$'}mg_aval|err7=${'$'}mg_e7|err3=${'$'}mg_e3"
                    fi
                elif [ "${'$'}verbose" = "1" ]; then
                    echo "MGLRU|before=${'$'}mg_before|after=${'$'}mg_before"
                fi
            fi

            # 4. ZRAM page-cluster=0 and read_ahead_kb=0 (string check avoids 32-bit mksh overflow on >=4GB ZRAM)
            zram_sz=0
            [ -r /sys/block/zram0/disksize ] && read -r zram_sz < /sys/block/zram0/disksize 2>/dev/null
            zram_active=0
            case "${'$'}zram_sz" in ''|0|*[!0-9]*) ;; *) zram_active=1 ;; esac
            [ "${'$'}verbose" = "1" ] && echo "ZRAM|disksize=${'$'}zram_sz|active=${'$'}zram_active"
            if [ "${'$'}zram_active" = "1" ]; then
                if [ -e /proc/sys/vm/page-cluster ]; then
                    read -r pc_before < /proc/sys/vm/page-cluster 2>/dev/null
                    if [ "${'$'}pc_before" != "0" ]; then
                        echo 0 > /proc/sys/vm/page-cluster 2>/dev/null
                        read -r pc_after < /proc/sys/vm/page-cluster 2>/dev/null
                        echo "PC|before=${'$'}pc_before|after=${'$'}pc_after"
                    elif [ "${'$'}verbose" = "1" ]; then
                        echo "PC|before=${'$'}pc_before|after=${'$'}pc_before"
                    fi
                fi
                for ra_node in /sys/block/zram0/queue/read_ahead_kb /sys/class/block/zram0/bdi/read_ahead_kb; do
                    if [ -e "${'$'}ra_node" ]; then
                        read -r ra_before < "${'$'}ra_node" 2>/dev/null
                        if [ "${'$'}ra_before" != "0" ]; then
                            echo 0 > "${'$'}ra_node" 2>/dev/null
                            read -r ra_after < "${'$'}ra_node" 2>/dev/null
                            echo "ZRAM_RA|node=${'$'}ra_node|before=${'$'}ra_before|after=${'$'}ra_after"
                        elif [ "${'$'}verbose" = "1" ]; then
                            echo "ZRAM_RA|node=${'$'}ra_node|before=${'$'}ra_before|after=${'$'}ra_before"
                        fi
                    fi
                done
            fi
        """.trimIndent()
    }
}
