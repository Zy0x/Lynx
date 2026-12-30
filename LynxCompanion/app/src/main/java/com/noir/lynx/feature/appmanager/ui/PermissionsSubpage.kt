package com.noir.lynx.feature.appmanager.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Izin lanjutan — Matches approved `permissions_1to1.html`:
 * - Android 12–15 UID-mode aware AppOps reader (filtered `dumpsys appops` + `cmd appops get`)
 * - Honest `Bawaan` (`default`) status (never lies as `Izinkan`)
 * - Splits `Lokasi`, `Kamera`, `Mikrofon` (3-mode: Izinkan / Saat aktif / Abaikan)
 *   from 2-mode ops (`Clipboard`, `Overlay`, `Notifikasi`, `Jalan di latar` + 5 Special System Access ops)
 * - Toggleable `Detail teknis` showing exact op names, scope (`uid`/`pkg`), and last used/rejected times
 * - Confirmation dialog before `Reset bawaan`
 * - Pinned header/search/chips, `↑` FAB, `Urutkan & tampilkan` safe user-only default & User/System grouping
 */
@Composable
internal fun PermissionsSubpage(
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

    var entries by remember { mutableStateOf(sessionCache.appOpsEntries) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showSystem by remember { mutableStateOf(false) }
    var showCore by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }
    var showTechDetail by remember { mutableStateOf(false) }
    var confirmResetApp by remember { mutableStateOf<AppOpsEntry?>(null) }

    fun loadOps(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            try {
                val loaded = AppManagerRepository.loadAppOpsSummary(
                    context = context,
                    forceRefresh = force,
                    onProgress = { done, total -> scope.launch { scanProgress = done to total } }
                )
                entries = loaded
                sessionCache.appOpsEntries = loaded
            } finally {
                scanProgress = null
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (entries == null) loadOps(force = false)
    }

    BackHandler(enabled = selectedPkg == null && !showSortSheet && confirmResetApp == null) {
        onBack()
    }

    fun updateEntry(pkg: String, transform: (AppOpsEntry) -> AppOpsEntry) {
        val updated = entries?.map { if (it.core.packageName == pkg) transform(it) else it }
        entries = updated
        sessionCache.appOpsEntries = updated
    }

    // Load exact UID/package ops + usage/rejection timestamps when opening detail overlay
    LaunchedEffect(selectedPkg) {
        val pkg = selectedPkg ?: return@LaunchedEffect
        isLoadingDetail = true
        try {
            val exact = AppManagerRepository.loadAppOpsDetail(context, pkg)
            if (exact != null) {
                updateEntry(pkg) { it.copy(ops = exact.first, history = exact.second) }
            }
        } finally {
            isLoadingDetail = false
        }
    }

    val userTotal = remember(entries) { entries?.count { !it.core.isSystem } ?: 0 }
    val sysTotal = remember(entries) { entries?.count { it.core.isSystem } ?: 0 }
    val duplicateLabels = remember(entries) {
        entries.orEmpty()
            .groupingBy { it.core.label.trim().lowercase(Locale.ROOT) }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }
    val scopeEntries = remember(entries, showSystem, showCore) {
        entries.orEmpty().filter { (showSystem || !it.core.isSystem) && (showCore || !it.core.isCoreProtected) }
    }
    val chipLimitedCount = remember(scopeEntries) { scopeEntries.count { it.deniedCount > 0 } }
    val filtered = remember(entries, query, filter, sortMode, showSystem, showCore) {
        AppManagerRepository.filterAndSortAppOps(
            entries = entries.orEmpty(),
            query = query,
            filter = filter,
            sortMode = sortMode,
            includeSystem = showSystem,
            includeCore = showCore
        )
    }
    val isCustomView = sortMode != "name" || showSystem || showCore
    val sortLabel = remember(sortMode, showSystem, en) {
        val base = when (sortMode) {
            "denied" -> amL(en, "Paling dibatasi", "Most denied")
            "special" -> amL(en, "Izin khusus", "Special access")
            else -> amL(en, "Urutkan", "Sort")
        }
        if (showSystem) "$base · ${amL(en, "+ Sistem", "+ System")}" else base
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

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = if (isDark) cs.background else cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Izin lanjutan", "Advanced permissions"),
                        subtitle = entries?.let {
                            if (showSystem) amL(en, "$userTotal pengguna · $sysTotal sistem", "$userTotal user · $sysTotal system")
                            else amL(en, "$userTotal pengguna · tanpa sistem", "$userTotal user · system hidden")
                        } ?: amL(en, "Memeriksa izin aplikasi…", "Checking app permissions…"),
                        onBack = onBack,
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Shield,
                        categoryAccent = cs.primary,
                        containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
                        showDivider = false,
                        actions = {
                            AmRefreshIconButton(
                                isRefreshing = isLoading,
                                enabled = !isMutating,
                                contentDescription = amL(en, "Segarkan", "Refresh"),
                                onClick = { loadOps(force = true) }
                            )
                        }
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 10.dp),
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
                                "lim" to if (entries != null) amL(en, "Dibatasi ($chipLimitedCount)", "Limited ($chipLimitedCount)") else amL(en, "Dibatasi", "Limited"),
                                "loc" to amL(en, "Lokasi", "Location"),
                                "cam" to amL(en, "Kamera & mic", "Camera & mic"),
                                "ovl" to "Overlay",
                                "spc" to amL(en, "Izin khusus", "Special"),
                                "bg" to amL(en, "Latar ditahan", "Background held")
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
                onRefresh = { loadOps(force = true) },
                enabled = selectedEntry == null && !showSortSheet && !isMutating,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp + navBottom)
                ) {
                    item(key = "pm_banner") {
                        AmBanner(
                            text = amL(
                                en,
                                "Membaca status izin asli dari sistem. Menolak izin tertentu dapat memengaruhi fungsi aplikasi terkait.",
                                "Reads true permission modes from Android. Denying permissions may break app features."
                            ),
                            tone = AmTone.PRIMARY,
                            icon = Icons.Rounded.Shield
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    if (entries != null) {
                        item(key = "pm_sort_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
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
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(cs.primary))
                                        }
                                        Icon(Icons.Rounded.SwapVert, null, tint = if (isCustomView) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                        Text(sortLabel, color = if (isCustomView) cs.primary else cs.onSurfaceVariant, fontSize = 11.3.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    if (entries == null) {
                        if (showColdSkeleton) {
                            item(key = "pm_skel") {
                                val prog = scanProgress
                                val title = if (prog != null && prog.second > 0) {
                                    amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                                } else {
                                    amL(en, "Memindai status izin…", "Scanning permissions…")
                                }
                                val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                                AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "pm_empty") {
                            AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                        }
                    } else if (sortMode == "name" && showSystem) {
                        val userItems = filtered.filter { !it.core.isSystem }
                        val sysItems = filtered.filter { it.core.isSystem }
                        if (userItems.isNotEmpty()) {
                            item(key = "pm_hdr_user") {
                                AmListSectionHeader(amL(en, "Aplikasi pengguna", "User apps"), userItems.size)
                            }
                            itemsIndexed(userItems, key = { _, it -> "pu_${it.core.packageName}" }) { idx, entry ->
                                PermissionAppRow(entry, idx, userItems.lastIndex, entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) {
                                    selectedPkg = entry.core.packageName
                                }
                            }
                        }
                        if (sysItems.isNotEmpty()) {
                            item(key = "pm_hdr_sys") {
                                Spacer(Modifier.height(if (userItems.isNotEmpty()) 12.dp else 0.dp))
                                AmListSectionHeader(amL(en, "Aplikasi sistem", "System apps"), sysItems.size)
                            }
                            itemsIndexed(sysItems, key = { _, it -> "ps_${it.core.packageName}" }) { idx, entry ->
                                PermissionAppRow(entry, idx, sysItems.lastIndex, entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) {
                                    selectedPkg = entry.core.packageName
                                }
                            }
                        }
                    } else {
                        itemsIndexed(filtered, key = { _, it -> it.core.packageName }) { idx, entry ->
                            PermissionAppRow(entry, idx, filtered.lastIndex, entry.core.label.trim().lowercase(Locale.ROOT) in duplicateLabels, en) {
                                selectedPkg = entry.core.packageName
                            }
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
            ) {
                Icon(Icons.Rounded.ArrowUpward, amL(en, "Ke atas", "Scroll to top"), modifier = Modifier.size(20.dp))
            }
        }
    }

    // ── Sort & Show Bottom Sheet ────────────────────────────────────────────
    if (showSortSheet) {
        val sortOptions = listOf(
            Triple("name", amL(en, "Nama (A–Z)", "Name (A–Z)"), amL(en, "Urutan abjad standar", "Standard alphabetical order")),
            Triple("denied", amL(en, "Paling banyak ditolak", "Most denied first"), amL(en, "Tinjau aplikasi yang paling dibatasi", "Review heavily restricted apps")),
            Triple("special", amL(en, "Paling banyak izin khusus", "Most special access"), amL(en, "Semua berkas, overlay, sideload, dll.", "All files, overlay, sideload, etc."))
        )
        LynxModalBottomSheet(
            title = amL(en, "Urutkan & tampilkan", "Sort & show"),
            onDismiss = { showSortSheet = false }
        ) {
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
                        AmSheetSwitchRow(
                            title = amL(en, "Aplikasi sistem", "System apps"),
                            subtitle = amL(en, "Layanan bawaan Android & vendor", "Built-in Android & vendor services"),
                            checked = showSystem,
                            onCheckedChange = { showSystem = it }
                        )
                        SettingsInsetDivider(fullWidth = true)
                        AmSheetSwitchRow(
                            title = amL(en, "Aplikasi inti (dilindungi)", "Core apps (protected)"),
                            subtitle = amL(en, "Setelan, Google Play Services, Lynx", "Settings, Play Services, Lynx"),
                            checked = showCore,
                            onCheckedChange = { showCore = it }
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { sortMode = "name"; showSystem = false; showCore = false },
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

    // ── Detail Full-Screen Overlay ──────────────────────────────────────────
    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        val coreOps = remember { AppOpKey.entries.filter { !it.isSpecial } }
        val specialOps = remember { AppOpKey.entries.filter { it.isSpecial } }

        LynxFullScreenOverlay(
            title = entry.core.label,
            subtitle = amL(en, "Izin lanjutan aplikasi", "Advanced app permissions"),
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
                            onClick = { confirmResetApp = entry },
                            enabled = !isMutating,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(amL(en, "Reset bawaan", "Reset default"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Button(
                            onClick = { selectedPkg = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(amL(en, "Selesai", "Done"), fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        ) {
            LynxIndeterminateStrip(visible = isLoadingDetail || isMutating)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(pkg = entry.core.packageName, label = entry.core.label, isProtected = locked, en = en, iconSize = 38.dp)
                if (locked) {
                    AmBanner(
                        text = amL(en, "Izin aplikasi inti dikunci agar sistem tetap aman.", "Core app permissions are locked for stability."),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(amL(en, "Izin privasi & latar (${coreOps.size})", "Privacy & background (${coreOps.size})"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable { showTechDetail = !showTechDetail }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showTechDetail) amL(en, "Sembunyikan teknis", "Hide technical") else amL(en, "Detail teknis", "Technical details"),
                            color = cs.primary,
                            fontSize = 11.2.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                PermissionOpsCard(
                    entry = entry,
                    opsList = coreOps,
                    showTech = showTechDetail,
                    locked = locked,
                    busy = isMutating,
                    en = en,
                    onChange = { opKey, mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isMutating = true
                        scope.launch {
                            try {
                                val res = AppManagerRepository.setAppOpMode(context, entry.core.packageName, opKey, mode)
                                if (res.ok) {
                                    updateEntry(entry.core.packageName) { it.copy(ops = it.ops + (opKey to mode)) }
                                } else {
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                }
                            } finally {
                                isMutating = false
                            }
                        }
                    }
                )
                AmListSectionHeader(amL(en, "Izin khusus sistem", "Special system access"), specialOps.size)
                PermissionOpsCard(
                    entry = entry,
                    opsList = specialOps,
                    showTech = showTechDetail,
                    locked = locked,
                    busy = isMutating,
                    en = en,
                    onChange = { opKey, mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isMutating = true
                        scope.launch {
                            try {
                                val res = AppManagerRepository.setAppOpMode(context, entry.core.packageName, opKey, mode)
                                if (res.ok) {
                                    updateEntry(entry.core.packageName) { it.copy(ops = it.ops + (opKey to mode)) }
                                } else {
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                }
                            } finally {
                                isMutating = false
                            }
                        }
                    }
                )
            }
        }
    }

    confirmResetApp?.let { app ->
        LynxConfirmDialog(
            title = amL(en, "Reset izin ${app.core.label}?", "Reset ${app.core.label} permissions?"),
            message = amL(
                en,
                "Seluruh aturan App Ops untuk aplikasi ini — termasuk izin yang Anda atur lewat Setelan Android — akan dikembalikan ke bawaan.",
                "All App Ops rules for this app — including changes made in Android Settings — will revert to default."
            ),
            confirmLabel = amL(en, "Reset sekarang", "Reset now"),
            dismissLabel = amL(en, "Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.RestartAlt,
            onConfirm = {
                val targetPkg = app.core.packageName
                confirmResetApp = null
                isMutating = true
                scope.launch {
                    try {
                        val res = AppManagerRepository.resetAppOps(context, targetPkg)
                        if (res.ok) {
                            val refreshed = AppManagerRepository.loadAppOpsDetail(context, targetPkg)
                            if (refreshed != null) updateEntry(targetPkg) { it.copy(ops = refreshed.first, history = refreshed.second) }
                        }
                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                    } finally {
                        isMutating = false
                    }
                }
            },
            onDismiss = { confirmResetApp = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionOpsCard(
    entry: AppOpsEntry,
    opsList: List<AppOpKey>,
    showTech: Boolean,
    locked: Boolean,
    busy: Boolean,
    en: Boolean,
    onChange: (AppOpKey, AppOpMode) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current

    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            opsList.forEachIndexed { idx, opKey ->
                if (idx > 0) SettingsInsetDivider(fullWidth = true)
                val curMode = entry.ops[opKey] ?: AppOpMode.DEFAULT
                val modes = remember(opKey) {
                    if (opKey.supportsForeground) listOf(AppOpMode.ALLOW, AppOpMode.FOREGROUND, AppOpMode.IGNORE)
                    else listOf(AppOpMode.ALLOW, AppOpMode.IGNORE)
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (en) opKey.labelEn else opKey.labelId, color = cs.onSurface, fontSize = 13.2.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (en) opKey.subEn else opKey.subId, color = cs.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.5.sp)
                        }
                        if (curMode == AppOpMode.DEFAULT) {
                            AmPill(text = amL(en, "Bawaan", "Default"), tone = AmTone.NEUTRAL)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        modes.forEach { mode ->
                            val isSel = mode == curMode
                            val warnFg = if (isDark) sem.warn else sem.onWarnContainer
                            val (selBg, selBorder, selFg) = when (mode) {
                                AppOpMode.ALLOW -> Triple(sem.safe.copy(alpha = 0.16f), sem.safe, if (isDark) sem.safe else sem.onSafeContainer)
                                AppOpMode.FOREGROUND -> Triple(cs.primaryContainer.copy(alpha = 0.8f), cs.primary, cs.onPrimaryContainer)
                                else -> Triple(sem.warnContainer.copy(alpha = if (isDark) 0.65f else 0.85f), warnFg, warnFg)
                            }
                            Surface(
                                onClick = { if (!locked && !busy && mode != curMode) onChange(opKey, mode) },
                                enabled = !locked && !busy,
                                shape = RoundedCornerShape(11.dp),
                                color = if (isSel) selBg else settingsControlTrackColor(),
                                border = BorderStroke(0.9.dp, if (isSel) selBorder else cs.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(
                                        text = if (en) mode.labelEn else mode.labelId,
                                        color = if (locked) (if (isSel) selFg else cs.onSurfaceVariant).copy(alpha = 0.55f) else (if (isSel) selFg else cs.onSurfaceVariant),
                                        fontSize = 11.4.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = showTech) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(settingsControlTrackColor())
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                    Text(opKey.allOpNames.joinToString(" / "), color = cs.onSurfaceVariant, fontSize = 9.4.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                }
                                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                    Text("scope: ${if (opKey.useUidScope) "uid" else "pkg"}", color = cs.onSurfaceVariant, fontSize = 9.4.sp, fontFamily = FontFamily.Monospace)
                                }
                                if (curMode == AppOpMode.DEFAULT) {
                                    Box(Modifier.clip(RoundedCornerShape(5.dp)).background(sem.warn.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                        Text("mode: default", color = if (isDark) sem.warn else sem.onWarnContainer, fontSize = 9.4.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            entry.history[opKey]?.let { h ->
                                Text(h, color = cs.onSurfaceVariant, fontSize = 9.8.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionAppRow(
    entry: AppOpsEntry,
    index: Int,
    lastIndex: Int,
    isDuplicate: Boolean,
    en: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val denyCnt = entry.deniedCount
    val fgCnt = entry.inUseCount
    val isCore = entry.core.isCoreProtected
    val sub = buildList {
        add(if (entry.core.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User"))
        if (denyCnt > 0) add(amL(en, "$denyCnt ditolak", "$denyCnt denied"))
        if (fgCnt > 0) add(amL(en, "$fgCnt saat aktif", "$fgCnt in use"))
        if (denyCnt == 0 && fgCnt == 0) add(amL(en, "Mengikuti bawaan", "Default rules"))
    }.joinToString(" · ")
    val (tone, badge) = when {
        isCore -> AmTone.PRIMARY to amL(en, "Inti", "Core")
        denyCnt > 0 -> AmTone.WARN to amL(en, "$denyCnt ditolak", "$denyCnt denied")
        fgCnt > 0 -> AmTone.OK to amL(en, "Saat aktif", "In use")
        else -> AmTone.NEUTRAL to amL(en, "Bawaan", "Default")
    }
    AmGroupItemSurface(index = index, lastIndex = lastIndex) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AmAppAvatar(packageName = entry.core.packageName, size = 34.dp)
            Column(Modifier.weight(1f)) {
                Text(entry.core.label, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (isDuplicate) {
                    Text(entry.core.packageName, color = cs.onSurfaceVariant.copy(alpha = 0.76f), fontSize = 10.2.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            AmPill(text = badge, tone = tone)
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun AmListSectionHeader(title: String, count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = cs.primary, fontSize = 11.8.sp, fontWeight = FontWeight.Bold)
        Text(count.toString(), color = cs.onSurfaceVariant, fontSize = 10.8.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun AmSheetSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp).clickable { onCheckedChange(!checked) }.padding(horizontal = 14.dp, vertical = 9.dp),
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
