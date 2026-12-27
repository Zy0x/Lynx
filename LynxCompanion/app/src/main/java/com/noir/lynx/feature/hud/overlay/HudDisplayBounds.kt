package com.noir.lynx.feature.hud.overlay

import android.content.res.Resources
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsets
import android.view.WindowManager

internal data class HudPanelBounds(
    val left: Int,
    val rightInset: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val bottomInset: Int = 0,
    val fullWidth: Int = left + width + rightInset,
    val fullHeight: Int = top + height + bottomInset
)

/**
 * Configures overlay WindowManager.LayoutParams so floating sidebars, handles, and OSD windows
 * can render edge-to-edge into the status bar and display cutout / notch area in fullscreen.
 */
internal fun applyFullscreenOverlayWindowFlags(params: WindowManager.LayoutParams) {
    params.flags = params.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    if (Build.VERSION.SDK_INT >= 30) {
        params.setFitInsetsTypes(0)
        params.setFitInsetsIgnoringVisibility(true)
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else if (Build.VERSION.SDK_INT >= 28) {
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}

@Suppress("DEPRECATION")
internal fun readHudPanelBounds(
    windows: WindowManager,
    root: WindowInsets?,
    bypassCutout: Boolean = true,
    bypassStatusBar: Boolean = true
): HudPanelBounds {
    if (Build.VERSION.SDK_INT >= 30) {
        val metrics = windows.currentWindowMetrics
        val fullW = metrics.bounds.width().coerceAtLeast(1)
        val fullH = metrics.bounds.height().coerceAtLeast(1)
        val wi = metrics.windowInsets
        val barInset = if (bypassStatusBar) {
            null
        } else {
            // Use visible insets (not ignoring visibility) so fullscreen games drop bar margins to 0.
            wi.getInsets(WindowInsets.Type.systemBars())
        }
        val cutoutInset = if (bypassCutout) {
            null
        } else {
            wi.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout())
        }
        val left = maxOf(barInset?.left ?: 0, cutoutInset?.left ?: 0)
        val right = maxOf(barInset?.right ?: 0, cutoutInset?.right ?: 0)
        val top = maxOf(barInset?.top ?: 0, cutoutInset?.top ?: 0)
        val bottom = maxOf(barInset?.bottom ?: 0, cutoutInset?.bottom ?: 0)
        return HudPanelBounds(
            left = left,
            rightInset = right,
            top = top,
            width = (fullW - left - right).coerceAtLeast(1),
            height = (fullH - top - bottom).coerceAtLeast(1),
            bottomInset = bottom,
            fullWidth = fullW,
            fullHeight = fullH
        )
    }

    val dm = DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }
    val fullW = dm.widthPixels.coerceAtLeast(1)
    val fullH = dm.heightPixels.coerceAtLeast(1)
    val cutout = if (!bypassCutout && Build.VERSION.SDK_INT >= 28) root?.displayCutout else null
    val barLeft = if (bypassStatusBar) 0 else (root?.stableInsetLeft ?: 0)
    val barRight = if (bypassStatusBar) 0 else (root?.stableInsetRight ?: 0)
    val barTop = if (bypassStatusBar) 0 else (root?.stableInsetTop ?: 0)
    val barBottom = if (bypassStatusBar) 0 else (root?.stableInsetBottom ?: 0)
    val left = maxOf(barLeft, cutout?.safeInsetLeft ?: 0)
    val right = maxOf(barRight, cutout?.safeInsetRight ?: 0)
    val top = maxOf(barTop, cutout?.safeInsetTop ?: 0)
    val bottom = maxOf(barBottom, cutout?.safeInsetBottom ?: 0)
    return HudPanelBounds(
        left = left,
        rightInset = right,
        top = top,
        width = (fullW - left - right).coerceAtLeast(1),
        height = (fullH - top - bottom).coerceAtLeast(1),
        bottomInset = bottom,
        fullWidth = fullW,
        fullHeight = fullH
    )
}

@Suppress("DEPRECATION")
internal fun readHudBadgeBounds(
    windows: WindowManager,
    root: WindowInsets?,
    bypassCutout: Boolean = true,
    bypassStatusBar: Boolean = true
): HudBadgeBounds {
    if (Build.VERSION.SDK_INT >= 30) {
        val metrics = windows.currentWindowMetrics
        val width = metrics.bounds.width().coerceAtLeast(1)
        val height = metrics.bounds.height().coerceAtLeast(1)
        val wi = metrics.windowInsets
        val barInset = if (bypassStatusBar) null else wi.getInsets(WindowInsets.Type.systemBars())
        val left = barInset?.left ?: 0
        val top = barInset?.top ?: 0
        val right = (width - (barInset?.right ?: 0)).coerceAtLeast(left + 1)
        val bottom = (height - (barInset?.bottom ?: 0)).coerceAtLeast(top + 1)
        val cutouts = if (bypassCutout) {
            emptyList()
        } else {
            wi.displayCutout?.boundingRects?.map {
                HudScreenRect(it.left, it.top, it.right, it.bottom)
            }.orEmpty()
        }
        return HudBadgeBounds(
            frame = HudScreenRect(left = left, top = top, right = right, bottom = bottom),
            cutouts = cutouts
        )
    }

    val dm = DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }
    val width = dm.widthPixels.coerceAtLeast(1)
    val height = dm.heightPixels.coerceAtLeast(1)
    val sysRes = Resources.getSystem()
    val statusResId = sysRes.getIdentifier("status_bar_height", "dimen", "android")
    val fallbackTop = if (statusResId > 0) sysRes.getDimensionPixelSize(statusResId) else (28f * dm.density).toInt()
    val left = if (bypassStatusBar) 0 else (root?.stableInsetLeft ?: 0)
    val rightInset = if (bypassStatusBar) 0 else (root?.stableInsetRight ?: 0)
    val top = if (bypassStatusBar) 0 else (root?.stableInsetTop?.takeIf { it > 0 } ?: fallbackTop)
    val bottomInset = if (bypassStatusBar) 0 else (root?.stableInsetBottom ?: 0)
    val cutouts = if (!bypassCutout && Build.VERSION.SDK_INT >= 28) {
        root?.displayCutout?.boundingRects?.map {
            HudScreenRect(it.left, it.top, it.right, it.bottom)
        }.orEmpty()
    } else emptyList()

    return HudBadgeBounds(
        frame = HudScreenRect(
            left = left,
            top = top,
            right = (width - rightInset).coerceAtLeast(left + 1),
            bottom = (height - bottomInset).coerceAtLeast(top + 1)
        ),
        cutouts = cutouts
    )
}
