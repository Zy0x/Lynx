package com.noir.lynx.feature.battery.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.openCustomCurrentDialog
import com.noir.lynx.ui.setChargingMode
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

internal fun resolveActiveChargingModeKey(uiState: LynxUiState): String {
    val charging = uiState.state.charging
    return when {
        charging.chargingMode.equals("hyper", ignoreCase = true) || charging.extremeChargingEnabled -> "hyper"
        charging.chargingMode.equals("cool", ignoreCase = true) -> "cool"
        charging.chargingMode.equals("custom", ignoreCase = true) -> "custom"
        charging.chargingMode.equals("standard", ignoreCase = true) -> "standard"
        charging.chargingMode.isNotBlank() -> charging.chargingMode.lowercase()
        charging.limitCurrentMa in 500..2500 -> "cool"
        charging.limitCurrentMa > 2500 && charging.limitCurrentMa != 6000 -> "custom"
        else -> "standard"
    }
}

/**
 * ChargingLiveTelemetryHeroCard — Compact Zen Live Electrical & Waveform Hero for Tab 0.
 * Eliminates repetitive "disconnected" text clutter and separates live telemetry from mode controls.
 */
@Composable
fun ChargingLiveTelemetryHeroCard(
    uiState: LynxUiState,
    modifier: Modifier = Modifier
) {
    val state = uiState.state
    val battDetails = uiState.batteryDetails
    val activeMode = remember(
        state.charging.chargingMode,
        state.charging.extremeChargingEnabled,
        state.charging.limitCurrentMa
    ) { resolveActiveChargingModeKey(uiState) }

    val isPlugged = battDetails?.isPlugged == true
    val isCharging = battDetails?.isCharging == true
    val curLevel = (battDetails?.level ?: uiState.telemetry?.battLevel ?: 0).coerceIn(0, 100)
    val smartLimit = state.charging.maxBatteryPercent.coerceIn(50, 100)
    val isAutoCut = state.charging.autoCutEnabled
    val isOvernightLatched = isPlugged && isAutoCut && (battDetails?.isOvernightBypassLatched == true || curLevel >= 100)
    val isLimitLatched = isPlugged && isAutoCut && smartLimit < 100 &&
        (battDetails?.isSmartLimitLatched == true || (battDetails?.isBypassActive == true && curLevel >= (smartLimit - 2)))
    val isManualBypass = isPlugged && state.charging.bypassEnabled && battDetails?.isBypassActive == true
    val isNightGentle = isPlugged && (battDetails?.isNightGentleActive == true ||
        (state.charging.nightSleepGuardEnabled && isCharging && Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it >= 23 || it < 6 })) && !isManualBypass

    val cleanProtocol = battDetails?.fastChargeProtocol.orEmpty().trim().takeIf {
        it.isNotBlank() &&
            !it.contains("battery", ignoreCase = true) &&
            !it.contains("unknown", ignoreCase = true) &&
            !it.contains("discharg", ignoreCase = true)
    }

    // Physical Power & Protocol Status (Does NOT repeat the 2x2 Mode Grid selection below)
    val statusLabel = when {
        !isPlugged -> "Menggunakan Daya Baterai"
        isOvernightLatched -> "Auto-Cut 100% • Pengisian Dihentikan"
        isLimitLatched -> "Auto-Cut $smartLimit% • Direct Bypass"
        isManualBypass -> "Direct Bypass • Daya ke Motherboard"
        isNightGentle -> "Night Sleep Guard • Regulasi ~1.5A"
        cleanProtocol != null -> cleanProtocol
        else -> "Pengisian Daya Terhubung"
    }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val tertiaryAccent = MaterialTheme.colorScheme.tertiary
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)
    val heroAccent = when {
        !isPlugged -> when (activeMode) {
            "hyper" -> SemanticWarn
            "cool" -> secondaryAccent
            "custom" -> tertiaryAccent
            else -> primaryAccent
        }
        isOvernightLatched || isLimitLatched -> SemanticSafe
        isManualBypass -> bypassAccent
        activeMode == "hyper" -> SemanticWarn
        activeMode == "cool" -> secondaryAccent
        activeMode == "custom" -> tertiaryAccent
        else -> primaryAccent
    }

    val targetSoc = if (isAutoCut) smartLimit else 100
    val remainingPct = (targetSoc - curLevel).coerceAtLeast(0)
    val fullCapMah = battDetails?.fullChargeCapacityMah?.takeIf { it in 500..20_000 }?.toFloat() ?: 0f
    val chargeMaAbs = battDetails?.currentMa?.takeIf { it > 200 }?.toFloat() ?: 0f
    val etaMin = if (isCharging && !isManualBypass && chargeMaAbs > 0f && fullCapMah > 0f && remainingPct > 0) {
        kotlin.math.round((remainingPct / 100.0) * (fullCapMah / chargeMaAbs) * 60.0).toInt()
    } else 0
    val etaLabel = when {
        etaMin in 1..59 -> "~${etaMin}m → $targetSoc%"
        etaMin in 60..600 -> "~${etaMin / 60}j ${etaMin % 60}m → $targetSoc%"
        else -> ""
    }

    val animatedAccent by animateColorAsState(
        targetValue = heroAccent,
        animationSpec = tween(durationMillis = 200),
        label = "charging_hero_accent"
    )

    val tempC = battDetails?.realPhysicalTempC?.takeIf { it > 0f }
        ?: battDetails?.tempC?.takeIf { it > 0f }
        ?: uiState.telemetry?.temp?.toFloatOrNull()
        ?: 0f
    val tempColor = when {
        tempC >= 60f -> SemanticDanger
        tempC >= 45f -> SemanticWarn
        else -> SemanticSafe
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    animatedAccent.copy(alpha = 0.38f),
                    BorderSubtle
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Top Status Bar: Live status dot + concise mode status + temp badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = animatedAccent.copy(alpha = 0.20f),
                            modifier = Modifier.size(12.dp)
                        ) {}
                        Surface(
                            shape = CircleShape,
                            color = animatedAccent,
                            modifier = Modifier.size(6.dp)
                        ) {}
                    }
                    Text(
                        text = statusLabel,
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (tempC > 0f) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = tempColor.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, tempColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f°C", tempC),
                            color = tempColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // 2. Compact 2-Column Live Electrical Tiles (Zero Duplicate Metrics: Left = Watts, Right = Volts & SOC, Sparkline = Current mA)
            if (battDetails != null) {
                val inputWatt = if (battDetails.adapterWatt > 0.05f) battDetails.adapterWatt else battDetails.chargerWatt
                val netBattWatt = (battDetails.voltageMv.toFloat() * battDetails.currentMa.coerceAtLeast(0).toFloat()) / 1_000_000f
                val netWattDisplay = if (netBattWatt > 0.05f) netBattWatt else battDetails.chargerWatt
                val dischargingWatt = (battDetails.voltageMv.toFloat() * abs(battDetails.currentMa).toFloat()) / 1_000_000f
                val efficiency = battDetails.chargingEfficiencyPercent.coerceIn(0, 100)
                val isBypassState = isManualBypass || isOvernightLatched || isLimitLatched

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Left Tile: Power (Watts) & Conversion Efficiency
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (isPlugged) "Daya Pengisian" else "Daya Konsumsi",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            val wattColor = when {
                                !isPlugged -> TextPrimary
                                isManualBypass -> bypassAccent
                                isOvernightLatched || isLimitLatched -> SemanticSafe
                                battDetails.currentMa > 100 -> animatedAccent
                                else -> TextPrimary
                            }
                            val displayedWatt = if (!isPlugged) dischargingWatt else netWattDisplay
                            Text(
                                text = if (isBypassState) "0.0 W"
                                else if (displayedWatt > 0.05f) String.format(Locale.US, "%.1f W", displayedWatt) else "--",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = wattColor
                            )
                            val subLeft = when {
                                !isPlugged -> "Beban Sistem Real-Time"
                                isBypassState -> "Direct Power (Bypass)"
                                battDetails.isLaptopPort -> "Port USB (${battDetails.portType})"
                                inputWatt > 0.05f && efficiency > 0 -> String.format(Locale.US, "Adaptor %.1f W • %d%%", inputWatt, efficiency)
                                efficiency > 0 -> "Efisiensi Konversi $efficiency%"
                                else -> "Pasokan Adaptor Aktif"
                            }
                            Text(
                                text = subLeft,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Right Tile: Cell Voltage & Battery Level (%) + ETA
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Tegangan & Level Sel",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (battDetails.voltageMv > 0) String.format(Locale.US, "%.2f V", battDetails.voltageMv / 1000f) else "--",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (etaLabel.isNotEmpty()) "Kapasitas $curLevel% • $etaLabel" else "Kapasitas $curLevel%",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3. Real-time Bezier Sparkline Waveform (Exclusively owns Current mA)
            ChargingSparklineWaveform(
                samples = battDetails?.currentHistorySamples ?: emptyList(),
                currentMa = battDetails?.currentMa ?: 0,
                accentColor = when {
                    isManualBypass -> bypassAccent
                    isOvernightLatched || isLimitLatched -> SemanticSafe
                    isPlugged && activeMode == "hyper" -> SemanticWarn
                    isPlugged && activeMode == "cool" -> secondaryAccent
                    isPlugged && activeMode == "custom" -> tertiaryAccent
                    else -> primaryAccent
                }
            )
        }
    }
}

/**
 * FastChargingControlCard — Clean 2x2 Bento Matrix for Charging Mode Selection.
 * Zero redundant paragraph blocks or duplicate status pills.
 */
@Composable
fun FastChargingControlCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val state = uiState.state
    val battDetails = uiState.batteryDetails
    var showHyperConfirmDialog by remember { mutableStateOf(false) }

    val activeMode = remember(
        state.charging.chargingMode,
        state.charging.extremeChargingEnabled,
        state.charging.limitCurrentMa
    ) { resolveActiveChargingModeKey(uiState) }

    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val tertiaryAccent = MaterialTheme.colorScheme.tertiary
    val modes = listOf(
        ChargingModeItem(
            id = "cool",
            title = stringResource(R.string.battery_mode_cool),
            sub = "Limit Arus ~1.0A",
            icon = Icons.Default.AcUnit,
            accent = secondaryAccent
        ),
        ChargingModeItem(
            id = "standard",
            title = stringResource(R.string.battery_mode_standard),
            sub = "Regulasi OEM",
            icon = Icons.Default.Balance,
            accent = primaryAccent
        ),
        ChargingModeItem(
            id = "hyper",
            title = stringResource(R.string.battery_mode_hyper),
            sub = "Daya Maksimal",
            icon = Icons.Default.Bolt,
            accent = SemanticWarn
        ),
        ChargingModeItem(
            id = "custom",
            title = stringResource(R.string.battery_mode_custom),
            sub = if (activeMode == "custom") "${state.charging.limitCurrentMa} mA" else "Atur Manual (mA)",
            icon = Icons.Default.Tune,
            accent = tertiaryAccent
        )
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Cool & Standard
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChargingModeCard(
                item = modes[0],
                isSelected = activeMode == "cool",
                onClick = { viewModel.setChargingMode("cool", 1000) },
                modifier = Modifier.weight(1f)
            )
            ChargingModeCard(
                item = modes[1],
                isSelected = activeMode == "standard",
                onClick = { viewModel.setChargingMode("standard") },
                modifier = Modifier.weight(1f)
            )
        }

        // Row 2: Hyper & Custom
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChargingModeCard(
                item = modes[2],
                isSelected = activeMode == "hyper",
                onClick = {
                    if (activeMode != "hyper") {
                        showHyperConfirmDialog = true
                    }
                },
                modifier = Modifier.weight(1f)
            )
            ChargingModeCard(
                item = modes[3],
                isSelected = activeMode == "custom",
                onClick = {
                    viewModel.openCustomCurrentDialog()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Hyper Confirmation Dialog (CustomCurrentLimitDialog is hosted once in ChargingScreenLifecycle)
    if (showHyperConfirmDialog) {
        val maxWattStr = if (battDetails?.adapterWatt != null && battDetails.adapterWatt > 10f) {
            String.format(Locale.US, "%.0fW", battDetails.adapterWatt)
        } else {
            "Daya Maksimal Hardware"
        }
        LynxConfirmDialog(
            title = stringResource(R.string.battery_hyper_dialog_title),
            message = stringResource(R.string.battery_hyper_dialog_desc, maxWattStr),
            confirmLabel = stringResource(R.string.action_apply),
            dismissLabel = stringResource(R.string.action_cancel),
            icon = Icons.Default.Bolt,
            isDestructive = false,
            accentColor = SemanticWarn,
            onConfirm = {
                showHyperConfirmDialog = false
                viewModel.setChargingMode("hyper")
            },
            onDismiss = { showHyperConfirmDialog = false }
        )
    }
}

private data class ChargingModeItem(
    val id: String,
    val title: String,
    val sub: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val accent: Color
)

@Composable
private fun ChargingModeCard(
    item: ChargingModeItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) item.accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = tween(durationMillis = 180),
        label = "charging_card_bg_${item.id}"
    )
    val borderStroke by animateColorAsState(
        targetValue = if (isSelected) item.accent.copy(alpha = 0.42f) else BorderSubtle,
        animationSpec = tween(durationMillis = 180),
        label = "charging_card_border_${item.id}"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(if (isSelected) 1.dp else 0.8.dp, borderStroke),
        modifier = modifier
            .heightIn(min = 62.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) item.accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, if (isSelected) item.accent.copy(alpha = 0.40f) else BorderSubtle),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (isSelected) item.accent else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) item.accent else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSelected) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = item.accent.copy(alpha = 0.12f),
                            border = BorderStroke(0.6.dp, item.accent.copy(alpha = 0.35f))
                        ) {
                            Text(
                                "AKTIF",
                                color = item.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.sub,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = if (isSelected) item.accent.copy(alpha = 0.85f) else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
