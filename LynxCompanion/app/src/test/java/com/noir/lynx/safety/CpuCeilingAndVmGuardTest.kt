package com.noir.lynx.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuCeilingAndVmGuardTest {

    @Test
    fun anomalousCap_detectsRn7BigClusterInBalanceAndAuto() {
        assertTrue(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(
                hwMaxKhz = 2_457_600L,
                curMaxKhz = 1_747_200L,
                profile = "balance",
                isUserLocked = false,
                cpuTempC = 42f,
                battTempC = 34f,
            ),
        )
        assertTrue(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(
                hwMaxKhz = 2_457_600L,
                curMaxKhz = 1_747_200L,
                profile = "auto",
                isUserLocked = false,
                cpuTempC = null,
                battTempC = null,
            ),
        )
        assertTrue(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(
                hwMaxKhz = 2_457_600L,
                curMaxKhz = 1_747_200L,
                profile = "performance",
                isUserLocked = false,
                cpuTempC = 50f,
                battTempC = 36f,
            ),
        )
        assertTrue(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(
                hwMaxKhz = 2_457_600L,
                curMaxKhz = 1_747_200L,
                profile = "extreme",
                isUserLocked = false,
                cpuTempC = 65f,
                battTempC = 41f,
            ),
        )
    }

    @Test
    fun anomalousCap_ignoresMinorDeltaOrZeroOrEqual() {
        // 100 MHz drop on 2.0 GHz cluster (< 200 MHz and < 10%)
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_000_000L, 1_900_000L, "balance", false, 40f, 33f),
        )
        // 250 MHz drop on 3.2 GHz prime cluster (< 10% = 320 MHz)
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(3_200_000L, 2_950_000L, "balance", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 2_457_600L, "balance", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(0L, 1_747_200L, "balance", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 0L, "balance", false, 40f, 33f),
        )
    }

    @Test
    fun anomalousCap_respectsUserLockProtectedProfilesAndThermals() {
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "balance", true, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "powersave", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "battery", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "dormant", false, 40f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "balance", false, 75f, 33f),
        )
        assertFalse(
            CpuCeilingAndVmGuard.isAnomalousCpuMaxCap(2_457_600L, 1_747_200L, "balance", false, 40f, 44f),
        )
    }

    @Test
    fun mglruParsingAndUpgradeLogic() {
        assertEquals(1, CpuCeilingAndVmGuard.parseMglruMask("0x0001"))
        assertEquals(7, CpuCeilingAndVmGuard.parseMglruMask("0x0007"))
        assertEquals(0, CpuCeilingAndVmGuard.parseMglruMask("n"))
        assertEquals(1, CpuCeilingAndVmGuard.parseMglruMask("y"))
        assertEquals(3, CpuCeilingAndVmGuard.parseMglruMask("3"))
        assertNull(CpuCeilingAndVmGuard.parseMglruMask("invalid"))

        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0001", desiredEnabled = true))
        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0003", desiredEnabled = true))
        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("0", desiredEnabled = true))
        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("n", desiredEnabled = true))
        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("y", desiredEnabled = true))
        assertFalse(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0007", desiredEnabled = true))
        assertFalse(CpuCeilingAndVmGuard.needsMglruUpgrade("7", desiredEnabled = true))
        assertFalse(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0001", desiredEnabled = false))
    }

    @Test
    fun cooldownAndThermalParsing() {
        assertFalse(CpuCeilingAndVmGuard.shouldReconcileNow(100_000L, 50_000L, isUserScrolling = true, force = true))
        assertTrue(CpuCeilingAndVmGuard.shouldReconcileNow(100_000L, 0L, isUserScrolling = false))
        assertFalse(CpuCeilingAndVmGuard.shouldReconcileNow(150_000L, 100_000L, isUserScrolling = false))
        assertTrue(CpuCeilingAndVmGuard.shouldReconcileNow(190_000L, 100_000L, isUserScrolling = false))

        assertEquals(34.5f, CpuCeilingAndVmGuard.parseThermalTempC(345L, isBatteryDeciC = true))
        assertEquals(42.1f, CpuCeilingAndVmGuard.parseThermalTempC(42_100L, isBatteryDeciC = false))
        assertEquals(48f, CpuCeilingAndVmGuard.parseThermalTempC(48L, isBatteryDeciC = false))
        assertNull(CpuCeilingAndVmGuard.parseThermalTempC(0L))
    }

    @Test
    fun coolingDeviceMatchingAndSafetyDenylist() {
        val bigCpus = setOf(4, 5, 6, 7)
        assertTrue(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("thermal-cpufreq-4", bigCpus))
        assertTrue(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("cpufreq-cpu6", bigCpus))
        assertTrue(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("cpufreq-7", bigCpus))
        assertTrue(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("cpu5", bigCpus))
        assertTrue(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("cpu_adaptive", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("thermal-cpufreq-0", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("cpu-isolate4", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("thermal-devfreq-0", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("battery", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("sysrst", bigCpus))
        assertFalse(CpuCeilingAndVmGuard.matchesPolicyCoolingDevice("shutdown-cdev", bigCpus))

        assertTrue(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0001", desiredEnabled = true, targetMaxMask = 7))
        assertFalse(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0001", desiredEnabled = true, targetMaxMask = 1))
        assertFalse(CpuCeilingAndVmGuard.needsMglruUpgrade("0x0003", desiredEnabled = true, targetMaxMask = 3))
    }
}
