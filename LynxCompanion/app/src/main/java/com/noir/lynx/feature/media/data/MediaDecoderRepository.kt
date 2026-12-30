package com.noir.lynx.feature.media.data

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import com.noir.lynx.core.cache.SystemProbeCache
import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class RegisteredDecoder(
    val name: String,
    val mime: String,
    val kind: String,
    val isEncoder: Boolean = false,
    val maxSummary: String = ""
) {
    val api: String
        get() = when {
            name.startsWith("c2.", ignoreCase = true) -> "C2"
            name.startsWith("OMX.", ignoreCase = true) -> "OMX"
            else -> "OTHER"
        }

    val isHardware: Boolean
        get() = when {
            kind.equals("software", ignoreCase = true) -> false
            kind.equals("hardware", ignoreCase = true) -> true
            name.startsWith("OMX.google.", ignoreCase = true) -> false
            name.startsWith("c2.android.", ignoreCase = true) -> false
            name.startsWith("c2.", ignoreCase = true) && kind.equals("vendor", ignoreCase = true) -> true
            name.startsWith("OMX.", ignoreCase = true) && kind.equals("vendor", ignoreCase = true) -> true
            else -> kind.equals("vendor", ignoreCase = true)
        }
}

data class CodecFormatSummary(
    val label: String,
    val mime: String,
    val queryToken: String,
    val pathBadge: String,
    val detail: String,
    val isHw: Boolean,
    val hasC2Hw: Boolean,
    val hasOmxHw: Boolean
)

data class CodecPlan(
    val stackKind: String,
    val stackLabelId: String,
    val stackLabelEn: String,
    val recommendedMode: String?,
    val adviceTitleId: String,
    val adviceTitleEn: String,
    val adviceBodyId: String,
    val adviceBodyEn: String,
    val formats: List<CodecFormatSummary>,
    val hwCount: Int,
    val swCount: Int,
    val encoderCount: Int,
    val omxOnlyFormats: List<String>
)

data class MediaDecoderStatus(
    val available: Boolean = false,
    val configuredMode: String = "system",
    val applyOnBoot: Boolean = false,
    val sessionMode: String = "unmanaged",
    val pendingRestart: Boolean = false,
    val sessionPropertyVerified: Boolean = false,
    val supportedModes: Set<String> = setOf("system"),
    val activeDecoders: List<String> = emptyList(),
    val registeredDecoders: List<RegisteredDecoder> = emptyList(),
    val properties: Map<String, String> = emptyMap(),
    val isCodecAsymmetric: Boolean = false,
    val unavailableReason: String? = null
)

object MediaDecoderRepository {
    private val ENGINE get() = com.noir.lynx.data.LynxRepository.getLynxdPath()
    val modes = listOf("system", "omx_compat", "prefer_hardware", "prefer_software")

    private const val PREFS_NAME = "lynx_media_prefs"
    private const val KEY_STOCK_CCODEC_SAVED = "stock_ccodec_saved"
    private const val KEY_STOCK_CCODEC_VAL = "stock_ccodec_value"

    fun computeCodecPlan(catalog: List<RegisteredDecoder>): CodecPlan {
        val decs = catalog.filterNot { it.isEncoder }
        val encs = catalog.filter { it.isEncoder }
        val mainMimes = listOf(
            Triple("H.264", "video/avc", "avc"),
            Triple("H.265", "video/hevc", "hevc"),
            Triple("VP9", "video/x-vnd.on2.vp9", "vp9"),
            Triple("AV1", "video/av01", "av01")
        )
        val formats = mainMimes.map { (label, mime, token) ->
            val ms = decs.filter { it.mime.equals(mime, ignoreCase = true) }
            val c2Hw = ms.any { it.isHardware && it.api == "C2" }
            val omxHw = ms.any { it.isHardware && it.api == "OMX" }
            val pick = ms.firstOrNull { it.isHardware && it.api == "C2" }
                ?: ms.firstOrNull { it.isHardware }
                ?: ms.firstOrNull()
            if (ms.isEmpty()) {
                CodecFormatSummary(label, mime, token, "—", "", false, false, false)
            } else {
                val badge = when {
                    c2Hw && omxHw -> "C2 + OMX"
                    c2Hw -> "C2 · HW"
                    omxHw -> "OMX · HW"
                    else -> "SW"
                }
                CodecFormatSummary(
                    label = label,
                    mime = mime,
                    queryToken = token,
                    pathBadge = badge,
                    detail = pick?.maxSummary.orEmpty(),
                    isHw = c2Hw || omxHw,
                    hasC2Hw = c2Hw,
                    hasOmxHw = omxHw
                )
            }
        }
        val anyC2Hw = decs.any { it.isHardware && it.api == "C2" }
        val anyOmxHw = decs.any { it.isHardware && it.api == "OMX" }
        val omxOnly = formats.filter { it.hasOmxHw && !it.hasC2Hw }.map { it.label }

        val stackKind: String
        val labelId: String
        val labelEn: String
        val recMode: String?
        var adviceTitleId = ""
        var adviceTitleEn = ""
        var adviceBodyId = ""
        var adviceBodyEn = ""

        when {
            decs.isEmpty() -> {
                stackKind = "unknown"
                labelId = "Menunggu"
                labelEn = "Standby"
                recMode = null
            }
            anyC2Hw && anyOmxHw && omxOnly.isNotEmpty() -> {
                stackKind = "hybrid_mixed"
                labelId = "Campuran"
                labelEn = "Mixed"
                recMode = "prefer_hardware"
                adviceTitleId = "Dukungan Codec2 & OMX terbagi"
                adviceTitleEn = "Split Codec2 & OMX support"
                adviceBodyId = "${omxOnly.joinToString(", ")} hanya mendukung hardware di OMX, sedangkan format lain sudah ada di Codec2. Disarankan mode “Prioritas hardware” agar Codec2 tetap aktif."
                adviceBodyEn = "${omxOnly.joinToString(", ")} only supports hardware on OMX while other formats use Codec2. “Prefer hardware” keeps Codec2 active."
            }
            anyC2Hw && anyOmxHw -> {
                stackKind = "hybrid_dual"
                labelId = "Ganda"
                labelEn = "Dual HW"
                recMode = "system"
                adviceTitleId = "Ganda (C2 + OMX)"
                adviceTitleEn = "Dual HW (C2 + OMX)"
                adviceBodyId = "Kedua jalur mendukung hardware. Tetap gunakan mode “Bawaan sistem” kecuali pemutaran bermasalah."
                adviceBodyEn = "Both stacks support hardware decoding. Keep “System default” unless playback glitches."
            }
            anyOmxHw && !anyC2Hw -> {
                stackKind = "omx_only"
                labelId = "OMX HW"
                labelEn = "OMX HW"
                recMode = "omx_compat"
                adviceTitleId = "Hardware hanya di OMX"
                adviceTitleEn = "OMX-only hardware"
                adviceBodyId = "Decoder hardware hanya tersedia lewat OMX. Mode “Kompatibilitas OMX” lebih stabil dan hemat daya."
                adviceBodyEn = "Hardware decoding is only available via OMX. “OMX compatibility” is more stable and efficient."
            }
            anyC2Hw -> {
                stackKind = "c2_full"
                labelId = "Codec2 HW"
                labelEn = "Codec2 HW"
                recMode = "system"
            }
            else -> {
                stackKind = "sw_only"
                labelId = "Software"
                labelEn = "Software"
                recMode = "system"
            }
        }

        return CodecPlan(
            stackKind = stackKind,
            stackLabelId = labelId,
            stackLabelEn = labelEn,
            recommendedMode = recMode,
            adviceTitleId = adviceTitleId,
            adviceTitleEn = adviceTitleEn,
            adviceBodyId = adviceBodyId,
            adviceBodyEn = adviceBodyEn,
            formats = formats,
            hwCount = decs.count { it.isHardware },
            swCount = decs.count { !it.isHardware },
            encoderCount = encs.size,
            omxOnlyFormats = omxOnly
        )
    }

    private fun queryAndroidRegisteredCodecs(includeEncoders: Boolean = true): List<RegisteredDecoder> {
        return runCatching {
            SystemProbeCache.readAllCodecInfos().flatMap { info ->
                if (!includeEncoders && info.isEncoder) return@flatMap emptyList()
                info.supportedTypes.filter { it.startsWith("video/") }.map { mime ->
                    val kind = if (Build.VERSION.SDK_INT >= 29) {
                        when {
                            info.isHardwareAccelerated -> "hardware"
                            info.isSoftwareOnly -> "software"
                            else -> "vendor"
                        }
                    } else if (info.name.startsWith("OMX.google.") || info.name.startsWith("c2.android.")) {
                        "software"
                    } else {
                        "vendor"
                    }
                    val maxSummary = runCatching {
                        val caps = info.getCapabilitiesForType(mime).videoCapabilities ?: return@runCatching ""
                        val maxW = caps.supportedWidths.upper
                        val maxH = caps.supportedHeights.upper
                        val res = when {
                            maxW >= 7600 -> "8K"
                            maxW >= 3800 -> "4K"
                            maxW >= 2500 -> "1440p"
                            maxW >= 1900 -> "1080p"
                            maxW >= 1200 -> "720p"
                            else -> "${maxW}×${maxH}"
                        }
                        val fps = runCatching { caps.supportedFrameRates.upper.toInt() }.getOrDefault(0)
                        if (fps > 0) "$res · $fps fps" else res
                    }.getOrDefault("")
                    RegisteredDecoder(info.name, mime, kind, isEncoder = info.isEncoder, maxSummary = maxSummary)
                }
            }.distinctBy { Triple(it.name, it.mime, it.isEncoder) }
        }.getOrDefault(emptyList())
    }

    /** Lazy full catalog query including encoders & max resolution/fps (called when opening explorer). */
    suspend fun readFullCodecCatalog(): List<RegisteredDecoder> = withContext(Dispatchers.IO) {
        queryAndroidRegisteredCodecs(includeEncoders = true)
    }

    suspend fun backupOriginalCcodecIfNeeded(context: Context): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_STOCK_CCODEC_SAVED, false)) {
            return@withContext prefs.getString(KEY_STOCK_CCODEC_VAL, "") ?: ""
        }
        val current = Shell.cmd("getprop debug.stagefright.ccodec 2>/dev/null").exec()
            .out.firstOrNull().orEmpty().trim()
        prefs.edit()
            .putBoolean(KEY_STOCK_CCODEC_SAVED, true)
            .putString(KEY_STOCK_CCODEC_VAL, current)
            .apply()
        current
    }

    fun getSavedOriginalCcodec(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return if (prefs.getBoolean(KEY_STOCK_CCODEC_SAVED, false)) {
            prefs.getString(KEY_STOCK_CCODEC_VAL, "") ?: ""
        } else null
    }

    suspend fun read(): MediaDecoderStatus = withContext(Dispatchers.IO) {
        // Query native XML declaration catalog FIRST so opening stays fast (<20ms)
        // and never stalls on a wedged mediaserver or media.swcodec Binder service.
        val qEngine = ShellEscape.quote(ENGINE)
        val result = Shell.cmd(
            "if [ -x $qEngine ]; then $qEngine media status; else echo '{\"ok\":false,\"error\":\"native_unavailable\"}'; fi"
        ).exec()
        val json = runCatching { JSONObject(result.out.joinToString("\n")) }.getOrNull()

        val nativeDeclared = buildList {
            val arr = json?.optJSONArray("declared_codecs")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name")
                    val mime = obj.optString("mime")
                    if (name.isNotBlank() && mime.isNotBlank()) {
                        val sw = obj.optBoolean("software", false)
                        val isEnc = obj.optBoolean("encoder", false)
                        val kind = if (sw) "software" else "hardware"
                        add(RegisteredDecoder(name, mime, kind, isEncoder = isEnc))
                    }
                }
            }
        }.distinctBy { Triple(it.name, it.mime, it.isEncoder) }

        val registered = if (nativeDeclared.isNotEmpty()) nativeDeclared else queryAndroidRegisteredCodecs(includeEncoders = true)
        val plan = computeCodecPlan(registered)
        val isAsymmetric = json?.optBoolean("codec2_hardware_missing")
            ?: (plan.stackKind == "omx_only" || plan.stackKind == "hybrid_mixed")
        if (!result.isSuccess || json?.optBoolean("ok") != true) {
            val errKey = json?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (json == null || !result.isSuccess) "native_unavailable" else "status_unavailable"
            return@withContext MediaDecoderStatus(
                registeredDecoders = registered,
                isCodecAsymmetric = isAsymmetric,
                unavailableReason = errKey
            )
        }
        val supported = json.optJSONArray("supported_modes")
        val active = json.optJSONArray("active_decoders")
        val props = json.optJSONObject("properties")
        MediaDecoderStatus(
            available = true,
            configuredMode = json.optString("configured_mode", "system"),
            applyOnBoot = json.optBoolean("apply_on_boot"),
            sessionMode = json.optString("session_mode", "unmanaged"),
            pendingRestart = json.optBoolean("pending_restart"),
            sessionPropertyVerified = json.optBoolean("session_property_verified"),
            supportedModes = (0 until (supported?.length() ?: 0)).mapNotNull { supported?.optString(it) }.toSet().ifEmpty { setOf("system") },
            activeDecoders = (0 until (active?.length() ?: 0)).mapNotNull { active?.optString(it) },
            registeredDecoders = registered,
            properties = props?.let { values -> values.keys().asSequence().associateWith { values.optString(it) } } ?: emptyMap(),
            isCodecAsymmetric = isAsymmetric
        )
    }

    suspend fun apply(mode: String, boot: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (mode !in modes) return@withContext Result.failure(IllegalArgumentException("invalid_mode"))
        val qEngine = ShellEscape.quote(ENGINE)
        val qMode = ShellEscape.quote(mode)
        val qBoot = ShellEscape.quote(boot.toString())
        val result = Shell.cmd(
            "if [ -x $qEngine ]; then $qEngine media set $qMode $qBoot --restart-player; else echo '{\"ok\":false,\"error\":\"native_unavailable\"}'; fi"
        ).exec()
        val json = runCatching { JSONObject(result.out.joinToString("\n")) }.getOrNull()
        if (result.isSuccess && json?.optBoolean("ok") == true) {
            Result.success(Unit)
        } else {
            val errKey = json?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (json == null || !result.isSuccess) "native_unavailable" else "apply_failed"
            Result.failure(IllegalStateException(errKey))
        }
    }
}
