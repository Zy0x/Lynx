package com.noir.lynx.feature.battery.ui

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic 2-decimal (0.01%) battery SOC precision engine for
 * Hyper Charge & Turbo Charge displays.
 *
 * Guarantees:
 * 1. Integer digit (`centi / 100`) is ALWAYS locked to Android `baseLevel` (`0..100`).
 * 2. Tier 1 (`kernel_gm30_centi`) reads exact GM30 `ui_soc_centi = clamp(ui_old_soc + 50, low, high)`
 *    matching `mtk_battery_core.c`: `gm.ui_soc = (daemon_ui_soc + 50) / 100`.
 * 3. Tier 2 (`fg_charge_counter`) uses real sub-percent Coulomb counters when hardware exposes
 *    non-quantized uAh resolution close to `baseLevel`.
 * 4. Tier 3 (`coulomb_fallback`) safely integrates battery current capped at `.95`.
 * 5. Micro-horizon + asymptotic brake prevents sprinting to `.99` and freezing; monotonic lock
 *    prevents backward jumps on transient FG/current fluctuations while `rawCurrentMa > 0`.
 */
data class HyperSocPrecisionState(
    val baseLevel: Int = -1,
    val displayFloatCenti: Double = 0.0,
    val displayCenti: Int = 0,
    val lastAnchorCenti: Int = -1,
    val sourceTier: Int = 3
)

object HyperSocPrecision {

    fun parseKernelSocCenti(raw: String, baseLevel: Int): Int? {
        if (raw.isBlank()) return null
        val level = baseLevel.coerceIn(0, 100)
        val low = level * 100
        val high = if (level >= 100) 10_000 else low + 99

        val tokens = raw.trim().split(Regex("\\s+"))
        for (token in tokens) {
            if (token.startsWith("ui_soc_centi=")) {
                val parsed = token.removePrefix("ui_soc_centi=").trim().toIntOrNull() ?: continue
                if (parsed in 0..10_000) {
                    return parsed.coerceIn(low, high)
                }
            }
        }
        return null
    }

    fun resolveSubpercentFromCoulomb(
        chargeCounterUah: Long,
        chargeFullUah: Long,
        baseLevel: Int
    ): Int? {
        if (chargeFullUah <= 100_000L || chargeCounterUah <= 0L) return null
        // Reject MTK GM30-style integer-quantized charge_counter (capacity * full / 100).
        if ((chargeCounterUah * 100L) % chargeFullUah == 0L) return null

        val level = baseLevel.coerceIn(0, 100)
        val low = level * 100
        val high = if (level >= 100) 10_000 else low + 99
        val centi = ((chargeCounterUah.toDouble() * 10_000.0) / chargeFullUah.toDouble()).toInt()
        if (abs(centi - low) > 150) return null
        return centi.coerceIn(low, high)
    }

    fun isFastHardwareProtocolName(protocol: String): Boolean {
        if (protocol.isBlank()) return false
        val p = protocol.uppercase()
        if (p.contains("STANDARD") || p.contains("STANDAR") || p.contains("BATTERY") || p.contains("PC")) {
            return false
        }
        return p.contains("SUPER") ||
            p.contains("TURBO") ||
            p.contains("HYPER") ||
            p.contains("PD") ||
            p.contains("PPS") ||
            p.contains("QUICK CHARGE") ||
            p.contains("QC") ||
            p.contains("VOOC") ||
            p.contains("DART") ||
            p.contains("PE+") ||
            p.contains("PUMP") ||
            p.contains("SFC") ||
            p.contains("HIGH CURRENT")
    }

    fun isHyperDecimalChargingEligible(
        isCharging: Boolean,
        isBypass: Boolean,
        baseLevel: Int,
        liveWatts: Float,
        effectiveCurrentMa: Float,
        adapterVoltageMv: Int,
        kernelRfcFastTa: Boolean,
        isPdContract: Boolean,
        isFastHardwareProtocol: Boolean,
        activeChargingMode: String,
        kernelHyperCharge: Boolean
    ): Boolean {
        if (!isCharging || isBypass) return false

        val hyperModeActive = activeChargingMode.equals("hyper", ignoreCase = true) || kernelHyperCharge
        val fastAdapterHw = kernelRfcFastTa || isPdContract || adapterVoltageMv >= 7500

        return (hyperModeActive && (liveWatts >= 10f || effectiveCurrentMa >= 1800f || fastAdapterHw)) ||
            (fastAdapterHw && (liveWatts >= 4f || effectiveCurrentMa >= 300f || baseLevel >= 85)) ||
            (isFastHardwareProtocol && (liveWatts >= 12f || effectiveCurrentMa >= 2000f)) ||
            liveWatts >= 15f
    }

    fun stepHyperSocCenti(
        prev: HyperSocPrecisionState,
        baseLevel: Int,
        anchorCenti: Int?,
        sourceTier: Int,
        elapsedSeconds: Double,
        rawCurrentMa: Int,
        fullChargeUah: Long
    ): HyperSocPrecisionState {
        val level = baseLevel.coerceIn(0, 100)
        val low = level * 100
        val high = if (level >= 100) 10_000 else low + 99
        val safeAnchor = anchorCenti?.coerceIn(low, high)

        if (level >= 100) {
            return HyperSocPrecisionState(
                baseLevel = 100,
                displayFloatCenti = 10_000.0,
                displayCenti = 10_000,
                lastAnchorCenti = safeAnchor ?: 10_000,
                sourceTier = sourceTier
            )
        }

        // First sample or base integer level changed: re-anchor cleanly on UI integer boundary.
        if (prev.baseLevel < 0 || prev.baseLevel != level) {
            val initCenti = safeAnchor ?: low
            return HyperSocPrecisionState(
                baseLevel = level,
                displayFloatCenti = initCenti.toDouble(),
                displayCenti = initCenti,
                lastAnchorCenti = safeAnchor ?: -1,
                sourceTier = sourceTier
            )
        }

        // Plugged in under heavy load causing net cell drain: pause upward drift completely.
        if (rawCurrentMa <= 0) {
            val holdInt = prev.displayCenti.coerceIn(low, high)
            return prev.copy(
                displayFloatCenti = prev.displayFloatCenti.coerceIn(low.toDouble(), high.toDouble()),
                displayCenti = holdInt,
                lastAnchorCenti = safeAnchor ?: prev.lastAnchorCenti,
                sourceTier = sourceTier
            )
        }

        val currentFloat = prev.displayFloatCenti.coerceIn(low.toDouble(), high.toDouble())
        val effectiveFullUah = if (fullChargeUah in 100_000L..30_000_000L) fullChargeUah.toDouble() else 4_500_000.0
        val safeDt = elapsedSeconds.coerceIn(0.0, 1.5)
        // Exact electrochemistry delta in centi-percent (0.01% units):
        // deltaCenti = (I_uA * dt / 3600) / effectiveFullUah * 10000
        val rawDeltaCenti = (rawCurrentMa.toDouble() * 1000.0 * safeDt / 3600.0) / effectiveFullUah * 10_000.0

        val nextFloat: Double = if (safeAnchor != null) {
            val anchorDouble = safeAnchor.toDouble()
            // Hardware anchor climbed ahead -> smooth catch-up glide (avoids sudden jumps).
            val caughtUp = if (anchorDouble > currentFloat) {
                val gap = anchorDouble - currentFloat
                val step = max(gap * 0.40, min(gap, 0.85))
                min(anchorDouble, currentFloat + step)
            } else {
                // Monotonic hold if FG anchor momentarily reads slightly below displayed float.
                currentFloat
            }

            val microCeiling = if (safeAnchor >= high) {
                high.toDouble()
            } else {
                min(safeAnchor + 12, min(low + 98, high)).toDouble()
            }

            if (caughtUp < microCeiling && anchorDouble <= currentFloat + 0.01) {
                val headroomRatio = ((microCeiling - caughtUp) / 12.0).coerceIn(0.05, 1.0)
                val endBrake = if (caughtUp > (low + 90).toDouble()) {
                    ((high.toDouble() - caughtUp) / 10.0).coerceIn(0.08, 1.0)
                } else {
                    1.0
                }
                val adv = min(rawDeltaCenti * headroomRatio * endBrake, microCeiling - caughtUp)
                caughtUp + adv
            } else {
                caughtUp
            }
        } else {
            // Tier 3 stock-kernel fallback without hardware sub-percent anchor:
            // Strictly cap at .95 and apply strong asymptotic braking above .80.
            val fallbackCap = min(low + 95, high).toDouble()
            if (currentFloat < fallbackCap) {
                val brake = if (currentFloat > (low + 80).toDouble()) {
                    ((fallbackCap - currentFloat) / 15.0).coerceIn(0.06, 1.0)
                } else {
                    1.0
                }
                currentFloat + min(rawDeltaCenti * brake, fallbackCap - currentFloat)
            } else {
                currentFloat
            }
        }

        val monotonicMin = max(low, prev.displayCenti)
        val clampedFloat = nextFloat.coerceIn(monotonicMin.toDouble(), high.toDouble())
        val nextCenti = floor(clampedFloat + 0.0001).toInt().coerceIn(monotonicMin, high)

        return HyperSocPrecisionState(
            baseLevel = level,
            displayFloatCenti = clampedFloat,
            displayCenti = nextCenti,
            lastAnchorCenti = safeAnchor ?: prev.lastAnchorCenti,
            sourceTier = sourceTier
        )
    }
}
