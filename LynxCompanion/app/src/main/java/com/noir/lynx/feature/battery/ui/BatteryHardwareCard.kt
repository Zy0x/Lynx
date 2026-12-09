package com.noir.lynx.feature.battery.ui
import com.noir.lynx.ui.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.BatteryInfoStats
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.ui.LynxViewModel
import java.util.Locale

@Composable
fun BatteryHardwareCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val stats = uiState.batteryInfoStats
    val currentLevel = stats.currentLevel.takeIf { it > 0 } ?: (uiState.batteryDetails?.level ?: 0)
    BatteryHardwareCard(
        stats = stats,
        currentLevel = currentLevel,
        isCalibrating = uiState.isCalibratingBattery,
        onCalibrate = { viewModel.calibrateBatteryStats() },
        onOpenDetail = { viewModel.openBatteryDetailSheet() },
        modifier = modifier
    )
}

@Composable
fun BatteryHardwareCard(
    stats: BatteryInfoStats,
    currentLevel: Int,
    isCalibrating: Boolean,
    onCalibrate: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
    activeICName: String = "",
    hardwarePlatform: String = ""
) {
    var showCalibrateConfirm by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = colorScheme.primary
    val resolvedChipName = stats.fuelGaugeChip.takeIf { it.isNotBlank() && it != "-" }
        ?: activeICName.takeIf { it.isNotBlank() && !it.startsWith("Standby", ignoreCase = true) }
        ?: hardwarePlatform.takeIf { it.isNotBlank() }?.let { "Fuel Gauge ($it)" }
        ?: "PMIC Standard"
    val soh = stats.stateOfHealthPercent.coerceIn(0, 100)
    val wear = stats.wearLevelPercent.coerceIn(0, 100)
    val sohAccent = when {
        soh <= 0 -> primaryAccent
        soh >= 80 -> SemanticSafe
        soh >= 65 -> SemanticWarn
        else -> SemanticDanger
    }
    val lostMah = if (stats.designCapacityMah > stats.fullChargeCapacityMah && stats.fullChargeCapacityMah > 0) {
        stats.designCapacityMah - stats.fullChargeCapacityMah
    } else 0
    val nominalV = if (stats.nominalVoltageMv > 0) stats.nominalVoltageMv / 1000f else 3.85f
    val designWh = if (stats.designCapacityMah > 0) (stats.designCapacityMah * nominalV) / 1000f else 0f
    val fullWh = if (stats.fullChargeCapacityMah > 0) (stats.fullChargeCapacityMah * nominalV) / 1000f else 0f

    LynxCard(
        title = stringResource(R.string.battery_hardware_card_title),
        subtitle = "Kesehatan sel (SoH), kapasitas BMS & diagnostik sensor fisik",
        icon = Icons.Default.Memory,
        accentColor = primaryAccent,
        modifier = modifier
    ) {
        // 1. State of Health (SoH) & Cell Degradation Hero Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(0.8.dp, sohAccent.copy(alpha = 0.40f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = null,
                            tint = sohAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kesehatan Sel Baterai (SoH)",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (soh > 0) "$soh% Kapasitas Utuh" else "Kesehatan Kernel: ${stats.kernelHealthText}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = sohAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, sohAccent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = stats.healthVerdictBadge.ifBlank { stats.kernelHealthText },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = sohAccent,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                if (soh > 0) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(BgSurfaceLowest)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((soh / 100f).coerceIn(0.05f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(sohAccent.copy(alpha = 0.8f), sohAccent)
                                    )
                                )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (lostMah > 0) "Degradasi sel: $wear% (-$lostMah mAh)" else "Degradasi sel: 0% (Utuh)",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            text = stats.remainingCycleEstimateText,
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 2. 2x2 Primary Hardware Capacities & Cycle Count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(modifier = Modifier.padding(11.dp)) {
                    Text(
                        text = stringResource(R.string.battery_design_capacity),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (stats.designCapacityMah > 0) "${stats.designCapacityMah} mAh" else "-",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    if (designWh > 0f) {
                        Text(
                            text = String.format(Locale.US, "≈ %.1f Wh (%.2fV)", designWh, nominalV),
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(modifier = Modifier.padding(11.dp)) {
                    Text(
                        text = stringResource(R.string.battery_full_charge_capacity),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (stats.fullChargeCapacityMah > 0) "${stats.fullChargeCapacityMah} mAh" else "-",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    if (fullWh > 0f) {
                        Text(
                            text = String.format(Locale.US, "≈ %.1f Wh aktual", fullWh),
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(modifier = Modifier.padding(11.dp)) {
                    Text(
                        text = stringResource(R.string.battery_remaining_charge),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (stats.remainingChargeMah > 0) "${stats.remainingChargeMah} mAh ($currentLevel%)" else "$currentLevel%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(modifier = Modifier.padding(11.dp)) {
                    Text(
                        text = stringResource(R.string.battery_cycle_count),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (stats.cycleCount >= 0) stringResource(R.string.battery_cycles_suffix, stats.cycleCount) else stats.kernelHealthText.ifBlank { "-" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 3. Multi-Point Thermal Sensors Strip (Battery, Charger IC, USB Port when available)
        val hasMultiThermal = stats.bmsTempC > 0f || stats.chargerIcTempC > 0f || stats.usbPortTempC > 0f
        if (hasMultiThermal) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (stats.bmsTempC > 0f) {
                    ThermalSensorChip(
                        label = "Suhu Sel BMS",
                        tempC = stats.bmsTempC,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (stats.chargerIcTempC > 0f) {
                    ThermalSensorChip(
                        label = "Charger IC",
                        tempC = stats.chargerIcTempC,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (stats.usbPortTempC > 0f) {
                    ThermalSensorChip(
                        label = "Port USB",
                        tempC = stats.usbPortTempC,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // 4. Non-Redundant BMS Hardware Architecture Details
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.battery_fuel_gauge_chip),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Text(
                        text = resolvedChipName,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.battery_tech_kernel_health),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Text(
                        text = "${stats.technology} • ${stats.kernelHealthText}",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (stats.batteryResistanceMohm > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Resistansi Internal Sel (ESR)",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            text = "${stats.batteryResistanceMohm} mΩ",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }
                }
                if (stats.averageCurrentMa != 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Arus Rata-rata BMS",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            text = "${stats.averageCurrentMa} mA",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (stats.averageCurrentMa > 0) primaryAccent else TextPrimary,
                            maxLines = 1
                        )
                    }
                }
                if (stats.negotiatedProtocolText != "-" && stats.isCharging) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Protokol & VBUS Aktif",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Text(
                            text = if (stats.vbusVoltageV > 0f) {
                                String.format(Locale.US, "%s (%.2f V)", stats.negotiatedProtocolText, stats.vbusVoltageV)
                            } else stats.negotiatedProtocolText,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 5. Button: View complete raw ADC details (48.dp touch target)
        Surface(
            onClick = onOpenDetail,
            shape = RoundedCornerShape(12.dp),
            color = primaryAccent.copy(alpha = 0.12f),
            border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Analytics, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.battery_open_adc_matrix), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = primaryAccent)
            }
        }

        Spacer(Modifier.height(8.dp))

        // 6. Button: Calibrate & Reset Battery Stats with confirmation dialog (48.dp touch target)
        Surface(
            onClick = { if (!isCalibrating) showCalibrateConfirm = true },
            enabled = !isCalibrating,
            shape = RoundedCornerShape(12.dp),
            color = SemanticDanger.copy(alpha = 0.12f),
            border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCalibrating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = SemanticDanger,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.battery_calibrating), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SemanticDanger)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = SemanticDanger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.battery_calibrate_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SemanticDanger)
                }
            }
        }
    }

    if (showCalibrateConfirm) {
        LynxConfirmDialog(
            title = "Kalibrasi Fuel Gauge & Reset Statistik?",
            message = "Tindakan ini menyinkronkan ulang pembacaan fuel gauge kernel dan mereset riwayat siklus berjalan (SOT, langkah 1%, dan konsumsi aplikasi).",
            confirmLabel = "Kalibrasi Sekarang",
            dismissLabel = "Batal",
            icon = Icons.Default.Refresh,
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                showCalibrateConfirm = false
                onCalibrate()
            },
            onDismiss = { showCalibrateConfirm = false }
        )
    }
}

@Composable
private fun ThermalSensorChip(
    label: String,
    tempC: Float,
    modifier: Modifier = Modifier
) {
    val chipColor = when {
        tempC >= 60f -> SemanticDanger
        tempC >= 45f -> SemanticWarn
        else -> SemanticSafe
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, chipColor.copy(alpha = 0.40f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Thermostat,
                    contentDescription = null,
                    tint = chipColor,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f°C", tempC),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = chipColor,
                maxLines = 1
            )
        }
    }
}
