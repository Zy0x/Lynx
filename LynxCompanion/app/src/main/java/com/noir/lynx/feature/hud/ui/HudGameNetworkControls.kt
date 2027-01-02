package com.noir.lynx.feature.hud.ui

import android.net.TrafficStats
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.addins.*
import com.noir.lynx.core.locale.LynxText as Text
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun HudGameNetworkControls(
    showSettings: Boolean = true,
    showDualStatus: Boolean = true,
    externalNetwork: HudGameNetwork? = null
) {
    val runtime = HudGamingAddins.current ?: return
    val boost by runtime.wifiBoost.collectAsState()
    val wifiLockReasons by runtime.wifiLockReasons.collectAsState()
    val turboEnabled by runtime.networkTurbo.turboEnabled.collectAsState()
    val cellularStandby by runtime.networkTurbo.cellularStandby.collectAsState()
    val tcpTuning by runtime.networkTurbo.tcpTuning.collectAsState()
    val qos by runtime.qos.state.collectAsState()
    val pkg by runtime.magic.foreground.collectAsState()
    val useExternal = externalNetwork != null
    var polledNetwork by remember(runtime, useExternal) {
        mutableStateOf(if (useExternal) HudGameNetwork() else runtime.network())
    }
    var speed by remember(runtime) { mutableStateOf<String?>(null) }

    LaunchedEffect(runtime, showSettings, useExternal) {
        if (useExternal && showSettings) return@LaunchedEffect
        var previous = if (!showSettings) TrafficStats.getTotalRxBytes() else -1L
        var at = if (!showSettings) SystemClock.elapsedRealtime() else 0L
        while (true) {
            delay(1000)
            if (!useExternal) {
                polledNetwork = runtime.network()
            }
            if (!showSettings) {
                val now = TrafficStats.getTotalRxBytes()
                val time = SystemClock.elapsedRealtime()
                speed = if (previous >= 0 && now >= previous && time > at) {
                    String.format(Locale.US, "%.2f Mbps", (now - previous) * .008 / (time - at))
                } else null
                previous = now
                at = time
            }
        }
    }
    val network = externalNetwork ?: polledNetwork

    if (!showSettings) {
        Text(hudString(R.string.hud_game_network_status,
            if (network.transport == "Mobile") hudString(R.string.hud_network_mobile) else network.transport,
            hudString(if (network.validated) R.string.hud_network_validated else R.string.hud_network_unvalidated)), fontSize = 12.sp, color = HudBlue)
        Text(hudString(R.string.hud_network_throughput, speed ?: "—"), fontSize = 12.sp, color = HudMuted)

        if (showDualStatus) {
            Text(hudString(R.string.hud_network_dual,
                hudString(if (network.wifi) R.string.hud_active else R.string.hud_addin_inactive),
                hudString(if (network.cellular) R.string.hud_active else R.string.hud_addin_inactive)), fontSize = 12.sp, color = HudMuted)
        }
    } else {
        // Dual-Channel Network Turbo Switches
        AddinToggle(
            label = hudString(R.string.hud_net_turbo_toggle),
            checked = turboEnabled,
            info = hudString(R.string.hud_net_turbo_desc),
            onChange = runtime.networkTurbo::setTurboEnabled
        )

        if (turboEnabled) {
            AddinToggle(
                label = hudString(R.string.hud_net_turbo_cellular),
                checked = cellularStandby,
                info = hudString(R.string.hud_network_cellular_help),
                onChange = runtime.networkTurbo::setCellularStandby
            )
            AddinToggle(
                label = hudString(R.string.hud_net_turbo_tcp),
                checked = tcpTuning,
                info = hudString(R.string.hud_network_tcp_help),
                onChange = runtime.networkTurbo::setTcpTuning
            )
        }

        val heldByTurboOnly = !boost && wifiLockReasons.contains(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_TURBO)
        val wifiLabel = if (heldByTurboOnly) {
            "${hudString(R.string.hud_wifi_latency)} (aktif via Turbo)"
        } else {
            hudString(R.string.hud_wifi_latency)
        }
        val wifiNote = if (heldByTurboOnly) {
            "WifiLock latensi rendah tunggal sedang ditahan oleh Mode Turbo. Matikan Turbo untuk melepas lock sepenuhnya."
        } else {
            "${hudString(R.string.hud_wifi_latency_note)} Berbagi satu WifiLock dengan Mode Turbo."
        }
        AddinToggle(
            label = wifiLabel,
            checked = boost,
            enabled = Build.VERSION.SDK_INT >= 29 && (network.wifi || boost),
            info = wifiNote,
            onChange = runtime::setWifiBoost
        )

        if (showDualStatus) {
            Text(hudString(R.string.hud_network_dual,
                hudString(if (network.wifi) R.string.hud_active else R.string.hud_addin_inactive),
                hudString(if (network.cellular) R.string.hud_active else R.string.hud_addin_inactive)), fontSize = 12.sp, color = HudMuted)
        }

        val qosNote = if (qos.capability == com.noir.lynx.feature.hud.data.HudCapability.READY) {
            hudString(R.string.hud_network_qos_note)
        } else {
            "Kernel tidak mendukung target iptables DSCP (/proc/net/ip_tables_targets)."
        }
        AddinToggle(
            label = hudString(R.string.hud_network_qos),
            checked = qos.enabled,
            enabled = !qos.busy && qos.capability == com.noir.lynx.feature.hud.data.HudCapability.READY && validMagicPackage(pkg),
            info = qosNote,
            onChange = runtime::setGameQos
        )
    }
}
