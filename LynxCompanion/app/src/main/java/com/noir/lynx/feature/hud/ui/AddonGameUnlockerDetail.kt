package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.CustomUnlockPreset
import com.noir.lynx.data.LynxCustomPresetCodec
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun tr(isEn: Boolean, id: String, en: String): String = if (isEn) en else id

private fun cleanAppLabel(raw: String, fallback: String = ""): String =
    raw.replace('\u00A0', ' ').trim().ifBlank { fallback }

private fun isUnlockRuleActive(rule: PerAppGraphicsRule?): Boolean =
    rule != null && (
        (rule.fpsUnlockPreset.isNotBlank() && rule.fpsUnlockPreset != "none") ||
            rule.unlockOverlayFps > 0 ||
            rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")
        )

private fun isPubgPackage(pkg: String): Boolean =
    pkg == "com.tencent.ig" ||
        pkg == "com.pubg.krmobile" ||
        pkg == "com.rekoo.pubgm" ||
        pkg == "com.vng.pubgmobile"

private val PUBG_UNVERIFIED_PRESETS = setOf("rog8", "rog9", "xiaomi15")

private fun detectGpuFamily(platform: String, subArch: String): String {
    val combined = "$platform $subArch".lowercase()
    return when {
        combined.contains("mali") || combined.contains("immortalis") -> "mali"
        combined.contains("adreno") || combined.contains("kgsl") -> "adreno"
        else -> "unknown"
    }
}

private fun isGpuFamilyMismatch(physicalFamily: String, gpuSpec: String): Boolean {
    if (gpuSpec.isBlank() || physicalFamily == "unknown") return false
    val s = gpuSpec.lowercase()
    val targetIsAdreno = s.contains("adreno")
    val targetIsMali = s.contains("mali") || s.contains("immortalis")
    return (physicalFamily == "mali" && targetIsAdreno) || (physicalFamily == "adreno" && targetIsMali)
}

private fun localizedGameNote(isEn: Boolean, quickProfile: PopularGameQuickProfile?): String {
    if (quickProfile == null) return ""
    return when (quickProfile.packageName) {
        "com.tencent.ig" -> tr(isEn, "4.7.0: 120 FPS Smooth · 90 FPS HD.", "4.7.0: 120 FPS Smooth · 90 FPS HD.")
        "com.pubg.krmobile", "com.rekoo.pubgm", "com.vng.pubgmobile" -> tr(
            isEn,
            "Profil S24 Ultra · risiko sedang.",
            "S24 Ultra profile · moderate risk."
        )
        "com.mobile.legends" -> tr(
            isEn,
            "Hook RC579 stabil; menu FPS belum diuji ulang.",
            "RC579 hook stable; FPS menu unverified."
        )
        "com.activision.callofduty.shooter", "com.garena.game.codm" -> tr(
            isEn,
            "Target 120 FPS · risiko sedang.",
            "Targets 120 FPS · moderate risk."
        )
        "com.levelinfinite.sgameGlobal" -> tr(
            isEn,
            "Profil iQOO 13 · risiko sedang.",
            "iQOO 13 profile · moderate risk."
        )
        "com.miHoYo.GenshinImpact", "com.HoYoverse.hkrpgoversea" -> tr(
            isEn,
            "Batas resmi 60 FPS · anti-cheat ketat.",
            "Official 60 FPS cap · strict anti-cheat."
        )
        "com.kurogame.wutheringwaves.global" -> tr(
            isEn,
            "Batas resmi 60 FPS di Android.",
            "Official 60 FPS cap on Android."
        )
        "com.dts.freefiremax", "com.dts.freefireth" -> tr(
            isEn,
            "Profil grafis Max & High FPS.",
            "Max graphics & High FPS profile."
        )
        else -> quickProfile.honestNote
    }
}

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
    val context = androidx.compose.ui.platform.LocalContext.current
    val config = LocalConfiguration.current
    val isEn = remember(context, config) { AppLocale.isEnglish(context) }

    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showAllApps by remember { mutableStateOf(!gamesOnlyDefault) }

    val filteredApps = remember(searchQuery, installedApps, showAllApps) {
        val base = if (showAllApps) {
            installedApps.sortedWith(
                compareByDescending<AppInfo> { it.isGame }
                    .thenBy { cleanAppLabel(it.label, it.packageName).lowercase() }
            )
        } else {
            installedApps.filter { it.isGame }
                .sortedBy { cleanAppLabel(it.label, it.packageName).lowercase() }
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
        shape = RoundedCornerShape(18.dp),
        title = {
            Text(
                text = if (showAllApps) tr(isEn, "Pilih Aplikasi / Game", "Select App / Game")
                else tr(isEn, "Pilih Game", "Select Game"),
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
                    placeholder = if (showAllApps) tr(isEn, "Cari nama aplikasi atau paket...", "Search app name or package...")
                    else tr(isEn, "Cari nama game...", "Search game name..."),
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
                        text = tr(isEn, "Tampilkan semua aplikasi (non-game)", "Show all apps (non-games)"),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = showAllApps,
                        onCheckedChange = { showAllApps = it }
                    )
                }

                AnimatedVisibility(visible = showAllApps) {
                    Text(
                        text = tr(
                            isEn,
                            "Aplikasi bank, e-wallet & sistem inti otomatis dikecualikan.",
                            "Banking, e-wallet & core system apps are automatically excluded."
                        ),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = colorScheme.onSurfaceVariant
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
                            text = if (!showAllApps) tr(
                                isEn,
                                "Tidak ada game cocok. Aktifkan opsi di atas untuk lihat semua aplikasi.",
                                "No matching games. Toggle the option above to show all apps."
                            ) else tr(isEn, "Aplikasi tidak ditemukan.", "No matching apps found."),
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
                                        text = if (app.isGame) "Game" else tr(isEn, "Non-game", "Non-game"),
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr(isEn, "Tutup", "Close"), color = colorScheme.onSurfaceVariant)
            }
        },
        containerColor = BgModalSheet
    )
}

/**
 * Calm, anti-AI-slop detail screen for Game Unlocker & FPS Boost.
 * Fully consistent ID/EN localization, direct user-selectable Tier 1/2/3 inside the editor,
 * zero dead gray Hz boxes, and honest capability/risk notices without modal fatigue.
 */
@Composable
internal fun GameUnlockerAddonDetailContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context
) {
    val config = LocalConfiguration.current
    val isEn = remember(context, config) { AppLocale.isEnglish(context) }

    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()

    var engineHealth by remember { mutableStateOf(UnlockerEngineHealth()) }
    var healthLoaded by remember { mutableStateOf(false) }
    var isUnlockerMasterEnabled by remember { mutableStateOf(true) }
    var showExpertPanel by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var editingContext by remember { mutableStateOf<Pair<PerAppGraphicsRule, Boolean>?>(null) }
    var pendingDeleteRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }
    var showSpoofNotes by remember { mutableStateOf(false) }
    var savedCustomPresets by remember { mutableStateOf<List<CustomUnlockPreset>>(emptyList()) }

    LaunchedEffect(Unit) {
        viewModel.loadPerAppGraphicsRules(context)
        if (uiState.installedAppList.isEmpty()) {
            viewModel.refreshInstalledApps()
        }
        val health = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
        engineHealth = health
        isUnlockerMasterEnabled = health.masterEnabled
        healthLoaded = true
        savedCustomPresets = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            LynxCustomPresetCodec.loadLibrary(context)
        }
    }

    val rules = uiState.perAppGraphicsRules
    val installedApps = uiState.installedAppList
    val physicalGpuFamily = remember(uiState.gpuInfo.platform, uiState.gpuInfo.subArchitecture) {
        detectGpuFamily(uiState.gpuInfo.platform, uiState.gpuInfo.subArchitecture)
    }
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
    val maxPanelHz = remember(uiState.supportedRefreshRates, uiState.displayRefreshRate, syncPanelRates) {
        uiState.supportedRefreshRates
            .ifEmpty { syncPanelRates }
            .ifEmpty { listOf(uiState.displayRefreshRate.takeIf { it > 0 } ?: 60) }
            .maxOrNull() ?: 60
    }

    val activeUnlockRules = remember(rules) { rules.filter(::isUnlockRuleActive) }
    val appByPkg = remember(installedApps) { installedApps.associateBy { it.packageName } }
    val quickProfileByPkg = remember {
        LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES.associateBy { it.packageName }
    }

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
        !healthLoaded -> colorScheme.onSurfaceVariant
        engineHealth.zygiskNeedsReboot || !engineHealth.zygiskRuntimeActive || !engineHealth.moduleSoPresent -> semantic.warn
        !isUnlockerMasterEnabled -> colorScheme.onSurfaceVariant
        else -> semantic.safe
    }
    val statusTitle = when {
        !healthLoaded -> tr(isEn, "Memeriksa engine...", "Checking engine...")
        engineHealth.zygiskNeedsReboot -> tr(isEn, "Menunggu restart", "Reboot required")
        !engineHealth.zygiskRuntimeActive -> tr(isEn, "Menunggu Zygisk", "Waiting for Zygisk")
        !engineHealth.moduleSoPresent -> tr(isEn, "Library modul hilang", "Module library missing")
        !isUnlockerMasterEnabled -> tr(isEn, "Dijeda sementara", "Paused")
        else -> tr(isEn, "Siap dipakai", "Ready")
    }
    val statusSubtitle = when {
        !healthLoaded -> tr(
            isEn,
            "Membaca status Zygisk dan aturan tersimpan.",
            "Reading Zygisk status and saved rules."
        )
        engineHealth.zygiskNeedsReboot -> tr(
            isEn,
            "${engineHealth.zygiskVariant} terpasang. Restart 1× agar pengaturan game aktif.",
            "${engineHealth.zygiskVariant} installed. Reboot once to activate game profiles."
        )
        !engineHealth.zygiskRuntimeActive -> tr(
            isEn,
            "Aktifkan Zygisk lalu restart 1×. Aturan tetap bisa disimpan sekarang.",
            "Enable Zygisk and reboot once. Rules can still be saved now."
        )
        !engineHealth.moduleSoPresent -> tr(
            isEn,
            "File library unlocker tidak ditemukan. Pasang ulang zip modul lalu restart.",
            "Unlocker library file not found. Reinstall the module zip and reboot."
        )
        !isUnlockerMasterEnabled -> tr(
            isEn,
            "Semua aturan game tetap tersimpan tanpa dihapus.",
            "All saved game rules are preserved."
        )
        else -> tr(
            isEn,
            "Hanya aktif pada game yang Anda atur. Aplikasi bank dan sistem inti tidak disentuh.",
            "Active only on games you configure. Banking and core system apps are untouched."
        )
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

        // 2. Game Anda (Razor-sharp aligned list, no row trash icon)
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
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = tr(isEn, "Game Anda", "Your games"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                isEn,
                                "Atur profil perangkat & target FPS per game",
                                "Configure device profile & FPS target per game"
                            ),
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = tr(isEn, "${activeUnlockRules.size} aktif", "${activeUnlockRules.size} active"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (activeUnlockRules.isNotEmpty()) semantic.safe else colorScheme.onSurfaceVariant
                    )
                }

                when {
                    installedApps.isEmpty() && gameRows.isEmpty() -> {
                        Text(
                            text = tr(isEn, "Memindai game terpasang...", "Scanning installed games..."),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    gameRows.isEmpty() -> {
                        Text(
                            text = tr(
                                isEn,
                                "Belum ada game populer terdeteksi. Ketuk tombol di bawah untuk memilih game.",
                                "No popular games detected yet. Tap below to pick a game."
                            ),
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    else -> {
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
                                    isEn = isEn,
                                    onConfigure = {
                                        val baseRule = row.rule ?: PerAppGraphicsRule(
                                            packageName = row.packageName,
                                            appName = row.displayName,
                                            driverType = "default",
                                            fpsUnlockPreset = "none",
                                            unlockDeepProps = (row.quickProfile?.defaultTier ?: 2) >= 2,
                                            unlockGpuSpoof = (row.quickProfile?.defaultTier ?: 2) >= 3,
                                            unlockMainProcessOnly = true
                                        )
                                        editingContext = baseRule to row.isGame
                                    }
                                )
                            }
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
                        text = tr(isEn, "Tambah game lain", "Add another game"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                }

                TextButton(
                    onClick = { showSpoofNotes = true },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tr(isEn, "Catatan spoof & tabel grafis", "Spoof notes & unlock table"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.primary
                    )
                }
            }
        }

        // 3. Collapsible Mode Ahli (Diagnostics, Debug Logcat, Live Hook Proof)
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = tr(isEn, "Mode Ahli", "Expert mode"),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            if (engineHealth.debugLogEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = semantic.warn.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = tr(isEn, "Debug aktif", "Debug on"),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = semantic.warn,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = tr(
                                isEn,
                                "Diagnostik engine, log debug, dan bukti injeksi",
                                "Engine diagnostics, debug log, and hook proof"
                            ),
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

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgSurfaceLowest)
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            DiagnosticRow(
                                label = tr(isEn, "Engine Zygisk", "Zygisk engine"),
                                value = when {
                                    engineHealth.zygiskNeedsReboot -> "${engineHealth.zygiskVariant} (${tr(isEn, "Restart", "Reboot")})"
                                    engineHealth.zygiskRuntimeActive -> engineHealth.zygiskVariant
                                    else -> tr(isEn, "Tidak aktif", "Inactive")
                                },
                                valueColor = if (engineHealth.zygiskRuntimeActive && !engineHealth.zygiskNeedsReboot) semantic.safe else semantic.warn
                            )
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                            DiagnosticRow(
                                label = tr(isEn, "Library modul", "Module library"),
                                value = if (engineHealth.moduleSoPresent) tr(isEn, "Terpasang", "Installed")
                                else tr(isEn, "Tidak ditemukan", "Not found"),
                                valueColor = if (engineHealth.moduleSoPresent) semantic.safe else semantic.warn
                            )
                            if (engineHealth.watchdogActive) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                                DiagnosticRow(
                                    label = tr(isEn, "Watchdog boot", "Boot watchdog"),
                                    value = tr(isEn, "Aktif", "Active"),
                                    valueColor = semantic.safe
                                )
                            }
                        }

                        LynxSwitch(
                            label = tr(isEn, "Catat log debug (logcat)", "Write debug logs (logcat)"),
                            subLabel = tr(
                                isEn,
                                "Mati secara bawaan agar senyap. Aktifkan hanya saat mendiagnosa game.",
                                "Off by default for stealth. Enable only while diagnosing a game."
                            ),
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

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tr(
                                        isEn,
                                        "Bukti injeksi terakhir (${engineHealth.recentHooks.size})",
                                        "Recent hook events (${engineHealth.recentHooks.size})"
                                    ),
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
                                        Text(tr(isEn, "Muat ulang", "Refresh"), fontSize = 11.5.sp)
                                    }
                                    if (engineHealth.recentHooks.isNotEmpty()) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    LynxGraphicsEngineRepository.clearUnlockerRuntimeLog()
                                                    engineHealth = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
                                                    Toast.makeText(
                                                        context,
                                                        tr(isEn, "Riwayat log dibersihkan", "Hook log cleared"),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 44.dp)
                                        ) {
                                            Text(
                                                tr(isEn, "Bersihkan", "Clear"),
                                                fontSize = 11.5.sp,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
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
                                        text = tr(
                                            isEn,
                                            "Belum ada injeksi tercatat. Buka game yang aktif lalu ketuk Muat ulang.",
                                            "No hook events recorded yet. Open an active game then tap Refresh."
                                        ),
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

                        Text(
                            text = tr(
                                isEn,
                                "Catatan teknis: sebagian engine (UE4/Unity) memuat library GPU & membaca /proc/cpuinfo setelah proses berjalan, sehingga Tier 3 tidak selalu mengganti deteksi GPU/CPU di dalam game.",
                                "Technical note: some engines (UE4/Unity) load GPU libraries & read /proc/cpuinfo post-fork, so Tier 3 may still report the physical GPU/CPU inside the game."
                            ),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = colorScheme.onSurfaceVariant
                        )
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
                val qProfile = quickProfileByPkg[app.packageName]
                val baseRule = existing ?: PerAppGraphicsRule(
                    packageName = app.packageName,
                    appName = cleanAppLabel(app.label, app.packageName),
                    driverType = "default",
                    fpsUnlockPreset = "none",
                    unlockDeepProps = (qProfile?.defaultTier ?: 2) >= 2,
                    unlockGpuSpoof = (qProfile?.defaultTier ?: 2) >= 3,
                    unlockMainProcessOnly = true
                )
                editingContext = baseRule to app.isGame
            }
        )
    }

    pendingDeleteRule?.let { target ->
        LynxConfirmDialog(
            title = tr(isEn, "Kembalikan ke Standar?", "Reset to Standard?"),
            message = tr(
                isEn,
                "Aturan profil dan target FPS untuk ${cleanAppLabel(target.appName, target.packageName)} akan dinonaktifkan. Data & login game tidak dihapus.",
                "Profile spoof and FPS target for ${cleanAppLabel(target.appName, target.packageName)} will be disabled. Game data & login are untouched."
            ),
            confirmLabel = tr(isEn, "Nonaktifkan", "Disable"),
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                val clearedUnlock = target.copy(
                    fpsUnlockPreset = "none",
                    unlockDeepProps = true,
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

    if (showSpoofNotes) {
        SpoofNotesDialog(
            initialPackageName = null,
            isEn = isEn,
            onDismiss = { showSpoofNotes = false }
        )
    }

    editingContext?.let { (currentEdit, isGame) ->
        UnlockerRuleEditorDialog(
            rule = currentEdit,
            isGame = isGame,
            isEn = isEn,
            physicalGpuFamily = physicalGpuFamily,
            quickProfile = quickProfileByPkg[currentEdit.packageName],
            engineHealth = engineHealth,
            maxPanelHz = maxPanelHz,
            savedCustomPresets = savedCustomPresets,
            onSaveCustomPreset = { newPreset ->
                val next = listOf(newPreset) + savedCustomPresets.filterNot { it.id == newPreset.id }
                savedCustomPresets = next
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    LynxCustomPresetCodec.saveLibrary(context, next)
                }
            },
            onRenameCustomPreset = { target, newLabel ->
                val next = savedCustomPresets.map {
                    if (it.id == target.id) it.copy(label = newLabel, updatedAtMs = System.currentTimeMillis()) else it
                }
                savedCustomPresets = next
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    LynxCustomPresetCodec.saveLibrary(context, next)
                }
            },
            onDeleteCustomPreset = { target ->
                val next = savedCustomPresets.filterNot { it.id == target.id }
                savedCustomPresets = next
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    LynxCustomPresetCodec.saveLibrary(context, next)
                }
            },
            onDismiss = { editingContext = null },
            onRequestReset = if (isUnlockRuleActive(currentEdit)) {
                {
                    editingContext = null
                    pendingDeleteRule = currentEdit
                }
            } else null,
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
    isEn: Boolean,
    onConfigure: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val active = isUnlockRuleActive(entry.rule)
    val subtitleText = if (active && entry.rule != null) {
        val presetName = when (entry.rule.fpsUnlockPreset) {
            "custom" -> entry.rule.customModel.ifBlank { tr(isEn, "Kustom", "Custom") }
            "none" -> tr(isEn, "Overlay saja", "Overlay only")
            else -> LynxGraphicsEngineRepository.findUnlockPreset(entry.rule.fpsUnlockPreset)?.label
                ?: entry.rule.fpsUnlockPreset
        }
        val parts = buildList {
            add(presetName)
            if (entry.rule.fpsUnlockPreset != "none") {
                val tier = when {
                    entry.rule.unlockGpuSpoof -> 3
                    entry.rule.unlockDeepProps -> 2
                    else -> 1
                }
                add("Tier $tier")
            }
            if (entry.rule.unlockOverlayFps > 0 && entry.rule.unlockOverlayFps != entry.quickProfile?.recommendedFps) {
                add("${entry.rule.unlockOverlayFps} FPS")
            }
            if (entry.rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")) {
                add("${((entry.rule.unlockDownscaleFactor.toFloatOrNull() ?: 1f) * 100).toInt()}%")
            }
        }
        parts.joinToString(" · ")
    } else {
        val qp = entry.quickProfile
        when {
            qp == null -> tr(isEn, "Bawaan", "Default")
            qp.officialAndroidCapFps in 1..60 -> tr(
                isEn,
                "Bawaan · batas ${qp.officialAndroidCapFps} FPS",
                "Default · ${qp.officialAndroidCapFps} FPS cap"
            )
            else -> tr(
                isEn,
                "Bawaan · maks ${qp.recommendedFps} FPS",
                "Default · ${qp.recommendedFps} FPS max"
            )
        }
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
                        text = tr(isEn, "Non-game", "Non-game"),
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
        OutlinedButton(
            onClick = onConfigure,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                0.8.dp,
                if (active) colorScheme.primary.copy(alpha = 0.6f) else colorScheme.outlineVariant.copy(alpha = 0.8f)
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.widthIn(min = 76.dp).heightIn(min = 44.dp)
        ) {
            Text(
                text = if (active) tr(isEn, "Ubah", "Edit") else tr(isEn, "Atur", "Set"),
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
    isEn: Boolean,
    physicalGpuFamily: String,
    quickProfile: PopularGameQuickProfile?,
    engineHealth: UnlockerEngineHealth,
    maxPanelHz: Int,
    savedCustomPresets: List<CustomUnlockPreset>,
    onSaveCustomPreset: (CustomUnlockPreset) -> Unit,
    onRenameCustomPreset: (CustomUnlockPreset, String) -> Unit,
    onDeleteCustomPreset: (CustomUnlockPreset) -> Unit,
    onDismiss: () -> Unit,
    onRequestReset: (() -> Unit)?,
    onSave: (PerAppGraphicsRule) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val bestPresetId = quickProfile?.defaultPreset ?: "s24u"
    val defaultTierForGame = quickProfile?.defaultTier ?: 2

    var selectedUnlockPreset by remember { mutableStateOf(rule.fpsUnlockPreset.ifBlank { "none" }) }
    var unlockDeepProps by remember { mutableStateOf(rule.unlockDeepProps) }
    var unlockGpuSpoof by remember { mutableStateOf(rule.unlockGpuSpoof) }
    var unlockGpuRendererOverride by remember { mutableStateOf(rule.unlockGpuRendererOverride) }
    var unlockMainProcessOnly by remember { mutableStateOf(rule.unlockMainProcessOnly) }
    var customDraft by remember {
        val (gv, gr) = LynxCustomPresetCodec.splitGpuSpec(rule.customGpuRenderer)
        mutableStateOf(
            CustomPresetDraft(
                manufacturer = rule.customManufacturer,
                brand = rule.customBrand,
                model = rule.customModel,
                device = rule.customDevice,
                product = rule.customProduct,
                board = rule.customBoard,
                hardware = rule.customHardware,
                socManufacturer = rule.customSocManufacturer,
                socModel = rule.customSocModel,
                fingerprint = rule.customFingerprint,
                gpuVendor = gv,
                gpuRenderer = gr
            )
        )
    }
    var unlockOverlayFps by remember { mutableStateOf(rule.unlockOverlayFps) }
    var unlockDownscaleFactor by remember { mutableStateOf(rule.unlockDownscaleFactor.ifBlank { "off" }) }
    var autoRestartOnSave by remember { mutableStateOf(rule.autoRestartOnSave) }
    var showExpertInEditor by remember { mutableStateOf(false) }
    var presetMenuOpen by remember { mutableStateOf(false) }
    var confirmNonGameSave by remember { mutableStateOf(false) }
    var showNotesInEditor by remember { mutableStateOf(false) }

    val isActiveSpoof = selectedUnlockPreset != "none"
    val selectedTier = when {
        unlockGpuSpoof -> 3
        unlockDeepProps -> 2
        else -> 1
    }

    // Never overwrite rule.targetRefreshRate here: display Hz is owned by HUD / App Automation.
    val candidateRule = remember(
        rule, selectedUnlockPreset, unlockDeepProps, unlockGpuSpoof,
        unlockGpuRendererOverride, unlockMainProcessOnly, customDraft, unlockOverlayFps,
        unlockDownscaleFactor, autoRestartOnSave
    ) {
        rule.copy(
            fpsUnlockPreset = selectedUnlockPreset,
            unlockDeepProps = unlockDeepProps,
            unlockGpuSpoof = unlockGpuSpoof,
            unlockGpuRendererOverride = unlockGpuRendererOverride.trim(),
            unlockMainProcessOnly = unlockMainProcessOnly,
            customManufacturer = LynxCustomPresetCodec.sanitizeField(customDraft.manufacturer),
            customBrand = LynxCustomPresetCodec.sanitizeField(customDraft.brand),
            customModel = LynxCustomPresetCodec.sanitizeField(customDraft.model),
            customDevice = LynxCustomPresetCodec.sanitizeField(customDraft.device),
            customProduct = LynxCustomPresetCodec.sanitizeField(customDraft.product),
            customBoard = LynxCustomPresetCodec.sanitizeField(customDraft.board),
            customHardware = LynxCustomPresetCodec.sanitizeField(customDraft.hardware),
            customSocManufacturer = LynxCustomPresetCodec.sanitizeField(customDraft.socManufacturer),
            customSocModel = LynxCustomPresetCodec.sanitizeField(customDraft.socModel),
            customFingerprint = LynxCustomPresetCodec.sanitizeField(
                customDraft.fingerprint,
                LynxCustomPresetCodec.MAX_FINGERPRINT_LEN
            ),
            customGpuRenderer = customDraft.toGpuSpec(),
            unlockOverlayFps = unlockOverlayFps,
            unlockDownscaleFactor = unlockDownscaleFactor,
            autoRestartOnSave = autoRestartOnSave
        )
    }

    val hasChanges = candidateRule != rule
    val isCustomInvalid = selectedUnlockPreset == "custom" && customDraft.model.isBlank()

    val spoofPresets = remember { LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS.filter { it.id != "none" } }
    val activePresetObj = spoofPresets.firstOrNull { it.id == selectedUnlockPreset }
    val resolvedGpuSpec = remember(unlockGpuRendererOverride, customDraft, activePresetObj, selectedUnlockPreset) {
        when {
            unlockGpuRendererOverride.isNotBlank() -> unlockGpuRendererOverride
            selectedUnlockPreset == "custom" -> customDraft.toGpuSpec()
            activePresetObj != null && activePresetObj.gpuRenderer.isNotBlank() ->
                "${activePresetObj.gpuVendor}::${activePresetObj.gpuRenderer}"
            else -> ""
        }
    }
    val hasGpuMismatch = unlockGpuSpoof && isGpuFamilyMismatch(physicalGpuFamily, resolvedGpuSpec)

    val trySave = {
        if (!isGame && selectedUnlockPreset != "none" && rule.fpsUnlockPreset == "none") {
            confirmNonGameSave = true
        } else {
            onSave(candidateRule)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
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
                    Text(
                        text = tr(
                            isEn,
                            "Bukan game — hindari spoof pada aplikasi bank, SSO, atau sistem.",
                            "Not a game — avoid spoofing banking, SSO, or system apps."
                        ),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = semantic.warn
                    )
                }

                if (!engineHealth.zygiskActive) {
                    Text(
                        text = if (engineHealth.zygiskNeedsReboot) tr(
                            isEn,
                            "${engineHealth.zygiskVariant} menunggu restart 1×.",
                            "${engineHealth.zygiskVariant} needs 1 reboot."
                        ) else tr(
                            isEn,
                            "Zygisk belum aktif; aturan tetap disimpan.",
                            "Zygisk inactive; rule stays saved."
                        ),
                        fontSize = 11.5.sp,
                        color = semantic.warn
                    )
                }

                // 1. Clean 2-mode segmented bar: Standard | Active Spoof
                UnlockerSegmentedBar(
                    options = listOf(
                        false to tr(isEn, "Standar", "Standard"),
                        true to tr(isEn, "Active Spoof", "Active Spoof")
                    ),
                    selected = isActiveSpoof,
                    onSelect = { enableSpoof ->
                        if (!enableSpoof) {
                            selectedUnlockPreset = "none"
                            unlockGpuSpoof = false
                            unlockOverlayFps = 0
                            unlockDownscaleFactor = "off"
                        } else if (!isActiveSpoof) {
                            selectedUnlockPreset = bestPresetId
                            unlockDeepProps = defaultTierForGame >= 2
                            unlockGpuSpoof = defaultTierForGame >= 3
                            unlockMainProcessOnly = true
                            unlockOverlayFps = (quickProfile?.recommendedFps ?: maxPanelHz).coerceAtMost(maxPanelHz)
                            autoRestartOnSave = true
                        }
                    },
                    minHeight = 48.dp
                )

                // 2. When Active Spoof is selected, show Profile + Injection tier directly upfront
                if (isActiveSpoof) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = tr(isEn, "Profil", "Profile"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Box {
                            val profileButtonText = when {
                                activePresetObj == null -> tr(isEn, "Pilih profil...", "Select profile...")
                                activePresetObj.id == "custom" -> customDraft.model.ifBlank { tr(isEn, "Profil kustom", "Custom profile") }
                                else -> "${activePresetObj.label} · ${activePresetObj.model}"
                            }
                            OutlinedButton(
                                onClick = { presetMenuOpen = true },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.85f)),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = profileButtonText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Start
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenu(
                                expanded = presetMenuOpen,
                                onDismissRequest = { presetMenuOpen = false },
                                modifier = Modifier.heightIn(max = 320.dp)
                            ) {
                                if (savedCustomPresets.isNotEmpty()) {
                                    DropdownMenuItem(
                                        enabled = false,
                                        text = {
                                            Text(
                                                tr(isEn, "Profil tersimpan", "Saved presets"),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colorScheme.primary
                                            )
                                        },
                                        onClick = {}
                                    )
                                    savedCustomPresets.forEach { sp ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(sp.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                                    Text(
                                                        listOf(sp.model, sp.socModel).filter { it.isNotBlank() }.joinToString(" · "),
                                                        fontSize = 10.5.sp,
                                                        color = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            onClick = {
                                                selectedUnlockPreset = "custom"
                                                customDraft = CustomPresetDraft.fromPreset(sp)
                                                presetMenuOpen = false
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                }
                                spoofPresets.forEach { preset ->
                                    val isPubgFail = isPubgPackage(rule.packageName) && preset.id in PUBG_UNVERIFIED_PRESETS
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = preset.label,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (preset.id == selectedUnlockPreset) FontWeight.Bold else FontWeight.Normal
                                                )
                                                when {
                                                    isPubgFail -> Text(
                                                        text = tr(isEn, "Mentok Ultra 40 FPS di PUBG 4.7.0", "Capped at Ultra 40 FPS on PUBG 4.7.0"),
                                                        fontSize = 10.5.sp,
                                                        color = semantic.warn
                                                    )
                                                    preset.id != "custom" && preset.model.isNotBlank() -> Text(
                                                        text = "${preset.model} · ${preset.category}",
                                                        fontSize = 10.5.sp,
                                                        color = colorScheme.onSurfaceVariant
                                                    )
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

                        if (selectedUnlockPreset == "custom") {
                            CustomPresetEditorSection(
                                packageName = rule.packageName,
                                draft = customDraft,
                                savedPresets = savedCustomPresets,
                                isEn = isEn,
                                onDraftChange = { customDraft = it },
                                onSavePreset = onSaveCustomPreset,
                                onRenamePreset = onRenameCustomPreset,
                                onDeletePreset = onDeleteCustomPreset
                            )
                        }
                    }

                    // 3. Injection tier 3-segment bar + 1 short plain line
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = tr(isEn, "Injection tier", "Injection tier"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        UnlockerSegmentedBar(
                            options = listOf(
                                1 to "Stealth",
                                2 to "Deep",
                                3 to "+ GPU"
                            ),
                            selected = selectedTier,
                            onSelect = { tier ->
                                when (tier) {
                                    1 -> { unlockDeepProps = false; unlockGpuSpoof = false }
                                    2 -> { unlockDeepProps = true; unlockGpuSpoof = false }
                                    3 -> { unlockDeepProps = true; unlockGpuSpoof = true }
                                }
                            },
                            minHeight = 44.dp
                        )
                        Text(
                            text = when (selectedTier) {
                                1 -> tr(
                                    isEn,
                                    "Paling aman · hanya android.os.Build.",
                                    "Lowest risk · android.os.Build only."
                                )
                                2 -> tr(
                                    isEn,
                                    "Hook memori · risiko anti-cheat sedang.",
                                    "Memory hooks · moderate anti-cheat risk."
                                )
                                else -> tr(
                                    isEn,
                                    "Risiko tertinggi · GPU asli sering tetap terbaca.",
                                    "Highest risk · real GPU often still read."
                                )
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = if (selectedTier == 3) semantic.warn else colorScheme.onSurfaceVariant
                        )
                    }

                    // 4. Concise 1-line game note + calm on-demand Notes link (no bordered box!)
                    val gameNote = localizedGameNote(isEn, quickProfile)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = gameNote.ifBlank {
                                tr(isEn, "Belum ada catatan uji khusus.", "No game-specific test notes yet.")
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showNotesInEditor = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = tr(isEn, "Catatan", "Notes"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (onRequestReset != null) {
                    TextButton(
                        onClick = onRequestReset,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text(
                            text = tr(isEn, "Kembalikan ke Standar", "Reset to Standard"),
                            fontSize = 12.sp,
                            color = SemanticDanger
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

                // 5. Collapsible Advanced options (GPU override, login, FPS target, render scale, force-stop)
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
                            text = tr(isEn, "Opsi Lanjutan", "Advanced options"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                isEn,
                                "GPU override, login, FPS target & skala",
                                "GPU override, login, FPS target & scale"
                            ),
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
                        if (isActiveSpoof) {
                            if (unlockGpuSpoof) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        tr(isEn, "GPU Renderer Override (Tier 3)", "GPU Renderer Override (Tier 3)"),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = semantic.warn
                                    )
                                    val gpuChoices = listOf("" to tr(isEn, "Ikut Preset", "Match preset")) +
                                        LynxGraphicsEngineRepository.GPU_RENDERER_SAFE_PRESETS
                                    gpuChoices.chunked(2).forEach { rowChoices ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            rowChoices.forEach { (spec, lbl) ->
                                                val isSel = unlockGpuRendererOverride == spec
                                                Surface(
                                                    onClick = { unlockGpuRendererOverride = spec },
                                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                                    border = BorderStroke(
                                                        if (isSel) 1.dp else 0.7.dp,
                                                        if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                                    )
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                                        Text(
                                                            lbl,
                                                            fontSize = 10.5.sp,
                                                            textAlign = TextAlign.Center,
                                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowChoices.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                    if (hasGpuMismatch) {
                                        Text(
                                            text = tr(
                                                isEn,
                                                "GPU pilihan berbeda dengan GPU fisik ($physicalGpuFamily). Risiko glitch shader lebih tinggi.",
                                                "Selected GPU differs from physical GPU ($physicalGpuFamily). Higher shader glitch risk."
                                            ),
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = semantic.warn
                                        )
                                    }
                                }
                            }

                            LynxSwitch(
                                label = tr(isEn, "Lewati proses login & notifikasi", "Skip login & push subprocesses"),
                                subLabel = tr(
                                    isEn,
                                    "Abaikan :webview / :push agar login Google tetap stabil.",
                                    "Skips :webview / :push to keep Google login stable."
                                ),
                                checked = unlockMainProcessOnly,
                                onCheckedChange = { unlockMainProcessOnly = it }
                            )
                        }

                        val overlayChoices = listOf(0) + listOf(60, 90, 120, 144).filter { it <= maxPanelHz }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                tr(isEn, "Target FPS Game Mode (Android)", "Android Game Mode FPS target"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                overlayChoices.forEach { fpsVal ->
                                    val isSel = unlockOverlayFps == fpsVal
                                    Surface(
                                        onClick = { unlockOverlayFps = fpsVal },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.7.dp,
                                            if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                if (fpsVal == 0) "Auto" else "$fpsVal",
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                tr(isEn, "Skala resolusi render", "Render resolution scale"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("off" to "100%", "0.9" to "90%", "0.85" to "85%", "0.75" to "75%").forEach { (v, lbl) ->
                                    val isSel = unlockDownscaleFactor == v
                                    Surface(
                                        onClick = { unlockDownscaleFactor = v },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.7.dp,
                                            if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                lbl,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        LynxSwitch(
                            label = tr(isEn, "Tutup paksa game saat simpan", "Force-stop game on save"),
                            subLabel = tr(
                                isEn,
                                "Agar profil baru langsung aktif saat game dibuka kembali.",
                                "Applies the new profile cleanly on the next launch."
                            ),
                            checked = autoRestartOnSave,
                            onCheckedChange = { autoRestartOnSave = it }
                        )
                    }
                }

                if (hasChanges && autoRestartOnSave && !isCustomInvalid) {
                    Text(
                        text = tr(
                            isEn,
                            "Game akan ditutup paksa saat disimpan.",
                            "Game will be force-stopped when saved."
                        ),
                        fontSize = 11.sp,
                        lineHeight = 14.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = hasChanges && !isCustomInvalid,
                shape = RoundedCornerShape(12.dp),
                onClick = trySave,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr(isEn, "Simpan", "Save"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr(isEn, "Batal", "Cancel"), color = colorScheme.onSurfaceVariant)
            }
        },
        containerColor = BgModalSheet
    )

    if (showNotesInEditor) {
        SpoofNotesDialog(
            initialPackageName = rule.packageName,
            isEn = isEn,
            onDismiss = { showNotesInEditor = false }
        )
    }

    if (confirmNonGameSave) {
        LynxConfirmDialog(
            title = tr(isEn, "Aktifkan untuk aplikasi non-game?", "Enable for a non-game app?"),
            message = tr(
                isEn,
                "${cleanAppLabel(rule.appName, rule.packageName)} bukan terdeteksi sebagai game. Hindari spoof pada aplikasi login/SSO. Bank, e-wallet & sistem inti sudah diblokir otomatis.",
                "${cleanAppLabel(rule.appName, rule.packageName)} is not detected as a game. Avoid spoofing login/SSO apps. Banking, e-wallet & core system apps are already blocked automatically."
            ),
            confirmLabel = tr(isEn, "Tetap aktifkan", "Enable anyway"),
            isDestructive = false,
            accentColor = semantic.warn,
            onConfirm = {
                confirmNonGameSave = false
                onSave(candidateRule)
            },
            onDismiss = { confirmNonGameSave = false }
        )
    }
}

@Composable
internal fun <T> UnlockerSegmentedBar(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    minHeight: androidx.compose.ui.unit.Dp
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurfaceLowest)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = selected == value
            Surface(
                onClick = { onSelect(value) },
                shape = RoundedCornerShape(9.dp),
                color = if (isSelected) colorScheme.primaryContainer else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = (minHeight - 6.dp).coerceAtLeast(44.dp))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class SpoofGameNoteSummary(
    val packageName: String,
    val title: String,
    val targetId: String,
    val targetEn: String,
    val statusId: String,
    val statusEn: String,
    val isLiveTested: Boolean = false,
    val isOfficialCap: Boolean = false
)

private val SPOOF_NOTE_OVERVIEW: List<SpoofGameNoteSummary> = listOf(
    SpoofGameNoteSummary("com.tencent.ig", "PUBG Mobile Global", "120 / 90 FPS", "120 / 90 FPS", "Diuji live", "Live tested", isLiveTested = true),
    SpoofGameNoteSummary("com.pubg.krmobile", "PUBG Mobile KR", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.rekoo.pubgm", "PUBG Mobile TW", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.vng.pubgmobile", "PUBG Mobile VN", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.mobile.legends", "Mobile Legends", "120 / 144 FPS", "120 / 144 FPS", "Hook RC579", "Hook only"),
    SpoofGameNoteSummary("com.activision.callofduty.shooter", "CODM Global", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.garena.game.codm", "CODM Garena", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.levelinfinite.sgameGlobal", "Honor of Kings", "120 FPS", "120 FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.miHoYo.GenshinImpact", "Genshin Impact", "Android 60 FPS", "Android 60 FPS", "Batas 60", "60 cap", isOfficialCap = true),
    SpoofGameNoteSummary("com.HoYoverse.hkrpgoversea", "Honkai: Star Rail", "Android 60 FPS", "Android 60 FPS", "Batas 60", "60 cap", isOfficialCap = true),
    SpoofGameNoteSummary("com.kurogame.wutheringwaves.global", "Wuthering Waves", "Android 60 FPS", "Android 60 FPS", "Batas 60", "60 cap", isOfficialCap = true),
    SpoofGameNoteSummary("com.dts.freefiremax", "Free Fire MAX", "Max + High FPS", "Max + High FPS", "Belum diuji", "Untested"),
    SpoofGameNoteSummary("com.dts.freefireth", "Free Fire", "Max + High FPS", "Max + High FPS", "Belum diuji", "Untested")
)

@Composable
private fun SpoofNotesDialog(
    initialPackageName: String?,
    isEn: Boolean,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    var activeTab by remember { mutableStateOf("games") }
    var selectedPkg by remember { mutableStateOf(initialPackageName) }
    var showAllPubgPresets by remember { mutableStateOf(false) }
    val notesScrollState = rememberScrollState()

    LaunchedEffect(activeTab, selectedPkg) {
        notesScrollState.scrollTo(0)
    }

    val activePresets = remember {
        LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS.filter { it.id != "none" && it.id != "custom" }
    }
    val pubgPassedPresets = remember(activePresets) { activePresets.filter { it.id !in PUBG_UNVERIFIED_PRESETS } }
    val pubgFailedPresets = remember(activePresets) { activePresets.filter { it.id in PUBG_UNVERIFIED_PRESETS } }
    val selectedSummary = remember(selectedPkg) { SPOOF_NOTE_OVERVIEW.firstOrNull { it.packageName == selectedPkg } }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = BgModalSheet,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (activeTab == "tiers") {
                        tr(isEn, "Perbandingan Injection Tier", "Injection Tier Comparison")
                    } else {
                        selectedSummary?.title ?: tr(isEn, "Catatan Spoof & Grafis", "Spoof & Graphics Notes")
                    },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (activeTab == "tiers") {
                        tr(isEn, "Cakupan hook, jejak & risiko anti-cheat", "Hook scope, footprint & anti-cheat risk")
                    } else if (selectedSummary != null) {
                        selectedSummary.packageName
                    } else {
                        tr(isEn, "Status nyata tiap game tanpa dilebih-lebihkan", "Honest status for each game")
                    },
                    fontSize = 11.sp,
                    fontFamily = if (selectedSummary != null && activeTab == "games") FontFamily.Monospace else FontFamily.Default,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(notesScrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UnlockerSegmentedBar(
                    options = listOf(
                        "games" to if (selectedPkg != null) tr(isEn, "Game", "Game") else tr(isEn, "Daftar game", "Games"),
                        "tiers" to tr(isEn, "Tier", "Tiers")
                    ),
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    minHeight = 44.dp
                )

                if (activeTab == "tiers") {
                    NotesSectionLabel(tr(isEn, "Ringkasan 3 tingkat injeksi", "3 injection tiers"))
                    NotesSurfaceBlock {
                        NotesTierRow(
                            tier = "Stealth (1)",
                            scope = "android.os.Build + dlclose",
                            risk = tr(isEn, "Terendah", "Lowest"),
                            riskColor = semantic.safe
                        )
                        NotesDivider()
                        NotesTierRow(
                            tier = "Deep (2)",
                            scope = tr(isEn, "+ SystemProperties di memori", "+ SystemProperties hooks"),
                            risk = tr(isEn, "Sedang", "Moderate"),
                            riskColor = semantic.warn
                        )
                        NotesDivider()
                        NotesTierRow(
                            tier = "+ GPU (3)",
                            scope = tr(isEn, "+ hook EGL/GLES renderer", "+ EGL/GLES renderer hook"),
                            risk = tr(isEn, "Tertinggi", "Highest"),
                            riskColor = SemanticDanger
                        )
                    }
                    Text(
                        text = tr(
                            isEn,
                            "• Sebagian engine (UE4/Unity) memuat library GPU dan membaca /proc/cpuinfo setelah fork, sehingga GPU/CPU asli sering tetap terbaca walau Tier 3 aktif.\n• Opsi lewati :webview/:push menjaga login Google tetap stabil.\n• Aplikasi bank, e-wallet & sistem inti selalu dikecualikan otomatis.",
                            "• Some engines (UE4/Unity) load GPU libraries and read /proc/cpuinfo post-fork, so the real GPU/CPU is often still seen even on Tier 3.\n• Skipping :webview/:push keeps Google login stable.\n• Banking, e-wallet & core system apps are always excluded."
                        ),
                        fontSize = 11.5.sp,
                        lineHeight = 16.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                } else if (selectedPkg == null) {
                    NotesSectionLabel(tr(isEn, "Ketuk game untuk melihat tabel lengkap", "Tap a game for details"))
                    NotesSurfaceBlock {
                        SPOOF_NOTE_OVERVIEW.forEachIndexed { idx, row ->
                            if (idx > 0) NotesDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        selectedPkg = row.packageName
                                        showAllPubgPresets = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.title,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tr(isEn, row.targetId, row.targetEn),
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = tr(isEn, row.statusId, row.statusEn),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        row.isLiveTested -> semantic.safe
                                        row.isOfficialCap -> semantic.warn
                                        else -> colorScheme.onSurfaceVariant
                                    }
                                )
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    TextButton(
                        onClick = { selectedPkg = null },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text(
                            text = tr(isEn, "‹ Semua game", "‹ All games"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.primary
                        )
                    }

                    when (selectedPkg) {
                        "com.tencent.ig" -> {
                            NotesStatusLine(
                                dotColor = semantic.safe,
                                text = tr(
                                    isEn,
                                    "Diuji live · PUBG 4.7.0.21836 · Infinix X698",
                                    "Live tested · PUBG 4.7.0.21836 · Infinix X698"
                                )
                            )
                            NotesSectionLabel(tr(isEn, "Grafis & FPS yang terbuka", "Graphics & FPS unlocked"))
                            NotesSurfaceBlock {
                                NotesCompareRow(
                                    label = tr(isEn, "Grafis", "Quality"),
                                    stock = "Stock",
                                    spoof = "S24 Ultra",
                                    isHeader = true
                                )
                                NotesDivider()
                                NotesCompareRow("Smooth", "Ultra (40)", "Ultra Ext. (120)", highlightSpoof = true)
                                NotesDivider()
                                NotesCompareRow("Balanced", "—", "Extreme+ (90)*", highlightSpoof = true)
                                NotesDivider()
                                NotesCompareRow("HD", "High (30)", "Extreme+ (90)", highlightSpoof = true)
                                NotesDivider()
                                NotesCompareRow(
                                    label = "HDR / Ultra / Ext.",
                                    stock = tr(isEn, "Terkunci", "Locked"),
                                    spoof = tr(isEn, "Terkunci", "Locked")
                                )
                            }

                            NotesSectionLabel(
                                tr(isEn, "Hasil 14 preset (Tier 2)", "14 preset results (Tier 2)")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(
                                    label = tr(isEn, "Lolos (${pubgPassedPresets.size} model)", "Unlocked (${pubgPassedPresets.size})"),
                                    value = tr(isEn, "Smooth 120 · HD 90", "Smooth 120 · HD 90"),
                                    valueColor = semantic.safe
                                )
                                NotesDivider()
                                NotesKeyValueRow(
                                    label = tr(isEn, "Belum lolos (${pubgFailedPresets.size} model)", "Capped (${pubgFailedPresets.size})"),
                                    value = pubgFailedPresets.joinToString(", ") { it.label.replace(" Pro", "") },
                                    valueColor = semantic.warn
                                )
                            }

                            TextButton(
                                onClick = { showAllPubgPresets = !showAllPubgPresets },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text(
                                    text = if (showAllPubgPresets) {
                                        tr(isEn, "Sembunyikan tabel 14 preset", "Hide all 14 presets")
                                    } else {
                                        tr(isEn, "Tampilkan tabel 14 preset", "Show all 14 presets")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.primary
                                )
                            }

                            AnimatedVisibility(visible = showAllPubgPresets) {
                                NotesSurfaceBlock {
                                    NotesCompareRow(
                                        label = "Preset",
                                        stock = "Smooth",
                                        spoof = "HD",
                                        isHeader = true
                                    )
                                    activePresets.forEach { preset ->
                                        NotesDivider()
                                        val isFail = preset.id in PUBG_UNVERIFIED_PRESETS
                                        NotesCompareRow(
                                            label = "${preset.label}\n${preset.model}",
                                            stock = if (isFail) "Ultra 40" else "120 FPS",
                                            spoof = when {
                                                isFail -> "High 30"
                                                preset.id == "s25u" -> tr(isEn, "N/A¹", "N/A¹")
                                                else -> "90 FPS"
                                            },
                                            highlightSpoof = !isFail && preset.id != "s25u"
                                        )
                                    }
                                }
                            }

                            NotesSectionLabel(tr(isEn, "Ringkasan & risiko", "Summary & risk"))
                            NotesSurfaceBlock {
                                NotesKeyValueRow(
                                    tr(isEn, "Rekomendasi", "Recommended"),
                                    tr(isEn, "S24 Ultra · Tier 2 (X200 Pro u/ Mali)", "S24 Ultra · Tier 2 (X200 Pro for Mali)")
                                )
                                NotesDivider()
                                NotesKeyValueRow("Tier 2 vs Tier 3", tr(isEn, "Sama persis di S24 Ultra", "Identical on S24 Ultra"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Login Google", "Google login"), tr(isEn, "Aman (lewati :webview/:push)", "Safe (skip :webview/:push)"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Anti-cheat", "Anti-cheat"), tr(isEn, "Risiko sedang (Tier 2)", "Moderate risk (Tier 2)"), semantic.warn)
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Stabilitas uji", "Sweep stability"), tr(isEn, "0 crash / 0 ANR baru", "0 crashes / 0 ANRs"), semantic.safe)
                            }
                            Text(
                                text = tr(
                                    isEn,
                                    "*Balanced Extreme+ 90 FPS diverifikasi pada S24 Ultra.\n¹ S25 Ultra lolos Smooth 120 FPS; tab HD belum diklik terpisah.",
                                    "*Balanced Extreme+ 90 FPS verified on S24 Ultra.\n¹ S25 Ultra verified Smooth 120 FPS; HD tab not separately tapped."
                                ),
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }

                        "com.pubg.krmobile", "com.rekoo.pubgm", "com.vng.pubgmobile" -> {
                            NotesStatusLine(
                                dotColor = colorScheme.onSurfaceVariant,
                                text = tr(isEn, "Belum diuji live pada varian region ini", "Not live tested on this region build")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "Galaxy S24 Ultra · Tier 2")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Target", "Target"), "Smooth 120 · HD 90 FPS")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Acuan", "Reference"), tr(isEn, "Lihat PUBG Global 4.7.0", "See PUBG Global 4.7.0"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Anti-cheat", "Anti-cheat"), tr(isEn, "Risiko sedang", "Moderate risk"), semantic.warn)
                            }
                        }

                        "com.mobile.legends" -> {
                            NotesStatusLine(
                                dotColor = semantic.warn,
                                text = tr(isEn, "Hanya stabilitas hook tercatat (RC579)", "Hook stability logged only (RC579)")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(
                                    tr(isEn, "Menu FPS / grafis", "FPS / graphics menu"),
                                    tr(isEn, "Belum diverifikasi ulang", "Not yet re-verified"),
                                    semantic.warn
                                )
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Hook RC579", "RC579 hooks"), "Tier 1 dlclose, 2, 3 · 0 crash", semantic.safe)
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "iQOO 13 · Tier 2")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Target", "Target"), "Ultra 120 / 144 FPS")
                            }
                        }

                        "com.activision.callofduty.shooter", "com.garena.game.codm" -> {
                            NotesStatusLine(
                                dotColor = colorScheme.onSurfaceVariant,
                                text = tr(isEn, "Belum diuji live pada build ini", "Not live tested on this build")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "RedMagic 10 Pro · Tier 2")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Target", "Target"), "Ultra 120 FPS MP / BR")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Catatan", "Caveat"), tr(isEn, "Ikut aturan mode CODM; risiko sedang", "Follows CODM mode rules; moderate risk"), semantic.warn)
                            }
                        }

                        "com.levelinfinite.sgameGlobal" -> {
                            NotesStatusLine(
                                dotColor = colorScheme.onSurfaceVariant,
                                text = tr(isEn, "Belum diuji live pada build ini", "Not live tested on this build")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "iQOO 13 · Tier 2")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Target", "Target"), "Ultra 120 FPS")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Catatan", "Caveat"), tr(isEn, "Pantau suhu & risiko anti-cheat", "Watch thermals & anti-cheat risk"), semantic.warn)
                            }
                        }

                        "com.miHoYo.GenshinImpact", "com.HoYoverse.hkrpgoversea" -> {
                            NotesStatusLine(
                                dotColor = semantic.warn,
                                text = tr(isEn, "Batas resmi Android 60 FPS", "Official Android cap is 60 FPS")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "FPS maks Android", "Android FPS cap"), "60 FPS", semantic.warn)
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "120 FPS resmi", "Official 120 FPS"), tr(isEn, "Khusus iOS / PC", "iOS / PC only"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "Galaxy S25 Ultra")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Dampak spoof", "Spoof impact"), tr(isEn, "Suhu & VRAM lebih tinggi di SoC menengah", "Higher heat & VRAM on mid-range SoCs"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Anti-cheat", "Anti-cheat"), tr(isEn, "Ketat — pertimbangkan Tier 1 Stealth", "Strict — consider Tier 1 Stealth"), SemanticDanger)
                            }
                        }

                        "com.kurogame.wutheringwaves.global" -> {
                            NotesStatusLine(
                                dotColor = semantic.warn,
                                text = tr(isEn, "Batas resmi Android 60 FPS", "Official Android cap is 60 FPS")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "FPS maks Android", "Android FPS cap"), "60 FPS", semantic.warn)
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "120 FPS resmi", "Official 120 FPS"), tr(isEn, "PC / sebagian iOS", "PC / select iOS"))
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "ROG Phone 9 Pro")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Dampak", "Impact"), tr(isEn, "Pantau suhu pada SoC menengah", "Watch thermals on mid-range SoCs"))
                            }
                        }

                        "com.dts.freefiremax", "com.dts.freefireth" -> {
                            NotesStatusLine(
                                dotColor = colorScheme.onSurfaceVariant,
                                text = tr(isEn, "Belum diuji live pada build ini", "Not live tested on this build")
                            )
                            NotesSurfaceBlock {
                                NotesKeyValueRow(tr(isEn, "Profil bawaan", "Default profile"), "ROG Phone 9 Pro · Tier 2")
                                NotesDivider()
                                NotesKeyValueRow(tr(isEn, "Target", "Target"), "Max + High FPS")
                            }
                        }

                        else -> {
                            NotesStatusLine(
                                dotColor = colorScheme.onSurfaceVariant,
                                text = tr(isEn, "Belum ada catatan uji khusus untuk paket ini.", "No game-specific test notes for this package yet.")
                            )
                            Text(
                                text = tr(
                                    isEn,
                                    "Gunakan Tier 1 Stealth jika aplikasi sensitif terhadap anti-cheat. Buka tab Tier untuk melihat perbedaan tiap tingkat.",
                                    "Use Tier 1 Stealth if the game has strict anti-cheat. Open the Tiers tab to compare levels."
                                ),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr(isEn, "Tutup", "Close"), fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun NotesSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun NotesSurfaceBlock(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurfaceLowest),
        content = content
    )
}

@Composable
private fun NotesDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        thickness = 0.7.dp
    )
}

@Composable
private fun NotesStatusLine(dotColor: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NotesCompareRow(
    label: String,
    stock: String,
    spoof: String,
    isHeader: Boolean = false,
    highlightSpoof: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = if (isHeader) 8.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            fontSize = if (isHeader) 10.5.sp else 11.sp,
            lineHeight = 14.sp,
            fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isHeader) colorScheme.onSurfaceVariant else colorScheme.onSurface,
            modifier = Modifier.weight(1.35f)
        )
        Text(
            text = stock,
            fontSize = if (isHeader) 10.5.sp else 11.sp,
            fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.8f)
        )
        Text(
            text = spoof,
            fontSize = if (isHeader) 10.5.sp else 11.sp,
            fontWeight = if (isHeader || highlightSpoof) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                isHeader -> colorScheme.onSurfaceVariant
                highlightSpoof -> semantic.safe
                else -> colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun NotesKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.95f)
        )
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.15f)
        )
    }
}

@Composable
private fun NotesTierRow(
    tier: String,
    scope: String,
    risk: String,
    riskColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tier,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = scope,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = risk,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = riskColor,
            textAlign = TextAlign.End
        )
    }
}
