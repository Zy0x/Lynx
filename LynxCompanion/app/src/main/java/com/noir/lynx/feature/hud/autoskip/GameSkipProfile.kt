package com.noir.lynx.feature.hud.autoskip

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Distinct Auto-Skip execution strategies per game.
 * - [VISION_GENSHIN]: Full 2D structural dialogue vision + choice ranking + Open-World Auto Pick-Up.
 * - [MANUAL_CUSTOM]: Lightweight 1–2 user-placed landscape tap pins with zero screencap overhead.
 */
enum class GameSkipProfileType {
    VISION_GENSHIN,
    MANUAL_CUSTOM
}

/**
 * Static definition for a built-in Auto-Skip game profile.
 * Multiple regional package variants (e.g. Genshin Global + CN) can share one profile card.
 */
data class GameSkipBuiltInDef(
    val id: String,
    val displayName: String,
    val packages: List<String>,
    val profileType: GameSkipProfileType,
    val defaultPin1X: Float = 0.90f,
    val defaultPin1Y: Float = 0.13f,
    val defaultPin2X: Float = 0.50f,
    val defaultPin2Y: Float = 0.78f,
    val defaultTwoPins: Boolean = true,
    val defaultSpeedMs: Long = 220L
) {
    val primaryPackage: String get() = packages.first()
}

/**
 * Normalized landscape manual tap configuration for non-Genshin / custom game profiles.
 */
data class ManualTapSpec(
    val pin1X: Float = 0.90f,
    val pin1Y: Float = 0.13f,
    val pin2X: Float = 0.50f,
    val pin2Y: Float = 0.78f,
    val useTwoPins: Boolean = true,
    val touchYield: Boolean = true,
    val speedMs: Long = 220L,
    val manualTimeoutSec: Int = 60
)

/**
 * Pure per-game Auto-Skip profile registry & coordinate calculator.
 * Keeps Genshin's calibrated 2D vision isolated while giving HSR/ZZZ/WuWa/HI3/custom apps
 * honest, zero-screencap customizable tap pins.
 */
object GameSkipProfileRegistry {

    val BUILT_IN_PROFILES: List<GameSkipBuiltInDef> = listOf(
        GameSkipBuiltInDef(
            id = "genshin",
            displayName = "Genshin Impact",
            packages = listOf("com.miHoYo.GenshinImpact", "com.miHoYo.Yuanshen"),
            profileType = GameSkipProfileType.VISION_GENSHIN,
            defaultSpeedMs = 200L
        ),
        GameSkipBuiltInDef(
            id = "hsr",
            displayName = "Honkai: Star Rail",
            packages = listOf("com.HoYoverse.hkrpgoversea"),
            profileType = GameSkipProfileType.MANUAL_CUSTOM,
            defaultPin1X = 0.90f,
            defaultPin1Y = 0.13f,
            defaultPin2X = 0.50f,
            defaultPin2Y = 0.78f,
            defaultTwoPins = true,
            defaultSpeedMs = 220L
        ),
        GameSkipBuiltInDef(
            id = "zzz",
            displayName = "Zenless Zone Zero",
            packages = listOf("com.HoYoverse.Nap"),
            profileType = GameSkipProfileType.MANUAL_CUSTOM,
            defaultPin1X = 0.89f,
            defaultPin1Y = 0.13f,
            defaultPin2X = 0.50f,
            defaultPin2Y = 0.76f,
            defaultTwoPins = true,
            defaultSpeedMs = 220L
        ),
        GameSkipBuiltInDef(
            id = "wuwa",
            displayName = "Wuthering Waves",
            packages = listOf("com.kurogame.wutheringwaves.global"),
            profileType = GameSkipProfileType.MANUAL_CUSTOM,
            defaultPin1X = 0.91f,
            defaultPin1Y = 0.11f,
            defaultPin2X = 0.50f,
            defaultPin2Y = 0.78f,
            defaultTwoPins = false,
            defaultSpeedMs = 240L
        ),
        GameSkipBuiltInDef(
            id = "hi3",
            displayName = "Honkai Impact 3rd",
            packages = listOf("com.miHoYo.bh3oversea"),
            profileType = GameSkipProfileType.MANUAL_CUSTOM,
            defaultPin1X = 0.90f,
            defaultPin1Y = 0.12f,
            defaultPin2X = 0.50f,
            defaultPin2Y = 0.78f,
            defaultTwoPins = true,
            defaultSpeedMs = 220L
        )
    )

    fun resolveBuiltInByPackage(pkg: String): GameSkipBuiltInDef? {
        if (pkg.isBlank()) return null
        return BUILT_IN_PROFILES.firstOrNull { def ->
            def.packages.any { it.equals(pkg, ignoreCase = true) }
        }
    }

    fun resolveBuiltInById(id: String): GameSkipBuiltInDef? =
        BUILT_IN_PROFILES.firstOrNull { it.id.equals(id, ignoreCase = true) }

    /**
     * Only genuine Genshin Impact packages (Global/CN) activate the 2D Genshin Vision engine.
     * Every other game uses [GameSkipProfileType.MANUAL_CUSTOM] until calibrated from real captures.
     */
    fun resolveProfileType(packageName: String): GameSkipProfileType {
        if (packageName.isBlank()) return GameSkipProfileType.MANUAL_CUSTOM
        val lower = packageName.trim().lowercase()
        val matched = resolveBuiltInByPackage(packageName)
        if (matched != null) return matched.profileType
        return if (lower.contains("genshin") || lower.contains("yuanshen")) {
            GameSkipProfileType.VISION_GENSHIN
        } else {
            GameSkipProfileType.MANUAL_CUSTOM
        }
    }

    fun isGenshinVision(packageName: String): Boolean =
        resolveProfileType(packageName) == GameSkipProfileType.VISION_GENSHIN

    /**
     * Default per-game enable state when master Auto-Skip is ON and the user has not saved an explicit override.
     * Genshin stays ready out of the box; uncalibrated built-in games stay OFF until toggled explicitly.
     * Existing user-added custom packages default ON for backwards compatibility.
     */
    fun defaultEnabledWhenUnset(packageName: String, customPackages: Set<String>): Boolean {
        if (packageName.isBlank()) return false
        if (isGenshinVision(packageName)) return true
        return customPackages.any { it.equals(packageName, ignoreCase = true) }
    }

    fun clampPinX(value: Float): Float = value.coerceIn(0.05f, 0.95f)
    fun clampPinY(value: Float): Float = value.coerceIn(0.08f, 0.92f)

    /**
     * Converts normalized landscape pin coordinates into physical pixel coordinates.
     * Always evaluates in landscape orientation (`max(w,h)` x `min(w,h)`).
     */
    fun computeManualTapTarget(
        spec: ManualTapSpec,
        cycleIndex: Int,
        screenWidth: Int,
        screenHeight: Int
    ): GenshinSkipEngine.TapTarget {
        val w = max(screenWidth, screenHeight).coerceAtLeast(1280)
        val h = min(screenWidth, screenHeight).coerceAtLeast(720)
        val useSecond = spec.useTwoPins && (cycleIndex % 2 == 1)
        val fx = clampPinX(if (useSecond) spec.pin2X else spec.pin1X)
        val fy = clampPinY(if (useSecond) spec.pin2Y else spec.pin1Y)
        return GenshinSkipEngine.TapTarget(
            x = (w * fx).toInt().coerceIn(16, w - 16),
            y = (h * fy).toInt().coerceIn(16, h - 16)
        )
    }

    /**
     * Produces a safe, single-segment lowercase folder slug for `/sdcard/Lynx/scenes/<slug>/`.
     */
    fun sanitizeSceneSlug(raw: String, fallback: String = "custom"): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.contains("..") || trimmed.contains('/') || trimmed.contains('\\')) {
            return fallback
        }
        val builtIn = resolveBuiltInByPackage(trimmed)?.id
        val base = (builtIn ?: trimmed.substringAfterLast('.')).lowercase()
        val cleaned = base.replace(Regex("[^a-z0-9_]+"), "_").trim('_').take(36)
        return cleaned.ifBlank { fallback }
    }

    /**
     * Reads a synced per-package Auto-Skip JSON entry from `hud_autoskip_profiles_v1`.
     */
    fun readSyncedProfileJson(profilesMapJson: String?, packageName: String): JSONObject? {
        if (profilesMapJson.isNullOrBlank() || packageName.isBlank()) return null
        val key = packageName.trim().lowercase()
        return runCatching {
            val root = JSONObject(profilesMapJson)
            if (root.has(key) && !root.isNull(key)) root.optJSONObject(key) else null
        }.getOrNull()
    }

    /**
     * Updates or removes one package entry inside the compact `hud_autoskip_profiles_v1` JSON map.
     */
    fun upsertSyncedProfileJson(profilesMapJson: String?, packageName: String, profileJson: JSONObject?): String {
        val key = packageName.trim().lowercase()
        val root = runCatching {
            if (profilesMapJson.isNullOrBlank()) JSONObject() else JSONObject(profilesMapJson)
        }.getOrElse { JSONObject() }
        if (key.isNotBlank()) {
            if (profileJson == null) root.remove(key) else root.put(key, profileJson)
        }
        return root.toString()
    }
}
