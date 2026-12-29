package com.noir.lynx.designsystem.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.BgSurfaceLow
import com.noir.lynx.designsystem.theme.BgSurfaceHighest
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextPrimary
import com.noir.lynx.designsystem.theme.TextSecondary

data class LynxTabItem(
    val label: String,
    val icon: ImageVector? = null,
    val badge: String? = null
)

/**
 * LynxSegmentedTabRow — Single Material Design 3 segmented tab bar for all subscreens.
 * Enforces >= 48.dp touch height, WCAG AA inactive label contrast, and responsive scrolling
 * when 4+ tabs cannot fit cleanly in equal columns (e.g., 360dp portrait or enlarged font scales).
 */
@Composable
fun LynxSegmentedTabRow(
    tabs: List<LynxTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        val useScrollable = (tabs.size >= 5 && maxWidth < 500.dp) || (tabs.size >= 4 && maxWidth < 400.dp)
        val tabScrollState = rememberScrollState()
        LaunchedEffect(selectedIndex, useScrollable, tabs.size) {
            if (useScrollable && tabs.size > 1 && tabScrollState.maxValue > 0) {
                val fraction = selectedIndex.toFloat() / (tabs.size - 1).toFloat()
                tabScrollState.animateScrollTo((tabScrollState.maxValue * fraction).toInt())
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = BgSurfaceLow,
            border = BorderStroke(0.8.dp, BorderSubtle)
        ) {
            val rowModifier = if (useScrollable) {
                Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe()
                    .horizontalScroll(tabScrollState)
                    .padding(4.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            }

            Row(
                modifier = rowModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = selectedIndex == index
                    val bgColor by animateColorAsState(
                        targetValue = if (isSelected) BgSurfaceHighest else Color.Transparent,
                        animationSpec = tween(180),
                        label = "tab_bg_$index"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) TextPrimary else TextSecondary,
                        animationSpec = tween(180),
                        label = "tab_fg_$index"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) accentColor else TextSecondary,
                        animationSpec = tween(180),
                        label = "tab_ic_$index"
                    )

                    val itemModifier = (if (useScrollable) {
                        Modifier.defaultMinSize(minWidth = 88.dp)
                    } else {
                        Modifier.weight(1f)
                    })
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                }
                            }
                        )

                    Surface(
                        modifier = itemModifier,
                        shape = RoundedCornerShape(10.dp),
                        color = bgColor,
                        border = if (isSelected) {
                            BorderStroke(
                                0.8.dp,
                                Brush.verticalGradient(
                                    listOf(accentColor.copy(alpha = 0.55f), accentColor.copy(alpha = 0.16f))
                                )
                            )
                        } else null
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (tab.icon != null) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = tab.label,
                                color = contentColor,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false
                            )
                            if (!tab.badge.isNullOrBlank()) {
                                Spacer(Modifier.width(5.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tab.badge,
                                        color = if (isSelected) accentColor else TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
