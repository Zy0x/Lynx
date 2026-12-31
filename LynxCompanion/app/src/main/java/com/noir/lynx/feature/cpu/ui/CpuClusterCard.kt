package com.noir.lynx.feature.cpu.ui

import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.*

import java.util.Locale
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.feature.cpu.ui.cluster.dialogs.FrequencyPickerBottomSheet
import com.noir.lynx.feature.cpu.ui.cluster.dialogs.GovernorPickerBottomSheet
import com.noir.lynx.feature.cpu.ui.cluster.dialogs.QuickTunablesBottomSheet
import com.noir.lynx.feature.cpu.ui.cluster.dialogs.TunableEditDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompactClusterRow(
    cluster: CpuClusterInfo,
    governorTunables: Map<Int, List<GovernorTunable>>,
    cpuCores: List<CpuCoreInfo> = emptyList(),
    onFreqChange: (policyId: Int, minFreq: Long?, maxFreq: Long?) -> Unit,
    onGovChange: (policyId: Int, gov: String) -> Unit,
    onLoadTunables: (policyId: Int, gov: String) -> Unit,
    onTunableChange: (policyId: Int, gov: String, key: String, value: String) -> Unit,
    onLockToggle: (policyId: Int, isLock: Boolean, minFreq: Long, maxFreq: Long) -> Unit,
    onApplyGovernorPreset: ((policyId: Int, preset: String) -> Unit)? = null,
    onSetCustomRateLimits: ((policyId: Int, upUs: Long, downUs: Long) -> Unit)? = null,
    defaultExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var isExpanded by rememberSaveable(cluster.id) { mutableStateOf(defaultExpanded) }

    val clusterCores = remember(cpuCores, cluster) {
        cpuCores.filter { cluster.containsCore(it.coreId) }
    }
    val onlineCores = remember(clusterCores) { clusterCores.filter { it.isOnline } }
    val liveMhz = remember(onlineCores) {
        val peakKhz = onlineCores.maxOfOrNull { it.curFreqKhz } ?: 0L
        if (peakKhz > 0L) (peakKhz / 1000).toInt() else null
    }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val isPrimeCluster = cluster.role.contains("Prime", ignoreCase = true)
    val isMidCluster = cluster.role.contains("Mid", ignoreCase = true)
    val isPerfCluster = cluster.id > 0
    val clusterTitle = when {
        isPrimeCluster -> "Kluster Prime"
        isMidCluster -> "Kluster Menengah"
        isPerfCluster -> "Kluster $PERFORMA_LABEL"
        cluster.role.contains("Little", ignoreCase = true) || cluster.role.contains("Eff", ignoreCase = true) || cluster.id == 0 -> "Kluster Efisiensi"
        cluster.role.isNotBlank() -> "Kluster ${cluster.role}"
        else -> "Kluster ${cluster.id}"
    }
    val minMhz = (cluster.curMin / 1000).toInt()
    val maxMhz = (cluster.curMax / 1000).toInt()
    val minGhzStr = String.format(Locale.US, "%.2f", minMhz / 1000f)
    val maxGhzStr = String.format(Locale.US, "%.2f", maxMhz / 1000f)

    val govDisplayName = when (cluster.curGov.lowercase()) {
        "schedutil" -> "Seimbang (schedutil)"
        "walt" -> "WALT (walt)"
        "sugov_ext" -> "Adaptif (sugov_ext)"
        "energy_step" -> "Bertahap (energy_step)"
        "interactive" -> "Interaktif (interactive)"
        "ondemand" -> "Sesuai Beban (ondemand)"
        "conservative" -> "Konservatif (conservative)"
        "performance" -> "Maksimal (performance)"
        "powersave" -> "Hemat Daya (powersave)"
        else -> cluster.curGov
    }

    var freqPickerTarget by remember { mutableStateOf<Pair<CpuClusterInfo, Boolean>?>(null) }
    var govPickerTarget by remember { mutableStateOf<CpuClusterInfo?>(null) }
    var tunablesTarget by remember { mutableStateOf<CpuClusterInfo?>(null) }
    var editingTunable by remember { mutableStateOf<Triple<Int, String, GovernorTunable>?>(null) }

    val rotationAngle by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "clusterChevron"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row (Collapsed Summary stays clean & scannable)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isExpanded = !isExpanded
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    val clusterTileBg = if (isExpanded || cluster.isLocked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val clusterTileFg = if (isExpanded || cluster.isLocked) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        TextSecondary
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = clusterTileBg,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.DeveloperBoard,
                                contentDescription = null,
                                tint = clusterTileFg,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = clusterTitle,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            if (cluster.isLocked) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = localizedUiText("Terkunci"),
                                    tint = SemanticWarn,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        val coreCount = cluster.cpus.split(Regex("\\s+")).filter { it.isNotBlank() }.size
                        Text(
                            text = "$coreCount Inti • $minGhzStr–$maxGhzStr GHz • ${govDisplayName.substringBefore(" (")}",
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (liveMhz != null && liveMhz > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(primaryAccent)
                                )
                                Text(
                                    text = "$liveMhz MHz",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Tutup" else "Buka",
                                tint = if (isExpanded) primaryAccent else TextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .rotate(rotationAngle)
                            )
                        }
                    }
                }
            }

            // Expanded Granular Controls
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)

                    // 1. Rentang Frekuensi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Rentang Frekuensi",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = if (cluster.availFreqs.isEmpty()) "Policy ${cluster.id}" else "Policy ${cluster.id} • ${cluster.availFreqs.size} Langkah",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Min MHz Pill (distinct interactive surface with clear border)
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                freqPickerTarget = Pair(cluster, true)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDownward,
                                                contentDescription = null,
                                                tint = TextSecondary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "Minimal",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextSecondary
                                        )
                                        Text(
                                            text = "$minMhz MHz",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = TextPrimary
                                        )
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }

                        // Max MHz Pill (MD3 tonal primaryContainer for consistent contrast in Light/Dark)
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                freqPickerTarget = Pair(cluster, false)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "Maksimal",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        )
                                        Text(
                                            text = "$maxMhz MHz",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            }
                        }

                        // Thermal Lock Toggle (highlight only when actively locked)
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLockToggle(cluster.id, !cluster.isLocked, cluster.curMin, cluster.curMax)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (cluster.isLocked) SemanticWarn.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.7.dp,
                                if (cluster.isLocked) SemanticWarn.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                            ),
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (cluster.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = localizedUiText("Kunci Frekuensi"),
                                    tint = if (cluster.isLocked) SemanticWarn else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // 2. Gubernur & Parameter Lanjutan
                    Text(
                        text = "Responsivitas & Parameter",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                govPickerTarget = cluster
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = primaryAccent.copy(alpha = 0.14f),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Speed,
                                                contentDescription = null,
                                                tint = primaryAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = govDisplayName.substringBefore(" ("),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = cluster.curGov,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }

                        // Parameter Button
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLoadTunables(cluster.id, cluster.curGov)
                                tunablesTarget = cluster
                            },
                            modifier = Modifier.heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Parameter",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryAccent
                                )
                                Spacer(Modifier.width(5.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = primaryAccent.copy(alpha = 0.75f), modifier = Modifier.size(11.dp))
                            }
                        }
                    }

                    // Calm inline status hint when frequency lock is active
                    if (cluster.isLocked) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = SemanticWarn, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Batas frekuensi dikunci manual pada $minMhz–$maxMhz MHz.",
                                fontSize = 11.sp,
                                color = SemanticWarn,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }

    freqPickerTarget?.let { (targetCluster, isMinPicker) ->
        FrequencyPickerBottomSheet(
            cluster = targetCluster,
            isMinPicker = isMinPicker,
            onDismiss = { freqPickerTarget = null },
            onFreqChange = onFreqChange
        )
    }

    govPickerTarget?.let { targetCluster ->
        GovernorPickerBottomSheet(
            cluster = targetCluster,
            onDismiss = { govPickerTarget = null },
            onGovChange = onGovChange
        )
    }

    tunablesTarget?.let { targetCluster ->
        val tunables = governorTunables[targetCluster.id] ?: emptyList()
        QuickTunablesBottomSheet(
            cluster = targetCluster,
            tunables = tunables,
            onDismiss = { tunablesTarget = null },
            onTunableChange = onTunableChange,
            onLoadTunables = onLoadTunables,
            onApplyGovernorPreset = onApplyGovernorPreset,
            onSetCustomRateLimits = onSetCustomRateLimits,
            onOpenEditTunable = { pId, gov, t ->
                editingTunable = Triple(pId, gov, t)
            }
        )
    }

    editingTunable?.let { (pId, gov, tunable) ->
        TunableEditDialog(
            policyId = pId,
            gov = gov,
            tunable = tunable,
            onDismiss = { editingTunable = null },
            onApply = onTunableChange
        )
    }
}
