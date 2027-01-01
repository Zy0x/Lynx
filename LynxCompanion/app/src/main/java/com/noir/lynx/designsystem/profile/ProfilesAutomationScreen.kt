package com.noir.lynx.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.theme.*
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * ProfilesAutomationScreen — Zen Minimalist Screen for App Automation.
 * Global 2-layer charging protection lives centrally in Baterai & Pengisian;
 * this screen stays focused on per-app rules, safe cycling, and batch updates.
 */
@Composable
fun ProfilesAutomationScreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    onAddAppClick: () -> Unit,
    onEditRuleClick: (AppProfileRule) -> Unit,
    onOpenCharging: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("all") } // "all", "game", "active"
    var isMultiSelect by remember { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf(setOf<String>()) }

    val isMasterServiceOn = uiState.isAppAutomationActive || com.noir.lynx.service.LynxAppAutomationService.isRunning
    val activeGamePkg = com.noir.lynx.service.LynxAppAutomationService.activeGamePackage

    val filteredRules = remember(uiState.appProfileRules, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        uiState.appProfileRules
            .filter { rule ->
                val matchesSearch = q.isBlank() ||
                    rule.appName.lowercase().contains(q) ||
                    rule.packageName.lowercase().contains(q)
                val matchesFilter = when (selectedFilter) {
                    "game" -> rule.isGame
                    "active" -> rule.enabled
                    else -> true
                }
                matchesSearch && matchesFilter
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.appName.ifBlank { it.packageName } })
    }

    if (showClearAllDialog) {
        LynxConfirmDialog(
            title = "Hapus Semua Aturan?",
            message = "Seluruh konfigurasi profil aplikasi (${uiState.appProfileRules.size} aturan) akan dihapus. Daftar game bisa dipindai ulang kapan saja.",
            confirmLabel = "Hapus Semua",
            icon = Icons.Default.DeleteOutline,
            isDestructive = true,
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showClearAllDialog = false
                isMultiSelect = false
                selectedPackages = emptySet()
                viewModel.clearAllAppProfileRules(context)
            },
            onDismiss = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showClearAllDialog = false
            }
        )
    }

    LaunchedEffect(uiState.appProfileRules) {
        val existingPkgs = uiState.appProfileRules.map { it.packageName }.toSet()
        selectedPackages = selectedPackages.intersect(existingPkgs)
        if (existingPkgs.isEmpty()) isMultiSelect = false
        val pkgs = uiState.appProfileRules.take(20).map { it.packageName }
        AppIconLoader.preload(context, pkgs)
    }

    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isPullRefreshing by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        LynxPullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = {
                if (isPullRefreshing) return@LynxPullToRefreshBox
                isPullRefreshing = true
                scope.launch {
                    try {
                        withTimeoutOrNull(6_000L) {
                            listOf(
                                viewModel.refreshInstalledApps(forceRefresh = true),
                                viewModel.refreshApplistPerf()
                            ).joinAll()
                        }
                    } finally {
                        isPullRefreshing = false
                    }
                }
            },
            enabled = !showClearAllDialog && !showOverflowMenu && !uiState.isAppRulesLoading,
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = lazyListState,
                flingBehavior = rememberFluidFlingBehavior(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "auto_top_spacer") {
                    Spacer(Modifier.height(2.dp))
                }

                // 1. Zen Master Service Card
                item(key = "auto_hero_service_card") {
                    AutomationHeroServiceCard(
                        uiState = uiState,
                        viewModel = viewModel,
                        context = context
                    )
                }

                // 1a. Contextual banner when master service is paused
                if (!isMasterServiceOn && uiState.appProfileRules.isNotEmpty()) {
                    item(key = "auto_service_off_banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = sem.warn.copy(alpha = 0.12f),
                            border = BorderStroke(0.7.dp, sem.warn.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PauseCircleOutline,
                                    contentDescription = null,
                                    tint = sem.warn,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Layanan otomasi sedang mati — seluruh aturan dijeda sementara.",
                                    color = cs.onSurface,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.toggleAppAutomation(context, true)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        text = "Aktifkan",
                                        color = sem.warn,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // 1b. Compact 1-row shortcut to global 2-Layer Gaming Power Protection in Baterai & Pengisian
                item(key = "auto_gaming_power_guard_card") {
                    AutomationGamingPowerGuardCard(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenCharging = onOpenCharging
                    )
                }

                // 2. Section Header: Aturan Aplikasi
                item(key = "auto_section_header") {
                    AutomationSectionHeader(
                        uiState = uiState,
                        showOverflowMenu = showOverflowMenu,
                        onOpenOverflowMenu = { showOverflowMenu = true },
                        onOverflowMenuDismiss = { showOverflowMenu = false },
                        onAddAppClick = onAddAppClick,
                        onClearAllClick = { showClearAllDialog = true },
                        isMultiSelect = isMultiSelect,
                        onToggleMultiSelect = {
                            isMultiSelect = !isMultiSelect
                            selectedPackages = emptySet()
                        },
                        viewModel = viewModel,
                        context = context
                    )
                }

                // 3. Search & Filter Bar (Only if rules exist)
                if (uiState.appProfileRules.isNotEmpty()) {
                    item(key = "auto_search_filter_bar") {
                        AutomationSearchFilterBar(
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            selectedFilter = selectedFilter,
                            onSelectFilter = { selectedFilter = it },
                            totalCount = uiState.appProfileRules.size,
                            gameCount = uiState.appProfileRules.count { it.isGame },
                            activeCount = uiState.appProfileRules.count { it.enabled }
                        )
                    }
                }

                // 4. App Rules List or Empty State
                if (uiState.appProfileRules.isEmpty()) {
                    if (uiState.isAppRulesLoading) {
                        item(key = "auto_loading_rules_card") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = cs.primary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Memuat aturan...",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "auto_empty_rules_card") {
                            AutomationEmptyRulesCard(
                                uiState = uiState,
                                viewModel = viewModel,
                                context = context,
                                onAddAppClick = onAddAppClick
                            )
                        }
                    }
                } else if (filteredRules.isEmpty()) {
                    item(key = "auto_empty_search_card") {
                        AutomationEmptySearchCard(
                            onReset = {
                                searchQuery = ""
                                selectedFilter = "all"
                            }
                        )
                    }
                } else {
                    items(
                        items = filteredRules,
                        key = { it.packageName },
                        contentType = { "app_rule_bento" }
                    ) { rule ->
                        val isLiveActive = isMasterServiceOn && rule.enabled &&
                            activeGamePkg != null && activeGamePkg.equals(rule.packageName, ignoreCase = true)
                        AppRuleBentoCard(
                            rule = rule,
                            context = context,
                            viewModel = viewModel,
                            onEditRuleClick = onEditRuleClick,
                            isMasterServiceOn = isMasterServiceOn,
                            isLiveActive = isLiveActive,
                            multiSelectMode = isMultiSelect,
                            isSelected = rule.packageName in selectedPackages,
                            onToggleSelect = { pkg ->
                                selectedPackages = if (pkg in selectedPackages) selectedPackages - pkg else selectedPackages + pkg
                            }
                        )
                    }
                }

                // Bottom spacer (extra room when sticky batch bar is visible)
                item(key = "auto_bottom_nav_spacer") {
                    Spacer(modifier = Modifier.height(if (isMultiSelect) 84.dp else 24.dp).navigationBarsPadding())
                }
            }
        }

        // Sticky multi-select batch bar
        if (isMultiSelect) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                border = BorderStroke(0.9.dp, cs.primary.copy(alpha = 0.42f)),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${selectedPackages.size} dipilih",
                        color = cs.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            viewModel.batchSetAppRuleProfile(context, selectedPackages, "balance")
                            isMultiSelect = false
                            selectedPackages = emptySet()
                        },
                        enabled = selectedPackages.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Seimbang", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            viewModel.batchSetAppRuleProfile(context, selectedPackages, "performance")
                            isMultiSelect = false
                            selectedPackages = emptySet()
                        },
                        enabled = selectedPackages.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Performa", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * UnifiedAppAutomationCard — Backward-compatible wrapper delegating to ProfilesAutomationScreen.
 */
@Composable
fun UnifiedAppAutomationCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    onAddAppClick: () -> Unit,
    onEditRuleClick: (AppProfileRule) -> Unit,
    onOpenCharging: () -> Unit = {}
) {
    ProfilesAutomationScreen(
        uiState = uiState,
        viewModel = viewModel,
        context = context,
        onAddAppClick = onAddAppClick,
        onEditRuleClick = onEditRuleClick,
        onOpenCharging = onOpenCharging
    )
}
