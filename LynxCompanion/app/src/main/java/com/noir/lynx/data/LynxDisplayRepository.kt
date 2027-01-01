package com.noir.lynx.data
import android.content.Context
import android.util.Log
import com.noir.lynx.LynxApp
import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
internal object LynxDisplayRepository {
    suspend fun readDisplayRefreshRate(): Int = withContext(Dispatchers.IO) {
        val result: Int = try {
            val context = LynxApp.instance
            // 1. Hardware VSync period from SurfaceFlinger --latency (1e9 / period_ns)
            // SurfaceFlinger latency period is the physical presentation rate
            val latencyCmd = Shell.cmd("dumpsys SurfaceFlinger --latency 2>/dev/null | head -n 1").exec()
            val periodNs = latencyCmd.out.firstOrNull()?.trim()?.toDoubleOrNull()
            val hzFromPeriod = if (periodNs != null && periodNs > 0.0) (1_000_000_000.0 / periodNs).toInt() else 0
            if (hzFromPeriod in 48..240) {
                hzFromPeriod
            } else {
                // 2. Android Framework query from active display
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
                val display = dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: dm?.displays?.firstOrNull()
                val frameworkHz = display?.refreshRate?.toInt() ?: 0
                if (frameworkHz in 48..240) {
                    frameworkHz
                } else {
                    // 3. Query active SurfaceFlinger physical/render display mode
                    val sf = Shell.cmd("dumpsys SurfaceFlinger 2>/dev/null | grep -E 'renderRate=|activeMode=' | head -n 1").exec()
                    val sfMatch = sf.out.firstOrNull()?.let { line ->
                        Regex("""([0-9]+(?:\.[0-9]+)?)\s*Hz""").find(line)?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
                    }
                    if (sfMatch != null && sfMatch in 48..240) {
                        sfMatch
                    } else {
                        // 4. Fallback to settings provider
                        try {
                            val cr = context.contentResolver
                            val peak = android.provider.Settings.System.getFloat(cr, "peak_refresh_rate", 60f).toInt()
                            if (peak in 48..240) peak else 60
                        } catch (_: Exception) { 60 }
                    }
                }
            }
        } catch (_: Exception) { 60 }
        result
    }

    private const val SESSION_HZ_OVERRIDE_PATH = "/dev/lynx_session_hz_override"

    suspend fun readIsAutoRefreshRate(): Boolean = withContext(Dispatchers.IO) {
        try {
            // 0. If an ephemeral per-app or HUD lock override is active in /dev, Auto is temporarily paused
            val sessionOverride = try {
                val f = java.io.File(SESSION_HZ_OVERRIDE_PATH)
                if (f.canRead()) {
                    f.readText().trim().toIntOrNull()
                } else {
                    val qSessionHz = ShellEscape.quote(SESSION_HZ_OVERRIDE_PATH)
                    Shell.cmd("cat $qSessionHz 2>/dev/null").exec().out.firstOrNull()?.trim()?.toIntOrNull()
                }
            } catch (_: Exception) { null }
            if (sessionOverride != null && sessionOverride > 0) {
                return@withContext false
            }

            val context = LynxApp.instance
            // 1. Instant ContentResolver check (0.01 ms latency)
            val cr = context.contentResolver
            val minRate = try {
                android.provider.Settings.System.getFloat(cr, "min_refresh_rate", 60f)
            } catch (_: Exception) { 60f }
            val peakRate = try {
                android.provider.Settings.System.getFloat(cr, "peak_refresh_rate", 60f)
            } catch (_: Exception) { 60f }

            if (minRate <= 1.0f || (peakRate > minRate)) {
                return@withContext true
            }

            // 2. Fallback to lynxd config state (protects Auto badge even if OEM clamped min/peak)
            val qLynxd = ShellEscape.quote(LynxRepository.getLynxdPath())
            val lynxLock = Shell.cmd("if [ -x $qLynxd ]; then $qLynxd state get display_touch.refresh_rate_lock 2>/dev/null; fi").exec()
            val lockVal = lynxLock.out.firstOrNull()?.trim()?.toIntOrNull()
            if (lockVal != null) {
                return@withContext lockVal == 0
            }

            // 3. Check SurfaceFlinger backdoor lock state
            val backdoor = Shell.cmd("dumpsys SurfaceFlinger 2>/dev/null | grep -i 'debugDisplayModeSetByBackdoor=true'").exec()
            if (backdoor.isSuccess && backdoor.out.isNotEmpty()) {
                return@withContext false
            }

            false
        } catch (e: Exception) { false }
    }

    suspend fun setDisplayRefreshRate(
        hz: Int,
        isAuto: Boolean = false,
        persistConfig: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val supported = runCatching { readSupportedRefreshRates() }.getOrDefault(emptyList())
            val lowHz = supported.firstOrNull()?.takeIf { it > 0 } ?: 60
            val highHz = supported.lastOrNull()?.takeIf { it >= lowHz } ?: hz.coerceAtLeast(lowHz)
            val minVal = if (isAuto) "$lowHz.0" else "$hz.0"
            val peakVal = if (isAuto) "$highHz.0" else "$hz.0"
            val sessionCmd = if (!persistConfig && !isAuto && hz > 0) {
                "printf '%s' '$hz' > '$SESSION_HZ_OVERRIDE_PATH' 2>/dev/null && chmod 644 '$SESSION_HZ_OVERRIDE_PATH' 2>/dev/null"
            } else {
                "rm -f '$SESSION_HZ_OVERRIDE_PATH' 2>/dev/null"
            }
            val persistCmd = if (persistConfig) {
                val lockVal = if (isAuto) "0" else "$hz"
                val qLynxd = ShellEscape.quote(LynxRepository.getLynxdPath())
                """
                # 5. Notify Native Lynx Daemon Governor (Autonomous Multi-Factor Display Scaler)
                lock_val="$lockVal"
                lynxd_bin=$qLynxd
                if [ ! -x "${'$'}lynxd_bin" ]; then
                    for cand in /data/adb/modules/Lynx/system/bin/lynxd /data/adb/lynx/bin/lynxd /system/bin/lynxd; do
                        if [ -x "${'$'}cand" ]; then lynxd_bin="${'$'}cand"; break; fi
                    done
                fi
                if [ -x "${'$'}lynxd_bin" ]; then
                    "${'$'}lynxd_bin" state set display_touch.refresh_rate_lock="${'$'}lock_val" 2>/dev/null
                fi
                if [ -f /data/adb/lynx/config.json ]; then
                    tmp_cfg="/data/adb/lynx/config.json.tmp.${'$'}${'$'}"
                    if awk -v lv="${'$'}lock_val" '{ sub(/"refresh_rate_lock":[[:space:]]*[0-9]+/, "\"refresh_rate_lock\": " lv); print }' /data/adb/lynx/config.json > "${'$'}tmp_cfg" 2>/dev/null && [ -s "${'$'}tmp_cfg" ]; then
                        chmod 644 "${'$'}tmp_cfg" 2>/dev/null
                        mv -f "${'$'}tmp_cfg" /data/adb/lynx/config.json 2>/dev/null || rm -f "${'$'}tmp_cfg" 2>/dev/null
                    else
                        rm -f "${'$'}tmp_cfg" 2>/dev/null
                    fi
                fi
                """.trimIndent()
            } else {
                "# Ephemeral session override: baseline config.json refresh_rate_lock preserved"
            }
            val script = """
                applied=0
                # Sync daemon & session lock FIRST so Dynamic Display Scaler never rolls SurfaceFlinger
                # back to the previous refresh rate mid-transition (eliminates 60 -> 90 -> 60 -> 90 glitch).
                $sessionCmd
                $persistCmd

                # 1. Standard Android Settings Provider
                settings put system min_refresh_rate $minVal 2>/dev/null && applied=1
                settings put system peak_refresh_rate $peakVal 2>/dev/null && applied=1
                settings put system user_refresh_rate ${if (isAuto) "0" else "$hz"} 2>/dev/null && applied=1
                settings put secure user_refresh_rate ${if (isAuto) "0" else "$hz"} 2>/dev/null
                settings put global min_refresh_rate $minVal 2>/dev/null
                settings put global peak_refresh_rate $peakVal 2>/dev/null
                settings put global user_refresh_rate ${if (isAuto) "0" else "$hz"} 2>/dev/null
                infinix_cur=${'$'}(settings get global infinix_refresh_rate_mode 2>/dev/null)
                if [ -n "${'$'}infinix_cur" ] && [ "${'$'}infinix_cur" != "null" ]; then
                    settings put global infinix_refresh_rate_mode ${if (isAuto) "0" else "$hz"} 2>/dev/null && applied=1
                fi

                # 2. Android DisplayManager User Preferred Display Mode (Android 11+)
                if [ "$isAuto" = "true" ]; then
                    cmd display clear-user-preferred-display-mode 0 2>/dev/null && applied=1
                else
                    res=${'$'}(wm size 2>/dev/null | grep -oE '[0-9]+x[0-9]+' | head -n 1)
                    if [ -n "${'$'}res" ]; then
                        w=${'$'}(echo "${'$'}res" | cut -dx -f1)
                        h=${'$'}(echo "${'$'}res" | cut -dx -f2)
                        cmd display set-user-preferred-display-mode "${'$'}w" "${'$'}h" "$hz.0" 0 2>/dev/null && applied=1
                    fi
                fi

                # 3. Direct SurfaceFlinger Hardware Composer Mode Switching (Multi-SoC Physical Lock)
                if [ "$isAuto" = "true" ]; then
                    # Release backdoor lock to allow adaptive / dynamic switching
                    service call SurfaceFlinger 1035 i32 -1 2>/dev/null && applied=1
                else
                    # Query exact SurfaceFlinger mode index matching target Hz (integer or decimal refreshRate/fps)
                    sf_mode=${'$'}(dumpsys SurfaceFlinger 2>/dev/null | grep -E "id=[0-9]+.*(refreshRate|fps)=${hz}(\.[0-9]+|[^0-9]|$)" | grep -oE 'id=[0-9]+' | cut -d= -f2 | head -n 1)
                    if [ -n "${'$'}sf_mode" ]; then
                        service call SurfaceFlinger 1035 i32 "${'$'}sf_mode" 2>/dev/null && applied=1
                    fi
                fi

                # 4. Kernel / Vendor Panel Sysfs Nodes
                for node in /sys/devices/virtual/graphics/fb0/mode \
                            /sys/class/graphics/fb0/mode \
                            /proc/driver/disp_fps \
                            /sys/devices/platform/soc/soc:qcom,dsi-display-primary/fps; do
                    if [ -w "${'$'}node" ]; then
                        echo "$hz" > "${'$'}node" 2>/dev/null && applied=1
                    fi
                done

                [ "${'$'}applied" = "1" ] && echo ok
            """.trimIndent()
            val r = Shell.cmd(script).exec()
            r.isSuccess && r.out.any { it.trim() == "ok" }
        } catch (e: Exception) { false }
    }

    suspend fun readGraphicsHwuiInfo(): GraphicsHwuiInfo = LynxGraphicsEngineRepository.readGraphicsHwuiInfo()
    suspend fun setUpdatableGameDriver(mode: String): Boolean = LynxGraphicsEngineRepository.setUpdatableGameDriver(mode)
    suspend fun setHwuiRenderer(backend: String): Boolean = LynxGraphicsEngineRepository.setHwuiRenderer(backend)
    suspend fun readPerAppGraphicsRules(context: Context): List<PerAppGraphicsRule> = LynxGraphicsEngineRepository.readPerAppGraphicsRules(context)
    suspend fun savePerAppGraphicsRule(rule: PerAppGraphicsRule, context: Context): Boolean = LynxGraphicsEngineRepository.savePerAppGraphicsRule(rule, context)
    suspend fun deletePerAppGraphicsRule(packageName: String, context: Context): Boolean = LynxGraphicsEngineRepository.deletePerAppGraphicsRule(packageName, context)
    suspend fun setSurfaceFlingerLatch(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setSurfaceFlingerLatch(enabled)
    suspend fun setForceMsaa(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setForceMsaa(enabled)
    suspend fun setOemThrottlerShield(oemThrottler: String, disable: Boolean): Boolean = LynxGraphicsEngineRepository.setOemThrottlerShield(oemThrottler, disable)
    suspend fun setDcDimming(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setDcDimming(enabled)
    suspend fun readGraphicsCapabilities(): com.noir.lynx.hardware.GraphicsCapabilities = withContext(Dispatchers.IO) {
        try {
            val gpu = com.noir.lynx.hardware.GpuCapabilityDetector.detect()
            val disp = com.noir.lynx.hardware.DisplayCapabilityDetector.detect()
            com.noir.lynx.hardware.GraphicsCapabilities(
                gpuVendor = gpu.vendor,
                gpuModel = gpu.model,
                glesVersion = gpu.glesVersion,
                driverVersion = gpu.driverVersion,
                vulkanVersion = gpu.vulkanVersion,
                vulkanDriverId = gpu.vulkanDriverId,
                backend = gpu.backend,
                gpuTempNode = gpu.tempNode,
                memBusNodes = gpu.busNodes,
                displayModes = disp.displayModes,
                hdrTypes = disp.hdrTypes,
                wideColor = disp.wideColor,
                maxLuminanceNits = disp.maxLuminanceNits,
                hasKcal = disp.hasKcal,
                dcDimmingNode = disp.dcDimmingNode,
                nodes = gpu.nodeStatuses,
                isSpoofed = gpu.isSpoofed,
                spoofedGpuModel = gpu.spoofedGpuModel,
                spoofedSoc = gpu.spoofedSoc,
                groundTruthSoc = gpu.groundTruthSoc,
                groundTruthGpu = gpu.groundTruthGpu,
                gpuDriverPath = gpu.gpuDriverPath,
                displayDpi = disp.displayDpi,
                displayDensity = disp.displayDensity,
                displayColorMode = disp.displayColorMode,
                surfaceFlingerHwc = disp.surfaceFlingerHwc,
                vulkanFeatures = gpu.vulkanFeatures
            )
        } catch (e: Exception) {
            com.noir.lynx.hardware.GraphicsCapabilities()
        }
    }

    suspend fun readDisplayPipeline(): com.noir.lynx.display.DisplayPipelineInfo = withContext(Dispatchers.IO) {
        try {
            com.noir.lynx.display.DisplayPipelineReader.read()
        } catch (e: Exception) {
            com.noir.lynx.display.DisplayPipelineInfo()
        }
    }

    suspend fun startLabRecording(pkg: String, scope: kotlinx.coroutines.CoroutineScope) {
        com.noir.lynx.lab.FrameSampler.startRecording(pkg, scope)
    }

    suspend fun stopLabRecording(context: android.content.Context, targetHz: Int): com.noir.lynx.lab.FrameSessionReport = withContext(Dispatchers.IO) {
        val report = com.noir.lynx.lab.FrameSampler.stopRecording(targetHz)
        com.noir.lynx.lab.SessionStore.saveSession(context, report)
        report
    }

    suspend fun listLabSessions(context: android.content.Context): List<com.noir.lynx.lab.FrameSessionReport> = withContext(Dispatchers.IO) {
        com.noir.lynx.lab.SessionStore.listSessions(context)
    }

    suspend fun exportLabSession(context: android.content.Context, report: com.noir.lynx.lab.FrameSessionReport): String? = withContext(Dispatchers.IO) {
        com.noir.lynx.lab.SessionStore.exportToDownload(context, report)
    }



    suspend fun readDisplayCalibration(): DisplayCalibrationInfo = withContext(Dispatchers.IO) {
        try {
            val script = """
                kcal_dir=""
                if [ -d /sys/devices/platform/kcal_ctrl.0 ]; then
                    kcal_dir="/sys/devices/platform/kcal_ctrl.0"
                elif [ -d /sys/module/msm_fb/parameters ]; then
                    kcal_dir="/sys/module/msm_fb/parameters"
                fi

                echo "KCAL:${'$'}kcal_dir"
            """.trimIndent()

            val res = Shell.cmd(script).exec()
            val line = res.out.firstOrNull()?.trim() ?: ""
            val kcalDir = line.substringAfter("KCAL:").trim()

            var kcalSupported = false
            var kcalEnabled = false
            var r = 256
            var g = 256
            var b = 256
            var sat = 256
            var v = 256
            var cont = 256
            var hue = 0

            if (kcalDir.isNotEmpty() && Regex("^/sys/[A-Za-z0-9._/-]+$").matches(kcalDir)) {
                val qDir = com.noir.lynx.core.shell.ShellEscape.quote(kcalDir)
                val probe = Shell.cmd(
                    """
                    if [ -d $qDir ]; then
                        echo "OK:1"
                        echo "EN:${'$'}(cat $qDir/kcal_enable 2>/dev/null)"
                        echo "RGB:${'$'}(cat $qDir/kcal 2>/dev/null)"
                        echo "SAT:${'$'}(cat $qDir/kcal_sat 2>/dev/null)"
                        echo "VAL:${'$'}(cat $qDir/kcal_val 2>/dev/null)"
                        echo "CONT:${'$'}(cat $qDir/kcal_cont 2>/dev/null)"
                        echo "HUE:${'$'}(cat $qDir/kcal_hue 2>/dev/null)"
                    fi
                    """.trimIndent()
                ).exec().out
                if (probe.any { it.trim() == "OK:1" }) {
                    kcalSupported = true
                    probe.forEach { pLine ->
                        when {
                            pLine.startsWith("EN:") -> kcalEnabled = pLine.removePrefix("EN:").trim() == "1"
                            pLine.startsWith("RGB:") -> {
                                val rgbParts = pLine.removePrefix("RGB:").trim().split(Regex("\\s+"))
                                if (rgbParts.size >= 3) {
                                    r = rgbParts[0].toIntOrNull() ?: 256
                                    g = rgbParts[1].toIntOrNull() ?: 256
                                    b = rgbParts[2].toIntOrNull() ?: 256
                                }
                            }
                            pLine.startsWith("SAT:") -> sat = pLine.removePrefix("SAT:").trim().toIntOrNull() ?: 256
                            pLine.startsWith("VAL:") -> v = pLine.removePrefix("VAL:").trim().toIntOrNull() ?: 256
                            pLine.startsWith("CONT:") -> cont = pLine.removePrefix("CONT:").trim().toIntOrNull() ?: 256
                            pLine.startsWith("HUE:") -> hue = pLine.removePrefix("HUE:").trim().toIntOrNull() ?: 0
                        }
                    }
                }
            }

            DisplayCalibrationInfo(
                isKcalSupported = kcalSupported,
                kcalUnsupportedReason = if (!kcalSupported) "Driver KCAL platform tidak terpasang di kernel ini (KCAL node tidak ditemukan)" else "",
                kcalEnabled = kcalEnabled,
                red = r,
                green = g,
                blue = b,
                saturation = sat,
                value = v,
                contrast = cont,
                hue = hue
            )
        } catch (e: Exception) {
            DisplayCalibrationInfo()
        }
    }

    suspend fun setKcalParams(enabled: Boolean, r: Int, g: Int, b: Int, sat: Int, v: Int, cont: Int, hue: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = "/sys/devices/platform/kcal_ctrl.0"
            val qDir = com.noir.lynx.core.shell.ShellEscape.quote(dir)
            if (Shell.cmd("[ -d $qDir ] && echo 1").exec().out.firstOrNull() != "1") return@withContext false

            val resetDe = if (enabled && (r != 256 || g != 256 || b != 256 || sat != 256 || v != 256 || cont != 256 || hue != 0)) {
                "settings put secure display_engine_mode 0 2>/dev/null || true"
            } else ""

            val cmd = """
                echo "${if (enabled) 1 else 0}" > $dir/kcal_enable 2>/dev/null
                echo "$r $g $b" > $dir/kcal 2>/dev/null
                echo "$sat" > $dir/kcal_sat 2>/dev/null
                echo "$v" > $dir/kcal_val 2>/dev/null
                echo "$cont" > $dir/kcal_cont 2>/dev/null
                echo "$hue" > $dir/kcal_hue 2>/dev/null
                echo "0" > $dir/kcal_invert 2>/dev/null
                $resetDe
            """.trimIndent()
            Shell.cmd(cmd).exec().isSuccess
        } catch (e: Exception) {
            false
        }
    }

    suspend fun readSupportedRefreshRates(): List<Int> = withContext(Dispatchers.IO) {
        try {
            val context = LynxApp.instance

            // 1. Android Framework Display.supportedModes (API Ground Truth)
            val frameworkModes = try {
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
                val display = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    try { context.display } catch (_: Exception) { null }
                } else null
                val targetDisplay = display ?: dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: dm?.displays?.firstOrNull()
                targetDisplay?.supportedModes?.map { kotlin.math.round(it.refreshRate).toInt() }?.distinct()?.filter { it in 48..240 }?.sorted()
            } catch (_: Exception) { null }

            if (!frameworkModes.isNullOrEmpty() && frameworkModes.size > 1) {
                return@withContext frameworkModes
            }

            // 2. Shell SurfaceFlinger physical modes (Ultra-reliable Multi-SoC)
            val sfOut = Shell.cmd("dumpsys SurfaceFlinger 2>/dev/null | grep -E 'refreshRate=[0-9]+|id=[0-9]+.*refreshRate='").exec().out.joinToString(" ")
            val sfRates = Regex("""refreshRate=([0-9]+(?:\.[0-9]+)?)\s*Hz""").findAll(sfOut)
                .mapNotNull { it.groupValues[1].toFloatOrNull()?.let { f -> kotlin.math.round(f).toInt() } }
                .filter { it in 48..240 }
                .distinct()
                .sorted()
                .toList()

            if (sfRates.isNotEmpty() && sfRates.size > 1) {
                return@withContext sfRates
            }

            // 3. Shell dumpsys display supportedModes
            val dispOut = Shell.cmd("dumpsys display 2>/dev/null | grep -E 'supportedModes|fps=[0-9]+'").exec().out.joinToString(" ")
            val dispRates = Regex("""fps=([0-9]+(?:\.[0-9]+)?)""").findAll(dispOut)
                .mapNotNull { it.groupValues[1].toFloatOrNull()?.let { f -> kotlin.math.round(f).toInt() } }
                .filter { it in 48..240 }
                .distinct()
                .sorted()
                .toList()

            if (dispRates.isNotEmpty() && dispRates.size > 1) {
                return@withContext dispRates
            }

            if (!frameworkModes.isNullOrEmpty()) {
                return@withContext frameworkModes
            }

            if (sfRates.isNotEmpty()) {
                return@withContext sfRates
            }

            if (dispRates.isNotEmpty()) {
                return@withContext dispRates
            }

            val active = readDisplayRefreshRate()
            listOf(if (active > 0) active else 60)
        } catch (e: Exception) {
            val active = try { readDisplayRefreshRate() } catch (_: Exception) { 60 }
            listOf(if (active > 0) active else 60)
        }
    }

    suspend fun readDisplayCapabilityInfo(): DisplayCapabilityInfo = withContext(Dispatchers.IO) {
        try {
            val panelRates = readSupportedRefreshRates()
            val activeHz = readDisplayRefreshRate()
            DisplayCapabilityInfo(
                panelModes = panelRates,
                systemAllowedModes = panelRates,
                gameRequestedHz = activeHz,
                activePresentationHz = if (activeHz > 0) activeHz else (panelRates.firstOrNull() ?: 60)
            )
        } catch (e: Exception) {
            DisplayCapabilityInfo()
        }
    }

    private const val FPS_UNLOCKER_ORIG_REFRESH = "/dev/lynx_fps_unlocker_orig_refresh"

    suspend fun setForcedFpsUnlocker(hz: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val prefs = LynxApp.instance.getSharedPreferences("lynx_display_prefs", Context.MODE_PRIVATE)
            if (hz > 0) {
                val panelMax = readSupportedRefreshRates().maxOrNull() ?: readDisplayRefreshRate().takeIf { it > 0 } ?: 120
                if (hz > panelMax) {
                    return@withContext false
                }
                val safeHz = hz.coerceIn(48, panelMax)
                val script = """
                    if [ ! -f "$FPS_UNLOCKER_ORIG_REFRESH" ]; then
                        : > "$FPS_UNLOCKER_ORIG_REFRESH"
                        for pair in system:min_refresh_rate system:peak_refresh_rate system:user_refresh_rate secure:user_refresh_rate global:min_refresh_rate global:peak_refresh_rate global:user_refresh_rate; do
                            ns="${'$'}{pair%%:*}"
                            k="${'$'}{pair#*:}"
                            ov=${'$'}(settings get "${'$'}ns" "${'$'}k" 2>/dev/null | tr -d '\r\n')
                            [ "${'$'}ov" = "null" ] || [ -z "${'$'}ov" ] && ov="__UNSET__"
                            printf '%s|%s|%s\n' "${'$'}ns" "${'$'}k" "${'$'}ov" >> "$FPS_UNLOCKER_ORIG_REFRESH"
                        done
                        chmod 600 "$FPS_UNLOCKER_ORIG_REFRESH" 2>/dev/null
                    fi
                    applied=0
                    settings put system peak_refresh_rate $safeHz.0 2>/dev/null && applied=1
                    settings put system min_refresh_rate $safeHz.0 2>/dev/null && applied=1
                    settings put system user_refresh_rate $safeHz 2>/dev/null && applied=1
                    settings put secure user_refresh_rate $safeHz 2>/dev/null && applied=1
                    settings put global min_refresh_rate $safeHz.0 2>/dev/null && applied=1
                    settings put global peak_refresh_rate $safeHz.0 2>/dev/null && applied=1
                    settings put global user_refresh_rate $safeHz 2>/dev/null && applied=1
                    [ "${'$'}applied" = "1" ] && echo ok
                """.trimIndent()
                val r = Shell.cmd(script).exec()
                val ok = r.isSuccess && r.out.any { it.trim() == "ok" }
                if (ok) prefs.edit().putInt("forced_fps_unlocker_hz", safeHz).apply()
                ok
            } else {
                // Restore exact snapshot with </dev/null so cmd settings never fails Binder stdin transaction.
                val script = """
                    if [ -f "$FPS_UNLOCKER_ORIG_REFRESH" ]; then
                        while IFS='|' read -r ns key val; do
                            [ -z "${'$'}ns" ] || [ -z "${'$'}key" ] && continue
                            if [ "${'$'}val" = "__UNSET__" ] || [ -z "${'$'}val" ]; then
                                settings delete "${'$'}ns" "${'$'}key" </dev/null 2>/dev/null
                            else
                                settings put "${'$'}ns" "${'$'}key" "${'$'}val" </dev/null 2>/dev/null
                            fi
                        done < "$FPS_UNLOCKER_ORIG_REFRESH"
                        rm -f "$FPS_UNLOCKER_ORIG_REFRESH" 2>/dev/null
                    fi
                    echo ok
                """.trimIndent()
                val r = Shell.cmd(script).exec()
                val ok = r.isSuccess && r.out.any { it.trim() == "ok" }
                if (ok) prefs.edit().putInt("forced_fps_unlocker_hz", 0).apply()
                ok
            }
        } catch (_: Exception) { false }
    }

    suspend fun readForcedFpsUnlocker(): Int = withContext(Dispatchers.IO) {
        try {
            val prefs = LynxApp.instance.getSharedPreferences("lynx_display_prefs", Context.MODE_PRIVATE)
            prefs.getInt("forced_fps_unlocker_hz", 0)
        } catch (e: Exception) { 0 }
    }
}
