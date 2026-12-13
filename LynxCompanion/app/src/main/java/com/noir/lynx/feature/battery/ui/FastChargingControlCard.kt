package com.noir.lynx.feature.battery.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.battery.model.resolveChargingUiSummary
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.openCustomCurrentDialog
import com.noir.lynx.ui.setChargingMode
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

internal fun resolveActiveChargingModeKey(uiState: LynxUiState): String =
    resolveChargingUiSummary(uiState.state.charging, uiState.batteryDetails).activeModeKey

/**
 * ChargingLiveTelemetryHeroCard — Unified MD3 Hero Card for Battery & Charging Tab 0.
 * Matches CpuDashboardHeroCard, GpuStatusHeroCard & ThermalHeroCard hierarchy:
 * - Calmer surfaceContainerLow + 0.8dp outlineVariant border
 * - Architecture badge & thermal status pill
 * - Icon anchor + active mode summary
 * - 2 BgSurfaceLowest electrical stat cells (Watts & Voltage/SoC)
 * - Concise inline Hardware Architecture & PMIC Control metadata
 * - Live current Bezier waveform
 */
@Composable
fun ChargingLiveTelemetryHeroCard(
    uiState: LynxUiState,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val battDetails = uiState.batteryDetails
    val caps = uiState.chargingCapabilities
    val summary = remember(state.charging, battDetails) {
        resolveChargingUiSummary(state.charging, battDetails)
    }
    val activeMode = summary.activeModeKey

    val isPlugged = battDetails?.isPlugged == true
    val isCharging = battDetails?.isCharging == true
    val curLevel = (battDetails?.level ?: uiState.telemetry?.battLevel ?: 0).coerceIn(0, 100)
    val smartLimit = state.charging.maxBatteryPercent.coerceIn(50, 100)
    val isAutoCut = state.charging.autoCutEnabled
    val isOvernightLatched = isPlugged && isAutoCut && (battDetails?.isOvernightBypassLatched == true || curLevel >= 100)
    val isLimitLatched = isPlugged && isAutoCut && smartLimit < 100 &&
        (battDetails?.isSmartLimitLatched == true || (battDetails?.isBypassActive == true && curLevel >= (smartLimit - 2)))
    val isManualBypass = isPlugged && state.charging.bypassEnabled && battDetails?.isBypassActive == true
    val isGameGuardBypass = isPlugged && battDetails?.gameChargeGuardLayer == "bypass"
    val isGameGuardLimit = isPlugged && (battDetails?.gameChargeGuardLayer == "limit_auto" || battDetails?.gameChargeGuardLayer == "limit_manual")
    val isNightGentle = isPlugged && (battDetails?.isNightGentleActive == true ||
        (state.charging.nightSleepGuardEnabled && isCharging && Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it >= 23 || it < 6 })) && !isManualBypass && !isGameGuardBypass

    val cleanProtocol = battDetails?.fastChargeProtocol.orEmpty().trim().takeIf {
        it.isNotBlank() &&
            !it.contains("battery", ignoreCase = true) &&
            !it.contains("unknown", ignoreCase = true) &&
            !it.contains("discharg", ignoreCase = true)
    }

    val powerSourceSub = when {
        !isPlugged -> "Menggunakan daya baterai internal — mode siap diterapkan saat charger terhubung."
        isOvernightLatched -> "Auto-Cut 100% aktif — arus masuk dihentikan untuk menjaga sel."
        isLimitLatched -> "Auto-Cut $smartLimit% aktif — daya dialihkan langsung (Bypass)."
        isGameGuardBypass -> "Proteksi Gaming Lapis 1 aktif — Direct Bypass 5V sejuk saat bermain."
        isGameGuardLimit -> "Proteksi Gaming Lapis 2 aktif — Limit arus aman ${battDetails?.gameChargeGuardMa ?: 1600} mA."
        isManualBypass -> "Direct Bypass aktif — adaptor memberi daya ke motherboard tanpa mengisi sel."
        isNightGentle -> "Night Sleep Guard aktif — regulasi pengisian sejuk ~1.5A."
        cleanProtocol != null -> "Terhubung: $cleanProtocol • ${battDetails?.portType ?: "Adaptor"}"
        else -> "Pengisian daya terhubung — ${summary.modeDescription}"
    }

    val primaryAccent = colorScheme.primary
    val secondaryAccent = colorScheme.secondary
    val tertiaryAccent = colorScheme.tertiary
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)

    val (heroTitle, heroIcon, heroAccent) = when {
        isManualBypass || isGameGuardBypass || isOvernightLatched || isLimitLatched -> Triple(
            when {
                isOvernightLatched -> "Auto-Cut 100%"
                isLimitLatched -> "Auto-Cut $smartLimit%"
                isGameGuardBypass -> "Auto-Bypass Gaming"
                else -> "Bypass Motherboard"
            },
            Icons.Default.Shield,
            if (isManualBypass || isGameGuardBypass) bypassAccent else SemanticSafe
        )
        isGameGuardLimit -> Triple(
            "Limit Gaming ${battDetails?.gameChargeGuardMa ?: 1600} mA",
            Icons.Default.Shield,
            SemanticSafe
        )
        activeMode == "cool" -> Triple(summary.modeTitle, Icons.Default.AcUnit, secondaryAccent)
        activeMode == "hyper" -> Triple(summary.modeTitle, Icons.Default.Bolt, SemanticWarn)
        activeMode == "custom" -> Triple(summary.modeTitle, Icons.Default.Tune, tertiaryAccent)
        else -> Triple(summary.modeTitle, Icons.Default.BatteryChargingFull, primaryAccent)
    }

    val animatedAccent by animateColorAsState(
        targetValue = heroAccent,
        animationSpec = tween(durationMillis = 200),
        label = "charging_hero_accent"
    )

    val tempC = summary.normalizedTempC
    val tempColor = when {
        tempC >= 45f -> SemanticDanger
        tempC >= 39f -> SemanticWarn
        else -> SemanticSafe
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

    val archPillText = caps?.architectureLabel ?: when {
        battDetails?.hardwarePlatform?.isNotBlank() == true &&
            !battDetails.hardwarePlatform.equals("Generic Linux", ignoreCase = true) -> battDetails.hardwarePlatform
        else -> "PMIC Universal"
    }

    val kernelCtrlText = when {
        caps == null -> battDetails?.activeICName?.ifBlank { "Memindai PMIC..." } ?: "Memindai PMIC..."
        caps.writableControlCount > 0 -> "${caps.writableControlCount}/${caps.totalScannedNodes} Node RW"
        caps.isLynxdDaemonActive -> "Daemon lynxd Aktif"
        else -> "Kernel Read-Only"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 1. Top Status Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = animatedAccent,
                        modifier = Modifier.size(6.dp)
                    ) {}
                    Text(
                        text = if (isPlugged) "Pasokan Daya Terhubung" else "Daya Baterai Internal",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.8f))
                    ) {
                        Text(
                            text = archPillText,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    if (tempC > 0f) {
                        Surface(
                            shape = CircleShape,
                            color = tempColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.7.dp, tempColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1f°C", tempC),
                                color = tempColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2. Hero Identity Anchor (Matching ThermalHeroCard & GpuStatusHeroCard)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (activeMode == "hyper" && !isManualBypass) {
                        SemanticWarn.copy(alpha = 0.16f)
                    } else {
                        animatedAccent.copy(alpha = 0.14f)
                    },
                    border = BorderStroke(0.6.dp, animatedAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = heroIcon,
                            contentDescription = null,
                            tint = animatedAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = heroTitle,
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = powerSourceSub,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 3. Two Primary Electrical Stat Tiles on BgSurfaceLowest
            if (battDetails != null) {
                Spacer(Modifier.height(14.dp))
                val inputWatt = if (battDetails.adapterWatt > 0.05f) battDetails.adapterWatt else battDetails.chargerWatt
                val netBattWatt = (battDetails.voltageMv.toFloat() * battDetails.currentMa.coerceAtLeast(0).toFloat()) / 1_000_000f
                val netWattDisplay = if (netBattWatt > 0.05f) netBattWatt else battDetails.chargerWatt
                val dischargingWatt = (battDetails.voltageMv.toFloat() * abs(battDetails.currentMa).toFloat()) / 1_000_000f
                val efficiency = battDetails.chargingEfficiencyPercent.coerceIn(0, 100)
                val isBypassState = isManualBypass || isOvernightLatched || isLimitLatched

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val wattColor = when {
                        !isPlugged -> colorScheme.onSurface
                        isManualBypass -> bypassAccent
                        isOvernightLatched || isLimitLatched -> SemanticSafe
                        battDetails.currentMa > 100 -> animatedAccent
                        else -> colorScheme.onSurface
                    }
                    val displayedWatt = if (!isPlugged) dischargingWatt else netWattDisplay
                    val subLeft = when {
                        !isPlugged -> "Arus keluar: ${summary.formattedCurrentText}"
                        isBypassState -> "Direct Power (Bypass)"
                        battDetails.isLaptopPort -> "Port USB (${battDetails.portType})"
                        inputWatt > 0.05f && efficiency > 0 -> String.format(Locale.US, "Adaptor %.1f W • %d%%", inputWatt, efficiency)
                        efficiency > 0 -> "Efisiensi Konversi $efficiency%"
                        else -> "Pasokan Adaptor Aktif"
                    }
                    ChargingHeroStatCell(
                        label = if (isPlugged) "Daya Pengisian" else "Daya Konsumsi",
                        value = if (isBypassState) "0.0 W" else if (displayedWatt > 0.05f) String.format(Locale.US, "%.1f W", displayedWatt) else "--",
                        subText = subLeft,
                        valueColor = wattColor,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )

                    ChargingHeroStatCell(
                        label = "Tegangan & Level Sel",
                        value = if (battDetails.voltageMv > 0) String.format(Locale.US, "%.2f V", battDetails.voltageMv / 1000f) else "--",
                        subText = if (etaLabel.isNotEmpty()) "Level $curLevel% • $etaLabel" else "Kapasitas $curLevel%",
                        valueColor = colorScheme.onSurface,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            // 4. Inline Hardware Capability Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Platform & IC", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = battDetails?.hardwarePlatform?.ifBlank { "Generic Linux" } ?: "Generic Linux",
                        color = colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VerticalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .height(28.dp)
                        .padding(horizontal = 10.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Kontrol PMIC", color = colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = kernelCtrlText,
                        color = if (caps?.isReadOnlyKernel == true) colorScheme.onSurfaceVariant else colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 5. Real-time Bezier Sparkline Waveform (Polarity-aligned current)
            ChargingSparklineWaveform(
                samples = battDetails?.currentHistorySamples ?: emptyList(),
                currentMa = summary.signedCurrentMa,
                displayCurrentText = summary.formattedCurrentText,
                accentColor = animatedAccent
            )
        }
    }
}

@Composable
private fun ChargingHeroStatCell(
    label: String,
    value: String,
    subText: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subText,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * FastChargingControlCard — Calm 4-Pill Horizontal Mode Selector matching Thermal, GPU & CPU.
 * Zero 2x2 clutter or cramped mini-badges; shows full active mode explanation & hardware backing.
 */
@Composable
fun FastChargingControlCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val battDetails = uiState.batteryDetails
    val caps = uiState.chargingCapabilities
    var showHyperConfirmDialog by remember { mutableStateOf(false) }

    val summary = remember(state.charging, battDetails) {
        resolveChargingUiSummary(state.charging, battDetails)
    }
    val activeMode = summary.activeModeKey

    val primaryAccent = colorScheme.primary
    val secondaryAccent = colorScheme.secondary
    val tertiaryAccent = colorScheme.tertiary
    val modes = listOf(
        ChargingModeItem(
            id = "cool",
            title = stringResource(R.string.battery_mode_cool),
            sub = "~1.0A",
            icon = Icons.Default.AcUnit,
            accent = secondaryAccent
        ),
        ChargingModeItem(
            id = "standard",
            title = stringResource(R.string.battery_mode_standard),
            sub = "OEM",
            icon = Icons.Default.Balance,
            accent = primaryAccent
        ),
        ChargingModeItem(
            id = "hyper",
            title = stringResource(R.string.battery_mode_hyper),
            sub = "Maks",
            icon = Icons.Default.Bolt,
            accent = SemanticWarn
        ),
        ChargingModeItem(
            id = "custom",
            title = stringResource(R.string.battery_mode_custom),
            sub = if (activeMode == "custom") "${summary.effectiveCustomMa} mA" else "Manual",
            icon = Icons.Default.Tune,
            accent = tertiaryAccent
        )
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { item ->
                    val isSelected = activeMode == item.id
                    ChargingModePill(
                        item = item,
                        isSelected = isSelected,
                        onClick = {
                            when (item.id) {
                                "cool" -> viewModel.setChargingMode("cool", 1000)
                                "standard" -> viewModel.setChargingMode("standard")
                                "hyper" -> {
                                    if (isSelected) {
                                        viewModel.setChargingMode("standard")
                                    } else {
                                        showHyperConfirmDialog = true
                                    }
                                }
                                "custom" -> viewModel.openCustomCurrentDialog()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            Text(
                text = summary.modeDescription,
                color = if (activeMode == "hyper") SemanticWarn else colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )

            if (caps != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = caps.modeSupportSummary,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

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
    val icon: ImageVector,
    val accent: Color
)

@Composable
private fun ChargingModePill(
    item: ChargingModeItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) item.accent.copy(alpha = 0.16f) else BgSurfaceLowest,
        animationSpec = tween(durationMillis = 180),
        label = "charging_pill_bg_${item.id}"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) item.accent.copy(alpha = 0.55f) else colorScheme.outlineVariant.copy(alpha = 0.7f),
        animationSpec = tween(durationMillis = 180),
        label = "charging_pill_border_${item.id}"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cardBg,
        border = BorderStroke(if (isSelected) 1.dp else 0.7.dp, borderColor),
        modifier = modifier
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.title,
                tint = if (isSelected) item.accent else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = item.title,
                color = if (isSelected) item.accent else colorScheme.onSurface,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = item.sub,
                color = if (isSelected) item.accent.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
