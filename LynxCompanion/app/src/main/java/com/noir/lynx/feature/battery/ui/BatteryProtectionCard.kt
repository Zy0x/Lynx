package com.noir.lynx.feature.battery.ui
import com.noir.lynx.ui.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.ui.LynxViewModel
import kotlin.math.round

@Composable
fun BatteryProtectionCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val state = uiState.state
    val isPlugged = uiState.batteryDetails?.isPlugged == true
    var showSmartLimitWarningDialog by remember { mutableStateOf(false) }
    var showBypassWarningDialog by remember { mutableStateOf(false) }
    var showBypassRequiresChargerDialog by remember { mutableStateOf(false) }
    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)
    val isBypassOn = state.charging.bypassEnabled && isPlugged
    val isSmartCutOn = state.charging.autoCutEnabled
    val isNightOn = state.charging.nightSleepGuardEnabled
    val badgeLabel = when {
        isBypassOn -> "Bypass Aktif"
        isSmartCutOn -> "Auto-Cut ${state.charging.maxBatteryPercent}%"
        isNightOn -> "Night 1.5A"
        else -> "Guard ≥41°C"
    }
    val badgeColor = when {
        isBypassOn -> bypassAccent
        isSmartCutOn -> SemanticSafe
        isNightOn -> secondaryAccent
        else -> SemanticSafe
    }

    LynxCard(
        title = stringResource(R.string.battery_protection_bypass_title),
        subtitle = "Isolasi arus baterai, auto-cut cerdas & pengisian malam",
        icon = Icons.Default.Shield,
        accentColor = primaryAccent,
        modifier = modifier,
        action = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeColor.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.38f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isBypassOn) Icons.Default.Shield else Icons.Default.Security,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = badgeLabel,
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) {
        // 1. Motherboard Bypass Switch (Concise 1-line subLabel)
        LynxSwitch(
            label = stringResource(R.string.battery_bypass_switch),
            subLabel = if (!isPlugged) {
                "Hubungkan kabel charger untuk mengaktifkan bypass"
            } else {
                "Alirkan daya langsung ke mesin (0 mA ke sel baterai)"
            },
            checked = state.charging.bypassEnabled && isPlugged,
            optimistic = false,
            onCheckedChange = { checked ->
                if (checked) {
                    if (!isPlugged) {
                        showBypassRequiresChargerDialog = true
                    } else {
                        showBypassWarningDialog = true
                    }
                } else {
                    viewModel.setBypassCharging(false)
                }
            }
        )

        HorizontalDivider(color = BorderGlass, modifier = Modifier.padding(vertical = 4.dp))

        // 2. Batas Pengisian Cerdas Toggle Switch (Concise 1-line subLabel)
        val isSmartLimitOn = state.charging.autoCutEnabled
        LynxSwitch(
            label = stringResource(R.string.battery_smart_charge_limit),
            subLabel = if (isSmartLimitOn) {
                "Aktif • Hentikan pengisian otomatis pada ${state.charging.maxBatteryPercent}%"
            } else {
                "Hentikan pengisian otomatis saat mencapai target %"
            },
            checked = isSmartLimitOn,
            optimistic = false,
            onCheckedChange = { checked ->
                if (checked) {
                    showSmartLimitWarningDialog = true
                } else {
                    viewModel.setAutoCutEnabled(false)
                }
            }
        )

        var maxBatteryValue by remember {
            mutableFloatStateOf(state.charging.maxBatteryPercent.toFloat())
        }
        var isInteractingSafety by remember { mutableStateOf(false) }
        var lastSafetyInteraction by remember { mutableLongStateOf(0L) }

        LaunchedEffect(state.charging.maxBatteryPercent) {
            if (!isInteractingSafety && (System.currentTimeMillis() - lastSafetyInteraction > 3500L)) {
                maxBatteryValue = state.charging.maxBatteryPercent.toFloat()
            }
        }

        // Progressive Disclosure: Only show slider and preset chips when Auto-Cut is ON
        AnimatedVisibility(
            visible = isSmartLimitOn,
            enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
            exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val smartLimitFull = stringResource(R.string.battery_smart_limit_full)
                LynxSlider(
                    label = "Target Batas Pengisian",
                    value = maxBatteryValue,
                    enabled = true,
                    onValueChange = {
                        isInteractingSafety = true
                        lastSafetyInteraction = System.currentTimeMillis()
                        maxBatteryValue = round(it)
                    },
                    onValueChangeFinished = {
                        isInteractingSafety = false
                        lastSafetyInteraction = System.currentTimeMillis()
                        viewModel.setMaxBatteryPercent(round(maxBatteryValue).toInt())
                    },
                    valueRange = 50f..100f,
                    steps = 49,
                    displayValue = if (maxBatteryValue >= 99.5f) {
                        smartLimitFull
                    } else {
                        "${round(maxBatteryValue).toInt()}% (Auto-Cut)"
                    },
                    formatDisplay = { v ->
                        val p = round(v).toInt()
                        if (p >= 100) smartLimitFull else "$p% (Auto-Cut)"
                    },
                    accentColor = primaryAccent
                )

                // Quick Preset Chips (1-Tap Convenience)
                val presets = listOf(
                    75 to "75%",
                    80 to "80% Optimal",
                    85 to "85%",
                    90 to "90%",
                    95 to "95%"
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(presets) { (pct, label) ->
                        val isSelected = round(maxBatteryValue).toInt() == pct
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) primaryAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                if (isSelected) 1.dp else 0.8.dp,
                                if (isSelected) primaryAccent.copy(alpha = 0.35f) else BorderSubtle
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    maxBatteryValue = pct.toFloat()
                                    viewModel.setMaxBatteryPercent(pct)
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) primaryAccent else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = BorderGlass, modifier = Modifier.padding(vertical = 4.dp))

        // 3. Overnight Gentle Charging Switch (Concise 1-line subLabel)
        LynxSwitch(
            label = stringResource(R.string.battery_night_sleep_guard),
            subLabel = "Batasi arus ~1.5A otomatis pada pukul 23:00 – 06:00",
            checked = state.charging.nightSleepGuardEnabled,
            onCheckedChange = { viewModel.setNightSleepGuard(it) }
        )
    }

    // Confirmation Dialog for Smart Charging Limit (Batas Pengisian Cerdas)
    if (showSmartLimitWarningDialog) {
        LynxConfirmDialog(
            title = stringResource(R.string.battery_smart_limit_dialog_title),
            message = stringResource(R.string.battery_smart_limit_dialog_desc),
            confirmLabel = stringResource(R.string.action_understand_activate),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Shield,
            accentColor = primaryAccent,
            onConfirm = {
                showSmartLimitWarningDialog = false
                viewModel.setAutoCutEnabled(true)
            },
            onDismiss = { showSmartLimitWarningDialog = false }
        )
    }

    // Confirmation Dialog for Motherboard Bypass
    if (showBypassWarningDialog) {
        LynxConfirmDialog(
            title = stringResource(R.string.battery_bypass_dialog_title),
            message = stringResource(R.string.battery_bypass_dialog_desc),
            confirmLabel = stringResource(R.string.action_understand_activate),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Warning,
            accentColor = bypassAccent,
            onConfirm = {
                showBypassWarningDialog = false
                viewModel.setBypassCharging(true)
            },
            onDismiss = { showBypassWarningDialog = false }
        )
    }

    // Warning Dialog when Bypass is attempted without a Charger
    if (showBypassRequiresChargerDialog) {
        LynxConfirmDialog(
            title = "Charger Belum Terhubung",
            message = "Fitur Bypass Charging membutuhkan pasokan daya langsung dari kabel charger.\n\nMengaktifkan bypass saat kabel terlepas dapat menyebabkan drop daya mendadak.\n\nHubungkan kabel charger terlebih dahulu.",
            confirmLabel = "Mengerti",
            dismissLabel = "Tutup",
            icon = Icons.Default.Warning,
            accentColor = bypassAccent,
            onConfirm = { showBypassRequiresChargerDialog = false },
            onDismiss = { showBypassRequiresChargerDialog = false }
        )
    }
}
