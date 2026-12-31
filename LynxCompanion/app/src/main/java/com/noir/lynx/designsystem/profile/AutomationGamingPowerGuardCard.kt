package com.noir.lynx.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors

/**
 * Compact 1-row shortcut replacing the full 2-layer power guard card inside Otomasi Aplikasi.
 * Global charging protection is edited centrally under Tuning -> Baterai & Pengisian.
 */
@Composable
fun AutomationGamingPowerGuardCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onOpenCharging: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val chg = uiState.state.charging
    val caps = uiState.chargingCapabilities

    LaunchedEffect(caps == null) {
        if (caps == null) {
            viewModel.refreshChargingCapabilities(forceRefresh = false)
        }
    }

    val hasHwBypass = caps?.hasDedicatedHwBypass == true
    val capsScanned = caps != null
    val autoBypassOn = chg.gameAutoBypassEnabled && (!capsScanned || hasHwBypass)
    val autoLimitOn = chg.gameAutoLimitEnabled
    val customMa = chg.gameLimitCurrentMa.coerceIn(0, 3000)

    val (statusLabel, statusColor) = when {
        autoBypassOn -> "Bypass 5V" to cs.tertiary
        autoLimitOn && customMa == 0 -> "Adaptif 1.5–1.7A" to sem.safe
        autoLimitOn -> "Flat $customMa mA" to cs.tertiary
        else -> "Mati" to cs.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .clickable(role = Role.Button, onClick = onOpenCharging)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = cs.primary.copy(alpha = 0.13f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Proteksi Daya Gaming",
                    color = cs.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Diatur terpusat di Baterai & Pengisian",
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = statusLabel,
                color = statusColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
