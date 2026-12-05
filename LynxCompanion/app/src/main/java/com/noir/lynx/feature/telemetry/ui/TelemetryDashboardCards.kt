package com.noir.lynx.feature.telemetry.ui

import com.noir.lynx.core.locale.localizedUiText

import java.util.Locale
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import kotlinx.coroutines.launch
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.navigation.model.TuningCategory

// ============================================================
//  Live Hardware Telemetry Card — Luxury Bento-Box Layout
// ============================================================

import com.noir.lynx.ui.*

private enum class TelemetryViewMode(val label: String) {
    RINGKAS("Ringkas"),
    KLUSTER("Kluster"),
    INTI("Inti")
}

private data class ResolvedCoreTelemetry(
    val coreId: Int,
    val clusterIdx: Int,
    val shortCode: String,
    val accent: Color,
    val freqKhz: Long,
    val mhz: Int,
    val isOnline: Boolean,
    val fraction: Float
)

private data class ResolvedClusterTelemetry(
    val id: Int,
    val shortCode: String,
    val displayTitle: String,
    val cpusLabel: String,
    val accent: Color,
    val peakKhz: Long,
    val peakMhz: Int,
    val curMinMhz: Int,
    val curMaxMhz: Int,
    val gov: String,
    val fraction: Float,
    val coreCount: Int
)

private fun formatClockGhz(freqKhz: Long): String {
    if (freqKhz <= 0L) return "0.00"
    return String.format(Locale.US, "%.2f", freqKhz / 1_000_000.0)
}

@Composable
private fun clusterAccentFor(clusterIdx: Int, totalClusters: Int): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = MaterialTheme.colorScheme.primary
    val green = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
    val amber = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val violet = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)

    return when {
        totalClusters <= 1 -> primary
        totalClusters == 2 -> if (clusterIdx == 0) primary else amber
        totalClusters == 3 -> when (clusterIdx) {
            0 -> green
            1 -> primary
            else -> amber
        }
        else -> when (clusterIdx % 4) {
            0 -> green
            1 -> primary
            2 -> violet
            else -> amber
        }
    }
}

private fun clusterMetaFor(clusterIdx: Int, totalClusters: Int, rawRole: String): Pair<String, String> {
    val shortCode = when {
        totalClusters <= 1 -> "U"
        totalClusters == 2 -> if (clusterIdx == 0) "L" else "B"
        totalClusters == 3 -> when (clusterIdx) {
            0 -> "L"
            1 -> "M"
            else -> "P"
        }
        else -> when (clusterIdx) {
            0 -> "L"
            1 -> "M1"
            2 -> "M2"
            else -> if (clusterIdx == totalClusters - 1) "P" else "C$clusterIdx"
        }
    }

    val cleanTitle = when {
        totalClusters <= 1 -> "Utama"
        totalClusters == 2 -> if (clusterIdx == 0) "Little" else "Big"
        totalClusters == 3 -> when (clusterIdx) {
            0 -> "Little"
            1 -> "Mid"
            else -> "Prime"
        }
        else -> when {
            clusterIdx == 0 -> "Little"
            clusterIdx == totalClusters - 1 -> "Prime"
            else -> "Mid $clusterIdx"
        }
    }

    val finalTitle = if (rawRole.contains("Prime", ignoreCase = true) && totalClusters > 2) {
        "Prime"
    } else {
        cleanTitle
    }
    return shortCode to finalTitle
}

@Composable
private fun buildHardwareTelemetrySnapshot(
    tel: TelemetryData,
    clusters: List<CpuClusterInfo>,
    cpuCores: List<CpuCoreInfo>
): Pair<List<ResolvedClusterTelemetry>, List<ResolvedCoreTelemetry>> {
    val totalCores = maxOf(tel.cpu.size, cpuCores.size, if (clusters.isNotEmpty()) 8 else 0).coerceAtLeast(1)

    val effectiveClusters = if (clusters.isNotEmpty()) {
        clusters
    } else {
        listOf(
            CpuClusterInfo(
                id = 0,
                role = "Utama",
                cpus = "0-${(totalCores - 1).coerceAtLeast(0)}",
                curMax = (tel.cpu.maxOrNull() ?: 2_000_000L).coerceAtLeast(1_000_000L),
                curGov = "schedutil"
            )
        )
    }

    val coreToClusterIdx = IntArray(totalCores) { 0 }
    for (coreId in 0 until totalCores) {
        val matched = effectiveClusters.indexOfFirst { it.containsCore(coreId) }
        coreToClusterIdx[coreId] = if (matched >= 0) matched else (effectiveClusters.lastIndex).coerceAtLeast(0)
    }

    val totalClusters = effectiveClusters.size
    val resolvedClusters = effectiveClusters.mapIndexed { idx, cluster ->
        val memberIds = (0 until totalCores).filter { coreToClusterIdx[it] == idx }
        val memberFreqs = memberIds.map { coreId ->
            val fromTel = tel.cpu.getOrElse(coreId) { 0L }
            if (fromTel > 0L) fromTel else cpuCores.getOrNull(coreId)?.takeIf { it.isOnline }?.curFreqKhz ?: 0L
        }
        val peakKhz = memberFreqs.maxOrNull() ?: 0L
        val maxScaleKhz = maxOf(
            cluster.curMax,
            cluster.availFreqs.maxOrNull() ?: 0L,
            peakKhz,
            1_000_000L
        )
        val (shortCode, title) = clusterMetaFor(idx, totalClusters, cluster.role)
        val cpusBadge = if (cluster.cpus.isNotBlank()) "C${cluster.cpus}" else "C${memberIds.firstOrNull() ?: 0}"
        val minMhz = ((if (cluster.curMin > 0L) cluster.curMin else (cluster.availFreqs.minOrNull() ?: 0L)) / 1000L).toInt()
        val maxMhz = (maxScaleKhz / 1000L).toInt()

        ResolvedClusterTelemetry(
            id = cluster.id,
            shortCode = shortCode,
            displayTitle = title,
            cpusLabel = cpusBadge,
            accent = clusterAccentFor(idx, totalClusters),
            peakKhz = peakKhz,
            peakMhz = (peakKhz / 1000L).toInt(),
            curMinMhz = minMhz,
            curMaxMhz = maxMhz,
            gov = cluster.curGov.ifBlank { "schedutil" },
            fraction = if (peakKhz > 0L) (peakKhz.toFloat() / maxScaleKhz.toFloat()).coerceIn(0.08f, 1f) else 0f,
            coreCount = memberIds.size.coerceAtLeast(1)
        )
    }

    val resolvedCores = (0 until totalCores).map { coreId ->
        val cIdx = coreToClusterIdx[coreId].coerceIn(0, resolvedClusters.lastIndex)
        val parent = resolvedClusters[cIdx]
        val fromTel = tel.cpu.getOrElse(coreId) { 0L }
        val coreModel = cpuCores.getOrNull(coreId)
        val freqKhz = if (fromTel > 0L) fromTel else coreModel?.takeIf { it.isOnline }?.curFreqKhz ?: 0L
        val isOnline = freqKhz > 0L && (coreModel?.isOnline != false)
        val maxScaleKhz = maxOf(parent.curMaxMhz * 1000L, coreModel?.maxFreqKhz ?: 0L, 1_000_000L)

        ResolvedCoreTelemetry(
            coreId = coreId,
            clusterIdx = cIdx,
            shortCode = parent.shortCode,
            accent = parent.accent,
            freqKhz = if (isOnline) freqKhz else 0L,
            mhz = if (isOnline) (freqKhz / 1000L).toInt() else 0,
            isOnline = isOnline,
            fraction = if (isOnline) (freqKhz.toFloat() / maxScaleKhz.toFloat()).coerceIn(0.12f, 1f) else 0f
        )
    }

    return resolvedClusters to resolvedCores
}

@Composable
fun TelemetryGaugesCard(
    telemetry: TelemetryData?,
    cpuLoad: Int = 0,
    gpuLoad: Int = 0,
    gpuArchLabel: String = "",
    clusters: List<CpuClusterInfo> = emptyList(),
    cpuCores: List<CpuCoreInfo> = emptyList(),
    onOpenGpu: (() -> Unit)? = null,
    onOpenCpu: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()
    var selectedMode by rememberSaveable { mutableStateOf(TelemetryViewMode.RINGKAS) }
    val (clusterSummaries, coreItems) = buildHardwareTelemetrySnapshot(tel, clusters, cpuCores)
    val effectiveGpuLoad = (if (gpuLoad > 0) gpuLoad else tel.gpuBusy).coerceIn(0, 100)
    val peakCpuKhz = (coreItems.maxOfOrNull { it.freqKhz } ?: tel.cpu.maxOrNull() ?: 0L)

    LynxCard(
        title = "Telemetri & Clock Hardware",
        icon = Icons.Default.Speed,
        accentColor = MaterialTheme.colorScheme.primary,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        compact = true
    ) {
        TelemetryModeSegmentedSwitch(
            selected = selectedMode,
            onSelect = { selectedMode = it }
        )

        Spacer(modifier = Modifier.height(10.dp))

        AnimatedContent(
            targetState = selectedMode,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            label = "TelemetryViewModeTransition"
        ) { mode ->
            when (mode) {
                TelemetryViewMode.RINGKAS -> TelemetryRingkasContent(
                    gpuFreqMhz = tel.gpuFreq,
                    gpuLoad = effectiveGpuLoad,
                    gpuArchLabel = gpuArchLabel,
                    peakCpuKhz = peakCpuKhz,
                    cpuLoad = cpuLoad.coerceIn(0, 100),
                    clusterSummaries = clusterSummaries,
                    coreItems = coreItems,
                    onOpenGpu = onOpenGpu,
                    onOpenCpu = onOpenCpu
                )
                TelemetryViewMode.KLUSTER -> TelemetryKlusterContent(
                    gpuFreqMhz = tel.gpuFreq,
                    gpuLoad = effectiveGpuLoad,
                    peakCpuKhz = peakCpuKhz,
                    cpuLoad = cpuLoad.coerceIn(0, 100),
                    clusterSummaries = clusterSummaries,
                    onOpenGpu = onOpenGpu,
                    onOpenCpu = onOpenCpu
                )
                TelemetryViewMode.INTI -> TelemetryIntiContent(
                    gpuFreqMhz = tel.gpuFreq,
                    gpuLoad = effectiveGpuLoad,
                    peakCpuKhz = peakCpuKhz,
                    cpuLoad = cpuLoad.coerceIn(0, 100),
                    coreItems = coreItems,
                    onOpenGpu = onOpenGpu,
                    onOpenCpu = onOpenCpu
                )
            }
        }
    }
}

@Composable
private fun TelemetryModeSegmentedSwitch(
    selected: TelemetryViewMode,
    onSelect: (TelemetryViewMode) -> Unit
) {
    val outerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    val outerBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = outerColor,
        border = BorderStroke(0.8.dp, outerBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TelemetryViewMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(180),
                    label = "SegmentBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "SegmentBorder"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextSecondary,
                    animationSpec = tween(180),
                    label = "SegmentText"
                )

                Surface(
                    onClick = { onSelect(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = bgColor,
                    border = if (isSelected) BorderStroke(0.8.dp, borderColor) else null
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryRingkasContent(
    gpuFreqMhz: Int,
    gpuLoad: Int,
    gpuArchLabel: String,
    peakCpuKhz: Long,
    cpuLoad: Int,
    clusterSummaries: List<ResolvedClusterTelemetry>,
    coreItems: List<ResolvedCoreTelemetry>,
    onOpenGpu: (() -> Unit)?,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val gpuAccent = MaterialTheme.colorScheme.primary
    val gpuContainer = MaterialTheme.colorScheme.primaryContainer
    val gpuOnContainer = MaterialTheme.colorScheme.onPrimaryContainer

    val cpuAccent = MaterialTheme.colorScheme.tertiary
    val cpuContainer = MaterialTheme.colorScheme.tertiaryContainer
    val cpuOnContainer = MaterialTheme.colorScheme.onTertiaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // GPU Bento Box (Upper = Clock, Lower = Pure Load)
        val gpuInner: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Grafis (GPU)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = gpuAccent,
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = if (onOpenGpu != null) Icons.Default.ChevronRight else Icons.Default.Memory,
                        contentDescription = null,
                        tint = gpuAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Clock Zone
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (gpuFreqMhz > 0) "$gpuFreqMhz" else "—",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (gpuFreqMhz > 0) {
                        Text(
                            text = " MHz",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 3.dp, start = 2.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(8.dp))

                // Distinct Load Zone (Bar + Pure Load Pill)
                TelemetryProgressTrack(
                    fraction = (gpuLoad / 100f).coerceIn(0f, 1f),
                    accent = gpuAccent
                )
                Spacer(modifier = Modifier.height(6.dp))
                TelemetryPureLoadPill(
                    loadPercent = gpuLoad,
                    rightText = gpuArchLabel.ifBlank { "GPU" },
                    dotColor = gpuAccent,
                    containerColor = gpuContainer.copy(alpha = 0.62f),
                    borderColor = gpuAccent.copy(alpha = 0.25f),
                    textColor = gpuOnContainer
                )
            }
        }

        if (onOpenGpu != null) {
            Surface(
                onClick = onOpenGpu,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = gpuContainer.copy(alpha = 0.22f),
                border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.28f)),
                content = gpuInner
            )
        } else {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = gpuContainer.copy(alpha = 0.22f),
                border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.28f)),
                content = gpuInner
            )
        }

        // CPU Bento Box (Upper = Clock + Equalizer + Cluster Clocks, Lower = Pure Load + Core Count)
        val onlineCount = coreItems.count { it.isOnline }
        val totalCores = coreItems.size.coerceAtLeast(1)

        val cpuInner: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Prosesor (CPU)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = cpuAccent,
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = if (onOpenCpu != null) Icons.Default.ChevronRight else Icons.Default.Speed,
                        contentDescription = null,
                        tint = cpuAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Clock Hero (2-decimal GHz for precise readability, e.g. 1.57 GHz)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (peakCpuKhz > 0L) formatClockGhz(peakCpuKhz) else "—",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (peakCpuKhz > 0L) {
                        Text(
                            text = " GHz",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 3.dp, start = 2.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // N-Core Mini Equalizer colored by cluster role
                CpuMiniEqualizerStrip(cores = coreItems)

                Spacer(modifier = Modifier.height(6.dp))

                // Cluster Clock Matrix (ONLY Clocks, 2-per-row -> ZERO truncation for 1-4 clusters)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    clusterSummaries.chunked(2).forEach { rowClusters ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rowClusters.forEach { cluster ->
                                val isSingleSpan = rowClusters.size == 1
                                val chipLabel = if (isSingleSpan) {
                                    "${cluster.displayTitle} ${formatClockGhz(cluster.peakKhz)}G"
                                } else {
                                    "${cluster.shortCode} ${formatClockGhz(cluster.peakKhz)}G"
                                }
                                ClusterClockMicroChip(
                                    text = chipLabel,
                                    accent = cluster.accent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(8.dp))

                // Distinct Load Zone (Bar + Pure Load Pill — never mixed with clocks)
                TelemetryProgressTrack(
                    fraction = (cpuLoad / 100f).coerceIn(0f, 1f),
                    accent = cpuAccent
                )
                Spacer(modifier = Modifier.height(6.dp))
                TelemetryPureLoadPill(
                    loadPercent = cpuLoad,
                    rightText = "${onlineCount}/${totalCores} Inti",
                    dotColor = cpuAccent,
                    containerColor = cpuContainer.copy(alpha = 0.65f),
                    borderColor = cpuAccent.copy(alpha = 0.25f),
                    textColor = cpuOnContainer
                )
            }
        }

        if (onOpenCpu != null) {
            Surface(
                onClick = onOpenCpu,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = cpuContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.28f)),
                content = cpuInner
            )
        } else {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = cpuContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.28f)),
                content = cpuInner
            )
        }
    }
}

@Composable
private fun CpuMiniEqualizerStrip(cores: List<ResolvedCoreTelemetry>) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            cores.forEach { core ->
                val animatedFraction by animateFloatAsState(
                    targetValue = if (core.isOnline) core.fraction.coerceIn(0.18f, 1f) else 0.12f,
                    animationSpec = tween(220),
                    label = "EqBar${core.coreId}"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(animatedFraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (core.isOnline) core.accent.copy(alpha = 0.90f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                )
            }
        }
    }
}

@Composable
private fun ClusterClockMicroChip(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.13f),
        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                letterSpacing = (-0.15).sp,
                style = tnumStyle,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun TelemetryProgressTrack(
    fraction: Float,
    accent: Color
) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "LoadBarProgress"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(accent)
        )
    }
}

@Composable
private fun TelemetryPureLoadPill(
    loadPercent: Int,
    rightText: String,
    dotColor: Color,
    containerColor: Color,
    borderColor: Color,
    textColor: Color
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = containerColor,
        border = BorderStroke(0.6.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (loadPercent > 0) "Beban ${loadPercent}%" else "Siaga",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
            if (rightText.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = rightText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor.copy(alpha = 0.85f),
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

@Composable
private fun CompactGpuCpuSummaryBar(
    gpuFreqMhz: Int,
    gpuLoad: Int,
    peakCpuKhz: Long,
    cpuLoad: Int,
    onOpenGpu: (() -> Unit)?,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val gpuAccent = MaterialTheme.colorScheme.primary
    val cpuAccent = MaterialTheme.colorScheme.tertiary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val gpuStrip: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(gpuAccent)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (gpuFreqMhz > 0) "GPU ${gpuFreqMhz}M" else "GPU —",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = if (gpuLoad > 0) "Beban ${gpuLoad}%" else "Siaga",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = gpuAccent,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (onOpenGpu != null) {
            Surface(
                onClick = onOpenGpu,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.7.dp, gpuAccent.copy(alpha = 0.28f)),
                content = gpuStrip
            )
        } else {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.7.dp, gpuAccent.copy(alpha = 0.28f)),
                content = gpuStrip
            )
        }

        val cpuStrip: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(cpuAccent)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (peakCpuKhz > 0L) "CPU ${formatClockGhz(peakCpuKhz)}G" else "CPU —",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = if (cpuLoad > 0) "Beban ${cpuLoad}%" else "Siaga",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cpuAccent,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (onOpenCpu != null) {
            Surface(
                onClick = onOpenCpu,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.7.dp, cpuAccent.copy(alpha = 0.28f)),
                content = cpuStrip
            )
        } else {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.7.dp, cpuAccent.copy(alpha = 0.28f)),
                content = cpuStrip
            )
        }
    }
}

@Composable
private fun TelemetryKlusterContent(
    gpuFreqMhz: Int,
    gpuLoad: Int,
    peakCpuKhz: Long,
    cpuLoad: Int,
    clusterSummaries: List<ResolvedClusterTelemetry>,
    onOpenGpu: (() -> Unit)?,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactGpuCpuSummaryBar(
            gpuFreqMhz = gpuFreqMhz,
            gpuLoad = gpuLoad,
            peakCpuKhz = peakCpuKhz,
            cpuLoad = cpuLoad,
            onOpenGpu = onOpenGpu,
            onOpenCpu = onOpenCpu
        )

        clusterSummaries.chunked(2).forEach { rowClusters ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowClusters.forEach { cluster ->
                    val tileInner: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(cluster.accent)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = cluster.displayTitle,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cluster.accent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = cluster.accent.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = cluster.cpusLabel,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = cluster.accent,
                                        style = tnumStyle,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = if (cluster.peakKhz > 0L) formatClockGhz(cluster.peakKhz) else "—",
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        style = tnumStyle,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (cluster.peakKhz > 0L) {
                                        Text(
                                            text = " GHz",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(bottom = 2.dp, start = 2.dp),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    text = if (cluster.peakMhz > 0) "${cluster.peakMhz} MHz" else "Siaga",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextTertiary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            TelemetryProgressTrack(
                                fraction = cluster.fraction,
                                accent = cluster.accent
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (cluster.curMaxMhz > 0) "${cluster.curMinMhz}-${cluster.curMaxMhz} MHz" else "${cluster.coreCount} Inti",
                                    fontSize = 9.5.sp,
                                    color = TextSecondary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = cluster.gov,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cluster.accent,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (onOpenCpu != null) {
                        Surface(
                            onClick = onOpenCpu,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                            border = BorderStroke(0.7.dp, cluster.accent.copy(alpha = 0.25f)),
                            content = tileInner
                        )
                    } else {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                            border = BorderStroke(0.7.dp, cluster.accent.copy(alpha = 0.25f)),
                            content = tileInner
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryIntiContent(
    gpuFreqMhz: Int,
    gpuLoad: Int,
    peakCpuKhz: Long,
    cpuLoad: Int,
    coreItems: List<ResolvedCoreTelemetry>,
    onOpenGpu: (() -> Unit)?,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactGpuCpuSummaryBar(
            gpuFreqMhz = gpuFreqMhz,
            gpuLoad = gpuLoad,
            peakCpuKhz = peakCpuKhz,
            cpuLoad = cpuLoad,
            onOpenGpu = onOpenGpu,
            onOpenCpu = onOpenCpu
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            coreItems.chunked(4).forEach { rowCores ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowCores.forEach { core ->
                        val tileInner: @Composable () -> Unit = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 7.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "C${core.coreId}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextSecondary,
                                        style = tnumStyle,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = core.accent.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = core.shortCode,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = core.accent,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = if (core.isOnline) "${formatClockGhz(core.freqKhz)}G" else "OFF",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (core.isOnline) TextPrimary else TextTertiary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )

                                Text(
                                    text = if (core.isOnline) "${core.mhz} MHz" else "Parkir",
                                    fontSize = 9.sp,
                                    color = TextTertiary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )

                                Spacer(modifier = Modifier.height(5.dp))

                                TelemetryProgressTrack(
                                    fraction = core.fraction,
                                    accent = core.accent
                                )
                            }
                        }

                        if (onOpenCpu != null) {
                            Surface(
                                onClick = onOpenCpu,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f),
                                border = BorderStroke(
                                    0.6.dp,
                                    if (core.isOnline) core.accent.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                ),
                                content = tileInner
                            )
                        } else {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f),
                                border = BorderStroke(
                                    0.6.dp,
                                    if (core.isOnline) core.accent.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                ),
                                content = tileInner
                            )
                        }
                    }
                    repeat((4 - rowCores.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryMemoryCard(
    telemetry: TelemetryData?,
    onCleanRam: (() -> Unit)? = null,
    isCleaningRam: Boolean = false,
    onOpenMemory: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()
    var localIsCleaning by remember { mutableStateOf(false) }
    val isCleaning = isCleaningRam || localIsCleaning
    val coroutineScope = rememberCoroutineScope()

    LynxCard(
        title = "Alokasi Memori, ZRAM & Swap",
        icon = Icons.Default.Storage,
        accentColor = MaterialTheme.colorScheme.secondary,
        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        compact = true,
        onClick = onOpenMemory,
        action = if (onOpenMemory != null) {
            {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "Detail",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        } else null
    ) {
        val primaryAccent = MaterialTheme.colorScheme.primary
        val tertiaryAccent = MaterialTheme.colorScheme.tertiary
        val surfaceLowest = MaterialTheme.colorScheme.surfaceContainerLowest
        val ramProgress = if (tel.ramTotalMb > 0) {
            (tel.ramUsedMb.toFloat() / tel.ramTotalMb.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val ramPercent = if (tel.ramTotalMb > 0) (ramProgress * 100).toInt() else 0
        val freeRamMb = (tel.ramTotalMb - tel.ramUsedMb).coerceAtLeast(0)
        val ramBarTint = if (ramPercent >= 90) SemanticWarn else primaryAccent

        // ── 1. BAR RAM FISIK (Dominan & Menonjol) ────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = null,
                    tint = ramBarTint,
                    modifier = Modifier
                        .size(14.dp)
                        .padding(end = 4.dp)
                )
                Text(
                    text = "RAM Fisik",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    letterSpacing = 0.sp
                )
            }
            Text(
                text = "${tel.ramUsedMb} / ${tel.ramTotalMb} MB ($ramPercent%)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = ramBarTint
            )
        }

        Spacer(modifier = Modifier.height(5.5.dp))

        // Prominent Physical RAM Progress Bar with Quick Clean Icon Button on the Right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(surfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ramProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(ramBarTint.copy(alpha = 0.90f))
                )
            }

            Spacer(Modifier.width(8.dp))

            // Accessible clean RAM button (>= 44dp hit box)
            IconButton(
                onClick = {
                    if (!isCleaning) {
                        if (onCleanRam != null) {
                            onCleanRam()
                        } else {
                            coroutineScope.launch {
                                localIsCleaning = true
                                com.noir.lynx.data.LynxRepository.cleanRam()
                                localIsCleaning = false
                            }
                        }
                    }
                },
                modifier = Modifier.size(44.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        0.8.dp,
                        if (isCleaning) primaryAccent else primaryAccent.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (isCleaning) {
                            CircularProgressIndicator(
                                strokeWidth = 1.6.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = localizedUiText("Bersihkan RAM"),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.5.dp))

        Text(
            text = "Tersedia: $freeRamMb MB",
            fontSize = 11.sp,
            color = TextSecondary
        )

        // ── 2. ZRAM disk swap bar (dynamic calculation) ────────
        val isZramActive = tel.zramTotalMb > 0
        if (isZramActive) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            val zramProgress = (tel.zramUsedMb.toFloat() / tel.zramTotalMb.toFloat()).coerceIn(0f, 1f)
            val zramPercent = (zramProgress * 100).toInt()
            val freeZramMb = (tel.zramTotalMb - tel.zramUsedMb).coerceAtLeast(0)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = tertiaryAccent,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "ZRAM Swap",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "${tel.zramUsedMb} / ${tel.zramTotalMb} MB ($zramPercent%)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tertiaryAccent
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            // ZRAM Progress Bar (4.5.dp, Tertiary accent for visual distinction vs Primary RAM bar)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(surfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(zramProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(tertiaryAccent.copy(alpha = 0.90f))
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = "Bebas: $freeZramMb MB",
                fontSize = 11.sp,
                color = TextSecondary
            )
        } else if (tel.swapTotalMb == 0) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "ZRAM Swap",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "Nonaktif (0 MB)",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }

        // ── 3. Swap memory bar (dynamic disk swap calculation) ─
        val hasDedicatedDiskSwap = (tel.swapTotalMb > tel.zramTotalMb && (tel.swapTotalMb - tel.zramTotalMb) >= 64) ||
                (tel.swapTotalMb > 0 && !isZramActive)
        if (hasDedicatedDiskSwap) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            val extraSwapTotal = if (isZramActive) tel.swapTotalMb - tel.zramTotalMb else tel.swapTotalMb
            val extraSwapUsed = if (isZramActive) (tel.swapUsedMb - tel.zramUsedMb).coerceAtLeast(0) else tel.swapUsedMb
            val swapProgress = if (extraSwapTotal > 0) (extraSwapUsed.toFloat() / extraSwapTotal.toFloat()).coerceIn(0f, 1f) else 0f
            val swapPercent = (swapProgress * 100).toInt()
            val freeSwapMb = (extraSwapTotal - extraSwapUsed).coerceAtLeast(0)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "Swap Virtual Disk",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "$extraSwapUsed / $extraSwapTotal MB ($swapPercent%)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            // Swap Progress Bar (4.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(BgSurfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(swapProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(primaryAccent.copy(alpha = 0.55f))
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Bebas: $freeSwapMb MB",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Text(
                    text = "Paging Disk File",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

