package com.noir.lynx.feature.appmanager.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Inventory2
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.ApkBackupFileSummary
import com.noir.lynx.feature.appmanager.model.ApkExportProgress
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Cadangan APK — Matches approved `apk_backup_1to1.html`:
 * - Honest `/sdcard/Lynx/apps/apk/` paths (no stale `Export to Download`)
 * - Real `StatFs` free-space guard with 300 MB safety buffer
 * - Byte-level live progress with Cancel button (cleans up partial files!)
 * - Duplicate-safe export filenames + root fallback for unreadable split APKs
 * - Split bundle file list in Detail overlay + Saved Backups overlay (share/delete)
 * - Pinned header/search/chips, `↑` FAB, `Urutkan & tampilkan` sheet (Name, Largest, Split, Latest)
 */
@Composable
internal fun ApkBackupSubpage(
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
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf<ApkExportProgress?>(null) }
    val cancelFlag = remember { AtomicBoolean(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var freeBytes by remember { mutableStateOf(-1L) }

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showSystem by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var selectedPkgs by remember { mutableStateOf(setOf<String>()) }
    var detailPkg by remember { mutableStateOf<String?>(null) }

    // Saved backups overlay state
    var showSavedOverlay by remember { mutableStateOf(false) }
    var savedFiles by remember { mutableStateOf<List<ApkBackupFileSummary>?>(null) }
    var isLoadingSaved by remember { mutableStateOf(false) }
    var fileToDelete by remember { mutableStateOf<ApkBackupFileSummary?>(null) }

    fun refreshFreeSpace() {
        scope.launch {
            freeBytes = withContext(Dispatchers.IO) { AppManagerRepository.getDataFreeBytes() }
        }
    }

    fun loadCatalog(force: Boolean) {
        if (isLoading || isExporting) return
        isLoading = true
        scanProgress = null
        refreshFreeSpace()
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
        refreshFreeSpace()
        if (catalogApps.isEmpty()) loadCatalog(force = false)
    }

    BackHandler(enabled = detailPkg == null && !showSortSheet && !showSavedOverlay && !isExporting) {
        onBack()
    }

    val userTotal = remember(catalogApps) { catalogApps.count { !it.isSystem } }
    val sysTotal = remember(catalogApps) { catalogApps.count { it.isSystem } }
    val duplicateLabels = remember(catalogApps) {
        catalogApps.groupingBy { it.label.trim().lowercase(Locale.ROOT) }.eachCount().filterValues { it > 1 }.keys
    }
    val scopeApps = remember(catalogApps, showSystem) { catalogApps.filter { showSystem || !it.isSystem } }
    val chipSplitCount = remember(scopeApps) { scopeApps.count { it.isSplit && it.splitSourceDirs.isNotEmpty() } }

    val filtered = remember(scopeApps, query, filter, sortMode, selectedPkgs) {
        val q = query.trim().lowercase(Locale.ROOT)
        val list = scopeApps.filter { app ->
            val matchQ = q.isEmpty() || app.label.lowercase(Locale.ROOT).contains(q) || app.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "split" -> app.isSplit && app.splitSourceDirs.isNotEmpty()
                "sel" -> app.packageName in selectedPkgs
                else -> true
            }
            matchQ && matchF
        }
        when (sortMode) {
            "size" -> list.sortedWith(compareByDescending<CoreAppInfo> { it.apkSizeBytes }.thenBy { it.label.lowercase(Locale.ROOT) })
            "split" -> list.sortedWith(compareByDescending<CoreAppInfo> { it.isSplit && it.splitSourceDirs.isNotEmpty() }.thenByDescending { it.apkSizeBytes })
            "upd" -> list.sortedWith(compareByDescending<CoreAppInfo> { it.lastUpdateTime }.thenBy { it.label.lowercase(Locale.ROOT) })
            else -> list.sortedWith(compareBy<CoreAppInfo> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
        }
    }
    val selectedApps = remember(catalogApps, selectedPkgs) { catalogApps.filter { it.packageName in selectedPkgs } }
    val totalSelectedBytes = remember(selectedApps) { selectedApps.sumOf { it.apkSizeBytes } }
    val usableBytes = remember(freeBytes) {
        if (freeBytes > 0L) (freeBytes - AppManagerRepository.APK_EXPORT_SAFETY_BUFFER_BYTES).coerceAtLeast(0L) else Long.MAX_VALUE
    }
    val isOverSpace = freeBytes > 0L && totalSelectedBytes > usableBytes
    val isCustomView = sortMode != "name" || showSystem
    val sortLabel = remember(sortMode, showSystem, en) {
        val base = when (sortMode) {
            "size" -> amL(en, "Terbesar", "Largest")
            "split" -> "Split (.apks)"
            "upd" -> amL(en, "Terbaru", "Latest")
            else -> amL(en, "Urutkan", "Sort")
        }
        if (showSystem) "$base · ${amL(en, "+ Sistem", "+ System")}" else base
    }

    PreloadAppIcons(filtered.take(40).map { it.packageName })

    val showScrollTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 1 || listState.firstVisibleItemScrollOffset > 120 }
    }
    val showColdSkeleton = rememberDelayedLoading(isLoading, catalogApps.isEmpty())
    val detailApp = remember(catalogApps, detailPkg) {
        val pkg = detailPkg ?: return@remember null
        catalogApps.firstOrNull { it.packageName == pkg }
    }

    fun startExport(targets: List<CoreAppInfo>, clearOnDone: Boolean) {
        if (isExporting || targets.isEmpty()) return
        val reqBytes = targets.sumOf { it.apkSizeBytes }
        if (freeBytes > 0L && reqBytes > usableBytes) {
            Toast.makeText(
                context,
                amL(en, "Ruang penyimpanan tidak cukup (buffer aman 300 MB).", "Not enough free space (300 MB safety buffer)."),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        cancelFlag.set(false)
        isExporting = true
        exportProgress = ApkExportProgress(0, targets.size, targets.first().label, 0f, 0L, reqBytes)
        scope.launch {
            try {
                val res = AppManagerRepository.exportApkBundles(
                    context = context,
                    apps = targets,
                    duplicateLabels = duplicateLabels,
                    isCancelled = { cancelFlag.get() }
                ) { prog -> scope.launch { exportProgress = prog } }
                if (clearOnDone && !res.cancelled && res.failedCount == 0) selectedPkgs = emptySet()
                val msg = when {
                    res.cancelled -> amL(en, "Ekspor dibatalkan · berkas parsial dibersihkan.", "Export cancelled · partial file removed.")
                    res.failedCount > 0 -> amL(en, "${res.exportedCount} disimpan, ${res.failedCount} gagal (${res.displayLocation})", "${res.exportedCount} saved, ${res.failedCount} failed (${res.displayLocation})")
                    else -> amL(en, "${res.exportedCount} berkas disimpan ke ${res.displayLocation}", "${res.exportedCount} files saved to ${res.displayLocation}")
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            } finally {
                isExporting = false
                exportProgress = null
                refreshFreeSpace()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = if (isDark) cs.background else cs.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Cadangan APK", "APK backup"),
                        subtitle = if (catalogApps.isNotEmpty()) {
                            if (showSystem) amL(en, "$userTotal pengguna · $sysTotal sistem", "$userTotal user · $sysTotal system")
                            else if (freeBytes > 0L) amL(en, "$userTotal pengguna · ruang ${formatApkSize(freeBytes)}", "$userTotal user · ${formatApkSize(freeBytes)} free")
                            else amL(en, "$userTotal aplikasi pengguna", "$userTotal user apps")
                        } else amL(en, "Memuat katalog paket…", "Loading packages…"),
                        onBack = { if (!isExporting) onBack() },
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Inventory2,
                        categoryAccent = cs.primary,
                        containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
                        showDivider = false,
                        actions = {
                            IconButton(onClick = { showSavedOverlay = true }, enabled = !isExporting, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.FolderOpen, amL(en, "Cadangan tersimpan", "Saved backups"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                            AmRefreshIconButton(isRefreshing = isLoading, enabled = !isExporting, contentDescription = amL(en, "Segarkan", "Refresh"), onClick = { loadCatalog(force = true) })
                        }
                    )
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                "split" to "Split ($chipSplitCount)",
                                "sel" to amL(en, "Terpilih (${selectedPkgs.size})", "Selected (${selectedPkgs.size})")
                            ),
                            selected = filter,
                            onSelect = { filter = it }
                        )
                    }
                    LynxIndeterminateStrip(visible = isLoading && catalogApps.isNotEmpty() && !isExporting)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f), thickness = 0.6.dp)
                }
            }

            LynxPullToRefreshBox(
                isRefreshing = isLoading && catalogApps.isNotEmpty(),
                onRefresh = { loadCatalog(force = true) },
                enabled = detailApp == null && !showSortSheet && !showSavedOverlay && !isExporting,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp)
                ) {
                    if (isExporting && exportProgress != null) {
                        item(key = "apk_prog") {
                            val p = exportProgress!!
                            val curIdx = (p.doneCount + 1).coerceAtMost(p.totalCount.coerceAtLeast(1))
                            Surface(shape = RoundedCornerShape(14.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(amL(en, "Menyimpan $curIdx/${p.totalCount} · ${p.currentAppLabel}", "Saving $curIdx/${p.totalCount} · ${p.currentAppLabel}"), color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("${(p.fraction * 100f).roundToInt()}%", color = cs.primary, fontSize = 11.2.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    }
                                    LynxSmoothProgressBar(progress = p.fraction, height = 5.dp)
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        val bytesTxt = if (p.totalBytes > 0L) "${formatApkSize(p.currentBytes)} / ${formatApkSize(p.totalBytes)}" else ""
                                        Text(bytesTxt, color = cs.onSurfaceVariant, fontSize = 10.8.sp, fontFamily = FontFamily.Monospace)
                                        TextButton(onClick = { cancelFlag.set(true) }, modifier = Modifier.heightIn(min = 44.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
                                            Text(amL(en, "Batal", "Cancel"), color = cs.error, fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }

                    if (freeBytes > 0L) {
                        item(key = "apk_space") {
                            val ratio = (totalSelectedBytes.toFloat() / freeBytes.toFloat()).coerceIn(0f, 1f)
                            Surface(shape = RoundedCornerShape(13.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(amL(en, "Ruang bebas: ${formatApkSize(freeBytes)}", "Free space: ${formatApkSize(freeBytes)}"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                                        Text(amL(en, "Terpilih: ${formatApkSize(totalSelectedBytes)}", "Selected: ${formatApkSize(totalSelectedBytes)}"), color = if (isOverSpace) cs.error else cs.onSurface, fontSize = 11.2.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                    }
                                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(cs.outlineVariant.copy(alpha = 0.25f))) {
                                        Box(Modifier.fillMaxWidth(ratio).height(5.dp).clip(CircleShape).background(if (isOverSpace) cs.error else if (totalSelectedBytes > 0L) sem.safe else cs.primary))
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    if (isOverSpace) {
                        item(key = "apk_space_warn") {
                            AmBanner(
                                text = amL(
                                    en,
                                    "Ukuran terpilih melebihi batas aman (${formatApkSize(usableBytes)}, menyisakan cadangan 300 MB). Kurangi pilihan agar penyimpanan tidak penuh.",
                                    "Selected size exceeds safe limit (${formatApkSize(usableBytes)}, keeping 300 MB buffer). Deselect some apps before exporting."
                                ),
                                tone = AmTone.ERR,
                                icon = Icons.Rounded.WarningAmber
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    if (catalogApps.isNotEmpty()) {
                        item(key = "apk_sort_row") {
                            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            item(key = "apk_skel") {
                                val prog = scanProgress
                                val title = if (prog != null && prog.second > 0) amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…") else amL(en, "Memuat katalog paket…", "Loading packages…")
                                val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                                AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "apk_empty") { AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps.")) }
                    } else {
                        itemsIndexed(filtered, key = { _, it -> it.packageName }) { idx, app ->
                            val checked = app.packageName in selectedPkgs
                            val isDup = app.label.trim().lowercase(Locale.ROOT) in duplicateLabels
                            AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex, dividerStartPadding = 64.dp) {
                                Row(modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp).padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !isExporting, role = Role.Checkbox) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedPkgs = if (checked) selectedPkgs - app.packageName else selectedPkgs + app.packageName
                                        },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                                                .background(if (checked) cs.primary else Color.Transparent)
                                                .border(1.8.dp, if (checked) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.72f), RoundedCornerShape(7.dp)),
                                            contentAlignment = Alignment.Center
                                        ) { if (checked) Icon(Icons.Rounded.Check, null, tint = cs.onPrimary, modifier = Modifier.size(15.dp)) }
                                    }
                                    Row(
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { detailPkg = app.packageName }.padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                                    ) {
                                        AmAppAvatar(packageName = app.packageName, size = 34.dp)
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(app.label, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                if (app.isSplit && app.splitSourceDirs.isNotEmpty()) AmPill(text = ".apks", tone = AmTone.PRIMARY)
                                            }
                                            Text("v${app.versionName} · ${app.abi} · ${formatApkSize(app.apkSizeBytes)}", color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (isDup) Text(app.packageName, color = cs.onSurfaceVariant.copy(alpha = 0.76f), fontSize = 10.2.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sticky bottom action bar
            Surface(color = if (isDark) cs.surfaceContainerLow else cs.surface, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { selectedPkgs = if (selectedPkgs.isNotEmpty()) emptySet() else filtered.map { it.packageName }.toSet() },
                            enabled = !isExporting && filtered.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(0.9f).heightIn(min = 48.dp)
                        ) { Text(if (selectedPkgs.isNotEmpty()) amL(en, "Batal pilih", "Clear") else amL(en, "Pilih semua", "Select all"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Button(
                            onClick = { startExport(selectedApps, clearOnDone = true) },
                            enabled = !isExporting && selectedApps.isNotEmpty() && !isOverSpace,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    selectedApps.isEmpty() -> amL(en, "Pilih aplikasi", "Select apps")
                                    isOverSpace -> amL(en, "Ruang tak cukup", "Not enough space")
                                    else -> amL(en, "Simpan ${selectedApps.size} (${formatApkButtonMb(totalSelectedBytes)})", "Save ${selectedApps.size} (${formatApkButtonMb(totalSelectedBytes)})")
                                },
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 92.dp)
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
            Triple("size", amL(en, "Ukuran terbesar dulu", "Largest first"), amL(en, "Prioritaskan aplikasi besar", "Find biggest APKs first")),
            Triple("split", amL(en, "Format Split (.apks) dulu", "Split (.apks) first"), amL(en, "Pisahkan bundle dari APK tunggal", "Group split bundles on top")),
            Triple("upd", amL(en, "Terbaru diperbarui", "Latest updated"), amL(en, "Aplikasi yang baru diperbarui", "Most recently updated apps"))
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
                    AmSheetSwitchRow(amL(en, "Aplikasi sistem", "System apps"), amL(en, "Sertakan APK bawaan Android", "Include built-in system APKs"), showSystem) { showSystem = it }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { sortMode = "name"; showSystem = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(amL(en, "Reset", "Reset")) }
                    Button(onClick = { showSortSheet = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)) { Text(amL(en, "Terapkan", "Apply"), fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }

    // ── Detail Overlay ──────────────────────────────────────────────────────
    detailApp?.let { app ->
        val isDup = app.label.trim().lowercase(Locale.ROOT) in duplicateLabels
        val targetFileName = remember(app, isDup) { AppManagerRepository.buildApkExportFileName(app, isDup) }
        val splitFiles = remember(app) {
            if (!app.isSplit || app.splitSourceDirs.isEmpty()) emptyList()
            else buildList {
                if (app.sourceDir.isNotBlank()) add("base.apk" to File(app.sourceDir).length())
                app.splitSourceDirs.forEach { p -> add(File(p).name to File(p).length()) }
            }
        }
        val appOverSpace = freeBytes > 0L && app.apkSizeBytes > usableBytes

        LynxFullScreenOverlay(
            title = app.label,
            subtitle = amL(en, "Detail cadangan APK", "APK backup detail"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { detailPkg = null },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { detailPkg = null }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(0.85f).heightIn(min = 48.dp)) { Text(amL(en, "Tutup", "Close")) }
                    Button(
                        onClick = { detailPkg = null; startExport(listOf(app), clearOnDone = false) },
                        enabled = !isExporting && !appOverSpace,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.35f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (appOverSpace) amL(en, "Ruang tak cukup", "Not enough space") else amL(en, "Simpan ke /sdcard/Lynx/", "Save to /sdcard/Lynx/"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(pkg = app.packageName, label = app.label, isProtected = app.isCoreProtected, en = en, iconSize = 42.dp)
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                        AmKvRow(amL(en, "Versi", "Version"), app.versionName)
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow("Target SDK", "API ${app.targetSdk}")
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow("ABI", app.abi)
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow(amL(en, "Format", "Format"), if (splitFiles.isNotEmpty()) "Split (.apks · ${splitFiles.size})" else amL(en, "APK tunggal", "Single APK"))
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow(amL(en, "Ukuran perkiraan", "Est. size"), formatApkSize(app.apkSizeBytes))
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow(amL(en, "Nama berkas", "File name"), targetFileName)
                    }
                }
                if (splitFiles.isNotEmpty()) {
                    AmListSectionHeader(amL(en, "Isi berkas bundle", "Bundle files"), splitFiles.size)
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                            splitFiles.forEachIndexed { idx, (name, sz) ->
                                if (idx > 0) SettingsInsetDivider(fullWidth = true)
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(name, color = cs.onSurface, fontSize = 11.2.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    if (sz > 0L) Text(formatApkSize(sz), color = cs.onSurfaceVariant, fontSize = 10.6.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
                Text(
                    amL(en, "Berkas disimpan di /sdcard/Lynx/apps/apk/. Untuk izin lengkap dan tanda tangan, buka App Inspector di tab Info Perangkat.", "Saved under /sdcard/Lynx/apps/apk/. For full permissions and signatures, open App Inspector in Device Info."),
                    color = cs.onSurfaceVariant, fontSize = 11.8.sp, lineHeight = 16.5.sp, modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }

    // ── Saved Backups Overlay (`/sdcard/Lynx/apps/apk/`) ────────────────────
    if (showSavedOverlay) {
        LaunchedEffect(showSavedOverlay) {
            isLoadingSaved = true
            savedFiles = try { AppManagerRepository.listApkBackups() } finally { isLoadingSaved = false }
        }
        val list = savedFiles
        val totalSaved = remember(list) { list.orEmpty().sumOf { it.sizeBytes } }

        LynxFullScreenOverlay(
            title = amL(en, "Cadangan tersimpan", "Saved backups"),
            subtitle = "/sdcard/Lynx/apps/apk/",
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { showSavedOverlay = false },
            bottomBar = {
                FilledTonalButton(onClick = { showSavedOverlay = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(amL(en, "Tutup", "Close"))
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isLoadingSaved || list == null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) {
                        Box(Modifier.padding(14.dp)) { LynxSkeletonList(rowCount = 3, showIcon = true) }
                    }
                } else if (list.isEmpty()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(amL(en, "Belum ada cadangan APK di /sdcard/Lynx/apps/apk/.", "No APK backups in /sdcard/Lynx/apps/apk/ yet."), color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    }
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Text(amL(en, "${list.size} berkas · ${formatApkSize(totalSaved)}", "${list.size} files · ${formatApkSize(totalSaved)}"), color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(amL(en, "Hapus cadangan lama untuk menghemat ruang penyimpanan", "Delete old backups to free storage space"), color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                        }
                    }
                    SettingsGroupCard {
                        list.forEachIndexed { idx, file ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            val dateFmt = remember(file.lastModifiedMs, en) {
                                SimpleDateFormat("dd MMM yyyy, HH:mm", if (en) Locale.ENGLISH else Locale.forLanguageTag("id-ID")).format(Date(file.lastModifiedMs))
                            }
                            Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Inventory2, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(17.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(file.name, color = cs.onSurface, fontSize = 12.4.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$dateFmt · ${formatApkSize(file.sizeBytes)}", color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { AppManagerRepository.shareApkBackupFile(context, file, en) }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.Share, amL(en, "Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { fileToDelete = file }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, amL(en, "Hapus", "Delete"), tint = cs.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fileToDelete?.let { file ->
        LynxConfirmDialog(
            title = amL(en, "Hapus cadangan APK?", "Delete APK backup?"),
            message = amL(en, "Berkas ${file.name} akan dihapus dari /sdcard/Lynx/apps/apk/.", "${file.name} will be deleted from /sdcard/Lynx/apps/apk/."),
            confirmLabel = amL(en, "Hapus", "Delete"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = {
                fileToDelete = null
                scope.launch {
                    val ok = AppManagerRepository.deleteApkBackupFile(file.name)
                    Toast.makeText(context, if (ok) amL(en, "Cadangan dihapus", "Backup deleted") else amL(en, "Gagal menghapus", "Delete failed"), Toast.LENGTH_SHORT).show()
                    savedFiles = AppManagerRepository.listApkBackups()
                    refreshFreeSpace()
                }
            },
            onDismiss = { fileToDelete = null }
        )
    }
}
