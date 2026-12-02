package com.noir.lynx.feature.media.data

import android.media.MediaCodecList
import android.os.Build
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class RegisteredDecoder(val name: String, val mime: String, val kind: String)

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
    val isCodecAsymmetric: Boolean = false
)

object MediaDecoderRepository {
    private val ENGINE get() = com.noir.lynx.data.LynxRepository.getLynxdPath()
    val modes = listOf("system", "omx_compat", "prefer_hardware", "prefer_software")

    private fun queryAndroidRegisteredDecoders(): List<RegisteredDecoder> {
        return runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.filterNot { it.isEncoder }.flatMap { info ->
                info.supportedTypes.filter { it.startsWith("video/") }.map { mime ->
                    val kind = if (Build.VERSION.SDK_INT >= 29) {
                        when { info.isHardwareAccelerated -> "hardware"; info.isSoftwareOnly -> "software"; else -> "vendor" }
                    } else if (info.name.startsWith("OMX.google.") || info.name.startsWith("c2.android.")) "software" else "vendor"
                    RegisteredDecoder(info.name, mime, kind)
                }
            }.distinctBy { it.name to it.mime }
        }.getOrDefault(emptyList())
    }

    suspend fun read(): MediaDecoderStatus = withContext(Dispatchers.IO) {
        // Query native XML declaration catalog FIRST so opening MediaCodecSubscreen stays fast (<20ms)
        // and never stalls on a deadlocked/wedged mediaserver or media.swcodec Binder service.
        val result = Shell.cmd("[ -x '$ENGINE' ] && '$ENGINE' media status").exec()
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
                        val kind = if (sw) "software" else "hardware"
                        add(RegisteredDecoder(name, mime, kind))
                    }
                }
            }
        }.distinctBy { it.name to it.mime }

        val registered = if (nativeDeclared.isNotEmpty()) nativeDeclared else queryAndroidRegisteredDecoders()
        val hasHwOmx = registered.any { it.name.startsWith("OMX.") && (it.kind == "hardware" || it.kind == "vendor") }
        val hasHwC2 = registered.any { it.name.startsWith("c2.") && (it.kind == "hardware" || it.kind == "vendor") }
        val defaultAsymmetry = hasHwOmx && !hasHwC2
        val isAsymmetric = json?.optBoolean("codec2_hardware_missing") ?: defaultAsymmetry
        if (!result.isSuccess || json?.optBoolean("ok") != true) {
            return@withContext MediaDecoderStatus(registeredDecoders = registered, isCodecAsymmetric = isAsymmetric)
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
            supportedModes = (0 until (supported?.length() ?: 0)).mapNotNull { supported?.optString(it) }.toSet(),
            activeDecoders = (0 until (active?.length() ?: 0)).mapNotNull { active?.optString(it) },
            registeredDecoders = registered,
            properties = props?.let { values -> values.keys().asSequence().associateWith { values.optString(it) } } ?: emptyMap(),
            isCodecAsymmetric = isAsymmetric
        )
    }

    suspend fun apply(mode: String, boot: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (mode !in modes) return@withContext Result.failure(IllegalArgumentException("invalid_mode"))
        val result = Shell.cmd("[ -x '$ENGINE' ] && '$ENGINE' media set '$mode' '$boot' --restart-player").exec()
        val json = runCatching { JSONObject(result.out.joinToString("\n")) }.getOrNull()
        if (result.isSuccess && json?.optBoolean("ok") == true) Result.success(Unit)
        else Result.failure(IllegalStateException(json?.optString("error", "native_unavailable") ?: "native_unavailable"))
    }
}
