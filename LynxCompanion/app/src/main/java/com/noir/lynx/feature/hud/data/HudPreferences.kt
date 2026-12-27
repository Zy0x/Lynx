package com.noir.lynx.feature.hud.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray
import org.json.JSONObject

data class HudAppSize(val width: Int, val height: Int)

internal val DEFAULT_TIMER_PRESETS = listOf(30, 60, 120, 180)
internal const val OSD_DEFAULT_X_LAND = 0.015f
internal const val OSD_DEFAULT_Y_LAND = 0.015f
internal const val OSD_DEFAULT_X_PORT = 0.03f
internal const val OSD_DEFAULT_Y_PORT = 0.02f
internal const val HANDLE_DEFAULT_Y_LAND = 0.28f
internal const val HANDLE_DEFAULT_Y_PORT = 0.40f

internal fun parseTimerPresetsCsv(raw: String?): List<Int> {
    if (raw.isNullOrBlank()) return DEFAULT_TIMER_PRESETS
    val parsed = raw.split(',').mapNotNull { it.trim().toIntOrNull()?.coerceIn(5, 1800) }
    return if (parsed.size == 4) parsed else DEFAULT_TIMER_PRESETS
}

internal fun formatTimerPresetLabel(seconds: Int): String {
    val s = seconds.coerceIn(5, 1800)
    return when {
        s < 60 -> "${s}s"
        s % 60 == 0 -> "${s / 60}m"
        else -> "${s / 60}m${s % 60}s"
    }
}

data class HudPreferences(
    val pinned: Boolean = false,
    val selected: Set<String> = setOf("fps", "frame_time"),
    val floatingEnabled: Boolean = true,
    val floatingEngine: String = "standalone",
    val floatingSizePreset: String = "standard",
    val floatingWidthPct: Int = 70,
    val floatingHeightPct: Int = 65,
    val dockPackages: List<String>? = null,
    val appSizes: Map<String, HudAppSize> = emptyMap(),
    val autoSkipEnabled: Boolean = false,
    val autoSkipSpeedMs: Long = 200L,
    val autoSkipChoiceBottom: Boolean = false,
    val autoSkipChoiceRank: Int = 1,
    val autoPickupEnabled: Boolean = false,
    val autoPickupCollectAll: Boolean = true,
    val autoPickupTouchYield: Boolean = true,
    val autoPickupPauseWithOverlay: Boolean = true,
    val autoSkipNarration: Boolean = true,
    val autoSkipHaptic: Boolean = true,
    val autoSkipManualTimeoutSec: Int = 60,
    val autoSkipCustomPackages: Set<String> = emptySet(),
    val glowEnabled: Boolean = true,
    val glowColorIndex: Int = 0,
    val floatingMaxWindows: Int = 4,
    val floatingShowToolbar: Boolean = false,
    val touchEsportsEnabled: Boolean = true,
    val touchSamplingBoost: Boolean = true,
    val netTurboEnabled: Boolean = false,
    val netCellularStandby: Boolean = true,
    val netTcpTuning: Boolean = true,
    val macroCombosRaw: String? = null,
    val magicComboName: String = "Kombo Cepat 1",
    val magicIntervalMs: Int = 1000,
    val magicPointsRaw: String? = null,
    val focusAutoSession: Boolean = false,
    val focusAutoLevel: Int = 2,
    val focusBlockHeadsUp: Boolean = true,
    val awakeAutoSession: Boolean = false,
    val brightnessLockAutoSession: Boolean = false,
    val timerPresetsSec: List<Int> = DEFAULT_TIMER_PRESETS,
    val osdLayout: String = "vertical",
    val osdColorScheme: String = "threshold",
    val osdGraphMode: String = "line",
    val osdClickThrough: Boolean = true,
    val osdTidyGrid: Boolean = true,
    val osdZeroChrome: Boolean = true,
    val osdShowFps: Boolean = true,
    val osdScale: Float = 0.90f,
    val osdBgOpacity: Float = 0.0f,
    val osdTextOpacity: Float = 0.94f,
    val osdOrderCsv: String = "",
    val osdColumns: Int = 2,
    val osdColumnAlign: String = "between",
    val osdLabelMode: String = "short",
    val osdColumnGapDp: Int = 9,
    val osdRowGapDp: Int = 2,
    val osdColumnDivider: Boolean = true,
    val osdRowDivider: Boolean = false,
    val osdColumnPlanCsv: String = "",
    val osdBypassCutout: Boolean = true,
    val osdBypassStatusBar: Boolean = true,
    val osdPosXLand: Float = 0.015f,
    val osdPosYLand: Float = 0.015f,
    val osdPosXPort: Float = 0.03f,
    val osdPosYPort: Float = 0.02f,
    val dockRight: Boolean = false,
    val handleYLandscapeFraction: Float = 0.28f,
    val handleYPortraitFraction: Float = 0.40f
)

class HudPreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    init { HudPreferenceSync.connect(context, prefs) }

    fun read(): HudPreferences {
        val pinned = prefs.getBoolean("pin_mini_fps", false)
        val selected = prefs.getStringSet("mini_metrics_v1", setOf("fps", "frame_time"))?.toSet() ?: emptySet()
        val floating = prefs.getBoolean("hud_floating_enabled", true)
        val engine = prefs.getString("hud_floating_engine", "standalone") ?: "standalone"
        val preset = prefs.getString("hud_floating_preset", "standard") ?: "standard"
        val wPct = prefs.getInt("hud_floating_w_pct", 70)
        val hPct = prefs.getInt("hud_floating_h_pct", 65)
        val dock = prefs.getString("hud_dock_packages_v1", null)?.let { text -> runCatching {
            val json = JSONArray(text)
            (0 until json.length()).map { json.getString(it) }.distinct()
        }.getOrNull() }
        val sizes = runCatching {
            val json = JSONObject(prefs.getString("hud_app_sizes_v1", "{}") ?: "{}")
            json.keys().asSequence().associateWith { key -> json.getJSONObject(key).let {
                HudAppSize(it.getInt("width").coerceIn(35, 95), it.getInt("height").coerceIn(35, 90))
            } }
        }.getOrDefault(emptyMap())
        val autoSkip = prefs.getBoolean("hud_autoskip_enabled", false)
        val autoSkipSpeed = prefs.getLong("hud_autoskip_speed_ms", 200L).coerceIn(45L, 600L)
        val autoSkipBottom = prefs.getBoolean("hud_autoskip_choice_bottom", false)
        val autoSkipChoiceRank = if (prefs.contains("hud_autoskip_choice_rank")) {
            prefs.getInt("hud_autoskip_choice_rank", 1).coerceIn(0, 5)
        } else if (autoSkipBottom) {
            0
        } else {
            1
        }
        val autoPickupEnabled = prefs.getBoolean("hud_autoskip_auto_pickup", false)
        val autoPickupCollectAll = prefs.getBoolean("hud_autoskip_pickup_collect_all", true)
        val autoPickupTouchYield = prefs.getBoolean("hud_autoskip_pickup_touch_yield", true)
        val autoPickupPauseWithOverlay = prefs.getBoolean("hud_autoskip_pickup_pause_with_overlay", true)
        val autoSkipNarration = prefs.getBoolean("hud_autoskip_narration", true)
        val autoSkipHaptic = prefs.getBoolean("hud_autoskip_haptic", true)
        val autoSkipManualTimeout = prefs.getInt("hud_autoskip_manual_timeout_sec", 60).coerceIn(15, 300)
        val autoSkipCustomPackages = prefs.getStringSet("hud_autoskip_custom_packages", emptySet())
            ?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        val glowEnabled = prefs.getBoolean("hud_glow_enabled", true)
        val glowColorIndex = prefs.getInt("hud_glow_color", 0).coerceIn(0, 2)
        val floatingMaxWindows = prefs.getInt("hud_floating_max_windows", 4).coerceIn(1, 4)
        val floatingShowToolbar = prefs.getBoolean("hud_floating_toolbar", false)
        val touchEsports = prefs.getBoolean("hud_touch_esports", true)
        val touchSampling = prefs.getBoolean("hud_touch_sampling", true)
        val netTurbo = prefs.getBoolean("hud_net_turbo", false)
        val netCellular = prefs.getBoolean("hud_net_cellular_standby", true)
        val netTcp = prefs.getBoolean("hud_net_tcp_tuning", true)
        val macroCombos = prefs.getString("hud_macro_combos_v2", null)
        val magicName = prefs.getString("hud_magic_name", "Kombo Cepat 1") ?: "Kombo Cepat 1"
        val magicInterval = prefs.getInt("hud_magic_interval", 1000).coerceIn(100, 5000)
        val magicPoints = prefs.getString("hud_magic_points", null)
        val focusAutoSession = prefs.getBoolean("hud_focus_auto_session", false)
        val focusAutoLevel = prefs.getInt("hud_focus_auto_level", 2).coerceIn(1, 3)
        val focusBlockHeadsUp = prefs.getBoolean("hud_focus_block_headsup", true)
        val awakeAutoSession = prefs.getBoolean("hud_awake_auto_session", false)
        val brightnessAutoSession = prefs.getBoolean("hud_brightness_lock_auto_session", false)
        val timerPresets = parseTimerPresetsCsv(prefs.getString("hud_timer_presets_csv", null))
        val osdLayout = prefs.getString("hud_osd_layout", "vertical") ?: "vertical"
        val osdColorScheme = prefs.getString("hud_osd_color_scheme", "threshold") ?: "threshold"
        val osdGraphMode = prefs.getString("hud_osd_graph_mode", "line") ?: "line"
        val osdClickThrough = prefs.getBoolean("hud_osd_click_through", true)
        val osdTidyGrid = prefs.getBoolean("hud_osd_tidy_grid", true)
        val osdZeroChrome = prefs.getBoolean("hud_osd_zero_chrome", true)
        val osdShowFps = prefs.getBoolean("hud_osd_show_fps", true)
        val osdScale = prefs.getFloat("hud_osd_scale", 0.90f).coerceIn(0.55f, 1.40f)
        val osdBgOpacity = prefs.getFloat("hud_osd_bg_opacity", 0.0f).coerceIn(0.0f, 0.90f)
        val osdTextOpacity = prefs.getFloat("hud_osd_text_opacity", 0.94f).coerceIn(0.35f, 1.0f)
        val osdOrderCsv = prefs.getString("hud_osd_order_csv", "") ?: ""
        val osdColumns = prefs.getInt("hud_osd_columns", 2).coerceIn(1, 4)
        val osdColumnAlign = prefs.getString("hud_osd_column_align", "between") ?: "between"
        val osdLabelMode = prefs.getString("hud_osd_label_mode", "short") ?: "short"
        val osdColumnGapDp = prefs.getInt("hud_osd_column_gap_dp", 9).coerceIn(4, 20)
        val osdRowGapDp = prefs.getInt("hud_osd_row_gap_dp", 2).coerceIn(0, 8)
        val osdColumnDivider = prefs.getBoolean("hud_osd_column_divider", true)
        val osdRowDivider = prefs.getBoolean("hud_osd_row_divider", false)
        val osdColumnPlanCsv = prefs.getString("hud_osd_column_plan_csv", "") ?: ""
        val osdBypassCutout = prefs.getBoolean("hud_bypass_cutout", true)
        val osdBypassStatusBar = prefs.getBoolean("hud_bypass_status_bar", true)
        val osdPosXLand = prefs.getFloat("hud_osd_x_land", OSD_DEFAULT_X_LAND).coerceIn(0f, 1f)
        val osdPosYLand = prefs.getFloat("hud_osd_y_land", OSD_DEFAULT_Y_LAND).coerceIn(0f, 1f)
        val osdPosXPort = prefs.getFloat("hud_osd_x_port", OSD_DEFAULT_X_PORT).coerceIn(0f, 1f)
        val osdPosYPort = prefs.getFloat("hud_osd_y_port", OSD_DEFAULT_Y_PORT).coerceIn(0f, 1f)
        val dockRight = prefs.getBoolean("hud_dock_right", false)
        val handleYLand = prefs.getFloat("hud_y_landscape_fraction", HANDLE_DEFAULT_Y_LAND).coerceIn(0.05f, 0.95f)
        val handleYPort = prefs.getFloat("hud_y_portrait_fraction", HANDLE_DEFAULT_Y_PORT).coerceIn(0.05f, 0.95f)
        return HudPreferences(
            pinned, selected, floating, engine, preset, wPct, hPct, dock, sizes,
            autoSkip, autoSkipSpeed, autoSkipBottom, autoSkipChoiceRank, autoPickupEnabled, autoPickupCollectAll,
            autoPickupTouchYield, autoPickupPauseWithOverlay,
            autoSkipNarration, autoSkipHaptic, autoSkipManualTimeout, autoSkipCustomPackages,
            glowEnabled, glowColorIndex, floatingMaxWindows, floatingShowToolbar,
            touchEsports, touchSampling, netTurbo, netCellular, netTcp,
            macroCombos, magicName, magicInterval, magicPoints,
            focusAutoSession, focusAutoLevel, focusBlockHeadsUp,
            awakeAutoSession, brightnessAutoSession, timerPresets,
            osdLayout, osdColorScheme, osdGraphMode, osdClickThrough, osdTidyGrid,
            osdZeroChrome, osdShowFps, osdScale, osdBgOpacity, osdTextOpacity, osdOrderCsv,
            osdColumns, osdColumnAlign, osdLabelMode, osdColumnGapDp, osdRowGapDp,
            osdColumnDivider, osdRowDivider, osdColumnPlanCsv, osdBypassCutout, osdBypassStatusBar,
            osdPosXLand, osdPosYLand, osdPosXPort, osdPosYPort, dockRight, handleYLand, handleYPort
        )
    }

    val changes = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun pin(value: Boolean) { prefs.edit().putBoolean("pin_mini_fps", value).apply() }

    fun select(key: String, enabled: Boolean) {
        val next = read().selected.toMutableSet().apply { if (enabled) add(key) else remove(key) }
        prefs.edit().putStringSet("mini_metrics_v1", next).apply()
    }

    fun selectBatch(keys: Set<String>) {
        prefs.edit().putStringSet("mini_metrics_v1", keys).apply()
    }

    fun reset() { prefs.edit().putStringSet("mini_metrics_v1", setOf("fps", "frame_time")).apply() }

    fun setFloatingEnabled(value: Boolean) {
        prefs.edit().putBoolean("hud_floating_enabled", value).apply()
    }

    fun setFloatingEngine(engine: String) {
        prefs.edit().putString("hud_floating_engine", engine).apply()
    }

    fun setFloatingSizePreset(preset: String) {
        val (w, h) = when (preset) {
            "compact" -> 55 to 50
            "large" -> 85 to 80
            else -> 70 to 65
        }
        prefs.edit()
            .putString("hud_floating_preset", preset)
            .putInt("hud_floating_w_pct", w)
            .putInt("hud_floating_h_pct", h)
            .apply()
    }

    fun setFloatingCustomSize(widthPct: Int, heightPct: Int) {
        prefs.edit()
            .putString("hud_floating_preset", "custom")
            .putInt("hud_floating_w_pct", widthPct.coerceIn(35, 95))
            .putInt("hud_floating_h_pct", heightPct.coerceIn(35, 90))
            .apply()
    }

    fun setDockPackages(packages: List<String>) {
        prefs.edit().putString("hud_dock_packages_v1", JSONArray(packages.distinct()).toString()).apply()
    }

    fun resetDockPackages() {
        prefs.edit().remove("hud_dock_packages_v1").apply()
    }

    fun setFloatingMaxWindows(maxWindows: Int) {
        prefs.edit().putInt("hud_floating_max_windows", maxWindows.coerceIn(1, 4)).apply()
    }

    fun setFloatingShowToolbar(showToolbar: Boolean) {
        prefs.edit().putBoolean("hud_floating_toolbar", showToolbar).apply()
    }

    fun setAppSize(packageName: String, size: HudAppSize?) {
        val json = JSONObject()
        val sizes = read().appSizes.toMutableMap().apply {
            if (size == null) remove(packageName)
            else put(packageName, HudAppSize(size.width.coerceIn(35, 95), size.height.coerceIn(35, 90)))
        }
        sizes.forEach { (key, value) -> json.put(key, JSONObject().put("width", value.width).put("height", value.height)) }
        prefs.edit().putString("hud_app_sizes_v1", json.toString()).apply()
    }

    fun setAutoSkipEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_enabled", enabled).apply()
    }

    fun setAutoSkipSpeed(speedMs: Long) {
        prefs.edit().putLong("hud_autoskip_speed_ms", speedMs.coerceIn(45L, 600L)).apply()
    }

    fun setAutoSkipChoiceBottom(bottom: Boolean) {
        prefs.edit()
            .putBoolean("hud_autoskip_choice_bottom", bottom)
            .putInt("hud_autoskip_choice_rank", if (bottom) 0 else 1)
            .apply()
    }

    fun setAutoSkipChoiceRank(rank: Int) {
        val clamped = rank.coerceIn(0, 5)
        prefs.edit()
            .putInt("hud_autoskip_choice_rank", clamped)
            .putBoolean("hud_autoskip_choice_bottom", clamped == 0)
            .apply()
    }

    fun setAutoPickupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_auto_pickup", enabled).apply()
    }

    fun setAutoPickupCollectAll(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_pickup_collect_all", enabled).apply()
    }

    fun setAutoPickupTouchYield(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_pickup_touch_yield", enabled).apply()
    }

    fun setAutoPickupPauseWithOverlay(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_pickup_pause_with_overlay", enabled).apply()
    }

    fun setAutoSkipNarration(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_narration", enabled).apply()
    }

    fun setAutoSkipHaptic(enabled: Boolean) {
        prefs.edit().putBoolean("hud_autoskip_haptic", enabled).apply()
    }

    fun setAutoSkipManualTimeoutSec(seconds: Int) {
        prefs.edit().putInt("hud_autoskip_manual_timeout_sec", seconds.coerceIn(15, 300)).apply()
    }

    fun setAutoSkipCustomPackages(packages: Set<String>) {
        prefs.edit().putStringSet("hud_autoskip_custom_packages", packages.filter { it.isNotBlank() }.toSet()).apply()
    }

    fun hasCustomAutoSkipPillPosition(): Boolean {
        return prefs.contains("autoskip_x_landscape_fraction") ||
            prefs.contains("autoskip_y_landscape_fraction") ||
            prefs.contains("autoskip_x_portrait_fraction") ||
            prefs.contains("autoskip_y_portrait_fraction")
    }

    fun resetAutoSkipPillPosition() {
        prefs.edit()
            .remove("autoskip_x_landscape_fraction")
            .remove("autoskip_y_landscape_fraction")
            .remove("autoskip_x_portrait_fraction")
            .remove("autoskip_y_portrait_fraction")
            .apply()
    }

    fun setGlowEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_glow_enabled", enabled).apply()
    }

    fun setGlowColorIndex(index: Int) {
        prefs.edit().putInt("hud_glow_color", index.coerceIn(0, 2)).apply()
    }

    fun setTouchEsportsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_touch_esports", enabled).apply()
    }

    fun setTouchSamplingBoost(enabled: Boolean) {
        prefs.edit().putBoolean("hud_touch_sampling", enabled).apply()
    }

    fun setNetTurboEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_net_turbo", enabled).apply()
    }

    fun setNetCellularStandby(enabled: Boolean) {
        prefs.edit().putBoolean("hud_net_cellular_standby", enabled).apply()
    }

    fun setNetTcpTuning(enabled: Boolean) {
        prefs.edit().putBoolean("hud_net_tcp_tuning", enabled).apply()
    }

    fun setMacroCombosRaw(raw: String) {
        prefs.edit().putString("hud_macro_combos_v2", raw).apply()
    }

    fun setMagicComboName(name: String) {
        prefs.edit().putString("hud_magic_name", name.trim().take(30).ifBlank { "Kombo Cepat 1" }).apply()
    }

    fun setMagicIntervalMs(intervalMs: Int) {
        prefs.edit().putInt("hud_magic_interval", intervalMs.coerceIn(100, 5000)).apply()
    }

    fun setMagicPointsRaw(raw: String) {
        prefs.edit().putString("hud_magic_points", raw).apply()
    }

    fun setFocusAutoSession(enabled: Boolean) {
        prefs.edit().putBoolean("hud_focus_auto_session", enabled).apply()
    }

    fun setFocusAutoLevel(level: Int) {
        prefs.edit().putInt("hud_focus_auto_level", level.coerceIn(1, 3)).apply()
    }

    fun setFocusBlockHeadsUp(block: Boolean) {
        prefs.edit().putBoolean("hud_focus_block_headsup", block).apply()
    }

    fun setAwakeAutoSession(enabled: Boolean) {
        prefs.edit().putBoolean("hud_awake_auto_session", enabled).apply()
    }

    fun setBrightnessLockAutoSession(enabled: Boolean) {
        prefs.edit().putBoolean("hud_brightness_lock_auto_session", enabled).apply()
    }

    fun setTimerPresetsSec(presets: List<Int>) {
        val clean = if (presets.size == 4) presets.map { it.coerceIn(5, 1800) } else DEFAULT_TIMER_PRESETS
        prefs.edit().putString("hud_timer_presets_csv", clean.joinToString(",")).apply()
    }

    fun setOsdLayout(layout: String) {
        prefs.edit().putString("hud_osd_layout", layout).apply()
    }

    fun setOsdColorScheme(scheme: String) {
        prefs.edit().putString("hud_osd_color_scheme", scheme).apply()
    }

    fun setOsdGraphMode(mode: String) {
        prefs.edit().putString("hud_osd_graph_mode", mode).apply()
    }

    fun setOsdClickThrough(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_click_through", enabled).apply()
    }

    fun setOsdTidyGrid(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_tidy_grid", enabled).apply()
    }

    fun setOsdZeroChrome(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_zero_chrome", enabled).apply()
    }

    fun setOsdShowFps(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_show_fps", enabled).apply()
    }

    fun setOsdScale(scale: Float) {
        prefs.edit().putFloat("hud_osd_scale", scale.coerceIn(0.55f, 1.40f)).apply()
    }

    fun setOsdBgOpacity(opacity: Float) {
        prefs.edit().putFloat("hud_osd_bg_opacity", opacity.coerceIn(0.0f, 0.90f)).apply()
    }

    fun setOsdTextOpacity(opacity: Float) {
        prefs.edit().putFloat("hud_osd_text_opacity", opacity.coerceIn(0.35f, 1.0f)).apply()
    }

    fun setOsdOrderCsv(csv: String) {
        prefs.edit().putString("hud_osd_order_csv", csv).apply()
    }

    fun setOsdColumns(columns: Int) {
        prefs.edit().putInt("hud_osd_columns", columns.coerceIn(1, 4)).apply()
    }

    fun setOsdColumnAlign(align: String) {
        prefs.edit().putString("hud_osd_column_align", align).apply()
    }

    fun setOsdLabelMode(mode: String) {
        prefs.edit().putString("hud_osd_label_mode", mode).apply()
    }

    fun setOsdColumnGapDp(gapDp: Int) {
        prefs.edit().putInt("hud_osd_column_gap_dp", gapDp.coerceIn(4, 20)).apply()
    }

    fun setOsdRowGapDp(gapDp: Int) {
        prefs.edit().putInt("hud_osd_row_gap_dp", gapDp.coerceIn(0, 8)).apply()
    }

    fun setOsdColumnDivider(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_column_divider", enabled).apply()
    }

    fun setOsdRowDivider(enabled: Boolean) {
        prefs.edit().putBoolean("hud_osd_row_divider", enabled).apply()
    }

    fun setOsdColumnPlanCsv(planCsv: String) {
        prefs.edit().putString("hud_osd_column_plan_csv", planCsv).apply()
    }

    fun resetOsdColumnPlan() {
        prefs.edit().remove("hud_osd_column_plan_csv").apply()
    }

    fun setBypassCutout(enabled: Boolean) {
        prefs.edit().putBoolean("hud_bypass_cutout", enabled).apply()
    }

    fun setBypassStatusBar(enabled: Boolean) {
        prefs.edit().putBoolean("hud_bypass_status_bar", enabled).apply()
    }

    fun setOsdPositionFraction(landscape: Boolean, xFrac: Float, yFrac: Float) {
        val xKey = if (landscape) "hud_osd_x_land" else "hud_osd_x_port"
        val yKey = if (landscape) "hud_osd_y_land" else "hud_osd_y_port"
        prefs.edit()
            .putFloat(xKey, xFrac.coerceIn(0f, 1f))
            .putFloat(yKey, yFrac.coerceIn(0f, 1f))
            .apply()
    }

    fun setDockRight(right: Boolean) {
        prefs.edit().putBoolean("hud_dock_right", right).apply()
    }

    fun setHandleYFraction(landscape: Boolean, fraction: Float) {
        val key = if (landscape) "hud_y_landscape_fraction" else "hud_y_portrait_fraction"
        prefs.edit().putFloat(key, fraction.coerceIn(0.05f, 0.95f)).apply()
    }

    fun resetSidebarEdge() {
        prefs.edit()
            .putBoolean("hud_dock_right", false)
            .putFloat("hud_y_landscape_fraction", 0.28f)
            .putFloat("hud_y_portrait_fraction", 0.40f)
            .putBoolean("hud_bypass_cutout", true)
            .putBoolean("hud_bypass_status_bar", true)
            .apply()
    }

    fun resetOsdStyle() {
        prefs.edit()
            .putString("hud_osd_layout", "vertical")
            .putString("hud_osd_color_scheme", "threshold")
            .putString("hud_osd_graph_mode", "line")
            .putBoolean("hud_osd_zero_chrome", true)
            .putFloat("hud_osd_scale", 0.90f)
            .putFloat("hud_osd_bg_opacity", 0.0f)
            .putFloat("hud_osd_text_opacity", 0.94f)
            .apply()
    }

    fun resetOsdColumnFormat() {
        prefs.edit()
            .putString("hud_osd_column_align", "between")
            .putString("hud_osd_label_mode", "short")
            .putBoolean("hud_osd_tidy_grid", true)
            .putBoolean("hud_osd_column_divider", true)
            .putBoolean("hud_osd_row_divider", false)
            .putInt("hud_osd_column_gap_dp", 9)
            .putInt("hud_osd_row_gap_dp", 2)
            .apply()
    }

    fun resetOsdPositionFlags() {
        prefs.edit()
            .putBoolean("hud_osd_click_through", true)
            .putBoolean("hud_bypass_cutout", true)
            .putBoolean("hud_bypass_status_bar", true)
            .apply()
    }

    fun resetFloatingSettings() {
        prefs.edit()
            .putString("hud_floating_engine", "standalone")
            .putInt("hud_floating_max_windows", 4)
            .putString("hud_floating_preset", "standard")
            .putInt("hud_floating_w_pct", 70)
            .putInt("hud_floating_h_pct", 65)
            .putBoolean("hud_floating_toolbar", false)
            .apply()
    }

    fun restoreOsdSnapshot(snapshot: HudPreferences) {
        prefs.edit()
            .putString("hud_osd_layout", snapshot.osdLayout)
            .putString("hud_osd_color_scheme", snapshot.osdColorScheme)
            .putString("hud_osd_graph_mode", snapshot.osdGraphMode)
            .putBoolean("hud_osd_click_through", snapshot.osdClickThrough)
            .putBoolean("hud_osd_tidy_grid", snapshot.osdTidyGrid)
            .putBoolean("hud_osd_zero_chrome", snapshot.osdZeroChrome)
            .putBoolean("hud_osd_show_fps", snapshot.osdShowFps)
            .putFloat("hud_osd_scale", snapshot.osdScale.coerceIn(0.55f, 1.40f))
            .putFloat("hud_osd_bg_opacity", snapshot.osdBgOpacity.coerceIn(0f, 0.90f))
            .putFloat("hud_osd_text_opacity", snapshot.osdTextOpacity.coerceIn(0.35f, 1f))
            .putInt("hud_osd_columns", snapshot.osdColumns.coerceIn(1, 4))
            .putString("hud_osd_column_align", snapshot.osdColumnAlign)
            .putString("hud_osd_label_mode", snapshot.osdLabelMode)
            .putInt("hud_osd_column_gap_dp", snapshot.osdColumnGapDp.coerceIn(4, 20))
            .putInt("hud_osd_row_gap_dp", snapshot.osdRowGapDp.coerceIn(0, 8))
            .putBoolean("hud_osd_column_divider", snapshot.osdColumnDivider)
            .putBoolean("hud_osd_row_divider", snapshot.osdRowDivider)
            .putString("hud_osd_column_plan_csv", snapshot.osdColumnPlanCsv)
            .putBoolean("hud_bypass_cutout", snapshot.osdBypassCutout)
            .putBoolean("hud_bypass_status_bar", snapshot.osdBypassStatusBar)
            .putFloat("hud_osd_x_land", snapshot.osdPosXLand.coerceIn(0f, 1f))
            .putFloat("hud_osd_y_land", snapshot.osdPosYLand.coerceIn(0f, 1f))
            .putFloat("hud_osd_x_port", snapshot.osdPosXPort.coerceIn(0f, 1f))
            .putFloat("hud_osd_y_port", snapshot.osdPosYPort.coerceIn(0f, 1f))
            .putBoolean("hud_dock_right", snapshot.dockRight)
            .putFloat("hud_y_landscape_fraction", snapshot.handleYLandscapeFraction.coerceIn(0.05f, 0.95f))
            .putFloat("hud_y_portrait_fraction", snapshot.handleYPortraitFraction.coerceIn(0.05f, 0.95f))
            .putStringSet("mini_metrics_v1", snapshot.selected)
            .apply()
    }

    fun resetOsdPosition() {
        prefs.edit()
            .remove("hud_osd_x_land")
            .remove("hud_osd_y_land")
            .remove("hud_osd_x_port")
            .remove("hud_osd_y_port")
            .apply()
    }

    fun applyOsdPreset(
        layout: String,
        colorScheme: String,
        graphMode: String,
        clickThrough: Boolean,
        tidyGrid: Boolean,
        zeroChrome: Boolean,
        showFps: Boolean,
        scale: Float,
        bgOpacity: Float,
        textOpacity: Float,
        selectedKeys: Set<String>,
        columns: Int = 2,
        columnAlign: String = "between",
        labelMode: String = "short",
        columnDivider: Boolean = true,
        rowDivider: Boolean = false,
        columnGapDp: Int = 9,
        rowGapDp: Int = 2
    ) {
        prefs.edit()
            .putString("hud_osd_layout", layout)
            .putString("hud_osd_color_scheme", colorScheme)
            .putString("hud_osd_graph_mode", graphMode)
            .putBoolean("hud_osd_click_through", clickThrough)
            .putBoolean("hud_osd_tidy_grid", tidyGrid)
            .putBoolean("hud_osd_zero_chrome", zeroChrome)
            .putBoolean("hud_osd_show_fps", showFps)
            .putFloat("hud_osd_scale", scale.coerceIn(0.55f, 1.40f))
            .putFloat("hud_osd_bg_opacity", bgOpacity.coerceIn(0.0f, 0.90f))
            .putFloat("hud_osd_text_opacity", textOpacity.coerceIn(0.35f, 1.0f))
            .putInt("hud_osd_columns", columns.coerceIn(1, 4))
            .putString("hud_osd_column_align", columnAlign)
            .putString("hud_osd_label_mode", labelMode)
            .putBoolean("hud_osd_column_divider", columnDivider)
            .putBoolean("hud_osd_row_divider", rowDivider)
            .putInt("hud_osd_column_gap_dp", columnGapDp.coerceIn(4, 20))
            .putInt("hud_osd_row_gap_dp", rowGapDp.coerceIn(0, 8))
            .remove("hud_osd_column_plan_csv")
            .putStringSet("mini_metrics_v1", selectedKeys)
            .apply()
    }
}
