package com.noir.lynx.feature.hud

import com.noir.lynx.R
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.ui.HudPage
import com.noir.lynx.feature.hud.ui.HudToolPage
import com.noir.lynx.feature.hud.ui.formatAvgFps
import com.noir.lynx.feature.hud.ui.formatCooldownTimer
import com.noir.lynx.feature.hud.ui.formatGpuFreq
import com.noir.lynx.feature.hud.ui.formatHudSessionSubline
import com.noir.lynx.feature.hud.ui.isDisplayRateSelected
import com.noir.lynx.feature.hud.ui.label
import com.noir.lynx.feature.hud.ui.parseGameUnlockerSummaryForPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudPageTest {

    @Test
    fun hudPageOrderAndLabelsMatchFourTabRail() {
        val pages = HudPage.values().toList()
        assertEquals(listOf(HudPage.Summary, HudPage.Details, HudPage.Lab, HudPage.Tools), pages)
        assertEquals(R.string.hud_summary, HudPage.Summary.label)
        assertEquals(R.string.hud_monitor, HudPage.Details.label)
        assertEquals(R.string.hud_nav_boost, HudPage.Lab.label)
        assertEquals(R.string.hud_tools, HudPage.Tools.label)
    }

    @Test
    fun sessionSublineFormatsAvailablePartsAndOmitsMissing() {
        assertEquals(
            "84% (-3%) · 37°C · Bypass · 18m",
            formatHudSessionSubline("84", 87, "37", "Bypass", 18L * 60_000L)
        )
        assertEquals(
            "52% (+2%) · 1h12m",
            formatHudSessionSubline("52", 50, null, null, 72L * 60_000L)
        )
        assertEquals(
            "80% · <1m",
            formatHudSessionSubline("80", 80, "—", "", 5_000L)
        )
        assertEquals(
            "—",
            formatHudSessionSubline(null, null, null, null, -1L)
        )
        assertEquals(
            "37°C",
            formatHudSessionSubline("NaN", 80, "37°C", null, -1L)
        )
        assertEquals(
            "—",
            formatHudSessionSubline("Infinity", 80, "NaN", null, -1L)
        )
        assertEquals(
            "84% (-3%) · 39°C",
            formatHudSessionSubline("84%", 87, "39°C", null, -1L)
        )
    }

    @Test
    fun gameUnlockerSummaryParsesSafelyAndHandlesEdgeCases() {
        val json = """
            [
              {"packageName":"com.miHoYo.GenshinImpact","fpsUnlockPreset":"s24u","unlockOverlayFps":120,"unlockDownscaleFactor":"0.85"},
              {"packageName":"com.custom.game","fpsUnlockPreset":"custom","customModel":"MyPhone X"},
              {"packageName":"com.empty.game","fpsUnlockPreset":"none","unlockOverlayFps":0,"unlockDownscaleFactor":"off"},
              {"packageName":"com.null.game","fpsUnlockPreset":null,"unlockOverlayFps":0,"unlockDownscaleFactor":null},
              {"packageName":"com.badscale.game","fpsUnlockPreset":"null","unlockOverlayFps":0,"unlockDownscaleFactor":"0"}
            ]
        """.trimIndent()
        assertEquals(
            "Spoof · S24 Ultra · FPS Overlay 120 · Render 0.85×",
            parseGameUnlockerSummaryForPackage(json, "com.mihoyo.genshinimpact", masterEnabled = true)
        )
        assertEquals(
            "Spoof · MyPhone X",
            parseGameUnlockerSummaryForPackage(json, "com.custom.game", masterEnabled = true)
        )
        assertNull(parseGameUnlockerSummaryForPackage(json, "com.miHoYo.GenshinImpact", masterEnabled = false))
        assertNull(parseGameUnlockerSummaryForPackage(json, "com.empty.game", masterEnabled = true))
        assertNull(parseGameUnlockerSummaryForPackage(json, "com.null.game", masterEnabled = true))
        assertNull(parseGameUnlockerSummaryForPackage(json, "com.badscale.game", masterEnabled = true))
        assertNull(parseGameUnlockerSummaryForPackage(json, "com.missing.game", masterEnabled = true))
        assertNull(parseGameUnlockerSummaryForPackage("{not-json", "com.miHoYo.GenshinImpact", masterEnabled = true))
        assertNull(parseGameUnlockerSummaryForPackage("", "com.miHoYo.GenshinImpact", masterEnabled = true))
    }

    @Test
    fun telemetrySublineHelpersRejectInvalidReadings() {
        assertEquals("Avg 60.0", formatAvgFps(HudReading(16.666, "ms", status = "valid")))
        assertEquals("Avg 120", formatAvgFps(HudReading(8.333, "ms", status = "valid")))
        assertEquals("Avg —", formatAvgFps(HudReading(0.0, "ms", status = "valid")))
        assertEquals("Avg —", formatAvgFps(HudReading(16.6, "ms", status = "unavailable")))
        assertEquals("850 MHz", formatGpuFreq(HudReading(850.0, "MHz", status = "valid")))
        assertEquals("Clock —", formatGpuFreq(HudReading(null, "MHz", status = "unavailable")))
    }

    @Test
    fun toolsPagesConsolidatedAndHelpersHandleBoundaries() {
        assertEquals(
            listOf(
                HudToolPage.Automation,
                HudToolPage.Combo,
                HudToolPage.Focus,
                HudToolPage.Recorder,
                HudToolPage.Display,
                HudToolPage.Overlay
            ),
            HudToolPage.values().toList()
        )
        assertEquals("00:00", formatCooldownTimer(-5))
        assertEquals("00:00", formatCooldownTimer(0))
        assertEquals("03:05", formatCooldownTimer(185))
        assertEquals("65:09", formatCooldownTimer(3909))
        assertTrue(isDisplayRateSelected(HudReading(119.99, "Hz", status = "valid"), 120f))
        assertTrue(isDisplayRateSelected(HudReading(60.0, "Hz", status = "valid"), 60f))
        assertFalse(isDisplayRateSelected(HudReading(90.0, "Hz", status = "valid"), 120f))
        assertFalse(isDisplayRateSelected(HudReading(120.0, "Hz", status = "unavailable"), 120f))
    }
}
