package com.noir.lynx.feature.memory.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem

/**
 * MemoryStorageTabRow — 3-segment Material Design 3 TabRow delegating to LynxSegmentedTabRow.
 * Segments Memory & Storage cleanly by domain:
 * 0: RAM & ZRAM (Hero + ZRAM + Quick VM & Swappiness)
 * 1: VM & Entropi (VM Summary + Progressive Writeback/KSM + LMK + Entropy + PSI)
 * 2: Penyimpanan (Volume Media, Integrasi MountX, Tuning Induk Kelompok Blok & Inspektor Lanjutan)
 */
@Composable
fun MemoryStorageTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem("RAM & ZRAM", Icons.Default.Memory),
        LynxTabItem("VM & Entropi", Icons.Default.Tune),
        LynxTabItem("Penyimpanan", Icons.Default.Storage)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}
