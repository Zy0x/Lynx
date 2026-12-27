package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudOsdCustomPreset
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_X_PORT
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_LAND
import com.noir.lynx.feature.hud.data.OSD_DEFAULT_Y_PORT
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun OsdStudioStyleTab(
    config: HudOsdConfig,
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val def = remember { HudOsdConfig() }
    val tints = remember { listOf("#0F1217", "#08080A", "#141218", "#111827", "#0F1D1A") }
    val styleDirty = config.layout != def.layout ||
        config.colorScheme != def.colorScheme ||
        config.showUnits != def.showUnits ||
        config.zeroChrome != def.zeroChrome ||
        config.headerText != def.headerText ||
        config.fontWeight != def.fontWeight ||
        config.haloStrength != def.haloStrength ||
        abs(config.scale - def.scale) >= 0.02f ||
        abs(config.bgOpacity - def.bgOpacity) >= 0.02f ||
        abs(config.textOpacity - def.textOpacity) >= 0.02f ||
        config.bgTintHex != def.bgTintHex ||
        config.cornerRadiusDp != def.cornerRadiusDp ||
        config.padHDp != def.padHDp ||
        abs(config.borderWidthDp - def.borderWidthDp) >= 0.1f ||
        config.osdAutoContrastMode != def.osdAutoContrastMode

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Gaya tampilan", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
            SmartSectionResetChip(
                label = "Reset tampilan",
                visible = styleDirty,
                onClick = {
                    onBeforeMutate("Gaya tampilan dikembalikan ke awal")
                    onUpdate {
                        it.copy(
                            layout = def.layout,
                            colorScheme = def.colorScheme,
                            showUnits = def.showUnits,
                            zeroChrome = def.zeroChrome,
                            headerText = def.headerText,
                            fontWeight = def.fontWeight,
                            haloStrength = def.haloStrength,
                            scale = def.scale,
                            bgOpacity = def.bgOpacity,
                            textOpacity = def.textOpacity,
                            bgTintHex = def.bgTintHex,
                            cornerRadiusDp = def.cornerRadiusDp,
                            padHDp = def.padHDp,
                            borderWidthDp = def.borderWidthDp,
                            osdAutoContrastMode = def.osdAutoContrastMode
                        )
                    }
                }
            )
        }

        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioLabel("Tata letak")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("Tabel", config.layout == HudOsdLayout.VERTICAL || config.layout == HudOsdLayout.GRID2, {
                        onUpdate { it.copy(layout = HudOsdLayout.VERTICAL) }
                    }, Modifier.weight(1f))
                    StudioPill("Baris", config.layout == HudOsdLayout.HORIZONTAL, {
                        onUpdate { it.copy(layout = HudOsdLayout.HORIZONTAL) }
                    }, Modifier.weight(1f))
                    StudioPill("Pill", config.layout == HudOsdLayout.PILL, {
                        onUpdate { it.copy(layout = HudOsdLayout.PILL) }
                    }, Modifier.weight(1f))
                }

                StudioLabel("Warna teks")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("Otomatis", config.colorScheme == HudOsdColorScheme.THRESHOLD, {
                        onUpdate { it.copy(colorScheme = HudOsdColorScheme.THRESHOLD) }
                    }, Modifier.weight(1f))
                    StudioPill("Kategori", config.colorScheme == HudOsdColorScheme.NEON, {
                        onUpdate { it.copy(colorScheme = HudOsdColorScheme.NEON) }
                    }, Modifier.weight(1f))
                    StudioPill("Putih", config.colorScheme == HudOsdColorScheme.MONO, {
                        onUpdate { it.copy(colorScheme = HudOsdColorScheme.MONO) }
                    }, Modifier.weight(1f))
                }

                var showContrastInfo by remember { mutableStateOf(false) }
                StudioInfoLabel(
                    text = "Kontras otomatis latar",
                    expanded = showContrastInfo,
                    onToggle = { showContrastInfo = !showContrastInfo }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("Manual", config.osdAutoContrastMode == HudAutoContrast.MODE_OFF, {
                        onUpdate { it.copy(osdAutoContrastMode = HudAutoContrast.MODE_OFF) }
                    }, Modifier.weight(1f))
                    StudioPill("Adaptif", config.osdAutoContrastMode == HudAutoContrast.MODE_ADAPTIVE, {
                        onUpdate { it.copy(osdAutoContrastMode = HudAutoContrast.MODE_ADAPTIVE) }
                    }, Modifier.weight(1f))
                    StudioPill("Latar asli", config.osdAutoContrastMode == HudAutoContrast.MODE_SAMPLE_ROOT, {
                        onUpdate { it.copy(osdAutoContrastMode = HudAutoContrast.MODE_SAMPLE_ROOT) }
                    }, Modifier.weight(1f))
                }
                AnimatedVisibility(visible = showContrastInfo) {
                    Text(
                        text = when (config.osdAutoContrastMode) {
                            HudAutoContrast.MODE_ADAPTIVE -> "0% beban GPU: latar kapsul adaptif + ketebalan tepi otomatis mengikuti kecerahan layar."
                            HudAutoContrast.MODE_SAMPLE_ROOT -> "Eksperimental (Root): membaca kecerahan area luar sekitar OSD tiap 1,8 dtk saat bermain, lalu menukar tinta gelap/terang otomatis."
                            else -> "Mengikuti opasitas latar & halo manual tanpa penyesuaian otomatis."
                        },
                        fontSize = 10.8.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.surfaceContainerLow)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                StudioSwitchRow("Tampilkan satuan", "°C, ms, M, G, W", config.showUnits) { v ->
                    onUpdate { it.copy(showUnits = v) }
                }
                StudioSwitchRow("Tampilkan judul", "Bar judul dan tombol tutup pada monitor", !config.zeroChrome) { show ->
                    onUpdate { it.copy(zeroChrome = !show) }
                }
                AnimatedVisibility(visible = !config.zeroChrome && config.layout != HudOsdLayout.PILL) {
                    OutlinedTextField(
                        value = config.headerText,
                        onValueChange = { txt -> onUpdate { it.copy(headerText = txt.take(16)) } },
                        label = { Text("Judul header", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                SmartResetSliderRow(
                    label = "Ukuran teks",
                    valueText = "${String.format(java.util.Locale.US, "%.2f", config.scale)}×",
                    value = config.scale,
                    range = 0.55f..1.40f,
                    step = 0.01f,
                    isDirty = abs(config.scale - def.scale) >= 0.008f,
                    defaultLabel = "0.90×",
                    onValueChange = { v -> onUpdate { it.copy(scale = ((v * 100f).roundToInt() / 100f).coerceIn(0.55f, 1.40f)) } },
                    onReset = { onUpdate { it.copy(scale = def.scale) } }
                )

                StudioLabel("Ketebalan font")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("Normal", config.fontWeight == 400, { onUpdate { it.copy(fontWeight = 400) } }, Modifier.weight(1f))
                    StudioPill("Sedang", config.fontWeight == 600, { onUpdate { it.copy(fontWeight = 600) } }, Modifier.weight(1f))
                    StudioPill("Tebal", config.fontWeight == 700, { onUpdate { it.copy(fontWeight = 700) } }, Modifier.weight(1f))
                }

                SmartResetSliderRow(
                    label = "Halo / Tepi teks",
                    valueText = "${config.haloStrength}%",
                    value = config.haloStrength.toFloat(),
                    range = 0f..100f,
                    step = 1f,
                    isDirty = config.haloStrength != def.haloStrength,
                    defaultLabel = "85%",
                    onValueChange = { v -> onUpdate { it.copy(haloStrength = v.roundToInt().coerceIn(0, 100)) } },
                    onReset = { onUpdate { it.copy(haloStrength = def.haloStrength) } }
                )
                SmartResetSliderRow(
                    label = "Kepekatan latar",
                    valueText = if (config.bgOpacity <= 0.005f) "Transparan" else "${(config.bgOpacity * 100f).roundToInt()}%",
                    value = config.bgOpacity,
                    range = 0f..0.90f,
                    step = 0.01f,
                    isDirty = config.bgOpacity > 0.005f,
                    defaultLabel = "Transparan",
                    onValueChange = { v -> onUpdate { it.copy(bgOpacity = ((v * 100f).roundToInt() / 100f).coerceIn(0f, 0.90f)) } },
                    onReset = { onUpdate { it.copy(bgOpacity = def.bgOpacity) } }
                )
                SmartResetSliderRow(
                    label = "Opasitas teks",
                    valueText = "${(config.textOpacity * 100f).roundToInt()}%",
                    value = config.textOpacity,
                    range = 0.35f..1.00f,
                    step = 0.01f,
                    isDirty = abs(config.textOpacity - def.textOpacity) >= 0.008f,
                    defaultLabel = "94%",
                    onValueChange = { v -> onUpdate { it.copy(textOpacity = ((v * 100f).roundToInt() / 100f).coerceIn(0.35f, 1.00f)) } },
                    onReset = { onUpdate { it.copy(textOpacity = def.textOpacity) } }
                )
                var showAlphaInfo by remember { mutableStateOf(false) }
                StudioInfoLabel(
                    text = "Warna latar",
                    expanded = showAlphaInfo,
                    onToggle = { showAlphaInfo = !showAlphaInfo }
                )
                AnimatedVisibility(visible = showAlphaInfo) {
                    Text(
                        text = "Batas opasitas Android 100% (80% saat Tembus sentuhan di Android 12+). Naikkan Halo / Tepi teks atau Kepekatan latar untuk teks lebih pekat.",
                        fontSize = 10.8.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.surfaceContainerLow)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                SwatchRow(
                    colors = tints,
                    selected = config.bgTintHex,
                    includeAuto = false,
                    onSelect = { hex -> onUpdate { it.copy(bgTintHex = hex) } }
                )

                SmartResetSliderRow(
                    label = "Sudut membulat",
                    valueText = "${config.cornerRadiusDp} dp",
                    value = config.cornerRadiusDp.toFloat(),
                    range = 0f..22f,
                    step = 1f,
                    isDirty = config.cornerRadiusDp != def.cornerRadiusDp,
                    defaultLabel = "8 dp",
                    onValueChange = { v -> onUpdate { it.copy(cornerRadiusDp = v.roundToInt().coerceIn(0, 22)) } },
                    onReset = { onUpdate { it.copy(cornerRadiusDp = def.cornerRadiusDp) } }
                )
                SmartResetSliderRow(
                    label = "Padding dalam",
                    valueText = "${config.padHDp} dp",
                    value = config.padHDp.toFloat(),
                    range = 2f..14f,
                    step = 1f,
                    isDirty = config.padHDp != def.padHDp,
                    defaultLabel = "7 dp",
                    onValueChange = { v -> onUpdate { it.copy(padHDp = v.roundToInt().coerceIn(2, 14)) } },
                    onReset = { onUpdate { it.copy(padHDp = def.padHDp) } }
                )
                SmartResetSliderRow(
                    label = "Tebal bingkai",
                    valueText = "${String.format(java.util.Locale.US, "%.1f", config.borderWidthDp)} dp",
                    value = config.borderWidthDp,
                    range = 0f..2f,
                    step = 0.1f,
                    isDirty = abs(config.borderWidthDp - def.borderWidthDp) >= 0.05f,
                    defaultLabel = "0.0 dp",
                    onValueChange = { v -> onUpdate { it.copy(borderWidthDp = ((v * 10f).roundToInt() / 10f).coerceIn(0f, 2f)) } },
                    onReset = { onUpdate { it.copy(borderWidthDp = def.borderWidthDp) } }
                )
            }
        }

        AnimatedVisibility(
            visible = config.clickThrough && config.textOpacity > 0.80f,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            StudioNotice(
                text = "Android 12+ membatasi opasitas jendela tembus sentuhan maksimal 80%. Nilai di atas 80% otomatis diredupkan sistem.",
                isWarn = true
            )
        }
    }
}

@Composable
internal fun OsdStudioGraphTab(
    config: HudOsdConfig,
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val def = remember { HudOsdConfig() }
    val dirty = config.graphMode != def.graphMode ||
        config.graphPos != def.graphPos ||
        config.graphHeightDp != def.graphHeightDp ||
        config.graphSamples != def.graphSamples ||
        config.graphScale != def.graphScale ||
        config.graphTargetFps != def.graphTargetFps ||
        config.graphMeta != def.graphMeta

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Grafik frametime", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
            SmartSectionResetChip(
                label = "Reset grafik",
                visible = dirty,
                onClick = {
                    onBeforeMutate("Pengaturan grafik dikembalikan ke awal")
                    onUpdate {
                        it.copy(
                            graphMode = def.graphMode,
                            graphPos = def.graphPos,
                            graphHeightDp = def.graphHeightDp,
                            graphSamples = def.graphSamples,
                            graphScale = def.graphScale,
                            graphTargetFps = def.graphTargetFps,
                            graphMeta = def.graphMeta
                        )
                    }
                }
            )
        }

        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioLabel("Mode grafik")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPill("Mati", config.graphMode == HudOsdGraphMode.OFF, { onUpdate { it.copy(graphMode = HudOsdGraphMode.OFF) } }, Modifier.weight(1f))
                    StudioPill("Garis", config.graphMode == HudOsdGraphMode.LINE, { onUpdate { it.copy(graphMode = HudOsdGraphMode.LINE) } }, Modifier.weight(1f))
                    StudioPill("Batang", config.graphMode == HudOsdGraphMode.BARS, { onUpdate { it.copy(graphMode = HudOsdGraphMode.BARS) } }, Modifier.weight(1f))
                }

                AnimatedVisibility(visible = config.graphMode != HudOsdGraphMode.OFF) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioLabel("Letak grafik")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioPill("Bawah", config.graphPos != "top", { onUpdate { it.copy(graphPos = "bottom") } }, Modifier.weight(1f))
                            StudioPill("Atas", config.graphPos == "top", { onUpdate { it.copy(graphPos = "top") } }, Modifier.weight(1f))
                        }

                        SmartResetSliderRow(
                            label = "Tinggi grafik",
                            valueText = "${config.graphHeightDp} dp",
                            value = config.graphHeightDp.toFloat(),
                            range = 10f..36f,
                            step = 1f,
                            isDirty = config.graphHeightDp != def.graphHeightDp,
                            defaultLabel = "18 dp",
                            onValueChange = { v -> onUpdate { it.copy(graphHeightDp = v.roundToInt().coerceIn(10, 36)) } },
                            onReset = { onUpdate { it.copy(graphHeightDp = def.graphHeightDp) } }
                        )

                        StudioLabel("Jumlah sampel")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(30, 60, 120).forEach { n ->
                                StudioPill("$n", config.graphSamples == n, { onUpdate { it.copy(graphSamples = n) } }, Modifier.weight(1f))
                            }
                        }

                        StudioLabel("Skala vertikal")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("auto" to "Auto", "16.6" to "16.6ms", "33.3" to "33.3ms", "50" to "50ms").forEach { (k, l) ->
                                StudioPill(l, config.graphScale == k, { onUpdate { it.copy(graphScale = k) } }, Modifier.weight(1f))
                            }
                        }

                        StudioLabel("Garis target FPS")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "Mati", 60 to "60", 90 to "90", 120 to "120").forEach { (fps, l) ->
                                StudioPill(l, config.graphTargetFps == fps, { onUpdate { it.copy(graphTargetFps = fps) } }, Modifier.weight(1f))
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        StudioSwitchRow("Tampilkan meta grafik", "Label sampel dan nilai frametime saat ini", config.graphMeta) { v ->
                            onUpdate { it.copy(graphMeta = v) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OsdStudioEdgeTab(
    config: HudOsdConfig,
    dockRight: Boolean,
    handleYLand: Float,
    handleYPort: Float,
    handleXLand: Float = 0.02f,
    handleXPort: Float = 0.02f,
    isGlobalScope: Boolean = true,
    isPortrait: Boolean,
    onSetDockRight: (Boolean) -> Unit,
    onSetHandleY: (Boolean, Float) -> Unit,
    onSetHandleX: (Boolean, Float) -> Unit = { _, _ -> },
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit,
    onResetEdge: () -> Unit,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val def = remember { HudOsdConfig() }
    val curY = if (isPortrait) handleYPort else handleYLand
    val curX = if (isPortrait) handleXPort else handleXLand
    val defY = if (isPortrait) 0.40f else 0.28f
    val handleColors = remember { listOf("#FFFFFF", "#D0BCFF", "#00F5A0", "#FBBF24", "#38BDF8") }
    val hiddenTiles = remember(config.drawerHiddenTilesCsv) { HudOsdPolicy.parseHiddenTiles(config.drawerHiddenTilesCsv) }
    val dirty = dockRight ||
        abs(handleYLand - 0.28f) >= 0.01f ||
        abs(handleYPort - 0.40f) >= 0.01f ||
        config.handleFreeFloat ||
        config.handleLocked ||
        !config.handleHideOnIme ||
        config.handleDockSide != def.handleDockSide ||
        config.handleWidthDp != def.handleWidthDp ||
        config.handleLengthDp != def.handleLengthDp ||
        config.handleOpacityPct != def.handleOpacityPct ||
        config.handleColorHex != def.handleColorHex ||
        config.handleFadeSec != def.handleFadeSec ||
        config.handleSingleTapAction != def.handleSingleTapAction ||
        config.handleDoubleTapAction != def.handleDoubleTapAction ||
        config.handleLongPressAction != def.handleLongPressAction ||
        config.handleSwipeInAction != def.handleSwipeInAction ||
        config.drawerBgOpacityPct != def.drawerBgOpacityPct ||
        config.drawerHiddenTilesCsv.isNotBlank() ||
        !config.bypassCutout || !config.bypassStatusBar

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Pegangan & bilah samping", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
            SmartSectionResetChip(
                label = "Reset bilah tepi",
                visible = dirty,
                onClick = {
                    onBeforeMutate("Bilah tepi dikembalikan ke awal")
                    onResetEdge()
                }
            )
        }

        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioLabel("Mode posisi pegangan")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EdgeDockTile("Tempel tepi", "Snap kiri / kanan", !config.handleFreeFloat, {
                        onUpdate { it.copy(handleFreeFloat = false) }
                    }, Modifier.weight(1f))
                    EdgeDockTile("Melayang bebas", "Geser bebas X & Y", config.handleFreeFloat, {
                        onUpdate { it.copy(handleFreeFloat = true) }
                    }, Modifier.weight(1f))
                }

                if (!config.handleFreeFloat) {
                    StudioLabel(if (isGlobalScope) "Sisi tepi layar (Global)" else "Sisi tepi layar (Aplikasi ini)")
                    if (isGlobalScope) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EdgeDockTile("Tepi kiri", "Menempel di sisi kiri", !dockRight, { onSetDockRight(false) }, Modifier.weight(1f))
                            EdgeDockTile("Tepi kanan", "Menempel di sisi kanan", dockRight, { onSetDockRight(true) }, Modifier.weight(1f))
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("global" to "Ikut Global", "left" to "Kiri", "right" to "Kanan").forEach { (k, l) ->
                                StudioPill(l, config.handleDockSide == k, { onUpdate { it.copy(handleDockSide = k) } }, Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    SmartResetSliderRow(
                        label = "Posisi mendatar (${if (isPortrait) "Potret" else "Lanskap"})",
                        valueText = "${(curX * 100f).roundToInt()}%",
                        value = curX,
                        range = 0f..1f,
                        step = 0.01f,
                        isDirty = abs(curX - 0.02f) >= 0.008f,
                        defaultLabel = "2%",
                        onValueChange = { onSetHandleX(!isPortrait, ((it * 100f).roundToInt() / 100f).coerceIn(0f, 1f)) },
                        onReset = { onSetHandleX(!isPortrait, 0.02f) }
                    )
                }

                SmartResetSliderRow(
                    label = "Posisi vertikal (${if (isPortrait) "Potret" else "Lanskap"})",
                    valueText = "${(curY * 100f).roundToInt()}%",
                    value = curY,
                    range = 0.05f..0.95f,
                    step = 0.01f,
                    isDirty = abs(curY - defY) >= 0.008f,
                    defaultLabel = "${(defY * 100f).roundToInt()}%",
                    onValueChange = { onSetHandleY(!isPortrait, ((it * 100f).roundToInt() / 100f).coerceIn(0.05f, 0.95f)) },
                    onReset = { onSetHandleY(!isPortrait, defY) }
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                StudioSwitchRow("Kunci posisi pegangan", "Cegah pegangan tergeser tak sengaja saat bermain", config.handleLocked) { v ->
                    onUpdate { it.copy(handleLocked = v) }
                }
                StudioSwitchRow("Sembunyikan saat keyboard muncul", "Agar tidak menutupi tombol kirim saat mengetik chat", config.handleHideOnIme) { v ->
                    onUpdate { it.copy(handleHideOnIme = v) }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                SmartResetSliderRow(
                    label = "Ketebalan pegangan",
                    valueText = "${config.handleWidthDp} dp",
                    value = config.handleWidthDp.toFloat(),
                    range = 3f..10f,
                    step = 1f,
                    isDirty = config.handleWidthDp != def.handleWidthDp,
                    defaultLabel = "5 dp",
                    onValueChange = { v -> onUpdate { it.copy(handleWidthDp = v.roundToInt().coerceIn(3, 10)) } },
                    onReset = { onUpdate { it.copy(handleWidthDp = def.handleWidthDp) } }
                )
                SmartResetSliderRow(
                    label = "Panjang pegangan",
                    valueText = "${config.handleLengthDp} dp",
                    value = config.handleLengthDp.toFloat(),
                    range = 36f..120f,
                    step = 1f,
                    isDirty = config.handleLengthDp != def.handleLengthDp,
                    defaultLabel = "56 dp",
                    onValueChange = { v -> onUpdate { it.copy(handleLengthDp = v.roundToInt().coerceIn(36, 120)) } },
                    onReset = { onUpdate { it.copy(handleLengthDp = def.handleLengthDp) } }
                )
                SmartResetSliderRow(
                    label = "Opasitas pegangan",
                    valueText = "${config.handleOpacityPct}%",
                    value = config.handleOpacityPct.toFloat(),
                    range = 20f..100f,
                    step = 1f,
                    isDirty = config.handleOpacityPct != def.handleOpacityPct,
                    defaultLabel = "85%",
                    onValueChange = { v -> onUpdate { it.copy(handleOpacityPct = v.roundToInt().coerceIn(20, 100)) } },
                    onReset = { onUpdate { it.copy(handleOpacityPct = def.handleOpacityPct) } }
                )

                StudioLabel("Warna pegangan")
                SwatchRow(handleColors, config.handleColorHex, includeAuto = false) { hex ->
                    onUpdate { it.copy(handleColorHex = hex) }
                }

                StudioLabel("Auto-fade saat diam")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Mati", 3 to "3 dtk", 5 to "5 dtk", 10 to "10 dtk").forEach { (sec, l) ->
                        StudioPill(l, config.handleFadeSec == sec, { onUpdate { it.copy(handleFadeSec = sec) } }, Modifier.weight(1f))
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                StudioSwitchRow("Lewati area kamera (notch)", "Pegangan menempel tepat di tepi fisik layar", config.bypassCutout) { v ->
                    onUpdate { it.copy(bypassCutout = v) }
                }
                StudioSwitchRow("Lewati bilah status", "Panel terbuka penuh setinggi layar mendatar", config.bypassStatusBar) { v ->
                    onUpdate { it.copy(bypassStatusBar = v) }
                }
            }
        }

        // Gestures card
        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioLabel("Aksi gestur pegangan")
                GesturePickerRow("Ketuk 1×", config.handleSingleTapAction, HudOsdPolicy.HANDLE_ACTIONS) { act ->
                    onUpdate { it.copy(handleSingleTapAction = act) }
                }
                GesturePickerRow("Ketuk 2×", config.handleDoubleTapAction, HudOsdPolicy.HANDLE_ACTIONS) { act ->
                    onUpdate { it.copy(handleDoubleTapAction = act) }
                }
                GesturePickerRow("Tekan tahan", config.handleLongPressAction, HudOsdPolicy.HANDLE_LONG_PRESS_ACTIONS) { act ->
                    onUpdate { it.copy(handleLongPressAction = act) }
                }
                GesturePickerRow("Geser masuk", config.handleSwipeInAction, HudOsdPolicy.HANDLE_ACTIONS) { act ->
                    onUpdate { it.copy(handleSwipeInAction = act) }
                }
                if (config.handleDoubleTapAction != "none") {
                    Text(
                        text = "Saat Ketuk 2× aktif, Ketuk 1× menunggu ±250 ms untuk membedakan ketuk ganda.",
                        fontSize = 10.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 13.5.sp
                    )
                }
            }
        }

        // Expanded Drawer Customization card
        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioLabel("Panel sidebar (saat dibuka)")
                SmartResetSliderRow(
                    label = "Opasitas latar panel",
                    valueText = "${config.drawerBgOpacityPct}%",
                    value = config.drawerBgOpacityPct.toFloat(),
                    range = 65f..100f,
                    step = 1f,
                    isDirty = config.drawerBgOpacityPct != def.drawerBgOpacityPct,
                    defaultLabel = "94%",
                    onValueChange = { v -> onUpdate { it.copy(drawerBgOpacityPct = v.roundToInt().coerceIn(65, 100)) } },
                    onReset = { onUpdate { it.copy(drawerBgOpacityPct = def.drawerBgOpacityPct) } }
                )
                StudioLabel("Tombol cepat yang tampil")
                HudOsdPolicy.DRAWER_QUICK_TILES.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (key, label) ->
                            val visible = key !in hiddenTiles
                            StudioPill(
                                label = label,
                                selected = visible,
                                onClick = {
                                    onUpdate { it.copy(drawerHiddenTilesCsv = HudOsdPolicy.toggleHiddenTile(it.drawerHiddenTilesCsv, key)) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        StudioNotice(
            text = "Tahan 220 ms pada pegangan untuk geser cepat (bergetar saat pindah sisi). Posisi Lanskap (${(handleYLand * 100f).roundToInt()}%) dan Potret (${(handleYPort * 100f).roundToInt()}%) terpisah.",
            isWarn = false
        )
    }
}

@Composable
private fun GesturePickerRow(
    label: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selectedKey }?.second ?: "Mati"

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
        Box {
            Surface(
                onClick = { menuOpen = true },
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.8.dp, if (menuOpen) colorScheme.primary else Color.White.copy(alpha = 0.08f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(selectedLabel, fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface, maxLines = 1)
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                }
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colorScheme.surfaceContainerHigh
            ) {
                options.forEach { (k, title) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (k == selectedKey) FontWeight.Bold else FontWeight.Normal,
                                color = if (k == selectedKey) colorScheme.primary else colorScheme.onSurface
                            )
                        },
                        trailingIcon = if (k == selectedKey) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(15.dp)) }
                        } else null,
                        onClick = {
                            menuOpen = false
                            onSelect(k)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun OsdStudioPerfTab(
    config: HudOsdConfig,
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioLabel("Laju pembaruan telemetri")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(250L to "250ms", 500L to "500ms", 750L to "750ms", 1000L to "1 dtk", 2000L to "2 dtk").forEach { (ms, l) ->
                        StudioPill(l, config.telemetryPollMs == ms, { onUpdate { it.copy(telemetryPollMs = ms) } }, Modifier.weight(1f))
                    }
                }
                StudioNotice(
                    text = when {
                        config.telemetryPollMs <= 250L -> "Responsif tinggi — beban CPU sedikit lebih tinggi saat OSD tampil."
                        config.telemetryPollMs >= 1000L -> "Sangat hemat CPU & baterai untuk pemakaian harian jangka panjang."
                        else -> "Seimbang antara respons angka FPS dan efisiensi baterai."
                    },
                    isWarn = false,
                    isOk = config.telemetryPollMs >= 1000L
                )
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                StudioSwitchRow("Otomatis sembunyi di Home", "Sembunyikan OSD saat di launcher agar tidak menutupi ikon", config.autoHideLauncher) { v ->
                    onUpdate { it.copy(autoHideLauncher = v) }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                StudioSwitchRow("Redup otomatis saat diam", "Turunkan opasitas OSD saat tidak ada frame game aktif", config.autoDimIdle) { v ->
                    onUpdate { it.copy(autoDimIdle = v) }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                StudioSwitchRow("Jeda pembacaan saat tertutup", "0 polling saat bilah tepi & OSD tidak ditampilkan", config.pauseOnClosed) { v ->
                    onUpdate { it.copy(pauseOnClosed = v) }
                }
            }
        }
    }
}

@Composable
internal fun OsdStudioMetricsTab(
    config: HudOsdConfig,
    groups: List<MetricGroupUi>,
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var openMetricKey by remember { mutableStateOf<String?>(null) }
    val activeSpecs = remember(config.selectedKeys, config.showFps, config.orderCsv) { HudOsdPolicy.activeSpecs(config) }
    val overrides = remember(config.metricOverridesJson) { HudOsdPolicy.parseMetricOverrides(config.metricOverridesJson) }
    val allNonFps = remember { HudOsdPolicy.catalog.map { it.metric.key }.filter { it != HudMetric.FPS.key }.toSet() }
    val defaultNonFps = remember { HudOsdConfig.DEFAULT_RTSS_KEYS - HudMetric.FPS.key }
    val swatches = remember { listOf("", "#00F5A0", "#38BDF8", "#D0BCFF", "#FBBF24", "#FB923C", "#FF4D6A", "#FFFFFF") }

    val updateOverride: (String, (HudOsdMetricOverride) -> HudOsdMetricOverride) -> Unit = { key, fn ->
        val cur = overrides.toMutableMap()
        cur[key] = fn(cur[key] ?: HudOsdMetricOverride())
        onUpdate { it.copy(metricOverridesJson = HudOsdPolicy.serializeMetricOverrides(cur)) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${activeSpecs.size}/16 aktif",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniHeaderPill("Standar") {
                    onBeforeMutate("Metrik dikembalikan ke standar")
                    onUpdate { it.copy(showFps = true, selectedKeys = defaultNonFps) }
                }
                MiniHeaderPill("Semua") {
                    onBeforeMutate("Semua 16 metrik diaktifkan")
                    onUpdate { it.copy(showFps = true, selectedKeys = allNonFps) }
                }
                MiniHeaderPill("Hapus") {
                    onBeforeMutate("Semua metrik disembunyikan")
                    onUpdate { it.copy(showFps = false, selectedKeys = emptySet()) }
                }
            }
        }

        groups.forEach { group ->
            val groupSelectedCount = group.items.count {
                if (it.metric == HudMetric.FPS) config.showFps else it.metric.key in config.selectedKeys
            }
            Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(group.icon, contentDescription = null, tint = group.accentColor, modifier = Modifier.size(16.dp))
                            Text(group.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                        }
                        Text("$groupSelectedCount/${group.items.size}", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.055f))

                    group.items.forEachIndexed { idx, item ->
                        val key = item.metric.key
                        val checked = if (item.metric == HudMetric.FPS) config.showFps else key in config.selectedKeys
                        val ov = overrides[key] ?: HudOsdMetricOverride()
                        val expanded = openMetricKey == key
                        val defThresh = remember(item.metric) { HudOsdPolicy.defaultThresholdPair(item.metric) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(value = checked, role = Role.Checkbox, onValueChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { cur ->
                                        if (item.metric == HudMetric.FPS) cur.copy(showFps = !cur.showFps)
                                        else {
                                            val next = cur.selectedKeys.toMutableSet()
                                            if (checked) next.remove(key) else next.add(key)
                                            cur.copy(selectedKeys = next)
                                        }
                                    }
                                })
                                .padding(start = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = colorScheme.primary,
                                    checkmarkColor = colorScheme.onPrimary,
                                    uncheckedColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            )
                            Text(
                                text = item.title + if (ov.label.isNotBlank()) " (${ov.label})" else "",
                                fontSize = 12.2.sp,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (checked) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.unit,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (checked) group.accentColor else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                            IconButton(
                                onClick = { openMetricKey = if (expanded) null else key },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "Atur ${item.title}" }
                            ) {
                                Icon(
                                    Icons.Rounded.Settings,
                                    contentDescription = null,
                                    tint = if (expanded) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        AnimatedVisibility(visible = expanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = ov.label,
                                        onValueChange = { txt -> updateOverride(key) { it.copy(label = txt.take(8)) } },
                                        label = { Text("Label pendek", fontSize = 10.5.sp) },
                                        placeholder = { Text(item.unit, fontSize = 11.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StudioPill(
                                        label = if (ov.hideUnit) "Satuan mati" else "Satuan tampil",
                                        selected = ov.hideUnit,
                                        onClick = { updateOverride(key) { it.copy(hideUnit = !it.hideUnit) } },
                                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                                    )
                                }

                                StudioLabel("Warna khusus")
                                SwatchRow(swatches, ov.colorHex, includeAuto = true) { hex ->
                                    updateOverride(key) { it.copy(colorHex = hex) }
                                }

                                if (defThresh != null) {
                                    var warnStr by remember(key, ov.warn) { mutableStateOf(ov.warn?.toString() ?: "") }
                                    var critStr by remember(key, ov.crit) { mutableStateOf(ov.crit?.toString() ?: "") }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = warnStr,
                                            onValueChange = { s ->
                                                warnStr = s
                                                updateOverride(key) { it.copy(warn = s.toDoubleOrNull()) }
                                            },
                                            label = { Text("Kuning (${defThresh.first})", fontSize = 10.sp) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = critStr,
                                            onValueChange = { s ->
                                                critStr = s
                                                updateOverride(key) { it.copy(crit = s.toDoubleOrNull()) }
                                            },
                                            label = { Text("Merah (${defThresh.second})", fontSize = 10.sp) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = {
                                        val cur = overrides.toMutableMap()
                                        cur.remove(key)
                                        onUpdate { it.copy(metricOverridesJson = HudOsdPolicy.serializeMetricOverrides(cur)) }
                                    }) {
                                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reset metrik", fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        if (idx < group.items.lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.04f), modifier = Modifier.padding(start = 48.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OsdCustomPresetsSection(
    config: HudOsdConfig,
    presets: List<HudOsdCustomPreset>,
    activeCustomId: String?,
    onApplyCustom: (HudOsdCustomPreset) -> Unit,
    onSaveCustom: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onImportJson: (HudOsdConfig) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var showSaveDialog by remember { mutableStateOf(false) }
    var showJsonDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var jsonText by remember { mutableStateOf("") }
    var jsonError by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Preset kustom (${presets.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniHeaderPill("JSON") {
                    jsonText = HudOsdPolicy.toJson(config).toString(2)
                    jsonError = ""
                    showJsonDialog = true
                }
                Surface(
                    onClick = { newName = ""; showSaveDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.primaryContainer,
                    modifier = Modifier.heightIn(min = 38.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
                        Text("Simpan", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                    }
                }
            }
        }

        if (presets.isNotEmpty()) {
            presets.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { preset ->
                        val isSel = activeCustomId == preset.id
                        Surface(
                            onClick = { onApplyCustom(preset) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) colorScheme.primaryContainer.copy(alpha = 0.45f) else colorScheme.surfaceContainer,
                            border = BorderStroke(if (isSel) 1.3.dp else 0.7.dp, if (isSel) colorScheme.primary else Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(end = 24.dp)) {
                                    Text(preset.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(preset.subtitle, fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable { onDeleteCustom(preset.id) }
                                        .semantics { contentDescription = "Hapus preset ${preset.name}" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    if (showSaveDialog) {
        ModalBottomSheet(
            onDismissRequest = { showSaveDialog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Simpan preset kustom", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(24) },
                    label = { Text("Nama preset") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioPill("Batal", false, { showSaveDialog = false }, Modifier.weight(1f))
                    StudioPill("Simpan", true, {
                        onSaveCustom(newName.trim().ifEmpty { "Preset Kustom" })
                        showSaveDialog = false
                    }, Modifier.weight(1f))
                }
            }
        }
    }

    if (showJsonDialog) {
        ModalBottomSheet(
            onDismissRequest = { showJsonDialog = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Ekspor / Impor JSON", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                }
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it; jsonError = "" },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.5.sp),
                    modifier = Modifier.fillMaxWidth().height(190.dp)
                )
                if (jsonError.isNotEmpty()) Text(jsonError, fontSize = 11.sp, color = Color(0xFFF2B8B5))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioPill("Tutup", false, { showJsonDialog = false }, Modifier.weight(1f))
                    StudioPill("Terapkan", true, {
                        runCatching {
                            val parsed = HudOsdPolicy.fromJson(JSONObject(jsonText), config)
                            onImportJson(parsed)
                            showJsonDialog = false
                        }.onFailure {
                            jsonError = "JSON tidak valid. Periksa formatnya."
                        }
                    }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun OsdStudioPositionTab(
    config: HudOsdConfig,
    curX: Float,
    curY: Float,
    isPortrait: Boolean,
    onSetPos: (Float, Float) -> Unit,
    onResetPos: () -> Unit,
    onUpdate: ((HudOsdConfig) -> HudOsdConfig) -> Unit,
    onBeforeMutate: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val deviceIsPortrait = LocalConfiguration.current.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val defX = if (isPortrait) OSD_DEFAULT_X_PORT else OSD_DEFAULT_X_LAND
    val defY = if (isPortrait) OSD_DEFAULT_Y_PORT else OSD_DEFAULT_Y_LAND
    val posDirty = abs(curX - defX) >= 0.008f || abs(curY - defY) >= 0.008f

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isPortrait != deviceIsPortrait) {
            StudioNotice(
                text = "Mengatur posisi ${if (isPortrait) "Potret" else "Lanskap"}, sementara layar aktif sekarang ${if (deviceIsPortrait) "Potret" else "Lanskap"}.",
                isWarn = true
            )
        }
        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                StudioSwitchRow("Tembus sentuhan", "Sentuhan melewati monitor langsung ke tombol game", config.clickThrough) { v ->
                    onUpdate { it.copy(clickThrough = v) }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                StudioSwitchRow("Lewati area kamera (notch)", "Monitor dapat menempel hingga tepi fisik layar", config.bypassCutout) { v ->
                    onUpdate { it.copy(bypassCutout = v) }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                StudioSwitchRow("Lewati bilah status", "Izinkan monitor tampil di area bilah status atas", config.bypassStatusBar) { v ->
                    onUpdate { it.copy(bypassStatusBar = v) }
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Titik cepat (${if (isPortrait) "Potret" else "Lanskap"})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    Text("${(curX * 100f).roundToInt()}%, ${(curY * 100f).roundToInt()}%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurfaceVariant)
                }
                val xAnchors = listOf(0.0f, 0.50f, 1.0f)
                val yAnchors = listOf(0.0f, 0.50f, 1.0f)
                val rowNames = listOf("Atas", "Tengah", "Bawah")
                val colNames = listOf("Kiri", "Tengah", "Kanan")
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorScheme.surfaceContainerLowest).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (r in 0..2) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            for (c in 0..2) {
                                val ax = xAnchors[c]; val ay = yAnchors[r]
                                val isActive = abs(curX - ax) < 0.08f && abs(curY - ay) < 0.08f
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isActive) colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                                        .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSetPos(ax, ay) }
                                        .semantics { contentDescription = "Tempatkan di ${rowNames[r]} ${colNames[c]}" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier.size(if (isActive) 12.dp else 8.dp).clip(CircleShape)
                                            .background(if (isActive) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                                    )
                                }
                            }
                        }
                    }
                }
                SmartResetSliderRow(
                    label = "Geser mendatar", valueText = "${(curX * 100f).roundToInt()}%", value = curX, range = 0f..1f,
                    step = 0.01f,
                    isDirty = abs(curX - defX) >= 0.008f, defaultLabel = "${(defX * 100f).roundToInt()}%",
                    onValueChange = { onSetPos(((it * 100f).roundToInt() / 100f).coerceIn(0f, 1f), curY) }, onReset = { onSetPos(defX, curY) }
                )
                SmartResetSliderRow(
                    label = "Geser vertikal", valueText = "${(curY * 100f).roundToInt()}%", value = curY, range = 0f..1f,
                    step = 0.01f,
                    isDirty = abs(curY - defY) >= 0.008f, defaultLabel = "${(defY * 100f).roundToInt()}%",
                    onValueChange = { onSetPos(curX, ((it * 100f).roundToInt() / 100f).coerceIn(0f, 1f)) }, onReset = { onSetPos(curX, defY) }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioPill("Uji di atas tombol", false, { onSetPos(0.96f, 0.86f) }, Modifier.weight(1f))
                    TextButton(
                        onClick = { onBeforeMutate("Posisi OSD dikembalikan ke awal"); onResetPos() },
                        enabled = posDirty,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (posDirty) "Reset posisi" else "Posisi bawaan", fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchRow(
    colors: List<String>,
    selected: String,
    includeAuto: Boolean,
    onSelect: (String) -> Unit
) {
    val normSel = selected.uppercase()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        colors.forEach { hex ->
            val isSel = normSel == hex.uppercase()
            val bgModifier = if (hex.isEmpty() && includeAuto) {
                Modifier.background(Brush.linearGradient(listOf(Color(0xFF00F5A0), Color(0xFF38BDF8), Color(0xFFFBBF24))))
            } else {
                Modifier.background(Color(HudOsdPolicy.parseHexColorArgb(hex, 0xFF0F1217L)))
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(hex) }
                    .semantics { contentDescription = if (hex.isEmpty()) "Warna otomatis" else "Warna $hex" },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .then(bgModifier)
                        .border(if (isSel) 2.dp else 1.dp, if (isSel) Color.White else Color.White.copy(alpha = 0.20f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSel && hex.isNotEmpty()) {
                        val isLight = hex.uppercase() in setOf("#FFFFFF", "#FBBF24", "#00F5A0", "#D0BCFF")
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = if (isLight) Color(0xFF1A1624) else Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EdgeDockTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 54.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(title, fontSize = 12.2.sp, fontWeight = FontWeight.Bold, color = if (selected) colorScheme.onPrimary else colorScheme.onSurface, maxLines = 1)
            Text(subtitle, fontSize = 10.sp, color = if (selected) colorScheme.onPrimary.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun StudioLabel(text: String) {
    Text(text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StudioInfoLabel(text: String, expanded: Boolean, onToggle: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurfaceVariant)
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (expanded) colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                .border(0.9.dp, if (expanded) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = if (expanded) "Sembunyikan penjelasan $text" else "Lihat penjelasan $text",
                tint = if (expanded) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun StudioPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
                fontSize = 11.2.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniHeaderPill(label: String, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(10.dp), color = colorScheme.surfaceContainer, modifier = Modifier.heightIn(min = 44.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StudioSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 10.8.sp, color = colorScheme.onSurfaceVariant, lineHeight = 14.sp)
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
private fun StudioNotice(text: String, isWarn: Boolean, isOk: Boolean = false) {
    val bg = when {
        isWarn -> Color(0x1FE9BB6A)
        isOk -> Color(0x1F7DDA9B)
        else -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f)
    }
    val border = when {
        isWarn -> Color(0x55E9BB6A)
        isOk -> Color(0x557DDA9B)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val fg = when {
        isWarn -> Color(0xFFF6D8A2)
        isOk -> Color(0xFFA7F3D0)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(13.dp), color = bg, border = BorderStroke(0.7.dp, border), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (isWarn) Icons.Rounded.WarningAmber else Icons.Rounded.Info, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Text(text, fontSize = 11.sp, color = fg, lineHeight = 15.sp)
        }
    }
}
