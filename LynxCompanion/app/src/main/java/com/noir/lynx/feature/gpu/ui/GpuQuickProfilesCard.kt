package com.noir.lynx.feature.gpu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*

private data class GpuQuickProfileMode(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val isExtreme: Boolean = false
)

/**
 * GpuQuickProfilesCard — Calm 4-Pill Horizontal Selector Matching CpuMasterProfileCard.
 * Eliminates truncated 2x2 Bento subtitles and ensures sharp dark/light border contrast.
 */
@Composable
fun GpuQuickProfilesCard(
    activeProfile: String,
    onSelectProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var showExtremeConfirm by remember { mutableStateOf(false) }

    val modes = remember {
        listOf(
            GpuQuickProfileMode(
                id = "battery",
                title = "Hemat",
                description = "Membatasi clock GPU hingga 60% untuk menjaga suhu tetap sejuk dan menghemat daya.",
                icon = Icons.Default.BatteryChargingFull
            ),
            GpuQuickProfileMode(
                id = "balanced",
                title = "Seimbang",
                description = "Menyeimbangkan penghematan daya dan kelancaran visual aplikasi harian secara otomatis.",
                icon = Icons.Default.Tune
            ),
            GpuQuickProfileMode(
                id = "esports",
                title = "Esports",
                description = "Mengutamakan latensi render rendah dan konsistensi frame untuk sesi game kompetitif.",
                icon = Icons.Default.SportsEsports
            ),
            GpuQuickProfileMode(
                id = "extreme",
                title = "Ekstrem",
                description = "Mengunci frekuensi puncak tanpa batas. Gunakan pendingin eksternal untuk mencegah panas.",
                icon = Icons.Default.LocalFireDepartment,
                isExtreme = true
            )
        )
    }

    val currentKey = activeProfile.lowercase()
    val currentMode = modes.firstOrNull { it.id == currentKey } ?: modes[1]

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { mode ->
                    val isSelected = currentMode.id == mode.id
                    GpuModePill(
                        mode = mode,
                        isSelected = isSelected,
                        onClick = {
                            if (mode.isExtreme && !isSelected) {
                                showExtremeConfirm = true
                            } else if (mode.isExtreme && isSelected) {
                                onSelectProfile("balanced")
                            } else {
                                onSelectProfile(mode.id)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            Text(
                text = currentMode.description,
                color = if (currentMode.isExtreme) SemanticDanger else colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }
    }

    if (showExtremeConfirm) {
        LynxConfirmDialog(
            title = "Aktifkan GPU Mode Ekstrem?",
            message = "Mode Ekstrem mengunci GPU pada clock maksimum dan menonaktifkan downclock agresif. Suhu SoC & baterai akan meningkat cepat — gunakan pendingin eksternal.",
            confirmLabel = "Tetap Aktifkan",
            onConfirm = {
                showExtremeConfirm = false
                onSelectProfile("extreme")
            },
            onDismiss = { showExtremeConfirm = false },
            icon = Icons.Default.Warning,
            isDestructive = true
        )
    }
}

@Composable
private fun GpuModePill(
    mode: GpuQuickProfileMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val containerBg by animateColorAsState(
        targetValue = when {
            isSelected && mode.isExtreme -> colorScheme.errorContainer
            isSelected -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(160),
        label = "gpu_pill_bg_${mode.id}"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected && mode.isExtreme -> SemanticDanger
            isSelected -> colorScheme.primary
            mode.isExtreme -> SemanticDanger.copy(alpha = 0.45f)
            else -> colorScheme.outlineVariant.copy(alpha = 0.8f)
        },
        animationSpec = tween(160),
        label = "gpu_pill_border_${mode.id}"
    )

    val contentColor = when {
        isSelected && mode.isExtreme -> colorScheme.onErrorContainer
        isSelected -> colorScheme.onPrimaryContainer
        mode.isExtreme -> SemanticDanger.copy(alpha = 0.9f)
        else -> colorScheme.onSurface
    }

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = containerBg,
        border = BorderStroke(if (isSelected) 1.2.dp else 0.75.dp, borderColor),
        modifier = modifier.heightIn(min = 60.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = mode.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = mode.title,
                color = contentColor,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
