package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.DEFAULT_TIMER_PRESETS
import com.noir.lynx.feature.hud.data.formatTimerPresetLabel
import java.util.Locale

internal enum class HudToolPage(val title: Int, val isGaming: Boolean = false) {
    // 🎮 Alat Bermain (Gaming Utilities)
    Automation(R.string.hud_tool_automation, isGaming = true),
    Combo(R.string.hud_magic_title, isGaming = true),
    Focus(R.string.hud_addin_focus, isGaming = true),
    Recorder(R.string.hud_record_title, isGaming = true),

    // ⚙️ Sistem & Overlay (Display + Audio + Overlay)
    Display(R.string.hud_tool_display),
    Overlay(R.string.hud_tool_overlay)
}

internal val HudToolPage.icon: ImageVector
    get() = when (this) {
        HudToolPage.Automation -> Icons.Default.FastForward
        HudToolPage.Combo -> Icons.Default.AutoFixHigh
        HudToolPage.Focus -> Icons.Default.NotificationsOff
        HudToolPage.Recorder -> Icons.Default.Videocam
        HudToolPage.Display -> Icons.Default.Brightness6
        HudToolPage.Overlay -> Icons.AutoMirrored.Filled.ViewSidebar
    }

internal val HudToolPage.accentColor: Color
    get() = when (this) {
        HudToolPage.Automation -> Color(0xFFFB923C)
        HudToolPage.Combo -> Color(0xFFC084FC)
        HudToolPage.Focus -> Color(0xFFF87171)
        HudToolPage.Recorder -> Color(0xFFFF7043)
        HudToolPage.Display -> Color(0xFF38BDF8)
        HudToolPage.Overlay -> Color(0xFF2DD4BF)
    }

internal data class HudToolQuickItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val active: Boolean = false,
    val checked: Boolean? = null,
    val switchEnabled: Boolean = true,
    val onCheckedChange: ((Boolean) -> Unit)? = null,
    val actionLabel: String? = null,
    val actionDanger: Boolean = false,
    val actionEnabled: Boolean = true,
    val onActionClick: (() -> Unit)? = null,
    val onClick: () -> Unit
)

/** Formats a cooldown timer value safely into `MM:SS`, clamping negatives to `00:00`. */
internal fun formatCooldownTimer(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

@Composable
internal fun HudToolNavigation(
    gamingItems: List<HudToolQuickItem>,
    systemItems: List<HudToolQuickItem>,
    timerRemainingSec: Int,
    timerActivePreset: Int,
    timerPresetsSec: List<Int>,
    onSetTimer: (Int) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Inline Cooldown Timer Card (1-tap right on Alat root)
        HudInlineTimerCard(
            timerRemainingSec = timerRemainingSec,
            timerActivePreset = timerActivePreset,
            presetSeconds = timerPresetsSec,
            onSetTimer = onSetTimer
        )

        // 2. Alat Bermain (Interactive 1-tap extensions)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = hudString(R.string.hud_addin_group_tools),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = HudMuted,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            gamingItems.forEach { item -> HudToolQuickRow(item) }
        }

        // 3. Sistem & Overlay (Display/Audio, OSD Overlay, App Dock Manager)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = hudString(R.string.hud_tool_group_system),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = HudMuted,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            systemItems.forEach { item -> HudToolQuickRow(item) }
        }
    }
}

@Composable
private fun HudInlineTimerCard(
    timerRemainingSec: Int,
    timerActivePreset: Int,
    presetSeconds: List<Int>,
    onSetTimer: (Int) -> Unit
) {
    val running = timerRemainingSec > 0
    val presets = (if (presetSeconds.size == 4) presetSeconds else DEFAULT_TIMER_PRESETS)
        .map { sec -> sec to formatTimerPresetLabel(sec) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (running) HudCyan.copy(alpha = 0.12f) else HudElevated,
        border = BorderStroke(if (running) 1.2.dp else 1.dp, if (running) HudCyan.copy(alpha = 0.6f) else HudBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF00F5A0).copy(alpha = if (running) 0.22f else 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = if (running) HudCyan else Color(0xFF00F5A0),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = hudString(R.string.hud_timer_title),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = HudMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (running) formatCooldownTimer(timerRemainingSec) else hudString(R.string.hud_timer_ready),
                            fontSize = if (running) 17.sp else 12.5.sp,
                            fontFamily = if (running) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.Bold,
                            color = if (running) HudCyan else Color.White,
                            maxLines = 1
                        )
                    }
                }
                if (running) {
                    Surface(
                        onClick = { onSetTimer(0) },
                        shape = RoundedCornerShape(9.dp),
                        color = HudCard,
                        border = BorderStroke(0.8.dp, HudBorder),
                        modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 54.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = hudString(R.string.hud_timer_reset),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val perRow = if (maxWidth >= 230.dp) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.chunked(perRow).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { (sec, label) ->
                                val selected = running && timerActivePreset == sec
                                Surface(
                                    onClick = { onSetTimer(sec) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (selected) HudCyan.copy(alpha = 0.20f) else HudCard,
                                    border = BorderStroke(
                                        width = if (selected) 1.2.dp else 0.8.dp,
                                        color = if (selected) HudCyan.copy(alpha = 0.78f) else HudBorder
                                    ),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 10.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) HudCyan else Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            repeat(perRow - rowPresets.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudToolQuickRow(item: HudToolQuickItem) {
    val bgColor by animateColorAsState(
        if (item.active) item.accent.copy(alpha = 0.13f) else HudCard,
        tween(180),
        label = "tool_row_bg_${item.title}"
    )
    val borderColor by animateColorAsState(
        if (item.active) item.accent.copy(alpha = 0.60f) else HudBorder,
        tween(180),
        label = "tool_row_border_${item.title}"
    )

    Surface(
        onClick = item.onClick,
        shape = RoundedCornerShape(13.dp),
        color = bgColor,
        border = BorderStroke(if (item.active) 1.2.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(item.accent.copy(alpha = if (item.active) 0.24f else 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 12.sp,
                    fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.active) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(item.accent)
                        )
                    }
                    Text(
                        text = item.subtitle,
                        fontSize = 9.5.sp,
                        fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (item.active) item.accent else HudMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (item.checked != null && item.onCheckedChange != null) {
                Switch(
                    checked = item.checked,
                    onCheckedChange = item.onCheckedChange,
                    enabled = item.switchEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = item.accent.copy(alpha = 0.65f),
                        uncheckedThumbColor = HudMuted,
                        uncheckedTrackColor = HudElevated
                    )
                )
            } else if (!item.actionLabel.isNullOrBlank() && item.onActionClick != null) {
                val pillColor = if (!item.actionEnabled) HudMuted else if (item.actionDanger) HudRed else item.accent
                Surface(
                    onClick = item.onActionClick,
                    enabled = item.actionEnabled,
                    shape = RoundedCornerShape(9.dp),
                    color = pillColor.copy(alpha = if (!item.actionEnabled) 0.12f else if (item.actionDanger) 0.24f else 0.18f),
                    border = BorderStroke(0.9.dp, pillColor.copy(alpha = if (!item.actionEnabled) 0.35f else 0.72f)),
                    modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 52.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 9.dp)
                    ) {
                        Text(
                            text = item.actionLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!item.actionEnabled) HudMuted else if (item.actionDanger) Color(0xFFFF8A80) else pillColor,
                            maxLines = 1
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = com.noir.lynx.core.locale.localizedUiText("Buka"),
                tint = HudMuted.copy(alpha = 0.75f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
