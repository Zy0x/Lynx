package com.noir.lynx.feature.appmanager.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.BootReceiverEntry
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.StartupBackupFileSummary
import com.noir.lynx.feature.appmanager.model.StartupBackupPayload
import com.noir.lynx.feature.appmanager.model.StartupDiffStatus
import com.noir.lynx.feature.appmanager.model.StartupRestoreDiffItem
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Aplikasi startup — Matches approved `startup_apps_1to1.html` & `agents.md §21`:
 * - Pinned header, search bar, and filter chips (`Semua`, `Pengguna`, `Sistem`, `Dibatasi`, `Aktif`)
 * - Smooth `↑` Jump-to-Top button when scrolled
 * - Duplicate app-name disambiguation (shows subtle package name ONLY when two apps share a label)
 * - Honest badges & subtitles (`Boot mati`, `X/Y mati`, `Latar dibatasi`, `Boot & latar`, `Inti`, `Aktif`)
 * - Detail overlay groups triggers by unique `className` (1 switch = 1 real component!)
 * - Separates `Saat perangkat menyala` vs `Setelah diperbarui` with clear risk warning
 * - Humanized component labels + toggleable `Detail teknis` (eliminates ugly `Resch/eduleReceiver` wraps)
 * - Verified batch `Aktifkan semua` & `Batasi boot` with step-by-step progress
 * - Unified `/sdcard/Lynx/apps/` backup & import review overlay
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StartupSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var entries by remember { mutableStateOf(sessionCache.startupApps) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var batchProgressText by remember { mutableStateOf("") }
    var batchProgressFrac by remember { mutableStateOf<Float?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showSystem by remember { mutableStateOf(false) }
    var showCore by remember { mutableStateOf(false) }
    var showPostUpdateOnly by remember { mutableStateOf(true) }
    var showSortSheet by remember { mutableStateOf(false) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }
    var showTechClass by remember { mutableStateOf(false) }

    // Backup & import review state
    var showBackupOverlay by remember { mutableStateOf(false) }
    var savedBackups by remember { mutableStateOf<List<StartupBackupFileSummary>?>(null) }
    var isLoadingBackups by remember { mutableStateOf(false) }
    var backupToDelete by remember { mutableStateOf<StartupBackupFileSummary?>(null) }
    var pendingImport by remember { mutableStateOf<StartupBackupPayload?>(null) }
    var pendingImportName by remember { mutableStateOf("") }

    fun loadStartup(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            try {
                val loaded = AppManagerRepository.loadStartupApps(
                    context = context,
                    forceRefresh = force,
                    onProgress = { done, total -> scope.launch { scanProgress = done to total } }
                )
                entries = loaded
                sessionCache.startupApps = loaded
            } finally {
                scanProgress = null
                isLoading = false
            }
        }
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
                    amL(en, "Berkas tidak bisa dibaca atau melebihi 512 KB.", "Unable to read file or exceeds 512 KB."),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val parsed = AppManagerRepository.parseStartupBackupJson(raw).getOrNull()
            if (parsed == null) {
                Toast.makeText(context, amL(en, "Format cadangan tidak sesuai.", "Unsupported backup format."), Toast.LENGTH_SHORT).show()
            } else {
                pendingImportName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "cadangan.json" } ?: "cadangan.json"
                pendingImport = parsed
            }
        }
    }

    LaunchedEffect(Unit) {
        if (entries == null) loadStartup(force = false)
    }

    BackHandler(enabled = selectedPkg == null && !showBackupOverlay && pendingImport == null && !showSortSheet) {
        onBack()
    }

    val userTotalCount = remember(entries) {
        entries?.count { !it.core.isSystem } ?: 0
    }
    val sysTotalCount = remember(entries) {
        entries?.count { it.core.isSystem } ?: 0
    }
    val scopeEntries = remember(entries, showSystem, showCore, showPostUpdateOnly) {
        entries.orEmpty().filter { e ->
            (showSystem || !e.core.isSystem) &&
                (showCore || !e.core.isCoreProtected) &&
                (showPostUpdateOnly || e.bootReceivers.isNotEmpty())
        }
    }
    val earlyCount = remember(scopeEntries) {
        scopeEntries.count { it.hasEarlyBoot }
    }

    // Disambiguate apps sharing identical visible labels (e.g. 2x "Authenticator").
    val duplicateLabels = remember(entries) {
        entries.orEmpty()
            .groupingBy { it.core.label.trim().lowercase(Locale.ROOT) }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }

    val filtered = remember(entries, query, filter, sortMode, showSystem, showCore, showPostUpdateOnly) {
        AppManagerRepository.filterAndSortStartupApps(
            entries = entries.orEmpty(),
            query = query,
            filter = filter,
            sortMode = sortMode,
            includeSystem = showSystem,
            includeCore = showCore,
            includePostUpdateOnly = showPostUpdateOnly
        )
    }
    val isCustomView = sortMode != "name" || showSystem || showCore || !showPostUpdateOnly
    val sortLabel = remember(sortMode, showSystem, showPostUpdateOnly, en) {
        val base = when (sortMode) {
            "active" -> amL(en, "Boot aktif", "Most active")
            "early" -> amL(en, "Boot awal dulu", "Early boot first")
            "limited" -> amL(en, "Paling dibatasi", "Most limited")
            else -> amL(en, "Urutkan", "Sort")
        }
        val extras = buildList {
            if (showSystem) add(amL(en, "+ Sistem", "+ System"))
            if (!showPostUpdateOnly) add(amL(en, "Boot saja", "Boot only"))
        }
        if (extras.isNotEmpty()) "$base · ${extras.joinToString(" · ")}" else base
    }

    PreloadAppIcons(filtered.take(40).map { it.core.packageName })

    val showScrollTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 || listState.firstVisibleItemScrollOffset > 120 }
    }
    val showColdSkeleton = rememberDelayedLoading(isLoading, entries == null)
    val selectedEntry = remember(entries, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        entries?.firstOrNull { it.core.packageName == pkg }
    }

    fun updateEntry(pkg: String, transform: (StartupAppEntry) -> StartupAppEntry) {
        val updated = entries?.map { if (it.core.packageName == pkg) transform(it) else it }
        entries = updated
        sessionCache.startupApps = updated
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Pinned top zone: Header + Search + Filter Chips ─────────────
            Surface(
                color = if (isDark) cs.background else cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Aplikasi startup", "Startup apps"),
                        subtitle = entries?.let {
                            if (showSystem) {
                                amL(en, "$userTotalCount pengguna · $sysTotalCount sistem", "$userTotalCount user · $sysTotalCount system")
                            } else {
                                amL(en, "$userTotalCount aplikasi pengguna · sistem disembunyikan", "$userTotalCount user apps · system hidden")
                            }
                        } ?: amL(en, "Memindai pemicu saat menyala…", "Scanning boot triggers…"),
                        onBack = onBack,
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.PowerSettingsNew,
                        categoryAccent = cs.primary,
                        actions = {
                            IconButton(
                                onClick = { showBackupOverlay = true },
                                enabled = !isMutating,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = amL(en, "Cadangan startup", "Startup backup"),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            AmRefreshIconButton(
                                isRefreshing = isLoading,
                                enabled = !isMutating,
                                contentDescription = amL(en, "Segarkan", "Refresh"),
                                onClick = { loadStartup(force = true) }
                            )
                        }
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AmSearchBar(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = amL(en, "Cari aplikasi atau paket…", "Search app or package…"),
                            clearContentDescription = amL(en, "Bersihkan", "Clear")
                        )
                        AmChipStrip(
                            items = listOf(
                                "all" to amL(en, "Semua", "All"),
                                "early" to if (entries != null && earlyCount > 0) {
                                    amL(en, "Boot awal ($earlyCount)", "Early boot ($earlyCount)")
                                } else {
                                    amL(en, "Boot awal", "Early boot")
                                },
                                "lim" to amL(en, "Dibatasi", "Limited"),
                                "act" to amL(en, "Aktif", "Active")
                            ),
                            selected = filter,
                            onSelect = { filter = it }
                        )
                    }
                    LynxIndeterminateStrip(visible = isLoading && entries != null)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f), thickness = 0.6.dp)
                }
            }

            LynxPullToRefreshBox(
                isRefreshing = isLoading && entries != null,
                onRefresh = { loadStartup(force = true) },
                enabled = selectedEntry == null && !showBackupOverlay && pendingImport == null && !showSortSheet && !isMutating,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp)
                ) {
                    item(key = "st_banner") {
                        if (filter == "early") {
                            AmBanner(
                                text = amL(
                                    en,
                                    "Boot awal berjalan sebelum kunci layar dibuka. Batasi hanya aplikasi yang tidak Anda butuhkan untuk alarm atau panggilan darurat.",
                                    "Early boot runs before you unlock the phone. Only limit apps you do not need for alarms or calls."
                                ),
                                tone = AmTone.WARN,
                                icon = Icons.Rounded.WarningAmber
                            )
                        } else {
                            AmBanner(
                                text = if (showSystem) {
                                    amL(
                                        en,
                                        "Menampilkan aplikasi pengguna & sistem. Aplikasi inti tetap dikunci agar perangkat stabil.",
                                        "Showing user & system apps. Core apps remain locked for stability."
                                    )
                                } else {
                                    amL(
                                        en,
                                        "Fokus pada aplikasi pengguna agar aman. Buka Urutkan & tampilkan untuk melihat aplikasi sistem.",
                                        "Focusing on user apps for safety. Open Sort & show to include system apps."
                                    )
                                },
                                tone = AmTone.PRIMARY,
                                icon = Icons.Rounded.Shield
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (entries != null) {
                        item(key = "st_sort_row") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = amL(en, "${filtered.size} ditampilkan", "${filtered.size} shown"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showSortSheet = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCustomView) cs.primary.copy(alpha = 0.14f) else settingsControlTrackColor(),
                                    border = BorderStroke(
                                        0.7.dp,
                                        if (isCustomView) cs.primary.copy(alpha = 0.46f) else cs.outlineVariant.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isCustomView) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(cs.primary)
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.SwapVert,
                                            contentDescription = null,
                                            tint = if (isCustomView) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = sortLabel,
                                            color = if (isCustomView) cs.primary else cs.onSurfaceVariant,
                                            fontSize = 11.3.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (entries == null) {
                        if (showColdSkeleton) {
                            item(key = "st_skel") {
                                val prog = scanProgress
                                val title = if (prog != null && prog.second > 0) {
                                    amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                                } else {
                                    amL(en, "Memindai pemicu startup…", "Scanning startup receivers…")
                                }
                                val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                                AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "st_empty") {
                            AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                        }
                    } else if (sortMode == "name" && showSystem) {
                        val userItems = filtered.filter { !it.core.isSystem }
                        val sysItems = filtered.filter { it.core.isSystem }
                        if (userItems.isNotEmpty()) {
                            item(key = "hdr_user") {
                                StartupSectionHeader(
                                    title = amL(en, "Aplikasi pengguna", "User apps"),
                                    count = userItems.size
                                )
                            }
                            itemsIndexed(items = userItems, key = { _, it -> "u_${it.core.packageName}" }) { idx, entry ->
                                StartupAppRow(
                                    entry = entry,
                                    index = idx,
                                    lastIndex = userItems.lastIndex,
                                    isDuplicate = entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels,
                                    sortMode = sortMode,
                                    en = en,
                                    onClick = { selectedPkg = entry.core.packageName }
                                )
                            }
                        }
                        if (sysItems.isNotEmpty()) {
                            item(key = "hdr_sys") {
                                Spacer(Modifier.height(if (userItems.isNotEmpty()) 12.dp else 0.dp))
                                StartupSectionHeader(
                                    title = amL(en, "Aplikasi sistem", "System apps"),
                                    count = sysItems.size
                                )
                            }
                            itemsIndexed(items = sysItems, key = { _, it -> "s_${it.core.packageName}" }) { idx, entry ->
                                StartupAppRow(
                                    entry = entry,
                                    index = idx,
                                    lastIndex = sysItems.lastIndex,
                                    isDuplicate = entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels,
                                    sortMode = sortMode,
                                    en = en,
                                    onClick = { selectedPkg = entry.core.packageName }
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filtered,
                            key = { _, it -> it.core.packageName }
                        ) { idx, entry ->
                            StartupAppRow(
                                entry = entry,
                                index = idx,
                                lastIndex = filtered.lastIndex,
                                isDuplicate = entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels,
                                sortMode = sortMode,
                                en = en,
                                onClick = { selectedPkg = entry.core.packageName }
                            )
                        }
                    }
                }
            }
        }

        // Smooth Jump-to-Top FAB
        AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 22.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = amL(en, "Ke atas", "Scroll to top"), modifier = Modifier.size(20.dp))
            }
        }
    }

    // ── Sort & Show Bottom Sheet (`Urutkan & tampilkan`) ────────────────────
    if (showSortSheet) {
        val sortOptions = listOf(
            Triple("name", amL(en, "Nama (A–Z)", "Name (A–Z)"), amL(en, "Urutan abjad standar", "Standard alphabetical order")),
            Triple("active", amL(en, "Pemicu boot paling aktif", "Most active boot triggers"), amL(en, "Menampilkan aplikasi terberat di atas", "Brings heaviest boot apps to top")),
            Triple("early", amL(en, "Boot awal dulu", "Early boot first"), amL(en, "Yang bangun sebelum layar dibuka di atas", "Apps before unlock come first")),
            Triple("limited", amL(en, "Paling banyak dibatasi", "Most limited"), amL(en, "Tinjau aturan yang sedang dimatikan", "Review currently disabled rules"))
        )
        LynxModalBottomSheet(
            title = amL(en, "Urutkan & tampilkan", "Sort & show"),
            onDismiss = { showSortSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = amL(en, "Urutkan berdasarkan", "Sort by"),
                    color = cs.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        sortOptions.forEachIndexed { idx, (key, title, sub) ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 54.dp)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        sortMode = key
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(sub, color = cs.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.5.sp)
                                }
                                RadioButton(selected = sortMode == key, onClick = { sortMode = key })
                            }
                        }
                    }
                }

                Text(
                    text = amL(en, "Tampilkan di daftar", "Show in list"),
                    color = cs.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        StartupSheetSwitchRow(
                            title = amL(en, "Aplikasi sistem", "System apps"),
                            subtitle = amL(en, "Layanan bawaan Android & vendor", "Built-in Android & vendor services"),
                            checked = showSystem,
                            onCheckedChange = { showSystem = it }
                        )
                        SettingsInsetDivider(fullWidth = true)
                        StartupSheetSwitchRow(
                            title = amL(en, "Aplikasi inti (dilindungi)", "Core apps (protected)"),
                            subtitle = amL(en, "Setelan, telepon, dan Lynx", "Settings, phone, and Lynx"),
                            checked = showCore,
                            onCheckedChange = { showCore = it }
                        )
                        SettingsInsetDivider(fullWidth = true)
                        StartupSheetSwitchRow(
                            title = amL(en, "Sertakan khusus setelah diperbarui", "Include post-update only"),
                            subtitle = amL(en, "Matikan agar hanya menampilkan pemicu boot", "Turn off to show boot triggers only"),
                            checked = showPostUpdateOnly,
                            onCheckedChange = { showPostUpdateOnly = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            sortMode = "name"
                            showSystem = false
                            showCore = false
                            showPostUpdateOnly = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Reset", "Reset")) }
                    Button(
                        onClick = { showSortSheet = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Terapkan", "Apply"), fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }

    // ── Detail Full-Screen Overlay (1 switch = 1 real component!) ────────────
    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        val bootComps = entry.bootReceivers
        val updateComps = entry.updateReceivers
        val hasEnabledBoot = bootComps.any { it.isEnabled }
        val hasAnyDisabledOrRestricted = entry.disabledReceiverCount > 0 || entry.isBackgroundRestricted

        LynxFullScreenOverlay(
            title = entry.core.label,
            subtitle = amL(en, "Aturan startup & latar", "Startup & background rules"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) selectedPkg = null },
            bottomBar = {
                if (locked) {
                    FilledTonalButton(
                        onClick = { selectedPkg = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text(amL(en, "Tutup", "Close"), fontWeight = FontWeight.SemiBold) }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                if (isMutating) return@FilledTonalButton
                                isMutating = true
                                batchProgressFrac = 0f
                                batchProgressText = amL(en, "Memulihkan aturan…", "Restoring rules…")
                                scope.launch {
                                    try {
                                        val pkg = entry.core.packageName
                                        val toEnable = entry.receivers.filter { !it.isEnabled }
                                        val total = toEnable.size + if (entry.isBackgroundRestricted) 1 else 0
                                        var done = 0
                                        var okCnt = 0
                                        var failCnt = 0
                                        val succeededCls = mutableSetOf<String>()
                                        toEnable.forEach { r ->
                                            val res = AppManagerRepository.setReceiverEnabled(
                                                context, pkg, r.className, enabled = true, isDefaultEnabled = r.isDefaultEnabled
                                            )
                                            if (res.ok) { okCnt++; succeededCls.add(r.className) } else failCnt++
                                            done++
                                            batchProgressFrac = if (total > 0) done.toFloat() / total else 1f
                                            batchProgressText = amL(en, "Mengaktifkan $done/$total…", "Enabling $done/$total…")
                                        }
                                        var bgStillRestricted = entry.isBackgroundRestricted
                                        if (entry.isBackgroundRestricted) {
                                            val res = AppManagerRepository.setAppOpMode(context, pkg, AppOpKey.BG_RUN, AppOpMode.ALLOW)
                                            if (res.ok) { okCnt++; bgStillRestricted = false } else failCnt++
                                            done++
                                            batchProgressFrac = 1f
                                        }
                                        updateEntry(pkg) { cur ->
                                            cur.copy(
                                                isBackgroundRestricted = bgStillRestricted,
                                                receivers = cur.receivers.map { r ->
                                                    if (r.className in succeededCls) r.copy(isEnabled = true) else r
                                                }
                                            )
                                        }
                                        Toast.makeText(
                                            context,
                                            if (total == 0) amL(en, "Semua sudah aktif", "Already enabled")
                                            else amL(en, "$okCnt diterapkan · $failCnt gagal", "$okCnt applied · $failCnt failed"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } finally {
                                        isMutating = false
                                        batchProgressText = ""
                                        batchProgressFrac = null
                                    }
                                }
                            },
                            enabled = !isMutating && hasAnyDisabledOrRestricted,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(amL(en, "Pulihkan semua", "Restore all"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Button(
                            onClick = {
                                if (isMutating || !hasEnabledBoot) return@Button
                                isMutating = true
                                batchProgressFrac = 0f
                                batchProgressText = amL(en, "Mematikan pemicu boot…", "Disabling boot triggers…")
                                scope.launch {
                                    try {
                                        val pkg = entry.core.packageName
                                        val targets = bootComps.filter { it.isEnabled }
                                        val total = targets.size
                                        var done = 0
                                        var okCnt = 0
                                        var failCnt = 0
                                        val disabledCls = mutableSetOf<String>()
                                        targets.forEach { r ->
                                            val res = AppManagerRepository.setReceiverEnabled(context, pkg, r.className, enabled = false)
                                            if (res.ok) { okCnt++; disabledCls.add(r.className) } else failCnt++
                                            done++
                                            batchProgressFrac = if (total > 0) done.toFloat() / total else 1f
                                            batchProgressText = amL(en, "Membatasi $done/$total…", "Limiting $done/$total…")
                                        }
                                        updateEntry(pkg) { cur ->
                                            cur.copy(
                                                receivers = cur.receivers.map { r ->
                                                    if (r.className in disabledCls) r.copy(isEnabled = false) else r
                                                }
                                            )
                                        }
                                        Toast.makeText(
                                            context,
                                            amL(en, "$okCnt pemicu boot dimatikan · $failCnt gagal", "$okCnt boot triggers off · $failCnt failed"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } finally {
                                        isMutating = false
                                        batchProgressText = ""
                                        batchProgressFrac = null
                                    }
                                }
                            },
                            enabled = !isMutating && hasEnabledBoot,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(amL(en, "Matikan boot", "Disable boot"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(
                    pkg = entry.core.packageName,
                    label = entry.core.label,
                    isProtected = locked,
                    en = en
                )
                if (isMutating) {
                    LynxProgressCard(
                        title = batchProgressText.ifBlank { amL(en, "Menerapkan perubahan…", "Applying changes…") },
                        progress = batchProgressFrac
                    )
                }
                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Komponen inti sistem & Lynx dikunci otomatis agar panggilan, alarm, dan otomasi tetap aman.",
                            "Core system & Lynx components are locked so calls, alarms, and automation stay safe."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }

                // Background run restriction switch with honest side-effect description
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = amL(en, "Batasi jalan di latar", "Restrict background run"),
                                color = cs.onSurface,
                                fontSize = 13.8.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = amL(
                                    en,
                                    "Menahan aktivitas otomatis di latar belakang. Bisa menunda notifikasi atau sinkronisasi.",
                                    "Limits automatic background activity. May delay notifications or sync."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.4.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                        Switch(
                            checked = entry.isBackgroundRestricted,
                            enabled = !locked && !isMutating,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isMutating = true
                                batchProgressText = amL(en, "Menyimpan aturan latar…", "Updating background rule…")
                                scope.launch {
                                    try {
                                        val res = AppManagerRepository.setAppOpMode(
                                            context,
                                            entry.core.packageName,
                                            AppOpKey.BG_RUN,
                                            if (checked) AppOpMode.IGNORE else AppOpMode.ALLOW
                                        )
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        if (res.ok) updateEntry(entry.core.packageName) { it.copy(isBackgroundRestricted = checked) }
                                    } finally {
                                        isMutating = false
                                        batchProgressText = ""
                                    }
                                }
                            }
                        )
                    }
                }

                // Group 1: Boot triggers (1 switch = 1 unique className)
                if (bootComps.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = amL(en, "Saat perangkat menyala (${bootComps.size})", "On device boot (${bootComps.size})"),
                            color = cs.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (showTechClass) amL(en, "Sembunyikan teknis", "Hide technical") else amL(en, "Detail teknis", "Technical details"),
                            color = cs.primary,
                            fontSize = 11.2.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showTechClass = !showTechClass }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    ReceiverGroupCard(
                        receivers = bootComps,
                        showTechClass = showTechClass,
                        locked = locked,
                        busy = isMutating,
                        en = en,
                        onToggle = { r, checked ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isMutating = true
                            batchProgressText = amL(en, "Mengubah komponen…", "Updating component…")
                            scope.launch {
                                try {
                                    val res = AppManagerRepository.setReceiverEnabled(
                                        context, entry.core.packageName, r.className, checked, isDefaultEnabled = r.isDefaultEnabled
                                    )
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    if (res.ok) {
                                        updateEntry(entry.core.packageName) { cur ->
                                            cur.copy(receivers = cur.receivers.map { if (it.className == r.className) it.copy(isEnabled = checked) else it })
                                        }
                                    }
                                } finally {
                                    isMutating = false
                                    batchProgressText = ""
                                }
                            }
                        }
                    )
                }

                // Group 2: Post-update hooks (separated with clear amber warning!)
                if (updateComps.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = amL(en, "Setelah diperbarui (${updateComps.size})", "After app update (${updateComps.size})"),
                            color = cs.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (bootComps.isEmpty()) {
                            Text(
                                text = if (showTechClass) amL(en, "Sembunyikan teknis", "Hide technical") else amL(en, "Detail teknis", "Technical details"),
                                color = cs.primary,
                                fontSize = 11.2.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showTechClass = !showTechClass }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = sem.warn.copy(alpha = 0.13f),
                        border = BorderStroke(0.6.dp, sem.warn.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = sem.warn, modifier = Modifier.size(16.dp).padding(top = 1.dp))
                            Text(
                                text = amL(
                                    en,
                                    "Mematikan pemicu ini bisa mengganggu penjadwalan ulang widget, alarm, atau sinkronisasi setelah aplikasi diperbarui.",
                                    "Disabling this may disrupt widget, alarm, or sync rescheduling after app updates."
                                ),
                                color = sem.warn,
                                fontSize = 11.4.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                    }
                    ReceiverGroupCard(
                        receivers = updateComps,
                        showTechClass = showTechClass,
                        locked = locked,
                        busy = isMutating,
                        en = en,
                        onToggle = { r, checked ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isMutating = true
                            batchProgressText = amL(en, "Mengubah komponen…", "Updating component…")
                            scope.launch {
                                try {
                                    val res = AppManagerRepository.setReceiverEnabled(
                                        context, entry.core.packageName, r.className, checked, isDefaultEnabled = r.isDefaultEnabled
                                    )
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    if (res.ok) {
                                        updateEntry(entry.core.packageName) { cur ->
                                            cur.copy(receivers = cur.receivers.map { if (it.className == r.className) it.copy(isEnabled = checked) else it })
                                        }
                                    }
                                } finally {
                                    isMutating = false
                                    batchProgressText = ""
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    // ── Calm 3-Block Startup Backup Overlay (`/sdcard/Lynx/apps/`) ───────────
    if (showBackupOverlay) {
        LaunchedEffect(showBackupOverlay) {
            isLoadingBackups = true
            savedBackups = try {
                AppManagerRepository.listStartupBackups()
            } finally {
                isLoadingBackups = false
            }
        }
        val restrictedList = entries?.filter { it.isPartiallyRestricted }.orEmpty()
        var expandPreview by remember { mutableStateOf(false) }

        LynxFullScreenOverlay(
            title = amL(en, "Cadangan startup", "Startup backup"),
            subtitle = "/sdcard/Lynx/apps/",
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
                            if (isMutating || entries == null) return@Button
                            isMutating = true
                            batchProgressFrac = null
                            batchProgressText = amL(en, "Menyimpan cadangan…", "Saving backup…")
                            scope.launch {
                                try {
                                    val res = AppManagerRepository.exportStartupBackup(context, entries.orEmpty())
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_LONG).show()
                                    savedBackups = AppManagerRepository.listStartupBackups()
                                } finally {
                                    isMutating = false
                                    batchProgressText = ""
                                }
                            }
                        },
                        enabled = !isMutating && entries != null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Simpan cadangan", "Save backup"), maxLines = 1)
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandPreview = !expandPreview }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (entries == null) amL(en, "Memindai aturan…", "Scanning rules…")
                                    else amL(en, "${restrictedList.size} aplikasi dibatasi", "${restrictedList.size} apps limited"),
                                    color = cs.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = amL(en, "Ketuk untuk ${if (expandPreview) "ringkas" else "lihat pratinjau"}", "Tap to ${if (expandPreview) "collapse" else "preview"}"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.4.sp
                                )
                            }
                            Icon(if (expandPreview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
                        }
                        androidx.compose.animation.AnimatedVisibility(visible = expandPreview) {
                            Column(Modifier.padding(bottom = 8.dp)) {
                                SettingsInsetDivider(fullWidth = true)
                                if (restrictedList.isEmpty()) {
                                    Text(
                                        amL(en, "Belum ada aturan startup yang dibatasi.", "No startup rules are currently limited."),
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.6.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                } else {
                                    restrictedList.take(12).forEachIndexed { idx, e ->
                                        if (idx > 0) SettingsInsetDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AppIconImage(e.core.packageName, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
                                            Text(e.core.label, color = cs.onSurface, fontSize = 12.6.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = buildList {
                                                    if (e.disabledReceiverCount > 0) add(amL(en, "${e.disabledReceiverCount} mati", "${e.disabledReceiverCount} off"))
                                                    if (e.isBackgroundRestricted) add(amL(en, "latar", "bg"))
                                                }.joinToString(" · "),
                                                color = sem.warn,
                                                fontSize = 10.6.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                    if (restrictedList.size > 12) {
                                        Text(
                                            amL(en, "+${restrictedList.size - 12} aplikasi lainnya", "+${restrictedList.size - 12} more apps"),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.2.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Text(
                    text = amL(
                        en,
                        "Saat dipulihkan di ROM baru, hanya aplikasi yang sudah terpasang yang akan diterapkan.",
                        "When restoring on a new ROM, only installed apps will be applied."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.6.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                if (isMutating) {
                    LynxProgressCard(title = batchProgressText.ifBlank { amL(en, "Memproses…", "Processing…") }, progress = batchProgressFrac)
                }
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(amL(en, "Cadangan tersimpan", "Saved backups"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${savedBackups?.size ?: 0}", color = cs.onSurfaceVariant, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                val list = savedBackups
                if (isLoadingBackups || list == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 2, showIcon = true) }
                    }
                } else if (list.isEmpty()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            amL(en, "Belum ada cadangan startup di /sdcard/Lynx/apps/.", "No startup backups in /sdcard/Lynx/apps/ yet."),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    SettingsGroupCard {
                        list.forEachIndexed { idx, file ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            val dateFmt = remember(file.lastModifiedMs, en) {
                                SimpleDateFormat("dd MMM yyyy, HH:mm", if (en) Locale.ENGLISH else Locale.forLanguageTag("id-ID"))
                                    .format(Date(file.lastModifiedMs))
                            }
                            val sz = if (file.sizeBytes >= 1024L) String.format(Locale.US, "%.1f KB", file.sizeBytes / 1024f) else "${file.sizeBytes} B"
                            val meta = buildList {
                                if (file.androidRelease.isNotBlank()) add("Android ${file.androidRelease}")
                                if (file.appCount != null) add(amL(en, "${file.appCount} aplikasi", "${file.appCount} apps"))
                                add(sz)
                            }.joinToString(" · ")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isMutating) {
                                        scope.launch {
                                            val payload = AppManagerRepository.readStartupBackupFile(file)
                                            if (payload == null) {
                                                Toast.makeText(context, amL(en, "Berkas cadangan tidak valid.", "Invalid backup file."), Toast.LENGTH_SHORT).show()
                                            } else {
                                                pendingImportName = file.name
                                                pendingImport = payload
                                            }
                                        }
                                    }
                                    .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Description, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(17.dp)) }
                                Column(Modifier.weight(1f)) {
                                    Text(dateFmt, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(meta, color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = { AppManagerRepository.shareStartupBackupFile(context, file, en) },
                                    modifier = Modifier.size(44.dp)
                                ) { Icon(Icons.Rounded.Share, amL(en, "Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp)) }
                                IconButton(
                                    onClick = { backupToDelete = file },
                                    modifier = Modifier.size(44.dp)
                                ) { Icon(Icons.Rounded.DeleteOutline, amL(en, "Hapus", "Delete"), tint = cs.error, modifier = Modifier.size(18.dp)) }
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
            message = amL(en, "Berkas ${file.name} akan dihapus dari /sdcard/Lynx/apps/.", "${file.name} will be deleted from /sdcard/Lynx/apps/."),
            confirmLabel = amL(en, "Hapus", "Delete"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = {
                backupToDelete = null
                scope.launch {
                    val ok = AppManagerRepository.deleteStartupBackupFile(file.name)
                    Toast.makeText(context, if (ok) amL(en, "Cadangan dihapus", "Backup deleted") else amL(en, "Gagal menghapus", "Delete failed"), Toast.LENGTH_SHORT).show()
                    savedBackups = AppManagerRepository.listStartupBackups()
                }
            },
            onDismiss = { backupToDelete = null }
        )
    }

    // ── Import Review Overlay ────────────────────────────────────────────────
    pendingImport?.let { payload ->
        var diff by remember(payload) { mutableStateOf<List<StartupRestoreDiffItem>?>(null) }
        val checked = remember(payload) { mutableStateMapOf<String, Boolean>() }

        LaunchedEffect(payload) {
            val installed = withContext(Dispatchers.IO) { LynxAppCatalog.getApps(context, forceRefresh = false) }
            val built = AppManagerRepository.buildStartupRestoreDiff(
                payload = payload,
                currentEntries = entries.orEmpty(),
                installedPackages = installed.map { it.packageName }.toSet(),
                appLabels = installed.associate { it.packageName to it.label }
            )
            AppIconLoader.preload(context, built.map { it.pkg }.distinct())
            built.forEach { checked[it.pkg] = it.status == StartupDiffStatus.CHANGED }
            diff = built
        }
        val items = diff
        val selected = items.orEmpty().filter { checked[it.pkg] == true && it.status != StartupDiffStatus.SKIP_NOT_INSTALLED }
        val skipped = items.orEmpty().count { it.status == StartupDiffStatus.SKIP_NOT_INSTALLED }

        LynxFullScreenOverlay(
            title = amL(en, "Tinjau sebelum memulihkan", "Review before restoring"),
            subtitle = pendingImportName,
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) pendingImport = null },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { pendingImport = null },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Batal", "Cancel")) }
                    Button(
                        onClick = {
                            if (isMutating || selected.isEmpty()) return@Button
                            isMutating = true
                            batchProgressFrac = 0f
                            batchProgressText = amL(en, "Memulai pemulihan…", "Starting restore…")
                            scope.launch {
                                try {
                                    val (ok, fail, sk) = AppManagerRepository.applySelectedStartupRestore(context, selected) { done, total, lbl ->
                                        batchProgressFrac = if (total > 0) done.toFloat() / total else null
                                        batchProgressText = if (lbl.isNotBlank()) amL(en, "Menerapkan $done/$total · $lbl", "Applying $done/$total · $lbl") else amL(en, "Menyelesaikan…", "Finishing…")
                                    }
                                    pendingImport = null
                                    showBackupOverlay = false
                                    Toast.makeText(context, amL(en, "$ok diterapkan · $fail gagal · ${sk + skipped} dilewati", "$ok applied · $fail failed · ${sk + skipped} skipped"), Toast.LENGTH_LONG).show()
                                    loadStartup(force = false)
                                } finally {
                                    isMutating = false
                                    batchProgressText = ""
                                    batchProgressFrac = null
                                }
                            }
                        },
                        enabled = !isMutating && selected.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Pulihkan (${selected.size})", "Restore (${selected.size})"), maxLines = 1) }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isMutating) {
                    LynxProgressCard(title = batchProgressText, progress = batchProgressFrac)
                }
                if (items == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 4, showIcon = true) }
                    }
                } else {
                    SettingsGroupCard {
                        items.forEachIndexed { idx, item ->
                            if (idx > 0) SettingsInsetDivider()
                            val canToggle = item.status != StartupDiffStatus.SKIP_NOT_INSTALLED
                            val isOn = checked[item.pkg] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = canToggle && !isMutating) { checked[item.pkg] = !isOn }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (isOn && canToggle) cs.primary else settingsControlTrackColor().copy(alpha = if (canToggle) 1f else 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) { if (isOn && canToggle) Icon(Icons.Rounded.Check, null, tint = cs.onPrimary, modifier = Modifier.size(15.dp)) }
                                AppIconImage(item.pkg, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(item.label, color = if (canToggle) cs.onSurface else cs.onSurfaceVariant, fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (en) item.detailEn else item.detailId, color = if (canToggle) cs.onSurfaceVariant else sem.warn, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                val (bg, fg, lbl) = when (item.status) {
                                    StartupDiffStatus.CHANGED -> Triple(cs.primaryContainer, cs.onPrimaryContainer, amL(en, "Berubah", "Changed"))
                                    StartupDiffStatus.SAME -> Triple(settingsControlTrackColor(), cs.onSurfaceVariant, amL(en, "Sama", "Same"))
                                    StartupDiffStatus.SKIP_NOT_INSTALLED -> Triple(sem.warn.copy(alpha = 0.16f), sem.warn, amL(en, "Dilewati", "Skipped"))
                                }
                                Box(Modifier.clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                    Text(lbl, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupSectionHeader(title: String, count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = cs.primary,
            fontSize = 11.8.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = count.toString(),
            color = cs.onSurfaceVariant,
            fontSize = 10.8.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StartupSheetSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.5.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StartupAppRow(
    entry: StartupAppEntry,
    index: Int,
    lastIndex: Int,
    isDuplicate: Boolean,
    sortMode: String,
    en: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val bootTotal = entry.bootReceivers.size
    val bootOff = entry.disabledBootCount
    val anyOff = entry.disabledReceiverCount
    val disabledRules = anyOff + if (entry.isBackgroundRestricted) 1 else 0
    val (badgeTone, badgeText) = when {
        entry.core.isCoreProtected -> AmTone.PRIMARY to amL(en, "Inti", "Core")
        (bootOff > 0 || anyOff > 0) && entry.isBackgroundRestricted -> AmTone.WARN to amL(en, "Boot & latar", "Boot & bg")
        bootTotal > 0 && bootOff == bootTotal -> AmTone.WARN to amL(en, "Boot mati", "Boot off")
        bootOff > 0 -> AmTone.WARN to "$bootOff/$bootTotal ${amL(en, "mati", "off")}"
        anyOff > 0 -> AmTone.WARN to amL(en, "$anyOff mati", "$anyOff off")
        entry.isBackgroundRestricted -> AmTone.WARN to amL(en, "Latar dibatasi", "Bg limited")
        else -> AmTone.OK to amL(en, "Aktif", "Active")
    }
    val sub = buildAnnotatedString {
        append(if (entry.core.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User"))
        if (entry.hasEarlyBoot) {
            append(" · ")
            val earlyColor = if (entry.hasEnabledEarlyBoot && !entry.core.isCoreProtected) sem.warn else cs.onSurfaceVariant
            withStyle(
                SpanStyle(
                    color = earlyColor,
                    fontWeight = if (entry.hasEnabledEarlyBoot && !entry.core.isCoreProtected) FontWeight.SemiBold else FontWeight.Normal
                )
            ) {
                append(amL(en, "Boot awal", "Early boot"))
            }
        }
        append(" · ")
        when {
            sortMode == "active" && bootTotal > 0 ->
                append(amL(en, "${entry.enabledBootCount}/$bootTotal boot aktif", "${entry.enabledBootCount}/$bootTotal boot active"))
            sortMode == "limited" ->
                append(amL(en, "$disabledRules aturan mati", "$disabledRules rules off"))
            else ->
                append(amL(en, "${entry.receivers.size} pemicu", "${entry.receivers.size} triggers"))
        }
        if (entry.isBackgroundRestricted && sortMode != "limited") {
            append(" · ")
            append(amL(en, "Latar", "Bg"))
        }
    }
    AmGroupItemSurface(index = index, lastIndex = lastIndex) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 58.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AmAppAvatar(packageName = entry.core.packageName, size = 34.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.core.label,
                    color = cs.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sub,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isDuplicate) {
                    Text(
                        text = entry.core.packageName,
                        color = cs.onSurfaceVariant.copy(alpha = 0.76f),
                        fontSize = 10.2.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AmPill(text = badgeText, tone = badgeTone)
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiverGroupCard(
    receivers: List<BootReceiverEntry>,
    showTechClass: Boolean,
    locked: Boolean,
    busy: Boolean,
    en: Boolean,
    onToggle: (BootReceiverEntry, Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            receivers.forEachIndexed { rIdx, r ->
                if (rIdx > 0) SettingsInsetDivider(fullWidth = true)
                val humanTitle = AppManagerRepository.humanizeReceiverLabel(r.className, en)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = humanTitle,
                            color = cs.onSurface,
                            fontSize = 13.4.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            r.actions.distinct().forEach { act ->
                                val isEarly = act == "LOCKED_BOOT_COMPLETED"
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isEarly) sem.warn.copy(alpha = 0.14f) else settingsControlTrackColor())
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = AppManagerRepository.humanizeTriggerAction(act, en),
                                        color = if (isEarly) sem.warn else cs.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(visible = showTechClass) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(settingsControlTrackColor())
                                    .padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = r.className,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    lineHeight = 13.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    r.actions.distinct().forEach { act ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = act,
                                                color = cs.onSurfaceVariant,
                                                fontSize = 9.3.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (!r.isDefaultEnabled) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(sem.warn.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = amL(en, "bawaan: nonaktif", "default: off"),
                                                color = sem.warn,
                                                fontSize = 9.3.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Switch(
                        checked = r.isEnabled,
                        enabled = !locked && !busy,
                        onCheckedChange = { onToggle(r, it) }
                    )
                }
            }
        }
    }
}
