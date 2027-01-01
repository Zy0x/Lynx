package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.noir.lynx.data.PopularGameQuickProfile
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

private fun cleanAppLabel(raw: String, fallback: String = ""): String =
    raw.replace('\u00A0', ' ').trim().ifBlank { fallback }

private fun isUnlockRuleActive(rule: PerAppGraphicsRule?): Boolean =
    rule != null && (
        (rule.fpsUnlockPreset.isNotBlank() && rule.fpsUnlockPreset != "none") ||
            rule.unlockOverlayFps > 0 ||
            rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")
        )

/**
 * Shared App Picker Modal used by both Game Unlocker and Pure AOSP Driver Per-App Hub.
 * Defaults to games only so system/downloader apps don't clutter the top of the list.
 */
@Composable
fun LynxPerAppPickerDialog(
    installedApps: List<AppInfo>,
    onDismiss: () -> Unit,
    onSelectApp: (AppInfo) -> Unit,
    gamesOnlyDefault: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showAllApps by remember { mutableStateOf(!gamesOnlyDefault) }

    val filteredApps = remember(searchQuery, installedApps, showAllApps) {
        val base = if (showAllApps) {
            installedApps.sortedWith(compareByDescending<AppInfo> { it.isGame }.thenBy { cleanAppLabel(it.label, it.packageName).lowercase() })
        } else {
            installedApps.filter { it.isGame }.sortedBy { cleanAppLabel(it.label, it.packageName).lowercase() }
        }
        if (searchQuery.isBlank()) base else {
            base.filter {
                cleanAppLabel(it.label).contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (showAllApps) "Pilih Aplikasi / Game" else "Pilih Game",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = if (showAllApps) "Cari nama aplikasi atau paket..." else "Cari nama game...",
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = colorScheme.primary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAllApps = !showAllApps }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tampilkan semua aplikasi (non-game)",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = showAllApps,
                        onCheckedChange = { showAllApps = it }
                    )
                }

                if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (!showAllApps) "Tidak ada game cocok. Aktifkan opsi di atas untuk lihat semua aplikasi."
                            else "Aplikasi tidak ditemukan",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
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
                            val cleanLabel = cleanAppLabel(app.label, app.packageName)
                            Surface(
                                onClick = { onSelectApp(app.copy(label = cleanLabel)) },
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AppIconImage(
                                        packageName = app.packageName,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = cleanLabel,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = if (app.isGame) "Game" else "Non-game",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (app.isGame) semantic.safe else semantic.warn
                                    )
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
 * Clean, calm, anti-AI-slop detail screen for Game Unlocker & FPS Boost.
 * Simple 2-tap setup on the front; full 16-preset, Custom Profile, 3-Tier Zygisk,
 * GPU Override, Debug Logcat & Hook Proof preserved under Mode Ahli.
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
    var showExpertPanel by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var editingContext by remember { mutableStateOf<Pair<PerAppGraphicsRule, Boolean>?>(null) } // (rule, isGame)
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
    val syncPanelRates = remember(context) {
        try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            @Suppress("DEPRECATION")
            val modes = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes.orEmpty()
            modes.map { kotlin.math.round(it.refreshRate).toInt() }.filter { it > 0 }.distinct().sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }
    val supportedRates = remember(uiState.supportedRefreshRates, uiState.displayRefreshRate, syncPanelRates) {
        uiState.supportedRefreshRates
            .ifEmpty { syncPanelRates }
            .ifEmpty { listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60) }
            .distinct()
            .sorted()
    }
    val maxPanelHz = remember(supportedRates) { supportedRates.maxOrNull() ?: 60 }

    val activeUnlockRules = remember(rules) { rules.filter(::isUnlockRuleActive) }
    val appByPkg = remember(installedApps) { installedApps.associateBy { it.packageName } }
    val quickProfileByPkg = remember {
        LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES.associateBy { it.packageName }
    }

    // Unified clean game rows: detected popular games + any other configured unlock rule.
    val gameRows = remember(installedApps, rules) {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<GameRowEntry>()
        for (qg in LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES) {
            val app = appByPkg[qg.packageName] ?: continue
            val existing = rules.firstOrNull { it.packageName == qg.packageName }
            seen += qg.packageName
            result += GameRowEntry(
                packageName = qg.packageName,
                displayName = cleanAppLabel(app.label, qg.displayName),
                isGame = true,
                quickProfile = qg,
                rule = existing
            )
        }
        for (r in rules.filter(::isUnlockRuleActive)) {
            if (seen.add(r.packageName)) {
                val app = appByPkg[r.packageName]
                result += GameRowEntry(
                    packageName = r.packageName,
                    displayName = cleanAppLabel(app?.label ?: r.appName, r.packageName),
                    isGame = app?.isGame ?: true,
                    quickProfile = quickProfileByPkg[r.packageName],
                    rule = r
                )
            }
        }
        result
    }

    val statusDotColor = when {
        engineHealth.zygiskNeedsReboot || !engineHealth.zygiskRuntimeActive || !engineHealth.moduleSoPresent -> semantic.warn
        !isUnlockerMasterEnabled -> colorScheme.onSurfaceVariant
        else -> semantic.safe
    }
    val statusTitle = when {
        engineHealth.zygiskNeedsReboot -> "Menunggu restart"
        !engineHealth.zygiskRuntimeActive -> "Menunggu Zygisk"
        !engineHealth.moduleSoPresent -> "Library modul hilang"
        !isUnlockerMasterEnabled -> "Dijeda sementara"
        else -> "Siap dipakai"
    }
    val statusSubtitle = when {
        engineHealth.zygiskNeedsReboot ->
            "${engineHealth.zygiskVariant} terpasang. Restart perangkat 1× agar pengaturan game aktif."
        !engineHealth.zygiskRuntimeActive ->
            "Aktifkan Zygisk lalu restart 1× agar profil perangkat bekerja. Aturan tetap bisa disimpan sekarang."
        !engineHealth.moduleSoPresent ->
            "File library unlocker tidak ditemukan pada modul Lynx. Pasang ulang zip modul lalu restart."
        !isUnlockerMasterEnabled ->
            "Mode aman aktif. Semua aturan game tersimpan tanpa dihapus."
        else ->
            "Hanya aktif pada game yang Anda atur. Aplikasi lain dan perbankan tidak disentuh."
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Calm Status + Master Switch
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = statusTitle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }
                    Text(
                        text = statusSubtitle,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isUnlockerMasterEnabled,
                    onCheckedChange = { next ->
                        val prev = isUnlockerMasterEnabled
                        isUnlockerMasterEnabled = next
                        scope.launch {
                            val ok = LynxGraphicsEngineRepository.setUnlockerMasterEnabled(next)
                            if (!ok) isUnlockerMasterEnabled = prev
                            engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // 2. Game Anda (Hairline list rows — simple 2-tap setup)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Game Anda",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Ketuk Atur untuk membuka kualitas & FPS tertinggi",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${activeUnlockRules.size} aktif",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (activeUnlockRules.isNotEmpty()) semantic.safe else colorScheme.onSurfaceVariant
                    )
                }

                if (gameRows.isEmpty()) {
                    Text(
                        text = "Belum ada game populer terdeteksi. Ketuk tombol di bawah untuk memilih game.",
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        gameRows.forEachIndexed { idx, row ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    thickness = 0.7.dp
                                )
                            }
                            GameQuickRow(
                                entry = row,
                                onConfigure = {
                                    val baseRule = row.rule ?: PerAppGraphicsRule(
                                        packageName = row.packageName,
                                        appName = row.displayName,
                                        driverType = "default",
                                        fpsUnlockPreset = "none",
                                        unlockDeepProps = true,
                                        unlockMainProcessOnly = true
                                    )
                                    editingContext = baseRule to row.isGame
                                },
                                onDelete = if (isUnlockRuleActive(row.rule)) {
                                    { pendingDeleteRule = row.rule }
                                } else null
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showAppPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Tambah game lain",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                }
            }
        }

        // 3. Honest Global FPS Limit (Snapshot-safe & hardware-gated)
        val forcedFpsUnlockerHz = uiState.forcedFpsUnlockerHz
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Batas FPS Global",
                            color = colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Mengikuti batas fisik layar (maks $maxPanelHz Hz)",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = if (forcedFpsUnlockerHz > 0) "$forcedFpsUnlockerHz Hz" else "Bawaan ROM",
                        color = if (forcedFpsUnlockerHz > 0) colorScheme.primary else colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val fpsChoices = listOf(0, 60, 90, 120, 144, 240)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fpsChoices.chunked(3).forEach { rowHz ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowHz.forEach { hz ->
                                val supported = hz == 0 || hz <= maxPanelHz
                                val selected = forcedFpsUnlockerHz == hz
                                Surface(
                                    onClick = { viewModel.setForcedFpsUnlocker(hz) },
                                    enabled = supported,
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (selected) 1.1.dp else 0.7.dp,
                                        if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .alpha(if (supported) 1f else 0.5f)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = if (hz == 0) "Bawaan" else "$hz Hz",
                                            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = when {
                                                hz == 0 -> "Snapshot asli"
                                                supported -> "Didukung"
                                                else -> "Tidak Support"
                                            },
                                            color = if (selected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                                            fontSize = 10.5.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Snapshot refresh rate asli disimpan otomatis dan dipulihkan saat Anda memilih Bawaan.",
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Collapsible Mode Ahli (Diagnostics, Debug Logcat, Live Hook Proof)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable {
                            val next = !showExpertPanel
                            showExpertPanel = next
                            if (next) {
                                scope.launch {
                                    engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Mode Ahli",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Diagnostik engine, log debug, dan bukti injeksi",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showExpertPanel) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                AnimatedVisibility(visible = showExpertPanel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // Engine Diagnostics Table
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgSurfaceLowest)
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            DiagnosticRow(
                                label = "Engine Zygisk",
                                value = when {
                                    engineHealth.zygiskNeedsReboot -> "${engineHealth.zygiskVariant} (Reboot)"
                                    engineHealth.zygiskRuntimeActive -> engineHealth.zygiskVariant
                                    else -> "Tidak aktif"
                                },
                                valueColor = if (engineHealth.zygiskRuntimeActive && !engineHealth.zygiskNeedsReboot) semantic.safe else semantic.warn
                            )
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                            DiagnosticRow(
                                label = "Library modul",
                                value = if (engineHealth.moduleSoPresent) "Terpasang" else "Tidak ditemukan",
                                valueColor = if (engineHealth.moduleSoPresent) semantic.safe else semantic.warn
                            )
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                            DiagnosticRow(
                                label = "Watchdog boot",
                                value = if (engineHealth.watchdogActive) "Aktif" else "Tidak terpasang (opsional)",
                                valueColor = colorScheme.onSurfaceVariant
                            )
                        }

                        LynxSwitch(
                            label = "Catat log debug (logcat)",
                            subLabel = "Mati secara bawaan agar senyap. Aktifkan hanya saat mendiagnosa game.",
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

                        // Live Hook Proof
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Bukti injeksi terakhir (${engineHealth.recentHooks.size})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Text("Muat ulang", fontSize = 11.5.sp)
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                LynxGraphicsEngineRepository.clearUnlockerRuntimeLog()
                                                engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Text("Bersihkan", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                            }

                            if (engineHealth.recentHooks.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Belum ada injeksi tercatat. Buka game yang sudah aktif lalu ketuk Muat ulang.",
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    engineHealth.recentHooks.take(8).forEach { ev ->
                                        val timeStr = runCatching {
                                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ev.epochSec * 1000L))
                                        }.getOrDefault("--:--:--")
                                        val tierTag = when {
                                            (ev.flags and 4) != 0 -> "Tier 3 GPU"
                                            (ev.flags and 2) != 0 -> "Tier 2 Deep"
                                            else -> "Tier 1 Stealth"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgSurfaceLowest,
                                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                                    Text(
                                                        text = "${ev.packageName} (PID ${ev.pid})",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${ev.presetId} · ${ev.model} · $tierTag" +
                                                            (if (ev.dlclosed) " · DLCLOSE" else "") +
                                                            (if (ev.gpuRenderer.isNotBlank()) " · ${ev.gpuRenderer}" else ""),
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
    }

    if (showAppPicker) {
        LynxPerAppPickerDialog(
            installedApps = installedApps,
            gamesOnlyDefault = true,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                showAppPicker = false
                val existing = rules.find { it.packageName == app.packageName }
                val baseRule = existing ?: PerAppGraphicsRule(
                    packageName = app.packageName,
                    appName = cleanAppLabel(app.label, app.packageName),
                    driverType = "default",
                    fpsUnlockPreset = "none",
                    unlockDeepProps = true,
                    unlockMainProcessOnly = true
                )
                editingContext = baseRule to app.isGame
            }
        )
    }

    pendingDeleteRule?.let { target ->
        LynxConfirmDialog(
            title = "Kembalikan ke Standar?",
            message = "Pengaturan spoof dan target FPS untuk ${cleanAppLabel(target.appName, target.packageName)} akan dinonaktifkan.",
            confirmLabel = "Nonaktifkan",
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

    editingContext?.let { (currentEdit, isGame) ->
        UnlockerRuleEditorDialog(
            rule = currentEdit,
            isGame = isGame,
            quickProfile = quickProfileByPkg[currentEdit.packageName],
            engineHealth = engineHealth,
            supportedRates = supportedRates,
            maxPanelHz = maxPanelHz,
            onDismiss = { editingContext = null },
            onSave = { updated ->
                if (!isUnlockRuleActive(updated) && updated.driverType == "default" && !updated.useAngle && updated.targetRefreshRate == 0) {
                    viewModel.deletePerAppGraphicsRule(updated.packageName, context)
                } else {
                    viewModel.savePerAppGraphicsRule(updated, context)
                }
                editingContext = null
            }
        )
    }
}

private data class GameRowEntry(
    val packageName: String,
    val displayName: String,
    val isGame: Boolean,
    val quickProfile: PopularGameQuickProfile?,
    val rule: PerAppGraphicsRule?
)

@Composable
private fun GameQuickRow(
    entry: GameRowEntry,
    onConfigure: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val active = isUnlockRuleActive(entry.rule)
    val subtitleText = if (active && entry.rule != null) {
        val presetName = when (entry.rule.fpsUnlockPreset) {
            "custom" -> entry.rule.customModel.ifBlank { "Kustom" }
            "none" -> "Overlay saja"
            else -> LynxGraphicsEngineRepository.findUnlockPreset(entry.rule.fpsUnlockPreset)?.label
                ?: entry.rule.fpsUnlockPreset
        }
        val extra = buildList {
            if (entry.rule.targetRefreshRate > 0) add("${entry.rule.targetRefreshRate} Hz")
            else if (entry.rule.unlockOverlayFps > 0) add("${entry.rule.unlockOverlayFps} FPS")
            if (entry.rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")) {
                add("Scale ${((entry.rule.unlockDownscaleFactor.toFloatOrNull() ?: 1f) * 100).toInt()}%")
            }
        }.joinToString(" · ")
        if (extra.isNotBlank()) "$presetName · $extra" else presetName
    } else {
        entry.quickProfile?.badge?.let { "Standar · $it" } ?: "Standar"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppIconImage(
            packageName = entry.packageName,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = entry.displayName,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!entry.isGame) {
                    Text(
                        text = "Non-game",
                        fontSize = 10.5.sp,
                        color = semantic.warn,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Text(
                text = subtitleText,
                fontSize = 11.5.sp,
                color = if (active) semantic.safe else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDelete != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = localizedUiText("Nonaktifkan"),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        OutlinedButton(
            onClick = onConfigure,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                0.8.dp,
                if (active) colorScheme.primary.copy(alpha = 0.6f) else colorScheme.outlineVariant.copy(alpha = 0.8f)
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = 44.dp)
        ) {
            Text(
                text = if (active) "Ubah" else "Atur",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) colorScheme.primary else colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun UnlockerRuleEditorDialog(
    rule: PerAppGraphicsRule,
    isGame: Boolean,
    quickProfile: PopularGameQuickProfile?,
    engineHealth: UnlockerEngineHealth,
    supportedRates: List<Int>,
    maxPanelHz: Int,
    onDismiss: () -> Unit,
    onSave: (PerAppGraphicsRule) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val bestPresetId = quickProfile?.defaultPreset ?: "rog9"
    val bestPresetObj = remember(bestPresetId) { LynxGraphicsEngineRepository.findUnlockPreset(bestPresetId) }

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
    var showExpertInEditor by remember { mutableStateOf(false) }
    var presetMenuOpen by remember { mutableStateOf(false) }

    val simpleMode = remember(selectedUnlockPreset, unlockOverlayFps, unlockDownscaleFactor, bestPresetId) {
        when {
            selectedUnlockPreset == "none" && unlockOverlayFps == 0 && unlockDownscaleFactor !in setOf("0.9", "0.85", "0.75") -> "none"
            selectedUnlockPreset == bestPresetId && !unlockGpuSpoof && unlockDeepProps && unlockMainProcessOnly -> "active"
            else -> "custom"
        }
    }

    val presets = LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS
    val activePresetObj = presets.firstOrNull { it.id == selectedUnlockPreset }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIconImage(
                    packageName = rule.packageName,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cleanAppLabel(rule.appName, rule.packageName),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = rule.packageName,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                if (!isGame) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.warn.copy(alpha = 0.1f),
                        border = BorderStroke(0.7.dp, semantic.warn.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Aplikasi ini bukan terdeteksi sebagai game. Hindari spoof pada aplikasi sistem, perbankan, atau SSO.",
                            fontSize = 11.5.sp,
                            lineHeight = 15.5.sp,
                            color = semantic.warn,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!engineHealth.zygiskActive) {
                    Text(
                        text = if (engineHealth.zygiskNeedsReboot)
                            "${engineHealth.zygiskVariant} menunggu restart 1× agar profil aktif di game."
                        else
                            "Zygisk belum aktif — konfigurasi tetap disimpan dan aktif setelah Zygisk menyala.",
                        fontSize = 11.5.sp,
                        color = semantic.warn
                    )
                }

                // Simple 2-Choice Mode + Optional Panel Hz Lock Switch
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pilih mode untuk game ini",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    SimpleModeOption(
                        title = "Standar",
                        subtitle = "Ikuti bawaan game tanpa modifikasi.",
                        selected = simpleMode == "none",
                        onClick = {
                            selectedUnlockPreset = "none"
                            unlockGpuSpoof = false
                            unlockOverlayFps = 0
                            unlockDownscaleFactor = "off"
                            selectedRefreshRate = 0
                        }
                    )
                    SimpleModeOption(
                        title = "Aktif (Preset Tertinggi)",
                        subtitle = buildString {
                            append("Pakai profil ${bestPresetObj?.label ?: "flagship terbaik"}, aman login Google.")
                            if (quickProfile?.honestNote?.isNotBlank() == true) {
                                append(" ${quickProfile.honestNote}")
                            }
                        },
                        selected = simpleMode == "active",
                        onClick = {
                            selectedUnlockPreset = bestPresetId
                            unlockDeepProps = true
                            unlockGpuSpoof = false
                            unlockMainProcessOnly = true
                            unlockOverlayFps = (quickProfile?.recommendedFps ?: maxPanelHz).coerceAtMost(maxPanelHz)
                            autoRestartOnSave = true
                        }
                    )
                    if (simpleMode == "custom") {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.primaryContainer.copy(alpha = 0.35f),
                            border = BorderStroke(0.7.dp, colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Pengaturan khusus aktif (${activePresetObj?.label ?: selectedUnlockPreset}). Buka Opsi Ahli di bawah untuk menyesuaikan.",
                                fontSize = 11.5.sp,
                                lineHeight = 15.5.sp,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (simpleMode != "none" && maxPanelHz > 60) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                                LynxSwitch(
                                    label = "Kunci layar $maxPanelHz Hz saat game",
                                    subLabel = "Cegah layar turun ke 60/90 Hz saat bermain (kembali ke bawaan setelah keluar).",
                                    checked = selectedRefreshRate == maxPanelHz,
                                    onCheckedChange = { locked ->
                                        selectedRefreshRate = if (locked) maxPanelHz else 0
                                    }
                                )
                            }
                        }
                    }
                }

                // Honest capability note for games officially capped on Android (e.g., Genshin / HSR / WuWa)
                if (quickProfile != null && quickProfile.officialAndroidCapFps in 1..60 && simpleMode != "none") {
                    Text(
                        text = "Catatan jujur: batas resmi Android di ${cleanAppLabel(rule.appName, quickProfile.displayName)} adalah ${quickProfile.officialAndroidCapFps} FPS. Spoof membuka kualitas grafis tertinggi & menjaga frame time stabil.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = semantic.warn
                    )
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Collapsible Opsi Ahli Game Ini (ALL 16 presets + Custom + 3-Tier + GPU + Downscale + Hz)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .clickable { showExpertInEditor = !showExpertInEditor },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Opsi Ahli Game Ini",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "16 preset HP, profil kustom, 3 tingkat injeksi, GPU & skala",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showExpertInEditor) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = showExpertInEditor) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Clean Dropdown for ALL 16 Presets (no giant wall of buttons!)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Profil perangkat (spoof)", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                            Box {
                                OutlinedButton(
                                    onClick = { presetMenuOpen = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = activePresetObj?.label ?: "Pilih preset...",
                                        fontSize = 12.sp,
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        textAlign = TextAlign.Start
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(
                                    expanded = presetMenuOpen,
                                    onDismissRequest = { presetMenuOpen = false },
                                    modifier = Modifier.heightIn(max = 320.dp)
                                ) {
                                    presets.forEach { preset ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(preset.label, fontSize = 12.5.sp, fontWeight = if (preset.id == selectedUnlockPreset) FontWeight.Bold else FontWeight.Normal)
                                                    if (preset.id != "none" && preset.category.isNotBlank()) {
                                                        Text(preset.category, fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            },
                                            onClick = {
                                                selectedUnlockPreset = preset.id
                                                presetMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (activePresetObj != null && activePresetObj.id != "none" && activePresetObj.id != "custom") {
                                Text(
                                    text = "${activePresetObj.model} · ${activePresetObj.category} · ${activePresetObj.gpuRenderer}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (selectedUnlockPreset == "custom") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        }

                        if (selectedUnlockPreset != "none") {
                            val selectedTier = when {
                                unlockGpuSpoof -> 3
                                unlockDeepProps -> 2
                                else -> 1
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Tingkat injeksi Zygisk", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1 to "1. Stealth", 2 to "2. Deep", 3 to "3. + GPU").forEach { (tier, lbl) ->
                                        val isSel = selectedTier == tier
                                        Surface(
                                            onClick = {
                                                when (tier) {
                                                    1 -> { unlockDeepProps = false; unlockGpuSpoof = false }
                                                    2 -> { unlockDeepProps = true; unlockGpuSpoof = false }
                                                    3 -> { unlockDeepProps = true; unlockGpuSpoof = true }
                                                }
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(if (isSel) 1.dp else 0.7.dp, if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f))
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                                Text(lbl, fontSize = 11.5.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurface)
                                            }
                                        }
                                    }
                                }
                            }

                            if (unlockGpuSpoof) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("GPU Renderer Override (pilih sesuai keluarga GPU)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = semantic.warn)
                                    val gpuChoices = listOf("" to "Ikut Preset") + LynxGraphicsEngineRepository.GPU_RENDERER_SAFE_PRESETS
                                    gpuChoices.chunked(2).forEach { rowChoices ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            rowChoices.forEach { (spec, lbl) ->
                                                val isSel = unlockGpuRendererOverride == spec
                                                Surface(
                                                    onClick = { unlockGpuRendererOverride = spec },
                                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                                    border = BorderStroke(if (isSel) 1.dp else 0.7.dp, if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f))
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                                        Text(lbl, fontSize = 10.5.sp, textAlign = TextAlign.Center, color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                            if (rowChoices.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }

                            LynxSwitch(
                                label = "Lewati proses login & notifikasi",
                                subLabel = "Abaikan :webview / :push agar login Google tetap stabil",
                                checked = unlockMainProcessOnly,
                                onCheckedChange = { unlockMainProcessOnly = it }
                            )
                        }

                        // Target FPS Overlay (clamped to physical panel max Hz — zero fake options!)
                        val overlayChoices = listOf(0) + listOf(60, 90, 120, 144).filter { it <= maxPanelHz }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Target FPS Game Mode (Android)", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                overlayChoices.forEach { fpsVal ->
                                    val isSel = unlockOverlayFps == fpsVal
                                    Surface(
                                        onClick = { unlockOverlayFps = fpsVal },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(if (isSel) 1.dp else 0.7.dp, if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(if (fpsVal == 0) "Auto" else "$fpsVal", fontSize = 11.5.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        // Render Downscale
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Skala resolusi render", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("off" to "100%", "0.9" to "90%", "0.85" to "85%", "0.75" to "75%").forEach { (v, lbl) ->
                                    val isSel = unlockDownscaleFactor == v
                                    Surface(
                                        onClick = { unlockDownscaleFactor = v },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(if (isSel) 1.dp else 0.7.dp, if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(lbl, fontSize = 11.5.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        // Panel Refresh Rate Lock
                        val refreshChoices = listOf(0 to "Bawaan") + supportedRates.map { it to "$it Hz" }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Kunci refresh rate panel saat game", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                            refreshChoices.chunked(3).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowItems.forEach { (hz, lbl) ->
                                        val isSel = selectedRefreshRate == hz
                                        Surface(
                                            onClick = { selectedRefreshRate = hz },
                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(if (isSel) 1.dp else 0.7.dp, if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f))
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(lbl, fontSize = 11.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }

                        LynxSwitch(
                            label = "Tutup paksa game saat simpan",
                            subLabel = "Agar preset baru langsung aktif pada pembukaan berikutnya",
                            checked = autoRestartOnSave,
                            onCheckedChange = { autoRestartOnSave = it }
                        )
                    }
                }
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
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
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

@Composable
private fun SimpleModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.55f) else BgSurfaceLowest,
        border = BorderStroke(
            if (selected) 1.2.dp else 0.7.dp,
            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
