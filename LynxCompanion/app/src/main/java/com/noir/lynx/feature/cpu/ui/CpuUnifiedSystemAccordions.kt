package com.noir.lynx.feature.cpu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.SafeSlider
import com.noir.lynx.designsystem.theme.*

/**
 * Seksi Accordion 1: Penjadwal Tugas & EAS Boost
 */
@Composable
fun CpuSchedulerAccordion(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    schedInfo: SchedulerInfo,
    uclampMin: Float,
    uclampMax: Float,
    onUclampMinChange: (Float) -> Unit,
    onUclampMinChangeFinished: (Float, Float) -> Unit,
    onArchitectureModeChange: (String) -> Unit,
    onTopAppPreferIdleChange: (Boolean) -> Unit,
    onWorkqueuePowerEfficientChange: (Boolean) -> Unit,
    onBigTaskRotationChange: (Boolean) -> Unit = {},
    onCstateAwareChange: (Boolean) -> Unit = {},
    onEnergyAwareChange: (Boolean) -> Unit = {},
    onIowaitBoostChange: (Boolean) -> Unit = {},
    onShowTooltip: (String) -> Unit,
    onResetSection: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val schedRot by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "schedRot")
    val currentVal = uclampMin.toInt().coerceIn(0, 100)
    val (activeZoneIndex, activeColor, activeDescription) = when {
        currentVal <= 15 -> Triple(0, SemanticSafe, "Efisiensi baterai maksimal. Frekuensi naik bertahap sesuai beban aplikasi.")
        currentVal <= 40 -> Triple(1, primaryAccent, "Respons sentuhan instan dan animasi layar halus tanpa membebani daya.")
        currentVal <= 75 -> Triple(2, secondaryAccent, "Frekuensi melonjak cepat saat frame aktif untuk menjaga kestabilan FPS.")
        else -> Triple(3, SemanticDanger, "Kapasitas tugas dipatok tinggi sejak awal agar beban berat tidak mengalami jeda.")
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleExpanded() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Penjadwal Tugas & Respons", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(
                            text = "Boost $currentVal% • ${schedInfo.activeArchitectureMode.ifBlank { "EAS" }.uppercase()}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            val activeNodes = buildList {
                                if (schedInfo.isUclampSupported) add("/proc/sys/kernel/sched_util_clamp_min & /dev/cpuctl/top-app/cpu.uclamp.min")
                                if (schedInfo.isSchedtuneSupported) add("/dev/stune/top-app/schedtune.boost")
                                if (isEmpty()) add("Penjadwal Tugas Kernel Standar")
                            }.joinToString("\n")
                            onShowTooltip(
                                "Node Aktif Terdeteksi:\n$activeNodes\n\n" +
                                    "Menetapkan batas bawah kapasitas tugas aplikasi aktif agar CPU langsung merespons saat layar disentuh tanpa menunggu antrean beban menumpuk."
                            )
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = localizedUiText("Informasi"), tint = TextTertiary, modifier = Modifier.size(18.dp))
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp).rotate(schedRot)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.7.dp)

                    // Architecture Mode Selector
                    if (schedInfo.isModeSwitchSupported || schedInfo.isEasSwitchSupported) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Arsitektur Penjadwalan", fontSize = 11.5.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                            val archModes = buildList {
                                add(Triple("hmp", "HMP", primaryAccent))
                                add(Triple("eas", "EAS", primaryAccent))
                                if (schedInfo.isHybridSupported) add(Triple("hybrid", "Hybrid", primaryAccent))
                            }
                            val currentArch = schedInfo.activeArchitectureMode.lowercase()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                archModes.forEach { (archKey, archLabel, archColor) ->
                                    val isSel = currentArch == archKey
                                    Surface(
                                        onClick = { onArchitectureModeChange(archKey) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) archColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(if (isSel) 0.9.dp else 0.6.dp, if (isSel) archColor.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                                            Text(archLabel, fontSize = 11.5.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, color = if (isSel) archColor else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Boost Slider Control
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Batas Bawah Utilitas Aplikasi Aktif", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                            Text("$currentVal%", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = activeColor)
                        }

                        SafeSlider(
                            value = uclampMin,
                            onValueChange = onUclampMinChange,
                            onValueChangeFinished = { onUclampMinChangeFinished(uclampMin, uclampMax) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = activeColor,
                                activeTrackColor = activeColor,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        ) {
                            Box(Modifier.weight(15f).fillMaxHeight().background(if (activeZoneIndex == 0) SemanticSafe else SemanticSafe.copy(alpha = 0.25f)))
                            Spacer(Modifier.width(2.dp))
                            Box(Modifier.weight(25f).fillMaxHeight().background(if (activeZoneIndex == 1) primaryAccent else primaryAccent.copy(alpha = 0.25f)))
                            Spacer(Modifier.width(2.dp))
                            Box(Modifier.weight(35f).fillMaxHeight().background(if (activeZoneIndex == 2) secondaryAccent else secondaryAccent.copy(alpha = 0.25f)))
                            Spacer(Modifier.width(2.dp))
                            Box(Modifier.weight(25f).fillMaxHeight().background(if (activeZoneIndex == 3) SemanticDanger else SemanticDanger.copy(alpha = 0.25f)))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Hemat", fontSize = 11.sp, color = if (activeZoneIndex == 0) SemanticSafe else TextTertiary)
                            Text("Seimbang", fontSize = 11.sp, color = if (activeZoneIndex == 1) primaryAccent else TextTertiary)
                            Text("Performa", fontSize = 11.sp, color = if (activeZoneIndex == 2) secondaryAccent else TextTertiary)
                            Text("Maksimal", fontSize = 11.sp, color = if (activeZoneIndex == 3) SemanticDanger else TextTertiary)
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(activeColor))
                                Spacer(Modifier.width(8.dp))
                                Text(activeDescription, fontSize = 11.sp, color = TextSecondary, lineHeight = 15.5.sp)
                            }
                        }
                    }

                    // Scheduler Switches (Flattened — no double-nested accordion!)
                    if (schedInfo.isSchedtuneSupported || schedInfo.isEasSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "Prioritaskan Inti Menganggur",
                            subLabel = "Arahkan thread aplikasi aktif ke inti tanpa antrean",
                            checked = schedInfo.topAppPreferIdle,
                            onCheckedChange = onTopAppPreferIdleChange
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                    LynxSwitch(
                        label = "Antrean Kerja Hemat Daya",
                        subLabel = "Kelompokkan proses latar kernel ke inti efisiensi rendah",
                        checked = schedInfo.workqueuePowerEfficient,
                        onCheckedChange = onWorkqueuePowerEfficientChange
                    )

                    if (schedInfo.isBigTaskRotationSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "Rotasi Tugas Berat",
                            subLabel = "Sebar beban thread berat antar inti performa agar suhu merata",
                            checked = schedInfo.schedBigTaskRotation,
                            onCheckedChange = onBigTaskRotationChange
                        )
                    }

                    if (schedInfo.isCstateAwareSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "Bangun Latensi Rendah",
                            subLabel = "Pilih inti dengan tidur dangkal untuk mempercepat respons sentuhan",
                            checked = schedInfo.schedCstateAware,
                            onCheckedChange = onCstateAwareChange
                        )
                    }

                    if (schedInfo.isEasSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "Penjadwal Sadar Energi",
                            subLabel = "Hitung biaya daya saat memilih inti. Matikan untuk performa mentah",
                            checked = schedInfo.schedEnergyAware,
                            onCheckedChange = onEnergyAwareChange
                        )
                    }

                    if (schedInfo.isIowaitBoostSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "Akselerasi Saat Menunggu Storage",
                            subLabel = "Naikkan clock seketika ketika membaca data agar loading lebih cepat",
                            checked = schedInfo.iowaitBoostEnabled,
                            onCheckedChange = onIowaitBoostChange
                        )
                    }

                    if (onResetSection != null) {
                        CpuAccordionResetAction(
                            label = "Reset Penjadwal ke Bawaan",
                            onClick = onResetSection
                        )
                    }
                }
            }
        }
    }
}

/**
 * Seksi Accordion 2: Efisiensi Daya & Istirahat Inti (C-States & Core Parking)
 */
@Composable
fun CpuIdleEfficiencyAccordion(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    cpuIdle: CpuIdleInfo,
    onApplyIdlePreset: (String) -> Unit,
    onSetCoreParkingMode: (String) -> Unit,
    onOpenCStateSheet: () -> Unit,
    onArmPllModeChange: (Boolean) -> Unit,
    onSetIdleApplyOnBoot: (Boolean) -> Unit,
    onResetSection: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val idleRot by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "idleRot")
    val parkingModeLabel = when (cpuIdle.coreParkingMode.lowercase()) {
        "unpark_all" -> "Semua Inti Siaga"
        "park_big" -> "Inti Besar Diparkir"
        else -> "Dinamis (OEM)"
    }
    val currentOnline = cpuIdle.onlineCoresCount.coerceIn(1, cpuIdle.totalCores.coerceIn(4, 16))

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleExpanded() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Nightlight, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Efisiensi Daya & C-States", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(
                            text = "$parkingModeLabel • $currentOnline/${cpuIdle.totalCores} Inti Aktif",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ExpandMore, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp).rotate(idleRot))
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.7.dp)

                    // Core Parking Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Kebijakan Hotplug & Parkir Inti", fontSize = 11.5.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                        val parkingModes = listOf(
                            Triple("dynamic", "Dinamis", primaryAccent),
                            Triple("unpark_all", "Siaga Penuh", primaryAccent),
                            Triple("park_big", "Parkir Inti Besar", primaryAccent)
                        )
                        val curPark = cpuIdle.coreParkingMode.lowercase()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            parkingModes.forEach { (pKey, pLabel, pColor) ->
                                val isSel = curPark == pKey
                                Surface(
                                    onClick = { onSetCoreParkingMode(pKey) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) pColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(if (isSel) 0.9.dp else 0.6.dp, if (isSel) pColor.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                                        Text(pLabel, fontSize = 11.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, color = if (isSel) pColor else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    // C-States Granular Configuration Sheet Button
                    Surface(
                        onClick = onOpenCStateSheet,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.38f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Pengaturan Detail C-States Kernel", fontSize = 12.sp, color = primaryAccent, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = primaryAccent.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                        }
                    }

                    if (cpuIdle.isArmPllSupported) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)
                        LynxSwitch(
                            label = "ARM PLL Deep Sleep",
                            subLabel = "Matikan phase-locked loop saat perangkat tidur lelap",
                            checked = cpuIdle.armPllMode,
                            onCheckedChange = onArmPllModeChange
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.6.dp)

                    LynxSwitch(
                        label = "Terapkan Efisiensi saat Boot",
                        subLabel = "Aktifkan konfigurasi ini otomatis setiap perangkat menyala",
                        checked = cpuIdle.applyOnBoot,
                        onCheckedChange = onSetIdleApplyOnBoot
                    )

                    if (onResetSection != null) {
                        CpuAccordionResetAction(
                            label = "Reset C-States ke Bawaan",
                            onClick = onResetSection
                        )
                    }
                }
            }
        }
    }
}

/**
 * Seksi Accordion 3: Isolasi Tugas & CPU Sets
 */
@Composable
fun CpuSetsIsolationAccordion(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    cpuSets: CpuSetsInfo,
    onApplyCpuSetPreset: (String) -> Unit,
    onOpenCpuSetSheet: () -> Unit,
    onSetCpuSetApplyOnBoot: (Boolean) -> Unit,
    onResetSection: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val setsRot by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "setsRot")
    val setsDisplayLabel = when (cpuSets.activePreset.lowercase()) {
        "gaming" -> "Prioritas Game"
        "battery" -> "Fokus Hemat"
        "custom" -> "Kustom"
        else -> "Standar OEM"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onToggleExpanded() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Isolasi Tugas & CPU Sets", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(
                            text = "Distribusi Inti: $setsDisplayLabel",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ExpandMore, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp).rotate(setsRot))
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.7.dp)

                    // CPU Sets Quick Presets
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Preset Alokasi Inti Cepat", fontSize = 11.5.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                        val setsPresets = listOf(
                            Triple("balanced", "Standar", primaryAccent),
                            Triple("gaming", "Prioritas Game", primaryAccent),
                            Triple("battery", "Fokus Hemat", primaryAccent)
                        )
                        val curSetsKey = cpuSets.activePreset.lowercase()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            setsPresets.forEach { (pKey, pLabel, pColor) ->
                                val isSel = curSetsKey == pKey || (pKey == "balanced" && curSetsKey !in listOf("gaming", "battery"))
                                Surface(
                                    onClick = { onApplyCpuSetPreset(pKey) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) pColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(if (isSel) 0.9.dp else 0.6.dp, if (isSel) pColor.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                                        Text(pLabel, fontSize = 11.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, color = if (isSel) pColor else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    // Manual Allocation Matrix Button
                    Surface(
                        onClick = onOpenCpuSetSheet,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.38f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.GridView, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Matriks Alokasi Inti Manual", fontSize = 12.sp, color = primaryAccent, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = primaryAccent.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                        }
                    }

                    // Toggle
                    LynxSwitch(
                        label = "Terapkan CPU Sets saat Boot",
                        subLabel = "Otomatis menerapkan alokasi grup aplikasi saat perangkat menyala",
                        checked = cpuSets.applyOnBoot,
                        onCheckedChange = onSetCpuSetApplyOnBoot
                    )

                    if (onResetSection != null) {
                        CpuAccordionResetAction(
                            label = "Reset CPU Sets ke Bawaan",
                            onClick = onResetSection
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CpuAccordionResetAction(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = SemanticDanger.copy(alpha = 0.10f),
        border = BorderStroke(0.6.dp, SemanticDanger.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = null, tint = SemanticDanger, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = SemanticDanger)
        }
    }
}
