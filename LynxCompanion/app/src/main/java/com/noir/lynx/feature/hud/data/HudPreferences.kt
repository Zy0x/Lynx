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
    val touchEsportsEnabled: Boolean = false,
    val touchSamplingBoost: Boolean = false,
    val netTurboEnabled: Boolean = false,
    val netCellularStandby: Boolean = false,
    val netTcpTuning: Boolean = false,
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
    val handleYPortraitFraction: Float = 0.40f,
    // Studio v2 expanded controls (defaults match v3.4.236 1:1)
    val osdShowUnits: Boolean = true,
    val osdHeaderText: String = "LYNX RTSS",
    val osdFontWeight: Int = 700,
    val osdHaloStrength: Int = 85,
    val osdBgTintHex: String = "#0F1217",
    val osdCornerRadiusDp: Int = 8,
    val osdPadHDp: Int = 7,
    val osdBorderWidthDp: Float = 0f,
    val osdColMinWidthDp: Int = 68,
    val osdMetricOverridesJson: String = "",
    val osdGraphPos: String = "bottom",
    val osdGraphHeightDp: Int = 18,
    val osdGraphSamples: Int = 60,
    val osdGraphScale: String = "auto",
    val osdGraphTargetFps: Int = 0,
    val osdGraphMeta: Boolean = false,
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
    val handleFreeXLand: Float = 0.02f,
    val handleFreeXPort: Float = 0.02f,
    val handleLocked: Boolean = false,
    val handleHideOnIme: Boolean = true,
    val handleDockSide: String = "global",
    val drawerBgOpacityPct: Int = 94,
    val drawerHiddenTilesCsv: String = "",
    val osdAutoContrastMode: String = "off",
    val telemetryPollMs: Long = 750L,
    val autoHideLauncher: Boolean = false,
    val autoDimIdle: Boolean = false,
    val pauseOnClosed: Boolean = true,
    val osdLiveTestActive: Boolean = false,
    val osdSuppressLive: Boolean = false,
    val autoSkipProfilesJson: String = "{}",
    val autoSkipBetaProfilesJson: String = "{}",
    val comboGameProfilesJson: String? = null,
    val autoSkipVisionPacksRev: Int = 0,
    val touchTapBoostLevel: Int = 2,
    val touchSwipeGain: Int = -1,
    val touchMicroAccuracy: Int = 0,
    val touchEdgeGuardPx: Int = -1,
    val touchAutoMaxHz: Boolean = false,
    val glowStyle: String = "sidebar",
    val glowPattern: String = "pulse",
    val glowCustomHex: String = "",
    val glowThickness: Int = 1,
    val glowIntensity: Int = 1,
    val glowDuration: Int = 1,
    val glowGameOnly: Boolean = true,
    val glowCooldownSec: Int = 3,
    val glowFilterMode: String = "all",
    val glowAllowedPackages: Set<String> = emptySet()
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
        val autoSkipSpeed = prefs.getLong("hud_autoskip_speed_ms", 200L).coerceIn(45L, 1000L)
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
        val glowColorIndex = prefs.getInt("hud_glow_color", 0).coerceIn(0, 5)
        val glowStyle = prefs.getString("hud_glow_style", "sidebar")
            ?.takeIf { it in setOf("sidebar", "dual", "full", "notch") } ?: "sidebar"
        val glowPattern = prefs.getString("hud_glow_pattern", "pulse")
            ?.takeIf { it in setOf("pulse", "double", "sweep") } ?: "pulse"
        val glowCustomHex = prefs.getString("hud_glow_custom_hex", "")?.trim().orEmpty()
        val glowThickness = prefs.getInt("hud_glow_thickness", 1).coerceIn(0, 2)
        val glowIntensity = prefs.getInt("hud_glow_intensity", 1).coerceIn(0, 2)
        val glowDuration = prefs.getInt("hud_glow_duration", 1).coerceIn(0, 2)
        val glowGameOnly = prefs.getBoolean("hud_glow_game_only", true)
        val glowCooldownSec = prefs.getInt("hud_glow_cooldown_sec", 3)
            .let { if (it in setOf(0, 2, 3, 5)) it else 3 }
        val glowFilterMode = prefs.getString("hud_glow_filter_mode", "all")
            ?.takeIf { it in setOf("all", "selected") } ?: "all"
        val glowAllowedPackages = prefs.getStringSet("hud_glow_allowed_packages", emptySet())
            ?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        val floatingMaxWindows = prefs.getInt("hud_floating_max_windows", 4).coerceIn(1, 4)
        val floatingShowToolbar = prefs.getBoolean("hud_floating_toolbar", false)
        val touchEsports = prefs.getBoolean("hud_touch_esports", false)
        val touchSampling = prefs.getBoolean("hud_touch_sampling", false)
        val netTurbo = prefs.getBoolean("hud_net_turbo", false)
        val netCellular = prefs.getBoolean("hud_net_cellular_standby", false)
        val netTcp = prefs.getBoolean("hud_net_tcp_tuning", false)
        val macroCombos = prefs.getString("hud_macro_combos_v2", null)
        val comboGameProfiles = prefs.getString("hud_combo_games_json", null)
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
        val osdShowUnits = prefs.getBoolean("hud_osd_show_units", true)
        val osdHeaderText = prefs.getString("hud_osd_header_text", "LYNX RTSS") ?: "LYNX RTSS"
        val osdFontWeight = prefs.getInt("hud_osd_font_weight", 700).let { if (it in setOf(400, 600, 700)) it else 700 }
        val osdHaloStrength = prefs.getInt("hud_osd_halo_strength", 85).coerceIn(0, 100)
        val osdBgTintHex = prefs.getString("hud_osd_bg_tint", "#0F1217") ?: "#0F1217"
        val osdCornerRadiusDp = prefs.getInt("hud_osd_corner_radius_dp", 8).coerceIn(0, 22)
        val osdPadHDp = prefs.getInt("hud_osd_pad_h_dp", 7).coerceIn(2, 14)
        val osdBorderWidthDp = prefs.getFloat("hud_osd_border_w_dp", 0f).coerceIn(0f, 2f)
        val osdColMinWidthDp = prefs.getInt("hud_osd_col_min_w_dp", 68).coerceIn(44, 116)
        val osdMetricOverridesJson = prefs.getString("hud_osd_metric_overrides_json", "") ?: ""
        val osdGraphPos = prefs.getString("hud_osd_graph_pos", "bottom") ?: "bottom"
        val osdGraphHeightDp = prefs.getInt("hud_osd_graph_height_dp", 18).coerceIn(10, 36)
        val osdGraphSamples = prefs.getInt("hud_osd_graph_samples", 60).let { if (it in setOf(30, 60, 120)) it else 60 }
        val osdGraphScale = prefs.getString("hud_osd_graph_scale", "auto") ?: "auto"
        val osdGraphTargetFps = prefs.getInt("hud_osd_graph_target_fps", 0).let { if (it in setOf(0, 60, 90, 120)) it else 0 }
        val osdGraphMeta = prefs.getBoolean("hud_osd_graph_meta", false)
        val handleWidthDp = prefs.getInt("hud_handle_width_dp", 5).coerceIn(3, 10)
        val handleLengthDp = prefs.getInt("hud_handle_len_dp", 56).coerceIn(36, 120)
        val handleOpacityPct = prefs.getInt("hud_handle_opacity_pct", 85).coerceIn(20, 100)
        val handleColorHex = prefs.getString("hud_handle_color", "#FFFFFF") ?: "#FFFFFF"
        val handleFadeSec = prefs.getInt("hud_handle_fade_sec", 0).let { if (it in setOf(0, 3, 5, 10)) it else 0 }
        val handleDoubleTapAction = prefs.getString("hud_handle_double_tap", "none") ?: "none"
        val handleSingleTapAction = prefs.getString("hud_handle_single_tap", "sidebar") ?: "sidebar"
        val handleLongPressAction = prefs.getString("hud_handle_long_press", "drag") ?: "drag"
        val handleSwipeInAction = prefs.getString("hud_handle_swipe_in", "sidebar") ?: "sidebar"
        val handleFreeFloat = prefs.getBoolean("hud_handle_free_float", false)
        val handleFreeXLand = prefs.getFloat("hud_handle_x_land", 0.02f).coerceIn(0f, 1f)
        val handleFreeXPort = prefs.getFloat("hud_handle_x_port", 0.02f).coerceIn(0f, 1f)
        val handleLocked = prefs.getBoolean("hud_handle_locked", false)
        val handleHideOnIme = prefs.getBoolean("hud_handle_hide_ime", true)
        val handleDockSide = prefs.getString("hud_handle_dock_side", "global") ?: "global"
        val drawerBgOpacityPct = prefs.getInt("hud_drawer_bg_opacity_pct", 94).coerceIn(65, 100)
        val drawerHiddenTilesCsv = prefs.getString("hud_drawer_hidden_tiles_csv", "") ?: ""
        val osdAutoContrastMode = prefs.getString("hud_osd_auto_contrast_mode", "off") ?: "off"
        val telemetryPollMs = prefs.getLong("hud_osd_poll_ms", 750L).let { if (it in setOf(250L, 500L, 750L, 1000L, 2000L)) it else 750L }
        val autoHideLauncher = prefs.getBoolean("hud_osd_auto_hide_launcher", false)
        val autoDimIdle = prefs.getBoolean("hud_osd_auto_dim_idle", false)
        val pauseOnClosed = prefs.getBoolean("hud_osd_pause_on_closed", true)
        val osdLiveTestActive = prefs.getBoolean("hud_osd_live_test_active", false)
        val osdSuppressLive = prefs.getBoolean("hud_osd_suppress_live", false)
        val autoSkipProfilesJson = prefs.getString("hud_autoskip_profiles_v1", "{}") ?: "{}"
        val autoSkipBetaProfilesJson = prefs.getString("hud_autoskip_beta_profiles_v1", "{}") ?: "{}"
        val autoSkipVisionPacksRev = prefs.getInt("hud_autoskip_vision_packs_rev", 0)
        val touchTapBoostLevel = prefs.getInt("hud_touch_tap_boost", 2).coerceIn(0, 2)
        val touchSwipeGain = prefs.getInt("hud_touch_swipe_gain", -1).let { if (it < 0) -1 else it.coerceIn(0, 12) }
        val touchMicroAccuracy = prefs.getInt("hud_touch_micro_acc", 0).let { if (it < 0) -1 else it.coerceIn(0, 3) }
        val touchEdgeGuardPx = prefs.getInt("hud_touch_edge_guard", -1).let { if (it < 0) -1 else it.coerceIn(0, 240) }
        val touchAutoMaxHz = prefs.getBoolean("hud_touch_auto_max_hz", false)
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
            osdPosXLand, osdPosYLand, osdPosXPort, osdPosYPort, dockRight, handleYLand, handleYPort,
            osdShowUnits, osdHeaderText, osdFontWeight, osdHaloStrength, osdBgTintHex,
            osdCornerRadiusDp, osdPadHDp, osdBorderWidthDp, osdColMinWidthDp, osdMetricOverridesJson,
            osdGraphPos, osdGraphHeightDp, osdGraphSamples, osdGraphScale, osdGraphTargetFps, osdGraphMeta,
            handleWidthDp, handleLengthDp, handleOpacityPct, handleColorHex, handleFadeSec, handleDoubleTapAction,
            handleSingleTapAction, handleLongPressAction, handleSwipeInAction,
            handleFreeFloat, handleFreeXLand, handleFreeXPort, handleLocked, handleHideOnIme, handleDockSide,
            drawerBgOpacityPct, drawerHiddenTilesCsv, osdAutoContrastMode,
            telemetryPollMs, autoHideLauncher, autoDimIdle, pauseOnClosed, osdLiveTestActive, osdSuppressLive,
            autoSkipProfilesJson, autoSkipBetaProfilesJson,
            comboGameProfiles,
            autoSkipVisionPacksRev,
            touchTapBoostLevel,
            touchSwipeGain,
            touchMicroAccuracy,
            touchEdgeGuardPx,
            touchAutoMaxHz,
            glowStyle,
            glowPattern,
            glowCustomHex,
            glowThickness,
            glowIntensity,
            glowDuration,
            glowGameOnly,
            glowCooldownSec,
            glowFilterMode,
            glowAllowedPackages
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
        prefs.edit().putLong("hud_autoskip_speed_ms", speedMs.coerceIn(45L, 1000L)).apply()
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

    fun setAutoSkipProfileSync(packageName: String, profileJson: JSONObject?) {
        val current = prefs.getString("hud_autoskip_profiles_v1", "{}") ?: "{}"
        val next = com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
            .upsertSyncedProfileJson(current, packageName, profileJson)
        prefs.edit().putString("hud_autoskip_profiles_v1", next).apply()
    }

    fun setAutoSkipBetaProfile(
        packageName: String,
        data: com.noir.lynx.feature.hud.autoskip.AutoSkipBetaProfileData?
    ) {
        val current = prefs.getString("hud_autoskip_beta_profiles_v1", "{}") ?: "{}"
        val next = com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
            .upsertProfileForPackage(current, packageName, data)
        prefs.edit().putString("hud_autoskip_beta_profiles_v1", next).apply()
    }

    fun bumpVisionPacksRev() {
        val next = prefs.getInt("hud_autoskip_vision_packs_rev", 0) + 1
        prefs.edit().putInt("hud_autoskip_vision_packs_rev", next).apply()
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
        prefs.edit().putInt("hud_glow_color", index.coerceIn(0, 5)).apply()
    }

    fun setGlowStyle(style: String) {
        val valid = if (style in setOf("sidebar", "dual", "full", "notch")) style else "sidebar"
        prefs.edit().putString("hud_glow_style", valid).apply()
    }

    fun setGlowPattern(pattern: String) {
        val valid = if (pattern in setOf("pulse", "double", "sweep")) pattern else "pulse"
        prefs.edit().putString("hud_glow_pattern", valid).apply()
    }

    fun setGlowCustomHex(hex: String) {
        val cleaned = hex.trim().uppercase()
        prefs.edit().putString("hud_glow_custom_hex", cleaned).apply()
    }

    fun setGlowThickness(level: Int) {
        prefs.edit().putInt("hud_glow_thickness", level.coerceIn(0, 2)).apply()
    }

    fun setGlowIntensity(level: Int) {
        prefs.edit().putInt("hud_glow_intensity", level.coerceIn(0, 2)).apply()
    }

    fun setGlowDuration(level: Int) {
        prefs.edit().putInt("hud_glow_duration", level.coerceIn(0, 2)).apply()
    }

    fun setGlowGameOnly(gameOnly: Boolean) {
        prefs.edit().putBoolean("hud_glow_game_only", gameOnly).apply()
    }

    fun setGlowCooldownSec(sec: Int) {
        val valid = if (sec in setOf(0, 2, 3, 5)) sec else 3
        prefs.edit().putInt("hud_glow_cooldown_sec", valid).apply()
    }

    fun setGlowFilterMode(mode: String) {
        val valid = if (mode in setOf("all", "selected")) mode else "all"
        prefs.edit().putString("hud_glow_filter_mode", valid).apply()
    }

    fun setGlowAllowedPackages(pkgs: Set<String>) {
        prefs.edit().putStringSet("hud_glow_allowed_packages", pkgs.filter { it.isNotBlank() }.toSet()).apply()
    }

    fun setTouchEsportsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("hud_touch_esports", enabled).apply()
    }

    fun setTouchSamplingBoost(enabled: Boolean) {
        prefs.edit().putBoolean("hud_touch_sampling", enabled).apply()
    }

    fun setTouchTapBoostLevel(level: Int) {
        prefs.edit().putInt("hud_touch_tap_boost", level.coerceIn(0, 2)).apply()
    }

    fun setTouchSwipeGain(level: Int) {
        prefs.edit().putInt("hud_touch_swipe_gain", if (level < 0) -1 else level.coerceIn(0, 12)).apply()
    }

    fun setTouchMicroAccuracy(level: Int) {
        prefs.edit().putInt("hud_touch_micro_acc", if (level < 0) -1 else level.coerceIn(0, 3)).apply()
    }

    fun setTouchEdgeGuardPx(px: Int) {
        prefs.edit().putInt("hud_touch_edge_guard", if (px < 0) -1 else px.coerceIn(0, 240)).apply()
    }

    fun setTouchAutoMaxHz(enabled: Boolean) {
        prefs.edit().putBoolean("hud_touch_auto_max_hz", enabled).apply()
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

    fun setComboGameProfilesJson(raw: String) {
        prefs.edit().putString("hud_combo_games_json", raw).apply()
    }

    fun setGameComboConfig(packageName: String, config: com.noir.lynx.feature.hud.combo.GameComboConfig?) {
        val current = prefs.getString("hud_combo_games_json", null)
        val updated = com.noir.lynx.feature.hud.combo.MacroComboCodec.upsertGameConfig(current, packageName, config)
        prefs.edit().putString("hud_combo_games_json", updated).apply()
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

    fun setOsdShowUnits(enabled: Boolean) { prefs.edit().putBoolean("hud_osd_show_units", enabled).apply() }
    fun setOsdHeaderText(text: String) { prefs.edit().putString("hud_osd_header_text", text.trim().take(16).ifEmpty { "LYNX RTSS" }).apply() }
    fun setOsdFontWeight(weight: Int) { prefs.edit().putInt("hud_osd_font_weight", if (weight in setOf(400, 600, 700)) weight else 700).apply() }
    fun setOsdHaloStrength(pct: Int) { prefs.edit().putInt("hud_osd_halo_strength", pct.coerceIn(0, 100)).apply() }
    fun setOsdBgTintHex(hex: String) { prefs.edit().putString("hud_osd_bg_tint", hex.trim().uppercase()).apply() }
    fun setOsdCornerRadiusDp(dp: Int) { prefs.edit().putInt("hud_osd_corner_radius_dp", dp.coerceIn(0, 22)).apply() }
    fun setOsdPadHDp(dp: Int) { prefs.edit().putInt("hud_osd_pad_h_dp", dp.coerceIn(2, 14)).apply() }
    fun setOsdBorderWidthDp(dp: Float) { prefs.edit().putFloat("hud_osd_border_w_dp", dp.coerceIn(0f, 2f)).apply() }
    fun setOsdColMinWidthDp(dp: Int) { prefs.edit().putInt("hud_osd_col_min_w_dp", dp.coerceIn(44, 116)).apply() }
    fun setOsdMetricOverridesJson(json: String) { prefs.edit().putString("hud_osd_metric_overrides_json", json).apply() }
    fun setOsdGraphPos(pos: String) { prefs.edit().putString("hud_osd_graph_pos", if (pos == "top") "top" else "bottom").apply() }
    fun setOsdGraphHeightDp(dp: Int) { prefs.edit().putInt("hud_osd_graph_height_dp", dp.coerceIn(10, 36)).apply() }
    fun setOsdGraphSamples(samples: Int) { prefs.edit().putInt("hud_osd_graph_samples", if (samples in setOf(30, 60, 120)) samples else 60).apply() }
    fun setOsdGraphScale(scale: String) { prefs.edit().putString("hud_osd_graph_scale", if (scale in setOf("auto", "16.6", "33.3", "50")) scale else "auto").apply() }
    fun setOsdGraphTargetFps(fps: Int) { prefs.edit().putInt("hud_osd_graph_target_fps", if (fps in setOf(0, 60, 90, 120)) fps else 0).apply() }
    fun setOsdGraphMeta(show: Boolean) { prefs.edit().putBoolean("hud_osd_graph_meta", show).apply() }
    fun setHandleWidthDp(dp: Int) { prefs.edit().putInt("hud_handle_width_dp", dp.coerceIn(3, 10)).apply() }
    fun setHandleLengthDp(dp: Int) { prefs.edit().putInt("hud_handle_len_dp", dp.coerceIn(36, 120)).apply() }
    fun setHandleOpacityPct(pct: Int) { prefs.edit().putInt("hud_handle_opacity_pct", pct.coerceIn(20, 100)).apply() }
    fun setHandleColorHex(hex: String) { prefs.edit().putString("hud_handle_color", hex.trim().uppercase()).apply() }
    fun setHandleFadeSec(sec: Int) { prefs.edit().putInt("hud_handle_fade_sec", if (sec in setOf(0, 3, 5, 10)) sec else 0).apply() }
    fun setHandleDoubleTapAction(action: String) { prefs.edit().putString("hud_handle_double_tap", action).apply() }
    fun setHandleSingleTapAction(action: String) { prefs.edit().putString("hud_handle_single_tap", action).apply() }
    fun setHandleLongPressAction(action: String) { prefs.edit().putString("hud_handle_long_press", action).apply() }
    fun setHandleSwipeInAction(action: String) { prefs.edit().putString("hud_handle_swipe_in", action).apply() }
    fun setHandleFreeFloat(enabled: Boolean) { prefs.edit().putBoolean("hud_handle_free_float", enabled).apply() }
    fun setHandleFreeXFraction(landscape: Boolean, fraction: Float) {
        val key = if (landscape) "hud_handle_x_land" else "hud_handle_x_port"
        prefs.edit().putFloat(key, fraction.coerceIn(0f, 1f)).apply()
    }
    fun setHandleLocked(locked: Boolean) { prefs.edit().putBoolean("hud_handle_locked", locked).apply() }
    fun setHandleHideOnIme(hide: Boolean) { prefs.edit().putBoolean("hud_handle_hide_ime", hide).apply() }
    fun setDrawerBgOpacityPct(pct: Int) { prefs.edit().putInt("hud_drawer_bg_opacity_pct", pct.coerceIn(65, 100)).apply() }
    fun setDrawerHiddenTilesCsv(csv: String) { prefs.edit().putString("hud_drawer_hidden_tiles_csv", csv).apply() }
    fun setOsdAutoContrastMode(mode: String) { prefs.edit().putString("hud_osd_auto_contrast_mode", mode).apply() }
    fun setTelemetryPollMs(ms: Long) { prefs.edit().putLong("hud_osd_poll_ms", if (ms in setOf(250L, 500L, 750L, 1000L, 2000L)) ms else 750L).apply() }
    fun setAutoHideLauncher(hide: Boolean) { prefs.edit().putBoolean("hud_osd_auto_hide_launcher", hide).apply() }
    fun setAutoDimIdle(dim: Boolean) { prefs.edit().putBoolean("hud_osd_auto_dim_idle", dim).apply() }
    fun setPauseOnClosed(pause: Boolean) { prefs.edit().putBoolean("hud_osd_pause_on_closed", pause).apply() }
    fun setOsdLiveTestActive(active: Boolean) { prefs.edit().putBoolean("hud_osd_live_test_active", active).apply() }
    fun setOsdSuppressLive(suppress: Boolean) { prefs.edit().putBoolean("hud_osd_suppress_live", suppress).apply() }

    fun applyOsdConfigGlobal(config: com.noir.lynx.feature.hud.ui.HudOsdConfig) {
        prefs.edit()
            .putString("hud_osd_layout", config.layout.key)
            .putString("hud_osd_color_scheme", config.colorScheme.key)
            .putString("hud_osd_graph_mode", config.graphMode.key)
            .putBoolean("hud_osd_click_through", config.clickThrough)
            .putBoolean("hud_osd_tidy_grid", config.tidyGrid)
            .putBoolean("hud_osd_zero_chrome", config.zeroChrome)
            .putBoolean("hud_osd_show_fps", config.showFps)
            .putFloat("hud_osd_scale", config.scale.coerceIn(0.55f, 1.40f))
            .putFloat("hud_osd_bg_opacity", config.bgOpacity.coerceIn(0f, 0.90f))
            .putFloat("hud_osd_text_opacity", config.textOpacity.coerceIn(0.35f, 1f))
            .putStringSet("mini_metrics_v1", config.selectedKeys)
            .putString("hud_osd_order_csv", config.orderCsv)
            .putInt("hud_osd_columns", config.columns.coerceIn(1, 4))
            .putString("hud_osd_column_align", config.columnAlign.key)
            .putString("hud_osd_label_mode", config.labelMode.key)
            .putInt("hud_osd_column_gap_dp", config.columnGapDp.coerceIn(4, 20))
            .putInt("hud_osd_row_gap_dp", config.rowGapDp.coerceIn(0, 8))
            .putBoolean("hud_osd_column_divider", config.columnDivider)
            .putBoolean("hud_osd_row_divider", config.rowDivider)
            .putString("hud_osd_column_plan_csv", config.columnPlanCsv)
            .putBoolean("hud_bypass_cutout", config.bypassCutout)
            .putBoolean("hud_bypass_status_bar", config.bypassStatusBar)
            .putBoolean("hud_osd_show_units", config.showUnits)
            .putString("hud_osd_header_text", config.headerText.take(16))
            .putInt("hud_osd_font_weight", config.fontWeight)
            .putInt("hud_osd_halo_strength", config.haloStrength.coerceIn(0, 100))
            .putString("hud_osd_bg_tint", config.bgTintHex)
            .putInt("hud_osd_corner_radius_dp", config.cornerRadiusDp.coerceIn(0, 22))
            .putInt("hud_osd_pad_h_dp", config.padHDp.coerceIn(2, 14))
            .putFloat("hud_osd_border_w_dp", config.borderWidthDp.coerceIn(0f, 2f))
            .putInt("hud_osd_col_min_w_dp", config.colMinWidthDp.coerceIn(44, 116))
            .putString("hud_osd_metric_overrides_json", config.metricOverridesJson)
            .putString("hud_osd_graph_pos", config.graphPos)
            .putInt("hud_osd_graph_height_dp", config.graphHeightDp.coerceIn(10, 36))
            .putInt("hud_osd_graph_samples", config.graphSamples)
            .putString("hud_osd_graph_scale", config.graphScale)
            .putInt("hud_osd_graph_target_fps", config.graphTargetFps)
            .putBoolean("hud_osd_graph_meta", config.graphMeta)
            .putInt("hud_handle_width_dp", config.handleWidthDp.coerceIn(3, 10))
            .putInt("hud_handle_len_dp", config.handleLengthDp.coerceIn(36, 120))
            .putInt("hud_handle_opacity_pct", config.handleOpacityPct.coerceIn(20, 100))
            .putString("hud_handle_color", config.handleColorHex)
            .putInt("hud_handle_fade_sec", config.handleFadeSec)
            .putString("hud_handle_double_tap", config.handleDoubleTapAction)
            .putString("hud_handle_single_tap", config.handleSingleTapAction)
            .putString("hud_handle_long_press", config.handleLongPressAction)
            .putString("hud_handle_swipe_in", config.handleSwipeInAction)
            .putBoolean("hud_handle_free_float", config.handleFreeFloat)
            .putBoolean("hud_handle_locked", config.handleLocked)
            .putBoolean("hud_handle_hide_ime", config.handleHideOnIme)
            .putString("hud_handle_dock_side", config.handleDockSide)
            .putInt("hud_drawer_bg_opacity_pct", config.drawerBgOpacityPct.coerceIn(65, 100))
            .putString("hud_drawer_hidden_tiles_csv", config.drawerHiddenTilesCsv)
            .putString("hud_osd_auto_contrast_mode", config.osdAutoContrastMode)
            .putLong("hud_osd_poll_ms", config.telemetryPollMs)
            .putBoolean("hud_osd_auto_hide_launcher", config.autoHideLauncher)
            .putBoolean("hud_osd_auto_dim_idle", config.autoDimIdle)
            .putBoolean("hud_osd_pause_on_closed", config.pauseOnClosed)
            .apply()
    }

    fun resetSidebarEdge() {
        prefs.edit()
            .putBoolean("hud_dock_right", false)
            .putFloat("hud_y_landscape_fraction", 0.28f)
            .putFloat("hud_y_portrait_fraction", 0.40f)
            .putInt("hud_handle_width_dp", 5)
            .putInt("hud_handle_len_dp", 56)
            .putInt("hud_handle_opacity_pct", 85)
            .putString("hud_handle_color", "#FFFFFF")
            .putInt("hud_handle_fade_sec", 0)
            .putString("hud_handle_double_tap", "none")
            .putString("hud_handle_single_tap", "sidebar")
            .putString("hud_handle_long_press", "drag")
            .putString("hud_handle_swipe_in", "sidebar")
            .putBoolean("hud_handle_free_float", false)
            .putFloat("hud_handle_x_land", 0.02f)
            .putFloat("hud_handle_x_port", 0.02f)
            .putBoolean("hud_handle_locked", false)
            .putBoolean("hud_handle_hide_ime", true)
            .putString("hud_handle_dock_side", "global")
            .putInt("hud_drawer_bg_opacity_pct", 94)
            .putString("hud_drawer_hidden_tiles_csv", "")
            .putBoolean("hud_bypass_cutout", true)
            .putBoolean("hud_bypass_status_bar", true)
            .apply()
    }

    fun resetOsdStyle() {
        prefs.edit()
            .putString("hud_osd_layout", "vertical")
            .putString("hud_osd_color_scheme", "threshold")
            .putBoolean("hud_osd_zero_chrome", true)
            .putBoolean("hud_osd_show_units", true)
            .putString("hud_osd_header_text", "LYNX RTSS")
            .putInt("hud_osd_font_weight", 700)
            .putInt("hud_osd_halo_strength", 85)
            .putString("hud_osd_bg_tint", "#0F1217")
            .putInt("hud_osd_corner_radius_dp", 8)
            .putInt("hud_osd_pad_h_dp", 7)
            .putFloat("hud_osd_border_w_dp", 0f)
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
            .putInt("hud_osd_col_min_w_dp", 68)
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
            .putBoolean("hud_osd_show_units", snapshot.osdShowUnits)
            .putString("hud_osd_header_text", snapshot.osdHeaderText.take(16))
            .putInt("hud_osd_font_weight", snapshot.osdFontWeight)
            .putInt("hud_osd_halo_strength", snapshot.osdHaloStrength.coerceIn(0, 100))
            .putString("hud_osd_bg_tint", snapshot.osdBgTintHex)
            .putInt("hud_osd_corner_radius_dp", snapshot.osdCornerRadiusDp.coerceIn(0, 22))
            .putInt("hud_osd_pad_h_dp", snapshot.osdPadHDp.coerceIn(2, 14))
            .putFloat("hud_osd_border_w_dp", snapshot.osdBorderWidthDp.coerceIn(0f, 2f))
            .putInt("hud_osd_col_min_w_dp", snapshot.osdColMinWidthDp.coerceIn(44, 116))
            .putString("hud_osd_metric_overrides_json", snapshot.osdMetricOverridesJson)
            .putString("hud_osd_graph_pos", snapshot.osdGraphPos)
            .putInt("hud_osd_graph_height_dp", snapshot.osdGraphHeightDp.coerceIn(10, 36))
            .putInt("hud_osd_graph_samples", snapshot.osdGraphSamples)
            .putString("hud_osd_graph_scale", snapshot.osdGraphScale)
            .putInt("hud_osd_graph_target_fps", snapshot.osdGraphTargetFps)
            .putBoolean("hud_osd_graph_meta", snapshot.osdGraphMeta)
            .putInt("hud_handle_width_dp", snapshot.handleWidthDp.coerceIn(3, 10))
            .putInt("hud_handle_len_dp", snapshot.handleLengthDp.coerceIn(36, 120))
            .putInt("hud_handle_opacity_pct", snapshot.handleOpacityPct.coerceIn(20, 100))
            .putString("hud_handle_color", snapshot.handleColorHex)
            .putInt("hud_handle_fade_sec", snapshot.handleFadeSec)
            .putString("hud_handle_double_tap", snapshot.handleDoubleTapAction)
            .putString("hud_handle_single_tap", snapshot.handleSingleTapAction)
            .putString("hud_handle_long_press", snapshot.handleLongPressAction)
            .putString("hud_handle_swipe_in", snapshot.handleSwipeInAction)
            .putBoolean("hud_handle_free_float", snapshot.handleFreeFloat)
            .putFloat("hud_handle_x_land", snapshot.handleFreeXLand.coerceIn(0f, 1f))
            .putFloat("hud_handle_x_port", snapshot.handleFreeXPort.coerceIn(0f, 1f))
            .putBoolean("hud_handle_locked", snapshot.handleLocked)
            .putBoolean("hud_handle_hide_ime", snapshot.handleHideOnIme)
            .putString("hud_handle_dock_side", snapshot.handleDockSide)
            .putInt("hud_drawer_bg_opacity_pct", snapshot.drawerBgOpacityPct.coerceIn(65, 100))
            .putString("hud_drawer_hidden_tiles_csv", snapshot.drawerHiddenTilesCsv)
            .putString("hud_osd_auto_contrast_mode", snapshot.osdAutoContrastMode)
            .putLong("hud_osd_poll_ms", snapshot.telemetryPollMs)
            .putBoolean("hud_osd_auto_hide_launcher", snapshot.autoHideLauncher)
            .putBoolean("hud_osd_auto_dim_idle", snapshot.autoDimIdle)
            .putBoolean("hud_osd_pause_on_closed", snapshot.pauseOnClosed)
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
