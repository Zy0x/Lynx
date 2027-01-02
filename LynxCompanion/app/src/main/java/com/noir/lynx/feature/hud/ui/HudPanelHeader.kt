package com.noir.lynx.feature.hud.ui

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudApp
import com.noir.lynx.feature.hud.data.HudReading
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Formats the compact live session subline rendered in the HUD panel header.
 * Example: `84% (-3%) · 37°C · Bypass · 18m`
 * Unavailable parts are omitted cleanly.
 */
internal fun formatHudSessionSubline(
    batteryPct: String?,
    batteryStartPct: Int?,
    tempC: String?,
    bypassBadge: String?,
    elapsedMs: Long
): String {
    val parts = ArrayList<String>(4)
    val cleanBat = batteryPct?.trim()?.removeSuffix("%")?.trim()?.takeIf { it.isNotEmpty() && it != "—" }
    if (cleanBat != null) {
        val parsedBat = cleanBat.toDoubleOrNull()
        val isInvalidSpecial = cleanBat.equals("nan", ignoreCase = true) ||
            cleanBat.equals("infinity", ignoreCase = true) ||
            cleanBat.equals("+infinity", ignoreCase = true) ||
            cleanBat.equals("-infinity", ignoreCase = true)
        if (!isInvalidSpecial && (parsedBat == null || parsedBat.isFinite())) {
            val currentInt = parsedBat?.roundToInt()
            val deltaText = if (batteryStartPct != null && currentInt != null) {
                val delta = currentInt - batteryStartPct
                when {
                    delta > 0 -> " (+$delta%)"
                    delta < 0 -> " ($delta%)"
                    else -> ""
                }
            } else ""
            val displayPct = currentInt?.toString() ?: cleanBat
            parts.add("$displayPct%$deltaText")
        }
    }
    val cleanTemp = tempC?.trim()?.removeSuffix("°C")?.removeSuffix("C")?.trim()?.takeIf { it.isNotEmpty() && it != "—" }
    if (cleanTemp != null) {
        val parsedTemp = cleanTemp.toDoubleOrNull()
        if (parsedTemp == null || parsedTemp.isFinite()) {
            parts.add("${cleanTemp}°C")
        }
    }
    val cleanBypass = bypassBadge?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanBypass != null) {
        parts.add(cleanBypass)
    }
    if (elapsedMs >= 0L) {
        val mins = elapsedMs / 60_000L
        val elapsedStr = when {
            mins < 1L -> "<1m"
            mins < 60L -> "${mins}m"
            else -> "${mins / 60L}h${mins % 60L}m"
        }
        parts.add(elapsedStr)
    }
    return if (parts.isEmpty()) "—" else parts.joinToString(" · ")
}

@Composable
internal fun HudPanelHeader(
    appLabel: String,
    battery: HudReading,
    batteryTemp: HudReading? = null,
    charging: Boolean? = null,
    bypassActive: Boolean = false,
    canNavigateBack: Boolean = false,
    ramUsed: HudReading? = null,
    ramTotal: HudReading? = null,
    batteryStartPct: Int? = null,
    sessionElapsedMs: Long = -1L,
    onBack: () -> Unit = {},
    onClose: () -> Unit
) {
    val bypassBadgeText = hudString(R.string.hud_bypass_badge)
    val context = LocalContext.current

    val usedVal = ramUsed?.takeIf { it.status == "valid" }?.value
    val totalVal = ramTotal?.takeIf { it.status == "valid" }?.value

    val usedStr = remember(usedVal, ramUsed?.status) {
        if (usedVal != null && usedVal > 0.0) {
            String.format(Locale.getDefault(), "%.1f", usedVal)
        } else {
            val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            actManager?.getMemoryInfo(memInfo)
            val usedGb = (memInfo.totalMem - memInfo.availMem) / (1024.0 * 1024.0 * 1024.0)
            if (usedGb > 0.0) String.format(Locale.getDefault(), "%.1f", usedGb) else "—"
        }
    }

    val totalStr = remember(totalVal, ramTotal?.status) {
        if (totalVal != null && totalVal > 0.0) {
            String.format(Locale.getDefault(), "%.1f", totalVal)
        } else {
            val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            actManager?.getMemoryInfo(memInfo)
            val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            if (totalGb > 0.0) String.format(Locale.getDefault(), "%.1f", totalGb) else "—"
        }
    }

    val ramDisplay = remember(usedStr, totalStr) {
        when {
            usedStr != "—" && totalStr != "—" -> "$usedStr/$totalStr G"
            usedStr != "—" -> "$usedStr G"
            else -> null
        }
    }

    val subline = formatHudSessionSubline(
        batteryPct = if (battery.status == "valid") battery.text() else null,
        batteryStartPct = batteryStartPct,
        tempC = if (batteryTemp?.status == "valid") batteryTemp.text() else null,
        bypassBadge = if (bypassActive) bypassBadgeText else null,
        elapsedMs = sessionElapsedMs
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canNavigateBack) {
            IconButton(onBack, Modifier.size(48.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    hudString(R.string.hud_back),
                    tint = HudCyan,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HudCyan.copy(alpha = .12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.SportsEsports,
                        contentDescription = null,
                        tint = HudCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = appLabel.ifBlank { hudString(R.string.hud_unknown_app) },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subline,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                color = when {
                    bypassActive -> Color(0xFF00E676)
                    charging == true -> HudCyan
                    else -> HudMuted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (ramDisplay != null) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = HudElevated,
                border = BorderStroke(0.8.dp, HudBorder),
                modifier = Modifier.padding(end = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "RAM",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = HudBlue
                    )
                    Text(
                        text = ramDisplay,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
        IconButton(onClose, Modifier.size(48.dp)) {
            Icon(
                Icons.Default.Close,
                hudString(R.string.hud_close),
                tint = HudMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private data class HudQuickToolItem(
    val icon: ImageVector,
    val title: String,
    val statusText: String?,
    val accentColor: Color,
    val isHighlighted: Boolean,
    val isDanger: Boolean,
    val isEnabled: Boolean,
    val onClick: () -> Unit
)

/** Labeled 3-column × 2-row Bento Grid quick actions — instant recognition, 1-tap execution. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HudQuickTileRow(
    pinned: Boolean,
    focusActive: Boolean = false,
    busy: Boolean,
    isRecording: Boolean = false,
    isSavingRecord: Boolean = false,
    recordDuration: String? = null,
    onCapture: () -> Unit,
    onToggleRecord: () -> Unit,
    onBoostRam: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFocus: () -> Unit,
    autoSkipEnabled: Boolean = false,
    onToggleAutoSkip: () -> Unit = {},
    landscape: Boolean = false,
    hiddenTileKeys: Set<String> = emptySet()
) {
    val haptic = LocalHapticFeedback.current

    var isCleaningRamAnim by remember { mutableStateOf(false) }
    var lastCleanTimestamp by remember { mutableLongStateOf(0L) }
    var ramCooldownSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(isCleaningRamAnim) {
        if (isCleaningRamAnim) {
            delay(1500)
            isCleaningRamAnim = false
        }
    }

    LaunchedEffect(lastCleanTimestamp) {
        if (lastCleanTimestamp <= 0L) return@LaunchedEffect
        while (true) {
            val elapsedSec = ((SystemClock.elapsedRealtime() - lastCleanTimestamp) / 1000L).toInt()
            val rem = (15 - elapsedSec).coerceAtLeast(0)
            ramCooldownSec = rem
            if (rem == 0) break
            delay(1000)
        }
    }

    val allTools = listOf(
        "shot" to HudQuickToolItem(
            icon = Icons.Default.CameraAlt,
            title = "Tangkap",
            statusText = null,
            accentColor = Color(0xFF00E5FF),
            isHighlighted = false,
            isDanger = false,
            isEnabled = !busy,
            onClick = onCapture
        ),
        "record" to HudQuickToolItem(
            icon = if (isRecording && !isSavingRecord) Icons.Default.StopCircle else Icons.Default.Videocam,
            title = when {
                isSavingRecord -> "Simpan"
                isRecording -> "Stop"
                else -> "Rekam"
            },
            statusText = when {
                isSavingRecord -> "..."
                isRecording -> (recordDuration ?: "REC")
                else -> null
            },
            accentColor = if (isRecording && !isSavingRecord) Color(0xFFFF5252) else Color(0xFFFF7043),
            isHighlighted = isRecording,
            isDanger = isRecording && !isSavingRecord,
            isEnabled = if (isSavingRecord) false else (!busy || isRecording),
            onClick = onToggleRecord
        ),
        "ram" to HudQuickToolItem(
            icon = Icons.Default.CleaningServices,
            title = "RAM",
            statusText = when {
                isCleaningRamAnim -> "Bersih..."
                ramCooldownSec > 0 -> "Optimal"
                else -> null
            },
            accentColor = Color(0xFF00E676),
            isHighlighted = isCleaningRamAnim,
            isDanger = false,
            isEnabled = !busy && !isCleaningRamAnim,
            onClick = {
                val now = SystemClock.elapsedRealtime()
                val elapsedSec = ((now - lastCleanTimestamp) / 1000L).toInt()
                if (lastCleanTimestamp > 0L && elapsedSec < 15) {
                    ramCooldownSec = 15 - elapsedSec
                } else {
                    lastCleanTimestamp = now
                    ramCooldownSec = 15
                    isCleaningRamAnim = true
                    onBoostRam()
                }
            }
        ),
        "pin" to HudQuickToolItem(
            icon = Icons.Default.PushPin,
            title = "Pin OSD",
            statusText = if (pinned) "Aktif" else null,
            accentColor = if (pinned) Color(0xFF38BDF8) else Color(0xFF90CAF9),
            isHighlighted = pinned,
            isDanger = false,
            isEnabled = !busy,
            onClick = onTogglePin
        ),
        "autoskip" to HudQuickToolItem(
            icon = Icons.Default.FastForward,
            title = "Skip",
            statusText = if (autoSkipEnabled) "Aktif" else null,
            accentColor = if (autoSkipEnabled) Color(0xFFFB923C) else Color(0xFFFFB74D),
            isHighlighted = autoSkipEnabled,
            isDanger = false,
            isEnabled = !busy,
            onClick = onToggleAutoSkip
        ),
        "focus" to HudQuickToolItem(
            icon = Icons.Default.NotificationsOff,
            title = "Fokus",
            statusText = if (focusActive) "Aktif" else null,
            accentColor = if (focusActive) Color(0xFFFF4D4D) else Color(0xFFE57373),
            isHighlighted = focusActive,
            isDanger = false,
            isEnabled = !busy,
            onClick = onToggleFocus
        )
    )
    val visiblePairs = allTools.filterNot { it.first in hiddenTileKeys }.ifEmpty { listOf(allTools.first()) }
    val columns = when (visiblePairs.size) {
        1 -> 1
        2, 4 -> 2
        else -> 3
    }
    val rows = visiblePairs.chunked(columns)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { rowPairs ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                rowPairs.forEach { (_, tool) ->
                    HudBentoQuickTile(
                        tool = tool,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tool.onClick()
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                repeat(columns - rowPairs.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HudBentoQuickTile(
    tool: HudQuickToolItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActive = tool.isHighlighted || tool.isDanger || isPressed

    val targetBg = when {
        tool.isDanger -> HudRed.copy(alpha = 0.24f)
        isActive -> tool.accentColor.copy(alpha = 0.19f)
        else -> HudCard
    }
    val targetStroke = when {
        tool.isDanger -> HudRed.copy(alpha = 0.85f)
        isActive -> tool.accentColor.copy(alpha = 0.72f)
        else -> HudBorder
    }
    val targetIcon = when {
        tool.isDanger -> HudRed
        isActive -> tool.accentColor
        else -> Color(0xFFD5DAE3)
    }
    val bgColor by animateColorAsState(targetBg, tween(160), label = "TileBg_${tool.title}")
    val strokeColor by animateColorAsState(targetStroke, tween(160), label = "TileStroke_${tool.title}")
    val iconColor by animateColorAsState(targetIcon, tween(160), label = "TileIcon_${tool.title}")

    Surface(
        onClick = onClick,
        enabled = tool.isEnabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isActive) 1.2.dp else 1.dp, strokeColor),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 7.dp)
        ) {
            if (tool.isHighlighted || tool.isDanger) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (tool.isDanger) HudRed else tool.accentColor)
                )
            }
            Column(
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.title,
                    tint = if (tool.isEnabled) iconColor else HudMuted.copy(alpha = 0.45f),
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = tool.title,
                    fontSize = 10.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (tool.isEnabled) (if (isActive) Color.White else Color(0xFFE2E6ED)) else HudMuted.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tool.statusText.isNullOrBlank()) {
                    Text(
                        text = tool.statusText,
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (tool.isDanger) HudRed else tool.accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Compact Freeform App Dock with engine indicator, quick close action, and hold tooltip. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HudAppDock(
    apps: List<HudApp>,
    managing: Boolean = false,
    onManage: () -> Unit,
    onApp: (HudApp) -> Unit,
    floatingEngine: String = "standalone",
    floatingEnabled: Boolean = true,
    onCloseFloatingWindows: (() -> Unit)? = null,
    showHeader: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val manageLabel = hudString(R.string.hud_apps_manage)
    var activeTooltip by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeTooltip) {
        if (activeTooltip != null) {
            delay(1800)
            activeTooltip = null
        }
    }

    val engineChipText = when {
        !floatingEnabled -> "Mati"
        floatingEngine == "standalone" -> "Virtual"
        else -> "ROM"
    }
    val engineChipColor = if (!floatingEnabled) HudMuted else if (floatingEngine == "standalone") HudCyan else HudBlue

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Jendela Apung",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = HudMuted
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = engineChipColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, engineChipColor.copy(alpha = 0.42f))
                    ) {
                        Text(
                            text = engineChipText,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = engineChipColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                if (onCloseFloatingWindows != null && floatingEnabled) {
                    Surface(
                        onClick = onCloseFloatingWindows,
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = HudCard,
                                border = BorderStroke(0.8.dp, HudBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloseFullscreen,
                                        contentDescription = "Tutup jendela apung",
                                        tint = HudMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Tutup",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFFD5DAE3)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = activeTooltip != null,
            enter = fadeIn(animationSpec = tween(150)) + expandVertically(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(180)) + shrinkVertically(animationSpec = tween(180))
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = HudElevated,
                border = BorderStroke(1.dp, HudAccentBorder),
                modifier = Modifier.padding(bottom = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(HudCyan)
                    )
                    Text(
                        text = activeTooltip.orEmpty(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            apps.forEach { app ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = HudCard,
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = {
                                activeTooltip = null
                                onApp(app)
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                activeTooltip = app.label
                            }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Image(
                            bitmap = app.icon.asImageBitmap(),
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(5.dp))
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (managing) HudBlueBadge else HudCard,
                border = BorderStroke(1.dp, if (managing) HudBlue else HudBorder),
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = onManage,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            activeTooltip = manageLabel
                        }
                    )
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = if (managing) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = manageLabel,
                        modifier = Modifier.size(18.dp),
                        tint = if (managing) HudBlue else Color(0xFFE8EAED)
                    )
                }
            }
        }
    }
}
