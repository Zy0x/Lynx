package com.noir.lynx.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Safe codec, inference helpers, import/export parser, and atomic local library store
 * for custom Game Unlocker device profiles.
 *
 * Field length caps strictly mirror native/lynx_unlock/lynx_unlock.cpp UnlockRule struct sizes:
 * - identity fields: char[64] -> 63 chars
 * - fingerprint:     char[192] -> 191 chars
 * - gpu_renderer:    char[96] -> 95 chars
 *
 * Note: ro.hardware.egl and Build.VERSION.SDK_INT / RELEASE are intentionally unsupported
 * to prevent GPU HAL load failures and app/API crashes.
 */
internal object LynxCustomPresetCodec {
    const val MAX_FIELD_LEN = 63
    const val MAX_FINGERPRINT_LEN = 191
    const val MAX_GPU_SPEC_LEN = 95
    const val MAX_LABEL_LEN = 48
    const val MAX_IMPORT_BYTES = 4096
    const val EXPORT_FORMAT_VERSION = "lynx_custom_preset_v1"

    private const val LIBRARY_FILE_NAME = "custom_unlock_presets.json"
    private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,40}$")

    fun sanitizeField(raw: String, maxLen: Int = MAX_FIELD_LEN): String {
        val sb = StringBuilder(raw.length.coerceAtMost(maxLen))
        for (ch in raw) {
            if (ch == '|' || ch == '\r' || ch == '\n' || ch == '\t') {
                sb.append('_')
            } else if (ch.code >= 0x20 && ch.code != 0x7F) {
                sb.append(ch)
            }
            if (sb.length >= maxLen) break
        }
        return sb.toString().trim().replace("LYNX_UNLOCK_EOF", "LYNX_EOF").take(maxLen)
    }

    fun inferSocManufacturer(socModel: String, board: String = "", hardware: String = ""): String {
        val combined = "$socModel $board $hardware".lowercase()
        return when {
            combined.contains("mt6") || combined.contains("mt8") || combined.contains("mt9") ||
                combined.contains("dimensity") || combined.contains("helio") ||
                Regex("\\bmt\\d+").containsMatchIn(combined) -> "MediaTek"
            combined.contains("exynos") || combined.contains("s5e") -> "Samsung"
            combined.contains("tensor") || combined.contains("zuma") ||
                Regex("\\bgs\\d+").containsMatchIn(combined) -> "Google"
            combined.contains("kirin") || combined.contains("hi36") || combined.contains("hi62") -> "HiSilicon"
            combined.contains("unisoc") || combined.contains("ums") || combined.contains("spreadtrum") -> "UNISOC"
            Regex("\\b(sm|sdm|msm)\\d+").containsMatchIn(combined) ||
                combined.contains("qcom") || combined.contains("pineapple") ||
                combined.contains("kalama") || combined.contains("taro") ||
                combined.contains("kona") || Regex("\\bsun\\b").containsMatchIn(combined) -> "Qualcomm"
            else -> ""
        }
    }

    fun inferHardware(socManufacturer: String, socModel: String, board: String): String {
        val sm = socManufacturer.lowercase()
        val socLower = socModel.trim().lowercase()
        val boardLower = board.trim().lowercase()
        return when {
            sm.contains("mediatek") || socLower.startsWith("mt") || boardLower.startsWith("mt") -> {
                when {
                    boardLower.startsWith("mt") -> boardLower
                    socLower.startsWith("mt") -> socLower
                    else -> "mt6989"
                }
            }
            sm.contains("samsung") || socLower.contains("exynos") || boardLower.contains("s5e") -> {
                boardLower.ifBlank { socLower.ifBlank { "exynos" } }
            }
            sm.contains("google") || socLower.contains("tensor") -> {
                boardLower.ifBlank { socLower.ifBlank { "zuma" } }
            }
            sm.contains("qualcomm") || socLower.startsWith("sm") || socLower.startsWith("sdm") ||
                socLower.startsWith("msm") -> "qcom"
            else -> boardLower
        }
    }

    fun detectHardwareSocMismatch(socManufacturer: String, socModel: String, hardware: String): Boolean {
        val hw = hardware.trim().lowercase()
        if (hw.isBlank()) return false
        val inferredVendor = socManufacturer.trim().ifBlank { inferSocManufacturer(socModel) }.lowercase()
        if (inferredVendor.isBlank()) return false
        val hwIsQcom = hw == "qcom" || hw.startsWith("sm") || hw.startsWith("sdm") || hw.startsWith("msm")
        val hwIsMtk = hw.startsWith("mt") || hw.contains("mediatek")
        val hwIsExynos = hw.contains("exynos") || hw.startsWith("s5e")
        return when {
            inferredVendor.contains("mediatek") && (hwIsQcom || hwIsExynos) -> true
            inferredVendor.contains("qualcomm") && (hwIsMtk || hwIsExynos) -> true
            inferredVendor.contains("samsung") && (hwIsQcom || hwIsMtk) -> true
            else -> false
        }
    }

    fun splitGpuSpec(spec: String): Pair<String, String> {
        val clean = sanitizeField(spec, MAX_GPU_SPEC_LEN)
        if (clean.isBlank()) return "" to ""
        val idx = clean.indexOf("::")
        return if (idx >= 0) {
            clean.substring(0, idx).trim() to clean.substring(idx + 2).trim()
        } else {
            val lower = clean.lowercase()
            val guessedVendor = when {
                lower.contains("mali") || lower.contains("immortalis") -> "ARM"
                lower.contains("adreno") -> "Qualcomm"
                lower.contains("xclipse") -> "Samsung"
                lower.contains("powervr") -> "Imagination"
                else -> ""
            }
            guessedVendor to clean
        }
    }

    fun joinGpuSpec(vendor: String, renderer: String): String {
        val cleanRenderer = sanitizeField(renderer, MAX_GPU_SPEC_LEN)
        if (cleanRenderer.isBlank()) return ""
        val cleanVendor = sanitizeField(vendor, 32)
        if (cleanVendor.isBlank()) {
            val (guessedVendor, parsedRenderer) = splitGpuSpec(cleanRenderer)
            return if (guessedVendor.isNotBlank()) {
                sanitizeField("$guessedVendor::$parsedRenderer", MAX_GPU_SPEC_LEN)
            } else {
                parsedRenderer
            }
        }
        val (_, strippedRenderer) = splitGpuSpec(cleanRenderer)
        return sanitizeField("$cleanVendor::$strippedRenderer", MAX_GPU_SPEC_LEN)
    }

    fun buildDefaultFingerprint(brand: String, product: String, device: String): String {
        val b = sanitizeField(brand, 24).ifBlank { "generic" }
        val p = sanitizeField(product, 32).ifBlank { "device" }
        val d = sanitizeField(device, 32).ifBlank { p }
        return sanitizeField("$b/$p/$d:14/UKQ1.230917.001/1:user/release-keys", MAX_FINGERPRINT_LEN)
    }

    fun isValidFingerprintFormat(fp: String): Boolean {
        if (fp.isBlank()) return true
        if (fp.length > MAX_FINGERPRINT_LEN) return false
        return fp.count { it == '/' } >= 4 && fp.contains(':')
    }

    fun fromBuiltInPreset(preset: GameUnlockPreset): CustomUnlockPreset = CustomUnlockPreset(
        id = sanitizeField(preset.id, 32),
        label = sanitizeField(preset.label, MAX_LABEL_LEN),
        manufacturer = sanitizeField(preset.manufacturer),
        brand = sanitizeField(preset.brand),
        model = sanitizeField(preset.model),
        device = sanitizeField(preset.device),
        product = sanitizeField(preset.product),
        board = sanitizeField(preset.board),
        hardware = sanitizeField(preset.hardware),
        socManufacturer = sanitizeField(preset.socManufacturer),
        socModel = sanitizeField(preset.socModel),
        fingerprint = sanitizeField(preset.fingerprint, MAX_FINGERPRINT_LEN),
        gpuVendor = sanitizeField(preset.gpuVendor, 32),
        gpuRenderer = sanitizeField(preset.gpuRenderer)
    )

    fun fromRule(rule: PerAppGraphicsRule, id: String, label: String, nowMs: Long = System.currentTimeMillis()): CustomUnlockPreset {
        val (gpuVendor, gpuRenderer) = splitGpuSpec(rule.customGpuRenderer)
        val cleanId = id.trim().takeIf { SAFE_ID_REGEX.matches(it) } ?: "usr_$nowMs"
        return CustomUnlockPreset(
            id = cleanId,
            label = sanitizeField(label.ifBlank { rule.customModel }, MAX_LABEL_LEN),
            manufacturer = sanitizeField(rule.customManufacturer),
            brand = sanitizeField(rule.customBrand),
            model = sanitizeField(rule.customModel),
            device = sanitizeField(rule.customDevice),
            product = sanitizeField(rule.customProduct),
            board = sanitizeField(rule.customBoard),
            hardware = sanitizeField(rule.customHardware),
            socManufacturer = sanitizeField(rule.customSocManufacturer),
            socModel = sanitizeField(rule.customSocModel),
            fingerprint = sanitizeField(rule.customFingerprint, MAX_FINGERPRINT_LEN),
            gpuVendor = sanitizeField(gpuVendor, 32),
            gpuRenderer = sanitizeField(gpuRenderer),
            updatedAtMs = nowMs
        )
    }

    fun applyToRule(rule: PerAppGraphicsRule, preset: CustomUnlockPreset): PerAppGraphicsRule {
        val gpuSpec = joinGpuSpec(preset.gpuVendor, preset.gpuRenderer)
        return rule.copy(
            fpsUnlockPreset = "custom",
            customManufacturer = sanitizeField(preset.manufacturer),
            customBrand = sanitizeField(preset.brand),
            customModel = sanitizeField(preset.model),
            customDevice = sanitizeField(preset.device),
            customProduct = sanitizeField(preset.product),
            customBoard = sanitizeField(preset.board),
            customHardware = sanitizeField(preset.hardware),
            customSocManufacturer = sanitizeField(preset.socManufacturer),
            customSocModel = sanitizeField(preset.socModel),
            customFingerprint = sanitizeField(preset.fingerprint, MAX_FINGERPRINT_LEN),
            customGpuRenderer = gpuSpec
        )
    }

    fun exportAsJson(preset: CustomUnlockPreset): String {
        val obj = JSONObject()
        obj.put("format", EXPORT_FORMAT_VERSION)
        obj.put("label", sanitizeField(preset.label.ifBlank { preset.model }, MAX_LABEL_LEN))
        obj.put("manufacturer", sanitizeField(preset.manufacturer))
        obj.put("brand", sanitizeField(preset.brand))
        obj.put("model", sanitizeField(preset.model))
        obj.put("device", sanitizeField(preset.device))
        obj.put("product", sanitizeField(preset.product))
        obj.put("board", sanitizeField(preset.board))
        obj.put("hardware", sanitizeField(preset.hardware))
        obj.put("socManufacturer", sanitizeField(preset.socManufacturer))
        obj.put("socModel", sanitizeField(preset.socModel))
        obj.put("fingerprint", sanitizeField(preset.fingerprint, MAX_FINGERPRINT_LEN))
        obj.put("gpuVendor", sanitizeField(preset.gpuVendor, 32))
        obj.put("gpuRenderer", sanitizeField(preset.gpuRenderer))
        return obj.toString(2)
    }

    fun exportAsConfLine(preset: CustomUnlockPreset, packageName: String = "com.example.game"): String {
        val safePkg = packageName.trim().takeIf { Regex("^[A-Za-z0-9._-]+$").matches(it) } ?: "com.example.game"
        val manuf = sanitizeField(preset.manufacturer.ifBlank { preset.brand.ifBlank { "generic" } })
        val brand = sanitizeField(preset.brand.ifBlank { manuf })
        val model = sanitizeField(preset.model)
        val device = sanitizeField(preset.device.ifBlank { model })
        val product = sanitizeField(preset.product.ifBlank { device })
        val socModel = sanitizeField(preset.socModel)
        val socManuf = sanitizeField(
            preset.socManufacturer.ifBlank { inferSocManufacturer(socModel, preset.board, preset.hardware) }
        )
        val board = sanitizeField(
            preset.board.ifBlank { socModel.ifBlank { if (socManuf == "Qualcomm") "pineapple" else "" } }
        )
        val hw = sanitizeField(
            preset.hardware.ifBlank { inferHardware(socManuf, socModel, board) }
        )
        val fp = sanitizeField(
            preset.fingerprint.ifBlank { buildDefaultFingerprint(brand, product, device) },
            MAX_FINGERPRINT_LEN
        )
        val gpuSpec = joinGpuSpec(preset.gpuVendor, preset.gpuRenderer)
        val flags = if (gpuSpec.isNotBlank()) "15" else "11"
        return listOf(
            safePkg,
            "custom",
            manuf,
            brand,
            model,
            device,
            product,
            board,
            hw,
            socManuf,
            socModel,
            fp,
            flags,
            gpuSpec
        ).joinToString("|")
    }

    sealed class ImportResult {
        data class Success(val preset: CustomUnlockPreset) : ImportResult()
        data class Error(val messageId: String, val messageEn: String) : ImportResult()
    }

    fun parseImportedPayload(raw: String): ImportResult {
        if (raw.isBlank()) {
            return ImportResult.Error("Teks impor masih kosong.", "Import text is empty.")
        }
        if (raw.length > MAX_IMPORT_BYTES) {
            return ImportResult.Error(
                "Teks terlalu panjang (maks 4 KB).",
                "Payload is too large (max 4 KB)."
            )
        }
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{")) {
            parseJsonImport(trimmed)
        } else {
            parseConfLineImport(trimmed)
        }
    }

    private fun parseJsonImport(rawJson: String): ImportResult {
        return try {
            val obj = JSONObject(rawJson)
            val model = sanitizeField(obj.optString("model", ""))
            if (model.isBlank()) {
                return ImportResult.Error(
                    "Kolom 'model' wajib ada di JSON.",
                    "JSON must contain a non-empty 'model' field."
                )
            }
            val rawGpuRenderer = obj.optString("gpuRenderer", "")
            val rawGpuVendor = obj.optString("gpuVendor", "")
            val (parsedVendor, parsedRenderer) = if (rawGpuVendor.isBlank() && rawGpuRenderer.contains("::")) {
                splitGpuSpec(rawGpuRenderer)
            } else {
                sanitizeField(rawGpuVendor, 32) to sanitizeField(rawGpuRenderer.substringAfter("::", rawGpuRenderer))
            }
            ImportResult.Success(
                CustomUnlockPreset(
                    id = "usr_${System.currentTimeMillis()}",
                    label = sanitizeField(obj.optString("label", model).ifBlank { model }, MAX_LABEL_LEN),
                    manufacturer = sanitizeField(obj.optString("manufacturer", "")),
                    brand = sanitizeField(obj.optString("brand", "")),
                    model = model,
                    device = sanitizeField(obj.optString("device", "")),
                    product = sanitizeField(obj.optString("product", "")),
                    board = sanitizeField(obj.optString("board", "")),
                    hardware = sanitizeField(obj.optString("hardware", "")),
                    socManufacturer = sanitizeField(obj.optString("socManufacturer", "")),
                    socModel = sanitizeField(obj.optString("socModel", "")),
                    fingerprint = sanitizeField(obj.optString("fingerprint", ""), MAX_FINGERPRINT_LEN),
                    gpuVendor = parsedVendor,
                    gpuRenderer = parsedRenderer,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        } catch (_: Exception) {
            ImportResult.Error(
                "Format JSON tidak valid.",
                "Invalid JSON format."
            )
        }
    }

    private fun parseConfLineImport(rawText: String): ImportResult {
        val line = rawText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("#") }
            ?: return ImportResult.Error("Baris konfigurasi tidak ditemukan.", "No config line found.")

        val parts = line.split("|").map { it.trim() }
        // Accept full v3 (12-14 cols starting with pkg|preset|manuf|brand|model|...)
        // or legacy (7 cols: pkg|preset|manuf|brand|model|device|product)
        if (parts.size < 7) {
            return ImportResult.Error(
                "Format baris harus minimal 7 kolom dipisah '|'.",
                "Config line must have at least 7 '|'-separated columns."
            )
        }
        val model = sanitizeField(parts.getOrNull(4).orEmpty())
        if (model.isBlank()) {
            return ImportResult.Error(
                "Kolom model (kolom ke-5) tidak boleh kosong.",
                "Model field (column 5) cannot be empty."
            )
        }
        val labelRaw = parts.getOrNull(1).orEmpty().takeIf { it.isNotBlank() && it != "custom" } ?: model
        val (gpuVendor, gpuRenderer) = splitGpuSpec(parts.getOrNull(13).orEmpty())
        return ImportResult.Success(
            CustomUnlockPreset(
                id = "usr_${System.currentTimeMillis()}",
                label = sanitizeField(labelRaw, MAX_LABEL_LEN),
                manufacturer = sanitizeField(parts.getOrNull(2).orEmpty()),
                brand = sanitizeField(parts.getOrNull(3).orEmpty()),
                model = model,
                device = sanitizeField(parts.getOrNull(5).orEmpty()),
                product = sanitizeField(parts.getOrNull(6).orEmpty()),
                board = sanitizeField(parts.getOrNull(7).orEmpty()),
                hardware = sanitizeField(parts.getOrNull(8).orEmpty()),
                socManufacturer = sanitizeField(parts.getOrNull(9).orEmpty()),
                socModel = sanitizeField(parts.getOrNull(10).orEmpty()),
                fingerprint = sanitizeField(parts.getOrNull(11).orEmpty(), MAX_FINGERPRINT_LEN),
                gpuVendor = gpuVendor,
                gpuRenderer = gpuRenderer,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    fun encodeLibrary(presets: List<CustomUnlockPreset>): String {
        val arr = JSONArray()
        presets.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id.takeIf { SAFE_ID_REGEX.matches(it) } ?: "usr_${p.updatedAtMs}")
            obj.put("label", sanitizeField(p.label.ifBlank { p.model }, MAX_LABEL_LEN))
            obj.put("manufacturer", sanitizeField(p.manufacturer))
            obj.put("brand", sanitizeField(p.brand))
            obj.put("model", sanitizeField(p.model))
            obj.put("device", sanitizeField(p.device))
            obj.put("product", sanitizeField(p.product))
            obj.put("board", sanitizeField(p.board))
            obj.put("hardware", sanitizeField(p.hardware))
            obj.put("socManufacturer", sanitizeField(p.socManufacturer))
            obj.put("socModel", sanitizeField(p.socModel))
            obj.put("fingerprint", sanitizeField(p.fingerprint, MAX_FINGERPRINT_LEN))
            obj.put("gpuVendor", sanitizeField(p.gpuVendor, 32))
            obj.put("gpuRenderer", sanitizeField(p.gpuRenderer))
            obj.put("updatedAtMs", p.updatedAtMs)
            arr.put(obj)
        }
        return arr.toString(2)
    }

    fun decodeLibrary(raw: String): List<CustomUnlockPreset> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val model = sanitizeField(obj.optString("model", ""))
                    if (model.isBlank()) continue
                    val idRaw = obj.optString("id", "")
                    val ts = obj.optLong("updatedAtMs", 0L)
                    val safeId = idRaw.takeIf { SAFE_ID_REGEX.matches(it) } ?: "usr_${ts.takeIf { it > 0 } ?: i}"
                    add(
                        CustomUnlockPreset(
                            id = safeId,
                            label = sanitizeField(obj.optString("label", model).ifBlank { model }, MAX_LABEL_LEN),
                            manufacturer = sanitizeField(obj.optString("manufacturer", "")),
                            brand = sanitizeField(obj.optString("brand", "")),
                            model = model,
                            device = sanitizeField(obj.optString("device", "")),
                            product = sanitizeField(obj.optString("product", "")),
                            board = sanitizeField(obj.optString("board", "")),
                            hardware = sanitizeField(obj.optString("hardware", "")),
                            socManufacturer = sanitizeField(obj.optString("socManufacturer", "")),
                            socModel = sanitizeField(obj.optString("socModel", "")),
                            fingerprint = sanitizeField(obj.optString("fingerprint", ""), MAX_FINGERPRINT_LEN),
                            gpuVendor = sanitizeField(obj.optString("gpuVendor", ""), 32),
                            gpuRenderer = sanitizeField(obj.optString("gpuRenderer", "")),
                            updatedAtMs = ts
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadLibrary(context: Context): List<CustomUnlockPreset> {
        return try {
            val file = File(context.filesDir, LIBRARY_FILE_NAME)
            if (!file.exists()) emptyList() else decodeLibrary(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLibrary(context: Context, presets: List<CustomUnlockPreset>): Boolean {
        return try {
            val target = File(context.filesDir, LIBRARY_FILE_NAME)
            val tmp = File(context.filesDir, ".$LIBRARY_FILE_NAME.tmp")
            tmp.writeText(encodeLibrary(presets))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
