package com.noir.lynx.feature.battery.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.designsystem.card.LynxSectionHeader
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.theme.AccentCyan

/**
 * BatterySectionHeader — Compatibility delegate to [LynxSectionHeader] for external pager callers.
 */
@Composable
fun BatterySectionHeader(
    title: String,
    subtitle: String,
    accentColor: Color = AccentCyan,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    LynxSectionHeader(
        title = title,
        subtitle = subtitle,
        badgeText = badge,
        accentColor = accentColor,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

/**
 * BatterySubscreenTabRow — Segmented Tab Row for Battery & Charging Subscreen.
 * Delegates cleanly to [LynxSegmentedTabRow] (>= 48dp height, MaterialTheme.colorScheme.primary).
 */
@Composable
fun BatterySubscreenTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem(label = stringResource(R.string.battery_tab_charging), icon = Icons.Default.Bolt),
        LynxTabItem(label = stringResource(R.string.battery_tab_information), icon = Icons.Default.BatteryChargingFull)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier,
        accentColor = MaterialTheme.colorScheme.primary
    )
}
