package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.HudReading
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Returns true when [activeHz] is a valid reading matching [targetHz] within display rounding tolerance. */
internal fun isDisplayRateSelected(activeHz: HudReading, targetHz: Float): Boolean {
    return activeHz.status == "valid" && activeHz.value?.let { abs(it - targetHz) < 0.5 } == true
}

@Composable
internal fun HudToolDisplay(
    rates: List<Float>,
    activeHz: HudReading,
    action: HudActionState,
    onHz: (Float) -> Unit,
    brightnessLocked: Boolean,
    onToggleBrightnessLock: (Boolean) -> Unit,
    onToggleAwake: (Boolean) -> Unit = { HudGamingAddins.current?.setAwake(it) }
) {
    val runtime = HudGamingAddins.current
    val consoleState by (runtime?.console?.state?.collectAsState() ?: remember { mutableStateOf(null) })
    val root by (runtime?.rootAvailable?.collectAsState() ?: remember { mutableStateOf(false) })
    val volumeLabel = hudString(R.string.hud_console_volume)

    LaunchedEffect(runtime) {
        if (runtime == null) return@LaunchedEffect
        runtime.console.refreshSettings()
        while (true) {
            runtime.console.refreshVolume()
            delay(1000)
        }
    }

    // Unified single-screen Display & Audio view: Refresh Rate + Brightness Lock + Keep Awake + Media Volume
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudExpandableSection(
            title = hudString(R.string.hud_refresh),
            detail = if (activeHz.status == "valid") {
                hudString(R.string.hud_value, activeHz.text(), activeHz.unit)
            } else "—",
            initiallyOpen = true,
            info = hudString(R.string.hud_tool_refresh_help)
        ) {
            action.requestedHz?.let {
                Text(
                    text = hudString(
                        R.string.hud_requested_hz,
                        HudReading(it.toDouble(), "Hz", status = "valid").text()
                    ),
                    fontSize = 11.5.sp,
                    color = HudCyan
                )
            }
            if (rates.isEmpty()) {
                Text(
                    text = hudString(R.string.hud_unsupported),
                    color = HudMuted,
                    fontSize = 12.sp
                )
            } else {
                val labels = rates.map { hz ->
                    hudString(R.string.hud_value, HudReading(hz.toDouble(), "Hz", status = "valid").text(), "Hz")
                }
                HudAdaptiveGrid(labels, maximum = 2) { i ->
                    HudChoice(
                        label = labels[i],
                        selected = isDisplayRateSelected(activeHz, rates[i]),
                        onClick = { onHz(rates[i]) },
                        modifier = Modifier.weight(1f),
                        enabled = !action.busy
                    )
                }
            }
        }

        HudExpandableSection(
            title = "Kecerahan & Layar Aktif",
            detail = buildList {
                if (brightnessLocked) add("Kunci")
                if (consoleState?.awakeRequested == true) add("Awake")
            }.joinToString(" · ").ifEmpty { hudString(R.string.hud_skip_off) },
            initiallyOpen = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = hudString(R.string.hud_brightness_lock_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                    Text(
                        text = hudString(R.string.hud_brightness_lock_desc),
                        fontSize = 10.5.sp,
                        color = HudMuted
                    )
                }
                Switch(
                    checked = brightnessLocked,
                    onCheckedChange = { onToggleBrightnessLock(it) },
                    enabled = !action.busy,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = HudBlueBadge,
                        uncheckedThumbColor = HudMuted,
                        uncheckedTrackColor = HudElevated
                    )
                )
            }

            if (runtime != null && consoleState != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = hudString(R.string.hud_console_awake),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                        Text(
                            text = hudString(R.string.hud_console_restore_note),
                            fontSize = 10.5.sp,
                            color = HudMuted
                        )
                    }
                    Switch(
                        checked = consoleState!!.awakeRequested,
                        onCheckedChange = onToggleAwake,
                        enabled = root && !action.busy,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = HudCyan.copy(alpha = 0.7f),
                            uncheckedThumbColor = HudMuted,
                            uncheckedTrackColor = HudElevated
                        )
                    )
                }
            }
        }

        val cState = consoleState
        if (runtime != null && cState != null && cState.maxVolume > 0) {
            HudExpandableSection(
                title = volumeLabel,
                detail = "${cState.volume}/${cState.maxVolume}",
                initiallyOpen = true
            ) {
                Text(
                    text = hudString(R.string.hud_console_volume_value, cState.volume, cState.maxVolume),
                    fontSize = 11.5.sp,
                    color = HudBlue
                )
                Slider(
                    value = cState.volume.toFloat(),
                    onValueChange = { runtime.console.setVolume(it.toInt()) },
                    valueRange = 0f..cState.maxVolume.toFloat(),
                    enabled = !cState.fixedVolume,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = volumeLabel }
                )
            }
        }
    }
}
