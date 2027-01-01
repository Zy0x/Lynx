package com.noir.lynx.feature.hud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.combo.ComboBadgeSize
import com.noir.lynx.feature.hud.combo.ComboSnapshotHelper
import com.noir.lynx.feature.hud.combo.ComboTouchPolicy
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.GameComboConfig
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.combo.MacroLimits
import com.noir.lynx.feature.hud.combo.TouchShareParser
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private data class InstalledGameEntry(
    val packageName: String,
    val label: String,
    val isGame: Boolean,
    val icon: Bitmap?
)

@Composable
internal fun ComboPerGameScreen(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val allGames = remember(prefs.comboGameProfilesJson) {
        MacroComboCodec.readAllGames(prefs.comboGameProfilesJson)
    }
    var selectedPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddGamePicker by rememberSaveable { mutableStateOf(false) }

    val installedApps by produceState<List<InstalledGameEntry>>(initialValue = emptyList(), key1 = context) {
        value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }
    val appByPkg = remember(installedApps) { installedApps.associateBy { it.packageName.lowercase() } }

    fun saveGame(pkg: String, config: GameComboConfig?) {
        store.setGameComboConfig(pkg, config)
    }

    AnimatedContent(
        targetState = selectedPkg,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        label = "ComboPerGameSwitch"
    ) { activePkg ->
        if (activePkg == null) {
            ComboGameListView(
                gamesMap = allGames,
                appByPkg = appByPkg,
                onSelectGame = { selectedPkg = it },
                onAddGame = { showAddGamePicker = true }
            )
        } else {
            val gameCfg = allGames[activePkg] ?: GameComboConfig(masterEnabled = true, combos = emptyList())
            val gameLabel = appByPkg[activePkg]?.label ?: resolveAppLabel(context, activePkg)
            ComboGameDetailView(
                pkg = activePkg,
                gameLabel = gameLabel,
                gameConfig = gameCfg,
                otherGames = installedApps.filter { it.packageName.lowercase() != activePkg },
                onBack = { selectedPkg = null },
                onSaveConfig = { next -> saveGame(activePkg, next) },
                onCopyToOtherGame = { targetPkg, combo ->
                    val targetKey = targetPkg.lowercase()
                    val existing = allGames[targetKey] ?: GameComboConfig(masterEnabled = true, combos = emptyList())
                    if (existing.combos.size >= MacroLimits.MAX_SLOTS) {
                        Toast.makeText(context, "Slot kombo di game tujuan sudah penuh", Toast.LENGTH_SHORT).show()
                    } else {
                        val nextId = MacroComboCodec.nextCombo(existing.combos).id
                        // Clear local screenshot so Game A's photo never leaks into Game B!
                        val copied = combo.copy(
                            id = nextId,
                            screenshotPath = null,
                            screenshotAtMs = 0L
                        )
                        saveGame(targetKey, existing.copy(combos = existing.combos + copied))
                        Toast.makeText(context, "Disalin ke ${resolveAppLabel(context, targetKey)}", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }

    if (showAddGamePicker) {
        AddGamePickerDialog(
            apps = installedApps,
            existingKeys = allGames.keys,
            onDismiss = { showAddGamePicker = false },
            onPick = { pickedPkg ->
                val key = pickedPkg.lowercase()
                if (!allGames.containsKey(key)) {
                    saveGame(key, GameComboConfig(masterEnabled = true, combos = emptyList()))
                }
                showAddGamePicker = false
                selectedPkg = key
            }
        )
    }
}

@Composable
private fun ComboGameListView(
    gamesMap: Map<String, GameComboConfig>,
    appByPkg: Map<String, InstalledGameEntry>,
    onSelectGame: (String) -> Unit,
    onAddGame: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val totalActive = gamesMap.values.sumOf { cfg -> if (cfg.masterEnabled) cfg.combos.count { it.enabled } else 0 }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.TouchApp, contentDescription = null, tint = colorScheme.onPrimaryContainer)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Kombo Sentuh Per Game", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                        Text(
                            text = if (gamesMap.isEmpty()) "Pilih game dulu agar kombo tidak salah ketuk"
                            else "${gamesMap.size} game · $totalActive kombo aktif",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = onAddGame,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tambah Game", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (gamesMap.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Belum ada game yang ditambahkan", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    Text(
                        text = "Kamu juga bisa langsung menekan Rekam dari Sidebar HUD saat sedang membuka game.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            gamesMap.entries.forEach { (pkg, cfg) ->
                val app = appByPkg[pkg]
                val activeCount = if (cfg.masterEnabled) cfg.combos.count { it.enabled } else 0
                Surface(
                    onClick = { onSelectGame(pkg) },
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(
                        if (activeCount > 0) 1.dp else 0.8.dp,
                        if (activeCount > 0) colorScheme.primary.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (app?.icon != null) {
                            Image(
                                bitmap = app.icon.asImageBitmap(),
                                contentDescription = app.label,
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.TouchApp, contentDescription = null, tint = colorScheme.onSurfaceVariant)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app?.label ?: pkg.substringAfterLast('.'), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${cfg.combos.size} kombo tersimpan", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (activeCount > 0) semantic.safe.copy(alpha = 0.16f) else colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = if (activeCount > 0) "$activeCount ON" else "OFF",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeCount > 0) semantic.safe else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComboGameDetailView(
    pkg: String,
    gameLabel: String,
    gameConfig: GameComboConfig,
    otherGames: List<InstalledGameEntry>,
    onBack: () -> Unit,
    onSaveConfig: (GameComboConfig) -> Unit,
    onCopyToOtherGame: (targetPkg: String, combo: MacroCombo) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var expandedId by rememberSaveable(pkg) { mutableStateOf(gameConfig.combos.firstOrNull()?.id) }
    var copyTargetCombo by remember { mutableStateOf<MacroCombo?>(null) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }

    fun updateCombo(updated: MacroCombo) {
        val nextList = gameConfig.combos.map { if (it.id == updated.id) updated else it }
        onSaveConfig(gameConfig.copy(combos = nextList))
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header + Master Toggle for this game
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(gameLabel, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = if (gameConfig.masterEnabled) "Kombo aktif khusus di game ini" else "Semua kombo game ini dimatikan",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = gameConfig.masterEnabled,
                        onCheckedChange = { onSaveConfig(gameConfig.copy(masterEnabled = it)) }
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (gameConfig.combos.size >= MacroLimits.MAX_SLOTS) return@Button
                            val created = MacroComboCodec.nextCombo(gameConfig.combos)
                            onSaveConfig(gameConfig.copy(combos = gameConfig.combos + created))
                            expandedId = created.id
                        },
                        enabled = gameConfig.combos.size < MacroLimits.MAX_SLOTS,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kombo Baru", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        enabled = gameConfig.combos.size < MacroLimits.MAX_SLOTS,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Tempel Kode", fontSize = 12.sp)
                    }
                }
            }
        }

        if (gameConfig.combos.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Belum ada kombo untuk $gameLabel", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    Text("Buka game lalu tekan Rekam di Sidebar HUD, atau tekan Kombo Baru di atas.", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                }
            }
        } else {
            gameConfig.combos.forEach { combo ->
                ComboCardEditor(
                    combo = combo,
                    expanded = expandedId == combo.id,
                    onToggleExpand = { expandedId = if (expandedId == combo.id) null else combo.id },
                    onUpdate = ::updateCombo,
                    onCopyToOther = { copyTargetCombo = combo },
                    onShareCode = {
                        val code = TouchShareParser.exportToString(combo)
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText("Lynx Kombo", code)
                        )
                        Toast.makeText(context, "Kode ${combo.displayBadge} disalin (tanpa foto layar)", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = {
                        MacroComboCodec.deleteScreenshotFile(combo.screenshotPath)
                        onSaveConfig(gameConfig.copy(combos = gameConfig.combos.filterNot { it.id == combo.id }))
                        if (expandedId == combo.id) expandedId = null
                    }
                )
            }
        }
    }

    copyTargetCombo?.let { target ->
        CopyComboDialog(
            games = otherGames,
            comboName = "${target.displayBadge} · ${target.name}",
            onDismiss = { copyTargetCombo = null },
            onPick = { targetPkg ->
                onCopyToOtherGame(targetPkg, target)
                copyTargetCombo = null
            }
        )
    }

    if (showImportDialog) {
        ImportComboDialog(
            onDismiss = { showImportDialog = false },
            onImport = { raw ->
                val nextId = MacroComboCodec.nextCombo(gameConfig.combos).id
                val imported = TouchShareParser.importFromString(raw, nextId)
                if (imported != null) {
                    onSaveConfig(gameConfig.copy(combos = gameConfig.combos + imported))
                    expandedId = imported.id
                    showImportDialog = false
                    Toast.makeText(context, "Berhasil ditambah sebagai ${imported.displayBadge}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Kode tidak valid", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun ComboCardEditor(
    combo: MacroCombo,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: (MacroCombo) -> Unit,
    onCopyToOther: () -> Unit,
    onShareCode: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val uiScope = rememberCoroutineScope()
    var nameDraft by rememberSaveable(combo.id) { mutableStateOf(combo.name) }
    var labelDraft by rememberSaveable(combo.id) { mutableStateOf(combo.shortLabel) }
    var gapDraft by remember(combo.id) { mutableStateOf(MacroComboCodec.formatSecondsInput(combo.loopDelayMs)) }
    LaunchedEffect(combo.loopDelayMs) {
        val parsed = MacroComboCodec.parseDecimalSecondsToMs(gapDraft, MacroLimits.MAX_LOOP_DELAY_MS / 1000.0)
            .coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS)
        if (gapDraft.isNotBlank() && parsed != combo.loopDelayMs) {
            gapDraft = MacroComboCodec.formatSecondsInput(combo.loopDelayMs)
        }
    }
    var selectedDot by rememberSaveable(combo.id) { mutableIntStateOf(-1) }
    var confirmDelete by rememberSaveable(combo.id) { mutableStateOf(false) }

    val snapshotBitmap by produceState<Bitmap?>(initialValue = null, key1 = combo.screenshotPath) {
        value = withContext(Dispatchers.IO) {
            val path = combo.screenshotPath ?: return@withContext null
            val f = File(path)
            if (f.exists() && f.length() > 0L) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                    BitmapFactory.decodeFile(f.absolutePath, opts)
                }.getOrNull()
            } else null
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (expanded) 1.2.dp else 0.8.dp,
            if (expanded) colorScheme.primary.copy(alpha = 0.7f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.5.dp, colorScheme.primary),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = combo.displayBadge,
                            fontSize = if (combo.displayBadge.length >= 3) 11.sp else 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(combo.name, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val snapTag = if (snapshotBitmap != null) " · Foto siap" else ""
                    Text("${combo.taps.size} titik · ${combo.modeShortLabel()} · ${combo.touchPolicyLabel()}$snapTag", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                }
                Switch(checked = combo.enabled, onCheckedChange = { onUpdate(combo.copy(enabled = it)) })
            }

            if (expanded) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {

                    // 1. Saved Game Screenshot Precision Editor
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Foto Layar Game Asli", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                                Text(
                                    text = if (snapshotBitmap != null) "Geser tombol atau titik langsung di atas foto ini"
                                    else "Foto diambil otomatis saat kamu menekan Rekam di dalam game",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            if (combo.screenshotPath != null) {
                                TextButton(onClick = {
                                    MacroComboCodec.deleteScreenshotFile(combo.screenshotPath)
                                    onUpdate(combo.copy(screenshotPath = null, screenshotAtMs = 0L))
                                }) {
                                    Text("Hapus Foto", fontSize = 11.sp, color = semantic.danger)
                                }
                            }
                        }

                        val aspect = if (combo.screenshotLandscape) 20f / 9f else 9f / 19f
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth(if (combo.screenshotLandscape) 1f else 0.58f)
                                .aspectRatio(aspect)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colorScheme.surfaceContainerLowest)
                        ) {
                            val bmp = snapshotBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Foto layar game",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(10.dp),
                                    contentAlignment = if (combo.taps.isEmpty()) Alignment.Center else Alignment.BottomCenter
                                ) {
                                    Text(
                                        text = "Belum ada foto layar — rekam di game agar edit lebih presisi.",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colorScheme.surfaceContainer.copy(alpha = 0.85f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            val density = LocalDensity.current
                            val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                            val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                            val primColor = colorScheme.primary

                            // Dotted path lines
                            if (combo.taps.size >= 2) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                                    for (i in 0 until combo.taps.lastIndex) {
                                        val a = combo.taps[i]
                                        val b = combo.taps[i + 1]
                                        drawLine(
                                            color = primColor.copy(alpha = 0.8f),
                                            start = Offset(a.xRatio * size.width, a.yRatio * size.height),
                                            end = Offset(b.xRatio * size.width, b.yRatio * size.height),
                                            strokeWidth = 3.5f,
                                            pathEffect = dash
                                        )
                                    }
                                }
                            }

                            // Draggable trigger badge
                            val trigDp = 34.dp
                            val trigHalf = with(density) { (trigDp / 2).toPx() }
                            val land = combo.screenshotLandscape
                            var tx by remember(combo.id, combo.triggerX(land), land) { mutableFloatStateOf(combo.triggerX(land)) }
                            var ty by remember(combo.id, combo.triggerY(land), land) { mutableFloatStateOf(combo.triggerY(land)) }
                            val tLeft = (w * tx - trigHalf).roundToInt().coerceIn(0, (w - trigHalf * 2f).roundToInt().coerceAtLeast(0))
                            val tTop = (h * ty - trigHalf).roundToInt().coerceIn(0, (h - trigHalf * 2f).roundToInt().coerceAtLeast(0))
                            Surface(
                                shape = CircleShape,
                                color = Color(0xEB15161B),
                                border = BorderStroke(1.8.dp, colorScheme.primary),
                                modifier = Modifier
                                    .offset { IntOffset(tLeft, tTop) }
                                    .size(trigDp)
                                    .pointerInput(combo.id, w, h, land) {
                                        detectDragGestures(
                                            onDrag = { ch, amt ->
                                                ch.consume()
                                                tx = ((w * tx + amt.x) / w).coerceIn(0.02f, 0.98f)
                                                ty = ((h * ty + amt.y) / h).coerceIn(0.04f, 0.96f)
                                            },
                                            onDragEnd = { onUpdate(combo.withTriggerPosition(tx, ty, land)) }
                                        )
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(combo.displayBadge, fontSize = if (combo.displayBadge.length >= 3) 9.sp else 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                }
                            }

                            // Draggable numbered dots
                            val dotDp = 28.dp
                            val dotHalf = with(density) { (dotDp / 2).toPx() }
                            combo.taps.forEachIndexed { idx, touch ->
                                var dx by remember(combo.id, idx, touch.xRatio) { mutableFloatStateOf(touch.xRatio) }
                                var dy by remember(combo.id, idx, touch.yRatio) { mutableFloatStateOf(touch.yRatio) }
                                val dLeft = (w * dx - dotHalf).roundToInt().coerceIn(0, (w - dotHalf * 2f).roundToInt().coerceAtLeast(0))
                                val dTop = (h * dy - dotHalf).roundToInt().coerceIn(0, (h - dotHalf * 2f).roundToInt().coerceAtLeast(0))
                                val accent = if (touch.isHold || touch.waitForVisual) semantic.warn else colorScheme.primary
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xEB15161B),
                                    border = BorderStroke(if (selectedDot == idx) 2.2.dp else 1.5.dp, if (selectedDot == idx) Color.White else accent),
                                    modifier = Modifier
                                        .offset { IntOffset(dLeft, dTop) }
                                        .size(dotDp)
                                        .pointerInput(combo.id, idx, w, h) {
                                            detectDragGestures(
                                                onDragStart = { selectedDot = idx },
                                                onDrag = { ch, amt ->
                                                    ch.consume()
                                                    dx = ((w * dx + amt.x) / w).coerceIn(0.01f, 0.99f)
                                                    dy = ((h * dy + amt.y) / h).coerceIn(0.01f, 0.99f)
                                                },
                                                onDragEnd = {
                                                    val updatedList = combo.taps.toMutableList().also { list ->
                                                        list[idx] = touch.copy(xRatio = dx, yRatio = dy)
                                                    }
                                                    onUpdate(combo.copy(taps = updatedList))
                                                }
                                            )
                                        }
                                        .clickable { selectedDot = idx }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }

                    // 2. Rapid Timing Rows (custom decimal seconds for Jeda & Tahan!)
                    if (combo.taps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Waktu Tiap Titik (ketik detik, Tahan 0 = ketuk biasa)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                            combo.taps.forEachIndexed { idx, touch ->
                                // Key strictly by (combo.id, combo.taps.size, idx) + sync external changes so typing "0." never resets AND deletions shift cleanly!
                                var waitStr by remember(combo.id, combo.taps.size, idx) { mutableStateOf(MacroComboCodec.formatSecondsInput(touch.delayBeforeMs)) }
                                var holdStr by remember(combo.id, combo.taps.size, idx) { mutableStateOf(MacroComboCodec.formatSecondsInput(touch.holdDurationMs)) }
                                LaunchedEffect(touch.delayBeforeMs) {
                                    if (waitStr.isNotBlank() && MacroComboCodec.parseDecimalSecondsToMs(waitStr, MacroLimits.MAX_WAIT_MS / 1000.0) != touch.delayBeforeMs) {
                                        waitStr = MacroComboCodec.formatSecondsInput(touch.delayBeforeMs)
                                    }
                                }
                                LaunchedEffect(touch.holdDurationMs) {
                                    if (holdStr.isNotBlank() && MacroComboCodec.parseDecimalSecondsToMs(holdStr, MacroLimits.MAX_HOLD_MS / 1000.0) != touch.holdDurationMs) {
                                        holdStr = MacroComboCodec.formatSecondsInput(touch.holdDurationMs)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surfaceContainerHigh,
                                    border = if (selectedDot == idx) BorderStroke(1.dp, colorScheme.primary) else null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Titik ${idx + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, modifier = Modifier.weight(1f))
                                            IconButton(
                                                onClick = {
                                                    onUpdate(combo.copy(taps = combo.taps.filterIndexed { i, _ -> i != idx }))
                                                    if (selectedDot == idx) selectedDot = -1
                                                },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus titik", tint = semantic.danger, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = waitStr,
                                                onValueChange = { nextText ->
                                                    waitStr = nextText
                                                    val cleaned = nextText.trim().replace(',', '.')
                                                    if (cleaned.isEmpty() || cleaned.toDoubleOrNull() != null) {
                                                        val ms = MacroComboCodec.parseDecimalSecondsToMs(nextText, MacroLimits.MAX_WAIT_MS / 1000.0)
                                                        if (ms != touch.delayBeforeMs) {
                                                            onUpdate(combo.copy(taps = combo.taps.toMutableList().also { l -> l[idx] = touch.copy(delayBeforeMs = ms) }))
                                                        }
                                                    }
                                                },
                                                label = { Text("Jeda (dtk)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = holdStr,
                                                onValueChange = { nextText ->
                                                    holdStr = nextText
                                                    val cleaned = nextText.trim().replace(',', '.')
                                                    if (cleaned.isEmpty() || cleaned.toDoubleOrNull() != null) {
                                                        val ms = MacroComboCodec.parseDecimalSecondsToMs(nextText, MacroLimits.MAX_HOLD_MS / 1000.0)
                                                        if (ms != touch.holdDurationMs) {
                                                            onUpdate(combo.copy(taps = combo.taps.toMutableList().also { l -> l[idx] = touch.copy(holdDurationMs = ms) }))
                                                        }
                                                    }
                                                },
                                                label = { Text("Tahan (dtk)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (!combo.screenshotPath.isNullOrBlank() || touch.signatureHex.isNotBlank()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Tunggu tombol muncul dulu", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                                Switch(
                                                    checked = touch.waitForVisual,
                                                    onCheckedChange = { enable ->
                                                        uiScope.launch {
                                                            val sig = if (enable && touch.signatureHex.isBlank()) {
                                                                withContext(Dispatchers.IO) {
                                                                    ComboSnapshotHelper.computeSignatureFromImage(
                                                                        combo.screenshotPath,
                                                                        touch.xRatio,
                                                                        touch.yRatio
                                                                    )
                                                                }
                                                            } else touch.signatureHex
                                                            onUpdate(
                                                                combo.copy(
                                                                    taps = combo.taps.toMutableList().also { l ->
                                                                        if (idx in l.indices) {
                                                                            l[idx] = l[idx].copy(waitForVisual = enable, signatureHex = sig)
                                                                        }
                                                                    }
                                                                )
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

                    // 3. Name & Custom Button Label
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = nameDraft,
                            onValueChange = {
                                nameDraft = it.take(MacroLimits.MAX_NAME_LEN)
                                if (nameDraft.isNotBlank()) onUpdate(combo.copy(name = nameDraft.trim()))
                            },
                            label = { Text("Nama Kombo") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = labelDraft,
                            onValueChange = {
                                labelDraft = it.take(MacroLimits.MAX_SHORT_LABEL_LEN)
                                onUpdate(combo.copy(shortLabel = labelDraft.trim()))
                            },
                            label = { Text("Label (${combo.defaultBadge})") },
                            singleLine = true,
                            modifier = Modifier.widthIn(min = 96.dp, max = 116.dp)
                        )
                    }

                    // 4. Cara Jalan (Independent per combo)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Cara Jalan Kombo Ini", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                ExecutionMode.ONE_SHOT to "Sekali",
                                ExecutionMode.HOLD_LOOP to "Tahan",
                                ExecutionMode.TOGGLE_LOOP to "Ulang"
                            ).forEach { (mode, lbl) ->
                                val chosen = combo.executionMode == mode
                                Surface(
                                    onClick = { onUpdate(combo.copy(executionMode = mode)) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (chosen) 1.dp else 0.7.dp, if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(lbl, fontSize = 12.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        if (combo.executionMode == ExecutionMode.ONE_SHOT) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Ulang berapa kali?", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { onUpdate(combo.copy(repeatCount = (combo.repeatCount - 1).coerceAtLeast(1))) },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.size(44.dp)
                                    ) { Text("−", fontWeight = FontWeight.Bold) }
                                    Text("${combo.repeatCount}×", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                                    FilledTonalButton(
                                        onClick = { onUpdate(combo.copy(repeatCount = (combo.repeatCount + 1).coerceAtMost(MacroLimits.MAX_REPEAT_TIMES))) },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.size(44.dp)
                                    ) { Text("+", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }

                        if (combo.executionMode != ExecutionMode.ONE_SHOT || combo.repeatCount > 1) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Jeda Ulang", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                OutlinedTextField(
                                    value = gapDraft,
                                    onValueChange = { nextText ->
                                        gapDraft = nextText
                                        val cleaned = nextText.trim().replace(',', '.')
                                        if (cleaned.toDoubleOrNull() != null) {
                                            val ms = MacroComboCodec.parseDecimalSecondsToMs(nextText, MacroLimits.MAX_LOOP_DELAY_MS / 1000.0)
                                                .coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS)
                                            if (ms != combo.loopDelayMs) onUpdate(combo.copy(loopDelayMs = ms))
                                        }
                                    },
                                    suffix = { Text("dtk", fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(104.dp)
                                )
                            }
                            Slider(
                                value = combo.loopDelayMs.toFloat().coerceIn(50f, 5000f),
                                onValueChange = {
                                    val ms = (it / 50f).roundToInt() * 50L
                                    gapDraft = MacroComboCodec.formatSecondsInput(ms)
                                    onUpdate(combo.copy(loopDelayMs = ms.coerceIn(MacroLimits.MIN_LOOP_DELAY_MS, MacroLimits.MAX_LOOP_DELAY_MS)))
                                },
                                valueRange = 50f..5000f,
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                    }

                    // 5. Saat Jari Kamu Menyentuh Layar
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saat Jari Kamu Menyentuh Layar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                ComboTouchPolicy.KEEP_GOING to "Tetap Jalan",
                                ComboTouchPolicy.PAUSE_WHILE_TOUCHED to "Jeda Sebentar",
                                ComboTouchPolicy.STOP_ON_TOUCH to "Berhenti"
                            ).forEach { (pol, lbl) ->
                                val chosen = combo.touchPolicy == pol
                                Surface(
                                    onClick = { onUpdate(combo.copy(touchPolicy = pol)) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (chosen) 1.dp else 0.7.dp, if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text(lbl, fontSize = 11.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                        if (combo.executionMode == ExecutionMode.HOLD_LOOP) {
                            Text(
                                text = "Mode Tahan tetap berjalan walau jarimu sedang menahan tombol kombo ini.",
                                fontSize = 10.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 6. Button Size & Opacity
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ukuran Tombol ${combo.displayBadge}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ComboBadgeSize.entries.forEach { sz ->
                                val chosen = combo.badgeSize == sz
                                Surface(
                                    onClick = { onUpdate(combo.copy(badgeSize = sz)) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (chosen) 1.dp else 0.7.dp, if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(sz.label, fontSize = 11.5.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Kejelasan Tombol", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                            Text("${combo.badgeOpacityPct}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                        }
                        Slider(
                            value = combo.badgeOpacityPct.toFloat(),
                            onValueChange = { onUpdate(combo.copy(badgeOpacityPct = (it / 5f).roundToInt() * 5)) },
                            valueRange = 40f..100f
                        )
                    }

                    // 7. Quick Actions
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onCopyToOther, shape = CircleShape, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                            Text("Salin ke Game Lain", fontSize = 11.5.sp, maxLines = 1)
                        }
                        FilledTonalButton(onClick = onShareCode, enabled = combo.taps.isNotEmpty(), shape = CircleShape, modifier = Modifier.heightIn(min = 44.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Salin Kode", fontSize = 11.5.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.danger),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hapus Kombo ${combo.displayBadge}", fontSize = 12.sp)
                    }
                    Text(
                        text = "Foto layar disimpan lokal di HP saja, ikut terhapus saat kombo dihapus, dan tidak ikut dikirim saat menyalin kode.",
                        fontSize = 10.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus ${combo.displayBadge}?", fontWeight = FontWeight.Bold) },
            text = { Text("Kombo \"${combo.name}\" beserta foto layarnya akan dihapus dari game ini.") },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.danger, contentColor = semantic.onDanger)
                ) { Text("Hapus") }
            }
        )
    }
}

@Composable
private fun AddGamePickerDialog(
    apps: List<InstalledGameEntry>,
    existingKeys: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query, existingKeys) {
        val q = query.trim().lowercase()
        apps.filter { it.packageName.lowercase() !in existingKeys }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<InstalledGameEntry> { it.isGame }.thenBy { it.label.lowercase() })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Game", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LynxSearchField(value = query, onValueChange = { query = it }, placeholder = "Cari nama game...", accentColor = MaterialTheme.colorScheme.primary)
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(app.packageName) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (app.icon != null) {
                                Image(bitmap = app.icon.asImageBitmap(), contentDescription = app.label, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (app.isGame) "Game" else "Aplikasi", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}

@Composable
private fun CopyComboDialog(
    games: List<InstalledGameEntry>,
    comboName: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    val sorted = remember(games) {
        games.sortedWith(compareByDescending<InstalledGameEntry> { it.isGame }.thenBy { it.label.lowercase() })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salin $comboName ke...", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(sorted, key = { it.packageName }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(app.packageName) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (app.icon != null) {
                            Image(bitmap = app.icon.asImageBitmap(), contentDescription = app.label, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
                        }
                        Text(app.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ImportComboDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tempel Kode Kombo", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mendukung kode lama #1# dan baru #2#. Kombo ditambahkan sebagai slot baru.", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("LYNX-COMBO#...") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
        confirmButton = {
            Button(onClick = { onImport(code) }, enabled = code.isNotBlank()) { Text("Tambah") }
        }
    )
}

private fun resolveAppLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
        .getOrElse {
            pm.getInstalledApplications(0)
                .firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
                ?.let { pm.getApplicationLabel(it).toString() }
                ?: pkg.substringAfterLast('.')
        }
}.getOrDefault(pkg.substringAfterLast('.'))

private fun loadLaunchableApps(context: Context): List<InstalledGameEntry> = runCatching {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, 0)
    resolved.mapNotNull { ri ->
        val ai = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
        val pkg = ai.packageName ?: return@mapNotNull null
        if (pkg == context.packageName) return@mapNotNull null
        val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
        val isGame = (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0 ||
            (android.os.Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME)
        val icon = runCatching { ri.loadIcon(pm).toBitmap(72, 72) }.getOrNull()
        InstalledGameEntry(pkg, label, isGame, icon)
    }.distinctBy { it.packageName.lowercase() }
}.getOrDefault(emptyList())
