package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.addins.HudGameNetwork
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun HudNetworkPage(onProbeNetwork: suspend () -> HudNetworkSample) {
    val scope = rememberCoroutineScope()
    val runtime = HudGamingAddins.current
    var liveNetwork by remember(runtime) { mutableStateOf(runtime?.network() ?: HudGameNetwork()) }
    LaunchedEffect(runtime) {
        if (runtime == null) return@LaunchedEffect
        while (true) {
            delay(1000)
            liveNetwork = runtime.network()
        }
    }
    var networkSample by remember { mutableStateOf<HudNetworkSample?>(null) }
    var networkBusy by remember { mutableStateOf(false) }
    val score = networkSample?.score ?: 0
    val scoreBadge = if (networkSample != null) {
        hudString(R.string.hud_net_score, score)
    } else {
        hudString(R.string.hud_network_manual_test)
    }
    val scoreColor = when {
        networkSample == null -> HudBlue
        score >= 75 -> HudCyan
        score >= 45 -> HudOrange
        else -> HudRed
    }

    // Unified single-screen Network cockpit: live status + TCP 443 probe + tuning toggles without 3 subtabs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudSection(
            title = hudString(R.string.hud_lab_network_title),
            badge = scoreBadge,
            accentColor = scoreColor,
            info = hudString(R.string.hud_lab_network_desc)
        ) {
            HudGameNetworkControls(showSettings = false, externalNetwork = liveNetwork)
            HudStatGrid(
                listOf(
                    "TCP 443" to (networkSample?.avgMs?.let { "${it.roundToInt()} ms" } ?: "—"),
                    hudString(R.string.hud_net_jitter) to (networkSample?.jitterMs?.let { "${String.format(Locale.US, "%.1f", it)} ms" } ?: "—"),
                    hudString(R.string.hud_net_loss) to (networkSample?.let { "${it.lossPct}%" } ?: "—")
                )
            )
            HudAction(
                label = hudString(if (networkBusy) R.string.hud_cap_checking else R.string.hud_retest),
                enabled = !networkBusy,
                onClick = {
                    if (!networkBusy) scope.launch {
                        networkBusy = true
                        networkSample = runCatching { onProbeNetwork() }.getOrNull()
                        networkBusy = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Mengukur waktu koneksi TCP port 443 (bukan ICMP ping).",
                fontSize = 10.sp,
                color = HudMuted
            )
        }

        HudSection(
            title = "Optimasi Koneksi",
            accentColor = HudCyan
        ) {
            HudGameNetworkControls(
                showSettings = true,
                showDualStatus = false,
                externalNetwork = liveNetwork
            )
        }
    }
}
