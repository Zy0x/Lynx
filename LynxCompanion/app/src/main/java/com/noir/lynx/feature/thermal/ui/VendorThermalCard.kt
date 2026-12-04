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
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.VendorThermalConfigManager
import com.noir.lynx.hardware.VendorThermalStudioState
import kotlinx.coroutines.launch

/**
 * VendorThermalCard — Clean, non-redundant Vendor Thermal Config Status Card.
 * Replaces the overcrowded 1600+ line studio with a calm, streamlined overview
 * of live bind mount status, target vendor INI file, and quick raw editor trigger.
 */
@Composable
fun VendorThermalCard(
    currentTripTempC: Int,
    onOpenRawEditor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var studioState by remember { mutableStateOf<VendorThermalStudioState?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var isOperating by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    fun refresh() {
        coroutineScope.launch {
            studioState = VendorThermalConfigManager.detectState()
        }
    }

    LaunchedEffect(currentTripTempC) {
        refresh()
    }

    val state = studioState
    val primaryAccent = MaterialTheme.colorScheme.primary

    LynxCard(
        title = "Konfigurasi Termal Vendor",
        icon = Icons.Default.Layers,
        accentColor = primaryAccent,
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

        if (!state.isSupported) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(0.6.dp, BorderSubtle),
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
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Arsitektur perangkat ini menggunakan Generic Linux CPUFreq governor tanpa berkas konfigurasi termal vendor eksternal.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
            return@LynxCard
        }

        val archName = when (state.vendorArchitecture) {
            "qcom" -> "Qualcomm Snapdragon"
            "mtk" -> "MediaTek Dimensity / Helio"
            else -> state.vendorArchitecture.uppercase()
        }

        val filePath = state.stockConfigPath.ifEmpty { state.overlayConfigPath }
        val isMounted = state.isLiveBindMounted || state.isOverlayActive

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Status & Info Surface
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, if (isMounted) primaryAccent.copy(alpha = 0.35f) else BorderSubtle),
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
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isMounted) primaryAccent else TextSecondary)
                            )
                            Text(
                                text = archName,
                                color = TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isMounted) primaryAccent.copy(alpha = 0.12f) else BgSurfaceLowest,
                            border = BorderStroke(0.8.dp, if (isMounted) primaryAccent.copy(alpha = 0.35f) else BorderSubtle)
                        ) {
                            Text(
                                text = if (state.isLiveBindMounted) "LIVE BIND MOUNT" else if (state.isOverlayActive) "OVERLAY AKTIF" else "BASELINE OEM",
                                color = if (isMounted) primaryAccent else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // Target path display
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BgSurfaceLowest.copy(alpha = 0.6f),
                        border = BorderStroke(0.5.dp, BorderGlass),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = filePath,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    // Reassurance note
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
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = actionMessage != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = primaryAccent.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = actionMessage.orEmpty(),
                        color = primaryAccent,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showResetConfirmDialog = true },
                    enabled = !isOperating,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = TextSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Reset OEM",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        onOpenRawEditor(state.rawContent)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent.copy(alpha = 0.12f),
                        contentColor = primaryAccent
                    ),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Editor Raw INI",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        LynxConfirmDialog(
            title = "Reset Konfigurasi Thermal OEM?",
            message = "Semua penyesuaian bind-mount dan suntingan manual konfigurasi termal vendor akan dihapus dan dikembalikan ke bawaan pabrik.",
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
