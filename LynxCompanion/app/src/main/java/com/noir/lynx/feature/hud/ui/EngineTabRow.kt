package com.noir.lynx.feature.hud.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * EngineTabRow — Segmented Tab Row for Lynx Engine Subscreen.
 * Delegates to [LynxSegmentedTabRow] for unified MD3 styling, >= 48dp targets,
 * and automatic scrollable handling on compact viewports.
 */
@Composable
fun EngineTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem(label = "Gaya", icon = Icons.Default.Tune),
        LynxTabItem(label = "Metrik", icon = Icons.Default.Speed),
        LynxTabItem(label = "Jendela", icon = Icons.Default.PictureInPicture),
        LynxTabItem(label = "Perekam", icon = Icons.Default.Videocam),
        LynxTabItem(label = "Add-on", icon = Icons.Default.Extension)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier,
        accentColor = MaterialTheme.colorScheme.primary
    )
}
