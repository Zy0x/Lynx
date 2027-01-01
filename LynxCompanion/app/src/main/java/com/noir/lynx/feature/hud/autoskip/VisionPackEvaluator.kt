package com.noir.lynx.feature.hud.autoskip

import kotlin.math.max
import kotlin.math.min

/**
 * Pure JVM evaluator for declarative [VisionPack] v1 rules against raw RGBA/BGRA scanline bands.
 * Reuses [AutoSkipBetaCodec.computeRgbSimilarityPct] for `patch_rgb` matching.
 */
data class VisionPrimitiveScore(
    val type: String,
    val matched: Boolean,
    val valuePct: Int
)

data class VisionRuleEvalSummary(
    val id: String,
    val priority: Int,
    val scene: VisionSceneKind,
    val matched: Boolean,
    val primitiveScores: List<VisionPrimitiveScore>
)

data class VisionEvalResult(
    val blockedByExcludeId: String? = null,
    val matchedRule: VisionRule? = null,
    val ruleSummaries: List<VisionRuleEvalSummary> = emptyList()
) {
    fun formatDryRunLabel(): String = when {
        blockedByExcludeId != null -> "Diblokir guard: $blockedByExcludeId"
        matchedRule != null -> "Cocok: ${matchedRule.id} (${matchedRule.scene.wireName}, p=${matchedRule.priority})"
        else -> {
            val top = ruleSummaries.maxByOrNull { s ->
                s.primitiveScores.maxOfOrNull { it.valuePct } ?: 0
            }
            val topPct = top?.primitiveScores?.maxOfOrNull { it.valuePct } ?: 0
            if (top != null) "Tidak cocok · tertinggi ${top.id} ($topPct%)"
            else "Tidak cocok"
        }
    }
}

object VisionPackEvaluator {

    /**
     * Converts ARGB_8888 pixel array (from an imported PNG patch file) into the compact `16×12×3`
     * RGB byte signature compatible with [AutoSkipBetaCodec.computeRgbSimilarityPct].
     */
    fun sampleSignatureFromArgbPixels(argb: IntArray, width: Int, height: Int): ByteArray {
        val out = ByteArray(AutoSkipBetaCodec.SIG_BYTES)
        if (width <= 0 || height <= 0 || argb.size < width * height) return out
        val cols = AutoSkipBetaCodec.SIG_COLS
        val rows = AutoSkipBetaCodec.SIG_ROWS
        var idx = 0
        for (row in 0 until rows) {
            val y0 = (row * height) / rows
            val y1 = max(y0 + 1, ((row + 1) * height) / rows).coerceAtMost(height)
            for (col in 0 until cols) {
                val x0 = (col * width) / cols
                val x1 = max(x0 + 1, ((col + 1) * width) / cols).coerceAtMost(width)
                var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0L
                for (py in y0 until y1) {
                    val rowBase = py * width
                    for (px in x0 until x1) {
                        val c = argb[rowBase + px]
                        sumR += (c ushr 16) and 0xFF
                        sumG += (c ushr 8) and 0xFF
                        sumB += c and 0xFF
                        cnt++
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

    fun evaluateBand(
        pack: VisionPack,
        bandBytes: ByteArray,
        span: VisionBandSpan,
        isBgra: Boolean,
        patchSignatures: Map<String, ByteArray>
    ): VisionEvalResult {
        // 1. Negative guard rules always run first.
        for (exclude in pack.excludeWhen) {
            val (matched, _) = evalMatchBlock(exclude.match, pack, bandBytes, span, isBgra, patchSignatures)
            if (matched) {
                return VisionEvalResult(blockedByExcludeId = exclude.id)
            }
        }

        // 2. Evaluate rules in descending priority order.
        val summaries = mutableListOf<VisionRuleEvalSummary>()
        var winner: VisionRule? = null
        for (rule in pack.rules) {
            val (matched, scores) = evalMatchBlock(rule.match, pack, bandBytes, span, isBgra, patchSignatures)
            summaries.add(VisionRuleEvalSummary(rule.id, rule.priority, rule.scene, matched, scores))
            if (winner == null && matched) {
                winner = rule
            }
        }
        return VisionEvalResult(
            blockedByExcludeId = null,
            matchedRule = if (winner?.action?.type == VisionActionType.BLOCK) null else winner,
            ruleSummaries = summaries
        )
    }

    private fun evalMatchBlock(
        block: VisionMatchBlock,
        pack: VisionPack,
        bandBytes: ByteArray,
        span: VisionBandSpan,
        isBgra: Boolean,
        patchSignatures: Map<String, ByteArray>
    ): Pair<Boolean, List<VisionPrimitiveScore>> {
        val scores = mutableListOf<VisionPrimitiveScore>()
        val allOk = block.all.all { p ->
            evalPrimitive(p, pack.coordinateMode, bandBytes, span, isBgra, patchSignatures).also { scores.add(it) }.matched
        }
        val anyOk = if (block.any.isEmpty()) true else {
            var hit = false
            block.any.forEach { p ->
                val s = evalPrimitive(p, pack.coordinateMode, bandBytes, span, isBgra, patchSignatures)
                scores.add(s)
                if (s.matched) hit = true
            }
            hit
        }
        val noneOk = block.none.all { p ->
            val s = evalPrimitive(p, pack.coordinateMode, bandBytes, span, isBgra, patchSignatures)
            scores.add(s)
            !s.matched
        }
        return (allOk && anyOk && noneOk) to scores
    }

    private fun evalPrimitive(
        primitive: VisionPrimitive,
        mode: VisionCoordinateMode,
        bandBytes: ByteArray,
        span: VisionBandSpan,
        isBgra: Boolean,
        patchSignatures: Map<String, ByteArray>
    ): VisionPrimitiveScore {
        val rect = VisionPackCodec.resolveRoiPx(primitive.roi, span.frameWidth, span.frameHeight, mode)
        val rOff = if (isBgra) 2 else 0
        val bOff = if (isBgra) 0 else 2
        val bandH = (span.yMax - span.yMin) + 1
        if (bandH <= 0 || bandBytes.size < bandH * span.strideBytes) {
            return VisionPrimitiveScore(primitive.typeName, false, 0)
        }
        return when (primitive) {
            is VisionPrimitive.PatchRgb -> {
                val expected = when {
                    !primitive.signatureHex.isNullOrBlank() -> AutoSkipBetaCodec.decodeSignatureHex(primitive.signatureHex)
                    !primitive.patchFile.isNullOrBlank() -> patchSignatures[primitive.patchFile] ?: ByteArray(0)
                    else -> ByteArray(0)
                }
                if (expected.size != AutoSkipBetaCodec.SIG_BYTES) {
                    VisionPrimitiveScore("patch_rgb", false, 0)
                } else {
                    val actual = sampleSignatureFromBandRect(bandBytes, span, rect, rOff, bOff)
                    val sim = AutoSkipBetaCodec.computeRgbSimilarityPct(expected, actual)
                    VisionPrimitiveScore("patch_rgb", sim >= primitive.similarityMinPct, sim)
                }
            }
            is VisionPrimitive.ColorRatio -> {
                val step = max(1, min(rect.width, rect.height) / 48)
                var hit = 0L; var total = 0L
                var py = rect.y0
                while (py <= rect.y1) {
                    if (py in span.yMin..span.yMax) {
                        val rowBase = (py - span.yMin) * span.strideBytes
                        var px = rect.x0
                        while (px <= rect.x1) {
                            val idx = rowBase + px * 4
                            if (idx >= 0 && idx + 3 < bandBytes.size) {
                                val r = bandBytes[idx + rOff].toInt() and 0xFF
                                val g = bandBytes[idx + 1].toInt() and 0xFF
                                val b = bandBytes[idx + bOff].toInt() and 0xFF
                                if (r in primitive.minR..primitive.maxR &&
                                    g in primitive.minG..primitive.maxG &&
                                    b in primitive.minB..primitive.maxB
                                ) hit++
                                total++
                            }
                            px += step
                        }
                    }
                    py += step
                }
                val ratio = if (total > 0L) hit.toFloat() / total.toFloat() else 0f
                val ok = total > 0L && ratio in primitive.minRatio..primitive.maxRatio
                VisionPrimitiveScore("color_ratio", ok, (ratio * 100f).toInt().coerceIn(0, 100))
            }
            is VisionPrimitive.LumaBand -> {
                val step = max(1, min(rect.width, rect.height) / 48)
                var hit = 0L; var total = 0L
                var py = rect.y0
                while (py <= rect.y1) {
                    if (py in span.yMin..span.yMax) {
                        val rowBase = (py - span.yMin) * span.strideBytes
                        var px = rect.x0
                        while (px <= rect.x1) {
                            val idx = rowBase + px * 4
                            if (idx >= 0 && idx + 3 < bandBytes.size) {
                                val r = bandBytes[idx + rOff].toInt() and 0xFF
                                val g = bandBytes[idx + 1].toInt() and 0xFF
                                val b = bandBytes[idx + bOff].toInt() and 0xFF
                                val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                                if (luma in primitive.minLuma..primitive.maxLuma) hit++
                                total++
                            }
                            px += step
                        }
                    }
                    py += step
                }
                val ratio = if (total > 0L) hit.toFloat() / total.toFloat() else 0f
                val ok = total > 0L && ratio in primitive.minRatio..primitive.maxRatio
                VisionPrimitiveScore("luma_band", ok, (ratio * 100f).toInt().coerceIn(0, 100))
            }
            is VisionPrimitive.PillStack -> {
                val pillCount = countStackedHorizontalPills(bandBytes, span, rect, rOff, bOff, primitive)
                val ok = pillCount in primitive.minPills..primitive.maxPills
                val pct = ((pillCount.toFloat() / max(1, primitive.minPills).toFloat()) * 100f).toInt().coerceIn(0, 100)
                VisionPrimitiveScore("pill_stack", ok, pct)
            }
        }
    }

    private fun sampleSignatureFromBandRect(
        bandBytes: ByteArray,
        span: VisionBandSpan,
        rect: VisionPixelRect,
        rOff: Int,
        bOff: Int
    ): ByteArray {
        val out = ByteArray(AutoSkipBetaCodec.SIG_BYTES)
        val cols = AutoSkipBetaCodec.SIG_COLS
        val rows = AutoSkipBetaCodec.SIG_ROWS
        val boxW = rect.width
        val boxH = rect.height
        var dst = 0
        for (row in 0 until rows) {
            val ry0 = rect.y0 + (row * boxH) / rows
            val ry1 = max(ry0 + 1, rect.y0 + ((row + 1) * boxH) / rows).coerceAtMost(rect.y1 + 1)
            for (col in 0 until cols) {
                val rx0 = rect.x0 + (col * boxW) / cols
                val rx1 = max(rx0 + 1, rect.x0 + ((col + 1) * boxW) / cols).coerceAtMost(rect.x1 + 1)
                var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0L
                for (py in ry0 until ry1) {
                    if (py !in span.yMin..span.yMax) continue
                    val rowBase = (py - span.yMin) * span.strideBytes
                    for (px in rx0 until rx1) {
                        val idx = rowBase + px * 4
                        if (idx >= 0 && idx + 3 < bandBytes.size) {
                            sumR += bandBytes[idx + rOff].toInt() and 0xFF
                            sumG += bandBytes[idx + 1].toInt() and 0xFF
                            sumB += bandBytes[idx + bOff].toInt() and 0xFF
                            cnt++
                        }
                    }
                }
                if (cnt > 0L) {
                    out[dst] = (sumR / cnt).toInt().toByte()
                    out[dst + 1] = (sumG / cnt).toInt().toByte()
                    out[dst + 2] = (sumB / cnt).toInt().toByte()
                }
                dst += 3
            }
        }
        return out
    }

    private fun countStackedHorizontalPills(
        bandBytes: ByteArray,
        span: VisionBandSpan,
        rect: VisionPixelRect,
        rOff: Int,
        bOff: Int,
        spec: VisionPrimitive.PillStack
    ): Int {
        val yStep = max(1, rect.height / 72)
        val xStep = max(1, rect.width / 32)
        var inPill = false
        var runRows = 0
        var pills = 0
        var py = rect.y0
        while (py <= rect.y1) {
            if (py in span.yMin..span.yMax) {
                val rowBase = (py - span.yMin) * span.strideBytes
                var hit = 0; var total = 0
                var px = rect.x0
                while (px <= rect.x1) {
                    val idx = rowBase + px * 4
                    if (idx >= 0 && idx + 3 < bandBytes.size) {
                        val r = bandBytes[idx + rOff].toInt() and 0xFF
                        val g = bandBytes[idx + 1].toInt() and 0xFF
                        val b = bandBytes[idx + bOff].toInt() and 0xFF
                        val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                        if (luma in spec.minLuma..spec.maxLuma) hit++
                        total++
                    }
                    px += xStep
                }
                val isPillRow = total > 0 && (hit.toFloat() / total.toFloat()) >= spec.minRowWidthRatio
                if (isPillRow) {
                    runRows++
                    if (!inPill && runRows >= 2) {
                        inPill = true
                        pills++
                    }
                } else {
                    inPill = false
                    runRows = 0
                }
            }
            py += yStep
        }
        return pills
    }
}
