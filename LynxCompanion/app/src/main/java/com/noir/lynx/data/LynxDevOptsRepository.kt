package com.noir.lynx.data

import android.os.Build
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object LynxDevOptsRepository {

    internal fun parseStatusJson(raw: String): DevOptsState {
        val start = raw.indexOf('{')
        if (start < 0) return DevOptsState()
        return try {
            val obj = JSONObject(raw.substring(start))
            val driverArr = obj.optJSONArray("driver_packages")
            val drivers = buildList {
                if (driverArr != null) {
                    for (i in 0 until driverArr.length()) {
                        driverArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            val caps = DevOptsCapabilities(
                sdkVersion = obj.optInt("sdk_version", Build.VERSION.SDK_INT),
                supportsCachedAppsFreezer = obj.optBoolean("supports_cached_apps_freezer", false),
                supportsWindowBlurs = obj.optBoolean("supports_window_blurs", Build.VERSION.SDK_INT >= 31),
                supportsPhantomGuard = obj.optBoolean("supports_phantom_guard", Build.VERSION.SDK_INT >= 31),
                supportsTetherOffload = obj.optBoolean("supports_tether_offload", Build.VERSION.SDK_INT >= 28),
                supportsGameDriver = obj.optBoolean("supports_game_driver", false),
                supportsAngle = obj.optBoolean("supports_angle", false),
                supportsBtAbsVol = obj.optBoolean("supports_bt_abs_vol", true),
                driverPackages = drivers,
            )
            DevOptsState(
                isLoaded = true,
                capabilities = caps,
                windowAnimationScale = obj.optDouble("window_animation_scale", 1.0).toFloat(),
                transitionAnimationScale = obj.optDouble("transition_animation_scale", 1.0).toFloat(),
                animatorDurationScale = obj.optDouble("animator_duration_scale", 1.0).toFloat(),
                disableWindowBlurs = obj.optBoolean("disable_window_blurs", false),
                blursMode = obj.optString("blurs_mode", "oem").ifBlank { "oem" },
                cachedAppsFreezer = obj.optString("cached_apps_freezer", "device_default").ifBlank { "device_default" },
                gameBgProcessLimit = obj.optInt("game_bg_process_limit", -1),
                disablePhantomProcs = obj.optBoolean("disable_phantom_procs", false),
                logdSize = obj.optString("logd_size", "default").ifBlank { "default" },
                stayAwake = obj.optBoolean("stay_awake", false),
                adbVerifierDisabled = obj.optBoolean("adb_verifier_disabled", false),
                baselineCaptured = obj.optBoolean("baseline_captured", false),
                baselineKeysCount = obj.optInt("baseline_keys_count", 0),
                baselineTimestamp = obj.optLong("baseline_timestamp", 0L),
            )
        } catch (_: Exception) {
            DevOptsState()
        }
    }

    internal fun parseActionJson(raw: String, fallbackMsg: String): Pair<Boolean, String> {
        val start = raw.indexOf('{')
        if (start >= 0) {
            return try {
                val obj = JSONObject(raw.substring(start))
                val ok = obj.optBoolean("ok", false)
                val msg = obj.optString("message", "").ifBlank { fallbackMsg }
                ok to msg
            } catch (_: Exception) {
                false to fallbackMsg
            }
        }
        val clean = raw.trim()
        return if (clean.isNotEmpty()) (true to clean) else (false to fallbackMsg)
    }

    suspend fun readStatus(): DevOptsState = withContext(Dispatchers.IO) {
        val bin = LynxSystemControlRepository.resolveNetworkBinary()
        if (bin != null) {
            val out = Shell.cmd("'$bin' devopts status 2>/dev/null").exec().out.joinToString("\n")
            val parsed = parseStatusJson(out)
            if (parsed.isLoaded) return@withContext parsed
        }
        // Fallback read-only observation if binary unavailable
        val winScale = Shell.cmd("settings get global window_animation_scale 2>/dev/null").exec().out.firstOrNull()?.trim()?.toFloatOrNull() ?: 1.0f
        val transScale = Shell.cmd("settings get global transition_animation_scale 2>/dev/null").exec().out.firstOrNull()?.trim()?.toFloatOrNull() ?: 1.0f
        val animScale = Shell.cmd("settings get global animator_duration_scale 2>/dev/null").exec().out.firstOrNull()?.trim()?.toFloatOrNull() ?: 1.0f
        val blurs = Shell.cmd("settings get global disable_window_blurs 2>/dev/null").exec().out.firstOrNull()?.trim() == "1"
        DevOptsState(
            isLoaded = true,
            windowAnimationScale = winScale,
            transitionAnimationScale = transScale,
            animatorDurationScale = animScale,
            disableWindowBlurs = blurs,
            blursMode = if (blurs) "off" else "oem"
        )
    }

    internal fun formatScaleTwoDecimals(scale: Float): String {
        val clamped = scale.coerceIn(0f, 10f)
        val roundedHundredths = kotlin.math.round(clamped * 100.0).toInt()
        val whole = roundedHundredths / 100
        val frac = roundedHundredths % 100
        return when {
            frac == 0 -> "$whole.0"
            frac % 10 == 0 -> "$whole.${frac / 10}"
            else -> "$whole.${frac.toString().padStart(2, '0')}"
        }
    }

    suspend fun setOption(key: String, value: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safeKey = key.replace(Regex("[^a-zA-Z0-9_.-]"), "")
        val safeVal = value.replace(Regex("[^a-zA-Z0-9_.-]"), "")
        val bin = LynxSystemControlRepository.resolveNetworkBinary()
        if (bin != null) {
            val out = Shell.cmd("'$bin' devopts set '$safeKey' '$safeVal' 2>&1").exec().out.joinToString("\n")
            return@withContext parseActionJson(out, "Parameter $safeKey diperbarui.")
        }
        // Fallback direct settings put when lynxd binary is unavailable
        val scaleFloat = safeVal.replace(',', '.').toFloatOrNull()
        when (safeKey) {
            "window_animation_scale", "transition_animation_scale", "animator_duration_scale" -> {
                if (scaleFloat == null) return@withContext (false to "Nilai skala animasi tidak valid.")
                val formatted = formatScaleTwoDecimals(scaleFloat)
                val ok = Shell.cmd("settings put global $safeKey $formatted 2>/dev/null && echo ok").exec().out.firstOrNull()?.trim() == "ok"
                ok to if (ok) "$safeKey diatur ke ${formatted}x." else "Gagal mengatur $safeKey."
            }
            "all_animation_scales" -> {
                if (scaleFloat == null) return@withContext (false to "Nilai skala animasi tidak valid.")
                val formatted = formatScaleTwoDecimals(scaleFloat)
                val ok = Shell.cmd(
                    "settings put global window_animation_scale $formatted 2>/dev/null; " +
                        "settings put global transition_animation_scale $formatted 2>/dev/null; " +
                        "settings put global animator_duration_scale $formatted 2>/dev/null; echo ok"
                ).exec().out.firstOrNull()?.trim() == "ok"
                ok to if (ok) "Semua skala animasi diatur ke ${formatted}x." else "Gagal mengatur skala animasi."
            }
            else -> false to "Biner engine lynxd tidak ditemukan."
        }
    }

    suspend fun restoreBaseline(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val bin = LynxSystemControlRepository.resolveNetworkBinary()
            ?: return@withContext (false to "Biner engine lynxd tidak ditemukan.")
        val out = Shell.cmd("'$bin' devopts restore 2>&1").exec().out.joinToString("\n")
        parseActionJson(out, "Opsi pengembang dikembalikan ke bawaan OEM.")
    }
}
