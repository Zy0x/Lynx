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
 * Supports 1-4 custom columns, manual per-column metric placement, per-metric overrides,
 * alignment/label modes, font weight, halo, tint, radius, padding, border, and full graph options.
 * Shared 1:1 between `HudRtssOsdWindow` and `HudLivePreviewStage`.
 */
@Composable
internal fun HudRtssOsdContent(
    snapshot: HudSnapshot,
    config: HudOsdConfig,
    modifier: Modifier = Modifier,
    previewScaleMultiplier: Float = 1.0f,
    highlightColumnIndex: Int = -1,
    disableIdleDim: Boolean = false,
    autoContrastState: HudAutoContrastState = HudAutoContrastState(),
    onHide: (() -> Unit)? = null
) {
    val isMiniaturePreview = previewScaleMultiplier < 0.99f
    val minEffScale = if (isMiniaturePreview) 0.25f else 0.45f
    val effScale = (config.scale * previewScaleMultiplier).coerceIn(minEffScale, 1.45f)
    val gapScale = if (isMiniaturePreview) effScale else max(0.8f, effScale)
    val graphScaleMul = if (isMiniaturePreview) effScale else max(0.72f, effScale)
    val autoAdj = remember(config.osdAutoContrastMode, config.bgOpacity, autoContrastState) {
        HudAutoContrast.resolveAdjustment(config.osdAutoContrastMode, config.bgOpacity, autoContrastState)
    }
    val useDarkInk = autoAdj.useDarkInk
    val effectiveBgOpacity = max(config.bgOpacity.coerceIn(0f, 0.90f), autoAdj.scrimAlpha)
    val isGhost = effectiveBgOpacity <= 0.05f
    val isPill = config.layout == HudOsdLayout.PILL
    val showChrome = !config.zeroChrome && !isPill
    val targetHz = snapshot[HudMetric.DISPLAY_HZ].value?.toFloat()?.takeIf { it > 20f } ?: 60f
    val activeSpecs = remember(config.selectedKeys, config.orderCsv, config.showFps) {
        HudOsdPolicy.activeSpecs(config)
    }
    val metricOverrides = remember(config.metricOverridesJson) {
        HudOsdPolicy.parseMetricOverrides(config.metricOverridesJson)
    }
    val isIdleDim = !disableIdleDim && config.autoDimIdle && snapshot[HudMetric.FPS].status != "valid"
    val effectiveAlpha = (
        config.textOpacity.coerceIn(0.35f, 1.0f) *
            autoAdj.textOpacityMul *
            if (isIdleDim) 0.78f else 1.0f
        ).coerceIn(0.30f, 1.0f)

    val cornerDp = if (isPill) 999f else config.cornerRadiusDp.toFloat().coerceIn(0f, 22f)
    val shape = RoundedCornerShape(cornerDp.dp)
    val baseTint = remember(config.bgTintHex) {
        Color(HudOsdPolicy.parseHexColorArgb(config.bgTintHex, 0xFF0F1217L))
    }
    val tintColor = if (useDarkInk && config.bgOpacity <= 0.18f) Color(0xFFF3F5F8) else baseTint
    val haloFrac = ((config.haloStrength / 100f) * autoAdj.haloBoost).coerceIn(0f, 1f)
    val strokePx = remember(haloFrac, effScale, autoAdj.strokeBoost, isMiniaturePreview) {
        val minStrokeScale = if (isMiniaturePreview) 0.35f else 0.75f
        val base = if (haloFrac >= 0.08f) (1.2f + 2.6f * haloFrac) * effScale.coerceAtLeast(minStrokeScale) else 0f
        (base * autoAdj.strokeBoost).coerceAtMost(6.5f)
    }
    val outlineColor = if (useDarkInk) Color.White.copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.92f)
    val bgBrush = remember(isGhost, effectiveBgOpacity, tintColor, haloFrac) {
        if (isGhost) {
            val innerAlpha = (0.48f * haloFrac).coerceIn(0f, 0.56f)
            val midAlpha = (0.22f * haloFrac).coerceIn(0f, 0.30f)
            Brush.radialGradient(
                colors = listOf(tintColor.copy(alpha = innerAlpha), tintColor.copy(alpha = midAlpha), Color.Transparent)
            )
        } else {
            val solid = tintColor.copy(alpha = effectiveBgOpacity.coerceIn(0f, 0.90f))
            Brush.linearGradient(colors = listOf(solid, solid))
        }
    }
    val borderStroke = when {
        !config.clickThrough -> BorderStroke(1.2.dp, Color(0xFFD0BCFF).copy(alpha = 0.72f))
        config.borderWidthDp > 0.05f -> BorderStroke(
            config.borderWidthDp.dp,
            (if (useDarkInk) Color.Black else Color.White).copy(alpha = if (isGhost) 0.26f else 0.22f)
        )
        autoAdj.activeBorderAlpha > 0.01f -> BorderStroke(
            0.7.dp,
            (if (useDarkInk) Color.Black else Color.White).copy(alpha = autoAdj.activeBorderAlpha)
        )
        !isGhost -> BorderStroke(
            0.8.dp,
            (if (useDarkInk) Color.Black else Color.White).copy(alpha = (effectiveBgOpacity * 0.24f).coerceIn(0.08f, 0.20f))
        )
        else -> null
    }
    val textShadow = remember(isGhost, haloFrac, useDarkInk) {
        if (haloFrac > 0.02f) {
            Shadow(
                color = (if (useDarkInk) Color.White else Color.Black).copy(alpha = (1.0f * haloFrac).coerceIn(0f, 1f)),
                offset = Offset(0f, 1.0f),
                blurRadius = (1.6f + 3.0f * haloFrac)
            )
        } else {
            null
        }
    }

    val valueFontWeight = when (config.fontWeight) {
        400 -> FontWeight.Normal
        600 -> FontWeight.SemiBold
        else -> FontWeight.Bold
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
    val valueStyle = remember(baseFontSp, textShadow, valueFontWeight) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = valueFontWeight,
            fontSize = baseFontSp,
            shadow = textShadow,
            fontFeatureSettings = "tnum"
        )
    }

    val padH = ((if (isPill) max(10f, config.padHDp + 3f) else config.padHDp.toFloat()) * effScale).dp
    val padV = ((if (isPill) 4f else 4.5f) * effScale).dp
    val dividerColor = Color.White.copy(alpha = if (isGhost) 0.28f else 0.16f)
    val colGap = (config.columnGapDp.toFloat() * gapScale).dp
    val rowGap = (config.rowGapDp.toFloat() * gapScale).dp

    Surface(
        modifier = modifier.graphicsLayer { alpha = effectiveAlpha },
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
                            text = config.headerText.take(16).ifBlank { "LYNX RTSS" },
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
                                        showUnits = config.showUnits,
                                        override = metricOverrides[spec.metric.key],
                                        labelStyle = labelStyle,
                                        valueStyle = valueStyle,
                                        strokePx = strokePx,
                                        outlineColor = outlineColor,
                                        useDarkInk = useDarkInk,
                                        align = config.columnAlign,
                                        isGhost = isGhost
                                    )
                                }
                            }
                            if (config.graphMode != HudOsdGraphMode.OFF) {
                                if (!isPill && config.columnDivider) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.75.dp)
                                            .height((config.graphHeightDp.toFloat() * effScale).dp)
                                            .background(dividerColor)
                                    )
                                }
                                FrametimeSparkline(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat() ?: (1000f / targetHz),
                                    targetHz = targetHz,
                                    config = config,
                                    isGhost = isGhost,
                                    width = ((if (isPill) 54f else 74f) * effScale).dp,
                                    height = (config.graphHeightDp.toFloat() * graphScaleMul).dp,
                                    isMiniaturePreview = isMiniaturePreview,
                                    effScale = effScale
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
                            if (config.graphMode != HudOsdGraphMode.OFF && config.graphPos == "top") {
                                OsdGraphSection(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat(),
                                    targetHz = targetHz,
                                    config = config,
                                    isGhost = isGhost,
                                    labelStyle = labelStyle,
                                    dividerColor = dividerColor,
                                    effScale = effScale,
                                    graphOnTop = true,
                                    isMiniaturePreview = isMiniaturePreview,
                                    gapScale = gapScale,
                                    graphScaleMul = graphScaleMul
                                )
                            }

                            OsdMultiColumnTable(
                                columns = columnBuckets.map { it.second },
                                originalColumnIndices = columnBuckets.map { it.first },
                                highlightColumnIndex = highlightColumnIndex,
                                snapshot = snapshot,
                                targetHz = targetHz,
                                config = config,
                                metricOverrides = metricOverrides,
                                colGap = colGap,
                                rowGap = rowGap,
                                labelStyle = labelStyle,
                                valueStyle = valueStyle,
                                strokePx = strokePx,
                                outlineColor = outlineColor,
                                useDarkInk = useDarkInk,
                                effScale = effScale,
                                dividerColor = if (useDarkInk) Color.Black.copy(alpha = 0.22f) else dividerColor,
                                isGhost = isGhost,
                                isMiniaturePreview = isMiniaturePreview,
                                gapScale = gapScale
                            )

                            if (config.graphMode != HudOsdGraphMode.OFF && config.graphPos != "top") {
                                OsdGraphSection(
                                    samples = snapshot.history,
                                    currentFtMs = snapshot[HudMetric.FRAME_TIME].value?.toFloat(),
                                    targetHz = targetHz,
                                    config = config,
                                    isGhost = isGhost,
                                    labelStyle = labelStyle,
                                    dividerColor = dividerColor,
                                    effScale = effScale,
                                    graphOnTop = false,
                                    isMiniaturePreview = isMiniaturePreview,
                                    gapScale = gapScale,
                                    graphScaleMul = graphScaleMul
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
    config: HudOsdConfig,
    metricOverrides: Map<String, HudOsdMetricOverride>,
    colGap: Dp,
    rowGap: Dp,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    strokePx: Float,
    outlineColor: Color = Color.Black.copy(alpha = 0.92f),
    useDarkInk: Boolean = false,
    effScale: Float,
    dividerColor: Color,
    isGhost: Boolean,
    originalColumnIndices: List<Int> = emptyList(),
    highlightColumnIndex: Int = -1,
    isMiniaturePreview: Boolean = false,
    gapScale: Float = max(0.8f, effScale)
) {
    if (columns.isEmpty()) return
    val baseMinW = config.colMinWidthDp.toFloat().coerceIn(44f, 116f)
    val cellMinWidth = when {
        config.columnAlign == HudOsdColumnAlign.STACKED -> (minOf(baseMinW, 56f) * effScale).dp
        config.labelMode == HudOsdLabelMode.VALUE_ONLY -> (minOf(baseMinW, 44f) * effScale).dp
        config.labelMode == HudOsdLabelMode.FULL -> (maxOf(baseMinW, 98f) * effScale).dp
        else -> (baseMinW * effScale).dp
    }
    val rowCount = columns.maxOfOrNull { it.size } ?: 0
    val halfGap = (colGap / 2f).coerceAtLeast(if (isMiniaturePreview) 0.6.dp else 2.dp)
    val cellVertPad = (if (isMiniaturePreview) 0.8f * effScale else 0.8f).dp

    Column(modifier = Modifier.fillMaxWidth()) {
        for (r in 0 until rowCount) {
            if (r > 0 && config.rowDivider) {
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
                    if (c > 0 && config.columnDivider) {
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
                            scheme = config.colorScheme,
                            labelMode = config.labelMode,
                            align = config.columnAlign,
                            showUnits = config.showUnits,
                            override = metricOverrides[spec.metric.key],
                            labelStyle = labelStyle,
                            valueStyle = valueStyle,
                            strokePx = strokePx,
                            outlineColor = outlineColor,
                            useDarkInk = useDarkInk,
                            isGhost = isGhost,
                            effScale = effScale,
                            gapScale = gapScale,
                            modifier = Modifier
                                .then(focusMod)
                                .widthIn(min = cellMinWidth)
                                .padding(start = startPad, end = endPad, top = cellVertPad, bottom = cellVertPad)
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
private fun OsdCrispText(
    text: String,
    style: TextStyle,
    strokePx: Float,
    outlineColor: Color = Color.Black.copy(alpha = 0.92f),
    textAlign: TextAlign = TextAlign.Unspecified
) {
    if (strokePx > 0.25f) {
        Box {
            Text(
                text = text,
                style = style.copy(
                    color = outlineColor,
                    shadow = null,
                    drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round)
                ),
                maxLines = 1,
                softWrap = false,
                textAlign = textAlign
            )
            Text(
                text = text,
                style = style,
                maxLines = 1,
                softWrap = false,
                textAlign = textAlign
            )
        }
    } else {
        Text(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
            textAlign = textAlign
        )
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
    showUnits: Boolean,
    override: HudOsdMetricOverride?,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    strokePx: Float,
    outlineColor: Color = Color.Black.copy(alpha = 0.92f),
    useDarkInk: Boolean = false,
    isGhost: Boolean,
    effScale: Float,
    gapScale: Float = max(0.8f, effScale),
    modifier: Modifier = Modifier
) {
    val labelText = HudOsdPolicy.resolveLabelText(spec, labelMode, override)
    val lblColor = if (useDarkInk && scheme != HudOsdColorScheme.NEON) {
        Color(0xFF1F2937)
    } else {
        Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
            .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFEFF3F8) else Color(0xFFCBD5E1) }
    }
    val rawValColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme, override))
    val valColor = if (useDarkInk && (scheme == HudOsdColorScheme.MONO || rawValColor == Color(HudOsdPolicy.COLOR_SLATE) || rawValColor == Color(HudOsdPolicy.COLOR_WHITE))) {
        Color(0xFF0B0F17)
    } else {
        rawValColor
    }
    val valueText = HudOsdPolicy.formatCompactValue(spec.metric, reading, showUnits, override)

    if (align == HudOsdColumnAlign.STACKED && labelText.isNotEmpty()) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OsdCrispText(
                text = labelText,
                style = labelStyle.copy(color = lblColor, fontSize = (labelStyle.fontSize.value * 0.86f).sp),
                strokePx = strokePx * 0.85f,
                outlineColor = outlineColor
            )
            OsdCrispText(
                text = valueText,
                style = valueStyle.copy(color = valColor),
                strokePx = strokePx,
                outlineColor = outlineColor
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
                OsdCrispText(
                    text = labelText,
                    style = labelStyle.copy(color = lblColor),
                    strokePx = strokePx * 0.85f,
                    outlineColor = outlineColor
                )
                Spacer(Modifier.width((5f * gapScale).dp))
            }
            OsdCrispText(
                text = valueText,
                style = valueStyle.copy(color = valColor),
                strokePx = strokePx,
                outlineColor = outlineColor,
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
    showUnits: Boolean,
    override: HudOsdMetricOverride?,
    align: HudOsdColumnAlign,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    strokePx: Float,
    outlineColor: Color = Color.Black.copy(alpha = 0.92f),
    useDarkInk: Boolean = false,
    isGhost: Boolean
) {
    val labelText = HudOsdPolicy.resolveLabelText(spec, labelMode, override)
    val lblColor = if (useDarkInk && scheme != HudOsdColorScheme.NEON) {
        Color(0xFF1F2937)
    } else {
        Color(HudOsdPolicy.resolveLabelColorArgb(spec, scheme))
            .let { if (scheme == HudOsdColorScheme.NEON) it else if (isGhost) Color(0xFFEFF3F8) else Color(0xFFCBD5E1) }
    }
    val rawValColor = Color(HudOsdPolicy.resolveValueColorArgb(spec.metric, reading, targetHz, scheme, override))
    val valColor = if (useDarkInk && (scheme == HudOsdColorScheme.MONO || rawValColor == Color(HudOsdPolicy.COLOR_SLATE) || rawValColor == Color(HudOsdPolicy.COLOR_WHITE))) {
        Color(0xFF0B0F17)
    } else {
        rawValColor
    }
    val valueText = HudOsdPolicy.formatCompactValue(spec.metric, reading, showUnits, override)
    if (align == HudOsdColumnAlign.STACKED && labelText.isNotEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            OsdCrispText(labelText, labelStyle.copy(color = lblColor, fontSize = (labelStyle.fontSize.value * 0.82f).sp), strokePx * 0.8f, outlineColor = outlineColor)
            OsdCrispText(valueText, valueStyle.copy(color = valColor), strokePx, outlineColor = outlineColor)
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (labelText.isNotEmpty()) {
                OsdCrispText(labelText, labelStyle.copy(color = lblColor), strokePx * 0.8f, outlineColor = outlineColor)
            }
            OsdCrispText(valueText, valueStyle.copy(color = valColor), strokePx, outlineColor = outlineColor)
        }
    }
}

@Composable
private fun OsdGraphSection(
    samples: List<Float>,
    currentFtMs: Float?,
    targetHz: Float,
    config: HudOsdConfig,
    isGhost: Boolean,
    labelStyle: TextStyle,
    dividerColor: Color,
    effScale: Float,
    graphOnTop: Boolean,
    isMiniaturePreview: Boolean = false,
    gapScale: Float = max(0.8f, effScale),
    graphScaleMul: Float = max(0.72f, effScale)
) {
    val ftVal = currentFtMs?.takeIf { it.isFinite() && it > 0f } ?: (1000f / targetHz.coerceAtLeast(30f))
    val showMeta = config.graphMeta || !config.zeroChrome
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (graphOnTop) 0.dp else (4f * gapScale).dp,
                bottom = if (graphOnTop) (4f * gapScale).dp else 0.dp
            )
    ) {
        if (!graphOnTop) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isMiniaturePreview) 0.5.dp else 0.75.dp)
                    .background(dividerColor)
            )
            Spacer(Modifier.height((3f * gapScale).dp))
        }
        if (showMeta) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = (if (isMiniaturePreview) 2f * gapScale else 2f).dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "FRAMETIME · ${config.graphSamples}",
                    style = labelStyle.copy(fontSize = (7.3f * effScale).sp, color = Color(0xFF94A3B8)),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    String.format(java.util.Locale.US, "%.1f ms", ftVal),
                    style = labelStyle.copy(fontSize = (7.3f * effScale).sp, color = Color(0xFFCBD5E1)),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        FrametimeSparkline(
            samples = samples,
            currentFtMs = ftVal,
            targetHz = targetHz,
            config = config,
            isGhost = isGhost,
            width = null,
            height = (config.graphHeightDp.toFloat() * graphScaleMul).dp,
            isMiniaturePreview = isMiniaturePreview,
            effScale = effScale
        )
        if (graphOnTop) {
            Spacer(Modifier.height((3f * gapScale).dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isMiniaturePreview) 0.5.dp else 0.75.dp)
                    .background(dividerColor)
            )
        }
    }
}

@Composable
private fun FrametimeSparkline(
    samples: List<Float>,
    currentFtMs: Float,
    targetHz: Float,
    config: HudOsdConfig,
    isGhost: Boolean,
    width: Dp?,
    height: Dp,
    isMiniaturePreview: Boolean = false,
    effScale: Float = 1f
) {
    val maxSampleCount = config.graphSamples.coerceIn(30, 120)
    val cleanSamples = remember(samples, currentFtMs, maxSampleCount) {
        val raw = samples.filter { it.isFinite() && it > 0f }.takeLast(maxSampleCount)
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
        val maxMs = when (config.graphScale) {
            "16.6" -> 16.6f
            "33.3" -> 33.3f
            "50" -> 50f
            else -> max(24f, max(idealMs * 2.2f, cleanSamples.maxOrNull() ?: 24f))
        }
        val padY = (if (isMiniaturePreview) 2f * effScale.coerceAtLeast(0.35f) else 2f).dp.toPx()
        val plotH = (h - padY * 2f).coerceAtLeast(2f)

        val targetLineMs = if (config.graphTargetFps > 0) 1000f / config.graphTargetFps.toFloat() else idealMs
        val targetLineY = h - padY - (targetLineMs / maxMs).coerceIn(0f, 1f) * plotH
        drawLine(
            color = if (config.graphTargetFps > 0) Color(0x99FBBF24) else Color.White.copy(alpha = 0.20f),
            start = Offset(0f, targetLineY),
            end = Offset(w, targetLineY),
            strokeWidth = if (config.graphTargetFps > 0) 1.3f else 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        )

        if (config.graphMode == HudOsdGraphMode.BARS) {
            val bw = w / cleanSamples.size.toFloat()
            val gap = (bw * 0.22f).coerceAtMost(2f)
            cleanSamples.forEachIndexed { idx, v ->
                val frac = (v / maxMs).coerceIn(0.06f, 1f)
                val bh = frac * plotH
                val barColor = Color(HudOsdPolicy.sampleColorArgb(v, targetHz, config.colorScheme))
                drawRect(
                    color = barColor,
                    topLeft = Offset(idx * bw, h - padY - bh),
                    size = Size((bw - gap).coerceAtLeast(1.2f), bh)
                )
            }
        } else {
            val strokeColor = Color(HudOsdPolicy.sampleColorArgb(currentFtMs, targetHz, config.colorScheme))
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
                style = Stroke(width = (if (isMiniaturePreview) 1.6f * effScale.coerceAtLeast(0.45f) else 1.6f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
