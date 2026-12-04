package com.noir.lynx.feature.gpu.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * GpuDisplayTabRow — Unified MD3 Segmented Tab Pill Row for GPU & Display Subscreen.
 */
@Composable
fun GpuDisplayTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember {
        listOf(
            LynxTabItem(label = "GPU", icon = Icons.Default.SportsEsports),
            LynxTabItem(label = "Layar", icon = Icons.Default.Smartphone),
            LynxTabItem(label = "Lab", icon = Icons.Default.Analytics),
            LynxTabItem(label = "Info", icon = Icons.Default.Memory)
        )
    }
    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}
