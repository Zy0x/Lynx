package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.*
import kotlin.math.roundToInt

data class MetricUiItem(
    val metric: HudMetric,
    val title: String,
    val unit: String,
    val icon: ImageVector,
    val sampleValue: String
)

data class MetricGroupUi(
    val title: String,
    val icon: ImageVector,
    val accentColor: Color,
    val items: List<MetricUiItem>
)

@Composable
fun HudMiniSettings(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { HudPreferencesStore(context) }
    val prefs by store.changes.collectAsState(initial = store.read())
    HudTheme {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HudMetricSelection(prefs, store)
        }
    }
}

/**
 * Modular RivaTuner / MangoHud Pin Monitor OSD configuration + 1:1 interactive live preview.
 * Leaves the HUD Sidebar drawer untouched until separately approved.
 */
@Composable
internal fun HudMetricSelection(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    showPin: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary
    val osdConfig = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }

    val metricGroups = remember(accent) {
        listOf(
            MetricGroupUi(
                title = "Frame Rate & Layar",
                icon = Icons.Default.Speed,
                accentColor = accent,
                items = listOf(
                    MetricUiItem(HudMetric.FPS, "FPS Game", "FPS", Icons.Default.Speed, "119"),
                    MetricUiItem(HudMetric.FPS_LOW, "1% Low FPS", "1%L", Icons.Default.Analytics, "96"),
                    MetricUiItem(HudMetric.FRAME_TIME, "Frame Time", "FT", Icons.Default.Timer, "8.4ms"),
                    MetricUiItem(HudMetric.FRAME_AVERAGE, "Rata-rata Frame", "AVG", Icons.Default.Timeline, "8.6ms"),
                    MetricUiItem(HudMetric.DISPLAY_HZ, "Refresh Layar", "HZ", Icons.Default.Smartphone, "120Hz")
                )
            ),
            MetricGroupUi(
                title = "Prosesor & Grafis",
                icon = Icons.Default.Memory,
                accentColor = accent,
                items = listOf(
                    MetricUiItem(HudMetric.CPU_LOAD, "Beban CPU", "CPU", Icons.Default.Memory, "42%"),
                    MetricUiItem(HudMetric.CPU_CLOCK, "Clock CPU", "C·CLK", Icons.Default.DeveloperBoard, "1958M"),
                    MetricUiItem(HudMetric.GPU_LOAD, "Beban GPU", "GPU", Icons.Default.SportsEsports, "68%"),
                    MetricUiItem(HudMetric.GPU_CLOCK, "Clock GPU", "CLK", Icons.Default.VideogameAsset, "912M")
                )
            ),
            MetricGroupUi(
                title = "Memori & Suhu",
                icon = Icons.Default.DeviceThermostat,
                accentColor = accent,
                items = listOf(
                    MetricUiItem(HudMetric.RAM_USED, "RAM Terpakai", "RAM", Icons.Default.Storage, "5.2G"),
                    MetricUiItem(HudMetric.SOC_TEMP, "Suhu SoC", "SoC", Icons.Default.DeviceThermostat, "42°C"),
                    MetricUiItem(HudMetric.CPU_TEMP, "Suhu CPU", "CPU°", Icons.Default.Thermostat, "43°C"),
                    MetricUiItem(HudMetric.GPU_TEMP, "Suhu GPU", "GPU°", Icons.Default.LocalFireDepartment, "43°C")
                )
            ),
            MetricGroupUi(
                title = "Daya & Baterai",
                icon = Icons.Default.BatteryChargingFull,
                accentColor = accent,
                items = listOf(
                    MetricUiItem(HudMetric.BATTERY_TEMP, "Suhu Baterai", "BAT°", Icons.Default.Thermostat, "36°C"),
                    MetricUiItem(HudMetric.BATTERY_CURRENT, "Arus Baterai", "mA", Icons.Default.Bolt, "-1180mA"),
                    MetricUiItem(HudMetric.BATTERY_POWER, "Daya Baterai", "PWR", Icons.Default.PowerSettingsNew, "4.7W")
                )
            )
        )
    }

    val applyPreset: (HudOsdPreset) -> Unit = { preset ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val p = HudOsdPolicy.presetSpec(preset)
        store.applyOsdPreset(
            layout = p.layout.key,
            colorScheme = p.colorScheme.key,
            graphMode = p.graphMode.key,
            clickThrough = p.clickThrough,
            tidyGrid = p.tidyGrid,
            zeroChrome = p.zeroChrome,
            showFps = p.showFps,
            scale = p.scale,
            bgOpacity = p.bgOpacity,
            textOpacity = p.textOpacity,
            selectedKeys = p.selectedKeys,
            columns = p.columns,
            columnAlign = p.columnAlign.key,
            labelMode = p.labelMode.key
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Master Pin Toggle
        if (showPin) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(
                    0.8.dp,
                    if (prefs.pinned) accent.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (prefs.pinned) colorScheme.primaryContainer
                                    else colorScheme.surfaceContainerHigh
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Pin Monitor OSD"),
                                tint = if (prefs.pinned) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Pin Monitor OSD",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (prefs.pinned) "Overlay RTSS mengapung saat bilah ditutup" else "Aktifkan untuk menampilkan monitor di layar game",
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = prefs.pinned,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            store.pin(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = accent,
                            checkedThumbColor = colorScheme.onPrimary,
                            uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedBorderColor = colorScheme.outline
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        // 2. Authentic 1:1 Interactive Live Game Preview
        HudLivePreviewStage(
            config = osdConfig,
            onToggleClickThrough = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                store.setOsdClickThrough(!osdConfig.clickThrough)
            },
            compactControls = !showPin
        )

        // 3. Quick Presets (4 RTSS Presets)
        OsdSectionCard(title = "Preset Cepat") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsdOptionChip(
                        label = "RTSS Lengkap",
                        selected = osdConfig.layout == HudOsdLayout.VERTICAL && osdConfig.tidyGrid && osdConfig.bgOpacity <= 0.05f,
                        onClick = { applyPreset(HudOsdPreset.RTSS_FULL) },
                        modifier = Modifier.weight(1f)
                    )
                    OsdOptionChip(
                        label = "Esports Minimal",
                        selected = osdConfig.layout == HudOsdLayout.PILL,
                        onClick = { applyPreset(HudOsdPreset.ESPORTS_MIN) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsdOptionChip(
                        label = "Thermal & Daya",
                        selected = osdConfig.layout == HudOsdLayout.GRID2 && !osdConfig.showFps,
                        onClick = { applyPreset(HudOsdPreset.THERMAL_POWER) },
                        modifier = Modifier.weight(1f)
                    )
                    OsdOptionChip(
                        label = "Ghost Transparan",
                        selected = osdConfig.layout == HudOsdLayout.HORIZONTAL && osdConfig.bgOpacity <= 0.05f,
                        onClick = { applyPreset(HudOsdPreset.GHOST) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Layout, Skema Warna & Grafik Frametime
        OsdSectionCard(title = "Tampilan OSD") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OsdMiniLabel("Layout")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Vertikal", osdConfig.layout == HudOsdLayout.VERTICAL, { store.setOsdLayout(HudOsdLayout.VERTICAL.key) }, Modifier.weight(1f))
                    OsdOptionChip("Horizontal", osdConfig.layout == HudOsdLayout.HORIZONTAL, { store.setOsdLayout(HudOsdLayout.HORIZONTAL.key) }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Grid", osdConfig.layout == HudOsdLayout.GRID2, {
                        store.setOsdLayout(HudOsdLayout.GRID2.key)
                        if (osdConfig.columns < 2) store.setOsdColumns(2)
                    }, Modifier.weight(1f))
                    OsdOptionChip("Minimal Pill", osdConfig.layout == HudOsdLayout.PILL, { store.setOsdLayout(HudOsdLayout.PILL.key) }, Modifier.weight(1f))
                }

                OsdMiniLabel("Skema Warna")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Ambang", osdConfig.colorScheme == HudOsdColorScheme.THRESHOLD, { store.setOsdColorScheme(HudOsdColorScheme.THRESHOLD.key) }, Modifier.weight(1f))
                    OsdOptionChip("Neon", osdConfig.colorScheme == HudOsdColorScheme.NEON, { store.setOsdColorScheme(HudOsdColorScheme.NEON.key) }, Modifier.weight(1f))
                    OsdOptionChip("Monokrom", osdConfig.colorScheme == HudOsdColorScheme.MONO, { store.setOsdColorScheme(HudOsdColorScheme.MONO.key) }, Modifier.weight(1f))
                }

                OsdMiniLabel("Grafik Frametime (60 sampel)")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Off", osdConfig.graphMode == HudOsdGraphMode.OFF, { store.setOsdGraphMode(HudOsdGraphMode.OFF.key) }, Modifier.weight(1f))
                    OsdOptionChip("Line", osdConfig.graphMode == HudOsdGraphMode.LINE, { store.setOsdGraphMode(HudOsdGraphMode.LINE.key) }, Modifier.weight(1f))
                    OsdOptionChip("Bars", osdConfig.graphMode == HudOsdGraphMode.BARS, { store.setOsdGraphMode(HudOsdGraphMode.BARS.key) }, Modifier.weight(1f))
                }
            }
        }

        // 4b. Kustomisasi Kolom Mendalam (1-4 Kolom, Perataan, Label, Jarak, Isi Per Kolom)
        OsdColumnCustomizationCard(config = osdConfig, store = store)

        // 4c. Layar Penuh, Notch & Status Bar
        OsdFullscreenNotchCard(
            bypassCutout = osdConfig.bypassCutout,
            bypassStatusBar = osdConfig.bypassStatusBar,
            store = store
        )

        // 5. Perilaku & Transparansi
        OsdSectionCard(title = "Perilaku & Transparansi") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OsdToggleRow(
                    title = "Kunci Click-Through",
                    subtitle = "Sentuhan menembus langsung ke tombol game",
                    checked = osdConfig.clickThrough,
                    onCheckedChange = { store.setOsdClickThrough(it) }
                )
                OsdToggleRow(
                    title = "Grid 2-Kolom Rapi",
                    subtitle = "Susun metrik 5×2 sejajar dengan garis pemisah",
                    checked = osdConfig.tidyGrid,
                    onCheckedChange = { store.setOsdTidyGrid(it) }
                )
                OsdToggleRow(
                    title = "Zero-Chrome",
                    subtitle = "Sembunyikan header, bingkai, dan tombol tutup",
                    checked = osdConfig.zeroChrome,
                    onCheckedChange = { store.setOsdZeroChrome(it) }
                )
                OsdToggleRow(
                    title = "Tampilkan FPS",
                    subtitle = "Dapat dimatikan jika hanya memantau suhu/daya",
                    checked = osdConfig.showFps,
                    onCheckedChange = { store.setOsdShowFps(it) }
                )

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                OsdSliderRow(
                    label = "Skala Teks",
                    valueText = "${String.format(java.util.Locale.US, "%.2f", osdConfig.scale)}×",
                    value = osdConfig.scale,
                    range = 0.55f..1.40f,
                    onValueChange = { store.setOsdScale((it * 20f).roundToInt() / 20f) }
                )
                OsdSliderRow(
                    label = "Opasitas Latar",
                    valueText = if (osdConfig.bgOpacity <= 0.02f) "0% Ghost" else "${(osdConfig.bgOpacity * 100f).roundToInt()}%",
                    value = osdConfig.bgOpacity,
                    range = 0f..0.90f,
                    onValueChange = { store.setOsdBgOpacity((it * 20f).roundToInt() / 20f) }
                )
                OsdSliderRow(
                    label = "Opasitas Teks / Watermark",
                    valueText = "${(osdConfig.textOpacity * 100f).roundToInt()}%",
                    value = osdConfig.textOpacity,
                    range = 0.35f..1.0f,
                    onValueChange = { store.setOsdTextOpacity((it * 100f).roundToInt() / 100f) }
                )

                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        store.resetOsdPosition()
                    },
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset Posisi OSD", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 6. Kategori Metrik (Checklist & Reorder)
        metricGroups.forEachIndexed { groupIndex, group ->
            var isExpanded by rememberSaveable(group.title) { mutableStateOf(groupIndex == 0) }
            val groupSelectedCount = group.items.count {
                if (it.metric == HudMetric.FPS) osdConfig.showFps else it.metric.key in prefs.selected
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(
                    0.8.dp,
                    if (groupSelectedCount > 0) accent.copy(alpha = 0.35f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isExpanded = !isExpanded
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = group.icon,
                                    contentDescription = group.title,
                                    tint = if (groupSelectedCount > 0) accent else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = group.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "$groupSelectedCount dari ${group.items.size} aktif",
                                    fontSize = 11.sp,
                                    color = if (groupSelectedCount > 0) accent else colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (groupSelectedCount > 0) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "$groupSelectedCount/${group.items.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (groupSelectedCount > 0) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }

                            Icon(
                                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Tutup" else "Buka",
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val items = group.items
                            for (i in items.indices step 2) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val first = items[i]
                                    val isFirstSelected = if (first.metric == HudMetric.FPS) osdConfig.showFps else first.metric.key in prefs.selected
                                    BentoMetricTile(
                                        item = first,
                                        isSelected = isFirstSelected,
                                        accentColor = accent,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (first.metric == HudMetric.FPS) {
                                                store.setOsdShowFps(!osdConfig.showFps)
                                            } else {
                                                store.select(first.metric.key, !isFirstSelected)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (i + 1 < items.size) {
                                        val second = items[i + 1]
                                        val isSecondSelected = if (second.metric == HudMetric.FPS) osdConfig.showFps else second.metric.key in prefs.selected
                                        BentoMetricTile(
                                            item = second,
                                            isSelected = isSecondSelected,
                                            accentColor = accent,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                if (second.metric == HudMetric.FPS) {
                                                    store.setOsdShowFps(!osdConfig.showFps)
                                                } else {
                                                    store.select(second.metric.key, !isSecondSelected)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Reorder Active Metrics (collapsed by default for clean vertical rhythm)
        var showOrder by rememberSaveable { mutableStateOf(false) }
        val activeSpecs = remember(osdConfig) { HudOsdPolicy.activeSpecs(osdConfig) }
        if (activeSpecs.size > 1) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showOrder = !showOrder },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Urutan Metrik OSD", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                            Text("Atur posisi tampil (Horizontal / Pill / Grid)", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = if (showOrder) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (showOrder) "Tutup" else "Buka",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                    AnimatedVisibility(visible = showOrder) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            val orderedAll = HudOsdPolicy.orderedCatalog(osdConfig.orderCsv)
                            activeSpecs.forEachIndexed { idx, spec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colorScheme.surfaceContainerHigh)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${spec.tidyLabel} (${spec.category.shortLabel})",
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(
                                            onClick = {
                                                val prevIdx = orderedAll.indexOfFirst { it.metric == spec.metric }
                                                if (prevIdx > 0) store.setOsdOrderCsv(HudOsdPolicy.moveKey(osdConfig.orderCsv, spec.metric.key, -1))
                                            },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Naik", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                val curIdx = orderedAll.indexOfFirst { it.metric == spec.metric }
                                                if (curIdx in 0 until orderedAll.lastIndex) store.setOsdOrderCsv(HudOsdPolicy.moveKey(osdConfig.orderCsv, spec.metric.key, 1))
                                            },
                                            enabled = idx < activeSpecs.lastIndex,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Turun", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OsdSectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun OsdMiniLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun OsdOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) 1.dp else 0.7.dp,
            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OsdToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            Text(subtitle, fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant, lineHeight = 13.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colorScheme.onPrimary,
                checkedTrackColor = colorScheme.primary,
                uncheckedThumbColor = colorScheme.onSurfaceVariant,
                uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = colorScheme.outline
            )
        )
    }
}

@Composable
private fun OsdSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            Text(
                valueText,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colorScheme.primary,
                activeTrackColor = colorScheme.primary,
                inactiveTrackColor = colorScheme.surfaceContainerHighest
            )
        )
    }
}

@Composable
internal fun HudPreferenceToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            fontSize = 12.5.sp,
            color = colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colorScheme.onPrimary,
                checkedTrackColor = colorScheme.primary,
                uncheckedThumbColor = colorScheme.onSurfaceVariant,
                uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = colorScheme.outline
            )
        )
    }
}

@Composable
private fun BentoMetricTile(
    item: MetricUiItem,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.48f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isSelected) 1.dp else 0.7.dp,
            if (isSelected) accentColor else colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier.heightIn(min = 54.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.title,
                tint = if (isSelected) accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(19.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = item.title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.unit,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1
                )
            }

            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Aktif" else "Nonaktif",
                tint = if (isSelected) accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
