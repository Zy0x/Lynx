package com.noir.lynx.feature.network.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * NetworkTabRow — Dedicated 3-tab Material Design 3 bar for Wi-Fi & Network Engine:
 * 0: Monitor & Radio (Live Telemetry + 1-Tap Presets + HAL & Hardware Driver)
 * 1: Kernel & TCP (TCP Congestion + Qdisc + Multi-Queue RPS + RAM Socket Buffers + IPv4 Guard)
 * 2: DNS & Utilitas (Private DNS DoT Summary + Catalog Sheet + Wireless ADB Port Lock)
 */
@Composable
fun NetworkTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem("Monitor", Icons.Default.Wifi),
        LynxTabItem("Kernel & TCP", Icons.Default.NetworkCheck),
        LynxTabItem("DNS & ADB", Icons.Default.Dns)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}
