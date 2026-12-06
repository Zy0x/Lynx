package com.noir.lynx.service

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxRepository

// ────────────────────────────────────────────────────────────
//  STYLE 5: STEAM DECK BANNER (2-TIER CONSOLE STRIP)
// ────────────────────────────────────────────────────────────

@Composable
fun HudDeckBanner(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onDrag: (Float, Float) -> Unit,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgHud,
        border = BorderStroke(1.dp, BorderHud),
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(min = 336.dp, max = 376.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            // Tier 1: Grip + FPS + Sparkline + 1%L + Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = localizedUiText("Geser"),
                    tint = Color(0x88FFFFFF),
                    modifier = Modifier.size(13.dp)
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = hudNumber(telemetry.renderFps),
                        color = NeonGreen,
                        style = HudTabularMono.copy(fontSize = 18.sp, fontWeight = FontWeight.Black),
                        maxLines = 1
                    )
                    Text(
                        text = "FPS",
                        color = NeonGreen,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                FrametimeSparklineCanvas(
                    history = telemetry.frametimeHistory,
                    heightDp = 15,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(min = 42.dp)
                )
                Text(
                    text = "1%L ${hudNumber(telemetry.fps1PercentLow)}",
                    color = TextSlate,
                    style = HudTabularMono.copy(fontSize = 9.5.sp),
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    HudProfileChip(profile = telemetry.activeProfile, onClick = onToggleStylePicker)
                    HudStylePickerChip(label = "S5 ▾", onClick = onToggleStylePicker)
                    HudStyleCloseButton(onClose = onClose)
                }
            }

            HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 0.8.dp, modifier = Modifier.padding(vertical = 5.dp))

            // Tier 2: 4 Balanced Hardware Chips
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HardwareDeckChip("GPU", "${hudNumber(telemetry.gpuLoadPct)}%", NeonMagenta, Modifier.weight(1f))
                HardwareDeckChip("CPU", "${hudNumber(telemetry.cpuLoadPct)}%", NeonCyan, Modifier.weight(1f))
                HardwareDeckChip("RAM", "${hudNumber(telemetry.ramUsedGb)}G", NeonGold, Modifier.weight(1f))
                HardwareDeckChip(
                    "BAT",
                    "${hudNumber(telemetry.battTempC)}°C",
                    if (telemetry.battTempC > 42f) NeonRed else NeonOrange,
                    Modifier.weight(1f)
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────────
//  STYLE 6: GHOST TEXT (100% TRANSPARENT SHADOW OVERLAY)
// ────────────────────────────────────────────────────────────

@Composable
fun HudGhostText(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onDrag: (Float, Float) -> Unit,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
) {
    val ghostShadow = Shadow(color = Color(0xF0000000), offset = Offset(1.5f, 1.5f), blurRadius = 4f)
    val monoShadow = HudTabularMono.copy(shadow = ghostShadow)

    Column(
        modifier = Modifier
            .widthIn(min = 290.dp, max = 332.dp)
            .background(Color.Transparent)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.5.dp)
    ) {
        // Minimal top row with dark pill only behind small control chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = localizedUiText("Geser"),
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Ghost",
                    color = NeonCyan,
                    style = HudTabularMono.copy(
                        shadow = ghostShadow,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                HudProfileChip(profile = telemetry.activeProfile, onClick = onToggleStylePicker, backdropDark = true)
                HudStylePickerChip(label = "S6 ▾", onClick = onToggleStylePicker, backdropDark = true)
                HudStyleCloseButton(onClose = onClose, backdropDark = true)
            }
        }

        val gpuTempStr = if (telemetry.gpuTempC > 0f) "${hudNumber(telemetry.gpuTempC)}°C" else "—"
        val cpuTempStr = if (telemetry.cpuTempC > 0f) "${hudNumber(telemetry.cpuTempC)}°C" else "—"

        // FPS + FT line
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("FPS", color = NeonGreen, style = monoShadow.copy(fontSize = 11.sp, fontWeight = FontWeight.Black), modifier = Modifier.width(36.dp))
            Text("${hudNumber(telemetry.renderFps)} FPS", color = NeonGreen, style = monoShadow.copy(fontSize = 13.sp, fontWeight = FontWeight.Black), modifier = Modifier.width(80.dp))
            Text("AVG ${hudNumber(telemetry.avgFps)}", color = NeonGreen, style = monoShadow.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(58.dp))
            Text("1%L ${hudNumber(telemetry.fps1PercentLow)} · ${hudNumber(telemetry.frametimeMs)}ms", color = NeonGold, style = monoShadow.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
        }

        // GPU line
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("GPU", color = NeonMagenta, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(36.dp))
            Text(if (telemetry.gpuFreqMhz > 0) "${hudNumber(telemetry.gpuFreqMhz)} MHz" else "—", color = Color.White, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.width(80.dp))
            Text("${hudNumber(telemetry.gpuLoadPct)}%", color = NeonMagenta, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(58.dp))
            Text(gpuTempStr, color = Color.White, style = monoShadow.copy(fontSize = 10.sp), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }

        // CPU line
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("CPU", color = NeonCyan, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(36.dp))
            Text(if (telemetry.cpuFreqMhz > 0) "${hudNumber(telemetry.cpuFreqMhz)} MHz" else "—", color = Color.White, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.width(80.dp))
            Text("${hudNumber(telemetry.cpuLoadPct)}%", color = NeonCyan, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(58.dp))
            Text(cpuTempStr, color = Color.White, style = monoShadow.copy(fontSize = 10.sp), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }

        // RAM + BAT combined crisp line (eliminates dead ZRAM & FT jitter clutter)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("RAM", color = NeonGold, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(36.dp))
            Text("${hudNumber(telemetry.ramUsedGb)}/${hudNumber(telemetry.ramTotalGb)}G", color = Color.White, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.width(80.dp))
            Text("${hudNumber(telemetry.ramPct)}%", color = NeonGold, style = monoShadow.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(58.dp))
            Text(
                text = "BAT ${hudNumber(telemetry.battTempC)}°C · ${hudNumber(telemetry.battWatt)}W",
                color = if (telemetry.battTempC > 42f) NeonRed else NeonOrange,
                style = monoShadow.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ────────────────────────────────────────────────────────────
//  SHARED COMPONENT HELPERS
// ────────────────────────────────────────────────────────────

@Composable
internal fun CategoryBadge(label: String, color: Color) {
    Box(
        modifier = Modifier
            .width(36.dp)
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = color,
            style = HudTabularMono.copy(fontSize = 9.sp, fontWeight = FontWeight.ExtraBold),
            maxLines = 1
        )
    }
}

@Composable
private fun HardwareDeckChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgHudSurface,
        border = BorderStroke(0.7.dp, Color(0x18FFFFFF)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = value,
                color = Color.White,
                style = HudTabularMono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FrametimeSparklineCanvas(
    history: List<Float>,
    modifier: Modifier = Modifier,
    heightDp: Int = 14
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0x72000000))
    ) {
        val count = history.size
        if (count == 0) return@Canvas
        val barWidth = size.width / count.coerceAtLeast(30)
        val maxMs = 70f
        for (i in 0 until count) {
            val v = history[i]
            val barH = (v / maxMs * size.height).coerceIn(3f, size.height)
            val x = i * barWidth
            val y = size.height - barH
            val barColor = when {
                v > 45f -> NeonRed
                v > 30f -> NeonGold
                else -> NeonGreen
            }
            drawRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size((barWidth - 0.8f).coerceAtLeast(1f), barH)
            )
        }
    }
}
