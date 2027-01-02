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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text

internal enum class HudToolPage(val title: Int, val isGaming: Boolean = false) {
    // 🎮 Alat Bermain (Gaming Utilities)
    Focus(R.string.hud_addin_focus, isGaming = true),
    Combo(R.string.hud_magic_title, isGaming = true),
    Recorder(R.string.hud_record_title, isGaming = true),
    Automation(R.string.hud_tool_automation, isGaming = true),
    Timer(R.string.hud_timer_title, isGaming = true),

    // ⚙️ Alat Sistem & Kustomisasi (System Tools)
    Display(R.string.hud_tool_display),
    Console(R.string.hud_console_title),
    Overlay(R.string.hud_tool_overlay),
    Session(R.string.hud_session_title)
}

internal val HudToolPage.icon: ImageVector
    get() = when (this) {
        HudToolPage.Focus -> Icons.Default.NotificationsOff
        HudToolPage.Combo -> Icons.Default.AutoFixHigh
        HudToolPage.Recorder -> Icons.Default.Videocam
        HudToolPage.Automation -> Icons.Default.FastForward
        HudToolPage.Timer -> Icons.Default.Timer
        HudToolPage.Display -> Icons.Default.Brightness6
        HudToolPage.Console -> Icons.Default.Tune
        HudToolPage.Overlay -> Icons.AutoMirrored.Filled.ViewSidebar
        HudToolPage.Session -> Icons.Default.Schedule
    }

internal val HudToolPage.accentColor: Color
    get() = when (this) {
        HudToolPage.Focus -> Color(0xFFF87171)
        HudToolPage.Combo -> Color(0xFFC084FC)
        HudToolPage.Recorder -> Color(0xFFFF7043)
        HudToolPage.Automation -> Color(0xFFFB923C)
        HudToolPage.Timer -> Color(0xFF00F5A0)
        HudToolPage.Display -> Color(0xFF38BDF8)
        HudToolPage.Console -> Color(0xFF93C5FD)
        HudToolPage.Overlay -> Color(0xFF2DD4BF)
        HudToolPage.Session -> Color(0xFFFBBF24)
    }

internal data class HudToolTileBadge(
    val text: String,
    val active: Boolean = false
)

@Composable
internal fun HudToolNavigation(
    onSelect: (HudToolPage) -> Unit,
    onApps: () -> Unit,
    badges: Map<HudToolPage, HudToolTileBadge> = emptyMap(),
    appCount: Int = 0
) {
    val gamingTools = listOf(
        HudToolPage.Focus,
        HudToolPage.Combo,
        HudToolPage.Recorder,
        HudToolPage.Automation,
        HudToolPage.Timer
    )
    val systemTools = listOf(
        HudToolPage.Display,
        HudToolPage.Console,
        HudToolPage.Overlay,
        HudToolPage.Session
    )

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Group 1: Alat Bermain (Gaming Utilities)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = hudString(R.string.hud_addin_group_tools),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = HudMuted,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            HudToolCardGrid(
                items = gamingTools.map { tool ->
                    val b = badges[tool]
                    HudToolCardData(
                        title = hudString(tool.title),
                        icon = tool.icon,
                        accent = tool.accentColor,
                        status = b?.text ?: "Siap",
                        active = b?.active == true,
                        onClick = { onSelect(tool) }
                    )
                }
            )
        }

        // Group 2: Sistem & Overlay (System Tools + App Manager)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = hudString(R.string.hud_tool_group_system),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = HudMuted,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            HudToolCardGrid(
                items = systemTools.map { tool ->
                    val b = badges[tool]
                    HudToolCardData(
                        title = hudString(tool.title),
                        icon = tool.icon,
                        accent = tool.accentColor,
                        status = b?.text ?: "Atur",
                        active = b?.active == true,
                        onClick = { onSelect(tool) }
                    )
                } + HudToolCardData(
                    title = hudString(R.string.hud_apps_manage),
                    icon = Icons.Default.Apps,
                    accent = HudCyan,
                    status = if (appCount > 0) "$appCount app" else "Pilih",
                    active = false,
                    onClick = onApps
                )
            )
        }
    }
}

private data class HudToolCardData(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val status: String,
    val active: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun HudToolCardGrid(items: List<HudToolCardData>) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = HudLayoutPolicy.columns(maxWidth.value, 90f * fontScale, gap = 6f, maximum = 2)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { item ->
                        HudToolQuickCard(
                            item = item,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HudToolQuickCard(
    item: HudToolCardData,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        if (item.active) item.accent.copy(alpha = 0.14f) else HudCard,
        tween(180),
        label = "tool_bg_${item.title}"
    )
    val borderColor by animateColorAsState(
        if (item.active) item.accent.copy(alpha = 0.62f) else HudBorder,
        tween(180),
        label = "tool_border_${item.title}"
    )

    Surface(
        onClick = item.onClick,
        modifier = modifier.heightIn(min = 58.dp),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (item.active) 1.2.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(item.accent.copy(alpha = if (item.active) 0.24f else 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.accent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 11.5.sp,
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
                        text = item.status,
                        fontSize = 9.5.sp,
                        fontFamily = if (item.status.any { it.isDigit() }) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = if (item.active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (item.active) item.accent else HudMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
