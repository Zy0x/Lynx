package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenshinSkipEngineTest {

    @Test
    fun packageRecognitionIdentifiesHoyoAndRpgGames() {
        assertTrue(GenshinSkipEngine.isGameSupported("com.miHoYo.GenshinImpact"))
        assertTrue(GenshinSkipEngine.isGameSupported("com.miHoYo.Yuanshen"))
        assertTrue(GenshinSkipEngine.isGameSupported("com.HoYoverse.hkrpgoversea"))
        assertTrue(GenshinSkipEngine.isGameSupported("com.HoYoverse.Nap"))
        assertTrue(GenshinSkipEngine.isGameSupported("com.kurogame.wutheringwaves.global"))
        assertTrue(GenshinSkipEngine.isGameSupported("com.custom.genshin.clone"))

        assertFalse(GenshinSkipEngine.isGameSupported("com.whatsapp"))
        assertFalse(GenshinSkipEngine.isGameSupported("com.android.chrome"))
        assertFalse(GenshinSkipEngine.isGameSupported(""))

        val custom = setOf("com.YoStarEN.BlueArchive", "com.hypergryph.arknights")
        assertTrue(GenshinSkipEngine.isGameSupported("com.yostaren.bluearchive", custom))
        assertTrue(GenshinSkipEngine.isGameSupported("com.hypergryph.arknights", custom))
        assertFalse(GenshinSkipEngine.isGameSupported("com.whatsapp", custom))
    }

    @Test
    fun coordinateResolutionAdaptsAccuratelyToAspectRatios() {
        // Standard 16:9 (1920 x 1080)
        val res16_9 = GenshinSkipEngine.resolveCoordinates(1920, 1080)
        assertEquals(1305, res16_9.advance.x)
        assertEquals(648, res16_9.advance.y)
        assertEquals(960, res16_9.narration.x)
        assertEquals(950, res16_9.narration.y)
        assertEquals(1382, res16_9.topChoice.x)
        assertEquals(540, res16_9.topChoice.y)
        assertEquals(626, res16_9.midChoice.y)
        assertEquals(712, res16_9.bottomChoice.y)

        // Ultra-wide 20.5:9 Infinix Note 11s (2460 x 1080)
        val resInfinix = GenshinSkipEngine.resolveCoordinates(2460, 1080)
        assertEquals(1672, resInfinix.advance.x)
        assertEquals(648, resInfinix.advance.y)
        assertEquals(1230, resInfinix.narration.x)
        assertEquals(950, resInfinix.narration.y)
        assertEquals(1771, resInfinix.topChoice.x)
        assertEquals(540, resInfinix.topChoice.y)
        assertEquals(626, resInfinix.midChoice.y)
        assertEquals(712, resInfinix.bottomChoice.y)

        // Orientation invariance: passing portrait dimensions (1080, 2460) resolves identical landscape targets
        val resPortraitInput = GenshinSkipEngine.resolveCoordinates(1080, 2460)
        assertEquals(resInfinix.advance.x, resPortraitInput.advance.x)
        assertEquals(resInfinix.advance.y, resPortraitInput.advance.y)
        assertEquals(resInfinix.narration.x, resPortraitInput.narration.x)
        assertEquals(resInfinix.narration.y, resPortraitInput.narration.y)
        assertEquals(resInfinix.topChoice.x, resPortraitInput.topChoice.x)
        assertEquals(resInfinix.bottomChoice.y, resPortraitInput.bottomChoice.y)

        // Safety checks: choice targets are vertically ordered and within screen bounds
        assertTrue(resInfinix.topChoice.y < resInfinix.midChoice.y)
        assertTrue(resInfinix.midChoice.y < resInfinix.bottomChoice.y)
        assertTrue(resInfinix.bottomChoice.y < resInfinix.narration.y)
        assertTrue(resInfinix.advance.x < 2460)
        assertTrue(resInfinix.advance.y < 1080)

        // 4-tier discrete vertical anchors (for 1, 2, 3, or 4+ dialogue choices)
        assertEquals(496, resInfinix.choice1.y) // 1080 * 0.46 = 496.8
        assertEquals(583, resInfinix.choice2.y) // 1080 * 0.54 = 583.2
        assertEquals(669, resInfinix.choice3.y) // 1080 * 0.62 = 669.6
        assertEquals(756, resInfinix.choice4.y) // 1080 * 0.70 = 756.0
        assertTrue(resInfinix.choice1.y < resInfinix.choice2.y)
        assertTrue(resInfinix.choice2.y < resInfinix.choice3.y)
        assertTrue(resInfinix.choice3.y < resInfinix.choice4.y)
    }

    @Test
    fun dialogueColorDetectionAccuratelyIdentifiesGenshinWarmCream() {
        // Genshin dialogue warm cream / beige signature: RGB (236, 229, 216)
        assertTrue(GenshinSkipEngine.isDialogueColor(236, 229, 216))
        assertTrue(GenshinSkipEngine.isDialogueColor(240, 230, 218))
        assertTrue(GenshinSkipEngine.isDialogueColor(220, 212, 200))

        // Non-dialogue UI colors must be rejected
        assertFalse(GenshinSkipEngine.isDialogueColor(255, 255, 255)) // Pure white (r - b = 0)
        assertFalse(GenshinSkipEngine.isDialogueColor(0, 0, 0))       // Black
        assertFalse(GenshinSkipEngine.isDialogueColor(50, 50, 50))    // Dark grey
        assertFalse(GenshinSkipEngine.isDialogueColor(128, 128, 128)) // Mid grey
        assertFalse(GenshinSkipEngine.isDialogueColor(255, 0, 0))     // Pure red
        assertFalse(GenshinSkipEngine.isDialogueColor(0, 255, 0))     // Pure green
        assertFalse(GenshinSkipEngine.isDialogueColor(0, 0, 255))     // Pure blue
    }

    @Test
    fun rawHexParsingDetectsDialogueSignature() {
        // Hex with 4 pixels of dark grey followed by 1 pixel of warm cream (ece5d8ff)
        val sampleHexWithDialogue = "323232ff323232ff323232ffece5d8ff323232ff"
        assertTrue(GenshinSkipEngine.containsDialogueColor(sampleHexWithDialogue))

        // Hex without dialogue signature (all dark grey)
        val sampleHexWithoutDialogue = "323232ff323232ff323232ff323232ff"
        assertFalse(GenshinSkipEngine.containsDialogueColor(sampleHexWithoutDialogue))

        // Blank or corrupt string
        assertFalse(GenshinSkipEngine.containsDialogueColor(""))
        assertFalse(GenshinSkipEngine.containsDialogueColor("   "))
    }

    @Test
    fun autoButtonOffsetCalculatesPredictablePositions() {
        val offset = GenshinSkipEngine.calculateAutoButtonOffset(2460, 1080)
        // x = (2460 * 0.0305f).toInt() = 75, y = (1080 * 0.0555f).toInt() = 59
        // 16 + (59 * 2460 + 75) * 4 = 16 + (145140 + 75) * 4 = 580876L
        assertEquals(580876L, offset)
    }

    @Test
    fun dialogueScanSliceAdaptsToScreenResolutionsAndOrientations() {
        // Infinix 2460 x 1080 (20.5:9 ultrawide)
        // safeWidth = 1920, pillarbox = 270
        // xMin = 270 + 45 = 315, xMax = 270 + 280 = 550, y = 56
        // rowStart = 16 + (56 * 2460 * 4) = 551056L
        // byteStart = 551056 + (315 * 4) = 552316L
        // byteEnd = 551056 + (550 * 4) = 553256L
        // sliceBytes = 553256 - 552316 = 940L
        val sliceInfinix = GenshinSkipEngine.calculateDialogueScanSlice(2460, 1080)
        assertEquals(553256L, sliceInfinix.first)
        assertEquals(940L, sliceInfinix.second)
        assertTrue(sliceInfinix.first > sliceInfinix.second)

        // Orientation invariance: passing portrait dimensions (1080, 2460) resolves identical slice params
        val sliceInfinixPortrait = GenshinSkipEngine.calculateDialogueScanSlice(1080, 2460)
        assertEquals(sliceInfinix.first, sliceInfinixPortrait.first)
        assertEquals(sliceInfinix.second, sliceInfinixPortrait.second)

        // Standard 16:9 1920 x 1080
        // safeWidth = 1920, pillarbox = 0
        // xMin = 45, xMax = 280, y = 56
        // rowStart = 16 + (56 * 1920 * 4) = 430096L
        // byteStart = 430096 + (45 * 4) = 430276L
        // byteEnd = 430096 + (280 * 4) = 431216L
        // sliceBytes = 431216 - 430276 = 940L
        val slice1080p = GenshinSkipEngine.calculateDialogueScanSlice(1920, 1080)
        assertEquals(431216L, slice1080p.first)
        assertEquals(940L, slice1080p.second)
    }

    @Test
    fun minDialogueThresholdScalesDynamicallyWithResolution() {
        // 1080p baseline requires at least 18 pixels (noise shield)
        assertEquals(18, GenshinSkipEngine.calculateMinDialogueThreshold(1080))

        // 720p budget display requires at least 12 pixels
        assertEquals(12, GenshinSkipEngine.calculateMinDialogueThreshold(720))

        // 1440p (2K) display requires at least 24 pixels
        assertEquals(24, GenshinSkipEngine.calculateMinDialogueThreshold(1440))

        // Clamping safeguards against negative or zero dimensions
        assertTrue(GenshinSkipEngine.calculateMinDialogueThreshold(0) >= 10)
    }

    @Test
    fun countDialogueMatchesAccuratelyCountsPixels() {
        val sampleHexWithMultiple = "ece5d8ff323232ffece4d8ff323232ffede5daff"
        assertEquals(3, GenshinSkipEngine.countDialogueMatches(sampleHexWithMultiple))

        val sampleHexZero = "323232ff111111ff000000ff"
        assertEquals(0, GenshinSkipEngine.countDialogueMatches(sampleHexZero))
    }

    @Test
    fun sceneTelemetrySerializesValidJson() {
        val telemetry = GenshinSkipEngine.SceneTelemetry(
            timestamp = 1730042100000L,
            gamePackage = "com.miHoYo.GenshinImpact",
            width = 2460,
            height = 1080,
            safeWidth = 1920L,
            pillarbox = 270L,
            xMin = 315L,
            xMax = 550L,
            yRow = 56L,
            sliceBytes = 940L,
            matchingPixels = 78,
            thresholdRequired = 12,
            dialogueDeclared = true,
            mode = "AUTO"
        )
        val json = telemetry.toJson()
        assertTrue(json.contains("\"game_package\": \"com.miHoYo.GenshinImpact\""))
        assertTrue(json.contains("\"matching_pixels\": 78"))
        assertTrue(json.contains("\"dialogue_declared\": true"))
        assertTrue(json.contains("\"pillarbox_padding\": 270"))
    }

    @Test
    fun sceneSnapshotResultConstructsCorrectly() {
        val telemetry = GenshinSkipEngine.SceneTelemetry(
            timestamp = 1730042100000L,
            gamePackage = "com.miHoYo.GenshinImpact",
            width = 2460,
            height = 1080,
            safeWidth = 1920L,
            pillarbox = 270L,
            xMin = 315L,
            xMax = 550L,
            yRow = 56L,
            sliceBytes = 940L,
            matchingPixels = 78,
            thresholdRequired = 12,
            dialogueDeclared = true,
            mode = "AUTO"
        )
        val result = GenshinSkipEngine.SceneSnapshotResult(
            directory = "/sdcard/Lynx/scenes",
            fullPath = "/sdcard/Lynx/scenes/scene_test_full.png",
            slicePath = "/sdcard/Lynx/scenes/scene_test_slice.png",
            baseName = "scene_test",
            telemetry = telemetry
        )
        assertEquals("/sdcard/Lynx/scenes", result.directory)
        assertEquals("scene_test", result.baseName)
        assertTrue(result.telemetry.dialogueDeclared)
    }
    @Test
    fun promptGoldColorAccuratelyIdentifiesHoyoverseNarrationDiamond() {
        // True Hoyoverse gold / amber diamond colors:
        assertTrue(GenshinSkipEngine.isPromptGoldColor(235, 180, 2))
        assertTrue(GenshinSkipEngine.isPromptGoldColor(255, 195, 6))
        assertTrue(GenshinSkipEngine.isPromptGoldColor(183, 141, 0))

        // Non-gold colors must be rejected
        assertFalse(GenshinSkipEngine.isPromptGoldColor(255, 255, 255)) // White
        assertFalse(GenshinSkipEngine.isPromptGoldColor(0, 0, 0))       // Black
        assertFalse(GenshinSkipEngine.isPromptGoldColor(236, 229, 216)) // Dialogue warm cream (too high blue)
        assertFalse(GenshinSkipEngine.isPromptGoldColor(100, 150, 255)) // Blue
    }

    @Test
    fun promptScanSliceAdaptsToScreenResolutionsAndOrientations() {
        // Spans 80% screen width (xMin = 10% W, xMax = 90% W) to verify margins
        // Infinix 2460 x 1080: xMin = 246, xMax = 2214, sliceBytes = (2214 - 246) * 4 = 7872L
        val sliceInfinix = GenshinSkipEngine.calculatePromptScanSlice(2460, 1080)
        assertEquals(7872L, sliceInfinix.second)

        // Orientation invariance: portrait input resolves identical slice
        val sliceInfinixPortrait = GenshinSkipEngine.calculatePromptScanSlice(1080, 2460)
        assertEquals(sliceInfinix.first, sliceInfinixPortrait.first)
        assertEquals(sliceInfinix.second, sliceInfinixPortrait.second)

        // Standard 16:9 1920 x 1080: xMin = 192, xMax = 1728, sliceBytes = (1728 - 192) * 4 = 6144L
        val slice1080p = GenshinSkipEngine.calculatePromptScanSlice(1920, 1080)
        assertEquals(6144L, slice1080p.second)
    }

    @Test
    fun evaluatePromptSliceWithMarginsDistinguishesCutsceneFromGameplay() {
        val totalBytes = 7872
        val slice = ByteArray(totalBytes) // all zeros = pitch black

        // Scenario A: Pitch black margins + 20 gold pixels in center prompt
        // Center prompt for 2460x1080 is at px in [759 until 1209] inside slice
        val centerByteStart = 760 * 4
        for (i in 0 until 20) {
            val idx = centerByteStart + (i * 4)
            slice[idx] = 235.toByte()     // R
            slice[idx + 1] = 180.toByte() // G
            slice[idx + 2] = 2.toByte()   // B
            slice[idx + 3] = 255.toByte() // A
        }
        val cutsceneMetrics = GenshinSkipEngine.evaluatePromptSliceWithMargins(slice, 2460, 1080)
        assertTrue(cutsceneMetrics.isConfirmedNarration)
        assertEquals(20, cutsceneMetrics.goldMatches)
        assertTrue(cutsceneMetrics.marginBlackRatio >= 0.80f)

        // Scenario B: Dark cave gameplay - margins have colored terrain/rocks (R=120, G=100, B=90)
        val caveSlice = ByteArray(totalBytes)
        // Fill margins with non-black terrain
        for (i in 0 until 500) {
            val idx = i * 4 // in left margin
            caveSlice[idx] = 120.toByte()
            caveSlice[idx + 1] = 100.toByte()
            caveSlice[idx + 2] = 90.toByte()
        }
        // Even if a torch has 20 gold pixels in center:
        for (i in 0 until 20) {
            val idx = centerByteStart + (i * 4)
            caveSlice[idx] = 235.toByte()
            caveSlice[idx + 1] = 180.toByte()
            caveSlice[idx + 2] = 2.toByte()
        }
        val caveMetrics = GenshinSkipEngine.evaluatePromptSliceWithMargins(caveSlice, 2460, 1080)
        assertFalse(caveMetrics.isConfirmedNarration) // MUST BE REJECTED!
    }

    @Test
    fun sceneClassificationDataTypesConstructAccurately() {
        val classification = GenshinSkipEngine.SceneClassification(
            sceneType = GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL,
            confidence = 0.99f,
            dialogueMatches = 0,
            goldMatches = 182,
            blackRatio = 0.98f,
            whiteRatio = 0.01f
        )
        assertEquals(GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL, classification.sceneType)
        assertEquals(0.99f, classification.confidence, 0.001f)
        assertEquals(182, classification.goldMatches)
    }

    @Test
    fun sceneTelemetryIncludesMultiSceneClassification() {
        val telemetry = GenshinSkipEngine.SceneTelemetry(
            timestamp = 1730042100000L,
            gamePackage = "com.miHoYo.GenshinImpact",
            width = 2460,
            height = 1080,
            safeWidth = 1920L,
            pillarbox = 270L,
            xMin = 315L,
            xMax = 550L,
            yRow = 56L,
            sliceBytes = 940L,
            matchingPixels = 0,
            thresholdRequired = 12,
            dialogueDeclared = false,
            mode = "AUTO",
            sceneType = "BLACK_INTERSTITIAL",
            goldMatches = 182,
            blackRatio = 0.985f,
            whiteRatio = 0.005f
        )
        val json = telemetry.toJson()
        assertTrue(json.contains("\"scene_type\": \"BLACK_INTERSTITIAL\""))
        assertTrue(json.contains("\"gold_matches\": 182"))
        assertTrue(json.contains("\"black_ratio\": 0.985"))
    }

    @Test
    fun screencapHeaderParsingValidatesDimensionsAndBgraFormat() {
        fun makeHeader(w: Int, h: Int, fmt: Int): ByteArray {
            val out = ByteArray(16)
            for (i in 0..3) {
                out[i] = ((w ushr (i * 8)) and 0xFF).toByte()
                out[4 + i] = ((h ushr (i * 8)) and 0xFF).toByte()
                out[8 + i] = ((fmt ushr (i * 8)) and 0xFF).toByte()
            }
            return out
        }

        val h2460 = GenshinSkipEngine.parseScreencapHeader(makeHeader(2460, 1080, 1))
        assertTrue(h2460 != null && h2460.width == 2460 && h2460.height == 1080 && !h2460.isBgra && h2460.isLandscape)

        val hBgra = GenshinSkipEngine.parseScreencapHeader(makeHeader(1920, 1080, 5))
        assertTrue(hBgra != null && hBgra.isBgra && hBgra.isLandscape)

        val hPortrait = GenshinSkipEngine.parseScreencapHeader(makeHeader(1080, 2460, 1))
        assertTrue(hPortrait != null && !hPortrait.isLandscape)

        assertFalse(GenshinSkipEngine.parseScreencapHeader(ByteArray(4)) != null)
        assertFalse(GenshinSkipEngine.parseScreencapHeader(makeHeader(0, 0, 1)) != null)
    }

    @Test
    fun evaluateDialogueHeaderBandDetectsCircularDiscPairsAndRejectsOpenWorldOrMenus() {
        val w = 2460
        val h = 1080
        val spec = GenshinSkipEngine.calculateDialogueHeaderBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1

        fun fillBackground(buf: ByteArray, r: Int, g: Int, b: Int) {
            var idx = 0
            while (idx <= buf.size - 4) {
                buf[idx] = r.toByte()
                buf[idx + 1] = g.toByte()
                buf[idx + 2] = b.toByte()
                buf[idx + 3] = 255.toByte()
                idx += 4
            }
        }

        fun paintDisc(buf: ByteArray, cx: Int, cy: Int, diameter: Int = 46) {
            val r = diameter / 2.0
            for (y in (cy - 26)..(cy + 26)) {
                if (y !in spec.yMin..spec.yMax) continue
                for (x in (cx - 26)..(cx + 26)) {
                    if (x !in 0 until w) continue
                    val dx = x - cx
                    val dy = y - cy
                    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble())
                    if (dist <= r) {
                        val isGlyph = kotlin.math.abs(dx) <= 9 && (kotlin.math.abs(dy + 5) <= 2 || kotlin.math.abs(dy - 5) <= 2 || kotlin.math.abs(dy) <= 1)
                        val idx = (y - spec.yMin) * spec.headerStrideBytes + x * 4
                        if (isGlyph) {
                            buf[idx] = 59.toByte()
                            buf[idx + 1] = 67.toByte()
                            buf[idx + 2] = 84.toByte()
                        } else {
                            buf[idx] = 236.toByte()
                            buf[idx + 1] = 229.toByte()
                            buf[idx + 2] = 216.toByte()
                        }
                        buf[idx + 3] = 255.toByte()
                    }
                }
            }
        }

        // 1. True dialogue over sunlit green foliage (controls at x=339, 432, 525)
        val dialogBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBackground(dialogBand, 145, 138, 52)
        paintDisc(dialogBand, 339, 59)
        paintDisc(dialogBand, 432, 59)
        paintDisc(dialogBand, 525, 59)
        val dialogMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(dialogBand, spec)
        assertTrue(dialogMetrics.isConfirmedDialogue)
        assertTrue(dialogMetrics.alignedPairCount >= 2)

        // 2. Language / shorter "Auto" shift (controls shifted left to x=250, 343, 436)
        val shiftedBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBackground(shiftedBand, 28, 42, 65)
        paintDisc(shiftedBand, 250, 58)
        paintDisc(shiftedBand, 343, 58)
        val shiftedMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(shiftedBand, spec)
        assertTrue(shiftedMetrics.isConfirmedDialogue)
        assertEquals(1, shiftedMetrics.alignedPairCount)

        // 3. Open-world canyon / sunset warm sky + hollow Tutorial outline (previously false-triggered!)
        val openWorldBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBackground(openWorldBand, 140, 95, 70)
        for (y in (spec.yMin + 10)..(spec.yMax - 8)) {
            val rowOff = (y - spec.yMin) * spec.headerStrideBytes
            // Warm cream horizon pixels + hollow vertical outline borders at x=426..431 & x=474..479
            for (x in 426..431) {
                val idx = rowOff + x * 4
                openWorldBand[idx] = 236.toByte(); openWorldBand[idx + 1] = 229.toByte(); openWorldBand[idx + 2] = 216.toByte()
            }
            for (x in 474..479) {
                val idx = rowOff + x * 4
                openWorldBand[idx] = 236.toByte(); openWorldBand[idx + 1] = 229.toByte(); openWorldBand[idx + 2] = 216.toByte()
            }
        }
        val openWorldMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(openWorldBand, spec)
        assertFalse(openWorldMetrics.isConfirmedDialogue)

        // 4. Artifact / Menu tabs too closely spaced without circular spacing (~61px instead of ~93px)
        val artifactBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBackground(artifactBand, 29, 111, 102)
        paintDisc(artifactBand, 358, 56, diameter = 36)
        paintDisc(artifactBand, 419, 56, diameter = 36)
        val artifactMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(artifactBand, spec)
        assertFalse(artifactMetrics.isConfirmedDialogue)
    }

    @Test
    fun tapTargetAvoidanceSteersAroundMovedOverlays() {
        val raw = GenshinSkipEngine.TapTarget(1672, 648)
        val overlayOverAdvance = listOf(GenshinSkipEngine.OverlayRect(1600, 580, 1750, 720))
        val safe = GenshinSkipEngine.resolveTapAvoidingOverlays(raw, overlayOverAdvance, 2460, 1080, paddingPx = 28)

        // Must move cleanly outside the padded overlay bounding box and remain within screen bounds
        assertFalse(overlayOverAdvance[0].containsPadded(safe.x, safe.y, 28))
        assertTrue(safe.x in 24..(2460 - 24))
        assertTrue(safe.y in 24..(1080 - 24))

        // Unobstructed targets stay exact
        val clear = GenshinSkipEngine.resolveTapAvoidingOverlays(raw, emptyList(), 2460, 1080)
        assertEquals(raw, clear)

        // Choice-free safeAdvance stays left of the right-hand dialogue choice column
        val coords = GenshinSkipEngine.resolveCoordinates(2460, 1080)
        assertTrue(coords.safeAdvance.x < coords.choice1.x - 400)
    }

    @Test
    fun evaluateDialogueHeaderBandRecognizesPartiallyDimmedAndSingleAnchoredDialogues() {
        val w = 2460
        val h = 1080
        val spec = GenshinSkipEngine.calculateDialogueHeaderBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1

        fun fillBg(buf: ByteArray, r: Int, g: Int, b: Int) {
            var idx = 0
            while (idx <= buf.size - 4) {
                buf[idx] = r.toByte(); buf[idx + 1] = g.toByte(); buf[idx + 2] = b.toByte(); buf[idx + 3] = 255.toByte()
                idx += 4
            }
        }

        fun paintDisc(buf: ByteArray, cx: Int, cy: Int, fgR: Int = 236, fgG: Int = 229, fgB: Int = 216, glyR: Int = 59, glyG: Int = 67, glyB: Int = 84) {
            val r = 23.0
            for (y in (cy - 25)..(cy + 25)) {
                if (y !in spec.yMin..spec.yMax) continue
                for (x in (cx - 25)..(cx + 25)) {
                    if (x !in 0 until w) continue
                    val dx = x - cx
                    val dy = y - cy
                    if (kotlin.math.hypot(dx.toDouble(), dy.toDouble()) <= r) {
                        val isGlyph = kotlin.math.abs(dx) <= 9 && (kotlin.math.abs(dy + 5) <= 2 || kotlin.math.abs(dy - 5) <= 2 || kotlin.math.abs(dy) <= 1)
                        val idx = (y - spec.yMin) * spec.headerStrideBytes + x * 4
                        if (isGlyph) {
                            buf[idx] = glyR.toByte(); buf[idx + 1] = glyG.toByte(); buf[idx + 2] = glyB.toByte()
                        } else {
                            buf[idx] = fgR.toByte(); buf[idx + 1] = fgG.toByte(); buf[idx + 2] = fgB.toByte()
                        }
                    }
                }
            }
        }

        fun paintAutoTextStrokes(buf: ByteArray, startX: Int, cy: Int) {
            // Paint crisp letter-like vertical strokes ("Otomatis" / "Auto") in cream off-white
            for (xOff in 0 until 130 step 7) {
                for (wOff in 0..2) {
                    for (y in (cy - 9)..(cy + 9)) {
                        if (y !in spec.yMin..spec.yMax) continue
                        val x = startX + xOff + wOff
                        val idx = (y - spec.yMin) * spec.headerStrideBytes + x * 4
                        buf[idx] = 239.toByte(); buf[idx + 1] = 239.toByte(); buf[idx + 2] = 240.toByte()
                    }
                }
            }
        }

        // 1. Cutscene dialogue where [▶] (x=91) & [👁] (x=429) are bright while [☰] (x=339) & [🔊] (x=519) are dimmed
        val splitBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBg(splitBand, 18, 22, 50)
        paintDisc(splitBand, 91, 57)
        paintAutoTextStrokes(splitBand, 130, 57)
        paintDisc(splitBand, 339, 60, fgR = 73, fgG = 72, fgB = 92, glyR = 28, glyG = 30, glyB = 58)
        paintDisc(splitBand, 429, 60)
        paintDisc(splitBand, 519, 60, fgR = 73, fgG = 72, fgB = 92, glyR = 28, glyG = 30, glyB = 58)
        val splitMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(splitBand, spec)
        assertTrue(splitMetrics.isConfirmedDialogue)
        assertTrue(splitMetrics.splitPairCount >= 1)

        // 2. Extreme dimming where only [▶] + "Auto" text are bright and [☰], [👁], [🔊] are dimmed
        val singleAnchoredBand = ByteArray(bandH * spec.headerStrideBytes)
        fillBg(singleAnchoredBand, 18, 22, 50)
        paintDisc(singleAnchoredBand, 91, 57)
        paintAutoTextStrokes(singleAnchoredBand, 130, 57)
        paintDisc(singleAnchoredBand, 339, 60, fgR = 75, fgG = 74, fgB = 96, glyR = 28, glyG = 30, glyB = 58)
        paintDisc(singleAnchoredBand, 429, 60, fgR = 75, fgG = 74, fgB = 96, glyR = 28, glyG = 30, glyB = 58)
        val singleMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(singleAnchoredBand, spec)
        assertTrue(singleMetrics.isConfirmedDialogue)
        assertTrue(singleMetrics.singleAnchoredConfirmed)

        // 3. Artifact menu tab #1 (single cream disc at x=92 without Auto text or dimmed dialogue discs) must be rejected
        val artifactTab1Band = ByteArray(bandH * spec.headerStrideBytes)
        fillBg(artifactTab1Band, 29, 111, 102)
        paintDisc(artifactTab1Band, 92, 51)
        val artifactTab1Metrics = GenshinSkipEngine.evaluateDialogueHeaderBand(artifactTab1Band, spec)
        assertFalse(artifactTab1Metrics.isConfirmedDialogue)
    }

    @Test
    fun evaluateBottomSceneBandDistinguishesSpecialCgAndBlackNarrationFromOpenWorld() {
        val w = 2460
        val h = 1080
        val spec = GenshinSkipEngine.calculateBottomSceneBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1

        fun fillBg(buf: ByteArray, r: Int, g: Int, b: Int) {
            var idx = 0
            while (idx <= buf.size - 4) {
                buf[idx] = r.toByte(); buf[idx + 1] = g.toByte(); buf[idx + 2] = b.toByte(); buf[idx + 3] = 255.toByte()
                idx += 4
            }
        }

        fun paintPromptAndDiamond(buf: ByteArray) {
            // Paint crisp letter-like strokes across y=932..952 centered at x=1230
            for (y in 932..952) {
                for (x in 1020..1440 step 5) {
                    for (dx in 0..1) {
                        val idx = (y - spec.yMin) * spec.strideBytes + (x + dx) * 4
                        buf[idx] = 240.toByte(); buf[idx + 1] = 185.toByte(); buf[idx + 2] = 4.toByte()
                    }
                }
            }
            // Paint centered bottom diamond at y=1004..1014, x=1225..1235
            for (y in 1004..1014) {
                val half = 5 - kotlin.math.abs(y - 1009)
                for (x in (1230 - half)..(1230 + half)) {
                    val idx = (y - spec.yMin) * spec.strideBytes + x * 4
                    buf[idx] = 245.toByte(); buf[idx + 1] = 192.toByte(); buf[idx + 2] = 8.toByte()
                }
            }
        }

        // 1. Special CG / Illustrated cutscene (colored blue-purple background, NOT black margins!)
        val cgBand = ByteArray(bandH * spec.strideBytes)
        fillBg(cgBand, 36, 48, 92)
        paintPromptAndDiamond(cgBand)
        val cgMetrics = GenshinSkipEngine.evaluateBottomSceneBand(cgBand, spec)
        assertFalse(cgMetrics.hasOpenWorldHpBar)
        assertTrue(cgMetrics.isConfirmedSpecialNarration)
        assertFalse(cgMetrics.isConfirmedBlackInterstitial)

        // 2. Black-screen narration interstitial
        val blkBand = ByteArray(bandH * spec.strideBytes)
        fillBg(blkBand, 2, 2, 2)
        paintPromptAndDiamond(blkBand)
        val blkMetrics = GenshinSkipEngine.evaluateBottomSceneBand(blkBand, spec)
        assertFalse(blkMetrics.hasOpenWorldHpBar)
        assertTrue(blkMetrics.isConfirmedBlackInterstitial)

        // 3. Open-world scene with green HP bar at y=986..998 MUST suppress narration even with stray gold pixels
        val owBand = ByteArray(bandH * spec.strideBytes)
        fillBg(owBand, 60, 75, 90)
        paintPromptAndDiamond(owBand)
        for (y in 986..996) {
            for (x in 1100..1240) {
                val idx = (y - spec.yMin) * spec.strideBytes + x * 4
                owBand[idx] = 128.toByte(); owBand[idx + 1] = 190.toByte(); owBand[idx + 2] = 48.toByte()
            }
        }
        val owMetrics = GenshinSkipEngine.evaluateBottomSceneBand(owBand, spec)
        assertTrue(owMetrics.hasOpenWorldHpBar)
        assertFalse(owMetrics.isConfirmedSpecialNarration)
        assertFalse(owMetrics.isConfirmedBlackInterstitial)

        // 4. Start screen yellow email footer at y=1000..1015 without prompt text MUST be rejected
        val startBand = ByteArray(bandH * spec.strideBytes)
        fillBg(startBand, 24, 65, 130)
        for (y in 1002..1014) {
            for (x in 1050..1410) {
                val idx = (y - spec.yMin) * spec.strideBytes + x * 4
                startBand[idx] = 240.toByte(); startBand[idx + 1] = 185.toByte(); startBand[idx + 2] = 5.toByte()
            }
        }
        val startMetrics = GenshinSkipEngine.evaluateBottomSceneBand(startBand, spec)
        assertFalse(startMetrics.isConfirmedSpecialNarration)
        assertFalse(startMetrics.isConfirmedBlackInterstitial)
    }

    @Test
    fun classifySceneV5HandlesDimmedDialogueNpcMenuAndFullscreenRejection() {
        val dummyHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 3,
            alignedPairCount = 1,
            peakDiscCreamMatches = 820,
            blackRatio = 0.05f,
            whiteRatio = 0.02f,
            splitPairCount = 1,
            singleAnchoredConfirmed = true
        )
        val dummyBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 100,
            promptTextRows = 4,
            promptTextEdges = 12,
            hasCenteredDiamond = false,
            diamondGoldPixels = 35,
            diamondRows = 0,
            marginBlackRatio = 0.1f
        )

        // 1. Asymmetric NPC service menu MUST classify as NPC_SERVICE_MENU (not skippable)
        val npcOpacity = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 40,
            rightCreamPixels = 1800,
            dimmedDiscCount = 1,
            isAsymmetricNpcServiceMenu = true
        )
        val anchorOk = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 950,
            speakerGoldRows = 30,
            subtitleWhiteRows = 12,
            darkBgFraction = 0.72f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = true
        )
        val npcClass = GenshinSkipEngine.classifySceneV5(2460, 1080, dummyHeader, npcOpacity, dummyBottom, anchorOk)
        org.junit.Assert.assertEquals(GenshinSkipEngine.SceneType.NPC_SERVICE_MENU, npcClass.sceneType)
        assertFalse(npcClass.sceneType.isSkippableDialogue)

        // 2. Dimmed cutscene dialogue with >= 4 dimmed discs + bottom anchor -> STANDARD_DIALOGUE
        val dimmedOpacity = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 120,
            rightCreamPixels = 180,
            dimmedDiscCount = 4,
            isAsymmetricNpcServiceMenu = false
        )
        val dimmedHeader = dummyHeader.copy(
            discCount = 0,
            alignedPairCount = 0,
            splitPairCount = 0,
            singleAnchoredConfirmed = false
        )
        val dimmedClass = GenshinSkipEngine.classifySceneV5(2460, 1080, dimmedHeader, dimmedOpacity, dummyBottom, anchorOk)
        org.junit.Assert.assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, dimmedClass.sceneType)
        assertTrue(dimmedClass.sceneType.isSkippableDialogue)

        // 3. Bright fullscreen menu MUST be suppressed even if bright header buttons exist
        val brightHeaderOpacity = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 1400,
            rightCreamPixels = 2200,
            dimmedDiscCount = 0,
            isAsymmetricNpcServiceMenu = false
        )
        val menuAnchor = anchorOk.copy(isBrightFullscreenMenu = true, isDimmedDialogueConfirmed = false)
        val menuClass = GenshinSkipEngine.classifySceneV5(2460, 1080, dummyHeader, brightHeaderOpacity, dummyBottom, menuAnchor)
        org.junit.Assert.assertEquals(GenshinSkipEngine.SceneType.OPEN_WORLD, menuClass.sceneType)
        assertFalse(menuClass.sceneType.isSkippableDialogue)

        // 4. Open-world green HP bar MUST override all header/dialogue signals
        val owClass = GenshinSkipEngine.classifySceneV5(
            2460, 1080, dummyHeader, brightHeaderOpacity,
            dummyBottom.copy(hasOpenWorldHpBar = true), anchorOk
        )
        org.junit.Assert.assertEquals(GenshinSkipEngine.SceneType.OPEN_WORLD, owClass.sceneType)
    }

    @Test
    fun evaluateDialogueChoicesSupportsMultiOptionRankedSelection() {
        val w = 2460
        val h = 1080
        val vision = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
        val spec = vision.calculateMidSceneBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1
        val midBytes = ByteArray(bandH * spec.strideBytes)
        // Dark slate dialogue overlay background (luma < 90)
        var i = 0
        while (i <= midBytes.size - 4) {
            midBytes[i] = 28.toByte(); midBytes[i + 1] = 32.toByte(); midBytes[i + 2] = 44.toByte(); midBytes[i + 3] = 255.toByte()
            i += 4
        }

        fun paintChoicePill(centerY: Int) {
            val ix1 = (w * 0.623f).toInt()
            val ix2 = (w * 0.638f).toInt()
            val tx1 = (w * 0.646f).toInt()
            val tx2 = (w * 0.780f).toInt()
            for (y in (centerY - 7)..(centerY + 7)) {
                val rowOff = (y - spec.yMin) * spec.strideBytes
                for (x in ix1 until ix2) {
                    val idx = rowOff + x * 4
                    midBytes[idx] = 235.toByte(); midBytes[idx + 1] = 232.toByte(); midBytes[idx + 2] = 225.toByte()
                }
                for (x in tx1 until tx2 step 3) {
                    val idx = rowOff + x * 4
                    midBytes[idx] = 240.toByte(); midBytes[idx + 1] = 240.toByte(); midBytes[idx + 2] = 240.toByte()
                }
            }
        }

        paintChoicePill(430)
        paintChoicePill(540)
        paintChoicePill(650)

        val scan = vision.evaluateDialogueChoices(midBytes, spec, isBgra = false)
        org.junit.Assert.assertEquals(3, scan.pills.size)
        org.junit.Assert.assertEquals(1, scan.pills[0].rankIndex)
        org.junit.Assert.assertEquals(2, scan.pills[1].rankIndex)
        org.junit.Assert.assertEquals(3, scan.pills[2].rankIndex)

        val tap1 = vision.selectChoiceByRank(scan.pills, choiceRank = 1)
        val tap2 = vision.selectChoiceByRank(scan.pills, choiceRank = 2)
        val tapClamped = vision.selectChoiceByRank(scan.pills, choiceRank = 5)
        val tapBottom = vision.selectChoiceByRank(scan.pills, choiceRank = 0)
        org.junit.Assert.assertNotNull(tap1)
        org.junit.Assert.assertNotNull(tap2)
        org.junit.Assert.assertNotNull(tapClamped)
        org.junit.Assert.assertNotNull(tapBottom)
        assertTrue(kotlin.math.abs(tap1!!.y - 430) <= 2)
        assertTrue(kotlin.math.abs(tap2!!.y - 540) <= 2)
        assertTrue(kotlin.math.abs(tapClamped!!.y - 650) <= 2)
        assertTrue(kotlin.math.abs(tapBottom!!.y - 650) <= 2)
    }

    @Test
    fun evaluateOpenWorldPickupsCollectsColorfulLootAndRejectsMonochromeNpcIcons() {
        val w = 2460
        val h = 1080
        val vision = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
        val spec = vision.calculateMidSceneBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1

        fun makeOpenWorldBuffer(): ByteArray {
            val buf = ByteArray(bandH * spec.strideBytes)
            var idx = 0
            while (idx <= buf.size - 4) {
                buf[idx] = 85.toByte(); buf[idx + 1] = 105.toByte(); buf[idx + 2] = 95.toByte(); buf[idx + 3] = 255.toByte()
                idx += 4
            }
            return buf
        }

        fun paintPill(buf: ByteArray, centerY: Int, isLootSprite: Boolean) {
            val ix1 = (w * 0.598f).toInt()
            val ix2 = (w * 0.619f).toInt()
            val px1 = (w * 0.620f).toInt()
            val px2 = (w * 0.740f).toInt()
            // Slate-blue pill background above centerY (offset -28..-19)
            for (y in (centerY - 30)..(centerY + 26)) {
                val rowOff = (y - spec.yMin) * spec.strideBytes
                for (x in px1 until px2) {
                    val idx = rowOff + x * 4
                    buf[idx] = 44.toByte(); buf[idx + 1] = 56.toByte(); buf[idx + 2] = 68.toByte()
                }
            }
            // Crisp white item label rows inside pill centerY-10..centerY+10
            for (y in (centerY - 10)..(centerY + 10)) {
                val rowOff = (y - spec.yMin) * spec.strideBytes
                for (x in px1 until px2 step 2) {
                    val idx = rowOff + x * 4
                    buf[idx] = 232.toByte(); buf[idx + 1] = 232.toByte(); buf[idx + 2] = 232.toByte()
                }
            }
            // Left icon sprite box
            for (y in (centerY - 16)..(centerY + 16)) {
                val rowOff = (y - spec.yMin) * spec.strideBytes
                for (x in ix1 until ix2) {
                    val idx = rowOff + x * 4
                    if (isLootSprite) {
                        buf[idx] = 245.toByte(); buf[idx + 1] = 155.toByte(); buf[idx + 2] = 40.toByte()
                    } else {
                        buf[idx] = 238.toByte(); buf[idx + 1] = 238.toByte(); buf[idx + 2] = 238.toByte()
                    }
                }
            }
        }

        // 1. Pure stacked loot drops (2 colorful sprites): Collect-All taps blank space above top pill
        val pureLootBuf = makeOpenWorldBuffer()
        paintPill(pureLootBuf, 470, isLootSprite = true)
        paintPill(pureLootBuf, 570, isLootSprite = true)
        val pureScan = vision.evaluateOpenWorldPickups(pureLootBuf, spec, isBgra = false)
        org.junit.Assert.assertEquals(2, pureScan.lootPills.size)
        org.junit.Assert.assertEquals(0, pureScan.nonLootCount)

        val collectAllTap = vision.resolvePickupTapTarget(pureScan, collectAll = true, w, h)
        val singleTap = vision.resolvePickupTapTarget(pureScan, collectAll = false, w, h)
        org.junit.Assert.assertNotNull(collectAllTap)
        org.junit.Assert.assertNotNull(singleTap)
        assertTrue(collectAllTap!!.y < 470 - 40)
        assertTrue(kotlin.math.abs(singleTap!!.y - 470) <= 4)

        // 2. Monochrome NPC/Craft prompt MUST be rejected (nonLootCount == 1, lootPills empty)
        val npcBuf = makeOpenWorldBuffer()
        paintPill(npcBuf, 540, isLootSprite = false)
        val npcScan = vision.evaluateOpenWorldPickups(npcBuf, spec, isBgra = false)
        org.junit.Assert.assertEquals(0, npcScan.lootPills.size)
        org.junit.Assert.assertEquals(1, npcScan.nonLootCount)
        org.junit.Assert.assertNull(vision.resolvePickupTapTarget(npcScan, collectAll = true, w, h))

        // 3. Mixed stack (loot + NPC prompt): collectAll falls back to safe direct loot row tap
        val mixedBuf = makeOpenWorldBuffer()
        paintPill(mixedBuf, 470, isLootSprite = true)
        paintPill(mixedBuf, 570, isLootSprite = true)
        paintPill(mixedBuf, 670, isLootSprite = false)
        val mixedScan = vision.evaluateOpenWorldPickups(mixedBuf, spec, isBgra = false)
        org.junit.Assert.assertEquals(2, mixedScan.lootPills.size)
        org.junit.Assert.assertEquals(1, mixedScan.nonLootCount)
        val safeMixedTap = vision.resolvePickupTapTarget(mixedScan, collectAll = true, w, h)
        org.junit.Assert.assertNotNull(safeMixedTap)
        assertTrue(kotlin.math.abs(safeMixedTap!!.y - 470) <= 4)
    }

    @Test
    fun sceneCaptureCategoryAndTelemetrySerializeUserLabel() {
        org.junit.Assert.assertEquals("dialog", GenshinSkipEngine.SceneCaptureCategory.DIALOG.folderName)
        org.junit.Assert.assertEquals("non_dialog", GenshinSkipEngine.SceneCaptureCategory.NON_DIALOG.folderName)
        org.junit.Assert.assertEquals("pickup", GenshinSkipEngine.SceneCaptureCategory.PICKUP.folderName)

        val telemetry = GenshinSkipEngine.SceneTelemetry(
            timestamp = 1796000000L,
            gamePackage = "com.miHoYo.GenshinImpact",
            width = 2460,
            height = 1080,
            safeWidth = 1920L,
            pillarbox = 270L,
            xMin = 300L,
            xMax = 750L,
            yRow = 50L,
            sliceBytes = 1000L,
            matchingPixels = 100,
            thresholdRequired = 80,
            dialogueDeclared = false,
            mode = "PAUSED",
            sceneType = GenshinSkipEngine.SceneType.NPC_SERVICE_MENU.name,
            userLabel = GenshinSkipEngine.SceneCaptureCategory.NON_DIALOG.name
        )
        val json = telemetry.toJson()
        assertTrue(json.contains("\"scene_type\": \"NPC_SERVICE_MENU\""))
        assertTrue(json.contains("\"user_label\": \"NON_DIALOG\""))
    }

    @Test
    fun overlappingMidAndExpandedBottomBandsReassembleWithoutEofAndDetectPickups() {
        val w = 2460
        val h = 1080
        val stride = w * 4
        val hdrSpec = GenshinSkipEngine.calculateHeaderOpacityBand(w, h)
        val midSpec = GenshinSkipEngine.calculateMidSceneBand(w, h)
        val bottomSpec = GenshinSkipEngine.calculateExpandedBottomSceneBand(w, h)

        // Confirm midSpec (20%..74% H) and bottomSpec (68%..97.2% H) overlap on 2460x1080
        assertTrue(bottomSpec.bandStartByte < midSpec.bandEndByte)

        // Synthesize full raw screencap stream (16B header + 1080 RGBA scanlines)
        val fullStream = ByteArray(16 + h * stride)
        fun setPixel(x: Int, y: Int, r: Int, g: Int, b: Int) {
            val idx = 16 + y * stride + x * 4
            fullStream[idx] = r.toByte()
            fullStream[idx + 1] = g.toByte()
            fullStream[idx + 2] = b.toByte()
            fullStream[idx + 3] = 255.toByte()
        }
        // Paint open-world HP bar in expanded bottom band (y = 92% H, x = 44%..55% W)
        for (y in ((h * 912) / 1000)..((h * 926) / 1000)) {
            for (x in ((w * 44) / 100)..((w * 55) / 100)) {
                setPixel(x, y, 150, 215, 34)
            }
        }
        // Paint two stacked colorful loot pickup pills in mid band (cy = 493 and cy = 583)
        val px1 = (w * 0.620f).toInt()
        val px2 = (w * 0.720f).toInt()
        val ix1 = (w * 0.600f).toInt()
        val ix2 = (w * 0.618f).toInt()
        for (cy in listOf(493, 583)) {
            for (y in (cy - 32)..(cy + 32)) {
                for (x in (w * 0.59f).toInt()..(w * 0.75f).toInt()) setPixel(x, y, 47, 66, 94)
            }
            for (y in (cy - 12)..(cy + 12)) {
                for (x in px1..px2) setPixel(x, y, 240, 240, 240)
            }
            for (y in (cy - 15)..(cy + 15)) {
                for (x in ix1..ix2) setPixel(x, y, 90, 200, 245)
            }
        }

        // Simulate streaming sequential reads from ByteArrayInputStream (no rewind allowed!)
        val bis = java.io.ByteArrayInputStream(fullStream)
        val hdrSkip = bis.skip(hdrSpec.bandEndByte)
        assertEquals(hdrSpec.bandEndByte, hdrSkip)

        val toMid = (midSpec.bandStartByte - hdrSpec.bandEndByte).coerceAtLeast(0L)
        assertEquals(toMid, bis.skip(toMid))

        val midBuf = ByteArray(midSpec.bandBytes)
        assertEquals(midBuf.size, bis.read(midBuf))

        val bottomBuf = ByteArray(bottomSpec.bandBytes)
        val ok = GenshinSkipEngine.assembleBottomBandFromStream(
            currentStreamBytePos = midSpec.bandEndByte,
            midBuf = midBuf,
            midSpec = midSpec,
            bottomSpec = bottomSpec,
            bottomBuf = bottomBuf,
            skipBytes = { bytes -> bis.skip(bytes) == bytes },
            readInto = { target, off, len -> bis.read(target, off, len) }
        )
        assertTrue("Reassembling bottom band after mid band must not hit EOF", ok)

        // Verify byte-exact match against direct slice of fullStream
        val expectedBottom = fullStream.copyOfRange(bottomSpec.bandStartByte.toInt(), bottomSpec.bandEndByte.toInt())
        org.junit.Assert.assertArrayEquals(expectedBottom, bottomBuf)

        val bottomMetrics = GenshinSkipEngine.evaluateBottomSceneBand(bottomBuf, bottomSpec, isBgra = false)
        assertTrue("Open world HP bar must be detected after overlap reconstruction", bottomMetrics.hasOpenWorldHpBar)

        val pickups = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
            .evaluateOpenWorldPickups(midBuf, midSpec, isBgra = false)
        assertEquals(2, pickups.lootPills.size)
        val tapTarget = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
            .resolvePickupTapTarget(pickups, collectAll = true, w, h)
        org.junit.Assert.assertNotNull(tapTarget)
    }

    @Test
    fun skipRunnerLifecycleCanUseAtomicGenerationGuardWithoutSnappingBackToPaused() {
        // Regression check for tapJobGeneration guard semantics when switching PAUSED -> AUTO -> PAUSED -> MANUAL
        // while autoPickupEnabled keeps a worker coroutine alive during PAUSED.
        val generation = java.util.concurrent.atomic.AtomicLong(0L)
        var currentMode = com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED

        fun launchNewLoop(): Long = generation.incrementAndGet()
        fun onLoopFinally(myGen: Long, cancelledByCaller: Boolean) {
            if (generation.get() == myGen && currentMode != com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED && cancelledByCaller) {
                currentMode = com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED
            }
        }

        // Old loop running in PAUSED with autoPickupEnabled=true
        val oldGen = launchNewLoop()
        // User taps badge -> AUTO, launches new loop
        currentMode = com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.AUTO
        val newGen = launchNewLoop()
        // Cancelled old loop runs finally: MUST NOT stomp new AUTO mode back to PAUSED!
        onLoopFinally(oldGen, cancelledByCaller = true)
        assertEquals(com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.AUTO, currentMode)
        assertEquals(newGen, generation.get())
    }

    @Test
    fun inputEventTouchParserHandles64Bit32BitAndMtTrackingFallback() {
        fun encodeEvent(buf: ByteArray, index: Int, is64Bit: Boolean, type: Int, code: Int, value: Int) {
            val evSize = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.eventSizeBytes(is64Bit)
            val off = index * evSize + (if (is64Bit) 16 else 8)
            buf[off] = (type and 0xFF).toByte()
            buf[off + 1] = ((type ushr 8) and 0xFF).toByte()
            buf[off + 2] = (code and 0xFF).toByte()
            buf[off + 3] = ((code ushr 8) and 0xFF).toByte()
            buf[off + 4] = (value and 0xFF).toByte()
            buf[off + 5] = ((value ushr 8) and 0xFF).toByte()
            buf[off + 6] = ((value ushr 16) and 0xFF).toByte()
            buf[off + 7] = ((value ushr 24) and 0xFF).toByte()
        }

        // 1. 64-bit BTN_TOUCH down then up
        val state64 = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.TouchState()
        val bufDown64 = ByteArray(24)
        encodeEvent(
            bufDown64, 0, is64Bit = true,
            type = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.EV_KEY,
            code = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.BTN_TOUCH,
            value = 1
        )
        val outDown = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.parseBatch(bufDown64, 24, true, state64, 1000L)
        assertTrue(outDown.fingerDown)
        assertFalse(outDown.sawLift)

        val bufUp64 = ByteArray(24)
        encodeEvent(
            bufUp64, 0, is64Bit = true,
            type = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.EV_KEY,
            code = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.BTN_TOUCH,
            value = 0
        )
        val outUp = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.parseBatch(bufUp64, 24, true, state64, 1500L)
        assertFalse(outUp.fingerDown)
        assertTrue(outUp.sawLift)
        assertEquals(1500L, state64.lastFingerUpUptimeMs)

        // 2. 32-bit ABS_MT_TRACKING_ID multi-touch fallback (two fingers down, lift one stays down, lift second triggers lift)
        val state32 = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.TouchState()
        val bufMtDown = ByteArray(32)
        encodeEvent(
            bufMtDown, 0, is64Bit = false,
            type = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.EV_ABS,
            code = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.ABS_MT_TRACKING_ID,
            value = 10
        )
        encodeEvent(
            bufMtDown, 1, is64Bit = false,
            type = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.EV_ABS,
            code = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.ABS_MT_TRACKING_ID,
            value = 11
        )
        val outMtDown = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.parseBatch(bufMtDown, 32, false, state32, 2000L)
        assertTrue(outMtDown.fingerDown)
        assertEquals(2, state32.activeSlots)

        val bufMtLiftOne = ByteArray(16)
        encodeEvent(
            bufMtLiftOne, 0, is64Bit = false,
            type = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.EV_ABS,
            code = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.ABS_MT_TRACKING_ID,
            value = -1
        )
        val outLift1 = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.parseBatch(bufMtLiftOne, 16, false, state32, 2200L)
        assertTrue(outLift1.fingerDown)
        assertFalse(outLift1.sawLift)

        val outLift2 = com.noir.lynx.feature.hud.autoskip.InputEventTouchParser.parseBatch(bufMtLiftOne, 16, false, state32, 2400L)
        assertFalse(outLift2.fingerDown)
        assertTrue(outLift2.sawLift)
        assertEquals(2400L, state32.lastFingerUpUptimeMs)
    }

    @Test
    fun autoPickupPowerPolicyGatingYieldAndCadenceAreConsistent() {
        val policy = com.noir.lynx.feature.hud.autoskip.AutoPickupPowerPolicy
        val paused = com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.PAUSED
        val auto = com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner.SkipMode.AUTO

        // Pause-Sync keeps PAUSED at 0% background work by default
        assertFalse(policy.shouldKeepLoopAliveInPaused(isEnabled = true, autoPickupEnabled = true, pauseWithOverlay = true))
        assertTrue(policy.shouldKeepLoopAliveInPaused(isEnabled = true, autoPickupEnabled = true, pauseWithOverlay = false))
        assertFalse(policy.shouldKeepLoopAliveInPaused(isEnabled = true, autoPickupEnabled = false, pauseWithOverlay = false))

        // Touch-Yield suppresses pickup probes & taps whenever player touches joystick or attacks
        assertTrue(policy.shouldSkipPickupScan(autoPickupEnabled = true, touchYieldEnabled = true, isTouchingOrRecent = true))
        assertFalse(policy.shouldSkipPickupScan(autoPickupEnabled = true, touchYieldEnabled = true, isTouchingOrRecent = false))
        assertFalse(policy.shouldSkipPickupScan(autoPickupEnabled = true, touchYieldEnabled = false, isTouchingOrRecent = true))

        // Standby cadence relaxes during touch/battle and backs off cleanly when stationary with no loot
        assertEquals(1800L, policy.computeStandbyDelayMs(paused, true, true, true, 0))
        assertEquals(700L, policy.computeStandbyDelayMs(paused, true, true, false, 1))
        assertEquals(3000L, policy.computeStandbyDelayMs(paused, true, true, false, 15))
        assertEquals(1400L, policy.computeStandbyDelayMs(auto, true, true, true, 1))
        assertEquals(2000L, policy.computeStandbyDelayMs(auto, true, true, true, 5))
        assertEquals(650L, policy.computeStandbyDelayMs(auto, true, true, false, 1))
        assertEquals(2600L, policy.computeStandbyDelayMs(auto, true, true, false, 15))

        assertEquals(480L, policy.computePostPickupCooldownMs(collectAllTapped = true))
        assertEquals(220L, policy.computePostPickupCooldownMs(collectAllTapped = false))

        // Open-World / non-dialogue -> dimmed dialogue or special narration requires 2-frame confirmation
        assertTrue(
            policy.needsDialogueTransitionConfirmation(
                previousScene = GenshinSkipEngine.SceneType.OPEN_WORLD,
                detectedScene = GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                confidence = 0.97f
            )
        )
        assertTrue(
            policy.needsDialogueTransitionConfirmation(
                previousScene = GenshinSkipEngine.SceneType.OPEN_WORLD,
                detectedScene = GenshinSkipEngine.SceneType.SPECIAL_NARRATION,
                confidence = 0.98f
            )
        )
        // Bright 0.99 dialogue / black interstitial or continuing dialogue executes immediately
        assertFalse(
            policy.needsDialogueTransitionConfirmation(
                previousScene = GenshinSkipEngine.SceneType.OPEN_WORLD,
                detectedScene = GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                confidence = 0.99f
            )
        )
        assertFalse(
            policy.needsDialogueTransitionConfirmation(
                previousScene = GenshinSkipEngine.SceneType.OPEN_WORLD,
                detectedScene = GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL,
                confidence = 0.99f
            )
        )
        assertFalse(
            policy.needsDialogueTransitionConfirmation(
                previousScene = GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                detectedScene = GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                confidence = 0.97f
            )
        )
    }

    @Test
    fun openWorldMinimapShieldOverridesMissingHpBarAndDimmedFalsePositives() {
        val dummyHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 3,
            alignedPairCount = 0,
            peakDiscCreamMatches = 120,
            blackRatio = 0.0f,
            whiteRatio = 0.0f
        )
        val noHpBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 0,
            promptTextRows = 0,
            promptTextEdges = 0,
            hasCenteredDiamond = false,
            diamondGoldPixels = 0,
            diamondRows = 0,
            marginBlackRatio = 0.05f
        )
        val falseAnchor = GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 950,
            speakerGoldRows = 30,
            subtitleWhiteRows = 16,
            darkBgFraction = 0.45f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = true
        )
        val minimapOpacity = GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 150,
            rightCreamPixels = 120,
            dimmedDiscCount = 5,
            isAsymmetricNpcServiceMenu = false,
            hasOpenWorldMinimap = true
        )

        val classified = GenshinSkipEngine.classifySceneV5(
            frameWidth = 2460,
            frameHeight = 1080,
            headerMetrics = dummyHeader,
            headerOpacity = minimapOpacity,
            bottomMetrics = noHpBottom,
            bottomAnchor = falseAnchor
        )
        assertEquals(GenshinSkipEngine.SceneType.OPEN_WORLD, classified.sceneType)
        assertFalse(classified.sceneType.isSkippableDialogue)
    }

    @Test
    fun brightDialogueHeaderOverridesFalseMinimapCyanArtifact() {
        val dummyHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 3,
            alignedPairCount = 2,
            peakDiscCreamMatches = 160,
            blackRatio = 0.10f,
            whiteRatio = 0.02f
        )
        val noHpBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 0,
            promptTextRows = 0,
            promptTextEdges = 0,
            hasCenteredDiamond = true,
            diamondGoldPixels = 180,
            diamondRows = 16,
            marginBlackRatio = 0.05f
        )
        val dialogueAnchor = GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 1100,
            speakerGoldRows = 30,
            subtitleWhiteRows = 22,
            darkBgFraction = 0.45f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = true
        )
        val minimapAndBrightDialogue = GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 1600,
            rightCreamPixels = 1500,
            dimmedDiscCount = 3,
            isAsymmetricNpcServiceMenu = false,
            hasOpenWorldMinimap = true
        )

        val classified = GenshinSkipEngine.classifySceneV5(
            frameWidth = 2460,
            frameHeight = 1080,
            headerMetrics = dummyHeader,
            headerOpacity = minimapAndBrightDialogue,
            bottomMetrics = noHpBottom,
            bottomAnchor = dialogueAnchor
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, classified.sceneType)
        assertEquals(0.99f, classified.confidence, 0.001f)
        assertTrue(classified.sceneType.isSkippableDialogue)
    }

    @Test
    fun bottomCrystalAndBrightTopLeftControlsConfirmStandardDialogue() {
        val sparseHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 1,
            alignedPairCount = 0,
            peakDiscCreamMatches = 90,
            blackRatio = 0.08f,
            whiteRatio = 0.04f
        )
        val diamondBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 0,
            promptTextRows = 0,
            promptTextEdges = 0,
            hasCenteredDiamond = true,
            diamondGoldPixels = 160,
            diamondRows = 14,
            marginBlackRatio = 0.05f
        )
        val anchorNoSpeaker = GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 0,
            speakerGoldRows = 0,
            subtitleWhiteRows = 8,
            darkBgFraction = 0.20f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = false
        )
        val brightControls = GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 1400,
            rightCreamPixels = 1400,
            dimmedDiscCount = 1,
            isAsymmetricNpcServiceMenu = false,
            hasOpenWorldMinimap = false
        )

        val classified = GenshinSkipEngine.classifySceneV5(
            frameWidth = 2460,
            frameHeight = 1080,
            headerMetrics = sparseHeader,
            headerOpacity = brightControls,
            bottomMetrics = diamondBottom,
            bottomAnchor = anchorNoSpeaker
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, classified.sceneType)
        assertEquals(0.99f, classified.confidence, 0.001f)
        assertTrue(classified.sceneType.isSkippableDialogue)
    }

    @Test
    fun bottomCrystalAndDimmedControlsWithSubtitleConfirmDialogueWithoutSpeaker() {
        val dimHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 0,
            alignedPairCount = 0,
            peakDiscCreamMatches = 20,
            blackRatio = 0.12f,
            whiteRatio = 0.01f
        )
        val diamondBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 0,
            promptTextRows = 0,
            promptTextEdges = 0,
            hasCenteredDiamond = true,
            diamondGoldPixels = 150,
            diamondRows = 14,
            marginBlackRatio = 0.06f
        )
        val noSpeakerAnchor = GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 0,
            speakerGoldRows = 0,
            subtitleWhiteRows = 12,
            darkBgFraction = 0.35f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = false
        )
        val dimControls = GenshinChoiceAndPickupVision.HeaderOpacityMetrics(
            autoCreamPixels = 200,
            rightCreamPixels = 200,
            dimmedDiscCount = 3,
            isAsymmetricNpcServiceMenu = false,
            hasOpenWorldMinimap = false
        )

        val classified = GenshinSkipEngine.classifySceneV5(
            frameWidth = 2460,
            frameHeight = 1080,
            headerMetrics = dimHeader,
            headerOpacity = dimControls,
            bottomMetrics = diamondBottom,
            bottomAnchor = noSpeakerAnchor
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, classified.sceneType)
        assertEquals(0.98f, classified.confidence, 0.001f)
        assertTrue(classified.sceneType.isSkippableDialogue)
    }

    private fun paintCreamRect(
        buf: ByteArray,
        w: Int,
        yMin: Int,
        yMax: Int,
        x1: Int,
        x2: Int,
        y1: Int,
        y2: Int
    ) {
        val stride = w * 4
        for (py in y1..y2) {
            if (py !in yMin..yMax) continue
            val rowOff = (py - yMin) * stride
            for (px in x1 until x2) {
                val off = rowOff + px * 4
                if (off + 3 < buf.size) {
                    buf[off] = 240.toByte()
                    buf[off + 1] = 228.toByte()
                    buf[off + 2] = 200.toByte()
                    buf[off + 3] = 255.toByte()
                }
            }
        }
    }

    @Test
    fun evaluateHeaderOpacityAcceptsNotchShiftedDialogueAndRejectsNpcMenus() {
        val w = 2460
        val h = 1080
        val vision = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision
        val spec = vision.calculateHeaderOpacityBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1
        val dummyHeader = GenshinSkipEngine.DialogueHeaderMetrics(
            discCount = 4,
            alignedPairCount = 1,
            peakDiscCreamMatches = 4,
            blackRatio = 0.08f,
            whiteRatio = 0.05f,
            splitPairCount = 0,
            singleAnchoredConfirmed = true
        )
        val dummyBottom = GenshinSkipEngine.BottomSceneMetrics(
            hasOpenWorldHpBar = false,
            hpBarPixels = 0,
            maxHpRun = 0,
            hasPromptText = false,
            promptGoldPixels = 0,
            promptTextRows = 0,
            promptTextEdges = 0,
            hasCenteredDiamond = false,
            diamondGoldPixels = 0,
            diamondRows = 0,
            marginBlackRatio = 0.1f
        )
        val anchorOk = com.noir.lynx.feature.hud.autoskip.GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 950,
            speakerGoldRows = 30,
            subtitleWhiteRows = 12,
            darkBgFraction = 0.72f,
            isBrightFullscreenMenu = false,
            isDimmedDialogueConfirmed = true
        )

        // 1. Left-notch-shifted standard dialogue ([>] at 9.1%-12.2%, gap 12.2%-19.3%, [=][eye][vol] at 19.3%-29.5%)
        val notchDialogBytes = ByteArray(bandH * spec.strideBytes)
        paintCreamRect(notchDialogBytes, w, spec.yMin, spec.yMax, 225, 300, 32, 78) // [>]
        paintCreamRect(notchDialogBytes, w, spec.yMin, spec.yMax, 475, 550, 32, 78) // [=]
        paintCreamRect(notchDialogBytes, w, spec.yMin, spec.yMax, 575, 650, 32, 78) // [eye]
        paintCreamRect(notchDialogBytes, w, spec.yMin, spec.yMax, 675, 725, 32, 78) // [vol]
        val notchOpacity = vision.evaluateHeaderOpacity(notchDialogBytes, spec, isBgra = false)
        assertFalse(notchOpacity.isAsymmetricNpcServiceMenu)
        val notchClass = GenshinSkipEngine.classifySceneV5(
            w, h, dummyHeader, notchOpacity, dummyBottom, anchorOk
        )
        org.junit.Assert.assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, notchClass.sceneType)
        assertTrue(notchClass.sceneType.isSkippableDialogue)

        // 2. Unshifted NPC service menu (no [>] in 1.8%-8.0%, icons in 11%-22%, none past 23%) -> NPC_SERVICE_MENU
        val unshiftedNpcBytes = ByteArray(bandH * spec.strideBytes)
        paintCreamRect(unshiftedNpcBytes, w, spec.yMin, spec.yMax, 280, 360, 32, 78)
        paintCreamRect(unshiftedNpcBytes, w, spec.yMin, spec.yMax, 390, 520, 32, 78)
        val unshiftedNpcOpacity = vision.evaluateHeaderOpacity(unshiftedNpcBytes, spec, isBgra = false)
        assertTrue(unshiftedNpcOpacity.isAsymmetricNpcServiceMenu)

        // 3. Notch-shifted NPC service menu (no [>] in 1.8%-13.0%, shifted icons >= 16%) -> NPC_SERVICE_MENU
        val shiftedNpcBytes = ByteArray(bandH * spec.strideBytes)
        paintCreamRect(shiftedNpcBytes, w, spec.yMin, spec.yMax, 440, 560, 32, 78)
        paintCreamRect(shiftedNpcBytes, w, spec.yMin, spec.yMax, 590, 680, 32, 78)
        val shiftedNpcOpacity = vision.evaluateHeaderOpacity(shiftedNpcBytes, spec, isBgra = false)
        assertTrue(shiftedNpcOpacity.isAsymmetricNpcServiceMenu)
    }

    @Test
    fun realReferenceCorpusClassifiesAllDialogsMenusNpcAndPickupsAccurately() {
        val archiveRoot = listOf(File("../../archive/scenes"), File("../archive/scenes"), File("archive/scenes"))
            .firstOrNull { it.isDirectory }
            ?: return

        fun readPngRgba(file: File): Triple<Int, Int, ByteArray> {
            val bytes = file.readBytes()
            val dis = DataInputStream(bytes.inputStream())
            dis.skipBytes(8) // PNG signature
            var width = 0
            var height = 0
            var colorType = 6
            val idatOut = ByteArrayOutputStream()
            while (dis.available() >= 8) {
                val len = dis.readInt()
                val tag = ByteArray(4)
                dis.readFully(tag)
                val typeStr = String(tag, Charsets.US_ASCII)
                val chunk = ByteArray(len)
                dis.readFully(chunk)
                dis.skipBytes(4) // CRC
                when (typeStr) {
                    "IHDR" -> {
                        val c = DataInputStream(chunk.inputStream())
                        width = c.readInt()
                        height = c.readInt()
                        val bitDepth = c.readUnsignedByte()
                        colorType = c.readUnsignedByte()
                        require(bitDepth == 8 && (colorType == 2 || colorType == 6)) {
                            "Unsupported PNG format in ${file.name}: bitDepth=$bitDepth colorType=$colorType"
                        }
                    }
                    "IDAT" -> idatOut.write(chunk)
                    "IEND" -> break
                }
            }
            val compressed = idatOut.toByteArray()
            val bpp = if (colorType == 6) 4 else 3
            val strideIn = width * bpp
            val rawOut = ByteArray(height * (1 + strideIn))
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                var total = 0
                while (!inflater.finished() && total < rawOut.size) {
                    val n = inflater.inflate(rawOut, total, rawOut.size - total)
                    if (n == 0) break
                    total += n
                }
            } finally {
                inflater.end()
            }
            val rgba = ByteArray(width * height * 4)
            var prev = ByteArray(strideIn)
            var cur = ByteArray(strideIn)
            var pos = 0
            fun paeth(a: Int, b: Int, c: Int): Int {
                val p = a + b - c
                val pa = kotlin.math.abs(p - a)
                val pb = kotlin.math.abs(p - b)
                val pc = kotlin.math.abs(p - c)
                return when {
                    pa <= pb && pa <= pc -> a
                    pb <= pc -> b
                    else -> c
                }
            }
            for (y in 0 until height) {
                val filter = rawOut[pos++].toInt() and 0xFF
                for (i in 0 until strideIn) {
                    val x = rawOut[pos++].toInt() and 0xFF
                    val a = if (i >= bpp) cur[i - bpp].toInt() and 0xFF else 0
                    val b = if (y > 0) prev[i].toInt() and 0xFF else 0
                    val c = if (y > 0 && i >= bpp) prev[i - bpp].toInt() and 0xFF else 0
                    val recon = when (filter) {
                        0 -> x
                        1 -> (x + a) and 0xFF
                        2 -> (x + b) and 0xFF
                        3 -> (x + ((a + b) ushr 1)) and 0xFF
                        4 -> (x + paeth(a, b, c)) and 0xFF
                        else -> error("Unknown PNG filter $filter in ${file.name}")
                    }
                    cur[i] = recon.toByte()
                }
                val dstBase = y * width * 4
                if (bpp == 4) {
                    System.arraycopy(cur, 0, rgba, dstBase, width * 4)
                } else {
                    var sOff = 0
                    var dOff = dstBase
                    for (px in 0 until width) {
                        rgba[dOff] = cur[sOff]
                        rgba[dOff + 1] = cur[sOff + 1]
                        rgba[dOff + 2] = cur[sOff + 2]
                        rgba[dOff + 3] = 255.toByte()
                        sOff += 3
                        dOff += 4
                    }
                }
                val tmp = prev; prev = cur; cur = tmp
            }
            return Triple(width, height, rgba)
        }

        val failures = ArrayList<String>()
        val evalTimesMs = ArrayList<Double>()

        fun evaluateFile(
            file: File,
            category: String
        ): Pair<GenshinSkipEngine.SceneClassification, GenshinChoiceAndPickupVision.ChoiceScanResult> {
            val (w, h, rgba) = readPngRgba(file)
            if (w < h) {
                return GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.95f, 0, 0, 0f, 0f) to
                    GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), 0)
            }
            val hdrOpSpec = GenshinSkipEngine.calculateHeaderOpacityBand(w, h)
            val hdrBandSpec = GenshinSkipEngine.calculateDialogueHeaderBand(w, h)
            val midSpec = GenshinSkipEngine.calculateMidSceneBand(w, h)
            val botSpec = GenshinSkipEngine.calculateExpandedBottomSceneBand(w, h)

            val hdrOpBytes = rgba.copyOfRange(hdrOpSpec.yMin * w * 4, (hdrOpSpec.yMax + 1) * w * 4)
            val hdrBandBytes = rgba.copyOfRange(hdrBandSpec.yMin * w * 4, (hdrBandSpec.yMax + 1) * w * 4)
            val midBytes = rgba.copyOfRange(midSpec.yMin * w * 4, (midSpec.yMax + 1) * w * 4)
            val botBytes = rgba.copyOfRange(botSpec.yMin * w * 4, (botSpec.yMax + 1) * w * 4)

            val t0 = System.nanoTime()
            val headerMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(hdrBandBytes, hdrBandSpec, isBgra = false)
            val headerOpacity = GenshinSkipEngine.evaluateHeaderOpacity(hdrOpBytes, hdrOpSpec, isBgra = false)
            val bottomMetrics = GenshinSkipEngine.evaluateBottomSceneBand(botBytes, botSpec, isBgra = false)
            val bottomAnchor = GenshinSkipEngine.evaluateBottomDialogueAnchor(botBytes, botSpec, isBgra = false)
            val choiceScan = GenshinChoiceAndPickupVision.evaluateDialogueChoices(midBytes, midSpec, isBgra = false)

            val scene = GenshinSkipEngine.classifySceneV5(
                frameWidth = w,
                frameHeight = h,
                headerMetrics = headerMetrics,
                headerOpacity = headerOpacity,
                bottomMetrics = bottomMetrics,
                bottomAnchor = bottomAnchor,
                choiceScan = choiceScan
            )
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
            evalTimesMs.add(elapsedMs)
            val tag = "${file.name} [$category]: type=${scene.sceneType} conf=${scene.confidence} pills=${choiceScan.pills.size} svc=${choiceScan.serviceOrExitPillCount} asym=${headerOpacity.isAsymmetricNpcServiceMenu} auto=${headerOpacity.autoCreamPixels} right=${headerOpacity.rightCreamPixels} dim=${headerOpacity.dimmedDiscCount} brightMenu=${bottomAnchor.isBrightFullscreenMenu} dimAnchor=${bottomAnchor.isDimmedDialogueConfirmed} div=${bottomAnchor.hasHorizontalGoldDivider} inl=${bottomAnchor.inlineSpeakerGoldPixels}/${bottomAnchor.inlineSpeakerGoldRows} hp=${bottomMetrics.hasOpenWorldHpBar}"
            return (scene to choiceScan).also {
                when (category) {
                    "dialog" -> if (!scene.sceneType.isSkippableDialogue) failures.add("EXPECTED SKIPPABLE: $tag")
                    "non_dialog" -> if (scene.sceneType.isSkippableDialogue) failures.add("EXPECTED NON-DIALOG: $tag")
                    "pickup" -> if (scene.sceneType != GenshinSkipEngine.SceneType.OPEN_WORLD) failures.add("EXPECTED OPEN_WORLD PICKUP: $tag")
                }
            }
        }

        val dialogFiles = File(archiveRoot, "dialog").listFiles { f -> f.extension.equals("png", ignoreCase = true) }?.sortedBy { it.name }.orEmpty()
        val nonDialogFiles = File(archiveRoot, "non_dialog").listFiles { f -> f.extension.equals("png", ignoreCase = true) }?.sortedBy { it.name }.orEmpty()
        val pickupFiles = File(archiveRoot, "pickup").listFiles { f -> f.extension.equals("png", ignoreCase = true) }?.sortedBy { it.name }.orEmpty()

        assertTrue("Expected dialog reference scenes", dialogFiles.isNotEmpty())
        assertTrue("Expected non_dialog reference scenes", nonDialogFiles.isNotEmpty())
        assertTrue("Expected pickup reference scenes", pickupFiles.isNotEmpty())

        for (f in dialogFiles) {
            val (scene, scan) = evaluateFile(f, "dialog")
            when (f.name) {
                "scene_20261213_123000_choice2_notch.png" -> {
                    if (scan.pills.size != 2 || scan.serviceOrExitPillCount != 0) {
                        failures.add("CHOICE2 COUNT MISMATCH (${f.name}): type=${scene.sceneType} pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    } else {
                        val r1 = GenshinChoiceAndPickupVision.selectChoiceByRank(scan.pills, 1)!!
                        val r2 = GenshinChoiceAndPickupVision.selectChoiceByRank(scan.pills, 2)!!
                        val r0 = GenshinChoiceAndPickupVision.selectChoiceByRank(scan.pills, 0)!!
                        if (kotlin.math.abs(r1.y - 624) > 10 || kotlin.math.abs(r2.y - 714) > 10 || r0.y != r2.y) {
                            failures.add("CHOICE2 Y MISMATCH: r1=${r1.y} r2=${r2.y} r0=${r0.y}")
                        }
                    }
                }
                "scene_20261203_184943_full.png" -> {
                    if (scan.pills.size != 2 || scan.serviceOrExitPillCount != 0) {
                        failures.add("#35 CHOICE2 COUNT MISMATCH: pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    }
                }
                "scene_20261129_115454_full.png",
                "scene_20261129_214705_full.png",
                "scene_20261209_163509_full.png",
                "scene_20261218_202517_full.png" -> {
                    if (scan.pills.size != 1 || scan.serviceOrExitPillCount != 0) {
                        failures.add("SINGLE CHOICE COUNT MISMATCH (${f.name}): pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    }
                }
                "scene_20261218_201938_full.png",
                "scene_20261222_122110_full.png",
                "scene_20261222_122233_full.png" -> {
                    if (scan.pills.size != 2 || scan.serviceOrExitPillCount != 0) {
                        failures.add("NEW CHOICE2 COUNT MISMATCH (${f.name}): type=${scene.sceneType} pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    }
                }
                "scene_20261221_202852_full.png" -> {
                    val p = scan.pills.firstOrNull()
                    if (scan.pills.size != 1 || scan.serviceOrExitPillCount != 0 || p == null || p.tapX !in 1600..1900) {
                        failures.add("NARROW PILL MISMATCH (${f.name}): type=${scene.sceneType} pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    }
                }
                "scene_20261222_130851_full.png" -> {
                    val p = scan.pills.firstOrNull()
                    if (scan.pills.size != 1 || scan.serviceOrExitPillCount != 0 || p == null || kotlin.math.abs(p.cy - 651) > 12) {
                        failures.add("SHIFTED PILL MISMATCH (${f.name}): type=${scene.sceneType} pills=${scan.pills} svc=${scan.serviceOrExitPillCount}")
                    }
                }
                "scene_20261218_194434_full.png",
                "scene_20261218_194451_full.png",
                "scene_20261218_200155_full.png" -> {
                    if (scene.sceneType != GenshinSkipEngine.SceneType.STANDARD_DIALOGUE || scene.confidence < 0.99f) {
                        failures.add("CG INLINE MISMATCH (${f.name}): type=${scene.sceneType} conf=${scene.confidence}")
                    }
                }
                "scene_20261218_204515_full.png",
                "scene_20261218_204547_full.png" -> {
                    if (scene.sceneType != GenshinSkipEngine.SceneType.STANDARD_DIALOGUE) {
                        failures.add("NO-SPEAKER NARRATION MISMATCH (${f.name}): type=${scene.sceneType} conf=${scene.confidence}")
                    }
                }
            }
        }

        for (f in nonDialogFiles) {
            val (scene, _) = evaluateFile(f, "non_dialog")
            if (f.name == "scene_20261112_022431_full.png" || f.name == "scene_20261118_025335_full.png") {
                if (scene.sceneType != GenshinSkipEngine.SceneType.NPC_SERVICE_MENU) {
                    failures.add("EXPECTED NPC_SERVICE_MENU (${f.name}): got ${scene.sceneType}")
                }
            }
        }

        for (f in pickupFiles) {
            evaluateFile(f, "pickup")
        }

        if (evalTimesMs.isNotEmpty()) {
            val sorted = evalTimesMs.sorted()
            val avg = evalTimesMs.average()
            val p50 = sorted[sorted.size / 2]
            val p95 = sorted[(sorted.size * 95 / 100).coerceAtMost(sorted.lastIndex)]
            val maxT = sorted.last()
            println(String.format(java.util.Locale.US, "CORPUS_BENCH (%d scenes): dialog=%d non_dialog=%d pickup=%d | avg=%.2fms p50=%.2fms p95=%.2fms max=%.2fms", evalTimesMs.size, dialogFiles.size, nonDialogFiles.size, pickupFiles.size, avg, p50, p95, maxT))
        }

        assertTrue(
            "Corpus validation failed (${failures.size} issues):\n" + failures.joinToString("\n"),
            failures.isEmpty()
        )
    }

    @Test
    fun evaluateDialogueChoicesHandlesDarkBgTallSpeechBubblesShortTextAndExitDoor() {
        val w = 2460
        val h = 1080
        val spec = GenshinChoiceAndPickupVision.calculateMidSceneBand(w, h)
        val bandH = (spec.yMax - spec.yMin) + 1
        val midBytes = ByteArray(bandH * spec.strideBytes)
        var i = 0
        while (i <= midBytes.size - 4) {
            midBytes[i] = 24.toByte(); midBytes[i + 1] = 28.toByte(); midBytes[i + 2] = 40.toByte(); midBytes[i + 3] = 255.toByte()
            i += 4
        }

        // Tall 38px speech bubbles on dark ground (iw/span ~ 28.2 < 32, but iw ~ 1073 >= 800) with short text
        fun paintDarkBgShortChoice(centerY: Int) {
            val ix1 = (w * 0.623f).toInt()
            val ix2 = (w * 0.638f).toInt()
            val tx1 = (w * 0.648f).toInt()
            val tx2 = (w * 0.685f).toInt()
            for (y in (centerY - 18)..(centerY + 19)) {
                val rowOff = (y - spec.yMin) * spec.strideBytes
                if (kotlin.math.abs(y - centerY) <= 14) {
                    for (x in ix1 until ix2) {
                        val idx = rowOff + x * 4
                        midBytes[idx] = 236.toByte(); midBytes[idx + 1] = 233.toByte(); midBytes[idx + 2] = 226.toByte()
                    }
                }
                if (kotlin.math.abs(y - centerY) <= 5) {
                    for (x in tx1 until tx2 step 3) {
                        val idx = rowOff + x * 4
                        midBytes[idx] = 242.toByte(); midBytes[idx + 1] = 242.toByte(); midBytes[idx + 2] = 242.toByte()
                    }
                }
            }
        }

        paintDarkBgShortChoice(600)
        paintDarkBgShortChoice(700)

        val scan = GenshinChoiceAndPickupVision.evaluateDialogueChoices(midBytes, spec, isBgra = false)
        assertEquals(2, scan.pills.size)
        assertEquals(0, scan.serviceOrExitPillCount)
        assertFalse(scan.hasNpcServiceOrExitPill)
        val r1 = GenshinChoiceAndPickupVision.selectChoiceByRank(scan.pills, 1)!!
        val r2 = GenshinChoiceAndPickupVision.selectChoiceByRank(scan.pills, 2)!!
        assertTrue(r1.y < r2.y)

        // Hollow 43px Exit Door [<-] (~516 white px < 800, span 43 > 22) must classify as service/exit pill
        val doorBytes = ByteArray(bandH * spec.strideBytes)
        i = 0
        while (i <= doorBytes.size - 4) {
            doorBytes[i] = 24.toByte(); doorBytes[i + 1] = 28.toByte(); doorBytes[i + 2] = 40.toByte(); doorBytes[i + 3] = 255.toByte()
            i += 4
        }
        val ix1 = (w * 0.670f).toInt()
        val ix2 = ix1 + 12
        val tx1 = (w * 0.692f).toInt()
        val tx2 = (w * 0.745f).toInt()
        for (y in (717 - 21)..(717 + 21)) {
            val rowOff = (y - spec.yMin) * spec.strideBytes
            for (x in ix1 until ix2) {
                val idx = rowOff + x * 4
                doorBytes[idx] = 235.toByte(); doorBytes[idx + 1] = 232.toByte(); doorBytes[idx + 2] = 225.toByte()
            }
            if (kotlin.math.abs(y - 717) <= 7) {
                for (x in tx1 until tx2 step 3) {
                    val idx = rowOff + x * 4
                    doorBytes[idx] = 240.toByte(); doorBytes[idx + 1] = 240.toByte(); doorBytes[idx + 2] = 240.toByte()
                }
            }
        }
        val doorScan = GenshinChoiceAndPickupVision.evaluateDialogueChoices(doorBytes, spec, isBgra = false)
        assertEquals(0, doorScan.pills.size)
        assertEquals(1, doorScan.serviceOrExitPillCount)
        assertTrue(doorScan.hasNpcServiceOrExitPill)
    }

    @Test
    fun classifySceneV5HandlesBrightSnowDimmedTripleAndUltraDimmedDialogues() {
        val w = 2460
        val h = 1080
        val noChoices = GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), 0)
        val speakerAnchor = GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(
            speakerGoldPixels = 2293,
            speakerGoldRows = 39,
            subtitleWhiteRows = 85,
            darkBgFraction = 0.05f,
            isBrightFullscreenMenu = true,
            isDimmedDialogueConfirmed = false,
            speakerGoldContiguousRows = 39,
            speakerGoldEdges = 612,
            subtitleStrokeRows = 60
        )

        // 1a. Bright-snow diamond dialogue (bright header buttons)
        val brightSnowFull = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 4, alignedPairCount = 2, peakDiscCreamMatches = 1200, blackRatio = 0.02f, whiteRatio = 0.0f, splitPairCount = 4),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 1550, rightCreamPixels = 4100, dimmedDiscCount = 5, isAsymmetricNpcServiceMenu = false),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = true, diamondGoldPixels = 128, diamondRows = 10, marginBlackRatio = 0.08f),
            speakerAnchor,
            noChoices
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, brightSnowFull.sceneType)

        // 1b. Bright-snow diamond dialogue (partially dimmed Auto, opA=612 like 224503)
        val brightSnowPartial = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 4, alignedPairCount = 2, peakDiscCreamMatches = 1000, blackRatio = 0.01f, whiteRatio = 0.0f, splitPairCount = 4),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 612, rightCreamPixels = 3634, dimmedDiscCount = 6, isAsymmetricNpcServiceMenu = false),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = true, diamondGoldPixels = 174, diamondRows = 11, marginBlackRatio = 0.05f),
            speakerAnchor,
            noChoices
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, brightSnowPartial.sceneType)

        // 2. Single-anchored hologram + diamond dialogue
        val singleAnchoredHologram = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 1, alignedPairCount = 0, peakDiscCreamMatches = 900, blackRatio = 0.02f, whiteRatio = 0.0f, splitPairCount = 0, singleAnchoredConfirmed = true),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 0, rightCreamPixels = 1518, dimmedDiscCount = 4, isAsymmetricNpcServiceMenu = true),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = true, diamondGoldPixels = 86, diamondRows = 9, marginBlackRatio = 0.20f),
            GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(speakerGoldPixels = 0, speakerGoldRows = 0, subtitleWhiteRows = 216, darkBgFraction = 0.20f, isBrightFullscreenMenu = true, isDimmedDialogueConfirmed = false, subtitleStrokeRows = 144),
            noChoices
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, singleAnchoredHologram.sceneType)

        // 3. Notch-shifted dimmed triple-disc dialogue (opA=0, opR=1400, s<=2)
        val dimmedTriple = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 3, alignedPairCount = 2, peakDiscCreamMatches = 800, blackRatio = 0.04f, whiteRatio = 0.0f, splitPairCount = 1),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 0, rightCreamPixels = 1400, dimmedDiscCount = 5, isAsymmetricNpcServiceMenu = true),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = false, diamondGoldPixels = 0, diamondRows = 0, marginBlackRatio = 0.46f),
            GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(speakerGoldPixels = 1628, speakerGoldRows = 31, subtitleWhiteRows = 98, darkBgFraction = 0.46f, isBrightFullscreenMenu = false, isDimmedDialogueConfirmed = true, speakerGoldContiguousRows = 31, speakerGoldEdges = 458, subtitleStrokeRows = 80),
            GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), serviceOrExitPillCount = 2)
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, dimmedTriple.sceneType)

        // 4. Ultra-dimmed dialogue (dim=6, opR=0, bm=false)
        val ultraDimmed = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 1, alignedPairCount = 0, peakDiscCreamMatches = 700, blackRatio = 0.05f, whiteRatio = 0.0f, splitPairCount = 0),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 0, rightCreamPixels = 0, dimmedDiscCount = 6, isAsymmetricNpcServiceMenu = true),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = false, diamondGoldPixels = 0, diamondRows = 0, marginBlackRatio = 0.63f),
            GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(speakerGoldPixels = 1304, speakerGoldRows = 19, subtitleWhiteRows = 133, darkBgFraction = 0.63f, isBrightFullscreenMenu = false, isDimmedDialogueConfirmed = false, speakerGoldContiguousRows = 19, speakerGoldEdges = 414, subtitleStrokeRows = 94),
            GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), serviceOrExitPillCount = 1)
        )
        assertEquals(GenshinSkipEngine.SceneType.STANDARD_DIALOGUE, ultraDimmed.sceneType)

        // 5a. Negative guard: NPC service menu (022431 pattern: opR=4125, strk=0)
        val npc022431 = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 3, alignedPairCount = 2, peakDiscCreamMatches = 900, blackRatio = 0.10f, whiteRatio = 0.0f, splitPairCount = 1),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 0, rightCreamPixels = 4125, dimmedDiscCount = 4, isAsymmetricNpcServiceMenu = true),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = false, diamondGoldPixels = 0, diamondRows = 0, marginBlackRatio = 0.83f),
            GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(speakerGoldPixels = 3920, speakerGoldRows = 42, subtitleWhiteRows = 0, darkBgFraction = 0.83f, isBrightFullscreenMenu = false, isDimmedDialogueConfirmed = false, speakerGoldContiguousRows = 41, speakerGoldEdges = 1086, subtitleStrokeRows = 0),
            GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), serviceOrExitPillCount = 1)
        )
        assertEquals(GenshinSkipEngine.SceneType.NPC_SERVICE_MENU, npc022431.sceneType)

        // 5b. Negative guard: NPC service menu (025335 pattern: opR=4095, s=5)
        val npc025335 = GenshinSkipEngine.classifySceneV5(
            w, h,
            GenshinSkipEngine.DialogueHeaderMetrics(discCount = 3, alignedPairCount = 2, peakDiscCreamMatches = 900, blackRatio = 0.10f, whiteRatio = 0.0f, splitPairCount = 1),
            GenshinChoiceAndPickupVision.HeaderOpacityMetrics(autoCreamPixels = 0, rightCreamPixels = 4095, dimmedDiscCount = 4, isAsymmetricNpcServiceMenu = true),
            GenshinSkipEngine.BottomSceneMetrics(hasOpenWorldHpBar = false, hpBarPixels = 0, maxHpRun = 0, hasPromptText = false, promptGoldPixels = 0, promptTextRows = 0, promptTextEdges = 0, hasCenteredDiamond = false, diamondGoldPixels = 0, diamondRows = 0, marginBlackRatio = 0.92f),
            GenshinChoiceAndPickupVision.BottomDialogueAnchorMetrics(speakerGoldPixels = 2344, speakerGoldRows = 31, subtitleWhiteRows = 58, darkBgFraction = 0.92f, isBrightFullscreenMenu = false, isDimmedDialogueConfirmed = true, speakerGoldContiguousRows = 31, speakerGoldEdges = 688, subtitleStrokeRows = 49),
            GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), serviceOrExitPillCount = 5)
        )
        assertEquals(GenshinSkipEngine.SceneType.NPC_SERVICE_MENU, npc025335.sceneType)
    }
}
