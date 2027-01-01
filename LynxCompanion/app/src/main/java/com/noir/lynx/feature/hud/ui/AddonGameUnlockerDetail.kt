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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
    if (!isEn) return quickProfile.honestNote
    return when (quickProfile.packageName) {
        "com.tencent.ig" -> "Verified live on 4.7.0: Smooth 120 FPS & HD 90 FPS (Tier 2). HDR still follows real GPU/CPU; moderate anti-cheat risk."
        "com.pubg.krmobile", "com.rekoo.pubgm", "com.vng.pubgmobile" -> "Uses S24 Ultra profile (Tier 2). Moderate anti-cheat risk."
        "com.mobile.legends" -> "Hook stability logged in RC579; 120/144 FPS menu not yet re-verified on the latest patch."
        "com.activision.callofduty.shooter", "com.garena.game.codm" -> "Targets Ultra 120 FPS MP/BR (subject to CODM mode rules). Moderate anti-cheat risk."
        "com.levelinfinite.sgameGlobal" -> "Targets iQOO 13 Ultra & high FPS profile (Tier 2). Watch thermals & anti-cheat risk."
        "com.miHoYo.GenshinImpact" -> "Official Android cap is 60 FPS (120 FPS is iOS-only). Strict anti-cheat; consider Tier 1 Stealth."
        "com.HoYoverse.hkrpgoversea" -> "Official Android cap is 60 FPS. Strict anti-cheat; consider Tier 1 Stealth."
        "com.kurogame.wutheringwaves.global" -> "Official Android cap is 60 FPS (120 FPS on PC/select iOS). Watch thermals on mid-range SoCs."
        "com.dts.freefiremax", "com.dts.freefireth" -> "Targets flagship Max graphics & High FPS profile."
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

    LaunchedEffect(Unit) {
        viewModel.loadPerAppGraphicsRules(context)
        if (uiState.installedAppList.isEmpty()) {
            viewModel.refreshInstalledApps()
        }
        val health = LynxGraphicsEngineRepository.readUnlockerEngineHealth()
        engineHealth = health
        isUnlockerMasterEnabled = health.masterEnabled
        healthLoaded = true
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
            }
        }

        // 3. Global Display Refresh Limit (Supported modes only — zero dead gray boxes!)
        val forcedFpsUnlockerHz = uiState.forcedFpsUnlockerHz
        val globalModeChoices = remember(supportedRates) {
            (listOf(0) + supportedRates.filter { it in setOf(60, 90, 120, 144, 165, 240) }).distinct()
        }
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
                            text = tr(isEn, "Batas Refresh Rate Global", "Global refresh rate limit"),
                            color = colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                isEn,
                                "Mengikuti batas fisik layar (maks $maxPanelHz Hz)",
                                "Follows physical panel limit (max $maxPanelHz Hz)"
                            ),
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = if (forcedFpsUnlockerHz > 0) "$forcedFpsUnlockerHz Hz" else tr(isEn, "Otomatis", "Auto"),
                        color = if (forcedFpsUnlockerHz > 0) colorScheme.primary else colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    globalModeChoices.chunked(4).forEach { rowHz ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowHz.forEach { hz ->
                                val selected = forcedFpsUnlockerHz == hz
                                Surface(
                                    onClick = { viewModel.setForcedFpsUnlocker(hz) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (selected) 1.1.dp else 0.7.dp,
                                        if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = if (hz == 0) tr(isEn, "Bawaan", "Default") else "$hz Hz",
                                            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            repeat((4 - rowHz.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                Text(
                    text = tr(
                        isEn,
                        "Mode di atas $maxPanelHz Hz tidak didukung panel ini. Snapshot asli dipulihkan saat kembali ke Bawaan; penguncian tinggi dapat menambah daya & suhu.",
                        "Modes above $maxPanelHz Hz are not supported by this panel. Original snapshot is restored on Default; locking higher Hz can raise power & heat."
                    ),
                    fontSize = 11.sp,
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
                    unlockDownscaleFactor = "off",
                    targetRefreshRate = 0
                )
                if (clearedUnlock.driverType == "default" && !clearedUnlock.useAngle) {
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
            isEn = isEn,
            physicalGpuFamily = physicalGpuFamily,
            quickProfile = quickProfileByPkg[currentEdit.packageName],
            engineHealth = engineHealth,
            supportedRates = supportedRates,
            maxPanelHz = maxPanelHz,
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
            when {
                entry.rule.targetRefreshRate > 0 -> add(tr(isEn, "Kunci ${entry.rule.targetRefreshRate} Hz", "Lock ${entry.rule.targetRefreshRate} Hz"))
                entry.rule.unlockOverlayFps > 0 -> add(tr(isEn, "Target ${entry.rule.unlockOverlayFps} FPS", "Target ${entry.rule.unlockOverlayFps} FPS"))
            }
            if (entry.rule.unlockDownscaleFactor in setOf("0.9", "0.85", "0.75")) {
                add("${tr(isEn, "Skala", "Scale")} ${((entry.rule.unlockDownscaleFactor.toFloatOrNull() ?: 1f) * 100).toInt()}%")
            }
        }
        parts.joinToString(" · ")
    } else {
        val qp = entry.quickProfile
        when {
            qp == null -> tr(isEn, "Bawaan", "Default")
            qp.officialAndroidCapFps in 1..60 -> tr(
                isEn,
                "Bawaan · batas resmi ${qp.officialAndroidCapFps} FPS",
                "Default · official ${qp.officialAndroidCapFps} FPS cap"
            )
            else -> tr(
                isEn,
                "Bawaan · potensi ${qp.recommendedFps} FPS",
                "Default · up to ${qp.recommendedFps} FPS"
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
    supportedRates: List<Int>,
    maxPanelHz: Int,
    onDismiss: () -> Unit,
    onRequestReset: (() -> Unit)?,
    onSave: (PerAppGraphicsRule) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val bestPresetId = quickProfile?.defaultPreset ?: "s24u"
    val bestPresetObj = remember(bestPresetId) { LynxGraphicsEngineRepository.findUnlockPreset(bestPresetId) }
    val defaultTierForGame = quickProfile?.defaultTier ?: 2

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
    var confirmNonGameSave by remember { mutableStateOf(false) }

    val selectedTier = when {
        unlockGpuSpoof -> 3
        unlockDeepProps -> 2
        else -> 1
    }

    val candidateRule = remember(
        rule, selectedRefreshRate, selectedUnlockPreset, unlockDeepProps, unlockGpuSpoof,
        unlockGpuRendererOverride, unlockMainProcessOnly, customManufacturer, customBrand,
        customModel, customDevice, customSocModel, customGpuRenderer, unlockOverlayFps,
        unlockDownscaleFactor, autoRestartOnSave
    ) {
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
    }

    val hasChanges = candidateRule != rule
    val isCustomInvalid = selectedUnlockPreset == "custom" && customModel.isBlank()

    val simpleMode = remember(selectedUnlockPreset, unlockOverlayFps, unlockDownscaleFactor, bestPresetId) {
        when {
            selectedUnlockPreset == "none" && unlockOverlayFps == 0 && unlockDownscaleFactor !in setOf("0.9", "0.85", "0.75") -> "none"
            selectedUnlockPreset == bestPresetId -> "active"
            else -> "custom"
        }
    }

    val presets = LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS
    val activePresetObj = presets.firstOrNull { it.id == selectedUnlockPreset }
    val resolvedGpuSpec = remember(unlockGpuRendererOverride, customGpuRenderer, activePresetObj) {
        when {
            unlockGpuRendererOverride.isNotBlank() -> unlockGpuRendererOverride
            selectedUnlockPreset == "custom" -> customGpuRenderer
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
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (!isGame) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.warn.copy(alpha = 0.1f),
                        border = BorderStroke(0.7.dp, semantic.warn.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                isEn,
                                "Aplikasi ini bukan terdeteksi sebagai game. Hindari spoof pada aplikasi sistem, perbankan, atau SSO.",
                                "This app is not detected as a game. Avoid spoofing system, banking, or SSO apps."
                            ),
                            fontSize = 11.5.sp,
                            lineHeight = 15.5.sp,
                            color = semantic.warn,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!engineHealth.zygiskActive) {
                    Text(
                        text = if (engineHealth.zygiskNeedsReboot) tr(
                            isEn,
                            "${engineHealth.zygiskVariant} menunggu restart 1× agar profil aktif.",
                            "${engineHealth.zygiskVariant} needs 1 reboot to activate profiles."
                        ) else tr(
                            isEn,
                            "Zygisk belum aktif — aturan tetap tersimpan sampai Zygisk menyala.",
                            "Zygisk is not active — rules stay saved until Zygisk is enabled."
                        ),
                        fontSize = 11.5.sp,
                        color = semantic.warn
                    )
                }

                // Simple 2-Choice Mode (max 2 short lines each — no text walls!)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(isEn, "Mode untuk game ini", "Mode for this game"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    SimpleModeOption(
                        title = tr(isEn, "Standar", "Standard"),
                        subtitle = tr(isEn, "Ikuti bawaan game tanpa modifikasi.", "Use game defaults with no modification."),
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
                        title = tr(isEn, "Aktif (Preset Tertinggi)", "Active (Highest Preset)"),
                        subtitle = tr(
                            isEn,
                            "Profil ${bestPresetObj?.label ?: "flagship terbaik"} · aman login Google",
                            "${bestPresetObj?.label ?: "Best flagship"} profile · keeps Google login safe"
                        ),
                        selected = simpleMode == "active",
                        onClick = {
                            selectedUnlockPreset = bestPresetId
                            unlockDeepProps = defaultTierForGame >= 2
                            unlockGpuSpoof = defaultTierForGame >= 3
                            unlockMainProcessOnly = true
                            unlockOverlayFps = (quickProfile?.recommendedFps ?: maxPanelHz).coerceAtMost(maxPanelHz)
                            autoRestartOnSave = true
                        }
                    )
                    if (simpleMode == "custom") {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.primaryContainer.copy(alpha = 0.3f),
                            border = BorderStroke(0.7.dp, colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tr(
                                    isEn,
                                    "Profil khusus: ${activePresetObj?.label ?: selectedUnlockPreset}",
                                    "Custom selection: ${activePresetObj?.label ?: selectedUnlockPreset}"
                                ),
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Direct User-Selectable Tier Picker + Optional Hz Lock (visible whenever spoof is active!)
                if (selectedUnlockPreset != "none") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr(isEn, "Tingkat injeksi (pilih sendiri)", "Injection tier (your choice)"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                1 to "1. Stealth",
                                2 to "2. Deep",
                                3 to "3. + GPU"
                            ).forEach { (tier, lbl) ->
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
                                    border = BorderStroke(
                                        if (isSel) 1.1.dp else 0.7.dp,
                                        if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                        Text(
                                            lbl,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = when (selectedTier) {
                                1 -> tr(
                                    isEn,
                                    "Paling minim jejak (dlclose), hanya ubah android.os.Build.",
                                    "Lowest footprint (dlclose); modifies android.os.Build only."
                                )
                                2 -> tr(
                                    isEn,
                                    "Hook SystemProperties aktif di memori; lebih ampuh, risiko anti-cheat sedang.",
                                    "Keeps SystemProperties hooks in memory; stronger, moderate anti-cheat risk."
                                )
                                else -> tr(
                                    isEn,
                                    "Risiko shader & anti-cheat tertinggi; engine UE4/Unity pasca-fork sering tetap membaca GPU asli.",
                                    "Highest shader & anti-cheat risk; UE4/Unity loaded post-fork often still reads real GPU."
                                )
                            },
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = if (selectedTier == 3) semantic.warn else colorScheme.onSurfaceVariant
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
                                label = tr(isEn, "Kunci layar $maxPanelHz Hz saat game", "Lock display to $maxPanelHz Hz in-game"),
                                subLabel = tr(
                                    isEn,
                                    "Cegah layar turun ke 60/90 Hz (kembali otomatis setelah keluar).",
                                    "Prevents drops to 60/90 Hz (restores automatically on exit)."
                                ),
                                checked = selectedRefreshRate == maxPanelHz,
                                onCheckedChange = { locked ->
                                    selectedRefreshRate = if (locked) maxPanelHz else 0
                                }
                            )
                        }
                    }
                }

                // Compact game-specific capability & risk box
                val gameNote = localizedGameNote(isEn, quickProfile)
                if (selectedUnlockPreset != "none" && gameNote.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.warn.copy(alpha = 0.08f),
                        border = BorderStroke(0.7.dp, semantic.warn.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = gameNote,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                        )
                    }
                }

                if (onRequestReset != null) {
                    TextButton(
                        onClick = onRequestReset,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text(
                            text = tr(isEn, "Kembalikan ke Standar", "Reset to Standard"),
                            fontSize = 12.sp,
                            color = SemanticDanger
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Collapsible Opsi Ahli Game Ini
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
                            text = tr(isEn, "Opsi Ahli Game Ini", "Advanced options"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                isEn,
                                "14 preset HP, profil kustom, GPU & skala",
                                "14 device presets, custom profile, GPU & scale"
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
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                tr(isEn, "Profil perangkat (spoof)", "Device profile (spoof)"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )
                            Box {
                                OutlinedButton(
                                    onClick = { presetMenuOpen = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = activePresetObj?.label ?: tr(isEn, "Pilih preset...", "Select preset..."),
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
                                        val isPubgFail = isPubgPackage(rule.packageName) && preset.id in PUBG_UNVERIFIED_PRESETS
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        preset.label,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (preset.id == selectedUnlockPreset) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                    when {
                                                        isPubgFail -> Text(
                                                            tr(isEn, "Mentok Ultra 40 FPS di PUBG 4.7.0", "Capped at Ultra 40 FPS on PUBG 4.7.0"),
                                                            fontSize = 10.5.sp,
                                                            color = semantic.warn
                                                        )
                                                        preset.id != "none" && preset.category.isNotBlank() -> Text(
                                                            preset.category,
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
                                border = BorderStroke(
                                    0.7.dp,
                                    if (isCustomInvalid) SemanticDanger.copy(alpha = 0.6f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = customModel,
                                        onValueChange = { customModel = it },
                                        label = { Text(tr(isEn, "Model Perangkat (wajib)", "Device Model (required)"), fontSize = 11.sp) },
                                        isError = customModel.isBlank(),
                                        supportingText = if (customModel.isBlank()) {
                                            { Text(tr(isEn, "Isi Model Perangkat terlebih dahulu.", "Enter a device model first."), fontSize = 10.5.sp) }
                                        } else null,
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
                                            label = { Text("SoC (SM8650)", fontSize = 11.sp) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = customGpuRenderer,
                                        onValueChange = { customGpuRenderer = it },
                                        label = { Text(tr(isEn, "GPU Renderer (opsional)", "GPU Renderer (optional)"), fontSize = 11.sp) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        if (selectedUnlockPreset != "none") {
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
                                                "Peringatan: GPU pilihan berbeda keluarga dengan GPU fisik perangkat ini ($physicalGpuFamily). Risiko glitch shader lebih tinggi.",
                                                "Warning: selected GPU differs from this device's physical GPU family ($physicalGpuFamily). Higher shader glitch risk."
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

                        val refreshChoices = listOf(0 to tr(isEn, "Bawaan", "Default")) + supportedRates.map { it to "$it Hz" }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                tr(isEn, "Kunci refresh rate panel saat game", "Panel refresh rate lock in-game"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )
                            refreshChoices.chunked(3).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowItems.forEach { (hz, lbl) ->
                                        val isSel = selectedRefreshRate == hz
                                        Surface(
                                            onClick = { selectedRefreshRate = hz },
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
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = null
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
