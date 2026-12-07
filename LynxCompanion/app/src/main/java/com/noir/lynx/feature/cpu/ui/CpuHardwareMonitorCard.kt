package com.noir.lynx.feature.cpu.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*

/**
 * CpuHardwareMonitorCard — Redesigned Master CPU Monitor & Silicon Telemetry.
 *
 * Standards:
 * 1. Master Telemetry Hero: High-precision Bezier waveform with 30s min/avg/max tracking.
 * 2. 8-Core Bento Matrix: Tactile 2x4 core chips with Little/Big role markers, MHz, and load bars.
 * 3. Hotplug Safety: Protected Core 0 notice and explicit confirmation modal with haptics.
 * 4. Structured Process & Topology Sub-cards: Sentence case, clean tabular figures, zero visual slop.
 */
@Composable
fun CpuHardwareMonitorCard(
    uiState: LynxUiState,
    onToggleCore: (CpuCoreInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CpuTelemetryHeroCard(
            uiState = uiState,
            onToggleCore = onToggleCore
        )

        TopProcessListCard(
            procs = uiState.topCpuProcesses,
            clusters = uiState.clusters
        )

        CpuTopologySpecCard(
            socPlatform = uiState.socPlatformName,
            socTopology = uiState.socTopology,
            clusters = uiState.clusters,
            siliconDetails = uiState.siliconTopologyDetails,
            uiState = uiState
        )
    }
}

@Composable
fun CpuTelemetryHeroCard(
    uiState: LynxUiState,
    onToggleCore: (CpuCoreInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val cores = uiState.cpuCores
    val history = uiState.cpuLoadHistory
    val curLoad = uiState.totalCpuLoadPercent.coerceIn(0, 100)
    val minVal = if (history.isNotEmpty()) history.minOrNull() ?: curLoad else curLoad
    val maxVal = if (history.isNotEmpty()) history.maxOrNull() ?: curLoad else curLoad
    val avgVal = if (history.isNotEmpty()) history.average().toInt() else curLoad

    var showCore0Notice by remember { mutableStateOf(false) }
    var pendingHotplugCore by remember { mutableStateOf<CpuCoreInfo?>(null) }

    val temp = uiState.resolveCpuTempC()
    val onlineCores = cores.filter { it.isOnline }
    val avgMhz = if (onlineCores.isNotEmpty()) onlineCores.map { it.curFreqKhz / 1000 }.average().toInt() else 0
    val peakMhz = uiState.clusters.map { it.curMax / 1000 }.maxOrNull() ?: 0

    val (loadCategoryLabel, loadCategoryColor) = when {
        curLoad <= 25 -> Pair("Beban Ringan", AccentGreen)
        curLoad <= 65 -> Pair("Beban Optimal", primaryAccent)
        curLoad <= 85 -> Pair("Beban Tinggi", AccentOrange)
        else -> Pair("Beban Puncak", AccentRed)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Analytics, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Aktivitas CPU Langsung", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text("Pemantauan frekuensi dan beban per inti", fontSize = 11.sp, color = TextSecondary)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = SemanticSafe.copy(alpha = 0.14f),
                    border = BorderStroke(0.6.dp, SemanticSafe.copy(alpha = 0.35f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(SemanticSafe))
                        Text("Aktif", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SemanticSafe)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$curLoad",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = TextPrimary,
                            lineHeight = 36.sp
                        )
                        Text(
                            text = "%",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 3.dp, start = 2.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(loadCategoryColor))
                        Spacer(Modifier.width(5.dp))
                        Text(loadCategoryLabel, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = loadCategoryColor)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.6.dp, BorderSubtle)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            val tempColor = when {
                                temp <= 0 -> TextPrimary
                                temp >= 60 -> SemanticDanger
                                temp >= 45 -> SemanticWarn
                                else -> SemanticSafe
                            }
                            Text("Suhu:", fontSize = 11.sp, color = TextSecondary)
                            Text(if (temp > 0) "${temp}°C" else "--", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = tempColor)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Rata-rata:", fontSize = 11.sp, color = TextSecondary)
                            Text("$avgMhz MHz", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = TextPrimary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Puncak:", fontSize = 11.sp, color = TextSecondary)
                            Text(if (peakMhz > 0) "$peakMhz MHz" else "--", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = primaryAccent)
                        }
                    }
                }
            }

            val gridColor = BorderSubtle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0 || h <= 0) return@Canvas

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
                            val prevLoad = points[i - 1]
                            val prevNormY = (1f - (prevLoad.coerceIn(0, 100) / 100f)) * (h - 8f) + 4f
                            val prevX = (i - 1) * stepX
                            val cx1 = prevX + (x - prevX) / 2f
                            val cy1 = prevNormY
                            val cx2 = prevX + (x - prevX) / 2f
                            val cy2 = normY
                            path.cubicTo(cx1, cy1, cx2, cy2, x, normY)
                            fillPath.cubicTo(cx1, cy1, cx2, cy2, x, normY)
                        }
                    }

                    fillPath.lineTo(w, h)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(primaryAccent.copy(alpha = 0.30f), primaryAccent.copy(alpha = 0.04f), Color.Transparent)
                        )
                    )
                    drawPath(path = path, color = primaryAccent, style = Stroke(width = 2f))

                    val lastX = w
                    val lastY = (1f - (curLoad / 100f)) * (h - 8f) + 4f
                    drawCircle(color = primaryAccent.copy(alpha = 0.3f), radius = 6f, center = Offset(lastX, lastY))
                    drawCircle(color = primaryAccent, radius = 3f, center = Offset(lastX, lastY))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Riwayat Beban (30 Detik)", fontSize = 11.sp, color = TextTertiary)
                Text("Min $minVal% • Avg $avgVal% • Max $maxVal%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = TextSecondary)
            }

            HorizontalDivider(color = BorderSubtle, thickness = 0.8.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Status Inti CPU (${if (cores.isNotEmpty()) cores.size else 8} Inti)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text("Ketuk inti untuk kelola daya", fontSize = 11.sp, color = TextTertiary)
            }

            val rows = cores.chunked(4)
            rows.forEach { quad ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quad.forEach { core ->
                        val parentCluster = uiState.clusters.find { it.containsCore(core.coreId) }
                        val roleBadge = when {
                            parentCluster?.role?.contains("Prime", true) == true -> "P"
                            parentCluster?.role?.contains("Mid", true) == true -> "M"
                            parentCluster?.role?.contains("Big", true) == true ||
                                parentCluster?.role?.contains("Perf", true) == true ||
                                (parentCluster?.id ?: 0) > 0 -> "B"
                            core.coreId >= 6 && uiState.clusters.isEmpty() -> "B"
                            else -> "L"
                        }
                        val coreAccent = if (!core.isOnline) TextTertiary else primaryAccent
                        val load = core.loadPercent.coerceIn(0, 100)

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 74.dp)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (core.coreId == 0) {
                                        showCore0Notice = true
                                    } else if (core.isSwitchable) {
                                        pendingHotplugCore = core
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "C${core.coreId}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (core.isOnline) coreAccent else TextSecondary
                                        )
                                        if (core.coreId == 0) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = null,
                                                tint = TextTertiary,
                                                modifier = Modifier.size(10.dp)
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = roleBadge,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp)
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(if (core.isOnline) SemanticSafe else SemanticDanger)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (core.isOnline) "${core.curFreqKhz / 1000}" else "Parkir",
                                    fontSize = if (core.isOnline) 12.5.sp else 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (core.isOnline) TextPrimary else SemanticDanger
                                )
                                if (core.isOnline) {
                                    Text("MHz", fontSize = 11.sp, color = TextSecondary, lineHeight = 12.sp)
                                }
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(BgElevated)
                                ) {
                                    if (core.isOnline) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(fraction = (load / 100f).coerceIn(0.04f, 1f))
                                                .fillMaxHeight()
                                                .background(coreAccent)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (core.isOnline) "$load%" else "--",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    color = if (core.isOnline) TextSecondary else TextTertiary
                                )
                            }
                        }
                    }
                    if (quad.size < 4) {
                        for (i in 0 until (4 - quad.size)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (pendingHotplugCore != null) {
        val core = pendingHotplugCore!!
        val willTurnOff = core.isOnline
        LynxConfirmDialog(
            title = if (willTurnOff) "Parkir Inti CPU ${core.coreId}?" else "Aktifkan Inti CPU ${core.coreId}?",
            message = if (willTurnOff) {
                "Inti CPU ${core.coreId} akan dinonaktifkan sementara untuk menghemat konsumsi daya. Anda dapat mengaktifkannya kembali kapan saja."
            } else {
                "Inti CPU ${core.coreId} akan diaktifkan kembali ke status siaga untuk memproses beban kerja komputasi."
            },
            confirmLabel = if (willTurnOff) "Nonaktifkan Inti" else "Aktifkan Inti",
            onConfirm = {
                val c = core
                pendingHotplugCore = null
                onToggleCore(c)
            },
            onDismiss = { pendingHotplugCore = null },
            icon = if (willTurnOff) Icons.Default.PowerSettingsNew else Icons.Default.Bolt,
            accentColor = if (willTurnOff) AccentOrange else AccentGreen
        )
    }

    if (showCore0Notice) {
        AlertDialog(
            onDismissRequest = { showCore0Notice = false },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Core 0 Terlindungi", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            },
            text = {
                Text(
                    "Core 0 berfungsi sebagai Master Core untuk sistem operasi Android dan kernel. Demi menjaga stabilitas serta responsivitas perangkat, Core 0 selalu dipertahankan aktif secara otomatis.",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showCore0Notice = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Mengerti", color = primaryAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}
