package com.noir.lynx.feature.hud.ui

import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudReading
import org.json.JSONObject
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

data class HudOsdMetricOverride(
    val label: String = "",
    val hideUnit: Boolean = false,
    val colorHex: String = "",
    val warn: Double? = null,
    val crit: Double? = null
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
    val bypassStatusBar: Boolean = true,
    // Studio v2 expanded controls (all defaults match v3.4.236 1:1)
    val showUnits: Boolean = true,
    val headerText: String = "LYNX RTSS",
    val fontWeight: Int = 700,
    val haloStrength: Int = 85,
    val bgTintHex: String = "#0F1217",
    val cornerRadiusDp: Int = 8,
    val padHDp: Int = 7,
    val borderWidthDp: Float = 0f,
    val colMinWidthDp: Int = 68,
    val metricOverridesJson: String = "",
    val graphPos: String = "bottom",
    val graphHeightDp: Int = 18,
    val graphSamples: Int = 60,
    val graphScale: String = "auto",
    val graphTargetFps: Int = 0,
    val graphMeta: Boolean = false,
    val handleWidthDp: Int = 5,
    val handleLengthDp: Int = 56,
    val handleOpacityPct: Int = 85,
    val handleColorHex: String = "#FFFFFF",
    val handleFadeSec: Int = 0,
    val handleDoubleTapAction: String = "none",
    val handleSingleTapAction: String = "sidebar",
    val handleLongPressAction: String = "drag",
    val handleSwipeInAction: String = "sidebar",
    val handleFreeFloat: Boolean = false,
    val handleLocked: Boolean = false,
    val handleHideOnIme: Boolean = true,
    val handleDockSide: String = "global",
    val drawerBgOpacityPct: Int = 94,
    val drawerHiddenTilesCsv: String = "",
    val osdAutoContrastMode: String = "off",
    val telemetryPollMs: Long = 750L,
    val autoHideLauncher: Boolean = false,
    val autoDimIdle: Boolean = false,
    val pauseOnClosed: Boolean = true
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
            bypassStatusBar = prefs.osdBypassStatusBar,
            showUnits = prefs.osdShowUnits,
            headerText = prefs.osdHeaderText.trim().take(16).ifEmpty { "LYNX RTSS" },
            fontWeight = prefs.osdFontWeight.let { if (it in setOf(400, 600, 700)) it else 700 },
            haloStrength = prefs.osdHaloStrength.coerceIn(0, 100),
            bgTintHex = HudOsdPolicy.normalizeHex(prefs.osdBgTintHex, "#0F1217"),
            cornerRadiusDp = prefs.osdCornerRadiusDp.coerceIn(0, 22),
            padHDp = prefs.osdPadHDp.coerceIn(2, 14),
            borderWidthDp = prefs.osdBorderWidthDp.coerceIn(0f, 2f),
            colMinWidthDp = prefs.osdColMinWidthDp.coerceIn(44, 116),
            metricOverridesJson = prefs.osdMetricOverridesJson,
            graphPos = if (prefs.osdGraphPos == "top") "top" else "bottom",
            graphHeightDp = prefs.osdGraphHeightDp.coerceIn(10, 36),
            graphSamples = prefs.osdGraphSamples.let { if (it in setOf(30, 60, 120)) it else 60 },
            graphScale = prefs.osdGraphScale.let { if (it in setOf("auto", "16.6", "33.3", "50")) it else "auto" },
            graphTargetFps = prefs.osdGraphTargetFps.let { if (it in setOf(0, 60, 90, 120)) it else 0 },
            graphMeta = prefs.osdGraphMeta,
            handleWidthDp = prefs.handleWidthDp.coerceIn(3, 10),
            handleLengthDp = prefs.handleLengthDp.coerceIn(36, 120),
            handleOpacityPct = prefs.handleOpacityPct.coerceIn(20, 100),
            handleColorHex = HudOsdPolicy.normalizeHex(prefs.handleColorHex, "#FFFFFF"),
            handleFadeSec = prefs.handleFadeSec.let { if (it in setOf(0, 3, 5, 10)) it else 0 },
            handleDoubleTapAction = HudOsdPolicy.normalizeHandleAction(prefs.handleDoubleTapAction, "none"),
            handleSingleTapAction = HudOsdPolicy.normalizeHandleAction(prefs.handleSingleTapAction, "sidebar"),
            handleLongPressAction = HudOsdPolicy.normalizeHandleAction(prefs.handleLongPressAction, "drag", allowDrag = true),
            handleSwipeInAction = HudOsdPolicy.normalizeHandleAction(prefs.handleSwipeInAction, "sidebar"),
            handleFreeFloat = prefs.handleFreeFloat,
            handleLocked = prefs.handleLocked,
            handleHideOnIme = prefs.handleHideOnIme,
            handleDockSide = HudOsdPolicy.normalizeDockSide(prefs.handleDockSide),
            drawerBgOpacityPct = prefs.drawerBgOpacityPct.coerceIn(65, 100),
            drawerHiddenTilesCsv = prefs.drawerHiddenTilesCsv,
            osdAutoContrastMode = HudAutoContrast.normalizeMode(prefs.osdAutoContrastMode),
            telemetryPollMs = prefs.telemetryPollMs.let { if (it in setOf(250L, 500L, 750L, 1000L, 2000L)) it else 750L },
            autoHideLauncher = prefs.autoHideLauncher,
            autoDimIdle = prefs.autoDimIdle,
            pauseOnClosed = prefs.pauseOnClosed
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

    fun resolveLabelText(
        spec: HudOsdMetricSpec,
        mode: HudOsdLabelMode,
        override: HudOsdMetricOverride? = null
    ): String {
        val custom = override?.label?.trim().orEmpty()
        if (custom.isNotEmpty() && mode != HudOsdLabelMode.VALUE_ONLY) return custom.take(8)
        return when (mode) {
            HudOsdLabelMode.SHORT -> spec.tidyLabel
            HudOsdLabelMode.FULL -> spec.fullLabel
            HudOsdLabelMode.VALUE_ONLY -> ""
        }
    }

    private val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")

    fun normalizeHex(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty()
        return if (hexRegex.matches(trimmed)) trimmed.uppercase(java.util.Locale.US) else fallback
    }

    fun parseHexColorArgb(raw: String?, fallbackArgb: Long): Long {
        val normalized = normalizeHex(raw, "")
        if (normalized.isEmpty()) return fallbackArgb
        val rgb = normalized.removePrefix("#").toLongOrNull(16) ?: return fallbackArgb
        return 0xFF000000L or rgb
    }

    fun parseMetricOverrides(raw: String?): Map<String, HudOsdMetricOverride> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    if (key !in specByKey) return@forEach
                    val item = obj.optJSONObject(key) ?: return@forEach
                    val warn = if (item.has("warn") && !item.isNull("warn")) item.optDouble("warn").takeIf(Double::isFinite) else null
                    val crit = if (item.has("crit") && !item.isNull("crit")) item.optDouble("crit").takeIf(Double::isFinite) else null
                    put(
                        key,
                        HudOsdMetricOverride(
                            label = item.optString("label", "").trim().take(8),
                            hideUnit = item.optBoolean("hideUnit", false),
                            colorHex = normalizeHex(item.optString("color", ""), ""),
                            warn = warn,
                            crit = crit
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun serializeMetricOverrides(map: Map<String, HudOsdMetricOverride>): String {
        if (map.isEmpty()) return ""
        val root = JSONObject()
        map.forEach { (key, ov) ->
            if (key !in specByKey) return@forEach
            val hasData = ov.label.isNotBlank() || ov.hideUnit || ov.colorHex.isNotBlank() || ov.warn != null || ov.crit != null
            if (!hasData) return@forEach
            val o = JSONObject()
            if (ov.label.isNotBlank()) o.put("label", ov.label.trim().take(8))
            if (ov.hideUnit) o.put("hideUnit", true)
            if (ov.colorHex.isNotBlank()) o.put("color", normalizeHex(ov.colorHex, ""))
            if (ov.warn != null && ov.warn.isFinite()) o.put("warn", ov.warn)
            if (ov.crit != null && ov.crit.isFinite()) o.put("crit", ov.crit)
            root.put(key, o)
        }
        return if (root.length() == 0) "" else root.toString()
    }

    fun defaultThresholdPair(metric: HudMetric): Pair<Double, Double>? = when (metric) {
        HudMetric.FPS -> 88.0 to 65.0
        HudMetric.FPS_LOW -> 72.0 to 50.0
        HudMetric.FRAME_TIME, HudMetric.FRAME_AVERAGE -> 11.0 to 16.0
        HudMetric.CPU_LOAD -> 75.0 to 90.0
        HudMetric.GPU_LOAD -> 85.0 to 96.0
        HudMetric.CPU_TEMP, HudMetric.GPU_TEMP, HudMetric.SOC_TEMP -> 44.0 to 50.0
        HudMetric.BATTERY_TEMP -> 38.0 to 42.0
        else -> null
    }

    val HANDLE_ACTIONS: List<Pair<String, String>> = listOf(
        "none" to "Mati",
        "sidebar" to "Buka sidebar",
        "osd" to "Toggle OSD",
        "click_through" to "Tembus / Geser",
        "snap" to "Snapshot",
        "screenshot" to "Screenshot",
        "record" to "Rekam layar",
        "ram" to "Boost RAM",
        "autoskip" to "Auto-Skip",
        "focus" to "Mode Fokus",
        "hide_temp" to "Sembunyi 30d"
    )
    val HANDLE_LONG_PRESS_ACTIONS: List<Pair<String, String>> = listOf(
        "drag" to "Geser pegangan"
    ) + HANDLE_ACTIONS

    val DRAWER_QUICK_TILES: List<Pair<String, String>> = listOf(
        "shot" to "Screenshot",
        "record" to "Rekam",
        "ram" to "RAM",
        "pin" to "Pin OSD",
        "autoskip" to "Auto-Skip",
        "focus" to "Fokus"
    )

    private val allowedHandleActions = HANDLE_ACTIONS.map { it.first }.toSet()
    private val allowedLongPressActions = HANDLE_LONG_PRESS_ACTIONS.map { it.first }.toSet()
    private val allowedDockSides = setOf("global", "left", "right")
    private val allowedQuickTileKeys = DRAWER_QUICK_TILES.map { it.first }.toSet()

    fun normalizeHandleAction(raw: String?, fallback: String, allowDrag: Boolean = false): String {
        val pool = if (allowDrag) allowedLongPressActions else allowedHandleActions
        return if (raw in pool) raw!! else fallback
    }

    fun normalizeDockSide(raw: String?): String = if (raw in allowedDockSides) raw!! else "global"

    fun resolveEffectiveDockRight(globalDockRight: Boolean, dockSide: String): Boolean = when (dockSide) {
        "left" -> false
        "right" -> true
        else -> globalDockRight
    }

    fun parseHiddenTiles(csv: String?): Set<String> = csv.orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it in allowedQuickTileKeys }
        .toSet()

    fun toggleHiddenTile(csv: String?, key: String): String {
        if (key !in allowedQuickTileKeys) return csv.orEmpty()
        val set = parseHiddenTiles(csv).toMutableSet()
        if (key in set) set.remove(key) else if (set.size < allowedQuickTileKeys.size - 1) set.add(key)
        return set.sorted().joinToString(",")
    }

    fun toJson(config: HudOsdConfig): JSONObject = JSONObject().apply {
        put("layout", config.layout.key)
        put("colorScheme", config.colorScheme.key)
        put("graphMode", config.graphMode.key)
        put("clickThrough", config.clickThrough)
        put("tidyGrid", config.tidyGrid)
        put("zeroChrome", config.zeroChrome)
        put("showFps", config.showFps)
        put("scale", config.scale.toDouble())
        put("bgOpacity", config.bgOpacity.toDouble())
        put("textOpacity", config.textOpacity.toDouble())
        put("selectedKeys", org.json.JSONArray(config.selectedKeys.sorted()))
        put("orderCsv", config.orderCsv)
        put("columns", config.columns)
        put("columnAlign", config.columnAlign.key)
        put("labelMode", config.labelMode.key)
        put("columnGapDp", config.columnGapDp)
        put("rowGapDp", config.rowGapDp)
        put("columnDivider", config.columnDivider)
        put("rowDivider", config.rowDivider)
        put("columnPlanCsv", config.columnPlanCsv)
        put("bypassCutout", config.bypassCutout)
        put("bypassStatusBar", config.bypassStatusBar)
        put("showUnits", config.showUnits)
        put("headerText", config.headerText.take(16))
        put("fontWeight", config.fontWeight)
        put("haloStrength", config.haloStrength)
        put("bgTintHex", config.bgTintHex)
        put("cornerRadiusDp", config.cornerRadiusDp)
        put("padHDp", config.padHDp)
        put("borderWidthDp", config.borderWidthDp.toDouble())
        put("colMinWidthDp", config.colMinWidthDp)
        put("metricOverridesJson", config.metricOverridesJson)
        put("graphPos", config.graphPos)
        put("graphHeightDp", config.graphHeightDp)
        put("graphSamples", config.graphSamples)
        put("graphScale", config.graphScale)
        put("graphTargetFps", config.graphTargetFps)
        put("graphMeta", config.graphMeta)
        put("handleWidthDp", config.handleWidthDp)
        put("handleLengthDp", config.handleLengthDp)
        put("handleOpacityPct", config.handleOpacityPct)
        put("handleColorHex", config.handleColorHex)
        put("handleFadeSec", config.handleFadeSec)
        put("handleDoubleTapAction", config.handleDoubleTapAction)
        put("handleSingleTapAction", config.handleSingleTapAction)
        put("handleLongPressAction", config.handleLongPressAction)
        put("handleSwipeInAction", config.handleSwipeInAction)
        put("handleFreeFloat", config.handleFreeFloat)
        put("handleLocked", config.handleLocked)
        put("handleHideOnIme", config.handleHideOnIme)
        put("handleDockSide", config.handleDockSide)
        put("drawerBgOpacityPct", config.drawerBgOpacityPct)
        put("drawerHiddenTilesCsv", config.drawerHiddenTilesCsv)
        put("osdAutoContrastMode", config.osdAutoContrastMode)
        put("telemetryPollMs", config.telemetryPollMs)
        put("autoHideLauncher", config.autoHideLauncher)
        put("autoDimIdle", config.autoDimIdle)
        put("pauseOnClosed", config.pauseOnClosed)
    }

    fun fromJson(json: JSONObject, fallback: HudOsdConfig = HudOsdConfig()): HudOsdConfig {
        val selKeys = if (json.has("selectedKeys") && json.optJSONArray("selectedKeys") != null) {
            val arr = json.getJSONArray("selectedKeys")
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it in specByKey } }.toSet()
        } else fallback.selectedKeys
        return HudOsdConfig(
            layout = if (json.has("layout")) HudOsdLayout.fromKey(json.optString("layout")) else fallback.layout,
            colorScheme = if (json.has("colorScheme")) HudOsdColorScheme.fromKey(json.optString("colorScheme")) else fallback.colorScheme,
            graphMode = if (json.has("graphMode")) HudOsdGraphMode.fromKey(json.optString("graphMode")) else fallback.graphMode,
            clickThrough = json.optBoolean("clickThrough", fallback.clickThrough),
            tidyGrid = json.optBoolean("tidyGrid", fallback.tidyGrid),
            zeroChrome = json.optBoolean("zeroChrome", fallback.zeroChrome),
            showFps = json.optBoolean("showFps", fallback.showFps),
            scale = json.optDouble("scale", fallback.scale.toDouble()).toFloat().coerceIn(0.55f, 1.40f),
            bgOpacity = json.optDouble("bgOpacity", fallback.bgOpacity.toDouble()).toFloat().coerceIn(0f, 0.90f),
            textOpacity = json.optDouble("textOpacity", fallback.textOpacity.toDouble()).toFloat().coerceIn(0.35f, 1.0f),
            selectedKeys = selKeys,
            orderCsv = json.optString("orderCsv", fallback.orderCsv),
            columns = json.optInt("columns", fallback.columns).coerceIn(1, 4),
            columnAlign = if (json.has("columnAlign")) HudOsdColumnAlign.fromKey(json.optString("columnAlign")) else fallback.columnAlign,
            labelMode = if (json.has("labelMode")) HudOsdLabelMode.fromKey(json.optString("labelMode")) else fallback.labelMode,
            columnGapDp = json.optInt("columnGapDp", fallback.columnGapDp).coerceIn(4, 20),
            rowGapDp = json.optInt("rowGapDp", fallback.rowGapDp).coerceIn(0, 8),
            columnDivider = json.optBoolean("columnDivider", fallback.columnDivider),
            rowDivider = json.optBoolean("rowDivider", fallback.rowDivider),
            columnPlanCsv = json.optString("columnPlanCsv", fallback.columnPlanCsv),
            bypassCutout = json.optBoolean("bypassCutout", fallback.bypassCutout),
            bypassStatusBar = json.optBoolean("bypassStatusBar", fallback.bypassStatusBar),
            showUnits = json.optBoolean("showUnits", fallback.showUnits),
            headerText = json.optString("headerText", fallback.headerText).trim().take(16).ifEmpty { "LYNX RTSS" },
            fontWeight = json.optInt("fontWeight", fallback.fontWeight).let { if (it in setOf(400, 600, 700)) it else 700 },
            haloStrength = json.optInt("haloStrength", fallback.haloStrength).coerceIn(0, 100),
            bgTintHex = normalizeHex(json.optString("bgTintHex", fallback.bgTintHex), fallback.bgTintHex),
            cornerRadiusDp = json.optInt("cornerRadiusDp", fallback.cornerRadiusDp).coerceIn(0, 22),
            padHDp = json.optInt("padHDp", fallback.padHDp).coerceIn(2, 14),
            borderWidthDp = json.optDouble("borderWidthDp", fallback.borderWidthDp.toDouble()).toFloat().coerceIn(0f, 2f),
            colMinWidthDp = json.optInt("colMinWidthDp", fallback.colMinWidthDp).coerceIn(44, 116),
            metricOverridesJson = json.optString("metricOverridesJson", fallback.metricOverridesJson),
            graphPos = json.optString("graphPos", fallback.graphPos).let { if (it == "top") "top" else "bottom" },
            graphHeightDp = json.optInt("graphHeightDp", fallback.graphHeightDp).coerceIn(10, 36),
            graphSamples = json.optInt("graphSamples", fallback.graphSamples).let { if (it in setOf(30, 60, 120)) it else 60 },
            graphScale = json.optString("graphScale", fallback.graphScale).let { if (it in setOf("auto", "16.6", "33.3", "50")) it else "auto" },
            graphTargetFps = json.optInt("graphTargetFps", fallback.graphTargetFps).let { if (it in setOf(0, 60, 90, 120)) it else 0 },
            graphMeta = json.optBoolean("graphMeta", fallback.graphMeta),
            handleWidthDp = json.optInt("handleWidthDp", fallback.handleWidthDp).coerceIn(3, 10),
            handleLengthDp = json.optInt("handleLengthDp", fallback.handleLengthDp).coerceIn(36, 120),
            handleOpacityPct = json.optInt("handleOpacityPct", fallback.handleOpacityPct).coerceIn(20, 100),
            handleColorHex = normalizeHex(json.optString("handleColorHex", fallback.handleColorHex), fallback.handleColorHex),
            handleFadeSec = json.optInt("handleFadeSec", fallback.handleFadeSec).let { if (it in setOf(0, 3, 5, 10)) it else 0 },
            handleDoubleTapAction = normalizeHandleAction(json.optString("handleDoubleTapAction", fallback.handleDoubleTapAction), fallback.handleDoubleTapAction),
            handleSingleTapAction = normalizeHandleAction(json.optString("handleSingleTapAction", fallback.handleSingleTapAction), fallback.handleSingleTapAction),
            handleLongPressAction = normalizeHandleAction(json.optString("handleLongPressAction", fallback.handleLongPressAction), fallback.handleLongPressAction, allowDrag = true),
            handleSwipeInAction = normalizeHandleAction(json.optString("handleSwipeInAction", fallback.handleSwipeInAction), fallback.handleSwipeInAction),
            handleFreeFloat = json.optBoolean("handleFreeFloat", fallback.handleFreeFloat),
            handleLocked = json.optBoolean("handleLocked", fallback.handleLocked),
            handleHideOnIme = json.optBoolean("handleHideOnIme", fallback.handleHideOnIme),
            handleDockSide = normalizeDockSide(json.optString("handleDockSide", fallback.handleDockSide)),
            drawerBgOpacityPct = json.optInt("drawerBgOpacityPct", fallback.drawerBgOpacityPct).coerceIn(65, 100),
            drawerHiddenTilesCsv = json.optString("drawerHiddenTilesCsv", fallback.drawerHiddenTilesCsv),
            osdAutoContrastMode = HudAutoContrast.normalizeMode(json.optString("osdAutoContrastMode", fallback.osdAutoContrastMode)),
            telemetryPollMs = json.optLong("telemetryPollMs", fallback.telemetryPollMs).let { if (it in setOf(250L, 500L, 750L, 1000L, 2000L)) it else 750L },
            autoHideLauncher = json.optBoolean("autoHideLauncher", fallback.autoHideLauncher),
            autoDimIdle = json.optBoolean("autoDimIdle", fallback.autoDimIdle),
            pauseOnClosed = json.optBoolean("pauseOnClosed", fallback.pauseOnClosed)
        )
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

    fun formatCompactValue(
        metric: HudMetric,
        reading: HudReading,
        showUnits: Boolean = true,
        override: HudOsdMetricOverride? = null
    ): String {
        val v = reading.value?.takeIf { reading.status == "valid" && it.isFinite() } ?: return "—"
        val withUnit = showUnits && override?.hideUnit != true
        return when (metric) {
            HudMetric.FPS, HudMetric.FPS_LOW -> v.roundToInt().toString()
            HudMetric.FRAME_TIME, HudMetric.FRAME_AVERAGE -> String.format(java.util.Locale.US, if (withUnit) "%.1fms" else "%.1f", v)
            HudMetric.DISPLAY_HZ -> if (withUnit) "${v.roundToInt()}Hz" else v.roundToInt().toString()
            HudMetric.CPU_LOAD, HudMetric.GPU_LOAD, HudMetric.BATTERY_LEVEL -> if (withUnit) "${v.roundToInt()}%" else v.roundToInt().toString()
            HudMetric.CPU_CLOCK, HudMetric.GPU_CLOCK -> if (withUnit) "${v.roundToInt()}M" else v.roundToInt().toString()
            HudMetric.CPU_TEMP, HudMetric.GPU_TEMP, HudMetric.SOC_TEMP, HudMetric.BATTERY_TEMP -> if (withUnit) "${v.roundToInt()}°C" else v.roundToInt().toString()
            HudMetric.RAM_USED, HudMetric.RAM_TOTAL -> String.format(java.util.Locale.US, if (withUnit) "%.1fG" else "%.1f", v)
            HudMetric.BATTERY_CURRENT -> if (withUnit) "${v.roundToInt()}mA" else v.roundToInt().toString()
            HudMetric.BATTERY_POWER -> String.format(java.util.Locale.US, if (withUnit) "%.1fW" else "%.1f", v)
            HudMetric.BATTERY_VOLTAGE -> if (withUnit) "${v.roundToInt()}mV" else v.roundToInt().toString()
        }
    }

    fun resolveValueColorArgb(
        metric: HudMetric,
        reading: HudReading,
        targetHz: Float,
        scheme: HudOsdColorScheme,
        override: HudOsdMetricOverride? = null
    ): Long {
        if (override != null && override.colorHex.isNotBlank()) {
            return parseHexColorArgb(override.colorHex, COLOR_SLATE)
        }
        if (scheme == HudOsdColorScheme.MONO) return COLOR_WHITE
        if (scheme == HudOsdColorScheme.NEON) return specOf(metric).category.colorArgb
        val v = reading.value?.takeIf { reading.status == "valid" && it.isFinite() } ?: return COLOR_SLATE
        val hz = targetHz.coerceAtLeast(30f).toDouble()
        val customWarn = override?.warn
        val customCrit = override?.crit
        if (customWarn != null || customCrit != null) {
            val isMinBetter = metric in setOf(HudMetric.FRAME_TIME, HudMetric.FRAME_AVERAGE, HudMetric.CPU_LOAD, HudMetric.GPU_LOAD, HudMetric.CPU_TEMP, HudMetric.GPU_TEMP, HudMetric.SOC_TEMP, HudMetric.BATTERY_TEMP)
            return if (isMinBetter) {
                val w = customWarn ?: Double.MAX_VALUE
                val c = customCrit ?: Double.MAX_VALUE
                when {
                    v >= c -> COLOR_DANGER
                    v >= w -> COLOR_WARN
                    else -> COLOR_MINT
                }
            } else {
                val w = customWarn ?: Double.MIN_VALUE
                val c = customCrit ?: Double.MIN_VALUE
                when {
                    v <= c -> COLOR_DANGER
                    v <= w -> COLOR_WARN
                    else -> COLOR_MINT
                }
            }
        }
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
