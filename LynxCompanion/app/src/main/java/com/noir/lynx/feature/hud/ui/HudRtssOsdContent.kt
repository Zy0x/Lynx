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
 * Supports 1-4 custom columns, manual per-column metric placement, alignment modes,
 * label density modes, custom spacing/dividers, and crisp bright-sky legibility halo.
 * Shared 1:1 between `HudRtssOsdWindow` and `HudLivePreviewStage`.
 */
@Composable
internal fun HudRtssOsdContent(
    snapshot: HudSnapshot,
    config: HudOsdConfig,
    modifier: Modifier = Modifier,
    previewScaleMultiplier: Float = 1.0f,
    highlightColumnIndex: Int = -1,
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
    val bgBrush = remember(isGhost, config.bgOpacity) {
        if (isGhost) {
            Brush.radialGradient(
                colors = listOf(Color(0x6E06080C), Color(0x2E06080C), Color.Transparent)
            )
        } else {
            val solid = Color(0xFF0F1217).copy(alpha = config.bgOpacity.coerceIn(0f, 0.90f))
            Brush.linearGradient(colors = listOf(solid, solid))
        }
    }
    val borderStroke = if (isGhost) null else BorderStroke(
        0.8.dp,
        Color.White.copy(alpha = (config.bgOpacity * 0.24f).coerceIn(0.08f, 0.20f))
    )
    val textShadow = remember(isGhost) {
        if (isGhost) {
            Shadow(
                color = Color.Black.copy(alpha = 0.98f),
                offset = Offset(0f, 1.0f),
                blurRadius = 3.2f
            )
        } else {
            null
        }
    }

    val baseFontSp = (11f * effScale).sp
    val labelFontSp = (8.6f * effScale).sp
    val labelStyle = remember(labelFontSp, textShadow) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = labelFontSp,
            letterSpacing = 0.3.sp,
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

    val padH = ((if (isPill) 11f else if (config.columns >= 2 && config.layout != HudOsdLayout.HORIZONTAL) 7f else 8f) * effScale).dp
    val padV = ((if (isPill) 4f else 4.5f) * effScale).dp
    val dividerColor = Color.White.copy(alpha = if (isGhost) 0.28f else 0.16f)
    val colGap = (config.columnGapDp.toFloat() * max(0.8f, effScale)).dp
    val rowGap = (config.rowGapDp.toFloat() * max(0.8f, effScale)).dp

    Surface(
        modifier = modifier.graphicsLayer { alpha = config.textOpacity.coerceIn(0.35f, 1.0f) },
        shape = shape,
        color = Color.Transparent,
        border = borderStroke,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .background(bgBrush, shape)
        ) {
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
                            horizontalArrangement = Arrangement.spacedBy((colGap * 0.8f).coerceAtLeast(5.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy((colGap * 0.65f).coerceAtLeast(4.dp))
                            ) {
                                activeSpecs.forEachIndexed { idx, spec ->
                                    if (idx > 0 && config.columnDivider) {
                                        Box(
                                            modifier = Modifier
                                                .width(0.75.dp)
                                                .height((12f * effScale).dp)
                                                .background(dividerColor)
                                        )
                                    }
                                    InlineMetricItem(
                                        spec = spec,
                                        reading = snapshot[spec.metric],
                                        targetHz = targetHz,
                                        scheme = config.colorScheme,
                                        labelMode = config.labelMode,
                                        align = config.columnAlign,
                                        labelStyle = labelStyle,
                                        valueStyle = valueStyle,
                                        isGhost = isGhost
                                    )
                                }
                            }
                            if (config.graphMode != HudOsdGraphMode.OFF) {
                                if (!isPill && config.columnDivider) {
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

                    HudOsdLayout.GRID2, HudOsdLayout.VERTICAL -> {
                        val effectiveConfig = remember(config) {
                            if (config.layout == HudOsdLayout.GRID2 && config.columns < 2) {
                                config.copy(columns = 2)
                            } else {
                                config
                            }
                        }
                        val resolvedAll = remember(effectiveConfig) {
                            HudOsdPolicy.resolveColumns(effectiveConfig)
                        }
                        val columnBuckets = remember(resolvedAll) {
                            resolvedAll.mapIndexedNotNull { idx, items ->
                                if (items.isNotEmpty()) idx to items else null
                            }
                        }
                        Column(
                            modifier = Modifier.padding(horizontal = padH, vertical = padV)
                        ) {
                            OsdMultiColumnTable(
                                columns = columnBuckets.map { it.second },
                                originalColumnIndices = columnBuckets.map { it.first },
                                highlightColumnIndex = highlightColumnIndex,
                                snapshot = snapshot,
                                targetHz = targetHz,
                                scheme = config.colorScheme,
                                labelMode = config.labelMode,
                                align = config.columnAlign,
                                showColDivider = config.columnDivider,
                                showRowDivider = config.rowDivider,
                                colGap = colGap,
                                rowGap = rowGap,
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
                }
            }
        }
    }
}

@Composable
private fun OsdMultiColumnTable(
    columns: List<List<HudOsdMetricSpec>>,
    snapshot: HudSnapshot,
    targetHz: Float,
    scheme: HudOsdColorScheme,
    labelMode: HudOsdLabelMode,
    align: HudOsdColumnAlign,
    showColDivider: Boolean,
    showRowDivider: Boolean,
    colGap: Dp,
    rowGap: Dp,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    effScale: Float,
    dividerColor: Color,
    isGhost: Boolean,
    originalColumnIndices: List<Int> = emptyList(),
    highlightColumnIndex: Int = -1
) {
    if (columns.isEmpty()) return
    val cellMinWidth = when {
        align == HudOsdColumnAlign.STACKED -> (46f * effScale).dp
        labelMode == HudOsdLabelMode.VALUE_ONLY -> (38f * effScale).dp
        labelMode == HudOsdLabelMode.FULL -> (98f * effScale).dp
        columns.size == 1 -> (76f * effScale).dp
        else -> (70f * effScale).dp
    }
    val rowCount = columns.maxOfOrNull { it.size } ?: 0
    val halfGap = (colGap / 2f).coerceAtLeast(2.dp)

    Column(modifier = Modifier.fillMaxWidth()) {
        for (r in 0 until rowCount) {
            if (r > 0 && showRowDivider) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(dividerColor.copy(alpha = dividerColor.alpha * 0.65f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(vertical = (rowGap / 2f).coerceAtLeast(0.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                columns.forEachIndexed { c, col ->
                    if (c > 0 && showColDivider) {
                        Box(
                            modifier = Modifier
                                .width(0.75.dp)
                                .fillMaxHeight()
                                .background(dividerColor)
                        )
                    }
                    val origIdx = originalColumnIndices.getOrElse(c) { c }
                    val isColFocused = highlightColumnIndex >= 0 && origIdx == highlightColumnIndex && columns.size > 1
                    val spec = col.getOrNull(r)
                    val startPad = if (c > 0) halfGap else 0.dp
                    val endPad = if (c < columns.lastIndex) halfGap else 0.dp
                    val focusMod = if (isColFocused) {
                        Modifier.background(Color.White.copy(alpha = 0.14f))
                    } else {
                        Modifier
                    }
                    if (spec != null) {
                        OsdTableCell(
                            spec = spec,
                            reading = snapshot[spec.metric],
                            targetHz = targetHz,
                            scheme = scheme,
                            labelMode = labelMode,
                            align = align,
                            labelStyle = labelStyle,
                            valueStyle = valueStyle,
                            isGhost = isGhost,
                            effScale = effScale,
                            modifier = Modifier
                                .then(focusMod)
                                .widthIn(min = cellMinWidth)
                                .padding(start = startPad, end = endPad, top = 0.8.dp, bottom = 0.8.dp)
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .then(focusMod)
                                .widthIn(min = cellMinWidth)
                                .padding(start = startPad, end = endPad)
                        )
                    }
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
    labelMode: HudOsdLabelMode,
    align: HudOsdColumnAlign,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    isGhost: Boolean,
    effScale: Float,
    modifier: Modifier = Modifier
) {
    val labelText = HudOsdPolicy.resolveLabelText(spec, labelMode)
    val lblColor = Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
        .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFEFF3F8) else Color(0xFFCBD5E1) }
    val valColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme))
    val valueText = HudOsdPolicy.formatCompactValue(spec.metric, reading)

    if (align == HudOsdColumnAlign.STACKED && labelText.isNotEmpty()) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = labelText,
                style = labelStyle.copy(color = lblColor, fontSize = (labelStyle.fontSize.value * 0.86f).sp),
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = valueText,
                style = valueStyle.copy(color = valColor),
                maxLines = 1,
                softWrap = false
            )
        }
    } else {
        val hArr = when (align) {
            HudOsdColumnAlign.LEFT -> Arrangement.Start
            HudOsdColumnAlign.RIGHT -> Arrangement.End
            else -> if (labelText.isEmpty()) Arrangement.End else Arrangement.SpaceBetween
        }
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = hArr
        ) {
            if (labelText.isNotEmpty()) {
                Text(
                    text = labelText,
                    style = labelStyle.copy(color = lblColor),
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.width((5f * max(0.8f, effScale)).dp))
            }
            Text(
                text = valueText,
                style = valueStyle.copy(color = valColor),
                maxLines = 1,
                softWrap = false,
                textAlign = if (align == HudOsdColumnAlign.LEFT) TextAlign.Start else TextAlign.End
            )
        }
    }
}

@Composable
private fun InlineMetricItem(
    spec: HudOsdMetricSpec,
    reading: HudReading,
    targetHz: Float,
    scheme: HudOsdColorScheme,
    labelMode: HudOsdLabelMode,
    align: HudOsdColumnAlign,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    isGhost: Boolean
) {
    val labelText = HudOsdPolicy.resolveLabelText(spec, labelMode)
    val lblColor = Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
        .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFEFF3F8) else Color(0xFFCBD5E1) }
    val valColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme))
    val valueText = HudOsdPolicy.formatCompactValue(spec.metric, reading)
    if (align == HudOsdColumnAlign.STACKED && labelText.isNotEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(labelText, style = labelStyle.copy(color = lblColor, fontSize = (labelStyle.fontSize.value * 0.82f).sp), maxLines = 1, softWrap = false)
            Text(valueText, style = valueStyle.copy(color = valColor), maxLines = 1, softWrap = false)
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (labelText.isNotEmpty()) {
                Text(labelText, style = labelStyle.copy(color = lblColor), maxLines = 1, softWrap = false)
            }
            Text(valueText, style = valueStyle.copy(color = valColor), maxLines = 1, softWrap = false)
        }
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
            .padding(top = (4f * max(0.8f, effScale)).dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(dividerColor)
        )
        Spacer(Modifier.height((3f * max(0.8f, effScale)).dp))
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
            height = (17f * max(0.76f, effScale)).dp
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
