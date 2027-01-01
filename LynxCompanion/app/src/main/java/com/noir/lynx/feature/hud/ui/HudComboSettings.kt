package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.MacroLimits

@Composable
internal fun HudComboSettings(
    combo: MacroCombo,
    editable: Boolean,
    canRemove: Boolean,
    onUpdate: (MacroCombo) -> Unit,
    onRemove: () -> Unit
) {
    var name by rememberSaveable(combo.id, combo.name) { mutableStateOf(combo.name) }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(MacroLimits.MAX_NAME_LEN) },
        label = { Text(hudString(R.string.hud_combo_name)) },
        enabled = editable,
        modifier = Modifier.fillMaxWidth()
    )
    HudAction(
        hudString(R.string.hud_combo_save_name),
        enabled = editable && name.isNotBlank() && name.trim() != combo.name,
        onClick = { onUpdate(combo.copy(name = name.trim())) },
        modifier = Modifier.fillMaxWidth()
    )
    AddinToggle(hudString(R.string.hud_combo_floating, combo.displayBadge), combo.enabled, enabled = editable) {
        onUpdate(combo.copy(enabled = it))
    }
    Text(hudString(R.string.hud_combo_execution), fontSize = 12.sp, color = HudMuted)
    val modes = listOf(ExecutionMode.ONE_SHOT, ExecutionMode.HOLD_LOOP, ExecutionMode.TOGGLE_LOOP)
    val labels = listOf("Sekali", "Tahan", "Ulang")
    HudAdaptiveGrid(labels, maximum = 3) { index ->
        HudChoice(
            labels[index],
            combo.executionMode == modes[index],
            { onUpdate(combo.copy(executionMode = modes[index])) },
            Modifier.weight(1f),
            enabled = editable
        )
    }
    if (combo.executionMode != ExecutionMode.ONE_SHOT || combo.repeatCount > 1) {
        Text(hudString(R.string.hud_combo_delay, combo.loopDelayMs), fontSize = 12.sp, color = HudCyan)
        Slider(
            value = combo.loopDelayMs.toFloat().coerceIn(50f, 5000f),
            onValueChange = { onUpdate(combo.copy(loopDelayMs = it.toLong())) },
            valueRange = 50f..5000f,
            enabled = editable,
            modifier = Modifier.heightIn(min = 48.dp)
        )
    }
    if (canRemove) {
        HudAction(
            hudString(R.string.hud_combo_delete, combo.displayBadge),
            enabled = editable,
            onClick = onRemove,
            modifier = Modifier.fillMaxWidth(),
            isDanger = true
        )
    }
}
