package com.noir.lynx.feature.memory.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.card.UnsupportedBadge
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxNumericPresetRow
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.applyVmPreset
import com.noir.lynx.ui.applyZramConfiguration
import com.noir.lynx.ui.setSwappiness

/**
 * MemoryVmZramCard — Sub-tab 0 (RAM & ZRAM).
 * Clean MD3 layout with zero premature Unsupported flashing before kernel probe hydration:
 * 1. ZRAM Configuration: balanced single-row 4-pill algorithm strip (when <=4 algos) + ZRAM capacity modal row.
 * 2. Quick VM Profile & Swappiness: calm 3-pill selector with active preset description + swappiness picker.
 */
@Composable
fun MemoryVmZramCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val ramTotalMb = uiState.telemetry?.ramTotalMb?.takeIf { it > 0 } ?: 4096
    val recommendedMaxZramMb = (ramTotalMb / 2).coerceAtLeast(128)
    val telemetryZramTotalMb = uiState.telemetry?.zramTotalMb
    val liveZramMb = (telemetryZramTotalMb ?: uiState.state.memory.zramSizeMb).coerceAtLeast(0)
    val maxAllowedZramMb = maxOf((ramTotalMb * 3) / 4, liveZramMb, 128)
    val liveSwapUsedMb = if (liveZramMb > 0) {
        (uiState.telemetry?.zramUsedMb?.takeIf { it >= 0 } ?: (uiState.telemetry?.swapUsedMb ?: 0)).coerceAtLeast(0)
    } else 0

    val kernelAlgos = uiState.availZramCompAlgorithms
    val isHydrated = uiState.isMemoryHydrated
    val zramSupported = kernelAlgos.isNotEmpty() ||
        (telemetryZramTotalMb ?: 0) > 0 ||
        uiState.zramCompAlgorithm.isNotBlank()
    val liveAlgo = uiState.zramCompAlgorithm.ifBlank { kernelAlgos.firstOrNull().orEmpty() }
    val swappinessMax = uiState.vmAdvanced.swappinessMax.coerceAtLeast(100)
    val liveSwappiness = if (isHydrated) uiState.vmAdvanced.swappiness else uiState.state.memory.swappiness

    val primary = colorScheme.primary
    var stagedAlgo by remember(liveAlgo) { mutableStateOf(liveAlgo) }
    var stagedZramMb by remember(liveZramMb) { mutableIntStateOf(liveZramMb) }
    var showHazardConfirmDialog by remember { mutableStateOf(false) }
    var showZramCapacityOverlay by remember { mutableStateOf(false) }

    if (showZramCapacityOverlay) {
        CustomZramGbDialog(
            currentMb = stagedZramMb,
            maxSafeMb = maxAllowedZramMb,
            recommendedMaxMb = recommendedMaxZramMb,
            ramTotalMb = ramTotalMb,
            accentColor = primary,
            onDismiss = { showZramCapacityOverlay = false },
            onConfirmMb = { customMb ->
                stagedZramMb = customMb
                showZramCapacityOverlay = false
            }
        )
    }

    if (showHazardConfirmDialog) {
        val desc = if (stagedZramMb == 0) {
            "ZRAM saat ini menyimpan ${formatZramGb(liveSwapUsedMb)} data swap. Menonaktifkan ZRAM akan memindahkan halaman tersebut kembali ke RAM fisik."
        } else {
            "Kapasitas ${formatZramGb(stagedZramMb)} melebihi rekomendasi 50% RAM (${formatZramGb(recommendedMaxZramMb)}). Pastikan algoritma kompresi cepat (${stagedAlgo.uppercase()}) aktif."
        }
        LynxConfirmDialog(
            title = if (stagedZramMb == 0) "Nonaktifkan ZRAM?" else "Konfirmasi Kapasitas ZRAM",
            message = desc,
            confirmLabel = "Ya, Terapkan",
            icon = Icons.Default.Warning,
            accentColor = if (stagedZramMb == 0) SemanticWarn else primary,
            onConfirm = {
                showHazardConfirmDialog = false
                viewModel.applyZramConfiguration(stagedAlgo, stagedZramMb)
            },
            onDismiss = { showHazardConfirmDialog = false }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Card 1: ZRAM Configuration ──
        LynxCard(
            title = "Pengaturan RAM Virtual (ZRAM)",
            subtitle = "Metode kompresi swap & kapasitas tambahan RAM",
            icon = Icons.Default.Memory,
            accentColor = primary,
            action = {
                if (zramSupported) {
                    val activeText = when {
                        !isHydrated && liveAlgo.isBlank() -> "Memindai..."
                        liveZramMb > 0 -> "${liveAlgo.ifBlank { "-" }.uppercase()} • ${formatZramGb(liveZramMb)}"
                        else -> "Nonaktif"
                    }
                    Surface(
                        shape = CircleShape,
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = activeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        ) {
            if (!isHydrated && !zramSupported) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = primary
                        )
                        Text(
                            text = "Membaca algoritma & status ZRAM kernel...",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (!zramSupported) {
                UnsupportedBadge(
                    reason = "Node /sys/block/zram0/comp_algorithm tidak ditemukan pada kernel ini."
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (kernelAlgos.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Algoritma Kompresi",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = describeCompressionAlgo(stagedAlgo),
                                    fontSize = 11.sp,
                                    color = primary.copy(alpha = 0.90f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Balanced single row when <= 4 algorithms (eliminates orphan 4th chip on row 2)
                            val perRow = if (kernelAlgos.size <= 4) kernelAlgos.size else 3
                            kernelAlgos.chunked(perRow).forEach { rowAlgos ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowAlgos.forEach { algo ->
                                        MemoryOptionChip(
                                            label = algo.uppercase(),
                                            selected = stagedAlgo == algo,
                                            enabled = !uiState.isApplyingZram,
                                            accentColor = primary,
                                            onClick = { stagedAlgo = algo },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowAlgos.size < perRow) {
                                        repeat(perRow - rowAlgos.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)

                    val isDirtySize = stagedZramMb != liveZramMb
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(
                            if (isDirtySize) 0.9.dp else 0.7.dp,
                            if (isDirtySize) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !uiState.isApplyingZram) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showZramCapacityOverlay = true
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Ukuran ZRAM",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (isDirtySize) {
                                        "Target baru: ${if (stagedZramMb == 0) "Nonaktif (0 GB)" else formatZramGb(stagedZramMb)} (aktif: ${formatZramGb(liveZramMb)})"
                                    } else {
                                        "Ketuk untuk memilih kapasitas target ZRAM"
                                    },
                                    fontSize = 11.sp,
                                    color = if (isDirtySize) primary else colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    lineHeight = 14.sp,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = primary.copy(alpha = 0.14f),
                                border = BorderStroke(0.7.dp, primary.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (stagedZramMb == 0) "Off (0 GB)" else formatZramGb(stagedZramMb),
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = primary,
                                        maxLines = 1
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Ubah Kapasitas Target ZRAM"),
                                        tint = primary.copy(alpha = 0.85f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    val isDirty = (stagedZramMb > 0 && liveAlgo.isNotBlank() && stagedAlgo != liveAlgo) || stagedZramMb != liveZramMb
                    AnimatedVisibility(
                        visible = isDirty || uiState.isApplyingZram,
                        enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                        exit = shrinkVertically(animationSpec = tween(160)) + fadeOut(animationSpec = tween(160))
                    ) {
                        val targetAlgo = stagedAlgo.ifBlank { liveAlgo.ifBlank { "lz4" } }
                        val actionLabel = when {
                            uiState.isApplyingZram -> "Mengonfigurasi Ulang ZRAM..."
                            stagedZramMb == 0 -> "Nonaktifkan ZRAM (0 GB)"
                            else -> "Terapkan ZRAM (${targetAlgo.uppercase()} • ${formatZramGb(stagedZramMb)})"
                        }
                        LynxActionButton(
                            text = actionLabel,
                            icon = Icons.Default.Bolt,
                            isLoading = uiState.isApplyingZram,
                            accentColor = if (stagedZramMb == 0) SemanticWarn else primary,
                            onClick = {
                                if (uiState.isApplyingZram) return@LynxActionButton
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val needsHazardConfirm =
                                    (stagedZramMb == 0 && liveSwapUsedMb > 0) ||
                                        (stagedZramMb > recommendedMaxZramMb && stagedZramMb != liveZramMb)
                                if (needsHazardConfirm) {
                                    showHazardConfirmDialog = true
                                } else {
                                    viewModel.applyZramConfiguration(targetAlgo, stagedZramMb)
                                }
                            }
                        )
                    }
                }
            }
        }

        // ── Card 2: Quick VM Profile & Swappiness ──
        LynxCard(
            title = "Prioritas RAM vs ZRAM",
            subtitle = "Atur keseimbangan alokasi RAM fisik terhadap swap ZRAM",
            icon = Icons.Default.Speed,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val vmPresets = listOf(
                    "gaming" to "Gaming",
                    "balanced" to "Seimbang",
                    "battery" to "Hemat Daya"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    vmPresets.forEach { (presetKey, label) ->
                        MemoryOptionChip(
                            label = label,
                            selected = uiState.vmAdvanced.activePreset == presetKey,
                            accentColor = primary,
                            onClick = { viewModel.applyVmPreset(presetKey) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = when (uiState.vmAdvanced.activePreset) {
                        "gaming" -> "Mode Gaming: menahan aplikasi & tekstur di RAM lebih lama dengan penulisan cache latar cepat."
                        "balanced" -> "Mode Seimbang: kompromi optimal antara kelancaran multitasking dan efisiensi memori."
                        "battery" -> "Hemat Daya: writeback longgar dan reclaim moderat untuk menekan aktivitas I/O latar."
                        else -> "Profil Kustom aktif (Swappiness $liveSwappiness/$swappinessMax • Dirty ${uiState.vmAdvanced.dirtyRatio}%)."
                    },
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )

                HorizontalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.7.dp
                )

                val swappinessPresets = remember(swappinessMax) {
                    listOf(
                        "10 • Utamakan RAM" to 10,
                        "30 • Responsif" to 30,
                        "60 • Standar" to 60,
                        "100 • Aktif ZRAM" to 100,
                        "130 • Optimal" to 130,
                        "160 • Maksimal" to 160
                    ).filter { it.second <= swappinessMax }
                }
                LynxNumericPresetRow(
                    label = "Agresivitas ZRAM (Swappiness)",
                    subtitle = "Rendah = utamakan RAM fisik • Tinggi = aktif gunakan ZRAM",
                    value = liveSwappiness,
                    displayValue = "$liveSwappiness / $swappinessMax",
                    min = 0,
                    max = swappinessMax,
                    dialogTitle = "Atur Agresivitas ZRAM",
                    dialogHint = "Nilai rendah menahan aplikasi lebih lama di RAM fisik; nilai tinggi lebih aktif memindahkan data ke ZRAM (0 – $swappinessMax).",
                    presets = swappinessPresets,
                    accentColor = primary,
                    onCommitValue = { viewModel.setSwappiness(it) }
                )
            }
        }
    }
}

private fun describeCompressionAlgo(algo: String): String {
    return when (algo.trim().lowercase()) {
        "lz4" -> "Latensi tercepat"
        "zstd" -> "Rasio hemat RAM"
        "lzo", "lzo-rle" -> "Seimbang ringan"
        "deflate" -> "Kompresi klasik"
        "842" -> "Hardware cepat"
        else -> ""
    }
}
