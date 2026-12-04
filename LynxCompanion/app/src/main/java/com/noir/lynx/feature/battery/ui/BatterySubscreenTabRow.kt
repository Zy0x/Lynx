package com.noir.lynx.feature.battery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.card.LynxSectionHeader
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.theme.BgElevated
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextSecondary

/**
 * BatterySectionHeader — Compatibility delegate to [LynxSectionHeader] for external pager callers.
 */
@Composable
fun BatterySectionHeader(
    title: String,
    subtitle: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LynxSectionHeader(
            title = title,
            subtitle = subtitle,
            badgeText = null,
            accentColor = accentColor,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderSubtle)
            ) {
                Text(
                    text = badge,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
    }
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
