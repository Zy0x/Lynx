package com.noir.lynx.feature.hud.ui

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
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
    touchNonce: Int = 0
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
    val baseAlpha = (handleOpacityPct / 100f).coerceIn(0.20f, 1.0f)
    val animatedAlpha by animateFloatAsState(
        targetValue = when {
            dragging -> 1.0f
            faded -> (baseAlpha * 0.30f).coerceAtLeast(0.14f)
            else -> baseAlpha
        },
        animationSpec = tween(220),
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
        dragging -> BorderStroke(1.8.dp, Color(0xFFD0BCFF))
        locked -> BorderStroke(1.dp, Color(0x88E9BB6A))
        else -> BorderStroke(1.dp, barColor.copy(alpha = 0.30f))
    }

    Box(
        modifier = modifier
            .width(48.dp)
            .height(outerH.coerceAtLeast(64.dp))
            .graphicsLayer { alpha = animatedAlpha },
        contentAlignment = when {
            freeFloat -> Alignment.Center
            dockRight -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
    ) {
        Surface(
            shape = tabShape,
            color = if (dragging) Color(0xCC1E1A2B) else HudHandleSurface,
            border = borderStroke,
            shadowElevation = 0.dp,
            modifier = Modifier
                .width(outerW)
                .height(outerH)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(innerW)
                        .height(innerH)
                        .clip(CircleShape)
                        .background(if (dragging) Color(0xFFD0BCFF) else barColor.copy(alpha = 0.92f))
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
