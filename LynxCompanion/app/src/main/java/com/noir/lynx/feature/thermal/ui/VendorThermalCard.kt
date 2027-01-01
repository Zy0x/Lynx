package com.noir.lynx.feature.thermal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.ThermalCapabilities
import com.noir.lynx.hardware.ThermalProfileManager
import com.noir.lynx.hardware.VendorThermalConfigManager
import com.noir.lynx.hardware.VendorThermalStudioState
import kotlinx.coroutines.launch

/**
 * VendorThermalCard — Clean Vendor Thermal HAL Status & Hardware Profile Overview.
 * Surfaces calibrated SoC safety baselines and writable kernel zones even on Generic kernels.
 */
@Composable
fun VendorThermalCard(
    currentTripTempC: Int,
    thermalCapabilities: ThermalCapabilities? = null,
    onOpenRawEditor: (String) -> Unit,
    onRefreshSensors: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = colorScheme.primary
    val coroutineScope = rememberCoroutineScope()
    var studioState by remember { mutableStateOf<VendorThermalStudioState?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var isOperating by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val deviceProfile = remember { ThermalProfileManager.resolveActiveProfile() }

    fun refresh() {
        coroutineScope.launch {
            studioState = VendorThermalConfigManager.detectState()
        }
    }

    LaunchedEffect(currentTripTempC) {
        refresh()
    }

    val state = studioState

    LynxCard(
        title = "Konfigurasi Termal Vendor",
        subtitle = "Pasang sementara file HAL vendor & profil batas aman",
        icon = Icons.Default.Layers,
        accentColor = primaryAccent,
        action = {
            IconButton(
                onClick = {
                    refresh()
                    onRefreshSensors()
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = localizedUiText("Segarkan"),
                    tint = primaryAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        modifier = modifier
    ) {
        if (state == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = primaryAccent
                )
            }
            return@LynxCard
        }

        // Device Hardware Profile Summary (Always shown cleanly across QCOM, MTK, and Generic)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = deviceProfile.deviceName,
                        color = colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = deviceProfile.platform.uppercase(),
                            color = primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Batas Darurat SoC: ${deviceProfile.limits.socWarningC.toInt()}–${deviceProfile.limits.socEmergencyC.toInt()}°C",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Baterai: ${deviceProfile.limits.batteryCriticalC.toInt()}°C",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                thermalCapabilities?.let { caps ->
                    val flags = buildList {
                        if (caps.hasPpm) add("MTK PPM")
                        if (caps.hasEara) add("EARA")
                        if (caps.hasMsmThermal) add("MSM Thermal")
                        if (caps.hasBcl) add("QCOM BCL")
                        if (caps.hasJoyose) add("Joyose")
                        if (caps.hasGos) add("Samsung GOS")
                    }
                    Text(
                        text = if (flags.isNotEmpty()) {
                            "Driver Terdeteksi: ${flags.joinToString(" • ")}"
                        } else {
                            "Driver Terdeteksi: Linux Thermal Zone (${caps.writableZonesCount}/${caps.totalZones} RW)"
                        },
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (!state.isSupported) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Kernel menggunakan driver termal Linux standar tanpa file konfigurasi eksternal vendor (.conf / .tp) di partisi /vendor.",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp
                    )
                }
            }
            return@LynxCard
        }

        val archName = when (state.vendorArchitecture) {
            "qcom" -> "Qualcomm Snapdragon HAL"
            "mtk" -> "MediaTek Dimensity / Helio HAL"
            else -> state.vendorArchitecture.uppercase()
        }

        val filePath = state.stockConfigPath.ifEmpty { state.overlayConfigPath }
        val isMounted = state.isLiveBindMounted || state.isOverlayActive

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(
                    0.8.dp,
                    if (isMounted) primaryAccent.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.75f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isMounted) primaryAccent else colorScheme.onSurfaceVariant)
                            )
                            Text(
                                text = archName,
                                color = colorScheme.onSurface,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isMounted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.7.dp,
                                if (isMounted) primaryAccent.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            )
                        ) {
                            Text(
                                text = if (state.isLiveBindMounted) "Pasang Langsung" else if (state.isOverlayActive) "Overlay Aktif" else "Bawaan Pabrik",
                                color = if (isMounted) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = filePath,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Trip point vendor disinkronkan ke ${currentTripTempC}°C.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = actionMessage != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.primaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = actionMessage.orEmpty(),
                        color = colorScheme.onPrimaryContainer,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { if (!isOperating) showResetConfirmDialog = true },
                    enabled = !isOperating,
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Reset OEM",
                            color = colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = { onOpenRawEditor(state.rawContent) },
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(0.85.dp, primaryAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Editor Teks Konfigurasi",
                            color = colorScheme.onPrimaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        LynxConfirmDialog(
            title = "Reset Konfigurasi Termal OEM?",
            message = "Semua penyesuaian sementara dan suntingan manual konfigurasi termal vendor akan dihapus dan dikembalikan ke bawaan pabrik.",
            confirmLabel = "Reset OEM",
            dismissLabel = "Batal",
            icon = Icons.Default.Restore,
            isDestructive = true,
            onConfirm = {
                showResetConfirmDialog = false
                isOperating = true
                coroutineScope.launch {
                    val res = VendorThermalConfigManager.resetToStockBaseline()
                    actionMessage = if (res.isSuccess) "Baseline partisi vendor dipulihkan." else "Gagal mereset: ${res.exceptionOrNull()?.message}"
                    refresh()
                    isOperating = false
                }
            },
            onDismiss = { showResetConfirmDialog = false }
        )
    }
}
