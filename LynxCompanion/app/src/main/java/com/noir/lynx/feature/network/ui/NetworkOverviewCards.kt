package com.noir.lynx.feature.network.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.NetworkEngineInfo
import com.noir.lynx.designsystem.card.LynxCapabilityBadge
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.applyNetworkPreset
import com.noir.lynx.ui.closeSpeedtestSheet
import com.noir.lynx.ui.openSpeedtestSheet
import com.noir.lynx.ui.probeNetworkLatency
import com.noir.lynx.ui.refreshNetworkEngineAll
import java.util.Locale

@Composable
internal fun NetworkHeroCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val tele = uiState.wifiTelemetry
    val engine = uiState.networkEngineInfo
    val st = uiState.speedtestState
    val context = LocalContext.current
    var showInterfacesSheet by remember { mutableStateOf(false) }

    val isWifi = tele.isConnected
    val isCellular = !isWifi && (tele.cellularConnected || tele.activeTransport == "cellular" || engine.activeTransport == "cellular")
    val isEthernet = !isWifi && !isCellular && (tele.activeTransport == "ethernet" || engine.activeTransport == "ethernet")
    val isOnline = isWifi || isCellular || isEthernet || tele.activeIface.isNotBlank()

    val primary = MaterialTheme.colorScheme.primary
    val statusBadgeColor = if (isOnline) SemanticSafe else SemanticDanger
    val heroIcon = when {
        isWifi -> Icons.Default.Wifi
        isCellular -> Icons.Default.SignalCellularAlt
        isEthernet -> Icons.Default.SettingsEthernet
        else -> Icons.Default.WifiOff
    }
    val titleLine = when {
        isWifi -> tele.ssid
        isCellular -> listOf(tele.cellularOperator, tele.cellularNetworkType)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
            .ifBlank { "Data Seluler Aktif" }
        isEthernet -> "Koneksi Kabel / Ethernet"
        else -> "Jaringan Terputus / Offline"
    }
    val activeIface = tele.activeIface.ifBlank { engine.activeIface }
    val subtitleLine = when {
        isWifi -> buildString {
            append(tele.wifiStandard)
            if (tele.frequencyMhz > 0) append(" • ${tele.frequencyMhz} MHz")
            if (activeIface.isNotBlank()) append(" • $activeIface")
        }
        isCellular || isEthernet -> buildString {
            if (activeIface.isNotBlank()) append("Interface: $activeIface")
            val mtu = if (tele.activeMtu > 0) tele.activeMtu else engine.activeMtu
            if (mtu > 0) append(" • MTU $mtu")
            if (tele.ipAddress.isNotBlank()) append(" • ${tele.ipAddress}")
        }
        else -> "Aktifkan Wi-Fi atau Data Seluler untuk telemetri tautan"
    }

    if (showInterfacesSheet) {
        NetworkInterfacesBottomSheet(
            engine = engine,
            onDismiss = { showInterfacesSheet = false }
        )
    }

    if (st.isSheetOpen) {
        NetworkSpeedtestBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeSpeedtestSheet() }
        )
    }

    LynxCard(
        title = "Monitor Tautan & Radio",
        subtitle = "Status sinyal, kecepatan tautan & uji performa jaringan",
        icon = heroIcon,
        accentColor = primary,
        action = {
            Surface(
                onClick = { viewModel.refreshNetworkEngineAll(runPing = true) },
                shape = RoundedCornerShape(10.dp),
                color = statusBadgeColor.copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, statusBadgeColor.copy(alpha = 0.30f)),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = when {
                            isWifi -> "● WI-FI"
                            isCellular -> "● SELULER"
                            isEthernet -> "● KABEL"
                            else -> "○ OFFLINE"
                        },
                        color = statusBadgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = titleLine,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleLine,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isOnline) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isWifi) {
                        NetworkMetricTile(
                            label = "LINK SPEED",
                            value = if (tele.linkSpeedMbps > 0) "${tele.linkSpeedMbps} Mbps" else "—",
                            sub = if (tele.maxLinkSpeedMbps > 0) "Maks ${tele.maxLinkSpeedMbps} Mbps" else "Wi-Fi Link",
                            valueColor = primary,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        val rssiColor = when {
                            tele.rssiDbm == 0 -> TextSecondary
                            tele.rssiDbm > -70 -> SemanticSafe
                            else -> SemanticWarn
                        }
                        val rssiDesc = when {
                            tele.rssiDbm == 0 -> "Tidak terbaca"
                            tele.rssiDbm > -65 -> "Sangat Kuat"
                            tele.rssiDbm > -75 -> "Stabil"
                            else -> "Lemah"
                        }
                        NetworkMetricTile(
                            label = "SINYAL RSSI",
                            value = if (tele.rssiDbm != 0) "${tele.rssiDbm} dBm" else "—",
                            sub = rssiDesc,
                            valueColor = rssiColor,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    } else {
                        NetworkMetricTile(
                            label = "TRANSPORT",
                            value = tele.cellularNetworkType.ifBlank { engine.activeTransport.uppercase() },
                            sub = activeIface.ifBlank { "Rute aktif" },
                            valueColor = primary,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        NetworkMetricTile(
                            label = "MTU & IP",
                            value = "MTU ${if (tele.activeMtu > 0) tele.activeMtu else engine.activeMtu}",
                            sub = tele.ipAddress.ifBlank { engine.srcIp }.ifBlank { "IP aktif" },
                            valueColor = TextPrimary,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }

                    val pingValue = when {
                        uiState.isProbingNetwork -> "Menguji..."
                        tele.probeReachable && tele.gatewayPingMs > 0f ->
                            "${"%.1f".format(Locale.US, tele.gatewayPingMs)} ms"
                        tele.gatewayLossPct >= 100f && tele.gatewayIp.isNotBlank() -> "Timeout"
                        else -> "Belum Diuji"
                    }
                    val pingSub = when {
                        tele.probeReachable -> "Jitter ${"%.1f".format(Locale.US, tele.gatewayJitterMs)} ms"
                        tele.gatewayIp.isNotBlank() -> "Target ${tele.gatewayIp}"
                        else -> "Ketuk Uji Ping"
                    }
                    val pingColor = when {
                        uiState.isProbingNetwork -> primary
                        tele.probeReachable && tele.gatewayPingMs <= 25f -> SemanticSafe
                        tele.probeReachable -> SemanticWarn
                        tele.gatewayLossPct >= 100f && tele.gatewayIp.isNotBlank() -> SemanticDanger
                        else -> TextSecondary
                    }
                    NetworkMetricTile(
                        label = "LATENSI RTT",
                        value = pingValue,
                        sub = pingSub,
                        valueColor = pingColor,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = engine.radioLabel.ifBlank { "Wi-Fi & Jaringan Sistem" },
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NetworkNeutralBadge(
                        text = "TCP: ${engine.currentAlgo.ifBlank { uiState.currentTcpCongestion.ifBlank { "?" } }.uppercase()}"
                    )
                    NetworkNeutralBadge(
                        text = "Antrean: ${engine.currentQdisc.ifBlank { "?" }}"
                    )
                }
            }

            if (st.hasResult || st.isRunning) {
                Surface(
                    onClick = { viewModel.openSpeedtestSheet() },
                    shape = RoundedCornerShape(10.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "↓ ${if (st.downloadMbps > 0f) "%.1f".format(Locale.US, st.downloadMbps) else "—"}",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = primary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "↑ ${if (st.uploadMbps > 0f) "%.1f".format(Locale.US, st.uploadMbps) else "—"} Mbps",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (st.bufferbloatGrade.isNotBlank()) {
                            val gradeColor = when (st.bufferbloatGrade) {
                                "A+", "A" -> SemanticSafe
                                "B" -> primary
                                "C" -> SemanticWarn
                                else -> SemanticDanger
                            }
                            LynxCapabilityBadge("GRADE ${st.bufferbloatGrade}", gradeColor)
                        } else if (st.isRunning) {
                            LynxCapabilityBadge("${(st.progress * 100).toInt()}%", primary)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { viewModel.probeNetworkLatency() },
                        enabled = !uiState.isProbingNetwork && isOnline,
                        shape = RoundedCornerShape(10.dp),
                        color = primary.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.NetworkPing,
                                contentDescription = null,
                                tint = if (isOnline) primary else TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (uiState.isProbingNetwork) "Menguji Ping..." else "Uji Ping & Jitter",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isOnline) primary else TextTertiary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = { viewModel.openSpeedtestSheet() },
                        enabled = isOnline || st.hasResult || st.isRunning,
                        shape = RoundedCornerShape(10.dp),
                        color = primary.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = if (isOnline || st.hasResult) primary else TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    st.isRunning -> "Uji ${(st.progress * 100).toInt()}%"
                                    st.hasResult -> "Detail Speedtest"
                                    else -> "Uji Speedtest"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isOnline || st.hasResult) primary else TextTertiary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { showInterfacesSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        color = BgElevated,
                        border = BorderStroke(0.7.dp, BorderSubtle),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Dns,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Interface (${engine.interfaces.size})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = { launchExternalOoklaSpeedtest(context) },
                        shape = RoundedCornerShape(10.dp),
                        color = BgElevated,
                        border = BorderStroke(0.7.dp, BorderSubtle),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Buka Ookla",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkMetricTile(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = valueColor, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun NetworkPresetCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val activePreset = uiState.state.network.activePreset
    val primary = MaterialTheme.colorScheme.primary

    LynxCard(
        title = "Mode Jaringan Cepat",
        subtitle = "Pilih profil optimasi instan sesuai aktivitas Anda",
        icon = Icons.Default.Tune,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            val presets = listOf(
                Triple("oem", "Standar Bawaan", "Kembalikan setelan pabrik & hemat baterai"),
                Triple("gaming", "Mode Gaming", "Utamakan ping stabil & kurangi jeda saat bermain"),
                Triple("throughput", "Unduh Cepat", "Maksimalkan kecepatan unduh & streaming")
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (key, title, desc) ->
                    val selected = activePreset.equals(key, ignoreCase = true)
                    Surface(
                        onClick = { viewModel.applyNetworkPreset(key) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                        border = BorderStroke(if (selected) 1.dp else 0.8.dp, if (selected) primary.copy(alpha = 0.50f) else BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) primary else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = desc,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                LynxCapabilityBadge("AKTIF", primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NetworkNeutralBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = TextSecondary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun NetworkInterfacesBottomSheet(
    engine: NetworkEngineInfo,
    onDismiss: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    LynxModalBottomSheet(
        title = "Inspeksi Interface Jaringan Kernel",
        subtitle = "${engine.interfaces.size} interface non-loopback dari /sys/class/net",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (engine.interfaces.isEmpty()) {
                Text(
                    text = "Belum ada data interface. Ketuk refresh pada kartu monitor.",
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )
            } else {
                var activeOnly by remember { mutableStateOf(true) }
                val activeIfaces = remember(engine.interfaces, engine.activeIface) {
                    engine.interfaces.filter {
                        it.state.equals("up", ignoreCase = true) ||
                            (it.name == engine.activeIface && it.name.isNotBlank())
                    }
                }
                val visibleIfaces = if (activeOnly && activeIfaces.isNotEmpty()) {
                    activeIfaces
                } else {
                    engine.interfaces
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        true to "Aktif / Utama (${activeIfaces.size})",
                        false to "Semua (${engine.interfaces.size})"
                    ).forEach { (isAct, label) ->
                        val selected = activeOnly == isAct
                        Surface(
                            onClick = { activeOnly = isAct },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.8.dp,
                                if (selected) primary.copy(alpha = 0.50f) else BorderSubtle
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) primary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                visibleIfaces.forEach { iface ->
                    val isPrimaryRoute = iface.name == engine.activeIface && iface.name.isNotBlank()
                    val isUp = iface.state.equals("up", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(
                            0.8.dp,
                            if (isPrimaryRoute) primary.copy(alpha = 0.40f) else BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = iface.name,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    NetworkNeutralBadge(iface.kind.uppercase())
                                    if (isPrimaryRoute) {
                                        NetworkNeutralBadge("RUTE UTAMA")
                                    }
                                }
                                if (isUp) {
                                    LynxCapabilityBadge(iface.state.uppercase(), SemanticSafe)
                                } else {
                                    NetworkNeutralBadge(iface.state.uppercase())
                                }
                            }
                            Text(
                                text = "MTU ${iface.mtu} • Antrean ${iface.rxQueues} RX / ${iface.txQueues} TX • RPS ${if (iface.rpsWritable) "Writable" else "N/A"}" +
                                    if (iface.qdisc.isNotBlank()) " • Qdisc ${iface.qdisc}" else "",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
            LynxActionButton(
                text = "Tutup Panel Interface",
                accentColor = primary,
                onClick = onDismiss
            )
        }
    }
}
