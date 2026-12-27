package com.noir.lynx.feature.hud.ui

import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudReading
import kotlin.math.roundToInt

enum class HudOsdLayout(val key: String) {
    VERTICAL("vertical"),
    HORIZONTAL("horizontal"),
    GRID2("grid2"),
    PILL("pill");

    companion object {
        fun fromKey(key: String?): HudOsdLayout = entries.firstOrNull { it.key == key } ?: VERTICAL
    }
}

enum class HudOsdColorScheme(val key: String) {
    THRESHOLD("threshold"),
    NEON("neon"),
    MONO("mono");

    companion object {
        fun fromKey(key: String?): HudOsdColorScheme = entries.firstOrNull { it.key == key } ?: THRESHOLD
    }
}

enum class HudOsdGraphMode(val key: String) {
    OFF("off"),
    LINE("line"),
    BARS("bars");

    companion object {
        fun fromKey(key: String?): HudOsdGraphMode = entries.firstOrNull { it.key == key } ?: LINE
    }
}

enum class HudOsdColumnAlign(val key: String) {
    BETWEEN("between"),
    LEFT("left"),
    RIGHT("right"),
    STACKED("stacked");

    companion object {
        fun fromKey(key: String?): HudOsdColumnAlign = entries.firstOrNull { it.key == key } ?: BETWEEN
    }
}

enum class HudOsdLabelMode(val key: String) {
    SHORT("short"),
    FULL("full"),
    VALUE_ONLY("value");

    companion object {
        fun fromKey(key: String?): HudOsdLabelMode = entries.firstOrNull { it.key == key } ?: SHORT
    }
}

enum class HudOsdCategory(val shortLabel: String, val colorArgb: Long) {
    FPS("FPS", 0xFF00F5A0),
    CPU("CPU", 0xFF38BDF8),
    GPU("GPU", 0xFFA7F3D0),
    TMP("TMP", 0xFFFBBF24),
    MEM("MEM", 0xFFCBD5E1),
    BAT("BAT", 0xFFFB923C)
}

enum class HudOsdPreset(val key: String) {
    RTSS_FULL("rtss_full"),
    ESPORTS_MIN("esports_min"),
    THERMAL_POWER("thermal_power"),
    GHOST("ghost")
}

data class HudOsdMetricSpec(
    val metric: HudMetric,
    val tidyLabel: String,
    val category: HudOsdCategory,
    val fullLabel: String = tidyLabel
)

data class HudOsdConfig(
    val layout: HudOsdLayout = HudOsdLayout.VERTICAL,
    val colorScheme: HudOsdColorScheme = HudOsdColorScheme.THRESHOLD,
    val graphMode: HudOsdGraphMode = HudOsdGraphMode.LINE,
    val clickThrough: Boolean = true,
    val tidyGrid: Boolean = true,
    val zeroChrome: Boolean = true,
    val showFps: Boolean = true,
    val scale: Float = 0.90f,
    val bgOpacity: Float = 0.0f,
    val textOpacity: Float = 0.94f,
    val selectedKeys: Set<String> = DEFAULT_RTSS_KEYS,
    val orderCsv: String = "",
    val columns: Int = 2,
    val columnAlign: HudOsdColumnAlign = HudOsdColumnAlign.BETWEEN,
    val labelMode: HudOsdLabelMode = HudOsdLabelMode.SHORT,
    val columnGapDp: Int = 9,
    val rowGapDp: Int = 2,
    val columnDivider: Boolean = true,
    val rowDivider: Boolean = false,
    val columnPlanCsv: String = "",
    val bypassCutout: Boolean = true,
    val bypassStatusBar: Boolean = true
) {
    companion object {
        val DEFAULT_RTSS_KEYS: Set<String> = setOf(
            HudMetric.FPS.key,
            HudMetric.FPS_LOW.key,
            HudMetric.FRAME_TIME.key,
            HudMetric.CPU_LOAD.key,
            HudMetric.CPU_TEMP.key,
            HudMetric.GPU_LOAD.key,
            HudMetric.GPU_CLOCK.key,
            HudMetric.SOC_TEMP.key,
            HudMetric.RAM_USED.key,
            HudMetric.BATTERY_POWER.key
        )

        fun fromPreferences(prefs: HudPreferences): HudOsdConfig = HudOsdConfig(
            layout = HudOsdLayout.fromKey(prefs.osdLayout),
            colorScheme = HudOsdColorScheme.fromKey(prefs.osdColorScheme),
            graphMode = HudOsdGraphMode.fromKey(prefs.osdGraphMode),
            clickThrough = prefs.osdClickThrough,
            tidyGrid = prefs.osdTidyGrid,
            zeroChrome = prefs.osdZeroChrome,
            showFps = prefs.osdShowFps,
            scale = prefs.osdScale.coerceIn(0.55f, 1.40f),
            bgOpacity = prefs.osdBgOpacity.coerceIn(0.0f, 0.90f),
            textOpacity = prefs.osdTextOpacity.coerceIn(0.35f, 1.0f),
            selectedKeys = prefs.selected,
            orderCsv = prefs.osdOrderCsv,
            columns = prefs.osdColumns.coerceIn(1, 4),
            columnAlign = HudOsdColumnAlign.fromKey(prefs.osdColumnAlign),
            labelMode = HudOsdLabelMode.fromKey(prefs.osdLabelMode),
            columnGapDp = prefs.osdColumnGapDp.coerceIn(4, 20),
            rowGapDp = prefs.osdRowGapDp.coerceIn(0, 8),
            columnDivider = prefs.osdColumnDivider,
            rowDivider = prefs.osdRowDivider,
            columnPlanCsv = prefs.osdColumnPlanCsv,
            bypassCutout = prefs.osdBypassCutout,
            bypassStatusBar = prefs.osdBypassStatusBar
        )
    }
}

data class HudOsdPresetSpec(
    val preset: HudOsdPreset,
    val layout: HudOsdLayout,
    val colorScheme: HudOsdColorScheme,
    val graphMode: HudOsdGraphMode,
    val clickThrough: Boolean,
    val tidyGrid: Boolean,
    val zeroChrome: Boolean,
    val showFps: Boolean,
    val scale: Float,
    val bgOpacity: Float,
    val textOpacity: Float,
    val selectedKeys: Set<String>,
    val columns: Int = 2,
    val columnAlign: HudOsdColumnAlign = HudOsdColumnAlign.BETWEEN,
    val labelMode: HudOsdLabelMode = HudOsdLabelMode.SHORT,
    val columnDivider: Boolean = true,
    val rowDivider: Boolean = false,
    val columnGapDp: Int = 9,
    val rowGapDp: Int = 2
)

internal object HudOsdPolicy {
    const val COLOR_MINT = 0xFF00F5A0L
    const val COLOR_SKY = 0xFF38BDF8L
    const val COLOR_WARN = 0xFFFBBF24L
    const val COLOR_DANGER = 0xFFFF4D6AL
    const val COLOR_WHITE = 0xFFF8FAFCL
    const val COLOR_SLATE = 0xFFF1F5F9L

    val catalog: List<HudOsdMetricSpec> = listOf(
        HudOsdMetricSpec(HudMetric.FPS, "FPS", HudOsdCategory.FPS, "FPS Game"),
        HudOsdMetricSpec(HudMetric.FPS_LOW, "1%L", HudOsdCategory.FPS, "1% Low"),
        HudOsdMetricSpec(HudMetric.FRAME_TIME, "FT", HudOsdCategory.FPS, "Frametime"),
        HudOsdMetricSpec(HudMetric.FRAME_AVERAGE, "AVG", HudOsdCategory.FPS, "Rata FT"),
        HudOsdMetricSpec(HudMetric.DISPLAY_HZ, "HZ", HudOsdCategory.FPS, "Refresh"),
        HudOsdMetricSpec(HudMetric.CPU_LOAD, "CPU", HudOsdCategory.CPU, "CPU Load"),
        HudOsdMetricSpec(HudMetric.CPU_CLOCK, "C·CLK", HudOsdCategory.CPU, "CPU Clk"),
        HudOsdMetricSpec(HudMetric.CPU_TEMP, "CPU°", HudOsdCategory.CPU, "CPU Temp"),
        HudOsdMetricSpec(HudMetric.GPU_LOAD, "GPU", HudOsdCategory.GPU, "GPU Load"),
        HudOsdMetricSpec(HudMetric.GPU_CLOCK, "CLK", HudOsdCategory.GPU, "GPU Clk"),
        HudOsdMetricSpec(HudMetric.GPU_TEMP, "GPU°", HudOsdCategory.GPU, "GPU Temp"),
        HudOsdMetricSpec(HudMetric.SOC_TEMP, "SoC", HudOsdCategory.TMP, "SoC Temp"),
        HudOsdMetricSpec(HudMetric.RAM_USED, "RAM", HudOsdCategory.MEM, "RAM Used"),
        HudOsdMetricSpec(HudMetric.BATTERY_TEMP, "BAT°", HudOsdCategory.BAT, "Bat Temp"),
        HudOsdMetricSpec(HudMetric.BATTERY_CURRENT, "mA", HudOsdCategory.BAT, "Arus Bat"),
        HudOsdMetricSpec(HudMetric.BATTERY_POWER, "PWR", HudOsdCategory.BAT, "Daya Bat")
    )

    private val specByMetric: Map<HudMetric, HudOsdMetricSpec> = catalog.associateBy { it.metric }
    private val specByKey: Map<String, HudOsdMetricSpec> = catalog.associateBy { it.metric.key }

    private val tidyPairOrder: List<Pair<HudMetric, HudMetric>> = listOf(
        HudMetric.FPS to HudMetric.FPS_LOW,
        HudMetric.FRAME_TIME to HudMetric.SOC_TEMP,
        HudMetric.CPU_LOAD to HudMetric.CPU_TEMP,
        HudMetric.GPU_LOAD to HudMetric.GPU_CLOCK,
        HudMetric.RAM_USED to HudMetric.BATTERY_POWER
    )

    fun specOf(metric: HudMetric): HudOsdMetricSpec =
        specByMetric[metric] ?: HudOsdMetricSpec(metric, metric.key.uppercase(), HudOsdCategory.MEM)

    fun orderedCatalog(orderCsv: String): List<HudOsdMetricSpec> {
        val parsed = orderCsv.split(',')
            .map { it.trim() }
            .filter { it in specByKey }
            .distinct()
        if (parsed.isEmpty()) return catalog
        val used = parsed.toSet()
        val head = parsed.mapNotNull { specByKey[it] }
        val tail = catalog.filter { it.metric.key !in used }
        return head + tail
    }

    fun moveKey(orderCsv: String, key: String, delta: Int): String {
        val list = orderedCatalog(orderCsv).map { it.metric.key }.toMutableList()
        val idx = list.indexOf(key)
        if (idx < 0) return list.joinToString(",")
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target == idx) return list.joinToString(",")
        val item = list.removeAt(idx)
        list.add(target, item)
        return list.joinToString(",")
    }

    fun activeSpecs(config: HudOsdConfig): List<HudOsdMetricSpec> {
        val selected = config.selectedKeys
        return orderedCatalog(config.orderCsv).filter { spec ->
            if (spec.metric == HudMetric.FPS) config.showFps else spec.metric.key in selected
        }
    }

    /** Arranges metrics into the crisp 5x2 semantic RTSS table, then appends any extras cleanly. */
    fun arrangeTidyGridPairs(specs: List<HudOsdMetricSpec>): List<HudOsdMetricSpec> {
        if (specs.size <= 1) return specs
        val byMetric = specs.associateBy { it.metric }
        val ordered = ArrayList<HudOsdMetricSpec>(specs.size)
        val placed = HashSet<HudMetric>()
        for ((left, right) in tidyPairOrder) {
            val lSpec = byMetric[left]
            val rSpec = byMetric[right]
            if (lSpec != null && rSpec != null) {
                ordered.add(lSpec)
                ordered.add(rSpec)
                placed.add(left)
                placed.add(right)
            }
        }
        for (spec in specs) {
            if (spec.metric !in placed) ordered.add(spec)
        }
        return ordered
    }

    fun resolveLabelText(spec: HudOsdMetricSpec, mode: HudOsdLabelMode): String = when (mode) {
        HudOsdLabelMode.SHORT -> spec.tidyLabel
        HudOsdLabelMode.FULL -> spec.fullLabel
        HudOsdLabelMode.VALUE_ONLY -> ""
    }

    /**
     * Resolves active metrics into explicit column buckets (1..4 columns).
     * Supports custom per-column plans (`col0|col1|col2|col3`), classic 5x2 semantic pairing,
     * and balanced automatic column distribution.
     */
    fun resolveColumns(config: HudOsdConfig): List<List<HudOsdMetricSpec>> {
        val active = activeSpecs(config)
        val colCount = config.columns.coerceIn(1, 4)
        if (active.isEmpty()) return List(colCount) { emptyList() }
        if (colCount == 1) return listOf(active)

        val activeByKey = active.associateBy { it.metric.key }
        val planRaw = config.columnPlanCsv.trim()
        if (planRaw.isNotEmpty()) {
            val buckets = MutableList(colCount) { mutableListOf<HudOsdMetricSpec>() }
            val placed = HashSet<String>()
            planRaw.split('|').forEachIndexed { colIdx, segment ->
                val targetCol = colIdx.coerceIn(0, colCount - 1)
                segment.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { key ->
                    val spec = activeByKey[key]
                    if (spec != null && placed.add(key)) {
                        buckets[targetCol].add(spec)
                    }
                }
            }
            // Place any newly enabled active metrics not yet in the saved plan into the shortest column.
            for (spec in active) {
                if (spec.metric.key !in placed) {
                    val shortest = buckets.indices.minByOrNull { buckets[it].size } ?: 0
                    buckets[shortest].add(spec)
                }
            }
            return buckets.map { it.toList() }
        }

        if (colCount == 2 && config.tidyGrid && config.layout == HudOsdLayout.VERTICAL) {
            val paired = arrangeTidyGridPairs(active)
            val left = ArrayList<HudOsdMetricSpec>()
            val right = ArrayList<HudOsdMetricSpec>()
            paired.forEachIndexed { idx, spec ->
                if (idx % 2 == 0) left.add(spec) else right.add(spec)
            }
            return listOf(left, right)
        }

        val buckets = MutableList(colCount) { mutableListOf<HudOsdMetricSpec>() }
        active.forEachIndexed { idx, spec ->
            buckets[idx % colCount].add(spec)
        }
        return buckets.map { it.toList() }
    }

    fun serializeColumnPlan(columns: List<List<HudOsdMetricSpec>>): String =
        columns.joinToString("|") { col -> col.joinToString(",") { it.metric.key } }

    fun moveMetricToColumn(config: HudOsdConfig, key: String, targetCol: Int): String {
        val colCount = config.columns.coerceIn(1, 4)
        val clampedCol = targetCol.coerceIn(0, colCount - 1)
        val buckets = resolveColumns(config).map { it.toMutableList() }.toMutableList()
        var found: HudOsdMetricSpec? = null
        for (col in buckets) {
            val idx = col.indexOfFirst { it.metric.key == key }
            if (idx >= 0) {
                found = col.removeAt(idx)
                break
            }
        }
        if (found != null) {
            buckets[clampedCol].add(found)
        }
        return serializeColumnPlan(buckets)
    }

    fun moveMetricInColumn(config: HudOsdConfig, key: String, delta: Int): String {
        val buckets = resolveColumns(config).map { it.toMutableList() }
        for (col in buckets) {
            val idx = col.indexOfFirst { it.metric.key == key }
            if (idx >= 0) {
                val target = (idx + delta).coerceIn(0, col.lastIndex)
                if (target != idx) {
                    val item = col.removeAt(idx)
                    col.add(target, item)
                }
                break
            }
        }
        return serializeColumnPlan(buckets)
    }

    fun presetFromLegacyClassicStyle(style: Int): HudOsdPreset = when (style) {
        2, 5, 6 -> HudOsdPreset.GHOST
        3 -> HudOsdPreset.ESPORTS_MIN
        4 -> HudOsdPreset.THERMAL_POWER
        else -> HudOsdPreset.RTSS_FULL
    }

    fun presetSpec(preset: HudOsdPreset): HudOsdPresetSpec = when (preset) {
        HudOsdPreset.RTSS_FULL -> HudOsdPresetSpec(
            preset = preset,
            layout = HudOsdLayout.VERTICAL,
            colorScheme = HudOsdColorScheme.THRESHOLD,
            graphMode = HudOsdGraphMode.LINE,
            clickThrough = true,
            tidyGrid = true,
            zeroChrome = true,
            showFps = true,
            scale = 0.90f,
            bgOpacity = 0.0f,
            textOpacity = 0.94f,
            selectedKeys = HudOsdConfig.DEFAULT_RTSS_KEYS,
            columns = 2,
            columnDivider = true,
            rowDivider = false,
            columnGapDp = 9,
            rowGapDp = 2
        )
        HudOsdPreset.ESPORTS_MIN -> HudOsdPresetSpec(
            preset = preset,
            layout = HudOsdLayout.PILL,
            colorScheme = HudOsdColorScheme.THRESHOLD,
            graphMode = HudOsdGraphMode.LINE,
            clickThrough = true,
            tidyGrid = true,
            zeroChrome = true,
            showFps = true,
            scale = 0.85f,
            bgOpacity = 0.45f,
            textOpacity = 0.94f,
            selectedKeys = setOf(HudMetric.FPS.key, HudMetric.FPS_LOW.key, HudMetric.FRAME_TIME.key),
            columns = 3,
            columnDivider = false,
            rowDivider = false,
            columnGapDp = 8,
            rowGapDp = 2
        )
        HudOsdPreset.THERMAL_POWER -> HudOsdPresetSpec(
            preset = preset,
            layout = HudOsdLayout.GRID2,
            colorScheme = HudOsdColorScheme.NEON,
            graphMode = HudOsdGraphMode.OFF,
            clickThrough = false,
            tidyGrid = false,
            zeroChrome = false,
            showFps = false,
            scale = 0.95f,
            bgOpacity = 0.72f,
            textOpacity = 1.0f,
            selectedKeys = setOf(
                HudMetric.CPU_TEMP.key,
                HudMetric.GPU_TEMP.key,
                HudMetric.SOC_TEMP.key,
                HudMetric.BATTERY_TEMP.key,
                HudMetric.BATTERY_CURRENT.key,
                HudMetric.BATTERY_POWER.key,
                HudMetric.RAM_USED.key,
                HudMetric.DISPLAY_HZ.key
            ),
            columns = 2,
            columnDivider = true,
            rowDivider = false,
            columnGapDp = 10,
            rowGapDp = 3
        )
        HudOsdPreset.GHOST -> HudOsdPresetSpec(
            preset = preset,
            layout = HudOsdLayout.HORIZONTAL,
            colorScheme = HudOsdColorScheme.THRESHOLD,
            graphMode = HudOsdGraphMode.BARS,
            clickThrough = true,
            tidyGrid = true,
            zeroChrome = true,
            showFps = true,
            scale = 0.80f,
            bgOpacity = 0.0f,
            textOpacity = 0.68f,
            selectedKeys = setOf(
                HudMetric.FPS.key,
                HudMetric.FPS_LOW.key,
                HudMetric.CPU_LOAD.key,
                HudMetric.GPU_LOAD.key,
                HudMetric.SOC_TEMP.key
            ),
            columns = 2,
            columnDivider = true,
            rowDivider = false,
            columnGapDp = 8,
            rowGapDp = 2
        )
    }

    fun formatCompactValue(metric: HudMetric, reading: HudReading): String {
        val v = reading.value?.takeIf { reading.status == "valid" && it.isFinite() } ?: return "—"
        return when (metric) {
            HudMetric.FPS, HudMetric.FPS_LOW -> v.roundToInt().toString()
            HudMetric.FRAME_TIME, HudMetric.FRAME_AVERAGE -> String.format(java.util.Locale.US, "%.1fms", v)
            HudMetric.DISPLAY_HZ -> "${v.roundToInt()}Hz"
            HudMetric.CPU_LOAD, HudMetric.GPU_LOAD, HudMetric.BATTERY_LEVEL -> "${v.roundToInt()}%"
            HudMetric.CPU_CLOCK, HudMetric.GPU_CLOCK -> "${v.roundToInt()}M"
            HudMetric.CPU_TEMP, HudMetric.GPU_TEMP, HudMetric.SOC_TEMP, HudMetric.BATTERY_TEMP -> "${v.roundToInt()}°C"
            HudMetric.RAM_USED, HudMetric.RAM_TOTAL -> String.format(java.util.Locale.US, "%.1fG", v)
            HudMetric.BATTERY_CURRENT -> "${v.roundToInt()}mA"
            HudMetric.BATTERY_POWER -> String.format(java.util.Locale.US, "%.1fW", v)
            HudMetric.BATTERY_VOLTAGE -> "${v.roundToInt()}mV"
        }
    }

    fun resolveValueColorArgb(
        metric: HudMetric,
        reading: HudReading,
        targetHz: Float,
        scheme: HudOsdColorScheme
    ): Long {
        if (scheme == HudOsdColorScheme.MONO) return COLOR_WHITE
        if (scheme == HudOsdColorScheme.NEON) return specOf(metric).category.colorArgb
        val v = reading.value?.takeIf { reading.status == "valid" && it.isFinite() } ?: return COLOR_SLATE
        val hz = targetHz.coerceAtLeast(30f).toDouble()
        return when (metric) {
            HudMetric.FPS, HudMetric.FRAME_AVERAGE -> {
                val ratio = if (metric == HudMetric.FPS) v / hz else (1000.0 / v.coerceAtLeast(1.0)) / hz
                when {
                    ratio >= 0.88 -> COLOR_MINT
                    ratio >= 0.65 -> COLOR_WARN
                    else -> COLOR_DANGER
                }
            }
            HudMetric.FPS_LOW -> {
                val ratio = v / hz
                when {
                    ratio >= 0.72 -> COLOR_MINT
                    ratio >= 0.50 -> COLOR_WARN
                    else -> COLOR_DANGER
                }
            }
            HudMetric.FRAME_TIME -> {
                val idealMs = 1000.0 / hz
                when {
                    v <= idealMs * 1.25 -> COLOR_MINT
                    v <= idealMs * 1.90 -> COLOR_WARN
                    else -> COLOR_DANGER
                }
            }
            HudMetric.CPU_TEMP, HudMetric.GPU_TEMP, HudMetric.SOC_TEMP -> when {
                v < 44.0 -> COLOR_MINT
                v < 50.0 -> COLOR_WARN
                else -> COLOR_DANGER
            }
            HudMetric.BATTERY_TEMP -> when {
                v < 38.0 -> COLOR_MINT
                v < 42.0 -> COLOR_WARN
                else -> COLOR_DANGER
            }
            HudMetric.GPU_LOAD, HudMetric.GPU_CLOCK, HudMetric.DISPLAY_HZ -> COLOR_SKY
            else -> COLOR_SLATE
        }
    }

    fun resolveLabelColorArgb(spec: HudOsdMetricSpec, scheme: HudOsdColorScheme): Long =
        if (scheme == HudOsdColorScheme.NEON) spec.category.colorArgb else 0xFFE2E8F0L

    fun sampleColorArgb(frameTimeMs: Float, targetHz: Float, scheme: HudOsdColorScheme): Long {
        if (scheme == HudOsdColorScheme.MONO) return COLOR_WHITE
        val idealMs = 1000f / targetHz.coerceAtLeast(30f)
        return when {
            frameTimeMs <= idealMs * 1.25f -> COLOR_MINT
            frameTimeMs <= idealMs * 1.90f -> COLOR_WARN
            else -> COLOR_DANGER
        }
    }
}
