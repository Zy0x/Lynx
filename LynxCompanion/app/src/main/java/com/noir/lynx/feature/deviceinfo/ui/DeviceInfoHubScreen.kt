package com.noir.lynx.feature.deviceinfo.ui

import android.content.ClipData
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.security.CredentialAuthResult
import com.noir.lynx.core.security.DeviceCredentialGuard.findActivity
import com.noir.lynx.core.security.rememberDeviceCredentialRequester
import com.noir.lynx.designsystem.controls.LocalLynxPagerSwipeGuard
import com.noir.lynx.designsystem.controls.LynxCompactSearchBar
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.controls.rememberLynxPagerSwipeGuard
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.designsystem.theme.rememberFluidFlingBehavior
import com.noir.lynx.feature.deviceinfo.data.DeviceExportOptions
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.ExportPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DeviceInfoHubScreen(
    deviceInfoViewModel: DeviceInfoViewModel = viewModel(),
    initialTab: DeviceInfoTab? = null,
    initialTabRequestKey: Int = 0,
    onOpenTool: ((String) -> Unit)? = null,
    onOpenTuning: ((String) -> Unit)? = null,
    onOpenHardwareTest: ((HardwareTestType) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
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
    val pageListStates = remember(tabs) { tabs.associateWith { LazyListState() } }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var partSubTab by rememberSaveable { mutableIntStateOf(0) }
    var physicalMountsOnly by rememberSaveable { mutableStateOf(true) }
    var camNetSubTab by rememberSaveable { mutableIntStateOf(0) }
    var appSearchQuery by rememberSaveable { mutableStateOf("") }
    var appFilterMode by rememberSaveable { mutableIntStateOf(0) }
    var appSortMode by rememberSaveable { mutableIntStateOf(0) }
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var showSensitiveConfirm by remember { mutableStateOf(false) }
    var noCredentialDialogAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var exportAsJson by rememberSaveable { mutableStateOf(false) }
    var exportIncludeSensitive by remember { mutableStateOf(false) }
    var exportIncludeApps by rememberSaveable { mutableStateOf(false) }
    var exportIncludeKernelDump by rememberSaveable { mutableStateOf(true) }
    var exportForceRefreshTick by remember { mutableIntStateOf(0) }
    var exportIoBusy by remember { mutableStateOf(false) }

    // Initial load + silent background prefetch of all remaining hardware tabs (Play Integrity stays strictly on-demand!)
    LaunchedEffect(Unit) {
        deviceInfoViewModel.ensureTabLoaded(context, state.selectedTab, force = false)
        deviceInfoViewModel.startBackgroundPrefetch(context)
    }

    // Keep Info Perangkat -> Aplikasi synchronized when apps change in App Manager / Freeze / system broadcasts
    val catalogRev by LynxAppCatalog.revision.collectAsState()
    var lastSyncedCatalogRev by remember { mutableLongStateOf(catalogRev) }
    LaunchedEffect(catalogRev) {
        if (catalogRev != lastSyncedCatalogRev) {
            lastSyncedCatalogRev = catalogRev
            if (DeviceInfoTab.APPS in state.loadedTabs) {
                deviceInfoViewModel.ensureTabLoaded(context, DeviceInfoTab.APPS, force = true)
            }
        }
    }

    // Handle deep-link navigation (e.g. App Manager -> App Inspector)
    LaunchedEffect(initialTabRequestKey, initialTab) {
        if (initialTab != null && initialTabRequestKey > 0) {
            if (state.searchQuery.isNotBlank()) deviceInfoViewModel.setSearchQuery("", context)
            deviceInfoViewModel.selectTab(context, initialTab)
            pagerState.animateScrollToPage(initialTab.ordinal)
        }
    }

    // Only react to settled page to avoid redundant intermediate loads during fast swipes
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val targetTab = tabs[settled]
                if (state.selectedTab != targetTab) {
                    deviceInfoViewModel.selectTab(context, targetTab)
                } else {
                    deviceInfoViewModel.ensureTabLoaded(context, targetTab, force = false)
                }
                val scrollTarget = (settled - 1).coerceAtLeast(0)
                tabStripState.animateScrollToItem(scrollTarget)
            }
    }

    // Live auto-refresh (<1ms, zero root shell) strictly while foregrounded on Tab Baterai & Termal
    LaunchedEffect(pagerState.settledPage, lifecycleOwner) {
        if (tabs[pagerState.settledPage] == DeviceInfoTab.BATTERY) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(2000L)
                    deviceInfoViewModel.refreshBatteryLive(context)
                }
            }
        }
    }

    val notifyCopied: (String) -> Unit = remember(snackbarHost, scope) {
        { msg ->
            scope.launch {
                snackbarHost?.currentSnackbarData?.dismiss()
                snackbarHost?.showSnackbar(localizeUiText(context, msg), duration = SnackbarDuration.Short)
            }
        }
    }

    val credentialRequester = rememberDeviceCredentialRequester()
    val requestShieldUnlock: () -> Unit = remember(credentialRequester, deviceInfoViewModel, notifyCopied, context) {
        {
            if (deviceInfoViewModel.uiState.value.privacyShield) {
                credentialRequester.request(
                    title = localizeUiText(context, "Buka Kunci Privasi"),
                    subtitle = localizeUiText(context, "Verifikasi kunci layar untuk melihat ID perangkat sensitif")
                ) { outcome ->
                    when (outcome.result) {
                        CredentialAuthResult.SUCCESS -> {
                            deviceInfoViewModel.unlockPrivacyShield()
                            notifyCopied("Kunci Privasi nonaktif — otomatis terkunci saat keluar aplikasi")
                        }
                        CredentialAuthResult.NO_DEVICE_CREDENTIAL -> {
                            noCredentialDialogAction = {
                                deviceInfoViewModel.unlockPrivacyShield()
                                notifyCopied("Kunci Privasi nonaktif — otomatis terkunci saat keluar aplikasi")
                            }
                        }
                        CredentialAuthResult.CANCELLED -> Unit
                        CredentialAuthResult.ERROR -> {
                            notifyCopied(outcome.message ?: "Verifikasi kunci layar gagal.")
                        }
                    }
                }
            }
        }
    }

    val requestSensitiveExportUnlock: () -> Unit = remember(credentialRequester, deviceInfoViewModel, notifyCopied, context) {
        {
            if (!deviceInfoViewModel.uiState.value.privacyShield && deviceInfoViewModel.isUnlockSessionFresh()) {
                exportIncludeSensitive = true
            } else {
                credentialRequester.request(
                    title = localizeUiText(context, "Ekspor Data Sensitif"),
                    subtitle = localizeUiText(context, "Verifikasi kunci layar untuk menyertakan ID asli tanpa sensor")
                ) { outcome ->
                    when (outcome.result) {
                        CredentialAuthResult.SUCCESS -> {
                            deviceInfoViewModel.recordSensitiveAuthSuccess()
                            exportIncludeSensitive = true
                        }
                        CredentialAuthResult.NO_DEVICE_CREDENTIAL -> {
                            noCredentialDialogAction = {
                                exportIncludeSensitive = true
                            }
                        }
                        CredentialAuthResult.CANCELLED -> {
                            exportIncludeSensitive = false
                        }
                        CredentialAuthResult.ERROR -> {
                            exportIncludeSensitive = false
                            notifyCopied(outcome.message ?: "Verifikasi kunci layar gagal.")
                        }
                    }
                }
            }
        }
    }

    // Stop live MEMS sensor & auto-relock sensitive data cleanly on ON_STOP (unless rotating or auth prompt is active)
    DisposableEffect(lifecycleOwner, context, credentialRequester) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                deviceInfoViewModel.stopLiveSensor()
                val changingConfig = context.findActivity()?.isChangingConfigurations == true
                if (!changingConfig && !credentialRequester.isPromptInFlight()) {
                    deviceInfoViewModel.lockPrivacyShield()
                    exportIncludeSensitive = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            deviceInfoViewModel.stopLiveSensor()
        }
    }

    // Block screenshots & Recents thumbnail while sensitive identifiers or unredacted export are visible
    val sensitiveVisible = !state.privacyShield || (showExportSheet && exportIncludeSensitive)
    val hostView = LocalView.current
    val hostWindow = remember(hostView, context) { context.findActivity()?.window }
    val originallySecure = remember(hostWindow) {
        hostWindow?.let { (it.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0 } ?: false
    }
    DisposableEffect(hostWindow, sensitiveVisible, originallySecure) {
        if (sensitiveVisible) {
            hostWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else if (!originallySecure) {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (!originallySecure) {
                hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
    val onLaunchTestCb: (HardwareTestType) -> Unit = remember(onOpenHardwareTest) {
        { test -> onOpenHardwareTest?.invoke(test) }
    }
    val onFetchPublicIpCb: () -> Unit = remember(deviceInfoViewModel) {
        { deviceInfoViewModel.fetchPublicIpOnDemand() }
    }
    val onSelectAppCb: (com.noir.lynx.feature.deviceinfo.model.AppEntrySummary) -> Unit = remember(deviceInfoViewModel, context) {
        { app -> deviceInfoViewModel.openAppDetail(context, app) }
    }

    val activeTab = tabs[pagerState.settledPage]
    val activeTabRefreshing = activeTab in state.loadingTabs

    CompositionLocalProvider(LocalPrivacyUnlockRequester provides requestShieldUnlock) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .imePadding()
    ) {
        // ── Calm Single-Line M3 TopAppBar (56.dp, localized Indonesian title) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(
                    text = "Info Perangkat",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { deviceInfoViewModel.toggleSearch() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = localizedUiText("Cari spesifikasi"),
                        tint = if (state.isSearchOpen || state.searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        if (state.privacyShield) {
                            requestShieldUnlock()
                        } else {
                            deviceInfoViewModel.lockPrivacyShield()
                            exportIncludeSensitive = false
                            notifyCopied("Kunci Privasi aktif — data pribadi kembali disembunyikan")
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = localizedUiText("Kunci Privasi"),
                        tint = if (state.privacyShield) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        deviceInfoViewModel.ensureTabLoaded(context, activeTab, force = true)
                        notifyCopied("Memperbarui ${activeTab.label}...")
                    },
                    enabled = !activeTabRefreshing,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (activeTabRefreshing) {
                        val spin = rememberInfiniteTransition(label = "di_refresh_spin")
                        val angle by spin.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 850, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "di_refresh_angle"
                        )
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = localizedUiText("Segarkan"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.graphicsLayer { rotationZ = angle }
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = localizedUiText("Segarkan"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = {
                        deviceInfoViewModel.beginExportSheetOpen()
                        showExportSheet = true
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = localizedUiText("Ekspor laporan"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // ── Slim Neutral/PrimaryContainer Privacy Banner (moved out of TopBar for 360dp fit) ──
        AnimatedVisibility(visible = state.privacyShield) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Kunci Privasi aktif — ketuk perisai atau baris ID untuk verifikasi kunci layar",
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // ── Expandable M3 Search Pill ──
        AnimatedVisibility(visible = state.isSearchOpen || state.searchQuery.isNotBlank()) {
            LynxCompactSearchBar(
                value = state.searchQuery,
                onValueChange = { next ->
                    if (next.isBlank() && state.searchQuery.isNotBlank() && activeTab != DeviceInfoTab.CAMERA_NET) {
                        deviceInfoViewModel.stopLiveSensor()
                    }
                    deviceInfoViewModel.setSearchQuery(next, context)
                },
                placeholder = localizedUiText("Cari: baterai, layar, RAM, kamera, Wi-Fi, IMEI..."),
                clearContentDescription = localizedUiText("Bersihkan"),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        // ── Calm M3 Secondary Scrollable Tab Strip (>= 48.dp + Role.Tab Semantics) ──
        val innerSwipeGuard = rememberLynxPagerSwipeGuard()
        CompositionLocalProvider(LocalLynxPagerSwipeGuard provides innerSwipeGuard) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                state = tabStripState,
                modifier = Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(tabs, key = { _, t -> t.name }) { idx, tab ->
                    val selected = pagerState.currentPage == idx && state.searchQuery.isBlank()
                    Column(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = {
                                    if (state.searchQuery.isNotBlank()) {
                                        deviceInfoViewModel.setSearchQuery("", context)
                                        onSelectTabCb(tab)
                                    } else if (pagerState.currentPage == idx) {
                                        scope.launch {
                                            pageListStates.getValue(tab).animateScrollToItem(0)
                                        }
                                    } else {
                                        onSelectTabCb(tab)
                                    }
                                }
                            )
                            .padding(horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(Modifier.height(6.dp))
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

        // ── Main Content: Global Search OR Smooth Swipeable HorizontalPager + Scroll-to-Top FAB ──
        val activeListState = if (state.searchQuery.isNotBlank()) {
            searchListState
        } else {
            pageListStates.getValue(tabs[pagerState.currentPage.coerceIn(0, tabs.lastIndex)])
        }
        val isScrolledDown by remember(activeListState) {
            derivedStateOf {
                activeListState.firstVisibleItemIndex >= 2 ||
                    (activeListState.firstVisibleItemIndex >= 1 && activeListState.firstVisibleItemScrollOffset > 200)
            }
        }
        var showScrollTop by remember(activeListState) { mutableStateOf(false) }
        LaunchedEffect(activeListState, isScrolledDown) {
            if (!isScrolledDown) {
                showScrollTop = false
                return@LaunchedEffect
            }
            snapshotFlow {
                Triple(
                    activeListState.isScrollInProgress,
                    activeListState.firstVisibleItemIndex,
                    activeListState.firstVisibleItemScrollOffset
                )
            }
                .distinctUntilChanged()
                .collectLatest { (scrolling, _, _) ->
                    showScrollTop = true
                    if (!scrolling) {
                        delay(3500L)
                        showScrollTop = false
                    }
                }
        }
        val isImeOpen = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (state.searchQuery.isNotBlank()) {
            LazyColumn(
                state = searchListState,
                flingBehavior = fling,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = navBarBottom + 120.dp)
            ) {
                if (state.loadingTabs.isNotEmpty()) {
                    item(key = "global_search_loading") {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Memindai tab lainnya...",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                var matchedAny = false
                matchedAny = identityTabItems(state, onSelectTabCb, onOpenSheetCb, notifyCopied) || matchedAny
                matchedAny = systemTabItems(state, context, onRunIntegrityCb, onOpenSheetCb, notifyCopied) || matchedAny
                matchedAny = socGpuTabItems(state, onOpenSheetCb, notifyCopied) || matchedAny
                matchedAny = memoryTabItems(state, onOpenSheetCb, notifyCopied) || matchedAny
                matchedAny = partitionsTabItems(state, partSubTab, { partSubTab = it }, physicalMountsOnly, { physicalMountsOnly = !physicalMountsOnly }, onOpenSheetCb, onLaunchTestCb, notifyCopied) || matchedAny
                matchedAny = batteryTabItems(state, onOpenSheetCb, notifyCopied) || matchedAny
                matchedAny = displayMediaTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied) || matchedAny
                matchedAny = cameraNetTabItems(state, camNetSubTab, { camNetSubTab = it }, onToggleLiveSensorCb, onOpenSheetCb, onLaunchTestCb, notifyCopied) || matchedAny
                matchedAny = driversTabItems(state, onFetchPublicIpCb, onOpenSheetCb, notifyCopied, onSelectTabCb) || matchedAny
                matchedAny = appsInspectorTabItems(
                    apps = state.installedApps,
                    globalQuery = state.searchQuery,
                    appSearchQuery = appSearchQuery,
                    onAppSearchChange = { appSearchQuery = it },
                    filterMode = appFilterMode,
                    onFilterChange = { appFilterMode = it },
                    sortMode = appSortMode,
                    onSortChange = { appSortMode = it },
                    onSelectApp = onSelectAppCb,
                    isLoadingApps = DeviceInfoTab.APPS in state.loadingTabs
                ) || matchedAny

                if (!matchedAny && state.loadingTabs.isEmpty()) {
                    item(key = "global_search_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Tidak ada spesifikasi yang cocok",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Coba kata kunci lebih singkat atau periksa ejaan.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        } else {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = !innerSwipeGuard.isLocked,
                key = { tabs[it].name },
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                val tab = tabs[pageIndex]
                val isPageLoading = tab in state.loadingTabs && tab !in state.loadedTabs
                val isPageRefreshing = tab in state.loadingTabs && tab in state.loadedTabs
                val pageListState = pageListStates.getValue(tab)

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
                    Column(modifier = Modifier.fillMaxSize()) {
                        LynxIndeterminateStrip(visible = isPageRefreshing)
                        LynxPullToRefreshBox(
                            isRefreshing = isPageRefreshing,
                            onRefresh = {
                                deviceInfoViewModel.ensureTabLoaded(context, tab, force = true)
                            },
                            enabled = !showExportSheet &&
                                !showSensitiveConfirm &&
            noCredentialDialogAction == null &&
                                state.activeSheet == null &&
                                !state.isAppDetailLoading &&
                                state.activeAppDetail == null,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                        LazyColumn(
                            state = pageListState,
                            flingBehavior = fling,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 6.dp, bottom = navBarBottom + 120.dp)
                        ) {
                            when (tab) {
                                DeviceInfoTab.IDENTITY -> identityTabItems(
                                    state = state,
                                    onSelectTab = onSelectTabCb,
                                    onOpenSheet = onOpenSheetCb,
                                    onCopied = notifyCopied
                                )
                                DeviceInfoTab.SYSTEM -> {
                                    systemTabItems(
                                        state = state,
                                        context = context,
                                        onRunPlayIntegrity = onRunIntegrityCb,
                                        onOpenSheet = onOpenSheetCb,
                                        onCopied = notifyCopied
                                    )
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_props") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Properti sistem (resetprop)",
                                                subtitle = "Kelola, bandingkan, dan cadangkan properti sistem di Alat.",
                                                icon = Icons.Default.Tune,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.SYSTEM_PROPS.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                        item(key = "di_shortcut_modules") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Modul root",
                                                subtitle = "Pasang, cek bentrok overlay, dan atur modul di Alat.",
                                                icon = Icons.Default.Layers,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.ROOT_MODULES.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.SOC_GPU -> {
                                    socGpuTabItems(state, onOpenSheetCb, notifyCopied)
                                    if (onOpenTuning != null) {
                                        item(key = "di_shortcut_cpu_tuning") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "CPU & Penjadwal",
                                                subtitle = "Atur frekuensi kluster, governor & penjadwal tugas di Tuning.",
                                                icon = Icons.Default.Memory,
                                                badgeLabel = "Tuning",
                                                onClick = { onOpenTuning("cpu") },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                        item(key = "di_shortcut_gpu_tuning") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "GPU & Layar",
                                                subtitle = "Atur clock GPU, driver grafis & refresh rate di Tuning.",
                                                icon = Icons.Default.SportsEsports,
                                                badgeLabel = "Tuning",
                                                onClick = { onOpenTuning("gpu") },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.MEMORY -> {
                                    memoryTabItems(state, onOpenSheetCb, notifyCopied)
                                    if (onOpenTuning != null) {
                                        item(key = "di_shortcut_mem_tuning") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Memori & Penyimpanan",
                                                subtitle = "Atur ZRAM, swappiness, LMK & penjadwal I/O di Tuning.",
                                                icon = Icons.Default.Storage,
                                                badgeLabel = "Tuning",
                                                onClick = { onOpenTuning("memory") },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.PARTITIONS -> {
                                    partitionsTabItems(
                                        state = state,
                                        selectedSub = partSubTab,
                                        onSelectSub = { partSubTab = it },
                                        physicalOnly = physicalMountsOnly,
                                        onTogglePhysicalOnly = { physicalMountsOnly = !physicalMountsOnly },
                                        onOpenSheet = onOpenSheetCb,
                                        onLaunchTest = onLaunchTestCb,
                                        onCopied = notifyCopied
                                    )
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_maint") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Pemeliharaan sistem",
                                                subtitle = "Jalankan FSTRIM, bersihkan cache & berkas sementara di Alat.",
                                                icon = Icons.Default.Build,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.MAINTENANCE.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.BATTERY -> {
                                    batteryTabItems(state, onOpenSheetCb, notifyCopied)
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_battery_lab") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Lab baterai & daya",
                                                subtitle = "Rekam pengisian, pantau kesehatan, uji Doze & wakelock di Alat.",
                                                icon = Icons.Default.BatteryChargingFull,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.BATTERY_LAB.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.DISPLAY_MEDIA -> {
                                    displayMediaTabItems(state, onOpenSheetCb, onLaunchTestCb, notifyCopied)
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_codec") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Video & codec (OMX / C2)",
                                                subtitle = "Atur prioritas decoder perangkat keras dan pemulihan media di Alat.",
                                                icon = Icons.Default.Movie,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.MEDIA_CODEC.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.CAMERA_NET -> cameraNetTabItems(
                                    state = state,
                                    selectedSub = camNetSubTab,
                                    onSelectSub = { camNetSubTab = it },
                                    onToggleLiveSensor = onToggleLiveSensorCb,
                                    onOpenSheet = onOpenSheetCb,
                                    onLaunchTest = onLaunchTestCb,
                                    onCopied = notifyCopied
                                )
                                DeviceInfoTab.DRIVERS -> {
                                    driversTabItems(state, onFetchPublicIpCb, onOpenSheetCb, notifyCopied, onSelectTabCb)
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_net_tests") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Uji jaringan & DNS",
                                                subtitle = "Speedtest, bufferbloat, ping/jitter & benchmark DNS di Alat.",
                                                icon = Icons.Default.NetworkCheck,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.NETWORK_TESTS.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (onOpenTuning != null) {
                                        item(key = "di_shortcut_net_tuning") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Wi-Fi & Jaringan",
                                                subtitle = "Atur Wi-Fi CAM, TCP congestion & Private DNS di Tuning.",
                                                icon = Icons.Default.Wifi,
                                                badgeLabel = "Tuning",
                                                onClick = { onOpenTuning("network") },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                DeviceInfoTab.APPS -> {
                                    appsInspectorTabItems(
                                        apps = state.installedApps,
                                        globalQuery = state.searchQuery,
                                        appSearchQuery = appSearchQuery,
                                        onAppSearchChange = { appSearchQuery = it },
                                        filterMode = appFilterMode,
                                        onFilterChange = { appFilterMode = it },
                                        sortMode = appSortMode,
                                        onSortChange = { appSortMode = it },
                                        onSelectApp = onSelectAppCb,
                                        isLoadingApps = DeviceInfoTab.APPS in state.loadingTabs
                                    )
                                    if (onOpenTool != null) {
                                        item(key = "di_shortcut_app_mgr") {
                                            com.noir.lynx.designsystem.controls.LynxToolsShortcutCard(
                                                title = "Manajer aplikasi",
                                                subtitle = "Kelola default, startup, izin, aktivitas latar, beku & cadangan APK di Alat.",
                                                icon = Icons.Default.Apps,
                                                onClick = { onOpenTool(com.noir.lynx.feature.navigation.model.ToolsCategory.APP_MANAGER.id) },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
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

        androidx.compose.animation.AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.82f),
            exit = fadeOut(tween(140)) + scaleOut(tween(150), targetScale = 0.82f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (isImeOpen) 16.dp else navBarBottom + 92.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { activeListState.animateScrollToItem(0) } },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = localizedUiText("Kembali ke atas"),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        }
    }

    // ── Loading Indicator when Parsing Large APK Detail ──
    if (state.isAppDetailLoading) {
        Dialog(onDismissRequest = { deviceInfoViewModel.closeAppDetail() }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "Memuat detail aplikasi...",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
    }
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

    // ── Drill-Down Detail ModalBottomSheet (AFTER AppDetailBottomSheet so z-order survives rotation!) ──
    state.activeSheet?.let { payload ->
        M3DetailBottomSheet(
            payload = payload,
            onDismiss = { deviceInfoViewModel.closeSheet() },
            onCopied = notifyCopied,
            globalPrivacyShield = state.privacyShield,
            onRequestUnlock = requestShieldUnlock
        )
    }

    // ── Fallback dialog when device has no PIN/pattern/biometric configured ──
    noCredentialDialogAction?.let { pendingAction ->
        LynxConfirmDialog(
            title = "Kunci layar belum diatur",
            message = "Perangkat ini belum memiliki PIN, pola, sandi, atau biometrik. Tetap buka data sensitif untuk sesi ini?",
            confirmLabel = "Buka",
            dismissLabel = "Batal",
            isDestructive = true,
            onConfirm = {
                noCredentialDialogAction = null
                pendingAction()
            },
            onDismiss = { noCredentialDialogAction = null }
        )
    }

    // ── Confirm Sensitive Export Dialog ──
    if (showSensitiveConfirm) {
        LynxConfirmDialog(
            title = "Sertakan Data Sensitif?",
            message = "Mode ini menyertakan IMEI, IMSI, ICCID, Serial, MAC, IP Publik, detail Key Attestation, dan daftar modul root aktif. Hanya gunakan untuk cadangan pribadi — jangan dibagikan ke publik.",
            confirmLabel = "Verifikasi & Sertakan",
            dismissLabel = "Batal",
            isDestructive = true,
            onConfirm = {
                showSensitiveConfirm = false
                requestSensitiveExportUnlock()
            },
            onDismiss = { showSensitiveConfirm = false }
        )
    }

    // ── Export Snapshot ModalBottomSheet (Guaranteed Full-Load Gate + Off-Thread Prep) ──
    if (showExportSheet) {
        val isEnglishExport = remember(context) { AppLocale.isEnglish(context) }
        val exportOptions = remember(exportAsJson, exportIncludeSensitive, exportIncludeApps, exportIncludeKernelDump, isEnglishExport) {
            DeviceExportOptions(
                asJson = exportAsJson,
                includeSensitive = exportIncludeSensitive,
                includeApps = exportIncludeApps,
                includeKernelTuningDump = exportIncludeKernelDump,
                english = isEnglishExport
            )
        }
        LaunchedEffect(showExportSheet, exportOptions, exportForceRefreshTick) {
            deviceInfoViewModel.prepareFullExport(
                context = context,
                options = exportOptions,
                forceRefresh = exportForceRefreshTick > 0
            )
        }

        val prep = state.exportPrep
        val prepared = prep.prepared
        val isBusy = prep.phase == ExportPhase.PROBING || prep.phase == ExportPhase.SERIALIZING || prep.phase == ExportPhase.IDLE
        val isReady = (prep.phase == ExportPhase.READY || prep.phase == ExportPhase.READY_WITH_WARNINGS) && prepared != null && !exportIoBusy
        val kernelNodeCount = remember(state.kernelTuningDump) { state.kernelTuningDump.sumOf { it.entries.size } }
        val progressFraction = if (prep.totalCount > 0) (prep.completedCount.toFloat() / prep.totalCount.toFloat()).coerceIn(0f, 1f) else 0f

        val exportSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = {
                if (isBusy) deviceInfoViewModel.cancelExportPreparation()
                exportForceRefreshTick = 0
                exportIncludeSensitive = false
                showExportSheet = false
            },
            sheetState = exportSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ekspor laporan perangkat", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = when {
                                prep.phase == ExportPhase.PROBING ->
                                    "Memindai lengkap (${prep.completedCount}/${prep.totalCount}): ${prep.currentLabel}"
                                prep.phase == ExportPhase.SERIALIZING ->
                                    "Menyusun laporan lengkap..."
                                prep.phase == ExportPhase.FAILED ->
                                    "Gagal menyiapkan laporan: ${prep.currentLabel}"
                                prepared != null ->
                                    String.format(
                                        Locale.getDefault(),
                                        "Siap · %d baris · %.1f KB%s",
                                        prepared.lineCount,
                                        prepared.byteSize / 1024.0,
                                        if (prep.phase == ExportPhase.READY_WITH_WARNINGS) " · Ada catatan" else ""
                                    )
                                else -> "Menyiapkan pemindaian lengkap..."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !exportAsJson,
                            enabled = !isBusy && !exportIoBusy,
                            onClick = { exportAsJson = false },
                            label = { Text("MD", fontSize = 12.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = exportAsJson,
                            enabled = !isBusy && !exportIoBusy,
                            onClick = { exportAsJson = true },
                            label = { Text("JSON", fontSize = 12.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                if (isBusy) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tombol ekspor dikunci hingga seluruh data selesai dimuat.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { deviceInfoViewModel.cancelExportPreparation() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Batal")
                        }
                    }
                } else if (prep.warnings.isNotEmpty() || prep.phase == ExportPhase.FAILED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (prep.phase == ExportPhase.READY_WITH_WARNINGS || prep.phase == ExportPhase.FAILED) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Catatan Kelengkapan Data:",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            prep.warnings.forEach { w ->
                                Text("• $w", fontSize = 11.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (prep.failedTabs.isNotEmpty() || prep.kernelDumpFailed || prep.phase == ExportPhase.FAILED) {
                                    TextButton(
                                        onClick = { exportForceRefreshTick += 1 },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Coba Ulang", fontSize = 12.sp)
                                    }
                                }
                                if (!state.playIntegrity.isChecked) {
                                    TextButton(
                                        onClick = {
                                            showExportSheet = false
                                            onSelectTabCb(DeviceInfoTab.SYSTEM)
                                            onRunIntegrityCb()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Cek Key Attestation", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Sensitive Data Opt-In Switch (Safe by Default: OFF)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (exportIncludeSensitive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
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
                                    "Aktif — IMEI, IMSI, ICCID, Serial, MAC, IP, cmdline & detail root asli disertakan."
                                } else {
                                    "Aman (Disensor) — IMEI, Serial, MAC, IP, cmdline, serial keybox & modul root disamarkan."
                                },
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = if (exportIncludeSensitive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeSensitive,
                            enabled = !isBusy,
                            onCheckedChange = { checked ->
                                if (checked) showSensitiveConfirm = true else exportIncludeSensitive = false
                            }
                        )
                    }
                }

                // Data Teknis Kernel (Developer) Switch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Data Teknis Kernel (Developer)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (exportIncludeKernelDump) {
                                    if (state.isKernelDumpLoading || (prep.phase == ExportPhase.PROBING && kernelNodeCount == 0)) {
                                        "Menyertakan nilai pengaturan teknis kernel — sedang memindai..."
                                    } else {
                                        "Menyertakan nilai pengaturan teknis kernel untuk troubleshooting ($kernelNodeCount node)."
                                    }
                                } else {
                                    "Nonaktif — hanya ringkasan spesifikasi perangkat."
                                },
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeKernelDump,
                            enabled = !isBusy,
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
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
                                text = if (exportIncludeApps) "Semua paket, versi, target SDK & ukuran APK masuk laporan" else "Hanya ringkasan jumlah aplikasi (tetap dipindai agar akurat)",
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportIncludeApps,
                            enabled = !isBusy,
                            onCheckedChange = { exportIncludeApps = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        enabled = isReady,
                        onClick = {
                            val report = prepared ?: return@FilledTonalButton
                            val ok = copyToClipboard(
                                context,
                                "Laporan Perangkat",
                                report.content,
                                notifyCopied,
                                sensitive = report.includeSensitive
                            )
                            if (ok) {
                                exportIncludeSensitive = false
                                showExportSheet = false
                            }
                        },
                        shape = CircleShape
                    ) {
                        Text("Salin", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        enabled = isReady,
                        onClick = {
                            val report = prepared ?: return@FilledTonalButton
                            exportIoBusy = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val ext = if (report.asJson) "json" else "md"
                                        val mime = if (report.asJson) "application/json" else "text/markdown"
                                        val tag = if (report.includeSensitive) "full_sensitive" else "safe"
                                        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(java.util.Date())
                                        val exportDir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                                        exportDir.listFiles()?.forEach { f ->
                                            if (System.currentTimeMillis() - f.lastModified() > 300_000L) f.delete()
                                        }
                                        val outFile = java.io.File(exportDir, "device_report_${tag}_$ts.$ext")
                                        outFile.writeText(report.content)
                                        val uri = androidx.core.content.FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            outFile
                                        )
                                        Triple(uri, mime, outFile.name)
                                    }
                                }
                                exportIoBusy = false
                                res.onSuccess { (uri, mime, _) ->
                                    runCatching {
                                        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = mime
                                            putExtra(android.content.Intent.EXTRA_SUBJECT, "Lynx Device Report (${state.identity.model})")
                                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                            clipData = ClipData.newRawUri("Device Report", uri)
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(sendIntent, "Bagikan Laporan Perangkat"))
                                        exportIncludeSensitive = false
                                        showExportSheet = false
                                    }.onFailure {
                                        notifyCopied("Gagal berbagi file: ${it.message ?: it.javaClass.simpleName}")
                                    }
                                }.onFailure {
                                    notifyCopied("Gagal menyiapkan file: ${it.message ?: it.javaClass.simpleName}")
                                }
                            }
                        },
                        shape = CircleShape
                    ) {
                        Text("Bagikan", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        enabled = isReady,
                        onClick = {
                            val report = prepared ?: return@Button
                            exportIoBusy = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val ext = if (report.asJson) "json" else "md"
                                        val tag = if (report.includeSensitive) "full_sensitive" else "safe"
                                        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(java.util.Date())
                                        val saved = runCatching {
                                            val res = com.noir.lynx.core.storage.LynxStoragePaths.writeStream(
                                                context = context,
                                                subFolder = com.noir.lynx.core.storage.LynxStoragePaths.SUB_LOGS,
                                                fileName = "device_report_${tag}_$ts.$ext",
                                                mimeType = if (report.asJson) "application/json" else "text/markdown"
                                            ) { out ->
                                                out.write(report.content.toByteArray(Charsets.UTF_8))
                                            }
                                            if (res.ok) res.displayPath to res.usedFallback else error("save failed")
                                        }.getOrElse {
                                            val fallback = java.io.File(context.getExternalFilesDir(null) ?: context.cacheDir, "device_report_${tag}_$ts.$ext")
                                            fallback.writeText(report.content)
                                            fallback.absolutePath to true
                                        }
                                        saved
                                    }
                                }
                                exportIoBusy = false
                                res.onSuccess { (path, usedFallback) ->
                                    val prefix = if (usedFallback) "Tersimpan (folder privat app): " else "Tersimpan: "
                                    notifyCopied("$prefix$path")
                                    exportIncludeSensitive = false
                                    showExportSheet = false
                                }.onFailure {
                                    notifyCopied("Gagal menyimpan file: ${it.message ?: it.javaClass.simpleName}")
                                }
                            }
                        },
                        shape = CircleShape
                    ) {
                        Text("Simpan", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 180.dp)
                ) {
                    LazyColumn(modifier = Modifier.padding(12.dp)) {
                        item {
                            Text(
                                text = prepared?.previewText ?: "Memindai seluruh bagian sebelum menyusun pratinjau...",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
