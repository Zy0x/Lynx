package com.noir.lynx.feature.gpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.GpuSiliconInfo
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.controls.LynxSwitch

/**
 * Modular controls for Qualcomm Adreno & MediaTek Deep Silicon features:
 * Preemption Granularity, PwrLevel Floor & Ceiling, Power Collapse, LLC, and Wake Nice.
 */

@Composable
fun PreemptionLevelSelector(
    preemptLevel: Int,
    isSupported: Boolean = true,
    onSetPreemptLevel: (Int) -> Unit
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hardware Preemption Granularity",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "Interupsi rendering grafis kernel Linux KGSL",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = primaryAccent.copy(alpha = 0.15f),
                border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.4f))
            ) {
                Text(
                    text = when (preemptLevel) {
                        0 -> "Off"
                        1 -> "Cmd Buffer"
                        2 -> "Drawcall"
                        else -> "Lvl $preemptLevel"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryAccent,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                0 to "0 • Off",
                1 to "1 • Cmd Buffer",
                2 to "2 • Drawcall"
            ).forEach { (lvl, label) ->
                val isSelected = preemptLevel == lvl
                Surface(
                    onClick = {
                        if (isSupported) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSetPreemptLevel(lvl)
                        }
                    },
                    enabled = isSupported,
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) primaryAccent.copy(alpha = 0.22f) else BgElevated,
                    border = BorderStroke(1.dp, if (isSelected) primaryAccent else BorderGlass),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) primaryAccent else TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PwrLevelFloorCeilingRow(
    minPwrLevel: Int,
    maxPwrLevel: Int,
    numPwrLevels: Int = 0,
    onOpenMinPwrDialog: () -> Unit,
    onOpenMaxPwrDialog: () -> Unit
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ambang Batas Power Level (Min & Max)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "Batas bawah (Min) cegah underclock, batas atas (Max) batasi clock puncak",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            if (numPwrLevels > 0) {
                Text(
                    text = "Total $numPwrLevels Level",
                    fontSize = 11.sp,
                    color = TextTertiary,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Max PwrLevel (Ceiling / Batas Atas)
            Surface(
                onClick = onOpenMaxPwrDialog,
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(1.dp, AccentOrange.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Batas Atas (Max)", fontSize = 11.sp, color = TextSecondary)
                        Text("Level $maxPwrLevel", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = AccentOrange)
                    }
                    Icon(Icons.Default.Tune, contentDescription = null, tint = AccentOrange, modifier = Modifier.size(16.dp))
                }
            }

            // Min PwrLevel (Floor / Batas Bawah)
            Surface(
                onClick = onOpenMinPwrDialog,
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Batas Bawah (Min)", fontSize = 11.sp, color = TextSecondary)
                        Text("Level $minPwrLevel", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = primaryAccent)
                    }
                    Icon(Icons.Default.Tune, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun SiliconSleepAndRegistersSection(
    silicon: GpuSiliconInfo,
    onSetSptpPc: (Boolean) -> Unit,
    onSetSkipSaveRestore: (Boolean) -> Unit,
    onSetWakeNice: (Int) -> Unit,
    onSetGpuLlcSlice: (Boolean) -> Unit,
    onOpenWakeNiceDialog: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // SPTP Power Collapse
        LynxSwitch(
            label = "SPTP Power Collapse (Sub-Pipeline ALU)",
            subLabel = if (silicon.sptpPcEnabled) "ON: Efisiensi sub-pipeline ALU saat idle" else "Nonaktif: Mengurangi jeda bangun shader (daya lebih tinggi)",
            checked = silicon.sptpPcEnabled,
            onCheckedChange = onSetSptpPc
        )

        HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

        // Skip Save / Restore
        LynxSwitch(
            label = "Skip Register Save / Restore",
            subLabel = if (silicon.skipSaveRestore) "ON: Pangkas 2-4ms frame spike saat transisi idle cepat" else "OFF: Prosedur standar register save/restore",
            checked = silicon.skipSaveRestore,
            onCheckedChange = onSetSkipSaveRestore
        )

        HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

        // GPU LLC Cache Slicing
        LynxSwitch(
            label = "GPU System LLC Cache Slicing",
            subLabel = if (silicon.gpuLlcSliceEnabled) "ON: Alokasikan dedicated System Cache (LLC), hemat daya DRAM" else "OFF: System Cache bersama CPU/DSP",
            checked = silicon.gpuLlcSliceEnabled,
            onCheckedChange = onSetGpuLlcSlice
        )

        HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), thickness = 0.7.dp)

        // Wake Nice Priority
        val primaryAccent = MaterialTheme.colorScheme.primary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Prioritas kgsl_worker (Wake Nice)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text(
                    text = "Prioritas scheduling thread kernel GPU (-20 tertinggi s/d 19)",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            Surface(
                onClick = onOpenWakeNiceDialog,
                shape = RoundedCornerShape(8.dp),
                color = BgElevated,
                border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.6f)),
                modifier = Modifier.padding(start = 8.dp).heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(15.dp))
                    Text(
                        text = "${silicon.wakeNice}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryAccent
                    )
                }
            }
        }
    }
}

@Composable
fun SiliconImpactAccordion() {
    var showImpactDetails by remember { mutableStateOf(false) }
    val primaryAccent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showImpactDetails = !showImpactDetails }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Dampak & Analisis Risiko Silikon",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (showImpactDetails) "Tutup" else "Lihat Detail",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryAccent
                    )
                    Icon(
                        imageVector = if (showImpactDetails) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (showImpactDetails) {
                Spacer(modifier = Modifier.height(10.dp))
                ImpactDetailItem(
                    title = "Preemption Granularity (Level 2 Drawcall)",
                    pro = "Penyusupan drawcall instan tanpa menunggu command buffer selesai, frame time lebih rata.",
                    con = "Menambah sedikit interrupt overhead pada GPU kelas entry jika game sangat ringan."
                )
                Spacer(modifier = Modifier.height(8.dp))
                ImpactDetailItem(
                    title = "SPTP PC & Skip Save/Restore",
                    pro = "Menghilangkan jeda bangun GPU (wake latency), rendering frame pertama langsung instan.",
                    con = "Konsumsi daya idle sedikit meningkat saat layar menyala tanpa interaksi grafis."
                )
                Spacer(modifier = Modifier.height(8.dp))
                ImpactDetailItem(
                    title = "Power Level Floor (Batas Bawah Clock)",
                    pro = "Mencegah GPU drop ke frekuensi terendah saat scene game dinamis.",
                    con = "Suhu perangkat dapat meningkat jika digunakan tanpa pendingin eksternal pada iklim panas."
                )
            }
        }
    }
}

@Composable
private fun ImpactDetailItem(
    title: String,
    pro: String,
    con: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgHeroSurface, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text("• Keuntungan: $pro", fontSize = 11.sp, color = AccentGreen, lineHeight = 15.sp)
        Text("• Perhatian: $con", fontSize = 11.sp, color = AccentOrange, lineHeight = 15.sp)
    }
}

@Composable
fun SiliconCustomDialogs(
    silicon: GpuSiliconInfo?,
    showWakeNiceDialog: Boolean,
    showMinPwrDialog: Boolean,
    showMaxPwrDialog: Boolean,
    onSetWakeNice: (Int) -> Unit,
    onSetMinPwrLevel: (Int) -> Unit,
    onSetAdrenoPwrLevel: (Int) -> Unit,
    onDismissWakeNice: () -> Unit,
    onDismissMinPwr: () -> Unit,
    onDismissMaxPwr: () -> Unit
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    if (showWakeNiceDialog && silicon != null) {
        GpuCustomNumberDialog(
            title = "GPU Wake Nice Priority",
            description = "Prioritas scheduling thread kernel kgsl_worker (-20 tertinggi s/d 19 terendah).",
            currentValue = silicon.wakeNice.coerceIn(-20, 19),
            unit = "",
            minVal = -20,
            maxVal = 19,
            step = 1,
            accentColor = primaryAccent,
            onConfirm = { newVal ->
                onSetWakeNice(newVal)
                onDismissWakeNice()
            },
            onDismiss = onDismissWakeNice
        )
    }

    if (showMinPwrDialog && silicon != null) {
        val maxLevel = if (silicon.numPwrLevels > 0) silicon.numPwrLevels - 1 else 10
        GpuCustomNumberDialog(
            title = "Batas Bawah Power Level (Min)",
            description = "Batas bawah power level agar GPU tidak downclock berlebih saat beban dinamis (0 = Frekuensi Puncak, $maxLevel = Idle Efisien).",
            currentValue = silicon.minPwrLevel.coerceIn(0, maxLevel),
            unit = "Lvl",
            minVal = 0,
            maxVal = maxLevel,
            step = 1,
            accentColor = primaryAccent,
            onConfirm = { newVal ->
                onSetMinPwrLevel(newVal)
                onDismissMinPwr()
            },
            onDismiss = onDismissMinPwr
        )
    }

    if (showMaxPwrDialog && silicon != null) {
        val maxLevel = if (silicon.numPwrLevels > 0) silicon.numPwrLevels - 1 else 10
        GpuCustomNumberDialog(
            title = "Batas Atas Power Level (Max)",
            description = "Batas atas power level untuk membatasi frekuensi maksimal GPU (0 = Frekuensi Puncak, $maxLevel = Idle Efisien).",
            currentValue = silicon.maxPwrLevel.coerceIn(0, maxLevel),
            unit = "Lvl",
            minVal = 0,
            maxVal = maxLevel,
            step = 1,
            accentColor = AccentOrange,
            onConfirm = { newVal ->
                onSetAdrenoPwrLevel(newVal)
                onDismissMaxPwr()
            },
            onDismiss = onDismissMaxPwr
        )
    }
}

