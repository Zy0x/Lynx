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
        assertTrue(spec.columnDivider)
        assertFalse(spec.rowDivider)
        assertEquals(9, spec.columnGapDp)
        assertEquals(2, spec.rowGapDp)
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
        assertTrue(spec.columnDivider)
        assertFalse(spec.rowDivider)
        assertEquals(10, spec.columnGapDp)
        assertEquals(3, spec.rowGapDp)
    }

    @Test fun resolveColumnsSupportsOneToFourColumnsAndCustomPlans() {
        val base = HudOsdConfig()
        assertEquals(1, HudOsdPolicy.resolveColumns(base.copy(columns = 1)).size)
        assertEquals(10, HudOsdPolicy.resolveColumns(base.copy(columns = 1))[0].size)

        val twoTidy = HudOsdPolicy.resolveColumns(base.copy(columns = 2, tidyGrid = true))
        assertEquals(2, twoTidy.size)
        assertEquals(listOf(HudMetric.FPS, HudMetric.FRAME_TIME, HudMetric.CPU_LOAD, HudMetric.GPU_LOAD, HudMetric.RAM_USED), twoTidy[0].map { it.metric })
        assertEquals(listOf(HudMetric.FPS_LOW, HudMetric.SOC_TEMP, HudMetric.CPU_TEMP, HudMetric.GPU_CLOCK, HudMetric.BATTERY_POWER), twoTidy[1].map { it.metric })

        val threeCols = HudOsdPolicy.resolveColumns(base.copy(columns = 3, tidyGrid = false))
        assertEquals(3, threeCols.size)
        assertEquals(10, threeCols.sumOf { it.size })

        val fourCols = HudOsdPolicy.resolveColumns(base.copy(columns = 4, tidyGrid = false))
        assertEquals(4, fourCols.size)
        assertEquals(10, fourCols.sumOf { it.size })
    }

    @Test fun moveMetricAcrossAndWithinColumnsUpdatesPlanCleanly() {
        val cfg = HudOsdConfig(columns = 2, tidyGrid = true)
        val movedToCol2 = HudOsdPolicy.moveMetricToColumn(cfg, HudMetric.FPS.key, 1)
        val colsAfterMove = HudOsdPolicy.resolveColumns(cfg.copy(columnPlanCsv = movedToCol2))
        assertFalse(colsAfterMove[0].any { it.metric == HudMetric.FPS })
        assertTrue(colsAfterMove[1].any { it.metric == HudMetric.FPS })

        val movedUp = HudOsdPolicy.moveMetricInColumn(cfg.copy(columnPlanCsv = movedToCol2), HudMetric.FPS.key, -1)
        val reordered = HudOsdPolicy.resolveColumns(cfg.copy(columnPlanCsv = movedUp))[1].map { it.metric }
        assertEquals(HudMetric.FPS, reordered[reordered.indexOf(HudMetric.FPS)])
        assertEquals(HudMetric.FPS, reordered[reordered.size - 2])

        // Newly enabled metric lands automatically into the shortest column
        val withExtra = cfg.copy(
            columnPlanCsv = "fps,frame_time,cpu_load|fps_low",
            selectedKeys = setOf(HudMetric.FPS.key, HudMetric.FRAME_TIME.key, HudMetric.CPU_LOAD.key, HudMetric.FPS_LOW.key, HudMetric.SOC_TEMP.key)
        )
        val resolvedExtra = HudOsdPolicy.resolveColumns(withExtra)
        assertEquals(3, resolvedExtra[0].size)
        assertEquals(listOf(HudMetric.FPS_LOW, HudMetric.SOC_TEMP), resolvedExtra[1].map { it.metric })
    }

    @Test fun labelModesAndLegacyClassicMigrationMapAccurately() {
        val fps = HudOsdPolicy.specOf(HudMetric.FPS)
        assertEquals("FPS", HudOsdPolicy.resolveLabelText(fps, HudOsdLabelMode.SHORT))
        assertEquals("FPS Game", HudOsdPolicy.resolveLabelText(fps, HudOsdLabelMode.FULL))
        assertEquals("", HudOsdPolicy.resolveLabelText(fps, HudOsdLabelMode.VALUE_ONLY))
        assertEquals(HudOsdPreset.RTSS_FULL, HudOsdPolicy.presetFromLegacyClassicStyle(1))
        assertEquals(HudOsdPreset.GHOST, HudOsdPolicy.presetFromLegacyClassicStyle(2))
        assertEquals(HudOsdPreset.ESPORTS_MIN, HudOsdPolicy.presetFromLegacyClassicStyle(3))
        assertEquals(HudOsdPreset.THERMAL_POWER, HudOsdPolicy.presetFromLegacyClassicStyle(4))
        assertEquals(HudOsdPreset.GHOST, HudOsdPolicy.presetFromLegacyClassicStyle(6))
    }
}
