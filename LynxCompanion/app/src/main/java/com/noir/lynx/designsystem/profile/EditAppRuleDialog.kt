package com.noir.lynx.designsystem.profile

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.ui.AppIconImage

/**
 * EditAppRuleDialog — Material 3 Bottom Sheet for adding/editing per-app automation rules.
 * Supports adaptive light/dark colors, custom profiles, refresh-rate conflict warning,
 * live GPU boost override, quick app actions, and safe delete/extreme confirmations.
 */
@Composable
fun EditAppRuleDialog(
    rule: AppProfileRule,
    isExistingRule: Boolean,
    supportedRefreshRates: List<Int> = listOf(60, 90, 120),
    availableProfiles: List<Pair<String, String>> = emptyList(),
    hasGfxRefreshRateConflict: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (AppProfileRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current

    var targetProf by remember(rule.packageName) { mutableStateOf(rule.targetProfile) }
    var targetHz by remember(rule.packageName) { mutableStateOf(rule.targetRefreshRate) }
    var autoHud by remember(rule.packageName) { mutableStateOf(rule.autoFloatingHud) }
    var isRuleEnabled by remember(rule.packageName) { mutableStateOf(rule.enabled) }
    var gpuBoostLevel by remember(rule.packageName) { mutableStateOf(rule.gpuBoostLevel) }
    var showAdvanced by remember(rule.packageName) { mutableStateOf((rule.gpuBoostLevel ?: -1) >= 0) }
    var showExtremeWarning by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val resolvedRefreshRates = remember(supportedRefreshRates) {
        val cleanList = supportedRefreshRates.filter { it in 30..240 }.distinct().sorted()
        if (cleanList.isEmpty()) listOf(60, 90, 120) else cleanList
    }

    LynxModalBottomSheet(
        title = if (isExistingRule) "Ubah Aturan" else "Tambah Aturan",
        subtitle = "${rule.appName} · ${rule.packageName}",
        onDismiss = onDismiss
    ) {
        // App Identity & Quick Actions (only for existing rules)
        if (isExistingRule) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppIconImage(
                    packageName = rule.packageName,
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.packageManager.getLaunchIntentForPackage(rule.packageName)?.let { intent ->
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka Aplikasi", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${rule.packageName}")
                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            context.startActivity(intent)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Info Aplikasi", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 1. Master Rule Status
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isRuleEnabled = !isRuleEnabled
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Status Aturan", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            text = if (isRuleEnabled) "Aktif saat aplikasi dibuka" else "Aturan dijeda sementara",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = isRuleEnabled,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isRuleEnabled = it
                        }
                    )
                }
            }

            // 2. Performance Profile Selector (includes custom catalog profiles)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Profil Performa", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("Termasuk profil kustom dari Katalog Profil", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    Spacer(Modifier.height(8.dp))

                    val builtInProfiles = listOf(
                        "powersave" to "Hemat",
                        "balance" to "Seimbang",
                        "performance" to "Performa",
                        "extreme" to "Ekstrem",
                        "dormant" to "Pasif"
                    )
                    val profOptions = remember(availableProfiles, targetProf) {
                        val base = if (availableProfiles.isNotEmpty()) {
                            availableProfiles.filterNot { it.first.equals("auto", ignoreCase = true) }
                        } else builtInProfiles
                        if (base.any { it.first.equals(targetProf, ignoreCase = true) } || targetProf.isBlank()) base
                        else base + (targetProf to targetProf.replaceFirstChar { it.uppercase() })
                    }
                    val chunks = remember(profOptions) { profOptions.chunked(2) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        chunks.forEach { chunk ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunk.forEach { (id, label) ->
                                    val isSel = targetProf.equals(id, ignoreCase = true)
                                    val accentColor = when (id.lowercase()) {
                                        "extreme" -> sem.danger
                                        "powersave" -> sem.safe
                                        "performance" -> sem.warn
                                        "dormant" -> cs.onSurfaceVariant
                                        else -> cs.primary
                                    }
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (id.equals("extreme", ignoreCase = true) && !targetProf.equals("extreme", ignoreCase = true)) {
                                                showExtremeWarning = true
                                            } else {
                                                targetProf = id
                                            }
                                        },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (isSel) accentColor.copy(alpha = 0.14f) else cs.surfaceContainerLowest,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.6.dp,
                                            if (isSel) accentColor.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                            Text(
                                                text = label,
                                                color = if (isSel) accentColor else cs.onSurfaceVariant,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (chunk.size < 2) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 3. Refresh Rate Lock + Conflict Notice
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Kunci Refresh Rate Layar", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("Mengikuti mode panel yang didukung perangkat", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    Spacer(Modifier.height(8.dp))

                    val hzOptions: List<Pair<Int?, String>> = listOf(null to "Bawaan") +
                        resolvedRefreshRates.map { it to "$it Hz" }
                    val hzChunks = remember(hzOptions) { hzOptions.chunked(3) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        hzChunks.forEach { chunk ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunk.forEach { (hz, label) ->
                                    val isSel = targetHz == hz
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            targetHz = hz
                                        },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (isSel) cs.primaryContainer.copy(alpha = 0.65f) else cs.surfaceContainerLowest,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.6.dp,
                                            if (isSel) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                                            Text(
                                                text = label,
                                                color = if (isSel) cs.primary else cs.onSurfaceVariant,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                if (hzChunks.size > 1 && chunk.size < 3) repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }

                    if (hasGfxRefreshRateConflict && targetHz != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = sem.warn.copy(alpha = 0.12f),
                            border = BorderStroke(0.6.dp, sem.warn.copy(alpha = 0.38f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Catatan: Driver Grafis Per-Aplikasi juga menyetel batas refresh rate untuk aplikasi ini. Nilai di sini akan diterapkan saat aplikasi dibuka.",
                                color = sem.warn,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            // 4. Overlay Game (HUD)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            autoHud = !autoHud
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Overlay Game (HUD)", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text("Tampilkan FPS, suhu & daya saat bermain", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    }
                    Switch(
                        checked = autoHud,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            autoHud = it
                        }
                    )
                }
            }

            // 5. Collapsible Advanced Options (real supported GPU Boost override)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .clickable { showAdvanced = !showAdvanced },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Lanjutan (Opsional)", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text("Override boost GPU khusus aplikasi ini", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Boost GPU (Opsi Hardware)", color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            val boostOpts = listOf(null to "Bawaan", 0 to "Off", 1 to "Low", 2 to "High")
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                boostOpts.forEach { (lvl, label) ->
                                    val isSel = gpuBoostLevel == lvl
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            gpuBoostLevel = lvl
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) cs.primaryContainer.copy(alpha = 0.65f) else cs.surfaceContainerLowest,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.6.dp,
                                            if (isSel) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                            Text(
                                                text = label,
                                                color = if (isSel) cs.primary else cs.onSurfaceVariant,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "Proteksi daya saat gaming (Auto-Bypass / Auto-Limit) berlaku global dan diatur di Baterai & Pengisian.",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Symmetrical 48dp Bottom Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isExistingRule) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showDeleteConfirm = true
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                    border = BorderStroke(0.9.dp, cs.error.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Hapus", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            } else {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Batal", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                }
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSave(
                        rule.copy(
                            targetProfile = targetProf,
                            targetRefreshRate = targetHz,
                            autoFloatingHud = autoHud,
                            enabled = isRuleEnabled,
                            gpuBoostLevel = gpuBoostLevel
                        )
                    )
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Simpan", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }

    if (showExtremeWarning) {
        LynxConfirmDialog(
            title = "Peringatan Mode Ekstrem",
            message = "Mode Ekstrem mengunci frekuensi maksimum CPU/GPU dan melonggarkan batas termal. Disarankan memakai pendingin eksternal agar baterai dan SoC tetap aman.",
            confirmLabel = "Tetap Pilih",
            icon = Icons.Rounded.LocalFireDepartment,
            isDestructive = true,
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                targetProf = "extreme"
                showExtremeWarning = false
            },
            onDismiss = { showExtremeWarning = false }
        )
    }

    if (showDeleteConfirm) {
        LynxConfirmDialog(
            title = "Hapus aturan ${rule.appName}?",
            message = "Pengaturan profil per-aplikasi ini akan dihapus dari daftar otomasi.",
            confirmLabel = "Hapus",
            icon = Icons.Rounded.DeleteOutline,
            isDestructive = true,
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showDeleteConfirm = false
                onDelete(rule.packageName)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
