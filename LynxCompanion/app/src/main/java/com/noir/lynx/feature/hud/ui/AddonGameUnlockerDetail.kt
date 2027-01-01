package com.noir.lynx.feature.hud.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.LynxGraphicsEngineRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.PerAppGraphicsRule
import com.noir.lynx.data.UnlockerEngineHealth
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.deletePerAppGraphicsRule
import com.noir.lynx.ui.loadPerAppGraphicsRules
import com.noir.lynx.ui.refreshInstalledApps
import com.noir.lynx.ui.savePerAppGraphicsRule
import com.noir.lynx.ui.setForcedFpsUnlocker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared App Picker Modal used by both Add-On Game Unlocker and Pure AOSP Driver Per-App Hub.
 */
@Composable
fun LynxPerAppPickerDialog(
    installedApps: List<AppInfo>,
    onDismiss: () -> Unit,
    onSelectApp: (AppInfo) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(searchQuery, installedApps) {
        if (searchQuery.isBlank()) {
            installedApps
        } else {
            installedApps.filter {
                it.label.contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Pilih Aplikasi / Game",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Cari nama game atau paket...",
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = colorScheme.primary
                )

                if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Aplikasi tidak ditemukan", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                } else {
                    val pickerListState = rememberLazyListState()
                    LazyColumn(
                        state = pickerListState,
                        flingBehavior = rememberFluidFlingBehavior(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filteredApps,
                            key = { it.packageName },
                            contentType = { "addon_app_picker_row" }
                        ) { app ->
                            Surface(
                                onClick = { onSelectApp(app) },
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (app.isGame) colorScheme.primary.copy(alpha = 0.14f) else BgSurfaceLowest),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AppIconImage(
                                            packageName = app.packageName,
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = app.label.ifBlank { app.packageName },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            softWrap = true
                                        )
                                        Text(
                                            text = app.packageName,
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant,
                                            softWrap = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Tutup", color = colorScheme.onSurfaceVariant)
            }
        },
        containerColor = BgModalSheet
    )
}

/**
 * Detail View for Lynx Add-ons -> Game Unlocker & FPS Boost.
 * Houses Zygisk Deep Unlocker v3 (device/GPU spoofing, hook proof, kill-switch)
 * and System-wide Force Peak FPS Unlocker (90/120/144/240 FPS bypass).
 */
@Composable
internal fun GameUnlockerAddonDetailContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()

    var engineHealth by remember { mutableStateOf(UnlockerEngineHealth()) }
    var isUnlockerMasterEnabled by remember { mutableStateOf(true) }
    var showHookProof by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }
    var pendingDeleteRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadPerAppGraphicsRules(context)
        if (uiState.installedAppList.isEmpty()) {
            viewModel.refreshInstalledApps()
        }
        val health = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
        engineHealth = health
        isUnlockerMasterEnabled = health.masterEnabled
    }

    val rules = uiState.perAppGraphicsRules
    val installedApps = uiState.installedAppList
    val supportedRates = uiState.supportedRefreshRates.ifEmpty {
        listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60)
    }
    val unlockRules = remember(rules) {
        rules.filter {
            (it.fpsUnlockPreset.isNotBlank() && it.fpsUnlockPreset != "none") ||
                it.unlockOverlayFps > 0 ||
                it.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")
        }
    }

    val statusColor = when {
        engineHealth.zygiskNeedsReboot -> semantic.warn
        !engineHealth.zygiskRuntimeActive -> semantic.warn
        !engineHealth.moduleSoPresent -> semantic.warn
        !isUnlockerMasterEnabled -> colorScheme.onSurfaceVariant
        else -> semantic.safe
    }
    val heroStatusText = when {
        engineHealth.zygiskNeedsReboot -> "Menunggu Reboot (${engineHealth.zygiskVariant})"
        !engineHealth.zygiskRuntimeActive -> "Zygisk Tidak Aktif"
        !engineHealth.moduleSoPresent -> "Library Modul Belum Terpasang"
        !isUnlockerMasterEnabled -> "Mode Aman (Nonaktif)"
        else -> "Zygisk Aktif (${engineHealth.zygiskVariant})"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Hero Card + Zygisk Health Strip
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(
                if (engineHealth.zygiskActive && isUnlockerMasterEnabled) 1.dp else 0.8.dp,
                if (engineHealth.zygiskActive && isUnlockerMasterEnabled) {
                    semantic.safe.copy(alpha = 0.45f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.8f)
                }
            ),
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.35f)),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (engineHealth.zygiskActive) Icons.Default.VerifiedUser else Icons.Default.Warning,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Zygisk Deep Unlocker v3",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = heroStatusText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "${unlockRules.size} Game",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = when {
                        engineHealth.zygiskNeedsReboot ->
                            "Modul ${engineHealth.zygiskVariant} sudah terpasang tetapi menunggu reboot. Restart perangkat 1× agar injeksi per-game aktif."
                        !engineHealth.zygiskRuntimeActive ->
                            "Zygisk (Magisk / Zygisk Next / ReZygisk / NeoZygisk) belum terdeteksi aktif. Aktifkan dukungan Zygisk di manajer root & reboot 1× agar injeksi per-game bekerja penuh."
                        !engineHealth.moduleSoPresent ->
                            "${engineHealth.zygiskVariant} terdeteksi aktif, tetapi file zygisk/*.so pada modul Lynx belum ditemukan. Pasang ulang zip modul Lynx terbaru lalu reboot 1×."
                        !isUnlockerMasterEnabled ->
                            "Mode Aman aktif — modul unlocker dicabut sementara tanpa restart sambil menyimpan konfigurasi game."
                        else ->
                            "Injeksi selektif hanya pada game terdaftar; layanan perbankan, Play Services & sistem otomatis dilewati (DLCLOSE)."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val pills = buildList {
                        add(
                            Triple(
                                when {
                                    engineHealth.zygiskNeedsReboot -> "Engine: ${engineHealth.zygiskVariant} (Reboot)"
                                    engineHealth.zygiskRuntimeActive -> "Engine: ${engineHealth.zygiskVariant}"
                                    else -> "Engine: Nonaktif"
                                },
                                engineHealth.zygiskRuntimeActive,
                                semantic.safe
                            )
                        )
                        if (engineHealth.zygiskRuntimeActive && !engineHealth.moduleSoPresent) {
                            add(Triple("Library .so: Hilang", true, semantic.warn))
                        }
                        add(
                            Triple(
                                if (engineHealth.watchdogActive) "Watchdog Aktif" else "Tanpa Watchdog",
                                engineHealth.watchdogActive,
                                colorScheme.primary
                            )
                        )
                        add(
                            Triple(
                                if (engineHealth.debugLogEnabled) "Debug Logcat ON" else "Mode Aman",
                                !engineHealth.debugLogEnabled,
                                if (engineHealth.debugLogEnabled) semantic.warn else semantic.safe
                            )
                        )
                    }
                    pills.forEach { (pillLabel, isGood, goodColor) ->
                        val c = if (isGood) goodColor else colorScheme.onSurfaceVariant
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = c.copy(alpha = 0.12f),
                            border = BorderStroke(0.7.dp, c.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = pillLabel,
                                color = c,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Controls Card (Master Switch, Debug Switch & Hook Proof)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxSwitch(
                    label = "Injeksi Game Unlocker (Master ON/OFF)",
                    subLabel = if (isUnlockerMasterEnabled) {
                        "Aktif selektif untuk game terdaftar tanpa perlu reboot saat ubah preset"
                    } else {
                        "Dimatikan sementara (Mode Aman) • Aturan per-game tetap disimpan"
                    },
                    checked = isUnlockerMasterEnabled,
                    onCheckedChange = { next ->
                        val prev = isUnlockerMasterEnabled
                        isUnlockerMasterEnabled = next
                        scope.launch {
                            val ok = LynxGraphicsEngineRepository.setUnlockerMasterEnabled(next)
                            if (!ok) isUnlockerMasterEnabled = prev
                            engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                        }
                    }
                )

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                LynxSwitch(
                    label = "Mode Debug Logcat (unlocker_debug)",
                    subLabel = if (engineHealth.debugLogEnabled) {
                        "Mencatat tag LynxUnlock di logcat untuk diagnosa injeksi"
                    } else {
                        "Mode Aman (Bawaan) • Tidak menulis log ke logcat"
                    },
                    checked = engineHealth.debugLogEnabled,
                    onCheckedChange = { next ->
                        val prev = engineHealth.debugLogEnabled
                        engineHealth = engineHealth.copy(debugLogEnabled = next)
                        scope.launch {
                            val ok = LynxGraphicsEngineRepository.setUnlockerDebugEnabled(next)
                            if (!ok) engineHealth = engineHealth.copy(debugLogEnabled = prev)
                        }
                    }
                )

                // Collapsible Live Hook Proof
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    val nextExpand = !showHookProof
                                    showHookProof = nextExpand
                                    if (nextExpand) {
                                        scope.launch {
                                            engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Bukti Hook Live (${engineHealth.recentHooks.size} entri)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                            }
                            Icon(
                                imageVector = if (showHookProof) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(visible = showHookProof) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = {
                                            scope.launch {
                                                engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = colorScheme.primaryContainer,
                                        border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                            Text(
                                                "Muat Ulang Log",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            scope.launch {
                                                LynxGraphicsEngineRepository.clearUnlockerRuntimeLog()
                                                engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                            Text(
                                                "Bersihkan",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                if (engineHealth.recentHooks.isEmpty()) {
                                    Text(
                                        text = "Belum ada injeksi tercatat. Buka game yang sudah dikonfigurasi lalu ketuk Muat Ulang Log.",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    engineHealth.recentHooks.take(8).forEach { ev ->
                                        val timeStr = try {
                                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ev.epochSec * 1000L))
                                        } catch (_: Exception) {
                                            "--:--:--"
                                        }
                                        val tierTag = when {
                                            (ev.flags and 4) != 0 -> "Tier 3 GPU GL"
                                            (ev.flags and 2) != 0 -> "Tier 2 Deep"
                                            else -> "Tier 1 Stealth"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                                    Text(
                                                        text = "${ev.packageName} (PID ${ev.pid})",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${ev.presetId} • ${ev.model} • $tierTag" +
                                                            (if (ev.dlclosed) " • DLCLOSE" else "") +
                                                            (if (ev.gpuRenderer.isNotBlank()) " • ${ev.gpuRenderer}" else ""),
                                                        fontSize = 11.sp,
                                                        color = if (ev.dlclosed) semantic.safe else colorScheme.primary
                                                    )
                                                }
                                                Text(
                                                    text = timeStr,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = colorScheme.onSurfaceVariant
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
        }

        // 3. Global Force Peak FPS Unlocker (Moved out of Display tab)
        val forcedFpsUnlockerHz = uiState.forcedFpsUnlockerHz
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
            modifier = Modifier.fillMaxWidth()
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Buka Limit FPS Game (Global)",
                                color = colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Override kemampuan frame rate terdeteksi oleh game",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (forcedFpsUnlockerHz > 0) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.7.dp,
                            if (forcedFpsUnlockerHz > 0) colorScheme.primary.copy(alpha = 0.6f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                    ) {
                        Text(
                            text = if (forcedFpsUnlockerHz > 0) "${forcedFpsUnlockerHz} FPS" else "Standar",
                            color = if (forcedFpsUnlockerHz > 0) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Clean uniform 2-row selector grid (No oversized green block)
                val isStdSelected = forcedFpsUnlockerHz == 0
                Surface(
                    onClick = { viewModel.setForcedFpsUnlocker(0) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isStdSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        if (isStdSelected) 1.1.dp else 0.75.dp,
                        if (isStdSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.8f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Standar (Limit Sistem Android)",
                                color = if (isStdSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                fontWeight = if (isStdSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "Ikuti batas frame rate asli dari panel perangkat",
                                color = if (isStdSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        if (isStdSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(90, 120, 144, 240).chunked(2).forEach { rowFps ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowFps.forEach { fps ->
                                val isSel = forcedFpsUnlockerHz == fps
                                Surface(
                                    onClick = { viewModel.setForcedFpsUnlocker(fps) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (isSel) 1.1.dp else 0.75.dp,
                                        if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "$fps FPS",
                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.5.sp
                                        )
                                        Text(
                                            text = "Paksa Terbuka",
                                            color = if (isSel) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Per-Game Spoofer & Unlocker Rules Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Aturan Injeksi & Spoof Per-Game",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                // Quick-add installed popular games
                val installedPkgSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
                val configuredPkgSet = remember(unlockRules) { unlockRules.map { it.packageName }.toSet() }
                val quickGames = remember(installedPkgSet, configuredPkgSet) {
                    LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES
                        .filter { it.packageName in installedPkgSet && it.packageName !in configuredPkgSet }
                }
                if (quickGames.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Terdeteksi di Perangkat (Ketuk 1× untuk Unlock Cepat):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickGames.forEach { qg ->
                                val appLabel = installedApps.firstOrNull { it.packageName == qg.packageName }?.label?.ifBlank { qg.displayName } ?: qg.displayName
                                val existingRule = rules.firstOrNull { it.packageName == qg.packageName }
                                Surface(
                                    onClick = {
                                        editingRule = (existingRule ?: PerAppGraphicsRule(
                                            packageName = qg.packageName,
                                            appName = appLabel,
                                            driverType = "default"
                                        )).copy(
                                            fpsUnlockPreset = qg.defaultPreset,
                                            unlockDeepProps = true,
                                            unlockGpuSpoof = false,
                                            unlockMainProcessOnly = true,
                                            unlockOverlayFps = qg.recommendedFps,
                                            unlockDownscaleFactor = "off",
                                            autoRestartOnSave = true
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AddCircleOutline,
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column {
                                            Text(
                                                text = appLabel,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.onSurface
                                            )
                                            Text(
                                                text = qg.badge,
                                                fontSize = 11.sp,
                                                color = colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (unlockRules.isEmpty()) {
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
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Belum ada aturan spoof/unlocker aktif. Tambahkan game untuk membuka preset grafis Ultra/120 FPS via Zygisk.",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        unlockRules.forEach { rule ->
                            UnlockerRuleRowCard(
                                rule = rule,
                                onEdit = { editingRule = rule },
                                onDelete = { pendingDeleteRule = rule }
                            )
                        }
                    }
                }

                Button(
                    onClick = { showAppPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer
                    ),
                    border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tambah Game / Aturan Spoof", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showAppPicker) {
        LynxPerAppPickerDialog(
            installedApps = installedApps,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                showAppPicker = false
                val existing = rules.find { it.packageName == app.packageName }
                editingRule = existing ?: PerAppGraphicsRule(
                    packageName = app.packageName,
                    appName = app.label,
                    driverType = "default",
                    fpsUnlockPreset = "rog8",
                    unlockDeepProps = true,
                    unlockMainProcessOnly = true
                )
            }
        )
    }

    pendingDeleteRule?.let { target ->
        LynxConfirmDialog(
            title = "Hapus Injeksi Unlocker?",
            message = "Spoofing Zygisk dan target FPS game untuk ${target.appName.ifBlank { target.packageName }} akan dinonaktifkan.",
            confirmLabel = "Hapus Aturan",
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                val clearedUnlock = target.copy(
                    fpsUnlockPreset = "none",
                    unlockGpuSpoof = false,
                    unlockGpuRendererOverride = "",
                    unlockOverlayFps = 0,
                    unlockDownscaleFactor = "off"
                )
                if (clearedUnlock.driverType == "default" && !clearedUnlock.useAngle && clearedUnlock.targetRefreshRate == 0) {
                    viewModel.deletePerAppGraphicsRule(target.packageName, context)
                } else {
                    viewModel.savePerAppGraphicsRule(clearedUnlock, context)
                }
                pendingDeleteRule = null
            },
            onDismiss = { pendingDeleteRule = null }
        )
    }

    editingRule?.let { currentEdit ->
        UnlockerRuleEditorDialog(
            rule = currentEdit,
            engineHealth = engineHealth,
            supportedRates = supportedRates,
            onDismiss = { editingRule = null },
            onSave = { updated ->
                viewModel.savePerAppGraphicsRule(updated, context)
                editingRule = null
            }
        )
    }
}

@Composable
private fun UnlockerRuleRowCard(
    rule: PerAppGraphicsRule,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIconImage(
                            packageName = rule.packageName,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Column {
                        Text(
                            text = rule.appName.ifBlank { rule.packageName },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            softWrap = true
                        )
                        Text(
                            text = rule.packageName,
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            softWrap = true
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = localizedUiText("Edit Aturan"),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = localizedUiText("Hapus Aturan"),
                            tint = SemanticDanger,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (rule.fpsUnlockPreset.isNotBlank() && rule.fpsUnlockPreset != "none") {
                    val presetLabel = if (rule.fpsUnlockPreset == "custom") {
                        "Kustom (${rule.customModel.ifBlank { "Custom" }})"
                    } else {
                        LynxGraphicsEngineRepository.findUnlockPreset(rule.fpsUnlockPreset)?.label ?: rule.fpsUnlockPreset
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = semantic.safe.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, semantic.safe.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "Unlock: $presetLabel",
                            color = semantic.safe,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    val (tierText, tierColor) = when {
                        rule.unlockGpuSpoof -> "Full + GPU GL" to semantic.warn
                        rule.unlockDeepProps -> "Deep Native" to colorScheme.primary
                        else -> "Stealth • DLCLOSE" to semantic.safe
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = tierColor.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, tierColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = tierText,
                            color = tierColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (rule.unlockOverlayFps > 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "Overlay ${rule.unlockOverlayFps} FPS",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")) {
                    val scalePct = when (rule.unlockDownscaleFactor) {
                        "0.9" -> "90%"
                        "0.85" -> "85%"
                        else -> "75%"
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "Scale $scalePct",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnlockerRuleEditorDialog(
    rule: PerAppGraphicsRule,
    engineHealth: UnlockerEngineHealth,
    supportedRates: List<Int>,
    onDismiss: () -> Unit,
    onSave: (PerAppGraphicsRule) -> Unit
) {
    val isZygiskActive = engineHealth.zygiskActive
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val cardAccent = colorScheme.primary

    var selectedRefreshRate by remember { mutableStateOf(rule.targetRefreshRate) }
    var selectedUnlockPreset by remember { mutableStateOf(rule.fpsUnlockPreset.ifBlank { "none" }) }
    var unlockDeepProps by remember { mutableStateOf(rule.unlockDeepProps) }
    var unlockGpuSpoof by remember { mutableStateOf(rule.unlockGpuSpoof) }
    var unlockGpuRendererOverride by remember { mutableStateOf(rule.unlockGpuRendererOverride) }
    var unlockMainProcessOnly by remember { mutableStateOf(rule.unlockMainProcessOnly) }
    var customManufacturer by remember { mutableStateOf(rule.customManufacturer) }
    var customBrand by remember { mutableStateOf(rule.customBrand) }
    var customModel by remember { mutableStateOf(rule.customModel) }
    var customDevice by remember { mutableStateOf(rule.customDevice) }
    var customSocModel by remember { mutableStateOf(rule.customSocModel) }
    var customGpuRenderer by remember { mutableStateOf(rule.customGpuRenderer) }
    var unlockOverlayFps by remember { mutableStateOf(rule.unlockOverlayFps) }
    var unlockDownscaleFactor by remember { mutableStateOf(rule.unlockDownscaleFactor.ifBlank { "off" }) }
    var autoRestartOnSave by remember { mutableStateOf(rule.autoRestartOnSave) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(cardAccent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    AppIconImage(
                        packageName = rule.packageName,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                Column {
                    Text(
                        "Konfigurasi Spoof & Unlocker",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = rule.appName.ifBlank { rule.packageName },
                        fontSize = 11.5.sp,
                        color = cardAccent,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = true
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when {
                        engineHealth.zygiskNeedsReboot ->
                            "Modul ${engineHealth.zygiskVariant} menunggu reboot — restart perangkat 1× agar spoof perangkat aktif di proses game."
                        !engineHealth.zygiskRuntimeActive ->
                            "Zygisk (Magisk / Zygisk Next / ReZygisk / NeoZygisk) belum aktif — aktifkan modul Zygisk lalu reboot 1× agar spoof perangkat bekerja di proses game."
                        !engineHealth.moduleSoPresent ->
                            "${engineHealth.zygiskVariant} aktif, tetapi file zygisk/*.so modul Lynx belum ditemukan — pasang ulang zip modul Lynx lalu reboot 1×."
                        else ->
                            "Mendukung 3-Tier Spoofing (Stealth DLCLOSE, Deep Native C++, hingga OpenGL GL_RENDERER) khusus proses game via Zygisk."
                    },
                    fontSize = 11.sp,
                    color = if (!isZygiskActive) semantic.warn else colorScheme.onSurfaceVariant
                )

                val presets = LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val isSel = selectedUnlockPreset == preset.id
                                Surface(
                                    onClick = { selectedUnlockPreset = preset.id },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (isSel) 1.dp else 0.75.dp,
                                        if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(
                                            text = preset.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                val activePresetObj = presets.firstOrNull { it.id == selectedUnlockPreset }
                if (selectedUnlockPreset == "custom") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, cardAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Identitas Perangkat Kustom",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = cardAccent
                            )
                            OutlinedTextField(
                                value = customModel,
                                onValueChange = { customModel = it },
                                label = { Text("Model Perangkat (wajib)", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = customManufacturer,
                                    onValueChange = { customManufacturer = it },
                                    label = { Text("Manufacturer", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = customBrand,
                                    onValueChange = { customBrand = it },
                                    label = { Text("Brand", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = customDevice,
                                    onValueChange = { customDevice = it },
                                    label = { Text("Device", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = customSocModel,
                                    onValueChange = { customSocModel = it },
                                    label = { Text("SoC (SM8750)", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = customGpuRenderer,
                                onValueChange = { customGpuRenderer = it },
                                label = { Text("GPU Renderer (opsional)", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else if (activePresetObj != null && activePresetObj.id != "none") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${activePresetObj.model} • ${activePresetObj.category.ifBlank { activePresetObj.socModel }}" +
                                    (if (activePresetObj.gpuRenderer.isNotBlank()) " • ${activePresetObj.gpuRenderer}" else ""),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = semantic.safe
                            )
                            if (activePresetObj.recommendedFor.isNotBlank()) {
                                Text(
                                    text = "Cocok untuk: ${activePresetObj.recommendedFor}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurface
                                )
                            }
                            Text(
                                text = activePresetObj.note,
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (selectedUnlockPreset != "none") {
                    val selectedTier = when {
                        unlockGpuSpoof -> 3
                        unlockDeepProps -> 2
                        else -> 1
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Tingkat Injeksi Zygisk (3-Tier)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple(1, "1. Stealth", "DLCLOSE tanpa jejak"),
                                Triple(2, "2. Deep Native", "SysProp + libcutils"),
                                Triple(3, "3. Full + GPU", "Bypass GL_RENDERER")
                            ).forEach { (tier, titleLabel, descLabel) ->
                                val isSel = selectedTier == tier
                                Surface(
                                    onClick = {
                                        when (tier) {
                                            1 -> { unlockDeepProps = false; unlockGpuSpoof = false }
                                            2 -> { unlockDeepProps = true; unlockGpuSpoof = false }
                                            3 -> { unlockDeepProps = true; unlockGpuSpoof = true }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 54.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (isSel) 1.dp else 0.75.dp,
                                        if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                    )
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = titleLabel,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = descLabel,
                                            fontSize = 11.sp,
                                            color = if (isSel) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            lineHeight = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (unlockGpuSpoof) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = semantic.warn.copy(alpha = 0.08f),
                            border = BorderStroke(0.7.dp, semantic.warn.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "GPU Renderer Spoof (Pilih Sesuai GPU)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.warn
                                )
                                val gpuChoices = listOf("" to "Ikut Preset") + LynxGraphicsEngineRepository.GPU_RENDERER_SAFE_PRESETS
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    gpuChoices.chunked(2).forEach { rowChoices ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            rowChoices.forEach { (gpuSpec, gpuLabel) ->
                                                val isSel = unlockGpuRendererOverride == gpuSpec
                                                Surface(
                                                    onClick = { unlockGpuRendererOverride = gpuSpec },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 44.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                                    border = BorderStroke(
                                                        if (isSel) 1.dp else 0.7.dp,
                                                        if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                                    )
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                                        Text(
                                                            text = gpuLabel,
                                                            fontSize = 11.sp,
                                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowChoices.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LynxSwitch(
                        label = "Hanya Proses Utama (Skip WebView/Push)",
                        subLabel = "Otomatis lewati :webview/:push agar login Google/SSO stabil",
                        checked = unlockMainProcessOnly,
                        onCheckedChange = { unlockMainProcessOnly = it }
                    )
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Target Overlay FPS + Render Downscale + Target Panel Refresh Rate
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Target FPS Game Overlay (Android)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Auto", 60 to "60", 90 to "90", 120 to "120", 144 to "144").forEach { (fpsVal, fpsLabel) ->
                            val isSel = unlockOverlayFps == fpsVal
                            Surface(
                                onClick = { unlockOverlayFps = fpsVal },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(if (isSel) 1.dp else 0.75.dp, if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f))
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                                    Text(
                                        text = fpsLabel,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Render Downscale (Game Mode)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("off" to "100%", "0.9" to "90%", "0.85" to "85%", "0.75" to "75%").forEach { (scaleVal, scaleLabel) ->
                            val isSel = unlockDownscaleFactor == scaleVal
                            Surface(
                                onClick = { unlockDownscaleFactor = scaleVal },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(if (isSel) 1.dp else 0.75.dp, if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f))
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                                    Text(
                                        text = scaleLabel,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                val refreshOptions = listOf(0 to "Bawaan") + supportedRates.map { it to "$it Hz" }
                if (refreshOptions.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Kunci Refresh Rate Panel Saat Game Aktif", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        refreshOptions.chunked(3).forEach { rowItems ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowItems.forEach { (hz, label) ->
                                    val isSel = selectedRefreshRate == hz
                                    Surface(
                                        onClick = { selectedRefreshRate = hz },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(if (isSel) 1.dp else 0.75.dp, if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }

                LynxSwitch(
                    label = "Terapkan Langsung Tanpa Reboot",
                    subLabel = "Otomatis force-stop aplikasi saat simpan agar preset baru aktif saat game dibuka kembali",
                    checked = autoRestartOnSave,
                    onCheckedChange = { autoRestartOnSave = it }
                )
            }
        },
        confirmButton = {
            val isCustomInvalid = selectedUnlockPreset == "custom" && customModel.isBlank()
            Button(
                enabled = !isCustomInvalid,
                onClick = {
                    onSave(
                        rule.copy(
                            targetRefreshRate = selectedRefreshRate,
                            fpsUnlockPreset = selectedUnlockPreset,
                            unlockDeepProps = unlockDeepProps,
                            unlockGpuSpoof = unlockGpuSpoof,
                            unlockGpuRendererOverride = unlockGpuRendererOverride.trim(),
                            unlockMainProcessOnly = unlockMainProcessOnly,
                            customManufacturer = customManufacturer.trim(),
                            customBrand = customBrand.trim(),
                            customModel = customModel.trim(),
                            customDevice = customDevice.trim(),
                            customSocModel = customSocModel.trim(),
                            customGpuRenderer = customGpuRenderer.trim(),
                            unlockOverlayFps = unlockOverlayFps,
                            unlockDownscaleFactor = unlockDownscaleFactor,
                            autoRestartOnSave = autoRestartOnSave
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cardAccent,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Text("Simpan Konfigurasi", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Batal", color = colorScheme.onSurfaceVariant)
            }
        },
        containerColor = BgModalSheet
    )
}
