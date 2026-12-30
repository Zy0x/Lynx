package com.noir.lynx.feature.appmanager.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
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
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.CoreAppInfo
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
import com.noir.lynx.feature.appmanager.model.FreezeBackupFileSummary
import com.noir.lynx.feature.appmanager.model.FreezeDiffStatus
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.FreezeRestoreDiffItem
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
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
 * Bekukan aplikasi — Matches approved `freeze_apps_1to1.html`:
 * - Honest title (`Bekukan aplikasi`, zero `debloat` jargon)
 * - Pinned header/search/chips + `↑` FAB, safe user-only default & User/System grouping
 * - System-app warning + confirmation dialog before freezing a non-core system app
 * - Duplicate label disambiguation (`packageName` hint)
 * - Calm 3-block `/sdcard/Lynx/apps/` Backup overlay (zero raw JSON!) + Import Review overlay
 * - Safe bounded stream read (`LynxStoragePaths.readStreamTextBounded`) & dynamic `isProtected` check
 */
@Composable
internal fun FreezeSubpage(
    catalogApps: List<CoreAppInfo>,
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
    var showSortSheet by remember { mutableStateOf(false) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }
    var confirmSystemFreeze by remember { mutableStateOf<CoreAppInfo?>(null) }

    // Backup & review state
    var showBackupOverlay by remember { mutableStateOf(false) }
    var savedBackups by remember { mutableStateOf<List<FreezeBackupFileSummary>?>(null) }
    var isLoadingBackups by remember { mutableStateOf(false) }
    var backupToDelete by remember { mutableStateOf<FreezeBackupFileSummary?>(null) }
    var pendingImport by remember { mutableStateOf<FreezeListPayload?>(null) }
    var pendingImportName by remember { mutableStateOf("") }

    fun loadCatalog(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            try {
                LynxAppCatalog.getApps(
                    context = context,
                    forceRefresh = force,
                    onProgress = { done, total -> scope.launch { scanProgress = done to total } }
                )
            } finally {
                scanProgress = null
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (catalogApps.isEmpty()) loadCatalog(force = false)
    }

    BackHandler(enabled = selectedPkg == null && !showSortSheet && !showBackupOverlay && pendingImport == null && confirmSystemFreeze == null) {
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
                Toast.makeText(context, amL(en, "Berkas tidak bisa dibaca atau melebihi 512 KB.", "Unable to read file or exceeds 512 KB."), Toast.LENGTH_SHORT).show()
                return@launch
            }
            val parsed = AppManagerRepository.parseFreezeListJson(raw).getOrNull()
            if (parsed == null || parsed.packages.isEmpty()) {
                Toast.makeText(context, amL(en, "Daftar tidak berisi paket yang valid.", "List contains no valid packages."), Toast.LENGTH_SHORT).show()
            } else {
                pendingImportName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "cadangan.json" } ?: "cadangan.json"
                pendingImport = parsed
            }
        }
    }

    val userTotal = remember(catalogApps) { catalogApps.count { !it.isSystem } }
    val sysTotal = remember(catalogApps) { catalogApps.count { it.isSystem } }
    val duplicateLabels = remember(catalogApps) {
        catalogApps.groupingBy { it.label.trim().lowercase(Locale.ROOT) }.eachCount().filterValues { it > 1 }.keys
    }
    val scopeApps = remember(catalogApps, showSystem, showCore) {
        catalogApps.filter { (showSystem || !it.isSystem) && (showCore || !it.isCoreProtected) }
    }
    val chipFrozenCount = remember(scopeApps) { scopeApps.count { !it.isEnabled } }
    val chipSuspendedCount = remember(scopeApps) { scopeApps.count { it.isEnabled && it.isSuspended } }
    val pausedInScope = remember(scopeApps) { scopeApps.count { !it.isEnabled || it.isSuspended } }

    val filtered = remember(scopeApps, query, filter, sortMode) {
        val q = query.trim().lowercase(Locale.ROOT)
        val list = scopeApps.filter { app ->
            val matchQ = q.isEmpty() || app.label.lowercase(Locale.ROOT).contains(q) || app.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "frz" -> !app.isEnabled
                "sus" -> app.isEnabled && app.isSuspended
                "act" -> app.isEnabled && !app.isSuspended
                else -> true
            }
            matchQ && matchF
        }
        when (sortMode) {
            "size" -> list.sortedWith(compareByDescending<CoreAppInfo> { it.apkSizeBytes }.thenBy { it.label.lowercase(Locale.ROOT) })
            "frozen" -> list.sortedWith(compareBy<CoreAppInfo> { it.isEnabled && !it.isSuspended }.thenBy { it.label.lowercase(Locale.ROOT) })
            else -> list.sortedWith(compareBy<CoreAppInfo> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
        }
    }
    val isCustomView = sortMode != "name" || showSystem || showCore
    val sortLabel = remember(sortMode, showSystem, en) {
        val base = when (sortMode) {
            "size" -> amL(en, "Ukuran terbesar", "Largest first")
            "frozen" -> amL(en, "Nonaktif dulu", "Frozen first")
            else -> amL(en, "Urutkan", "Sort")
        }
        if (showSystem) "$base · ${amL(en, "+ Sistem", "+ System")}" else base
    }

    PreloadAppIcons(filtered.take(40).map { it.packageName })

    val showScrollTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 || listState.firstVisibleItemScrollOffset > 120 }
    }
    val showColdSkeleton = rememberDelayedLoading(isLoading, catalogApps.isEmpty())
    val selectedApp = remember(catalogApps, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        catalogApps.firstOrNull { it.packageName == pkg }
    }

    val warnFg = if (isDark) sem.warn else sem.onWarnContainer
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = if (isDark) cs.background else cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Bekukan aplikasi", "Freeze apps"),
                        subtitle = if (catalogApps.isNotEmpty()) {
                            if (showSystem) amL(en, "$userTotal pengguna · $sysTotal sistem", "$userTotal user · $sysTotal system")
                            else amL(en, "$userTotal pengguna · $pausedInScope nonaktif", "$userTotal user · $pausedInScope paused")
                        } else amL(en, "Memuat daftar aplikasi…", "Loading apps…"),
                        onBack = onBack,
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.AcUnit,
                        categoryAccent = cs.primary,
                        containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
                        showDivider = false,
                        actions = {
                            IconButton(onClick = { showBackupOverlay = true }, enabled = !isMutating, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.Save, amL(en, "Cadangan bekukan", "Freeze backup"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                            AmRefreshIconButton(isRefreshing = isLoading, enabled = !isMutating, contentDescription = amL(en, "Segarkan", "Refresh"), onClick = { loadCatalog(force = true) })
                        }
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AmSearchBar(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = amL(en, "Cari aplikasi atau paket…", "Search app or package…"),
                            clearContentDescription = amL(en, "Bersihkan", "Clear"),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        AmChipStrip(
                            items = listOf(
                                "all" to amL(en, "Semua", "All"),
                                "frz" to amL(en, "Dibekukan ($chipFrozenCount)", "Frozen ($chipFrozenCount)"),
                                "sus" to amL(en, "Ditangguhkan ($chipSuspendedCount)", "Suspended ($chipSuspendedCount)"),
                                "act" to amL(en, "Aktif", "Active")
                            ),
                            selected = filter,
                            onSelect = { filter = it }
                        )
                    }
                    LynxIndeterminateStrip(visible = (isLoading && catalogApps.isNotEmpty()) || isMutating)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f), thickness = 0.6.dp)
                }
            }

            LynxPullToRefreshBox(
                isRefreshing = isLoading && catalogApps.isNotEmpty(),
                onRefresh = { loadCatalog(force = true) },
                enabled = selectedApp == null && !showSortSheet && !showBackupOverlay && !isMutating,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp + navBottom)
                ) {
                    item(key = "fr_banner") {
                        AmBanner(
                            text = amL(
                                en,
                                "Membekukan tidak menghapus data dan dapat dikembalikan kapan saja. Simpan cadangan agar mudah dipulihkan setelah pembaruan ROM.",
                                "Freezing keeps app data intact and is reversible. Save a backup to restore after ROM updates."
                            ),
                            tone = AmTone.PRIMARY,
                            icon = Icons.Rounded.AcUnit
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    if (catalogApps.isNotEmpty()) {
                        item(key = "fr_sort_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(amL(en, "${filtered.size} ditampilkan", "${filtered.size} shown"), color = cs.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                                Spacer(Modifier.weight(1f))
                                Surface(
                                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showSortSheet = true },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCustomView) cs.primary.copy(alpha = 0.14f) else settingsControlTrackColor(),
                                    border = BorderStroke(0.7.dp, if (isCustomView) cs.primary.copy(alpha = 0.46f) else cs.outlineVariant.copy(alpha = 0.35f)),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (isCustomView) Box(Modifier.size(6.dp).clip(CircleShape).background(cs.primary))
                                        Icon(Icons.Rounded.SwapVert, null, tint = if (isCustomView) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                        Text(sortLabel, color = if (isCustomView) cs.primary else cs.onSurfaceVariant, fontSize = 11.3.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    if (catalogApps.isEmpty()) {
                        if (showColdSkeleton) {
                            item(key = "fr_skel") {
                                val prog = scanProgress
                                val title = if (prog != null && prog.second > 0) amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…") else amL(en, "Memuat katalog aplikasi…", "Loading app catalog…")
                                val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                                AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "fr_empty") { AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps.")) }
                    } else if (sortMode == "name" && showSystem) {
                        val userItems = filtered.filter { !it.isSystem }
                        val sysItems = filtered.filter { it.isSystem }
                        if (userItems.isNotEmpty()) {
                            item(key = "fr_hdr_user") { AmListSectionHeader(amL(en, "Aplikasi pengguna", "User apps"), userItems.size) }
                            itemsIndexed(userItems, key = { _, it -> "fu_${it.packageName}" }) { idx, app ->
                                FreezeAppRow(app, idx, userItems.lastIndex, app.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) { selectedPkg = app.packageName }
                            }
                        }
                        if (sysItems.isNotEmpty()) {
                            item(key = "fr_hdr_sys") {
                                Spacer(Modifier.height(if (userItems.isNotEmpty()) 12.dp else 0.dp))
                                AmListSectionHeader(amL(en, "Aplikasi sistem", "System apps"), sysItems.size)
                            }
                            itemsIndexed(sysItems, key = { _, it -> "fs_${it.packageName}" }) { idx, app ->
                                FreezeAppRow(app, idx, sysItems.lastIndex, app.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) { selectedPkg = app.packageName }
                            }
                        }
                    } else {
                        itemsIndexed(filtered, key = { _, it -> it.packageName }) { idx, app ->
                            FreezeAppRow(app, idx, filtered.lastIndex, app.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) { selectedPkg = app.packageName }
                        }
                    }
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 22.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer,
                shape = RoundedCornerShape(14.dp)
            ) { Icon(Icons.Rounded.ArrowUpward, amL(en, "Ke atas", "Scroll to top"), modifier = Modifier.size(20.dp)) }
        }
    }

    // ── Sort & Show Sheet ───────────────────────────────────────────────────
    if (showSortSheet) {
        val sortOptions = listOf(
            Triple("name", amL(en, "Nama (A–Z)", "Name (A–Z)"), amL(en, "Urutan abjad standar", "Standard alphabetical order")),
            Triple("size", amL(en, "Ukuran terbesar dulu", "Largest first"), amL(en, "Cari aplikasi paling besar", "Find biggest apps")),
            Triple("frozen", amL(en, "Dibekukan dulu", "Frozen first"), amL(en, "Tinjau aplikasi yang nonaktif", "Review frozen & suspended apps"))
        )
        LynxModalBottomSheet(title = amL(en, "Urutkan & tampilkan", "Sort & show"), onDismiss = { showSortSheet = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(amL(en, "Urutkan berdasarkan", "Sort by"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp))
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        sortOptions.forEachIndexed { idx, (key, title, sub) ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            Row(
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 54.dp).clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    sortMode = key
                                }.padding(horizontal = 14.dp, vertical = 9.dp),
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
                Text(amL(en, "Tampilkan di daftar", "Show in list"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp))
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        AmSheetSwitchRow(amL(en, "Aplikasi sistem", "System apps"), amL(en, "Layanan bawaan Android & vendor", "Built-in Android & vendor services"), showSystem) { showSystem = it }
                        SettingsInsetDivider(fullWidth = true)
                        AmSheetSwitchRow(amL(en, "Aplikasi inti (dilindungi)", "Core apps (protected)"), amL(en, "Setelan, telepon, dan Lynx", "Settings, phone, and Lynx"), showCore) { showCore = it }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { sortMode = "name"; showSystem = false; showCore = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(amL(en, "Reset", "Reset")) }
                    Button(onClick = { showSortSheet = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)) { Text(amL(en, "Terapkan", "Apply"), fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }

    // ── App Action Sheet ────────────────────────────────────────────────────
    selectedApp?.let { app ->
        val locked = app.isCoreProtected || AppManagerRepository.isProtected(context, app.packageName)
        LynxModalBottomSheet(
            title = app.label,
            subtitle = if (locked) amL(en, "Aplikasi inti", "Core app") else if (app.isSystem) amL(en, "Aplikasi sistem", "System app") else amL(en, "Aplikasi pengguna", "User app"),
            onDismiss = { selectedPkg = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (locked) {
                    AmBanner(
                        text = amL(en, "Aplikasi inti sistem & Lynx dikunci otomatis agar perangkat tetap dapat menyala normal.", "Core system apps and Lynx are locked to keep the device booting safely."),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                    FilledTonalButton(onClick = { selectedPkg = null }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(amL(en, "Tutup", "Close"))
                    }
                } else {
                    AmAppSummaryCard(pkg = app.packageName, label = app.label, isProtected = false, en = en, iconSize = 38.dp)
                    if (app.isSystem) {
                        AmBanner(
                            text = amL(en, "Ini aplikasi sistem. Membekukannya bisa menghentikan fitur terkait (mis. suara, kamera, atau NFC) sampai diaktifkan kembali.", "This is a system app. Freezing it may disable related features (e.g. speech, camera, or NFC) until restored."),
                            tone = AmTone.WARN,
                            icon = Icons.Rounded.WarningAmber
                        )
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = amL(en, "Membekukan menyembunyikan ikon & menghentikan aplikasi penuh. Menangguhkan membiarkan ikon tetap terlihat namun dijeda sementara.", "Freezing hides and stops the app completely. Suspending keeps the icon visible while pausing use."),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                    val isActive = app.isEnabled && !app.isSuspended
                    if (isActive) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isMutating = true
                                    scope.launch {
                                        try {
                                            val res = AppManagerRepository.suspendApp(context, app.packageName)
                                            selectedPkg = null
                                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        } finally { isMutating = false }
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text(amL(en, "Tangguhkan", "Suspend"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Button(
                                onClick = {
                                    if (app.isSystem) {
                                        confirmSystemFreeze = app
                                    } else {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isMutating = true
                                        scope.launch {
                                            try {
                                                val res = AppManagerRepository.freezeApp(context, app.packageName)
                                                selectedPkg = null
                                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                            } finally { isMutating = false }
                                        }
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text(amL(en, "Bekukan", "Freeze"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { selectedPkg = null }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text(amL(en, "Batal", "Cancel"), color = cs.onSurfaceVariant)
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isMutating = true
                                    scope.launch {
                                        try {
                                            val res = AppManagerRepository.restoreApp(
                                                context = context,
                                                pkg = app.packageName,
                                                currentlyDisabled = !app.isEnabled,
                                                currentlySuspended = app.isSuspended
                                            )
                                            selectedPkg = null
                                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        } finally { isMutating = false }
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text(amL(en, "Aktifkan kembali", "Restore app"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
    }

    confirmSystemFreeze?.let { sysApp ->
        LynxConfirmDialog(
            title = amL(en, "Bekukan ${sysApp.label}?", "Freeze ${sysApp.label}?"),
            message = amL(en, "Aplikasi ini bagian dari sistem. Anda tetap dapat mengaktifkannya kembali kapan saja dari daftar Dibekukan.", "This is a system app. You can restore it anytime from the Frozen list."),
            confirmLabel = amL(en, "Bekukan", "Freeze"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.WarningAmber,
            onConfirm = {
                confirmSystemFreeze = null
                isMutating = true
                scope.launch {
                    try {
                        val res = AppManagerRepository.freezeApp(context, sysApp.packageName)
                        selectedPkg = null
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    } finally { isMutating = false }
                }
            },
            onDismiss = { confirmSystemFreeze = null }
        )
    }

    // ── Calm 3-Block Freeze Backup Overlay (`/sdcard/Lynx/apps/`) ───────────
    if (showBackupOverlay) {
        LaunchedEffect(showBackupOverlay) {
            isLoadingBackups = true
            savedBackups = try { AppManagerRepository.listFreezeBackups() } finally { isLoadingBackups = false }
        }
        val pausedList = catalogApps.filter { !it.isCoreProtected && (!it.isEnabled || it.isSuspended) }
        var expandPreview by remember { mutableStateOf(false) }

        LynxFullScreenOverlay(
            title = amL(en, "Cadangan bekukan", "Freeze backup"),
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
                            if (isMutating) return@Button
                            isMutating = true
                            batchProgressFrac = null
                            batchProgressText = amL(en, "Menyimpan cadangan…", "Saving backup…")
                            scope.launch {
                                try {
                                    val res = AppManagerRepository.exportFreezeBackup(context, catalogApps)
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_LONG).show()
                                    savedBackups = AppManagerRepository.listFreezeBackups()
                                } finally { isMutating = false; batchProgressText = "" }
                            }
                        },
                        enabled = !isMutating && catalogApps.isNotEmpty(),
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
                Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { expandPreview = !expandPreview }.padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(amL(en, "${pausedList.size} aplikasi nonaktif", "${pausedList.size} apps paused"), color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(amL(en, "Ketuk untuk ${if (expandPreview) "meringkas" else "lihat pratinjau"}", "Tap to ${if (expandPreview) "collapse" else "preview"}"), color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                            }
                            Icon(if (expandPreview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
                        }
                        androidx.compose.animation.AnimatedVisibility(visible = expandPreview) {
                            Column(Modifier.padding(bottom = 8.dp)) {
                                SettingsInsetDivider(fullWidth = true)
                                if (pausedList.isEmpty()) {
                                    Text(amL(en, "Belum ada aplikasi yang dibekukan atau ditangguhkan.", "No apps are currently frozen or suspended."), color = cs.onSurfaceVariant, fontSize = 11.6.sp, modifier = Modifier.padding(14.dp))
                                } else {
                                    pausedList.take(12).forEachIndexed { idx, a ->
                                        if (idx > 0) SettingsInsetDivider()
                                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            AppIconImage(a.packageName, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
                                            Text(a.label, color = cs.onSurface, fontSize = 12.6.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            AmPill(text = if (!a.isEnabled) amL(en, "Beku", "Frozen") else amL(en, "Jeda", "Suspended"), tone = AmTone.WARN)
                                        }
                                    }
                                    if (pausedList.size > 12) {
                                        Text(amL(en, "+${pausedList.size - 12} aplikasi lainnya", "+${pausedList.size - 12} more apps"), color = cs.onSurfaceVariant, fontSize = 11.2.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                Text(
                    amL(en, "Saat dipulihkan di ROM baru, hanya aplikasi yang sudah terpasang yang akan diterapkan. Aplikasi inti selalu dilewati.", "When restoring on a new ROM, only installed apps will be applied. Core apps are always skipped."),
                    color = cs.onSurfaceVariant, fontSize = 11.6.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp)
                )
                if (isMutating) LynxProgressCard(title = batchProgressText.ifBlank { amL(en, "Memproses…", "Processing…") }, progress = batchProgressFrac)
                AmListSectionHeader(amL(en, "Cadangan tersimpan", "Saved backups"), savedBackups?.size ?: 0)
                val list = savedBackups
                if (isLoadingBackups || list == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 2, showIcon = true) }
                    }
                } else if (list.isEmpty()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(amL(en, "Belum ada cadangan bekukan di /sdcard/Lynx/apps/.", "No freeze backups in /sdcard/Lynx/apps/ yet."), color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    }
                } else {
                    SettingsGroupCard {
                        list.forEachIndexed { idx, file ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            val dateFmt = remember(file.lastModifiedMs, en) {
                                SimpleDateFormat("dd MMM yyyy, HH:mm", if (en) Locale.ENGLISH else Locale.forLanguageTag("id-ID")).format(Date(file.lastModifiedMs))
                            }
                            val sz = if (file.sizeBytes >= 1024L) String.format(Locale.US, "%.1f KB", file.sizeBytes / 1024f) else "${file.sizeBytes} B"
                            val meta = buildList {
                                if (file.androidRelease.isNotBlank()) add("Android ${file.androidRelease}")
                                if (file.appCount != null) add(amL(en, "${file.appCount} aplikasi", "${file.appCount} apps"))
                                add(sz)
                            }.joinToString(" · ")
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !isMutating) {
                                    scope.launch {
                                        val payload = AppManagerRepository.readFreezeBackupFile(file)
                                        if (payload == null) Toast.makeText(context, amL(en, "Berkas cadangan tidak valid.", "Invalid backup file."), Toast.LENGTH_SHORT).show()
                                        else { pendingImportName = file.name; pendingImport = payload }
                                    }
                                }.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Description, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(17.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(dateFmt, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(meta, color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { AppManagerRepository.shareFreezeBackupFile(context, file, en) }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.Share, amL(en, "Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { backupToDelete = file }, modifier = Modifier.size(44.dp)) {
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
            message = amL(en, "Berkas ${file.name} akan dihapus dari /sdcard/Lynx/apps/.", "${file.name} will be deleted from /sdcard/Lynx/apps/."),
            confirmLabel = amL(en, "Hapus", "Delete"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = {
                backupToDelete = null
                scope.launch {
                    val ok = AppManagerRepository.deleteFreezeBackupFile(file.name)
                    Toast.makeText(context, if (ok) amL(en, "Cadangan dihapus", "Backup deleted") else amL(en, "Gagal menghapus", "Delete failed"), Toast.LENGTH_SHORT).show()
                    savedBackups = AppManagerRepository.listFreezeBackups()
                }
            },
            onDismiss = { backupToDelete = null }
        )
    }

    // ── Import Review Overlay ───────────────────────────────────────────────
    pendingImport?.let { payload ->
        var diff by remember(payload) { mutableStateOf<List<FreezeRestoreDiffItem>?>(null) }
        val checked = remember(payload) { mutableStateMapOf<String, Boolean>() }

        LaunchedEffect(payload) {
            val installed = withContext(Dispatchers.IO) { LynxAppCatalog.getApps(context, forceRefresh = false) }
            val protectedSet = installed.filter { AppManagerRepository.isProtected(context, it.packageName) }.map { it.packageName }.toSet()
            val built = AppManagerRepository.buildFreezeRestoreDiff(payload, installed, protectedSet)
            AppIconLoader.preload(context, built.map { it.pkg }.distinct())
            built.forEach { checked[it.pkg] = it.status == FreezeDiffStatus.CHANGED }
            diff = built
        }
        val items = diff
        val selected = items.orEmpty().filter { checked[it.pkg] == true && it.status == FreezeDiffStatus.CHANGED }
        val skipped = items.orEmpty().count { it.status == FreezeDiffStatus.SKIP_NOT_INSTALLED || it.status == FreezeDiffStatus.SKIP_PROTECTED }

        LynxFullScreenOverlay(
            title = amL(en, "Tinjau sebelum memulihkan", "Review before restoring"),
            subtitle = pendingImportName,
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { if (!isMutating) pendingImport = null },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { pendingImport = null }, enabled = !isMutating, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(amL(en, "Batal", "Cancel"))
                    }
                    Button(
                        onClick = {
                            if (isMutating || selected.isEmpty()) return@Button
                            isMutating = true
                            batchProgressFrac = 0f
                            batchProgressText = amL(en, "Menerapkan…", "Applying…")
                            scope.launch {
                                try {
                                    val (ok, fail, sk) = AppManagerRepository.applySelectedFreezeRestore(context, selected) { done, total, lbl ->
                                        batchProgressFrac = if (total > 0) done.toFloat() / total else null
                                        batchProgressText = if (lbl.isNotBlank()) amL(en, "Menerapkan $done/$total · $lbl", "Applying $done/$total · $lbl") else amL(en, "Menyelesaikan…", "Finishing…")
                                    }
                                    pendingImport = null
                                    showBackupOverlay = false
                                    Toast.makeText(context, amL(en, "$ok diterapkan · $fail gagal · ${sk + skipped} dilewati", "$ok applied · $fail failed · ${sk + skipped} skipped"), Toast.LENGTH_LONG).show()
                                } finally { isMutating = false; batchProgressText = ""; batchProgressFrac = null }
                            }
                        },
                        enabled = !isMutating && selected.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) { Text(amL(en, "Terapkan (${selected.size})", "Apply (${selected.size})"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isMutating) LynxProgressCard(title = batchProgressText, progress = batchProgressFrac)
                if (items == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 4, showIcon = true) }
                    }
                } else {
                    SettingsGroupCard {
                        items.forEachIndexed { idx, item ->
                            if (idx > 0) SettingsInsetDivider()
                            val canToggle = item.status == FreezeDiffStatus.CHANGED
                            val isOn = checked[item.pkg] == true
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = canToggle && !isMutating) { checked[item.pkg] = !isOn }.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (isOn && canToggle) cs.primary else settingsControlTrackColor().copy(alpha = if (canToggle) 1f else 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) { if (isOn && canToggle) Icon(Icons.Rounded.Check, null, tint = cs.onPrimary, modifier = Modifier.size(15.dp)) }
                                AppIconImage(item.pkg, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(item.label, color = if (canToggle) cs.onSurface else cs.onSurfaceVariant, fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (en) item.detailEn else item.detailId, color = if (canToggle) cs.onSurfaceVariant else warnFg, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                val (bg, fg, lbl) = when (item.status) {
                                    FreezeDiffStatus.CHANGED -> Triple(cs.primaryContainer, cs.onPrimaryContainer, amL(en, "Berubah", "Changed"))
                                    FreezeDiffStatus.SAME -> Triple(settingsControlTrackColor(), cs.onSurfaceVariant, amL(en, "Sama", "Same"))
                                    FreezeDiffStatus.SKIP_NOT_INSTALLED -> Triple(sem.warn.copy(alpha = 0.16f), warnFg, amL(en, "Dilewati", "Skipped"))
                                    FreezeDiffStatus.SKIP_PROTECTED -> Triple(cs.primaryContainer.copy(alpha = 0.55f), cs.primary, amL(en, "Inti", "Core"))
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
private fun FreezeAppRow(
    app: CoreAppInfo,
    index: Int,
    lastIndex: Int,
    isDuplicate: Boolean,
    en: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val (pillTone, pillText) = when {
        app.isCoreProtected -> AmTone.PRIMARY to amL(en, "Inti", "Core")
        !app.isEnabled -> AmTone.WARN to amL(en, "Dibekukan", "Frozen")
        app.isSuspended -> AmTone.WARN to amL(en, "Ditangguhkan", "Suspended")
        else -> AmTone.OK to amL(en, "Aktif", "Active")
    }
    val sub = "${if (app.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User")} · ${formatApkSize(app.apkSizeBytes)}"
    AmGroupItemSurface(index = index, lastIndex = lastIndex) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AmAppAvatar(packageName = app.packageName, size = 34.dp)
            Column(Modifier.weight(1f)) {
                Text(app.label, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = cs.onSurfaceVariant, fontSize = 11.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (isDuplicate) {
                    Text(app.packageName, color = cs.onSurfaceVariant.copy(alpha = 0.76f), fontSize = 10.2.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            AmPill(text = pillText, tone = pillTone)
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
        }
    }
}
