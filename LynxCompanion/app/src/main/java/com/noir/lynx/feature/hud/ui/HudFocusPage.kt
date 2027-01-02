package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.*

@Composable
internal fun HudFocusPage(
    shieldStatus: HudShieldStatus,
    busy: Boolean,
    onToggleHeadsUpShield: (Boolean) -> Unit,
    onSelectFocusLevel: (Int) -> Unit
) {
    val shieldActive = shieldStatus.headsUpBlocked || shieldStatus.zenMode > 0

    // Unified single-screen Focus & Edge Glow view — zero hidden subtabs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudSection(
            title = hudString(R.string.hud_lab_shield_title),
            badge = hudString(if (shieldActive) R.string.hud_active else R.string.hud_cap_ready),
            accentColor = if (shieldActive) HudCyan else HudBlue,
            info = hudString(R.string.hud_lab_shield_desc)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = hudString(R.string.hud_shield_headsup),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = shieldStatus.headsUpBlocked,
                    onCheckedChange = { onToggleHeadsUpShield(it) },
                    enabled = shieldStatus.capability == HudCapability.READY && !busy,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = HudBlueBadge,
                        uncheckedThumbColor = HudMuted,
                        uncheckedTrackColor = HudElevated
                    )
                )
            }

            val focusLevels = listOf(
                0 to hudString(R.string.hud_shield_mode_off),
                1 to hudString(R.string.hud_shield_mode_priority),
                2 to hudString(R.string.hud_shield_mode_silent),
                3 to hudString(R.string.hud_shield_mode_alarms)
            )
            HudAdaptiveGrid(focusLevels.map { it.second }, maximum = 2) { index ->
                val (level, label) = focusLevels[index]
                HudChoice(
                    label = label,
                    selected = shieldStatus.zenMode == level,
                    onClick = { onSelectFocusLevel(level) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy && shieldStatus.capability == HudCapability.READY
                )
            }
        }

        HudSection(
            title = hudString(R.string.hud_detail_glow),
            accentColor = HudPurple
        ) {
            HudGlowControls()
        }
    }
}
