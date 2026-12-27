package com.noir.lynx.feature.hud.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HudOsdStudioV3Test {

    private fun buildRawScreencap(
        width: Int,
        height: Int,
        hasDataspace: Boolean,
        pixelFn: (x: Int, y: Int) -> IntArray
    ): ByteArrayInputStream {
        val headerSize = if (hasDataspace) 16 else 12
        val buf = ByteBuffer.allocate(headerSize + width * height * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(width)
        buf.putInt(height)
        buf.putInt(1) // RGBA_8888
        if (hasDataspace) buf.putInt(0x08810000) // HAL_DATASPACE_V0_SRGB
        for (y in 0 until height) {
            for (x in 0 until width) {
                val rgba = pixelFn(x, y)
                buf.put(rgba[0].toByte())
                buf.put(rgba[1].toByte())
                buf.put(rgba[2].toByte())
                buf.put(rgba[3].toByte())
            }
        }
        return ByteArrayInputStream(buf.array())
    }

    @Test
    fun autoContrastHysteresisAvoidsFlickerAndHandlesBusyFrames() {
        assertFalse(HudAutoContrast.nextUseDarkInk(previous = false, luminance = 0.60f, varianceStd = 0.02f))
        assertTrue(HudAutoContrast.nextUseDarkInk(previous = false, luminance = 0.72f, varianceStd = 0.02f))
        assertTrue(HudAutoContrast.nextUseDarkInk(previous = true, luminance = 0.56f, varianceStd = 0.02f))
        assertFalse(HudAutoContrast.nextUseDarkInk(previous = true, luminance = 0.44f, varianceStd = 0.02f))
        // Busy colorful surface prefers light ink + dark scrim over dark ink
        assertFalse(HudAutoContrast.nextUseDarkInk(previous = false, luminance = 0.70f, varianceStd = 0.25f))
    }

    @Test
    fun autoContrastResolveAdjustmentRespectsModesAndBrightness() {
        val off = HudAutoContrast.resolveAdjustment(HudAutoContrast.MODE_OFF, 0f, HudAutoContrastState(systemBrightness = 1f))
        assertEquals(0f, off.scrimAlpha, 0.001f)
        assertEquals(1f, off.strokeBoost, 0.001f)

        val dimAdaptive = HudAutoContrast.resolveAdjustment(HudAutoContrast.MODE_ADAPTIVE, 0f, HudAutoContrastState(systemBrightness = 0.1f))
        val brightAdaptive = HudAutoContrast.resolveAdjustment(HudAutoContrast.MODE_ADAPTIVE, 0f, HudAutoContrastState(systemBrightness = 1.0f))
        assertTrue(brightAdaptive.scrimAlpha > dimAdaptive.scrimAlpha)
        assertTrue(brightAdaptive.strokeBoost > dimAdaptive.strokeBoost)

        val lightSampled = HudAutoContrast.resolveAdjustment(
            HudAutoContrast.MODE_SAMPLE_ROOT,
            0f,
            HudAutoContrastState(useDarkInk = true, sampledLuminance = 0.85f, sampledContrastStd = 0.03f, systemBrightness = 0.8f)
        )
        assertTrue(lightSampled.useDarkInk)

        val busySampled = HudAutoContrast.resolveAdjustment(
            HudAutoContrast.MODE_SAMPLE_ROOT,
            0f,
            HudAutoContrastState(useDarkInk = false, sampledLuminance = 0.50f, sampledContrastStd = 0.24f, systemBrightness = 0.8f)
        )
        assertTrue(busySampled.scrimAlpha >= 0.38f)
    }

    @Test
    fun sampleRawScreencapRoiWorksFor16And12ByteHeaders() {
        val darkStream = buildRawScreencap(64, 48, hasDataspace = true) { _, _ -> intArrayOf(12, 16, 20, 255) }
        val darkRes = HudAutoContrast.sampleRawScreencapRoi(darkStream, 0, 0, 32, 24, hasDataspaceHeader = true)
        assertNotNull(darkRes)
        assertTrue(darkRes!!.first < 0.10f)
        assertTrue(darkRes.second < 0.02f)

        val brightStream = buildRawScreencap(64, 48, hasDataspace = true) { _, _ -> intArrayOf(245, 248, 250, 255) }
        val brightRes = HudAutoContrast.sampleRawScreencapRoi(brightStream, 16, 12, 32, 24, hasDataspaceHeader = true)
        assertNotNull(brightRes)
        assertTrue(brightRes!!.first > 0.92f)

        val legacyChecker = buildRawScreencap(64, 48, hasDataspace = false) { x, y ->
            if (((x / 8) + (y / 8)) % 2 == 0) intArrayOf(255, 255, 255, 255) else intArrayOf(0, 0, 0, 255)
        }
        val checkerRes = HudAutoContrast.sampleRawScreencapRoi(legacyChecker, 0, 0, 64, 48, hasDataspaceHeader = false)
        assertNotNull(checkerRes)
        assertTrue(checkerRes!!.second > 0.15f)

        // Border-ring test: dark OSD scrim painted INSIDE ROI must NOT hide pure white surrounding backdrop!
        val ringStream = buildRawScreencap(120, 100, hasDataspace = true) { x, y ->
            val insideOsd = x in 30..89 && y in 30..69
            if (insideOsd) intArrayOf(10, 12, 16, 255) else intArrayOf(250, 250, 250, 255)
        }
        val ringRes = HudAutoContrast.sampleRawScreencapRoi(ringStream, 30, 30, 60, 40, hasDataspaceHeader = true)
        assertNotNull(ringRes)
        assertTrue("Expected outside white ring luminance > 0.90, got ${ringRes!!.first}", ringRes.first > 0.90f)
    }

    @Test
    fun handleActionsDockSidesHiddenTilesAndJsonRoundTrip() {
        assertEquals("click_through", HudOsdPolicy.normalizeHandleAction("click_through", "none"))
        assertEquals("drag", HudOsdPolicy.normalizeHandleAction("drag", "none", allowDrag = true))
        assertEquals("none", HudOsdPolicy.normalizeHandleAction("drag", "none", allowDrag = false))
        assertEquals("none", HudOsdPolicy.normalizeHandleAction("evil_action", "none"))

        assertFalse(HudOsdPolicy.resolveEffectiveDockRight(true, "left"))
        assertTrue(HudOsdPolicy.resolveEffectiveDockRight(false, "right"))
        assertTrue(HudOsdPolicy.resolveEffectiveDockRight(true, "global"))

        var csv = ""
        listOf("shot", "record", "ram", "pin", "autoskip", "focus").forEach {
            csv = HudOsdPolicy.toggleHiddenTile(csv, it)
        }
        // Must always leave at least 1 quick tile visible
        assertTrue(HudOsdPolicy.parseHiddenTiles(csv).size == HudOsdPolicy.DRAWER_QUICK_TILES.size - 1)

        val original = HudOsdConfig(
            handleSingleTapAction = "osd",
            handleDoubleTapAction = "click_through",
            handleLongPressAction = "snap",
            handleSwipeInAction = "focus",
            handleFreeFloat = true,
            handleLocked = true,
            handleHideOnIme = false,
            handleDockSide = "right",
            drawerBgOpacityPct = 75,
            drawerHiddenTilesCsv = "autoskip,record",
            osdAutoContrastMode = HudAutoContrast.MODE_SAMPLE_ROOT
        )
        val restored = HudOsdPolicy.fromJson(JSONObject(HudOsdPolicy.toJson(original).toString()))
        assertEquals("osd", restored.handleSingleTapAction)
        assertEquals("click_through", restored.handleDoubleTapAction)
        assertEquals("snap", restored.handleLongPressAction)
        assertEquals("focus", restored.handleSwipeInAction)
        assertTrue(restored.handleFreeFloat)
        assertTrue(restored.handleLocked)
        assertFalse(restored.handleHideOnIme)
        assertEquals("right", restored.handleDockSide)
        assertEquals(75, restored.drawerBgOpacityPct)
        assertEquals("autoskip,record", restored.drawerHiddenTilesCsv)
        assertEquals(HudAutoContrast.MODE_SAMPLE_ROOT, restored.osdAutoContrastMode)
    }

    @Test
    fun smartPreviewCollapseDisablesAutoSlimOnUserExpandAndAvoidsBounceLoop() {
        val c = HudPreviewCollapseController(slimThresholdPx = 96, expandTopPx = 8, cooldownMs = 350L)
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)
        assertFalse(c.autoSlimSuppressed)

        // Small jitter scroll does not collapse
        assertFalse(c.onScroll(0, 40, isScrollingForward = true, isScrollingBackward = false, hasOverflow = true, nowMs = 1000L))
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)

        // Intentional downward scroll past threshold auto-slims
        assertTrue(c.onScroll(0, 120, isScrollingForward = true, isScrollingBackward = false, hasOverflow = true, nowMs = 1100L))
        assertEquals(HudPreviewCollapseMode.AUTO_SLIMMED, c.mode)

        // Layout shrink bounce to top while NOT scrolling backward inside cooldown must NOT re-expand!
        assertFalse(c.onScroll(0, 0, isScrollingForward = false, isScrollingBackward = false, hasOverflow = false, nowMs = 1200L))
        assertFalse(c.onScroll(0, 0, isScrollingForward = false, isScrollingBackward = false, hasOverflow = false, nowMs = 2000L))
        assertEquals(HudPreviewCollapseMode.AUTO_SLIMMED, c.mode)

        // User intentionally taps "Buka" -> expands AND turns OFF auto-collapse!
        assertTrue(c.onUserExpand(nowMs = 2100L))
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)
        assertTrue(c.autoSlimSuppressed)

        // Subsequent downward scrolls do NOT auto-collapse again
        assertFalse(c.onScroll(2, 240, isScrollingForward = true, isScrollingBackward = false, hasOverflow = true, nowMs = 3000L))
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)

        // Switching tabs preserves `autoSlimSuppressed`
        c.onTabChanged(nowMs = 3500L)
        assertTrue(c.autoSlimSuppressed)
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)

        // Re-enabling auto-slim restores scroll collapse
        c.onReenableAutoSlim(nowMs = 4000L)
        assertFalse(c.autoSlimSuppressed)
        assertTrue(c.onScroll(1, 140, isScrollingForward = true, isScrollingBackward = false, hasOverflow = true, nowMs = 4500L))
        assertEquals(HudPreviewCollapseMode.AUTO_SLIMMED, c.mode)

        // Tab switch gently re-expands an auto-slimmed preview
        c.onTabChanged(nowMs = 5000L)
        assertEquals(HudPreviewCollapseMode.EXPANDED, c.mode)

        // Manual fold is respected across scrolls and tab switches
        c.onUserFold(nowMs = 5500L)
        assertEquals(HudPreviewCollapseMode.MANUAL_FOLDED, c.mode)
        assertFalse(c.onScroll(0, 0, isScrollingForward = false, isScrollingBackward = true, hasOverflow = true, nowMs = 6000L))
        c.onTabChanged(nowMs = 6500L)
        assertEquals(HudPreviewCollapseMode.MANUAL_FOLDED, c.mode)
    }

    @Test
    fun previewZoomMathClampsPanAndAutoFocusesOsd() {
        assertEquals(1.0f, HudPreviewZoomMath.stepZoom(1.0f, -0.25f), 0.001f)
        assertEquals(1.25f, HudPreviewZoomMath.stepZoom(1.0f, 0.25f), 0.001f)
        assertEquals(3.0f, HudPreviewZoomMath.stepZoom(2.9f, 0.25f), 0.001f)

        val zeroPan = HudPreviewZoomMath.clampPan(50f, -50f, 1.0f, 100f, 200f)
        assertEquals(0f, zeroPan.first, 0.001f)
        assertEquals(0f, zeroPan.second, 0.001f)

        val clamped = HudPreviewZoomMath.clampPan(999f, -999f, 2.0f, 100f, 200f)
        assertEquals(50f, clamped.first, 0.001f)
        assertEquals(-100f, clamped.second, 0.001f)

        // Top-left OSD should auto-focus toward positive translation (shifting top-left into center)
        val focus = HudPreviewZoomMath.autoFocusPan(0.0f, 0.0f, isPortrait = true, zoom = 2.0f, stageW = 104f, stageH = 224f)
        assertTrue(focus.first > 0f)
        assertTrue(focus.second > 0f)
    }
}
