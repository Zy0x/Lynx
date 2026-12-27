package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.data.hudPkgAccentArgb
import com.noir.lynx.feature.hud.ui.*
import org.junit.Assert.*
import org.junit.Test

class HudOsdStudioV2Test {

    @Test fun jsonRoundTripPreservesAndClampsAllStudioV2Fields() {
        val original = HudOsdConfig(
            layout = HudOsdLayout.VERTICAL,
            colorScheme = HudOsdColorScheme.NEON,
            graphMode = HudOsdGraphMode.BARS,
            showUnits = false,
            headerText = "MY GAME OSD",
            fontWeight = 600,
            haloStrength = 65,
            bgTintHex = "#111827",
            cornerRadiusDp = 14,
            padHDp = 10,
            borderWidthDp = 1.5f,
            colMinWidthDp = 82,
            graphPos = "top",
            graphHeightDp = 24,
            graphSamples = 120,
            graphScale = "33.3",
            graphTargetFps = 90,
            graphMeta = true,
            handleWidthDp = 7,
            handleLengthDp = 80,
            handleOpacityPct = 70,
            handleColorHex = "#00F5A0",
            handleFadeSec = 5,
            handleDoubleTapAction = "osd",
            telemetryPollMs = 1000L,
            autoHideLauncher = true,
            autoDimIdle = false,
            pauseOnClosed = false
        )
        val json = HudOsdPolicy.toJson(original)
        val restored = HudOsdPolicy.fromJson(json)
        assertEquals(original.layout, restored.layout)
        assertEquals(original.colorScheme, restored.colorScheme)
        assertEquals(original.graphMode, restored.graphMode)
        assertFalse(restored.showUnits)
        assertEquals("MY GAME OSD", restored.headerText)
        assertEquals(600, restored.fontWeight)
        assertEquals(65, restored.haloStrength)
        assertEquals("#111827", restored.bgTintHex)
        assertEquals(14, restored.cornerRadiusDp)
        assertEquals(10, restored.padHDp)
        assertEquals(1.5f, restored.borderWidthDp, 0.01f)
        assertEquals(82, restored.colMinWidthDp)
        assertEquals("top", restored.graphPos)
        assertEquals(24, restored.graphHeightDp)
        assertEquals(120, restored.graphSamples)
        assertEquals("33.3", restored.graphScale)
        assertEquals(90, restored.graphTargetFps)
        assertTrue(restored.graphMeta)
        assertEquals(7, restored.handleWidthDp)
        assertEquals(80, restored.handleLengthDp)
        assertEquals(70, restored.handleOpacityPct)
        assertEquals("#00F5A0", restored.handleColorHex)
        assertEquals(5, restored.handleFadeSec)
        assertEquals("osd", restored.handleDoubleTapAction)
        assertEquals(1000L, restored.telemetryPollMs)
        assertTrue(restored.autoHideLauncher)
        assertFalse(restored.autoDimIdle)
        assertFalse(restored.pauseOnClosed)
    }

    @Test fun jsonImportSanitizesInvalidValuesSafely() {
        val bad = org.json.JSONObject()
            .put("scale", 9.9)
            .put("bgOpacity", 1.5)
            .put("fontWeight", 999)
            .put("bgTintHex", "not-a-color")
            .put("handleFadeSec", 99)
            .put("handleDoubleTapAction", "hack")
            .put("telemetryPollMs", 13L)
            .put("graphSamples", 999)
            .put("graphScale", "bad")
            .put("graphTargetFps", 75)
            .put("graphPos", "middle")
            .put("selectedKeys", org.json.JSONArray(listOf("soc_temp", "nonexistent_key")))
        val parsed = HudOsdPolicy.fromJson(bad)
        assertEquals(1.40f, parsed.scale, 0.001f)
        assertEquals(0.90f, parsed.bgOpacity, 0.001f)
        assertEquals(700, parsed.fontWeight)
        assertEquals("#0F1217", parsed.bgTintHex)
        assertEquals(0, parsed.handleFadeSec)
        assertEquals("none", parsed.handleDoubleTapAction)
        assertEquals(750L, parsed.telemetryPollMs)
        assertEquals(60, parsed.graphSamples)
        assertEquals("auto", parsed.graphScale)
        assertEquals(0, parsed.graphTargetFps)
        assertEquals("bottom", parsed.graphPos)
        assertEquals(setOf("soc_temp"), parsed.selectedKeys)
    }

    @Test fun perMetricOverridesApplyLabelUnitsColorAndThresholds() {
        val map = mapOf(
            HudMetric.SOC_TEMP.key to HudOsdMetricOverride(
                label = "CHIP",
                hideUnit = true,
                colorHex = "#38BDF8",
                warn = 40.0,
                crit = 46.0
            ),
            HudMetric.FPS.key to HudOsdMetricOverride(
                warn = 100.0,
                crit = 70.0
            )
        )
        val raw = HudOsdPolicy.serializeMetricOverrides(map)
        val parsed = HudOsdPolicy.parseMetricOverrides(raw)
        val socOv = parsed[HudMetric.SOC_TEMP.key]!!
        assertEquals("CHIP", HudOsdPolicy.resolveLabelText(HudOsdPolicy.specOf(HudMetric.SOC_TEMP), HudOsdLabelMode.SHORT, socOv))
        assertEquals("", HudOsdPolicy.resolveLabelText(HudOsdPolicy.specOf(HudMetric.SOC_TEMP), HudOsdLabelMode.VALUE_ONLY, socOv))
        assertEquals("43", HudOsdPolicy.formatCompactValue(HudMetric.SOC_TEMP, HudReading(43.2, "°C", "s", 1, "valid"), showUnits = true, override = socOv))
        assertEquals(0xFF38BDF8L, HudOsdPolicy.resolveValueColorArgb(HudMetric.SOC_TEMP, HudReading(50.0, "°C", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD, socOv))

        val fpsOv = parsed[HudMetric.FPS.key]!!
        assertEquals(HudOsdPolicy.COLOR_MINT, HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(115.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD, fpsOv))
        assertEquals(HudOsdPolicy.COLOR_WARN, HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(90.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD, fpsOv))
        assertEquals(HudOsdPolicy.COLOR_DANGER, HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(60.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD, fpsOv))
    }

    @Test fun deterministicPackageColorHashIsStable() {
        val c1 = hudPkgAccentArgb("com.example.alpha")
        val c2 = hudPkgAccentArgb("com.example.alpha")
        assertEquals(c1, c2)
        assertTrue((c1 and 0xFF000000L) == 0xFF000000L)
    }
}
