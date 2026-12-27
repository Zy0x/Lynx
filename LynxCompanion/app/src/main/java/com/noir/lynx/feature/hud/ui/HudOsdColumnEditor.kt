package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.SafeSlider
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Scalable Focused Column Editor (1:1 port of approved HTML reference):
 * - Side-by-side column map (K1..KN) so 1-4 columns stay calm & scannable even on 360dp.
 * - Single active column list with 1-line rows (`↑ / ↓ / ⇄`), all >=44x44dp.
 * - Roomy bottom sheets to move/hide metrics or add hidden metrics directly into active column.
 * - Collapsible `Format & jarak` accordion with smart inline `↺` slider resets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OsdColumnCustomizationCard(
    config: HudOsdConfig,
    store: HudPreferencesStore,
    activeCol: Int,
    onSelectCol: (Int) -> Unit,
    onBeforeMutate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onMutateConfig: (((HudOsdConfig) -> HudOsdConfig) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val columns = remember(config) { HudOsdPolicy.resolveColumns(config) }
    val colCount = config.columns.coerceIn(1, 4)
    val safeActiveCol = activeCol.coerceIn(0, colCount - 1)
    val curItems = columns.getOrElse(safeActiveCol) { emptyList() }
    val hasCustomPlan = config.columnPlanCsv.isNotBlank()
    val applyCfg: ((HudOsdConfig) -> HudOsdConfig) -> Unit = { fn ->
        if (onMutateConfig != null) onMutateConfig(fn)
        else store.applyOsdConfigGlobal(fn(HudOsdConfig.fromPreferences(store.read())))
    }

    var formatOpen by rememberSaveable { mutableStateOf(false) }
    var movingSpecKey by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }

    val activeKeySet = remember(config.selectedKeys, config.showFps) {
        HudOsdPolicy.activeSpecs(config).map { it.metric.key }.toSet()
    }
    val hiddenSpecs = remember(activeKeySet) {
        HudOsdPolicy.catalog.filter { it.metric.key !in activeKeySet }
    }

    val colFmtDirty = config.columnAlign != HudOsdColumnAlign.BETWEEN ||
        config.labelMode != HudOsdLabelMode.SHORT ||
        !config.tidyGrid ||
        !config.columnDivider ||
        config.rowDivider ||
        config.columnGapDp != 9 ||
        config.rowGapDp != 2 ||
        config.colMinWidthDp != 68

    val alignLabel = when (config.columnAlign) {
        HudOsdColumnAlign.BETWEEN -> "Terpisah"
        HudOsdColumnAlign.LEFT -> "Kiri"
        HudOsdColumnAlign.RIGHT -> "Kanan"
        HudOsdColumnAlign.STACKED -> "Bertumpuk"
    }
    val modeLabel = when (config.labelMode) {
        HudOsdLabelMode.SHORT -> "Ringkas"
        HudOsdLabelMode.FULL -> "Lengkap"
        HudOsdLabelMode.VALUE_ONLY -> "Angka"
    }

    val chevAngle by animateFloatAsState(
        targetValue = if (formatOpen) 180f else 0f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
        label = "colFmtChev"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (config.layout == HudOsdLayout.HORIZONTAL || config.layout == HudOsdLayout.PILL) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0x1FE9BB6A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tata letak Baris/Pill memakai 1 baris horizontal. Pengaturan 1–4 kolom aktif pada tata letak Tabel.",
                    fontSize = 11.5.sp,
                    color = Color(0xFFF6D8A2),
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // 1. Column Count selector (1 | 2 | 3 | 4)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Jumlah kolom",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (count in 1..4) {
                        ColumnOptionPill(
                            label = "$count",
                            selected = colCount == count,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                applyCfg { it.copy(columns = count, columnPlanCsv = "") }
                                if (safeActiveCol >= count) onSelectCol(count - 1)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Column Map Header + Smart "Bagi otomatis"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    hasCustomPlan -> "Susunan kustom · $colCount kolom"
                    colCount > 1 -> "Pilih kolom untuk diedit"
                    else -> "Urutan metrik"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            SmartSectionResetChip(
                label = "Bagi otomatis",
                visible = hasCustomPlan,
                onClick = {
                    onBeforeMutate("Susunan kolom kembali otomatis")
                    applyCfg { it.copy(columnPlanCsv = "") }
                }
            )
        }

        // 3. Side-by-side Column Map (K1..KN)
        if (colCount > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                columns.forEachIndexed { ci, items ->
                    val isSel = ci == safeActiveCol
                    val sub = formatColumnPreviewSummary(items, compact = colCount >= 3)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectCol(ci)
                        },
                        shape = RoundedCornerShape(13.dp),
                        color = if (isSel) colorScheme.primary else colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .semantics {
                                contentDescription = "Pilih Kolom ${ci + 1}, ${items.size} metrik"
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (colCount <= 2) "Kolom ${ci + 1}" else "K${ci + 1}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) colorScheme.onPrimary else colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (isSel) colorScheme.onPrimary.copy(alpha = 0.18f)
                                            else Color.White.copy(alpha = 0.10f)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "${items.size}",
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSel) colorScheme.onPrimary else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = sub,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSel) colorScheme.onPrimary.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Focused Active Column Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Isi Kolom ${safeActiveCol + 1}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "${curItems.size} metrik" + if (colCount > 1) " · disorot di pratinjau" else "",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    if (colCount > 1) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colorScheme.primary.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "K${safeActiveCol + 1}/$colCount",
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                        }
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                if (curItems.isEmpty()) {
                    Text(
                        text = "Kolom ${safeActiveCol + 1} masih kosong. Tambah metrik atau pindahkan dari kolom lain.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp)
                    )
                } else {
                    curItems.forEachIndexed { idx, spec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(start = 14.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.tidyLabel,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = spec.fullLabel,
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        applyCfg { it.copy(columnPlanCsv = HudOsdPolicy.moveMetricInColumn(it, spec.metric.key, -1)) }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Naikkan ${spec.fullLabel}", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        applyCfg { it.copy(columnPlanCsv = HudOsdPolicy.moveMetricInColumn(it, spec.metric.key, 1)) }
                                    },
                                    enabled = idx < curItems.lastIndex,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Turunkan ${spec.fullLabel}", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        movingSpecKey = spec.metric.key
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Atur posisi ${spec.fullLabel}", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (idx < curItems.lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                        }
                    }
                }

                if (hiddenSpecs.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clickable { showAddSheet = true }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Tambah metrik ke Kolom ${safeActiveCol + 1} (${hiddenSpecs.size} tersedia)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 5. Collapsible Format & Jarak Accordion (with smart inline slider resets!)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { formatOpen = !formatOpen }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Format & jarak",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "$alignLabel · $modeLabel · ${config.columnGapDp} dp",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (formatOpen) "Tutup format & jarak" else "Buka format & jarak",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevAngle }
                    )
                }

                AnimatedVisibility(visible = formatOpen) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ColumnMiniLabel("Perataan isi kolom")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ColumnOptionPill("Terpisah", config.columnAlign == HudOsdColumnAlign.BETWEEN, { applyCfg { it.copy(columnAlign = HudOsdColumnAlign.BETWEEN) } }, Modifier.weight(1f))
                                ColumnOptionPill("Kiri", config.columnAlign == HudOsdColumnAlign.LEFT, { applyCfg { it.copy(columnAlign = HudOsdColumnAlign.LEFT) } }, Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ColumnOptionPill("Kanan", config.columnAlign == HudOsdColumnAlign.RIGHT, { applyCfg { it.copy(columnAlign = HudOsdColumnAlign.RIGHT) } }, Modifier.weight(1f))
                                ColumnOptionPill("Bertumpuk", config.columnAlign == HudOsdColumnAlign.STACKED, { applyCfg { it.copy(columnAlign = HudOsdColumnAlign.STACKED) } }, Modifier.weight(1f))
                            }

                            ColumnMiniLabel("Gaya label")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ColumnOptionPill("Ringkas", config.labelMode == HudOsdLabelMode.SHORT, { applyCfg { it.copy(labelMode = HudOsdLabelMode.SHORT) } }, Modifier.weight(1f))
                                ColumnOptionPill("Lengkap", config.labelMode == HudOsdLabelMode.FULL, { applyCfg { it.copy(labelMode = HudOsdLabelMode.FULL) } }, Modifier.weight(1f))
                                ColumnOptionPill("Angka", config.labelMode == HudOsdLabelMode.VALUE_ONLY, { applyCfg { it.copy(labelMode = HudOsdLabelMode.VALUE_ONLY) } }, Modifier.weight(1f))
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            ColumnSwitchRow(
                                title = "Pasangkan otomatis (2 kolom)",
                                subtitle = "Sejajarkan FPS, suhu, beban & daya",
                                checked = config.tidyGrid,
                                onCheckedChange = { checked ->
                                    applyCfg { it.copy(tidyGrid = checked, columnPlanCsv = "") }
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                            ColumnSwitchRow(
                                title = "Garis pemisah kolom",
                                subtitle = "Garis vertikal tipis antar kolom",
                                checked = config.columnDivider,
                                onCheckedChange = { checked -> applyCfg { it.copy(columnDivider = checked) } }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                            ColumnSwitchRow(
                                title = "Garis pemisah baris",
                                subtitle = "Garis horizontal tipis antar baris",
                                checked = config.rowDivider,
                                onCheckedChange = { checked -> applyCfg { it.copy(rowDivider = checked) } }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                            SmartResetSliderRow(
                                label = "Jarak antar kolom",
                                valueText = "${config.columnGapDp} dp",
                                value = config.columnGapDp.toFloat(),
                                range = 4f..20f,
                                step = 1f,
                                isDirty = config.columnGapDp != 9,
                                defaultLabel = "9 dp",
                                onValueChange = { v -> applyCfg { it.copy(columnGapDp = v.roundToInt().coerceIn(4, 20)) } },
                                onReset = {
                                    onBeforeMutate("Jarak kolom kembali 9 dp")
                                    applyCfg { it.copy(columnGapDp = 9) }
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                            SmartResetSliderRow(
                                label = "Jarak antar baris",
                                valueText = "${config.rowGapDp} dp",
                                value = config.rowGapDp.toFloat(),
                                range = 0f..8f,
                                step = 1f,
                                isDirty = config.rowGapDp != 2,
                                defaultLabel = "2 dp",
                                onValueChange = { v -> applyCfg { it.copy(rowGapDp = v.roundToInt().coerceIn(0, 8)) } },
                                onReset = {
                                    onBeforeMutate("Jarak baris kembali 2 dp")
                                    applyCfg { it.copy(rowGapDp = 2) }
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
                            SmartResetSliderRow(
                                label = "Lebar minimum kolom",
                                valueText = "${config.colMinWidthDp} dp",
                                value = config.colMinWidthDp.toFloat(),
                                range = 44f..116f,
                                step = 1f,
                                isDirty = config.colMinWidthDp != 68,
                                defaultLabel = "68 dp",
                                onValueChange = { v -> applyCfg { it.copy(colMinWidthDp = v.roundToInt().coerceIn(44, 116)) } },
                                onReset = {
                                    onBeforeMutate("Lebar minimum kolom kembali 68 dp")
                                    applyCfg { it.copy(colMinWidthDp = 68) }
                                }
                            )

                            if (colFmtDirty) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    SmartSectionResetChip(
                                        label = "Reset format & jarak",
                                        visible = true,
                                        onClick = {
                                            onBeforeMutate("Format & jarak kolom dipulihkan")
                                            applyCfg {
                                                it.copy(
                                                    columnAlign = HudOsdColumnAlign.BETWEEN,
                                                    labelMode = HudOsdLabelMode.SHORT,
                                                    tidyGrid = true,
                                                    columnDivider = true,
                                                    rowDivider = false,
                                                    columnGapDp = 9,
                                                    rowGapDp = 2,
                                                    colMinWidthDp = 68
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Move / Hide Bottom Sheet
    val moveKey = movingSpecKey
    if (moveKey != null) {
        val spec = HudOsdPolicy.catalog.firstOrNull { it.metric.key == moveKey }
        val curIdx = columns.indexOfFirst { list -> list.any { it.metric.key == moveKey } }
        if (spec != null) {
            ModalBottomSheet(
                onDismissRequest = { movingSpecKey = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Atur \"${spec.fullLabel}\"",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = if (colCount > 1) "Saat ini di Kolom ${curIdx + 1} — pilih tujuan" else "Kelola tampilan metrik ini",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    if (colCount > 1) {
                        columns.forEachIndexed { ci, items ->
                            val isHere = ci == curIdx
                            Surface(
                                onClick = {
                                    onBeforeMutate("${spec.tidyLabel} dipindah ke Kolom ${ci + 1}")
                                    applyCfg { it.copy(columnPlanCsv = HudOsdPolicy.moveMetricToColumn(it, moveKey, ci)) }
                                    onSelectCol(ci)
                                    movingSpecKey = null
                                },
                                shape = RoundedCornerShape(13.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = if (isHere) BorderStroke(1.2.dp, colorScheme.primary) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Kolom ${ci + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                        Text(
                                            "${formatColumnPreviewSummary(items, compact = false)} (${items.size})",
                                            fontSize = 10.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isHere) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(colorScheme.primary.copy(alpha = 0.14f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Aktif", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                        }
                                    } else {
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            onBeforeMutate("${spec.tidyLabel} disembunyikan")
                            applyCfg { cur ->
                                if (spec.metric == HudMetric.FPS) cur.copy(showFps = false)
                                else cur.copy(selectedKeys = cur.selectedKeys - spec.metric.key)
                            }
                            movingSpecKey = null
                        },
                        shape = RoundedCornerShape(13.dp),
                        color = Color(0x1AF08080),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Sembunyikan dari OSD", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF6B3B3))
                            Icon(Icons.Rounded.Close, contentDescription = null, tint = Color(0xFFF6B3B3), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    // Add Hidden Metric Directly Into Active Column Sheet
    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Tambah ke Kolom ${safeActiveCol + 1}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = if (hiddenSpecs.isNotEmpty()) "Ketuk metrik untuk langsung dimasukkan" else "Semua metrik sudah aktif",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    hiddenSpecs.forEach { spec ->
                        Surface(
                            onClick = {
                                onBeforeMutate("${spec.tidyLabel} ditambah ke Kolom ${safeActiveCol + 1}")
                                applyCfg { cur ->
                                    val nextCfg = if (spec.metric == HudMetric.FPS) cur.copy(showFps = true)
                                    else cur.copy(selectedKeys = cur.selectedKeys + spec.metric.key)
                                    nextCfg.copy(columnPlanCsv = HudOsdPolicy.moveMetricToColumn(nextCfg, spec.metric.key, safeActiveCol))
                                }
                                showAddSheet = false
                            },
                            shape = RoundedCornerShape(13.dp),
                            color = colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${spec.tidyLabel} · ${spec.fullLabel}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colorScheme.primary.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "+ K${safeActiveCol + 1}",
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatColumnPreviewSummary(items: List<HudOsdMetricSpec>, compact: Boolean): String {
    if (items.isEmpty()) return "Kosong"
    if (compact) return if (items.size == 1) items[0].tidyLabel else "${items[0].tidyLabel} +${items.size - 1}"
    val codes = items.take(2).joinToString(" · ") { it.tidyLabel }
    return if (items.size > 2) "$codes +${items.size - 2}" else codes
}

/**
 * Shared Fullscreen / Camera Notch / Status Bar bypass settings card.
 * Controls edge-to-edge placement for both the HUD Sidebar handle/panel and Monitor OSD.
 */
@Composable
internal fun OsdFullscreenNotchCard(
    bypassCutout: Boolean,
    bypassStatusBar: Boolean,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            ColumnSwitchRow(
                title = "Lewati area kamera (notch)",
                subtitle = "Pegangan menempel tepat di tepi layar (0 px)",
                checked = bypassCutout,
                onCheckedChange = { store.setBypassCutout(it) }
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.055f))
            ColumnSwitchRow(
                title = "Lewati bilah status",
                subtitle = "Panel terbuka penuh setinggi layar mendatar",
                checked = bypassStatusBar,
                onCheckedChange = { store.setBypassStatusBar(it) }
            )
        }
    }
}

/**
 * Swipe-safe precision slider row with:
 * - Flanking `−` / `+` 44×44 dp stepper buttons (exact 1-unit `step`, hold to auto-repeat).
 * - `SafeSlider` pointer ownership + `LocalOsdPagerSwipeGuard` lock so horizontal dragging
 *   or tapping steppers NEVER accidentally switches `HorizontalPager` tabs (vertical scroll still works!).
 * - Smart inline `↺` reset button (hidden when at default) + double-tap value reset.
 */
@Composable
internal fun SmartResetSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    isDirty: Boolean,
    defaultLabel: String,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit,
    step: Float = 1f,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val swipeGuard = LocalOsdPagerSwipeGuard.current
    val safeStep = step.takeIf { it.isFinite() && it > 0f } ?: 1f
    val clampedValue = value.coerceIn(range.start, range.endInclusive)
    val latestValue by rememberUpdatedState(clampedValue)
    val latestOnChange by rememberUpdatedState(onValueChange)

    val stepBy: (Float) -> Unit = { delta ->
        val next = (kotlin.math.round(((latestValue + delta) - range.start) / safeStep) * safeStep + range.start)
            .coerceIn(range.start, range.endInclusive)
        if (kotlin.math.abs(next - latestValue) >= safeStep * 0.1f) {
            latestOnChange(next)
        }
    }

    val guardMod = if (swipeGuard != null && enabled) {
        Modifier.pointerInput(swipeGuard, enabled) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val release = swipeGuard.acquire()
                try {
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                    } while (ev.changes.any { it.pressed })
                } finally {
                    release()
                }
            }
        }
    } else Modifier

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(visible = isDirty && enabled) {
                    IconButton(
                        onClick = onReset,
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = "Reset $label ke $defaultLabel" }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                Text(
                    text = valueText,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    modifier = Modifier.pointerInput(isDirty, enabled, onReset) {
                        detectTapGestures(onDoubleTap = { if (isDirty && enabled) onReset() })
                    }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(guardMod),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SliderStepperButton(
                isIncrement = false,
                enabled = enabled && clampedValue > range.start + safeStep * 0.1f,
                contentDesc = "Kurangi $label",
                onTick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    stepBy(-safeStep)
                }
            )
            SafeSlider(
                value = clampedValue,
                onValueChange = { raw ->
                    val snapped = (kotlin.math.round((raw - range.start) / safeStep) * safeStep + range.start)
                        .coerceIn(range.start, range.endInclusive)
                    latestOnChange(snapped)
                },
                valueRange = range,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = colorScheme.primary,
                    activeTrackColor = colorScheme.primary,
                    inactiveTrackColor = colorScheme.surfaceContainerHighest
                ),
                modifier = Modifier.weight(1f)
            )
            SliderStepperButton(
                isIncrement = true,
                enabled = enabled && clampedValue < range.endInclusive - safeStep * 0.1f,
                contentDesc = "Tambah $label",
                onTick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    stepBy(safeStep)
                }
            )
        }
    }
}

@Composable
private fun SliderStepperButton(
    isIncrement: Boolean,
    enabled: Boolean,
    contentDesc: String,
    onTick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val latestOnTick by rememberUpdatedState(onTick)
    val latestEnabled by rememberUpdatedState(enabled)
    var isHeld by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { isHeld = false }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            !enabled -> colorScheme.surfaceContainerLow
            isHeld -> colorScheme.primaryContainer
            else -> colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            0.8.dp,
            if (isHeld) colorScheme.primary else Color.White.copy(alpha = if (enabled) 0.09f else 0.03f)
        ),
        modifier = Modifier
            .size(44.dp)
            .semantics { contentDescription = contentDesc }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHeld = true
                    latestOnTick()
                    val repeatJob = scope.launch {
                        delay(360L)
                        while (isHeld && latestEnabled) {
                            latestOnTick()
                            delay(55L)
                        }
                    }
                    try {
                        do {
                            val ev = awaitPointerEvent()
                        } while (ev.changes.any { it.pressed })
                    } finally {
                        isHeld = false
                        repeatJob.cancel()
                    }
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isIncrement) Icons.Rounded.Add else Icons.Rounded.Remove,
                contentDescription = null,
                tint = when {
                    !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                    isHeld -> colorScheme.onPrimaryContainer
                    else -> colorScheme.onSurface
                },
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

/** Smart per-section reset chip (hidden when section is already at defaults). */
@Composable
internal fun SmartSectionResetChip(
    label: String,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.heightIn(min = 44.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 11.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ColumnMiniLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ColumnOptionPill(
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
private fun ColumnSwitchRow(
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
            Text(subtitle, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 14.sp)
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
