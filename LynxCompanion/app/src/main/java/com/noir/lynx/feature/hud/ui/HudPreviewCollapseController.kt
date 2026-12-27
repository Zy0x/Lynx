package com.noir.lynx.feature.hud.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Smart preview collapse modes for portrait OSD Studio (Paket C).
 * Pure Kotlin state machine — unit tested in `HudOsdStudioV3Test`.
 */
internal enum class HudPreviewCollapseMode {
    EXPANDED,
    AUTO_SLIMMED,
    MANUAL_FOLDED
}

/**
 * Intelligent, anti-rigid auto-slim controller for the pinned portrait preview:
 * - Auto-slims when user actively scrolls downward past threshold.
 * - Uses directional hysteresis + cooldown so shrinking the preview never causes a layout-bounce loop.
 * - When the user deliberately taps "Buka" / expands an auto-slimmed preview, auto-collapse is disabled
 *   (`autoSlimSuppressed = true`) until the user explicitly chooses to re-enable it.
 * - Respects `MANUAL_FOLDED` across tab switches.
 */
internal class HudPreviewCollapseController(
    initialMode: HudPreviewCollapseMode = HudPreviewCollapseMode.EXPANDED,
    initialAutoSlimSuppressed: Boolean = false,
    private val slimThresholdPx: Int = 96,
    private val expandTopPx: Int = 8,
    private val cooldownMs: Long = 350L
) {
    var mode: HudPreviewCollapseMode = initialMode
        private set

    var autoSlimSuppressed: Boolean = initialAutoSlimSuppressed
        private set

    private var lastTransitionMs: Long = Long.MIN_VALUE / 4

    fun onScroll(
        firstVisibleIndex: Int,
        firstVisibleOffsetPx: Int,
        isScrollingForward: Boolean,
        isScrollingBackward: Boolean,
        hasOverflow: Boolean,
        nowMs: Long
    ): Boolean {
        if (mode == HudPreviewCollapseMode.MANUAL_FOLDED) return false
        if (nowMs - lastTransitionMs < cooldownMs) return false

        val pastSlimThreshold = firstVisibleIndex > 0 || firstVisibleOffsetPx >= slimThresholdPx
        val atTop = firstVisibleIndex == 0 && firstVisibleOffsetPx <= expandTopPx

        if (mode == HudPreviewCollapseMode.EXPANDED &&
            !autoSlimSuppressed &&
            hasOverflow &&
            isScrollingForward &&
            pastSlimThreshold
        ) {
            mode = HudPreviewCollapseMode.AUTO_SLIMMED
            lastTransitionMs = nowMs
            return true
        }

        if (mode == HudPreviewCollapseMode.AUTO_SLIMMED &&
            isScrollingBackward &&
            atTop
        ) {
            mode = HudPreviewCollapseMode.EXPANDED
            lastTransitionMs = nowMs
            return true
        }

        return false
    }

    /**
     * User intentionally tapped "Buka pratinjau" / expand.
     * Expands immediately AND turns off auto-collapse so the preview stays visible while tuning.
     * Returns `true` if auto-collapse was newly suppressed (caller may show a subtle snackbar).
     */
    fun onUserExpand(nowMs: Long): Boolean {
        val wasAutoSlimmed = mode == HudPreviewCollapseMode.AUTO_SLIMMED
        val newlySuppressed = !autoSlimSuppressed && (wasAutoSlimmed || mode == HudPreviewCollapseMode.MANUAL_FOLDED)
        mode = HudPreviewCollapseMode.EXPANDED
        autoSlimSuppressed = true
        lastTransitionMs = nowMs
        return newlySuppressed
    }

    /** User intentionally tapped "Lipat". */
    fun onUserFold(nowMs: Long) {
        mode = HudPreviewCollapseMode.MANUAL_FOLDED
        lastTransitionMs = nowMs
    }

    /** Re-enables automatic collapse on scroll (optional 1-tap toggle or snackbar action). */
    fun onReenableAutoSlim(nowMs: Long) {
        autoSlimSuppressed = false
        lastTransitionMs = nowMs
    }

    /**
     * On tab switch: re-expand only if it was temporarily auto-slimmed;
     * keep `MANUAL_FOLDED` and `autoSlimSuppressed` intact so user choices are never overwritten.
     */
    fun onTabChanged(nowMs: Long) {
        if (mode == HudPreviewCollapseMode.AUTO_SLIMMED) {
            mode = HudPreviewCollapseMode.EXPANDED
            lastTransitionMs = nowMs
        }
    }
}

/**
 * Pure zoom/pan math shared by inline preview & fullscreen inspect modal.
 */
internal object HudPreviewZoomMath {
    const val MIN_ZOOM = 1.0f
    const val MAX_ZOOM = 3.0f
    const val ZOOM_STEP = 0.25f

    fun snapZoom(raw: Float): Float {
        val clamped = raw.coerceIn(MIN_ZOOM, MAX_ZOOM)
        return ((clamped / 0.05f).roundToInt() * 0.05f).coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun stepZoom(current: Float, delta: Float): Float {
        val target = ((current + delta) / ZOOM_STEP).roundToInt() * ZOOM_STEP
        return target.coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun clampPan(panX: Float, panY: Float, zoom: Float, stageW: Float, stageH: Float): Pair<Float, Float> {
        if (zoom <= 1.001f || stageW <= 0f || stageH <= 0f) return 0f to 0f
        val maxX = ((stageW * (zoom - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((stageH * (zoom - 1f)) / 2f).coerceAtLeast(0f)
        return panX.coerceIn(-maxX, maxX) to panY.coerceIn(-maxY, maxY)
    }

    /**
     * Centers zoomed view near the current OSD position (instead of zooming onto empty sky/center).
     */
    fun autoFocusPan(
        osdPosXFrac: Float,
        osdPosYFrac: Float,
        isPortrait: Boolean,
        zoom: Float,
        stageW: Float,
        stageH: Float
    ): Pair<Float, Float> {
        if (zoom <= 1.001f || stageW <= 0f || stageH <= 0f) return 0f to 0f
        val fx = (osdPosXFrac.coerceIn(0f, 1f) * (if (isPortrait) 0.42f else 0.72f) + 0.14f).coerceIn(0f, 1f)
        val fy = (osdPosYFrac.coerceIn(0f, 1f) * (if (isPortrait) 0.56f else 0.50f) + 0.12f).coerceIn(0f, 1f)
        val rawX = (0.5f - fx) * stageW * zoom
        val rawY = (0.5f - fy) * stageH * zoom
        return clampPan(rawX, rawY, zoom, stageW, stageH)
    }

    fun isNearDefault(value: Float, default: Float, step: Float): Boolean =
        abs(value - default) < step * 0.45f
}

/**
 * Coordinates horizontal gesture ownership inside `HudOsdStudioScreen`'s `HorizontalPager`.
 * Calling `acquire()` immediately disables horizontal tab swiping (vertical scroll stays active!)
 * until the returned release handle is invoked on UP/CANCEL/dispose.
 */
internal interface OsdPagerSwipeGuard {
    fun acquire(): () -> Unit
}

internal val LocalOsdPagerSwipeGuard = staticCompositionLocalOf<OsdPagerSwipeGuard?> { null }
