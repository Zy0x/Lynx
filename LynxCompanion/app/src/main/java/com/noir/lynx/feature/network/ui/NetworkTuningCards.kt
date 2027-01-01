package com.noir.lynx.feature.network.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.card.LynxSectionDivider
import com.noir.lynx.designsystem.card.UnsupportedBadge
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.*
import java.util.Locale

@Composable
internal fun RadioEngineCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val state = uiState.state
    val engine = uiState.networkEngineInfo
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    val radioTitle = when (engine.radioVendor) {
        "mediatek_proc" -> "Optimasi Driver Radio MediaTek"
        "qualcomm_cnss" -> "Optimasi Driver Radio Qualcomm"
        "broadcom_dhd" -> "Optimasi Driver Radio Broadcom"
        "exynos_scsc" -> "Optimasi Driver Radio Exynos"
        "unisoc_sprd" -> "Optimasi Driver Radio Unisoc"
        else -> "Optimasi Driver Radio Hardware"
    }
    val radioDesc = when (engine.radioVendor) {
        "mediatek_proc" -> "Tingkatkan daya tangkap & kecepatan paket Wi-Fi pada chip MediaTek"
        "qualcomm_cnss" -> "Matikan mode tidur driver Wi-Fi Qualcomm agar respons lebih cepat"
        "broadcom_dhd" -> "Aktifkan mode performa tinggi pada chip Wi-Fi Broadcom"
        "exynos_scsc" -> "Kurangi jeda tidur radio Wi-Fi pada chip Exynos / Tensor"
        "unisoc_sprd" -> "Matikan penghemat daya radio pada chip Wi-Fi Unisoc"
        else -> "Optimasi radio sudah dikelola otomatis oleh sistem Android"
    }

    LynxCard(
        title = "Optimasi Sinyal & Radio Wi-Fi",
        subtitle = "Stabilkan respons sinyal, redam gangguan pindai & siaga seluler",
        icon = Icons.Default.Router,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LynxSwitch(
                label = "Respons Wi-Fi Cepat (Anti-Delay)",
                subLabel = "Cegah chip Wi-Fi masuk mode tidur agar ping tetap stabil saat layar aktif",
                checked = state.network.wifiPingStabilizer,
                onCheckedChange = { viewModel.setWifiPingStabilizer(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Redam Gangguan Pemindaian Latar",
                subLabel = "Cegah lonjakan ping akibat scan Wi-Fi & Bluetooth otomatis di latar belakang",
                checked = state.network.antiJitterScan,
                onCheckedChange = { viewModel.setAntiJitterScan(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Siaga Data Seluler Cepat",
                subLabel = "Nonaktif saat harian agar hemat baterai; aktif sebagai cadangan failover saat Gaming",
                checked = state.network.cellularHotStandby,
                onCheckedChange = { viewModel.setCellularHotStandby(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            if (!engine.isLoaded || engine.supportsTetherOffload) {
                LynxSwitch(
                    label = "Akselerasi Hardware Tethering",
                    subLabel = "Offload paket hotspot/USB tethering langsung ke hardware modem untuk meringankan CPU",
                    checked = state.network.tetherHardwareOffload,
                    onCheckedChange = { viewModel.setTetherHardwareOffload(it) }
                )
            } else {
                Text(
                    text = "Akselerasi Hardware Tethering tidak didukung pada versi Android ini.",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp
                )
            }

            if (engine.supportsHwRadio) {
                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                NetworkSubSectionHeader(
                    title = radioTitle,
                    subtitle = engine.radioLabel,
                    badge = { NetworkNeutralBadge("Tersedia") }
                )

                LynxSwitch(
                    label = "Akselerasi Driver Radio Hardware",
                    subLabel = radioDesc,
                    checked = state.network.mtkHardwareAggregation,
                    onCheckedChange = { viewModel.setMtkHardwareAggregation(it) }
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Driver radio (${engine.radioLabel.ifBlank { "Wi-Fi HAL" }}) dikelola otomatis oleh sistem Android.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        NetworkNeutralBadge("Otomatis")
                    }
                }
            }
        }
    }
}

@Composable
internal fun KernelNetworkStackCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val state = uiState.state
    val engine = uiState.networkEngineInfo
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val currentAlg = uiState.currentTcpCongestion
        .ifBlank { engine.currentAlgo }
        .ifBlank { state.network.tcpCongestion }
    val algs = uiState.availableTcpAlgorithms.ifEmpty { engine.availableAlgos }
    val currentQdisc = engine.currentQdisc.ifBlank { state.network.qdisc }
    val qdiscs = engine.availableQdiscs

    LynxCard(
        title = "Optimasi Protokol & Jalur Data",
        subtitle = "Atur algoritma kecepatan TCP, antrean paket & buffer kernel",
        icon = Icons.Default.NetworkCheck,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ── 1. TCP Congestion Control (multi-option paired grid; odd last item spans full-width cleanly) ──
            NetworkSubSectionHeader(
                title = "Algoritma Transmisi (TCP)",
                subtitle = "Mengatur cara pengiriman data agar cepat dan tahan gangguan sinyal",
                badge = if (currentAlg.isNotBlank()) {
                    { NetworkStatusPill(currentAlg.uppercase(), primary) }
                } else null
            )

            if (algs.isEmpty()) {
                UnsupportedBadge(
                    reason = "Kernel perangkat ini tidak mengekspos pemilihan algoritma TCP dinamis (/proc/sys/net/ipv4/tcp_available_congestion_control)."
                )
            } else {
                val algInfo = mapOf(
                    "bic" to ("BIC" to "Agresif & latensi rendah"),
                    "cubic" to ("Cubic" to "Default Linux seimbang"),
                    "reno" to ("Reno" to "Klasik ringan & stabil"),
                    "bbr" to ("BBR" to "Pacing berbasis bottleneck"),
                    "bbr2" to ("BBRv2" to "Pacing modern minim antrean"),
                    "bbr3" to ("BBRv3" to "BBR generasi terbaru"),
                    "bbrv3" to ("BBRv3" to "BBR generasi terbaru"),
                    "bbrplus" to ("BBR Plus" to "Varian BBR agresif"),
                    "westwood" to ("Westwood" to "Tahan packet loss Wi-Fi/Seluler"),
                    "htcp" to ("H-TCP" to "Throughput bandwidth tinggi"),
                    "vegas" to ("Vegas" to "Hindari kongesti berbasis RTT"),
                    "hybla" to ("Hybla" to "Tautan latensi tinggi")
                )

                val fullPairsCount = if (algs.size % 2 == 1) algs.size - 1 else algs.size
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    algs.take(fullPairsCount).chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { alg ->
                                val isActive = alg.equals(currentAlg, ignoreCase = true)
                                val isRecommended = alg.equals(engine.bestAlgo, ignoreCase = true)
                                val info = algInfo[alg.lowercase()]
                                TcpAlgoOptionTile(
                                    title = info?.first ?: alg.uppercase(),
                                    desc = info?.second ?: "Algoritma Kernel Linux",
                                    isActive = isActive,
                                    isRecommended = isRecommended,
                                    onClick = { viewModel.setTcpCongestion(alg) },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        }
                    }
                    if (fullPairsCount < algs.size) {
                        val oddAlg = algs.last()
                        val isActive = oddAlg.equals(currentAlg, ignoreCase = true)
                        val isRecommended = oddAlg.equals(engine.bestAlgo, ignoreCase = true)
                        val info = algInfo[oddAlg.lowercase()]
                        TcpAlgoOptionTile(
                            title = info?.first ?: oddAlg.uppercase(),
                            desc = info?.second ?: "Algoritma Kernel Linux",
                            isActive = isActive,
                            isRecommended = isRecommended,
                            onClick = { viewModel.setTcpCongestion(oddAlg) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (currentAlg.startsWith("bbr", ignoreCase = true) && currentQdisc == "pfifo_fast") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SemanticWarn.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Tips BBR: BBR bekerja paling stabil jika dipasangkan dengan antrean fq_codel atau fq, bukan pfifo_fast.",
                            fontSize = 11.5.sp,
                            color = SemanticWarn,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            LynxSectionDivider()

            // ── 2. Packet Queue / Qdisc (balanced 3-up when <=3 so no orphan chip, full-width last on odd 5+) ──
            NetworkSubSectionHeader(
                title = "Pengatur Antrean Paket (Qdisc)",
                subtitle = "Mencegah lonjakan ping saat jaringan dipakai mengunduh atau mengunggah",
                badge = if (currentQdisc.isNotBlank()) {
                    { NetworkStatusPill(currentQdisc, primary) }
                } else null
            )

            if (qdiscs.isEmpty()) {
                UnsupportedBadge(
                    reason = "Kernel tidak mengekspos node /proc/sys/net/core/default_qdisc."
                )
            } else {
                val qdiscHints = mapOf(
                    "pfifo_fast" to "Standar FIFO",
                    "fq_codel" to "Antrean FQ-CoDel",
                    "fq" to "Fair Pacing",
                    "cake" to "Anti-Bufferbloat"
                )
                if (qdiscs.size <= 3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        qdiscs.forEach { q ->
                            val selected = q.equals(currentQdisc, ignoreCase = true)
                            QdiscOptionTile(
                                name = q,
                                hint = qdiscHints[q.lowercase()] ?: "Kernel Qdisc",
                                selected = selected,
                                onClick = { viewModel.setNetworkQdisc(q) },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                } else {
                    val fullPairs = if (qdiscs.size % 2 == 1) qdiscs.size - 1 else qdiscs.size
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        qdiscs.take(fullPairs).chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { q ->
                                    val selected = q.equals(currentQdisc, ignoreCase = true)
                                    QdiscOptionTile(
                                        name = q,
                                        hint = qdiscHints[q.lowercase()] ?: "Kernel Qdisc",
                                        selected = selected,
                                        onClick = { viewModel.setNetworkQdisc(q) },
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                        }
                        if (fullPairs < qdiscs.size) {
                            val oddQ = qdiscs.last()
                            val selected = oddQ.equals(currentQdisc, ignoreCase = true)
                            QdiscOptionTile(
                                name = oddQ,
                                hint = qdiscHints[oddQ.lowercase()] ?: "Kernel Qdisc",
                                selected = selected,
                                onClick = { viewModel.setNetworkQdisc(oddQ) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            LynxSectionDivider()

            // ── 3. Socket Buffers & Kernel Networking Toggles ──
            NetworkSubSectionHeader(
                title = "Memori & Jalur Koneksi Lanjutan",
                subtitle = "Pemerataan beban prosesor, kapasitas buffer & prioritas koneksi",
                badge = if (engine.ramTierLabel.isNotBlank()) {
                    val ramTotalMb = uiState.telemetry?.ramTotalMb ?: 0
                    val ramBadge = if (engine.ramTierLabel.endsWith("GB RAM") && ramTotalMb > 0) {
                        val gb = String.format(Locale.US, "%.1f", ramTotalMb / 1024f).removeSuffix(".0")
                        "$gb GB RAM"
                    } else {
                        engine.ramTierLabel
                    }
                    { NetworkNeutralBadge(ramBadge) }
                } else null
            )

            LynxSwitch(
                label = "Pemerataan Beban Jaringan CPU (RPS/XPS)",
                subLabel = if (engine.interfaces.any { it.rxQueues > 1 || it.txQueues > 1 }) {
                    "Sebarkan pemrosesan paket data ke seluruh inti prosesor agar lebih lancar"
                } else {
                    "Aktifkan aliran soket kernel (perangkat ini hanya memakai antrean 1 RX / 1 TX)"
                },
                checked = state.network.fqCodelEnabled,
                onCheckedChange = { viewModel.setFqCodelEnabled(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            val bufDesc = if (engine.effectiveRmemMaxMb > 0f) {
                "Sesuaikan kapasitas tampung data otomatis mengikuti RAM (saat ini ${"%.0f".format(Locale.US, engine.effectiveRmemMaxMb)} MB)"
            } else {
                "Sesuaikan kapasitas memori transfer data otomatis mengikuti ukuran RAM"
            }
            LynxSwitch(
                label = "Optimasi Buffer Memori Jaringan",
                subLabel = bufDesc,
                checked = state.network.tcpBuffers16m,
                onCheckedChange = { viewModel.setTcpBuffers16m(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Percepat Koneksi Awal (Fast Open)",
                subLabel = "Kurangi jeda saat pertama membuka web, aplikasi, atau berpindah server",
                checked = state.network.tcpFastOpen,
                onCheckedChange = { viewModel.setTcpFastOpen(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Prioritaskan Jalur IPv4 Stabil",
                subLabel = "Atasi jeda loading pada Wi-Fi atau operator yang jaringan IPv6-nya kurang stabil",
                checked = state.network.ipv6Disabled,
                onCheckedChange = { viewModel.setIpv6Disabled(it) }
            )
        }
    }
}

@Composable
private fun TcpAlgoOptionTile(
    title: String,
    desc: String,
    isActive: Boolean,
    isRecommended: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
        border = BorderStroke(
            if (isActive) 1.dp else 0.7.dp,
            if (isActive) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier.heightIn(min = 62.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = if (isActive) primary else colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(end = 4.dp)
                )
                if (isActive) {
                    NetworkStatusPill("Aktif", primary)
                } else if (isRecommended) {
                    NetworkNeutralBadge("Saran")
                }
            }
            Text(
                text = desc,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun QdiscOptionTile(
    name: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
        border = BorderStroke(
            if (selected) 1.dp else 0.7.dp,
            if (selected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
        ) {
            Text(
                text = name,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) primary else colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Text(
                text = hint,
                fontSize = 10.5.sp,
                color = if (selected) primary.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun PrivateDnsCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    var showDnsCatalogSheet by remember { mutableStateOf(false) }

    if (showDnsCatalogSheet) {
        PrivateDnsCatalogBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showDnsCatalogSheet = false }
        )
    }

    val activeCatalogItem = remember(uiState.privateDnsMode, uiState.privateDnsSpecifier) {
        if (uiState.privateDnsMode == "hostname") findDnsCatalogEntry(uiState.privateDnsSpecifier) else null
    }
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val quickFavorites = remember {
        listOf(
            "Cloudflare" to "1dot1dot1dot1.cloudflare-dns.com",
            "Google" to "dns.google",
            "AdGuard" to "dns.adguard-dns.com"
        )
    }

    LynxCard(
        title = "Private DNS & Pemblokir Iklan",
        subtitle = "Amankan koneksi DNS, saring iklan, atau pilih server tercepat",
        icon = Icons.Default.Dns,
        accentColor = primary,
        action = {
            when (uiState.privateDnsMode) {
                "hostname" -> NetworkStatusPill("TLS Aktif", SemanticSafe)
                "opportunistic" -> NetworkStatusPill("Otomatis", primary)
                else -> NetworkNeutralBadge("Standar ISP")
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val activeRtt = if (uiState.privateDnsMode == "hostname" && uiState.privateDnsSpecifier.isNotBlank()) {
                uiState.dnsLatencyMs[uiState.privateDnsSpecifier]
            } else null

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = when (uiState.privateDnsMode) {
                                "hostname" -> activeCatalogItem?.name ?: "Custom Private DNS"
                                "opportunistic" -> "Enkripsi DoT Adaptif (Opportunistic)"
                                else -> "Nonaktif (DNS Bawaan ISP / DHCP)"
                            },
                            color = colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2
                        )
                        Text(
                            text = when (uiState.privateDnsMode) {
                                "hostname" -> uiState.privateDnsSpecifier.ifBlank { "Hostname belum diisi" }
                                "opportunistic" -> "DNS terenkripsi aktif bila server jaringan mendukung"
                                else -> "Menggunakan resolver standar Wi-Fi atau operator"
                            },
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = if (uiState.privateDnsMode == "hostname") FontFamily.Monospace else FontFamily.Default,
                            maxLines = 2
                        )
                    }
                    if (activeRtt != null) {
                        val txt = if (activeRtt > 0f) "${"%.0f".format(Locale.US, activeRtt)} ms" else "Timeout"
                        val clr = if (activeRtt > 0f && activeRtt <= 45f) SemanticSafe else if (activeRtt > 0f) SemanticWarn else SemanticDanger
                        NetworkStatusPill(txt, clr)
                    }
                }
            }

            // 2 System mode chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "off" to "Mati (Bawaan ISP)",
                    "opportunistic" to "Otomatis"
                ).forEach { (modeKey, modeLabel) ->
                    val selected = uiState.privateDnsMode == modeKey
                    Surface(
                        onClick = { viewModel.setPrivateDns(modeKey, "") },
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
                                text = modeLabel,
                                color = if (selected) primary else colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 3 Quick favorites
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickFavorites.forEach { (shortLabel, host) ->
                    val selected = uiState.privateDnsMode == "hostname" &&
                        uiState.privateDnsSpecifier.equals(host, ignoreCase = true)
                    Surface(
                        onClick = { viewModel.setPrivateDns("hostname", host) },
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
                                text = shortLabel,
                                color = if (selected) primary else colorScheme.onSurface,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = { showDnsCatalogSheet = true },
                shape = RoundedCornerShape(12.dp),
                color = primary.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Dns, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Katalog DNS (${PRIVATE_DNS_CATALOG.size} Server) & Kustom",
                            color = primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun AdbKeepAliveCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val isPortLocked = uiState.adbKeepAliveEnabled && uiState.isAdbListening
    val isPortRestoring = uiState.adbKeepAliveEnabled && !uiState.isAdbListening

    LynxCard(
        title = "Kunci Koneksi ADB Nirkabel",
        subtitle = "Jaga sambungan ADB Wi-Fi tetap aktif meski layar ponsel mati",
        icon = Icons.Default.Terminal,
        accentColor = primary,
        action = {
            when {
                isPortLocked -> NetworkStatusPill("Aktif :${uiState.adbPort}", SemanticSafe)
                isPortRestoring -> NetworkStatusPill("Pulihkan :${uiState.adbPort}", SemanticWarn)
                else -> NetworkNeutralBadge("Siaga")
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LynxSwitch(
                label = "Pertahankan ADB Saat Layar Mati",
                subLabel = "Pulihkan otomatis jika sistem Android memutus port ADB saat ponsel terkunci",
                checked = uiState.adbKeepAliveEnabled,
                onCheckedChange = { viewModel.setAdbKeepAlive(it) }
            )

            LynxSectionDivider()

            NetworkSubSectionHeader(
                title = "Pilihan Port ADB (1024 – 65535)",
                subtitle = "Pilih port standar atau masukkan nomor port khusus"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5555 to "5555 • Utama", 5556 to "5556", 8888 to "8888").forEach { (presetPort, label) ->
                    val isSelected = uiState.adbPort == presetPort
                    Surface(
                        onClick = { viewModel.applyAdbCustomPort(presetPort.toString()) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                        border = BorderStroke(
                            if (isSelected) 1.dp else 0.7.dp,
                            if (isSelected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) primary else colorScheme.onSurface,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.adbPortInput,
                    onValueChange = { viewModel.setAdbPortInput(it) },
                    singleLine = true,
                    placeholder = { Text("Contoh: 5555", color = colorScheme.onSurfaceVariant, fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primary,
                        unfocusedBorderColor = colorScheme.outlineVariant.copy(alpha = 0.7f),
                        focusedContainerColor = BgSurfaceLowest,
                        unfocusedContainerColor = BgSurfaceLowest
                    )
                )

                Button(
                    onClick = { viewModel.applyAdbCustomPort(uiState.adbPortInput) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary.copy(alpha = 0.14f),
                        contentColor = primary
                    ),
                    border = BorderStroke(0.8.dp, primary.copy(alpha = 0.40f)),
                    modifier = Modifier.heightIn(min = 50.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kunci Port", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            if (uiState.adbKeepAliveEnabled) {
                val ip = remember(uiState.adbStatus) {
                    val regex = """"ip_address":"([^"]+)"""".toRegex()
                    regex.find(uiState.adbStatus)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: ""
                }
                if (ip.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "adb connect $ip:${uiState.adbPort}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = if (uiState.isAdbListening) "Tersambung" else "Memulihkan...",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (uiState.isAdbListening) SemanticSafe else SemanticWarn,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkSubSectionHeader(
    title: String,
    subtitle: String,
    badge: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = colorScheme.onSurfaceVariant
            )
        }
        badge?.invoke()
    }
}
