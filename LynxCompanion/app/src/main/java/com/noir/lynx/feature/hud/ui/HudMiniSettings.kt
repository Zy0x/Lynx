package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_PORT
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_PORT
import kotlinx.coroutines.launch
import kotlin.math.abs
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
 * Modular RivaTuner / MangoHud Pin Monitor OSD editor (1:1 port of approved HTML reference).
 * Supports 5 underline sub-tabs (Preset | Metrik | Kolom | Tampilan | Posisi),
 * 3 cached game scene backdrops, smart contextual resets with Undo, and responsive 2-pane layout.
 */
@Composable
internal fun HudMetricSelection(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    showPin: Boolean = true,
    onOpenExtensions: (() -> Unit)? = null,
    selectedScene: HudSceneBackdrop? = null,
    onSceneSelected: ((HudSceneBackdrop) -> Unit)? = null,
    isPortrait: Boolean? = null,
    onToggleOrientation: (() -> Unit)? = null,
    onNotifyUndo: ((String, HudPreferences) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val localSnackbarHost = remember { SnackbarHostState() }
    val osdConfig = remember(prefs) { HudOsdConfig.fromPreferences(prefs) }

    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var activeCol by rememberSaveable { mutableIntStateOf(0) }
    var localScene by rememberSaveable { mutableStateOf(HudSceneBackdrop.TWILIGHT) }
    var localPortrait by rememberSaveable { mutableStateOf(false) }

    val effScene = selectedScene ?: localScene
    val effPortrait = isPortrait ?: localPortrait
    val effOnScene: (HudSceneBackdrop) -> Unit = { s ->
        if (onSceneSelected != null) onSceneSelected(s) else localScene = s
    }
    val effOnToggleOrient: () -> Unit = {
        if (onToggleOrientation != null) onToggleOrientation() else localPortrait = !localPortrait
    }

    val onBeforeMutate: (String) -> Unit = { message ->
        val snapshot = store.read()
        if (onNotifyUndo != null) {
            onNotifyUndo(message, snapshot)
        } else {
            scope.launch {
                localSnackbarHost.currentSnackbarData?.dismiss()
                val res = localSnackbarHost.showSnackbar(
                    message = message,
                    actionLabel = "Urungkan",
                    duration = SnackbarDuration.Short
                )
                if (res == SnackbarResult.ActionPerformed) {
                    store.restoreOsdSnapshot(snapshot)
                }
            }
        }
    }

    val applyPreset: (HudOsdPreset, String) -> Unit = { preset, title ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onBeforeMutate("Preset $title diterapkan")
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
            labelMode = p.labelMode.key,
            columnDivider = p.columnDivider,
            rowDivider = p.rowDivider,
            columnGapDp = p.columnGapDp,
            rowGapDp = p.rowGapDp
        )
        activeCol = 0
    }

    val metricGroups = remember {
        listOf(
            MetricGroupUi(
                title = "Frame Rate & Layar",
                icon = Icons.Rounded.Speed,
                accentColor = Color(0xFF00F5A0),
                items = listOf(
                    MetricUiItem(HudMetric.FPS, "FPS Game", "FPS", Icons.Rounded.Speed, "119"),
                    MetricUiItem(HudMetric.FPS_LOW, "1% Low FPS", "1%L", Icons.Rounded.Analytics, "96"),
                    MetricUiItem(HudMetric.FRAME_TIME, "Frame Time", "FT", Icons.Rounded.Timer, "8.4ms"),
                    MetricUiItem(HudMetric.FRAME_AVERAGE, "Rata-rata Frame", "AVG", Icons.Rounded.Timeline, "8.6ms"),
                    MetricUiItem(HudMetric.DISPLAY_HZ, "Refresh Layar", "HZ", Icons.Rounded.Smartphone, "120Hz")
                )
            ),
            MetricGroupUi(
                title = "Prosesor & Grafis",
                icon = Icons.Rounded.Memory,
                accentColor = Color(0xFF38BDF8),
                items = listOf(
                    MetricUiItem(HudMetric.CPU_LOAD, "Beban CPU", "CPU", Icons.Rounded.Memory, "42%"),
                    MetricUiItem(HudMetric.CPU_CLOCK, "Clock CPU", "C·CLK", Icons.Rounded.DeveloperBoard, "1958M"),
                    MetricUiItem(HudMetric.GPU_LOAD, "Beban GPU", "GPU", Icons.Rounded.SportsEsports, "68%"),
                    MetricUiItem(HudMetric.GPU_CLOCK, "Clock GPU", "CLK", Icons.Rounded.VideogameAsset, "912M")
                )
            ),
            MetricGroupUi(
                title = "Memori & Suhu",
                icon = Icons.Rounded.DeviceThermostat,
                accentColor = Color(0xFFFBBF24),
                items = listOf(
                    MetricUiItem(HudMetric.RAM_USED, "RAM Terpakai", "RAM", Icons.Rounded.Storage, "5.2G"),
                    MetricUiItem(HudMetric.SOC_TEMP, "Suhu SoC", "SoC", Icons.Rounded.DeviceThermostat, "42°C"),
                    MetricUiItem(HudMetric.CPU_TEMP, "Suhu CPU", "CPU°", Icons.Rounded.Thermostat, "43°C"),
                    MetricUiItem(HudMetric.GPU_TEMP, "Suhu GPU", "GPU°", Icons.Rounded.LocalFireDepartment, "43°C")
                )
            ),
            MetricGroupUi(
                title = "Daya & Baterai",
                icon = Icons.Rounded.BatteryChargingFull,
                accentColor = Color(0xFFFB923C),
                items = listOf(
                    MetricUiItem(HudMetric.BATTERY_TEMP, "Suhu Baterai", "BAT°", Icons.Rounded.Thermostat, "36°C"),
                    MetricUiItem(HudMetric.BATTERY_CURRENT, "Arus Baterai", "mA", Icons.Rounded.Bolt, "-1180mA"),
                    MetricUiItem(HudMetric.BATTERY_POWER, "Daya Baterai", "PWR", Icons.Rounded.PowerSettingsNew, "4.7W")
                )
            )
        )
    }

    val curPosX = if (effPortrait) prefs.osdPosXPort else prefs.osdPosXLand
    val curPosY = if (effPortrait) prefs.osdPosYPort else prefs.osdPosYLand
    val highlightCol = if (
        selectedSubTab == 2 &&
        osdConfig.layout != HudOsdLayout.HORIZONTAL &&
        osdConfig.layout != HudOsdLayout.PILL &&
        osdConfig.columns > 1
    ) {
        activeCol.coerceIn(0, osdConfig.columns - 1)
    } else {
        -1
    }

    val previewBlock: @Composable (Modifier) -> Unit = { m ->
        HudLivePreviewStage(
            config = osdConfig,
            onToggleClickThrough = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                store.setOsdClickThrough(!osdConfig.clickThrough)
            },
            compactControls = !showPin,
            pinned = if (showPin) prefs.pinned else true,
            isPortrait = effPortrait,
            onToggleOrientation = effOnToggleOrient,
            selectedScene = effScene,
            onSceneSelected = effOnScene,
            posXFrac = curPosX,
            posYFrac = curPosY,
            onPositionChanged = { x, y -> store.setOsdPositionFraction(!effPortrait, x, y) },
            highlightColumnIndex = highlightCol,
            modifier = m
        )
    }

    val controlsBlock: @Composable (Modifier) -> Unit = { m ->
        Column(modifier = m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OsdUnderlineSubTabRow(
                selectedIndex = selectedSubTab,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedSubTab = it
                }
            )

            when (selectedSubTab) {
                0 -> OsdPresetSubTab(
                    prefs = prefs,
                    osdConfig = osdConfig,
                    store = store,
                    showPin = showPin,
                    onApplyPreset = applyPreset,
                    onResetActiveCol = { activeCol = 0 },
                    onBeforeMutate = onBeforeMutate,
                    onOpenExtensions = onOpenExtensions
                )
                1 -> OsdMetricsSubTab(
                    prefs = prefs,
                    osdConfig = osdConfig,
                    store = store,
                    groups = metricGroups,
                    onBeforeMutate = onBeforeMutate
                )
                2 -> OsdColumnCustomizationCard(
                    config = osdConfig,
                    store = store,
                    activeCol = activeCol,
                    onSelectCol = { activeCol = it },
                    onBeforeMutate = onBeforeMutate
                )
                3 -> OsdStyleSubTab(
                    osdConfig = osdConfig,
                    store = store,
                    onBeforeMutate = onBeforeMutate
                )
                else -> OsdPositionSubTab(
                    prefs = prefs,
                    osdConfig = osdConfig,
                    store = store,
                    isPortrait = effPortrait,
                    onBeforeMutate = onBeforeMutate
                )
            }

            if (onNotifyUndo == null) {
                SnackbarHost(hostState = localSnackbarHost)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp && showPin) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                previewBlock(Modifier.weight(0.46f))
                controlsBlock(Modifier.weight(0.54f))
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                previewBlock(Modifier.fillMaxWidth())
                controlsBlock(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun OsdUnderlineSubTabRow(
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val labels = listOf("Preset", "Metrik", "Kolom", "Tampilan", "Posisi")
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { idx, label ->
                val isSel = idx == selectedIndex
                val indicatorWidth by animateDpAsState(
                    targetValue = if (isSel) 26.dp else 0.dp,
                    animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
                    label = "osdSubTabBar"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clickable { onSelect(idx) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .height(2.5.dp)
                            .width(indicatorWidth)
                            .clip(CircleShape)
                            .background(colorScheme.primary)
                    )
                }
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
private fun OsdPresetSubTab(
    prefs: HudPreferences,
    osdConfig: HudOsdConfig,
    store: HudPreferencesStore,
    showPin: Boolean,
    onApplyPreset: (HudOsdPreset, String) -> Unit,
    onResetActiveCol: () -> Unit,
    onBeforeMutate: (String) -> Unit,
    onOpenExtensions: (() -> Unit)?
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val presets = remember {
        listOf(
            Triple(HudOsdPreset.RTSS_FULL, "Standar 2 kolom", "FPS, FT, suhu & daya"),
            Triple(HudOsdPreset.ESPORTS_MIN, "Ringkas", "FPS, 1% Low, FT"),
            Triple(HudOsdPreset.THERMAL_POWER, "Suhu & daya", "Tanpa FPS, warna kategori"),
            Triple(HudOsdPreset.GHOST, "Baris tipis", "1 baris transparan")
        )
    }

    val isDefaultFull = matchesPreset(osdConfig, HudOsdPreset.RTSS_FULL) &&
        osdConfig.bypassCutout && osdConfig.bypassStatusBar &&
        abs(prefs.osdPosXLand - 0.015f) < 0.005f &&
        abs(prefs.osdPosYLand - 0.015f) < 0.005f &&
        abs(prefs.osdPosXPort - 0.03f) < 0.005f &&
        abs(prefs.osdPosYPort - 0.02f) < 0.005f

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showPin) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(
                    0.8.dp,
                    if (prefs.pinned) colorScheme.primary.copy(alpha = 0.38f)
                    else Color.White.copy(alpha = 0.06f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = prefs.pinned,
                            role = Role.Switch,
                            onValueChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                store.pin(it)
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (prefs.pinned) colorScheme.primaryContainer
                                else colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = if (prefs.pinned) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Pin Monitor OSD",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (prefs.pinned) "Tampil mengambang di atas game" else "Disembunyikan di layar",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.pinned,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colorScheme.primary,
                            checkedThumbColor = colorScheme.onPrimary,
                            uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedBorderColor = colorScheme.outline
                        )
                    )
                }
            }
        }

        // 2×2 Visual Mini-Thumbnail Preset Cards
        for (rowIdx in presets.indices step 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (col in 0..1) {
                    val (preset, title, desc) = presets[rowIdx + col]
                    val selected = matchesPreset(osdConfig, preset)
                    OsdPresetThumbCard(
                        preset = preset,
                        title = title,
                        subtitle = desc,
                        selected = selected,
                        onClick = { onApplyPreset(preset, title) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Smart restore defaults (hidden when already default!)
        AnimatedVisibility(visible = !isDefaultFull) {
            Surface(
                onClick = {
                    onBeforeMutate("Setelan Monitor OSD dikembalikan ke awal")
                    val p = HudOsdPolicy.presetSpec(HudOsdPreset.RTSS_FULL)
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
                        labelMode = p.labelMode.key,
                        columnDivider = p.columnDivider,
                        rowDivider = p.rowDivider,
                        columnGapDp = p.columnGapDp,
                        rowGapDp = p.rowGapDp
                    )
                    store.resetOsdPositionFlags()
                    store.resetOsdPosition()
                    onResetActiveCol()
                },
                shape = RoundedCornerShape(13.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Kembalikan setelan awal",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Honest Scope Note + Quick Link to Ekstensi Game
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainer.copy(alpha = 0.72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Pengaturan Monitor OSD berlaku global untuk semua game.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
                if (onOpenExtensions != null) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenExtensions)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Perekam layar & Jendela apung ada di Ekstensi Game",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 2
                        )
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OsdPresetThumbCard(
    preset: HudOsdPreset,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(15.dp),
        color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.45f) else colorScheme.surfaceContainer,
        border = BorderStroke(
            if (selected) 1.3.dp else 0.7.dp,
            if (selected) colorScheme.primary else Color.White.copy(alpha = 0.06f)
        ),
        modifier = modifier.heightIn(min = 96.dp)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Tiny visual miniature matching preset silhouette
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF0E1218)),
                contentAlignment = Alignment.CenterStart
            ) {
                when (preset) {
                    HudOsdPreset.RTSS_FULL -> Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            MiniBar(24.dp, Color(0xFF00F5A0))
                            MiniBar(20.dp, Color(0xFFE2E8F0))
                            MiniBar(22.dp, Color(0xFF38BDF8))
                        }
                        Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.16f)))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            MiniBar(18.dp, Color(0xFF00F5A0))
                            MiniBar(22.dp, Color(0xFFFBBF24))
                            MiniBar(16.dp, Color(0xFFE2E8F0))
                        }
                    }
                    HudOsdPreset.ESPORTS_MIN -> Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .clip(CircleShape)
                            .background(Color(0xA614171D))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniBar(14.dp, Color(0xFF00F5A0))
                            MiniBar(12.dp, Color(0xFFE2E8F0))
                            MiniBar(14.dp, Color(0xFF38BDF8))
                        }
                    }
                    HudOsdPreset.THERMAL_POWER -> Box(
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC1B2028))
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                MiniBar(18.dp, Color(0xFFFBBF24))
                                MiniBar(16.dp, Color(0xFFFB923C))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                MiniBar(16.dp, Color(0xFF38BDF8))
                                MiniBar(18.dp, Color(0xFFA7F3D0))
                            }
                        }
                    }
                    HudOsdPreset.GHOST -> Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniBar(14.dp, Color(0xB300F5A0))
                        MiniBar(12.dp, Color(0x99E2E8F0))
                        MiniBar(12.dp, Color(0x9938BDF8))
                        MiniBar(14.dp, Color(0x99FBBF24))
                    }
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MiniBar(width: androidx.compose.ui.unit.Dp, color: Color) {
    Box(
        modifier = Modifier
            .width(width)
            .height(3.dp)
            .clip(CircleShape)
            .background(color)
    )
}

internal fun matchesPreset(config: HudOsdConfig, preset: HudOsdPreset): Boolean {
    val p = HudOsdPolicy.presetSpec(preset)
    val expectedKeys = p.selectedKeys - HudMetric.FPS.key
    val actualKeys = config.selectedKeys - HudMetric.FPS.key
    return config.layout == p.layout &&
        config.colorScheme == p.colorScheme &&
        config.graphMode == p.graphMode &&
        config.clickThrough == p.clickThrough &&
        config.tidyGrid == p.tidyGrid &&
        config.zeroChrome == p.zeroChrome &&
        config.showFps == p.showFps &&
        abs(config.scale - p.scale) < 0.02f &&
        abs(config.bgOpacity - p.bgOpacity) < 0.02f &&
        abs(config.textOpacity - p.textOpacity) < 0.02f &&
        config.columns == p.columns &&
        config.columnAlign == p.columnAlign &&
        config.labelMode == p.labelMode &&
        config.columnDivider == p.columnDivider &&
        config.rowDivider == p.rowDivider &&
        config.columnGapDp == p.columnGapDp &&
        config.rowGapDp == p.rowGapDp &&
        config.columnPlanCsv.isBlank() &&
        actualKeys == expectedKeys
}

@Composable
private fun OsdMetricsSubTab(
    prefs: HudPreferences,
    osdConfig: HudOsdConfig,
    store: HudPreferencesStore,
    groups: List<MetricGroupUi>,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val activeCount = remember(osdConfig) { HudOsdPolicy.activeSpecs(osdConfig).size }
    val allNonFps = remember { HudOsdPolicy.catalog.map { it.metric.key }.filter { it != HudMetric.FPS.key }.toSet() }
    val defaultNonFps = remember { HudOsdConfig.DEFAULT_RTSS_KEYS - HudMetric.FPS.key }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header count + Standar / Semua / Hapus
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$activeCount/16 aktif",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CompactActionPill("Standar") {
                    onBeforeMutate("Metrik dikembalikan ke standar")
                    store.setOsdShowFps(true)
                    store.selectBatch(defaultNonFps)
                }
                CompactActionPill("Semua") {
                    onBeforeMutate("Semua 16 metrik diaktifkan")
                    store.setOsdShowFps(true)
                    store.selectBatch(allNonFps)
                }
                CompactActionPill("Hapus") {
                    onBeforeMutate("Semua metrik disembunyikan")
                    store.setOsdShowFps(false)
                    store.selectBatch(emptySet())
                }
            }
        }

        groups.forEach { group ->
            val groupSelectedCount = group.items.count {
                if (it.metric == HudMetric.FPS) osdConfig.showFps else it.metric.key in prefs.selected
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(group.icon, contentDescription = null, tint = group.accentColor, modifier = Modifier.size(16.dp))
                            Text(
                                text = group.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "$groupSelectedCount/${group.items.size}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.055f))

                    group.items.forEachIndexed { idx, item ->
                        val isChecked = if (item.metric == HudMetric.FPS) osdConfig.showFps else item.metric.key in prefs.selected
                        val toggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (item.metric == HudMetric.FPS) store.setOsdShowFps(!osdConfig.showFps)
                            else store.select(item.metric.key, !isChecked)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(value = isChecked, role = Role.Checkbox, onValueChange = { toggle() })
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colorScheme.primary,
                                    checkmarkColor = colorScheme.onPrimary,
                                    uncheckedColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            )
                            Text(
                                text = item.title,
                                fontSize = 12.5.sp,
                                fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isChecked) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.unit,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (isChecked) group.accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )
                        }
                        if (idx < group.items.lastIndex) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.04f),
                                modifier = Modifier.padding(start = 48.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionPill(label: String, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surfaceContainer,
        modifier = Modifier.heightIn(min = 44.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OsdStyleSubTab(
    osdConfig: HudOsdConfig,
    store: HudPreferencesStore,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val styleDirty = (osdConfig.layout != HudOsdLayout.VERTICAL && osdConfig.layout != HudOsdLayout.GRID2) ||
        osdConfig.colorScheme != HudOsdColorScheme.THRESHOLD ||
        osdConfig.graphMode != HudOsdGraphMode.LINE ||
        !osdConfig.zeroChrome ||
        abs(osdConfig.scale - 0.90f) >= 0.02f ||
        osdConfig.bgOpacity > 0.02f ||
        abs(osdConfig.textOpacity - 0.94f) >= 0.02f

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Gaya tampilan",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            SmartSectionResetChip(
                label = "Reset tampilan",
                visible = styleDirty,
                onClick = {
                    onBeforeMutate("Gaya tampilan dikembalikan ke awal")
                    store.resetOsdStyle()
                }
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OsdMiniLabel("Tata letak")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip(
                        label = "Tabel",
                        selected = osdConfig.layout == HudOsdLayout.VERTICAL || osdConfig.layout == HudOsdLayout.GRID2,
                        onClick = {
                            if (osdConfig.layout == HudOsdLayout.HORIZONTAL || osdConfig.layout == HudOsdLayout.PILL) {
                                store.setOsdLayout(HudOsdLayout.VERTICAL.key)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    OsdOptionChip("Baris", osdConfig.layout == HudOsdLayout.HORIZONTAL, { store.setOsdLayout(HudOsdLayout.HORIZONTAL.key) }, Modifier.weight(1f))
                    OsdOptionChip("Pill", osdConfig.layout == HudOsdLayout.PILL, { store.setOsdLayout(HudOsdLayout.PILL.key) }, Modifier.weight(1f))
                }

                OsdMiniLabel("Warna teks")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Otomatis", osdConfig.colorScheme == HudOsdColorScheme.THRESHOLD, { store.setOsdColorScheme(HudOsdColorScheme.THRESHOLD.key) }, Modifier.weight(1f))
                    OsdOptionChip("Per kategori", osdConfig.colorScheme == HudOsdColorScheme.NEON, { store.setOsdColorScheme(HudOsdColorScheme.NEON.key) }, Modifier.weight(1f))
                    OsdOptionChip("Putih polos", osdConfig.colorScheme == HudOsdColorScheme.MONO, { store.setOsdColorScheme(HudOsdColorScheme.MONO.key) }, Modifier.weight(1f))
                }

                OsdMiniLabel("Grafik frametime")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OsdOptionChip("Mati", osdConfig.graphMode == HudOsdGraphMode.OFF, { store.setOsdGraphMode(HudOsdGraphMode.OFF.key) }, Modifier.weight(1f))
                    OsdOptionChip("Garis", osdConfig.graphMode == HudOsdGraphMode.LINE, { store.setOsdGraphMode(HudOsdGraphMode.LINE.key) }, Modifier.weight(1f))
                    OsdOptionChip("Batang", osdConfig.graphMode == HudOsdGraphMode.BARS, { store.setOsdGraphMode(HudOsdGraphMode.BARS.key) }, Modifier.weight(1f))
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))

                OsdToggleRow(
                    title = "Sembunyikan judul",
                    subtitle = "Hilangkan bar judul dan tombol tutup pada monitor",
                    checked = osdConfig.zeroChrome,
                    onCheckedChange = { store.setOsdZeroChrome(it) }
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))

                SmartResetSliderRow(
                    label = "Ukuran teks",
                    valueText = "${String.format(java.util.Locale.US, "%.2f", osdConfig.scale)}×",
                    value = osdConfig.scale,
                    range = 0.55f..1.40f,
                    isDirty = abs(osdConfig.scale - 0.90f) >= 0.02f,
                    defaultLabel = "0.90×",
                    onValueChange = { store.setOsdScale((it * 20f).roundToInt() / 20f) },
                    onReset = { store.setOsdScale(0.90f) }
                )

                SmartResetSliderRow(
                    label = "Kepekatan latar",
                    valueText = if (osdConfig.bgOpacity <= 0.02f) "Transparan" else "${(osdConfig.bgOpacity * 100f).roundToInt()}%",
                    value = osdConfig.bgOpacity,
                    range = 0f..0.90f,
                    isDirty = osdConfig.bgOpacity > 0.02f,
                    defaultLabel = "Transparan",
                    onValueChange = { store.setOsdBgOpacity((it * 20f).roundToInt() / 20f) },
                    onReset = { store.setOsdBgOpacity(0.0f) }
                )

                SmartResetSliderRow(
                    label = "Opasitas teks",
                    valueText = "${(osdConfig.textOpacity * 100f).roundToInt()}%",
                    value = osdConfig.textOpacity,
                    range = 0.35f..1.00f,
                    isDirty = abs(osdConfig.textOpacity - 0.94f) >= 0.02f,
                    defaultLabel = "94%",
                    onValueChange = { store.setOsdTextOpacity((it * 100f).roundToInt() / 100f) },
                    onReset = { store.setOsdTextOpacity(0.94f) }
                )
            }
        }

        // Contextual Android 12+ FLAG_NOT_TOUCHABLE alpha cap notice (accurate condition!)
        AnimatedVisibility(
            visible = osdConfig.clickThrough && osdConfig.textOpacity > 0.80f,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = Color(0x1FE9BB6A),
                border = BorderStroke(0.7.dp, Color(0x55E9BB6A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = Color(0xFFF6D8A2),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Android 12+ membatasi opasitas jendela tembus sentuhan maksimal 80%. Nilai di atas 80% otomatis diredupkan sistem.",
                        fontSize = 11.sp,
                        color = Color(0xFFF6D8A2),
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun OsdPositionSubTab(
    prefs: HudPreferences,
    osdConfig: HudOsdConfig,
    store: HudPreferencesStore,
    isPortrait: Boolean,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val deviceIsPortrait = androidx.compose.ui.platform.LocalConfiguration.current.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val defX = if (isPortrait) OSD_DEFAULT_X_PORT else OSD_DEFAULT_X_LAND
    val defY = if (isPortrait) OSD_DEFAULT_Y_PORT else OSD_DEFAULT_Y_LAND
    val curX = if (isPortrait) prefs.osdPosXPort else prefs.osdPosXLand
    val curY = if (isPortrait) prefs.osdPosYPort else prefs.osdPosYLand
    val posFlagsDirty = !osdConfig.clickThrough || !osdConfig.bypassCutout || !osdConfig.bypassStatusBar
    val posDirty = abs(curX - defX) >= 0.008f || abs(curY - defY) >= 0.008f

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isPortrait != deviceIsPortrait) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0x1FE9BB6A),
                border = BorderStroke(0.7.dp, Color(0x55E9BB6A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = Color(0xFFF6D8A2), modifier = Modifier.size(16.dp))
                    Text(
                        text = "Anda sedang mengatur posisi ${if (isPortrait) "Potret" else "Lanskap"}, sementara layar aktif sekarang ${if (deviceIsPortrait) "Potret" else "Lanskap"}. Overlay aktif baru mengikuti setelah layar diputar.",
                        fontSize = 11.sp,
                        color = Color(0xFFF6D8A2),
                        lineHeight = 15.sp
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Sentuhan & batas layar",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            SmartSectionResetChip(
                label = "Reset",
                visible = posFlagsDirty,
                onClick = {
                    onBeforeMutate("Sentuhan & batas layar dikembalikan")
                    store.resetOsdPositionFlags()
                }
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                OsdToggleRow(
                    title = "Tembus sentuhan",
                    subtitle = "Sentuhan melewati monitor langsung ke tombol game",
                    checked = osdConfig.clickThrough,
                    onCheckedChange = { store.setOsdClickThrough(it) }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                OsdToggleRow(
                    title = "Lewati area kamera (notch)",
                    subtitle = "Monitor dapat menempel hingga tepi fisik layar",
                    checked = osdConfig.bypassCutout,
                    onCheckedChange = { store.setBypassCutout(it) }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                OsdToggleRow(
                    title = "Lewati bilah status",
                    subtitle = "Izinkan monitor tampil di area bilah status atas",
                    checked = osdConfig.bypassStatusBar,
                    onCheckedChange = { store.setBypassStatusBar(it) }
                )
            }
        }

        // 3×3 Anchor Dot Pad + Sliders
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Titik cepat (${if (isPortrait) "Potret" else "Lanskap"})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${(curX * 100f).roundToInt()}%, ${(curY * 100f).roundToInt()}%",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                // 3×3 Tactile Grid (>=44dp touch target per anchor)
                val xAnchors = listOf(defX, 0.50f, 0.985f)
                val yAnchors = listOf(defY, 0.50f, 0.985f)
                val rowNames = listOf("Atas", "Tengah", "Bawah")
                val colNames = listOf("Kiri", "Tengah", "Kanan")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.surfaceContainerLowest)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (r in 0..2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (c in 0..2) {
                                val ax = xAnchors[c]
                                val ay = yAnchors[r]
                                val isActive = abs(curX - ax) < 0.08f && abs(curY - ay) < 0.08f
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isActive) colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            store.setOsdPositionFraction(!isPortrait, ax, ay)
                                        }
                                        .semantics { contentDescription = "Tempatkan di ${rowNames[r]} ${colNames[c]}" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isActive) 12.dp else 8.dp)
                                            .clip(CircleShape)
                                            .background(if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                                    )
                                }
                            }
                        }
                    }
                }

                SmartResetSliderRow(
                    label = "Geser mendatar",
                    valueText = "${(curX * 100f).roundToInt()}%",
                    value = curX,
                    range = 0f..1f,
                    isDirty = abs(curX - defX) >= 0.008f,
                    defaultLabel = "${(defX * 100f).roundToInt()}%",
                    onValueChange = { store.setOsdPositionFraction(!isPortrait, it, curY) },
                    onReset = { store.setOsdPositionFraction(!isPortrait, defX, curY) }
                )

                SmartResetSliderRow(
                    label = "Geser vertikal",
                    valueText = "${(curY * 100f).roundToInt()}%",
                    value = curY,
                    range = 0f..1f,
                    isDirty = abs(curY - defY) >= 0.008f,
                    defaultLabel = "${(defY * 100f).roundToInt()}%",
                    onValueChange = { store.setOsdPositionFraction(!isPortrait, curX, it) },
                    onReset = { store.setOsdPositionFraction(!isPortrait, curX, defY) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            store.setOsdPositionFraction(!isPortrait, 0.96f, 0.86f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = "Uji di atas tombol",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            onBeforeMutate("Posisi OSD dikembalikan ke awal")
                            store.resetOsdPosition()
                        },
                        enabled = posDirty,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (posDirty) "Reset posisi" else "Posisi bawaan",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OsdMiniLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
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
        shape = RoundedCornerShape(11.dp),
        color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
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
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 14.5.sp)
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
