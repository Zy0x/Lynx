package com.noir.lynx.service

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxRepository

@Composable
fun FloatingHudContent(
    telemetry: LynxRepository.FloatingHudTelemetry,
    activeStyle: Int = 1,
    onSelectMode: (Int) -> Unit,
    onSelectStyle: (Int) -> Unit,
    onClose: () -> Unit,
    onProfileSelect: (String) -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    var showQuickMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .wrapContentSize()
            .widthIn(max = 416.dp)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Active Classic HUD Style (1-6) directly without redundant stacked top header bar
        when (activeStyle) {
            2 -> HudTopRibbon(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose
            )
            3 -> HudDualBlock(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose
            )
            4 -> HudQuadTiles(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose
            )
            5 -> HudDeckBanner(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose
            )
            6 -> HudGhostText(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose
            )
            else -> HudVerticalPillar(
                telemetry = telemetry,
                onToggleStylePicker = { showQuickMenu = !showQuickMenu },
                onClose = onClose,
                onDrag = onDrag
            )
        }

        // Unified Quick Control Menu (toggled cleanly by tapping S1 ▾..S6 ▾ or PERF pill)
        AnimatedVisibility(
            visible = showQuickMenu,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            ClassicQuickMenuPanel(
                activeStyle = activeStyle,
                activeProfile = telemetry.activeProfile,
                onSelectStyle = { styleId ->
                    onSelectStyle(styleId)
                    showQuickMenu = false
                },
                onProfileSelect = { profile ->
                    onProfileSelect(profile)
                    showQuickMenu = false
                },
                onSwitchToSidebar = {
                    showQuickMenu = false
                    onSelectMode(0)
                },
                onClose = {
                    showQuickMenu = false
                    onClose()
                }
            )
        }
    }
}

@Composable
private fun ClassicQuickMenuPanel(
    activeStyle: Int,
    activeProfile: String,
    onSelectStyle: (Int) -> Unit,
    onProfileSelect: (String) -> Unit,
    onSwitchToSidebar: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BgHud,
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.42f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .widthIn(min = 290.dp, max = 344.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Section 1: 2x3 Gaya Jendela Klasik Grid
            Text(
                text = "Gaya Jendela Klasik",
                color = TextSlate,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )

            val styleList = listOf(
                1 to "RTSS Pillar",
                2 to "Top Ribbon",
                3 to "Dual Esport",
                4 to "Quad Tiles",
                5 to "Steam Deck",
                6 to "Ghost Text"
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in styleList.indices step 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (col in 0..2) {
                            val (styleId, label) = styleList[i + col]
                            val selected = activeStyle == styleId
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NeonCyan.copy(alpha = 0.2f) else BgHudSurface)
                                    .border(
                                        BorderStroke(
                                            if (selected) 1.dp else 0.7.dp,
                                            if (selected) NeonCyan else Color(0x1FFFFFFF)
                                        ),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectStyle(styleId) }
                                    .padding(horizontal = 4.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) NeonCyan else Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0x18FFFFFF), thickness = 0.8.dp)

            // Section 2: 4 Profil Performa Cepat
            Text(
                text = "Profil Performa Cepat",
                color = TextSlate,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )

            val profiles = listOf(
                "balance" to "Seimbang",
                "performance" to "Performa",
                "extreme" to "Ekstrem",
                "powersave" to "Hemat"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profiles.forEach { (key, label) ->
                    val selected = activeProfile.equals(key, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                            .clip(CircleShape)
                            .background(if (selected) NeonGold else BgHudSurface)
                            .border(
                                BorderStroke(0.7.dp, if (selected) NeonGold else Color(0x1FFFFFFF)),
                                CircleShape
                            )
                            .clickable { onProfileSelect(key) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color(0xFF0B0F17) else Color(0xFFCBD5E1),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = Color(0x18FFFFFF), thickness = 0.8.dp)

            // Section 3: Switch to Bilah Samping or Close HUD
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(NeonCyan.copy(alpha = 0.16f))
                        .border(BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.4f)), CircleShape)
                        .clickable { onSwitchToSidebar() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bilah Samping",
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(0.65f)
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(NeonRed.copy(alpha = 0.16f))
                        .border(BorderStroke(0.8.dp, NeonRed.copy(alpha = 0.4f)), CircleShape)
                        .clickable { onClose() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tutup",
                        color = NeonRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
