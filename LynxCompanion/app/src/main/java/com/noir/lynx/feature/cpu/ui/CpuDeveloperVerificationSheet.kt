package com.noir.lynx.feature.cpu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.CpuSysfsNodeProbe
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import kotlinx.coroutines.launch

private fun formatProbeValue(path: String, rawValue: String): String {
    val freqKhz = if (path.contains("freq", ignoreCase = true) && !path.contains("cpufreq_power_mode")) {
        rawValue.toLongOrNull()
    } else null
    return if (freqKhz != null && freqKhz >= 10000L) {
        "${freqKhz / 1000L} MHz"
    } else {
        rawValue
    }
}

private fun categorizeProbe(path: String): String = when {
    path.contains("/cpufreq/policy") -> "Kluster CPU"
    path.contains("uclamp") || path.contains("stune") -> "Penjadwal Tugas"
    path.contains("ppm") || path.contains("cpufreq_") || path.contains("msm_") || path.contains("cpu_boost") || path.contains("devfreq") -> "Platform Chipset"
    else -> "Subsistem Kernel"
}

/**
 * Developer Verification Sheet: Real-time sysfs probe grouped calmly by subsystem.
 */
@Composable
fun CpuDeveloperVerificationSheet(
    uiState: LynxUiState,
    onDismiss: () -> Unit
) {
    val sched = uiState.schedulerInfo
    val isMtkPlatform = sched.isPpmSupported || sched.isMtkCciSupported || sched.isMtkPowerModeSupported ||
        uiState.socPlatformName.contains("MediaTek", ignoreCase = true) ||
        uiState.socPlatformName.contains("Helio", ignoreCase = true) ||
        uiState.socPlatformName.contains("Dimensity", ignoreCase = true)
    val isQcomPlatform = !isMtkPlatform && (
        sched.isQcomBoostSupported ||
            sched.isQcomDevfreqBusSupported ||
            uiState.socPlatformName.contains("Snapdragon", ignoreCase = true) ||
            uiState.socPlatformName.contains("Qualcomm", ignoreCase = true)
        )

    val scope = rememberCoroutineScope()
    var probes by remember { mutableStateOf<List<CpuSysfsNodeProbe>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showUnavailable by remember { mutableStateOf(false) }
    var expandedPathKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.clusters, isQcomPlatform) {
        isLoading = true
        probes = LynxRepository.probeCpuSysfsNodes(uiState.clusters, isQcomPlatform)
        isLoading = false
    }

    val availableProbes = remember(probes) { probes.filter { it.exists } }
    val unavailableProbes = remember(probes) { probes.filter { !it.exists } }
    val groupedAvailable = remember(availableProbes) {
        availableProbes.groupBy { categorizeProbe(it.path) }
    }

    val writableCount = availableProbes.count { it.writable }
    val readOnlyCount = availableProbes.count { !it.writable }

    LynxModalBottomSheet(
        title = "Inspeksi Node Sysfs",
        subtitle = "Pembacaan izin berkas dan nilai aktual langsung dari sistem",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Summary strip & Re-probe button
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isLoading) "Memeriksa node kernel..." else "${availableProbes.size} Node Tersedia",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isLoading) {
                                "Menguji perizinan dan nilai saat ini"
                            } else {
                                "$writableCount tulis-baca • $readOnlyCount baca-saja"
                            },
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        onClick = {
                            if (!isLoading) {
                                scope.launch {
                                    isLoading = true
                                    probes = LynxRepository.probeCpuSysfsNodes(uiState.clusters, isQcomPlatform)
                                    isLoading = false
                                }
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Uji Ulang"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Uji Ulang",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (isLoading && probes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                groupedAvailable.forEach { (categoryTitle, items) ->
                    Text(
                        text = categoryTitle,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                    items.forEach { item ->
                        val isPathExpanded = expandedPathKey == item.path
                        val statusLabel = if (item.writable) "Tulis-Baca" else "Baca-Saja"
                        val statusColor = if (item.writable) SemanticSafe else SemanticWarn
                        val statusIcon = if (item.writable) Icons.Default.CheckCircle else Icons.Default.Lock

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedPathKey = if (isPathExpanded) null else item.path
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = statusColor.copy(alpha = 0.14f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = statusIcon,
                                                contentDescription = null,
                                                tint = statusColor,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = statusLabel,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = statusColor
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Mode ${item.permMode}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = TextTertiary
                                    )
                                    Text(
                                        text = formatProbeValue(item.path, item.liveValue),
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Text(
                                    text = item.path,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary,
                                    maxLines = if (isPathExpanded) 4 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Unavailable nodes folded away neatly to keep main view uncluttered
                if (unavailableProbes.isNotEmpty()) {
                    Surface(
                        onClick = { showUnavailable = !showUnavailable },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.RemoveCircleOutline,
                                        contentDescription = null,
                                        tint = TextTertiary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "${unavailableProbes.size} Node Tidak Didukung Kernel Ini",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = TextTertiary,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(if (showUnavailable) 180f else 0f)
                                )
                            }
                            AnimatedVisibility(visible = showUnavailable) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    unavailableProbes.forEach { item ->
                                        Column {
                                            Text(item.title, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = TextSecondary)
                                            Text(item.path, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = TextTertiary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = TextPrimary
                )
            ) {
                Text("Tutup Inspeksi", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
