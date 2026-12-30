package com.noir.lynx.feature.appmanager.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.DozeWhitelistKind
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.launch

/**
 * Aktivitas latar — Matches approved `background_activity_1to1.html`:
 * - Uses `am get-standby-bucket --user 0` (fixes Android 15 empty dumpsys output)
 * - Supports all 7 real bucket values including `EXEMPTED (5)` and `NEVER (50)`
 * - Distinguishes Doze whitelist `user`, `system`, and `system-excidle`
 * - Zero redundancy with `Aplikasi startup` or `Izin lanjutan` (read-only RUN_ANY_IN_BACKGROUND notice)
 * - Pinned header/search/chips, safe user-only default, `Urutkan & tampilkan` sheet & User/System grouping
 */
@Composable
internal fun BackgroundSubpage(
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

    var entries by remember { mutableStateOf(sessionCache.backgroundEntries) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showSystem by remember { mutableStateOf(false) }
    var showCore by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var selectedPkg by remember { mutableStateOf<String?>(null) }
    var showTechDetail by remember { mutableStateOf(false) }

    fun loadBg(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            try {
                val loaded = AppManagerRepository.loadBackgroundEntries(
                    context = context,
                    forceRefresh = force,
                    onProgress = { done, total -> scope.launch { scanProgress = done to total } }
                )
                entries = loaded
                sessionCache.backgroundEntries = loaded
            } finally {
                scanProgress = null
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (entries == null) loadBg(force = false)
    }

    BackHandler(enabled = selectedPkg == null && !showSortSheet) {
        onBack()
    }

    val userTotal = remember(entries) { entries?.count { !it.core.isSystem } ?: 0 }
    val sysTotal = remember(entries) { entries?.count { it.core.isSystem } ?: 0 }

    val scopeEntries = remember(entries, showSystem, showCore) {
        entries.orEmpty().filter { e ->
            (showSystem || !e.core.isSystem) && (showCore || !e.core.isCoreProtected)
        }
    }
    val activeOrExemptCount = remember(entries, scopeEntries) {
        if (entries == null) null else scopeEntries.count {
            it.bucket == StandbyBucket.EXEMPTED || it.bucket == StandbyBucket.ACTIVE || it.bucket == StandbyBucket.WORKING
        }
    }
    val rareOrStrictCount = remember(entries, scopeEntries) {
        if (entries == null) null else scopeEntries.count {
            it.bucket == StandbyBucket.RARE || it.bucket == StandbyBucket.RESTRICTED
        }
    }
    val batteryExemptCount = remember(entries, scopeEntries) {
        if (entries == null) null else scopeEntries.count { it.isDozeExempt }
    }
    val chipExemptCount = remember(scopeEntries) {
        scopeEntries.count { it.isDozeExempt || it.whitelistKind == DozeWhitelistKind.SYSTEM_EXCIDLE }
    }
    val chipRestrictedCount = remember(scopeEntries) {
        scopeEntries.count { it.bucket == StandbyBucket.RESTRICTED }
    }

    val filtered = remember(entries, query, filter, sortMode, showSystem, showCore) {
        AppManagerRepository.filterAndSortBackgroundApps(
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
            "saving" -> amL(en, "Paling hemat", "Most saving")
            "free" -> amL(en, "Paling bebas", "Most active")
            "exempt" -> amL(en, "Bebas hemat daya", "Exempt first")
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

    fun updateEntry(pkg: String, transform: (BackgroundAppEntry) -> BackgroundAppEntry) {
        val updated = entries?.map { if (it.core.packageName == pkg) transform(it) else it }
        entries = updated
        sessionCache.backgroundEntries = updated
    }

    val warnFg = if (isDark) sem.warn else sem.onWarnContainer
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Pinned top zone: Header + Search + Chips ────────────────────
            Surface(
                color = if (isDark) cs.background else cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LynxSubscreenTopBar(
                        title = amL(en, "Aktivitas latar", "Background activity"),
                        subtitle = entries?.let {
                            if (showSystem) {
                                amL(en, "$userTotal pengguna · $sysTotal sistem", "$userTotal user · $sysTotal system")
                            } else {
                                amL(en, "$userTotal pengguna · tanpa sistem", "$userTotal user · system hidden")
                            }
                        } ?: amL(en, "Membaca batas saat tidak dibuka…", "Reading background limits…"),
                        onBack = onBack,
                        backContentDescription = amL(en, "Kembali", "Back"),
                        categoryIcon = Icons.Rounded.DarkMode,
                        categoryAccent = cs.primary,
                        containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
                        showDivider = false,
                        actions = {
                            AmRefreshIconButton(
                                isRefreshing = isLoading,
                                enabled = !isMutating,
                                contentDescription = amL(en, "Segarkan", "Refresh"),
                                onClick = { loadBg(force = true) }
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
                                "exempt" to if (entries != null) amL(en, "Bebas ($chipExemptCount)", "Exempt ($chipExemptCount)") else amL(en, "Bebas", "Exempt"),
                                "restricted" to if (entries != null) amL(en, "Dibatasi ($chipRestrictedCount)", "Restricted ($chipRestrictedCount)") else amL(en, "Dibatasi", "Restricted"),
                                "rare" to amL(en, "Jarang", "Rare"),
                                "never" to amL(en, "Belum dipakai", "Unused")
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
                onRefresh = { loadBg(force = true) },
                enabled = selectedEntry == null && !showSortSheet && !isMutating,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 84.dp + navBottom)
                ) {
                    item(key = "bg_metrics") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AmMetricTile(
                                label = amL(en, "Bebas / Aktif", "Exempt / Active"),
                                value = activeOrExemptCount?.toString() ?: "—",
                                valueColor = sem.safe,
                                modifier = Modifier.weight(1f)
                            )
                            AmMetricTile(
                                label = amL(en, "Jarang / Dibatasi", "Rare / Strict"),
                                value = rareOrStrictCount?.toString() ?: "—",
                                valueColor = warnFg,
                                modifier = Modifier.weight(1f)
                            )
                            AmMetricTile(
                                label = amL(en, "Bebas hemat daya", "Battery exempt"),
                                value = batteryExemptCount?.toString() ?: "—",
                                valueColor = cs.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    item(key = "bg_banner") {
                        AmBanner(
                            text = amL(
                                en,
                                "Mengatur seberapa sering aplikasi boleh aktif saat tidak dibuka. Pemicu saat HP menyala diatur terpisah di Aplikasi startup.",
                                "Controls how often apps run when closed. Boot triggers are managed separately in Startup apps."
                            ),
                            tone = AmTone.PRIMARY,
                            icon = Icons.Rounded.DarkMode
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    if (entries != null) {
                        item(key = "bg_sort_row") {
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
                            item(key = "bg_skel") {
                                val prog = scanProgress
                                val title = if (prog != null && prog.second > 0) {
                                    amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                                } else {
                                    amL(en, "Membaca batas aktivitas latar…", "Reading background limits…")
                                }
                                val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                                AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                            }
                        }
                    } else if (filtered.isEmpty()) {
                        item(key = "bg_empty") {
                            AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                        }
                    } else if (sortMode == "name" && showSystem) {
                        val userItems = filtered.filter { !it.core.isSystem }
                        val sysItems = filtered.filter { it.core.isSystem }
                        if (userItems.isNotEmpty()) {
                            item(key = "bg_hdr_user") {
                                BgSectionHeader(amL(en, "Aplikasi pengguna", "User apps"), userItems.size)
                            }
                            itemsIndexed(items = userItems, key = { _, it -> "bu_${it.core.packageName}" }) { idx, entry ->
                                BackgroundAppRow(entry, idx, userItems.lastIndex, en) { selectedPkg = entry.core.packageName }
                            }
                        }
                        if (sysItems.isNotEmpty()) {
                            item(key = "bg_hdr_sys") {
                                Spacer(Modifier.height(if (userItems.isNotEmpty()) 12.dp else 0.dp))
                                BgSectionHeader(amL(en, "Aplikasi sistem", "System apps"), sysItems.size)
                            }
                            itemsIndexed(items = sysItems, key = { _, it -> "bs_${it.core.packageName}" }) { idx, entry ->
                                BackgroundAppRow(entry, idx, sysItems.lastIndex, en) { selectedPkg = entry.core.packageName }
                            }
                        }
                    } else {
                        itemsIndexed(items = filtered, key = { _, it -> it.core.packageName }) { idx, entry ->
                            BackgroundAppRow(entry, idx, filtered.lastIndex, en) { selectedPkg = entry.core.packageName }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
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

    // ── Sort & Show Bottom Sheet ────────────────────────────────────────────
    if (showSortSheet) {
        val sortOptions = listOf(
            Triple("name", amL(en, "Nama (A–Z)", "Name (A–Z)"), amL(en, "Urutan abjad standar", "Standard alphabetical order")),
            Triple("saving", amL(en, "Paling hemat dulu", "Most battery saving first"), amL(en, "Dibatasi & Jarang tampil di atas", "Restricted & Rare come first")),
            Triple("free", amL(en, "Paling bebas dulu", "Most active first"), amL(en, "Diizinkan penuh & Aktif tampil di atas", "Exempt & Active come first")),
            Triple("exempt", amL(en, "Bebas hemat daya dulu", "Battery exempt first"), amL(en, "Aplikasi yang dikecualikan di atas", "Exempted apps come first"))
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
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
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
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        BgSwitchRow(
                            title = amL(en, "Aplikasi sistem", "System apps"),
                            subtitle = amL(en, "Layanan bawaan Android & vendor", "Built-in Android & vendor services"),
                            checked = showSystem,
                            onCheckedChange = { showSystem = it }
                        )
                        SettingsInsetDivider(fullWidth = true)
                        BgSwitchRow(
                            title = amL(en, "Aplikasi inti (dilindungi)", "Core apps (protected)"),
                            subtitle = amL(en, "Google Play Services, Unduhan, Lynx", "Play Services, Downloads, Lynx"),
                            checked = showCore,
                            onCheckedChange = { showCore = it }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            sortMode = "name"
                            showSystem = false
                            showCore = false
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

    // ── App Detail Sheet ────────────────────────────────────────────────────
    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        val isUserWl = entry.whitelistKind == DozeWhitelistKind.USER
        val isSysWl = entry.whitelistKind == DozeWhitelistKind.SYSTEM
        val isExcIdle = entry.whitelistKind == DozeWhitelistKind.SYSTEM_EXCIDLE
        val selectableBuckets = remember { StandbyBucket.entries.filter { it.selectable } }

        LynxModalBottomSheet(
            title = entry.core.label,
            subtitle = amL(en, "Prioritas siaga & hemat daya", "Standby priority & battery"),
            onDismiss = { selectedPkg = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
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
                            fontSize = 11.4.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(visible = showTechDetail) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = settingsControlTrackColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("package: ${entry.core.packageName}", color = cs.onSurfaceVariant, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace)
                            Text("standbyBucket: ${entry.bucket.numericCode} (${entry.bucket.cmdValue})", color = cs.onSurfaceVariant, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace)
                            Text("deviceidleWhitelist: ${entry.whitelistKind.rawName}", color = cs.onSurfaceVariant, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace)
                            Text("RUN_ANY_IN_BACKGROUND: ${if (entry.isBgOpRestricted) "ignore" else "allow"}", color = cs.onSurfaceVariant, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }

                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Aplikasi inti sistem & Lynx dikunci agar notifikasi penting tetap berjalan normal.",
                            "Core system & Lynx apps are locked so critical services stay reliable."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }
                if (entry.bucket == StandbyBucket.EXEMPTED) {
                    AmBanner(
                        text = amL(
                            en,
                            "Saat ini berstatus Bebas karena pengecualian sistem atau hemat daya. Mematikan pengecualian akan mengembalikan batas otomatis Android.",
                            "Currently Exempt due to system or battery whitelist. Turning off exemption restores automatic limits."
                        ),
                        tone = AmTone.PRIMARY,
                        icon = Icons.Rounded.Info
                    )
                } else if (entry.bucket == StandbyBucket.NEVER) {
                    AmBanner(
                        text = amL(
                            en,
                            "Aplikasi ini berstatus Belum dipakai sejak terpasang. Anda tetap bisa mengatur prioritas di bawah.",
                            "This app is marked Unused since install. You can still set a priority below."
                        ),
                        tone = AmTone.NEUTRAL,
                        icon = Icons.Rounded.Info
                    )
                }
                if (entry.isBgOpRestricted) {
                    AmBanner(
                        text = amL(
                            en,
                            "Izin jalan di latar sedang ditahan. Ubah lewat Izin lanjutan atau Aplikasi startup bila notifikasi terasa telat.",
                            "Background run permission is held. Adjust it in Advanced permissions or Startup apps if alerts are delayed."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.WarningAmber
                    )
                }

                Text(
                    text = amL(en, "Prioritas saat tidak dibuka", "Priority when closed"),
                    color = cs.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        selectableBuckets.forEachIndexed { idx, bucket ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clickable(enabled = !locked && !isMutating) {
                                        if (bucket == entry.bucket) return@clickable
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        isMutating = true
                                        scope.launch {
                                            try {
                                                val res = AppManagerRepository.setStandbyBucket(context, entry.core.packageName, bucket)
                                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                                if (res.ok) updateEntry(entry.core.packageName) { it.copy(bucket = bucket) }
                                            } finally {
                                                isMutating = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (en) bucket.labelEn else bucket.labelId,
                                        color = cs.onSurface,
                                        fontSize = 13.2.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = bucketDescription(bucket, en),
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        lineHeight = 14.8.sp
                                    )
                                }
                                RadioButton(
                                    selected = entry.bucket == bucket,
                                    enabled = !locked && !isMutating,
                                    onClick = {
                                        if (bucket == entry.bucket || locked || isMutating) return@RadioButton
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        isMutating = true
                                        scope.launch {
                                            try {
                                                val res = AppManagerRepository.setStandbyBucket(context, entry.core.packageName, bucket)
                                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                                if (res.ok) updateEntry(entry.core.packageName) { it.copy(bucket = bucket) }
                                            } finally {
                                                isMutating = false
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = amL(en, "Hemat daya saat layar mati", "Screen-off battery saving"),
                    color = cs.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 62.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = amL(en, "Bebaskan dari hemat daya", "Exempt from battery saving"),
                                color = cs.onSurface,
                                fontSize = 13.4.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when {
                                    isSysWl -> amL(en, "Dikunci bawaan sistem agar perangkat tetap stabil.", "Locked by system for stability.")
                                    isExcIdle -> amL(en, "Hanya dikecualikan sementara saat idle sistem.", "Temporarily exempt during system idle only.")
                                    else -> amL(
                                        en,
                                        "Notifikasi tetap cepat saat layar mati, tetapi lebih boros baterai saat standby.",
                                        "Keeps alerts instant during screen-off, but increases standby drain."
                                    )
                                },
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                lineHeight = 14.8.sp
                            )
                        }
                        Switch(
                            checked = isUserWl || isSysWl,
                            enabled = !locked && !isSysWl && !isMutating,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isMutating = true
                                scope.launch {
                                    try {
                                        val res = AppManagerRepository.setDozeExempt(context, entry.core.packageName, checked)
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        if (res.ok) {
                                            updateEntry(entry.core.packageName) { cur ->
                                                cur.copy(
                                                    whitelistKind = if (checked) DozeWhitelistKind.USER else DozeWhitelistKind.NONE,
                                                    bucket = when {
                                                        checked -> StandbyBucket.EXEMPTED
                                                        cur.bucket == StandbyBucket.EXEMPTED -> StandbyBucket.ACTIVE
                                                        else -> cur.bucket
                                                    }
                                                )
                                            }
                                        }
                                    } finally {
                                        isMutating = false
                                    }
                                }
                            }
                        )
                    }
                }

                TextButton(
                    onClick = { selectedPkg = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(amL(en, "Tutup", "Close"), color = cs.onSurfaceVariant) }
            }
        }
    }
}

private fun bucketDescription(bucket: StandbyBucket, en: Boolean): String = when (bucket) {
    StandbyBucket.ACTIVE -> amL(en, "Bebas bekerja & notifikasi cepat. Paling boros baterai.", "Full background access & instant alerts. Highest drain.")
    StandbyBucket.WORKING -> amL(en, "Aktif wajar untuk aplikasi yang dipakai tiap hari.", "Normal schedule for daily apps.")
    StandbyBucket.FREQUENT -> amL(en, "Tugas latar dijadwal lebih renggang beberapa jam sekali.", "Background jobs run every few hours.")
    StandbyBucket.RARE -> amL(en, "Jaringan & alarm dibatasi; notifikasi bisa tertunda lama.", "Network & alarms throttled; alerts may be delayed.")
    StandbyBucket.RESTRICTED -> amL(en, "Hampir tidak berjalan di latar. Paling hemat baterai.", "Minimal background activity. Best battery savings.")
    StandbyBucket.EXEMPTED -> amL(en, "Pengecualian sistem atau hemat daya.", "System or battery exempt.")
    StandbyBucket.NEVER -> amL(en, "Belum pernah dibuka sejak terpasang.", "Never launched since install.")
}

@Composable
private fun BgSectionHeader(title: String, count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = cs.primary, fontSize = 11.8.sp, fontWeight = FontWeight.Bold)
        Text(count.toString(), color = cs.onSurfaceVariant, fontSize = 10.8.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BgSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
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
private fun BackgroundAppRow(
    entry: BackgroundAppEntry,
    index: Int,
    lastIndex: Int,
    en: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val warnFg = if (isDark) sem.warn else sem.onWarnContainer
    val pillTone = when (entry.bucket) {
        StandbyBucket.EXEMPTED -> AmTone.PRIMARY
        StandbyBucket.ACTIVE, StandbyBucket.WORKING -> AmTone.OK
        StandbyBucket.RARE, StandbyBucket.RESTRICTED -> AmTone.WARN
        StandbyBucket.FREQUENT, StandbyBucket.NEVER -> AmTone.NEUTRAL
    }
    val wlText = when (entry.whitelistKind) {
        DozeWhitelistKind.USER -> amL(en, "Bebas hemat daya", "Battery exempt")
        DozeWhitelistKind.SYSTEM -> amL(en, "Bebas (sistem)", "Exempt (system)")
        DozeWhitelistKind.SYSTEM_EXCIDLE -> amL(en, "Sementara saat idle", "Idle exception")
        DozeWhitelistKind.NONE -> amL(en, "Ikut hemat daya", "Battery saving on")
    }
    val sub = buildAnnotatedString {
        append(if (entry.core.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User"))
        append(" · ")
        append(wlText)
        if (entry.isBgOpRestricted) {
            append(" · ")
            withStyle(SpanStyle(color = warnFg, fontWeight = FontWeight.SemiBold)) {
                append(amL(en, "Izin latar ditahan", "Background restricted"))
            }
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
                    fontSize = 11.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AmPill(text = if (en) entry.bucket.labelEn else entry.bucket.labelId, tone = pillTone)
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
