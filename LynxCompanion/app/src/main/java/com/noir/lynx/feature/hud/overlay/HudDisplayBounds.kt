package com.noir.lynx.feature.hud.overlay

import android.content.res.Resources
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsets
import android.view.WindowManager

internal data class HudPanelBounds(val left: Int, val rightInset: Int, val top: Int, val width: Int, val height: Int)

@Suppress("DEPRECATION")
internal fun readHudPanelBounds(windows: WindowManager, root: WindowInsets?): HudPanelBounds {
    if (Build.VERSION.SDK_INT >= 30) {
        val metrics = windows.currentWindowMetrics
        val inset = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return HudPanelBounds(inset.left, inset.right, inset.top,
            metrics.bounds.width() - inset.left - inset.right, metrics.bounds.height() - inset.top - inset.bottom)
    }
    val dm = DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }
    val left = root?.stableInsetLeft ?: 0; val right = root?.stableInsetRight ?: 0
    val top = root?.stableInsetTop ?: 0; val bottom = root?.stableInsetBottom ?: 0
    return HudPanelBounds(left, right, top, dm.widthPixels - left - right, dm.heightPixels - top - bottom)
}

@Suppress("DEPRECATION")
internal fun readHudBadgeBounds(windows: WindowManager, root: WindowInsets?): HudBadgeBounds {
    if (Build.VERSION.SDK_INT >= 30) {
        val metrics = windows.currentWindowMetrics
        val width = metrics.bounds.width()
        val height = metrics.bounds.height()
        val inset = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        val cutouts = metrics.windowInsets.displayCutout?.boundingRects?.map {
            HudScreenRect(it.left, it.top, it.right, it.bottom)
        }.orEmpty()
        return HudBadgeBounds(
            frame = HudScreenRect(
                left = inset.left,
                top = inset.top,
                right = (width - inset.right).coerceAtLeast(inset.left + 1),
                bottom = (height - inset.bottom).coerceAtLeast(inset.top + 1)
            ),
            cutouts = cutouts
        )
    }

    val dm = DisplayMetrics().also { windows.defaultDisplay.getRealMetrics(it) }
    val sysRes = Resources.getSystem()
    val statusResId = sysRes.getIdentifier("status_bar_height", "dimen", "android")
    val fallbackTop = if (statusResId > 0) sysRes.getDimensionPixelSize(statusResId) else (28f * dm.density).toInt()
    val left = root?.stableInsetLeft ?: 0
    val right = root?.stableInsetRight ?: 0
    val top = root?.stableInsetTop?.takeIf { it > 0 } ?: fallbackTop
    val bottom = root?.stableInsetBottom ?: 0
    val cutouts = if (Build.VERSION.SDK_INT >= 28) {
        root?.displayCutout?.boundingRects?.map {
            HudScreenRect(it.left, it.top, it.right, it.bottom)
        }.orEmpty()
    } else emptyList()

    return HudBadgeBounds(
        frame = HudScreenRect(
            left = left,
            top = top,
            right = (dm.widthPixels - right).coerceAtLeast(left + 1),
            bottom = (dm.heightPixels - bottom).coerceAtLeast(top + 1)
        ),
        cutouts = cutouts
    )
}
