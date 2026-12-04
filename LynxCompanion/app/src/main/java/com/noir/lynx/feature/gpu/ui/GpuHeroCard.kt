package com.noir.lynx.feature.gpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.GpuInfo
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*

/**
 * GpuTelemetryStrip — Minimalist, Clean 1-Row Telemetry Bar for GPU Subscreen.
 * Replaces heavy nested boxes with an integrated, airy telemetry strip
 * separated by subtle hairline dividers (Anti AI-Slop / Anti-Badge Pile).
 */
@Composable
fun GpuTelemetryStrip(
    gpu: GpuInfo,
    renderer: String,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val displayEngine = if (renderer.isNotBlank() && renderer != "AUTO") renderer else "GL"
    val govShort = formatGpuGovernorShort(gpu.currentGovernor, gpu.platform)
    val wattage = gpu.dynamicWattage
    val wattText = String.format(java.util.Locale.US, "%.2f W", wattage)
    val vramText = if (gpu.vramUsageMb > 0) "${gpu.vramUsageMb} MB" else "Dinamis"

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.6.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GpuMetricItem(
                    label = "Engine",
                    value = displayEngine,
                    valueColor = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    color = BorderSubtle,
                    modifier = Modifier.height(22.dp).width(0.6.dp)
                )
                GpuMetricItem(
                    label = "Governor",
                    value = govShort,
                    valueColor = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = BorderSubtle, thickness = 0.6.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GpuMetricItem(
                    label = "Daya",
                    value = wattText,
                    valueColor = if (wattage > 2.5f) SemanticWarn else SemanticSafe,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    color = BorderSubtle,
                    modifier = Modifier.height(22.dp).width(0.6.dp)
                )
                GpuMetricItem(
                    label = "VRAM",
                    value = vramText,
                    valueColor = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Minimalist metric item with clean typography and no enclosing sub-boxes.
 */
@Composable
private fun GpuMetricItem(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label.uppercase(),
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.1).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Modal Bottom Sheet for selecting Min or Max GPU frequency.
 */
@Composable
fun GpuFrequencyPickerSheet(
    targetIsMin: Boolean,
    gpu: GpuInfo,
    onDismiss: () -> Unit,
    onSetFreq: (minMhz: Int?, maxMhz: Int?) -> Unit
) {
    val freqs = gpu.availFreqsMhz.sorted()
    val curFreq = if (targetIsMin) gpu.minFreqMhz else gpu.maxFreqMhz
    val cardAccent = MaterialTheme.colorScheme.primary

    LynxModalBottomSheet(
        title = if (targetIsMin) "Pilih Frekuensi Minimum GPU" else "Pilih Frekuensi Maksimum GPU",
        subtitle = "Tersedia ${freqs.size} step frekuensi OPP • Saat ini: $curFreq MHz",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            freqs.forEach { f ->
                val isSelected = f == curFreq
                Surface(
                    onClick = {
                        if (targetIsMin) {
                            val newMax = if (f > gpu.maxFreqMhz) f else gpu.maxFreqMhz
                            onSetFreq(f, newMax)
                        } else {
                            val newMin = if (f < gpu.minFreqMhz) f else gpu.minFreqMhz
                            onSetFreq(newMin, f)
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) cardAccent.copy(alpha = 0.12f) else BgCard,
                    border = BorderStroke(0.9.dp, if (isSelected) cardAccent.copy(alpha = 0.42f) else BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$f MHz",
                            color = if (isSelected) cardAccent else TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = cardAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
