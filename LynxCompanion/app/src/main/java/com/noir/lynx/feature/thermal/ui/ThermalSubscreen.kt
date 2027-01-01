package com.noir.lynx.feature.thermal.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.card.LynxSectionHeader
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSwitch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.SafeSlider
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.thermal.model.ThermalDomain
import com.noir.lynx.feature.thermal.model.ThermalZoneClassifier
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.applyThermalPresetAtomically
import com.noir.lynx.ui.refreshThermalCapabilities
import com.noir.lynx.ui.refreshThermalZones
import com.noir.lynx.ui.selectThermalTab
import com.noir.lynx.ui.setCustomTempLimit
import com.noir.lynx.ui.setJoyoseNeutralize
import com.noir.lynx.ui.setThermalAntiDimming
import java.util.Locale

/**
 * ThermalSwipeableSubscreen — Unified 2-Tab Thermal Management Subscreen.
 * Tab 0: Mode & Proteksi (ThermalHeroCard, 4 Horizontal Mode Pills, 3x2 Trip Point Grid, Dynamic OEM Neutralizer)
 * Tab 1: Vendor & Sensor (Vendor HAL Card & Live ThermalZoneClassifier Multi-Domain Matrix)
 */
@Composable
fun ThermalSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var activeRawEditorContent by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (!uiState.isThermalHydrated || uiState.thermalCapabilities == null) {
            viewModel.refreshThermalCapabilities()
        }
        if (uiState.thermalZones.isEmpty()) {
            viewModel.refreshThermalZones()
        }
    }

    val validZones = remember(uiState.thermalZones) {
        uiState.thermalZones.filter { it.tempC in 15f..115f }
    }

    LynxTabPager(
        pageCount = 2,
        selectedPage = uiState.selectedThermalTab.coerceIn(0, 1),
        onPageSelected = { viewModel.selectThermalTab(it) },
        tabRow = { curPage, onSelect ->
            ThermalTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = if (page == 0) page0State else page1State
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOf(
                                viewModel.refreshThermalCapabilities(),
                                viewModel.refreshThermalZones()
                            ).joinAll()
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            enabled = activeRawEditorContent == null,
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "thermal_p${page}_top") { Spacer(Modifier.height(4.dp)) }

            if (page == 0) {
                item(key = "thermal_hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                    ) {
                        ThermalHeroCard(uiState)
                    }
                }

                item(key = "thermal_section_modes") {
                    LynxSectionHeader(
                        title = "Pilih Mode Proteksi",
                        subtitle = "Preset toleransi suhu, mitigasi hardware & stabilitas FPS",
                        badgeText = null,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                item(key = "thermal_modes") {
                    ThermalModeSelectionSection(uiState = uiState, viewModel = viewModel)
                }

                item(key = "thermal_section_flexible") {
                    LynxSectionHeader(
                        title = "Ambang Suhu & Mitigasi OEM",
                        subtitle = "Trip point kustom, netralisasi OEM & stabilitas kecerahan",
                        badgeText = null,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                item(key = "thermal_flexible") {
                    ThermalFlexibleTuningSection(uiState = uiState, viewModel = viewModel)
                }
            } else {
                item(key = "thermal_section_vendor") {
                    LynxSectionHeader(
                        title = "Konfigurasi Vendor HAL",
                        subtitle = "Profil aman perangkat & sinkronisasi file termal sistem",
                        badgeText = null,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                item(key = "thermal_vendor") {
                    VendorThermalCard(
                        currentTripTempC = uiState.state.thermal.customTempLimitC,
                        thermalCapabilities = uiState.thermalCapabilities,
                        onOpenRawEditor = { rawContent ->
                            activeRawEditorContent = rawContent
                        },
                        onRefreshSensors = {
                            viewModel.refreshThermalCapabilities()
                        }
                    )
                }

                item(key = "thermal_section_sensors") {
                    LynxSectionHeader(
                        title = "Radar Sensor Temperatur",
                        subtitle = "Telemetri langsung ${validZones.size} zona sensor fisik terdeteksi",
                        badgeText = null,
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                item(key = "thermal_sensors") {
                    ThermalSensorsMatrixSection(uiState = uiState, viewModel = viewModel)
                }
            }

            item(key = "thermal_p${page}_bottom") {
                Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp))
            }
        }
        }
    }

    activeRawEditorContent?.let { editorContent ->
        VendorThermalRawEditorSheet(
            initialContent = editorContent,
            onDismiss = { activeRawEditorContent = null }
        )
    }
}

private data class ThermalModeOption(
    val key: String,
    val pillLabel: String,
    val description: String,
    val icon: ImageVector,
    val tempLimit: Int,
    val joyose: Boolean,
    val antiDimming: Boolean,
    val isDominant: Boolean = false
)

/**
 * Calm 4-Pill Horizontal Thermal Mode Selector matching CpuMasterProfileCard & GpuQuickProfilesCard.
 */
@Composable
private fun ThermalModeSelectionSection(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val activeMode = resolveThermalEngineMode(state.thermal)
    var showDominantConfirmDialog by remember { mutableStateOf(false) }

    val modes = remember {
        listOf(
            ThermalModeOption(
                key = "default_oem",
                pillLabel = "OEM",
                description = "Menggunakan perlindungan suhu bawaan pabrik (Trip 45°C) tanpa mematikan pembatasan vendor.",
                icon = Icons.Default.Tune,
                tempLimit = 45,
                joyose = false,
                antiDimming = false
            ),
            ThermalModeOption(
                key = "stable",
                pillLabel = "Stabil",
                description = "Menyeimbangkan suhu & performa berkelanjutan (Trip 52°C) agar frame rate tetap mulus.",
                icon = Icons.Default.Shield,
                tempLimit = 52,
                joyose = true,
                antiDimming = true
            ),
            ThermalModeOption(
                key = "performance",
                pillLabel = "Performa",
                description = "Menaikkan batas termal hingga 58°C agar clock CPU/GPU bertahan tinggi lebih lama saat gaming.",
                icon = Icons.Default.Bolt,
                tempLimit = 58,
                joyose = true,
                antiDimming = true
            ),
            ThermalModeOption(
                key = "hardware_safety_dominant",
                pillLabel = "Bypass",
                description = "Bypass throttling perangkat lunak hingga 75°C. Gunakan pendingin eksternal; batas darurat kernel tetap aktif.",
                icon = Icons.Default.LocalFireDepartment,
                tempLimit = 75,
                joyose = true,
                antiDimming = true,
                isDominant = true
            )
        )
    }

    val activeKey = when (activeMode) {
        ThermalEngineMode.DEFAULT_OEM -> "default_oem"
        ThermalEngineMode.THERMAL_STABLE -> "stable"
        ThermalEngineMode.PERFORMANCE -> "performance"
        ThermalEngineMode.HARDWARE_SAFETY_DOMINANT -> "hardware_safety_dominant"
        ThermalEngineMode.CUSTOM -> ""
    }
    val selectedOption = modes.firstOrNull { it.key == activeKey }
    val descText = when {
        selectedOption != null -> selectedOption.description
        else -> "Mode Kustom aktif dengan batas trip point ${state.thermal.customTempLimitC}°C."
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { option ->
                    val isSelected = activeKey == option.key
                    ThermalModePill(
                        option = option,
                        isSelected = isSelected,
                        onClick = {
                            if (option.isDominant && !isSelected) {
                                showDominantConfirmDialog = true
                            } else if (option.isDominant && isSelected) {
                                val fallback = modes[1]
                                viewModel.applyThermalPresetAtomically(
                                    mode = fallback.key,
                                    tempLimitC = fallback.tempLimit,
                                    joyoseNeutralize = fallback.joyose,
                                    antiDimming = fallback.antiDimming
                                )
                            } else {
                                viewModel.applyThermalPresetAtomically(
                                    mode = option.key,
                                    tempLimitC = option.tempLimit,
                                    joyoseNeutralize = option.joyose,
                                    antiDimming = option.antiDimming
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
            Spacer(Modifier.height(10.dp))

            Text(
                text = descText,
                color = if (activeMode == ThermalEngineMode.HARDWARE_SAFETY_DOMINANT) SemanticDanger else colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        }
    }

    if (showDominantConfirmDialog) {
        LynxConfirmDialog(
            title = "Aktifkan Bypass Termal (Batas Darurat, 75°C)?",
            message = "Mode ini menonaktifkan software throttling OEM dan menaikkan batas suhu ke 75°C. Gunakan pendingin eksternal agar suhu baterai dan SoC tetap aman.",
            confirmLabel = "Aktifkan",
            dismissLabel = "Batal",
            icon = Icons.Default.LocalFireDepartment,
            isDestructive = true,
            onConfirm = {
                showDominantConfirmDialog = false
                val dom = modes[3]
                viewModel.applyThermalPresetAtomically(
                    mode = dom.key,
                    tempLimitC = dom.tempLimit,
                    joyoseNeutralize = dom.joyose,
                    antiDimming = dom.antiDimming
                )
            },
            onDismiss = { showDominantConfirmDialog = false }
        )
    }
}

@Composable
private fun ThermalModePill(
    option: ThermalModeOption,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected && option.isDominant -> colorScheme.errorContainer
            isSelected -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(160),
        label = "thermal_pill_bg_${option.key}"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected && option.isDominant -> SemanticDanger
            isSelected -> colorScheme.primary
            option.isDominant -> SemanticDanger.copy(alpha = 0.45f)
            else -> colorScheme.outlineVariant.copy(alpha = 0.8f)
        },
        animationSpec = tween(160),
        label = "thermal_pill_border_${option.key}"
    )

    val fgColor = when {
        isSelected && option.isDominant -> colorScheme.onErrorContainer
        isSelected -> colorScheme.onPrimaryContainer
        option.isDominant -> SemanticDanger.copy(alpha = 0.9f)
        else -> colorScheme.onSurface
    }

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected) 1.2.dp else 0.75.dp, borderColor),
        modifier = modifier.heightIn(min = 60.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = option.pillLabel,
                color = fgColor,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Flexible trip point tuning card with non-scrollable 3x2 preset grid and dynamic OEM labels.
 */
@Composable
private fun ThermalFlexibleTuningSection(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val state = uiState.state
    val currentTempLimit = state.thermal.customTempLimitC.coerceIn(45, 75)
    var showDominantChipConfirm by remember { mutableStateOf(false) }
    val primaryAccent = colorScheme.primary
    val limitBadgeAccent = when {
        currentTempLimit >= 65 -> SemanticDanger
        currentTempLimit >= 58 -> SemanticWarn
        else -> primaryAccent
    }

    val caps = uiState.thermalCapabilities
    val oemSwitchTitle = when {
        caps?.hasJoyose == true -> "Netralkan Pembatasan Joyose"
        caps?.hasGos == true -> "Netralkan Pembatasan Samsung GOS"
        caps?.hasPpm == true -> "Netralkan Throttling MTK & OEM"
        caps?.hasMsmThermal == true || caps?.hasBcl == true -> "Netralkan Throttling Qualcomm & OEM"
        else -> "Netralkan Pembatasan Termal Sistem"
    }
    val oemSwitchSub = when {
        caps?.hasJoyose == true -> "Mencegah Joyose MIUI/HyperOS memangkas refresh rate & clock saat bermain"
        caps?.hasGos == true -> "Mencegah Samsung Game Optimizing Service menurunkan resolusi & FPS"
        caps?.hasPpm == true -> "Melonggarkan batas power budget & PPM saat beban grafis meningkat"
        caps?.hasMsmThermal == true || caps?.hasBcl == true -> "Mengurangi pembatasan arus baterai (BCL) & mitigasi OEM yang agresif"
        else -> "Mencegah pemotongan refresh rate & resolusi oleh layanan pembatas sistem"
    }

    LynxCard(
        title = "Batas Suhu & Mitigasi Tambahan",
        subtitle = "Trip point kustom dan kendali pembatasan perangkat lunak",
        icon = Icons.Default.Tune,
        accentColor = primaryAccent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = "Batas Suhu Termal (Trip Point)",
                        color = colorScheme.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Ambang mitigasi layanan latar termal kernel & vendor",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = limitBadgeAccent.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, limitBadgeAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "${currentTempLimit}°C",
                        color = limitBadgeAccent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            SafeSlider(
                value = currentTempLimit.toFloat(),
                onValueChange = { newVal ->
                    viewModel.setCustomTempLimit(newVal.toInt())
                },
                valueRange = 45f..75f,
                steps = 29,
                colors = SliderDefaults.colors(
                    thumbColor = primaryAccent,
                    activeTrackColor = primaryAccent,
                    inactiveTrackColor = BgSurfaceLowest
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // 3x2 Non-Scrollable Preset Grid (Zero horizontal clipping or tab-swipe clash)
            val quickTemps = listOf(
                45 to "45° OEM",
                50 to "50° Sejuk",
                52 to "52° Stabil",
                58 to "58° Game",
                65 to "65° Tinggi",
                75 to "75° Bypass"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickTemps.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (tempC, label) ->
                            val isSelected = currentTempLimit == tempC
                            val isExtremeTemp = tempC >= 75
                            val chipBg = when {
                                isSelected && isExtremeTemp -> colorScheme.errorContainer
                                isSelected -> colorScheme.primaryContainer
                                else -> colorScheme.surfaceContainerHigh
                            }
                            val chipBorder = when {
                                isSelected && isExtremeTemp -> SemanticDanger
                                isSelected -> primaryAccent
                                isExtremeTemp -> SemanticDanger.copy(alpha = 0.4f)
                                else -> colorScheme.outlineVariant.copy(alpha = 0.8f)
                            }
                            val chipFg = when {
                                isSelected && isExtremeTemp -> colorScheme.onErrorContainer
                                isSelected -> colorScheme.onPrimaryContainer
                                isExtremeTemp -> SemanticDanger.copy(alpha = 0.9f)
                                else -> colorScheme.onSurface
                            }

                            Surface(
                                onClick = {
                                    if (tempC >= 75 && currentTempLimit < 75) {
                                        showDominantChipConfirm = true
                                    } else {
                                        viewModel.setCustomTempLimit(tempC)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = chipBg,
                                border = BorderStroke(if (isSelected) 1.1.dp else 0.75.dp, chipBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = chipFg,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showDominantChipConfirm) {
            LynxConfirmDialog(
                title = "Aktifkan Trip Point 75°C (Bypass)?",
                message = "Batas 75°C mengaktifkan mode Bypass Termal (Batas Darurat) dan menonaktifkan software throttling OEM. Disarankan menggunakan pendingin eksternal.",
                confirmLabel = "Terapkan 75°C",
                dismissLabel = "Batal",
                icon = Icons.Default.LocalFireDepartment,
                isDestructive = true,
                onConfirm = {
                    showDominantChipConfirm = false
                    viewModel.setCustomTempLimit(75)
                },
                onDismiss = { showDominantChipConfirm = false }
            )
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 8.dp))

        LynxSwitch(
            label = oemSwitchTitle,
            subLabel = oemSwitchSub,
            checked = state.oemNeutralizer.joyoseNeutralize,
            onCheckedChange = { viewModel.setJoyoseNeutralize(it) },
            enabled = true
        )

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 8.dp))

        LynxSwitch(
            label = "Cegah Layar Meredup (Anti-Dimming)",
            subLabel = "Menjaga kecerahan layar tetap stabil saat suhu meningkat",
            checked = state.thermal.antiDimming,
            onCheckedChange = { viewModel.setThermalAntiDimming(it) },
            enabled = true
        )
    }
}

/**
 * Live Multi-Domain Thermal Sensors Matrix powered by ThermalZoneClassifier.
 * Shows only populated domain filter chips, never fakes matches with silent fallback,
 * and supports expanding beyond the top 8 zones.
 */
@Composable
private fun ThermalSensorsMatrixSection(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = colorScheme.primary
    var selectedFilterId by rememberSaveable { mutableStateOf("all") }
    var showAllSensors by rememberSaveable { mutableStateOf(false) }

    val classifiedZones = remember(uiState.thermalZones) {
        uiState.thermalZones
            .filter { it.tempC in 15f..115f }
            .map { zone ->
                zone to ThermalZoneClassifier.classifyDomain(zone.type)
            }
            .sortedByDescending { it.first.tempC }
    }

    val availableFilters = remember(classifiedZones) {
        buildList {
            add("all" to "Semua (${classifiedZones.size})")
            val socCount = classifiedZones.count { it.second == ThermalDomain.SOC || it.second == ThermalDomain.MEMORY || it.second == ThermalDomain.AI_NPU }
            val cpuCount = classifiedZones.count { it.second == ThermalDomain.CPU }
            val gpuCount = classifiedZones.count { it.second == ThermalDomain.GPU }
            val batCount = classifiedZones.count { it.second == ThermalDomain.BATTERY || it.second == ThermalDomain.CHARGER || it.second == ThermalDomain.PMIC }
            if (socCount > 0) add("soc" to "SoC ($socCount)")
            if (cpuCount > 0) add("cpu" to "CPU ($cpuCount)")
            if (gpuCount > 0) add("gpu" to "GPU ($gpuCount)")
            if (batCount > 0) add("power" to "Daya & Baterai ($batCount)")
        }
    }

    LaunchedEffect(availableFilters) {
        if (availableFilters.none { it.first == selectedFilterId }) {
            selectedFilterId = "all"
        }
    }

    val filteredZones = remember(classifiedZones, selectedFilterId) {
        when (selectedFilterId) {
            "soc" -> classifiedZones.filter { it.second == ThermalDomain.SOC || it.second == ThermalDomain.MEMORY || it.second == ThermalDomain.AI_NPU }
            "cpu" -> classifiedZones.filter { it.second == ThermalDomain.CPU }
            "gpu" -> classifiedZones.filter { it.second == ThermalDomain.GPU }
            "power" -> classifiedZones.filter { it.second == ThermalDomain.BATTERY || it.second == ThermalDomain.CHARGER || it.second == ThermalDomain.PMIC }
            else -> classifiedZones
        }
    }

    val displayedZones = if (showAllSensors || filteredZones.size <= 12) filteredZones else filteredZones.take(12)

    LynxCard(
        title = "Sensor Termal Hardware Terdeteksi",
        subtitle = "Pemantauan suhu multi-zona berbasis domain silikon",
        icon = Icons.Default.Thermostat,
        accentColor = primaryAccent,
        action = {
            IconButton(
                onClick = { viewModel.refreshThermalZones() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = localizedUiText("Muat Ulang Sensor"),
                    tint = primaryAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    ) {
        // Non-scrollable wrapping-friendly Row for available filters
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableFilters.chunked(3).forEach { rowFilters ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowFilters.forEach { (id, label) ->
                        val isSelected = selectedFilterId == id
                        Surface(
                            onClick = { selectedFilterId = id },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isSelected) 1.dp else 0.75.dp,
                                if (isSelected) primaryAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    repeat(3 - rowFilters.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (displayedZones.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Tidak ada sensor termal aktif yang terbaca untuk kategori ini.",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                displayedZones.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { (zone, domain) ->
                            val tempColor = when {
                                zone.tempC >= domain.dangerTempC -> SemanticDanger
                                zone.tempC >= domain.warnTempC -> SemanticWarn
                                else -> SemanticSafe
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 6.dp)
                                    ) {
                                        Text(
                                            text = domain.compactLabel,
                                            color = colorScheme.onSurface,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${zone.type} • ${if (zone.isWritable) "RW" else "RO"}",
                                            color = colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = String.format(Locale.US, "%.1f°C", zone.tempC),
                                        color = tempColor,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (filteredZones.size > 12) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { showAllSensors = !showAllSensors },
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = if (showAllSensors) "Ringkas Tampilan Sensor" else "Lihat Semua (${filteredZones.size} Sensor)",
                            color = primaryAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ThermalSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val fling = ScrollableDefaults.flingBehavior()
    ThermalSwipeableSubscreen(
        uiState = uiState,
        viewModel = viewModel,
        subscreenFling = fling,
        modifier = modifier
    )
}

@Composable
fun TuningThermalCategory(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    ThermalSubscreen(uiState = uiState, viewModel = viewModel, modifier = modifier)
}
