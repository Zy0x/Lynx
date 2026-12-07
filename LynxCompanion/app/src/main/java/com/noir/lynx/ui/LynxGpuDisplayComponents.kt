package com.noir.lynx.ui

import com.noir.lynx.core.locale.localizedUiText

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*

import java.util.Locale
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.display.DisplayPipelineInfo
import com.noir.lynx.hardware.DisplayModeInfo
import com.noir.lynx.hardware.GpuBackend
import com.noir.lynx.hardware.GraphicsCapabilities
import com.noir.lynx.hardware.NodeStatus
import com.noir.lynx.lab.DropCorrelator
import com.noir.lynx.lab.DropEvent
import com.noir.lynx.lab.FrameSessionReport
import java.text.SimpleDateFormat
import java.util.*


// ============================================================
//  1. GPU & DISPLAY TOP NAVIGATION (3 TABS: TUNING, LAB, INFO)
// ============================================================

@Composable
fun GpuDisplayTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) = com.noir.lynx.feature.gpu.ui.GpuDisplayTabRow(selectedTab, onSelectTab, modifier)

// ============================================================
//  2. COLOR MANAGEMENT CARD (SURFACEFLINGER MATRIX + KCAL)
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerAppGraphicsHubCard(
    rules: List<PerAppGraphicsRule>,
    installedApps: List<AppInfo>,
    supportedRates: List<Int> = listOf(60),
    isAngleSupported: Boolean = true,
    isGameDriverSupported: Boolean = false,
    installedDriverPackages: List<String> = emptyList(),
    onSaveRule: (PerAppGraphicsRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    isZygiskActive: Boolean? = null,
    wrapInCard: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cardAccent = MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()
    var showAppPicker by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }
    var pendingDeleteRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isUnlockerMasterEnabled by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        isUnlockerMasterEnabled = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerMasterEnabled()
    }

    val cardContent = @Composable {
        Column(modifier = Modifier.fillMaxWidth()) {
        // --- 0. Zygisk Deep Unlocker v2 Status Strip + Master Kill-Switch ---
        val statusColor = when {
            isZygiskActive == false -> SemanticWarn
            !isUnlockerMasterEnabled -> TextSecondary
            isZygiskActive == true -> SemanticSafe
            else -> cardAccent
        }
        val statusText = when {
            isZygiskActive == false -> "Zygisk/ReZygisk belum aktif — aktifkan modul Zygisk di manajer root & reboot 1× agar Unlocker v2 aktif"
            !isUnlockerMasterEnabled -> "Mode Aman / Stealth Aktif • Injeksi unlocker dimatikan instan untuk semua aplikasi tanpa reboot HP (aturan tetap tersimpan)"
            isZygiskActive == true -> "Zygisk Deep Unlocker v2 Aktif • Ganti preset & matikan/hidupkan injeksi langsung berlaku tanpa reboot HP"
            else -> "Memeriksa status engine Zygisk Deep Unlocker v2..."
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = statusColor.copy(alpha = 0.10f),
            border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isZygiskActive == false) Icons.Default.Warning else Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            LynxSwitch(
                label = "Injeksi Game Unlocker (Master ON/OFF)",
                subLabel = if (isUnlockerMasterEnabled) {
                    "Aktif selektif hanya di game terdaftar • Perbankan & Play Services otomatis dilewati (DLCLOSE). Matikan instan tanpa reboot."
                } else {
                    "Nonaktif sementara (Mode Aman/Stealth) • Semua injeksi dilepas seketika tanpa reboot & aturan game tetap tersimpan."
                },
                checked = isUnlockerMasterEnabled,
                onCheckedChange = { next ->
                    val prev = isUnlockerMasterEnabled
                    isUnlockerMasterEnabled = next
                    scope.launch {
                        val ok = com.noir.lynx.data.LynxGraphicsEngineRepository.setUnlockerMasterEnabled(next)
                        if (!ok) isUnlockerMasterEnabled = prev
                    }
                }
            )
        }

        // --- 0b. 1-Tap Quick-Add Installed Popular Games ---
        val installedPkgSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
        val configuredPkgSet = remember(rules) { rules.map { it.packageName }.toSet() }
        val quickGames = remember(installedPkgSet, configuredPkgSet) {
            com.noir.lynx.data.LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES
                .filter { it.packageName in installedPkgSet && it.packageName !in configuredPkgSet }
        }
        if (quickGames.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Text(
                    text = "Terdeteksi di Perangkat (Ketuk 1× untuk Unlock Cepat):",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickGames.forEach { qg ->
                        val appLabel = installedApps.firstOrNull { it.packageName == qg.packageName }?.label?.ifBlank { qg.displayName } ?: qg.displayName
                        Surface(
                            onClick = {
                                editingRule = PerAppGraphicsRule(
                                    packageName = qg.packageName,
                                    appName = appLabel,
                                    driverType = if (isGameDriverSupported) "game" else "default",
                                    useAngle = false,
                                    targetRefreshRate = qg.recommendedFps.coerceAtLeast(0),
                                    fpsUnlockPreset = qg.defaultPreset,
                                    unlockDeepProps = true,
                                    unlockOverlayFps = qg.recommendedFps,
                                    unlockDownscaleFactor = "off",
                                    autoRestartOnSave = true
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = cardAccent.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, cardAccent.copy(alpha = 0.35f)),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircleOutline,
                                    contentDescription = null,
                                    tint = cardAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = appLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = qg.badge,
                                        fontSize = 10.sp,
                                        color = cardAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 1. Rules List or Empty State ---
        if (rules.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = if (wrapInCard) BorderStroke(0.8.dp, BorderGlass) else null,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = cardAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Belum ada konfigurasi game/aplikasi. Tambahkan game favorit Anda untuk mengaktifkan Game Driver AOSP atau translasi ANGLE Vulkan.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rules.forEach { rule ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (wrapInCard) BgElevated else BgSurfaceLowest,
                        border = if (wrapInCard) BorderStroke(1.dp, BorderGlass) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(cardAccent.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AppIconImage(
                                            packageName = rule.packageName,
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = rule.appName.ifBlank { rule.packageName },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            softWrap = true
                                        )
                                        Text(
                                            text = rule.packageName,
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            softWrap = true
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = { editingRule = rule },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = localizedUiText("Edit Aturan"),
                                            tint = cardAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteRule = rule },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = localizedUiText("Hapus Aturan"),
                                            tint = SemanticDanger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // Badges Row
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Driver Type Badge
                                val (driverLabel, driverColor) = when (rule.driverType) {
                                    "game" -> Pair("Game Driver", cardAccent)
                                    "prerelease" -> Pair("Prerelease Driver", SemanticWarn)
                                    else -> Pair("Bawaan Sistem", TextSecondary)
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (rule.driverType == "default") BgElevated else driverColor.copy(alpha = 0.12f),
                                    border = BorderStroke(0.6.dp, if (rule.driverType == "default") BorderSubtle else driverColor.copy(alpha = 0.30f))
                                ) {
                                    Text(
                                        text = driverLabel,
                                        color = driverColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }

                                // ANGLE Badge
                                if (rule.useAngle) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = cardAccent.copy(alpha = 0.12f),
                                        border = BorderStroke(0.6.dp, cardAccent.copy(alpha = 0.30f))
                                    ) {
                                        Text(
                                            text = "ANGLE Vulkan",
                                            color = cardAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                // Refresh Rate Badge (neutral metadata pill)
                                if (rule.targetRefreshRate > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "${rule.targetRefreshRate} Hz",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                // 120Hz / Ultra Game Unlocker Badges
                                if (rule.fpsUnlockPreset.isNotBlank() && rule.fpsUnlockPreset != "none") {
                                    val presetLabel = com.noir.lynx.data.LynxGraphicsEngineRepository
                                        .findUnlockPreset(rule.fpsUnlockPreset)?.label ?: rule.fpsUnlockPreset
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = SemanticSafe.copy(alpha = 0.14f),
                                        border = BorderStroke(0.6.dp, SemanticSafe.copy(alpha = 0.40f))
                                    ) {
                                        Text(
                                            text = "Unlock: $presetLabel",
                                            color = SemanticSafe,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (rule.unlockDeepProps) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = cardAccent.copy(alpha = 0.12f),
                                            border = BorderStroke(0.6.dp, cardAccent.copy(alpha = 0.35f))
                                        ) {
                                            Text(
                                                text = "Deep Props",
                                                color = cardAccent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                if (rule.unlockOverlayFps > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "Overlay ${rule.unlockOverlayFps} FPS",
                                            color = TextSecondary,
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
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "Scale $scalePct",
                                            color = TextSecondary,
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
            }
        }

        // --- 2. Add App Button ---
        Surface(
            onClick = {
                searchQuery = ""
                showAppPicker = true
            },
            shape = RoundedCornerShape(12.dp),
            color = cardAccent.copy(alpha = 0.15f),
            border = BorderStroke(1.dp, cardAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = cardAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Tambah Aplikasi / Game",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = cardAccent
                )
            }
        }
    }
    }

    if (wrapInCard) {
        LynxCard(
            title = "Manajemen Rendering Per-Aplikasi",
            subtitle = "Konfigurasi Game Driver (ANGLE & Refresh Rate) khusus per judul game",
            icon = Icons.Default.SportsEsports,
            accentColor = cardAccent,
            modifier = modifier
        ) {
            cardContent()
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            cardContent()
        }
    }

    // --- Modal 1: App Picker Dialog ---
    if (showAppPicker) {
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
            onDismissRequest = { showAppPicker = false },
            title = {
                Text(
                    "Pilih Aplikasi / Game",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LynxSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Cari nama game atau paket...",
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = cardAccent
                    )

                    if (filteredApps.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Aplikasi tidak ditemukan", fontSize = 12.sp, color = TextSecondary)
                        }
                    } else {
                        val pickerListState = rememberLazyListState()
                        LazyColumn(
                            state = pickerListState,
                            flingBehavior = rememberFluidFlingBehavior(),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(
                                items = filteredApps,
                                key = { it.packageName },
                                contentType = { "gpu_app_picker_row" }
                            ) { app ->
                                Surface(
                                    onClick = {
                                        showAppPicker = false
                                        val existing = rules.find { it.packageName == app.packageName }
                                        editingRule = existing ?: PerAppGraphicsRule(
                                            packageName = app.packageName,
                                            appName = app.label,
                                            driverType = "game",
                                            useAngle = false,
                                            targetRefreshRate = 0
                                        )
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = BgElevated,
                                    border = BorderStroke(0.6.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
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
                                                .background(if (app.isGame) cardAccent.copy(alpha = 0.12f) else BgSurfaceLowest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AppIconImage(
                                                packageName = app.packageName,
                                                modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp))
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = app.label.ifBlank { app.packageName },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                softWrap = true
                                            )
                                            Text(
                                                text = app.packageName,
                                                fontSize = 11.sp,
                                                color = TextSecondary,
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
                    onClick = { showAppPicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = TextSecondary)
                }
            },
            containerColor = BgModalSheet
        )
    }

    pendingDeleteRule?.let { target ->
        LynxConfirmDialog(
            title = "Hapus Aturan Grafis?",
            message = "Konfigurasi driver dan refresh rate untuk ${target.appName.ifBlank { target.packageName }} akan dikembalikan ke bawaan sistem.",
            confirmLabel = "Hapus Aturan",
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                onDeleteRule(target.packageName)
                pendingDeleteRule = null
            },
            onDismiss = { pendingDeleteRule = null }
        )
    }

    // --- Modal 2: Edit / Configure Rule Dialog ---
    editingRule?.let { currentEdit ->
        var selectedDriver by remember { mutableStateOf(currentEdit.driverType) }
        var useAngle by remember { mutableStateOf(currentEdit.useAngle) }
        var selectedRefreshRate by remember { mutableStateOf(currentEdit.targetRefreshRate) }
        var selectedUnlockPreset by remember { mutableStateOf(currentEdit.fpsUnlockPreset.ifBlank { "none" }) }
        var unlockDeepProps by remember { mutableStateOf(currentEdit.unlockDeepProps) }
        var unlockOverlayFps by remember { mutableStateOf(currentEdit.unlockOverlayFps) }
        var unlockDownscaleFactor by remember { mutableStateOf(currentEdit.unlockDownscaleFactor.ifBlank { "off" }) }
        var autoRestartOnSave by remember { mutableStateOf(currentEdit.autoRestartOnSave) }

        AlertDialog(
            onDismissRequest = { editingRule = null },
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
                            packageName = currentEdit.packageName,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Column {
                        Text(
                            "Konfigurasi Rendering Grafis",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = currentEdit.appName.ifBlank { currentEdit.packageName },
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
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Driver Type (Gated by genuine installed Game Driver package check)
                    Column {
                        Text("Tipe Driver GPU (AOSP)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        val driverSubtitle = if (isGameDriverSupported) {
                            "Pilih varian driver GPU terdeteksi (${installedDriverPackages.joinToString(", ").ifBlank { "AOSP Driver" }})"
                        } else {
                            "Paket Game/Prerelease Driver tidak terpasang pada ROM ini — tetap menggunakan driver bawaan sistem."
                        }
                        Text(driverSubtitle, fontSize = 11.sp, color = if (isGameDriverSupported) TextSecondary else SemanticWarn, modifier = Modifier.padding(bottom = 6.dp))
                        if (isGameDriverSupported) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    Pair("default", "Bawaan"),
                                    Pair("game", "Game Driver"),
                                    Pair("prerelease", "Prerelease")
                                ).forEach { (type, label) ->
                                    val isSel = selectedDriver == type
                                    Surface(
                                        onClick = { selectedDriver = type },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) cardAccent.copy(alpha = 0.2f) else BgElevated,
                                        border = BorderStroke(1.dp, if (isSel) cardAccent else BorderGlass)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp)) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) cardAccent else TextSecondary,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgElevated.copy(alpha = 0.45f),
                                border = BorderStroke(0.8.dp, BorderGlass),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (installedDriverPackages.isNotEmpty()) {
                                            "Driver tersedia: ${installedDriverPackages.joinToString(", ")}"
                                        } else {
                                            "Tidak ada APK Game Driver eksternal"
                                        },
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = BgSurfaceLowest,
                                        border = BorderStroke(0.6.dp, BorderGlass)
                                    ) {
                                        Text(
                                            text = "Bawaan Terkunci",
                                            color = SemanticWarn,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = BorderGlass)

                    // 2. ANGLE Layer Switch
                    if (isAngleSupported) {
                        LynxSwitch(
                            label = "Translasi ANGLE (OpenGL → Vulkan)",
                            subLabel = "Rute panggilan draw GL melalui backend Vulkan berkecepatan tinggi",
                            checked = useAngle,
                            onCheckedChange = { useAngle = it }
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgElevated.copy(alpha = 0.4f),
                            border = BorderStroke(0.8.dp, BorderGlass),
                            modifier = Modifier.fillMaxWidth().alpha(0.55f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Translasi ANGLE (OpenGL → Vulkan)", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Tidak didukung pada OS/Hardware ini", color = SemanticWarn, fontSize = 11.sp)
                                }
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(0.6.dp, BorderGlass)
                                ) {
                                    Text(
                                        text = "Tidak Didukung",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = BorderGlass)

                    // 3. Target Refresh Rate
                    Column {
                        Text("Kunci Refresh Rate Layar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text("Target frame rate display saat game ini berada di layar depan", fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(bottom = 8.dp))
                        val refreshOptions = listOf(Pair(0, "Bawaan")) + supportedRates.map { Pair(it, "$it Hz") }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            refreshOptions.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowItems.forEach { (hz, label) ->
                                        val isSel = selectedRefreshRate == hz
                                        Surface(
                                            onClick = { selectedRefreshRate = hz },
                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) cardAccent.copy(alpha = 0.14f) else BgElevated,
                                            border = BorderStroke(if (isSel) 1.dp else 0.8.dp, if (isSel) cardAccent.copy(alpha = 0.50f) else BorderSubtle)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSel) cardAccent else TextSecondary,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = BorderGlass)

                    // 4. Universal Per-App 120 FPS & Ultra Graphics Deep Unlocker v2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column {
                            Text("Universal Deep Game Unlocker v2", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            val unlockDesc = if (isZygiskActive == false) {
                                "Zygisk/ReZygisk belum aktif — aktifkan modul Zygisk lalu reboot 1× agar identitas flagship berjalan di proses game. Setelah aktif, ganti preset cukup buka ulang game (tanpa reboot HP)."
                            } else {
                                "Mengubah Build + Native SystemProperties (ro.product.*, ro.board.platform, ro.soc.model, fingerprint) khusus di dalam proses game via Zygisk. Aman untuk Play Integrity & langsung aktif tanpa reboot HP."
                            }
                            Text(
                                text = unlockDesc,
                                fontSize = 11.sp,
                                color = if (isZygiskActive == false) SemanticWarn else TextSecondary,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }

                        val presets = com.noir.lynx.data.LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS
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
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) SemanticSafe.copy(alpha = 0.16f) else BgElevated,
                                            border = BorderStroke(
                                                if (isSel) 1.dp else 0.8.dp,
                                                if (isSel) SemanticSafe.copy(alpha = 0.55f) else BorderSubtle
                                            )
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                                Text(
                                                    text = preset.label,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSel) SemanticSafe else TextSecondary,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                    if (rowPresets.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        val activePresetObj = presets.firstOrNull { it.id == selectedUnlockPreset }
                        if (activePresetObj != null && activePresetObj.id != "none") {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.6.dp, BorderGlass),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${activePresetObj.model} • ${activePresetObj.category.ifBlank { activePresetObj.socModel }}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SemanticSafe
                                    )
                                    if (activePresetObj.recommendedFor.isNotBlank()) {
                                        Text(
                                            text = "Cocok untuk: ${activePresetObj.recommendedFor}",
                                            fontSize = 10.5.sp,
                                            color = TextPrimary
                                        )
                                    }
                                    Text(
                                        text = activePresetObj.note,
                                        fontSize = 10.5.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            LynxSwitch(
                                label = "Layer 2: Deep Native & SystemProperties Spoof",
                                subLabel = "Cegat pembacaan C++ (ro.product/soc/board/fingerprint) untuk PUBGM UE4, CODM & MLBB 120Hz",
                                checked = unlockDeepProps,
                                onCheckedChange = { unlockDeepProps = it }
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Target FPS Game Overlay (Android)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0 to "Auto", 60 to "60", 90 to "90", 120 to "120", 144 to "144").forEach { (fpsVal, fpsLabel) ->
                                    val isSel = unlockOverlayFps == fpsVal
                                    Surface(
                                        onClick = { unlockOverlayFps = fpsVal },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) cardAccent.copy(alpha = 0.16f) else BgElevated,
                                        border = BorderStroke(if (isSel) 1.dp else 0.8.dp, if (isSel) cardAccent.copy(alpha = 0.55f) else BorderSubtle)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                                            Text(
                                                text = fpsLabel,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) cardAccent else TextSecondary,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Render Downscale (Game Mode)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text("Turunkan resolusi render internal agar 90/120 FPS lebih stabil di GPU Mali", fontSize = 10.5.sp, color = TextSecondary)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("off" to "100%", "0.9" to "90%", "0.85" to "85%", "0.75" to "75%").forEach { (scaleVal, scaleLabel) ->
                                    val isSel = unlockDownscaleFactor == scaleVal
                                    Surface(
                                        onClick = { unlockDownscaleFactor = scaleVal },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) cardAccent.copy(alpha = 0.16f) else BgElevated,
                                        border = BorderStroke(if (isSel) 1.dp else 0.8.dp, if (isSel) cardAccent.copy(alpha = 0.55f) else BorderSubtle)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                                            Text(
                                                text = scaleLabel,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) cardAccent else TextSecondary,
                                                textAlign = TextAlign.Center
                                            )
                                        }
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newRule = currentEdit.copy(
                            driverType = selectedDriver,
                            useAngle = useAngle,
                            targetRefreshRate = selectedRefreshRate,
                            fpsUnlockPreset = selectedUnlockPreset,
                            unlockDeepProps = unlockDeepProps,
                            unlockOverlayFps = unlockOverlayFps,
                            unlockDownscaleFactor = unlockDownscaleFactor,
                            autoRestartOnSave = autoRestartOnSave
                        )
                        onSaveRule(newRule)
                        editingRule = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cardAccent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Simpan Konfigurasi", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingRule = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = BgModalSheet
        )
    }
}
