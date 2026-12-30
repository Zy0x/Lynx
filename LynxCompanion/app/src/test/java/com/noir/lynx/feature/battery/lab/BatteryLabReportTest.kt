package com.noir.lynx.feature.battery.lab

import com.noir.lynx.data.BatteryHealthStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLabReportTest {

    @Test
    fun groupMinuteBucketsKeepsPeakTempOnLong110MinuteSession() {
        val buckets = (1..110).map { m ->
            BatteryMinuteBucket(
                minute = m,
                timestampMs = m * 60_000L,
                elapsedSeconds = m * 60L,
                uiSoc = (10 + m * 0.8f).toInt().coerceAtMost(100),
                watt = if (m < 40) 14f else 6f,
                ibatMa = if (m < 40) 3500 else 1400,
                tempBatC = if (m == 48) 43.2f else 36.0f
            )
        }
        val (grouped, step) = BatteryLabSessionManager.groupMinuteBuckets(buckets, maxBars = 12)
        assertTrue("Grouped bars should be <= 12, got ${grouped.size}", grouped.size <= 12)
        assertTrue("Step must exceed 1", step > 1)
        assertEquals("Peak 43.2C spike must be preserved", 43.2f, grouped.maxOf { it.maxTempC }, 0.01f)
    }

    @Test
    fun reportUsesHonestUnavailableAndZeroFake1000Mah() {
        val session = SavedBatteryLabSession(
            id = "s1",
            sessionNumber = 5,
            timestampMs = 1_700_000_000_000L,
            dateFormatted = "30 Des 2026, 00:10",
            durationSeconds = 360,
            startLevel = 40,
            endLevel = 52,
            startVoltageMv = 3820,
            endVoltageMv = 4010,
            peakWatt = 12.4f,
            peakCurrentMa = 3100,
            peakTempC = 39.2f,
            absorbedMah = 410,
            activeStageName = "Isi cepat",
            events = listOf(BatteryLabEvent(65, 1_700_000_065_000L, "Arus turun 20%", "warn", "current")),
            summary = "test"
        )
        val report = BatteryLabSessionManager.buildBatteryReportText(
            session = session,
            health = BatteryHealthStats(designedCapacityMah = 0, actualCapacityMah = 0, cycleCount = -1),
            details = null,
            chargingConfig = null,
            english = false
        )
        assertFalse("Must never fake 1000 mAh", report.contains("1000 mAh"))
        assertTrue("Must mark unavailable honestly", report.contains("Tidak tersedia"))
        assertTrue("Must summarize archive cleanly without raw filename dump", report.contains("9 berkas") && !report.contains("lynxd_charging.log"))
        assertTrue("Must include events section", report.contains("Arus turun 20%"))
    }

    @Test
    fun dmesgCursorFiltersDuplicatesAndAdvancesMonotonically() {
        val batch1 = listOf(
            "[ 100.120] battery: temp=370",
            "[ 105.450] charger: vbus=9000"
        )
        val (fresh1, cur1) = BatteryLabSessionManager.filterNewChargingDmesgLines(batch1, -1.0)
        assertEquals(2, fresh1.size)
        assertEquals(105.45, cur1, 0.001)

        val batch2 = listOf(
            "[ 105.450] charger: vbus=9000",
            "[ 112.880] gauge: ui_soc=50 fg_soc=49.8"
        )
        val (fresh2, cur2) = BatteryLabSessionManager.filterNewChargingDmesgLines(batch2, cur1)
        assertEquals(1, fresh2.size)
        assertTrue(fresh2.first().contains("ui_soc=50"))
        assertEquals(112.88, cur2, 0.001)
    }

    @Test
    fun minutesCsvContainsAllDiagnosticColumns() {
        val csv = BatteryLabSessionManager.buildMinutesCsv(
            listOf(
                BatteryMinuteBucket(
                    minute = 1,
                    timestampMs = 1_700_000_000_000L,
                    elapsedSeconds = 60,
                    screenOn = false,
                    uiSoc = 50,
                    fgSoc = 49.8f,
                    capacityCenti = 4980,
                    vbatMv = 4000,
                    ibatMa = 1500,
                    watt = 6.0f,
                    vbusMv = 9000,
                    ibusMa = 800,
                    adapterWatt = 7.2f,
                    efficiencyPct = 83,
                    tempBatC = 37.2f,
                    tempIcC = 41.0f,
                    tempUsbC = 35.5f,
                    limiterFlags = "smart_tapering",
                    gameGuardLayer = "none",
                    gameGuardMa = 0
                )
            )
        )
        val header = csv.lineSequence().first()
        for (col in listOf("screen_on", "ui_soc", "fg_soc", "vbus_mv", "ibus_ma", "efficiency_pct", "limiter_flags", "game_guard_layer")) {
            assertTrue("Missing CSV column $col", header.contains(col))
        }
    }

    @Test
    fun dmesgCommandAvoidsWordBoundaryEscapeForToyboxGrep() {
        val cmd = BatteryLabSessionManager.buildChargingDmesgCommand()
        assertFalse("Must not contain \\b which fails on Android Toybox grep", cmd.contains("\\b"))
        assertTrue("Must still target battery/charger/thermal logs", cmd.contains("battery") && cmd.contains("charger") && cmd.contains("thermal"))
        assertTrue("Must cap output lines", cmd.contains("tail -n 120"))
    }

    @Test
    fun phaseTransitionsRespondImmediatelyAndPreserveSeedSamples() {
        BatteryLabSessionManager.resetSession()
        val seeds = listOf(720f, 1450f, 2100f)
        BatteryLabSessionManager.markStarting(
            seedSamples = seeds,
            level = 68,
            voltageMv = 4100,
            currentMa = 2100,
            tempC = 39.5f,
            watt = 8.6f,
            isPlugged = true,
            isCharging = true,
            status = "Charging"
        )
        val stStarting = BatteryLabSessionManager.sessionState.value
        assertEquals(BatteryLabPhase.STARTING, stStarting.phase)
        assertFalse(stStarting.isRunning)
        assertEquals(2100, stStarting.liveCurrentMa)
        assertEquals(seeds, stStarting.liveCurrentSamples)
        assertEquals(seeds, BatteryLabSessionManager.consumePendingSeedSamples())

        BatteryLabSessionManager.markStopping()
        assertEquals(BatteryLabPhase.STOPPING, BatteryLabSessionManager.sessionState.value.phase)

        BatteryLabSessionManager.resetToIdle()
        assertEquals(BatteryLabPhase.IDLE, BatteryLabSessionManager.sessionState.value.phase)
        assertFalse(BatteryLabSessionManager.sessionState.value.isRunning)
    }
}
