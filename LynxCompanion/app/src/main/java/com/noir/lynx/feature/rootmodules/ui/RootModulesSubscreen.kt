package com.noir.lynx.feature.rootmodules.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.designsystem.controls.LynxCompactSearchBar
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxRebootTarget
import com.noir.lynx.designsystem.controls.LynxRebootTargetSheet
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.rootmodules.data.RootModulesRepository
import com.noir.lynx.feature.rootmodules.model.ModuleBackupFileSummary
import com.noir.lynx.feature.rootmodules.model.ModuleFileEntry
import com.noir.lynx.feature.rootmodules.model.ModuleUpdateInfo
import com.noir.lynx.feature.rootmodules.model.RootHostInfo
import com.noir.lynx.feature.rootmodules.model.RootHostKind
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.noir.lynx.feature.rootmodules.model.ZipModuleInspection
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RootModulesSubscreen(
    onBack: () -> Unit,
    onOpenLogCenter: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val en = remember { AppLocale.isEnglish(context) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun t(id: String, english: String) = if (en) english else id
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    fun copyText(label: String, content: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, content))
        toast(t("Disalin ke papan klip", "Copied to clipboard"))
    }

    var host by remember {
        mutableStateOf(
            RootModulesRepository.cachedHost
                ?: RootHostInfo(RootHostKind.UNKNOWN, "—", false, "—", "—", RootModulesRepository.MODULES_DIR, false)
        )
    }
    var envReport by remember { mutableStateOf(RootModulesRepository.cachedEnvironment) }
    var modules by remember { mutableStateOf(RootModulesRepository.cachedModules ?: emptyList()) }
    val updates = remember { mutableStateMapOf<String, ModuleUpdateInfo>() }
    var isLoading by remember { mutableStateOf(RootModulesRepository.cachedModules == null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isCheckingUpdates by remember { mutableStateOf(false) }

    var query by remember { mutableStateOf("") }
    var activeChip by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf("name") }
    var showSortSheet by remember { mutableStateOf(false) }
    var showRebootSheet by remember { mutableStateOf(false) }

    var batchMode by remember { mutableStateOf(false) }
    var batchSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var activeModuleId by remember { mutableStateOf<String?>(null) }
    var webUiModule by remember { mutableStateOf<RootModuleEntry?>(null) }
    var showConflicts by remember { mutableStateOf(false) }
    var showBootOrder by remember { mutableStateOf(false) }
    var showEnvironment by remember { mutableStateOf(false) }

    var filesModuleId by remember { mutableStateOf<String?>(null) }
    var moduleFiles by remember { mutableStateOf<List<ModuleFileEntry>>(emptyList()) }
    var loadingFiles by remember { mutableStateOf(false) }

    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewSub by remember { mutableStateOf("") }
    var previewText by remember { mutableStateOf("") }

    var showConsole by remember { mutableStateOf(false) }
    var consoleTitle by remember { mutableStateOf("") }
    var consoleSub by remember { mutableStateOf("") }
    var consoleRunning by remember { mutableStateOf(false) }
    var consoleOfferReboot by remember { mutableStateOf(false) }
    var consoleExitCode by remember { mutableStateOf<Int?>(null) }
    val consoleLines = remember { mutableStateListOf<String>() }

    var zipInspection by remember { mutableStateOf<ZipModuleInspection?>(null) }
    var inspectingZip by remember { mutableStateOf(false) }

    var showBackups by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<ModuleBackupFileSummary>>(emptyList()) }
    var confirmDeleteBackup by remember { mutableStateOf<ModuleBackupFileSummary?>(null) }

    var confirmDisableSelf by remember { mutableStateOf<RootModuleEntry?>(null) }
    var confirmRemoveMod by remember { mutableStateOf<RootModuleEntry?>(null) }
    var confirmRebootTarget by remember { mutableStateOf<LynxRebootTarget?>(null) }

    fun reload(manual: Boolean = false) {
        scope.launch {
            if (manual) isRefreshing = true else isLoading = true
            try {
                val loadedModules = RootModulesRepository.loadModules()
                modules = loadedModules
                val detectedEnv = RootModulesRepository.detectEnvironment(loadedModules, en = en)
                envReport = detectedEnv
                host = detectedEnv.host
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun reloadBackups() {
        scope.launch { backups = RootModulesRepository.listBackups() }
    }

    fun openFiles(modId: String) {
        filesModuleId = modId
        moduleFiles = emptyList()
        scope.launch {
            loadingFiles = true
            try {
                moduleFiles = RootModulesRepository.listModuleFiles(modId)
            } finally {
                loadingFiles = false
            }
        }
    }

    fun runActionScript(mod: RootModuleEntry) {
        consoleTitle = "action.sh · ${mod.name}"
        consoleSub = t("Menjalankan skrip aksi…", "Running action script…")
        consoleLines.clear()
        consoleRunning = true
        consoleOfferReboot = false
        consoleExitCode = null
        showConsole = true
        val startMs = System.currentTimeMillis()
        scope.launch {
            val code = RootModulesRepository.runModuleAction(mod.id) { line ->
                scope.launch { consoleLines.add(line) }
            }
            val sec = String.format(Locale.US, "%.1f", (System.currentTimeMillis() - startMs) / 1000.0)
            consoleExitCode = code
            consoleSub = t("Selesai dalam ${sec} dtk · kode keluar $code", "Finished in ${sec}s · exit code $code")
            consoleRunning = false
        }
    }

    fun installZip(insp: ZipModuleInspection) {
        zipInspection = null
        consoleTitle = "${t("Memasang", "Installing")} ${insp.name}"
        consoleSub = "${host.kind.displayName} · ${insp.version}"
        consoleLines.clear()
        consoleRunning = true
        consoleOfferReboot = true
        consoleExitCode = null
        showConsole = true
        scope.launch {
            val code = RootModulesRepository.installStagedZip(host.kind, insp.stagedPath) { line ->
                scope.launch { consoleLines.add(line) }
            }
            consoleExitCode = code
            consoleSub = if (code == 0) {
                t("Selesai · mulai ulang untuk mengaktifkan", "Done · reboot to activate")
            } else {
                t("Gagal (kode keluar $code)", "Failed (exit code $code)")
            }
            consoleRunning = false
            reload(true)
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            inspectingZip = true
            try {
                zipInspection = RootModulesRepository.inspectZipUri(context, uri, modules)
            } finally {
                inspectingZip = false
            }
        }
    }

    LaunchedEffect(Unit) { reload(manual = RootModulesRepository.cachedModules != null) }

    BackHandler(
        enabled = webUiModule != null || showConsole || previewTitle != null || filesModuleId != null ||
            zipInspection != null || showConflicts || showBootOrder || showEnvironment || showBackups ||
            activeModuleId != null || showSortSheet || showRebootSheet || batchMode
    ) {
        when {
            webUiModule != null -> webUiModule = null
            showConsole && !consoleRunning -> showConsole = false
            previewTitle != null -> previewTitle = null
            filesModuleId != null -> filesModuleId = null
            zipInspection != null -> zipInspection = null
            showConflicts -> showConflicts = false
            showBootOrder -> showBootOrder = false
            showEnvironment -> showEnvironment = false
            showBackups -> showBackups = false
            activeModuleId != null -> activeModuleId = null
            showSortSheet -> showSortSheet = false
            showRebootSheet -> showRebootSheet = false
            batchMode -> { batchMode = false; batchSelected = emptySet() }
        }
    }

    val conflicts by remember(modules) { derivedStateOf { RootModulesRepository.computeOverlayConflicts(modules) } }
    val conflictPaths by remember(conflicts) { derivedStateOf { conflicts.map { it.path }.toSet() } }
    val filtered by remember(modules, query, activeChip, sortMode, conflictPaths, updates.size) {
        derivedStateOf {
            RootModulesRepository.filterAndSortModules(modules, query, activeChip, sortMode, conflictPaths, updates)
        }
    }
    val activeCount by remember(modules) { derivedStateOf { modules.count { it.isEnabled } } }
    val pendingRemoveCount by remember(modules) { derivedStateOf { modules.count { it.isPendingRemove } } }
    val metaCount by remember(modules) { derivedStateOf { modules.count { it.isMetaModule } } }
    val updateCount by remember(updates.size) { derivedStateOf { updates.values.count { it.hasUpdate } } }

    val headerBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isBusyRefresh = isLoading || isRefreshing
    val refreshRotation = if (isBusyRefresh) {
        val transition = rememberInfiniteTransition(label = "rootModulesRefreshSpin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
            label = "rootModulesRefreshAngle"
        ).value
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            // Pinned top bar + search + chips
            Surface(color = headerBg) {
                Column {
                    LynxSubscreenTopBar(
                        title = t("Modul root", "Root modules"),
                        subtitle = "${host.variantName} · $activeCount ${t("aktif", "active")}" +
                            if (conflicts.isNotEmpty()) {
                                " · ${conflicts.size} ${t("bentrok", if (conflicts.size == 1) "conflict" else "conflicts")}"
                            } else "",
                        onBack = onBack,
                        backContentDescription = t("Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Layers,
                        containerColor = headerBg,
                        showDivider = false,
                        actions = {
                            IconButton(
                                onClick = { showRebootSheet = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box {
                                    Icon(Icons.Rounded.PowerSettingsNew, t("Opsi mulai ulang", "Reboot options"))
                                    if (pendingRemoveCount > 0) {
                                        Box(
                                            Modifier.size(7.dp).clip(CircleShape).background(sem.warn)
                                                .align(Alignment.TopEnd)
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { showBackups = true; reloadBackups() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Save, t("Cadangan daftar", "Saved list"))
                            }
                            IconButton(
                                onClick = { reload(true) },
                                enabled = !isLoading && !isRefreshing,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    t("Segarkan", "Refresh"),
                                    modifier = Modifier.graphicsLayer { rotationZ = refreshRotation }
                                )
                            }
                        }
                    )

                    Spacer(Modifier.height(10.dp))

                    LynxCompactSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = t("Cari modul, ID, pembuat, atau berkas…", "Search module, ID, author, or file…"),
                        clearContentDescription = t("Hapus", "Clear"),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(Modifier.height(8.dp))

                    val chips = buildList {
                        add("all" to t("Semua", "All"))
                        add("on" to t("Aktif", "Active"))
                        add("off" to t("Nonaktif", "Disabled"))
                        if (metaCount > 0 || activeChip == "meta") {
                            add("meta" to "Meta")
                        }
                        if (conflicts.isNotEmpty() || activeChip == "conflict") {
                            add("conflict" to t("Bentrok (${conflicts.size})", "Conflicts (${conflicts.size})"))
                        }
                        add("webui" to "WebUI")
                        add("action" to t("Aksi", "Action"))
                        if (updateCount > 0 || activeChip == "update") {
                            add("update" to t("Pembaruan ($updateCount)", "Updates ($updateCount)"))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chips.forEach { (id, label) ->
                            val selected = activeChip == id
                            Surface(
                                onClick = { activeChip = id },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) cs.primaryContainer else Color.Transparent,
                                border = BorderStroke(0.9.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                                    Text(label, color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 11.4.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LynxIndeterminateStrip(visible = isLoading || isRefreshing || inspectingZip || isCheckingUpdates)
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 132.dp + navBottom),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Host status + 4-tile capability strip
                    item(key = "host_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainer,
                            border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(cs.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(host.variantBadge, color = cs.onPrimaryContainer, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        val titleVer = buildString {
                                            append(host.variantName)
                                            if (host.version.isNotBlank() && host.version != "—") append(" ").append(host.version)
                                            if (host.runtimeMode.isNotBlank()) append(" · ").append(host.runtimeMode)
                                        }
                                        Text(titleVer, color = cs.onSurface, fontSize = 13.4.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(host.mountMethodLabel, color = cs.onSurfaceVariant, fontSize = 10.7.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Surface(shape = CircleShape, color = (if (host.canInstallZip) sem.safe else sem.warn).copy(alpha = 0.14f)) {
                                        Text(
                                            text = if (host.canInstallZip) t("Root siap", "Root ready") else t("Terbatas", "Limited"),
                                            color = if (host.canInstallZip) sem.safe else sem.warn,
                                            fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    ModCapTile(t("Aktif", "Active"), "$activeCount/${modules.size}", sem.safe, Modifier.weight(1f))
                                    ModCapTile("Zygisk", if (host.hasZygisk) host.zygiskLabel else t("Mati", "Off"), cs.onSurface, Modifier.weight(1f))
                                    ModCapTile("SELinux", host.selinuxMode, cs.onSurface, Modifier.weight(1f))
                                    ModCapTile("Mount", host.mountShortLabel, cs.onSurface, Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Ecosystem detector card (Meta-Module, SUSFS, Zygisk/LSPosed/Tricky Store/PIF/BusyBox)
                    envReport?.let { report ->
                        item(key = "ecosystem_card") {
                            RootEcosystemCard(
                                report = report,
                                en = en,
                                onOpenDetail = { showEnvironment = true }
                            )
                        }
                    }

                    // 3 quick actions
                    item(key = "quick_bar") {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                            ModQuickBtn(t("Urutan boot", "Boot order"), cs.onSurface, Modifier.weight(1f)) { showBootOrder = true }
                            ModQuickBtn(
                                t("Bentrok (${conflicts.size})", "Conflicts (${conflicts.size})"),
                                if (conflicts.isNotEmpty()) sem.warn else cs.onSurface,
                                Modifier.weight(1f)
                            ) { showConflicts = true }
                            ModQuickBtn(t("Cek pembaruan", "Updates"), cs.onSurface, Modifier.weight(1f)) {
                                if (isCheckingUpdates) return@ModQuickBtn
                                isCheckingUpdates = true
                                scope.launch {
                                    try {
                                        val withUrl = modules.filter { it.updateJsonUrl.startsWith("https://") }
                                        var found = 0
                                        withUrl.forEach { m ->
                                            val info = RootModulesRepository.checkModuleUpdate(m)
                                            if (info != null) {
                                                updates[m.id] = info
                                                if (info.hasUpdate) found++
                                            }
                                        }
                                        toast(
                                            if (withUrl.isEmpty()) t("Tidak ada modul dengan tautan pembaruan.", "No modules define an update URL.")
                                            else t("$found pembaruan ditemukan dari ${withUrl.size} modul.", "$found updates found across ${withUrl.size} modules.")
                                        )
                                    } finally {
                                        isCheckingUpdates = false
                                    }
                                }
                            }
                        }
                    }

                    // Sort + batch row
                    item(key = "sort_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${filtered.size} ${t("modul", "modules")}", color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    onClick = { batchMode = !batchMode; if (!batchMode) batchSelected = emptySet() },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (batchMode) cs.primary.copy(alpha = 0.14f) else settingsControlTrackColor(),
                                    border = BorderStroke(0.8.dp, if (batchMode) cs.primary else cs.outlineVariant),
                                    modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                        Text(
                                            if (batchMode) t("Batal pilih", "Clear selection") else t("Pilih massal", "Select"),
                                            color = if (batchMode) cs.primary else cs.onSurfaceVariant,
                                            fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { showSortSheet = true },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sortMode != "name") cs.primary.copy(alpha = 0.14f) else settingsControlTrackColor(),
                                    border = BorderStroke(0.8.dp, if (sortMode != "name") cs.primary else cs.outlineVariant),
                                    modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 10.dp)) {
                                        Icon(Icons.Rounded.SwapVert, null, tint = if (sortMode != "name") cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                        Text(t("Urutkan", "Sort"), color = if (sortMode != "name") cs.primary else cs.onSurfaceVariant, fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    if (!isLoading && filtered.isEmpty()) {
                        item(key = "empty") {
                            Surface(shape = RoundedCornerShape(18.dp), color = cs.surfaceContainer) {
                                Text(
                                    text = if (modules.isEmpty()) {
                                        t("Tidak ada modul ditemukan di /data/adb/modules/.", "No modules found in /data/adb/modules/.")
                                    } else {
                                        t("Tidak ada modul yang cocok dengan filter atau pencarian.", "No modules match this filter or search.")
                                    },
                                    color = cs.onSurfaceVariant, fontSize = 12.2.sp,
                                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(filtered, key = { _, m -> m.id }) { _, mod ->
                            val hasConflict = mod.isMountEffective && mod.overlayPaths.any { it in conflictPaths }
                            val upd = updates[mod.id]
                            val isSel = mod.id in batchSelected
                            val bannerBmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                                initialValue = null,
                                key1 = mod.id,
                                key2 = mod.bannerRelPath
                            ) {
                                value = if (mod.bannerRelPath.isNotBlank()) {
                                    RootModulesRepository.loadModuleBanner(context, mod)
                                } else null
                            }

                            Surface(
                                onClick = {
                                    if (batchMode) {
                                        batchSelected = if (isSel) batchSelected - mod.id else batchSelected + mod.id
                                    } else {
                                        activeModuleId = mod.id
                                    }
                                },
                                shape = RoundedCornerShape(18.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(
                                    width = if (isSel) 1.2.dp else 0.7.dp,
                                    color = if (isSel) cs.primary else cs.outlineVariant.copy(alpha = 0.44f)
                                )
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Optional in-card artwork banner (no monogram icon clutter!)
                                    if (bannerBmp != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(112.dp)
                                        ) {
                                            Image(
                                                bitmap = bannerBmp!!.asImageBitmap(),
                                                contentDescription = mod.name,
                                                contentScale = ContentScale.Crop,
                                                alpha = if (mod.isEnabled) 1f else 0.48f,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.verticalGradient(
                                                            0.0f to Color.Transparent,
                                                            0.48f to Color.Transparent,
                                                            1.0f to cs.surfaceContainer
                                                        )
                                                    )
                                            )
                                        }
                                    }

                                    // Full-width content block (zero wasted icon gutter)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = 15.dp,
                                                end = 13.dp,
                                                top = if (bannerBmp != null) 4.dp else 13.dp,
                                                bottom = if (!batchMode && (mod.hasAction || mod.hasWebUi)) 11.dp else 13.dp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (batchMode) {
                                                Checkbox(
                                                    checked = isSel,
                                                    onCheckedChange = {
                                                        batchSelected = if (it) batchSelected + mod.id else batchSelected - mod.id
                                                    }
                                                )
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = mod.name,
                                                    color = cs.onSurface.copy(alpha = if (mod.isEnabled) 1f else 0.68f),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = (-0.2).sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${mod.version} · ${String.format(Locale.US, "%.1f", mod.sizeMb)} MB · ${mod.author}",
                                                    color = cs.onSurfaceVariant,
                                                    fontSize = 11.1.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (!batchMode) {
                                                Switch(
                                                    checked = mod.isEnabled,
                                                    onCheckedChange = { want ->
                                                        if (mod.isSelf && !want) {
                                                            confirmDisableSelf = mod
                                                        } else {
                                                            scope.launch {
                                                                val res = RootModulesRepository.setModuleEnabled(mod.id, want)
                                                                toast(if (en) res.messageEn else res.messageId)
                                                                reload(true)
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        if (mod.description.isNotBlank()) {
                                            Text(
                                                text = mod.description,
                                                color = cs.onSurfaceVariant.copy(alpha = if (mod.isEnabled) 0.90f else 0.62f),
                                                fontSize = 11.8.sp,
                                                lineHeight = 16.5.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            when {
                                                mod.isPendingRemove -> ModPill(t("Hapus saat restart", "Remove on reboot"), sem.danger)
                                                mod.isEnabled -> ModPill(t("Aktif", "Active"), sem.safe)
                                                else -> ModPill(t("Nonaktif", "Disabled"), cs.onSurfaceVariant)
                                            }
                                            if (mod.isMetaModule) ModPill("Meta-Module", cs.tertiary)
                                            if (mod.isSusfsModule) ModPill("SUSFS", cs.primary)
                                            if (mod.isSkipMount) ModPill("skip_mount", cs.onSurfaceVariant)
                                            if (mod.isPendingUpdate) ModPill(t("Update · restart", "Update · reboot"), cs.tertiary)
                                            if (hasConflict) ModPill(t("Bentrok", "Conflict"), sem.warn)
                                            if (mod.isSelf) ModPill(t("Modul ini", "This module"), cs.primary)
                                            if (upd?.hasUpdate == true) ModPill(upd.remoteVersion, cs.tertiary)
                                        }

                                        if (!batchMode && (mod.hasAction || mod.hasWebUi)) {
                                            HorizontalDivider(
                                                color = cs.outlineVariant.copy(alpha = 0.34f),
                                                thickness = 0.6.dp,
                                                modifier = Modifier.padding(top = 3.dp)
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (mod.hasAction) {
                                                    FilledTonalButton(
                                                        onClick = { runActionScript(mod) },
                                                        shape = RoundedCornerShape(10.dp),
                                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                                        modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.size(4.dp))
                                                        Text(t("Aksi", "Action"), fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                                if (mod.hasWebUi) {
                                                    Surface(
                                                        onClick = { webUiModule = mod },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = cs.primaryContainer,
                                                        modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                            modifier = Modifier.padding(horizontal = 13.dp)
                                                        ) {
                                                            Icon(Icons.Rounded.Language, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(15.dp))
                                                            Text("WebUI", color = cs.onPrimaryContainer, fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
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
        }

        // Batch bar or Install FAB
        if (batchMode) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                border = BorderStroke(0.8.dp, cs.primary.copy(alpha = 0.4f)),
                shadowElevation = 6.dp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("${batchSelected.size} ${t("dipilih", "sel.")}", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                var ok = 0
                                batchSelected.forEach { id ->
                                    if (RootModulesRepository.setModuleEnabled(id, true).ok) ok++
                                }
                                batchMode = false; batchSelected = emptySet(); reload(true)
                                toast(t("$ok modul diaktifkan (restart untuk efek).", "$ok enabled (reboot to apply)."))
                            }
                        },
                        enabled = batchSelected.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                    ) { Text(t("Aktifkan", "Enable"), fontSize = 11.4.sp, maxLines = 1) }
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                var ok = 0
                                batchSelected.filterNot { it.equals("Lynx", true) }.forEach { id ->
                                    if (RootModulesRepository.setModuleEnabled(id, false).ok) ok++
                                }
                                batchMode = false; batchSelected = emptySet(); reload(true)
                                toast(t("$ok modul dinonaktifkan (Lynx dilewati).", "$ok disabled (Lynx skipped)."))
                            }
                        },
                        enabled = batchSelected.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = sem.warn.copy(alpha = 0.16f), contentColor = sem.warn),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                    ) { Text(t("Nonaktif", "Disable"), fontSize = 11.4.sp, maxLines = 1) }
                    IconButton(
                        onClick = { batchMode = false; batchSelected = emptySet() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Close, t("Tutup", "Close"))
                    }
                }
            }
        } else {
            ExtendedFloatingActionButton(
                onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(t("Pasang", "Install")) },
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 24.dp)
            )
        }
    }

    // Module Detail Overlay
    val activeMod = activeModuleId?.let { id -> modules.firstOrNull { it.id == id } }
    if (activeMod != null) {
        LynxFullScreenOverlay(
            title = activeMod.name,
            subtitle = "id: ${activeMod.id} · ${activeMod.version} (${activeMod.versionCode})",
            showBackArrow = true,
            onDismiss = { activeModuleId = null },
            actions = {
                IconButton(onClick = { openFiles(activeMod.id) }) {
                    Icon(Icons.Rounded.FolderOpen, t("Struktur berkas", "Files"))
                }
            },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            if (activeMod.isPendingRemove) {
                                scope.launch {
                                    val r = RootModulesRepository.setRemoveFlag(activeMod.id, false)
                                    toast(if (en) r.messageEn else r.messageId)
                                    reload(true)
                                }
                            } else {
                                confirmRemoveMod = activeMod
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = sem.danger.copy(alpha = 0.14f), contentColor = sem.danger),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(if (activeMod.isPendingRemove) t("Batal hapus", "Undo remove") else t("Hapus", "Remove")) }
                    Button(
                        onClick = {
                            val want = !activeMod.isEnabled
                            if (activeMod.isSelf && !want) confirmDisableSelf = activeMod
                            else scope.launch {
                                val r = RootModulesRepository.setModuleEnabled(activeMod.id, want)
                                toast(if (en) r.messageEn else r.messageId)
                                reload(true)
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(if (activeMod.isEnabled) t("Nonaktifkan", "Disable") else t("Aktifkan", "Enable")) }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val detailBanner by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                    initialValue = null,
                    key1 = activeMod.id,
                    key2 = activeMod.bannerRelPath
                ) {
                    value = if (activeMod.bannerRelPath.isNotBlank()) {
                        RootModulesRepository.loadModuleBanner(context, activeMod)
                    } else null
                }
                if (detailBanner != null) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Image(
                            bitmap = detailBanner!!.asImageBitmap(),
                            contentDescription = activeMod.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(132.dp)
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column {
                        ModKvRow(t("Deskripsi", "Description"), activeMod.description.ifBlank { "—" })
                        SettingsInsetDivider(startPadding = 14.dp)
                        ModKvRow(t("Pembuat", "Author"), activeMod.author)
                        SettingsInsetDivider(startPadding = 14.dp)
                        ModKvRow(t("Ukuran", "Size"), String.format(Locale.US, "%.1f MB", activeMod.sizeMb))
                        SettingsInsetDivider(startPadding = 14.dp)
                        ModKvRow(t("Status", "Status"), if (activeMod.isPendingRemove) t("Hapus saat restart", "Remove on reboot") else if (activeMod.isPendingUpdate) t("Update · perlu restart", "Update · reboot needed") else if (activeMod.isEnabled) t("Aktif", "Active") else t("Nonaktif", "Disabled"))
                        if (activeMod.isMetaModule) {
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow(t("Peran", "Role"), "Meta-Module (${activeMod.metaMountBackend.ifBlank { "Mount" }})")
                        }
                        if (activeMod.isSusfsModule) {
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow(t("Peran", "Role"), "SUSFS Companion")
                        }
                        if (activeMod.hooks.isNotEmpty()) {
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow("Hooks", activeMod.hooks.joinToString(", "))
                        }
                    }
                }
                val activeUpd = updates[activeMod.id]
                if (activeUpd?.hasUpdate == true) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.primaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(0.7.dp, cs.primary.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = t(
                                    "Pembaruan tersedia: ${activeUpd.remoteVersion}",
                                    "Update available: ${activeUpd.remoteVersion}"
                                ),
                                color = cs.onPrimaryContainer,
                                fontSize = 12.8.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                if (activeUpd.changelogUrl.startsWith("https://")) {
                                    FilledTonalButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeUpd.changelogUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                                    ) { Text(t("Changelog", "Changelog"), fontSize = 11.4.sp, maxLines = 1) }
                                }
                                if (activeUpd.zipUrl.startsWith("https://")) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeUpd.zipUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                                    ) { Text(t("Unduh ZIP", "Download ZIP"), fontSize = 11.4.sp, maxLines = 1) }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { runActionScript(activeMod) }, enabled = activeMod.hasAction, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)) {
                        Text(t("Jalankan action.sh", "Run action.sh"), fontSize = 11.6.sp, maxLines = 1)
                    }
                    Button(
                        onClick = { webUiModule = activeMod },
                        enabled = activeMod.hasWebUi,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) { Text("WebUI", fontSize = 11.6.sp) }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                scope.launch {
                                    val r = RootModulesRepository.setSkipMount(activeMod.id, !activeMod.isSkipMount)
                                    toast(if (en) r.messageEn else r.messageId)
                                    reload(true)
                                }
                            }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t("Lewati mount berkas (skip_mount)", "Skip file mount (skip_mount)"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(t("Jalankan skrip modul tanpa menimpa partisi sistem.", "Runs scripts without overlaying system files."), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            }
                            Switch(checked = activeMod.isSkipMount, onCheckedChange = null)
                        }
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { openFiles(activeMod.id) }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t("Jelajahi struktur berkas", "Browse module files"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(t("Pratinjau hanya-baca isi folder modul", "Read-only inspection of module files"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                        }
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { activeModuleId = null; onOpenLogCenter() }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t("Lihat log boot terkait", "Open related boot logs"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(t("Buka di Pusat log & diagnostik", "Opens in Log center"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                        }
                    }
                }
                if (activeMod.overlayPaths.isNotEmpty()) {
                    Text("${t("Berkas overlay sistem", "Mounted system paths")} (${activeMod.overlayPaths.size})", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeMod.overlayPaths.take(25).forEach { p ->
                                Text(p, fontFamily = FontFamily.Monospace, fontSize = 10.6.sp, color = if (p in conflictPaths) sem.warn else cs.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }

    // Install ZIP Pre-Inspection Overlay
    zipInspection?.let { insp ->
        LynxFullScreenOverlay(
            title = t("Pasang modul (.zip)", "Install module (.zip)"),
            subtitle = t("Pra-inspeksi sebelum pemasangan", "Pre-install check before flashing"),
            showBackArrow = true,
            onDismiss = { zipInspection = null },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { zipInspection = null }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text(t("Batal", "Cancel")) }
                    Button(
                        onClick = { installZip(insp) },
                        enabled = insp.isValid && host.canInstallZip,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(if (insp.existingVersion != null) t("Perbarui", "Update") else t("Pasang modul", "Install")) }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!insp.isValid) {
                    Surface(shape = RoundedCornerShape(14.dp), color = sem.danger.copy(alpha = 0.14f)) {
                        Text(if (en) insp.errorMessageEn.orEmpty() else insp.errorMessageId.orEmpty(), color = sem.danger, fontSize = 12.5.sp, modifier = Modifier.padding(14.dp))
                    }
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column {
                            ModKvRow(t("Nama", "Name"), insp.name)
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow("ID", insp.id)
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow(t("Versi", "Version"), if (insp.existingVersion != null) "${insp.existingVersion} → ${insp.version}" else insp.version)
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow(t("Ukuran", "Size"), String.format(Locale.US, "%.2f MB", insp.sizeBytes / (1024.0 * 1024.0)))
                            SettingsInsetDivider(startPadding = 14.dp)
                            ModKvRow("SHA-256", insp.sha256)
                        }
                    }
                    if (insp.conflictingModules.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(14.dp), color = sem.warn.copy(alpha = 0.14f), border = BorderStroke(0.7.dp, sem.warn.copy(alpha = 0.35f))) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = sem.warn, modifier = Modifier.size(18.dp))
                                Text(
                                    t(
                                        "Potensi bentrok overlay dengan: ${insp.conflictingModules.joinToString(", ")}.",
                                        "Potential overlay conflict with: ${insp.conflictingModules.joinToString(", ")}."
                                    ),
                                    color = sem.warn, fontSize = 11.6.sp
                                )
                            }
                        }
                    }
                    Text(t("Komponen arsip (${insp.hooks.size})", "Archive hooks (${insp.hooks.size})"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        insp.hooks.forEach { h ->
                            Surface(shape = RoundedCornerShape(8.dp), color = settingsControlTrackColor()) {
                                Text(h, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Conflict Matrix Overlay
    if (showConflicts) {
        LynxFullScreenOverlay(
            title = t("Bentrok berkas sistem", "File overlay conflicts"),
            subtitle = "${conflicts.size} ${t("jalur disentuh bersama", "shared paths")}",
            showBackArrow = true,
            onDismiss = { showConflicts = false }
        ) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (conflicts.isEmpty()) {
                    item {
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Text(t("Tidak ada bentrok overlay antar modul aktif.", "No overlay conflicts across active modules."), color = cs.onSurfaceVariant, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth().padding(20.dp))
                        }
                    }
                } else {
                    itemsIndexed(conflicts, key = { _, c -> c.path }) { _, c ->
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(shape = RoundedCornerShape(9.dp), color = settingsControlTrackColor()) {
                                    Text(c.path, fontFamily = FontFamily.Monospace, fontSize = 10.6.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp))
                                }
                                c.modules.forEachIndexed { idx, mod ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(Modifier.weight(1f)) {
                                            Text(mod.name, fontSize = 12.6.sp, fontWeight = FontWeight.SemiBold)
                                            Text(if (idx == c.modules.lastIndex) t("Muat akhir (menang)", "Last mount (wins)") else t("Tertimpa", "Overridden"), color = cs.onSurfaceVariant, fontSize = 10.8.sp)
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                scope.launch {
                                                    val r = RootModulesRepository.setSkipMount(mod.id, true)
                                                    toast(if (en) r.messageEn else r.messageId)
                                                    reload(true)
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                                        ) { Text(t("Lewati mount", "Skip mount"), fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Boot Order Overlay (7 stages matching KernelSU / APatch metamodule lifecycle)
    if (showBootOrder) {
        val activeMetaName = envReport?.metaModule?.activeModuleName?.takeIf { it.isNotBlank() }
        val mountStageTitle = if (activeMetaName != null) {
            "metamount.sh · $activeMetaName"
        } else {
            host.mountMethodLabel
        }
        val stages = listOf(
            Triple(1, "post-fs-data.sh", modules.filter { it.isEnabled && "post-fs-data.sh" in it.hooks }),
            Triple(2, "sepolicy.rule", modules.filter { it.isEnabled && "sepolicy.rule" in it.hooks }),
            Triple(3, "system.prop", modules.filter { it.isEnabled && "system.prop" in it.hooks }),
            Triple(4, mountStageTitle, modules.filter { it.isEnabled && ("metamount.sh" in it.hooks || (it.isMountEffective && it.overlayPaths.isNotEmpty())) }),
            Triple(5, "post-mount.sh", modules.filter { it.isEnabled && "post-mount.sh" in it.hooks }),
            Triple(6, "service.sh (late_start)", modules.filter { it.isEnabled && "service.sh" in it.hooks }),
            Triple(7, "boot-completed / WebUI / Action", modules.filter { it.isEnabled && ("boot-completed.sh" in it.hooks || it.hasAction || it.hasWebUi) })
        )
        LynxFullScreenOverlay(
            title = t("Urutan muat boot", "Boot load order"),
            subtitle = "${host.variantName} · ${stages.size} ${t("tahap", "stages")}",
            showBackArrow = true,
            onDismiss = { showBootOrder = false }
        ) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(stages, key = { _, s -> s.first }) { _, (num, title, list) ->
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                                Text("$num", color = cs.onPrimaryContainer, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.4.sp)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (list.isEmpty()) Text("—", color = cs.onSurfaceVariant, fontSize = 11.sp)
                                    else list.forEach { m ->
                                        Surface(shape = RoundedCornerShape(7.dp), color = settingsControlTrackColor()) {
                                            Text(m.id, fontFamily = FontFamily.Monospace, fontSize = 10.4.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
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

    // File Browser Overlay
    filesModuleId?.let { mid ->
        LynxFullScreenOverlay(
            title = t("Struktur berkas", "Module files"),
            subtitle = "${RootModulesRepository.MODULES_DIR}/$mid/",
            showBackArrow = true,
            onDismiss = { filesModuleId = null }
        ) {
            Column(Modifier.fillMaxSize()) {
                LynxIndeterminateStrip(visible = loadingFiles)
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(moduleFiles, key = { _, f -> f.relativePath }) { _, file ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = settingsSheetCardColor(),
                            modifier = Modifier.fillMaxWidth().clickable(enabled = file.isTextLike) {
                                scope.launch {
                                    val txt = RootModulesRepository.readModuleTextFile(mid, file.relativePath)
                                    if (txt == null) {
                                        toast(t("Berkas terlalu besar atau tidak dapat dibaca.", "File too large or unreadable."))
                                    } else {
                                        previewTitle = file.relativePath
                                        previewSub = "$mid · ${t("pratinjau hanya-baca", "read-only preview")}"
                                        previewText = txt
                                    }
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(file.relativePath, fontFamily = FontFamily.Monospace, fontSize = 11.4.sp, fontWeight = FontWeight.Medium)
                                    Text("${file.modeOctal} · ${file.sizeBytes} B", fontFamily = FontFamily.Monospace, fontSize = 10.2.sp, color = cs.onSurfaceVariant)
                                }
                                if (file.isTextLike) ModPill(t("Baca", "View"), cs.primary) else ModPill(t("Biner", "Bin"), cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    // Script / Text Preview Overlay
    previewTitle?.let { title ->
        LynxFullScreenOverlay(
            title = title,
            subtitle = previewSub,
            showBackArrow = true,
            onDismiss = { previewTitle = null },
            actions = {
                IconButton(onClick = { copyText(title, previewText) }) {
                    Icon(Icons.Rounded.ContentCopy, t("Salin", "Copy"))
                }
            }
        ) {
            Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = previewText.ifEmpty { "# (${t("kosong", "empty")})" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.5.sp,
                        color = cs.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(14.dp)
                    )
                }
            }
        }
    }

    // Live Action / Flash Console Overlay
    if (showConsole) {
        LynxFullScreenOverlay(
            title = consoleTitle,
            subtitle = consoleSub,
            showBackArrow = !consoleRunning,
            onDismiss = { if (!consoleRunning) showConsole = false },
            actions = {
                IconButton(onClick = { copyText("lynx_module_log", consoleLines.joinToString("\n")) }) {
                    Icon(Icons.Rounded.ContentCopy, t("Salin log", "Copy log"))
                }
            },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (consoleRunning) {
                        FilledTonalButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                            Text(t("Menunggu selesai…", "Running…"))
                        }
                    } else if (consoleOfferReboot && consoleExitCode == 0) {
                        FilledTonalButton(onClick = { showConsole = false }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                            Text(t("Nanti", "Later"))
                        }
                        Button(onClick = { showConsole = false; showRebootSheet = true }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                            Text(t("Mulai ulang", "Reboot"))
                        }
                    } else {
                        Button(onClick = { showConsole = false }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                            Text(t("Selesai", "Done"))
                        }
                    }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (consoleRunning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    LazyColumn(contentPadding = PaddingValues(12.dp)) {
                        itemsIndexed(consoleLines) { _, line ->
                            Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, color = cs.onSurface)
                        }
                    }
                }
            }
        }
    }

    // Backups Overlay
    if (showBackups) {
        LynxFullScreenOverlay(
            title = t("Cadangan daftar modul", "Saved module list"),
            subtitle = LynxStoragePaths.displayDir(LynxStoragePaths.SUB_MODULES),
            showBackArrow = true,
            onDismiss = { showBackups = false },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { showBackups = false }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text(t("Tutup", "Close")) }
                    Button(
                        onClick = {
                            scope.launch {
                                val r = RootModulesRepository.exportInventory(context, host, modules, envReport)
                                toast(if (en) r.messageEn else r.messageId)
                                if (r.ok) reloadBackups()
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(t("Simpan daftar", "Save list")) }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                        Text(
                            t(
                                "Menyimpan catatan ID, versi, pembuat, dan status aktif/skip_mount sebagai panduan pindah ROM.",
                                "Stores module IDs, versions, authors, and active/skip_mount states for ROM migration."
                            ),
                            color = cs.onSurfaceVariant, fontSize = 11.4.sp
                        )
                    }
                }
                if (backups.isEmpty()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Text(t("Belum ada catatan modul tersimpan.", "No saved module lists yet."), color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(18.dp))
                    }
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column {
                            val fmt = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()) }
                            backups.forEachIndexed { idx, b ->
                                if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                                Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(b.name, fontFamily = FontFamily.Monospace, fontSize = 11.4.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${fmt.format(Date(b.lastModifiedMs))} · ${b.sizeBytes} B", fontSize = 10.6.sp, color = cs.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { RootModulesRepository.shareBackup(context, b, en) }) { Icon(Icons.Rounded.Share, t("Bagikan", "Share"), modifier = Modifier.size(18.dp)) }
                                    IconButton(onClick = { confirmDeleteBackup = b }) { Icon(Icons.Rounded.DeleteOutline, t("Hapus", "Delete"), tint = sem.danger, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Sort Sheet
    if (showSortSheet) {
        LynxModalBottomSheet(title = t("Urutkan modul", "Sort modules"), onDismiss = { showSortSheet = false }) {
            val opts = listOf(
                "name" to t("Nama (A–Z)", "Name (A–Z)"),
                "conflict" to t("Bentrok dulu", "Conflicts first"),
                "size" to t("Ukuran terbesar", "Largest size"),
                "boot" to t("Skrip boot terbanyak", "Most boot hooks")
            )
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column {
                    opts.forEachIndexed { idx, (k, label) ->
                        if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                        Row(modifier = Modifier.fillMaxWidth().clickable { sortMode = k; showSortSheet = false }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), fontSize = 13.4.sp, fontWeight = FontWeight.Medium)
                            RadioButton(selected = sortMode == k, onClick = { sortMode = k; showSortSheet = false })
                        }
                    }
                }
            }
        }
    }

    // Shared Reboot Options Sheet (Single Source of Truth with Flasher)
    if (showRebootSheet) {
        LynxRebootTargetSheet(
            en = en,
            fastbootdSupported = true,
            onSelect = { target -> confirmRebootTarget = target },
            onDismiss = { showRebootSheet = false }
        )
    }

    confirmDisableSelf?.let { m ->
        LynxConfirmDialog(
            title = t("Nonaktifkan modul Lynx?", "Disable Lynx module?"),
            message = t(
                "Setelah mulai ulang, layanan daya dan penyetelan Lynx tidak aktif sampai diaktifkan kembali dari manajer root.",
                "After reboot, Lynx services stop until re-enabled in your root manager."
            ),
            confirmLabel = t("Nonaktifkan", "Disable"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmDisableSelf = null
                scope.launch {
                    val r = RootModulesRepository.setModuleEnabled(m.id, false)
                    toast(if (en) r.messageEn else r.messageId)
                    reload(true)
                }
            },
            onDismiss = { confirmDisableSelf = null }
        )
    }

    confirmRemoveMod?.let { m ->
        LynxConfirmDialog(
            title = t("Hapus modul ${m.name}?", "Remove ${m.name}?"),
            message = t("Penanda hapus dipasang dan berkas baru dibersihkan setelah perangkat dimulai ulang.", "Removal flag will be set; files are purged on the next reboot."),
            confirmLabel = t("Hapus", "Remove"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmRemoveMod = null
                scope.launch {
                    val r = RootModulesRepository.setRemoveFlag(m.id, true)
                    toast(if (en) r.messageEn else r.messageId)
                    reload(true)
                }
            },
            onDismiss = { confirmRemoveMod = null }
        )
    }

    confirmRebootTarget?.let { target ->
        LynxConfirmDialog(
            title = if (en) target.titleEn else target.titleId,
            message = if (en) target.descEn else target.descId,
            confirmLabel = t("Mulai ulang", "Reboot"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = target.isWarning,
            accentColor = target.accent(cs.primary, sem.warn),
            icon = target.icon(),
            onConfirm = {
                confirmRebootTarget = null
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { LynxRebootTarget.execute(target) }
            },
            onDismiss = { confirmRebootTarget = null }
        )
    }

    confirmDeleteBackup?.let { b ->
        LynxConfirmDialog(
            title = t("Hapus catatan?", "Delete snapshot?"),
            message = b.name,
            confirmLabel = t("Hapus", "Delete"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmDeleteBackup = null
                scope.launch {
                    RootModulesRepository.deleteBackup(b.name)
                    reloadBackups()
                }
            },
            onDismiss = { confirmDeleteBackup = null }
        )
    }

    if (showEnvironment) {
        envReport?.let { report ->
            RootEnvironmentOverlay(
                report = report,
                en = en,
                onDismiss = { showEnvironment = false },
                onCopyReport = { text -> copyText("lynx_root_environment", text) },
                onOpenModule = { modId ->
                    showEnvironment = false
                    activeModuleId = modId
                }
            )
        }
    }

    webUiModule?.let { mod ->
        ModuleWebUiOverlay(
            module = mod,
            en = en,
            onDismiss = { webUiModule = null }
        )
    }
}

@Composable
private fun ModCapTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(10.dp), color = settingsControlTrackColor(), modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = valueColor, fontSize = 10.6.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ModQuickBtn(label: String, fg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(0.7.dp, cs.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.defaultMinSize(minHeight = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(label, color = fg, fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ModPill(text: String, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Text(text, color = color, fontSize = 9.8.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
    }
}

@Composable
private fun ModKvRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 11.8.sp)
        Text(value, color = cs.onSurface, fontSize = 11.4.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
