package com.noir.lynx.feature.network.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.NetworkEngineInfo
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
    var showInterfacesSheet by remember { mutableStateOf(false) }

    val isWifi = tele.isConnected
    val isCellular = !isWifi && (tele.cellularConnected || tele.activeTransport == "cellular" || engine.activeTransport == "cellular")
    val isEthernet = !isWifi && !isCellular && (tele.activeTransport == "ethernet" || engine.activeTransport == "ethernet")
    val isOnline = isWifi || isCellular || isEthernet || tele.activeIface.isNotBlank()

    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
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
        !uiState.isNetworkHydrated -> "Memindai Koneksi..."
        else -> "Jaringan Terputus"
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
        else -> "Aktifkan Wi-Fi atau Data Seluler untuk melihat telemetri tautan"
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
        subtitle = "Status sinyal, kecepatan tautan & uji latensi",
        icon = heroIcon,
        accentColor = primary,
        action = {
            Surface(
                onClick = { viewModel.refreshNetworkEngineAll(runPing = true) },
                shape = CircleShape,
                color = statusBadgeColor.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, statusBadgeColor.copy(alpha = 0.40f))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = when {
                            isWifi -> "Wi-Fi"
                            isCellular -> "Seluler"
                            isEthernet -> "Kabel"
                            else -> "Offline"
                        },
                        color = statusBadgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = titleLine,
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
                Text(
                    text = subtitleLine,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }

            if (isOnline) {
                // 3-tile responsive grid: primary metrics cleanly equal-height
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isWifi) {
                        NetworkMetricTile(
                            label = "Kecepatan Tautan",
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
                            tele.rssiDbm == 0 -> "Terbatas"
                            tele.rssiDbm > -65 -> "Sangat Kuat"
                            tele.rssiDbm > -75 -> "Stabil"
                            else -> "Lemah"
                        }
                        NetworkMetricTile(
                            label = "Sinyal RSSI",
                            value = if (tele.rssiDbm != 0) "${tele.rssiDbm} dBm" else "—",
                            sub = rssiDesc,
                            valueColor = rssiColor,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    } else {
                        NetworkMetricTile(
                            label = "Transport",
                            value = tele.cellularNetworkType.ifBlank { engine.activeTransport.uppercase() },
                            sub = activeIface.ifBlank { "Rute aktif" },
                            valueColor = primary,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        NetworkMetricTile(
                            label = "MTU & IP",
                            value = "MTU ${if (tele.activeMtu > 0) tele.activeMtu else engine.activeMtu}",
                            sub = tele.ipAddress.ifBlank { engine.srcIp }.ifBlank { "IP aktif" },
                            valueColor = colorScheme.onSurface,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }

                    val pingValue = when {
                        uiState.isProbingNetwork -> "Menguji..."
                        tele.hasPingResult && tele.probeReachable && tele.gatewayPingMs > 0f ->
                            "${"%.1f".format(Locale.US, tele.gatewayPingMs)} ms"
                        tele.hasPingResult && !tele.probeReachable -> "Timeout"
                        else -> "Siap Uji"
                    }
                    val pingSub = when {
                        uiState.isProbingNetwork -> "Mengirim paket..."
                        tele.hasPingResult && tele.probeReachable ->
                            (if (tele.probeMethod == "tcp") "TCP " else "") +
                                "Jitter ${"%.1f".format(Locale.US, tele.gatewayJitterMs)} ms"
                        tele.gatewayIp.isNotBlank() -> tele.gatewayIp
                        else -> "Ketuk Uji Ping"
                    }
                    val pingColor = when {
                        uiState.isProbingNetwork -> primary
                        tele.hasPingResult && tele.probeReachable && tele.gatewayPingMs <= 25f -> SemanticSafe
                        tele.hasPingResult && tele.probeReachable -> SemanticWarn
                        tele.hasPingResult && !tele.probeReachable -> SemanticDanger
                        else -> colorScheme.onSurface
                    }
                    NetworkMetricTile(
                        label = "Latensi RTT",
                        value = pingValue,
                        sub = pingSub,
                        valueColor = pingColor,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            // Full-width radio HAL & protocol summary bar (never truncated by side badges)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = engine.radioLabel.ifBlank { "Wi-Fi & Jaringan Sistem" },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val algoText = engine.currentAlgo.ifBlank { uiState.currentTcpCongestion }
                            .ifBlank { if (uiState.isNetworkHydrated) "Default" else "..." }
                        val qdiscText = engine.currentQdisc
                            .ifBlank { if (uiState.isNetworkHydrated) "Default" else "..." }
                        NetworkNeutralBadge(
                            text = "TCP: ${algoText.uppercase()}"
                        )
                        NetworkNeutralBadge(
                            text = "Antrean: $qdiscText"
                        )
                    }
                }
            }

            if (st.hasResult || st.isRunning) {
                Surface(
                    onClick = { viewModel.openSpeedtestSheet() },
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Unduh ${if (st.downloadMbps > 0f) "%.1f".format(Locale.US, st.downloadMbps) else "—"}",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = primary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "Unggah ${if (st.uploadMbps > 0f) "%.1f".format(Locale.US, st.uploadMbps) else "—"} Mbps",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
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
                            NetworkStatusPill("Grade ${st.bufferbloatGrade}", gradeColor)
                        } else if (st.isRunning) {
                            NetworkStatusPill("${(st.progress * 100).toInt()}%", primary)
                        }
                    }
                }
            }

            // Clean primary actions + compact interfaces drawer row (Ookla stays inside Speedtest sheet)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { viewModel.probeNetworkLatency() },
                    enabled = !uiState.isProbingNetwork && isOnline,
                    shape = RoundedCornerShape(12.dp),
                    color = primary.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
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
                            text = if (uiState.isProbingNetwork) "Menguji..." else "Uji Ping",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOnline) primary else TextTertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    onClick = { viewModel.openSpeedtestSheet() },
                    enabled = isOnline || st.hasResult || st.isRunning,
                    shape = RoundedCornerShape(12.dp),
                    color = primary.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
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
                                st.hasResult -> "Detail Uji"
                                else -> "Speedtest"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOnline || st.hasResult) primary else TextTertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Surface(
                onClick = { showInterfacesSheet = true },
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Inspeksi Interface Kernel (${engine.interfaces.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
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
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = value,
                color = valueColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 2
            )
            Text(
                text = sub,
                color = colorScheme.onSurfaceVariant,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                maxLines = 2
            )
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
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    val presets = listOf(
        Triple("oem", "Standar", "Kembalikan setelan pabrik & hemat baterai agar Wi-Fi/seluler tetap awet."),
        Triple("balance", "Harian", "Kecepatan BBR + RPS penuh, tetap hemat daya Wi-Fi saat siaga (default daemon)."),
        Triple("gaming", "Gaming", "Utamakan ping stabil, redam scan latar & kurangi jeda paket saat bermain."),
        Triple("throughput", "Unduh Cepat", "Perbesar kapasitas buffer & optimalkan jalur untuk unduh & streaming kencang.")
    )
    val activeDesc = presets.firstOrNull { it.first.equals(activePreset, ignoreCase = true) }?.third
        ?: "Konfigurasi kustom aktif — perubahan manual Anda disimpan utuh saat keluar sesi game."

    LynxCard(
        title = "Mode Jaringan Cepat",
        subtitle = "Sumber utama profil harian · disinkronkan ke sesi HUD",
        icon = Icons.Default.Tune,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { (key, title, _) ->
                        val selected = activePreset.equals(key, ignoreCase = true)
                        Surface(
                            onClick = { viewModel.applyNetworkPreset(key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.7.dp,
                                if (selected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) primary else colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = activeDesc,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }
    }
}

@Composable
internal fun NetworkNeutralBadge(text: String, modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun NetworkStatusPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(0.7.dp, accentColor.copy(alpha = 0.42f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkInterfacesBottomSheet(
    engine: NetworkEngineInfo,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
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
                    text = "Belum ada data interface. Ketuk tombol status pada kartu monitor untuk menyegarkan.",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant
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
                            color = if (selected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.7.dp,
                                if (selected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) primary else colorScheme.onSurfaceVariant,
                                    maxLines = 1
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
                            if (isPrimaryRoute) primary.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = iface.name,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                NetworkNeutralBadge(iface.kind.uppercase(), Modifier.align(Alignment.CenterVertically))
                                if (isPrimaryRoute) {
                                    NetworkStatusPill("Rute Utama", primary, Modifier.align(Alignment.CenterVertically))
                                }
                                if (isUp) {
                                    NetworkStatusPill("Up", SemanticSafe, Modifier.align(Alignment.CenterVertically))
                                } else {
                                    NetworkNeutralBadge(iface.state.ifBlank { "down" }, Modifier.align(Alignment.CenterVertically))
                                }
                            }
                            Text(
                                text = "MTU ${iface.mtu} • Antrean ${iface.rxQueues} RX / ${iface.txQueues} TX • RPS ${if (iface.rpsWritable) "Writable" else "N/A"}" +
                                    if (iface.qdisc.isNotBlank()) " • Qdisc ${iface.qdisc}" else "",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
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
