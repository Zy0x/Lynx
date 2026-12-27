package com.noir.lynx.feature.hud.ui

import java.io.InputStream
import kotlin.math.sqrt

/**
 * Result of analyzing either display brightness (Tier 1/2, 0% overhead) or
 * the actual background patch behind the OSD window (Tier 3 opt-in root sampler).
 */
internal data class HudAutoContrastState(
    /** True when the sampled backdrop is clearly light and dark ink improves contrast. */
    val useDarkInk: Boolean = false,
    /** Normalized average luminance (0 = pure black, 1 = pure white). Null when not sampled. */
    val sampledLuminance: Float? = null,
    /** Spread of luminance across sampled pixels (high = colorful/busy background). */
    val sampledContrastStd: Float = 0f,
    /** Normalized system display brightness (0..1). */
    val systemBrightness: Float = 0.5f
)

/** Resolved runtime styling adjustments layered onto `HudOsdConfig` without mutating user prefs. */
internal data class HudAutoContrastAdjustment(
    val useDarkInk: Boolean = false,
    val scrimAlpha: Float = 0f,
    val haloBoost: Float = 1.0f,
    val strokeBoost: Float = 1.0f,
    val textOpacityMul: Float = 1.0f,
    val activeBorderAlpha: Float = 0f
)

internal object HudAutoContrast {
    const val MODE_OFF = "off"
    const val MODE_ADAPTIVE = "adaptive"
    const val MODE_SAMPLE_ROOT = "sample_root"

    val ALL_MODES = setOf(MODE_OFF, MODE_ADAPTIVE, MODE_SAMPLE_ROOT)

    fun normalizeMode(raw: String?): String =
        if (raw in ALL_MODES) raw!! else MODE_OFF

    /**
     * Hysteresis prevents flickering when a scene hovers near mid-gray.
     * Switches to dark ink only above `0.66f` and returns to light ink only below `0.50f`.
     */
    fun nextUseDarkInk(previous: Boolean, luminance: Float?, varianceStd: Float): Boolean {
        if (luminance == null || !luminance.isFinite()) return false
        // Very busy/colorful patches stay on light ink + dark adaptive scrim for predictable legibility.
        if (varianceStd >= 0.22f && luminance < 0.78f) return false
        return if (previous) {
            luminance > 0.50f
        } else {
            luminance >= 0.66f
        }
    }

    /** Pure-Kotlin styling resolver shared identically by live overlay and unit tests. */
    fun resolveAdjustment(
        mode: String,
        userBgOpacity: Float,
        state: HudAutoContrastState
    ): HudAutoContrastAdjustment {
        val norm = normalizeMode(mode)
        if (norm == MODE_OFF) return HudAutoContrastAdjustment()

        val bri = state.systemBrightness.coerceIn(0.05f, 1.0f)
        // Bright screens (daylight/outdoor) get sharper stroke & higher opacity; dim screens stay gentle.
        val briStrokeMul = 0.88f + 0.34f * bri
        val briTextMul = 0.90f + 0.10f * bri

        if (norm == MODE_ADAPTIVE || state.sampledLuminance == null) {
            val adaptiveScrim = if (userBgOpacity <= 0.12f) {
                (0.26f + 0.12f * bri).coerceIn(0.22f, 0.42f)
            } else {
                0f
            }
            return HudAutoContrastAdjustment(
                useDarkInk = false,
                scrimAlpha = adaptiveScrim,
                haloBoost = (1.12f + 0.16f * bri).coerceIn(1.0f, 1.32f),
                strokeBoost = (1.18f * briStrokeMul).coerceIn(1.0f, 1.48f),
                textOpacityMul = briTextMul,
                activeBorderAlpha = if (adaptiveScrim > 0f) 0.14f else 0f
            )
        }

        val lum = state.sampledLuminance.coerceIn(0f, 1f)
        val std = state.sampledContrastStd.coerceIn(0f, 0.5f)
        val isBusy = std >= 0.14f
        val darkInk = state.useDarkInk

        val scrim = when {
            userBgOpacity > 0.18f -> 0f
            isBusy -> (0.40f + 0.10f * bri).coerceIn(0.36f, 0.52f)
            darkInk && lum >= 0.72f -> 0.22f
            !darkInk && lum <= 0.26f -> 0.12f
            else -> 0.30f
        }
        return HudAutoContrastAdjustment(
            useDarkInk = darkInk,
            scrimAlpha = scrim,
            haloBoost = if (isBusy) 1.28f else 1.15f,
            strokeBoost = (if (isBusy) 1.32f else 1.14f) * briStrokeMul,
            textOpacityMul = if (isBusy) 1.0f else briTextMul,
            activeBorderAlpha = if (scrim >= 0.28f) 0.16f else 0.08f
        )
    }

    /**
     * Computes Rec. 709 luminance mean & standard deviation for an ROI inside a raw Android
     * `screencap` stream (12-byte header `[width, height, format]` pre-API 28, or 16-byte
     * header `[width, height, format, dataspace]` on Android 9+, followed by RGBA_8888 pixels).
     * Allocates zero `Bitmap` objects and samples a compact 6×4 grid inside the OSD rect.
     */
    fun sampleRawScreencapRoi(
        stream: InputStream,
        roiLeft: Int,
        roiTop: Int,
        roiWidth: Int,
        roiHeight: Int,
        hasDataspaceHeader: Boolean = true
    ): Pair<Float, Float>? {
        val hdr12 = ByteArray(12)
        if (!readFully(stream, hdr12, 0, 12)) return null
        val w = readIntLE(hdr12, 0)
        val h = readIntLE(hdr12, 4)
        val fmt = readIntLE(hdr12, 8)
        if (w !in 16..8192 || h !in 16..8192) return null
        // Format 1 = RGBA_8888 (4 Bpp). Skip unsupported formats cleanly.
        if (fmt != 1) return null

        if (hasDataspaceHeader) {
            val ds = ByteArray(4)
            if (!readFully(stream, ds, 0, 4)) return null
        }
        val rowBytes = w * 4

        val left = roiLeft.coerceIn(0, w - 1)
        val top = roiTop.coerceIn(0, h - 1)
        val right = (roiLeft + roiWidth.coerceAtLeast(16)).coerceIn(left + 1, w)
        val bottom = (roiTop + roiHeight.coerceAtLeast(16)).coerceIn(top + 1, h)

        // Sample a thin ring just OUTSIDE the OSD rectangle so our own scrim & text never pollute luminance.
        val pad = 16
        val topRingY = if (top >= pad) top - pad else null
        val botRingY = if (bottom + pad < h) bottom + pad else null
        val leftRingX = if (left >= pad) left - pad else null
        val rightRingX = if (right + pad < w) right + pad else null

        data class SamplePoint(val x: Int, val y: Int)
        val ringPoints = ArrayList<SamplePoint>(24)
        if (topRingY != null) {
            for (i in 0 until 6) {
                val sx = (left + ((right - left - 1) * (i + 0.5f)) / 6f).toInt().coerceIn(0, w - 1)
                ringPoints.add(SamplePoint(sx, topRingY))
            }
        }
        if (botRingY != null) {
            for (i in 0 until 6) {
                val sx = (left + ((right - left - 1) * (i + 0.5f)) / 6f).toInt().coerceIn(0, w - 1)
                ringPoints.add(SamplePoint(sx, botRingY))
            }
        }
        if (leftRingX != null) {
            for (i in 0 until 4) {
                val sy = (top + ((bottom - top - 1) * (i + 0.5f)) / 4f).toInt().coerceIn(0, h - 1)
                ringPoints.add(SamplePoint(leftRingX, sy))
            }
        }
        if (rightRingX != null) {
            for (i in 0 until 4) {
                val sy = (top + ((bottom - top - 1) * (i + 0.5f)) / 4f).toInt().coerceIn(0, h - 1)
                ringPoints.add(SamplePoint(rightRingX, sy))
            }
        }
        // Fallback inside ROI only if the OSD fills the whole synthetic test stream.
        if (ringPoints.isEmpty()) {
            for (ri in 0 until 4) {
                val sy = (top + ((bottom - top - 1) * (ri + 0.5f)) / 4f).toInt().coerceIn(0, h - 1)
                for (ci in 0 until 6) {
                    val sx = (left + ((right - left - 1) * (ci + 0.5f)) / 6f).toInt().coerceIn(0, w - 1)
                    ringPoints.add(SamplePoint(sx, sy))
                }
            }
        }
        val byRow = ringPoints.groupBy({ it.y }, { it.x }).toSortedMap()

        var offsetBytes = 0L
        fun skipTo(targetByte: Long): Boolean {
            var rem = targetByte - offsetBytes
            if (rem <= 0L) return true
            val discard = ByteArray(16384)
            while (rem > 0L) {
                val skipped = stream.skip(rem)
                if (skipped > 0L) {
                    rem -= skipped
                    offsetBytes += skipped
                } else {
                    val read = stream.read(discard, 0, minOf(discard.size.toLong(), rem).toInt())
                    if (read <= 0) return false
                    rem -= read
                    offsetBytes += read
                }
            }
            return true
        }

        val rowBuf = ByteArray(rowBytes)
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for ((sy, xs) in byRow) {
            val rowStart = sy.toLong() * rowBytes.toLong()
            if (!skipTo(rowStart)) break
            var filled = 0
            while (filled < rowBytes) {
                val n = stream.read(rowBuf, filled, rowBytes - filled)
                if (n <= 0) return if (count > 0) summarize(sum, sumSq, count) else null
                filled += n
                offsetBytes += n
            }
            for (sx in xs.distinct()) {
                val px = sx * 4
                val r = (rowBuf[px].toInt() and 0xFF) / 255f
                val g = (rowBuf[px + 1].toInt() and 0xFF) / 255f
                val b = (rowBuf[px + 2].toInt() and 0xFF) / 255f
                val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
                sum += lum
                sumSq += lum * lum
                count++
            }
        }
        return if (count > 0) summarize(sum, sumSq, count) else null
    }

    private fun summarize(sum: Double, sumSq: Double, count: Int): Pair<Float, Float> {
        val mean = (sum / count).toFloat().coerceIn(0f, 1f)
        val variance = ((sumSq / count) - (mean.toDouble() * mean.toDouble())).coerceAtLeast(0.0)
        return mean to sqrt(variance).toFloat().coerceIn(0f, 0.5f)
    }

    private fun readFully(stream: InputStream, buf: ByteArray, off: Int, len: Int): Boolean {
        var got = 0
        while (got < len) {
            val n = stream.read(buf, off + got, len - got)
            if (n <= 0) return false
            got += n
        }
        return true
    }

    private fun readIntLE(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
