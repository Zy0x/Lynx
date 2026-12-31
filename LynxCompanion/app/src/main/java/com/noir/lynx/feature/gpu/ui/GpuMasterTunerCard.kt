package com.noir.lynx.feature.gpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.GpuInfo
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.theme.*

/**
 * GpuMasterTunerCard — Focused Clock OPP & Real-Time GPU Load Waveform Card.
 * Strict single-responsibility domain: clock frequency limits, clock lock,
 * live bezier load curve, and thermal throttle advisory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpuMasterTunerCard(
    gpu: GpuInfo,
    renderer: String = "",
    onSetFreq: (minMhz: Int?, maxMhz: Int?) -> Unit,
    onSetLock: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardAccent = colorScheme.primary
    var freqPickerTarget by remember { mutableStateOf<Boolean?>(null) }

    LynxCard(
        title = "Kontrol Clock OPP & Beban GPU",
        subtitle = "Grafik komputasi real-time dan batas frekuensi fisik GPU",
        icon = Icons.Default.SportsEsports,
        accentColor = cardAccent,
        modifier = modifier
    ) {
        if (gpu.isThrottled) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SemanticWarn.copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = SemanticWarn,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Pembatasan termal aktif: frekuensi disesuaikan otomatis demi stabilitas.",
                        color = colorScheme.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Compact Daya / VRAM / Engine / Governor strip
        GpuTelemetryStrip(
            gpu = gpu,
            renderer = renderer,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Real-Time GPU Load History Waveform Graph
        val history = gpu.gpuLoadHistory
        val curLoad = gpu.gpuLoadPercent.coerceIn(0, 100)
        val minVal = if (history.isNotEmpty()) history.minOrNull() ?: curLoad else curLoad
        val maxVal = if (history.isNotEmpty()) history.maxOrNull() ?: curLoad else curLoad
        val avgVal = if (history.isNotEmpty()) history.average().toInt() else curLoad

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = null,
                        tint = cardAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Beban Komputasi GPU",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                }
                Text(
                    text = "Min $minVal% • Rata $avgVal% • Maks $maxVal%",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }

            val gridColor = colorScheme.outlineVariant.copy(alpha = 0.55f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    drawLine(gridColor, start = Offset(0f, h * 0.25f), end = Offset(w, h * 0.25f), strokeWidth = 1f)
                    drawLine(gridColor, start = Offset(0f, h * 0.50f), end = Offset(w, h * 0.50f), strokeWidth = 1f)
                    drawLine(gridColor, start = Offset(0f, h * 0.75f), end = Offset(w, h * 0.75f), strokeWidth = 1f)

                    val points = if (history.size < 2) listOf(curLoad, curLoad) else history
                    val stepX = w / (points.size - 1).coerceAtLeast(1)
                    val path = Path()
                    val fillPath = Path()

                    points.forEachIndexed { i, load ->
                        val normY = (1f - (load.coerceIn(0, 100) / 100f)) * (h - 8f) + 4f
                        val x = i * stepX
                        if (i == 0) {
                            path.moveTo(x, normY)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, normY)
                        } else {
                            val prevNormY = (1f - (points[i - 1].coerceIn(0, 100) / 100f)) * (h - 8f) + 4f
                            val prevX = (i - 1) * stepX
                            val cx1 = prevX + (x - prevX) / 2f
                            path.cubicTo(cx1, prevNormY, cx1, normY, x, normY)
                            fillPath.cubicTo(cx1, prevNormY, cx1, normY, x, normY)
                        }
                    }

                    fillPath.lineTo(w, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                cardAccent.copy(alpha = 0.30f),
                                cardAccent.copy(alpha = 0.04f),
                                Color.Transparent
                            )
                        )
                    )
                    drawPath(
                        path = path,
                        color = cardAccent,
                        style = Stroke(width = 2.2f)
                    )

                    val lastY = (1f - (curLoad / 100f)) * (h - 8f) + 4f
                    drawCircle(color = cardAccent.copy(alpha = 0.28f), radius = 6f, center = Offset(w, lastY))
                    drawCircle(color = cardAccent, radius = 3f, center = Offset(w, lastY))
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
        Spacer(Modifier.height(10.dp))

        // Dual-Pill Frequency Selector (Min / Max) + Lock Button
        Text(
            "Rentang Frekuensi OPP GPU",
            color = colorScheme.onSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (gpu.availFreqsMhz.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { freqPickerTarget = true },
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Minimal", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                            Text(
                                "${gpu.minFreqMhz} MHz",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Surface(
                    onClick = { freqPickerTarget = false },
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(0.85.dp, cardAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Maksimal", fontSize = 11.sp, color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
                            Text(
                                "${gpu.maxFreqMhz} MHz",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                val isLocked = gpu.isLocked
                val lockColor = if (isLocked) SemanticWarn else colorScheme.onSurfaceVariant
                val lockBg = if (isLocked) SemanticWarn.copy(alpha = 0.14f) else colorScheme.surfaceContainerHigh
                val lockBorder = if (isLocked) SemanticWarn.copy(alpha = 0.6f) else colorScheme.outlineVariant.copy(alpha = 0.8f)

                Surface(
                    onClick = { onSetLock(!isLocked) },
                    shape = RoundedCornerShape(10.dp),
                    color = lockBg,
                    border = BorderStroke(if (isLocked) 1.dp else 0.75.dp, lockBorder),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = localizedUiText(if (isLocked) "Clock Terkunci" else "Buka Kunci Clock"),
                            tint = lockColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Tabel langkah clock fisik tidak diekspos oleh driver devfreq/emulator ini.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    if (freqPickerTarget != null) {
        GpuFrequencyPickerSheet(
            targetIsMin = freqPickerTarget == true,
            gpu = gpu,
            onDismiss = { freqPickerTarget = null },
            onSetFreq = onSetFreq
        )
    }
}
