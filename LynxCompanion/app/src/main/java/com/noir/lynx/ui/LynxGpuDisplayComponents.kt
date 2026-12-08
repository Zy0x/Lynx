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
    var engineHealth by remember { mutableStateOf(UnlockerEngineHealth()) }
    var showHookProof by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val health = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerEngineHealth()
        engineHealth = health
        isUnlockerMasterEnabled = health.masterEnabled
    }

    val cardContent = @Composable {
        Column(modifier = Modifier.fillMaxWidth()) {
        // --- 0. Zygisk Deep Unlocker v3 Status Strip + Health Pills + Master Kill-Switch ---
        val resolvedZygiskActive = isZygiskActive ?: engineHealth.zygiskActive
        val statusColor = when {
            !resolvedZygiskActive -> SemanticWarn
            !isUnlockerMasterEnabled -> TextSecondary
            else -> SemanticSafe
        }
        val statusText = when {
            !resolvedZygiskActive -> "Zygisk/ReZygisk belum aktif — aktifkan modul Zygisk di manajer root & reboot 1× agar Unlocker v3 aktif"
            !isUnlockerMasterEnabled -> "Mode Aman / Stealth Aktif • Injeksi unlocker dimatikan instan untuk semua aplikasi tanpa reboot HP (aturan tetap tersimpan)"
            else -> "Zygisk Deep Unlocker v3 Aktif (${engineHealth.zygiskVariant}) • Ganti tier & preset langsung berlaku tanpa reboot HP"
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = statusColor.copy(alpha = 0.10f),
            border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (!resolvedZygiskActive) Icons.Default.Warning else Icons.Default.VerifiedUser,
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

                // Compact Health Pills: Engine + Watchdog + Logging Mode
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val pills = listOf(
                        Triple(
                            if (resolvedZygiskActive) "Engine: ${engineHealth.zygiskVariant}" else "Engine: Nonaktif",
                            resolvedZygiskActive,
                            SemanticSafe
                        ),
                        Triple(
                            if (engineHealth.watchdogActive) "Watchdog Aktif" else "Tanpa Watchdog",
                            engineHealth.watchdogActive,
                            cardAccent
                        ),
                        Triple(
                            if (engineHealth.debugLogEnabled) "Debug Logcat ON" else "Silent Stealth",
                            !engineHealth.debugLogEnabled,
                            if (engineHealth.debugLogEnabled) SemanticWarn else SemanticSafe
                        )
                    )
                    pills.forEach { (pillLabel, isGood, goodColor) ->
                        val c = if (isGood) goodColor else TextSecondary
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = c.copy(alpha = 0.12f),
                            border = BorderStroke(0.6.dp, c.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = pillLabel,
                                color = c,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LynxSwitch(
                label = "Injeksi Game Unlocker (Master ON/OFF)",
                subLabel = if (isUnlockerMasterEnabled) {
                    "Aktif selektif hanya di game terdaftar • Perbankan, Play Services & System otomatis dilewati (DLCLOSE). Matikan instan tanpa reboot."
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
                        engineHealth = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                    }
                }
            )

            LynxSwitch(
                label = "Mode Debug Logcat (unlocker_debug)",
                subLabel = if (engineHealth.debugLogEnabled) {
                    "Aktif • Mencatat tag LynxUnlock di logcat untuk diagnosa hook."
                } else {
                    "Silent Stealth (Default) • Tidak meninggalkan jejak log LynxUnlock di logcat."
                },
                checked = engineHealth.debugLogEnabled,
                onCheckedChange = { next ->
                    val prev = engineHealth.debugLogEnabled
                    engineHealth = engineHealth.copy(debugLogEnabled = next)
                    scope.launch {
                        val ok = com.noir.lynx.data.LynxGraphicsEngineRepository.setUnlockerDebugEnabled(next)
                        if (!ok) engineHealth = engineHealth.copy(debugLogEnabled = prev)
                    }
                }
            )

            // Collapsible Live Hook Proof Section
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderGlass),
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
                                        engineHealth = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerEngineHealth()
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
                                tint = cardAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Bukti Hook Live (${engineHealth.recentHooks.size} entri)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                        Icon(
                            imageVector = if (showHookProof) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = showHookProof) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            engineHealth = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = cardAccent.copy(alpha = 0.12f),
                                    border = BorderStroke(0.6.dp, cardAccent.copy(alpha = 0.35f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                        Text("Muat Ulang Log", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = cardAccent)
                                    }
                                }
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            com.noir.lynx.data.LynxGraphicsEngineRepository.clearUnlockerRuntimeLog()
                                            engineHealth = com.noir.lynx.data.LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = BgElevated,
                                    border = BorderStroke(0.6.dp, BorderSubtle),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                        Text("Bersihkan", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                                    }
                                }
                            }

                            if (engineHealth.recentHooks.isEmpty()) {
                                Text(
                                    text = "Belum ada injeksi tercatat. Buka game yang sudah dikonfigurasi lalu ketuk Muat Ulang Log.",
                                    fontSize = 10.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            } else {
                                engineHealth.recentHooks.take(8).forEach { ev ->
                                    val timeStr = try {
                                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ev.epochSec * 1000L))
                                    } catch (_: Exception) { "--:--:--" }
                                    val tierTag = when {
                                        (ev.flags and 4) != 0 -> "Tier 3 GPU GL"
                                        (ev.flags and 2) != 0 -> "Tier 2 Deep"
                                        else -> "Tier 1 Stealth"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderSubtle),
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
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${ev.presetId} • ${ev.model} • $tierTag" +
                                                        (if (ev.dlclosed) " • DLCLOSE" else "") +
                                                        (if (ev.gpuRenderer.isNotBlank()) " • ${ev.gpuRenderer}" else ""),
                                                    fontSize = 10.sp,
                                                    color = if (ev.dlclosed) SemanticSafe else cardAccent
                                                )
                                            }
                                            Text(
                                                text = timeStr,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = TextSecondary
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
                                    unlockGpuSpoof = false,
                                    unlockMainProcessOnly = true,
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

                                // 120Hz / Ultra Game Unlocker Badges (v3 Tier + GPU + Main Proc)
                                if (rule.fpsUnlockPreset.isNotBlank() && rule.fpsUnlockPreset != "none") {
                                    val presetLabel = if (rule.fpsUnlockPreset == "custom") {
                                        "Kustom (${rule.customModel.ifBlank { "Custom" }})"
                                    } else {
                                        com.noir.lynx.data.LynxGraphicsEngineRepository
                                            .findUnlockPreset(rule.fpsUnlockPreset)?.label ?: rule.fpsUnlockPreset
                                    }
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
                                    val (tierText, tierColor) = when {
                                        rule.unlockGpuSpoof -> "Full + GPU GL" to SemanticWarn
                                        rule.unlockDeepProps -> "Deep Native" to cardAccent
                                        else -> "Stealth • DLCLOSE" to SemanticSafe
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
                                    if (rule.unlockMainProcessOnly) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = BgElevated,
                                            border = BorderStroke(0.6.dp, BorderSubtle)
                                        ) {
                                            Text(
                                                text = "Main Proc",
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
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
        var unlockGpuSpoof by remember { mutableStateOf(currentEdit.unlockGpuSpoof) }
        var unlockGpuRendererOverride by remember { mutableStateOf(currentEdit.unlockGpuRendererOverride) }
        var unlockMainProcessOnly by remember { mutableStateOf(currentEdit.unlockMainProcessOnly) }
        var customManufacturer by remember { mutableStateOf(currentEdit.customManufacturer) }
        var customBrand by remember { mutableStateOf(currentEdit.customBrand) }
        var customModel by remember { mutableStateOf(currentEdit.customModel) }
        var customDevice by remember { mutableStateOf(currentEdit.customDevice) }
        var customSocModel by remember { mutableStateOf(currentEdit.customSocModel) }
        var customGpuRenderer by remember { mutableStateOf(currentEdit.customGpuRenderer) }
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

                    // 4. Universal Per-App 120 FPS & Ultra Graphics Deep Unlocker v3
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column {
                            Text("Universal Deep Game Unlocker v3", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            val unlockDesc = if (isZygiskActive == false) {
                                "Zygisk/ReZygisk belum aktif — aktifkan modul Zygisk lalu reboot 1× agar identitas flagship berjalan di proses game. Setelah aktif, ganti preset cukup buka ulang game (tanpa reboot HP)."
                            } else {
                                "Mendukung 3-Tier Spoofing (Stealth DLCLOSE, Deep Native C++, hingga OpenGL GL_RENDERER) khusus proses game via Zygisk. Aman untuk Play Integrity & langsung aktif tanpa reboot HP."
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
                        if (selectedUnlockPreset == "custom") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.8.dp, cardAccent.copy(alpha = 0.35f)),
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
                                        label = { Text("Model Perangkat (wajib, mis. ASUS_AI2501)", fontSize = 10.5.sp) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = customManufacturer,
                                            onValueChange = { customManufacturer = it },
                                            label = { Text("Manufacturer", fontSize = 10.5.sp) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = customBrand,
                                            onValueChange = { customBrand = it },
                                            label = { Text("Brand", fontSize = 10.5.sp) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = customDevice,
                                            onValueChange = { customDevice = it },
                                            label = { Text("Device", fontSize = 10.5.sp) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = customSocModel,
                                            onValueChange = { customSocModel = it },
                                            label = { Text("SoC (mis. SM8750)", fontSize = 10.5.sp) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = customGpuRenderer,
                                        onValueChange = { customGpuRenderer = it },
                                        label = { Text("GPU Renderer (opsional, mis. ARM::Immortalis-G925 MC12)", fontSize = 10.5.sp) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        } else if (activePresetObj != null && activePresetObj.id != "none") {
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
                                        text = "${activePresetObj.model} • ${activePresetObj.category.ifBlank { activePresetObj.socModel }}" +
                                            (if (activePresetObj.gpuRenderer.isNotBlank()) " • ${activePresetObj.gpuRenderer}" else ""),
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
                        }

                        if (selectedUnlockPreset != "none") {
                            // 3-Tier Spoofing Mode Selector
                            val selectedTier = when {
                                unlockGpuSpoof -> 3
                                unlockDeepProps -> 2
                                else -> 1
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Tingkat Injeksi Zygisk (3-Tier)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        Triple(1, "1. Stealth", "Java Build + DLCLOSE (nol jejak .so)"),
                                        Triple(2, "2. Deep Native", "+ C++ SysProp / libcutils"),
                                        Triple(3, "3. Full + GPU", "+ glGetString GL_RENDERER")
                                    ).forEach { (tier, titleLabel, descLabel) ->
                                        val isSel = selectedTier == tier
                                        val tierAccent = when (tier) {
                                            1 -> SemanticSafe
                                            2 -> cardAccent
                                            else -> SemanticWarn
                                        }
                                        Surface(
                                            onClick = {
                                                when (tier) {
                                                    1 -> {
                                                        unlockDeepProps = false
                                                        unlockGpuSpoof = false
                                                    }
                                                    2 -> {
                                                        unlockDeepProps = true
                                                        unlockGpuSpoof = false
                                                    }
                                                    3 -> {
                                                        unlockDeepProps = true
                                                        unlockGpuSpoof = true
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) tierAccent.copy(alpha = 0.16f) else BgElevated,
                                            border = BorderStroke(
                                                if (isSel) 1.dp else 0.8.dp,
                                                if (isSel) tierAccent.copy(alpha = 0.6f) else BorderSubtle
                                            )
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = titleLabel,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = if (isSel) tierAccent else TextPrimary,
                                                    textAlign = TextAlign.Center
                                                )
                                                Text(
                                                    text = descLabel,
                                                    fontSize = 9.sp,
                                                    color = TextSecondary,
                                                    textAlign = TextAlign.Center,
                                                    lineHeight = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (unlockGpuSpoof) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SemanticWarn.copy(alpha = 0.08f),
                                    border = BorderStroke(0.7.dp, SemanticWarn.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "GPU Renderer Spoof (Mali-Safe Disarankan di MediaTek)",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SemanticWarn
                                        )
                                        Text(
                                            text = "Untuk GPU ARM Mali-G57/MT6781, pilih Immortalis-G925 / G720 agar shader compiler tetap aman dari crash. Gunakan Adreno hanya jika game mewajibkan.",
                                            fontSize = 10.sp,
                                            color = TextSecondary,
                                            lineHeight = 13.sp
                                        )
                                        val gpuChoices = listOf("" to "Ikut Preset") +
                                            com.noir.lynx.data.LynxGraphicsEngineRepository.GPU_RENDERER_SAFE_PRESETS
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
                                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (isSel) cardAccent.copy(alpha = 0.16f) else BgElevated,
                                                            border = BorderStroke(
                                                                if (isSel) 1.dp else 0.7.dp,
                                                                if (isSel) cardAccent.copy(alpha = 0.55f) else BorderSubtle
                                                            )
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                                                Text(
                                                                    text = gpuLabel,
                                                                    fontSize = 10.sp,
                                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                                    color = if (isSel) cardAccent else TextSecondary,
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
                                subLabel = "Otomatis lewati sub-proses :webview, :push, :crash agar login Google/SSO stabil & hemat RAM",
                                checked = unlockMainProcessOnly,
                                onCheckedChange = { unlockMainProcessOnly = it }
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
                val isCustomInvalid = selectedUnlockPreset == "custom" && customModel.isBlank()
                Button(
                    enabled = !isCustomInvalid,
                    onClick = {
                        val newRule = currentEdit.copy(
                            driverType = selectedDriver,
                            useAngle = useAngle,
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
