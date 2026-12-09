package com.noir.lynx.feature.battery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxSectionHeader
import com.noir.lynx.feature.battery.ChargingScreenLifecycle
import com.noir.lynx.ui.LynxViewModel

@Composable
fun TuningChargingCategory(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier,
    manageLifecycle: Boolean = true
) {
    if (manageLifecycle) {
        ChargingScreenLifecycle(uiState, viewModel)
    }

    val selectedTab = uiState.batterySubTab

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (selectedTab == 0) {
            ChargingLiveTelemetryHeroCard(uiState)
            LynxSectionHeader(
                title = "Pilih Mode Pengisian",
                subtitle = "Regulasi arus charger dari hemat suhu hingga kecepatan puncak",
                badgeText = null,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            FastChargingControlCard(uiState, viewModel)
            LynxSectionHeader(
                title = "Proteksi & Isolasi Pengisian",
                subtitle = "Bypass motherboard, Auto-Cut persentase & penjaga suhu",
                badgeText = null,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            BatteryProtectionCard(uiState, viewModel)
        } else {
            BatteryInformationContent(uiState, viewModel)
        }
    }
}
