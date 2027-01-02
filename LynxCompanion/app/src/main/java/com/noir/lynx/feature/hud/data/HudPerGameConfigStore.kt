package com.noir.lynx.feature.hud.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * Isolated per-app / per-game Lynx HUD Sidebar configuration.
 *
 * Every game package gets its own independent config slot keyed by [packageName]
 * so settings tuned in Game A (profile, refresh rate, touch boost, ZoneTouch,
 * network turbo, bypass, focus/DND, keep-awake, brightness lock, auto-skip,
 * and combo macros) NEVER leak into Game B or onto the desktop/launcher.
 */
@Immutable
data class HudPerGameConfig(
    val packageName: String = "",
    val profile: String? = null,
    val targetRefreshRate: Float? = null,
    val kernelTouchBoost: Boolean = false,
    val touchEsportsEnabled: Boolean? = null,
    val touchSamplingBoost: Boolean? = null,
    val netTurboEnabled: Boolean = false,
    val netCellularStandby: Boolean = false,
    val netTcpTuning: Boolean = false,
    val netExplicit: Boolean = false,
    val bypassChargingEnabled: Boolean = false,
    val focusAutoSession: Boolean = false,
    val focusAutoLevel: Int = 2,
    val focusBlockHeadsUp: Boolean = true,
    val focusExplicit: Boolean = false,
    val awakeAutoSession: Boolean = false,
    val awakeExplicit: Boolean = false,
    val brightnessLockAutoSession: Boolean = false,
    val brightLockExplicit: Boolean = false,
    val autoSkipEnabled: Boolean? = null,
    val autoSkipSpeedMs: Long? = null,
    val autoSkipChoiceRank: Int? = null,
    val autoSkipNarration: Boolean? = null,
    val autoSkipManualTimeoutSec: Int? = null,
    val autoSkipUseTwoPins: Boolean? = null,
    val autoSkipPin1X: Float? = null,
    val autoSkipPin1Y: Float? = null,
    val autoSkipPin2X: Float? = null,
    val autoSkipPin2Y: Float? = null,
    val autoSkipTouchYield: Boolean? = null,
    val autoPickupEnabled: Boolean? = null,
    val autoPickupCollectAll: Boolean? = null,
    val autoPickupTouchYield: Boolean? = null,
    val autoPickupPauseWithOverlay: Boolean? = null,
    val macroCombosRaw: String? = null,
    val touchTapBoostLevel: Int? = null,
    val touchSwipeGain: Int? = null,
    val touchMicroAccuracy: Int? = null,
    val touchEdgeGuardPx: Int? = null,
    val touchAutoMaxHz: Boolean? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pkg", packageName)
        if (profile != null) put("profile", profile)
        if (targetRefreshRate != null && targetRefreshRate > 0f) put("hz", targetRefreshRate.toDouble())
        put("kernel_touch", kernelTouchBoost)
        if (touchEsportsEnabled != null || touchSamplingBoost != null) {
            put("touch_zt_explicit", true)
        }
        if (touchEsportsEnabled != null) put("touch_esports", touchEsportsEnabled)
        if (touchSamplingBoost != null) put("touch_sampling", touchSamplingBoost)
        if (netExplicit || netTurboEnabled || netCellularStandby || netTcpTuning) {
            put("net_explicit", true)
        }
        put("net_turbo", netTurboEnabled)
        put("net_cellular", netCellularStandby)
        put("net_tcp", netTcpTuning)
        put("bypass_chg", bypassChargingEnabled)
        if (focusExplicit || focusAutoSession) {
            put("focus_explicit", true)
        }
        put("focus_auto", focusAutoSession)
        put("focus_level", focusAutoLevel.coerceIn(1, 3))
        put("focus_block_hu", focusBlockHeadsUp)
        if (awakeExplicit || awakeAutoSession) {
            put("awake_explicit", true)
        }
        put("awake_auto", awakeAutoSession)
        if (brightLockExplicit || brightnessLockAutoSession) {
            put("bright_lock_explicit", true)
        }
        put("bright_lock_auto", brightnessLockAutoSession)
        if (autoSkipEnabled != null) put("autoskip_en", autoSkipEnabled)
        if (autoSkipSpeedMs != null) put("autoskip_spd", autoSkipSpeedMs.coerceIn(45L, 1000L))
        if (autoSkipChoiceRank != null) put("autoskip_rank", autoSkipChoiceRank.coerceIn(0, 5))
        if (autoSkipNarration != null) put("autoskip_narr", autoSkipNarration)
        if (autoSkipManualTimeoutSec != null) put("autoskip_timeout", autoSkipManualTimeoutSec.coerceIn(15, 300))
        if (autoSkipUseTwoPins != null) put("autoskip_2pins", autoSkipUseTwoPins)
        if (autoSkipPin1X != null) put("autoskip_p1x", autoSkipPin1X.coerceIn(0.05f, 0.95f).toDouble())
        if (autoSkipPin1Y != null) put("autoskip_p1y", autoSkipPin1Y.coerceIn(0.08f, 0.92f).toDouble())
        if (autoSkipPin2X != null) put("autoskip_p2x", autoSkipPin2X.coerceIn(0.05f, 0.95f).toDouble())
        if (autoSkipPin2Y != null) put("autoskip_p2y", autoSkipPin2Y.coerceIn(0.08f, 0.92f).toDouble())
        if (autoSkipTouchYield != null) put("autoskip_touch_yield", autoSkipTouchYield)
        if (autoPickupEnabled != null) put("autopickup_en", autoPickupEnabled)
        if (autoPickupCollectAll != null) put("autopickup_all", autoPickupCollectAll)
        if (autoPickupTouchYield != null) put("autopickup_yield", autoPickupTouchYield)
        if (autoPickupPauseWithOverlay != null) put("autopickup_pause_ov", autoPickupPauseWithOverlay)
        if (macroCombosRaw != null) put("combos_v2", macroCombosRaw)
        if (touchTapBoostLevel != null) put("touch_tap_boost", touchTapBoostLevel.coerceIn(0, 2))
        if (touchSwipeGain != null) put("touch_swipe_gain", if (touchSwipeGain < 0) -1 else touchSwipeGain.coerceIn(0, 12))
        if (touchMicroAccuracy != null) put("touch_micro_acc", if (touchMicroAccuracy < 0) -1 else touchMicroAccuracy.coerceIn(0, 3))
        if (touchEdgeGuardPx != null) put("touch_edge_guard", if (touchEdgeGuardPx < 0) -1 else touchEdgeGuardPx.coerceIn(0, 240))
        if (touchAutoMaxHz != null) put("touch_auto_max_hz", touchAutoMaxHz)
    }

    /** Compact JSON subset containing only Auto-Skip & Auto-Pickup overrides for cross-process sync. */
    fun toAutoSkipSyncJson(): JSONObject = JSONObject().apply {
        if (autoSkipEnabled != null) put("autoskip_en", autoSkipEnabled)
        if (autoSkipSpeedMs != null) put("autoskip_spd", autoSkipSpeedMs.coerceIn(45L, 1000L))
        if (autoSkipChoiceRank != null) put("autoskip_rank", autoSkipChoiceRank.coerceIn(0, 5))
        if (autoSkipNarration != null) put("autoskip_narr", autoSkipNarration)
        if (autoSkipManualTimeoutSec != null) put("autoskip_timeout", autoSkipManualTimeoutSec.coerceIn(15, 300))
        if (autoSkipUseTwoPins != null) put("autoskip_2pins", autoSkipUseTwoPins)
        if (autoSkipPin1X != null) put("autoskip_p1x", autoSkipPin1X.coerceIn(0.05f, 0.95f).toDouble())
        if (autoSkipPin1Y != null) put("autoskip_p1y", autoSkipPin1Y.coerceIn(0.08f, 0.92f).toDouble())
        if (autoSkipPin2X != null) put("autoskip_p2x", autoSkipPin2X.coerceIn(0.05f, 0.95f).toDouble())
        if (autoSkipPin2Y != null) put("autoskip_p2y", autoSkipPin2Y.coerceIn(0.08f, 0.92f).toDouble())
        if (autoSkipTouchYield != null) put("autoskip_touch_yield", autoSkipTouchYield)
        if (autoPickupEnabled != null) put("autopickup_en", autoPickupEnabled)
        if (autoPickupCollectAll != null) put("autopickup_all", autoPickupCollectAll)
        if (autoPickupTouchYield != null) put("autopickup_yield", autoPickupTouchYield)
        if (autoPickupPauseWithOverlay != null) put("autopickup_pause_ov", autoPickupPauseWithOverlay)
    }

    companion object {
        fun fromJson(pkg: String, json: JSONObject): HudPerGameConfig = HudPerGameConfig(
            packageName = pkg,
            profile = json.optString("profile", "").takeIf { it in setOf("powersave", "balance", "performance", "extreme") },
            targetRefreshRate = if (json.has("hz")) json.optDouble("hz", 0.0).toFloat().takeIf { it > 0f } else null,
            kernelTouchBoost = json.optBoolean("kernel_touch", false),
            touchEsportsEnabled = parseTouchOverride(json, "touch_esports"),
            touchSamplingBoost = parseTouchOverride(json, "touch_sampling"),
            netTurboEnabled = json.optBoolean("net_turbo", false),
            netCellularStandby = json.optBoolean("net_cellular", false),
            netTcpTuning = json.optBoolean("net_tcp", false),
            netExplicit = json.optBoolean("net_explicit", false) ||
                json.optBoolean("net_turbo", false) ||
                json.optBoolean("net_cellular", false) ||
                json.optBoolean("net_tcp", false),
            bypassChargingEnabled = json.optBoolean("bypass_chg", false),
            focusAutoSession = json.optBoolean("focus_auto", false),
            focusAutoLevel = json.optInt("focus_level", 2).coerceIn(1, 3),
            focusBlockHeadsUp = json.optBoolean("focus_block_hu", true),
            focusExplicit = json.optBoolean("focus_explicit", false) ||
                json.optBoolean("focus_auto", false),
            awakeAutoSession = json.optBoolean("awake_auto", false),
            awakeExplicit = json.optBoolean("awake_explicit", false) ||
                json.optBoolean("awake_auto", false),
            brightnessLockAutoSession = json.optBoolean("bright_lock_auto", false),
            brightLockExplicit = json.optBoolean("bright_lock_explicit", false) ||
                json.optBoolean("bright_lock_auto", false),
            autoSkipEnabled = if (json.has("autoskip_en") && !json.isNull("autoskip_en")) json.optBoolean("autoskip_en") else null,
            autoSkipSpeedMs = if (json.has("autoskip_spd") && !json.isNull("autoskip_spd")) json.optLong("autoskip_spd", 200L).coerceIn(45L, 1000L) else null,
            autoSkipChoiceRank = if (json.has("autoskip_rank") && !json.isNull("autoskip_rank")) json.optInt("autoskip_rank", 1).coerceIn(0, 5) else null,
            autoSkipNarration = if (json.has("autoskip_narr") && !json.isNull("autoskip_narr")) json.optBoolean("autoskip_narr") else null,
            autoSkipManualTimeoutSec = if (json.has("autoskip_timeout") && !json.isNull("autoskip_timeout")) json.optInt("autoskip_timeout", 60).coerceIn(15, 300) else null,
            autoSkipUseTwoPins = if (json.has("autoskip_2pins") && !json.isNull("autoskip_2pins")) json.optBoolean("autoskip_2pins") else null,
            autoSkipPin1X = if (json.has("autoskip_p1x") && !json.isNull("autoskip_p1x")) json.optDouble("autoskip_p1x", 0.90).toFloat().coerceIn(0.05f, 0.95f) else null,
            autoSkipPin1Y = if (json.has("autoskip_p1y") && !json.isNull("autoskip_p1y")) json.optDouble("autoskip_p1y", 0.13).toFloat().coerceIn(0.08f, 0.92f) else null,
            autoSkipPin2X = if (json.has("autoskip_p2x") && !json.isNull("autoskip_p2x")) json.optDouble("autoskip_p2x", 0.50).toFloat().coerceIn(0.05f, 0.95f) else null,
            autoSkipPin2Y = if (json.has("autoskip_p2y") && !json.isNull("autoskip_p2y")) json.optDouble("autoskip_p2y", 0.78).toFloat().coerceIn(0.08f, 0.92f) else null,
            autoSkipTouchYield = if (json.has("autoskip_touch_yield") && !json.isNull("autoskip_touch_yield")) json.optBoolean("autoskip_touch_yield") else null,
            autoPickupEnabled = if (json.has("autopickup_en") && !json.isNull("autopickup_en")) json.optBoolean("autopickup_en") else null,
            autoPickupCollectAll = if (json.has("autopickup_all") && !json.isNull("autopickup_all")) json.optBoolean("autopickup_all") else null,
            autoPickupTouchYield = if (json.has("autopickup_yield") && !json.isNull("autopickup_yield")) json.optBoolean("autopickup_yield") else null,
            autoPickupPauseWithOverlay = if (json.has("autopickup_pause_ov") && !json.isNull("autopickup_pause_ov")) json.optBoolean("autopickup_pause_ov") else null,
            macroCombosRaw = if (json.has("combos_v2") && !json.isNull("combos_v2")) json.optString("combos_v2") else null,
            touchTapBoostLevel = if (json.has("touch_tap_boost") && !json.isNull("touch_tap_boost")) json.optInt("touch_tap_boost", 2).coerceIn(0, 2) else null,
            touchSwipeGain = if (json.has("touch_swipe_gain") && !json.isNull("touch_swipe_gain")) json.optInt("touch_swipe_gain", -1).let { if (it < 0) -1 else it.coerceIn(0, 12) } else null,
            touchMicroAccuracy = if (json.has("touch_micro_acc") && !json.isNull("touch_micro_acc")) json.optInt("touch_micro_acc", 0).let { if (it < 0) -1 else it.coerceIn(0, 3) } else null,
            touchEdgeGuardPx = if (json.has("touch_edge_guard") && !json.isNull("touch_edge_guard")) json.optInt("touch_edge_guard", -1).let { if (it < 0) -1 else it.coerceIn(0, 240) } else null,
            touchAutoMaxHz = if (json.has("touch_auto_max_hz") && !json.isNull("touch_auto_max_hz")) json.optBoolean("touch_auto_max_hz") else null,
        )

        /**
         * Reads per-game ZoneTouch override with legacy migration safety:
         * - Explicit `"touch_zt_explicit": true` trusts saved `true`/`false`.
         * - Legacy rows created solely by Auto-Skip/Network stored `"touch_esports": false, "touch_sampling": false`
         *   by default; treat those as `null` (inherit global) so global ZoneTouch still applies to those games.
         */
        private fun parseTouchOverride(json: JSONObject, key: String): Boolean? {
            if (!json.has(key) || json.isNull(key)) return null
            val raw = json.optBoolean(key, false)
            if (raw) return true
            if (json.optBoolean("touch_zt_explicit", false)) return false
            if (json.optBoolean("touch_esports", false) || json.optBoolean("touch_sampling", false)) return false
            return null
        }

        fun normalizePkgKey(pkg: String?): String? {
            val clean = pkg?.trim()?.lowercase().orEmpty()
            if (clean.isBlank() || clean.length > 200) return null
            if (!Regex("^[a-z0-9_]+(\\.[a-z0-9_]+)+$").matches(clean)) return null
            return clean
        }

        /** Pure transition decision when foreground package changes between launcher and games. */
        enum class ScopeTransition {
            NONE,
            ENTER_GAME,
            SWITCH_GAME,
            EXIT_GAME,
        }

        fun resolveScopeTransition(prevScopedPkg: String?, nextTargetGamePkg: String?): ScopeTransition {
            val prev = normalizePkgKey(prevScopedPkg)
            val next = normalizePkgKey(nextTargetGamePkg)
            return when {
                prev == next -> ScopeTransition.NONE
                prev == null && next != null -> ScopeTransition.ENTER_GAME
                prev != null && next == null -> ScopeTransition.EXIT_GAME
                else -> ScopeTransition.SWITCH_GAME
            }
        }

        fun resolveEffectiveTouchEsports(
            perAppOverride: Boolean?,
            globalEsportsEnabled: Boolean,
            isGamePkg: Boolean
        ): Boolean = perAppOverride ?: (globalEsportsEnabled && isGamePkg)
    }
}

class HudPerGameConfigStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var activePackageKey: String? = null

    fun setActivePackage(pkg: String?) {
        activePackageKey = HudPerGameConfig.normalizePkgKey(pkg)
    }

    fun getActivePackage(): String? = activePackageKey

    fun hasCustomConfig(pkg: String?): Boolean {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return false
        return prefs.contains(key)
    }

    fun load(pkg: String?): HudPerGameConfig {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return HudPerGameConfig()
        val raw = prefs.getString(key, null) ?: return HudPerGameConfig(packageName = key)
        return runCatching {
            HudPerGameConfig.fromJson(key, JSONObject(raw))
        }.getOrElse {
            HudPerGameConfig(packageName = key)
        }
    }

    fun save(config: HudPerGameConfig) {
        val key = HudPerGameConfig.normalizePkgKey(config.packageName) ?: return
        prefs.edit().putString(key, config.copy(packageName = key).toJson().toString()).apply()
    }

    fun update(pkg: String?, transform: (HudPerGameConfig) -> HudPerGameConfig): HudPerGameConfig? {
        val key = HudPerGameConfig.normalizePkgKey(pkg ?: activePackageKey) ?: return null
        val updated = transform(load(key)).copy(packageName = key)
        save(updated)
        return updated
    }

    fun clear(pkg: String?) {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return
        prefs.edit().remove(key).apply()
    }

    companion object {
        const val PREFS_NAME = "lynx_hud_per_game_v1"
    }
}
