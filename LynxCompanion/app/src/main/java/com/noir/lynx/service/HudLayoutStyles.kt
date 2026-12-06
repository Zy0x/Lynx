package com.noir.lynx.service

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
//  STYLE 1: RTSS PILLAR (COMPACT VERTICAL PRECISION)
// ────────────────────────────────────────────────────────────

@Composable
fun HudVerticalPillar(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgHud,
        border = BorderStroke(1.dp, BorderHud),
        shadowElevation = 8.dp,
        modifier = Modifier.widthIn(min = 290.dp, max = 316.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
            // Unified Single Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = localizedUiText("Geser"),
                        tint = Color(0x88FFFFFF),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Lynx HUD",
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HudProfileChip(profile = telemetry.activeProfile, onClick = onToggleStylePicker)
                    HudStylePickerChip(label = "S1 ▾", onClick = onToggleStylePicker)
                    HudStyleCloseButton(onClose = onClose)
                }
            }

            HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 0.8.dp, modifier = Modifier.padding(vertical = 5.dp))

            // Tabular 4-Column Aligned Metric Rows (No Dead Fields)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // FPS
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("FPS", NeonGreen)
                    Text(
                        text = "${hudNumber(telemetry.renderFps)} FPS",
                        color = NeonGreen,
                        style = HudTabularMono.copy(fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold),
                        maxLines = 1,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "AVG ${hudNumber(telemetry.avgFps)}",
                        color = NeonGreen.copy(alpha = 0.88f),
                        style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = "1%L ${hudNumber(telemetry.fps1PercentLow)}",
                        color = NeonGold,
                        style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Frametime
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("FT", TextSlate)
                    Text(
                        text = "${hudNumber(telemetry.frametimeMs)} ms",
                        color = Color.White,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "AVG ${hudNumber(telemetry.avgFrametimeMs)}",
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        maxLines = 1,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = if (telemetry.refreshRateHz > 0) "${hudNumber(telemetry.refreshRateHz)} Hz" else "—",
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live Frametime Sparkline
                FrametimeSparklineCanvas(
                    history = telemetry.frametimeHistory,
                    heightDp = 15,
                    modifier = Modifier.padding(vertical = 2.dp)
                )

                // GPU
                val gpuTempStr = if (telemetry.gpuTempC > 0f) "${hudNumber(telemetry.gpuTempC)}°C" else "—"
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("GPU", NeonMagenta)
                    Text(
                        text = if (telemetry.gpuFreqMhz > 0) "${hudNumber(telemetry.gpuFreqMhz)} MHz" else "—",
                        color = Color.White,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "${hudNumber(telemetry.gpuLoadPct)}%",
                        color = NeonMagenta,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = gpuTempStr,
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }

                // CPU
                val cpuTempStr = if (telemetry.cpuTempC > 0f) "${hudNumber(telemetry.cpuTempC)}°C" else "—"
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("CPU", NeonCyan)
                    Text(
                        text = if (telemetry.cpuFreqMhz > 0) "${hudNumber(telemetry.cpuFreqMhz)} MHz" else "—",
                        color = Color.White,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "${hudNumber(telemetry.cpuLoadPct)}%",
                        color = NeonCyan,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = cpuTempStr,
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }

                // RAM (Replaces dead ZRAM field with real Free RAM)
                val freeGb = if (telemetry.ramTotalGb.isFinite() && telemetry.ramUsedGb.isFinite()) {
                    (telemetry.ramTotalGb - telemetry.ramUsedGb).coerceAtLeast(0f)
                } else Float.NaN
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("RAM", NeonGold)
                    Text(
                        text = if (telemetry.ramUsedGb > 0f) "${hudNumber(telemetry.ramUsedGb)}/${hudNumber(telemetry.ramTotalGb)}G" else "—",
                        color = Color.White,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "${hudNumber(telemetry.ramPct)}%",
                        color = NeonGold,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = if (freeGb.isFinite()) "${hudNumber(freeGb)}G sisa" else "—",
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                // BAT
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge("BAT", NeonOrange)
                    Text(
                        text = "${hudNumber(telemetry.battTempC)}°C",
                        color = if (telemetry.battTempC > 42f) NeonRed else NeonOrange,
                        style = HudTabularMono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = "${hudNumber(telemetry.battCurrentMa)}mA",
                        color = if (telemetry.isCharging) NeonGreen else Color.White,
                        style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(56.dp)
                    )
                    Text(
                        text = "${hudNumber(telemetry.battLevelPct)}% · ${hudNumber(telemetry.battWatt)}W",
                        color = TextSlate,
                        style = HudTabularMono.copy(fontSize = 10.sp),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────
//  STYLE 2: TOP RIBBON (PURE SINGLE-LINE HORIZONTAL CAPSULE)
// ────────────────────────────────────────────────────────────

@Composable
fun HudTopRibbon(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onDrag: (Float, Float) -> Unit,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = BgHud,
        border = BorderStroke(1.dp, BorderHud),
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(max = 408.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 3.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = localizedUiText("Geser"),
                tint = Color(0x88FFFFFF),
                modifier = Modifier.size(12.dp)
            )

            // FPS
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("FPS", color = NeonGreen, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = hudNumber(telemetry.renderFps),
                    color = NeonGreen,
                    style = HudTabularMono.copy(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold),
                    maxLines = 1
                )
            }

            RibbonDivider()

            // GPU
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("G", color = NeonMagenta, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${hudNumber(telemetry.gpuLoadPct)}%",
                    color = Color.White,
                    style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            RibbonDivider()

            // CPU
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("C", color = NeonCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${hudNumber(telemetry.cpuLoadPct)}%",
                    color = Color.White,
                    style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            RibbonDivider()

            // RAM
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("R", color = NeonGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${hudNumber(telemetry.ramUsedGb)}G",
                    color = Color.White,
                    style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            RibbonDivider()

            // TEMP
            Text(
                text = if (telemetry.battTempC.isFinite()) "${kotlin.math.round(telemetry.battTempC).toInt()}°" else "—",
                color = if (telemetry.battTempC > 42f) NeonRed else NeonOrange,
                style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )

            HudStylePickerChip(label = "S2 ▾", onClick = onToggleStylePicker)
            HudStyleCloseButton(onClose = onClose)
        }
    }
}

@Composable
private fun RibbonDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(12.dp)
            .background(Color(0x22FFFFFF))
    )
}

// ────────────────────────────────────────────────────────────
//  STYLE 3: DUAL ESPORT (SYMMETRIC 2-BLOCK)
// ────────────────────────────────────────────────────────────

@Composable
fun HudDualBlock(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onDrag: (Float, Float) -> Unit,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .widthIn(min = 330.dp, max = 368.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Left Block: FPS Hero Hub
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BgHud,
            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.38f)),
            shadowElevation = 8.dp,
            modifier = Modifier.width(126.dp)
        ) {
            Column(modifier = Modifier.padding(9.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = localizedUiText("Geser"),
                        tint = Color(0x88FFFFFF),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (telemetry.refreshRateHz > 0) "${hudNumber(telemetry.refreshRateHz)} Hz" else "— Hz",
                        color = NeonGreen,
                        style = HudTabularMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    Text(
                        text = hudNumber(telemetry.renderFps),
                        color = NeonGreen,
                        style = HudTabularMono.copy(fontSize = 25.sp, fontWeight = FontWeight.Black),
                        maxLines = 1
                    )
                    Text("FPS", color = NeonGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 3.dp))
                }
                Text(
                    text = "AVG ${hudNumber(telemetry.avgFps)} · 1%L ${hudNumber(telemetry.fps1PercentLow)}",
                    color = TextSlate,
                    style = HudTabularMono.copy(fontSize = 9.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "FT ${hudNumber(telemetry.frametimeMs)} ms",
                    color = TextSlate,
                    style = HudTabularMono.copy(fontSize = 9.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                FrametimeSparklineCanvas(history = telemetry.frametimeHistory, heightDp = 14)
            }
        }

        // Right Block: Hardware & Power Matrix
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BgHud,
            border = BorderStroke(1.dp, NeonMagenta.copy(alpha = 0.35f)),
            shadowElevation = 8.dp,
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(9.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hardware",
                        color = NeonMagenta,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        HudProfileChip(profile = telemetry.activeProfile, onClick = onToggleStylePicker)
                        HudStylePickerChip(label = "S3 ▾", onClick = onToggleStylePicker)
                        HudStyleCloseButton(onClose = onClose)
                    }
                }
                HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 0.8.dp, modifier = Modifier.padding(vertical = 4.dp))

                val gpuTempStr = if (telemetry.gpuTempC > 0f) "${hudNumber(telemetry.gpuTempC)}°C" else "—"
                val cpuTempStr = if (telemetry.cpuTempC > 0f) "${hudNumber(telemetry.cpuTempC)}°C" else "—"
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (telemetry.gpuFreqMhz > 0) "GPU ${hudNumber(telemetry.gpuFreqMhz)} MHz" else "GPU —",
                            color = NeonMagenta,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "${hudNumber(telemetry.gpuLoadPct)}% · $gpuTempStr",
                            color = Color.White,
                            style = HudTabularMono.copy(fontSize = 10.sp),
                            maxLines = 1
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (telemetry.cpuFreqMhz > 0) "CPU ${hudNumber(telemetry.cpuFreqMhz)} MHz" else "CPU —",
                            color = NeonCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "${hudNumber(telemetry.cpuLoadPct)}% · $cpuTempStr",
                            color = Color.White,
                            style = HudTabularMono.copy(fontSize = 10.sp),
                            maxLines = 1
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "RAM ${hudNumber(telemetry.ramUsedGb)} GB",
                            color = NeonGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "${hudNumber(telemetry.ramPct)}% terpakai",
                            color = TextSlate,
                            style = HudTabularMono.copy(fontSize = 9.5.sp),
                            maxLines = 1
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "BAT ${hudNumber(telemetry.battTempC)}°C",
                            color = if (telemetry.battTempC > 42f) NeonRed else NeonOrange,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "${hudNumber(telemetry.battLevelPct)}% · ${hudNumber(telemetry.battWatt)}W",
                            color = TextSlate,
                            style = HudTabularMono.copy(fontSize = 9.5.sp),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────
//  STYLE 4: QUAD TILES (MODULAR 2x2 GRID)
// ────────────────────────────────────────────────────────────

@Composable
fun HudQuadTiles(
    telemetry: LynxRepository.FloatingHudTelemetry,
    onDrag: (Float, Float) -> Unit,
    onToggleStylePicker: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 300.dp, max = 330.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgHud,
            border = BorderStroke(1.dp, BorderHud),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = localizedUiText("Geser"),
                        tint = Color(0x88FFFFFF),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Lynx Grid",
                        color = NeonCyan,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HudProfileChip(profile = telemetry.activeProfile, onClick = onToggleStylePicker)
                    HudStylePickerChip(label = "S4 ▾", onClick = onToggleStylePicker)
                    HudStyleCloseButton(onClose = onClose)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Tile 1: FPS Pacing
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgHud,
                border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("FPS Pacing", color = NeonGreen, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(hudNumber(telemetry.renderFps), color = NeonGreen, style = HudTabularMono.copy(fontSize = 19.sp, fontWeight = FontWeight.Black), maxLines = 1)
                        Text("FPS", color = NeonGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 2.dp))
                    }
                    Text("AVG ${hudNumber(telemetry.avgFps)} · 1%L ${hudNumber(telemetry.fps1PercentLow)}", color = TextSlate, style = HudTabularMono.copy(fontSize = 9.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Tile 2: GPU Grafis
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgHud,
                border = BorderStroke(1.dp, NeonMagenta.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("GPU Grafis", color = NeonMagenta, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("${hudNumber(telemetry.gpuLoadPct)}%", color = NeonMagenta, style = HudTabularMono.copy(fontSize = 19.sp, fontWeight = FontWeight.Black), maxLines = 1)
                    val gpuTempStr = if (telemetry.gpuTempC > 0f) "${hudNumber(telemetry.gpuTempC)}°C" else "—"
                    Text("${hudNumber(telemetry.gpuFreqMhz)} MHz · $gpuTempStr", color = TextSlate, style = HudTabularMono.copy(fontSize = 9.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Tile 3: CPU Prosesor
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgHud,
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("CPU Prosesor", color = NeonCyan, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("${hudNumber(telemetry.cpuLoadPct)}%", color = NeonCyan, style = HudTabularMono.copy(fontSize = 19.sp, fontWeight = FontWeight.Black), maxLines = 1)
                    val cpuTempStr = if (telemetry.cpuTempC > 0f) "${hudNumber(telemetry.cpuTempC)}°C" else "—"
                    Text("${hudNumber(telemetry.cpuFreqMhz)} MHz · $cpuTempStr", color = TextSlate, style = HudTabularMono.copy(fontSize = 9.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Tile 4: Memori & Daya
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgHud,
                border = BorderStroke(1.dp, NeonGold.copy(alpha = 0.4f)),
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Memori & Daya", color = NeonGold, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(hudNumber(telemetry.ramUsedGb), color = NeonGold, style = HudTabularMono.copy(fontSize = 19.sp, fontWeight = FontWeight.Black), maxLines = 1)
                        Text("GB", color = NeonGold, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 2.dp))
                    }
                    Text("${hudNumber(telemetry.battTempC)}°C · ${hudNumber(telemetry.battWatt)}W", color = TextSlate, style = HudTabularMono.copy(fontSize = 9.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────────
//  SHARED CONTROL CHIPS
// ────────────────────────────────────────────────────────────

@Composable
internal fun HudProfileChip(
    profile: String,
    onClick: () -> Unit,
    backdropDark: Boolean = false
) {
    val label = when (profile.lowercase()) {
        "performance" -> "PERF"
        "extreme" -> "EXT"
        "powersave" -> "PWR"
        "auto" -> "AI"
        else -> "BAL"
    }
    val tint = when (profile.lowercase()) {
        "extreme" -> NeonRed
        "performance" -> NeonGold
        "powersave" -> NeonGreen
        else -> NeonCyan
    }
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 1.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (backdropDark) Color(0xAA0B0F17) else tint.copy(alpha = 0.16f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, color = tint, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
internal fun HudStylePickerChip(
    label: String,
    onClick: () -> Unit,
    backdropDark: Boolean = false
) {
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 1.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (backdropDark) Color(0xAA0B0F17) else NeonCyan.copy(alpha = 0.18f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, color = NeonCyan, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
internal fun HudStyleCloseButton(
    onClose: () -> Unit,
    backdropDark: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (backdropDark) Color(0xAA0B0F17) else NeonRed.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = localizedUiText("Tutup"),
                tint = NeonRed,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
