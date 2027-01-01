package com.noir.lynx.feature.hud.autoskip

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Data model & lightweight template-patch matcher for Auto-Skip BETA (non-Genshin games).
 *
 * Instead of comparing full 3D frames (which always animate and stall playback), each recorded
 * in-game tap saves:
 * - normalized landscape coordinates (`xRatio`, `yRatio`)
 * - real recorded timing (`delayBeforeMs`)
 * - a crisp cropped thumbnail PNG path (for visual inspection inside settings)
 * - a tiny `16×12×3` averaged RGB signature (`576` bytes) for fast, animation-tolerant matching.
 */
data class AutoSkipBetaStep(
    val label: String = "Langkah",
    val xRatio: Float,
    val yRatio: Float,
    val delayBeforeMs: Long = 0L,
    val patchPath: String? = null,
    val signatureHex: String = ""
) {
    fun valid(): Boolean = xRatio in 0.01f..0.99f && yRatio in 0.01f..0.99f && delayBeforeMs in 0L..10_000L
}

data class AutoSkipBetaProfileData(
    val steps: List<AutoSkipBetaStep> = emptyList(),
    val matchPatch: Boolean = true,
    val similarityPct: Int = AutoSkipBetaCodec.DEFAULT_SIMILARITY_PCT,
    val loopDelayMs: Long = AutoSkipBetaCodec.DEFAULT_LOOP_DELAY_MS,
    val touchYield: Boolean = true,
    val manualTimeoutSec: Int = 60
)

data class PatchScanBandSpec(
    val frameWidth: Int,
    val frameHeight: Int,
    val centerX: Int,
    val centerY: Int,
    val patchW: Int,
    val patchH: Int,
    val yMin: Int,
    val yMax: Int,
    val bandStartByte: Long,
    val bandEndByte: Long
) {
    val strideBytes: Int get() = frameWidth * 4
    val bandBytes: Int get() = (bandEndByte - bandStartByte).toInt().coerceAtLeast(0)
}

object AutoSkipBetaCodec {
    const val MAX_STEPS = 8
    const val DEFAULT_SIMILARITY_PCT = 85
    const val MIN_SIMILARITY_PCT = 60
    const val MAX_SIMILARITY_PCT = 98
    const val DEFAULT_LOOP_DELAY_MS = 550L

    // Signature grid dimensions (16×12×3 = 576 bytes, compact & immune to minor animation/anti-aliasing)
    const val SIG_COLS = 16
    const val SIG_ROWS = 12
    const val SIG_BYTES = SIG_COLS * SIG_ROWS * 3

    // Logical patch crop size relative to a 1080p-tall frame (scaled proportionally on other resolutions)
    const val BASE_PATCH_W = 96
    const val BASE_PATCH_H = 64

    fun calculatePatchBandSpec(
        frameWidth: Int,
        frameHeight: Int,
        xRatio: Float,
        yRatio: Float
    ): PatchScanBandSpec {
        val w = frameWidth.coerceAtLeast(320)
        val h = frameHeight.coerceAtLeast(320)
        val s = min(w, h).toFloat() / 1080f
        val patchW = (BASE_PATCH_W * s).roundToInt().coerceIn(32, min(220, w))
        val patchH = (BASE_PATCH_H * s).roundToInt().coerceIn(24, min(160, h))
        val cx = (w * xRatio.coerceIn(0.01f, 0.99f)).roundToInt().coerceIn(0, w - 1)
        val cy = (h * yRatio.coerceIn(0.01f, 0.99f)).roundToInt().coerceIn(0, h - 1)
        val yMin = (cy - patchH / 2).coerceIn(0, h - 1)
        val yMax = (yMin + patchH - 1).coerceIn(yMin, h - 1)
        val startByte = 16L + yMin.toLong() * w.toLong() * 4L
        val endByte = 16L + (yMax.toLong() + 1L) * w.toLong() * 4L
        return PatchScanBandSpec(w, h, cx, cy, patchW, patchH, yMin, yMax, startByte, endByte)
    }

    /**
     * Downsamples the patch box around ([spec.centerX], [spec.centerY]) from raw RGBA/BGRA scanlines
     * into a compact `16×12×3` RGB byte signature.
     */
    fun samplePatchSignatureFromBand(
        bandBytes: ByteArray,
        spec: PatchScanBandSpec,
        isBgra: Boolean
    ): ByteArray {
        val out = ByteArray(SIG_BYTES)
        val bandH = (spec.yMax - spec.yMin) + 1
        if (bandBytes.size < bandH * spec.strideBytes || bandH <= 0) return out
        val rOff = if (isBgra) 2 else 0
        val gOff = 1
        val bOff = if (isBgra) 0 else 2

        val x0 = (spec.centerX - spec.patchW / 2).coerceIn(0, spec.frameWidth - 1)
        val x1 = (x0 + spec.patchW - 1).coerceIn(x0, spec.frameWidth - 1)
        val y0 = spec.yMin
        val y1 = spec.yMax
        val boxW = (x1 - x0 + 1).coerceAtLeast(1)
        val boxH = (y1 - y0 + 1).coerceAtLeast(1)

        var idx = 0
        for (row in 0 until SIG_ROWS) {
            val ryStart = y0 + (row * boxH) / SIG_ROWS
            val ryEnd = max(ryStart + 1, y0 + ((row + 1) * boxH) / SIG_ROWS).coerceAtMost(y1 + 1)
            for (col in 0 until SIG_COLS) {
                val rxStart = x0 + (col * boxW) / SIG_COLS
                val rxEnd = max(rxStart + 1, x0 + ((col + 1) * boxW) / SIG_COLS).coerceAtMost(x1 + 1)
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var cnt = 0L
                for (py in ryStart until ryEnd) {
                    val rowBase = (py - spec.yMin) * spec.strideBytes
                    for (px in rxStart until rxEnd) {
                        val p = rowBase + px * 4
                        if (p >= 0 && p + 3 < bandBytes.size) {
                            sumR += bandBytes[p + rOff].toInt() and 0xFF
                            sumG += bandBytes[p + gOff].toInt() and 0xFF
                            sumB += bandBytes[p + bOff].toInt() and 0xFF
                            cnt++
                        }
                    }
                }
                if (cnt > 0L) {
                    out[idx] = (sumR / cnt).toInt().toByte()
                    out[idx + 1] = (sumG / cnt).toInt().toByte()
                    out[idx + 2] = (sumB / cnt).toInt().toByte()
                }
                idx += 3
            }
        }
        return out
    }

    /**
     * Normalized L1 RGB similarity score in `0..100%`.
     * `100` = identical colors, `0` = completely inverted colors.
     */
    fun computeRgbSimilarityPct(sigA: ByteArray, sigB: ByteArray): Int {
        if (sigA.size != SIG_BYTES || sigB.size != SIG_BYTES) return 0
        var totalDiff = 0L
        for (i in 0 until SIG_BYTES) {
            val a = sigA[i].toInt() and 0xFF
            val b = sigB[i].toInt() and 0xFF
            totalDiff += abs(a - b)
        }
        val avgDiff = totalDiff.toFloat() / SIG_BYTES.toFloat()
        return ((1f - avgDiff / 255f) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun encodeSignatureHex(sig: ByteArray): String {
        if (sig.isEmpty()) return ""
        val hex = "0123456789abcdef"
        val chars = CharArray(sig.size * 2)
        for (i in sig.indices) {
            val v = sig[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    fun decodeSignatureHex(raw: String): ByteArray {
        val clean = raw.trim()
        if (clean.length != SIG_BYTES * 2) return ByteArray(0)
        val out = ByteArray(SIG_BYTES)
        for (i in 0 until SIG_BYTES) {
            val hi = clean[i * 2].digitToIntOrNull(16) ?: return ByteArray(0)
            val lo = clean[i * 2 + 1].digitToIntOrNull(16) ?: return ByteArray(0)
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun profileToJson(data: AutoSkipBetaProfileData): JSONObject = JSONObject().apply {
        put("match", data.matchPatch)
        put("sim", data.similarityPct.coerceIn(MIN_SIMILARITY_PCT, MAX_SIMILARITY_PCT))
        put("loop", data.loopDelayMs.coerceIn(200L, 5000L))
        put("yield", data.touchYield)
        put("timeout", data.manualTimeoutSec.coerceIn(15, 300))
        val arr = JSONArray()
        data.steps.take(MAX_STEPS).forEach { s ->
            if (s.valid()) {
                arr.put(JSONObject().apply {
                    put("lbl", s.label.take(32))
                    put("x", s.xRatio.toDouble())
                    put("y", s.yRatio.toDouble())
                    put("d", s.delayBeforeMs.coerceIn(0L, 10_000L))
                    if (!s.patchPath.isNullOrBlank()) put("p", s.patchPath)
                    if (s.signatureHex.isNotBlank()) put("sig", s.signatureHex)
                })
            }
        }
        put("steps", arr)
    }

    fun profileFromJson(obj: JSONObject?): AutoSkipBetaProfileData {
        if (obj == null) return AutoSkipBetaProfileData()
        val steps = mutableListOf<AutoSkipBetaStep>()
        val arr = obj.optJSONArray("steps")
        if (arr != null) {
            val limit = min(arr.length(), MAX_STEPS)
            for (i in 0 until limit) {
                val item = arr.optJSONObject(i) ?: continue
                val step = AutoSkipBetaStep(
                    label = item.optString("lbl", "Langkah ${i + 1}").ifBlank { "Langkah ${i + 1}" },
                    xRatio = item.optDouble("x", -1.0).toFloat(),
                    yRatio = item.optDouble("y", -1.0).toFloat(),
                    delayBeforeMs = item.optLong("d", 0L).coerceIn(0L, 10_000L),
                    patchPath = item.optString("p", "").takeIf { it.isNotBlank() },
                    signatureHex = item.optString("sig", "")
                )
                if (step.valid()) steps.add(step)
            }
        }
        return AutoSkipBetaProfileData(
            steps = steps,
            matchPatch = obj.optBoolean("match", true),
            similarityPct = obj.optInt("sim", DEFAULT_SIMILARITY_PCT).coerceIn(MIN_SIMILARITY_PCT, MAX_SIMILARITY_PCT),
            loopDelayMs = obj.optLong("loop", DEFAULT_LOOP_DELAY_MS).coerceIn(200L, 5000L),
            touchYield = obj.optBoolean("yield", true),
            manualTimeoutSec = obj.optInt("timeout", 60).coerceIn(15, 300)
        )
    }

    fun readProfileForPackage(mapJson: String?, packageName: String): AutoSkipBetaProfileData {
        if (mapJson.isNullOrBlank() || packageName.isBlank()) return AutoSkipBetaProfileData()
        val key = packageName.trim().lowercase()
        return runCatching {
            val root = JSONObject(mapJson)
            profileFromJson(if (root.has(key) && !root.isNull(key)) root.optJSONObject(key) else null)
        }.getOrElse { AutoSkipBetaProfileData() }
    }

    fun upsertProfileForPackage(
        mapJson: String?,
        packageName: String,
        data: AutoSkipBetaProfileData?
    ): String {
        val key = packageName.trim().lowercase()
        val root = runCatching {
            if (mapJson.isNullOrBlank()) JSONObject() else JSONObject(mapJson)
        }.getOrElse { JSONObject() }
        if (key.isNotBlank()) {
            if (data == null) root.remove(key) else root.put(key, profileToJson(data))
        }
        return root.toString()
    }
}
