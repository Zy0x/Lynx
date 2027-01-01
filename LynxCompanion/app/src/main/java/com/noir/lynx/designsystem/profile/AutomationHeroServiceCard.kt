package com.noir.lynx.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.*

/**
 * AutomationHeroServiceCard — Calm Zen Service Card for App Automation.
 * Replaces dense preachy paragraphs with serene, intuitive system indicators.
 */
@Composable
fun AutomationHeroServiceCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showActivationDialog by remember { mutableStateOf(false) }
    var dontShowAgain by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("lynx_automation_prefs", Context.MODE_PRIVATE) }
    val isSuppressed = remember { prefs.getBoolean("suppress_automation_confirm_dialog", false) }

    val isAutomationRunning = uiState.isAppAutomationActive || com.noir.lynx.service.LynxAppAutomationService.isRunning
    val activeGamePkg = com.noir.lynx.service.LynxAppAutomationService.activeGamePackage
    val activeGameName = uiState.automationActiveGameName ?: com.noir.lynx.service.LynxAppAutomationService.activeGameName
    val hasOverride = uiState.state.profileOverrides.isNotEmpty() || activeGamePkg != null
    val enabledRulesCount = uiState.appProfileRules.count { it.enabled }

    val baselineId = uiState.automationBaselineProfile.ifBlank {
        com.noir.lynx.service.LynxAppAutomationService.currentBaseline
    }
    val baselineDisplayName = when (baselineId.lowercase().trim()) {
        "performance" -> "Performa Tinggi"
        "extreme" -> "Ekstrem"
        "powersave" -> "Hemat Daya"
        else -> "Seimbang"
    }

    val accent = MaterialTheme.colorScheme.primary
    if (showActivationDialog) {
        AlertDialog(
            onDismissRequest = { showActivationDialog = false },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, accent.copy(alpha = 0.35f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoMode,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            },
            title = {
                Text(
                    text = "Aktifkan Otomasi Profil?",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Layanan akan otomatis menerapkan profil performa saat aplikasi dibuka dan kembali ke profil sistem saat ditutup.",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dontShowAgain = !dontShowAgain
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = dontShowAgain,
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dontShowAgain = it
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = accent,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                uncheckedColor = TextSecondary
                            )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Jangan tampilkan lagi",
                            color = TextPrimary,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (dontShowAgain) {
                            prefs.edit().putBoolean("suppress_automation_confirm_dialog", true).apply()
                        }
                        showActivationDialog = false
                        viewModel.toggleAppAutomation(context, true)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Aktifkan",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showActivationDialog = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Batal",
                        color = TextSecondary,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            0.8.dp,
            if (isAutomationRunning) accent.copy(alpha = 0.28f) else BorderSubtle
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Row 1: Compact Status Bar (Layanan Latar & Indicators)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = (if (isAutomationRunning) accent else TextSecondary).copy(alpha = 0.18f),
                            modifier = Modifier.size(10.dp)
                        ) {}
                        Surface(
                            shape = CircleShape,
                            color = if (isAutomationRunning) accent else TextSecondary.copy(alpha = 0.55f),
                            modifier = Modifier.size(5.dp)
                        ) {}
                    }
                    Text(
                        text = "Layanan Latar",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isAutomationRunning) SemanticSafe.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.6.dp,
                            if (isAutomationRunning) SemanticSafe.copy(alpha = 0.35f) else BorderSubtle
                        )
                    ) {
                        Text(
                            text = if (isAutomationRunning) "Aktif" else "Nonaktif",
                            color = if (isAutomationRunning) SemanticSafe else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                        )
                    }

                    if (hasOverride) {
                        Surface(
                            shape = CircleShape,
                            color = SemanticWarn.copy(alpha = 0.12f),
                            border = BorderStroke(0.6.dp, SemanticWarn.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = if (activeGameName != null) "Mengunci: $activeGameName" else "Override Aktif",
                                color = SemanticWarn,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Row 2: Master Switch & Clean Description
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAutomationRunning) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.6.dp,
                        if (isAutomationRunning) accent.copy(alpha = 0.32f) else BorderSubtle
                    ),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoMode,
                            contentDescription = null,
                            tint = if (isAutomationRunning) MaterialTheme.colorScheme.onPrimaryContainer else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Pemantauan Per Aplikasi",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Terapkan profil otomatis saat app atau game dibuka.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                }

                Switch(
                    checked = uiState.isAppAutomationActive,
                    onCheckedChange = { enable ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (enable) {
                            if (isSuppressed) {
                                viewModel.toggleAppAutomation(context, true)
                            } else {
                                showActivationDialog = true
                            }
                        } else {
                            viewModel.toggleAppAutomation(context, false)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        uncheckedBorderColor = BorderGlass
                    )
                )
            }

            Spacer(Modifier.height(8.dp))

            // Row 3: Baseline & Active Rules Info Strip
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Pulih ke:",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = baselineDisplayName,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text("•", color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Aturan:",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "$enabledRulesCount aktif",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = BorderSubtle, thickness = 0.6.dp)
            Spacer(Modifier.height(8.dp))

            // Row 4: Buffer Transisi / Cooldown
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Jeda Transisi",
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )

                val cooldownLabel = when (uiState.appAutomationCooldownSeconds) {
                    0 -> "Terkunci"
                    60 -> "1 Menit"
                    180 -> "3 Menit"
                    else -> "${uiState.appAutomationCooldownSeconds} Detik"
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.6.dp, BorderSubtle)
                ) {
                    Text(
                        text = cooldownLabel,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            val cooldownOptions = listOf(
                5 to "5s",
                30 to "30s",
                60 to "1m",
                180 to "3m",
                0 to "Kunci"
            )

            // Segmented Pills (>= 44dp touch height)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.6.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    cooldownOptions.forEach { (sec, label) ->
                        val isSelected = uiState.appAutomationCooldownSeconds == sec
                        val animBg by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else Color.Transparent,
                            animationSpec = tween(150),
                            label = "cd_bg_$sec"
                        )
                        val animText by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextSecondary,
                            animationSpec = tween(150),
                            label = "cd_txt_$sec"
                        )

                        Surface(
                            onClick = {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setAppAutomationCooldownSeconds(context, sec)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = animBg,
                            border = if (isSelected) BorderStroke(0.8.dp, accent.copy(alpha = 0.40f)) else null,
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    color = animText,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Mencegah penurunan performa saat beralih aplikasi sementara.",
                color = TextTertiary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

/**
 * Backward-compatible alias for AutomationHeroServiceCard.
 */
@Composable
fun AutomationServiceTopSection(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    modifier: Modifier = Modifier
) {
    AutomationHeroServiceCard(
        uiState = uiState,
        viewModel = viewModel,
        context = context,
        modifier = modifier
    )
}
