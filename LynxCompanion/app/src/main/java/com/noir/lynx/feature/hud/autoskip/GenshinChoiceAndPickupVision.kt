package com.noir.lynx.feature.hud.autoskip

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Modular V5 Computer Vision analyzers for:
 * - Upper-left multi-opacity dialogue header discs & asymmetric NPC Service Menu detection
 * - Bottom-center speaker gold + dark subtitle corroboration (menu anti-false-positive shield)
 * - Right-side ranked dialogue choice pill column (1..5+ options & bottom choice fallback)
 * - Open-world loot pick-up strip (sprite-colorfulness filter isolating loot drops from NPC/Craft/Statue prompts)
 */
object GenshinChoiceAndPickupVision {

    data class HeaderOpacityBandSpec(
        val frameWidth: Int,
        val frameHeight: Int,
        val yMin: Int,
        val yMax: Int,
        val bandStartByte: Long,
        val bandEndByte: Long
    ) {
        val strideBytes: Int get() = frameWidth * 4
        val bandBytes: Int get() = (bandEndByte - bandStartByte).toInt().coerceAtLeast(0)
    }

    data class HeaderOpacityMetrics(
        val autoCreamPixels: Int,
        val rightCreamPixels: Int,
        val dimmedDiscCount: Int,
        val isAsymmetricNpcServiceMenu: Boolean,
        val hasOpenWorldMinimap: Boolean = false
    )

    data class BottomDialogueAnchorMetrics(
        val speakerGoldPixels: Int,
        val speakerGoldRows: Int,
        val subtitleWhiteRows: Int,
        val darkBgFraction: Float,
        val isBrightFullscreenMenu: Boolean,
        val isDimmedDialogueConfirmed: Boolean,
        val speakerGoldContiguousRows: Int = 0,
        val speakerGoldEdges: Int = 0,
        val subtitleStrokeRows: Int = 0,
        val hasHorizontalGoldDivider: Boolean = false,
        val goldDividerPixels: Int = 0,
        val inlineSpeakerGoldPixels: Int = 0,
        val inlineSpeakerGoldRows: Int = 0
    )

    data class MidSceneBandSpec(
        val frameWidth: Int,
        val frameHeight: Int,
        val yMin: Int,
        val yMax: Int,
        val bandStartByte: Long,
        val bandEndByte: Long
    ) {
        val strideBytes: Int get() = frameWidth * 4
        val bandBytes: Int get() = (bandEndByte - bandStartByte).toInt().coerceAtLeast(0)
    }

    data class DetectedChoicePill(
        val rankIndex: Int,
        val cy: Int,
        val tapX: Int
    )

    data class ChoiceScanResult(
        val pills: List<DetectedChoicePill>,
        val serviceOrExitPillCount: Int = 0
    ) {
        val hasNpcServiceOrExitPill: Boolean get() = serviceOrExitPillCount > 0
    }

    data class DetectedPickupPill(
        val cy: Int,
        val tapX: Int,
        val isLoot: Boolean
    )

    data class PickupScanResult(
        val lootPills: List<DetectedPickupPill>,
        val nonLootCount: Int
    ) {
        val hasLoot: Boolean get() = lootPills.isNotEmpty()
    }

    fun calculateHeaderOpacityBand(frameWidth: Int, frameHeight: Int): HeaderOpacityBandSpec {
        val w = max(frameWidth, frameHeight).coerceAtLeast(1280)
        val h = min(frameWidth, frameHeight).coerceAtLeast(720)
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val yMin = 0
        val maxSafeY = ((h * 195L) / 1000L).toInt().coerceAtLeast(90)
        val yMax = ((uiScaleH * 185f) / 1080f).toInt().coerceIn(90, maxSafeY.coerceAtMost(h - 1))
        val startByte = 16L
        val endByte = 16L + (yMax.toLong() + 1L) * w.toLong() * 4L
        return HeaderOpacityBandSpec(w, h, yMin, yMax, startByte, endByte)
    }

    fun calculateMidSceneBand(frameWidth: Int, frameHeight: Int): MidSceneBandSpec {
        val w = max(frameWidth, frameHeight).coerceAtLeast(1280)
        val h = min(frameWidth, frameHeight).coerceAtLeast(720)
        val yMin = ((h * 200L) / 1000L).toInt().coerceIn(0, h - 30)
        val yMax = ((h * 760L) / 1000L).toInt().coerceIn(yMin + 20, h - 1)
        val startByte = 16L + yMin.toLong() * w.toLong() * 4L
        val endByte = 16L + (yMax.toLong() + 1L) * w.toLong() * 4L
        return MidSceneBandSpec(w, h, yMin, yMax, startByte, endByte)
    }

    fun evaluateHeaderOpacity(
        bandBytes: ByteArray,
        spec: HeaderOpacityBandSpec,
        isBgra: Boolean = false
    ): HeaderOpacityMetrics {
        val bandH = (spec.yMax - spec.yMin) + 1
        val stride = spec.strideBytes
        if (bandBytes.size < bandH * stride || bandH <= 0) {
            return HeaderOpacityMetrics(0, 0, 0, false)
        }
        val rOff = if (isBgra) 2 else 0
        val gOff = 1
        val bOff = if (isBgra) 0 else 2

        fun idxAt(x: Int, y: Int): Int {
            if (x < 0 || x >= spec.frameWidth || y < spec.yMin || y > spec.yMax) return -1
            val idx = (y - spec.yMin) * stride + x * 4
            return if (idx >= 0 && idx + 3 < bandBytes.size) idx else -1
        }

        fun chR(idx: Int) = bandBytes[idx + rOff].toInt() and 0xFF
        fun chG(idx: Int) = bandBytes[idx + gOff].toInt() and 0xFF
        fun chB(idx: Int) = bandBytes[idx + bOff].toInt() and 0xFF
        fun lumaAt(idx: Int): Float = 0.299f * chR(idx) + 0.587f * chG(idx) + 0.114f * chB(idx)

        val w = spec.frameWidth
        val h = spec.frameHeight
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val s = uiScaleH / 1080f

        val hy1 = ((uiScaleH * 26f) / 1080f).toInt().coerceIn(spec.yMin, spec.yMax)
        val hy2 = ((uiScaleH * 84f) / 1080f).toInt().coerceIn(hy1, spec.yMax)

        val autoX1 = (w * 0.018f).toInt().coerceIn(0, w - 1)
        val autoX2 = (w * 0.080f).toInt().coerceIn(autoX1 + 1, w)
        val autoNotchX1 = (w * 0.085f).toInt().coerceIn(0, w - 1)
        val autoNotchX2 = (w * 0.130f).toInt().coerceIn(autoNotchX1 + 1, w)
        val notchGapX1 = (w * 0.132f).toInt().coerceIn(0, w - 1)
        val notchGapX2 = (w * 0.158f).toInt().coerceIn(notchGapX1 + 1, w)
        val rightX1 = (w * 0.095f).toInt().coerceIn(0, w - 1)
        val rightX2 = (w * 0.230f).toInt().coerceIn(rightX1 + 1, w)
        val notchRightX1 = (w * 0.160f).toInt().coerceIn(0, w - 1)
        val notchRightX2 = (w * 0.315f).toInt().coerceIn(notchRightX1 + 1, w)
        val farRightX1 = (w * 0.230f).toInt().coerceIn(0, w - 1)
        val farRightX2 = (w * 0.315f).toInt().coerceIn(farRightX1 + 1, w)

        var autoCream = 0
        var autoNotchCream = 0
        var notchGapCream = 0
        var rightCream = 0
        var notchRightCream = 0
        var farRightCream = 0
        for (py in hy1..hy2) {
            for (px in autoX1 until w.coerceAtMost(farRightX2)) {
                val idx = idxAt(px, py)
                if (idx >= 0 && GenshinDialogueVision.isDialogueColor(chR(idx), chG(idx), chB(idx))) {
                    if (px < autoX2) autoCream++
                    if (px in autoNotchX1 until autoNotchX2) autoNotchCream++
                    if (px in notchGapX1 until notchGapX2) notchGapCream++
                    if (px in rightX1 until rightX2) rightCream++
                    if (px in notchRightX1 until notchRightX2) notchRightCream++
                    if (px >= farRightX1) farRightCream++
                }
            }
        }

        val scaleSq = max(0.45f, s * s)
        val autoThresh = (300f * scaleSq).toInt()
        val gapMaxThresh = (650f * scaleSq).toInt()
        val rightThresh = (1500f * scaleSq).toInt()
        val notchRightThresh = (1200f * scaleSq).toInt()
        val farRightThresh = (700f * scaleSq).toInt()

        // Left punch-hole / display cutout (e.g. X698 2460x1080) shifts "[>] Otomatis [=] [eye] [vol]"
        // rightward so [>] sits at 9.1%-12.2%, text gap follows at 12.2%-16%+, and [=][eye][vol] span 16%-31.5%.
        val isNotchShiftedDialogue = autoCream < autoThresh &&
            autoNotchCream >= autoThresh &&
            notchGapCream < gapMaxThresh &&
            notchRightCream >= notchRightThresh &&
            farRightCream >= farRightThresh

        val isUnshiftedNpcService = autoCream < autoThresh &&
            rightCream >= rightThresh &&
            !isNotchShiftedDialogue

        val isNotchShiftedNpcService = autoCream < autoThresh &&
            autoNotchCream < autoThresh &&
            notchRightCream >= notchRightThresh

        val isNpcService = isUnshiftedNpcService || isNotchShiftedNpcService

        // Dimmed circular ring-vs-core contrast detector in upper-left strip (widened for left punch-hole cutout)
        val diam = max(22f, (uiScaleH * 46f) / 1080f)
        val rad = diam * 0.5f
        val hdrW = (w * 0.33f).toInt().coerceAtMost(w)
        val cyLo = ((uiScaleH * 44f) / 1080f).toInt().coerceIn(spec.yMin + rad.toInt() + 1, spec.yMax - rad.toInt() - 1)
        val cyHi = ((uiScaleH * 68f) / 1080f).toInt().coerceIn(cyLo, spec.yMax - rad.toInt() - 1)
        val cxLo = max(rad.toInt() + 2, (w * 0.022f).toInt())
        val cxHi = min(hdrW - rad.toInt() - 2, (w * 0.310f).toInt())
        val stepX = max(2, (diam / 10f).toInt())
        val stepY = max(2, (diam / 12f).toInt())
        val minNmsDist = (diam * 0.9f).toInt()

        val ringDx = floatArrayOf(0.72f, -0.72f, 0f, 0f, 0.52f, -0.52f, 0.52f, -0.52f)
        val ringDy = floatArrayOf(0f, 0f, 0.72f, -0.72f, 0.52f, 0.52f, -0.52f, -0.52f)
        val coreDx = floatArrayOf(0f, 0.25f, -0.25f, 0f, 0f)
        val coreDy = floatArrayOf(0f, 0f, 0f, 0.25f, -0.25f)
        val outDx = floatArrayOf(-1.18f, 1.18f, -1.18f, 1.18f)
        val outDy = floatArrayOf(-1.18f, -1.18f, 1.18f, 1.18f)

        var lastDimX = -1000
        val detectedDimYs = ArrayList<Int>()
        var cx = cxLo
        while (cx <= cxHi) {
            var bestSc = 0f
            var bestCy = 0
            var cy = cyLo
            while (cy <= cyHi) {
                var rSum = 0f
                var rSumSq = 0f
                var valid = true
                for (k in 0 until 8) {
                    val idx = idxAt((cx + ringDx[k] * rad).toInt(), (cy + ringDy[k] * rad).toInt())
                    if (idx < 0) { valid = false; break }
                    val l = lumaAt(idx)
                    rSum += l
                    rSumSq += l * l
                }
                if (!valid) { cy += stepY; continue }
                val rm = rSum / 8f
                val variance = max(0f, (rSumSq / 8f) - rm * rm)
                if (sqrt(variance) > 26f) { cy += stepY; continue }

                var cSum = 0f
                for (k in 0 until 5) {
                    val idx = idxAt((cx + coreDx[k] * rad).toInt(), (cy + coreDy[k] * rad).toInt())
                    if (idx < 0) { valid = false; break }
                    cSum += lumaAt(idx)
                }
                if (!valid) { cy += stepY; continue }
                val cm = cSum / 5f
                if (rm - cm < 5f) { cy += stepY; continue }

                var oSum = 0f
                for (k in 0 until 4) {
                    val idx = idxAt((cx + outDx[k] * rad).toInt(), (cy + outDy[k] * rad).toInt())
                    if (idx < 0) { valid = false; break }
                    oSum += lumaAt(idx)
                }
                if (!valid) { cy += stepY; continue }
                val om = oSum / 4f

                if ((rm - om) >= 10f) {
                    val sc = (rm - om) + (rm - cm)
                    if (sc > bestSc) {
                        bestSc = sc
                        bestCy = cy
                    }
                }
                cy += stepY
            }
            if (bestSc > 0f && (detectedDimYs.isEmpty() || (cx - lastDimX) >= minNmsDist)) {
                detectedDimYs.add(bestCy)
                lastDimX = cx
            }
            cx += stepX
        }

        // Only count dimmed discs horizontally aligned on the dialogue control row
        val yAlignTol = max(4, (5f * s).toInt())
        var dimDiscCount = 0
        for (y0 in detectedDimYs) {
            val aligned = detectedDimYs.count { abs(it - y0) <= yAlignTol }
            if (aligned > dimDiscCount) dimDiscCount = aligned
        }

        // Open-World Minimap cyan player arrow shield (protects story-walk / town / low-HP frames without bottom green HP bar)
        var hasOpenWorldMinimap = false
        val minimapCheckMinY = ((uiScaleH * 140f) / 1080f).toInt()
        if (spec.yMax >= minimapCheckMinY) {
            val my = min(spec.yMax - (25f * s).toInt(), (h * 0.144f).toInt()).coerceAtLeast(spec.yMin)
            val rIn = max(14, (24f * s).toInt())
            val rOut = max(32, (52f * s).toInt())
            val mxFracs = floatArrayOf(0.068f, 0.075f, 0.082f, 0.089f, 0.096f, 0.103f, 0.110f, 0.117f, 0.124f)
            var bestInCyan = 0
            var bestOutRatio = 1f
            for (mxFrac in mxFracs) {
                val mx = (w * mxFrac).toInt()
                var inCyan = 0
                var dy = -rIn
                while (dy <= rIn) {
                    val py = my + dy
                    if (py in spec.yMin..spec.yMax) {
                        var dx = -rIn
                        while (dx <= rIn) {
                            val idx = idxAt(mx + dx, py)
                            if (idx >= 0) {
                                val r = chR(idx); val g = chG(idx); val b = chB(idx)
                                if (r <= 95 && g >= 185 && b >= 225 && (b - r) >= 130 && (g - r) >= 90) {
                                    inCyan++
                                }
                            }
                            dx += 2
                        }
                    }
                    dy += 2
                }
                if (inCyan > bestInCyan) {
                    var outCyan = 0
                    var outTot = 0
                    for (ody in intArrayOf(-rOut, 0, rOut)) {
                        val py = my + ody
                        if (py !in spec.yMin..spec.yMax) continue
                        var dx = -rOut
                        while (dx <= rOut) {
                            if (abs(ody) >= rIn || abs(dx) >= rIn) {
                                val idx = idxAt(mx + dx, py)
                                if (idx >= 0) {
                                    outTot++
                                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                                    if (r <= 95 && g >= 185 && b >= 225 && (b - r) >= 130 && (g - r) >= 90) {
                                        outCyan++
                                    }
                                }
                            }
                            dx += 4
                        }
                    }
                    bestInCyan = inCyan
                    bestOutRatio = if (outTot > 0) outCyan.toFloat() / outTot.toFloat() else 1f
                }
            }
            hasOpenWorldMinimap = bestInCyan >= (35f * scaleSq).toInt().coerceAtLeast(18) && bestOutRatio < 0.18f
        }

        return HeaderOpacityMetrics(
            autoCreamPixels = if (isNotchShiftedDialogue) autoNotchCream else autoCream,
            rightCreamPixels = if (isNotchShiftedDialogue) notchRightCream else rightCream,
            dimmedDiscCount = dimDiscCount,
            isAsymmetricNpcServiceMenu = isNpcService,
            hasOpenWorldMinimap = hasOpenWorldMinimap
        )
    }

    fun evaluateBottomDialogueAnchor(
        bandBytes: ByteArray,
        spec: GenshinSkipEngine.BottomSceneBandSpec,
        isBgra: Boolean = false
    ): BottomDialogueAnchorMetrics {
        val bandH = (spec.yMax - spec.yMin) + 1
        val stride = spec.strideBytes
        if (bandBytes.size < bandH * stride || bandH <= 0) {
            return BottomDialogueAnchorMetrics(0, 0, 0, 0f, false, false)
        }
        val rOff = if (isBgra) 2 else 0
        val gOff = 1
        val bOff = if (isBgra) 0 else 2

        fun idxAt(x: Int, y: Int): Int {
            if (x < 0 || x >= spec.frameWidth || y < spec.yMin || y > spec.yMax) return -1
            val idx = (y - spec.yMin) * stride + x * 4
            return if (idx >= 0 && idx + 3 < bandBytes.size) idx else -1
        }

        fun chR(idx: Int) = bandBytes[idx + rOff].toInt() and 0xFF
        fun chG(idx: Int) = bandBytes[idx + gOff].toInt() and 0xFF
        fun chB(idx: Int) = bandBytes[idx + bOff].toInt() and 0xFF

        val w = spec.frameWidth
        val h = spec.frameHeight
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val s = uiScaleH / 1080f

        val sy1 = (h * 0.68f).toInt().coerceIn(spec.yMin, spec.yMax)
        val sy2 = (h * 0.88f).toInt().coerceIn(sy1, spec.yMax)
        val sx1 = (w * 0.42f).toInt().coerceIn(0, w - 1)
        val sx2 = (w * 0.58f).toInt().coerceIn(sx1, w)
        val minSpkRowPx = max(4, (6f * s).toInt())

        var spkPx = 0
        var spkRows = 0
        val sySpan = (sy2 - sy1).coerceAtLeast(0)
        val spkRowOk = BooleanArray(sySpan)
        val spkRowEdges = IntArray(sySpan)
        for (py in sy1 until sy2) {
            var rowGold = 0
            var rowEdges = 0
            var prevGold = false
            for (px in sx1 until sx2) {
                val idx = idxAt(px, py)
                if (idx >= 0) {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    val hit = r in 185..255 && g in 145..235 && b <= 115 && r >= g && (r - b) >= 85
                    if (hit) {
                        spkPx++
                        rowGold++
                    }
                    if (px > sx1 && hit != prevGold) rowEdges++
                    prevGold = hit
                }
            }
            if (rowGold >= minSpkRowPx) {
                spkRows++
                val idxRow = py - sy1
                spkRowOk[idxRow] = true
                spkRowEdges[idxRow] = rowEdges
            }
        }

        // Contiguous speaker-name text band & letter stroke edge count (rejects costumes / lanterns / smooth UI shapes)
        var bestBandRows = 0
        var bestBandEdges = 0
        var bestBandBottomY = sy1
        var curBandRows = 0
        var curBandEdges = 0
        var gapRows = 0
        for (i in 0 until sySpan) {
            if (spkRowOk[i]) {
                curBandRows++
                curBandEdges += spkRowEdges[i]
                gapRows = 0
                if (curBandRows > bestBandRows) {
                    bestBandRows = curBandRows
                    bestBandEdges = curBandEdges
                    bestBandBottomY = sy1 + i
                }
            } else {
                gapRows++
                if (gapRows > 2) {
                    curBandRows = 0
                    curBandEdges = 0
                }
            }
        }

        val subY1 = (h * 0.74f).toInt().coerceIn(spec.yMin, spec.yMax)
        val subStartY = if (bestBandRows > 0) max(subY1, bestBandBottomY + (4f * s).toInt()).coerceAtMost(spec.yMax) else subY1
        val subY2 = (h * 0.94f).toInt().coerceIn(subY1, spec.yMax)
        val subX1 = (w * 0.22f).toInt().coerceIn(0, w - 1)
        val subX2 = (w * 0.78f).toInt().coerceIn(subX1, w)
        val minSubRowPx = max(12, (20f * s).toInt())
        val minSubStrokeEdges = max(16, (22f * s).toInt())
        val maxSubWhitePerRow = ((subX2 - subX1) * 0.45f).toInt()

        var subWhiteRows = 0
        var subStrokeRows = 0
        var darkBgCount = 0L
        var subTot = 0L
        for (py in subY1 until subY2) {
            var rowWhite = 0
            var rowWhiteEdges = 0
            var prevWhite = false
            for (px in subX1 until subX2) {
                val idx = idxAt(px, py)
                if (idx >= 0) {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    subTot++
                    val mx = max(r, max(g, b))
                    val mn = min(r, min(g, b))
                    val isWhite = mx >= 210 && (mx - mn) <= 35
                    if (isWhite) rowWhite++
                    if (px > subX1 && isWhite != prevWhite) rowWhiteEdges++
                    prevWhite = isWhite
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    if (luma < 95f) darkBgCount++
                }
            }
            if (rowWhite >= minSubRowPx) {
                subWhiteRows++
                if (py >= subStartY && rowWhiteEdges >= minSubStrokeEdges && rowWhite <= maxSubWhitePerRow) {
                    subStrokeRows++
                }
            }
        }

        val darkBgFrac = if (subTot > 0L) darkBgCount.toFloat() / subTot.toFloat() else 0f
        val scaleSq = max(0.45f, s * s)
        val hasGoldSpeakerName = bestBandRows in (24f * s).toInt()..(38f * s).toInt() &&
            spkPx >= (800f * scaleSq).toInt() &&
            bestBandEdges >= (240f * s).toInt()

        // 1. Thin symmetric horizontal gold divider line below speaker name (y = 65%..86% H, x = 25%..75% W, strideX = 2)
        val divY1 = (h * 0.65f).toInt().coerceIn(spec.yMin, spec.yMax)
        val divY2 = (h * 0.86f).toInt().coerceIn(divY1, spec.yMax)
        val divX1 = (w * 0.25f).toInt().coerceIn(0, w - 1)
        val divX2 = (w * 0.75f).toInt().coerceIn(divX1 + 2, w)
        val divMidX = (divX1 + divX2) / 2
        val divRows = (divY2 - divY1).coerceAtLeast(0)
        val divRowSums = IntArray(divRows)
        val divRowLeft = IntArray(divRows)
        val divRowRight = IntArray(divRows)
        for (py in divY1 until divY2) {
            var leftPx = 0
            var rightPx = 0
            var px = divX1
            while (px < divX2) {
                val idx = idxAt(px, py)
                if (idx >= 0) {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    if (r >= 155 && g >= 115 && r >= g && (r - b) >= 40 && (g - b) >= 20) {
                        if (px < divMidX) leftPx += 2 else rightPx += 2
                    }
                }
                px += 2
            }
            val rIdx = py - divY1
            divRowLeft[rIdx] = leftPx
            divRowRight[rIdx] = rightPx
            divRowSums[rIdx] = leftPx + rightPx
        }
        val minDivRowPx = (180f * s).toInt()
        val minDivSidePx = (60f * s).toInt()
        val thinOffset = max(4, (6f * s).toInt())
        val maxDivGap = max(4, (6f * s).toInt())
        var bestDivPx = 0
        var bestDivRowIdx = -1
        for (i in 0 until divRows) {
            val rowPx = divRowSums[i]
            if (rowPx < minDivRowPx || divRowLeft[i] < minDivSidePx || divRowRight[i] < minDivSidePx) continue
            val abvPx = if (i >= thinOffset) divRowSums[i - thinOffset] else 0
            val blwPx = if (i + thinOffset < divRows) divRowSums[i + thinOffset] else 0
            if (abvPx > rowPx * 0.30f || blwPx > rowPx * 0.30f) continue
            if (rowPx > bestDivPx) {
                bestDivPx = rowPx
                bestDivRowIdx = i
            }
        }
        var bestDivRun = 0
        if (bestDivRowIdx >= 0) {
            val py = divY1 + bestDivRowIdx
            var curRun = 0
            var gap = 0
            var px = divX1
            while (px < divX2) {
                val idx = idxAt(px, py)
                val hit = idx >= 0 && run {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    r >= 155 && g >= 115 && r >= g && (r - b) >= 40 && (g - b) >= 20
                }
                if (hit) {
                    curRun += 2 + gap
                    gap = 0
                    if (curRun > bestDivRun) bestDivRun = curRun
                } else if (curRun > 0) {
                    gap += 2
                    if (gap > maxDivGap) {
                        curRun = 0
                        gap = 0
                    }
                }
                px += 2
            }
        }
        val hasHorizDivider = bestDivRun >= (140f * s).toInt()

        // 2. Inline CG comic speaker name (left side x = 10%..36% W, y = 74%..88% H, strideX = 2)
        val inlY1 = (h * 0.74f).toInt().coerceIn(spec.yMin, spec.yMax)
        val inlY2 = (h * 0.88f).toInt().coerceIn(inlY1, spec.yMax)
        val inlX1 = (w * 0.10f).toInt().coerceIn(0, w - 1)
        val inlX2 = (w * 0.36f).toInt().coerceIn(inlX1 + 2, w)
        val minInlRowPx = max(4, (6f * s).toInt())
        var inlPx = 0
        var inlBestRows = 0
        var inlCurRows = 0
        var inlGapRows = 0
        for (py in inlY1 until inlY2) {
            var rowHit = 0
            var px = inlX1
            while (px < inlX2) {
                val idx = idxAt(px, py)
                if (idx >= 0) {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    if (r in 185..255 && g in 145..235 && b <= 115 && r >= g && (r - b) >= 85) {
                        rowHit += 2
                        inlPx += 2
                    }
                }
                px += 2
            }
            if (rowHit >= minInlRowPx) {
                inlCurRows++
                inlGapRows = 0
                if (inlCurRows > inlBestRows) inlBestRows = inlCurRows
            } else {
                inlGapRows++
                if (inlGapRows > 2) inlCurRows = 0
            }
        }

        val isBrightMenu = if (hasHorizDivider) {
            false
        } else {
            subWhiteRows >= (150f * s).toInt() || (darkBgFrac < 0.30f && !hasGoldSpeakerName)
        }

        val isDimmedConfirmed = !isBrightMenu &&
            hasGoldSpeakerName &&
            subWhiteRows >= (15f * s).toInt() &&
            subStrokeRows >= (10f * s).toInt() &&
            darkBgFrac >= 0.10f

        return BottomDialogueAnchorMetrics(
            speakerGoldPixels = spkPx,
            speakerGoldRows = spkRows,
            subtitleWhiteRows = subWhiteRows,
            darkBgFraction = darkBgFrac,
            isBrightFullscreenMenu = isBrightMenu,
            isDimmedDialogueConfirmed = isDimmedConfirmed,
            speakerGoldContiguousRows = bestBandRows,
            speakerGoldEdges = bestBandEdges,
            subtitleStrokeRows = subStrokeRows,
            hasHorizontalGoldDivider = hasHorizDivider,
            goldDividerPixels = bestDivPx,
            inlineSpeakerGoldPixels = inlPx,
            inlineSpeakerGoldRows = inlBestRows
        )
    }

    /**
     * Connected Pill-Box Segmentation V6: scans BOTH right-hand choice icon columns
     * (notch-shifted `icCxFrac = 0.635f` and unshifted `icCxFrac = 0.679f`, `y = 19%..72.5% H`).
     * Separates dark capsule background from crisp text strokes so 1-, 2-, and 3-line pills stay
     * intact, measures each pill's dynamic right edge for exact `tapX` placement, and isolates
     * speech bubbles (`[...]`) from NPC service/exit icons (`[<-]`, colored icons, gold text).
     */
    fun evaluateDialogueChoices(
        midBytes: ByteArray,
        spec: MidSceneBandSpec,
        isBgra: Boolean = false
    ): ChoiceScanResult {
        val bandH = (spec.yMax - spec.yMin) + 1
        val stride = spec.strideBytes
        if (midBytes.size < bandH * stride || bandH <= 0) {
            return ChoiceScanResult(emptyList(), 0)
        }
        val rOff = if (isBgra) 2 else 0
        val gOff = 1
        val bOff = if (isBgra) 0 else 2

        fun idxAt(x: Int, y: Int): Int {
            if (x < 0 || x >= spec.frameWidth || y < spec.yMin || y > spec.yMax) return -1
            val idx = (y - spec.yMin) * stride + x * 4
            return if (idx >= 0 && idx + 3 < midBytes.size) idx else -1
        }

        fun chR(idx: Int) = midBytes[idx + rOff].toInt() and 0xFF
        fun chG(idx: Int) = midBytes[idx + gOff].toInt() and 0xFF
        fun chB(idx: Int) = midBytes[idx + bOff].toInt() and 0xFF

        val w = spec.frameWidth
        val h = spec.frameHeight
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val s = uiScaleH / 1080f
        val scaleSq = max(0.45f, s * s)
        val cyTop = (h * 0.190f).toInt().coerceIn(spec.yMin, spec.yMax)
        val cyBot = (h * 0.725f).toInt().coerceIn(cyTop, spec.yMax)
        val rowCount = (cyBot - cyTop).coerceAtLeast(0)
        if (rowCount == 0) return ChoiceScanResult(emptyList(), 0)

        val minRowIconPx = max(4, (5f * s).toInt())
        val minSpan = max(6, (10f * s).toInt())
        val maxSpan = max(28, (54f * s).toInt())
        val mergeGap = max(6, (13f * s).toInt())
        val iconHalfX = (22f * s).toInt().coerceAtLeast(12)
        val iconHalfY = (18f * s).toInt().coerceAtLeast(10)
        val nearStripWidth = (93f * s).toInt().coerceAtLeast(48)
        val minPillH = (28f * s).toInt().coerceAtLeast(16)
        val maxVertExpand = (44f * s).toInt().coerceAtLeast(24)
        val minPillW = (115f * s).toInt().coerceAtLeast(70)
        val minTextCombined = (140f * scaleSq).toInt()
        val minEdges = max(10, (16f * s).toInt())
        val minSpeechWhite = (720f * scaleSq).toInt()
        val minCompactSpeechWhite = (350f * scaleSq).toInt()
        val minCompactDensity = 24f * s
        val maxSpeechWhite = (1160f * scaleSq).toInt()
        val maxIconWhiteWall = (1180f * scaleSq).toInt()
        val minNoiseWhite = (240f * scaleSq).toInt()
        val minNoiseColor = (120f * scaleSq).toInt()
        val maxSpeechColor = (90f * scaleSq).toInt()
        val maxSpeechGoldText = (250f * scaleSq).toInt()
        val dedupDist = (48f * s).toInt().coerceAtLeast(28)
        val maxStackGap = (145f * s).toInt().coerceAtLeast(90)
        val edgeTraceHalfY = (14f * s).toInt().coerceAtLeast(8)
        val textHalfY = (26f * s).toInt().coerceAtLeast(14)
        val capsuleCheckHalfY = (22f * s).toInt().coerceAtLeast(12)
        val maxRightEdge = (w * 0.96f).toInt().coerceAtMost(w)

        fun scanColumn(icCxFrac: Float): ChoiceScanResult {
            val cx = (w * icCxFrac).toInt()
            val ix1 = (cx - iconHalfX).coerceIn(0, w - 1)
            val ix2 = (cx + iconHalfX).coerceIn(ix1 + 1, w)
            val nx1 = ix2.coerceAtMost(w - 1)
            val nx2 = (nx1 + nearStripWidth).coerceIn(nx1 + 1, w)

            val icW = IntArray(rowCount)
            val icC = IntArray(rowCount)
            val icWCore = IntArray(rowCount)
            val icCCore = IntArray(rowCount)
            val coreHalfX = (18f * s).toInt().coerceAtLeast(10)
            val coreX1 = (cx - coreHalfX).coerceIn(ix1, ix2)
            val coreX2 = (cx + coreHalfX).coerceIn(coreX1, ix2)
            val rDark = FloatArray(rowCount)
            val rPill = FloatArray(rowCount)
            val cand = BooleanArray(rowCount)

            for (i in 0 until rowCount) {
                val py = cyTop + i
                var wCnt = 0
                var cCnt = 0
                var wCore = 0
                var cCore = 0
                for (px in ix1 until ix2) {
                    val idx = idxAt(px, py)
                    if (idx >= 0) {
                        val r = chR(idx); val g = chG(idx); val b = chB(idx)
                        val mx = max(r, max(g, b))
                        val mn = min(r, min(g, b))
                        val sat = mx - mn
                        if (mx >= 185 && sat <= 45) {
                            wCnt++
                            if (px in coreX1 until coreX2) wCore++
                        } else if (mx >= 145 && sat > 45) {
                            cCnt++
                            if (px in coreX1 until coreX2) cCore++
                        }
                    }
                }
                icW[i] = wCnt
                icC[i] = cCnt
                icWCore[i] = wCore
                icCCore[i] = cCore

                var darkCnt = 0
                var pillCnt = 0
                var totBg = 0
                var px = nx1
                while (px < nx2) {
                    val idx = idxAt(px, py)
                    if (idx >= 0) {
                        val r = chR(idx); val g = chG(idx); val b = chB(idx)
                        totBg++
                        val luma = 0.299f * r + 0.587f * g + 0.114f * b
                        val isDark = luma < 118f
                        if (isDark) {
                            darkCnt++
                            pillCnt++
                        } else {
                            val mx = max(r, max(g, b))
                            val mn = min(r, min(g, b))
                            val isTxt = (mx >= 195 && (mx - mn) <= 45) ||
                                (r >= 195 && g >= 160 && b <= 115 && (r - b) >= 80)
                            if (isTxt) pillCnt++
                        }
                    }
                    px += 2
                }
                val dRatio = if (totBg > 0) darkCnt.toFloat() / totBg.toFloat() else 0f
                val pRatio = if (totBg > 0) pillCnt.toFloat() / totBg.toFloat() else 0f
                rDark[i] = dRatio
                rPill[i] = pRatio
                if ((wCnt >= minRowIconPx || cCnt >= minRowIconPx) && pRatio >= 0.55f && dRatio >= 0.20f) {
                    cand[i] = true
                }
            }

            val rawBands = ArrayList<Pair<Int, Int>>()
            var inBand = false
            var startY = 0
            for (i in 0 until rowCount) {
                if (cand[i]) {
                    if (!inBand) {
                        inBand = true
                        startY = cyTop + i
                    }
                } else if (inBand) {
                    inBand = false
                    if ((cyTop + i) - startY >= minSpan) {
                        rawBands.add(startY to (cyTop + i))
                    }
                }
            }
            if (inBand && (cyBot - startY) >= minSpan) {
                rawBands.add(startY to cyBot)
            }

            val merged = ArrayList<Pair<Int, Int>>()
            for ((a, b) in rawBands) {
                val prev = merged.lastOrNull()
                if (prev != null && a - prev.second <= mergeGap) {
                    merged[merged.lastIndex] = prev.first to b
                } else {
                    merged.add(a to b)
                }
            }

            data class CandidatePill(val cy: Int, val tapX: Int, val isSpeech: Boolean, val iwSum: Int)
            val rawPills = ArrayList<CandidatePill>()

            for ((a, b) in merged) {
                val span = b - a
                if (span !in minSpan..maxSpan) continue
                val cy = (a + b) / 2

                // 1. 2D dark-capsule mean check around icon (rejects snow/bright wall/clothing)
                val dy1 = max(0, cy - capsuleCheckHalfY - cyTop)
                val dy2 = min(rowCount, cy + capsuleCheckHalfY - cyTop)
                if (dy2 <= dy1) continue
                var darkSum = 0f
                for (ri in dy1 until dy2) darkSum += rDark[ri]
                if (darkSum / (dy2 - dy1).toFloat() < 0.45f) continue

                // 2. Vertical pill capsule extent
                var ptop = cy
                val ptopLimit = max(cyTop, cy - maxVertExpand)
                while (ptop > ptopLimit) {
                    val ri = ptop - cyTop
                    if (rPill[ri] >= 0.55f && rDark[ri] >= 0.18f) ptop-- else break
                }
                var pbot = cy
                val pbotLimit = min(cyBot - 1, cy + maxVertExpand)
                while (pbot < pbotLimit) {
                    val ri = pbot - cyTop
                    if (rPill[ri] >= 0.55f && rDark[ri] >= 0.18f) pbot++ else break
                }
                if (pbot - ptop < minPillH) continue

                // 3. Dynamic right-edge trace (handles short "Ada apa?" AND wide 2-3 line pills)
                val vy1 = max(cyTop, cy - edgeTraceHalfY)
                val vy2 = min(cyBot, cy + edgeTraceHalfY)
                var endX = nx1
                var gapSteps = 0
                var sx = nx1
                while (sx < maxRightEdge) {
                    var colDark = 0
                    var colTot = 0
                    var colTxt = false
                    var py = vy1
                    while (py < vy2) {
                        val idx = idxAt(sx, py)
                        if (idx >= 0) {
                            val r = chR(idx); val g = chG(idx); val bCh = chB(idx)
                            colTot++
                            val luma = 0.299f * r + 0.587f * g + 0.114f * bCh
                            if (luma < 118f) {
                                colDark++
                            } else if (!colTxt) {
                                val mx = max(r, max(g, bCh))
                                val mn = min(r, min(g, bCh))
                                colTxt = (mx >= 195 && (mx - mn) <= 45) ||
                                    (r >= 195 && g >= 160 && bCh <= 115 && (r - bCh) >= 80)
                            }
                        }
                        py += 2
                    }
                    val dColRatio = if (colTot > 0) colDark.toFloat() / colTot.toFloat() else 0f
                    if (dColRatio >= 0.35f || colTxt) {
                        endX = sx
                        gapSteps = 0
                    } else {
                        gapSteps++
                        if (gapSteps > 5) break
                    }
                    sx += 4
                }
                val pillRightX = endX
                if (pillRightX - ix1 < minPillW) continue

                // 4. In-box text stroke check (strided stepX=2, stepY=2)
                val ty1 = max(cyTop, cy - textHalfY)
                val ty2 = min(cyBot, cy + textHalfY)
                if (ty2 <= ty1 + 6) continue
                var twCnt = 0
                var tgCnt = 0
                var edges = 0
                var py = ty1
                while (py < ty2) {
                    var prev = false
                    var px = nx1
                    while (px < pillRightX) {
                        val idx = idxAt(px, py)
                        if (idx >= 0) {
                            val r = chR(idx); val g = chG(idx); val bCh = chB(idx)
                            val mx = max(r, max(g, bCh))
                            val mn = min(r, min(g, bCh))
                            val isTw = mx >= 200 && (mx - mn) <= 42
                            val isTg = r >= 195 && g >= 160 && bCh <= 115 && (r - bCh) >= 80
                            if (isTw) twCnt += 4
                            else if (isTg) tgCnt += 4
                            val cur = isTw || isTg
                            if (px > nx1 && cur != prev) edges++
                            prev = cur
                        }
                        px += 2
                    }
                    py += 2
                }
                if ((twCnt + tgCnt) < minTextCombined || edges < minEdges) continue

                // 5. Icon classification strictly inside [cy-18*s .. cy+18*s, cx-18*s .. cx+18*s]
                //    (excludes adjacent text pixels at cx+18..22*s that previously inflated speech bubbles >1160)
                val iy1 = max(cyTop, cy - iconHalfY)
                val iy2 = min(cyBot, cy + iconHalfY)
                var iwSum = 0
                var icSum = 0
                for (ry in iy1 until iy2) {
                    val rowIdx = ry - cyTop
                    iwSum += icWCore[rowIdx]
                    icSum += icCCore[rowIdx]
                }
                if (iwSum < minNoiseWhite && icSum < minNoiseColor) continue
                if (iwSum > maxIconWhiteWall) continue

                val isSolidSpeech = iwSum in minSpeechWhite..maxSpeechWhite
                val isCompactSpeech = span <= (22f * s).toInt() &&
                    iwSum >= minCompactSpeechWhite &&
                    (iwSum.toFloat() / span.coerceAtLeast(1).toFloat()) >= minCompactDensity
                val isSpeech = (isSolidSpeech || isCompactSpeech) &&
                    iwSum <= maxSpeechWhite &&
                    icSum < maxSpeechColor &&
                    tgCnt < maxSpeechGoldText

                // 6. Dynamic exact tapX strictly inside the measured pill box
                val padX = (14f * s).toInt()
                val rawTapX = nx1 + min(((pillRightX - nx1) * 0.45f).toInt(), (160f * s).toInt())
                val minTapX = nx1 + padX
                val maxTapX = (pillRightX - padX).coerceAtLeast(minTapX)
                val dynamicTapX = rawTapX.coerceIn(minTapX, maxTapX)

                rawPills.add(CandidatePill(cy = cy, tapX = dynamicTapX, isSpeech = isSpeech, iwSum = iwSum))
            }

            // Deduplicate candidates closer than 48*s vertically (prefer speech bubble, then larger icon)
            val deduped = ArrayList<CandidatePill>(rawPills.size)
            for (c in rawPills) {
                val prev = deduped.lastOrNull()
                if (prev != null && abs(c.cy - prev.cy) < dedupDist) {
                    if ((c.isSpeech && !prev.isSpeech) || (c.isSpeech == prev.isSpeech && c.iwSum > prev.iwSum)) {
                        deduped[deduped.lastIndex] = c
                    }
                } else {
                    deduped.add(c)
                }
            }

            // Prune isolated background noise floating far above the bottommost pill stack
            val stacked = if (deduped.size >= 2) {
                val kept = ArrayList<CandidatePill>(deduped.size)
                kept.add(deduped.last())
                for (i in deduped.lastIndex - 1 downTo 0) {
                    val c = deduped[i]
                    if (kept.last().cy - c.cy <= maxStackGap) {
                        kept.add(c)
                    } else {
                        break
                    }
                }
                kept.reverse()
                kept
            } else {
                deduped
            }

            val speechPills = ArrayList<DetectedChoicePill>()
            var nonSpeechCount = 0
            for (c in stacked) {
                if (c.isSpeech) {
                    speechPills.add(DetectedChoicePill(rankIndex = speechPills.size + 1, cy = c.cy, tapX = c.tapX))
                } else {
                    nonSpeechCount++
                }
            }
            return ChoiceScanResult(speechPills, nonSpeechCount)
        }

        val notchResult = scanColumn(0.635f)
        val unshiftedResult = scanColumn(0.679f)
        val notchTotal = notchResult.pills.size + notchResult.serviceOrExitPillCount
        val unshiftedTotal = unshiftedResult.pills.size + unshiftedResult.serviceOrExitPillCount
        return when {
            notchResult.pills.isNotEmpty() && unshiftedResult.pills.isEmpty() -> notchResult
            unshiftedResult.pills.isNotEmpty() && notchResult.pills.isEmpty() -> unshiftedResult
            unshiftedTotal > notchTotal -> unshiftedResult
            notchTotal > unshiftedTotal -> notchResult
            unshiftedResult.pills.size > notchResult.pills.size -> unshiftedResult
            else -> notchResult
        }
    }

    /**
     * Selects the exact choice pill matching user preference:
     * - [choiceRank] `1..5` (top-down 1-based rank, clamped safely to `[pills.size]` when fewer pills appear)
     * - [choiceRank] `0` selects the bottommost option (`pills.last()`)
     */
    fun selectChoiceByRank(
        pills: List<DetectedChoicePill>,
        choiceRank: Int
    ): GenshinSkipEngine.TapTarget? {
        if (pills.isEmpty()) return null
        val chosen = if (choiceRank <= 0) {
            pills.last()
        } else {
            val idx = (choiceRank - 1).coerceIn(0, pills.lastIndex)
            pills[idx]
        }
        return GenshinSkipEngine.TapTarget(chosen.tapX, chosen.cy)
    }

    /**
     * Scans the open-world right-middle interaction column (x = 59.6%..75.0% W, y = 26%..74% H)
     * when Open World HP bar is active, distinguishing colorful loot drop sprites from monochrome
     * NPC speech/craft/statue/waypoint icons.
     */
    fun evaluateOpenWorldPickups(
        midBytes: ByteArray,
        spec: MidSceneBandSpec,
        isBgra: Boolean = false
    ): PickupScanResult {
        val bandH = (spec.yMax - spec.yMin) + 1
        val stride = spec.strideBytes
        if (midBytes.size < bandH * stride || bandH <= 0) {
            return PickupScanResult(emptyList(), 0)
        }
        val rOff = if (isBgra) 2 else 0
        val gOff = 1
        val bOff = if (isBgra) 0 else 2

        fun idxAt(x: Int, y: Int): Int {
            if (x < 0 || x >= spec.frameWidth || y < spec.yMin || y > spec.yMax) return -1
            val idx = (y - spec.yMin) * stride + x * 4
            return if (idx >= 0 && idx + 3 < midBytes.size) idx else -1
        }

        fun chR(idx: Int) = midBytes[idx + rOff].toInt() and 0xFF
        fun chG(idx: Int) = midBytes[idx + gOff].toInt() and 0xFF
        fun chB(idx: Int) = midBytes[idx + bOff].toInt() and 0xFF

        val w = spec.frameWidth
        val h = spec.frameHeight
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val s = uiScaleH / 1080f
        val scaleSq = max(0.45f, s * s)

        val px1 = (w * 0.620f).toInt().coerceIn(0, w - 1)
        val px2 = (w * 0.750f).toInt().coerceIn(px1 + 1, w)
        val ix1 = (w * 0.596f).toInt().coerceIn(0, w - 1)
        val ix2 = (w * 0.622f).toInt().coerceIn(ix1 + 1, w)
        val py1 = (h * 0.260f).toInt().coerceIn(spec.yMin, spec.yMax)
        val py2 = (h * 0.740f).toInt().coerceIn(py1, spec.yMax)

        val rowCount = (py2 - py1).coerceAtLeast(0)
        if (rowCount == 0) return PickupScanResult(emptyList(), 0)

        val minTextRowWhite = max(8, (12f * s).toInt())
        val minBandSpan = max(10, (12f * s).toInt())
        val mergeGap = (14f * s).toInt().coerceAtLeast(6)
        val maxBandSpan = (55f * s).toInt().coerceAtLeast(36)

        val bands = ArrayList<Pair<Int, Int>>()
        var inBand = false
        var startY = 0
        for (i in 0 until rowCount) {
            val py = py1 + i
            var whiteCnt = 0
            for (px in px1 until px2) {
                val idx = idxAt(px, py)
                if (idx >= 0) {
                    val r = chR(idx); val g = chG(idx); val b = chB(idx)
                    if (r >= 210 && g >= 210 && b >= 210 && abs(r - b) <= 25) {
                        whiteCnt++
                    }
                }
            }
            if (whiteCnt >= minTextRowWhite) {
                if (!inBand) {
                    inBand = true
                    startY = py
                }
            } else if (inBand) {
                inBand = false
                if (py - startY >= minBandSpan) {
                    bands.add(startY to py)
                }
            }
        }
        if (inBand && (py2 - startY) >= minBandSpan) {
            bands.add(startY to py2)
        }

        val merged = ArrayList<Pair<Int, Int>>()
        for ((a, b) in bands) {
            val prev = merged.lastOrNull()
            if (prev != null && a - prev.second <= mergeGap) {
                merged[merged.lastIndex] = prev.first to b
            } else {
                merged.add(a to b)
            }
        }

        val lootPills = ArrayList<DetectedPickupPill>()
        var nonLootCount = 0
        val bgOffLo = (28f * s).toInt().coerceAtLeast(16)
        val bgOffHi = (19f * s).toInt().coerceAtLeast(10)
        val bgWidth = (110f * s).toInt().coerceAtLeast(60)
        val icHalf = (24f * s).toInt().coerceAtLeast(14)
        val minPix = (140f * scaleSq).toInt()
        val tapX = (w * 0.675f).toInt()

        for ((a, b) in merged) {
            if (b - a > maxBandSpan) continue
            val cy = (a + b) / 2
            val by1 = max(spec.yMin, cy - bgOffLo)
            val by2 = max(by1 + 1, min(spec.yMax, cy - bgOffHi))
            val bx2 = min(w, px1 + bgWidth)
            var rSum = 0L; var gSum = 0L; var bSum = 0L; var bgN = 0L
            for (by in by1 until by2) {
                for (bx in px1 until bx2 step 2) {
                    val idx = idxAt(bx, by)
                    if (idx >= 0) {
                        rSum += chR(idx)
                        gSum += chG(idx)
                        bSum += chB(idx)
                        bgN++
                    }
                }
            }
            if (bgN == 0L) continue
            val rMean = rSum.toFloat() / bgN
            val gMean = gSum.toFloat() / bgN
            val bMean = bSum.toFloat() / bgN
            val isSlatePill = rMean in 22f..78f && gMean in 28f..88f && bMean in 32f..95f && bMean >= rMean - 8f
            if (!isSlatePill) continue

            val iy1 = max(spec.yMin, cy - icHalf)
            val iy2 = min(spec.yMax, cy + icHalf)
            var brightTot = 0
            var monoWhite = 0
            var colorPx = 0
            for (iy in iy1 until iy2) {
                for (ix in ix1 until ix2) {
                    val idx = idxAt(ix, iy)
                    if (idx >= 0) {
                        val r = chR(idx); val g = chG(idx); val bCh = chB(idx)
                        val mx = max(r, max(g, bCh))
                        val mn = min(r, min(g, bCh))
                        val sat = mx - mn
                        if (mx >= 180) brightTot++
                        if (mx >= 210 && sat <= 18) monoWhite++
                        if (mx >= 140 && sat >= 35) colorPx++
                    }
                }
            }
            if (brightTot < minPix && colorPx < minPix) continue
            val monoWhiteRatio = monoWhite.toFloat() / max(1, brightTot).toFloat()
            if (colorPx >= minPix && monoWhiteRatio < 0.45f) {
                lootPills.add(DetectedPickupPill(cy = cy, tapX = tapX, isLoot = true))
            } else {
                nonLootCount++
            }
        }
        return PickupScanResult(lootPills = lootPills, nonLootCount = nonLootCount)
    }

    /**
     * Resolves a safe Open-World tap target from detected loot items:
     * - When [collectAll] is enabled, >= 2 loot pills are stacked, AND zero non-loot prompts
     *   (NPC/Craft/Statue) are present in the stack, taps blank space cleanly above the stack
     *   to collect all drops in 1 tap.
     * - Otherwise taps directly on the top loot pill row so mixed NPC stacks never open dialogue.
     */
    fun resolvePickupTapTarget(
        result: PickupScanResult,
        collectAll: Boolean,
        frameWidth: Int,
        frameHeight: Int
    ): GenshinSkipEngine.TapTarget? {
        val first = result.lootPills.firstOrNull() ?: return null
        val w = max(frameWidth, frameHeight).coerceAtLeast(1280)
        val h = min(frameWidth, frameHeight).coerceAtLeast(720)
        val uiScaleH = min(h.toFloat(), w.toFloat() * 9f / 16f)
        val s = uiScaleH / 1080f
        return if (collectAll && result.lootPills.size >= 2 && result.nonLootCount == 0) {
            val collectY = (first.cy - (96f * s).toInt()).coerceIn((h * 0.22f).toInt(), first.cy - 40)
            val collectX = (w * 0.56f).toInt()
            GenshinSkipEngine.TapTarget(collectX, collectY)
        } else {
            GenshinSkipEngine.TapTarget(first.tapX, first.cy)
        }
    }
}
