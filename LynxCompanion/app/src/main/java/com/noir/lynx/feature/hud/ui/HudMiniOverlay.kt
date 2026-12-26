package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.data.*
import kotlin.math.min

/** Google Play Games Sidekick semi-oval translucent edge handle tab with elegant white pill. */
@Composable
internal fun SidekickEdgeTab(dockRight: Boolean, modifier: Modifier = Modifier) {
    val tabShape = if (dockRight) {
        RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 0.dp, bottomEnd = 0.dp)
    } else {
        RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp, topStart = 0.dp, bottomStart = 0.dp)
    }

    Box(
        modifier = modifier
            .width(48.dp)
            .height(72.dp),
        contentAlignment = if (dockRight) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = tabShape,
            color = HudHandleSurface,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            shadowElevation = 0.dp,
            modifier = Modifier
                .width(15.dp)
                .height(54.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.90f))
                )
            }
        }
    }
}

/**
 * Collapsed sidebar handle only. Pinned RTSS telemetry is now hosted in the dedicated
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
