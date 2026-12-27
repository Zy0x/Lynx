package com.noir.lynx.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.noir.lynx.LynxApp
import com.noir.lynx.hardware.NodeWriter
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.hardware.gpu.GpuBackendManager
import com.noir.lynx.service.LynxAppAutomationService
import com.topjohnwu.superuser.Shell
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private const val CONFIG_PATH = "/data/adb/modules/Lynx/config.json"
private const val STANDALONE_CONFIG_PATH = "/data/adb/lynx/config.json"
private const val LOCAL_CONFIG_PATH = "/data/user/0/com.noir.lynx/files/config.json"
private const val LOCAL_CONFIG_PATH_DEBUG = "/data/user/0/com.noir.lynx.debug/files/config.json"
private const val TARGET_SOC_PATH = "/data/adb/modules/Lynx/target_soc"
private const val STATE_TAG = "LynxRepository"

internal object LynxAppStateRepository {
    @Volatile
    private var cachedLynxdPath: String? = null

    private fun getLynxdBinaryPath(): String? {
        cachedLynxdPath?.let { return it }
        val path = LynxRepository.getLynxdPath()
        val qPath = com.noir.lynx.core.shell.ShellEscape.quote(path)
        val check = Shell.cmd("[ -x $qPath ] && echo 1 || echo 0").exec()
        if (check.out.firstOrNull()?.trim() == "1") {
            cachedLynxdPath = path
            return path
        }
        val bundled = File(LynxApp.instance.applicationInfo.nativeLibraryDir, "liblynxhud.so")
        if (bundled.canExecute()) {
            cachedLynxdPath = bundled.absolutePath
            return bundled.absolutePath
        }
        return null
    }

    fun getLocalConfigPath(): String {
        return try {
            File(LynxApp.instance.filesDir, "config.json").absolutePath
        } catch (e: Exception) {
            val res = Shell.cmd("[ -d '/data/user/0/com.noir.lynx.debug/files' ] && echo 1 || echo 0").exec()
            if (res.out.firstOrNull()?.trim() == "1") LOCAL_CONFIG_PATH_DEBUG else LOCAL_CONFIG_PATH
        }
    }

    internal suspend fun getActiveConfigPath(): String {
        return when {
            LynxRepository.isModuleInstalled() -> CONFIG_PATH
            getLynxdBinaryPath() != null -> STANDALONE_CONFIG_PATH
            else -> getLocalConfigPath()
        }
    }

    internal suspend fun getActiveConfigPathForFeature(): String = getActiveConfigPath()

    fun writeTextToFileSafely(targetPath: String, text: String, permissions: String = "660"): Boolean {
        return try {
            val localFilesDir = try { LynxApp.instance.filesDir.absolutePath } catch (_: Exception) { "" }
            val localCacheDir = try { LynxApp.instance.cacheDir.absolutePath } catch (_: Exception) { "" }

            if ((localFilesDir.isNotEmpty() && targetPath.startsWith(localFilesDir)) ||
                (localCacheDir.isNotEmpty() && targetPath.startsWith(localCacheDir))) {
                val targetFile = File(targetPath)
                targetFile.parentFile?.mkdirs()
                val tmpFile = File("${targetPath}.tmp_${System.currentTimeMillis()}")
                tmpFile.writeText(text, Charsets.UTF_8)
                if (tmpFile.renameTo(targetFile)) {
                    true
                } else {
                    targetFile.delete()
                    if (tmpFile.renameTo(targetFile)) {
                        true
                    } else {
                        targetFile.writeText(text, Charsets.UTF_8)
                        tmpFile.delete()
                        true
                    }
                }
            } else {
                val cacheDir = try { LynxApp.instance.cacheDir } catch (_: Exception) { File("/data/local/tmp") }
                cacheDir.mkdirs()
                val uid = java.util.UUID.randomUUID().toString()
                val cacheFile = File(cacheDir, "lynx_w_$uid.tmp")
                cacheFile.writeText(text, Charsets.UTF_8)
                val safePerm = if (permissions.matches(Regex("^[0-7]{3,4}$"))) permissions else "640"
                val qSrc = com.noir.lynx.core.shell.ShellEscape.quote(cacheFile.absolutePath)
                val qDst = com.noir.lynx.core.shell.ShellEscape.quote(targetPath)
                val qTmp = com.noir.lynx.core.shell.ShellEscape.quote("$targetPath.tmp.$uid")
                val qDir = com.noir.lynx.core.shell.ShellEscape.quote(targetPath.substringBeforeLast("/"))
                val cmd = "mkdir -p $qDir 2>/dev/null && cp -f $qSrc $qTmp && chmod $safePerm $qTmp 2>/dev/null && mv -f $qTmp $qDst"
                val res = Shell.cmd(cmd).exec()
                cacheFile.delete()
                res.isSuccess
            }
        } catch (e: Exception) {
            Log.e(STATE_TAG, "writeTextToFileSafely failed for $targetPath: ${e.message}")
            false
        }
    }

    // ----------------------------------------------------------------
    //  State Read
    // ----------------------------------------------------------------

    suspend fun readState(): LynxState = withContext(Dispatchers.IO) {
        try {
            val path = getActiveConfigPath()
            val qPath = com.noir.lynx.core.shell.ShellEscape.quote(path)
            val raw = if (File(path).canRead()) {
                File(path).readText(Charsets.UTF_8)
            } else {
                val jsonResult = Shell.cmd("cat $qPath 2>/dev/null").exec()
                if (jsonResult.isSuccess && jsonResult.out.isNotEmpty()) {
                    jsonResult.out.joinToString("\n")
                } else ""
            }
            val baseProf = LynxRepository.readCurrentProfileFast()
            if (raw.isBlank() || raw.contains('\u0000') || !raw.trim().startsWith("{")) {
                Log.w(STATE_TAG, "Config not found or invalid, initializing clean state...")
                val lynxdBin = getLynxdBinaryPath()
                if (lynxdBin != null) {
                    try {
                        val qBin = com.noir.lynx.core.shell.ShellEscape.quote(lynxdBin)
                        val healed = Shell.cmd("$qBin state list 2>/dev/null").exec().out.joinToString("\n")
                        if (healed.isNotBlank() && healed.trim().startsWith("{") && !healed.contains('\u0000')) {
                            val parsedHealed = LynxStateParser.parseStateJson(healed, readTargetSocFile(), baseProf)
                            LynxRepository.lastActiveProfile = parsedHealed.activeProfile
                            writeTextToFileSafely(path, healed)
                            return@withContext parsedHealed
                        }
                    } catch (_: Exception) {}
                }
                // Generate and save default clean config immediately on initial install (aligned with LynxStateParser & LynxModels)
                val targetSoc = readTargetSocFile()
                val safeProf = JSONObject.quote(baseProf)
                val safeSoc = JSONObject.quote(targetSoc)
                val defaultJson = """
                    {
                      "module_version": "7.0.0",
                      "release_type": "rc",
                      "active_profile": $safeProf,
                      "target_soc": $safeSoc,
                      "memory": {
                        "zram_size_mb": 2048,
                        "comp_algorithm": "lz4",
                        "mglru_enabled": true,
                        "swappiness": 80
                      },
                      "charging": {
                        "charging_mode": "standard",
                        "bypass_enabled": false,
                        "extreme_charging_enabled": false,
                        "temp_cutoff_c": 45,
                        "limit_current_ma": 6000,
                        "custom_limit_current_ma": 6000,
                        "is_unconstrained_max_hw": false,
                        "auto_cut_enabled": false,
                        "max_battery_percent": 100,
                        "high_current_target_percent": 100,
                        "emergency_temp_guard_enabled": true,
                        "thermal_lockout_bypass_enabled": false,
                        "smart_tapering_enabled": true,
                        "night_sleep_guard_enabled": false,
                        "dual_cell_multiplier": 1,
                        "game_auto_bypass_enabled": true,
                        "game_auto_limit_enabled": true,
                        "game_limit_current_ma": 0
                      },
                      "uclamp": {
                        "game_min_ratio": 70,
                        "game_max_ratio": 100,
                        "balance_min_ratio": 20,
                        "schedutil_up_rate_us": 500,
                        "schedutil_down_rate_us": 20000
                      },
                      "display_touch": {
                        "touchboost": false,
                        "refresh_rate_lock": 0,
                        "surfaceflinger_offset_ns": 2000000,
                        "skia_vulkan_enabled": false
                      },
                      "network": {
                        "wifi_ping_stabilizer": false,
                        "tcp_congestion": "",
                        "fq_codel_enabled": false
                      },
                      "audio": {
                        "low_latency_mmap": false,
                        "fast_track_enabled": false
                      },
                      "oem_neutralizer": {
                        "joyose_neutralize": true,
                        "gos_neutralize": true,
                        "freeze_method": "sigstop"
                      },
                      "thermal": {
                        "mode": "stable",
                        "full_bypass": false,
                        "custom_temp_limit_c": 52,
                        "trip_point_override_c": 150,
                        "hardware_safety_dominant": false,
                        "anti_dimming": true
                      }
                    }
                """.trimIndent()
                writeTextToFileSafely(path, defaultJson)
                val defaultParsed = LynxStateParser.parseStateJson(defaultJson, targetSoc, baseProf)
                LynxRepository.lastActiveProfile = defaultParsed.activeProfile
                return@withContext defaultParsed
            }

            val parsed = LynxStateParser.parseStateJson(raw, readTargetSocFile(), baseProf)
            LynxRepository.lastActiveProfile = parsed.activeProfile
            parsed
        } catch (e: Exception) {
            Log.e(STATE_TAG, "readState failed: ${e.message}")
            LynxState(activeProfile = LynxRepository.readCurrentProfileFast())
        }
    }

    @Volatile
    private var cachedTargetSoc: String? = null

    private fun readTargetSocFile(): String {
        cachedTargetSoc?.let { return it }
        return try {
            val f = File(TARGET_SOC_PATH)
            if (f.exists() && f.canRead()) {
                val txt = f.readText().trim()
                if (txt.isNotBlank() && txt != "generic") {
                    cachedTargetSoc = txt
                    return txt
                }
            }
            val r = Shell.cmd("cat '$TARGET_SOC_PATH' 2>/dev/null").exec()
            val fileSoc = r.out.firstOrNull()?.trim() ?: ""
            if (fileSoc.isNotBlank() && fileSoc != "generic") {
                cachedTargetSoc = fileSoc
                return fileSoc
            }
            // Multi-SoC dynamic hardware ground-truth probe
            val hwRes = Shell.cmd("""
                if [ -d /proc/ppm ] || [ -d /proc/ged ] || [ -c /dev/ged ] || [ -d /proc/net/wlan ]; then
                    echo "mtk"
                elif [ -d /sys/class/kgsl ] || [ -c /dev/kgsl-3d0 ] || [ -d /sys/devices/soc0 ]; then
                    echo "qcom"
                elif [ -d /proc/sprdwlan ] || [ -d /sys/module/sprdwl_ng ] || [ -d /sys/module/sprdwl ]; then
                    echo "unisoc"
                elif [ -d /sys/module/scsc_wlan ] || [ -d /sys/module/s5n ]; then
                    echo "exynos"
                else
                    p="$(getprop ro.hardware | tr '[:upper:]' '[:lower:]')"
                    m="$(getprop ro.soc.manufacturer | tr '[:upper:]' '[:lower:]')"
                    case "${'$'}m" in
                        *mediatek*) echo "mtk" ;;
                        *qualcomm*) echo "qcom" ;;
                        *unisoc*|*spreadtrum*) echo "unisoc" ;;
                        *samsung*|*exynos*) echo "exynos" ;;
                        *google*|*tensor*) echo "tensor" ;;
                        *)
                            case "${'$'}p" in
                                mt*|helio*|dimensity*) echo "mtk" ;;
                                qcom*|sm*|sdm*|msm*) echo "qcom" ;;
                                sprd*|ums*|shark*) echo "unisoc" ;;
                                exynos*|s5e*) echo "exynos" ;;
                                tensor*|gs*) echo "tensor" ;;
                                *) echo "generic" ;;
                            esac
                            ;;
                    esac
                fi
            """.trimIndent()).exec()
            hwRes.out.firstOrNull()?.trim() ?: "generic"
        } catch (e: Exception) { "generic" }
    }

    // ----------------------------------------------------------------
    //  State Write — Delegate to Lxcore state set
    // ----------------------------------------------------------------

    /**
     * Set a value in config.json via Lxcore CLI.
     * Dot notation is used for nested keys: e.g. "uclamp.game_min_ratio"
     *
     * @param key   Dot-notated JSON path (e.g. "network.wifi_ping_stabilizer")
     * @param value The value to set (string, number, or boolean)
     * @param type  "str" | "val" | "bool" — Lxcore type hint
     */
    suspend fun writeStateKey(key: String, value: String, type: String = "str"): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val lynxdBin = getLynxdBinaryPath()
                if (LynxRepository.isModuleInstalled() || lynxdBin != null) {
                    val safeKey = key.replace(Regex("[^a-zA-Z0-9._\\-]"), "")
                    val bin = lynxdBin ?: LYNXD_PATH
                    val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
                    val qKey = com.noir.lynx.core.shell.ShellEscape.quote(safeKey)
                    val qVal = com.noir.lynx.core.shell.ShellEscape.quote(value)
                    val qType = com.noir.lynx.core.shell.ShellEscape.quote(type.replace(Regex("[^a-zA-Z]"), "").ifBlank { "str" })
                    val cmd = "$qBin state set $qKey $qVal $qType"
                    val result = Shell.cmd(cmd).exec()
                    if (result.isSuccess) {
                        true
                    } else {
                        Log.w(STATE_TAG, "writeStateKey failed for $key via lynxd: ${result.out}; falling back to direct JSON write")
                        writeLocalStateKey(key, value, type)
                    }
                } else {
                    writeLocalStateKey(key, value, type)
                }
            } catch (e: Exception) {
                Log.e(STATE_TAG, "writeStateKey exception: ${e.message}")
                false
            }
        }

    private suspend fun writeLocalStateKey(key: String, value: String, type: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val path = getActiveConfigPath()
            val raw = if (File(path).canRead()) {
                File(path).readText(Charsets.UTF_8)
            } else {
                val qPath = com.noir.lynx.core.shell.ShellEscape.quote(path)
                val readRes = Shell.cmd("cat $qPath 2>/dev/null").exec()
                if (readRes.isSuccess && readRes.out.isNotEmpty()) readRes.out.joinToString("\n") else "{}"
            }
            val root = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }

            val parts = key.split(".")
            var curr = root
            for (i in 0 until parts.size - 1) {
                val sub = parts[i]
                if (!curr.has(sub) || curr.optJSONObject(sub) == null) {
                    curr.put(sub, JSONObject())
                }
                curr = curr.getJSONObject(sub)
            }
            val leaf = parts.last()
            when (type) {
                "val" -> {
                    val num = value.toLongOrNull() ?: value.toDoubleOrNull()
                    if (num != null) curr.put(leaf, num) else curr.put(leaf, value)
                }
                "bool" -> curr.put(leaf, value.toBoolean())
                else -> {
                    if (value == "true" || value == "false") curr.put(leaf, value.toBoolean())
                    else curr.put(leaf, value)
                }
            }

            val jsonStr = root.toString(2)
            writeTextToFileSafely(path, jsonStr, "660")
        } catch (e: Exception) {
            Log.e(STATE_TAG, "writeLocalStateKey error: ${e.message}")
            false
        }
    }

    /**
     * Set the active performance profile.
     * @param caller "user" for manual selection, "watcher" or "automation" for transient per-app boosts.
     */
    suspend fun setProfile(profile: String, caller: String = "user"): Boolean = withContext(Dispatchers.IO) {
        val builtInProfiles = setOf("auto", "balance", "performance", "extreme", "powersave", "dormant")
        val customProfile = if (profile !in builtInProfiles) {
            if (!com.noir.lynx.profiles.KernelPerformanceProfile.ID_PATTERN.matches(profile)) return@withContext false
            LynxKernelProfileCatalogRepository.read().find(profile) ?: return@withContext false
        } else null
        val effectiveProfile = customProfile?.baseProfile ?: profile

        val isManualSelection = caller != "watcher" && caller != "automation"

        // Clear manual CPU cluster locks only on explicit user profile changes away from extreme
        // (transient watcher boosts must never silently wipe user's locked cluster bounds).
        if (isManualSelection && effectiveProfile != "extreme") {
            LynxRepository.lockedClusterBounds.clear()
            for (cid in 0..15) {
                LynxRepository.explicitlyUnlockedClusters.add(cid)
            }
            Shell.cmd("chmod 644 /sys/devices/system/cpu/cpufreq/policy*/scaling_min_freq /sys/devices/system/cpu/cpufreq/policy*/scaling_max_freq 2>/dev/null").exec()
        }

        if (!isManualSelection) {
            // FAST PATH: Transient automation / per-app game boost (<15ms).
            // Completely bypasses slow eMMC disk writes, JSON serialization, and state fsyncs!
            val lynxdPath = getLynxdBinaryPath() ?: return@withContext false
            val qEff = com.noir.lynx.core.shell.ShellEscape.quote(effectiveProfile)
            val qProf = com.noir.lynx.core.shell.ShellEscape.quote(profile)
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(lynxdPath)
            val fastCmd = "printf '%s\\n' $qEff > /data/adb/lynx/active_profile 2>/dev/null; setprop lynx.mode $qEff 2>/dev/null; rm -f /dev/lynx_mode.lock 2>/dev/null; $qBin profile apply $qProf --transient --silent 2>/dev/null"
            val ok = Shell.cmd(fastCmd).exec().isSuccess
            if (ok) {
                LynxRepository.lastActiveProfile = effectiveProfile
                com.noir.lynx.core.sync.LynxProfileSyncBus.broadcastProfileChange(
                    com.noir.lynx.LynxApp.instance,
                    effectiveProfile,
                    caller
                )
                com.noir.lynx.service.LynxAppAutomationService.notifyProfileChanged(effectiveProfile, false)
            }
            return@withContext ok
        }

        val lynxdPath = getLynxdBinaryPath()
        val safeLynxd = lynxdPath ?: LYNXD_PATH
        LynxRepository.lastActiveProfile = effectiveProfile

        val isGameSessionOverride = caller == "hud_game"
        val preserveOverrides = isGameSessionOverride || caller == "boot" || caller == "sync"
        val targetBaseline = if (effectiveProfile == "auto") "balance" else effectiveProfile
        val qEff = com.noir.lynx.core.shell.ShellEscape.quote(effectiveProfile)
        val qProf = com.noir.lynx.core.shell.ShellEscape.quote(profile)
        val qBase = com.noir.lynx.core.shell.ShellEscape.quote(targetBaseline)
        val qLynxd = com.noir.lynx.core.shell.ShellEscape.quote(safeLynxd)
        val baselineCmd = if (!isGameSessionOverride) "printf '%s\\n' $qBase > /data/adb/lynx/baseline_profile 2>/dev/null; " else ""

        val applyCmd = if (lynxdPath != null) {
            when (effectiveProfile) {
                "auto" -> "pgrep -f '[l]ynxd daemon run' >/dev/null 2>&1 || nohup $qLynxd daemon run </dev/null >/dev/null 2>&1 &"
                "dormant" -> "rm -f /dev/lynx_mode.lock 2>/dev/null; $qLynxd profile revert"
                else -> "rm -f /dev/lynx_mode.lock 2>/dev/null; $qLynxd profile apply $qProf${if (isGameSessionOverride) " --transient" else ""}"
            }
        } else ""

        val batchSetup = buildString {
            append("mkdir -p /data/adb/lynx 2>/dev/null; ")
            append("printf '%s\\n' $qEff > /data/adb/lynx/active_profile 2>/dev/null; ")
            if (baselineCmd.isNotBlank()) append(baselineCmd)
            append("setprop lynx.mode $qEff 2>/dev/null; ")
            if (lynxdPath != null) {
                if (preserveOverrides) {
                    append("$qLynxd state set active_profile=$qEff 2>/dev/null; ")
                } else {
                    append("$qLynxd state set active_profile=$qEff kernel_profile_id=$qProf baseline_profile=$qBase profile_overrides='' 2>/dev/null; ")
                }
            }
            if (applyCmd.isNotBlank()) {
                append(applyCmd)
            }
        }

        try {
            val execRes = Shell.cmd(batchSetup).exec()
            if (!execRes.isSuccess) {
                Log.w(STATE_TAG, "setProfile shell command failed for $effectiveProfile: ${execRes.out}")
                return@withContext false
            }
            LynxRepository.lastActiveProfile = effectiveProfile
            // Two-Way Sync across all processes (MainActivity, HUD, Automation)
            com.noir.lynx.core.sync.LynxProfileSyncBus.broadcastProfileChange(
                com.noir.lynx.LynxApp.instance,
                effectiveProfile,
                caller
            )
            com.noir.lynx.service.LynxAppAutomationService.notifyProfileChanged(effectiveProfile, !isGameSessionOverride)
            true
        } catch (e: Exception) {
            Log.e(STATE_TAG, "setProfile error: ${e.message}")
            false
        }
    }

    /**
     * Run granular verification audit for the active (or specified) profile.
     * Evaluates every single tweak at the node/unit level, checks driver clamping,
     * detects fallbacks, and writes /data/adb/lynx/profile_audit.json.
     */
    suspend fun verifyProfile(profile: String? = null): String = withContext(Dispatchers.IO) {
        try {
            val bin = getLynxdBinaryPath() ?: return@withContext "lynxd tidak ditemukan."
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
            val profArg = if (!profile.isNullOrBlank()) " " + com.noir.lynx.core.shell.ShellEscape.quote(profile) else ""
            val res = Shell.cmd("$qBin profile verify$profArg").exec()
            res.out.joinToString("\n").ifBlank { "Audit selesai." }
        } catch (e: Exception) {
            "Error running profile audit: ${e.message}"
        }
    }

    /**
     * Read the structured profile audit JSON result.
     */
    suspend fun readProfileAuditJson(profile: String? = null): String? = withContext(Dispatchers.IO) {
        try {
            val bin = getLynxdBinaryPath()
            val profArg = if (!profile.isNullOrBlank()) " " + com.noir.lynx.core.shell.ShellEscape.quote(profile) else ""
            val cmd = if (bin != null) {
                val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
                "$qBin profile verify --json$profArg 2>/dev/null"
            } else {
                "cat /data/adb/lynx/profile_audit.json 2>/dev/null"
            }
            val res = Shell.cmd(cmd).exec()
            if (res.isSuccess && res.out.isNotEmpty()) {
                res.out.joinToString("\n")
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }
}
