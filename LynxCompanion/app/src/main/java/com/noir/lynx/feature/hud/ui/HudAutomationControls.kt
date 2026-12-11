package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner
import com.noir.lynx.feature.hud.data.HudPreferences

/** Controls the existing guarded runner without changing its timing or foreground rules. */
@Composable
internal fun HudAutomationControls(
    showOptions: Boolean,
    prefs: HudPreferences,
    busy: Boolean,
    isSkipping: Boolean,
    isPaused: Boolean,
    isTappingLive: Boolean = false,
    autoSkipMode: GenshinSkipRunner.SkipMode = GenshinSkipRunner.SkipMode.PAUSED,
    onSetAutoSkipMode: (GenshinSkipRunner.SkipMode) -> Unit = {},
    onEnabled: (Boolean) -> Unit,
    onSpeed: (Long) -> Unit,
    onChoice: (Boolean) -> Unit,
    onChoiceRank: (Int) -> Unit = {},
    onAutoPickup: (Boolean) -> Unit = {},
    onAutoPickupCollectAll: (Boolean) -> Unit = {},
    onAutoPickupTouchYield: (Boolean) -> Unit = {},
    onAutoPickupPauseWithOverlay: (Boolean) -> Unit = {}
) {
    val autoSkipInfo = hudString(R.string.hud_autoskip_desc)
    HudSection(hudString(R.string.hud_autoskip_short), info = autoSkipInfo) {
        if (!showOptions) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(hudString(R.string.hud_skip_dialog), fontSize = 12.sp, color = Color.White)
                    Text(hudString(when {
                        !prefs.autoSkipEnabled -> R.string.hud_skip_off
                        isPaused -> R.string.hud_autoskip_pill_paused
                        isTappingLive -> R.string.hud_autoskip_pill_active
                        else -> R.string.hud_skip_ready
                    }), fontSize = 12.sp, color = if (isPaused) HudOrange else if (prefs.autoSkipEnabled) HudCyan else HudMuted)
                }
                Switch(prefs.autoSkipEnabled, onEnabled, enabled = !busy,
                    colors = SwitchDefaults.colors(checkedTrackColor = HudBlueBadge, checkedThumbColor = Color.White))
            }
            if (prefs.autoSkipEnabled) {
                val modes = listOf(
                    GenshinSkipRunner.SkipMode.PAUSED,
                    GenshinSkipRunner.SkipMode.AUTO,
                    GenshinSkipRunner.SkipMode.MANUAL
                )
                val modeLabels = listOf(
                    hudString(R.string.hud_autoskip_pill_paused),
                    "Auto",
                    "Manual"
                )
                HudAdaptiveGrid(modeLabels, maximum = 3) { i ->
                    HudChoice(
                        label = modeLabels[i],
                        selected = autoSkipMode == modes[i],
                        onClick = { onSetAutoSkipMode(modes[i]) },
                        modifier = Modifier.weight(1f),
                        enabled = !busy
                    )
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(hudString(R.string.hud_autoskip_pickup_title), fontSize = 12.sp, color = Color.White)
                        Text(hudString(R.string.hud_autoskip_pickup_safe_hint), fontSize = 10.sp, color = HudMuted)
                    }
                    Switch(prefs.autoPickupEnabled, onAutoPickup, enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                }
                if (prefs.autoPickupEnabled) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(hudString(R.string.hud_autoskip_pickup_collect_all), fontSize = 11.sp, color = Color(0xFFE2E8F0), modifier = Modifier.weight(1f))
                        Switch(prefs.autoPickupCollectAll, onAutoPickupCollectAll, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hudString(R.string.hud_autoskip_pickup_touch_yield), fontSize = 11.sp, color = Color(0xFFE2E8F0))
                            Text(hudString(R.string.hud_autoskip_pickup_touch_yield_hint), fontSize = 10.sp, color = HudMuted)
                        }
                        Switch(prefs.autoPickupTouchYield, onAutoPickupTouchYield, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hudString(R.string.hud_autoskip_pickup_pause_sync), fontSize = 11.sp, color = Color(0xFFE2E8F0))
                            Text(hudString(R.string.hud_autoskip_pickup_pause_sync_hint), fontSize = 10.sp, color = HudMuted)
                        }
                        Switch(prefs.autoPickupPauseWithOverlay, onAutoPickupPauseWithOverlay, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                }
            }
        }
        if (showOptions) {
            val speeds = listOf(70L, 200L, 380L)
            val labels = listOf(hudString(R.string.hud_autoskip_speed_fast), hudString(R.string.hud_autoskip_speed_normal), hudString(R.string.hud_autoskip_speed_slow))
            HudAdaptiveGrid(labels, maximum = 3) { i -> HudChoice(labels[i], prefs.autoSkipSpeedMs == speeds[i], { onSpeed(speeds[i]) }, Modifier.weight(1f), enabled = !busy) }
            Text(hudString(R.string.hud_autoskip_choice_rank_label), fontSize = 11.sp, color = Color(0xFFE2E8F0))
            val ranks = listOf(1, 2, 3, 4, 5, 0)
            val rankLabels = listOf("#1", "#2", "#3", "#4", "#5", hudString(R.string.hud_autoskip_choice_last))
            HudAdaptiveGrid(rankLabels, maximum = 3) { i ->
                val rk = ranks[i]
                HudChoice(
                    label = rankLabels[i],
                    selected = prefs.autoSkipChoiceRank == rk,
                    onClick = {
                        onChoiceRank(rk)
                        onChoice(rk == 0)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy
                )
            }
            Text(hudString(R.string.hud_autoskip_desc), fontSize = 12.sp, color = HudMuted)
            Text(hudString(R.string.hud_autoskip_supported_games), fontSize = 12.sp, color = HudCyan)
        }
    }
}
