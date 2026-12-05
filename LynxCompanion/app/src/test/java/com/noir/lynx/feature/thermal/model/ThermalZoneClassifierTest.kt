package com.noir.lynx.feature.thermal.model

import com.noir.lynx.data.ThermalZoneInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalZoneClassifierTest {

    @Test
    fun classifyDomain_handlesMediaTekQualcommExynosTensorAccurately() {
        // MediaTek (e.g. Helio G96 / Dimensity)
        assertEquals(ThermalDomain.CPU, ThermalZoneClassifier.classifyDomain("mtktscpu"))
        assertEquals(ThermalDomain.SOC, ThermalZoneClassifier.classifyDomain("mtktsAP"))
        assertEquals(ThermalDomain.SOC, ThermalZoneClassifier.classifyDomain("mtkts_ap"))
        assertEquals(ThermalDomain.PMIC, ThermalZoneClassifier.classifyDomain("mtktspmic"))
        assertEquals(ThermalDomain.RF_PA, ThermalZoneClassifier.classifyDomain("mtktspa"))
        assertEquals(ThermalDomain.CONNECTIVITY, ThermalZoneClassifier.classifyDomain("mtktswmt"))
        assertEquals(ThermalDomain.BATTERY, ThermalZoneClassifier.classifyDomain("mtktsbattery"))
        assertEquals(ThermalDomain.SKIN, ThermalZoneClassifier.classifyDomain("mtktsbtsmdpa"))
        assertEquals(ThermalDomain.CHARGER, ThermalZoneClassifier.classifyDomain("mtktscharger"))

        // Qualcomm Snapdragon
        assertEquals(ThermalDomain.CPU, ThermalZoneClassifier.classifyDomain("cpuss-0-usr"))
        assertEquals(ThermalDomain.GPU, ThermalZoneClassifier.classifyDomain("gpuss-0-usr"))
        assertEquals(ThermalDomain.SOC, ThermalZoneClassifier.classifyDomain("socd"))
        assertEquals(ThermalDomain.SOC, ThermalZoneClassifier.classifyDomain("tsens_tz_sensor4"))
        assertEquals(ThermalDomain.PMIC, ThermalZoneClassifier.classifyDomain("pm8550_tz"))
        assertEquals(ThermalDomain.SKIN, ThermalZoneClassifier.classifyDomain("xo-therm"))
        assertEquals(ThermalDomain.SKIN, ThermalZoneClassifier.classifyDomain("nskintherm"))
        assertEquals(ThermalDomain.RF_PA, ThermalZoneClassifier.classifyDomain("pa_therm0"))
        assertEquals(ThermalDomain.USB, ThermalZoneClassifier.classifyDomain("usb_therm"))
        assertEquals(ThermalDomain.CHARGER, ThermalZoneClassifier.classifyDomain("chg_therm"))

        // Samsung Exynos / Google Tensor / Xiaomi
        assertEquals(ThermalDomain.CPU, ThermalZoneClassifier.classifyDomain("BIG"))
        assertEquals(ThermalDomain.GPU, ThermalZoneClassifier.classifyDomain("G3D"))
        assertEquals(ThermalDomain.AI_NPU, ThermalZoneClassifier.classifyDomain("TPU"))
        assertEquals(ThermalDomain.PMIC, ThermalZoneClassifier.classifyDomain("s2mps25_pmic"))
        assertEquals(ThermalDomain.SKIN, ThermalZoneClassifier.classifyDomain("quiet_therm"))

        // Boundary check: unrelated substrings containing "ap" must not collide with AP/SoC
        assertEquals(ThermalDomain.OTHER, ThermalZoneClassifier.classifyDomain("swap_sensor"))
    }

    @Test
    fun selectCompactThermalTiles_deduplicatesMediaTekBatteryAndMapsCorrectLabels() {
        val infinixZones = listOf(
            ThermalZoneInfo(0, "mtktsbattery", 36.0f),
            ThermalZoneInfo(20, "battery", 36.0f),
            ThermalZoneInfo(1, "mtktsAP", 41.1f),
            ThermalZoneInfo(2, "mtktsbtsmdpa", 39.6f),
            ThermalZoneInfo(3, "mtktscpu", 49.4f),
            ThermalZoneInfo(4, "mtktspa", 50.0f),
            ThermalZoneInfo(5, "mtktspmic", 44.7f),
            ThermalZoneInfo(6, "mtktswmt", 35.0f),
            ThermalZoneInfo(21, "mtktscharger", -127.0f),
            ThermalZoneInfo(7, "tzimgs0", -127.0f)
        )

        val picked = ThermalZoneClassifier.selectCompactThermalTiles(infinixZones, maxCount = 6)
        assertEquals(6, picked.size)
        val labels = picked.map { it.compactLabel }
        assertEquals(listOf("CPU", "AP / SoC", "PMIC", "RF / PA", "Baterai", "Bodi"), labels)
        assertEquals("mtktsbattery", picked.first { it.domain == ThermalDomain.BATTERY }.zone.type)
        assertEquals(1, picked.count { it.domain == ThermalDomain.BATTERY })
    }

    @Test
    fun selectCompactThermalTiles_collapsesManyCpuCoresOnSnapdragon() {
        val snapdragonZones = listOf(
            ThermalZoneInfo(1, "cpuss-0-0", 52.0f),
            ThermalZoneInfo(2, "cpuss-0-1", 53.0f),
            ThermalZoneInfo(3, "cpuss-1-0", 61.5f),
            ThermalZoneInfo(4, "cpuss-1-1", 59.0f),
            ThermalZoneInfo(5, "gpuss-0", 48.0f),
            ThermalZoneInfo(6, "gpuss-1", 50.2f),
            ThermalZoneInfo(7, "socd", 54.0f),
            ThermalZoneInfo(8, "pm8550_tz", 46.5f),
            ThermalZoneInfo(9, "battery", 37.5f),
            ThermalZoneInfo(10, "nskintherm", 39.8f)
        )

        val picked = ThermalZoneClassifier.selectCompactThermalTiles(snapdragonZones, maxCount = 6)
        assertEquals(6, picked.size)
        assertEquals(listOf("CPU", "GPU", "AP / SoC", "PMIC", "Baterai", "Bodi"), picked.map { it.compactLabel })
        assertEquals(61.5f, picked.first { it.domain == ThermalDomain.CPU }.zone.tempC, 0.01f)
        assertEquals(50.2f, picked.first { it.domain == ThermalDomain.GPU }.zone.tempC, 0.01f)
    }

    @Test
    fun selectCompactThermalTiles_backfillsDisambiguatedAndSynthesizesBatteryFallback() {
        val minimalZones = listOf(
            ThermalZoneInfo(0, "cpu-0", 55.0f),
            ThermalZoneInfo(1, "shell_front", 38.2f),
            ThermalZoneInfo(2, "shell_back", 40.4f),
            ThermalZoneInfo(3, "xo-therm", 41.0f)
        )

        val picked = ThermalZoneClassifier.selectCompactThermalTiles(
            zones = minimalZones,
            fallbackBatteryTempC = 36.5f,
            maxCount = 6
        )
        assertEquals(5, picked.size)
        assertTrue(picked.any { it.domain == ThermalDomain.BATTERY && it.zone.tempC == 36.5f })
        val labels = picked.map { it.compactLabel }
        assertTrue(labels.contains("Bodi"))
        assertTrue(labels.contains("Bodi Depan") || labels.contains("Bodi Blkg"))
        assertFalse(labels.any { it.contains("1") || it.contains("2") })
    }

    @Test
    fun evaluateSeverityAndFormatTempC_areCalibratedPerComponentAndDotDecimal() {
        // CPU 58.7°C is normal silicon temp, whereas battery 43°C is warm and 46°C is danger
        assertEquals(ThermalSeverity.SAFE, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.CPU, 58.7f))
        assertEquals(ThermalSeverity.WARN, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.CPU, 68.0f))
        assertEquals(ThermalSeverity.DANGER, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.CPU, 82.0f))

        assertEquals(ThermalSeverity.SAFE, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.BATTERY, 36.0f))
        assertEquals(ThermalSeverity.WARN, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.BATTERY, 43.0f))
        assertEquals(ThermalSeverity.DANGER, ThermalZoneClassifier.evaluateSeverity(ThermalDomain.BATTERY, 46.0f))

        assertEquals("35.0", ThermalZoneClassifier.formatTempC(35f))
        assertEquals("58.7", ThermalZoneClassifier.formatTempC(58.74f))
    }
}
