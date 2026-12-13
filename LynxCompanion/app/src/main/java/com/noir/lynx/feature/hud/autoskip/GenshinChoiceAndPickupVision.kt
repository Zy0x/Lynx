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
        val subtitleStrokeRows: Int = 0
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
        val isBrightMenu = subWhiteRows >= (150f * s).toInt() ||
            (darkBgFrac < 0.30f && !hasGoldSpeakerName)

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
            subtitleStrokeRows = subStrokeRows
        )
    }

    /**
     * Scans BOTH right-hand choice icon columns (notch-shifted `62.0%..64.6% W` and unshifted `66.3%..69.0% W`,
     * `y = 20%..75% H`) so both dialogue choice pills (`[...]`) and NPC service/exit pills (`[<-]`, colored icons,
     * gold text) are detected accurately without confusion.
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
        val cyTop = (h * 0.200f).toInt().coerceIn(spec.yMin, spec.yMax)
        val cyBot = (h * 0.750f).toInt().coerceIn(cyTop, spec.yMax)
        val rowCount = (cyBot - cyTop).coerceAtLeast(0)
        if (rowCount == 0) return ChoiceScanResult(emptyList(), 0)

        val minRowIconPx = max(4, (5f * s).toInt())
        val minSpan = (9f * s).toInt().coerceAtLeast(5)
        val maxSpan = (52f * s).toInt().coerceAtLeast(28)
        val mergeGap = (14f * s).toInt().coerceAtLeast(6)
        val halfWin = (20f * s).toInt().coerceAtLeast(12)
        val edgeHalfWin = (16f * s).toInt().coerceAtLeast(10)
        val minTextCombined = (220f * scaleSq).toInt()
        val minEdges = (55f * s).toInt()
        val minSpeechWhite = (500f * scaleSq).toInt()
        val minSpeechDensityPerRow = 32f * s
        val maxSpeechColor = (100f * scaleSq).toInt()
        val maxSpeechGoldText = (250f * scaleSq).toInt()
        val maxStackGap = (150f * s).toInt()

        fun scanColumn(
            icX1Frac: Float,
            icX2Frac: Float,
            tx1Frac: Float,
            tx2Frac: Float,
            bgX1Frac: Float,
            bgX2Frac: Float,
            tapXFrac: Float
        ): ChoiceScanResult {
            val ix1 = (w * icX1Frac).toInt().coerceIn(0, w - 1)
            val ix2 = (w * icX2Frac).toInt().coerceIn(ix1 + 1, w)
            val tx1 = (w * tx1Frac).toInt().coerceIn(0, w - 1)
            val tx2 = (w * tx2Frac).toInt().coerceIn(tx1 + 1, w)
            val bgX1 = (w * bgX1Frac).toInt().coerceIn(0, w - 1)
            val bgX2 = (w * bgX2Frac).toInt().coerceIn(bgX1 + 1, w)

            val icW = IntArray(rowCount)
            val icC = IntArray(rowCount)
            val cand = BooleanArray(rowCount)

            for (i in 0 until rowCount) {
                val py = cyTop + i
                var wCnt = 0
                var cCnt = 0
                for (px in ix1 until ix2) {
                    val idx = idxAt(px, py)
                    if (idx >= 0) {
                        val r = chR(idx); val g = chG(idx); val b = chB(idx)
                        val mx = max(r, max(g, b))
                        val mn = min(r, min(g, b))
                        if (mx >= 185 && (mx - mn) <= 45) wCnt++
                        else if (mx >= 150 && (mx - mn) > 50) cCnt++
                    }
                }
                icW[i] = wCnt
                icC[i] = cCnt
                if (wCnt < minRowIconPx && cCnt < minRowIconPx) continue

                var darkBg = 0
                var totBg = 0
                for (px in bgX1 until bgX2) {
                    val idx = idxAt(px, py)
                    if (idx >= 0) {
                        val luma = 0.299f * chR(idx) + 0.587f * chG(idx) + 0.114f * chB(idx)
                        totBg++
                        if (luma < 95f) darkBg++
                    }
                }
                if (totBg > 0 && darkBg.toFloat() / totBg.toFloat() >= 0.50f) {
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

            data class CandidatePill(val cy: Int, val isSpeech: Boolean)
            val candidates = ArrayList<CandidatePill>()

            for ((a, b) in merged) {
                val span = b - a
                if (span !in minSpan..maxSpan) continue
                val cy = (a + b) / 2
                val iy1 = max(cyTop, cy - halfWin)
                val iy2 = min(cyBot, cy + halfWin)
                var iwSum = 0
                var icSum = 0
                for (py in iy1 until iy2) {
                    val rowIdx = py - cyTop
                    iwSum += icW[rowIdx]
                    icSum += icC[rowIdx]
                }

                var pDark = 0
                var pTot = 0
                var tw = 0
                var tg = 0
                val wy1 = max(cyTop, cy - halfWin)
                val wy2 = min(cyBot, cy + halfWin)
                for (py in wy1 until wy2) {
                    var px = tx1
                    while (px < tx2) {
                        val idx = idxAt(px, py)
                        if (idx >= 0) {
                            val r = chR(idx); val g = chG(idx); val bCh = chB(idx)
                            pTot++
                            val luma = 0.299f * r + 0.587f * g + 0.114f * bCh
                            if (luma < 95f) pDark++
                            val mx = max(r, max(g, bCh))
                            val mn = min(r, min(g, bCh))
                            if (mx >= 205 && (mx - mn) <= 35) tw += 2
                            else if (r >= 200 && g >= 165 && bCh <= 115 && (r - bCh) >= 85) tg += 2
                        }
                        px += 2
                    }
                }
                if ((tw + tg) < minTextCombined || pTot == 0 || pDark.toFloat() / pTot.toFloat() < 0.45f) {
                    continue
                }

                var edges = 0
                val ey1 = max(cyTop, cy - edgeHalfWin)
                val ey2 = min(cyBot, cy + edgeHalfWin)
                var py = ey1
                while (py < ey2) {
                    var prev = false
                    for (px in tx1 until tx2) {
                        val idx = idxAt(px, py)
                        if (idx >= 0) {
                            val r = chR(idx); val g = chG(idx); val bCh = chB(idx)
                            val mx = max(r, max(g, bCh))
                            val mn = min(r, min(g, bCh))
                            val cur = (mx >= 200 && (mx - mn) <= 40) ||
                                (r >= 200 && g >= 165 && bCh <= 115 && (r - bCh) >= 85)
                            if (cur != prev) edges++
                            prev = cur
                        }
                    }
                    py += 2
                }
                if (edges < minEdges) continue

                val isRealSolidSpeechBubble = iwSum >= (800f * scaleSq).toInt()
                val isCompactSolidSpeechBubble = span <= (22f * s).toInt() &&
                    iwSum >= minSpeechWhite &&
                    (iwSum.toFloat() / span.coerceAtLeast(1).toFloat()) >= minSpeechDensityPerRow
                val isSpeech = (isRealSolidSpeechBubble || isCompactSolidSpeechBubble) &&
                    icSum < maxSpeechColor &&
                    tg < maxSpeechGoldText
                candidates.add(CandidatePill(cy = cy, isSpeech = isSpeech))
            }

            // Prune isolated background noise floating far above the bottommost pill stack
            val stacked = if (candidates.size >= 2) {
                val kept = ArrayList<CandidatePill>(candidates.size)
                kept.add(candidates.last())
                for (i in candidates.lastIndex - 1 downTo 0) {
                    val c = candidates[i]
                    if (kept.last().cy - c.cy <= maxStackGap) {
                        kept.add(c)
                    } else {
                        break
                    }
                }
                kept.reverse()
                kept
            } else {
                candidates
            }

            val tapX = (w * tapXFrac).toInt()
            val speechPills = ArrayList<DetectedChoicePill>()
            var nonSpeechCount = 0
            for (c in stacked) {
                if (c.isSpeech) {
                    speechPills.add(DetectedChoicePill(rankIndex = speechPills.size + 1, cy = c.cy, tapX = tapX))
                } else {
                    nonSpeechCount++
                }
            }
            return ChoiceScanResult(speechPills, nonSpeechCount)
        }

        val notchResult = scanColumn(0.620f, 0.646f, 0.646f, 0.850f, 0.635f, 0.780f, 0.72f)
        val unshiftedResult = scanColumn(0.663f, 0.690f, 0.690f, 0.880f, 0.680f, 0.825f, 0.76f)
        val notchTotal = notchResult.pills.size + notchResult.serviceOrExitPillCount
        val unshiftedTotal = unshiftedResult.pills.size + unshiftedResult.serviceOrExitPillCount
        return if (unshiftedTotal > notchTotal) unshiftedResult else notchResult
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
