package com.noir.lynx.feature.battery
import com.noir.lynx.ui.*

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.noir.lynx.feature.battery.ui.TuningChargingCategory
import com.noir.lynx.feature.battery.ui.dialogs.BatteryDetailBottomSheet
import com.noir.lynx.feature.battery.ui.dialogs.CustomCurrentLimitDialog
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.ui.LynxViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChargingScreenLifecycle(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val state = uiState.state
    val battDetails = uiState.batteryDetails
    val lifecycleOwner = LocalLifecycleOwner.current
    SideEffect {
        viewModel.updateBatteryInformationScreenVisibility(uiState.batterySubTab == 1)
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.isBatteryScreenActive = true
            try {
                viewModel.refreshChargingCapabilities(forceRefresh = false)
                viewModel.refreshBatteryDetails(forceDeepStats = true)
                while (isActive) {
                    delay(2000L)
                    viewModel.refreshBatteryDetails(forceDeepStats = false)
                }
            } finally {
                viewModel.updateBatteryInformationScreenVisibility(false)
                viewModel.isBatteryScreenActive = false
            }
        }
    }

    // Custom Current Limit Dialog
    if (uiState.isCustomCurrentDialogOpen) {
        val currentCustomMa = com.noir.lynx.feature.battery.model
            .resolveChargingUiSummary(state.charging, battDetails)
            .effectiveCustomMa
        CustomCurrentLimitDialog(
            currentLimitMa = currentCustomMa,
            onConfirm = { viewModel.setCustomCurrentLimit(it) },
            onDismiss = { viewModel.closeCustomCurrentDialog() }
        )
    }

    // Deep Telemetry Modal Bottom Sheet
    if (uiState.isBatteryDetailSheetOpen && battDetails != null) {
        BatteryDetailBottomSheet(
            battDetails = battDetails,
            onDismiss = { viewModel.closeBatteryDetailSheet() }
        )
    }
}

@Composable
fun BatteryRoute(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    TuningChargingCategory(
        uiState = uiState,
        viewModel = viewModel,
        modifier = modifier,
        manageLifecycle = true
    )
}
