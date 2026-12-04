package com.noir.lynx.feature.network.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCapabilityBadge
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.card.LynxSectionDivider
import com.noir.lynx.designsystem.card.LynxSectionHeader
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
    val primary = MaterialTheme.colorScheme.primary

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
        "qualcomm_cnss" -> "Matikan mode tidur driver Wi-Fi Qualcomm agar respon lebih instan"
        "broadcom_dhd" -> "Aktifkan mode performa tinggi pada chip Wi-Fi Broadcom"
        "exynos_scsc" -> "Kurangi jeda tidur radio Wi-Fi pada chip Exynos / Tensor"
        "unisoc_sprd" -> "Matikan penghemat daya radio pada chip Wi-Fi Unisoc"
        else -> "Optimasi radio sudah dikelola otomatis oleh sistem Android"
    }

    LynxCard(
        title = "Optimasi Sinyal & Radio Wi-Fi",
        subtitle = "Stabilkan respon sinyal, redam gangguan scan & siaga seluler",
        icon = Icons.Default.Router,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            LynxSwitch(
                label = "Respons Wi-Fi Cepat (Anti-Delay)",
                subLabel = "Cegah chip Wi-Fi masuk mode tidur agar ping tetap stabil saat layar aktif",
                checked = state.network.wifiPingStabilizer,
                onCheckedChange = { viewModel.setWifiPingStabilizer(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Redam Gangguan Pemindaian Latar",
                subLabel = "Cegah lonjakan ping akibat scan Wi-Fi & Bluetooth otomatis di latar belakang",
                checked = state.network.antiJitterScan,
                onCheckedChange = { viewModel.setAntiJitterScan(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Siaga Data Seluler Cepat",
                subLabel = "Otomatis nonaktif saat Balance Wi-Fi agar hemat baterai; aktif siaga failover saat Game",
                checked = state.network.cellularHotStandby,
                onCheckedChange = { viewModel.setCellularHotStandby(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            if (!engine.isLoaded || engine.supportsTetherOffload) {
                LynxSwitch(
                    label = "Akselerasi Hardware Tethering",
                    subLabel = "Offload paket hotspot/USB tethering langsung ke hardware modem untuk mengurangi beban CPU",
                    checked = state.network.tetherHardwareOffload,
                    onCheckedChange = { viewModel.setTetherHardwareOffload(it) }
                )
            } else {
                Text(
                    text = "Akselerasi Hardware Tethering tidak didukung pada level SDK perangkat ini.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            if (engine.supportsHwRadio) {
                LynxSectionDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LynxSectionHeader(
                        title = radioTitle,
                        subtitle = engine.radioLabel,
                        accentColor = primary,
                        modifier = Modifier.weight(1f)
                    )
                    NetworkNeutralBadge("TERSEDIA")
                }

                LynxSwitch(
                    label = "Akselerasi Driver Radio Hardware",
                    subLabel = radioDesc,
                    checked = state.network.mtkHardwareAggregation,
                    onCheckedChange = { viewModel.setMtkHardwareAggregation(it) }
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Driver radio (${engine.radioLabel.ifBlank { "Wi-Fi HAL" }}) dikelola otomatis oleh Android",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        NetworkNeutralBadge("OTOMATIS")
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
    val primary = MaterialTheme.colorScheme.primary
    val currentAlg = uiState.currentTcpCongestion
        .ifBlank { engine.currentAlgo }
        .ifBlank { state.network.tcpCongestion }
    val algs = uiState.availableTcpAlgorithms.ifEmpty { engine.availableAlgos }
    val currentQdisc = engine.currentQdisc.ifBlank { state.network.qdisc }
    val qdiscs = engine.availableQdiscs

    LynxCard(
        title = "Optimasi Protokol & Jalur Data",
        subtitle = "Atur algoritma kecepatan, antrean paket & kapasitas memori jaringan",
        icon = Icons.Default.NetworkCheck,
        accentColor = primary,
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LynxSectionHeader(
                    title = "Algoritma Transmisi (TCP)",
                    subtitle = "Mengatur cara pengiriman data agar cepat dan tahan gangguan sinyal",
                    accentColor = primary,
                    modifier = Modifier.weight(1f)
                )
                if (currentAlg.isNotBlank()) {
                    NetworkNeutralBadge(currentAlg.uppercase())
                }
            }

            if (algs.isEmpty()) {
                UnsupportedBadge(
                    reason = "Kernel perangkat ini tidak mengekspos pemilihan algoritma TCP dinamis (/proc/sys/net/ipv4/tcp_available_congestion_control)."
                )
            } else {
                val algInfo = mapOf(
                    "bic" to ("BIC" to "Agresif & latensi rendah"),
                    "cubic" to ("CUBIC" to "Default Linux seimbang"),
                    "reno" to ("RENO" to "Klasik ringan & stabil"),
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

                algs.chunked(2).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { alg ->
                            val isActive = alg.equals(currentAlg, ignoreCase = true)
                            val isRecommended = alg.equals(engine.bestAlgo, ignoreCase = true)
                            val info = algInfo[alg.lowercase()]
                            Surface(
                                onClick = { viewModel.setTcpCongestion(alg) },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                                border = BorderStroke(
                                    if (isActive) 1.dp else 0.8.dp,
                                    if (isActive) primary.copy(alpha = 0.50f) else BorderSubtle
                                )
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = info?.first ?: alg.uppercase(),
                                            color = if (isActive) primary else TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        if (isActive) {
                                            LynxCapabilityBadge("AKTIF", primary)
                                        } else if (isRecommended) {
                                            NetworkNeutralBadge("REKOM")
                                        }
                                    }
                                    Text(
                                        text = info?.second ?: "Algoritma Kernel Linux",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 14.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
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
                            text = "Tips BBR: BBR bekerja paling stabil jika dipasangkan dengan qdisc 'fq' atau 'fq_codel', bukan pfifo_fast.",
                            fontSize = 11.sp,
                            color = SemanticWarn,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            LynxSectionDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LynxSectionHeader(
                    title = "Pengatur Antrean Paket (Anti-Lag)",
                    subtitle = "Mencegah ping melonjak saat jaringan sedang dipakai mengunduh atau mengunggah",
                    accentColor = primary,
                    modifier = Modifier.weight(1f)
                )
                if (currentQdisc.isNotBlank()) {
                    NetworkNeutralBadge(currentQdisc.uppercase())
                }
            }

            if (qdiscs.isEmpty()) {
                UnsupportedBadge(
                    reason = "Kernel tidak mengekspos node /proc/sys/net/core/default_qdisc."
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    qdiscs.chunked(2).forEach { rowQdiscs ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowQdiscs.forEach { q ->
                                val selected = q.equals(currentQdisc, ignoreCase = true)
                                Surface(
                                    onClick = { viewModel.setNetworkQdisc(q) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                                    border = BorderStroke(if (selected) 1.dp else 0.8.dp, if (selected) primary.copy(alpha = 0.50f) else BorderSubtle),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                        Text(
                                            text = q,
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) primary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowQdiscs.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            LynxSectionDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LynxSectionHeader(
                    title = "Memori & Jalur Koneksi Lanjutan",
                    subtitle = "Pemerataan beban prosesor, kapasitas buffer & prioritas koneksi",
                    accentColor = primary,
                    modifier = Modifier.weight(1f)
                )
                if (engine.ramTierLabel.isNotBlank()) {
                    NetworkNeutralBadge(engine.ramTierLabel)
                }
            }

            LynxSwitch(
                label = "Pemerataan Beban Jaringan CPU",
                subLabel = "Sebarkan pemrosesan paket data ke seluruh inti prosesor agar lebih lancar",
                checked = state.network.fqCodelEnabled,
                onCheckedChange = { viewModel.setFqCodelEnabled(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            val bufDesc = if (engine.effectiveRmemMaxMb > 0f) {
                "Sesuaikan kapasitas tampung data otomatis (saat ini ${"%.0f".format(Locale.US, engine.effectiveRmemMaxMb)} MB)"
            } else {
                "Sesuaikan kapasitas memori transfer data otomatis mengikuti ukuran RAM"
            }
            LynxSwitch(
                label = "Optimasi Buffer Memori Jaringan",
                subLabel = bufDesc,
                checked = state.network.tcpBuffers16m,
                onCheckedChange = { viewModel.setTcpBuffers16m(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

            LynxSwitch(
                label = "Percepat Koneksi Awal (Fast Open)",
                subLabel = "Kurangi jeda saat pertama membuka web, aplikasi, atau berpindah server",
                checked = state.network.tcpFastOpen,
                onCheckedChange = { viewModel.setTcpFastOpen(it) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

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
    val primary = MaterialTheme.colorScheme.primary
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
            val isDot = uiState.privateDnsMode == "hostname"
            val isAuto = uiState.privateDnsMode == "opportunistic"
            when {
                isDot -> LynxCapabilityBadge("🔒 TLS AKTIF", SemanticSafe)
                isAuto -> LynxCapabilityBadge("⚡ OTOMATIS", primary)
                else -> NetworkNeutralBadge("○ ISP/OFF")
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            // Active status summary box
            val activeRtt = if (uiState.privateDnsMode == "hostname" && uiState.privateDnsSpecifier.isNotBlank()) {
                uiState.dnsLatencyMs[uiState.privateDnsSpecifier]
            } else null

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when (uiState.privateDnsMode) {
                                "hostname" -> activeCatalogItem?.name ?: "Custom Private DNS"
                                "opportunistic" -> "Mode Otomatis (Opportunistic)"
                                else -> "Nonaktif (DNS Bawaan ISP / DHCP)"
                            },
                            color = TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (uiState.privateDnsMode) {
                                "hostname" -> uiState.privateDnsSpecifier.ifBlank { "Hostname Kosong" }
                                "opportunistic" -> "Enkripsi DoT aktif otomatis bila server mendukung"
                                else -> "Menggunakan resolver standar Wi-Fi atau operator"
                            },
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = if (uiState.privateDnsMode == "hostname") FontFamily.Monospace else FontFamily.Default,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (activeRtt != null) {
                        val txt = if (activeRtt > 0f) "${"%.0f".format(Locale.US, activeRtt)} ms" else "Timeout"
                        val clr = if (activeRtt > 0f && activeRtt <= 45f) SemanticSafe else if (activeRtt > 0f) SemanticWarn else SemanticDanger
                        LynxCapabilityBadge(txt, clr)
                    }
                }
            }

            // 2 System mode chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "off" to "Off (Bawaan ISP)",
                    "opportunistic" to "Otomatis"
                ).forEach { (modeKey, modeLabel) ->
                    val selected = uiState.privateDnsMode == modeKey
                    Surface(
                        onClick = { viewModel.setPrivateDns(modeKey, "") },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                        border = BorderStroke(if (selected) 1.dp else 0.8.dp, if (selected) primary.copy(alpha = 0.50f) else BorderSubtle),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            Text(
                                text = modeLabel,
                                color = if (selected) primary else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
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
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                        border = BorderStroke(if (selected) 1.dp else 0.8.dp, if (selected) primary.copy(alpha = 0.50f) else BorderSubtle),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                            Text(
                                text = shortLabel,
                                color = if (selected) primary else TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = { showDnsCatalogSheet = true },
                shape = RoundedCornerShape(12.dp),
                color = primary.copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Dns, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Buka Katalog DNS (${PRIVATE_DNS_CATALOG.size} Server) & Custom",
                            color = primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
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
    val primary = MaterialTheme.colorScheme.primary
    val isPortLocked = uiState.adbKeepAliveEnabled && uiState.isAdbListening
    val isPortRestoring = uiState.adbKeepAliveEnabled && !uiState.isAdbListening
    val badgeText = when {
        isPortLocked -> "● LOCKED :${uiState.adbPort}"
        isPortRestoring -> "⚡ PULIHKAN :${uiState.adbPort}"
        else -> "○ STANDBY"
    }

    LynxCard(
        title = "Kunci Koneksi ADB Nirkabel",
        subtitle = "Jaga sambungan ADB Wi-Fi tetap aktif meski layar ponsel mati",
        icon = Icons.Default.Terminal,
        accentColor = primary,
        action = {
            when {
                isPortLocked -> LynxCapabilityBadge(text = badgeText, color = SemanticSafe)
                isPortRestoring -> LynxCapabilityBadge(text = badgeText, color = SemanticWarn)
                else -> NetworkNeutralBadge(text = badgeText)
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = BorderSubtle, thickness = 0.7.dp)

            LynxSwitch(
                label = "Pertahankan ADB Saat Layar Mati",
                subLabel = "Pulihkan otomatis jika sistem Android memutus port ADB saat ponsel terkunci",
                checked = uiState.adbKeepAliveEnabled,
                onCheckedChange = { viewModel.setAdbKeepAlive(it) }
            )

            LynxSectionDivider()

            LynxSectionHeader(
                title = "Pilihan Port ADB (1024 – 65535)",
                subtitle = "Pilih port standar atau masukkan nomor port khusus",
                accentColor = primary
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5555 to "5555 (Default)", 5556 to "5556", 8888 to "8888").forEach { (presetPort, label) ->
                    val isSelected = uiState.adbPort == presetPort
                    Surface(
                        onClick = { viewModel.applyAdbCustomPort(presetPort.toString()) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                        border = BorderStroke(if (isSelected) 1.dp else 0.8.dp, if (isSelected) primary.copy(alpha = 0.50f) else BorderSubtle),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) primary else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.adbPortInput,
                    onValueChange = { viewModel.setAdbPortInput(it) },
                    singleLine = true,
                    placeholder = { Text("Contoh: 5555", color = TextSecondary, fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primary,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = BgDeepOled,
                        unfocusedContainerColor = BgDeepOled
                    )
                )

                Button(
                    onClick = { viewModel.applyAdbCustomPort(uiState.adbPortInput) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary.copy(alpha = 0.12f),
                        contentColor = primary
                    ),
                    border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kunci Port", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (uiState.adbKeepAliveEnabled) {
                val ip = remember(uiState.adbStatus) {
                    val regex = """"ip_address":"([^"]+)"""".toRegex()
                    regex.find(uiState.adbStatus)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: ""
                }
                if (ip.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "adb connect $ip:${uiState.adbPort}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primary
                            )
                            Text(
                                text = if (uiState.isAdbListening) "Tersambung" else "Memulihkan...",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (uiState.isAdbListening) SemanticSafe else SemanticWarn
                            )
                        }
                    }
                }
            }
        }
    }
}
