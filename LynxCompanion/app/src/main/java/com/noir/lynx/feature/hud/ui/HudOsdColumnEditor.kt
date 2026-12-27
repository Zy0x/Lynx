package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlin.math.roundToInt

/**
 * Deep column customization card for the modular RTSS / MangoHud Pin Monitor OSD:
 * 1..4 columns, cell alignment, label density, spacing sliders, dividers, and
 * explicit per-column metric assignment & ordering.
 */
@Composable
internal fun OsdColumnCustomizationCard(
    config: HudOsdConfig,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var showColumnPlan by rememberSaveable { mutableStateOf(false) }
    val columns = remember(config) { HudOsdPolicy.resolveColumns(config) }
    val hasCustomPlan = config.columnPlanCsv.isNotBlank()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Kustomisasi Kolom",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = if (hasCustomPlan) "${config.columns} Kolom · Kustom" else "${config.columns} Kolom · Otomatis",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary
                )
            }

            if (config.layout == HudOsdLayout.HORIZONTAL || config.layout == HudOsdLayout.PILL) {
                Text(
                    text = "Mode Baris/Pill memakai 1 baris horizontal. Jumlah kolom berlaku pada tata letak Vertikal atau Grid.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.5.sp
                )
            }

            // Column Count: 1 | 2 | 3 | 4
            ColumnMiniLabel("Jumlah Kolom")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (count in 1..4) {
                    ColumnOptionPill(
                        label = "$count",
                        selected = config.columns == count,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            store.setOsdColumns(count)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Alignment inside each cell
            ColumnMiniLabel("Perataan Isi Kolom")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColumnOptionPill("Terpisah", config.columnAlign == HudOsdColumnAlign.BETWEEN, { store.setOsdColumnAlign(HudOsdColumnAlign.BETWEEN.key) }, Modifier.weight(1f))
                ColumnOptionPill("Kiri", config.columnAlign == HudOsdColumnAlign.LEFT, { store.setOsdColumnAlign(HudOsdColumnAlign.LEFT.key) }, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColumnOptionPill("Kanan", config.columnAlign == HudOsdColumnAlign.RIGHT, { store.setOsdColumnAlign(HudOsdColumnAlign.RIGHT.key) }, Modifier.weight(1f))
                ColumnOptionPill("Bertumpuk", config.columnAlign == HudOsdColumnAlign.STACKED, { store.setOsdColumnAlign(HudOsdColumnAlign.STACKED.key) }, Modifier.weight(1f))
            }

            // Label Density
            ColumnMiniLabel("Gaya Label")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ColumnOptionPill("Ringkas", config.labelMode == HudOsdLabelMode.SHORT, { store.setOsdLabelMode(HudOsdLabelMode.SHORT.key) }, Modifier.weight(1f))
                ColumnOptionPill("Lengkap", config.labelMode == HudOsdLabelMode.FULL, { store.setOsdLabelMode(HudOsdLabelMode.FULL.key) }, Modifier.weight(1f))
                ColumnOptionPill("Angka", config.labelMode == HudOsdLabelMode.VALUE_ONLY, { store.setOsdLabelMode(HudOsdLabelMode.VALUE_ONLY.key) }, Modifier.weight(1f))
            }

            // Dividers
            ColumnSwitchRow(
                title = "Garis Pemisah Kolom",
                subtitle = "Tampilkan garis vertikal tipis antar kolom",
                checked = config.columnDivider,
                onCheckedChange = { store.setOsdColumnDivider(it) }
            )
            ColumnSwitchRow(
                title = "Garis Pemisah Baris",
                subtitle = "Tampilkan garis horizontal tipis antar baris",
                checked = config.rowDivider,
                onCheckedChange = { store.setOsdRowDivider(it) }
            )

            // Spacing Sliders
            ColumnSliderRow(
                label = "Jarak Antar Kolom",
                valueText = "${config.columnGapDp} dp",
                value = config.columnGapDp.toFloat(),
                range = 4f..20f,
                onValueChange = { store.setOsdColumnGapDp(it.roundToInt()) }
            )
            ColumnSliderRow(
                label = "Jarak Antar Baris",
                valueText = "${config.rowGapDp} dp",
                value = config.rowGapDp.toFloat(),
                range = 0f..8f,
                onValueChange = { store.setOsdRowGapDp(it.roundToInt()) }
            )

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            // Expandable Per-Column Assignment Editor
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showColumnPlan = !showColumnPlan }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Atur Isi Tiap Kolom",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Pindahkan metrik antar Kolom 1–${config.columns} dan atur urutannya",
                        fontSize = 10.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (showColumnPlan) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (showColumnPlan) "Tutup" else "Buka",
                    tint = colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = showColumnPlan) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    columns.forEachIndexed { colIdx, colItems ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surfaceContainerHigh)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Kolom ${colIdx + 1}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary
                                )
                                Text(
                                    text = "${colItems.size} metrik",
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }

                            if (colItems.isEmpty()) {
                                Text(
                                    text = "Kosong — pindahkan metrik ke kolom ini",
                                    fontSize = 10.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            } else {
                                colItems.forEachIndexed { itemIdx, spec ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colorScheme.surfaceContainer)
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "${spec.tidyLabel} · ${spec.fullLabel}",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                IconButton(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        store.setOsdColumnPlanCsv(
                                                            HudOsdPolicy.moveMetricInColumn(config, spec.metric.key, -1)
                                                        )
                                                    },
                                                    enabled = itemIdx > 0,
                                                    modifier = Modifier.size(44.dp)
                                                ) {
                                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Naik", modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        store.setOsdColumnPlanCsv(
                                                            HudOsdPolicy.moveMetricInColumn(config, spec.metric.key, 1)
                                                        )
                                                    },
                                                    enabled = itemIdx < colItems.lastIndex,
                                                    modifier = Modifier.size(44.dp)
                                                ) {
                                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Turun", modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                        if (config.columns > 1) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                for (targetCol in 0 until config.columns) {
                                                    ColumnOptionPill(
                                                        label = "K${targetCol + 1}",
                                                        selected = targetCol == colIdx,
                                                        onClick = {
                                                            if (targetCol != colIdx) {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                store.setOsdColumnPlanCsv(
                                                                    HudOsdPolicy.moveMetricToColumn(config, spec.metric.key, targetCol)
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (hasCustomPlan) {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                store.resetOsdColumnPlan()
                            },
                            modifier = Modifier
                                .align(Alignment.End)
                                .heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset Susunan Kolom", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared Fullscreen / Notch / Status Bar bypass settings card.
 * Controls edge-to-edge placement for both the HUD Sidebar handle/panel and the RTSS Pin Monitor OSD.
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
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Layar Penuh, Notch & Status Bar",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            ColumnSwitchRow(
                title = "Tembus Area Notch / Kamera",
                subtitle = "Bilah samping & overlay menempel hingga tepi fisik layar tanpa celah notch",
                checked = bypassCutout,
                onCheckedChange = { store.setBypassCutout(it) }
            )
            ColumnSwitchRow(
                title = "Tembus Status Bar",
                subtitle = "Overlay dapat naik penuh ke bagian atas layar pada mode landscape & fullscreen",
                checked = bypassStatusBar,
                onCheckedChange = { store.setBypassStatusBar(it) }
            )
        }
    }
}

@Composable
private fun ColumnMiniLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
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
        color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.7f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) 1.dp else 0.7.dp,
            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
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
private fun ColumnSliderRow(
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
