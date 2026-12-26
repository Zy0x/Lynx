package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.data.HudSnapshot
import kotlin.math.max

/**
 * Single-source-of-truth RivaTuner / MangoHud modular OSD renderer.
 * Shared 1:1 between the real floating WindowManager overlay (`HudRtssOsdWindow`)
 * and the in-app interactive live game preview (`HudLivePreviewStage`).
 */
@Composable
internal fun HudRtssOsdContent(
    snapshot: HudSnapshot,
    config: HudOsdConfig,
    modifier: Modifier = Modifier,
    previewScaleMultiplier: Float = 1.0f,
    onHide: (() -> Unit)? = null
) {
    val effScale = (config.scale * previewScaleMultiplier).coerceIn(0.45f, 1.45f)
    val isGhost = config.bgOpacity <= 0.05f
    val isPill = config.layout == HudOsdLayout.PILL
    val showChrome = !config.zeroChrome && !isPill
    val targetHz = snapshot[HudMetric.DISPLAY_HZ].value?.toFloat()?.takeIf { it > 20f } ?: 60f
    val activeSpecs = remember(config.selectedKeys, config.orderCsv, config.showFps) {
        HudOsdPolicy.activeSpecs(config)
    }

    val shape = if (isPill) RoundedCornerShape(999.dp) else RoundedCornerShape((if (isGhost) 6f else 10f).dp)
    val bgColor = if (isGhost) Color.Transparent else Color(0xFF0F1217).copy(alpha = config.bgOpacity.coerceIn(0f, 0.90f))
    val borderStroke = if (isGhost) null else BorderStroke(
        0.8.dp,
        Color.White.copy(alpha = (config.bgOpacity * 0.24f).coerceIn(0.08f, 0.20f))
    )
    val textShadow = remember(isGhost) {
        if (isGhost) {
            Shadow(
                color = Color.Black.copy(alpha = 0.96f),
                offset = Offset(0f, 1.1f),
                blurRadius = 2.8f
            )
        } else {
            null
        }
    }

    val baseFontSp = (11f * effScale).sp
    val labelFontSp = (8.8f * effScale).sp
    val labelStyle = remember(labelFontSp, textShadow) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = labelFontSp,
            letterSpacing = 0.35.sp,
            shadow = textShadow,
            fontFeatureSettings = "tnum"
        )
    }
    val valueStyle = remember(baseFontSp, textShadow) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = baseFontSp,
            shadow = textShadow,
            fontFeatureSettings = "tnum"
        )
    }

    val padH = ((if (isPill) 11f else if (config.tidyGrid && config.layout == HudOsdLayout.VERTICAL) 7f else 8f) * effScale).dp
    val padV = ((if (isPill) 4f else 5f) * effScale).dp
    val dividerColor = Color.White.copy(alpha = if (isGhost) 0.24f else 0.16f)

    Surface(
        modifier = modifier.graphicsLayer { alpha = config.textOpacity.coerceIn(0.35f, 1.0f) },
        shape = shape,
        color = bgColor,
        border = borderStroke,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            if (showChrome) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = (7f * effScale).dp, vertical = (3.5f * effScale).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((4f * effScale).dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size((5.5f * effScale).dp)
                                .clip(CircleShape)
                                .background(Color(HudOsdPolicy.COLOR_MINT))
                        )
                        Text(
                            text = "LYNX RTSS",
                            style = labelStyle.copy(
                                fontSize = (8.2f * effScale).sp,
                                color = Color(0xFFCBD5E1),
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (onHide != null) {
                        Text(
                            text = "×",
                            style = labelStyle.copy(
                                fontSize = (11f * effScale).sp,
                                color = Color(0xFF94A3B8),
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .padding(start = (8f * effScale).dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onHide)
                                .padding(horizontal = 3.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(Color.White.copy(alpha = 0.12f))
                )
            }

            if (activeSpecs.isEmpty()) {
                Text(
                    text = "—",
                    style = labelStyle.copy(color = Color(0xFF94A3B8)),
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            } else {
                when (config.layout) {
                    HudOsdLayout.HORIZONTAL, HudOsdLayout.PILL -> {
                        Row(
                            modifier = Modifier.padding(horizontal = padH, vertical = padV),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((8f * effScale).dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy((7f * effScale).dp)
                            ) {
                                activeSpecs.forEach { spec ->
                                    InlineMetricItem(
                                        spec = spec,
                                        reading = snapshot[spec.metric],
                                        targetHz = targetHz,
                                        scheme = config.colorScheme,
                                        labelStyle = labelStyle,
                                        valueStyle = valueStyle,
                                        isGhost = isGhost
                                    )
                                }
                            }
                            if (config.graphMode != HudOsdGraphMode.OFF) {
                                if (!isPill) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.75.dp)
                                            .height((16f * effScale).dp)
                                            .background(dividerColor)
                                    )
                                }
                                FrametimeSparkline(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat() ?: (1000f / targetHz),
                                    targetHz = targetHz,
                                    mode = config.graphMode,
                                    scheme = config.colorScheme,
                                    isGhost = isGhost,
                                    width = ((if (isPill) 54f else 74f) * effScale).dp,
                                    height = (16f * max(0.75f, effScale)).dp
                                )
                            }
                        }
                    }

                    HudOsdLayout.GRID2 -> {
                        Column(
                            modifier = Modifier.padding(horizontal = padH, vertical = padV),
                            verticalArrangement = Arrangement.spacedBy((2f * max(0.8f, effScale)).dp)
                        ) {
                            OsdTwoColumnTable(
                                specs = activeSpecs,
                                snapshot = snapshot,
                                targetHz = targetHz,
                                scheme = config.colorScheme,
                                labelStyle = labelStyle,
                                valueStyle = valueStyle,
                                effScale = effScale,
                                dividerColor = dividerColor,
                                isGhost = isGhost
                            )
                            if (config.graphMode != HudOsdGraphMode.OFF) {
                                OsdGraphSection(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat(),
                                    targetHz = targetHz,
                                    mode = config.graphMode,
                                    scheme = config.colorScheme,
                                    isGhost = isGhost,
                                    showMeta = !config.zeroChrome,
                                    labelStyle = labelStyle,
                                    dividerColor = dividerColor,
                                    effScale = effScale
                                )
                            }
                        }
                    }

                    HudOsdLayout.VERTICAL -> {
                        Column(
                            modifier = Modifier.padding(horizontal = padH, vertical = padV)
                        ) {
                            if (config.tidyGrid) {
                                val paired = remember(activeSpecs) { HudOsdPolicy.arrangeTidyGridPairs(activeSpecs) }
                                OsdTwoColumnTable(
                                    specs = paired,
                                    snapshot = snapshot,
                                    targetHz = targetHz,
                                    scheme = config.colorScheme,
                                    labelStyle = labelStyle,
                                    valueStyle = valueStyle,
                                    effScale = effScale,
                                    dividerColor = dividerColor,
                                    isGhost = isGhost
                                )
                            } else if (activeSpecs.size > 8) {
                                OsdTwoColumnTable(
                                    specs = activeSpecs,
                                    snapshot = snapshot,
                                    targetHz = targetHz,
                                    scheme = config.colorScheme,
                                    labelStyle = labelStyle,
                                    valueStyle = valueStyle,
                                    effScale = effScale,
                                    dividerColor = dividerColor,
                                    isGhost = isGhost
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy((2f * max(0.8f, effScale)).dp)) {
                                    activeSpecs.forEach { spec ->
                                        val reading = snapshot[spec.metric]
                                        val lblColor = Color(HudOsdPolicy.resolveLabelColorArgb(spec, config.colorScheme))
                                            .let { if (config.colorScheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFE2E8F0) else Color(0xFFCBD5E1) }
                                        val valColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, config.colorScheme))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .widthIn(min = (94f * effScale).dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(spec.tidyLabel, style = labelStyle.copy(color = lblColor), maxLines = 1, softWrap = false)
                                            Spacer(Modifier.width((10f * effScale).dp))
                                            Text(
                                                text = HudOsdPolicy.formatCompactValue(spec.metric, reading),
                                                style = valueStyle.copy(color = valColor),
                                                maxLines = 1,
                                                softWrap = false,
                                                textAlign = TextAlign.End
                                            )
                                        }
                                    }
                                }
                            }

                            if (config.graphMode != HudOsdGraphMode.OFF) {
                                OsdGraphSection(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat(),
                                    targetHz = targetHz,
                                    mode = config.graphMode,
                                    scheme = config.colorScheme,
                                    isGhost = isGhost,
                                    showMeta = !config.zeroChrome,
                                    labelStyle = labelStyle,
                                    dividerColor = dividerColor,
                                    effScale = effScale
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OsdTwoColumnTable(
    specs: List<HudOsdMetricSpec>,
    snapshot: HudSnapshot,
    targetHz: Float,
    scheme: HudOsdColorScheme,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    effScale: Float,
    dividerColor: Color,
    isGhost: Boolean
) {
    val rows = remember(specs) { specs.chunked(2) }
    val cellMinWidth = (76f * effScale).dp
    val colGap = (9f * max(0.85f, effScale)).dp
    val vPad = (1.5f * max(0.8f, effScale)).dp

    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEach { pair ->
            val leftSpec = pair[0]
            val rightSpec = pair.getOrNull(1)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OsdTableCell(
                    spec = leftSpec,
                    reading = snapshot[leftSpec.metric],
                    targetHz = targetHz,
                    scheme = scheme,
                    labelStyle = labelStyle,
                    valueStyle = valueStyle,
                    isGhost = isGhost,
                    effScale = effScale,
                    modifier = Modifier
                        .widthIn(min = cellMinWidth)
                        .padding(end = if (rightSpec != null) colGap else 0.dp, top = vPad, bottom = vPad)
                )
                if (rightSpec != null) {
                    Box(
                        modifier = Modifier
                            .width(0.75.dp)
                            .fillMaxHeight()
                            .background(dividerColor)
                    )
                    OsdTableCell(
                        spec = rightSpec,
                        reading = snapshot[rightSpec.metric],
                        targetHz = targetHz,
                        scheme = scheme,
                        labelStyle = labelStyle,
                        valueStyle = valueStyle,
                        isGhost = isGhost,
                        effScale = effScale,
                        modifier = Modifier
                            .widthIn(min = cellMinWidth)
                            .padding(start = colGap, top = vPad, bottom = vPad)
                    )
                }
            }
        }
    }
}

@Composable
private fun OsdTableCell(
    spec: HudOsdMetricSpec,
    reading: HudReading,
    targetHz: Float,
    scheme: HudOsdColorScheme,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    isGhost: Boolean,
    effScale: Float,
    modifier: Modifier = Modifier
) {
    val lblColor = Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
        .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFE2E8F0) else Color(0xFFCBD5E1) }
    val valColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme))
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = spec.tidyLabel,
            style = labelStyle.copy(color = lblColor),
            maxLines = 1,
            softWrap = false
        )
        Spacer(Modifier.width((6f * max(0.85f, effScale)).dp))
        Text(
            text = HudOsdPolicy.formatCompactValue(spec.metric, reading),
            style = valueStyle.copy(color = valColor),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun InlineMetricItem(
    spec: HudOsdMetricSpec,
    reading: HudReading,
    targetHz: Float,
    scheme: HudOsdColorScheme,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    isGhost: Boolean
) {
    val lblColor = Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
        .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFE2E8F0) else Color(0xFFCBD5E1) }
    val valColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(spec.tidyLabel, style = labelStyle.copy(color = lblColor), maxLines = 1, softWrap = false)
        Text(HudOsdPolicy.formatCompactValue(spec.metric, reading), style = valueStyle.copy(color = valColor), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun OsdGraphSection(
    samples: List<Float>,
    currentFtMs: Float?,
    targetHz: Float,
    mode: HudOsdGraphMode,
    scheme: HudOsdColorScheme,
    isGhost: Boolean,
    showMeta: Boolean,
    labelStyle: TextStyle,
    dividerColor: Color,
    effScale: Float
) {
    val ftVal = currentFtMs?.takeIf { it.isFinite() && it > 0f } ?: (1000f / targetHz.coerceAtLeast(30f))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = (5f * max(0.8f, effScale)).dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(dividerColor)
        )
        Spacer(Modifier.height((4f * max(0.8f, effScale)).dp))
        if (showMeta) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "FRAMETIME",
                    style = labelStyle.copy(fontSize = (7.4f * effScale).sp, color = Color(0xFF94A3B8)),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    String.format(java.util.Locale.US, "%.1f ms", ftVal),
                    style = labelStyle.copy(fontSize = (7.4f * effScale).sp, color = Color(0xFFCBD5E1)),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        FrametimeSparkline(
            samples = samples,
            currentFtMs = ftVal,
            targetHz = targetHz,
            mode = mode,
            scheme = scheme,
            isGhost = isGhost,
            width = null,
            height = (19f * max(0.78f, effScale)).dp
        )
    }
}

@Composable
private fun FrametimeSparkline(
    samples: List<Float>,
    currentFtMs: Float,
    targetHz: Float,
    mode: HudOsdGraphMode,
    scheme: HudOsdColorScheme,
    isGhost: Boolean,
    width: Dp?,
    height: Dp
) {
    val cleanSamples = remember(samples, currentFtMs) {
        val raw = samples.filter { it.isFinite() && it > 0f }.takeLast(60)
        if (raw.size >= 2) raw else List(24) { currentFtMs }
    }
    val sizeMod = if (width != null) {
        Modifier.width(width).height(height)
    } else {
        Modifier.fillMaxWidth().height(height)
    }
    Canvas(
        modifier = sizeMod
            .clip(RoundedCornerShape(3.dp))
            .background(if (isGhost) Color.Transparent else Color.Black.copy(alpha = 0.24f))
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val idealMs = 1000f / targetHz.coerceAtLeast(30f)
        val maxMs = max(24f, max(idealMs * 2.2f, cleanSamples.maxOrNull() ?: 24f))
        val padY = 2.dp.toPx()
        val plotH = (h - padY * 2f).coerceAtLeast(2f)

        // Subtle dashed target frame-time line
        val idealY = h - padY - (idealMs / maxMs).coerceIn(0f, 1f) * plotH
        drawLine(
            color = Color.White.copy(alpha = 0.20f),
            start = Offset(0f, idealY),
            end = Offset(w, idealY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        )

        if (mode == HudOsdGraphMode.BARS) {
            val bw = w / cleanSamples.size.toFloat()
            val gap = (bw * 0.22f).coerceAtMost(2f)
            cleanSamples.forEachIndexed { idx, v ->
                val frac = (v / maxMs).coerceIn(0.06f, 1f)
                val bh = frac * plotH
                val barColor = Color(HudOsdPolicy.sampleColorArgb(v, targetHz, scheme))
                drawRect(
                    color = barColor,
                    topLeft = Offset(idx * bw, h - padY - bh),
                    size = Size((bw - gap).coerceAtLeast(1.2f), bh)
                )
            }
        } else {
            val strokeColor = Color(HudOsdPolicy.sampleColorArgb(currentFtMs, targetHz, scheme))
            val linePath = Path()
            val fillPath = Path()
            cleanSamples.forEachIndexed { idx, v ->
                val x = if (cleanSamples.size > 1) (idx.toFloat() / (cleanSamples.size - 1)) * w else w
                val y = h - padY - (v / maxMs).coerceIn(0f, 1f) * plotH
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(strokeColor.copy(alpha = 0.24f), Color.Transparent)
                )
            )
            drawPath(
                path = linePath,
                color = strokeColor,
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
