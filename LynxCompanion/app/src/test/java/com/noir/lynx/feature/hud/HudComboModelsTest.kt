package com.noir.lynx.feature.hud.combo

import org.junit.Assert.*
import org.junit.Test

class HudComboModelsTest {

    @Test
    fun recordedTouchCalculatesPixelAndHoldAccurately() {
        val touch = RecordedTouch(xRatio = 0.50f, yRatio = 0.25f, delayBeforeMs = 150L, holdDurationMs = 350L)
        assertTrue(touch.valid())
        assertTrue(touch.isHold)
        assertEquals(540, touch.toPixelX(1080))
        assertEquals(615, touch.toPixelY(2460))
        assertEquals(1230, touch.toPixelX(2460))
        assertEquals(270, touch.toPixelY(1080))
    }

    @Test
    fun macroComboBadgeSupportsSubscriptsAndCustomLabel() {
        assertEquals("C₁", MacroCombo(id = "c1").displayBadge)
        assertEquals("C₂", MacroCombo(id = "c2").displayBadge)
        assertEquals("C₁₀", MacroCombo(id = "c10").displayBadge)
        assertEquals("ULT", MacroCombo(id = "c1", shortLabel = "ULTIMATE").displayBadge)
    }

    @Test
    fun decimalSecondParserAcceptsCommaAndDot() {
        assertEquals(0L, MacroComboCodec.parseDecimalSecondsToMs(""))
        assertEquals(350L, MacroComboCodec.parseDecimalSecondsToMs("0,35"))
        assertEquals(1250L, MacroComboCodec.parseDecimalSecondsToMs("1.25"))
        assertEquals(15_000L, MacroComboCodec.parseDecimalSecondsToMs("99", maxSeconds = 15.0))
        assertEquals("0", MacroComboCodec.formatSecondsInput(0L))
        assertEquals("0.3", MacroComboCodec.formatSecondsInput(300L))
        assertEquals("1.25", MacroComboCodec.formatSecondsInput(1250L))
        assertEquals("0,3s", MacroComboCodec.formatSecondsDisplay(300L))
    }

    @Test
    fun perGameMapIsolatesCombosAndOrientationCoords() {
        val genshinCombo = MacroCombo(
            id = "c1",
            name = "Burst",
            shortLabel = "Q",
            triggerXRatio = 0.91f,
            triggerYRatio = 0.30f,
            triggerPortraitXRatio = 0.85f,
            triggerPortraitYRatio = 0.50f,
            executionMode = ExecutionMode.HOLD_LOOP,
            touchPolicy = ComboTouchPolicy.STOP_ON_TOUCH,
            badgeSize = ComboBadgeSize.LARGE,
            badgeOpacityPct = 70,
            screenshotPath = "/data/local/snap.jpg",
            taps = listOf(RecordedTouch(0.62f, 0.65f, 0L, 450L, "Burst", true, "abcd"))
        )
        var mapJson = MacroComboCodec.upsertGameConfig(null, "com.mihoyo.genshinimpact", GameComboConfig(true, listOf(genshinCombo)))
        mapJson = MacroComboCodec.upsertGameConfig(mapJson, "com.mobile.legends", GameComboConfig(false, emptyList()))

        val g = MacroComboCodec.readGameConfig(mapJson, "com.miHoYo.GenshinImpact")
        val m = MacroComboCodec.readGameConfig(mapJson, "com.mobile.legends")
        assertTrue(g.masterEnabled)
        assertEquals(1, g.combos.size)
        assertEquals("Q", g.combos[0].displayBadge)
        assertEquals(0.91f, g.combos[0].triggerX(isLandscape = true), 0.001f)
        assertEquals(0.85f, g.combos[0].triggerX(isLandscape = false), 0.001f)
        assertEquals(450L, g.combos[0].taps[0].holdDurationMs)
        assertEquals(ComboTouchPolicy.STOP_ON_TOUCH, g.combos[0].touchPolicy)
        assertEquals(ComboBadgeSize.LARGE, g.combos[0].badgeSize)

        assertFalse(m.masterEnabled)
        assertTrue(m.combos.isEmpty())
    }

    @Test
    fun touchShareParserExportsV2WithoutScreenshotAndImportsLegacyV1() {
        val original = MacroCombo(
            id = "c1",
            name = "Combo Fast Kick",
            shortLabel = "KCK",
            enabled = true,
            executionMode = ExecutionMode.TOGGLE_LOOP,
            repeatCount = 4,
            touchPolicy = ComboTouchPolicy.KEEP_GOING,
            badgeSize = ComboBadgeSize.SMALL,
            badgeOpacityPct = 65,
            triggerXRatio = 0.85f,
            triggerYRatio = 0.40f,
            triggerPortraitXRatio = 0.80f,
            triggerPortraitYRatio = 0.55f,
            loopDelayMs = 450L,
            screenshotPath = "/secret/local/path.jpg",
            taps = listOf(
                RecordedTouch(0.35f, 0.70f, 0L, 0L, "S1"),
                RecordedTouch(0.40f, 0.65f, 180L, 600L, "Hold S2", true, "deadbeef")
            )
        )

        val exported = TouchShareParser.exportToString(original)
        assertTrue(exported.startsWith("LYNX-COMBO#2#c1#"))

        val imported = TouchShareParser.importFromString(exported, targetId = "c2")
        assertNotNull(imported)
        assertEquals("c2", imported?.id)
        assertEquals("Combo Fast Kick", imported?.name)
        assertEquals("KCK", imported?.displayBadge)
        assertEquals(ExecutionMode.TOGGLE_LOOP, imported?.executionMode)
        assertEquals(4, imported?.repeatCount)
        assertEquals(ComboTouchPolicy.KEEP_GOING, imported?.touchPolicy)
        assertEquals(ComboBadgeSize.SMALL, imported?.badgeSize)
        assertEquals(65, imported?.badgeOpacityPct)
        assertNull(imported?.screenshotPath)
        assertEquals(2, imported?.taps?.size)
        assertEquals(600L, imported?.taps?.get(1)?.holdDurationMs)
        assertEquals("", imported?.taps?.get(1)?.signatureHex)

        // Legacy V1 import compatibility
        val v1Json = """{"id":"c1","n":"Legacy","m":"ONE_SHOT","tx":0.88,"ty":0.35,"ld":150,"t":[[0.5,0.5,0],[0.6,0.6,200]]}"""
        val v1B64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(v1Json.toByteArray())
        val v1Imported = TouchShareParser.importFromString("LYNX-COMBO#1#c1#$v1B64", "c3")
        assertNotNull(v1Imported)
        assertEquals("c3", v1Imported?.id)
        assertEquals("Legacy", v1Imported?.name)
        assertEquals(2, v1Imported?.taps?.size)
    }

    @Test
    fun touchShareParserRejectsMalformedStrings() {
        assertNull(TouchShareParser.importFromString(""))
        assertNull(TouchShareParser.importFromString("SOME-RANDOM-TEXT"))
        assertNull(TouchShareParser.importFromString("LYNX-COMBO#999#invalid#payload"))
    }
}
