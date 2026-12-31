package com.noir.lynx.feature.network.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.benchmarkDnsLatency
import com.noir.lynx.ui.closeSpeedtestSheet
import com.noir.lynx.ui.openSpeedtestSheet
import com.noir.lynx.ui.probeNetworkLatency
import com.noir.lynx.ui.refreshNetworkEngineAll
import java.util.Locale

/**
 * NetworkTestsSubscreen — Centralized network diagnostic tools inside Halaman Alat:
 * Speedtest & bufferbloat, live RTT/jitter probe, Private DNS latency benchmark,
 * and clear cross-link distinguishing DoT adblock from local /etc/hosts blocking.
 */
@Composable
fun NetworkTestsSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    iconStyle: String,
    onBack: () -> Unit,
    onOpenHostsManager: () -> Unit,
    onOpenNetworkTuning: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id
    val isTonal = iconStyle.equals("tonal", ignoreCase = true)
    val dividerPad = if (isTonal) 66.dp else 54.dp
    val screenBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showDnsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!uiState.isNetworkHydrated) {
            viewModel.refreshNetworkEngineAll(runPing = false)
        }
    }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    val st = uiState.speedtestState
    val netTele = uiState.wifiTelemetry
    val isOnline = netTele.isConnected || netTele.cellularConnected

    val speedSummary = when {
        st.isRunning -> L("Sedang menguji ${(st.progress * 100).toInt()}%", "Testing ${(st.progress * 100).toInt()}%")
        st.hasResult -> "↓ ${"%.1f".format(Locale.US, st.downloadMbps)} · ↑ ${"%.1f".format(Locale.US, st.uploadMbps)} Mbps"
        else -> L("Unduh, unggah, bufferbloat & patokan", "Download, upload, bufferbloat & baseline")
    }
    val pingSummary = when {
        uiState.isProbingNetwork -> L("Menguji latensi & jitter…", "Testing latency & jitter…")
        netTele.hasPingResult && netTele.probeReachable && netTele.gatewayPingMs > 0f ->
            "${"%.1f".format(Locale.US, netTele.gatewayPingMs)} ms"
        netTele.hasPingResult && !netTele.probeReachable -> L("Timeout", "Timed out")
        else -> L("Uji RTT & kestabilan koneksi aktif", "Test RTT & stability on active link")
    }
    val fastestDns = remember(uiState.dnsLatencyMs) {
        uiState.dnsLatencyMs.entries.filter { it.value > 0f }.minByOrNull { it.value }
    }
    val dnsSummary = when {
        uiState.isTestingDns -> L("Menguji semua resolver DNS…", "Benchmarking DNS resolvers…")
        fastestDns != null -> {
            val label = findDnsCatalogEntry(fastestDns.key)?.shortName ?: fastestDns.key
            L("Tercepat: $label (${"%.0f".format(Locale.US, fastestDns.value)} ms)", "Fastest: $label (${"%.0f".format(Locale.US, fastestDns.value)} ms)")
        }
        else -> L("Bandingkan latensi resolver Private DNS", "Compare Private DNS resolver latency")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Uji jaringan & DNS", "Network & DNS tests"),
            subtitle = when {
                netTele.isConnected -> "Wi-Fi · ${netTele.linkSpeedMbps} Mbps"
                netTele.cellularConnected -> netTele.cellularNetworkType.ifBlank { L("Data seluler", "Mobile data") }
                else -> L("Kecepatan, ping & latensi DNS", "Speed, ping & DNS latency")
            },
            onBack = onBack,
            backContentDescription = L("Kembali", "Back"),
            categoryIcon = Icons.Rounded.Speed,
            categoryAccent = cs.primary,
            containerColor = screenBg,
            showDivider = isScrolled
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp + navBottom)
        ) {
            item(key = "grp_tests") {
                SettingsGroupLabel(
                    text = L("Pengujian koneksi", "Connection tests"),
                    modifier = Modifier.padding(top = 6.dp)
                )
                SettingsGroupCard {
                    NetTestRow(
                        title = L("Speedtest & bufferbloat", "Speedtest & bufferbloat"),
                        subtitle = speedSummary,
                        icon = Icons.Rounded.Speed,
                        isTonal = isTonal,
                        trailingText = if (st.bufferbloatGrade.isNotBlank()) st.bufferbloatGrade else null,
                        trailingColor = when (st.bufferbloatGrade) {
                            "A+", "A" -> if (isDark) sem.safe else sem.onSafeContainer
                            "C" -> if (isDark) sem.warn else sem.onWarnContainer
                            else -> cs.onSurfaceVariant
                        },
                        isBusy = st.isRunning,
                        onClick = { viewModel.openSpeedtestSheet() }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    NetTestRow(
                        title = L("Uji ping & jitter", "Ping & jitter probe"),
                        subtitle = pingSummary,
                        icon = Icons.Rounded.NetworkPing,
                        isTonal = isTonal,
                        isBusy = uiState.isProbingNetwork,
                        enabled = !uiState.isProbingNetwork && isOnline,
                        onClick = { viewModel.probeNetworkLatency() }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    NetTestRow(
                        title = L("Benchmark latensi DNS", "DNS latency benchmark"),
                        subtitle = dnsSummary,
                        icon = Icons.Rounded.Dns,
                        isTonal = isTonal,
                        isBusy = uiState.isTestingDns,
                        onClick = {
                            if (!uiState.isTestingDns && uiState.dnsLatencyMs.isEmpty()) {
                                viewModel.benchmarkDnsLatency(PRIVATE_DNS_CATALOG.map { it.hostname }, autoSelectFastest = false)
                            }
                            showDnsSheet = true
                        }
                    )
                }
            }

            item(key = "grp_related") {
                SettingsGroupLabel(L("Pengaturan terkait", "Related controls"))
                SettingsGroupCard {
                    NetTestRow(
                        title = L("Pemblokir domain (/etc/hosts)", "Domain blocker (/etc/hosts)"),
                        subtitle = L(
                            "Blokir iklan lokal — berbeda dari Private DNS (DoT port 853)",
                            "Local hosts filtering — distinct from Private DNS (DoT port 853)"
                        ),
                        icon = Icons.Rounded.Shield,
                        isTonal = isTonal,
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = onOpenHostsManager
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    NetTestRow(
                        title = L("Tuning Wi-Fi, TCP & DNS", "Wi-Fi, TCP & DNS tuning"),
                        subtitle = L("Buka parameter jaringan langsung di Tuning", "Open live network knobs in Tuning"),
                        icon = Icons.Rounded.Dns,
                        isTonal = isTonal,
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = onOpenNetworkTuning
                    )
                }
            }
        }
    }

    if (st.isSheetOpen) {
        NetworkSpeedtestBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { viewModel.closeSpeedtestSheet() }
        )
    }

    if (showDnsSheet) {
        PrivateDnsCatalogBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showDnsSheet = false }
        )
    }
}

@Composable
private fun NetTestRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isTonal: Boolean,
    onClick: () -> Unit,
    trailingText: String? = null,
    trailingColor: androidx.compose.ui.graphics.Color? = null,
    trailingIcon: ImageVector = Icons.Rounded.ChevronRight,
    isBusy: Boolean = false,
    enabled: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isTonal) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(cs.primary.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(19.dp))
            }
        } else {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(21.dp))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.45f),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = cs.primary
            )
        } else if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                color = trailingColor ?: cs.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }

        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
    }
}
