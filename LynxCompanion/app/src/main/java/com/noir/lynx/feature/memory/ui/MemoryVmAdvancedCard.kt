package com.noir.lynx.feature.memory.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxNumericPresetRow
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.setDirtyBackgroundRatio
import com.noir.lynx.ui.setDirtyExpireCentisecs
import com.noir.lynx.ui.setDirtyRatio
import com.noir.lynx.ui.setDirtyWritebackCentisecs
import com.noir.lynx.ui.setKsmEnabled
import com.noir.lynx.ui.setKsmTunables
import com.noir.lynx.ui.setMglruEnabled
import com.noir.lynx.ui.setMglruMinTtlMs
import com.noir.lynx.ui.setPageCluster
import com.noir.lynx.ui.setVfsCachePressure
import java.util.Locale

/**
 * MemoryVmAdvancedCard — Sub-tab 1 (VM & Entropi).
 * Zero duplicate summary tiles: surfaces core VM controls (VFS Cache, MGLRU status/TTL, Page-Cluster)
 * cleanly up front, groups disk writeback parameters inside one compact expandable accordion,
 * and shows KSM/UKSM strictly when supported by the running kernel.
 */
@Composable
fun MemoryVmAdvancedCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val vm = uiState.vmAdvanced
    val ksm = uiState.ksmStats
    var isWritebackExpanded by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary

    LynxCard(
        title = "Virtual Memory & Kernel Paging (VM)",
        subtitle = "Pengaturan VFS cache, pelindung aplikasi aktif (MGLRU) & tunda tulis (writeback)",
        icon = Icons.Default.Tune,
        accentColor = primary,
        action = {
            if (vm.mglruSupported) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (vm.mglruEnabled) primary.copy(alpha = 0.12f) else BgElevated,
                    border = BorderStroke(
                        0.8.dp,
                        if (vm.mglruEnabled) primary.copy(alpha = 0.30f) else BorderSubtle
                    )
                ) {
                    Text(
                        text = if (vm.mglruEnabled) "MGLRU AKTIF" else "MGLRU OFF",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (vm.mglruEnabled) primary else TextSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        },
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ── 1. Core Memory Reclaim & Paging Tunables ──
            LynxNumericPresetRow(
                label = "VFS Cache Pressure (Penyimpanan Cache File)",
                subtitle = "Mengatur seberapa lama struktur folder & berkas disimpan di RAM (rendah = buka aplikasi cepat)",
                value = vm.vfsCachePressure,
                displayValue = "${vm.vfsCachePressure}%",
                min = 1,
                max = 500,
                unit = "%",
                dialogHint = "Nilai <100 menahan struktur direktori di RAM agar navigasi file instan; >100 lebih cepat melepas cache.",
                presets = listOf(
                    "25% • Responsif" to 25,
                    "50% • Seimbang" to 50,
                    "100% • Standar" to 100,
                    "150% • Hemat RAM" to 150
                ),
                accentColor = primary,
                onCommitValue = { viewModel.setVfsCachePressure(it) }
            )

            if (vm.mglruSupported) {
                HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                if (vm.mglruWritable) {
                    LynxSwitch(
                        label = "Multi-Gen LRU (MGLRU Page Reclaim)",
                        subLabel = if (vm.mglruEnabled) {
                            "Algoritma pemilah RAM generasi baru aktif — menjaga aplikasi yang sering dipakai agar tidak tertutup"
                        } else {
                            "Nonaktif — memakai pemilah halaman memori standar Linux"
                        },
                        checked = vm.mglruEnabled,
                        onCheckedChange = { enabled -> viewModel.setMglruEnabled(enabled) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)
                }

                LynxNumericPresetRow(
                    label = "MGLRU Min TTL (Waktu Lindung Aplikasi)",
                    subtitle = "Batas waktu minimum halaman aplikasi aktif dilindungi di RAM sebelum boleh dipindah ke ZRAM",
                    value = vm.mglruMinTtlMs,
                    displayValue = "${vm.mglruMinTtlMs} ms",
                    min = 0,
                    max = 5000,
                    unit = "ms",
                    dialogHint = "Melindungi aplikasi yang sedang dipakai agar tidak langsung dipindah ke ZRAM (0–5000 ms).",
                    presets = listOf(
                        "0 ms • Off" to 0,
                        "250 ms • Cepat" to 250,
                        "500 ms • Seimbang" to 500,
                        "1000 ms • Optimal" to 1000,
                        "2000 ms • Kuat" to 2000
                    ),
                    accentColor = primary,
                    onCommitValue = { viewModel.setMglruMinTtlMs(it) }
                )
            }

            if (vm.pageCluster >= 0) {
                HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                val pagesCount = 1 shl vm.pageCluster.coerceIn(0, 10)
                LynxNumericPresetRow(
                    label = "Page-Cluster (Swap Read-Ahead)",
                    subtitle = "Jumlah halaman ZRAM yang dibaca sekaligus (0 = 1 halaman, paling responsif untuk ZRAM di RAM)",
                    value = vm.pageCluster,
                    displayValue = "${vm.pageCluster} ($pagesCount hal)",
                    min = 0,
                    max = 8,
                    unit = "order",
                    dialogTitle = "Atur Page-Cluster (Swap Read-Ahead)",
                    dialogHint = "0 = baca 1 halaman per waktu (paling cepat untuk ZRAM), 3 = baca 8 halaman sekaligus.",
                    presets = listOf(
                        "0 • 1 hal (ZRAM)" to 0,
                        "1 • 2 hal" to 1,
                        "2 • 4 hal" to 2,
                        "3 • 8 hal" to 3
                    ),
                    accentColor = primary,
                    onCommitValue = { viewModel.setPageCluster(it) }
                )
            }

            HorizontalDivider(color = BorderGlass, thickness = 0.6.dp)

            // ── 2. Disk Writeback Collapsible Group (inline live summary inside header) ──
            Surface(
                onClick = { isWritebackExpanded = !isWritebackExpanded },
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(
                    0.8.dp,
                    if (isWritebackExpanded) primary.copy(alpha = 0.45f) else BorderSubtle
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isWritebackExpanded) "Sembunyikan Disk Writeback (Dirty Pages)" else "Disk Writeback & Dirty Pages (Tunda Tulis)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isWritebackExpanded) TextPrimary else TextSecondary
                        )
                        Text(
                            text = "Dirty ${vm.dirtyRatio}% / Bg ${vm.dirtyBackgroundRatio}% • Expire ${formatCentisecs(vm.dirtyExpireCentisecs)} / WB ${formatCentisecs(vm.dirtyWritebackCentisecs)}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (isWritebackExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (isWritebackExpanded) primary else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isWritebackExpanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LynxNumericPresetRow(
                        label = "Dirty Ratio (Batas Maksimal Tunda Tulis)",
                        subtitle = "Persentase maksimal RAM untuk menampung data baru sebelum aplikasi wajib menunggu penyimpanan",
                        value = vm.dirtyRatio,
                        displayValue = "${vm.dirtyRatio}%",
                        min = 1,
                        max = 95,
                        unit = "%",
                        dialogHint = "Batas maksimal data yang ditampung di RAM sebelum ditulis ke penyimpanan internal.",
                        presets = listOf(
                            "10% • Rendah" to 10,
                            "20% • Standar" to 20,
                            "30% • Seimbang" to 30,
                            "40% • Besar" to 40
                        ),
                        accentColor = primary,
                        onCommitValue = { viewModel.setDirtyRatio(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                    LynxNumericPresetRow(
                        label = "Dirty Background Ratio (Batas Tulis Latar)",
                        subtitle = "Persentase RAM saat kernel mulai mencicil tulis data ke penyimpanan di latar belakang",
                        value = vm.dirtyBackgroundRatio,
                        displayValue = "${vm.dirtyBackgroundRatio}%",
                        min = 1,
                        max = 80,
                        unit = "%",
                        dialogHint = "Ambang saat sistem mulai menulis data dari RAM ke penyimpanan tanpa mengganggu aplikasi.",
                        presets = listOf(
                            "5% • Cepat" to 5,
                            "10% • Standar" to 10,
                            "15% • Seimbang" to 15,
                            "20% • Besar" to 20
                        ),
                        accentColor = primary,
                        onCommitValue = { viewModel.setDirtyBackgroundRatio(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                    val expireSec = (vm.dirtyExpireCentisecs / 100).coerceAtLeast(1)
                    LynxNumericPresetRow(
                        label = "Dirty Expire (Batas Usia Data Tunda)",
                        subtitle = "Durasi maksimal data mengantre di RAM sebelum wajib segera ditulis ke penyimpanan",
                        value = expireSec,
                        displayValue = "$expireSec dtk",
                        min = 1,
                        max = 600,
                        unit = "detik",
                        dialogHint = "Waktu maksimal data baru mengantre di RAM sebelum disimpan ke memori internal.",
                        presets = listOf(
                            "10 dtk • Cepat" to 10,
                            "30 dtk • Standar" to 30,
                            "60 dtk • Hemat" to 60,
                            "120 dtk • Santai" to 120
                        ),
                        accentColor = primary,
                        onCommitValue = { viewModel.setDirtyExpireCentisecs(it * 100) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

                    val wbSec = (vm.dirtyWritebackCentisecs / 100).coerceAtLeast(1)
                    LynxNumericPresetRow(
                        label = "Dirty Writeback (Interval Pemeriksaan Tulis)",
                        subtitle = "Seberapa sering thread kernel memeriksa data di RAM yang belum disimpan ke memori internal",
                        value = wbSec,
                        displayValue = "$wbSec dtk",
                        min = 1,
                        max = 300,
                        unit = "detik",
                        dialogHint = "Interval pengecekan tulis latar belakang (nilai lebih besar lebih hemat baterai).",
                        presets = listOf(
                            "3 dtk • Responsif" to 3,
                            "5 dtk • Standar" to 5,
                            "15 dtk • Hemat" to 15,
                            "30 dtk • Santai" to 30
                        ),
                        accentColor = primary,
                        onCommitValue = { viewModel.setDirtyWritebackCentisecs(it * 100) }
                    )
                }
            }

            // ── 3. Conditional KSM (Kernel Samepage Merging) ──
            if (ksm.supported) {
                HorizontalDivider(color = BorderGlass, thickness = 0.6.dp)

                LynxSwitch(
                    label = "Kernel Samepage Merging (KSM)",
                    subLabel = if (ksm.enabled) {
                        String.format(Locale.US, "Aktif • Menggabungkan halaman RAM identik (hemat %.1f MB / %d halaman)", ksm.savedMb, ksm.pagesShared)
                    } else {
                        "Menggabungkan blok data identik di RAM menjadi satu salinan untuk menghemat kapasitas memori"
                    },
                    checked = ksm.enabled,
                    onCheckedChange = { enabled -> viewModel.setKsmEnabled(enabled) }
                )

                AnimatedVisibility(
                    visible = ksm.enabled,
                    enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
                    exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(180))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LynxNumericPresetRow(
                            label = "KSM Pages to Scan (Jumlah Pindai Halaman)",
                            subtitle = "Banyaknya halaman RAM yang dipindai KSM setiap siklus penggabungan",
                            value = ksm.pagesToScan,
                            displayValue = "${ksm.pagesToScan} hal",
                            min = 10,
                            max = 10000,
                            unit = "halaman",
                            dialogHint = "Jumlah halaman yang dipindai KSM setiap siklus pemeriksaan.",
                            presets = listOf(
                                "100 hal • Ringan" to 100,
                                "256 hal • Standar" to 256,
                                "500 hal • Aktif" to 500,
                                "1000 hal • Kuat" to 1000
                            ),
                            accentColor = primary,
                            onCommitValue = { viewModel.setKsmTunables(it, ksm.sleepMs) }
                        )

                        LynxNumericPresetRow(
                            label = "KSM Sleep Interval (Jeda Istirahat Pindai)",
                            subtitle = "Waktu jeda antar pemindaian halaman KSM agar penggunaan CPU tetap hemat",
                            value = ksm.sleepMs,
                            displayValue = "${ksm.sleepMs} ms",
                            min = 5,
                            max = 10000,
                            unit = "ms",
                            dialogHint = "Jeda istirahat KSM antar pemindaian (nilai lebih besar menghemat baterai & CPU).",
                            presets = listOf(
                                "20 ms • Cepat" to 20,
                                "100 ms • Standar" to 100,
                                "250 ms • Hemat" to 250,
                                "500 ms • Santai" to 500
                            ),
                            accentColor = primary,
                            onCommitValue = { viewModel.setKsmTunables(ksm.pagesToScan, it) }
                        )
                    }
                }
            }
        }
    }
}

private fun formatCentisecs(cs: Int): String {
    val safeCs = cs.coerceAtLeast(0)
    return if (safeCs >= 100 && safeCs % 100 == 0) {
        "${safeCs / 100}s"
    } else if (safeCs > 0 && safeCs < 100) {
        String.format(Locale.US, "%.1fs", safeCs / 100f)
    } else {
        "${safeCs / 100}s"
    }
}
