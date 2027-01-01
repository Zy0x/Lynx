package com.noir.lynx.feature.memory.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.MemoryEntropyInfo
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxNumericPresetRow
import com.noir.lynx.designsystem.theme.*

/**
 * MemoryEntropyCard — Sub-tab 1 (VM & Entropi).
 * Cleanly separates two distinct domains:
 * 1. Tekanan Memori & LMK Engine (PSI Memory Stall + Userspace LMKD status OR Legacy minfree presets)
 *    without frightening users with false "Unsupported" banners on modern LMKD kernels.
 * 2. Kernel Entropy Pool (RNG meter + immediate 1-tap overlay controls for Read/Write wakeup thresholds).
 */
@Composable
fun MemoryEntropyCard(
    memoryEntropy: MemoryEntropyInfo,
    isHydrated: Boolean = true,
    onApplyEntropy: (readThresh: Int, writeThresh: Int) -> Unit,
    onApplyLmkPreset: (preset: String) -> Unit,
    onApplyCustomLmkMb: (tiersMb: List<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    val poolSize = memoryEntropy.poolSizeBits.coerceAtLeast(1)
    val entropyAvail = memoryEntropy.entropyAvail.coerceIn(0, poolSize)
    val entropyRatio = (entropyAvail.toFloat() / poolSize.toFloat()).coerceIn(0f, 1f)

    val readMax = maxOf(64, (poolSize / 2).coerceAtLeast(memoryEntropy.readThreshold)).coerceAtMost(poolSize)
    val writeMax = maxOf(128, poolSize)

    var showCustomLmkDialog by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    if (showCustomLmkDialog) {
        CustomLmkMinfreeDialog(
            currentTiersMb = memoryEntropy.minfreeMb,
            onDismiss = { showCustomLmkDialog = false },
            onConfirm = { customTiers ->
                showCustomLmkDialog = false
                onApplyCustomLmkMb(customTiers)
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── Card 1: Memory Pressure & Process Kill Engine (PSI / LMK) ──
        val hasPsi = memoryEntropy.psiMemorySomeAvg10.isNotBlank() ||
            memoryEntropy.psiMemoryFullAvg10.isNotBlank()
        val hasLegacyLmkContent = memoryEntropy.isLmkLegacySupported &&
            (memoryEntropy.minfreeMb.isNotEmpty() || memoryEntropy.isLmkWritable)

        if (!hasPsi && !hasLegacyLmkContent) {
            // Compact 1-row LMKD/LMK status bar when neither PSI telemetry nor tunable legacy minfree exist
            val statusLabel = when {
                !isHydrated -> "Memindai..."
                !memoryEntropy.isLmkLegacySupported -> "LMKD Userspace"
                else -> "Read-Only"
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = "Low Memory Killer",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (!memoryEntropy.isLmkLegacySupported) {
                                "Dikelola otomatis oleh daemon LMKD sistem"
                            } else {
                                "Node minfree kernel dikunci read-only"
                            },
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        } else {
            LynxCard(
                title = "Low Memory Killer",
                subtitle = if (!memoryEntropy.isLmkLegacySupported) {
                    "Dikelola LMKD userspace berbasis tekanan memori (PSI)"
                } else {
                    "Pengelolaan batas memori aplikasi latar oleh kernel"
                },
                icon = Icons.Default.Security,
                accentColor = primary,
                action = {
                    val badgeText = when {
                        !memoryEntropy.isLmkLegacySupported -> "LMKD Userspace"
                        memoryEntropy.isLmkWritable -> "Minfree Aktif"
                        else -> "Read-Only"
                    }
                    val isMinfreeActive = memoryEntropy.isLmkLegacySupported && memoryEntropy.isLmkWritable
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = if (isMinfreeActive) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                        border = BorderStroke(
                            0.7.dp,
                            if (isMinfreeActive) primary.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMinfreeActive) primary else TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasPsi) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "PSI Memory Stall (10 Detik)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Persentase waktu aplikasi tertahan menunggu alokasi RAM",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (memoryEntropy.psiMemorySomeAvg10.isNotBlank()) {
                                        val someVal = memoryEntropy.psiMemorySomeAvg10.toFloatOrNull() ?: 0f
                                        PsiMetricTile(
                                            title = "Stall Parsial (Some)",
                                            value = "${memoryEntropy.psiMemorySomeAvg10}%",
                                            isHighPressure = someVal >= 15f,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (memoryEntropy.psiMemoryFullAvg10.isNotBlank()) {
                                        val fullVal = memoryEntropy.psiMemoryFullAvg10.toFloatOrNull() ?: 0f
                                        PsiMetricTile(
                                            title = "Stall Penuh (Full)",
                                            value = "${memoryEntropy.psiMemoryFullAvg10}%",
                                            isHighPressure = fullVal >= 5f,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (memoryEntropy.isLmkLegacySupported) {
                        if (memoryEntropy.minfreeMb.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.6.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "LMK Minfree (6 Kategori Prioritas Aplikasi)",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = memoryEntropy.minfreeMb.joinToString(" • ") { "${it}M" },
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = primary
                                    )
                                }
                            }
                        }

                        if (memoryEntropy.isLmkWritable) {
                            val activePreset = remember(memoryEntropy.minfreeMb) {
                                when (memoryEntropy.minfreeMb) {
                                    listOf(72, 90, 108, 126, 216, 315) -> "conservative"
                                    listOf(72, 90, 108, 144, 256, 360) -> "balanced"
                                    listOf(72, 90, 108, 168, 280, 392) -> "gaming"
                                    listOf(72, 90, 126, 192, 315, 456) -> "aggressive"
                                    else -> "custom"
                                }
                            }

                            val lmkOptions = listOf(
                                "conservative" to "Multitasking",
                                "balanced" to "Seimbang",
                                "gaming" to "Mode Gaming",
                                "aggressive" to "Agresif (Hemat RAM)"
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                lmkOptions.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { (key, label) ->
                                            MemoryOptionChip(
                                                label = label,
                                                selected = activePreset == key,
                                                accentColor = primary,
                                                onClick = { onApplyLmkPreset(key) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                MemoryOptionChip(
                                    label = if (activePreset == "custom") "Atur Manual 6 Tier Minfree (Aktif)" else "Atur Manual 6 Tier Minfree (MB)",
                                    selected = activePreset == "custom",
                                    accentColor = primary,
                                    onClick = { showCustomLmkDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Card 2: Kernel Entropy Pool (RNG) ──
        if (memoryEntropy.isEntropySupported) {
            LynxCard(
                title = "Kernel Entropy Pool (RNG)",
                subtitle = "Cadangan bit acak kriptografi untuk enkripsi & keamanan sistem",
                icon = Icons.Default.Tune,
                accentColor = primary,
                action = {
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "$entropyAvail / $poolSize bit",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { entropyRatio },
                        color = primary,
                        trackColor = BgSurfaceLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )

                    if (!memoryEntropy.isEntropyThresholdWritable) {
                        Text(
                            text = "Kernel modern (Linux 5.17+ Blake2s RNG) mengelola pool entropi ($poolSize-bit) secara otomatis tanpa perlu batas wakeup manual.",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            lineHeight = 15.sp
                        )
                    } else {
                        val readPresets = remember(readMax) {
                            listOf(32, 64, 128, 256, 512, 1024)
                                .filter { it in 8..readMax }
                                .takeLast(4)
                                .map { "$it bit" to it }
                        }
                        LynxNumericPresetRow(
                            label = "Read Wakeup Threshold (Batas Minimum Baca)",
                            subtitle = "Batas bit minimum sebelum proses sistem membangunkan generator angka acak baru",
                            value = memoryEntropy.readThreshold,
                            displayValue = "${memoryEntropy.readThreshold} bit",
                            min = 8,
                            max = readMax,
                            unit = "bit",
                            dialogHint = "Ambang minimum pembacaan data acak (kapasitas: $poolSize bit).",
                            presets = readPresets,
                            accentColor = primary,
                            onCommitValue = { newRead ->
                                onApplyEntropy(newRead, memoryEntropy.writeThreshold)
                            }
                        )

                        HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                        val writePresets = remember(writeMax) {
                            listOf(64, 128, 256, 512, 1024, 2048)
                                .filter { it in 16..writeMax }
                                .takeLast(4)
                                .map { "$it bit" to it }
                        }
                        LynxNumericPresetRow(
                            label = "Write Wakeup Threshold (Batas Isi Ulang)",
                            subtitle = "Target kapasitas bit saat kernel mengisi ulang cadangan entropi di latar belakang",
                            value = memoryEntropy.writeThreshold,
                            displayValue = "${memoryEntropy.writeThreshold} bit",
                            min = 16,
                            max = writeMax,
                            unit = "bit",
                            dialogHint = "Target pengisian cadangan entropi di latar belakang.",
                            presets = writePresets,
                            accentColor = primary,
                            onCommitValue = { newWrite ->
                                onApplyEntropy(memoryEntropy.readThreshold, newWrite)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PsiMetricTile(
    title: String,
    value: String,
    isHighPressure: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val tileColor = if (isHighPressure) SemanticWarn else SemanticSafe
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.7.dp,
            if (isHighPressure) SemanticWarn.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (isHighPressure) tileColor else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CustomLmkMinfreeDialog(
    currentTiersMb: List<Int>,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val tierLabels = listOf(
        "Foreground",
        "Visible",
        "Secondary",
        "Hidden",
        "Content",
        "Empty"
    )
    val initial = List(6) { idx ->
        currentTiersMb.getOrNull(idx)?.coerceIn(4, 4096) ?: ((idx + 1) * 48)
    }
    var inputs by remember(currentTiersMb) {
        mutableStateOf(initial.map { it.toString() })
    }
    val parsedValues = inputs.map { it.trim().toIntOrNull() }
    val allValid = parsedValues.all { it != null && it in 4..4096 }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgModalSheet,
        shape = RoundedCornerShape(18.dp),
        icon = {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = primary.copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = "Kustom LMK Minfree (6-Tier MB)",
                fontSize = 15.5.sp,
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Sesuaikan batas kill memori per kategori proses (4 – 4096 MB).",
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    lineHeight = 16.sp
                )
                tierLabels.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEachIndexed { colIdx, label ->
                            val idx = rowIdx * 2 + colIdx
                            val valText = inputs[idx]
                            val validItem = parsedValues[idx]?.let { it in 4..4096 } == true
                            OutlinedTextField(
                                value = valText,
                                onValueChange = { raw ->
                                    val clean = raw.filter(Char::isDigit)
                                    inputs = inputs.toMutableList().also { it[idx] = clean }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                label = { Text("$label (MB)", fontSize = 11.sp) },
                                isError = !validItem,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primary,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedLabelColor = primary,
                                    unfocusedLabelColor = TextSecondary,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val values = parsedValues.filterNotNull()
                    if (values.size == 6) onConfirm(values)
                },
                enabled = allValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Terapkan 6-Tier", fontWeight = FontWeight.Bold)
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
