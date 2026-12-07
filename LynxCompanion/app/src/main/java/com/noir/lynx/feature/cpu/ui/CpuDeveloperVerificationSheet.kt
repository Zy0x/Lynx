package com.noir.lynx.feature.cpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/**
 * Developer Verification Sheet: Real-time sysfs node existence, permissions, and read-back probe.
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
    var probeKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(probeKey, uiState.clusters, isQcomPlatform) {
        isLoading = true
        probes = LynxRepository.probeCpuSysfsNodes(uiState.clusters, isQcomPlatform)
        isLoading = false
    }

    val writableCount = probes.count { it.exists && it.writable }
    val readOnlyCount = probes.count { it.exists && !it.writable }
    val unavailableCount = probes.count { !it.exists }

    LynxModalBottomSheet(
        title = "Inspeksi Node Sysfs Kernel",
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
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isLoading) "Memeriksa node kernel..." else "Ringkasan Node Terdeteksi",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isLoading) {
                                "Menjalankan probe izin & baca ulang sysfs"
                            } else {
                                "$writableCount tulis-baca • $readOnlyCount baca-saja • $unavailableCount tidak tersedia"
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
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Uji Ulang",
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
                probes.forEach { item ->
                    val statusLabel = when {
                        !item.exists -> "Tidak Tersedia"
                        item.writable -> "Tulis-Baca"
                        else -> "Baca-Saja"
                    }
                    val statusColor = when {
                        !item.exists -> TextTertiary
                        item.writable -> SemanticSafe
                        else -> SemanticWarn
                    }
                    val statusIcon = when {
                        !item.exists -> Icons.Default.RemoveCircleOutline
                        item.writable -> Icons.Default.CheckCircle
                        else -> Icons.Default.Lock
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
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
                                    color = statusColor.copy(alpha = 0.14f),
                                    border = BorderStroke(0.6.dp, statusColor.copy(alpha = 0.35f))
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
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = statusColor
                                        )
                                    }
                                }
                            }

                            Text(
                                text = item.path,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Mode: ${item.permMode}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextTertiary
                                )
                                Text(
                                    text = if (item.exists) "Nilai: ${item.liveValue}" else "Node tidak ada di kernel ini",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (item.exists) MaterialTheme.colorScheme.primary else TextTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                ),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text("Tutup Inspeksi", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
