package com.noir.lynx.feature.appmanager.ui

import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.DefaultAppsRepository
import com.noir.lynx.feature.appmanager.model.AppLinkDomainState
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.DefaultsBackupPayload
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val FULL_PICKER_THRESHOLD = 6

private enum class RoleFilter { ALL, SET, UNSET, MULTI }
private enum class ExtFilter { ALL, UNSET, MULTI, DOCS, TEXT_DEV, ARCHIVE, VIDEO, AUDIO, IMAGE, UTILITY, CUSTOM }
private enum class LinkFilter { ALL, CONFLICT, VERIFIED, APPROVED, UNSET, DISABLED }
private enum class PickerAppFilter { ALL, USER, SYSTEM }

/**
 * DefaultsSubpage — 3-tab Default Apps manager:
 * 1. Peran sistem (official Android roles + Autofill + Camera)
 * 2. Ekstensi & skema (70+ daily & expert formats + custom lookup + safe test chooser)
 * 3. Tautan web (real Android 12+ App Links + domain conflict detection + Android 8–11 fallback)
 */
@Composable
internal fun DefaultsSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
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

    // Filters & search queries per tab
    var roleQuery by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf(RoleFilter.ALL) }
    var extQuery by remember { mutableStateOf("") }
    var extFilter by remember { mutableStateOf(ExtFilter.ALL) }
    var customLookupInput by remember { mutableStateOf("") }
    var isResolvingCustom by remember { mutableStateOf(false) }
    var linkQuery by remember { mutableStateOf("") }
    var linkFilter by remember { mutableStateOf(LinkFilter.ALL) }

    // Pickers & overlays
    var activeRole by remember { mutableStateOf<SystemRoleEntry?>(null) }
    var activeExt by remember { mutableStateOf<ExtensionHandlerEntry?>(null) }
    var activeLinkPkg by remember { mutableStateOf<String?>(null) }
    var clearDefaultConfirmPkg by remember { mutableStateOf<String?>(null) }
    var showBackupOverlay by remember { mutableStateOf(false) }
    var pendingImportPayload by remember { mutableStateOf<DefaultsBackupPayload?>(null) }

    fun loadRoles(force: Boolean) {
        if (isLoadingRoles) return
        isLoadingRoles = true
        scope.launch {
            val loaded = DefaultAppsRepository.loadSystemRoles(context, forceCatalogRefresh = force)
            roles = loaded
            sessionCache.roles = loaded
            isLoadingRoles = false
        }
    }

    fun loadExts() {
        if (isLoadingExts) return
        isLoadingExts = true
        scope.launch {
            val loaded = DefaultAppsRepository.loadExtensionHandlers(context)
            exts = loaded
            sessionCache.extensions = loaded
            isLoadingExts = false
        }
    }

    fun loadLinks(force: Boolean) {
        if (isLoadingLinks) return
        isLoadingLinks = true
        scope.launch {
            val loaded = DefaultAppsRepository.loadWebAppLinks(context, forceCatalogRefresh = force)
            webLinks = loaded
            sessionCache.webLinks = loaded
            isLoadingLinks = false
        }
    }

    // Load active tab lazily so opening Aplikasi default stays snappy
    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            0 -> if (roles == null) loadRoles(force = false)
            1 -> if (exts == null) loadExts()
            2 -> if (webLinks == null) loadLinks(force = false)
        }
    }

    BackHandler(enabled = activeRole == null && activeExt == null && activeLinkPkg == null && !showBackupOverlay) {
        onBack()
    }

    val activeBusy = isLoadingRoles || isLoadingExts || isLoadingLinks || isMutating || isResolvingCustom

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                Toast.makeText(context, amL(en, "Berkas tidak bisa dibaca.", "Unable to read file."), Toast.LENGTH_SHORT).show()
                return@launch
            }
            val parsed = DefaultAppsRepository.parseDefaultsBackupJson(raw).getOrNull()
            if (parsed == null) {
                Toast.makeText(context, amL(en, "Format cadangan tidak sesuai.", "Unsupported backup format."), Toast.LENGTH_SHORT).show()
            } else {
                pendingImportPayload = parsed
            }
        }
    }

    // Preload icons for visible lists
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

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Aplikasi default", "Default apps"),
            subtitle = amL(en, "Peran sistem, ekstensi & tautan web", "System roles, files & web links"),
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

        LynxTabPager(
            pageCount = 3,
            selectedPage = selectedTab,
            onPageSelected = { selectedTab = it },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            tabRow = { curPage, onSelectPage ->
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)) {
                    DfSegmentedTabs(
                        labels = listOf(
                            amL(en, "Peran sistem", "System roles"),
                            amL(en, "Ekstensi", "Files"),
                            amL(en, "Tautan web", "Web links")
                        ),
                        selectedIndex = curPage,
                        onSelect = onSelectPage
                    )
                }
            }
        ) { page ->
            val pullEnabled = activeRole == null && activeExt == null && activeLinkPkg == null && !showBackupOverlay && !isMutating
            when (page) {
                // ── TAB 0: PERAN SISTEM ──────────────────────────────────────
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
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "role_search") {
                                DfSearchBar(
                                    value = roleQuery,
                                    onValueChange = { roleQuery = it },
                                    placeholder = amL(en, "Cari peran atau aplikasi…", "Search role or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                            }
                            item(key = "role_chips") {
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
                                            "Peran berlabel Langsung bisa diubah langsung dari sini tanpa menghapus data aplikasi. Kategori lain dibuka lewat setelan bawaan Android.",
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

                // ── TAB 1: EKSTENSI & SKEMA (HARIAN + EKSPERT + KUSTOM) ──────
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
                        val grouped = remember(filtered) {
                            filtered.groupBy { it.category }
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Custom extension / scheme lookup card
                            item(key = "ext_custom_card") {
                                SettingsGroupCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            DfSearchBar(
                                                value = customLookupInput,
                                                onValueChange = { customLookupInput = it },
                                                placeholder = amL(en, "Cek ekstensi/skema (.gpx, tg:)", "Check ext/scheme (.gpx, tg:)"),
                                                clearDesc = amL(en, "Hapus", "Clear"),
                                                showSearchIcon = false,
                                                useTrackColor = true
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                val raw = customLookupInput.trim()
                                                if (raw.isEmpty() || isResolvingCustom) return@FilledTonalButton
                                                isResolvingCustom = true
                                                scope.launch {
                                                    val resolved = DefaultAppsRepository.resolveCustomExtensionOrScheme(context, raw)
                                                    isResolvingCustom = false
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
                                                        activeExt = resolved
                                                    }
                                                }
                                            },
                                            enabled = customLookupInput.isNotBlank() && !isResolvingCustom,
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier.heightIn(min = 46.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(amL(en, "Cek", "Check"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            item(key = "ext_search") {
                                DfSearchBar(
                                    value = extQuery,
                                    onValueChange = { extQuery = it },
                                    placeholder = amL(en, "Cari ekstensi, tipe, atau aplikasi…", "Search extension, type, or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                            }

                            item(key = "ext_chips") {
                                DfChipStrip(
                                    items = buildList {
                                        add(ExtFilter.ALL to amL(en, "Semua", "All"))
                                        if (customExts.isNotEmpty()) add(ExtFilter.CUSTOM to amL(en, "Kustom (${customExts.size})", "Custom (${customExts.size})"))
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

                            if (exts == null) {
                                if (showSkel) {
                                    item(key = "exts_skel") {
                                        DfLoadingBlock(amL(en, "Memindai handler ekstensi…", "Scanning file handlers…"))
                                    }
                                }
                            } else if (filtered.isEmpty()) {
                                item(key = "exts_empty") {
                                    DfEmptyBox(amL(en, "Tidak ada ekstensi yang cocok.", "No matching extensions."))
                                }
                            } else {
                                ExtensionCategory.values().forEach { cat ->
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
                                                                fontSize = 13.8.sp,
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
                                                                append(appLabel ?: if (opts == 0) amL(en, "Tidak ada aplikasi", "No app found") else amL(en, "Selalu tanyakan", "Always ask"))
                                                                val desc = if (en) ext.labelEn else ext.labelId
                                                                if (desc.isNotBlank()) append(" · $desc")
                                                            },
                                                            color = if (appLabel == null && opts > 0) sem.warn else cs.onSurfaceVariant,
                                                            fontSize = 11.6.sp,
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

                // ── TAB 2: TAUTAN WEB (ANDROID 12+ APP LINKS + FALLBACK) ─────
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
                                    LinkFilter.CONFLICT -> app.hasAnyConflict
                                    LinkFilter.VERIFIED -> app.verifiedCount > 0
                                    LinkFilter.APPROVED -> app.approvedCount > 0
                                    LinkFilter.UNSET -> app.unsetCount > 0
                                    LinkFilter.DISABLED -> !app.isAllowed
                                }
                                matchQ && matchF
                            }
                        }

                        val totalVerified = remember(list) { list.orEmpty().sumOf { it.verifiedCount } }
                        val totalConflicts = remember(list) { list.orEmpty().count { it.hasAnyConflict } }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (list != null && !list.firstOrNull().let { it?.isLegacyMode == true }) {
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
                                            label = amL(en, "Bentrok", "Conflicts"),
                                            value = totalConflicts.toString(),
                                            tone = if (totalConflicts > 0) DfTone.WARN else DfTone.NEUTRAL,
                                            modifier = Modifier.weight(1f)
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

                            item(key = "links_search") {
                                DfSearchBar(
                                    value = linkQuery,
                                    onValueChange = { linkQuery = it },
                                    placeholder = amL(en, "Cari domain atau aplikasi…", "Search domain or app…"),
                                    clearDesc = amL(en, "Hapus", "Clear")
                                )
                            }

                            item(key = "links_chips") {
                                DfChipStrip(
                                    items = listOf(
                                        LinkFilter.ALL to amL(en, "Semua", "All"),
                                        LinkFilter.CONFLICT to amL(en, "Bentrok", "Conflicts"),
                                        LinkFilter.VERIFIED to amL(en, "Terverifikasi", "Verified"),
                                        LinkFilter.APPROVED to amL(en, "Dipilih", "Selected"),
                                        LinkFilter.UNSET to amL(en, "Belum aktif", "Unset"),
                                        LinkFilter.DISABLED to amL(en, "Nonaktif", "Disabled")
                                    ),
                                    selected = linkFilter,
                                    onSelect = { linkFilter = it }
                                )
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
                                            val previewDomains = app.domains.take(2).joinToString(", ") { it.domain }
                                            val badge = when {
                                                !app.isAllowed -> amL(en, "Mati", "Off") to DfTone.NEUTRAL
                                                app.hasAnyConflict -> amL(en, "${app.conflictCount} bentrok", "${app.conflictCount} conflict") to DfTone.WARN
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
                                                        text = when {
                                                            app.isLegacyMode -> app.packageName
                                                            previewDomains.isNotBlank() ->
                                                                previewDomains + if (app.domains.size > 2) " +${app.domains.size - 2}" else ""
                                                            else -> app.packageName
                                                        },
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 11.4.sp,
                                                        fontFamily = if (previewDomains.isNotBlank() || app.isLegacyMode) FontFamily.Monospace else FontFamily.Default,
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
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (role.supportsDirectSet) {
                isMutating = true
                scope.launch {
                    val res = DefaultAppsRepository.setSystemRole(role, cand)
                    isMutating = false
                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    activeRole = null
                    if (res.ok) loadRoles(force = false)
                    else DefaultAppsRepository.openSystemDefaultSettings(context, cand.packageName)
                }
            } else {
                activeRole = null
                DefaultAppsRepository.openSystemDefaultSettings(context, cand.packageName)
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

    // ── Full-Screen Overlay: Per-App Web Links & Domain Control ──────────────
    activeLinkEntry?.let { app ->
        AppLinkDetailOverlay(
            app = app,
            en = en,
            isBusy = isMutating,
            onDismiss = { activeLinkPkg = null },
            onToggleAllowed = { allowed ->
                isMutating = true
                scope.launch {
                    val res = DefaultAppsRepository.setAppLinksAllowed(app.packageName, allowed)
                    isMutating = false
                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    if (res.ok) loadLinks(force = false)
                }
            },
            onToggleDomain = { domain, selected ->
                isMutating = true
                scope.launch {
                    val res = DefaultAppsRepository.setDomainUserSelection(app.packageName, domain, selected)
                    isMutating = false
                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    if (res.ok) loadLinks(force = false)
                }
            },
            onReverify = {
                isMutating = true
                scope.launch {
                    val res = DefaultAppsRepository.reverifyAppLinks(app.packageName)
                    isMutating = false
                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    if (res.ok) {
                        delay(600L)
                        loadLinks(force = false)
                    }
                }
            },
            onResetDomains = {
                isMutating = true
                scope.launch {
                    val res = DefaultAppsRepository.resetAppLinksForPackage(app.packageName)
                    isMutating = false
                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    if (res.ok) loadLinks(force = false)
                }
            },
            onOpenSystemSettings = {
                DefaultAppsRepository.openSystemDefaultSettings(context, app.packageName)
            }
        )
    }

    // ── Full-Screen Overlay: Backup & Restore Defaults JSON ──────────────────
    if (showBackupOverlay) {
        val roleCount = roles.orEmpty().count { it.roleName != null && it.currentPackage != null }
        val linkCount = webLinks.orEmpty().count { !it.isAllowed || it.domains.any { d -> d.isUserSelected } }
        LynxFullScreenOverlay(
            title = amL(en, "Cadangan aplikasi default", "Default apps backup"),
            subtitle = amL(en, "Simpan & pulihkan peran dan tautan web", "Save & restore roles and web links"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) showBackupOverlay = false },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Impor", "Import"))
                    }
                    Button(
                        onClick = {
                            isMutating = true
                            scope.launch {
                                val curRoles = roles ?: DefaultAppsRepository.loadSystemRoles(context)
                                val curLinks = webLinks ?: DefaultAppsRepository.loadWebAppLinks(context)
                                val res = DefaultAppsRepository.exportDefaultsBackupToDownloads(context, curRoles, curLinks)
                                isMutating = false
                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Ekspor JSON", "Export JSON"))
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DfBanner(
                    text = amL(
                        en,
                        "Cadangan disimpan di Download/Lynx/ dan membantu memulihkan pilihan browser, telepon, SMS, beranda, serta domain web setelah pindah ROM.",
                        "Backups are saved to Download/Lynx/ to restore browser, phone, SMS, home, and web domains after switching ROMs."
                    ),
                    tone = DfTone.NEUTRAL,
                    icon = Icons.Rounded.Info
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DfMetricTile(amL(en, "Peran tersimpan", "Saved roles"), roleCount.toString(), DfTone.PRIMARY, Modifier.weight(1f))
                    DfMetricTile(amL(en, "Aturan tautan", "Link rules"), linkCount.toString(), DfTone.OK, Modifier.weight(1f))
                }
                if (activeBusy) {
                    LynxProgressCard(
                        title = amL(en, "Memproses cadangan…", "Processing backup…"),
                        progress = null
                    )
                }
            }
        }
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
                        isMutating = true
                        scope.launch {
                            val res = DefaultAppsRepository.clearAppPreferredDefaults(pkg)
                            isMutating = false
                            clearDefaultConfirmPkg = null
                            activeExt = null
                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                            if (res.ok) loadExts()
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

    // ── Confirm Restore Defaults Backup ──────────────────────────────────────
    pendingImportPayload?.let { payload ->
        AlertDialog(
            onDismissRequest = { if (!isMutating) pendingImportPayload = null },
            title = { Text(amL(en, "Pulihkan cadangan?", "Restore backup?")) },
            text = {
                Text(
                    amL(
                        en,
                        "Menerapkan ${payload.roles.size} peran sistem dan ${payload.webLinks.size} aturan tautan web untuk aplikasi yang terpasang.",
                        "Applies ${payload.roles.size} system roles and ${payload.webLinks.size} web link rules for installed apps."
                    ),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isMutating = true
                        scope.launch {
                            val (ok, skip) = DefaultAppsRepository.applyDefaultsBackup(context, payload)
                            isMutating = false
                            pendingImportPayload = null
                            showBackupOverlay = false
                            Toast.makeText(
                                context,
                                amL(en, "$ok diterapkan · $skip dilewati", "$ok applied · $skip skipped"),
                                Toast.LENGTH_LONG
                            ).show()
                            loadRoles(force = false)
                            loadLinks(force = false)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(amL(en, "Pulihkan", "Restore")) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportPayload = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(amL(en, "Batal", "Cancel"))
                }
            },
            containerColor = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp)
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Smart Candidate Picker (Overlay >= 6 options, Sheet < 6 options)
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

    LaunchedEffect(filtered) {
        // Icon preload happens cleanly in SmartCandidateList via AppIconImage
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
                    ) { Text(amL(en, "Tes buka", "Test open")) }
                }
                if (onClearDefaultsPkg != null) {
                    FilledTonalButton(
                        onClick = onClearDefaultsPkg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Reset default", "Reset")) }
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
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!infoBanner.isNullOrBlank()) {
                DfBanner(infoBanner, DfTone.NEUTRAL, Icons.Rounded.Info)
            }
            DfSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = amL(en, "Cari aplikasi atau paket…", "Search app or package…"),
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
            if (filtered.isEmpty()) {
                DfEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 12.dp)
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
                        Text(amL(en, "Reset default", "Reset"))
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
// Per-App Web Links & Domain Conflict Overlay
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun AppLinkDetailOverlay(
    app: AppLinkPackageEntry,
    en: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onToggleAllowed: (Boolean) -> Unit,
    onToggleDomain: (String, Boolean) -> Unit,
    onReverify: () -> Unit,
    onResetDomains: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    var domainQ by remember { mutableStateOf("") }
    val filteredDomains = remember(app.domains, domainQ) {
        val q = domainQ.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) app.domains else app.domains.filter { it.domain.contains(q) }
    }

    LynxFullScreenOverlay(
        title = app.label,
        subtitle = amL(en, "${app.domains.size} domain terdaftar", "${app.domains.size} registered domains"),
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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
                                amL(en, "Matikan agar tautan situs selalu dibuka di browser.", "Turn off to always open links in browser."),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.6.sp
                            )
                        }
                        Switch(checked = app.isAllowed, onCheckedChange = onToggleAllowed, enabled = !isBusy)
                    }
                }
            }
            if (app.domains.size > 6) {
                item(key = "lnk_dom_search") {
                    DfSearchBar(
                        value = domainQ,
                        onValueChange = { domainQ = it },
                        placeholder = amL(en, "Cari domain…", "Search domain…"),
                        clearDesc = amL(en, "Hapus", "Clear")
                    )
                }
            }
            item(key = "lnk_dom_card") {
                SettingsGroupCard {
                    filteredDomains.forEachIndexed { idx, d ->
                        if (idx > 0) SettingsInsetDivider(startPadding = 16.dp)
                        val stateBadge = when (d.state) {
                            AppLinkDomainState.VERIFIED -> amL(en, "Terverifikasi", "Verified") to DfTone.OK
                            AppLinkDomainState.APPROVED -> amL(en, "Disetujui", "Approved") to DfTone.PRIMARY
                            AppLinkDomainState.DENIED -> amL(en, "Ditolak", "Denied") to DfTone.WARN
                            AppLinkDomainState.UNSET -> amL(en, "Belum aktif", "Unset") to DfTone.NEUTRAL
                        }
                        val isVerified = d.state == AppLinkDomainState.VERIFIED
                        val conflictNames = d.conflictPackages.take(2).joinToString(", ") { LynxAppCatalog.getLabel(context, it) }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Public, null, tint = if (d.hasConflict) sem.warn else cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(d.domain, color = cs.onSurface, fontSize = 12.6.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    DfPill(stateBadge.first, stateBadge.second)
                                    if (d.hasConflict) {
                                        DfPill(amL(en, "Bentrok: $conflictNames", "Conflict: $conflictNames"), DfTone.WARN, Icons.Rounded.WarningAmber)
                                    }
                                }
                            }
                            Switch(
                                checked = isVerified || d.isUserSelected,
                                onCheckedChange = { onToggleDomain(d.domain, it) },
                                enabled = !isBusy && !isVerified && app.isAllowed
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Lightweight Local UI Primitives (Zero cross-file bloat)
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
    val shape = RoundedCornerShape(10.dp)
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
private fun DfMetricTile(label: String, value: String, tone: DfTone, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val valColor = when (tone) {
        DfTone.OK -> sem.safe
        DfTone.WARN -> sem.warn
        DfTone.PRIMARY -> cs.primary
        DfTone.NEUTRAL -> cs.onSurface
    }
    Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 10.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = valColor, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun DfBanner(
    text: String,
    tone: DfTone,
    icon: ImageVector,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val bg = when (tone) {
        DfTone.PRIMARY -> cs.primaryContainer.copy(alpha = if (isDark) 0.50f else 0.72f)
        DfTone.WARN -> sem.warnContainer.copy(alpha = if (isDark) 0.36f else 0.85f)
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
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, tint = fg, modifier = Modifier.padding(top = 1.dp).size(17.dp))
                Text(text, color = fg.copy(alpha = 0.94f), fontSize = 11.6.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 38.dp)) {
                        Text(actionLabel, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = fg, modifier = Modifier.size(14.dp))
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
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showSearchIcon) {
                Icon(Icons.Rounded.Search, null, tint = if (focused) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
            }
            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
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
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Close, clearDesc, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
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
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 11.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                        .heightIn(min = 44.dp)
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
