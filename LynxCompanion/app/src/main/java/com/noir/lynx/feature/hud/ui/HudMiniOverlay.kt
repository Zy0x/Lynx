package com.noir.lynx.feature.hud.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.addins.HudGlowPulseEvent
import com.noir.lynx.feature.hud.addins.glowPatternAlpha
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay
import kotlin.math.min

/** Customizable semi-oval translucent edge handle tab (or floating pill) with optional auto-fade. */
@Composable
internal fun SidekickEdgeTab(
    dockRight: Boolean,
    modifier: Modifier = Modifier,
    handleWidthDp: Int = 5,
    handleLengthDp: Int = 56,
    handleOpacityPct: Int = 85,
    handleColorHex: String = "#FFFFFF",
    handleFadeSec: Int = 0,
    freeFloat: Boolean = false,
    dragging: Boolean = false,
    locked: Boolean = false,
    touchNonce: Int = 0,
    glowPulse: HudGlowPulseEvent? = null
) {
    val tabShape = when {
        freeFloat -> RoundedCornerShape(18.dp)
        dockRight -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 0.dp, bottomEnd = 0.dp)
        else -> RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp, topStart = 0.dp, bottomStart = 0.dp)
    }
    var faded by remember { mutableStateOf(false) }
    LaunchedEffect(handleFadeSec, touchNonce, dragging) {
        faded = false
        if (handleFadeSec > 0 && !dragging) {
            delay(handleFadeSec * 1000L)
            faded = true
        }
    }
    // Live Sidebar Glow strictly animates the pill itself using wall-clock frames (ignores animator_duration_scale).
    var glowStrength by remember { mutableFloatStateOf(0f) }
    var glowSweep by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(glowPulse?.nonce) {
        val ev = glowPulse ?: run {
            glowStrength = 0f
            glowSweep = 0f
            return@LaunchedEffect
        }
        val durMs = ev.durationMs.coerceIn(500L, 4000L)
        val elapsedAlreadyMs = if (ev.emittedAtUptimeMs > 0L) {
            (SystemClock.uptimeMillis() - ev.emittedAtUptimeMs).coerceAtLeast(0L)
        } else 0L
        if (elapsedAlreadyMs >= durMs) {
            glowStrength = 0f
            glowSweep = 0f
            return@LaunchedEffect
        }
        val durNs = durMs * 1_000_000L
        val peak = when (ev.intensity) { 0 -> 0.65f; 2 -> 1.0f; else -> 0.85f }
        val startNs = withFrameNanos { it } - (elapsedAlreadyMs * 1_000_000L)
        while (true) {
            val nowNs = withFrameNanos { it }
            val p = ((nowNs - startNs).toFloat() / durNs.toFloat()).coerceIn(0f, 1f)
            glowStrength = glowPatternAlpha(ev.pattern, p) * peak
            glowSweep = if (ev.pattern == "sweep") -1f + 2f * p else 0f
            if (p >= 1f) break
        }
        glowStrength = 0f
        glowSweep = 0f
    }
    val g = glowStrength
    val activePulse = glowPulse
    val glowActive = g > 0.01f && activePulse != null
    val glowColor = if (activePulse != null) Color(activePulse.argb) else Color.Transparent
    val baseAlpha = (handleOpacityPct / 100f).coerceIn(0.20f, 1.0f)
    val animatedAlpha by animateFloatAsState(
        targetValue = when {
            dragging || glowActive -> 1.0f
            faded -> (baseAlpha * 0.30f).coerceAtLeast(0.14f)
            else -> baseAlpha
        },
        animationSpec = tween(if (glowActive) 120 else 220),
        label = "edgeHandleAlpha"
    )
    val barColor = remember(handleColorHex) {
        Color(HudOsdPolicy.parseHexColorArgb(handleColorHex, 0xFFFFFFFFL))
    }
    val outerW = (handleWidthDp.coerceIn(3, 10) + if (freeFloat) 14 else 10).dp
    val outerH = handleLengthDp.coerceIn(36, 120).dp
    val innerW = (handleWidthDp.toFloat() * 0.52f).coerceIn(2f, 5.5f).dp
    val innerH = (outerH.value * 0.42f).coerceIn(14f, 52f).dp
    val borderStroke = when {
        activePulse != null && g > 0.01f -> BorderStroke((1.2f + (activePulse.thickness * 0.6f) * g).dp, glowColor.copy(alpha = (0.35f + 0.65f * g).coerceIn(0f, 1f)))
        dragging -> BorderStroke(1.8.dp, Color(0xFFD0BCFF))
        locked -> BorderStroke(1.dp, Color(0x88E9BB6A))
        else -> BorderStroke(1.dp, barColor.copy(alpha = 0.30f))
    }
    val pillBg = when {
        glowActive -> glowColor.copy(alpha = (0.28f * g).coerceIn(0f, 0.42f))
        dragging -> Color(0xCC1E1A2B)
        else -> HudHandleSurface
    }
    val coreBg = when {
        glowActive -> glowColor.copy(alpha = (0.85f + 0.15f * g).coerceIn(0f, 1f))
        dragging -> Color(0xFFD0BCFF)
        else -> barColor.copy(alpha = 0.92f)
    }
    val sweepOffsetDp = if (activePulse != null && g > 0.01f && activePulse.pattern == "sweep") {
        (glowSweep * (outerH.value * 0.24f)).dp
    } else 0.dp

    val pillAlign = when {
        freeFloat -> Alignment.Center
        dockRight -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
    val haloW = outerW + (10 + (activePulse?.thickness ?: 1) * 3).dp
    val haloH = outerH + (4 + (activePulse?.thickness ?: 1) * 4).dp

    Box(
        modifier = modifier
            .width(48.dp)
            .height((outerH + 12.dp).coerceAtLeast(64.dp))
            .graphicsLayer { alpha = animatedAlpha },
        contentAlignment = pillAlign
    ) {
        if (glowActive) {
            // Pill-hugging halo strictly around the sidebar icon itself (no screen-edge strip).
            Box(
                modifier = Modifier
                    .width(haloW)
                    .height(haloH)
                    .clip(tabShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = (0.50f * g).coerceIn(0f, 0.58f)),
                                glowColor.copy(alpha = (0.18f * g).coerceIn(0f, 0.25f)),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        Surface(
            shape = tabShape,
            color = pillBg,
            border = borderStroke,
            shadowElevation = 0.dp,
            modifier = Modifier
                .width(outerW)
                .height(outerH)
                .graphicsLayer {
                    val s = if (glowActive) 1f + 0.08f * g else 1f
                    scaleX = s
                    scaleY = s
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .offset(y = sweepOffsetDp)
                        .width(innerW)
                        .height(innerH)
                        .clip(CircleShape)
                        .background(coreBg)
                )
            }
        }
    }
}

/**
 * Collapsed sidebar handle only. Pinned RTSS telemetry is hosted in the dedicated
 * click-through `HudRtssOsdWindow` overlay so the edge handle never collides with metrics.
 */
@Composable
internal fun HudMiniOverlay(
    snapshot: HudSnapshot, prefs: HudPreferences, viewport: HudViewport,
    onOpen: () -> Unit, dockRight: Boolean = false
) {
    val description = hudString(R.string.hud_open)
    Box(
        modifier = Modifier
            .heightIn(min = min(72f, viewport.heightDp).dp)
            .semantics { contentDescription = description },
        contentAlignment = if (dockRight) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        SidekickEdgeTab(dockRight = dockRight, modifier = Modifier.clickable(onClick = onOpen))
    }
}
