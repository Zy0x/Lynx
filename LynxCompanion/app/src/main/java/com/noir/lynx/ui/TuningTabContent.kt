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
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
                            val anyHubMatch = showGrpAuto || showGrpCompute || showGrpPower || showGrpSys

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            "Pusat Tuning",
                                            color = TextPrimary,
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.5).sp
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "Pilih modul subsistem untuk konfigurasi hardware & kernel",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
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
                                            tint = if (isHubSearchOpen || hubSearchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else TextSecondary
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = isHubSearchOpen || hubSearchQuery.isNotBlank()) {
                                    LynxCompactSearchBar(
                                        value = hubSearchQuery,
                                        onValueChange = { hubSearchQuery = it },
                                        placeholder = localizedUiText("Cari: CPU, ZRAM, GPU, termal, DNS..."),
                                        clearContentDescription = localizedUiText("Bersihkan"),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                                HorizontalDivider(
                                    color = if (hubScrolled) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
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
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        if (!uiState.isModuleInstalled) {
                                            item(key = "hub_standalone_banner") {
                                                Spacer(Modifier.height(6.dp))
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
                                                        color = TextSecondary,
                                                        fontSize = 13.5.sp
                                                    )
                                                }
                                            }
                                        }

                                // ── GROUP 1: OTOMASI & OVERLAY ENGINE ──
                                if (showGrpAuto) {
                                    item(key = "hub_sec_automation") {
                                        Text(
                                            text = "Otomasi & Overlay",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp)
                                        )
                                    }
                                }

                                if (showProfiles) item(key = "hub_card_profiles") {
                                    SubsystemCategoryCard(
                                        category = TuningCategory.PROFILES,
                                        badgeText = com.noir.lynx.core.locale.AppLocale.profileBadgeLabel(context, state.activeProfile),
                                        detailText1 = "${uiState.kernelProfileCatalog.profiles.size} Profil",
                                        detailText2 = "${uiState.appProfileRules.size} Aturan App",
                                        onClick = { onSelectedCategoryChange("profiles") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showHud) item(key = "hub_card_hud") {
                                    val detailSecondary = if (uiState.hudPinMiniFps) "Monitor OSD Tersemat" else "Laci Samping In-Game"
                                    SubsystemCategoryCard(
                                        category = TuningCategory.HUD,
                                        badgeText = if (uiState.isGameHudActive) "Aktif" else "Nonaktif",
                                        detailText1 = "Bilah Samping",
                                        detailText2 = detailSecondary,
                                        onClick = { onSelectedCategoryChange("hud") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showAddons) item(key = "hub_card_addons") {
                                    val hasNotifAccess = remember(context, hudAddonPrefs.glowEnabled) {
                                        com.noir.lynx.feature.hud.ui.hasNotificationListenerAccess(context)
                                    }
                                    val addonActiveCount = com.noir.lynx.feature.hud.ui.countActiveAddons(
                                        prefs = hudAddonPrefs,
                                        hasNotifAccess = hasNotifAccess
                                    )
                                    val autoSkipSummary = if (hudAddonPrefs.autoSkipEnabled) {
                                        "Auto-Skip ${hudAddonPrefs.autoSkipSpeedMs}ms"
                                    } else {
                                        "Auto-Skip Siaga"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.ADDONS,
                                        badgeText = if (addonActiveCount > 0) "$addonActiveCount Aktif" else "Siaga",
                                        detailText1 = autoSkipSummary,
                                        detailText2 = "${com.noir.lynx.feature.hud.ui.addonModuleCount()} Modul",
                                        onClick = { onSelectedCategoryChange("addons") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                // ── GROUP 2: KOMPUTASI & GRAFIS ──
                                if (showGrpCompute) {
                                    item(key = "hub_sec_compute") {
                                        Text(
                                            text = "Komputasi & Grafis",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)
                                        )
                                    }
                                }

                                if (showCpu) item(key = "hub_card_cpu") {
                                    SubsystemCategoryCard(
                                        category = TuningCategory.CPU,
                                        badgeText = "${uiState.cpuCores.count { it.isOnline }}/${uiState.cpuCores.size} Inti",
                                        detailText1 = "${uiState.clusters.size} Kluster",
                                        detailText2 = uiState.activeGovernorPreset.ifBlank { "Schedutil" },
                                        onClick = { onSelectedCategoryChange("cpu") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showGpu) item(key = "hub_card_gpu") {
                                    SubsystemCategoryCard(
                                        category = TuningCategory.GPU,
                                        badgeText = if (uiState.gpuInfo.curFreqMhz > 0) "${uiState.gpuInfo.curFreqMhz} MHz" else "Dinamis",
                                        detailText1 = "Beban ${uiState.gpuInfo.gpuLoadPercent}%",
                                        detailText2 = "${uiState.displayRefreshRate}Hz",
                                        onClick = { onSelectedCategoryChange("gpu") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                // ── GROUP 3: DAYA & TERMAL ──
                                if (showGrpPower) {
                                    item(key = "hub_sec_power") {
                                        Text(
                                            text = "Daya & Suhu",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)
                                        )
                                    }
                                }

                                if (showThermal) item(key = "hub_card_thermal") {
                                    val validThermalZones = uiState.thermalZones.filter { it.tempC in 15f..115f }
                                    val maxT = validThermalZones.maxOfOrNull { it.tempC } ?: (uiState.telemetry?.temp?.toFloat() ?: 0f)
                                    val caps = uiState.thermalCapabilities
                                    val activeThermalMode = com.noir.lynx.data.resolveThermalEngineMode(state.thermal)
                                    val thermalBadge = when (activeThermalMode) {
                                        com.noir.lynx.data.ThermalEngineMode.HARDWARE_SAFETY_DOMINANT -> "Bypass 75°C"
                                        com.noir.lynx.data.ThermalEngineMode.DEFAULT_OEM -> "OEM 45°C"
                                        com.noir.lynx.data.ThermalEngineMode.PERFORMANCE -> "Performa 58°C"
                                        com.noir.lynx.data.ThermalEngineMode.THERMAL_STABLE -> "Stabil 52°C"
                                        com.noir.lynx.data.ThermalEngineMode.CUSTOM -> "Batas ${state.thermal.customTempLimitC}°C"
                                    }
                                    val oemTag = when {
                                        caps?.hasJoyose == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-Joyose"
                                        caps?.hasGos == true && state.oemNeutralizer.gosNeutralize -> "Anti-GOS"
                                        caps?.hasPpm == true && state.oemNeutralizer.joyoseNeutralize -> "Anti-PPM"
                                        (caps?.hasMsmThermal == true || caps?.hasBcl == true) && state.oemNeutralizer.joyoseNeutralize -> "Anti-Throttle"
                                        else -> "${validThermalZones.size} Sensor"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.THERMAL,
                                        badgeText = thermalBadge,
                                        detailText1 = if (maxT > 0) "Maks ${String.format(java.util.Locale.US, "%.1f", maxT)}°C" else "Normal",
                                        detailText2 = oemTag,
                                        onClick = { onSelectedCategoryChange("thermal") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showCharging) item(key = "hub_card_charging") {
                                    val chgSummary = com.noir.lynx.feature.battery.model.resolveChargingUiSummary(
                                        charging = state.charging,
                                        batteryDetails = uiState.batteryDetails
                                    )
                                    val tempText = if (chgSummary.normalizedTempC > 0f) {
                                        "${String.format(java.util.Locale.US, "%.1f", chgSummary.normalizedTempC)}°C"
                                    } else {
                                        "Normal"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.CHARGING,
                                        badgeText = chgSummary.hubBadgeText,
                                        detailText1 = tempText,
                                        detailText2 = chgSummary.formattedCurrentText,
                                        onClick = { onSelectedCategoryChange("charging") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                // ── GROUP 4: MEMORI, JARINGAN & SISTEM ──
                                if (showGrpSys) {
                                    item(key = "hub_sec_sys") {
                                        Text(
                                            text = "Memori, Konektivitas & Sistem",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)
                                        )
                                    }
                                }

                                if (showMemory) item(key = "hub_card_memory") {
                                    val zramTotalMb = (uiState.telemetry?.zramTotalMb ?: state.memory.zramSizeMb).coerceAtLeast(0)
                                    val memBadge = when {
                                        !uiState.isMemoryHydrated && uiState.zramCompAlgorithm.isBlank() -> "ZRAM ..."
                                        zramTotalMb <= 0 && uiState.isMemoryHydrated -> "ZRAM Mati"
                                        uiState.zramCompAlgorithm.isNotBlank() -> "ZRAM ${uiState.zramCompAlgorithm.uppercase()}"
                                        else -> "ZRAM"
                                    }
                                    val liveSwap = if (uiState.isMemoryHydrated) uiState.vmAdvanced.swappiness else state.memory.swappiness
                                    val ioCountText = if (uiState.isStorageHydrated) "${uiState.ioDevices.size} Perangkat I/O" else "Memindai I/O"
                                    SubsystemCategoryCard(
                                        category = TuningCategory.MEMORY,
                                        badgeText = memBadge,
                                        detailText1 = "Swap $liveSwap%",
                                        detailText2 = ioCountText,
                                        onClick = { onSelectedCategoryChange("memory") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showNetwork) item(key = "hub_card_network") {
                                    val netTele = uiState.wifiTelemetry
                                    val netDetail1 = when (state.network.activePreset.lowercase()) {
                                        "gaming" -> "Mode Gaming"
                                        "throughput" -> "Unduh Cepat"
                                        "oem" -> "Standar"
                                        else -> if (state.network.wifiPingStabilizer) "Anti-Delay" else "Kustom"
                                    }
                                    val netDetail2 = when {
                                        !uiState.isNetworkHydrated -> "Memeriksa..."
                                        netTele.isConnected && netTele.linkSpeedMbps > 0 -> "${netTele.linkSpeedMbps} Mbps"
                                        netTele.isConnected -> "Wi-Fi"
                                        netTele.cellularConnected -> netTele.cellularNetworkType.ifBlank { "Seluler" }
                                        netTele.activeIface.isNotBlank() -> netTele.activeIface
                                        else -> "Offline"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.NETWORK,
                                        badgeText = uiState.currentTcpCongestion.ifBlank {
                                            uiState.networkEngineInfo.currentAlgo.ifBlank { "Jaringan" }
                                        }.uppercase(),
                                        detailText1 = netDetail1,
                                        detailText2 = netDetail2,
                                        onClick = {
                                            viewModel.selectNetworkTab(0)
                                            onSelectedCategoryChange("network")
                                        },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showAudio) item(key = "hub_card_audio") {
                                    val audioBadge = when {
                                        !uiState.isAudioHydrated -> "Memindai..."
                                        state.audio.lowLatencyMmap -> "MMAP Direct"
                                        state.audio.activePreset == "hires_dac" -> "Hi-Res DAC"
                                        state.audio.activePreset == "full_studio" -> "Full Studio"
                                        else -> "Mixer Standar"
                                    }
                                    val audioDetail2 = when {
                                        !uiState.isAudioHydrated -> "Memeriksa HAL"
                                        uiState.soundControl.isSupported && uiState.hapticControl.isSupported ->
                                            "Gain • Haptic ${uiState.hapticControl.strengthPct}%"
                                        uiState.hapticControl.isSupported ->
                                            "Haptic ${uiState.hapticControl.strengthPct}%"
                                        uiState.soundControl.isSupported ->
                                            "Sound Control"
                                        else -> "AAudio HAL"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.AUDIO,
                                        badgeText = audioBadge,
                                        detailText1 = uiState.audioTelemetry.activeDevice,
                                        detailText2 = audioDetail2,
                                        onClick = {
                                            onSelectedCategoryChange("audio")
                                        },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                if (showSystem) item(key = "hub_card_system") {
                                    val systemBadge = when {
                                        !uiState.isSystemHydrated -> "Memindai..."
                                        uiState.deepTunables.isNotEmpty() -> "${uiState.deepTunables.size} Sysfs"
                                        else -> uiState.selinuxMode.ifBlank { "Enforcing" }
                                    }
                                    val systemDetail1 = if (uiState.isPrintkSilent) "Log Kernel Senyap" else "Log Kernel Aktif"
                                    val systemDetail2 = when {
                                        uiState.customScripts.isNotEmpty() -> "${uiState.customScripts.size} Skrip"
                                        uiState.devOptsState.baselineCaptured -> "Baseline OEM"
                                        else -> "GSI & Opsi Dev"
                                    }
                                    SubsystemCategoryCard(
                                        category = TuningCategory.SYSTEM,
                                        badgeText = systemBadge,
                                        detailText1 = systemDetail1,
                                        detailText2 = systemDetail2,
                                        onClick = { onSelectedCategoryChange("system") },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                                    )
                                }

                                item(key = "hub_bottom_spacer") {
                                    Spacer(modifier = Modifier.height(115.dp).navigationBarsPadding())
                                }
                                    }
                                }
                            }
                        } else {
                            // ── SUB-PAGE VIEW WITH PERMANENT STICKY PINNED HEADER ──
                            val cat = TuningCategory.fromId(currentCategory) ?: TuningCategory.CPU
                            val addonHdr = if (currentCategory == "addons") com.noir.lynx.feature.hud.ui.addonDetailHeader(activeAddonId) else null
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
                                            "Kembali ke Lynx Add-ons"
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
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    "addons" -> com.noir.lynx.feature.hud.ui.AddonsHubSubscreen(
                                        activeAddonId = activeAddonId,
                                        onSelectAddon = { activeAddonId = it },
                                        isHudActive = uiState.isGameHudActive,
                                        onOpenEngine = { onSelectedCategoryChange("hud") },
                                        onOpenCharging = { onSelectedCategoryChange("charging") },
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
