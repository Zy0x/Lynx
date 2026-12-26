package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.ui.*
import org.junit.Assert.*
import org.junit.Test

class HudOsdPolicyTest {
    @Test fun rtssFullPresetUsesTidyGhostClickThroughDefaults() {
        val spec = HudOsdPolicy.presetSpec(HudOsdPreset.RTSS_FULL)
        assertEquals(HudOsdLayout.VERTICAL, spec.layout)
        assertEquals(HudOsdColorScheme.THRESHOLD, spec.colorScheme)
        assertEquals(HudOsdGraphMode.LINE, spec.graphMode)
        assertTrue(spec.clickThrough)
        assertTrue(spec.tidyGrid)
        assertTrue(spec.zeroChrome)
        assertTrue(spec.showFps)
        assertEquals(0.0f, spec.bgOpacity, 0.001f)
        assertEquals(0.90f, spec.scale, 0.001f)
        assertEquals(10, spec.selectedKeys.size)
    }

    @Test fun tidyGridPairsMatchExactFiveByTwoSemanticOrder() {
        val config = HudOsdConfig()
        val active = HudOsdPolicy.activeSpecs(config)
        val paired = HudOsdPolicy.arrangeTidyGridPairs(active).map { it.metric }
        assertEquals(
            listOf(
                HudMetric.FPS, HudMetric.FPS_LOW,
                HudMetric.FRAME_TIME, HudMetric.SOC_TEMP,
                HudMetric.CPU_LOAD, HudMetric.CPU_TEMP,
                HudMetric.GPU_LOAD, HudMetric.GPU_CLOCK,
                HudMetric.RAM_USED, HudMetric.BATTERY_POWER
            ),
            paired
        )
    }

    @Test fun fpsCanBeDisabledInModularOsd() {
        val config = HudOsdConfig(showFps = false, selectedKeys = setOf(HudMetric.SOC_TEMP.key, HudMetric.RAM_USED.key))
        val active = HudOsdPolicy.activeSpecs(config).map { it.metric }
        assertFalse(HudMetric.FPS in active)
        assertEquals(listOf(HudMetric.SOC_TEMP, HudMetric.RAM_USED), active)
    }

    @Test fun moveKeyReordersMetricsCleanlyWithinBounds() {
        val initial = "fps,frame_time,cpu_load"
        val movedUp = HudOsdPolicy.moveKey(initial, "cpu_load", -1)
        val ordered = HudOsdPolicy.orderedCatalog(movedUp).take(3).map { it.metric.key }
        assertEquals(listOf("fps", "cpu_load", "frame_time"), ordered)
        val clamped = HudOsdPolicy.moveKey(movedUp, "fps", -1)
        assertEquals(listOf("fps", "cpu_load", "frame_time"), HudOsdPolicy.orderedCatalog(clamped).take(3).map { it.metric.key })
    }

    @Test fun compactValueFormattingAndMissingDataHandling() {
        assertEquals("119", HudOsdPolicy.formatCompactValue(HudMetric.FPS, HudReading(118.6, "FPS", "s", 1, "valid")))
        assertEquals("8.4ms", HudOsdPolicy.formatCompactValue(HudMetric.FRAME_TIME, HudReading(8.42, "ms", "s", 1, "valid")))
        assertEquals("928M", HudOsdPolicy.formatCompactValue(HudMetric.GPU_CLOCK, HudReading(928.0, "MHz", "s", 1, "valid")))
        assertEquals("5.3G", HudOsdPolicy.formatCompactValue(HudMetric.RAM_USED, HudReading(5.29, "GiB", "s", 1, "valid")))
        assertEquals("5.1W", HudOsdPolicy.formatCompactValue(HudMetric.BATTERY_POWER, HudReading(5.12, "W", "s", 1, "valid")))
        assertEquals("43°C", HudOsdPolicy.formatCompactValue(HudMetric.SOC_TEMP, HudReading(43.2, "°C", "s", 1, "valid")))
        assertEquals("—", HudOsdPolicy.formatCompactValue(HudMetric.FPS, HudReading(null, "FPS", "s", 1, "stale")))
    }

    @Test fun thresholdNeonAndMonoColorsResolveAccurately() {
        val mintFps = HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(115.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD)
        val warnFps = HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(88.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD)
        val dangerFps = HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(50.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.THRESHOLD)
        val monoFps = HudOsdPolicy.resolveValueColorArgb(HudMetric.FPS, HudReading(50.0, "FPS", "s", 1, "valid"), 120f, HudOsdColorScheme.MONO)
        val neonGpu = HudOsdPolicy.resolveValueColorArgb(HudMetric.GPU_LOAD, HudReading(50.0, "%", "s", 1, "valid"), 120f, HudOsdColorScheme.NEON)
        assertEquals(HudOsdPolicy.COLOR_MINT, mintFps)
        assertEquals(HudOsdPolicy.COLOR_WARN, warnFps)
        assertEquals(HudOsdPolicy.COLOR_DANGER, dangerFps)
        assertEquals(HudOsdPolicy.COLOR_WHITE, monoFps)
        assertEquals(HudOsdCategory.GPU.colorArgb, neonGpu)
    }

    @Test fun thermalPowerPresetDisablesFpsAndUsesGrid2Neon() {
        val spec = HudOsdPolicy.presetSpec(HudOsdPreset.THERMAL_POWER)
        assertEquals(HudOsdLayout.GRID2, spec.layout)
        assertEquals(HudOsdColorScheme.NEON, spec.colorScheme)
        assertFalse(spec.showFps)
        assertFalse(spec.clickThrough)
        assertFalse(spec.zeroChrome)
    }
}
