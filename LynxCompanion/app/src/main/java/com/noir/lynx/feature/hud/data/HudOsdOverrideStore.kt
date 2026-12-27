package com.noir.lynx.feature.hud.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.noir.lynx.feature.hud.ui.HudOsdConfig
import com.noir.lynx.feature.hud.ui.HudOsdPolicy
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dynamic per-app OSD override, custom preset, and manual package store.
 * Stored inside `lynx_hud_prefs` under `hud_osd_ov_*` / `hud_osd_custom_*` / `hud_osd_manual_*`
 * so `HudPreferenceSync` automatically keeps UI process and `:hud` process 100% consistent!
 */
@Immutable
data class HudOsdCustomPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val configJson: String
)

@Immutable
data class HudManualAppEntry(
    val packageName: String,
    val label: String
)

class HudOsdOverrideStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)

    init {
        HudPreferenceSync.connect(context.applicationContext, prefs)
    }

    val versionFlow: Flow<Int> = callbackFlow {
        var seq = 0
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && (
                    key.startsWith(PREFIX_OVERRIDE) ||
                        key == KEY_CUSTOM_PRESETS ||
                        key == KEY_MANUAL_PKGS
                    )
            ) {
                seq += 1
                trySend(seq)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(0)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun overridePackages(): Set<String> = prefs.all.keys
        .filter { it.startsWith(PREFIX_OVERRIDE) }
        .map { it.removePrefix(PREFIX_OVERRIDE) }
        .filter { HudPerGameConfig.normalizePkgKey(it) != null }
        .toSet()

    fun hasOverride(pkg: String?): Boolean {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return false
        return prefs.contains(PREFIX_OVERRIDE + key)
    }

    fun readOverrideRaw(pkg: String?): String? {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return null
        return prefs.getString(PREFIX_OVERRIDE + key, null)
    }

    fun readOverride(pkg: String?, fallback: HudOsdConfig): HudOsdConfig? {
        val raw = readOverrideRaw(pkg) ?: return null
        return runCatching { HudOsdPolicy.fromJson(JSONObject(raw), fallback) }.getOrNull()
    }

    fun saveOverride(pkg: String?, config: HudOsdConfig) {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return
        prefs.edit().putString(PREFIX_OVERRIDE + key, HudOsdPolicy.toJson(config).toString()).apply()
    }

    fun saveOverrideRaw(pkg: String?, rawJson: String?) {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return
        if (rawJson.isNullOrBlank()) prefs.edit().remove(PREFIX_OVERRIDE + key).apply()
        else prefs.edit().putString(PREFIX_OVERRIDE + key, rawJson).apply()
    }

    fun deleteOverride(pkg: String?) {
        val key = HudPerGameConfig.normalizePkgKey(pkg) ?: return
        prefs.edit().remove(PREFIX_OVERRIDE + key).apply()
    }

    /** Resolves active OSD config for `:hud`: per-app override wins over Global when present. */
    fun resolveEffectiveConfig(globalPrefs: HudPreferences, foregroundPkg: String?): HudOsdConfig {
        val globalCfg = HudOsdConfig.fromPreferences(globalPrefs)
        val normalized = HudPerGameConfig.normalizePkgKey(foregroundPkg) ?: return globalCfg
        return readOverride(normalized, globalCfg) ?: globalCfg
    }

    // --- Custom Presets ---
    fun readCustomPresets(): List<HudOsdCustomPreset> {
        val raw = prefs.getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").ifBlank { return@mapNotNull null }
                val name = obj.optString("name").trim().take(24).ifBlank { return@mapNotNull null }
                val subtitle = obj.optString("subtitle").trim().take(40)
                val cfgJson = obj.optString("configJson").ifBlank { return@mapNotNull null }
                HudOsdCustomPreset(id, name, subtitle, cfgJson)
            }
        }.getOrDefault(emptyList())
    }

    fun addCustomPreset(name: String, config: HudOsdConfig): HudOsdCustomPreset {
        val cleanName = name.trim().take(24).ifEmpty { "Preset Kustom" }
        val activeCount = HudOsdPolicy.activeSpecs(config).size
        val sub = "$activeCount metrik · ${config.telemetryPollMs} ms"
        val preset = HudOsdCustomPreset(
            id = "u_${System.currentTimeMillis()}",
            name = cleanName,
            subtitle = sub,
            configJson = HudOsdPolicy.toJson(config).toString()
        )
        val next = (readCustomPresets() + preset).takeLast(12)
        saveCustomPresets(next)
        return preset
    }

    fun deleteCustomPreset(id: String) {
        saveCustomPresets(readCustomPresets().filterNot { it.id == id })
    }

    private fun saveCustomPresets(list: List<HudOsdCustomPreset>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("subtitle", p.subtitle)
                    .put("configJson", p.configJson)
            )
        }
        prefs.edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply()
    }

    // --- Manual Packages (validated via HudPerGameConfig.normalizePkgKey) ---
    fun readManualPackages(): List<HudManualAppEntry> {
        val raw = prefs.getString(KEY_MANUAL_PKGS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val pkg = HudPerGameConfig.normalizePkgKey(obj.optString("pkg")) ?: return@mapNotNull null
                val lbl = obj.optString("label").trim().take(40).ifEmpty { pkg.substringAfterLast('.') }
                HudManualAppEntry(pkg, lbl)
            }
        }.getOrDefault(emptyList())
    }

    fun addManualPackage(rawPkg: String, rawLabel: String): HudManualAppEntry? {
        val pkg = HudPerGameConfig.normalizePkgKey(rawPkg) ?: return null
        val label = rawLabel.trim().take(40).ifEmpty { pkg.substringAfterLast('.') }
        val entry = HudManualAppEntry(pkg, label)
        val next = (readManualPackages().filterNot { it.packageName == pkg } + entry)
            .sortedBy { it.label.lowercase() }
        val arr = JSONArray()
        next.forEach { arr.put(JSONObject().put("pkg", it.packageName).put("label", it.label)) }
        prefs.edit().putString(KEY_MANUAL_PKGS, arr.toString()).apply()
        return entry
    }

    companion object {
        const val GLOBAL_SCOPE = "global"
        const val PREFIX_OVERRIDE = "hud_osd_ov_"
        const val KEY_CUSTOM_PRESETS = "hud_osd_custom_presets_v1"
        const val KEY_MANUAL_PKGS = "hud_osd_manual_pkgs_v1"
    }
}

/** Snapshot used by Undo Snackbar across both Global and per-app overrides. */
data class HudOsdUndoToken(
    val scope: String,
    val globalPrefs: HudPreferences?,
    val overrideRawJson: String?
)

/** Deterministic pure-Kotlin monogram color hash for apps without loaded Bitmap icons. */
fun hudPkgAccentArgb(pkg: String): Long {
    var hash = 0x811c9dc5.toInt()
    for (ch in pkg) {
        hash = hash xor ch.code
        hash *= 0x01000193
    }
    val hue = (kotlin.math.abs(hash) % 360).toFloat()
    val s = 0.56f
    val v = 0.72f
    val c = v * s
    val x = c * (1f - kotlin.math.abs(((hue / 60f) % 2f) - 1f))
    val m = v - c
    val (r1, g1, b1) = when ((hue / 60f).toInt().coerceIn(0, 5)) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
    return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
}
