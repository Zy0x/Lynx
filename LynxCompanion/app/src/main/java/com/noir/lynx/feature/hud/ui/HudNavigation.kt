package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text

internal val HudPage.label: Int
    get() = when (this) {
        HudPage.Summary -> R.string.hud_summary
        HudPage.Details -> R.string.hud_monitor
        HudPage.Lab -> R.string.hud_nav_boost
        HudPage.Tools -> R.string.hud_tools
    }

internal val HudPage.icon: ImageVector
    get() = when (this) {
        HudPage.Summary -> Icons.Default.Speed
        HudPage.Details -> Icons.AutoMirrored.Filled.ShowChart
        HudPage.Lab -> Icons.Default.SportsEsports
        HudPage.Tools -> Icons.Default.Tune
    }

private fun HudPage.hasActiveIndicator(boostActive: Boolean, toolsActive: Boolean): Boolean = when (this) {
    HudPage.Lab -> boostActive
    HudPage.Tools -> toolsActive
    else -> false
}

/** A horizontally scrollable fallback keeps every destination one tap away on small windows. */
@Composable
internal fun HudTopTabBar(
    selected: HudPage,
    onSelect: (HudPage) -> Unit,
    modifier: Modifier = Modifier,
    boostActive: Boolean = false,
    toolsActive: Boolean = false
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HudPage.values().forEach { page ->
            val active = selected == page
            val hasDot = page.hasActiveIndicator(boostActive, toolsActive)
            Box(
                Modifier
                    .widthIn(min = 72.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) HudCyan.copy(alpha = 0.13f) else HudCard)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(page) })
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                if (hasDot) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(HudCyan)
                    )
                }
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                ) {
                    Icon(page.icon, null, tint = if (active) HudCyan else HudMuted, modifier = Modifier.size(18.dp))
                    Text(
                        text = hudString(page.label),
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) Color.White else HudMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun HudNavigationRail(
    selected: HudPage,
    width: Float,
    onSelect: (HudPage) -> Unit,
    modifier: Modifier = Modifier,
    dockRight: Boolean = false,
    boostActive: Boolean = false,
    toolsActive: Boolean = false
) {
    Column(
        modifier
            .width(width.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HudPage.values().forEach { page ->
            val active = selected == page
            val hasDot = page.hasActiveIndicator(boostActive, toolsActive)
            val title = hudString(page.label)
            val tint by animateColorAsState(if (active) HudCyan else HudMuted, tween(180), label = title)
            val background by animateColorAsState(
                if (active) HudCyan.copy(alpha = 0.13f) else Color.Transparent,
                tween(180),
                label = title
            )
            Surface(
                color = background,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (active) HudCyan.copy(alpha = 0.32f) else Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(active, role = Role.Tab, onClick = { onSelect(page) })
            ) {
                Box {
                    Box(
                        Modifier
                            .align(if (dockRight) Alignment.CenterEnd else Alignment.CenterStart)
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (active) HudCyan else Color.Transparent)
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(page.icon, null, tint = tint, modifier = Modifier.size(20.dp))
                            if (hasDot) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 4.dp, y = (-2).dp)
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(HudCyan)
                                )
                            }
                        }
                        Text(
                            text = title,
                            fontSize = 10.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) Color.White else HudMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
