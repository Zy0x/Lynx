package com.noir.lynx.feature.cpu.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.SchedulerInfo
import com.noir.lynx.designsystem.theme.*

/**
 * CpuSchedLoadBoostCard — Task Capacity Bias & Anti-Capacity Inversion Controller.
 * Manages /sys/devices/system/cpu/cpu[0-7]/sched_load_boost to bias heavy threads towards Big clusters.
 * Mobile-first & touch-first (>=48dp), theme-adaptive Material Design 3 styling.
 */
@Composable
fun CpuSchedLoadBoostCard(
    schedInfo: SchedulerInfo,
    onSetSchedLoadBoost: (littleBoost: Int, bigBoost: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showCustomDialog by remember { mutableStateOf(false) }

    val curLittle = schedInfo.littleSchedLoadBoost
    val curBig = schedInfo.bigSchedLoadBoost

    val detectedPreset = when {
        curLittle == -10 && curBig == 20 -> "anti_inversion"
        curLittle == -6 && curBig == 15 -> "performance"
        curLittle == -6 && curBig == -6 -> "battery"
        curLittle == 0 && curBig == 0 -> "balanced"
        else -> "custom"
    }

    val presetLabel = when (detectedPreset) {
        "anti_inversion" -> "Performa Penuh"
        "performance" -> "Responsif"
        "battery" -> "Hemat Daya"
        "balanced" -> "Seimbang"
        else -> "Kustom"
    }

    val primaryAccent = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
            // Header: Title & Active Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = primaryAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.VerticalAlignTop,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Prioritas Inti Performa",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = when (detectedPreset) {
                                "anti_inversion" -> "Dorong beban berat langsung ke inti kencang"
                                "performance" -> "Lebih cepat berpindah ke inti performa"
                                "battery" -> "Pertahankan beban ringan di inti efisien"
                                "balanced" -> "Distribusi otomatis bawaan sistem"
                                else -> "Pengaturan manual (Little $curLittle • Big $curBig)"
                            },
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = presetLabel,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // 2x2 Tactile Bias Pills (>= 48dp touch targets)
            val biasOptions = listOf(
                Tuple4("anti_inversion", "Performa Penuh", "Inti Big Instan", primaryAccent, -10, 20),
                Tuple4("performance", "Responsif", "Prioritas Big", primaryAccent, -6, 15),
                Tuple4("balanced", "Seimbang", "Otomatis Sistem", primaryAccent, 0, 0),
                Tuple4("battery", "Hemat Daya", "Utamakan Efisien", primaryAccent, -6, -6)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(12.dp))
                    .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                biasOptions.chunked(2).forEach { rowOpts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        rowOpts.forEach { (key, label, boostText, optColor, litVal, bigVal) ->
                            val isSelected = detectedPreset == key
                            val selFg = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary
                            val selSubFg = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else TextSecondary
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .border(
                                        width = if (isSelected) 0.9.dp else 0.dp,
                                        color = if (isSelected) optColor.copy(alpha = 0.48f) else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSetSchedLoadBoost(litVal, bigVal)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = selFg,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = boostText,
                                        color = selSubFg,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Custom Dialog Trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showCustomDialog = true
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Atur Nilai Manual",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)

    if (showCustomDialog) {
        SchedLoadBoostCustomDialog(
            currentLittle = curLittle,
            currentBig = curBig,
            onDismiss = { showCustomDialog = false },
            onApply = { lit, big ->
                onSetSchedLoadBoost(lit, big)
                showCustomDialog = false
            }
        )
    }
}

private data class Tuple4(
    val key: String,
    val label: String,
    val note: String,
    val color: Color,
    val little: Int,
    val big: Int
)

@Composable
fun SchedLoadBoostCustomDialog(
    currentLittle: Int,
    currentBig: Int,
    onDismiss: () -> Unit,
    onApply: (little: Int, big: Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var litText by remember { mutableStateOf(currentLittle.toString()) }
    var bigText by remember { mutableStateOf(currentBig.toString()) }

    val litVal = litText.trim().toIntOrNull()
    val bigVal = bigText.trim().toIntOrNull()

    val isLitValid = litVal != null && litVal in -100..100
    val isBigValid = bigVal != null && bigVal in -100..100
    val canApply = isLitValid && isBigValid

    val primaryAccent = MaterialTheme.colorScheme.primary
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Kustom Bias Kapasitas Tugas",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Nilai sched_load_boost (-100 s/d +100). Nilai positif pada core Big memprioritaskan thread render berat pada kluster performa.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = litText,
                    onValueChange = { litText = it },
                    label = { Text("Bias Little Cores (-100 s/d +100)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !isLitValid && litText.isNotEmpty()
                )

                OutlinedTextField(
                    value = bigText,
                    onValueChange = { bigText = it },
                    label = { Text("Bias Big Cores (-100 s/d +100)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !isBigValid && bigText.isNotEmpty()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canApply) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onApply(litVal, bigVal)
                    }
                },
                enabled = canApply,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Terapkan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}
