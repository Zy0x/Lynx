package com.noir.lynx.feature.hud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.addins.HudFocusSession
import com.noir.lynx.feature.hud.addins.HudGameConsole
import com.noir.lynx.feature.hud.addins.HudTapPoint
import com.noir.lynx.feature.hud.addins.MagicPointCodec
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.combo.TouchShareParser
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ============================================================
// SHARED DETAIL CARD PRIMITIVES
// ============================================================

@Composable
private fun AddonDetailHeroCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    active: Boolean,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (active) 1.dp else 0.8.dp,
            if (active) colorScheme.primary.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (active) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = if (active) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.5.sp
                        )
                    }
                }
                if (checked != null && onCheckedChange != null) {
                    Switch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (active) semantic.safe.copy(alpha = 0.14f) else colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    0.7.dp,
                    if (active) semantic.safe.copy(alpha = 0.4f) else colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (active) semantic.safe else colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                    Text(
                        text = statusLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) semantic.safe else colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AddonToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 14.5.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.heightIn(min = 48.dp)
        )
    }
}

// ============================================================
// EXCLUSIVE DETAIL 3: SMART COMBO & MACRO
// ============================================================

@Composable
internal fun ComboAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val combos = remember(prefs.macroCombosRaw) { MacroComboCodec.parseList(prefs.macroCombosRaw) }
    var selectedId by rememberSaveable { mutableStateOf(combos.firstOrNull()?.id ?: "c1") }
    val activeCombo = combos.firstOrNull { it.id == selectedId } ?: combos.first()
    var nameDraft by rememberSaveable(activeCombo.id, activeCombo.name) { mutableStateOf(activeCombo.name) }
    var shareInput by rememberSaveable(activeCombo.id) { mutableStateOf("") }

    fun commitCombos(updated: List<com.noir.lynx.feature.hud.combo.MacroCombo>) {
        store.setMacroCombosRaw(MacroComboCodec.encodeList(updated))
    }

    fun updateActive(next: com.noir.lynx.feature.hud.combo.MacroCombo) {
        val list = combos.toMutableList()
        val idx = list.indexOfFirst { it.id == next.id }
        if (idx >= 0) list[idx] = next else list.add(next)
        commitCombos(list)
    }

    val enabledCount = combos.count { it.enabled }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.TouchApp,
            title = "Kombo & Makro Sentuh",
            subtitle = "Kelola preset makro, jeda ulang, dan kode TouchShare; rekam koordinat langsung dari game lewat Sidebar HUD.",
            statusLabel = if (enabledCount > 0) "$enabledCount kombo aktif di HUD · ${combos.size} tersimpan" else "Semua pemicu nonaktif · ${combos.size} preset",
            active = enabledCount > 0
        )

        val legacyPoints = remember(prefs.magicPointsRaw) { MagicPointCodec.parsePoints(prefs.magicPointsRaw) }
        if (legacyPoints.isNotEmpty() && !prefs.magicPointsRaw.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(0.8.dp, colorScheme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Titik Ketuk Tersimpan Lama (${legacyPoints.size} titik)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "Ketuk Otomatis (Auto-Tap) kini digabung ke Kombo & Makro Sentuh. Pindahkan titik lama (interval ${prefs.magicIntervalMs} ms) ke slot kombo baru agar bisa dijalankan lewat Sidebar → Combo.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val nextBase = MacroComboCodec.nextCombo(combos)
                                val migratedTaps = legacyPoints.mapIndexed { idx, pt ->
                                    com.noir.lynx.feature.hud.combo.RecordedTouch(
                                        xRatio = pt.xRatio.coerceIn(0.01f, 0.99f),
                                        yRatio = pt.yRatio.coerceIn(0.01f, 0.99f),
                                        delayBeforeMs = if (idx == 0) 0L else prefs.magicIntervalMs.toLong().coerceIn(50L, 30_000L)
                                    )
                                }
                                val migrated = nextBase.copy(
                                    name = prefs.magicComboName.ifBlank { nextBase.name },
                                    loopDelayMs = prefs.magicIntervalMs.toLong().coerceIn(50L, 30_000L),
                                    taps = migratedTaps
                                )
                                commitCombos(combos + migrated)
                                selectedId = migrated.id
                                store.setMagicPointsRaw("")
                            },
                            enabled = combos.size < 10,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Text("Pindahkan ke Slot Kombo", fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { store.setMagicPointsRaw("") },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text("Abaikan", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }

        // Slot Selector + Add Button
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Slot Kombo (${combos.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    FilledTonalButton(
                        onClick = {
                            val next = MacroComboCodec.nextCombo(combos)
                            commitCombos(combos + next)
                            selectedId = next.id
                        },
                        enabled = combos.size < 10,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tambah Slot", fontSize = 11.5.sp)
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    combos.forEach { combo ->
                        val isSelected = combo.id == activeCombo.id
                        Surface(
                            onClick = { selectedId = combo.id },
                            shape = CircleShape,
                            color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isSelected) 1.dp else 0.7.dp,
                                if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = combo.displayBadge,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                if (combo.enabled) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(LocalLynxSemanticColors.current.safe)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active Combo Editor
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Konfigurasi ${activeCombo.displayBadge}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Surface(shape = CircleShape, color = colorScheme.surfaceContainerHigh) {
                        Text(
                            text = "${activeCombo.taps.size} titik tap",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                AddonToggleOptionRow(
                    title = "Tampilkan Pemicu ${activeCombo.displayBadge} di Game",
                    subtitle = "Tombol mengambang aktif saat HUD berjalan",
                    checked = activeCombo.enabled,
                    onCheckedChange = { updateActive(activeCombo.copy(enabled = it)) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it.take(24) },
                        label = { Text("Nama Kombo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = { updateActive(activeCombo.copy(name = nameDraft.trim().ifBlank { activeCombo.name })) },
                        enabled = nameDraft.isNotBlank() && nameDraft.trim() != activeCombo.name,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Simpan", fontSize = 11.5.sp)
                    }
                }

                // Execution Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        ExecutionMode.ONE_SHOT to "Sekali Jalan",
                        ExecutionMode.HOLD_LOOP to "Tahan Ulang"
                    ).forEach { (mode, label) ->
                        val chosen = activeCombo.executionMode == mode
                        Surface(
                            onClick = { updateActive(activeCombo.copy(executionMode = mode)) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (chosen) 1.dp else 0.7.dp,
                                if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                    color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (activeCombo.executionMode == ExecutionMode.HOLD_LOOP) {
                    LynxSlider(
                        label = "Jeda Antar Ulang (Loop)",
                        value = activeCombo.loopDelayMs.toFloat().coerceIn(50f, 1000f),
                        onValueChange = { updateActive(activeCombo.copy(loopDelayMs = it.roundToInt().toLong())) },
                        valueRange = 50f..1000f,
                        displayValue = "${activeCombo.loopDelayMs} ms",
                        formatDisplay = { "${it.roundToInt()} ms" },
                        accentColor = colorScheme.primary
                    )
                }

                if (combos.size > 1) {
                    OutlinedButton(
                        onClick = {
                            val remaining = combos.filterNot { it.id == activeCombo.id }
                            commitCombos(remaining)
                            selectedId = remaining.first().id
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalLynxSemanticColors.current.danger),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hapus Slot ${activeCombo.displayBadge}", fontSize = 12.sp)
                    }
                }
            }
        }

        // TouchShare Import / Export
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "TouchShare (Ekspor & Impor)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                FilledTonalButton(
                    onClick = {
                        val exported = TouchShareParser.exportToString(activeCombo)
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText("Lynx Combo", exported)
                        )
                        Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Kode ${activeCombo.displayBadge} disalin"), Toast.LENGTH_SHORT).show()
                    },
                    enabled = activeCombo.taps.isNotEmpty(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salin Kode TouchShare", fontSize = 12.sp)
                }

                OutlinedTextField(
                    value = shareInput,
                    onValueChange = { shareInput = it },
                    label = { Text("Tempel Kode LYNX-COMBO#1#...") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val imported = TouchShareParser.importFromString(shareInput, activeCombo.id)
                        if (imported != null) {
                            updateActive(imported)
                            shareInput = ""
                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Kombo berhasil diimpor"), Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Kode TouchShare tidak valid"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = shareInput.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Text("Terapkan Kode ke ${activeCombo.displayBadge}", fontSize = 12.sp)
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 4: ZONE TOUCH & LIVE SAMPLING CANVAS
// ============================================================

private data class LiveCanvasStroke(
    val id: Int,
    val pos: Offset,
    val trail: List<Offset>
)

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ZoneTouchAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val hostView = LocalView.current
    val repo = remember(context) { HudLabRepository(context) }

    var touchStatus by remember { mutableStateOf(HudTouchStatus()) }
    LaunchedEffect(Unit) {
        touchStatus = runCatching { repo.probeTouchBoost() }.getOrDefault(HudTouchStatus())
    }

    var sample by remember { mutableStateOf(HudTouchSample()) }
    var strokes by remember { mutableStateOf<List<LiveCanvasStroke>>(emptyList()) }
    var resetToken by remember { mutableIntStateOf(0) }
    var showFullscreenPad by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(hostView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            hostView.requestUnbufferedDispatch(MotionEvent.ACTION_MOVE)
        }
        onDispose { }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.Gamepad,
            title = "Zona Sentuh & Respons",
            subtitle = "Kurangi debounce hardware layar sentuh dan naikkan prioritas sentuhan saat sesi game berjalan.",
            statusLabel = when {
                !prefs.touchEsportsEnabled -> "Nonaktif · Mode bawaan OEM"
                touchStatus.capability == HudCapability.READY -> "Aktif · ${touchStatus.backendLabel.ifBlank { "Kernel Input Siap" }}"
                touchStatus.capability == HudCapability.NEEDS_ROOT -> "Butuh Akses Root untuk Node Kernel"
                else -> "Siap Sinkronisasi ke Layanan HUD"
            },
            active = prefs.touchEsportsEnabled,
            checked = prefs.touchEsportsEnabled,
            onCheckedChange = store::setTouchEsportsEnabled
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Parameter Respons Sentuh",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                AddonToggleOptionRow(
                    title = "Boost Sampling Rate & Prioritas Thread",
                    subtitle = "Menurunkan debounce panel sentuh & mempercepat InputReader/Dispatcher",
                    checked = prefs.touchSamplingBoost,
                    onCheckedChange = store::setTouchSamplingBoost
                )
            }
        }

        // Live Interactive Multi-Touch Canvas Tester
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Uji Respons & Sampling Sentuh Langsung",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showFullscreenPad = true },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Perluas layar penuh",
                                tint = colorScheme.primary
                            )
                        }
                        TextButton(
                            onClick = {
                                strokes = emptyList()
                                sample = HudTouchSample()
                                resetToken++
                            },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text("Reset", fontSize = 11.5.sp)
                        }
                    }
                }

                // Live Telemetry Pill Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniMetricBox(
                        label = "Polling Rate",
                        value = sample.rateHz?.let { "$it Hz" } ?: "—",
                        highlight = sample.rateHz != null,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricBox(
                        label = "Interval",
                        value = sample.intervalMs?.let { "${String.format("%.1f", it)} ms" } ?: "—",
                        highlight = sample.intervalMs != null,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricBox(
                        label = "Multi-Touch",
                        value = "${sample.activeFingers} / maks ${sample.maxFingers}",
                        highlight = sample.maxFingers > 0,
                        modifier = Modifier.weight(1f)
                    )
                }

                TouchResponseCanvasPad(
                    strokes = strokes,
                    sample = sample,
                    resetToken = resetToken,
                    onUpdate = { nextStrokes, nextSample ->
                        strokes = nextStrokes
                        sample = nextSample
                    },
                    hostView = hostView,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )
            }
        }
    }

    if (showFullscreenPad) {
        Dialog(
            onDismissRequest = { showFullscreenPad = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(
                color = colorScheme.background,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    TouchResponseCanvasPad(
                        strokes = strokes,
                        sample = sample,
                        resetToken = resetToken,
                        onUpdate = { nextStrokes, nextSample ->
                            strokes = nextStrokes
                            sample = nextSample
                        },
                        hostView = hostView,
                        hintText = "Geser satu atau beberapa jari bebas di seluruh layar",
                        modifier = Modifier.fillMaxSize()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricBox(
                            label = "Polling",
                            value = sample.rateHz?.let { "$it Hz" } ?: "—",
                            highlight = sample.rateHz != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Interval",
                            value = sample.intervalMs?.let { "${String.format("%.1f", it)} ms" } ?: "—",
                            highlight = sample.intervalMs != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Jari",
                            value = "${sample.activeFingers}/${sample.maxFingers}",
                            highlight = sample.maxFingers > 0,
                            modifier = Modifier.weight(0.85f)
                        )
                        Surface(
                            onClick = {
                                strokes = emptyList()
                                sample = HudTouchSample()
                                resetToken++
                            },
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = colorScheme.onSurface)
                            }
                        }
                        Surface(
                            onClick = { showFullscreenPad = false },
                            shape = CircleShape,
                            color = colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.FullscreenExit, contentDescription = "Tutup layar penuh", tint = colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TouchResponseCanvasPad(
    strokes: List<LiveCanvasStroke>,
    sample: HudTouchSample,
    resetToken: Int = 0,
    onUpdate: (List<LiveCanvasStroke>, HudTouchSample) -> Unit,
    hostView: android.view.View,
    modifier: Modifier = Modifier,
    hintText: String = "Sentuh & geser jari bebas di area ini (halaman tidak akan ikut tergulir)"
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val currentSample by rememberUpdatedState(sample)
    val currentOnUpdate by rememberUpdatedState(onUpdate)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colorScheme.surfaceContainerLowest)
            .border(
                BorderStroke(
                    width = if (strokes.isNotEmpty()) 1.6.dp else 1.dp,
                    color = if (strokes.isNotEmpty()) colorScheme.primary else colorScheme.primary.copy(alpha = 0.45f)
                ),
                RoundedCornerShape(14.dp)
            )
            .pointerInput(resetToken) {
                val timestampsNano = ArrayList<Long>(36)
                val pointerHistories = HashMap<Long, ArrayList<Offset>>()
                var peakFingers = 0

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.filter { it.pressed }
                        hostView.parent?.requestDisallowInterceptTouchEvent(pressed.isNotEmpty())

                        if (pressed.isEmpty()) {
                            timestampsNano.clear()
                            pointerHistories.clear()
                            // Preserve measured Hz/ms on finger lift so results remain readable
                            currentOnUpdate(
                                emptyList(),
                                currentSample.copy(
                                    activeFingers = 0,
                                    maxFingers = maxOf(peakFingers, currentSample.maxFingers)
                                )
                            )
                            continue
                        }

                        // Consume immediately at Initial pass so parent LazyColumn never intercepts vertical drags
                        event.changes.forEach { it.consume() }

                        if (pressed.size > peakFingers) {
                            peakFingers = pressed.size
                        }

                        val activeIds = pressed.map { it.id.value }.toSet()
                        pointerHistories.keys.retainAll(activeIds)

                        val visuals = ArrayList<LiveCanvasStroke>(pressed.size)
                        for (change in pressed) {
                            val id = change.id.value
                            val hist = pointerHistories.getOrPut(id) { ArrayList() }
                            for (h in change.historical) {
                                hist.add(h.position)
                            }
                            hist.add(change.position)
                            while (hist.size > 32) hist.removeAt(0)
                            visuals.add(
                                LiveCanvasStroke(
                                    id = id.toInt(),
                                    pos = change.position,
                                    trail = hist.toList()
                                )
                            )
                        }

                        val nowNano = SystemClock.elapsedRealtimeNanos()
                        val primary = pressed.first()
                        val histCount = primary.historical.size
                        if (histCount > 0) {
                            val prevNano = timestampsNano.lastOrNull() ?: (nowNano - (histCount * 5_000_000L))
                            val span = (nowNano - prevNano).coerceAtLeast(1_000_000L)
                            val step = span / (histCount + 1)
                            for (h in 0 until histCount) {
                                timestampsNano.add(prevNano + (h + 1) * step)
                            }
                        }
                        timestampsNano.add(nowNano)
                        while (timestampsNano.size > 36) timestampsNano.removeAt(0)

                        val deltas = ArrayList<Double>(timestampsNano.size)
                        for (i in 1 until timestampsNano.size) {
                            val dtMs = (timestampsNano[i] - timestampsNano[i - 1]) / 1_000_000.0
                            if (dtMs in 0.8..120.0) deltas.add(dtMs)
                        }

                        val maxFingers = maxOf(peakFingers, currentSample.maxFingers)
                        val computed = computeTouchSampleMetrics(deltas, pressed.size, maxFingers)
                        val nextSample = if (computed.rateHz == null && currentSample.rateHz != null) {
                            currentSample.copy(activeFingers = pressed.size, maxFingers = maxFingers)
                        } else {
                            computed
                        }
                        currentOnUpdate(visuals, nextSample)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val primaryColor = colorScheme.primary
        val glowRing = semantic.safe
        Canvas(modifier = Modifier.fillMaxSize()) {
            strokes.forEach { st ->
                drawLine(
                    color = primaryColor.copy(alpha = 0.14f),
                    start = Offset(0f, st.pos.y),
                    end = Offset(size.width, st.pos.y),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = primaryColor.copy(alpha = 0.14f),
                    start = Offset(st.pos.x, 0f),
                    end = Offset(st.pos.x, size.height),
                    strokeWidth = 1.dp.toPx()
                )
                if (st.trail.size >= 2) {
                    val path = Path().apply {
                        moveTo(st.trail.first().x, st.trail.first().y)
                        for (k in 1 until st.trail.size) lineTo(st.trail[k].x, st.trail[k].y)
                    }
                    drawPath(
                        path = path,
                        color = primaryColor.copy(alpha = 0.72f),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawCircle(color = glowRing.copy(alpha = 0.85f), radius = 22.dp.toPx(), center = st.pos, style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(color = primaryColor.copy(alpha = 0.35f), radius = 12.dp.toPx(), center = st.pos)
                drawCircle(color = Color.White, radius = 3.dp.toPx(), center = st.pos)
            }
        }
        if (strokes.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    tint = colorScheme.primary.copy(alpha = 0.75f),
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = hintText,
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun MiniMetricBox(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1)
            Text(
                text = value,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (highlight) colorScheme.primary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 5: PENSTABIL JARINGAN & LIVE PING PROBE
// ============================================================

@Composable
internal fun NetworkAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val repo = remember(context) { HudLabRepository(context) }
    val scope = rememberCoroutineScope()

    var selectedHost by rememberSaveable { mutableStateOf("1.1.1.1") }
    var probing by remember { mutableStateOf(false) }
    var networkSample by remember { mutableStateOf<HudNetworkSample?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.NetworkCheck,
            title = "Penstabil Jaringan & Wi-Fi",
            subtitle = "Mengunci Wi-Fi latensi rendah, menekan pemindaian latar, dan mengoptimalkan parameter antrean TCP saat sesi game.",
            statusLabel = if (prefs.netTurboEnabled) "Mode Turbo Aktif di Layanan HUD" else "Mode Siaga • Menunggu Aktivasi",
            active = prefs.netTurboEnabled,
            checked = prefs.netTurboEnabled,
            onCheckedChange = store::setNetTurboEnabled
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Opsi Stabilizer",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                AddonToggleOptionRow(
                    title = "Data Seluler Siaga (Hot-Standby)",
                    subtitle = "Menjaga cadangan mobile_data_always_on agar tidak putus saat Wi-Fi melemah",
                    checked = prefs.netCellularStandby,
                    onCheckedChange = store::setNetCellularStandby
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                AddonToggleOptionRow(
                    title = "Penstabil TCP Anti-Antrean",
                    subtitle = "Menerapkan profil gaming pada engine jaringan saat Turbo menyala",
                    checked = prefs.netTcpTuning,
                    onCheckedChange = store::setNetTcpTuning
                )
            }
        }

        // Live Latency & Jitter Probe
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Uji Ping & Stabilitas Langsung",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "1.1.1.1" to "Cloudflare",
                        "8.8.8.8" to "Google DNS",
                        "9.9.9.9" to "Quad9"
                    ).forEach { (host, label) ->
                        val active = selectedHost == host
                        Surface(
                            onClick = { selectedHost = host },
                            shape = CircleShape,
                            color = if (active) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (active) 1.dp else 0.7.dp,
                                if (active) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                networkSample?.let { res ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricBox(
                            label = "Rata-rata",
                            value = res.avgMs?.let { "${it.roundToInt()} ms" } ?: "Timeout",
                            highlight = res.avgMs != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Jitter",
                            value = res.jitterMs?.let { "${String.format("%.1f", it)} ms" } ?: "—",
                            highlight = res.jitterMs != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Skor / Loss",
                            value = "${res.score} / ${res.lossPct}%",
                            highlight = res.lossPct == 0,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!probing) {
                            probing = true
                            scope.launch {
                                networkSample = runCatching { repo.probeNetwork(host = selectedHost, port = 443, attempts = 4) }
                                    .getOrDefault(HudNetworkSample())
                                probing = false
                            }
                        }
                    },
                    enabled = !probing,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    if (probing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Mengukur Latensi ($selectedHost)...", fontSize = 12.sp)
                    } else {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Uji Ping & Jitter Sekarang ($selectedHost)", fontSize = 12.sp)
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Kontrol Wi-Fi Lock Latensi Rendah & Prioritas Game (QoS) tersedia saat game aktif lewat Sidebar HUD → Lab → Network.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 7: MODE FOKUS & BLOKIR HEADS-UP (TIER 2)
// ============================================================

@Composable
internal fun FocusAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val repo = remember(context) { HudLabRepository(context) }
    val session = remember(context) { HudFocusSession(context) }
    val scope = rememberCoroutineScope()

    var shieldStatus by remember { mutableStateOf(HudShieldStatus()) }
    var testCountdownSec by remember { mutableIntStateOf(0) }

    suspend fun refreshProbe() {
        shieldStatus = runCatching { repo.probeShield() }.getOrDefault(HudShieldStatus())
    }

    LaunchedEffect(Unit) { refreshProbe() }

    // Safety guarantee: never leave a 3-second test DND stuck if user navigates away
    DisposableEffect(Unit) {
        onDispose {
            if (testCountdownSec > 0) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { session.restore() }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.NotificationsOff,
            title = "Mode Fokus & Blokir Heads-Up",
            subtitle = "Aktif otomatis hanya ketika sesi HUD/Game berjalan, dan memulihkan notifikasi ke kondisi awal saat game ditutup.",
            statusLabel = if (prefs.focusAutoSession) "Auto-Aktif Saat Sesi Game" else "Manual dari Bilah Samping Game",
            active = prefs.focusAutoSession,
            checked = prefs.focusAutoSession,
            onCheckedChange = store::setFocusAutoSession
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Preferensi Sesi Fokus",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        1 to "Prioritas",
                        2 to "Senyap Total",
                        3 to "Alarm Saja"
                    ).forEach { (level, label) ->
                        val chosen = prefs.focusAutoLevel == level
                        Surface(
                            onClick = { store.setFocusAutoLevel(level) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (chosen) 1.dp else 0.7.dp,
                                if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                    color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                AddonToggleOptionRow(
                    title = "Blokir Pop-up Heads-Up Saat Fokus",
                    subtitle = "Mencegah banner notifikasi mengambang di bagian atas layar game",
                    checked = prefs.focusBlockHeadsUp,
                    onCheckedChange = store::setFocusBlockHeadsUp
                )
            }
        }

        // Safe 3-second Auto-Restore Test Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Uji Aman Mode Fokus (3 Detik)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Surface(shape = CircleShape, color = colorScheme.surfaceContainerHigh) {
                        Text(
                            text = when (shieldStatus.capability) {
                                HudCapability.READY -> if (shieldStatus.zenMode > 0) "DND Aktif" else "Siap Root"
                                HudCapability.NEEDS_ROOT -> "Perlu Root"
                                HudCapability.CHECKING -> "Memeriksa..."
                                HudCapability.UNSUPPORTED -> "Tidak Didukung"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (shieldStatus.capability == HudCapability.READY) semantic.safe else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "Mengaktifkan level fokus terpilih selama 3 detik untuk memastikan izin DND sistem berfungsi, lalu otomatis memulihkannya kembali.",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.5.sp
                )
                FilledTonalButton(
                    onClick = {
                        if (testCountdownSec == 0) {
                            scope.launch {
                                val applied = withContext(Dispatchers.IO) {
                                    val zOk = session.set("zen_mode", prefs.focusAutoLevel.coerceIn(1, 3))
                                    val hOk = if (prefs.focusBlockHeadsUp) session.set("heads_up_notifications_enabled", 0) else true
                                    zOk && hOk
                                }
                                refreshProbe()
                                if (applied) {
                                    for (s in 3 downTo 1) {
                                        testCountdownSec = s
                                        delay(1000L)
                                    }
                                    withContext(Dispatchers.IO) { session.restore() }
                                    testCountdownSec = 0
                                    refreshProbe()
                                    Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Uji selesai • Status notifikasi dipulihkan"), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Gagal menulis setelan DND (periksa akses root)"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = testCountdownSec == 0 && shieldStatus.capability == HudCapability.READY,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text(
                        text = if (testCountdownSec > 0) "DND Aktif • Pulih dalam ${testCountdownSec}d..." else "Uji Mode Fokus 3 Detik",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 8: KUNCI KECERAHAN & TETAP MENYALA (TIER 2)
// ============================================================

@Composable
internal fun AwakeAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val console = remember(context) { HudGameConsole(context) }
    val consoleState by console.state.collectAsState()
    val scope = rememberCoroutineScope()
    var testCountdownSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { console.refreshSettings() }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (testCountdownSec > 0) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { console.restore() }
            }
        }
    }

    val anyAuto = prefs.awakeAutoSession || prefs.brightnessLockAutoSession

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.BrightnessHigh,
            title = "Kunci Kecerahan & Tetap Menyala",
            subtitle = "Pengaturan khusus sesi game (bukan permanen) yang di-journal aman & dipulihkan otomatis saat HUD ditutup.",
            statusLabel = if (anyAuto) "Otomatis diterapkan saat Game/HUD aktif" else "Manual lewat Konsol Bilah Samping",
            active = anyAuto
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Otomasi Layar Sesi Game",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                AddonToggleOptionRow(
                    title = "Layar Tetap Menyala (Timeout 30 Menit)",
                    subtitle = "Mencegah layar meredup saat menonton cutscene atau idle di lobby game",
                    checked = prefs.awakeAutoSession,
                    onCheckedChange = store::setAwakeAutoSession
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                AddonToggleOptionRow(
                    title = "Kunci Kecerahan Manual Saat Bermain",
                    subtitle = "Mematikan Auto-Brightness sementara selama sesi HUD aktif",
                    checked = prefs.brightnessLockAutoSession,
                    onCheckedChange = store::setBrightnessLockAutoSession
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Status Sistem & Uji Layar Menyala",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniMetricBox(
                        label = "Kecerahan",
                        value = if (consoleState.brightnessLocked) "Terkunci Manual" else "Adaptif / OEM",
                        highlight = consoleState.brightnessLocked,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricBox(
                        label = "Tetap Menyala",
                        value = if (consoleState.awakeRequested) "Aktif 30m" else "Normal Sistem",
                        highlight = consoleState.awakeRequested,
                        modifier = Modifier.weight(1f)
                    )
                }
                FilledTonalButton(
                    onClick = {
                        if (testCountdownSec == 0) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { console.setAwake(true) }
                                if (ok) {
                                    for (s in 3 downTo 1) {
                                        testCountdownSec = s
                                        delay(1000L)
                                    }
                                    withContext(Dispatchers.IO) { console.restore() }
                                    testCountdownSec = 0
                                    Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Jurnal layar diverifikasi & dipulihkan"), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Gagal menguji write timeout (perlu akses root)"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = testCountdownSec == 0,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text(
                        text = if (testCountdownSec > 0) "Menguji Tetap Menyala • ${testCountdownSec}d..." else "Uji Layar Menyala (3 Detik)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 9: TIMER PENGINGAT COOLDOWN (TIER 2)
// ============================================================

@Composable
internal fun TimerAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val slots = if (prefs.timerPresetsSec.size == 4) prefs.timerPresetsSec else DEFAULT_TIMER_PRESETS
    var activeSlotIndex by rememberSaveable { mutableIntStateOf(0) }
    val presetChoices = listOf(15, 30, 45, 60, 90, 120, 180, 300, 600)

    fun triggerTestVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                val timings = longArrayOf(0, 180, 80, 220)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val amplitudes = intArrayOf(0, 255, 0, 255)
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Pola getar peringatan dipicu"), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Motor getar tidak tersedia di perangkat"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.Timer,
            title = "Timer Pengingat Cooldown",
            subtitle = "Atur 4 tombol preset timer cepat yang tampil di bilah samping game beserta uji pola getar peringatan.",
            statusLabel = slots.joinToString(" • ") { formatTimerPresetLabel(it) },
            active = true
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Kustomisasi 4 Slot Preset Sidebar",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    TextButton(onClick = { store.setTimerPresetsSec(DEFAULT_TIMER_PRESETS) }) {
                        Text("Reset", fontSize = 11.5.sp)
                    }
                }

                // 4 Slots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    slots.forEachIndexed { idx, sec ->
                        val selected = activeSlotIndex == idx
                        Surface(
                            onClick = { activeSlotIndex = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.2.dp else 0.7.dp,
                                if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("Slot ${idx + 1}", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    text = formatTimerPresetLabel(sec),
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Pilih durasi untuk Slot ${activeSlotIndex + 1}:",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )

                // Grid of preset durations
                presetChoices.chunked(3).forEach { rowChoices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowChoices.forEach { sec ->
                            val isCurrent = slots.getOrNull(activeSlotIndex) == sec
                            Surface(
                                onClick = {
                                    val updated = slots.toMutableList()
                                    updated[activeSlotIndex] = sec
                                    store.setTimerPresetsSec(updated)
                                },
                                shape = CircleShape,
                                color = if (isCurrent) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.7.dp,
                                    if (isCurrent) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = formatTimerPresetLabel(sec),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                FilledTonalButton(
                    onClick = ::triggerTestVibration,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tes Getar Peringatan Sekarang", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
