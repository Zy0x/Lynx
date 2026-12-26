package com.noir.lynx.designsystem.theme

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

/**
 * DPI-independent density normalization for Lynx Companion.
 *
 * When a user changes Android's "Smallest width (DPI)" or "Display size" in Developer Options,
 * raw `DisplayMetrics.density` shifts dramatically (causing cramped overflows at high DPI or
 * microscopic sparse layouts at low DPI). This scaler anchors Compose `LocalDensity` to the
 * physical pixel dimensions of the display (immune to `wm density` overrides) while keeping
 * genuine tablets/foldables roomy and respecting split-screen/multi-window panes.
 */
object LynxDisplayScale {
    private const val PREFS_NAME = "lynx_app_preferences"
    private const val KEY_SCALE_MODE = "display_scale_mode"

    const val MODE_STABILIZED = "stabilized"
    const val MODE_COMPACT = "compact"
    const val MODE_LARGE = "large"
    const val MODE_SYSTEM = "system"

    // Material 3 / Pixel standard logical phone short-side baseline (1080px -> ~420dpi, 720px -> ~280dpi, 1440px -> ~560dpi)
    private const val PHONE_REF_SHORT_SIDE_DP = 411.43f
    private const val TABLET_REF_SHORT_SIDE_DP = 680f
    private const val LARGE_TABLET_REF_SHORT_SIDE_DP = 800f

    private const val COMPACT_FACTOR = 0.92f
    private const val LARGE_FACTOR = 1.08f

    private const val STABILIZED_MIN_FONT_SCALE = 0.85f
    private const val STABILIZED_MAX_FONT_SCALE = 1.35f
    private const val SYSTEM_MIN_FONT_SCALE = 0.85f
    private const val SYSTEM_MAX_FONT_SCALE = 1.50f

    private const val PHONE_MIN_SAFE_LOGICAL_WIDTH_DP = 360f
    private const val PHONE_MAX_SAFE_LOGICAL_WIDTH_DP = 480f

    private val _modeFlow = MutableStateFlow(MODE_STABILIZED)
    val modeFlow: StateFlow<String> = _modeFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun normalizeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
        MODE_COMPACT -> MODE_COMPACT
        MODE_LARGE -> MODE_LARGE
        MODE_SYSTEM -> MODE_SYSTEM
        else -> MODE_STABILIZED
    }

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val saved = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SCALE_MODE, MODE_STABILIZED)
            _modeFlow.value = normalizeMode(saved)
            initialized = true
        }
    }

    fun getMode(context: Context): String {
        ensureLoaded(context)
        return _modeFlow.value
    }

    fun setMode(context: Context, mode: String) {
        val normalized = normalizeMode(mode)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SCALE_MODE, normalized)
            .apply()
        initialized = true
        _modeFlow.value = normalized
    }

    /**
     * Reads active window pixel bounds (respects split-screen/freeform panes while stabilizing DPI).
     */
    private fun readFullDisplayPixels(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching { wm.currentWindowMetrics.bounds }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
    }

    /**
     * Computes a DPI-resilient [Density] from physical screen pixels and the selected mode.
     */
    fun computeDensity(
        context: Context,
        systemDensity: Density,
        mode: String = getMode(context)
    ): Density {
        val (widthPx, heightPx) = readFullDisplayPixels(context)
        val shortSidePx = min(widthPx, heightPx).toFloat()
        val longSidePx = max(widthPx, heightPx).toFloat()
        val aspectRatio = longSidePx / shortSidePx.coerceAtLeast(1f)

        val isTabletLike = shortSidePx >= 1400f && aspectRatio < 1.55f
        val isLargeTablet = shortSidePx >= 1800f && aspectRatio < 1.55f

        val refShortSideDp = when {
            isLargeTablet -> LARGE_TABLET_REF_SHORT_SIDE_DP
            isTabletLike -> TABLET_REF_SHORT_SIDE_DP
            else -> PHONE_REF_SHORT_SIDE_DP
        }

        val stabilizedDensity = (shortSidePx / refShortSideDp).coerceIn(1.0f, 4.5f)
        val baseDensity = systemDensity.density.coerceAtLeast(0.75f)
        val rawFontScale = systemDensity.fontScale.coerceAtLeast(0.75f)

        return when (normalizeMode(mode)) {
            MODE_SYSTEM -> {
                // Honor system DPI, but clamp extreme phone overrides so layouts never shatter.
                val clampedDensity = if (!isTabletLike) {
                    val minDensity = shortSidePx / PHONE_MAX_SAFE_LOGICAL_WIDTH_DP
                    val maxDensity = shortSidePx / PHONE_MIN_SAFE_LOGICAL_WIDTH_DP
                    baseDensity.coerceIn(min(minDensity, maxDensity), max(minDensity, maxDensity))
                } else {
                    baseDensity
                }
                Density(
                    density = clampedDensity.coerceIn(1.0f, 4.5f),
                    fontScale = rawFontScale.coerceIn(SYSTEM_MIN_FONT_SCALE, SYSTEM_MAX_FONT_SCALE)
                )
            }
            MODE_COMPACT -> Density(
                density = (stabilizedDensity * COMPACT_FACTOR).coerceIn(1.0f, 4.5f),
                fontScale = rawFontScale.coerceIn(STABILIZED_MIN_FONT_SCALE, STABILIZED_MAX_FONT_SCALE)
            )
            MODE_LARGE -> Density(
                density = (stabilizedDensity * LARGE_FACTOR).coerceIn(1.0f, 4.5f),
                fontScale = rawFontScale.coerceIn(STABILIZED_MIN_FONT_SCALE, STABILIZED_MAX_FONT_SCALE)
            )
            else -> Density(
                density = stabilizedDensity,
                fontScale = rawFontScale.coerceIn(STABILIZED_MIN_FONT_SCALE, STABILIZED_MAX_FONT_SCALE)
            )
        }
    }
}

@Composable
fun rememberLynxNormalizedDensity(): Density {
    val context = LocalContext.current
    val systemDensity = LocalDensity.current
    // Re-evaluate automatically if Android Configuration changes (rotation, multi-window, DPI change).
    val configuration = LocalConfiguration.current
    LynxDisplayScale.ensureLoaded(context)
    val scaleMode by LynxDisplayScale.modeFlow.collectAsState()

    return remember(
        context,
        scaleMode,
        systemDensity.density,
        systemDensity.fontScale,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.densityDpi,
        configuration.orientation
    ) {
        LynxDisplayScale.computeDensity(
            context = context,
            systemDensity = systemDensity,
            mode = scaleMode
        )
    }
}
