package com.noir.lynx.ui

import com.noir.lynx.core.locale.localizedUiText

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.battery.*
import com.noir.lynx.feature.battery.ui.*

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import android.graphics.Canvas
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.DeepTunable
import com.noir.lynx.data.TunableType
import com.noir.lynx.data.TunableOption
import com.noir.lynx.data.AppProfileRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.noir.lynx.feature.cpu.ui.*
import com.noir.lynx.feature.gpu.ui.*
import com.noir.lynx.feature.thermal.ui.*
import com.noir.lynx.feature.telemetry.ui.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.memory.ui.*
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.noir.lynx.feature.network.ui.*
import com.noir.lynx.feature.system.ui.*
import com.noir.lynx.feature.navigation.model.TuningCategory
import com.noir.lynx.feature.navigation.model.TuningSearchEntry
import com.noir.lynx.feature.navigation.model.TuningSearchIndex
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import java.util.Locale


/**
 * TuningTabContent — Pusat Tuning hub & swipeable subsystem pagers.
 * Matches the 5-tab companion architecture (Dasbor, Tuning, Info Perangkat, Alat, Setelan).
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TuningTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    selectedCategory: String?,
    onSelectedCategoryChange: (String?) -> Unit,
    tuningHubLazyState: androidx.compose.foundation.lazy.LazyListState,
    tuningHubFling: FlingBehavior,
    subscreenFling: FlingBehavior,
    onAddAppClick: () -> Unit,
    onEditRuleClick: (AppProfileRule) -> Unit,
    onExtremeConfirmRequired: () -> Unit = {},
    onNavigateToTool: (String, String?) -> Unit = { _, _ -> },
    onOpenScriptsTab: (Int) -> Unit = {}
) {
    val state = uiState.state
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showProfilesFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    var activeAddonId by rememberSaveable { mutableStateOf<String?>(null) }
    var isHubSearchOpen by rememberSaveable { mutableStateOf(false) }
    var hubSearchQuery by rememberSaveable { mutableStateOf("") }
    var isHubRefreshing by remember { mutableStateOf(false) }
    val hubScrolled by remember(tuningHubLazyState) {
        derivedStateOf {
            tuningHubLazyState.firstVisibleItemIndex > 0 || tuningHubLazyState.firstVisibleItemScrollOffset > 8
        }
    }
    LaunchedEffect(selectedCategory) {
        if (selectedCategory != "addons" && activeAddonId != null) {
            activeAddonId = null
        }
    }
    fun matchesHub(cat: TuningCategory, extraKeywords: String): Boolean {
        val q = hubSearchQuery.trim()
        if (q.isEmpty()) return true
        return cat.title.contains(q, ignoreCase = true) ||
            cat.subtitle.contains(q, ignoreCase = true) ||
            extraKeywords.contains(q, ignoreCase = true)
    }
    val hudAddonStore = remember(context) { com.noir.lynx.feature.hud.data.HudPreferencesStore(context) }
    val hudAddonPrefs by hudAddonStore.changes.collectAsState(initial = hudAddonStore.read())
                    AnimatedContent(
                        targetState = selectedCategory,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (targetState != null) {
                                (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(animationSpec = tween(200)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { -it / 3 } + fadeOut(animationSpec = tween(150)))
                            } else {
                                (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(animationSpec = tween(200)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { it / 3 } + fadeOut(animationSpec = tween(150)))
                            }
                        },
                        label = "TuningHubTransition"
                    ) { currentCategory ->
                        if (currentCategory == null) {
                            // ── HUB VIEW (PINNED HEADER + SEARCH + PULL-TO-REFRESH) ──
                            val showProfiles = matchesHub(TuningCategory.PROFILES, "otomatis ai mode game app rules aturan profil")
                            val showHud = matchesHub(TuningCategory.HUD, "overlay fps osd bilah samping sidebar game")
                            val showAddons = matchesHub(TuningCategory.ADDONS, "ekstensi addon auto skip combo unlocker")
                            val showCpu = matchesHub(TuningCategory.CPU, "kluster core inti governor schedutil ppm cpuidle cpuset frekuensi")
                            val showGpu = matchesHub(TuningCategory.GPU, "grafis layar refresh rate hz vulkan hwui driver touch kalibrasi kcal")
                            val showThermal = matchesHub(TuningCategory.THERMAL, "suhu panas sensor joyose gos bypass trip cooling")
                            val showCharging = matchesHub(TuningCategory.CHARGING, "baterai charger arus fast charge bypass auto cut hyper")
                            val showMemory = matchesHub(TuningCategory.MEMORY, "ram zram swap swappiness lmk ksm io storage fstrim ufs emmc")
                            val showNetwork = matchesHub(TuningCategory.NETWORK, "wifi tcp bbr dns adb ping seluler jaringan")
                            val showAudio = matchesHub(TuningCategory.AUDIO, "suara mmap dac gain bluetooth haptic getar aaudio")
                            val showSystem = matchesHub(TuningCategory.SYSTEM, "kernel sysfs printk selinux skrip opsi dev gsi")
                            val showGrpAuto = showProfiles || showHud || showAddons
                            val showGrpCompute = showCpu || showGpu
                            val showGrpPower = showThermal || showCharging
                            val showGrpSys = showMemory || showNetwork || showAudio || showSystem
                            val trimmedQuery = hubSearchQuery.trim()
                            val deepSearchMatches = remember(trimmedQuery) {
                                if (trimmedQuery.isEmpty()) emptyList()
                                else TuningSearchIndex.search(trimmedQuery, limit = 20)
                            }
                            val anyHubMatch = showGrpAuto || showGrpCompute || showGrpPower || showGrpSys || deepSearchMatches.isNotEmpty()
                            val cs = MaterialTheme.colorScheme
                            val isDark = LocalLynxThemeDark.current
                            val sem = LocalLynxSemanticColors.current
                            val isTonalIcons = uiState.iconStyle == "tonal"
                            val dividerPad = if (isTonalIcons) 66.dp else 54.dp

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
                                    .statusBarsPadding()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Tuning",
                                        color = cs.onBackground,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.5).sp,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            if (isHubSearchOpen && hubSearchQuery.isNotBlank()) {
                                                hubSearchQuery = ""
                                            }
                                            isHubSearchOpen = !isHubSearchOpen
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isHubSearchOpen || hubSearchQuery.isNotBlank()) Icons.Default.Close else Icons.Default.Search,
                                            contentDescription = localizedUiText("Cari modul tuning"),
                                            tint = if (isHubSearchOpen || hubSearchQuery.isNotBlank()) cs.primary else cs.onSurfaceVariant
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = isHubSearchOpen || hubSearchQuery.isNotBlank()) {
                                    LynxCompactSearchBar(
                                        value = hubSearchQuery,
                                        onValueChange = { hubSearchQuery = it },
                                        placeholder = localizedUiText("Cari: BBR, KCAL, ZRAM, DNS, Unlocker..."),
                                        clearContentDescription = localizedUiText("Bersihkan"),
                                        containerColor = if (isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest,
                                        autoFocus = true,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                                HorizontalDivider(
                                    color = if (hubScrolled) cs.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
                                    thickness = 0.6.dp
                                )
                                LynxPullToRefreshBox(
                                    isRefreshing = isHubRefreshing,
                                    onRefresh = {
                                        if (isHubRefreshing) return@LynxPullToRefreshBox
                                        isHubRefreshing = true
                                        scope.launch {
                                            try {
                                                withTimeoutOrNull(6_000L) {
                                                    listOfNotNull(
                                                        viewModel.refreshState(),
                                                        viewModel.refreshClusters(),
                                                        viewModel.refreshCpuCores(),
                                                        viewModel.refreshGpuInfo(),
                                                        viewModel.refreshThermalZones(),
                                                        viewModel.refreshBatteryDetails(forceDeepStats = false),
                                                        viewModel.refreshWifiTelemetry()
                                                    ).joinAll()
                                                }
                                            } finally {
                                                isHubRefreshing = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                ) {
                                    LazyColumn(
                                        state = tuningHubLazyState,
                                        flingBehavior = tuningHubFling,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(0.dp)
                                    ) {
                                        if (!uiState.isModuleInstalled) {
                                            item(key = "hub_standalone_banner") {
                                                StandaloneModuleBanner(
                                                    onInstallModule = {
                                                        viewModel.installLynxModule("")
                                                    }
                                                )
                                            }
                                        }

                                        if (!anyHubMatch) {
                                            item(key = "hub_empty_search") {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 24.dp, vertical = 48.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "Tidak ada modul tuning yang cocok.",
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 13.5.sp
                                                    )
                                                }
                                            }
                                        }

                                        // ── GROUP 1: Otomasi & overlay ──
                                        if (showGrpAuto) {
                                            item(key = "hub_grp_auto") {
                                                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                                                var resumeTick by remember { mutableIntStateOf(0) }
                                                DisposableEffect(lifecycleOwner) {
                                                    val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                                                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
                                                    }
                                                    lifecycleOwner.lifecycle.addObserver(obs)
                                                    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
                                                }
                                                val hasNotifAccess = remember(context, hudAddonPrefs.glowEnabled, resumeTick) {
                                                    com.noir.lynx.feature.hud.ui.hasNotificationListenerAccess(context)
                                                }
                                                val unlockerHasRules = uiState.forcedFpsUnlockerHz > 0 ||
                                                    uiState.perAppGraphicsRules.any {
                                                        (it.fpsUnlockPreset.isNotBlank() && it.fpsUnlockPreset != "none") ||
                                                            it.unlockOverlayFps > 0
                                                    }
                                                val addonActiveCount = com.noir.lynx.feature.hud.ui.countActiveAddons(
                                                    prefs = hudAddonPrefs,
                                                    hasNotifAccess = hasNotifAccess,
                                                    unlockerActive = unlockerHasRules
                                                )
                                                val autoSkipSummary = if (hudAddonPrefs.autoSkipEnabled) {
                                                    "Auto-skip ${hudAddonPrefs.autoSkipSpeedMs} ms"
                                                } else {
                                                    "Auto-skip mati"
                                                }
                                                val profileVal = formatTuningHubTitleCase(
                                                    com.noir.lynx.core.locale.AppLocale.profileBadgeLabel(context, state.activeProfile)
                                                )
                                                val isExtremeProfile = state.activeProfile.equals("extreme", ignoreCase = true)

                                                SettingsGroupLabel("Otomasi & Overlay")
                                                SettingsGroupCard {
                                                    var needDiv = false
                                                    if (showProfiles) {
                                                        TuningHubRow(
                                                            title = TuningCategory.PROFILES.title,
                                                            subtitle = "${uiState.kernelProfileCatalog.profiles.size} profil · ${uiState.appProfileRules.size} aturan",
                                                            icon = TuningCategory.PROFILES.icon,
                                                            trailingText = profileVal,
                                                            trailingColor = if (isExtremeProfile) sem.warn else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (isExtremeProfile) TuningIconTone.WARN else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("profiles") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showHud) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.HUD.title,
                                                            subtitle = if (uiState.hudPinMiniFps) "Monitor OSD tersemat" else "Sidebar in-game",
                                                            icon = TuningCategory.HUD.icon,
                                                            trailingText = if (uiState.isGameHudActive) "Aktif" else "Nonaktif",
                                                            trailingColor = if (uiState.isGameHudActive) sem.safe else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (uiState.isGameHudActive) TuningIconTone.OK else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("hud") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showAddons) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.ADDONS.title,
                                                            subtitle = "$autoSkipSummary · ${com.noir.lynx.feature.hud.ui.addonModuleCount()} ekstensi · 1 pintasan",
                                                            icon = TuningCategory.ADDONS.icon,
                                                            trailingText = if (addonActiveCount > 0) "$addonActiveCount aktif" else "Nonaktif",
                                                            trailingColor = if (addonActiveCount > 0) sem.safe else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (addonActiveCount > 0) TuningIconTone.OK else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("addons") }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // ── GROUP 2: Komputasi & grafis ──
                                        if (showGrpCompute) {
                                            item(key = "hub_grp_compute") {
                                                val onlineCores = uiState.cpuCores.count { it.isOnline }
                                                val totalCores = uiState.cpuCores.size
                                                val gpuMhz = uiState.gpuInfo.curFreqMhz
                                                SettingsGroupLabel("Komputasi & Grafis")
                                                SettingsGroupCard {
                                                    var needDiv = false
                                                    if (showCpu) {
                                                        val govLabel = formatGovernorPresetLabel(uiState.activeGovernorPreset)
                                                        TuningHubRow(
                                                            title = TuningCategory.CPU.title,
                                                            subtitle = "${uiState.clusters.size} kluster · $govLabel",
                                                            icon = TuningCategory.CPU.icon,
                                                            trailingText = if (totalCores > 0) "$onlineCores/$totalCores inti" else "—",
                                                            trailingColor = cs.onSurfaceVariant,
                                                            trailingMono = totalCores > 0,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("cpu") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showGpu) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        val gpuSub = buildString {
                                                            append("Beban ${uiState.gpuInfo.gpuLoadPercent}%")
                                                            if (uiState.displayRefreshRate > 0) append(" · ${uiState.displayRefreshRate} Hz")
                                                        }
                                                        TuningHubRow(
                                                            title = TuningCategory.GPU.title,
                                                            subtitle = gpuSub,
                                                            icon = TuningCategory.GPU.icon,
                                                            trailingText = if (gpuMhz > 0) "$gpuMhz MHz" else "Dinamis",
                                                            trailingColor = cs.onSurfaceVariant,
                                                            trailingMono = gpuMhz > 0,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("gpu") }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // ── GROUP 3: Daya & suhu ──
                                        if (showGrpPower) {
                                            item(key = "hub_grp_power") {
                                                val validThermalZones = uiState.thermalZones.filter { it.tempC in 15f..115f }
                                                val maxT = validThermalZones.maxOfOrNull { it.tempC } ?: (uiState.telemetry?.temp?.toFloat() ?: 0f)
                                                val caps = uiState.thermalCapabilities
                                                val activeThermalMode = com.noir.lynx.data.resolveThermalEngineMode(state.thermal)
                                                val thermalVal = when (activeThermalMode) {
                                                    com.noir.lynx.data.ThermalEngineMode.HARDWARE_SAFETY_DOMINANT -> "Bypass"
                                                    com.noir.lynx.data.ThermalEngineMode.DEFAULT_OEM -> "OEM"
                                                    com.noir.lynx.data.ThermalEngineMode.PERFORMANCE -> "Performa"
                                                    com.noir.lynx.data.ThermalEngineMode.THERMAL_STABLE -> "Stabil"
                                                    com.noir.lynx.data.ThermalEngineMode.CUSTOM -> "${state.thermal.customTempLimitC}°C"
                                                }
                                                val isThermalBypass = activeThermalMode == com.noir.lynx.data.ThermalEngineMode.HARDWARE_SAFETY_DOMINANT
                                                val oemTag = when {
                                                    caps?.hasJoyose == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-Joyose"
                                                    caps?.hasGos == true && state.oemNeutralizer.gosNeutralize -> "Anti-GOS"
                                                    caps?.hasPpm == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-PPM"
                                                    (caps?.hasMsmThermal == true || caps?.hasBcl == true) && state.oemNeutralizer.joyoseNeutralize -> "Anti-Throttle"
                                                    else -> null
                                                }
                                                val thermalSub = buildString {
                                                    if (maxT > 0f) append("Maks ${String.format(Locale.US, "%.1f", maxT)}°C · ")
                                                    append("${validThermalZones.size} sensor")
                                                    if (oemTag != null) append(" · $oemTag")
                                                }

                                                val chgSummary = com.noir.lynx.feature.battery.model.resolveChargingUiSummary(
                                                    charging = state.charging,
                                                    batteryDetails = uiState.batteryDetails
                                                )
                                                val tempText = if (chgSummary.normalizedTempC > 0f) {
                                                    "${String.format(Locale.US, "%.1f", chgSummary.normalizedTempC)}°C"
                                                } else {
                                                    "Normal"
                                                }
                                                val chgVal = chgSummary.hubBadgeText
                                                    .replace("Standar OEM", "Standar")
                                                    .replace("Hyper Charge", "Hyper")
                                                    .replace("Sejuk ~1.0A", "Sejuk")
                                                val isChgSafe = chgVal.startsWith("Bypass") || chgVal.startsWith("Auto-Cut")

                                                SettingsGroupLabel("Daya & Suhu")
                                                SettingsGroupCard {
                                                    var needDiv = false
                                                    if (showThermal) {
                                                        TuningHubRow(
                                                            title = TuningCategory.THERMAL.title,
                                                            subtitle = thermalSub,
                                                            icon = TuningCategory.THERMAL.icon,
                                                            trailingText = thermalVal,
                                                            trailingColor = if (isThermalBypass) sem.warn else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (isThermalBypass) TuningIconTone.WARN else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("thermal") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showCharging) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.CHARGING.title,
                                                            subtitle = "$tempText · ${chgSummary.formattedCurrentText}",
                                                            icon = TuningCategory.CHARGING.icon,
                                                            trailingText = chgVal,
                                                            trailingColor = if (isChgSafe) sem.safe else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (isChgSafe) TuningIconTone.OK else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("charging") }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // ── GROUP 4: Memori, jaringan & sistem ──
                                        if (showGrpSys) {
                                            item(key = "hub_grp_sys") {
                                                val zramTotalMb = (uiState.telemetry?.zramTotalMb ?: state.memory.zramSizeMb).coerceAtLeast(0)
                                                val memVal = when {
                                                    !uiState.isMemoryHydrated && uiState.zramCompAlgorithm.isBlank() -> "Memindai…"
                                                    zramTotalMb <= 0 && uiState.isMemoryHydrated -> "ZRAM mati"
                                                    uiState.zramCompAlgorithm.isNotBlank() -> "ZRAM ${uiState.zramCompAlgorithm.uppercase(Locale.US)}"
                                                    else -> "ZRAM"
                                                }
                                                val liveSwap = if (uiState.isMemoryHydrated) uiState.vmAdvanced.swappiness else state.memory.swappiness
                                                val ioText = if (uiState.isStorageHydrated) "${uiState.ioDevices.size} I/O" else "Memindai I/O"

                                                val netTele = uiState.wifiTelemetry
                                                val netDetail1 = when (state.network.activePreset.lowercase(Locale.US)) {
                                                    "gaming" -> "Gaming"
                                                    "throughput" -> "Unduh cepat"
                                                    "oem" -> "Standar"
                                                    else -> if (state.network.wifiPingStabilizer) "Anti-delay" else "Kustom"
                                                }
                                                val netDetail2 = when {
                                                    !uiState.isNetworkHydrated -> "Memeriksa…"
                                                    netTele.isConnected && netTele.linkSpeedMbps > 0 -> "${netTele.linkSpeedMbps} Mbps"
                                                    netTele.isConnected -> "Wi-Fi"
                                                    netTele.cellularConnected -> netTele.cellularNetworkType.ifBlank { "Seluler" }
                                                    netTele.activeIface.isNotBlank() -> netTele.activeIface
                                                    else -> "Offline"
                                                }
                                                val rawTcp = uiState.currentTcpCongestion.ifBlank { uiState.networkEngineInfo.currentAlgo }
                                                val netVal = if (rawTcp.isBlank()) "Siaga" else formatTcpLabel(rawTcp)

                                                val audioVal = when {
                                                    !uiState.isAudioHydrated -> "Memindai…"
                                                    state.audio.lowLatencyMmap -> "MMAP"
                                                    state.audio.activePreset == "hires_dac" -> "Hi-Res"
                                                    state.audio.activePreset == "full_studio" -> "Studio"
                                                    else -> "Standar"
                                                }
                                                val audioDetail2 = when {
                                                    !uiState.isAudioHydrated -> "Memeriksa HAL"
                                                    uiState.soundControl.isSupported && uiState.hapticControl.isSupported ->
                                                        "Gain · Haptic ${uiState.hapticControl.strengthPct}%"
                                                    uiState.hapticControl.isSupported ->
                                                        "Haptic ${uiState.hapticControl.strengthPct}%"
                                                    uiState.soundControl.isSupported ->
                                                        "Sound Control"
                                                    else -> "AAudio HAL"
                                                }

                                                val systemVal = when {
                                                    !uiState.isSystemHydrated -> "Memindai…"
                                                    uiState.deepTunables.isNotEmpty() -> "${uiState.deepTunables.size} sysfs"
                                                    else -> uiState.selinuxMode.ifBlank { "Enforcing" }
                                                }
                                                val systemDetail1 = if (uiState.isPrintkSilent) "Log kernel senyap" else "Log kernel aktif"
                                                val systemDetail2 = when {
                                                    uiState.customScripts.isNotEmpty() -> "${uiState.customScripts.size} skrip"
                                                    uiState.devOptsState.baselineCaptured -> "Bawaan Pabrik"
                                                    else -> "GSI & Opsi Dev"
                                                }

                                                SettingsGroupLabel("Memori, Jaringan & Sistem")
                                                SettingsGroupCard {
                                                    var needDiv = false
                                                    if (showMemory) {
                                                        TuningHubRow(
                                                            title = TuningCategory.MEMORY.title,
                                                            subtitle = "Swap $liveSwap% · $ioText",
                                                            icon = TuningCategory.MEMORY.icon,
                                                            trailingText = memVal,
                                                            trailingColor = cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("memory") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showNetwork) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.NETWORK.title,
                                                            subtitle = "$netDetail1 · $netDetail2",
                                                            icon = TuningCategory.NETWORK.icon,
                                                            trailingText = netVal,
                                                            trailingColor = cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = {
                                                                viewModel.selectNetworkTab(0)
                                                                onSelectedCategoryChange("network")
                                                            }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showAudio) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.AUDIO.title,
                                                            subtitle = "${uiState.audioTelemetry.activeDevice} · $audioDetail2",
                                                            icon = TuningCategory.AUDIO.icon,
                                                            trailingText = audioVal,
                                                            trailingColor = if (state.audio.lowLatencyMmap && uiState.isAudioHydrated) sem.safe else cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = if (state.audio.lowLatencyMmap && uiState.isAudioHydrated) TuningIconTone.OK else TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("audio") }
                                                        )
                                                        needDiv = true
                                                    }
                                                    if (showSystem) {
                                                        if (needDiv) SettingsInsetDivider(startPadding = dividerPad)
                                                        TuningHubRow(
                                                            title = TuningCategory.SYSTEM.title,
                                                            subtitle = "$systemDetail1 · $systemDetail2",
                                                            icon = TuningCategory.SYSTEM.icon,
                                                            trailingText = systemVal,
                                                            trailingColor = cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = { onSelectedCategoryChange("system") }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (deepSearchMatches.isNotEmpty()) {
                                            item(key = "hub_grp_deep_results") {
                                                SettingsGroupLabel("Fitur & Sub-Halaman")
                                                SettingsGroupCard {
                                                    deepSearchMatches.forEachIndexed { idx, entry ->
                                                        if (idx > 0) SettingsInsetDivider(startPadding = dividerPad)
                                                        val entryIcon = TuningCategory.fromId(entry.categoryId)?.icon ?: Icons.Default.Tune
                                                        TuningHubRow(
                                                            title = entry.title,
                                                            subtitle = entry.breadcrumb,
                                                            icon = entryIcon,
                                                            trailingText = "",
                                                            trailingColor = cs.onSurfaceVariant,
                                                            isTonal = isTonalIcons,
                                                            tone = TuningIconTone.NORMAL,
                                                            onClick = {
                                                                if (entry.id == "prof_feedback") {
                                                                    onSelectedCategoryChange("profiles")
                                                                    showProfilesFeedbackSheet = true
                                                                } else {
                                                                    openTuningSearchEntry(
                                                                        entry = entry,
                                                                        viewModel = viewModel,
                                                                        onSelectAddon = { activeAddonId = it },
                                                                        onSelectedCategoryChange = onSelectedCategoryChange
                                                                    )
                                                                }
                                                                hubSearchQuery = ""
                                                                isHubSearchOpen = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        item(key = "hub_bottom_spacer") {
                                            Spacer(modifier = Modifier.height(126.dp).navigationBarsPadding())
                                        }
                                    }
                                }
                            }
                        } else {
                            // ── SUB-PAGE VIEW WITH PERMANENT STICKY PINNED HEADER ──
                            val cat = TuningCategory.fromId(currentCategory) ?: TuningCategory.CPU
                            val addonHdr = if (currentCategory == "addons") {
                                com.noir.lynx.feature.hud.ui.addonDetailHeader(
                                    activeAddonId,
                                    isEnglish = com.noir.lynx.core.locale.AppLocale.isEnglish(context)
                                )
                            } else null
                            val topBarTitle = addonHdr?.first ?: cat.title
                            val topBarSubtitle = when {
                                addonHdr != null -> addonHdr.second
                                currentCategory == "hud" -> if (uiState.isGameHudActive) {
                                    "Aktif · siaga di tepi layar"
                                } else {
                                    "Nonaktif · ketuk sakelar kanan"
                                }
                                else -> cat.subtitle
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                // Unified MD3 Subscreen TopBar (>= 48dp touch targets)
                                // HUD subscreen owns its own TopBar so its scope selector and full-height picker share state.
                                if (currentCategory != "hud") {
                                    LynxSubscreenTopBar(
                                        title = topBarTitle,
                                        subtitle = topBarSubtitle,
                                        onBack = {
                                            if (currentCategory == "addons" && activeAddonId != null) {
                                                activeAddonId = null
                                            } else {
                                                android.util.Log.i("LynxNavigation", "header-back category=$selectedCategory")
                                                onSelectedCategoryChange(null)
                                            }
                                        },
                                        backContentDescription = if (currentCategory == "addons" && activeAddonId != null) {
                                            "Kembali ke Ekstensi Game"
                                        } else {
                                            "Kembali ke Pusat Tuning"
                                        },
                                        categoryIcon = cat.icon,
                                        categoryAccent = MaterialTheme.colorScheme.primary
                                    ) {
                                        if (currentCategory == "profiles") {
                                            val feedbackMuted = com.noir.lynx.data.ModeFeedbackCatalog.normalizeStyle(uiState.modeFeedbackStyle) ==
                                                com.noir.lynx.data.ModeFeedbackCatalog.STYLE_DISABLED
                                            IconButton(
                                                onClick = { showProfilesFeedbackSheet = true },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    border = BorderStroke(0.8.dp, BorderSubtle),
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = if (feedbackMuted) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                                                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Gaya Feedback Notifikasi Lynx Engine"),
                                                            tint = if (feedbackMuted) TextSecondary else MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // 1.5. Subscreen Content: Swipeable Tab Pagers for Tabbed Subscreens, LazyColumn for Non-Tabbed
                                when (currentCategory) {
                                    "cpu" -> CpuSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        context = context,
                                        subscreenFling = subscreenFling,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "gpu" -> GpuSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        context = context,
                                        subscreenFling = subscreenFling,
                                        onOpenUnlockerAddon = {
                                            activeAddonId = "game_unlocker"
                                            onSelectedCategoryChange("addons")
                                        },
                                        onOpenMaintenance = {
                                            onNavigateToTool(com.noir.lynx.feature.navigation.model.ToolsCategory.MAINTENANCE.id, null)
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "charging" -> BatterySwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        onOpenBatteryLab = {
                                            onNavigateToTool(com.noir.lynx.feature.navigation.model.ToolsCategory.BATTERY_LAB.id, null)
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "profiles" -> ProfilesSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        context = context,
                                        subscreenFling = subscreenFling,
                                        onAddAppClick = onAddAppClick,
                                        onEditRuleClick = onEditRuleClick,
                                        onExtremeConfirmRequired = onExtremeConfirmRequired,
                                        onOpenCharging = {
                                            viewModel.setBatterySubTab(0)
                                            onSelectedCategoryChange("charging")
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "network" -> NetworkSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        onOpenNetworkTests = {
                                            onNavigateToTool(com.noir.lynx.feature.navigation.model.ToolsCategory.NETWORK_TESTS.id, null)
                                        },
                                        onOpenHostsManager = {
                                            onNavigateToTool(com.noir.lynx.feature.navigation.model.ToolsCategory.HOSTS_MANAGER.id, null)
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "thermal" -> ThermalSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "memory" -> MemoryStorageSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "audio" -> AudioSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "system" -> SystemSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        subscreenFling = subscreenFling,
                                        onNavigateToTool = onNavigateToTool,
                                        onOpenScriptsTab = onOpenScriptsTab,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "hud" -> HudSwipeableSubscreen(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        context = context,
                                        subscreenFling = subscreenFling,
                                        onBack = {
                                            android.util.Log.i("LynxNavigation", "header-back category=$selectedCategory")
                                            onSelectedCategoryChange(null)
                                        },
                                        categoryIcon = cat.icon,
                                        onOpenExtensions = { onSelectedCategoryChange("addons") },
                                        onOpenAddon = { targetAddon ->
                                            activeAddonId = targetAddon
                                            onSelectedCategoryChange("addons")
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "addons" -> com.noir.lynx.feature.hud.ui.AddonsHubSubscreen(
                                        activeAddonId = activeAddonId,
                                        onSelectAddon = { activeAddonId = it },
                                        isHudActive = uiState.isGameHudActive,
                                        onOpenEngine = { onSelectedCategoryChange("hud") },
                                        onOpenCharging = { onSelectedCategoryChange("charging") },
                                        onOpenNetwork = { onSelectedCategoryChange("network") },
                                        subscreenFling = subscreenFling,
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    else -> {
                                        val fallbackListState = rememberLazyListState()
                                        LazyColumn(
                                            state = fallbackListState,
                                            flingBehavior = subscreenFling,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            item(key = "subscreen_top_spacer") {
                                                Spacer(Modifier.height(8.dp))
                                            }
                                            item(key = "subscreen_cpu_default") { TuningCpuCategory(uiState = uiState, viewModel = viewModel) }
                                            item(key = "subscreen_bottom_spacer") {
                                                Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
                                            }
                                        }
                                    }
                                }
                        }
                    }
                }

    if (showProfilesFeedbackSheet) {
        ProfilesFeedbackBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
            context = context,
            onDismiss = { showProfilesFeedbackSheet = false }
        )
    }
}

private fun openTuningSearchEntry(
    entry: TuningSearchEntry,
    viewModel: LynxViewModel,
    onSelectAddon: (String?) -> Unit,
    onSelectedCategoryChange: (String?) -> Unit
) {
    entry.subTabIndex?.let { tab ->
        when (entry.categoryId) {
            "profiles" -> viewModel.selectProfileTab(tab)
            "cpu" -> viewModel.selectCpuTab(tab)
            "gpu" -> viewModel.selectGpuTab(tab)
            "thermal" -> viewModel.selectThermalTab(tab)
            "charging" -> viewModel.setBatterySubTab(tab)
            "memory" -> viewModel.setSelectedMemoryTab(tab)
            "network" -> viewModel.selectNetworkTab(tab)
            "audio" -> viewModel.selectAudioTab(tab)
            "system" -> viewModel.setSelectedSystemTab(tab)
        }
    }
    onSelectAddon(if (entry.categoryId == "addons") entry.addonId else null)
    onSelectedCategoryChange(entry.categoryId)
}

private enum class TuningIconTone { NORMAL, OK, WARN }

private fun formatTuningHubTitleCase(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return clean
    return clean.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
}

private fun formatTcpLabel(raw: String): String {
    val low = raw.trim().lowercase(Locale.US)
    return when (low) {
        "bbr", "bbr2", "bbr3", "htcp", "dctcp" -> low.uppercase(Locale.US)
        else -> formatTuningHubTitleCase(low)
    }
}

private fun formatGovernorPresetLabel(raw: String): String {
    return when (raw.trim().lowercase(Locale.US)) {
        "" -> "Schedutil"
        "balanced", "balance" -> "Seimbang"
        "performance", "gaming" -> "Performa"
        "powersave", "battery" -> "Hemat Daya"
        "extreme" -> "Ekstrem"
        "custom" -> "Kustom"
        else -> formatTuningHubTitleCase(raw)
    }
}

@Composable
private fun TuningHubRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    trailingText: String,
    trailingColor: Color,
    trailingMono: Boolean = false,
    isTonal: Boolean,
    tone: TuningIconTone,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current

    val fg = when (tone) {
        TuningIconTone.OK -> sem.safe
        TuningIconTone.WARN -> sem.warn
        TuningIconTone.NORMAL -> if (isTonal) cs.primary else cs.onSurfaceVariant
    }
    val boxBg = when (tone) {
        TuningIconTone.OK -> sem.safe.copy(alpha = 0.14f)
        TuningIconTone.WARN -> sem.warn.copy(alpha = 0.14f)
        TuningIconTone.NORMAL -> cs.primary.copy(alpha = 0.13f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(role = Role.Button) {
                android.util.Log.i("LynxNavigation", "TuningHubRow clicked: $title")
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isTonal) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(boxBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(19.dp))
            }
        } else {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(21.dp))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (trailingText.isNotEmpty()) {
            Text(
                text = trailingText,
                color = trailingColor,
                fontSize = 12.sp,
                fontWeight = if (trailingColor == cs.onSurfaceVariant) FontWeight.Medium else FontWeight.SemiBold,
                fontFamily = if (trailingMono) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                softWrap = false
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp)
        )
    }
}
