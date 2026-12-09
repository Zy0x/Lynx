package com.noir.lynx.feature.battery.model

import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.ChargingConfig
import com.noir.lynx.data.LynxBatteryInfoStatsRepository
import com.noir.lynx.hardware.ChargingCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingUiStateResolverTest {

    @Test
    fun `standard mode never displays raw 2000 mA limit on hub badge`() {
        val cfg = ChargingConfig(chargingMode = "standard", limitCurrentMa = 2000)
        val details = BatteryDetails(level = 72, status = "Charging", isPlugged = true, currentMa = 1850, tempC = 38.0f, realPhysicalTempC = 32.5f)
        val summary = resolveChargingUiSummary(cfg, details)
        assertEquals("standard", summary.activeModeKey)
        assertEquals("Standar OEM", summary.hubBadgeText)
        assertEquals(32.5f, summary.normalizedTempC, 0.01f)
        assertEquals("+1850 mA", summary.formattedCurrentText)
    }

    @Test
    fun `unplugged discharging device never shows plus current even with positive kernel stub`() {
        val cfg = ChargingConfig(chargingMode = "standard", limitCurrentMa = 2000)
        val emulatorDetails = BatteryDetails(
            level = 100,
            status = "Not charging",
            isPlugged = false,
            currentMa = 900,
            tempC = 25.0f,
            realPhysicalTempC = 25.0f
        )
        val summary = resolveChargingUiSummary(cfg, emulatorDetails)
        assertEquals("-900 mA", summary.formattedCurrentText)
        assertEquals(25.0f, summary.normalizedTempC, 0.01f)
    }

    @Test
    fun `custom mode resolves customLimitCurrentMa cleanly up to 25000 mA`() {
        val cfg = ChargingConfig(chargingMode = "custom", limitCurrentMa = 12000, customLimitCurrentMa = 12000)
        val details = BatteryDetails(level = 45, status = "Charging", isPlugged = true, currentMa = 5400, tempC = 34.0f)
        val summary = resolveChargingUiSummary(cfg, details)
        assertEquals("custom", summary.activeModeKey)
        assertEquals(12000, summary.effectiveCustomMa)
        assertEquals("12000 mA", summary.hubBadgeText)
        assertEquals("+5400 mA", summary.formattedCurrentText)
    }

    @Test
    fun `normalizeRemainingChargeMah rejects bogus 10000 counter exceeding 3000 full capacity`() {
        val normalized = LynxBatteryInfoStatsRepository.normalizeRemainingChargeMah(
            rawChargeCounter = 10000,
            fullChargeMah = 3000,
            currentLevel = 100
        )
        assertEquals(3000, normalized)

        val genuineMicroAh = LynxBatteryInfoStatsRepository.normalizeRemainingChargeMah(
            rawChargeCounter = 4_120_000,
            fullChargeMah = 5000,
            currentLevel = 82
        )
        assertEquals(4120, genuineMicroAh)
    }

    @Test
    fun `charging capabilities labels distinguish read only kernel vs hardware bypass`() {
        val readOnly = ChargingCapabilities(
            totalScannedNodes = 2,
            writableControlCount = 0,
            isLynxdDaemonActive = true
        )
        assertTrue(readOnly.isReadOnlyKernel)
        assertEquals("Guard lynxd", readOnly.architectureLabel)

        val dualPath = ChargingCapabilities(
            hasDedicatedHwBypass = true,
            writableBypassCount = 1,
            hasCurrentControlNodes = true,
            writableCurrentCount = 2,
            writableControlCount = 3,
            totalScannedNodes = 5,
            isLynxdDaemonActive = true
        )
        assertEquals("Dual-Path Bypass", dualPath.architectureLabel)
    }
}
