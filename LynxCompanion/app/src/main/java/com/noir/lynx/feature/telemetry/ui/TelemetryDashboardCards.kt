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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.feature.thermal.model.ThermalSeverity
import com.noir.lynx.feature.thermal.model.ThermalZoneClassifier
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.memory.ui.formatZramGb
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

private fun clusterAccentFor(
    clusterIdx: Int,
    totalClusters: Int,
    isDark: Boolean,
    primary: Color
): Color {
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

private fun buildHardwareTelemetrySnapshot(
    tel: TelemetryData,
    clusters: List<CpuClusterInfo>,
    cpuCores: List<CpuCoreInfo>,
    isDark: Boolean,
    primaryColor: Color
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
            accent = clusterAccentFor(idx, totalClusters, isDark, primaryColor),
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
    fallbackGpuFreqMhz: Int = 0,
    gpuArchLabel: String = "",
    clusters: List<CpuClusterInfo> = emptyList(),
    cpuCores: List<CpuCoreInfo> = emptyList(),
    onOpenGpu: (() -> Unit)? = null,
    onOpenCpu: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()
    var selectedMode by rememberSaveable { mutableStateOf(TelemetryViewMode.RINGKAS) }
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primaryAccent = MaterialTheme.colorScheme.primary
    val (clusterSummaries, coreItems) = remember(tel.cpu, clusters, cpuCores, isDarkSurface, primaryAccent) {
        buildHardwareTelemetrySnapshot(tel, clusters, cpuCores, isDarkSurface, primaryAccent)
    }
    val effectiveGpuFreqMhz = if (tel.gpuFreq > 0) tel.gpuFreq else fallbackGpuFreqMhz
    val effectiveGpuLoad = (if (gpuLoad > 0) gpuLoad else tel.gpuBusy).coerceIn(0, 100)
    val peakCpuKhz = (coreItems.maxOfOrNull { it.freqKhz } ?: tel.cpu.maxOrNull() ?: 0L)
    val onlineCount = coreItems.count { it.isOnline }
    val totalCores = coreItems.size.coerceAtLeast(1)

    LynxCard(
        title = "Clock Hardware",
        icon = Icons.Default.Speed,
        accentColor = MaterialTheme.colorScheme.primary,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        compact = true,
        action = {
            TelemetryMiniModeSwitch(
                selected = selectedMode,
                onSelect = { selectedMode = it }
            )
        }
    ) {
        AnimatedContent(
            targetState = selectedMode,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            label = "TelemetryViewModeTransition"
        ) { mode ->
            when (mode) {
                TelemetryViewMode.RINGKAS -> {
                    HardwareMainHeroRow(
                        gpuFreqMhz = effectiveGpuFreqMhz,
                        gpuLoad = effectiveGpuLoad,
                        gpuArchLabel = gpuArchLabel,
                        peakCpuKhz = peakCpuKhz,
                        cpuLoad = cpuLoad.coerceIn(0, 100),
                        onlineCores = onlineCount,
                        totalCores = totalCores,
                        onOpenGpu = onOpenGpu,
                        onOpenCpu = onOpenCpu
                    )
                }
                TelemetryViewMode.KLUSTER -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        HardwareMainHeroRow(
                            gpuFreqMhz = effectiveGpuFreqMhz,
                            gpuLoad = effectiveGpuLoad,
                            gpuArchLabel = gpuArchLabel,
                            peakCpuKhz = peakCpuKhz,
                            cpuLoad = cpuLoad.coerceIn(0, 100),
                            onlineCores = onlineCount,
                            totalCores = totalCores,
                            onOpenGpu = onOpenGpu,
                            onOpenCpu = onOpenCpu
                        )
                        TelemetryKlusterGrid(
                            clusterSummaries = clusterSummaries,
                            onOpenCpu = onOpenCpu
                        )
                    }
                }
                TelemetryViewMode.INTI -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        HardwareMainHeroRow(
                            gpuFreqMhz = effectiveGpuFreqMhz,
                            gpuLoad = effectiveGpuLoad,
                            gpuArchLabel = gpuArchLabel,
                            peakCpuKhz = peakCpuKhz,
                            cpuLoad = cpuLoad.coerceIn(0, 100),
                            onlineCores = onlineCount,
                            totalCores = totalCores,
                            onOpenGpu = onOpenGpu,
                            onOpenCpu = onOpenCpu
                        )
                        TelemetryIntiClusterSummaryStrip(
                            clusterSummaries = clusterSummaries,
                            onOpenCpu = onOpenCpu
                        )
                        TelemetryIntiCoreGrid(
                            coreItems = coreItems,
                            onOpenCpu = onOpenCpu
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMiniModeSwitch(
    selected: TelemetryViewMode,
    onSelect: (TelemetryViewMode) -> Unit
) {
    val outerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    val outerBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    // Use Box + clickable directly instead of Surface(onClick) so Material3 does not force
    // a 48dp minimumInteractiveComponentSize that bloats this compact header pill.
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = outerColor,
        border = BorderStroke(0.6.dp, outerBorder)
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TelemetryViewMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(160),
                    label = "MiniTabBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent,
                    animationSpec = tween(160),
                    label = "MiniTabBorder"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextSecondary,
                    animationSpec = tween(160),
                    label = "MiniTabText"
                )
                val tabShape = RoundedCornerShape(7.dp)

                Box(
                    modifier = Modifier
                        .clip(tabShape)
                        .background(bgColor)
                        .then(
                            if (isSelected) Modifier.border(0.6.dp, borderColor, tabShape)
                            else Modifier
                        )
                        .clickable { onSelect(mode) }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        letterSpacing = (-0.15).sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

@Composable
private fun HardwareMainHeroRow(
    gpuFreqMhz: Int,
    gpuLoad: Int,
    gpuArchLabel: String,
    peakCpuKhz: Long,
    cpuLoad: Int,
    onlineCores: Int,
    totalCores: Int,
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
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // GPU Main Card (Upper = Clock MHz, Lower = Load Track + Pure Load Pill)
        val gpuInner: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Grafis (GPU)",
                        fontSize = 10.5.sp,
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
                        modifier = Modifier.size(14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (gpuFreqMhz > 0) "$gpuFreqMhz" else "—",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (gpuFreqMhz > 0) {
                        Text(
                            text = " MHz",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 2.dp, start = 2.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(5.dp))

                TelemetryProgressTrack(
                    fraction = (gpuLoad / 100f).coerceIn(0f, 1f),
                    accent = gpuAccent,
                    heightDp = 3f
                )
                Spacer(modifier = Modifier.height(4.dp))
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
                shape = RoundedCornerShape(12.dp),
                color = gpuContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.30f)),
                content = gpuInner
            )
        } else {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(12.dp),
                color = gpuContainer.copy(alpha = 0.24f),
                border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.30f)),
                content = gpuInner
            )
        }

        // CPU Main Card (Upper = Peak GHz Clock, Lower = Load Track + Pure Load Pill)
        val cpuInner: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 9.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Prosesor (CPU)",
                        fontSize = 10.5.sp,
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
                        modifier = Modifier.size(14.dp)
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (peakCpuKhz > 0L) formatClockGhz(peakCpuKhz) else "—",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        style = tnumStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (peakCpuKhz > 0L) {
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

                Spacer(modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.height(5.dp))

                TelemetryProgressTrack(
                    fraction = (cpuLoad / 100f).coerceIn(0f, 1f),
                    accent = cpuAccent,
                    heightDp = 3f
                )
                Spacer(modifier = Modifier.height(4.dp))
                TelemetryPureLoadPill(
                    loadPercent = cpuLoad,
                    rightText = "${onlineCores}/${totalCores} Inti",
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
                shape = RoundedCornerShape(12.dp),
                color = cpuContainer.copy(alpha = 0.26f),
                border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.30f)),
                content = cpuInner
            )
        } else {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(12.dp),
                color = cpuContainer.copy(alpha = 0.26f),
                border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.30f)),
                content = cpuInner
            )
        }
    }
}

@Composable
private fun TelemetryProgressTrack(
    fraction: Float,
    accent: Color,
    heightDp: Float = 3.5f
) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "LoadBarProgress"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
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
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = BorderStroke(0.6.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (loadPercent > 0) "Beban ${loadPercent}%" else "Siaga",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
            if (rightText.isNotBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = rightText,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor.copy(alpha = 0.85f),
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun TelemetryKlusterGrid(
    clusterSummaries: List<ResolvedClusterTelemetry>,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    // Bento 2-column grid (2+1 for 3 clusters, 2x2 for 4 clusters, 1x2 for 2 clusters),
    // compact proportions so sub-cluster cards stay visibly smaller than the GPU/CPU hero cards above.
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        clusterSummaries.chunked(2).forEach { rowClusters ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowClusters.forEach { cluster ->
                    val tileInner: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 5.5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.5.dp)
                                            .clip(CircleShape)
                                            .background(cluster.accent)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = cluster.displayTitle,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cluster.accent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = cluster.accent.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = cluster.cpusLabel,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = cluster.accent,
                                        style = tnumStyle,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = if (cluster.peakKhz > 0L) formatClockGhz(cluster.peakKhz) else "—",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        style = tnumStyle,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (cluster.peakKhz > 0L) {
                                        Text(
                                            text = " GHz",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(bottom = 1.dp, start = 2.dp),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    text = if (cluster.peakMhz > 0) "${cluster.peakMhz} MHz" else "Siaga",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextTertiary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            TelemetryProgressTrack(
                                fraction = cluster.fraction,
                                accent = cluster.accent,
                                heightDp = 2.5f
                            )

                            Spacer(modifier = Modifier.height(3.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (cluster.curMaxMhz > 0) "${cluster.curMinMhz}-${cluster.curMaxMhz} MHz" else "${cluster.coreCount} Inti",
                                    fontSize = 8.5.sp,
                                    color = TextSecondary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = cluster.gov,
                                    fontSize = 8.5.sp,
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
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(0.6.dp, cluster.accent.copy(alpha = 0.22f)),
                            content = tileInner
                        )
                    } else {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(0.6.dp, cluster.accent.copy(alpha = 0.22f)),
                            content = tileInner
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryIntiClusterSummaryStrip(
    clusterSummaries: List<ResolvedClusterTelemetry>,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    // Pilihan B style cluster summary strip + Max Clock & Scheduler/Governor (bento 2+1 for 3 clusters)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        clusterSummaries.chunked(2).forEach { rowClusters ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rowClusters.forEach { cluster ->
                    val maxClkGhz = if (cluster.curMaxMhz > 0) {
                        "${formatClockGhz(cluster.curMaxMhz * 1000L)}G"
                    } else "—"
                    val chipInner: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.5.dp)
                                            .clip(CircleShape)
                                            .background(cluster.accent)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${cluster.displayTitle} ${cluster.coreCount} Core",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cluster.accent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Text(
                                    text = if (cluster.peakKhz > 0L) "${formatClockGhz(cluster.peakKhz)}G" else "—",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Maks $maxClkGhz",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = cluster.gov,
                                    fontSize = 8.5.sp,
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
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(0.6.dp, cluster.accent.copy(alpha = 0.22f)),
                            content = chipInner
                        )
                    } else {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(0.6.dp, cluster.accent.copy(alpha = 0.22f)),
                            content = chipInner
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryIntiCoreGrid(
    coreItems: List<ResolvedCoreTelemetry>,
    onOpenCpu: (() -> Unit)?
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        coreItems.chunked(4).forEach { rowCores ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rowCores.forEach { core ->
                    val tileInner: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "C${core.coreId}",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(core.accent.copy(alpha = 0.85f))
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = core.shortCode,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = core.accent,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            val coreClockText = buildAnnotatedString {
                                if (core.isOnline) {
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                    ) {
                                        append("${core.mhz}")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextSecondary
                                        )
                                    ) {
                                        append(" MHz")
                                    }
                                } else {
                                    withStyle(
                                        SpanStyle(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextTertiary
                                        )
                                    ) {
                                        append(localizedUiText("OFF"))
                                    }
                                }
                            }
                            Text(
                                text = coreClockText,
                                style = tnumStyle,
                                maxLines = 1,
                                softWrap = false
                            )

                            Spacer(modifier = Modifier.height(3.5.dp))

                            TelemetryProgressTrack(
                                fraction = core.fraction,
                                accent = core.accent,
                                heightDp = 2f
                            )
                        }
                    }

                    if (onOpenCpu != null) {
                        Surface(
                            onClick = onOpenCpu,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(
                                0.6.dp,
                                if (core.isOnline) core.accent.copy(alpha = 0.22f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                            ),
                            content = tileInner
                        )
                    } else {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(
                                0.6.dp,
                                if (core.isOnline) core.accent.copy(alpha = 0.22f)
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

@Composable
fun TelemetryMemoryCard(
    telemetry: TelemetryData?,
    zramAlgo: String = "",
    onCleanRam: (() -> Unit)? = null,
    isCleaningRam: Boolean = false,
    onFlushZram: (() -> Unit)? = null,
    onStopFlushZram: (() -> Unit)? = null,
    isFlushingZram: Boolean = false,
    zramFlushProgress: ZramFlushProgress? = null,
    onOpenMemory: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()
    var localIsCleaning by remember { mutableStateOf(false) }
    var localIsFlushing by remember { mutableStateOf(false) }
    var localFlushProgress by remember { mutableStateOf<ZramFlushProgress?>(null) }
    var showZramFlushDialog by remember { mutableStateOf(false) }
    val isCleaning = isCleaningRam || localIsCleaning
    val isFlushing = isFlushingZram || localIsFlushing
    val activeFlushProgress = zramFlushProgress ?: localFlushProgress
    val coroutineScope = rememberCoroutineScope()

    val ramTotalMb = tel.ramTotalMb.coerceAtLeast(0)
    val ramUsedMb = tel.ramUsedMb.coerceIn(0, ramTotalMb.coerceAtLeast(1))
    val ramFraction = if (ramTotalMb > 0) (ramUsedMb.toFloat() / ramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val ramPercent = if (ramTotalMb > 0) (ramFraction * 100).toInt() else 0
    val freeRamMb = (ramTotalMb - ramUsedMb).coerceAtLeast(0)

    val isZramActive = tel.zramTotalMb > 0
    val zramTotalMb = tel.zramTotalMb.coerceAtLeast(0)
    val zramUsedMb = if (isZramActive) tel.zramUsedMb.coerceIn(0, zramTotalMb) else 0
    val zramFraction = if (isZramActive) (zramUsedMb.toFloat() / zramTotalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val zramPercent = if (isZramActive) (zramFraction * 100).toInt() else 0
    val freeZramMb = (zramTotalMb - zramUsedMb).coerceAtLeast(0)

    val primaryAccent = MaterialTheme.colorScheme.primary
    val tertiaryAccent = MaterialTheme.colorScheme.tertiary
    val ramAccent = if (ramPercent >= 90) SemanticWarn else primaryAccent
    val ramContainer = if (ramPercent >= 90) SemanticWarn.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
    val ramPillBg = if (ramPercent >= 90) SemanticWarn.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
    val ramPillText = if (ramPercent >= 90) SemanticWarn else MaterialTheme.colorScheme.onPrimaryContainer

    val hasHeadroomForFlush = freeRamMb >= (zramUsedMb + 512)
    val canFlushZram = isZramActive && zramUsedMb > 0

    if (showZramFlushDialog) {
        val message = if (hasHeadroomForFlush) {
            "ZRAM saat ini menampung ${formatZramGb(zramUsedMb)} ($zramUsedMb MB). Sisa RAM tersedia ${formatZramGb(freeRamMb)} ($freeRamMb MB), memenuhi cadangan aman minimal 512 MB.\n\nSeluruh data ZRAM akan didekompresi kembali ke RAM fisik lalu ZRAM dikosongkan ke 0 MB."
        } else {
            "Sisa RAM tersedia (${formatZramGb(freeRamMb)} / $freeRamMb MB) terlalu sempit untuk menarik ${formatZramGb(zramUsedMb)} ($zramUsedMb MB) isi ZRAM karena membutuhkan cadangan aman minimal 512 MB.\n\nBersihkan cache & proses latar RAM terlebih dahulu sebelum menarik ZRAM."
        }
        LynxConfirmDialog(
            title = if (hasHeadroomForFlush) "Tarik ZRAM ke RAM?" else "Headroom RAM Terlalu Sempit",
            message = message,
            confirmLabel = if (hasHeadroomForFlush) "Ya, Tarik Sekarang" else "Bersihkan RAM Dulu",
            icon = if (hasHeadroomForFlush) Icons.Default.Sync else Icons.Default.Warning,
            accentColor = if (hasHeadroomForFlush) tertiaryAccent else SemanticWarn,
            onConfirm = {
                showZramFlushDialog = false
                if (hasHeadroomForFlush) {
                    if (onFlushZram != null) {
                        onFlushZram()
                    } else {
                        coroutineScope.launch {
                            localIsFlushing = true
                            localFlushProgress = ZramFlushProgress(
                                initialUsedMb = zramUsedMb,
                                remainingMb = zramUsedMb
                            )
                            LynxRepository.flushZramToRam { progress ->
                                localFlushProgress = progress
                            }
                            localFlushProgress = null
                            localIsFlushing = false
                        }
                    }
                } else if (!isCleaning) {
                    if (onCleanRam != null) {
                        onCleanRam()
                    } else {
                        coroutineScope.launch {
                            localIsCleaning = true
                            LynxRepository.cleanRam()
                            localIsCleaning = false
                        }
                    }
                }
            },
            onDismiss = { showZramFlushDialog = false }
        )
    }

    LynxCard(
        title = "Alokasi Memori & ZRAM",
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
        // Row 1: Twin Symmetric Memory Bento Boxes (RAM Fisik & ZRAM Swap)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            MemoryBentoTile(
                label = "RAM Fisik",
                badgeText = "$ramPercent%",
                usedText = if (ramTotalMb > 0) formatZramGb(ramUsedMb, includeUnit = false, includeZeroDecimal = true) else "—",
                totalSuffix = if (ramTotalMb > 0) " / ${formatZramGb(ramTotalMb)}" else "",
                fraction = ramFraction,
                statusText = if (ramTotalMb > 0) "Sisa ${formatZramGb(freeRamMb)}" else "Memindai...",
                rightTag = if (ramPercent >= 90) "Padat" else "Aktif",
                accent = ramAccent,
                cardBgColor = ramContainer,
                pillBgColor = ramPillBg,
                pillTextColor = ramPillText,
                onClick = onOpenMemory,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )

            MemoryBentoTile(
                label = "ZRAM Swap",
                badgeText = if (isZramActive) "$zramPercent%" else "Off",
                usedText = if (isZramActive) formatZramGb(zramUsedMb, includeUnit = false, includeZeroDecimal = true) else "0 GB",
                totalSuffix = if (isZramActive) " / ${formatZramGb(zramTotalMb)}" else "",
                fraction = zramFraction,
                statusText = if (isZramActive) "Bebas ${formatZramGb(freeZramMb)}" else "Nonaktif",
                rightTag = if (isZramActive) zramAlgo.ifBlank { "Aktif" }.uppercase() else "0 MB",
                accent = tertiaryAccent,
                cardBgColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.26f),
                pillBgColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                pillTextColor = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onOpenMemory,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        // Optional Virtual Disk Swap Strip (rendered ONLY when extra swapfile/zswap > 64 MB is present)
        val hasDedicatedDiskSwap = (tel.swapTotalMb > tel.zramTotalMb && (tel.swapTotalMb - tel.zramTotalMb) >= 64) ||
                (tel.swapTotalMb > 0 && !isZramActive)
        if (hasDedicatedDiskSwap) {
            Spacer(modifier = Modifier.height(6.dp))
            val extraSwapTotal = if (isZramActive) tel.swapTotalMb - tel.zramTotalMb else tel.swapTotalMb
            val extraSwapUsed = if (isZramActive) (tel.swapUsedMb - tel.zramUsedMb).coerceAtLeast(0) else tel.swapUsedMb
            MemoryDiskSwapStrip(
                usedMb = extraSwapUsed,
                totalMb = extraSwapTotal,
                accent = primaryAccent
            )
        }

        Spacer(modifier = Modifier.height(7.dp))

        // Row 2: Dual Action Pills (Bersihkan RAM | Tarik ke RAM / Live Progress + Stop)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            MemoryActionPillButton(
                label = if (isCleaning) "Membersihkan..." else "Bersihkan RAM",
                icon = Icons.Default.DeleteSweep,
                isLoading = isCleaning,
                enabled = !isCleaning && !isFlushing,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                borderColor = primaryAccent.copy(alpha = 0.28f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = {
                    if (!isCleaning && !isFlushing) {
                        if (onCleanRam != null) {
                            onCleanRam()
                        } else {
                            coroutineScope.launch {
                                localIsCleaning = true
                                LynxRepository.cleanRam()
                                localIsCleaning = false
                            }
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )

            if (isFlushing) {
                val progressState = activeFlushProgress ?: ZramFlushProgress(
                    initialUsedMb = zramUsedMb,
                    remainingMb = zramUsedMb
                )
                ZramFlushProgressPillButton(
                    progress = progressState,
                    accent = tertiaryAccent,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.48f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    onStopFlush = {
                        if (onStopFlushZram != null) {
                            onStopFlushZram()
                        } else {
                            localFlushProgress = localFlushProgress?.copy(isStopping = true)
                            coroutineScope.launch { LynxRepository.stopFlushZramToRam() }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            } else {
                MemoryActionPillButton(
                    label = when {
                        !isZramActive -> "ZRAM Off"
                        zramUsedMb <= 0 -> "ZRAM Kosong"
                        else -> "Tarik ke RAM"
                    },
                    icon = Icons.Default.Sync,
                    isLoading = false,
                    enabled = canFlushZram && !isCleaning,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    borderColor = tertiaryAccent.copy(alpha = 0.28f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = {
                        if (canFlushZram && !isCleaning) {
                            showZramFlushDialog = true
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun MemoryBentoTile(
    label: String,
    badgeText: String,
    usedText: String,
    totalSuffix: String,
    fraction: Float,
    statusText: String,
    rightTag: String,
    accent: Color,
    cardBgColor: Color,
    pillBgColor: Color,
    pillTextColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 9.dp, vertical = 7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false
                )
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        style = tnumStyle,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            val metricText = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                ) {
                    append(usedText)
                }
                if (totalSuffix.isNotEmpty()) {
                    withStyle(
                        SpanStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )
                    ) {
                        append(localizedUiText(totalSuffix))
                    }
                }
            }
            Text(
                text = metricText,
                style = tnumStyle,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )

            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.height(5.dp))

            TelemetryProgressTrack(
                fraction = fraction,
                accent = accent,
                heightDp = 3f
            )

            Spacer(modifier = Modifier.height(4.dp))

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = pillBgColor,
                border = BorderStroke(0.6.dp, accent.copy(alpha = 0.22f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = statusText,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = pillTextColor,
                            style = tnumStyle,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                    if (rightTag.isNotBlank()) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = rightTag,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = pillTextColor.copy(alpha = 0.85f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            color = cardBgColor,
            border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f)),
            content = inner
        )
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            color = cardBgColor,
            border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f)),
            content = inner
        )
    }
}

@Composable
private fun MemoryDiskSwapStrip(
    usedMb: Int,
    totalMb: Int,
    accent: Color
) {
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val fraction = if (totalMb > 0) (usedMb.toFloat() / totalMb.toFloat()).coerceIn(0f, 1f) else 0f
    val pct = (fraction * 100).toInt()
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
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
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Swap Virtual Disk",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = "${formatZramGb(usedMb, includeUnit = false)} / ${formatZramGb(totalMb)} ($pct%)",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false
                )
            }
            TelemetryProgressTrack(
                fraction = fraction,
                accent = accent.copy(alpha = 0.65f),
                heightDp = 2.5f
            )
        }
    }
}

@Composable
private fun ZramFlushProgressPillButton(
    progress: ZramFlushProgress,
    accent: Color,
    containerColor: Color,
    contentColor: Color,
    onStopFlush: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    val animatedFraction by animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "zramFlushFraction"
    )
    val stopEnabled = !progress.isStopping && !progress.isFinalizing

    val titleText = when {
        progress.isStopping -> "Menghentikan..."
        progress.isFinalizing -> "Finalisasi..."
        else -> "Menarik ${progress.percent}%"
    }
    val etaLabel = formatFlushEtaCompact(progress.etaSeconds)
    val subText = when {
        progress.isStopping -> "${progress.remainingMb} MB tersisa"
        progress.isFinalizing -> "Reset & aktifkan swap"
        etaLabel != null -> "${progress.remainingMb} MB · $etaLabel"
        else -> "${progress.remainingMb} MB · hitung..."
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(0.7.dp, accent.copy(alpha = 0.36f), shape)
    ) {
        // Liquid background fill tracking live kernel progress
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(animatedFraction)
                .background(accent.copy(alpha = 0.22f))
                .align(Alignment.CenterStart)
        )

        // Subtle crisp bottom progress strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .align(Alignment.BottomStart)
                .background(accent.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .background(accent.copy(alpha = 0.85f))
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 4.dp, bottom = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = titleText,
                    fontSize = 10.sp,
                    lineHeight = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subText,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = contentColor.copy(alpha = 0.80f),
                    style = tnumStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clickable(enabled = stopEnabled, onClick = onStopFlush)
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = SemanticDanger.copy(alpha = if (stopEnabled) 0.16f else 0.08f),
                    border = BorderStroke(
                        0.7.dp,
                        SemanticDanger.copy(alpha = if (stopEnabled) 0.45f else 0.2f)
                    ),
                    modifier = Modifier.alpha(if (stopEnabled) 1f else 0.5f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Hentikan Penarikan"),
                            tint = SemanticDanger,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Stop",
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SemanticDanger,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

private fun formatFlushEtaCompact(seconds: Int?): String? {
    if (seconds == null || seconds <= 0) return null
    val m = seconds / 60
    val s = seconds % 60
    return when {
        m > 0 && s > 0 -> "~${m}m ${s}d"
        m > 0 -> "~${m}m"
        else -> "~${s}d"
    }
}

@Composable
private fun MemoryActionPillButton(
    label: String,
    icon: ImageVector,
    isLoading: Boolean,
    enabled: Boolean,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .alpha(if (enabled || isLoading) 1f else 0.45f)
            .clip(shape)
            .background(containerColor)
            .border(0.7.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 1.6.dp,
                    color = contentColor,
                    modifier = Modifier.size(13.dp)
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact 2x3 Dashboard thermal zone summary card keeping clean pill layout while
 * fixing cross-OEM domain classification, battery alias deduplication, calibrated
 * per-component severity coloring, and US-locale tabular temperature alignment.
 */
@Composable
fun TelemetryThermalCard(
    thermalZones: List<ThermalZoneInfo>,
    fallbackBatteryTempC: Float? = null,
    onOpenThermal: () -> Unit
) {
    val displaySensors = remember(thermalZones, fallbackBatteryTempC) {
        ThermalZoneClassifier.selectCompactThermalTiles(
            zones = thermalZones,
            fallbackBatteryTempC = fallbackBatteryTempC,
            maxCount = 6
        )
    }
    val tnumStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

    LynxCard(
        title = "Sensor Suhu Perangkat",
        icon = Icons.Default.Thermostat,
        accentColor = MaterialTheme.colorScheme.tertiary,
        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        compact = true,
        onClick = onOpenThermal,
        action = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Text(
                        text = "Detail",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    ) {
        if (displaySensors.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Thermostat,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sinkronisasi sensor termal kernel...",
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )
            }
        } else {
            displaySensors.chunked(2).forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { sensor ->
                        val tempColor = when (sensor.severity) {
                            ThermalSeverity.DANGER -> SemanticDanger
                            ThermalSeverity.WARN -> SemanticWarn
                            ThermalSeverity.SAFE -> SemanticSafe
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sensor.compactLabel,
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 6.dp)
                                )
                                Text(
                                    text = "${ThermalZoneClassifier.formatTempC(sensor.zone.tempC)}°C",
                                    color = tempColor,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = tnumStyle,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

