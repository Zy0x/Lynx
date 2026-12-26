package com.noir.lynx.feature.battery.ui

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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.setAutoCutEnabled
import com.noir.lynx.ui.setBypassCharging
import com.noir.lynx.ui.setDualCellMultiplier
import com.noir.lynx.ui.setMaxBatteryPercent
import com.noir.lynx.ui.setNightSleepGuard
import com.noir.lynx.ui.setSmartTapering
import com.noir.lynx.ui.setTempCutoff
import kotlin.math.round

@Composable
fun BatteryProtectionCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val caps = uiState.chargingCapabilities
    val isPlugged = uiState.batteryDetails?.isPlugged == true
    var showSmartLimitWarningDialog by remember { mutableStateOf(false) }
    var showBypassWarningDialog by remember { mutableStateOf(false) }
    var showBypassRequiresChargerDialog by remember { mutableStateOf(false) }
    var showAdvancedSafety by remember { mutableStateOf(false) }

    val primaryAccent = colorScheme.primary
    val secondaryAccent = colorScheme.secondary
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)

    val isBypassOn = state.charging.bypassEnabled && isPlugged
    val isSmartCutOn = state.charging.autoCutEnabled
    val isNightOn = state.charging.nightSleepGuardEnabled
    val tempCutoff = state.charging.tempCutoffC.coerceIn(38, 52)

    val badgeLabel = when {
        isBypassOn -> "Bypass Aktif"
        isSmartCutOn -> "Auto-Cut ${state.charging.maxBatteryPercent}%"
        isNightOn -> "Night 1.5A"
        else -> "Cutoff ≥${tempCutoff}°C"
    }
    val badgeColor = when {
        isBypassOn -> bypassAccent
        isSmartCutOn -> SemanticSafe
        isNightOn -> secondaryAccent
        else -> primaryAccent
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = primaryAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Proteksi & Bypass Daya",
                            color = colorScheme.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = caps?.bypassSupportSummary
                                ?: "Isolasi arus baterai, auto-cut & pengisian malam",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, badgeColor.copy(alpha = 0.42f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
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
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(8.dp))

            // 1. Motherboard Bypass Switch
            LynxSwitch(
                label = stringResource(R.string.battery_bypass_switch),
                subLabel = if (!isPlugged) {
                    "Hubungkan kabel charger untuk mengaktifkan bypass"
                } else if (caps?.hasDedicatedHwBypass == true) {
                    "Alirkan daya langsung ke mesin (Hardware Dual-Path)"
                } else {
                    "Alirkan daya langsung ke mesin (0 mA ke sel baterai)"
                },
                checked = isBypassOn,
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

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 4.dp))

            // 2. Smart Charge Limit (Auto-Cut)
            LynxSwitch(
                label = stringResource(R.string.battery_smart_charge_limit),
                subLabel = if (isSmartCutOn) {
                    "Aktif • Hentikan pengisian otomatis pada ${state.charging.maxBatteryPercent}%"
                } else {
                    "Hentikan pengisian otomatis saat mencapai target %"
                },
                checked = isSmartCutOn,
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

            AnimatedVisibility(
                visible = isSmartCutOn,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 6.dp),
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

                    // Equal-width non-scrollable 5-preset row (Zero hidden LazyRow scrolling)
                    val presets = listOf(75, 80, 85, 90, 95)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { pct ->
                            val isSelected = round(maxBatteryValue).toInt() == pct
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) primaryAccent.copy(alpha = 0.16f) else BgSurfaceLowest,
                                border = BorderStroke(
                                    if (isSelected) 1.dp else 0.7.dp,
                                    if (isSelected) primaryAccent.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        maxBatteryValue = pct.toFloat()
                                        viewModel.setMaxBatteryPercent(pct)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (pct == 80) "80%" else "$pct%",
                                        color = if (isSelected) primaryAccent else colorScheme.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 4.dp))

            // 3. Night Sleep Guard
            LynxSwitch(
                label = stringResource(R.string.battery_night_sleep_guard),
                subLabel = "Batasi arus ~1.5A otomatis pada pukul 23:00 – 06:00",
                checked = isNightOn,
                onCheckedChange = { viewModel.setNightSleepGuard(it) }
            )

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 4.dp))

            // 4. Smart Tapering (>=80% voltage trickle guard)
            LynxSwitch(
                label = "Perlambatan Pengisian (≥80%)",
                subLabel = "Turunkan arus bertahap saat mendekati penuh demi usia sel",
                checked = state.charging.smartTaperingEnabled,
                onCheckedChange = { viewModel.setSmartTapering(it) }
            )

            Spacer(Modifier.height(6.dp))

            // 4b. Synced 2-Layer Gaming Guard Summary (configured inside Otomasi Aplikasi)
            val hasHwBypassCap = caps?.hasDedicatedHwBypass == true
            val gamingGuardSummary = when {
                state.charging.gameAutoBypassEnabled && (caps == null || hasHwBypassCap) -> "Lapis 1: Auto-Bypass 5V"
                state.charging.gameAutoLimitEnabled && state.charging.gameLimitCurrentMa > 0 -> "Lapis 2: Flat ${state.charging.gameLimitCurrentMa} mA"
                state.charging.gameAutoLimitEnabled -> "Lapis 2: Adaptif 1.5–1.7A"
                else -> "Nonaktif"
            }
            val gamingGuardAccent = when {
                state.charging.gameAutoBypassEnabled && (caps == null || hasHwBypassCap) -> bypassAccent
                state.charging.gameAutoLimitEnabled -> SemanticSafe
                else -> colorScheme.onSurfaceVariant
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Proteksi Daya Gaming (Otomasi)",
                            color = colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Atur strategi 2-lapis di menu Otomasi Aplikasi",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = gamingGuardAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, gamingGuardAccent.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = gamingGuardSummary,
                            color = gamingGuardAccent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // 5. Expandable Thermal Cutoff & Dual-Cell Tuning Drawer (Progressive Disclosure)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showAdvancedSafety = !showAdvancedSafety }
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Batas Suhu Pengisian & Konfigurasi Sel",
                                color = colorScheme.onSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Cutoff ${tempCutoff}°C • Sel ${state.charging.dualCellMultiplier}S (${if (state.charging.dualCellMultiplier == 2) "Dual-Cell" else "Single Cell"})",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (showAdvancedSafety) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = showAdvancedSafety,
                        enter = expandVertically(animationSpec = tween(200)) + fadeIn(),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f), thickness = 0.7.dp)

                            Text(
                                text = "Batas Suhu Aman Pengisian (Thermal Cutoff)",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(41 to "41°C Sejuk", 43 to "43°C", 45 to "45°C OEM", 48 to "48°C Tinggi").forEach { (temp, label) ->
                                    val isSel = tempCutoff == temp
                                    val pillAccent = if (temp >= 48) SemanticWarn else primaryAccent
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) pillAccent.copy(alpha = 0.16f) else colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.7.dp,
                                            if (isSel) pillAccent.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { viewModel.setTempCutoff(temp) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                            Text(
                                                text = label,
                                                color = if (isSel) pillAccent else colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Topologi Sel Baterai (Kalkulasi Daya Dual-Cell 2S)",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(1 to "1S • Single Cell", 2 to "2S • Dual-Cell").forEach { (mult, label) ->
                                    val isSel = state.charging.dualCellMultiplier == mult
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) primaryAccent.copy(alpha = 0.16f) else colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.7.dp,
                                            if (isSel) primaryAccent.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { viewModel.setDualCellMultiplier(mult) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                            Text(
                                                text = label,
                                                color = if (isSel) primaryAccent else colorScheme.onSurfaceVariant,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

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
