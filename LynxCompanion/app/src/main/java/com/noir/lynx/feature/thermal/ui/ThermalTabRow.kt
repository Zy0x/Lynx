package com.noir.lynx.feature.thermal.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * ThermalTabRow — Segmented Tab Row for Thermal & Anti-Throttling Subscreen.
 * Delegates directly to [LynxSegmentedTabRow] for unified MD3 height (>= 48dp),
 * surface hierarchy, and primary theme accent.
 */
@Composable
fun ThermalTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem(label = "Mode & Proteksi", icon = Icons.Default.Shield),
        LynxTabItem(label = "Vendor & Sensor", icon = Icons.Default.Thermostat)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier,
        accentColor = MaterialTheme.colorScheme.primary
    )
}
