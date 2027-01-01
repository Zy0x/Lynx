package com.noir.lynx.feature.hud.combo

import android.util.Base64
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.roundToInt

/** Unified single source of truth for all combo/macro limits. */
object MacroLimits {
    const val MAX_SLOTS = 10
    const val MAX_STEPS = 40
    const val MAX_NAME_LEN = 30
    const val MAX_SHORT_LABEL_LEN = 3
    const val MAX_WAIT_MS = 30_000L
    const val MAX_HOLD_MS = 15_000L
    const val MIN_LOOP_DELAY_MS = 50L
    const val MAX_LOOP_DELAY_MS = 30_000L
    const val MAX_REPEAT_TIMES = 10
}

/** Execution strategy for a combo button. */
enum class ExecutionMode {
    /** Plays once (or [MacroCombo.repeatCount] times when set > 1). Tapping again stops it. */
    ONE_SHOT,
    /** Runs continuously while the floating button is held down; stops immediately on release. */
    HOLD_LOOP,
    /** Tap once to repeat continuously, tap again to stop. */
    TOGGLE_LOOP
}

/** What to do when the player's physical finger touches the screen while a combo is running. */
enum class ComboTouchPolicy {
    /** Keep running without pausing. */
    KEEP_GOING,
    /** Pause until the finger lifts off the screen. */
    PAUSE_WHILE_TOUCHED,
    /** Stop the combo right away when the player touches the screen. */
    STOP_ON_TOUCH
}

/** Floating trigger size preset. */
enum class ComboBadgeSize(val dp: Int, val label: String) {
    SMALL(40, "Kecil"),
    MEDIUM(48, "Sedang"),
    LARGE(56, "Besar")
}

/**
 * Individual recorded touch step within a combo.
 * Stored as normalized ratios [0.001f..0.999f] so coordinates stay accurate across resolutions.
 */
data class RecordedTouch(
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val delayBeforeMs: Long = 0L,
    val holdDurationMs: Long = 0L,
    val label: String = "",
    val waitForVisual: Boolean = false,
    val signatureHex: String = ""
) {
    val isHold: Boolean get() = holdDurationMs >= 100L

    fun toPixelX(screenWidth: Int): Int =
        (screenWidth * xRatio.coerceIn(0.001f, 0.999f)).roundToInt().coerceIn(1, (screenWidth - 1).coerceAtLeast(1))

    fun toPixelY(screenHeight: Int): Int =
        (screenHeight * yRatio.coerceIn(0.001f, 0.999f)).roundToInt().coerceIn(1, (screenHeight - 1).coerceAtLeast(1))

    fun valid(): Boolean =
        xRatio in 0.0001f..0.9999f &&
            yRatio in 0.0001f..0.9999f &&
            delayBeforeMs in 0L..MacroLimits.MAX_WAIT_MS &&
            holdDurationMs in 0L..MacroLimits.MAX_HOLD_MS
}

/**
 * Standalone, per-game Macro Combo with its own independent rules and optional local screenshot.
 */
data class MacroCombo(
    val id: String = "c1",
    val name: String = "Kombo 1",
    val shortLabel: String = "",
    val enabled: Boolean = true,
    val executionMode: ExecutionMode = ExecutionMode.ONE_SHOT,
    val repeatCount: Int = 1,
    val touchPolicy: ComboTouchPolicy = ComboTouchPolicy.PAUSE_WHILE_TOUCHED,
    val badgeSize: ComboBadgeSize = ComboBadgeSize.MEDIUM,
    val badgeOpacityPct: Int = 85,
    val triggerXRatio: Float = 0.90f,
    val triggerYRatio: Float = 0.34f,
    val triggerPortraitXRatio: Float = 0.86f,
    val triggerPortraitYRatio: Float = 0.42f,
    val loopDelayMs: Long = 300L,
    val screenshotPath: String? = null,
    val screenshotAtMs: Long = 0L,
    val screenshotLandscape: Boolean = true,
    val taps: List<RecordedTouch> = emptyList()
) {
    /** Default automatic badge (C₁, C₂, ... C₁₀). */
    val defaultBadge: String
        get() {
            val num = id.filter { it.isDigit() }.toIntOrNull() ?: 1
            val subscript = when (num) {
                1 -> "₁"
                2 -> "₂"
                3 -> "₃"
                4 -> "₄"
                5 -> "₅"
                6 -> "₆"
                7 -> "₇"
                8 -> "₈"
                9 -> "₉"
                10 -> "₁₀"
                else -> "$num"
            }
            return "C$subscript"
        }

    /** Custom label (max 3 chars) if user set one, otherwise [defaultBadge]. */
    val displayBadge: String
        get() = shortLabel.trim().take(MacroLimits.MAX_SHORT_LABEL_LEN).ifBlank { defaultBadge }

    fun triggerX(isLandscape: Boolean): Float =
        (if (isLandscape) triggerXRatio else triggerPortraitXRatio).coerceIn(0.02f, 0.98f)

    fun triggerY(isLandscape: Boolean): Float =
        (if (isLandscape) triggerYRatio else triggerPortraitYRatio).coerceIn(0.04f, 0.96f)

    fun withTriggerPosition(x: Float, y: Float, isLandscape: Boolean): MacroCombo {
        val cx = x.coerceIn(0.02f, 0.98f)
        val cy = y.coerceIn(0.04f, 0.96f)
        return if (isLandscape) copy(triggerXRatio = cx, triggerYRatio = cy)
        else copy(triggerPortraitXRatio = cx, triggerPortraitYRatio = cy)
    }

    fun modeShortLabel(): String = when (executionMode) {
        ExecutionMode.ONE_SHOT -> if (repeatCount > 1) "Sekali ${repeatCount}×" else "Sekali"
        ExecutionMode.HOLD_LOOP -> "Tahan"
        ExecutionMode.TOGGLE_LOOP -> "Ulang"
    }

    fun touchPolicyLabel(): String = when (touchPolicy) {
        ComboTouchPolicy.KEEP_GOING -> "Tetap jalan"
        ComboTouchPolicy.PAUSE_WHILE_TOUCHED -> "Jeda sebentar"
        ComboTouchPolicy.STOP_ON_TOUCH -> "Berhenti"
    }

    fun toPixelTriggerX(screenWidth: Int, isLandscape: Boolean = true): Int =
        (screenWidth * triggerX(isLandscape)).roundToInt().coerceIn(1, (screenWidth - 1).coerceAtLeast(1))

    fun toPixelTriggerY(screenHeight: Int, isLandscape: Boolean = true): Int =
        (screenHeight * triggerY(isLandscape)).roundToInt().coerceIn(1, (screenHeight - 1).coerceAtLeast(1))
}

/** Isolated per-app combo configuration container. */
data class GameComboConfig(
    val masterEnabled: Boolean = true,
    val combos: List<MacroCombo> = emptyList()
)

/** Shared JSON serializer/deserializer & decimal-second helpers reused across :hud and App Lynx. */
object MacroComboCodec {
    /** Parses user-typed decimal seconds (accepts both `,` and `.`) into milliseconds. */
    fun parseDecimalSecondsToMs(raw: String, maxSeconds: Double = 30.0): Long {
        val clean = raw.trim().replace(',', '.')
        if (clean.isEmpty()) return 0L
        val parsed = clean.toDoubleOrNull() ?: return 0L
        if (!parsed.isFinite() || parsed < 0.0) return 0L
        return (parsed.coerceAtMost(maxSeconds) * 1000.0).roundToInt().toLong()
    }

    /** Formats milliseconds into compact decimal seconds string (e.g. `0`, `0.3`, `1.25`). */
    fun formatSecondsInput(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        if (clamped == 0L) return "0"
        val text = String.format(Locale.US, "%.2f", clamped / 1000.0)
        return text.trimEnd('0').trimEnd('.')
    }

    /** Formats milliseconds cleanly for Indonesian badges (e.g. `0,3s`, `1,25 dtk`). */
    fun formatSecondsDisplay(ms: Long, shortUnit: Boolean = true): String {
        val num = formatSecondsInput(ms).replace('.', ',')
        return if (shortUnit) "${num}s" else "$num detik"
    }

    /** Deletes a combo's local screenshot file safely if present. */
    fun deleteScreenshotFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val f = File(path)
            if (f.exists()) f.delete()
        }
    }

    fun defaultCombos(): List<MacroCombo> = listOf(
        MacroCombo(
            id = "c1",
            name = "Kombo 1",
            enabled = false,
            executionMode = ExecutionMode.ONE_SHOT,
            taps = emptyList()
        )
    )

    fun parseComboObject(obj: JSONObject, fallbackIndex: Int = 0): MacroCombo {
        val id = obj.optString("id", "c${fallbackIndex + 1}").ifBlank { "c${fallbackIndex + 1}" }
        val name = obj.optString("name", "Kombo ${fallbackIndex + 1}").trim()
            .take(MacroLimits.MAX_NAME_LEN).ifBlank { "Kombo ${fallbackIndex + 1}" }
        val shortLabel = obj.optString("shortLabel", "").trim().take(MacroLimits.MAX_SHORT_LABEL_LEN)
        val enabled = obj.optBoolean("enabled", false)
        val mode = runCatching { ExecutionMode.valueOf(obj.optString("mode", "ONE_SHOT")) }
            .getOrDefault(ExecutionMode.ONE_SHOT)
        val repeatCount = obj.optInt("repeat", 1).coerceIn(1, MacroLimits.MAX_REPEAT_TIMES)
        val touchPolicy = runCatching {
            ComboTouchPolicy.valueOf(obj.optString("touchPolicy", ComboTouchPolicy.PAUSE_WHILE_TOUCHED.name))
        }.getOrDefault(ComboTouchPolicy.PAUSE_WHILE_TOUCHED)
        val badgeSize = runCatching {
            ComboBadgeSize.valueOf(obj.optString("badgeSize", ComboBadgeSize.MEDIUM.name))
        }.getOrDefault(ComboBadgeSize.MEDIUM)
        val badgeOpacity = obj.optInt("badgeOpacity", 85).coerceIn(40, 100)
        val tx = obj.optDouble("tx", 0.90).toFloat().coerceIn(0.02f, 0.98f)
        val ty = obj.optDouble("ty", 0.34).toFloat().coerceIn(0.04f, 0.96f)
        val txp = obj.optDouble("txp", 0.86).toFloat().coerceIn(0.02f, 0.98f)
        val typ = obj.optDouble("typ", 0.42).toFloat().coerceIn(0.04f, 0.96f)
        val loopDelay = obj.optLong("loopDelay", 300L)
            .coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS)
        val snapPath = obj.optString("snapPath", "").takeIf { it.isNotBlank() }
        val snapAt = obj.optLong("snapAt", 0L).coerceAtLeast(0L)
        val snapLand = obj.optBoolean("snapLand", true)

        val tapsList = mutableListOf<RecordedTouch>()
        val tapsArray = obj.optJSONArray("taps")
        if (tapsArray != null) {
            for (j in 0 until minOf(tapsArray.length(), MacroLimits.MAX_STEPS)) {
                val tObj = tapsArray.optJSONObject(j) ?: continue
                val x = tObj.optDouble("x", 0.5).toFloat().coerceIn(0.001f, 0.999f)
                val y = tObj.optDouble("y", 0.5).toFloat().coerceIn(0.001f, 0.999f)
                val d = tObj.optLong("d", 0L).coerceIn(0L, MacroLimits.MAX_WAIT_MS)
                val h = tObj.optLong("h", 0L).coerceIn(0L, MacroLimits.MAX_HOLD_MS)
                val lbl = tObj.optString("lbl", "").trim().take(20)
                val waitVis = tObj.optBoolean("wv", false)
                val sig = tObj.optString("sig", "")
                tapsList.add(RecordedTouch(x, y, d, h, lbl, waitVis, sig))
            }
        }
        return MacroCombo(
            id = id,
            name = name,
            shortLabel = shortLabel,
            enabled = enabled,
            executionMode = mode,
            repeatCount = repeatCount,
            touchPolicy = touchPolicy,
            badgeSize = badgeSize,
            badgeOpacityPct = badgeOpacity,
            triggerXRatio = tx,
            triggerYRatio = ty,
            triggerPortraitXRatio = txp,
            triggerPortraitYRatio = typ,
            loopDelayMs = loopDelay,
            screenshotPath = snapPath,
            screenshotAtMs = snapAt,
            screenshotLandscape = snapLand,
            taps = tapsList
        )
    }

    fun encodeComboObject(c: MacroCombo): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("name", c.name.trim().take(MacroLimits.MAX_NAME_LEN))
        if (c.shortLabel.isNotBlank()) put("shortLabel", c.shortLabel.trim().take(MacroLimits.MAX_SHORT_LABEL_LEN))
        put("enabled", c.enabled)
        put("mode", c.executionMode.name)
        put("repeat", c.repeatCount.coerceIn(1, MacroLimits.MAX_REPEAT_TIMES))
        put("touchPolicy", c.touchPolicy.name)
        put("badgeSize", c.badgeSize.name)
        put("badgeOpacity", c.badgeOpacityPct.coerceIn(40, 100))
        put("tx", c.triggerXRatio.toDouble())
        put("ty", c.triggerYRatio.toDouble())
        put("txp", c.triggerPortraitXRatio.toDouble())
        put("typ", c.triggerPortraitYRatio.toDouble())
        put("loopDelay", c.loopDelayMs.coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS))
        if (!c.screenshotPath.isNullOrBlank()) put("snapPath", c.screenshotPath)
        if (c.screenshotAtMs > 0L) put("snapAt", c.screenshotAtMs)
        put("snapLand", c.screenshotLandscape)
        val tapsArray = JSONArray()
        c.taps.take(MacroLimits.MAX_STEPS).forEach { t ->
            tapsArray.put(JSONObject().apply {
                put("x", t.xRatio.toDouble())
                put("y", t.yRatio.toDouble())
                put("d", t.delayBeforeMs.coerceIn(0L, MacroLimits.MAX_WAIT_MS))
                if (t.holdDurationMs > 0L) put("h", t.holdDurationMs.coerceIn(0L, MacroLimits.MAX_HOLD_MS))
                if (t.label.isNotBlank()) put("lbl", t.label.take(20))
                if (t.waitForVisual) put("wv", true)
                if (t.signatureHex.isNotBlank()) put("sig", t.signatureHex)
            })
        }
        put("taps", tapsArray)
    }

    fun parseList(raw: String?): List<MacroCombo> = runCatching {
        if (raw.isNullOrBlank()) return defaultCombos()
        val array = JSONArray(raw)
        val list = mutableListOf<MacroCombo>()
        for (i in 0 until minOf(array.length(), MacroLimits.MAX_SLOTS)) {
            list.add(parseComboObject(array.getJSONObject(i), i))
        }
        list.ifEmpty { defaultCombos() }
    }.getOrDefault(defaultCombos())

    fun encodeList(combos: List<MacroCombo>): String {
        val array = JSONArray()
        combos.take(MacroLimits.MAX_SLOTS).forEach { c -> array.put(encodeComboObject(c)) }
        return array.toString()
    }

    // ---- STRICT PER-GAME MAP STORAGE (cross-process synced via `hud_combo_games_json`) ----

    fun readAllGames(mapJson: String?): Map<String, GameComboConfig> {
        if (mapJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(mapJson)
            val result = linkedMapOf<String, GameComboConfig>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val key = HudPerGameConfig.normalizePkgKey(rawKey) ?: continue
                val obj = root.optJSONObject(rawKey) ?: continue
                val master = obj.optBoolean("on", true)
                val arr = obj.optJSONArray("combos") ?: JSONArray()
                val combos = mutableListOf<MacroCombo>()
                for (i in 0 until minOf(arr.length(), MacroLimits.MAX_SLOTS)) {
                    val item = arr.optJSONObject(i) ?: continue
                    combos.add(parseComboObject(item, i))
                }
                result[key] = GameComboConfig(masterEnabled = master, combos = combos)
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun readGameConfig(mapJson: String?, packageName: String?): GameComboConfig {
        val key = HudPerGameConfig.normalizePkgKey(packageName) ?: return GameComboConfig(masterEnabled = false, combos = emptyList())
        return readAllGames(mapJson)[key] ?: GameComboConfig(masterEnabled = true, combos = emptyList())
    }

    fun upsertGameConfig(mapJson: String?, packageName: String, config: GameComboConfig?): String {
        val key = HudPerGameConfig.normalizePkgKey(packageName) ?: return mapJson.orEmpty()
        val root = runCatching {
            if (mapJson.isNullOrBlank()) JSONObject() else JSONObject(mapJson)
        }.getOrElse { JSONObject() }
        if (config == null) {
            root.remove(key)
        } else {
            val obj = JSONObject()
            obj.put("on", config.masterEnabled)
            val arr = JSONArray()
            config.combos.take(MacroLimits.MAX_SLOTS).forEach { arr.put(encodeComboObject(it)) }
            obj.put("combos", arr)
            root.put(key, obj)
        }
        return root.toString()
    }

    fun nextCombo(current: List<MacroCombo>): MacroCombo {
        val nextNum = (current.mapNotNull { it.id.filter(Char::isDigit).toIntOrNull() }.maxOrNull() ?: current.size) + 1
        return MacroCombo(
            id = "c$nextNum",
            name = "Kombo $nextNum",
            enabled = true,
            executionMode = ExecutionMode.ONE_SHOT,
            triggerXRatio = 0.90f,
            triggerYRatio = (0.24f + ((nextNum - 1) * 0.13f)).coerceIn(0.16f, 0.84f),
            triggerPortraitXRatio = 0.86f,
            triggerPortraitYRatio = (0.30f + ((nextNum - 1) * 0.11f)).coerceIn(0.20f, 0.82f),
            taps = emptyList()
        )
    }
}

/**
 * TouchShare Serialization Engine.
 * - Exports compact `LYNX-COMBO#2#<id>#<base64>` (NEVER includes local screenshot paths or visual signatures).
 * - Imports BOTH legacy `LYNX-COMBO#1#` and new `LYNX-COMBO#2#`.
 */
object TouchShareParser {
    private const val PREFIX_V1 = "LYNX-COMBO#1#"
    private const val PREFIX_V2 = "LYNX-COMBO#2#"

    private fun encodeUrlSafeBase64(rawBytes: ByteArray): String = runCatching {
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes)
    }.getOrElse {
        Base64.encodeToString(rawBytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    private fun decodeUrlSafeBase64(payload: String): ByteArray = runCatching {
        java.util.Base64.getUrlDecoder().decode(payload)
    }.getOrElse {
        Base64.decode(payload, Base64.NO_WRAP or Base64.URL_SAFE)
    }

    fun exportToString(combo: MacroCombo): String {
        val root = JSONObject()
        root.put("v", 2)
        root.put("id", combo.id)
        root.put("n", combo.name.trim().take(MacroLimits.MAX_NAME_LEN))
        if (combo.shortLabel.isNotBlank()) root.put("sl", combo.shortLabel.trim().take(MacroLimits.MAX_SHORT_LABEL_LEN))
        root.put("m", combo.executionMode.name)
        root.put("rc", combo.repeatCount.coerceIn(1, MacroLimits.MAX_REPEAT_TIMES))
        root.put("tp", combo.touchPolicy.name)
        root.put("bs", combo.badgeSize.name)
        root.put("bo", combo.badgeOpacityPct.coerceIn(40, 100))
        root.put("tx", combo.triggerXRatio.toDouble())
        root.put("ty", combo.triggerYRatio.toDouble())
        root.put("txp", combo.triggerPortraitXRatio.toDouble())
        root.put("typ", combo.triggerPortraitYRatio.toDouble())
        root.put("ld", combo.loopDelayMs.coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS))

        val tapsArray = JSONArray()
        combo.taps.take(MacroLimits.MAX_STEPS).forEach { t ->
            val item = JSONArray()
            item.put((t.xRatio * 10000).roundToInt() / 10000.0)
            item.put((t.yRatio * 10000).roundToInt() / 10000.0)
            item.put(t.delayBeforeMs.coerceIn(0L, MacroLimits.MAX_WAIT_MS))
            item.put(t.holdDurationMs.coerceIn(0L, MacroLimits.MAX_HOLD_MS))
            item.put(t.label.take(20))
            tapsArray.put(item)
        }
        root.put("t", tapsArray)

        val base64 = encodeUrlSafeBase64(root.toString().toByteArray(StandardCharsets.UTF_8))
        return "$PREFIX_V2${combo.id}#$base64"
    }

    fun importFromString(rawText: String, targetId: String? = null): MacroCombo? = runCatching {
        val clean = rawText.trim()
        val isV2 = clean.startsWith(PREFIX_V2)
        val isV1 = clean.startsWith(PREFIX_V1)
        if (!isV1 && !isV2) return null
        val parts = clean.split("#")
        if (parts.size < 4) return null

        val json = JSONObject(String(decodeUrlSafeBase64(parts[3]), StandardCharsets.UTF_8))
        val resolvedId = targetId ?: json.optString("id", "c1").ifBlank { "c1" }
        val name = json.optString("n", "Kombo Impor").trim().take(MacroLimits.MAX_NAME_LEN).ifBlank { "Kombo Impor" }
        val shortLabel = if (isV2) json.optString("sl", "").trim().take(MacroLimits.MAX_SHORT_LABEL_LEN) else ""
        val mode = runCatching { ExecutionMode.valueOf(json.optString("m", "ONE_SHOT")) }
            .getOrDefault(ExecutionMode.ONE_SHOT)
        val repeatCount = if (isV2) json.optInt("rc", 1).coerceIn(1, MacroLimits.MAX_REPEAT_TIMES) else 1
        val touchPolicy = if (isV2) {
            runCatching { ComboTouchPolicy.valueOf(json.optString("tp", ComboTouchPolicy.PAUSE_WHILE_TOUCHED.name)) }
                .getOrDefault(ComboTouchPolicy.PAUSE_WHILE_TOUCHED)
        } else ComboTouchPolicy.PAUSE_WHILE_TOUCHED
        val badgeSize = if (isV2) {
            runCatching { ComboBadgeSize.valueOf(json.optString("bs", ComboBadgeSize.MEDIUM.name)) }
                .getOrDefault(ComboBadgeSize.MEDIUM)
        } else ComboBadgeSize.MEDIUM
        val badgeOpacity = if (isV2) json.optInt("bo", 85).coerceIn(40, 100) else 85
        val tx = json.optDouble("tx", 0.90).toFloat().coerceIn(0.02f, 0.98f)
        val ty = json.optDouble("ty", 0.34).toFloat().coerceIn(0.04f, 0.96f)
        val txp = json.optDouble("txp", tx.toDouble()).toFloat().coerceIn(0.02f, 0.98f)
        val typ = json.optDouble("typ", ty.toDouble()).toFloat().coerceIn(0.04f, 0.96f)
        val loopDelay = json.optLong("ld", 300L)
            .coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS)

        val tapsList = mutableListOf<RecordedTouch>()
        val tapsArray = json.optJSONArray("t")
        if (tapsArray != null) {
            for (i in 0 until minOf(tapsArray.length(), MacroLimits.MAX_STEPS)) {
                val item = tapsArray.optJSONArray(i) ?: continue
                val x = item.optDouble(0, 0.5).toFloat().coerceIn(0.001f, 0.999f)
                val y = item.optDouble(1, 0.5).toFloat().coerceIn(0.001f, 0.999f)
                val delay = item.optLong(2, 0L).coerceIn(0L, MacroLimits.MAX_WAIT_MS)
                val hold = if (item.length() >= 4) item.optLong(3, 0L).coerceIn(0L, MacroLimits.MAX_HOLD_MS) else 0L
                val lbl = if (item.length() >= 5) item.optString(4, "").trim().take(20) else ""
                tapsList.add(RecordedTouch(xRatio = x, yRatio = y, delayBeforeMs = delay, holdDurationMs = hold, label = lbl))
            }
        }

        MacroCombo(
            id = resolvedId,
            name = name,
            shortLabel = shortLabel,
            enabled = true,
            executionMode = mode,
            repeatCount = repeatCount,
            touchPolicy = touchPolicy,
            badgeSize = badgeSize,
            badgeOpacityPct = badgeOpacity,
            triggerXRatio = tx,
            triggerYRatio = ty,
            triggerPortraitXRatio = txp,
            triggerPortraitYRatio = typ,
            loopDelayMs = loopDelay,
            taps = tapsList
        )
    }.getOrNull()
}
