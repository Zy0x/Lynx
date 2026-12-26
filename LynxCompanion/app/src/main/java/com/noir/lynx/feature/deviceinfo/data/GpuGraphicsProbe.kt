package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLES30
import android.os.Build
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.OpenGlDetail
import com.noir.lynx.feature.deviceinfo.model.VulkanDetail
import java.io.File
import java.util.Locale

/**
 * Offscreen EGL14/OpenGL ES & Vulkan Capability Probe.
 * Safely creates a 1x1 Pbuffer EGL surface on a background thread to extract exact GPU
 * renderer, vendor, GLSL version, limits, and full GL/EGL extensions without blocking UI startup.
 */
object GpuGraphicsProbe {

    private val OPENGL_ES_VER_REGEX = Regex("OpenGL ES(?:-CM)?\\s+(\\d+)\\.(\\d+)")

    fun probeOpenGl(): OpenGlDetail {
        var display: EGLDisplay? = null
        var context: EGLContext? = null
        var surface: EGLSurface? = null
        var initialized = false
        var madeCurrent = false
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) return OpenGlDetail()
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return OpenGlDetail()
            initialized = true

            val eglVersion = EGL14.eglQueryString(display, EGL14.EGL_VERSION) ?: "${version[0]}.${version[1]}"
            val eglVendor = EGL14.eglQueryString(display, EGL14.EGL_VENDOR).orEmpty()

            val configAttribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfig, 0) || numConfig[0] <= 0) {
                return OpenGlDetail(eglVersion = eglVersion, eglVendor = eglVendor)
            }
            val config = configs[0] ?: return OpenGlDetail(eglVersion = eglVersion, eglVendor = eglVendor)

            val ctxAttribs3 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs3, 0)
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                val ctxAttribs2 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs2, 0)
            }
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                return OpenGlDetail(eglVersion = eglVersion, eglVendor = eglVendor)
            }

            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, surfAttribs, 0)
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return OpenGlDetail(eglVersion = eglVersion, eglVendor = eglVendor)
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return OpenGlDetail(eglVersion = eglVersion, eglVendor = eglVendor)
            }
            madeCurrent = true

            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
            val glsl = GLES20.glGetString(GLES20.GL_SHADING_LANGUAGE_VERSION).orEmpty()
            val extRaw = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
            val eglExtRaw = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()

            val esMatch = OPENGL_ES_VER_REGEX.find(glVersion)
            val esMajor = esMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val esMinor = esMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0

            val glExts = extRaw.split(Regex("\\s+")).filter { it.isNotBlank() }.sorted()
            val eglExts = eglExtRaw.split(Regex("\\s+")).filter { it.isNotBlank() }.sorted()
            val allExts = (glExts + eglExts).distinct()

            val buf1 = IntArray(1)
            val buf2 = IntArray(2)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, buf1, 0)
            val maxTex = if (buf1[0] > 0) "${buf1[0]} × ${buf1[0]} px" else "—"

            buf1[0] = 0
            if (esMajor >= 3) {
                try {
                    GLES30.glGetIntegerv(GLES30.GL_MAX_3D_TEXTURE_SIZE, buf1, 0)
                } catch (_: Throwable) {
                }
            }
            val max3d = if (buf1[0] > 0) "${buf1[0]} px" else "—"

            GLES20.glGetIntegerv(GLES20.GL_MAX_VIEWPORT_DIMS, buf2, 0)
            val maxVp = if (buf2[0] > 0) "${buf2[0]} × ${buf2[1]} px" else "—"

            buf1[0] = 0
            GLES20.glGetIntegerv(GLES20.GL_MAX_VERTEX_ATTRIBS, buf1, 0)
            val maxVert = if (buf1[0] > 0) "${buf1[0]}" else "—"

            buf1[0] = 0
            GLES20.glGetIntegerv(GLES20.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS, buf1, 0)
            val maxTexUnits = if (buf1[0] > 0) "${buf1[0]}" else "—"

            val caps = buildList {
                if (allExts.any { it.contains("astc", true) }) add("ASTC Textures")
                if (allExts.any { it.contains("etc1", true) }) add("ETC1")
                if (esMajor >= 3) add("ETC2 / EAC")
                if (esMajor > 3 || (esMajor == 3 && esMinor >= 1)) add("Compute Shaders")
                if (allExts.any { it.contains("geometry_shader", true) } || esMajor > 3 || (esMajor == 3 && esMinor >= 2)) {
                    add("Geometry Shaders")
                }
                if (allExts.any { it.contains("tessellation", true) } || esMajor > 3 || (esMajor == 3 && esMinor >= 2)) {
                    add("Tessellation")
                }
                if (allExts.any { it.contains("multiview", true) }) add("Multiview VR")
            }

            return OpenGlDetail(
                renderer = renderer,
                vendor = vendor,
                version = glVersion,
                glslVersion = glsl,
                eglVersion = eglVersion,
                eglVendor = eglVendor,
                maxTextureSize = maxTex,
                max3dTextureSize = max3d,
                maxViewportDims = maxVp,
                maxVertexAttribs = maxVert,
                maxTextureUnits = maxTexUnits,
                capabilities = caps,
                extensions = allExts
            )
        } catch (_: Throwable) {
            return OpenGlDetail()
        } finally {
            try {
                if (initialized && display != null && display != EGL14.EGL_NO_DISPLAY) {
                    if (madeCurrent) {
                        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    }
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (context != null && context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                    EGL14.eglTerminate(display)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    EGL14.eglReleaseThread()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun probeVulkan(context: Context): VulkanDetail {
        val pm = context.packageManager
        val features = pm.systemAvailableFeatures
        val vkVerFeat = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
        val vkLvlFeat = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL }
        val vkComputeFeat = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_COMPUTE }
        val vkDeqpFeat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_DEQP_LEVEL }
        } else null

        if (vkVerFeat == null) {
            return VulkanDetail(supported = false, apiVersion = "Tidak didukung")
        }

        val verInt = vkVerFeat.version
        val major = (verInt ushr 22) and 0x3FF
        val minor = (verInt ushr 12) and 0x3FF
        val patch = verInt and 0xFFF
        val apiVersion = "Vulkan $major.$minor.$patch"
        val hwLevel = vkLvlFeat?.let { "Level ${it.version}" } ?: "—"
        val deqp = vkDeqpFeat?.let {
            val d = it.version
            val y = (d ushr 16) and 0xFFFF
            val m = (d ushr 8) and 0xFF
            val day = d and 0xFF
            String.format(Locale.US, "%04d-%02d-%02d", y, m, day)
        } ?: "—"

        val hints = mutableListOf<DetailSheetItem>()
        hints += DetailSheetItem("Vulkan API Version", apiVersion, "API")
        hints += DetailSheetItem("Vulkan Hardware Level", hwLevel, "HW")
        if (vkComputeFeat != null) {
            hints += DetailSheetItem("Vulkan Hardware Compute", "Level ${vkComputeFeat.version}", "Compute")
        }
        if (deqp != "—") {
            hints += DetailSheetItem("Vulkan dEQP Level", deqp, "dEQP")
        }

        // Probe Vulkan ICD / driver libraries across vendor, odm, and 32-bit paths, deduplicated via canonicalPath
        val icdLibsRaw = DeviceInfoShell.execLines(
            "ls /vendor/lib64/hw/vulkan*.so /system/vendor/lib64/hw/vulkan*.so /odm/lib64/hw/vulkan*.so /vendor/lib/hw/vulkan*.so 2>/dev/null"
        )
        val seenCanonical = LinkedHashSet<String>()
        for (lib in icdLibsRaw) {
            val trimmed = lib.trim()
            if (trimmed.isEmpty()) continue
            val canonical = try {
                File(trimmed).canonicalPath
            } catch (_: Throwable) {
                trimmed
            }
            if (seenCanonical.add(canonical)) {
                hints += DetailSheetItem("Vulkan ICD Driver", canonical, "Driver", mono = true)
            }
        }
        val glDriver = DeviceInfoShell.getProp("ro.hardware.vulkan")
        if (glDriver.isNotBlank()) {
            hints += DetailSheetItem("ro.hardware.vulkan", glDriver, "Prop", mono = true)
        }

        return VulkanDetail(
            supported = true,
            apiVersion = apiVersion,
            hardwareLevel = hwLevel,
            deqpLevel = deqp,
            driverHints = hints
        )
    }
}
