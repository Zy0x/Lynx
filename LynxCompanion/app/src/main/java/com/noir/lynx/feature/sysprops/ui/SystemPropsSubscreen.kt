package com.noir.lynx.feature.sysprops.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.feature.sysprops.data.SystemPropsRepository
import com.noir.lynx.feature.sysprops.model.PropBackupFileSummary
import com.noir.lynx.feature.sysprops.model.PropBackupItem
import com.noir.lynx.feature.sysprops.model.PropDiffStatus
import com.noir.lynx.feature.sysprops.model.PropRestoreDiffItem
import com.noir.lynx.feature.sysprops.model.PropRisk
import com.noir.lynx.feature.sysprops.model.PropScope
import com.noir.lynx.feature.sysprops.model.SystemPropEntry
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemPropsSubscreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val en = remember { AppLocale.isEnglish(context) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun t(id: String, english: String) = if (en) english else id
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    val baseline = remember { mutableStateMapOf<String, String>() }
    var props by remember { mutableStateOf<List<SystemPropEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasResetprop by remember { mutableStateOf(false) }
    var editMode by remember { mutableStateOf(false) }
    var confirmEditDialog by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }
    var activeChip by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showRo by remember { mutableStateOf(true) }
    var showVendor by remember { mutableStateOf(true) }
    var hideEmpty by remember { mutableStateOf(true) }
    var showSortSheet by remember { mutableStateOf(false) }

    var activePropKey by remember { mutableStateOf<String?>(null) }
    var draftValue by remember { mutableStateOf("") }
    var confirmApplyProp by remember { mutableStateOf<Pair<SystemPropEntry, String>?>(null) }
    var confirmRevertProp by remember { mutableStateOf<SystemPropEntry?>(null) }

    var showBackupOverlay by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<PropBackupFileSummary>>(emptyList()) }
    var loadingBackups by remember { mutableStateOf(false) }
    var confirmDeleteBackup by remember { mutableStateOf<PropBackupFileSummary?>(null) }

    var diffFileName by remember { mutableStateOf<String?>(null) }
    var diffItems by remember { mutableStateOf<List<PropRestoreDiffItem>>(emptyList()) }
    var diffSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun reload(isManualRefresh: Boolean = false) {
        scope.launch {
            if (isManualRefresh) isRefreshing = true else isLoading = true
            try {
                val loaded = SystemPropsRepository.loadProps(baseline)
                if (baseline.isEmpty()) {
                    loaded.forEach { baseline[it.key] = it.value }
                }
                props = loaded
                hasResetprop = SystemPropsRepository.hasResetprop()
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun reloadBackups() {
        scope.launch {
            loadingBackups = true
            try {
                backups = SystemPropsRepository.listBackups()
            } finally {
                loadingBackups = false
            }
        }
    }

    fun openDiff(name: String, items: List<PropRestoreDiffItem>) {
        diffFileName = name
        diffItems = items
        diffSelected = items.filter { it.status == PropDiffStatus.CHANGED }.map { it.key }.toSet()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    LynxStoragePaths.readStreamTextBounded(it, LynxStoragePaths.MAX_IMPORT_BYTES)
                }
            }.getOrNull()
            val payload = raw?.let { SystemPropsRepository.parseBackupJson(it).getOrNull() }
            if (payload == null) {
                toast(t("Berkas cadangan properti tidak valid.", "Invalid property backup file."))
                return@launch
            }
            openDiff(
                name = t("Impor cadangan", "Imported backup"),
                items = SystemPropsRepository.buildRestoreDiff(payload, props)
            )
        }
    }

    LaunchedEffect(Unit) { reload(false) }

    BackHandler(enabled = diffFileName != null || showBackupOverlay || activePropKey != null || showSortSheet) {
        when {
            diffFileName != null -> diffFileName = null
            showBackupOverlay -> showBackupOverlay = false
            activePropKey != null -> activePropKey = null
            showSortSheet -> showSortSheet = false
        }
    }

    val filtered by remember(props, query, activeChip, sortMode, showRo, showVendor, hideEmpty) {
        derivedStateOf {
            SystemPropsRepository.filterAndSortProps(props, query, activeChip, sortMode, showRo, showVendor, hideEmpty)
        }
    }
    val changedProps by remember(props) { derivedStateOf { props.filter { it.isChanged } } }
    val showFab by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
    val hasCustomSort = sortMode != "name" || !showRo || !showVendor || !hideEmpty

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pinned top bar + search + chips
            Surface(color = if (isDark) cs.background else cs.surfaceContainerHigh) {
                Column {
                    LynxSubscreenTopBar(
                        title = t("Properti sistem", "System properties"),
                        subtitle = "${props.size} ${t("properti", "props")} · ${if (editMode) t("mode ubah", "edit mode") else t("hanya baca", "read-only")}",
                        onBack = onBack,
                        backContentDescription = t("Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Tune,
                        actions = {
                            IconButton(onClick = { showBackupOverlay = true; reloadBackups() }) {
                                Icon(Icons.Rounded.Save, t("Cadangan properti", "Property backups"), tint = cs.onSurface)
                            }
                            IconButton(onClick = { reload(true) }) {
                                Icon(Icons.Rounded.Refresh, t("Segarkan", "Refresh"), tint = cs.onSurface)
                            }
                        }
                    )

                    // Search bar
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(0.8.dp, cs.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = t("Cari nama atau nilai properti…", "Search property key or value…"),
                                        color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = cs.onSurface, fontSize = 13.sp),
                                    cursorBrush = SolidColor(cs.primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (query.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(settingsControlTrackColor())
                                        .clickable { query = "" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Close, t("Hapus pencarian", "Clear search"), tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val chips = listOf(
                        "all" to t("Semua", "All"),
                        "changed" to t("Diubah (${changedProps.size})", "Modified (${changedProps.size})"),
                        "live" to t("Langsung", "Live"),
                        "reboot" to t("Perlu restart", "Reboot"),
                        "ro" to t("Saat boot (ro)", "Boot (ro)"),
                        "display" to t("Grafis & kamera", "Display & cam")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chips.forEach { (id, label) ->
                            val selected = activeChip == id
                            Surface(
                                onClick = { activeChip = id },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) cs.primaryContainer else Color.Transparent,
                                border = BorderStroke(0.9.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = label,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                        fontSize = 11.6.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LynxIndeterminateStrip(visible = isLoading || isRefreshing)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                }
            }

            LynxPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { reload(true) },
                enabled = !isLoading,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Read-only / edit mode guard card
                    item(key = "mode_bar") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (editMode) sem.warn.copy(alpha = if (isDark) 0.14f else 0.12f) else cs.surfaceContainer,
                            border = BorderStroke(
                                0.8.dp,
                                if (editMode) sem.warn.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (!editMode) confirmEditDialog = true else editMode = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (editMode) t("Mode ubah aktif", "Edit mode enabled") else t("Mode hanya-baca", "Read-only mode"),
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (editMode) {
                                            if (hasResetprop) t("Perubahan memakai resetprop di memori tanpa mengubah partisi sistem.", "Changes apply via resetprop in memory without altering system partitions.")
                                            else t("resetprop tidak tersedia; hanya properti tulis (debug/persist) yang dapat diubah.", "resetprop unavailable; only writable properties (debug/persist) can be edited.")
                                        } else {
                                            t("Aktifkan hanya saat ingin mengubah nilai properti.", "Enable only when you need to change a property value.")
                                        },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.2.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                                Switch(
                                    checked = editMode,
                                    onCheckedChange = { want ->
                                        if (want) confirmEditDialog = true else editMode = false
                                    }
                                )
                            }
                        }
                    }

                    if (changedProps.isNotEmpty()) {
                        item(key = "changed_banner") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = sem.warn.copy(alpha = if (isDark) 0.14f else 0.11f),
                                border = BorderStroke(0.7.dp, sem.warn.copy(alpha = 0.34f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = sem.warn, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = t(
                                            "${changedProps.size} properti berubah pada sesi ini. Simpan cadangan bila ingin memulihkan cepat.",
                                            "${changedProps.size} properties changed in this session. Save a backup for quick restore."
                                        ),
                                        color = sem.warn,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.5.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = t("Cadangkan", "Back up"),
                                        color = sem.warn,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clickable { showBackupOverlay = true; reloadBackups() }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "sort_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${filtered.size} ${t("ditampilkan", "shown")}",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                            Surface(
                                onClick = { showSortSheet = true },
                                shape = RoundedCornerShape(10.dp),
                                color = if (hasCustomSort) cs.primary.copy(alpha = 0.14f) else settingsControlTrackColor(),
                                border = BorderStroke(0.8.dp, if (hasCustomSort) cs.primary.copy(alpha = 0.48f) else cs.outlineVariant),
                                modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 11.dp)
                                ) {
                                    if (hasCustomSort) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(cs.primary))
                                    }
                                    Icon(Icons.Rounded.SwapVert, null, tint = if (hasCustomSort) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = when (sortMode) {
                                            "changed" -> t("Diubah dulu", "Modified first")
                                            "reboot" -> t("Restart dulu", "Reboot first")
                                            else -> t("Urutkan", "Sort")
                                        },
                                        color = if (hasCustomSort) cs.primary else cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (!isLoading && filtered.isEmpty()) {
                        item(key = "empty") {
                            Surface(shape = RoundedCornerShape(18.dp), color = cs.surfaceContainer) {
                                Text(
                                    text = t("Tidak ada properti yang cocok dengan pencarian atau filter.", "No properties match this search or filter."),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(filtered, key = { _, p -> p.key }) { _, entry ->
                            Surface(
                                onClick = {
                                    activePropKey = entry.key
                                    draftValue = entry.value
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = entry.key,
                                            color = cs.onSurface,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PropScopePill(entry = entry, en = en)
                                    }
                                    Text(
                                        text = if (en) entry.descEn else entry.descId,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.2.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = settingsControlTrackColor(),
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            Text(
                                                text = entry.value.ifEmpty { t("(kosong)", "(empty)") },
                                                color = if (entry.value.isEmpty()) cs.onSurfaceVariant else cs.primary,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            text = if (entry.isChanged) {
                                                t("awal: ", "orig: ") + entry.origValue.ifEmpty { "—" }
                                            } else if (entry.isVendor) {
                                                "vendor"
                                            } else if (entry.isDisplay) {
                                                t("grafis", "display")
                                            } else {
                                                t("sistem", "system")
                                            },
                                            color = cs.onSurfaceVariant.copy(alpha = 0.78f),
                                            fontSize = 10.4.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scroll-to-top FAB
        AnimatedVisibility(
            visible = showFab,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 24.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer
            ) {
                Icon(Icons.Rounded.ArrowUpward, t("Ke atas", "Scroll to top"))
            }
        }
    }

    // Detail & Edit overlay
    val activeProp = activePropKey?.let { key -> props.firstOrNull { it.key == key } }
    if (activeProp != null) {
        val valueValid = ShellEscape.isSafePropValue(draftValue)
        val canEditThis = editMode && !activeProp.isProtected
        val canRevert = activeProp.isChanged && canEditThis
        LynxFullScreenOverlay(
            title = t("Detail properti", "Property detail"),
            subtitle = "${if (en) activeProp.scope.labelEn else activeProp.scope.labelId} · ${if (activeProp.isVendor) "vendor" else t("sistem", "system")}",
            showBackArrow = true,
            onDismiss = { activePropKey = null },
            actions = {
                IconButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("prop", activeProp.key))
                    toast(t("Nama properti disalin", "Property key copied"))
                }) {
                    Icon(Icons.Rounded.ContentCopy, t("Salin nama", "Copy key"))
                }
            },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { confirmRevertProp = activeProp },
                        enabled = canRevert,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(t("Kembalikan awal", "Revert"), maxLines = 1)
                    }
                    Button(
                        onClick = {
                            val next = draftValue.trim()
                            if (!ShellEscape.isSafePropValue(next)) return@Button
                            if (activeProp.scope == PropScope.BOOT_RO || activeProp.risk == PropRisk.MEDIUM) {
                                confirmApplyProp = activeProp to next
                            } else {
                                scope.launch {
                                    val res = SystemPropsRepository.applyProperty(activeProp.key, next)
                                    toast(if (en) res.messageEn else res.messageId)
                                    if (res.ok) reload(true)
                                }
                            }
                        },
                        enabled = canEditThis && valueValid && draftValue.trim() != activeProp.value,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(t("Simpan nilai", "Save value"), maxLines = 1)
                    }
                }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = settingsControlTrackColor()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeProp.key,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.2.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        PropScopePill(activeProp, en)
                    }
                }

                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column {
                        PropKvRow(t("Fungsi", "Purpose"), if (en) activeProp.descEn else activeProp.descId, mono = false)
                        SettingsInsetDivider(startPadding = 14.dp)
                        PropKvRow(t("Nilai saat ini", "Current value"), activeProp.value.ifEmpty { "—" }, mono = true)
                        SettingsInsetDivider(startPadding = 14.dp)
                        PropKvRow(t("Nilai awal sesi", "Session default"), activeProp.origValue.ifEmpty { "—" }, mono = true)
                        SettingsInsetDivider(startPadding = 14.dp)
                        PropKvRow(
                            t("Dampak", "Effect"),
                            when (activeProp.scope) {
                                PropScope.LIVE -> t("Langsung aktif", "Immediate")
                                PropScope.REBOOT -> t("Setelah restart", "After reboot")
                                PropScope.BOOT_RO -> t("Sementara di memori (ro.*)", "Temporary in RAM (ro.*)")
                                PropScope.RUNTIME -> t("Waktu berjalan", "Runtime")
                            },
                            mono = false
                        )
                    }
                }

                if (activeProp.scope == PropScope.BOOT_RO || activeProp.isProtected) {
                    val col = if (activeProp.isProtected) sem.danger else sem.warn
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = col.copy(alpha = if (isDark) 0.14f else 0.11f),
                        border = BorderStroke(0.7.dp, col.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.Shield, null, tint = col, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (activeProp.isProtected) {
                                    t(
                                        "Properti identitas inti sistem ini dilindungi. Mengubahnya dapat memicu galat aplikasi atau Play Integrity.",
                                        "This core system identity property is protected. Changing it may break apps or Play Integrity."
                                    )
                                } else {
                                    t(
                                        "Properti awalan ro.* hanya berlaku di memori melalui resetprop dan dapat kembali ke nilai awal setelah restart.",
                                        "ro.* properties apply in memory via resetprop and may revert after reboot."
                                    )
                                },
                                color = col,
                                fontSize = 11.6.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (canEditThis) t("Nilai baru", "New value") else t("Nilai baru (terkunci)", "New value (locked)"),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = draftValue,
                            onValueChange = { draftValue = it },
                            enabled = canEditThis,
                            singleLine = true,
                            isError = !valueValid,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.6.sp),
                            placeholder = { Text(t("Masukkan nilai properti…", "Enter property value…")) },
                            supportingText = if (!valueValid) {
                                { Text(t("Nilai tidak boleh memuat baris baru atau karakter kontrol.", "Value cannot contain newlines or control characters.")) }
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (activeProp.presets.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activeProp.presets.forEach { preset ->
                                    val on = draftValue == preset
                                    Surface(
                                        onClick = { if (canEditThis) draftValue = preset },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (on) cs.primaryContainer else Color.Transparent,
                                        border = BorderStroke(0.9.dp, if (on) cs.primary else cs.outlineVariant),
                                        modifier = Modifier.defaultMinSize(minHeight = 34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                            Text(
                                                text = preset,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.2.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!editMode && !activeProp.isProtected) {
                    FilledTonalButton(
                        onClick = { confirmEditDialog = true },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(t("Aktifkan mode ubah untuk mengedit", "Enable edit mode to modify"))
                    }
                }
            }
        }
    }

    // Sort & Scope sheet
    if (showSortSheet) {
        LynxModalBottomSheet(
            title = t("Urutkan & tampilkan", "Sort & display"),
            onDismiss = { showSortSheet = false }
        ) {
            val opts = listOf(
                Triple("name", t("Nama (A–Z)", "Name (A–Z)"), t("Urut abjad berdasarkan nama kunci", "Alphabetical by key name")),
                Triple("changed", t("Diubah lebih dulu", "Modified first"), t("Fokus pada penyesuaian sesi ini", "Focus on session changes")),
                Triple("reboot", t("Perlu restart dulu", "Reboot items first"), t("Tampilkan properti persist/ro di atas", "Show persist/ro keys first"))
            )
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column {
                    opts.forEachIndexed { idx, (k, title, sub) ->
                        if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { sortMode = k }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(title, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Text(sub, color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                            }
                            RadioButton(selected = sortMode == k, onClick = { sortMode = k })
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column {
                    PropSwitchRow(
                        t("Properti saat boot (ro.*)", "Boot-only properties (ro.*)"),
                        t("Tampilkan properti identitas dan perangkat keras", "Show identity and hardware keys"),
                        showRo
                    ) { showRo = it }
                    SettingsInsetDivider(startPadding = 14.dp)
                    PropSwitchRow(
                        t("Properti vendor (vendor.*)", "Vendor properties (vendor.*)"),
                        t("Termasuk kamera, audio, dan chipset", "Includes camera, audio, and chipset keys"),
                        showVendor
                    ) { showVendor = it }
                    SettingsInsetDivider(startPadding = 14.dp)
                    PropSwitchRow(
                        t("Sembunyikan nilai kosong", "Hide empty values"),
                        t("Menjaga daftar tetap ringkas", "Keeps the list concise"),
                        hideEmpty
                    ) { hideEmpty = it }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { sortMode = "name"; showRo = true; showVendor = true; hideEmpty = true },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                ) { Text(t("Atur ulang", "Reset")) }
                Button(
                    onClick = { showSortSheet = false },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                ) { Text(t("Selesai", "Done")) }
            }
        }
    }

    // Backup overlay
    if (showBackupOverlay) {
        LynxFullScreenOverlay(
            title = t("Cadangan properti", "Property backups"),
            subtitle = LynxStoragePaths.displayDir(LynxStoragePaths.SUB_PROPS),
            showBackArrow = true,
            onDismiss = { showBackupOverlay = false },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(t("Impor", "Import")) }
                    Button(
                        onClick = {
                            scope.launch {
                                val res = SystemPropsRepository.exportBackup(
                                    context,
                                    changedProps.map { PropBackupItem(it.key, it.value) }
                                )
                                toast(if (en) res.messageEn else res.messageId)
                                if (res.ok) reloadBackups()
                            }
                        },
                        enabled = changedProps.isNotEmpty(),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(t("Simpan cadangan", "Save backup"), maxLines = 1) }
                }
            }
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${changedProps.size} ${t("properti diubah sesi ini", "properties changed this session")}",
                            color = cs.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (changedProps.isEmpty()) {
                            Text(
                                text = t("Belum ada perubahan di sesi ini. Anda tetap dapat mengimpor atau memulihkan cadangan lama.", "No changes in this session yet. You can still import or restore an earlier backup."),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.6.sp
                            )
                        } else {
                            changedProps.take(8).forEach { p ->
                                Text(
                                    text = "${p.key} = ${p.value.ifEmpty { "—" }}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.8.sp,
                                    color = cs.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = t(
                                "Sebelum memulihkan, setiap kunci dibandingkan dulu dengan kondisi saat ini. Properti identitas inti selalu dilewati.",
                                "Before restoring, each key is compared against current values. Protected core keys are always skipped."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.4.sp,
                            lineHeight = 15.5.sp
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("Cadangan tersimpan", "Saved backups"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("${backups.size}", color = cs.onSurfaceVariant, fontSize = 11.4.sp, fontFamily = FontFamily.Monospace)
                }

                LynxIndeterminateStrip(visible = loadingBackups)
                if (!loadingBackups && backups.isEmpty()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Text(
                            text = t(
                                "Belum ada cadangan properti di ${LynxStoragePaths.displayDir(LynxStoragePaths.SUB_PROPS)}.",
                                "No property backups in ${LynxStoragePaths.displayDir(LynxStoragePaths.SUB_PROPS)} yet."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().padding(18.dp)
                        )
                    }
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column {
                            val fmt = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()) }
                            backups.forEachIndexed { idx, b ->
                                if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(b.name, fontFamily = FontFamily.Monospace, fontSize = 11.4.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${fmt.format(Date(b.lastModifiedMs))} · ${b.propCount ?: "?"} ${t("kunci", "keys")}",
                                            color = cs.onSurfaceVariant,
                                            fontSize = 10.8.sp
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            scope.launch {
                                                val payload = SystemPropsRepository.readBackupFile(b)
                                                if (payload == null) {
                                                    toast(t("Gagal membaca berkas cadangan.", "Failed to read backup file."))
                                                } else {
                                                    openDiff(b.name, SystemPropsRepository.buildRestoreDiff(payload, props))
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                                    ) { Text(t("Tinjau", "Review"), fontSize = 11.2.sp) }
                                    IconButton(onClick = { SystemPropsRepository.shareBackupFile(context, b, en) }) {
                                        Icon(Icons.Rounded.Share, t("Bagikan", "Share"), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { confirmDeleteBackup = b }) {
                                        Icon(Icons.Rounded.DeleteOutline, t("Hapus", "Delete"), tint = sem.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Diff review overlay
    if (diffFileName != null) {
        LynxFullScreenOverlay(
            title = t("Tinjau sebelum memulihkan", "Review before restore"),
            subtitle = diffFileName,
            showBackArrow = true,
            onDismiss = { diffFileName = null },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { diffFileName = null },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(t("Batal", "Cancel")) }
                    Button(
                        onClick = {
                            val chosen = diffItems.filter { it.key in diffSelected && it.status == PropDiffStatus.CHANGED }
                            scope.launch {
                                var ok = 0
                                var fail = 0
                                chosen.forEach { item ->
                                    val r = SystemPropsRepository.applyProperty(item.key, item.targetValue)
                                    if (r.ok) ok++ else fail++
                                }
                                diffFileName = null
                                reload(true)
                                toast(t("$ok diterapkan, $fail gagal.", "$ok applied, $fail failed."))
                            }
                        },
                        enabled = diffSelected.isNotEmpty(),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text("${t("Terapkan", "Apply")} (${diffSelected.size})") }
                }
            }
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(diffItems, key = { _, d -> d.key }) { _, item ->
                    val enabled = item.status == PropDiffStatus.CHANGED
                    val checked = item.key in diffSelected
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = settingsSheetCardColor(),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) {
                            diffSelected = if (checked) diffSelected - item.key else diffSelected + item.key
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                enabled = enabled,
                                onCheckedChange = { c ->
                                    diffSelected = if (c) diffSelected + item.key else diffSelected - item.key
                                }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.key, fontFamily = FontFamily.Monospace, fontSize = 11.4.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${t("Sekarang", "Now")}: ${item.currentValue.ifEmpty { "—" }} → ${item.targetValue.ifEmpty { "—" }}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val (lbl, col) = when (item.status) {
                                PropDiffStatus.CHANGED -> t("Berubah", "Changed") to cs.primary
                                PropDiffStatus.SAME -> t("Sama", "Same") to sem.safe
                                PropDiffStatus.SKIP_PROTECTED -> t("Dilindungi", "Protected") to sem.danger
                            }
                            Surface(shape = CircleShape, color = col.copy(alpha = 0.15f)) {
                                Text(lbl, color = col, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmEditDialog) {
        LynxConfirmDialog(
            title = t("Aktifkan mode ubah?", "Enable edit mode?"),
            message = t(
                "Nilai properti yang tidak tepat dapat mengganggu aplikasi atau tampilan. Simpan cadangan terlebih dahulu bila perlu.",
                "Incorrect property values can affect apps or display rendering. Save a backup before making changes."
            ),
            confirmLabel = t("Aktifkan", "Enable"),
            dismissLabel = t("Batal", "Cancel"),
            icon = Icons.Rounded.WarningAmber,
            accentColor = sem.warn,
            onConfirm = { confirmEditDialog = false; editMode = true },
            onDismiss = { confirmEditDialog = false }
        )
    }

    confirmApplyProp?.let { (entry, next) ->
        LynxConfirmDialog(
            title = t("Simpan perubahan properti?", "Apply property change?"),
            message = "${entry.key}\n${entry.value.ifEmpty { "—" }} → ${next.ifEmpty { "(kosong)" }}",
            confirmLabel = t("Terapkan", "Apply"),
            dismissLabel = t("Batal", "Cancel"),
            accentColor = sem.warn,
            onConfirm = {
                confirmApplyProp = null
                scope.launch {
                    val res = SystemPropsRepository.applyProperty(entry.key, next)
                    toast(if (en) res.messageEn else res.messageId)
                    if (res.ok) reload(true)
                }
            },
            onDismiss = { confirmApplyProp = null }
        )
    }

    confirmRevertProp?.let { entry ->
        LynxConfirmDialog(
            title = t("Kembalikan ke nilai awal?", "Revert to original value?"),
            message = "${entry.key}\n${entry.value.ifEmpty { "—" }} → ${entry.origValue.ifEmpty { "—" }}",
            confirmLabel = t("Kembalikan", "Revert"),
            dismissLabel = t("Batal", "Cancel"),
            onConfirm = {
                confirmRevertProp = null
                scope.launch {
                    val res = SystemPropsRepository.applyProperty(entry.key, entry.origValue)
                    toast(if (en) res.messageEn else res.messageId)
                    if (res.ok) {
                        draftValue = entry.origValue
                        reload(true)
                    }
                }
            },
            onDismiss = { confirmRevertProp = null }
        )
    }

    confirmDeleteBackup?.let { b ->
        LynxConfirmDialog(
            title = t("Hapus cadangan?", "Delete backup?"),
            message = b.name,
            confirmLabel = t("Hapus", "Delete"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmDeleteBackup = null
                scope.launch {
                    val ok = SystemPropsRepository.deleteBackupFile(b.name)
                    toast(if (ok) t("Cadangan dihapus", "Backup deleted") else t("Gagal menghapus", "Delete failed"))
                    reloadBackups()
                }
            },
            onDismiss = { confirmDeleteBackup = null }
        )
    }
}

@Composable
private fun PropScopePill(entry: SystemPropEntry, en: Boolean) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val (label, bg, fg) = when {
        entry.isChanged -> Triple(if (en) "Modified" else "Diubah", cs.primaryContainer, cs.onPrimaryContainer)
        entry.scope == PropScope.LIVE -> Triple(if (en) "Live" else "Langsung", sem.safe.copy(alpha = 0.14f), sem.safe)
        entry.scope == PropScope.REBOOT -> Triple(if (en) "Reboot" else "Perlu restart", sem.warn.copy(alpha = 0.14f), sem.warn)
        entry.scope == PropScope.BOOT_RO -> Triple(if (en) "Boot (ro)" else "Saat boot", settingsControlTrackColor(), cs.onSurfaceVariant)
        else -> Triple(if (en) "System" else "Sistem", settingsControlTrackColor(), cs.onSurfaceVariant)
    }
    Surface(shape = CircleShape, color = bg) {
        Text(
            text = label,
            color = fg,
            fontSize = 9.8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
private fun PropKvRow(label: String, value: String, mono: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 11.8.sp)
        Text(
            text = value,
            color = cs.onSurface,
            fontSize = if (mono) 11.2.sp else 11.8.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (mono) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
private fun PropSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 13.2.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.2.sp)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
