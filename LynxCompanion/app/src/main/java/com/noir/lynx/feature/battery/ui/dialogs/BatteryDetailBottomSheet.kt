package com.noir.lynx.feature.battery.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.BgElevated
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.SemanticDanger
import com.noir.lynx.designsystem.theme.SemanticSafe
import com.noir.lynx.designsystem.theme.SemanticWarn
import com.noir.lynx.designsystem.theme.TextPrimary
import com.noir.lynx.designsystem.theme.TextSecondary
import java.util.Locale

/**
 * BatteryDetailBottomSheet — Modal bottom sheet inspecting raw charger registers & thermal zone matrix.
 * Uses [LynxModalBottomSheet] for unified MD3 surface, sticky header with >= 48dp close button,
 * scrollable content, and navigation bar insets.
 */
@Composable
fun BatteryDetailBottomSheet(
    battDetails: BatteryDetails,
    onDismiss: () -> Unit
) {
    LynxModalBottomSheet(
        title = stringResource(R.string.battery_raw_telemetry_title),
        subtitle = "Inspeksi register charger, keaslian platform & zona termal",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 0: Hardware Ground Truth & Anti-Spoof
            Text(
                text = stringResource(R.string.audit_soc_ground_truth),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextSecondary
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, if (battDetails.isPropsSpoofed) SemanticWarn.copy(alpha = 0.35f) else BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.audit_physical_platform),
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = battDetails.hardwarePlatform.ifBlank { "Generic Linux" },
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (battDetails.isPropsSpoofed) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.audit_spoofer_status),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.5.sp,
                                color = SemanticWarn,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.audit_spoofer_active),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SemanticWarn,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (battDetails.spoofDetails.isNotBlank()) {
                            Text(
                                text = battDetails.spoofDetails,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.audit_brand_integrity),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.audit_brand_original),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SemanticSafe,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            // Section 1: Raw ADC Registers
            Text(
                text = "REGISTER CHARGER & ADC FISIK",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextSecondary
            )
            if (battDetails.rawAdcDetails.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        battDetails.rawAdcDetails.forEach { (k, v) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = k,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = v,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Tidak ada register ADC terdeteksi.",
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }

            // Section 2: Thermal Zone Matrix
            val validThermalZones = battDetails.thermalZoneMatrix.filter { it.second in 1.0f..125.0f }
            Text(
                text = "MATRIKS SENSOR ZONA TERMAL (${validThermalZones.size})",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextSecondary
            )
            if (validThermalZones.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        validThermalZones.forEach { (name, temp) ->
                            val tColor = when {
                                temp >= 60f -> SemanticDanger
                                temp >= 45f -> SemanticWarn
                                else -> SemanticSafe
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f°C", temp),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tColor
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Tidak ada data sensor zona termal aktif.",
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
    }
}
