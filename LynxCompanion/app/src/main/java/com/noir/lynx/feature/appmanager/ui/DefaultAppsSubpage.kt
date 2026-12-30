package com.noir.lynx.feature.appmanager.ui

import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.DefaultAppsRepository
import com.noir.lynx.feature.appmanager.model.AppLinkDomainState
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.DefaultsBackupFileSummary
import com.noir.lynx.feature.appmanager.model.DefaultsBackupPayload
import com.noir.lynx.feature.appmanager.model.DefaultsDiffStatus
import com.noir.lynx.feature.appmanager.model.DefaultsRestoreDiffItem
import com.noir.lynx.feature.appmanager.model.ExtensionCategory
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.HandlerCandidate
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

private const val FULL_PICKER_THRESHOLD = 6
private const val INLINE_SHARED_APP_CAP = 2

private enum class RoleFilter { ALL, SET, UNSET, MULTI }
private enum class ExtFilter { ALL, UNSET, MULTI, DOCS, TEXT_DEV, ARCHIVE, VIDEO, AUDIO, IMAGE, UTILITY, CUSTOM }
private enum class LinkFilter { ALL, SHARED, VERIFIED, APPROVED, UNSET, DISABLED }
private enum class PickerAppFilter { ALL, USER, SYSTEM }

/**
 * DefaultsSubpage v2 — Matches `default_apps_v2_1to1.html`.
 *
 * Key guarantees:
 * - Header, 3 segmented tabs, search bar, and filter chips stay PINNED at top.
 * - Custom extension/scheme lookup opens from a clean bottom-right `+` FAB (Extensions tab).
 * - Smooth `↑` Jump-to-Top FAB appears when scrolled down (stacked above `+` on Extensions tab).
 * - "Shared links / Tautan ganda" replaces confusing "Bentrok" copy with plain-language info,
 *   real shared-domain preview, capped inline overlap list + expand, and 1-tap Compare switching.
 * - Race-condition safe: per-tab Job cancellation + monotonic generation tokens prevent stale
 *   loads from overwriting newer state; mutations serialize cleanly with active key guards.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DefaultsSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var selectedTab by remember { mutableIntStateOf(0) }
    var roles by remember { mutableStateOf(sessionCache.roles) }
    var exts by remember { mutableStateOf(sessionCache.extensions) }
    var customExts by remember { mutableStateOf(sessionCache.customExtensions) }
    var webLinks by remember { mutableStateOf(sessionCache.webLinks) }

    var isLoadingRoles by remember { mutableStateOf(false) }
    var isLoadingExts by remember { mutableStateOf(false) }
    var isLoadingLinks by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var activeMutationKey by remember { mutableStateOf<String?>(null) }

    // Monotonic tokens & cancelable jobs prevent out-of-order race overwrites
    val rolesToken = remember { AtomicInteger(0) }
    val extsToken = remember { AtomicInteger(0) }
    val linksToken = remember { AtomicInteger(0) }
    var rolesJob by remember { mutableStateOf<Job?>(null) }
    var extsJob by remember { mutableStateOf<Job?>(null) }
    var linksJob by remember { mutableStateOf<Job?>(null) }

    // Per-tab independent scroll states (for pinned divider + Jump-to-Top FAB)
    val roleListState = rememberLazyListState()
    val extListState = rememberLazyListState()
    val linkListState = rememberLazyListState()
    val activeListState = when (selectedTab) {
        0 -> roleListState
        1 -> extListState
        else -> linkListState
    }
    val isScrolled by remember(activeListState) {
        derivedStateOf { activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 10 }
    }
    val showScrollTop by remember(activeListState) {
        derivedStateOf { activeListState.firstVisibleItemIndex >= 2 || activeListState.firstVisibleItemScrollOffset > 320 }
    }

    // Filters & search queries per tab
    var roleQuery by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf(RoleFilter.ALL) }
    var extQuery by remember { mutableStateOf("") }
    var extFilter by remember { mutableStateOf(ExtFilter.ALL) }
    var linkQuery by remember { mutableStateOf("") }
    var linkFilter by remember { mutableStateOf(LinkFilter.ALL) }

    // Sheets & overlays
    var showAddExtSheet by remember { mutableStateOf(false) }
    var customLookupInput by remember { mutableStateOf("") }
    var isResolvingCustom by remember { mutableStateOf(false) }
    var showSharedHelpSheet by remember { mutableStateOf(false) }
    var activeRole by remember { mutableStateOf<SystemRoleEntry?>(null) }
    var activeExt by remember { mutableStateOf<ExtensionHandlerEntry?>(null) }
    var activeLinkPkg by remember { mutableStateOf<String?>(null) }
    var clearDefaultConfirmPkg by remember { mutableStateOf<String?>(null) }
    var showBackupOverlay by remember { mutableStateOf(false) }
    var pendingImportPayload by remember { mutableStateOf<DefaultsBackupPayload?>(null) }
    var pendingImportLabel by remember { mutableStateOf("") }
    var backupPreviewExpanded by remember { mutableStateOf(false) }
    var savedBackups by remember { mutableStateOf<List<DefaultsBackupFileSummary>?>(null) }
    var isLoadingBackups by remember { mutableStateOf(false) }
    var backupToDelete by remember { mutableStateOf<DefaultsBackupFileSummary?>(null) }
    var restoreProgressText by remember { mutableStateOf("") }
    var restoreProgressFrac by remember { mutableStateOf<Float?>(null) }

    fun loadRoles(force: Boolean) {
        val tok = rolesToken.incrementAndGet()
        rolesJob?.cancel()
        isLoadingRoles = true
        rolesJob = scope.launch {
            try {
                val loaded = DefaultAppsRepository.loadSystemRoles(context, forceCatalogRefresh = force)
                if (tok == rolesToken.get()) {
                    roles = loaded
                    sessionCache.roles = loaded
                }
            } finally {
                if (tok == rolesToken.get()) isLoadingRoles = false
            }
        }
    }

    fun loadExts() {
        val tok = extsToken.incrementAndGet()
        extsJob?.cancel()
        isLoadingExts = true
        extsJob = scope.launch {
            try {
                val loaded = DefaultAppsRepository.loadExtensionHandlers(context)
                if (tok == extsToken.get()) {
                    exts = loaded
                    sessionCache.extensions = loaded
                }
            } finally {
                if (tok == extsToken.get()) isLoadingExts = false
            }
        }
    }

    fun loadLinks(force: Boolean) {
        val tok = linksToken.incrementAndGet()
        linksJob?.cancel()
        isLoadingLinks = true
        linksJob = scope.launch {
            try {
                val loaded = DefaultAppsRepository.loadWebAppLinks(context, forceCatalogRefresh = force)
                if (tok == linksToken.get()) {
                    webLinks = loaded
                    sessionCache.webLinks = loaded
                }
            } finally {
                if (tok == linksToken.get()) isLoadingLinks = false
            }
        }
    }

    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            0 -> if (roles == null) loadRoles(force = false)
            1 -> if (exts == null) loadExts()
            2 -> if (webLinks == null) loadLinks(force = false)
        }
    }

    val anyOverlayOpen = activeRole != null || activeExt != null || activeLinkPkg != null ||
        showBackupOverlay || showAddExtSheet || showSharedHelpSheet

    BackHandler(enabled = !anyOverlayOpen) {
        onBack()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        LynxStoragePaths.readStreamTextBounded(it, LynxStoragePaths.MAX_IMPORT_BYTES)
                    }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                Toast.makeText(
                    context,
                    amL(en, "Berkas tidak bisa dibaca atau melebihi batas 512 KB.", "Unable to read file or it exceeds 512 KB."),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val parsed = DefaultAppsRepository.parseDefaultsBackupJson(raw).getOrNull()
            if (parsed == null) {
                Toast.makeText(context, amL(en, "Format cadangan tidak sesuai.", "Unsupported backup format."), Toast.LENGTH_SHORT).show()
            } else {
                pendingImportLabel = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "cadangan.json" } ?: "cadangan.json"
                pendingImportPayload = parsed
            }
        }
    }

    val iconBatch = remember(selectedTab, roles, exts, customExts, webLinks) {
        when (selectedTab) {
            0 -> roles?.flatMap { r -> listOfNotNull(r.currentPackage) + r.candidatePackages.take(2) }.orEmpty()
            1 -> (customExts + exts.orEmpty()).mapNotNull { it.currentPackage }.take(40)
            else -> webLinks?.map { it.packageName }?.take(40).orEmpty()
        }.distinct()
    }
    LaunchedEffect(iconBatch) {
        if (iconBatch.isNotEmpty()) AppIconLoader.preload(context, iconBatch)
    }

    val activeLinkEntry = remember(activeLinkPkg, webLinks) {
        val p = activeLinkPkg ?: return@remember null
        webLinks?.firstOrNull { it.packageName == p }
    }

    val headerBg = if (isDark) cs.background else cs.surfaceContainerHigh

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── PINNED ZONE (Header + 3 Tabs + Search + Filter Chips) ────────
            Surface(
                color = headerBg,
                tonalElevation = if (isScrolled && !isDark) 1.dp else 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Aplikasi default", "Default apps"),
                        subtitle = amL(en, "Peran, ekstensi & tautan", "Roles, files & links"),
                        onBack = onBack,
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Link,
                        categoryAccent = cs.primary,
                        actions = {
                            IconButton(
                                onClick = { showBackupOverlay = true },
                                enabled = !isMutating,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = amL(en, "Cadangan", "Backup"),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DfRefreshButton(
                                isRefreshing = when (selectedTab) {
                                    0 -> isLoadingRoles
                                    1 -> isLoadingExts
                                    else -> isLoadingLinks
                                },
                                enabled = !isMutating,
                                contentDescription = amL(en, "Segarkan", "Refresh"),
                                onClick = {
                                    when (selectedTab) {
                                        0 -> loadRoles(force = true)
                                        1 -> loadExts()
                                        else -> loadLinks(force = true)
                                    }
                                }
                            )
                        }
                    )
                    LynxIndeterminateStrip(
                        visible = isMutating || isResolvingCustom ||
                            (selectedTab == 0 && isLoadingRoles && roles != null) ||
                            (selectedTab == 1 && isLoadingExts && exts != null) ||
                            (selectedTab == 2 && isLoadingLinks && webLinks != null)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DfSegmentedTabs(
                            labels = listOf(
                                amL(en, "Peran sistem", "System roles"),
                                amL(en, "Ekstensi", "Files"),
                                amL(en, "Tautan web", "Web links")
                            ),
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it }
                        )

                        when (selectedTab) {
                            0 -> {
                                DfSearchBar(
                                    value = roleQuery,
                                    onValueChange = { roleQuery = it },
                                    placeholder = amL(en, "Cari peran atau aplikasi…", "Search role or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                                DfChipStrip(
                                    items = listOf(
                                        RoleFilter.ALL to amL(en, "Semua", "All"),
                                        RoleFilter.SET to amL(en, "Diatur", "Set"),
                                        RoleFilter.UNSET to amL(en, "Belum diatur", "Unset"),
                                        RoleFilter.MULTI to amL(en, "Multi-opsi", "Multiple")
                                    ),
                                    selected = roleFilter,
                                    onSelect = { roleFilter = it }
                                )
                            }
                            1 -> {
                                DfSearchBar(
                                    value = extQuery,
                                    onValueChange = { extQuery = it },
                                    placeholder = amL(en, "Cari ekstensi, tipe, atau aplikasi…", "Search extension, type, or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                                DfChipStrip(
                                    items = buildList {
                                        add(ExtFilter.ALL to amL(en, "Semua", "All"))
                                        if (customExts.isNotEmpty()) {
                                            add(ExtFilter.CUSTOM to amL(en, "Kustom (${customExts.size})", "Custom (${customExts.size})"))
                                        }
                                        add(ExtFilter.UNSET to amL(en, "Belum diatur", "Unset"))
                                        add(ExtFilter.MULTI to amL(en, "Multi-opsi", "Multiple"))
                                        add(ExtFilter.DOCS to amL(en, "Dokumen", "Docs"))
                                        add(ExtFilter.TEXT_DEV to amL(en, "Teks & kode", "Text & code"))
                                        add(ExtFilter.ARCHIVE to amL(en, "Arsip", "Archives"))
                                        add(ExtFilter.VIDEO to amL(en, "Video", "Video"))
                                        add(ExtFilter.AUDIO to amL(en, "Audio", "Audio"))
                                        add(ExtFilter.IMAGE to amL(en, "Gambar", "Images"))
                                        add(ExtFilter.UTILITY to amL(en, "Utilitas", "Utilities"))
                                    },
                                    selected = extFilter,
                                    onSelect = { extFilter = it }
                                )
                            }
                            else -> {
                                DfSearchBar(
                                    value = linkQuery,
                                    onValueChange = { linkQuery = it },
                                    placeholder = amL(en, "Cari domain atau aplikasi…", "Search domain or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                                DfChipStrip(
                                    items = listOf(
                                        LinkFilter.ALL to amL(en, "Semua", "All"),
                                        LinkFilter.SHARED to amL(en, "Tautan ganda", "Shared links"),
                                        LinkFilter.VERIFIED to amL(en, "Terverifikasi", "Verified"),
                                        LinkFilter.APPROVED to amL(en, "Dipilih", "Selected"),
                                        LinkFilter.UNSET to amL(en, "Belum aktif", "Unset"),
                                        LinkFilter.DISABLED to amL(en, "Nonaktif", "Disabled")
                                    ),
                                    selected = linkFilter,
                                    onSelect = { linkFilter = it }
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = if (isScrolled) cs.outlineVariant.copy(alpha = 0.45f) else Color.Transparent,
                        thickness = 0.6.dp
                    )
                }
            }

            // ── SCROLLABLE PAGER CONTENT ─────────────────────────────────────
            LynxTabPager(
                pageCount = 3,
                selectedPage = selectedTab,
                onPageSelected = { selectedTab = it },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val pullEnabled = !anyOverlayOpen && !isMutating
                when (page) {
                    // ── TAB 0: PERAN SISTEM ──────────────────────────────────
                    0 -> {
                        val showSkel = rememberDfDelayedLoading(isLoadingRoles, roles == null)
                        LynxPullToRefreshBox(
                            isRefreshing = isLoadingRoles && roles != null,
                            onRefresh = { loadRoles(force = true) },
                            enabled = pullEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val list = roles
                            val q = roleQuery.trim().lowercase(Locale.ROOT)
                            val filtered = remember(list, q, roleFilter) {
                                list.orEmpty().filter { r ->
                                    val label = if (en) r.labelEn else r.labelId
                                    val curLabel = r.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }.orEmpty()
                                    val matchQ = q.isEmpty() ||
                                        label.lowercase(Locale.ROOT).contains(q) ||
                                        curLabel.lowercase(Locale.ROOT).contains(q) ||
                                        (r.currentPackage?.lowercase(Locale.ROOT)?.contains(q) == true)
                                    val matchF = when (roleFilter) {
                                        RoleFilter.ALL -> true
                                        RoleFilter.SET -> r.currentPackage != null
                                        RoleFilter.UNSET -> r.currentPackage == null
                                        RoleFilter.MULTI -> r.candidates.size > 1
                                    }
                                    matchQ && matchF
                                }
                            }

                            LazyColumn(
                                state = roleListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (list == null) {
                                    if (showSkel) {
                                        item(key = "roles_skel") {
                                            DfLoadingBlock(amL(en, "Memuat peran sistem…", "Loading system roles…"))
                                        }
                                    }
                                } else if (filtered.isEmpty()) {
                                    item(key = "roles_empty") {
                                        DfEmptyBox(amL(en, "Tidak ada peran yang cocok.", "No matching roles."))
                                    }
                                } else {
                                    item(key = "roles_card") {
                                        SettingsGroupCard {
                                            filtered.forEachIndexed { idx, role ->
                                                if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                                val curLabel = role.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }
                                                val optCount = role.candidates.size.coerceAtLeast(role.candidatePackages.size)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 62.dp)
                                                        .clickable(enabled = role.isSupported && !isMutating, role = Role.Button) {
                                                            activeRole = role
                                                        }
                                                        .padding(horizontal = 15.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                                                ) {
                                                    DfAppAvatar(packageName = role.currentPackage.orEmpty(), size = 34.dp)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = if (en) role.labelEn else role.labelId,
                                                                color = cs.onSurface,
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            if (role.supportsDirectSet) {
                                                                DfPill(amL(en, "Langsung", "Direct"), DfTone.OK)
                                                            }
                                                        }
                                                        Text(
                                                            text = curLabel ?: amL(en, "Selalu tanyakan", "Always ask"),
                                                            color = if (curLabel == null) sem.warn else cs.onSurfaceVariant,
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = if (optCount > 1) amL(en, "$optCount opsi", "$optCount options") else amL(en, "Tunggal", "Only 1"),
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 11.4.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1
                                                    )
                                                    Icon(
                                                        Icons.Rounded.ChevronRight,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    item(key = "roles_note") {
                                        DfBanner(
                                            text = amL(
                                                en,
                                                "Peran berlabel Langsung bisa diubah dari sini tanpa menghapus data aplikasi. Kategori lain dibuka lewat setelan bawaan Android.",
                                                "Roles marked Direct can be changed here without clearing app data. Other categories open Android's default app settings."
                                            ),
                                            tone = DfTone.NEUTRAL,
                                            icon = Icons.Rounded.Info,
                                            actionLabel = amL(en, "Setelan sistem", "System settings"),
                                            onAction = { DefaultAppsRepository.openSystemDefaultSettings(context) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── TAB 1: EKSTENSI & SKEMA (HARIAN + EKSPERT) ───────────
                    1 -> {
                        val showSkel = rememberDfDelayedLoading(isLoadingExts, exts == null)
                        LynxPullToRefreshBox(
                            isRefreshing = isLoadingExts && exts != null,
                            onRefresh = { loadExts() },
                            enabled = pullEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val combined = remember(customExts, exts) { customExts + exts.orEmpty() }
                            val q = extQuery.trim().lowercase(Locale.ROOT)
                            val filtered = remember(combined, q, extFilter) {
                                combined.filter { e ->
                                    val curLabel = e.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }.orEmpty()
                                    val matchQ = q.isEmpty() ||
                                        e.displayExt.lowercase(Locale.ROOT).contains(q) ||
                                        e.labelId.lowercase(Locale.ROOT).contains(q) ||
                                        e.labelEn.lowercase(Locale.ROOT).contains(q) ||
                                        e.mimeOrScheme.lowercase(Locale.ROOT).contains(q) ||
                                        curLabel.lowercase(Locale.ROOT).contains(q)
                                    val matchF = when (extFilter) {
                                        ExtFilter.ALL -> true
                                        ExtFilter.UNSET -> e.currentPackage == null
                                        ExtFilter.MULTI -> e.totalOptions > 1
                                        ExtFilter.DOCS -> e.category == ExtensionCategory.DOCS
                                        ExtFilter.TEXT_DEV -> e.category == ExtensionCategory.TEXT_DEV
                                        ExtFilter.ARCHIVE -> e.category == ExtensionCategory.ARCHIVE
                                        ExtFilter.VIDEO -> e.category == ExtensionCategory.VIDEO
                                        ExtFilter.AUDIO -> e.category == ExtensionCategory.AUDIO
                                        ExtFilter.IMAGE -> e.category == ExtensionCategory.IMAGE
                                        ExtFilter.UTILITY -> e.category == ExtensionCategory.UTILITY
                                        ExtFilter.CUSTOM -> e.category == ExtensionCategory.CUSTOM
                                    }
                                    matchQ && matchF
                                }
                            }
                            val grouped = remember(filtered) { filtered.groupBy { it.category } }

                            LazyColumn(
                                state = extListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 128.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (exts == null) {
                                    if (showSkel) {
                                        item(key = "exts_skel") {
                                            DfLoadingBlock(amL(en, "Memindai handler ekstensi…", "Scanning file handlers…"))
                                        }
                                    }
                                } else if (filtered.isEmpty()) {
                                    item(key = "exts_empty") {
                                        DfEmptyBox(
                                            amL(
                                                en,
                                                "Tidak ada ekstensi yang cocok. Ketuk tombol + di kanan bawah untuk memeriksa ekstensi kustom.",
                                                "No matching extensions. Tap + at bottom-right to check a custom extension."
                                            )
                                        )
                                    }
                                } else {
                                    val orderedCats = listOf(
                                        ExtensionCategory.CUSTOM,
                                        ExtensionCategory.DOCS,
                                        ExtensionCategory.TEXT_DEV,
                                        ExtensionCategory.ARCHIVE,
                                        ExtensionCategory.VIDEO,
                                        ExtensionCategory.AUDIO,
                                        ExtensionCategory.IMAGE,
                                        ExtensionCategory.UTILITY
                                    )
                                    orderedCats.forEach { cat ->
                                        val catItems = grouped[cat] ?: return@forEach
                                        item(key = "ext_hdr_${cat.name}") {
                                            SettingsGroupLabel(
                                                text = "${if (en) cat.labelEn else cat.labelId} (${catItems.size})",
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                        }
                                        item(key = "ext_grp_${cat.name}") {
                                            SettingsGroupCard {
                                                catItems.forEachIndexed { idx, ext ->
                                                    if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                                    val appLabel = ext.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }
                                                    val opts = ext.totalOptions
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .defaultMinSize(minHeight = 60.dp)
                                                            .clickable(role = Role.Button) { activeExt = ext }
                                                            .padding(horizontal = 15.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                                                    ) {
                                                        if (ext.currentPackage != null) {
                                                            DfAppAvatar(packageName = ext.currentPackage, size = 34.dp)
                                                        } else {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(34.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(settingsControlTrackColor()),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                                                    contentDescription = null,
                                                                    tint = cs.onSurfaceVariant,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = ext.displayExt,
                                                                    color = cs.onSurface,
                                                                    fontSize = 13.6.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    fontFamily = FontFamily.Monospace,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f, fill = false)
                                                                )
                                                                if (ext.isCustom) {
                                                                    DfPill(amL(en, "Kustom", "Custom"), DfTone.PRIMARY)
                                                                }
                                                            }
                                                            Text(
                                                                text = buildString {
                                                                    append(
                                                                        appLabel ?: if (opts == 0) amL(en, "Tidak ada aplikasi", "No app found")
                                                                        else amL(en, "Selalu tanyakan", "Always ask")
                                                                    )
                                                                    val desc = if (en) ext.labelEn else ext.labelId
                                                                    if (desc.isNotBlank()) append(" · $desc")
                                                                },
                                                                color = if (appLabel == null && opts > 0) sem.warn else cs.onSurfaceVariant,
                                                                fontSize = 11.5.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        Text(
                                                            text = if (opts == 0) "—" else amL(en, "$opts app", "$opts apps"),
                                                            color = cs.onSurfaceVariant,
                                                            fontSize = 11.2.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1
                                                        )
                                                        Icon(
                                                            Icons.Rounded.ChevronRight,
                                                            contentDescription = null,
                                                            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                            modifier = Modifier.size(18.dp)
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

                    // ── TAB 2: TAUTAN WEB (TAUTAN GANDA RAMAH PENGGUNA) ──────
                    else -> {
                        val showSkel = rememberDfDelayedLoading(isLoadingLinks, webLinks == null)
                        LynxPullToRefreshBox(
                            isRefreshing = isLoadingLinks && webLinks != null,
                            onRefresh = { loadLinks(force = true) },
                            enabled = pullEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val list = webLinks
                            val q = linkQuery.trim().lowercase(Locale.ROOT)
                            val filtered = remember(list, q, linkFilter) {
                                list.orEmpty().filter { app ->
                                    val matchQ = q.isEmpty() ||
                                        app.label.lowercase(Locale.ROOT).contains(q) ||
                                        app.packageName.lowercase(Locale.ROOT).contains(q) ||
                                        app.domains.any { it.domain.contains(q) }
                                    val matchF = when (linkFilter) {
                                        LinkFilter.ALL -> true
                                        LinkFilter.SHARED -> app.hasAnyConflict
                                        LinkFilter.VERIFIED -> app.verifiedCount > 0
                                        LinkFilter.APPROVED -> app.approvedCount > 0
                                        LinkFilter.UNSET -> app.unsetCount > 0
                                        LinkFilter.DISABLED -> !app.isAllowed
                                    }
                                    matchQ && matchF
                                }
                            }

                            val totalVerified = remember(list) { list.orEmpty().sumOf { it.verifiedCount } }
                            val totalShared = remember(list) { list.orEmpty().count { it.hasAnyConflict } }

                            LazyColumn(
                                state = linkListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (list != null && list.firstOrNull()?.isLegacyMode != true) {
                                    item(key = "links_summary") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            DfMetricTile(
                                                label = amL(en, "Aplikasi", "Apps"),
                                                value = list.size.toString(),
                                                tone = DfTone.NEUTRAL,
                                                modifier = Modifier.weight(1f)
                                            )
                                            DfMetricTile(
                                                label = amL(en, "Terverifikasi", "Verified"),
                                                value = totalVerified.toString(),
                                                tone = DfTone.OK,
                                                modifier = Modifier.weight(1f)
                                            )
                                            DfMetricTile(
                                                label = amL(en, "Tautan ganda", "Shared"),
                                                value = totalShared.toString(),
                                                tone = if (totalShared > 0) DfTone.WARN else DfTone.NEUTRAL,
                                                showHelp = totalShared > 0,
                                                onClick = if (totalShared > 0) { { showSharedHelpSheet = true } } else null,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    if (totalShared > 0) {
                                        item(key = "links_shared_banner") {
                                            DfBanner(
                                                title = amL(en, "Apa arti Tautan ganda?", "What are Shared links?"),
                                                text = amL(
                                                    en,
                                                    "Dua aplikasi atau lebih sama-sama mendaftarkan alamat situs yang sama (hal wajar). Ketuk aplikasi untuk memilih siapa yang membukanya.",
                                                    "Two or more apps claim the same website address (normal). Tap an app to decide which one opens it."
                                                ),
                                                tone = DfTone.WARN,
                                                icon = Icons.Rounded.Info,
                                                actionLabel = amL(en, "Detail", "Learn more"),
                                                onAction = { showSharedHelpSheet = true }
                                            )
                                        }
                                    }
                                } else if (!isAndroid12Plus) {
                                    item(key = "links_legacy_banner") {
                                        DfBanner(
                                            text = amL(
                                                en,
                                                "Perangkat ini menjalankan Android versi lama. Ketuk aplikasi untuk membuka pengaturan tautan bawaan sistem.",
                                                "This device runs an older Android version. Tap an app to open its system link settings."
                                            ),
                                            tone = DfTone.NEUTRAL,
                                            icon = Icons.Rounded.Info
                                        )
                                    }
                                }

                                if (list == null) {
                                    if (showSkel) {
                                        item(key = "links_skel") {
                                            DfLoadingBlock(amL(en, "Memindai tautan web & domain…", "Scanning web links & domains…"))
                                        }
                                    }
                                } else if (filtered.isEmpty()) {
                                    item(key = "links_empty") {
                                        DfEmptyBox(amL(en, "Tidak ada tautan atau aplikasi yang cocok.", "No matching web links or apps."))
                                    }
                                } else {
                                    item(key = "links_card") {
                                        SettingsGroupCard {
                                            filtered.forEachIndexed { idx, app ->
                                                if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                                // Show actual shared domain first (capped cleanly so many apps never overflow)
                                                val sharedDom = remember(app.domains) {
                                                    app.domains.firstOrNull { it.hasConflict }
                                                }
                                                val previewText = when {
                                                    app.isLegacyMode -> app.packageName
                                                    sharedDom != null -> {
                                                        val firstOther = LynxAppCatalog.getLabel(context, sharedDom.conflictPackages.first())
                                                        val extra = sharedDom.conflictPackages.size - 1
                                                        val suffix = if (extra > 0) " (+$extra)" else ""
                                                        amL(
                                                            en,
                                                            "${sharedDom.domain} · juga $firstOther$suffix",
                                                            "${sharedDom.domain} · also $firstOther$suffix"
                                                        )
                                                    }
                                                    app.domains.isNotEmpty() -> {
                                                        val first = app.domains.first().domain
                                                        val extra = app.domains.size - 1
                                                        if (extra > 0) "$first +$extra" else first
                                                    }
                                                    else -> app.packageName
                                                }
                                                val badge = when {
                                                    !app.isAllowed -> amL(en, "Mati", "Off") to DfTone.NEUTRAL
                                                    app.hasAnyConflict -> amL(en, "${app.conflictCount} ganda", "${app.conflictCount} shared") to DfTone.WARN
                                                    app.verifiedCount > 0 -> amL(en, "${app.verifiedCount} sah", "${app.verifiedCount} verified") to DfTone.OK
                                                    app.approvedCount > 0 -> amL(en, "${app.approvedCount} aktif", "${app.approvedCount} active") to DfTone.PRIMARY
                                                    app.isLegacyMode -> amL(en, "Sistem", "System") to DfTone.NEUTRAL
                                                    else -> amL(en, "${app.domains.size} domain", "${app.domains.size} domains") to DfTone.NEUTRAL
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 62.dp)
                                                        .clickable(role = Role.Button) {
                                                            if (app.isLegacyMode) {
                                                                DefaultAppsRepository.openSystemDefaultSettings(context, app.packageName)
                                                            } else {
                                                                activeLinkPkg = app.packageName
                                                            }
                                                        }
                                                        .padding(horizontal = 15.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                                                ) {
                                                    DfAppAvatar(packageName = app.packageName, size = 34.dp)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = app.label,
                                                            color = cs.onSurface,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = previewText,
                                                            color = cs.onSurfaceVariant,
                                                            fontSize = 11.4.sp,
                                                            fontFamily = if (sharedDom == null && (app.domains.isNotEmpty() || app.isLegacyMode)) FontFamily.Monospace else FontFamily.Default,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    DfPill(badge.first, badge.second)
                                                    Icon(
                                                        Icons.Rounded.ChevronRight,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(18.dp)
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

        // ── BOTTOM-RIGHT FAB STACK (Jump-to-Top ↑ above + Extension FAB) ─────
        if (!anyOverlayOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = showScrollTop,
                    enter = fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.82f),
                    exit = fadeOut(tween(140)) + scaleOut(tween(150), targetScale = 0.82f)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { activeListState.animateScrollToItem(0) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = if (isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest,
                        contentColor = cs.onSurface,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = amL(en, "Ke atas", "Scroll to top"),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = selectedTab == 1,
                    enter = fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.86f),
                    exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.86f)
                ) {
                    FloatingActionButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showAddExtSheet = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = cs.primaryContainer,
                        contentColor = cs.onPrimaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = amL(en, "Cek ekstensi atau skema", "Check extension or scheme"),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }

    // ── Bottom Sheet: + Cek Ekstensi / Skema Kustom ──────────────────────────
    if (showAddExtSheet) {
        LynxModalBottomSheet(
            title = amL(en, "Cek ekstensi atau skema", "Check extension or scheme"),
            subtitle = amL(en, "Tambahan sementara ke daftar", "Adds to session list"),
            onDismiss = { if (!isResolvingCustom) showAddExtSheet = false }
        ) {
            val examples = listOf(".gpx", ".toml", ".cbz", ".iso", "tg:", "otpauth:")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = amL(
                                en,
                                "Ketik ekstensi berkas (mis. .gpx, .toml, .cbz) atau skema tautan (mis. tg:, otpauth:) untuk mengecek aplikasi mana saja yang bisa membukanya.",
                                "Type a file extension (e.g. .gpx, .toml, .cbz) or link scheme (e.g. tg:, otpauth:) to see which apps can open it."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp
                        )
                        DfSearchBar(
                            value = customLookupInput,
                            onValueChange = { customLookupInput = it },
                            placeholder = amL(en, "Contoh: .gpx atau tg:", "Example: .gpx or tg:"),
                            clearDesc = amL(en, "Hapus", "Clear"),
                            showSearchIcon = false,
                            useTrackColor = true
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            examples.forEach { ex ->
                                Surface(
                                    onClick = { customLookupInput = ex },
                                    shape = RoundedCornerShape(9.dp),
                                    color = settingsControlTrackColor(),
                                    border = BorderStroke(0.8.dp, cs.outlineVariant.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = ex,
                                        color = cs.onSurface,
                                        fontSize = 11.4.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { showAddExtSheet = false },
                        enabled = !isResolvingCustom,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Batal", "Cancel")) }
                    Button(
                        onClick = {
                            val raw = customLookupInput.trim()
                            if (raw.isEmpty() || isResolvingCustom) return@Button
                            isResolvingCustom = true
                            scope.launch {
                                try {
                                    val resolved = DefaultAppsRepository.resolveCustomExtensionOrScheme(context, raw)
                                    if (resolved == null) {
                                        Toast.makeText(
                                            context,
                                            amL(en, "Masukkan ekstensi atau skema yang valid.", "Enter a valid extension or scheme."),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val updated = listOf(resolved) + customExts.filterNot { it.id == resolved.id }
                                        customExts = updated
                                        sessionCache.customExtensions = updated
                                        customLookupInput = ""
                                        showAddExtSheet = false
                                        extFilter = ExtFilter.ALL
                                        activeExt = resolved
                                    }
                                } finally {
                                    isResolvingCustom = false
                                }
                            }
                        },
                        enabled = customLookupInput.isNotBlank() && !isResolvingCustom,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Search, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Periksa", "Check"), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // ── Bottom Sheet: Apa itu Tautan ganda? ──────────────────────────────────
    if (showSharedHelpSheet) {
        LynxModalBottomSheet(
            title = amL(en, "Apa itu Tautan ganda?", "What are Shared links?"),
            subtitle = amL(en, "Penjelasan singkat", "Quick guide"),
            onDismiss = { showSharedHelpSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = amL(en, "Bukan kerusakan sistem", "Not an error or bug"),
                                color = cs.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = amL(
                                    en,
                                    "Tautan ganda berarti dua aplikasi atau lebih sama-sama mendukung alamat web yang sama — misalnya beberapa aplikasi catatan, kalkulator, atau layanan kantor.",
                                    "Shared links simply means two or more apps support the same website address — for example multiple calculator, map, or document apps."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                lineHeight = 16.5.sp
                            )
                        }
                        SettingsInsetDivider(fullWidth = true)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = amL(en, "Apa yang sebaiknya dilakukan?", "What should you do?"),
                                color = cs.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = amL(
                                    en,
                                    "• Bila tautan sudah terbuka di aplikasi yang tepat, biarkan saja.\n• Bila salah membuka aplikasi lain, ketuk aplikasi yang Anda mau lalu aktifkan alamat tersebut (atau ketuk Bandingkan untuk melihat aplikasi pasangannya).",
                                    "• If links already open in the right app, leave it as is.\n• If they open in the wrong app, open your preferred app and enable that address (or tap Compare to switch to the other app)."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
                Button(
                    onClick = { showSharedHelpSheet = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(amL(en, "Mengerti", "Got it")) }
            }
        }
    }

    // ── Smart Picker: System Role ────────────────────────────────────────────
    activeRole?.let { role ->
        val candidates = role.candidates
        val useOverlay = candidates.size >= FULL_PICKER_THRESHOLD
        val title = if (en) role.labelEn else role.labelId
        val subtitle = if (role.supportsDirectSet) {
            amL(en, "Perubahan diterapkan langsung", "Applied immediately")
        } else {
            amL(en, "Diatur lewat setelan sistem", "Configured in system settings")
        }

        val onPickCandidate: (HandlerCandidate) -> Unit = { cand ->
            if (!isMutating) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (role.supportsDirectSet) {
                    isMutating = true
                    activeMutationKey = "role|${role.id}"
                    scope.launch {
                        try {
                            val res = DefaultAppsRepository.setSystemRole(role, cand)
                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                            activeRole = null
                            if (res.ok) loadRoles(force = false)
                            else DefaultAppsRepository.openSystemDefaultSettings(context, cand.packageName)
                        } finally {
                            isMutating = false
                            activeMutationKey = null
                        }
                    }
                } else {
                    activeRole = null
                    DefaultAppsRepository.openSystemDefaultSettings(context, cand.packageName)
                }
            }
        }

        if (useOverlay) {
            SmartCandidatePickerOverlay(
                title = title,
                subtitle = subtitle,
                candidates = candidates,
                currentPackage = role.currentPackage,
                en = en,
                isBusy = isMutating,
                showSystemFallbackBtn = !role.supportsDirectSet,
                onDismiss = { activeRole = null },
                onPick = onPickCandidate,
                onOpenSystemSettings = {
                    activeRole = null
                    DefaultAppsRepository.openSystemDefaultSettings(context, role.currentPackage)
                }
            )
        } else {
            LynxModalBottomSheet(
                title = title,
                subtitle = subtitle,
                onDismiss = { activeRole = null }
            ) {
                SmartCandidateSheetBody(
                    candidates = candidates,
                    currentPackage = role.currentPackage,
                    en = en,
                    isBusy = isMutating,
                    showSystemFallbackBtn = !role.supportsDirectSet,
                    onPick = onPickCandidate,
                    onOpenSystemSettings = {
                        activeRole = null
                        DefaultAppsRepository.openSystemDefaultSettings(context, role.currentPackage)
                    },
                    onDismiss = { activeRole = null }
                )
            }
        }
    }

    // ── Smart Picker: Extension / URI Scheme ─────────────────────────────────
    activeExt?.let { ext ->
        val candidates = ext.candidates
        val useOverlay = candidates.size >= FULL_PICKER_THRESHOLD
        val subtitle = buildString {
            val lbl = if (en) ext.labelEn else ext.labelId
            if (lbl.isNotBlank()) append(lbl)
            if (ext.mimeOrScheme.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(ext.mimeOrScheme)
            }
        }

        val onPickExtCandidate: (HandlerCandidate) -> Unit = { cand ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            activeExt = null
            DefaultAppsRepository.openSystemDefaultSettings(context, cand.packageName)
            Toast.makeText(
                context,
                amL(en, "Atur pilihan default di halaman aplikasi sistem.", "Set the default inside system app settings."),
                Toast.LENGTH_SHORT
            ).show()
        }

        val onTestExt = {
            if (!DefaultAppsRepository.launchTestChooser(context, ext)) {
                Toast.makeText(context, amL(en, "Tidak ada aplikasi untuk menguji tipe ini.", "No app can test this format."), Toast.LENGTH_SHORT).show()
            }
        }

        if (useOverlay) {
            SmartCandidatePickerOverlay(
                title = ext.displayExt,
                subtitle = subtitle,
                candidates = candidates,
                currentPackage = ext.currentPackage,
                en = en,
                isBusy = isMutating,
                showSystemFallbackBtn = true,
                infoBanner = amL(
                    en,
                    "Android mengelola default jenis berkas di halaman Buka secara default milik masing-masing aplikasi.",
                    "Android manages file-type defaults inside each app's Open by default settings."
                ),
                onTestOpen = if (ext.totalOptions > 0) onTestExt else null,
                onClearDefaultsPkg = ext.currentPackage?.let { pkg -> { clearDefaultConfirmPkg = pkg } },
                onDismiss = { activeExt = null },
                onPick = onPickExtCandidate,
                onOpenSystemSettings = {
                    val pkg = ext.currentPackage
                    activeExt = null
                    DefaultAppsRepository.openSystemDefaultSettings(context, pkg)
                }
            )
        } else {
            LynxModalBottomSheet(
                title = ext.displayExt,
                subtitle = subtitle,
                onDismiss = { activeExt = null }
            ) {
                SmartCandidateSheetBody(
                    candidates = candidates,
                    currentPackage = ext.currentPackage,
                    en = en,
                    isBusy = isMutating,
                    showSystemFallbackBtn = true,
                    infoBanner = amL(
                        en,
                        "Default berkas dikelola di halaman aplikasi sistem Android.",
                        "File defaults are managed in Android app settings."
                    ),
                    onTestOpen = if (ext.totalOptions > 0) onTestExt else null,
                    onClearDefaultsPkg = ext.currentPackage?.let { pkg -> { clearDefaultConfirmPkg = pkg } },
                    onPick = onPickExtCandidate,
                    onOpenSystemSettings = {
                        val pkg = ext.currentPackage
                        activeExt = null
                        DefaultAppsRepository.openSystemDefaultSettings(context, pkg)
                    },
                    onDismiss = { activeExt = null }
                )
            }
        }
    }

    // ── Full-Screen Overlay: Per-App Web Links & Shared Domain Compare ───────
    activeLinkEntry?.let { app ->
        AppLinkDetailOverlay(
            app = app,
            en = en,
            isBusy = isMutating,
            activeMutationKey = activeMutationKey,
            onDismiss = { activeLinkPkg = null },
            onCompareApp = { otherPkg ->
                if (webLinks?.any { it.packageName == otherPkg } == true) {
                    activeLinkPkg = otherPkg
                } else {
                    DefaultAppsRepository.openSystemDefaultSettings(context, otherPkg)
                }
            },
            onToggleAllowed = { allowed ->
                if (isMutating) return@AppLinkDetailOverlay
                isMutating = true
                activeMutationKey = "${app.packageName}|allow"
                scope.launch {
                    try {
                        val res = DefaultAppsRepository.setAppLinksAllowed(app.packageName, allowed)
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                        if (res.ok) loadLinks(force = false)
                    } finally {
                        isMutating = false
                        activeMutationKey = null
                    }
                }
            },
            onToggleDomain = { domain, selected ->
                if (isMutating) return@AppLinkDetailOverlay
                isMutating = true
                activeMutationKey = "${app.packageName}|$domain"
                scope.launch {
                    try {
                        val res = DefaultAppsRepository.setDomainUserSelection(app.packageName, domain, selected)
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                        if (res.ok) loadLinks(force = false)
                    } finally {
                        isMutating = false
                        activeMutationKey = null
                    }
                }
            },
            onReverify = {
                if (isMutating) return@AppLinkDetailOverlay
                isMutating = true
                activeMutationKey = "${app.packageName}|verify"
                scope.launch {
                    try {
                        val res = DefaultAppsRepository.reverifyAppLinks(app.packageName)
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                        if (res.ok) {
                            delay(600L)
                            loadLinks(force = false)
                        }
                    } finally {
                        isMutating = false
                        activeMutationKey = null
                    }
                }
            },
            onResetDomains = {
                if (isMutating) return@AppLinkDetailOverlay
                isMutating = true
                activeMutationKey = "${app.packageName}|reset"
                scope.launch {
                    try {
                        val res = DefaultAppsRepository.resetAppLinksForPackage(app.packageName)
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                        if (res.ok) loadLinks(force = false)
                    } finally {
                        isMutating = false
                        activeMutationKey = null
                    }
                }
            },
            onOpenSystemSettings = {
                DefaultAppsRepository.openSystemDefaultSettings(context, app.packageName)
            }
        )
    }

    // ── Full-Screen Overlay: Backup & Restore Defaults (calm 3-block layout in /sdcard/Lynx/defaults/) ─
    if (showBackupOverlay) {
        LaunchedEffect(showBackupOverlay) {
            if (roles == null && !isLoadingRoles) loadRoles(force = false)
            if (webLinks == null && !isLoadingLinks) loadLinks(force = false)
            isLoadingBackups = true
            savedBackups = try {
                DefaultAppsRepository.listDefaultsBackups()
            } finally {
                isLoadingBackups = false
            }
        }

        val activeRoles = roles?.filter { it.roleName != null && it.currentPackage != null }.orEmpty()
        val activeLinks = webLinks?.filter { !it.isAllowed || it.domains.any { d -> d.isUserSelected } }.orEmpty()
        val stillLoadingRoles = roles == null || isLoadingRoles
        val stillLoadingLinks = webLinks == null || isLoadingLinks
        val stillLoadingAny = stillLoadingRoles || stillLoadingLinks

        val backupIconPkgs = remember(activeRoles, activeLinks) {
            (activeRoles.mapNotNull { it.currentPackage } + activeLinks.map { it.packageName }).distinct().take(40)
        }
        LaunchedEffect(backupIconPkgs) {
            if (backupIconPkgs.isNotEmpty()) AppIconLoader.preload(context, backupIconPkgs)
        }

        val roleSummary = if (stillLoadingRoles) {
            amL(en, "Memuat peran…", "Loading roles…")
        } else {
            amL(en, "${activeRoles.size} peran sistem", "${activeRoles.size} system roles")
        }
        val linkSummary = if (stillLoadingLinks) {
            amL(en, "memuat tautan…", "loading links…")
        } else {
            amL(en, "${activeLinks.size} aturan tautan", "${activeLinks.size} link rules")
        }

        LynxFullScreenOverlay(
            title = amL(en, "Cadangan aplikasi default", "Default apps backup"),
            subtitle = "/sdcard/Lynx/defaults/",
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) showBackupOverlay = false },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Impor", "Import"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (isMutating || stillLoadingAny) return@Button
                            isMutating = true
                            restoreProgressFrac = null
                            restoreProgressText = amL(en, "Menyimpan cadangan…", "Saving backup…")
                            scope.launch {
                                try {
                                    val curRoles = roles ?: DefaultAppsRepository.loadSystemRoles(context)
                                    val curLinks = webLinks ?: DefaultAppsRepository.loadWebAppLinks(context)
                                    val res = DefaultAppsRepository.exportDefaultsBackupToDownloads(context, curRoles, curLinks)
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_LONG).show()
                                    savedBackups = DefaultAppsRepository.listDefaultsBackups()
                                } finally {
                                    isMutating = false
                                    restoreProgressText = ""
                                    restoreProgressFrac = null
                                }
                            }
                        },
                        enabled = !isMutating && !stillLoadingAny,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Simpan cadangan", "Save backup"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 1. Compact summary card with expandable preview (no fake 0 while loading!)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                    border = if (isDark) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LynxIndeterminateStrip(visible = stillLoadingAny && !isMutating, color = cs.primary, height = 2.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { backupPreviewExpanded = !backupPreviewExpanded }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$roleSummary · $linkSummary",
                                    color = cs.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = amL(
                                        en,
                                        "Ketuk untuk ${if (backupPreviewExpanded) "ringkas" else "lihat isi cadangan"}",
                                        "Tap to ${if (backupPreviewExpanded) "collapse" else "preview backup contents"}"
                                    ),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            Icon(
                                imageVector = if (backupPreviewExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(visible = backupPreviewExpanded) {
                            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                SettingsInsetDivider(fullWidth = true)
                                if (stillLoadingAny) {
                                    Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        LynxSkeletonList(rowCount = 3, showIcon = true)
                                    }
                                } else {
                                    activeRoles.forEachIndexed { idx, r ->
                                        val pkg = r.currentPackage ?: return@forEachIndexed
                                        val lbl = LynxAppCatalog.getLabel(context, pkg)
                                        if (idx > 0) SettingsInsetDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AppIconImage(pkg, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
                                            Column(Modifier.weight(1f)) {
                                                Text(if (en) r.labelEn else r.labelId, color = cs.onSurface, fontSize = 12.6.sp, fontWeight = FontWeight.Medium)
                                                Text(lbl, color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(amL(en, "Peran", "Role"), color = cs.primary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (activeLinks.isNotEmpty()) {
                                        SettingsInsetDivider(fullWidth = true)
                                        activeLinks.forEachIndexed { idx, lk ->
                                            val selCount = lk.domains.count { it.isUserSelected }
                                            if (idx > 0) SettingsInsetDivider()
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                AppIconImage(lk.packageName, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
                                                Column(Modifier.weight(1f)) {
                                                    Text(lk.label, color = cs.onSurface, fontSize = 12.6.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        if (!lk.isAllowed) amL(en, "Tautan web dinonaktifkan", "Web links disabled")
                                                        else amL(en, "$selCount domain dipilih manual", "$selCount domains selected"),
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 11.2.sp
                                                    )
                                                }
                                                Text(amL(en, "Tautan", "Link"), color = sem.safe, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    } else {
                                        SettingsInsetDivider(fullWidth = true)
                                        Text(
                                            text = amL(
                                                en,
                                                "Belum ada aturan tautan khusus — semua mengikuti bawaan sistem.",
                                                "No custom link rules yet — all follow system defaults."
                                            ),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.4.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Single concise honest scope note
                Text(
                    text = amL(
                        en,
                        "Pilihan ekstensi berkas (.pdf, .zip, dll.) tidak ikut disimpan karena dibatasi Android.",
                        "File extension choices (.pdf, .zip, etc.) are not included due to Android restrictions."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.6.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                if (isMutating) {
                    LynxProgressCard(
                        title = restoreProgressText.ifBlank { amL(en, "Memproses cadangan…", "Processing backup…") },
                        progress = restoreProgressFrac
                    )
                }

                // 2. Saved backups list in /sdcard/Lynx/defaults/
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = amL(en, "Cadangan tersimpan", "Saved backups"),
                        color = cs.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${savedBackups?.size ?: 0}",
                        color = cs.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                val list = savedBackups
                if (isLoadingBackups || list == null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth().padding(0.dp)
                    ) {
                        Box(Modifier.padding(14.dp)) {
                            LynxSkeletonList(rowCount = 2, showIcon = true)
                        }
                    }
                } else if (list.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = settingsControlTrackColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = amL(
                                en,
                                "Belum ada berkas cadangan di /sdcard/Lynx/defaults/. Tekan \"Simpan cadangan\" untuk membuat salinan pertama.",
                                "No backup files in /sdcard/Lynx/defaults/ yet. Tap \"Save backup\" to create your first copy."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    SettingsGroupCard {
                        list.forEachIndexed { idx, file ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            val dateFmt = remember(file.lastModifiedMs, en) {
                                java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", if (en) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("id-ID"))
                                    .format(java.util.Date(file.lastModifiedMs))
                            }
                            val sizeLabel = remember(file.sizeBytes) {
                                if (file.sizeBytes >= 1024L) String.format(java.util.Locale.US, "%.1f KB", file.sizeBytes / 1024f)
                                else "${file.sizeBytes} B"
                            }
                            val detailParts = buildList {
                                if (file.androidRelease.isNotBlank()) add("Android ${file.androidRelease}")
                                if (file.roleCount != null) add(amL(en, "${file.roleCount} peran", "${file.roleCount} roles"))
                                if (file.linkCount != null) add(amL(en, "${file.linkCount} tautan", "${file.linkCount} links"))
                                add(sizeLabel)
                            }.joinToString(" · ")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isMutating) {
                                        scope.launch {
                                            val payload = DefaultAppsRepository.readDefaultsBackupFile(file)
                                            if (payload == null) {
                                                Toast.makeText(context, amL(en, "Berkas cadangan tidak valid.", "Invalid backup file."), Toast.LENGTH_SHORT).show()
                                            } else {
                                                pendingImportLabel = file.name
                                                pendingImportPayload = payload
                                            }
                                        }
                                    }
                                    .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cs.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Description, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(17.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dateFmt,
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = detailParts,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.2.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (!DefaultAppsRepository.shareDefaultsBackupFile(context, file, en)) {
                                            Toast.makeText(context, amL(en, "Gagal membagikan berkas.", "Failed to share file."), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, amL(en, "Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { backupToDelete = file },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, amL(en, "Hapus", "Delete"), tint = cs.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    backupToDelete?.let { file ->
        LynxConfirmDialog(
            title = amL(en, "Hapus cadangan?", "Delete backup?"),
            message = amL(
                en,
                "Berkas ${file.name} akan dihapus dari /sdcard/Lynx/defaults/. Pengaturan aplikasi default saat ini tetap aman.",
                "${file.name} will be deleted from /sdcard/Lynx/defaults/. Your current default apps stay unchanged."
            ),
            confirmLabel = amL(en, "Hapus", "Delete"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = {
                backupToDelete = null
                scope.launch {
                    val ok = DefaultAppsRepository.deleteDefaultsBackupFile(file.name)
                    Toast.makeText(
                        context,
                        if (ok) amL(en, "Cadangan dihapus", "Backup deleted")
                        else amL(en, "Gagal menghapus cadangan", "Failed to delete backup"),
                        Toast.LENGTH_SHORT
                    ).show()
                    savedBackups = DefaultAppsRepository.listDefaultsBackups()
                }
            },
            onDismiss = { backupToDelete = null }
        )
    }

    // ── Confirm Clear Preferred Defaults ─────────────────────────────────────
    clearDefaultConfirmPkg?.let { pkg ->
        val label = LynxAppCatalog.getLabel(context, pkg)
        AlertDialog(
            onDismissRequest = { if (!isMutating) clearDefaultConfirmPkg = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, null, tint = cs.error) },
            title = { Text(amL(en, "Bersihkan default $label?", "Clear defaults for $label?")) },
            text = {
                Text(
                    amL(
                        en,
                        "Semua pilihan 'selalu buka dengan' milik aplikasi ini akan direset ke Selalu tanyakan. Data aplikasi tetap aman.",
                        "All 'always open with' defaults for this app will reset to Always ask. App data stays intact."
                    ),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isMutating) return@Button
                        isMutating = true
                        scope.launch {
                            try {
                                val res = DefaultAppsRepository.clearAppPreferredDefaults(pkg)
                                clearDefaultConfirmPkg = null
                                activeExt = null
                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                if (res.ok) loadExts()
                            } finally {
                                isMutating = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(amL(en, "Bersihkan", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { clearDefaultConfirmPkg = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(amL(en, "Batal", "Cancel"))
                }
            },
            containerColor = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp)
        )
    }

    // ── Full-Screen Overlay: Review Import Diff Before Restoring ─────────────
    pendingImportPayload?.let { payload ->
        var diffItems by remember(payload) { mutableStateOf<List<DefaultsRestoreDiffItem>?>(null) }
        val checkedIds = remember(payload) { mutableStateMapOf<String, Boolean>() }

        LaunchedEffect(payload) {
            val curRoles = roles ?: DefaultAppsRepository.loadSystemRoles(context)
            val curLinks = webLinks ?: DefaultAppsRepository.loadWebAppLinks(context)
            val installed = withContext(Dispatchers.IO) { LynxAppCatalog.getApps(context, forceRefresh = false) }
            val installedSet = installed.map { it.packageName }.toSet()
            val labels = installed.associate { it.packageName to it.label }
            val built = DefaultAppsRepository.buildRestoreDiff(payload, curRoles, curLinks, installedSet, labels)
            AppIconLoader.preload(context, built.map { it.pkg }.distinct())
            built.forEach { item ->
                checkedIds[item.id] = item.status == DefaultsDiffStatus.CHANGED
            }
            diffItems = built
        }

        val items = diffItems
        val selectedList = items.orEmpty().filter {
            checkedIds[it.id] == true &&
                it.status != DefaultsDiffStatus.SKIP_NOT_INSTALLED &&
                it.status != DefaultsDiffStatus.UNSUPPORTED_ANDROID
        }
        val skippedCount = items.orEmpty().count {
            it.status == DefaultsDiffStatus.SKIP_NOT_INSTALLED || it.status == DefaultsDiffStatus.UNSUPPORTED_ANDROID
        }
        val metaLine = buildList {
            if (payload.androidRelease.isNotBlank()) add("Android ${payload.androidRelease}")
            add(amL(en, "${payload.roles.size} peran", "${payload.roles.size} roles"))
            add(amL(en, "${payload.webLinks.size} tautan", "${payload.webLinks.size} links"))
        }.joinToString(" · ")

        LynxFullScreenOverlay(
            title = amL(en, "Tinjau sebelum memulihkan", "Review before restoring"),
            subtitle = pendingImportLabel.ifBlank { metaLine },
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) pendingImportPayload = null },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { pendingImportPayload = null },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Batal", "Cancel")) }
                    Button(
                        onClick = {
                            if (isMutating || selectedList.isEmpty()) return@Button
                            isMutating = true
                            restoreProgressFrac = 0f
                            restoreProgressText = amL(en, "Memulai pemulihan…", "Starting restore…")
                            scope.launch {
                                try {
                                    val (ok, fail, skip) = DefaultAppsRepository.applySelectedDefaultsRestore(selectedList) { done, total, lbl ->
                                        restoreProgressFrac = if (total > 0) done.toFloat() / total.toFloat() else null
                                        restoreProgressText = if (lbl.isNotBlank()) {
                                            amL(en, "Menerapkan $done/$total · $lbl", "Applying $done/$total · $lbl")
                                        } else {
                                            amL(en, "Menyelesaikan…", "Finishing…")
                                        }
                                    }
                                    pendingImportPayload = null
                                    showBackupOverlay = false
                                    Toast.makeText(
                                        context,
                                        amL(
                                            en,
                                            "$ok diterapkan · $fail gagal · ${skip + skippedCount} dilewati",
                                            "$ok applied · $fail failed · ${skip + skippedCount} skipped"
                                        ),
                                        Toast.LENGTH_LONG
                                    ).show()
                                    loadRoles(force = false)
                                    loadLinks(force = false)
                                } finally {
                                    isMutating = false
                                    restoreProgressText = ""
                                    restoreProgressFrac = null
                                }
                            }
                        },
                        enabled = !isMutating && selectedList.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) {
                        Text(amL(en, "Pulihkan (${selectedList.size})", "Restore (${selectedList.size})"), maxLines = 1)
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = metaLine,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.8.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                if (isMutating) {
                    LynxProgressCard(
                        title = restoreProgressText.ifBlank { amL(en, "Memulihkan…", "Restoring…") },
                        progress = restoreProgressFrac
                    )
                }
                if (items == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 4, showIcon = true) }
                    }
                } else if (items.isEmpty()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            amL(en, "Berkas cadangan ini tidak berisi peran atau aturan tautan.", "This backup has no roles or web link rules."),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.2.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    SettingsGroupCard {
                        items.forEachIndexed { idx, item ->
                            if (idx > 0) SettingsInsetDivider()
                            val canToggle = item.status == DefaultsDiffStatus.CHANGED || item.status == DefaultsDiffStatus.SAME
                            val isChecked = checkedIds[item.id] == true
                            val badgeText = when (item.status) {
                                DefaultsDiffStatus.CHANGED -> amL(en, "Berubah", "Changed")
                                DefaultsDiffStatus.SAME -> amL(en, "Sama", "Same")
                                DefaultsDiffStatus.SKIP_NOT_INSTALLED -> amL(en, "Dilewati", "Skipped")
                                DefaultsDiffStatus.UNSUPPORTED_ANDROID -> amL(en, "Tidak didukung", "Unsupported")
                            }
                            val badgeBg = when (item.status) {
                                DefaultsDiffStatus.CHANGED -> cs.primaryContainer
                                DefaultsDiffStatus.SAME -> settingsControlTrackColor()
                                else -> sem.warn.copy(alpha = 0.16f)
                            }
                            val badgeFg = when (item.status) {
                                DefaultsDiffStatus.CHANGED -> cs.onPrimaryContainer
                                DefaultsDiffStatus.SAME -> cs.onSurfaceVariant
                                else -> sem.warn
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = canToggle && !isMutating) {
                                        checkedIds[item.id] = !isChecked
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (isChecked && canToggle) cs.primary else Color.Transparent)
                                        .let { m ->
                                            if (!isChecked || !canToggle) {
                                                m.clip(RoundedCornerShape(7.dp)).background(
                                                    if (canToggle) settingsControlTrackColor() else settingsControlTrackColor().copy(alpha = 0.5f)
                                                )
                                            } else m
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isChecked && canToggle) {
                                        Icon(Icons.Rounded.Check, null, tint = cs.onPrimary, modifier = Modifier.size(15.dp))
                                    }
                                }
                                AppIconImage(item.pkg, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (en) item.titleEn else item.titleId,
                                        color = if (canToggle) cs.onSurface else cs.onSurfaceVariant,
                                        fontSize = 12.8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (en) item.detailEn else item.detailId,
                                        color = if (canToggle) cs.onSurfaceVariant else sem.warn,
                                        fontSize = 11.2.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(badgeBg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(badgeText, color = badgeFg, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Smart Candidate Picker (Overlay >= 6 options with pinned search + ↑ FAB)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun SmartCandidatePickerOverlay(
    title: String,
    subtitle: String,
    candidates: List<HandlerCandidate>,
    currentPackage: String?,
    en: Boolean,
    isBusy: Boolean,
    showSystemFallbackBtn: Boolean,
    infoBanner: String? = null,
    onTestOpen: (() -> Unit)? = null,
    onClearDefaultsPkg: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onPick: (HandlerCandidate) -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val showTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 4 || listState.firstVisibleItemScrollOffset > 380 }
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PickerAppFilter.ALL) }
    val filtered = remember(candidates, query, filter) {
        val q = query.trim().lowercase(Locale.ROOT)
        candidates.filter { c ->
            val matchQ = q.isEmpty() ||
                c.appLabel.lowercase(Locale.ROOT).contains(q) ||
                c.activityLabel.lowercase(Locale.ROOT).contains(q) ||
                c.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                PickerAppFilter.ALL -> true
                PickerAppFilter.USER -> !c.isSystem
                PickerAppFilter.SYSTEM -> c.isSystem
            }
            matchQ && matchF
        }
    }

    LynxFullScreenOverlay(
        title = title,
        subtitle = subtitle,
        showBackArrow = true,
        scrollableBody = false,
        onDismiss = onDismiss,
        bottomBar = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onTestOpen != null) {
                    FilledTonalButton(
                        onClick = onTestOpen,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Tes buka", "Test open"), maxLines = 1) }
                }
                if (onClearDefaultsPkg != null) {
                    FilledTonalButton(
                        onClick = onClearDefaultsPkg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Reset", "Reset"), maxLines = 1) }
                }
                if (showSystemFallbackBtn) {
                    Button(
                        onClick = onOpenSystemSettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Setelan sistem", "System"), maxLines = 1)
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Pinned search & filter inside overlay
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!infoBanner.isNullOrBlank()) {
                        DfBanner(infoBanner, DfTone.NEUTRAL, Icons.Rounded.Info)
                    }
                    DfSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi atau fitur…", "Search app or action…"),
                        clearDesc = amL(en, "Hapus", "Clear")
                    )
                    DfChipStrip(
                        items = listOf(
                            PickerAppFilter.ALL to amL(en, "Semua (${candidates.size})", "All (${candidates.size})"),
                            PickerAppFilter.USER to amL(en, "Pengguna", "User"),
                            PickerAppFilter.SYSTEM to amL(en, "Sistem", "System")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        DfEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 78.dp)
                    ) {
                        item(key = "cand_card") {
                            SettingsGroupCard {
                                filtered.forEachIndexed { idx, cand ->
                                    if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                    CandidateRow(
                                        cand = cand,
                                        selected = cand.packageName == currentPackage && (cand.isCurrent || idx == 0),
                                        enabled = !isBusy,
                                        en = en,
                                        onClick = { onPick(cand) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showTop,
                enter = fadeIn(tween(150)) + scaleIn(tween(160), initialScale = 0.84f),
                exit = fadeOut(tween(130)) + scaleOut(tween(140), targetScale = 0.84f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest,
                    contentColor = cs.onSurface
                ) {
                    Icon(Icons.Rounded.ArrowUpward, amL(en, "Ke atas", "Scroll to top"), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SmartCandidateSheetBody(
    candidates: List<HandlerCandidate>,
    currentPackage: String?,
    en: Boolean,
    isBusy: Boolean,
    showSystemFallbackBtn: Boolean,
    infoBanner: String? = null,
    onTestOpen: (() -> Unit)? = null,
    onClearDefaultsPkg: (() -> Unit)? = null,
    onPick: (HandlerCandidate) -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!infoBanner.isNullOrBlank()) {
            DfBanner(infoBanner, DfTone.NEUTRAL, Icons.Rounded.Info)
        }
        if (candidates.isEmpty()) {
            DfEmptyBox(amL(en, "Tidak ada aplikasi pendukung di perangkat ini.", "No supporting apps installed."))
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = settingsSheetCardColor(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    candidates.forEach { cand ->
                        CandidateRow(
                            cand = cand,
                            selected = cand.packageName == currentPackage,
                            enabled = !isBusy,
                            en = en,
                            compact = true,
                            onClick = { onPick(cand) }
                        )
                    }
                }
            }
        }
        if (onTestOpen != null || onClearDefaultsPkg != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onTestOpen != null) {
                    FilledTonalButton(onClick = onTestOpen, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 46.dp)) {
                        Text(amL(en, "Tes buka", "Test open"))
                    }
                }
                if (onClearDefaultsPkg != null) {
                    FilledTonalButton(onClick = onClearDefaultsPkg, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 46.dp)) {
                        Text(amL(en, "Reset", "Reset"))
                    }
                }
            }
        }
        if (showSystemFallbackBtn) {
            Button(
                onClick = onOpenSystemSettings,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(amL(en, "Buka setelan sistem", "Open system settings"))
            }
        }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            Text(amL(en, "Tutup", "Close"), color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun CandidateRow(
    cand: HandlerCandidate,
    selected: Boolean,
    enabled: Boolean,
    en: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compact) 52.dp else 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) cs.primaryContainer.copy(alpha = 0.42f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.size(22.dp))
        DfAppAvatar(packageName = cand.packageName, size = if (compact) 30.dp else 34.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cand.appLabel.ifBlank { cand.packageName },
                color = cs.onSurface,
                fontSize = 13.8.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = buildString {
                if (cand.activityLabel.isNotBlank()) append("${cand.activityLabel} · ")
                append(if (cand.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User"))
                if (cand.versionName.isNotBlank()) append(" · v${cand.versionName}")
            }
            Text(
                text = sub,
                color = cs.onSurfaceVariant,
                fontSize = 11.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (cand.isCurrent) {
            DfPill(amL(en, "Aktif", "Active"), DfTone.OK)
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Per-App Web Links Overlay (Pinned domain search + capped overlap + Compare)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun AppLinkDetailOverlay(
    app: AppLinkPackageEntry,
    en: Boolean,
    isBusy: Boolean,
    activeMutationKey: String?,
    onDismiss: () -> Unit,
    onCompareApp: (String) -> Unit,
    onToggleAllowed: (Boolean) -> Unit,
    onToggleDomain: (String, Boolean) -> Unit,
    onReverify: () -> Unit,
    onResetDomains: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val showTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 4 || listState.firstVisibleItemScrollOffset > 380 }
    }
    var domainQ by remember(app.packageName) { mutableStateOf("") }
    val expandedDomains = remember(app.packageName) { mutableStateMapOf<String, Boolean>() }

    val filteredDomains = remember(app.domains, domainQ) {
        val q = domainQ.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) app.domains else app.domains.filter { it.domain.contains(q) }
    }

    LynxFullScreenOverlay(
        title = app.label,
        subtitle = amL(en, "${app.domains.size} alamat web terdaftar", "${app.domains.size} registered web addresses"),
        showBackArrow = true,
        scrollableBody = false,
        onDismiss = onDismiss,
        bottomBar = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onReverify,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.VerifiedUser, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(amL(en, "Verifikasi", "Verify"), maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onResetDomains,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(amL(en, "Reset", "Reset"), maxLines = 1) }
                Button(
                    onClick = onOpenSystemSettings,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(amL(en, "Sistem", "System"), maxLines = 1)
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LynxIndeterminateStrip(visible = isBusy)
                if (app.domains.size > 4) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        DfSearchBar(
                            value = domainQ,
                            onValueChange = { domainQ = it },
                            placeholder = amL(en, "Cari alamat web…", "Search web address…"),
                            clearDesc = amL(en, "Hapus", "Clear")
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 78.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "lnk_app_hdr") {
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DfAppAvatar(packageName = app.packageName, size = 40.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, color = cs.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, color = cs.onSurfaceVariant, fontSize = 10.8.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    item(key = "lnk_allow_sw") {
                        SettingsGroupCard {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(amL(en, "Izinkan buka tautan didukung", "Open supported links"), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        amL(en, "Matikan agar tautan situs selalu dibuka di browser.", "Turn off to always open links in your browser."),
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.6.sp
                                    )
                                }
                                Switch(
                                    checked = app.isAllowed,
                                    onCheckedChange = onToggleAllowed,
                                    enabled = !isBusy && activeMutationKey == null
                                )
                            }
                        }
                    }

                    if (filteredDomains.isEmpty()) {
                        item(key = "lnk_dom_empty") {
                            DfEmptyBox(amL(en, "Tidak ada alamat web yang cocok.", "No matching web addresses."))
                        }
                    } else {
                        item(key = "lnk_dom_hdr") {
                            SettingsGroupLabel(
                                amL(en, "Alamat web (${filteredDomains.size})", "Web addresses (${filteredDomains.size})"),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        filteredDomains.forEach { d ->
                            item(key = "dom_${d.domain}") {
                                val stateBadge = when (d.state) {
                                    AppLinkDomainState.VERIFIED -> amL(en, "Terverifikasi", "Verified") to DfTone.OK
                                    AppLinkDomainState.APPROVED -> amL(en, "Dipilih", "Selected") to DfTone.PRIMARY
                                    AppLinkDomainState.DENIED -> amL(en, "Ditolak", "Denied") to DfTone.WARN
                                    AppLinkDomainState.UNSET -> amL(en, "Belum aktif", "Unset") to DfTone.NEUTRAL
                                }
                                val isVerified = d.state == AppLinkDomainState.VERIFIED
                                val expanded = expandedDomains[d.domain] == true
                                val shownConflicts = if (expanded) d.conflictPackages else d.conflictPackages.take(INLINE_SHARED_APP_CAP)
                                val hiddenCount = (d.conflictPackages.size - shownConflicts.size).coerceAtLeast(0)

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = settingsSheetCardColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Rounded.Public, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = d.domain,
                                                    color = cs.onSurface,
                                                    fontSize = 12.6.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    DfPill(stateBadge.first, stateBadge.second)
                                                    if (d.hasConflict) {
                                                        DfPill(
                                                            amL(en, "Tautan ganda", "Shared"),
                                                            DfTone.WARN,
                                                            Icons.Rounded.Share
                                                        )
                                                    }
                                                }
                                            }
                                            Switch(
                                                checked = isVerified || d.isUserSelected,
                                                onCheckedChange = { onToggleDomain(d.domain, it) },
                                                enabled = !isBusy && !isVerified && app.isAllowed
                                            )
                                        }

                                        if (d.hasConflict) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = settingsControlTrackColor(),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = amL(
                                                            en,
                                                            "Alamat ini juga didukung oleh (${d.conflictPackages.size}):",
                                                            "Also supported by (${d.conflictPackages.size}):"
                                                        ),
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    shownConflicts.forEach { otherPkg ->
                                                        val otherLabel = LynxAppCatalog.getLabel(context, otherPkg)
                                                        Surface(
                                                            onClick = { onCompareApp(otherPkg) },
                                                            shape = RoundedCornerShape(9.dp),
                                                            color = dfCardColor(),
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                DfAppAvatar(packageName = otherPkg, size = 24.dp)
                                                                Text(
                                                                    text = otherLabel,
                                                                    color = cs.onSurface,
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f)
                                                                )
                                                                DfPill(amL(en, "Bandingkan", "Compare"), DfTone.NEUTRAL)
                                                            }
                                                        }
                                                    }
                                                    if (hiddenCount > 0 || expanded) {
                                                        TextButton(
                                                            onClick = { expandedDomains[d.domain] = !expanded },
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                            modifier = Modifier.heightIn(min = 34.dp).align(Alignment.End)
                                                        ) {
                                                            Text(
                                                                text = if (expanded) amL(en, "Ringkas", "Show less")
                                                                else amL(en, "Lihat semua (${d.conflictPackages.size})", "Show all (${d.conflictPackages.size})"),
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.SemiBold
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
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showTop,
                enter = fadeIn(tween(150)) + scaleIn(tween(160), initialScale = 0.84f),
                exit = fadeOut(tween(130)) + scaleOut(tween(140), targetScale = 0.84f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest,
                    contentColor = cs.onSurface
                ) {
                    Icon(Icons.Rounded.ArrowUpward, amL(en, "Ke atas", "Scroll to top"), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Lightweight Local UI Primitives
// ═════════════════════════════════════════════════════════════════════════════

private enum class DfTone { NEUTRAL, PRIMARY, OK, WARN }

@Composable
private fun rememberDfDelayedLoading(isLoading: Boolean, isEmpty: Boolean, delayMs: Long = 160L): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading, isEmpty) {
        if (isLoading && isEmpty) {
            delay(delayMs)
            visible = true
        } else visible = false
    }
    return visible && isLoading && isEmpty
}

@Composable
private fun dfCardColor(): Color {
    val isDark = LocalLynxThemeDark.current
    val cs = MaterialTheme.colorScheme
    return if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest
}

@Composable
private fun DfAppAvatar(packageName: String, size: Dp) {
    val shape = RoundedCornerShape((size.value * 0.28f).dp)
    Box(
        modifier = Modifier.size(size).clip(shape).background(settingsControlTrackColor()),
        contentAlignment = Alignment.Center
    ) {
        AppIconImage(packageName = packageName, modifier = Modifier.size(size).clip(shape))
    }
}

@Composable
private fun DfPill(text: String, tone: DfTone, icon: ImageVector? = null) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val bg = when (tone) {
        DfTone.OK -> sem.safe.copy(alpha = 0.16f)
        DfTone.WARN -> sem.warnContainer.copy(alpha = if (isDark) 0.44f else 0.85f)
        DfTone.PRIMARY -> cs.primaryContainer
        DfTone.NEUTRAL -> settingsControlTrackColor()
    }
    val fg = when (tone) {
        DfTone.OK -> sem.safe
        DfTone.WARN -> if (isDark) sem.warn else sem.onWarnContainer
        DfTone.PRIMARY -> cs.onPrimaryContainer
        DfTone.NEUTRAL -> cs.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(11.dp))
            Text(text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DfMetricTile(
    label: String,
    value: String,
    tone: DfTone,
    modifier: Modifier = Modifier,
    showHelp: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val valColor = when (tone) {
        DfTone.OK -> sem.safe
        DfTone.WARN -> sem.warn
        DfTone.PRIMARY -> cs.primary
        DfTone.NEUTRAL -> cs.onSurface
    }
    val body: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = cs.onSurfaceVariant, fontSize = 10.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (showHelp) {
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(sem.warnContainer.copy(alpha = if (isDark) 0.55f else 0.9f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "?",
                            color = if (isDark) sem.warn else sem.onWarnContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(value, color = valColor, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = modifier) { body() }
    } else {
        Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = modifier) { body() }
    }
}

@Composable
private fun DfBanner(
    text: String,
    tone: DfTone,
    icon: ImageVector,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val bg = when (tone) {
        DfTone.PRIMARY -> cs.primaryContainer.copy(alpha = if (isDark) 0.50f else 0.72f)
        DfTone.WARN -> sem.warnContainer.copy(alpha = if (isDark) 0.34f else 0.85f)
        DfTone.OK -> sem.safeContainer.copy(alpha = if (isDark) 0.38f else 0.82f)
        DfTone.NEUTRAL -> settingsControlTrackColor()
    }
    val fg = when (tone) {
        DfTone.PRIMARY -> cs.onPrimaryContainer
        DfTone.WARN -> if (isDark) sem.warn else sem.onWarnContainer
        DfTone.OK -> if (isDark) sem.safe else sem.onSafeContainer
        DfTone.NEUTRAL -> cs.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(16.dp), color = bg, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(icon, null, tint = fg, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    if (!title.isNullOrBlank()) {
                        Text(title, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(text, color = fg.copy(alpha = 0.94f), fontSize = 11.4.sp, lineHeight = 15.6.sp)
                }
                if (!actionLabel.isNullOrBlank() && onAction != null) {
                    TextButton(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 36.dp).align(Alignment.CenterVertically)
                    ) {
                        Text(actionLabel, color = fg, fontSize = 11.6.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DfSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clearDesc: String,
    showSearchIcon: Boolean = true,
    useTrackColor: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val border = if (focused) cs.primary else cs.outlineVariant.copy(alpha = 0.45f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (useTrackColor) settingsControlTrackColor() else dfCardColor(),
        border = BorderStroke(if (focused) 1.dp else 0.8.dp, border),
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showSearchIcon) {
                Icon(Icons.Rounded.Search, null, tint = if (focused) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
            }
            Box(modifier = Modifier.weight(1f).padding(vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder, color = cs.onSurfaceVariant.copy(alpha = 0.8f), fontSize = 12.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = cs.onSurface, fontSize = 13.sp),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, clearDesc, tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun <T> DfChipStrip(items: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val cardColor = dfCardColor()
    Row(
        modifier = Modifier.fillMaxWidth().guardParentPagerSwipe().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { (key, label) ->
            val sel = key == selected
            val bg by animateColorAsState(if (sel) cs.primaryContainer.copy(alpha = 0.82f) else cardColor, tween(160), label = "df_chip")
            Surface(
                onClick = { onSelect(key) },
                shape = RoundedCornerShape(10.dp),
                color = bg,
                border = BorderStroke(0.8.dp, if (sel) cs.primary else cs.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DfSegmentedTabs(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val cardColor = dfCardColor()
    Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            labels.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                val bg by animateColorAsState(if (active) cardColor else Color.Transparent, tween(160), label = "df_tab")
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bg)
                        .clickable(role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(idx) }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) cs.onSurface else cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DfRefreshButton(isRefreshing: Boolean, enabled: Boolean, contentDescription: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val deg = if (isRefreshing) {
        rememberInfiniteTransition(label = "df_ref").animateFloat(
            0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "df_ref_deg"
        ).value
    } else 0f
    IconButton(onClick = onClick, enabled = enabled && !isRefreshing, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Rounded.Refresh, contentDescription, tint = if (isRefreshing) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(20.dp).rotate(deg))
    }
}

@Composable
private fun DfLoadingBlock(title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LynxProgressCard(title = title, progress = null)
        LynxSkeletonList(rowCount = 6, showIcon = true)
    }
}

@Composable
private fun DfEmptyBox(text: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp)
        )
    }
}
