package com.noir.lynx.feature.battery.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HyperSocPrecisionTest {

    @Test
    fun parseKernelSocCenti_locksStrictlyToBaseLevel() {
        assertEquals(
            4599,
            HyperSocPrecision.parseKernelSocCenti("ui_soc_centi=4599 ui_soc=45 raw_ui_old_soc=4549 fg_soc=4920", 45)
        )
        assertEquals(
            4600,
            HyperSocPrecision.parseKernelSocCenti("ui_soc_centi=4600 ui_soc=46 raw_ui_old_soc=4550 fg_soc=4925", 46)
        )
        // Clamps out-of-range anchor strictly inside [4500, 4599]
        assertEquals(4599, HyperSocPrecision.parseKernelSocCenti("ui_soc_centi=4618 ui_soc=45", 45))
        assertEquals(4500, HyperSocPrecision.parseKernelSocCenti("ui_soc_centi=4480 ui_soc=45", 45))
        assertEquals(10_000, HyperSocPrecision.parseKernelSocCenti("ui_soc_centi=10000 ui_soc=100", 100))
        assertNull(HyperSocPrecision.parseKernelSocCenti("corrupt", 45))
    }

    @Test
    fun resolveSubpercentFromCoulomb_rejectsQuantizedGm30AndAcceptsTrueSubpercent() {
        assertNull(HyperSocPrecision.resolveSubpercentFromCoulomb(1_300_000L, 5_000_000L, 26))
        assertEquals(4573, HyperSocPrecision.resolveSubpercentFromCoulomb(2_286_500L, 5_000_000L, 45))
        assertNull(HyperSocPrecision.resolveSubpercentFromCoulomb(2_900_000L, 5_000_000L, 45))
    }

    @Test
    fun isHyperDecimalChargingEligible_enforcesStrictHyperAndFastChargeGate() {
        assertFalse(
            HyperSocPrecision.isHyperDecimalChargingEligible(
                isCharging = false,
                isBypass = false,
                baseLevel = 45,
                liveWatts = 0f,
                effectiveCurrentMa = 0f,
                adapterVoltageMv = 0,
                kernelRfcFastTa = false,
                isPdContract = false,
                isFastHardwareProtocol = false,
                activeChargingMode = "hyper",
                kernelHyperCharge = true
            )
        )

        // PC USB / 5V 0.5A rejected even when Hyper mode is selected
        assertFalse(
            HyperSocPrecision.isHyperDecimalChargingEligible(
                isCharging = true,
                isBypass = false,
                baseLevel = 45,
                liveWatts = 2.5f,
                effectiveCurrentMa = 500f,
                adapterVoltageMv = 5000,
                kernelRfcFastTa = false,
                isPdContract = false,
                isFastHardwareProtocol = false,
                activeChargingMode = "hyper",
                kernelHyperCharge = true
            )
        )

        // Bypass rejected even on fast adapter
        assertFalse(
            HyperSocPrecision.isHyperDecimalChargingEligible(
                isCharging = true,
                isBypass = true,
                baseLevel = 45,
                liveWatts = 24f,
                effectiveCurrentMa = 4500f,
                adapterVoltageMv = 9500,
                kernelRfcFastTa = true,
                isPdContract = false,
                isFastHardwareProtocol = true,
                activeChargingMode = "hyper",
                kernelHyperCharge = true
            )
        )

        // Infinix 33W RFC Fast TA active -> enabled
        assertTrue(
            HyperSocPrecision.isHyperDecimalChargingEligible(
                isCharging = true,
                isBypass = false,
                baseLevel = 45,
                liveWatts = 24f,
                effectiveCurrentMa = 5000f,
                adapterVoltageMv = 9500,
                kernelRfcFastTa = true,
                isPdContract = false,
                isFastHardwareProtocol = true,
                activeChargingMode = "hyper",
                kernelHyperCharge = true
            )
        )

        // Tapering at 93% with RFC TA active -> stays enabled cleanly
        assertTrue(
            HyperSocPrecision.isHyperDecimalChargingEligible(
                isCharging = true,
                isBypass = false,
                baseLevel = 93,
                liveWatts = 4.2f,
                effectiveCurrentMa = 900f,
                adapterVoltageMv = 8800,
                kernelRfcFastTa = true,
                isPdContract = false,
                isFastHardwareProtocol = true,
                activeChargingMode = "standard",
                kernelHyperCharge = false
            )
        )
    }

    @Test
    fun stepHyperSocCenti_monotonicLockMicroHorizonAndIntegerTransition() {
        var st = HyperSocPrecision.stepHyperSocCenti(
            prev = HyperSocPrecisionState(),
            baseLevel = 45,
            anchorCenti = 4550,
            sourceTier = 1,
            elapsedSeconds = 0.25,
            rawCurrentMa = 5000,
            fullChargeUah = 5_000_000L
        )
        assertEquals(4550, st.displayCenti)

        // Simulate 80 ticks (20s) with hardware anchor pinned at 4550 -> MUST NOT sprint past +12 centi (4562)
        repeat(80) {
            st = HyperSocPrecision.stepHyperSocCenti(
                prev = st,
                baseLevel = 45,
                anchorCenti = 4550,
                sourceTier = 1,
                elapsedSeconds = 0.25,
                rawCurrentMa = 5000,
                fullChargeUah = 5_000_000L
            )
        }
        assertTrue("Expected <= 4562, got ${st.displayCenti}", st.displayCenti in 4551..4562)

        // Simulate momentary FG dip below displayed value -> MUST NOT move backwards!
        val beforeDip = st.displayCenti
        st = HyperSocPrecision.stepHyperSocCenti(
            prev = st,
            baseLevel = 45,
            anchorCenti = 4542,
            sourceTier = 1,
            elapsedSeconds = 0.25,
            rawCurrentMa = 4500,
            fullChargeUah = 5_000_000L
        )
        assertTrue(st.displayCenti >= beforeDip)

        // Plugged but draining (heavy game) -> freeze upward drift
        val beforeDrain = st.displayCenti
        st = HyperSocPrecision.stepHyperSocCenti(
            prev = st,
            baseLevel = 45,
            anchorCenti = 4542,
            sourceTier = 1,
            elapsedSeconds = 1.0,
            rawCurrentMa = -900,
            fullChargeUah = 5_000_000L
        )
        assertEquals(beforeDrain, st.displayCenti)

        // Base integer moves 45 -> 46 cleanly with hardware anchor 4600 -> never jumps to 46.74
        st = HyperSocPrecision.stepHyperSocCenti(
            prev = st,
            baseLevel = 46,
            anchorCenti = 4600,
            sourceTier = 1,
            elapsedSeconds = 0.25,
            rawCurrentMa = 5000,
            fullChargeUah = 5_000_000L
        )
        assertEquals(4600, st.displayCenti)

        // At 100% -> cleanly locked at 100.00%
        st = HyperSocPrecision.stepHyperSocCenti(
            prev = st,
            baseLevel = 100,
            anchorCenti = 10_000,
            sourceTier = 1,
            elapsedSeconds = 0.25,
            rawCurrentMa = 0,
            fullChargeUah = 5_000_000L
        )
        assertEquals(10_000, st.displayCenti)
    }
}
