package com.noir.lynx.service

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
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
    var showStylePicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .wrapContentSize()
            .widthIn(max = 336.dp)
            .padding(4.dp)
    ) {
        // Style Picker Dropdown
        AnimatedVisibility(visible = showStylePicker) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgHud,
                border = BorderStroke(1.dp, BorderHud),
                modifier = Modifier
                    .widthIn(max = 328.dp)
                    .padding(bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val styleNames = listOf("1.Pillar", "2.Ribbon", "3.Esport", "4.Tiles", "5.Deck", "6.Ghost")
                    styleNames.forEachIndexed { idx, label ->
                        val sId = idx + 1
                        val isSel = (activeStyle == sId)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSel) NeonCyan.copy(alpha = 0.28f) else Color(0x22FFFFFF))
                                .clickable {
                                    onSelectStyle(sId)
                                    showStylePicker = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSel) NeonCyan else Color.White,
                                fontSize = 10.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Quick Dock-To-Edge Header Bar for Classic Floating Window
        Surface(
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
            color = Color(0xCC0A0E14),
            border = BorderStroke(1.dp, BorderHud),
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = 210.dp, max = 328.dp)
                .padding(bottom = 2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Jendela Apung",
                    color = TextSlate,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(NeonCyan.copy(alpha = 0.18f))
                        .clickable { onSelectMode(0) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.hud_dock_edge),
                        color = NeonCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Active Classic HUD Style (Styles 1-6)
        when (activeStyle) {
            2 -> HudTopRibbon(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose
            )
            3 -> HudDualBlock(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose
            )
            4 -> HudQuadTiles(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose
            )
            5 -> HudDeckBanner(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose
            )
            6 -> HudGhostText(
                telemetry = telemetry,
                onDrag = onDrag,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose
            )
            else -> HudVerticalPillar(
                telemetry = telemetry,
                onToggleStylePicker = { showStylePicker = !showStylePicker },
                onClose = onClose,
                onProfileSelect = onProfileSelect,
                onDrag = onDrag
            )
        }
    }
}
