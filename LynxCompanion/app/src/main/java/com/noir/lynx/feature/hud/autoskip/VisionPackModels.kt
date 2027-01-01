package com.noir.lynx.feature.hud.autoskip

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure JVM declarative Vision Pack v1 models, validator, and coordinate mapper.
 * Zero dynamic code execution: packs can only compose built-in pixel/patch primitives.
 */
enum class VisionCoordinateMode(val wireName: String) {
    RATIO_LANDSCAPE("ratio_landscape"),
    SAFE_16_9("safe_16_9");

    companion object {
        fun fromWire(raw: String): VisionCoordinateMode? = when (raw.trim().lowercase()) {
            "ratio_landscape" -> RATIO_LANDSCAPE
            "safe_16_9" -> SAFE_16_9
            else -> null
        }
    }
}

enum class VisionSceneKind(val wireName: String) {
    SKIP_BUTTON("skip_button"),
    CONFIRM_DIALOG("confirm_dialog"),
    DIALOGUE_TEXT("dialogue_text"),
    BLACK_NARRATION("black_narration"),
    CHOICE_LIST("choice_list"),
    BLOCK_MENU("block_menu");

    companion object {
        fun fromWire(raw: String): VisionSceneKind? = entries.firstOrNull { it.wireName == raw.trim().lowercase() }
    }
}

enum class VisionActionType(val wireName: String) {
    TAP("tap"),
    TAP_SEQUENCE("tap_sequence"),
    BLOCK("block");

    companion object {
        fun fromWire(raw: String): VisionActionType? = entries.firstOrNull { it.wireName == raw.trim().lowercase() }
    }
}

data class VisionRoi(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

data class VisionAnchor(
    val x: Float,
    val y: Float
)

sealed interface VisionPrimitive {
    val roi: VisionRoi
    val typeName: String

    data class PatchRgb(
        override val roi: VisionRoi,
        val patchFile: String?,
        val signatureHex: String?,
        val similarityMinPct: Int
    ) : VisionPrimitive {
        override val typeName: String get() = "patch_rgb"
    }

    data class ColorRatio(
        override val roi: VisionRoi,
        val minR: Int,
        val maxR: Int,
        val minG: Int,
        val maxG: Int,
        val minB: Int,
        val maxB: Int,
        val minRatio: Float,
        val maxRatio: Float
    ) : VisionPrimitive {
        override val typeName: String get() = "color_ratio"
    }

    data class LumaBand(
        override val roi: VisionRoi,
        val minLuma: Float,
        val maxLuma: Float,
        val minRatio: Float,
        val maxRatio: Float
    ) : VisionPrimitive {
        override val typeName: String get() = "luma_band"
    }

    data class PillStack(
        override val roi: VisionRoi,
        val minLuma: Float,
        val maxLuma: Float,
        val minPills: Int,
        val maxPills: Int,
        val minRowWidthRatio: Float
    ) : VisionPrimitive {
        override val typeName: String get() = "pill_stack"
    }
}

data class VisionMatchBlock(
    val all: List<VisionPrimitive> = emptyList(),
    val any: List<VisionPrimitive> = emptyList(),
    val none: List<VisionPrimitive> = emptyList()
)

data class VisionSequenceStep(
    val anchor: String?,
    val x: Float?,
    val y: Float?,
    val delayMs: Long
)

data class VisionAction(
    val type: VisionActionType,
    val anchor: String?,
    val x: Float?,
    val y: Float?,
    val steps: List<VisionSequenceStep>
)

data class VisionGuard(
    val confirmFrames: Int = 2,
    val cooldownMs: Long = 260L,
    val maxBurst: Int = 1,
    val requireQuietTouch: Boolean = true
)

data class VisionExcludeRule(
    val id: String,
    val description: String,
    val match: VisionMatchBlock
)

data class VisionRule(
    val id: String,
    val priority: Int,
    val scene: VisionSceneKind,
    val match: VisionMatchBlock,
    val action: VisionAction,
    val guard: VisionGuard
)

data class VisionPack(
    val schemaVersion: Int,
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val draft: Boolean,
    val description: String,
    val packages: List<String>,
    val coordinateMode: VisionCoordinateMode,
    val anchors: Map<String, VisionAnchor>,
    val excludeWhen: List<VisionExcludeRule>,
    val rules: List<VisionRule>
) {
    fun allRois(): List<VisionRoi> = buildList {
        excludeWhen.forEach { ex -> addMatchRois(ex.match, this) }
        rules.forEach { r -> addMatchRois(r.match, this) }
    }

    fun referencedPatchFiles(): Set<String> = buildSet {
        fun collect(block: VisionMatchBlock) {
            (block.all + block.any + block.none).forEach { p ->
                if (p is VisionPrimitive.PatchRgb && !p.patchFile.isNullOrBlank()) {
                    add(p.patchFile)
                }
            }
        }
        excludeWhen.forEach { collect(it.match) }
        rules.forEach { collect(it.match) }
    }

    private fun addMatchRois(block: VisionMatchBlock, out: MutableList<VisionRoi>) {
        block.all.forEach { out.add(it.roi) }
        block.any.forEach { out.add(it.roi) }
        block.none.forEach { out.add(it.roi) }
    }
}

data class VisionPackValidationResult(
    val pack: VisionPack?,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val ok: Boolean get() = pack != null && errors.isEmpty()
}

data class VisionPixelRect(
    val x0: Int,
    val y0: Int,
    val x1: Int,
    val y1: Int
) {
    val width: Int get() = (x1 - x0 + 1).coerceAtLeast(1)
    val height: Int get() = (y1 - y0 + 1).coerceAtLeast(1)
}

data class VisionBandSpan(
    val frameWidth: Int,
    val frameHeight: Int,
    val yMin: Int,
    val yMax: Int,
    val bandStartByte: Long,
    val bandEndByte: Long
) {
    val strideBytes: Int get() = frameWidth * 4
    val bandBytes: Int get() = (bandEndByte - bandStartByte).toInt().coerceAtLeast(0)
}

object VisionPackCodec {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_JSON_BYTES = 256 * 1024
    const val MAX_ZIP_BYTES = 2 * 1024 * 1024
    const val MAX_UNCOMPRESSED_BYTES = 4 * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 32
    const val MAX_RULES = 24
    const val MAX_EXCLUDES = 12
    const val MAX_ANCHORS = 16
    const val MAX_PACKAGES = 8
    const val MAX_SEQUENCE_STEPS = 8
    const val MAX_PRIMITIVES_PER_BLOCK = 8

    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9_-]{1,47}$")
    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private val PATCH_FILE_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}\\.png$")
    private val HEX_SIG_REGEX = Regex("^[0-9a-fA-F]{1152}$")

    fun isSafePatchFileName(raw: String): Boolean =
        PATCH_FILE_REGEX.matches(raw) && !raw.contains("..")

    fun isValidPackId(raw: String): Boolean = ID_REGEX.matches(raw)

    fun isValidPackageName(raw: String): Boolean = PACKAGE_REGEX.matches(raw)

    fun parseAndValidate(rawJson: String): VisionPackValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES) {
            return VisionPackValidationResult(null, listOf("Ukuran rules.json melebihi batas 256 KB."))
        }
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return VisionPackValidationResult(null, listOf("Format JSON tidak valid: ${it.message}"))
        }

        val schemaVersion = root.optInt("schema_version", -1)
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            errors.add("schema_version harus bernilai $SUPPORTED_SCHEMA_VERSION (ditemukan: $schemaVersion).")
        }

        val id = root.optString("id", "").trim()
        if (!isValidPackId(id)) {
            errors.add("id tidak valid ('$id'). Gunakan huruf kecil, angka, '_' atau '-', panjang 2–48.")
        }

        val name = root.optString("name", "").trim()
        if (name.length !in 2..64) {
            errors.add("name harus 2–64 karakter.")
        }

        val author = root.optString("author", "Community").trim().ifBlank { "Community" }.take(48)
        val version = root.optString("version", "").trim()
        if (version.length !in 1..24) {
            errors.add("version harus 1–24 karakter.")
        }

        val draft = root.optBoolean("draft", false)
        val description = root.optString("description", "").trim().take(280)

        val packages = mutableListOf<String>()
        val pkgArr = root.optJSONArray("packages")
        if (pkgArr == null || pkgArr.length() == 0) {
            errors.add("packages wajib diisi minimal 1 package name Android.")
        } else if (pkgArr.length() > MAX_PACKAGES) {
            errors.add("packages maksimal $MAX_PACKAGES entri.")
        } else {
            for (i in 0 until pkgArr.length()) {
                val p = pkgArr.optString(i, "").trim()
                if (!isValidPackageName(p)) {
                    errors.add("packages[$i] tidak valid: '$p'.")
                } else if (packages.none { it.equals(p, ignoreCase = true) }) {
                    packages.add(p)
                }
            }
        }

        val coordMode = VisionCoordinateMode.fromWire(root.optString("coordinate_mode", ""))
        if (coordMode == null) {
            errors.add("coordinate_mode harus 'ratio_landscape' atau 'safe_16_9'.")
        }

        // Anchors
        val anchors = linkedMapOf<String, VisionAnchor>()
        root.optJSONObject("anchors")?.let { ancObj ->
            val keys = ancObj.keys().asSequence().toList()
            if (keys.size > MAX_ANCHORS) {
                errors.add("anchors maksimal $MAX_ANCHORS titik.")
            } else {
                keys.forEach { key ->
                    val pt = ancObj.optJSONObject(key)
                    val x = pt?.optDouble("x", Double.NaN)?.toFloat() ?: Float.NaN
                    val y = pt?.optDouble("y", Double.NaN)?.toFloat() ?: Float.NaN
                    if (key.isBlank() || key.length > 32 || x !in 0f..1f || y !in 0f..1f) {
                        errors.add("anchor '$key' tidak valid (x/y harus 0.0–1.0).")
                    } else {
                        anchors[key] = VisionAnchor(x, y)
                    }
                }
            }
        }

        // Exclude rules
        val excludes = mutableListOf<VisionExcludeRule>()
        root.optJSONArray("exclude_when")?.let { exArr ->
            if (exArr.length() > MAX_EXCLUDES) {
                errors.add("exclude_when maksimal $MAX_EXCLUDES aturan.")
            } else {
                for (i in 0 until exArr.length()) {
                    val obj = exArr.optJSONObject(i)
                    if (obj == null) {
                        errors.add("exclude_when[$i] bukan objek.")
                        continue
                    }
                    val exId = obj.optString("id", "").trim()
                    if (exId.isBlank() || exId.length > 48) {
                        errors.add("exclude_when[$i].id tidak valid.")
                        continue
                    }
                    val matchObj = obj.optJSONObject("match")
                    val match = parseMatchBlock(matchObj, "exclude_when[$i].match", errors)
                    if (match != null) {
                        excludes.add(
                            VisionExcludeRule(
                                id = exId,
                                description = obj.optString("description", "").trim().take(120),
                                match = match
                            )
                        )
                    }
                }
            }
        }
        if (excludes.isEmpty()) {
            warnings.add("exclude_when kosong — disarankan menambah aturan layar loading atau HUD non-dialog.")
        }

        // Detection rules
        val rules = mutableListOf<VisionRule>()
        val rulesArr = root.optJSONArray("rules")
        if (rulesArr == null || rulesArr.length() == 0) {
            errors.add("rules wajib diisi minimal 1 aturan.")
        } else if (rulesArr.length() > MAX_RULES) {
            errors.add("rules maksimal $MAX_RULES aturan.")
        } else {
            val seenIds = mutableSetOf<String>()
            for (i in 0 until rulesArr.length()) {
                val obj = rulesArr.optJSONObject(i)
                if (obj == null) {
                    errors.add("rules[$i] bukan objek.")
                    continue
                }
                val path = "rules[$i]"
                val rId = obj.optString("id", "").trim()
                if (rId.isBlank() || rId.length > 48 || !seenIds.add(rId)) {
                    errors.add("$path.id tidak valid atau duplikat ('$rId').")
                }
                val priority = obj.optInt("priority", -1)
                if (priority !in 0..1000) {
                    errors.add("$path.priority harus 0–1000.")
                }
                val scene = VisionSceneKind.fromWire(obj.optString("scene", ""))
                if (scene == null) {
                    errors.add("$path.scene tidak dikenal.")
                }
                val match = parseMatchBlock(obj.optJSONObject("match"), "$path.match", errors)
                val action = parseAction(obj.optJSONObject("action"), anchors, "$path.action", errors)
                val guard = parseGuard(obj.optJSONObject("guard"), "$path.guard", errors)
                if (scene != null && match != null && action != null && guard != null && rId.isNotBlank() && priority in 0..1000) {
                    rules.add(VisionRule(rId, priority, scene, match, action, guard))
                }
            }
        }

        if (errors.isNotEmpty() || coordMode == null) {
            return VisionPackValidationResult(null, errors, warnings)
        }
        val sortedRules = rules.sortedByDescending { it.priority }
        val pack = VisionPack(
            schemaVersion = schemaVersion,
            id = id,
            name = name,
            author = author,
            version = version,
            draft = draft,
            description = description,
            packages = packages,
            coordinateMode = coordMode,
            anchors = anchors,
            excludeWhen = excludes,
            rules = sortedRules
        )
        return VisionPackValidationResult(pack, emptyList(), warnings)
    }

    private fun parseMatchBlock(
        obj: JSONObject?,
        path: String,
        errors: MutableList<String>
    ): VisionMatchBlock? {
        if (obj == null) {
            errors.add("$path wajib berupa objek match.")
            return null
        }
        val all = parsePrimitiveList(obj.optJSONArray("all"), "$path.all", errors)
        val any = parsePrimitiveList(obj.optJSONArray("any"), "$path.any", errors)
        val none = parsePrimitiveList(obj.optJSONArray("none"), "$path.none", errors)
        if (all.isEmpty() && any.isEmpty() && none.isEmpty()) {
            errors.add("$path minimal memiliki 1 primitif di all, any, atau none.")
            return null
        }
        return VisionMatchBlock(all, any, none)
    }

    private fun parsePrimitiveList(
        arr: JSONArray?,
        path: String,
        errors: MutableList<String>
    ): List<VisionPrimitive> {
        if (arr == null) return emptyList()
        if (arr.length() > MAX_PRIMITIVES_PER_BLOCK) {
            errors.add("$path maksimal $MAX_PRIMITIVES_PER_BLOCK primitif.")
            return emptyList()
        }
        val out = mutableListOf<VisionPrimitive>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            if (obj == null) {
                errors.add("$path[$i] bukan objek primitif.")
                continue
            }
            val pPath = "$path[$i]"
            val roi = parseRoi(obj.optJSONObject("roi"), "$pPath.roi", errors) ?: continue
            when (val type = obj.optString("type", "").trim().lowercase()) {
                "patch_rgb" -> {
                    val patchFile = obj.optString("patch_file", "").trim().ifBlank { null }
                    val sigHex = obj.optString("signature_hex", "").trim().lowercase().ifBlank { null }
                    if (patchFile == null && sigHex == null) {
                        errors.add("$pPath wajib mengisi patch_file atau signature_hex.")
                        continue
                    }
                    if (patchFile != null && !isSafePatchFileName(patchFile)) {
                        errors.add("$pPath.patch_file tidak aman/valid: '$patchFile'.")
                        continue
                    }
                    if (sigHex != null && !HEX_SIG_REGEX.matches(sigHex)) {
                        errors.add("$pPath.signature_hex harus tepat 1152 karakter hex.")
                        continue
                    }
                    val sim = obj.optInt("similarity_min", 85).coerceIn(50, 99)
                    out.add(VisionPrimitive.PatchRgb(roi, patchFile, sigHex, sim))
                }
                "color_ratio" -> {
                    val minR = obj.optInt("min_r", 0)
                    val maxR = obj.optInt("max_r", 255)
                    val minG = obj.optInt("min_g", 0)
                    val maxG = obj.optInt("max_g", 255)
                    val minB = obj.optInt("min_b", 0)
                    val maxB = obj.optInt("max_b", 255)
                    val minRatio = obj.optDouble("min_ratio", Double.NaN).toFloat()
                    val maxRatio = obj.optDouble("max_ratio", 1.0).toFloat()
                    if (minR !in 0..255 || maxR !in minR..255 ||
                        minG !in 0..255 || maxG !in minG..255 ||
                        minB !in 0..255 || maxB !in minB..255 ||
                        minRatio !in 0f..1f || maxRatio !in minRatio..1f
                    ) {
                        errors.add("$pPath rentang RGB atau min_ratio/max_ratio tidak valid.")
                        continue
                    }
                    out.add(VisionPrimitive.ColorRatio(roi, minR, maxR, minG, maxG, minB, maxB, minRatio, maxRatio))
                }
                "luma_band" -> {
                    val minL = obj.optDouble("min_luma", Double.NaN).toFloat()
                    val maxL = obj.optDouble("max_luma", Double.NaN).toFloat()
                    val minRatio = obj.optDouble("min_ratio", Double.NaN).toFloat()
                    val maxRatio = obj.optDouble("max_ratio", 1.0).toFloat()
                    if (minL !in 0f..1f || maxL !in minL..1f || minRatio !in 0f..1f || maxRatio !in minRatio..1f) {
                        errors.add("$pPath rentang luma_band tidak valid.")
                        continue
                    }
                    out.add(VisionPrimitive.LumaBand(roi, minL, maxL, minRatio, maxRatio))
                }
                "pill_stack" -> {
                    val minL = obj.optDouble("min_luma", 0.12).toFloat()
                    val maxL = obj.optDouble("max_luma", 0.48).toFloat()
                    val minPills = obj.optInt("min_pills", -1)
                    val maxPills = obj.optInt("max_pills", 8)
                    val minWidth = obj.optDouble("min_row_width_ratio", 0.45).toFloat()
                    if (minL !in 0f..1f || maxL !in minL..1f ||
                        minPills !in 1..8 || maxPills !in minPills..10 || minWidth !in 0.15f..1f
                    ) {
                        errors.add("$pPath parameter pill_stack tidak valid.")
                        continue
                    }
                    out.add(VisionPrimitive.PillStack(roi, minL, maxL, minPills, maxPills, minWidth))
                }
                else -> errors.add("$pPath.type tidak didukung: '$type'.")
            }
        }
        return out
    }

    private fun parseRoi(obj: JSONObject?, path: String, errors: MutableList<String>): VisionRoi? {
        if (obj == null) {
            errors.add("$path wajib diisi.")
            return null
        }
        val x = obj.optDouble("x", Double.NaN).toFloat()
        val y = obj.optDouble("y", Double.NaN).toFloat()
        val w = obj.optDouble("w", Double.NaN).toFloat()
        val h = obj.optDouble("h", Double.NaN).toFloat()
        if (x !in 0f..1f || y !in 0f..1f || w <= 0f || w > 1f || h <= 0f || h > 1f) {
            errors.add("$path tidak valid (x/y 0–1, w/h >0–1).")
            return null
        }
        return VisionRoi(x, y, min(w, 1f - x).coerceAtLeast(0.005f), min(h, 1f - y).coerceAtLeast(0.005f))
    }

    private fun parseAction(
        obj: JSONObject?,
        anchors: Map<String, VisionAnchor>,
        path: String,
        errors: MutableList<String>
    ): VisionAction? {
        if (obj == null) {
            errors.add("$path wajib diisi.")
            return null
        }
        val type = VisionActionType.fromWire(obj.optString("type", ""))
        if (type == null) {
            errors.add("$path.type harus 'tap', 'tap_sequence', atau 'block'.")
            return null
        }
        return when (type) {
            VisionActionType.BLOCK -> VisionAction(type, null, null, null, emptyList())
            VisionActionType.TAP -> {
                val anchor = obj.optString("anchor", "").trim().ifBlank { null }
                val x = if (obj.has("x")) obj.optDouble("x", Double.NaN).toFloat() else null
                val y = if (obj.has("y")) obj.optDouble("y", Double.NaN).toFloat() else null
                if (anchor != null && !anchors.containsKey(anchor)) {
                    errors.add("$path.anchor '$anchor' tidak ditemukan di anchors.")
                    null
                } else if (anchor == null && (x == null || y == null || x !in 0f..1f || y !in 0f..1f)) {
                    errors.add("$path wajib mengisi anchor valid atau koordinat x/y (0–1).")
                    null
                } else {
                    VisionAction(type, anchor, x, y, emptyList())
                }
            }
            VisionActionType.TAP_SEQUENCE -> {
                val stepsArr = obj.optJSONArray("steps")
                if (stepsArr == null || stepsArr.length() == 0 || stepsArr.length() > MAX_SEQUENCE_STEPS) {
                    errors.add("$path.steps wajib berisi 1–$MAX_SEQUENCE_STEPS langkah.")
                    return null
                }
                val steps = mutableListOf<VisionSequenceStep>()
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optJSONObject(i)
                    if (s == null) {
                        errors.add("$path.steps[$i] bukan objek.")
                        continue
                    }
                    val a = s.optString("anchor", "").trim().ifBlank { null }
                    val sx = if (s.has("x")) s.optDouble("x", Double.NaN).toFloat() else null
                    val sy = if (s.has("y")) s.optDouble("y", Double.NaN).toFloat() else null
                    val d = s.optLong("delay_ms", 250L).coerceIn(0L, 5000L)
                    if (a != null && !anchors.containsKey(a)) {
                        errors.add("$path.steps[$i].anchor '$a' tidak ditemukan.")
                    } else if (a == null && (sx == null || sy == null || sx !in 0f..1f || sy !in 0f..1f)) {
                        errors.add("$path.steps[$i] wajib memiliki anchor atau x/y.")
                    } else {
                        steps.add(VisionSequenceStep(a, sx, sy, d))
                    }
                }
                if (steps.isEmpty()) null else VisionAction(type, null, null, null, steps)
            }
        }
    }

    private fun parseGuard(obj: JSONObject?, path: String, errors: MutableList<String>): VisionGuard? {
        if (obj == null) return VisionGuard()
        val confirm = obj.optInt("confirm_frames", 2)
        val cooldown = obj.optLong("cooldown_ms", 260L)
        val burst = obj.optInt("max_burst", 1)
        val quiet = obj.optBoolean("require_quiet_touch", true)
        if (confirm !in 1..5 || cooldown !in 80L..5000L || burst !in 1..8) {
            errors.add("$path batas guard tidak valid (confirm 1–5, cooldown 80–5000, max_burst 1–8).")
            return null
        }
        return VisionGuard(confirm, cooldown, burst, quiet)
    }

    fun resolvePointPx(
        nx: Float,
        ny: Float,
        frameWidth: Int,
        frameHeight: Int,
        mode: VisionCoordinateMode
    ): Pair<Int, Int> {
        val w = max(frameWidth, frameHeight).coerceAtLeast(320)
        val h = min(frameWidth, frameHeight).coerceAtLeast(240)
        val cx = nx.coerceIn(0f, 1f)
        val cy = ny.coerceIn(0f, 1f)
        return when (mode) {
            VisionCoordinateMode.RATIO_LANDSCAPE -> {
                (cx * (w - 1)).roundToInt().coerceIn(0, w - 1) to
                    (cy * (h - 1)).roundToInt().coerceIn(0, h - 1)
            }
            VisionCoordinateMode.SAFE_16_9 -> {
                val targetAspect = 16f / 9f
                val actualAspect = w.toFloat() / h.toFloat()
                if (actualAspect >= targetAspect) {
                    val safeW = h.toFloat() * targetAspect
                    val offX = (w.toFloat() - safeW) / 2f
                    (offX + cx * (safeW - 1f)).roundToInt().coerceIn(0, w - 1) to
                        (cy * (h - 1)).roundToInt().coerceIn(0, h - 1)
                } else {
                    val safeH = w.toFloat() / targetAspect
                    val offY = (h.toFloat() - safeH) / 2f
                    (cx * (w - 1)).roundToInt().coerceIn(0, w - 1) to
                        (offY + cy * (safeH - 1f)).roundToInt().coerceIn(0, h - 1)
                }
            }
        }
    }

    fun resolveRoiPx(
        roi: VisionRoi,
        frameWidth: Int,
        frameHeight: Int,
        mode: VisionCoordinateMode
    ): VisionPixelRect {
        val p0 = resolvePointPx(roi.x, roi.y, frameWidth, frameHeight, mode)
        val p1 = resolvePointPx((roi.x + roi.w).coerceAtMost(1f), (roi.y + roi.h).coerceAtMost(1f), frameWidth, frameHeight, mode)
        return VisionPixelRect(
            x0 = min(p0.first, p1.first),
            y0 = min(p0.second, p1.second),
            x1 = max(p0.first, p1.first),
            y1 = max(p0.second, p1.second)
        )
    }

    fun calculateCombinedBandSpan(
        frameWidth: Int,
        frameHeight: Int,
        rois: List<VisionRoi>,
        mode: VisionCoordinateMode
    ): VisionBandSpan {
        val w = frameWidth.coerceAtLeast(320)
        val h = frameHeight.coerceAtLeast(240)
        if (rois.isEmpty()) {
            return VisionBandSpan(w, h, 0, 0, 16L, 16L + w.toLong() * 4L)
        }
        var yMin = h - 1
        var yMax = 0
        rois.forEach { r ->
            val rect = resolveRoiPx(r, w, h, mode)
            if (rect.y0 < yMin) yMin = rect.y0
            if (rect.y1 > yMax) yMax = rect.y1
        }
        yMin = yMin.coerceIn(0, h - 1)
        yMax = yMax.coerceIn(yMin, h - 1)
        return VisionBandSpan(
            frameWidth = w,
            frameHeight = h,
            yMin = yMin,
            yMax = yMax,
            bandStartByte = 16L + yMin.toLong() * w.toLong() * 4L,
            bandEndByte = 16L + (yMax.toLong() + 1L) * w.toLong() * 4L
        )
    }

    fun resolveActionTargetsPx(
        pack: VisionPack,
        action: VisionAction,
        frameWidth: Int,
        frameHeight: Int
    ): List<Pair<Pair<Int, Int>, Long>> = when (action.type) {
        VisionActionType.BLOCK -> emptyList()
        VisionActionType.TAP -> {
            val pt = resolvePointRatio(pack, action.anchor, action.x, action.y) ?: return emptyList()
            listOf(resolvePointPx(pt.first, pt.second, frameWidth, frameHeight, pack.coordinateMode) to 0L)
        }
        VisionActionType.TAP_SEQUENCE -> action.steps.mapNotNull { step ->
            val pt = resolvePointRatio(pack, step.anchor, step.x, step.y) ?: return@mapNotNull null
            resolvePointPx(pt.first, pt.second, frameWidth, frameHeight, pack.coordinateMode) to step.delayMs
        }
    }

    private fun resolvePointRatio(
        pack: VisionPack,
        anchor: String?,
        x: Float?,
        y: Float?
    ): Pair<Float, Float>? = if (anchor != null) {
        pack.anchors[anchor]?.let { it.x to it.y }
    } else if (x != null && y != null) {
        x to y
    } else {
        null
    }
}
