package com.noir.lynx.feature.hud.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * EngineTabRow — Focused 2-tab segmented switcher for Overlay Game:
 * - Tab 0: Monitor OSD (live preview + Preset, Metrik, Kolom, Tampilan, Posisi)
 * - Tab 1: Bilah tepi (edge handle drag preview, L/R dock, notch/status-bar bypass)
 * Perekam layar & Jendela apung live inside Ekstensi Game.
 */
@Composable
fun EngineTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem(label = "Monitor OSD", icon = Icons.Rounded.Speed),
        LynxTabItem(label = "Bilah tepi", icon = Icons.AutoMirrored.Rounded.ViewSidebar)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab.coerceIn(0, 1),
        onSelect = onSelectTab,
        modifier = modifier,
        accentColor = MaterialTheme.colorScheme.primary
    )
}
