package com.noir.lynx.feature.deviceinfo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.designsystem.theme.rememberFluidFlingBehavior
import com.noir.lynx.feature.deviceinfo.data.DeviceExportOptions
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DeviceInfoHubScreen(
    deviceInfoViewModel: DeviceInfoViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by deviceInfoViewModel.uiState.collectAsState()
    val snackbarHost = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()
    val fling = rememberFluidFlingBehavior()

    val tabs = remember { DeviceInfoTab.values() }
    val pagerState = rememberPagerState(
        initialPage = state.selectedTab.ordinal,
        pageCount = { tabs.size }
    )
    val tabStripState = rememberLazyListState()
    val searchListState = rememberLazyListState()

    var partSubTab by rememberSaveable { mutableIntStateOf(0) }
    var physicalMountsOnly by rememberSaveable { mutableStateOf(true) }
    var camNetSubTab by rememberSaveable { mutableIntStateOf(0) }
    var appSearchQuery by rememberSaveable { mutableStateOf("") }
    var appFilterMode by rememberSaveable { mutableIntStateOf(0) }
    var appSortMode by rememberSaveable { mutableIntStateOf(0) }
    var showExportSheet by remember { mutableStateOf(false) }
    var exportAsJson by remember { mutableStateOf(false) }
    var exportIncludeSensitive by remember { mutableStateOf(false) }
    var exportIncludeApps by remember { mutableStateOf(false) }
    var exportIncludeKernelDump by remember { mutableStateOf(true) }
    var activeHardwareTest by remember { mutableStateOf<HardwareTestType?>(null) }

    // Initial load + silent background prefetch of all remaining hardware tabs (Play Integrity stays strictly on-demand!)
    LaunchedEffect(Unit) {
        deviceInfoViewModel.ensureTabLoaded(context, state.selectedTab, force = false)
        deviceInfoViewModel.startBackgroundPrefetch(context)
    }

    // Sync pager swipe -> ViewModel + smoothly bring active tab into view on the top strip
    LaunchedEffect(pagerState.currentPage) {
        val targetTab = tabs[pagerState.currentPage]
        if (state.selectedTab != targetTab) {
            deviceInfoViewModel.selectTab(context, targetTab)
        } else {
            deviceInfoViewModel.ensureTabLoaded(context, targetTab, force = false)
        }
        val scrollTarget = (pagerState.currentPage - 1).coerceAtLeast(0)
        tabStripState.animateScrollToItem(scrollTarget)
    }

    // Live auto-refresh (<1ms, zero root shell) while user is actively viewing Tab Baterai
    LaunchedEffect(pagerState.currentPage) {
        if (tabs[pagerState.currentPage] == DeviceInfoTab.BATTERY) {
            while (true) {
                delay(2000L)
                deviceInfoViewModel.refreshBatteryLive(context)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { deviceInfoViewModel.stopLiveSensor() }
    }

    val notifyCopied: (String) -> Unit = remember(snackbarHost, scope) {
        { msg ->
            scope.launch {
                snackbarHost?.currentSnackbarData?.dismiss()
                snackbarHost?.showSnackbar(localizeUiText(context, msg), duration = SnackbarDuration.Short)
            }
        }
    }
    val onSelectTabCb: (DeviceInfoTab) -> Unit = remember(deviceInfoViewModel, context, scope, pagerState) {
        { tab ->
            deviceInfoViewModel.selectTab(context, tab)
            scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
        }
    }
    val onRunIntegrityCb: () -> Unit = remember(deviceInfoViewModel, context) {
        { deviceInfoViewModel.runPlayIntegrityCheck(context) }
    }
    val onOpenSheetCb = remember(deviceInfoViewModel) { deviceInfoViewModel::openSheet }
    val onToggleLiveSensorCb: (String) -> Unit = remember(deviceInfoViewModel, context) {
        { key -> deviceInfoViewModel.toggleLiveSensor(context, key) }
    }
    val onLaunchTestCb: (HardwareTestType) -> Unit = remember {
        { test -> activeHardwareTest = test }
    }
    val onFetchPublicIpCb: () -> Unit = remember(deviceInfoViewModel) {
        { deviceInfoViewModel.fetchPublicIpOnDemand() }
    }
    val onSelectAppCb: (com.noir.lynx.feature.deviceinfo.model.AppEntrySummary) -> Unit = remember(deviceInfoViewModel, context) {
        { app -> deviceInfoViewModel.openAppDetail(context, app) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        // ── Calm Single-Line M3 TopAppBar (56.dp) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Device Info",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = { deviceInfoViewModel.toggleSearch() }) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Cari spesifikasi"),
                        tint = if (state.isSearchOpen || state.searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    deviceInfoViewModel.togglePrivacyShield()
                    notifyCopied(if (!state.privacyShield) "Privacy Shield aktif" else "Privacy Shield nonaktif")
                }) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Privacy Shield"),
                        tint = if (state.privacyShield) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    val activeTab = tabs[pagerState.currentPage]
                    deviceInfoViewModel.ensureTabLoaded(context, activeTab, force = true)
                    notifyCopied("Memperbarui ${activeTab.label}...")
                }) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Segarkan"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showExportSheet = true }) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Ekspor laporan"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── Expandable M3 Search Pill ──
        AnimatedVisibility(visible = state.isSearchOpen || state.searchQuery.isNotBlank()) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { deviceInfoViewModel.setSearchQuery(it, context) },
                placeholder = { Text("Cari spek: Vulkan, f2fs, I2C, PMIC, OPP...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { deviceInfoViewModel.setSearchQuery("", context) }) {
                            Icon(Icons.Default.Close, contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus"), modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // ── Calm M3 Secondary Scrollable Tab Strip (Synced with HorizontalPager) ──
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                state = tabStripState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(tabs, key = { _, t -> t.name }) { idx, tab ->
                    val selected = pagerState.currentPage == idx && state.searchQuery.isBlank()
                    Column(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .clickable {
                                if (state.searchQuery.isNotBlank()) deviceInfoViewModel.setSearchQuery("", context)
                                onSelectTabCb(tab)
                            }
                            .padding(horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }

        // ── Main Content: Global Search OR Smooth Swipeable HorizontalPager ──
        if (state.searchQuery.isNotBlank()) {
            LazyColumn(
                state = searchListState,
                flingBehavior = fling,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 128.dp)
            ) {
                identityTabItems(state, context, onSelectTabCb, onRunIntegrityCb, onFetchPublicIpCb, onOpenSheetCb, notifyCopied)
                systemTabItems(state, onOpenSheetCb, notifyCopied)
                socGpuTabItems(state, onOpenSheetCb, notifyCopied)
                memoryTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                partitionsTabItems(state, partSubTab, { partSubTab = it }, physicalMountsOnly, { physicalMountsOnly = !physicalMountsOnly }, onOpenSheetCb, notifyCopied)
                driversTabItems(state, onOpenSheetCb, notifyCopied)
                displayMediaTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                batteryTabItems(state, onOpenSheetCb, notifyCopied)
                cameraNetTabItems(state, camNetSubTab, { camNetSubTab = it }, onToggleLiveSensorCb, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                if (state.installedApps.isNotEmpty()) {
                    appsInspectorTabItems(state.installedApps, state.searchQuery, appSearchQuery, { appSearchQuery = it }, appFilterMode, { appFilterMode = it }, appSortMode, { appSortMode = it }, onSelectAppCb)
                }
            }
        } else {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { tabs[it].name },
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                val tab = tabs[pageIndex]
                val isPageLoading = tab in state.loadingTabs && tab !in state.loadedTabs
                val pageListState = rememberLazyListState()

                if (isPageLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                            Text(
                                text = "Memindai ${tab.label}...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = pageListState,
                        flingBehavior = fling,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 128.dp)
                    ) {
                        when (tab) {
                            DeviceInfoTab.IDENTITY -> identityTabItems(
                                state = state,
                                context = context,
                                onSelectTab = onSelectTabCb,
                                onRunPlayIntegrity = onRunIntegrityCb,
                                onFetchPublicIp = onFetchPublicIpCb,
                                onOpenSheet = onOpenSheetCb,
                                onCopied = notifyCopied
                            )
                            DeviceInfoTab.SYSTEM -> systemTabItems(state, onOpenSheetCb, notifyCopied)
                            DeviceInfoTab.SOC_GPU -> socGpuTabItems(state, onOpenSheetCb, notifyCopied)
                            DeviceInfoTab.MEMORY -> memoryTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                            DeviceInfoTab.PARTITIONS -> partitionsTabItems(
                                state = state,
                                selectedSub = partSubTab,
                                onSelectSub = { partSubTab = it },
                                physicalOnly = physicalMountsOnly,
                                onTogglePhysicalOnly = { physicalMountsOnly = !physicalMountsOnly },
                                onOpenSheet = onOpenSheetCb,
                                onCopied = notifyCopied
                            )
                            DeviceInfoTab.DRIVERS -> driversTabItems(state, onOpenSheetCb, notifyCopied)
                            DeviceInfoTab.DISPLAY_MEDIA -> displayMediaTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                            DeviceInfoTab.BATTERY -> batteryTabItems(state, onOpenSheetCb, notifyCopied)
                            DeviceInfoTab.CAMERA_NET -> cameraNetTabItems(
                                state = state,
                                selectedSub = camNetSubTab,
                                onSelectSub = { camNetSubTab = it },
                                onToggleLiveSensor = onToggleLiveSensorCb,
                                onOpenSheet = onOpenSheetCb,
                                onLaunchTest = onLaunchTestCb,
                                onCopied = notifyCopied
                            )
                            DeviceInfoTab.APPS -> appsInspectorTabItems(
                                apps = state.installedApps,
                                globalQuery = state.searchQuery,
                                appSearchQuery = appSearchQuery,
                                onAppSearchChange = { appSearchQuery = it },
                                filterMode = appFilterMode,
                                onFilterChange = { appFilterMode = it },
                                sortMode = appSortMode,
                                onSortChange = { appSortMode = it },
                                onSelectApp = onSelectAppCb
                            )
                        }
                    }
                }
            }
        }
    }

    // ── Drill-Down Detail ModalBottomSheet ──
    state.activeSheet?.let { payload ->
        M3DetailBottomSheet(
            payload = payload,
            onDismiss = { deviceInfoViewModel.closeSheet() },
            onCopied = notifyCopied
        )
    }

    // ── App Inspector Deep Detail Sheet ──
    state.activeAppDetail?.let { detail ->
        AppDetailBottomSheet(
            detail = detail,
            onDismiss = { deviceInfoViewModel.closeAppDetail() },
            onOpenSubSheet = onOpenSheetCb,
            onCopied = notifyCopied
        )
    }

    // ── Interactive Hardware Tests ──
    when (activeHardwareTest) {
        HardwareTestType.DEAD_PIXEL -> DeadPixelTestDialog(onDismiss = { activeHardwareTest = null })
        HardwareTestType.MULTI_TOUCH -> MultiTouchTestDialog(onDismiss = { activeHardwareTest = null })
        HardwareTestType.TOUCH_RATE_HZ -> TouchSamplingRateDialog(onDismiss = { activeHardwareTest = null })
        HardwareTestType.HAPTIC_SPEAKER -> HapticAudioTestSheet(onDismiss = { activeHardwareTest = null })
        HardwareTestType.MIC_EARPIECE_KEYS -> MicEarpieceKeysTestSheet(onDismiss = { activeHardwareTest = null })
        HardwareTestType.COMPASS_LEVEL -> CompassLevelTestSheet(onDismiss = { activeHardwareTest = null })
        HardwareTestType.STORAGE_BENCH -> StorageSpeedTestSheet(onDismiss = { activeHardwareTest = null })
        HardwareTestType.GNSS_SATELLITES -> GnssSatelliteTestSheet(onDismiss = { activeHardwareTest = null })
        null -> Unit
    }

    // ── Export Snapshot ModalBottomSheet ──
    if (showExportSheet) {
        LaunchedEffect(showExportSheet, exportIncludeApps, exportIncludeKernelDump) {
            deviceInfoViewModel.ensureAllTabsLoadedForExport(
                context = context,
                includeApps = exportIncludeApps,
                includeKernelDump = exportIncludeKernelDump
            )
        }
        val isEnglishExport = remember(context) {
            val selected = com.noir.lynx.core.locale.AppLocale.selected(context)
            selected == com.noir.lynx.core.locale.AppLocale.ENGLISH ||
                (selected == com.noir.lynx.core.locale.AppLocale.SYSTEM &&
                    context.resources.configuration.locales[0]?.language == "en")
        }
        val exportOptions = remember(exportAsJson, exportIncludeSensitive, exportIncludeApps, exportIncludeKernelDump, isEnglishExport) {
            DeviceExportOptions(
                asJson = exportAsJson,
                includeSensitive = exportIncludeSensitive,
                includeApps = exportIncludeApps,
                includeKernelTuningDump = exportIncludeKernelDump,
                english = isEnglishExport
            )
        }
        val requiredTabsCount = if (exportIncludeApps) 10 else 9
        val loadedRelevantCount = state.loadedTabs.count { exportIncludeApps || it != DeviceInfoTab.APPS }
        val isHydrating = loadedRelevantCount < requiredTabsCount || (exportIncludeKernelDump && state.isKernelDumpLoading)
        val kernelNodeCount = remember(state.kernelTuningDump) { state.kernelTuningDump.sumOf { it.entries.size } }
        val reportText = remember(exportOptions, state) { deviceInfoViewModel.buildExportReport(exportOptions) }
        val reportSizeKb = remember(reportText) { (reportText.toByteArray().size / 1024.0) }
        val reportLines = remember(reportText) { reportText.count { it == '\n' } + 1 }

        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ekspor Paspor Perangkat", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isHydrating) {
                                "Memuat data lengkap ($loadedRelevantCount/$requiredTabsCount tab)..."
                            } else {
                                String.format(java.util.Locale.US, "Lengkap %d tab · %d baris · %.1f KB", loadedRelevantCount, reportLines, reportSizeKb)
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !exportAsJson, onClick = { exportAsJson = false }, label = { Text("MD", fontSize = 12.sp) })
                        FilterChip(selected = exportAsJson, onClick = { exportAsJson = true }, label = { Text("JSON", fontSize = 12.sp) })
                    }
                }

                if (isHydrating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                // Sensitive Data Opt-In Switch (Safe by Default: OFF)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (exportIncludeSensitive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Sertakan Data Sensitif",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (exportIncludeSensitive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (exportIncludeSensitive) {
                                    "Aktif — IMEI, IMSI, ICCID, Serial, MAC, IP & SSID asli disertakan. Jangan dibagikan ke publik."
                                } else {
                                    "Aman (Disensor) — IMEI, IMSI, Serial, MAC, IP & SSID otomatis disamarkan."
                                },
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = if (exportIncludeSensitive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeSensitive,
                            onCheckedChange = { exportIncludeSensitive = it }
                        )
                    }
                }

                // Kernel Tuning Paths & Sysfs Dump Switch (Default: ON for Lynx Dev)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Kernel Tuning Paths & Sysfs Dump",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (exportIncludeKernelDump) {
                                    if (state.isKernelDumpLoading) "Memindai path MGLRU, VM, CPU/GPU, MTK/QCOM, I/O, TCP & Thermal..."
                                    else "Aktif ($kernelNodeCount node + nilai + RW/RO): MGLRU, VM, ZRAM, CPU/GPU, PPM/FPSGO/KGSL, I/O, TCP, Thermal"
                                } else {
                                    "Nonaktif — hanya ringkasan spesifikasi perangkat"
                                },
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeKernelDump,
                            onCheckedChange = { exportIncludeKernelDump = it }
                        )
                    }
                }

                // Optional Installed Apps List Switch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Sertakan Daftar Lengkap Aplikasi",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (exportIncludeApps) "Semua paket, versi, target SDK & ukuran APK masuk laporan" else "Hanya ringkasan jumlah aplikasi (lebih ringkas untuk dibagikan)",
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeApps,
                            onCheckedChange = { exportIncludeApps = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            copyToClipboard(context, "Paspor Perangkat", reportText, notifyCopied)
                            showExportSheet = false
                        },
                        shape = CircleShape
                    ) {
                        Text("Salin", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                val ext = if (exportAsJson) "json" else "md"
                                val mime = if (exportAsJson) "application/json" else "text/markdown"
                                val tag = if (exportIncludeSensitive) "full_sensitive" else "safe"
                                val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                                val exportDir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                                // Keep cache tidy: remove older temporary share files
                                exportDir.listFiles()?.forEach { f ->
                                    if (System.currentTimeMillis() - f.lastModified() > 3600_000L) f.delete()
                                }
                                val outFile = java.io.File(exportDir, "device_passport_${tag}_$ts.$ext")
                                outFile.writeText(reportText)
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    outFile
                                )
                                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = mime
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Lynx Device Passport (${state.identity.model})")
                                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(android.content.Intent.createChooser(sendIntent, "Bagikan File Paspor Perangkat"))
                            }.onFailure {
                                notifyCopied("Gagal berbagi file: ${it.message ?: it.javaClass.simpleName}")
                            }
                            showExportSheet = false
                        },
                        shape = CircleShape
                    ) {
                        Text("Bagikan File", fontSize = 11.5.sp, maxLines = 1)
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val ext = if (exportAsJson) "json" else "md"
                            val tag = if (exportIncludeSensitive) "full_sensitive" else "safe"
                            val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                            val dir = java.io.File("/sdcard/Lynx")
                            val saved = runCatching {
                                if (!dir.exists()) dir.mkdirs()
                                val outFile = java.io.File(dir, "device_passport_${tag}_$ts.$ext")
                                outFile.writeText(reportText)
                                outFile.absolutePath
                            }.getOrElse {
                                val fallback = java.io.File(context.getExternalFilesDir(null) ?: context.cacheDir, "device_passport_${tag}_$ts.$ext")
                                fallback.writeText(reportText)
                                fallback.absolutePath
                            }
                            notifyCopied("Tersimpan: $saved")
                            showExportSheet = false
                        },
                        shape = CircleShape
                    ) {
                        Text("Simpan", fontSize = 12.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                ) {
                    val previewText = remember(reportText) {
                        if (reportText.length > 16_000) {
                            reportText.take(16_000) + "\n\n... (Pratinjau 16 KB pertama — tombol Salin/Simpan mengekspor 100% isi penuh)"
                        } else reportText
                    }
                    LazyColumn(modifier = Modifier.padding(14.dp)) {
                        item {
                            Text(
                                text = previewText,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
