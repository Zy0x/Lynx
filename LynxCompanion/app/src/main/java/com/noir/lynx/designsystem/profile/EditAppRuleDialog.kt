package com.noir.lynx.designsystem.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.AppIconImage

/**
 * EditAppRuleDialog — Material Design 3 App Profile Configuration Dialog.
 * Uses chunked grid selectors (>= 44dp touch targets), standard MD3 Switches, and >= 11sp typography.
 */
@Composable
fun EditAppRuleDialog(
    rule: AppProfileRule,
    isExistingRule: Boolean,
    supportedRefreshRates: List<Int> = listOf(60, 90, 120),
    availableProfiles: List<Pair<String, String>> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (AppProfileRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary

    var targetProf by remember(rule.packageName) { mutableStateOf(rule.targetProfile) }
    var targetHz by remember(rule.packageName) { mutableStateOf(rule.targetRefreshRate) }
    var autoHud by remember(rule.packageName) { mutableStateOf(rule.autoFloatingHud) }
    var isRuleEnabled by remember(rule.packageName) { mutableStateOf(rule.enabled) }
    var showExtremeWarning by remember { mutableStateOf(false) }

    val resolvedRefreshRates = remember(supportedRefreshRates) {
        val cleanList = supportedRefreshRates.filter { it in 30..240 }.distinct().sorted()
        if (cleanList.isEmpty()) listOf(60, 90, 120) else cleanList
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = BgModalSheet,
            border = BorderStroke(
                0.8.dp,
                Brush.verticalGradient(
                    listOf(BorderGlass, BorderSubtle)
                )
            ),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .heightIn(max = 640.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp)
            ) {
                // ── 1. Header Row (App identity + 48dp close button) ───
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.8.dp, BorderGlass),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AppIconImage(
                                    packageName = rule.packageName,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = rule.appName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (rule.isGame) {
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "GAME",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = rule.packageName,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup"),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // ── 2. Scrollable Configuration Sections ───────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Card 1: Master Rule Active Switch
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Status Aturan",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (isRuleEnabled) "Aktif saat aplikasi di foreground" else "Aturan dinonaktifkan sementara",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            Switch(
                                checked = isRuleEnabled,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isRuleEnabled = it
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgDeepOled,
                                    checkedTrackColor = accent,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = BgElevated,
                                    uncheckedBorderColor = BorderSubtle
                                )
                            )
                        }
                    }

                    // Card 2: Performance Profile Selector (2x2 Grid >= 44dp)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "Profil Performa",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Konfigurasi komputasi CPU & GPU",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                            Spacer(Modifier.height(8.dp))

                            val dangerColor = SemanticDanger
                            val secondaryColor = TextSecondary
                            val builtInProfiles = listOf(
                                "extreme" to ("Ekstrem" to dangerColor),
                                "performance" to ("Performa" to accent),
                                "balance" to ("Seimbang" to accent),
                                "powersave" to ("Hemat" to accent),
                                "dormant" to ("Pasif" to secondaryColor),
                            )
                            val profOptions = remember(availableProfiles, targetProf, accent, dangerColor, secondaryColor) {
                                val base = if (availableProfiles.isNotEmpty()) {
                                    availableProfiles.map { (id, label) ->
                                        val color = when (id.lowercase()) {
                                            "extreme" -> dangerColor
                                            "dormant" -> secondaryColor
                                            else -> accent
                                        }
                                        id to (label to color)
                                    }
                                } else {
                                    builtInProfiles
                                }
                                if (base.any { it.first.equals(targetProf, ignoreCase = true) } || targetProf.isBlank()) {
                                    base
                                } else {
                                    base + (targetProf to (targetProf.replaceFirstChar { it.uppercase() } to accent))
                                }
                            }
                            val profChunks = remember(profOptions) { profOptions.chunked(2) }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                profChunks.forEach { chunk ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        chunk.forEach { (prof, meta) ->
                                            val isSel = targetProf.equals(prof, ignoreCase = true)
                                            val profColor = meta.second
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    if (prof.equals("extreme", ignoreCase = true) && !targetProf.equals("extreme", ignoreCase = true)) {
                                                        showExtremeWarning = true
                                                    } else {
                                                        targetProf = prof
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSel) profColor.copy(alpha = 0.12f) else BgElevated,
                                                border = BorderStroke(
                                                    if (isSel) 0.9.dp else 0.6.dp,
                                                    if (isSel) profColor.copy(alpha = 0.42f) else BorderSubtle
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 44.dp)
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = meta.first,
                                                        color = if (isSel) profColor else TextSecondary,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        if (chunk.size < 2) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Card 3: Screen Refresh Rate Lock (Wrapped with chunked >= 44dp)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "Kunci Refresh Rate Layar",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Kunci refresh rate display saat aplikasi aktif",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                            Spacer(Modifier.height(8.dp))

                            val hzOptions: List<Pair<Int?, String>> = listOf(null to "Bawaan") +
                                resolvedRefreshRates.map { it to "${it}Hz" }
                            val hzChunks = remember(hzOptions) { hzOptions.chunked(3) }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                hzChunks.forEach { chunk ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        chunk.forEach { (hz, label) ->
                                            val isSel = targetHz == hz
                                            Surface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    targetHz = hz
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSel) accent.copy(alpha = 0.12f) else BgElevated,
                                                border = BorderStroke(
                                                    if (isSel) 0.9.dp else 0.6.dp,
                                                    if (isSel) accent.copy(alpha = 0.42f) else BorderSubtle
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 44.dp)
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        color = if (isSel) accent else TextSecondary,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        if (hzChunks.size > 1 && chunk.size < 3) {
                                            repeat(3 - chunk.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Card 4: Lynx Engine In-Game Overlay Toggle
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = "Lynx Engine Overlay",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Tampilkan overlay FPS, suhu, & daya watt real-time",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            Switch(
                                checked = autoHud,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    autoHud = it
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BgDeepOled,
                                    checkedTrackColor = accent,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = BgElevated,
                                    uncheckedBorderColor = BorderSubtle
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── 3. Symmetrical Action Buttons (48dp height) ────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isExistingRule) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDelete(rule.packageName)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = AccentRedDim,
                            border = BorderStroke(0.8.dp, AccentRed.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = AccentRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Hapus",
                                    color = AccentRed,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = BgElevated,
                            border = BorderStroke(0.6.dp, BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = "Batal",
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val updated = rule.copy(
                                targetProfile = targetProf,
                                targetRefreshRate = targetHz,
                                autoFloatingHud = autoHud,
                                enabled = isRuleEnabled
                            )
                            onSave(updated)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Simpan",
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExtremeWarning) {
        AlertDialog(
            onDismissRequest = { showExtremeWarning = false },
            containerColor = BgModalSheet,
            title = {
                Text(
                    text = "Peringatan Mode Ekstrem",
                    color = SemanticDanger,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "Mode Ekstrem mengunci frekuensi maksimum CPU/GPU dan melonggarkan batas termal. Disarankan memakai pendingin eksternal (phone cooler) agar baterai dan SoC tetap aman.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        targetProf = "extreme"
                        showExtremeWarning = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tetap Pilih", color = SemanticDanger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExtremeWarning = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }
}
