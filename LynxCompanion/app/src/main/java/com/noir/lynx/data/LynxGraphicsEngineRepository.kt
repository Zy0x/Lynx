package com.noir.lynx.data
import android.content.Context
import java.io.File
import com.noir.lynx.LynxApp
import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
internal object LynxGraphicsEngineRepository {
    suspend fun readGraphicsHwuiInfo(): GraphicsHwuiInfo = withContext(Dispatchers.IO) {
        try {
            val pm = try { LynxApp.instance.packageManager } catch (_: Exception) { null }
            val systemFeatures = try { pm?.systemAvailableFeatures?.mapNotNull { it.name } } catch (_: Exception) { null } ?: emptyList()

            // In-process fast detection of OEM game throttler
            var oem = ""
            if (pm != null) {
                if (try { pm.getPackageInfo("com.xiaomi.joyose", 0) != null } catch (_: Exception) { false }) oem = "Xiaomi Joyose"
                else if (try { pm.getPackageInfo("com.samsung.android.game.gos", 0) != null } catch (_: Exception) { false }) oem = "Samsung GOS"
                else if (try { pm.getPackageInfo("com.transsion.darwin", 0) != null } catch (_: Exception) { false }) oem = "Transsion Darwin Engine"
                else if (try { pm.getPackageInfo("com.oplus.performance", 0) != null } catch (_: Exception) { false }) oem = "BBK GPA / GuardElf"
            }

            val script = """
                echo "driver:${'$'}(settings get global updatable_driver_all_apps 2>/dev/null | tr -d ' \n')"
                echo "renderer:${'$'}(getprop debug.hwui.renderer 2>/dev/null | tr -d ' \n')"
                echo "angle_all:${'$'}(settings get global angle_gl_driver_all_angle 2>/dev/null | tr -d ' \n')"
                echo "latch:${'$'}(getprop debug.sf.latch_unsignaled 2>/dev/null | tr -d ' \n')"
                echo "backpressure:${'$'}(getprop debug.sf.disable_backpressure 2>/dev/null | tr -d ' \n')"
                msaa=${'$'}(getprop debug.egl.force_msaa 2>/dev/null | tr -d ' \n')
                [ -z "${'$'}msaa" ] && msaa=${'$'}(settings get global force_msaa 2>/dev/null | tr -d ' \n')
                echo "msaa:${'$'}msaa"
                dc=""
                for d in /sys/devices/virtual/graphics/fb0/dc_dimming /sys/class/drm/card0-DSI-1/dc_dimming /sys/kernel/display/dc_dimming; do
                    if [ -f "${'$'}d" ]; then dc="${'$'}d"; break; fi
                done
                echo "dc:${'$'}dc"

                # Partial cache inventory only; games may keep caches in other locations.
                sc_kb=${'$'}(du -sk /data/user_de/0/*/cache/*shader* /data/data/*/cache/*shader* /data/data/*/code_cache/*shader* 2>/dev/null | awk '{s+=${'$'}1; c++} END {print s "|" c}')
                echo "scache:${'$'}sc_kb"

                # Vulkan support probe (wildcard ICD covers vulkan.mt*, vulkan.adreno*, vulkan.exynos*, vulkan.mali*, etc.)
                vk_probe=0
                if [ -c "/dev/kgsl-3d0" ] || [ -c "/dev/mali0" ] || ls /vendor/lib64/hw/vulkan*.so /vendor/lib/hw/vulkan*.so /system/vendor/lib64/hw/vulkan*.so /odm/lib64/hw/vulkan*.so >/dev/null 2>&1; then
                    vk_probe=1
                fi
                echo "vk:${'$'}vk_probe"

                # ANGLE support probe
                angle_probe=0
                if [ -d "/apex/com.android.angle" ] || [ -d "/system/apex/com.android.angle" ] || [ -f "/vendor/lib64/egl/libGLESv2_angle.so" ] || [ -f "/system/lib64/egl/libGLESv2_angle.so" ] || [ -f "/system/lib/egl/libGLESv2_angle.so" ]; then
                    angle_probe=1
                elif settings list global 2>/dev/null | grep -qi "angle"; then
                    angle_probe=1
                fi
                echo "angle:${'$'}angle_probe"

                echo "tex_cache:${'$'}(getprop ro.hwui.texture_cache_size 2>/dev/null | tr -d ' \n')"
                echo "async_shader:${'$'}(getprop debug.hwui.use_gpu_pixel_buffers 2>/dev/null | tr -d ' \n')"
                echo "pure_vsync:${'$'}(getprop debug.cpurend.vsync 2>/dev/null | tr -d ' \n')"
                echo "egl_mf:${'$'}(getprop debug.egl.blobcache.multifile 2>/dev/null | tr -d ' \n')"
                echo "egl_mf_ro:${'$'}(getprop ro.egl.blobcache.multifile 2>/dev/null | tr -d ' \n')"
                echo "egl_mf_lim:${'$'}(getprop debug.egl.blobcache.multifile_limit 2>/dev/null | tr -d ' \n')"
                echo "hwui_hint:${'$'}(getprop debug.hwui.use_hint_manager 2>/dev/null | tr -d ' \n')"
                echo "hwui_skip:${'$'}(getprop debug.hwui.skip_empty_damage 2>/dev/null | tr -d ' \n')"
                uclamp_ok=0
                if [ -e /dev/cpuctl/top-app/cpu.uclamp.min ] || [ -e /sys/fs/cgroup/top-app/cpu.uclamp.min ] || [ -e /proc/sys/kernel/sched_util_clamp_min ]; then
                    uclamp_ok=1
                fi
                echo "uclamp_ok:${'$'}uclamp_ok"
                echo "gl_bp:${'$'}(getprop debug.sf.enable_gl_backpressure 2>/dev/null | tr -d ' \n')"
                echo "sf_sat:${'$'}(getprop persist.sys.sf.color_saturation 2>/dev/null | tr -d ' \n')"
                dumpsys SurfaceFlinger 2>/dev/null | grep -E 'CLIENT|DEVICE' | head -n 40 | sed 's/^/sf_layer:/'
            """.trimIndent()
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            val res = Shell.cmd(script).exec()
            var driver = "default"; var renderer = "auto"; var angleAll = false; var latch = false; var disableBackpressure = false; var msaa = false
            var isDcSupported = false; var dcEnabled = false
            var shaderBytes = 0L; var shaderCount = 0
            var isVulkanFromShell = false
            var isAngleFromShell = false
            var textureCacheMb = 72
            var asyncShaderOn = false
            var pureHwVsync = false
            var eglMfRaw = ""; var eglMfRoRaw = ""; var eglMfLimitBytes = 0L
            var hwuiHintOn = false
            var hwuiSkipDmgOn = true
            var kernelSupportsUclamp = false
            var glBackpressureOn = true
            var colorSatRaw = ""
            val sfLayerLines = mutableListOf<String>()

            for (line in res.out) {
                val t = line.trim()
                when {
                    t.startsWith("driver:") -> {
                        val dVal = t.removePrefix("driver:")
                        driver = if (dVal == "1") "all_apps" else "default"
                    }
                    t.startsWith("renderer:") -> {
                        val rVal = t.removePrefix("renderer:")
                        if (!angleAll) renderer = if (rVal.isNotBlank()) rVal else "auto"
                    }
                    t.startsWith("angle_all:") -> {
                        if (t.removePrefix("angle_all:") == "1") {
                            angleAll = true
                            renderer = "angle"
                        }
                    }
                    t.startsWith("latch:") -> latch = t.removePrefix("latch:") == "1"
                    t.startsWith("backpressure:") -> disableBackpressure = t.removePrefix("backpressure:") == "1"
                    t.startsWith("msaa:") -> msaa = t.removePrefix("msaa:") == "1"
                    t.startsWith("dc:") -> {
                        val dcPath = t.removePrefix("dc:")
                        if (dcPath.isNotBlank()) {
                            isDcSupported = true
                            dcEnabled = Shell.cmd("cat '$dcPath' 2>/dev/null").exec().out.firstOrNull()?.trim() == "1"
                        }
                    }
                    t.startsWith("scache:") -> {
                        val parts = t.removePrefix("scache:").split("|")
                        val kb = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: 0L
                        shaderBytes = kb * 1024L
                        shaderCount = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                    }
                    t.startsWith("vk:") -> isVulkanFromShell = t.removePrefix("vk:") == "1"
                    t.startsWith("angle:") -> isAngleFromShell = t.removePrefix("angle:") == "1"
                    t.startsWith("tex_cache:") -> textureCacheMb = t.removePrefix("tex_cache:").toIntOrNull() ?: 72
                    t.startsWith("async_shader:") -> asyncShaderOn = t.removePrefix("async_shader:") == "true"
                    t.startsWith("pure_vsync:") -> pureHwVsync = t.removePrefix("pure_vsync:") == "false"
                    t.startsWith("egl_mf:") -> eglMfRaw = t.removePrefix("egl_mf:")
                    t.startsWith("egl_mf_ro:") -> eglMfRoRaw = t.removePrefix("egl_mf_ro:")
                    t.startsWith("egl_mf_lim:") -> eglMfLimitBytes = t.removePrefix("egl_mf_lim:").toLongOrNull() ?: 0L
                    t.startsWith("hwui_hint:") -> {
                        val v = t.removePrefix("hwui_hint:")
                        hwuiHintOn = v == "true" || v == "1"
                    }
                    t.startsWith("hwui_skip:") -> {
                        val v = t.removePrefix("hwui_skip:")
                        hwuiSkipDmgOn = v.isEmpty() || (v != "false" && v != "0")
                    }
                    t.startsWith("uclamp_ok:") -> {
                        kernelSupportsUclamp = t.removePrefix("uclamp_ok:") == "1"
                    }
                    t.startsWith("gl_bp:") -> {
                        val v = t.removePrefix("gl_bp:")
                        glBackpressureOn = v.isEmpty() || (v != "0" && !v.equals("false", ignoreCase = true))
                    }
                    t.startsWith("sf_sat:") -> colorSatRaw = t.removePrefix("sf_sat:")
                    t.startsWith("sf_layer:") -> sfLayerLines.add(t.removePrefix("sf_layer:"))
                }
            }

            val vkDirs = listOf("/vendor/lib64/hw", "/vendor/lib/hw", "/system/vendor/lib64/hw", "/system/vendor/lib/hw", "/odm/lib64/hw", "/odm/lib/hw")
            val hasVulkanHardware = systemFeatures.any { it.contains("vulkan", ignoreCase = true) } ||
                File("/dev/kgsl-3d0").exists() ||
                File("/dev/mali0").exists() ||
                hasVulkanIcdInDirs(vkDirs)

            val isVulkan = hasVulkanHardware || isVulkanFromShell || caps.isVulkanSupported
            val isGraphite = caps.isGraphiteSupported

            val hasAngleHardware = (android.os.Build.VERSION.SDK_INT >= 29) && (
                systemFeatures.any { it.contains("angle", ignoreCase = true) } ||
                File("/apex/com.android.angle").exists() ||
                File("/system/apex/com.android.angle").exists() ||
                File("/vendor/lib64/egl/libGLESv2_angle.so").exists() ||
                File("/system/lib64/egl/libGLESv2_angle.so").exists() ||
                File("/system/lib/egl/libGLESv2_angle.so").exists()
            )
            val isAngle = caps.isAngleSupported || ((android.os.Build.VERSION.SDK_INT >= 29) && isVulkan && (hasAngleHardware || isAngleFromShell))

            // Read current display resolution for esports scaler
            val (nativeRes, activeRes, nativeDpi) = try {
                val wmOut = Shell.cmd("wm size; wm density").exec().out.joinToString("\n")
                val physicalMatch = Regex("Physical size:\\s*(\\d+x\\d+)").find(wmOut)
                val overrideMatch = Regex("Override size:\\s*(\\d+x\\d+)").find(wmOut)
                val physDpi = Regex("Physical density:\\s*(\\d+)").find(wmOut)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val physical = physicalMatch?.groupValues?.get(1) ?: ""
                val current = overrideMatch?.groupValues?.get(1) ?: physical
                Triple(physical, current, physDpi)
            } catch (_: Exception) { Triple("", "", 0) }

            val isDownscaleActive = nativeRes.isNotEmpty() && activeRes.isNotEmpty() && nativeRes != activeRes

            val forcedFps = try {
                val prefs = LynxApp.instance.getSharedPreferences("lynx_display_prefs", Context.MODE_PRIVATE)
                prefs.getInt("forced_fps_unlocker_hz", 0)
            } catch (_: Exception) { 0 }

            val eglMultifileEnabled = when {
                eglMfRaw.isNotBlank() -> eglMfRaw == "true" || eglMfRaw == "1"
                eglMfRoRaw.isNotBlank() -> eglMfRoRaw == "true" || eglMfRoRaw == "1"
                else -> false
            }
            val adaptiveLimitMb = (computeAdaptiveEglBlobCacheLimitBytes(readTotalRamMb()) / (1024L * 1024L)).toInt()
            val resolvedEglLimitMb = if (eglMfLimitBytes > 0L) (eglMfLimitBytes / (1024L * 1024L)).toInt().coerceAtLeast(1) else adaptiveLimitMb
            val (glesFallback, glesReason) = detectGlesClientFallback(sfLayerLines, colorSatRaw)

            GraphicsHwuiInfo(
                updatableGameDriver = driver,
                hwuiRenderer = renderer,
                surfaceFlingerLatchUnsignaled = latch,
                surfaceFlingerDisableBackpressure = disableBackpressure,
                force4xMsaa = msaa,
                detectedOemThrottler = oem,
                isDcDimmingSupported = isDcSupported,
                dcDimmingEnabled = dcEnabled,
                shaderCacheSizeBytes = shaderBytes,
                shaderCacheCount = shaderCount,
                isVulkanSupported = isVulkan || caps.isVulkanSupported,
                isGraphiteSupported = isGraphite || caps.isGraphiteSupported,
                isAngleSupported = isAngle || caps.isAngleSupported,
                textureCacheMb = textureCacheMb,
                asyncShaderPipelineEnabled = asyncShaderOn,
                pureHwVsyncEnabled = pureHwVsync,
                isEsportsDownscaleActive = isDownscaleActive,
                nativeResolution = nativeRes,
                activeResolution = activeRes,
                nativeDensity = nativeDpi,
                forcedFpsUnlockerHz = forcedFps,
                isTextureCacheSupported = caps.isTextureCacheSupported,
                isAsyncShaderSupported = caps.isAsyncShaderSupported,
                isPureHwVsyncSupported = caps.isPureHwVsyncSupported,
                isSfLatchSupported = caps.isSfLatchSupported,
                isSfDisableBackpressureSupported = caps.isSfDisableBackpressureSupported,
                eglMultifileCacheEnabled = eglMultifileEnabled,
                eglMultifileCacheLimitMb = resolvedEglLimitMb,
                isEglMultifileCacheSupported = caps.isEglMultifileCacheSupported,
                hwuiHintManagerEnabled = hwuiHintOn,
                isHwuiHintManagerSupported = caps.isHwuiHintManagerSupported && kernelSupportsUclamp,
                hwuiSkipEmptyDamageEnabled = hwuiSkipDmgOn,
                isHwuiSkipEmptyDamageSupported = caps.isHwuiSkipEmptyDamageSupported,
                isGameDriverSupported = caps.isGameDriverSupported,
                installedDriverPackages = caps.installedDriverPackages,
                glBackpressureEnabled = glBackpressureOn,
                isGlesClientFallback = glesFallback,
                glesFallbackReason = glesReason
            )
        } catch (e: Exception) {
            Log.e("LynxGraphicsEngine", "readGraphicsHwuiInfo failed", e)
            GraphicsHwuiInfo()
        }
    }

    internal fun parseAngleSelectionMap(pkgsRaw: String, valsRaw: String): Map<String, String> {
        val pkgs = pkgsRaw.split(",").map { it.trim() }.filter { it.isNotBlank() && it != "null" }
        val vals = valsRaw.split(",").map { it.trim() }.filter { it.isNotBlank() && it != "null" }
        if (pkgs.isEmpty() || pkgs.size != vals.size) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (i in pkgs.indices) {
            val driver = vals[i].lowercase()
            if (driver != "default") {
                result[pkgs[i]] = driver
            }
        }
        return result
    }

    internal fun formatAngleSelectionPairs(selection: Map<String, String>): Pair<String, String> {
        val clean = selection.entries
            .mapNotNull { (pkg, drv) ->
                val p = pkg.trim()
                val d = drv.trim().lowercase()
                if (p.isBlank() || d.isBlank() || d == "default") null else p to d
            }
        return clean.joinToString(",") { it.first } to clean.joinToString(",") { it.second }
    }

    suspend fun setUpdatableGameDriver(mode: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val isAll = mode == "all_apps"
            if (isAll && !com.noir.lynx.hardware.GraphicsPipelineProbe.detect().isGameDriverSupported) {
                return@withContext false
            }
            val script = """
                settings put global updatable_driver_all_apps ${if (isAll) 1 else 0}
                settings put global updatable_driver_production_all_apps ${if (isAll) 1 else 0}
                echo ok
            """.trimIndent()
            Shell.cmd(script).exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setHwuiRenderer(backend: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            val script = when (backend) {
                "auto" -> """
                    ${com.noir.lynx.hardware.GraphicsPipelineProbe.buildDeletePropCommand("debug.hwui.renderer")}
                    ${com.noir.lynx.hardware.GraphicsPipelineProbe.buildDeletePropCommand("debug.renderengine.backend")}
                    settings put global angle_gl_driver_all_angle 0 2>/dev/null || true
                """.trimIndent()
                "skiagl" -> """
                    setprop debug.hwui.renderer skiagl
                    setprop debug.renderengine.backend skiagl
                    settings put global angle_gl_driver_all_angle 0 2>/dev/null || true
                """.trimIndent()
                "skiavk" -> {
                    if (!caps.isVulkanSupported) return@withContext false
                    """
                        setprop debug.hwui.renderer skiavk
                        setprop debug.renderengine.backend skiavk
                        settings put global angle_gl_driver_all_angle 0 2>/dev/null || true
                    """.trimIndent()
                }
                "skiagraphite" -> {
                    if (!caps.isGraphiteSupported) return@withContext false
                    """
                        setprop debug.hwui.renderer skiagraphite
                        settings put global angle_gl_driver_all_angle 0 2>/dev/null || true
                    """.trimIndent()
                }
                "angle" -> {
                    if (!caps.isAngleSupported) return@withContext false
                    """
                        setprop debug.hwui.renderer skiagl
                        settings put global angle_gl_driver_all_angle 1 2>/dev/null || true
                    """.trimIndent()
                }
                else -> "setprop debug.hwui.renderer '$backend'"
            }
            Shell.cmd(script).exec().isSuccess
        } catch (e: Exception) { false }
    }

    val GAME_UNLOCK_PRESETS: List<GameUnlockPreset> = listOf(
        GameUnlockPreset(
            id = "none",
            label = "Nonaktif",
            manufacturer = "",
            brand = "",
            model = "",
            device = "",
            product = "",
            note = "Identitas perangkat bawaan HP"
        ),
        GameUnlockPreset(
            id = "rog8",
            label = "ROG Phone 8 Pro",
            manufacturer = "asus",
            brand = "asus",
            model = "ASUS_AI2401",
            device = "AI2401",
            product = "WW_AI2401",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "asus/WW_AI2401/ASUS_AI2401:14/UKQ1.230917.001/34.1420.1420.388:user/release-keys",
            category = "SD 8 Gen 3 Gaming",
            recommendedFor = "MLBB, CODM, HoK (PUBG 4.7.0: mentok Ultra)",
            note = "ASUS_AI2401 belum lolos whitelist 120 FPS PUBG 4.7.0 (uji live: mentok Ultra 40 FPS); gunakan S24 Ultra/X200 Pro untuk PUBG",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "rog9",
            label = "ROG Phone 9 Pro",
            manufacturer = "asus",
            brand = "asus",
            model = "ASUS_AI2501",
            device = "AI2501",
            product = "WW_AI2501",
            board = "sun",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8750",
            fingerprint = "asus/WW_AI2501/ASUS_AI2501:15/AQ3A.240829.003/35.1810.1810.220:user/release-keys",
            category = "SD 8 Elite Gaming",
            recommendedFor = "Genshin, WuWa, HSR (PUBG 4.7.0: mentok Ultra)",
            note = "ASUS_AI2501 belum lolos whitelist 120 FPS PUBG 4.7.0 (uji live: mentok Ultra 40 FPS); gunakan S24 Ultra/X200 Pro untuk PUBG",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830"
        ),
        GameUnlockPreset(
            id = "redmagic9",
            label = "RedMagic 9 Pro",
            manufacturer = "nubia",
            brand = "nubia",
            model = "NX769J",
            device = "NX769J",
            product = "NX769J",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "nubia/NX769J/NX769J:14/UKQ1.230917.001/20240514:user/release-keys",
            category = "SD 8 Gen 3 Esports",
            recommendedFor = "PUBGM 120, CODM 120, Free Fire",
            note = "Preset esports Nubia untuk unlock 120 FPS di game shooter & BR",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "redmagic10",
            label = "RedMagic 10 Pro",
            manufacturer = "nubia",
            brand = "nubia",
            model = "NX789J",
            device = "NX789J",
            product = "NX789J",
            board = "sun",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8750",
            fingerprint = "nubia/NX789J/NX789J:15/AQ3A.240812.002/20241118:user/release-keys",
            category = "SD 8 Elite Esports",
            recommendedFor = "PUBGM 120, CODM 120, WuWa, Delta Force",
            note = "Flagship esports RedMagic generasi terbaru SD 8 Elite untuk game kompetitif",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830"
        ),
        GameUnlockPreset(
            id = "s24u",
            label = "Galaxy S24 Ultra",
            manufacturer = "samsung",
            brand = "samsung",
            model = "SM-S928B",
            device = "e3q",
            product = "e3qxxx",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "samsung/e3qxxx/e3q:14/UP1A.231005.007/S928BXXU1AXCA:user/release-keys",
            category = "SD 8 Gen 3 Global",
            recommendedFor = "PUBGM, MLBB, Genshin, Game Global",
            note = "Whitelist paling luas di hampir semua game Global, Sea & Asia",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "s25u",
            label = "Galaxy S25 Ultra",
            manufacturer = "samsung",
            brand = "samsung",
            model = "SM-S938B",
            device = "pa3q",
            product = "pa3qxxx",
            board = "sun",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8750",
            fingerprint = "samsung/pa3qxxx/pa3q:15/AP3A.240905.015.A2/S938BXXU1AYA1:user/release-keys",
            category = "SD 8 Elite Global",
            recommendedFor = "PUBGM 120, CODM, Genshin, HSR",
            note = "Flagship Samsung 2025 untuk profil Ultra Extreme terbaru",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830"
        ),
        GameUnlockPreset(
            id = "xiaomi14",
            label = "Xiaomi 14 Pro",
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "23116PN5BC",
            device = "shennong",
            product = "shennong",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "Xiaomi/shennong/shennong:14/UKQ1.230804.001/OS1.0.32.0:user/release-keys",
            category = "SD 8 Gen 3 HyperOS",
            recommendedFor = "MLBB 120Hz, HoK 120Hz, PUBGM",
            note = "Sangat ampuh membuka 120Hz & grafis Ultra pada MLBB & HoK",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "xiaomi15",
            label = "Xiaomi 15 Pro",
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "24101PNB7C",
            device = "haotian",
            product = "haotian",
            board = "sun",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8750",
            fingerprint = "Xiaomi/haotian/haotian:15/AQ3A.240627.003/OS2.0.10.0:user/release-keys",
            category = "SD 8 Elite HyperOS",
            recommendedFor = "MLBB, HoK, WuWa, Genshin (PUBG 4.7.0: mentok Ultra)",
            note = "24101PNB7C belum lolos whitelist 120 FPS PUBG 4.7.0 (uji live: mentok Ultra 40 FPS); gunakan Xiaomi 14 Pro untuk PUBG",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830"
        ),
        GameUnlockPreset(
            id = "iqoo12",
            label = "iQOO 12",
            manufacturer = "vivo",
            brand = "vivo",
            model = "V2307A",
            device = "PD2307",
            product = "PD2307",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "vivo/PD2307/PD2307:14/UP1A.231005.007/compiler01041200:user/release-keys",
            category = "SD 8 Gen 3 Esports",
            recommendedFor = "PUBGM 120, MLBB, HoK, Free Fire",
            note = "Optimasi resmi esports MOBA & Battle Royale Frame Rate Tinggi",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "iqoo13",
            label = "iQOO 13",
            manufacturer = "vivo",
            brand = "vivo",
            model = "I2401",
            device = "PD2408",
            product = "PD2408F_EX",
            board = "sun",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8750",
            fingerprint = "vivo/PD2408F_EX/PD2408:15/AP3A.240905.015.A2/compiler11011200:user/release-keys",
            category = "SD 8 Elite Esports",
            recommendedFor = "PUBGM, MLBB 144Hz, HoK, CODM",
            note = "Target 144Hz & preset kompetitif iQOO generasi terbaru",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 830"
        ),
        GameUnlockPreset(
            id = "oneplus12",
            label = "OnePlus 12",
            manufacturer = "OnePlus",
            brand = "OnePlus",
            model = "CPH2581",
            device = "OP5929L1",
            product = "CPH2581",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            fingerprint = "OnePlus/CPH2581/OP5929L1:14/UKQ1.230924.001/U.17a2c10:user/release-keys",
            category = "SD 8 Gen 3 OxygenOS",
            recommendedFor = "PUBGM, CODM, Genshin, Apex",
            note = "Global model CPH2581 untuk game yang ketat terhadap region",
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 750"
        ),
        GameUnlockPreset(
            id = "k70ultra",
            label = "Redmi K70 Ultra (D9300+)",
            manufacturer = "Xiaomi",
            brand = "Redmi",
            model = "2407FRK8EC",
            device = "rothko",
            product = "rothko",
            board = "mt6989",
            hardware = "mt6989",
            socManufacturer = "MediaTek",
            socModel = "MT6989",
            fingerprint = "Redmi/rothko/rothko:14/UP1A.231005.007/OS1.0.28.0:user/release-keys",
            category = "Dimensity 9300+ Mali",
            recommendedFor = "PUBGM, MLBB, Genshin, HSR",
            note = "Flagship MediaTek ARM Mali — cocok bagi game yang mencocokkan famili Mali",
            gpuVendor = "ARM",
            gpuRenderer = "Immortalis-G720 MC12",
            isMaliFamily = true
        ),
        GameUnlockPreset(
            id = "x100pro",
            label = "vivo X100 Pro (D9300)",
            manufacturer = "vivo",
            brand = "vivo",
            model = "V2324A",
            device = "PD2324",
            product = "PD2324",
            board = "mt6989",
            hardware = "mt6989",
            socManufacturer = "MediaTek",
            socModel = "MT6989",
            fingerprint = "vivo/PD2324/PD2324:14/UP1A.231005.007/compiler01041200:user/release-keys",
            category = "Dimensity 9300 Mali",
            recommendedFor = "HoK, MLBB, PUBGM 90/120, WuWa",
            note = "Alternatif flagship MediaTek dengan dukungan penuh 90/120 FPS di game Asia",
            gpuVendor = "ARM",
            gpuRenderer = "Immortalis-G720 MC12",
            isMaliFamily = true
        ),
        GameUnlockPreset(
            id = "x200pro",
            label = "vivo X200 Pro (D9400)",
            manufacturer = "vivo",
            brand = "vivo",
            model = "V2405A",
            device = "PD2405",
            product = "PD2405",
            board = "mt6991",
            hardware = "mt6991",
            socManufacturer = "MediaTek",
            socModel = "MT6991",
            fingerprint = "vivo/PD2405/PD2405:15/AP3A.240905.015.A2/compiler10121200:user/release-keys",
            category = "Dimensity 9400 Mali",
            recommendedFor = "PUBGM 120, HoK 120, MLBB, WuWa",
            note = "Flagship MediaTek Immortalis-G925 terbaru — profil Mali paling aman & kuat",
            gpuVendor = "ARM",
            gpuRenderer = "Immortalis-G925 MC12",
            isMaliFamily = true
        ),
        GameUnlockPreset(
            id = "custom",
            label = "Profil Kustom...",
            manufacturer = "",
            brand = "",
            model = "",
            device = "",
            product = "",
            category = "Custom",
            recommendedFor = "Whitelist spesifik",
            note = "Atur sendiri Model, Brand, SoC & GPU Renderer tanpa menunggu update APK"
        )
    )

    val GPU_RENDERER_SAFE_PRESETS: List<Pair<String, String>> = listOf(
        "ARM::Immortalis-G925 MC12" to "Immortalis-G925 (Mali Safe)",
        "ARM::Immortalis-G720 MC12" to "Immortalis-G720 (Mali Safe)",
        "ARM::Mali-G715-Immortalis MC11" to "Mali-G715 (Mali Safe)",
        "Qualcomm::Adreno (TM) 830" to "Adreno 830 (SD 8 Elite)",
        "Qualcomm::Adreno (TM) 750" to "Adreno 750 (SD 8 Gen 3)"
    )

    val POPULAR_GAME_QUICK_PROFILES: List<PopularGameQuickProfile> = listOf(
        PopularGameQuickProfile(
            "com.tencent.ig", "PUBG Mobile Global", "s24u", 120, "Ultra Extreme 120 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Uji live 4.7.0: Smooth 120 FPS & HD 90 FPS (Tier 2). HDR masih ikut GPU/CPU asli; risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.pubg.krmobile", "PUBG Mobile KR", "s24u", 120, "Ultra Extreme 120 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Memakai profil S24 Ultra (Tier 2). Risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.rekoo.pubgm", "PUBG Mobile TW", "s24u", 120, "Ultra Extreme 120 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Memakai profil S24 Ultra (Tier 2). Risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.vng.pubgmobile", "PUBG Mobile VN", "s24u", 120, "Ultra Extreme 120 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Memakai profil S24 Ultra (Tier 2). Risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.mobile.legends", "Mobile Legends", "iqoo13", 120, "Ultra 120/144 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Stabilitas hook tercatat di RC579; hasil menu 120/144 FPS belum diuji ulang di patch terbaru."
        ),
        PopularGameQuickProfile(
            "com.activision.callofduty.shooter", "Call of Duty Mobile", "redmagic10", 120, "Ultra 120 FPS BR/MP",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Target Ultra 120 FPS MP/BR (sesuai kebijakan mode CODM). Risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.garena.game.codm", "CODM Garena", "redmagic10", 120, "Ultra 120 FPS BR/MP",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Target Ultra 120 FPS MP/BR (sesuai kebijakan mode CODM). Risiko anti-cheat sedang."
        ),
        PopularGameQuickProfile(
            "com.levelinfinite.sgameGlobal", "Honor of Kings", "iqoo13", 120, "Ultra 120 FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Membuka profil Ultra & FPS tinggi iQOO 13 (Tier 2). Pantau suhu & risiko anti-cheat."
        ),
        PopularGameQuickProfile(
            "com.miHoYo.GenshinImpact", "Genshin Impact", "s25u", 60, "Grafis Tertinggi · 60 resmi",
            maliPresetId = "x200pro", officialAndroidCapFps = 60, defaultTier = 2,
            honestNote = "Batas resmi Android 60 FPS (120 FPS hanya iOS). Anti-cheat HoYoverse ketat; pertimbangkan Tier 1 Stealth."
        ),
        PopularGameQuickProfile(
            "com.HoYoverse.hkrpgoversea", "Honkai: Star Rail", "s25u", 60, "Very High · 60 resmi",
            maliPresetId = "x200pro", officialAndroidCapFps = 60, defaultTier = 2,
            honestNote = "Batas resmi Android 60 FPS. Anti-cheat HoYoverse ketat; pertimbangkan Tier 1 Stealth."
        ),
        PopularGameQuickProfile(
            "com.kurogame.wutheringwaves.global", "Wuthering Waves", "rog9", 60, "Grafis Maks · 60 resmi",
            maliPresetId = "x200pro", officialAndroidCapFps = 60, defaultTier = 2,
            honestNote = "Batas resmi Android 60 FPS (120 FPS di PC/sebagian iOS). Pantau suhu pada SoC menengah."
        ),
        PopularGameQuickProfile(
            "com.dts.freefiremax", "Free Fire MAX", "rog9", 120, "Max + High FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Membuka profil grafis Max & High FPS flagship."
        ),
        PopularGameQuickProfile(
            "com.dts.freefireth", "Free Fire", "rog9", 120, "Max + High FPS",
            maliPresetId = "x200pro", officialAndroidCapFps = 120, defaultTier = 2,
            honestNote = "Membuka profil grafis Max & High FPS flagship."
        )
    )

    internal data class ParsedUnlockerConf(
        val pkg: String,
        val presetId: String,
        val deepProps: Boolean,
        val gpuSpoof: Boolean,
        val mainProcessOnly: Boolean,
        val gpuRenderer: String,
        val manufacturer: String = "",
        val brand: String = "",
        val model: String = "",
        val device: String = "",
        val product: String = "",
        val board: String = "",
        val hardware: String = "",
        val socManufacturer: String = "",
        val socModel: String = "",
        val fingerprint: String = ""
    )

    fun findUnlockPreset(id: String): GameUnlockPreset? =
        GAME_UNLOCK_PRESETS.firstOrNull { it.id == id && it.id != "none" && it.id != "custom" }

    private fun sanitizeConfField(raw: String, maxLen: Int = LynxCustomPresetCodec.MAX_FIELD_LEN): String =
        LynxCustomPresetCodec.sanitizeField(raw, maxLen)

    internal fun formatUnlockerConfLine(rule: PerAppGraphicsRule, preset: GameUnlockPreset?): String {
        val isCustom = rule.fpsUnlockPreset == "custom" || preset == null
        val presetId = if (isCustom) "custom" else sanitizeConfField(preset.id, 31)
        val manufacturer = sanitizeConfField(
            if (isCustom) rule.customManufacturer.ifBlank { rule.customBrand.ifBlank { "generic" } } else preset.manufacturer
        )
        val brand = sanitizeConfField(if (isCustom) rule.customBrand.ifBlank { manufacturer } else preset.brand)
        val model = sanitizeConfField(if (isCustom) rule.customModel else preset.model)
        val device = sanitizeConfField(if (isCustom) rule.customDevice.ifBlank { model } else preset.device)
        val product = sanitizeConfField(if (isCustom) rule.customProduct.ifBlank { device } else preset.product)
        val socModel = sanitizeConfField(if (isCustom) rule.customSocModel else preset.socModel)
        val socManuf = sanitizeConfField(
            if (isCustom) {
                rule.customSocManufacturer.ifBlank {
                    LynxCustomPresetCodec.inferSocManufacturer(socModel, rule.customBoard, rule.customHardware)
                }
            } else {
                preset.socManufacturer
            }
        )
        val board = sanitizeConfField(
            if (isCustom) {
                rule.customBoard.ifBlank {
                    socModel.ifBlank {
                        when (socManuf) {
                            "Qualcomm" -> "pineapple"
                            "MediaTek" -> "mt6989"
                            else -> ""
                        }
                    }
                }
            } else {
                preset.board
            }
        )
        val hardware = sanitizeConfField(
            if (isCustom) {
                rule.customHardware.ifBlank {
                    LynxCustomPresetCodec.inferHardware(socManuf, socModel, board)
                }
            } else {
                preset.hardware
            }
        )
        val fingerprint = sanitizeConfField(
            if (isCustom) {
                rule.customFingerprint.ifBlank {
                    LynxCustomPresetCodec.buildDefaultFingerprint(brand, product, device)
                }
            } else {
                preset.fingerprint
            },
            LynxCustomPresetCodec.MAX_FINGERPRINT_LEN
        )

        var flags = 1 // FLAG_JAVA_BUILD
        if (rule.unlockDeepProps) flags = flags or 2
        if (rule.unlockGpuSpoof) flags = flags or 4
        if (rule.unlockMainProcessOnly) flags = flags or 8

        val resolvedGpu = if (rule.unlockGpuSpoof) {
            val overrideVal = sanitizeConfField(rule.unlockGpuRendererOverride, LynxCustomPresetCodec.MAX_GPU_SPEC_LEN)
            val customGpu = sanitizeConfField(rule.customGpuRenderer, LynxCustomPresetCodec.MAX_GPU_SPEC_LEN)
            when {
                overrideVal.isNotBlank() -> overrideVal
                customGpu.isNotBlank() -> {
                    val (v, r) = LynxCustomPresetCodec.splitGpuSpec(customGpu)
                    LynxCustomPresetCodec.joinGpuSpec(v, r)
                }
                preset != null && preset.gpuRenderer.isNotBlank() -> {
                    LynxCustomPresetCodec.joinGpuSpec(preset.gpuVendor, preset.gpuRenderer)
                }
                else -> ""
            }
        } else {
            ""
        }

        return listOf(
            sanitizeConfField(rule.packageName, 127),
            presetId,
            manufacturer,
            brand,
            model,
            device,
            product,
            board,
            hardware,
            socManuf,
            socModel,
            fingerprint,
            flags.toString(),
            resolvedGpu
        ).joinToString("|")
    }

    internal fun parseUnlockerConfLineV3(line: String): ParsedUnlockerConf? {
        val trimmed = line.trim()
        if (trimmed.isBlank() || trimmed.startsWith("#")) return null
        val parts = trimmed.split("|")
        if (parts.size < 2) return null
        val pkg = parts[0].trim()
        val presetId = parts[1].trim()
        if (pkg.isBlank() || presetId.isBlank()) return null
        val flags = parts.getOrNull(12)?.trim()?.toIntOrNull()
        val deepProps = when {
            flags != null -> (flags and 2) != 0
            parts.size >= 12 -> true
            else -> false
        }
        val gpuSpoof = flags != null && (flags and 4) != 0
        val mainProcOnly = if (flags != null && (flags and 8) != 0) true else (flags == null || flags <= 3)
        val gpuRenderer = parts.getOrNull(13)?.trim().orEmpty()
        return ParsedUnlockerConf(
            pkg = pkg,
            presetId = presetId,
            deepProps = deepProps,
            gpuSpoof = gpuSpoof,
            mainProcessOnly = mainProcOnly,
            gpuRenderer = gpuRenderer,
            manufacturer = parts.getOrNull(2)?.trim().orEmpty(),
            brand = parts.getOrNull(3)?.trim().orEmpty(),
            model = parts.getOrNull(4)?.trim().orEmpty(),
            device = parts.getOrNull(5)?.trim().orEmpty(),
            product = parts.getOrNull(6)?.trim().orEmpty(),
            board = parts.getOrNull(7)?.trim().orEmpty(),
            hardware = parts.getOrNull(8)?.trim().orEmpty(),
            socManufacturer = parts.getOrNull(9)?.trim().orEmpty(),
            socModel = parts.getOrNull(10)?.trim().orEmpty(),
            fingerprint = parts.getOrNull(11)?.trim().orEmpty()
        )
    }

    internal fun parseUnlockerConfLine(line: String): Pair<String, Pair<String, Boolean>>? {
        val parsed = parseUnlockerConfLineV3(line) ?: return null
        return parsed.pkg to (parsed.presetId to parsed.deepProps)
    }

    internal fun parseUnlockerHookEventLine(line: String): UnlockerHookEvent? {
        val trimmed = line.trim()
        if (trimmed.isBlank()) return null
        val parts = trimmed.split("|")
        if (parts.size < 7) return null
        val epoch = parts[0].trim().toLongOrNull() ?: return null
        val pid = parts[1].trim().toIntOrNull() ?: return null
        val pkg = parts[2].trim()
        val presetId = parts[3].trim()
        val model = parts[4].trim()
        val flags = parts[5].trim().toIntOrNull() ?: return null
        val dlclosed = parts[6].trim() == "1"
        val gpuRenderer = parts.getOrNull(7)?.trim().orEmpty()
        if (pkg.isBlank()) return null
        return UnlockerHookEvent(
            epochSec = epoch,
            pid = pid,
            packageName = pkg,
            presetId = presetId,
            model = model,
            flags = flags,
            dlclosed = dlclosed,
            gpuRenderer = gpuRenderer
        )
    }

    internal fun formatGameOverlayValue(rule: PerAppGraphicsRule): String? {
        val effectiveFps = when {
            rule.unlockOverlayFps > 0 -> rule.unlockOverlayFps
            rule.targetRefreshRate > 0 -> rule.targetRefreshRate
            rule.fpsUnlockPreset != "none" -> 120
            else -> 0
        }
        val validScale = rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")
        if (effectiveFps <= 0 && !validScale) return null
        val sb = StringBuilder("mode=2")
        if (effectiveFps > 0) sb.append(",fps=").append(effectiveFps)
        if (validScale) sb.append(",downscaleFactor=").append(rule.unlockDownscaleFactor)
        return sb.toString()
    }

    internal data class ZygiskProbeState(
        val runtimeActive: Boolean = false,
        val needsReboot: Boolean = false,
        val variant: String = "Tidak Aktif",
        val fromModuleDir: Boolean = false
    )

    internal const val ZYGISK_PROBE_SHELL = """
MOD_VAR=""
MOD_UPDATE=0
if [ -d /data/adb/modules/zygisksu ] && [ ! -f /data/adb/modules/zygisksu/disable ] && [ ! -f /data/adb/modules/zygisksu/remove ]; then
    MOD_VAR="Zygisk Next"
    [ -f /data/adb/modules/zygisksu/update ] && MOD_UPDATE=1
elif [ -d /data/adb/modules/rezygisk ] && [ ! -f /data/adb/modules/rezygisk/disable ] && [ ! -f /data/adb/modules/rezygisk/remove ]; then
    MOD_VAR="ReZygisk"
    [ -f /data/adb/modules/rezygisk/update ] && MOD_UPDATE=1
elif [ -d /data/adb/modules/neozygisk ] && [ ! -f /data/adb/modules/neozygisk/disable ] && [ ! -f /data/adb/modules/neozygisk/remove ]; then
    MOD_VAR="NeoZygisk"
    [ -f /data/adb/modules/neozygisk/update ] && MOD_UPDATE=1
fi
PROC_VAR=""
for p in /proc/[0-9]*/comm; do
    IFS= read -r cname < "${'$'}p" 2>/dev/null || continue
    case "${'$'}cname" in
        rezygiskd*|rezygisk-ptrace*) PROC_VAR="ReZygisk"; break ;;
        neozygisk*) PROC_VAR="NeoZygisk"; break ;;
        zn-daemon*|zn-nsdaemon*|zn-zygisk*|zn_daemon*) PROC_VAR="Zygisk Next"; break ;;
        zygiskd*|zygisk-ptrace*) [ -z "${'$'}PROC_VAR" ] && PROC_VAR="Zygisk" ;;
    esac
done
MAGISK_ZYGISK=0
if command -v magisk >/dev/null 2>&1; then
    MZ_VAL=$(magisk --sqlite "SELECT value FROM settings WHERE key='zygisk';" 2>/dev/null | head -n 1 | tr -d '\r\n ')
    case "${'$'}MZ_VAL" in
        *value=1*|1) MAGISK_ZYGISK=1 ;;
        *value=0*|0) MAGISK_ZYGISK=0 ;;
        *) magisk --denylist status >/dev/null 2>&1 && MAGISK_ZYGISK=1 ;;
    esac
fi
ZYG_MAPS=0
for zp in $(pidof zygote64 zygote 2>/dev/null); do
    if [ -r "/proc/${'$'}zp/maps" ] && grep -qE 'zygisk|rezygisk|neozygisk|zn_loader|libzn' "/proc/${'$'}zp/maps" 2>/dev/null; then
        ZYG_MAPS=1
        break
    fi
done
echo "MOD_VAR=${'$'}MOD_VAR"
echo "MOD_UPDATE=${'$'}MOD_UPDATE"
echo "PROC_VAR=${'$'}PROC_VAR"
echo "MAGISK_ZYGISK=${'$'}MAGISK_ZYGISK"
echo "ZYG_MAPS=${'$'}ZYG_MAPS"
"""

    internal fun resolveZygiskProbe(
        modVar: String,
        modUpdate: Boolean,
        procVar: String,
        magiskZygisk: Boolean,
        zygoteMapsHit: Boolean
    ): ZygiskProbeState {
        val cleanMod = modVar.trim()
        val cleanProc = procVar.trim()
        val hasLiveProcess = cleanProc.isNotEmpty() || zygoteMapsHit
        val preferredVariant = when {
            cleanMod.isNotEmpty() -> cleanMod
            cleanProc.isNotEmpty() -> cleanProc
            magiskZygisk -> "Magisk Zygisk"
            zygoteMapsHit -> "Zygisk"
            else -> "Tidak Aktif"
        }
        return when {
            hasLiveProcess -> ZygiskProbeState(
                runtimeActive = true,
                needsReboot = false,
                variant = preferredVariant,
                fromModuleDir = cleanMod.isNotEmpty()
            )
            cleanMod.isNotEmpty() && modUpdate -> ZygiskProbeState(
                runtimeActive = false,
                needsReboot = true,
                variant = cleanMod,
                fromModuleDir = true
            )
            cleanMod.isNotEmpty() -> ZygiskProbeState(
                runtimeActive = true,
                needsReboot = false,
                variant = cleanMod,
                fromModuleDir = true
            )
            magiskZygisk -> ZygiskProbeState(
                runtimeActive = true,
                needsReboot = false,
                variant = "Magisk Zygisk",
                fromModuleDir = false
            )
            else -> ZygiskProbeState()
        }
    }

    internal fun parseUnlockerEngineHealthOutput(lines: List<String>): UnlockerEngineHealth {
        var modVar = ""
        var modUpdate = false
        var procVar = ""
        var magiskZygisk = false
        var zygMaps = false
        var soPresent = false
        var watchdogOn = false
        var masterOn = true
        var debugOn = false
        var inLog = false
        val hooks = mutableListOf<UnlockerHookEvent>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line == "---LOG---") {
                inLog = true
                continue
            }
            if (!inLog) {
                when {
                    line.startsWith("MOD_VAR=") -> modVar = line.substringAfter("=")
                    line.startsWith("MOD_UPDATE=") -> modUpdate = line.substringAfter("=") == "1"
                    line.startsWith("PROC_VAR=") -> procVar = line.substringAfter("=")
                    line.startsWith("MAGISK_ZYGISK=") -> magiskZygisk = line.substringAfter("=") == "1"
                    line.startsWith("ZYG_MAPS=") -> zygMaps = line.substringAfter("=") == "1"
                    line.startsWith("ZYGISK=") -> if (line.substringAfter("=") == "1" && procVar.isEmpty()) procVar = "Zygisk"
                    line.startsWith("VAR=") -> if (procVar.isEmpty() && line.substringAfter("=") != "Tidak Aktif") procVar = line.substringAfter("=")
                    line.startsWith("SO=") -> soPresent = line.substringAfter("=") == "1"
                    line.startsWith("WD=") -> watchdogOn = line.substringAfter("=") == "1"
                    line.startsWith("MASTER=") -> masterOn = line.substringAfter("=") != "0"
                    line.startsWith("DBG=") -> debugOn = line.substringAfter("=") == "1"
                }
            } else {
                parseUnlockerHookEventLine(line)?.let { hooks.add(it) }
            }
        }
        val probe = resolveZygiskProbe(
            modVar = modVar,
            modUpdate = modUpdate,
            procVar = procVar,
            magiskZygisk = magiskZygisk,
            zygoteMapsHit = zygMaps
        )
        return UnlockerEngineHealth(
            zygiskActive = probe.runtimeActive && soPresent,
            zygiskRuntimeActive = probe.runtimeActive,
            zygiskNeedsReboot = probe.needsReboot,
            zygiskVariant = probe.variant,
            moduleSoPresent = soPresent,
            watchdogActive = watchdogOn,
            masterEnabled = masterOn,
            debugLogEnabled = debugOn,
            recentHooks = hooks.asReversed()
        )
    }

    suspend fun detectZygiskActive(): Boolean = readUnlockerEngineHealth().zygiskActive

    suspend fun readUnlockerEngineHealth(): UnlockerEngineHealth = withContext(Dispatchers.IO) {
        try {
            val script = """
                $ZYGISK_PROBE_SHELL
                if [ -f /data/adb/modules/Lynx/zygisk/arm64-v8a.so ] || [ -f /data/adb/modules/Lynx/zygisk/armeabi-v7a.so ]; then
                    echo "SO=1"
                else
                    echo "SO=0"
                fi
                if [ -f /data/adb/post-fs-data.d/00_sol_init_unfreeze_guard.sh ]; then
                    echo "WD=1"
                else
                    echo "WD=0"
                fi
                if [ -f /data/adb/modules/Lynx/unlocker_disabled ]; then
                    echo "MASTER=0"
                else
                    echo "MASTER=1"
                fi
                if [ -f /data/adb/modules/Lynx/unlocker_debug ]; then
                    echo "DBG=1"
                else
                    echo "DBG=0"
                fi
                echo "---LOG---"
                tail -n 20 /data/adb/modules/Lynx/unlocker_runtime.log 2>/dev/null || true
            """.trimIndent()
            parseUnlockerEngineHealthOutput(Shell.cmd(script).exec().out)
        } catch (_: Exception) {
            UnlockerEngineHealth()
        }
    }

    suspend fun setUnlockerDebugEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val cmd = if (enabled) {
                "mkdir -p /data/adb/modules/Lynx 2>/dev/null; touch /data/adb/modules/Lynx/unlocker_debug && chmod 644 /data/adb/modules/Lynx/unlocker_debug 2>/dev/null && chcon u:object_r:system_file:s0 /data/adb/modules/Lynx/unlocker_debug 2>/dev/null; echo ok"
            } else {
                "rm -f /data/adb/modules/Lynx/unlocker_debug 2>/dev/null; echo ok"
            }
            Shell.cmd(cmd).exec().out.any { it.trim() == "ok" }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun clearUnlockerRuntimeLog(): Boolean = withContext(Dispatchers.IO) {
        try {
            Shell.cmd(": > /data/adb/modules/Lynx/unlocker_runtime.log 2>/dev/null; chmod 644 /data/adb/modules/Lynx/unlocker_runtime.log 2>/dev/null; echo ok")
                .exec().out.any { it.trim() == "ok" }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun readUnlockerMasterEnabled(): Boolean = withContext(Dispatchers.IO) {
        try {
            val out = Shell.cmd(
                "[ ! -f /data/adb/modules/Lynx/unlocker_disabled ] && echo on || echo off"
            ).exec().out.joinToString("").trim()
            out != "off"
        } catch (_: Exception) {
            true
        }
    }

    suspend fun setUnlockerMasterEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val cmd = if (enabled) {
                "rm -f /data/adb/modules/Lynx/unlocker_disabled 2>/dev/null; echo ok"
            } else {
                "mkdir -p /data/adb/modules/Lynx 2>/dev/null; touch /data/adb/modules/Lynx/unlocker_disabled && chmod 644 /data/adb/modules/Lynx/unlocker_disabled 2>/dev/null && chcon u:object_r:system_file:s0 /data/adb/modules/Lynx/unlocker_disabled 2>/dev/null; echo ok"
            }
            Shell.cmd(cmd).exec().out.any { it.trim() == "ok" }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun readPerAppGraphicsRules(context: Context): List<PerAppGraphicsRule> = withContext(Dispatchers.IO) {
        try {
            val optInStr = Shell.cmd("settings get global game_driver_opt_in_apps 2>/dev/null").exec().out.joinToString("").trim()
            val prereleaseStr = Shell.cmd("settings get global game_driver_prerelease_opt_in_apps 2>/dev/null").exec().out.joinToString("").trim()
            val anglePkgsStr = Shell.cmd("settings get global angle_gl_driver_selection_pkgs 2>/dev/null").exec().out.joinToString("").trim()
            val angleValsStr = Shell.cmd("settings get global angle_gl_driver_selection_values 2>/dev/null").exec().out.joinToString("").trim()

            val optInList = if (optInStr.isNotBlank() && optInStr != "null") optInStr.split(",").map { it.trim() }.filter { it.isNotBlank() } else emptyList()
            val prereleaseList = if (prereleaseStr.isNotBlank() && prereleaseStr != "null") prereleaseStr.split(",").map { it.trim() }.filter { it.isNotBlank() } else emptyList()
            val angleSelection = parseAngleSelectionMap(anglePkgsStr, angleValsStr)
            val angleList = angleSelection.filterValues { it == "angle" }.keys.toList()

            val file = File(context.filesDir, "per_app_graphics.json")
            val savedRr = mutableMapOf<String, Int>()
            val savedUnlock = mutableMapOf<String, String>()
            val savedDeepProps = mutableMapOf<String, Boolean>()
            val savedGpuSpoof = mutableMapOf<String, Boolean>()
            val savedGpuRenderer = mutableMapOf<String, String>()
            val savedMainProcOnly = mutableMapOf<String, Boolean>()
            val savedCustomManuf = mutableMapOf<String, String>()
            val savedCustomBrand = mutableMapOf<String, String>()
            val savedCustomModel = mutableMapOf<String, String>()
            val savedCustomDevice = mutableMapOf<String, String>()
            val savedCustomSoc = mutableMapOf<String, String>()
            val savedCustomGpu = mutableMapOf<String, String>()
            val savedCustomProduct = mutableMapOf<String, String>()
            val savedCustomBoard = mutableMapOf<String, String>()
            val savedCustomHardware = mutableMapOf<String, String>()
            val savedCustomSocManuf = mutableMapOf<String, String>()
            val savedCustomFingerprint = mutableMapOf<String, String>()
            val savedOverlayFps = mutableMapOf<String, Int>()
            val savedDownscale = mutableMapOf<String, String>()
            val savedAutoRestart = mutableMapOf<String, Boolean>()
            if (file.exists()) {
                try {
                    val json = org.json.JSONArray(file.readText())
                    for (i in 0 until json.length()) {
                        val obj = json.getJSONObject(i)
                        val pkg = obj.optString("packageName")
                        val rr = obj.optInt("targetRefreshRate", 0)
                        val preset = obj.optString("fpsUnlockPreset", "none").ifBlank { "none" }
                        if (pkg.isNotBlank()) {
                            savedRr[pkg] = rr
                            if (preset != "none") savedUnlock[pkg] = preset
                            if (obj.has("unlockDeepProps")) savedDeepProps[pkg] = obj.optBoolean("unlockDeepProps", true)
                            if (obj.has("unlockGpuSpoof")) savedGpuSpoof[pkg] = obj.optBoolean("unlockGpuSpoof", false)
                            val gpuOv = obj.optString("unlockGpuRendererOverride", "").trim()
                            if (gpuOv.isNotBlank()) savedGpuRenderer[pkg] = gpuOv
                            if (obj.has("unlockMainProcessOnly")) savedMainProcOnly[pkg] = obj.optBoolean("unlockMainProcessOnly", true)
                            val cmf = obj.optString("customManufacturer", "").trim()
                            if (cmf.isNotBlank()) savedCustomManuf[pkg] = cmf
                            val cbr = obj.optString("customBrand", "").trim()
                            if (cbr.isNotBlank()) savedCustomBrand[pkg] = cbr
                            val cmo = obj.optString("customModel", "").trim()
                            if (cmo.isNotBlank()) savedCustomModel[pkg] = cmo
                            val cdv = obj.optString("customDevice", "").trim()
                            if (cdv.isNotBlank()) savedCustomDevice[pkg] = cdv
                            val csc = obj.optString("customSocModel", "").trim()
                            if (csc.isNotBlank()) savedCustomSoc[pkg] = csc
                            val cgp = obj.optString("customGpuRenderer", "").trim()
                            if (cgp.isNotBlank()) savedCustomGpu[pkg] = cgp
                            val cpr = obj.optString("customProduct", "").trim()
                            if (cpr.isNotBlank()) savedCustomProduct[pkg] = cpr
                            val cbd = obj.optString("customBoard", "").trim()
                            if (cbd.isNotBlank()) savedCustomBoard[pkg] = cbd
                            val chw = obj.optString("customHardware", "").trim()
                            if (chw.isNotBlank()) savedCustomHardware[pkg] = chw
                            val csm = obj.optString("customSocManufacturer", "").trim()
                            if (csm.isNotBlank()) savedCustomSocManuf[pkg] = csm
                            val cfp = obj.optString("customFingerprint", "").trim()
                            if (cfp.isNotBlank()) savedCustomFingerprint[pkg] = cfp
                            if (obj.has("unlockOverlayFps")) savedOverlayFps[pkg] = obj.optInt("unlockOverlayFps", 0)
                            val scale = obj.optString("unlockDownscaleFactor", "off").ifBlank { "off" }
                            savedDownscale[pkg] = scale
                            if (obj.has("autoRestartOnSave")) savedAutoRestart[pkg] = obj.optBoolean("autoRestartOnSave", true)
                        }
                    }
                } catch (_: Exception) {}
            }

            // Fallback sync from module game_unlocker.conf so external/CLI rules also show up in LynxCompanion
            val confOut = Shell.cmd("cat /data/adb/modules/Lynx/game_unlocker.conf 2>/dev/null").exec().out
            for (line in confOut) {
                val parsed = parseUnlockerConfLineV3(line) ?: continue
                val pkg = parsed.pkg
                if (!savedUnlock.containsKey(pkg)) savedUnlock[pkg] = parsed.presetId
                if (!savedDeepProps.containsKey(pkg)) savedDeepProps[pkg] = parsed.deepProps
                if (!savedGpuSpoof.containsKey(pkg)) savedGpuSpoof[pkg] = parsed.gpuSpoof
                if (!savedMainProcOnly.containsKey(pkg)) savedMainProcOnly[pkg] = parsed.mainProcessOnly
                if (parsed.gpuRenderer.isNotBlank() && !savedGpuRenderer.containsKey(pkg)) {
                    savedGpuRenderer[pkg] = parsed.gpuRenderer
                }
                if (parsed.presetId == "custom") {
                    if (!savedCustomManuf.containsKey(pkg) && parsed.manufacturer.isNotBlank()) savedCustomManuf[pkg] = parsed.manufacturer
                    if (!savedCustomBrand.containsKey(pkg) && parsed.brand.isNotBlank()) savedCustomBrand[pkg] = parsed.brand
                    if (!savedCustomModel.containsKey(pkg) && parsed.model.isNotBlank()) savedCustomModel[pkg] = parsed.model
                    if (!savedCustomDevice.containsKey(pkg) && parsed.device.isNotBlank()) savedCustomDevice[pkg] = parsed.device
                    if (!savedCustomSoc.containsKey(pkg) && parsed.socModel.isNotBlank()) savedCustomSoc[pkg] = parsed.socModel
                    if (!savedCustomGpu.containsKey(pkg) && parsed.gpuRenderer.isNotBlank()) savedCustomGpu[pkg] = parsed.gpuRenderer
                    if (!savedCustomProduct.containsKey(pkg) && parsed.product.isNotBlank()) savedCustomProduct[pkg] = parsed.product
                    if (!savedCustomBoard.containsKey(pkg) && parsed.board.isNotBlank()) savedCustomBoard[pkg] = parsed.board
                    if (!savedCustomHardware.containsKey(pkg) && parsed.hardware.isNotBlank()) savedCustomHardware[pkg] = parsed.hardware
                    if (!savedCustomSocManuf.containsKey(pkg) && parsed.socManufacturer.isNotBlank()) savedCustomSocManuf[pkg] = parsed.socManufacturer
                    if (!savedCustomFingerprint.containsKey(pkg) && parsed.fingerprint.isNotBlank()) savedCustomFingerprint[pkg] = parsed.fingerprint
                }
            }

            val allPkgs = (optInList + prereleaseList + angleList + savedRr.keys + savedUnlock.keys + savedOverlayFps.keys)
                .distinct()
                .filter { it.isNotBlank() }
            val pm = context.packageManager

            allPkgs.map { pkg ->
                val appName = try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    pkg.split(".").lastOrNull()?.replaceFirstChar { it.uppercase() } ?: pkg
                }
                val driverType = when {
                    prereleaseList.contains(pkg) -> "prerelease"
                    optInList.contains(pkg) -> "game"
                    else -> "default"
                }
                val useAngle = angleList.contains(pkg)
                val rr = savedRr[pkg] ?: 0
                val unlockPreset = savedUnlock[pkg] ?: "none"
                PerAppGraphicsRule(
                    packageName = pkg,
                    appName = appName,
                    driverType = driverType,
                    useAngle = useAngle,
                    targetRefreshRate = rr,
                    fpsUnlockPreset = unlockPreset,
                    unlockDeepProps = savedDeepProps[pkg] ?: true,
                    unlockOverlayFps = savedOverlayFps[pkg] ?: 0,
                    unlockDownscaleFactor = savedDownscale[pkg] ?: "off",
                    autoRestartOnSave = savedAutoRestart[pkg] ?: true,
                    unlockGpuSpoof = savedGpuSpoof[pkg] ?: false,
                    unlockGpuRendererOverride = savedGpuRenderer[pkg] ?: "",
                    unlockMainProcessOnly = savedMainProcOnly[pkg] ?: true,
                    customManufacturer = savedCustomManuf[pkg] ?: "",
                    customBrand = savedCustomBrand[pkg] ?: "",
                    customModel = savedCustomModel[pkg] ?: "",
                    customDevice = savedCustomDevice[pkg] ?: "",
                    customSocModel = savedCustomSoc[pkg] ?: "",
                    customGpuRenderer = savedCustomGpu[pkg] ?: "",
                    customProduct = savedCustomProduct[pkg] ?: "",
                    customBoard = savedCustomBoard[pkg] ?: "",
                    customHardware = savedCustomHardware[pkg] ?: "",
                    customSocManufacturer = savedCustomSocManuf[pkg] ?: "",
                    customFingerprint = savedCustomFingerprint[pkg] ?: ""
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun persistPerAppGraphicsRules(rules: List<PerAppGraphicsRule>, context: Context): Boolean {
        val safePkgRegex = Regex("^[A-Za-z0-9._-]+$")
        val cleanRules = rules.filter { safePkgRegex.matches(it.packageName.trim()) }
        val optInVal = cleanRules.filter { it.driverType == "game" }.joinToString(",") { it.packageName.trim() }
        val prereleaseVal = cleanRules.filter { it.driverType == "prerelease" }.joinToString(",") { it.packageName.trim() }

        // Preserve any external non-ANGLE driver entries while updating our managed packages
        val existingPkgsStr = Shell.cmd("settings get global angle_gl_driver_selection_pkgs 2>/dev/null").exec().out.joinToString("").trim()
        val existingValsStr = Shell.cmd("settings get global angle_gl_driver_selection_values 2>/dev/null").exec().out.joinToString("").trim()
        val mergedSelection = parseAngleSelectionMap(existingPkgsStr, existingValsStr).toMutableMap()
        mergedSelection.entries.removeAll { it.value == "angle" }
        cleanRules.filter { it.useAngle }.forEach { mergedSelection[it.packageName.trim()] = "angle" }
        val (anglePkgsVal, angleDriversVal) = formatAngleSelectionPairs(mergedSelection)

        val unlockerLines = cleanRules.mapNotNull { r ->
            if (r.fpsUnlockPreset == "custom") {
                if (r.customModel.isBlank()) null else formatUnlockerConfLine(r, null)
            } else {
                val preset = findUnlockPreset(r.fpsUnlockPreset) ?: return@mapNotNull null
                formatUnlockerConfLine(r, preset)
            }
        }
        val unlockerPayload = if (unlockerLines.isEmpty()) {
            "# Lynx Universal Per-App 120Hz & Ultra Graphics Unlocker (v3)\n"
        } else {
            "# Lynx Universal Per-App 120Hz & Ultra Graphics Unlocker (v3)\n" + unlockerLines.joinToString("\n") + "\n"
        }

        val overlayCmds = StringBuilder()
        val prevOverlayPkgs = Shell.cmd("device_config list game_overlay 2>/dev/null | cut -d= -f1").exec().out
            .map { it.trim() }.filter { it.isNotBlank() && safePkgRegex.matches(it) }
        val activeOverlayRules = cleanRules.associateBy { it.packageName.trim() }
        for (oldPkg in prevOverlayPkgs) {
            val r = activeOverlayRules[oldPkg]
            if (r == null || formatGameOverlayValue(r) == null) {
                overlayCmds.append("device_config delete game_overlay '").append(oldPkg).append("' 2>/dev/null\n")
                overlayCmds.append("cmd game reset '").append(oldPkg).append("' 2>/dev/null || true\n")
                overlayCmds.append("cmd game mode standard '").append(oldPkg).append("' 2>/dev/null || true\n")
            }
        }
        // Reset Android 14 custom mode interventions for any rule cleared via UI (even without device_config entry).
        for (r in cleanRules) {
            val pkg = r.packageName.trim()
            if (formatGameOverlayValue(r) == null) {
                overlayCmds.append("cmd game reset '").append(pkg).append("' 2>/dev/null || true\n")
                overlayCmds.append("cmd game mode standard '").append(pkg).append("' 2>/dev/null || true\n")
            }
        }
        for (r in cleanRules) {
            val pkg = r.packageName.trim()
            val overlayVal = formatGameOverlayValue(r) ?: continue
            val validScale = r.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")
            val effectiveFps = when {
                r.unlockOverlayFps > 0 -> r.unlockOverlayFps
                r.targetRefreshRate > 0 -> r.targetRefreshRate
                else -> 0
            }
            // Android 13/14+ `cmd game set` accepts only --downscale and --fps (no --mode flag).
            val setArgs = StringBuilder("cmd game set")
            setArgs.append(" --downscale ").append(if (validScale) r.unlockDownscaleFactor else "disable")
            setArgs.append(" --fps ").append(if (effectiveFps > 0) effectiveFps else 0)
            setArgs.append(" '").append(pkg).append("'")
            overlayCmds.append("if ").append(setArgs).append(" 2>/dev/null; then\n")
            overlayCmds.append("  cmd game mode custom '").append(pkg).append("' 2>/dev/null || true\n")
            overlayCmds.append("else\n")
            overlayCmds.append("  device_config put game_overlay '").append(pkg).append("' '").append(overlayVal).append("' 2>/dev/null\n")
            overlayCmds.append("  cmd game mode custom '").append(pkg).append("' 2>/dev/null || cmd game mode performance '").append(pkg).append("' 2>/dev/null || true\n")
            overlayCmds.append("fi\n")
        }

        val script = """
            settings put global game_driver_opt_in_apps '$optInVal'
            settings put global game_driver_prerelease_opt_in_apps '$prereleaseVal'
            settings put global angle_gl_driver_selection_pkgs '$anglePkgsVal'
            settings put global angle_gl_driver_selection_values '$angleDriversVal'
            if [ -d /data/adb/modules/Lynx ]; then
                cat <<'LYNX_UNLOCK_EOF' > /data/adb/modules/Lynx/game_unlocker.conf
$unlockerPayload
LYNX_UNLOCK_EOF
                chmod 644 /data/adb/modules/Lynx/game_unlocker.conf 2>/dev/null
                chcon u:object_r:system_file:s0 /data/adb/modules/Lynx/game_unlocker.conf 2>/dev/null
            fi
            $overlayCmds
            echo ok
        """.trimIndent()
        Shell.cmd(script).exec()

        val file = File(context.filesDir, "per_app_graphics.json")
        val json = org.json.JSONArray()
        cleanRules.forEach { r ->
            val obj = org.json.JSONObject()
            obj.put("packageName", r.packageName)
            obj.put("appName", r.appName)
            obj.put("driverType", r.driverType)
            obj.put("useAngle", r.useAngle)
            obj.put("targetRefreshRate", r.targetRefreshRate)
            obj.put("fpsUnlockPreset", r.fpsUnlockPreset)
            obj.put("unlockDeepProps", r.unlockDeepProps)
            obj.put("unlockOverlayFps", r.unlockOverlayFps)
            obj.put("unlockDownscaleFactor", r.unlockDownscaleFactor)
            obj.put("autoRestartOnSave", r.autoRestartOnSave)
            obj.put("unlockGpuSpoof", r.unlockGpuSpoof)
            obj.put("unlockGpuRendererOverride", r.unlockGpuRendererOverride)
            obj.put("unlockMainProcessOnly", r.unlockMainProcessOnly)
            obj.put("customManufacturer", r.customManufacturer)
            obj.put("customBrand", r.customBrand)
            obj.put("customModel", r.customModel)
            obj.put("customDevice", r.customDevice)
            obj.put("customSocModel", r.customSocModel)
            obj.put("customGpuRenderer", r.customGpuRenderer)
            obj.put("customProduct", r.customProduct)
            obj.put("customBoard", r.customBoard)
            obj.put("customHardware", r.customHardware)
            obj.put("customSocManufacturer", r.customSocManufacturer)
            obj.put("customFingerprint", r.customFingerprint)
            json.put(obj)
        }
        file.writeText(json.toString(2))
        return true
    }

    suspend fun savePerAppGraphicsRule(rule: PerAppGraphicsRule, context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val current = readPerAppGraphicsRules(context).toMutableList()
            val idx = current.indexOfFirst { it.packageName == rule.packageName }
            if (idx >= 0) current[idx] = rule else current.add(rule)
            val ok = persistPerAppGraphicsRules(current, context)
            val safePkg = rule.packageName.trim()
            if (ok && rule.autoRestartOnSave && Regex("^[A-Za-z0-9._-]+$").matches(safePkg)) {
                val qPkg = com.noir.lynx.core.shell.ShellEscape.quote(safePkg)
                Shell.cmd("am force-stop $qPkg 2>/dev/null").exec()
            }
            ok
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deletePerAppGraphicsRule(packageName: String, context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val current = readPerAppGraphicsRules(context).filter { it.packageName != packageName }
            val ok = persistPerAppGraphicsRules(current, context)
            val safePkg = packageName.trim()
            if (ok && Regex("^[A-Za-z0-9._-]+$").matches(safePkg)) {
                val qPkg = com.noir.lynx.core.shell.ShellEscape.quote(safePkg)
                Shell.cmd(
                    "device_config delete game_overlay $qPkg 2>/dev/null; cmd game reset $qPkg 2>/dev/null || true; cmd game mode standard $qPkg 2>/dev/null || true"
                ).exec()
            }
            ok
        } catch (e: Exception) {
            false
        }
    }

    suspend fun setSurfaceFlingerLatch(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            val valStr = if (enabled) "1" else "0"
            val bpStr = if (enabled) "0" else "1"
            val cmds = mutableListOf<String>()
            if (caps.isSfLatchSupported) {
                // Never force latch_unsignaled=1 while auto_latch_unsignaled=1 (AGENTS.md §1.3 invariant)
                cmds += "setprop debug.sf.latch_unsignaled 0"
                cmds += "setprop debug.sf.auto_latch_unsignaled $valStr"
            }
            if (caps.isSfDisableBackpressureSupported) {
                cmds += "setprop debug.sf.enable_gl_backpressure $bpStr"
                cmds += "setprop debug.sf.disable_backpressure $valStr"
            }
            if (cmds.isEmpty()) return@withContext false
            Shell.cmd(cmds.joinToString("\n") + "\necho ok").exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setForceMsaa(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val valStr = if (enabled) "1" else "0"
            // debug.egl.force_msaa is the real system property honored by Android HWUI/EGL
            Shell.cmd("setprop debug.egl.force_msaa $valStr").exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setOemThrottlerShield(oemThrottler: String, disable: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val pkg = when (oemThrottler) {
                "Xiaomi Joyose" -> "com.xiaomi.joyose"
                "Samsung GOS" -> "com.samsung.android.game.gos"
                "Transsion Darwin Engine" -> "com.transsion.darwin"
                "BBK GPA / GuardElf" -> "com.oplus.performance"
                else -> ""
            }
            if (pkg.isBlank()) return@withContext false
            val qPkg = com.noir.lynx.core.shell.ShellEscape.quote(pkg)
            val checkPkg = Shell.cmd("pm list packages $qPkg 2>/dev/null").exec().out.any { it.contains(pkg) }
            if (!checkPkg) return@withContext false

            val cmd = if (disable) "pm disable-user --user 0 $qPkg 2>/dev/null || pm suspend $qPkg 2>/dev/null"
                      else "pm enable $qPkg 2>/dev/null || pm unsuspend $qPkg 2>/dev/null"
            Shell.cmd(cmd).exec().isSuccess
        } catch (e: Exception) { false }
    }

    suspend fun setDcDimming(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val valStr = if (enabled) "1" else "0"
            val script = """
                found=0
                for d in /sys/devices/virtual/graphics/fb0/dc_dimming /sys/class/drm/card0-DSI-1/dc_dimming /sys/kernel/display/dc_dimming /sys/devices/platform/soc/soc:qcom,dsi-display-primary/dc_dimming; do
                    if [ -f "${'$'}d" ]; then
                        echo $valStr > "${'$'}d" 2>/dev/null
                        found=1
                    fi
                done
                if [ "${'$'}found" = "1" ]; then echo ok; else echo unsupported; fi
            """.trimIndent()
            Shell.cmd(script).exec().out.firstOrNull()?.trim() == "ok"
        } catch (e: Exception) { false }
    }

    // ============================================================
    //  GPU & DISPLAY INTELLIGENCE FRAMEWORK
    // ============================================================

    internal fun hasVulkanIcdFileNames(fileNames: Iterable<String>): Boolean =
        fileNames.any { it.startsWith("vulkan.") && it.endsWith(".so") }

    internal fun hasVulkanIcdInDirs(dirPaths: List<String>): Boolean =
        dirPaths.any { dir ->
            val files = File(dir).list()?.asIterable() ?: emptyList()
            hasVulkanIcdFileNames(files)
        }

    internal fun computeAdaptiveEglBlobCacheLimitBytes(totalRamMb: Long): Long = when {
        totalRamMb in 1L..4096L -> 4L * 1024L * 1024L
        totalRamMb in 4097L..8192L -> 8L * 1024L * 1024L
        totalRamMb > 8192L -> 16L * 1024L * 1024L
        else -> 8L * 1024L * 1024L
    }

    private fun readTotalRamMb(): Long {
        return try {
            val line = File("/proc/meminfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("MemTotal:") }
            } ?: return 4096L
            val kb = line.removePrefix("MemTotal:").trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: return 4096L
            (kb / 1024L).coerceAtLeast(512L)
        } catch (_: Exception) {
            4096L
        }
    }

    suspend fun setEglMultifileBlobCache(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isEglMultifileCacheSupported) return@withContext false
            val limitBytes = computeAdaptiveEglBlobCacheLimitBytes(readTotalRamMb())
            val v = if (enabled) "true" else "false"
            val mark = if (enabled) "1" else "0"
            val script = """
                mkdir -p /data/adb/lynx 2>/dev/null
                echo "$mark" > /data/adb/lynx/user_egl_multifile 2>/dev/null
                setprop debug.egl.blobcache.multifile $v
                ${if (enabled) "setprop debug.egl.blobcache.multifile_limit $limitBytes" else ""}
                echo ok
            """.trimIndent()
            Shell.cmd(script).exec().isSuccess
        } catch (_: Exception) { false }
    }

    suspend fun setHwuiHintManager(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isHwuiHintManagerSupported) return@withContext false
            val v = if (enabled) "true" else "false"
            val mark = if (enabled) "1" else "0"
            val script = """
                mkdir -p /data/adb/lynx 2>/dev/null
                echo "$mark" > /data/adb/lynx/user_hwui_hint_mgr 2>/dev/null
                setprop debug.hwui.use_hint_manager $v
                echo ok
            """.trimIndent()
            Shell.cmd(script).exec().isSuccess
        } catch (_: Exception) { false }
    }

    internal fun detectGlesClientFallback(sfLines: List<String>, colorSaturationRaw: String): Pair<Boolean, String> {
        var clientLayers = 0
        var deviceLayers = 0
        for (line in sfLines) {
            val t = line.trim()
            if (t.contains("CLIENT") && !t.contains("Composition")) clientLayers++
            if (t.contains("DEVICE") && !t.contains("Composition")) deviceLayers++
        }
        val satTrim = colorSaturationRaw.trim()
        val satNonUnit = satTrim.toFloatOrNull()?.let { kotlin.math.abs(it - 1.0f) > 0.01f } ?: false
        val fullClient = clientLayers >= 2 && deviceLayers == 0
        if (!fullClient && !satNonUnit) return false to ""
        val reason = when {
            fullClient && satNonUnit -> "100% CLIENT GLES ($clientLayers layer) + color_saturation=$satTrim (Managed ColorMode)"
            satNonUnit -> "color_saturation=$satTrim memicu fallback komposisi GLES / Managed ColorMode"
            else -> "100% CLIENT GLES composition ($clientLayers CLIENT / 0 DEVICE layer)"
        }
        return true to reason
    }

    suspend fun setGlBackpressure(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val lynxd = LynxRepository.getLynxdPath()
            val qLynxd = com.noir.lynx.core.shell.ShellEscape.quote(lynxd)
            val arg = if (enabled) "1" else "0"
            val res = Shell.cmd("if [ -x $qLynxd ]; then $qLynxd devopts set gl_backpressure $arg; fi").exec()
            if (res.isSuccess && res.out.joinToString("\n").contains("\"ok\":true")) {
                return@withContext true
            }
            Shell.cmd("setprop debug.sf.enable_gl_backpressure $arg").exec().isSuccess
        } catch (_: Exception) {
            false
        }
    }

    suspend fun setHwuiSkipEmptyDamage(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val caps = com.noir.lynx.hardware.GraphicsPipelineProbe.detect()
            if (!caps.isHwuiSkipEmptyDamageSupported) return@withContext false
            val v = if (enabled) "true" else "false"
            Shell.cmd("setprop debug.hwui.skip_empty_damage $v").exec().isSuccess
        } catch (_: Exception) { false }
    }

}
