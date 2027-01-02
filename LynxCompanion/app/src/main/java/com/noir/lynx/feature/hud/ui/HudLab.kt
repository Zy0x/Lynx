package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.*

internal enum class HudBoostSubpage(val titleRes: Int) {
    Touch(R.string.hud_lab_touch_title),
    Network(R.string.hud_lab_network_title),
    Bypass(R.string.hud_lab_bypass_title)
}

private data class BoostEngineItem(
    val subpage: HudBoostSubpage,
    val icon: ImageVector,
    val title: String,
    val statusLine: String,
    val badge: String?,
    val accentColor: Color,
    val checked: Boolean?,
    val switchEnabled: Boolean,
    val onCheckedChange: ((Boolean) -> Unit)?
)

@Composable
internal fun HudLab(
    snapshot: HudSnapshot,
    action: HudActionState,
    selectedSubpage: HudBoostSubpage? = null,
    onSelectSubpage: (HudBoostSubpage) -> Unit = {},
    onBoostRam: () -> Unit = {},
    bypassStatus: HudBypassStatus = HudBypassStatus(),
    onToggleBypass: (Boolean) -> Unit = {},
    onRefreshBypass: () -> Unit = {},
    onSetBypassThreshold: ((Int) -> Unit)? = null,
    onProbeNetwork: suspend () -> HudNetworkSample = { HudNetworkSample() },
    touchStatus: HudTouchStatus = HudTouchStatus(),
    onToggleTouchBoost: (Boolean) -> Unit = {},
    rates: List<Float> = emptyList(),
    onHz: (Float) -> Unit = {},
    unlockerSummary: String? = null,
    onOpenDisplay: () -> Unit = {}
) {
    if (selectedSubpage != null) {
        when (selectedSubpage) {
            HudBoostSubpage.Touch -> HudTouchPage(
                touchStatus = touchStatus,
                busy = action.busy,
                onToggleTouchBoost = onToggleTouchBoost
            )
            HudBoostSubpage.Network -> HudNetworkPage(
                onProbeNetwork = onProbeNetwork
            )
            HudBoostSubpage.Bypass -> HudBypassPage(
                snapshot = snapshot,
                bypassStatus = bypassStatus,
                busy = action.busy,
                onToggleBypass = onToggleBypass,
                onRefreshBypass = onRefreshBypass,
                onSetBypassThreshold = onSetBypassThreshold
            )
        }
        return
    }

    LaunchedEffect(Unit) {
        onRefreshBypass()
    }

    val runtime = HudGamingAddins.current
    val esportsEnabled by (runtime?.zoneTouch?.esportsEnabled?.collectAsState() ?: remember { mutableStateOf(false) })
    val turboEnabled by (runtime?.networkTurbo?.turboEnabled?.collectAsState() ?: remember { mutableStateOf(false) })
    val wifiBoost by (runtime?.wifiBoost?.collectAsState() ?: remember { mutableStateOf(false) })
    val qosState by (runtime?.qos?.state?.collectAsState() ?: remember { mutableStateOf(null) })

    val ram = snapshot[HudMetric.RAM_USED]
    val ramTotal = snapshot[HudMetric.RAM_TOTAL]
    val batTemp = snapshot[HudMetric.BATTERY_TEMP]
    val batCurrent = snapshot[HudMetric.BATTERY_CURRENT]
    val isCleaningRam = action.actionType == "ram" && action.busy

    val touchActive = touchStatus.enabled || esportsEnabled
    val networkActive = turboEnabled || wifiBoost || qosState?.enabled == true
    val bypassActive = (bypassStatus.enabled || bypassStatus.active) && bypassStatus.isPlugged

    val touchSubtitle = when {
        esportsEnabled && touchStatus.enabled -> "Esports + Kernel aktif"
        esportsEnabled -> "Mode Esports aktif"
        touchStatus.enabled -> "Boost kernel aktif"
        touchStatus.capability == HudCapability.NEEDS_ROOT -> "Butuh akses root"
        touchStatus.capability == HudCapability.UNSUPPORTED -> "Tidak didukung kernel"
        else -> "Respon sentuh & uji Hz"
    }

    val netSubtitle = buildString {
        if (turboEnabled) append("Turbo ON")
        else if (wifiBoost) append("Turbo OFF · Wi-Fi LL")
        else if (qosState?.enabled == true) append("Turbo OFF · QoS")
        else append("Wi-Fi / Seluler")
        if (turboEnabled && qosState?.enabled == true) append(" · QoS")
        append(" · Uji ping")
    }

    val bypassSubtitle = when {
        bypassStatus.capability == HudCapability.UNSUPPORTED -> "Hardware tidak didukung"
        bypassStatus.capability == HudCapability.NEEDS_ROOT -> "Butuh akses root"
        !bypassStatus.isPlugged -> "Colok charger untuk Bypass"
        bypassActive -> {
            val parts = ArrayList<String>(2)
            if (batTemp.status == "valid") parts.add("${batTemp.text()}°C")
            if (batCurrent.status == "valid") parts.add("${batCurrent.text()} mA")
            if (parts.isEmpty()) "Daya langsung aktif" else "Aktif · ${parts.joinToString(" · ")}"
        }
        else -> "Daya langsung · batas ${bypassStatus.thresholdPct}%"
    }

    val engines = listOf(
        BoostEngineItem(
            subpage = HudBoostSubpage.Touch,
            icon = Icons.Default.TouchApp,
            title = hudString(R.string.hud_lab_touch_title),
            statusLine = touchSubtitle,
            badge = if (touchActive) "ON" else null,
            accentColor = Color(0xFF38BDF8),
            checked = touchStatus.enabled,
            switchEnabled = touchStatus.capability == HudCapability.READY && !action.busy,
            onCheckedChange = onToggleTouchBoost
        ),
        BoostEngineItem(
            subpage = HudBoostSubpage.Network,
            icon = Icons.Default.NetworkCheck,
            title = hudString(R.string.hud_lab_network_title),
            statusLine = netSubtitle,
            badge = if (networkActive) "ON" else null,
            accentColor = Color(0xFFFB923C),
            checked = if (runtime != null) turboEnabled else null,
            switchEnabled = runtime != null && !action.busy,
            onCheckedChange = runtime?.networkTurbo?.let { turbo -> { en -> turbo.setTurboEnabled(en) } }
        ),
        BoostEngineItem(
            subpage = HudBoostSubpage.Bypass,
            icon = Icons.Default.BatteryChargingFull,
            title = hudString(R.string.hud_lab_bypass_title),
            statusLine = bypassSubtitle,
            badge = when {
                bypassActive -> "ON"
                bypassStatus.capability == HudCapability.READY && !bypassStatus.isPlugged -> "Charger"
                else -> null
            },
            accentColor = Color(0xFF00E676),
            checked = bypassActive,
            switchEnabled = bypassStatus.capability == HudCapability.READY && bypassStatus.isPlugged && !action.busy,
            onCheckedChange = onToggleBypass
        )
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Instant 1-Tap RAM Booster Header Card
        val ramReadingText = when {
            ram.status == "valid" && ramTotal.status == "valid" -> "${ram.text()}/${ramTotal.text()} G"
            ram.status == "valid" -> "${ram.text()} ${ram.unit}"
            else -> "—"
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isCleaningRam) HudCyan.copy(alpha = 0.16f) else HudElevated,
            border = BorderStroke(1.dp, if (isCleaningRam) HudCyan.copy(alpha = 0.65f) else HudBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HudCyan.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, HudCyan.copy(alpha = 0.42f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = null,
                            tint = HudCyan,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = hudString(R.string.hud_metric_ram),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = if (isCleaningRam) "Membersihkan cache..." else "Terpakai $ramReadingText",
                        fontSize = 10.sp,
                        fontFamily = if (isCleaningRam) FontFamily.Default else FontFamily.Monospace,
                        color = if (isCleaningRam) HudCyan else HudMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onBoostRam,
                    enabled = !action.busy,
                    shape = RoundedCornerShape(10.dp),
                    color = if (!action.busy) HudCyan else HudCard,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = if (isCleaningRam) "..." else "Boost",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!action.busy) Color(0xFF0A0F14) else HudMuted
                        )
                    }
                }
            }
        }

        // 2. Engine Quick-Toggle + Deep-Config Cards
        Text(
            text = "Akselerasi Instan",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = HudMuted,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        engines.forEach { engine ->
            BoostEngineQuickCard(
                item = engine,
                onOpen = { onSelectSubpage(engine.subpage) }
            )
        }

        // 3. Compact Layar Hz & Game Unlocker Card
        HudDisplayUnlockerQuickCard(
            activeHz = snapshot[HudMetric.DISPLAY_HZ],
            rates = rates,
            unlockerSummary = unlockerSummary,
            busy = action.busy,
            onHz = onHz,
            onOpenDisplay = onOpenDisplay
        )

        Text(
            text = "Ketuk kartu untuk pengaturan lanjutan & uji live.",
            fontSize = 10.sp,
            color = HudMuted.copy(alpha = 0.85f),
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun HudDisplayUnlockerQuickCard(
    activeHz: HudReading,
    rates: List<Float>,
    unlockerSummary: String?,
    busy: Boolean,
    onHz: (Float) -> Unit,
    onOpenDisplay: () -> Unit
) {
    val hasUnlocker = !unlockerSummary.isNullOrBlank()
    val accent = if (hasUnlocker) HudPurple else HudCyan
    val displayShortcutDesc = hudString(R.string.hud_tool_display)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (hasUnlocker) HudPurple.copy(alpha = 0.10f) else HudCard,
        border = BorderStroke(1.dp, if (hasUnlocker) HudPurple.copy(alpha = 0.45f) else HudBorder),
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
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(0.8.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DisplaySettings,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "Layar Hz & Game Unlocker",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = unlockerSummary?.takeIf { it.isNotBlank() } ?: "Unlocker standar · baca saja",
                        fontSize = 9.5.sp,
                        color = if (hasUnlocker) HudPurple else HudMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onOpenDisplay,
                    shape = RoundedCornerShape(9.dp),
                    color = HudElevated,
                    border = BorderStroke(0.8.dp, HudBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = 48.dp)
                        .semantics { contentDescription = displayShortcutDesc }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = "Layar",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = HudCyan,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (rates.isEmpty()) {
                val cur = if (activeHz.status == "valid") "${activeHz.text()} Hz" else "—"
                Text(
                    text = "Refresh layar mengikuti sistem ($cur)",
                    fontSize = 10.sp,
                    color = HudMuted
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rates.forEach { hz ->
                        val selected = isDisplayRateSelected(activeHz, hz)
                        val label = "${HudReading(hz.toDouble(), "Hz", status = "valid").text()} Hz"
                        Surface(
                            onClick = { onHz(hz) },
                            enabled = !busy,
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) HudCyan.copy(alpha = 0.20f) else HudElevated,
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 0.8.dp,
                                color = if (selected) HudCyan.copy(alpha = 0.78f) else HudBorder
                            ),
                            modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 54.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) HudCyan else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "Profil Game Unlocker diatur di aplikasi utama Lynx.",
                fontSize = 9.5.sp,
                color = HudMuted.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun BoostEngineQuickCard(
    item: BoostEngineItem,
    onOpen: () -> Unit
) {
    val isActive = item.checked == true || item.badge == "ON"
    val borderColor by animateColorAsState(
        if (isActive) item.accentColor.copy(alpha = 0.65f) else HudBorder,
        tween(180),
        label = "boost_border_${item.title}"
    )
    val bgColor by animateColorAsState(
        if (isActive) item.accentColor.copy(alpha = 0.12f) else HudCard,
        tween(180),
        label = "boost_bg_${item.title}"
    )

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (isActive) 1.2.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = item.accentColor.copy(alpha = if (isActive) 0.22f else 0.13f),
                border = BorderStroke(0.8.dp, item.accentColor.copy(alpha = if (isActive) 0.6f else 0.35f)),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = item.accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = item.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.badge != null && item.badge != "ON") {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = HudOrange.copy(alpha = 0.16f),
                            border = BorderStroke(0.6.dp, HudOrange.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = item.badge,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = HudOrange,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = item.statusLine,
                    fontSize = 10.sp,
                    color = if (isActive) item.accentColor.copy(alpha = 0.92f) else HudMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.checked != null && item.onCheckedChange != null) {
                Switch(
                    checked = item.checked,
                    onCheckedChange = item.onCheckedChange,
                    enabled = item.switchEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = item.accentColor.copy(alpha = 0.65f),
                        uncheckedThumbColor = HudMuted,
                        uncheckedTrackColor = HudElevated
                    )
                )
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
